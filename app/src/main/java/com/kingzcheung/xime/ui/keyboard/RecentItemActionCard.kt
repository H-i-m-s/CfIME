package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.common.CompactMenuStyle
import kotlin.math.roundToInt

/** 最近使用页的格子长按目标：被长按的文字，以及它在面板坐标里的位置。 */
internal data class RecentItemActionTarget(val text: String, val anchor: Rect)

/** 卡片里的一个动作按钮；删除用醒目色区分。 */
internal data class RecentItemAction(
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

private val RecentActionDestructiveColor = Color(0xFFE57373)

/**
 * 贴在被长按格子上方的浮层卡片容器（肤色条与最近使用操作卡共用）：
 * 盖一层全屏透明遮罩拦点击，点卡片外只关闭；卡片居中放在格子上方，上方放不下就放下面，
 * 左右夹紧不超出面板宽度。
 */
@Composable
internal fun AnchoredCardOverlay(
    anchor: Rect,
    onDismiss: () -> Unit,
    scrimTag: String,
    card: @Composable (panelWidth: Dp) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panelWidth = maxWidth
        Layout(content = {
            Box(Modifier.fillMaxSize().testTag(scrimTag)
                .pointerInput(Unit) { detectTapGestures { onDismiss() } })
            card(panelWidth)
        }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val scrim = measurables[0].measure(Constraints.fixed(width, height))
            val cardPlaceable = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
            val gap = 4.dp.roundToPx()
            val x = (anchor.center.x - cardPlaceable.width / 2f).roundToInt()
                .coerceIn(0, (width - cardPlaceable.width).coerceAtLeast(0))
            val above = anchor.top - gap - cardPlaceable.height
            val y = (if (above >= 0f) above else anchor.bottom + gap).roundToInt()
                .coerceIn(0, (height - cardPlaceable.height).coerceAtLeast(0))
            layout(width, height) {
                scrim.place(0, 0)
                cardPlaceable.place(x, y)
            }
        }
    }
}

/**
 * 最近使用页长按卡片：复用肤色条的卡片取色、圆角和阴影，
 * 预览下面按需给一排肤色变体，再列操作按钮。
 */
@Composable
internal fun RecentItemActionCardOverlay(
    target: RecentItemActionTarget,
    onDismiss: () -> Unit,
    actions: List<RecentItemAction>,
    skinTones: List<String> = emptyList(),
    onSkinTonePick: ((String) -> Unit)? = null,
) {
    val colors = keyboardCardColors()
    AnchoredCardOverlay(anchor = target.anchor, onDismiss = onDismiss, scrimTag = "recent-item-dismiss") { panelWidth ->
        val cardPadding = 12.dp
        // 有肤色排时按钮跟肤色排同宽对齐；无肤色排时按钮收窄到贴合文字的最小宽，卡片按内容收缩。
        val buttonMinWidth: Dp = if (skinTones.isNotEmpty())
            40.dp * skinTones.size + 4.dp * (skinTones.size - 1).coerceAtLeast(0) else 148.dp
        val maxCardWidth = (panelWidth - 16.dp).coerceAtLeast(1.dp)
        Column(
            Modifier.shadow(CompactMenuStyle.Elevation, CompactMenuStyle.Shape)
                .clip(CompactMenuStyle.Shape)
                .background(colors.card)
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("recent-item-action-card")
                .widthIn(max = maxCardWidth)
                .padding(cardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = target.text,
                color = colors.text,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (skinTones.isNotEmpty() && onSkinTonePick != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    skinTones.forEachIndexed { index, variant ->
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                            .clickable { onSkinTonePick(variant) }
                            .testTag("recent-item-skin-tone:$index"),
                            contentAlignment = Alignment.Center) {
                            Text(variant, color = colors.text, fontSize = 22.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            if (actions.isNotEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    actions.forEachIndexed { index, action ->
                        val tint = if (action.destructive) RecentActionDestructiveColor else colors.text
                        Box(Modifier.widthIn(min = buttonMinWidth, max = (maxCardWidth - cardPadding * 2).coerceAtLeast(buttonMinWidth))
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(tint.copy(alpha = 0.08f))
                            .clickable { action.onClick() }
                            .padding(horizontal = 12.dp)
                            .testTag("recent-item-action:$index"),
                            contentAlignment = Alignment.Center) {
                            Text(action.label, color = tint, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
