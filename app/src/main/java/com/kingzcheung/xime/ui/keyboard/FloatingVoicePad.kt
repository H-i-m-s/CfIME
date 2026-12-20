package com.kingzcheung.xime.ui.keyboard

import android.content.res.Configuration
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.clipboard.ClipboardCard
import com.kingzcheung.xime.clipboard.ClipboardFavoriteStore
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon
import com.kingzcheung.xime.settings.BackgroundConfig
import com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction
import com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger
import com.kingzcheung.xime.settings.FloatingVoiceOrbAction
import com.kingzcheung.xime.settings.FloatingVoiceOrbDirection
import com.kingzcheung.xime.settings.FloatingVoicePadConfig
import com.kingzcheung.xime.settings.FloatingVoicePadPreferences
import com.kingzcheung.xime.settings.FloatingVoicePadStyle
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleDark
import com.kingzcheung.xime.settings.StudioImageCropTransform
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.settings.VoicePadSlotSkin
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import com.kingzcheung.xime.speech.RecognitionState
import com.kingzcheung.xime.ui.menubar.clipboardPreviewText
import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.keyboardBackground
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 与空格语音取消提醒保持一致的红色（见 SpaceVoiceLock.kt）。 */
private val VOICE_PAD_CANCEL_RED = Color(0xFFE5534B)
private const val VOICE_PAD_CANCEL_ANIM_MS = 140
private const val VOICE_PAD_HOLD_TRIGGER_MS = 210L
private const val VOICE_PAD_HANDLE_RESIZE_HOLD_MS = 340L
private const val VOICE_PAD_HANDLE_AUTO_HIDE_MS = 4000L
private const val VOICE_PAD_STARTING_PROCESSING_DEBOUNCE_MS = 320L
private const val VOICE_PAD_PROCESSING_DEBOUNCE_MS = 260L
private const val VOICE_PAD_FALLBACK_UNLOCK_HOLD_MS = 600L
private val VOICE_PAD_CANCEL_RADIUS_DP = 52.dp
private val VOICE_PAD_HOLD_SWIPE_THRESHOLD_DP = 34.dp
private val VOICE_ORB_SWIPE_TRIGGER_DP = 22.dp
private val VOICE_ORB_DELETE_STEP_DP = 18.dp
private val VOICE_PAD_HANDLE_GAP_DP = 4.dp
private val VOICE_PAD_HANDLE_HEIGHT_DP = 26.dp
private val VOICE_PAD_HANDLE_FLIP_HYSTERESIS_DP = 8.dp
private val VOICE_PAD_EDGE_MARGIN_DP = 8.dp

/** 单气泡唯一内容：后出现的提示/撤回直接顶替前一个，绝不双气泡叠字。 */
private sealed interface VoicePadBanner {
    data class Notice(
        val text: String,
        val danger: Boolean = false,
        val accent: Boolean = false,
    ) : VoicePadBanner

    data object UndoClear : VoicePadBanner
}

/**
 * 悬浮语音小键盘（游戏 / 极简场景）：
 * - 语音条（BAR）与单钮球（ORB）统一使用正下方小拖把移动位置（外层冻结起点 + 内层相对位移，严格 1:1 跟手）；
 * - 语音条与单钮球均支持自由放大缩小（语音条顶栏按钮或长按底部小拖把进入缩放态）与统一透明度；
 * - 语音条发送键与删除键完整同步主题回车/删除键配色与全局按键圆角；
 * - 单钮球复用工具栏同款实时音量光圈（microphoneLevelHalo），支持独立自定义皮肤，且无方形阴影裁切；
 * - 快捷弹窗升级为「剪贴板 / 常用语」双标签并记住上次停留标签，背景同步正常剪贴板面板；
 * - 支持「长按说话上滑发送 / 下滑取消（可反转方向）」并与「松手自动发送」互斥。
 */
@Composable
internal fun FloatingVoicePad(
    isVoiceMode: Boolean,
    windowShown: Boolean = true,
    awakeSessionId: Long = 0L,
    voiceContinuousSession: Boolean,
    voiceRecognitionState: RecognitionState,
    voiceAmplitudeProvider: () -> Float,
    voiceNotice: String? = null,
    enterKeyText: String,
    isDarkTheme: Boolean,
    keyboardBackground: BackgroundConfig?,
    cardBgColor: Color,
    keyBgColor: Color,
    specialKeyBgColor: Color,
    enterKeyBgColor: Color,
    keyTextColor: Color,
    specialKeyTextColor: Color,
    accentColor: Color,
    minBottomDp: Int,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: (String) -> Unit,
    onKeyPressRelease: (String) -> Unit,
    onVoiceSend: () -> Unit,
    onCommitText: (String) -> Unit,
    onNewline: () -> Unit = { onCommitText("\n") },
    onVoiceStickyToggle: () -> Unit,
    onVoiceHoldStart: () -> Unit,
    onVoiceHoldEnd: (autoSend: Boolean) -> Unit,
    onVoiceHoldCancel: () -> Unit,
    onVoiceContinuousToggle: () -> Unit,
    onExitToKeyboard: () -> Unit,
    onHideKeyboard: () -> Unit,
    onOpenVoiceSettings: () -> Unit = {},
    onTouchRegionsChanged: (List<android.graphics.Rect>) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val configOrientation = LocalConfiguration.current.orientation
    val isLandscape = configOrientation == Configuration.ORIENTATION_LANDSCAPE

    val prefRevision = FloatingVoicePadPreferences.revision
    val config = remember(context, prefRevision, isLandscape) {
        FloatingVoicePadPreferences.read(context).copy(
            style = FloatingVoicePadPreferences.getStyle(context, isLandscape),
        )
    }
    val savedPosition = remember(context, isLandscape, prefRevision) {
        FloatingVoicePadPreferences.getPosition(context, isLandscape)
    }

    val inputPrefs = LocalKeyboardInputPreferences.current
    var liveOpacity by remember(config.opacity) {
        mutableFloatStateOf(
            config.opacity.coerceIn(
                FloatingVoicePadConfig.MIN_OPACITY,
                FloatingVoicePadConfig.MAX_OPACITY,
            ),
        )
    }
    val effectiveOpacity = liveOpacity.coerceIn(
        FloatingVoicePadConfig.MIN_OPACITY,
        FloatingVoicePadConfig.MAX_OPACITY,
    )
    val surfaceBorderColor = if (cardBgColor.luminance() < 0.5f) {
        Color.White.copy(alpha = 0.16f * effectiveOpacity)
    } else {
        Color.Black.copy(alpha = 0.12f * effectiveOpacity)
    }
    val dragPillColor = if (cardBgColor.luminance() < 0.5f) {
        Color.White.copy(alpha = 0.60f * effectiveOpacity)
    } else {
        Color.Black.copy(alpha = 0.42f * effectiveOpacity)
    }

    var touchLocked by remember { mutableStateOf(false) }
    var phrasesOpen by remember { mutableStateOf(false) }
    var resizing by remember { mutableStateOf(false) }
    LaunchedEffect(config.style) {
        touchLocked = false
        resizing = false
    }
    var dragging by remember { mutableStateOf(false) }
    var orbHoldingVoice by remember { mutableStateOf(false) }

    // 缩放期间的即时宽高/直径（松手或点完成时连同透明度一并落盘）
    var liveBarWidthDp by remember(config.barWidthDp) { mutableFloatStateOf(config.barWidthDp) }
    var liveBarHeightDp by remember(config.barHeightDp) { mutableFloatStateOf(config.barHeightDp) }
    var liveOrbSizeDp by remember(config.orbSizeDp) { mutableFloatStateOf(config.orbSizeDp) }

    // 统一单气泡状态：后出现的提示/撤回/预览立即顶掉前一个，不存在双气泡重叠。
    var activePreview by remember { mutableStateOf<VoicePadBanner.Notice?>(null) }
    var transientBanner by remember { mutableStateOf<VoicePadBanner?>(null) }
    var transientToken by remember { mutableIntStateOf(0) }
    var transientDurationMs by remember { mutableIntStateOf(1400) }

    LaunchedEffect(transientToken) {
        if (transientToken > 0) {
            delay(transientDurationMs.toLong())
            transientBanner = null
        }
    }

    fun showTransientNotice(text: String, danger: Boolean = false, accent: Boolean = false, durationMs: Int = 1400) {
        transientBanner = VoicePadBanner.Notice(text, danger = danger, accent = accent)
        transientDurationMs = durationMs
        transientToken++
    }

    fun showUndoBanner() {
        transientBanner = VoicePadBanner.UndoClear
        transientDurationMs = 2800
        transientToken++
    }

    fun updatePreview(text: String?, danger: Boolean, accent: Boolean = false) {
        if (text != null) {
            // 新手势预览直接顶掉旧的瞬时提示/撤回条
            transientBanner = null
            activePreview = VoicePadBanner.Notice(text, danger = danger, accent = accent)
        } else {
            activePreview = null
        }
    }

    fun triggerClearAll() {
        onKeyPress("clear_all")
        showUndoBanner()
    }

    fun commitResizeAndExit() {
        transientBanner = null
        activePreview = null
        FloatingVoicePadPreferences.update(context) {
            copy(
                opacity = liveOpacity,
                barWidthDp = liveBarWidthDp,
                barHeightDp = liveBarHeightDp,
                orbSizeDp = liveOrbSizeDp,
            )
        }
        resizing = false
    }

    // 收集可点击区域并上报给 XimeInputMethodService.onComputeInsets；拖动中暂停 requestLayout 避免掉帧。
    val touchRects = remember { mutableStateMapOf<String, android.graphics.Rect>() }
    val currentOnTouchRegionsChanged by rememberUpdatedState(onTouchRegionsChanged)
    val currentDragging by rememberUpdatedState(dragging)
    fun flushTouchRegions() {
        currentOnTouchRegionsChanged(touchRects.values.toList())
    }
    fun reportRegion(key: String, rect: android.graphics.Rect?) {
        val changed = if (rect == null || rect.isEmpty) {
            touchRects.remove(key) != null
        } else if (touchRects[key] != rect) {
            touchRects[key] = rect
            true
        } else {
            false
        }
        if (changed && !currentDragging) {
            flushTouchRegions()
        }
    }
    LaunchedEffect(dragging) {
        if (!dragging) flushTouchRegions()
    }
    DisposableEffect(Unit) {
        onDispose { currentOnTouchRegionsChanged(emptyList()) }
    }
    LaunchedEffect(phrasesOpen) {
        if (!phrasesOpen) reportRegion("phrases", null)
    }
    LaunchedEffect(resizing) {
        if (!resizing) {
            reportRegion("resize_bar", null)
            reportRegion("resize_knob", null)
        }
    }
    LaunchedEffect(config.style, touchLocked) {
        if (config.style == FloatingVoicePadStyle.ORB && touchLocked) {
            reportRegion("handle", null)
        }
    }

    // 监听被动语音状态变化：当语音提示文字或识别状态变化时，如果当前有旧的撤回/瞬时提示且新事件为语音异常，则新提示顶掉旧的
    LaunchedEffect(voiceNotice) {
        if (!voiceNotice.isNullOrBlank()) {
            showTransientNotice(voiceNotice, durationMs = 2000)
        }
    }

    // 启动录音瞬间引擎会短暂处于 PROCESSING（约 30~120ms），延迟 320ms 再显示“准备中...”，
    // 消除点击语音时按钮文字“按住说话 -> 准备中... -> 点按结束”造成的闪烁与横向位置抖动。
    var showStartingProcessing by remember { mutableStateOf(false) }
    LaunchedEffect(isVoiceMode, voiceRecognitionState) {
        if (isVoiceMode && voiceRecognitionState != RecognitionState.LISTENING) {
            delay(VOICE_PAD_STARTING_PROCESSING_DEBOUNCE_MS)
            showStartingProcessing = true
        } else {
            showStartingProcessing = false
        }
    }

    // 短时间连按两下停止语音时，引擎 stop 异步抛出的短暂 PROCESSING 状态延迟 260ms 再显示，消除“闪一下识别中”。
    var showFinishingProcessing by remember { mutableStateOf(false) }
    LaunchedEffect(isVoiceMode, voiceRecognitionState) {
        if (!isVoiceMode && voiceRecognitionState == RecognitionState.PROCESSING) {
            delay(VOICE_PAD_PROCESSING_DEBOUNCE_MS)
            showFinishingProcessing = true
        } else {
            showFinishingProcessing = false
        }
    }

    val safeTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val safeBottomPx = maxOf(
        WindowInsets.navigationBars.getBottom(density).toFloat(),
        with(density) { minBottomDp.coerceAtLeast(0).dp.toPx() },
    )
    // 悬浮语音窗与单钮球本体允许贴到屏幕最底端（0px 底部约束），仅弹出工具/提示条避让导航栏。
    val padSafeBottomPx = 0f
    val padBottomEdgeMarginPx = 0f
    val edgeMarginPx = with(density) { VOICE_PAD_EDGE_MARGIN_DP.toPx() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val hostW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hostH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val cardWidthDp = if (config.style == FloatingVoicePadStyle.BAR) liveBarWidthDp.dp else liveOrbSizeDp.dp
        val cardHeightDp = if (config.style == FloatingVoicePadStyle.BAR) liveBarHeightDp.dp else liveOrbSizeDp.dp
        val handleTotalDp = VOICE_PAD_HANDLE_GAP_DP + VOICE_PAD_HANDLE_HEIGHT_DP
        val handleTotalPx = with(density) { handleTotalDp.toPx() }
        val handleFlipHysteresisPx = with(density) { VOICE_PAD_HANDLE_FLIP_HYSTERESIS_DP.toPx() }
        val showHandle = config.style == FloatingVoicePadStyle.BAR || !touchLocked

        // 移动把手无点击一段时间后自动淡出隐藏并注销触区；若开启单钮球「闲置自动半透明」，同步把语音球淡化至 20%。
        var handleActivityTick by remember { mutableIntStateOf(0) }
        var idleAwake by remember { mutableStateOf(true) }
        var lastHandleRect by remember { mutableStateOf<android.graphics.Rect?>(null) }
        LaunchedEffect(handleActivityTick, windowShown, awakeSessionId, dragging, resizing, phrasesOpen, isVoiceMode, orbHoldingVoice, config.style, touchLocked) {
            idleAwake = true
            if (!windowShown || dragging || resizing || phrasesOpen || isVoiceMode || orbHoldingVoice) return@LaunchedEffect
            delay(VOICE_PAD_HANDLE_AUTO_HIDE_MS)
            idleAwake = false
        }
        val handleVisible = showHandle && idleAwake
        val orbIdleDimmed = config.style == FloatingVoicePadStyle.ORB &&
            config.orbIdleDim &&
            !idleAwake &&
            !isVoiceMode &&
            !orbHoldingVoice &&
            !dragging &&
            !resizing &&
            !phrasesOpen
        val handleAlpha by animateFloatAsState(
            targetValue = if (handleVisible) 1f else 0f,
            animationSpec = tween(220),
            label = "voicePadHandleAlpha",
        )
        LaunchedEffect(handleVisible, lastHandleRect) {
            reportRegion("handle", if (handleVisible) lastHandleRect else null)
        }

        // 语音悬浮窗与单钮球统一只锚定本体高度：
        // 1) 锁定/解锁或拖杆自动隐藏时本体坐标不变，绝不发生位移；
        // 2) 两种形态均可直接拖到屏幕最底边贴底，松手后拖杆自动翻到正上方，拉高后松手再归位到底部。
        val contentW = with(density) { cardWidthDp.toPx() }
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val anchorH = cardHeightPx

        val restingOffset = remember(hostW, hostH, contentW, anchorH, savedPosition, safeTopPx) {
            resolveVoicePadOffset(
                hostWidthPx = hostW,
                hostHeightPx = hostH,
                contentWidthPx = contentW,
                contentHeightPx = anchorH,
                position = savedPosition,
                edgeMarginPx = edgeMarginPx,
                safeTopPx = safeTopPx,
                safeBottomPx = padSafeBottomPx,
                bottomEdgeMarginPx = padBottomEdgeMarginPx,
            )
        }

        // 外层冻结手势起点 + 内层相对位移（同 FloatingBarDrag），严格 1:1 跟手。
        var gestureOrigin by remember { mutableStateOf<VoicePadPixelOffset?>(null) }
        var dragLive by remember { mutableStateOf<VoicePadPixelOffset?>(null) }
        val displayed = dragLive ?: restingOffset
        val liveX = displayed.x
        val liveY = displayed.y

        // 拖杆是否位于本体上方（BAR 与 ORB 通用）：首帧即按位置计算无闪烁，拖动中保持冻结不脱手，仅在静止/松手后按离底边余量滞回切换。
        var handleAbove by remember(config.style) {
            mutableStateOf(
                resolveVoiceOrbHandleAbove(
                    orbTopPx = restingOffset.y,
                    orbHeightPx = cardHeightPx,
                    hostHeightPx = hostH,
                    safeTopPx = safeTopPx,
                    safeBottomPx = padSafeBottomPx,
                    edgeMarginPx = edgeMarginPx,
                    handleHeightPx = handleTotalPx,
                    hysteresisPx = handleFlipHysteresisPx,
                    currentlyAbove = false,
                    bottomEdgeMarginPx = padBottomEdgeMarginPx,
                ),
            )
        }
        LaunchedEffect(config.style, dragging, restingOffset.y, cardHeightPx, hostH, safeTopPx, handleTotalPx) {
            if (!dragging) {
                handleAbove = resolveVoiceOrbHandleAbove(
                    orbTopPx = restingOffset.y,
                    orbHeightPx = cardHeightPx,
                    hostHeightPx = hostH,
                    safeTopPx = safeTopPx,
                    safeBottomPx = padSafeBottomPx,
                    edgeMarginPx = edgeMarginPx,
                    handleHeightPx = handleTotalPx,
                    hysteresisPx = handleFlipHysteresisPx,
                    currentlyAbove = handleAbove,
                    bottomEdgeMarginPx = padBottomEdgeMarginPx,
                )
            }
        }

        val handleOnTop = showHandle && handleAbove
        val handleOnBottom = showHandle && !handleOnTop
        val topHandleOffsetPx = if (handleOnTop) handleTotalPx else 0f
        val visualTopY = liveY - (if (handleOnTop && handleVisible) handleTotalPx else 0f)
        val visualBottomY = liveY + cardHeightPx + (if (handleOnBottom && handleVisible) handleTotalPx else 0f)

        val currentDisplayed by rememberUpdatedState(displayed)
        val currentHandleOnTop by rememberUpdatedState(handleOnTop)
        val currentHandleOnBottom by rememberUpdatedState(handleOnBottom)
        val currentHandleAwake by rememberUpdatedState(handleVisible)
        val currentHandleTotalPx by rememberUpdatedState(handleTotalPx)
        val currentCardHeightPx by rememberUpdatedState(cardHeightPx)
        val currentResizing by rememberUpdatedState(resizing)
        val currentCommitResizeAndExit by rememberUpdatedState(::commitResizeAndExit)
        val currentClamp by rememberUpdatedState<(Float, Float) -> VoicePadPixelOffset> { x, y ->
            clampVoicePadOffset(
                x, y,
                hostW, hostH, contentW, anchorH,
                edgeMarginPx, safeTopPx, padSafeBottomPx,
                bottomEdgeMarginPx = padBottomEdgeMarginPx,
            )
        }
        val currentSavePosition by rememberUpdatedState<(VoicePadPixelOffset) -> Unit> { drop ->
            val frac = voicePadFractionFromOffset(
                drop.x, drop.y,
                hostW, hostH, contentW, anchorH,
                edgeMarginPx, safeTopPx, padSafeBottomPx,
                bottomEdgeMarginPx = padBottomEdgeMarginPx,
            )
            FloatingVoicePadPreferences.setPosition(context, isLandscape, frac)
        }

        // 浮层按当前可视顶边位置自动决定显示在上方还是下方，避免超出屏幕顶边或压住上方拖杆。
        val showOverlayBelow = visualTopY < safeTopPx + with(density) { 104.dp.toPx() }

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .absoluteOffset {
                    val origin = gestureOrigin ?: displayed
                    IntOffset(origin.x.roundToInt(), (origin.y - topHandleOffsetPx).roundToInt())
                }
                .pointerInput(Unit) {
                    val dragStartSlop = maxOf(viewConfiguration.touchSlop, with(density) { 10.dp.toPx() })
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val inHandle = currentHandleAwake && (
                            (currentHandleOnTop && down.position.y <= currentHandleTotalPx) ||
                                (currentHandleOnBottom && down.position.y >= currentCardHeightPx)
                            )
                        if (!inHandle) {
                            // 触碰悬浮窗本体时被动唤醒移动把手，不消费事件，完全不影响按钮点击/长按/滑动。
                            handleActivityTick++
                            return@awaitEachGesture
                        }

                        handleActivityTick++
                        val origin = currentDisplayed
                        gestureOrigin = origin
                        dragLive = origin
                        dragging = true
                        down.consume()

                        var movedBeyondSlop = false
                        var resizeToggledByHold = false
                        var pointerUp = false

                        try {
                            val timedOut = withTimeoutOrNull(VOICE_PAD_HANDLE_RESIZE_HOLD_MS) {
                                while (true) {
                                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                        .firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        pointerUp = true
                                        break
                                    }
                                    val distance = change.position - down.position
                                    if (distance.getDistance() > dragStartSlop) {
                                        movedBeyondSlop = true
                                        dragLive = currentClamp(origin.x + distance.x, origin.y + distance.y)
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    if (!change.pressed) {
                                        pointerUp = true
                                        break
                                    }
                                }
                                false
                            } == null

                            if (timedOut && !movedBeyondSlop && !pointerUp) {
                                resizeToggledByHold = true
                                phrasesOpen = false
                                transientBanner = null
                                activePreview = null
                                if (currentResizing) currentCommitResizeAndExit() else resizing = true
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }

                            if (!pointerUp) {
                                while (true) {
                                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    val distance = change.position - down.position
                                    if (!resizeToggledByHold) {
                                        if (!movedBeyondSlop && distance.getDistance() > dragStartSlop) {
                                            movedBeyondSlop = true
                                        }
                                        if (movedBeyondSlop) {
                                            dragLive = currentClamp(origin.x + distance.x, origin.y + distance.y)
                                        }
                                    }
                                    change.consume()
                                    if (!change.pressed) {
                                        if (movedBeyondSlop && !resizeToggledByHold) {
                                            val finalPos = dragLive ?: origin
                                            currentSavePosition(finalPos)
                                        }
                                        break
                                    }
                                }
                            }
                        } finally {
                            dragLive = null
                            gestureOrigin = null
                            dragging = false
                        }
                    }
                }
                .testTag(if (config.style == FloatingVoicePadStyle.BAR) "floating-voice-bar" else "floating-voice-orb"),
        ) {
            Box(
                modifier = Modifier.absoluteOffset {
                    val origin = gestureOrigin ?: displayed
                    IntOffset((displayed.x - origin.x).roundToInt(), (displayed.y - origin.y).roundToInt())
                },
            ) {
                val handleWidth = if (config.style == FloatingVoicePadStyle.BAR) 88.dp else cardWidthDp.coerceAtMost(120.dp)
                val pillWidth = if (config.style == FloatingVoicePadStyle.BAR) 44.dp else (cardWidthDp * 0.46f).coerceIn(30.dp, 56.dp)
                val renderHandle: @Composable (Boolean) -> Unit = { isTop ->
                    Box(
                        modifier = Modifier
                            .width(handleWidth)
                            .height(handleTotalDp)
                            .padding(
                                top = if (isTop) 0.dp else VOICE_PAD_HANDLE_GAP_DP,
                                bottom = if (isTop) VOICE_PAD_HANDLE_GAP_DP else 0.dp,
                            )
                            .onGloballyPositioned { coords ->
                                val p = coords.positionInWindow()
                                lastHandleRect = android.graphics.Rect(
                                    p.x.roundToInt(),
                                    p.y.roundToInt(),
                                    (p.x + coords.size.width).roundToInt(),
                                    (p.y + coords.size.height).roundToInt(),
                                )
                            }
                            .testTag(if (config.style == FloatingVoicePadStyle.BAR) "floating-voice-bar-drag" else "floating-voice-orb-handle")
                            .semantics { contentDescription = "拖动移动位置，长按调节大小" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(pillWidth)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    (if (resizing) accentColor else dragPillColor).let { c ->
                                        c.copy(alpha = (c.alpha * handleAlpha).coerceIn(0f, 1f))
                                    },
                                ),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (handleOnTop) {
                        renderHandle(true)
                    }
                    Box {
                        if (config.style == FloatingVoicePadStyle.BAR) {
                            FloatingVoiceBarContent(
                                config = config,
                                barWidthDp = cardWidthDp,
                                barHeightDp = cardHeightDp,
                                isVoiceMode = isVoiceMode,
                                voiceContinuousSession = voiceContinuousSession,
                                voiceRecognitionState = voiceRecognitionState,
                                showStartingProcessing = showStartingProcessing,
                                showFinishingProcessing = showFinishingProcessing,
                                voiceAmplitudeProvider = voiceAmplitudeProvider,
                                enterKeyText = enterKeyText,
                                isDarkTheme = isDarkTheme,
                                keyboardBackground = keyboardBackground,
                                cardBgColor = cardBgColor,
                                keyBgColor = keyBgColor,
                                specialKeyBgColor = specialKeyBgColor,
                                enterKeyBgColor = enterKeyBgColor,
                                keyTextColor = keyTextColor,
                                specialKeyTextColor = specialKeyTextColor,
                                accentColor = accentColor,
                                surfaceBorderColor = surfaceBorderColor,
                                opacity = effectiveOpacity,
                                frostedGlass = inputPrefs.frostedGlass,
                                phrasesOpen = phrasesOpen,
                                onKeyPress = onKeyPress,
                                onKeyPressDown = onKeyPressDown,
                                onKeyPressRelease = onKeyPressRelease,
                                onVoiceSend = onVoiceSend,
                                onNewline = onNewline,
                                onCommitText = onCommitText,
                                onClearAll = ::triggerClearAll,
                                onVoiceStickyToggle = onVoiceStickyToggle,
                                onVoiceHoldStart = onVoiceHoldStart,
                                onVoiceHoldEnd = onVoiceHoldEnd,
                                onVoiceHoldCancel = onVoiceHoldCancel,
                                onVoiceContinuousToggle = onVoiceContinuousToggle,
                                onTogglePhrases = {
                                    resizing = false
                                    phrasesOpen = !phrasesOpen
                                },
                                onSwitchToOrb = {
                                    phrasesOpen = false
                                    resizing = false
                                    FloatingVoicePadPreferences.setStyle(context, isLandscape, FloatingVoicePadStyle.ORB)
                                },
                                onExitToKeyboard = onExitToKeyboard,
                                onHideKeyboard = onHideKeyboard,
                                onPreviewState = { text, danger, accent -> updatePreview(text, danger, accent) },
                                onMainBoundsChanged = { rect -> reportRegion("main", rect) },
                            )
                        } else {
                            FloatingVoiceOrbContent(
                                config = config,
                                orbSizeDp = cardWidthDp,
                                isVoiceMode = isVoiceMode,
                                voiceContinuousSession = voiceContinuousSession,
                                voiceRecognitionState = voiceRecognitionState,
                                voiceAmplitudeProvider = voiceAmplitudeProvider,
                                touchLocked = touchLocked,
                                keyBgColor = keyBgColor,
                                specialKeyBgColor = specialKeyBgColor,
                                keyTextColor = keyTextColor,
                                accentColor = accentColor,
                                surfaceBorderColor = surfaceBorderColor,
                                opacity = effectiveOpacity,
                                idleDimmed = orbIdleDimmed,
                                onKeyPress = onKeyPress,
                                onVoiceSend = onVoiceSend,
                                onNewline = onNewline,
                                onCommitText = onCommitText,
                                onClearAll = ::triggerClearAll,
                                onVoiceStickyToggle = onVoiceStickyToggle,
                                onVoiceHoldStart = onVoiceHoldStart,
                                onVoiceHoldEnd = onVoiceHoldEnd,
                                onVoiceHoldCancel = onVoiceHoldCancel,
                                onVoiceContinuousToggle = onVoiceContinuousToggle,
                                onToggleTouchLock = { next ->
                                    touchLocked = next
                                    if (next) {
                                        phrasesOpen = false
                                        resizing = false
                                    }
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    showTransientNotice(if (next) "已锁定防误触" else "已解除锁定")
                                },
                                onExpandToBar = {
                                    phrasesOpen = false
                                    resizing = false
                                    FloatingVoicePadPreferences.setStyle(context, isLandscape, FloatingVoicePadStyle.BAR)
                                },
                                onTogglePhrases = {
                                    resizing = false
                                    phrasesOpen = !phrasesOpen
                                },
                                onExitToKeyboard = onExitToKeyboard,
                                onHideKeyboard = onHideKeyboard,
                                onHoldingVoiceChange = { orbHoldingVoice = it },
                                onPreviewState = { text, danger, accent -> updatePreview(text, danger, accent) },
                                onOrbBoundsChanged = { rect -> reportRegion("main", rect) },
                            )
                        }

                        // 自由缩放模式框 + 右下角拖动手柄（语音条与单钮球共用）
                        if (resizing) {
                            val frameShape = if (config.style == FloatingVoicePadStyle.BAR) {
                                RoundedCornerShape((config.barCornerRadiusDp ?: 15f).dp)
                            } else {
                                CircleShape
                            }
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .border(2.dp, accentColor, frameShape),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                                    .onGloballyPositioned { coords ->
                                        val p = coords.positionInWindow()
                                        reportRegion(
                                            "resize_knob",
                                            android.graphics.Rect(
                                                p.x.roundToInt(),
                                                p.y.roundToInt(),
                                                (p.x + coords.size.width).roundToInt(),
                                                (p.y + coords.size.height).roundToInt(),
                                            ),
                                        )
                                    }
                                    .pointerInput(config.style) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val dxDp = dragAmount.x / density.density
                                            val dyDp = dragAmount.y / density.density
                                            if (config.style == FloatingVoicePadStyle.BAR) {
                                                liveBarWidthDp = (liveBarWidthDp + dxDp).coerceIn(
                                                    FloatingVoicePadConfig.MIN_BAR_WIDTH_DP,
                                                    FloatingVoicePadConfig.MAX_BAR_WIDTH_DP,
                                                )
                                                liveBarHeightDp = (liveBarHeightDp + dyDp).coerceIn(
                                                    FloatingVoicePadConfig.MIN_BAR_HEIGHT_DP,
                                                    FloatingVoicePadConfig.MAX_BAR_HEIGHT_DP,
                                                )
                                            } else {
                                                val delta = (dxDp + dyDp) * 0.65f
                                                liveOrbSizeDp = (liveOrbSizeDp + delta).coerceIn(
                                                    FloatingVoicePadConfig.MIN_ORB_SIZE_DP,
                                                    FloatingVoicePadConfig.MAX_ORB_SIZE_DP,
                                                )
                                            }
                                        }
                                    }
                                    .testTag("floating-voice-resize-knob"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenInFull,
                                    contentDescription = "拖动调整大小",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }

                    // 统一正下方外置小拖把（单钮球贴底边松手时已翻到正上方，此处按 handleOnBottom 渲染）
                    if (handleOnBottom) {
                        renderHandle(false)
                    }
                }
            }
        }

        // 自由缩放与透明度控制窗（− / + / 重置 / 完成 + 透明度滑条）：通过 Modifier.layout 在首帧测量后一步到位放置，零闪烁、零位移跳动。
        if (resizing && !phrasesOpen) {
            val gapPx = with(density) { 12.dp.toPx() }
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .layout { measurable, constraints ->
                        val loose = constraints.copy(minWidth = 0, minHeight = 0)
                        val placeable = measurable.measure(loose)
                        val barW = placeable.width.toFloat()
                        val barH = placeable.height.toFloat()
                        val top = if (showOverlayBelow) {
                            (visualBottomY + gapPx).coerceAtMost((hostH - safeBottomPx - barH - edgeMarginPx).coerceAtLeast(safeTopPx + edgeMarginPx))
                        } else {
                            (visualTopY - barH - gapPx).coerceAtLeast(safeTopPx + edgeMarginPx)
                        }
                        val left = (liveX + contentW / 2f - barW / 2f)
                            .coerceIn(edgeMarginPx, (hostW - barW - edgeMarginPx).coerceAtLeast(edgeMarginPx))
                        layout(placeable.width, placeable.height) {
                            placeable.place(left.roundToInt(), top.roundToInt())
                        }
                    }
                    .onGloballyPositioned { coords ->
                        val p = coords.positionInWindow()
                        reportRegion(
                            "resize_bar",
                            android.graphics.Rect(
                                p.x.roundToInt(),
                                p.y.roundToInt(),
                                (p.x + coords.size.width).roundToInt(),
                                (p.y + coords.size.height).roundToInt(),
                            ),
                        )
                    }
                    .width(268.dp)
                    .clip(shape)
                    .background(cardBgColor.copy(alpha = 0.94f))
                    .border(1.dp, accentColor.copy(alpha = 0.60f), shape)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("floating-voice-resize-actions"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(keyBgColor.copy(alpha = 0.78f))
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                if (config.style == FloatingVoicePadStyle.BAR) {
                                    liveBarWidthDp = (liveBarWidthDp - 14f).coerceIn(
                                        FloatingVoicePadConfig.MIN_BAR_WIDTH_DP,
                                        FloatingVoicePadConfig.MAX_BAR_WIDTH_DP,
                                    )
                                    liveBarHeightDp = (liveBarHeightDp - 6f).coerceIn(
                                        FloatingVoicePadConfig.MIN_BAR_HEIGHT_DP,
                                        FloatingVoicePadConfig.MAX_BAR_HEIGHT_DP,
                                    )
                                } else {
                                    liveOrbSizeDp = (liveOrbSizeDp - 10f).coerceIn(
                                        FloatingVoicePadConfig.MIN_ORB_SIZE_DP,
                                        FloatingVoicePadConfig.MAX_ORB_SIZE_DP,
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("−", color = keyTextColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(keyBgColor.copy(alpha = 0.78f))
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                if (config.style == FloatingVoicePadStyle.BAR) {
                                    liveBarWidthDp = (liveBarWidthDp + 14f).coerceIn(
                                        FloatingVoicePadConfig.MIN_BAR_WIDTH_DP,
                                        FloatingVoicePadConfig.MAX_BAR_WIDTH_DP,
                                    )
                                    liveBarHeightDp = (liveBarHeightDp + 6f).coerceIn(
                                        FloatingVoicePadConfig.MIN_BAR_HEIGHT_DP,
                                        FloatingVoicePadConfig.MAX_BAR_HEIGHT_DP,
                                    )
                                } else {
                                    liveOrbSizeDp = (liveOrbSizeDp + 10f).coerceIn(
                                        FloatingVoicePadConfig.MIN_ORB_SIZE_DP,
                                        FloatingVoicePadConfig.MAX_ORB_SIZE_DP,
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", color = keyTextColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    if (config.style == FloatingVoicePadStyle.ORB) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(keyBgColor.copy(alpha = 0.78f))
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    commitResizeAndExit()
                                    onExitToKeyboard()
                                }
                                .testTag("floating-voice-resize-back-to-keyboard")
                                .semantics { contentDescription = "回到主键盘" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Keyboard,
                                contentDescription = "回到主键盘",
                                tint = keyTextColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(keyBgColor.copy(alpha = 0.78f))
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                commitResizeAndExit()
                                onOpenVoiceSettings()
                            }
                            .testTag("floating-voice-resize-open-settings")
                            .semantics { contentDescription = "语音设置" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ToolbarButton.SETTINGS.icon,
                            contentDescription = "语音设置",
                            tint = keyTextColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "重置",
                        color = keyTextColor.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                liveOpacity = FloatingVoicePadConfig.DEFAULT_OPACITY
                                if (config.style == FloatingVoicePadStyle.BAR) {
                                    liveBarWidthDp = FloatingVoicePadConfig.DEFAULT_BAR_WIDTH_DP
                                    liveBarHeightDp = FloatingVoicePadConfig.DEFAULT_BAR_HEIGHT_DP
                                } else {
                                    liveOrbSizeDp = FloatingVoicePadConfig.DEFAULT_ORB_SIZE_DP
                                }
                            }
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                    )
                    Text(
                        text = "完成",
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { commitResizeAndExit() }
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val transparencyPercent = ((1f - liveOpacity) * 100f).roundToInt().coerceIn(0, 65)
                    Text(
                        text = "透明 $transparencyPercent%",
                        color = keyTextColor.copy(alpha = 0.82f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                    Slider(
                        value = (1f - liveOpacity).coerceIn(0f, 1f - FloatingVoicePadConfig.MIN_OPACITY),
                        onValueChange = { t ->
                            liveOpacity = (1f - t).coerceIn(
                                FloatingVoicePadConfig.MIN_OPACITY,
                                FloatingVoicePadConfig.MAX_OPACITY,
                            )
                        },
                        valueRange = 0f..(1f - FloatingVoicePadConfig.MIN_OPACITY),
                        modifier = Modifier.weight(1f).height(26.dp).testTag("floating-voice-opacity-slider"),
                    )
                }
            }
        }

        // 唯一单气泡：手势预览 > 瞬时提示/撤回清空（后者顶掉前者） > 单钮球被动语音状态
        val passiveOrbBanner: VoicePadBanner.Notice? = when {
            config.style != FloatingVoicePadStyle.ORB -> null
            isVoiceMode && showStartingProcessing -> VoicePadBanner.Notice("准备中...")
            showFinishingProcessing -> VoicePadBanner.Notice("识别中...")
            isVoiceMode -> when {
                orbHoldingVoice && config.holdSwipeSendCancel -> VoicePadBanner.Notice(
                    if (config.holdSwipeReverse) "下滑发送 / 上滑取消" else "上滑发送 / 下滑取消",
                )
                orbHoldingVoice && config.releaseAutoSend -> VoicePadBanner.Notice("松手自动发送", accent = true)
                orbHoldingVoice -> VoicePadBanner.Notice("松手结束")
                voiceContinuousSession -> VoicePadBanner.Notice("连续聆听中")
                else -> VoicePadBanner.Notice("正在聆听")
            }
            else -> null
        }
        val activeBanner: VoicePadBanner? = if (phrasesOpen || resizing) {
            null
        } else {
            activePreview ?: transientBanner ?: passiveOrbBanner
        }

        LaunchedEffect(activeBanner is VoicePadBanner.UndoClear) {
            if (activeBanner !is VoicePadBanner.UndoClear) reportRegion("undo", null)
        }

        if (activeBanner != null) {
            val badgeGapPx = with(density) { 10.dp.toPx() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .layout { measurable, constraints ->
                        val loose = constraints.copy(minWidth = 0, minHeight = 0)
                        val placeable = measurable.measure(loose)
                        val badgeW = placeable.width.toFloat()
                        val badgeH = placeable.height.toFloat()
                        val badgeTop = if (showOverlayBelow) {
                            (visualBottomY + badgeGapPx).coerceAtMost((hostH - safeBottomPx - badgeH - edgeMarginPx).coerceAtLeast(safeTopPx + edgeMarginPx))
                        } else {
                            (visualTopY - badgeH - badgeGapPx).coerceAtLeast(safeTopPx + edgeMarginPx)
                        }
                        val pillLeft = (liveX + contentW / 2f - badgeW / 2f).coerceIn(
                            edgeMarginPx,
                            (hostW - badgeW - edgeMarginPx).coerceAtLeast(edgeMarginPx),
                        )
                        layout(placeable.width, placeable.height) {
                            placeable.place(pillLeft.roundToInt(), badgeTop.roundToInt())
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val pillShape = RoundedCornerShape(999.dp)
                when (activeBanner) {
                    is VoicePadBanner.UndoClear -> {
                        Box(
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    val p = coords.positionInWindow()
                                    reportRegion(
                                        "undo",
                                        android.graphics.Rect(
                                            p.x.roundToInt(),
                                            p.y.roundToInt(),
                                            (p.x + coords.size.width).roundToInt(),
                                            (p.y + coords.size.height).roundToInt(),
                                        ),
                                    )
                                }
                                .clip(pillShape)
                                .background(cardBgColor.copy(alpha = 0.56f))
                                .border(0.8.dp, accentColor.copy(alpha = 0.52f), pillShape)
                                .clickable {
                                    transientBanner = null
                                    onKeyPress("undo_clear")
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.5.dp)
                                .testTag("floating-voice-undo-clear"),
                        ) {
                            Text(
                                text = "已清空，点此撤回",
                                color = accentColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                    is VoicePadBanner.Notice -> {
                        val badgeBg = when {
                            activeBanner.danger -> VOICE_PAD_CANCEL_RED.copy(alpha = 0.64f)
                            activeBanner.accent -> accentColor.copy(alpha = 0.60f)
                            else -> cardBgColor.copy(alpha = 0.48f)
                        }
                        val badgeBorder = when {
                            activeBanner.danger -> VOICE_PAD_CANCEL_RED.copy(alpha = 0.78f)
                            activeBanner.accent -> accentColor.copy(alpha = 0.78f)
                            else -> surfaceBorderColor.copy(alpha = 0.40f)
                        }
                        val textFg = when {
                            activeBanner.danger || activeBanner.accent -> Color.White
                            else -> keyTextColor.copy(alpha = 0.92f)
                        }
                        Box(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(badgeBg)
                                .border(0.8.dp, badgeBorder, pillShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = activeBanner.text,
                                color = textFg,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 剪贴板 / 常用语双标签悬浮弹窗（记住上次标签 + 同步剪贴板面板背景与卡片风格）
        if (phrasesOpen) {
            var activeTab by remember(config.lastPopupTab) { mutableIntStateOf(config.lastPopupTab.coerceIn(0, 1)) }
            val clipboardManager = remember(context) { ClipboardManager.getInstance(context) }
            val clipboardItems by clipboardManager.clipboardItems.collectAsState()
            val favoriteStore = remember(context) { ClipboardFavoriteStore.getInstance(context) }
            val favoriteCards by favoriteStore.items.collectAsState()

            val clipboardTexts = remember(clipboardItems) {
                clipboardItems
                    .filter { !it.sensitive && it.text.isNotEmpty() }
                    .map { it.text }
            }
            val favoriteTexts = remember(favoriteCards) {
                favoriteCards.mapNotNull { (it as? ClipboardCard.Text)?.item?.text?.takeIf(String::isNotEmpty) }
            }
            val displayList = if (activeTab == 0) clipboardTexts else favoriteTexts

            val popoverWidthDp = if (config.style == FloatingVoicePadStyle.BAR) {
                cardWidthDp
            } else {
                maxOf(cardWidthDp, 248.dp)
            }
            val popoverW = with(density) { popoverWidthDp.toPx() }
            val popoverMaxH = with(density) { 188.dp.toPx() }
            val gapPx = with(density) { 6.dp.toPx() }
            val popoverLeft = (liveX + contentW / 2f - popoverW / 2f)
                .coerceIn(edgeMarginPx, (hostW - popoverW - edgeMarginPx).coerceAtLeast(edgeMarginPx))
            val popoverTop = if (showOverlayBelow) {
                (visualBottomY + gapPx).coerceAtMost((hostH - safeBottomPx - popoverMaxH - edgeMarginPx).coerceAtLeast(safeTopPx + edgeMarginPx))
            } else {
                (visualTopY - popoverMaxH - gapPx).coerceAtLeast(safeTopPx + edgeMarginPx)
            }
            val popupShape = RoundedCornerShape(15.dp)
            val panelCardBg = MaterialTheme.colorScheme.surfaceContainerLow
            val panelTextColor = MaterialTheme.colorScheme.onSurface
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .absoluteOffset { IntOffset(popoverLeft.roundToInt(), popoverTop.roundToInt()) }
                    .width(popoverWidthDp)
                    .heightIn(min = 84.dp, max = 188.dp)
                    .onGloballyPositioned { coords ->
                        val p = coords.positionInWindow()
                        reportRegion(
                            "phrases",
                            android.graphics.Rect(
                                p.x.roundToInt(),
                                p.y.roundToInt(),
                                (p.x + coords.size.width).roundToInt(),
                                (p.y + coords.size.height).roundToInt(),
                            ),
                        )
                    }
                    .clip(popupShape)
                    .keyboardBackground(
                        background = keyboardBackground,
                        isDark = isDarkTheme,
                        fallbackColor = cardBgColor.copy(alpha = effectiveOpacity.coerceAtLeast(0.88f)),
                        frostedGlass = inputPrefs.frostedGlass,
                        translucentSurface = true,
                    )
                    .border(1.dp, surfaceBorderColor, popupShape)
                    .testTag("floating-voice-phrases-popover"),
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(panelCardBg.copy(alpha = 0.60f))
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            VoicePopupTabPill(
                                title = "剪贴板",
                                selected = activeTab == 0,
                                accentColor = accentColor,
                                textColor = panelTextColor,
                                onClick = {
                                    if (activeTab != 0) {
                                        activeTab = 0
                                        FloatingVoicePadPreferences.update(context) { copy(lastPopupTab = 0) }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("floating-voice-tab-clipboard"),
                            )
                            VoicePopupTabPill(
                                title = "常用语",
                                selected = activeTab == 1,
                                accentColor = accentColor,
                                textColor = panelTextColor,
                                onClick = {
                                    if (activeTab != 1) {
                                        activeTab = 1
                                        FloatingVoicePadPreferences.update(context) { copy(lastPopupTab = 1) }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("floating-voice-tab-favorites"),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable { phrasesOpen = false },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "关闭",
                                tint = panelTextColor.copy(alpha = 0.72f),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    if (displayList.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (activeTab == 0) "暂无剪贴板记录" else "暂无常用语，可在剪贴板长按收藏",
                                color = panelTextColor.copy(alpha = 0.65f),
                                fontSize = 11.5.sp,
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            contentPadding = PaddingValues(bottom = 2.dp),
                        ) {
                            items(displayList) { entryText ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(panelCardBg.copy(alpha = 0.88f))
                                        .clickable {
                                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                            onCommitText(entryText)
                                            phrasesOpen = false
                                        }
                                        .padding(horizontal = 9.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = clipboardPreviewText(entryText),
                                        color = panelTextColor,
                                        fontSize = 12.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoicePopupTabPill(
    title: String,
    selected: Boolean,
    accentColor: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) accentColor.copy(alpha = 0.18f) else Color.Transparent
    val fg = if (selected) accentColor else textColor.copy(alpha = 0.70f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun FloatingVoiceBarContent(
    config: FloatingVoicePadConfig,
    barWidthDp: Dp,
    barHeightDp: Dp,
    isVoiceMode: Boolean,
    voiceContinuousSession: Boolean,
    voiceRecognitionState: RecognitionState,
    showStartingProcessing: Boolean,
    showFinishingProcessing: Boolean,
    voiceAmplitudeProvider: () -> Float,
    enterKeyText: String,
    isDarkTheme: Boolean,
    keyboardBackground: BackgroundConfig?,
    cardBgColor: Color,
    keyBgColor: Color,
    specialKeyBgColor: Color,
    enterKeyBgColor: Color,
    keyTextColor: Color,
    specialKeyTextColor: Color,
    accentColor: Color,
    surfaceBorderColor: Color,
    opacity: Float,
    frostedGlass: com.kingzcheung.xime.settings.FrostedGlassConfig,
    phrasesOpen: Boolean,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: (String) -> Unit,
    onKeyPressRelease: (String) -> Unit,
    onVoiceSend: () -> Unit,
    onNewline: () -> Unit,
    onCommitText: (String) -> Unit,
    onClearAll: () -> Unit,
    onVoiceStickyToggle: () -> Unit,
    onVoiceHoldStart: () -> Unit,
    onVoiceHoldEnd: (autoSend: Boolean) -> Unit,
    onVoiceHoldCancel: () -> Unit,
    onVoiceContinuousToggle: () -> Unit,
    onTogglePhrases: () -> Unit,
    onSwitchToOrb: () -> Unit,
    onExitToKeyboard: () -> Unit,
    onHideKeyboard: () -> Unit,
    onPreviewState: (text: String?, danger: Boolean, accent: Boolean) -> Unit,
    onMainBoundsChanged: (android.graphics.Rect) -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val customStyle = LocalKeyCustomStyleConfig.current
    val customStyleDark = LocalKeyCustomStyleDark.current
    val globalKeyCorner = LocalKeyCornerRadius.current

    // 语音条独立外观与皮肤（为空项自动继承主键盘皮肤与全局圆角）
    val cardSkin = config.barCardSkin
    val delCustom = config.barDeleteSkin
    val micCustom = config.barMicSkin
    val sendCustom = config.barSendSkin

    val barCardImage = rememberStudioSkinImage(cardSkin.imageFile, StudioSkinImageBucket.BACKGROUND)
    val barCardAnimated = rememberStudioAnimatedSkin(barCardImage)
    val topBarFg = cardSkin.fgArgb?.let(::Color) ?: keyTextColor

    val micCornerRadius = config.barKeyCornerRadiusDp?.dp
        ?: if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius("space", globalKeyCorner)
    val enterCornerRadius = config.barKeyCornerRadiusDp?.dp
        ?: if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius("enter", globalKeyCorner)
    val deleteOverrideCorner = config.barKeyCornerRadiusDp?.dp ?: globalKeyCorner

    // 删除键：语音条独立删除皮肤优先，留空自动继承主键盘删除键
    val fnColors = LocalFunctionKeyColors.current
    val deleteBg = delCustom.bgArgb?.let(::Color) ?: (fnColors?.background ?: specialKeyBgColor)
    val deleteFg = delCustom.fgArgb?.let(::Color) ?: (fnColors?.foreground ?: specialKeyTextColor)
    val deleteEffectiveStyle = remember(customStyle, customStyleDark, delCustom, config.barKeyCornerRadiusDp, opacity) {
        resolveVoiceBarDeleteStyle(
            customStyle = customStyle,
            isDark = customStyleDark,
            delCustom = delCustom,
            barKeyCornerRadiusDp = config.barKeyCornerRadiusDp,
            opacity = opacity,
        )
    }

    // 语音键独立皮肤
    val micBaseBg = micCustom.bgArgb?.let(::Color) ?: keyBgColor
    val micBaseFg = micCustom.fgArgb?.let(::Color) ?: keyTextColor
    val micSkinImage = rememberStudioSkinImage(micCustom.imageFile, StudioSkinImageBucket.KEY)

    // 发送键：语音条独立发送皮肤优先，留空严格同步回车键主题色与单键自定义皮肤
    val enterColors = LocalEnterKeyColors.current
    val enterBaseBg = enterColors?.background ?: enterKeyBgColor
    val enterBaseFg = enterColors?.foreground ?: specialKeyTextColor
    val enterSkin = customStyle.resolveSkinColors("enter", customStyleDark, enterBaseBg, enterBaseFg, isFunctionKey = true)
    val enterEffectiveBg = sendCustom.bgArgb?.let(::Color) ?: (enterSkin?.first ?: enterBaseBg)
    val enterEffectiveFg = sendCustom.fgArgb?.let(::Color) ?: (enterSkin?.second ?: enterBaseFg)
    val enterSkinImage = rememberStudioSkinImage(
        sendCustom.imageFile ?: customStyle.resolveKeyImageFile("enter", customStyleDark),
        StudioSkinImageBucket.KEY,
    )
    val enterSkinImageAlpha = if (sendCustom.imageFile != null) sendCustom.imageAlpha else customStyle.resolveKeyImageAlpha("enter", customStyleDark)
    val enterSkinCrop = if (sendCustom.imageFile != null) sendCustom.imageCrop else customStyle.resolveKeyImageCrop("enter", customStyleDark)

    var voicePressed by remember { mutableStateOf(false) }
    var voiceHolding by remember { mutableStateOf(false) }
    var holdOutcome by remember { mutableStateOf(VoiceHoldSwipeOutcome.NONE) }
    var stopPending by remember { mutableStateOf(false) }
    LaunchedEffect(isVoiceMode) {
        if (!isVoiceMode) stopPending = false
    }
    val voiceActiveUi = isVoiceMode && !stopPending
    val cancelRadiusPx = with(density) { VOICE_PAD_CANCEL_RADIUS_DP.toPx() }
    val holdSwipeThresholdPx = with(density) { VOICE_PAD_HOLD_SWIPE_THRESHOLD_DP.toPx() }

    val currentConfig by rememberUpdatedState(config)
    val currentIsVoiceMode by rememberUpdatedState(isVoiceMode)
    val currentOnVoiceStickyToggle by rememberUpdatedState(onVoiceStickyToggle)
    val currentOnVoiceHoldStart by rememberUpdatedState(onVoiceHoldStart)
    val currentOnVoiceHoldEnd by rememberUpdatedState(onVoiceHoldEnd)
    val currentOnVoiceHoldCancel by rememberUpdatedState(onVoiceHoldCancel)
    val currentOnPreviewState by rememberUpdatedState(onPreviewState)

    val cancelArmed = holdOutcome == VoiceHoldSwipeOutcome.CANCEL
    val sendArmed = holdOutcome == VoiceHoldSwipeOutcome.SEND

    val voiceBtnColor by animateColorAsState(
        targetValue = when {
            cancelArmed -> VOICE_PAD_CANCEL_RED
            sendArmed -> accentColor
            voiceActiveUi || voiceHolding -> accentColor.copy(alpha = 0.20f)
            voicePressed -> customSkinStateFill(base = micBaseBg, ink = micBaseFg, isPressed = true)
            else -> micBaseBg
        },
        animationSpec = tween(VOICE_PAD_CANCEL_ANIM_MS),
        label = "voiceBarBtnColor",
    )
    val voiceBtnContentColor by animateColorAsState(
        targetValue = when {
            cancelArmed || sendArmed -> Color.White
            voiceActiveUi || voiceHolding -> accentColor
            else -> micBaseFg
        },
        animationSpec = tween(VOICE_PAD_CANCEL_ANIM_MS),
        label = "voiceBarBtnTextColor",
    )

    val barShape = RoundedCornerShape((config.barCornerRadiusDp ?: 15f).dp)
    val sideKeyWidth = (barWidthDp * 0.225f).coerceIn(48.dp, 68.dp)
    // 上排工具栏与下排按键按比例同步缩放（不再写死固定高度）
    val topBarHeightDp = (barHeightDp * 0.40f).coerceIn(38.dp, 64.dp)
    val topBarBtnDp = (topBarHeightDp * 0.86f).coerceIn(32.dp, 50.dp)
    val topBarIconDp = (topBarHeightDp * 0.48f).coerceIn(18.dp, 28.dp)

    val customCardBgColor = cardSkin.bgArgb?.let(::Color)
    val cardBackgroundModifier = if (customCardBgColor != null || barCardImage != null) {
        val fillBase = customCardBgColor ?: cardBgColor
        Modifier
            .background(fillBase)
            .drawBehind {
                if (barCardImage != null) {
                    val imgAlpha = cardSkin.imageAlpha.coerceIn(0f, 1f)
                    val srcW = (barCardAnimated?.width ?: barCardImage.width).toFloat().coerceAtLeast(1f)
                    val srcH = (barCardAnimated?.height ?: barCardImage.height).toFloat().coerceAtLeast(1f)
                    val crop = cardSkin.imageCrop ?: StudioImageCropTransform.DEFAULT
                    val b = crop.computeDrawBounds(srcW, srcH, size.width, size.height)
                    val dstOffset = IntOffset(b.left.roundToInt(), b.top.roundToInt())
                    val dstSize = IntSize(b.width.roundToInt().coerceAtLeast(1), b.height.roundToInt().coerceAtLeast(1))
                    if (barCardAnimated != null) {
                        drawStudioAnimatedSkin(barCardAnimated, dstOffset, dstSize, imgAlpha)
                    } else {
                        drawImage(image = barCardImage, dstOffset = dstOffset, dstSize = dstSize, alpha = imgAlpha)
                    }
                }
            }
    } else {
        Modifier.keyboardBackground(
            background = keyboardBackground,
            isDark = isDarkTheme,
            fallbackColor = cardBgColor,
            frostedGlass = frostedGlass,
            translucentSurface = true,
        )
    }

    Box(
        modifier = Modifier
            .width(barWidthDp)
            .height(barHeightDp)
            .clip(barShape)
            .border(1.dp, surfaceBorderColor, barShape)
            .onGloballyPositioned { coords ->
                val p = coords.positionInWindow()
                onMainBoundsChanged(
                    android.graphics.Rect(
                        p.x.roundToInt(),
                        p.y.roundToInt(),
                        (p.x + coords.size.width).roundToInt(),
                        (p.y + coords.size.height).roundToInt(),
                    ),
                )
            },
    ) {
        // 卡片背景独立走 graphicsLayer alpha，确保主键盘配了背景图/渐变/毛玻璃时也能随语音窗透明度实时变化
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = opacity.coerceIn(0f, 1f)
                    compositingStrategy = if (opacity < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                }
                .then(cardBackgroundModifier),
        )
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶栏（按整窗高度同步缩放，去掉多余缩放按钮，仅保留 4 个宽松图标）：左侧状态字 + 右侧 4 图标
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topBarHeightDp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val headerText = when {
                    cancelArmed -> "松手取消"
                    sendArmed -> "松手发送"
                    voiceActiveUi && showStartingProcessing -> "准备中..."
                    showFinishingProcessing -> "识别中..."
                    voiceContinuousSession && (voiceActiveUi || voiceHolding) -> "连续语音"
                    voiceActiveUi || voiceHolding -> "聆听中"
                    voiceContinuousSession -> "连续语音"
                    config.holdSwipeSendCancel -> if (config.holdSwipeReverse) "下滑发" else "上滑发"
                    config.releaseAutoSend -> "自动发"
                    else -> "语音键盘"
                }
                Text(
                    text = headerText,
                    color = when {
                        cancelArmed -> VOICE_PAD_CANCEL_RED
                        sendArmed || voiceActiveUi || voiceHolding || voiceContinuousSession -> accentColor
                        else -> topBarFg.copy(alpha = 0.78f)
                    },
                    fontSize = (topBarHeightDp.value * 0.27f).coerceIn(11f, 15f).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                VoiceBarIconAction(
                    icon = Icons.AutoMirrored.Outlined.Assignment,
                    description = "剪贴板与常用语",
                    tint = if (phrasesOpen) accentColor else topBarFg.copy(alpha = 0.82f),
                    buttonSize = topBarBtnDp,
                    iconSize = topBarIconDp,
                    onClick = onTogglePhrases,
                )
                VoiceBarIconAction(
                    icon = VoiceOrbSwitchIcon,
                    description = "切换单钮球",
                    tint = topBarFg.copy(alpha = 0.82f),
                    buttonSize = topBarBtnDp,
                    iconSize = topBarIconDp,
                    onClick = onSwitchToOrb,
                )
                VoiceBarIconAction(
                    icon = Icons.Outlined.Keyboard,
                    description = "切回完整键盘",
                    tint = topBarFg.copy(alpha = 0.82f),
                    buttonSize = topBarBtnDp,
                    iconSize = topBarIconDp,
                    onClick = onExitToKeyboard,
                )
                VoiceBarIconAction(
                    icon = Icons.Outlined.KeyboardArrowDown,
                    description = "收起键盘",
                    tint = topBarFg.copy(alpha = 0.82f),
                    buttonSize = topBarBtnDp,
                    iconSize = topBarIconDp,
                    onClick = onHideKeyboard,
                )
            }

            // 下排按键区：语音键在左，删除键放发送键左边（[语音] [删除] [发送]），三键严格等高
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 语音键：支持独立贴图/动图/配色与圆角，以及短按开关、按住说话上下滑分流
                val micShape = RoundedCornerShape(micCornerRadius)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(micShape)
                        .background(voiceBtnColor.copy(alpha = (voiceBtnColor.alpha * opacity).coerceIn(0f, 1f)))
                        .drawKeyCapSkinImage(
                            unifiedOverlayImage = null,
                            unifiedOverlayAlpha = 1f,
                            singleKeyImage = if (!cancelArmed && !sendArmed) micSkinImage else null,
                            singleKeyAlpha = micCustom.imageAlpha * opacity,
                            singleKeyCrop = micCustom.imageCrop,
                        )
                        .border(
                            width = if (voiceActiveUi || voiceHolding) 1.dp else 0.dp,
                            color = when {
                                cancelArmed -> VOICE_PAD_CANCEL_RED
                                voiceActiveUi || voiceHolding -> accentColor.copy(alpha = 0.55f)
                                else -> Color.Transparent
                            },
                            shape = micShape,
                        )
                        .pointerInput(cancelRadiusPx, holdSwipeThresholdPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downPos = down.position
                                val activeAtDown = currentIsVoiceMode
                                var holding = false
                                var outcome = VoiceHoldSwipeOutcome.NONE
                                var ended = false
                                voicePressed = true
                                val holdJob: Job? = if (activeAtDown) null else scope.launch {
                                    delay(VOICE_PAD_HOLD_TRIGGER_MS)
                                    if (!ended) {
                                        stopPending = false
                                        holding = true
                                        voiceHolding = true
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                        currentOnVoiceHoldStart()
                                        if (currentConfig.holdSwipeSendCancel) {
                                            val hint = if (currentConfig.holdSwipeReverse) "下滑发送 / 上滑取消" else "上滑发送 / 下滑取消"
                                            currentOnPreviewState(hint, false, false)
                                        }
                                    }
                                }
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val dx = change.position.x - downPos.x
                                        val dy = change.position.y - downPos.y
                                        if (!change.pressed) {
                                            ended = true
                                            holdJob?.cancel()
                                            when {
                                                activeAtDown -> {
                                                    stopPending = true
                                                    if (outcome == VoiceHoldSwipeOutcome.CANCEL) {
                                                        currentOnVoiceHoldCancel()
                                                    } else if (outcome == VoiceHoldSwipeOutcome.SEND) {
                                                        currentOnVoiceHoldEnd(true)
                                                    } else {
                                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                        currentOnVoiceStickyToggle()
                                                    }
                                                }
                                                holding -> {
                                                    stopPending = true
                                                    when (outcome) {
                                                        VoiceHoldSwipeOutcome.CANCEL -> currentOnVoiceHoldCancel()
                                                        VoiceHoldSwipeOutcome.SEND -> currentOnVoiceHoldEnd(true)
                                                        VoiceHoldSwipeOutcome.NONE -> {
                                                            val autoSend = !currentConfig.holdSwipeSendCancel && currentConfig.releaseAutoSend
                                                            currentOnVoiceHoldEnd(autoSend)
                                                        }
                                                    }
                                                }
                                                else -> {
                                                    stopPending = false
                                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                    currentOnVoiceStickyToggle()
                                                }
                                            }
                                            break
                                        }
                                        if (holding || activeAtDown) {
                                            change.consume()
                                            val nextOutcome = if (currentConfig.holdSwipeSendCancel) {
                                                classifyVoiceHoldSwipe(dx, dy, holdSwipeThresholdPx, currentConfig.holdSwipeReverse)
                                            } else {
                                                if (isVoicePadCancelArmed(dx, dy, cancelRadiusPx)) VoiceHoldSwipeOutcome.CANCEL
                                                else VoiceHoldSwipeOutcome.NONE
                                            }
                                            if (nextOutcome != outcome) {
                                                outcome = nextOutcome
                                                holdOutcome = nextOutcome
                                                if (nextOutcome != VoiceHoldSwipeOutcome.NONE) {
                                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                }
                                                when (nextOutcome) {
                                                    VoiceHoldSwipeOutcome.CANCEL -> currentOnPreviewState("松手取消", true, false)
                                                    VoiceHoldSwipeOutcome.SEND -> currentOnPreviewState("松手发送", false, true)
                                                    VoiceHoldSwipeOutcome.NONE -> {
                                                        val hint = if (holding && currentConfig.holdSwipeSendCancel) {
                                                            if (currentConfig.holdSwipeReverse) "下滑发送 / 上滑取消" else "上滑发送 / 下滑取消"
                                                        } else null
                                                        currentOnPreviewState(hint, false, false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    ended = true
                                    holdJob?.cancel()
                                    voicePressed = false
                                    voiceHolding = false
                                    holdOutcome = VoiceHoldSwipeOutcome.NONE
                                    currentOnPreviewState(null, false, false)
                                }
                            }
                        }
                        .testTag("floating-voice-bar-mic")
                        .semantics { contentDescription = "按住说话" },
                    contentAlignment = Alignment.Center,
                ) {
                    val barHaloAlpha by animateFloatAsState(
                        targetValue = if (voiceActiveUi && !cancelArmed && !sendArmed) 1f else 0f,
                        animationSpec = tween(VOICE_PAD_CANCEL_ANIM_MS),
                        label = "voiceBarHaloAlpha",
                    )
                    val barVoiceLevel by animateFloatAsState(
                        targetValue = if (voiceActiveUi && !cancelArmed && !sendArmed && voiceRecognitionState == RecognitionState.LISTENING) {
                            microphoneLevel(voiceAmplitudeProvider())
                        } else {
                            0f
                        },
                        animationSpec = tween(100),
                        label = "voiceBarMicLevel",
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .drawBehind {
                                    if (barHaloAlpha > 0.01f) {
                                        val haloRadius = 8.dp.toPx() + 6.5.dp.toPx() * barVoiceLevel
                                        drawCircle(
                                            color = accentColor.copy(alpha = ((0.18f + 0.34f * barVoiceLevel) * barHaloAlpha).coerceIn(0f, 1f)),
                                            radius = haloRadius,
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = when {
                                    cancelArmed -> Icons.Default.Close
                                    sendArmed -> Icons.AutoMirrored.Filled.Send
                                    else -> Icons.Default.Mic
                                },
                                contentDescription = null,
                                tint = voiceBtnContentColor,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        val micLabel = when {
                            cancelArmed -> "松手取消"
                            sendArmed -> "松手发送"
                            voiceHolding && config.holdSwipeSendCancel -> "松手上屏"
                            voiceHolding && config.releaseAutoSend -> "松手发送"
                            voiceHolding -> "松手结束"
                            voiceActiveUi && showStartingProcessing -> "准备中..."
                            voiceActiveUi -> "点按结束"
                            else -> "按住说话"
                        }
                        Text(
                            text = micLabel,
                            color = voiceBtnContentColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }

                // 删除键：置于发送键左侧，visualPadding = 0.dp 与语音键、发送键严格等高
                CompositionLocalProvider(
                    LocalKeyCustomStyleConfig provides deleteEffectiveStyle,
                    LocalKeyCornerRadius provides deleteOverrideCorner,
                ) {
                    SwipeableIconKeyButton(
                        icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                        onClick = { onKeyPress("delete") },
                        backgroundColor = deleteBg.copy(alpha = (deleteBg.alpha * opacity).coerceIn(0f, 1f)),
                        iconColor = deleteFg,
                        modifier = Modifier
                            .width(sideKeyWidth)
                            .fillMaxHeight()
                            .testTag("floating-voice-bar-delete")
                            .semantics { contentDescription = "删除" },
                        swipeText = "清空",
                        onSwipe = { onKeyPress("clear_composition") },
                        onLongClick = { onKeyPress("delete") },
                        onPress = { onKeyPressDown("delete") },
                        onRelease = { onKeyPressRelease("delete") },
                        followSymbolSwipeDirection = true,
                        upFeedback = KeyFlickFeedback.DELETE,
                        swipeUpLabel = "上滑清空",
                        downFeedback = KeyFlickFeedback.UNDO,
                        swipeDownLabel = "下滑撤回",
                        onSwipeUp = { onClearAll() },
                        onSwipeDown = { onKeyPress("undo_clear") },
                        distanceDelete = true,
                        shadowEnabled = false,
                        visualPadding = PaddingValues(0.dp),
                    )
                }

                // 发送/换行键：严格同步回车键主题色、单键自定义皮肤、按压视觉反馈、主键盘长按换行逻辑与上下滑自定义动作
                val enterShape = RoundedCornerShape(enterCornerRadius)
                var enterPressed by remember { mutableStateOf(false) }
                val enterPressScale by animateFloatAsState(
                    targetValue = if (enterPressed) 0.95f else 1f,
                    animationSpec = tween(60),
                    label = "voiceBarEnterScale",
                )
                val enterStateBg = customSkinStateFill(
                    base = enterEffectiveBg,
                    ink = enterEffectiveFg,
                    isPressed = enterPressed,
                )
                val currentEnterKeyText by rememberUpdatedState(enterKeyText)
                val currentVoiceContinuousSession by rememberUpdatedState(voiceContinuousSession)
                val currentOnVoiceSendBar by rememberUpdatedState(onVoiceSend)
                val currentOnNewlineBar by rememberUpdatedState(onNewline)
                val currentOnCommitTextBar by rememberUpdatedState(onCommitText)
                val currentOnClearAllBar by rememberUpdatedState(onClearAll)
                val currentOnVoiceContinuousToggleBar by rememberUpdatedState(onVoiceContinuousToggle)
                val currentOnKeyPressBar by rememberUpdatedState(onKeyPress)
                val currentOnKeyPressDownBar by rememberUpdatedState(onKeyPressDown)
                val currentOnKeyPressReleaseBar by rememberUpdatedState(onKeyPressRelease)
                val enterSwipeTriggerPx = with(density) { VOICE_ORB_SWIPE_TRIGGER_DP.toPx() }
                fun executeBarEnterAction(trigger: FloatingVoiceBarEnterTrigger) {
                    val action = currentConfig.barEnterAction(trigger)
                    val custom = currentConfig.barEnterCustomText(trigger)
                    when (action) {
                        FloatingVoiceBarEnterAction.NONE -> Unit
                        FloatingVoiceBarEnterAction.ENTER -> currentOnKeyPressBar("enter")
                        FloatingVoiceBarEnterAction.FORCE_SEND -> currentOnVoiceSendBar()
                        FloatingVoiceBarEnterAction.NEWLINE -> currentOnNewlineBar()
                        FloatingVoiceBarEnterAction.SPACE -> currentOnCommitTextBar(" ")
                        FloatingVoiceBarEnterAction.CLEAR_ALL -> currentOnClearAllBar()
                        FloatingVoiceBarEnterAction.UNDO_CLEAR -> currentOnKeyPressBar("undo_clear")
                        FloatingVoiceBarEnterAction.LOCK_VOICE -> currentOnVoiceContinuousToggleBar()
                        FloatingVoiceBarEnterAction.CUSTOM_TEXT -> {
                            if (custom.isNotEmpty()) currentOnCommitTextBar(custom)
                        }
                    }
                }
                fun barEnterPreviewLabel(trigger: FloatingVoiceBarEnterTrigger): String? {
                    val action = currentConfig.barEnterAction(trigger)
                    return when (action) {
                        FloatingVoiceBarEnterAction.NONE -> null
                        FloatingVoiceBarEnterAction.LOCK_VOICE ->
                            if (currentVoiceContinuousSession) "结束连续语音" else "连续语音锁定"
                        FloatingVoiceBarEnterAction.CUSTOM_TEXT ->
                            FloatingVoicePadConfig.formatCustomTextPreview(currentConfig.barEnterCustomText(trigger), maxChars = 8, emptyFallback = "未设内容")
                        else -> action.shortLabel
                    }
                }
                fun barEnterMicroHint(trigger: FloatingVoiceBarEnterTrigger): String {
                    val action = config.barEnterAction(trigger)
                    return when (action) {
                        FloatingVoiceBarEnterAction.NONE -> ""
                        FloatingVoiceBarEnterAction.CUSTOM_TEXT ->
                            FloatingVoicePadConfig.formatCustomTextMicroHint(config.barEnterCustomText(trigger), maxChars = 2, emptyFallback = action.microHint)
                        else -> action.microHint
                    }
                }
                val enterMainLabel = when (config.barEnterTapAction) {
                    FloatingVoiceBarEnterAction.ENTER, FloatingVoiceBarEnterAction.NONE -> enterKeyText.ifBlank { "回车" }
                    FloatingVoiceBarEnterAction.FORCE_SEND -> "发送"
                    FloatingVoiceBarEnterAction.NEWLINE -> "换行"
                    FloatingVoiceBarEnterAction.SPACE -> "空格"
                    FloatingVoiceBarEnterAction.CLEAR_ALL -> "清空"
                    FloatingVoiceBarEnterAction.UNDO_CLEAR -> "撤回"
                    FloatingVoiceBarEnterAction.LOCK_VOICE -> if (voiceContinuousSession) "解麦" else "锁麦"
                    FloatingVoiceBarEnterAction.CUSTOM_TEXT ->
                        FloatingVoicePadConfig.formatCustomTextPreview(config.barEnterTapCustomText, maxChars = 4, emptyFallback = "自定义")
                }
                val enterUpHint = barEnterMicroHint(FloatingVoiceBarEnterTrigger.SWIPE_UP)
                val enterDownHint = barEnterMicroHint(FloatingVoiceBarEnterTrigger.SWIPE_DOWN)
                Box(
                    modifier = Modifier
                        .width(sideKeyWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = enterPressScale
                            scaleY = enterPressScale
                        }
                        .clip(enterShape)
                        .background(enterStateBg.copy(alpha = (enterStateBg.alpha * opacity).coerceIn(0f, 1f)))
                        .drawKeyCapSkinImage(
                            unifiedOverlayImage = null,
                            unifiedOverlayAlpha = 1f,
                            singleKeyImage = enterSkinImage,
                            singleKeyAlpha = enterSkinImageAlpha * opacity,
                            singleKeyCrop = enterSkinCrop,
                        )
                        .drawBehind {
                            if (enterPressed && enterSkinImage != null) {
                                drawRect(Color.Black.copy(alpha = 0.16f))
                            }
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downPos = down.position
                                var activeTrigger: FloatingVoiceBarEnterTrigger = FloatingVoiceBarEnterTrigger.TAP
                                var longPressConsumed = false
                                var ended = false
                                enterPressed = true
                                // 严格复用服务层 FeedbackManager 按键反馈（与主键盘回车键及语音条删除键同款），按下震一次、不叠加系统二次震动。
                                currentOnKeyPressDownBar("enter")
                                // 同步主键盘回车发送长按换行逻辑：当点按动作是发送/回车且键面为「发送」时，长按执行 Shift+回车换行。
                                val tapIsSendOrEnter = currentConfig.barEnterTapAction == FloatingVoiceBarEnterAction.ENTER ||
                                    currentConfig.barEnterTapAction == FloatingVoiceBarEnterAction.FORCE_SEND ||
                                    currentConfig.barEnterTapAction == FloatingVoiceBarEnterAction.NONE
                                val longPressNewline = if (tapIsSendOrEnter) {
                                    enterLongPressNewline(
                                        if (currentConfig.barEnterTapAction == FloatingVoiceBarEnterAction.FORCE_SEND) "发送" else currentEnterKeyText,
                                        currentOnNewlineBar,
                                    )
                                } else {
                                    null
                                }
                                val longPressJob: Job? = longPressNewline?.let { doNewline ->
                                    scope.launch {
                                        delay(viewConfiguration.longPressTimeoutMillis)
                                        if (!ended && activeTrigger == FloatingVoiceBarEnterTrigger.TAP) {
                                            longPressConsumed = true
                                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                            doNewline()
                                            currentOnPreviewState("换行", false, false)
                                        }
                                    }
                                }
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val dy = change.position.y - downPos.y
                                        if (!change.pressed) {
                                            ended = true
                                            longPressJob?.cancel()
                                            if (!longPressConsumed && (activeTrigger == FloatingVoiceBarEnterTrigger.TAP ||
                                                    currentConfig.barEnterAction(activeTrigger) != FloatingVoiceBarEnterAction.NONE)
                                            ) {
                                                executeBarEnterAction(activeTrigger)
                                            }
                                            break
                                        }
                                        if (longPressConsumed) {
                                            change.consume()
                                            continue
                                        }
                                        val nextTrigger = when {
                                            dy <= -enterSwipeTriggerPx &&
                                                currentConfig.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_UP) != FloatingVoiceBarEnterAction.NONE ->
                                                FloatingVoiceBarEnterTrigger.SWIPE_UP
                                            dy >= enterSwipeTriggerPx &&
                                                currentConfig.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_DOWN) != FloatingVoiceBarEnterAction.NONE ->
                                                FloatingVoiceBarEnterTrigger.SWIPE_DOWN
                                            else -> FloatingVoiceBarEnterTrigger.TAP
                                        }
                                        if (nextTrigger != activeTrigger) {
                                            activeTrigger = nextTrigger
                                            if (nextTrigger != FloatingVoiceBarEnterTrigger.TAP) {
                                                longPressJob?.cancel()
                                                change.consume()
                                                val action = currentConfig.barEnterAction(nextTrigger)
                                                currentOnPreviewState(
                                                    barEnterPreviewLabel(nextTrigger),
                                                    action == FloatingVoiceBarEnterAction.CLEAR_ALL,
                                                    false,
                                                )
                                            } else {
                                                currentOnPreviewState(null, false, false)
                                            }
                                        } else if (activeTrigger != FloatingVoiceBarEnterTrigger.TAP) {
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    ended = true
                                    longPressJob?.cancel()
                                    enterPressed = false
                                    currentOnKeyPressReleaseBar("enter")
                                    currentOnPreviewState(null, false, false)
                                }
                            }
                        }
                        .testTag("floating-voice-bar-send")
                        .semantics { contentDescription = enterMainLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    if (enterUpHint.isNotEmpty()) {
                        Text(
                            text = enterUpHint,
                            color = enterEffectiveFg.copy(alpha = 0.62f),
                            fontSize = 8.5.sp,
                            lineHeight = 9.5.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 2.dp),
                        )
                    }
                    Text(
                        text = enterMainLabel,
                        color = enterEffectiveFg,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (enterDownHint.isNotEmpty()) {
                        Text(
                            text = enterDownHint,
                            color = enterEffectiveFg.copy(alpha = 0.62f),
                            fontSize = 8.5.sp,
                            lineHeight = 9.5.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingVoiceOrbContent(
    config: FloatingVoicePadConfig,
    orbSizeDp: Dp,
    isVoiceMode: Boolean,
    voiceContinuousSession: Boolean,
    voiceRecognitionState: RecognitionState,
    voiceAmplitudeProvider: () -> Float,
    touchLocked: Boolean,
    keyBgColor: Color,
    specialKeyBgColor: Color,
    keyTextColor: Color,
    accentColor: Color,
    surfaceBorderColor: Color,
    opacity: Float,
    idleDimmed: Boolean = false,
    onKeyPress: (String) -> Unit,
    onVoiceSend: () -> Unit,
    onNewline: () -> Unit,
    onCommitText: (String) -> Unit,
    onClearAll: () -> Unit,
    onVoiceStickyToggle: () -> Unit,
    onVoiceHoldStart: () -> Unit,
    onVoiceHoldEnd: (autoSend: Boolean) -> Unit,
    onVoiceHoldCancel: () -> Unit,
    onVoiceContinuousToggle: () -> Unit,
    onToggleTouchLock: (Boolean) -> Unit,
    onExpandToBar: () -> Unit,
    onTogglePhrases: () -> Unit,
    onExitToKeyboard: () -> Unit,
    onHideKeyboard: () -> Unit,
    onHoldingVoiceChange: (Boolean) -> Unit,
    onPreviewState: (text: String?, danger: Boolean, accent: Boolean) -> Unit,
    onOrbBoundsChanged: (android.graphics.Rect) -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val deleteDragFactory by rememberUpdatedState(LocalDeleteDrag.current)

    var voiceHolding by remember { mutableStateOf(false) }
    var holdOutcome by remember { mutableStateOf(VoiceHoldSwipeOutcome.NONE) }
    val cancelRadiusPx = with(density) { VOICE_PAD_CANCEL_RADIUS_DP.toPx() }
    val holdSwipeThresholdPx = with(density) { VOICE_PAD_HOLD_SWIPE_THRESHOLD_DP.toPx() }
    val swipeTriggerPx = with(density) { VOICE_ORB_SWIPE_TRIGGER_DP.toPx() }
    val deleteStepPx = with(density) { VOICE_ORB_DELETE_STEP_DP.toPx() }

    val currentConfig by rememberUpdatedState(config)
    val currentIsVoiceMode by rememberUpdatedState(isVoiceMode)
    val currentTouchLocked by rememberUpdatedState(touchLocked)
    val currentOnKeyPress by rememberUpdatedState(onKeyPress)
    val currentOnVoiceSend by rememberUpdatedState(onVoiceSend)
    val currentOnNewline by rememberUpdatedState(onNewline)
    val currentOnCommitText by rememberUpdatedState(onCommitText)
    val currentOnClearAll by rememberUpdatedState(onClearAll)
    val currentOnVoiceStickyToggle by rememberUpdatedState(onVoiceStickyToggle)
    val currentOnVoiceHoldStart by rememberUpdatedState(onVoiceHoldStart)
    val currentOnVoiceHoldEnd by rememberUpdatedState(onVoiceHoldEnd)
    val currentOnVoiceHoldCancel by rememberUpdatedState(onVoiceHoldCancel)
    val currentOnVoiceContinuousToggle by rememberUpdatedState(onVoiceContinuousToggle)
    val currentOnToggleTouchLock by rememberUpdatedState(onToggleTouchLock)
    val currentOnExpandToBar by rememberUpdatedState(onExpandToBar)
    val currentOnTogglePhrases by rememberUpdatedState(onTogglePhrases)
    val currentOnExitToKeyboard by rememberUpdatedState(onExitToKeyboard)
    val currentOnHideKeyboard by rememberUpdatedState(onHideKeyboard)
    val currentOnHoldingVoiceChange by rememberUpdatedState(onHoldingVoiceChange)
    val currentOnPreviewState by rememberUpdatedState(onPreviewState)

    // 单钮球自定义皮肤（支持静态透明 PNG 与 GIF/WebP 动图，以及独立配色）
    val orbSkinImage = rememberStudioSkinImage(config.orbSkinImageFile, StudioSkinImageBucket.KEY)
    val orbSkinAnimated = rememberStudioAnimatedSkin(orbSkinImage)
    val customBgColor = config.orbSkinBgArgb?.let(::Color)
    val customFgColor = config.orbSkinFgArgb?.let(::Color)

    fun executeOrbAction(dir: FloatingVoiceOrbDirection, action: FloatingVoiceOrbAction) {
        when (action) {
            FloatingVoiceOrbAction.NONE -> Unit
            FloatingVoiceOrbAction.DELETE -> currentOnKeyPress("delete")
            FloatingVoiceOrbAction.CLEAR_ALL -> currentOnClearAll()
            FloatingVoiceOrbAction.UNDO_CLEAR -> currentOnKeyPress("undo_clear")
            FloatingVoiceOrbAction.SEND -> currentOnVoiceSend()
            FloatingVoiceOrbAction.ENTER -> currentOnKeyPress("enter")
            FloatingVoiceOrbAction.NEWLINE -> currentOnNewline()
            FloatingVoiceOrbAction.SPACE -> currentOnCommitText(" ")
            FloatingVoiceOrbAction.CUSTOM_TEXT -> {
                val custom = currentConfig.customText(dir)
                if (custom.isNotEmpty()) currentOnCommitText(custom)
            }
            FloatingVoiceOrbAction.EXPAND_BAR -> currentOnExpandToBar()
            FloatingVoiceOrbAction.SWITCH_KEYBOARD -> currentOnExitToKeyboard()
            FloatingVoiceOrbAction.PHRASES -> currentOnTogglePhrases()
            FloatingVoiceOrbAction.LOCK_TOUCH -> currentOnToggleTouchLock(!currentTouchLocked)
            FloatingVoiceOrbAction.LOCK_VOICE -> currentOnVoiceContinuousToggle()
            FloatingVoiceOrbAction.HIDE_KEYBOARD -> currentOnHideKeyboard()
        }
    }

    val cancelArmed = voiceHolding && holdOutcome == VoiceHoldSwipeOutcome.CANCEL
    val sendArmed = voiceHolding && holdOutcome == VoiceHoldSwipeOutcome.SEND

    // 直接将透明度合进颜色与图片，绝不使用 .alpha() + .shadow()，彻底消除方形阴影裁切！
    val targetVisualAlpha = when {
        idleDimmed -> minOf(opacity, FloatingVoicePadConfig.ORB_IDLE_DIM_OPACITY)
        touchLocked -> (opacity * 0.56f).coerceAtLeast(0.32f)
        else -> opacity
    }
    val visualAlpha by animateFloatAsState(
        targetValue = targetVisualAlpha,
        animationSpec = tween(220),
        label = "voiceOrbVisualAlpha",
    )

    // 工具栏同款实时音量光圈（仅 LISTENING 时读取音量，避免空闲态高频重组）
    val voiceLevel by animateFloatAsState(
        targetValue = if (isVoiceMode && !cancelArmed && voiceRecognitionState == RecognitionState.LISTENING) {
            microphoneLevel(voiceAmplitudeProvider())
        } else {
            0f
        },
        animationSpec = tween(100),
        label = "voiceOrbMicLevel",
    )

    val baseBg = customBgColor ?: if (touchLocked) specialKeyBgColor else keyBgColor
    val baseFg = customFgColor ?: keyTextColor
    val customFgAlphaScale = (customFgColor?.alpha ?: 1f).coerceIn(0f, 1f)

    // 听写中不再把整颗按钮涂成白/强调实色，保持原本键帽底色/皮肤，仅用音量光圈 + 强调色图标呈现（与工具栏一致）
    val orbColor by animateColorAsState(
        targetValue = when {
            cancelArmed -> VOICE_PAD_CANCEL_RED
            sendArmed -> accentColor
            else -> baseBg
        },
        animationSpec = tween(VOICE_PAD_CANCEL_ANIM_MS),
        label = "voiceOrbBg",
    )
    val orbIconTint by animateColorAsState(
        targetValue = when {
            cancelArmed || sendArmed -> Color.White
            isVoiceMode || voiceHolding -> accentColor.copy(alpha = (accentColor.alpha * customFgAlphaScale).coerceIn(0f, 1f))
            touchLocked -> baseFg.copy(alpha = (baseFg.alpha * 0.65f).coerceIn(0f, 1f))
            else -> baseFg
        },
        animationSpec = tween(VOICE_PAD_CANCEL_ANIM_MS),
        label = "voiceOrbIconTint",
    )
    val orbHintBaseColor = if (cancelArmed || sendArmed) Color.White else baseFg

    val lockDirsForHints = remember(config) { config.lockTouchDirections() }
    fun cornerHintFor(dir: FloatingVoiceOrbDirection): String {
        if (voiceHolding) return ""
        return if (touchLocked) {
            if (dir in lockDirsForHints) "解" else ""
        } else {
            val action = config.effectiveAction(dir)
            if (action == FloatingVoiceOrbAction.CUSTOM_TEXT) {
                FloatingVoicePadConfig.formatCustomTextMicroHint(config.customText(dir), maxChars = 1, emptyFallback = action.microHint)
            } else {
                action.microHint
            }
        }
    }

    val sizeScale = (orbSizeDp.value / FloatingVoicePadConfig.DEFAULT_ORB_SIZE_DP).coerceIn(0.75f, 3.0f)

    Box(
        modifier = Modifier
            .size(orbSizeDp)
            // 外圈呼吸光环画在 clip 之前：静音时不外扩，发声时从球缘平滑撑开，且即使前景色透明度为 0 也能看到实时音量波动。
            .drawBehind {
                if (isVoiceMode && !cancelArmed && !sendArmed && voiceLevel > 0.01f) {
                    val v = voiceLevel
                    val outerExpand = (10.dp.toPx() * sizeScale).coerceAtMost(24.dp.toPx())
                    val outerRadius = size.minDimension * 0.5f + outerExpand * v
                    drawCircle(
                        color = accentColor.copy(alpha = (0.34f * v * visualAlpha).coerceIn(0f, 1f)),
                        radius = outerRadius,
                    )
                }
            }
            .clip(CircleShape)
            .background(orbColor.copy(alpha = (orbColor.alpha * visualAlpha).coerceIn(0f, 1f)))
            .drawBehind {
                // 单钮球自定义皮肤图/动图（在背景色之上、音量内光圈与图标之下）
                if (orbSkinImage != null && !cancelArmed && !sendArmed) {
                    val imgAlpha = (config.orbSkinImageAlpha * visualAlpha).coerceIn(0f, 1f)
                    val srcW = (orbSkinAnimated?.width ?: orbSkinImage.width).toFloat().coerceAtLeast(1f)
                    val srcH = (orbSkinAnimated?.height ?: orbSkinImage.height).toFloat().coerceAtLeast(1f)
                    val crop = config.orbSkinImageCrop ?: StudioImageCropTransform.DEFAULT
                    val b = crop.computeDrawBounds(srcW, srcH, size.width, size.height)
                    val dstOffset = IntOffset(b.left.roundToInt(), b.top.roundToInt())
                    val dstSize = IntSize(b.width.roundToInt().coerceAtLeast(1), b.height.roundToInt().coerceAtLeast(1))
                    if (orbSkinAnimated != null) {
                        drawStudioAnimatedSkin(orbSkinAnimated, dstOffset, dstSize, imgAlpha)
                    } else {
                        drawImage(
                            image = orbSkinImage,
                            dstOffset = dstOffset,
                            dstSize = dstSize,
                            alpha = imgAlpha,
                        )
                    }
                }
                // 球内实时音量光圈：静音起始紧凑包裹麦克风（直径 20%），发声时平滑撑开至 48%。
                if (isVoiceMode && !cancelArmed && !sendArmed) {
                    val v = voiceLevel
                    val haloRadius = size.minDimension * (0.20f + 0.28f * v)
                    drawCircle(
                        color = accentColor.copy(alpha = ((0.14f + 0.30f * v) * visualAlpha).coerceIn(0f, 1f)),
                        radius = haloRadius,
                    )
                }
            }
            .then(
                if (config.orbHideOutline) Modifier
                else Modifier.border(
                    width = if ((isVoiceMode || voiceHolding) && !cancelArmed) 1.6.dp else 1.dp,
                    color = when {
                        cancelArmed -> VOICE_PAD_CANCEL_RED
                        sendArmed || isVoiceMode || voiceHolding -> accentColor.copy(alpha = 0.72f * visualAlpha)
                        else -> surfaceBorderColor
                    },
                    shape = CircleShape,
                ),
            )
            .onGloballyPositioned { coords ->
                val p = coords.positionInWindow()
                onOrbBoundsChanged(
                    android.graphics.Rect(
                        p.x.roundToInt(),
                        p.y.roundToInt(),
                        (p.x + coords.size.width).roundToInt(),
                        (p.y + coords.size.height).roundToInt(),
                    ),
                )
            }
            .pointerInput(cancelRadiusPx, holdSwipeThresholdPx, swipeTriggerPx, deleteStepPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val lockedAtDown = currentTouchLocked
                    val activeAtDown = currentIsVoiceMode
                    val lockDirs = currentConfig.lockTouchDirections()

                    var mode = 0 // 0=pending, 1=holding voice, 2=swipe action, 3=distance delete
                    var outcome = VoiceHoldSwipeOutcome.NONE
                    var swipeDir: FloatingVoiceOrbDirection? = null
                    var deleteAxisDir: FloatingVoiceOrbDirection? = null
                    var deleteSession: DeleteDragSession? = null
                    var lastDeleteSteps = 0
                    var ended = false

                    val holdJob: Job? = when {
                        lockedAtDown -> {
                            if (lockDirs.isEmpty()) scope.launch {
                                delay(VOICE_PAD_FALLBACK_UNLOCK_HOLD_MS)
                                if (!ended && mode == 0) {
                                    mode = 2
                                    currentOnToggleTouchLock(false)
                                }
                            } else null
                        }
                        activeAtDown -> null
                        else -> scope.launch {
                            delay(VOICE_PAD_HOLD_TRIGGER_MS)
                            if (!ended && mode == 0) {
                                mode = 1
                                voiceHolding = true
                                currentOnHoldingVoiceChange(true)
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                currentOnVoiceHoldStart()
                                if (currentConfig.holdSwipeSendCancel) {
                                    val hint = if (currentConfig.holdSwipeReverse) "下滑发送 / 上滑取消" else "上滑发送 / 下滑取消"
                                    currentOnPreviewState(hint, false, false)
                                }
                            }
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val dx = change.position.x - downPos.x
                            val dy = change.position.y - downPos.y

                            if (!change.pressed) {
                                ended = true
                                holdJob?.cancel()
                                when (mode) {
                                    0 -> {
                                        if (!lockedAtDown) {
                                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                            currentOnVoiceStickyToggle()
                                        }
                                    }
                                    1 -> {
                                        when (outcome) {
                                            VoiceHoldSwipeOutcome.CANCEL -> currentOnVoiceHoldCancel()
                                            VoiceHoldSwipeOutcome.SEND -> currentOnVoiceHoldEnd(true)
                                            VoiceHoldSwipeOutcome.NONE -> {
                                                val autoSend = !currentConfig.holdSwipeSendCancel && currentConfig.releaseAutoSend
                                                currentOnVoiceHoldEnd(autoSend)
                                            }
                                        }
                                    }
                                    2 -> {
                                        val dir = swipeDir
                                        if (dir != null) {
                                            if (lockedAtDown) {
                                                if (dir in lockDirs) currentOnToggleTouchLock(false)
                                            } else {
                                                val action = currentConfig.effectiveAction(dir)
                                                if (action != FloatingVoiceOrbAction.NONE) {
                                                    if (action != FloatingVoiceOrbAction.LOCK_TOUCH) {
                                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                    }
                                                    executeOrbAction(dir, action)
                                                }
                                            }
                                        }
                                    }
                                    3 -> {
                                        deleteSession?.finish()
                                        deleteSession = null
                                    }
                                }
                                break
                            }

                            when (mode) {
                                0 -> {
                                    val dir = classifyVoiceOrbSwipe(dx, dy, swipeTriggerPx)
                                    if (dir != null) {
                                        holdJob?.cancel()
                                        change.consume()
                                        if (lockedAtDown) {
                                            mode = 2
                                            swipeDir = dir
                                            if (dir in lockDirs) {
                                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                currentOnPreviewState("松手解除锁定", false, false)
                                            } else {
                                                currentOnPreviewState("已锁定，${lockDirs.firstOrNull()?.label ?: "长按"}解锁", false, false)
                                            }
                                        } else {
                                            val action = currentConfig.effectiveAction(dir)
                                            if (action == FloatingVoiceOrbAction.DELETE) {
                                                mode = 3
                                                deleteAxisDir = dir
                                                deleteSession = deleteDragFactory?.invoke()
                                                lastDeleteSteps = 1
                                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                if (deleteSession != null) deleteSession!!.move(1)
                                                else currentOnKeyPress("delete")
                                                currentOnPreviewState("滑动连删 ×1", false, false)
                                            } else {
                                                mode = 2
                                                swipeDir = dir
                                                val preview = when (action) {
                                                    FloatingVoiceOrbAction.NONE -> null
                                                    FloatingVoiceOrbAction.LOCK_TOUCH -> "防误触锁定"
                                                    FloatingVoiceOrbAction.LOCK_VOICE -> if (voiceContinuousSession) "结束连续语音" else "连续语音锁定"
                                                    FloatingVoiceOrbAction.CUSTOM_TEXT -> FloatingVoicePadConfig.formatCustomTextPreview(currentConfig.customText(dir), maxChars = 8, emptyFallback = "未设内容")
                                                    else -> action.shortLabel
                                                }
                                                if (preview != null) {
                                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                    currentOnPreviewState(preview, action == FloatingVoiceOrbAction.CLEAR_ALL, false)
                                                }
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    change.consume()
                                    val nextOutcome = if (currentConfig.holdSwipeSendCancel) {
                                        classifyVoiceHoldSwipe(dx, dy, holdSwipeThresholdPx, currentConfig.holdSwipeReverse)
                                    } else {
                                        if (isVoicePadCancelArmed(dx, dy, cancelRadiusPx)) VoiceHoldSwipeOutcome.CANCEL
                                        else VoiceHoldSwipeOutcome.NONE
                                    }
                                    if (nextOutcome != outcome) {
                                        outcome = nextOutcome
                                        holdOutcome = nextOutcome
                                        if (nextOutcome != VoiceHoldSwipeOutcome.NONE) {
                                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                        }
                                        when (nextOutcome) {
                                            VoiceHoldSwipeOutcome.CANCEL -> currentOnPreviewState("松手取消", true, false)
                                            VoiceHoldSwipeOutcome.SEND -> currentOnPreviewState("松手发送", false, true)
                                            VoiceHoldSwipeOutcome.NONE -> {
                                                val hint = if (currentConfig.holdSwipeSendCancel) {
                                                    if (currentConfig.holdSwipeReverse) "下滑发送 / 上滑取消" else "上滑发送 / 下滑取消"
                                                } else null
                                                currentOnPreviewState(hint, false, false)
                                            }
                                        }
                                    }
                                }
                                2 -> {
                                    change.consume()
                                    val dir = classifyVoiceOrbSwipe(dx, dy, swipeTriggerPx)
                                    if (dir != swipeDir) {
                                        swipeDir = dir
                                        if (dir == null) {
                                            currentOnPreviewState(null, false, false)
                                        } else if (lockedAtDown) {
                                            if (dir in lockDirs) {
                                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                currentOnPreviewState("松手解除锁定", false, false)
                                            } else {
                                                currentOnPreviewState(null, false, false)
                                            }
                                        } else {
                                            val action = currentConfig.effectiveAction(dir)
                                            val preview = when (action) {
                                                FloatingVoiceOrbAction.NONE -> null
                                                FloatingVoiceOrbAction.LOCK_TOUCH -> "防误触锁定"
                                                FloatingVoiceOrbAction.LOCK_VOICE -> if (voiceContinuousSession) "结束连续语音" else "连续语音锁定"
                                                FloatingVoiceOrbAction.CUSTOM_TEXT -> FloatingVoicePadConfig.formatCustomTextPreview(currentConfig.customText(dir), maxChars = 8, emptyFallback = "未设内容")
                                                else -> action.shortLabel
                                            }
                                            currentOnPreviewState(preview, action == FloatingVoiceOrbAction.CLEAR_ALL, false)
                                        }
                                    }
                                }
                                3 -> {
                                    change.consume()
                                    val axisDist = when (deleteAxisDir) {
                                        FloatingVoiceOrbDirection.LEFT -> -dx
                                        FloatingVoiceOrbDirection.RIGHT -> dx
                                        FloatingVoiceOrbDirection.UP -> -dy
                                        FloatingVoiceOrbDirection.DOWN -> dy
                                        null -> 0f
                                    }
                                    val steps = voiceOrbDistanceDeleteSteps(axisDist, swipeTriggerPx, deleteStepPx)
                                    if (steps != lastDeleteSteps) {
                                        val prev = lastDeleteSteps
                                        lastDeleteSteps = steps
                                        val session = deleteSession
                                        if (session != null) {
                                            session.move(steps)
                                        } else if (steps > prev) {
                                            repeat(steps - prev) { currentOnKeyPress("delete") }
                                        }
                                        if (steps > 0) {
                                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                            currentOnPreviewState("滑动连删 ×$steps", false, false)
                                        } else {
                                            currentOnPreviewState("已退回取消删除", false, false)
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        ended = true
                        holdJob?.cancel()
                        deleteSession?.finish()
                        voiceHolding = false
                        holdOutcome = VoiceHoldSwipeOutcome.NONE
                        currentOnHoldingVoiceChange(false)
                        currentOnPreviewState(null, false, false)
                    }
                }
            }
            .testTag("floating-voice-orb-button")
            .semantics { contentDescription = if (touchLocked) "语音球已锁定" else "悬浮语音球" },
        contentAlignment = Alignment.Center,
    ) {
        // 上下左右四个动作角标（保留用户前景色 alpha：调为 0 时真正隐藏）
        val hintColor = orbHintBaseColor.copy(
            alpha = (orbHintBaseColor.alpha * (if (touchLocked) 0.86f else 0.74f) * visualAlpha).coerceIn(0f, 1f),
        )
        val hintSp = (11f * sizeScale).coerceIn(9.5f, 22f).sp
        val hintPad = (3.5f * sizeScale).dp
        val upHint = cornerHintFor(FloatingVoiceOrbDirection.UP)
        val downHint = cornerHintFor(FloatingVoiceOrbDirection.DOWN)
        val leftHint = cornerHintFor(FloatingVoiceOrbDirection.LEFT)
        val rightHint = cornerHintFor(FloatingVoiceOrbDirection.RIGHT)

        if (upHint.isNotEmpty()) {
            Text(
                text = upHint,
                color = hintColor,
                fontSize = hintSp,
                lineHeight = hintSp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = hintPad),
            )
        }
        if (downHint.isNotEmpty()) {
            Text(
                text = downHint,
                color = hintColor,
                fontSize = hintSp,
                lineHeight = hintSp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = hintPad),
            )
        }
        if (leftHint.isNotEmpty()) {
            Text(
                text = leftHint,
                color = hintColor,
                fontSize = hintSp,
                lineHeight = hintSp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = hintPad),
            )
        }
        if (rightHint.isNotEmpty()) {
            Text(
                text = rightHint,
                color = hintColor,
                fontSize = hintSp,
                lineHeight = hintSp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = hintPad),
            )
        }

        Icon(
            imageVector = when {
                cancelArmed -> Icons.Default.Close
                sendArmed -> Icons.AutoMirrored.Filled.Send
                touchLocked -> Icons.Default.Lock
                else -> Icons.Default.Mic
            },
            contentDescription = null,
            tint = orbIconTint.copy(alpha = (orbIconTint.alpha * visualAlpha).coerceIn(0f, 1f)),
            modifier = Modifier.size(((if (touchLocked) 18f else 20f) * sizeScale).dp),
        )

        // 连续语音锁 / 松手自动发送微标放在右下象限内侧，避开下/右文字角标
        if (!touchLocked && !cancelArmed && !sendArmed) {
            val badgeOffset = (13f * sizeScale).dp
            when {
                voiceContinuousSession -> {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "连续语音已锁定",
                        tint = orbIconTint.copy(alpha = (orbIconTint.alpha * 0.85f * visualAlpha).coerceIn(0f, 1f)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = badgeOffset, bottom = badgeOffset)
                            .size((9f * sizeScale).dp),
                    )
                }
                config.releaseAutoSend -> {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "松手自动发送已开启",
                        tint = orbIconTint.copy(alpha = (orbIconTint.alpha * 0.72f * visualAlpha).coerceIn(0f, 1f)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = badgeOffset, bottom = badgeOffset)
                            .size((8.5f * sizeScale).dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceBarIconAction(
    icon: ImageVector,
    description: String,
    tint: Color,
    buttonSize: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * 合成悬浮语音条删除键的局部 [KeyCustomStyleConfig]：
 * - 始终屏蔽主键盘「整图覆盖按键皮肤」（与语音条语音键/发送键对齐），避免主键盘整图盖住语音条删除键底色与透明度；
 * - 设置了语音条独立删除底色 [VoicePadSlotSkin.bgArgb] 时，显式清除主键盘删除键残留的 `bgAlpha` 并叠乘语音窗整体 [opacity]，
 *   确保用户在调色板中调节的 ARGB 透明度（含 0% 全透明）实时生效；同时若未另设语音条删除贴图，不再叠画主键盘删除贴图遮挡底色；
 * - 未设语音条独立删除底色、沿用主键盘删除键皮肤时，也按语音窗整体 [opacity] 同步缩放背景与贴图透明度。
 */
internal fun resolveVoiceBarDeleteStyle(
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    delCustom: VoicePadSlotSkin,
    barKeyCornerRadiusDp: Float?,
    opacity: Float,
): KeyCustomStyleConfig {
    val safeOpacity = opacity.coerceIn(0f, 1f)
    var next = if (customStyle.skinImages.unifiedKeyOverlayEnabled) {
        customStyle.copy(skinImages = customStyle.skinImages.copy(unifiedKeyOverlayEnabled = false))
    } else {
        customStyle
    }
    val inheritedSkin = next.rawSkinFor("delete", isDark)
    val needsSkinMerge = !delCustom.isEmpty ||
        (safeOpacity < 0.999f && next.isActive && inheritedSkin != null &&
            (inheritedSkin.bgColorArgb != null || inheritedSkin.bgAlpha != null || !inheritedSkin.imageFile.isNullOrBlank()))
    if (needsSkinMerge) {
        next = next.withSkin("delete", isDark) { cur ->
            val resolvedBgArgb = when {
                delCustom.bgArgb != null -> {
                    val c = Color(delCustom.bgArgb)
                    c.copy(alpha = (c.alpha * safeOpacity).coerceIn(0f, 1f)).toArgb()
                }
                cur.bgColorArgb != null -> {
                    val c = Color(cur.bgColorArgb)
                    val baseAlpha = cur.bgAlpha?.coerceIn(0f, 1f) ?: c.alpha
                    c.copy(alpha = (baseAlpha * safeOpacity).coerceIn(0f, 1f)).toArgb()
                }
                else -> null
            }
            val resolvedBgAlpha = when {
                delCustom.bgArgb != null -> null
                cur.bgColorArgb != null -> null
                cur.bgAlpha != null -> (cur.bgAlpha * safeOpacity).coerceIn(0f, 1f)
                else -> null
            }
            val clearInheritedImg = delCustom.imageFile == null && delCustom.bgArgb != null
            val resolvedImgFile = when {
                delCustom.imageFile != null -> delCustom.imageFile
                clearInheritedImg -> null
                else -> cur.imageFile
            }
            val resolvedImgCrop = when {
                delCustom.imageFile != null -> delCustom.imageCrop
                clearInheritedImg -> null
                else -> cur.imageCrop
            }
            val resolvedImgAlpha = when {
                delCustom.imageFile != null -> (delCustom.imageAlpha * safeOpacity).coerceIn(0.1f, 1f)
                clearInheritedImg -> null
                cur.imageFile != null -> ((cur.imageAlpha ?: 1f) * safeOpacity).coerceIn(0.1f, 1f)
                else -> cur.imageAlpha
            }
            cur.copy(
                bgColorArgb = resolvedBgArgb,
                bgAlpha = resolvedBgAlpha,
                textColorArgb = delCustom.fgArgb ?: cur.textColorArgb,
                imageFile = resolvedImgFile,
                imageCrop = resolvedImgCrop,
                imageAlpha = resolvedImgAlpha,
            )
        }
    }
    if (barKeyCornerRadiusDp != null) {
        next = next.withGeometry("delete") { it.copy(cornerRadiusDp = barKeyCornerRadiusDp) }
    }
    return next
}
