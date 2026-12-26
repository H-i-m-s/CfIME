package com.kingzcheung.xime.ui.keyboard

import android.widget.Toast
import com.kingzcheung.xime.ui.common.wheelPages
import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SpaceBar
import com.kingzcheung.xime.settings.SettingsPreferences
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import com.kingzcheung.xime.keyboard.commonSymbolsFor
import com.kingzcheung.xime.keyboard.KeyboardInputPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.data.RecentUsageStore
import com.kingzcheung.xime.data.SymbolCategory
import com.kingzcheung.xime.data.SymbolData
import com.kingzcheung.xime.settings.KeysConfigHelper
import kotlinx.coroutines.launch

private const val KEY_SYMBOL_TAB_ORDER = "symbol_category_tab_order"
private const val KEY_SYMBOL_TAB_HIDDEN = "symbol_category_tab_hidden"

/** 长按分类标签弹出编辑卡的时限：比按键长，一秒钟，免得只是按住看一眼就弹卡。 */
private const val SYMBOL_TAB_LONG_PRESS_MS = 1_000L

/** 切页后把选中标签滚进可见区时两侧留的空隙：贴边的标签叫人看不出选中了哪一个。 */
private val SymbolTabScrollMargin = 12.dp

/**
 * 完整的标签顺序（含被隐藏的）：存下的顺序优先，没排到的按原顺序补在后面。
 * 隐藏不从这份清单里剔除：顺序清单是隐藏项的占位凭据，恢复时靠它回到原位。
 */
internal fun resolveSymbolOrder(base: List<SymbolCategory>, order: List<String>): List<String> {
    val byId = base.associateBy { it.id }
    val placed = order.mapNotNull(byId::get).distinctBy { it.id }.map { it.id }
    val placedIds = placed.toSet()
    return placed + base.map { it.id }.filterNot { it in placedIds }
}

/**
 * 渲染用的分类列表：完整顺序扣掉被隐藏的。
 * 全都被藏起来时回到完整的基础列表：宁可多显示几页，也不要一页都没有。
 */
internal fun resolveSymbolCategories(
    base: List<SymbolCategory>,
    order: List<String>,
    hidden: Set<String>,
): List<SymbolCategory> {
    val byId = base.associateBy { it.id }
    return resolveSymbolOrder(base, order).mapNotNull(byId::get)
        .filterNot { it.id in hidden }.ifEmpty { base }
}

/**
 * 在完整顺序里把 [targetId] 往 [delta] 的方向挪一格：找那个方向上最近的一个仍可见的标签，
 * 与它交换位置；跨过的隐藏项原地占位、不动。
 * 那个方向上已经没有可见标签时（它已经是第一个 / 最后一个可见标签）原样返回，按钮也跟着变灰。
 */
internal fun moveSymbolTab(order: List<String>, hidden: Set<String>, targetId: String, delta: Int): List<String> {
    if (delta == 0) return order
    val from = order.indexOf(targetId)
    if (from < 0) return order
    val step = if (delta < 0) -1 else 1
    var to = from + step
    while (to in order.indices && order[to] in hidden) to += step
    if (to !in order.indices) return order
    return order.toMutableList().apply {
        val moved = this[from]
        this[from] = this[to]
        this[to] = moved
    }
}

/**
 * 隐藏一个标签：只把它记进隐藏集合，顺序清单原样留着，恢复时回到原来的位置。
 * 只剩一个可见标签时不动，免得出空白页。
 */
internal fun hideSymbolTab(
    visibleIds: List<String>,
    hidden: Set<String>,
    targetId: String,
): Set<String> {
    if (visibleIds.size <= 1 || targetId !in visibleIds) return hidden
    return hidden + targetId
}

/**
 * 符号页上走按键动作、而不是把代号当符号上屏的键：删除、清空、撤回、空格、回车。
 * 其余点击值都是印在符号格上的符号本身。
 */
internal fun isSymbolPanelKeyAction(symbol: String): Boolean =
    symbol == "delete" || symbol == "clear_all" || symbol == "undo_clear" ||
        symbol == "space" || symbol == "enter"

@Composable
fun SymbolKeyboardLayout(
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    onKeyPressDown: ((String) -> Unit)? = null,
    /** 删除键松手，同 26 键删除键的 onRelease（松手振动设置）。 */
    onKeyRelease: ((String) -> Unit)? = null,
    backgroundColor: Color,
    textColor: Color,
    accentColor: Color,
    keyBgColor: Color,
    bottomPaddingDp: Int = 0,
    modifier: Modifier = Modifier,
    /** 分类切换的振动，也供没有按键反馈回调的面板使用。 */
    onHapticFeedback: (() -> Unit)? = null,
    onNumber: () -> Unit,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    specialKeyBackgroundColor: Color = accentColor,
    specialKeyTextColor: Color = textColor,
    onSelectExact: (String) -> Unit = onSelect,
    isFloatingMode: Boolean = false,
    /** 右下角回车键上的字（回车/发送/搜索…），决定画哪个图标，同 26 键回车。 */
    enterKeyText: String = "回车",
) {
    val context = LocalContext.current
    val clipboardManager = remember { ClipboardManager.getInstance(context) }
    // 锁定键（他 12-04）：锁上 = 点完符号留在符号页（默认，和以前一样）；打开 = 点一个符号就回打字键盘。
    // 就是设置里「选完符号自动返回」那一个开关，这里只是把它放到面板上，不另存一份。
    // 读键盘正在用的偏好快照：设置页改了立刻跟上；点锁定先改本地值、再写盘，偏好回流时 remember 键变回同一个值，不打断操作。
    val prefReturnAfterPick = LocalKeyboardInputPreferences.current.symbolReturnAfterPick
    var returnAfterPick by remember(prefReturnAfterPick) { mutableStateOf(prefReturnAfterPick) }
    // 常用在首屏；最近使用（LRU）作为紧邻分类，点击符号时置顶记录
    var recentSymbols by remember {
        mutableStateOf(RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_SYMBOLS))
    }
    // 最近使用页长按符号格弹出的操作卡片。
    var symbolActionCard by remember { mutableStateOf<RecentItemActionTarget?>(null) }
    val panelCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val textLabel = LocalTextModeLabel.current
    val japanese = LocalKeyboardPunctuation.current?.japanese == true
    // 英文键盘（英文直接输入、中文键盘的英文状态、西德法意俄等字母键盘）：符号页印什么上屏什么，「中」页的 ，。“” 不再被换成 ,."
    // （11-30 他报：英文键盘里打开符号，中文符号上屏变成英文符号）。中文键盘本来就原样上屏；日文照旧跟全角/半角走。
    val literalPage = LocalKeyboardPunctuation.current.let { it != null && !it.japanese && !it.chinese && !it.numberPanel }
    // 「按键符号 › 常用符号栏」里自己填的符号、短语排在「常用」页最前面，按原样上屏（默认的「符号」键进的就是这个面板）。
    val ownCommon = LocalKeyboardInputPreferences.current.symbolsFor(SideSymbolTarget.COMMON).orEmpty()
    // 分类标签自己排的顺序、藏起来的那些：两个偏好键，没存过就是默认顺序、什么都不藏（长按标签进编辑卡改）。
    val tabPrefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    var tabOrder by remember(tabPrefs) {
        mutableStateOf(tabPrefs.getString(KEY_SYMBOL_TAB_ORDER, "").orEmpty().split(',').filter { it.isNotBlank() })
    }
    var hiddenTabs by remember(tabPrefs) {
        mutableStateOf(tabPrefs.getStringSet(KEY_SYMBOL_TAB_HIDDEN, emptySet()).orEmpty().toSet())
    }
    // 编辑卡改的是哪个标签；清单卡开着时这条不清，它同时记着「从哪张编辑卡进来的」。
    var editingTabId by remember { mutableStateOf<String?>(null) }
    // 「已隐藏的标签」清单卡：从编辑卡里点开，和编辑卡同一层、同一套样式，一次恢复一条。
    var showingHiddenTabs by remember { mutableStateOf(false) }
    val baseCategories = remember(recentSymbols, textLabel, japanese, ownCommon) {
        listOf(SymbolCategory(name = "常用", id = "common",
                symbols = ownCommon + commonSymbolsFor(textLabel).filterNot { it in ownCommon }),
            SymbolCategory(name = "最近", id = "recentSymbols", symbols = recentSymbols)) +
            SymbolData.categories.map { category ->
                if (japanese && category.id == "punctuationSymbols") category.copy(name = "全")
                else category
            }
    }
    val defaultCategoryIds = remember(baseCategories) { baseCategories.map { it.id } }
    // 完整顺序：移动在它上面做，隐藏项也占着一格。
    val fullTabOrder = remember(baseCategories, tabOrder) { resolveSymbolOrder(baseCategories, tabOrder) }
    val displayCategories = remember(baseCategories, tabOrder, hiddenTabs) {
        resolveSymbolCategories(baseCategories, tabOrder, hiddenTabs)
    }
    // 已隐藏、且分类仍然存在的标签，按原顺序排。恢复清单和按钮上的数量都从这里取：
    // 升级后删掉的分类 id 还留在隐藏集合里，但无标签可恢复，不算进来。
    val hiddenCategories = remember(baseCategories, fullTabOrder, hiddenTabs) {
        val byId = baseCategories.associateBy { it.id }
        fullTabOrder.filter { it in hiddenTabs }.mapNotNull(byId::get)
    }

    // 没改过时存空顺序：以后加了新分类，它自己排在后面，不用先迁移一份旧清单。
    fun saveTabPrefs(order: List<String>, hidden: Set<String>) {
        val normalizedOrder = if (hidden.isEmpty() && order == defaultCategoryIds) emptyList() else order
        tabOrder = normalizedOrder
        hiddenTabs = hidden
        tabPrefs.edit()
            .putString(KEY_SYMBOL_TAB_ORDER, normalizedOrder.joinToString(","))
            .putStringSet(KEY_SYMBOL_TAB_HIDDEN, hidden)
            .apply()
    }

    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(
        initialPage = 0, // Common symbols are always the first page, including on a fresh install.
        pageCount = { displayCategories.size }
    )
    // 分类少了（藏掉标签、恢复默认）页数跟着少：原先停的页可能已经不存在，收回到最后一页。
    LaunchedEffect(displayCategories.size) {
        val lastIndex = displayCategories.lastIndex
        if (lastIndex >= 0 && pagerState.currentPage > lastIndex) pagerState.scrollToPage(lastIndex)
    }

    // 在「最近」页上点时不立刻重排，离开这一页再刷新，免得符号在手指下面换位置。
    val onRecentPage = displayCategories.getOrNull(pagerState.settledPage)?.id == "recentSymbols"
    LaunchedEffect(onRecentPage) {
        if (!onRecentPage) recentSymbols = RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_SYMBOLS)
    }
    LaunchedEffect(pagerState.currentPage) { symbolActionCard = null }

    val keySpacing = KeysConfigHelper.getKeyboardKeyConfig().spacingFor("qwerty")
    // The spacing scope hands back a fresh modifier; keep the host's glass inheritance marker,
    // otherwise the panel paints a second keyboard background over the glass.
    val inheritBackground = modifier.inheritsKeyboardBackground()
    // 键缝动效的光层（默认关，关着时是 null）：点符号键打开这一页时从符号键的位置扩开（用户 11-22），
    // 和数字页、常用符号页一样点按也有键缝光。
    val gapLight = rememberKeyGapLight()
    // 符号页的几何/皮肤作用域（Cj SymbolKeyboardLayout 225–238）。
    val symbolScopedCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .withGeometryScope(com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_SYMBOL)
    KeyboardKeySpacingScope(modifier.padding(bottom = bottomPaddingDp.dp),
        policy = KeyVisualPolicy.Qwerty, allowShrink = isFloatingMode, applyGutter = true,
        growthSpacing = keySpacing) { bodyModifier ->
    CompositionLocalProvider(
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides symbolScopedCustomStyle,
        LocalKeyVisualPadding provides PaddingValues(
            horizontal = keySpacing.first?.dp ?: 2.dp,
            vertical = keySpacing.second?.dp ?: 2.dp,
        ), LocalKeyGapLight provides gapLight) {
    Box(
        modifier = bodyModifier
            .fillMaxWidth()
            .inheritKeyboardBackground(inheritBackground)
            .keyboardPanelBackground(backgroundColor)
            .padding(bottom = KeyboardGridBottomMargin)
            .onPlaced { panelCoords[0] = it }
    ) {
    // 最先画 = 在所有键帽底下，只从键缝里露出来。
    KeyGapLightLayer(gapLight, Modifier.matchParentSize())
    Column(modifier = Modifier.fillMaxSize()) {
        // 内容区：符号网格 + 右边一列功能键（他 12-04 选的三星式：从上到下 删除、锁定、空格，不随符号滚动）。
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(3f)
                .padding(bottom = 4.dp)
        ) {
            val panelGrid = symbolGridGeometry(maxWidth.value, maxHeight.value)
            // 功能列比符号格窄一点（0.85 格），符号格列数不变、每格窄一点。
            val functionWidthDp = maxWidth.value / (panelGrid.columns + SymbolFunctionColumnWeight) * SymbolFunctionColumnWeight
            val symbolAreaWidthDp = maxWidth.value - functionWidthDp
            val grid = panelGrid
            val columns = grid.columns
            // 和字母键同一个字号：同一基准、同一键帽尺度，也跟「按键字号」走（用户 11-18：符号和按键字号不一样）。
            val symbolFontSize = (keyLabelSizeSp("中", KeyboardKeyMetrics.LabelSize.value, symbolAreaWidthDp / columns,
                grid.rowHeightDp, LocalDensity.current.fontScale,
                LocalKeyboardInputPreferences.current.keyTextScale) *
                (symbolScopedCustomStyle.activeTypography().keyTextScale ?: 1f)).sp
            // 符号网格自成一格：按网格自身格宽算度量（不套主体键宽上限/gutter）
            val gridMetrics = keyVisualMetrics(
                policy = KeyVisualPolicy.Qwerty.copy(maxKeyWidth = Float.MAX_VALUE, minGutter = 0f),
                availableWidthDp = symbolAreaWidthDp,
                availableHeightDp = grid.rowHeightDp * 3f,
                columns = columns.toFloat(),
                rows = 3f, verticalInsetDp = 0f,
            )
          Row(Modifier.fillMaxSize()) {
          Box(Modifier.width(symbolAreaWidthDp.dp).fillMaxHeight()) {
            CompositionLocalProvider(LocalKeyboardKeyVisualMetrics provides gridMetrics) {
            // 成对键有两个全宽字形。按扣掉实际键缝后的宽度限制字号，避免只显示左半个括号。
            val padding = scaledKeyVisualPadding()
            val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
            val labelWidth = symbolAreaWidthDp / columns - padding.calculateLeftPadding(direction).value -
                padding.calculateRightPadding(direction).value
            val pairSize = minOf(symbolFontSize.value,
                (labelWidth - 2f).coerceAtLeast(2f) / (2f * LocalDensity.current.fontScale)).sp
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val category = displayCategories[page]
                // 邮箱后缀这类一格一串字的页：少排几列、原样上屏、字小一号（用户 11-25）。
                val wide = category.columns > 0
                val pageColumns = if (wide) category.columns else columns
                val preserveWidth = category.id == "englishSymbols" || wide || literalPage

                if (category.symbols.isEmpty()) {
                    // 最近使用为空时的占位提示
                    PanelEmptyHint("暂无最近使用", textColor, Modifier.fillMaxSize())
                } else {
                    // 大分类有数百个符号：只组合可见行，打开或切换分类时不一次创建全部按键。
                    // 成对键和它的单个开头、结尾排在同一排，按实际列数分（他 12-07：7 列时 “” 和 “ ” 分开了）。
                    val rows = remember(category.symbols, pageColumns) { packSymbolRows(category.symbols, pageColumns) }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("symbol-grid:${category.id}"),
                        verticalArrangement = Arrangement.Top
                    ) {
                        items(rows) { rowSymbols ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start
                            ) {
                                rowSymbols.forEach { symbol ->
                                    SymbolButton(
                                        symbol = symbol,
                                        preserveWidth = preserveWidth,
                                        onClick = {
                                            if (onKeyPressDown != null) onKeyPressDown(symbol) else onHapticFeedback?.invoke()
                                            val updated = RecentUsageStore.record(
                                                context, RecentUsageStore.KEY_RECENT_SYMBOLS, symbol
                                            )
                                            if (!onRecentPage) recentSymbols = updated
                                            if (preserveWidth || (category.id == "common" && symbol in ownCommon)) onSelectExact(symbol)
                                            else onSelect(symbol)
                                            // 锁定键打开（=「选完符号自动返回」，默认关）：符号已排进按键队列，回到打字键盘不影响上屏。
                                            if (returnAfterPick) onBack()
                                        },
                                        modifier = Modifier.weight(1f).height(grid.rowHeightDp.dp).testTag("symbol-key:$symbol"),
                                        fontSize = when {
                                            wide -> (symbolFontSize.value * 0.62f).sp
                                            symbol.length == 2 && symbol.all { it.code >= 0x2E80 && !it.isSurrogate() } -> pairSize
                                            else -> symbolFontSize
                                        },
                                        textColor = textColor,
                                        backgroundColor = keyBgColor,
                                        scriptBase = category.id == "superscriptSubscript",
                                        onLongClick = if (category.id == "recentSymbols") { cell: LayoutCoordinates ->
                                            val panel = panelCoords[0]
                                            if (panel != null && panel.isAttached && cell.isAttached) {
                                                onHapticFeedback?.invoke()
                                                editingTabId = null
                                                showingHiddenTabs = false
                                                symbolActionCard = RecentItemActionTarget(
                                                    symbol, panel.localBoundingBoxOf(cell, false))
                                            }
                                        } else null,
                                    )
                                }
                                repeat(pageColumns - rowSymbols.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
          }
            // 功能列：和符号格同一套键缝、圆角，三格对齐符号的前三排。
            CompositionLocalProvider(LocalKeyboardKeyVisualMetrics provides gridMetrics) {
            // 极矮窗口里符号网格可以滚动，固定功能列必须始终容纳三个键。
            Column(Modifier.width(functionWidthDp.dp).height((grid.rowHeightDp * 3).dp)) {
                val cell = Modifier.fillMaxWidth().weight(1f)
                PanelDeleteKey(
                    onSelect = onSelect, onKeyPressDown = onKeyPressDown, onKeyRelease = onKeyRelease,
                    onHapticFeedback = onHapticFeedback,
                    backgroundColor = specialKeyBackgroundColor, iconColor = specialKeyTextColor,
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                    modifier = cell,
                )
                IconKeyButton(
                    icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(
                        if (returnAfterPick) Icons.Filled.LockOpen else Icons.Filled.Lock),
                    onClick = {
                        returnAfterPick = !returnAfterPick
                        SettingsPreferences.setSymbolReturnAfterPickEnabled(context, returnAfterPick)
                    },
                    onPress = { if (onKeyPressDown != null) onKeyPressDown("symbol_lock") else onHapticFeedback?.invoke() },
                    backgroundColor = specialKeyBackgroundColor,
                    // 打开（选完返回）时图标淡一点，锁着是正常颜色。
                    iconColor = if (returnAfterPick) specialKeyTextColor.copy(alpha = 0.55f) else specialKeyTextColor,
                    contentDescription = if (returnAfterPick) "选完符号回打字键盘" else "锁定在符号页",
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                    modifier = cell.testTag("symbol-lock"),
                )
                IconKeyButton(
                    icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.SpaceBar),
                    onClick = { onSelect("space") },
                    onPress = { if (onKeyPressDown != null) onKeyPressDown("space") else onHapticFeedback?.invoke() },
                    backgroundColor = specialKeyBackgroundColor,
                    iconColor = specialKeyTextColor,
                    contentDescription = "空格",
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                    modifier = cell.testTag("symbol-space"),
                )
            }
            }
          }
        }

        // 和标准 26 键共用底栏权重；分类只占余下空间，不挤压两侧入口。
        val bottom = QwertyBottomRowWeights.Standard
        val customKeyStyle = symbolScopedCustomStyle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (slot in com.kingzcheung.xime.keyboard.modeSlotOrder(LocalKeyboardInputPreferences.current.swapModeKeys)) {
                KeyboardModeKey(
                    slot = slot, page = KeyboardInputPage.SYMBOLS,
                    onKeyPress = { action -> if (action == "abc") onBack() else onNumber() },
                    onKeyPressDown = { action ->
                        if (onKeyPressDown != null) onKeyPressDown(action) else onHapticFeedback?.invoke()
                    },
                    backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                    modifier = Modifier.weight(bottom.mode * customKeyStyle.widthScaleFor(if (slot == 1) "back" else "number")),
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius,
                )
            }
            BoxWithConstraints(
                modifier = Modifier
                    .weight((bottom.total - 2 * bottom.mode - bottom.enter) * customKeyStyle.widthScaleFor("_symbol_category"))
                    .fillMaxHeight()
                    .testTag("symbol-category-strip"),
                contentAlignment = Alignment.CenterStart,
            ) {
                // The rail uses the same footer and key inset as the adjacent actions.
                // Only tab width is capped; a tablet must not get a shorter category row.
                val tabWidth = (maxHeight * 1.1f).coerceIn(48.dp, 88.dp)
                val glass = LocalKeyboardInputPreferences.current.frostedGlass
                // 分类条皮肤：单键覆写/组批色/全键透明（Cj SymbolKeyboardLayout 468–487）。
                val customStyle = symbolScopedCustomStyle
                val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
                val categoryBase = lerp(backgroundColor, textColor, 0.05f)
                val categorySkin = customStyle.resolveSkinColors("_symbol_category", customStyleDark, categoryBase, textColor, isFunctionKey = true)
                val categoryHasCustomBg = categorySkin != null && customStyle.hasExplicitBgOverride("_symbol_category", customStyleDark, isFunctionKey = true)
                // Under glass the rail is a translucent keycap like its neighbours, not a solid bar.
                // A light tint over whatever is below (solid colour, gradient or glass); on a solid
                // background this equals the former lerp(background, text, 0.05).
                val categoryColor = if (categoryHasCustomBg) categorySkin.first else frostedKeyColor(categoryBase, textColor, glass,
                    legacyStateColor = textColor.copy(alpha = 0.05f))
                val categoryTextColor = categorySkin?.second ?: textColor
                // 分类条贴图与整图覆盖（Cj SymbolKeyboardLayout 476–484）。
                val categorySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
                    customStyle.resolveKeyImageFile("_symbol_category", customStyleDark),
                    com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
                )
                val categorySkinImageAlpha = customStyle.resolveKeyImageAlpha("_symbol_category", customStyleDark)
                val categoryUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "_symbol_category")
                val categoryUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
                val categoryLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("_symbol_category", customStyleDark, categoryBase)
                val categoryCorner = if (KeyShapes.current.isSeamless) 0.dp
                    else customStyle.resolveCornerRadius("_symbol_category", LocalKeyCornerRadius.current)
                val categoryPadding = customStyle.resolveVisualPadding("_symbol_category", scaledKeyVisualPadding())
                // 切页后让选中的标签露出来。标签等宽、之间无间距，总宽与可滚范围都能直接算：
                // 不必换成懒加载列表，也就不用等测量回调才能知道哪个标签在视口里。
                val tabScroll = rememberScrollState()
                val tabInset = scaledKeyVisualPadding()
                val tabDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
                val tabInsetStart = tabInset.calculateLeftPadding(tabDirection)
                val tabInsetEnd = tabInset.calculateRightPadding(tabDirection)
                val density = LocalDensity.current
                LaunchedEffect(pagerState.settledPage, displayCategories.size, maxWidth, tabWidth) {
                    val index = pagerState.settledPage
                    if (index !in displayCategories.indices) return@LaunchedEffect
                    val tab = with(density) { tabWidth.toPx() }
                    val viewport = with(density) { (maxWidth - tabInsetStart - tabInsetEnd).toPx() }
                    val start = tab * index
                    val end = start + tab
                    // 整个标签已经在视口里就不动：每次翻页都滚一下会抖。
                    val current = tabScroll.value.toFloat()
                    if (start >= current && end <= current + viewport) return@LaunchedEffect
                    val margin = with(density) { SymbolTabScrollMargin.toPx() }
                    val maxScroll = (tab * displayCategories.size - viewport).coerceAtLeast(0f)
                    val target = if (start < current) start - margin else end - viewport + margin
                    tabScroll.animateScrollTo(target.coerceIn(0f, maxScroll).toInt())
                }
                // 分类多于一屏时，还有没露出来的那一头渐隐，提示还能左右滑（他 12-07：「中 英」后面还有东西看不出来）。
                // 底色画在外面一层，渐隐只淡分类字，不把底色也淡掉。
                Box(
                    Modifier.fillMaxSize().padding(categoryPadding)
                        .clip(com.kingzcheung.xime.ui.theme.keyCapShape(categoryCorner))
                        .background(categoryColor)
                        .drawKeyCapSkinImage(
                            unifiedOverlayImage = categoryUnifiedOverlayImage,
                            unifiedOverlayAlpha = categoryUnifiedOverlayAlpha,
                            singleKeyImage = categorySkinImage,
                            singleKeyAlpha = categorySkinImageAlpha,
                            singleKeyBgOverlay = categoryLayeredSingleKeyBg,
                            singleKeyCrop = customStyle.resolveKeyImageCrop("_symbol_category", customStyleDark),
                        )
                ) {
                Row(
                    Modifier.fillMaxSize()
                        .horizontalEdgeFade(tabScroll)
                        .wheelPages(pagerState)
                        .horizontalScroll(tabScroll),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    displayCategories.forEachIndexed { index, category ->
                        SymbolCategoryTab(
                            name = category.name,
                            isSelected = index == pagerState.currentPage,
                            onClick = {
                                // 分类栏在设置里叫「符号分类栏」（keyId `_symbol_category`），按下反馈按同一个键报，单键音效才对得上。
                                if (onKeyPressDown != null) onKeyPressDown("_symbol_category") else onHapticFeedback?.invoke()
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                            // 长按进编辑卡（前移、后移、隐藏、恢复默认）。横向滚动时用宽容点击的位移容差跳过长按，与候选栏同一套判定。
                            onLongClick = {
                                onHapticFeedback?.invoke()
                                symbolActionCard = null
                                editingTabId = category.id
                            },
                            // The rail already paints the fill; tabs only add the selection tint.
                            backgroundColor = Color.Transparent,
                            textColor = categoryTextColor,
                            selectedBackgroundColor = textColor.copy(alpha = 0.12f),
                            modifier = Modifier.width(tabWidth).fillMaxHeight()
                                .testTag("symbol-category:${category.id}"),
                        )
                    }
                }
                }
            }

            // 回车在右下角，同 26 键（他 12-04：删除、回车位置和普通键盘不一致，反应不过来）。
            ActionKeyButton(
                text = enterKeyText,
                onClick = { onSelect("enter") },
                onPress = { if (onKeyPressDown != null) onKeyPressDown("enter") else onHapticFeedback?.invoke() },
                onRelease = { onKeyRelease?.invoke("enter") },
                backgroundColor = specialKeyBackgroundColor,
                textColor = specialKeyTextColor,
                modifier = Modifier.weight(bottom.enter * customKeyStyle.widthScaleFor("enter")).testTag("symbol-enter"),
                shadowEnabled = shadowEnabled,
                shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius,
            )
        }

    }
    // 收起标签卡：编辑卡和它盖在上面的清单卡一起关。两件事必须同进同退——
    // 清单卡的开关没跟着清，下次再长按标签、删掉一个标签时那张旧清单会自己冒出来。
    fun closeTabCards() {
        editingTabId = null
        showingHiddenTabs = false
    }

    // 前移、后移是同一个动作，只是方向不同：在完整顺序里换位，页跟着落到这个标签新的显示位置。
    fun moveEditingTab(categoryId: String, delta: Int) {
        val nextOrder = moveSymbolTab(fullTabOrder, hiddenTabs, categoryId, delta)
        saveTabPrefs(nextOrder, hiddenTabs)
        closeTabCards()
        val page = resolveSymbolCategories(baseCategories, nextOrder, hiddenTabs).indexOfFirst { it.id == categoryId }
        scope.launch { pagerState.scrollToPage(page.coerceAtLeast(0)) }
    }

    // 单条恢复：只从隐藏集合里去掉它，顺序清单没动过，所以它回到原来的位置；
    // 当初就不在顺序清单里的 id（旧版本留下的）由合并函数按原序补在后面。
    fun restoreHiddenTab(categoryId: String) {
        val nextHidden = hiddenTabs - categoryId
        saveTabPrefs(tabOrder, nextHidden)
        // 清单留着继续恢复下一条；恢复掉最后一条时隐藏清单变空，清单卡的条件不成立、
        // 自己消失，下面那张编辑卡接回来。
        val page = resolveSymbolCategories(baseCategories, tabOrder, nextHidden).indexOfFirst { it.id == categoryId }
        scope.launch { pagerState.scrollToPage(page.coerceAtLeast(0)) }
    }

    // 长按分类标签弹的编辑卡：画在和符号格、底排同一层的后面，遮住整块面板，
    // 底下的格子与模式键这一层不再接到手势（和键盘里的确认卡一样靠遮罩层挡住）。
    val editingCategory = editingTabId?.let { id -> displayCategories.firstOrNull { it.id == id } }
    if (showingHiddenTabs && hiddenCategories.isNotEmpty()) {
        SymbolTabCard(tag = "symbol-tab-hidden-list", onDismiss = { showingHiddenTabs = false }) { cardColors, availableHeight ->
            Text("已隐藏的标签（${hiddenCategories.size}）", color = cardColors.text, fontSize = 14.sp, maxLines = 1)
            // 藏得多了也不撑出键盘：清单自己限高滚动，标题和卡片边框始终在。
            Column(
                modifier = Modifier
                    .heightIn(max = (availableHeight - 96.dp).coerceAtLeast(72.dp))
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                hiddenCategories.forEach { category ->
                    SymbolTabActionPill(
                        label = category.name,
                        enabled = true,
                        textColor = cardColors.text,
                        modifier = Modifier.fillMaxWidth().testTag("symbol-tab-restore:${category.id}"),
                    ) {
                        onHapticFeedback?.invoke()
                        restoreHiddenTab(category.id)
                    }
                }
            }
        }
    } else if (editingCategory != null) {
        // 到头判定按可见顺序算：隐藏项不占可见位，已经是第一个（最后一个）可见标签时按钮就是灰的。
        val visibleIds = displayCategories.map { it.id }
        val indexInTabs = visibleIds.indexOf(editingCategory.id)
        val modified = hiddenTabs.isNotEmpty() || visibleIds != defaultCategoryIds
        SymbolTabCard(tag = "symbol-tab-editor", onDismiss = { closeTabCards() }) { cardColors, _ ->
            Text("编辑「${editingCategory.name}」标签", color = cardColors.text, fontSize = 14.sp, maxLines = 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SymbolTabActionPill(
                    label = "前移一位",
                    enabled = indexInTabs > 0,
                    textColor = cardColors.text,
                    modifier = Modifier.weight(1f).testTag("symbol-tab-move-prev"),
                ) {
                    onHapticFeedback?.invoke()
                    moveEditingTab(editingCategory.id, -1)
                }
                SymbolTabActionPill(
                    label = "后移一位",
                    enabled = indexInTabs in 0 until visibleIds.lastIndex,
                    textColor = cardColors.text,
                    modifier = Modifier.weight(1f).testTag("symbol-tab-move-next"),
                ) {
                    onHapticFeedback?.invoke()
                    moveEditingTab(editingCategory.id, 1)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SymbolTabActionPill(
                    label = "隐藏标签",
                    enabled = visibleIds.size > 1,
                    textColor = cardColors.text,
                    modifier = Modifier.weight(1f).testTag("symbol-tab-hide"),
                ) {
                    onHapticFeedback?.invoke()
                    val nextHidden = hideSymbolTab(visibleIds, hiddenTabs, editingCategory.id)
                    saveTabPrefs(tabOrder, nextHidden)
                    closeTabCards()
                    // 藏掉的那个不一定是当前页：停在哪页就还在那页上，页数变少了收回到最后一页。
                    val pages = resolveSymbolCategories(baseCategories, tabOrder, nextHidden).size
                    val target = pagerState.currentPage.coerceIn(0, (pages - 1).coerceAtLeast(0))
                    scope.launch { pagerState.scrollToPage(target) }
                }
                SymbolTabActionPill(
                    label = "恢复默认",
                    enabled = modified,
                    textColor = cardColors.text,
                    modifier = Modifier.weight(1f).testTag("symbol-tab-reset"),
                ) {
                    onHapticFeedback?.invoke()
                    saveTabPrefs(emptyList(), emptySet())
                    closeTabCards()
                    scope.launch { pagerState.scrollToPage(0) }
                }
            }
            // 标签栏是一行可横滑的容器，标签几乎总是排满整行（默认 20 个、每个 48dp 起），
            // 没有可靠的空白可长按：恢复入口就放在这张卡里，只在真有隐藏项时出现。
            if (hiddenCategories.isNotEmpty()) {
                SymbolTabActionPill(
                    label = "恢复隐藏的标签（${hiddenCategories.size}）",
                    enabled = true,
                    textColor = cardColors.text,
                    modifier = Modifier.fillMaxWidth().testTag("symbol-tab-restore-list"),
                ) {
                    onHapticFeedback?.invoke()
                    // 编辑卡的状态留着：清单卡盖在它上面，关掉清单（或隐藏项恢复完、清单条件
                    // 不再成立而自己消失）就回到这张编辑卡，不会什么都不剩。
                    showingHiddenTabs = true
                }
            }
        }
    }
    val target = symbolActionCard
    if (target != null) {
        RecentItemActionCardOverlay(
            target = target,
            onDismiss = { symbolActionCard = null },
            actions = listOf(
                RecentItemAction("复制到剪贴板") {
                    clipboardManager.copyToSystemClipboard(target.text)
                    symbolActionCard = null
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                },
                RecentItemAction("从最近使用删除", destructive = true) {
                    recentSymbols = RecentUsageStore.remove(
                        context, RecentUsageStore.KEY_RECENT_SYMBOLS, target.text)
                    symbolActionCard = null
                },
            ),
        )
    }
    }
    }
    }
}

/** 功能列比一个符号格窄一点（按一格的 0.85 算）。 */
private const val SymbolFunctionColumnWeight = 0.85f

/**
 * 符号和表情页的删除键：按键音、长按连删、左右滑按距离删、上滑清空、下滑撤回同其他键盘的删除键。
 * 颜文字页给了 [onDeleteWhole] 时，长按一次删掉整个颜文字、不连删（同 1.16.11）。
 */
@Composable
internal fun PanelDeleteKey(
    onSelect: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    onHapticFeedback: (() -> Unit)?,
    backgroundColor: Color,
    iconColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    modifier: Modifier = Modifier,
    tag: String = "symbol-delete",
    onDeleteWhole: (() -> Unit)? = null,
) {
    SwipeableIconKeyButton(
        icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(
            androidx.compose.material.icons.Icons.AutoMirrored.Filled.Backspace),
        onClick = { onSelect("delete") },
        onLongClick = if (onDeleteWhole == null) ({ onSelect("delete") }) else null,
        onLongPressOnce = onDeleteWhole, distanceDelete = true, swipeText = "清空",
        // 按键音和振动在按下时给，长按连删每一下也给，同 26 键删除键（11-21「符号页删除键没有按键声音」）。
        onPress = { if (onKeyPressDown != null) onKeyPressDown("delete") else onHapticFeedback?.invoke() },
        onRelease = { onKeyRelease?.invoke("delete") },
        // 清空、撤回同其他键盘的删除键（11-05「部分页面的删除键功能缺失」），方向跟删除键设置走。
        followSymbolSwipeDirection = true,
        upFeedback = KeyFlickFeedback.DELETE, swipeUpLabel = "上滑清空",
        downFeedback = KeyFlickFeedback.UNDO, swipeDownLabel = "下滑撤回",
        onSwipeUp = { onSelect("clear_all") }, onSwipeDown = { onSelect("undo_clear") },
        backgroundColor = backgroundColor,
        iconColor = iconColor,
        modifier = modifier.testTag(tag).semantics {
            contentDescription = "删除"
            if (onDeleteWhole != null) onLongClick("删除整个颜文字") { onDeleteWhole(); true }
        },
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
    )
}

@Composable
private fun SymbolButton(
    symbol: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
    backgroundColor: Color,
    preserveWidth: Boolean = false,
    fontSize: androidx.compose.ui.unit.TextUnit = KeyboardKeyMetrics.LabelSize,
    /** 上下标页：键上在符号前画一个淡的 x，看得出是上标还是下标（只画在键上，上屏的还是符号本身）。 */
    scriptBase: Boolean = false,
    /** 非空时长按回调，带上格子坐标（最近页长按卡片据此定位）。 */
    onLongClick: ((LayoutCoordinates) -> Unit)? = null,
) {
    val cell = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val interactionSource = remember { MutableInteractionSource() }
    val keyDown by interactionSource.collectIsPressedAsState()
    val isPressed = LocalKeyboardInputPreferences.current.keyHighlightEnabled && keyDown
    // 符号格皮肤：底色/字色/透明度/圆角/内距（Cj SymbolKeyboardLayout 693–716）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customSkin = customStyle.resolveSkinColors("_symbol_cell", customStyleDark, backgroundColor, textColor)
    val cellHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride("_symbol_cell", customStyleDark)
    val effectiveText = customSkin?.second ?: textColor
    val effectiveBase = customSkin?.first ?: backgroundColor
    // 符号格贴图与整图覆盖（Cj SymbolKeyboardLayout 699–707）。
    val cellSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        customStyle.resolveKeyImageFile("_symbol_cell", customStyleDark),
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
    )
    val cellSkinImageAlpha = customStyle.resolveKeyImageAlpha("_symbol_cell", customStyleDark)
    val cellUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "_symbol_cell")
    val cellUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val cellLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("_symbol_cell", customStyleDark, backgroundColor)
    val cellFill = if (cellHasCustomBg) {
        customSkinStateFill(effectiveBase, effectiveText, isPressed = isPressed, useAlphaFade = true)
    } else {
        frostedKeyColor(backgroundColor, textColor,
            LocalKeyboardInputPreferences.current.frostedGlass, pressed = isPressed)
    }
    val cellCorner = if (KeyShapes.current.isSeamless) 0.dp
        else customStyle.resolveCornerRadius("_symbol_cell", LocalKeyCornerRadius.current)
    val cellPadding = customStyle.resolveVisualPadding("_symbol_cell", scaledKeyVisualPadding())
    val studioTypo = customStyle.activeTypography()
    Box(
        modifier = modifier
            .then(if (onLongClick != null) Modifier.onPlaced { cell[0] = it } else Modifier)
            .tolerantClick(
                showRipple = false,
                interactionSource = interactionSource,
                onLongClick = onLongClick?.let { callback -> { cell[0]?.let(callback) } },
                onClick = onClick
            )
            .padding(cellPadding)
            .keyGlow(Modifier.clip(com.kingzcheung.xime.ui.theme.keyCapShape(cellCorner))
                .background(cellFill)
                .drawKeyCapSkinImage(
                    unifiedOverlayImage = cellUnifiedOverlayImage,
                    unifiedOverlayAlpha = cellUnifiedOverlayAlpha,
                    singleKeyImage = cellSkinImage,
                    singleKeyAlpha = cellSkinImageAlpha,
                    isPressed = isPressed,
                    singleKeyBgOverlay = cellLayeredSingleKeyBg,
                    singleKeyCrop = customStyle.resolveKeyImageCrop("_symbol_cell", customStyleDark),
                )),
        contentAlignment = Alignment.Center
    ) {
        val label = if (preserveWidth) symbol else punctuationKeyLabel(symbol)
        val baseColor = (if (effectiveText.isSpecified) effectiveText else LocalContentColor.current).copy(alpha = 0.35f)
        Text(
            text = if (scriptBase) scriptKeyLabel(label, baseColor) else AnnotatedString(label),
            fontSize = fontSize,
            textAlign = TextAlign.Center,
            color = effectiveText,
            fontWeight = studioTypo.keyWeightOr(FontWeight.Normal),
            fontFamily = AppFonts.keyFontFamily,
            maxLines = 1,
        )
    }
}

/**
 * 分类标签弹卡的外框：遮罩、圆角、阴影、取色、点外关闭，编辑卡和「已隐藏的标签」清单共用这一套。
 * 内容拿到的取色与遮罩层高度也是同一份：清单据此限高，不会把卡片顶出键盘。
 */
@Composable
private fun SymbolTabCard(
    tag: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(cardColors: KeyboardCardColors, availableHeight: Dp) -> Unit,
) {
    val cardColors = keyboardCardColors()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(cardColors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        val availableHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth(.86f)
                .widthIn(max = 300.dp)
                .shadow(8.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(cardColors.card)
                // 点卡片本身不算点外面。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content(cardColors, availableHeight)
        }
    }
}

@Composable
private fun SymbolTabActionPill(
    label: String,
    enabled: Boolean,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(textColor.copy(alpha = if (enabled) 0.08f else 0.04f))
            // 不可用时也吃掉点按：漏给底下的遮罩会把卡片关掉。
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { if (enabled) onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor.copy(alpha = if (enabled) 1f else 0.35f),
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun SymbolCategoryTab(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    backgroundColor: Color,
    textColor: Color,
    selectedBackgroundColor: Color,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val fill = if (isSelected) selectedBackgroundColor else backgroundColor
    Box(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                selected = isSelected
                role = Role.Tab
                onClick { onClick(); true }
            }
            .tolerantClick(showRipple = false, interactionSource = interactionSource,
                // 分类标签不是按键：按得久一点才弹编辑卡，免得只是按住看符号就弹出来。
                longPressTimeoutMillis = SYMBOL_TAB_LONG_PRESS_MS,
                onLongClick = onLongClick, onClick = onClick)
            .background(if (LocalKeyboardInputPreferences.current.keyHighlightEnabled && pressed) lerp(fill, textColor, .15f) else fill),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, color = if (isSelected) textColor else textColor.copy(alpha = 0.65f),
            fontSize = 16.sp, maxLines = 1, textAlign = TextAlign.Center,
            fontFamily = AppFonts.keyFontFamily)
        if (isSelected) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.55f)
            .height(2.dp).background(textColor))
    }
}

/** 上下标键上的字：淡色的 x 加上这个上标或下标（x² x₂），语义文字仍是符号本身。 */
internal fun scriptKeyLabel(symbol: String, baseColor: Color): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = baseColor)) { append("x") }
    append(symbol)
}
