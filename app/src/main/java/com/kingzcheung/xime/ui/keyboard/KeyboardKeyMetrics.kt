package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.settings.T9LongPressBubble
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** 所有键盘共用键帽内容尺度：跟随实际键帽，不能用屏幕尺寸放大悬浮键盘。 */
internal object KeyboardKeyMetrics {
    val FunctionIconSize = 20.dp
    val LabelSize = 18.sp

    fun longPressMenuWidthPx(keyWidth: Float, cells: Int, keyboardWidth: Float, margin: Float): Float =
        (cells.coerceAtLeast(1) * keyWidth.coerceAtLeast(1f))
            .coerceAtMost((keyboardWidth - 2f * margin).coerceAtLeast(1f))

    /** 长按选项条离屏幕边留的空。 */
    val LongPressMenuMargin = 4.dp

    /**
     * 长按选项条的左边和每格宽（和 [keyLeft] 同一坐标）。画气泡（[measureSwipeBubble]）和算格子（[longPressMenuGrid]）
     * 都用它；手指选哪一列看相对按下点的位移（[longPressMenuIndex]）。
     * 文字项至少按三格宽排，图标项一项一格；条以按键为中心，碰到键盘边就往里挪。
     * [keyboardWidth] 不知道时（null）不往里挪。
     */
    fun longPressMenuCells(keyLeft: Float, keyWidth: Float, count: Int, iconMenu: Boolean,
        keyboardWidth: Float?, margin: Float): LongPressMenuCells {
        val n = count.coerceAtLeast(1)
        val cellMin = if (iconMenu) n else maxOf(n, 3)
        val bodyWidth = longPressMenuWidthPx(keyWidth, cellMin, keyboardWidth ?: Float.MAX_VALUE, margin)
        val centered = keyLeft + keyWidth / 2f - bodyWidth / 2f
        val left = if (keyboardWidth == null) centered
            else centered.coerceIn(margin, maxOf(margin, keyboardWidth - bodyWidth - margin))
        return LongPressMenuCells(left, bodyWidth, bodyWidth / n)
    }

    /**
     * 项数 [count] 时长按菜单排几列几行。四项以内是单行（返回 count to 1）；
     * 五项起选「宽高比最接近 √2」的网格：先比 |列/行 - 1.4142|，并列时空格少的优先，再并列行数少的优先。
     * 5→3×2、6→3×2、7→3×3、8→3×3、9→3×3、10→4×3、11→4×3、12→4×3、15→5×3。
     * 项多时一张图能看全，不用左右拖；列总是不少于行，横向的字看得清。
     */
    fun longPressGridShape(count: Int): Pair<Int, Int> {
        val n = count.coerceAtLeast(1)
        if (n <= 4) return n to 1
        var best = n to 1
        var bestScore = Float.MAX_VALUE
        var bestEmpty = Int.MAX_VALUE
        // 行少到多：排序相同时先碰到的行数少，正是并列时的第二个条件。
        for (rows in 1..n) {
            val columns = (n + rows - 1) / rows
            if (columns < rows) continue
            val score = kotlin.math.abs(columns.toFloat() / rows - 1.4142f)
            val empty = columns * rows - n
            val better = score < bestScore - 0.0001f ||
                (score <= bestScore + 0.0001f && empty < bestEmpty)
            if (better) {
                best = columns to rows
                bestScore = score
                bestEmpty = empty
            }
        }
        return best
    }

    /**
     * 长按菜单的格子（网格）。[left] 和 [keyLeft] 同一横坐标，[top] 是相对按键顶边的：气泡悬在按键上方，所以是负的。
     * 四项以内还是原来那条单行（文字项至少按三格宽排、图标项一项一格）；五项起一格一个键宽，
     * 一格高 = [cellHeightPx]（气泡主体一行的高度，已按缩放算好）。整体以按键为中心，碰键盘边就往里挪。
     * [gapPx] 是气泡底边离按键顶边的空（和 [measureSwipeBubble] 画的一致）。[keyboardWidth] 不知道时（null）不往里挪。
     * [shape] 是列×行：九键的格子有列数下限（字母行要放得下），不按项数自动算时由调用方给（[t9LongPressGridShape]）。
     */
    fun longPressMenuGrid(keyLeft: Float, keyWidth: Float, count: Int, iconMenu: Boolean,
        keyboardWidth: Float?, margin: Float, cellHeightPx: Float, gapPx: Float,
        shape: Pair<Int, Int>? = null, cellWidthPx: Float? = null): LongPressMenuGrid {
        val n = count.coerceAtLeast(1)
        val (columns, rows) = shape ?: longPressGridShape(n)
        val maxWidth = ((keyboardWidth ?: Float.MAX_VALUE) - 2f * margin).coerceAtLeast(1f)
        if (shape == null && n <= 4) {
            // 单行：位置和每格宽还是原来那一份（[longPressMenuCells]），只是多带了行高和高度。
            val cells = longPressMenuCells(keyLeft, keyWidth, n, iconMenu, keyboardWidth, margin)
            val height = cellHeightPx
            // 文字项按内容量出的格宽比原来宽时撑开整排；原来按键宽度的下限不动，整排仍不超出键盘可用宽。
            val contentCell = (cellWidthPx ?: cells.cellWidth).coerceAtMost(maxWidth / n)
            if (contentCell <= cells.cellWidth) {
                return LongPressMenuGrid(cells.left, -(height + gapPx), cells.width, height, cells.cellWidth,
                    cellHeightPx, columns, 1)
            }
            val width = contentCell * n
            val centered = keyLeft + keyWidth / 2f - width / 2f
            val left = if (keyboardWidth == null) centered
                else centered.coerceIn(margin, maxOf(margin, keyboardWidth - width - margin))
            return LongPressMenuGrid(left, -(height + gapPx), width, height, contentCell, cellHeightPx, columns, 1)
        }
        // [cellWidthPx] 给了就按它（文字菜单按内容实测），封顶仍是键盘宽。
        val width = ((cellWidthPx ?: keyWidth).coerceAtLeast(1f) * columns).coerceAtMost(maxWidth)
        val height = rows * cellHeightPx
        val centered = keyLeft + keyWidth / 2f - width / 2f
        val left = if (keyboardWidth == null) centered
            else centered.coerceIn(margin, maxOf(margin, keyboardWidth - width - margin))
        return LongPressMenuGrid(left, -(height + gapPx), width, height, width / columns, cellHeightPx, columns, rows)
    }

    /**
     * 手指按下时在网格里的那一列：长按到点算一次、记成锚点，之后只按位移换列，
     * 手指移动不会带着锚一起漂（否则越滑越偏）。
     */
    fun longPressAnchorColumn(x: Float, grid: LongPressMenuGrid): Int {
        if (grid.columns <= 1 || grid.cellWidth <= 0f) return 0
        return kotlin.math.floor((x - grid.left) / grid.cellWidth).toInt().coerceIn(0, grid.columns - 1)
    }

    /**
     * 手指相对按下点走了（[dx], [dy]，向上为负）时选第几项（左到右、上到下）。
     * 行锚在最下面一行（气泡画在按键上方、手指比选中的那行低一行，不遮字），往上每走一格高换一行；
     * 列锚在按下时的列 [anchorColumn]，每走一格宽换一列；两头夹在网格里。
     * 位移和格子 1:1：走多远换一格是常数，和项数、行数无关（用户 11-24：以前要按落点算，选上面几行得把手指滑进气泡）。
     * 落在最后一行的空格上取最后一个有效项。
     */
    fun longPressMenuIndex(dx: Float, dy: Float, anchorColumn: Int, grid: LongPressMenuGrid, count: Int): Int {
        if (count <= 1) return 0
        val columns = grid.columns.coerceAtLeast(1)
        val rows = grid.rows.coerceAtLeast(1)
        val column = if (grid.cellWidth > 0f)
            (anchorColumn + (dx / grid.cellWidth).roundToInt()).coerceIn(0, columns - 1)
        else anchorColumn.coerceIn(0, columns - 1)
        val row = if (grid.cellHeight > 0f)
            (rows - 1 + (dy / grid.cellHeight).roundToInt()).coerceIn(0, rows - 1)
        else rows - 1
        return (row * columns + column).coerceIn(0, count - 1)
    }

    /**
     * 九键长按气泡的列×行：自定义区域和底部一行一起算总数、走 √2 规则，但列数不能少于底部一行的项数
     * （底部一行必须放得下）；行数 = 自定义区域占的行 + 底部那 1 行（底部没有项时不占行）。
     * 底部一行的项数按内容算（包括汉字、符号、多字符），不是按进拼音的字母数算。
     * 2 键 0 自定义 → 3×1；2 键 8 自定义 → 4×3；7 键 4 底部项 + 8 自定义 → 4×3；底部删空 + 8 自定义 → 3×3。
     */
    fun t9LongPressGridShape(topItems: Int, bottomItems: Int): Pair<Int, Int> {
        val (baseColumns, _) = longPressGridShape(topItems + bottomItems)
        val columns = maxOf(baseColumns, bottomItems, 1)
        val topRows = (topItems + columns - 1) / columns
        return columns to (topRows + if (bottomItems > 0) 1 else 0)
    }

    /**
     * 九键气泡里的格子：自定义区域行优先铺前面几行，底部一行整体居中放在最后一行，中间的空位用空串占住
     * （画的时候跳过空串，命中落在空位上就近取同行的有效项，见 [nearestFilledIndex]）。
     * 每项的语义按内容判定（单个拉丁字母进拼音，其余直接上屏），不按它在哪个区域判定。
     */
    fun t9LongPressBubbleGrid(topItems: List<String>, bottomItems: List<String>): T9BubbleGrid {
        val (columns, rows) = t9LongPressGridShape(topItems.size, bottomItems.size)
        val items = ArrayList<String>(topItems.size + bottomItems.size + 4)
        val kinds = ArrayList<LongPressItemKind>(topItems.size + bottomItems.size + 4)
        for (item in topItems) {
            items.add(item)
            kinds.add(t9BubbleItemKind(item))
        }
        if (bottomItems.isNotEmpty()) {
            // 底部一行单独放最后一行、从第 0 格开始摆；居中靠 [t9BottomRowInfo] 给的半格偏移在绘制时算，
            // 这行里不塞空串（否则每项前都会多出一格）。
            val target = (rows - 1) * columns
            while (items.size < target) {
                items.add("")
                kinds.add(LongPressItemKind.TEXT)
            }
            for (item in bottomItems) {
                items.add(item)
                kinds.add(t9BubbleItemKind(item))
            }
        }
        return T9BubbleGrid(items, kinds, columns, rows, bottomCount = bottomItems.size)
    }

    /**
     * 九键底部一行的行号和居中偏移（单位是格宽，可以是半格）：底部一共有几个就居几个，
     * 4 列 3 项 → 偏移 0.5（不取整，否则看上去偏左）；没有底部项时行号 -1、偏移 0。
     */
    fun t9BottomRowInfo(bottomCount: Int, rows: Int, columns: Int): Pair<Int, Float> {
        if (bottomCount <= 0 || rows <= 0) return -1 to 0f
        val cols = columns.coerceAtLeast(1)
        return (rows - 1) to (cols - bottomCount.coerceAtMost(cols)) / 2f
    }

    /**
     * 九键气泡的命中：行按位移算（和 [longPressMenuIndex] 一样），列分两种——
     * 底部一行取「手指 x 离哪一项中心最近」（底部一行是半格居中摆的，按格索引算会和项对不上），
     * 其他行仍按格算（锚列用按下时的连续列位置 [anchorColumnF]）。
     */
    fun t9LongPressMenuIndex(items: List<String>, dx: Float, dy: Float, anchorColumnF: Float,
        grid: LongPressMenuGrid, kinds: List<LongPressItemKind>, bottomCount: Int): Int {
        if (items.size <= 1) return 0
        val columns = grid.columns.coerceAtLeast(1)
        val rows = grid.rows.coerceAtLeast(1)
        val row = if (grid.cellHeight > 0f)
            (rows - 1 + (dy / grid.cellHeight).roundToInt()).coerceIn(0, rows - 1)
        else rows - 1
        val (bottomRow, offset) = t9BottomRowInfo(bottomCount, rows, columns)
        if (row == bottomRow && bottomRow >= 0) {
            if (grid.cellWidth <= 0f || bottomCount <= 0) return (bottomRow * columns).coerceIn(0, items.size - 1)
            val continuous = anchorColumnF + dx / grid.cellWidth
            val item = kotlin.math.round(continuous - offset - 0.5f).toInt().coerceIn(0, bottomCount - 1)
            return (bottomRow * columns + item).coerceIn(0, items.size - 1)
        }
        val column = if (grid.cellWidth > 0f)
            (kotlin.math.floor(anchorColumnF) + (dx / grid.cellWidth).roundToInt()).toInt()
                .coerceIn(0, columns - 1)
        else 0
        val raw = (row * columns + column).coerceIn(0, items.size - 1)
        return nearestFilledIndex(items, raw, columns)
    }

    /**
     * 选中的格子是空位（字母行左右留空、自定义行末尾）时，取同一行里最近的有效项；
     * 整行都空就取最后一个有效项。没有空位时原样返回。
     */
    fun nearestFilledIndex(items: List<String>, index: Int, columns: Int): Int {
        if (index in items.indices && items[index].isNotEmpty()) return index
        val cols = columns.coerceAtLeast(1)
        val row = index / cols
        val column = index % cols
        for (step in 1 until cols) {
            val left = row * cols + column - step
            if (column - step >= 0 && left in items.indices && items[left].isNotEmpty()) return left
            val right = row * cols + column + step
            if (column + step < cols && right in items.indices && items[right].isNotEmpty()) return right
        }
        return items.indexOfLast { it.isNotEmpty() }.takeIf { it >= 0 } ?: 0
    }

    /**
     * 选到最上面一行之后，还要再多推几个气泡高才算「要编辑」：跨到顶行是一格一个气泡高，
     * 上面这两个气泡高的余量就是「选符号」和「开面板」之间那条安全带（用户 11-24）。
     */
    const val LONG_PRESS_EDIT_MARGIN_BUBBLES = 2f

    /**
     * 气泡出来后往上推多远算「去编辑」（像素）：至少三个气泡高；网格行数多时按
     * 「顶行 + [LONG_PRESS_EDIT_MARGIN_BUBBLES] 个气泡高」推远，
     * 保证「选到最上面一行」和「打开面板」之间永远隔着两个气泡高，选符号不会误触到编辑（用户 11-24）。
     * 三行、气泡高 40dp：2×40 + 2×40 = 160dp（此时三个气泡高才 120dp，取 160）；
     * 四行：3×40 + 2×40 = 200dp；单行只取 120dp。
     * 没有网格（两项角标那些老路径）时就是三个气泡高。
     */
    fun longPressEditThresholdPx(bubbleHeightPx: Float, grid: LongPressMenuGrid?): Float {
        val threeBubbles = LONG_PRESS_EDIT_DRAG_BUBBLES * bubbleHeightPx
        if (grid == null || grid.cellHeight <= 0f || grid.rows <= 1) return threeBubbles
        return maxOf(threeBubbles,
            (grid.rows - 1) * grid.cellHeight + LONG_PRESS_EDIT_MARGIN_BUBBLES * bubbleHeightPx)
    }

    /**
     * 文字长按菜单一格的宽：贴着最宽的那一项（单个字母约 34dp），不再按键宽撑开（11-24 他：长按 H 气泡中间一大块空）。
     * [dpPx] 是 1dp 的像素数。画气泡和手指选格都用它。
     */
    fun longPressTextCellWidthPx(items: List<String>, dpPx: Float): Float {
        val units = items.maxOfOrNull { s -> s.sumOf { if (it.code < 0x2E80) 1.0 else 1.6 } }?.toFloat() ?: 1f
        return maxOf(34f * dpPx, units * 11f * dpPx + 14f * dpPx)
    }

    /**
     * 文字长按菜单的位置：第 [anchor] 格（默认项）正对按键中心，格宽见 [longPressTextCellWidthPx]；
     * 整排放不下时先把格子收窄，碰到键盘边就整排往里挪（这时默认项照样选中，手指按挪了几格选，见 [longPressMenuStep]）。
     */
    fun longPressTextMenuCells(keyLeft: Float, keyWidth: Float, items: List<String>, anchor: Int,
        keyboardWidth: Float?, margin: Float, dpPx: Float): LongPressMenuCells {
        val n = items.size.coerceAtLeast(1)
        val a = anchor.coerceIn(0, n - 1)
        val center = keyLeft + keyWidth / 2f
        val room = keyboardWidth?.let { (it - 2f * margin).coerceAtLeast(1f) }
        var cell = longPressTextCellWidthPx(items, dpPx)
        if (room != null && cell * n > room) cell = room / n
        if (keyboardWidth != null) {
            // 默认项对准按键时两头都要在键盘里：放不下先收窄格子（不窄过 22dp），每一格都画在手指够得着的地方。
            val leftFit = (center - margin) / (a + 0.5f)
            val rightFit = (keyboardWidth - margin - center) / (n - a - 0.5f)
            val fit = minOf(leftFit, rightFit)
            if (fit < cell) cell = maxOf(fit, minOf(cell, 22f * dpPx))
        }
        val width = cell * n
        val wanted = center - (a + 0.5f) * cell
        val left = if (keyboardWidth == null) wanted else wanted.coerceIn(margin, maxOf(margin, keyboardWidth - width - margin))
        return LongPressMenuCells(left, width, cell)
    }

    /** 从默认项 [anchor] 起手指横着挪了 [dx]，现在选第几格：每挪一格宽换一格，挪到头停在最后一项。 */
    fun longPressMenuStep(anchor: Int, dx: Float, cellWidth: Float, count: Int): Int {
        if (count <= 1 || cellWidth <= 0f) return 0
        return (anchor + kotlin.math.round(dx / cellWidth).toInt()).coerceIn(0, count - 1)
    }

    /**
     * 文字长按菜单从左到右怎么排、默认项在第几格。
     * [nearFirst] 是离手指从近到远的顺序（第一项是默认项）。键在键盘左半边时其余项往右排，右半边往左排：
     * 都往键盘中间那侧展开，边上的键不用往屏幕外挪（11-24 他：右边缘 P 选不到另一个）。
     * [fixedOrder] 时原样排、默认项是 [nearFirst] 的第一项所在格（九键「J K L 5 j k l」照参照图数字居中）。
     */
    fun longPressMenuOrder(items: List<String>, nearFirst: List<String>, fixedOrder: Boolean,
        keyCenterX: Float, keyboardWidth: Float?): Pair<List<String>, Int> {
        if (items.isEmpty()) return items to 0
        val lead = nearFirst.filter { it in items }.distinct()
        if (fixedOrder) return items to (lead.firstOrNull()?.let { items.indexOf(it) } ?: 0).coerceAtLeast(0)
        val outward = lead + items.filter { it !in lead }
        val rightHalf = keyboardWidth != null && keyCenterX > keyboardWidth / 2f + 0.5f
        return if (rightHalf) outward.reversed() to outward.size - 1 else outward to 0
    }

    /** 手指在 [x]（和 [cells] 同一坐标）时落在第几格。 */
    fun longPressMenuIndex(x: Float, cells: LongPressMenuCells, count: Int): Int {
        if (count <= 1 || cells.cellWidth <= 0f) return 0
        return kotlin.math.floor((x - cells.left) / cells.cellWidth).toInt().coerceIn(0, count - 1)
    }

    fun contentScale(widthDp: Float, heightDp: Float): Float {
        // Compose 按像素分配等权行列，兄弟键可能相差不足 1dp；字号不能跟着逐键抖动。
        val scale = adaptiveKeyContentScale(minOf(widthDp, heightDp))
        return (scale * 8f).roundToInt() / 8f
    }

    /** 文本和图标使用相同放大倍率，额外限制长标签、大系统字号和矮键帽。 */
    fun labelSizeSp(text: String, baseSp: Float, widthDp: Float, heightDp: Float,
        fontScale: Float, textScale: Float = 1f, scaleOverride: Float? = null): Float {
        val scale = fontScale.coerceAtLeast(0.1f)
        val widthUnits = text.sumOf {
            when {
                it.code >= 0x2E80 -> 1.0
                it in 'A'..'Z' -> 0.72
                else -> 0.6
            }
        }.toFloat().coerceAtLeast(1f)
        return minOf(baseSp * (scaleOverride ?: contentScale(widthDp, heightDp)) * textScale,
            (widthDp - 4f).coerceAtLeast(1f) / (widthUnits * scale * 1.08f),
            (heightDp - 2f).coerceAtLeast(1f) / (scale * 1.4f)).coerceAtLeast(1f)
    }

    fun iconSizeDp(widthDp: Float, heightDp: Float, baseDp: Float = FunctionIconSize.value, scaleOverride: Float? = null): Float =
        minOf(baseDp * (scaleOverride ?: contentScale(widthDp, heightDp)),
            (minOf(widthDp, heightDp) - 4f).coerceAtLeast(1f))

    fun hintOffsetDp(heightDp: Float, hintSizeSp: Float, fontScale: Float, contentScale: Float): Float =
        adaptiveHintOffsetDp(contentScale)
            // 矮键上提示贴顶只留 1dp（行高本身上方还有约 1dp 留白），给下面的图标多让 1dp。
            .coerceAtMost(((heightDp - hintSizeSp * fontScale * 1.2f) / 2f - 1f).coerceAtLeast(0f))

    /**
     * 图标键上方的提示文字（清空、重输）会不会压到图标：文字中心在键中心上方 [hintCenterAboveDp]。
     * Material 图标的字形约占图标框的 75%，汉字字形约等于字号；两者之间至少留 1dp，
     * 放不下（矮键、大字号）时只画图标。
     */
    fun hintClearsIcon(hintCenterAboveDp: Float, hintSizeSp: Float, fontScale: Float, iconDp: Float): Boolean =
        hintCenterAboveDp - hintSizeSp * fontScale / 2f >= iconDp * 0.375f + 1f
}

/** Grid siblings share one scale; sub-pixel cell allocation must not change their font size. */
internal val LocalKeyboardKeyContentScale = staticCompositionLocalOf<Float?> { null }

@Composable
internal fun keyContentScale(widthDp: Float, heightDp: Float): Float =
    LocalKeyboardKeyContentScale.current ?: KeyboardKeyMetrics.contentScale(widthDp, heightDp)

@Composable
internal fun keyLabelSizeSp(text: String, baseSp: Float, widthDp: Float, heightDp: Float,
    fontScale: Float, textScale: Float = 1f): Float =
    KeyboardKeyMetrics.labelSizeSp(text, baseSp, widthDp, heightDp, fontScale, textScale,
        keyContentScale(widthDp, heightDp))

@Composable
internal fun keyIconSizeDp(widthDp: Float, heightDp: Float, baseDp: Float = KeyboardKeyMetrics.FunctionIconSize.value): Float =
    KeyboardKeyMetrics.iconSizeDp(widthDp, heightDp, baseDp, keyContentScale(widthDp, heightDp))

/** 长按选项条：[left] 起，共 [width] 宽，每格 [cellWidth]。 */
internal data class LongPressMenuCells(val left: Float, val width: Float, val cellWidth: Float)

/**
 * 长按菜单的网格：[left]/[top] 是左上角（[top] 相对按键顶边，气泡悬在按键上方所以是负的），
 * 整体 [width] × [height]，每格 [cellWidth] × [cellHeight]；[columns] × [rows] 个格子，项左到右、上到下填。
 */
internal data class LongPressMenuGrid(
    val left: Float, val top: Float, val width: Float, val height: Float,
    val cellWidth: Float, val cellHeight: Float, val columns: Int, val rows: Int,
)

/**
 * 长按气泡里一项的语义：字母进拼音，文字直接上屏，动作执行这个键的上滑动作（九键拖长按）。
 * 26 键不传时全按老路径走。
 */
enum class LongPressItemKind { TEXT, LETTER, ACTION }

/** 单个拉丁字母进拼音；汉字、符号、多字符直接上屏。网格、绘制与编辑保存共用这一处判定。 */
internal fun t9BubbleItemKind(value: String): LongPressItemKind =
    if (T9LongPressBubble.isSingleLetter(value)) LongPressItemKind.LETTER else LongPressItemKind.TEXT

/** 九键长按气泡的格子：与格子一一对应的 [items]（空位是空串）、每项语义 [kinds]、列数行数、底部一行项数。 */
internal data class T9BubbleGrid(
    val items: List<String>,
    val kinds: List<LongPressItemKind>,
    val columns: Int,
    val rows: Int,
    val bottomCount: Int,
)

/**
 * 键盘这一刻在窗口里的位置（和按键 boundsInRoot 同一坐标），给长按选项条算靠边往里挪了多少。
 * 每个键盘布局在根上提供；没提供时选项条按不靠边算。
 */
internal val LocalLongPressMenuKeyboard = staticCompositionLocalOf<(() -> Rect)?> { null }
