package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.speech.SpeechModelCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 第 4 批第 16、18 条的后端读写：
 * - 「锁屏与长时间后保持连续语音」读写 `stt_pill_resume_unlimited`，关掉时清掉待续听标记；
 * - 旧「整句定稿」偏好 `stt_whole_sentence` 仍可读写，调度器把 X-ASR 排作定稿模型时强制开着。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SpeechBatch4PreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs get() = SettingsPreferences.getPrefsPublic(context)

    @Before
    fun clearPrefs() {
        prefs.edit().clear().commit()
    }

    @Test
    fun `unlimited pill resume reads back and clears pending resume when turned off`() {
        assertFalse(SettingsPreferences.isSttPillResumeUnlimited(context))
        SettingsPreferences.setSttPillResume(context, true)
        SettingsPreferences.setSttPillResumeUnlimited(context, true)
        assertTrue(SettingsPreferences.isSttPillResumeUnlimited(context))
        SettingsPreferences.setSttPillResumePersistedArmed(context, true)
        SettingsPreferences.setSttPillResumeUnlimited(context, false)
        assertFalse(SettingsPreferences.isSttPillResumeUnlimited(context))
        assertFalse(SettingsPreferences.isSttPillResumePersistedArmed(context))
    }

    @Test
    fun `whole sentence preference reads back and X-ASR finalizer keeps it on`() {
        assertTrue(SettingsPreferences.isSttWholeSentence(context, SpeechModelCatalog.SENSEVOICE))
        SettingsPreferences.setSttWholeSentence(context, false)
        assertFalse(prefs.getBoolean(SettingsPreferences.KEY_STT_WHOLE_SENTENCE, true))
        assertFalse(SettingsPreferences.isSttWholeSentence(context, SpeechModelCatalog.SENSEVOICE))
        // X-ASR 只走整句定稿这条路，调度器选它做定稿模型时偏好关掉也照旧开着。
        assertTrue(SettingsPreferences.isSttWholeSentence(context, SpeechModelCatalog.XASR))
        SettingsPreferences.setSttWholeSentence(context, true)
        assertTrue(prefs.getBoolean(SettingsPreferences.KEY_STT_WHOLE_SENTENCE, false))
        assertTrue(SettingsPreferences.isSttWholeSentence(context, SpeechModelCatalog.SENSEVOICE))
    }
}
