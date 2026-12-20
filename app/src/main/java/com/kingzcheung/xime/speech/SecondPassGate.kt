package com.kingzcheung.xime.speech

import android.content.Context
import android.content.res.AssetManager
import com.kingzcheung.xime.service.VoiceCorrections
import com.kingzcheung.xime.settings.EnglishWordMemory
import com.kingzcheung.xime.settings.IncognitoState
import com.kingzcheung.xime.settings.SettingsPreferences
import java.io.File
import java.text.Normalizer
import java.util.Locale

// speech-arch-1214: 听写和字幕不再用这个把关（改成逐处证据融合 EvidenceFusion + 调度 SpeechPlanner）。现在只剩
// 千问精修（ThirdPassGate：录音转文字）还在用；那条路换成融合后删掉这个文件。Region / diffRegions 在 SpeechAlignment.kt。
/**
 * 二次校正把关：第二遍（SenseVoice / X-ASR）只在不破坏首遍个人专名、有效英文词、数字与否定词，
 * 且改动的汉字通过词组模型检查时替换第一遍。
 *
 * 两遍文字按字（ASCII 英文按词）对齐，逐处看第二遍改了什么：
 * - 首遍已命中个人专名（[knownTerms]）时，拦截第二遍将其截断或改错成未知词（如 CJIME → CJIM、首道双拼 → 手到双拼）。
 * - 首遍已有有效英文词时，拦截第二遍将其消成中文谐音、截短缺字母或粘连成一个生造词；已知词典升级（如 why fi → WiFi）放行。
 * - 数字串里丢掉数字位（如 1.16 → 1.6、2026 → 206、v16 → v1）保留首遍；中文数字与阿拉伯数字等值（如 三 与 3）直接放行。
 * - 首遍的否定词被删空时，除非二遍在词组模型上明显更通顺（高出 [NEGATION_DROP_MARGIN]），保留首遍否定。
 * - 同样字数、只改汉字的地方，在左右各 [CONTEXT] 个字的上下文里，用九键词组模型（词三元）打分：
 *   第二遍多出模型没见过的词，或分数明显低于第一遍（超过 [MARGIN]），该处换回第一遍；词组模型未安装时跳过打分，英文保护仍生效。
 */
internal class SecondPassGate(
    private val model: WordLanguageModel?,
    private val knownTerms: Set<String> = emptySet(),
    private val enWords: Set<String> = emptySet(),
    private val userWords: () -> Collection<String> = { emptyList() },
) {
    /**
     * 第二遍文字，被否决的改动换回第一遍的字。[useLm] = false：第二遍已按声音逐处裁决过（[AcousticFusion]），
     * 这里不再用词组模型打分（2026-12-13 公开 8,923 句：词组模型分不出口语分歧哪边对）；专名、英文、数字保护照常生效。
     */
    fun merge(first: String, second: String, useLm: Boolean = true): String {
        if (first.isBlank() || second.isBlank()) return second
        val f = speechUnits(first); val s = speechUnits(second)
        val changes = diffRegions(f.keys, s.keys)
        if (changes.isEmpty()) return second
        val words by lazy(LazyThreadSafetyMode.NONE) { userWords() }
        val keepFirst = changes.filter { r -> !acceptSecond(f, s, r, words, useLm) }
        if (keepFirst.isEmpty()) return second
        val out = StringBuilder(); var pos = 0
        for (r in keepFirst) {
            val (a0, a1) = if (r.s1 > r.s0) s.start[r.s0] to s.end[r.s1 - 1]
                else (if (r.s0 < s.start.size) s.start[r.s0] else trailingMarkStart(second)).let { it to it }
            out.append(second, pos, a0)
            if (r.f1 > r.f0) {
                val replacement = first.substring(f.start[r.f0], f.end[r.f1 - 1])
                if (out.isNotEmpty() && replacement.isNotEmpty() && isAsciiAlpha(out.last()) && isAsciiAlpha(replacement.first())) {
                    out.append(' ')
                }
                out.append(replacement)
                if (replacement.isNotEmpty() && a1 < second.length && isAsciiAlpha(replacement.last()) && isAsciiAlpha(second[a1])) {
                    out.append(' ')
                }
            }
            pos = a1
        }
        out.append(second, pos, second.length)
        return out.toString()
    }

    private fun acceptSecond(f: SpeechUnits, s: SpeechUnits, r: Region, words: Collection<String>, useLm: Boolean): Boolean {
        val firstSpan = f.keys.subList(r.f0, r.f1); val secondSpan = s.keys.subList(r.s0, r.s1)
        // 1. 已知个人专名保护：首遍已精确命中个人词库/纠错词（如 CJIME、Rime、首道双拼），
        //    而二遍将其截断或改错成未知词（如 CJIM、手到双拼），直接保留首遍。
        if (knownTerms.isNotEmpty() && protectsKnownTerm(f.keys, s.keys, r)) return false

        // 2. 首遍英文词与术语保护：防止第二遍将英文词消成中文谐音、截短缺字母或粘连成生造词。
        if ((firstSpan + secondSpan).any(::isLatinWord)) {
            if (!acceptEnglishSpan(firstSpan, secondSpan, s.raw.subList(r.s0, r.s1))) return false
        }

        // 3. 数字截断与等价格式区分：
        //    - 「三 <-> 3」「十五 <-> 15」等值规范化直接放行；
        //    - 在数字/版本号串中丢掉数字位（如 1.16 -> 1.6、2026 -> 206、v16 -> v1）则保护首遍。
        val firstNum = parseSimpleNumber(firstSpan)
        val secondNum = parseSimpleNumber(secondSpan)
        if (firstNum != null && secondNum != null && firstNum == secondNum) return true
        if (secondSpan.isEmpty() && firstSpan.isNotEmpty() && firstSpan.all(::isAsciiDigit) &&
            hasAdjacentDigit(s.keys, r.s0, r.s1)) {
            return false
        }

        // 4. 否定词丢失保护：首遍出现「不/没/别/不要/没有」等否定词、二遍直接删空时，
        //    除非二遍在词组模型上明显更通顺（高出 NEGATION_DROP_MARGIN），否则保留首遍否定。
        //    需要词组模型打分：useLm=false 或模型未安装时跳过这道保护。
        if (secondSpan.isEmpty() && firstSpan.isNotEmpty() && firstSpan.joinToString("") in NEGATION_DROPS) {
            val lm = if (useLm) model else null
            if (lm != null) {
                val left = s.keys.subList(maxOf(0, r.s0 - CONTEXT), r.s0).filter(::isHan).joinToString("")
                val right = s.keys.subList(r.s1, minOf(s.keys.size, r.s1 + CONTEXT)).filter(::isHan).joinToString("")
                val a = score(lm, left + right)
                val b = score(lm, left + firstSpan.joinToString("") + right)
                return a.unseen <= b.unseen && a.logp > b.logp + NEGATION_DROP_MARGIN
            }
        }

        // 其余数字（SenseVoice 的数字转写）、英文（已通过上面保护）：没有可比的词组模型词，信第二遍。
        if ((firstSpan + secondSpan).any { !isHan(it) }) return true
        // 增字、漏字：字数听第二遍的（离线模型数字数比流式准；只比同样字数的写法）。
        if (firstSpan.size != secondSpan.size) return true
        val lm = (if (useLm) model else null) ?: return true
        val left = s.keys.subList(maxOf(0, r.s0 - CONTEXT), r.s0).filter(::isHan).joinToString("")
        val right = s.keys.subList(r.s1, minOf(s.keys.size, r.s1 + CONTEXT)).filter(::isHan).joinToString("")
        val second = left + secondSpan.joinToString("") + right
        val first = left + firstSpan.joinToString("") + right
        if (words.any { it in second && it !in first }) return true
        val a = score(lm, second)
        val b = score(lm, first)
        // 两个不同的纯中文数字词互换（如 十五 -> 五十）时要求二遍比平常余量再高出 NUMBER_FLIP_MARGIN 才改。
        val margin = if (firstNum != null && secondNum != null && firstNum != secondNum) MARGIN - NUMBER_FLIP_MARGIN else MARGIN
        return a.unseen <= b.unseen && a.logp >= b.logp - margin
    }

    private fun acceptEnglishSpan(
        firstSpan: List<String>,
        secondSpan: List<String>,
        secondRaw: List<String>,
    ): Boolean {
        val fw = dedupAdjacent(firstSpan.filter(::isLatinWord))
        if (fw.isEmpty()) return true
        val sw = dedupAdjacent(secondSpan.filter(::isLatinWord))
        val fwSig = fw.filter { it.length >= 3 }
        if (fwSig.isEmpty()) return true

        val l1 = fw.sumOf { it.length }
        val l2 = sw.sumOf { it.length }
        val fwKnown = fwSig.filter { it in enWords }
        val swKnown = sw.filter { it in enWords }

        // 1. 首遍有可信英文词，第二遍把它抹成纯汉字或删空（如 tony → 托尼、logo → 勒工）
        if (sw.isEmpty()) {
            return !(fwKnown.isNotEmpty() || fw.any { it.length >= 4 })
        }

        // 2. 第二遍全部落在已知英文词表内：放行合法词表修正（why fi → WiFi / tiving → Computer），只拦整词缺失与前缀截断
        val allSwKnown = enWords.isNotEmpty() && sw.all { it in enWords }
        if (allSwKnown) {
            if (fw.size == 1 && sw.size == 1 && fw[0] != sw[0] && l1 >= 5 && l2 * 2 <= l1 &&
                (fw[0].startsWith(sw[0]) || fw[0] in enWords)
            ) return false
            if (fwKnown.size >= 2 && sw.size < fw.size && l2 * 4 < l1 * 3 && fwKnown.all { it.length >= 4 }) {
                return false
            }
            return true
        }

        // 3. 多词英文粘连成一个生造单 token（Gemini Claude → Germanymanclo / senior to support → snitosup）
        if (fw.size >= 2 && sw.size == 1 && (fwSig.size >= 2 || l1 >= 7)) return false

        // 4. 第二遍含未知 token 时：禁止把已知英文词改短或改残（codex → Cex / codeex / normal → nmal / enjoy → enjo）
        val properCamelUpgrade = secondRaw.any(::isTrueCamelName) && l2 > l1
        if (fwKnown.isNotEmpty()) {
            if (l2 < l1) return false
            if (swKnown.size < fwKnown.size && !properCamelUpgrade) return false
        } else if (l2 * 4 < l1 * 3 && l1 >= 5 && !properCamelUpgrade) {
            return false
        }
        return true
    }

    private fun protectsKnownTerm(f: List<String>, s: List<String>, r: Region): Boolean {
        if (r.f1 <= r.f0) return false
        // 情况 A：ASCII 字母数字连续词（例如首遍 CJIME、二遍 CJIM）。
        if (f.subList(r.f0, r.f1).any(::isAsciiAlnumUnit)) {
            var fs = r.f0; while (fs > 0 && isAsciiAlnumUnit(f[fs - 1])) fs--
            var fe = r.f1; while (fe < f.size && isAsciiAlnumUnit(f[fe])) fe++
            val fToken = f.subList(fs, fe).joinToString("")
            if (fToken in knownTerms) {
                var ss = r.s0; while (ss > 0 && isAsciiAlnumUnit(s[ss - 1])) ss--
                var se = r.s1; while (se < s.size && isAsciiAlnumUnit(s[se])) se++
                val sToken = s.subList(ss, se).joinToString("")
                if (sToken != fToken && sToken !in knownTerms) return true
            }
        }
        // 情况 B：中文专名（2..6 字，覆盖改动区间，如 首道双拼 -> 手到双拼）。
        if (f.subList(r.f0, r.f1).all(::isHan)) {
            val minStart = maxOf(0, r.f1 - 6)
            val maxEnd = minOf(f.size, r.f0 + 6)
            for (start in minStart..r.f0) {
                for (end in maxOf(r.f1, start + 2)..minOf(maxEnd, start + 6)) {
                    val term = f.subList(start, end).joinToString("")
                    if (term in knownTerms) {
                        val sStart = (r.s0 - (r.f0 - start)).coerceIn(0, s.size)
                        val sEnd = (r.s1 + (end - r.f1)).coerceIn(sStart, s.size)
                        val sTerm = s.subList(sStart, sEnd).joinToString("")
                        if (sTerm != term && sTerm !in knownTerms) return true
                    }
                }
            }
        }
        return false
    }

    internal class Score(val logp: Double, val unseen: Int)

    /** 最好分词下的对数概率（词三元，按前两个词为状态的束搜索）和其中没见过的字数。 */
    internal fun score(text: String): Score = score(checkNotNull(model) { "未加载词组模型" }, text)

    private fun score(lm: WordLanguageModel, text: String): Score {
        val n = text.length
        if (n == 0) return Score(0.0, 0)
        val ids = HashMap<String, Int>()
        fun id(w: String) = ids.getOrPut(w) { lm.id(w) }
        // state = (word before last, last word); START marks the beginning of the window.
        val states = Array(n + 1) { HashMap<Long, DoubleArray>() }
        states[0][pack(START, START)] = doubleArrayOf(0.0, 0.0)
        for (i in 0 until n) {
            val here = states[i]
            if (here.isEmpty()) continue
            val best = here.entries.sortedByDescending { it.value[0] }.take(BEAM)
            for (len in 1..minOf(MAX_WORD, n - i)) {
                val w = id(text.substring(i, i + len))
                if (w < 0 && len > 1) continue
                for ((key, v) in best) {
                    val h2 = (key ushr 32).toInt(); val h1 = key.toInt()
                    val lp = when {
                        h1 == START -> lm.unigram(w)
                        h2 == START -> lm.bigram(h1, w)
                        else -> lm.trigram(h2, h1, w)
                    } + if (w < 0) UNSEEN_PENALTY else 0.0
                    val next = pack(h1, w)
                    val total = v[0] + lp
                    val old = states[i + len][next]
                    if (old == null || total > old[0]) states[i + len][next] = doubleArrayOf(total, v[1] + if (w < 0) 1 else 0)
                }
            }
        }
        val end = states[n].values.maxByOrNull { it[0] } ?: return Score(-1e9, n)
        return Score(end[0], end[1].toInt())
    }

    private fun pack(h2: Int, h1: Int) = (h2.toLong() shl 32) or (h1.toLong() and 0xffffffffL)

    companion object {
        /** 上下文字数和分数余量：2026-12-10 基于公开+混输+噪声+自录集合重校准（原 0.0 会误杀纯中文正确声学修正）。 */
        const val CONTEXT = 4
        const val MARGIN = 6.0
        private const val NEGATION_DROP_MARGIN = 2.5
        private const val NUMBER_FLIP_MARGIN = 0.8
        private const val BEAM = 4
        private const val MAX_WORD = 6
        private const val UNSEEN_PENALTY = -4.0
        private const val START = -2
        private val NEGATION_DROPS = setOf("不", "没", "别", "未", "勿", "不要", "没有", "不能", "不是", "不会", "不行")
        private val EN_ASSET_WORD_REGEX = Regex("[A-Za-z]+")

        @Volatile private var cached: Pair<String, SecondPassGate>? = null
        @Volatile private var cachedEnWords: Set<String>? = null

        internal fun loadAssetEnWords(assets: AssetManager): Set<String> {
            cachedEnWords?.let { return it }
            val out = HashSet<String>(16384)
            runCatching {
                assets.open("english.txt").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val trimmed = line.trim()
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                        val word = trimmed.substringBefore('\t').substringBefore(' ').trim().lowercase()
                        if (word.isNotEmpty() && word.all(::isAsciiAlpha)) out.add(word)
                    }
                }
            }
            runCatching {
                val files = assets.list("cell_dictionaries") ?: emptyArray()
                for (name in files) {
                    if (!name.endsWith(".en.txt")) continue
                    assets.open("cell_dictionaries/$name").bufferedReader().useLines { lines ->
                        for (line in lines) {
                            for (m in EN_ASSET_WORD_REGEX.findAll(line)) {
                                out.add(m.value.lowercase())
                            }
                        }
                    }
                }
            }
            return out.also { cachedEnWords = it }
        }

        /**
         * 个人已知专名（小写）：先取 [OnlineSpeechApi.buildVolcengineContext] 的热词候选（语音纠错词、英文输入记忆、
         * 中文个人词频，套用停用词、2..4 字与频次门槛、16 条与 72 token 预算），再并上 [VoiceCorrections.extractHotwords]
         * 里全部正词与单列专属词；无痕会话下不读规则与个人词表（空集）。返回签名与集合，签名变了缓存就重建。
         */
        private fun loadKnownTerms(filesDir: File, context: Context?): Pair<String, Set<String>> {
            val rimeDir = File(filesDir, "rime")
            // 隐私会话不碰个人词表：无痕（手动/密码框/剪贴板搜索）或用户手动开启的无痕。
            val privateSession = context != null && (
                IncognitoState.active || SettingsPreferences.isIncognito(context)
                )
            val rules = if (!privateSession && context != null) SettingsPreferences.getSttCorrectionsText(context) else ""
            val enFile = File(rimeDir, EnglishWordMemory.FILE_NAME)
            val zhFile = File(rimeDir, "cyime_zh_word_freq.txt")
            val sig = "$privateSession|${rules.hashCode()}|" +
                "${enFile.isFile}:${enFile.length()}:${enFile.lastModified()}|" +
                "${zhFile.isFile}:${zhFile.length()}:${zhFile.lastModified()}"
            val knownTerms = if (privateSession) emptySet() else {
                val built = OnlineSpeechApi.buildVolcengineContext(
                    rimeUserDir = rimeDir,
                    voiceCorrectionRules = rules,
                    textBeforeCursor = "",
                    useHotwords = true,
                    useDialogContext = false,
                    privateSession = false,
                ).first
                (built + VoiceCorrections.extractHotwords(rules)).map { it.lowercase(Locale.US) }.toSet()
            }
            return sig to knownTerms
        }

        /** 兼容带 Context 的调用：有 context 时并入语音纠错词并做无痕判断。 */
        fun forFiles(filesDir: File, context: Context?): SecondPassGate? = gateForFiles(filesDir, context)

        /** rime/t9_ngram.lm（九键词组模型，完整或精简版）；没装或读不了时为 null，二次校正照旧。 */
        fun forFiles(filesDir: File): SecondPassGate? = gateForFiles(filesDir, null)

        private fun gateForFiles(filesDir: File, context: Context?): SecondPassGate? {
            val file = File(filesDir, "rime/t9_ngram.lm")
            if (!file.isFile) return null
            val enWords = context?.let { loadAssetEnWords(it.assets) } ?: emptySet()
            val (termSig, knownTerms) = loadKnownTerms(filesDir, context)
            val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}|$termSig|en=${enWords.size}"
            cached?.let { if (it.first == key) return it.second }
            return runCatching {
                SecondPassGate(WordNgram.open(file), knownTerms, enWords) { VoiceWords.forFiles(filesDir).map { it.text } }
            }.getOrNull()?.also { cached = key to it }
        }

        /** 始终返回把关器：即使未安装九键词组模型，仍保留首遍个人专名、英文词、数字与否定词保护。 */
        fun forContext(context: Context): SecondPassGate {
            val filesDir = context.filesDir
            val enWords = loadAssetEnWords(context.assets)
            val (termSig, knownTerms) = loadKnownTerms(filesDir, context)
            val userWordsProvider: () -> Collection<String> = { VoiceWords.forFiles(filesDir).map { it.text } }
            val file = File(filesDir, "rime/t9_ngram.lm")
            if (!file.isFile) return SecondPassGate(null, knownTerms, enWords, userWordsProvider)
            val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}|$termSig|en=${enWords.size}"
            cached?.let { if (it.first == key) return it.second }
            val lm = runCatching { WordNgram.open(file) }.getOrNull()
            return SecondPassGate(lm, knownTerms, enWords, userWordsProvider).also {
                if (lm != null) cached = key to it
            }
        }
    }
}

private fun isAsciiDigit(unit: String): Boolean = unit.length == 1 && unit[0] in '0'..'9'
private fun isAsciiAlnumUnit(unit: String): Boolean =
    unit.isNotEmpty() && unit.all { it in 'a'..'z' || it in '0'..'9' }

private fun hasAdjacentDigit(units: List<String>, s0: Int, s1: Int): Boolean =
    (s0 > 0 && isAsciiDigit(units[s0 - 1])) || (s1 < units.size && isAsciiDigit(units[s1]))

/** 将阿拉伯整数或简单中文数字（如 三、十五、五十、两百）归一为整数，便于区分「等价格式化」与「改值」。 */
internal fun parseSimpleNumber(units: List<String>): Long? {
    if (units.isEmpty() || units.size > 8) return null
    val raw = units.joinToString("")
    if (raw.all { it in '0'..'9' }) return raw.toLongOrNull()
    val digitMap = mapOf(
        '零' to 0L, '〇' to 0L, '一' to 1L, '二' to 2L, '两' to 2L,
        '三' to 3L, '四' to 4L, '五' to 5L, '六' to 6L, '七' to 7L, '八' to 8L, '九' to 9L,
    )
    val multMap = mapOf('十' to 10L, '百' to 100L, '千' to 1000L, '万' to 10000L)
    if (raw.any { it !in digitMap && it !in multMap }) return null
    var total = 0L
    var section = 0L
    var current = 0L
    var hasCurrent = false
    for (ch in raw) {
        val d = digitMap[ch]
        if (d != null) {
            current = d
            hasCurrent = true
        } else {
            val m = multMap[ch] ?: return null
            if (m == 10000L) {
                section = (section + if (hasCurrent) current else 0L).coerceAtLeast(1L)
                total += section * m
                section = 0L
                current = 0L
                hasCurrent = false
            } else {
                val factor = if (hasCurrent) current else 1L
                section += factor * m
                current = 0L
                hasCurrent = false
            }
        }
    }
    return total + section + if (hasCurrent) current else 0L
}

/** Letters/digits of [text] (NFKC, lower case; ASCII English words kept atomic) with their [start, end) slice in [text]. */
internal class SpeechUnits(val keys: List<String>, val start: IntArray, val end: IntArray, val raw: List<String>)

private fun isAsciiAlpha(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

internal fun speechUnits(text: String): SpeechUnits {
    val keys = ArrayList<String>(text.length)
    val start = ArrayList<Int>(text.length)
    val end = ArrayList<Int>(text.length)
    val raw = ArrayList<String>(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val width = Character.charCount(cp)
        val k = Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKC).lowercase()
        if (k.isNotEmpty() && Character.isLetterOrDigit(k.codePointAt(0))) {
            if (k.length == 1 && k[0] in 'a'..'z') {
                var j = i + width
                while (j < text.length) {
                    val ncp = text.codePointAt(j)
                    val nw = Character.charCount(ncp)
                    val nk = Normalizer.normalize(String(Character.toChars(ncp)), Normalizer.Form.NFKC).lowercase()
                    if (nk.length == 1 && nk[0] in 'a'..'z') j += nw else break
                }
                val rawTok = text.substring(i, j)
                keys.add(Normalizer.normalize(rawTok, Normalizer.Form.NFKC).lowercase())
                start.add(i); end.add(j); raw.add(rawTok)
                i = j
                continue
            } else {
                keys.add(k); start.add(i); end.add(i + width); raw.add(text.substring(i, i + width))
            }
        }
        i += width
    }
    return SpeechUnits(keys, start.toIntArray(), end.toIntArray(), raw)
}

private fun isHan(unit: String): Boolean = unit.length == 1 && unit[0] in '㐀'..'鿿'
private fun isLatinWord(unit: String): Boolean = unit.isNotEmpty() && unit.all { it in 'a'..'z' }
private fun isTrueCamelName(tok: String): Boolean =
    tok.length >= 4 && tok[0] in 'A'..'Z' && tok.any { it in 'a'..'z' } && tok.drop(1).any { it in 'A'..'Z' }

private fun dedupAdjacent(list: List<String>): List<String> {
    if (list.size <= 1) return list
    val out = ArrayList<String>(list.size)
    for (item in list) if (out.isEmpty() || out.last() != item) out.add(item)
    return out
}

/** Index of the first trailing sentence mark, so an insertion at the very end goes before 「。」. */
internal fun trailingMarkStart(text: String): Int {
    var end = text.length
    while (end > 0 && (text[end - 1] in "，。？！、；：,.?!;: ")) end--
    return end
}
