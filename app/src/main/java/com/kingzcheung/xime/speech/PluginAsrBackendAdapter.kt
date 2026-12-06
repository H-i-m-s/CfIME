package com.kingzcheung.xime.speech

import com.kingzcheung.xime.plugin.core.api.AsrPluginBackend
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.plugin.core.api.AsrPluginState
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.stats.VoiceStatsRoute
import com.kingzcheung.xime.util.FileLogger
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 语音插件 → 宿主语音后端。按插件的能力声明（manifest capabilities.speech）多做三件事：
 * - `languages: any`：录音语言（zh/en/ja）交给插件，不再只限中文；
 * - `keepsPunctuation: true`：插件给的最终结果自带标点（跟随「自动加标点」和逐项开关）；
 * - `inputMode: batch`（录完整段上传）：收尾等 30 秒；停止时插件报错，就把这段录音交给本地模型
 *   识别，并用 [onNotice] 在键盘上说明，不会无声无息地结束。本地也不行才报错。
 * - 流式插件说话途中报错（连不上、半路断线）：宿主不取消这次输入，整段录音照收，
 *   松手时交给本地模型。
 */
class PluginAsrBackendAdapter(
    private val pluginName: String,
    private val pluginBackend: AsrPluginBackend,
    private val capabilities: PluginCapabilities.SpeechCapabilities = PluginCapabilities.SpeechCapabilities(),
    private val localFallback: () -> AsrBackend? = { null },
    private val onNotice: (String) -> Unit = {},
    /** 插件自己的 ID，只给统计归属用；位置参数调用不受影响。 */
    private val pluginId: String = "",
) : AsrBackend {

    override val name: String = pluginName

    /** 插件返回了就记插件；这次是本地补识别的（降级）就记本地。 */
    override val statsRoute: VoiceStatsRoute
        get() = if (degraded) VoiceStatsRoute.LOCAL else VoiceStatsRoute.plugin(pluginId, pluginName)

    override val finishTimeoutMs: Long
        get() = if (capabilities.isBatch || degraded) BATCH_FINISH_TIMEOUT_MS else super.finishTimeoutMs

    /** 插件已废、这段录音交给本地模型：宿主据此把收尾等待窗口放宽到本地识别的需要。 */
    override val awaitingLocalFallback: Boolean get() = degraded

    /** 只有插件自己的结果带标点；本地模型补识别的那段没有。 */
    @Volatile private var keepsPunctuation = false
    override val resultKeepsPunctuation: Boolean get() = keepsPunctuation

    private var resultCallback: ((String) -> Unit)? = null
    private var partialResultCallback: ((String) -> Unit)? = null
    private var stateCallback: ((RecognitionState) -> Unit)? = null
    private var errorCallback: ((String) -> Unit)? = null

    /** batch 插件这段的录音，留给失败时本地补识别；流式插件也留，中途断线时用同一份。 */
    private val audio = ByteArrayOutputStream()
    // 预热的线程要在 start() 之后读它，见 startLocalWarmup。
    @Volatile private var language = InputLanguage.CHINESE
    @Volatile private var stopping = false
    @Volatile private var stopFailure: String? = null
    /** 说话途中收到的失败：插件已废，但这次输入还在继续，松手后交给本地模型。 */
    @Volatile private var sessionFailure: String? = null
    @Volatile private var canceled = false
    @Volatile private var released = false

    /** 这次会话是否已经在后台预热本地模型（插件一报错就起，见 [startLocalWarmup]）。 */
    @Volatile private var localWarmupStarted = false

    /**
     * 这条会话的最终结果回来了（或者等不到了）：收尾时用它决定要不要用本地模型兜底。
     * 每次开新会话重建（latch 不能重置）。
     */
    @Volatile private var finalArrived = CountDownLatch(1)

    /**
     * 这次会话已经转成本地补齐。用它而不是 sessionFailure 判断收尾窗口：
     * stop() 里会把 sessionFailure 清掉，而宿主读 finishTimeoutMs 可能晚于那一刻，
     * 本地模型冷加载需要的时间不能被 8 秒的默认窗口提前打断。
     */
    @Volatile private var degraded = false

    private val listener = object : AsrPluginListener {
        override fun onFinal(text: String) {
            // 用户已经取消了这次输入（或后端已释放）：插件迟到的结果不能再上屏。
            if (canceled || released) return
            keepsPunctuation = capabilities.keepsPunctuation
            resultCallback?.invoke(text)
            finalArrived.countDown()
        }

        override fun onPartial(text: String) {
            if (canceled || released) return
            partialResultCallback?.invoke(text)
        }

        override fun onError(message: String) {
            // 用户已经取消了这次输入，插件迟到的错误不用再报。
            if (canceled || released) return
            // 停止（收尾）期间报错：不马上报给宿主，stop() 里改用本地模型。
            if (stopping) {
                stopFailure = message
                return
            }
            // 说话途中失败（一开口就连不上、半路断线）：插件已经废了，但用户还在说，
            // 这里不能把错误交给宿主去取消这次输入。记下来，录音继续留，松手时本地补识别。
            if (sessionFailure == null && message.isNotBlank()) {
                sessionFailure = message
                degraded = true
                FileLogger.w(TAG, "plugin=$pluginName failed while listening, switching to local model: $message")
                // 用户还在说，现在就告诉他这一段改由本地识别，别等松手才弹一句「没识别出来」。
                onNotice("$pluginName 连不上（$message），这一段改用本地模型识别")
                // 同时后台把本地模型加载起来：松手时只差最后一遍识别，不再等冷加载。
                startLocalWarmup()
                // 收尾正在等结果时，报错也该把它叫醒，不用硬等到超时。
                finalArrived.countDown()
                return
            }
            errorCallback?.invoke(message)
        }

        override fun onStateChanged(state: AsrPluginState) {
            stateCallback?.invoke(state.toRecognitionState())
        }
    }

    override fun setCallbacks(
        onResult: (String) -> Unit,
        onPartialResult: ((String) -> Unit)?,
        onStateChange: (RecognitionState) -> Unit,
        onError: (String) -> Unit
    ) {
        resultCallback = onResult
        partialResultCallback = onPartialResult
        stateCallback = onStateChange
        errorCallback = onError
        pluginBackend.setListener(listener)
    }

    override fun initialize(): Boolean = pluginBackend.initialize()

    override fun start(): Boolean {
        language = InputLanguage.CHINESE
        beginSession()
        val ok = pluginBackend.start()
        // 一开口就连不上：插件已报过原因，这次不当失败处理，录音留给本地模型。
        return ok || degraded
    }

    override fun start(language: InputLanguage): Boolean {
        if (!capabilities.anyLanguage) return super.start(language)
        this.language = language
        beginSession()
        val ok = pluginBackend.start(language.id)
        return ok || degraded
    }

    private fun beginSession() {
        canceled = false
        sessionFailure = null
        degraded = false
        localWarmupStarted = false
        finalArrived = CountDownLatch(1)
        resetAudio()
    }

    override fun processAudioChunk(buffer: ByteArray) {
        // 不论 batch 还是流式都留一份：流式中途断线时，这段录音要交给本地模型。
        synchronized(audio) { audio.write(buffer) }
        if (!degraded) pluginBackend.processAudioChunk(buffer)
    }

    override fun stop() {
        stopFailure = null
        val midSession = sessionFailure
        sessionFailure = null
        stopping = true
        try {
            // 中途已经失败的插件不再 stop（它会再报一次错）；直接丢弃它的连接。
            if (midSession == null) pluginBackend.stop() else runCatching { pluginBackend.cancel() }
        } finally {
            stopping = false
        }
        val failure = stopFailure ?: midSession
        stopFailure = null
        val pcm = synchronized(audio) { audio.toByteArray().also { audio.reset() } }
        if (failure == null) {
            // 插件 stop() 只发出结束信号，最终结果由服务端异步回调（正常 1~2 秒）。
            // 以前这里立刻返回，靠宿主 3.5 秒后释放后端兜底：回程慢一点结果就被丢掉，
            // 而且不报错、也不走本地，用户看到的是说完话什么都没有。
            // 现在等一个有界窗口：等到就正常结束，等不到或等待期间报错，整段交本地。
            val arrived = try {
                finalArrived.await(resultWaitMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
            if (arrived && sessionFailure == null) return
            if (canceled || released) return
            // 超时也要按降级处理：本地模型冷加载的时间由 finishTimeoutMs 单独给。
            degraded = true
            val lateFailure = sessionFailure ?: "等了 ${resultWaitMs / 1000} 秒没有返回结果"
            sessionFailure = null
            // 插件可能已经把它给的临时文字显示在屏幕上，先清掉，免得本地结果与旧字并排。
            partialResultCallback?.invoke("")
            if (recognizeLocally(pcm)) {
                onNotice("$pluginName 没有返回结果（$lateFailure），这次已改用本地模型")
            } else {
                errorCallback?.invoke("$pluginName：$lateFailure；本地模型也没能识别")
                stateCallback?.invoke(RecognitionState.ERROR)
            }
            return
        }
        // 收尾阶段才失败的（midSession 为空）：在线这条路已经放弃，这一段改由本地模型认。
        // 这里也要置降级：结果要等本地把整段认完，宿主得据此把收尾窗口放宽。
        degraded = true
        // 流式插件失败前可能已经把它给的临时文字显示在屏幕上，先清掉，免得本地结果与旧字并排。
        if (midSession != null) partialResultCallback?.invoke("")
        if (recognizeLocally(pcm)) {
            // 说话途中就报错的（midSession）：提示在报错那一刻已经弹过，这里不再重复。
            // 只有收尾阶段才报错的才需要补一句，用户此前什么都不知道。
            if (midSession == null) onNotice("$pluginName 没识别出来（$failure），这次已改用本地模型")
        } else {
            errorCallback?.invoke("$pluginName：$failure；本地模型也没能识别")
            stateCallback?.invoke(RecognitionState.ERROR)
        }
    }

    /**
     * 插件废了：立刻在后台把本地模型加载起来。用户还在说话，这段时间正好够一次冷加载，
     * 松手时 [recognizeLocally] 只需要跑识别本身。
     *
     * 本地后端是单例（AsrSupport 缓存同一个实例），initialize 带锁：
     * 预热没跑完时 recognizeLocally 里的 initialize 会等它，不会加载两次。
     */
    private fun startLocalWarmup() {
        synchronized(this) {
            if (localWarmupStarted) return
            localWarmupStarted = true
        }
        val local = runCatching { localFallback() }.getOrNull() ?: return
        // 预热的回调一律丢弃：这一段的结果由 recognizeLocally 统一交付，不能抢先上屏。
        runCatching {
            local.setCallbacks(onResult = {}, onPartialResult = null, onStateChange = {}, onError = {})
        }
        Thread({ runCatching { local.initialize(language) } }, "AsrLocalWarmup").start()
    }

    /**
     * 收尾时等最终结果的上限。流式插件正常 1~2 秒就回，给 3 秒（用户接受「最多等两三秒」）；
     * 整段上传（batch）本来就慢，按 [finishTimeoutMs] 留 1 秒余量，
     * 避免和宿主的收尾看门狗（读同一个值）刚好撞在一起。
     */
    private val resultWaitMs: Long
        get() = if (capabilities.isBatch) (finishTimeoutMs - 1_000L).coerceAtLeast(3_000L) else 3_000L

    /** 把这段录音交给本地模型识别；本地也不可用时返回 false。 */
    private fun recognizeLocally(pcm: ByteArray): Boolean {
        if (pcm.isEmpty()) {
            FileLogger.w(TAG, "local fallback skipped: no audio captured")
            return false
        }
        val local = runCatching { localFallback() }.getOrNull()
        if (local == null) {
            FileLogger.w(TAG, "local fallback unavailable: no local backend")
            return false
        }
        return try {
            var text: String? = null
            local.setCallbacks(onResult = { text = (text.orEmpty() + it) }, onPartialResult = null,
                onStateChange = {}, onError = {})
            if (!local.initialize(language) || !local.start(language)) {
                FileLogger.w(TAG, "local fallback failed: local model not ready, language=${language.id}")
                return false
            }
            pcm.asList().chunked(3200).forEach { local.processAudioChunk(it.toByteArray()) }
            local.stop()
            keepsPunctuation = false
            resultCallback?.invoke(text.orEmpty())
            stateCallback?.invoke(RecognitionState.IDLE)
            // 只记长度：用户说的话不进日志。
            FileLogger.w(TAG, "local fallback ok: chars=${text.orEmpty().length}, audioBytes=${pcm.size}")
            true
        } catch (error: Exception) {
            FileLogger.w(TAG, "local fallback failed: ${error.message}")
            false
        } finally {
            runCatching { local.release() }
        }
    }

    override fun cancel() {
        canceled = true
        sessionFailure = null
        degraded = false
        resetAudio()
        pluginBackend.cancel()
    }

    override fun release() {
        released = true
        canceled = true
        sessionFailure = null
        degraded = false
        resetAudio()
        pluginBackend.release()
    }

    override fun isAvailable(): Boolean = true

    private fun resetAudio() {
        synchronized(audio) { audio.reset() }
    }

    private fun AsrPluginState.toRecognitionState(): RecognitionState = when (this) {
        AsrPluginState.IDLE -> RecognitionState.IDLE
        AsrPluginState.LISTENING -> RecognitionState.LISTENING
        AsrPluginState.PROCESSING -> RecognitionState.PROCESSING
        AsrPluginState.ERROR -> RecognitionState.ERROR
    }

    private companion object {
        const val TAG = "PluginAsrBackendAdapter"
        const val BATCH_FINISH_TIMEOUT_MS = 30_000L
    }
}
