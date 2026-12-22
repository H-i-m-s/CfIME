package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 底排标点覆盖在真键盘上的效果：
 * - 点按覆盖替换主字与上屏值；多字符按普通文本一次上屏；
 * - 上/下方显式自定义按角标方向语义滑出（不受旧「底排标点固定上滑」钉死，也不反向）；
 * - 没存覆盖时分词与旧行为照旧；显式空串关闭该方向（含分词）；非空下方字符优先于分词。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w800dp-h1280dp-xhdpi")
class BottomPunctuationOverrideGestureTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val keys = mutableListOf<String>()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clean() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        KeysConfigHelper.loadConfig(app)
    }

    private fun saveOverrides(values: Map<String, String>) {
        QwertySwipeSymbols.saveBottomPunctuation(
            app,
            QwertySwipeSymbols.BottomPunctuationScope.ZH,
            values,
        )
    }

    private fun show(schema: String = "rime_ice", prefs: KeyboardInputPreferences = KeyboardInputPreferences()) {
        KeysConfigHelper.loadConfig(app)
        KeysConfigHelper.setActiveKeyboardSchema(schema)
        com.kingzcheung.xime.ui.theme.KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        val onKeyPress: (String) -> Unit = { keys += it }
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardExplicitWidth provides true, LocalKeyboardInputPreferences provides prefs) {
                MaterialTheme {
                    Box(Modifier.requiredSize(800.dp, 320.dp)) {
                        KeyboardLayout(
                            onKeyPress,
                            vm,
                            testKeyboardCallbacks(
                                core = CoreCallbacks(onKeyPress = { _, _ -> }, onCommitText = { keys += "commit:$it" }),
                                candidate = CandidateCallbacks(onCandidateSelect = {}),
                            ),
                            KeyboardUiState(currentSchemaId = schema),
                            false,
                            Modifier.requiredSize(800.dp, 320.dp),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun commaCenter(): Offset =
        rule.onNode(hasTestTag("qwerty-punctuation-key"), true)
            .fetchSemanticsNode().boundsInRoot.center

    private fun swipeComma(down: Boolean) {
        val c = commaCenter()
        val to = Offset(c.x, c.y + (if (down) 70f else -70f) * rule.density.density)
        rule.onRoot().performTouchInput {
            down(c)
            for (step in 1..10) moveTo(c + (to - c) * (step / 10f))
            up()
        }
        rule.waitForIdle()
    }

    private fun tapComma() {
        rule.onNode(hasTestTag("qwerty-punctuation-key"), true).performTouchInput { click() }
        rule.waitForIdle()
    }

    @Test
    fun tapOverrideReplacesPrimaryAndCustomUpFollowsSymbolDirection() {
        saveOverrides(mapOf("tap.comma" to "，，", "up.comma" to "…"))
        show()
        tapComma()
        assertEquals(listOf("，，"), keys)
        keys.clear()
        // 显式上方字符按角标方向语义滑出：默认「反转上下滑方向」关着，上方角标在下滑时出来。
        swipeComma(down = true)
        assertEquals(listOf("…"), keys)
        keys.clear()
        // 反方向那一侧没有动作（没存下方覆盖），滑动手势回落成点按，不会把上方字符带到反方向。
        swipeComma(down = false)
        assertEquals(listOf("，，"), keys)
    }

    @Test
    fun unsetDownKeepsSplitBehavior() {
        show(prefs = KeyboardInputPreferences(gesture = InputGesturePrefs(syllableSplitKey = true)))
        swipeComma(down = true)
        assertEquals(listOf("'"), keys)
    }

    @Test
    fun explicitEmptyDownClosesDirectionIncludingSplit() {
        saveOverrides(mapOf("down.comma" to ""))
        show(prefs = KeyboardInputPreferences(gesture = InputGesturePrefs(syllableSplitKey = true)))
        // 显式空串关掉下方：分词也不出（跟字母键的空串覆盖一个意思）。
        // 这一侧没动作了，滑动手势回落成点按，出的是主字符「，」。
        swipeComma(down = true)
        assertEquals("显式空串关闭下方，分词也不再出", listOf("，"), keys)
        keys.clear()
        // 上方没覆盖：沿用默认副字符（逗号键的副标点是半角逗号），上滑出。
        swipeComma(down = false)
        assertEquals("上方默认副标点照旧", listOf("commit:,"), keys)
    }

    @Test
    fun nonEmptyDownOverrideWinsOverSplitAndFollowsSymbolDirection() {
        saveOverrides(mapOf("down.comma" to "；"))
        show(prefs = KeyboardInputPreferences(gesture = InputGesturePrefs(syllableSplitKey = true)))
        // 显式下方字符按下方符号方向语义滑出（默认上滑出下角标），优先于分词。
        swipeComma(down = false)
        assertEquals(listOf("；"), keys)
        keys.clear()
        // 下方被显式字符占了，上方（默认副标点，仍是半角逗号）这一侧出的是它。
        swipeComma(down = true)
        assertEquals(listOf("commit:,"), keys)
    }

    @Test
    fun explicitEmptyUpClosesDefaultUp() {
        saveOverrides(mapOf("up.comma" to ""))
        show()
        // 显式空串关掉上方：这一侧没动作，滑动手势回落成点按。
        swipeComma(down = false)
        assertEquals("显式空串关闭上方", listOf("，"), keys)
        keys.clear()
        // 下方没覆盖也没分词，两侧都没有滑出内容，都回落成点按。
        swipeComma(down = true)
        assertEquals("没有下方内容时下滑也不出", listOf("，"), keys)
    }
}
