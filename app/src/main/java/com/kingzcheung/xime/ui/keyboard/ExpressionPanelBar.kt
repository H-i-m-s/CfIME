package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val PanelCategoryHeight = 32.dp
internal val PanelCategoryVerticalPadding = 4.dp

/** 表情、颜文字页右下角的两个浮键：删除在上、换行在下，和键盘右列的位置一致。 */
internal val ExpressionFloatingKeySize = 36.dp
internal val ExpressionFloatingKeyGap = 4.dp
internal val ExpressionFloatingKeyMargin = 4.dp

/** 这两个键压住的底部高度（含边距）：网格末尾照着它让位，列表末尾照着它留出空白。 */
internal val ExpressionFloatingBand = ExpressionFloatingKeySize * 2 + ExpressionFloatingKeyGap + ExpressionFloatingKeyMargin

/** One content bar, like the clipboard filters: modes, scrollable categories. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ExpressionPanelBar(
    textColor: Color,
    leadingTabs: @Composable RowScope.() -> Unit,
    categories: @Composable RowScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth().testTag("expression-controls").padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        leadingTabs()
        Box(Modifier.width(1.dp).height(16.dp).background(textColor.copy(alpha = .16f)))
        categories()
    }
}

/**
 * 表情、颜文字页右下角的浮键。换行走 Shift+回车那条路（永远换行，不会因为「回车发送」把消息发出去），
 * 删除长按仍是删掉整个颜文字（[onDeleteFace]，只有颜文字页给）。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ExpressionFloatingKeys(
    textColor: Color,
    onDelete: () -> Unit,
    onEnter: () -> Unit,
    modifier: Modifier = Modifier,
    onDeleteFace: (() -> Unit)? = null,
) {
    val colors = keyboardCardColors()
    Column(modifier.padding(ExpressionFloatingKeyMargin).width(ExpressionFloatingKeySize),
        verticalArrangement = Arrangement.spacedBy(ExpressionFloatingKeyGap)) {
        FloatingKey(Icons.AutoMirrored.Filled.Backspace, "删除", "expression-delete", colors.card, textColor,
            onClick = onDelete, onLongClick = onDeleteFace)
        FloatingKey(Icons.AutoMirrored.Filled.KeyboardReturn, "换行", "expression-enter", colors.card, textColor,
            onClick = onEnter, onLongClick = null)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FloatingKey(
    icon: ImageVector, description: String, tag: String,
    background: Color, tint: Color,
    onClick: () -> Unit, onLongClick: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.size(ExpressionFloatingKeySize).testTag(tag)
        .shadow(2.dp, shape).clip(shape).background(background)
        // 压在表情格上：加一圈细边，深浅主题下都看得出这是一块按键。
        .border(1.dp, tint.copy(alpha = .18f), shape)
        .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick,
            onLongClickLabel = if (onLongClick != null) "删除整个颜文字" else null)
        .semantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
internal fun ExpressionTab(label: String, chosen: Boolean, textColor: Color, accentColor: Color,
    modifier: Modifier = Modifier, description: String = label, onClick: () -> Unit) {
    Box(modifier.heightIn(min = PanelCategoryHeight).widthIn(min = 28.dp).clip(RoundedCornerShape(8.dp))
        .background(if (chosen) accentColor.copy(alpha = .22f) else Color.Transparent)
        .semantics { selected = chosen; contentDescription = description }
        .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 6.dp, vertical = PanelCategoryVerticalPadding),
        contentAlignment = Alignment.Center) {
        Text(label, color = textColor, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1)
    }
}

/** 表情、颜文字、符号面板“最近”为空时同一句式、同一颜色（主题字色的一半）。 */
@Composable
internal fun PanelEmptyHint(text: String, textColor: Color, modifier: Modifier = Modifier) {
    Box(modifier.testTag("panel-empty-hint"), contentAlignment = Alignment.Center) {
        Text(text, color = textColor.copy(alpha = .5f), fontSize = 14.sp)
    }
}
