package com.kingzcheung.xime.keyboard

import kotlin.math.hypot

/** Measured keycaps, not a QWERTY table: reordered layouts and split gaps matter. */
data class LetterKeyRect(val x: Float, val y: Float, val width: Float, val height: Float)

/**
 * 键帽不是字母、方案按别的键码拼写的键盘（注音）：[code] 把键帽换成方案键码（不参与纠错的键给 null），
 * [encode] 把量好的键码位置编成交给引擎的邻键表。这些键不进 LetterGeometry.snapshot（滑行只认 26 个字母）。
 */
class SpellingKeyGeometry(val code: (String) -> Char?, val encode: (Map<Char, LetterKeyRect>) -> String)

fun encodeLetterNeighbors(keys: Map<Char, LetterKeyRect>): String =
    encodeKeyNeighbors(keys, ('a'..'z').toSet(), ";")

/**
 * [keys] 正好是 [expected] 这些键时，每个键按量出来的位置列出最近的几个（最多 6 个），条目用 [separator] 隔开；
 * 缺键或量出怪值时给空串（引擎不纠）。键码里有 ; 的键盘（注音大千 ㄤ）用换行分隔，见 librime 的 RefreshNeighbors。
 */
fun encodeKeyNeighbors(keys: Map<Char, LetterKeyRect>, expected: Set<Char>, separator: String): String {
    if (keys.keys != expected || keys.values.any {
        !it.x.isFinite() || !it.y.isFinite() || !it.width.isFinite() || !it.height.isFinite() || it.width <= 0f || it.height <= 0f
    }) return ""
    return keys.toSortedMap().entries.joinToString(separator) { (letter, a) ->
        val near = keys.entries.asSequence().filter { it.key != letter }.map { (other, b) ->
            other to keyDistance(a, b)
        }.filter { it.second in 0.01f..NEIGHBOR_DISTANCE }.sortedWith(compareBy({ it.second }, { it.first })).take(6)
            .map { it.first }.joinToString("")
        "$letter:$near"
    }
}

/**
 * 两颗键之间隔多远：横纵各按两颗键的平均键宽、键高归一化，再取直线距离。对称，且与单位无关
 * （两边用同一种长度单位即可）。
 */
fun keyDistance(a: LetterKeyRect, b: LetterKeyRect): Float {
    val dx = ((b.x + b.width / 2) - (a.x + a.width / 2)) / ((a.width + b.width) / 2)
    val dy = ((b.y + b.height / 2) - (a.y + a.height / 2)) / ((a.height + b.height) / 2)
    return hypot(dx, dy)
}

/**
 * 多远还算「隔壁」：一颗键宽（高）为 1，隔着一颗键是 2，上下加斜着是 1.4 上下。
 * 取 1.3 把正上下与斜对角都算进来，把隔着一颗键、隔着一排的都挡在外面。
 *
 * 邻键表（[encodeKeyNeighbors]）与「删掉重打」认的相邻
 * （[com.kingzcheung.xime.tapmodel.positionsAdjacent]）共用这一个数，两边对「隔壁是哪颗」不会有两套说法。
 */
internal const val NEIGHBOR_DISTANCE = 1.3f

/**
 * What the engine gets (Rime property cyime_neighbors): the layout with correction on, nothing with it off. With
 * [unreadableOnly] (双拼邻键纠错 off) the layout goes marked "~;", and librime's NearSearchCorrector then corrects only
 * where the typed letters start no spelling at all, so a slip into a pair that spells nothing still gives candidates
 * while every pair that reads stays as typed.
 */
fun letterNeighborsForEngine(encoded: String, correction: Boolean, unreadableOnly: Boolean): String = when {
    encoded.isEmpty() -> ""
    correction -> encoded
    unreadableOnly -> "~;$encoded"
    else -> ""
}

/**
 * 「邻键纠错」全拼、双拼共用（11-03）：关着时什么都不交。开着时全拼整串纠；双拼只纠拼不成字的两个键，
 * 「双拼邻键纠错」也开才整串纠。
 */
fun letterNeighborsForEngine(encoded: String, neighborCorrection: Boolean, doublePinyin: Boolean, doublePinyinCorrection: Boolean): String =
    letterNeighborsForEngine(encoded, correction = neighborCorrection && (!doublePinyin || doublePinyinCorrection),
        unreadableOnly = neighborCorrection && doublePinyin && !doublePinyinCorrection)
