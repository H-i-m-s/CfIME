package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.settings.StudioSkinImageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import kotlin.math.min
import kotlin.math.roundToInt

/** 控制键盘内动图皮肤（整图覆盖、单键贴图、贴纸、预编辑背景）是否播放；仅键盘窗口可见且未息屏/省电时为 true。 */
internal val LocalStudioAnimatedSkinsRunning = staticCompositionLocalOf { false }

/**
 * 可复用的硬件加速动图皮肤播放器（Android 9+ ImageDecoder + AnimatedImageDrawable）：
 * - 按 (fileName, bucket) 全局去重与在途解码去重，多键共用同一动图时仅维护 1 个解码器且天然帧同步；
 * - 解码阶段按用途降采样（单键动图上限 240x240），防止多键动图撑爆内存；
 * - 仅在键盘可见播放时占用活跃解码器，隐藏或设置预览不占池位，空位释放时自动重试。
 */
internal class StudioAnimatedSkin(
    val fileName: String,
    val bucket: StudioSkinImageBucket,
    val drawable: Drawable,
) : Drawable.Callback {
    private val animatable = drawable as Animatable
    private val handler = Handler(Looper.getMainLooper())
    private val generation = mutableIntStateOf(0)
    private var playing = false

    val width: Int get() = drawable.intrinsicWidth.coerceAtLeast(1)
    val height: Int get() = drawable.intrinsicHeight.coerceAtLeast(1)

    fun setPlaying(shouldPlay: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { setPlaying(shouldPlay) }
            return
        }
        if (playing == shouldPlay) return
        playing = shouldPlay
        if (shouldPlay) {
            drawable.callback = this
            animatable.start()
            // 主动推进首帧重绘，确保 AnimatedImageDrawable 在 Compose Canvas 中立刻建立下一帧调度循环
            generation.intValue++
        } else {
            drawable.callback = null
            animatable.stop()
            handler.removeCallbacksAndMessages(this)
        }
    }

    fun release() {
        setPlaying(false)
    }

    fun observeFrame(): Int = generation.intValue

    override fun invalidateDrawable(who: Drawable) {
        generation.intValue++
    }

    override fun scheduleDrawable(who: Drawable, what: Runnable, time: Long) {
        handler.postAtTime(what, this, time)
    }

    override fun unscheduleDrawable(who: Drawable, what: Runnable) {
        handler.removeCallbacks(what, this)
    }
}

private object StudioAnimatedSkinPool {
    private const val MAX_ACTIVE_PLAYERS = 24
    private const val MAX_KEY_ANIMATED_SIDE = 240

    private data class PoolKey(
        val fileName: String,
        val bucket: StudioSkinImageBucket,
        val fileLength: Long,
        val lastModified: Long,
    )

    private class Entry(
        val skin: StudioAnimatedSkin,
        var refCount: Int = 0,
        var playingRefs: Int = 0,
    )

    private class InFlight(val latch: CountDownLatch = CountDownLatch(1))

    private val lock = Any()
    private val entries = LinkedHashMap<PoolKey, Entry>()
    private val inFlight = HashMap<PoolKey, InFlight>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val slotReleaseVersion = mutableIntStateOf(0)

    fun observeSlotReleaseVersion(): Int = slotReleaseVersion.intValue

    private fun maxAnimatedBounds(bucket: StudioSkinImageBucket): Pair<Int, Int> =
        if (bucket == StudioSkinImageBucket.KEY) MAX_KEY_ANIMATED_SIDE to MAX_KEY_ANIMATED_SIDE
        else bucket.maxWidth to bucket.maxHeight

    fun acquireOrLoad(
        context: Context,
        fileName: String,
        bucket: StudioSkinImageBucket,
    ): StudioAnimatedSkin? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val file = StudioSkinImageManager.resolveFile(context, fileName) ?: return null
        if (StudioSkinImageManager.detectAnimatedFile(file) == null) return null
        val key = PoolKey(fileName, bucket, file.length(), file.lastModified())

        while (true) {
            val waiter: InFlight?
            val ownedFlight: InFlight?
            synchronized(lock) {
                entries[key]?.let { existing ->
                    existing.refCount++
                    return existing.skin
                }
                val existingFlight = inFlight[key]
                if (existingFlight != null) {
                    waiter = existingFlight
                    ownedFlight = null
                } else {
                    if (entries.size + inFlight.size >= MAX_ACTIVE_PLAYERS) {
                        return null
                    }
                    val created = InFlight()
                    inFlight[key] = created
                    waiter = null
                    ownedFlight = created
                }
            }
            if (waiter != null) {
                runCatching { waiter.latch.await() }
                continue
            }

            val flight = ownedFlight!!
            val decoded = try {
                val (maxW, maxH) = maxAnimatedBounds(bucket)
                runCatching {
                    val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                        val srcW = info.size.width.coerceAtLeast(1)
                        val srcH = info.size.height.coerceAtLeast(1)
                        if (srcW > maxW || srcH > maxH) {
                            val ratio = min(
                                maxW.toFloat() / srcW.toFloat(),
                                maxH.toFloat() / srcH.toFloat(),
                            )
                            decoder.setTargetSize(
                                (srcW * ratio).roundToInt().coerceAtLeast(1),
                                (srcH * ratio).roundToInt().coerceAtLeast(1),
                            )
                        }
                    } as? AnimatedImageDrawable ?: return@runCatching null
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    StudioAnimatedSkin(fileName, bucket, drawable)
                }.getOrNull()
            } finally {
                // 仅在下方 synchronized 块内完成移除与唤醒
            }

            synchronized(lock) {
                inFlight.remove(key)
                if (decoded == null) {
                    flight.latch.countDown()
                    // 在途解码失败释放了 inFlight 名额，唤醒因满额返回 null 的等待者重试。
                    mainHandler.post { slotReleaseVersion.intValue++ }
                    return null
                }
                entries[key]?.let { existing ->
                    existing.refCount++
                    flight.latch.countDown()
                    mainHandler.post { decoded.release() }
                    return existing.skin
                }
                if (entries.size >= MAX_ACTIVE_PLAYERS) {
                    flight.latch.countDown()
                    mainHandler.post { decoded.release() }
                    return null
                }
                val entry = Entry(decoded, refCount = 1, playingRefs = 0)
                entries[key] = entry
                flight.latch.countDown()
                return decoded
            }
        }
    }

    fun retainPlaying(skin: StudioAnimatedSkin) {
        val shouldStart = synchronized(lock) {
            val entry = entries.values.firstOrNull { it.skin === skin } ?: return
            entry.playingRefs++
            entry.playingRefs == 1
        }
        if (shouldStart) {
            skin.setPlaying(true)
        }
    }

    fun releasePlaying(skin: StudioAnimatedSkin) {
        val shouldStop = synchronized(lock) {
            val entry = entries.values.firstOrNull { it.skin === skin } ?: return
            entry.playingRefs = (entry.playingRefs - 1).coerceAtLeast(0)
            entry.playingRefs == 0
        }
        if (shouldStop) {
            skin.setPlaying(false)
        }
    }

    fun release(skin: StudioAnimatedSkin) {
        var toDispose: StudioAnimatedSkin? = null
        synchronized(lock) {
            val it = entries.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.value.skin === skin) {
                    e.value.refCount = (e.value.refCount - 1).coerceAtLeast(0)
                    if (e.value.refCount == 0) {
                        toDispose = e.value.skin
                        it.remove()
                    }
                    break
                }
            }
        }
        if (toDispose != null) {
            toDispose.release()
            if (Looper.myLooper() == Looper.getMainLooper()) {
                slotReleaseVersion.intValue++
            } else {
                mainHandler.post { slotReleaseVersion.intValue++ }
            }
        }
    }
}

/**
 * 若给定 [bitmap] 来自已保存的动图文件且当前允许播放动图，返回共享的 [StudioAnimatedSkin]；
 * 静态位图或非播放状态（键盘隐藏 / 设置页静态预览）在首行即 O(1) 返回 null，零额外协程与池槽占用。
 */
@Composable
internal fun rememberStudioAnimatedSkin(
    bitmap: ImageBitmap?,
    running: Boolean = LocalStudioAnimatedSkinsRunning.current,
): StudioAnimatedSkin? {
    if (!running) return null
    val ref = StudioSkinImageManager.animatedRefFor(bitmap) ?: return null
    val context = LocalContext.current.applicationContext
    var skin by remember(ref.fileName, ref.bucket) { mutableStateOf<StudioAnimatedSkin?>(null) }
    // 仅当本次加载已结束且因槽位满返回 null 时才订阅空位释放版本号重试，绝不在 IO 解码途中取消在途协程引发自激循环。
    var awaitingSlotRetry by remember(ref.fileName, ref.bucket) { mutableStateOf(false) }
    var retryKey by remember(ref.fileName, ref.bucket) { mutableIntStateOf(0) }
    if (skin == null && awaitingSlotRetry) {
        val currentRelease = StudioAnimatedSkinPool.observeSlotReleaseVersion()
        if (currentRelease != retryKey) {
            awaitingSlotRetry = false
            retryKey = currentRelease
        }
    }

    LaunchedEffect(context, ref.fileName, ref.bucket, retryKey) {
        if (skin != null) return@LaunchedEffect
        awaitingSlotRetry = false
        runOwnedAnimatedSkin(
            acquire = { StudioAnimatedSkinPool.acquireOrLoad(context, ref.fileName, ref.bucket) },
            release = { StudioAnimatedSkinPool.release(it) },
            onActiveChange = { skin = it },
        )
        if (skin == null) {
            awaitingSlotRetry = true
        }
    }

    val active = skin ?: return null
    DisposableEffect(active) {
        StudioAnimatedSkinPool.retainPlaying(active)
        onDispose {
            StudioAnimatedSkinPool.releasePlaying(active)
        }
    }
    return active
}

internal fun DrawScope.drawStudioAnimatedSkin(
    skin: StudioAnimatedSkin,
    dstOffset: IntOffset,
    dstSize: IntSize,
    alpha: Float,
    clipToCanvas: Boolean = true,
) {
    if (dstSize.width <= 0 || dstSize.height <= 0 || alpha <= 0.005f) return
    skin.observeFrame()
    val w = skin.width
    val h = skin.height
    val drawBody: DrawScope.() -> Unit = {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val save = native.save()
            try {
                skin.drawable.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                native.translate(dstOffset.x.toFloat(), dstOffset.y.toFloat())
                native.scale(dstSize.width.toFloat() / w.toFloat(), dstSize.height.toFloat() / h.toFloat())
                skin.drawable.setBounds(0, 0, w, h)
                skin.drawable.draw(native)
            } finally {
                native.restoreToCount(save)
            }
        }
    }
    if (clipToCanvas) {
        clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height, block = drawBody)
    } else {
        drawBody()
    }
}


/**
 * 原子化持有并释放动图资源：在 IO 调度器内取得句柄后立即登记至 [java.util.concurrent.atomic.AtomicReference]，
 * 即使在 `withContext` 返回主线程的瞬间协程被取消，外层 `finally` 仍保证幂等释放，彻底消除引用泄漏窗口。
 */
internal suspend fun <T> runOwnedAnimatedSkin(
    acquire: () -> T?,
    release: (T) -> Unit,
    onActiveChange: (T?) -> Unit,
    ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
) {
    val owned = java.util.concurrent.atomic.AtomicReference<T?>(null)
    try {
        val loaded = withContext(ioDispatcher) {
            acquire()?.also { owned.set(it) }
        } ?: return
        onActiveChange(loaded)
        kotlinx.coroutines.awaitCancellation()
    } finally {
        onActiveChange(null)
        owned.getAndSet(null)?.let(release)
    }
}
