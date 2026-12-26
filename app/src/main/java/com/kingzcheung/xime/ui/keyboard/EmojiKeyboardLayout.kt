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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.kingzcheung.xime.expression.ExpressionSearch
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.PluginResultItem
import com.kingzcheung.xime.ui.common.CompactMenuStyle
import com.kingzcheung.xime.ui.common.wheelPages
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    /** 右下角回车键的键面文字（发送、搜索、完成……）：跟主键盘回车取自同一处。 */
    enterKeyText: String = "换行",
    /** 回车键长按做的事：键面写着发送时换行，其余时候为空（长按不算点一下），同主键盘回车。 */
    onEnterLongPress: (() -> Unit)? = null,
    pickedKaomoji: ArrayDeque<String> = remember { ArrayDeque() },
    /**
     * 面板停在哪儿（页签、分类、滚动位置）。面板为搜索让位时会整个离开界面，
     * 这份记忆存在面板外面，回来照它复原；不传就是只有这一份面板自己的临时记忆。
     */
    memory: ExpressionPanelMemory = remember { ExpressionPanelMemory() },
    /** 放大镜：进搜索区（搜索区画在键盘主体上方，面板这时收起来，见 ExpressionSearchArea）。 */
    onSearchToggle: (() -> Unit)? = null,
    /** 打开「添加颜文字」键盘输入框；null 时在面板内展开单行输入框（预览与测试用）。 */
    onAddPersonalKaomoji: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val legacyMemory = com.kingzcheung.xime.data.ExpressionPanelMemory
    // 复位（收起键盘、换输入框）之后重新读一遍：面板可能还没离开界面，remember 不会自己重来。
    val revision = memory.revision
    // 面板停在哪个页签：内置两页按标识记，插件页签也记标识；没记过的内置表情页接着读旧的「上次模式」。
    var tabId by remember(revision) {
        val remembered = memory.tabId
        val legacyKaomoji = remembered == EXPRESSION_TAB_EMOJI && legacyMemory.kaomojiMode(context)
        mutableStateOf(if (legacyKaomoji) EXPRESSION_TAB_KAOMOJI else remembered)
    }
    // 一级行：内置两页在前，插件声明的页签按它们的顺序接在后面。
    val pluginTabs by ExtensionManager.pluginTabsFlow.collectAsStateWithLifecycle()
    val modeEntries = remember(pluginTabs) { expressionModeEntries(pluginTabs) }
    // 记住的页签可能已经不在了（插件卸了）：退回内置表情页。
    val activeTabId = tabId.takeIf { id -> modeEntries.any { it.id == id } } ?: EXPRESSION_TAB_EMOJI
    // 页签随时记回去（退回内置表情页的那个也算）：进搜索时面板要离开界面，回来还停在原来那一页。
    SideEffect {
        memory.tabId = activeTabId
        legacyMemory.setKaomojiMode(context, activeTabId == EXPRESSION_TAB_KAOMOJI)
    }
    val pluginTab = pluginTabs.firstOrNull { it.id == activeTabId }
    // 浮键跟表情格一样大：网格区域的宽高由表情页量到后报上来（切页不变），浮键和末尾留白都照它算。
    var gridWidthDp by remember { mutableStateOf(0f) }
    var gridHeightDp by remember { mutableStateOf(0f) }
    // 搜索索引跟着面板预读：面板一出现就后台读表，进搜索时结果通常立刻就有。
    // 搜索区自己守着它（ExpressionSearchArea），离开一分钟后丢掉。
    DisposableEffect(Unit) {
        ExpressionSearch.shared.load(context)
        onDispose { ExpressionSearch.shared.scheduleRelease(EXPRESSION_SEARCH_RELEASE_MS) }
    }
    BoxWithConstraints(modifier.fillMaxSize().keyboardPanelBackground(backgroundColor)
        .padding(bottom = bottomPaddingDp.dp)) {
        // 浮键的尺寸两级来源：表情页量到网格区域会报上来，有报就用报的，切页也不变。
        // 没报（等于 0，一进来就停在插件页签或颜文字页）就按面板自身尺寸估：
        // 宽去掉两侧各 4dp，高去掉一级行和二级分类行；插件页签只有一个分类时不画分类条，就不减它。
        // 判据只看「报上来的值大于零」：表情页第一次组合就报，不会从精确切回估算。
        val reported = gridWidthDp > 0f && gridHeightDp > 0f
        val categoryRowDp = if (pluginTab != null && pluginTab.categories.size <= 1) 0f
            else PANEL_CATEGORY_ROW_HEIGHT_DP.toFloat()
        val keyWidth = if (reported) gridWidthDp else (maxWidth.value - 8f).coerceAtLeast(1f)
        val keyHeight = if (reported) gridHeightDp
            else (maxHeight.value - PANEL_TOP_ROW_HEIGHT_DP - categoryRowDp).coerceAtLeast(1f)
        val metrics = remember(keyWidth, keyHeight) { expressionFloatingMetrics(keyWidth, keyHeight) }
        val floatingBand = metrics.band
        // 复位（收起键盘、换输入框）之后从头开：页签、分类、滚到哪儿都重新读一遍。
        key(revision) {
            // 顶部一级行（内置两页 + 插件页签 + 放大镜）各页共用，只画一次；二级的分类条由各页面自己画。
            Column(Modifier.fillMaxSize()) {
                ExpressionModeBar(
                    entries = modeEntries,
                    selectedTabId = activeTabId,
                    searchOpen = false,
                    chosenKind = null,
                    textColor = textColor,
                    accentColor = accentColor,
                    onSelect = { entry ->
                        onHapticFeedback?.invoke()
                        tabId = entry.id
                    },
                    onSearchToggle = { onHapticFeedback?.invoke(); onSearchToggle?.invoke() },
                )
                // 内容区吃掉一级行剩下的高度（二级的分类条在页面自己的 Column 里），各页共用这一块。
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val plugin = pluginTab
                    when {
                        plugin != null -> PluginEmojiTabPanel(plugin, textColor, accentColor, backgroundColor,
                            floatingBand, memory, onEmojiSelect, onImageEmojiSelect, onHapticFeedback)
                        activeTabId == EXPRESSION_TAB_KAOMOJI -> KaomojiKeyboard(onEmojiSelect, textColor = textColor,
                            accentColor = accentColor, onCategoryFeedback = onHapticFeedback, memory = memory,
                            picked = pickedKaomoji, floatingBand = floatingBand,
                            onAddPersonalKaomoji = onAddPersonalKaomoji)
                        else -> EmojiContent(onEmojiSelect, onImageEmojiSelect, backgroundColor, textColor,
                            accentColor, onHapticFeedback, floatingBand, memory) { widthDp, heightDp ->
                            // 只收正数：量到 0 的那一帧不覆盖已有的精确值，免得浮键在精确与估算之间来回跳。
                            if (widthDp > 0f && heightDp > 0f) {
                                gridWidthDp = widthDp
                                gridHeightDp = heightDp
                            }
                        }
                    }
                }
            }
        }
        // 删除和回车叠在网格最右一列的最后两格上，右边缘、底边都贴网格；网格末尾给它们让位（见 [EmojiGridReflow]）。
        ExpressionFloatingKeys(
            textColor = textColor,
            metrics = metrics,
            delete = ExpressionDeleteActions(
                onKey = onDeleteKey,
                onPressDown = onKeyPressDown?.let { down -> { down("delete") } },
                onRelease = onKeyRelease?.let { up -> { up("delete") } },
            ),
            enterKeyText = enterKeyText,
            onEnter = { onEmojiSelect("enter") },
            // 回车键跟主键盘回车同源：键面文字、按下抬起、长按换行都照那一套，动作名也是 "enter"。
            enterPressDown = onKeyPressDown?.let { down -> { down("enter") } },
            enterRelease = onKeyRelease?.let { up -> { up("enter") } },
            enterLongPress = onEnterLongPress,
            // 网格左右各留 4dp，键的右边缘跟网格右边缘对齐；底边贴着网格底边。
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp),
        )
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
    /** 面板停在哪个分类、每页滚到哪儿：面板离开界面（进搜索）之前存在这里，回来照它复原。 */
    memory: ExpressionPanelMemory,
    onGridArea: (Float, Float) -> Unit,
) {
    val context = LocalContext.current
    val clipboardManager = remember { ClipboardManager.getInstance(context) }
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
    // 打开时停在上次那一页（分类可能被插件增减，按现在的页数夹一次）；没记过时有最近使用就停在「最近使用」，
    // 还没有记录时才去第一个内置分类（笑脸）。
    val startOnRecent = remember { recentEmojis.isNotEmpty() }
    val restoredPage = memory.emojiPage.takeIf { it in categories.indices }
    val pager = rememberPagerState(initialPage = restoredPage ?: if (!startOnRecent && categories.size > 1) 1 else 0,
        pageCount = { categories.size })
    var initialCategoryChosen by remember { mutableStateOf(startOnRecent || categories.size > 1) }
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 停在哪一页随时记回去：进搜索时面板要离开界面，回来还停在原来那个分类。
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { memory.emojiPage = it } }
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
    // 最近使用页长按弹出的操作卡片（删除、复制、肤色变体）。
    var recentActionCard by remember { mutableStateOf<RecentItemActionTarget?>(null) }
    val panelCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    LaunchedEffect(pager.currentPage) {
        tonePicker = null
        recentActionCard = null
    }
    // 正在「最近使用」页上点时只记下来，不立刻重排，免得表情在手指下面换位置；离开这一页再刷新。
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != 0) recentEmojis = RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_EMOJIS)
    }
    val recordRecent: (String) -> Unit = { emoji ->
        val updated = RecentUsageStore.record(context, RecentUsageStore.KEY_RECENT_EMOJIS, emoji)
        if (pager.settledPage != 0) recentEmojis = updated
    }
    val chooseCategory: (Int) -> Unit = { index ->
        onHapticFeedback?.invoke()
        scope.launch { pager.animateScrollToPage(index) }
    }
    Column(Modifier.fillMaxSize().onPlaced { panelCoords[0] = it }) {
        ExpressionPanelBar {
            LazyRow(Modifier.weight(1f).wheelPages(pager).testTag("emoji-categories"), state = tabs,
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
                        Column(Modifier.heightIn(min = PANEL_CATEGORY_ITEM_HEIGHT_DP.dp).testTag("emoji-category:$index")
                            .tolerantClick { chooseCategory(index) }
                            .padding(horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            AsyncImage(asset, category.name, Modifier.size(24.dp), contentScale = ContentScale.Fit)
                            Box(Modifier.padding(top = PANEL_UNDERLINE_GAP_DP.dp).width(24.dp)
                                .height(PANEL_UNDERLINE_THICKNESS_DP.dp)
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
        // 当前的分类页：进搜索时面板会离开界面，每页滚到哪儿都记在 memory 里，回来照它复原。
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("emoji-pages")) { page ->
            val category = categories[page]
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                val gridWidthDp = maxWidth.value
                val gridHeightDp = maxHeight.value
                // 浮键要知道一格表情多大：把量到的网格区域报上去，面板那边只算一次，切页不变。
                SideEffect { onGridArea(gridWidthDp, gridHeightDp) }
                val emojiSizeScale = KeyboardInputPreferences.normalizeEmojiSizeScale(
                    LocalKeyboardInputPreferences.current.emojiSizeScale,
                )
                val grid = emojiGridGeometry(gridWidthDp, gridHeightDp)
                // 这一页滚到哪儿：从 memory 里接上，离开组合时记回去（面板让位给搜索时整块都会离开）。
                val rememberedScroll = memory.emojiScrollAt(page)
                val listState = rememberLazyListState(
                    rememberedScroll?.first ?: 0, rememberedScroll?.second ?: 0)
                DisposableEffect(listState) {
                    onDispose {
                        memory.rememberEmojiScroll(page, listState.firstVisibleItemIndex,
                            listState.firstVisibleItemScrollOffset)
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
                    // 让位后的行摊平成一条条，顺序就是让位后的顺序；行界自己交给组件，
                    // 不让它贪心补位：让位后末尾那几排「最右一列空着」正是让位本身。
                    val flatEmojis = remember(rows) { rows.flatten() }
                    val rowRanges = remember(rows) {
                        var start = 0
                        rows.map { row ->
                            val range = start until start + row.size
                            start += row.size
                            range
                        }
                    }
                    // 表情每条一格，不用量宽。
                    val unitSpans = remember(flatEmojis.size) { List(flatEmojis.size) { 1 } }
                    // 格子尺寸跟满行时一致：行不满也不撑开，剩下的空着（浮键就压在那里）。
                    val cellWidthDp = ((gridWidthDp - 2f * (grid.columns - 1)) / grid.columns)
                        .coerceAtLeast(1f)
                    // 不在表情上做 key：万一某个分类里有重复项，按位置排不会撞。
                    ExpressionFlowGrid(flatEmojis, unitSpans, grid.columns, cellWidthDp, grid.rowHeightDp,
                    modifier = Modifier.fillMaxSize(), state = listState, gapDp = 2f,
                    rowRanges = rowRanges) { cellModifier, _, emoji, _ ->
                        val tones = remember(emoji) { EmojiSkinTone.variants(emoji) }
                        EmojiButton(emoji, {
                            recordRecent(emoji)
                            onEmojiSelect(emoji)
                        }, cellModifier, grid.rowHeightDp,
                            sizeScale = emojiSizeScale,
                            onLongClick = when {
                                page == 0 -> { cell: LayoutCoordinates ->
                                    val panel = panelCoords[0]
                                    if (panel != null && panel.isAttached && cell.isAttached) {
                                        onHapticFeedback?.invoke()
                                        tonePicker = null
                                        recentActionCard = RecentItemActionTarget(
                                            emoji, panel.localBoundingBoxOf(cell, false))
                                    }
                                }
                                tones.isNotEmpty() -> { cell: LayoutCoordinates ->
                                    val panel = panelCoords[0]
                                    if (panel != null && panel.isAttached && cell.isAttached) {
                                        onHapticFeedback?.invoke()
                                        recentActionCard = null
                                        tonePicker = SkinTonePicker(tones, panel.localBoundingBoxOf(cell, false))
                                    }
                                }
                                else -> null
                            })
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
    val actionTarget = recentActionCard
    if (actionTarget != null) {
        val tones = remember(actionTarget.text) { EmojiSkinTone.variants(actionTarget.text) }
        RecentItemActionCardOverlay(
            target = actionTarget,
            onDismiss = { recentActionCard = null },
            skinTones = tones,
            onSkinTonePick = { emoji ->
                recentActionCard = null
                recordRecent(emoji)
                onEmojiSelect(emoji)
            },
            actions = listOf(
                RecentItemAction("复制到剪贴板") {
                    clipboardManager.copyToSystemClipboard(actionTarget.text)
                    recentActionCard = null
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                },
                RecentItemAction("从最近使用删除", destructive = true) {
                    recentEmojis = RecentUsageStore.remove(
                        context, RecentUsageStore.KEY_RECENT_EMOJIS, actionTarget.text)
                    recentActionCard = null
                },
            ),
        )
    }
}

private data class SkinTonePicker(val variants: List<String>, val anchor: Rect)

/** 肤色条：盖在表情面板上，点条外任何地方只关闭，不会顺手打出下面的表情。 */
@Composable
private fun SkinTonePickerOverlay(picker: SkinTonePicker, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = keyboardCardColors()
    val density = LocalDensity.current
    AnchoredCardOverlay(anchor = picker.anchor, onDismiss = onDismiss, scrimTag = "emoji-skin-tone-dismiss") { panelWidth ->
        val cardPadding = 4.dp
        val fitWidth = (panelWidth - cardPadding * 2) / picker.variants.size
        val itemSize = with(density) { picker.anchor.height.toDp() }.coerceIn(40.dp, 56.dp).coerceAtMost(fitWidth)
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
    }
}

@Composable
fun EmojiButton(
    emoji: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cellHeightDp: Float? = null,
    /** 缩放倍率；不传就跟随当前键盘偏好里的 Emoji 显示大小。 */
    sizeScale: Float? = null,
    /** 非空时长按回调，带上格子坐标（肤色条据此定位）。 */
    onLongClick: ((LayoutCoordinates) -> Unit)? = null,
) {
    val cell = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val scale = KeyboardInputPreferences.normalizeEmojiSizeScale(
        sizeScale ?: LocalKeyboardInputPreferences.current.emojiSizeScale,
    )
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
            fontSize = emojiIconFontSp(cellHeightDp, scale).sp,
            textAlign = TextAlign.Center
        )
    }
}

/** 仅按倍率缩放 Emoji 字号：格高公式与夹取保持原样，默认 1 时不变；网格行列与行高不动。 */
internal fun emojiIconFontSp(cellHeightDp: Float?, sizeScale: Float): Float {
    val base = cellHeightDp?.let { (it * 0.45f).coerceIn(22f, 36f) } ?: 22f
    return base * KeyboardInputPreferences.normalizeEmojiSizeScale(sizeScale)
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
    val emojiSizeScale = KeyboardInputPreferences.normalizeEmojiSizeScale(
        LocalKeyboardInputPreferences.current.emojiSizeScale,
    )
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
                    .padding(2.dp)
                    .graphicsLayer {
                        scaleX = emojiSizeScale
                        scaleY = emojiSizeScale
                    },
                contentScale = ContentScale.Fit
            )
        } else {
            Text(
                text = emojiItem.text,
                fontSize = (12f * emojiSizeScale).sp,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
