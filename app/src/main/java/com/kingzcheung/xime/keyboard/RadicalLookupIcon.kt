package com.kingzcheung.xime.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 「拼字输入」自定义矢量图标（方案 C：圆榫微倾动感版）：
 * 左右两片圆角拼图块中间留清晰对接口间距，左片带圆弧凹槽，右片带匹配圆头榫头并轻抬微倾 5°。
 *
 * 来源：来自 CJIME（onlyjco）的同名文件 RadicalLookupIcon.kt，与原项目同为 GPL-3.0。
 */
internal val RadicalLookupIcon: ImageVector by lazy {
    val stroke = SolidColor(Color.Black)
    val strokeWidth = 1.75f
    ImageVector.Builder(
        name = "RadicalLookup",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // 左片：圆角矩形块 + 右侧居中圆弧凹槽（x: 1.8..9.6, y: 4.6..19.8）
        path(
            fill = null,
            stroke = stroke,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.9f, 4.6f)
            lineTo(7.5f, 4.6f)
            quadTo(9.6f, 4.6f, 9.6f, 6.7f)
            lineTo(9.6f, 9.7f)
            lineTo(8.55f, 9.7f)
            curveTo(5.85f, 9.7f, 5.85f, 14.7f, 8.55f, 14.7f)
            lineTo(9.6f, 14.7f)
            lineTo(9.6f, 17.7f)
            quadTo(9.6f, 19.8f, 7.5f, 19.8f)
            lineTo(3.9f, 19.8f)
            quadTo(1.8f, 19.8f, 1.8f, 17.7f)
            lineTo(1.8f, 6.7f)
            quadTo(1.8f, 4.6f, 3.9f, 4.6f)
            close()
        }
        // 右片：匹配圆头榫头，轻抬并微倾 5°（与左片保持清晰间距）
        group(
            rotate = 5f,
            pivotX = 18.6f,
            pivotY = 11.6f,
        ) {
            path(
                fill = null,
                stroke = stroke,
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(17.1f, 4.0f)
                lineTo(20.0f, 4.0f)
                quadTo(22.1f, 4.0f, 22.1f, 6.1f)
                lineTo(22.1f, 17.1f)
                quadTo(22.1f, 19.2f, 20.0f, 19.2f)
                lineTo(17.1f, 19.2f)
                quadTo(15.0f, 19.2f, 15.0f, 17.1f)
                lineTo(15.0f, 13.95f)
                lineTo(14.0f, 13.95f)
                curveTo(11.65f, 13.95f, 11.65f, 9.25f, 14.0f, 9.25f)
                lineTo(15.0f, 9.25f)
                lineTo(15.0f, 6.1f)
                quadTo(15.0f, 4.0f, 17.1f, 4.0f)
                close()
            }
        }
    }.build()
}
