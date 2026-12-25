package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.InputGesturePrefs
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.copy
import com.kingzcheung.xime.ui.keyboard.toggleKeySlide
import com.kingzcheung.xime.ui.keyboard.withCornerMode
import com.kingzcheung.xime.ui.keyboard.withLegacyFromSlides
import com.kingzcheung.xime.ui.settings.CornerHintVisibilitySettings
import com.kingzcheung.xime.ui.settings.KeyGestureSettingsSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 用户 11-11：滑行占了字母键的上下滑。26 键字母滑行看角标方式：滑动类（滑动输入、滑动＋气泡）时上下滑仍归角标，两者共存，
 * 卡片不标临时；长按类（滑动＋长按、仅长按）时才临时按「仅长按」出角标，存着的方式不改，卡上标「你选的」「现在临时用」，
 * 关掉滑行自动回到原来的方式。键上显示角标的设置一直不动。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h1000dp-xhdpi")
class GlideLowerCornerSettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun glideWithSwipeCornersCoexistsAndLongPressCornersKeepTheStoredChoice() {
        AppFonts.initialize(rule.activity)
        SettingsPreferences.setSwipeUpHintsEnabled(rule.activity, true)
        SettingsPreferences.setSwipeDownHintsEnabled(rule.activity, true)
        val kb = com.kingzcheung.xime.ui.keyboard.SlideKeyboard.CHINESE_LETTERS
        val glide = KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = true)).let {
            it.copy(keySlides = it.keySlides.set(kb, setOf(com.kingzcheung.xime.ui.keyboard.KeySlide.CORNER,
                com.kingzcheung.xime.ui.keyboard.KeySlide.GLIDE))).withLegacyFromSlides() }
        glide.save(rule.activity)
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.requiredSize(400.dp, 2400.dp)) {
                    Column { KeyGestureSettingsSections(); CornerHintVisibilitySettings() }
                }
            }
        }
        rule.waitForIdle()
        // 滑动输入：26 键滑行与上下滑出角标共存，不临时改成「仅长按」，卡片不标临时。
        rule.onNodeWithTag("corner-mode-badge-chinese_letters:SWIPE").assertDoesNotExist()
        rule.onNodeWithTag("corner-mode-badge-chinese_letters:LONG_ONLY").assertDoesNotExist()
        rule.onNodeWithTag("corner-mode-temporary-note").assertDoesNotExist()
        rule.onNodeWithTag("corner-hints:both").assertIsSelected()
        assertEquals(com.kingzcheung.xime.ui.keyboard.CornerMode.SWIPE,
            KeyboardInputPreferences.read(rule.activity).cornerModes[kb])

        // 角标方式选长按类（滑动＋长按）：滑行接管上下滑，临时按「仅长按」出，存着的方式不改。
        rule.runOnIdle { KeyboardInputPreferences.read(rule.activity)
            .withCornerMode(kb, com.kingzcheung.xime.ui.keyboard.CornerMode.SWIPE_LONG).save(rule.activity) }
        rule.waitForIdle()
        rule.onNodeWithTag("corner-mode-badge-chinese_letters:SWIPE_LONG").assertTextEquals("你选的")
        rule.onNodeWithTag("corner-mode-badge-chinese_letters:LONG_ONLY").assertTextEquals("现在临时用")
        rule.onNodeWithTag("corner-mode-temporary-note").assertExists()

        rule.runOnIdle { KeyboardInputPreferences.read(rule.activity)
            .toggleKeySlide(kb, com.kingzcheung.xime.ui.keyboard.KeySlide.GLIDE, false).save(rule.activity) }
        rule.waitForIdle()
        rule.onNodeWithTag("corner-mode-badge-chinese_letters:LONG_ONLY").assertDoesNotExist()
        rule.onNodeWithTag("corner-mode-temporary-note").assertDoesNotExist()
        assertEquals(com.kingzcheung.xime.ui.keyboard.CornerMode.SWIPE_LONG,
            KeyboardInputPreferences.read(rule.activity).cornerModes[kb])
        rule.onNodeWithTag("corner-hints:both").assertIsSelected()
        assertTrue("存的开关没被改", SettingsPreferences.isSwipeDownHintsEnabled(rule.activity))
    }
}
