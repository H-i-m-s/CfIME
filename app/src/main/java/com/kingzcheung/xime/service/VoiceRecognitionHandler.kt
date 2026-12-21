package com.kingzcheung.xime.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.Toast
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.speech.AsrBackendFactory
import com.kingzcheung.xime.speech.CorrectionGuard
import com.kingzcheung.xime.speech.RecognitionState
import com.kingzcheung.xime.speech.SpeechRecognitionManager
import com.kingzcheung.xime.speech.SpeechSegment
import com.kingzcheung.xime.speech.VoiceTextCorrectionApi
import com.kingzcheung.xime.speech.VoiceTextCorrector
import com.kingzcheung.xime.settings.IncognitoState
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.stats.VoiceStatsRoute
import com.kingzcheung.xime.util.FileLogger

/** 语音写入一次识别文本后的真实回执，区分本地已接受、远端已派发、跳过（如选区保护）与宿主拒写。 */
internal enum class VoiceWriteOutcome { NONE, LOCAL_ACCEPTED, REMOTE_DISPATCHED, SKIPPED, REJECTED }

/** 与具体输入会话绑定的本地已接受写入回执（一次性消费，供松手自动发送校验）。 */
internal data class VoiceLocalReceipt(val inputSessionId: Long, val textLength: Int)

/** 实时检测宿主输入框是否存在非折叠选区（同时核对 getSelectedText 与 ExtractedText，绕过本地前文缓存）。 */
internal fun hasActiveHostSelection(ic: InputConnection): Boolean {
    val live = (ic as? TrackedInputConnection)?.base ?: ic
    if (!runCatching { live.getSelectedText(0) }.getOrNull().isNullOrEmpty()) return true
    val extracted = runCatching { live.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return false
    return extracted.selectionStart >= 0 && extracted.selectionEnd >= 0 && extracted.selectionStart != extracted.selectionEnd
}

class VoiceRecognitionHandler(
    private val context: Context,
    private val onStateChanged: (InputUIState) -> Unit,
    private val getState: () -> InputUIState,
    private val getInputConnection: () -> InputConnection?,
    private val onVoiceComplete: () -> Unit = {},
    /** 录音停止即恢复工具栏；最终文本仍允许后台收尾。 */
    private val onRecordingStopped: () -> Unit = {},
    private val onAmplitudeChanged: (Float) -> Unit = {},
    private val onSpectrumChanged: (FloatArray) -> Unit = {},
    /** 语音向输入框写入 composing 文本时回调（标记 composing 区域存在，供 endComposingInputBox 判断）。 */
    private val onComposingWritten: () -> Unit = {},
    /** manager 工厂，供测试注入 mock。 */
    private val managerFactory: (Context) -> SpeechRecognitionManager = { SpeechRecognitionManager(it) },
    /** 超时调度器，供测试注入并手动推进。 */
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    /**
     * 隔空输入：开着并且有可发的电脑时返回发送函数（开始说话时取一次）。说完的话交给它发到电脑，
     * 手机输入框里只用 composing 预览，句子说完即清掉，不上屏。
     */
    private val remoteTyping: () -> ((String) -> Unit)? = { null },
    /**
     * 「繁体输出」开着（或当前是注音）时返回简转繁函数（和打字同一张 OpenCC 表），否则 null：
     * 中文语音的预览、上屏、隔空输入都按它出正体。每次出字时取，设置中途改了下一句起生效。
     */
    private val traditionalConverter: () -> ((String) -> String)? = { null },
    /**
     * 每次开始说话、取输入框之前调用：宿主借此定下这次写进哪个框（键盘自己的翻译栏、剪贴板搜索等，见 [VoiceTarget]），
     * 说完前不换。
     */
    private val onSessionStart: () -> Unit = {},
    /** 在线文本校正器工厂（#919）：仅混合模式且非无痕、非离线构建时返回实例，测试可注入假实现。 */
    private val correctorFactory: () -> VoiceTextCorrector? = {
        VoiceTextCorrectionApi.createCorrector(context)
    },
    /** 在线校正等待上限（毫秒），不得超过本次收尾总超时余量。 */
    private val correctionTimeoutMs: () -> Long = {
        SettingsPreferences.getSttOnlineCorrectionTimeoutMs(context).toLong()
    },
    /** 是否为离线构建（`offline` 构建硬性禁止任何在线校正请求）。 */
    private val isOfflineBuild: () -> Boolean = {
        BuildConfig.BUILD_TYPE == "offline"
    },
    /** 单调时钟（毫秒），供收尾预算扣减与测试推进。 */
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    /**
     * 语音文本即将首次写入宿主输入框前调用：若存在待回退的智能半角标点且新语音以汉字开头，
     * 宿主原地将半角标点回改为全角并返回 `(half, full)`，以便同步修正撤销基准文本。
     */
    private val onBeforeHostVoiceWrite: (InputConnection, String) -> Pair<String, String>? = { _, _ -> null },
    /** 最终识别结果被宿主拒写或因不可读跳过时回调，供宿主展示可重试兜底条而不静默丢稿。 */
    private val onUncommittedFinalText: (String) -> Unit = {},
) {
    companion object {
        private const val TAG = "VoiceRecognition"

        /**
         * 松手后等待 ASR 引擎最终结果的超时。在线插件 stop() 只发送结束信号
         * （finish-task/最后一包标记），服务端处理完尾点才经 WebSocket 异步回调
         * 最终结果。正常 1~2 秒；弱网，或插件开启二遍/三遍精修时，服务端异步回调
         * 可能需要 2~5 秒，这里放宽到 6 秒，避免把精修定稿截断。
         * 超时仍未收到则按原逻辑回退提交已收到的部分结果。
         */
        private const val FINISH_TIMEOUT_MS = 6000L
    }

    private lateinit var speechRecognitionManager: SpeechRecognitionManager

    var textBeforeVoiceInput = ""
    var textLengthBeforeVoiceInput = 0

    fun initialize() {
        FileLogger.i(TAG, "Initializing speech recognition system")
        // 词表里有纯汉字专属词时先把读音表读进来，第一次识别结果就能做同音强纠。
        if (SettingsPreferences.isSttCorrections(context) &&
            VoiceCorrections.of(SettingsPreferences.getSttCorrectionsText(context)).hasPhoneticTerms) {
            HanziPinyin.load(context)
        }

        speechRecognitionManager = managerFactory(context)
        speechRecognitionManager.segmentedTextCallback = { parts, partial ->
            val raw = parts.joinToString(" ") { it.text }
            if (partial) handlePartialResult(raw, parts) else receiveFinal(raw, parts)
        }
        speechRecognitionManager.noticeCallback = { showVoiceNotice(it) }

        speechRecognitionManager.setCallbacks(
            onResult = { text ->
                receiveFinal(text, null)
            },
            onPartialResult = { text ->
                handlePartialResult(text)
            },
            onStateChange = { state ->
                handleSpeechStateChange(state)
            },
            onError = { error, userVisible ->
                handleSpeechError(error, userVisible)
            },
            onAmplitude = { amplitude ->
                handleAmplitudeUpdate(amplitude)
            },
            onSpectrum = { spectrum ->
                handleSpectrumUpdate(spectrum)
            }
        )

        val providerName = resolveProviderName()

        onStateChanged(getState().copy(voicePluginName = providerName))
        FileLogger.i(TAG, "STT provider: $providerName")
        // 本地模型不随键盘预热：首次点麦克风时才按需加载（数百 MB），“保持引擎常驻”只保留用过的模型。
    }

    private val delayedPreStartRunnable = Runnable {
        val language = getState().voiceKeyboardLanguages.recognitionLanguage
        if (::speechRecognitionManager.isInitialized && language != InputLanguage.UNSPECIFIED &&
            (language == InputLanguage.CHINESE || SettingsPreferences.isSttUseLocal(context) ||
                com.kingzcheung.xime.speech.OnlineSpeechPlugin.supports(context, language))) {
            speechRecognitionManager.startPreStart()
        }
    }

    fun startDelayedPreStart(delayMs: Long = 150) {
        mainHandler.removeCallbacks(delayedPreStartRunnable)
        mainHandler.postDelayed(delayedPreStartRunnable, delayMs)
    }

    fun cancelPreStart() {
        mainHandler.removeCallbacks(delayedPreStartRunnable)
        if (::speechRecognitionManager.isInitialized) {
            speechRecognitionManager.cancelPreStart()
        }
    }

    fun startRecognition() {
        if (!::speechRecognitionManager.isInitialized) {
            Log.e(TAG, "speechRecognitionManager not initialized")
            onStateChanged(getState().copy(
                isVoiceMode = false,
                voiceSticky = false,
                voiceRecognitionState = RecognitionState.ERROR
            ))
            return
        }

        val languages = getState().voiceKeyboardLanguages
        val language = languages.recognitionLanguage
        // 语音参考的用户词：过时了就在后台重写，下一次加载识别模型时用上（VoiceUserWords）。
        VoiceUserWords.refreshIfStale(context)
        if (inputLanguage != null && inputLanguage != language) endInputSession()
        // 上一次会话若还在收尾等待中（快速再次开始），直接废弃收尾状态。那份最终结果会随新会话作废，先把已显示的字上屏，
        // 免得它留在组字区里被这一次的临时结果盖掉（2026-11-16 用户：重按会盖掉前一次）。
        if (finishing && !sessionAbandoned) commitPendingOnRelease()
        clearCorrection()
        finishing = false
        finishDeadlineMs = 0L
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        suppressDuplicateFinal = false
        sessionAbandoned = false
        // 先定下这次写进哪个框，下面的隔空输入、光标前文字都按它取。
        onSessionStart()
        inputSession = getState().inputSessionId
        inputLanguages = languages
        wholeSentenceOfSession = null
        requestedRecordingLanguage = language
        toolbarSession = getState().voiceSticky
        remoteSink = remoteTyping()
        remoteSent = ""
        toolbarText.reset()
        toolbarSentencePrefix = null
        lastToolbarFinal = ""
        lastPartialText = ""
        confirmedComposingText = ""
        composingCaretEnd = null
        composingDetachedByCaret = false
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        reportedVoiceMs = 0
        recentDictation = ""
        dictationCaret = null
        committedTextInCurrentSession = false
        localReceipt = null
        lastWriteOutcome = VoiceWriteOutcome.NONE
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        lastUncommittedFinalText = null

        val privateSession = com.kingzcheung.xime.settings.IncognitoState.active ||
            com.kingzcheung.xime.settings.IncognitoState.passwordField
        // 私密或无痕输入框在读取之前就拦掉，绝不把光标前的正文拉进本地缓存或在线上下文。
        val rawBefore = if (privateSession) null else getInputConnection()?.getTextBeforeCursor(1000, 0)?.toString()
        baselineCaptured = rawBefore != null
        textBeforeVoiceInput = rawBefore.orEmpty()
        textLengthBeforeVoiceInput = textBeforeVoiceInput.length
        voiceStartCursor = cursorOf(getInputConnection())
        ownedDictationStartCursor = voiceStartCursor
        lastKnownHostCaret = voiceStartCursor
        sessionCorrector = if (
            !isOfflineBuild() &&
            !IncognitoState.active &&
            !toolbarSession &&
            remoteSink == null &&
            !TerminalEditor.active
        ) {
            correctorFactory()
        } else {
            null
        }

        val providerName = resolveProviderName()
        onStateChanged(getState().copy(voicePluginName = providerName))

        // 转换表第一次用要从文件加载：开始说话时在后台先载好，第一个临时结果不在主线程等。
        if (!traditionalWarmed && language == InputLanguage.CHINESE) traditionalConverter()?.let { convert ->
            traditionalWarmed = true
            Thread({ convert("语音") }, "voice-traditional-warm").start()
        }

        speechRecognitionManager.onlineSpeechInputContext = com.kingzcheung.xime.speech.OnlineSpeechApi.SpeechInputContext(
            textBeforeCursor = if (privateSession) "" else textBeforeVoiceInput,
            privateSession = privateSession,
        )
        speechRecognitionManager.startRecognition(language)
    }

    private var traditionalWarmed = false
    /** 繁体输出时把语音纠错词表也转成正体：表里原来用简体写的条目照样配得上转换后的文字。 */
    private var traditionalRules: Pair<String, String> = "" to ""

    fun stopRecognition() {
        if (::speechRecognitionManager.isInitialized) {
            // 会话已丢弃（换了输入框等）：结果不会再上屏，模型加载中存着的录音也不必再认
            if (sessionAbandoned) speechRecognitionManager.cancelRecognition()
            else speechRecognitionManager.stopRecognition()
        }
        // handleFinalResult is now called from within handleSpeechResult
        // when the final stopRecognition result arrives
    }

    /** Independent of UI flags: pre-start/model loading can own resources before voice UI appears. */
    fun endInputSession() {
        abandonSession()
        cancelPreStart()
        if (::speechRecognitionManager.isInitialized) speechRecognitionManager.cancelRecognition()
    }

    fun release() {
        abandonSession()
        cancelPreStart()
        if (::speechRecognitionManager.isInitialized) {
            speechRecognitionManager.release()
        }
    }

    fun isInitialized(): Boolean = ::speechRecognitionManager.isInitialized

    private fun resolveProviderName(): String {
        // 用户开启"本地识别"且当前构建支持离线语音时，优先显示本地引擎名
        if (SettingsPreferences.isSttUseLocal(context)) {
            val localName = AsrBackendFactory.getLocalName()
            if (localName != null) return localName
        }
        if (com.kingzcheung.xime.speech.OnlineSpeechApi.isSelected(context) &&
            com.kingzcheung.xime.speech.OnlineSpeechApi.isConfigured(context)) return "在线语音"
        val enabledPlugins = ExtensionManager.getEnabledAsrPlugins(context)
        if (enabledPlugins.isNotEmpty()) {
            val selectedId = SettingsPreferences.getSttOnlinePluginId(context)
            val selected = enabledPlugins.firstOrNull { it.first == selectedId }
                ?: enabledPlugins.firstOrNull()
            if (selected != null) {
                return ExtensionManager.getAllInstalledPlugins()
                    .firstOrNull { it.id == selected.first }?.name ?: selected.first
            }
        }
        return "未配置"
    }

    private var inputSession: Long? = null
    private var inputLanguages: VoiceKeyboardLanguages? = null
    private var requestedRecordingLanguage: InputLanguage? = null
    private val inputLanguage: InputLanguage? get() = inputLanguages?.recognitionLanguage
    // Keep Chinese dictated-punctuation editing across its English keyboard side.
    // This text convention must never select or constrain the acoustic recognizer.
    private val normalizationLanguage: InputLanguage? get() = inputLanguages?.let {
        if (it.nativeLanguage == InputLanguage.CHINESE) InputLanguage.CHINESE else it.recognitionLanguage
    }

    /** English/native keyboard switches are editing actions within the same voice session. */
    fun onInputLanguageChanged() {
        if (inputLanguages == null || sessionAbandoned) cancelPreStart()
        else if (acceptsInputSession() && !finishing) {
            val next = getState().voiceKeyboardLanguages
            if (requestedRecordingLanguage != next.language && ::speechRecognitionManager.isInitialized) {
                speechRecognitionManager.switchRecognitionLanguage(next.recognitionLanguage)
                requestedRecordingLanguage = next.recognitionLanguage
            }
        }
    }

    private fun acceptsInputSession(): Boolean {
        val state = getState()
        if ((inputSession == null || inputSession == state.inputSessionId) &&
            (inputLanguages?.accepts(state.voiceKeyboardLanguages) != false)) return true
        // restartInput 也可能不经 onFinishInput；不允许旧录音继续作用于新会话。
        if (!sessionAbandoned) {
            abandonSession()
            cancelPreStart()
            if (::speechRecognitionManager.isInitialized) speechRecognitionManager.cancelRecognition()
            onVoiceComplete()
        }
        return false
    }

    private var toolbarSession = false
    /** 本次会话发到电脑（隔空输入）；null 时照常写本机输入框。 */
    private var remoteSink: ((String) -> Unit)? = null
    /** 本次会话已发到电脑的上一句，用来在两句英文之间补一个空格。 */
    private var remoteSent = ""
    /** 手机输入框里正显示着隔空输入的预览。 */
    private var remotePreview = false
    private val toolbarText = StreamingVoiceText()
    private var lastToolbarFinal = ""
    private var toolbarSentencePrefix: String? = null
    private var lastPartialText = ""
    private var lastAmplitudeUpdate = 0L
    private var smoothedAmplitude = 0f
    private var smoothedSpectrum = FloatArray(16)
    // 抬起时已提交当前识别文本后，置真以忽略随后可能迟到的重复最终结果
    private var suppressDuplicateFinal = false
    // 松手收尾中：已停止送音，等待引擎吐出最终结果（超时由 finishTimeoutRunnable 兜底）
    @Volatile
    private var finishing = false
    // 收尾里已经给降级后的本地识别续过一次期：本地真出不来结果时不能再反复续，否则键盘一直停在收尾。
    private var fallbackExtensionUsed = false
    // 这次收尾排超时的起点，只用于日志里算等了多久。
    private var finishStartedAtMs = 0L
    // 输入法窗口隐藏等场景：丢弃本会话，迟到结果不得写入任何输入框
    private var sessionAbandoned = false
    /**
     * 这次会话走不走整句定稿：每个会话只问一次。说话中每出一次预览都要规整一次文字，整句定稿关着时要查调度表、
     * 逐个看模型文件在不在（[SettingsPreferences.isSttWholeSentence]），不能每次预览都查。下次开始说话时重新问。
     */
    private var wholeSentenceOfSession: Boolean? = null
    private var errorToast: Toast? = null

    /** 本次语音会话已经报过的说话时长（毫秒），按句取增量。 */
    private var reportedVoiceMs = 0L

    private fun voiceStatsRoute(): VoiceStatsRoute? =
        if (::speechRecognitionManager.isInitialized) speechRecognitionManager.lastStatsRoute else null

    private fun takeVoiceMs(): Long {
        if (!::speechRecognitionManager.isInitialized) return 0
        val total = speechRecognitionManager.lastSpeechActiveMs
        val delta = (total - reportedVoiceMs).coerceAtLeast(0)
        reportedVoiceMs = total
        return delta
    }

    /** 记一笔语音上屏：只记字数、来源和这段时间的说话时长，不记文字内容。 */
    private fun recordVoice(text: String) {
        if (text.isBlank()) return
        com.kingzcheung.xime.stats.TypingStats.onCommit(
            text, isPaste = false,
            source = com.kingzcheung.xime.stats.TypingStatsData.Source.VOICE,
            softKeyboard = false,
            voiceRoute = voiceStatsRoute(),
            voiceMs = takeVoiceMs())
    }

    private val finishTimeoutRunnable = Runnable { onFinishTimeout() }

    private class PendingCorrection(
        val parts: List<SpeechSegment>,
        val original: String,
    ) {
        var cancel: (() -> Unit)? = null
        var timeout: Runnable? = null
    }

    private var pendingCorrection: PendingCorrection? = null
    private var sessionCorrector: VoiceTextCorrector? = null
    private var finishDeadlineMs: Long = 0L
    private var lastKnownHostCaret: Int? = null

    /** 宿主实际接受的组合区临时文本，仅以它作为后缀差分或撤销依据。 */
    private var confirmedComposingText = ""
    /** 本次连续语音听写中已确认定稿、且未被手动编辑打断的连续文本前缀（供安全撤销核对）。 */
    private var ownedCommittedPrefix = ""
    private var ownedDictationStartCursor: Int? = null
    /** 普通 composing 模式下最近一次确认写入后的光标位置与脱离标记（用户移走光标后不再往新位置塞本句残尾）。 */
    private var composingCaretEnd: Int? = null
    private var composingDetachedByCaret: Boolean = false
    /** 是否真实采集了说话前的正文快照；无痕会话或宿主拒读时为 false，绝不按空前缀匹配回删宿主正文。 */
    private var baselineCaptured: Boolean = false
    /** 本次语音首写触发的智能标点回改 `(half, full)`；取消、撤销或本地空定稿时用于还原原半角标点。 */
    private var revertedSmartPunctuation: Pair<String, String>? = null
    private var revertedSmartPunctuationCursor: Int? = null
    /** 智能标点回改后光标前最多 16 字的上下文快照；在宿主不支持 getExtractedText 时作为 fail-closed 位置校验依据。 */
    private var revertedSmartPunctuationContext: String? = null
    /** 本次语音会话是否已向本地输入框实际写入有效文本（隔空/拒写/选区跳过均不置真）。 */
    @Volatile
    var committedTextInCurrentSession: Boolean = false
        private set
    @Volatile
    private var localReceipt: VoiceLocalReceipt? = null
    internal var lastWriteOutcome: VoiceWriteOutcome = VoiceWriteOutcome.NONE
        private set
    /** 宿主拒绝补写或部分提交失败时保留待重试的最终识别文本，不静默丢失。 */
    internal var lastUncommittedFinalText: String? = null
        private set

    /** 一次性消费本地已接受写入回执（用于自动发送门禁）。 */
    internal fun consumeLocalWriteReceipt(): VoiceLocalReceipt? = localReceipt.also { localReceipt = null }

    private fun recordLocalWrite(writtenLen: Int) {
        if (writtenLen <= 0) return
        val sid = inputSession ?: getState().inputSessionId
        committedTextInCurrentSession = true
        lastWriteOutcome = VoiceWriteOutcome.LOCAL_ACCEPTED
        localReceipt = VoiceLocalReceipt(inputSessionId = sid, textLength = writtenLen)
    }

    private fun currentOwnedDictationText(): String =
        if (toolbarSession) ownedCommittedPrefix + toolbarText.totalConfirmedText else ownedCommittedPrefix

    internal fun clearLastUncommittedFinal() {
        lastUncommittedFinalText = null
    }

    internal fun retryLastUncommittedFinal(): Boolean {
        val pending = lastUncommittedFinalText ?: return false
        if (!acceptsInputSession()) {
            lastUncommittedFinalText = null
            return false
        }
        val ic = getInputConnection() ?: return false
        val ok = runCatching {
            ic.finishComposingText()
            ic.commitText(pending, 1)
        }.getOrDefault(false)
        if (ok) lastUncommittedFinalText = null
        return ok
    }

    private fun liveConnection(ic: InputConnection): InputConnection =
        (ic as? TrackedInputConnection)?.base ?: ic

    private fun restoreRevertedSmartPunctuation(ic: InputConnection, allowRestore: Boolean = true) {
        val (half, full) = revertedSmartPunctuation ?: return
        val expectedCursor = revertedSmartPunctuationCursor
        val expectedContext = revertedSmartPunctuationContext
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        if (!allowRestore) return
        val live = liveConnection(ic)
        // 无任何可复核位置依据（既无光标坐标又无回改上下文快照）时 fail-closed 放弃还原，绝不误改别处标点。
        if (expectedCursor == null && expectedContext == null) return
        if (expectedCursor != null) {
            val nowCursor = cursorOf(live)
            if (nowCursor != expectedCursor) return
        }
        if (expectedContext != null) {
            val nowContext = runCatching { live.getTextBeforeCursor(expectedContext.length, 0)?.toString() }.getOrNull()
            if (nowContext != expectedContext) return
        }
        val before = runCatching { live.getTextBeforeCursor(full.length, 0)?.toString() }.getOrNull()
        if (before == full && ic.deleteSurroundingText(full.length, 0)) {
            ic.commitText(half, 1)
        }
    }

    private fun clearCorrection() {
        val pending = pendingCorrection ?: return
        pendingCorrection = null
        pending.timeout?.let { mainHandler.removeCallbacks(it) }
        pending.cancel?.invoke()
    }

    /** 输入法隐藏/切换输入框时调用：丢弃当前会话的未识别文本，忽略迟到的最终结果 */
    fun abandonPendingOnManualInput() { if (finishing || pendingCorrection != null) abandonSession() }

    fun abandonSession() {
        clearCorrection()
        sessionCorrector = null
        // 隔空输入的预览不能留在手机输入框里变成正文。
        clearRemotePreview()
        sessionAbandoned = true
        toolbarText.reset()
        toolbarSentencePrefix = null
        finishing = false
        finishDeadlineMs = 0L
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        lastPartialText = ""
        confirmedComposingText = ""
        composingCaretEnd = null
        composingDetachedByCaret = false
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        committedTextInCurrentSession = false
        localReceipt = null
    }

    /** 无痕状态/密码框/剪贴板搜索激活时：禁止发起新校正请求，并立即取消在途请求、回退本地定稿。 */
    fun onIncognitoChanged(active: Boolean) {
        if (!active) return
        sessionCorrector = null
        val pending = pendingCorrection ?: return
        clearCorrection()
        if (acceptsInputSession() && !sessionAbandoned) {
            handleSpeechResult(pending.original, pending.parts)
        }
    }

    /**
     * 宿主报告光标或选区变化：收尾/在线校正等待期间，若用户主动移动了光标、选中了文字或脱离了原预览组合区，
     * 立即取消在线校正并放弃写入，绝不调用 deleteSurroundingText 误删或覆盖用户文字。
     */
    fun onEditorSelectionChanged(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        if (sessionAbandoned || toolbarSession || remoteSink != null || TerminalEditor.active) return
        if (!finishing && pendingCorrection == null) {
            if (inputSession != null && newSelStart == newSelEnd && newSelStart >= 0) {
                lastKnownHostCaret = newSelStart
            }
            return
        }
        if (newSelStart < 0 || newSelEnd < 0) return
        if (newSelStart != newSelEnd) {
            cancelPendingWriteOnSelectionChange()
            return
        }
        if (lastPartialText.isNotEmpty()) {
            val validComposingEcho = candidatesStart >= 0 &&
                candidatesEnd >= candidatesStart &&
                newSelStart == candidatesEnd &&
                (candidatesEnd - candidatesStart) == lastPartialText.length &&
                (voiceStartCursor == null || candidatesStart == voiceStartCursor)
            if (!validComposingEcho) {
                cancelPendingWriteOnSelectionChange()
            }
            return
        }
        val expectedCaret = lastKnownHostCaret ?: voiceStartCursor
        if ((expectedCaret != null && newSelStart != expectedCaret) ||
            (oldSelStart >= 0 && oldSelStart == oldSelEnd && newSelStart != oldSelStart)
        ) {
            cancelPendingWriteOnSelectionChange()
        }
    }

    private fun cancelPendingWriteOnSelectionChange() {
        val wasWaiting = finishing || pendingCorrection != null
        clearCorrection()
        abandonSession()
        if (wasWaiting) onVoiceComplete()
    }

    private fun canSafelyCommitPreview(ic: InputConnection): Boolean {
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val start = voiceStartCursor
        val now = cursorOf(ic)
        if (start != null && now != null && now != start + lastPartialText.length) return false
        if (lastPartialText.isNotEmpty() && !TerminalEditor.active) {
            val before = ic.getTextBeforeCursor(lastPartialText.length, 0)?.toString()
            if (before != null && before != lastPartialText) return false
        }
        return true
    }

    /** 说话开始时的光标位置（读不到为 null），上滑取消时用来算这次写进了多少字。 */
    private var voiceStartCursor: Int? = null

    private fun cursorOf(ic: InputConnection?): Int? = ic?.let(::liveConnection)?.getExtractedText(ExtractedTextRequest(), 0)
        ?.takeIf { it.startOffset >= 0 && it.selectionEnd >= 0 }?.let { it.startOffset + it.selectionEnd }

    /**
     * 按住空格说话上滑取消：工具栏语音是边说边上屏的，把这次写进输入框的字删掉；组合区里的临时结果清掉；
     * 之后迟到的结果一律丢弃。手指一直按在空格上，这期间用户改不了输入框，新写的字都紧挨在光标前。
     */
    fun discardSession() {
        val ic = getInputConnection()
        // 隔空输入的预览由 abandonSession 清；终端里字已经发出去，不能再发退格去删。
        if (ic != null && remoteSink == null && !TerminalEditor.active) {
            val hadCommitted = committedTextInCurrentSession && currentOwnedDictationText().isNotEmpty()
            ic.beginBatchEdit()
            try {
                var deletedOk = false
                if (toolbarSession) {
                    val toDelete = spokenLength(ic)
                    if (toDelete > 0) deletedOk = ic.deleteSurroundingText(toDelete, 0)
                } else {
                    if (confirmedComposingText.isNotEmpty()) {
                        ic.setComposingText("", 1)
                        ic.finishComposingText()
                    }
                    val toDelete = spokenLength(ic)
                    if (toDelete > 0) deletedOk = ic.deleteSurroundingText(toDelete, 0)
                }
                restoreRevertedSmartPunctuation(ic, allowRestore = !hadCommitted || deletedOk)
            } finally { ic.endBatchEdit() }
        }
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        abandonSession()
    }

    /**
     * 撤销本次语音听写写入的内容（左滑撤销按钮触发）：
     * 严格绑定本次听写的目标输入框与会话编号，仅删除可逐字核对且未被手动编辑打断的连续语音段；
     * 目标变化、会话失效或核对不上时立即放弃删除，绝不误删手动内容或说话前的正文。
     */
    fun undoLastDictation() {
        val ic = if (acceptsInputSession()) getInputConnection() else null
        if (ic != null && remoteSink == null && !TerminalEditor.active) {
            val hadCommitted = committedTextInCurrentSession && currentOwnedDictationText().isNotEmpty()
            ic.beginBatchEdit()
            try {
                if (!toolbarSession && confirmedComposingText.isNotEmpty()) {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                }
                val toDelete = spokenLength(ic)
                val deletedOk = if (toDelete > 0) ic.deleteSurroundingText(toDelete, 0) else false
                restoreRevertedSmartPunctuation(ic, allowRestore = !hadCommitted || deletedOk)
            } finally {
                ic.endBatchEdit()
            }
        }
        if (toolbarSession) {
            toolbarText.reset()
            toolbarSentencePrefix = null
            lastToolbarFinal = ""
            recentDictation = ""
            dictationCaret = null
        }
        lastPartialText = ""
        confirmedComposingText = ""
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        textBeforeVoiceInput = ""
        textLengthBeforeVoiceInput = 0
        baselineCaptured = false
        voiceStartCursor = null
        committedTextInCurrentSession = false
        localReceipt = null
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
    }

    /** 本次可安全撤销的连续语音字数：直读真实宿主连接逐字核对光标前尾文与已确认所有权段，绝不依赖本地缓存或误删手打正文。 */
    private fun spokenLength(ic: InputConnection): Int {
        if (!committedTextInCurrentSession) return 0
        val owned = currentOwnedDictationText()
        if (owned.isEmpty()) return 0
        val live = liveConnection(ic)
        val start = ownedDictationStartCursor
        val now = cursorOf(live)
        if (start != null && now != null && now - start != owned.length) return 0
        val seen = live.getTextBeforeCursor(owned.length, 0)?.toString() ?: return 0
        if (seen != owned) return 0
        // 具备起始尾文快照且未经过手打截断时，追加核对撤销点紧接原说话前尾文。
        if (baselineCaptured && textBeforeVoiceInput.isNotEmpty()) {
            val tail = textBeforeVoiceInput.takeLast(32)
            val fullSeen = live.getTextBeforeCursor(owned.length + tail.length, 0)?.toString() ?: return 0
            if (fullSeen.length < owned.length) return 0
            val beforeOwned = fullSeen.dropLast(owned.length)
            if (beforeOwned.isEmpty() || !tail.endsWith(beforeOwned)) return 0
        }
        return owned.length
    }

    // 语音按钮长按抬起时调用：立即提交当前已识别的文本（不依赖可能被断连竞态吞掉的异步最终结果）
    fun commitPendingOnRelease() {
        if (!acceptsInputSession()) return
        if (sessionAbandoned || suppressDuplicateFinal) return
        pendingCorrection?.let { pending ->
            clearCorrection()
            val ic = getInputConnection()
            if (ic != null && canSafelyCommitPreview(ic)) {
                val cleanText = normalizeResult(pending.original, pending.parts, isFinal = true)
                if (cleanText.isEmpty() && SettingsPreferences.isSttUseLocal(context)) {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                } else if (
                    cleanText.isNotEmpty() &&
                    !pending.original.trimStart().startsWith("错误:") &&
                    !pending.original.trimStart().startsWith("错误：")
                ) {
                    commitFinal(ic, cleanText, if (TerminalEditor.active) "" else confirmedComposingText)
                }
            }
            suppressDuplicateFinal = true
            lastPartialText = ""
            return
        }
        remoteSink?.let { sink ->
            // 隔空输入：松手时把预览中的这一句发出去，手机输入框清掉预览。
            val partial = lastPartialText
            if (!toolbarSession && partial.isEmpty()) return
            if (partial.isNotBlank()) sendRemote(sink, partial)
            if (toolbarSession) { toolbarText.reset(); toolbarSentencePrefix = null }
            lastPartialText = ""
            suppressDuplicateFinal = true
            return
        }
        if (toolbarSession) {
            if (lastPartialText.isNotBlank()) {
                getInputConnection()?.let { ic ->
                    updateToolbarText(ic, lastPartialText)
                    recordVoice(lastPartialText)
                }
            }
            if (toolbarText.totalConfirmedText.isNotEmpty()) ownedCommittedPrefix += toolbarText.totalConfirmedText
            toolbarText.reset()
            toolbarSentencePrefix = null
            lastPartialText = ""
            suppressDuplicateFinal = true
            return
        }
        val ic = getInputConnection()
        val partial = lastPartialText
        Log.d(TAG, "commitPendingOnRelease: ic=${ic != null}, partialLen=${partial.length}, suppress=$suppressDuplicateFinal")
        if (ic == null) return
        if (partial.isEmpty()) return
        val finalText = partial
        commitFinal(ic, finalText, confirmedComposingText)
        suppressDuplicateFinal = true
        lastPartialText = ""
    }

    /**
     * 松手/点按结束语音的收尾入口：停止送音后等待引擎最终结果，而不是立即提交
     * 部分结果——在线 ASR 需 1~2s 处理尾点，立即提交会把未处理完的语音截断。
     * 收到最终结果正常提交；超时（见 [finishWindowMs]）才回退提交部分结果。
     * 完成路径（最终结果/超时/错误）统一经 onVoiceComplete 通知宿主恢复键盘。
     */
    fun finishRecognition() {
        if (!::speechRecognitionManager.isInitialized) return
        if (finishing) return
        if (sessionAbandoned) {
            speechRecognitionManager.stopRecognition()
            return
        }
        // 无已上屏文字、这次也确实没听到语音（没说话/极短语音），且没有在线校正等待：无内容可等，直接结束；
        // 听到过语音却没有文字时要正常收尾：在线插件可能已经降级到本地，那段结果还在路上，
        // 这里提前结束会话，本地识别出来的文字就会无处可上。
        // 迟到的最终结果仍走正常提交路径（说了话就该上屏）。
        if (!toolbarSession && lastPartialText.isEmpty() && speechRecognitionManager.lastSpeechActiveMs <= 0 &&
            sessionCorrector == null) {
            speechRecognitionManager.stopRecognition()
            onVoiceComplete()
            return
        }
        // 收尾等待已经开始：这次的续期名额重新算。
        fallbackExtensionUsed = false
        finishStartedAtMs = System.currentTimeMillis()
        finishing = true
        // 收尾期间保持"正在识别..."显示：引擎 stop 过程中的 IDLE 状态由
        // handleSpeechStateChange 过滤，直到最终结果/超时才结束
        onStateChanged(getState().copy(voiceRecognitionState = RecognitionState.PROCESSING))
        val finishBudgetMs = finishWindowMs()
        finishDeadlineMs = clockMs() + finishBudgetMs
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        mainHandler.postDelayed(finishTimeoutRunnable, finishBudgetMs)
        speechRecognitionManager.stopRecognition()
        if (toolbarSession) onRecordingStopped()
    }

    /**
     * 收尾等最终结果的窗口。已降级到本地、用户选了本地、插件是整段上传的，都要等模型把整段认完，
     * 用后端声明的预算加半秒；纯在线流式插件正常一两秒就回包，按 [FINISH_TIMEOUT_MS] 再加 800 毫秒，
     * 给异步回调留一点复核时间，不与它刚好撞点。
     */
    private fun finishWindowMs(): Long {
        if (speechRecognitionManager.awaitingLocalFallback) return speechRecognitionManager.finishTimeoutMs + 500
        if (SettingsPreferences.isSttUseLocal(context) ||
            com.kingzcheung.xime.speech.OnlineSpeechPlugin.isBatch(context)) {
            return speechRecognitionManager.finishTimeoutMs + 500
        }
        return FINISH_TIMEOUT_MS + 800L
    }

    private fun onFinishTimeout() {
        if (!acceptsInputSession()) return
        if (!finishing) return
        pendingCorrection?.let { pending ->
            clearCorrection()
            handleSpeechResult(pending.original, pending.parts)
            return
        }
        val degraded = speechRecognitionManager.awaitingLocalFallback
        // 已经转成本地兜底：结果还在本地模型那边，现在提交部分结果等于把这一段截断。
        // 按后端声明的预算再等一轮，只延一次：本地也出不来结果时仍要把键盘收回去。
        if (degraded && !fallbackExtensionUsed) {
            fallbackExtensionUsed = true
            val extensionMs = speechRecognitionManager.finishTimeoutMs + 500
            mainHandler.removeCallbacks(finishTimeoutRunnable)
            mainHandler.postDelayed(finishTimeoutRunnable, extensionMs)
            FileLogger.w(TAG, "finish timeout: local fallback still running after " +
                "${System.currentTimeMillis() - finishStartedAtMs}ms, extending ${extensionMs}ms once")
            return
        }
        finishing = false
        finishDeadlineMs = 0L
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        FileLogger.w(TAG, "finish timeout after ${System.currentTimeMillis() - finishStartedAtMs}ms, " +
            "localFallback=$degraded: committing partial result")
        Log.d(TAG, "finish timeout: committing partial result as fallback")
        // 超时未收到最终结果：提交已收到的部分结果兜底（会话已丢弃时内部直接跳过）
        // A transport timeout is not an empty recognition result. Preserve the visible
        // partial; the recognizer language was already validated at session start.
        // commitPendingOnRelease also rejects late finals after this fallback.
        commitPendingOnRelease()
        onVoiceComplete()
    }

    private fun receiveFinal(text: String, parts: List<SpeechSegment>?) {
        if (!acceptsInputSession() || sessionAbandoned) return
        if (pendingCorrection != null) return

        val corrector = sessionCorrector
        val part = parts?.singleOrNull()
        if (
            corrector == null ||
            isOfflineBuild() ||
            !finishing ||
            part?.localStopFinal != true ||
            text.isBlank() ||
            text.length > VoiceTextCorrectionApi.MAX_TRANSCRIPT_CHARS ||
            IncognitoState.active ||
            toolbarSession ||
            remoteSink != null ||
            TerminalEditor.active
        ) {
            handleSpeechResult(text, parts)
            return
        }

        val budgetMs = correctionTimeoutMs().coerceIn(200L, 1500L)
        val remainingMs = if (finishDeadlineMs > 0L) (finishDeadlineMs - clockMs()).coerceAtLeast(0L) else budgetMs
        val waitMs = minOf(budgetMs, remainingMs)
        if (waitMs <= 0L) {
            handleSpeechResult(text, parts)
            return
        }

        val pending = PendingCorrection(parts, text)
        pendingCorrection = pending

        fun complete(candidate: String?) {
            // 对象身份同时承担本次请求的 generation token，迟到回调与跨会话回调在此被严格丢弃。
            if (pendingCorrection !== pending) return
            if (!acceptsInputSession() || sessionAbandoned) {
                clearCorrection()
                return
            }
            val ic = getInputConnection()
            if (ic != null && !canSafelyCommitPreview(ic)) {
                cancelPendingWriteOnSelectionChange()
                return
            }
            val corrected = candidate
                ?.trim()
                ?.takeUnless { IncognitoState.active || isOfflineBuild() }
                ?.takeIf { CorrectionGuard.accept(text, it) }
                ?: text
            clearCorrection()
            handleSpeechResult(corrected, listOf(part.copy(text = corrected)))
        }

        val timeout = Runnable { complete(null) }
        pending.timeout = timeout
        mainHandler.postDelayed(timeout, waitMs)
        try {
            pending.cancel = corrector.request(text, part.language) { result ->
                mainHandler.post { complete(result) }
            }
        } catch (_: Exception) {
            complete(null)
        }
    }

    private fun handleSpeechResult(text: String, parts: List<SpeechSegment>? = null) {
        if (!acceptsInputSession()) return

        if (toolbarSession && (sessionAbandoned || suppressDuplicateFinal)) return
        val wasFinishing = finishing
        if (finishing) {
            // 收尾中收到最终结果：取消超时兜底，正常提交完整结果
            finishing = false
            mainHandler.removeCallbacks(finishTimeoutRunnable)
        }

        if (sessionAbandoned) {
            sessionAbandoned = false
            lastPartialText = ""
            onVoiceComplete()
            return
        }

        if (suppressDuplicateFinal) {
            // 抬起时已提交，忽略迟到的重复最终结果
            suppressDuplicateFinal = false
            lastPartialText = ""
            onVoiceComplete()
            return
        }

        val cleanText = normalizeResult(text, parts, isFinal = true)
        remoteSink?.let { sink ->
            // 隔空输入：整句发到电脑；规则同本机上屏（错误文字不发，工具栏模式 stop 时重发的上一句只发一次）。
            val error = text.trimStart().startsWith("错误:") || text.trimStart().startsWith("错误：")
            val repeated = toolbarSession && wasFinishing && lastPartialText.isEmpty() && cleanText == lastToolbarFinal
            val piece = when {
                error || repeated -> ""
                cleanText.isNotEmpty() -> cleanText
                // 在线引擎最后给空结果：发已显示的临时结果（本机上屏同样留下它）。
                !SettingsPreferences.isSttUseLocal(context) -> lastPartialText
                else -> ""
            }
            if (piece.isNotBlank()) { sendRemote(sink, piece); lastToolbarFinal = piece }
            else clearRemotePreview()
            if (toolbarSession) { toolbarText.reset(); toolbarSentencePrefix = null }
            lastPartialText = ""
            if (wasFinishing) {
                if (toolbarSession) suppressDuplicateFinal = true
                onVoiceComplete()
            }
            return
        }
        if (toolbarSession) {
            // 部分引擎 stop 时重发上一句 final；没有新 partial 时只保留一次。
            if (cleanText.isNotEmpty() && !text.trimStart().startsWith("错误:") && !text.trimStart().startsWith("错误：") &&
                !(wasFinishing && lastPartialText.isEmpty() && cleanText == lastToolbarFinal)) {
                getInputConnection()?.let { ic ->
                    updateToolbarText(ic, cleanText, isFinal = true)
                    recordVoice(cleanText)
                }
                lastToolbarFinal = cleanText
            } else if (cleanText.isEmpty() && lastPartialText.isNotEmpty() && !SettingsPreferences.isSttUseLocal(context)) {
                getInputConnection()?.let { ic ->
                    updateToolbarText(ic, lastPartialText, isFinal = true)
                    recordVoice(lastPartialText)
                }
            }
            if (cleanText.isEmpty() && SettingsPreferences.isSttUseLocal(context)) {
                getInputConnection()?.let { ic ->
                    toolbarText.update(ic, "")
                    if (lastToolbarFinal.isEmpty()) restoreRevertedSmartPunctuation(ic)
                }
                if (lastToolbarFinal.isEmpty()) {
                    committedTextInCurrentSession = false
                    localReceipt = null
                }
            }
            if (toolbarText.totalConfirmedText.isNotEmpty()) ownedCommittedPrefix += toolbarText.totalConfirmedText
            toolbarText.reset()
            toolbarSentencePrefix = null
            lastPartialText = ""
            if (wasFinishing) {
                suppressDuplicateFinal = true
                onVoiceComplete()
            }
            return
        }
        val ic = getInputConnection()
        if (ic != null && cleanText.isEmpty() && SettingsPreferences.isSttUseLocal(context)) {
            if (confirmedComposingText.isNotEmpty()) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            confirmedComposingText = ""
            restoreRevertedSmartPunctuation(ic)
            if (ownedCommittedPrefix.isEmpty()) {
                committedTextInCurrentSession = false
                localReceipt = null
            }
        }
        if (ic != null && cleanText.isNotEmpty() && !text.trimStart().startsWith("错误:") && !text.trimStart().startsWith("错误：")) {
            // 终端里临时结果没写进去，或宿主拒绝了 partial composing：按已确认组合区文本决定增量还是整句提交。
            commitFinal(ic, cleanText, if (TerminalEditor.active) "" else confirmedComposingText)
        }
        composingCaretEnd = null
        composingDetachedByCaret = false
        lastPartialText = ""

        if (!wasFinishing) {
            // 用户尚未松手就收到 final：流式在线插件按句回调属正常行为，该句已上屏，
            // 会话继续，等松手才结束。绝不能触发 onVoiceComplete——它会把
            // isVoiceMode/voiceRecordingStarted 清零，松手时容器的停止条件
            // （isVoiceMode || isRecording）全部失效，录音线程会一直在后台运行。
            return
        }
        onVoiceComplete()
    }
    
    private fun applyBeforeHostVoiceWrite(ic: InputConnection, text: String) {
        if (text.isEmpty() || remoteSink != null) return
        val reverted = onBeforeHostVoiceWrite(ic, text) ?: return
        val (half, full) = reverted
        if (!committedTextInCurrentSession) {
            revertedSmartPunctuation = half to full
            revertedSmartPunctuationCursor = cursorOf(ic)
            revertedSmartPunctuationContext = runCatching {
                liveConnection(ic).getTextBeforeCursor(16, 0)?.toString()
            }.getOrNull()?.takeIf { it.endsWith(full) }
        }
        // 仅在本次会话尚未写出任何语音正文且说话前基准文本确实以该半角标点结尾时，同步修正起始基准与光标。
        if (!committedTextInCurrentSession && baselineCaptured && textBeforeVoiceInput.endsWith(half)) {
            textBeforeVoiceInput = textBeforeVoiceInput.dropLast(half.length) + full
            textLengthBeforeVoiceInput = textBeforeVoiceInput.length
            voiceStartCursor = voiceStartCursor?.let { (it - half.length + full.length).coerceAtLeast(0) }
        }
    }

    // 增量语音模式：基于已确认写入的组合区文本 [confirmedPartial] 提交最终结果；
    // 校验宿主返回值，对不可读宿主改用 commitText 原子替换组合区而绝不盲目 deleteSurroundingText。
    private fun commitFinal(ic: InputConnection, finalText: String, confirmedPartial: String) {
        val liveCaret = cursorOf(ic)
        val movedAway = composingDetachedByCaret ||
            (confirmedPartial.isNotEmpty() && composingCaretEnd != null && liveCaret != null && liveCaret != composingCaretEnd)
        if (movedAway) {
            // 用户在整句未出完时移走了光标：保留已写出前缀在原地，放弃本句残尾，不再插进新光标位。
            ic.finishComposingText()
            confirmedComposingText = ""
            composingCaretEnd = null
            composingDetachedByCaret = true
            lastWriteOutcome = VoiceWriteOutcome.SKIPPED
            localReceipt = null
            return
        }
        if (confirmedPartial.isEmpty() && finalText.isNotEmpty()) {
            applyBeforeHostVoiceWrite(ic, finalText)
        }
        var accepted = false
        ic.beginBatchEdit()
        try {
            if (confirmedPartial.isEmpty()) {
                ic.finishComposingText()
                accepted = ic.commitText(finalText, 1)
            } else if (finalText == confirmedPartial) {
                accepted = ic.finishComposingText()
            } else if (finalText.startsWith(confirmedPartial)) {
                val remainder = finalText.substring(confirmedPartial.length)
                val finOk = ic.finishComposingText()
                accepted = if (remainder.isNotEmpty()) {
                    ic.commitText(remainder, 1)
                } else {
                    Log.d(TAG, "commitFinal: remainder empty, only finished composing")
                    finOk
                }
            } else {
                val before = ic.getTextBeforeCursor(confirmedPartial.length, 0)?.toString()
                when {
                    before == confirmedPartial -> {
                        ic.finishComposingText()
                        val common = commonPrefixLength(confirmedPartial, finalText)
                        val deleteCount = confirmedPartial.length - common
                        val insertText = finalText.substring(common)
                        val delOk = if (deleteCount > 0) ic.deleteSurroundingText(deleteCount, 0) else true
                        accepted = delOk && (insertText.isEmpty() || ic.commitText(insertText, 1))
                    }
                    before == null -> {
                        // 不可读宿主：不先 finishComposingText 也不盲删，直接 commitText 原子替换当前组合区。
                        accepted = ic.commitText(finalText, 1)
                    }
                    else -> {
                        // 宿主改动或截断了组合区内容：绝不按短后缀猜删宿主正文，直接结束组合区并提交最终文本。
                        ic.finishComposingText()
                        accepted = ic.commitText(finalText, 1)
                    }
                }
            }
        } finally {
            ic.endBatchEdit()
        }
        confirmedComposingText = ""
        if (accepted) {
            lastUncommittedFinalText = null
            if (finalText.isNotBlank()) {
                ownedCommittedPrefix += finalText
                recordLocalWrite(finalText.length)
                recordVoice(finalText)
            }
        } else {
            lastWriteOutcome = VoiceWriteOutcome.REJECTED
            localReceipt = null
            if (finalText.isNotBlank()) {
                lastUncommittedFinalText = finalText
                onUncommittedFinalText(finalText)
            }
        }
        Log.d(TAG, "commitFinal: finalLen=${finalText.length}, confirmedPartialLen=${confirmedPartial.length}, accepted=$accepted")
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val limit = minOf(a.length, b.length)
        var i = 0
        while (i < limit && a[i] == b[i]) i++
        return i
    }
    
    /** 隔空输入：清掉手机输入框里的预览，把这一句发到电脑（不产生本地自动发送回执）。 */
    private fun sendRemote(sink: (String) -> Unit, text: String) {
        clearRemotePreview()
        // 两句英文之间补一个空格（电脑上的光标前文读不到，按本次会话上一句判断）；中文不加。
        val gap = if (remoteSent.lastOrNull()?.let { it.isLetterOrDigit() && it.code < 128 || it in ".,!?;:" } == true &&
            text.first().let { it.isLetterOrDigit() && it.code < 128 }) " " else ""
        sink(gap + text)
        recordVoice(text)
        remoteSent = text
        lastWriteOutcome = VoiceWriteOutcome.REMOTE_DISPATCHED
    }

    private fun clearRemotePreview() {
        if (!remotePreview) return
        remotePreview = false
        val ic = getInputConnection() ?: return
        // 若宿主自行结束了 composing 后用户重新选中了正文，绝不执行 setComposingText("") 误删选区。
        if (hasActiveHostSelection(ic)) {
            ic.finishComposingText()
            return
        }
        ic.setComposingText("", 1)
        ic.finishComposingText()
    }

    // 引擎逐句返回时，只在下一句真正开始后插入一个分隔空格；句尾不留空格。
    private fun updateToolbarText(ic: InputConnection, text: String, isFinal: Boolean = false) {
        if (toolbarSentencePrefix == null) {
            val preceding = if (lastToolbarFinal.isNotEmpty())
                ic.getTextBeforeCursor(lastToolbarFinal.length, 0)?.toString() else null
            // 「停顿处加空格」关掉时，挨着中文的两句之间也不加空格（英文两句之间照加）。
            toolbarSentencePrefix = if (preceding == lastToolbarFinal && !preceding.isNullOrEmpty() &&
                (SettingsPreferences.isSttPauseSpace(context) || !isCjkText(preceding.last()) && text.firstOrNull()?.let(::isCjkText) != true)) " " else ""
        }
        val fullText = toolbarSentencePrefix.orEmpty() + text
        val incomingDelta = toolbarText.previewIncomingSegment(fullText)
        if (incomingDelta.isNotEmpty()) {
            applyBeforeHostVoiceWrite(ic, incomingDelta)
        }
        val outcome = toolbarText.update(ic, fullText)
        when (outcome) {
            VoiceWriteOutcome.LOCAL_ACCEPTED -> {
                lastUncommittedFinalText = null
                if (ownedDictationStartCursor == null && ownedCommittedPrefix.isEmpty()) {
                    ownedDictationStartCursor = toolbarText.writeEnd?.let { (it - toolbarText.totalConfirmedText.length).coerceAtLeast(0) }
                }
                recordLocalWrite(toolbarText.totalConfirmedText.length)
                recentDictation = toolbarText.confirmedTail
                dictationCaret = toolbarText.writeEnd
            }
            VoiceWriteOutcome.NONE -> {
                // 合法宿主重启续听后若定稿与已有 partial 一致（无新增量且所有权未丢失），刷新已有回执到新 inputSessionId。
                localReceipt = localReceipt?.copy(inputSessionId = getState().inputSessionId)
            }
            VoiceWriteOutcome.REJECTED, VoiceWriteOutcome.SKIPPED -> {
                // 本次写入被宿主拒绝、所有权丢失或因选区/不可读/移走光标跳过：立即撤销旧回执，绝不误发非语音正文。
                lastWriteOutcome = outcome
                localReceipt = null
                if (fullText.isNotBlank() && !toolbarText.isCaretDetached) {
                    lastUncommittedFinalText = fullText
                    if (isFinal) onUncommittedFinalText(fullText)
                }
            }
            VoiceWriteOutcome.REMOTE_DISPATCHED -> {
                lastWriteOutcome = outcome
            }
        }
    }

    /** 语音听写期间用户用键盘确认了候选词或直接输入文本：立即截断所有权并冻结当前语音段尾部，防止撤销或后续识别误删手动正文。 */
    fun onManualTextCommitted() {
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        baselineCaptured = false
        voiceStartCursor = null
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        if (toolbarSession) {
            toolbarText.freezeCurrent()
            toolbarSentencePrefix = ""
            lastToolbarFinal = ""
            recentDictation = ""
            dictationCaret = null
        } else if (lastPartialText.isNotEmpty() || confirmedComposingText.isNotEmpty()) {
            lastPartialText = ""
            confirmedComposingText = ""
            composingCaretEnd = null
            composingDetachedByCaret = false
        }
    }

    /** 工具栏听写最近写进输入框的字和写完后的光标位置：宿主重启输入框后靠它们回到原处接着写。 */
    private var recentDictation = ""
    private var dictationCaret: Int? = null

    /**
     * 宿主在听写中重启了同一个输入框（B 站评论框写满一行时重设文字，光标被放回开头；11-06 用户：说着说着
     * 自己停了、光标飘到最前面）：核对听写写过的字还在原处，就把光标放回去、接上新的输入会话，听写继续。
     * [hostCarets] 是重启前宿主最近报来的光标（新的在前）。核对不上返回 false，由调用方照旧结束听写。
     */
    fun continueAfterHostRestart(hostCarets: List<Int>): Boolean {
        if (!::speechRecognitionManager.isInitialized || inputSession == null || sessionAbandoned || finishing ||
            suppressDuplicateFinal || remoteSink != null || TerminalEditor.active) return false
        val ic = getInputConnection() ?: return false
        // 按住说话的临时结果在组合区里：重启时框架把它定成了正文，要重新标回组合区，否则下一次临时结果会重复写一遍。
        val composing = !toolbarSession && confirmedComposingText.isNotEmpty()
        val tail = if (composing) confirmedComposingText else recentDictation.takeIf { it.isNotBlank() }?.takeLast(8).orEmpty()
        val candidates = listOfNotNull(dictationCaret.takeIf { toolbarSession }) + hostCarets
        val at = ic.restoreDictationPosition(candidates, tail, composing) ?: return false
        if (composing) onComposingWritten()
        FileLogger.w(TAG, "host restarted the field during dictation: resumed at=$at " +
            "toolbar=$toolbarSession composing=$composing")
        inputSession = getState().inputSessionId
        localReceipt = localReceipt?.copy(inputSessionId = getState().inputSessionId)
        return true
    }

    /**
     * 宿主重启了应用的输入框，可这次听写写的是键盘自己的框（翻译栏），框还开着：听写不受影响，接上新的输入会话。
     * 正在收尾或会话已作废时返回 false，由调用方照旧结束听写。
     */
    fun continueInOwnField(): Boolean {
        if (!::speechRecognitionManager.isInitialized || inputSession == null || sessionAbandoned || finishing ||
            suppressDuplicateFinal || remoteSink != null) return false
        inputSession = getState().inputSessionId
        return true
    }

    /**
     * 工具栏听写（点麦克风、长按空格锁定）中焦点换了框：已经写出去的字留在原来的框，之后的字写进 [switch] 换到的框。
     * 按住说话、收尾中、隔空输入时不换（手指按着键、字在等最终结果或发去电脑）。
     */
    fun retarget(switch: () -> Boolean) {
        if (!::speechRecognitionManager.isInitialized || inputSession == null || sessionAbandoned || finishing ||
            suppressDuplicateFinal || !toolbarSession || remoteSink != null) return
        if (!switch()) return
        toolbarText.detach()
        // 宿主重启后接着写、上滑取消要删的字都只认新框里的。
        recentDictation = ""
        dictationCaret = null
        ownedCommittedPrefix = ""
        committedTextInCurrentSession = false
        localReceipt = null
        val ic = getInputConnection()
        val rawBefore = ic?.getTextBeforeCursor(1000, 0)?.toString()
        baselineCaptured = rawBefore != null
        textBeforeVoiceInput = rawBefore.orEmpty()
        textLengthBeforeVoiceInput = textBeforeVoiceInput.length
        voiceStartCursor = cursorOf(ic)
        ownedDictationStartCursor = voiceStartCursor
        lastKnownHostCaret = voiceStartCursor
        FileLogger.i(TAG, "dictation target changed mid-session")
    }

    private fun normalizeResult(text: String, parts: List<SpeechSegment>?, isFinal: Boolean = false): String {
        val language = normalizationLanguage ?: getState().inputProfile.language
        val segments = parts ?: listOf(SpeechSegment(text, inputLanguage ?: language, false))
        val automatic = SettingsPreferences.isSttAutoPunctuation(context)
        val local = SettingsPreferences.isSttUseLocal(context)
        val localSentences = local && (wholeSentenceOfSession
            ?: SettingsPreferences.isSttWholeSentence(context).also { wholeSentenceOfSession = it })
        val marks = voiceMarks()
        // 预览和定稿走同一条转换，说到一半出的 300 和说完的 325 是同一种写法，不会中文、数字来回跳。
        val arabicNumbers = SettingsPreferences.isSttArabicNumbers(context)
        // 繁体输出：识别器只出简体，中文结果按打字同一张表转成正体；预览和定稿同一条路，不会先简后繁地跳。
        val traditional = if (language == InputLanguage.CHINESE) traditionalConverter() else null
        // 语音纠错放在最后：词表里写的是用户看到的结果(已转好数字、标点和繁体)；预览和定稿同样替换，不会先出错词再跳。
        val corrections = if (SettingsPreferences.isSttCorrections(context))
            VoiceCorrections.of(SettingsPreferences.getSttCorrectionsText(context).let { rules ->
                if (traditional == null || rules.isEmpty()) rules
                else traditionalRules.takeIf { it.first == rules }?.second ?: traditional(rules).also { traditionalRules = rules to it }
            }) else null
        // 纯汉字专属词的同音强纠要读音表与模糊音设置；读音表还没读进来时先触发后台读，这一次先不做同音纠错。
        val pinyinTable = if (corrections?.hasPhoneticTerms == true) {
            HanziPinyin.loadedTable() ?: run { HanziPinyin.load(context); null }
        } else null
        val fuzzyPinyin = if (pinyinTable != null) SpellingPatches.fuzzy(context) else emptySet()
        // 定稿时记一笔标点走了哪条路（不记文字本身）：下次有人说没有标点，日志里能看出是识别没出标点还是这里没留。
        if (isFinal) FileLogger.i(TAG, "voice punctuation: auto=$automatic local=$local whole=$localSentences " +
            "segments=${segments.joinToString { "${it.language.id}/server=${it.serverPunctuation}/marks=${it.text.any { c -> c in "，。？！、；,.?!;" }}" }}")
        return segments.mapIndexed { index, part ->
            // 本地整句定稿只在中文上带模型标点。段语言是「未标注语言」时也按中文识别，标点一样留（#415）。
            // 英文、日语照旧换成空格。
            val keep = automatic && (part.serverPunctuation || (localSentences &&
                (part.language == InputLanguage.CHINESE || part.language == InputLanguage.UNSPECIFIED)))
            normalizeVoiceText(part.text, language, keep, if (index == segments.lastIndex) marks else marks.copy(trailing = true),
                arabicNumbers)
        }.filter(String::isNotEmpty).joinToString(" ")
            .let { formatVoiceScript(it, SettingsPreferences.isSttPauseSpace(context), traditional) }
            .let { corrections?.apply(it, pinyinTable, fuzzyPinyin) ?: it }
    }

    private fun voiceMarks() = VoiceMarks(comma = SettingsPreferences.isSttPunctuationComma(context),
        period = SettingsPreferences.isSttPunctuationPeriod(context), question = SettingsPreferences.isSttPunctuationQuestion(context),
        trailing = SettingsPreferences.isSttPunctuationTrailing(context))

    private fun handlePartialResult(text: String, parts: List<SpeechSegment>? = null) {
        if (!acceptsInputSession()) return
        if (sessionAbandoned || suppressDuplicateFinal) return
        val cleanText = normalizeResult(text, parts)
        if (cleanText == lastPartialText) return
        lastPartialText = cleanText

        val ic = getInputConnection()
        if (ic != null && remoteSink != null) {
            // 隔空输入：每次 partial 均实时复核宿主选区（即便之前已有 remotePreview，宿主也可能已结束 composing），绝不覆盖选区。
            if (!TerminalEditor.active) {
                if (hasActiveHostSelection(ic)) {
                    remotePreview = false
                } else {
                    val accepted = runCatching { ic.setComposingText(cleanText, 1) }.getOrDefault(false)
                    remotePreview = true
                    onComposingWritten()
                    if (!accepted) lastWriteOutcome = VoiceWriteOutcome.REJECTED
                }
            }
        } else if (ic != null) {
            if (toolbarSession) {
                updateToolbarText(ic, cleanText)
            } else if (!TerminalEditor.active) {
                val liveCaret = cursorOf(ic)
                val movedAway = composingDetachedByCaret ||
                    (confirmedComposingText.isNotEmpty() && composingCaretEnd != null && liveCaret != null && liveCaret != composingCaretEnd)
                if (movedAway) {
                    composingDetachedByCaret = true
                    composingCaretEnd = null
                    confirmedComposingText = ""
                    localReceipt = null
                    lastWriteOutcome = VoiceWriteOutcome.SKIPPED
                    ic.finishComposingText()
                } else {
                    // 终端收到组合区文字就直接发出去，之后每次改写都会再发一遍：临时结果只显示在键盘上。
                    if (cleanText.isNotEmpty()) {
                        applyBeforeHostVoiceWrite(ic, cleanText)
                    }
                    onComposingWritten()
                    val accepted = runCatching { ic.setComposingText(cleanText, 1) }.getOrDefault(false)
                    confirmedComposingText = cleanText
                    composingCaretEnd = cursorOf(ic)
                    if (!accepted) lastWriteOutcome = VoiceWriteOutcome.REJECTED
                }
            }
        }
        onStateChanged(getState().copy(voiceRecognizedText = cleanText))
    }

    private fun handleSpeechStateChange(state: RecognitionState) {
        if (!acceptsInputSession()) return
        Log.d(TAG, "Speech state changed: $state")
        if (toolbarSession && (sessionAbandoned || suppressDuplicateFinal)) return
        if (state == RecognitionState.LISTENING && !toolbarSession) {
            lastPartialText = ""
            suppressDuplicateFinal = false
            sessionAbandoned = false
        }
        // 收尾等待最终结果期间，引擎 stop 产生的 IDLE 不覆盖"正在识别..."显示
        if (finishing && state == RecognitionState.IDLE) {
            // 本地（包括空结果）都会发 final；在线 IDLE 可能先于 WebSocket final。
            return
        }
        onStateChanged(getState().copy(voiceRecognitionState = state))
    }

    private fun handleSpeechError(error: String, userVisible: Boolean) {
        if (!acceptsInputSession()) return
        // Provider errors may echo the request or recognized text; show the detail only to the user.
        FileLogger.e(TAG, "Speech recognition failed")
        clearCorrection()
        sessionCorrector = null
        val wasFinishing = finishing
        if (toolbarSession || remoteSink != null) commitPendingOnRelease()
        finishing = false
        finishDeadlineMs = 0L
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        lastPartialText = ""
        confirmedComposingText = ""
        committedTextInCurrentSession = false
        localReceipt = null
        if (!wasFinishing) {
            // 用户尚未松手时引擎报错：UI 经 onVoiceComplete 恢复后松手停止链即失效，
            // 必须在这里显式停止录音（释放麦克风/引擎连接）；置抑制标志丢弃错误后
            // 可能迟到的部分结果，避免键盘恢复后文字继续往外蹦。
            suppressDuplicateFinal = true
            if (::speechRecognitionManager.isInitialized) {
                speechRecognitionManager.stopRecognition()
            }
        }
        if (userVisible && error.isNotBlank()) {
            errorToast?.cancel()
            errorToast = Toast.makeText(context, error, Toast.LENGTH_LONG)
            errorToast?.show()
        }
        onVoiceComplete()
        if (userVisible && error.isNotBlank()) showVoiceNotice(error)
    }

    private val clearVoiceNotice = Runnable { onStateChanged(getState().copy(voiceNotice = null)) }

    /** 键盘上的一行提示：有的手机（如 vivo）会拦下输入法的 Toast，语音出错不能悄无声息。 */
    fun showVoiceNotice(message: String) {
        mainHandler.removeCallbacks(clearVoiceNotice)
        onStateChanged(getState().copy(voiceNotice = message))
        // 带「点这里去设置」的多留一会儿，来得及点（11-25）。
        mainHandler.postDelayed(clearVoiceNotice,
            if (com.kingzcheung.xime.speech.SpeechStartProblems.opensSettings(message)) 10_000 else 5000)
    }

    /** 左右滑走顶部语音提示条时立即收起。 */
    fun dismissVoiceNotice() {
        mainHandler.removeCallbacks(clearVoiceNotice)
        if (getState().voiceNotice != null) {
            onStateChanged(getState().copy(voiceNotice = null))
        }
    }

    private fun handleAmplitudeUpdate(amplitude: Float) {
        val now = System.currentTimeMillis()
        if (now - lastAmplitudeUpdate < 80) return
        lastAmplitudeUpdate = now
        smoothedAmplitude = smoothedAmplitude * 0.45f + amplitude * 0.55f
        onAmplitudeChanged(smoothedAmplitude)
    }

    private fun handleSpectrumUpdate(spectrum: FloatArray) {
        val smoothed = smoothedSpectrum
        for (i in spectrum.indices) {
            smoothed[i] = smoothed[i] * 0.5f + spectrum[i] * 0.5f
        }
        onSpectrumChanged(smoothed.copyOf())
    }
}
