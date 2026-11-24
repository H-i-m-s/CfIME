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
 * 长按气泡最右多一格铅笔（「编辑」，用户 11-24）：格数是候选数 + 1，最后一格选中下标等于候选数；
 * 只在渲染和选中里多这一格，候选本身不变。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongPressEditCellTest {
    private val key = 100f
    private val keyboard = 1000f
    private val margin = KeyboardKeyMetrics.LongPressMenuMargin.value // dp，Density(1f) 下 1dp = 1px

    private val items = listOf("u", "U", "ū", "ú", "ǔ", "ù", "û", "ü")

    private fun state(editCell: Boolean, icons: Boolean = false) = SwipeState(
        isPressed = true, isLongPress = true, longPressItems = items, selectedLongPressIndex = items.size,
        longPressDrawableIds = if (icons) listOf(android.R.drawable.ic_menu_edit) else emptyList(),
        longPressEditCell = editCell,
    )

    private fun measure(editCell: Boolean, icons: Boolean = false, bitmaps: List<Bitmap> = emptyList()) =
        measureSwipeBubble(state(editCell, icons), Rect(600f, 900f, 700f, 1000f), Color.White, Color.Black,
            Color.Blue, key, keyboard, Density(1f), 56f, longPressIconBitmaps = bitmaps,
            keyLabelTypeface = android.graphics.Typeface.DEFAULT)!!

    @Test fun `the edit cell makes one more cell of the same width`() {
        val plain = measure(editCell = false)
        val withEdit = measure(editCell = true)
        // 八项：八个键宽；加铅笔：九个键宽，每格仍是一个键宽。
        assertEquals(800f, plain.pathBodyWidth, 0.01f)
        assertEquals(900f, withEdit.pathBodyWidth, 0.01f)
        assertEquals(100f, withEdit.pathBodyWidth / (items.size + 1), 0.01f)
        assertEquals(items.size + 1, withEdit.longPressItems.size + if (withEdit.longPressEditCell) 1 else 0)
        assertEquals(items.size, plain.longPressItems.size + if (plain.longPressEditCell) 1 else 0)
    }

    @Test fun `the last cell is the edit cell`() {
        val cells = KeyboardKeyMetrics.longPressMenuCells(600f, key, items.size + 1, false, keyboard, margin)
        // 最后一格的中心选中的就是那一格（= 候选数），也就是编辑。
        val lastCentre = cells.left + (items.size + 0.5f) * cells.cellWidth
        assertEquals(items.size, KeyboardKeyMetrics.longPressMenuIndex(lastCentre, cells, items.size + 1))
        // 往右挪到条外也停在那一格；左边一格还是最后一个候选。
        assertEquals(items.size, KeyboardKeyMetrics.longPressMenuIndex(5000f, cells, items.size + 1))
        assertEquals(items.size - 1, KeyboardKeyMetrics.longPressMenuIndex(lastCentre - cells.cellWidth, cells,
            items.size + 1))
        // 没有铅笔时同样的位置是最后一个候选。
        assertEquals(items.size - 1, KeyboardKeyMetrics.longPressMenuIndex(lastCentre, cells, items.size))
    }

    @Test fun `the pencil is drawn in the last cell only when there is an edit cell`() {
        val icon = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        // 候选格里放透明的占位图（图标格画 bitmap，不放字），只有最后一格是真铅笔图标。
        val empty = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val bitmaps = List(items.size) { empty } + icon
        val painted = Bitmap.createBitmap(1200, 400, Bitmap.Config.ARGB_8888)
        val data = measure(editCell = true, icons = true, bitmaps = bitmaps).copy(boxLeft = 50f, boxTop = 10f)
        paintSwipeBubble(Canvas(painted), data)
        val cells = KeyboardKeyMetrics.longPressMenuCells(600f, key, items.size + 1, true, keyboard, margin)
        val bodyLeft = 50f + data.pathBodyLeft
        val lastCellCentre = bodyLeft + (items.size + 0.5f) * cells.cellWidth
        val top = 10f + data.bodyHeightPx / 2f
        // 铅笔格：画了图标（红），不是底色。
        val pencil = painted.getPixel(lastCellCentre.toInt(), top.toInt())
        assertTrue("铅笔格应画上图标，实际 $pencil", android.graphics.Color.green(pencil) < 200)
        // 候选那一格没有图标（文字是黑的，底色是白的）。
        val firstItem = painted.getPixel((bodyLeft + cells.cellWidth / 2f).toInt(), top.toInt())
        assertTrue("候选格不该有图标，实际 $firstItem", android.graphics.Color.green(firstItem) > 200)
    }

    @Test fun `without an edit cell the bubble stays as before`() {
        assertEquals(false, SwipeState().longPressEditCell)
        assertEquals(false, measure(editCell = false).longPressEditCell)
        assertTrue(measure(editCell = true).longPressEditCell)
    }
}
