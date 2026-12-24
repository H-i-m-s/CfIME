package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 全键盘、九键、笔画和分栏布局共用的空格交互。 */
@Composable
fun SpaceKeyButton(
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    schemaName: String = "",
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    isVoiceMode: Boolean = LocalKeyboardInputActions.current.isVoiceMode,
    voiceSticky: Boolean = LocalKeyboardInputActions.current.voiceSticky,
    isSttEnabled: Boolean = LocalKeyboardInputActions.current.isSttEnabled,
    onVoiceModeChange: ((Boolean) -> Unit)? = LocalKeyboardInputActions.current.onVoiceModeChange,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    fontSize: TextUnit = 14.sp,
    /**
     * 空格往上滑一下（没到长按时间、往上多于往旁边）松手时做的事，如九键「空格上滑输入 0」；null 时上滑照旧什么都不做。
     * 滑的时候空格上渐渐写出 [swipeUpLabel]，过了点击容差就是到位，松手执行；滑回来就不算。
     */
    onSwipeUp: (() -> Unit)? = null,
    swipeUpLabel: String? = null,
    /**
     * [onSwipeUp] 那一滑改成往下拉（11-25 他：空格出 0 要和别的数字键同方向）：九键数字键的上角标跟「反转上下滑方向」，
     * 「底排标点固定上滑」开着时底排一律上滑。由调用方按这两个设置算好传进来。
     */
    swipeDownward: Boolean = false,
    /** 右上角的角标，如九键开了「空格上滑输入 0」时的「0」；null 时不画。 */
    cornerLabel: String? = null,
    /** 英文键盘时用皮肤的英文空格文案；不传时按方案名推断（Cj SpaceKeyButton 70）。 */
    isEnglish: Boolean = schemaName == "英文" || schemaName.equals("English", ignoreCase = true),
    /** 空格键的测试标签；侧栏外框里的两个空格分开打标签，避免与底排空格冲突。 */
    testTag: String = "space-key",
) {
    val settings = LocalKeyboardInputPreferences.current
    val actions = LocalKeyboardInputActions.current
    val onMove by rememberUpdatedState(actions.onCursorMove)
    val onMoveVertical by rememberUpdatedState(actions.onCursorMoveVertical)
    val onCursorMode by rememberUpdatedState(actions.onCursorModeChange)
    val onVoiceToggle by rememberUpdatedState(actions.onVoiceToggle)
    val onVoiceHoldEnd by rememberUpdatedState(actions.onVoiceHoldEnd)
    val onVoiceHoldCancel by rememberUpdatedState(actions.onVoiceHoldCancel)
    val voiceOn by rememberUpdatedState(isVoiceMode)
    val holdAction = settings.effectiveSpaceHold
    val cursorUnitPx = rememberCursorUnitPx()
    // 滑到左右两把锁上锁定（SpaceVoiceLock）：键盘外没有提供时为 null，长按说话照旧、不能锁定。
    val voiceLock = LocalSpaceVoiceLock.current
    DisposableEffect(Unit) { onDispose {
        onCursorMode?.invoke(false)
        voiceLock?.holding = false
        voiceLock?.armed = false
        voiceLock?.side = 0
        voiceLock?.cancelShown = false
        voiceLock?.cancelArmed = false
    } }
    // 空格在 Compose 根里的左上角：手指位置换算到根坐标，和锁按钮比。只在手势里读，不触发重组。
    val spaceOrigin = remember { floatArrayOf(0f, 0f) }
    // 这个空格自己在根里的范围：开始按住说话时才交给锁（别的布局里也有空格，平时不去改共用的那一份）。
    var spaceBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    // 空格起笔（候选笔画筛选）：控制器由 26 键和九键两处提供，数字、符号、手写、笔画页取到 null，这条手势什么都不做。
    val spaceStroke by rememberUpdatedState(LocalSpaceStrokeController.current)
    // 空格自己的布局坐标：手指位置靠它换算到键盘根坐标，笔迹画在键盘那一层。
    var spaceCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentClick by rememberUpdatedState(onClick)
    val currentPress by rememberUpdatedState(onPress)
    val currentRelease by rememberUpdatedState(keyReleaseOrShared(onRelease, onPress != null))
    val currentSwipeUp by rememberUpdatedState(onSwipeUp)
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    var keyDown by remember { mutableStateOf(false) }
    val pressed = LocalKeyboardInputPreferences.current.keyHighlightEnabled && keyDown
    var cursorActive by remember { mutableStateOf(false) }
    // 键缝动效：空格真的输入了、移光标走了一格时告诉光层（关着时这些调用什么都不做）。
    val gapLightTrigger = remember { KeyGapLightTrigger() }
    // 按住空格说话且开了「上滑取消」：键面写「上滑取消」；手指上滑过线后变成删除色、写「松手取消」。
    var voiceHolding by remember { mutableStateOf(false) }
    var voiceCancelArmed by remember { mutableStateOf(false) }
    // 手指往上走了多少（0 = 还在空格上，1 = 到取消线）：删除色跟着一点点涨上来，看得出再往上就要取消了。
    var voiceCancelPull by remember { mutableFloatStateOf(0f) }
    // 这次长按开了语音：空格从按住处铺开一层强调色、写「正在听…」、麦克风随音量起伏（用户 11-20：长按后看不出进没进语音）。
    var voiceHoldStarted by remember { mutableStateOf(false) }
    var voiceHoldX by remember { mutableFloatStateOf(0f) }
    // 空格上滑（[onSwipeUp]）：往上走了多少（0~1，到点击容差为 1）和到没到位。到位后松手执行。
    var swipeUpProgress by remember { mutableFloatStateOf(0f) }
    var swipeUpArmed by remember { mutableStateOf(false) }
    val frostedGlass = settings.frostedGlass
    // 空格皮肤：底色/字色/透明度/圆角/内距（Cj SpaceKeyButton 127–146）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customSkin = customStyle.resolveSkinColors("space", customStyleDark, backgroundColor, textColor)
    val effectiveSpaceBase = customSkin?.first ?: backgroundColor
    val effectiveSpaceText = customSkin?.second ?: textColor
    val spaceCorner = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius("space", LocalKeyCornerRadius.current)
    val spacePadding = customStyle.resolveVisualPadding("space", scaledKeyVisualPadding())
    // 空格贴图与整图覆盖（Cj SpaceKeyButton 209–217）：单键 id 为 space，宽键按 KEY_WIDE 档解码。
    val spaceImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        customStyle.resolveKeyImageFile("space", customStyleDark),
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY_WIDE,
    )
    val spaceImgAlpha = customStyle.resolveKeyImageAlpha("space", customStyleDark)
    val spaceUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "space")
    val spaceUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val spaceLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("space", customStyleDark, backgroundColor)
    val shadow = remember(shadowEnabled, shadowElevation, spaceCorner, KeyShapes.current, density, effectiveSpaceBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveSpaceBase.alpha > 0.01f) Modifier.drawBehind {
            drawRoundRect(crispShadowColor(effectiveSpaceBase), topLeft = Offset(0f, shadowElevation.toPx()),
                size = size, cornerRadius = CornerRadius(com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(spaceCorner).toPx()))
        } else Modifier
    }
    val spaceHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride("space", customStyleDark)
    val keyFill = if (spaceHasCustomBg) {
        customSkinStateFill(effectiveSpaceBase, effectiveSpaceText, isPressed = pressed, useAlphaFade = true)
    } else frostedKeyColor(
        backgroundColor, textColor, frostedGlass,
        legacyStateColor = if (pressed) backgroundColor.copy(alpha = 0.7f) else backgroundColor,
        pressed = pressed,
    )
    // 上滑取消的提示只在麦克风真开着时显示（语音总开关关着时长按不会开麦）。
    val showVoiceCancel = voiceHolding && isVoiceMode
    // 已锁定、还在听：手指离开了，空格照样是在听的样子，写「点按结束」。
    val voiceLocked = voiceLock?.locked == true && isVoiceMode
    // 进入语音的样子同样只在麦克风真开着时出现：总开关关着、输入框不许语音时不假装在听。
    val showVoiceHold = (voiceHoldStarted || voiceLocked) && isVoiceMode
    // 锁按钮跟着麦克风真开着才浮出来（按住说话、但麦没开起来时不出锁）；只由开始这次说话的这个空格去写。
    // 开了上滑取消时中间的取消按钮一起浮出，过线时跟空格一起变红。
    SideEffect {
        if (voiceHoldStarted && voiceLock != null) {
            voiceLock.holding = isVoiceMode
            voiceLock.cancelShown = showVoiceCancel
            voiceLock.cancelArmed = showVoiceCancel && voiceCancelArmed
        }
    }
    // 手指在锁按钮上：松手就锁定。和锁按钮「到位」的样子同一个条件。
    val showVoiceLockArmed = voiceHoldStarted && voiceLock?.lockReady == true
    // 锁定后这句结束了（点麦克风停、发送后没接着听、离开输入框）：稍等一下再解除，发送后接着听时锁定的样子不闪掉。
    LaunchedEffect(isVoiceMode, voiceLock?.locked) {
        if (!isVoiceMode && voiceLock?.locked == true) {
            delay(SPACE_VOICE_LOCK_RELEASE_MS)
            if (!voiceOn) voiceLock?.locked = false
        }
    }
    val accentColor = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.accent
        ?: androidx.compose.material3.MaterialTheme.colorScheme.primary
    // 用删除键上滑清空同一套删除色，任何主题、玻璃下都认得出：往上滑时先淡淡透出，过线 0.14 秒涨满；
    // 滑回来退掉，松手取消时随键面一起淡出。
    val cancelTarget = when {
        !showVoiceCancel -> 0f
        voiceCancelArmed -> 1f
        else -> VOICE_CANCEL_PREVIEW * voiceCancelPull
    }
    val cancelProgress by animateFloatAsState(cancelTarget, tween(when {
        !showVoiceCancel -> VOICE_HOLD_FADE_MS
        voiceCancelArmed -> VOICE_CANCEL_ARM_MS
        else -> VOICE_CANCEL_FOLLOW_MS
    }), label = "voiceCancel")
    val cancelColors = if (cancelProgress > 0f) keyFlickFeedbackColors(keyFill, effectiveSpaceText,
        accentColor, KeyFlickFeedback.DELETE, cancelProgress, frostedGlass.enabled) else null
    // 音量（0~1，没在听时 0）：只在绘制时读，音量变了只重画不重组。
    val voiceLevel = LocalKeyGapLightVoice.current
    val voiceSpread = remember { Animatable(0f) }
    LaunchedEffect(showVoiceHold) {
        if (showVoiceHold) {
            voiceSpread.snapTo(0f)
            voiceSpread.animateTo(1f, tween(VOICE_HOLD_SPREAD_MS, easing = FastOutSlowInEasing))
        } else voiceSpread.animateTo(0f, tween(VOICE_HOLD_FADE_MS))
    }
    // 换语言/布局后空格先写名字再淡成图标（用户 11-09，像 iOS；他 12-13 默认这样）；只在平时不写名字时出现。
    val displayName = schemaName.replace("拼音九键", "拼音")
    LaunchedEffect(displayName) { SpaceLanguageFlash.observe(displayName, android.os.SystemClock.uptimeMillis()) }
    val languageFlash = SpaceLanguageFlash.current
    val flashAlpha = remember { Animatable(0f) }
    LaunchedEffect(languageFlash, displayName) {
        val now = android.os.SystemClock.uptimeMillis()
        val start = SpaceLanguageFlash.alpha(languageFlash, displayName, now)
        flashAlpha.snapTo(start)
        if (start <= 0f || languageFlash == null) return@LaunchedEffect
        val holdLeft = languageFlash.startMs + SpaceLanguageFlash.HOLD_MS - now
        if (holdLeft > 0L) delay(holdLeft)
        val fadeLeft = languageFlash.startMs + SpaceLanguageFlash.HOLD_MS + SpaceLanguageFlash.FADE_MS -
            android.os.SystemClock.uptimeMillis()
        flashAlpha.animateTo(0f, tween(fadeLeft.coerceIn(1L, SpaceLanguageFlash.FADE_MS).toInt(), easing = LinearEasing))
    }
    val flashVisible by remember { derivedStateOf { flashAlpha.value > 0f } }
    // 按住符号/数字键当 Ctrl：空格登记成目标，另一根手指点空格或拖到空格松手触发空格绑定（默认切换中英文）。
    val ctrlTargets = LocalShiftSlideTargets.current
    val dragSpace = LocalKeyDragSpace.current
    val spaceCtrlToken = remember { Any() }
    var spaceDragBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val spaceCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding("space", settings.ctrlBindings)
    val spaceCtrlEnabled by rememberUpdatedState(
        spaceCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
    )
    val spaceCtrlFace = if (ctrlTargets?.ctrlFaces == true && spaceCtrlEnabled) {
        com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(spaceCtrlBinding)
    } else null
    DisposableEffect(ctrlTargets) { onDispose { ctrlTargets?.remove(spaceCtrlToken) } }
    SideEffect {
        if (spaceCtrlEnabled && spaceDragBounds != androidx.compose.ui.geometry.Rect.Zero) {
            ctrlTargets?.putSpace(spaceCtrlToken, spaceDragBounds)
        } else {
            ctrlTargets?.remove(spaceCtrlToken)
        }
    }
    BoxWithConstraints(
        modifier.fillMaxSize().testTag(testTag)
            .onGloballyPositioned {
                spaceCoords = it
                it.positionInRoot().let { p -> spaceOrigin[0] = p.x; spaceOrigin[1] = p.y }
                spaceBounds = it.boundsInRoot()
                spaceDragBounds = if (dragSpace.card == null) spaceBounds else dragSpace.bounds(it)
            }
            .pointerInput(holdAction, settings.cursorStepDp, settings.cursorSwipeLines, cursorUnitPx, settings.spaceHoldDelayMs,
                settings.voiceSwipeCancel, settings.cursorGesture) {
                val step = settings.cursorStepDp * cursorUnitPx
                val tapTolerance = maxOf(viewConfiguration.touchSlop, 24.dp.toPx())
                // 起笔的位移门槛：纵向 10dp / 横向 18dp（见下面的注释，比九键那套 8dp 宽）。
                val verticalStrokeSlop = SPACE_STROKE_VERTICAL_DP.toPx()
                val horizontalStrokeSlop = SPACE_STROKE_HORIZONTAL_DP.toPx()
                val strokePoints = ArrayList<Offset>()
                // 这一笔的点在空格自己的坐标里攒，交给墨水时换算到键盘根坐标（笔迹画在键盘那层）。
                fun appendStrokePoint(point: Offset) {
                    strokePoints.add(point)
                    spaceCoords?.takeIf { it.isAttached }?.localToRoot(point)?.let { rootPoint ->
                        spaceStroke?.onInkPoint?.invoke(rootPoint)
                    }
                }
                // 空格也是键盘的一块，不长按直接横滑同样移光标（用户 11-22：长按空格给了语音，还想要空格滑动移光标）。
                // 12-13：空格是功能键，不归「键上滑动」管：横滑空格一律移光标（长按照「长按空格」的选择）。
                // 以前长按空格不移光标时要靠「键盘面板滑动光标」开着才有，它现在是各键盘键上滑动的一项，不再顺带开。
                // 起滑距离用空格自己的点按容差，不用面板上那 60dp——手机九键从空格中央拖到边缘常常不到 60dp。
                // 以前空格自己接住触摸，在空格上横滑什么都不做（不出空格，也不移光标）。
                val swipeCursorOn = true
                val tapSpace: () -> Unit = {
                    if (!(spaceCtrlEnabled && ctrlTargets?.ctrlSpace() == true)) currentClick()
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    keyDown = true
                    // 刚移完光标的这一下不输入空格，也就不该有按键音和振动（按住照常进入移动光标）。
                    val guarded = SpaceAfterCursorGuard.blocksSpace(down.uptimeMillis)
                    // 按键落点统计（只有自用包在记）：空格只记落点，不跟手势。
                    com.kingzcheung.xime.stats.TouchStats.landing(down.position.x, down.position.y, size.width, size.height,
                        1.dp.toPx(), down.uptimeMillis, tracked = false)
                    if (!guarded) currentPress?.invoke()
                    com.kingzcheung.xime.stats.TouchStats.landed()
                    // 已锁定在听：这一下（点或按住都算）就是结束，松手结束并上屏，不输入空格、不再长按。
                    val endsLock = voiceLock?.locked == true && voiceOn
                    // 这一下按下时有没有上滑动作：整个手势按按下时的算，中途候选变了也不换。
                    // 能起笔的这一下不接上滑：九键空格的上滑是输入 0，有候选时两个抢的是同一段上滑，
                    // 规矩是有候选就画笔画、0 让开。这个判断只能在这里读一次，放进组合阶段会让候选每变一次都重组整块键盘。
                    val swipeUp = currentSwipeUp?.takeIf {
                        !endsLock && !guarded && spaceStroke?.canTrigger?.invoke() != true
                    }
                    var held = false
                    var movedBeforeHold = false
                    // 这一下已经改成画一笔：之后到的点都记进笔迹，抬手不再打空格、不走上滑 0。
                    var drawingStroke = false
                    // 这一下是不长按直接横滑移光标（见 swipeCursorOn）。
                    var swipeCursor = false
                    // 按住说话（用户 10-30：长按开了语音松手不停，和点麦克风是两回事）：这次长按开的语音，松手就结束并上屏。
                    var startedVoice = false
                    var lastX = down.position.x
                    var lastY = down.position.y
                    val cursorSteps = CursorStepAccumulator(step)
                    // A line is a much larger edit than a character. Keep its threshold
                    // independent of fast horizontal settings; coalesced events never skip rows.
                    val verticalSteps = CursorStepAccumulator(maxOf(48f * cursorUnitPx, step * 5f))
                    val timer = scope.launch {
                        if (endsLock) return@launch
                        delay(settings.spaceHoldDelayMs)
                        held = true
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        when (holdAction) {
                            SpaceHoldAction.CURSOR -> {
                                cursorActive = true
                                gapLightTrigger.cursorAt(lastX)
                                SpaceCursorShift.begin()
                                CursorLineMetrics.request()
                                onCursorMode?.invoke(true)
                            }
                            SpaceHoldAction.REPEAT -> while (true) { currentClick(); delay(70L) }
                            SpaceHoldAction.VOICE_TOGGLE -> {
                                // 工具栏麦克风已经在听时，长按只把它结束，松手不再动。
                                startedVoice = !voiceOn
                                onVoiceToggle?.invoke()
                                voiceHolding = startedVoice && settings.voiceSwipeCancel
                                if (startedVoice) { voiceHoldX = lastX; voiceHoldStarted = true; voiceLock?.space = spaceBounds }
                            }
                        }
                    }
                    // 和字母键排同一队（[KeyPressOrder]）：空格还按着、后按的键先抬手出字时，这一下还是点按就先输入空格
                    // （以前字母先进了正在打的拼音，空格后到），之后只等手指抬起。
                    var settled = false
                    val press = KeyPressOrder.begin {
                        if (!settled && !endsLock && !guarded && !held && !movedBeforeHold && !drawingStroke &&
                            !(swipeUp != null && swipeUpArmed)) {
                            settled = true
                            timer.cancel()
                            com.kingzcheung.xime.stats.TouchStats.count(com.kingzcheung.xime.stats.TouchStatsData.Count.EARLY_SPACE)
                            gapLightTrigger.tap()
                            tapSpace()
                        }
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (settled) {
                                change.consume()
                                if (!change.pressed) break
                                continue
                            }
                            if (change.isConsumed) break
                            if (held && holdAction == SpaceHoldAction.REPEAT &&
                                (change.position.x < 0f || change.position.x > size.width ||
                                    change.position.y < 0f || change.position.y > size.height)) break
                            val dx = change.position.x - lastX
                            lastX = change.position.x
                            val dy = change.position.y - lastY
                            lastY = change.position.y
                            // 滑到左右任一把浮起来的锁上（弧线以内）：松手锁定。那里不算上滑取消。
                            var lockArmed = false
                            var onCancelButton = false
                            if (startedVoice && voiceLock != null) {
                                val inRoot = Offset(spaceOrigin[0] + change.position.x, spaceOrigin[1] + change.position.y)
                                val side = voiceLock.zoneSide(inRoot)
                                lockArmed = spaceVoiceLockArmed(side != 0, released = !change.pressed,
                                    wasArmed = voiceLock.armed)
                                // 抬手那一下偏出去：还算刚才那一把。
                                voiceLock.side = if (side != 0) side else if (lockArmed) voiceLock.side else 0
                                onCancelButton = voiceLock.cancelButtonContains(inRoot)
                                voiceLock.finger = inRoot
                                if (lockArmed != voiceLock.armed) {
                                    voiceLock.armed = lockArmed
                                    if (lockArmed && voiceLock.holding) view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                            }
                            // 上滑取消：手指高过空格顶边一个键高（或在中间的取消按钮上）才算，左右挪不管；滑回来就恢复松手上屏。
                            if (voiceHolding) {
                                voiceCancelPull = if (lockArmed) 0f else (-change.position.y / size.height).coerceIn(0f, 1f)
                                val armed = spaceVoiceCancelArmed(lockArmed, change.position.y, size.height.toFloat(), onCancelButton)
                                if (armed != voiceCancelArmed) {
                                    voiceCancelArmed = armed
                                    if (armed) view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                            }
                            // 空格起笔（26 键、开关开着、有候选可筛时）：过了系统 touchSlop 就先停掉长按计时——
                            // 画一笔比点按慢，不先停的话 0.2 秒的长按会把这次起笔先吃掉（光标/语音/连续空格）。
                            // 语音已经锁着时（这一下是「结束听」）：不起笔，别把上屏和结束听的手势变成画一笔。
                            val canStroke = !endsLock && spaceStroke?.canTrigger?.invoke() == true
                            // 手指离按下处多远：绝对值判起笔门槛和点按容差，带符号的那一份判横滑移光标。
                            val fromDownX = change.position.x - down.position.x
                            val fromDownY = change.position.y - down.position.y
                            val offsetX = abs(fromDownX)
                            val offsetY = abs(fromDownY)
                            if (!held && canStroke &&
                                (offsetX > viewConfiguration.touchSlop || offsetY > viewConfiguration.touchSlop)) timer.cancel()
                            if (drawingStroke) {
                                // 画着的一笔：移动点连同合并进来的历史点全记下，抬手时用它判笔形。
                                change.historical.forEach { appendStrokePoint(it.position) }
                                appendStrokePoint(change.position)
                            } else if (!held && canStroke &&
                                // 起笔门槛故意比九键那一套宽：空格的点击容差被放大到了 24dp（吞拇指横移的老问题，见下），
                                // 门槛再压到 8dp 等于把这份容差收回去，点空格提交首选会被当成画笔画。再叠 60ms 时间门槛，
                                // 快速点按（不管带多少横移）就永远不会算起笔。
                                change.uptimeMillis - down.uptimeMillis >= SPACE_STROKE_HOLD_MS &&
                                (offsetY >= verticalStrokeSlop || offsetX >= horizontalStrokeSlop)) {
                                drawingStroke = true
                                movedBeforeHold = true
                                // 进了画笔态：键面不再假装被按住；上滑 0 的进度和到位也退掉，
                                // 不然画着一笔空格上还写着「0」。
                                keyDown = false
                                swipeUpProgress = 0f
                                swipeUpArmed = false
                                timer.cancel()
                                strokePoints.clear()
                                spaceStroke?.onDrawingChanged?.invoke(true)
                                spaceStroke?.onInkPoint?.invoke(null)
                                appendStrokePoint(down.position)
                                change.historical.forEach { appendStrokePoint(it.position) }
                                appendStrokePoint(change.position)
                            }
                            // 空格上滑：长按还没开始时，往上比往旁边多、超过点击容差就到位；滑回来或往旁边偏多了就不算。
                            // 长按一开始（光标、语音、连续空格）就不再是上滑，照旧交给长按。和别的数字键一致，滑到位不额外震动。
                            // 已经在画一笔时这一条整条让位：联想态下上滑 0 是接的，一笔向上画出头不能变成上滑 0；
                            // 进画笔态时进度和到位已清零，抬手那一下也走笔迹那一条。
                            if (swipeUp != null && !drawingStroke) {
                                val up = if (swipeDownward) change.position.y - down.position.y else down.position.y - change.position.y
                                val vertical = !held && !swipeCursor && up > offsetX
                                swipeUpProgress = if (vertical) (up / tapTolerance).coerceIn(0f, 1f) else 0f
                                swipeUpArmed = vertical && up > tapTolerance
                            }
                            // 拇指点空格常带几毫米横移：在约 4 mm 内仍算一次点击（三星、Gboard 偏移 3.6 mm 仍上屏），
                            // 超出才算滑动。系统 touchSlop 只有约 8 dp，曾让 2.4 mm 的偏移把空格吞掉（1.12.36 实测）。
                            if (!drawingStroke && !held && (offsetX > tapTolerance || offsetY > tapTolerance)) {
                                movedBeforeHold = true
                                timer.cancel()
                            }
                            // 只在长按还没到点时接：到点开了语音以后，左右挪照旧是滑到右上角锁定、上滑取消，长按时长和锁定都不变。
                            val startsSwipe = swipeCursorOn && !held && !swipeCursor && !endsLock &&
                                keyboardSwipeCursorStarts(fromDownX, fromDownY, tapTolerance)
                            if (startsSwipe) {
                                swipeCursor = true
                                movedBeforeHold = true
                                timer.cancel()
                                // 按住 Shift 滑是选中；单次大写不算，同键盘上滑（见 SpaceCursorShift）。
                                SpaceCursorShift.begin(oneShotShift = false)
                                CursorLineMetrics.request()
                            }
                            if (swipeCursor) {
                                cursorSteps.stepPx = lineCursorStepPx(view.rootView.width / 2f, settings.cursorSwipeLines,
                                    CursorLineMetrics.charsPerLine, step, cursorUnitPx)
                                // 越过起滑距离的这一下就走第一格，不等下一个事件：快速一拖可能只有一个移动事件。
                                val steps = if (startsSwipe) cursorSteps.startDrag(fromDownX, tapTolerance)
                                    else cursorSteps.move(dx)
                                gapLightTrigger.cursorAt(change.position.x)
                                if (steps != 0) {
                                    gapLightTrigger.cursorStep()
                                    onMove?.invoke(steps)
                                    SpaceAfterCursorGuard.mark(change.uptimeMillis)
                                }
                            }
                            if (cursorActive) {
                                cursorSteps.stepPx = lineCursorStepPx(view.rootView.width / 2f, settings.cursorSwipeLines,
                                    CursorLineMetrics.charsPerLine, step, cursorUnitPx)
                                val steps = cursorSteps.move(dx)
                                gapLightTrigger.cursorAt(change.position.x)
                                if (steps != 0) gapLightTrigger.cursorStep()
                                if (steps != 0) onMove?.invoke(steps)
                                val rows = if (swipeCursor) 0 else verticalSteps.move(dy).coerceIn(-1, 1)
                                if (rows != 0) onMoveVertical?.invoke(rows)
                                if (steps != 0 || rows != 0) SpaceAfterCursorGuard.mark(change.uptimeMillis)
                            }
                            change.consume()
                            if (!change.pressed) {
                                if (drawingStroke) {
                                    // 抬手这一下就是一整笔：判出什么算什么，然后结束绘制。
                                    // 不打空格、不上滑 0、也不碰长按动作。
                                    val ch = classifyCandidateStroke(strokePoints, density.density)
                                    spaceStroke?.onInkPoint?.invoke(null)
                                    spaceStroke?.onDrawingChanged?.invoke(false)
                                    drawingStroke = false
                                    strokePoints.clear()
                                    if (ch != null) spaceStroke?.onStrokeTriggered?.invoke(ch)
                                } else {
                                    // 比空格早按下、还没抬的键先出字（按着最后一个字母就点了空格）。
                                    KeyPressOrder.settleOlderThan(press)
                                    if (endsLock) {
                                        voiceLock?.locked = false
                                        onVoiceHoldEnd?.invoke()
                                    } else if (swipeUp != null && swipeUpArmed && !held) {
                                        gapLightTrigger.tap()
                                        swipeUp()
                                    } else if (!held && !movedBeforeHold && !guarded) {
                                        gapLightTrigger.tap()
                                        tapSpace()
                                    }
                                }
                                break
                            }
                        }
                    } finally {
                        if (drawingStroke) {
                            // 手势被系统抢走、或者异常退出：笔迹和画笔态一起清掉，键盘上不留半笔。
                            spaceStroke?.onInkPoint?.invoke(null)
                            spaceStroke?.onDrawingChanged?.invoke(false)
                            drawingStroke = false
                            strokePoints.clear()
                        }
                        KeyPressOrder.end(press)
                        if (cursorActive || swipeCursor) {
                            SpaceAfterCursorGuard.mark(android.os.SystemClock.uptimeMillis())
                            SpaceCursorShift.end()
                        }
                        gapLightTrigger.cursorEnd()
                        timer.cancel()
                        if (startedVoice) {
                            val lockNow = voiceLock?.lockReady == true
                            // 松手时记一笔（只记状态，不记文字）：再有人说「动画到了松手没锁上」，日志里看得出卡在哪一项。
                            com.kingzcheung.xime.util.FileLogger.i("SpaceVoiceLock", "release armed=${voiceLock?.armed} side=${voiceLock?.side} " +
                                "holding=${voiceLock?.holding} voiceOn=$voiceOn lock=$lockNow cancel=${voiceHolding && voiceCancelArmed}")
                            when {
                                // 锁定：手指离开也一直听，点一下空格结束。和锁按钮画「到位」用同一个条件（[SpaceVoiceLockState.lockReady]）。
                                lockNow -> {
                                    voiceLock?.lockedSide = voiceLock?.side?.takeIf { it != 0 } ?: 1
                                    voiceLock?.locked = true
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                voiceHolding && voiceCancelArmed -> onVoiceHoldCancel?.invoke()
                                else -> onVoiceHoldEnd?.invoke()
                            }
                        }
                        voiceLock?.holding = false
                        voiceLock?.armed = false
                        voiceLock?.side = 0
                        voiceLock?.cancelShown = false
                        voiceLock?.cancelArmed = false
                        voiceLock?.finger = Offset.Unspecified
                        voiceHolding = false
                        voiceCancelArmed = false
                        voiceCancelPull = 0f
                        voiceHoldStarted = false
                        swipeUpProgress = 0f
                        swipeUpArmed = false
                        keyDown = false
                        cursorActive = false
                        onCursorMode?.invoke(false)
                        if (!guarded) currentRelease?.invoke()
                    }
                }
            }
            .padding(spacePadding)
            .keyGlow(Modifier.then(shadow)
            .clip(com.kingzcheung.xime.ui.theme.keyCapShape(spaceCorner))
            .background(cancelColors?.background ?: keyFill)
            // 上滑删字变色时不再盖贴图，让删除色完整露出来（Cj SpaceKeyButton 514–524）。
            .then(if (cancelColors == null) {
                Modifier.drawKeyCapSkinImage(
                    unifiedOverlayImage = spaceUnifiedOverlayImage,
                    unifiedOverlayAlpha = spaceUnifiedOverlayAlpha,
                    singleKeyImage = spaceImg,
                    singleKeyAlpha = spaceImgAlpha,
                    isPressed = pressed,
                    singleKeyBgOverlay = spaceLayeredSingleKeyBg,
                    singleKeyCrop = customStyle.resolveKeyImageCrop("space", customStyleDark),
                )
            } else Modifier)
            .drawBehind {
                // 开始说话：强调色从按住的地方铺满整个空格，之后随音量轻轻变深；上滑时一点点让给删除色。
                val spread = voiceSpread.value * (1f - cancelProgress)
                if (spread > 0f) {
                    val level = voiceLevel?.invoke() ?: 0f
                    val x = voiceHoldX.coerceIn(0f, size.width)
                    val reach = kotlin.math.hypot(maxOf(x, size.width - x), size.height)
                    drawCircle(accentColor.copy(alpha = (0.20f + 0.16f * level) * spread),
                        radius = reach * voiceSpread.value, center = Offset(x, size.height / 2f))
                }
            },
                // 键缝动效：空格真的输入了一下，一块光从空格往上走到顶边；按住移光标时色块跟着手指。
                gapLight = GapLightKind.RISE, gapLightTrigger = gapLightTrigger, gapLightPadding = spacePadding),
        contentAlignment = Alignment.Center
    ) {
        // 空格自定义文案与图标开关（Cj SpaceKeyButton 532–547）。
        val activeSpaceStyle = customStyle.isActive
        val customLabel = if (activeSpaceStyle) {
            (if (isEnglish) customStyle.customEnglishSpaceLabel else customStyle.customSpaceLabel)?.takeIf { it.isNotEmpty() }
        } else null
        val customBlankLabel = customLabel != null && customLabel.isBlank()
        val effectiveLabelText = if (customBlankLabel) "" else (customLabel ?: displayName)
        val showSpaceIcon = if (activeSpaceStyle) customStyle.showSpaceIcon else true
        val studioTypo = customStyle.activeTypography()
        val iconSize = keyIconSizeDp(maxWidth.value, maxHeight.value)
        val labelHeight = if (showSpaceIcon) (maxHeight.value - iconSize).coerceAtLeast(1f) else maxHeight.value.coerceAtLeast(1f)
        val labelSize = minOf(keyLabelSizeSp(effectiveLabelText, 10f,
            maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
            labelHeight / (density.fontScale * 1.4f)).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
        // 闪示时语言名独占这块键，不用给图标让高度。
        val flashSize = minOf(keyLabelSizeSp(displayName, 12f,
            maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
            maxHeight.value / (density.fontScale * 1.4f)).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
        if (showVoiceHold) {
            val hintSize = (maxHeight.value * 0.32f / density.fontScale).coerceIn(9f, 16f)
            val color = cancelColors?.foreground ?: effectiveSpaceText
            Row(Modifier.graphicsLayer { alpha = voiceSpread.value }.semantics { contentDescription = "空格，正在语音输入" },
                verticalAlignment = Alignment.CenterVertically) {
                VoiceHoldMic(lerp(accentColor, color, cancelProgress), (hintSize * 1.3f).dp, voiceLevel)
                if (voiceLocked && !voiceHoldStarted) {
                    Spacer(Modifier.width(2.dp))
                    // 锁身重、锁梁细：按外框居中看着偏下，和锁按钮一样按视觉重心往上提一点。
                    Icon(Icons.Default.Lock, contentDescription = null, tint = color,
                        modifier = Modifier.size((hintSize * 0.95f).dp)
                            .offset(y = -(hintSize * 0.95f * SPACE_VOICE_LOCK_ICON_LIFT).dp).testTag("space-voice-lock-icon"))
                }
                if (this@BoxWithConstraints.maxWidth.value >= hintSize * density.fontScale * 4.6f + hintSize * 1.3f + 8f) {
                    Spacer(Modifier.width(4.dp))
                    Text(when {
                        voiceLocked && !voiceHoldStarted -> "点按结束"
                        showVoiceLockArmed -> "松手锁定"
                        showVoiceCancel && voiceCancelArmed -> "松手取消"
                        showVoiceCancel -> "上滑取消"
                        else -> "正在听…"
                    }, color = color,
                        fontSize = hintSize.sp, lineHeight = (hintSize * 1.2f).sp, maxLines = 1, softWrap = false,
                        fontFamily = AppFonts.keyFontFamily,
                        modifier = Modifier.testTag(if (showVoiceCancel) "space-voice-cancel-hint" else "space-voice-hold-hint"))
                }
            }
        } else if (swipeUpLabel != null && swipeUpProgress > 0f) {
            // 和九键数字键滑出数字同一个动画（11-25 他：上滑动画也没）：右上角的「0」边滑边移到键中央、由小变大。
            val cornerSize = 10f * adaptiveHintScale(keyContentScale(maxWidth.value, maxHeight.value)) *
                (studioTypo.keySubTextScale ?: 1f)
            val size = (maxHeight.value * 0.5f / density.fontScale).coerceIn(10f, 24f)
            val keyW = maxWidth.value
            val keyH = maxHeight.value
            Box(Modifier.matchParentSize().testTag("space-swipe-up-label").semantics { contentDescription = "空格" }) {
                KeyFlickLabel(KeyFlickPreview(swipeUpLabel, swipeUpProgress, KeyFlickOrigin.TOP_END), effectiveSpaceText,
                    keyW, keyH, cornerSize, size)
            }
        } else if (cursorActive) {
            SpaceCursorHint(effectiveSpaceText, maxWidth.value, maxHeight.value, density.fontScale, !settings.hideFunctionKeyHints)
        } else if (spaceCtrlFace != null) {
            val ctrlSize = minOf(
                keyLabelSizeSp(spaceCtrlFace, 13f, maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
                maxHeight.value / (density.fontScale * 1.45f),
            ).coerceAtLeast(10f)
            Box(Modifier.semantics { contentDescription = "Ctrl 空格：$spaceCtrlFace" }, contentAlignment = Alignment.Center) {
                Text(
                    text = spaceCtrlFace,
                    color = effectiveSpaceText,
                    fontSize = ctrlSize.sp,
                    lineHeight = (ctrlSize * 1.2f).sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else if (!customBlankLabel && SpaceLanguageFlash.alwaysShowsName(settings.spaceNameFade) &&
            SpaceLanguageFlash.isLanguageName(displayName) && labelSize >= 8f) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(effectiveLabelText, color = effectiveSpaceText,
                    fontSize = labelSize.sp, lineHeight = (labelSize * 1.2f).sp, maxLines = 1, softWrap = false,
                    fontWeight = studioTypo.keyWeightOr(androidx.compose.ui.text.font.FontWeight.Normal),
                    fontFamily = AppFonts.keyFontFamily)
                if (showSpaceIcon) Icon(Icons.Default.SpaceBar, contentDescription = "空格", tint = effectiveSpaceText,
                    modifier = Modifier.size(iconSize.dp))
            }
        } else Box(contentAlignment = Alignment.Center) {
            // 键太矮时方案名会被压成看不清的小点，这时只留空格图标。
            // 「空格上的布局名换布局后淡出」开着时空格只留图标（GitHub #11 #1115，他 12-13；12-17 起只归这一个开关管）；
            // 刚换语言/布局时名字占图标的位置，再淡回图标。
            // 用户关闭空格图标或输入空白自定义文字时不渲染文字（Cj SpaceKeyButton 641–645）。
            if (showSpaceIcon) Icon(Icons.Default.SpaceBar, contentDescription = "空格", tint = effectiveSpaceText,
                modifier = Modifier.size(iconSize.dp).graphicsLayer {
                    alpha = if (customBlankLabel) 1f else 1f - flashAlpha.value
                })
            if (flashVisible && !customBlankLabel) {
                Text(if (customLabel != null) effectiveLabelText else displayName, color = effectiveSpaceText,
                    fontSize = flashSize.sp, lineHeight = (flashSize * 1.2f).sp, maxLines = 1, softWrap = false,
                    fontWeight = studioTypo.keyWeightOr(androidx.compose.ui.text.font.FontWeight.Normal),
                    fontFamily = AppFonts.keyFontFamily,
                    modifier = Modifier.testTag("space-language-flash").graphicsLayer { alpha = flashAlpha.value })
            }
        }
        // 角标（11-24 他：开了「空格上滑输入 0」空格上要看得到 0）：和字母键的角标同位置、同字号、同颜色；
        // 按住说话、上滑写出大字、按住移光标时让开。
        if (cornerLabel != null && !showVoiceHold && swipeUpProgress == 0f && !cursorActive) {
            val cornerSize = 10f * adaptiveHintScale(keyContentScale(maxWidth.value, maxHeight.value)) *
                (studioTypo.keySubTextScale ?: 1f)
            Text(cornerLabel, color = keyHintColor(effectiveSpaceText, frostedGlass, 0.5f, settings.cornerHintOpacity),
                fontSize = cornerSize.sp, lineHeight = (cornerSize * 1.2f).sp, maxLines = 1, softWrap = false,
                fontWeight = studioTypo.keySubWeightOr(androidx.compose.ui.text.font.FontWeight.Normal),
                fontFamily = AppFonts.keyFontFamily,
                modifier = Modifier.align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 5.dp).testTag("space-corner-label")
                    .keyFace(settings.blindTyping && cornerLabel.singleOrNull()?.isDigit() == true))
        }
    }
}

private const val VOICE_HOLD_SPREAD_MS = 280
private const val VOICE_HOLD_FADE_MS = 150
/** 锁定的这句结束后多久解除锁定：发送后接着听（连续语音，0.5 秒后开麦）时锁定的样子接得上。 */
private const val SPACE_VOICE_LOCK_RELEASE_MS = 1500L
/** 还没到取消线时删除色最多涨到几成：看得出在往取消走，又和过线后的满色分得开。 */
private const val VOICE_CANCEL_PREVIEW = 0.4f
private const val VOICE_CANCEL_ARM_MS = 140
private const val VOICE_CANCEL_FOLLOW_MS = 60

/** 空格起笔的时间门槛：按住不足这么久一律当点按，快速点按因此永远画不出笔画。 */
private const val SPACE_STROKE_HOLD_MS = 60L

/**
 * 空格起笔的位移门槛：纵向 10dp、横向 18dp。
 * 空格点按的容差是 24dp（拇指横移曾经吞空格，见手势里的注释），门槛比九键那套 8dp 宽才对得上这份容差；
 * 纵向比横向小是因为拇指画横容易、抬笔向上挪一点更常见。
 */
private val SPACE_STROKE_VERTICAL_DP = 10.dp
private val SPACE_STROKE_HORIZONTAL_DP = 18.dp

/** 按住空格说话时键面上的麦克风：背后一圈随音量放大的光，看得出麦克风在收音。 */
@Composable
private fun VoiceHoldMic(color: Color, size: Dp, level: (() -> Float)?) {
    Box(Modifier.size(size).testTag("space-voice-hold-mic").drawBehind {
        val value = level?.invoke() ?: 0f
        drawCircle(color.copy(alpha = 0.18f + 0.30f * value), radius = this.size.minDimension * (0.55f + 0.35f * value))
    }, contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Mic, contentDescription = null, tint = color, modifier = Modifier.fillMaxSize(0.8f))
    }
}

/**
 * 按住空格移光标时空格上的提示（用户 11-15：整块键盘不再压淡，中间也不再盖「光标调整」，那一层把键缝动效挡住了）。
 * 两头各一个箭头，中间写「移动光标」；箭头靠在键的两头，手指按在中间也看得见。
 * 键窄得放不下字、或开了「功能键不显示提示字」时只留箭头。
 */
@Composable
private fun SpaceCursorHint(color: Color, widthDp: Float, heightDp: Float, fontScale: Float, label: Boolean) {
    val textSize = (heightDp * 0.32f / fontScale).coerceIn(9f, 16f)
    val arrow = (heightDp * 0.5f).coerceIn(12f, 24f)
    // 四个字、两个箭头、中间留的空都放得下才写字。
    val showLabel = label && widthDp >= textSize * fontScale * 4.4f + arrow * 2f + 8f
    // 平时的空格图标不在了：读屏和测试仍按「空格」找到这个键。
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp).testTag("space-cursor-hint").semantics { contentDescription = "空格" },
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = color, modifier = Modifier.size(arrow.dp))
        if (showLabel) Text("移动光标", color = color, fontSize = textSize.sp, lineHeight = (textSize * 1.2f).sp,
            maxLines = 1, softWrap = false, fontFamily = AppFonts.keyFontFamily)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = color, modifier = Modifier.size(arrow.dp))
    }
}
