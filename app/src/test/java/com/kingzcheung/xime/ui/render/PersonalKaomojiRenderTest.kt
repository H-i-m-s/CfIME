package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.data.ExpressionPanelMemory
import com.kingzcheung.xime.data.PersonalKaomoji
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.EmojiKeyboardLayout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h260dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PersonalKaomojiRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun directInputRejectsProseCentersEmptyStateAndRendersModernCategories() {
        val face1 = "( ᗜ ˬ ᗜ )☆"
        val face2 = "( ˘ ᵕ ˘ )♡"
        val face3 = "ᐢ. .ᐢ"
        val output = mutableListOf<String>()
        val actions = mutableListOf<String>()
        val shown = mutableStateOf(true)
        val dark = mutableStateOf(true)
        val context = rule.activity
        AppFonts.initialize(context.application)
        ExpressionPanelMemory.setKaomojiMode(context, true)
        ExpressionPanelMemory.setKaomojiPage(context, "流行")

        rule.setContent {
            val bg = if (dark.value) Color(0xFF1F2127) else Color(0xFFF3F4F8)
            val text = if (dark.value) Color(0xFFF2F3F7) else Color(0xFF1C1D22)
            val accent = if (dark.value) Color(0xFF66D9E0) else Color(0xFF00777F)
            MaterialTheme {
                Box(Modifier.requiredSize(412.dp, 260.dp).background(bg)) {
                    if (shown.value) {
                        EmojiKeyboardLayout(
                            onEmojiSelect = output::add,
                            onBack = {},
                            backgroundColor = bg,
                            textColor = text,
                            accentColor = accent,
                        )
                    }
                }
            }
        }

        fun click(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().performClick()

        rule.onNodeWithTag("kaomoji-category:0").assertIsSelected()
        click("kaomoji-personal")
        rule.onNodeWithText("从剪贴板添加").assertDoesNotExist()
        rule.onNodeWithText("暂无自定义颜文字").assertIsDisplayed()

        // Empty-state `+ 添加颜文字` button must be horizontally centered inside the kaomoji content area.
        val pagesBounds = rule.onNodeWithTag("kaomoji-pages").fetchSemanticsNode().boundsInRoot
        val addBounds = rule.onNodeWithTag("kaomoji-add").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected centered add button: pagesCenter=${pagesBounds.center.x}, addCenter=${addBounds.center.x}",
            abs(pagesBounds.center.x - addBounds.center.x) <= 6f,
        )
        capture("01_dark_personal_empty")

        rule.runOnIdle { dark.value = false }
        capture("02_light_personal_empty")
        rule.runOnIdle { dark.value = true }

        // Direct input rejects prose sentence with comma ("反馈，中英翻译是错的").
        click("kaomoji-add")
        rule.onNodeWithTag("kaomoji-input").performTextInput("反馈，中英翻译是错的")
        click("kaomoji-confirm")
        rule.onNodeWithTag("kaomoji-error")
            .assertIsDisplayed()
            .assertTextEquals(PersonalKaomoji.RejectReason.NOT_KAOMOJI.message)
        assertTrue(PersonalKaomoji.get(context).isEmpty())
        capture("03_dark_reject_prose")

        // Cancel leaves personal list empty.
        click("kaomoji-cancel")
        assertTrue(PersonalKaomoji.get(context).isEmpty())

        // Add valid modern kaomojis directly.
        PersonalKaomoji.add(context, face3)
        PersonalKaomoji.add(context, face2)
        click("kaomoji-add")
        rule.onNodeWithTag("kaomoji-input").performTextInput(face1)
        click("kaomoji-confirm")

        rule.onNodeWithTag("kaomoji:$face1").assertIsDisplayed()
        rule.onNodeWithTag("kaomoji:$face2").assertIsDisplayed()
        rule.onNodeWithTag("kaomoji:$face3").assertIsDisplayed()
        capture("04_dark_personal_populated")

        // Reopen remembers "personal" page and picks cleanly.
        rule.runOnIdle { shown.value = false }
        rule.runOnIdle { shown.value = true }
        rule.onNodeWithTag("kaomoji-personal").assertIsSelected()
        click("kaomoji:$face1")
        assertEquals(listOf(face1), output)

        // Remove immediately without full-panel takeover and restore via undo pill.
        click("kaomoji-remove:$face1")
        rule.onNodeWithTag("kaomoji:$face1").assertDoesNotExist()
        rule.onNodeWithTag("kaomoji-undo").assertIsDisplayed()
        capture("05_dark_personal_undo")
        click("kaomoji-undo")
        rule.onNodeWithTag("kaomoji:$face1").assertIsDisplayed()
        assertTrue(face1 in PersonalKaomoji.get(context))

        // Browse new Fumo and Minimalist categories and capture rendered screenshots.
        click("kaomoji-category:1") // Fumo
        rule.onNodeWithTag("kaomoji:( ᗜ ˬ ᗜ )").assertIsDisplayed()
        capture("06_dark_category_fumo")

        click("kaomoji-category:2") // 极简
        rule.onNodeWithTag("kaomoji:( ˘ ᵕ ˘ )").assertIsDisplayed()
        capture("07_dark_category_minimal")
    }

    @Test fun deleteKeyTapAndVerticalSwipesDispatchSameActionsAsMainKeyboard() {
        val context = rule.activity
        AppFonts.initialize(context.application)
        ExpressionPanelMemory.setKaomojiMode(context, true)
        ExpressionPanelMemory.setKaomojiPage(context, "Fumo")

        val actions = mutableListOf<String>()

        rule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(412.dp, 260.dp).background(Color(0xFF1F2127))) {
                    EmojiKeyboardLayout(
                        onEmojiSelect = {},
                        onBack = {},
                        onDeleteKey = { actions.add(it) },
                        backgroundColor = Color(0xFF1F2127),
                        textColor = Color.White,
                        accentColor = Color(0xFF66D9E0),
                    )
                }
            }
        }

        // 点按删除：和主键盘删除键同一个入口。
        rule.onNodeWithTag("expression-delete").performClick()
        rule.runOnIdle { assertEquals(listOf("delete"), actions) }

        // 上下滑删除：分别发出清空与撤回，和主键盘删除键一致。
        actions.clear()
        rule.onNodeWithTag("expression-delete").performTouchInput {
            down(center)
            moveBy(Offset(0f, 260f))
            up()
        }
        rule.runOnIdle { assertEquals(listOf("clear_all"), actions) }

        actions.clear()
        rule.onNodeWithTag("expression-delete").performTouchInput {
            down(center)
            moveBy(Offset(0f, -260f))
            up()
        }
        rule.runOnIdle { assertEquals(listOf("undo_clear"), actions) }
    }

    private fun capture(name: String) {
        val dir = System.getenv("CYIME_RENDER_OUT")?.takeIf { it.isNotBlank() } ?: return
        rule.waitForIdle()
        ShadowLooper.idleMainLooper()
        val root = rule.activity.window.decorView
        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(Canvas(image)) }
        File(dir).mkdirs()
        File(dir, "kaomoji_$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
