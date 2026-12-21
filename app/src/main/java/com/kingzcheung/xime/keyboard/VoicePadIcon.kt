package com.kingzcheung.xime.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 语音小键盘工具栏图标：与悬浮窗图标（PictureInPictureAlt）完全一致的外框尺寸（1..23 x 3..21），
 * 去掉内部小框并居中放入简洁麦克风标志。
 */
internal val VoicePadIcon: ImageVector by lazy {
    ImageVector.Builder("VoicePad", 24.dp, 24.dp, 24f, 24f)
        // 外框与 Icons.Outlined.PictureInPictureAlt（M21,3H3..23,21，2dp 描边）完全对齐
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 4.0f)
            lineTo(20.5f, 4.0f)
            quadTo(22.0f, 4.0f, 22.0f, 5.5f)
            lineTo(22.0f, 18.5f)
            quadTo(22.0f, 20.0f, 20.5f, 20.0f)
            lineTo(3.5f, 20.0f)
            quadTo(2.0f, 20.0f, 2.0f, 18.5f)
            lineTo(2.0f, 5.5f)
            quadTo(2.0f, 4.0f, 3.5f, 4.0f)
            close()
        }
        // 中央麦克风音头胶囊
        .path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 7.0f)
            curveTo(12.9f, 7.0f, 13.6f, 7.72f, 13.6f, 8.6f)
            lineTo(13.6f, 11.4f)
            curveTo(13.6f, 12.28f, 12.9f, 13.0f, 12.0f, 13.0f)
            curveTo(11.1f, 13.0f, 10.4f, 12.28f, 10.4f, 11.4f)
            lineTo(10.4f, 8.6f)
            curveTo(10.4f, 7.72f, 11.1f, 7.0f, 12.0f, 7.0f)
            close()
        }
        // 麦克风 U 型支架与底座
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.55f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(8.5f, 11.2f)
            curveTo(8.5f, 13.3f, 10.05f, 14.9f, 12.0f, 14.9f)
            curveTo(13.95f, 14.9f, 15.5f, 13.3f, 15.5f, 11.2f)
            moveTo(12.0f, 14.9f)
            lineTo(12.0f, 17.1f)
            moveTo(10.0f, 17.1f)
            lineTo(14.0f, 17.1f)
        }
        .build()
}

/**
 * 切换单钮球图标：沿用外圆环形态（类似 RadioButtonChecked 外圈），去掉内部实心圆并居中换成麦克风标志。
 */
internal val VoiceOrbSwitchIcon: ImageVector by lazy {
    ImageVector.Builder("VoiceOrbSwitch", 24.dp, 24.dp, 24f, 24f)
        // 外圆环（r=9.2，视觉与 RadioButtonChecked 外圈一致）
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.95f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12.0f, 2.8f)
            arcTo(9.2f, 9.2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.99f, 2.8f)
            close()
        }
        // 中央麦克风音头胶囊
        .path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 6.8f)
            curveTo(12.88f, 6.8f, 13.55f, 7.5f, 13.55f, 8.35f)
            lineTo(13.55f, 11.25f)
            curveTo(13.55f, 12.1f, 12.88f, 12.8f, 12.0f, 12.8f)
            curveTo(11.12f, 12.8f, 10.45f, 12.1f, 10.45f, 11.25f)
            lineTo(10.45f, 8.35f)
            curveTo(10.45f, 7.5f, 11.12f, 6.8f, 12.0f, 6.8f)
            close()
        }
        // 麦克风 U 型支架与底座
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(8.7f, 11.0f)
            curveTo(8.7f, 13.0f, 10.18f, 14.55f, 12.0f, 14.55f)
            curveTo(13.82f, 14.55f, 15.3f, 13.0f, 15.3f, 11.0f)
            moveTo(12.0f, 14.55f)
            lineTo(12.0f, 16.8f)
            moveTo(10.1f, 16.8f)
            lineTo(13.9f, 16.8f)
        }
        .build()
}
