package com.kingzcheung.xime.speech

import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.stats.VoiceStatsRoute

interface AsrBackend {
    val name: String
    /** Bounded finalization allowance; capture releases the microphone before waiting. */
    val finishTimeoutMs: Long get() = 8000L

    /**
     * 这次会话的在线识别已被放弃，正在或将要改用本地模型兜底。
     *
     * 宿主在松手后用 [finishTimeoutMs] 排收尾超时；降级之后结果要等本地模型把整段认完，
     * 比在线回包慢，宿主靠这个标记把等待窗口再放宽一次，不拿部分结果提前结束会话。
     * 默认 false：这个后端不会中途降级，按自己的预算收尾即可。
     */
    val awaitingLocalFallback: Boolean get() = false
    
    fun setCallbacks(
        onResult: (String) -> Unit,
        onPartialResult: ((String) -> Unit)? = null,
        onStateChange: (RecognitionState) -> Unit,
        onError: (String) -> Unit
    )
    
    fun initialize(): Boolean
    /** Local warmup uses the same language as the upcoming recording; legacy plugins ignore it. */
    fun initialize(language: InputLanguage): Boolean = initialize()
    /** On-demand capture must not wait for optional model warmup. */
    fun prepareForRecording(language: InputLanguage): Boolean = initialize(language)
    fun start(): Boolean
    /** Legacy online plugins have no language contract; preserve Chinese and reject unverified routing. */
    fun start(language: InputLanguage): Boolean {
        require(language == InputLanguage.CHINESE) { "当前语音服务不支持${language.displayName}，请改用本机多语言模型" }
        return start()
    }
    /** Only true if the current recognizer and its configured pipeline support this language. */
    fun canContinueIn(language: InputLanguage): Boolean = false
    /** 最近一次 onResult 的文字是否自带标点（内置在线接口返回服务端原文）。默认 false：本地模型、
     *  插件和在线失败后的本地回退都按原有空格化处理，只有真正产出标点的后端才声明。 */
    val resultKeepsPunctuation: Boolean get() = false
    /** 这次识别实际走的来源（本地/云端/插件），只给本机统计用；null 表示不区分来源。 */
    val statsRoute: VoiceStatsRoute? get() = null
    /** 是否为本机离线识别后端（不上传任何音频）。仅本地后端在停止录音产出的定稿允许进入混合模式的在线文本校正。 */
    val isLocalBackend: Boolean get() = false
    fun processAudioChunk(buffer: ByteArray)
    fun stop()
    fun cancel()
    /**
     * 另一个线程正卡在 [stop] 里等最终结果，而这份结果已经没人要（用户又按了开始，旧会话的结果会被作废）：
     * 让它尽快返回。只用于本地识别（不再等整段重识别）；默认什么都不做，照旧等。
     */
    fun abandonFinishing() {}
    fun release()
    fun isAvailable(): Boolean
}
