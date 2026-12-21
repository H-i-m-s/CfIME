package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import com.kingzcheung.xime.platform.AndroidPlatform
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.kingzcheung.xime.settings.KeyboardFontConfig
import com.kingzcheung.xime.settings.SchemaFontBinding
import com.kingzcheung.xime.settings.StudioFontManager
import java.io.File

/** 字体槽位主字体的优先级：视觉工坊覆盖 > 方案显式配置 > 全局 xime 配置。 */
internal inline fun <T> pickPrimaryFont(
    studio: () -> T?,
    explicit: () -> T?,
    global: () -> T?,
): T? = studio() ?: explicit() ?: global()

/** 生效字体缓存签名：方案、方案字体绑定、视觉工坊覆盖与全局字体配置任一变化都要重建。 */
internal fun computeFontsSignature(
    globalFontConfig: KeyboardFontConfig,
    schemaId: String,
    binding: SchemaFontBinding?,
    keyName: String?,
    keyLabelName: String?,
    candName: String?,
    commentName: String?,
): String {
    val explicit = binding?.explicit
    val bundled = binding?.bundledFonts.orEmpty()
    return buildString {
        append(globalFontConfig.hashCode()).append('|')
        append(schemaId).append('|')
        append(explicit?.keyFont.orEmpty()).append(',')
        append(explicit?.keyLabelFont.orEmpty()).append(',')
        append(explicit?.candidateFont.orEmpty()).append(',')
        append(explicit?.commentFont.orEmpty()).append('|')
        append(bundled.joinToString(",")).append('|')
        append(keyName.orEmpty()).append(',')
        append(keyLabelName.orEmpty()).append(',')
        append(candName.orEmpty()).append(',')
        append(commentName.orEmpty())
    }
}

/**
 * 字体管理器，管理键盘相关字体的加载、按方案隔离的形码字根字体回退链与缓存。
 *
 * 字体路径查找规则：
 * 1. 绝对路径（以 / 开头）：从应用数据根目录找起，如 /fonts/myfont.ttf
 * 2. rime/ 开头：相对于应用数据根目录，如 rime/fonts/myfont.ttf
 * 3. 其他相对路径（包含 /）：相对于 rime/ 目录，如 fonts/myfont.ttf
 * 4. 仅文件名（不包含 /）：相对于 rime/ 目录查找，健壮时回退 rime/fonts/ 目录
 */
object AppFonts {
    private const val TAG = "AppFonts"
    private const val CHAI_PUA_FONT = "ChaiPUA-0.2.7-snow.ttf"

    private var initialized = false
    private lateinit var assetManager: AssetManager
    private lateinit var filesDir: File
    private lateinit var rimeDir: File

    // 复合回退链字体缓存：换字体或重组时零磁盘 IO
    private val chainCache = object : LruCache<String, Pair<Typeface, FontFamily>>(16) {}

    // 当前输入源配置（全部保存，统一通过 rebuildEffectiveFonts() 合成生效字体）
    private var globalFontConfig: KeyboardFontConfig = KeyboardFontConfig()
    private var activeSchemaId: String = ""
    private var activeSchemaBinding: SchemaFontBinding? = null
    private var studioKeyFontName: String? = null
    private var studioKeyLabelFontName: String? = null
    private var studioCandidateFontName: String? = null
    private var studioCommentFontName: String? = null
    private var lastAppliedSignature: String = ""

    /** ChaiPUA 字体，用于显示 CJK 扩展区字符（如五笔字根） */
    val chaiPuaTypeface: Typeface by lazy {
        Typeface.createFromAsset(assetManager, CHAI_PUA_FONT)
    }

    /** ChaiPUA FontFamily，用于 Compose Text */
    val chaiPuaFontFamily: FontFamily by lazy {
        FontFamily(Font(CHAI_PUA_FONT, assetManager))
    }

    // ── 最终生效字体缓存 ──
    private var fontRevision by mutableIntStateOf(0)
    private var _keyTypeface: Typeface? = null
    private var _keyLabelTypeface: Typeface? = null
    private var _candidateTypeface: Typeface? = null
    private var _commentTypeface: Typeface? = null

    private var _keyFontFamily: FontFamily? = null
    private var _keyLabelFontFamily: FontFamily? = null
    private var _candidateFontFamily: FontFamily? = null
    private var _commentFontFamily: FontFamily? = null
    private var _keyFontIsColor: Boolean = false
    private var _keyLabelFontIsColor: Boolean = false
    private var _candidateFontIsColor: Boolean = false
    private var _commentFontIsColor: Boolean = false
    private var _keyBoldTypeface: Typeface? = null

    /** 按键主字 Typeface */
    val keyTypeface: Typeface get() = _keyTypeface ?: Typeface.DEFAULT

    /** 按键主字粗体 Typeface（用于编辑键盘方向标签等） */
    val keyFontTypeface: Typeface
        get() {
            val cached = _keyBoldTypeface
            if (cached != null) return cached
            val created = Typeface.create(keyTypeface, Typeface.BOLD)
            _keyBoldTypeface = created
            return created
        }

    /** 字根标签 Typeface */
    val keyLabelTypeface: Typeface get() = _keyLabelTypeface ?: chaiPuaTypeface

    /** 候选项 Typeface */
    val candidateTypeface: Typeface get() = _candidateTypeface ?: Typeface.DEFAULT

    /** 注释 Typeface */
    val commentTypeface: Typeface get() = _commentTypeface ?: Typeface.DEFAULT

    /** 按键主字 FontFamily（读取 fontRevision 以便换字体/切方案后 Compose 立即重组） */
    val keyFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _keyFontFamily ?: FontFamily.Default
        }

    /** 字根标签 FontFamily */
    val keyLabelFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _keyLabelFontFamily ?: chaiPuaFontFamily
        }

    /** 候选项 FontFamily */
    val candidateFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _candidateFontFamily ?: FontFamily.Default
        }

    /** 注释 FontFamily */
    val commentFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _commentFontFamily ?: FontFamily.Default
        }

    /** 当前按键主字是否使用彩色字体（COLR/CPAL/SVG/CBDT/sbix）。 */
    val keyFontIsColor: Boolean
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _keyFontIsColor
        }

    /** 当前角标/字根是否使用彩色字体。 */
    val keyLabelFontIsColor: Boolean
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _keyLabelFontIsColor
        }

    /** 当前候选词是否使用彩色字体。 */
    val candidateFontIsColor: Boolean
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _candidateFontIsColor
        }

    /** 当前注释是否使用彩色字体。 */
    val commentFontIsColor: Boolean
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _commentFontIsColor
        }

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        assetManager = context.assets
        filesDir = context.filesDir
        rimeDir = File(filesDir, "rime")
        ExtHanGlyphs.initialize(assetManager)
    }

    /** 加载来自 xime.yaml / 全局 xime.custom.yaml 的基础字体配置。 */
    fun loadCustomFonts(config: KeyboardFontConfig) {
        if (!initialized) return
        asyncApplyGeneration.incrementAndGet()
        globalFontConfig = config
        rebuildEffectiveFonts(forceReload = false)
    }

    private val asyncApplyGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    /** 不可变字体构建结果，可在 IO 线程构造后在主线程按最新代次一次发布。 */
    internal data class PreparedEffectiveFonts(
        val signature: String,
        val schemaId: String,
        val binding: SchemaFontBinding?,
        val studioKeyFontName: String?,
        val studioKeyLabelFontName: String?,
        val studioCandidateFontName: String?,
        val studioCommentFontName: String?,
        val keyPair: Pair<Typeface, FontFamily>?,
        val keyLabelPair: Pair<Typeface, FontFamily>?,
        val candPair: Pair<Typeface, FontFamily>?,
        val commentPair: Pair<Typeface, FontFamily>?,
        val keyFontIsColor: Boolean,
        val keyLabelFontIsColor: Boolean,
        val candidateFontIsColor: Boolean,
        val commentFontIsColor: Boolean,
        val logSummary: String,
    )

    /**
     * 合并「当前方案字体 + 视觉工坊覆盖」并优先在后台 IO 线程构造，主线程按最新代次一次发布：
     * - 签名已命中时直接短路（热弹盘 0 开销、不闪变）；
     * - 全空默认字体直接主线程零开销落地，不增加协程等待；
     * - 有自定义或字根字体时把文件检查、Typeface 构造与彩色字体探测放到 IO 线程。
     */
    suspend fun syncEffectiveFontsAsync(
        schemaId: String,
        binding: SchemaFontBinding?,
        keyFontFile: String?,
        candidateFontFile: String?,
        commentFontFile: String?,
        keyLabelFontFile: String? = null,
    ) {
        if (!initialized) return
        val effectiveSchemaId = schemaId.ifEmpty { activeSchemaId }
        val effectiveBinding = if (schemaId.isNotEmpty()) binding else activeSchemaBinding
        val normKey = keyFontFile?.trim()?.takeIf { it.isNotEmpty() }
        val normKeyLabel = keyLabelFontFile?.trim()?.takeIf { it.isNotEmpty() }
        val normCand = candidateFontFile?.trim()?.takeIf { it.isNotEmpty() }
        val normComment = commentFontFile?.trim()?.takeIf { it.isNotEmpty() }
        val sig = computeFontsSignature(
            globalFontConfig, effectiveSchemaId, effectiveBinding,
            normKey, normKeyLabel, normCand, normComment,
        )
        if (sig == lastAppliedSignature) return
        val gen = asyncApplyGeneration.incrementAndGet()
        val hasAnyCustom = normKey != null || normKeyLabel != null || normCand != null || normComment != null ||
            effectiveBinding?.explicit != null || !effectiveBinding?.bundledFonts.isNullOrEmpty() ||
            !globalFontConfig.keyFont.isNullOrBlank() || !globalFontConfig.keyLabelFont.isNullOrBlank() ||
            !globalFontConfig.candidateFont.isNullOrBlank() || !globalFontConfig.commentFont.isNullOrBlank()
        val prepared = if (!hasAnyCustom) {
            PreparedEffectiveFonts(
                signature = sig,
                schemaId = effectiveSchemaId,
                binding = effectiveBinding,
                studioKeyFontName = null,
                studioKeyLabelFontName = null,
                studioCandidateFontName = null,
                studioCommentFontName = null,
                keyPair = null,
                keyLabelPair = null,
                candPair = null,
                commentPair = null,
                keyFontIsColor = false,
                keyLabelFontIsColor = false,
                candidateFontIsColor = false,
                commentFontIsColor = false,
                logSummary = "schema=$effectiveSchemaId, default",
            )
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                prepareEffectiveFonts(
                    sig = sig,
                    schemaId = effectiveSchemaId,
                    binding = effectiveBinding,
                    keyName = normKey,
                    keyLabelName = normKeyLabel,
                    candName = normCand,
                    commentName = normComment,
                    forceReload = false,
                )
            }
        }
        if (gen != asyncApplyGeneration.get()) return
        publishPreparedFonts(prepared)
    }

    private fun prepareEffectiveFonts(
        sig: String,
        schemaId: String,
        binding: SchemaFontBinding?,
        keyName: String?,
        keyLabelName: String?,
        candName: String?,
        commentName: String?,
        forceReload: Boolean,
    ): PreparedEffectiveFonts {
        if (forceReload) {
            synchronized(chainCache) { chainCache.evictAll() }
        }
        val explicit = binding?.explicit
        val bundled = binding?.bundledFonts.orEmpty()
        val bundledFiles = bundled.mapNotNull { resolveExistingRimeFont(it) }

        val keyPrimary = pickPrimaryFont(
            studio = { resolveStudioFont(keyName) },
            explicit = { resolveExistingRimeFont(explicit?.keyFont) },
            global = { resolveExistingRimeFont(globalFontConfig.keyFont) },
        )
        val keyLabelPrimary = pickPrimaryFont(
            studio = { resolveStudioFont(keyLabelName) },
            explicit = { resolveExistingRimeFont(explicit?.keyLabelFont) },
            global = { resolveExistingRimeFont(globalFontConfig.keyLabelFont) },
        )
        val candPrimary = pickPrimaryFont(
            studio = { resolveStudioFont(candName) },
            explicit = { resolveExistingRimeFont(explicit?.candidateFont) },
            global = { resolveExistingRimeFont(globalFontConfig.candidateFont) },
        )
        val commentPrimary = pickPrimaryFont(
            studio = { resolveStudioFont(commentName) },
            explicit = { resolveExistingRimeFont(explicit?.commentFont) },
            global = { resolveExistingRimeFont(globalFontConfig.commentFont) },
        )

        val keyPair = buildSlotFont(primary = keyPrimary, fallbacks = bundledFiles, includeChaiPua = false)
        val keyLabelPair = buildSlotFont(primary = keyLabelPrimary, fallbacks = bundledFiles, includeChaiPua = true)
        val candPair = buildSlotFont(primary = candPrimary, fallbacks = bundledFiles, includeChaiPua = false)
        val commentPair = buildSlotFont(primary = commentPrimary, fallbacks = bundledFiles, includeChaiPua = true)

        return PreparedEffectiveFonts(
            signature = sig,
            schemaId = schemaId,
            binding = binding,
            studioKeyFontName = keyName,
            studioKeyLabelFontName = keyLabelName,
            studioCandidateFontName = candName,
            studioCommentFontName = commentName,
            keyPair = keyPair,
            keyLabelPair = keyLabelPair,
            candPair = candPair,
            commentPair = commentPair,
            keyFontIsColor = StudioFontManager.isColorFontFile(keyPrimary),
            keyLabelFontIsColor = StudioFontManager.isColorFontFile(keyLabelPrimary),
            candidateFontIsColor = StudioFontManager.isColorFontFile(candPrimary),
            commentFontIsColor = StudioFontManager.isColorFontFile(commentPrimary),
            logSummary = "schema=$schemaId, key=${keyPrimary?.name}, label=${keyLabelPrimary?.name}, " +
                "cand=${candPrimary?.name}, comment=${commentPrimary?.name}, bundled=${bundledFiles.map { it.name }}",
        )
    }

    private fun publishPreparedFonts(prepared: PreparedEffectiveFonts) {
        activeSchemaId = prepared.schemaId
        activeSchemaBinding = prepared.binding
        studioKeyFontName = prepared.studioKeyFontName
        studioKeyLabelFontName = prepared.studioKeyLabelFontName
        studioCandidateFontName = prepared.studioCandidateFontName
        studioCommentFontName = prepared.studioCommentFontName
        lastAppliedSignature = prepared.signature
        _keyTypeface = prepared.keyPair?.first
        _keyFontFamily = prepared.keyPair?.second
        _keyLabelTypeface = prepared.keyLabelPair?.first
        _keyLabelFontFamily = prepared.keyLabelPair?.second
        _candidateTypeface = prepared.candPair?.first
        _candidateFontFamily = prepared.candPair?.second
        _commentTypeface = prepared.commentPair?.first
        _commentFontFamily = prepared.commentPair?.second
        _keyFontIsColor = prepared.keyFontIsColor
        _keyLabelFontIsColor = prepared.keyLabelFontIsColor
        _candidateFontIsColor = prepared.candidateFontIsColor
        _commentFontIsColor = prepared.commentFontIsColor
        _keyBoldTypeface = null
        fontRevision++
        Log.d(TAG, "Effective fonts updated: ${prepared.logSummary}")
    }

    /**
     * 按当前激活方案切换其所属方案包自带的字体配置与 `rime/fonts/` 字根字体回退链。
     * 无自定义字体的方案传 null，直接回退零开销默认路径。
     */
    fun setActiveSchemaFonts(schemaId: String, binding: SchemaFontBinding?) {
        if (!initialized) return
        if (schemaId == activeSchemaId && binding == activeSchemaBinding) return
        asyncApplyGeneration.incrementAndGet()
        activeSchemaId = schemaId
        activeSchemaBinding = binding
        rebuildEffectiveFonts(forceReload = false)
    }

    /**
     * 同步视觉工坊自定义字体覆盖层；支持 `studio_fonts/` 与 `rime/fonts/`（`rime:` 前缀）。
     * 即使设置了全局美化字体，仍通过多字体回退链保留当前形码方案的字根 PUA 字体与内置 ChaiPUA。
     */
    fun setStudioFontOverride(
        keyFontFile: String?,
        candidateFontFile: String?,
        commentFontFile: String?,
        keyLabelFontFile: String? = null,
        forceReload: Boolean = false,
    ) {
        if (!initialized) return
        asyncApplyGeneration.incrementAndGet()
        studioKeyFontName = keyFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioKeyLabelFontName = keyLabelFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioCandidateFontName = candidateFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioCommentFontName = commentFontFile?.trim()?.takeIf { it.isNotEmpty() }
        rebuildEffectiveFonts(forceReload = forceReload)
    }

    private fun rebuildEffectiveFonts(forceReload: Boolean) {
        val sig = computeFontsSignature(
            globalFontConfig,
            activeSchemaId,
            activeSchemaBinding,
            studioKeyFontName,
            studioKeyLabelFontName,
            studioCandidateFontName,
            studioCommentFontName,
        )
        if (!forceReload && sig == lastAppliedSignature) return
        val prepared = prepareEffectiveFonts(
            sig = sig,
            schemaId = activeSchemaId,
            binding = activeSchemaBinding,
            keyName = studioKeyFontName,
            keyLabelName = studioKeyLabelFontName,
            candName = studioCandidateFontName,
            commentName = studioCommentFontName,
            forceReload = forceReload,
        )
        publishPreparedFonts(prepared)
    }

    /**
     * 构造单个槽位的 Typeface + FontFamily。
     * - 若主字体和方案自带字体均为空，直接返回 null（沿用默认 FontFamily.Default / chaiPuaFontFamily，零开销）。
     * - Android 10+ 通过 [Typeface.CustomFallbackBuilder] 串接主字体 -> 方案自带字体 -> ChaiPUA -> 系统默认，
     *   避免 PUA 字根字体缺普通汉字、或美化主字体把形码字根覆盖成豆腐块。
     */
    private fun buildSlotFont(
        primary: File?,
        fallbacks: List<File>,
        includeChaiPua: Boolean,
    ): Pair<Typeface, FontFamily>? {
        val ordered = ArrayList<File>(1 + fallbacks.size)
        val seenPaths = HashSet<String>()
        if (primary != null && seenPaths.add(primary.absolutePath)) ordered.add(primary)
        for (f in fallbacks) {
            if (seenPaths.add(f.absolutePath)) ordered.add(f)
        }
        if (ordered.isEmpty()) return null

        val cacheKey = ordered.joinToString("|") { "${it.absolutePath}:${it.lastModified()}:${it.length()}" } +
            if (includeChaiPua) "|chai" else "|plain"
        synchronized(chainCache) { chainCache.get(cacheKey) }?.let { return it }

        val tf = buildFallbackTypeface(ordered, includeChaiPua) ?: return null
        val pair = tf to FontFamily(tf)
        synchronized(chainCache) { chainCache.put(cacheKey, pair) }
        return pair
    }

    private fun buildFallbackTypeface(orderedFiles: List<File>, includeChaiPua: Boolean): Typeface? {
        if (AndroidPlatform.fontFamilyBuilder) {
            val built = runCatching {
                var builder: Typeface.CustomFallbackBuilder? = null
                for (file in orderedFiles) {
                    val family = runCatching {
                        val f = android.graphics.fonts.Font.Builder(file).build()
                        android.graphics.fonts.FontFamily.Builder(f).build()
                    }.onFailure {
                        Log.w(TAG, "Skip unreadable font in fallback chain: ${file.name}", it)
                    }.getOrNull() ?: continue
                    if (builder == null) {
                        builder = Typeface.CustomFallbackBuilder(family)
                    } else {
                        builder.addCustomFallback(family)
                    }
                }
                if (builder == null) return@runCatching null
                if (includeChaiPua) {
                    runCatching {
                        val chai = android.graphics.fonts.Font.Builder(assetManager, CHAI_PUA_FONT).build()
                        builder.addCustomFallback(android.graphics.fonts.FontFamily.Builder(chai).build())
                    }
                }
                builder.setSystemFallback("sans-serif").build()
            }.onFailure {
                Log.w(TAG, "CustomFallbackBuilder failed, falling back to single font", it)
            }.getOrNull()
            if (built != null) return built
        }
        for (file in orderedFiles) {
            val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
            if (tf != null) return tf
        }
        return null
    }

    private fun resolveStudioFont(name: String?): File? {
        if (name.isNullOrBlank()) return null
        val trimmed = name.trim()
        if (trimmed.startsWith(StudioFontManager.RIME_FONT_PREFIX)) {
            val rel = trimmed.removePrefix(StudioFontManager.RIME_FONT_PREFIX)
            if (rel.isBlank() || '/' in rel || '\\' in rel || ".." in rel) return null
            return File(File(rimeDir, "fonts"), rel).takeIf { it.isFile }
        }
        if ('/' in trimmed || '\\' in trimmed || ".." in trimmed) return null
        val studioFile = File(File(filesDir, StudioFontManager.DIR_NAME), trimmed)
        if (studioFile.isFile) return studioFile
        return File(File(rimeDir, "fonts"), trimmed).takeIf { it.isFile }
    }

    private fun resolveExistingRimeFont(fontPath: String?): File? {
        if (fontPath.isNullOrBlank()) return null
        val file = resolveFontPath(fontPath.trim())
        if (!file.isFile) {
            Log.w(TAG, "Font file not found: ${file.absolutePath}")
            return null
        }
        return file
    }

    /**
     * 解析字体路径为 File 对象。
     * 支持四种格式：
     * - 绝对路径（以 / 开头）：相对于应用数据根目录，如 /fonts/myfont.ttf → files/fonts/myfont.ttf
     * - rime/ 开头：相对于应用数据根目录，如 rime/fonts/myfont.ttf → files/rime/fonts/myfont.ttf
     * - 其他相对路径（包含 /）：相对于 rime/ 目录，如 fonts/myfont.ttf → files/rime/fonts/myfont.ttf
     * - 仅文件名（不包含 /）：优先在 rime/ 目录查找，若不存在则回退 rime/fonts/ 目录
     */
    private fun resolveFontPath(fontPath: String): File {
        return when {
            fontPath.startsWith("/") -> File(filesDir, fontPath.removePrefix("/"))
            fontPath.startsWith("rime/") -> File(filesDir, fontPath)
            fontPath.contains("/") -> File(rimeDir, fontPath)
            else -> {
                val direct = File(rimeDir, fontPath)
                if (direct.isFile) direct else File(File(rimeDir, "fonts"), fontPath)
            }
        }
    }
}

/**
 * 彩色字体单色化染色修饰符：
 * - [enabled] 为 false 时零开销透传，完整保留彩色字体的原始多色字形；
 * - [enabled] 为 true 时通过离屏层 + [BlendMode.SrcIn] 将彩色字形统一按 [tintColor]（含透明度）重新着色。
 * 调用处配合将 Text 的 color 设为 `tintColor.copy(alpha = 1f)`，避免非彩色回退字形与 SrcIn 二次叠乘透明度。
 */
internal fun Modifier.colorFontTint(tintColor: Color, enabled: Boolean): Modifier {
    if (!enabled) return this
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            drawRect(color = tintColor, blendMode = BlendMode.SrcIn)
        }
}

private val studioPreeditFontCache = LruCache<String, FontFamily>(4)

/** 视觉工坊编码区独立字体（Cj CandidateBar.kt:2034-2051）：按文件名解析 `studio_fonts/` 或 `rime:` 前缀的方案字体。 */
@Composable
internal fun rememberStudioPreeditFontFamily(fileName: String?): FontFamily? {
    val context = LocalContext.current
    val clean = fileName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return remember(context, clean) {
        synchronized(studioPreeditFontCache) { studioPreeditFontCache.get(clean) } ?: runCatching {
            val file = StudioFontManager.resolveFile(context, clean) ?: return@runCatching null
            val tf = Typeface.createFromFile(file) ?: return@runCatching null
            FontFamily(tf).also { ff ->
                synchronized(studioPreeditFontCache) { studioPreeditFontCache.put(clean, ff) }
            }
        }.getOrNull()
    }
}
