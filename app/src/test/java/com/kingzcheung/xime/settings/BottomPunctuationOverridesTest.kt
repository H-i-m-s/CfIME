package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 底排标点覆盖：中文/英文/日语三个作用域独立存储；null 删键回默认、空串是显式关闭；
 * 保存后重载配置（访问器拿到新快照、配置版本变化让键盘重画）；按键备份白名单包含这些键并往返恢复。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BottomPunctuationOverridesTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        KeysConfigHelper.loadConfig(app)
    }

    @Test
    fun `scopes are stored independently and keep null versus empty semantics`() {
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.ZH,
            mapOf("tap.comma" to "、", "up.comma" to "", "down.period" to "；"),
        )
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.EN,
            mapOf("tap.comma" to ";", "up.period" to "", "down.comma" to ""),
        )
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.JA,
            mapOf("tap.period" to "．"),
        )

        assertEquals(
            mapOf("tap.comma" to "、", "up.comma" to "", "down.period" to "；"),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH),
        )
        assertEquals(
            mapOf("tap.comma" to ";", "up.period" to "", "down.comma" to ""),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.EN),
        )
        assertEquals(
            mapOf("tap.period" to "．"),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.JA),
        )
        assertEquals(
            mapOf("tap.comma" to ";", "up.period" to "", "down.comma" to ""),
            QwertySwipeSymbols.loadBottomPunctuation(app, english = true),
        )
        assertTrue(prefs.contains("qwerty_bottom_punct_zh_up.comma"))
        assertEquals("", prefs.getString("qwerty_bottom_punct_zh_up.comma", null))

        // null 删键（回到默认），没写的槽位也没被碰。
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.ZH,
            mapOf("tap.comma" to "、"),
        )
        assertFalse(prefs.contains("qwerty_bottom_punct_zh_up.comma"))
        assertFalse(prefs.contains("qwerty_bottom_punct_zh_down.period"))
        assertEquals("、", prefs.getString("qwerty_bottom_punct_zh_tap.comma", null))
        // 其他作用域不受影响。
        assertTrue(prefs.contains("qwerty_bottom_punct_en_down.comma"))
        assertEquals("", prefs.getString("qwerty_bottom_punct_en_down.comma", null))
    }

    @Test
    fun `accessor exposes three slots per scope and saving reloads config`() {
        KeysConfigHelper.loadConfig(app)
        assertEquals(Triple(null, null, null), KeysConfigHelper.bottomPunctuationValues("comma", english = false))
        val before = KeysConfigHelper.configVersion.value
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.ZH,
            mapOf("tap.comma" to "，", "up.comma" to "", "down.comma" to "xy"),
        )
        assertTrue("保存后配置版本必须变化，键盘与预览才会重画", KeysConfigHelper.configVersion.value != before)
        assertEquals(Triple("，", "", "xy"), KeysConfigHelper.bottomPunctuationValues("comma", english = false))
        assertEquals(Triple(null, null, null), KeysConfigHelper.bottomPunctuationValues("period", english = false))
        // 英文/日语作用域互不串台。
        assertNull(KeysConfigHelper.bottomPunctuationValues("comma", english = true).first)
        assertNull(KeysConfigHelper.bottomPunctuationValues("comma", english = false, japanese = true).first)
    }

    @Test
    fun `key settings backup includes bottom punctuation keys and round trips them`() {
        for (scope in QwertySwipeSymbols.BottomPunctuationScope.entries) {
            for (key in QwertySwipeSymbols.bottomPunctuationKeys) {
                for (direction in listOf("tap", "up", "down")) {
                    val prefKey = QwertySwipeSymbols.bottomPunctuationPrefKey(scope, "$direction.$key")
                    assertEquals("$prefKey 应是字符串类型", "s", KeySettingsBackup.typeOf(prefKey))
                    assertTrue(prefKey, KeySettingsBackup.owns(prefKey))
                }
            }
        }
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.ZH,
            mapOf("tap.comma" to "、", "up.period" to "", "down.comma" to "；"),
        )
        QwertySwipeSymbols.saveBottomPunctuation(
            app, QwertySwipeSymbols.BottomPunctuationScope.JA,
            mapOf("tap.period" to "．"),
        )
        val exported = KeySettingsBackup.encode(app)
        val decoded = KeySettingsBackup.decode(exported)

        QwertySwipeSymbols.saveBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH, emptyMap())
        QwertySwipeSymbols.saveBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.JA, emptyMap())
        assertTrue(QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH).isEmpty())
        assertTrue(QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.JA).isEmpty())

        KeySettingsBackup.apply(app, decoded)
        assertEquals(
            mapOf("tap.comma" to "、", "up.period" to "", "down.comma" to "；"),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH),
        )
        assertEquals(
            mapOf("tap.period" to "．"),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.JA),
        )
    }
}
