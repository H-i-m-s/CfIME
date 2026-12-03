package com.kingzcheung.xime.ui.keyboard

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.data.EmojiCategory
import com.kingzcheung.xime.data.EmojiSkinTone
import com.kingzcheung.xime.data.RecentUsageStore
import com.kingzcheung.xime.expression.ExpressionKind
import com.kingzcheung.xime.expression.ExpressionSearch
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.PluginResultItem
import com.kingzcheung.xime.ui.common.CompactMenuStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

@Composable
fun EmojiKeyboardLayout(
    onEmojiSelect: (String) -> Unit,
    onImageEmojiSelect: ((String) -> Unit)? = null,
    onBack: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    accentColor: Color,
    bottomPaddingDp: Int = 0,
    modifier: Modifier = Modifier,
    onHapticFeedback: (() -> Unit)? = null,
    /** 右下角删除键的上屏动作："delete" / "clear_all" / "undo_clear"，同主键盘删除键一个入口。 */
    onDeleteKey: (String) -> Unit = {},
    /** 按下、抬起的音效与振动，同主键盘删除键。 */
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null,
    pickedKaomoji: ArrayDeque<String> = remember { ArrayDeque() },
    /** 搜索态：面板只留一级行、二级行、结果区、搜索条，主键盘露在下面。进出由面板外面的状态管。 */
    searchOpen: Boolean = false,
    /** 放大镜和搜索条右端的关闭都走它：开着的关、关着的开。 */
    onSearchToggle: (() -> Unit)? = null,
    /** 搜索态里正在拼的拼音（回显串）；没在拼时返回空串。在结果区里读，只让结果区跟着重组。 */
    searchComposing: () -> String = { "" },
    /** 搜索条输入框的焦点变化：交给服务层，和工具面板那个输入框同一条路。 */
    onSearchFocusChange: ((Boolean) -> Unit)? = null,
    /** 搜索里点了一条结果：字进应用（这时按键还指着搜索框，得走专路）。 */
    onSearchPick: (String) -> Unit = {},
) {
    var faces by remember { mutableStateOf(false) }
    // 浮键跟表情格一样大：网格区域的宽高由表情页量到后报上来（切页不变），浮键和末尾留白都照它算。
    var gridWidthDp by remember { mutableStateOf(0f) }
    var gridHeightDp by remember { mutableStateOf(0f) }
    val metrics = if (gridWidthDp > 0f && gridHeightDp > 0f)
        remember(gridWidthDp, gridHeightDp) { expressionFloatingMetrics(gridWidthDp, gridHeightDp) } else null
    val floatingBand = metrics?.band ?: 0.dp
    val context = LocalContext.current
    // 搜索索引跟着面板走：面板出现时后台读表，离开一分钟后丢掉。搜索态进出、两页切换都不离开面板，
    // 所以这里不会被一次搜索往复误触发（见 ExpressionSearch.scheduleRelease）。
    DisposableEffect(Unit) {
        ExpressionSearch.shared.load(context)
        onDispose { ExpressionSearch.shared.scheduleRelease(EXPRESSION_SEARCH_RELEASE_MS) }
    }
    // 搜索态那一份状态：进搜索新建一份，退出即丢——搜索框的文字、一级二级的收窄都跟着清掉。
    val search = remember(searchOpen) { ExpressionSearchQuery() }
    // 字符 → 内置分类的反查表：面板打开时建一次，不跟着每次查询重建。
    val categoryOf = remember { expressionCategoryTable() }
    Box(modifier.fillMaxSize().keyboardPanelBackground(backgroundColor).padding(bottom = bottomPaddingDp.dp)) {
        // 顶部一级行（模式页签 + 放大镜）两个页面共用，只画一次；二级的分类条由各页面自己画。
        Column(Modifier.fillMaxSize()) {
            ExpressionModeBar(
                faces = faces,
                searchOpen = searchOpen,
                chosenKind = search.kind,
                textColor = textColor,
                accentColor = accentColor,
                // 搜索态里页签是收窄、不是切页：切页会把另一页的分类与滚动位置弄丢（退出搜索要回得去）。
                onSelectEmoji = {
                    onHapticFeedback?.invoke()
                    if (searchOpen) search.toggleKind(ExpressionKind.Emoji) else faces = false
                },
                onSelectKaomoji = {
                    onHapticFeedback?.invoke()
                    if (searchOpen) search.toggleKind(ExpressionKind.Kaomoji) else faces = true
                },
                onSearchToggle = { onHapticFeedback?.invoke(); onSearchToggle?.invoke() },
            )
            // 搜索态的二级行画在面板上：两页共用一条，跟着收窄到的那一类列分类（页自己的分类条这时不画）。
            if (searchOpen) ExpressionSearchCategoryBar(
                query = search,
                pageKind = if (faces) ExpressionKind.Kaomoji else ExpressionKind.Emoji,
                textColor = textColor,
                accentColor = accentColor,
                onPick = { onHapticFeedback?.invoke() },
            )
            // 内容区吃掉一级行剩下的高度（二级的分类条在页面自己的 Column 里），两页共用这一块。
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (faces) KaomojiKeyboard(onEmojiSelect, textColor = textColor, accentColor = accentColor,
                    onCategoryFeedback = onHapticFeedback,
                    picked = pickedKaomoji, floatingBand = floatingBand, searchOpen = searchOpen)
                else EmojiContent(onEmojiSelect, onImageEmojiSelect, backgroundColor, textColor,
                    accentColor, onHapticFeedback, floatingBand, searchOpen) { widthDp, heightDp ->
                    gridWidthDp = widthDp
                    gridHeightDp = heightDp
                }
                // 结果盖在页上：两页都留着（分类、滚动位置回来才好复原），搜索态里它们什么都不画。
                if (searchOpen) ExpressionSearchResults(
                    query = search,
                    composing = searchComposing,
                    categoryOf = categoryOf,
                    textColor = textColor,
                    onPick = { result ->
                        // 只有点到的这一条记进最近使用（和面板里直接点一样），搜到多少都不写回去。
                        RecentUsageStore.record(context,
                            if (result.kind == ExpressionKind.Emoji) RecentUsageStore.KEY_RECENT_EMOJIS
                            else RecentUsageStore.KEY_RECENT_KAOMOJI, result.text)
                        // 颜文字还记下刚上屏的这一串：删除时整串一起删。
                        if (result.kind == ExpressionKind.Kaomoji) {
                            if (pickedKaomoji.size >= 32) pickedKaomoji.removeFirst()
                            pickedKaomoji.addLast(result.text)
                        }
                        onSearchPick(result.text)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // 搜索条贴在面板最下面，也就是主键盘上沿：上面是结果区，再上面是二级、一级。
            if (searchOpen) ExpressionSearchBar(
                textColor = textColor,
                onTextChange = { search.typed = it },
                onFocusChange = { focused -> onSearchFocusChange?.invoke(focused) },
                onClose = { onHapticFeedback?.invoke(); onSearchToggle?.invoke() },
            )
        }
        // 删除和换行叠在网格最右一列的最后两格上，右边缘、底边都贴网格；网格末尾给它们让位（见 [EmojiGridReflow]）。
        // 搜索态面板底下是搜索条，浮键没地方待，收起来。
        if (!searchOpen) metrics?.let { floating ->
            ExpressionFloatingKeys(
                textColor = textColor,
                metrics = floating,
                delete = ExpressionDeleteActions(
                    onKey = onDeleteKey,
                    onPressDown = onKeyPressDown?.let { down -> { down("delete") } },
                    onRelease = onKeyRelease?.let { up -> { up("delete") } },
                ),
                onEnter = { onEmojiSelect("enter") },
                // 网格左右各留 4dp，键的右边缘跟网格右边缘对齐；底边贴着网格底边。
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp),
            )
        }
    }
}

@Composable
private fun EmojiContent(
    onEmojiSelect: (String) -> Unit,
    onImageEmojiSelect: ((String) -> Unit)?,
    backgroundColor: Color,
    textColor: Color,
    accentColor: Color,
    onHapticFeedback: (() -> Unit)?,
    /** 右下角两个浮键压住的高度：末尾留出这么高，内容和浮键才不打架。 */
    floatingBand: Dp,
    /** 搜索态：这一页换成结果区；滚到哪儿先记下（见 gridScroll），退出搜索回到原处。 */
    searchOpen: Boolean,
    onGridArea: (Float, Float) -> Unit,
) {
    val context = LocalContext.current
    val clipboardManager = remember { ClipboardManager.getInstance(context) }
    // 搜索态网格会离开组合：搜索前滚到哪儿先记在这里（内容页不被搜索销毁），退出搜索回到原处。
    // 左右切页被回收时不记，和原来一样从头开始。
    val gridScroll = remember { mutableMapOf<Int, Pair<Int, Int>>() }
    val searching = rememberUpdatedState(searchOpen)
    val allCategories by ExtensionManager.emojiCategoriesFlow.collectAsStateWithLifecycle()
    var recentEmojis by remember {
        mutableStateOf(RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_EMOJIS))
    }
    // One category strip for built-ins and plugins, in exactly the pager's order.
    // No separate plugin-group bar or bottom navigation consuming content height.
    val categories = remember(allCategories, recentEmojis) {
        listOf(EmojiCategory(name = "最近使用", icon = "🕘", emojis = recentEmojis)) +
            allCategories.filter { !it.isPlugin } + allCategories.filter { it.isPlugin }
    }
    // 打开时有最近使用就停在「最近使用」；还没有记录时才去第一个内置分类（笑脸）。
    val startOnRecent = remember { recentEmojis.isNotEmpty() }
    val pager = rememberPagerState(initialPage = if (!startOnRecent && categories.size > 1) 1 else 0,
        pageCount = { categories.size })
    var initialCategoryChosen by remember { mutableStateOf(startOnRecent || categories.size > 1) }
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(categories.size) {
        if (!initialCategoryChosen && categories.size > 1) {
            pager.scrollToPage(1)
            initialCategoryChosen = true
        }
    }
    LaunchedEffect(pager.currentPage, categories.size) {
        if (tabs.layoutInfo.visibleItemsInfo.isNotEmpty() &&
            tabs.layoutInfo.visibleItemsInfo.none { it.index == pager.currentPage })
            tabs.animateScrollToItem(pager.currentPage.coerceAtMost(categories.lastIndex))
    }
    // 长按可加肤色的表情：在格子上方弹出原色 + 5 种肤色；点按仍是原表情。
    var tonePicker by remember { mutableStateOf<SkinTonePicker?>(null) }
    val panelCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    LaunchedEffect(pager.currentPage) { tonePicker = null }
    // 正在「最近使用」页上点时只记下来，不立刻重排，免得表情在手指下面换位置；离开这一页再刷新。
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != 0) recentEmojis = RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_EMOJIS)
    }
    val recordRecent: (String) -> Unit = { emoji ->
        val updated = RecentUsageStore.record(context, RecentUsageStore.KEY_RECENT_EMOJIS, emoji)
        if (pager.settledPage != 0) recentEmojis = updated
    }
    // 搜索态 pager 不在组合里：这时点分类不切，退出后还是进来前那个分类。
    val chooseCategory: (Int) -> Unit = { index ->
        onHapticFeedback?.invoke()
        scope.launch { if (!searching.value) pager.animateScrollToPage(index) }
    }
    Column(Modifier.fillMaxSize().onPlaced { panelCoords[0] = it }) {
        // 搜索态：分类条画在面板上（两页共用一条，按收窄到的那一类列分类），这一页只留着自己的状态。
        if (!searchOpen) ExpressionPanelBar {
            LazyRow(Modifier.weight(1f).testTag("emoji-categories"), state = tabs,
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                itemsIndexed(categories) { index, category ->
                    val samePlugin = category.isPlugin && categories.count { it.isPlugin && it.pluginId == category.pluginId } > 1
                    val label = if (category.isPlugin) {
                        if (samePlugin) category.name else category.pluginIcon?.text ?: category.icon
                    } else category.icon
                    // Asset-only plugin icons keep their image; the category name is
                    // always exposed for accessibility and multi-category plugins.
                    val asset = category.pluginIcon?.assetName.takeIf { category.isPlugin && !samePlugin }
                    if (asset != null) {
                        // 只有图标的插件分类没有文字：选中照样用下方短横线，不再挂胶囊底。
                        Column(Modifier.heightIn(min = PanelCategoryUnderlineItemHeight).testTag("emoji-category:$index")
                            .tolerantClick { chooseCategory(index) }
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(asset, category.name, Modifier.size(24.dp), contentScale = ContentScale.Fit)
                            Box(Modifier.padding(top = PanelCategoryUnderlineGap).width(24.dp)
                                .height(PanelCategoryUnderlineHeight)
                                .clip(RoundedCornerShape(1.dp))
                                .background(if (index == pager.currentPage) accentColor else Color.Transparent))
                        }
                    } else ExpressionCategoryTab(label, index == pager.currentPage, textColor, accentColor,
                        Modifier.testTag("emoji-category:$index"), description = category.name) {
                        chooseCategory(index)
                    }
                }
            }
        }
        // 搜索态：网格不在组合里（结果区盖在面板上，见 EmojiKeyboardLayout），
        // 当前滚到哪儿记在下面那份记录里，退出搜索回到原处。
        if (!searchOpen) HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("emoji-pages")) { page ->
            val category = categories[page]
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                val gridWidthDp = maxWidth.value
                val gridHeightDp = maxHeight.value
                // 浮键要知道一格表情多大：把量到的网格区域报上去，面板那边只算一次，切页不变。
                SideEffect { onGridArea(gridWidthDp, gridHeightDp) }
                val grid = emojiGridGeometry(gridWidthDp, gridHeightDp)
                // 这一页滚到哪儿：搜索态这一页会离开组合，退出搜索照它回来（见 gridScroll）。
                val listState = rememberLazyListState(
                    gridScroll[page]?.first ?: 0, gridScroll[page]?.second ?: 0)
                DisposableEffect(listState) {
                    onDispose {
                        if (searching.value) gridScroll[page] =
                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                    }
                }
                val pluginItems = category.emojiItems
                if (category.isPlugin && pluginItems != null) {
                    val hasImages = pluginItems.any { it.imageUrl != null }
                    val columns = if (category.layoutColumns > 0) category.layoutColumns
                        else if (hasImages) (maxWidth.value / 64f).toInt().coerceAtLeast(1) else grid.columns
                    val itemHeight = if (category.layoutItemHeightDp > 0) category.layoutItemHeightDp
                        else if (hasImages) 60 else 40
                    val rows = remember(pluginItems, columns) { pluginItems.chunked(columns) }
                    // 插件页格子高矮由插件自己定，末尾让位算不准：改为末尾留出浮键那么高，最后一排不会藏在键下面。
                    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = floatingBand),
                        verticalArrangement = Arrangement.spacedBy(if (hasImages) 6.dp else 2.dp)) {
                        items(rows, key = { it.firstOrNull()?.id ?: it.hashCode() }) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { item ->
                                    PluginEmojiButton(item, onClick = {
                                        val imageUrl = item.imageUrl
                                        when {
                                            imageUrl != null && onImageEmojiSelect != null -> onImageEmojiSelect(imageUrl)
                                            imageUrl != null -> {
                                                val success = clipboardManager.copyImageToSystemClipboard(imageUrl, item.text)
                                                Toast.makeText(context, if (success) "已复制表情，可粘贴发送" else "复制失败", Toast.LENGTH_SHORT).show()
                                            }
                                            else -> onEmojiSelect(item.insertText ?: item.text)
                                        }
                                    }, defaultHeightDp = itemHeight, backgroundColor = backgroundColor,
                                        textColor = textColor, modifier = Modifier.weight(1f))
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                } else if (category.emojis.isEmpty()) {
                    PanelEmptyHint("暂无表情记录", textColor, Modifier.fillMaxSize())
                } else {
                    // 右下角两个浮键压在最右一列的最后两排：用户自己滑到末尾停下时，只让被压住的那几格让位，
                    // 让出来的格子先填末尾空位，末尾排满才新起一排；往回滑够一排就恢复满列。
                    val pitchDp = grid.rowHeightDp + 2f
                    val covered = EmojiGridReflow.trailingRows(floatingBand.value, pitchDp)
                    val density = LocalDensity.current
                    val pitchPx = with(density) { pitchDp.dp.roundToPx() }
                    val gapPx = with(density) { 2.dp.roundToPx() }
                    val plainRowCount = remember(category.emojis, grid.columns) {
                        if (grid.columns <= 0) 0 else (category.emojis.size + grid.columns - 1) / grid.columns
                    }
                    var notch by remember(category.emojis.size, grid.columns, covered) { mutableStateOf(false) }
                    // 用户自己滑过没有：打开面板、左右切页、让位自己的滚动都不算。
                    var scrolled by remember(category.emojis.size, grid.columns) { mutableStateOf(false) }
                    val rows = remember(category.emojis, grid.columns, covered, notch) {
                        EmojiGridReflow.rows(category.emojis, grid.columns, covered, notch)
                    }
                    LaunchedEffect(listState, plainRowCount, grid.columns, covered, pitchPx, gapPx) {
                        if (covered <= 0) return@LaunchedEffect
                        snapshotFlow {
                            Triple(
                                listState.firstVisibleItemIndex * pitchPx + listState.firstVisibleItemScrollOffset,
                                listState.layoutInfo.viewportSize.height,
                                listState.isScrollInProgress,
                            )
                        }.collect { (pos, viewport, scrolling) ->
                            val max = EmojiGridReflow.maxScroll(plainRowCount, pitchPx, gapPx, viewport)
                            // 程序滚动只有让位之后那一跑（那时 notch 已经为真），所以这里数到的是用户自己滚的。
                            if (scrolling && !notch) scrolled = true
                            val next = EmojiGridReflow.shouldNotch(notch, pos, max, pitchPx,
                                settled = !scrolling, scrolled = scrolled)
                            if (next != notch) notch = next
                        }
                    }
                    // 让位以后末尾多出一排：等它真的铺出来再滚进去，看着就是网格为浮键让出位置。
                    // 没多出排（让出来的格子填进了末尾空位）就不用滚。
                    LaunchedEffect(notch, rows.size) {
                        if (!notch) return@LaunchedEffect
                        val grownRows = rows.size - plainRowCount
                        if (grownRows <= 0) return@LaunchedEffect
                        val target = rows.size
                        withTimeoutOrNull(500) {
                            snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it >= target }
                            listState.animateScrollBy((pitchPx * grownRows).toFloat())
                        }
                    }
                    LazyColumn(Modifier.fillMaxSize(), state = listState,
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(rows) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                row.forEach { emoji ->
                                    val tones = remember(emoji) { EmojiSkinTone.variants(emoji) }
                                    EmojiButton(emoji, {
                                        recordRecent(emoji)
                                        onEmojiSelect(emoji)
                                    }, Modifier.weight(1f).height(grid.rowHeightDp.dp), grid.rowHeightDp,
                                        onLongClick = tones.takeIf { it.isNotEmpty() }?.let { { cell: LayoutCoordinates ->
                                            val panel = panelCoords[0]
                                            if (panel != null && panel.isAttached && cell.isAttached) {
                                                onHapticFeedback?.invoke()
                                                tonePicker = SkinTonePicker(tones, panel.localBoundingBoxOf(cell, false))
                                            }
                                        } })
                                }
                                repeat(grid.columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
    tonePicker?.let { picker ->
        SkinTonePickerOverlay(picker, onPick = { emoji ->
            tonePicker = null
            recordRecent(emoji)
            onEmojiSelect(emoji)
        }, onDismiss = { tonePicker = null })
    }
}

private data class SkinTonePicker(val variants: List<String>, val anchor: Rect)

/** 肤色条：盖在表情面板上，点条外任何地方只关闭，不会顺手打出下面的表情。 */
@Composable
private fun SkinTonePickerOverlay(picker: SkinTonePicker, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = keyboardCardColors()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cardPadding = 4.dp
        val fitWidth = (maxWidth - cardPadding * 2) / picker.variants.size
        val itemSize = with(density) { picker.anchor.height.toDp() }.coerceIn(40.dp, 56.dp).coerceAtMost(fitWidth)
        val anchor = picker.anchor
        Layout(content = {
            Box(Modifier.fillMaxSize().testTag("emoji-skin-tone-dismiss")
                .pointerInput(Unit) { detectTapGestures { onDismiss() } })
            Row(Modifier.shadow(CompactMenuStyle.Elevation, CompactMenuStyle.Shape)
                .clip(CompactMenuStyle.Shape).background(colors.card)
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("emoji-skin-tones").padding(cardPadding)) {
                picker.variants.forEachIndexed { index, variant ->
                    Box(Modifier.size(itemSize).clip(RoundedCornerShape(8.dp))
                        .clickable { onPick(variant) }.testTag("emoji-skin-tone:$index"),
                        contentAlignment = Alignment.Center) {
                        Text(variant, fontSize = (itemSize.value * 0.55f).coerceIn(20f, 32f).sp,
                            textAlign = TextAlign.Center)
                    }
                }
            }
        }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val scrim = measurables[0].measure(Constraints.fixed(width, height))
            val card = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
            val gap = 4.dp.roundToPx()
            val x = (anchor.center.x - card.width / 2f).roundToInt()
                .coerceIn(0, (width - card.width).coerceAtLeast(0))
            val above = anchor.top - gap - card.height
            val y = (if (above >= 0f) above else anchor.bottom + gap).roundToInt()
                .coerceIn(0, (height - card.height).coerceAtLeast(0))
            layout(width, height) {
                scrim.place(0, 0)
                card.place(x, y)
            }
        }
    }
}

@Composable
fun EmojiButton(
    emoji: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cellHeightDp: Float? = null,
    /** 非空时长按回调，带上格子坐标（肤色条据此定位）。 */
    onLongClick: ((LayoutCoordinates) -> Unit)? = null,
) {
    val cell = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier = modifier
            .then(if (cellHeightDp == null) Modifier.aspectRatio(1f) else Modifier)
            .then(if (onLongClick != null) Modifier.onPlaced { cell[0] = it } else Modifier)
            .clip(RoundedCornerShape(4.dp))
            .tolerantClick(onLongClick = onLongClick?.let { callback -> { cell[0]?.let(callback) } },
                onClick = onClick)
            .keyGlow(Modifier.clip(RoundedCornerShape(4.dp)), liquid = false),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emoji,
            fontSize = (cellHeightDp?.let { (it * 0.45f).coerceIn(22f, 36f) } ?: 22f).sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun PluginEmojiButton(
    emojiItem: PluginResultItem,
    onClick: () -> Unit,
    defaultHeightDp: Int = 40,
    backgroundColor: Color = Color.Unspecified,
    textColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLightTheme =
        (backgroundColor.red + backgroundColor.green + backgroundColor.blue) / 3f > 0.5f
    val buttonBackgroundColor = if (isLightTheme) Color.White.copy(alpha = 0.8f)
    else Color.LightGray.copy(alpha = 0.15f)
    val contentColor = if (isLightTheme) Color.Black else textColor

    Box(
        modifier = modifier
            .height(defaultHeightDp.dp)
            .then(
                if (emojiItem.imageUrl != null) Modifier.aspectRatio(1f)
                else Modifier.fillMaxWidth()
            )
            .clip(RoundedCornerShape(4.dp))
            .background(buttonBackgroundColor)
            .tolerantClick(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        if (emojiItem.imageUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(emojiItem.imageUrl)
                    // 高频网格滚动场景：关闭渐显动画，降低加载突发期的重绘压力
                    .crossfade(false)
                    .build(),
                contentDescription = emojiItem.text,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp),
                contentScale = ContentScale.Fit
            )
        } else {
            Text(
                text = emojiItem.text,
                fontSize = 12.sp,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
