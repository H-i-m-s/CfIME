package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.common.secondaryClick
import com.kingzcheung.xime.ui.common.wheelSteps
import android.graphics.Rect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import com.kingzcheung.xime.settings.SettingsPreferences
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.ceil
import kotlin.math.floor
import com.kingzcheung.xime.service.HardwareCursorAnchor
import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.rime.commentsFor
import com.kingzcheung.xime.rime.isRadicalSession
import com.kingzcheung.xime.rime.radicalReadingAbove
import com.kingzcheung.xime.rime.shouldShowAbove

private const val MAX_VISIBLE_CANDIDATES = com.kingzcheung.xime.service.HARDWARE_PAGE_SIZE
internal val HardwareCandidateCornerRadius = 8.dp

@Composable
internal fun HardwareKeyboardCandidateBar(
    inputText: String,
    preeditText: String,
    candidates: List<String>,
    hasNextPage: Boolean,
    hasPrevPage: Boolean,
    cursorAnchor: HardwareCursorAnchor?,
    highlightIndex: Int,
    cardBackgroundColor: Color,
    candidateTextColor: Color,
    activeColor: Color,
    selectedTextColor: Color = activeColor,
    onCandidateSelect: ((Int) -> Unit)? = null,
    onBoundsChanged: (Rect?) -> Unit = {},
    avoidBoundsInWindow: Rect? = null,
    preeditBackgroundColor: Color = cardBackgroundColor,
    comments: List<String> = emptyList(),
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    surface: (@Composable () -> Modifier)? = null,
    bottomDocked: Boolean = false,
    onPreeditBoundsChanged: (Rect?) -> Unit = {},
    showNumberLabels: Boolean = true,
    showPreedit: Boolean = true,
    frostedGlass: com.kingzcheung.xime.settings.FrostedGlassConfig = com.kingzcheung.xime.settings.FrostedGlassConfig(),
    /** 「自动避开输入区域」开启时传入光标位置：浮卡盖住这一行就上下挪开。与 [cursorAnchor] 跟随无关。 */
    avoidCaret: HardwareCursorAnchor? = null,
    commentsAreGlosses: Boolean = false,
    /** App 侧拆字模式开着（编码栏里没有 uU 前缀，见 [isRadicalSession]）；不传就当不是拆字。 */
    radicalLookup: Boolean = false,
    /** 候选行画了哪些、完整显示了几个（翻页按这个数走）。 */
    onShown: ((List<String>, Int) -> Unit)? = null,
    /**
     * 浮窗固定在这一边：工具条不动；卡片照样跟到正在打字的那一行旁边（[cursorAnchor]），
     * 不知道光标在哪时才贴着工具条放（见 [fixedHardwareCandidatePosition]）。
     */
    fixedEdge: com.kingzcheung.xime.settings.HardwareToolbarEdge? = null,
    /** 正在打字的光标和输入框（屏幕坐标）：卡片挡住正在打的字时报告，和浮条一起变淡。 */
    typingCaret: HardwareCursorAnchor? = null,
    typingEditor: HardwareCursorAnchor? = null,
    overlapFaded: Boolean = false,
    onCoversTyping: (Boolean) -> Unit = {},
    /** 鼠标滚轮在候选卡上滚一格：-1 上一页，+1 下一页（和 - = 翻页一样）；null = 不接滚轮。 */
    onWheelPage: ((Int) -> Unit)? = null,
    /** 输入框会话编号：切换输入框时重置宽度只增不减、初始光标锁定及跨帧位置记忆。 */
    inputSessionId: Long = 0L,
    /** 展开多行面板时可展示的本组完整候选（单行因超长整句只放得下 1 个时，仍保留展开按钮与其余候选）。 */
    expandedCandidates: List<String> = candidates,
    /** 当前已生效的辅助码/声调状态标签（如 `辅 ˉ`、`辅 ld`）；即使关闭了普通编码显示也必须保留展示。 */
    auxCodeLabel: String = "",
    /** 独立候选窗口定位模式（与工具栏位置解耦）；为 null 时保持旧版按 [cursorAnchor] / [fixedEdge] 兼容路径。 */
    candidateMode: com.kingzcheung.xime.settings.HardwareCandidateMode? = null,
    /** 自由浮窗或光标缺失回退时使用的独立记忆位置。 */
    floatingPosition: HardwareToolbarPosition = DEFAULT_HARDWARE_CANDIDATE_POSITION,
    /** 用户直接拖动候选窗松手后回调保存新的独立位置；null = 不开启拖动。 */
    onFloatingPositionChange: ((HardwareToolbarPosition) -> Unit)? = null,
    /** [candidateMode] 为 [FIXED_BOTTOM] 时是否铺满整屏宽度（「底部候选」通栏）。 */
    fullWidthBottomBar: Boolean = false,
    /** 触屏长按或鼠标右键点击某个候选：弹出固定/拆词/忘记菜单。 */
    onCandidateLongPress: ((Int) -> Unit)? = null,
    /** 候选窗内联忘记/即时组句反馈文案（3 秒自动收起）。 */
    forgetNotice: String? = null,
    /** 可撤销的忘记操作回调；非空时显示「撤销」按钮。 */
    onUndoForget: (() -> Unit)? = null,
    /**
     * 展开网格里放的候选：本页从当前窗口起剩下的全部（和原来贴底展开网格一样，不只 10 个）；
     * null = 照旧用 [expandedCandidates]。下标和候选行一样从当前窗口算起。
     */
    gridCandidates: List<String>? = null,
    /** 展开网格后面还有候选（本页没放完或引擎还有下一页）。 */
    gridHasNextPage: Boolean = false,
    /** 展开网格里翻页：-1 上一页，+1 下一页（和滚轮翻页同一条路）；null = 网格不翻页。 */
    onGridPage: ((Int) -> Unit)? = null,
    /** 当前键盘是深色：首选词字色选「深浅分别」时取深色那一档。 */
    isDarkTheme: Boolean = false,
    /** 皮肤调色板显式设的首选词字色；null 表示皮肤没配，自动模式下按算法配色。 */
    skinSelectedTextColor: Color? = null,
) {
    val reportBounds by rememberUpdatedState(onBoundsChanged)
    val wheelPage by rememberUpdatedState(onWheelPage)
    val wheelStep = remember { { direction: Int -> wheelPage?.invoke(direction); Unit } }
    val reportPreeditBounds by rememberUpdatedState(onPreeditBoundsChanged)
    val reportCovers by rememberUpdatedState(onCoversTyping)
    // 贴底时拼音画在浮条里候选左边（见 HardwareBarSteady.kt）：浮在浮条上方正好压在 App 的输入框上，
    // 还随每个字母变宽、躲光标行上下跳（用户 11-20）。
    // 拆字读音（位置二：候选行上方）：这块小卡片一直画编码，按这个位置打开时把当前高亮那个字的读音接在编码后面，
    // 两者同时显示、谁也不顶掉谁；查不到（生僻字、表还没读进来）照原样只画编码。卡片多大、跟光标走都不变。
    val radicalContext = LocalContext.current
    val radicalAboveShown = shouldShowAbove(radicalContext, isRadicalSession(inputText, radicalLookup))
    val radicalAboveCandidate = candidates.getOrNull(highlightIndex).orEmpty()
    // 读音表是后台读完的：[HanziPinyin.revision] 一变这一帧就重算；高亮换字时候选字本身就是键（同 CandidateBar）。
    val radicalAboveReading = remember(radicalAboveShown, radicalAboveCandidate, HanziPinyin.revision) {
        radicalReadingAbove(radicalAboveShown, radicalAboveCandidate) { commentsFor(radicalContext, it) }
    }
    // 任何生效的声调/形码条件（auxCodeLabel）即使在「编码显示在输入框」模式下也必须展示。
    val combinedPreedit = com.kingzcheung.xime.service.composePreeditWithAuxLabel(
        baseCode = preeditText.ifEmpty { inputText },
        auxLabel = auxCodeLabel,
        showCodeInBar = showPreedit,
    )
    // 拆字读音和编码同时保留：两者都非空时并排（编码在前、读音在后），只有一边就只放那一边；
    // 拼接规则和屏幕候选栏共用 [composeRadicalAboveText]。拼音显示关着时读音也照出。
    val displayText = if (bottomDocked) "" else composeRadicalAboveText(combinedPreedit, radicalAboveReading)
    val hasNotice = !bottomDocked && !forgetNotice.isNullOrEmpty()
    if (displayText.isEmpty() && !hasNotice && (candidates.isEmpty() || bottomDocked)) {
        LaunchedEffect(Unit) { reportBounds(null); reportPreeditBounds(null); reportCovers(false) }
        return
    }
    DisposableEffect(Unit) {
        onDispose { reportBounds(null); reportPreeditBounds(null); reportCovers(false) }
    }
    // 一次输入（拼音没清空）里：卡片只往右加宽不缩回，横向位置定在开始打字的地方（用户 11-20，与 Windows 一致）。
    // 以前每个字都按这组候选（注释时有时无）重算宽度、跟着光标横移，卡片一直晃。
    val inputActive = inputText.isNotEmpty() || preeditText.isNotEmpty() || auxCodeLabel.isNotEmpty()
    val heldWidth = remember(inputActive, inputSessionId) { IntArray(1) }
    var startAnchor by remember(inputSessionId) { mutableStateOf<HardwareCursorAnchor?>(null) }
    // 记下这次输入开始后收到的第一个光标位置（光标位置可能晚一拍才到）。
    LaunchedEffect(inputSessionId, inputActive, cursorAnchor == null) {
        if (!inputActive) startAnchor = null else if (startAnchor == null) startAnchor = cursorAnchor
    }
    val steadyAnchor = if (inputActive) hardwareSteadyAnchor(cursorAnchor, startAnchor) else cursorAnchor

    val density = LocalDensity.current
    val context = LocalContext.current
    val fontSize = rememberCandidateTextSize().sp
    val measurer = rememberTextMeasurer()
    val themeKey = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.key ?: cardBackgroundColor
    val shadowRadius = with(density) { 1.dp.toPx() }
    // 选中词的字色与屏幕候选栏同一套规则、同一个纯函数（见 [candidateTextColorFor]）：
    // 用户自定义 > 自动模式下的皮肤首选词色 > 自动配色；毛玻璃托底要拿解析结果去算，免得把它盖掉。
    val stripSurface = candidateStripSurface(cardBackgroundColor, cardBackgroundColor)
    val effectiveNormalText = if (frostedGlass.enabled) readableThemeText(candidateTextColor, cardBackgroundColor.copy(alpha = 1f))
        else candidateTextColor
    val resolvedSelectedText = rememberSelectedCandidateTextColor(
        effectiveNormalText, stripSurface, activeColor, skinSelectedTextColor, isDarkTheme,
    )
    val textSurface = remember(frostedGlass, cardBackgroundColor, themeKey, shadowRadius, candidateTextColor, resolvedSelectedText, activeColor) {
        if (frostedGlass.enabled) resolveFrostedTextSurface(cardBackgroundColor, candidateTextColor, resolvedSelectedText, activeColor, frostedGlass, themeKey, shadowRadius) else null
    }
    val visuals = CandidateBarVisuals(cardBackgroundColor, candidateTextColor, Color.Transparent,
        activeColor, resolvedSelectedText, isDarkTheme = isDarkTheme, preeditBackgroundColor = preeditBackgroundColor,
        skinSelectedTextColor = skinSelectedTextColor).withTextSurface(textSurface)
    val showCandidates = !bottomDocked && (candidates.isNotEmpty() || hasNotice)
    // Like Gboard's floating window: the chevron opens the page as a grid of several rows.
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(inputText.isEmpty() && preeditText.isEmpty() && candidates.isEmpty()) {
        if (inputText.isEmpty() && preeditText.isEmpty() && candidates.isEmpty()) expanded = false
    }
    LaunchedEffect(showCandidates) { if (!showCandidates) reportBounds(null) }

    LaunchedEffect(displayText) { if (displayText.isEmpty()) reportPreeditBounds(null) }

    val view = LocalView.current
    val viewLoc = remember { IntArray(2) }
    var hostPositionInRoot by remember { mutableStateOf<IntOffset?>(null) }
    var hostPositionInWindow by remember { mutableStateOf<IntOffset?>(null) }
    var cardSize by remember(inputSessionId) { mutableStateOf(IntSize.Zero) }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().testTag("hardware-candidate-host").onGloballyPositioned { coordinates ->
            val position = coordinates.positionInRoot()
            hostPositionInRoot = IntOffset(position.x.roundToInt(), position.y.roundToInt())
            val windowPosition = coordinates.positionInWindow()
            hostPositionInWindow = IntOffset(windowPosition.x.roundToInt(), windowPosition.y.roundToInt())
        }
    ) {
        // Use the actual host and measured card, including split-window origins.
        // The insertion marker is already in screen pixels; zero is a valid position.
        val marginPx = with(density) { 8.dp.roundToPx() }
        val safeHostWidth = maxWidth.coerceAtLeast(1.dp)
        val safeHostHeight = maxHeight.coerceAtLeast(1.dp)
        val fullBottomStrip = !bottomDocked &&
            candidateMode == com.kingzcheung.xime.settings.HardwareCandidateMode.FIXED_BOTTOM && fullWidthBottomBar
        val maxCardWidth = if (fullBottomStrip) safeHostWidth
            else (safeHostWidth - 16.dp).coerceAtLeast(1.dp).coerceAtMost(minOf(640.dp, safeHostWidth))
        val maxCardHeight = (safeHostHeight - if (fullBottomStrip) 0.dp else 16.dp).coerceAtLeast(1.dp)
        view.getLocationOnScreen(viewLoc)
        val origin = (hostPositionInRoot ?: IntOffset.Zero) + IntOffset(viewLoc[0], viewLoc[1])
        val toolbarExclusion = hostPositionInWindow?.let { hostOrigin ->
            avoidBoundsInWindow?.let { excluded ->
                HardwareCandidateExclusion(
                    excluded.left - hostOrigin.x, excluded.top - hostOrigin.y,
                    excluded.right - hostOrigin.x, excluded.bottom - hostOrigin.y,
                )
            }
        }
        val activeAnchor = steadyAnchor.takeIf {
            hostPositionInRoot != null && !bottomDocked &&
                (candidateMode == null || candidateMode == com.kingzcheung.xime.settings.HardwareCandidateMode.FOLLOW_CURSOR)
        }
        val placement = if (candidateMode != null) {
            hardwareCandidateModePosition(
                mode = candidateMode,
                viewWidth = constraints.maxWidth,
                viewHeight = constraints.maxHeight,
                cardWidth = cardSize.width,
                cardHeight = cardSize.height,
                anchor = activeAnchor,
                hostScreenX = origin.x,
                hostScreenY = origin.y,
                marginPx = marginPx,
                gapPx = with(density) { 8.dp.roundToPx() },
                floatingPosition = floatingPosition,
                avoidBounds = toolbarExclusion,
                fullWidthBar = fullBottomStrip,
            )
        } else {
            hardwareCandidatePosition(
                constraints.maxWidth, constraints.maxHeight, cardSize.width, cardSize.height,
                activeAnchor, origin.x, origin.y,
                marginPx, with(density) { 8.dp.roundToPx() },
                avoidBounds = toolbarExclusion,
            )
        }
        val shownCount = candidates.size.coerceAtMost(MAX_VISIBLE_CANDIDATES)
        val commentStyle = TextStyle(fontSize = (fontSize.value * 11f / 19f).sp, fontFamily = AppFonts.commentFontFamily)
        // 选中的候选按和别处同一个字重函数量宽：关闭「突出显示选中词」时就是普通字重（见 [candidateWeightFor]）。
        // 皮肤的候选字重覆盖（Cj HardwareKeyboardCandidateBar 226、233）：没配时照旧用主题/设置的字重。
        val emphasizeSelected = LocalCandidateEmphasis.current.emphasizeSelected
        val stripTypo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val textWidth = candidates.take(MAX_VISIBLE_CANDIDATES).mapIndexed { index, text ->
            val comment = comments.getOrNull(index).orEmpty()
            val selected = index == highlightIndex
            val weight = candidateWeightFor(stripTypo, selected, emphasizeSelected)
            measurer.measure(AnnotatedString(candidateNumberedText(text, index, showNumberLabels)),
                candidatePrimaryTextStyle(fontSize, AppFonts.candidateFontFamily, weight), softWrap = false).size.width +
                if (comment.isEmpty()) 0 else measurer.measure(AnnotatedString(comment), commentStyle, softWrap = false).size.width +
                    with(density) { 3.dp.roundToPx() }
        }.sum()
        val noticeText = forgetNotice?.takeIf { hasNotice }
        val noticeMinWidth = if (noticeText != null) {
            val measuredNotice = with(density) {
                measurer.measure(AnnotatedString(noticeText), TextStyle(fontSize = 13.sp), softWrap = false).size.width.toDp()
            } + (if (onUndoForget != null) 88.dp else 28.dp)
            measuredNotice.coerceIn(minOf(280.dp, maxCardWidth), maxCardWidth)
        } else minOf(160.dp, maxCardWidth)
        // 卡片按候选自身的宽度定，要把行里真正画出来的都算上：每个候选左右留白 4dp×2 加间距 8dp、注释，
        // 以及展开、上一个、下一个三个 40dp 按钮里这一页实际出现的那几个。
        val buttons = (if (candidates.size > 1) 1 else 0) +
            (if (onPrevious != null && (hasPrevPage || highlightIndex > 0)) 1 else 0) +
            (if (onNext != null && (hasNextPage || highlightIndex < candidates.lastIndex)) 1 else 0)
        val naturalWidth = if (fullBottomStrip) maxCardWidth
            else (with(density) { textWidth.toDp() } + (16 * shownCount + 40 * buttons + 12 + 8).dp)
                .coerceIn(noticeMinWidth, maxCardWidth)
        val contentWidth = if (fullBottomStrip || !inputActive) naturalWidth else with(density) {
            heldWidth[0] = hardwareGrowOnlyWidth(heldWidth[0], naturalWidth.roundToPx(), 0, maxCardWidth.roundToPx())
            heldWidth[0].toDp()
        }
        val reportFit = onShown.takeIf { !fullBottomStrip && contentWidth >= maxCardWidth }
        val dockBounds = if (bottomDocked) hostPositionInWindow?.let { originInWindow ->
            avoidBoundsInWindow?.let { IntOffset(it.left - originInWindow.x, it.top - originInWindow.y) }
        } else null
        // 光标所在行按整行宽避让：只要浮卡压住这一行的任何位置，正在打的字就被挡住。
        val caretLine = avoidCaret?.takeIf {
            hostPositionInRoot != null && it.top.isFinite() && it.bottom.isFinite() &&
                candidateMode != com.kingzcheung.xime.settings.HardwareCandidateMode.FIXED_TOP &&
                candidateMode != com.kingzcheung.xime.settings.HardwareCandidateMode.FIXED_BOTTOM
        }?.let { HardwareCandidateExclusion(0, (it.top - origin.y).roundToInt(), constraints.maxWidth, (it.bottom - origin.y).roundToInt()) }
        val followsCaret = activeAnchor != null && hardwareAnchorInHost(activeAnchor, origin.x, origin.y,
            constraints.maxWidth, constraints.maxHeight)
        val fixedToolbar = toolbarExclusion?.takeIf { candidateMode == null && fixedEdge != null && dockBounds == null && !followsCaret }
        val preferred = avoidHardwareCaretLine(if (fixedEdge != null && fixedToolbar != null) fixedHardwareCandidatePosition(fixedEdge,
            fixedToolbar, cardSize.width, cardSize.height, constraints.maxWidth, constraints.maxHeight, marginPx)
        else HardwareCandidatePosition(
            dockBounds?.x?.coerceIn(marginPx, maxOf(marginPx, constraints.maxWidth - cardSize.width - marginPx)) ?: placement.x,
            dockBounds?.let { (it.y - cardSize.height - marginPx).coerceAtLeast(marginPx) } ?: placement.y),
            cardSize.width, cardSize.height, constraints.maxHeight, caretLine, toolbarExclusion,
            marginPx, with(density) { 4.dp.roundToPx() })
        var placementMemory by remember(
            inputSessionId,
            inputActive,
            expanded,
            bottomDocked,
            fixedEdge,
            showPreedit,
            constraints.maxWidth,
            constraints.maxHeight,
            origin,
            density,
        ) {
            mutableStateOf<HardwarePlacementMemory?>(null)
        }
        val liveLine = cursorAnchor
            ?.takeIf {
                followsCaret && hardwareAnchorInHost(
                    it,
                    origin.x,
                    origin.y,
                    constraints.maxWidth,
                    constraints.maxHeight,
                )
            }
            ?.inHost(origin.x.toFloat(), origin.y.toFloat())
            ?.copy(left = 0, right = constraints.maxWidth)
            ?.takeIf { it.bottom > it.top }
        val nextMemory = if (
            inputActive &&
            !bottomDocked &&
            !expanded &&
            liveLine != null &&
            cardSize.width > 0 &&
            cardSize.height > 0
        ) {
            steadyHardwarePlacement(
                preferred = preferred,
                previous = placementMemory,
                line = liveLine,
                toolbar = toolbarExclusion,
                viewWidth = constraints.maxWidth,
                viewHeight = constraints.maxHeight,
                cardWidth = cardSize.width,
                cardHeight = cardSize.height,
                marginPx = marginPx,
                minGapPx = with(density) { 2.dp.roundToPx() },
            )
        } else null
        SideEffect {
            if (placementMemory != nextMemory) {
                placementMemory = nextMemory
            }
        }
        val (placedX, placedY) = nextMemory?.position ?: preferred
        val computedPosition = HardwareCandidatePosition(
            if (bottomDocked || hostPositionInRoot == null) placedX else hardwareCardInsideEditorColumn(placedX,
                cardSize.width, typingEditor?.inHost(origin.x.toFloat(), origin.y.toFloat())),
            placedY,
        )
        val canDragCandidate = !bottomDocked && onFloatingPositionChange != null &&
            candidateMode != com.kingzcheung.xime.settings.HardwareCandidateMode.FIXED_TOP &&
            candidateMode != com.kingzcheung.xime.settings.HardwareCandidateMode.FIXED_BOTTOM
        val dragGeometry = remember(constraints.maxWidth, constraints.maxHeight, cardSize, marginPx) {
            hardwareToolbarGeometry(constraints.maxWidth, constraints.maxHeight, cardSize.width, cardSize.height, marginPx)
        }
        val currentDragGeometry by rememberUpdatedState(dragGeometry)
        val currentPositionChange by rememberUpdatedState(onFloatingPositionChange)
        val currentFloatingPos by rememberUpdatedState(floatingPosition)
        val currentCanDrag by rememberUpdatedState(canDragCandidate)
        val currentExpanded by rememberUpdatedState(expanded)
        var manualSessionPosition by remember(inputSessionId, candidateMode) { mutableStateOf<HardwareToolbarPosition?>(null) }
        var draggingOffset by remember(inputSessionId) { mutableStateOf<HardwareToolbarOffset?>(null) }
        val activePosition = when {
            draggingOffset != null -> HardwareCandidatePosition(
                draggingOffset!!.x.roundToInt(),
                draggingOffset!!.y.roundToInt(),
            )
            manualSessionPosition != null && canDragCandidate -> {
                val off = dragGeometry.offset(manualSessionPosition!!)
                HardwareCandidatePosition(off.x.roundToInt(), off.y.roundToInt())
            }
            else -> computedPosition
        }
        val (x, y) = activePosition
        val currentRestingOffset by rememberUpdatedState(HardwareToolbarOffset(x.toFloat(), y.toFloat()))
        val touchSlop = LocalViewConfiguration.current.touchSlop
        // 卡片挡住正在打的字：报告给浮条，两者一起淡到 40% 透明（220ms），不挡了再恢复。
        val typingLine = if (hostPositionInRoot == null) null else hardwareTypingLine(
            typingCaret?.inHost(origin.x.toFloat(), origin.y.toFloat()),
            typingEditor?.inHost(origin.x.toFloat(), origin.y.toFloat()), marginPx * 3)
        val coversTyping = draggingOffset == null && cardSize.width > 0 &&
            HardwareCandidateExclusion(x, y, x + cardSize.width, y + cardSize.height).overlaps(typingLine)
        LaunchedEffect(coversTyping) { reportCovers(coversTyping) }
        val overlapAlpha by androidx.compose.animation.core.animateFloatAsState(
            if ((overlapFaded || coversTyping) && draggingOffset == null) HARDWARE_OVERLAP_ALPHA else 1f,
            androidx.compose.animation.core.tween(HARDWARE_OVERLAP_FADE_MS), label = "hardware-card-overlap")
        // This group has no painted background or pointer handler unless dragged. Each visible surface reports
        // its own touch region, leaving the gap and the rest of the editor usable.
        Column(Modifier.absoluteOffset { IntOffset(x, y) }
            .graphicsLayer { alpha = overlapAlpha }.widthIn(max = maxCardWidth)
            .heightIn(max = maxCardHeight).onSizeChanged { cardSize = it }
            .then(if (!canDragCandidate) Modifier else Modifier.pointerInput(fullBottomStrip) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!currentCanDrag || currentExpanded) return@awaitEachGesture
                    val start = currentRestingOffset
                    var moved = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            val distance = change.position - down.position
                            if (!change.isConsumed && (moved || distance.getDistance() > touchSlop)) {
                                moved = true
                                draggingOffset = currentDragGeometry.constrain(start.x + distance.x, start.y + distance.y)
                                change.consume()
                            }
                            if (!change.pressed) {
                                if (moved) {
                                    val saved = currentDragGeometry.positionAt(
                                        start.x + distance.x, start.y + distance.y, currentFloatingPos, snapX = false,
                                    )
                                    manualSessionPosition = saved
                                    currentPositionChange?.invoke(saved)
                                }
                                break
                            }
                        }
                    } finally {
                        draggingOffset = null
                    }
                }
            }),
            verticalArrangement = Arrangement.spacedBy(if (fullBottomStrip) 2.dp else 6.dp)) {
            if (displayText.isNotEmpty()) {
                val shape = RoundedCornerShape(4.dp)
                Box(Modifier.widthIn(min = minOf(24.dp, maxCardWidth), max = maxCardWidth)
                    .then(if (fullBottomStrip) Modifier.padding(start = 8.dp) else Modifier)
                    .clip(shape)
                    .then(surface?.invoke() ?: Modifier.background(preeditBackgroundColor))
                    .testTag("hardware-preedit-card")
                    .onGloballyPositioned { reportPreeditBounds(it.boundsInWindow().toAndroidBounds()) }
                    .glassTextHalo(textSurface?.halo)) {
                    PreeditLabel(displayText, visuals.copy(preeditBackgroundColor = Color.Transparent,
                        selectedTextColor = selectedTextColor),
                        followTextTail = true)
                }
            }
            if (showCandidates) {
                val shape = if (fullBottomStrip) androidx.compose.ui.graphics.RectangleShape
                    else RoundedCornerShape(HardwareCandidateCornerRadius)
                val currentNotice = forgetNotice
                Box(Modifier.width(contentWidth).clip(shape)
                    .then(surface?.invoke() ?: Modifier.background(cardBackgroundColor))
                    .wheelSteps(wheelStep.takeIf { onWheelPage != null })
                    .testTag("hardware-candidate-card")
                    .onGloballyPositioned { reportBounds(it.boundsInWindow().toAndroidBounds()) }
                    // 展开、收起和屏幕键盘的候选展开同一套动效：卡片高度按面板时长过渡，内容交叉淡入（用户 10-21）。
                    .animateContentSize(com.kingzcheung.xime.ui.theme.CyMotion.panel(expanded))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .glassTextHalo(textSurface?.halo)) {
                    Column(Modifier.fillMaxWidth()) {
                        if (!currentNotice.isNullOrEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).testTag("hardware-forget-undo"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    currentNotice,
                                    color = visuals.textColor,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f),
                                )
                                if (onUndoForget != null) {
                                    TextButton(onClick = onUndoForget, modifier = Modifier.testTag("hardware-forget-undo-action")) {
                                        Text(
                                            "撤销",
                                            color = visuals.accentColor,
                                            fontSize = 13.sp,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                        if (candidates.isNotEmpty()) {
                            val gridWords = gridCandidates?.takeIf { it.size > 1 }
                                ?: (if (expandedCandidates.size > candidates.size) expandedCandidates else candidates)
                                    .take(MAX_VISIBLE_CANDIDATES)
                            // 底部通栏展开成网格时最多占屏高四成（原来贴底网格 148–260 dp）；浮窗照旧。
                            val gridMaxHeight = if (fullBottomStrip) (safeHostHeight * 0.42f).coerceIn(148.dp, 260.dp) else 236.dp
                            androidx.compose.animation.Crossfade(expanded,
                                animationSpec = com.kingzcheung.xime.ui.theme.CyMotion.enter(com.kingzcheung.xime.ui.theme.CyMotion.MEDIUM),
                                label = "hardware-candidate-expand") { open ->
                                if (open) HardwareCandidateGrid(
                                    gridWords, highlightIndex,
                                    visuals,
                                    onCandidateSelect = { expanded = false; onCandidateSelect?.invoke(it) },
                                    onCollapse = { expanded = false },
                                    showNumberLabels = showNumberLabels,
                                    maxGridHeight = gridMaxHeight,
                                    hasPrevPage = hasPrevPage,
                                    hasNextPage = gridHasNextPage,
                                    onPreviousPage = onGridPage?.let { page -> { page(-1) } },
                                    onNextPage = onGridPage?.let { page -> { page(1) } },
                                    onCandidateLongPress = onCandidateLongPress?.let { lp -> { idx -> expanded = false; lp(idx) } },
                                )
                                else Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        HardwareCandidateRow(
                                            candidates, comments, highlightIndex, hasPrevPage, hasNextPage,
                                            visuals, onCandidateSelect, onPrevious, onNext, showNumberLabels, commentsAreGlosses,
                                            inputText = inputText,
                                            onShown = reportFit,
                                            radicalLookup = radicalLookup,
                                            scrollable = fullBottomStrip,
                                            onCandidateLongPress = onCandidateLongPress,
                                        )
                                    }
                                    if (gridWords.size > 1) KeyboardToolbarButton({ expanded = true }, Color.Transparent,
                                        modifier = Modifier.testTag("hardware-candidate-expand")) {
                                        Icon(Icons.Default.ExpandMore, "展开候选", tint = visuals.textColor)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 按候选实际文字宽度分配跨列格数（1..[columns]），避免窄屏下长整句候选被挤在 1/5 列宽里截断看不全，
 * 同时短词保持 4～5 列紧凑排列。返回每一行的 `(candidateIndex, columnSpan)` 列表。
 */
internal fun packHardwareGridRows(
    itemWidthsPx: List<Int>,
    columnWidthPx: Int,
    columns: Int,
): List<List<Pair<Int, Int>>> {
    if (itemWidthsPx.isEmpty()) return emptyList()
    val safeColumns = columns.coerceAtLeast(1)
    val safeColWidth = columnWidthPx.coerceAtLeast(1)
    val rows = ArrayList<List<Pair<Int, Int>>>()
    var currentRow = ArrayList<Pair<Int, Int>>(safeColumns)
    var usedCols = 0
    for (index in itemWidthsPx.indices) {
        val needed = ((itemWidthsPx[index].coerceAtLeast(1) + safeColWidth - 1) / safeColWidth)
            .coerceIn(1, safeColumns)
        if (usedCols > 0 && usedCols + needed > safeColumns) {
            rows.add(currentRow)
            currentRow = ArrayList(safeColumns)
            usedCols = 0
        }
        currentRow.add(index to needed)
        usedCols += needed
    }
    if (currentRow.isNotEmpty()) rows.add(currentRow)
    return rows
}

/**
 * 硬件候选网格 / 单行里套外层毛玻璃托底（工具栏提供的 [LocalFrostedTextSurface]）：托底只换普通字色、阴影、注释不透明与控件底色，
 * 选中字色保留传入的 [CandidateBarVisuals.selectedTextColor]——它已经由绘制端按「突出显示选中词」与首选词字色设置解析好
 * （见 [candidateTextColorFor]、[withResolvedSelectedText]），二次套外层托底不能把它盖回去。
 */
internal fun CandidateBarVisuals.withFrostedSurfaceKeepingSelectedText(surface: FrostedTextSurface?): CandidateBarVisuals =
    withTextSurface(surface).let { base -> base.copy(selectedTextColor = selectedTextColor) }

/** Expanded candidates grid: adaptive multi-column spans so long sentence candidates never clip, shared by floating & docked bars. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HardwareCandidateGrid(
    candidates: List<String>,
    highlightIndex: Int,
    visuals: CandidateBarVisuals,
    onCandidateSelect: ((Int) -> Unit)?,
    onCollapse: () -> Unit,
    showNumberLabels: Boolean = true,
    maxGridHeight: androidx.compose.ui.unit.Dp = 236.dp,
    hasPrevPage: Boolean = false,
    hasNextPage: Boolean = false,
    onPreviousPage: (() -> Unit)? = null,
    onNextPage: (() -> Unit)? = null,
    headerLeading: (@Composable () -> Unit)? = null,
    headerTrailing: (@Composable () -> Unit)? = null,
    onCandidateLongPress: ((Int) -> Unit)? = null,
) {
    val protectedVisuals = visuals.withFrostedSurfaceKeepingSelectedText(LocalFrostedTextSurface.current)
    val fontSize = rememberCandidateTextSize().sp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("hardware-candidate-grid")) {
        val columns = if (maxWidth < 460.dp) 4 else 5
        val colWidthPx = with(density) { (maxWidth / columns).roundToPx().coerceAtLeast(1) }
        val cellPadPx = with(density) { 16.dp.roundToPx() }
        // 皮肤的候选字重覆盖（Cj HardwareKeyboardCandidateBar 575、588–592）；量宽和画字用同一个字重。
        val typo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val emphasis = LocalCandidateEmphasis.current
        fun gridWeight(index: Int): androidx.compose.ui.text.font.FontWeight =
            candidateWeightFor(typo, index == highlightIndex, emphasis.emphasizeSelected)
        val rows = remember(candidates, showNumberLabels, fontSize, colWidthPx, columns, highlightIndex,
            typo.candidateTextWeight, emphasis.emphasizeSelected) {
            val widths = candidates.mapIndexed { index, word ->
                val label = candidateNumberedText(word, index, showNumberLabels && index < MAX_VISIBLE_CANDIDATES)
                measurer.measure(AnnotatedString(label),
                    candidatePrimaryTextStyle(fontSize, AppFonts.candidateFontFamily, gridWeight(index)), softWrap = false)
                    .size.width + cellPadPx
            }
            packHardwareGridRows(widths, colWidthPx, columns)
        }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(start = 6.dp), contentAlignment = Alignment.CenterStart) {
                    headerLeading?.invoke()
                }
                if (onPreviousPage != null && hasPrevPage) {
                    KeyboardToolbarButton(onPreviousPage, Color.Transparent, modifier = Modifier.testTag("hardware-grid-previous")) {
                        Icon(Icons.Default.ChevronLeft, "上一页", tint = protectedVisuals.textColor)
                    }
                }
                if (onNextPage != null && hasNextPage) {
                    KeyboardToolbarButton(onNextPage, Color.Transparent, modifier = Modifier.testTag("hardware-grid-next")) {
                        Icon(Icons.Default.ChevronRight, "下一页", tint = protectedVisuals.textColor)
                    }
                }
                headerTrailing?.invoke()
                KeyboardToolbarButton(onCollapse, Color.Transparent, modifier = Modifier.testTag("hardware-candidate-collapse")) {
                    Icon(Icons.Default.ExpandLess, "收起候选", tint = protectedVisuals.textColor)
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = maxGridHeight).verticalScroll(rememberScrollState())) {
                rows.forEach { rowItems ->
                    val usedSpan = rowItems.sumOf { it.second }
                    Row(Modifier.fillMaxWidth()) {
                        rowItems.forEach { (index, span) ->
                            val word = candidates[index]
                            val selected = index == highlightIndex
                            val emphasized = selected && emphasis.emphasizeSelected
                            Box(Modifier.weight(span.toFloat()).heightIn(min = 42.dp).clip(RoundedCornerShape(6.dp))
                                .background(if (selected) protectedVisuals.accentColor.copy(alpha = .18f) else Color.Transparent)
                                .then(if (onCandidateLongPress != null) Modifier.secondaryClick { onCandidateLongPress(index) } else Modifier)
                                .combinedClickable(
                                    onClick = { onCandidateSelect?.invoke(index) },
                                    onLongClick = if (onCandidateLongPress != null) ({ onCandidateLongPress(index) }) else null,
                                )
                                .padding(horizontal = 6.dp)
                                .testTag("hardware-grid-candidate:$index"),
                                contentAlignment = if (span > 1) Alignment.CenterStart else Alignment.Center) {
                                Text(
                                    ExtHanGlyphs.styled(candidateNumberedText(word, index, showNumberLabels && index < MAX_VISIBLE_CANDIDATES)),
                                    color = if (emphasized) protectedVisuals.selectedTextColor else protectedVisuals.textColor,
                                    fontSize = fontSize,
                                    fontWeight = gridWeight(index),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (usedSpan < columns) Spacer(Modifier.weight((columns - usedSpan).toFloat()))
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.geometry.Rect.toAndroidBounds() = Rect(
    floor(left).toInt(), floor(top).toInt(), ceil(right).toInt(), ceil(bottom).toInt())

/** The exact same single-row renderer is used beside the caret and inside the dock. */
@Composable
internal fun hardwareCandidateRowHeight(): androidx.compose.ui.unit.Dp =
    (candidateItemHeight(SettingsPreferences.getCandidateTextSize(LocalContext.current).sp) + 8.dp)
        .coerceAtLeast(48.dp)

@Composable
internal fun HardwareCandidateRow(
    candidates: List<String>, comments: List<String>, highlightIndex: Int,
    hasPrevPage: Boolean, hasNextPage: Boolean, visuals: CandidateBarVisuals,
    onCandidateSelect: ((Int) -> Unit)?, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?,
    showNumberLabels: Boolean = true,
    commentsAreGlosses: Boolean = false,
    /** 当前键入串（拆字 uU／u'u 判断用，同 FixedCandidateStrip 的该参数）；不传就当不是拆字。 */
    inputText: String = "",
    /** App 侧拆字模式开着（没有 uU 前缀可看）；不传就当不是拆字。 */
    radicalLookup: Boolean = false,
    /** 画了哪些候选、其中前几个完整显示（窄工具条放不下 10 个时翻页按它走）。 */
    onShown: ((List<String>, Int) -> Unit)? = null,
    /** 鼠标滚轮在这一行上滚一格：-1 上一页，+1 下一页；null = 不接滚轮（候选卡里由卡片接）。 */
    onWheelPage: ((Int) -> Unit)? = null,
    /** 贴底候选条允许手指左右滑动查看并点选全部候选，不再把超长首项后面的候选全部裁掉。 */
    scrollable: Boolean = false,
    /** 窄屏贴底条靠手指横滑与「展开」查看，省去挤占候选宽度的左右翻页箭头。 */
    showPageArrows: Boolean = true,
    /** 贴底候选条右侧「展开候选」按钮：点开多行面板看全整句与后续词条。 */
    onExpand: (() -> Unit)? = null,
    /** 触屏长按或鼠标右键点击某个候选：弹出候选操作菜单。 */
    onCandidateLongPress: ((Int) -> Unit)? = null,
) {
    // 外层托底不能把调用方（硬件候选条或 [withResolvedSelectedText]）已解析好的选中字色盖回去。
    val protectedVisuals = visuals.withFrostedSurfaceKeepingSelectedText(LocalFrostedTextSurface.current)
    val context = LocalContext.current
    val shownWords = candidates.take(MAX_VISIBLE_CANDIDATES)
    val reportShown by rememberUpdatedState(onShown)
    val wheelPage by rememberUpdatedState(onWheelPage)
    val wheelStep = remember { { direction: Int -> wheelPage?.invoke(direction); Unit } }
    Row(Modifier.wheelSteps(wheelStep.takeIf { onWheelPage != null }), verticalAlignment = Alignment.CenterVertically) {
        FixedCandidateStrip(shownWords, comments = comments,
            visuals = protectedVisuals,
            // 只在这一行从第一个排起时报（高亮把这一行往后挪了就是空表，不算）。
            callbacks = CandidateBarCallbacks(
                onCandidateSelect = { onCandidateSelect?.invoke(it) },
                onCandidateLongPress = onCandidateLongPress,
                onVisibleCandidatesChanged = { visible -> if (visible.isNotEmpty()) reportShown?.invoke(shownWords, visible.size) },
            ),
            fontSize = SettingsPreferences.getCandidateTextSize(context).sp,
            highlightIndex = highlightIndex, showNumberLabels = showNumberLabels, itemSpacing = 8.dp,
            inputText = inputText,
            radicalLookup = radicalLookup,
            scrollable = scrollable, scrollKey = shownWords,
            commentsAreGlosses = commentsAreGlosses, glossEdgeCounts = true,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp))
        if (showPageArrows && candidates.isNotEmpty() && onPrevious != null && (hasPrevPage || highlightIndex > 0)) {
            KeyboardToolbarButton(onPrevious, Color.Transparent,
                modifier = Modifier.testTag("hardware-candidate-previous")) {
                Icon(Icons.Default.ChevronLeft, "上一候选", tint = protectedVisuals.textColor)
            }
        }
        if (showPageArrows && candidates.isNotEmpty() && onNext != null && (hasNextPage || highlightIndex < candidates.lastIndex)) {
            KeyboardToolbarButton(onNext, Color.Transparent,
                modifier = Modifier.testTag("hardware-candidate-next")) {
                Icon(Icons.Default.ChevronRight, "下一候选", tint = protectedVisuals.textColor)
            }
        }
        if (onExpand != null && candidates.size > 1) {
            KeyboardToolbarButton(onExpand, Color.Transparent,
                modifier = Modifier.testTag("hardware-candidate-expand")) {
                Icon(Icons.Default.ExpandMore, "展开候选", tint = protectedVisuals.textColor)
            }
        }
    }
}
