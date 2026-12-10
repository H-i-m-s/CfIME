package com.kingzcheung.xime

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.BuiltinLetterLayouts
import com.kingzcheung.xime.settings.CustomKeyboardLayout
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.InputLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 编辑器里「来源布局」那一项的可选值与当前值：四组（26 键那几套内置排列、14 键、17 键、其他自建布局）
 * 再加上「这套布局自己」，当前那一项一定落在里面标得出来。
 *
 * 只核这份排法，不核界面怎么画。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CustomLayoutSourceOptionsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun emptyStore() {
        File(app.filesDir, "custom-keyboard-layouts.json").writeText("[]")
        CustomKeyboardLayouts.load(app)
    }

    @Test
    fun theFourGroupsPlusSelfAreAllThere() {
        val options = layoutSourceOptions(emptyList(), editingId = null, current = "")
        val ids = options.map { it.first }
        // 二十六键那几套内置排列，QWERTY 打头。
        assertEquals(InputLayout.QWERTY.id, ids.first())
        assertTrue(BuiltinLetterLayouts.ids.all { it in ids })
        assertTrue(InputLayout.MERGED14.id in ids)
        assertTrue(InputLayout.MERGED17.id in ids)
        // 最后是「这套布局自己」：空串就是自己当基础，存着的值是空串时标出来的就是它。
        assertEquals("", ids.last())
        assertEquals("这套布局自己", options.last().second)
        // 没有重复的可选值，否则当前那一项会标出两处。
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun otherCustomLayoutsAreListedButTheOneBeingEditedIsNot() {
        val edited = CustomKeyboardLayout.fresh()
        val other = CustomKeyboardLayout.fresh()
        val options = layoutSourceOptions(listOf(edited, other), editingId = edited.id, current = other.id)
        val ids = options.map { it.first }
        assertTrue(other.id in ids)
        assertFalse(edited.id in ids)
    }

    /** 存着的值不在这几项里（从九键新建的布局，来源记的是九键）：把它自己也列进去，当前那一项才标得出来。 */
    @Test
    fun aStoredValueOutsideTheListIsStillShown() {
        val options = layoutSourceOptions(emptyList(), editingId = null, current = InputLayout.T9.id)
        assertEquals(listOf(InputLayout.T9.id to "九键"), options.filter { it.first == InputLayout.T9.id })
        assertEquals(InputLayout.T9.id, options.first { it.first == InputLayout.T9.id }.first)
    }
}
