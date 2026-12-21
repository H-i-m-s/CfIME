package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
                            KeyboardCallbacks(
                                onKeyPress = { _, _ -> },
                                onCandidateSelect = {},
                                onCommitText = { keys += "commit:$it" },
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
        // 旧「底排标点固定上滑」默认开着也不挡住显式上方字符：按上方符号方向语义（默认下滑出上角标）。
        swipeComma(down = true)
        assertEquals(listOf("…"), keys)
        keys.clear()
        swipeComma(down = false)
        assertTrue("上方字符不会走到反向（上滑不再有默认副标点）", keys.isEmpty())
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
        swipeComma(down = true)
        assertTrue("显式空串关闭下方，分词也不再出", keys.isEmpty())
        swipeComma(down = false)
        assertEquals("上方默认副标点照旧", listOf("。"), keys)
    }

    @Test
    fun nonEmptyDownOverrideWinsOverSplitAndFollowsSymbolDirection() {
        saveOverrides(mapOf("down.comma" to "；"))
        show(prefs = KeyboardInputPreferences(gesture = InputGesturePrefs(syllableSplitKey = true)))
        // 显式下方字符按下方符号方向语义滑出（默认上滑出下角标），优先于分词。
        swipeComma(down = false)
        assertEquals(listOf("；"), keys)
        keys.clear()
        swipeComma(down = true)
        assertEquals(listOf("。"), keys)
    }

    @Test
    fun explicitEmptyUpClosesDefaultUp() {
        saveOverrides(mapOf("up.comma" to ""))
        show()
        swipeComma(down = false)
        assertTrue("显式空串关闭上方", keys.isEmpty())
        swipeComma(down = true)
        assertTrue("没有下方内容时下滑也不出", keys.isEmpty())
    }
}
