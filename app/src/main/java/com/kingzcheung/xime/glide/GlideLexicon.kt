package com.kingzcheung.xime.glide

import android.content.Context
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.settings.DoublePinyinScheme

/**
 * 滑行词表与模板缓存。
 * - 英文：随包的 english.txt（按词频排序的常用英文词，与英文补全共用）加上缩写的去撇号写法和
 *   english_glide_words.txt 的补充词（english.txt 没有的 fuck、alright 等，只给滑行用）；
 *   连着划时用 english_bigrams.txt 给前后两个词整对打分（[rankGlideChoices]）。
 * - 中文：随包的 glide_pinyin.txt（雾凇词频合并同音后的常用拼音编码，音节用空格隔开，
 *   由 tools/glide_lab/build_pinyin_lexicon.py 生成）。全拼直接连写；双拼按当前方案逐音节换码。
 * 每种词表按布局缓存一份模板。
 */
object GlideLexicon {
    private const val FILE = "english.txt"
    private const val PINYIN_FILE = "glide_pinyin.txt"
    private const val PINYIN_WORDS_FILE = "glide_pinyin_words.txt"
    private var phraseTable: GlidePhrases? = null

    @Synchronized private fun phrases(context: Context): GlidePhrases {
        phraseTable?.let { return it }
        // 扩展表缺失或损坏时，仍可使用原来的词表和音节搜索，不在每次预览时重试。
        val table = try {
            context.assets.open("glide_phrases.bin").use { GlidePhrases.read(it) }
        } catch (_: java.io.IOException) {
            GlidePhrases.EMPTY
        }
        phraseTable = table
        return table
    }

    @Volatile private var pinyinWords: List<String>? = null
    /** 九键编码 → 词表第几项（按 [T9Glide.codes] 的顺序）与同一条线的编码；全拼和各双拼方案各一份。 */
    private val t9Codes = HashMap<Any, T9Codes>()

    private class T9Codes(val index: LinkedHashMap<String, Int>) {
        val lines: Map<String, List<String>> by lazy { T9Glide.lines(index.keys) }
        val shapes: Map<String, List<String>> by lazy { T9Glide.shapes(index.keys) }
    }
    @Volatile private var words: List<String>? = null
    @Volatile private var pinyin: List<List<String>>? = null
    private const val CONTRACTIONS_FILE = "english_contractions.txt"
    private const val BIGRAMS_FILE = "english_bigrams.txt"
    private const val EXTRA_FILE = "english_glide_words.txt"
    @Volatile private var contractions: EnglishContractions? = null
    @Volatile private var bigrams: EnglishBigrams? = null
    /** 英文、全拼、双拼各留一份；双拼换方案（或改了键位）时按方案内容重建。 */
    private val cached = HashMap<String, Pair<Any?, GlideDecoder>>()
    /** 整句联合束的音节词组前缀树：按 (方案, 语言模型实例) 复用，命中另看音节表规模。 */
    private val wordTries = HashMap<Any, Pair<Int, ChineseWordTrie>>()

    fun words(context: Context): List<String> = words ?: synchronized(this) {
        words ?: vocabulary(context).filter { it.length >= 2 && it.all { char -> char in 'a'..'z' } }.also { words = it }
    }

    /** english.txt 加上插进去的缩写写法（didnt、youre）和滑行补充词（fuck、alright），滑行词表和双词表共用这一个排名。 */
    private fun vocabulary(context: Context): List<String> = contractions(context).vocabulary(
        context.applicationContext.assets.open(FILE).bufferedReader().useLines { it.toList() },
        context.applicationContext.assets.open(EXTRA_FILE).bufferedReader().useLines { glideExtraWords(it) })

    fun contractions(context: Context): EnglishContractions = contractions ?: synchronized(this) {
        contractions ?: context.applicationContext.assets.open(CONTRACTIONS_FILE).bufferedReader()
            .useLines { EnglishContractions(it.toList().asSequence()) }.also { contractions = it }
    }

    /** 英文双词表；须在后台线程调用。 */
    fun bigrams(context: Context): EnglishBigrams = bigrams ?: synchronized(this) {
        bigrams ?: context.applicationContext.assets.open(BIGRAMS_FILE).bufferedReader()
            .useLines { EnglishBigrams(vocabulary(context), it) }.also { bigrams = it }
    }

    /** 已读入的双词表与缩写表；还没读完时为空，这一笔就不按上下文重排、不换缩写。 */
    fun loadedBigrams(): EnglishBigrams? = bigrams
    fun loadedContractions(): EnglishContractions? = contractions

    /** 常用拼音编码，每项是一个词的音节，按常用程度排列。 */
    fun pinyin(context: Context): List<List<String>> = pinyin ?: synchronized(this) {
        pinyin ?: context.applicationContext.assets.open(PINYIN_FILE).bufferedReader().useLines { lines ->
            // 只有四百多个不同音节：共用同一个字符串，三万个词只多几 MB 的列表。
            val syllables = HashMap<String, String>()
            lines.map { it.trim() }.filter { it.isNotEmpty() }
                .map { line -> line.split(' ').map { syllables.getOrPut(it) { it } } }.toList()
        }.also { pinyin = it }
    }

    /** glide_pinyin.txt 每个编码最常用的词，一行对一行（同一脚本生成）。须在后台线程调用。 */
    private fun pinyinWords(context: Context): List<String> = pinyinWords ?: synchronized(this) {
        pinyinWords ?: context.applicationContext.assets.open(PINYIN_WORDS_FILE).bufferedReader()
            .useLines { lines -> lines.map { it.trim() }.toList() }.also { pinyinWords = it }
    }

    /** 布局变化（尺寸、错位、分体）时重建模板；同一布局复用。须在后台线程调用。 */
    fun decoder(context: Context, keyboard: GlideKeyboard): GlideDecoder = cachedDecoder("en", null, keyboard) { words(context) }

    /**
     * 中文滑行：[doublePinyin] 为空时按全拼，否则按该双拼方案的编码。词表里没有的连划另按音节逐键认（#294）。
     * [schemaKey] 决定取哪一类的个人解码权重（全拼 / 双拼两类，见 [PersonalGlideCalibration.params]）；
     * 传空时不取个人权重（实时预览走这一档），也另占一个缓存槽，不会把带权重那份踢掉。须在后台线程调用。
     */
    fun chineseDecoder(context: Context, keyboard: GlideKeyboard, doublePinyin: DoublePinyinScheme?,
        schemaKey: String = ""): GlideDecoder {
        val base = if (doublePinyin == null) "py" else "sp"
        val phraseTable = if (doublePinyin == null) context.applicationContext.let { app -> { phrases(app) } } else null
        val syllableList = { glideSyllables(pinyin(context), doublePinyin) }
        val wordCodes = { pinyinCodes(pinyin(context), doublePinyin) }
        if (schemaKey.isEmpty()) {
            return cachedDecoder(base, doublePinyin, keyboard,
                phrases = phraseTable, syllables = syllableList, words = wordCodes)
        }
        val params = PersonalGlideCalibration.params(context.applicationContext.filesDir, schemaKey)
        // 权重是缓存键的一部分：调参写回新权重后键就变了，重建成新模板，不会拿旧权重继续认。
        return cachedDecoder("$base:cal", doublePinyin to params, keyboard,
            phrases = phraseTable, syllables = syllableList, syllableParams = params, words = wordCodes)
    }

    /**
     * 整句联合束用的音节词组前缀树：音节表与音节编号取自 [decoder]（全拼、各双拼方案各建一套，与 [chineseDecoder] 同源），
     * 词取 glide_pinyin.txt 的编码与同一脚本生成的每编码最常用词，与词表解码同一份。
     * 缓存按「方案 + 语言模型实例 + 音节表规模」判命中：这三样都对上时，树里预查的模型词编号才还用得着。
     * 音节表还不存在（没传给解码器）时为空，联合束退回经典解码。须在后台线程调用。
     */
    private fun chineseWordTrie(
        context: Context,
        doublePinyin: DoublePinyinScheme?,
        decoder: GlideDecoder,
        lm: com.kingzcheung.xime.speech.WordLanguageModel?,
    ): ChineseWordTrie? {
        val syllableList = decoder.syllableList() ?: return null
        val syllableToId = decoder.syllableToId() ?: return null
        val key: Any = doublePinyin ?: "py"
        val lmIdentity = System.identityHashCode(lm)
        return synchronized(this) {
            val hit = wordTries[key]
            if (hit != null && hit.first == lmIdentity && hit.second.syllableStrings.size == syllableList.size) {
                hit.second
            } else {
                ChineseWordTrie.build(
                    entries = pinyin(context),
                    words = pinyinWords(context),
                    doublePinyin = doublePinyin,
                    syllableList = syllableList,
                    syllableToId = syllableToId,
                    lm = lm,
                ).also { wordTries[key] = lmIdentity to it }
            }
        }
    }

    /**
     * 移动中实时预览专用入口：与 [decodeStroke] 复用同一份偏移键盘、模板缓存槽与整句的音节词组前缀树，
     * 只收窄候选上限、解码档位（束宽减半、时间预算十毫秒），也不做抬手那套裁尾——预览在手指还动的时候反复算，
     * 一次裁尾就是两三次解码。预览只用来显示抬手大概会出哪个词，首个候选之外的名额留给有上文时的重排。
     * 须在后台线程调用。
     */
    fun decodePreview(context: Context, keyboard: GlideKeyboard, doublePinyin: DoublePinyinScheme?,
        xs: FloatArray, ys: FloatArray, left: String? = null, ts: LongArray? = null,
        /** 方案标识（[PersonalGlideCalibration] 按它把调参权重分成全拼、双拼两类）：按它取本类的解码权重，传空时不取。 */
        schemaKey: String = "",
        /** 方向桶（[PersonalGlideCalibration.bucketFor]）：开个人校准时按它取本机学到的键位偏移。 */
        bucket: String = "p", personalCalibration: Boolean = false,
    ): List<GlideCandidate> = decodeOrEmpty {
        val filesDir = context.applicationContext.filesDir
        val calibrated = if (personalCalibration)
            PersonalGlideCalibration.applyOffsets(filesDir, bucket, keyboard) else keyboard
        val decoder = chineseDecoder(context, calibrated, doublePinyin, schemaKey)
        val lm = ChineseGlideContext.model(filesDir)
        val wordTrie = chineseWordTrie(context, doublePinyin, decoder, lm)
        // 没有上文时只留两条：这时不会走下面的上文重排，多算的候选只是白花时间。
        val raw = decoder.decodeWithJointLm(xs, ys, limit = if (left.isNullOrEmpty()) 2 else 6, ts = ts,
            wordTrie = wordTrie, lm = lm, leftContext = left, isPreview = true)
        if (raw.isEmpty()) return@decodeOrEmpty raw
        // 个人高频词与历史误认按候选编码调代价；只有一条候选时无先后可调，跳过。
        val adjusted = if (!personalCalibration || schemaKey.isEmpty() || raw.size < 2) raw else {
            val allCodes = raw.map { it.word }
            raw.map { c ->
                val delta = PersonalGlideCalibration.candidateCostDelta(filesDir, schemaKey, c.word, allCodes)
                if (delta == 0f) c else c.copy(cost = c.cost + delta)
            }.sortedWith(compareBy<GlideCandidate> { it.cost }.thenBy { it.word })
        }
        // 联合束已经带过左文 Trigram 打分时不再叠加一次左文重排；拿不到词树或模型时照旧（[GlideRanking]）。
        if (left.isNullOrEmpty() || adjusted.size < 2 || (wordTrie != null && lm != null)) adjusted
        else lm?.let { model ->
            val wordOf = chineseWordOf(context, doublePinyin)
            GlideRanking.rerank(adjusted, { code -> listOfNotNull(wordOf(code)) }, GlideContextScorer(model, left))
        } ?: adjusted
    }

    /**
     * 抬手后的整笔识别。随包词表读不出来时（1.15.82 有人遇到 glide_pinyin.txt 找不到，一滑整个输入法闪退）
     * 不闪退：这一笔当没认出，日志只记第一次（用户 11-12）。须在后台线程调用。
     */
    fun decodeStroke(context: Context, keyboard: GlideKeyboard, chinese: Boolean, doublePinyin: DoublePinyinScheme?,
        xs: FloatArray, ys: FloatArray, left: String? = null, ts: LongArray? = null,
        /** 方向桶（[PersonalGlideCalibration.bucketFor]）：开个人校准时按它取本机学到的键位偏移。 */
        bucket: String = "p", personalCalibration: Boolean = false,
        /** 方案标识（[PersonalGlideCalibration] 按它把调参权重分成全拼、双拼两类）：按它取本类的解码权重，传空时不取。 */
        schemaKey: String = "",
    ): List<GlideCandidate> = decodeOrEmpty {
        val calibrated = if (personalCalibration)
            com.kingzcheung.xime.glide.PersonalGlideCalibration.applyOffsets(
                context.applicationContext.filesDir, bucket, keyboard) else keyboard
        if (!chinese) return@decodeOrEmpty decodeTrimmingTail(xs, ys, calibrated.keyUnit, decoder(context, calibrated)::decode)
        val decoder = chineseDecoder(context, calibrated, doublePinyin, schemaKey)
        val filesDir = context.applicationContext.filesDir
        val lm = ChineseGlideContext.model(filesDir)
        val wordTrie = chineseWordTrie(context, doublePinyin, decoder, lm)
        // 整笔认得出但代价偏高、或抬手前甩出去一截时，截尾候选加轻量惩罚与整笔结果一起进候选池，由后级语言模型裁决。
        val candidates = decodeTrimmingTail(xs, ys, calibrated.keyUnit, ts = ts,
            softCompeteThreshold = 1.05f, keyboard = calibrated) { x, y, times ->
            // 联合束按时间戳算停顿与轨迹动力学：裁掉尾巴时时间按同一段一起裁。
            decoder.decodeWithJointLm(x, y, limit = 10, ts = times,
                wordTrie = wordTrie, lm = lm, leftContext = left)
        }
        // 联合束已经带过左文 Trigram 打分时不再叠加一次左文重排；拿不到词树或模型时照旧（[GlideRanking]）。
        if (left.isNullOrEmpty() || candidates.size < 2 || (wordTrie != null && lm != null)) candidates
        else lm?.let { model ->
            val wordOf = chineseWordOf(context, doublePinyin)
            GlideRanking.rerank(candidates, { code -> listOfNotNull(wordOf(code)) }, GlideContextScorer(model, left))
        } ?: candidates
    }

    /** 中文滑行编码（全拼或双拼）→ 它最常用的词；全拼、各双拼方案各一份。两份词表行数对不上时一律查不到。 */
    private val chineseWords = HashMap<Any, Map<String, String>>()

    private fun chineseWordOf(context: Context, doublePinyin: DoublePinyinScheme?): (String) -> String? {
        val map = synchronized(this) {
            val key: Any = doublePinyin ?: "py"
            chineseWords[key] ?: run {
                val entries = pinyin(context); val words = pinyinWords(context)
                val out = HashMap<String, String>()
                if (words.size == entries.size) entries.forEachIndexed { index, syllables ->
                    val code = if (doublePinyin == null) syllables.joinToString("")
                        else syllables.map { doublePinyin.code(it) ?: return@forEachIndexed }.joinToString("")
                    out.putIfAbsent(code, words[index])
                }
                out.also { chineseWords[key] = it }
            }
        }
        return { map[it] }
    }

    /**
     * 整笔认不出时去掉末尾一段再认（11-17 他报「划的时候候选已经对了，一松手字没了」）：快划时抬手那一下手指还在往前甩，
     * 轨迹末端冲出最后一个键一个键宽左右，起止点对不上任何词，整笔就没有候选，什么都不出。
     * 依次去掉末尾 [TAIL_CUTS] 个键宽各认一次，取首选代价最低的那次；去掉后剩下的不到一个键宽就不再试（短划照旧按点按算）。
     * 整笔本来认得出时不走这里，结果不变。不传时间戳的版本只做这种救援（软竞争关闭），英文路径用。
     */
    internal fun decodeTrimmingTail(xs: FloatArray, ys: FloatArray, keyUnit: Float,
        decode: (FloatArray, FloatArray) -> List<GlideCandidate>): List<GlideCandidate> =
        decodeTrimmingTail(xs, ys, keyUnit, ts = null, softCompeteThreshold = Float.POSITIVE_INFINITY) { x, y, _ -> decode(x, y) }

    /**
     * [ts] 与 [xs]/[ys] 同一批采样点：切短轨迹时时间只保留同一段，联合束的停顿与速度按它算。
     * [softCompeteThreshold] 是软竞争代价阈值：整笔有候选、首选代价高过它时进入按代价竞争；正无穷表示关闭软竞争，
     * 只保留整笔认不出时的救援。软竞争只在整笔认得出时才发生：11-17「划的时候候选已经对了，一松手字没了」里
     * 还有一半是整笔认得出却认错，而认得出就直接返回的旧做法不会去比截尾后的那个候选。
     * [keyboard] 只给甩尾识别算末点与截点到最近键心的距离，可为空。
     * 软竞争路径按弧长精确插值截断，其余路径按采样点整数截断。
     */
    internal fun decodeTrimmingTail(xs: FloatArray, ys: FloatArray, keyUnit: Float,
        ts: LongArray?,
        softCompeteThreshold: Float = Float.POSITIVE_INFINITY,
        keyboard: GlideKeyboard? = null,
        decode: (FloatArray, FloatArray, LongArray?) -> List<GlideCandidate>): List<GlideCandidate> {
        val validTs = ts?.takeIf { it.size == xs.size }
        val whole = decode(xs, ys, validTs)
        if (xs.size < 3 || xs.size != ys.size || keyUnit <= 0f) return whole
        var length = 0f
        for (i in 1 until xs.size) length += kotlin.math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        // 软竞争的两条门槛：首选代价超过阈值，或（代价不离谱且这一笔够长时）抬手前甩出去一截。
        val needCostCompete = whole.isNotEmpty() && whole.first().cost > softCompeteThreshold
        val flickCut = if (whole.isNotEmpty() && !needCostCompete && length >= 2.2f * keyUnit) {
            detectTailFlickCut(xs, ys, keyUnit, keyboard, validTs, whole.first().shape)
        } else null
        val needSoftCompete = needCostCompete || flickCut != null
        // 整笔认得出又没有软竞争的理由：直接返回，与改前一样；认不出才去逐档裁尾救援。
        if (!needSoftCompete) return if (whole.isNotEmpty()) whole else trimUnrecognized(xs, ys, keyUnit, length, validTs, whole, decode)
        var best = whole
        // 甩尾识别到就只试那一处截断，按代价竞争试短档两处；截尾候选整体加一点惩罚，挤得进前 [SOFT_TAIL_POOL] 就与整笔结果合并去重。
        val cuts = if (flickCut != null) floatArrayOf(flickCut) else SOFT_TAIL_CUTS
        val penalty = if (flickCut != null) FLICK_TAIL_PENALTY else SOFT_TAIL_PENALTY
        for (cut in cuts) {
            if (length - cut * keyUnit < keyUnit) break
            val trimmedTrace = trimTailByArcLength(xs, ys, validTs, cut * keyUnit) ?: continue
            val trimmed = decode(trimmedTrace.xs, trimmedTrace.ys, trimmedTrace.ts)
            if (trimmed.isEmpty()) continue
            val penalized = trimmed.map { it.copy(cost = it.cost + penalty) }
            val worstKept = if (best.size < SOFT_TAIL_POOL) Float.POSITIVE_INFINITY else best.last().cost
            if (penalized.first().cost >= worstKept) continue
            val merged = LinkedHashMap<String, GlideCandidate>(best.size + penalized.size)
            for (candidate in best) merged[candidate.word] = candidate
            for (candidate in penalized) {
                val existing = merged[candidate.word]
                if (existing == null || candidate.cost < existing.cost) merged[candidate.word] = candidate
            }
            best = merged.values.sortedWith(compareBy<GlideCandidate> { it.cost }.thenBy { it.word }).take(SOFT_TAIL_POOL)
        }
        return best
    }

    /** 整笔认不出时的救援：依次按采样点整数截断，取首选代价最低的那次；去掉后剩下的不到一个键宽就不再试。 */
    private fun trimUnrecognized(xs: FloatArray, ys: FloatArray, keyUnit: Float, length: Float, validTs: LongArray?,
        whole: List<GlideCandidate>, decode: (FloatArray, FloatArray, LongArray?) -> List<GlideCandidate>,
    ): List<GlideCandidate> {
        var kept = xs.size
        var best = whole
        for (cut in TAIL_CUTS) {
            if (length - cut * keyUnit < keyUnit) break
            val count = keptAfterCut(xs, ys, cut * keyUnit)
            if (count == kept || count < 2) continue
            kept = count
            val trimmed = decode(xs.copyOf(count), ys.copyOf(count), validTs?.copyOf(count))
            if (trimmed.isNotEmpty() && (best.isEmpty() || trimmed.first().cost < best.first().cost)) best = trimmed
        }
        return best
    }

    /** 抬手前甩出去的那段最多试去掉几个键宽。 */
    internal val TAIL_CUTS = floatArrayOf(0.5f, 1f, 1.5f, 2f, 2.5f)

    /** 按代价竞争时试去掉的几个键宽；代价不离谱时甩尾多半只有短促一截。 */
    private val SOFT_TAIL_CUTS = floatArrayOf(0.5f, 1f)
    /** 按代价竞争的截尾惩罚。 */
    private const val SOFT_TAIL_PENALTY = 0.08f
    /** 甩尾截尾的惩罚，比普通截尾重：甩出去那段本来就不属于要划的词。 */
    private const val FLICK_TAIL_PENALTY = 0.22f
    /** 软竞争合并后的候选池大小：与中文滑行整笔解码的上限一致，后级语言模型在这几名里裁决。 */
    private const val SOFT_TAIL_POOL = 10

    private class TrimmedTrace(val xs: FloatArray, val ys: FloatArray, val ts: LongArray?)

    /** 按弧长精确插值截掉末尾 [cut] 像素：端点落在两个采样点之间时按比例插出新末点，时间戳同样插值。 */
    private fun trimTailByArcLength(xs: FloatArray, ys: FloatArray, ts: LongArray?, cut: Float): TrimmedTrace? {
        if (xs.size < 3 || cut <= 0f) return null
        var removed = 0f
        var i = xs.size - 1
        while (i > 0) {
            val seg = kotlin.math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            if (removed + seg >= cut) {
                val remain = (cut - removed).coerceIn(0f, seg)
                val fracFromPrev = if (seg > 1e-4f) (1f - remain / seg).coerceIn(0f, 1f) else 0f
                val endX = xs[i - 1] + (xs[i] - xs[i - 1]) * fracFromPrev
                val endY = ys[i - 1] + (ys[i] - ys[i - 1]) * fracFromPrev
                val newSize = i + 1
                if (newSize < 2) return null
                val outX = xs.copyOf(newSize)
                val outY = ys.copyOf(newSize)
                outX[newSize - 1] = endX
                outY[newSize - 1] = endY
                val outT = ts?.let { t ->
                    val arr = t.copyOf(newSize)
                    arr[newSize - 1] = t[i - 1] + ((t[i] - t[i - 1]) * fracFromPrev).toLong()
                    arr
                }
                return TrimmedTrace(outX, outY, outT)
            }
            removed += seg
            i--
        }
        return null
    }

    /**
     * 检测抬手末段短促甩尾：仅在末段 0.55–1.35 键宽内存在明显折角（或贴近键心的转折后向外直甩）时返回单次截尾长度，
     * 正常干净抬手返回 null（零额外解码开销）。
     */
    private fun detectTailFlickCut(
        xs: FloatArray,
        ys: FloatArray,
        keyUnit: Float,
        keyboard: GlideKeyboard?,
        ts: LongArray?,
        wholeShapeCost: Float,
    ): Float? {
        val lastIdx = xs.lastIndex
        val endX = xs[lastIdx]
        val endY = ys[lastIdx]
        var endKeyDist = Float.POSITIVE_INFINITY
        if (keyboard != null) {
            for ((_, c) in keyboard.centers) {
                val d = kotlin.math.hypot(endX - c.first, endY - c.second) / keyUnit
                if (d < endKeyDist) endKeyDist = d
            }
        }
        var bestCut: Float? = null
        var bestScore = 0f
        var acc = 0f
        var i = lastIdx
        while (i > 1) {
            acc += kotlin.math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            val cutUnits = acc / keyUnit
            if (cutUnits > 1.38f) break
            if (cutUnits >= 0.55f) {
                val pivotIdx = i - 1
                val tailDx = endX - xs[pivotIdx]
                val tailDy = endY - ys[pivotIdx]
                val tailDisp = kotlin.math.hypot(tailDx, tailDy)
                val straightness = if (acc > 1e-4f) tailDisp / acc else 0f
                if (straightness >= 0.88f && tailDisp >= 0.55f * keyUnit) {
                    var prevAcc = 0f
                    var k = pivotIdx
                    while (k > 0 && prevAcc < 0.65f * keyUnit) {
                        prevAcc += kotlin.math.hypot(xs[k] - xs[k - 1], ys[k] - ys[k - 1])
                        k--
                    }
                    var pivotKeyDist = 0.5f
                    if (keyboard != null) {
                        var minD = Float.POSITIVE_INFINITY
                        for ((_, c) in keyboard.centers) {
                            val d = kotlin.math.hypot(xs[pivotIdx] - c.first, ys[pivotIdx] - c.second) / keyUnit
                            if (d < minD) minD = d
                        }
                        pivotKeyDist = minD
                    }
                    // 只认两种低误报甩尾信号：
                    // 1) 落点明显甩离任意键心，且截点正贴在合法键心上（overshootOut）；
                    // 2) 抬手前最后 110ms 内出现明显加速直甩（speedSpike），哪怕落到邻键也能救回。
                    val overshootOut = endKeyDist >= 0.46f && pivotKeyDist <= 0.34f && endKeyDist - pivotKeyDist >= 0.20f
                    val speedSpike = if (ts != null && pivotIdx > 0) {
                        val totalDt = (ts[lastIdx] - ts[0]).coerceAtLeast(1L).toFloat()
                        val tailDt = (ts[lastIdx] - ts[pivotIdx]).coerceAtLeast(1L).toFloat()
                        val prevDt = (ts[pivotIdx] - ts[k]).coerceAtLeast(1L).toFloat()
                        val tailSpeed = acc / tailDt
                        val prevSpeed = prevAcc / prevDt
                        tailDt <= 110f && totalDt >= 80f && prevAcc >= 0.4f * keyUnit &&
                            tailSpeed > prevSpeed * 1.45f && pivotKeyDist <= 0.34f
                    } else false
                    val poorWholeTail = wholeShapeCost >= 0.68f && endKeyDist >= 0.42f && pivotKeyDist <= 0.34f
                    if (overshootOut || speedSpike || poorWholeTail) {
                        val score = (if (overshootOut) (endKeyDist - pivotKeyDist) else 0f) +
                            (if (speedSpike) 0.45f else 0f) +
                            (if (poorWholeTail) 0.25f else 0f) - pivotKeyDist * 0.4f
                        if (score > bestScore) {
                            bestScore = score
                            bestCut = cutUnits
                        }
                    }
                }
            }
            i--
        }
        return bestCut
    }

    /** 从末尾往回去掉至少 [cut] 长的一段后还剩几个点。 */
    private fun keptAfterCut(xs: FloatArray, ys: FloatArray, cut: Float): Int {
        var removed = 0f
        var i = xs.size - 1
        while (i > 0 && removed < cut) {
            removed += kotlin.math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            i--
        }
        return i + 1
    }

    @Volatile private var failureLogged = false

    /** 识别出错（多半是词表读不出来）时返回空；协程取消照常抛出。 */
    internal fun decodeOrEmpty(decode: () -> List<GlideCandidate>): List<GlideCandidate> = try {
        decode()
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!failureLogged) {
            failureLogged = true
            com.kingzcheung.xime.util.FileLogger.w("GlideLexicon", "滑行词表读取或识别失败，这一笔不处理", e)
        }
        emptyList()
    }

    /**
     * 九键滑行出的数字串：全拼、双拼按词表比对整条线最像哪个词的编码（[dictionary] 为真）；
     * 认不出或不是拼音方案时只取起点、拐弯和终点的键。须在后台线程调用。
     */
    fun t9Digits(context: Context, keys: Map<Char, LetterKeyRect>, xs: FloatArray, ys: FloatArray,
        dictionary: Boolean, doublePinyin: DoublePinyinScheme?): String =
        t9Glide(context, keys, xs, ys, dictionary, doublePinyin, alternatives = 0).digits

    /**
     * 九键滑行：[t9Digits] 的数字串，再加同一笔排在其后的 [alternatives] 个编码各自最常用的词（#214）。
     * 九键上只差连按同一个键的词划出来是同一条线（高兴 4269464 和 高中 42694664、晚安 92626 和 早餐 926226），
     * 只能靠词频分先后，而几份词频在这几对上都不可靠。这些词连同形状相近的几个编码一起按前文 [left]（光标前的字）
     * 和上次在这条线上点过的词重排（[GlideRanking]），首选照常打入，其余放进候选栏首选之后，点了直接上屏。
     * [before] 是这一笔之前组合里已有的数字（没有就是空）：重排后同一条线上再按它挑编码（[T9Glide.preferJoint]，
     * 先打 hua 再划 xing 出 滑行 不出 华中），备选给的是整个组合的词（[T9Glide.alternativeChoices]）。
     * 没装词组模型、没有前文、没点过时按形状和词频。词表读不出时没有备选，数字串照常。须在后台线程调用。
     */
    fun t9Glide(context: Context, keys: Map<Char, LetterKeyRect>, xs: FloatArray, ys: FloatArray,
        dictionary: Boolean, doublePinyin: DoublePinyinScheme?, alternatives: Int = T9_ALTERNATIVES,
        before: String = "", left: String? = null, ts: LongArray? = null): T9GlideResult {
        if (dictionary) {
            val decoder = cachedDecoder(if (doublePinyin == null) "t9" else "t9sp", doublePinyin, T9Glide.keyboard(keys),
                GlideScoringProfile.T9.maxEndpoint,
                syllables = { T9Glide.syllables(pinyin(context), doublePinyin) },
                minPath = T9Glide.MIN_PATH,
                profile = GlideScoringProfile.T9) { t9Codes(context, doublePinyin).index.keys.toList() }
            val times = ts?.takeIf { doublePinyin == null && it.size == xs.size }
            val decoded = decoder.decode(xs, ys, limit = maxOf(T9_RANK_POOL, 1 + alternatives.coerceAtLeast(0)), ts = times)
            if (decoded.isNotEmpty()) {
                val hasUnlisted = decoded.any { !it.listed }
                val lm = if (!left.isNullOrEmpty() || hasUnlisted) {
                    runCatching { ChineseGlideContext.model(context.applicationContext.filesDir) }.getOrNull()
                } else null
                val fullScorer = lm?.let { GlideContextScorer(it, left) }
                val unlistedResolved = HashMap<String, List<Pair<String, String>>>()
                val expanded = if (!hasUnlisted) decoded else runCatching {
                    val pieces = t9ShapePieces(context, doublePinyin)
                    decoded.map { cand ->
                        if (cand.listed) cand else {
                            val shape = GlideDecoder.collapseRepeats(cand.word)
                            val choices = unlistedResolved.getOrPut(shape) {
                                T9Glide.resolveUnlistedShape(shape, cand.word, pieces, fullScorer)
                            }
                            val bestDigits = choices.firstOrNull()?.first ?: cand.word
                            cand.copy(word = bestDigits)
                        }
                    }.distinctBy { it.word }
                }.getOrElse { decoded }
                val baseWordsOf = t9WordsOf(context, doublePinyin)
                val unlistedTextOf = HashMap<String, String>().apply {
                    unlistedResolved.values.flatten().forEach { (d, w) -> if (w.isNotEmpty()) put(d, w) }
                }
                val wordsOf: (String) -> List<String> = { code ->
                    baseWordsOf(code).ifEmpty { listOfNotNull(unlistedTextOf[code]) }
                }
                val reranked = runCatching {
                    // 同一条线上的词形状一样，不一定都进了前几名：补进来一起比。
                    val pool = (expanded + expanded.filter { it.listed }.flatMap { decoder.sameShape(it) }).distinctBy { it.word }
                    val line = GlideDecoder.collapseRepeats(expanded.first().word)
                    val contextScorer = if (!left.isNullOrEmpty()) fullScorer else null
                    GlideRanking.rerank(pool.sortedWith(compareBy<GlideCandidate> { it.cost }.thenBy { it.word }),
                        wordsOf, contextScorer, T9GlideMemory.preferred(context.filesDir, line),
                        diffShapeMaxGap = GlideScoringProfile.T9.diffShapeMaxGap)
                }.getOrElse { expanded }.map { it.word }
                // 前面已有组合时，同一条线上挑能和它连成词的编码；连不成照旧。
                val ranked = if (before.isEmpty()) reranked else runCatching {
                    val codes = t9Codes(context, doublePinyin)
                    val entries = pinyin(context)
                    // 词表第几项各音节的数字（双拼按方案换码）；有换不了的音节时为空。
                    val syllableDigits: (Int) -> List<String>? = { index ->
                        entries.getOrNull(index)?.let { syllables ->
                            syllables.map { syllable ->
                                val letters = if (doublePinyin == null) syllable else doublePinyin.code(syllable) ?: return@let null
                                T9Glide.digits(letters) ?: return@let null
                            }
                        }
                    }
                    T9Glide.preferJoint(reranked, before, { codes.shapes[it].orEmpty() }, { codes.index[it] }, syllableDigits)
                }.getOrElse { reranked }
                val primaryCode = ranked.first()
                val primaryShape = GlideDecoder.collapseRepeats(primaryCode)
                val unlistedSameLineAlts = if (before.isEmpty()) {
                    unlistedResolved[primaryShape].orEmpty().drop(1).mapNotNull { (_, w) -> w.takeIf { it.isNotEmpty() } }
                } else emptyList()
                val words = if (alternatives <= 0) emptyList() else runCatching {
                    val codes = t9Codes(context, doublePinyin)
                    val syllableWords = t9SyllableWords(context, doublePinyin)
                    val wordLookup = t9WordOf(context, doublePinyin)
                    val combinedLookup: (String) -> String? = { code -> wordLookup(code) ?: unlistedTextOf[code] }
                    val baseAlts = T9Glide.alternativesWithSyllable(ranked, before, alternatives, { codes.lines[it].orEmpty() },
                        { codes.shapes[it].orEmpty() }, combinedLookup) { syllableWords[it] }.map { it.second }
                    val firstWord = combinedLookup(before + primaryCode)
                    (unlistedSameLineAlts.filter { it != firstWord } + baseAlts).distinct().take(alternatives + 1)
                }.getOrElse { emptyList() }
                // 左栏读音用的编码（#582）：和打入的划出来是同一条线的那些，按常用程度（含词表外同折线候选如 94338462 / 9438462）。
                val lineCodes = if (alternatives <= 0) emptyList() else runCatching {
                    val unlistedCodes = unlistedResolved[primaryShape].orEmpty().map { it.first }
                    (unlistedCodes + t9Codes(context, doublePinyin).lines[primaryShape].orEmpty()).distinct()
                }.getOrElse { emptyList() }
                return T9GlideResult(primaryCode, words, lineCodes, unlistedTextOf[primaryCode])
            }
        }
        return T9GlideResult(T9Glide.turnDigits(xs, ys, keys), emptyList())
    }

    /** 九键编码 → 这个数字串上的几个词（各拼音最常用的那个，按常用程度，最多 [T9_WORDS_PER_CODE] 个）：行 和 应 都是 9464。 */
    private val t9Words = HashMap<Any, Map<String, List<String>>>()

    private fun t9WordsOf(context: Context, doublePinyin: DoublePinyinScheme?): (String) -> List<String> {
        val map = synchronized(this) {
            val key: Any = doublePinyin ?: "t9"
            t9Words[key] ?: run {
                val entries = pinyin(context); val words = pinyinWords(context)
                val out = HashMap<String, MutableList<String>>()
                if (words.size == entries.size) entries.forEachIndexed { index, syllables ->
                    val letters = if (doublePinyin == null) syllables.joinToString("")
                        else syllables.map { doublePinyin.code(it) ?: return@forEachIndexed }.joinToString("")
                    val code = T9Glide.digits(letters) ?: return@forEachIndexed
                    val list = out.getOrPut(code) { ArrayList(2) }
                    if (list.size < T9_WORDS_PER_CODE) list += words[index]
                }
                out.also { t9Words[key] = it }
            }
        }
        return { map[it].orEmpty() }
    }

    /** 九键编码 → 它最常用的词；两份词表行数对不上（不是同一次生成的）时一律查不到。 */
    private fun t9WordOf(context: Context, doublePinyin: DoublePinyinScheme?): (String) -> String? {
        val index = t9Codes(context, doublePinyin).index
        val words = pinyinWords(context)
        if (words.size != pinyin(context).size) return { null }
        return { code -> index[code]?.let { words.getOrNull(it) } }
    }

    /** 九键编码 → 它最常用的单音节词（一体 和 追 都是 9484，这里给 追）；全拼、各双拼方案各一份。两份词表行数对不上时为空。 */
    private val t9SyllableWords = HashMap<Any, Map<String, String>>()

    private fun t9SyllableWords(context: Context, doublePinyin: DoublePinyinScheme?): Map<String, String> = synchronized(this) {
        val key: Any = doublePinyin ?: "t9"
        t9SyllableWords[key] ?: run {
            val entries = pinyin(context); val words = pinyinWords(context)
            val out = HashMap<String, String>()
            if (words.size == entries.size) entries.forEachIndexed { index, syllables ->
                if (syllables.size != 1) return@forEachIndexed
                val letters = if (doublePinyin == null) syllables[0] else doublePinyin.code(syllables[0]) ?: return@forEachIndexed
                T9Glide.digits(letters)?.let { out.putIfAbsent(it, words[index]) }
            }
            out.also { t9SyllableWords[key] = it }
        }
    }

    private fun t9Codes(context: Context, doublePinyin: DoublePinyinScheme?): T9Codes =
        synchronized(this) {
            val key: Any = doublePinyin ?: "t9"
            t9Codes[key] ?: T9Codes(LinkedHashMap<String, Int>().apply {
                for ((code, entry) in T9Glide.codeEntries(pinyin(context), doublePinyin)) put(code, entry)
            }).also { t9Codes[key] = it }
        }

    /** 点了九键滑行的备选 [word]（这一笔打入的是 [digits]）：记下来，下次划同一条线先出它。须在后台线程调用。 */
    fun rememberT9Choice(context: Context, digits: String, word: String) {
        if (digits.isEmpty()) return
        T9GlideMemory.remember(context.filesDir, GlideDecoder.collapseRepeats(digits), word)
    }

    /** 九键滑行在首选之后给几个备选（同一条线上的单音节另可再补一个，见 [T9Glide.alternativesWithSyllable]）。 */
    const val T9_ALTERNATIVES = 2
    /**
     * 九键滑行拿识别结果的前几名（再加同一条线上的词，不用另算形状）按前文、习惯重排。
     * 取 8 名时模拟考卷首选只多 0.5 个点，每笔却多算约 0.9 ms，所以和备选一样取 3 名。
     */
    const val T9_RANK_POOL = 3
    private const val T9_WORDS_PER_CODE = 4
    private const val T9_HOMOPHONES_PER_SYLLABLE = 8
    private const val T9_MAX_SINGLE_PIECES_PER_SHAPE = 12
    private const val SINGLE_CHAR_DICT_FILE = "rime/pinyin_simp.dict.yaml"

    @Volatile private var singleSyllableHomophones: Map<String, List<String>>? = null

    /** 单音节常用同音字表（按词频降序）：glide_pinyin_words 每个读音只留了第一高频单字（如 ma→吗），补齐常用实词单字（码、马、法、栏等）供词表外复合词打分。 */
    private fun syllableHomophones(context: Context): Map<String, List<String>> =
        singleSyllableHomophones ?: synchronized(this) {
            singleSyllableHomophones ?: runCatching {
                val weighted = HashMap<String, ArrayList<Pair<Int, String>>>()
                context.applicationContext.assets.open(SINGLE_CHAR_DICT_FILE).bufferedReader().useLines { lines ->
                    for (raw in lines) {
                        if (raw.length <= 3 || raw[1] != '\t') continue
                        val tab2 = raw.indexOf('\t', 2)
                        if (tab2 <= 2) continue
                        val weight = raw.substring(tab2 + 1).trim().toIntOrNull() ?: continue
                        if (weight < 500) continue
                        val syl = raw.substring(2, tab2)
                        weighted.getOrPut(syl) { ArrayList(8) }.add(weight to raw.substring(0, 1))
                    }
                }
                weighted.mapValues { (_, list) ->
                    list.sortedByDescending { it.first }.map { it.second }.distinct().take(T9_HOMOPHONES_PER_SYLLABLE)
                }
            }.getOrDefault(emptyMap()).also { singleSyllableHomophones = it }
        }

    private val t9ShapePiecesCache = HashMap<Any, Map<String, List<T9Glide.ShapePiece>>>()

    private fun t9ShapePieces(context: Context, doublePinyin: DoublePinyinScheme?): Map<String, List<T9Glide.ShapePiece>> =
        synchronized(this) {
            val key: Any = doublePinyin ?: "t9"
            t9ShapePiecesCache[key] ?: run {
                val entries = pinyin(context); val words = pinyinWords(context)
                val homophones = syllableHomophones(context)
                val logMax = kotlin.math.ln(entries.size + 1.0)
                val out = HashMap<String, MutableList<T9Glide.ShapePiece>>()
                if (words.size == entries.size) entries.forEachIndexed { index, syllables ->
                    val sylDigits = ArrayList<String>(syllables.size)
                    for (syl in syllables) {
                        val letters = if (doublePinyin == null) syl else doublePinyin.code(syl) ?: return@forEachIndexed
                        sylDigits += T9Glide.digits(letters) ?: return@forEachIndexed
                    }
                    if (T9Glide.hasPhantomAbsorbedSyllable(sylDigits)) return@forEachIndexed
                    val code = sylDigits.joinToString("")
                    val shape = GlideDecoder.collapseRepeats(code)
                    val list = out.getOrPut(shape) { ArrayList(6) }
                    val word = words[index]
                    val prior = kotlin.math.ln(index + 2.0) / logMax
                    if (list.count { it.word.length > 1 || it.digits == code } < T9_WORDS_PER_CODE && list.none { it.word == word }) {
                        list += T9Glide.ShapePiece(code, word, prior)
                    }
                    if (syllables.size == 1) {
                        val extraChars = homophones[syllables[0]].orEmpty()
                        for ((hIdx, ch) in extraChars.withIndex()) {
                            if (list.size >= T9_MAX_SINGLE_PIECES_PER_SHAPE) break
                            if (list.none { it.word == ch }) {
                                list += T9Glide.ShapePiece(code, ch, (prior + 0.02 * (hIdx + 1)).coerceAtMost(1.0))
                            }
                        }
                    }
                }
                out.also { t9ShapePiecesCache[key] = it }
            }
        }

    /**
     * 九键滑行实时预览：直接按当前轨迹解出首选数字串并查内存词表（或词表外分段结果）出词，不占 Rime 引擎队列。
     * 已有组合 [before] 时优先查「前组合 + 这一笔」整词，查不到再退回本笔词。须在后台线程调用。
     */
    fun t9PreviewWord(context: Context, keys: Map<Char, LetterKeyRect>, xs: FloatArray, ys: FloatArray,
        dictionary: Boolean, doublePinyin: DoublePinyinScheme?, before: String = "", left: String? = null,
        ts: LongArray? = null): String? {
        if (!dictionary) return null
        val result = t9Glide(context, keys, xs, ys, true, doublePinyin, alternatives = 0, before = before, left = left, ts = ts)
        val digits = result.digits
        if (digits.isEmpty()) return null
        val wordOf = t9WordOf(context, doublePinyin)
        return (if (before.isNotEmpty()) wordOf(before + digits) else null) ?: wordOf(digits) ?: result.unlistedPreview
    }

    private fun cachedDecoder(kind: String, source: Any?, keyboard: GlideKeyboard,
        maxEndpoint: Float = GlideDecoder.MAX_ENDPOINT, syllables: (() -> List<String>)? = null,
        syllableParams: SyllableGlideParams = SyllableGlideParams(),
        minPath: Float = GlideDecoder.MIN_PATH_KEYS, phrases: (() -> GlidePhrases?)? = null,
        profile: GlideScoringProfile = GlideScoringProfile.QWERTY,
        words: () -> List<String>): GlideDecoder =
        synchronized(this) {
            cached[kind]?.takeIf { (cachedSource, decoder) -> cachedSource == source && decoder.revision == keyboard.revision }?.second
                ?: GlideDecoder(keyboard, words(), maxEndpoint, syllables?.invoke(), syllableParams, minPath, phrases, profile)
                    .also { cached[kind] = source to it }
        }

    fun keyboard(keys: Map<Char, LetterKeyRect>): GlideKeyboard {
        val widths = keys.values.map { it.width }.sorted()
        return GlideKeyboard(widths[widths.size / 2],
            keys.mapValues { (_, rect) -> (rect.x + rect.width / 2f) to (rect.y + rect.height / 2f) })
    }
}

/**
 * 九键滑行一笔的结果：打入的数字串 [digits]，同一笔其后几个编码最常用的词 [alternatives]（可为空），
 * 和划出来是同一条线的编码 [codes]（左栏读音用，见 [T9Glide.lineReadings]）。
 */
data class T9GlideResult(
    val digits: String,
    val alternatives: List<String>,
    val codes: List<String> = emptyList(),
    val unlistedPreview: String? = null,
)

/** 词的音节连成要划的字母串；同一字母串只留最常用的一次（xi an 与 xian 划法相同，交给 Rime 区分）。 */
internal fun pinyinCodes(entries: List<List<String>>, doublePinyin: DoublePinyinScheme?): List<String> =
    entries.mapNotNull { syllables ->
        if (doublePinyin == null) syllables.joinToString("")
        else syllables.map { doublePinyin.code(it) ?: return@mapNotNull null }.joinToString("")
    }.distinct()

/** 音节逐键识别用的音节编码：词表里单字的读音按常用程度在前，其余标准音节随后；双拼换成方案编码。 */
internal fun glideSyllables(entries: List<List<String>>, doublePinyin: DoublePinyinScheme?): List<String> =
    (entries.asSequence().filter { it.size == 1 }.map { it[0] } + DoublePinyinScheme.SYLLABLES.asSequence())
        .distinct()
        .mapNotNull { syllable -> if (doublePinyin == null) syllable else doublePinyin.code(syllable) }
        .distinct().toList()

/** Use the engine's reading to resolve codes such as xian (xian or xi an). */
internal fun chineseGlideSyllables(
    code: String, doublePinyin: Boolean, readings: List<String>, entries: List<List<String>>,
): List<String>? {
    if (code.isEmpty()) return null
    if (doublePinyin) return code.chunked(2).takeIf { code.length % 2 == 0 }
    val matches = entries.asSequence().filter { syllables ->
        var offset = 0
        syllables.all { syllable ->
            val matches = code.regionMatches(offset, syllable, 0, syllable.length)
            offset += syllable.length
            matches
        } && offset == code.length
    }.distinct().toList()
    for ((readingIndex, reading) in readings.withIndex()) {
        val normalized = java.text.Normalizer.normalize(reading.lowercase(), java.text.Normalizer.Form.NFD)
            .replace("u\u0308", "v").replace(Regex("\\p{M}+"), "").replace(Regex("[1-5]"), "")
        val tokens = normalized.split(Regex("[\\s'’]+"))
        for (start in tokens.indices) {
            val suffix = tokens.drop(start)
            // An unsegmented preedit can be the raw code rather than the chosen reading.
            if (readingIndex > 0 && suffix.size == 1 && matches.size != 1) continue
            if (suffix.joinToString("") == code &&
                (suffix in matches || suffix.all { DoublePinyinScheme.FLYPY.code(it) != null })) return suffix
        }
    }
    return matches.singleOrNull()
}

/** Keep explicit apostrophes with the following syllable so deleting it also removes its separator. */
internal fun chineseCodeSyllables(
    raw: String, doublePinyin: Boolean, readings: List<String>, entries: List<List<String>>,
    allowIncomplete: Boolean = false,
): List<String>? {
    val code = raw.replace("'", "")
    fun mapToRaw(syllables: List<String>): List<String>? {
        var offset = 0
        val result = syllables.map { syllable ->
            val start = offset
            while (offset < raw.length && raw[offset] == '\'') offset++
            if (!raw.regionMatches(offset, syllable, 0, syllable.length)) return null
            offset += syllable.length
            raw.substring(start, offset)
        }.toMutableList()
        if (offset < raw.length && result.isNotEmpty() && raw.drop(offset).all { it == '\'' }) {
            result[result.lastIndex] += raw.substring(offset)
            offset = raw.length
        }
        return result.takeIf { offset == raw.length }
    }
    if (doublePinyin && allowIncomplete && code.isNotEmpty()) {
        // Prefer the engine's actual key boundaries; full-pinyin comments will not match the keys.
        for (reading in readings) {
            val tokens = reading.lowercase().split(Regex("[\\s'’]+"))
            for (start in tokens.indices) {
                val suffix = tokens.drop(start)
                if (suffix.all { it.length in 1..2 && it.all { c -> c in 'a'..'z' || c == ';' } } &&
                    suffix.joinToString("") == code) mapToRaw(suffix)?.let { return it }
            }
        }
        // Explicit separators are boundaries; an unfinished last key remains one deletion.
        val parts = raw.split('\'').filter { it.isNotEmpty() }
        return mapToRaw(parts.flatMap { it.chunked(2) })
    }
    return mapToRaw(chineseGlideSyllables(code, doublePinyin, readings, entries) ?: return null)
}

/**
 * 滑行接管后这一笔什么都没出时记一行日志（11-17「松手字没了」查不到原因：这几处出口以前都不留痕）。
 * 只记原因、点数、轨迹长几个键宽、起点在不在字母键上、有没有实时预览，不记坐标和字。
 */
fun glideDropNote(reason: String, keys: Map<Char, com.kingzcheung.xime.keyboard.LetterKeyRect>, xs: FloatArray, ys: FloatArray, preview: Boolean): String {
    val unit = keys.values.map { minOf(it.width, it.height) }.sorted().let { it.getOrNull(it.size / 2) } ?: 0f
    var length = 0f
    for (i in 1 until minOf(xs.size, ys.size)) length += kotlin.math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
    val onLetter = xs.isNotEmpty() && ys.isNotEmpty() &&
        keys.values.any { r -> xs[0] >= r.x && xs[0] < r.x + r.width && ys[0] >= r.y && ys[0] < r.y + r.height }
    val keysLong = if (unit > 0f) "%.1f".format(java.util.Locale.ROOT, length / unit) else "?"
    return "glide dropped reason=$reason points=${xs.size} lengthKeys=$keysLong startOnLetter=$onLetter preview=$preview keys=${keys.size}"
}
