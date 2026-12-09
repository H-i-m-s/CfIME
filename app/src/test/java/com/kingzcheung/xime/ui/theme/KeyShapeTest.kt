package com.kingzcheung.xime.ui.theme

import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.KeysConfigHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyShapeTest {
    @After fun reset() { KeyShapes.current = KeyShape.ROUNDED }

    @Test fun roundedKeepsTheThemeRadius() {
        assertEquals(8, KeyShape.ROUNDED.radius(8))
        assertEquals(12, KeyShape.ROUNDED.radius(12))
        assertEquals(14.dp, KeyShape.ROUNDED.radius(14.dp))
    }

    /** A shape only ever makes corners squarer: a theme that is already square stays as it is. */
    @Test fun squareAndSharpCapTheRadius() {
        assertEquals(5, KeyShape.SQUARE.radius(8))
        assertEquals(3, KeyShape.SQUARE.radius(3))
        assertEquals(5.dp, KeyShape.SQUARE.radius(14.dp))
        assertEquals(0, KeyShape.SHARP.radius(8))
        assertEquals(0.dp, KeyShape.SHARP.radius(14.dp))
    }

    /** 大圆角只把圆角放大到 12dp；本来就更圆的（展开候选 14dp）不变，直角主题也变圆。 */
    @Test fun rounderRaisesTheRadius() {
        assertEquals(12, KeyShape.ROUNDER.radius(8))
        assertEquals(12, KeyShape.ROUNDER.radius(0))
        assertEquals(16, KeyShape.ROUNDER.radius(16))
        assertEquals(12.dp, KeyShape.ROUNDER.radius(8.dp))
        assertEquals(14.dp, KeyShape.ROUNDER.radius(14.dp))
    }

    /** 默认仍是圆角：没存过或存了未知值都读成 ROUNDED，旧的四种 id 不变，新两种追加在后面。 */
    @Test fun defaultStaysRounded() {
        assertEquals(KeyShape.ROUNDED, KeyShape.entries.first())
        assertEquals(listOf("rounded", "rounder", "square", "sharp", "borderless", "divider_grid"),
            KeyShape.entries.map { it.id })
    }

    /** 无框与分割框都是无间距拼接；只有无框去掉轮廓，只有分割框画细线。 */
    @Test fun seamlessShapesAreDerivedFromTheEnum() {
        assertEquals(true, KeyShape.BORDERLESS.isSeamless)
        assertEquals(true, KeyShape.BORDERLESS.isBorderless)
        assertEquals(false, KeyShape.BORDERLESS.hasDividerFrame)
        assertEquals(true, KeyShape.DIVIDER_GRID.isSeamless)
        assertEquals(false, KeyShape.DIVIDER_GRID.isBorderless)
        assertEquals(true, KeyShape.DIVIDER_GRID.hasDividerFrame)
        listOf(KeyShape.ROUNDED, KeyShape.ROUNDER, KeyShape.SQUARE, KeyShape.SHARP).forEach {
            assertEquals(false, it.isSeamless)
            assertEquals(false, it.isBorderless)
            assertEquals(false, it.hasDividerFrame)
        }
    }

    /** 无间距两档的圆角恒为 0：主题配的圆角多大都直拼。 */
    @Test fun seamlessShapesAreSquare() {
        assertEquals(0, KeyShape.BORDERLESS.radius(8))
        assertEquals(0, KeyShape.BORDERLESS.radius(14))
        assertEquals(0.dp, KeyShape.BORDERLESS.radius(14.dp))
        assertEquals(0, KeyShape.DIVIDER_GRID.radius(8))
        assertEquals(0.dp, KeyShape.DIVIDER_GRID.radius(14.dp))
    }

    @Test fun storedIdsStayReadable() {
        assertEquals(KeyShape.ROUNDED, KeyShape.fromId(null))
        assertEquals(KeyShape.ROUNDED, KeyShape.fromId("hexagon"))
        KeyShape.entries.forEach { assertEquals(it, KeyShape.fromId(it.id)) }
    }

    /** Every layout reads its key radius from the key config, so the shape applies there once. */
    @Test fun keyConfigFollowsTheShape() {
        val configured = KeysConfigHelper.configuredKeyCornerRadius()
        KeyShapes.current = KeyShape.SQUARE
        assertEquals(minOf(5, configured), KeysConfigHelper.getKeyboardKeyConfig().cornerRadius)
        KeyShapes.current = KeyShape.SHARP
        assertEquals(0, KeysConfigHelper.getKeyboardKeyConfig().cornerRadius)
        KeyShapes.current = KeyShape.ROUNDER
        assertEquals(maxOf(12, configured), KeysConfigHelper.getKeyboardKeyConfig().cornerRadius)
        KeyShapes.current = KeyShape.ROUNDED
        assertEquals(configured, KeysConfigHelper.getKeyboardKeyConfig().cornerRadius)
        assertEquals(configured, KeysConfigHelper.configuredKeyCornerRadius())
    }
}
