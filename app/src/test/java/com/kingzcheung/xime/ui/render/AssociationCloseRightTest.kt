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
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.MainType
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
 * 「经典」布局里联想态的关闭键（11-23 他写的功能，11-24 挪进经典卡）：上屏出联想后最右那一格从 ▾ 换成 ⊗，
 * 点一下只关掉联想，键盘留着；关掉后同一格是收起键盘，再点一下才收。12-06 起这一格归「经典」卡里的新开关管，
 * 不看「联想关闭键用叉号」（那个只管左边）：关着就只关联想、打字时照旧 ▾；打开就是 × 连编码和候选一起清。
 * 手写候选、英文联想一起换；滑行预览和展开页不动。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class AssociationCloseRightTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val visuals = CandidateBarVisuals(Color.White, Color.Black, Color.Gray)
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(context)

    @After fun reset() {
        prefs.edit().remove(SettingsPreferences.KEY_SHOW_CANDIDATE_CANCEL_BUTTON)
            .remove(SettingsPreferences.KEY_ASSOCIATION_CANCEL_CROSS)
            .remove(SettingsPreferences.KEY_CANDIDATE_CLOSE_CLEARS_CANDIDATES)
            .remove(SettingsPreferences.KEY_CANDIDATE_SWIPE_EXPAND)
            .remove(SettingsPreferences.KEY_CANDIDATE_CLOSE_ON_RIGHT).commit()
    }

    private val typing = CandidateBarState.ChineseCandidates(listOf("这样就很好", "这样就"), inputText = "zheyangjiuhenhao", hasMore = true)
    private val association = CandidateBarState.AssociationOnly(listOf("，", "啊", "了"), hasMore = true)

    /** 经典 + 叉号开着：上屏后的联想最右是 ⊗，点一下关联想，同一格再点才收起键盘。 */
    @Test fun classicWithCrossClosesThePredictionAtTheRightEdge() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setAssociationCancelCross(context, true)
        val state = mutableStateOf<CandidateBarState>(association)
        var clears = 0
        var hides = 0
        var opens = 0
        rule.setContent {
            CandidateBar(state = state.value, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = { opens++ }, onClearAssociation = { clears++; state.value = CandidateBarState.Idle },
                    onHideKeyboard = { hides++ }),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("association-close-right").assertExists()
        rule.onNodeWithContentDescription("关闭联想", useUnmergedTree = true).assertExists()
        // 右侧不再放 ▾：联想态的展开入口就是这一格换掉了。
        rule.onNodeWithTag("candidate-expansion").assertDoesNotExist()
        val closeX = centerX("association-close-right")
        rule.onNodeWithTag("association-close-right").performClick()
        rule.runOnIdle { assertEquals(1, clears); assertEquals(0, hides); assertEquals(0, opens) }
        // 回到空闲：同一处是收起键盘。
        rule.onNodeWithTag("toolbar-hide").assertExists()
        val idleX = centerX("toolbar-hide")
        rule.onNodeWithTag("toolbar-hide").performClick()
        rule.runOnIdle { assertEquals(1, hides) }
        val dp = rule.density.density
        assertTrue("联想 $closeX 和空闲 $idleX 的关闭键应在同一处", abs(closeX - idleX) < 4f * dp)
    }

    /** 经典不看「联想关闭键用叉号」：那个开关只管左边（12-06 他：经典右端那一格归新开关管）。 */
    @Test fun classicCrossOffStillClosesThePrediction() {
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

    /** 经典下打字的候选词：最右照旧是 ▾，不跟着换。 */
    @Test fun classicTypingKeepsTheExpandArrow() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setAssociationCancelCross(context, true)
        rule.setContent {
            CandidateBar(state = typing, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("candidate-expansion").assertExists()
        rule.onNodeWithTag("association-close-right").assertDoesNotExist()
    }

    /** 默认布局：左边 ⊗、右边 ▾，最右不放关闭键（11-24 他定：这套行为只在经典下）。 */
    @Test fun defaultKeepsTheLeftCrossAndTheRightArrow() {
        SettingsPreferences.setShowCandidateCancelButton(context, true)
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

    /** 手写候选也是纯联想态，经典下一起换成 ⊗。 */
    @Test fun handwritingCandidatesAlsoGetTheCloseCross() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setAssociationCancelCross(context, true)
        rule.setContent {
            CandidateBar(state = association, page = KeyboardPage.Main(MainType.HANDWRITING), visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("association-close-right").assertExists()
        rule.onNodeWithContentDescription("取消输入", useUnmergedTree = true).assertExists()
    }

    /** 滑行预览只是划键时先看看，不换 ⊗。 */
    @Test fun glidePreviewKeepsNoCloseCross() {
        SettingsPreferences.setCandidateClassicLayout(context, true)
        SettingsPreferences.setAssociationCancelCross(context, true)
        rule.setContent {
            CandidateBar(state = association, isGlidePreview = true, visuals = visuals,
                callbacks = CandidateBarCallbacks(onCandidateSelect = {}, onCancelInput = {},
                    onShowMoreCandidates = {}, onClearAssociation = {}, onHideKeyboard = {}),
                showPreeditPreview = false, modifier = Modifier.width(400.dp))
        }
        rule.onNodeWithTag("association-close-right").assertDoesNotExist()
    }

    private fun centerX(tag: String): Float = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center.x
}
