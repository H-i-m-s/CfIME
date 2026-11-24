package com.kingzcheung.xime.ui.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 长按气泡的多行网格（用户 11-24）：五项起排成列×行，整块高度 = 行数 × 一个气泡主体的高度，
 * 宽度 = 列数 × 一个键宽；仍然悬在按键上方，三角还指在按键顶边。
 * 四项以内还是原来那条单行，尺寸不变。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongPressGridBubbleTest {
    private val key = 100f
    private val keyboard = 1000f
    // 按键占 500..600，键盘 100..700 之间（竖屏 26 键中间那排的手感）。
    private val bounds = Rect(500f, 900f, 600f, 1000f)
    // Density(1f)、键高 100px → 放大到 1.5 倍：一行气泡 60px，格高 60，底下的空 9。
    private val row = 60f
    private val gap = 9f

    private fun items(count: Int) = (1..count).map { "i$it" }

    private fun data(count: Int, index: Int = 0) = measureSwipeBubble(
        SwipeState(isPressed = true, isLongPress = true, longPressItems = items(count),
            selectedLongPressIndex = index),
        bounds, Color.White, Color.Black, Color.Blue, key, keyboard, Density(1f), 56f,
        keyLabelTypeface = android.graphics.Typeface.DEFAULT,
    )!!

    @Test fun tenItemsMakeFourByThree() {
        val data = data(count = 10)
        assertEquals(4, data.columns)
        assertEquals(3, data.rows)
        // 一格一个键宽：整块 4 个键宽。
        assertEquals(400f, data.pathBodyWidth, 0.01f)
        // 高度 = 三行，每行一个气泡主体高。
        assertEquals(3 * row, data.bodyHeightPx, 0.01f)
        assertEquals(row, data.cellHeightPx, 0.01f)
        assertEquals(key, data.cellWidthPx, 0.01f)
        // 仍然悬在按键上方：底边离按键顶边一个 gap，高多少往上长多少。
        assertEquals(bounds.top - 3 * row - gap, data.boxTop, 0.01f)
        // 三角还在按键顶边：尖端的长度不变（按键高 + gap）。
        assertEquals(bounds.height + gap, data.pointerHeightPx, 0.01f)
        // 整块以按键为中心，夹在屏幕边距里：中心 550，宽 400 → 350。
        assertEquals(350f, data.boxLeft + data.pathBodyLeft, 0.01f)
    }

    @Test fun fourItemsStayOneRow() {
        val data = data(count = 4)
        assertEquals(1, data.rows)
        assertEquals(4, data.columns)
        // 和以前一样：一行的高度、四个键宽。
        assertEquals(row, data.bodyHeightPx, 0.01f)
        assertEquals(400f, data.pathBodyWidth, 0.01f)
        assertEquals(bounds.top - row - gap, data.boxTop, 0.01f)
    }

    @Test fun threeItemsKeepTheOldCapsule() {
        val data = data(count = 3)
        assertEquals(1, data.rows)
        assertEquals(3, data.columns)
        assertEquals(row, data.bodyHeightPx, 0.01f)
        assertEquals(3 * key, data.pathBodyWidth, 0.01f)
    }

    @Test fun theGridPaintsInsideItsOwnHeight() {
        // 画出来：网格上方（按键和气泡之间）没有东西，整块的顶部以上就是空的。
        val painted = Bitmap.createBitmap(1200, 500, Bitmap.Config.ARGB_8888)
        val data = data(count = 10).copy(boxLeft = 10f, boxTop = 10f)
        paintSwipeBubble(Canvas(painted), data)
        val outside = painted.getPixel((10 + data.pathBodyLeft + 5f).toInt(), 2)
        assertEquals("气泡上面不该画东西", 0, outside)
        // 网格中间（第二行中间那格）有东西：背景色不是透明。
        val middle = painted.getPixel((10 + data.pathBodyLeft + 1.5f * key).toInt(),
            (10 + 1.5f * row).toInt())
        assertTrue("网格里应有底色", middle != 0)
    }
}
