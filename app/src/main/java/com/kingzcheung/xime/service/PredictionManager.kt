package com.kingzcheung.xime.service

import android.content.Context
import android.util.Log
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.association.LearningCall
import com.kingzcheung.xime.association.PendingLearning
import com.kingzcheung.xime.association.TypedPhraseTable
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
    
    // 候选引擎新组合开始时在按键线程也会读（见 [CandidateLeftContext]），所以是 volatile 的；写全在主线程。
    @Volatile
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

    /**
     * 候选栏当前这一批联想对应的上文（还没展示联想时是空串）。
     * 长按联想词「不再推荐」要按它写屏蔽，和上面记「展示了却没选」用的是同一份上文。
     */
    val shownAssociationContext: String get() = lastShownChineseContext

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
            // 同一输入框内换了位置，即使两个位置最后几个字相同，也不跨位置学习。
            if (!before.endsWith((known + tail).takeLast(MAX_CONTEXT_LENGTH))) learningHistory.clear()
            replaceCommittedText(before)
        } else {
            // 可能在联想消失后移动过光标：读回的是别处的草稿时，只把它当作显示用的上文。
            if (!before.isNullOrEmpty() && before != _lastCommittedText) {
                learningHistory.clear()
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
        learningHistory.contextUpdated()
        _lastCommittedText = (_lastCommittedText + text).takeLast(MAX_CONTEXT_LENGTH)
    }
    
    fun replaceCommittedText(text: String) {
        delayedRead = null
        learningHistory.contextUpdated()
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
        learningHistory.clear()
        // 换输入框：上一个框里展示过的联想词跟这个框无关。不清的话，两个框的上文恰好相同时
        // （比如都是空的、或者都停在「好的」），会把一次根本没看到的展示记成「看了却没选」。
        forgetShownAssociation()
    }
    
    fun deleteLastChar() {
        delayedRead = null
        learningHistory.clear()
        if (_lastCommittedText.isNotEmpty()) {
            _lastCommittedText = _lastCommittedText.dropLastCharacter()
        }
    }

    /** 丢掉「候选栏展示过哪些联想词」这份记忆，上屏时拿它判断这次是选了还是忽略了。 */
    private fun forgetShownAssociation() {
        lastShownChineseContext = ""
        lastShownChineseWords = emptyList()
        suppressIgnoreOnce = false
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
    
    /**
     * 只保存获准学习的末两字、上一个短词和一组词对（见 [LearningHistory]）。显示用的上文可能来自粘贴、
     * 别的输入法或无痕模式，每次上屏都拿这三样去和输入框里的实际文字比对位置，对得上才算这次上屏的上文。
     * 只在主线程读写。
     */
    private val learningHistory = LearningHistory()

    /**
     * 上屏的学习先挂在这里，等文字确认留下才落进学习表（见 [PendingLearning]）：用户紧接着把刚上屏的字
     * 删掉或改掉时，这次学到的搭配就不该留下。排队、核对、落地都在键盘主线程上，不另开线程也不加锁。
     * 「删掉刚打的词不学习」关着时不经过这里，学到的当场落地（见 [holdsUntilVerified]）。
     */
    private val pendingLearning = PendingLearning()

    /**
     * 还有没有等着落地的学习：删除之后核对之前先问它，队列空着就不去读输入框。
     * 开关关着时问这一下会把攒下的那批落地（见 [holdsUntilVerified]），于是删除路径不光不读输入框，
     * 也不会有一条挂起留在一个不再到来的核对里。
     */
    val hasPendingLearning: Boolean get() = holdsUntilVerified() && pendingLearning.size > 0

    /**
     * 学这次上屏的 [text]，先挂起（见 [pendingLearning]）。调用方先把它接进联想上下文
     * （[appendCommittedText]/[replaceCommittedText]）再调这里，宿主原文只用来验证位置，
     * 接续只学本输入法在当前输入框连续、获准学习的上屏。
     * 上一次上屏的词正好就在它前面（中间没挪光标、没删、没换输入框，[clearCommittedText] 后也接不上）时，
     * 两个词再记成一组词组接续，联想时整词给出。选联想词上屏也走这里，不再另记一遍。
     *
     * 「删掉刚打的词不学习」开着时，上屏这一刻还不知道这段文字会不会被删掉（打完又退回去改是常事），
     * 所以只入队：文字在输入框里确认留下（[confirmPendingLearning]）才由 [land] 落进学习表。
     * 开关关着时不等核对，当场落地，回到两段式之前的样子（见 [holdsUntilVerified]）。
     */
    fun noteCommitted(text: String) {
        // 无痕只停止学习，联想仍按已有数据给出；也不拿无痕时打的字去接下一次上屏。
        if (com.kingzcheung.xime.settings.IncognitoState.active || !SettingsPreferences.isSmartPredictionEnabled(context)) {
            learningHistory.clear()
            return
        }
        val (preceding, previous, wordContext) = learningHistory.accept(_lastCommittedText, text)
        enqueue(text, LearningCall.Input(text = text, preceding = preceding, previousCommit = previous,
            wordContext = wordContext))
    }

    /**
     * 拿光标前现在的文字核对挂起的学习：被删掉或被改掉的整条丢弃，不落地。
     * [before] 由调用方在删字、清空、粘贴之后读一次给出（删字只看光标前这么长，见调用处），读不到时传 null，
     * 这一次不做判定。
     *
     * [cleared] 由调用方声明光标前的文字确实已经全没了（整框清空、滑删到底，见调用处）：这些动作是唯一能
     * 确定文字没了的场景，读回空串在它们之后是证据而不是读不到，此时整批丢弃，不必等下一次核对
     * （换框、收起键盘）才按整段判掉。
     */
    fun verifyPendingLearning(before: CharSequence?, cleared: Boolean = false) {
        if (!hasPendingLearning) return
        if (cleared) {
            pendingLearning.discardAll()
            return
        }
        pendingLearning.discardMissing(before)
    }

    /**
     * 离开这个输入框（换框、收起键盘、光标被动过）：挂起的当作已经留下，全部落地。
     * [flushAfter] 为真时落地之后随即存盘（收起键盘用）：见 [land]。
     */
    fun confirmPendingLearning(flushAfter: Boolean = false) {
        land(pendingLearning.drain(), flushAfter)
    }

    /** 关掉智能联想、切进无痕：挂起的一条都不该再落进学习表。 */
    fun clearPendingLearning() {
        pendingLearning.clear()
    }

    /**
     * 把一条学习动作挂到 [text] 这次上屏上；队列挤出旧条目时先让它们落地（待得够久，没位置可核对了）。
     * 现在就不许学的不入队：无痕、联想关着时攒队列没有意义，只会让删字之后的核对白去读输入框。
     * 开关关着时也不入队，直接落地（见 [holdsUntilVerified]）。
     */
    private fun enqueue(text: String, call: LearningCall) {
        if (!learningAllowed()) return
        val entry = PendingLearning.Entry(text, listOf(call))
        if (holdsUntilVerified()) land(pendingLearning.enqueue(entry, null)) else land(listOf(entry))
    }
    
    /**
     * 用户从联想里点了某个词。先把这批展示状态清掉并置抑制标志，再按简体送学习：
     * 记下当时的上文、点中的词与展示过的词，下次同上文优先出它。
     * 这里只管联想自身的学习；同一上文、同一个词也会在点选上屏前当成上下文选择证据记下（候选栏点选与
     * 中文联想点选两个来源，由按键路由统一记录并随上屏确认落盘），供整词候选排序使用。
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
     *
     * 展示状态是这一次上屏的瞬时状态：入队当时就得结算成「忽略了」还是「自己打出」并清空，
     * 跟着队列延后会被下一次上屏的展示覆盖。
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
        val shownCtx = lastShownChineseContext
        val shownWords = lastShownChineseWords
        val skippedCheck = !suppressIgnoreOnce && shownWords.isNotEmpty() && shownCtx.isNotEmpty()
        suppressIgnoreOnce = false
        lastShownChineseContext = ""
        lastShownChineseWords = emptyList()
        val boundaryPrefix = if (prevFullCtx.isNotEmpty()) prevFullCtx else lastChar
        if (SettingsPreferences.isSmartPredictionEnabled(context) && AssociationManager.isInitialized() &&
            boundaryPrefix.isNotEmpty() && candidate.isNotEmpty()
        ) {
            enqueue(candidate, LearningCall.Boundary(boundaryPrefix, candidate))
        }
        val ctxForLearn = if (prevFullCtx.isNotEmpty()) prevFullCtx else lastChar
        if (ctxForLearn.isNotEmpty() && candidate.isNotEmpty()) {
            if (skippedCheck && shownCtx == prevFullCtx) {
                enqueue(candidate, LearningCall.Ignored(shownCtx, shownWords, candidate))
            } else {
                enqueue(candidate, LearningCall.Continuation(ctxForLearn, candidate))
            }
        }
    }

    /**
     * 落地：把挂起的条目按入队顺序翻译回 [AssociationManager] 的调用。
     *
     * 入队到落地之间可能已经过了一段时间（换输入框、收起键盘时才落地）：这期间关掉了联想、切进了无痕，
     * 或者键盘收起把学习表放掉了（[AssociationManager.learningGeneration] 变了），这些学习都不该再写进表里，
     * 任一条不满足就整批丢掉，不落地一半。
     *
     * 繁体输出时要先转简体，转换与落盘都在 [learningLane] 上做，不在主线程等转换表加载。
     *
     * [flushAfter] 为真时落地之后随即存盘，给收起键盘那条路用：以前调用方在落地投出去之后紧接着存盘，
     * 存盘先跑完时这批刚确认的学习还在缓存里没写盘，要等下一次定时写盘（30 秒），期间进程被杀就丢了。
     * 现在两者在同一条后台线上顺序做，主线程不等。
     */
    private fun land(entries: List<PendingLearning.Entry>, flushAfter: Boolean = false) {
        val learn = entries.isNotEmpty() && learningAllowed()
        if (!learn && !flushAfter) return
        val generation = AssociationManager.learningGeneration
        val bridge = traditionalBridge()
        serviceScope.launch(learningLane) {
            if (learn) {
                // 首次弹出时联想表可能还在加载：等它读完再落，不因启动慢丢掉刚开始打的几个词。
                val ready = AssociationManager.isInitialized() || AssociationManager.initialize(context)
                if (ready && generation == AssociationManager.learningGeneration && learningAllowed()) {
                    entries.forEach { entry -> entry.calls.forEach { call -> replay(call, bridge) } }
                }
            }
            if (flushAfter) AssociationManager.flushLearning()
        }
    }

    /** 学习要不要记：无痕（含密码框、不学习标记的输入框）与关掉智能联想时一律不记。 */
    private fun learningAllowed(): Boolean =
        !com.kingzcheung.xime.settings.IncognitoState.active && SettingsPreferences.isSmartPredictionEnabled(context)

    /**
     * 上屏学习要不要先挂起等核对：「删掉刚打的词不学习」是这一层的总开关，开着才挂；关着时删掉的词照原样算学过，
     * 核对没有意义，学到的当场落地，回到两段式之前的样子。
     *
     * 开关在运行中就能改。关掉的那一刻队列里还攒着的那批不再等核对，在这一次问起时整批落地、当作确认留下：
     * 问它的地方正是上屏、删除、换框、收起键盘，都是该落地的时候；队列只在本机内存里，进程没了也不会把半批
     * 写进学习表。
     */
    private fun holdsUntilVerified(): Boolean {
        if (SettingsPreferences.isUnlearnRejectedCommit(context)) return true
        land(pendingLearning.drain())
        return false
    }

    /** 一条学习动作落进学习表，与以前上屏时直接调的那几个方法一一对应。 */
    private fun replay(call: LearningCall, bridge: ScriptBridge?) {
        when (call) {
            is LearningCall.Input -> AssociationManager.recordInput(
                context, bridge.simplified(call.text),
                bridge.simplified(call.preceding),
                bridge.simplified(call.previousCommit),
                bridge.simplified(call.wordContext),
            )
            is LearningCall.Boundary -> AssociationManager.recordBoundary(
                context, bridge.simplified(call.prefix), bridge.simplified(call.committed),
            )
            is LearningCall.Continuation -> AssociationManager.recordPersonalContinuation(
                context, bridge.simplified(call.contextText), bridge.simplified(call.committedWord), call.weight,
            )
            is LearningCall.Ignored -> AssociationManager.recordIgnoredAssociation(
                context, bridge.simplified(call.shownContext), call.shownWords.map { bridge.simplified(it) },
                bridge.simplified(call.actualCommittedWord),
            )
            is LearningCall.Picked -> AssociationManager.recordPickedAssociation(
                context, call.sessionId, bridge.simplified(call.contextText), bridge.simplified(call.pickedWord),
                call.shownWords.map { bridge.simplified(it) },
            )
        }
    }

    /** 学习记录一律存简体，切回简体后繁体时打的也能联想出来。 */
    private fun ScriptBridge?.simplified(text: String): String =
        if (this == null) text else toSimplified(text)
    
    suspend fun getEnglishAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> =
        getDirectWordSuggestions(text, true, limit)

    /**
     * [previousWord]：拼错纠正时才调用，读光标前紧挨着的那个词（按上文排纠正，见 association/TypoCorrection.kt）。
     */
    suspend fun getDirectWordSuggestions(text: String, englishOptions: Boolean, limit: Int = MAX_ASSOCIATION_COUNT,
        previousWord: (suspend () -> String?)? = null): List<String> {
        return try {
            val language = completionLanguage()
            val letters = com.kingzcheung.xime.settings.LetterLanguage.of(language)
            val complete = SettingsPreferences.isDirectWordCompletionEnabled(context)
            // 带撇号的词（l'e、what'）：法语、意大利语按撇号后面那段补，英文出缩写，见 ApostropheCompletion。
            // 马来语：叠词 kanak- 补 kanak-kanak，马来语词不够时补英文，见 MalayCompletion。
            // 「英文补全建议」是单独的开关（[SettingsPreferences.isDirectWordCompletionEnabled]），和「智能联想」
            // 各管各的：没动过这个开关的老用户仍然跟着「智能联想」走（用户 11-23：关了联想英文还出），
            // 但两个开关分开以后，关联想不再连带关掉英文补词，也不去读补全词表。
            // 直接输入的单词补全关着时不读补全词表（「拼错时给正确的词」单独开关，见 AssociationService）。
            // 「英文出短语」又是另一个开关，照它自己的。
            val words = when {
                language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH ->
                    AssociationService.getEnglishKeyboardWords(context, text, limit, complete, englishOptions, previousWord)
                !complete -> emptyList()
                letters == null -> AssociationService.getEnglishKeyboardWords(context, text, limit, englishOptions = false)
                letters == com.kingzcheung.xime.settings.LetterLanguage.MALAY && '\'' !in text ->
                    com.kingzcheung.xime.association.MalayCompletion.complete(text, limit,
                        { com.kingzcheung.xime.association.WordCompletion.complete(context, letters, it, limit,
                            correct = englishOptions && com.kingzcheung.xime.association.AssociationService.typoCorrectionOn(context)) },
                        { prefix, count -> AssociationService.getEnglishKeyboardWords(context, prefix, count, englishOptions = false) })
                // 法德西意俄越等：补全不出、打的也不是词时，按同一套纠错原则给改对的词（「拼错时给正确的词」，见 TypoCorrection）。
                else -> com.kingzcheung.xime.association.ApostropheCompletion.complete(text, letters.language) {
                    com.kingzcheung.xime.association.WordCompletion.complete(context, letters, it, limit,
                        correct = englishOptions && com.kingzcheung.xime.association.AssociationService.typoCorrectionOn(context))
                }
            }
            // 候选栏第一个已经是打的原词（showsTypedEnglishWord），补全里同样的词不再放（12-14 平板：dog dog 🐕、ot 出两次）。
            // 词表里本身有这个词时补全会把它也列出来（trie 的整词节点），所以在这里统一去掉，表情的位置照第三算。
            val others = words.filter { it != text }
            // 候选里的表情（同中文，同一个开关，默认开）：打的词有表情时排第三，见 DirectWordEmoji。
            val withEmoji = if (!englishOptions || !complete || !candidateEmojiOn()) others
                else com.kingzcheung.xime.association.DirectWordEmoji.insert(others, text,
                    withContext(Dispatchers.IO) { com.kingzcheung.xime.association.DirectWordEmoji.table(context, language.id) }, limit)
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
            EnglishPhrases.merge(phrases, withEmoji, limit)
        } catch (e: Exception) {
            Log.e(TAG, "English association failed", e)
            emptyList()
        }
    }
    
    private fun candidateEmojiOn(): Boolean = runCatching {
        SettingsPreferences.getPrefsPublic(context).getBoolean(
            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CANDIDATE_EMOJI_KEY, com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DEFAULT_CANDIDATE_EMOJI)
    }.getOrDefault(false)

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

internal data class LearningNeighbours(val preceding: String, val previous: String, val wordContext: String)

/**
 * 只保存已允许学习的末两字和最近两个短词。显示用的宿主上文可能来自粘贴、别的输入法或无痕模式，
 * 只能比对位置，绝不能从中截取学习数据。普通上屏先更新一次显示上下文，随即调用 [accept]。
 * 粘贴和移动光标只更新显示，下一次更新时须切断此前的接续，即使两段恰好同字结尾。
 */
internal class LearningHistory {
    private var tail = ""
    private var previousWord = ""
    private var wordPair = ""
    private var pending = false

    fun clear() {
        tail = ""
        previousWord = ""
        wordPair = ""
        pending = false
    }

    fun contextUpdated() {
        if (pending) clear()
        pending = true
    }

    fun accept(context: String, text: String): LearningNeighbours {
        val start = context.length - text.length
        val matches = pending && text.isNotEmpty() && context.endsWith(text) &&
            context.regionMatches(start - tail.length, tail, 0, tail.length)
        val preceding = if (matches) tail else ""
        val previous = if (matches && context.regionMatches(start - previousWord.length, previousWord, 0,
                previousWord.length)) previousWord else ""
        val wordContext = if (previous.isNotEmpty() &&
            context.regionMatches(start - wordPair.length, wordPair, 0, wordPair.length)) wordPair else ""
        pending = false
        // 上屏内容比宿主返回的窗口还长时，仍可让下次上屏接在它的末两字后面。
        tail = if (text.length >= 2) text.takeLast(2) else (preceding + text).takeLast(2)
        previousWord = if (text.length <= 2 * TypedPhraseTable.MAX_LENGTH) text else ""
        wordPair = TypedPhraseTable.wordContext(previous, previousWord)
        return LearningNeighbours(preceding, previous, wordContext)
    }
}

/**
 * 退格删掉的是一个用户看到的字：代理对（😀、𠮷）、带组合符号的字母、ZWJ 拼成的 emoji 都整个删，
 * 联想上下文不能留下半个代理项（审计 F10：以前 dropLast(1) 把 `a😀` 删成 `a\uD83D`）。
 */
internal fun String.dropLastCharacter(): String {
    if (isEmpty()) return this
    return substring(0, graphemeStartBefore(this, length))
}
