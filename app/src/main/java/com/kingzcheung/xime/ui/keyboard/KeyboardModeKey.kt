package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.keyboard.KeyboardInputPage
import com.kingzcheung.xime.keyboard.modeSlotTarget

val LocalModeSlotWeight = staticCompositionLocalOf { 0.8f }
val LocalTextModeLabel = staticCompositionLocalOf { "中文" }

/** A mode key is deliberately a text key, never a language/globe key. */
@Composable
internal fun KeyboardModeKey(
    slot: Int,
    page: KeyboardInputPage = KeyboardInputPage.TEXT,
    onKeyPress: (String) -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onKeyPressDown: ((String) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** 26 键传入：符号键按住当 Ctrl，拖到字母上发 Ctrl+字母（用户 10-24）。 */
    ctrlTargets: ShiftSlideTargets? = null,
    onCtrlShortcut: ((Char) -> Unit)? = null,
    /** 底排紧凑一行时 !@# 并入 123：合并后的 123 键照样按住当 Ctrl、拖到字母上发 Ctrl+字母。 */
    allowMergedCtrlDrag: Boolean = false,
) {
    val target = modeSlotTarget(page, slot, LocalTextModeLabel.current)
    // 紧凑一行把 !@# 与 123 并成一个键：点一下仍先进数字页（onOpenSymbols），
    // 按住超过当 Ctrl 的时限又没用上 Ctrl 时松手直接开符号页，省掉「进数字页再点 !@#」两步。
    val mergedLongPressSymbols: (() -> Unit)? =
        if (allowMergedCtrlDrag && target.action == "number") ({ onKeyPress("symbol") }) else null
    val modeStyleId = when (target.action) {
        "symbol" -> "symbol"
        "number" -> "number"
        else -> "back"
    }
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val resolvedLabel = when (target.action) {
        "symbol" -> customStyle.resolvedSymbolLabel(target.label)
        "number" -> customStyle.resolvedNumberLabel(target.label)
        else -> target.label
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalKeyboardPunctuation provides null) {
    if (ctrlTargets != null && onCtrlShortcut != null &&
        (target.action == "symbol" || (allowMergedCtrlDrag && target.action == "number"))) CtrlSymbolKeyButton(
        text = resolvedLabel,
        targets = ctrlTargets,
        holdMillis = LocalKeyboardInputPreferences.current.symbolKeyHoldMs,
        onOpenSymbols = { onKeyPress(target.action) },
        onShortcut = onCtrlShortcut,
        // 按下反馈按这个模式键实际代表的动作（!@# / 123 / 返回）报，单键音效才与设置面板的 keyId 对得上。
        onPressDown = { onKeyPressDown?.invoke(target.action) },
        backgroundColor = backgroundColor,
        textColor = textColor,
        modifier = modifier.testTag("mode-slot-$slot"),
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        onLongPress = mergedLongPressSymbols,
        styleKeyIdOverride = modeStyleId,
    ) else KeyButton(
        text = resolvedLabel,
        fontSize = 16.sp,
        onClick = { onKeyPress(target.action) },
        onPress = { onKeyPressDown?.invoke(target.action) },
        backgroundColor = backgroundColor,
        textColor = textColor,
        modifier = modifier.testTag("mode-slot-$slot").semantics { if (target.action == "abc") contentDescription = "返回键盘" },
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        styleKeyIdOverride = modeStyleId,
    )
    }
}
