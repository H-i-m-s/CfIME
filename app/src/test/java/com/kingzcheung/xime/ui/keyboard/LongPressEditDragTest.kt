package com.kingzcheung.xime.ui.keyboard

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 长按气泡里的「编辑」（真机 11-24）：气泡出来以后，手指从按下点往上走够触发距离就立刻打开这一键的编辑面板，
 * 这一次手势什么都不上屏；推不到阈值松手照旧提交当前选中的那一项；没有编辑动作的键往上推也一样只是提交。
 *
 * 触发距离是动态的（[KeyboardKeyMetrics.longPressEditThresholdPx]）：至少三个气泡高，网格行数多时按
 * 「顶行 + 一个半气泡高」推远。气泡高 40dp 时单行 120dp、三行 140dp；所以三行的用例推 150dp 触发、
 * 推 100dp 还只是选到最上面一行。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class LongPressEditDragTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val accents = listOf("u", "U", "ū", "ú", "ǔ", "ù", "û", "ü")
    private val single = listOf("u", "U", "ū")
    private var selected: String? = null
    private var edits = 0
    private var taps = 0

    /**
     * [rows] 行网格：3 行是八项（3×3，最后一行第三格空着），1 行是三项单行。
     * 格高就是一个气泡主体高（40dp），格子按这个键宽均分。
     */
    @Composable
    private fun key(edit: Boolean, rows: Int = 3) {
        val density = LocalDensity.current
        val bubble = with(density) { 40.dp.toPx() }
        val menuItems = if (rows == 1) single else accents
        Box(Modifier.requiredSize(360.dp, 400.dp).testTag("key").pointerInput(edit, rows) {
            detectExclusiveKeyGestures(currentActions = {
                KeyGestureActions(
                    text = "u",
                    onTap = { taps++ },
                    onPress = {},
                    onRelease = {},
                    onPreview = {},
                    longPressItems = menuItems,
                    longPressDrawableIds = emptyList(),
                    onLongPressSelect = { selected = it },
                    onLongPressEdit = if (edit) ({ edits++ }) else null,
                    // 和真机上 KeyButton 给的那两个数一样：三个气泡高 + 一个气泡高，实际阈值由手势按行数算。
                    longPressEditDragPx = if (edit) bubble * LONG_PRESS_EDIT_DRAG_BUBBLES else 0f,
                    longPressBubbleHeightPx = if (edit) bubble else 0f,
                    longPressMenuGrid = { count, _ ->
                        val columns = if (rows == 1) count else 3
                        val w = size.width.toFloat()
                        LongPressMenuGrid(0f, -(rows * bubble + 6f), w, rows * bubble,
                            w / columns, bubble, columns, rows)
                    },
                    keyWidth = size.width.toFloat(),
                )
            })
        })
    }

    /** 按住到长按到点（菜单 400ms），再往上推 [upDp]，松手。 */
    private fun holdThenDragUp(upDp: Float) {
        val node = rule.onNodeWithTag("key")
        rule.mainClock.autoAdvance = false
        node.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(500)
        node.performTouchInput { moveBy(Offset(0f, -upDp.dp.toPx())) }
        rule.mainClock.advanceTimeBy(50)
        node.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test fun `three rows need one and a half bubbles above the top row to edit`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = true, rows = 3) }
        // 阈值 140dp（2×40 + 1.5×40）：推 150dp 过了。
        holdThenDragUp(150f)
        assertEquals(1, edits)
        assertNull("往上推打开了面板就不该再上屏候选", selected)
        assertEquals("也不算点按", 0, taps)
    }

    @Test fun `stopping at the top row still commits instead of opening the editor`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = true, rows = 3) }
        // 100dp 走完最后一行到最上面一行（两格高），但没到 140dp 的编辑线。
        holdThenDragUp(100f)
        assertEquals("不该打开面板", 0, edits)
        // 按下点在键中间 → 锚在中间一列；最上面一行中间那格是 U。
        assertEquals(accents[1], selected)
        assertEquals(0, taps)
    }

    @Test fun `a single row keeps the three bubble threshold`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = true, rows = 1) }
        // 单行阈值还是 120dp：推 130dp 过了。
        holdThenDragUp(130f)
        assertEquals(1, edits)
        assertNull(selected)
    }

    @Test fun `a single row below the threshold keeps the item under the anchor`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = true, rows = 1) }
        holdThenDragUp(100f)
        assertEquals(0, edits)
        assertEquals(single[1], selected)
    }

    @Test fun `without the edit action dragging up just commits`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = false, rows = 3) }
        // 没有编辑的键：推多远都只是往上选行。
        holdThenDragUp(200f)
        assertEquals(0, edits)
        assertEquals(accents[1], selected)
    }
}
