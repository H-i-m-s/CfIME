package com.kingzcheung.xime.ui.render

import android.content.Context
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.settings.LayoutDisplaySettingsContent
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 候选栏两种用法（11-23 他：两套不能藏在「回弹」开关后面；11-24 定名「默认」「经典」）。
 * 「默认」= 上游 1.15.106；「经典」= 左边不放「‹」，上屏后联想词右边换成 ⊗。
 * 选经典不动「左右滑展开候选」（11-24 他：不锁），经典下不显示「候选栏取消按钮」，两张卡都显示「联想关闭键用叉号」。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CandidateRightKeySettingTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before @After fun reset() {
        SettingsPreferences.getPrefsPublic(context).edit()
            .remove(SettingsPreferences.KEY_CANDIDATE_SWIPE_EXPAND)
            .remove(SettingsPreferences.KEY_CANDIDATE_CLOSE_ON_RIGHT)
            .remove(SettingsPreferences.KEY_ASSOCIATION_CANCEL_CROSS)
            .remove(SettingsPreferences.KEY_SHOW_CANDIDATE_CANCEL_BUTTON).commit()
    }

    @Test fun choosingClassicKeepsSwipeAndSwapsTheCancelItem() {
        KeyboardThemes.initFromConfig(context)
        rule.setContent { XimeTheme(darkTheme = false, themeId = "soft_blue") {
            LayoutDisplaySettingsContent(onBack = {}, initialPage = "candidates") } }
        rule.waitForIdle()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("candidate-right-key:close"))
        rule.onNodeWithTag("candidate-right-key:expand").assertIsSelected()
        rule.onNodeWithTag("candidate-right-key:close").assertIsNotSelected()
        rule.onNodeWithText("候选栏取消按钮").assertExists()
        rule.onNodeWithText("联想关闭键用叉号").assertExists()

        rule.onNodeWithTag("candidate-right-key:close").performClick()
        rule.onNodeWithTag("candidate-right-key:close").assertIsSelected()
        assertEquals(true, SettingsPreferences.isCandidateClassicLayout(context))
        // 选经典不动左右滑（11-24 他：不锁）。
        assertEquals(false, SettingsPreferences.isCandidateSwipeExpand(context))
        // 经典左边没有「‹」，也就不给那个开关；叉号开关两张卡都在。
        rule.onNodeWithText("候选栏取消按钮").assertDoesNotExist()
        rule.onNodeWithText("联想关闭键用叉号").assertExists()

        // 选回「默认」：取消按钮那项回来，左右滑照旧没被动过。
        rule.onNodeWithTag("candidate-right-key:expand").performClick()
        rule.onNodeWithTag("candidate-right-key:expand").assertIsSelected()
        assertEquals(false, SettingsPreferences.isCandidateClassicLayout(context))
        assertEquals(false, SettingsPreferences.isCandidateSwipeExpand(context))
        rule.onNodeWithText("候选栏取消按钮").assertExists()
    }

    /** 自己开着左右滑再选经典：滑照旧开着；选回默认也还是开着。 */
    @Test fun swipeComesBackUntouched() {
        SettingsPreferences.setCandidateSwipeExpand(context, true)
        SettingsPreferences.setCandidateClassicLayout(context, true)
        assertEquals(true, SettingsPreferences.isCandidateSwipeExpand(context))
        SettingsPreferences.setCandidateClassicLayout(context, false)
        assertEquals(true, SettingsPreferences.isCandidateSwipeExpand(context))
        assertEquals(false, SettingsPreferences.isCandidateClassicLayout(context))
    }
}
