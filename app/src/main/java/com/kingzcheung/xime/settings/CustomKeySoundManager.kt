package com.kingzcheung.xime.settings

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 自定义按键音效槽位（全局兜底 + 兼容旧版 4 槽位 ZIP 音效包）。
 *
 * 格式规范（[CustomKeySoundManager] 统一校验）：
 * - 支持格式：`.wav`（推荐，PCM 16-bit，44.1kHz / 48kHz）、`.ogg`、`.mp3`、`.m4a`
 * - 单文件大小：≤ 1 MB（匹配 Android SoundPool 单音频 1 MB 解码缓存上限）
 * - 单文件时长：≤ 3 秒（普通敲击音建议 30-250 ms，兼容钢琴等带自然延音的乐器音效包）
 * - 音频时长：≤ 1500 ms（建议 30-250 ms 短促按键音）
 * - `.zip` 音效包支持内置 `manifest.json`（完整保存单键音效映射），也兼容旧版 `standard/space/delete/enter` 命名包
 */
enum class CustomKeySoundSlot(
    val key: String,
    val label: String,
    val description: String,
    val zipAliases: Set<String>,
) {
    STANDARD(
        key = "standard",
        label = "默认通用按键音",
        description = "未单独设置音效的按键共用此音色",
        zipAliases = setOf("standard", "normal", "key", "default", "kbsdefault"),
    ),
    SPACE(
        key = "space",
        label = "空格键音",
        description = "未单独设置时自动复用默认通用按键音",
        zipAliases = setOf("space", "spacebar", "kbs32"),
    ),
    DELETE(
        key = "delete",
        label = "删除键音",
        description = "退格与连删音效，未设置时复用默认通用按键音",
        zipAliases = setOf("delete", "backspace", "del", "kbs8"),
    ),
    ENTER(
        key = "enter",
        label = "回车键音",
        description = "回车、发送与剪贴板上屏音效，未设置时复用默认通用按键音",
        zipAliases = setOf("enter", "return", "kbs13"),
    );

    companion object {
        fun fromKey(key: String): CustomKeySoundSlot? = entries.firstOrNull { it.key == key }

        fun matchZipBaseName(baseName: String): CustomKeySoundSlot? {
            val clean = baseName.trim().lowercase(Locale.US)
            return entries.firstOrNull { clean in it.zipAliases }
        }
    }
}

data class CustomKeySoundSlotInfo(
    val slot: CustomKeySoundSlot,
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long?,
)

/** 单个按键绑定的自定义音频记录（多个按键复用同一音频时共享同一 [fileName]）。 */
data class CustomKeySoundEntry(
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long?,
)

sealed class CustomKeySoundValidation {
    data class Valid(val normalizedExt: String) : CustomKeySoundValidation()
    data class Invalid(val reason: String) : CustomKeySoundValidation()
}

data class CustomSoundPackImportResult(
    val importedSlots: List<CustomKeySoundSlot>,
    val importedKeyCount: Int = 0,
    val skippedReasons: List<String>,
    val packId: String = "",
    val packName: String = "",
)

data class CustomKeySoundPack(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val slots: Map<CustomKeySoundSlot, CustomKeySoundSlotInfo>,
    val keySounds: Map<String, CustomKeySoundEntry> = emptyMap(),
) {
    val totalConfiguredCount: Int get() = slots.size + keySounds.size
}

/**
 * 自定义按键音效接口与本地多方案存储管理。
 *
 * 每套方案的音频文件独立保存在 `filesDir/custom_key_sounds/packs/<packId>/` 下，
 * 同一音频按内容摘要去重保存（`aud_<hash>.<ext>`），多个按键复用同一音频时零冗余磁盘与解码内存；
 * 方案列表、当前激活方案 ID 与变更版本号保存在 `SettingsPreferences` 中，供 `FeedbackManager` 即时热重载。
 */
object CustomKeySoundManager {
    const val STYLE_CUSTOM = "custom"
    const val KEY_CUSTOM_SOUND_REVISION = "custom_key_sound_revision"
    private const val KEY_CUSTOM_SOUND_PACKS_V2 = "custom_key_sound_packs_v2"
    private const val DIR_NAME = "custom_key_sounds"
    private const val PACKS_DIR_NAME = "packs"
    private const val MANIFEST_FILE_NAME = "manifest.json"

    /** 支持的音频扩展名（小写，不含点）。 */
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("wav", "ogg", "mp3", "m4a")

    /** 支持的 MIME 类型前缀或精确值。 */
    val SUPPORTED_MIME_TYPES: Array<String> = arrayOf(
        "audio/wav",
        "audio/x-wav",
        "audio/ogg",
        "application/ogg",
        "audio/mpeg",
        "audio/mp4",
        "audio/x-m4a",
        "audio/*",
    )

    /** 单文件最大体积：1 MB（贴合 Android SoundPool 单个样本 1 MB 解码缓冲区上限）。 */
    const val MAX_FILE_BYTES: Long = 1024L * 1024L

    /** 单文件最大时长：3 秒（兼容钢琴等带延音的乐器音效包；普通敲击音仍建议 30-250 ms）。 */
    const val MAX_DURATION_MS: Long = 3000L

    /** ZIP 音效包最大体积：12 MB（支持 26 键全独立钢琴 WAV 等大型自定义音效包）。 */
    const val MAX_PACK_ZIP_BYTES: Long = 12L * 1024L * 1024L

    /** ZIP 音效包条目数与累计展开字节上限（导出与导入共用）。 */
    const val MAX_PACK_ENTRIES: Int = 256
    const val MAX_PACK_UNCOMPRESSED_BYTES: Long = 16L * 1024L * 1024L

    internal fun sanitizeAudioLeafName(raw: String?): String? {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean.contains('/') || clean.contains('\\') || clean.contains("..") || clean.startsWith('.')) return null
        return clean
    }

    private fun resolveSafeAudioFile(dir: File, rawFileName: String?): File? {
        val leaf = sanitizeAudioLeafName(rawFileName) ?: return null
        val file = File(dir, leaf)
        val ok = runCatching {
            file.canonicalFile.path.startsWith(dir.canonicalPath + File.separator)
        }.getOrDefault(false)
        return if (ok) file else null
    }

    /** 面向用户与皮肤作者公开声明的格式规范摘要。 */
    const val FORMAT_REQUIREMENT_TEXT: String =
        "格式要求：支持 WAV（推荐，PCM 16-bit / 44.1kHz 或 48kHz）、OGG、MP3、M4A；单文件 ≤ 1 MB，时长 ≤ 3 秒（普通敲击音建议 30-250 ms，兼容钢琴等延音音效）。\n" +
            "ZIP 音效包支持直接导出/导入整套单键与默认音效方案（≤ 12 MB），同时兼容旧版 standard/space/delete/enter 命名压缩包。"

    fun soundDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun packDir(context: Context, packId: String): File {
        val safeId = sanitizePackId(packId)
        return File(File(soundDir(context), PACKS_DIR_NAME), safeId).apply { mkdirs() }
    }

    internal fun sanitizePackId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
        return cleaned.ifBlank { "pack_${System.currentTimeMillis()}" }
    }

    /**
     * 将按键事件名、按钮标签或工作室 keyId 统一规范化为稳定的单键音效 keyId，
     * 保证在工作室「单键音效」里配置的键位与实盘敲击 `onKeyPressDown` 一一命中。
     * 具体标点/符号（? ！ ℃ 等）没有别名时按码位生成 `sym_<hex>`（见 [symbolSoundKey]）；
     * 符号页的「符号格」（`_symbol_cell`）按整体归到 `symbol` 角色，与 `!@#` 符号键、符号格按下时查同一个键。
     */
    fun normalizeSoundKeyId(rawKey: String?): String {
        val trimmed = rawKey?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return when (trimmed.lowercase(Locale.US)) {
            "backspace", "del", "⌫", "删除" -> "delete"
            "return", "↵", "回车", "发送", "搜索", "完成", "确定", "前往", "下一步", "换行" -> "enter"
            "spacebar", "空格" -> "space"
            "⇧", "大写" -> "shift"
            ",", "，" -> "comma"
            ".", "。" -> "period"
            "@" -> "at"
            "!@#", "符号", "mode_change", "_symbol_cell", "符号格" -> "symbol"
            "123", "数字" -> "number"
            "ime_switch", "lang", "中/英", "中英", "语言", "切换语言" -> "language"
            "clear", "重输" -> "reset"
            "abc", "返回", "return_main" -> "back"
            "一" -> "stroke_h"
            "丨" -> "stroke_s"
            "丿" -> "stroke_p"
            "丶" -> "stroke_n"
            "乛" -> "stroke_z"
            "*" -> "stroke_star"
            "分词" -> "stroke_split"
            else -> {
                val lower = trimmed.lowercase(Locale.US)
                if (lower.length in 1..24 && lower.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' || it == ';' }) {
                    lower
                } else {
                    symbolSoundKey(trimmed) ?: lower.replace(Regex("[^a-z0-9_;-]"), "").take(24)
                }
            }
        }
    }

    /**
     * 标点/符号类按键的规范键：每个码位都不是字母、数字、空白或控制符（? ！ ℃ × → （） …… 等）时，
     * 按码位拼成 `sym_<hex>[_<hex>...]`，保证非空且稳定；超过四个码位不认（键名限 24 字符）。
     * 汉字、假名在 Unicode 里是字母，不会落到这里。
     */
    private fun symbolSoundKey(raw: String): String? {
        val codePoints = ArrayList<Int>(4)
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            if (Character.isLetterOrDigit(cp) || Character.isWhitespace(cp) || Character.isISOControl(cp)) return null
            if (codePoints.size == 4) return null
            codePoints += cp
            i += Character.charCount(cp)
        }
        if (codePoints.isEmpty()) return null
        return codePoints.joinToString("_", prefix = "sym_") { Integer.toHexString(it) }
    }

    /** 符号字符归一出的命名键（`*` 在符号页和笔画通配键共用 `stroke_star`）。 */
    private val SYMBOL_ROLE_FALLBACK_KEYS = setOf("comma", "period", "at", "stroke_star")

    /**
     * 是否为符号类按键的规范键：`sym_*`，以及由标点字符归一来的 `comma`、`period`、`at`、`stroke_star`。
     * 这类键没单独设音效时按 `symbol` 角色播放：符号格整体设的音效对每个标点都生效，具体标点设了就用具体那条。
     */
    fun isSymbolSoundKey(normKey: String): Boolean = normKey.startsWith("sym_") || normKey in SYMBOL_ROLE_FALLBACK_KEYS

    internal fun defaultPackNameFromZip(displayName: String?): String {
        val base = displayName?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.substringBeforeLast('.')?.trim().orEmpty()
        return base.take(32).ifBlank { "导入音效包" }
    }

    internal fun uniquePackName(baseName: String, existingNames: Collection<String>): String {
        val clean = baseName.trim().take(32).ifBlank { "自定义音效" }
        val existing = existingNames.map { it.trim() }.toSet()
        if (clean !in existing) return clean
        var idx = 2
        while ("$clean $idx" in existing) idx++
        return "$clean $idx"
    }

    internal fun contentAudioFileName(bytes: ByteArray, ext: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = buildString(16) {
            for (i in 0 until 8) {
                append(String.format(Locale.US, "%02x", digest[i]))
            }
        }
        return "aud_${hex}.${ext.lowercase(Locale.US)}"
    }

    /**
     * 校验待导入音频文件名、体积与（可选）时长。纯函数，便于单元测试。
     */
    fun validateAudioFile(
        fileName: String?,
        sizeBytes: Long,
        durationMs: Long? = null,
    ): CustomKeySoundValidation {
        if (sizeBytes <= 0L) return CustomKeySoundValidation.Invalid("音频文件为空，请选择有效文件")
        if (sizeBytes > MAX_FILE_BYTES) {
            return CustomKeySoundValidation.Invalid(
                "音频文件超过 ${MAX_FILE_BYTES / 1024} KB 上限（当前 ${(sizeBytes + 1023) / 1024} KB），请裁剪或压缩后再导入"
            )
        }
        val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US).orEmpty()
        if (ext !in SUPPORTED_EXTENSIONS) {
            return CustomKeySoundValidation.Invalid(
                "不支持的音频格式（仅支持 WAV、OGG、MP3、M4A）"
            )
        }
        if (durationMs != null && durationMs > MAX_DURATION_MS) {
            return CustomKeySoundValidation.Invalid(
                "音频时长超过 ${String.format(Locale.US, "%.1f", MAX_DURATION_MS / 1000.0)} 秒（当前 ${String.format(Locale.US, "%.2f", durationMs / 1000.0)} 秒），请适当裁剪后再导入"
            )
        }
        return CustomKeySoundValidation.Valid(ext)
    }

    /** 按文件真实字节头嗅探音频格式，兼容第三方音效包把 OGG/MP3 改后缀成 .wav 的常见情况。 */
    fun detectAudioExtension(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        return when {
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'A'.code.toByte() &&
                bytes[10] == 'V'.code.toByte() && bytes[11] == 'E'.code.toByte() -> "wav"
            bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() &&
                bytes[2] == 'g'.code.toByte() && bytes[3] == 'S'.code.toByte() -> "ogg"
            (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
                (bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0) -> "mp3"
            bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte() -> "m4a"
            else -> null
        }
    }

    /** 校验音频字节头，拦截把非音频文件强行改后缀的情况；若内容本身是受支持的音频（如伪 WAV 实为 OGG）则放行。 */
    fun hasPlausibleAudioHeader(bytes: ByteArray, ext: String): Boolean {
        val detected = detectAudioExtension(bytes) ?: return false
        return detected == ext.lowercase(Locale.US) || detected in SUPPORTED_EXTENSIONS
    }

    fun listPacks(context: Context): List<CustomKeySoundPack> {
        val state = readOrMigrateState(context)
        return state.packs.map { record ->
            val dir = packDir(context, record.id)
            CustomKeySoundPack(
                id = record.id,
                name = record.name,
                createdAtMs = record.createdAtMs,
                slots = resolveSlotsInDir(dir, record.slots),
                keySounds = resolveKeySoundsInDir(dir, record.keySounds),
            )
        }
    }

    fun activePackId(context: Context): String? {
        val state = readOrMigrateState(context)
        val active = state.activeId
        return when {
            active != null && state.packs.any { it.id == active } -> active
            state.packs.isNotEmpty() -> state.packs.first().id
            else -> null
        }
    }

    fun activePack(context: Context): CustomKeySoundPack? {
        val packs = listPacks(context)
        if (packs.isEmpty()) return null
        val id = activePackId(context)
        return packs.firstOrNull { it.id == id } ?: packs.first()
    }

    fun selectPack(context: Context, packId: String): Boolean {
        val state = readOrMigrateState(context)
        if (state.packs.none { it.id == packId }) return false
        if (state.activeId == packId) return true
        writeStateAndBumpRevision(context, state.copy(activeId = packId))
        return true
    }

    fun createPack(context: Context, requestedName: String, activate: Boolean = true): CustomKeySoundPack {
        val state = readOrMigrateState(context)
        val id = "pack_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}"
        val name = uniquePackName(requestedName, state.packs.map { it.name })
        val created = System.currentTimeMillis()
        packDir(context, id)
        val record = StoredPackRecord(
            id = id,
            name = name,
            createdAtMs = created,
            slots = JSONObject(),
            keySounds = JSONObject(),
        )
        val nextPacks = state.packs + record
        val nextActive = if (activate || state.activeId == null) id else state.activeId
        writeStateAndBumpRevision(context, StoredPacksState(nextActive, nextPacks))
        return CustomKeySoundPack(id = id, name = name, createdAtMs = created, slots = emptyMap(), keySounds = emptyMap())
    }

    /** 将当前方案的默认槽位与单键音效完整克隆另存为一套新的命名方案，并自动切换生效。 */
    fun saveActiveAsNewPack(context: Context, requestedName: String): CustomKeySoundPack {
        val state = readOrMigrateState(context)
        val sourceRecord = state.packs.firstOrNull { it.id == state.activeId } ?: state.packs.firstOrNull()
        val id = "pack_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}"
        val name = uniquePackName(requestedName, state.packs.map { it.name })
        val created = System.currentTimeMillis()
        val targetDir = packDir(context, id)
        val clonedSlots = JSONObject()
        val clonedKeys = JSONObject()
        if (sourceRecord != null) {
            val sourceDir = packDir(context, sourceRecord.id)
            val copiedFiles = mutableSetOf<String>()
            fun copyAudio(fileName: String): Boolean {
                val srcFile = File(sourceDir, fileName)
                if (!srcFile.exists() || srcFile.length() <= 0L) return false
                if (copiedFiles.add(fileName)) {
                    srcFile.copyTo(File(targetDir, fileName), overwrite = true)
                }
                return true
            }
            for (slot in CustomKeySoundSlot.entries) {
                val obj = sourceRecord.slots.optJSONObject(slot.key) ?: continue
                val fileName = obj.optString("file").takeIf { it.isNotBlank() } ?: continue
                if (copyAudio(fileName)) clonedSlots.put(slot.key, JSONObject(obj.toString()))
            }
            val keyIter = sourceRecord.keySounds.keys()
            while (keyIter.hasNext()) {
                val k = keyIter.next()
                val obj = sourceRecord.keySounds.optJSONObject(k) ?: continue
                val fileName = obj.optString("file").takeIf { it.isNotBlank() } ?: continue
                if (copyAudio(fileName)) clonedKeys.put(k, JSONObject(obj.toString()))
            }
        }
        val newRecord = StoredPackRecord(
            id = id,
            name = name,
            createdAtMs = created,
            slots = clonedSlots,
            keySounds = clonedKeys,
        )
        writeStateAndBumpRevision(context, StoredPacksState(id, state.packs + newRecord))
        return CustomKeySoundPack(
            id = id,
            name = name,
            createdAtMs = created,
            slots = resolveSlotsInDir(targetDir, clonedSlots),
            keySounds = resolveKeySoundsInDir(targetDir, clonedKeys),
        )
    }

    fun renamePack(context: Context, packId: String, newName: String): Boolean {
        val clean = newName.trim().take(32)
        if (clean.isEmpty()) return false
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return false
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = nextPacks[idx].copy(name = clean)
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
        return true
    }

    fun deletePack(context: Context, packId: String): Boolean {
        val state = readOrMigrateState(context)
        val target = state.packs.firstOrNull { it.id == packId } ?: return false
        packDir(context, target.id).deleteRecursively()
        val remaining = state.packs.filterNot { it.id == packId }
        val nextActive = when {
            state.activeId != packId && remaining.any { it.id == state.activeId } -> state.activeId
            remaining.isNotEmpty() -> remaining.first().id
            else -> null
        }
        writeStateAndBumpRevision(context, StoredPacksState(nextActive, remaining))
        return true
    }

    fun listConfiguredSlots(context: Context): Map<CustomKeySoundSlot, CustomKeySoundSlotInfo> {
        return activePack(context)?.slots.orEmpty()
    }

    fun listKeySounds(context: Context): Map<String, CustomKeySoundEntry> {
        return activePack(context)?.keySounds.orEmpty()
    }

    /** 列出当前激活方案内已导入的所有去重音频条目（含通用槽位与单键音频），方便在单键音效面板一键复用。 */
    fun listUniqueAudioEntriesInActivePack(context: Context): List<CustomKeySoundEntry> {
        val pack = activePack(context) ?: return emptyList()
        val byFile = linkedMapOf<String, CustomKeySoundEntry>()
        for (slotInfo in pack.slots.values) {
            byFile.putIfAbsent(
                slotInfo.fileName,
                CustomKeySoundEntry(
                    fileName = slotInfo.fileName,
                    displayName = slotInfo.displayName,
                    sizeBytes = slotInfo.sizeBytes,
                    durationMs = slotInfo.durationMs,
                ),
            )
        }
        for (entry in pack.keySounds.values) {
            byFile.putIfAbsent(entry.fileName, entry)
        }
        return byFile.values.toList()
    }

    fun hasAnyConfiguredSound(context: Context): Boolean {
        val pack = activePack(context) ?: return false
        return pack.slots.isNotEmpty() || pack.keySounds.isNotEmpty()
    }

    fun resolveSlotFile(context: Context, slot: CustomKeySoundSlot): File? {
        val pack = activePack(context) ?: return null
        val info = pack.slots[slot] ?: return null
        return File(packDir(context, pack.id), info.fileName).takeIf { it.exists() && it.length() > 0L }
    }

    fun resolveKeySoundFile(context: Context, keyId: String): File? {
        val norm = normalizeSoundKeyId(keyId)
        if (norm.isEmpty()) return null
        val pack = activePack(context) ?: return null
        val entry = pack.keySounds[norm] ?: return null
        return File(packDir(context, pack.id), entry.fileName).takeIf { it.exists() && it.length() > 0L }
    }

    fun resolveAudioFile(context: Context, fileName: String): File? {
        val pack = activePack(context) ?: return null
        if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return null
        return File(packDir(context, pack.id), fileName).takeIf { it.exists() && it.length() > 0L }
    }

    internal data class ActivePackAudioSnapshot(
        val slots: Map<CustomKeySoundSlot, File>,
        val keySounds: Map<String, File>,
    )

    /** 一次性读取当前激活方案的全部槽位与单键音频路径，避免逐键重复解析 JSON 与枚举磁盘。 */
    internal fun resolveActivePackAudioSnapshot(context: Context): ActivePackAudioSnapshot {
        val pack = activePack(context) ?: return ActivePackAudioSnapshot(emptyMap(), emptyMap())
        val dir = packDir(context, pack.id)
        val fileCache = HashMap<String, File?>()
        fun resolveInDir(fileName: String): File? {
            if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return null
            return fileCache.getOrPut(fileName) {
                File(dir, fileName).takeIf { it.isFile && it.length() > 0L }
            }
        }
        val slots = LinkedHashMap<CustomKeySoundSlot, File>()
        for ((slot, info) in pack.slots) {
            resolveInDir(info.fileName)?.let { slots[slot] = it }
        }
        val keys = LinkedHashMap<String, File>()
        for ((keyId, entry) in pack.keySounds) {
            val norm = normalizeSoundKeyId(keyId)
            if (norm.isNotEmpty()) {
                resolveInDir(entry.fileName)?.let { keys[norm] = it }
            }
        }
        return ActivePackAudioSnapshot(slots, keys)
    }

    /**
     * 导入单个音频文件到当前方案的指定全局槽位（若尚未建方案则自动新建一套）。
     */
    fun importFromUri(context: Context, slot: CustomKeySoundSlot, uri: Uri): CustomKeySoundSlotInfo {
        val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "custom.wav"
        val bytes = context.contentResolver.openInputStream(uri)?.use { readBounded(it, MAX_FILE_BYTES + 1L) }
            ?: throw IllegalArgumentException("无法读取所选音频文件")
        return importBytes(context, slot, displayName, bytes)
    }

    fun importBytes(
        context: Context,
        slot: CustomKeySoundSlot,
        displayName: String,
        bytes: ByteArray,
        targetPackId: String? = null,
    ): CustomKeySoundSlotInfo {
        val validatedExt = validateAndSniffAudio(displayName, bytes)
        val ensuredPackId = ensurePackId(context, targetPackId)
        val latestState = readOrMigrateState(context)
        val packIdx = latestState.packs.indexOfFirst { it.id == ensuredPackId }
        if (packIdx < 0) throw IllegalStateException("找不到目标自定义音效方案")

        val dir = packDir(context, ensuredPackId)
        val (storedFileName, storedFile, durationMs) = writeValidatedDedupAudio(dir, displayName, bytes, validatedExt)

        val updatedSlots = JSONObject(latestState.packs[packIdx].slots.toString())
        updatedSlots.put(
            slot.key,
            JSONObject().apply {
                put("file", storedFileName)
                put("name", displayName)
                if (durationMs != null && durationMs > 0L) put("dur", durationMs)
            },
        )
        val updatedRecord = latestState.packs[packIdx].copy(slots = updatedSlots)
        val nextPacks = latestState.packs.toMutableList()
        nextPacks[packIdx] = updatedRecord
        writeStateAndBumpRevision(context, latestState.copy(packs = nextPacks))
        gcUnusedPackAudioFiles(dir, updatedRecord)
        return CustomKeySoundSlotInfo(
            slot = slot,
            fileName = storedFileName,
            displayName = displayName,
            sizeBytes = storedFile.length(),
            durationMs = durationMs,
        )
    }

    /** 导入音频到指定单键（任何按键均可独立设置；若尚未建方案则自动新建一套）。 */
    fun importKeySoundFromUri(context: Context, keyId: String, uri: Uri): CustomKeySoundEntry {
        val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "key.wav"
        val bytes = context.contentResolver.openInputStream(uri)?.use { readBounded(it, MAX_FILE_BYTES + 1L) }
            ?: throw IllegalArgumentException("无法读取所选音频文件")
        return importKeySoundBytes(context, keyId, displayName, bytes)
    }

    fun importKeySoundBytes(
        context: Context,
        keyId: String,
        displayName: String,
        bytes: ByteArray,
        targetPackId: String? = null,
    ): CustomKeySoundEntry {
        val normKey = normalizeSoundKeyId(keyId)
        if (normKey.isEmpty()) throw IllegalArgumentException("无效的按键标识")
        val validatedExt = validateAndSniffAudio(displayName, bytes)
        val ensuredPackId = ensurePackId(context, targetPackId)
        val latestState = readOrMigrateState(context)
        val packIdx = latestState.packs.indexOfFirst { it.id == ensuredPackId }
        if (packIdx < 0) throw IllegalStateException("找不到目标自定义音效方案")

        val dir = packDir(context, ensuredPackId)
        val (storedFileName, storedFile, durationMs) = writeValidatedDedupAudio(dir, displayName, bytes, validatedExt)

        val updatedKeys = JSONObject(latestState.packs[packIdx].keySounds.toString())
        updatedKeys.removeNormalizedKeySounds(normKey)
        updatedKeys.put(
            normKey,
            JSONObject().apply {
                put("file", storedFileName)
                put("name", displayName)
                if (durationMs != null && durationMs > 0L) put("dur", durationMs)
            },
        )
        val updatedRecord = latestState.packs[packIdx].copy(keySounds = updatedKeys)
        val nextPacks = latestState.packs.toMutableList()
        nextPacks[packIdx] = updatedRecord
        writeStateAndBumpRevision(context, latestState.copy(packs = nextPacks))
        gcUnusedPackAudioFiles(dir, updatedRecord)
        return CustomKeySoundEntry(
            fileName = storedFileName,
            displayName = displayName,
            sizeBytes = storedFile.length(),
            durationMs = durationMs,
        )
    }

    /** 将当前方案中已存在的音频条目批量绑定到指定按键列表（用于格式刷、整组应用与复用已有音频）。 */
    fun assignExistingAudioToKeys(
        context: Context,
        keyIds: Collection<String>,
        entry: CustomKeySoundEntry,
    ): Int {
        val packId = activePackId(context) ?: return 0
        val state = readOrMigrateState(context)
        val packIdx = state.packs.indexOfFirst { it.id == packId }
        if (packIdx < 0) return 0
        val dir = packDir(context, packId)
        val file = File(dir, entry.fileName)
        if (!file.exists() || file.length() <= 0L) return 0

        val updatedKeys = JSONObject(state.packs[packIdx].keySounds.toString())
        var count = 0
        for (raw in keyIds) {
            val norm = normalizeSoundKeyId(raw)
            if (norm.isEmpty()) continue
            updatedKeys.removeNormalizedKeySounds(norm)
            updatedKeys.put(
                norm,
                JSONObject().apply {
                    put("file", entry.fileName)
                    put("name", entry.displayName)
                    if (entry.durationMs != null && entry.durationMs > 0L) put("dur", entry.durationMs)
                },
            )
            count++
        }
        if (count == 0) return 0
        val updatedRecord = state.packs[packIdx].copy(keySounds = updatedKeys)
        val nextPacks = state.packs.toMutableList()
        nextPacks[packIdx] = updatedRecord
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
        gcUnusedPackAudioFiles(dir, updatedRecord)
        return count
    }

    fun clearKeySound(context: Context, keyId: String) {
        val norm = normalizeSoundKeyId(keyId)
        if (norm.isEmpty()) return
        val packId = activePackId(context) ?: return
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return
        val updatedKeys = JSONObject(state.packs[idx].keySounds.toString())
        val updatedSlots = JSONObject(state.packs[idx].slots.toString())
        val legacySlotKey = CustomKeySoundSlot.fromKey(norm)?.takeIf { it != CustomKeySoundSlot.STANDARD }?.key
        val removedKey = updatedKeys.removeNormalizedKeySounds(norm) > 0
        val removedLegacy = legacySlotKey != null && updatedSlots.has(legacySlotKey)
        if (!removedKey && !removedLegacy) return
        if (removedLegacy && legacySlotKey != null) updatedSlots.remove(legacySlotKey)
        val updatedRecord = state.packs[idx].copy(slots = updatedSlots, keySounds = updatedKeys)
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = updatedRecord
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
        gcUnusedPackAudioFiles(packDir(context, packId), updatedRecord)
    }

    fun clearAllKeySounds(context: Context) {
        val packId = activePackId(context) ?: return
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return
        val updatedRecord = state.packs[idx].copy(keySounds = JSONObject())
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = updatedRecord
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
        gcUnusedPackAudioFiles(packDir(context, packId), updatedRecord)
    }

    /** 整机备份恢复后主动递增音效版本号，促使 FeedbackManager 立即热重载 SoundPool。 */
    internal fun bumpRevision(context: Context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val next = prefs.getLong(KEY_CUSTOM_SOUND_REVISION, 0L) + 1L
        prefs.edit().putLong(KEY_CUSTOM_SOUND_REVISION, next).apply()
    }

    /** 导出当前激活音效方案为完整 `.zip`（含 `manifest.json` 与去重音频文件），返回导出的音频条目总数。 */
    fun exportActivePackZipToUri(context: Context, uri: Uri): Int {
        val pack = activePack(context)
            ?: throw IllegalStateException("当前没有可导出的自定义音效方案")
        if (pack.slots.isEmpty() && pack.keySounds.isEmpty()) {
            throw IllegalStateException("当前音效方案为空，请先配置默认音效或任意单键音效")
        }
        val zipBytes = exportPackZipBytes(context, pack.id)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(zipBytes)
            out.flush()
        } ?: throw IllegalStateException("无法写入目标导出文件")
        return pack.totalConfiguredCount
    }

    fun exportPackZipBytes(context: Context, packId: String? = null): ByteArray {
        val targetId = packId ?: activePackId(context)
            ?: throw IllegalStateException("找不到可导出的自定义音效方案")
        val pack = listPacks(context).firstOrNull { it.id == targetId }
            ?: throw IllegalStateException("找不到可导出的自定义音效方案")
        val dir = packDir(context, pack.id)
        return buildPackZipBytes(
            packName = pack.name,
            slots = pack.slots,
            keySounds = pack.keySounds,
            resolveFile = { fileName ->
                resolveSafeAudioFile(dir, fileName)?.takeIf { it.isFile && it.length() > 0L }
            },
        )
    }

    /** 纯函数打包音效方案 ZIP，便于单元测试。 */
    internal fun buildPackZipBytes(
        packName: String,
        slots: Map<CustomKeySoundSlot, CustomKeySoundSlotInfo>,
        keySounds: Map<String, CustomKeySoundEntry>,
        resolveFile: (String) -> File?,
    ): ByteArray {
        val manifest = JSONObject().apply {
            put("version", 2)
            put("name", packName)
        }
        val slotsObj = JSONObject()
        val keysObj = JSONObject()
        val referencedFiles = linkedMapOf<String, File>()

        for ((slot, info) in slots) {
            val file = resolveFile(info.fileName) ?: continue
            referencedFiles.putIfAbsent(info.fileName, file)
            slotsObj.put(
                slot.key,
                JSONObject().apply {
                    put("file", info.fileName)
                    put("name", info.displayName)
                    if (info.durationMs != null && info.durationMs > 0L) put("dur", info.durationMs)
                },
            )
        }
        for ((keyId, entry) in keySounds) {
            val file = resolveFile(entry.fileName) ?: continue
            referencedFiles.putIfAbsent(entry.fileName, file)
            keysObj.put(
                keyId,
                JSONObject().apply {
                    put("file", entry.fileName)
                    put("name", entry.displayName)
                    if (entry.durationMs != null && entry.durationMs > 0L) put("dur", entry.durationMs)
                },
            )
        }
        manifest.put("slots", slotsObj)
        manifest.put("keySounds", keysObj)

        val manifestBytes = manifest.toString(2).toByteArray(Charsets.UTF_8)
        require(referencedFiles.size + 1 <= MAX_PACK_ENTRIES) {
            "音效包内音频文件数量超过上限（$MAX_PACK_ENTRIES）"
        }
        var totalUncompressed = manifestBytes.size.toLong()
        for ((fileName, file) in referencedFiles) {
            require(sanitizeAudioLeafName(fileName) != null) { "音频文件名不合法：$fileName" }
            val len = file.length()
            require(len in 1L..MAX_FILE_BYTES) {
                "音频文件 $fileName 大小异常或超过 ${MAX_FILE_BYTES / 1024} KB 上限"
            }
            totalUncompressed += len
            require(totalUncompressed <= MAX_PACK_UNCOMPRESSED_BYTES) {
                "音效包展开总大小超过 ${MAX_PACK_UNCOMPRESSED_BYTES / (1024 * 1024)} MB 上限"
            }
        }

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_FILE_NAME))
            zos.write(manifestBytes)
            zos.closeEntry()
            for ((fileName, file) in referencedFiles) {
                zos.putNextEntry(ZipEntry("audio/$fileName"))
                zos.write(file.readBytes())
                zos.closeEntry()
            }
        }
        val bytes = out.toByteArray()
        require(bytes.size.toLong() <= MAX_PACK_ZIP_BYTES) {
            "导出的音效包超过 ${MAX_PACK_ZIP_BYTES / (1024 * 1024)} MB 上限，请减少独立音频文件或压缩体积后重试"
        }
        return bytes
    }

    /**
     * 一键导入 `.zip` 自定义音效包：自动保存为独立命名方案并立即生效，不覆盖已保存的旧方案。
     * 同时支持本应用导出的 `manifest.json` 全键方案包，以及旧版 `standard/space/delete/enter` 命名包。
     */
    fun importPackZipFromUri(context: Context, uri: Uri): CustomSoundPackImportResult {
        val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment
        val rawZip = context.contentResolver.openInputStream(uri)?.use { readBounded(it, MAX_PACK_ZIP_BYTES + 1L) }
            ?: throw IllegalArgumentException("无法读取所选音效包文件")
        if (rawZip.size.toLong() > MAX_PACK_ZIP_BYTES) {
            throw IllegalArgumentException("音效包超过 ${MAX_PACK_ZIP_BYTES / (1024 * 1024)} MB 上限")
        }
        return importPackZipBytes(context, rawZip, packName = defaultPackNameFromZip(displayName))
    }

    fun importPackZipBytes(
        context: Context,
        zipBytes: ByteArray,
        packName: String? = null,
    ): CustomSoundPackImportResult {
        val prevActive = activePackId(context)
        val parsed = readZipPackageContents(zipBytes)
        val manifestObj = parsed.manifestJson?.let { raw ->
            runCatching { JSONObject(raw) }.getOrElse {
                throw IllegalArgumentException("音效包 manifest.json 已损坏")
            }
        }
        val manifestPackName = manifestObj?.optString("name")?.takeIf { it.isNotBlank() }
        // 校验与写入全部完成后再激活新方案，避免中途失败闪切音色。
        val createdPack = createPack(context, packName ?: manifestPackName ?: "导入音效包", activate = false)
        val importedSlots = mutableListOf<CustomKeySoundSlot>()
        var importedKeyCount = 0
        val skipped = mutableListOf<String>()
        try {
            if (manifestObj != null && (manifestObj.has("slots") || manifestObj.has("keySounds"))) {
                val audioByName = parsed.audioEntries.associate { it.first to it.second }
                val slotsJson = manifestObj.optJSONObject("slots")
                if (slotsJson != null) {
                    for (slot in CustomKeySoundSlot.entries) {
                        val item = slotsJson.optJSONObject(slot.key) ?: continue
                        val rawFileName = item.optString("file").takeIf { it.isNotBlank() } ?: continue
                        val fileName = sanitizeAudioLeafName(rawFileName)
                        val disp = item.optString("name").ifBlank { rawFileName }
                        if (fileName == null) {
                            skipped += "$disp：音频路径不合法"
                            continue
                        }
                        val data = audioByName[fileName]
                        if (data == null) {
                            skipped += "$disp：音频文件缺失（$fileName）"
                            continue
                        }
                        runCatching {
                            importBytes(context, slot, disp, data, targetPackId = createdPack.id)
                            importedSlots += slot
                        }.onFailure { err ->
                            skipped += "$disp：${err.message ?: "格式校验失败"}"
                        }
                    }
                }
                val keysJson = manifestObj.optJSONObject("keySounds")
                if (keysJson != null) {
                    val iter = keysJson.keys()
                    while (iter.hasNext()) {
                        val keyId = iter.next()
                        val item = keysJson.optJSONObject(keyId) ?: continue
                        val rawFileName = item.optString("file").takeIf { it.isNotBlank() } ?: continue
                        val fileName = sanitizeAudioLeafName(rawFileName)
                        val disp = item.optString("name").ifBlank { rawFileName }
                        if (fileName == null) {
                            skipped += "$keyId($disp)：音频路径不合法"
                            continue
                        }
                        val data = audioByName[fileName]
                        if (data == null) {
                            skipped += "$keyId($disp)：音频文件缺失（$fileName）"
                            continue
                        }
                        runCatching {
                            importKeySoundBytes(context, keyId, disp, data, targetPackId = createdPack.id)
                            importedKeyCount++
                        }.onFailure { err ->
                            skipped += "$keyId($disp)：${err.message ?: "格式校验失败"}"
                        }
                    }
                }
            } else {
                for ((fileName, data) in parsed.audioEntries) {
                    val baseName = fileName.substringBeforeLast('.', "")
                    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
                    if (ext !in SUPPORTED_EXTENSIONS) continue
                    val slot = CustomKeySoundSlot.matchZipBaseName(baseName)
                    if (slot != null) {
                        runCatching {
                            importBytes(context, slot, fileName, data, targetPackId = createdPack.id)
                            importedSlots += slot
                        }.onFailure { err ->
                            skipped += "$fileName：${err.message ?: "格式校验失败"}"
                        }
                    } else {
                        val candidateKey = matchZipSingleKeyName(baseName)
                        if (candidateKey != null) {
                            runCatching {
                                importKeySoundBytes(context, candidateKey, fileName, data, targetPackId = createdPack.id)
                                importedKeyCount++
                            }.onFailure { err ->
                                skipped += "$fileName：${err.message ?: "格式校验失败"}"
                            }
                        }
                    }
                }
            }
            if (importedSlots.isEmpty() && importedKeyCount == 0) {
                val detail = if (skipped.isNotEmpty()) "\n" + skipped.joinToString("\n") else ""
                throw IllegalArgumentException(
                    "未在音效包中找到符合规范的音频（支持导出的完整音效包或 standard/space/delete/enter 命名包）$detail"
                )
            }
            selectPack(context, createdPack.id)
            return CustomSoundPackImportResult(
                importedSlots = importedSlots.distinct(),
                importedKeyCount = importedKeyCount,
                skippedReasons = skipped,
                packId = createdPack.id,
                packName = createdPack.name,
            )
        } catch (t: Throwable) {
            deletePack(context, createdPack.id)
            if (prevActive != null) selectPack(context, prevActive)
            throw t
        }
    }

    internal fun matchZipSingleKeyName(baseName: String): String? {
        val clean = baseName.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return null
        if (clean.startsWith("key_")) {
            val rest = normalizeSoundKeyId(clean.removePrefix("key_"))
            return rest.takeIf { it.isNotEmpty() }
        }
        if (clean.length == 1 && (clean[0] in 'a'..'z' || clean[0] in '0'..'9')) return clean
        return when (clean) {
            "shift", "comma", "period", "symbol", "number", "language", "emoji", "reset", "back", "at" -> clean
            else -> null
        }
    }

    internal data class ParsedZipPackage(
        val manifestJson: String?,
        val audioEntries: List<Pair<String, ByteArray>>,
    )

    /** 兼容 Windows 打包的 GBK 中文目录名：UTF-8 解压遇到 MALFORMED 时自动回退 GBK / ISO-8859-1。 */
    internal fun readZipAudioEntries(zipBytes: ByteArray): List<Pair<String, ByteArray>> =
        readZipPackageContents(zipBytes).audioEntries

    internal fun readZipPackageContents(zipBytes: ByteArray): ParsedZipPackage {
        val charsets = buildList {
            add(Charsets.UTF_8)
            runCatching { Charset.forName("GBK") }.getOrNull()?.let(::add)
            add(Charsets.ISO_8859_1)
        }
        var lastErr: Throwable? = null
        for (cs in charsets) {
            try {
                var manifestJson: String? = null
                val result = mutableListOf<Pair<String, ByteArray>>()
                var entryCount = 0
                var totalUncompressed = 0L
                ZipInputStream(zipBytes.inputStream(), cs).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        entryCount++
                        if (entryCount > MAX_PACK_ENTRIES) {
                            zis.closeEntry()
                            throw IllegalArgumentException("音效包内文件数量超过上限（$MAX_PACK_ENTRIES）")
                        }
                        if (entry.isDirectory) {
                            zis.closeEntry()
                            continue
                        }
                        val entryName = entry.name
                        if (entryName.contains("..") || entryName.startsWith("/") || entryName.startsWith("\\")) {
                            zis.closeEntry()
                            throw IllegalArgumentException("音效包包含非法路径：$entryName")
                        }
                        val fileName = entryName.substringAfterLast('/').substringAfterLast('\\')
                        if (fileName.startsWith(".") || fileName.isBlank()) {
                            val skippedBytes = readBounded(zis, MAX_FILE_BYTES)
                            totalUncompressed += skippedBytes.size
                            if (totalUncompressed > MAX_PACK_UNCOMPRESSED_BYTES) {
                                zis.closeEntry()
                                throw IllegalArgumentException("音效包展开总大小超过上限")
                            }
                            zis.closeEntry()
                            continue
                        }
                        if (fileName.equals(MANIFEST_FILE_NAME, ignoreCase = true)) {
                            val bytes = readBounded(zis, 256L * 1024L + 1L)
                            if (bytes.size > 256 * 1024) {
                                zis.closeEntry()
                                throw IllegalArgumentException("音效包 manifest.json 超过大小上限")
                            }
                            totalUncompressed += bytes.size
                            if (totalUncompressed > MAX_PACK_UNCOMPRESSED_BYTES) {
                                zis.closeEntry()
                                throw IllegalArgumentException("音效包展开总大小超过上限")
                            }
                            manifestJson = bytes.toString(Charsets.UTF_8)
                            zis.closeEntry()
                            continue
                        }
                        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
                        if (ext !in SUPPORTED_EXTENSIONS) {
                            val skippedBytes = readBounded(zis, MAX_FILE_BYTES)
                            totalUncompressed += skippedBytes.size
                            if (totalUncompressed > MAX_PACK_UNCOMPRESSED_BYTES) {
                                zis.closeEntry()
                                throw IllegalArgumentException("音效包展开总大小超过上限")
                            }
                            zis.closeEntry()
                            continue
                        }
                        val data = readBounded(zis, MAX_FILE_BYTES + 1L)
                        totalUncompressed += data.size
                        if (totalUncompressed > MAX_PACK_UNCOMPRESSED_BYTES) {
                            zis.closeEntry()
                            throw IllegalArgumentException("音效包展开总大小超过上限")
                        }
                        zis.closeEntry()
                        result += fileName to data
                    }
                }
                return ParsedZipPackage(manifestJson = manifestJson, audioEntries = result)
            } catch (e: IllegalArgumentException) {
                val msg = e.message.orEmpty()
                if (msg.startsWith("音效包")) throw e
                lastErr = e
            }
        }
        throw lastErr ?: IllegalArgumentException("无法解析所选音效压缩包")
    }

    fun clearSlot(context: Context, slot: CustomKeySoundSlot) {
        val packId = activePackId(context) ?: return
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return
        val updatedSlots = JSONObject(state.packs[idx].slots.toString())
        updatedSlots.remove(slot.key)
        val updatedRecord = state.packs[idx].copy(slots = updatedSlots)
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = updatedRecord
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
        gcUnusedPackAudioFiles(packDir(context, packId), updatedRecord)
    }

    /** 清空当前方案的全部槽位与单键音效（保留方案本身与其他已保存方案）。 */
    fun clearActivePackSlots(context: Context) {
        val packId = activePackId(context) ?: return
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return
        packDir(context, packId).listFiles()?.forEach { it.delete() }
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = nextPacks[idx].copy(slots = JSONObject(), keySounds = JSONObject())
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
    }

    /** 清空全部已保存的自定义音效方案与音频文件。 */
    fun clearAll(context: Context) {
        soundDir(context).listFiles()?.forEach { it.deleteRecursively() }
        writeStateAndBumpRevision(context, StoredPacksState(activeId = null, packs = emptyList()))
    }

    private fun validateAndSniffAudio(displayName: String, bytes: ByteArray): String {
        val preCheck = validateAudioFile(displayName, bytes.size.toLong(), durationMs = null)
        if (preCheck is CustomKeySoundValidation.Invalid) {
            throw IllegalArgumentException(preCheck.reason)
        }
        val declaredExt = (preCheck as CustomKeySoundValidation.Valid).normalizedExt
        val ext = detectAudioExtension(bytes)
            ?: throw IllegalArgumentException("文件头校验未通过，请确认「$displayName」是有效的 WAV/OGG/MP3/M4A 音频文件")
        if (ext != declaredExt && !hasPlausibleAudioHeader(bytes, declaredExt)) {
            throw IllegalArgumentException("文件头校验未通过，请确认「$displayName」是有效的 ${declaredExt.uppercase(Locale.US)} 音频文件")
        }
        return ext
    }

    private fun ensurePackId(context: Context, targetPackId: String?): String {
        val state = readOrMigrateState(context)
        return targetPackId?.takeIf { id -> state.packs.any { it.id == id } }
            ?: activePackId(context)
            ?: createPack(context, "自定义音效", activate = true).id
    }

    private fun writeValidatedDedupAudio(
        dir: File,
        displayName: String,
        bytes: ByteArray,
        ext: String,
    ): Triple<String, File, Long?> {
        val targetName = contentAudioFileName(bytes, ext)
        val targetFile = File(dir, targetName)
        if (targetFile.exists() && targetFile.length() == bytes.size.toLong()) {
            val durationMs = probeDurationMs(targetFile)
            val durCheck = validateAudioFile(displayName, bytes.size.toLong(), durationMs = durationMs)
            if (durCheck is CustomKeySoundValidation.Invalid) {
                throw IllegalArgumentException(durCheck.reason)
            }
            return Triple(targetName, targetFile, durationMs)
        }
        val tempFile = File(dir, ".tmp_${System.currentTimeMillis()}_${(Math.random() * 1000).toInt()}.$ext")
        try {
            tempFile.writeBytes(bytes)
            val durationMs = probeDurationMs(tempFile)
            val durCheck = validateAudioFile(displayName, bytes.size.toLong(), durationMs = durationMs)
            if (durCheck is CustomKeySoundValidation.Invalid) {
                throw IllegalArgumentException(durCheck.reason)
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            return Triple(targetName, targetFile, durationMs)
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    private fun gcUnusedPackAudioFiles(dir: File, record: StoredPackRecord) {
        val referenced = mutableSetOf<String>()
        for (slot in CustomKeySoundSlot.entries) {
            record.slots.optJSONObject(slot.key)?.optString("file")?.takeIf { it.isNotBlank() }?.let(referenced::add)
        }
        val keyIter = record.keySounds.keys()
        while (keyIter.hasNext()) {
            val k = keyIter.next()
            record.keySounds.optJSONObject(k)?.optString("file")?.takeIf { it.isNotBlank() }?.let(referenced::add)
        }
        dir.listFiles()?.forEach { file ->
            if (file.isFile && !file.name.startsWith(".") && file.name !in referenced) {
                file.delete()
            }
        }
    }

    private data class StoredPackRecord(
        val id: String,
        val name: String,
        val createdAtMs: Long,
        val slots: JSONObject,
        val keySounds: JSONObject = JSONObject(),
    )

    private data class StoredPacksState(
        val activeId: String?,
        val packs: List<StoredPackRecord>,
    )

    private fun resolveSlotsInDir(dir: File, slotsJson: JSONObject): Map<CustomKeySoundSlot, CustomKeySoundSlotInfo> {
        val result = linkedMapOf<CustomKeySoundSlot, CustomKeySoundSlotInfo>()
        for (slot in CustomKeySoundSlot.entries) {
            val obj = slotsJson.optJSONObject(slot.key) ?: continue
            val fileName = sanitizeAudioLeafName(obj.optString("file")) ?: continue
            val file = resolveSafeAudioFile(dir, fileName) ?: continue
            if (!file.isFile || file.length() <= 0L) continue
            val displayName = obj.optString("name").ifBlank { fileName }
            val durationMs = if (obj.has("dur")) obj.optLong("dur").takeIf { it > 0L } else null
            result[slot] = CustomKeySoundSlotInfo(
                slot = slot,
                fileName = fileName,
                displayName = displayName,
                sizeBytes = file.length(),
                durationMs = durationMs,
            )
        }
        return result
    }

    private fun resolveKeySoundsInDir(dir: File, keySoundsJson: JSONObject): Map<String, CustomKeySoundEntry> {
        val result = linkedMapOf<String, CustomKeySoundEntry>()
        val iter = keySoundsJson.keys()
        while (iter.hasNext()) {
            val keyId = iter.next()
            val obj = keySoundsJson.optJSONObject(keyId) ?: continue
            val fileName = sanitizeAudioLeafName(obj.optString("file")) ?: continue
            val file = resolveSafeAudioFile(dir, fileName) ?: continue
            if (!file.isFile || file.length() <= 0L) continue
            // 存储里可能还留着旧写法的键名（如 `_symbol_cell`）：一律按规范键返回，面板与播放查的是同一个键。
            val normKey = normalizeSoundKeyId(keyId)
            if (normKey.isEmpty()) continue
            val displayName = obj.optString("name").ifBlank { fileName }
            val durationMs = if (obj.has("dur")) obj.optLong("dur").takeIf { it > 0L } else null
            result[normKey] = CustomKeySoundEntry(
                fileName = fileName,
                displayName = displayName,
                sizeBytes = file.length(),
                durationMs = durationMs,
            )
        }
        return result
    }

    /** 删掉 JSON 里所有归一后等于 [normKey] 的键名（含旧写法），返回删掉的条数。 */
    private fun JSONObject.removeNormalizedKeySounds(normKey: String): Int {
        val stale = keys().asSequence().filter { normalizeSoundKeyId(it) == normKey }.toList()
        stale.forEach { remove(it) }
        return stale.size
    }

    private fun readOrMigrateState(context: Context): StoredPacksState {
        val rawV2 = SettingsPreferences.getPrefsPublic(context).getString(KEY_CUSTOM_SOUND_PACKS_V2, null)
        if (rawV2.isNullOrBlank()) return StoredPacksState(activeId = null, packs = emptyList())
        return parseStateV2(rawV2)
    }

    private fun parseStateV2(raw: String): StoredPacksState {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return StoredPacksState(activeId = null, packs = emptyList())
        val activeId = root.optString("activeId").takeIf { it.isNotBlank() }
        val arr = root.optJSONArray("packs")
        val list = mutableListOf<StoredPackRecord>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").ifBlank { "自定义音效" }
                val createdAt = obj.optLong("createdAt", 0L)
                val slots = obj.optJSONObject("slots") ?: JSONObject()
                val keySounds = obj.optJSONObject("keySounds") ?: JSONObject()
                list += StoredPackRecord(id = id, name = name, createdAtMs = createdAt, slots = slots, keySounds = keySounds)
            }
        }
        return StoredPacksState(activeId = activeId, packs = list)
    }

    private fun encodeStateV2(state: StoredPacksState): String {
        val root = JSONObject()
        if (!state.activeId.isNullOrBlank()) root.put("activeId", state.activeId)
        val arr = org.json.JSONArray()
        for (pack in state.packs) {
            arr.put(
                JSONObject().apply {
                    put("id", pack.id)
                    put("name", pack.name)
                    put("createdAt", pack.createdAtMs)
                    put("slots", pack.slots)
                    if (pack.keySounds.length() > 0) {
                        put("keySounds", pack.keySounds)
                    }
                }
            )
        }
        root.put("packs", arr)
        return root.toString()
    }

    private fun writeStateAndBumpRevision(context: Context, state: StoredPacksState) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val nextRev = prefs.getLong(KEY_CUSTOM_SOUND_REVISION, 0L) + 1L
        prefs.edit()
            .putString(KEY_CUSTOM_SOUND_PACKS_V2, encodeStateV2(state))
            .putLong(KEY_CUSTOM_SOUND_REVISION, nextRev)
            .apply()
    }

    private fun probeDurationMs(file: File): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > limit) {
                out.write(buf, 0, (n - (total - limit)).toInt().coerceAtLeast(0))
                break
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
