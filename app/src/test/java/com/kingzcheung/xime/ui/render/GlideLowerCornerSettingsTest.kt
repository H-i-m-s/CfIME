package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.GlidePrefs
import com.kingzcheung.xime.ui.keyboard.InputGesturePrefs
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import androidx.compose.foundation.layout.Column
import com.kingzcheung.xime.ui.settings.CornerHintVisibilitySettings
import com.kingzcheung.xime.ui.settings.InputExperiencePart
import com.kingzcheung.xime.ui.settings.InputExperienceSettings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 用户 11-11：滑行锁成「长按输入」后字母键下滑用来滑词。现在长按弹出上下两个角标（withGlideCornerMenu），
 * 设置页写清怎么选：长按卡不画「下滑出下角标」那一行，说明写「往右挪一格松手出下角标」，
 * 下方角标开关下不再注「不显示下角标」；「下方角标提示」存的值不动，关掉滑行全部恢复。
 * 12-04 起这些设置在「自定义按键」页（原来在「按键与手势」）。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h1000dp-xhdpi")
class GlideLowerCornerSettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val longPressCard = hasAnyAncestor(hasTestTag("corner-input:LONG_PRESS"))

    private fun count(text: String, substring: Boolean = false, inLongPressCard: Boolean = false) =
        rule.onAllNodes(if (inLongPressCard) longPressCard and hasText(text, substring) else hasText(text, substring), true)

    @Test fun glideEnablesSwipeCornersAndExplainsTwoCellWhenLongPressChosen() {
        AppFonts.initialize(rule.activity)
        SettingsPreferences.setSwipeUpHintsEnabled(rule.activity, true)
        SettingsPreferences.setSwipeDownHintsEnabled(rule.activity, true)
        // 开启滑行时，默认滑动输入角标可用且不被锁定
        KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = true), glide = GlidePrefs(glideTyping = true)).save(rule.activity)
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.requiredSize(400.dp, 1600.dp)) {
                    // 「自定义按键」页里的这两组（KeyEditorSettingsSections），卡片用默认示例键 a / @ / 1。
                    Column { InputExperienceSettings(setOf(InputExperiencePart.SYMBOLS), "怎么输入"); CornerHintVisibilitySettings() }
                }
            }
        }
        rule.waitForIdle()
        count("快速上下滑动输入角标，不影响滑词。", substring = true).assertCountEquals(1)
        count("角标改为长按输入", substring = true).assertCountEquals(0)
        rule.onNodeWithTag("settings-search-anchor:下方角标提示").assertIsOn()

        // 选长按输入时，说明两格长按选择
        rule.runOnIdle {
            KeyboardInputPreferences.read(rule.activity).let { next -> next.copy(gesture = next.gesture.copy(symbolInputMode = com.kingzcheung.xime.ui.keyboard.SymbolInputMode.LONG_PRESS)) }
                .save(rule.activity)
        }
        rule.waitForIdle()
        count("长按", inLongPressCard = true).assertCountEquals(1)
        count("@", inLongPressCard = true).assertCountEquals(2)
        count("↓下滑", inLongPressCard = true).assertCountEquals(0)
        count("1", inLongPressCard = true).assertCountEquals(0)
        // 26 键滑行不锁角标（11-24 解绑，见 InputGestureLocks）：选「长按输入」也不会多出一行「锁定：角标改为长按输入」，
        // 那一行只在九键滑行锁角标时才有。下面那条「角标改为长按输入」计数 0 就是钉这个。
        count("右移一格出下方的", substring = true).assertCountEquals(1)
        count("角标改为长按输入", substring = true).assertCountEquals(0)
        count("不显示下角标", substring = true).assertCountEquals(0)
        count("下角标不再显示", substring = true).assertCountEquals(0)

        // 关掉滑行
        rule.runOnIdle { KeyboardInputPreferences.read(rule.activity).let { next -> next.copy(glide = next.glide.copy(glideTyping = false)) }.save(rule.activity) }
        rule.waitForIdle()
        count("右移一格", substring = true).assertCountEquals(0)
        count("锁定：角标改为长按输入", substring = true).assertCountEquals(0)
        rule.onNodeWithTag("settings-search-anchor:下方角标提示").assertIsOn()
        assertTrue("存的开关没被改", SettingsPreferences.isSwipeDownHintsEnabled(rule.activity))
    }
}
