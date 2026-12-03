package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.data.KaomojiData
import com.kingzcheung.xime.data.RecentUsageStore
import kotlinx.coroutines.launch
import kotlin.math.ceil

@Composable
internal fun KaomojiKeyboard(onSelect: (String) -> Unit, modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onCategoryFeedback: (() -> Unit)? = null,
    picked: ArrayDeque<String> = remember { ArrayDeque() },
    /** 右下角两个浮键压住的高度：列表末尾留出这么高，最后一排颜文字不会藏在键下面。 */
    floatingBand: Dp = 0.dp,
    /** 搜索态：网格不在组合里，换成结果区（滚到哪儿先记下，退出搜索回到原处）。 */
    searchOpen: Boolean = false,
) {
    val context = LocalContext.current
    var recent by remember { mutableStateOf(RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_KAOMOJI)) }
    // 搜索前每一页滚到哪儿：内容页不被搜索销毁，记在这一层，退出搜索照它回来。
    val gridScroll = remember { mutableMapOf<Int, Pair<Int, Int>>() }
    val searching = rememberUpdatedState(searchOpen)
    // Same as the emoji panel: page 0 is 最近, page i + 1 is category i, in tab order;
    // swiping the grid left/right moves between categories and the tab strip follows.
    val categories = KaomojiData.categories
    // 打开时有记录就停在「最近」，没有记录才去第一个分类（和表情面板一样）。
    val pager = rememberPagerState(initialPage = if (recent.isEmpty()) 1 else 0, pageCount = { categories.size + 1 })
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) {
        if (tabs.layoutInfo.visibleItemsInfo.isNotEmpty() &&
            tabs.layoutInfo.visibleItemsInfo.none { it.index == pager.currentPage })
            tabs.animateScrollToItem(pager.currentPage)
    }
    // 在「最近」页上点时不立刻重排，离开这一页再刷新（和表情面板一样）。
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != 0) recent = RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_KAOMOJI)
    }
    Column(modifier.fillMaxSize()) {
        // 搜索态 pager 不在组合里：这时点分类不切，退出后还是进来前那个分类。
        val chooseCategory: (Int) -> Unit = { page ->
            onCategoryFeedback?.invoke()
            scope.launch { if (!searching.value) pager.animateScrollToPage(page) }
        }
        // 搜索态：分类条画在面板上（两页共用一条，按收窄到的那一类列分类），这一页只留着自己的状态。
        if (!searchOpen) ExpressionPanelBar {
            LazyRow(Modifier.weight(1f).testTag("kaomoji-categories"), state = tabs,
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                item {
                    ExpressionCategoryTab("最近", pager.currentPage == 0, textColor, accentColor, Modifier.testTag("kaomoji-recent")) {
                        chooseCategory(0)
                    }
                }
                itemsIndexed(categories) { index, item ->
                    ExpressionCategoryTab(item.name, pager.currentPage == index + 1, textColor, accentColor, Modifier.testTag("kaomoji-category:$index")) {
                        chooseCategory(index + 1)
                    }
                }
            }
        }
        // 搜索态：网格不在组合里（结果区盖在面板上，见 EmojiKeyboardLayout），
        // 滚到哪儿先记下，退出搜索回到原处。
        if (!searchOpen) HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("kaomoji-pages")) { page ->
        val faces = if (page == 0) recent else categories[page - 1].faces
        if (faces.isEmpty()) PanelEmptyHint("暂无颜文字记录", textColor, Modifier.fillMaxSize())
        else BoxWithConstraints(Modifier.fillMaxSize()) {
            // Long faces span several cells instead of wrapping onto a second line.
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val style = LocalTextStyle.current.merge(TextStyle(fontSize = 16.sp))
            val widths = remember(faces, density, style) {
                faces.associateWith { measurer.measure(it, style, softWrap = false).size.width }
            }
            val gridWidth = with(density) { (maxWidth - 8.dp).toPx() }
            val gap = with(density) { 4.dp.toPx() }
            val padding = with(density) { 14.dp.toPx() }
            // 搜索态这一页会离开组合：搜索前滚到哪儿先记下，退出搜索照它回来（见 gridScroll）。
            val gridState = rememberLazyGridState(
                gridScroll[page]?.first ?: 0, gridScroll[page]?.second ?: 0)
            DisposableEffect(gridState) {
                onDispose {
                    if (searching.value) gridScroll[page] =
                        gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                }
            }
            LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize().testTag("kaomoji-grid"),
            state = gridState,
            // 右下角两个浮键压住的底部：末尾留出那么高，最后一排颜文字不会藏在键下面。
            contentPadding = PaddingValues(start = 4.dp, top = 2.dp, end = 4.dp, bottom = 2.dp + floatingBand), verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(faces, key = { it }, span = { face ->
                val cell = (gridWidth - gap * (maxLineSpan - 1)) / maxLineSpan
                val needed = (widths[face] ?: 0) + padding
                GridItemSpan(ceil((needed + gap) / (cell + gap)).toInt().coerceIn(1, maxLineSpan))
            }) { face ->
                Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(KeyShapes.current.radius(8.dp)))
                    .background(textColor.copy(alpha = .08f)).testTag("kaomoji:$face").clickable {
                        val updated = RecentUsageStore.record(context, RecentUsageStore.KEY_RECENT_KAOMOJI, face)
                        if (pager.settledPage != 0) recent = updated
                        if (picked.size >= 32) picked.removeFirst()
                        picked.addLast(face)
                        onSelect(face)
                    }.padding(horizontal = 6.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    Text(face, color = textColor, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                }
            }
            }
        }
        }
    }
}
