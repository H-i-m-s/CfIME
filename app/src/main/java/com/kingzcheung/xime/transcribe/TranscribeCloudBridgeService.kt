package com.kingzcheung.xime.transcribe

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.AsrPlugin
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.service.ITranscribeCloudBridge
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.speech.OnlineProvider
import com.kingzcheung.xime.speech.OnlineSpeechApi
import com.kingzcheung.xime.speech.SpeechRouteResolver
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 云端分段转写的桥接服务，跑在主进程（`:asr` 转写进程里没有插件运行时，读到的设置也可能是旧的）。
 *
 * [TranscribeEngineService] 在 `:asr` 进程里按段调用 [ITranscribeCloudBridge.transcribeSegment]，
 * 这里在主进程现读最新设置与输入语言，内置在线语音与语音插件走同一个入口。
 * AIDL 方法在 Binder 线程执行，不切主线程。
 */
class TranscribeCloudBridgeService : Service() {

    companion object {
        private const val TAG = "TranscribeCloudBridge"

        /** 插件系统还没初始化完时，最多等这么久再查一次提供者。 */
        private const val PLUGIN_WAIT_MS = 3_000L
        private const val PLUGIN_POLL_MS = 150L
        /** 送插件识别的 PCM 每段字节数（100 ms，16 kHz 单声道 16 位）。 */
        private const val PLUGIN_CHUNK_BYTES = 3_200
        /** 整段上传类插件等结果的上限；流式插件给 15 秒。 */
        private const val BATCH_TIMEOUT_MS = 60_000L
        private const val STREAM_TIMEOUT_MS = 15_000L

        private const val REASON_UNCONFIGURED_BUILTIN = "所选在线语音还没配置"
        private const val REASON_UNCONFIGURED_PLUGIN = "所选语音插件未配置"
        private const val REASON_BUILTIN_FAILED = "在线语音识别失败"
        private const val REASON_PLUGIN_INIT_FAILED = "语音插件初始化失败"
        private const val REASON_PLUGIN_CHINESE_ONLY = "该语音插件只支持中文"
        private const val REASON_PLUGIN_START_FAILED = "语音插件没能开始识别"
        private const val REASON_PLUGIN_NO_RESULT = "语音插件没有返回结果"
    }

    private sealed interface PluginOutcome {
        data class Text(val text: String) : PluginOutcome
        data class Error(val message: String) : PluginOutcome
    }

    private val binder = object : ITranscribeCloudBridge.Stub() {
        override fun transcribeSegment(providerId: String?, wavPath: String?, startSample: Long, endSample: Long): String {
            if (providerId.isNullOrBlank()) throw IllegalStateException("没有指定在线语音提供者")
            if (wavPath.isNullOrBlank()) throw IllegalStateException("音频文件路径为空")
            return transcribe(providerId, wavPath, startSample, endSample)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun transcribe(providerId: String, wavPath: String, startSample: Long, endSample: Long): String {
        val language = currentLanguage()
        val provider = awaitProvider(providerId) ?: throw IllegalStateException(
            if (providerId == OnlineSpeechApi.BUILTIN_ID) "找不到内置在线语音" else "找不到所选语音插件，请确认它已安装并启用",
        )
        if (!provider.enabled) throw IllegalStateException("所选在线语音未启用")
        if (!provider.configured) {
            throw IllegalStateException(if (provider.builtIn) REASON_UNCONFIGURED_BUILTIN else REASON_UNCONFIGURED_PLUGIN)
        }
        val samples = TranscribeStore.readWavSlice(File(wavPath), startSample, endSample)
        if (samples.isEmpty()) return ""
        val pcm = toPcm16(samples)
        return if (provider.builtIn) transcribeBuiltIn(pcm, language) else transcribeWithPlugin(providerId, pcm, language)
    }

    /** 输入法当前输入语言；未标注时按中文。 */
    private fun currentLanguage(): InputLanguage {
        val language = InputModes.languageOf(SettingsPreferences.getCurrentSchema(this))
        return if (language == InputLanguage.UNSPECIFIED) InputLanguage.CHINESE else language
    }

    /** 插件系统可能还在初始化：先查一次，没找到且插件系统未就绪时轮询等待至多 3 秒再查。 */
    private fun awaitProvider(providerId: String): OnlineProvider? {
        onlineProvider(providerId)?.let { return it }
        if (ExtensionManager.isInitialized()) return null
        val deadline = System.currentTimeMillis() + PLUGIN_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(PLUGIN_POLL_MS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
            onlineProvider(providerId)?.let { return it }
            if (ExtensionManager.isInitialized()) return null
        }
        return null
    }

    private fun onlineProvider(providerId: String): OnlineProvider? =
        SpeechRouteResolver.onlineProviders(this).firstOrNull { it.id == providerId }

    private fun transcribeBuiltIn(pcm: ByteArray, language: InputLanguage): String {
        val result = OnlineSpeechApi.transcribe(this, pcm, language, speechContext = OnlineSpeechApi.transcribeSpeechContext(this))
        result.exceptionOrNull()?.let { error ->
            throw IllegalStateException(error.message?.takeIf { it.isNotBlank() } ?: REASON_BUILTIN_FAILED, error)
        }
        return result.getOrThrow().trim()
    }

    // 语音插件的插件能力声明（SpeechCapabilities）里没有热词字段，宿主的热词送不到插件；
    // 插件路径的识别结果仍可被后续本地精修用热词再校一遍。
    private fun transcribeWithPlugin(providerId: String, pcm: ByteArray, language: InputLanguage): String {
        val plugin = findEnabledPlugin(providerId) ?: throw IllegalStateException("所选语音插件未启用")
        val pluginName = pluginName(providerId)
        val capabilities = plugin.getCapabilities()
        val backend = plugin.createBackend(applicationContext)
        val latch = CountDownLatch(1)
        val outcome = AtomicReference<PluginOutcome?>(null)
        try {
            backend.setListener(object : AsrPluginListener {
                override fun onFinal(text: String) {
                    if (outcome.compareAndSet(null, PluginOutcome.Text(text))) latch.countDown()
                }

                override fun onError(message: String) {
                    if (outcome.compareAndSet(null, PluginOutcome.Error(message))) latch.countDown()
                }
            })
            if (!backend.initialize()) throw IllegalStateException(REASON_PLUGIN_INIT_FAILED)
            val started = if (capabilities.anyLanguage) {
                backend.start(language.id)
            } else {
                if (language != InputLanguage.CHINESE) throw IllegalStateException(REASON_PLUGIN_CHINESE_ONLY)
                backend.start()
            }
            if (!started) throw IllegalStateException(REASON_PLUGIN_START_FAILED)
            var offset = 0
            while (offset < pcm.size) {
                val end = minOf(offset + PLUGIN_CHUNK_BYTES, pcm.size)
                backend.processAudioChunk(pcm.copyOfRange(offset, end))
                offset = end
            }
            backend.stop()
            val timeoutMs = if (capabilities.isBatch) BATCH_TIMEOUT_MS else STREAM_TIMEOUT_MS
            val arrived = try {
                latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
            if (!arrived) throw IllegalStateException(REASON_PLUGIN_NO_RESULT)
            return when (val result = outcome.get()) {
                is PluginOutcome.Text -> result.text.trim()
                is PluginOutcome.Error -> throw IllegalStateException("$pluginName：${result.message.ifBlank { "识别失败" }}")
                null -> throw IllegalStateException(REASON_PLUGIN_NO_RESULT)
            }
        } finally {
            runCatching { backend.release() }
        }
    }

    private fun findEnabledPlugin(providerId: String): AsrPlugin? = runCatching {
        ExtensionManager.getEnabledAsrPlugins(this).firstOrNull { it.first == providerId }?.second
    }.onFailure { FileLogger.w(TAG, "query enabled asr plugins failed: ${it.message}") }.getOrNull()

    private fun pluginName(providerId: String): String = runCatching {
        ExtensionManager.getAllInstalledPlugins().firstOrNull { it.id == providerId }?.name?.takeIf { it.isNotBlank() }
    }.getOrNull() ?: providerId

    /** 与 [TranscribeStore.Wav16kWriter.writeFloats] 相同的量化规则：16 kHz 单声道 16 位小端 PCM。 */
    private fun toPcm16(samples: FloatArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            buf.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        }
        return bytes
    }
}
