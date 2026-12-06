package com.kingzcheung.xime.ui.render

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.CandidateBar
import com.kingzcheung.xime.ui.keyboard.CandidateBarCallbacks
import com.kingzcheung.xime.ui.keyboard.CandidateBarState
import com.kingzcheung.xime.ui.keyboard.CandidateBarVisuals
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * 候选栏两种用法（11-24 他定）：「默认」= 上游 1.15.106（左「‹」取消、右 ▾/▴），
 * 「经典」= 左边不放「‹」，打字时候选词右边照旧 ▾/▴，只有上屏完的联想词换成 ⊗
 * （点一下只关掉联想、键盘留着，同一格接着是收起键盘）。
 * 「经典」存成 candidate_close_on_right，和「左右滑展开候选」互不影响（不再锁滑）。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class CandidateCloseRightTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val visuals = CandidateBarVisuals(Color.White, Color.Black, Color.Gray)
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(context)

    @After fun reset() {
        prefs.edit().remove(SettingsPreferences.KEY_CANDIDATE_SWIPE_EXPAND)
            .remove(SettingsPreferences.KEY_CANDIDATE_CLOSE_ON_RIGHT)
            .remove(SettingsPreferences.KEY_ASSOCIATION_CANCEL_CROSS)
            .remove(SettingsPreferences.KEY_CANDIDATE_CLOSE_CLEARS_CANDIDATES)
            .remove(SettingsPreferences.KEY_SHOW_CANDIDATE_CANCEL_BUTTON).commit()
    }

    private val typing = CandidateBarState.ChineseCandidates(listOf("这样就很好", "这样就"), inputText = "zheyangjiuhenhao", hasMore = true)
    private val association = CandidateBarState.AssociationOnly(listOf("，", "啊", "了"), hasMore = true)

    /** 经典：打字时右边是 ▾，左边没有「‹」；上屏出联想后同一处换成 ⊗，点一下只关联想，空闲后同一处是收起键盘。 */
    @Test fun classicTurnsTheRightCellIntoCrossOnlyForPredictions() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setAssociationCancelCross(context, true)
        val state = mutableStateOf<CandidateBarState>(typing)
        var clears = 0
        var hides = 0
        var cancels = 0
        rule.setContent {
            CandidateBar(state = state.value, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = { state.value = association },
                    onCancelInput = { cancels++ },
                    onShowMoreCandidates = {}, onClearAssociation = { clears++; state.value = CandidateBarState.Idle },
                    onHideKeyboard = { hides++ }),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        // 打字：右边照旧 ▾ 展开，左边没有取消键。
        rule.onNodeWithTag("candidate-expansion").assertExists()
        rule.onNodeWithTag("association-close-right").assertDoesNotExist()
        rule.onNodeWithContentDescription("取消输入", useUnmergedTree = true).assertDoesNotExist()
        // 上屏出联想：同一格换成 ⊗，展开箭头让位。
        rule.onNodeWithTag("bar-candidate:0", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("association-close-right").assertExistsWithDescription("关闭联想")
        rule.onNodeWithTag("candidate-expansion").assertDoesNotExist()
        val crossX = centerX("association-close-right")
        rule.onNodeWithTag("association-close-right").performClick()
        rule.runOnIdle { assertEquals(1, clears); assertEquals(0, cancels); assertEquals(0, hides) }
        // 回到空闲：同一处是收起键盘。
        val idleX = centerX("toolbar-hide")
        rule.onNodeWithTag("toolbar-hide").performClick()
        rule.runOnIdle { assertEquals(1, hides) }
        val dp = rule.density.density
        assertTrue("联想 $crossX / 空闲 $idleX 的键应在同一处", abs(crossX - idleX) < 4f * dp)
    }

    /** 经典不看「关联想用 ⊗」：那个只管左边；经典下联想时右边照样是关闭键（12-06 他：这一格归新开关管）。 */
    @Test fun classicIgnoresTheAssociationCrossSwitch() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setAssociationCancelCross(context, false)
        rule.setContent {
            CandidateBar(state = association, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("association-close-right").assertExists()
        rule.onNodeWithTag("candidate-expansion").assertDoesNotExist()
    }

    /** 新开关打开：打字时右端就是 ×，按下去取消输入（清掉编码和候选），不是展开。 */
    @Test fun classicCloseClearsCandidatesWhileTyping() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setClassicCloseClearsCandidates(context, true)
        var cancels = 0
        var clears = 0
        rule.setContent {
            CandidateBar(state = typing, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = { cancels++ },
                    onShowMoreCandidates = {}, onClearAssociation = { clears++ }, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("candidate-close-right").assertExistsWithDescription("取消输入")
        rule.onNodeWithTag("candidate-expansion").assertDoesNotExist()
        rule.onNodeWithTag("candidate-close-right").performClick()
        rule.runOnIdle { assertEquals(1, cancels); assertEquals(0, clears) }
    }

    /**
     * 新开关打开：只剩联想时同一个键说的是「关闭联想」，按下去走取消输入；
     * 键盘那边在纯联想态会转成只关掉联想，和上游「关闭键放右边」一致。
     */
    @Test fun classicCloseClearsCandidatesOnPredictionGoesThroughCancel() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setClassicCloseClearsCandidates(context, true)
        var cancels = 0
        var clears = 0
        rule.setContent {
            CandidateBar(state = association, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = { cancels++ },
                    onShowMoreCandidates = {}, onClearAssociation = { clears++ }, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("candidate-close-right").assertExistsWithDescription("关闭联想")
        rule.onNodeWithTag("candidate-close-right").performClick()
        rule.runOnIdle { assertEquals(1, cancels); assertEquals(0, clears) }
    }

    /** 新开关关着（默认）：打字时右端还是 ▾，不出现 ×。 */
    @Test fun classicCloseClearsCandidatesOffKeepsTheArrow() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        rule.setContent {
            CandidateBar(state = typing, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("candidate-expansion").assertExists()
        rule.onNodeWithTag("candidate-close-right").assertDoesNotExist()
    }

    /** 默认布局不受新开关影响：左边照旧「‹」，右边照旧 ▾。 */

    /** 经典不看「候选栏取消按钮」：那个开关只管「默认」时左边的「‹」，经典下设置里也不显示它。 */
    @Test fun classicIgnoresTheCancelSwitch() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setShowCandidateCancelButton(context, true)
        rule.setContent {
            CandidateBar(state = typing, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithContentDescription("取消输入", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("candidate-expansion").assertExists()
    }

    /** 默认：左边照旧「‹」，右边照旧 ▾，联想态最右不放 ⊗。 */    @Test fun defaultKeepsTheLeftCancelAndTheRightArrow() {
        SettingsPreferences.setAssociationCancelCross(context, true)
        rule.setContent {
            CandidateBar(state = association, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("association-cancel-cross").assertExists()
        rule.onNodeWithTag("candidate-expansion").assertExists()
        rule.onNodeWithTag("association-close-right").assertDoesNotExist()
    }

    /** 「经典」和「左右滑展开候选」互不影响：选经典不改左右滑。 */
    @Test fun classicDoesNotTouchTheSwipeSwitch() {
        SettingsPreferences.setCandidateSwipeExpand(context, false)
        SettingsPreferences.setCandidateClassicLayout(context, true)
        assertEquals(false, SettingsPreferences.isCandidateSwipeExpand(context))
        SettingsPreferences.setCandidateSwipeExpand(context, true)
        assertEquals(true, SettingsPreferences.isCandidateClassicLayout(context))
    }

    private fun centerX(tag: String): Float = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center.x

    /** 右边这一格存在，读屏说的是 [label]。 */
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsWithDescription(label: String) {
        assertExists()
        rule.onNodeWithContentDescription(label, useUnmergedTree = true).assertExists()
    }
}
