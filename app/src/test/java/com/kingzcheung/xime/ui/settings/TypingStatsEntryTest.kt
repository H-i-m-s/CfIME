package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 关掉打字统计后要能开回来（用户 11-13）：首页改成 CJ 的分区画布与功能卡片后，
 * 首页常驻的「打字月报」卡片和搜索里的「打字统计」入口仍一直在；
 * 标题栏右边今天字数的小字只在开着时显示，不能当唯一入口。
 * 统计页里的「记录打字统计」开关关着也要显示，不能提前 return。
 */
class TypingStatsEntryTest {
    private val main = File("src/main/java/com/kingzcheung/xime/ui/settings/SettingsMainScreen.kt").readText()
    private val stats = File("src/main/java/com/kingzcheung/xime/ui/settings/TypingStatsScreen.kt").readText()
    private val search = File("src/main/java/com/kingzcheung/xime/ui/settings/SettingsSearch.kt").readText()

    @Test fun homeKeepsAnAlwaysVisibleEntryToTypingStats() {
        assertTrue("首页功能区常驻「打字月报」卡片", main.contains("title = \"打字月报\""))
        assertTrue("点卡片进打字月报", main.contains("onNavigateToRoute(SettingsRoutes.TypingMonthlyReport)"))
        assertTrue("搜索里一直有「打字统计」整页入口", search.contains("page(\"打字统计\", smart, SettingsRoutes.TypingStats"))
        assertTrue("搜索里能直接找到统计开关", search.contains("SettingsSearchEntry(\"记录打字统计\""))
    }

    @Test fun typingStatsScreenAlwaysShowsTheEnableSwitch() {
        val screen = stats.substringAfter("fun TypingStatsScreen").substringBefore("\n@Composable")
        assertTrue("统计页里要有「记录打字统计」开关", screen.contains("\"记录打字统计\""))
        assertTrue("开关直接写回打字统计总开关", screen.contains("TypingStats.setEnabled(context, it)"))
        assertTrue("关着也要显示，不能提前 return", !screen.contains("if (!enabled) return"))
    }
}
