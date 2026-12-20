package com.kingzcheung.xime.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 键盘手写的图标：完整键盘上斜放一支笔，笔周围留一圈透明间隙把底下的键盘线断开。
 *
 * 形状取自 Material Icons 的 keyboard 与 Draw 的笔身（和手写板同一枝笔，不带笔迹曲线）。
 * 键盘按 0.93 倍放在下方，笔按 0.68 倍从右上斜插入键面，外面的间隙取 1.1 视框单位，
 * 用键盘轮廓减去笔形外扩得到，所以键盘的框和键位只在笔压到的地方断开，其余保持完整。
 * 笔的轮廓和键盘线条不交叉；两条路径都填实色，笔身那道细缝靠 [PathFillType.EvenOdd] 留出。
 */
internal val KeyboardHandwritingIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "KeyboardHandwriting",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            rings(KeyboardRings)
        }
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            rings(PenRings)
        }
    }.build()
}

private fun PathBuilder.rings(rings: List<FloatArray>) {
    for (pts in rings) {
        moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            lineTo(pts[i], pts[i + 1])
            i += 2
        }
        close()
    }
}

private val KeyboardRings: List<FloatArray> = listOf(
    floatArrayOf(
        3.07f, 10.56f, 2.92f, 10.81f, 2.8f, 11.07f, 2.73f, 11.36f, 2.71f, 11.66f, 2.71f, 21.11f, 2.8f, 21.55f, 2.98f, 21.94f, 3.25f, 22.27f, 3.58f, 22.54f,
        3.84f, 22.67f, 4.11f, 22.77f, 4.56f, 22.82f, 19.44f, 22.82f, 19.89f, 22.77f, 20.29f, 22.61f, 20.65f, 22.37f, 20.85f, 22.17f, 21.02f, 21.94f, 21.15f, 21.68f,
        21.25f, 21.41f, 21.3f, 20.96f, 21.3f, 11.66f, 21.25f, 11.21f, 21.09f, 10.81f, 20.85f, 10.45f, 20.56f, 10.18f, 20.31f, 10.26f, 20.22f, 10.27f, 20.15f, 10.57f,
        20.05f, 10.76f, 19.91f, 10.93f, 19.18f, 11.66f, 19.44f, 11.66f, 19.44f, 20.96f, 4.56f, 20.96f, 4.56f, 11.66f, 10.3f, 11.66f, 12.16f, 9.8f, 4.41f, 9.81f,
        4.11f, 9.85f, 3.71f, 10.01f, 3.36f, 10.25f,
    ),
    floatArrayOf(
        8.9f, 14.45f, 8.9f, 13.52f, 8.92f, 13.3f, 8.98f, 13.1f, 9.09f, 12.91f, 9.37f, 12.59f, 8.28f, 12.59f, 8.28f, 14.45f,
    ),
    floatArrayOf(
        8.28f, 17.24f, 9.3f, 17.24f, 9.09f, 17.01f, 8.98f, 16.82f, 8.92f, 16.61f, 8.9f, 16.4f, 8.9f, 15.38f, 8.28f, 15.38f,
    ),
    floatArrayOf(
        5.49f, 15.38f, 5.49f, 17.24f, 7.35f, 17.24f, 7.35f, 15.38f,
    ),
    floatArrayOf(
        7.35f, 12.59f, 5.49f, 12.59f, 5.49f, 14.45f, 7.35f, 14.45f,
    ),
    floatArrayOf(
        15.72f, 20.03f, 15.72f, 18.17f, 8.28f, 18.17f, 8.28f, 20.03f,
    ),
    floatArrayOf(
        13.86f, 17.24f, 15.72f, 17.24f, 15.72f, 15.38f, 15.46f, 15.38f, 13.86f, 16.98f,
    ),
    floatArrayOf(
        18.51f, 15.38f, 16.65f, 15.38f, 16.65f, 17.24f, 18.51f, 17.24f,
    ),
    floatArrayOf(
        18.51f, 14.45f, 18.51f, 12.59f, 18.25f, 12.59f, 16.65f, 14.19f, 16.65f, 14.45f,
    ),
)

private val PenRings: List<FloatArray> = listOf(
    floatArrayOf(
        20.82f, 8.46f, 21.02f, 8.21f, 21.12f, 8.01f, 21.18f, 7.81f, 21.21f, 7.61f, 21.21f, 7.4f, 21.18f, 7.19f, 21.12f, 6.99f, 20.96f, 6.71f, 20.82f, 6.54f,
        19.86f, 5.58f, 19.6f, 5.38f, 19.31f, 5.25f, 19f, 5.19f, 18.69f, 5.2f, 18.39f, 5.28f, 18.19f, 5.38f, 18.02f, 5.51f, 17.21f, 6.3f, 20.1f, 9.19f,
    ),
    floatArrayOf(
        10f, 13.52f, 10f, 16.4f, 12.88f, 16.4f, 19.13f, 10.15f, 16.25f, 7.26f,
    ),
    floatArrayOf(
        12.32f, 15.04f, 11.36f, 15.04f, 11.36f, 14.08f, 16.25f, 9.19f, 17.21f, 10.15f,
    ),
)
