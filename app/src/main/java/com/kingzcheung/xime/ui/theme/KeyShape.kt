package com.kingzcheung.xime.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Key cap corners and seam styles, for every layout and panel. ROUNDED keeps the configured radius (xime.yaml
 * key.corner_radius, 8 dp by default); SQUARE and SHARP cap it, so a theme that is already squarer stays as it is;
 * ROUNDER raises it to at least [ROUNDER_RADIUS] (10-31: someone's small-screen keyboard with rounder keys), larger
 * radii stay; BORDERLESS removes the gaps, corners, shadows and material edges so all keys connect into one surface;
 * DIVIDER_GRID removes the gaps the same way and keeps a hairline inside every key cell.
 * Honeycomb letter keys keep their hexagons. IDs are stored; keep them upgrade compatible.
 */
enum class KeyShape(val id: String, val title: String, private val maxRadius: Int?, private val minRadius: Int? = null) {
    ROUNDED("rounded", "圆角", null),
    /** Rounder caps: 12 dp, about a third of a phone key's width, like a small-screen merged keyboard. */
    ROUNDER("rounder", "大圆角", null, ROUNDER_RADIUS),
    /** iOS 18 and earlier: small corners, same proportion to the key width. */
    SQUARE("square", "方形", 5),
    SHARP("sharp", "直角", 0),
    /** 无间距、无边框：所有按键紧密连成一片显示。 */
    BORDERLESS("borderless", "无框", 0),
    /** 无间距但保留细分割框：按键紧密拼接，仅以细线分出各键格。 */
    DIVIDER_GRID("divider_grid", "分割框", 0);

    /** 无间距紧密拼接（无框、分割框）：键帽内缩与键距清零、直角贴合、不画键帽阴影与键位动效。 */
    val isSeamless: Boolean get() = this == BORDERLESS || this == DIVIDER_GRID
    /** 无框：连键帽底色上的材质描边也不要，全部按键连成一片。 */
    val isBorderless: Boolean get() = this == BORDERLESS
    /** 分割框：无间距拼接，另在每个键格内侧画一圈细线。 */
    val hasDividerFrame: Boolean get() = this == DIVIDER_GRID

    fun radius(configured: Int): Int {
        val capped = maxRadius?.let { minOf(it, configured) } ?: configured
        return minRadius?.let { maxOf(it, capped) } ?: capped
    }
    fun radius(configured: Dp): Dp {
        val capped = maxRadius?.let { minOf(it.dp, configured) } ?: configured
        return minRadius?.let { maxOf(it.dp, capped) } ?: capped
    }

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: ROUNDED
    }
}

private const val ROUNDER_RADIUS = 12
internal const val KEY_FULL_CAPSULE_THRESHOLD_DP = 24f

/** 圆角拉到最大档（>= 24dp）时返回完整胶囊形状（50%），任意键高下都能拉成圆头胶囊（正方形自动成正圆）。 */
fun keyCapShape(radius: Dp): RoundedCornerShape =
    if (radius.value >= KEY_FULL_CAPSULE_THRESHOLD_DP) RoundedCornerShape(50) else RoundedCornerShape(radius)

/** 供阴影、材质与液态玻璃着色器使用的有效圆角半径；>= 24dp 时取大值并交由绘制/着色器按短边一半钳制。 */
fun keyCapEffectiveRadius(radius: Dp): Dp =
    if (radius.value >= KEY_FULL_CAPSULE_THRESHOLD_DP) 999.dp else radius

object KeyShapes {
    var current by mutableStateOf(KeyShape.ROUNDED)
        internal set
}

/**
 * 分割框档位下每个键格内侧的一圈细线：贴着格子边缘画 0.5dp，相邻两格各有半圈，贴合后合成约 1dp 的均匀分割线。
 */
fun Modifier.keyDividerFrame(color: Color, strokeWidth: Dp = 0.5.dp): Modifier = drawWithContent {
    drawContent()
    val strokePx = strokeWidth.toPx().coerceAtLeast(1f)
    val half = strokePx / 2f
    drawRect(
        color = color,
        topLeft = Offset(half, half),
        size = Size((size.width - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
        style = Stroke(width = strokePx),
    )
}
