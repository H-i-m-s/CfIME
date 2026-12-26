package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.service.AuxCodeController
import com.kingzcheung.xime.service.FeedbackManager
import com.kingzcheung.xime.settings.core.SettingStore
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 第 5 单：界面层默认值与直写的收口不改变线上行为。
 * 干净存储（主设置文件与核心元数据文件都清空）下检查默认值，再检查新封装的 setter/getter 读写回环。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsDefaultGovernanceBehaviorTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var valuePrefs: SharedPreferences
    private lateinit var metaPrefs: SharedPreferences

    @Before fun setUp() {
        valuePrefs = app.getSharedPreferences(SettingStore.VALUE_PREFS_NAME, Context.MODE_PRIVATE)
        metaPrefs = app.getSharedPreferences(SettingStore.META_PREFS_NAME, Context.MODE_PRIVATE)
        valuePrefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
    }

    @After fun tearDown() {
        // 同进程其他 Robolectric 测试共用主设置文件：清掉本类写入的值与显式记录。
        valuePrefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
    }

    @Test fun leaveEnglishOnOpenDefaultsAndSetterRoundTrip() {
        assertFalse("干净存储下默认关", LeaveEnglishOnOpen.enabled(app))
        assertFalse("只读不写键", valuePrefs.contains(LeaveEnglishOnOpen.PREF_KEY))

        LeaveEnglishOnOpen.setEnabled(app, true)
        assertTrue(valuePrefs.getBoolean(LeaveEnglishOnOpen.PREF_KEY, false))
        assertTrue(LeaveEnglishOnOpen.enabled(app))

        LeaveEnglishOnOpen.setEnabled(app, false)
        assertFalse(LeaveEnglishOnOpen.enabled(app))
    }

    @Test fun soundCapturableDefaultAndConstant() {
        assertEquals(FeedbackManager.DEFAULT_SOUND_CAPTURABLE, FeedbackManager.soundCapturable(app))
        assertFalse(FeedbackManager.soundCapturable(app))

        SettingsPreferences.getPrefsPublic(app)
            .edit().putBoolean(FeedbackManager.KEY_SOUND_CAPTURABLE, true).commit()
        assertTrue(FeedbackManager.soundCapturable(app))
    }

    @Test fun auxCodeExplicitSettersWriteExpectedKeys() {
        val prefs = SettingsPreferences.getPrefsPublic(app)
        val keys = listOf(
            AuxCodeController.STROKE_KEY,
            AuxCodeController.TONE_KEY,
            AuxCodeController.AUTO_KEY,
            AuxCodeController.FULL_PINYIN_AUTO_KEY,
            AuxCodeController.UPPERCASE_KEY,
            AuxCodeController.TONE_DIGITS_KEY,
            AuxCodeController.SEMICOLON_KEY,
            AuxCodeController.CHIP_KEY,
        )
        assertTrue("干净存储下这 8 个辅助码键都不存在", keys.none { prefs.contains(it) })
        assertFalse(AuxCodeController.toneDigitsEnabled(prefs))
        assertFalse(AuxCodeController.fullPinyinAutoEnabled(prefs))
        assertFalse(AuxCodeController.uppercaseEnabled(prefs))
        assertFalse(AuxCodeController.chipEnabled(prefs))

        AuxCodeController.setStrokeEnabled(app, true)
        AuxCodeController.setToneEnabled(app, true)
        AuxCodeController.setAutoEnabled(app, true)
        AuxCodeController.setFullPinyinAutoEnabled(app, true)
        AuxCodeController.setUppercaseEnabled(app, true)
        AuxCodeController.setToneDigitsEnabled(app, true)
        AuxCodeController.setSemicolonEnabled(app, true)
        AuxCodeController.setChipEnabled(app, true)

        for (key in keys) assertTrue("setter 没写到 $key", prefs.getBoolean(key, false))
        assertTrue(AuxCodeController.toneDigitsEnabled(prefs))
        assertTrue(AuxCodeController.fullPinyinAutoEnabled(prefs))
        assertTrue(AuxCodeController.uppercaseEnabled(prefs))
        assertTrue(AuxCodeController.chipEnabled(prefs))
        // 写入后 contains 为真，直接走已存值，不落到「已选形码表默认开」的分支。
        assertTrue(AuxCodeController.strokeEnabled(prefs))
        assertTrue(AuxCodeController.toneEnabled(prefs))
        assertTrue(AuxCodeController.directEnabled(prefs))
        assertTrue(AuxCodeController.semicolonEnabled(prefs))
    }

    @Test fun newDefaultConstantsMatchCleanKeyboardSnapshot() {
        val snapshot = KeyboardInputPreferences.read(app)
        assertEquals(KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_ACTIONS, snapshot.bottomLiftActions)
        assertEquals(KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_COMPACT_BOTTOM_ROW, snapshot.bottomLiftCompactBottomRow)
        assertEquals(SettingsPreferences.DEFAULT_HANDWRITING_WUBI_HINTS, snapshot.handwritingWubiHints)
        assertTrue(snapshot.bottomLiftActions)
        assertFalse(snapshot.bottomLiftCompactBottomRow)
        assertFalse(snapshot.handwritingWubiHints)
    }

    @Test fun catalogResetReturnsExplicitUserValueToCurrentDefault() {
        val store = SettingStore.create(app)
        // 一个默认开、一个默认关，覆盖两种极性。
        for (key in listOf("rounded_keyboard_top", "enter_sends")) {
            val spec = SettingCatalog.booleanSpecs.first { it.key == key }
            val default = SettingCatalog.resolveBoolean(key, app)

            store.setByUser(spec, !default)
            assertTrue("设了反值应记为显式覆盖：$key", SettingCatalog.isExplicit(app, key))
            assertEquals(!default, SettingCatalog.resolveBoolean(key, app))

            SettingCatalog.reset(app, key)
            assertFalse("恢复默认应删掉存储键：$key", valuePrefs.contains(key))
            assertFalse("恢复默认应清掉显式记录：$key", SettingCatalog.isExplicit(app, key))
            assertEquals("恢复默认后回到当前默认值：$key", default, SettingCatalog.resolveBoolean(key, app))
        }
    }
}
