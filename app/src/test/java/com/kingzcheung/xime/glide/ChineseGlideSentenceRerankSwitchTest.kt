package com.kingzcheung.xime.glide

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 「滑行整句重排」这一个开关：默认开、关得掉、改了键盘当场重读。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChineseGlideSentenceRerankSwitchTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun onByDefault() {
        assertTrue(KeyboardInputPreferences.read(app).chineseGlideSentenceRerank)
    }

    @Test fun turningItOffReachesTheKeyboard() {
        val key = KeyboardInputPreferences.CHINESE_GLIDE_SENTENCE_RERANK_KEY
        SettingsPreferences.getPrefsPublic(app).edit().putBoolean(key, false).commit()
        assertFalse(KeyboardInputPreferences.read(app).chineseGlideSentenceRerank)
        SettingsPreferences.getPrefsPublic(app).edit().putBoolean(key, true).commit()
        assertTrue(KeyboardInputPreferences.read(app).chineseGlideSentenceRerank)
    }

    @Test fun theKeyboardReloadsWhenItChanges() {
        // 不在刷新名单里的话，设置页关掉这一项要等输入法重启才生效。
        assertTrue(KeyboardInputPreferences.CHINESE_GLIDE_SENTENCE_RERANK_KEY in KeyboardInputPreferences.watchedKeys)
    }
}
