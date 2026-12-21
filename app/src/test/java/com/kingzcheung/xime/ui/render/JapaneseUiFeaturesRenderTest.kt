package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.AppearancePrefs
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.HandwritingKeyboardLayout
import com.kingzcheung.xime.ui.keyboard.JapaneseFiftyTonePanel
import com.kingzcheung.xime.ui.keyboard.JapaneseKanaKeyboardLayout
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LanguageOutputPrefs
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.settings.JapaneseInputSettingsContent
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h860dp-xhdpi")
class JapaneseUiFeaturesRenderTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        KeysConfigHelper.loadConfig(app)
        KeyboardThemes.reload(app)
        AppFonts.initialize(app)
    }

    @Test fun fiftyTonePanelCommitsDirectHiraganaAndKatakana() {
        val committed = mutableListOf<String>()
        var katakana by mutableStateOf(false)
        var backToHw = false
        rule.setContent {
            MaterialTheme {
                JapaneseFiftyTonePanel(
                    katakana = katakana,
                    onToggleKatakana = { katakana = !katakana },
                    onSwitchToHandwriting = { backToHw = true },
                    onCommitKana = { committed += it },
                    keyBackgroundColor = Color.White,
                    keyTextColor = Color.Black,
                    specialKeyBackgroundColor = Color.LightGray,
                    specialKeyTextColor = Color.Black,
                    modifier = Modifier.requiredSize(360.dp, 220.dp),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("fifty-tone-key:あ").performClick()
        rule.onNodeWithTag("fifty-tone-kana-script-toggle").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("fifty-tone-key:ア").performClick()
        rule.onNodeWithTag("fifty-tone-tab-handwriting").performClick()
        assertEquals(listOf("あ", "ア"), committed)
        assertTrue(backToHw)
    }

    @Test fun japaneseHandwritingSwitchesToFiftyToneAndBack() {
        val committed = mutableListOf<String>()
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardInputPreferences provides
                KeyboardInputPreferences(appearance = AppearancePrefs(frostedGlass = FrostedGlassConfig.defaults(false, enabled = false)))) {
                MaterialTheme {
                    HandwritingKeyboardLayout(
                        language = InputLanguage.JAPANESE,
                        bottomPaddingDp = 0,
                        onKeyPress = { committed += it },
                        modifier = Modifier.requiredSize(400.dp, 260.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("handwriting-ja-fifty-tone-toggle").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("japanese-fifty-tone-panel").assertExists()
        rule.onNodeWithTag("fifty-tone-key:か").performClick()
        assertTrue("か" in committed)
        rule.onNodeWithTag("fifty-tone-tab-handwriting").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("handwriting-canvas").assertExists()
    }

    /** 手写里的五十音面板片假名偏好跟键盘偏好快照走：设置页改了，开着五十音面板的键盘立即换成片假名。 */
    @Test fun japaneseFiftyToneFollowsKatakanaPreferenceWhileOpen() {
        val prefs = mutableStateOf(KeyboardInputPreferences(appearance = AppearancePrefs(
            frostedGlass = FrostedGlassConfig.defaults(false, enabled = false))))
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardInputPreferences provides prefs.value) {
                MaterialTheme {
                    HandwritingKeyboardLayout(
                        language = InputLanguage.JAPANESE,
                        bottomPaddingDp = 0,
                        onKeyPress = {},
                        modifier = Modifier.requiredSize(400.dp, 260.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("handwriting-ja-fifty-tone-toggle").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("fifty-tone-key:あ").assertExists()
        rule.runOnIdle { prefs.value = prefs.value.copy(language = prefs.value.language.copy(japaneseDirectKanaKatakana = true)) }
        rule.waitForIdle()
        rule.onNodeWithTag("fifty-tone-key:ア").assertExists()
    }

    @Test fun japaneseInputSettingsPageTogglesPreferencesCleanly() {
        SettingsPreferences.setJapaneseDirectKanaEnabled(app, false)
        SettingsPreferences.setJapaneseHandwritingKeepInkEnabled(app, false)
        rule.setContent {
            MaterialTheme {
                JapaneseInputSettingsContent(onBack = {})
            }
        }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("假名输入直出", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("日语手写笔顺容错识别", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("日语手写单字查字模式", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertFalse(SettingsPreferences.isJapaneseDirectKanaEnabled(app))
    }

    /** 假名直出开关在设置页改了，正在显示的假名键盘读键盘偏好快照立刻换版面，不用重建键盘。 */
    @Test fun japaneseKanaKeyboardFollowsDirectKanaPreference() {
        val prefs = mutableStateOf(KeyboardInputPreferences())
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardInputPreferences provides prefs.value) {
                MaterialTheme {
                    JapaneseKanaKeyboardLayout(
                        onKanaAction = {}, onKeyPress = {},
                        keyBackgroundColor = Color.White, keyTextColor = Color.Black,
                        specialKeyBackgroundColor = Color.LightGray,
                        modifier = Modifier.requiredSize(360.dp, 240.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        // 关着直出：底排中间靠右是标点键。
        rule.onNodeWithTag("kana-punctuation").assertExists()
        rule.runOnIdle { prefs.value = KeyboardInputPreferences(language = LanguageOutputPrefs(japaneseDirectKana = true)) }
        rule.waitForIdle()
        // 开了直出：那一格换成「小゛゜」浊音键。
        rule.onNodeWithTag("kana-modifier").assertExists()
        rule.onNodeWithTag("kana-punctuation").assertDoesNotExist()
    }
}
