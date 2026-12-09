package com.kingzcheung.xime.association

import java.io.File
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * 全输入模式通用的本机联想自递进重排器（严格保存在 [filesDir]，不上传网络）：
 * 1. 按词级上文（末尾 1～3 个词，取法见 [wordContexts]）记录正反馈，包括点选联想、整句连续提交与「局部改错」改对的新词；
 * 2. 对明确负反馈施压降权：忽略首选直接重打、选了联想又立即退格删除、「局部改错」被替换掉的原错词；
 * 3. 在 [NgramFusionEngine.fuseCandidates] 出口联合重排，并可直接把高置信个人接续顶入候选。
 * 4. 长按联想词选「不再推荐」时另记一张屏蔽表：用户否掉的是「上文 → 词」这个搭配而不是词本身，
 *   所以和另两张表一样按上文建索引，命中即在排序时重扣分数，只扣不删（内置语料表的词删不掉）。
 */
object PersonalAssociationBooster {
    private const val BOOSTS_FILE = "personal_assoc_boosts.tsv"
    private const val PENALTIES_FILE = "personal_assoc_penalties.tsv"
    private const val BLOCKS_FILE = "personal_assoc_blocks.tsv"
    /** 一次性清理「整段当词」记录的标记：和三个表放在同一个目录，写过之后装载不再扫。 */
    private const val LONG_WORD_PRUNE_MARKER = "personal_assoc_long_words_pruned"
    private const val MAX_BOOSTS = 4000
    private const val MAX_PENALTIES = 1500
    private const val MAX_BLOCKS = 1500
    private const val UNDO_WINDOW_MS = 10_000L
    /** 按词取上文时先截取的汉字数：够切出三个词，又不至于把整句都送进切词。 */
    private const val WORD_CONTEXT_CHARS = 12
    /** 按词取上文时最多回看的词数，对应写入与查询的那三条上文。 */
    private const val CONTEXT_WORDS = 3
    /** 没有模型时降级到按字取法，回看的汉字数。 */
    private const val CHAR_CONTEXT_CHARS = 4

    /** 单个词从个人联想得到的加权上限，压住个人词对公共语料的挤压。 */
    private const val MAX_PERSONAL_BOOST = 0.52f
    /** 单个词从个人联想承受的降权上限。 */
    private const val MAX_PERSONAL_PENALTY = 0.55f
    /** 单个词从屏蔽承受的扣减上限：同一个搭配被反复屏蔽时分数累加，到这里封住。 */
    private const val MAX_BLOCK_PENALTY = 2.4f
    /**
     * 屏蔽扣减的倍率。普通惩罚是 ×1.15、封顶 0.55，一次屏蔽必须压过「基础分 + 个人加成上限 0.52」
     * 这一档才能把词沉到候选末尾，所以取 ×15。按当前的上文阶梯和一条新记录算：
     * 四字上文扣 1.7 上下（远超 0.55），三字 1.3，两字 0.87，单字只有 0.3——比一次普通惩罚的封顶还轻，
     * 误点不会连累别的说法，用户真正否掉的搭配才被压到底。
     */
    private const val BLOCK_PENALTY_SCALE = 15.0f
    /** 屏蔽淡掉的残余强度下限：低于它的记录在装载时丢掉（误触的屏蔽自己消失）。 */
    private const val MIN_BLOCK_STRENGTH = 0.03f
    /** 新词注入候选池所需的最低净得分。 */
    private const val MIN_INJECT_NET_SCORE = 0.04f
    /** 保鲜窗长度：最近一天内打过的搭配额外轻微保鲜。 */
    private const val FRESHNESS_WINDOW_HOURS = 24.0
    /** 保鲜项强度。 */
    private const val FRESHNESS_WEIGHT = 0.12
    /** 时间衰减半衰期，以天为单位。 */
    private const val HALF_LIFE_DAYS = 45.0

    data class Entry(
        val ctx: String,
        val word: String,
        var score: Float,
        var count: Int,
        var lastUsedMs: Long,
    )

    data class Stats(
        val boostCount: Int,
        val penaltyCount: Int,
        val totalEvents: Int,
    )

    /**
     * 设置页「不再推荐的搭配」用的一条记录。
     * [strength] 是落盘分数按 [writeHalfLifeDecay] 折算到当前时刻的残余强度，不是原始分数：
     * 排序扣分时乘的也是同一个系数，所以数字变小就等于这条越来越不管用。
     */
    data class BlockedPair(
        val ctx: String,
        val word: String,
        val strength: Float,
        val lastUsedMs: Long,
    )

    private data class RecentPick(
        val sessionId: Long,
        val context: String,
        val word: String,
        val timestampMs: Long,
    )

    @Volatile private var loadedDir: String? = null
    private val boosts = LinkedHashMap<String, Entry>()
    private val penalties = LinkedHashMap<String, Entry>()
    private val blocks = LinkedHashMap<String, Entry>()
    private val boostsByCtx = HashMap<String, ArrayList<Entry>>()
    private val penaltiesByCtx = HashMap<String, ArrayList<Entry>>()
    private val blocksByCtx = HashMap<String, ArrayList<Entry>>()
    @Volatile private var recentPick: RecentPick? = null
    /**
     * 取上文切词用的成词判定，由 [NgramFusionEngine.initialize] 在词表读完之后装上（[LearningLexicon.knows]），
     * 和上屏学习用的是同一个判定、同一套切法。为空表示此刻没有词表可用，[wordContexts] 退回按字取法。
     */
    @Volatile private var wordJudge: ((String) -> Boolean)? = null

    @Synchronized
    fun ensureLoaded(dir: File) {
        val path = dir.absolutePath
        if (loadedDir == path) return
        loadedDir = path
        boosts.clear()
        penalties.clear()
        blocks.clear()
        boostsByCtx.clear()
        penaltiesByCtx.clear()
        blocksByCtx.clear()
        loadEntries(File(dir, BOOSTS_FILE), boosts, boostsByCtx, filterSingleCharLongWord = true)
        loadEntries(File(dir, PENALTIES_FILE), penalties, penaltiesByCtx, filterSingleCharLongWord = false)
        loadEntries(File(dir, BLOCKS_FILE), blocks, blocksByCtx, filterSingleCharLongWord = true)
        // 读一次就按当时的时刻算一次残余强度：长期没再触发的屏蔽在这里丢掉，误触会自己消失。
        if (pruneBlocksLocked(System.currentTimeMillis())) saveEntries(File(dir, BLOCKS_FILE), blocks)
        // 旧规则留下的「整段当词」记录清一次，标记写下之后不再扫。
        pruneLongWordsLocked(dir)
    }

    /**
     * 让一次性清理重新跑一遍：恢复进来的数据按当前规则应当重清一遍。
     * 除了删标记，还把已装载目录置空——只删标记的话，表已经在内存里时装载会提前返回，
     * 清理就被押在键盘收起那个时序上；置空之后下一次装载一定重新读盘。三张表每次改动都即写即落盘，
     * 内存与盘一致，这里丢掉内存不会丢数据。于是恢复后的第一份数据是「读进来 → 删掉超长词 → 落盘」之后的，
     * 用户看到的就是清理过的。
     */
    @Synchronized
    fun invalidateLongWordPrune(dir: File) {
        File(dir, LONG_WORD_PRUNE_MARKER).delete()
        loadedDir = null
    }

    /** 装上取上文切词用的成词判定。词表换了要重新装，不再可用时用 [clearWordJudge]。 */
    @Synchronized
    fun installWordJudge(judge: (String) -> Boolean) {
        wordJudge = judge
    }

    /** 词表随融合引擎一起放掉时清掉判定，免得这里还握着一份已经作废的词表。 */
    @Synchronized
    fun clearWordJudge() {
        wordJudge = null
    }

    /**
     * 键盘收起后释放：清空联想加分/降分/屏蔽的三张表、按上下文建的索引和切词判定，下次 ensureLoaded 重新读盘、
     * 下次融合引擎初始化重新装判定。只放内存，不删文件、不改磁盘。
     */
    @Synchronized
    fun releaseMemory() {
        loadedDir = null
        wordJudge = null
        boosts.clear()
        penalties.clear()
        blocks.clear()
        boostsByCtx.clear()
        penaltiesByCtx.clear()
        blocksByCtx.clear()
        recentPick = null
    }

    @Synchronized
    fun stats(dir: File): Stats {
        ensureLoaded(dir)
        val events = boosts.values.sumOf { it.count } + penalties.values.sumOf { it.count }
        return Stats(boosts.size, penalties.size, events)
    }

    @Synchronized
    fun clear(dir: File) {
        loadedDir = dir.absolutePath
        boosts.clear()
        penalties.clear()
        blocks.clear()
        boostsByCtx.clear()
        penaltiesByCtx.clear()
        blocksByCtx.clear()
        recentPick = null
        File(dir, BOOSTS_FILE).delete()
        File(dir, PENALTIES_FILE).delete()
        File(dir, BLOCKS_FILE).delete()
    }

    @Synchronized
    fun recordContinuation(dir: File, contextText: String, nextWord: String, weight: Float = 1.0f) {
        ensureLoaded(dir)
        val cleanWord = cleanChineseWord(nextWord)
        if (cleanWord.isEmpty() || weight <= 0f) return
        // 一次上屏的整段只有词表认得它时才当一个词记：认不出就不写，连惩罚表也不动。
        // 判定为空表示没有词表（或引擎已放掉），此时照旧记，免得词表读不出来的环境把这条学习整个停掉。
        if (wordJudge?.invoke(cleanWord) == false) return
        val contexts = wordContexts(contextText)
        if (contexts.isEmpty()) return
        val now = System.currentTimeMillis()
        var boostChanged = false
        var penaltyChanged = false
        for (ctx in contexts) {
            boostChanged = addBoostLocked(ctx, cleanWord, weight, now) || boostChanged
            penaltyChanged = decayPenaltyLocked(ctx, cleanWord, 0.5f) || penaltyChanged
        }
        if (boostChanged) saveEntries(File(dir, BOOSTS_FILE), boosts)
        if (penaltyChanged) saveEntries(File(dir, PENALTIES_FILE), penalties)
    }

    @Synchronized
    fun recordSelection(
        dir: File,
        sessionId: Long,
        contextText: String,
        pickedWord: String,
        shownWords: List<String>,
    ) {
        ensureLoaded(dir)
        val cleanWord = cleanChineseWord(pickedWord)
        if (cleanWord.isEmpty()) return
        val contexts = wordContexts(contextText)
        if (contexts.isEmpty()) return
        val now = System.currentTimeMillis()
        val pickedRank = shownWords.indexOf(pickedWord)
        val positiveWeight = if (pickedRank > 0) 2.2f else 1.4f
        var boostChanged = false
        var penaltyChanged = false
        for (ctx in contexts) {
            boostChanged = addBoostLocked(ctx, cleanWord, positiveWeight, now) || boostChanged
            penaltyChanged = decayPenaltyLocked(ctx, cleanWord, 0.4f) || penaltyChanged
            if (pickedRank > 0) {
                val skippedTop = cleanChineseWord(shownWords.firstOrNull().orEmpty())
                if (skippedTop.isNotEmpty() && skippedTop != cleanWord) {
                    penaltyChanged = addPenaltyLocked(ctx, skippedTop, 0.45f, now) || penaltyChanged
                }
            }
        }
        recentPick = RecentPick(sessionId, contextText, cleanWord, now)
        if (boostChanged) saveEntries(File(dir, BOOSTS_FILE), boosts)
        if (penaltyChanged) saveEntries(File(dir, PENALTIES_FILE), penalties)
    }

    @Synchronized
    fun onShownAndCommittedOther(
        dir: File,
        shownContext: String,
        shownWords: List<String>,
        committedWord: String,
    ) {
        ensureLoaded(dir)
        val actual = cleanChineseWord(committedWord)
        if (actual.isEmpty()) return
        val contexts = wordContexts(shownContext)
        if (contexts.isEmpty()) return
        val now = System.currentTimeMillis()
        val topShown = shownWords.asSequence()
            .map(::cleanChineseWord)
            .filter { it.isNotEmpty() && it != actual }
            .distinct()
            .take(2)
            .toList()
        var boostChanged = false
        var penaltyChanged = false
        for (ctx in contexts) {
            boostChanged = addBoostLocked(ctx, actual, 1.3f, now) || boostChanged
            for (ignored in topShown) {
                if (ignored !in actual) {
                    penaltyChanged = addPenaltyLocked(ctx, ignored, 0.28f, now) || penaltyChanged
                }
            }
        }
        if (boostChanged) saveEntries(File(dir, BOOSTS_FILE), boosts)
        if (penaltyChanged) saveEntries(File(dir, PENALTIES_FILE), penalties)
    }

    @Synchronized
    fun noteAssociationUndone(dir: File, sessionId: Long, deletedChar: String? = null) {
        ensureLoaded(dir)
        val pick = recentPick ?: return
        if (pick.sessionId != sessionId) return
        val now = System.currentTimeMillis()
        if (now - pick.timestampMs > UNDO_WINDOW_MS) {
            recentPick = null
            return
        }
        // 核对即将删除的字符确实属于刚点选的联想词末尾，避免用户移动光标删别处文字误罚上次联想。
        if (!deletedChar.isNullOrEmpty() && !pick.word.endsWith(deletedChar)) {
            return
        }
        recentPick = null
        val contexts = wordContexts(pick.context)
        if (contexts.isEmpty()) return
        var penaltyChanged = false
        for (ctx in contexts) {
            penaltyChanged = addPenaltyLocked(ctx, pick.word, 1.8f, now) || penaltyChanged
        }
        if (penaltyChanged) saveEntries(File(dir, PENALTIES_FILE), penalties)
    }

    /**
     * 直接复用「局部改错」信号：把原错词在该上文下强力降权，把改对的新词强力提权。
     * 不顺带提权紧接其后的未修改后缀，避免多步句内改错时把尚未改完的错别字也写进正强化。
     */
    @Synchronized
    fun onSentenceEditCorrection(
        dir: File,
        leftContext: String,
        sentenceBefore: String,
        start: Int,
        end: Int,
        badWord: String,
        goodWord: String,
        @Suppress("UNUSED_PARAMETER") sentenceAfter: String,
    ) {
        ensureLoaded(dir)
        val prefix = leftContext + sentenceBefore.take(start.coerceIn(0, sentenceBefore.length))
        val cleanBad = cleanChineseWord(badWord)
        val cleanGood = cleanChineseWord(goodWord)
        if (cleanGood.isEmpty() && cleanBad.isEmpty()) return

        val now = System.currentTimeMillis()
        var boostChanged = false
        var penaltyChanged = false
        val editContexts = wordContexts(prefix)
        for (ctx in editContexts) {
            if (cleanBad.isNotEmpty() && cleanBad != cleanGood) {
                penaltyChanged = addPenaltyLocked(ctx, cleanBad, 2.0f, now) || penaltyChanged
            }
            if (cleanGood.isNotEmpty()) {
                boostChanged = addBoostLocked(ctx, cleanGood, 2.8f, now) || boostChanged
                penaltyChanged = decayPenaltyLocked(ctx, cleanGood, 0.25f) || penaltyChanged
            }
        }
        if (boostChanged) saveEntries(File(dir, BOOSTS_FILE), boosts)
        if (penaltyChanged) saveEntries(File(dir, PENALTIES_FILE), penalties)
    }

    /** 统一忘词入口：移除个人联想正负反馈与屏蔽中指向该词的条目，避免长按忘词后从联想复活。 */
    @Synchronized
    fun forgetWord(dir: File, word: String): Boolean {
        val target = cleanChineseWord(word)
        if (target.isEmpty()) return false
        ensureLoaded(dir)
        var boostRemoved = false
        val bIter = boosts.entries.iterator()
        while (bIter.hasNext()) {
            val entry = bIter.next().value
            if (entry.word == target) {
                bIter.remove()
                removeFromIndexLocked(boostsByCtx, entry)
                boostRemoved = true
            }
        }
        var penaltyRemoved = false
        val pIter = penalties.entries.iterator()
        while (pIter.hasNext()) {
            val entry = pIter.next().value
            if (entry.word == target) {
                pIter.remove()
                removeFromIndexLocked(penaltiesByCtx, entry)
                penaltyRemoved = true
            }
        }
        // 屏蔽也一并摘掉：长按「忘记」是把这个词的学习记录清干净，留着屏蔽它会一直沉底，看着像没删掉。
        var blockRemoved = false
        val kIter = blocks.entries.iterator()
        while (kIter.hasNext()) {
            val entry = kIter.next().value
            if (entry.word == target) {
                kIter.remove()
                removeFromIndexLocked(blocksByCtx, entry)
                blockRemoved = true
            }
        }
        if (boostRemoved) saveEntries(File(dir, BOOSTS_FILE), boosts)
        if (penaltyRemoved) saveEntries(File(dir, PENALTIES_FILE), penalties)
        if (blockRemoved) saveEntries(File(dir, BLOCKS_FILE), blocks)
        return boostRemoved || penaltyRemoved || blockRemoved
    }

    /**
     * 用户长按联想词选了「不再推荐」：把「完整上文 → 词」这个搭配写进屏蔽表，一次写多条。
     * 上文按词取（见 [wordContexts]）：末尾 1、2、3 个词各一条，词不够时有几个词写几条；
     * 唯一一条上文只有一个字时只写这一条记录——那是唯一能写的，不写就完全屏蔽不了。
     * 每条记录的权重用文件里同一套上下文阶梯（按拼接后的字数算）；排序时还会再乘一次同一个阶梯，长短上文的压强差得开。
     * 写入时同步建索引（见 [addBlockLocked]），同一个上文的下一次联想立刻就能查到这条屏蔽。
     * 返回是否真的写了记录：上文没有汉字尾、或词里不全是汉字时一条都不写。
     */
    @Synchronized
    fun blockPair(dir: File, contextText: String, word: String): Boolean {
        if (!isPureChineseWord(word)) return false
        val contexts = wordContexts(contextText)
        if (contexts.isEmpty()) return false
        ensureLoaded(dir)
        val now = System.currentTimeMillis()
        var changed = false
        for (ctx in contexts) {
            // 单字上文最通用：哪怕按词取，切不成词的单字（如「天」）仍会自成一条，而用户否掉的是「明天 → 开会」，
            // 不该连带压掉句尾同字的别处说法，所以完整上文多于一个词时不写这一条；只有一个词时才只能靠它。
            if (ctx.length == 1 && contexts.size > 1) continue
            // 单字记录也只压短词，与加成表同一道门槛：免得它把长短语到处压死。
            if (!allowsAssociationWord(ctx.length, word.length)) continue
            changed = addBlockLocked(ctx, word, contextWeight(ctx.length), now) || changed
        }
        if (changed) saveEntries(File(dir, BLOCKS_FILE), blocks)
        return changed
    }

    /** 撤销用：把这个词在所有上文下的屏蔽记录全部删掉。返回是否删到了东西。 */
    @Synchronized
    fun clearBlockedWord(dir: File, word: String): Boolean {
        if (!isPureChineseWord(word)) return false
        ensureLoaded(dir)
        var removed = false
        val iter = blocks.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next().value
            if (entry.word == word) {
                iter.remove()
                removeFromIndexLocked(blocksByCtx, entry)
                removed = true
            }
        }
        if (removed) saveEntries(File(dir, BLOCKS_FILE), blocks)
        return removed
    }

    /**
     * 设置页用：列出当前所有屏蔽记录，按残余强度从高到低排。
     * 读盘走 [ensureLoaded]，和打字路径共用同一份内存、同一份文件：这里不重新解析 TSV，
     * 装载时该丢的（低于 [MIN_BLOCK_STRENGTH] 的、单字上文配长词的）已经丢过了，列出来的就是还在生效的。
     * 强度按 [writeHalfLifeDecay] 换算到当前时刻，和排序扣分用的是同一个衰减——界面上的数字与实际的压迫程度一致。
     */
    @Synchronized
    fun blockedPairs(dir: File): List<BlockedPair> {
        ensureLoaded(dir)
        val now = System.currentTimeMillis()
        return blocks.values
            .map { BlockedPair(it.ctx, it.word, it.score * writeHalfLifeDecay(it.lastUsedMs, now), it.lastUsedMs) }
            .sortedWith(compareByDescending<BlockedPair> { it.strength }.thenByDescending { it.lastUsedMs })
    }

    /**
     * 设置页撤销一条屏蔽：只删「这个上文 → 这个词」这一条，同一个词在别的上文下的记录留着——
     * 用户否掉的本来就是具体搭配，撤销也得按同一种粒度。
     * 和 [clearBlockedWord] 不是一回事（那个按词删、不管上文），所以不复用，另写一条。
     * 返回是否真的删到了东西：界面上要据此判断删的是不是一条已经淡掉、别处先删掉的记录。
     */
    @Synchronized
    fun removeBlockedPair(dir: File, ctx: String, word: String): Boolean {
        ensureLoaded(dir)
        val entry = blocks.remove("$ctx\t$word") ?: return false
        removeFromIndexLocked(blocksByCtx, entry)
        saveEntries(File(dir, BLOCKS_FILE), blocks)
        return true
    }

    /**
     * 这条搭配能不能「不再推荐」：能时返回弹窗要写的上文，不能时返回 null。
     * 取的是 [wordContexts] 里最长的那条——写进屏蔽表的键就是它，弹窗上写的必须与实际生效的对得上，
     * 否则用户看到的和真正压下去的是两回事；没有词表时它就是按字取法里四字那条，与降级路径的写入一致。
     * 不读盘、不读联想表：切词只用已经装好的判定。
     * [allowsAssociationWord] 挡掉的搭配在 [blockPair] 里一条都写不进去，这里同样返回 null：弹窗不给写不进去的搭配。
     */
    fun blockableContext(contextText: String, word: String): String? {
        if (!isPureChineseWord(word)) return null
        val longest = wordContexts(contextText).firstOrNull() ?: return null
        return longest.takeIf { allowsAssociationWord(it.length, word.length) }
    }

    /**
     * 将本机个人联想权重叠加到 [NgramFusionEngine.fuseCandidates] 的概率分中。
     * - 改四层累加为「最长匹配主导 + 浅层微弱确认」并封顶，防止 1+2+3+4 字重复堆叠压死公共语料；
     * - 引入时间衰减（24 小时内轻微保鲜，45 天半衰期平滑回落），贴合当下聊天语境；
     * - [afterWholeWord] 为真且上文 ≥2 字时，1 字上下文降权且不凭空注入新词，防止「今天→气」类错拼；
     * - 屏蔽（用户长按「不再推荐」）和惩罚一样先汇总再统一扣减，但扣得更重、放在最后扣，只扣不删。
     */
    @Synchronized
    fun applyToCandidates(
        dir: File,
        contextText: String,
        baseCandidates: MutableMap<String, Float>,
        afterWholeWord: Boolean = false,
    ) {
        ensureLoaded(dir)
        if (boosts.isEmpty() && penalties.isEmpty() && blocks.isEmpty()) return
        val contexts = wordContexts(contextText)
        if (contexts.isEmpty()) return
        val hasMultiCharTail = contexts.first().length >= 2
        val now = System.currentTimeMillis()

        val bestBoost = HashMap<String, Float>()
        val secondBoost = HashMap<String, Float>()
        val allowInject = HashSet<String>()
        val bestPenalty = HashMap<String, Float>()
        val bestBlock = HashMap<String, Float>()

        for (ctx in contexts) {
            val singleAfterWhole = afterWholeWord && hasMultiCharTail && ctx.length == 1
            val weight = if (singleAfterWhole) 0.04f else contextWeight(ctx.length)
            boostsByCtx[ctx]?.forEach { entry ->
                if (!allowsAssociationWord(ctx.length, entry.word.length)) return@forEach
                val factor = recencyFactor(entry.lastUsedMs, now)
                val bonus = weight * ln(1.0 + entry.score).toFloat() * factor
                val prevBest = bestBoost[entry.word] ?: 0f
                if (bonus > prevBest) {
                    if (prevBest > 0f) secondBoost[entry.word] = max(secondBoost[entry.word] ?: 0f, prevBest)
                    bestBoost[entry.word] = bonus
                } else if (bonus > (secondBoost[entry.word] ?: 0f)) {
                    secondBoost[entry.word] = bonus
                }
                // 新词注入门槛按衰减后的有效证据判断，避免久远低频词持续挤占候选。
                if (!singleAfterWhole && entry.score * factor >= 1.25f) {
                    allowInject.add(entry.word)
                }
            }
            // 先汇总全部上下文的负反馈（不提前过滤 baseCandidates），确保新注入的个人词同样受负反馈约束。
            penaltiesByCtx[ctx]?.forEach { entry ->
                val penalty = weight * 1.15f * ln(1.0 + entry.score).toFloat() * recencyFactor(entry.lastUsedMs, now)
                val prev = bestPenalty[entry.word] ?: 0f
                if (penalty > prev) bestPenalty[entry.word] = penalty
            }
            // 屏蔽也是负反馈，同样先汇总全部上文、统一到最后扣：同一个词命中几条只取最重的那一条。
            blocksByCtx[ctx]?.forEach { entry ->
                val deduction = min(MAX_BLOCK_PENALTY,
                    weight * BLOCK_PENALTY_SCALE * ln(1.0 + entry.score).toFloat() * recencyFactor(entry.lastUsedMs, now))
                val prev = bestBlock[entry.word] ?: 0f
                if (deduction > prev) bestBlock[entry.word] = deduction
            }
        }

        for ((word, topBonus) in bestBoost) {
            val combined = min(MAX_PERSONAL_BOOST, topBonus + (secondBoost[word] ?: 0f) * 0.15f)
            val pen = min(MAX_PERSONAL_PENALTY, bestPenalty[word] ?: 0f)
            val existing = baseCandidates[word]
            if (existing != null) {
                baseCandidates[word] = (existing + combined - pen).coerceAtLeast(0.0001f)
            } else if (word in allowInject) {
                val injectedNet = combined * 0.90f - pen
                if (injectedNet >= MIN_INJECT_NET_SCORE) {
                    baseCandidates[word] = injectedNet
                }
            }
        }
        for ((word, pen) in bestPenalty) {
            if (word in bestBoost) continue
            val existing = baseCandidates[word] ?: continue
            baseCandidates[word] = (existing - min(MAX_PERSONAL_PENALTY, pen)).coerceAtLeast(0.0001f)
        }
        // 屏蔽放到最后扣，且不受这个词有没有加成影响：命中屏蔽的词前面拿了多少分都要沉下去。
        // 只扣分不删词：内置语料表的词删不掉，扣到接近零它就排到列表末尾，和惩罚是同一种做法；
        // 下游只按分数降序排列、再取前若干条，没有把低分项丢掉的分支（除非候选本来就不够多），不用另外处理。
        for ((word, cut) in bestBlock) {
            val existing = baseCandidates[word] ?: continue
            baseCandidates[word] = (existing - cut).coerceAtLeast(0.0001f)
        }
    }

    @Synchronized
    fun reportLines(dir: File, limit: Int = 10): Pair<List<String>, List<String>> {
        ensureLoaded(dir)
        val topBoosts = boosts.values
            .sortedWith(compareByDescending<Entry> { it.score }.thenByDescending { it.lastUsedMs })
            .take(limit)
            .map { "${it.ctx} → ${it.word}（+${"%.1f".format(it.score)} / ${it.count}次）" }
        val topPenalties = penalties.values
            .sortedWith(compareByDescending<Entry> { it.score }.thenByDescending { it.lastUsedMs })
            .take(limit)
            .map { "${it.ctx} ✕ ${it.word}（-${"%.1f".format(it.score)} / ${it.count}次）" }
        return topBoosts to topPenalties
    }

    private fun contextWeight(len: Int): Float = when (len) {
        1 -> 0.14f
        2 -> 0.24f
        3 -> 0.30f
        else -> 0.35f
    }

    /**
     * 按词取上文：把光标前末尾 [WORD_CONTEXT_CHARS] 个汉字交给 [PersonalLearningData.segmentWords] 切词，
     * 成词判定由 [installWordJudge] 装进来（与上屏学习同一份词表、同一套动态规划切法），
     * 再从尾部往前取 1、2、3 个词拼成三条上文，顺序与按字取法一致：长 → 短，
     * [applyToCandidates] 与 [blockableContext] 都依赖首条最长。
     *
     * 为什么按词：「天」这种单字上文会同时命中「今天」「明天」「昨天」「聊天」，否掉一处会牵连别处；
     * 按词之后「明天」自成一条、「今天」是另一条，牵连范围正好就是这个词。而四字以上要求逐字相同的旧取法
     * 又让「明天开会」与「明儿开会」对不上，按词取能把后者归到同一档前文。
     * 词长就是拼接后的字数，权重仍走 [contextWeight] 那套阶梯，所以「明天」这条两字上文的压强与从前一样，
     * 变的只是它不再额外产生「天」那条单字记录。
     *
     * 没有词表（判定还没装上、或装的时候词表读不出来）时退回 [charContexts] 的按字取法：
     * 返回空等于把整个个人反馈层关掉，那比粒度粗是严重得多的退化。
     *
     * 表里已有的记录是按字写的上文，切到按词之后查询键换了一套，旧记录不再匹配。这里不做迁移、不做格式转换：
     * 它们会随半衰期淡掉、再被装载与容量清理规则丢掉，失效是预期行为，不要再为「救回」旧键另写一套兼容取法。
     */
    private fun wordContexts(contextText: String): List<String> {
        val tail = contextText.takeLastWhile(::isCjk).takeLast(WORD_CONTEXT_CHARS)
        if (tail.isEmpty()) return emptyList()
        val judge = wordJudge ?: return charContexts(contextText)
        val words = PersonalLearningData.segmentWords(tail, WordContinuationTable.MAX_CONTEXT_LENGTH, judge)
        return (min(CONTEXT_WORDS, words.size) downTo 1).map { n ->
            words.subList(words.size - n, words.size).joinToString("")
        }
    }

    /** 降级用的按字取法，也是这条路径上唯一的按字实现：末尾最多 [CHAR_CONTEXT_CHARS] 个汉字，从长到短各取一条后缀。 */
    private fun charContexts(contextText: String): List<String> {
        val tail = contextText.takeLastWhile { isCjk(it) }.takeLast(CHAR_CONTEXT_CHARS)
        if (tail.isEmpty()) return emptyList()
        return (tail.length downTo 1).map { len -> tail.substring(tail.length - len) }
    }

    private fun cleanChineseWord(text: String): String =
        text.trim().filter(::isCjk).take(12)

    /** 词里全是汉字才谈得上屏蔽：英文补全词、带标点的短语、数字短语都不写。 */
    private fun isPureChineseWord(word: String): Boolean =
        word.isNotEmpty() && word.length <= 12 && word.all(::isCjk)

    private fun isCjk(c: Char): Boolean = c in '\u4e00'..'\u9fff'

    /** 单字上文只允许 ≤4 字的常见词组，2 字以上长上文才允许记录/提权长短语，避免一次性长句污染高频单字。 */
    internal fun allowsAssociationWord(ctxLen: Int, wordLen: Int): Boolean =
        ctxLen >= 2 || wordLen <= 4

    /**
     * 读取侧时间衰减：最近 24 小时内轻微保鲜，之后按 45 天半衰期回落，下限保留一半长期记忆。
     * 久远高分不再与昨天刚打过的搭配同权。
     */
    private fun recencyFactor(lastUsedMs: Long, nowMs: Long): Float {
        if (lastUsedMs <= 0L) return 0.85f
        val ageDays = (nowMs - lastUsedMs).coerceAtLeast(0L) / 86_400_000.0
        // 连续平滑衰减：保留 0.5 长期记忆底线，超出部分严格按半衰期回落，叠加保鲜窗内的平滑项消除满 1 天断崖。
        val halfLife = 0.5 + 0.5 * Math.pow(2.0, -ageDays / HALF_LIFE_DAYS)
        val freshness = FRESHNESS_WEIGHT * Math.pow(2.0, -(ageDays * 24.0) / FRESHNESS_WINDOW_HOURS)
        return (halfLife + freshness).toFloat()
    }

    /** 写入新证据前先按已过天数对旧分数做半衰期折减，避免久远高分因偶然一次点击全额回血。 */
    private fun writeHalfLifeDecay(lastUsedMs: Long, nowMs: Long): Float {
        if (lastUsedMs <= 0L || nowMs <= lastUsedMs) return 1f
        val ageDays = (nowMs - lastUsedMs) / 86_400_000.0
        return Math.pow(2.0, -ageDays / HALF_LIFE_DAYS).toFloat().coerceIn(0.05f, 1f)
    }

    private fun addBoostLocked(ctx: String, word: String, delta: Float, now: Long): Boolean {
        if (!allowsAssociationWord(ctx.length, word.length)) return false
        val k = "$ctx\t$word"
        val cur = boosts[k]
        if (cur != null) {
            val decayed = cur.score * writeHalfLifeDecay(cur.lastUsedMs, now)
            cur.score = min(40f, decayed + delta)
            cur.count += 1
            cur.lastUsedMs = now
        } else {
            val e = Entry(ctx, word, delta, 1, now)
            boosts[k] = e
            boostsByCtx.getOrPut(ctx) { ArrayList(4) }.add(e)
            trimMapLocked(boosts, boostsByCtx, MAX_BOOSTS)
        }
        return true
    }

    private fun addPenaltyLocked(ctx: String, word: String, delta: Float, now: Long): Boolean {
        val k = "$ctx\t$word"
        val cur = penalties[k]
        if (cur != null) {
            val decayed = cur.score * writeHalfLifeDecay(cur.lastUsedMs, now)
            cur.score = min(30f, decayed + delta)
            cur.count += 1
            cur.lastUsedMs = now
        } else {
            val e = Entry(ctx, word, delta, 1, now)
            penalties[k] = e
            penaltiesByCtx.getOrPut(ctx) { ArrayList(4) }.add(e)
            trimMapLocked(penalties, penaltiesByCtx, MAX_PENALTIES)
        }
        return true
    }

    /**
     * 写一条屏蔽。已存在时先按半衰期折减旧分数再加本次权重，久远的误触不会因一次重屏蔽凭空回满；
     * 新建时同步往按上文的索引里放一条，写盘与内存是同一个状态，不必重新读一次文件。
     */
    private fun addBlockLocked(ctx: String, word: String, delta: Float, now: Long): Boolean {
        val k = "$ctx\t$word"
        val cur = blocks[k]
        if (cur != null) {
            val decayed = cur.score * writeHalfLifeDecay(cur.lastUsedMs, now)
            cur.score = min(30f, decayed + delta)
            cur.count += 1
            cur.lastUsedMs = now
        } else {
            val e = Entry(ctx, word, delta, 1, now)
            blocks[k] = e
            blocksByCtx.getOrPut(ctx) { ArrayList(4) }.add(e)
            trimMapLocked(blocks, blocksByCtx, MAX_BLOCKS)
        }
        return true
    }

    /**
     * 屏蔽也按同一个半衰期淡掉：残余强度低于 [MIN_BLOCK_STRENGTH] 的记录丢掉，误触的屏蔽会自己消失。
     * 只在装载时算一次（每次键盘弹出一次），预测路径上不读盘。
     */
    private fun pruneBlocksLocked(nowMs: Long): Boolean {
        var removed = false
        val iter = blocks.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next().value
            if (entry.score * writeHalfLifeDecay(entry.lastUsedMs, nowMs) < MIN_BLOCK_STRENGTH) {
                iter.remove()
                removeFromIndexLocked(blocksByCtx, entry)
                removed = true
            }
        }
        return removed
    }

    /**
     * 一次性清掉旧规则留下的「整段当词」记录：词表最长四个字，五个汉字以上的条目一定是整句被当成一个词记下的。
     * 三张表（加成、惩罚、屏蔽）都扫，只按词长判；字级接合、词组接续表、词库都不动。
     * 和装载同一把锁：在 [ensureLoaded] 里、三张表读完之后跑；删完和装载里其它清理一样走 saveEntries 落盘。
     * 标记文件写完就不再跑第二次，下次装载连扫都不扫。
     */
    private fun pruneLongWordsLocked(dir: File) {
        val marker = File(dir, LONG_WORD_PRUNE_MARKER)
        if (marker.exists()) return
        val boostsChanged = dropLongWordsLocked(boosts, boostsByCtx)
        val penaltiesChanged = dropLongWordsLocked(penalties, penaltiesByCtx)
        val blocksChanged = dropLongWordsLocked(blocks, blocksByCtx)
        if (boostsChanged) saveEntries(File(dir, BOOSTS_FILE), boosts)
        if (penaltiesChanged) saveEntries(File(dir, PENALTIES_FILE), penalties)
        if (blocksChanged) saveEntries(File(dir, BLOCKS_FILE), blocks)
        runCatching { marker.writeText("1") }
    }

    /** 词长超过词表上限的条目一定是整段被当成了一个词：按词长删，不看分数与上文。 */
    private fun dropLongWordsLocked(
        map: LinkedHashMap<String, Entry>,
        byCtx: HashMap<String, ArrayList<Entry>>,
    ): Boolean {
        var removed = false
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next().value
            if (entry.word.length > WordContinuationTable.MAX_CONTEXT_LENGTH) {
                iter.remove()
                removeFromIndexLocked(byCtx, entry)
                removed = true
            }
        }
        return removed
    }

    private fun removeFromIndexLocked(byCtx: HashMap<String, ArrayList<Entry>>, entry: Entry) {
        val bucket = byCtx[entry.ctx] ?: return
        bucket.remove(entry)
        if (bucket.isEmpty()) byCtx.remove(entry.ctx)
    }

    private fun decayPenaltyLocked(ctx: String, word: String, factor: Float): Boolean {
        val k = "$ctx\t$word"
        val cur = penalties[k] ?: return false
        cur.score *= factor
        if (cur.score < 0.25f) {
            penalties.remove(k)
            removeFromIndexLocked(penaltiesByCtx, cur)
        }
        return true
    }

    private fun trimMapLocked(
        map: LinkedHashMap<String, Entry>,
        byCtx: HashMap<String, ArrayList<Entry>>,
        cap: Int,
    ) {
        if (map.size <= cap) return
        val victims = map.entries.sortedBy { it.value.score * 0.2 + it.value.lastUsedMs / 86_400_000.0 }
            .take(map.size - cap)
        for ((k, e) in victims) {
            map.remove(k)
            removeFromIndexLocked(byCtx, e)
        }
    }

    private fun loadEntries(
        file: File,
        map: LinkedHashMap<String, Entry>,
        byCtx: HashMap<String, ArrayList<Entry>>,
        filterSingleCharLongWord: Boolean = false,
    ) {
        if (!file.isFile) return
        var dropped = false
        runCatching {
            file.forEachLine(Charsets.UTF_8) { line ->
                val parts = line.split('\t')
                if (parts.size < 5) return@forEachLine
                val ctx = parts[0]
                val word = parts[1]
                val score = parts[2].toFloatOrNull() ?: return@forEachLine
                val count = parts[3].toIntOrNull() ?: 1
                val ts = parts[4].toLongOrNull() ?: 0L
                if (ctx.isEmpty() || word.isEmpty()) return@forEachLine
                if (filterSingleCharLongWord && !allowsAssociationWord(ctx.length, word.length)) {
                    dropped = true
                    return@forEachLine
                }
                map["$ctx\t$word"] = Entry(ctx, word, score, count, ts)
            }
        }
        byCtx.clear()
        for (e in map.values) {
            byCtx.getOrPut(e.ctx) { ArrayList(4) }.add(e)
        }
        if (dropped) saveEntries(file, map)
    }

    private fun saveEntries(file: File, map: Map<String, Entry>) {
        runCatching {
            file.parentFile?.mkdirs()
            val text = buildString {
                for (e in map.values) {
                    append(e.ctx).append('\t')
                        .append(e.word).append('\t')
                        .append(e.score).append('\t')
                        .append(e.count).append('\t')
                        .append(e.lastUsedMs).append('\n')
                }
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(text, Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }
}
