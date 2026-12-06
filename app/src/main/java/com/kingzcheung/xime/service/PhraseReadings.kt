package com.kingzcheung.xime.service

import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.PhraseMatchPreferences

/**
 * 没填编码的「我的短语」按读音进候选：打全拼（hongjinbao）和打缩写（hjb）都由同一套推进认出来。
 * 判定不替短语选读音：一个字有哪几个读音，就都算它的候选码，重（zhòng/chóng）两个音都能打出来。
 *
 * 比对是反过来的：不先切分用户打进来的串，而是拿短语每个字的候选码去消耗输入。
 * 状态是「匹配完前 j 个字之后，输入消耗到哪个位置」；某个位置的码正好把输入用完，就是命中。
 * 短语的字全消耗完是完整命中，一律给；还差字的（或最后一个字只打了半截的）是前缀命中，
 * 要按这条轨道打全要的字母数过门槛，排在完整命中之后。
 *
 * 每个字有两套码，分开推进、不混着用：完整读音一套（双拼方案下换成双拼码），首字母一套。
 * 缩写的每个字都是首字母，全拼的每个字都是完整读音；混着打（hongjinb）不是用户认的打法，不给。
 *
 * 性能：候选码在文件变化时一次算好（见 [com.kingzcheung.xime.service.NoCodePhrases]），这里按键时不读读音表、
 * 不建表，推进只用预先定长的数组，不分配集合。
 */
internal object PhraseReadings {
    /** 候选栏一次最多给几条，和编码短语同一条线。 */
    const val LIMIT = 3

    /**
     * 一条短语拆好的码：[full] 是每个字的完整码（全拼读音，或双拼方案下的双拼码），[initial] 是每个字的首字母码。
     * 两个数组一一对齐，标点、空白和读音表里没有的字不占元素（不参与比对）。
     * [fullLength]、[initialLength] 是各自轨道上把这条短语打全要多少字母（每字取最短的那个码），
     * 编译时算好：前缀命中时要拿它去和门槛比。
     */
    internal class Phrase(
        val word: String,
        val full: Array<Array<String>>,
        val initial: Array<Array<String>>,
        val fullLength: Int,
        val initialLength: Int,
    )

    /**
     * 读音归一：去掉声调符号，ü 写成 v（女 nǚ → nv，不是 nu，否则打 lv、nv 永远对不上），转小写。
     * 归一后不是纯字母（空串、怪符号）返回 null：这条读音不用。
     */
    fun normalize(reading: String): String? {
        if (reading.isEmpty()) return null
        val sb = StringBuilder(reading.length)
        for (c in reading) {
            val base = when (c) {
                'ā', 'á', 'ǎ', 'à' -> 'a'
                'ē', 'é', 'ě', 'è', 'ê' -> 'e'
                'ī', 'í', 'ǐ', 'ì' -> 'i'
                'ō', 'ó', 'ǒ', 'ò' -> 'o'
                'ū', 'ú', 'ǔ', 'ù' -> 'u'
                'ü', 'ǖ', 'ǘ', 'ǚ', 'ǜ' -> 'v'
                'ń', 'ň', 'ǹ' -> 'n'
                'ḿ' -> 'm'
                // 有的行用分开写的声调符号（U+0300 等），跟着前一个字母走，这里丢掉。
                in '\u0300'..'\u036F' -> null
                else -> c.lowercaseChar()
            } ?: continue
            if (base !in 'a'..'z') return null
            sb.append(base)
        }
        return sb.toString().takeIf { it.isNotEmpty() }
    }

    /** 一个字的读音串（形如 "zhòng/chóng"、"líng"）拆成归一后的几个读音，去重、保序。 */
    fun readings(group: String): List<String> {
        val out = ArrayList<String>(2)
        for (part in group.split('/')) {
            val reading = normalize(part) ?: continue
            if (reading !in out) out.add(reading)
        }
        return out
    }

    /**
     * 把短语拆成每个字的候选码。[scheme] 为空是全拼（完整码就是归一后的读音），否则完整码换成这套双拼的编码，
     * 换不出来的读音跳过；首字母两套方案下都是单键。字母、数字本身当一个码，其余字符跳过。
     */
    fun compile(words: List<String>, table: HanziPinyin.Table, scheme: DoublePinyinScheme?): List<Phrase> {
        val out = ArrayList<Phrase>(words.size)
        for (raw in words) {
            val word = raw.trim()
            if (word.isEmpty()) continue
            val full = ArrayList<Array<String>>(word.length)
            val initial = ArrayList<Array<String>>(word.length)
            var index = 0
            while (index < word.length) {
                val codePoint = word.codePointAt(index)
                index += Character.charCount(codePoint)
                val group = table.lookup(codePoint)
                if (group != null) {
                    val readings = readings(group)
                    if (readings.isEmpty()) continue
                    val fullCodes = if (scheme == null) readings else readings.mapNotNull { scheme.code(it) }
                    val initialCodes = readings.map { it.substring(0, 1) }.distinct()
                    if (fullCodes.isEmpty() && initialCodes.isEmpty()) continue
                    full.add(fullCodes.distinct().toTypedArray())
                    initial.add(initialCodes.toTypedArray())
                } else if (codePoint < 0x80 && (codePoint.toChar() in 'a'..'z' || codePoint.toChar() in 'A'..'Z' ||
                        codePoint.toChar() in '0'..'9')) {
                    val code = codePoint.toChar().lowercaseChar().toString()
                    full.add(arrayOf(code))
                    initial.add(arrayOf(code))
                }
                // 其余的（标点、空白、读音表里没有的字）跳过：不占输入。
            }
            if (full.isEmpty()) continue
            out.add(Phrase(word, full.toTypedArray(), initial.toTypedArray(),
                trackLength(full), trackLength(initial)))
        }
        return out
    }

    /** 这条轨道打全要多少字母：每个字取最短的那个码。 */
    private fun trackLength(codes: ArrayList<Array<String>>): Int {
        var total = 0
        for (perChar in codes) {
            var shortest = Int.MAX_VALUE
            for (code in perChar) if (code.length < shortest) shortest = code.length
            if (shortest != Int.MAX_VALUE) total += shortest
        }
        return total
    }

    /**
     * 输入 [typed]（已归一成小写字母）命中的短语，最多 [limit] 条：
     * 输入被完全消耗的在前，其中消耗的字多的在前，一样多的按短语在文件里的先后。
     * [taken] 里已经有的内容（引擎候选、编码短语）不给。
     * 完整命中（短语的字全消耗完）不看门槛；前缀命中（还差字，或最后一个字只打了半截）要过门槛：
     * 已打位数对这条轨道打全要的字母数，见 [PhraseMatchPreferences.reached]。
     */
    fun matching(
        typed: String,
        threshold: Int,
        phrases: List<Phrase>,
        taken: Set<String>,
        limit: Int = LIMIT,
    ): List<String> {
        if (typed.isEmpty() || limit <= 0) return emptyList()
        // 同一个输入串的推进状态不能两条线程同时改：中文那条在键处理线程、数字那条在主线程、
        // 英文联想那条在后台线程，所以每个线程各拿一个。
        val matcher = matchers.get()
        matcher.begin(typed, threshold)
        val cap = minOf(limit, PhraseReadings.LIMIT)
        val chosen = matcher.chosen
        val scores = matcher.scores
        var count = 0
        for (i in phrases.indices) {
            val phrase = phrases[i]
            if (phrase.word in taken) continue
            var duplicate = false
            var k = 0
            while (k < count) {
                if (phrases[chosen[k]].word == phrase.word) {
                    duplicate = true
                    break
                }
                k++
            }
            if (duplicate) continue
            val score = matcher.match(phrase)
            if (score == 0) continue
            var at = count
            k = 0
            while (k < count) {
                if (better(score, i, scores[k], chosen[k])) {
                    at = k
                    break
                }
                k++
            }
            if (at >= cap) continue
            var m = minOf(count, cap - 1)
            while (m > at) {
                chosen[m] = chosen[m - 1]
                scores[m] = scores[m - 1]
                m--
            }
            chosen[at] = i
            scores[at] = score
            if (count < cap) count++
        }
        return List(count) { phrases[chosen[it]].word }
    }

    /** 名次比较：完整命中在前，然后消耗的字多的在前，一样多按文件里的先后。 */
    private fun better(score: Int, index: Int, otherScore: Int, otherIndex: Int): Boolean {
        val complete = score and 1
        val otherComplete = otherScore and 1
        if (complete != otherComplete) return complete > otherComplete
        val chars = score shr 1
        val otherChars = otherScore shr 1
        if (chars != otherChars) return chars > otherChars
        return index < otherIndex
    }

    /** 每条调用线程各一个实例（键处理线程、主线程、英文联想那条后台线程），缓冲随输入长度长一次，之后复用。 */
    private val matchers = object : ThreadLocal<Matcher>() {
        override fun initialValue(): Matcher = Matcher()
    }

    /**
     * 逐字推进：每一层是「消耗到哪些位置」。位置一律算作输入串上的下标，命中时位置正好等于输入长度。
     * 返回 0＝没命中；否则高位的部分是消耗的字数，最低位是「短语的字全消耗完了」。
     */
    private class Matcher {
        private var typed: String = ""
        private var typedLength = 0
        private var threshold = 0
        private var current = IntArray(8)
        private var next = IntArray(8)

        /** 选中结果（位置 + 名次），和输入缓冲一样复用，每次匹配不新建。 */
        val chosen = IntArray(LIMIT)
        val scores = IntArray(LIMIT)

        /** 每层去重用：marks[位置] == layer 表示本层已经有了这个位置。 */
        private var marks = IntArray(8)
        private var layer = 0

        fun begin(typed: String, threshold: Int) {
            this.typed = typed
            typedLength = typed.length
            this.threshold = threshold
            val size = typedLength + 2
            // 层号每层自增，用来给位置去重；跑到很大时清零一次，别溢出。
            if (layer > Int.MAX_VALUE - 1_000_000) {
                marks.fill(0)
                layer = 0
            }
            if (current.size < size) {
                current = IntArray(size)
                next = IntArray(size)
                marks = IntArray(size)
                layer = 0
            }
        }

        fun match(phrase: Phrase): Int {
            var best = 0
            // 输入比这条轨道打全还长：永远消耗不完，整条轨道跳过。
            if (typedLength <= phrase.fullLength) {
                val full = track(phrase.full, phrase.fullLength)
                if (full > best) best = full
            }
            if (typedLength <= phrase.initialLength) {
                val initial = track(phrase.initial, phrase.initialLength)
                if (initial > best) best = initial
            }
            return best
        }

        /** [total] 是这条轨道上打全要多少字母，前缀命中拿它和门槛比。 */
        private fun track(codes: Array<Array<String>>, total: Int): Int {
            var count = 1
            current[0] = 0
            var best = 0
            var j = 0
            while (j < codes.size && count > 0) {
                layer++
                var nextCount = 0
                val perChar = codes[j]
                var i = 0
                while (i < count) {
                    val pos = current[i]
                    val remain = typedLength - pos
                    var k = 0
                    while (k < perChar.size) {
                        val code = perChar[k]
                        val length = code.length
                        if (remain >= length) {
                            if (typed.regionMatches(pos, code, 0, length)) {
                                val to = pos + length
                                if (marks[to] != layer) {
                                    marks[to] = layer
                                    next[nextCount++] = to
                                }
                                if (to == typedLength) {
                                    val chars = j + 1
                                    // 短语的字全消耗完了就是打全了（不管走完整码还是首字母码），一律给；
                                    // 还差字的是前缀，拿这条轨道打全要的字母数和门槛比。
                                    val complete = chars == codes.size
                                    if (complete || PhraseMatchPreferences.reached(typedLength, total, threshold)) {
                                        val score = (chars shl 1) or (if (complete) 1 else 0)
                                        if (score > best) best = score
                                    }
                                }
                            }
                        } else if (remain > 0 && typed.regionMatches(pos, code, 0, remain) &&
                            PhraseMatchPreferences.reached(typedLength, total, threshold)) {
                            // 最后一个字只打了半截：输入被完全消耗，也是前缀命中，排在完整命中之后。
                            val score = (j + 1) shl 1
                            if (score > best) best = score
                        }
                        k++
                    }
                    i++
                }
                val swap = current
                current = next
                next = swap
                count = nextCount
                j++
            }
            return best
        }
    }
}
