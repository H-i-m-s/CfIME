package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 注音（大千 41 键）角标覆盖：未覆盖保留 xime.yaml 预设，非空覆盖直接上屏并显示，
 * 显式空串关闭该方向；只作用于注音布局，编辑器值与键盘读取同一套合并结果。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ZhuyinSwipeSymbolsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        KeysConfigHelper.cornerVariant = CornerVariant.BOTH
        KeysConfigHelper.cornerFullWidth = true
        KeysConfigHelper.loadConfig(app)
    }

    @After
    fun resetSchema() {
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
    }

    @Test
    fun `dachen rows keys prefix and slots match`() {
        assertEquals("zhuyin_symbols_", ZhuyinSwipeSymbols.PREFIX)
        assertEquals(listOf(11, 10, 10, 10), ZhuyinSwipeSymbols.rows.map { it.size })
        assertEquals(41, ZhuyinSwipeSymbols.keys.size)
        assertEquals("ㄅ", ZhuyinSwipeSymbols.keys.first())
        assertEquals("ㄥ", ZhuyinSwipeSymbols.keys.last())
        assertTrue("ㄦ" in ZhuyinSwipeSymbols.keys)
        assertEquals(82, ZhuyinSwipeSymbols.slotIds.size)
        assertTrue("up.ㄅ" in ZhuyinSwipeSymbols.slotIds)
        assertTrue("down.ㄥ" in ZhuyinSwipeSymbols.slotIds)
    }

    @Test
    fun `apply keeps original when no override`() {
        val configured = KeyGestureConfig(
            tap = GestureDef(label = "ㄅ", value = "ㄅ", action = GestureAction.COMMIT),
            swipeUp = GestureDef(label = "1", value = "1", action = GestureAction.COMMIT),
            swipeDown = GestureDef(label = "ˊ", value = "ˊ", action = GestureAction.COMMIT),
        )
        assertSame(configured, ZhuyinSwipeSymbols.apply("ㄅ", configured, emptyMap()))
        assertSame(configured, ZhuyinSwipeSymbols.apply("ㄆ", configured, mapOf("up.ㄅ" to "★")))
        assertSame(configured, ZhuyinSwipeSymbols.apply("q", configured, mapOf("up.ㄅ" to "★")))
    }

    @Test
    fun `apply customizes each direction and explicit empty disables it`() {
        val configured = KeyGestureConfig(
            tap = GestureDef(label = "ㄅ", value = "ㄅ", action = GestureAction.COMMIT),
            swipeUp = GestureDef(label = "1", value = "1", action = GestureAction.COMMIT),
            swipeDown = GestureDef(label = "ˊ", value = "ˊ", action = GestureAction.COMMIT),
        )
        // 只覆盖上方：下方保持 xime.yaml 预设；首尾空白按输入值裁剪。
        val upOnly = ZhuyinSwipeSymbols.apply("ㄅ", configured, mapOf("up.ㄅ" to " ★ "))!!
        assertEquals(GestureDef(label = "★", value = "★", action = GestureAction.COMMIT, display = DisplayMode.BOTH), upOnly.swipeUp)
        assertEquals(configured.swipeDown, upOnly.swipeDown)
        assertEquals(configured.tap, upOnly.tap)

        // 下方空串：显式关闭该方向，上方仍按覆盖显示；未覆盖方向保留预设。
        val downOff = ZhuyinSwipeSymbols.apply("ㄅ", configured, mapOf("down.ㄅ" to ""))!!
        assertEquals(configured.swipeUp, downOff.swipeUp)
        assertEquals(GestureAction.NONE, downOff.swipeDown!!.action)
        assertEquals("", downOff.swipeDown!!.value)
        assertEquals("", downOff.swipeDown!!.label)

        // 原本没有该方向预设的键也可以单独加角标。
        val added = ZhuyinSwipeSymbols.apply("ㄤ", null, mapOf("down.ㄤ" to "？"))!!
        assertTrue(added.swipeUp == null)
        assertEquals(GestureDef(label = "？", value = "？", action = GestureAction.COMMIT, display = DisplayMode.BOTH), added.swipeDown)
    }

    @Test
    fun `editor values merge xime defaults and overrides and keyboard reads the same`() {
        val defaults = KeysConfigHelper.zhuyinSymbolEditorValues(app)
        assertEquals(82, defaults.size)
        assertEquals("1", defaults["up.ㄅ"])
        assertEquals("0", defaults["up.ㄢ"])
        assertEquals("-", defaults["up.ㄦ"])
        // Cf 的 xime.yaml 没有给这四颗键默认上滑角标，未覆盖时不显示。
        for (key in listOf("ㄤ", "ㄝ", "ㄡ", "ㄥ")) assertEquals(key, "", defaults["up.$key"])
        assertEquals("", defaults["down.ㄅ"])

        KeysConfigHelper.setActiveKeyboardSchema("cyime_zhuyin")
        val before = KeysConfigHelper.configVersion.value
        val overrides = mapOf("up.ㄅ" to "★", "down.ㄅ" to "↓", "up.ㄤ" to "：", "down.ㄤ" to "")
        ZhuyinSwipeSymbols.save(app, overrides)
        assertNotEquals(before, KeysConfigHelper.configVersion.value)

        val up = KeysConfigHelper.getKeyGesture("ㄅ", false)!!.swipeUp!!
        assertEquals("★", up.value)
        assertEquals("★", up.label)
        assertEquals(GestureAction.COMMIT, up.action)
        assertEquals(DisplayMode.BOTH, up.display)
        assertEquals("↓", KeysConfigHelper.getKeyGesture("ㄅ", false)!!.swipeDown!!.value)
        assertEquals("：", KeysConfigHelper.getKeyGesture("ㄤ", false)!!.swipeUp!!.value)
        assertEquals(GestureAction.NONE, KeysConfigHelper.getKeyGesture("ㄤ", false)!!.swipeDown!!.action)
        // 没改的键保持 xime.yaml 默认，ㄤ/ㄝ/ㄡ/ㄥ 不凭空出现角标。
        assertEquals("9", KeysConfigHelper.getKeyGesture("ㄞ", false)!!.swipeUp!!.value)
        assertEquals("-", KeysConfigHelper.getKeyGesture("ㄦ", false)!!.swipeUp!!.value)
        assertTrue(KeysConfigHelper.getKeyGesture("ㄝ", false)?.swipeUp == null)

        val merged = KeysConfigHelper.zhuyinSymbolEditorValues(app)
        assertEquals("★", merged["up.ㄅ"])
        assertEquals("↓", merged["down.ㄅ"])
        assertEquals("：", merged["up.ㄤ"])
        assertEquals("", merged["down.ㄤ"])
        assertEquals("9", merged["up.ㄞ"])
        assertEquals("", merged["up.ㄆ"])

        // 英文模式不套注音覆盖。
        assertTrue(KeysConfigHelper.getKeyGesture("ㄅ", true)?.swipeUp?.value != "★")

        // 其他布局不套注音覆盖。
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        assertEquals("1", KeysConfigHelper.getKeyGesture("q", false)!!.swipeUp!!.value)

        // 显式空串关闭方向后编辑器也为空；恢复全部回到 xime.yaml 默认。
        KeysConfigHelper.setActiveKeyboardSchema("cyime_zhuyin")
        ZhuyinSwipeSymbols.save(app, overrides + ("up.ㄅ" to ""))
        assertEquals(GestureAction.NONE, KeysConfigHelper.getKeyGesture("ㄅ", false)!!.swipeUp!!.action)
        assertEquals("", KeysConfigHelper.zhuyinSymbolEditorValues(app)["up.ㄅ"])
        ZhuyinSwipeSymbols.save(app, emptyMap())
        assertEquals("1", KeysConfigHelper.getKeyGesture("ㄅ", false)!!.swipeUp!!.value)
        assertEquals("1", KeysConfigHelper.zhuyinSymbolEditorValues(app)["up.ㄅ"])
        assertFalse(prefs.all.orEmpty().keys.any { it.startsWith(ZhuyinSwipeSymbols.PREFIX) })
    }
}
