package com.kingzcheung.xime.ui.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 长按气泡最右多一格铅笔（「编辑」，用户 11-24）：格数是候选数 + 1，最后一格选中下标等于候选数；
 * 铅笔走自己那条通道（[SwipeState.longPressEditDrawableId]），不占候选图标那份的位，
 * 第一个候选照样画字。只在渲染和选中里多这一格，候选本身不变。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongPressEditCellTest {
    private val key = 100f
    private val keyboard = 1000f
    private val margin = KeyboardKeyMetrics.LongPressMenuMargin.value // dp，Density(1f) 下 1dp = 1px

    private val items = listOf("u", "U", "ū", "ú", "ǔ", "ù", "û", "ü")
    private val editIcon = android.R.drawable.ic_menu_edit

    private fun state(editCell: Boolean, icons: Boolean = false) = SwipeState(
        isPressed = true, isLongPress = true, longPressItems = items, selectedLongPressIndex = items.size,
        longPressDrawableIds = if (icons) listOf(android.R.drawable.ic_menu_edit) else emptyList(),
        longPressEditCell = editCell,
        longPressEditDrawableId = if (editCell) editIcon else null,
    )

    private fun measure(editCell: Boolean, icons: Boolean = false, bitmaps: List<Bitmap> = emptyList(),
        editBitmap: Bitmap? = null) =
        measureSwipeBubble(state(editCell, icons), Rect(600f, 900f, 700f, 1000f), Color.White, Color.Black,
            Color.Blue, key, keyboard, Density(1f), 56f, longPressIconBitmaps = bitmaps,
            longPressEditBitmap = editBitmap, keyLabelTypeface = android.graphics.Typeface.DEFAULT)!!

    private fun solid(color: Int) = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test fun `the edit cell makes one more cell of the same width`() {
        val plain = measure(editCell = false)
        val withEdit = measure(editCell = true)
        // 八项：八个键宽；加铅笔：九个键宽，每格仍是一个键宽。
        assertEquals(800f, plain.pathBodyWidth, 0.01f)
        assertEquals(900f, withEdit.pathBodyWidth, 0.01f)
        assertEquals(100f, withEdit.pathBodyWidth / (items.size + 1), 0.01f)
        assertEquals(9, withEdit.longPressItems.size + if (withEdit.longPressEditCell) 1 else 0)
        assertEquals(8, plain.longPressItems.size + if (plain.longPressEditCell) 1 else 0)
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

    @Test fun `the pencil has its own bitmap and never shifts the item icons`() {
        val edit = solid(android.graphics.Color.RED)
        // 字母键：候选那份图标是空的，铅笔单独一份。
        val data = measure(editCell = true, editBitmap = edit)
        assertTrue("铅笔不能混进候选图标那份", data.longPressIconBitmaps.isEmpty())
        assertNotNull(data.longPressEditBitmap)
        // 结构上第一格仍是候选（不是图标格），最后一格才是铅笔。
        assertEquals(items.size + 1, data.longPressItems.size + if (data.longPressEditCell) 1 else 0)
        assertNull("没有铅笔时不该有位图", measure(editCell = false).longPressEditBitmap)
    }

    @Test fun `the pencil is drawn in the last cell and the first item still draws text`() {
        val painted = Bitmap.createBitmap(1200, 400, Bitmap.Config.ARGB_8888)
        val data = measure(editCell = true, editBitmap = solid(android.graphics.Color.RED))
            .copy(boxLeft = 50f, boxTop = 10f)
        paintSwipeBubble(Canvas(painted), data)
        val cells = KeyboardKeyMetrics.longPressMenuCells(600f, key, items.size + 1, false, keyboard, margin)
        val bodyLeft = 50f + data.pathBodyLeft
        val top = (10f + data.bodyHeightPx / 2f).toInt()
        // 铅笔格：画了图标（红），不是底色。
        val pencil = painted.getPixel((bodyLeft + (items.size + 0.5f) * cells.cellWidth).toInt(), top)
        assertTrue("铅笔格应画上图标，实际 $pencil", android.graphics.Color.green(pencil) < 200)
        // 第一个候选格画的是字，不是铅笔（以前铅笔进了图标那份，第一格被画成铅笔）。
        val firstItem = painted.getPixel((bodyLeft + cells.cellWidth / 2f).toInt(), top)
        assertTrue("第一个候选不该是铅笔，实际 $firstItem", android.graphics.Color.green(firstItem) > 200)
    }

    @Test fun `without an edit cell the bubble stays as before`() {
        assertEquals(false, SwipeState().longPressEditCell)
        assertNull(SwipeState().longPressEditDrawableId)
        assertEquals(false, measure(editCell = false).longPressEditCell)
        assertTrue(measure(editCell = true).longPressEditCell)
    }
}
