package com.kingzcheung.xime.ui.keyboard

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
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
 * 长按气泡里的「编辑」（真机 11-24 改成纵向触发）：气泡出来以后，手指从按下点往上推
 * [KEY_LONG_PRESS_EDIT_DRAG_DP] 以上就立刻打开这一键的编辑面板，这一次手势什么都不上屏；
 * 推不到阈值松手照旧提交当前高亮的那一项；没有编辑动作的键往上推也一样只是提交。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class LongPressEditDragTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val items = listOf("u", "U", "ū", "ú", "ǔ", "ù", "û", "ü")
    private var selected: String? = null
    private var edits = 0
    private var taps = 0

    @Composable
    private fun key(edit: Boolean) {
        Box(Modifier.requiredSize(360.dp, 240.dp).testTag("key").pointerInput(edit) {
            detectExclusiveKeyGestures(currentActions = {
                KeyGestureActions(
                    text = "u",
                    onTap = { taps++ },
                    onPress = {},
                    onRelease = {},
                    onPreview = {},
                    longPressItems = items,
                    longPressDrawableIds = emptyList(),
                    onLongPressSelect = { selected = it },
                    onLongPressEdit = if (edit) ({ edits++ }) else null,
                    // 八项按这个键宽均分，手指在哪一格就选哪一格（和气泡画的一致）。
                    longPressMenuCells = { count, _ -> LongPressMenuCells(0f, size.width.toFloat(), size.width.toFloat() / count) },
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

    @Test fun `dragging up past the threshold opens the editor once and commits nothing`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = true) }
        // 阈值 56dp：推 80dp 算过了。
        holdThenDragUp(80f)
        assertEquals(1, edits)
        assertNull("往上推打开了面板就不该再上屏候选", selected)
        assertEquals("也不算点按", 0, taps)
    }

    @Test fun `releasing before the threshold still commits the highlighted item`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = true) }
        // 推 20dp，不到 56dp：还是选候选。
        holdThenDragUp(20f)
        assertEquals(0, edits)
        // 手指停在键中间：八格里第 5 格。
        assertEquals(items[4], selected)
        assertEquals(0, taps)
    }

    @Test fun `without the edit action dragging up just commits`() {
        selected = null; edits = 0; taps = 0
        rule.setContent { key(edit = false) }
        holdThenDragUp(80f)
        assertEquals(0, edits)
        assertEquals(items[4], selected)
    }
}
