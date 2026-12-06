package com.kingzcheung.xime.speech

import com.kingzcheung.xime.plugin.core.api.AsrPluginBackend
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 语音插件适配：在线失败时这段录音改用本地模型（batch 在停止时失败、流式在说话途中失败都算）；
 * 只有插件自己的结果保留标点；语言交给声明了 any 的插件。
 */
class PluginAsrBackendAdapterTest {

    private class FakePlugin(
        /** stop() 里报的错误。 */
        val error: String? = null,
        val text: String = "你好。",
        /** 第一次送音时报的错误：模拟流式插件半路断线。 */
        val failOnChunk: String? = null,
        /** 一开口就连不上：start 返回 false 并报错。 */
        val failOnStart: String? = null,
    ) : AsrPluginBackend {
        var callback: AsrPluginListener? = null
        var startedWith: String? = null
        var failed = false
        val received = ArrayList<Byte>()
        override val isRunning: Boolean = false
        override fun setListener(listener: AsrPluginListener) { callback = listener }
        override fun initialize(): Boolean = true
        override fun start(): Boolean = startWith("")
        override fun start(languageId: String): Boolean = startWith(languageId)

        private fun startWith(languageId: String): Boolean {
            startedWith = languageId
            val reason = failOnStart ?: return true
            failed = true
            callback?.onError(reason)
            return false
        }

        override fun processAudioChunk(pcm: ByteArray) {
            received += pcm.toList()
            val reason = failOnChunk ?: return
            if (failed) return
            failed = true
            callback?.onError(reason)
        }

        override fun stop() {
            val reason = error ?: run { callback?.onFinal(text); return }
            failed = true
            callback?.onError(reason)
        }

        override fun cancel() {}
        override fun release() {}
    }

    private class FakeLocal(val text: String = "本地结果") : AsrBackend {
        override val name = "本地"
        var bytes = 0
        private var onResult: ((String) -> Unit)? = null
        override fun setCallbacks(onResult: (String) -> Unit, onPartialResult: ((String) -> Unit)?,
                                  onStateChange: (RecognitionState) -> Unit, onError: (String) -> Unit) { this.onResult = onResult }
        override fun initialize(): Boolean = true
        override fun start(): Boolean = true
        override fun start(language: InputLanguage): Boolean = true
        override fun processAudioChunk(buffer: ByteArray) { bytes += buffer.size }
        override fun stop() { onResult?.invoke(text) }
        override fun cancel() {}
        override fun release() {}
        override fun isAvailable(): Boolean = true
    }

    private val batch = PluginCapabilities.SpeechCapabilities(inputMode = "batch", supportsPartialResults = false,
        keepsPunctuation = true, anyLanguage = true)

    private val streaming = PluginCapabilities.SpeechCapabilities()

    private class Sink {
        val results = ArrayList<String>()
        val partials = ArrayList<String>()
        val errors = ArrayList<String>()
        val states = ArrayList<RecognitionState>()
        val notices = ArrayList<String>()
        fun bind(backend: AsrBackend) = backend.setCallbacks(onResult = { results += it },
            onPartialResult = { partials += it }, onStateChange = { states += it }, onError = { errors += it })
    }

    @Test
    fun `插件结果保留标点，收尾等 30 秒`() {
        val sink = Sink()
        val adapter = PluginAsrBackendAdapter("在线语音", FakePlugin(), batch, onNotice = { sink.notices += it })
        sink.bind(adapter)
        assertTrue(adapter.start(InputLanguage.ENGLISH))
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertEquals(listOf("你好。"), sink.results)
        assertTrue(adapter.resultKeepsPunctuation)
        assertEquals(30_000L, adapter.finishTimeoutMs)
        assertFalse("正常拿回结果时没降级，宿主按自己的预算收尾", adapter.awaitingLocalFallback)
        assertTrue(sink.notices.isEmpty())
    }

    @Test
    fun `整段上传失败时这段录音改用本地模型并提示`() {
        val sink = Sink()
        val local = FakeLocal()
        val adapter = PluginAsrBackendAdapter("在线语音", FakePlugin(error = "密钥不对或没有权限（401）"), batch,
            localFallback = { local }, onNotice = { sink.notices += it })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(6400))
        adapter.stop()
        assertEquals(listOf("本地结果"), sink.results)
        assertEquals(6400, local.bytes)
        assertFalse("本地补识别的那段没有服务端标点", adapter.resultKeepsPunctuation)
        assertTrue(sink.errors.isEmpty())
        assertTrue(sink.notices.single().contains("401"))
    }

    @Test
    fun `本地也不可用时报错`() {
        val sink = Sink()
        val adapter = PluginAsrBackendAdapter("在线语音", FakePlugin(error = "连不上接口"), batch)
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertTrue(sink.results.isEmpty())
        assertTrue(sink.errors.single().contains("连不上接口"))
        assertEquals(RecognitionState.ERROR, sink.states.last())
        assertTrue("本地也认不出来时仍处于降级状态，宿主要等完本地这一段", adapter.awaitingLocalFallback)
    }

    @Test
    fun `流式插件说话中断线，不取消输入，整段改用本地模型`() {
        val sink = Sink()
        val local = FakeLocal()
        val plugin = FakePlugin(failOnChunk = "豆包连接失败：连不上")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, streaming,
            localFallback = { local }, onNotice = { sink.notices += it })
        sink.bind(adapter)
        assertTrue(adapter.start(InputLanguage.CHINESE))
        assertFalse("还没报错时不算降级", adapter.awaitingLocalFallback)
        adapter.processAudioChunk(ByteArray(320))
        // 插件已经废了：后面的音只留在宿主，不再给它。
        adapter.processAudioChunk(ByteArray(320))
        assertEquals("断线不能立刻取消这次输入", emptyList<String>(), sink.errors)
        adapter.stop()
        assertTrue("降级后宿主要等本地识别", adapter.awaitingLocalFallback)
        assertEquals(640, local.bytes)
        assertEquals(listOf("本地结果"), sink.results)
        assertEquals("插件只该收到断线前那一块", 320, plugin.received.size)
        assertTrue(sink.errors.isEmpty())
        assertTrue(sink.notices.single().contains("豆包连接失败"))
        assertEquals("清掉插件留在屏幕上的临时文字", listOf(""), sink.partials)
        assertEquals("本地补识别要留够冷加载时间", 30_000L, adapter.finishTimeoutMs)
    }

    @Test
    fun `流式插件一开口就连不上，不当失败，松手后本地模型兜底`() {
        val sink = Sink()
        val local = FakeLocal()
        val plugin = FakePlugin(failOnStart = "连不上豆包语音")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, streaming,
            localFallback = { local }, onNotice = { sink.notices += it })
        sink.bind(adapter)
        assertTrue("一开口失败也不能取消这次输入", adapter.start(InputLanguage.CHINESE))
        adapter.processAudioChunk(ByteArray(1280))
        adapter.stop()
        assertEquals(1280, local.bytes)
        assertEquals(listOf("本地结果"), sink.results)
        assertTrue(sink.errors.isEmpty())
        assertTrue(sink.notices.single().contains("连不上豆包语音"))
    }

    @Test
    fun `流式插件在停止时报错也改用本地模型，不再只报错`() {
        val sink = Sink()
        val local = FakeLocal()
        val adapter = PluginAsrBackendAdapter("豆包语音", FakePlugin(error = "断线"), streaming,
            localFallback = { local }, onNotice = { sink.notices += it })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(640))
        adapter.stop()
        assertEquals(listOf("本地结果"), sink.results)
        assertTrue(sink.errors.isEmpty())
    }

    @Test
    fun `取消的会话不会因为插件报错而转成本地`() {
        val sink = Sink()
        val local = FakeLocal()
        val plugin = FakePlugin(failOnChunk = "连接断了")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, streaming, localFallback = { local })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.cancel()
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertEquals(0, local.bytes)
        assertTrue(sink.results.isEmpty())
    }

    @Test
    fun `流式插件仍只认中文`() {
        val adapter = PluginAsrBackendAdapter("腾讯云", FakePlugin(), streaming)
        Sink().bind(adapter)
        assertTrue(runCatching { adapter.start(InputLanguage.ENGLISH) }.isFailure)
    }

    @Test
    fun `声明 languages any 的插件收到录音语言`() {
        val plugin = FakePlugin()
        val adapter = PluginAsrBackendAdapter("在线语音", plugin, batch)
        Sink().bind(adapter)
        adapter.start(InputLanguage.JAPANESE)
        assertEquals("ja", plugin.startedWith)
    }
}
