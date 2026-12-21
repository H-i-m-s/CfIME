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
import com.kingzcheung.xime.settings.StudioFontManager
import java.io.File

/**
 * 字体管理器，管理键盘相关字体的加载、缓存与视觉工坊字体覆盖层。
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

    /** 按键主字 FontFamily（读取 fontRevision 以便换字体后 Compose 立即重组） */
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
        globalFontConfig = config
        rebuildEffectiveFonts(forceReload = false)
    }

    /**
     * 同步视觉工坊自定义字体覆盖层；支持 `studio_fonts/` 与 `rime/fonts/`（`rime:` 前缀）。
     * 即使设置了全局美化字体，仍通过多字体回退链保留内置 ChaiPUA。
     */
    fun setStudioFontOverride(
        keyFontFile: String?,
        candidateFontFile: String?,
        commentFontFile: String?,
        keyLabelFontFile: String? = null,
        forceReload: Boolean = false,
    ) {
        if (!initialized) return
        studioKeyFontName = keyFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioKeyLabelFontName = keyLabelFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioCandidateFontName = candidateFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioCommentFontName = commentFontFile?.trim()?.takeIf { it.isNotEmpty() }
        rebuildEffectiveFonts(forceReload = forceReload)
    }

    private fun computeSignature(): String = buildString {
        append(globalFontConfig.hashCode()).append('|')
        append(studioKeyFontName.orEmpty()).append(',')
        append(studioKeyLabelFontName.orEmpty()).append(',')
        append(studioCandidateFontName.orEmpty()).append(',')
        append(studioCommentFontName.orEmpty())
    }

    private fun rebuildEffectiveFonts(forceReload: Boolean) {
        val sig = computeSignature()
        if (!forceReload && sig == lastAppliedSignature) return
        val prepared = prepareEffectiveFonts(sig = sig, forceReload = forceReload)
        publishPreparedFonts(prepared)
    }

    /** 不可变字体构建结果。 */
    private data class PreparedEffectiveFonts(
        val signature: String,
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

    private fun prepareEffectiveFonts(sig: String, forceReload: Boolean): PreparedEffectiveFonts {
        if (forceReload) {
            synchronized(chainCache) { chainCache.evictAll() }
        }
        val keyPrimary = resolveStudioFont(studioKeyFontName)
            ?: resolveExistingRimeFont(globalFontConfig.keyFont)
        val keyLabelPrimary = resolveStudioFont(studioKeyLabelFontName)
            ?: resolveExistingRimeFont(globalFontConfig.keyLabelFont)
        val candPrimary = resolveStudioFont(studioCandidateFontName)
            ?: resolveExistingRimeFont(globalFontConfig.candidateFont)
        val commentPrimary = resolveStudioFont(studioCommentFontName)
            ?: resolveExistingRimeFont(globalFontConfig.commentFont)

        val keyPair = buildSlotFont(primary = keyPrimary, includeChaiPua = false)
        val keyLabelPair = buildSlotFont(primary = keyLabelPrimary, includeChaiPua = true)
        val candPair = buildSlotFont(primary = candPrimary, includeChaiPua = false)
        val commentPair = buildSlotFont(primary = commentPrimary, includeChaiPua = true)

        return PreparedEffectiveFonts(
            signature = sig,
            keyPair = keyPair,
            keyLabelPair = keyLabelPair,
            candPair = candPair,
            commentPair = commentPair,
            keyFontIsColor = StudioFontManager.isColorFontFile(keyPrimary),
            keyLabelFontIsColor = StudioFontManager.isColorFontFile(keyLabelPrimary),
            candidateFontIsColor = StudioFontManager.isColorFontFile(candPrimary),
            commentFontIsColor = StudioFontManager.isColorFontFile(commentPrimary),
            logSummary = "key=${keyPrimary?.name}, label=${keyLabelPrimary?.name}, " +
                "cand=${candPrimary?.name}, comment=${commentPrimary?.name}",
        )
    }

    private fun publishPreparedFonts(prepared: PreparedEffectiveFonts) {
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
     * 构造单个槽位的 Typeface + FontFamily。
     * - 若主字体为空，直接返回 null（沿用默认 FontFamily.Default / chaiPuaFontFamily，零开销）。
     * - Android 10+ (API 29+) 通过 [Typeface.CustomFallbackBuilder] 串接主字体 -> ChaiPUA -> 系统默认，
     *   避免 PUA 字根字体缺普通汉字、或美化主字体把形码字根覆盖成豆腐块。
     */
    private fun buildSlotFont(
        primary: File?,
        includeChaiPua: Boolean,
    ): Pair<Typeface, FontFamily>? {
        if (primary == null) return null
        val cacheKey = "${primary.absolutePath}:${primary.lastModified()}:${primary.length()}" +
            if (includeChaiPua) "|chai" else "|plain"
        synchronized(chainCache) { chainCache.get(cacheKey) }?.let { return it }

        val tf = buildFallbackTypeface(primary, includeChaiPua) ?: return null
        val pair = tf to FontFamily(tf)
        synchronized(chainCache) { chainCache.put(cacheKey, pair) }
        return pair
    }

    private fun buildFallbackTypeface(primary: File, includeChaiPua: Boolean): Typeface? {
        if (AndroidPlatform.fontFamilyBuilder) {
            val family = runCatching {
                val f = android.graphics.fonts.Font.Builder(primary).build()
                android.graphics.fonts.FontFamily.Builder(f).build()
            }.onFailure {
                Log.w(TAG, "Skip unreadable font in fallback chain: ${primary.name}", it)
            }.getOrNull()
            if (family != null) {
                val built = runCatching {
                    val builder = Typeface.CustomFallbackBuilder(family)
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
        }
        return runCatching { Typeface.createFromFile(primary) }.getOrNull()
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
