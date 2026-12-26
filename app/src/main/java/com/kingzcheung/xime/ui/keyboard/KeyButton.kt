package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.settings.ButtonLayout
import com.kingzcheung.xime.keyboard.CtrlShortcuts
import com.kingzcheung.xime.util.CharInfo
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment

/** 按键视觉缩进（padding），用于消除 spacedBy 死区。
 *  pointerInput 在 padding 之前，触摸区=全尺寸；
 *  shadow/clip/background 在 padding 之后，视觉区=缩进后。
 *  所有布局默认同一比例；自定义 spacing_x/y 可显式覆盖。 */
val LocalKeyVisualPadding = staticCompositionLocalOf {
    PaddingValues(2.dp)
}

/** 按键圆角半径，由各布局在根层通过 CompositionLocalProvider 提供。
 *  独立于 shadow.shape_radius，为统一配置化而设。 */
val LocalKeyCornerRadius = staticCompositionLocalOf { 8.dp }

/** 按键内容随按键实际高度放大；手机尺寸下保持原字号。 */
internal fun adaptiveKeyContentScale(
    keyHeightDp: Float,
    referenceHeightDp: Float = 56f,
): Float {
    if (!keyHeightDp.isFinite() || keyHeightDp <= 0f) return 1f
    return (keyHeightDp / referenceHeightDp).coerceIn(1f, 1.5f)
}

/** 滑动提示在大按键上比主字符增长稍快，避免视觉上仍然偏小。 */
internal fun adaptiveHintScale(contentScale: Float): Float =
    (1f + (contentScale - 1f) * 1.5f).coerceIn(1f, 1.7f)

/** 气泡跟随提示放大，但略微收敛，避免在平板上显得过重。 */
internal fun adaptiveBubbleScale(contentScale: Float): Float =
    adaptiveHintScale(contentScale).coerceAtMost(1.5f)

/** 主字符放大时同步拉开上下提示，手机尺寸下保持原来的 14dp 间距。 */
internal fun adaptiveHintOffsetDp(contentScale: Float): Float =
    (14f + (contentScale - 1f) * 25f).coerceIn(14f, 24f)

/** 单键上方角标/滑动提示的皮肤对齐；未设置时保持原来的右上。 */
internal fun upCornerAlignment(align: String?): Alignment = when (align) {
    com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
    com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
    else -> Alignment.TopEnd
}

/** 单键下方角标的皮肤对齐；未设置时保持原来的左下。 */
internal fun downCornerAlignment(align: String?): Alignment = when (align) {
    com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.BottomCenter
    com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_END -> Alignment.BottomEnd
    else -> Alignment.BottomStart
}

internal fun cornerTextAlign(alignment: Alignment): TextAlign = when (alignment) {
    Alignment.TopStart, Alignment.BottomStart -> TextAlign.Start
    Alignment.TopCenter, Alignment.BottomCenter -> TextAlign.Center
    else -> TextAlign.End
}

private fun upCornerPadding(alignment: Alignment, top: Dp, side: Dp): PaddingValues = when (alignment) {
    Alignment.TopStart -> PaddingValues(start = side, top = top)
    Alignment.TopCenter -> PaddingValues(top = top)
    else -> PaddingValues(end = side, top = top)
}

/** 上标数字字形只有普通数字一半左右高，角标沿用基准字号会过小，按此倍率单独补偿。 */
private const val SUPERSCRIPT_BADGE_SIZE_FACTOR = 1.9f

/** Unicode 上标数字 ⁰¹²³⁴⁵⁶⁷⁸⁹。 */
private const val SUPERSCRIPT_DIGITS = "⁰¹²³⁴⁵⁶⁷⁸⁹"

/**
 * 角标文字的实际绘制字号（sp）：单个上标数字按补偿倍率放大，其余角标原样使用基准字号。
 * 放大后字号已与普通数字角标的可见高度相当，行高与上右内边距沿用原值，
 * 可见笔画仍落在右上角安全区。
 */
internal fun badgeFontSizeSp(baseSizeSp: Float, badgeText: String): Float =
    if (badgeText.length == 1 && badgeText[0] in SUPERSCRIPT_DIGITS) {
        baseSizeSp * SUPERSCRIPT_BADGE_SIZE_FACTOR
    } else {
        baseSizeSp
    }

private fun downCornerPadding(alignment: Alignment, bottom: Dp, side: Dp): PaddingValues = when (alignment) {
    Alignment.BottomEnd -> PaddingValues(end = side, bottom = bottom)
    Alignment.BottomCenter -> PaddingValues(bottom = bottom)
    else -> PaddingValues(start = side, bottom = bottom)
}

internal fun isFullwidthCornerPunctuation(c: Char): Boolean =
    c in '\u3000'..'\u303F' || c in '\uFF01'..'\uFF60' || c in '\u2018'..'\u201F'

/**
 * 单字符全角标点的光学水平对齐补偿（像素）：全角标点的墨迹常在字格内偏左或偏右，
 * 靠边或居中时按留白不平衡补偿，只影响显示形态，不改变上屏字符。
 */
internal fun cornerOpticalHorizontalShiftPx(
    advancePx: Float,
    inkLeftPx: Float,
    inkRightPx: Float,
    align: Alignment.Horizontal,
): Float {
    if (advancePx <= 0f || inkRightPx <= inkLeftPx) return 0f
    val leftBlank = inkLeftPx.coerceAtLeast(0f)
    val rightBlank = (advancePx - inkRightPx).coerceAtLeast(0f)
    val imbalance = rightBlank - leftBlank
    if (abs(imbalance) <= advancePx * 0.18f) return 0f
    return when (align) {
        Alignment.End -> if (imbalance > 0f) imbalance else 0f
        Alignment.Start -> if (imbalance < 0f) imbalance else 0f
        else -> imbalance * 0.5f
    }
}

private fun Alignment.horizontalForCorner(): Alignment.Horizontal = when (this) {
    Alignment.TopStart, Alignment.BottomStart -> Alignment.Start
    Alignment.TopCenter, Alignment.BottomCenter -> Alignment.CenterHorizontally
    else -> Alignment.End
}

private fun measureCornerOpticalShiftPx(text: String, textSizePx: Float, align: Alignment.Horizontal): Float {
    if (text.length != 1 || textSizePx <= 0f || !isFullwidthCornerPunctuation(text[0])) return 0f
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = textSizePx
        typeface = runCatching { AppFonts.keyLabelTypeface }.getOrDefault(android.graphics.Typeface.DEFAULT)
    }
    val advance = paint.measureText(text)
    if (advance <= 0f) return 0f
    val bounds = android.graphics.Rect()
    paint.getTextBounds(text, 0, 1, bounds)
    if (bounds.width() <= 0) return 0f
    return cornerOpticalHorizontalShiftPx(advance, bounds.left.toFloat(), bounds.right.toFloat(), align)
}

@Composable
private fun Modifier.opticalCornerShift(text: String, fontSize: TextUnit, fontFamily: FontFamily?, alignment: Alignment, enabled: Boolean): Modifier {
    if (!enabled || text.length != 1) return this
    val density = LocalDensity.current
    val sizePx = with(density) { fontSize.toPx() }
    val horizontal = alignment.horizontalForCorner()
    val shift = remember(text, sizePx, fontFamily, horizontal) { measureCornerOpticalShiftPx(text, sizePx, horizontal) }
    return if (shift != 0f) graphicsLayer { translationX = shift } else this
}

data class SwipeState(
    val isSwiping: Boolean = false,
    val swipeText: String? = null,
    val isSwipeDown: Boolean = false,
    val charInfos: List<CharInfo> = emptyList(),
    val isPressed: Boolean = false,
    val pressedText: String? = null,
    val isDanger: Boolean = false,
    // 长按弹出选择
    val isLongPress: Boolean = false,
    val longPressItems: List<String> = emptyList(),
    val selectedLongPressIndex: Int = 0,
    val longPressDrawableIds: List<Int> = emptyList(),
    /** 与 [longPressItems] 平行的语义（九键：字母 / 自定义字符）；空 = 老路径。 */
    val longPressItemKinds: List<LongPressItemKind> = emptyList(),
    /** 气泡的列×行；null = 按项数自动算（九键有列数下限时由按键给）。 */
    val longPressGridShape: Pair<Int, Int>? = null,
    /** 格宽（像素）；null = 一个键宽（九键按内容实测后给）。 */
    val longPressCellWidth: Float? = null,
    /** 九键底部一行的项数（含汉字、符号、多字符）；决定底部居中和命中，不看 LETTER 数。 */
    val longPressBottomCount: Int = 0,
    val keyFlick: KeyFlickPreview? = null,
    /** 文字长按菜单的默认项在第几格：气泡把这一格对准按键（[KeyboardKeyMetrics.longPressTextMenuCells]）。 */
    val longPressAnchorIndex: Int = 0,
)

private val shadowColorCache = HashMap<Color, Color>()

internal fun crispShadowColor(backgroundColor: Color): Color {
    if (backgroundColor.alpha <= 0.01f) return Color.Transparent
    return shadowColorCache.getOrPut(backgroundColor) {
        val r = backgroundColor.red
        val g = backgroundColor.green
        val b = backgroundColor.blue
        val alpha = backgroundColor.alpha
        val maxChroma = maxOf(r, g, b) - minOf(r, g, b)
        val luminance = 0.299f * r + 0.587f * g + 0.114f * b
        if (maxChroma > 0.05f) {
            Color(r * 0.95f, g * 0.95f, b * 0.95f, alpha)
        } else if (luminance > 0.5f) {
            Color.Black.copy(alpha = 0.10f * alpha)
        } else {
            Color.White.copy(alpha = 0.12f * alpha)
        }
    }
}

// 只跳过键面绘制，保留读屏所需的文字语义、键帽底色、触控范围和手势反馈。
internal fun Modifier.keyFace(hidden: Boolean): Modifier = if (hidden) drawWithContent { } else this

@Composable
fun KeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    swipeText: String? = null,
    swipeDownText: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState) -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    /** 长按回调（含震动反馈），点按仍走 [onClick] */
    onLongClick: (() -> Unit)? = null,
    /** 右上角角标文字（如 T9 数字键的数字浮标） */
    badgeText: String? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** 手势由外层接管时（符号键按住当 Ctrl），按下的样子由外层给。 */
    externalPressed: Boolean = false,
    isTypingKey: Boolean = false,
    /** 已由调用方算好含毛玻璃在内的最终底色（如表情/颜文字选中态），不再经 frostedKeyColor 二次改色。 */
    directFill: Boolean = false,
    styleKeyIdOverride: String? = null,
) {
    com.kingzcheung.xime.perf.PerfProbe.recomposeKey(text)
    var ownPressed by remember { mutableStateOf(false) }
    val release = keyReleaseOrShared(onRelease, onPress != null)
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    val density = LocalDensity.current
    val view = LocalView.current
    val keyFontFamily = AppFonts.keyFontFamily
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    // 组合时只读这个值；rememberUpdatedState 每次都写进新对象，组合时读它会自己让自己失效、一直重组。
    val keyActions = KeyGestureActions(
        text = text,
        onTap = onClick,
        onPress = { com.kingzcheung.xime.perf.PerfProbe.beginKey(); com.kingzcheung.xime.perf.PerfProbe.mark(com.kingzcheung.xime.perf.PerfProbe.TAP); ownPressed = true; onPress?.invoke() },
        onRelease = { ownPressed = false; release?.invoke() },
        onPreview = { flickPreview = it.keyFlick; onSwipeStateChange?.invoke(it) },
        inlineVerticalPreview = true,
        upText = swipeText,
        downText = swipeDownText,
        onUp = onSwipe,
        onDown = onSwipeDown,
        onLongPress = onLongClick,
        onLongPressFeedback = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) },
    )
    val currentActions by rememberUpdatedState(keyActions)

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    // 单键皮肤：底色/字色/透明度/透明键帽/组批色/圆角/内距（Cj KeyButton 204–260）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val studioTypo = customStyle.activeTypography()
    val styleKeyId = if (customStyle.isActive)
        com.kingzcheung.xime.settings.KeyCustomStyleStore.inferStyleKeyId(
            explicitId = styleKeyIdOverride, text = text) else null
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, backgroundColor, textColor)
    // 键帽贴图与整图覆盖（Cj KeyButton 210–218）：单键贴图文件/透明度、整图覆盖、叠加时的单键底色。
    val keySkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, customStyleDark)
    val keySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        keySkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
    )
    val keySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val unifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val unifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val effectiveTextColor = customSkin?.second ?: textColor
    val effectiveBgBase = customSkin?.first ?: backgroundColor
    val hasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark)
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp
        else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius) { com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius) }
    val keyPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveBgBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveBgBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
            val color = crispShadowColor(effectiveBgBase)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .pointerInput(Unit) { detectExclusiveKeyGestures { currentActions } }
            .padding(keyPadding)
            .keyGlow(Modifier.then(shadowModifier)
            // 绘制探针：这个键每画一次记一笔，用来分辨「一次按键是只重画按下的那个键，还是整屏重画」。
            .drawBehind { com.kingzcheung.xime.perf.PerfProbe.markDraw(text) }
            .clip(keyClipShape)
            .then(if (hasCustomBg) Modifier.drawBehind {
                drawRect(customSkinStateFill(effectiveBgBase, effectiveTextColor,
                    isPressed = ownPressed || externalPressed, isHighlighted = isHighlighted))
            } else Modifier.pressableKeyFill(effectiveBgBase, effectiveTextColor, isHighlighted, directFill) { ownPressed || externalPressed })
            // 贴图与整图覆盖画在键帽底色之上、已裁成键帽形状之内（Cj KeyButton 277–285）。
            .drawKeyCapSkinImage(
                unifiedOverlayImage = unifiedOverlayImage,
                unifiedOverlayAlpha = unifiedOverlayAlpha,
                singleKeyImage = keySkinImage,
                singleKeyAlpha = keySkinImageAlpha,
                isPressed = ownPressed || externalPressed,
                singleKeyBgOverlay = layeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
            ),
                // 键缝动效的长按进度：这个键有长按动作才画。
                gapLightHoldMillis = keyActions.longPressDelayMillis(
                    androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis)),
        contentAlignment = Alignment.Center
    ) {
        val cornerOpacity = LocalKeyboardInputPreferences.current.cornerHintOpacity
        val studioSubColor = customStyle.paletteFor(customStyleDark).keySubTextArgb?.let {
            val c = Color(it)
            c.copy(alpha = (c.alpha * cornerOpacity).coerceIn(0f, 1f))
        }
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val hintScale = adaptiveHintScale(contentScale)
        val hintSize = 10f * hintScale * (studioTypo.keySubTextScale ?: 1f)
        val hintOffset = KeyboardKeyMetrics.hintOffsetDp(maxHeight.value, hintSize, density.fontScale, contentScale).dp
        val labelSize = keyLabelSizeSp(text,
            fontSize?.takeUnless { it == androidx.compose.ui.unit.TextUnit.Unspecified }?.value
                ?: KeyboardKeyMetrics.LabelSize.value,
            maxWidth.value, maxHeight.value, density.fontScale,
            LocalKeyboardInputPreferences.current.keyTextScale) * (studioTypo.keyTextScale ?: 1f)
        val upAlign = upCornerAlignment(customStyle.upCornerAlign)
        val keyHeight = maxHeight
        val hideFace = isTypingKey && LocalKeyboardInputPreferences.current.blindTyping
        Box(Modifier.fillMaxSize().keyFace(hideFace).graphicsLayer {
            alpha = 1f - (flickPreview?.progress ?: 0f)
        }, contentAlignment = Alignment.Center) {
            val keyColorFont = AppFonts.keyFontIsColor
            val keyColorFontPreserve = keyColorFont && !studioTypo.overrideColorFont
            val keyColorFontMonochrome = keyColorFont && studioTypo.overrideColorFont
            val keyDrawColor = when {
                keyColorFontPreserve -> textColor
                keyColorFontMonochrome -> effectiveTextColor.copy(alpha = 1f)
                else -> effectiveTextColor
            }
            Text(
                text = punctuationKeyLabel(text),
                modifier = Modifier.fillMaxWidth().offset(y = if (!swipeText.isNullOrEmpty() && keyHeight >= 40.dp) 2.dp else 0.dp)
                    .colorFontTint(effectiveTextColor, keyColorFontMonochrome),
                color = keyDrawColor,
                fontSize = labelSize.sp,
                lineHeight = (labelSize * 1.2f).sp,
                fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                textAlign = TextAlign.Center,
                maxLines = 1,
                fontFamily = keyFontFamily
            )

            if (flickPreview?.fromTop != true && !swipeText.isNullOrEmpty() && swipeText != badgeText) {
                val displayText = if (swipeText.length <= 4) swipeText else swipeText.take(4)
                val displayLabel = punctuationKeyLabel(displayText)
                Text(
                    text = displayLabel,
                    color = studioSubColor ?: keyHintColor(textColor, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                    fontSize = hintSize.sp,
                    lineHeight = (hintSize * 1.2f).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = cornerTextAlign(upAlign),
                    maxLines = 1,
                    modifier = Modifier.align(upAlign).padding(upCornerPadding(upAlign, top = 2.dp, side = 5.dp))
                        .opticalCornerShift(displayLabel, hintSize.sp, keyLabelFontFamily, upAlign, customStyle.upCornerAlign != null),
                    fontFamily = keyLabelFontFamily
                )
            }

            // 「上方角标提示」关闭时不绘制九键 1～9 的数字角标，上滑输入数字照常保留（#830）。
            if (badgeText != null && LocalKeyboardInputPreferences.current.swipeUpHints &&
                !(flickPreview?.fromTop == true && flickPreview?.text == badgeText)) {
                val badgeSize = badgeFontSizeSp(hintSize, badgeText)
                Text(
                    text = badgeText,
                    color = studioSubColor ?: keyHintColor(textColor, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                    fontSize = badgeSize.sp,
                    lineHeight = (hintSize * 1.2f).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = cornerTextAlign(upAlign),
                    maxLines = 1,
                    modifier = Modifier
                        .align(upAlign)
                        .padding(upCornerPadding(upAlign, top = 6.dp, side = 6.dp))
                        .opticalCornerShift(badgeText, badgeSize.sp, keyLabelFontFamily, upAlign, customStyle.upCornerAlign != null),
                    fontFamily = keyLabelFontFamily
                )
            }
        }
        flickPreview?.let { KeyFlickLabel(it, effectiveTextColor, maxWidth.value, maxHeight.value, hintSize, labelSize) }
    }
}

/**
 * 自定义单键皮肤 / 全键透明键帽的按压与高亮底色：
 * 当键帽静止底色为全透明（alpha < 0.05）时，按下给出柔和半透明文字色轻高亮，保持无边框手感且有清晰点按反馈。
 * 同 Cj KeyButton.kt 2189–2214。
 */
internal fun customSkinStateFill(
    base: Color,
    ink: Color,
    isPressed: Boolean,
    isHighlighted: Boolean = false,
    darkenFactor: Float = 0.2f,
    useAlphaFade: Boolean = false,
): Color = when {
    base.alpha < 0.05f -> when {
        isPressed -> ink.copy(alpha = 0.14f)
        isHighlighted -> ink.copy(alpha = 0.09f)
        else -> base
    }
    isPressed -> if (useAlphaFade) {
        base.copy(alpha = (base.alpha * 0.72f).coerceIn(0f, 1f))
    } else {
        Color(
            red = (base.red * (1f - darkenFactor)).coerceIn(0f, 1f),
            green = (base.green * (1f - darkenFactor)).coerceIn(0f, 1f),
            blue = (base.blue * (1f - darkenFactor)).coerceIn(0f, 1f),
            alpha = base.alpha,
        )
    }
    isHighlighted -> base.copy(alpha = (base.alpha * 0.85f).coerceIn(0f, 1f))
    else -> base
}

/**
 * 这个键自己的字母滑动动作（Cj buildSwipeableKeyGestureActions 同款过滤）：竖向照常（撤销、复制这类不该被角标开关挡掉）；
 * 横向只在单字母键且没给键上左右滑选字母时抢，双字母合并键和开着「双字母左右滑」的布局不抢。
 */
private fun activeLetterSwipeBindings(
    bindings: Map<String, String>,
    letterGroup: String?,
    letterSwipeLayout: Boolean,
): Map<String, String> {
    if (letterGroup == null || letterGroup.length !in 1..2) return emptyMap()
    val lower = letterGroup.lowercase()
    return bindings.filterKeys { key ->
        when (key) {
            "$lower.up", "$lower.down" -> true
            "$lower.left", "$lower.right" -> !(letterSwipeLayout || lower.length == 2)
            else -> false
        }
    }
}

/**
 * 角标快捷动作图标：字母键按当前绑定解析上下动作 ID，九键数字键用调用方传下来的下滑动作 ID。
 * 开关关着、自定义文字（text:）或动作没有图标时返回 null，照旧画文字。
 */
private fun resolveCornerActionIcons(
    inputPreferences: KeyboardInputPreferences,
    inputActions: KeyboardInputActions,
    customStyle: com.kingzcheung.xime.settings.KeyCustomStyleConfig,
    letterGroup: String?,
    swipeDownActionId: String?,
): Pair<ImageVector?, ImageVector?> {
    if (!inputPreferences.shortcutActionShowIcons) return null to null
    if (letterGroup != null && letterGroup.length in 1..2 && inputActions.onLetterSwipeAction != null) {
        val bindings = if (inputActions.englishLetters) inputPreferences.englishLetterSwipes
            else inputPreferences.chineseSwipesFor(customStyle.geometryScope)
        val (upId, downId) = com.kingzcheung.xime.settings.LetterSwipeBindings.cornerActionIds(
            bindings, letterGroup, inputPreferences.reverseSymbolSwipe,
        )
        return ShortcutActionIcons.keyActionIcon(upId) to ShortcutActionIcons.keyActionIcon(downId)
    }
    return null to ShortcutActionIcons.keyActionIcon(swipeDownActionId)
}

/** [bindings] 里有没有这个键的横向动作；有才把键自带的左右滑清掉让位（竖向动作不搜横向）。 */
private fun hasHorizontalLetterSwipe(bindings: Map<String, String>, letterGroup: String?): Boolean {
    if (letterGroup == null) return false
    val lower = letterGroup.lowercase()
    return "$lower.left" in bindings || "$lower.right" in bindings
}

// 由 SwipeableKeyButton 拆出来，免得组合函数把状态和手势拼装全压在一个方法里（R8 后寄存器超限）。
@Composable
private fun buildSwipeableKeyActions(
    flick: List<String>?,
    flickAt: (Int) -> String?,
    flickAction: (Int) -> (() -> Unit)?,
    text: String,
    tapOrCtrl: () -> Unit,
    setIsPressed: (Boolean) -> Unit,
    resetDiscRevealed: () -> Unit,
    onPress: (() -> Unit)?,
    release: (() -> Unit)?,
    onPreviewState: (SwipeState) -> Unit,
    flickThresholdDp: Float,
    buttonWidth: Float,
    longPressTextMenu: (List<String>, List<String>, Boolean) -> LongPressTextMenu,
    flickBubbleMenu: Boolean,
    longPressItems: List<String>?,
    flickLongPressNow: Boolean,
    flickMenu: List<String>,
    flickLongPressLabel: String?,
    longPressItemKinds: List<LongPressItemKind>?,
    longPressBottomCount: Int,
    longPressGridShape: Pair<Int, Int>?,
    longPressCellWidth: Float?,
    longPressMenuGrid: (Int, Boolean) -> LongPressMenuGrid,
    longPressBubbleHeightPx: Float,
    longPressEditDragPx: Float,
    longPressEdit: (() -> Unit)?,
    onLongPressCommitText: ((String) -> Unit)?,
    onLongPressDownAction: (() -> Unit)?,
    longPressDownActionLabel: String?,
    longPressDownThresholdPx: Float,
    onLongPressSelect: ((String) -> Unit)?,
    flickDownLabel: String?,
    keyOnSwipeDown: ((String) -> Unit)?,
    onFlickLongPress: (() -> Unit)?,
    longPressTimeoutMillis: Long?,
    onDirectLongPress: (() -> Unit)?,
    directLongPressLabel: String?,
    inputPreferences: KeyboardInputPreferences,
    view: android.view.View,
    letterTap: LetterTapCalibration?,
    upHint: String?,
    downHint: String?,
    upCornerLabel: String?,
    downCornerLabel: String?,
    keyOnSwipe: ((String) -> Unit)?,
    letters: Pair<String, String>?,
    onLetterSelection: ((String) -> Unit)?,
    customLayout: com.kingzcheung.xime.settings.CustomKeyboardLayout?,
    letterGroup: String?,
    onSwipeLeft: (() -> Unit)?,
    swipeLeftText: String?,
    onSwipeRight: (() -> Unit)?,
    swipeRightText: String?,
    longPressCenterItems: List<String>,
    longPressFixedOrder: Boolean,
    longPressMenuFirst: Boolean,
    longPressDrawableIds: List<Int>?,
    inputActions: KeyboardInputActions,
    letterSwipeLayout: Boolean,
    nonCornerSlide: Boolean,
    symbolInputText: String?,
    accentLongPressPriority: Boolean,
    upMenuLabel: String?,
    symbolInputDownText: String?,
    downMenuLabel: String?,
    cornerRoutes: KeyCornerRoutes,
    t9GlideOwnsDrag: Boolean,
    cornerSymbols: Boolean,
    symbolInputMode: SymbolInputMode,
    keepSymbolSwipeOnLongPress: Boolean,
    strokeKeepsCorners: Boolean,
    followSymbolSwipeDirection: Boolean
): KeyGestureActions =
    if (flick != null) KeyGestureActions(
        // 拂动：方向固定对应字母，不随角标方向反转；数字等改为长按。
        text = text,
        onTap = tapOrCtrl,
        onPress = { com.kingzcheung.xime.perf.PerfProbe.beginKey(); com.kingzcheung.xime.perf.PerfProbe.mark(com.kingzcheung.xime.perf.PerfProbe.TAP); setIsPressed(true); resetDiscRevealed(); onPress?.invoke() },
        onRelease = { setIsPressed(false); release?.invoke() },
        onPreview = onPreviewState,
        inlineVerticalPreview = true,
        inlineHorizontalPreview = true,
        leftText = flickAt(0), onLeft = flickAction(0),
        upText = flickAt(1), onUp = flickAction(1)?.let { action -> { _: String -> action() } },
        rightText = flickAt(2), onRight = flickAction(2),
        // 拂动模式下三字母键（ABC/DEF…）下滑不再回退触发角标符号，严格保持同一时间只有拂动一种滑动功能（12-08）。
        downText = flickAt(3),
        downPreviewText = flickAt(3),
        onDown = flickAction(3)?.let { action -> { _: String -> action() } },
        horizontalThresholdDp = flickThresholdDp,
        verticalThresholdDp = flickThresholdDp,
        reserveHorizontalSwipe = true,
        freeDirection = true,
        keyWidth = buttonWidth,
        longPressTextMenu = longPressTextMenu,
        longPressItems = when {
            flickBubbleMenu -> longPressItems.orEmpty()
            flickLongPressNow -> emptyList()
            else -> flickMenu
        },
        longPressCenterItems = if (flickBubbleMenu || flickLongPressNow || flickMenu.size < 2) emptyList()
            else listOfNotNull(flickLongPressLabel),
        longPressItemKinds = if (flickBubbleMenu) longPressItemKinds.orEmpty() else emptyList(),
        longPressBottomCount = if (flickBubbleMenu) longPressBottomCount else 0,
        longPressGridShape = if (flickBubbleMenu) longPressGridShape else null,
        longPressCellWidth = if (flickBubbleMenu) longPressCellWidth else null,
        longPressMenuGrid = if (flickBubbleMenu) longPressMenuGrid else null,
        longPressBubbleHeightPx = if (flickBubbleMenu) longPressBubbleHeightPx else 0f,
        longPressEditDragPx = if (flickBubbleMenu) longPressEditDragPx else 0f,
        onLongPressEdit = if (flickBubbleMenu) longPressEdit else null,
        onLongPressCommitText = if (flickBubbleMenu) onLongPressCommitText else null,
        onLongPressDownAction = onLongPressDownAction,
        longPressDownActionLabel = longPressDownActionLabel,
        longPressDownThresholdPx = if (flickBubbleMenu) longPressDownThresholdPx else 0f,
        onLongPressSelect = when {
            flickBubbleMenu -> onLongPressSelect
            flickLongPressNow -> null
            else -> { item ->
                if (flickDownLabel != null && item == flickDownLabel) keyOnSwipeDown?.invoke(item) else onFlickLongPress?.invoke()
                Unit
            }
        },
        onLongPress = if (!flickBubbleMenu && flickLongPressNow) { { onFlickLongPress?.invoke() } } else null,
        longPressBubbleText = if (flickBubbleMenu) null else flickLongPressLabel?.takeIf { flickLongPressNow },
        longPressTimeoutMillis = if (flickBubbleMenu) (longPressTimeoutMillis ?: 400L)
            else if (flickLongPressNow) inputPreferences.symbolLongPressMs
            else inputPreferences.scaledLongPressMs(T9_DIGIT_LONG_PRESS_MS),
        onLongPressFeedback = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) },
    ) else KeyGestureActions(
        text = text,
        onTap = tapOrCtrl,
        // 落点校准接在这一下点按上（见 [LetterTapCalibration]）：改判过就由它把结果字母送出去。
        letterTap = letterTap,
        onPress = { com.kingzcheung.xime.perf.PerfProbe.beginKey(); com.kingzcheung.xime.perf.PerfProbe.mark(com.kingzcheung.xime.perf.PerfProbe.TAP); setIsPressed(true); resetDiscRevealed(); onPress?.invoke() },
        onRelease = { setIsPressed(false); release?.invoke() },
        // 长按到点后（角标已输入或弹出菜单）方向盘收起，和拂动键一样只留长按气泡。
        onPreview = onPreviewState,
        // 上下滑一律在键内渐变：要输入的符号从它那一角随手指拖到键中间（用户 11-22）。
        // 「上方/下方角标提示」只管平时键上画不画角标，不再决定滑动时是渐变还是气泡；没画角标时从那一角淡入。
        // 气泡只给长按（长按输入、长按菜单）。
        inlineVerticalPreview = true,
        upText = upHint,
        downText = downHint,
        upPreviewText = upCornerLabel?.takeIf { it.isNotEmpty() } ?: upHint,
        downPreviewText = downCornerLabel?.takeIf { it.isNotEmpty() } ?: downHint,
        onUp = keyOnSwipe,
        onDown = keyOnSwipeDown,
        longPressItems = longPressItems.orEmpty(),
        longPressCenterItems = longPressCenterItems,
        longPressFixedOrder = longPressFixedOrder,
        longPressCancelBelow = longPressMenuFirst,
        onLeft = letters?.let { pair -> {
            onLetterSelection?.let { select ->
                com.kingzcheung.xime.service.CustomMergedSwipe.dispatch(customLayout, letterGroup, pair.first, select)
            }
            Unit
        } } ?: onSwipeLeft,
        // 「字母键显示大写」只改显示：方向提示跟键帽一样大写，送出的仍是 letters 原样。
        leftText = letters?.first?.let { if (inputPreferences.uppercaseKeyLabels) it.uppercase() else it } ?: swipeLeftText,
        onRight = letters?.let { { onLetterSelection?.invoke(it.second); Unit } } ?: onSwipeRight,
        rightText = letters?.second?.let { if (inputPreferences.uppercaseKeyLabels) it.uppercase() else it } ?: swipeRightText,
        horizontalThresholdDp = if (letters != null) normalizeLetterSwipeDistance(inputPreferences.fourteenLetterSwipeDp)
            else normalizeSymbolSwipeDistance(inputPreferences.symbolSwipeDp),
        // 上下滑输入符号与按键自定义滑动动作共用距离（#426，默认 50dp）；双字母键左右滑与拂动键共用选字母距离。
        verticalThresholdDp = normalizeSymbolSwipeDistance(inputPreferences.symbolSwipeDp),
        reserveHorizontalSwipe = letters != null,
        // 14 键双字母键四个方向都有东西：不管开不开方向盘，都按松手时落在哪个 45° 扇区算，和日语假名、九键拂动一样。
        // 以前键内模式沿用 26 键的锁轴：先往上拖就一直算上，要先拖回中线附近才换成左右，同一个位置出什么取决于刚才怎么拖，
        // 范围说不清、换方向时一下跳过去（用户 11-22）。现在键上画出的扇区（[KeyFlickSector]）就是判定范围。
        freeDirection = letters != null,
        // 横滑动作（如九键 0 键左滑「上一项」）和上下滑一样在键内渐变，不再弹旧的滑动浮窗（用户 10-24）。
        inlineHorizontalPreview = true,
        longPressDrawableIds = longPressDrawableIds.orEmpty(),
        onLongPressEdit = longPressEdit,
        longPressEditDragPx = longPressEditDragPx,
        longPressBubbleHeightPx = longPressBubbleHeightPx,
        keyWidth = buttonWidth,
        longPressMenuGrid = longPressMenuGrid,
        longPressTextMenu = longPressTextMenu,
        onLongPressSelect = onLongPressSelect,
        onLongPress = onDirectLongPress?.takeIf { longPressItems.isNullOrEmpty() },
        longPressBubbleText = directLongPressLabel?.takeIf { longPressItems.isNullOrEmpty() && it.isNotEmpty() },
        longPressItemKinds = longPressItemKinds.orEmpty(),
        longPressBottomCount = longPressBottomCount,
        longPressGridShape = longPressGridShape,
        longPressCellWidth = longPressCellWidth,
        onLongPressCommitText = onLongPressCommitText,
        longPressTimeoutMillis = longPressTimeoutMillis
            ?: inputPreferences.symbolLongPressMs.takeIf { !longPressItems.isNullOrEmpty() || onDirectLongPress != null },
        bubbleTimeoutMillis = inputPreferences.scaledLongPressMs(LETTER_BUBBLE_LONG_PRESS_MS),
        onLongPressFeedback = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) },
    ).let { rawActions ->
        // 九键拂动键自己定好了四个方向的字母和长按（上面那一段），不再套角标那一套：以前这里把向上拂出的字母也当角标清掉了。
        if (flick != null) return@let rawActions
        val style = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        val rawBindings = visibleLetterBindings(
            if (inputActions.englishLetters) inputPreferences.englishLetterSwipes
            else inputPreferences.chineseSwipesFor(style.geometryScope),
            letterGroup, inputPreferences, style)
        val letterBindings = activeLetterSwipeBindings(rawBindings, letterGroup, letterSwipeLayout)
        val canBindLetterSwipes = letterBindings.isNotEmpty() &&
            flick == null && inputActions.onLetterSwipeAction != null
        val boundMenuCorners = if (canBindLetterSwipes)
            com.kingzcheung.xime.settings.LetterSwipeBindings.cornerLabels(
                letterBindings, letterGroup!!.lowercase(), inputPreferences.reverseSymbolSwipe)
        else (null to null)
        // 仅在滑动被接管（nonCornerSlide）时提前挂载自定义上下动作以收进两格长按菜单；未接管时仍在 withSymbolSwipeDirection 之后挂载，保持自定义物理方向不被反转。
        val actions = if (nonCornerSlide && canBindLetterSwipes) {
            rawActions.withLetterSwipes(letterGroup!!.lowercase(), letterBindings, inputActions.onLetterSwipeAction!!)
        } else rawActions
        val longPressSymbolInput = symbolInputText.takeUnless { accentLongPressPriority }
        val menuUpper = boundMenuCorners.first ?: symbolInputText ?: upMenuLabel
        val menuLower = boundMenuCorners.second ?: symbolInputDownText ?: downMenuLabel
        val hasBoundCorners = boundMenuCorners.first != null || boundMenuCorners.second != null
        // 凡当前键的上下滑确实被本键盘的滑行、键盘手写或激活中的笔画辅助接管（排除九键数字键与四向拂动键），
        // 不论是 26 键单字母键还是 14/合并键，一律用两格长按气泡同时提供上角标和下角标，绝不让画在键面上的下角标变成死角标。
        val twoCornerLongPressMenu = nonCornerSlide && (cornerRoutes.inMenu || hasBoundCorners) && !t9GlideOwnsDrag && flick == null &&
            (menuUpper != null || menuLower != null)
        val adapted = if (!cornerSymbols && !hasBoundCorners) actions
        else if (longPressMenuFirst && !longPressItems.isNullOrEmpty()) actions
        // 九键滑行接管 2～9 键时，T9DigitKey 已提供「大写 数字 小写」长按气泡并默认选中数字、松手触发，不被立即上屏覆盖。
        // 下角标排在后面，往右挪过去松手出（以前九键滑行把下角标藏掉，12-13）。
        else if (t9GlideOwnsDrag && !longPressItems.isNullOrEmpty()) actions.withLetterBubbleCorners(null,
            menuLower.takeIf { cornerSymbols || boundMenuCorners.second != null })
        // 外语键盘带变音气泡的键（上角标故意不进默认项）：开了滑行时角标排在变音字母后面，默认项不变，但打得到（12-13）。
        else if (twoCornerLongPressMenu && longPressSymbolInput == null && boundMenuCorners.first == null &&
            !longPressItems.isNullOrEmpty() && longPressCenterItems.isNullOrEmpty())
            actions.withLetterBubbleCorners(
                menuUpper.takeIf { cornerSymbols },
                menuLower.takeIf { cornerSymbols || boundMenuCorners.second != null },
            )
        else if (twoCornerLongPressMenu)
            actions.withGlideCornerMenu(
                menuUpper.takeIf { cornerSymbols || boundMenuCorners.first != null },
                menuLower.takeIf { cornerSymbols || boundMenuCorners.second != null },
                inputPreferences.symbolLongPressMs,
            )
        else if (!nonCornerSlide && cornerSymbols && symbolInputMode == SymbolInputMode.SWIPE_UP && !longPressItems.isNullOrEmpty())
            actions.withLetterBubbleCorners(longPressSymbolInput, symbolInputDownText)
        // 底排标点固定上滑（空格两侧标点、数字键盘点键）：角标滑动开启时上滑和长按都输入角标；其他滑动功能开启时只留长按。
        else actions.withSymbolInput(if (keepSymbolSwipeOnLongPress && !nonCornerSlide) SymbolInputMode.LONG_PRESS else symbolInputMode,
            longPressSymbolInput, keepSymbolSwipeOnLongPress && !nonCornerSlide, inputPreferences.symbolLongPressMs)
        // 非「角标符号」滑动功能真正接管当前键时，长按已从 onUp/onDown 取走回调，剩下的键上滑动清零让位，保持同一时刻只有一种滑动功能。
        if (nonCornerSlide) adapted.copy(
            onUp = if (upMenuLabel != null || boundMenuCorners.first != null) null else adapted.onUp,
            onDown = if (downMenuLabel != null || boundMenuCorners.second != null) null else adapted.onDown,
            onLeft = if (hasHorizontalLetterSwipe(letterBindings, letterGroup)) null else adapted.onLeft,
            onRight = if (hasHorizontalLetterSwipe(letterBindings, letterGroup)) null else adapted.onRight,
            upText = if (upMenuLabel != null || boundMenuCorners.first != null) null else adapted.upText,
            downText = if (downMenuLabel != null || boundMenuCorners.second != null) null else adapted.downText,
            leftText = if (hasHorizontalLetterSwipe(letterBindings, letterGroup)) null else adapted.leftText,
            rightText = if (hasHorizontalLetterSwipe(letterBindings, letterGroup)) null else adapted.rightText,
            upPreviewText = if (upMenuLabel != null || boundMenuCorners.first != null) null else adapted.upPreviewText,
            downPreviewText = if (downMenuLabel != null || boundMenuCorners.second != null) null else adapted.downPreviewText,
            blockUpSwipe = adapted.blockUpSwipe || upMenuLabel != null || boundMenuCorners.first != null,
            blockDownSwipe = adapted.blockDownSwipe || downMenuLabel != null || boundMenuCorners.second != null,
        )
        // 角标 + 笔画：上下滑留给角标，长按再给一份上下两格（打拼音时上下滑归笔画，只剩长按出符号）。
        else if (strokeKeepsCorners && adapted.longPressItems.isEmpty() && adapted.onLongPress == null)
            adapted.withGlideCornerMenu(
                menuUpper.takeIf { cornerSymbols || boundMenuCorners.first != null },
                menuLower.takeIf { cornerSymbols || boundMenuCorners.second != null },
                inputPreferences.symbolLongPressMs,
            ).copy(onUp = adapted.onUp, onDown = adapted.onDown,
                blockUpSwipe = adapted.blockUpSwipe, blockDownSwipe = adapted.blockDownSwipe)
        else adapted
    }.let {
        if (followSymbolSwipeDirection) it.withSymbolSwipeDirection(inputPreferences.reverseSymbolSwipe) else it
    }


@Composable
fun SwipeableKeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    layoutMode: ButtonLayout = ButtonLayout.STANDARD,
    icon: Painter? = null,
    /** 主图标基准尺寸，随键帽缩放；细小的图标（如箭头）可调大。 */
    iconSizeDp: Float = KeyboardKeyMetrics.FunctionIconSize.value,
    swipeText: String? = null,
    swipeDownText: String? = null,
    /** 下滑文本显示在按键上（气泡为空，用于 display:key） */
    swipeDownKeyLabel: String? = null,
    /** 九键数字键下方角标绑定的内置快捷动作 ID；图标模式下按动作画图标。 */
    swipeDownActionId: String? = null,
    /** 上滑文本显示在按键上（气泡则为空，用于 display:bubble） */
    swipeUpKeyLabel: String? = null,
    /** All corner-symbol keys use the same preference; dedicated icon actions are separate. */
    followSymbolSwipeDirection: Boolean = true,
    /** 角标固定上滑且长按也输入（「底排标点固定上滑」）；不跟全局「长按输入/滑动输入」走。 */
    keepSymbolSwipeOnLongPress: Boolean = false,
    /** 长按先出 [longPressItems] 的菜单，不让「长按输入角标」顶掉（注音逗号键的标点菜单）；角标照旧能滑出来。 */
    longPressMenuFirst: Boolean = false,
    /**
     * 外语键盘带变音/双写字母长按气泡的键（德语 ä/ö/ü/ß、法语/西语/俄语/韩语等）：
     * [symbolInputText] 保留真实上角标符号以便关闭「角标符号」时一并隐藏并停用（#1083），
     * 但长按优先保留变音字母菜单，不被「长按输入角标」顶掉。
     */
    accentLongPressPriority: Boolean = false,
    /** Literal upper-hint input, independent of whether its visual hint is enabled. */
    symbolInputText: String? = null,
    /** 下角标直接上屏的那个符号（不受「下方角标提示」开关影响）；26 键滑行时放进长按弹出的两格，见 [withGlideCornerMenu]。 */
    symbolInputDownText: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    swipeLeftText: String? = null,
    /** 左滑预览用的图标（有主图标的键用，如 0 键「上一项」左箭头）；null 时显示 [swipeLeftText]。 */
    swipeLeftIcon: Painter? = null,
    /** 右滑动作（与左滑成对，如 0 键右滑「下一项」）；14 键字母对的右半字母优先。 */
    onSwipeRight: (() -> Unit)? = null,
    swipeRightText: String? = null,
    swipeRightIcon: Painter? = null,
    letterGroup: String? = null,
    onLetterSelection: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onLongPressSelect: ((String) -> Unit)? = null,
    /** 直接长按触发（不弹菜单，例如数字行自定义长按动作）；仅在 [longPressItems] 为空时生效。 */
    onDirectLongPress: (() -> Unit)? = null,
    /** 直接长按气泡显示的文字。 */
    directLongPressLabel: String? = null,
    longPressItems: List<String>? = null,
    /**
     * 与 [longPressItems] 平行的语义（九键：字母进拼音、自定义字符直接上屏）。
     * 不给（null / 空）时完全走老路：松手一律当 [onLongPressSelect]。
     */
    longPressItemKinds: List<LongPressItemKind>? = null,
    /** 九键底部一行的项数（含汉字、符号、多字符）；底部居中和命中用它，不用 LETTER 数。 */
    longPressBottomCount: Int = 0,
    /** 气泡的列×行；null 时按项数自动算（[KeyboardKeyMetrics.longPressGridShape]）。九键要列数下限时自己给。 */
    longPressGridShape: Pair<Int, Int>? = null,
    /** 长按气泡里「自定义字符」那一项被选中：直接上屏（字母仍走 [onLongPressSelect]）。 */
    onLongPressCommitText: ((String) -> Unit)? = null,
    /**
     * 长按气泡出来后往下拉够 [longPressDownBubbles] 个气泡高就进动作态（气泡收起、标签在键面中央），
     * 松手执行它；拉回来退回选格。null / 0 = 不支持（九键拂动开着、圆盘关着时才传）。
     */
    onLongPressDownAction: (() -> Unit)? = null,
    longPressDownActionLabel: String? = null,
    /** 下拉多远算进动作态，单位是「气泡主体高」（和上推编辑那个阈值同一个尺度）。 */
    longPressDownBubbles: Float = 0f,
    /** 长按到点时排在手指下、默认选中的项（见 [KeyGestureActions.longPressCenterItems]）。 */
    longPressCenterItems: List<String> = emptyList(),
    /** 长按菜单原样排、不按左右半边翻转（见 [KeyGestureActions.longPressFixedOrder]）。 */
    longPressFixedOrder: Boolean = false,
    longPressDrawableIds: List<Int>? = null,
    /**
     * 气泡出来后手指往上推 [KeyGestureActions.onLongPressEdit] 那个距离（至少三个气泡主体高，网格行多时更远）就调它（打开这一键的长按气泡符号编辑面板），
     * 这一次手势不再上屏候选。只在长按气泡本身有候选时生效（[longPressItems] 非空）。
     */
    onLongPressEdit: (() -> Unit)? = null,
    /** 拂动选字母：依次为左、上、右、下（缺的方向保留原手势），长按执行 [onFlickLongPress]。 */
    flickLetters: List<String>? = null,
    onFlickLetter: ((String) -> Unit)? = null,
    onFlickLongPress: (() -> Unit)? = null,
    flickThresholdDp: Float = 24f,
    /** Long-press delay for [longPressItems]; null keeps the default menu delay. */
    longPressTimeoutMillis: Long? = null,
    /** Transparent row-edge space belongs to this key's gestures, but not its keycap. */
    edgeContentPadding: PaddingValues = PaddingValues(0.dp),
    /** 右上角角标文字（如 T9 数字键的数字浮标） */
    badgeText: String? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    swipeFontSize: androidx.compose.ui.unit.TextUnit = 10.sp,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /**
     * 九键数字键按住 !@# 当 Ctrl 时代表的字母（用户 11-03，见 [com.kingzcheung.xime.keyboard.CtrlShortcuts.t9Letter]）：
     * 拖到这个键上或另一根手指点它发 Ctrl+这个字母，键面换成这个字母的用途。null 时按键自己的字母（26/14 键）。
     */
    ctrlShortcutLetter: Char? = null,
    isTypingKey: Boolean = letterGroup != null,
    /** 调用方指定的皮肤键 id（数字行的 `numrow_<n>` 等）；为空时按文字/字母组推断（Cj KeyButton 167）。 */
    styleKeyIdOverride: String? = null,
    /** 居中显示的矢量图标（数字行绑定的按键功能 / 工具栏功能）。 */
    centerVectorIcon: ImageVector? = null,
    /** 居中显示的位图图标（数字行绑定的启动应用 / 插件按钮，保留原色）。 */
    centerBitmapIcon: ImageBitmap? = null,
) {
    com.kingzcheung.xime.perf.PerfProbe.recomposeKey(text)
    val customLayout = LocalCustomLayout.current
    val letterGeometry = LocalLetterGeometry.current
    val customAccent = LocalCustomAccent.current
    // 玻璃下键帽是按主题文字方向重新提亮/压暗的半透明材质，不是这里算出的底色；
    // 强调色文字要按玻璃键面（与普通文字同一方向的表面）取对比，否则会算成黑字压黑键。
    val glassLabelSurface = if (LocalKeyboardInputPreferences.current.frostedGlass.enabled)
        customLayoutGlassSurface(textColor) else null
    val resolvedColors = customLayoutKeyColors(customLayout, text, backgroundColor, textColor, customAccent, glassLabelSurface)
    // 字母键皮肤：单键色/透明键帽/组批色/底色透明度（Cj KeyButton 468–479）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive)
        com.kingzcheung.xime.settings.KeyCustomStyleStore.inferStyleKeyId(
            explicitId = styleKeyIdOverride, letterGroup = letterGroup, text = text) else null
    // 字母键盘主字的用户垂直偏移（dp）：叠在基础偏移之上；九键 / 笔画由 forNineGrid() 置空。
    val userMainOffsetYDp = if (badgeText == null && (letterGroup ?: text).let { g ->
            g.isNotEmpty() && g.length <= 3 && g.all(com.kingzcheung.xime.settings.LetterLanguage::isKeyLetter)
        }) {
        customStyle.activeTypography().keyTextOffsetYDp ?: 0f
    } else 0f
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, resolvedColors.first, resolvedColors.second)
    val swipeHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark)
    val resolvedBackground = customSkin?.first ?: resolvedColors.first
    val resolvedText = customSkin?.second ?: resolvedColors.second
    // 只有当前布局和当前语言确实由滑行、关掉「快速上下滑动出角标」时的键盘手写、九键拂动或笔画辅助接管键上滑动时，角标与自定义字母滑动才让位（12-10）。
    val inputPreferences = LocalKeyboardInputPreferences.current
    val inputActions = LocalKeyboardInputActions.current
    val flick = flickLetters?.takeIf { onFlickLetter != null && it.isNotEmpty() }
    val letterGlideOwnsDrag = LocalLetterGlide.current && letterGroup?.singleOrNull()?.lowercaseChar()?.let { it in 'a'..'z' } == true
    val t9GlideOwnsDrag = LocalT9GlideKeys.current != null && badgeText?.singleOrNull()?.let { it in '2'..'9' } == true
    val letterSwipeLayout = letterSwipeAvailable(LocalFourteenKeyLayout.current,
        customLayout?.mergedGroups?.isNotEmpty() == true)
    val mergedLetterSwipeActive = letterSwipeLayout && inputPreferences.fourteenLetterSwipeActive
    val strokeOn = inputPreferences.strokeAssistSlideActive && !inputActions.englishLetters && !mergedLetterSwipeActive && isTypingKey
    // 角标和笔画一起开（12-17 自由组合）：打拼音时那一笔由外层笔画手势在 Initial 阶段先接走（keyboardStrokeAssistGesture，
    // 20dp 起），键自己不用知道在不在打拼音——上下滑照旧给角标，长按另外弹出上下两个角标，打拼音时也出得了符号。
    // 不读 LocalStrokeAssistSlideActive：它跟着「在不在组词」变，读了每个词首、每次上屏整排字母键重组（12-15 平板 20261622，
    // KeysStayPutWhenComposingStartsTest 每种组合都过）。
    // 这个键盘的键上滑动给了别的功能（笔画筛选、关掉「快速上下滑动出角标」时的键盘手写、移动光标、关…，见 KeySlides）：
    // 打字键的角标改为长按弹出，空闲和打拼音时一样，不再「空闲出角标、打字时筛笔画」（他 12-13）。设置页的图用同一个函数算（KeyGesturePlan.kt）。
    // 26 键字母滑行只在角标要长按出（滑动＋长按、仅长按）时算占着；滑动输入、滑动＋气泡时上下滑仍归角标（keySwipeRoute）。
    val route = keySwipeRoute(letterGlideOwnsDrag, inputPreferences.glideTyping || inputPreferences.chineseGlideTyping,
        t9GlideOwnsDrag, flick != null, strokeOn,
        inputPreferences.cornersOnLongPress, isTypingKey, inputPreferences.symbolInputMode)
    val strokeKeepsCorners = route.strokeKeepsCorners
    val nonCornerSlide = route.nonCornerSlide
    val symbolInputMode = route.mode
    val letters = fourteenKeyLetters(letterGroup, mergedLetterSwipeActive && onLetterSelection != null)
    var isPressed by remember { mutableStateOf(false) }
    val release = keyReleaseOrShared(onRelease, onPress != null)
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    var longPressShown by remember { mutableStateOf(false) }
    // 方向圆盘只在手指拂出去或按住一会儿后出现；快速点按不弹（用户 11-03：只点不拂时轮盘让打字发卡）。
    var discRevealed by remember { mutableStateOf(false) }
    var buttonBounds by remember { mutableStateOf(Rect.Zero) }
    // 浮标按这一刻按键的位置画，见 [LiveBounds]。
    val liveBounds = remember { LiveBounds() }

    val view = LocalView.current
    val density = LocalDensity.current
    // Keys whose flick directions are fixed letters (nine-key flick mode, fourteen-key pairs)
    // show the kana direction disc while held. Labels come from the live gesture mapping.
    // 14 键里落单的字母键（l、m，分体或 Shift 拖动时拆开的单字母）和双字母键用同一个方向盘，
    // 不再一个出方向盘、一个键面渐变（用户 10-21）。
    val fourteenSingle = LocalFourteenKeyLayout.current && inputPreferences.fourteenLetterSwipeActive &&
        text.length == 1 && text[0].lowercaseChar() in 'a'..'z'
    val discKey = inputPreferences.flickDirectionDisc && (flick != null || letters != null || fourteenSingle)
    fun keyPreview(state: SwipeState): KeyFlickPreview? {
        if (discKey && state.movedOffPress()) discRevealed = true
        return discFlickPreview(state.keyFlick, discKey)
    }
    // 按键浮标和方向盘是同一个东西（用户 11-09）：按下先出按键浮标，方向盘一出来就把浮标收掉，
    // 不两个叠着；长按到点换成角标气泡。
    fun forwardPreview(state: SwipeState) {
        val discOwnsPress = discRevealed && state.isPressed && !state.isLongPress && state.keyFlick == null
        onSwipeStateChange?.invoke(if (discOwnsPress) SwipeState() else state, liveBounds.current(buttonBounds, "key $text"))
    }
    // In flick mode the held key's own value (the digit) is a one-item long-press popup: it shows
    // what will be entered and commits only on release, like every other long-press choice.
    // 「长按输入」（关闭角标滑动）时和其他布局的角标一样：按满设定时长立刻输入，气泡显示它，松手消失（用户 11-08）。
    val flickLongPressLabel = (badgeText ?: swipeText ?: text).takeIf { onFlickLongPress != null }
    fun flickAt(index: Int): String? = flick?.getOrNull(index)
    fun flickAction(index: Int): (() -> Unit)? = flickAt(index)?.let { letter -> { onFlickLetter?.invoke(letter); Unit } }
    // 按住符号键当 Ctrl 时，另一根手指点字母发 Ctrl+字母，不打字（用户 10-24）。
    val ctrlTargets = LocalShiftSlideTargets.current
    // 14 键快捷键键面出来前双字母键还没拆开：按点在左半还是右半决定是哪个字母，和拆开后的位置一样（用户 10-31）。
    val ctrlTapFraction = remember { floatArrayOf(0.5f) }
    // 自建布局里的合并键（we、rt）和 14 键一样：按住 Ctrl 时按字母拆开，各出各的快捷键（用户 11-17）。
    val pairedLetterKeys = LocalFourteenKeyLayout.current || customLayout?.mergedGroups?.isNotEmpty() == true
    val tapOrCtrl: () -> Unit = {
        val letters = letterGroup ?: text
        val pick = ctrlShortcutLetter?.toString()
            ?: if (pairedLetterKeys && letters.length == 2 && ctrlTargets?.ctrl == true)
            letters[if (ctrlTapFraction[0] < 0.5f) 0 else 1].toString() else letters
        if (ctrlTargets?.ctrlTap(pick) != true) onClick()
    }
    val reserveDragForGlide = route.letterGlideTakesVertical || t9GlideOwnsDrag
    val letterDragClaimKeys = LocalLetterDragClaimKeys.current
    // 九键滑行接管拖动的数字键往下滑打不出下角标：左下角不画（用户 11-11）。26 键字母滑行在角标要长按出时接管上下滑，角标走长按菜单
    // （[withGlideCornerMenu]），下角标打得到，照旧画（用户 11-11「关闭数字行滑行打不出 !@#」）。
    // 开着「快速上下滑动出角标」（默认）时手写不占拖动（用户 11-25）：上下滑、预览都归按键，手写只在判定成立后才遮断，角标照旧画；关掉则按上游规则归手写。
    // 「上下滑输入符号」关着时（用户 11-14：关了提示还能滑出符号，要能真关）：直接上屏的角标不接上下滑、也不接长按。
    // 用户给字母设的上下滑动作（撤销、复制这类）和功能键的滑动不是角标，照旧。
    val cornerSymbols = inputPreferences.cornerSymbolInput
    val upSymbol = symbolInputText?.takeIf { it.isNotBlank() }
    val downSymbol = symbolInputDownText?.takeIf { it.isNotBlank() }
    // 滑不出来的角标也不画（用户 11-16：功能关了还显示上下角标）。用户给这个字母设了动作的那一角照画动作名。
    // 只是不画，「上方/下方角标提示」存的值不动，功能打开后照原来的显示。
    val boundCorners = if (cornerSymbols || letterGroup == null || letterGroup.length !in 1..2) null to null
        else letterSwipeCornerLabels(letterGroup.lowercase())
    val upCornerOff = !cornerSymbols && upSymbol != null && boundCorners.first == null
    val downCornerOff = !cornerSymbols && downSymbol != null && boundCorners.second == null
    val upCornerLabel = (swipeUpKeyLabel ?: swipeText).takeUnless { upCornerOff }
    // 画出来的角标一定打得到（他 12-13，见 KeyCorners.kt）：九键滑行时下角标也放进长按那一排，照画。
    val downCornerLabel = swipeDownKeyLabel.takeUnless { downCornerOff }
    val keyOnSwipe = onSwipe.takeUnless { !cornerSymbols && upSymbol != null }
    val keyOnSwipeDown = onSwipeDown.takeUnless { !cornerSymbols && downSymbol != null }
    // 长按那一排里角标写什么：直接上屏的写符号，用户设的动作（撤销、复制）写键上画的名字。
    val upMenuLabel = upSymbol ?: (swipeUpKeyLabel?.takeIf { it.isNotBlank() } ?: swipeText)?.takeIf { it.isNotBlank() && !upCornerOff && keyOnSwipe != null }
    val downMenuLabel = downSymbol ?: (swipeDownKeyLabel?.takeIf { it.isNotBlank() } ?: swipeDownText)?.takeIf { it.isNotBlank() && !downCornerOff && keyOnSwipeDown != null }
    // 这个键的上下滑归谁、两个角标各怎么打（KeyCorners.kt，KeyCornersTest 每个布局 × 每种键上滑动都跑）。
    val cornerRoutes = keyCornerRoutes(
        owner = when { flick != null -> KeySlideOwner.FLICK; nonCornerSlide -> KeySlideOwner.OTHER; else -> KeySlideOwner.CORNER },
        upPresent = upMenuLabel != null, downPresent = downMenuLabel != null,
        longPressInput = symbolInputMode == SymbolInputMode.LONG_PRESS,
    )
    // 九键拂动四个方向都是字母，下角标只能放进长按（他 12-13：下角标画着却只能出上角标）。有两个时弹一排，默认上角标（数字）。
    val flickDownLabel = downMenuLabel?.takeIf { cornerRoutes.down == CornerRoute.MENU && flick != null && it != flickLongPressLabel }
    val flickMenu = listOfNotNull(flickLongPressLabel, flickDownLabel)
    val flickLongPressNow = flickLongPressLabel != null && flickDownLabel == null &&
        inputPreferences.symbolInputMode == SymbolInputMode.LONG_PRESS
    // 角标提示关着时键上不画角标，滑动时照样提示要输入的符号（用户 11-14：长按有提示，上下滑没有）。
    val upHint = swipeText?.takeIf { it.isNotEmpty() && !upCornerOff } ?: upSymbol?.takeIf { keyOnSwipe != null }
    val downHint = swipeDownText?.takeIf { it.isNotEmpty() && !downCornerOff } ?: downSymbol?.takeIf { keyOnSwipeDown != null }
    // 滑到哪个键按哪个键（用户 11-14，像三星键盘）：这个键盘「输入角标」关着、没开滑行和左右滑移动光标时四面都算。
    // 12-18「无」不吞按键：四类键盘的打字键上，没有动作的那个方向（仅长按的上下、滑动＋长按的另一个方向、没有某个角标的键）
    // 滑出去松手也按手指下的键；四面都算的只有输入角标关着、或「仅长按」时（原来选「关」的手感），开着光标时左右归光标。
    val cursorOwnsSides = inputPreferences.cursorGesture == CursorGestureMode.KEYBOARD
    val slideTapsAll = !cornerSymbols && !nonCornerSlide && !cursorOwnsSides
    val slideTapsVacant = inputPreferences.vacantSlideTaps && isTypingKey && flick == null
    val slideTaps = (slideTapsAll || slideTapsVacant) && !reserveDragForGlide && !LocalLetterGlide.current &&
        LocalT9GlideKeys.current == null && ctrlTargets != null
    val slideTapSides = !cursorOwnsSides && (!cornerSymbols || inputPreferences.cornersOnLongPress)
    // 这个键在键盘坐标里的左上角（和 Shift 拖动用的 dragBounds 同一坐标），手指在键里的位置加上它就是键盘坐标。
    val slideOrigin = remember { floatArrayOf(0f, 0f) }
    val menuKeyboard = LocalLongPressMenuKeyboard.current
    // 气泡主体（一行）的高度和底边离按键顶边的空：和 measureSwipeBubble 算的同一份，随键帽放大。
    // 一个给网格每格的高度，一个给「往上推多高算编辑」（气泡本身 + 上方两个气泡高）。
    val bubbleReferenceHeight = bubbleReferenceHeightDp()
    fun bubbleBodyHeight(keyHeightPx: Float) = bubbleBodyHeightPx(density, keyHeightPx, bubbleReferenceHeight)
    fun bubbleGap(keyHeightPx: Float) = bubbleGapPx(density, keyHeightPx, bubbleReferenceHeight)
    // 长按菜单的格宽按内容实测：最宽一项加左右内边距，文字不会挤到隔壁格。
    // 九键（显式给了列行）下限是 40dp，其余沿用原来的下限（一个键宽，两格时 1.5 键宽）；
    // 短内容维持现在的紧凑样子，放不下才撑宽。上限不在这里卡，由网格按键盘可用宽收住。
    // 字号和气泡绘制用同一份（随键帽缩放与字号倍率）；图标菜单没有文字，不测。
    val longPressCellWidth: Float? = run {
        val items = longPressItems.orEmpty()
        if (items.isEmpty() || longPressDrawableIds?.isNotEmpty() == true) null else {
            val keyHeight = buttonBounds.height.coerceAtLeast(1f)
            val scale = bubbleScaleFor(density, keyHeight, bubbleReferenceHeight)
            val textScale = (inputPreferences.keyTextScale * (customStyle.activeTypography().keyTextScale ?: 1f))
                .coerceIn(0.8f, 1.5f)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = with(density) { 16.sp.toPx() } * scale * textScale
                typeface = AppFonts.keyLabelTypeface
            }
            val widest = items.maxOf { paint.measureText(it) }
            val padding = with(density) { 12.dp.toPx() } * scale
            val contentWidth = widest + 2f * padding
            if (longPressGridShape != null) maxOf(contentWidth, with(density) { 40.dp.toPx() } * scale)
            else maxOf(contentWidth, buttonBounds.width.coerceAtLeast(1f))
        }
    }
    // 长按菜单的格子在键本地坐标里的位置，和气泡按同样的键、键盘位置算（见 processSwipeState 换成键盘坐标那一步）。
    val longPressMenuGrid: (Int, Boolean) -> LongPressMenuGrid = { count, iconMenu ->
        val key = liveBounds.current(buttonBounds, "key $text")
        val keyboard = menuKeyboard?.invoke()
        val keyLeft = if (keyboard != null) key.left - keyboard.left else 0f
        val grid = KeyboardKeyMetrics.longPressMenuGrid(keyLeft, key.width, count, iconMenu,
            keyboard?.width, with(density) { KeyboardKeyMetrics.LongPressMenuMargin.toPx() },
            cellHeightPx = bubbleBodyHeight(key.height), gapPx = bubbleGap(key.height),
            shape = longPressGridShape, cellWidthPx = longPressCellWidth)
        grid.copy(left = grid.left - keyLeft)
    }
    // 文字长按菜单：排法、默认项、格宽和气泡（measureSwipeBubble）按同一个键、同一个键盘宽算。
    val longPressTextMenu: (List<String>, List<String>, Boolean) -> LongPressTextMenu = { items, nearFirst, fixed ->
        val key = liveBounds.current(buttonBounds, "key $text")
        val keyboard = menuKeyboard?.invoke()
        val keyLeft = if (keyboard != null) key.left - keyboard.left else 0f
        val (ordered, anchor) = KeyboardKeyMetrics.longPressMenuOrder(items, nearFirst, fixed,
            keyLeft + key.width / 2f, keyboard?.width)
        val cells = KeyboardKeyMetrics.longPressTextMenuCells(keyLeft, key.width, ordered, anchor, keyboard?.width,
            with(density) { KeyboardKeyMetrics.LongPressMenuMargin.toPx() }, density.density)
        LongPressTextMenu(ordered, anchor, cells.cellWidth)
    }
    // 「编辑」只在长按气泡本身有候选时接：气泡出来了往上推才用得上（见 [KeyGestureActions.onLongPressEdit]）。
    val longPressEdit = onLongPressEdit?.takeIf { !longPressItems.isNullOrEmpty() }
    // 「往上推多高算编辑」的基础距离（三个气泡高）；气泡本身的高度也一并给出去，行数多时手势那边按行数把它推远。
    val longPressBubbleHeightPx = bubbleBodyHeight(buttonBounds.height.coerceAtLeast(1f))
    val longPressEditDragPx = longPressBubbleHeightPx * LONG_PRESS_EDIT_DRAG_BUBBLES
    // 长按后往下拉进动作态的距离（九键拂动 + 长按气泡共存）：气泡高 × 给定倍数。
    val longPressDownThresholdPx = longPressDownBubbles * longPressBubbleHeightPx
    // 拂动 + 真气泡（九键新模式）：长按走网格那套，而不是拂动分支原来的「一格数字」。
    // 圆盘开着时调用方不会传 shape，所以这里自然还是老路。
    val flickBubbleMenu = flick != null && longPressGridShape != null
    // 落点校准（见 [LetterTapCalibration]）：这套键盘参与、点按真能上屏、这颗键上又有字母时才建。
    // 开关、布局都在键盘那边判过了——它只在这套键盘用得上时提供指纹（[LocalTapFieldCalibration]）。
    // 合并键（一个键帽两个字母）在键表里就是一颗键：代表字母是组里第一个，点按送出的就是它（十四键除外，
    // 那边点按送整组）；滑出的第二个字母走横滑那条路，不经过这里，既不判也不记。拂动键、功能键照旧不接。
    val tapFieldFingerprint = LocalTapFieldCalibration.current
    val letterGroupText = letterGroup ?: ""
    val ownLetter = letterGroupText.firstOrNull()?.lowercaseChar()?.takeIf { it in 'a'..'z' }
    val letterTap = if (tapFieldFingerprint != null && flick == null && ownLetter != null && onLetterSelection != null) {
        LetterTapCalibration(
            letter = ownLetter,
            uppercase = letterGroupText.first().isUpperCase(),
            // 几何在按下时才取：按键落位、转屏、换布局都会改它，这层只管问它要现在那一份。
            // 用 tapFieldKeys 而不是 snapshot：那里是一颗键一项（合并键也在里面，代表字母是组里第一个）。
            geometry = { letterGeometry?.tapFieldKeys().orEmpty() },
            // 判定要跟场里的数同一个单位（场按 dp 存），量出来的矩形是像素，这里给换算用的密度。
            pixelsPerDp = density.density,
            // Ctrl 组合键不是打字：按住符号键当 Ctrl 时点字母是发快捷键，不判也不记。
            ctrlHeld = { ctrlTargets?.ctrl == true },
            tap = tapOrCtrl,
            // 改判后送出去什么由校准那边从键表里取（合并键送整组、单字母键送自己，见 [TapKey.send]），
            // 这里只是一个「把这串字上屏」的口子。
            deliver = onLetterSelection,
        )
    } else null
    val gestureActions = buildSwipeableKeyActions(
        flick = flick,
        flickAt = { index -> flickAt(index) },
        flickAction = { index -> flickAction(index) },
        text = text,
        tapOrCtrl = tapOrCtrl,
        setIsPressed = { isPressed = it },
        resetDiscRevealed = { discRevealed = false },
        onPress = onPress,
        release = release,
        onPreviewState = { state -> flickPreview = keyPreview(state); longPressShown = state.isLongPress; forwardPreview(state) },
        flickThresholdDp = flickThresholdDp,
        buttonWidth = buttonBounds.width,
        longPressTextMenu = longPressTextMenu,
        flickBubbleMenu = flickBubbleMenu,
        longPressItems = longPressItems,
        flickLongPressNow = flickLongPressNow,
        flickMenu = flickMenu,
        flickLongPressLabel = flickLongPressLabel,
        longPressItemKinds = longPressItemKinds,
        longPressBottomCount = longPressBottomCount,
        longPressGridShape = longPressGridShape,
        longPressCellWidth = longPressCellWidth,
        longPressMenuGrid = longPressMenuGrid,
        longPressBubbleHeightPx = longPressBubbleHeightPx,
        longPressEditDragPx = longPressEditDragPx,
        longPressEdit = longPressEdit,
        onLongPressCommitText = onLongPressCommitText,
        onLongPressDownAction = onLongPressDownAction,
        longPressDownActionLabel = longPressDownActionLabel,
        longPressDownThresholdPx = longPressDownThresholdPx,
        onLongPressSelect = onLongPressSelect,
        flickDownLabel = flickDownLabel,
        keyOnSwipeDown = keyOnSwipeDown,
        onFlickLongPress = onFlickLongPress,
        longPressTimeoutMillis = longPressTimeoutMillis,
        onDirectLongPress = onDirectLongPress,
        directLongPressLabel = directLongPressLabel,
        inputPreferences = inputPreferences,
        view = view,
        letterTap = letterTap,
        upHint = upHint,
        downHint = downHint,
        upCornerLabel = upCornerLabel,
        downCornerLabel = downCornerLabel,
        keyOnSwipe = keyOnSwipe,
        letters = letters,
        onLetterSelection = onLetterSelection,
        customLayout = customLayout,
        letterGroup = letterGroup,
        onSwipeLeft = onSwipeLeft,
        swipeLeftText = swipeLeftText,
        onSwipeRight = onSwipeRight,
        swipeRightText = swipeRightText,
        longPressCenterItems = longPressCenterItems,
        longPressFixedOrder = longPressFixedOrder,
        longPressMenuFirst = longPressMenuFirst,
        longPressDrawableIds = longPressDrawableIds,
        inputActions = inputActions,
        letterSwipeLayout = letterSwipeLayout,
        nonCornerSlide = nonCornerSlide,
        symbolInputText = symbolInputText,
        accentLongPressPriority = accentLongPressPriority,
        upMenuLabel = upMenuLabel,
        symbolInputDownText = symbolInputDownText,
        downMenuLabel = downMenuLabel,
        cornerRoutes = cornerRoutes,
        t9GlideOwnsDrag = t9GlideOwnsDrag,
        cornerSymbols = cornerSymbols,
        symbolInputMode = symbolInputMode,
        keepSymbolSwipeOnLongPress = keepSymbolSwipeOnLongPress,
        strokeKeepsCorners = strokeKeepsCorners,
        followSymbolSwipeDirection = followSymbolSwipeDirection
    )
    val bindings = if (nonCornerSlide) emptyMap()
        else visibleLetterBindings(
            if (inputActions.englishLetters) inputPreferences.englishLetterSwipes
            else inputPreferences.chineseSwipesFor(customStyle.geometryScope),
            letterGroup, inputPreferences, customStyle)
    val activeBindings = activeLetterSwipeBindings(bindings, letterGroup, letterSwipeLayout)
    val effectiveActions = if (activeBindings.isEmpty() || flick != null || inputActions.onLetterSwipeAction == null) gestureActions
        else gestureActions.withLetterSwipes(letterGroup!!.lowercase(), activeBindings, inputActions.onLetterSwipeAction)
    // 生效的手势与「滑出去按手指下的键」那一层改写收在子函数里：改写要把整份动作的字段摊成二十多个入参，
    // 收出去以后这一层不必在最深处为那次调用腾出一整段连续寄存器。
    val currentActions by rememberSwipeableKeyCurrentActions(
        effectiveActions = effectiveActions,
        slideTaps = slideTaps,
        slideTapSides = slideTapSides,
        ctrlTargets = ctrlTargets,
        flick = flick,
        slideOrigin = slideOrigin,
    )
    // 门禁测试拿键上实际挂的手势和设置页算的比对（KeyGesturePlanGateTest）；平时是 null，不做事。
    LocalKeyActionsProbe.current?.let { probe -> androidx.compose.runtime.SideEffect { probe(letterGroup ?: text, currentActions) } }

    // 同一组文字只建一次：手指移动时圆盘不因标签“换了个对象”而整个重画。
    val discLabels = if (flick == null && letters == null && !fourteenSingle) null else gestureActions.let { actions ->
        val left = actions.leftText
        val up = actions.upPreviewText ?: actions.upText
        val right = actions.rightText
        val down = actions.downPreviewText ?: actions.downText
        remember(text, left, up, right, down) {
            buildMap {
                put(KanaFlickDirection.TAP, text)
                left?.let { put(KanaFlickDirection.LEFT, it) }
                up?.let { put(KanaFlickDirection.UP, it) }
                right?.let { put(KanaFlickDirection.RIGHT, it) }
                down?.let { put(KanaFlickDirection.DOWN, it) }
            }.filterValues { it.isNotEmpty() }
        }
    }
    val discDirection = flickPreview?.takeIf { it.progress >= 1f }?.let { preview ->
        when (preview.origin) {
            KeyFlickOrigin.LEFT -> KanaFlickDirection.LEFT
            KeyFlickOrigin.RIGHT -> KanaFlickDirection.RIGHT
            KeyFlickOrigin.TOP, KeyFlickOrigin.TOP_END ->
                if (discLabels?.get(KanaFlickDirection.DOWN) == preview.text &&
                    discLabels[KanaFlickDirection.UP] != preview.text) KanaFlickDirection.DOWN else KanaFlickDirection.UP
            KeyFlickOrigin.BOTTOM, KeyFlickOrigin.BOTTOM_START ->
                if (discLabels?.get(KanaFlickDirection.UP) == preview.text &&
                    discLabels[KanaFlickDirection.DOWN] != preview.text) KanaFlickDirection.UP else KanaFlickDirection.DOWN
        }
    } ?: KanaFlickDirection.TAP
    // 「长按输入」时按住就是要长按出角标：方向盘不再按住 180 毫秒就弹，免得按下去先冒出方向盘再换成角标气泡；
    // 拂出去时照样出方向盘（用户 11-09：按下时不出气泡，到点输入时才出，松手消失）。
    val holdCommitsSymbol = gestureActions.longPressBubbleText != null
    if (discKey && !holdCommitsSymbol) LaunchedEffect(isPressed) {
        if (isPressed) {
            delay(FLICK_DISC_HOLD_MS)
            discRevealed = true
            if (!longPressShown) onSwipeStateChange?.invoke(SwipeState(), liveBounds.current(buttonBounds, "key $text"))
        }
    }
    val showDisc = discKey && discRevealed && isPressed && !longPressShown &&
        discLabels != null && discLabels.size > 1
    val flickFade = rememberKeyFlickFade(flickPreview)

    val shiftTargets = LocalShiftSlideTargets.current
    val dragSpace = LocalKeyDragSpace.current
    var dragBounds by remember { mutableStateOf(Rect.Zero) }
    val shiftToken = remember { Any() }
    val maxShiftLetters = if (pairedLetterKeys) 2 else 1
    // 俄、韩、西、德语键盘上的 й ㅂ ñ ä 也是字母键：Shift 拖过去打大写、按住 !@# 当 Ctrl（用户 11-17）。
    val shiftLetters = (letterGroup ?: text).takeIf { group ->
        group.length in 1..maxShiftLetters && group.all(com.kingzcheung.xime.settings.LetterLanguage::isKeyLetter)
    }
    val currentLetterSelection by rememberUpdatedState(onLetterSelection)
    androidx.compose.runtime.DisposableEffect(shiftTargets, shiftToken) {
        onDispose { shiftTargets?.remove(shiftToken) }
    }
    androidx.compose.runtime.SideEffect {
        if (ctrlShortcutLetter != null) shiftTargets?.putCtrl(shiftToken, ctrlShortcutLetter, dragBounds)
        else if (shiftLetters != null) shiftTargets?.put(shiftToken, shiftLetters, dragBounds) { uppercase ->
            currentActions.onPress()
            try { currentLetterSelection?.invoke(uppercase) ?: currentActions.onTap() }
            finally { currentActions.onRelease() }
        } else shiftTargets?.remove(shiftToken)
    }
    val shiftHovered = (shiftLetters != null || ctrlShortcutLetter != null) && shiftTargets?.hovered?.bounds?.center?.let(dragBounds::contains) == true
    // 滑到哪个键按哪个键：每个键都登记位置和点按；手指滑到的键画按下，按下的那个键滑走以后不再画按下。
    val slideToken = remember { Any() }
    androidx.compose.runtime.DisposableEffect(shiftTargets, slideToken) {
        onDispose { shiftTargets?.removeSlideTap(slideToken) }
    }
    androidx.compose.runtime.SideEffect {
        if (slideTaps && dragBounds != Rect.Zero) shiftTargets?.putSlideTap(slideToken, dragBounds) {
            currentActions.onPress()
            try { currentActions.onTap() } finally { currentActions.onRelease() }
        } else shiftTargets?.removeSlideTap(slideToken)
    }
    val slideHovered = shiftTargets?.slideHovered === slideToken
    // 炫光跟着手指走（用户 11-16）：滑到的键亮，起手的键滑走就淡出；其余键不参与（null），不因开始滑动而重组动画。
    val slideGlow = when {
        slideHovered -> true
        shiftTargets?.sliding == true && isPressed -> false
        else -> null
    }
    // 按住符号键当 Ctrl：单字母键换成快捷键键面（用户 10-24）；按满时限才换，渐变出来，松手立刻换回（用户 10-31）。
    // 九键数字键（传 '1'..'9'）换成 `t9_<digit>` 绑定的用途，左上角写数字（用户 11-03）。
    // 俄、韩语键盘按位置换成 26 键的字母（ЙЦУКЕН 的 с 是 Ctrl+C）；ñ、х 这类没有对应字母的键不换键面。
    val ctrlRawChar = ctrlShortcutLetter ?: shiftLetters?.singleOrNull()?.let { shiftTargets?.ctrlLetter(it) }
    val ctrlBinding = ctrlRawChar?.let { raw ->
        val keyId = CtrlShortcuts.keyIdFor(raw)
        CtrlShortcuts.resolveBinding(keyId, inputPreferences.ctrlBindings, inputPreferences.t9CtrlShortcuts)
    }
    val ctrlActive = ctrlRawChar != null && ctrlBinding != CtrlShortcuts.ACTION_NONE
    val ctrlLetter = ctrlRawChar?.takeIf { ctrlActive && shiftTargets?.ctrlFaces == true }
        ?.let { raw -> CtrlShortcuts.letterOf(ctrlBinding.orEmpty()) ?: raw }
    val ctrlActionLabel = ctrlBinding?.takeIf { it != CtrlShortcuts.ACTION_NONE }?.let(CtrlShortcuts::faceLabel)
    // 从 0 起渐变：14 键这时才拆成单字母键，新键也要渐变出来，不能一出现就是快捷键键面。
    val ctrlFade = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(ctrlLetter != null) {
        if (ctrlLetter != null) ctrlFade.animateTo(1f, androidx.compose.animation.core.tween(CTRL_FACE_FADE_MS))
        else ctrlFade.snapTo(0f)
    }
    // 双拼键位提示：这个键代表的翘舌声母和韵母（只在开着开关的双拼 26 键有）。开着时所有字母键都不画上下角标
    // （没有提示的 a、e 也一样），滑动照常。
    val doublePinyinHints = LocalDoublePinyinKeyHints.current
    val doublePinyinHint = doublePinyinHints?.forKey(letterGroup ?: text)
    val dpHidesCorners = doublePinyinHints?.hidesCornerLabels(letterGroup ?: text) == true
    // 开着上方或下方角标提示时，角标不藏，和键位提示分层排开，由 DoublePinyinCornerFace 一起画（用户 11-01 去掉了
    // 「和角标一起显示」开关；以前打开过它的照旧分层）。紧凑键面不支持，照旧藏角标。
    val longSwipeDownLabels = LocalLongSwipeDownLabels.current && layoutMode != ButtonLayout.COMPACT
    val dpWithCorners = dpHidesCorners && layoutMode != ButtonLayout.COMPACT &&
        LocalKeyboardInputPreferences.current.let { it.doublePinyinKeyHintsWithCorners || it.swipeUpHints || it.swipeDownHints }
    val (upCornerIcon, downCornerIcon) = resolveCornerActionIcons(
        inputPreferences, inputActions, customStyle, letterGroup, swipeDownActionId,
    )

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    // 键帽贴图与整图覆盖（Cj rememberSwipeKeyCapVisuals 1322–1331）：单键贴图文件/透明度、整图覆盖、叠加时的单键底色。
    val swipeKeySkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, customStyleDark)
    val swipeKeySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        swipeKeySkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
    )
    val swipeKeySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val swipeUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val swipeUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val swipeLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val hexagonal = LocalHoneycombKeys.current && (letterGroup ?: text).let { it.length == 1 && it[0].lowercaseChar() in 'a'..'z' }
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp
        else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val swipeVisualPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, resolvedBackground, frostedGlass.enabled, hexagonal) {
        if (shadowEnabled && !frostedGlass.enabled && !hexagonal && !KeyShapes.current.isSeamless && resolvedBackground.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
            val color = crispShadowColor(resolvedBackground)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    val keyClipShape = remember(keyCornerRadius, hexagonal) { if (hexagonal) HexagonShape else com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .then(if (shiftLetters?.length == 2) Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    ctrlTapFraction[0] = if (size.width > 0) down.position.x / size.width else 0.5f
                }
            } else Modifier)
            .pointerInput(reserveDragForGlide, letterGlideOwnsDrag, letterDragClaimKeys) {
                // 滑行没接管的拖动抬手仍算点按（用户 11-10：快打一句吞一半的键）。键盘上手写接管得更远，没到也算点按。
                detectExclusiveKeyGestures(reserveDragForGlide, letterGlide = letterGlideOwnsDrag,
                    claimSpanKeys = letterDragClaimKeys) { currentActions }
            }
            .padding(edgeContentPadding)
            .onGloballyPositioned { coordinates ->
                buttonBounds = coordinates.boundsInRoot()
                liveBounds.coordinates = coordinates
                if (shiftTargets != null) dragBounds = if (dragSpace.card == null) buttonBounds else dragSpace.bounds(coordinates)
                // 手势里的坐标从加 edgeContentPadding 之前的外框量起：减掉左、上边距才是键盘坐标的原点。
                slideOrigin[0] = dragBounds.left - with(density) { edgeContentPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr).toPx() }
                slideOrigin[1] = dragBounds.top - with(density) { edgeContentPadding.calculateTopPadding().toPx() }
                // 滑行的键位与轨迹同在键盘卡片坐标里：悬浮键盘旋转后 boundsInRoot 是斜放键的外接框，滑行会落到别的键。
                letterGeometry?.place(text, if (dragSpace.card == null) buttonBounds else dragSpace.bounds(coordinates), letterGroup)
            }
            .padding(swipeVisualPadding)
            .then(if (hexagonal) Modifier.honeycombCap() else Modifier)
            .keyGlow(Modifier.then(shadowModifier)
            // 绘制探针：这个键每画一次记一笔，用来分辨「一次按键是只重画按下的那个键，还是整屏重画」。
            .drawBehind { com.kingzcheung.xime.perf.PerfProbe.markDraw(text) }
            .clip(keyClipShape)
            .then(if (swipeHasCustomBg) Modifier.drawBehind {
                val held = shiftHovered || slideHovered || (isPressed && !longPressShown && shiftTargets?.sliding != true)
                drawRect(customSkinStateFill(resolvedBackground, resolvedText,
                    isPressed = held, isHighlighted = isHighlighted, useAlphaFade = true))
            } else Modifier.pressableKeyFill(resolvedBackground, if (frostedGlass.enabled) textColor else resolvedText, isHighlighted) {
                shiftHovered || slideHovered || (isPressed && !longPressShown && shiftTargets?.sliding != true)
            })
            // 贴图与整图覆盖画在键帽底色之上、已裁成键帽形状之内（Cj KeyButton 851–859）。
            .drawKeyCapSkinImage(
                unifiedOverlayImage = swipeUnifiedOverlayImage,
                unifiedOverlayAlpha = swipeUnifiedOverlayAlpha,
                singleKeyImage = swipeKeySkinImage,
                singleKeyAlpha = swipeKeySkinImageAlpha,
                isPressed = shiftHovered || slideHovered || (isPressed && !longPressShown && shiftTargets?.sliding != true),
                singleKeyBgOverlay = swipeLayeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
            ),
                // 键缝动效的长按进度：按这个键实际生效的那套手势算（角标长按、长按菜单、九键数字），没有长按就不画。
                gapLightHoldMillis = effectiveActions.longPressDelayMillis(
                    androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis),
                slideLit = slideGlow)
            .then(if (hexagonal) Modifier.honeycombLabelArea() else Modifier),
        contentAlignment = if (layoutMode == ButtonLayout.COMPACT) Alignment.TopStart else Alignment.Center
    ) {
        // 键面内容整块搬进 [SwipeableKeyFace]：按盒子实测尺寸算出来的字号、缩放、提示排布只在那里用，
        // 搬出来以后这一层不必再为它们各留一个寄存器。
        SwipeableKeyFace(
            layoutMode = layoutMode,
            text = text,
            icon = icon,
            isTypingKey = isTypingKey,
            userMainOffsetYDp = userMainOffsetYDp,
            fontSize = fontSize,
            iconSizeDp = iconSizeDp,
            swipeFontSize = swipeFontSize,
            badgeText = badgeText,
            ctrlShortcutLetter = ctrlShortcutLetter,
            resolvedText = resolvedText,
            resolvedBackground = resolvedBackground,
            textColor = textColor,
            glassLabelSurface = glassLabelSurface,
            upCornerLabel = upCornerLabel,
            downCornerLabel = downCornerLabel,
            upCornerIcon = upCornerIcon,
            downCornerIcon = downCornerIcon,
            doublePinyinHint = doublePinyinHint,
            dpWithCorners = dpWithCorners,
            longSwipeDownLabels = longSwipeDownLabels,
            dpHidesCorners = dpHidesCorners,
            flickPreview = flickPreview,
            ctrlLetter = ctrlLetter,
            ctrlActionLabel = ctrlActionLabel,
            ctrlFade = ctrlFade,
            showDisc = showDisc,
            discLabels = discLabels,
            discDirection = discDirection,
            flickFade = flickFade,
            currentActions = currentActions,
            swipeLeftIcon = swipeLeftIcon,
            swipeRightIcon = swipeRightIcon,
            centerVectorIcon = centerVectorIcon,
            centerBitmapIcon = centerBitmapIcon,
        )
    }
}

/**
 * 这一键按住时真正走的手势：[effectiveActions] 再叠上「没有动作的方向滑出去按手指下的键」那一层改写，
 * 包在 rememberUpdatedState 里返回：手势回调活过重组，按下的那一刻要读最新那份。
 * 改写用的 [KeyGestureActions.copy] 要把整份动作的每个字段摊成一个入参（二十多个），
 * 收在这一处以后，[SwipeableKeyButton] 不必在最深处为那次调用腾出一整段连续寄存器。
 */
@Composable
private fun rememberSwipeableKeyCurrentActions(
    effectiveActions: KeyGestureActions,
    slideTaps: Boolean,
    slideTapSides: Boolean,
    ctrlTargets: ShiftSlideTargets?,
    flick: List<String>?,
    slideOrigin: FloatArray,
): androidx.compose.runtime.State<KeyGestureActions> = rememberUpdatedState(effectiveActions.let { actions ->
    // 没有动作的方向滑出去以后交给键盘找手指下的键，松手按那个键（有动作的方向照旧出它的东西，见 slideTaps）。
    // 合并键（qw）开着左右选字母时也一样（12-18 平板：仅长按下滑到 as 松手被吞）：左右有字母，sides 为假，
    // 只有竖着滑出没有动作的上下边才算；九键拂动四个方向都有字母，不参与。
    val sides = slideTapSides && actions.onLeft == null && actions.onRight == null
    if (!slideTaps || ctrlTargets == null || flick != null ||
        actions.onUp != null && actions.onDown != null && !sides) actions
    else actions.copy(
        slideOver = { p -> ctrlTargets.slideOver(Offset(slideOrigin[0] + p.x, slideOrigin[1] + p.y)) },
        slideRelease = { ctrlTargets.slideRelease() },
        slideCancel = { ctrlTargets.slideCancel() },
        slideSides = sides,
    )
})

/**
 * 一键的键面内容：主字符或图标、上下角标与滑出提示、双拼键位提示、快捷键键面、方向盘与拂动标签。
 * 从 [SwipeableKeyButton] 的 BoxWithConstraints 内容块整段搬来：按盒子实测尺寸算出的字号、缩放、
 * 提示排布只在这一块里用，留在外层会一直占着寄存器。偏好、布局、配色与字体取上下文里不变的那份，
 * 调用方只传这一键自己算出来的值。
 */
@Composable
private fun BoxWithConstraintsScope.SwipeableKeyFace(
    layoutMode: ButtonLayout,
    text: String,
    icon: Painter?,
    isTypingKey: Boolean,
    /** 字母键盘主字的用户垂直偏移（dp），叠在基础偏移之上；零表示不叠加。 */
    userMainOffsetYDp: Float,
    fontSize: TextUnit,
    iconSizeDp: Float,
    swipeFontSize: TextUnit,
    badgeText: String?,
    ctrlShortcutLetter: Char?,
    resolvedText: Color,
    resolvedBackground: Color,
    textColor: Color,
    glassLabelSurface: Color?,
    upCornerLabel: String?,
    downCornerLabel: String?,
    upCornerIcon: ImageVector?,
    downCornerIcon: ImageVector?,
    doublePinyinHint: DoublePinyinKeyHint?,
    dpWithCorners: Boolean,
    longSwipeDownLabels: Boolean,
    dpHidesCorners: Boolean,
    flickPreview: KeyFlickPreview?,
    ctrlLetter: Char?,
    ctrlActionLabel: String?,
    ctrlFade: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    showDisc: Boolean,
    discLabels: Map<KanaFlickDirection, String>?,
    discDirection: KanaFlickDirection,
    flickFade: KeyFlickFade,
    currentActions: KeyGestureActions,
    swipeLeftIcon: Painter?,
    swipeRightIcon: Painter?,
    centerVectorIcon: ImageVector?,
    centerBitmapIcon: ImageBitmap?,
) {
    val density = LocalDensity.current
    val inputPreferences = LocalKeyboardInputPreferences.current
    val frostedGlass = inputPreferences.frostedGlass
    val customLayout = LocalCustomLayout.current
    val customAccent = LocalCustomAccent.current
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val keyFontFamily = AppFonts.keyFontFamily
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val studioTypo = customStyle.activeTypography()
    val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
    val defaultFontSize = KeyboardKeyMetrics.LabelSize.value
    val badgeClearanceDp = if (badgeText != null && text.length >= 2) 12f else 0f
    val labelSize = keyLabelSizeSp(text,
        if (fontSize != androidx.compose.ui.unit.TextUnit.Unspecified) fontSize.value else defaultFontSize,
        (maxWidth.value - badgeClearanceDp).coerceAtLeast(14f), maxHeight.value, density.fontScale,
        LocalKeyboardInputPreferences.current.keyTextScale) * (studioTypo.keyTextScale ?: 1f)
    val hintScale = adaptiveHintScale(contentScale)
    val effectiveSwipeFontSize = (swipeHintFontSp(swipeFontSize.value, contentScale) *
        (studioTypo.keySubTextScale ?: 1f)).sp
    val cornerIconSize = cornerActionIconSizeDp(effectiveSwipeFontSize.value).dp
    val upCornerAlign = upCornerAlignment(customStyle.upCornerAlign)
    val downCornerAlign = downCornerAlignment(customStyle.downCornerAlign)
    // 实际键帽太小时只留主字符，灰色上下滑提示不再挤在键面上。
    val hintsVisible = showKeyHints(maxWidth.value, maxHeight.value, LocalDpPerMillimeter.current)
    val compactIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, 16f).dp
    val mainIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, iconSizeDp).dp
    val keyHeight = maxHeight
    // 快捷键键面画在里层 Box 里，那里拿不到 BoxWithConstraints 的 maxWidth，先取出来。
    val keyWidthDp = maxWidth.value
    // 和角标一起显示时键面实际写的上下角标（截短规则同下面单独画角标时）。
    val dpUpCorner = upCornerLabel?.takeIf { it.isNotEmpty() && it != badgeText }
        ?.let { punctuationKeyLabel(if (it.length <= 4) it else it.take(4)) }
    val dpDownCorner = downCornerLabel?.takeIf { it.isNotEmpty() }
        ?.let { punctuationKeyLabel(if (it.length <= 4) it else it.take(4)) }
    // 图标宽度约 1em（比「粘贴/剪切」两字更省宽度），测量排版时按单方块占位，避免窄键误判放不下。
    val dpUpMeasure = if (dpUpCorner != null && upCornerIcon != null) "口" else dpUpCorner
    val dpDownMeasure = if (dpDownCorner != null && downCornerIcon != null) "口" else dpDownCorner
    // 放不下（键太小）时为 null：这个键退回只画键位提示、不画角标，不让两者重叠。
    val dpCornerLayout = if (dpWithCorners && hintsVisible) fitDoublePinyinWithCorners(
        doublePinyinHint?.initial, doublePinyinHint?.finals.orEmpty(), dpUpMeasure, dpDownMeasure,
        maxWidth.value, maxHeight.value, effectiveSwipeFontSize.value, labelSize, density.fontScale) else null
    val dpHint = doublePinyinHint?.takeIf { hintsVisible && dpCornerLayout == null }
    val dpFinals = dpHint?.let { fitDoublePinyinFinals(it.finals, maxWidth.value - 6f, maxHeight.value * 0.42f,
        effectiveSwipeFontSize.value, density.fontScale) }
    // 下滑标签写得长的键盘（导入的乱序十七的韵母助记）：下滑标签写在键底部一行，主标签上移半行，见 [LocalLongSwipeDownLabels]。
    // 排法不看滑动预览，滑动时那一行照角标一样淡出，主标签不跳。
    val downLine = if (downCornerIcon == null && longSwipeDownLabels && hintsVisible && !dpHidesCorners && dpHint == null &&
        !downCornerLabel.isNullOrBlank()) fitSwipeDownLine(downCornerLabel, maxWidth.value - 6f, maxHeight.value * 0.42f,
        effectiveSwipeFontSize.value, density.fontScale) else null
    Box(Modifier.fillMaxSize().keyFace(isTypingKey && inputPreferences.blindTyping).graphicsLayer {
        alpha = (1f - if (ctrlLetter != null) ctrlFade.value else 0f) * (if (showDisc) 1f else 1f - flickFade.strongest)
    }, contentAlignment = if (layoutMode == ButtonLayout.COMPACT) Alignment.TopStart else Alignment.Center) {
        if (layoutMode == ButtonLayout.COMPACT) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (icon != null) {
                    Icon(
                        painter = icon,
                        contentDescription = text,
                        tint = resolvedText,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 2.dp, start = 4.dp)
                            .size(compactIconSize)
                    )
                } else {
                    Text(
                        text = customLayoutLabel(customLayout, punctuationKeyLabel(text), glassLabelSurface ?: resolvedBackground, customAccent, textColor),
                        color = resolvedText,
                        fontSize = labelSize.sp,
                        fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        lineHeight = (labelSize * 1.2f).sp,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 2.dp, start = 4.dp),
                        fontFamily = keyFontFamily
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .fillMaxHeight()
                        .padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    val swipeUpHint = upCornerLabel
                    if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != true && !swipeUpHint.isNullOrEmpty()) {
                        val displayText = if (swipeUpHint.length <= 2) swipeUpHint else swipeUpHint.take(2)
                        KeyCornerSlot(
                            text = punctuationKeyLabel(displayText),
                            icon = upCornerIcon,
                            color = keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                            fontSize = effectiveSwipeFontSize,
                            lineHeight = 1.sp,
                            fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                            fontFamily = null,
                            textAlign = TextAlign.End,
                            iconSize = cornerIconSize,
                            opticalShift = false,
                        )
                    }

                    val swipeDownHint = downCornerLabel
                    if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != false && !swipeDownHint.isNullOrEmpty()) {
                        val hasChinese = swipeDownHint.any { it in '\u4e00'..'\u9fff' || it in '\u3400'..'\u4dbf' || it in '\uf900'..'\ufaff' }
                        val adjustedFontSize = if (hasChinese && effectiveSwipeFontSize > 6.sp) (effectiveSwipeFontSize.value * 0.85f).sp else effectiveSwipeFontSize
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            val displayText = if (swipeDownHint.length <= 12) swipeDownHint else swipeDownHint.take(12)
                            KeyCornerSlot(
                                text = punctuationKeyLabel(displayText),
                                icon = downCornerIcon,
                                color = keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                                fontSize = adjustedFontSize,
                                lineHeight = adjustedFontSize,
                                fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                                fontFamily = keyLabelFontFamily,
                                textAlign = TextAlign.Start,
                                maxLines = 3,
                                iconSize = cornerIconSize,
                                opticalShift = false,
                            )
                        }
                    }
                }
            }
        } else {
            if (centerBitmapIcon != null) {
                Image(
                    bitmap = centerBitmapIcon,
                    contentDescription = text,
                    modifier = Modifier.size(mainIconSize).clip(RoundedCornerShape(4.dp))
                )
            } else if (centerVectorIcon != null) {
                Icon(
                    imageVector = centerVectorIcon,
                    contentDescription = text,
                    tint = resolvedText,
                    modifier = Modifier.size(mainIconSize)
                )
            } else if (icon != null) {
                Icon(
                    painter = icon,
                    contentDescription = text,
                    tint = resolvedText,
                    modifier = Modifier.size(mainIconSize)
                )
            } else {
                val mainLabel = customLayoutLabel(customLayout, punctuationKeyLabel(text), glassLabelSurface ?: resolvedBackground, customAccent, textColor)
                // 笔画键 一丨丿丶乛 按同一线宽自己画，不随手机字体变细、粗细不一（见 [keycapStrokeLabel]）。
                val strokeLabel = keycapStrokeLabel(mainLabel)
                // 主字基础垂直偏移（双拼角标布局 / 韵母提示 / 下滑标签等），再叠上用户设置的字母主字偏移。
                val mainLabelOffsetYDp = (when {
                    dpCornerLayout != null -> dpCornerLayout.letterOffsetDp
                    dpHint != null -> -(dpFinals?.heightDp ?: 0f) / 2f
                    downLine != null -> -downLine.heightDp / 2f
                    else -> if (hintsVisible && !upCornerLabel.isNullOrEmpty() && keyHeight >= 40.dp) 2f else 0f
                }) + userMainOffsetYDp
                Text(
                    text = strokeLabel ?: mainLabel,
                    inlineContent = if (strokeLabel != null) keycapStrokeInlineContent(mainLabel.text, resolvedText) else emptyMap(),
                    // 双拼键位提示的韵母在字母下面：字母上移半个提示高，两者一起居中。
                    modifier = Modifier.fillMaxWidth().offset(y = mainLabelOffsetYDp.dp)
                        // 和角标一起显示：字母框固定为 1.2 倍字号高、居中、超出裁掉，备用字体（全角分号等）不会伸进上下层。
                        .then(if (dpCornerLayout != null) Modifier
                            .height((dpCornerLayout.letterSp * 1.2f * density.fontScale).dp)
                            .clipToBounds().wrapContentHeight(unbounded = true) else Modifier),
                    color = resolvedText,
                    fontSize = (dpCornerLayout?.letterSp ?: labelSize).sp,
                    lineHeight = ((dpCornerLayout?.letterSp ?: labelSize) * 1.2f).sp,
                    fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    fontFamily = keyFontFamily
                )
            }

            // 上滑提示与角标文字相同（如九键/笔画上滑输入键面数字）时不再重复渲染提示，
            // 角标已表达该信息；swipeText 状态保持非空，上滑触发与气泡不受影响。
            if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != true && !upCornerLabel.isNullOrEmpty() && upCornerLabel != badgeText) {
                val keyLabel = upCornerLabel
                val displayText = if (keyLabel.length <= 4) keyLabel else keyLabel.take(4)
                val displayLabel = punctuationKeyLabel(displayText)
                KeyCornerSlot(
                    text = displayLabel,
                    icon = upCornerIcon,
                    color = keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                    fontSize = effectiveSwipeFontSize,
                    lineHeight = (effectiveSwipeFontSize.value * 1.2f).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                    fontFamily = keyLabelFontFamily,
                    textAlign = cornerTextAlign(upCornerAlign),
                    modifier = Modifier.align(upCornerAlign)
                        .padding(upCornerPadding(upCornerAlign, top = 2.dp, side = 5.dp)),
                    opticalAlign = upCornerAlign.horizontalForCorner(),
                    iconSize = cornerIconSize,
                    opticalShift = customStyle.upCornerAlign != null,
                )
            }

            if (downLine == null && hintsVisible && !dpHidesCorners && flickPreview?.fromTop != false && !downCornerLabel.isNullOrEmpty()) {
                val displayText = if (downCornerLabel.length <= 4) downCornerLabel else downCornerLabel.take(4)
                val displayLabel = punctuationKeyLabel(displayText)
                KeyCornerSlot(
                    text = displayLabel,
                    icon = downCornerIcon,
                    color = keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                    fontSize = effectiveSwipeFontSize,
                    lineHeight = (effectiveSwipeFontSize.value * 1.2f).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    fontFamily = keyLabelFontFamily,
                    textAlign = cornerTextAlign(downCornerAlign),
                    modifier = Modifier.align(downCornerAlign)
                        .padding(downCornerPadding(downCornerAlign, bottom = 2.dp, side = 5.dp)),
                    opticalAlign = downCornerAlign.horizontalForCorner(),
                    iconSize = cornerIconSize,
                    opticalShift = customStyle.downCornerAlign != null,
                )
            }

            // 「上方角标提示」关闭时不绘制九键 1～9 的数字角标，上滑输入数字照常保留（#830）。
            if (badgeText != null && LocalKeyboardInputPreferences.current.swipeUpHints &&
                !(flickPreview?.fromTop == true && flickPreview?.text == badgeText)) {
                val badgeSize = badgeFontSizeSp(10f * hintScale * (studioTypo.keySubTextScale ?: 1f), badgeText)
                Text(
                    text = badgeText,
                    color = keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                    fontSize = badgeSize.sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = cornerTextAlign(upCornerAlign),
                    maxLines = 1,
                    lineHeight = 1.sp,
                    modifier = Modifier.keyFace(inputPreferences.blindTyping && badgeText.singleOrNull()?.isDigit() == true)
                        .align(upCornerAlign)
                        .padding(upCornerPadding(upCornerAlign, top = 6.dp, side = 6.dp))
                        .opticalCornerShift(badgeText, badgeSize.sp, keyLabelFontFamily, upCornerAlign, customStyle.upCornerAlign != null)
                )
            }
        }
        if (dpCornerLayout != null) DoublePinyinCornerFace(doublePinyinHint, dpCornerLayout,
            upCorner = dpUpCorner?.takeIf { flickPreview?.fromTop != true },
            downCorner = dpDownCorner?.takeIf { flickPreview?.fromTop != false },
            initialColor = keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
            finalsColor = keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
            upColor = keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
            downColor = keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity), fontFamily = keyLabelFontFamily,
            upCornerIcon = upCornerIcon?.takeIf { flickPreview?.fromTop != true },
            downCornerIcon = downCornerIcon?.takeIf { flickPreview?.fromTop != false },
            initialWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
            finalsWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
            upWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
            downWeight = studioTypo.keySubWeightOr(FontWeight.Normal))
        if (downLine != null && flickPreview?.fromTop != false) DoublePinyinKeyHintFace(DoublePinyinKeyHint(null, emptyList()),
            downLine, effectiveSwipeFontSize, initialColor = Color.Unspecified,
            finalsColor = keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
            fontFamily = keyLabelFontFamily,
            initialWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
            finalsWeight = studioTypo.keySubWeightOr(FontWeight.Normal))
        if (dpHint != null) DoublePinyinKeyHintFace(dpHint, dpFinals, effectiveSwipeFontSize,
            initialColor = keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
            finalsColor = keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity), fontFamily = keyLabelFontFamily,
            initialWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
            finalsWeight = studioTypo.keySubWeightOr(FontWeight.Normal))
    }
    if (ctrlLetter != null) Box(Modifier.matchParentSize().graphicsLayer { alpha = ctrlFade.value }) {
        CtrlShortcutFace(ctrlLetter, resolvedText, frostedGlass, labelSize,
            effectiveSwipeFontSize, hintsVisible, keyWidthDp, keyFontFamily,
            cornerLabel = badgeText?.takeIf { ctrlShortcutLetter != null } ?: ctrlLetter.uppercase(),
            actionOverride = ctrlActionLabel,
            useOverride = true)
    }
    else if (showDisc && discLabels != null) {
        KanaDirectionIndicator(discDirection, MaterialTheme.colorScheme.primary.copy(alpha = .6f))
        DirectionDiscPreview(discLabels, discDirection, resolvedBackground, resolvedText, contentScale)
    } else {
        // 四向键（14 键双字母键、九键拂动）拖动时在键上画出各方向的触发夹角，手指所在扇区随距离加深（用户 11-22）。
        if (currentActions.freeDirection) flickPreview?.let { preview ->
            KeyFlickSector(keyFlickDragDirection(preview, currentActions.upPreviewFromTop, currentActions.downPreviewFromTop),
                MaterialTheme.colorScheme.primary, preview.progress)
        }
        KeyFlickLabels(flickFade, resolvedText, maxWidth.value, maxHeight.value, effectiveSwipeFontSize.value, labelSize,
            icons = buildMap {
                swipeLeftIcon?.let { put(KeyFlickOrigin.LEFT, it) }
                swipeRightIcon?.let { put(KeyFlickOrigin.RIGHT, it) }
            }, iconSizeDp = mainIconSize.value)
    }
}

/** 统一按键角标内容槽位：图标模式且有图标时画矢量图标，否则照旧画角标文字（文字样式与对齐规则不变）。 */
@Composable
internal fun KeyCornerSlot(
    text: String,
    icon: ImageVector?,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    fontFamily: FontFamily?,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
    opticalAlign: Alignment.Horizontal = Alignment.CenterHorizontally,
    maxLines: Int = 1,
    softWrap: Boolean = true,
    iconSize: Dp = cornerActionIconSizeDp(fontSize.value).dp,
    opticalShift: Boolean = true,
    textModifier: Modifier = Modifier,
) {
    if (icon != null) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = color,
            modifier = modifier.size(iconSize),
        )
    } else {
        val density = LocalDensity.current
        val textSizePx = with(density) { fontSize.toPx() }
        val opticalShiftPx = remember(text, textSizePx, fontFamily, opticalAlign, opticalShift) {
            if (opticalShift) measureCornerOpticalShiftPx(text, textSizePx, opticalAlign) else 0f
        }
        val opticalMod = if (opticalShiftPx != 0f) Modifier.graphicsLayer { translationX = opticalShiftPx } else Modifier
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            fontFamily = fontFamily,
            modifier = modifier.then(textModifier).then(opticalMod),
        )
    }
}

@Composable
fun IconKeyButton(
    icon: Painter,
    onClick: () -> Unit,
    backgroundColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = KeyboardKeyMetrics.FunctionIconSize,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    contentDescription: String? = null,
    /** 键缝动效里这个键画什么（回车：点一下整排往上扫；删除：往里收）。 */
    gapLight: GapLightKind = GapLightKind.PRESS,
    /** 长按做的事；为空时长按松手照旧算点一下（和以前一样）。 */
    onLongClick: (() -> Unit)? = null,
    /** 调用方指定的皮肤键 id（如删除键 "delete"）；为空时按功能键取色。 */
    styleKeyIdOverride: String? = null,
    /** 按住 Ctrl 亮起键面时居中展示的快捷动作短名（回车键等）。 */
    ctrlFaceLabel: String? = null,
) {
    var keyDown by remember { mutableStateOf(false) }
    val isPressed = LocalKeyboardInputPreferences.current.keyHighlightEnabled && keyDown
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(keyReleaseOrShared(onRelease, onPress != null))
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val hasLongClick = onLongClick != null
    // 键缝动效：这个键点了一下并且生效时告诉光层（回车整排往上扫）。
    val gapLightTrigger = remember { KeyGapLightTrigger() }
    val density = LocalDensity.current

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    // 功能键皮肤：底色/图标色/透明度/圆角/内距（Cj KeyButton 1640–1684）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive) styleKeyIdOverride else null
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, backgroundColor, iconColor, isFunctionKey = true)
    val effectiveIconBg = customSkin?.first ?: backgroundColor
    val effectiveIconColor = customSkin?.second ?: iconColor
    val iconHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark, isFunctionKey = true)
    // 键帽贴图与整图覆盖（Cj IconKeyButton 1645–1653）。普通图标键仍不推单键 id；删除键按 "delete" 取单键皮肤。
    val iconSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        customStyle.resolveKeyImageFile(styleKeyId, customStyleDark),
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
    )
    val iconSkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val iconUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val iconUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val iconLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp
        else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius) { com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius) }
    val iconPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveIconBg, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveIconBg.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
            val color = crispShadowColor(effectiveIconBg)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    
    // 辅助函数：生成更深的颜色（混合黑色）
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .pointerInput(hasLongClick) {
                detectTapGestures(
                    onPress = {
                        keyDown = true
                        currentOnPress?.invoke()
                        tryAwaitRelease()
                        keyDown = false
                        currentOnRelease?.invoke()
                    },
                    onLongPress = if (hasLongClick) ({ currentOnLongClick?.invoke() }) else null,
                    onTap = {
                        // 比这个键早按下、还没抬的键先出字（按着最后一个字母就点了回车），见 KeyPressOrder。
                        KeyPressOrder.settleAll()
                        gapLightTrigger.tap()
                        currentOnClick()
                    }
                )
            }
            .padding(iconPadding)
            .keyGlow(Modifier.then(shadowModifier)
            // 绘制探针：这个键每画一次记一笔，用来分辨「一次按键是只重画按下的那个键，还是整屏重画」。
            .drawBehind { com.kingzcheung.xime.perf.PerfProbe.markDraw(contentDescription ?: "图标") }
            .clip(keyClipShape)
            .background(if (iconHasCustomBg) customSkinStateFill(effectiveIconBg, effectiveIconColor,
                isPressed = isPressed, isHighlighted = isHighlighted) else frostedKeyColor(
                backgroundColor, iconColor, frostedGlass,
                legacyStateColor = if (isPressed) darkenColor(backgroundColor, 0.1f)
                else if (isHighlighted) darkenColor(backgroundColor, 0.2f)
                else backgroundColor,
                pressed = isPressed, highlighted = isHighlighted,
                opacityScale = glassFunctionKeyScale(backgroundColor),
                functionDepth = glassFunctionKeyDepth(backgroundColor),
            ))
            // 贴图与整图覆盖画在键帽底色之上、已裁成键帽形状之内（Cj IconKeyButton 1724–1732）。
            .drawKeyCapSkinImage(
                unifiedOverlayImage = iconUnifiedOverlayImage,
                unifiedOverlayAlpha = iconUnifiedOverlayAlpha,
                singleKeyImage = iconSkinImage,
                singleKeyAlpha = iconSkinImageAlpha,
                isPressed = isPressed,
                singleKeyBgOverlay = iconLayeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
            ), materialLevel = com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED, gapLight = gapLight,
                gapLightTrigger = gapLightTrigger),
        contentAlignment = Alignment.Center
    ) {
        val isDeleteStyle = styleKeyId == "delete"
        val showIcon = !isDeleteStyle || customStyle.showDeleteIcon
        val deleteCustomLabel = if (isDeleteStyle) customStyle.customDeleteLabel?.takeIf { it.isNotEmpty() } else null
        val deleteLabel = deleteCustomLabel ?: if (isDeleteStyle) DELETE_CLEAR_HINT else null
        val activeCtrlFace = ctrlFaceLabel?.takeIf { it.isNotBlank() }
        if (activeCtrlFace != null) {
            val inputPrefs = LocalKeyboardInputPreferences.current
            val labelSp = minOf(
                keyLabelSizeSp(activeCtrlFace, 14f, maxWidth.value, maxHeight.value, density.fontScale, inputPrefs.keyTextScale),
                maxHeight.value / (density.fontScale * 1.4f),
            ).coerceAtLeast(1f)
            Text(
                text = activeCtrlFace,
                color = effectiveIconColor,
                fontSize = labelSp.sp,
                lineHeight = (labelSp * 1.2f).sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                fontFamily = AppFonts.keyFontFamily,
            )
        } else if (showIcon) {
            // 图标走位图缓存：矢量路径只解析一次，之后每帧画位图（见 KeyIconBitmapCache）。
            CachedIcon(
                painter = icon,
                contentDescription = contentDescription,
                tint = effectiveIconColor,
                modifier = Modifier.size(keyIconSizeDp(maxWidth.value, maxHeight.value, iconSize.value).dp)
            )
        } else if (deleteLabel != null) {
            val inputPrefs = LocalKeyboardInputPreferences.current
            val studioTypo = customStyle.activeTypography()
            val delMono = AppFonts.keyFontIsColor && studioTypo.overrideColorFont
            val delPreserve = AppFonts.keyFontIsColor && !studioTypo.overrideColorFont
            val labelSp = minOf(
                keyLabelSizeSp(
                    deleteLabel,
                    14f,
                    maxWidth.value,
                    maxHeight.value,
                    density.fontScale,
                    inputPrefs.keyTextScale,
                ),
                maxHeight.value / (density.fontScale * 1.4f),
            ).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
            Text(
                text = deleteLabel,
                color = when {
                    delPreserve -> iconColor
                    delMono -> effectiveIconColor.copy(alpha = 1f)
                    else -> effectiveIconColor
                },
                fontSize = labelSp.sp,
                lineHeight = (labelSp * 1.2f).sp,
                fontWeight = studioTypo.keyWeightOr(FontWeight.Medium),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                fontFamily = AppFonts.keyFontFamily,
                modifier = Modifier
                    .semantics {
                        if (contentDescription != null) this.contentDescription = contentDescription
                    }
                    .colorFontTint(effectiveIconColor, delMono),
            )
        } else if (contentDescription != null) {
            Box(Modifier.semantics { this.contentDescription = contentDescription })
        }

        // 右上角小圆点指示 — 仅在 isHighlighted 时显示
        if (isHighlighted) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(effectiveIconColor)
            )
        }
    }
}

@Composable
fun SwipeableIconKeyButton(
    icon: Painter,
    onClick: () -> Unit,
    backgroundColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = KeyboardKeyMetrics.FunctionIconSize,
    swipeText: String? = null,
    onSwipe: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    // 上滑/下滑/左滑增强
    swipeUpLabel: String? = null,
    swipeDownLabel: String? = null,
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    visualPadding: PaddingValues? = null,
    upFeedback: KeyFlickFeedback = KeyFlickFeedback.NORMAL,
    downFeedback: KeyFlickFeedback = KeyFlickFeedback.NORMAL,
    followSymbolSwipeDirection: Boolean = false,
    distanceDelete: Boolean = false,
    /** 删除键：按住连删按「长按删除速度」。会左右滑动删除的键都是删除键；手写的删除键不接滑动，单独标。 */
    deleteKey: Boolean = distanceDelete,
    /** 键缝动效：删除键往里收，其余功能键按下亮；九键合并的大回车传 SWEEP，和普通回车一样。 */
    gapLight: GapLightKind = if (deleteKey) GapLightKind.PULL else GapLightKind.PRESS,
    /** 单次长按，例如合并回车换行。onLongClick 仍用于连删等连续动作。 */
    onLongPressOnce: (() -> Unit)? = null,
    /** 按住 Ctrl 亮起键面时居中展示的快捷动作短名（删除键、合并回车等）。 */
    ctrlFaceLabel: String? = null,
) {
    // Gesture coroutines survive recomposition; route to the current editor/input callbacks.
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnRelease by rememberUpdatedState(keyReleaseOrShared(onRelease, onPress != null))
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnLongPressOnce by rememberUpdatedState(onLongPressOnce)
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val startDeleteDrag by rememberUpdatedState(LocalDeleteDrag.current.takeIf { distanceDelete })
    // 按住连删记撤回：所有布局的删除键（含手写、符号、数字面板）都是这个键，一处接上就全有。
    val startDeleteHold by rememberUpdatedState(LocalDeleteHold.current.takeIf { deleteKey })
    val repeatIntervalMs by rememberUpdatedState(if (deleteKey) LocalKeyboardInputPreferences.current.deleteRepeatSpeed.intervalMs else 30L)
    // 删除键的清空、撤回按「清空滑动距离」，其他功能键照旧 80dp。
    val actionDistanceDp by rememberUpdatedState(if (deleteKey) LocalKeyboardInputPreferences.current.clearSwipeDistanceDp else 80f)
    val currentOnSwipeStateChange by rememberUpdatedState(onSwipeStateChange)
    val currentSwipeText by rememberUpdatedState(swipeText)
    val currentSwipeUpLabel by rememberUpdatedState(swipeUpLabel)
    val currentSwipeDownLabel by rememberUpdatedState(swipeDownLabel)
    // 删除键另有「删除键单独反向」，实际方向见 deleteSwipeReversed；其他键只跟「反转上下滑方向」。
    val swapVertical by rememberUpdatedState(followSymbolSwipeDirection &&
        !LocalKeyboardInputPreferences.current.let { if (deleteKey) it.deleteSwipeReversed else it.reverseSymbolSwipe })
    var keyDown by remember { mutableStateOf(false) }
    val isPressed = LocalKeyboardInputPreferences.current.keyHighlightEnabled && keyDown
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    var buttonBounds by remember { mutableStateOf(Rect(0f, 0f, 0f, 0f)) }
    val liveBounds = remember { LiveBounds() }
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val density = LocalDensity.current

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    // 可滑动功能键皮肤：底色/图标色/透明度/圆角/内距（Cj KeyButton 1901–1954）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive) if (deleteKey) "delete" else null else null
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, backgroundColor, iconColor, isFunctionKey = true)
    val effectiveIconBg = customSkin?.first ?: backgroundColor
    val effectiveIconColor = customSkin?.second ?: iconColor
    val iconHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark, isFunctionKey = true)
    // 键帽贴图与整图覆盖（Cj SwipeableIconKeyButton 1902–1910）。普通图标键仍不推单键 id；删除键按 "delete" 取单键皮肤。
    val keySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        customStyle.resolveKeyImageFile(styleKeyId, customStyleDark),
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
    )
    val keySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val repeatUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val repeatUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val repeatLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp
        else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val effectivePadding = customStyle.resolveVisualPadding(styleKeyId, visualPadding ?: scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveIconBg, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveIconBg.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
            val color = crispShadowColor(effectiveIconBg)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    val honeycombEdge = LocalHoneycombEdge.current
    val keyClipShape = remember(keyCornerRadius, honeycombEdge) {
        honeycombEdge?.let(::HalfHexagonShape) ?: com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius)
    }
    
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    
    // 预览从原提示所在一侧移入（上方 = 原上滑动作），颜色按该动作取，与手指方向无关。
    val feedback = flickPreview?.let { if (it.fromTop) upFeedback else downFeedback }
        ?: KeyFlickFeedback.NORMAL
    val baseFill = if (iconHasCustomBg) {
        customSkinStateFill(effectiveIconBg, effectiveIconColor, isPressed = isPressed, isHighlighted = isHighlighted, useAlphaFade = true)
    } else frostedKeyColor(backgroundColor, iconColor, frostedGlass,
        legacyStateColor = if (isPressed) darkenColor(backgroundColor, .2f)
            else if (isHighlighted) backgroundColor.copy(alpha = .8f) else backgroundColor,
        pressed = isPressed, highlighted = isHighlighted,
        opacityScale = glassFunctionKeyScale(backgroundColor),
        functionDepth = glassFunctionKeyDepth(backgroundColor))
    val feedbackColors = keyFlickFeedbackColors(baseFill, effectiveIconColor,
        com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.accent ?: androidx.compose.material3.MaterialTheme.colorScheme.primary,
        feedback, flickPreview?.progress ?: 0f, frostedGlass.enabled)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .semantics { onClick { currentOnClick(); true } }
            .pointerInput(Unit) {
                detectRepeatingKeyGestures {
                    RepeatingKeyActions(
                        onTap = { currentOnClick() },
                        onPress = { keyDown = true; currentOnPress?.invoke() },
                        onRelease = { keyDown = false; currentOnRelease?.invoke() },
                        onRepeat = currentOnLongClick?.let { { currentOnLongClick?.invoke(); Unit } },
                        onLongPressOnce = currentOnLongPressOnce?.let { { currentOnLongPressOnce?.invoke(); Unit } },
                        onUp = (currentOnSwipeUp ?: currentOnSwipe)?.let {
                            { (currentOnSwipeUp ?: currentOnSwipe)?.invoke(); Unit }
                        },
                        onDown = currentOnSwipeDown?.let { { currentOnSwipeDown?.invoke(); Unit } },
                        onLeft = currentOnSwipeLeft?.let { { currentOnSwipeLeft?.invoke(); Unit } },
                        upLabel = currentSwipeUpLabel ?: currentSwipeText,
                        downLabel = currentSwipeDownLabel,
                        startDeleteDrag = startDeleteDrag,
                        startDeleteHold = startDeleteHold,
                        repeatIntervalMs = repeatIntervalMs,
                        actionDistanceDp = actionDistanceDp,
                        onPreview = { state ->
                            flickPreview = state.keyFlick
                            currentOnSwipeStateChange?.invoke(state, liveBounds.current(buttonBounds, "function key"))
                        },
                    ).let { if (swapVertical) it.withSymbolSwipeDirection(reverse = false) else it }
                }
            }
            .onGloballyPositioned { coordinates ->
                buttonBounds = coordinates.boundsInRoot()
                liveBounds.coordinates = coordinates
            }
            .padding(effectivePadding)
            .then(if (honeycombEdge != null) Modifier.honeycombCap() else Modifier)
            .keyGlow(Modifier.then(if (honeycombEdge != null) Modifier else shadowModifier)
            // 绘制探针：这个键每画一次记一笔，用来分辨「一次按键是只重画按下的那个键，还是整屏重画」。
            .drawBehind { com.kingzcheung.xime.perf.PerfProbe.markDraw(swipeText ?: "图标") }
            .clip(keyClipShape)
            .background(feedbackColors.background)
            // 贴图与整图覆盖画在键帽底色之上、已裁成键帽形状之内（Cj SwipeableIconKeyButton 2017–2025）。
            .drawKeyCapSkinImage(
                unifiedOverlayImage = repeatUnifiedOverlayImage,
                unifiedOverlayAlpha = repeatUnifiedOverlayAlpha,
                singleKeyImage = keySkinImage,
                singleKeyAlpha = keySkinImageAlpha,
                isPressed = isPressed,
                singleKeyBgOverlay = repeatLayeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
            )
            .keyHeldHighlight(isPressed && feedback == KeyFlickFeedback.NORMAL), materialLevel = com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED,
                glowVisibility = if (feedback == KeyFlickFeedback.NORMAL) 1f else 1f - (flickPreview?.progress ?: 0f),
                gapLight = gapLight)
            .then(if (honeycombEdge != null) Modifier.honeycombLabelArea(half = true) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val ip = LocalKeyboardInputPreferences.current
        val studioTypo = customStyle.activeTypography()
        val isDeleteStyle = styleKeyId == "delete"
        val showIcon = !isDeleteStyle || customStyle.showDeleteIcon
        val deleteCustomLabel = if (isDeleteStyle) customStyle.customDeleteLabel?.takeIf { it.isNotEmpty() } else null
        val hideDeleteLabel = isDeleteStyle && deleteCustomLabel?.isBlank() == true
        val topHintText = if (isDeleteStyle) {
            if (!showIcon || hideDeleteLabel) null
            else deleteCustomLabel ?: swipeText?.takeIf { it.isNotBlank() && !ip.hideFunctionKeyHints }
        } else swipeText?.takeIf { it.isNotBlank() && !ip.hideFunctionKeyHints }
        val boxMaxWidth = maxWidth.value
        val boxMaxHeight = maxHeight.value
        val contentScale = keyContentScale(boxMaxWidth, boxMaxHeight)
        val hintSize = 10f * adaptiveHintScale(contentScale) * (studioTypo.keySubTextScale ?: 1f)
        val renderedIconSize = keyIconSizeDp(boxMaxWidth, boxMaxHeight, iconSize.value).dp
        val hintOffset = KeyboardKeyMetrics.hintOffsetDp(boxMaxHeight, hintSize, density.fontScale, contentScale).dp
        val hintFits = KeyboardKeyMetrics.hintClearsIcon(hintOffset.value, hintSize, density.fontScale, renderedIconSize.value)
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = 1f - (flickPreview?.progress ?: 0f)
        }, contentAlignment = Alignment.Center) {
        val activeCtrlFace = ctrlFaceLabel?.takeIf { it.isNotBlank() }
        if (activeCtrlFace != null) {
            val ctrlSp = minOf(
                keyLabelSizeSp(activeCtrlFace, 14f, boxMaxWidth, boxMaxHeight, density.fontScale, ip.keyTextScale),
                boxMaxHeight / (density.fontScale * 1.4f),
            ).coerceAtLeast(1f)
            Text(
                text = activeCtrlFace,
                color = feedbackColors.foreground,
                fontSize = ctrlSp.sp,
                lineHeight = (ctrlSp * 1.2f).sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        } else if (showIcon) {
            // 图标走位图缓存：矢量路径只解析一次，之后每帧画位图（见 KeyIconBitmapCache）。
            // 滑动时图标会换色，颜色是画的时候套滤镜，不重建位图。
            CachedIcon(
                painter = icon,
                contentDescription = null,
                tint = feedbackColors.foreground,
                modifier = Modifier.size(renderedIconSize)
            )
        } else if (!hideDeleteLabel) {
            val soloText = deleteCustomLabel
                ?: DELETE_CLEAR_HINT.takeIf { !ip.hideFunctionKeyHints }
            if (!soloText.isNullOrEmpty() && flickPreview?.text != soloText) {
                val delMono = AppFonts.keyFontIsColor && studioTypo.overrideColorFont
                val delPreserve = AppFonts.keyFontIsColor && !studioTypo.overrideColorFont
                val labelSp = minOf(
                    keyLabelSizeSp(
                        soloText,
                        14f,
                        boxMaxWidth,
                        boxMaxHeight,
                        density.fontScale,
                        ip.keyTextScale,
                    ),
                    boxMaxHeight / (density.fontScale * 1.4f),
                ).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
                Text(
                    text = if (deleteCustomLabel != null) deleteCustomLabel else punctuationKeyLabel(soloText),
                    color = when {
                        delPreserve -> iconColor
                        delMono -> feedbackColors.foreground.copy(alpha = 1f)
                        else -> feedbackColors.foreground
                    },
                    fontSize = labelSp.sp,
                    lineHeight = (labelSp * 1.2f).sp,
                    fontWeight = studioTypo.keyWeightOr(FontWeight.Medium),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    fontFamily = AppFonts.keyFontFamily,
                    modifier = Modifier.colorFontTint(feedbackColors.foreground, delMono),
                )
            }
        }
        
        // Like a character key's corner hint: the hint itself becomes the moving label.
        // A half-hexagon edge key has no corner left for it, and a short key has no room above
        // the icon; the swipe still works.
        // 「功能键不显示提示字」只藏这行字，滑动和滑动时的预览照旧（GitHub #60）。
        if (!topHintText.isNullOrEmpty() && flickPreview?.text != topHintText && honeycombEdge == null && hintFits) {
            Text(
                text = if (isDeleteStyle && deleteCustomLabel != null) deleteCustomLabel else punctuationKeyLabel(topHintText),
                color = keyHintColor(effectiveIconColor, frostedGlass, 0.5f, ip.cornerHintOpacity),
                fontSize = hintSize.sp,
                lineHeight = (hintSize * 1.2f).sp,
                fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.offset(y = -hintOffset)
                    .keyFace(ip.blindTyping && topHintText.singleOrNull()?.isDigit() == true),
                fontFamily = keyLabelFontFamily
            )
        }
        }
        flickPreview?.let {
            val labelSize = keyLabelSizeSp(it.text, KeyboardKeyMetrics.LabelSize.value,
                boxMaxWidth, boxMaxHeight, density.fontScale) * (studioTypo.keyTextScale ?: 1f)
            KeyFlickLabel(it, feedbackColors.foreground, boxMaxWidth, boxMaxHeight, hintSize, labelSize)
        }
    }
}
