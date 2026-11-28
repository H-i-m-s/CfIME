package com.kingzcheung.xime.ui.keyboard

import kotlin.math.ceil

/**
 * 表情网格末尾给右下角两个浮键让位（用户 11-28）：滑到最后一排停稳时，最后几排各让出最右一列，
 * 让出来的那几格接到末尾一排的左边（浮键正好压在那里）；往回滑够一排就恢复满列。
 * 只有排法和开关时机，不碰界面；让位与恢复之间内容总长度只差一排，所以滚到末尾那一排时会顺势滑进来。
 */
internal object EmojiGridReflow {
    /** 浮键盖住几排：底部那片 [bandDp] 高在排距 [pitchDp] 下压住几排（最多三排，再多不如不躲）。 */
    fun trailingRows(bandDp: Float, pitchDp: Float): Int =
        if (bandDp <= 0f || pitchDp <= 0f) 0 else ceil(bandDp / pitchDp).toInt().coerceAtMost(3)

    /**
     * 按 [columns] 列排；[notch] 时末尾 [trailingRows] 排里排满的那几排各少放一格，
     * 让出来的格子接到末尾一排（最多 [trailingRows] 个，靠左，不落进最右一列）。
     * 列太少时让出来的格子自己就会落进最右一列，那就不让位，整页按满列排。
     */
    fun <T> rows(items: List<T>, columns: Int, trailingRows: Int, notch: Boolean): List<List<T>> {
        if (columns <= 0) return emptyList()
        val plain = items.chunked(columns)
        // 末尾那一排靠左，最多 trailingRows 个：列数比它多一列以上，才保证它不占最右一列。
        if (!notch || trailingRows <= 0 || columns < trailingRows + 2) return plain
        val kept = ArrayList<List<T>>(plain.size + 1)
        val released = ArrayList<T>(trailingRows)
        plain.forEachIndexed { index, row ->
            val inBand = plain.size - index <= trailingRows
            if (inBand && row.size == columns) {
                kept += row.subList(0, columns - 1).toList()
                released += row[columns - 1]
            } else {
                kept += row
            }
        }
        if (released.isNotEmpty()) kept += released
        return kept
    }

    /** 不让位时能滚多远（像素）：[rowCount] 排、排距 [pitchPx]、排间距 [gapPx]、可见高度 [viewportPx]。 */
    fun maxScroll(rowCount: Int, pitchPx: Int, gapPx: Int, viewportPx: Int): Int {
        if (rowCount <= 0 || viewportPx <= 0) return 0
        return (rowCount * pitchPx - gapPx - viewportPx).coerceAtLeast(0)
    }

    /**
     * 这一刻要不要让位。撑不满一屏时右下角压不到任何格子，永远不让；
     * 让位之后要往回滑够一排（[pitchPx]）才恢复，正好在“再删掉末尾那一排也不会被拉回去”的位置，
     * 所以两个方向都不会跳。停在末尾才让位（[settled]），甩动途中不让。
     */
    fun shouldNotch(notch: Boolean, scrollPos: Int, maxScroll: Int, pitchPx: Int, settled: Boolean): Boolean = when {
        maxScroll <= 0 -> false
        notch -> scrollPos > maxScroll - pitchPx
        else -> settled && scrollPos >= maxScroll
    }
}
