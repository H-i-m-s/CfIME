package com.kingzcheung.xime.service

import android.content.Context
import android.util.Log
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.settings.PhraseKind
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PredictionManager(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val onPredictionResult: (List<String>) -> Unit,
    /** Language of the letters being completed: English, or a [com.kingzcheung.xime.settings.LetterLanguage] on its own keyboard. */
    private val completionLanguage: () -> com.kingzcheung.xime.settings.InputLanguage =
        { com.kingzcheung.xime.settings.InputLanguage.ENGLISH },
    /** 「繁体输出」开着时的简繁转换，关着为 null；见 [ScriptBridge]。 */
    private val traditionalBridge: () -> ScriptBridge? = { null },
) {
    /**
     * 联想表和个人学习都是简体。繁体输出时上文先转简体去查、去学，查出的联想词再转繁体显示，
     * 繁体模式也有联想（以前繁体模式直接不出联想）。
     */
    class ScriptBridge(val toSimplified: (String) -> String, val toTraditional: (String) -> String) {
        /** 一次转完整组联想词（一次 JNI）；换行分隔，行数对不上时逐个转。转完同形的只留一个。 */
        fun traditionalWords(words: List<String>): List<String> {
            if (words.isEmpty()) return words
            val joined = toTraditional(words.joinToString("\n")).split('\n')
            return (if (joined.size == words.size) joined else words.map(toTraditional)).distinct()
        }
    }

    // 繁体时学习要先转简体，放到后台按顺序做，不在上屏的主线程上等转换表加载。
    private val learningLane = Dispatchers.Default.limitedParallelism(1)

    companion object {
        private const val TAG = "PredictionManager"
        private const val MAX_CONTEXT_LENGTH = 25
        const val MAX_ASSOCIATION_COUNT = 20
    }
    
    private var _lastCommittedText = ""
    val lastCommittedText: String get() = _lastCommittedText

    /**
     * 预测请求代际号：退格/清空等改变上下文的操作调用 [invalidatePendingPredictions]，
     * 使所有在途的异步预测结果失效。否则长按退格删除时，旧的联想结果会迟到并反复
     * 回填 associationCandidates，候选栏在"显示联想词 ↔ 空"之间闪动（一闪一闪）。
     */
    /** 最近一次请求的上文，当它是在整段上屏之后发出的（见 [getPrediction] 的 afterWholeWord）。 */
    @Volatile
    private var wholeWordContext: String? = null

    /** 最近一次请求的上文，当它是选了联想词之后接着联想的（见 [getPrediction] 的 chained）。 */
    @Volatile
    private var chainedContext: String? = null

    /** 候选栏这一批联想是在什么上文下展示的（展示为空时清空）。 */
    @Volatile
    private var lastShownChineseContext: String = ""

    /** 候选栏这一批展示了哪些联想词，只取前 4 个。 */
    @Volatile
    private var lastShownChineseWords: List<String> = emptyList()

    /** 刚点了联想词：紧接着的这次上屏不算「展示了却没选」，免把用户的选择记成忽略。 */
    @Volatile
    private var suppressIgnoreOnce = false

    private val latest = LatestPrediction(serviceScope, predict = { text ->
        try {
            if (!SettingsPreferences.isSmartPredictionEnabled(context)) emptyList()
            else if (!AssociationManager.isInitialized() && !AssociationManager.initialize(context)) emptyList()
            else {
                val afterWholeWord = text == wholeWordContext
                val chained = text == chainedContext
                val bridge = traditionalBridge()
                if (bridge == null) AssociationManager.predict(text, MAX_ASSOCIATION_COUNT, afterWholeWord)
                    .takeIf { !chained || continuesAssociationChain(it) }.orEmpty().map { it.text }
                else withContext(Dispatchers.Default) {
                    bridge.traditionalWords(AssociationManager.predict(bridge.toSimplified(text), MAX_ASSOCIATION_COUNT,
                        afterWholeWord).takeIf { !chained || continuesAssociationChain(it) }.orEmpty().map { it.text })
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { Log.e(TAG, "Prediction failed", error); emptyList() }
    }, deliver = { words ->
        // 联想真正交给候选栏的这一处记下展示状态：上文取上屏文本，词表只留前四个。
        if (words.isNotEmpty()) {
            lastShownChineseContext = _lastCommittedText
            lastShownChineseWords = words.take(4)
        } else {
            lastShownChineseContext = ""
            lastShownChineseWords = emptyList()
        }
        onPredictionResult(words)
    })

    val hasPendingPrediction: Boolean get() = latest.isPending
    val requestRevision: Long get() = latest.revision
    val pendingRequest: StateFlow<Long> get() = latest.pendingRequest
    val transitionPending: StateFlow<Boolean> get() = latest.transitionPending

    fun invalidatePendingPredictions(): Boolean = latest.invalidate()

    /**
     * 上屏后联想要等一次 Main post 才发请求。这段空档也算“等联想”：期间按退格只取消联想、
     * 不删正文（todo 139，实体键盘按得快时正好落在空档里）。返回值与 [requestRevision] 相同，
     * post 里没有发出请求时用 [releasePrediction] 归还。不会出联想（关了智能联想、单次联想刚用过）
     * 时不登记，退格照常删字。
     */
    fun reservePrediction(): Long =
        if (!suppressNextPrediction && SettingsPreferences.isSmartPredictionEnabled(context)) latest.reserve()
        else latest.revision

    fun releasePrediction(token: Long) = latest.release(token)

    /**
     * 屏幕退格按下：在等的联想立即作废（按住时不让它冒出来），但松手那一下退格仍只算取消联想、
     * 不删正文（todo 139：以前按下就清掉了“在等”，松手时退格当成空闲去删字）。
     */
    fun cancelForDeletePress(): Boolean = latest.invalidateAndHold()

    // 有的宿主（抖音直播间评论框等）在上屏之后马上问、随后的选区回执里也还是上屏前的旧文字。
    // 只给紧接着的那一次回执留一个核对机会：记下上屏前的文本和这次插进去的字数，
    // 回执来时用光标位移对一遍，才不会把同字结尾的旧快照当成新文字。
    private data class DelayedRead(val before: String, val insertedLength: Int)
    private var delayedRead: DelayedRead? = null

    /**
     * 上屏后把联想上下文接起来。[delivered] 是刚上屏的字，[before] 是上屏后立刻读回的光标前文字（读不到为 null）。
     * 读回的文字不以刚上屏的字结尾，说明它是旧快照，接在已知上下文后面即可；以它结尾时还要看它和已知上下文是否相同——
     * 本地记着“哈哈”、又打一个“哈”，旧快照也以“哈”结尾，只有和已知上下文一样才按重复字往后走。
     */
    internal fun committedToEditor(delivered: String, before: String?) {
        val tail = delivered.takeLast(MAX_CONTEXT_LENGTH)
        val known = _lastCommittedText
        // “哈哈”后再打“哈”，旧快照也以“哈”结尾。旧快照和已知上文相同才按重复字追加。
        if (before != null && before.endsWith(tail) && before != known) {
            replaceCommittedText(before)
        } else {
            // 可能在联想消失后移动过光标：读回的是别处的草稿时，只把它当作显示用的上文。
            if (!before.isNullOrEmpty() && before != _lastCommittedText) {
                replaceCommittedText(before + tail)
            } else {
                appendCommittedText(delivered)
            }
            val previous = before?.takeIf { it.isNotEmpty() } ?: known
            if (previous.isNotEmpty() && delivered.isNotEmpty()) delayedRead = DelayedRead(previous, delivered.length)
        }
    }

    /**
     * 单次联想抑制标志：联想候选上屏（点击/空格）前置位，使 commitText 触发的下一轮
     * 自动推理被跳过并清空联想候选（候选栏干净），等待用户下一次真实输入。
     * 连续联想模式不置位——commitText 的自动推理即为"一直上屏一直推理"。
     */
    @Volatile
    private var suppressNextPrediction = false

    fun suppressNextPredictionOnce() {
        suppressNextPrediction = true
    }
    
    fun appendCommittedText(text: String) {
        delayedRead = null
        _lastCommittedText = (_lastCommittedText + text).takeLast(MAX_CONTEXT_LENGTH)
    }
    
    fun replaceCommittedText(text: String) {
        delayedRead = null
        _lastCommittedText = text.takeLast(MAX_CONTEXT_LENGTH)
    }

    /**
     * 选区回执里的光标前文字和本地上下文是否一致。直接用读回的文字比对相同就算一致；
     * 不一致时再看这次回执不是上屏前那一次留的旧快照：旧快照配的那次上屏，光标应当正好往后挪了插进去的字数，
     * 且读回的文字就是上屏前的原文。核对机会只给一次，对不上就不再拿它当上下文。
     */
    internal fun matchesCommittedContext(textBeforeCursor: String, oldCaret: Int, newCaret: Int): Boolean {
        val pending = delayedRead
        delayedRead = null
        val actual = textBeforeCursor.takeLast(MAX_CONTEXT_LENGTH)
        if (actual == _lastCommittedText) return true
        if (pending == null || oldCaret < 0 || newCaret - oldCaret != pending.insertedLength ||
            pending.before.length != minOf(oldCaret, MAX_CONTEXT_LENGTH)) return false
        if (actual == pending.before) return true
        // 刚切换到已有草稿的输入框，第一次可读的完整上文可能比本地记住的更长。
        if (_lastCommittedText.isNotEmpty() && actual.endsWith(_lastCommittedText) &&
            actual == (pending.before + _lastCommittedText.takeLast(pending.insertedLength)).takeLast(MAX_CONTEXT_LENGTH)) {
            _lastCommittedText = actual
            return true
        }
        return false
    }

    fun clearCommittedText() {
        delayedRead = null
        _lastCommittedText = ""
        previousLearnedCommit = ""
    }
    
    fun deleteLastChar() {
        delayedRead = null
        if (_lastCommittedText.isNotEmpty()) {
            _lastCommittedText = _lastCommittedText.dropLastCharacter()
        }
    }
    
    fun initialize() {
        FileLogger.i(TAG, "Initializing association system")
        
        serviceScope.launch(Dispatchers.IO) {
            try {
                if (!ExtensionManager.isInitialized()) {
                    FileLogger.d(TAG, "ExtensionManager not initialized, initializing...")
                    ExtensionManager.initialize(context)
                }
                
                if (SettingsPreferences.isSmartPredictionEnabled(context)) {
                    try {
                        val initialized = AssociationManager.initialize(context)
                        if (initialized) {
                            FileLogger.i(TAG, "Smart prediction initialized")
                        } else {
                            FileLogger.w(TAG, "Smart prediction initialization failed")
                        }
                    } catch (e: Exception) {
                        FileLogger.e(TAG, "Failed to initialize smart prediction: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Failed to initialize association system: ${e.message}")
            }
        }
    }
    
    /**
     * [afterWholeWord]: 这次上屏的是两个字以上的一段（[endsWithWholeWord]），联想不再补最后一个字开头的词。
     * [chained]: 这次上屏的是选中的联想词（连续联想）：下一批只在把握够大时才出，见 [continuesAssociationChain]。
     */
    fun getPrediction(contextText: String, afterWholeWord: Boolean = false, chained: Boolean = false) {
        latest.invalidate()
        // 单次联想：消费抑制标志——联想上屏引发的本轮推理不执行，回调空结果清空候选栏
        if (suppressNextPrediction) {
            suppressNextPrediction = false
            onPredictionResult(emptyList())
            return
        }

        if (!canPredictAfter(contextText)) {
            onPredictionResult(emptyList())
            return
        }
        
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) {
            onPredictionResult(emptyList())
            return
        }
        
        wholeWordContext = if (afterWholeWord) contextText else null
        chainedContext = if (chained) contextText else null
        latest.submit(contextText)
    }
    
    /** 上一次学的上屏，下一次上屏紧挨着它时两段当一组词组接续学（见 [recordInput]）。只在主线程读写。 */
    private var previousLearnedCommit = ""

    /**
     * 学这次上屏的 [text]。调用方先把它接进联想上下文（[appendCommittedText]/[replaceCommittedText]）再调这里，
     * 上下文里它前面的字就是输入框里紧挨着它的上文：和它连起来学，一个词一个词上屏打的句子，词和词的接续也记得住。
     * 上一次上屏的词正好就在它前面（中间没挪光标、没删、没换输入框，[clearCommittedText] 后也接不上）时，
     * 两个词再记成一组词组接续，联想时整词给出。选联想词上屏也走这里，不再另记一遍。
     */
    fun recordInput(text: String) {
        // 无痕只停止学习，联想仍按已有数据给出；也不拿无痕时打的字去接下一次上屏。
        if (com.kingzcheung.xime.settings.IncognitoState.active) { previousLearnedCommit = ""; return }
        if (!SettingsPreferences.isSmartPredictionEnabled(context) || !AssociationManager.isInitialized()) return
        val (preceding, previous) = learningNeighbours(_lastCommittedText, text, previousLearnedCommit)
        previousLearnedCommit = text
        learn(text, preceding, previous)
    }
    
    /**
     * 用户从联想里点了某个词。先把这批展示状态清掉并置抑制标志，再按简体送学习：
     * 记下当时的上文、点中的词与展示过的词，下次同上文优先出它。
     */
    fun recordPickedChineseAssociation(
        sessionId: Long,
        leftContext: String,
        pickedWord: String,
        shownWords: List<String>,
    ) {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) return
        suppressIgnoreOnce = true
        lastShownChineseContext = ""
        lastShownChineseWords = emptyList()
        val bridge = traditionalBridge()
        serviceScope.launch(learningLane) {
            val sCtx = bridge?.toSimplified(leftContext) ?: leftContext
            val sWord = bridge?.toSimplified(pickedWord) ?: pickedWord
            val sShown = if (bridge != null) shownWords.map(bridge.toSimplified) else shownWords
            AssociationManager.recordPickedAssociation(context, sessionId, sCtx, sWord, sShown)
        }
    }

    /** 句内改字纠正：原词在该上文下降权，改后的词提权。全部先转简体再送学习。 */
    fun recordSentenceEditAssociationFeedback(
        leftContext: String,
        sentenceBefore: String,
        start: Int,
        end: Int,
        badWord: String,
        goodWord: String,
        sentenceAfter: String,
    ) {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) return
        val bridge = traditionalBridge()
        serviceScope.launch(learningLane) {
            val sLeft = bridge?.toSimplified(leftContext) ?: leftContext
            val sBefore = bridge?.toSimplified(sentenceBefore) ?: sentenceBefore
            val sBad = bridge?.toSimplified(badWord) ?: badWord
            val sGood = bridge?.toSimplified(goodWord) ?: goodWord
            val sAfter = bridge?.toSimplified(sentenceAfter) ?: sentenceAfter
            AssociationManager.recordSentenceEditFeedback(context, sLeft, sBefore, start, end, sBad, sGood, sAfter)
        }
    }

    /**
     * 记录一次上屏（[lastChar] 末字、[candidate] 上屏的词，[previousContext] 本次上屏前的上文，可不传）。
     * 先记跨边界字对，再按刚才候选栏展示过没有判断这次是「展示了却没选」还是「自己接着打出」。
     */
    fun recordInputPair(lastChar: String, candidate: String, previousContext: String = "") {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        // submitText 可能已在回调前把 candidate 拼进 _lastCommittedText，此处务必还原为“本次上屏前的上文”。
        val prevFullCtx = when {
            previousContext.isNotEmpty() -> previousContext
            candidate.isNotEmpty() && _lastCommittedText.endsWith(candidate) ->
                _lastCommittedText.dropLast(candidate.length)
            else -> _lastCommittedText
        }
        val boundaryPrefix = if (prevFullCtx.isNotEmpty()) prevFullCtx else lastChar
        if (SettingsPreferences.isSmartPredictionEnabled(context) && AssociationManager.isInitialized() &&
            boundaryPrefix.isNotEmpty() && candidate.isNotEmpty()
        ) {
            val bridge = traditionalBridge()
            if (bridge == null) {
                AssociationManager.recordBoundary(boundaryPrefix, candidate)
            } else {
                serviceScope.launch(learningLane) {
                    AssociationManager.recordBoundary(bridge.toSimplified(boundaryPrefix), bridge.toSimplified(candidate))
                }
            }
        }
        val shownCtx = lastShownChineseContext
        val shownWords = lastShownChineseWords
        val skippedCheck = !suppressIgnoreOnce && shownWords.isNotEmpty() && shownCtx.isNotEmpty()
        suppressIgnoreOnce = false
        lastShownChineseContext = ""
        lastShownChineseWords = emptyList()
        val ctxForLearn = if (prevFullCtx.isNotEmpty()) prevFullCtx else lastChar
        if (ctxForLearn.isNotEmpty() && candidate.isNotEmpty()) {
            val bridge = traditionalBridge()
            serviceScope.launch(learningLane) {
                val sCtx = bridge?.toSimplified(ctxForLearn) ?: ctxForLearn
                val sCand = bridge?.toSimplified(candidate) ?: candidate
                if (skippedCheck && shownCtx == prevFullCtx) {
                    val sShownCtx = bridge?.toSimplified(shownCtx) ?: shownCtx
                    val sShown = if (bridge != null) shownWords.map(bridge.toSimplified) else shownWords
                    AssociationManager.recordIgnoredAssociation(context, sShownCtx, sShown, sCand)
                } else {
                    AssociationManager.recordPersonalContinuation(context, sCtx, sCand)
                }
            }
        }
    }

    /** 学习记录一律存简体，切回简体后繁体时打的也能联想出来。 */
    private fun learn(text: String, preceding: String, previous: String) {
        val bridge = traditionalBridge()
        if (bridge == null) AssociationManager.recordInput(text, preceding, previous)
        else serviceScope.launch(learningLane) {
            AssociationManager.recordInput(bridge.toSimplified(text), bridge.toSimplified(preceding), bridge.toSimplified(previous))
        }
    }
    
    suspend fun getEnglishAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> {
        return try {
            val letters = com.kingzcheung.xime.settings.LetterLanguage.of(completionLanguage())
            // 带撇号的词（l'e、what'）：法语、意大利语按撇号后面那段补，英文出缩写，见 ApostropheCompletion。
            // 马来语：叠词 kanak- 补 kanak-kanak，马来语词不够时补英文，见 MalayCompletion。
            // 「智能联想」关着：英文和各字母语言也不补词（用户 11-23：关了联想英文还出），也不去读补全词表。
            // 「英文出短语」是单独的开关，照它自己的。
            val words = when {
                !SettingsPreferences.isSmartPredictionEnabled(context) -> emptyList()
                letters == null -> AssociationService.getAssociations(context, text, true, limit)
                letters == com.kingzcheung.xime.settings.LetterLanguage.MALAY && '\'' !in text ->
                    com.kingzcheung.xime.association.MalayCompletion.complete(text, limit,
                        { com.kingzcheung.xime.association.WordCompletion.complete(context, letters, it, limit) },
                        { prefix, count -> AssociationService.getAssociations(context, prefix, true, count) })
                else -> com.kingzcheung.xime.association.ApostropheCompletion.complete(text, letters.language) {
                    com.kingzcheung.xime.association.WordCompletion.complete(context, letters, it, limit)
                }
            }
            // 编码短语（「英文出短语」，默认关，见 [EnglishPhrases]）和没填编码的短语（见 [NoCodePhrases]）都排在补全词前面：
            // 打几位才给由「短语匹配长度」里「英文」那一档决定，无编码的最多 3 条，重复的只留一条。
            // 无编码短语是用户自己写的，所以不受「英文出短语」那个开关管。
            val phrases = withContext(Dispatchers.IO) {
                val threshold = PhraseMatchPreferences.length(context, PhraseKind.ENGLISH)
                val typed = text.lowercase()
                val coded = if (!EnglishPhrases.isEnabled(context)) emptyList()
                else EnglishPhrases.matching(typed, EnglishPhrases.phrases(context), threshold)
                val noCode = NoCodePhrases.matchingLiteral(context, typed, threshold, coded.toSet(), limit = 3)
                coded + noCode
            }
            EnglishPhrases.merge(phrases, words, limit)
        } catch (e: Exception) {
            Log.e(TAG, "English association failed", e)
            emptyList()
        }
    }
    
    suspend fun getChineseAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> {
        return try {
            if (!AssociationManager.isInitialized()) {
                AssociationManager.initialize(context)
            }
            
            val candidates = AssociationManager.predict(text, limit)
            candidates.map { it.text }
        } catch (e: Exception) {
            Log.e(TAG, "Chinese association failed", e)
            emptyList()
        }
    }
}

/**
 * 这次上屏的 [text] 紧挨着的上文和能接上的上一个词：[context] 是已经接上这次上屏的联想上下文（输入框里光标前的字），
 * 上文就是它去掉末尾这次上屏的部分；上下文末尾不是这次上屏（宿主没回、超出上下文长度）时没有上文。
 * [previousCommit] 只有正好在上文末尾时才算接得上（中间挪过光标、删过字、换过输入框都接不上）。
 */
internal fun learningNeighbours(context: String, text: String, previousCommit: String): Pair<String, String> {
    val preceding = if (text.isNotEmpty() && context.endsWith(text)) context.dropLast(text.length) else ""
    val previous = previousCommit.takeIf { it.isNotEmpty() && preceding.endsWith(it) }.orEmpty()
    return preceding to previous
}

/**
 * 退格删掉的是一个用户看到的字：代理对（😀、𠮷）、带组合符号的字母、ZWJ 拼成的 emoji 都整个删，
 * 联想上下文不能留下半个代理项（审计 F10：以前 dropLast(1) 把 `a😀` 删成 `a\uD83D`）。
 */
internal fun String.dropLastCharacter(): String {
    if (isEmpty()) return this
    val boundaries = java.text.BreakIterator.getCharacterInstance()
    boundaries.setText(this)
    val start = boundaries.preceding(length)
    return if (start == java.text.BreakIterator.DONE) "" else substring(0, start)
}
