package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object AssociationManager {
    private const val TAG = "AssociationManager"
    
    @Volatile
    private var fusionEngine: NgramFusionEngine? = null
    private val mutex = Mutex()
    private val generation = java.util.concurrent.atomic.AtomicLong()
    internal val learningGeneration: Long get() = generation.get()
    
    private var learningCache: UserNgramCache? = null
    private fun learningCache(ctx: Context): UserNgramCache = synchronized(this) {
        val app = ctx.applicationContext ?: ctx
        // 关闭联想后仍可导入学习数据。同目录复用尚未落盘的学习，切换数据目录时不能写回旧位置。
        learningCache?.takeIf { it.belongsTo(app) } ?: UserNgramCache(app).also { learningCache = it }
    }
    
    suspend fun initialize(ctx: Context): Boolean {
        val token = generation.get()
        if (fusionEngine != null) return true
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                if (token != generation.get()) return@withLock false
                if (fusionEngine != null) return@withLock true
                if (!SettingsPreferences.isSmartPredictionEnabled(ctx)) return@withLock false
                try {
                    val engine = NgramFusionEngine(ctx.applicationContext, learningCache(ctx))
                    if (!engine.initialize()) return@withLock false
                    synchronized(this@AssociationManager) {
                        if (token != generation.get()) return@withLock false
                        fusionEngine = engine
                    }
                    true
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (e: Exception) {
                    FileLogger.e(TAG, "Failed to initialize AssociationManager: ${e.message}", e)
                    false
                }
            }
        }
    }
    
    /** [afterWholeWord]: the last commit was a phrase of two or more characters; see [BaseAssociationModel.predict]. */
    suspend fun predict(contextText: String, topK: Int = 20, afterWholeWord: Boolean = false): List<AssociationCandidate> = withContext(Dispatchers.Default) {
        val engine = fusionEngine ?: mutex.withLock { fusionEngine } ?: return@withContext emptyList()
        
        // 联想只用内置 n-gram 联想表和个人学习（11-02 起不再用神经联想模型：离线对比几乎不加分，
        // 却要单独下载、占内存、键盘收起后重载）。
        try {
            val fusedCandidates = engine.fuseCandidates(contextText, afterWholeWord)
            
            usableCandidates(fusedCandidates).take(topK)
            
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Prediction failed", e)
            emptyList()
        }
    }
    
    /**
     * 去掉不能当联想词的候选：模型在英文字母后会“续写”单个字母（e → n s r i…）；学过的句尾标点会被当成
     * 下一个“词”预测出来（打完“吗”总冒出 ？" ），只有标点和空白的候选一律不出（表情照常）。
     */
    internal fun usableCandidates(candidates: List<AssociationCandidate>): List<AssociationCandidate> =
        candidates.filterNot { candidate ->
            val text = candidate.text
            (text.length == 1 && text[0].let { c -> c in 'a'..'z' || c in 'A'..'Z' }) ||
                text.codePoints().allMatch { Character.isWhitespace(it) || isPunctuation(it) }
        }

    private fun isPunctuation(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION -> true
        else -> false
    }

    /** [preceding]、[previousCommit]、[wordContext] 见 [UserNgramCache.recordInput]。 */
    fun recordInput(
        ctx: Context,
        text: String,
        preceding: String = "",
        previousCommit: String = "",
        wordContext: String = "",
    ) {
        if (!learnsNew(ctx)) return
        fusionEngine?.recordUserInput(text, preceding, previousCommit, wordContext)
    }
    
    /** Keyboard hidden: save typed observations now (typing saves at most every 30 s). */
    fun flushLearning() {
        synchronized(this) { learningCache }?.flush()
    }

    suspend fun saveUserData() {
        // 键盘收起后学习缓存可能已经放掉了：内存里没数据可存，文件还在盘上，直接返回。
        val cache = synchronized(this) { learningCache } ?: return
        cache.save()
    }

    suspend fun learningData(ctx: Context): PersonalLearningData {
        val cache = learningCache(ctx)
        cache.initialize()
        return cache.snapshot()
    }

    suspend fun importLearningData(ctx: Context, data: PersonalLearningData, merge: Boolean) {
        val cache = learningCache(ctx)
        cache.initialize()
        cache.importData(data, merge)
        // 恢复进来的数据按当前规则应当重清一遍：让一次性清理的标记失效，下次装载重跑。
        PersonalAssociationBooster.invalidateLongWordPrune(appFilesDir(ctx))
    }
    
    /**
     * 导入文字时切词用的词表（[LearningLexicon]）：联想开着时直接用已经装好的那份，关闭时只读切词所需的资源，
     * 不开启联想也不写个人学习。认三样：整词接续表的两到四个字上文、基础联想表的二字上文、词典里的两字词。
     */
    internal suspend fun importLexicon(ctx: Context): LearningLexicon = withContext(Dispatchers.IO) {
        fusionEngine?.let { return@withContext it.learningLexicon }
        val app = ctx.applicationContext ?: ctx
        val table = try {
            NgramFusionEngine.openTextAsset(app, WordContinuationTable.ASSET).use(WordContinuationTable::read)
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Word continuation table failed to load for text import", e)
            null
        }
        // prepareWordAssociations 会跳过基础表已有的二字上文。少了它们，「明天开会」会被切成「明天开 / 会」。
        val knownPair = try {
            NgramFusionEngine.openTextAsset(app, BaseAssociationModel.ASSET)
                .use(BaseAssociationModel::readTwoCharacterContexts)
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Base contexts failed to load for text import", e)
            null
        }
        LearningLexicon.load(app, table, knownPair)
    }

    fun getCacheSize(): Int = fusionEngine?.getCacheSize() ?: 0
    
    fun isInitialized(): Boolean = fusionEngine != null

    /** 光标前文与本次上屏词的跨边界字对：只记跨界组合，词内部字对交给整词记录；缓存懒建，没建就静默跳过。 */
    fun recordBoundary(ctx: Context, prefix: String, committed: String) {
        if (!learnsNew(ctx)) return
        synchronized(this) { learningCache }?.recordBoundary(prefix, committed)
    }

    /**
     * 能不能把新打的词学进个人联想与个人词频：无痕（含密码框、不学习标记的输入框）、关掉智能联想、关掉「个人联想学习」
     * 都只停止学新的，不停止使用——已经学到的照常读、照常参与排序。打字学到的写入口都问它；导入、清空、删掉
     * 屏蔽搭配是用户自己动手，不走这里。
     */
    private fun learnsNew(ctx: Context): Boolean =
        !com.kingzcheung.xime.settings.IncognitoState.active &&
            SettingsPreferences.isSmartPredictionEnabled(ctx) &&
            SettingsPreferences.isPersonalAssociationLearningEnabled(ctx)

    /** 个人联想学习落盘的目录：不学新的时（见 [learnsNew]）返回 null。 */
    private fun personalAssociationDir(ctx: Context): java.io.File? =
        if (learnsNew(ctx)) (ctx.applicationContext ?: ctx).filesDir else null

    /** 用户从联想里点了某个词：记下当时的上文、点中的词与展示过的词，下次同上文优先出它。 */
    fun recordPickedAssociation(
        ctx: Context,
        sessionId: Long,
        contextText: String,
        pickedWord: String,
        shownWords: List<String>,
    ) {
        val dir = personalAssociationDir(ctx) ?: return
        PersonalAssociationBooster.recordSelection(dir, sessionId, contextText, pickedWord, shownWords)
    }

    /** 展示了联想但用户选了别的：这批展示过的词在同上文下降权。 */
    fun recordIgnoredAssociation(
        ctx: Context,
        shownContext: String,
        shownWords: List<String>,
        actualCommittedWord: String,
    ) {
        val dir = personalAssociationDir(ctx) ?: return
        PersonalAssociationBooster.onShownAndCommittedOther(dir, shownContext, shownWords, actualCommittedWord)
    }

    /** 用户没点联想，自己接着打出了这个词：同下文按权重记录，越常打权重越高。 */
    fun recordPersonalContinuation(ctx: Context, contextText: String, committedWord: String, weight: Float = 1.0f) {
        val dir = personalAssociationDir(ctx) ?: return
        PersonalAssociationBooster.recordContinuation(dir, contextText, committedWord, weight)
    }

    /** 刚点选的联想词又被删了：撤销这次选择，并把该词在同上文下降权。 */
    fun noteAssociationDeleted(ctx: Context, sessionId: Long, deletedChar: String? = null) {
        val dir = personalAssociationDir(ctx) ?: return
        PersonalAssociationBooster.noteAssociationUndone(dir, sessionId, deletedChar)
    }

    /** 句内改字纠正：原词在该上文下降权，改后的词提权。 */
    fun recordSentenceEditFeedback(
        ctx: Context,
        leftContext: String,
        sentenceBefore: String,
        start: Int,
        end: Int,
        badWord: String,
        goodWord: String,
        sentenceAfter: String,
    ) {
        val dir = personalAssociationDir(ctx) ?: return
        PersonalAssociationBooster.onSentenceEditCorrection(
            dir, leftContext, sentenceBefore, start, end, badWord, goodWord, sentenceAfter
        )
    }
    
    /**
     * 设置页「不再推荐的搭配」：列出当前所有屏蔽记录，强度已按时间衰减折算，按强度从高到低。
     * 读盘要一千多条的量级，调用方放到后台线程里（见智能联想设置页的异步读取写法）。
     */
    fun blockedAssociations(ctx: Context): List<PersonalAssociationBooster.BlockedPair> =
        PersonalAssociationBooster.blockedPairs(appFilesDir(ctx))

    /** 设置页撤销一条屏蔽：粒度是「上文 + 词」这一条，不是把这个词在所有上文下的记录一起删。返回是否删到了。 */
    fun removeBlockedAssociation(ctx: Context, contextText: String, word: String): Boolean =
        PersonalAssociationBooster.removeBlockedPair(appFilesDir(ctx), contextText, word)

    /**
     * 学习数据落盘的目录。和 [personalAssociationDir] 有意不同：那个还带着「无痕、联想关闭时不要记新的」两道闸，
     * 而已经写下的屏蔽记录照样要能看见、能撤掉——否则关一次联想，这些搭配就再也清不掉了。
     */
    private fun appFilesDir(ctx: Context): java.io.File = (ctx.applicationContext ?: ctx).filesDir

    @Synchronized fun release() {
        generation.incrementAndGet()
        fusionEngine = null
        // 融合引擎连同它那份词表一起放掉，联想那边不能还握着旧词表切词。
        PersonalAssociationBooster.clearWordJudge()
    }

    /**
     * 键盘收起后释放：除了 [release] 放掉的融合引擎，连学习缓存（盘上那份解读出来的 ngram）一起断引用。
     * 只放内存，不删不改文件；下次 initialize / learningCache 会重新读盘重建。
     */
    @Synchronized fun releaseMemory() {
        generation.incrementAndGet()
        fusionEngine = null
        learningCache = null
        PersonalAssociationBooster.clearWordJudge()
    }

}
