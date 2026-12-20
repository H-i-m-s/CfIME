package com.kingzcheung.xime.service

import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.SpellingPatches

/**
 * 「语音纠错与专属词」(别人提的需求，默认关)：用户自己列的「错词 正词」，语音结果上屏前替换一次；
 * 单列写一个正词当作专属词，另外参与同音强纠、英文大小写规整与热词导出。
 *
 * 每行一条，两种写法：
 * - 双列替换(错词 正词)：有 =、＝、→、-> 或 Tab 时按它分开(错词里可以带空格)，否则按第一个空格分开。
 *   从左往右扫，同一位置先配最长的错词；换上去的字不再参与匹配，A→B、B→C 不会连成 A→C。
 * - 单列专属词(正词)：两个字符以上、不含分隔符与空白，只写一个词，不参与替换。
 *   纯汉字词按无声调拼音做同音强兜底(读拼音表，可选跟随输入法的模糊音设置)；
 *   含英文字母的词按整词、不区分大小写规整回词表里写的写法。
 *   空白仍是双列替换的分隔符，所以带空格的英文短语在这里会按「错词 正词」解析，不是专属词。
 * - 英文错词只在整词处替换，不分大小写(cat 不动 category)；中文没有词边界，按原样匹配。
 * - 只在识别器给出的原文上调用一次(预览和定稿同一套)，不会在已上屏的文字上重复替换。
 */
internal class VoiceCorrections private constructor(
    /** 两字以上的错词按前两个字分桶(长的在前)，单字错词另放；几百条同字开头的也只比同一桶。 */
    private val byPrefix: Map<Int, List<Pair<String, String>>>,
    private val single: Map<Char, Pair<String, String>>,
    /** 双列替换条数(不含单列专属词，也不含按词表写法自动规整的英文大小写)。 */
    val size: Int,
    /** 单列专属词(按词表顺序，同一个词写两次后写的算数)。 */
    val customTerms: List<String>,
) {
    /** 纯汉字单列专属词(2~12 字)参与识别后的同音强纠。 */
    private val cjkPhoneticTerms: List<String> =
        customTerms.filter { it.length in 2..MAX_PHONETIC_TERM_LEN && it.all(::isHan) }

    val hasPhoneticTerms: Boolean get() = cjkPhoneticTerms.isNotEmpty()

    /** 生效条数(双列替换 + 单列专属词)。 */
    val totalCount: Int get() = size + customTerms.size

    @Volatile private var phoneticCache: PhoneticCacheEntry? = null

    /**
     * [pinyinTable] 是汉字的带调读音表(为空或词表里没有纯汉字专属词时不做同音强纠)；
     * [fuzzy] 是输入法里开着的模糊音，决定两边读音归一到同一个写法。
     */
    fun apply(
        text: String,
        pinyinTable: HanziPinyin.Table? = null,
        fuzzy: Set<SpellingPatches.Fuzzy> = emptySet(),
    ): String {
        if (text.isEmpty()) return text
        val phonetic = if (cjkPhoneticTerms.isNotEmpty() && pinyinTable != null) phoneticIndexFor(pinyinTable, fuzzy) else null
        if (byPrefix.isEmpty() && single.isEmpty() && (phonetic == null || phonetic.byFirstSyllable.isEmpty())) return text

        var out: StringBuilder? = null
        var copied = 0
        var i = 0
        while (i < text.length) {
            val first = text[i].lowercaseChar()
            val hit = (if (i + 1 < text.length) byPrefix[key(first, text[i + 1])]?.firstOrNull { (wrong, _) -> matchesAt(text, i, wrong) } else null)
                ?: single[first]?.takeIf { matchesAt(text, i, it.first) }
            if (hit != null) {
                val wrongLength = hit.first.length
                // 自动大小写规整命中的是大小写不对的写法，已经写成词表里那样时原样留着。
                if (wrongLength != hit.second.length || !text.regionMatches(i, hit.second, 0, wrongLength, ignoreCase = false)) {
                    val sb = out ?: StringBuilder(text.length + 8).also { out = it }
                    sb.append(text, copied, i).append(hit.second)
                    copied = i + wrongLength
                }
                i += wrongLength
                continue
            }
            if (phonetic != null && isHan(text[i])) {
                val phoneticHit = phonetic.matchAt(text, i)
                if (phoneticHit != null) {
                    if (!text.regionMatches(i, phoneticHit, 0, phoneticHit.length)) {
                        val sb = out ?: StringBuilder(text.length + 8).also { out = it }
                        sb.append(text, copied, i).append(phoneticHit)
                        copied = i + phoneticHit.length
                    }
                    i += phoneticHit.length
                    continue
                }
            }
            i++
        }
        return out?.append(text, copied, text.length)?.toString() ?: text
    }

    private fun phoneticIndexFor(table: HanziPinyin.Table, fuzzy: Set<SpellingPatches.Fuzzy>): PhoneticIndex {
        val cached = phoneticCache
        if (cached != null && cached.table === table && cached.fuzzy == fuzzy) return cached.index
        val index = buildPhoneticIndex(cjkPhoneticTerms, table, fuzzy)
        phoneticCache = PhoneticCacheEntry(table, fuzzy, index)
        return index
    }

    private fun matchesAt(text: String, at: Int, wrong: String): Boolean {
        if (!text.regionMatches(at, wrong, 0, wrong.length, ignoreCase = wrong.any(::isLatin))) return false
        val end = at + wrong.length
        if (isLatin(wrong.first()) && at > 0 && isLatin(text[at - 1])) return false
        if (isLatin(wrong.last()) && end < text.length && isLatin(text[end])) return false
        return true
    }

    private class PhoneticCacheEntry(
        val table: HanziPinyin.Table,
        val fuzzy: Set<SpellingPatches.Fuzzy>,
        val index: PhoneticIndex,
    )

    private class PhoneticTerm(
        val word: String,
        val charReadings: List<Set<String>>,
    )

    /** 首音节分桶的同音词索引：桶里按词长降序、同长后写优先。 */
    private class PhoneticIndex(
        private val table: HanziPinyin.Table,
        private val fuzzy: Set<SpellingPatches.Fuzzy>,
        val byFirstSyllable: Map<String, List<PhoneticTerm>>,
    ) {
        fun matchAt(text: String, at: Int): String? {
            val firstReadings = readingsOf(text[at], table, fuzzy)
            if (firstReadings.isEmpty()) return null
            var best: String? = null
            var bestLen = 0
            for (syl in firstReadings) {
                val bucket = byFirstSyllable[syl] ?: continue
                for (term in bucket) {
                    val len = term.word.length
                    // bucket 按词长降序排好；短于已命中长度直接跳过。
                    if (len < bestLen) break
                    if (at + len > text.length) continue
                    if (matchesTerm(text, at, term)) {
                        if (len > bestLen) {
                            best = term.word
                            bestLen = len
                        }
                        break
                    }
                }
            }
            return best
        }

        /** 首字已经由分桶对上升读音，逐字比后面每个字是否有同一个读音；不跨标点、空格和非汉字。 */
        private fun matchesTerm(text: String, at: Int, term: PhoneticTerm): Boolean {
            for (k in 1 until term.word.length) {
                val ch = text[at + k]
                if (!isHan(ch)) return false
                val targetSet = term.charReadings[k]
                val observed = readingsOf(ch, table, fuzzy)
                if (observed.none { it in targetSet }) return false
            }
            return true
        }
    }

    companion object {
        private const val MAX_PHONETIC_TERM_LEN = 12
        private fun isLatinLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
        private fun isLatin(c: Char) = c.code < 128 && c.isLetterOrDigit()
        private fun isHan(c: Char) = c in '\u3400'..'\u4DBF' || c in '\u4E00'..'\u9FFF'
        private fun key(a: Char, b: Char) = (a.lowercaseChar().code shl 16) or b.lowercaseChar().code
        private val separators = listOf("->", "→", "=", "＝", "\t")

        /** One line → (错词, 正词), or null for a blank, single-column custom term, unsplittable or no-op line. */
        internal fun parseLine(line: String): Pair<String, String>? {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return null
            val sep = separators.mapNotNull { s -> trimmed.indexOf(s).takeIf { it > 0 }?.let { it to s.length } }.minByOrNull { it.first }
                ?: trimmed.indexOfFirst { it.isWhitespace() }.takeIf { it > 0 }?.let { it to 1 }
                ?: return null
            val wrong = trimmed.substring(0, sep.first).trim()
            val right = trimmed.substring(sep.first + sep.second).trim()
            return if (wrong.isEmpty() || right.isEmpty() || wrong == right) null else wrong to right
        }

        /**
         * 单列专属词行：一个词、两个字符以上、不含分隔符与空白(空白行归 [parseLine] 作「错词 正词」)。
         * 如 `赛博棚客`、`CJIME`、`GitHub`；带空格的英文短语会被 [parseLine] 当成双列替换。
         */
        internal fun parseCustomTerm(line: String): String? {
            val trimmed = line.trim()
            if (trimmed.length < 2) return null
            if (trimmed.any { it.isWhitespace() }) return null
            if (separators.any { it in trimmed }) return null
            return trimmed
        }

        /**
         * 提取词表里的正词(双列替换的右侧与单列专属词)，按词表顺序去重。
         * 在线热词、整句定稿热词、二次校正把关共用这一份。
         */
        internal fun extractHotwords(rules: String): List<String> {
            if (rules.isBlank()) return emptyList()
            val out = LinkedHashSet<String>()
            rules.lineSequence().forEach { line ->
                val pair = parseLine(line)
                if (pair != null) out.add(pair.second) else parseCustomTerm(line)?.let(out::add)
            }
            return out.toList()
        }

        fun parse(rules: String): VoiceCorrections {
            // 同一个错词或专属词写了两次，后写的算数。
            val pairs = LinkedHashMap<String, String>()
            val customs = LinkedHashSet<String>()
            rules.lineSequence().forEach { line ->
                val pair = parseLine(line)
                if (pair != null) {
                    pairs.remove(pair.first)
                    pairs[pair.first] = pair.second
                } else {
                    parseCustomTerm(line)?.let { term ->
                        customs.remove(term)
                        customs.add(term)
                    }
                }
            }
            val explicitCount = pairs.size
            // 含英文字母的单列专属词(如 CJIME、GitHub)：自动按整词、不区分大小写规整回词表里写的写法。
            // 同一个小写写法已在双列规则里当过错词时不再自动规整，显式双列优先。
            val explicitLower = pairs.keys.mapTo(HashSet()) { it.lowercase() }
            val autoCasing = LinkedHashMap<String, String>()
            for (term in customs) {
                if (term.any(::isLatinLetter)) {
                    val lower = term.lowercase()
                    if (lower !in explicitLower) {
                        autoCasing.remove(lower)
                        autoCasing[lower] = term
                    }
                }
            }
            // 双列替换排在前、自动大小写规整排在后：同长度同前缀时显式规则优先(稳定排序保持这个先后)。
            val exact = ArrayList<Pair<String, String>>(pairs.size + autoCasing.size)
            pairs.forEach { (wrong, right) -> exact += wrong to right }
            autoCasing.values.forEach { term -> exact += term to term }
            val (longer, short) = exact.partition { it.first.length > 1 }
            val byPrefix = longer.groupBy { key(it.first[0], it.first[1]) }
                .mapValues { (_, list) -> list.sortedByDescending { it.first.length } }
            return VoiceCorrections(byPrefix, short.associateBy { it.first[0].lowercaseChar() }, explicitCount, customs.toList())
        }

        private val EMPTY = VoiceCorrections(emptyMap(), emptyMap(), 0, emptyList())
        @Volatile private var cache: Pair<String, VoiceCorrections> = "" to EMPTY

        /** Parsed once per list text; every partial result reuses it. */
        fun of(rules: String): VoiceCorrections {
            val current = cache
            if (current.first == rules) return current.second
            return parse(rules).also { cache = rules to it }
        }

        private fun buildPhoneticIndex(
            terms: List<String>,
            table: HanziPinyin.Table,
            fuzzy: Set<SpellingPatches.Fuzzy>,
        ): PhoneticIndex {
            // 倒序遍历使后写的同长同音词排在前面(后写优先)，再按词长降序稳定排序。
            val compiled = ArrayList<PhoneticTerm>(terms.size)
            for (idx in terms.lastIndex downTo 0) {
                val word = terms[idx]
                val readings = ArrayList<Set<String>>(word.length)
                var valid = true
                for (ch in word) {
                    val r = readingsOf(ch, table, fuzzy)
                    if (r.isEmpty()) {
                        valid = false
                        break
                    }
                    readings += r
                }
                if (valid) compiled += PhoneticTerm(word, readings)
            }
            val buckets = HashMap<String, MutableList<PhoneticTerm>>()
            for (term in compiled) {
                for (firstSyl in term.charReadings[0]) {
                    buckets.getOrPut(firstSyl) { ArrayList() }.add(term)
                }
            }
            val sorted = buckets.mapValues { (_, list) -> list.sortedByDescending { it.word.length } }
            return PhoneticIndex(table, fuzzy, sorted)
        }

        /** 按输入法开着的模糊音把音节归一到同一个写法，两边归一后相等就算同音。 */
        internal fun canonicalSyllable(syllable: String, fuzzy: Set<SpellingPatches.Fuzzy>): String {
            if (fuzzy.isEmpty() || syllable.isEmpty()) return syllable
            var s = syllable
            if (SpellingPatches.Fuzzy.Z in fuzzy && s.startsWith("zh")) s = "z" + s.substring(2)
            if (SpellingPatches.Fuzzy.C in fuzzy && s.startsWith("ch")) s = "c" + s.substring(2)
            if (SpellingPatches.Fuzzy.S in fuzzy && s.startsWith("sh")) s = "s" + s.substring(2)
            if (SpellingPatches.Fuzzy.RL in fuzzy && s.startsWith("r")) s = "l" + s.substring(1)
            if (SpellingPatches.Fuzzy.NL in fuzzy && s.startsWith("l")) s = "n" + s.substring(1)
            if (SpellingPatches.Fuzzy.FH in fuzzy && s.startsWith("f")) s = "h" + s.substring(1)
            if (SpellingPatches.Fuzzy.IAN in fuzzy && s.endsWith("iang")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.UAN in fuzzy && s.endsWith("uang")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.AN in fuzzy && s.endsWith("ang") &&
                !(s.endsWith("iang") || s.endsWith("uang"))) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.EN in fuzzy && s.endsWith("eng")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.IN in fuzzy && s.endsWith("ing")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.UV in fuzzy && (s == "lv" || s == "nv")) s = s[0] + "u"
            return s
        }

        /** 一个字的读音(带调、多音用 / 隔开) → 无声调、ü 记成 v 的候选音节，按模糊音归一。 */
        private fun readingsOf(ch: Char, table: HanziPinyin.Table, fuzzy: Set<SpellingPatches.Fuzzy>): Set<String> {
            val raw = table.lookup(ch.code) ?: return emptySet()
            val out = LinkedHashSet<String>(2)
            for (part in raw.split('/')) {
                val clean = PhraseReadings.normalize(part) ?: continue
                out.add(canonicalSyllable(clean, fuzzy))
            }
            return out
        }
    }
}
