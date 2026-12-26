package com.kingzcheung.xime.ui.keyboard

import android.widget.Toast
import com.kingzcheung.xime.ui.common.wheelPages
import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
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
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.data.KaomojiData
import com.kingzcheung.xime.data.PersonalKaomoji
import com.kingzcheung.xime.data.RecentUsageStore
import kotlinx.coroutines.launch

/**
 * 自适应列数的基准格：一列至少这么宽，列数跟系统自适应网格一个式子算。
 *
 * 从 112 减到 56：一格 112dp 时长颜文字要占两格、两格留白三分之一，而一行只排得下三格，
 * 于是一行只能放一条。减半之后同一屏排六列，长的一条占三格、留白不到一成，一行正好两条；
 * 短的也从「一格一百多 dp 空一大半」变成贴近内容。整格量化在长条目上的浪费随基准格变小而变小。
 */
private const val KAOMOJI_GRID_CELL_DP = 56f

/** 网格左右各留 4dp，格与格、行与行之间也是 4dp。 */
private const val KAOMOJI_GRID_EDGE_DP = 4f
private const val KAOMOJI_GRID_GAP_DP = 4f

/** 一格最低多高：默认字号下单行字加不上内边距，就是它起作用。 */
private const val KAOMOJI_CELL_MIN_HEIGHT_DP = 40f

/** 一格里的行高与上下内边距：行高乘上字体缩放再加上下内边距，就是行高的底。 */
private const val KAOMOJI_LABEL_LINE_HEIGHT_SP = 22f
private const val KAOMOJI_CELL_VERTICAL_PADDING_DP = 4f

/** 量宽之外预留的余量：格子左右各 6dp 内边距，再多让一点，长颜文字不贴着格边。 */
private const val KAOMOJI_CELL_INSET_DP = 14f

@Composable
internal fun KaomojiKeyboard(onSelect: (String) -> Unit, modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onCategoryFeedback: (() -> Unit)? = null,
    picked: ArrayDeque<String> = remember { ArrayDeque() },
    /** 右下角两个浮键压住的高度：列表末尾留出这么高，最后一排颜文字不会藏在键下面。 */
    floatingBand: Dp = 0.dp,
    /** 停在哪个分类、每页滚到哪儿：面板为搜索让位时整块离开界面，这份记忆存在面板外面。 */
    memory: ExpressionPanelMemory = remember { ExpressionPanelMemory() },
    onAddPersonalKaomoji: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val clipboardManager = remember { ClipboardManager.getInstance(context) }
    var recent by remember { mutableStateOf(RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_KAOMOJI)) }
    // 「最近」页长按颜文字格弹出的操作卡片。
    var actionCard by remember { mutableStateOf<RecentItemActionTarget?>(null) }
    val panelCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // 三页一组：0 是「我的」（自己从剪贴板收进来的）、1 是最近、2 起是分类（和表情面板同一种排法）。
    // 左右滑就是换页，下面那排页签跟着跟。
    val categories = KaomojiData.categories
    val personalPage = 0
    val recentPage = 1
    val firstCategory = 2
    // 打开时回到上次看的那一页（11-29，和表情面板一样）：页签按名字记，插件增减分类后序号变了也认得。
    // 没记过时有记录就停在「最近」，没有记录才去第一个分类。
    val pageKeys = remember(categories) {
        listOf("personal", com.kingzcheung.xime.data.ExpressionPanelMemory.KAOMOJI_RECENT) + categories.map { it.name }
    }
    val initialPage = remember {
        com.kingzcheung.xime.data.ExpressionPanelMemory.indexOf(pageKeys, com.kingzcheung.xime.data.ExpressionPanelMemory.kaomojiPage(context))
            ?: if (recent.isEmpty()) firstCategory else recentPage
    }
    val pager = rememberPagerState(initialPage = initialPage, pageCount = { pageKeys.size })
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 停在哪一页随时记回去：进搜索时面板要离开界面，收起后再打开还停在原来那个分类。
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            pageKeys.getOrNull(page)?.let { com.kingzcheung.xime.data.ExpressionPanelMemory.setKaomojiPage(context, it) }
        }
    }
    LaunchedEffect(pager.currentPage) {
        actionCard = null
        if (tabs.layoutInfo.visibleItemsInfo.isNotEmpty() &&
            tabs.layoutInfo.visibleItemsInfo.none { it.index == pager.currentPage })
            tabs.animateScrollToItem(pager.currentPage)
    }
    // 在「最近」页上点时不立刻重排，离开这一页再刷新（和表情面板一样）。
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != recentPage) recent = RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_KAOMOJI)
    }
    // 点一枚颜文字：记进「最近」、交给面板上屏；个人页、分类页走同一条。
    val pick: (String) -> Unit = { face ->
        val updated = RecentUsageStore.record(context, RecentUsageStore.KEY_RECENT_KAOMOJI, face)
        if (pager.settledPage != recentPage) recent = updated
        if (picked.size >= 32) picked.removeFirst()
        picked.addLast(face)
        onSelect(face)
    }
    Box(modifier.fillMaxSize().onPlaced { panelCoords[0] = it }) {
    Column(Modifier.fillMaxSize()) {
        // 分类栏在上面，同表情（他 12-13：从上面打开的面板，操作在上面）。
        val chooseCategory: (Int) -> Unit = { page ->
            onCategoryFeedback?.invoke()
            scope.launch { pager.animateScrollToPage(page) }
        }
        ExpressionPanelBar {
            LazyRow(Modifier.weight(1f).wheelPages(pager).testTag("kaomoji-categories"), state = tabs,
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                item {
                    ExpressionCategoryTab("我的", pager.currentPage == personalPage, textColor, accentColor,
                        Modifier.testTag("kaomoji-personal")) {
                        chooseCategory(personalPage)
                    }
                }
                item {
                    ExpressionCategoryTab("最近", pager.currentPage == recentPage, textColor, accentColor, Modifier.testTag("kaomoji-recent")) {
                        chooseCategory(recentPage)
                    }
                }
                itemsIndexed(categories) { index, item ->
                    ExpressionCategoryTab(item.name, pager.currentPage == index + firstCategory, textColor, accentColor, Modifier.testTag("kaomoji-category:$index")) {
                        chooseCategory(index + firstCategory)
                    }
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("kaomoji-pages")) { page ->
        if (page == personalPage) {
            PersonalKaomojiPage(
                text = textColor,
                accent = accentColor,
                pick = pick,
                feedback = onCategoryFeedback,
                onOpenInput = onAddPersonalKaomoji,
            ) {
                recent = RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_KAOMOJI)
            }
            return@HorizontalPager
        }
        val faces = if (page == recentPage) recent else categories[page - firstCategory].faces
        if (faces.isEmpty()) PanelEmptyHint("暂无颜文字记录", textColor, Modifier.fillMaxSize())
        else BoxWithConstraints(Modifier.fillMaxSize()) {
            // 长颜文字占几格：按 16sp 下的实测宽度算，宽了就多占格子，不折行也不缩字。
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val style = LocalTextStyle.current.merge(TextStyle(fontSize = 16.sp))
            // 同一页的 faces 不变就不重量；换页、改字号、改密度才重测。
            val widths = remember(faces, density, style) {
                faces.associateWith { face ->
                    with(density) { measurer.measure(face, style, softWrap = false).size.width.toDp().value }
                }
            }
            val gap = KAOMOJI_GRID_GAP_DP
            val available = maxWidth.value - KAOMOJI_GRID_EDGE_DP * 2
            // 列数跟系统的自适应网格同一个式子：一列至少一格宽，塞得下几列就是几列。
            val columns = ((available + gap) / (KAOMOJI_GRID_CELL_DP + gap)).toInt().coerceAtLeast(1)
            val cellWidth = ((available - gap * (columns - 1)) / columns).coerceAtLeast(1f)
            // 行高：单行字按当前字体缩放算出来的行高，加得上下一圈内边距，至少 40dp。
            // 字号放大时行高跟着长，跟原来 heightIn(min = 40.dp) 一样不会被裁；
            // 行高只管行，不参与上面的列数与格宽。一页算一次，每行都用这一个值。
            val rowHeight = (KAOMOJI_LABEL_LINE_HEIGHT_SP * density.fontScale +
                KAOMOJI_CELL_VERTICAL_PADDING_DP * 2).coerceAtLeast(KAOMOJI_CELL_MIN_HEIGHT_DP)
            val spans = remember(faces, widths, cellWidth, columns) {
                faces.map { face ->
                    expressionFlowSpan(widths[face] ?: 0f, cellWidth, gap, KAOMOJI_CELL_INSET_DP, columns)
                }
            }
            // 这一页滚到哪儿：从 memory 里接上，离开组合时记回去（面板让位给搜索时整块都会离开）。
            // 记的是行下标：网格换成列表后一行可能放好几条，取值口径跟着变。
            val rememberedScroll = memory.kaomojiScrollAt(page)
            val listState = rememberLazyListState(
                rememberedScroll?.first ?: 0, rememberedScroll?.second ?: 0)
            DisposableEffect(listState) {
                onDispose {
                    memory.rememberKaomojiScroll(page, listState.firstVisibleItemIndex,
                        listState.firstVisibleItemScrollOffset)
                }
            }
            ExpressionFlowGrid(faces, spans, columns, cellWidth, rowHeight,
            modifier = Modifier.fillMaxSize().testTag("kaomoji-grid"),
            state = listState,
            // 右下角两个浮键压住的底部：末尾留出那么高，最后一排颜文字不会藏在键下面。
            contentPadding = PaddingValues(start = KAOMOJI_GRID_EDGE_DP.dp, top = 2.dp,
                end = KAOMOJI_GRID_EDGE_DP.dp, bottom = 2.dp + floatingBand),
            gapDp = gap,
            key = { it }) { cellModifier, _, face, _ ->
                val cell = remember { arrayOfNulls<LayoutCoordinates>(1) }
                Box(cellModifier.clip(RoundedCornerShape(KeyShapes.current.radius(8.dp)))
                    .background(textColor.copy(alpha = .08f)).testTag("kaomoji:$face")
                    .onPlaced { cell[0] = it }
                    .tolerantClick(onLongClick = if (page == recentPage) { {
                        val panel = panelCoords[0]
                        val coords = cell[0]
                        if (panel != null && panel.isAttached && coords != null && coords.isAttached) {
                            onCategoryFeedback?.invoke()
                            actionCard = RecentItemActionTarget(face, panel.localBoundingBoxOf(coords, false))
                        }
                    } } else null) {
                        pick(face)
                    }.padding(horizontal = 6.dp, vertical = KAOMOJI_CELL_VERTICAL_PADDING_DP.dp), contentAlignment = Alignment.Center) {
                    Text(face, color = textColor, fontSize = 16.sp, lineHeight = KAOMOJI_LABEL_LINE_HEIGHT_SP.sp, textAlign = TextAlign.Center)
                }
            }
        }
        }
    }
    val target = actionCard
    if (target != null) {
        val canAddToPersonal = target.text !in PersonalKaomoji.get(context) &&
            PersonalKaomoji.validate(context, target.text) is PersonalKaomoji.ValidationResult.Valid
        RecentItemActionCardOverlay(
            target = target,
            onDismiss = { actionCard = null },
            actions = buildList {
                if (canAddToPersonal) {
                    add(RecentItemAction("收进我的") {
                        PersonalKaomoji.add(context, target.text)
                        actionCard = null
                        Toast.makeText(context, "已收进我的", Toast.LENGTH_SHORT).show()
                    })
                }
                add(RecentItemAction("复制到剪贴板") {
                    clipboardManager.copyToSystemClipboard(target.text)
                    actionCard = null
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                })
                add(RecentItemAction("从最近使用删除", destructive = true) {
                    recent = RecentUsageStore.remove(context, RecentUsageStore.KEY_RECENT_KAOMOJI, target.text)
                    actionCard = null
                })
            },
        )
    }
    }
}
