package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/*
 * 流式等宽网格：每条按整数格占宽，一行排不下就换行，行尾剩下的空留在右边不补。
 *
 * 表情面板的搜索态用它把 Emoji（一条一格）和颜文字（按实测宽度占几格）混在一起：
 * 颜文字宽了就多占格子，不再靠缩字号硬挤一格。
 *
 * 画成 LazyColumn，一行一个 Row：上千条结果也只组合屏幕上看得见的那几行。
 */

/** 格距，也是行距：和原来那个网格的缝一致，一格宽 = (可用宽 - 缝 × (列数 - 1)) / 列数。 */
internal const val EXPRESSION_FLOW_GAP_DP = 2f

/**
 * 把每条占几格切成行：按顺序往一行里塞，塞不下换行。
 * 返回每行覆盖的下标区间（左闭右开），空输入返回空列表。
 */
internal fun expressionFlowRows(spans: List<Int>, columns: Int): List<IntRange> {
    if (columns <= 0 || spans.isEmpty()) return emptyList()
    val rows = ArrayList<IntRange>(spans.size)
    var start = 0
    var used = 0
    for (index in spans.indices) {
        val span = spans[index].coerceIn(1, columns)
        // 这一行已经有东西了，再加一条塞不下：先把这一行封上，从这条另起一行。
        if (used > 0 && used + span > columns) {
            rows += start until index
            start = index
            used = 0
        }
        used += span
        // 正好塞满：当场封行，下一条一定从新行开头，行尾不留空。
        if (used == columns) {
            rows += start until index + 1
            start = index + 1
            used = 0
        }
    }
    if (start < spans.size) rows += start until spans.size
    return rows
}

/**
 * 一条结果占几格：量的宽加上左右内边距，除以「一格加一道缝」，向上取整。
 * 多算一道缝是因为跨 s 格之间只有 s-1 道缝，不补这一道就会差出不到一格、把最后一个字切掉。
 * 一律占整数格，格数夹在 1..[columns]：宽了自己多占，窄了也不会缩到半格。
 *
 * 四个宽度只要同一单位即可（像素或 dp 都行），比值与单位无关。
 */
internal fun expressionFlowSpan(
    measuredWidth: Float,
    cellWidth: Float,
    gap: Float,
    inset: Float,
    columns: Int,
): Int {
    val step = (cellWidth + gap).coerceAtLeast(1f)
    val span = ceil((measuredWidth + inset + gap) / step).toInt()
    return span.coerceIn(1, columns.coerceAtLeast(1))
}

/**
 * 按 [spans] 的格数把 [items] 流式排成网格：一条接一条往行里塞，塞不下换行，行尾剩余留白。
 *
 * [spans] 与 [items] 一一对应；越界的格数按 1..[columns] 夹住，和 [expressionFlowRows] 同一个口径。
 * [cellWidthDp] 是一格的宽（不含缝），这几个数一起定死了每条占多宽：跨行对得齐，同行不因为
 * 行尾有空位而各格宽窄不一。
 *
 * [itemContent] 拿到的是这一条的占位修饰（宽 = 格数 × 格宽 + 中间几道缝，高 = 行高），
 * 加在自己的根节点上就是那一格；[index] 是它在 [items] 里的下标，需要配上量好的宽度时用。
 *
 * [state] 和 [contentPadding] 原样交给 [LazyColumn]：要不要记住滚到哪儿、四周留多少空，由调用方定。
 *
 * 行怎么切默认按 [spans] 贪心排；[rowRanges] 非空时直接用它，不再自己切。表情面板末尾要给浮键让位，
 * 让出来的那几排本来就「最右一列空着」，贪心排会把下一排补上去，所以那里自己把行界传进来。
 *
 * [key] 是给 [LazyColumn] 的行身份（取这一行第一条），null 时按位置认：条目可能重复的分类就这样用。
 */
@Composable
internal fun <T> ExpressionFlowGrid(
    items: List<T>,
    spans: List<Int>,
    columns: Int,
    cellWidthDp: Float,
    rowHeightDp: Float,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    gapDp: Float = EXPRESSION_FLOW_GAP_DP,
    rowRanges: List<IntRange>? = null,
    key: ((T) -> Any)? = null,
    itemContent: @Composable (modifier: Modifier, index: Int, item: T, span: Int) -> Unit,
) {
    val rows = remember(spans, columns, rowRanges) { rowRanges ?: expressionFlowRows(spans, columns) }
    // 行的身份取这一行第一条：同一条只出现一次时行首也就各不相同；没传 key 就交给位置排序。
    val rowKey: ((Int) -> Any)? = key?.let { keyOf -> { index: Int -> keyOf(items[rows[index].first]) } }
    LazyColumn(modifier, state = state, contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(gapDp.dp)) {
        items(rows.size, key = rowKey) { rowIndex ->
            val row = rows[rowIndex]
            Row(Modifier.fillMaxWidth().height(rowHeightDp.dp),
                horizontalArrangement = Arrangement.spacedBy(gapDp.dp)) {
                for (index in row) {
                    val span = spans[index].coerceIn(1, columns.coerceAtLeast(1))
                    // 占几格就多宽：格宽乘格数，再加上自己盖住的那几道缝（相邻两条之间的缝由行的间距补）；
                    // 行尾剩下的地方就留在右边，不摊给前面的格。
                    val width = cellWidthDp * span + gapDp * (span - 1)
                    itemContent(Modifier.width(width.dp).fillMaxHeight(), index, items[index], span)
                }
            }
        }
    }
}
