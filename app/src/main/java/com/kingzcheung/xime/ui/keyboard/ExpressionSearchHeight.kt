package com.kingzcheung.xime.ui.keyboard

/**
 * 表情搜索区的高度：搜索区画在键盘主体上方（候选栏、工具栏、主键盘整个留在下面），
 * 由三部分组成——结果区、一级二级两行、搜索框那一行。
 *
 * 结果区的算法照剪贴板搜索（见 [clipboardSearchResultsTarget]）：搜索区占「面板拉满时键盘上方那一块」，
 * 也就是 [clipboardPanelBounds] 的 expanded 减去主体键盘高度；这一块去掉两行和搜索框，剩下的是结果区。
 * 两边用同一个基数，同一块屏幕上两个搜索的结果区一样高。
 *
 * 屏矮时先去掉二级行（和剪贴板搜索横屏改成一行同一处理），再不够就把结果区压到还能拿到的那点高度，
 * 整块搜索区不把键盘顶出屏幕。
 */

/** 一级行（表情 / 颜文字 + 放大镜）：和面板上那一行同高（PanelModeHeight）。 */
internal const val EXPRESSION_SEARCH_KIND_ROW_HEIGHT = 36

/** 二级行：分类项 34dp 加上下各 2dp（见 ExpressionCategoryTab 与 ExpressionPanelBar 的内边距）。 */
internal const val EXPRESSION_SEARCH_CATEGORY_ROW_HEIGHT = 38

/** 搜索框一行：和面板上的搜索条同高（PanelSearchBarHeight）。 */
internal const val EXPRESSION_SEARCH_BAR_HEIGHT = 48

/** 完整的两行加搜索框。 */
internal const val EXPRESSION_SEARCH_PANEL_HEIGHT =
    EXPRESSION_SEARCH_KIND_ROW_HEIGHT + EXPRESSION_SEARCH_CATEGORY_ROW_HEIGHT + EXPRESSION_SEARCH_BAR_HEIGHT

/** 屏矮时只留一级行和搜索框：分类条让位给结果区，一级行留着（还要靠它退出搜索）。 */
internal const val EXPRESSION_SEARCH_COMPACT_PANEL_HEIGHT =
    EXPRESSION_SEARCH_KIND_ROW_HEIGHT + EXPRESSION_SEARCH_BAR_HEIGHT

internal fun expressionSearchPanelHeight(compact: Boolean): Int =
    if (compact) EXPRESSION_SEARCH_COMPACT_PANEL_HEIGHT else EXPRESSION_SEARCH_PANEL_HEIGHT

/** 结果区保底：和剪贴板搜索的 CLIPBOARD_SEARCH_MIN_RESULTS 同一个数，两个搜索占的比例才一致。 */
internal const val EXPRESSION_SEARCH_MIN_RESULTS = 120

/**
 * 屏矮（手机横屏、键盘调得很高）：两行加搜索框之后留给结果区的不够 [EXPRESSION_SEARCH_MIN_RESULTS]，
 * 二级行收起，只留一级行和搜索框。
 */
internal fun expressionSearchCompact(keyboardHeight: Int, available: Int): Boolean =
    available - keyboardHeight - EXPRESSION_SEARCH_PANEL_HEIGHT < EXPRESSION_SEARCH_MIN_RESULTS

/**
 * 结果区高度：搜索区整块（[bounds] 拉满时那一块）减去主体键盘、再减去两行和搜索框。
 *
 * 保底 [EXPRESSION_SEARCH_MIN_RESULTS]，屏矮到连它都放不下时就拿还能拿到的那点（[available] 减主体键盘与各行），
 * 至少留一行结果的位置；0 表示搜索没开。和 [clipboardSearchResultsTarget] 是同一套算法。
 */
internal fun expressionSearchResultsTarget(
    visible: Boolean,
    bounds: ClipboardPanelBounds,
    keyboardHeight: Int,
    available: Int = bounds.expanded,
): Int {
    if (!visible) return 0
    val panel = expressionSearchPanelHeight(expressionSearchCompact(keyboardHeight, available))
    val room = (available - keyboardHeight - panel).coerceAtLeast(0)
    return (bounds.expanded - keyboardHeight - panel)
        .coerceAtLeast(minOf(EXPRESSION_SEARCH_MIN_RESULTS, room)).coerceAtMost(room)
}

/**
 * 搜索区整体占的高度：结果区加两行加搜索框，也就是窗口要向上多长出来的那一截。
 * 界面按它画，主键盘按同样的高度贴着底边，两边正好接上。
 */
internal fun expressionSearchAreaHeight(visible: Boolean, results: Int, compact: Boolean): Int =
    if (!visible) 0 else results + expressionSearchPanelHeight(compact)
