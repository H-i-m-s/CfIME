package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.theme.CyMotion
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 屏幕键盘顶部临时提示（忘记撤销、语音出错、整句模型未装好）在卡片上沿之外占的那条透明带高度（dp）。
 *
 * 候选栏是键盘卡片最上面那一整行，没有空位再放别的：以前这些提示以覆盖层画在候选栏上，
 * 提示期间候选被盖住、点在提示上的触摸也到不了候选。现在提示改画在卡片顶边上方这条带里
 * （与贴纸顶部探出同一套透明带），候选栏、工具栏与按键都不被覆盖，也不在它的触摸范围内。
 */
internal const val KEYBOARD_TOP_NOTICE_BAND_DP = 60

/** 提示条与卡片顶边之间留的缝（dp）。 */
private const val TOP_NOTICE_GAP_DP = 4

/** 提示条横向滑走多少算收起（dp）。 */
private const val TOP_NOTICE_SWIPE_DISMISS_DP = 48

/**
 * 当前要在键盘顶部显示的提示。三种来源同一时刻只显示一条：
 * 语音提示优先，其次是忘记撤销，最后是整句模型未装好。
 */
internal class KeyboardTopNotice(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val onDismiss: (() -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    val testTag: String = "keyboard-top-notice",
)

/** 按固定优先级挑出这一帧要显示的顶部提示；都为 null 时返回 null。 */
internal fun resolveKeyboardTopNotice(
    voiceNotice: String?,
    forgetUndoMessage: String?,
    sentenceModelNotice: String?,
    canUndoForget: Boolean,
    onUndoForget: (() -> Unit)?,
    onDismissForgetUndo: (() -> Unit)?,
    onDismissVoiceNotice: (() -> Unit)?,
    onSentenceModelClick: (() -> Unit)?,
): KeyboardTopNotice? {
    voiceNotice?.takeIf { it.isNotBlank() }?.let {
        return KeyboardTopNotice(it, onDismiss = onDismissVoiceNotice, testTag = "voice-notice")
    }
    forgetUndoMessage?.takeIf { it.isNotBlank() }?.let {
        val undo = onUndoForget?.takeIf { canUndoForget }
        return KeyboardTopNotice(
            it,
            actionLabel = if (undo != null) "撤销" else null,
            onAction = undo,
            onDismiss = onDismissForgetUndo,
            testTag = "forget-undo",
        )
    }
    sentenceModelNotice?.takeIf { it.isNotBlank() }?.let {
        return KeyboardTopNotice(it, onClick = onSentenceModelClick, testTag = "sentence-model-notice")
    }
    return null
}

/**
 * 画在键盘卡片上沿之外那条带里的提示条。坐标与贴纸超界层相同：层顶部是带顶边，
 * [overhangPx]（像素）是卡片顶边；提示条贴在卡片顶边上方，水平居中于卡片。
 * 只占带内空间，候选栏、工具栏与按键都不在它的触摸范围内；显示期间宿主把它的矩形并进可点区，
 * 「撤销」和左右滑走才点得到。在屏幕上的矩形通过 [onBounds] 上报，消失时传 null。
 */
@Composable
internal fun KeyboardTopNoticeOverlay(
    notice: KeyboardTopNotice,
    keyTextColor: Color,
    keyboardBgColor: Color,
    cardWidthPx: Float,
    overhangPx: Float,
    onBounds: (android.graphics.Rect?) -> Unit,
) {
    val density = LocalDensity.current
    val reportBounds by rememberUpdatedState(onBounds)
    val currentOnDismiss by rememberUpdatedState(notice.onDismiss)
    val swipeScope = rememberCoroutineScope()
    val dismissOnSwipe: () -> Unit = { currentOnDismiss?.invoke() }
    val dismissAtPx = with(density) { TOP_NOTICE_SWIPE_DISMISS_DP.dp.toPx() }
    var swipeOffsetPx by remember(notice.message) { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(notice.message) { settleJob?.cancel(); swipeOffsetPx = 0f }
    DisposableEffect(Unit) { onDispose { reportBounds(null) } }
    val marginPx = with(density) { 8.dp.toPx() }
    val maxPillWidth = with(density) { (cardWidthPx.coerceAtLeast(1f) - marginPx * 2f).toDp() }.coerceAtLeast(1.dp)
    val bandHeight = with(density) { overhangPx.toDp() }
    Box(
        Modifier.fillMaxWidth().height(bandHeight).padding(bottom = TOP_NOTICE_GAP_DP.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .widthIn(max = maxPillWidth)
                // 只改 graphicsLayer 的平移：跟手时只重画，不重新测量/放置（同原来的提示层）。
                .graphicsLayer { translationX = swipeOffsetPx }
                .background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
                .then(notice.onClick?.let { click -> Modifier.clickable { click() } } ?: Modifier)
                .then(if (notice.onDismiss == null) Modifier else Modifier.pointerInput(notice.message) {
                    detectHorizontalDragGestures(
                        onDragStart = { settleJob?.cancel() },
                        onDragCancel = {
                            settleJob = swipeScope.launch {
                                animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                            }
                        },
                        onDragEnd = {
                            if (abs(swipeOffsetPx) >= dismissAtPx) {
                                dismissOnSwipe()
                            } else {
                                settleJob = swipeScope.launch {
                                    animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                                }
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            swipeOffsetPx += dragAmount
                        },
                    )
                })
                .onGloballyPositioned { reportBounds(it.boundsInWindow().toNoticeRect()) }
                .padding(start = 12.dp, end = if (notice.actionLabel != null) 4.dp else 12.dp, top = 4.dp, bottom = 4.dp)
                .testTag(notice.testTag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice.message,
                color = keyTextColor,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val actionLabel = notice.actionLabel
            if (actionLabel != null) notice.onAction?.let { action ->
                TextButton(
                    onClick = action,
                    modifier = Modifier.testTag("${notice.testTag}-action"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(actionLabel, color = keyTextColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun androidx.compose.ui.geometry.Rect.toNoticeRect() = android.graphics.Rect(
    floor(left).toInt(), floor(top).toInt(), ceil(right).toInt(), ceil(bottom).toInt())
