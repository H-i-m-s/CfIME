package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 第 4 批第 19 条：
 * - 悬浮语音形态横屏、竖屏与设置页共用一个键，面板里切过设置页能看到；
 * - 备份恢复直接改写设置文件后，[FloatingVoicePadPreferences.notifyRestored] 让内存版本号前进、键盘与设置页重读。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class FloatingVoicePadPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs get() = SettingsPreferences.getPrefsPublic(context)
    private val legacyLandscapeKey = "floating_voice_pad_style_landscape"
    private val styleKey = "floating_voice_pad_style"

    @Before
    fun clearPrefs() {
        prefs.edit().clear().commit()
    }

    @Test
    fun `panel style switch and settings page read and write the same key`() {
        assertEquals(FloatingVoicePadStyle.BAR, FloatingVoicePadPreferences.read(context).style)
        // 面板里（横屏也一样）切换形态：只写一个键。
        FloatingVoicePadPreferences.setStyle(context, FloatingVoicePadStyle.ORB)
        assertEquals(FloatingVoicePadStyle.ORB, FloatingVoicePadPreferences.getStyle(context))
        assertEquals(FloatingVoicePadStyle.ORB, FloatingVoicePadPreferences.read(context).style)
        assertEquals("orb", prefs.getString(styleKey, null))
        // 设置页选回语音条：写到同一个键，面板读到的跟着变。
        FloatingVoicePadPreferences.update(context) { copy(style = FloatingVoicePadStyle.BAR) }
        assertEquals(FloatingVoicePadStyle.BAR, FloatingVoicePadPreferences.getStyle(context))
        assertEquals("bar", prefs.getString(styleKey, null))
    }

    @Test
    fun `legacy landscape override is ignored and cleared on save`() {
        prefs.edit().putString(styleKey, "bar").putString(legacyLandscapeKey, "orb").commit()
        // 旧版横屏单独存的形态不再生效：横竖屏都按公用键。
        assertEquals(FloatingVoicePadStyle.BAR, FloatingVoicePadPreferences.read(context).style)
        assertEquals(FloatingVoicePadStyle.BAR, FloatingVoicePadPreferences.getStyle(context))
        FloatingVoicePadPreferences.saveSync(context, FloatingVoicePadPreferences.read(context))
        assertFalse(prefs.contains(legacyLandscapeKey))
        // 面板里再切一次形态也不会留下横屏覆盖。
        prefs.edit().putString(legacyLandscapeKey, "orb").commit()
        FloatingVoicePadPreferences.setStyle(context, FloatingVoicePadStyle.ORB)
        assertFalse(prefs.contains(legacyLandscapeKey))
        assertEquals("orb", prefs.getString(styleKey, null))
    }

    @Test
    fun `notifyRestored bumps revision so keyboard and settings page reread`() {
        FloatingVoicePadPreferences.saveSync(context, FloatingVoicePadConfig(style = FloatingVoicePadStyle.BAR))
        val before = FloatingVoicePadPreferences.revision
        // 备份恢复直接改写 preferences，不走 save()。
        prefs.edit().putString(styleKey, "orb").putBoolean("floating_voice_orb_hide_outline", true).commit()
        FloatingVoicePadPreferences.notifyRestored()
        assertTrue(FloatingVoicePadPreferences.revision > before)
        val restored = FloatingVoicePadPreferences.read(context)
        assertEquals(FloatingVoicePadStyle.ORB, restored.style)
        assertTrue(restored.orbHideOutline)
    }

    @Test
    fun `backup reload refreshes floating voice pad from restored settings`() {
        FloatingVoicePadPreferences.saveSync(context, FloatingVoicePadConfig(style = FloatingVoicePadStyle.BAR))
        val before = FloatingVoicePadPreferences.revision
        prefs.edit().putString(styleKey, "orb").commit()
        BackupManager.reloadAfterRestore(context)
        assertTrue(FloatingVoicePadPreferences.revision > before)
        assertEquals(FloatingVoicePadStyle.ORB, FloatingVoicePadPreferences.getStyle(context))
        assertEquals(FloatingVoicePadStyle.ORB, FloatingVoicePadPreferences.read(context).style)
    }
}
