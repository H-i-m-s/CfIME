package com.kingzcheung.xime.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 皮肤选择图标：简洁的小衣服轮廓（24x24 视框，1.85 描边），
 * 在 20dp 工具栏和 26dp 更多菜单卡片下均保持清晰平衡。摘自 Cj keyboard/SkinIcons.kt。
 */
internal val SkinShirtIcon: ImageVector by lazy {
    ImageVector.Builder("SkinShirt", 24.dp, 24.dp, 24f, 24f)
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(9.2f, 4.2f)
            quadTo(12.0f, 7.8f, 14.8f, 4.2f)
            lineTo(17.5f, 4.8f)
            lineTo(21.2f, 8.2f)
            lineTo(19.0f, 11.4f)
            lineTo(17.0f, 10.2f)
            lineTo(17.0f, 19.6f)
            lineTo(7.0f, 19.6f)
            lineTo(7.0f, 10.2f)
            lineTo(5.0f, 11.4f)
            lineTo(2.8f, 8.2f)
            lineTo(6.5f, 4.8f)
            close()
        }
        .build()
}
