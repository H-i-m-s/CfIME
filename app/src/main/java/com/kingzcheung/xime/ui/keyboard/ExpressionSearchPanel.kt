package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.clipboard.AndroidPinyinInitials
import com.kingzcheung.xime.clipboard.ClipboardSearch
import com.kingzcheung.xime.data.EmojiData
import com.kingzcheung.xime.data.KaomojiData
import com.kingzcheung.xime.expression.ExpressionKind
import com.kingzcheung.xime.expression.ExpressionResult
import com.kingzcheung.xime.expression.ExpressionSearch
import kotlinx.coroutines.delay

/**
 * 表情面板搜索态的界面层：查什么、按什么收窄、结果怎么画。
 *
 * 索引本身在 [ExpressionSearch]（上一单）：这里把搜索框的字和正在拼的拼音分别查一遍再合并、
 * 在界面上按一级二级收窄、把结果画成网格。搜索条（输入那一行）在 ExpressionPanelBar 里。
 */

/** 打字到这儿先等一等再查：和剪贴板搜索同一个数，打一个字不重排一次。 */
internal const val EXPRESSION_SEARCH_DEBOUNCE_MS = 120L

/** 面板离开组合后索引还留这么久：一分钟内再打开面板就不用重读表。 */
internal const val EXPRESSION_SEARCH_RELEASE_MS = 60_000L

/** 颜文字左右各留多少：量宽度时算进去，渲染时留出来，字不贴着格的边。 */
private const val EXPRESSION_FACE_INSET_DP = 6f

/** 颜文字缩字号的底：8sp 是还能看清的下限，缩到底仍放不下才交给省略号。 */
private const val EXPRESSION_FACE_MIN_FONT_SIZE_SP = 8f

/**
 * 搜索态里的那一份状态：搜索框已上屏的字、收窄到哪一类、哪个分类。
 * 进搜索时新建一份、退出即丢：清空文字和复位筛选都不需要另写清理代码。
 */
internal class ExpressionSearchQuery {
    /** 搜索框里已上屏的文字（键盘打的字、按回车落进来的拼音首字母都在这）。 */
    var typed by mutableStateOf("")

    /** 一级：收窄到表情或颜文字；null = 全部。 */
    var kind by mutableStateOf<ExpressionKind?>(null)

    /** 二级：收窄到某个内置分类；null = 不筛。有分类时 [kind] 一定是它所属的那一类。 */
    var category by mutableStateOf<String?>(null)

    /** 一级：点同一类取消收窄、回到全部；换类时二级回到不选，不把上一类的分类留着。 */
    fun toggleKind(next: ExpressionKind) {
        kind = if (kind == next) null else next
        category = null
    }

    /** 二级：收窄到 [owner] 这一类的 [name]；再点同一个取消。表情和颜文字都有「动物」，所以带上类。 */
    fun toggleCategory(owner: ExpressionKind, name: String) {
        if (kind == owner && category == name) category = null
        else {
            kind = owner
            category = name
        }
    }
}

/**
 * 字符 → 内置分类名。索引里的条目只有字符、没有分类，按分类筛只能在界面层反查。
 * 两千多条，面板打开时建一次就够，不跟着每次查询重建；同一个字出现在两个分类里时算先出现的那个。
 */
internal fun expressionCategoryTable(): Map<String, String> {
    val table = HashMap<String, String>(4096)
    for (category in EmojiData.categories) {
        for (text in category.emojis) table.getOrPut(text) { category.name }
    }
    for (category in KaomojiData.categories) {
        for (face in category.faces) table.getOrPut(face) { category.name }
    }
    return table
}

/**
 * 搜索态的二级行：按分类收窄，列表跟着当前的一级走。
 * 收窄到哪一类就列哪一类的分类；一级还没选时列面板上这一页的分类（表情页列表情、颜文字页列颜文字）。
 */
@Composable
internal fun ExpressionSearchCategoryBar(
    query: ExpressionSearchQuery,
    /** 一级没选时照哪一页列：面板上现在显示的是表情还是颜文字。
     *  插件页签传 null：不按类型收窄，这一行不列任何一类的分类（搜索结果照全部列出）。 */
    pageKind: ExpressionKind?,
    textColor: Color,
    accentColor: Color,
    onPick: () -> Unit,
) {
    val kind = query.kind ?: pageKind
    ExpressionPanelBar {
        // 插件页签进来时两类都没选：这一行空着、高度不变，选了一类才列出来。
        kind?.let { shown ->
            LazyRow(Modifier.weight(1f).testTag("expression-search-categories"),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                when (shown) {
                    // 表情的分类项是图标，名字只给无障碍和长按提示用。
                    ExpressionKind.Emoji -> items(EmojiData.categories, key = { it.name }) { category ->
                        ExpressionCategoryTab(category.icon, query.category == category.name, textColor, accentColor,
                            Modifier.testTag("expression-search-category:${category.name}"),
                            description = category.name) {
                            onPick()
                            query.toggleCategory(ExpressionKind.Emoji, category.name)
                        }
                    }
                    ExpressionKind.Kaomoji -> items(KaomojiData.categories, key = { it.name }) { category ->
                        ExpressionCategoryTab(category.name, query.category == category.name, textColor, accentColor,
                            Modifier.testTag("expression-search-category:${category.name}")) {
                            onPick()
                            query.toggleCategory(ExpressionKind.Kaomoji, category.name)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 搜索态的结果区：表情和颜文字混排在一个网格里，一格一条，往下滚继续看。
 * 不分页、不设条数上限、不显示「更多」：索引一次给全，网格按需画。
 *
 * [composing] 在这里才读：按一下键只重组这一块，不带着整块键盘重组。
 * [categoryOf] 是 [expressionCategoryTable] 建好的反查表，只用来筛，不改顺序。
 */
@Composable
internal fun ExpressionSearchResults(
    query: ExpressionSearchQuery,
    composing: () -> String,
    categoryOf: Map<String, String>,
    textColor: Color,
    onPick: (ExpressionResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val typed = query.typed
    val kind = query.kind
    val category = query.category
    // 索引读进来时递增一次：拿它当键，表读完后把当前输入重查一遍。
    val revision = ExpressionSearch.shared.revision
    // 正在拼的拼音转成首字母，和剪贴板搜索同一个口径（"ni'hao" → nh）。
    val live = composing()
    val letters = remember(live) { ClipboardSearch.composingInitials(live, AndroidPinyinInitials::initialOf) }
    val hasQuery = typed.isNotBlank() || letters.isNotBlank()
    var results by remember { mutableStateOf(emptyList<ExpressionResult>()) }
    // 这一批结果对应哪一段输入：还没查完时不急着说「没找到」。
    var searched by remember { mutableStateOf<String?>(null) }
    val input = typed + "\u0000" + letters
    LaunchedEffect(input, revision) {
        if (!hasQuery) {
            results = emptyList()
            searched = input
            return@LaunchedEffect
        }
        delay(EXPRESSION_SEARCH_DEBOUNCE_MS)
        results = expressionSearchMerge(typed, letters)
        searched = input
    }
    val filtered = remember(results, kind, category) {
        if (kind == null && category == null) results
        else results.filter { result ->
            (kind == null || result.kind == kind) && (category == null || categoryOf[result.text] == category)
        }
    }
    when {
        // 表还在后台读：不说「没找到」，说正在准备。
        !ExpressionSearch.shared.isLoaded -> PanelEmptyHint("正在准备表情索引…", textColor, modifier.fillMaxSize())
        !hasQuery -> PanelEmptyHint("打字就能搜 Emoji、颜文字", textColor, modifier.fillMaxSize())
        filtered.isNotEmpty() -> SearchResultGrid(filtered, textColor, onPick, modifier)
        // 刚敲下去、这批结果还没出来：什么都不说，免得闪一下「没找到」。
        searched != input -> Box(modifier.fillMaxSize().testTag("expression-search-results"))
        else -> PanelEmptyHint("没找到，换个说法试试", textColor, modifier.fillMaxSize())
    }
}

/**
 * 两段查询合在一起：搜索框里已经上屏的字 [typed]，和正在拼的拼音首字母 [letters]。
 *
 * 不拼成一个串（那样会得到「笑k」这种谁都不匹配的东西），而是两段各查一遍：
 * 正在拼拼音时以它为序（用户刚敲的就是意图），已经上屏的字用来收窄；
 * 收窄完要是空了就退回只用拼音的那批，免得明明有东西却显示没找到。
 */
internal fun expressionSearchMerge(typed: String, letters: String): List<ExpressionResult> {
    val search = ExpressionSearch.shared
    val byText = typed.takeIf { it.isNotBlank() }?.let(search::search).orEmpty()
    val byLetters = letters.takeIf { it.isNotBlank() }?.let(search::search).orEmpty()
    return when {
        letters.isBlank() -> byText
        byText.isEmpty() -> byLetters
        else -> {
            val keep = byLetters.mapTo(HashSet(byLetters.size)) { it.text }
            byText.filter { it.text in keep }.ifEmpty { byLetters }
        }
    }
}

/** 结果区：Emoji 一条一格，颜文字按量出来的宽占整数格；格宽、行高跟表情网格同一套算法。 */
@Composable
private fun SearchResultGrid(
    results: List<ExpressionResult>,
    textColor: Color,
    onPick: (ExpressionResult) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        val grid = emojiGridGeometry(maxWidth.value, maxHeight.value)
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val faceStyle = remember(PANEL_LABEL_SIZE_SP, PANEL_LABEL_LINE_HEIGHT_SP) {
            TextStyle(fontSize = PANEL_LABEL_SIZE_SP.sp, lineHeight = PANEL_LABEL_LINE_HEIGHT_SP.sp)
        }
        // 每条颜文字在固定 15sp 下量一次宽，表情不量（固定一格）。
        // 结果上千条，这几项不变就不重量：换输入（结果变了）、改字号、改密度才重测。
        val faceWidths = remember(results, faceStyle, density) {
            results.map { result ->
                if (result.kind == ExpressionKind.Kaomoji)
                    measurer.measure(result.text, faceStyle, softWrap = false, maxLines = 1).size.width
                else 0
            }
        }
        val gapPx = with(density) { EXPRESSION_FLOW_GAP_DP.dp.toPx() }
        val insetPx = with(density) { (EXPRESSION_FACE_INSET_DP * 2f).dp.toPx() }
        val cellWidthDp = ((maxWidth.value - EXPRESSION_FLOW_GAP_DP * (grid.columns - 1)) / grid.columns)
            .coerceAtLeast(1f)
        val cellPx = with(density) { cellWidthDp.dp.toPx() }
        val spans = remember(faceWidths, cellPx, gapPx, insetPx, grid.columns) {
            faceWidths.map { width -> expressionFlowSpan(width.toFloat(), cellPx, gapPx, insetPx, grid.columns) }
        }
        ExpressionFlowGrid(results, spans, grid.columns, cellWidthDp, grid.rowHeightDp,
            modifier = Modifier.fillMaxSize().testTag("expression-search-results"),
            key = { "${it.kind}:${it.text}" }) { cellModifier, index, result, span ->
            // 这一格占 span 格：格宽乘格数，加上自己盖住的那几道缝，扣掉两侧内边距才是字能用的宽。
            // 和网格算格宽用的是同一个式子，量好能放下的宽不会凭空少一两像素。
            val availablePx = (with(density) {
                (cellWidthDp * span + EXPRESSION_FLOW_GAP_DP * (span - 1)).dp.toPx()
            } - insetPx).coerceAtLeast(1f)
            SearchResultCell(cellModifier, result, span >= grid.columns, availablePx,
                faceWidths[index], grid.rowHeightDp, textColor) { onPick(result) }
        }
    }
}

/** 一条结果：点一下上屏。表情不铺底；颜文字铺一层淡底，占了几格也看得出是一块。 */
@Composable
private fun SearchResultCell(
    modifier: Modifier,
    result: ExpressionResult,
    /** 已经占满整行：到这一步还宽不下，才允许缩字号。 */
    fullWidth: Boolean,
    /** 这条能用的宽（已扣掉两侧内边距），像素。 */
    availableWidthPx: Float,
    /** 15sp 下量出来的宽，像素。 */
    measuredWidthPx: Int,
    rowHeightDp: Float,
    textColor: Color,
    onClick: () -> Unit,
) {
    val face = result.kind == ExpressionKind.Kaomoji
    // 表情沿用表情面板那套：格高的 0.45，夹在 22..36sp，再乘 Emoji 显示大小倍率。
    val emojiFontSize = emojiIconFontSp(rowHeightDp, LocalKeyboardInputPreferences.current.emojiSizeScale)
    // 颜文字固定 15sp，宽了靠多占格子；只有占满整行仍宽不下时，才按「能用的宽 / 量出来的宽」等比缩。
    val fitted = PANEL_LABEL_SIZE_SP * availableWidthPx / measuredWidthPx.coerceAtLeast(1)
    val shrink = face && fullWidth && fitted < PANEL_LABEL_SIZE_SP
    val fontSize = when {
        !face -> emojiFontSize
        shrink -> fitted.coerceAtLeast(EXPRESSION_FACE_MIN_FONT_SIZE_SP)
        else -> PANEL_LABEL_SIZE_SP
    }
    // 缩到 8sp 这一底仍然宽不下，才用省略号。
    val truncated = shrink && fitted < EXPRESSION_FACE_MIN_FONT_SIZE_SP
    Box(modifier.height(rowHeightDp.dp).clip(RoundedCornerShape(4.dp))
        .background(if (face) textColor.copy(alpha = .08f) else Color.Transparent)
        .tolerantClick(onClick = onClick)
        .padding(horizontal = if (face) EXPRESSION_FACE_INSET_DP.dp else 2.dp)
        .testTag("expression-result:${result.text}"),
        contentAlignment = Alignment.Center) {
        Text(result.text, color = textColor, fontSize = fontSize.sp,
            lineHeight = if (face) PANEL_LABEL_LINE_HEIGHT_SP.sp else TextUnit.Unspecified,
            maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
            overflow = if (truncated) TextOverflow.Ellipsis else TextOverflow.Clip)
    }
}
