package com.kingzcheung.xime.radical

import com.kingzcheung.xime.settings.DoublePinyinScheme
import java.util.Arrays

/**
 * 双拼用户的拆字索引与显示编码。
 *
 * 拆字表收录的是全拼部件码（bai'shao），双拼用户按的却是自己那套双拼的键（小鹤 bd'uc）：
 * 这里按 [DoublePinyinScheme.code] 给每个部件音节换键，建一份按键查询的索引，并把用户按的双拼键串
 * 换成编码栏该显示的串。跟 [RadicalPreeditFormat] 一样是纯 JVM 逻辑（不碰 Android），规则由单测直接核对。
 *
 * 两处双拼特有的地方：
 * - 一个双拼码可能对应多个音节（如首道双拼 dk = den / dia），所以「码 → 音节」是列表，索引里一个键也挂多个条目；
 * - 某个部件音节换不出双拼码（不是标准音节）的条目直接不进双拼索引，不拿半截码硬拼：拼出来的码指向的不是这个字。
 */

/** 双拼拆字的一条：字、原全拼带点部件码（首选条目要按它显示全拼读音）、双拼带点码（排序和双拼原码显示用），以及词典权重。 */
internal data class RadicalDoublePinyinEntry(
    val text: String,
    val fullDottedCode: String,
    val dpDotted: String,
    val weight: Int = 0,
)

/**
 * 一套双拼方案的拆字索引：连写双拼码（bd + uc → bduc）→ 条目（保持原表顺序），外加排好序的键数组供前缀查。
 * 建好后只读，查询可在任意线程做。
 */
internal class RadicalDoublePinyinIndex(
    internal val exact: Map<String, List<RadicalDoublePinyinEntry>>,
    internal val sortedKeys: Array<String>,
)

/**
 * 一套双拼方案的三张查表：音节 → 双拼码、双拼码 → 音节（按 [DoublePinyinScheme.SYLLABLES] 的常用顺序）、
 * 翘舌声母的键位。遍历一遍音节表建好，索引构建和编码显示共用。
 *
 * 只缓存最近一套方案：一次拆字只用一套，换方案再建一次（几百个音节，开销可以忽略，内存只占一份）。
 */
internal class DoublePinyinCodeTable(val scheme: DoublePinyinScheme) {
    val codeBySyllable: Map<String, String> = HashMap<String, String>().apply {
        for (syllable in DoublePinyinScheme.SYLLABLES) scheme.code(syllable)?.let { put(syllable, it) }
    }

    // 必须按 SYLLABLES 的顺序遍历：同码的多个音节里取第一个时，要取较常用的那个。
    val syllablesByCode: Map<String, List<String>> = HashMap<String, MutableList<String>>().apply {
        for (syllable in DoublePinyinScheme.SYLLABLES) {
            val code = codeBySyllable[syllable] ?: continue
            getOrPut(code) { ArrayList() } += syllable
        }
    }

    /** 键 → 翘舌声母（zh / ch / sh），单个键的显示用。 */
    val initialByKey: Map<Char, String> = scheme.initials.entries.associate { (initial, key) -> key to initial }

    companion object {
        @Volatile
        private var cached: DoublePinyinCodeTable? = null

        /** 该方案的查表；方案换过（自定义方案改了键位，数据类不相等了）就重建。 */
        fun of(scheme: DoublePinyinScheme): DoublePinyinCodeTable {
            cached?.takeIf { it.scheme == scheme }?.let { return it }
            return DoublePinyinCodeTable(scheme).also { cached = it }
        }
    }
}

/**
 * 给拆字条目建一套双拼索引：每个条目的全拼带点部件码按音节换成本方案的键（bai'shao → bd'uc），
 * 所有音节都换得出才收进索引。键是去掉撇号的连写双拼码，同键下保留原表顺序（原表已经按权重排好）。
 */
internal fun buildDoublePinyinIndex(entries: List<RadicalCodedText>, scheme: DoublePinyinScheme): RadicalDoublePinyinIndex {
    val codes = DoublePinyinCodeTable.of(scheme).codeBySyllable
    val exact = HashMap<String, MutableList<RadicalDoublePinyinEntry>>()
    val dpCodes = ArrayList<String>(4)
    for (entry in entries) {
        dpCodes.clear()
        var complete = entry.dottedCode.isNotEmpty()
        for (syllable in entry.dottedCode.split('\'')) {
            val code = codes[syllable]
            if (code == null) {
                complete = false
                break
            }
            dpCodes += code
        }
        if (!complete) continue
        val dpDotted = dpCodes.joinToString("'")
        exact.getOrPut(dpCodes.joinToString("")) { ArrayList() } +=
            RadicalDoublePinyinEntry(entry.text, entry.dottedCode, dpDotted, entry.weight)
    }
    val keys = exact.keys.toTypedArray()
    // 排序与下面的二分查找都用 String 的自然顺序（码里只有小写字母和分号），两处必须同一个比较规则。
    Arrays.sort(keys)
    return RadicalDoublePinyinIndex(exact, keys)
}

/**
 * 按用户打的双拼键串（含撇号、分号）查双拼索引，最多 [limit] 条。
 *
 * 规则与全拼那条路同一套：去掉撇号的连写码先查精确键，查不到再按它当前缀找（打到一半也能出候选）；
 * 用户显式打了撇号时，双拼带点码与它前缀吻合的条目排前面，其余条目保留在后面，不丢任何同键候选。
 */
internal fun queryDoublePinyinIndex(
    index: RadicalDoublePinyinIndex,
    rawCode: String,
    limit: Int,
): List<RadicalDoublePinyinEntry> {
    if (limit <= 0) return emptyList()
    val flat = rawCode.replace("'", "")
    if (flat.isEmpty()) return emptyList()
    val exact = index.exact[flat]
    val hits: List<RadicalDoublePinyinEntry> = when {
        exact == null -> prefixDoublePinyinHits(index, flat, limit)
        exact.size <= limit -> exact
        else -> exact.subList(0, limit)
    }
    if (hits.isEmpty()) return emptyList()
    return rankByDottedPrefix(hits, rawCode) { it.dpDotted }
}

/** 用户打的双拼键串是不是某个精确键（去掉撇号后直接命中索引）；控制器据此区分精确/前缀排序规则。 */
internal fun isExactDoublePinyinQuery(index: RadicalDoublePinyinIndex, rawCode: String): Boolean =
    index.exact.containsKey(rawCode.replace("'", ""))

/** 前缀查：[sortedKeys] 二分找第一个不小于 [flat] 的键，从那儿往后扫到键不再以它开头，收集到 [limit] 条为止。 */
private fun prefixDoublePinyinHits(
    index: RadicalDoublePinyinIndex,
    flat: String,
    limit: Int,
): List<RadicalDoublePinyinEntry> {
    val hits = ArrayList<RadicalDoublePinyinEntry>()
    var position = Arrays.binarySearch(index.sortedKeys, flat)
    if (position < 0) position = -position - 1
    while (position < index.sortedKeys.size && hits.size < limit) {
        val key = index.sortedKeys[position]
        if (!key.startsWith(flat)) break
        for (entry in index.exact.getValue(key)) {
            if (hits.size >= limit) break
            hits += entry
        }
        position++
    }
    return hits
}

/**
 * 双拼拆字的显示编码（编码栏、输入框组合区、展开页同一串）。
 *
 * [rawInput] 是用户按下的双拼键串（含自己打的撇号、分号）。先按撇号分段，段内每两键切一个音节：
 * 双拼一字两键，用户自己划的边界不留（分词只按两个一组），落单的最后 1 键单独成段（还没打完的音节）。
 *
 * [rawDoublePinyinPreedit] 为 true（保留双拼原码，默认）：把两键一组用撇号隔开（hoho → ho'ho）。
 * 为 false（显示全拼）：每两键换回它的全拼音节，用撇号隔开（hoho → huo'huo）。同一个双拼码对应几个音节时，
 * 优先用首选条目的全拼部件码 [topFullDottedCode] 同位置的那个音节（候选是哪个字就显示哪个读音），
 * 其次取音节表里较常用的那个；单个键显示它对应的翘舌声母（v → zh），查不到就原样显示。
 * 换不出音节的段原样留着，不崩也不吞用户按过的键。
 */
internal fun formatDoublePinyinPreedit(
    rawInput: String,
    scheme: DoublePinyinScheme,
    rawDoublePinyinPreedit: Boolean,
    topFullDottedCode: String?,
): String {
    if (rawInput.isEmpty()) return ""
    val tokens = doublePinyinTokens(rawInput)
    if (tokens.isEmpty()) return rawInput
    if (rawDoublePinyinPreedit) return tokens.joinToString("'")
    val table = DoublePinyinCodeTable.of(scheme)
    val topSyllables = topFullDottedCode?.split('\'')
    return tokens.mapIndexed { index, token ->
        expandDoublePinyinToken(token, topSyllables?.getOrNull(index), table)
    }.joinToString("'")
}

/** 双拼键串切成音节 token：按用户撇号分段，段内每 2 键一组，落单的最后 1 键单独一个 token。 */
private fun doublePinyinTokens(rawInput: String): List<String> {
    val tokens = ArrayList<String>(rawInput.length)
    for (segment in rawInput.split('\'')) {
        var start = 0
        while (start + 2 <= segment.length) {
            tokens += segment.substring(start, start + 2)
            start += 2
        }
        if (start < segment.length) tokens += segment.substring(start)
    }
    return tokens
}

/** 一个 token（2 键一个音节，或 1 键是没打完/声母简写）显示成什么。 */
private fun expandDoublePinyinToken(token: String, topSyllable: String?, table: DoublePinyinCodeTable): String {
    if (token.length == 1) return table.initialByKey[token[0]] ?: token
    if (token.length != 2) return token
    // 首选条目的全拼部件码同位置那个音节，它的双拼码正好等于这一段（候选查的就是它）就用它。
    if (topSyllable != null && table.scheme.code(topSyllable)?.equals(token, ignoreCase = true) == true) return topSyllable
    return table.syllablesByCode[token.lowercase()]?.firstOrNull() ?: token
}
