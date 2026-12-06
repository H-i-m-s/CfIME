package com.kingzcheung.xime.settings

import com.kingzcheung.xime.viewmodel.PinnedWord

/**
 * 词库 ›「固定的词」列表里的一行：同一个词合成一组。
 *
 * 引擎按具体按键码保存固定，同一个词在不同键盘下就各有一条（「の」在 33、DE、de 三个编码下各一条）。
 * 这里按词聚合，组自己带着它的条目，取消整词、取消其中一条都按这些条目走，不用组的序号。
 * 和短语表是两份数据（固定写在 cyime_pins.txt），不套用 [PhraseGroup] 的行号模型。
 */
data class PinnedGroup(
    val word: String,
    /** 组里的固定，按编码排（和引擎读出来的一致）。 */
    val pins: List<PinnedWord>,
) {
    /** 组里的编码，和 [pins] 同序。 */
    val codes: List<String> get() = pins.map { it.code }

    /** 组里每条固定在第几位，和 [pins] 同序；0 和 1 都是第一个位置。 */
    val places: List<Int> get() = pins.map { it.place }

    /** 副标题里「编码」后面那一段：位次全一样只写一次，不一样每条带上自己的（见 [PinnedWords.codeText]）。 */
    val codeText: String get() = PinnedWords.codeText(pins)
}

/**
 * 「固定的词」的分组与显示：按词聚合、位次的说法、副标题那一行、按组搜索。纯函数，不碰文件和引擎。
 */
object PinnedWords {
    /** 副标题里最多并排几个编码；多出来的显示成「…」，完整的在详情窗口里看。 */
    const val SHOWN_CODES = 3

    /**
     * 位次的说法：0 和 1 在引擎里都指第一个位置（界面原来一个写「排第一」、一个写「第 1 位」，
     * 读起来像两回事），统一叫「首位」；其余写「第 N 位」。
     */
    fun placeText(place: Int): String = if (place == 0 || place == 1) "首位" else "第 $place 位"

    /**
     * 副标题里「编码」后面那一段，不带「编码」两个字：
     * 位次全一样写一次（`33 / DE / de · 首位`），有不一样的每条带上自己的（`33·首位 / DE·第 2 位 / de·首位`）；
     * 超过 [SHOWN_CODES] 个只并排前几个，末尾加「…」。
     */
    fun codeText(pins: List<PinnedWord>): String {
        if (pins.isEmpty()) return ""
        val shown = pins.take(SHOWN_CODES)
        val first = placeText(pins.first().place)
        val samePlace = pins.all { placeText(it.place) == first }
        val codes = shown.joinToString(SEPARATOR) { if (samePlace) it.code else it.code + "·" + placeText(it.place) }
        // 「…」跟在编码后面：它代表的是还有几个编码没列出来。
        val more = if (pins.size > SHOWN_CODES) MORE else ""
        return if (samePlace) codes + more + " · " + first else codes + more
    }

    /**
     * 按词分组：同一个词合成一组，组里的条目按编码排（和引擎读出来的次序一致）；
     * 组的先后按组里最小编码的字典序。输入是空的就是空的。
     */
    fun group(pins: List<PinnedWord>): List<PinnedGroup> =
        pins.groupBy { it.word }
            .map { (word, list) -> PinnedGroup(word, list.sortedWith(compareBy({ it.code }, { it.place }))) }
            .sortedBy { it.pins.first().code }

    /** 搜索：命中词本身或组里任一编码，整组留下。 */
    fun search(groups: List<PinnedGroup>, query: String): List<PinnedGroup> {
        if (query.isEmpty()) return groups
        return groups.filter { group ->
            group.word.contains(query) || group.codes.any { it.contains(query, ignoreCase = true) }
        }
    }

    private const val SEPARATOR = " / "
    private const val MORE = " …"
}
