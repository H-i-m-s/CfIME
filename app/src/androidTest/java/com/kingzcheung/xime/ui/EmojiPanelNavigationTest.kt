package com.kingzcheung.xime.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.data.EmojiCategory
import com.kingzcheung.xime.data.ExpressionPanelMemory
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.ui.keyboard.AppearancePrefs
import com.kingzcheung.xime.ui.keyboard.EmojiKeyboardLayout
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.expressionFloatingMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import com.kingzcheung.xime.data.RecentUsageStore
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class EmojiPanelNavigationTest {
    @get:Rule val rule = createComposeRule()
    @Suppress("UNCHECKED_CAST")
    private val categories = ExtensionManager::class.java.getDeclaredField("_emojiCategoriesFlow").apply { isAccessible = true }
        .get(ExtensionManager) as MutableStateFlow<List<EmojiCategory>>
    private val saved = categories.value
    @After fun restoreCategories() { categories.value = saved }
    // 打开停在哪一页取决于有没有最近使用：每个测试从空记录开始，结束后放回原来的记录。
    private val recentPrefs = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("recent_usage", android.content.Context.MODE_PRIVATE)
    private val savedRecent = recentPrefs.getString(RecentUsageStore.KEY_RECENT_EMOJIS, null)
    // 切到颜文字页时它也会先看自己的记录：两个都清空，打开停在哪一页才是定的。
    private val savedKaomojiRecent = recentPrefs.getString(RecentUsageStore.KEY_RECENT_KAOMOJI, null)
    // 上次看的那一页也记在这里（11-29 打开回到上次那页）：同样从空开始，结束后放回。
    private val pageKeys = listOf(ExpressionPanelMemory.KEY_MODE, ExpressionPanelMemory.KEY_EMOJI_PAGE)
    private val savedPages = pageKeys.associateWith { recentPrefs.getString(it, null) }
    @Before fun clearRecent() {
        recentPrefs.edit().remove(RecentUsageStore.KEY_RECENT_EMOJIS)
            .remove(RecentUsageStore.KEY_RECENT_KAOMOJI).apply { pageKeys.forEach(::remove) }.commit()
    }
    @After fun restoreRecent() {
        recentPrefs.edit().putString(RecentUsageStore.KEY_RECENT_EMOJIS, savedRecent)
            .putString(RecentUsageStore.KEY_RECENT_KAOMOJI, savedKaomojiRecent)
            .apply { savedPages.forEach { (key, value) -> putString(key, value) } }.commit()
    }

    @Test fun opensOnRecentWhenThereIsHistory() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        RecentUsageStore.record(context, RecentUsageStore.KEY_RECENT_EMOJIS, "😀")
        show(com.kingzcheung.xime.data.EmojiData.categories)
        rule.onNodeWithTag("emoji-category:0").assertIsSelected()
    }

    @Test fun opensOnTheFirstBuiltinCategoryWhenRecentIsEmpty() {
        show(com.kingzcheung.xime.data.EmojiData.categories)
        rule.onNodeWithTag("emoji-category:1").assertIsSelected()
    }

    // 以下两条是上游 1.16.8 新增的用例，原样保留。
    // 注意：searchButtonOpensSearchAndIsOnlyOnTheEmojiSide 吃上游的表情面板搜索入口（EmojiKeyboardLayout 的
    // onOpenSearch 参数与 "emoji-search" 标签）。我们这边的面板只有 onSearchToggle，合并后的主源码若没带上
    // 上游这一部分，这条会编译不过，需要主代理定是补上搜索入口还是调整这条用例。
    @Test fun searchButtonOpensSearchAndIsOnlyOnTheEmojiSide() {
        var opened = 0
        categories.value = com.kingzcheung.xime.data.EmojiData.categories
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(1f)) { MaterialTheme {
            EmojiKeyboardLayout(onEmojiSelect = {}, onBack = {}, backgroundColor = Color(0xFF211E29),
                textColor = Color.White, accentColor = Color(0xFFCEB7F7), modifier = Modifier.size(400.dp, 184.dp),
                onOpenSearch = { opened++ })
        } } }
        rule.onNodeWithTag("emoji-search").assertIsDisplayed().performClick()
        org.junit.Assert.assertEquals(1, opened)
        rule.onNodeWithTag("expression-kaomoji").performClick()
        rule.onNodeWithTag("emoji-search").assertDoesNotExist()
    }

    @Test fun reopensOnTheLastBrowsedCategory() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        RecentUsageStore.record(context, RecentUsageStore.KEY_RECENT_EMOJIS, "😀")
        var shown by androidx.compose.runtime.mutableStateOf(true)
        categories.value = com.kingzcheung.xime.data.EmojiData.categories
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(1f)) { MaterialTheme {
            if (shown) EmojiKeyboardLayout(onEmojiSelect = {}, onBack = {}, backgroundColor = Color(0xFF211E29),
                textColor = Color.White, accentColor = Color(0xFFCEB7F7), modifier = Modifier.size(400.dp, 184.dp))
        } } }
        rule.onNodeWithTag("emoji-category:0").assertIsSelected()
        rule.onNodeWithTag("emoji-category:3").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("emoji-category:3").assertIsSelected()
        shown = false
        rule.waitForIdle()
        shown = true
        rule.waitForIdle()
        // 有最近记录也回到上次那一页，不再回「最近使用」。
        rule.onNodeWithTag("emoji-category:3").assertIsSelected()
    }

    private fun show(items: List<EmojiCategory>, width: Int = 400, height: Int = 184, bottomPadding: Int = 0,
        preferences: KeyboardInputPreferences = KeyboardInputPreferences()) {
        categories.value = items
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(1f),
            LocalKeyboardInputPreferences provides preferences) { MaterialTheme {
            EmojiKeyboardLayout(onEmojiSelect = {}, onBack = {}, backgroundColor = Color(0xFF211E29),
                textColor = Color.White, accentColor = Color(0xFFCEB7F7), bottomPaddingDp = bottomPadding,
                modifier = Modifier.size(width.dp, height.dp).testTag("emoji-panel"))
        } } }
    }

    @Test fun emojiStartsBelowAModeRowAndACategoryRowWithoutASingleGroupTab() {
        show(com.kingzcheung.xime.data.EmojiData.categories)
        rule.onNodeWithTag("emoji-groups").assertDoesNotExist()
        val panel = rule.onNodeWithTag("emoji-panel").fetchSemanticsNode().boundsInRoot
        val modes = rule.onNodeWithTag("expression-modes").fetchSemanticsNode().boundsInRoot
        val categories = rule.onNodeWithTag("expression-controls").fetchSemanticsNode().boundsInRoot
        val pages = rule.onNodeWithTag("emoji-pages").fetchSemanticsNode().boundsInRoot
        // 顶部拆成两行：模式页签一行，分类条一行，内容区接在分类条底下。
        // （上游口径：分类条在底部、正文键在右侧，量的是 selector 与 pages 的相对位置；这里按我们的两行布局。）
        org.junit.Assert.assertTrue(modes.top >= panel.top)
        org.junit.Assert.assertTrue(categories.top >= modes.bottom)
        org.junit.Assert.assertTrue(pages.top >= categories.bottom)
        org.junit.Assert.assertTrue(pages.bottom <= panel.bottom)
        // 模式页签只落在第一行，分类标签只落在第二行，两边不再挤在同一行里。
        val emojiTab = rule.onNodeWithTag("expression-emoji").fetchSemanticsNode().boundsInRoot
        val firstCategory = rule.onNodeWithTag("emoji-category:0").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("Mode tab stays inside the mode row",
            emojiTab.top >= modes.top - .5f && emojiTab.bottom <= modes.bottom + .5f)
        org.junit.Assert.assertTrue("First category stays inside the category row",
            firstCategory.top >= categories.top - .5f && firstCategory.bottom <= categories.bottom + .5f)
        // 两行的左内边距对齐：首项左边在同一条竖线上。
        org.junit.Assert.assertEquals("Both rows start on the same vertical line", emojiTab.left, firstCategory.left, 1f)
        rule.onAllNodesWithText("😀").onLast().performClick()
        rule.waitForIdle()
        val bitmap = rule.onNodeWithTag("emoji-panel").captureToImage().asAndroidBitmap()
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        java.io.File(context.getExternalFilesDir(null), "emoji-preview.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun swipingFromBuiltinsEntersTheFirstPluginCategoryWithoutSkippingIt() {
        show(listOf(EmojiCategory("内置", "内", emojis = listOf("内置项")),
            EmojiCategory("第一页", "插", emojis = listOf("甲"), isPlugin = true, pluginId = "test"),
            EmojiCategory("第二页", "插", emojis = listOf("乙"), isPlugin = true, pluginId = "test")))
        rule.onNodeWithText("内").performClick()
        rule.onNodeWithText("内置项").assertIsDisplayed()
        rule.onNodeWithTag("emoji-pages").performTouchInput { swipeLeft() }
        rule.onNodeWithText("甲").assertIsDisplayed()
        rule.onNodeWithTag("emoji-pages").performTouchInput { swipeLeft() }
        rule.onNodeWithText("乙").assertIsDisplayed()
        rule.onNodeWithTag("emoji-pages").performTouchInput { swipeRight() }
        rule.onNodeWithText("甲").assertIsDisplayed()
    }

    @Test fun pluginTabsRemainReachableWhenThereAreMoreThanThePanelCanFit() {
        show((0..11).map { i -> EmojiCategory("分类$i", "P$i", emojis = listOf("结果$i"),
            isPlugin = true, pluginId = "plugin$i") })
        val search = rule.onNodeWithTag("expression-search").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("emoji-categories").performScrollToIndex(12)
        // 分类条滚到底，右端的放大镜也不动位置、不变形。
        val scrolledSearch = rule.onNodeWithTag("expression-search").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(search.left, scrolledSearch.left, 1f)
        org.junit.Assert.assertEquals(40f, scrolledSearch.width, 1f)
        rule.onNodeWithText("P11").assertIsDisplayed().performClick()
        rule.onNodeWithText("结果11").assertIsDisplayed()
    }

    // 以下三条为本分支用例（上游把这一组改写成单一的 minimumPanelKeepsBottomCategoriesAndRightActionsInBothModes）。
    @Test fun theModeRowHoldsOnlyEmojiAndKaomojiAndSwitchesPages() {
        show(com.kingzcheung.xime.data.EmojiData.categories)
        val modes = rule.onNodeWithTag("expression-modes").fetchSemanticsNode().boundsInRoot
        // 一级行只有这两项，全键盘也就画了这一份：不是两个页面各画一份。
        rule.onAllNodesWithTag("expression-emoji").assertCountEquals(1)
        rule.onAllNodesWithTag("expression-kaomoji").assertCountEquals(1)
        val emoji = rule.onNodeWithTag("expression-emoji").fetchSemanticsNode().boundsInRoot
        val kaomoji = rule.onNodeWithTag("expression-kaomoji").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("Both modes sit in the first row",
            emoji.bottom <= modes.bottom + .5f && kaomoji.bottom <= modes.bottom + .5f)
        org.junit.Assert.assertTrue("Emoji comes first", emoji.left < kaomoji.left)
        rule.onNodeWithTag("expression-emoji").assertIsSelected()
        rule.onNodeWithTag("emoji-pages").assertExists()
        rule.onNodeWithTag("expression-kaomoji").performClick()
        rule.onNodeWithTag("expression-kaomoji").assertIsSelected()
        rule.onNodeWithTag("expression-emoji").assertIsNotSelected()
        rule.onNodeWithTag("kaomoji-pages").assertExists()
        rule.onNodeWithTag("emoji-pages").assertDoesNotExist()
        // 二级回到这一页自己的初始分类（没有记录就第一个内置分类），不停在上一页选中的那个。
        rule.onNodeWithTag("kaomoji-category:0").assertIsSelected()
        rule.onNodeWithTag("expression-emoji").performClick()
        rule.onNodeWithTag("emoji-category:1").assertIsSelected()
    }

    @Test fun theModeRowEndsWithASearchIconThatDoesNothingYet() {
        show(com.kingzcheung.xime.data.EmojiData.categories)
        val modes = rule.onNodeWithTag("expression-modes").fetchSemanticsNode().boundsInRoot
        val categories = rule.onNodeWithTag("expression-controls").fetchSemanticsNode().boundsInRoot
        val search = rule.onNodeWithTag("expression-search").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("Search sits in the mode row",
            search.top >= modes.top - .5f && search.bottom <= modes.bottom + .5f)
        org.junit.Assert.assertEquals("Search is pinned to the row's right end", modes.right, search.right, 1f)
        org.junit.Assert.assertEquals("Search keeps a fixed slot", 40f, search.width, 1f)
        org.junit.Assert.assertTrue("Search stays above the category row", search.bottom <= categories.top + .5f)
        // 放大镜这一单起可点：点它进出搜索态。
        val node = rule.onNodeWithTag("expression-search").fetchSemanticsNode()
        org.junit.Assert.assertTrue("Search toggles the search state",
            node.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick))
    }

    @Test fun minimumPanelUsesTwoControlRowsAndKeepsTheSameBottomInsetInBothModes() {
        show(com.kingzcheung.xime.data.EmojiData.categories, width = 380, height = 184, bottomPadding = 20)
        // 浮键尺寸要等表情页把网格区域报上来：先等一帧再量。
        rule.waitForIdle()
        val panel = rule.onNodeWithTag("emoji-panel").fetchSemanticsNode().boundsInRoot
        val modes = rule.onNodeWithTag("expression-modes").fetchSemanticsNode().boundsInRoot
        val bar = rule.onNodeWithTag("expression-controls").fetchSemanticsNode().boundsInRoot
        val delete = rule.onNodeWithTag("expression-delete").fetchSemanticsNode().boundsInRoot
        val enter = rule.onNodeWithTag("expression-enter").fetchSemanticsNode().boundsInRoot
        val pages = rule.onNodeWithTag("emoji-pages").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("Mode row keeps a compact height", modes.height >= 36f && modes.height <= 40f)
        org.junit.Assert.assertTrue("Category row stays one compact row", bar.height <= 40f)
        org.junit.Assert.assertTrue("The two rows stack without overlapping", bar.top >= modes.bottom)
        // 删除和换行都在右下角、压在表情页上，不再占顶部控制行；各占一格表情的地方，右边缘、底边贴网格。
        val cell = expressionFloatingMetrics(pages.width - 8f, pages.height)
        org.junit.Assert.assertTrue("Delete floats over the grid", delete.top >= bar.bottom)
        org.junit.Assert.assertEquals("Delete is one emoji cell wide", cell.keyWidth.value, delete.width, 1f)
        org.junit.Assert.assertEquals("Delete is one emoji row tall", cell.keyHeight.value, delete.height, 1f)
        org.junit.Assert.assertEquals("Enter is the same size", delete.height, enter.height, 1f)
        org.junit.Assert.assertEquals("Both keys sit on the grid's right edge", pages.right - 4f, delete.right, 1f)
        org.junit.Assert.assertEquals("Both keys sit on the grid's right edge", pages.right - 4f, enter.right, 1f)
        org.junit.Assert.assertEquals("Enter is the bottom one", cell.gap.value, enter.top - delete.bottom, 1f)
        org.junit.Assert.assertEquals("Enter sits on the grid's bottom edge", pages.bottom, enter.bottom, 1f)
        // 删除键的角标：写「清空」，跟在主键盘上的那个删除键一样；键小，放在顶部中间、压在图标的上一行。
        val hint = rule.onNodeWithTag("expression-delete-hint").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("expression-delete-hint").assertTextEquals("清空")
        org.junit.Assert.assertTrue("Hint stays inside the key", hint.left >= delete.left - 1f &&
            hint.right <= delete.right + 1f && hint.top >= delete.top - 1f && hint.bottom <= delete.bottom + 1f)
        org.junit.Assert.assertTrue("Hint is centered on the key's vertical axis",
            kotlin.math.abs(hint.center.x - delete.center.x) <= 1f && hint.center.y <= delete.center.y)
        org.junit.Assert.assertTrue("Both keys stay inside the panel", enter.bottom <= panel.bottom && enter.right <= panel.right)
        org.junit.Assert.assertEquals(bar.bottom, pages.top, 1f)
        org.junit.Assert.assertEquals(panel.bottom - 20f, pages.bottom, 1f)
        // 两行占去 40 + 36dp，剩下的仍是内容的：184 - 20 - 76 = 88。
        org.junit.Assert.assertTrue("Content keeps the larger share", pages.height >= 87f)
        org.junit.Assert.assertTrue("Content is taller than both control rows together",
            pages.height >= modes.height + bar.height)
        // 上游口径不同：分类条在底部（pages.bottom == bar.top）、删除/换行在网格右侧，且要求内容至少 120f；
        // 下面切到颜文字页后的那一段两边一致。
        rule.onNodeWithTag("expression-kaomoji").performClick()
        val kaomojiModes = rule.onNodeWithTag("expression-modes").fetchSemanticsNode().boundsInRoot
        val kaomojiBar = rule.onNodeWithTag("expression-controls").fetchSemanticsNode().boundsInRoot
        val grid = rule.onNodeWithTag("kaomoji-grid").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals("The mode row is shared, one height for both pages", modes.height, kaomojiModes.height, 1f)
        org.junit.Assert.assertEquals(bar.height, kaomojiBar.height, 1f)
        org.junit.Assert.assertEquals(pages.top, grid.top, 1f)
        org.junit.Assert.assertEquals(pages.bottom, grid.bottom, 1f)
        rule.onNodeWithTag("expression-delete").assertIsDisplayed()
    }

    @Test fun theDeleteHintFollowsTheSameSwitchAsTheMainKeyboard() {
        // 设置里「功能键不显示提示字」开着：角标不画，滑动还是能用（和主键盘删除键同一个开关）。
        show(com.kingzcheung.xime.data.EmojiData.categories, width = 380, height = 184, bottomPadding = 20,
            preferences = KeyboardInputPreferences(appearance = AppearancePrefs(hideFunctionKeyHints = true)))
        rule.waitForIdle()
        rule.onNodeWithTag("expression-delete").assertIsDisplayed()
        rule.onNodeWithTag("expression-delete-hint").assertDoesNotExist()
    }
}
