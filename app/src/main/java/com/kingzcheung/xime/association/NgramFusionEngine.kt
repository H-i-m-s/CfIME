package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NgramFusionEngine(private val context: Context, private val userNgramCache: UserNgramCache = UserNgramCache(context)) {
    companion object {
        private const val TAG = "NgramFusionEngine"
        private const val DEFAULT_LAMBDA = 0.7f
        /** Mixture weights over probabilities: bundled n-gram table, personal data. */
        const val BASE_WEIGHT = 0.7f
        const val USER_WEIGHT = 0.15f
        /** Typed observations reach full weight after this many events on the same context. */
        const val USER_CONFIDENCE_EVENTS = 8f
        /** 复用 rime/t9_ngram.lm 的三元残差增益与 3–4 字整词二元补齐权重。 */
        const val TRIGRAM_RESIDUAL_WEIGHT = 0.042f
        const val WHOLE_WORD_BIGRAM_WEIGHT = 0.032f

        /**
         * 打包时 .gz 资源会被解压、去掉 .gz 后缀放进安装包（AssetManager 只认去掉后缀的名字），
         * 所以先按去掉后缀的名字读纯文本，找不到再按原名读 gzip。
         */
        internal fun openTextAsset(context: Context, name: String): java.io.Reader {
            val plain = name.removeSuffix(".gz")
            if (plain != name) {
                try {
                    return context.assets.open(plain).reader(Charsets.UTF_8)
                } catch (_: java.io.FileNotFoundException) {
                }
            }
            return java.util.zip.GZIPInputStream(context.assets.open(name)).reader(Charsets.UTF_8)
        }
    }
    
    private var lambda = DEFAULT_LAMBDA
    private var isInitialized = false
    private var baseModel: BaseAssociationModel? = null
    /** 整词后面常接什么（从内置词库生成）；安装包里没有这个文件时为 null，联想照旧只用联想表。 */
    private var wordTable: WordContinuationTable? = null
    /**
     * 成词判定：问它认不认识一个词、两字是不是词典里的两字词。学习词组接续（「明天开会」→ 讨论）要先切词，
     * 全靠它；默认是空实现，装上之前学习照旧只记字。
     */
    internal var learningLexicon = LearningLexicon()
        private set
    
    suspend fun initialize(): Boolean {
        if (isInitialized) return true
        // 「联想数据」这一项在预热里是一整块，实测一千上下，但它其实装了三样东西：
        // 用户自己的学习数据、随包的内置联想表、整词接续表。之前一直没分开量过，
        // 于是把全部时间都算在了学习数据头上。这三条计时就是用来拆开的，正式包开关关掉即不输出。
        val startAt = android.os.SystemClock.elapsedRealtime()
        val result = userNgramCache.initialize()
        val learningAt = android.os.SystemClock.elapsedRealtime()
        baseModel = withContext(Dispatchers.IO) {
            try {
                BaseAssociationModel.readAssets(context.assets)
            } catch (error: Exception) {
                Log.e(TAG, "Bundled association model failed to load", error)
                null
            }
        }
        val baseAt = android.os.SystemClock.elapsedRealtime()
        wordTable = withContext(Dispatchers.IO) {
            try {
                WordContinuationTable.readAssets(context.assets)
            } catch (error: Exception) {
                Log.e(TAG, "Word continuation table failed to load", error)
                null
            }
        }
        if (com.kingzcheung.xime.perf.PerfProbe.ENABLED) {
            val endAt = android.os.SystemClock.elapsedRealtime()
            Log.i("CYPERF", "联想数据拆分：学习数据 ${learningAt - startAt}ms，内置联想表 ${baseAt - learningAt}ms，整词接续 ${endAt - baseAt}ms，合计 ${endAt - startAt}ms")
        }
        // 成词判定要拿整词接续表和内置联想表的两字上下文当词库，所以放在两者之后；
        // 计时探针只量上面三段加载，不含这一块加载。
        learningLexicon = withContext(Dispatchers.IO) {
            LearningLexicon.load(context, wordTable, baseModel?.let { it::hasTwoCharacterContext })
        }
        isInitialized = result || baseModel != null
        // 个人联想取上文也走这套切词：装进去的是同一个判定，取上文与上屏学习切出来的词序列才不会两样。
        // 装配不读盘，词表在上面已经读完。只装在真正立起来、词表也确实有东西的引擎上：
        // 没装成时 AssociationManager 不会保存这个引擎，装上去等于让 booster 握着一份用不上的词表切词、
        // 还回收不掉；词表全空时 knows 恒为假，切词只会退化成全单字，那比按字取法更碎。
        if (isInitialized && learningLexicon.isUsable) {
            PersonalAssociationBooster.installWordJudge(learningLexicon::knows)
        } else {
            PersonalAssociationBooster.clearWordJudge()
        }
        return isInitialized
    }
    
    private fun openTextAsset(name: String): java.io.Reader = openTextAsset(context, name)

    private val typedWordLookup = ::knownWord
    private val lexicalPair = { word: String -> learningLexicon.inDictionary(word) }

    /** 把词交给成词判定，问它认不认识。 */
    private fun knownWord(word: String): Boolean = learningLexicon.knows(word)

    /**
     * 一次上屏的整段算不算一个词：词表可用时只认词表认得的（[typedWordLookup] 已经把词长限在 2～4 字，
     * 更长的整句必然认不出）；词表不可用时它认不出、也没有判别力，不额外限制，
     * 免得词表读不出来的环境把词对学习整个停掉。
     */
    private fun wholeWordAllowed(text: String): Boolean = !learningLexicon.isUsable || typedWordLookup(text)

    fun recordUserInput(text: String, preceding: String = "", previousCommit: String = "", wordContext: String = "") {
        userNgramCache.recordInput(text, preceding, previousCommit,
            TypedPhraseTable.withinCommit(text, typedWordLookup, lexicalPair), wordContext, wholeWordAllowed(text))
    }

    fun recordUserBoundary(prefix: String, committed: String) {
        userNgramCache.recordBoundary(prefix, committed)
    }
    
    /** [afterWholeWord]: see [BaseAssociationModel.predict]; only the corpus table depends on it. */
    fun fuseCandidates(
        context: String,
        afterWholeWord: Boolean = false,
    ): List<AssociationCandidate> {
        if (!isInitialized) return emptyList()
        
        // One scale: every source contributes a probability of the continuation given the
        // context, mixed with fixed weights. The corpus table leads; personal observations only
        // add a bounded share, so a rare long phrase cannot outrank 个/是/些 after 这 on its own.
        val allCandidates = mutableMapOf<String, Float>()
        baseModel?.predict(context, BaseAssociationModel.MAX_PER_CONTEXT, afterWholeWord)?.forEach {
            allCandidates[it.text] = BASE_WEIGHT * it.score
        }
        val baseCtxLen = baseModel?.contextLength(context) ?: 0
        // The corpus table knows the last one or two characters only. When the context ends with a longer
        // dictionary word (厄尔尼诺), what follows that whole word (现象) joins on the same scale.
        val whole = wordTable?.lookup(context)
        mergeWordContinuations(allCandidates, baseCtxLen, whole, BASE_WEIGHT)
        // 随包的产品语料里的整词搭配（智能→联想）：只在同样具体或更长的上文下补充，不用末尾两个字盖过完整词。
        // 它不是用户自己打的字，权重只有个人学习的一半（见 [DomainContinuations.merge]）。
        learningLexicon.domain?.merge(allCandidates, context, maxOf(baseCtxLen, whole?.contextLength ?: 0))
        // Imported personal corpora carry their own counts (0.4·share); typed observations are
        // shares over few events, so they earn weight gradually (n/USER_CONFIDENCE_EVENTS).
        userNgramCache.profileCandidates(context).forEach { candidate ->
            allCandidates[candidate.text] = (allCandidates[candidate.text] ?: 0f) + USER_WEIGHT * candidate.score / 0.4f
        }
        // 打字学到的词组接续（上文最后一个词后面接过的整词）：和学到的字同一个份额、同样按次数慢慢加权。
        val phrases = userNgramCache.phraseCandidates(context)
        val phraseConfidence = minOf(1f, phrases.observations / USER_CONFIDENCE_EVENTS)
        // 打完「明天」接「开会」，字的接续里也记了一次「天→开」：同一次打字，整词已经算了，这一份不再给单个「开」，
        // 否则单字「开」总排在「开会」前面。字自己多出来的（单独打过「开」）照常算。
        val explainedByWords = HashMap<String, Float>()
        phrases.words.forEach { (word, share) ->
            val score = USER_WEIGHT * phraseConfidence * share
            allCandidates[word] = (allCandidates[word] ?: 0f) + score
            val first = word.substring(0, word.offsetByCodePoints(0, 1))
            explainedByWords[first] = (explainedByWords[first] ?: 0f) + score
        }
        val userCandidates = userNgramCache.getUserCandidates(context, 10)
        val observations = userNgramCache.observationCount(context)
        val confidence = minOf(1f, observations / USER_CONFIDENCE_EVENTS)
        // 词组按「学校明天」预测，字却只按「明天」统计：扣掉已归入整词的首字，
        // 免得别处学过的「开会」以单字「开」抢占同一上文下的「放假」。这一份只扣分，不给整词加分。
        for ((first, count) in phrases.shorterInitialCounts) {
            val covered = USER_WEIGHT * (count.toFloat() / maxOf(observations.toFloat(), USER_CONFIDENCE_EVENTS))
            explainedByWords[first] = maxOf(covered, explainedByWords[first] ?: 0f)
        }
        val tailCjkLen = context.takeLastWhile { it in '\u4e00'..'\u9fff' }.length
        // 旧版本整句只学过字：两步记录可能来自不同句子，只能拿末尾两字去问最可能接哪个字，
        // 分一小部分给推出来的整词，最多抵半次真实选词，且从不覆盖已经真实选过的词对。
        val previous = context.takeLast(2).takeIf { userCandidates.isNotEmpty() && knownWord(it) }
        userCandidates.forEach { (word, userScore) ->
            // 整词上屏后，UserNgramCache 的单字预测若不在语料候选中则温和降权，避免半截字抢占整词位。
            val singleFactor = if (afterWholeWord && tailCjkLen >= 2 && word.length == 1 && word !in allCandidates) 0.55f else 1f
            // 词组接续里已经算过这一份的词不再重复加，字自己多出来的（单独打过）照常算。
            var score = USER_WEIGHT * confidence * userScore * singleFactor - (explainedByWords[word] ?: 0f)
            if (score > 0f && previous != null && word !in explainedByWords) {
                userNgramCache.likelySecond(previous, word)?.let { (second, share) ->
                    val pair = word + second
                    if (knownWord(pair)) {
                        // 两步计数可能来自不同句子。保留至少四分之三给首字，推断最多抵半次真实选词。
                        val inferred = minOf(score * share * .25f, USER_WEIGHT / USER_CONFIDENCE_EVENTS * .5f)
                        allCandidates[pair] = (allCandidates[pair] ?: 0f) + inferred
                        score -= inferred
                    }
                }
            }
            if (score > 0f) allCandidates[word] = (allCandidates[word] ?: 0f) + score
        }

        // 本机个人联想的加权：点过的、接着打过的、句内改对的词在这里提权，展示过却被换掉的降权。
        // 就地改 [allCandidates] 的分数，所以要在排序和取候选之前完成；无痕只停止学习，已学到的权重照常归一。
        val filesDir = (this.context.applicationContext ?: this.context).filesDir
        // 复用现成内存映射词组 Trigram 模型（rime/t9_ngram.lm）：
        // 1) 叠加「trigram(h2, h1, w) - bigram(h1, w)」纯三元残差，把 1–2 字眼界扩展到整句前两词；
        // 2) 对 3–4 字整词（baseModel 只看到末 1–2 字）补齐整词 bigram 提升。
        applyWordNgramRerank(filesDir, context, baseCtxLen, allCandidates)

        if (com.kingzcheung.xime.settings.SettingsPreferences.isSmartPredictionEnabled(this.context)) {
            runCatching {
                PersonalAssociationBooster.applyToCandidates(filesDir, context, allCandidates, afterWholeWord)
            }
        }

        return allCandidates.map { (word, score) ->
            AssociationCandidate(word, score)
        }.sortedByDescending { it.score }
    }

    private fun applyWordNgramRerank(
        filesDir: java.io.File,
        context: String,
        baseCtxLen: Int,
        candidates: MutableMap<String, Float>,
    ) {
        if (candidates.size < 2) return
        val lm = com.kingzcheung.xime.glide.ChineseGlideContext.model(filesDir) ?: return
        val cjkTail = context.takeLastWhile { it in '\u4e00'..'\u9fff' }.takeLast(12)
        if (cjkTail.length < 2) return
        val words = com.kingzcheung.xime.glide.ChineseSentenceGlideScorer.segmentWords(cjkTail, lm)
        if (words.isEmpty()) return
        val h1Word = words.last()
        val h1 = lm.id(h1Word)
        if (h1 < 0) return
        val h2Word = words.getOrNull(words.size - 2)
        val h2 = h2Word?.let(lm::id) ?: -1
        val needsWholeWordBoost = h1Word.length >= 3 && baseCtxLen < h1Word.length
        if (h2 < 0 && !needsWholeWordBoost) return

        for (entry in candidates.entries) {
            val word = entry.key
            val wid = lm.id(word)
            if (wid < 0) continue
            var delta = 0f
            if (h2 >= 0) {
                // 仅对模型显式命中的三元计算残差，避免未命中三元时用共享回退常量相对压低 OOV 候选。
                val tri = lm.explicitTrigramOrNull(h2, h1, wid)
                if (tri != null) {
                    val residual = (tri - lm.bigram(h1, wid)).coerceIn(-1.5, 4.0)
                    delta += (residual * TRIGRAM_RESIDUAL_WEIGHT).toFloat()
                }
            }
            if (needsWholeWordBoost) {
                val bi = lm.explicitBigramOrNull(h1, wid)
                if (bi != null) {
                    val wholeLift = (bi - lm.unigram(wid)).coerceIn(-1.0, 5.0)
                    delta += (wholeLift * WHOLE_WORD_BIGRAM_WEIGHT).toFloat()
                }
            }
            if (delta != 0f) {
                entry.setValue((entry.value + delta).coerceAtLeast(0.0001f))
            }
        }
    }
    
    suspend fun saveCache() {
        userNgramCache.save()
    }
    
    fun clearCache() {
        userNgramCache.clear()
    }
    
    fun getCacheSize(): Int = userNgramCache.getCacheSize()
    fun learningData(): PersonalLearningData = userNgramCache.snapshot()
    suspend fun importLearningData(data: PersonalLearningData, merge: Boolean = false) = userNgramCache.importData(data, merge)
    
    fun isInitialized(): Boolean = isInitialized

    /** 已经读进来的整词接续表（导入文字切词也用它，不再读一遍）。 */
    internal fun wordTable(): WordContinuationTable? = wordTable
}
