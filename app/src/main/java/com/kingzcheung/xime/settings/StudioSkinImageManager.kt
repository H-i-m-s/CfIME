package com.kingzcheung.xime.settings

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.kingzcheung.xime.platform.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 按展示用途划分的解码尺寸档位，既保留清晰度又限制大原图内存峰值。 */
enum class StudioSkinImageBucket(val maxWidth: Int, val maxHeight: Int) {
    BACKGROUND(1280, 1280),
    STICKER(1024, 1024),
    KEY_WIDE(640, 320),
    KEY(320, 320),
}

/**
 * 视觉工坊自定义皮肤图片管理器：
 * - 独立存放在 `filesDir/studio_skins/`，不碰主线 `rime/themes/`；
 * - 导入裁剪时统一降采样并编码为 WebP（键盘底图 <= 1080x720，普通键 <= 240x280，空格 <= 560x160），
 *   显示端同样按用途尺寸档降采样，覆盖已安装的旧皮肤或外部皮肤包里的大原图；
 * - 按字节预算的 `LruCache`（上限 16 MiB）+ 同文件同尺寸档在途解码去重（26 键共用同图只解码一次）。
 */
object StudioSkinImageManager {
    const val DIR_NAME = "studio_skins"
    /** 导入皮肤包单张贴图的最大边长与总像素上限（按 Long 计，拦截解压炸弹）。 */
    const val MAX_IMPORT_IMAGE_DIMENSION = 4096
    const val MAX_IMPORT_IMAGE_PIXELS = 16_777_216L // 4096 x 4096
    /** 显示端读取历史大图的硬上限（64 MP），超过视为异常图拒绝解码。 */
    private const val MAX_DECODE_SOURCE_PIXELS = 64_000_000L
    /** 内存缓存字节预算：16 MiB（以 KiB 计）。淘汰条目不主动 recycle，避免仍在 Canvas 绘制中的对象崩溃。 */
    private const val MAX_CACHE_KB = 16 * 1024

    private data class AnimatedFileStamp(val path: String, val length: Long, val modified: Long)

    /** 动图格式（GIF 或动态 WebP）。 */
    enum class AnimatedImageFormat(val extension: String) {
        GIF("gif"),
        WEBP("webp"),
    }

    /** 已注册动图位图的反向引用，供键帽/贴纸/预编辑条绘制端零侵入自动切换动态播放。 */
    data class AnimatedSkinRef(
        val fileName: String,
        val bucket: StudioSkinImageBucket,
    )

    const val MAX_KEY_ANIMATED_BYTES = 8L * 1024L * 1024L
    const val MAX_OVERLAY_ANIMATED_BYTES = 16L * 1024L * 1024L

    private val animatedProbeCache = ConcurrentHashMap<AnimatedFileStamp, Int>() // 0=static, 1=gif, 2=webp
    private val animatedBitmapLock = Any()
    private val animatedBitmapRefs = java.util.WeakHashMap<ImageBitmap, AnimatedSkinRef>()
    @Volatile private var hasAnyAnimatedBitmap = false

    /** 通过文件头字节判断是否为 GIF 或动态 WebP（VP8X 动画标志或 ANIM 块）。 */
    fun detectAnimatedHeader(bytes: ByteArray, length: Int = bytes.size): AnimatedImageFormat? {
        val len = length.coerceAtMost(bytes.size)
        if (len >= 6) {
            val h6 = String(bytes, 0, 6, Charsets.US_ASCII)
            if (h6 == "GIF87a" || h6 == "GIF89a") return AnimatedImageFormat.GIF
        }
        if (len >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) {
            var pos = 12
            while (pos + 8 <= len) {
                val c0 = bytes[pos].toInt().toChar()
                val c1 = bytes[pos + 1].toInt().toChar()
                val c2 = bytes[pos + 2].toInt().toChar()
                val c3 = bytes[pos + 3].toInt().toChar()
                val chunkSize = (bytes[pos + 4].toInt() and 0xFF) or
                    ((bytes[pos + 5].toInt() and 0xFF) shl 8) or
                    ((bytes[pos + 6].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 7].toInt() and 0xFF) shl 24)
                if (c0 == 'A' && c1 == 'N' && c2 == 'I' && c3 == 'M') {
                    return AnimatedImageFormat.WEBP
                }
                if (c0 == 'V' && c1 == 'P' && c2 == '8' && c3 == 'X' && pos + 8 < len) {
                    val flags = bytes[pos + 8].toInt() and 0xFF
                    if ((flags and 0x02) != 0) return AnimatedImageFormat.WEBP
                }
                if (chunkSize < 0) break
                val padded = chunkSize + (chunkSize and 1)
                val nextPos = pos + 8 + padded
                if (nextPos <= pos) break
                pos = nextPos
            }
        }
        return null
    }

    /** 检测本地图片文件是否为动图（带 mtime/size 内存缓存，避免重复读盘）。 */
    fun detectAnimatedFile(file: File?): AnimatedImageFormat? {
        if (file == null || !file.isFile) return null
        val stamp = AnimatedFileStamp(file.absolutePath, file.length(), file.lastModified())
        animatedProbeCache[stamp]?.let { code ->
            return when (code) {
                1 -> AnimatedImageFormat.GIF
                2 -> AnimatedImageFormat.WEBP
                else -> null
            }
        }
        val detected = runCatching {
            val buf = ByteArray(256)
            val n = file.inputStream().use { it.read(buf) }
            if (n > 0) detectAnimatedHeader(buf, n) else null
        }.getOrNull()
        val code = when (detected) {
            AnimatedImageFormat.GIF -> 1
            AnimatedImageFormat.WEBP -> 2
            null -> 0
        }
        if (animatedProbeCache.size > 512) animatedProbeCache.clear()
        animatedProbeCache[stamp] = code
        return detected
    }

    /** 检测相册/文件 URI 指向的图片是否为 GIF 或动态 WebP。 */
    fun detectAnimatedUri(context: Context, uri: Uri): AnimatedImageFormat? = runCatching {
        val buf = ByteArray(256)
        val n = context.contentResolver.openInputStream(uri)?.use { it.read(buf) } ?: 0
        if (n > 0) detectAnimatedHeader(buf, n) else null
    }.getOrNull()

    /** 检测本地已保存的皮肤文件名是否为动图（带缓存，请在 IO 线程调用）。 */
    fun isAnimatedFileName(context: Context, fileName: String?): Boolean {
        val file = resolveFile(context, fileName) ?: return false
        return detectAnimatedFile(file) != null
    }

    /** 安全解码本地皮肤文件用于编辑器预览（供动图「调位置」使用）。 */
    fun decodePreviewBitmap(file: File, maxSide: Int = 1440): Result<Bitmap> = runCatching {
        require(file.isFile && file.length() > 0L) { "皮肤图片文件不存在" }
        val viaDecoder = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val largest = max(info.size.width, info.size.height).coerceAtLeast(1)
                val ratio = minOf(1f, maxSide.toFloat() / largest.toFloat())
                decoder.setTargetSize(
                    (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                    (info.size.height * ratio).roundToInt().coerceAtLeast(1),
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
        if (viaDecoder != null) return@runCatching viaDecoder
        decodeFileDownsampled(file, maxSide, maxSide) ?: error("图片解码失败")
    }

    /** 解码动图 Drawable 供裁剪弹窗实时播放预览；非动图返回 null。 */
    fun decodeAnimatedPreviewDrawable(
        context: Context,
        uri: Uri? = null,
        file: File? = null,
        maxSide: Int = 720,
    ): android.graphics.drawable.Drawable? {
        return runCatching {
            val source = when {
                file != null && file.isFile -> ImageDecoder.createSource(file)
                uri != null -> ImageDecoder.createSource(context.contentResolver, uri)
                else -> return null
            }
            val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val largest = max(info.size.width, info.size.height).coerceAtLeast(1)
                val ratio = minOf(1f, maxSide.toFloat() / largest.toFloat())
                decoder.setTargetSize(
                    (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                    (info.size.height * ratio).roundToInt().coerceAtLeast(1),
                )
            }
            if (drawable is android.graphics.drawable.AnimatedImageDrawable) {
                drawable.repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
                drawable
            } else {
                null
            }
        }.getOrNull()
    }

    /** 若该位图来自已保存的动图文件，返回对应的文件名与尺寸档，静态图 O(1) 返回 null。 */
    fun animatedRefFor(bitmap: ImageBitmap?): AnimatedSkinRef? {
        if (bitmap == null || !hasAnyAnimatedBitmap) return null
        return synchronized(animatedBitmapLock) { animatedBitmapRefs[bitmap] }
    }

    private fun registerAnimatedBitmapIfNeeded(file: File, fileName: String, bucket: StudioSkinImageBucket, bitmap: ImageBitmap) {
        if (detectAnimatedFile(file) != null) {
            synchronized(animatedBitmapLock) {
                animatedBitmapRefs[bitmap] = AnimatedSkinRef(fileName, bucket)
                hasAnyAnimatedBitmap = true
            }
        }
    }

    private data class CacheKey(
        val fileName: String,
        val fileLength: Long,
        val lastModified: Long,
        val maxWidth: Int,
        val maxHeight: Int,
    )

    private class InFlightDecode {
        val latch = CountDownLatch(1)
        @Volatile var result: ImageBitmap? = null
    }

    private val cache = object : LruCache<CacheKey, ImageBitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: CacheKey, value: ImageBitmap): Int {
            val kb = (value.width.toLong() * value.height.toLong() * 4L + 1023L) / 1024L
            return kb.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
    }
    private val latestKeyBySlot = ConcurrentHashMap<String, CacheKey>()
    private val inFlightLock = Any()
    private val inFlight = HashMap<CacheKey, InFlightDecode>()

    private fun slotKey(fileName: String, bucket: StudioSkinImageBucket): String =
        "$fileName@${bucket.maxWidth}x${bucket.maxHeight}"

    internal fun isValidSkinImageBounds(
        width: Int,
        height: Int,
        maxDimension: Int = MAX_IMPORT_IMAGE_DIMENSION,
        maxPixels: Long = MAX_IMPORT_IMAGE_PIXELS,
    ): Boolean {
        if (width <= 0 || height <= 0) return false
        if (width > maxDimension || height > maxDimension) return false
        return width.toLong() * height.toLong() <= maxPixels
    }

    internal fun computeSampleSize(srcW: Int, srcH: Int, maxW: Int, maxH: Int): Int {
        if (srcW <= 0 || srcH <= 0 || maxW <= 0 || maxH <= 0) return 1
        var sample = 1
        while ((srcW / sample) > maxW * 2 || (srcH / sample) > maxH * 2) {
            sample *= 2
        }
        val maxPixels = maxW.toLong() * maxH.toLong()
        while ((srcW / sample).toLong() * (srcH / sample).toLong() > maxPixels * 2L) {
            sample *= 2
        }
        return sample
    }

    internal fun computeTargetSize(decodedW: Int, decodedH: Int, maxW: Int, maxH: Int): Pair<Int, Int> {
        if (decodedW <= maxW && decodedH <= maxH) return decodedW to decodedH
        val ratio = min(maxW.toFloat() / decodedW.toFloat(), maxH.toFloat() / decodedH.toFloat())
        return (decodedW * ratio).roundToInt().coerceAtLeast(1) to
            (decodedH * ratio).roundToInt().coerceAtLeast(1)
    }

    fun skinsDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun resolveFile(context: Context, fileName: String?): File? {
        val clean = sanitize(fileName) ?: return null
        return File(skinsDir(context), clean).takeIf { it.isFile }
    }

    fun getCached(fileName: String?, bucket: StudioSkinImageBucket = StudioSkinImageBucket.BACKGROUND): ImageBitmap? {
        val clean = sanitize(fileName) ?: return null
        val key = latestKeyBySlot[slotKey(clean, bucket)] ?: return null
        return synchronized(cache) { cache.get(key) }
    }

    fun loadImageBitmap(
        context: Context,
        fileName: String?,
        bucket: StudioSkinImageBucket = StudioSkinImageBucket.BACKGROUND,
    ): ImageBitmap? {
        val clean = sanitize(fileName) ?: return null
        val file = resolveFile(context, clean) ?: return null
        val key = CacheKey(
            fileName = clean,
            fileLength = file.length(),
            lastModified = file.lastModified(),
            maxWidth = bucket.maxWidth,
            maxHeight = bucket.maxHeight,
        )
        synchronized(cache) { cache.get(key) }?.let { hit ->
            latestKeyBySlot[slotKey(clean, bucket)] = key
            return hit
        }

        var owner = false
        val tracker = synchronized(inFlightLock) {
            synchronized(cache) { cache.get(key) }?.let { hit ->
                latestKeyBySlot[slotKey(clean, bucket)] = key
                return hit
            }
            val existing = inFlight[key]
            if (existing != null) {
                existing
            } else {
                owner = true
                InFlightDecode().also { inFlight[key] = it }
            }
        }
        if (!owner) {
            runCatching { tracker.latch.await() }
            return tracker.result ?: synchronized(cache) { cache.get(key) }
        }

        var decoded: ImageBitmap? = null
        try {
            decoded = decodeFileDownsampled(file, bucket.maxWidth, bucket.maxHeight)?.asImageBitmap()
            if (decoded != null) {
                registerAnimatedBitmapIfNeeded(file, clean, bucket, decoded)
                synchronized(cache) { cache.put(key, decoded) }
                latestKeyBySlot[slotKey(clean, bucket)] = key
            }
        } finally {
            tracker.result = decoded
            synchronized(inFlightLock) { inFlight.remove(key) }
            tracker.latch.countDown()
        }
        return decoded
    }

    private fun decodeFileDownsampled(file: File, maxWidth: Int, maxHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }.getOrNull()
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null
        if (srcW.toLong() * srcH.toLong() > MAX_DECODE_SOURCE_PIXELS) return null
        val sample = computeSampleSize(srcW, srcH, maxWidth, maxHeight)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull() ?: return null
        val (targetW, targetH) = computeTargetSize(raw.width, raw.height, maxWidth, maxHeight)
        if (targetW == raw.width && targetH == raw.height) return raw
        val scaled = runCatching { Bitmap.createScaledBitmap(raw, targetW, targetH, true) }.getOrNull()
        return if (scaled != null && scaled !== raw) {
            raw.recycle()
            scaled
        } else {
            raw
        }
    }

    fun clearMemoryCache() {
        synchronized(cache) { cache.evictAll() }
        latestKeyBySlot.clear()
    }

    /** 系统低内存回调时驱逐可重建的闲置位图（不调用 recycle，避免影响仍在绘制中的 Canvas 引用）。 */
    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            clearMemoryCache()
        }
    }

    fun deleteFile(context: Context, fileName: String?) {
        val clean = sanitize(fileName) ?: return
        val prefix = "$clean@"
        val removedKeys = ArrayList<CacheKey>()
        val iter = latestKeyBySlot.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.key.startsWith(prefix)) {
                removedKeys.add(entry.value)
                iter.remove()
            }
        }
        synchronized(cache) {
            for (k in removedKeys) cache.remove(k)
        }
        resolveFile(context, clean)?.delete()
    }

    /**
     * 安全读取相册/文件图片用于编辑器预览：
     * - 优先使用与 CustomImageTheme 相同的 ImageDecoder（单次打开 URI，自动处理 EXIF 旋转与 HEIC/WebP/PNG）；
     * - 失败兜底为单次 readBytes + BitmapFactory.decodeByteArray（避免二次 openInputStream 在部分 ROM 失败）。
     */
    fun decodePreviewBitmap(context: Context, uri: Uri, maxSide: Int = 1440): Result<Bitmap> = runCatching {
        val viaDecoder = runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val largest = max(info.size.width, info.size.height).coerceAtLeast(1)
                val ratio = minOf(1f, maxSide.toFloat() / largest.toFloat())
                decoder.setTargetSize(
                    (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                    (info.size.height * ratio).roundToInt().coerceAtLeast(1),
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
        if (viaDecoder != null) return@runCatching viaDecoder
        val tmp = File(context.cacheDir, "skin_decode_${System.nanoTime()}.img")
        try {
            val maxSourceBytes = 24L * 1024L * 1024L
            var total = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().buffered().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        require(total <= maxSourceBytes) { "所选图片超过 24 MB 上限" }
                        out.write(buf, 0, read)
                    }
                }
            } ?: error("无法读取所选图片")
            require(total > 0L) { "所选图片内容为空" }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmp.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "所选文件不是有效的图片" }
            var sample = 1
            while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxSide * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(tmp.absolutePath, opts)
                ?: error("图片解码失败")
        } finally {
            tmp.delete()
        }
    }

    /**
     * 按用户在简易编辑器中选定的缩放与偏移，裁剪并输出适配键盘/键帽比例的 WebP 文件。
     *
     * @param scale 用户附加缩放（1.0f 表示恰好铺满目标框，范围 0.05f..3.0f，小于 1.0f 保留四周透明）
     * @param panXFraction 水平偏移占可平移余量的比例（-1f..1f，0 为居中）
     * @param panYFraction 垂直偏移占可平移余量的比例（-1f..1f，0 为居中）
     */
    fun renderAndSaveCropped(
        context: Context,
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        scale: Float,
        panXFraction: Float,
        panYFraction: Float,
        prefix: String,
        preserveTransparency: Boolean,
    ): Result<String> = runCatching {
        val outW = targetWidth.coerceIn(64, 1280)
        val outH = targetHeight.coerceIn(64, 960)
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val srcW = source.width.toFloat().coerceAtLeast(1f)
        val srcH = source.height.toFloat().coerceAtLeast(1f)
        val bounds = StudioImageCropTransform(
            scale = scale,
            panX = panXFraction,
            panY = panYFraction,
        ).computeDrawBounds(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = outW.toFloat(),
            dstHeight = outH.toFloat(),
        )
        val matrix = Matrix().apply {
            postScale(bounds.width / srcW, bounds.height / srcH)
            postTranslate(bounds.left, bounds.top)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)

        val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifEmpty { "skin" }
        val fileName = "${safePrefix}_${System.currentTimeMillis()}.webp"
        val dir = skinsDir(context)
        val temp = File(dir, ".tmp_$fileName")
        val dest = File(dir, fileName)
        try {
            temp.outputStream().use { out ->
                val format = if (AndroidPlatform.webpCompressModes) {
                    if (preserveTransparency) Bitmap.CompressFormat.WEBP_LOSSLESS
                    else Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val quality = if (preserveTransparency) 92 else 86
                check(output.compress(format, quality, out)) { "保存皮肤图片失败" }
                out.fd.sync()
            }
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入皮肤图片失败" }
        } finally {
            output.recycle()
            if (temp.exists()) temp.delete()
        }
        // 立刻刷新缓存，确保返回页面时首帧可见
        loadImageBitmap(context, fileName)
        fileName
    }

    /**
     * 保留原始构图并按宽高比等比缩放至 maxSide 以内保存为 WebP，配合 `imageCrop` 实现静图随时重调大小与位置。
     * 不回收调用方传入的 [source] 位图。
     */
    fun saveUncroppedStaticImage(
        context: Context,
        source: Bitmap,
        maxSide: Int,
        prefix: String,
        preserveTransparency: Boolean,
        bucket: StudioSkinImageBucket = StudioSkinImageBucket.KEY,
    ): Result<String> = runCatching {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val largest = max(srcW, srcH)
        val ratio = minOf(1f, maxSide.coerceAtLeast(64).toFloat() / largest.toFloat())
        val outW = (srcW * ratio).roundToInt().coerceAtLeast(1)
        val outH = (srcH * ratio).roundToInt().coerceAtLeast(1)
        val output = if (outW != srcW || outH != srcH) {
            Bitmap.createScaledBitmap(source, outW, outH, true)
        } else {
            source
        }
        val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifEmpty { "skin" }
        val fileName = "${safePrefix}_${System.currentTimeMillis()}.webp"
        val dir = skinsDir(context)
        val temp = File(dir, ".tmp_$fileName")
        val dest = File(dir, fileName)
        try {
            temp.outputStream().use { out ->
                val format = if (AndroidPlatform.webpCompressModes) {
                    if (preserveTransparency) Bitmap.CompressFormat.WEBP_LOSSLESS
                    else Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val quality = if (preserveTransparency) 92 else 88
                check(output.compress(format, quality, out)) { "保存皮肤图片失败" }
                out.fd.sync()
            }
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入皮肤图片失败" }
        } finally {
            if (output !== source) output.recycle()
            if (temp.exists()) temp.delete()
        }
        loadImageBitmap(context, fileName, bucket)
        fileName
    }

    /**
     * 导入动态图片（GIF / 动态 WebP）至 `studio_skins/`：原样保留动画帧并校验体积与尺寸上限，
     * 同时预热首帧静态缓存，供预览缩略图与低版本/超并发兜底使用。
     */
    fun importAnimatedImage(
        context: Context,
        uri: Uri,
        prefix: String,
        maxBytes: Long = MAX_KEY_ANIMATED_BYTES,
        maxDimension: Int = 2048,
        bucket: StudioSkinImageBucket = StudioSkinImageBucket.KEY,
    ): Result<String> = runCatching {
        val detected = detectAnimatedUri(context, uri)
            ?: error("所选文件不是动态 GIF 或动态 WebP")
        val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifEmpty { "skin" }
        val fileName = "${safePrefix}_${System.currentTimeMillis()}.${detected.extension}"
        val dir = skinsDir(context)
        val temp = File(dir, ".tmp_$fileName")
        val dest = File(dir, fileName)
        try {
            var total = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().buffered().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        require(total <= maxBytes) { "动图体积超过 ${maxBytes / (1024L * 1024L)} MB 上限" }
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }
            } ?: error("无法读取所选动图")
            require(total > 0L) { "所选动图内容为空" }
            require(detectAnimatedFile(temp) != null) { "动图文件头无效" }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, bounds)
            require(
                bounds.outWidth > 0 && bounds.outHeight > 0 &&
                    bounds.outWidth <= maxDimension && bounds.outHeight <= maxDimension &&
                    bounds.outWidth.toLong() * bounds.outHeight.toLong() <= maxDimension.toLong() * maxDimension.toLong()
            ) { "动图分辨率无效或超过 ${maxDimension}x${maxDimension}" }
            val probe = ImageDecoder.decodeDrawable(ImageDecoder.createSource(temp)) { decoder, info, _ ->
                val ratio = minOf(1f, 256f / max(info.size.width, info.size.height).coerceAtLeast(1))
                decoder.setTargetSize(
                    (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                    (info.size.height * ratio).roundToInt().coerceAtLeast(1),
                )
            }
            require(probe != null) { "动图解码失败" }
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入动图文件失败" }
        } finally {
            if (temp.exists()) temp.delete()
        }
        loadImageBitmap(context, fileName, bucket)
        fileName
    }

    /**
     * 导入键盘装饰贴纸：若为动图（GIF / 动态 WebP）则原样保留动画，否则按原宽高比等比缩放至 maxSide 以内并以无损透明 WebP 保存。
     */
    fun importStickerImage(
        context: Context,
        uri: Uri,
        maxSide: Int = 512,
    ): Result<String> = runCatching {
        if (detectAnimatedUri(context, uri) != null) {
            return importAnimatedImage(
                context = context,
                uri = uri,
                prefix = "sticker",
                maxBytes = MAX_KEY_ANIMATED_BYTES,
                maxDimension = 2048,
                bucket = StudioSkinImageBucket.STICKER,
            )
        }
        val decoded = decodePreviewBitmap(context, uri, maxSide = maxSide).getOrThrow()
        val srcW = decoded.width.coerceAtLeast(1)
        val srcH = decoded.height.coerceAtLeast(1)
        val largest = max(srcW, srcH)
        val ratio = minOf(1f, maxSide.toFloat() / largest.toFloat())
        val outW = (srcW * ratio).roundToInt().coerceAtLeast(1)
        val outH = (srcH * ratio).roundToInt().coerceAtLeast(1)
        val output = if (outW != srcW || outH != srcH) {
            Bitmap.createScaledBitmap(decoded, outW, outH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val fileName = "sticker_${System.currentTimeMillis()}.webp"
        val dir = skinsDir(context)
        val temp = File(dir, ".tmp_$fileName")
        val dest = File(dir, fileName)
        try {
            temp.outputStream().use { out ->
                val format = if (AndroidPlatform.webpCompressModes) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                check(output.compress(format, 94, out)) { "保存贴纸图片失败" }
                out.fd.sync()
            }
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入贴纸图片失败" }
        } finally {
            output.recycle()
            if (temp.exists()) temp.delete()
        }
        loadImageBitmap(context, fileName)
        fileName
    }

    private fun sanitize(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val t = name.trim()
        if (t.contains('/') || t.contains('\\') || t.contains("..")) return null
        return t
    }
}

@Composable
fun rememberStudioSkinImage(
    fileName: String?,
    bucket: StudioSkinImageBucket = StudioSkinImageBucket.BACKGROUND,
): ImageBitmap? {
    val context = LocalContext.current
    var image by remember(fileName, bucket) { mutableStateOf(StudioSkinImageManager.getCached(fileName, bucket)) }
    LaunchedEffect(fileName, bucket) {
        if (fileName.isNullOrBlank()) {
            image = null
            return@LaunchedEffect
        }
        val cached = StudioSkinImageManager.getCached(fileName, bucket)
        if (cached != null) {
            image = cached
        } else {
            image = withContext(Dispatchers.IO) {
                StudioSkinImageManager.loadImageBitmap(context, fileName, bucket)
            }
        }
    }
    return image
}

@Composable
fun rememberIsAnimatedSkinFile(fileName: String?): Boolean {
    val context = LocalContext.current
    var animated by remember(fileName) { mutableStateOf(false) }
    LaunchedEffect(fileName) {
        if (fileName.isNullOrBlank()) {
            animated = false
            return@LaunchedEffect
        }
        animated = withContext(Dispatchers.IO) {
            StudioSkinImageManager.isAnimatedFileName(context, fileName)
        }
    }
    return animated
}
