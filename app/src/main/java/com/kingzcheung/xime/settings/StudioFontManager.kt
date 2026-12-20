package com.kingzcheung.xime.settings

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ImportedStudioFont(
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long,
    val isRimeFont: Boolean = false,
    val isColorFont: Boolean = false,
) {
    val formattedSize: String
        get() = when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0))
            sizeBytes >= 1024L -> String.format(Locale.US, "%.0f KB", sizeBytes / 1024.0)
            else -> "$sizeBytes B"
        }
}

/**
 * 视觉工坊自定义字体管理器：
 * - 统一存放在私有目录 `filesDir/studio_fonts/`，与主线 `rime/fonts/` 隔离；
 * - 导入前使用 `Typeface.createFromFile` 校验有效性，拒绝损坏或非字体文件；
 * - 仅允许单段安全文件名，防止路径穿越。
 */
object StudioFontManager {
    const val DIR_NAME = "studio_fonts"
    /** 指向 `rime/fonts/` 下 Rime 方案字体的前缀（形码字根字体等无需重复拷贝即可直接选用）。 */
    const val RIME_FONT_PREFIX = "rime:"
    private const val MAX_FONT_BYTES = 64L * 1024L * 1024L // 64 MB 合理上限
    private val COLOR_FONT_TAGS = setOf(
        0x434F4C52, // COLR
        0x4350414C, // CPAL
        0x53564720, // SVG
        0x43424454, // CBDT
        0x73626978, // sbix
    )
    private val colorFontCache = ConcurrentHashMap<String, Boolean>()

    /**
     * 快速检测 TTF/OTF/TTC 字体文件是否包含 OpenType 彩色字形表（COLR/CPAL/SVG/CBDT/sbix）。
     * 仅读取文件头部的表目录，无需解码整个字体，并按路径+修改时间+大小缓存结果。
     */
    fun isColorFontFile(file: File?): Boolean {
        if (file == null || !file.isFile) return false
        val len = file.length()
        if (len < 12L) return false
        val key = "${file.absolutePath}:${file.lastModified()}:$len"
        colorFontCache[key]?.let { return it }
        val detected = runCatching { detectColorFontTables(file, len) }.getOrDefault(false)
        colorFontCache[key] = detected
        return detected
    }

    fun isColorFont(context: Context, fileName: String?): Boolean =
        isColorFontFile(resolveFile(context, fileName))

    private fun detectColorFontTables(file: File, fileLength: Long): Boolean {
        RandomAccessFile(file, "r").use { raf ->
            val magic = raf.readInt()
            if (magic == 0x74746366) { // 'ttcf' TrueType Collection
                if (fileLength < 16L) return false
                raf.skipBytes(4) // majorVersion + minorVersion
                val numFonts = raf.readInt().coerceIn(0, 64)
                val offsets = LongArray(numFonts)
                for (i in 0 until numFonts) {
                    if (raf.filePointer + 4L > fileLength) break
                    offsets[i] = raf.readInt().toLong() and 0xFFFFFFFFL
                }
                for (offset in offsets) {
                    if (offset <= 0L || offset + 12L > fileLength) continue
                    if (hasColorTableAtOffset(raf, offset, fileLength)) return true
                }
                return false
            }
            return hasColorTableAtOffset(raf, 0L, fileLength)
        }
    }

    private fun hasColorTableAtOffset(raf: RandomAccessFile, offset: Long, fileLength: Long): Boolean {
        if (offset < 0L || offset + 12L > fileLength) return false
        raf.seek(offset)
        val sfntVersion = raf.readInt()
        val validSfnt = sfntVersion == 0x00010000 || // TrueType
            sfntVersion == 0x4F54544F || // OTTO (CFF/OTF)
            sfntVersion == 0x74727565 || // true
            sfntVersion == 0x74797031    // typ1
        if (!validSfnt) return false
        val numTables = raf.readUnsignedShort().coerceIn(0, 512)
        raf.skipBytes(6) // searchRange, entrySelector, rangeShift
        for (i in 0 until numTables) {
            if (raf.filePointer + 16L > fileLength) break
            val tag = raf.readInt()
            if (tag in COLOR_FONT_TAGS) return true
            raf.skipBytes(12) // checkSum, offset, length
        }
        return false
    }

    fun fontsDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun rimeFontsDir(context: Context): File = File(SchemaManager.getRimeDir(context), "fonts")

    fun resolveFile(context: Context, fileName: String?): File? {
        if (fileName.isNullOrBlank()) return null
        val trimmed = fileName.trim()
        if (trimmed.startsWith(RIME_FONT_PREFIX)) {
            val clean = sanitizeStoredName(trimmed.removePrefix(RIME_FONT_PREFIX)) ?: return null
            return File(rimeFontsDir(context), clean).takeIf { it.isFile }
        }
        val clean = sanitizeStoredName(trimmed) ?: return null
        val studioFile = File(fontsDir(context), clean)
        if (studioFile.isFile) return studioFile
        return File(rimeFontsDir(context), clean).takeIf { it.isFile }
    }

    fun listFonts(context: Context): List<ImportedStudioFont> {
        val studioFiles = fontsDir(context).listFiles()?.filter { it.isFile && isSupportedFontExt(it.name) }.orEmpty()
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .map { file ->
                ImportedStudioFont(
                    fileName = file.name,
                    displayName = file.name.substringBeforeLast('.'),
                    sizeBytes = file.length(),
                    isRimeFont = false,
                    isColorFont = isColorFontFile(file),
                )
            }
        val rimeDir = rimeFontsDir(context)
        val rimeFiles = if (rimeDir.isDirectory) {
            rimeDir.listFiles()?.filter { it.isFile && isSupportedFontExt(it.name) }.orEmpty()
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .map { file ->
                    ImportedStudioFont(
                        fileName = "$RIME_FONT_PREFIX${file.name}",
                        displayName = file.name.substringBeforeLast('.'),
                        sizeBytes = file.length(),
                        isRimeFont = true,
                        isColorFont = isColorFontFile(file),
                    )
                }
        } else emptyList()
        return studioFiles + rimeFiles
    }

    /**
     * 从系统文件选择器 Uri 导入 `.ttf` / `.otf` 字体文件并验证可读性。
     */
    fun importFont(context: Context, uri: Uri): Result<ImportedStudioFont> = runCatching {
        val rawName = queryDisplayName(context, uri) ?: "custom_font.ttf"
        val ext = rawName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(ext == "ttf" || ext == "otf" || ext == "ttc") { "仅支持 .ttf / .otf / .ttc 字体文件" }
        val base = rawName.substringBeforeLast('.')
            .replace(Regex("[^\\p{L}\\p{N}_\\- ]"), "_")
            .trim()
            .ifEmpty { "font_${System.currentTimeMillis()}" }
            .take(48)
        val targetName = "$base.$ext"
        val dir = fontsDir(context)
        val tempFile = File(dir, ".import_${System.nanoTime()}.$ext")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("无法读取所选文件")
            var total = 0L
            stream.use { input ->
                tempFile.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_FONT_BYTES) error("字体文件超过 64 MB 上限")
                        output.write(buf, 0, n)
                    }
                    output.fd.sync()
                }
            }
            require(total >= 128L) { "字体文件内容为空或已损坏" }
            // 实际解析验证是否为有效字体
            val tf = Typeface.createFromFile(tempFile)
            require(tf != null) { "无法解析该字体文件" }

            val dest = File(dir, targetName)
            StudioSkinPackageManager.atomicReplaceFile(tempFile, dest)
            ImportedStudioFont(
                fileName = dest.name,
                displayName = dest.name.substringBeforeLast('.'),
                sizeBytes = dest.length(),
                isColorFont = isColorFontFile(dest),
            )
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    fun deleteFont(context: Context, fileName: String): Boolean {
        if (fileName.startsWith(RIME_FONT_PREFIX)) return false
        val file = resolveFile(context, fileName) ?: return false
        return file.delete()
    }

    private fun isSupportedFontExt(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc")
    }

    private fun sanitizeStoredName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val trimmed = name.trim()
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains("..")) return null
        return trimmed
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}

// 以下声明抄自 Cj settings/StudioSkinPackageManager.kt，只为本文件发布字体时的原子替换（1218–1245 行）：
// 皮肤包管理整套属第 6 单，原文件搬入后删除此处。
internal object StudioSkinPackageManager {
    /** 将 [tmpFile] 原子发布到 [targetFile]：绝不先删旧文件再写新文件，失败时保留或回滚旧文件。 */
    internal fun atomicReplaceFile(tmpFile: File, targetFile: File) {
        require(tmpFile.isFile && tmpFile.length() > 0L) { "临时文件无效" }
        // POSIX/Android 同目录 renameTo 可直接原子替换已有目标文件。
        if (tmpFile.renameTo(targetFile)) return
        val backup = File(targetFile.parentFile, "${targetFile.name}.bak")
        if (backup.exists()) backup.delete()
        val hadTarget = targetFile.isFile
        if (hadTarget && !targetFile.renameTo(backup)) {
            targetFile.copyTo(backup, overwrite = true)
            targetFile.delete()
        }
        try {
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            if (backup.exists()) backup.delete()
        } catch (t: Throwable) {
            if (targetFile.exists()) targetFile.delete()
            if (hadTarget && backup.isFile) {
                if (!backup.renameTo(targetFile)) {
                    runCatching { backup.copyTo(targetFile, overwrite = true); backup.delete() }
                }
            }
            throw t
        }
    }

    /** 皮肤配置引用到的皮肤图片文件名（删除旧图前先查它，Cj StudioSkinPackageManager.kt:2122-2137）。第 6 单搬入原文件后删除。 */
    internal fun referencedSkinImageNames(style: KeyCustomStyleConfig): Set<String> = linkedSetOf<String>().apply {
        val s = style.skinImages
        listOf(
            s.unifiedKeyOverlayLightFile,
            s.unifiedKeyOverlayDarkFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
        style.lightSkins.values.forEach { it.imageFile?.trim()?.takeIf { n -> n.isNotEmpty() }?.let(::add) }
        style.darkSkins.values.forEach { it.imageFile?.trim()?.takeIf { n -> n.isNotEmpty() }?.let(::add) }
        listOf(
            style.dockedPreedit.bgImageLightFile,
            style.dockedPreedit.bgImageDarkFile,
            style.floatingPreedit.bgImageLightFile,
            style.floatingPreedit.bgImageDarkFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
        style.stickers.forEach { st -> st.imageFile.trim().takeIf { it.isNotEmpty() }?.let(::add) }
    }

    /** 皮肤配置引用到的字体文件名（Cj StudioSkinPackageManager.kt:2139-2144）。第 6 单搬入原文件后删除。 */
    internal fun referencedFontNames(style: KeyCustomStyleConfig): Set<String> = linkedSetOf<String>().apply {
        val t = style.typography
        listOf(
            t.globalFontFile,
            t.keyFontFile,
            t.keyLabelFontFile,
            t.candidateFontFile,
            t.commentFontFile,
            style.dockedPreedit.fontFile,
            style.floatingPreedit.fontFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
    }
}
