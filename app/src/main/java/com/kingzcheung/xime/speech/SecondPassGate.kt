package com.kingzcheung.xime.speech

import java.io.File
import java.text.Normalizer

/**
 * 二次校正把关：第二遍（SenseVoice / X-ASR）只在它改动的汉字通过词组模型检查时才替换第一遍（流式预览）。
 *
 * 两遍文字按字对齐，逐处看第二遍改了哪些字。同样字数、只改汉字的地方，在左右各 [CONTEXT] 个字的上下文里，
 * 用九键词组模型（词三元，按最好的分词）给两种写法打分：第二遍多出模型没见过的词，或分数比第一遍低（低过
 * [MARGIN]），这一处就换回第一遍的字。数字、英文、增字漏字照旧采用第二遍。第二遍的标点和断句保持不变。
 * 词组模型没装时不把关（与以前相同）。
 *
 * 打分之前先过三道高危分歧保护：[knownTerms] 里的个人专名被改错、数字串丢位（1.16 变 1.6）、否定词被删空，
 * 这三种改动不经词组模型，直接保留第一遍。
 */
internal class SecondPassGate(
    private val model: WordLanguageModel,
    private val knownTerms: Set<String> = emptySet(),
) {
    /** 第二遍文字，被否决的改动换回第一遍的字。 */
    fun merge(first: String, second: String): String {
        if (first.isBlank() || second.isBlank()) return second
        val f = units(first); val s = units(second)
        val changes = diffRegions(f.keys, s.keys)
        if (changes.isEmpty()) return second
        val keepFirst = changes.filter { r -> !acceptSecond(f.keys, s.keys, r) }
        if (keepFirst.isEmpty()) return second
        val out = StringBuilder(); var pos = 0
        for (r in keepFirst) {
            val (a0, a1) = if (r.s1 > r.s0) s.at[r.s0] to s.at[r.s1 - 1] + 1
                else (if (r.s0 < s.at.size) s.at[r.s0] else trailingMarks(second)).let { it to it }
            out.append(second, pos, a0)
            if (r.f1 > r.f0) out.append(first, f.at[r.f0], f.at[r.f1 - 1] + 1)
            pos = a1
        }
        out.append(second, pos, second.length)
        return out.toString()
    }

    private fun acceptSecond(f: List<String>, s: List<String>, r: Region): Boolean {
        val firstSpan = f.subList(r.f0, r.f1); val secondSpan = s.subList(r.s0, r.s1)
        // 1. 已知个人专名保护：首遍已精确命中个人词库/纠错词（如 CJIME、Rime、首道双拼），
        //    而二遍将其截断或改错成未知词（如 CJIM、手到双拼），直接保留首遍。
        if (knownTerms.isNotEmpty() && protectsKnownTerm(f, s, r)) return false

        // 2. 数字截断与等价格式区分：
        //    - 「三 <-> 3」「十五 <-> 15」等值规范化直接放行；
        //    - 在数字/版本号串中丢掉数字位（如 1.16 -> 1.6、2026 -> 206、v16 -> v1）则保护首遍。
        val firstNum = parseSimpleNumber(firstSpan)
        val secondNum = parseSimpleNumber(secondSpan)
        if (firstNum != null && secondNum != null && firstNum == secondNum) return true
        if (secondSpan.isEmpty() && firstSpan.isNotEmpty() && firstSpan.all(::isAsciiDigit) &&
            hasAdjacentDigit(s, r.s0, r.s1)) {
            return false
        }

        // 3. 否定词丢失保护：首遍出现「不/没/别/不要/没有」等否定词、二遍直接删空时，
        //    除非二遍在词组模型上明显更通顺（高出 NEGATION_DROP_MARGIN），否则保留首遍否定。
        if (secondSpan.isEmpty() && firstSpan.isNotEmpty() && firstSpan.joinToString("") in NEGATION_DROPS) {
            val left = s.subList(maxOf(0, r.s0 - CONTEXT), r.s0).filter(::isHan).joinToString("")
            val right = s.subList(r.s1, minOf(s.size, r.s1 + CONTEXT)).filter(::isHan).joinToString("")
            val a = score(left + right)
            val b = score(left + firstSpan.joinToString("") + right)
            return a.unseen <= b.unseen && a.logp > b.logp + NEGATION_DROP_MARGIN
        }

        // 其余数字（SenseVoice 的数字转写）、英文：没有可比的中文词，信第二遍。
        if ((firstSpan + secondSpan).any { !isHan(it) }) return true
        // 增字、漏字：字数听第二遍的（离线模型数字数比流式准；只比同样字数的写法）。
        if (firstSpan.size != secondSpan.size) return true
        val left = s.subList(maxOf(0, r.s0 - CONTEXT), r.s0).filter(::isHan).joinToString("")
        val right = s.subList(r.s1, minOf(s.size, r.s1 + CONTEXT)).filter(::isHan).joinToString("")
        val a = score(left + secondSpan.joinToString("") + right)
        val b = score(left + firstSpan.joinToString("") + right)
        // 两个不同的纯中文数字词互换（如 十五 -> 五十）时要求二遍高出明显余量才改。
        val margin = if (firstNum != null && secondNum != null && firstNum != secondNum) -NUMBER_FLIP_MARGIN else MARGIN
        return a.unseen <= b.unseen && a.logp >= b.logp - margin
    }

    private fun protectsKnownTerm(f: List<String>, s: List<String>, r: Region): Boolean {
        if (r.f1 <= r.f0) return false
        // 情况 A：ASCII 字母数字连续词（例如首遍 CJIME、二遍 CJIM）。
        if (f.subList(r.f0, r.f1).any(::isAsciiAlnum)) {
            var fs = r.f0; while (fs > 0 && isAsciiAlnum(f[fs - 1])) fs--
            var fe = r.f1; while (fe < f.size && isAsciiAlnum(f[fe])) fe++
            val fToken = f.subList(fs, fe).joinToString("")
            if (fToken in knownTerms) {
                var ss = r.s0; while (ss > 0 && isAsciiAlnum(s[ss - 1])) ss--
                var se = r.s1; while (se < s.size && isAsciiAlnum(s[se])) se++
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
    internal fun score(text: String): Score {
        val n = text.length
        if (n == 0) return Score(0.0, 0)
        val ids = HashMap<String, Int>()
        fun id(w: String) = ids.getOrPut(w) { model.id(w) }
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
                        h1 == START -> model.unigram(w)
                        h2 == START -> model.bigram(h1, w)
                        else -> model.trigram(h2, h1, w)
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
        /** 上下文字数和分数余量：2026-11-05 评论句带噪合成语音测评选定（docs/development/asr-second-pass-gate.md）。 */
        const val CONTEXT = 4
        const val MARGIN = 0.0
        private const val NEGATION_DROP_MARGIN = 2.5
        private const val NUMBER_FLIP_MARGIN = 0.8
        private const val BEAM = 4
        private const val MAX_WORD = 6
        private const val UNSEEN_PENALTY = -4.0
        private const val START = -2
        private val NEGATION_DROPS = setOf("不", "没", "别", "未", "勿", "不要", "没有", "不能", "不是", "不会", "不行")

        @Volatile private var cached: Pair<String, SecondPassGate>? = null

        /**
         * rime/t9_ngram.lm（九键词组模型，完整或精简版）；没装或读不了时为 null，二次校正照旧。
         *
         * [context] 给了才取已知专名（语音纠错词、英文记忆、中文词频，最多 16 条），隐私会话里保持空集。
         * 缓存键把这些输入都算进去，任何一项变了就重建。
         */
        fun forFiles(filesDir: File, context: android.content.Context? = null): SecondPassGate? {
            val file = File(filesDir, "rime/t9_ngram.lm")
            if (!file.isFile) return null
            val rimeDir = File(filesDir, "rime")
            // 隐私会话不碰个人词表：无痕（手动/密码框/剪贴板搜索）或用户手动开启的无痕。
            val privateSession = context != null && (
                com.kingzcheung.xime.settings.IncognitoState.active ||
                    com.kingzcheung.xime.settings.SettingsPreferences.isIncognito(context)
                )
            val rules = if (!privateSession && context != null) {
                com.kingzcheung.xime.settings.SettingsPreferences.getSttCorrectionsText(context)
            } else ""
            val enFile = File(rimeDir, com.kingzcheung.xime.settings.EnglishWordMemory.FILE_NAME)
            val zhFile = File(rimeDir, "cyime_zh_word_freq.txt")
            val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}|" +
                "$privateSession|${rules.hashCode()}|${enFile.lastModified()}|${zhFile.lastModified()}"
            cached?.let { if (it.first == key) return it.second }
            val knownTerms = if (privateSession) emptySet() else {
                OnlineSpeechApi.buildVolcengineContext(
                    rimeUserDir = rimeDir,
                    voiceCorrectionRules = rules,
                    textBeforeCursor = "",
                    useHotwords = true,
                    useDialogContext = false,
                    privateSession = false,
                ).first.map { it.lowercase(java.util.Locale.US) }.toSet()
            }
            return runCatching { SecondPassGate(WordNgram.open(file), knownTerms) }.getOrNull()?.also { cached = key to it }
        }
    }
}

private fun isAsciiDigit(unit: String): Boolean = unit.length == 1 && unit[0] in '0'..'9'
private fun isAsciiAlnum(unit: String): Boolean = unit.length == 1 && (unit[0] in 'a'..'z' || unit[0] in '0'..'9')

private fun isNumericUnit(unit: String): Boolean = isAsciiDigit(unit) || unit == "."

private fun hasAdjacentDigit(units: List<String>, s0: Int, s1: Int): Boolean =
    (s0 > 0 && isNumericUnit(units[s0 - 1])) || (s1 < units.size && isNumericUnit(units[s1]))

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

/** Letters and digits of [text] (NFKC, lower case) with their index in [text]. */
private class Units(val keys: List<String>, val at: IntArray)

private fun units(text: String): Units {
    val keys = ArrayList<String>(text.length); val at = ArrayList<Int>(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val width = Character.charCount(cp)
        val k = Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKC).lowercase()
        // 数字串里的小数点也是一个对齐单元，否则 1.16 与 1.6 对不齐，丢位的那个 1 看不出是在数字中间被删的。
        val isDecimalPoint = k == "." && i > 0 && i + 1 < text.length &&
            text[i - 1] in '0'..'9' && text[i + 1] in '0'..'9'
        if (k.isNotEmpty() && (Character.isLetterOrDigit(k.codePointAt(0)) || isDecimalPoint)) {
            keys.add(k); at.add(i)
        }
        i += width
    }
    return Units(keys, at.toIntArray())
}

private fun isHan(unit: String): Boolean = unit.length == 1 && unit[0] in '㐀'..'鿿'

/** Index of the first trailing sentence mark, so an insertion at the very end goes before 「。」. */
private fun trailingMarks(text: String): Int {
    var end = text.length
    while (end > 0 && (text[end - 1] in "，。？！、；：,.?!;: ")) end--
    return end
}

internal data class Region(val f0: Int, val f1: Int, val s0: Int, val s1: Int)

/** Maximal differing spans between [a] (first pass) and [b] (second pass), from one Levenshtein alignment. */
internal fun diffRegions(a: List<String>, b: List<String>): List<Region> {
    val n = a.size; val m = b.size
    val d = Array(n + 1) { IntArray(m + 1) }
    for (i in 0..n) d[i][0] = i
    for (j in 0..m) d[0][j] = j
    for (i in 1..n) for (j in 1..m)
        d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
    val ops = CharArray(n + m); var k = 0
    var i = n; var j = m
    while (i > 0 || j > 0) {
        if (i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1) {
            ops[k++] = if (a[i - 1] == b[j - 1]) '=' else 'S'; i--; j--
        } else if (i > 0 && d[i][j] == d[i - 1][j] + 1) { ops[k++] = 'D'; i-- }
        else { ops[k++] = 'I'; j-- }
    }
    val out = mutableListOf<Region>()
    var ai = 0; var bi = 0; var startA = -1; var startB = -1
    for (x in k - 1 downTo 0) {
        val op = ops[x]
        if (op == '=') {
            if (startA >= 0) { out += Region(startA, ai, startB, bi); startA = -1 }
            ai++; bi++; continue
        }
        if (startA < 0) { startA = ai; startB = bi }
        if (op == 'S' || op == 'D') ai++
        if (op == 'S' || op == 'I') bi++
    }
    if (startA >= 0) out += Region(startA, ai, startB, bi)
    return out
}
