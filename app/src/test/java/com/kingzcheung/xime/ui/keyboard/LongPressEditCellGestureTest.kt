package com.kingzcheung.xime.ui.keyboard

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 长按气泡最右那格铅笔（「编辑」，用户 11-24）的手势结算：
 * 停在那一格松手打开编辑面板、不上屏任何候选；滑到别的格仍照旧上屏；没有这一格时和以前一样。
 * 格宽按整条均分（每格一个键宽），和画出来的条一致；这一层只验选中下标和松手结算。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class LongPressEditCellGestureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val items = listOf("u", "U", "ū", "ú", "ǔ", "ù", "û", "ü")
    private var selected: String? = null
    private var edits = 0
    private var taps = 0
    private val previews = mutableListOf<SwipeState>()

    @Composable
    private fun key(editCell: Boolean) {
        Box(Modifier.requiredSize(360.dp, 60.dp).testTag("key").pointerInput(editCell) {
            detectExclusiveKeyGestures(currentActions = {
                KeyGestureActions(
                    text = "u",
                    onTap = { taps++ },
                    onPress = {},
                    onRelease = {},
                    onPreview = { previews += it },
                    longPressItems = items,
                    // 字母键：候选那份图标本来就是空的，铅笔走自己那条通道。
                    longPressDrawableIds = emptyList(),
                    longPressEditCell = editCell,
                    longPressEditDrawableId = if (editCell) android.R.drawable.ic_menu_edit else null,
                    onLongPressSelect = { selected = it },
                    onLongPressEdit = { edits++ },
                    // 九项（八项候选 + 铅笔）按这个键宽均分，手指在哪一格就选哪一格。
                    longPressMenuCells = { count, _ -> LongPressMenuCells(0f, size.width.toFloat(), size.width.toFloat() / count) },
                    keyWidth = size.width.toFloat(),
                )
            })
        })
    }

    private fun holdThenMove(toFraction: Float) {
        val node = rule.onNodeWithTag("key")
        rule.mainClock.autoAdvance = false
        node.performTouchInput { down(center) }
        // 长按菜单默认 400ms 到点。
        rule.mainClock.advanceTimeBy(500)
        node.performTouchInput {
            moveTo(androidx.compose.ui.geometry.Offset(width * toFraction, height / 2f))
        }
        rule.mainClock.advanceTimeBy(50)
        node.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test fun `releasing on the last cell opens the editor and commits nothing`() {
        selected = null; edits = 0; taps = 0; previews.clear()
        rule.setContent { key(editCell = true) }
        holdThenMove(0.95f)
        assertEquals(1, edits)
        assertNull("停在铅笔格不该上屏候选", selected)
        assertEquals("停在铅笔格不算点按", 0, taps)
        // 气泡里报出来的也是「多一格」，而且按下标看得到手指停在最后一格。
        assertTrue(previews.any { it.isLongPress && it.longPressEditCell })
        assertEquals(items.size, previews.last { it.isLongPress && it.longPressItems.isNotEmpty() }
            .selectedLongPressIndex.coerceIn(0, items.size))
    }

    @Test fun `releasing on an item still commits it`() {
        selected = null; edits = 0; taps = 0; previews.clear()
        rule.setContent { key(editCell = true) }
        // 九格（八项候选 + 铅笔）均分：停在最左那一格是第一个候选。
        holdThenMove(0.06f)
        assertEquals(0, edits)
        assertEquals("u", selected)
        assertEquals(0, taps)
    }

    @Test fun `the pencil does not take a place in the item icons`() {
        selected = null; edits = 0; taps = 0; previews.clear()
        rule.setContent { key(editCell = true) }
        holdThenMove(0.95f)
        val shown = previews.last { it.isLongPress && it.longPressItems.isNotEmpty() }
        assertTrue("铅笔不能混进候选图标那份", shown.longPressDrawableIds.isEmpty())
        assertEquals(android.R.drawable.ic_menu_edit, shown.longPressEditDrawableId)
        assertEquals(1, edits)
    }

    @Test fun `without the edit cell the far right is the last item`() {
        selected = null; edits = 0; taps = 0; previews.clear()
        rule.setContent { key(editCell = false) }
        holdThenMove(0.95f)
        assertEquals(0, edits)
        assertEquals(items.last(), selected)
        assertTrue(previews.none { it.longPressEditCell })
        assertNull(previews.last { it.isLongPress && it.longPressItems.isNotEmpty() }.longPressEditDrawableId)
    }
}
