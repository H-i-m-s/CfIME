package com.kingzcheung.xime.ui.render

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CellDictionaryCatalog
import com.kingzcheung.xime.settings.CellDictionaryState
import com.kingzcheung.xime.settings.InstalledCellDictionary
import com.kingzcheung.xime.ui.settings.CellDictionarySettingsPanel
import com.kingzcheung.xime.ui.settings.DictionaryNameDialog
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.viewmodel.CellDictionaryUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 词库导入命名弹窗与菜单「重命名」入口：只对自己的导入显示重命名，内置词库没有。 */
@RunWith(AndroidJUnit4::class)
// 宽度取 320dp：Robolectric 下宽度超过约 340dp 时弹窗里的输入框会持续等待测量而不空闲（robolectric#8460）。
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DictionaryImportNamingRenderTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun importNameDialogClearsDisablesConfirmAndPassesName() {
        var dismissed = false
        var confirmed: String? = null
        rule.setContent {
            XimeTheme {
                DictionaryNameDialog(title = "导入词库", initialName = "外科",
                    onDismiss = { dismissed = true }, onConfirm = { confirmed = it })
            }
        }
        rule.onNodeWithTag("cell-dictionary-name-input").assertTextContains("外科")
        rule.onNodeWithTag("cell-dictionary-name-clear").performClick()
        rule.onNodeWithTag("cell-dictionary-name-clear").assertDoesNotExist()
        rule.onNodeWithTag("cell-dictionary-name-confirm").assertIsNotEnabled()
        rule.onNodeWithTag("cell-dictionary-name-input").performTextInput("心内")
        rule.onNodeWithTag("cell-dictionary-name-confirm").assertIsEnabled().performClick()
        rule.runOnIdle {
            assertEquals("心内", confirmed)
            // 确认后弹窗关闭，面板那边的 onDismiss 与确认是同一回事。
            assertEquals(true, dismissed)
        }
    }

    @Test fun myImportsMenuOffersRenameAndBuiltinDoesNot() {
        val builtin = CellDictionaryCatalog.builtins.first()
        val local = InstalledCellDictionary("local_aaaaaaaaaaaaaaaaaaaaaaaa", "旧词库", "本地导入", 1200, sha256 = "x")
        val builtinEntry = InstalledCellDictionary(builtin.id, builtin.name, builtin.category, 5645, sha256 = "y")
        val renamed = mutableListOf<Pair<String, String>>()
        rule.setContent {
            XimeTheme {
                CellDictionarySettingsPanel(
                    CellDictionaryUiState(CellDictionaryState(installed = listOf(builtinEntry, local)), busy = false),
                    {}, {}, { _, _ -> }, {}, {}, {}, {}, embedded = true,
                    onRename = { id, name -> renamed += id to name })
            }
        }
        val list = rule.onNodeWithTag("cell-dictionary-list")
        list.performScrollToNode(hasContentDescription("旧词库的更多操作"))
        rule.onNodeWithContentDescription("旧词库的更多操作").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cell-dictionary-rename-${local.id}").assertExists().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cell-dictionary-name-input").assertTextContains("旧词库")
        rule.onNodeWithTag("cell-dictionary-name-input").performTextReplacement("新词库")
        rule.onNodeWithTag("cell-dictionary-rename-confirm").performClick()
        rule.runOnIdle { assertEquals(listOf(local.id to "新词库"), renamed) }

        list.performScrollToNode(hasContentDescription("${builtin.name}的更多操作"))
        rule.onNodeWithContentDescription("${builtin.name}的更多操作").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("重命名").assertDoesNotExist()
        rule.onNodeWithTag("cell-dictionary-rename-${builtin.id}").assertDoesNotExist()
    }
}
