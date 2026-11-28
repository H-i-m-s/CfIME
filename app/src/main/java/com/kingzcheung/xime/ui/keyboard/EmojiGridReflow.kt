package com.kingzcheung.xime.ui.keyboard

import kotlin.math.ceil

/**
 * 表情网格末尾给右下角两个浮键让位（用户 11-28 第二次）。
 *
 * 只挪浮键那块矩形真正压住的格子——最右一列 ∩ 底部那两排里排满的那些排的最后一格；
 * 挪出来的格子按顺序填进列表末尾的空位：末尾那排没排满就先填进去，填满了才新起一排。
 * 只有用户自己滑到末尾停下才让位；往回滑够一排（一行高）就恢复满列，两个方向都不跳。
 * 这里只有判定和排法，不碰界面。
 */
internal object EmojiGridReflow {
    /** 浮键压住几排：压住的高度 [bandDp] 在排距 [pitchDp] 下盖住几排（最多三排，再多不如不躲）。 */
    fun trailingRows(bandDp: Float, pitchDp: Float): Int =
        if (bandDp <= 0f || pitchDp <= 0f) 0 else ceil(bandDp / pitchDp).toInt().coerceAtMost(3)

    /**
     * 按 [columns] 列排；[notch] 时底部 [coveredRows] 排里排在最后一列的那几格（只有排满的排才有）
     * 挪到末尾，别的格子一格都不动。挪出来的格子先填末尾一排还空着的格子（最多只能填到倒数第二列，
     * 最后一列被浮键压着），填满了才新起一排。
     * 列太少时挪出来的格子自己就会落进最右一列，那就不让位，整页按满列排。
     */
    fun <T> rows(items: List<T>, columns: Int, coveredRows: Int, notch: Boolean): List<List<T>> {
        if (columns <= 0) return emptyList()
        val plain = items.chunked(columns)
        // 末尾那排最多 coveredRows 个，列数要多出它一列，才保证它不占最右一列。
        if (!notch || coveredRows <= 0 || columns < coveredRows + 2) return plain
        val kept: MutableList<MutableList<T>> = plain.mapTo(ArrayList(plain.size)) { it.toMutableList() }
        val released = ArrayList<T>(coveredRows)
        kept.forEachIndexed { index, row ->
            if (kept.size - index > coveredRows) return@forEachIndexed
            // 排满的排才在最后一列有格子，那一格才是被浮键压住的；短排的最后一格不在最右一列。
            if (row.size == columns) released += row.removeAt(columns - 1)
        }
        if (released.isEmpty()) return plain
        // 末尾几排同样在浮键底下：填进去的格子最多到倒数第二列，不然又被盖住了。
        val cap = columns - 1
        released.forEach { item ->
            val last = kept.lastOrNull()
            if (last == null || last.size >= cap) kept += mutableListOf(item) else last += item
        }
        return kept
    }

    /** 不让位时能滚多远（像素）：[rowCount] 排、排距 [pitchPx]、排间距 [gapPx]、可见高度 [viewportPx]。 */
    fun maxScroll(rowCount: Int, pitchPx: Int, gapPx: Int, viewportPx: Int): Int {
        if (rowCount <= 0 || viewportPx <= 0) return 0
        return (rowCount * pitchPx - gapPx - viewportPx).coerceAtLeast(0)
    }

    /**
     * 这一刻要不要让位。撑不满一屏时右下角压不到任何格子，永远不让；
     * 用户还没自己滑过（打开面板、左右切页、程序滚动）也不让，只有真的滑到末尾停下才让。
     * 让位之后要往回滑够一排（[pitchPx]）才恢复，正好在“再删掉末尾那一排也不会被拉回去”的位置，
     * 所以两个方向都不会跳。
     */
    fun shouldNotch(
        notch: Boolean,
        scrollPos: Int,
        maxScroll: Int,
        pitchPx: Int,
        settled: Boolean,
        scrolled: Boolean,
    ): Boolean = when {
        maxScroll <= 0 -> false
        notch -> scrollPos > maxScroll - pitchPx
        else -> scrolled && settled && scrollPos >= maxScroll
    }
}
