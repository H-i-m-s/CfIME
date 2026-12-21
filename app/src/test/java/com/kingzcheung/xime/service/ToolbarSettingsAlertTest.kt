package com.kingzcheung.xime.service

import com.kingzcheung.xime.stats.TypingMonthlyReportCalculator
import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.stats.TypingStatsData.Day
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 键盘「设置」按钮红点的两源组合：未读新版本优先；没有时看统计开着且有未读上月月报。 */
class ToolbarSettingsAlertTest {

    private var monthlyChecks = 0

    private fun alert(unreadUpdate: Boolean, statsEnabled: Boolean, hasMonthly: Boolean): Boolean {
        monthlyChecks = 0
        return settingsButtonAlert(unreadUpdate, statsEnabled) {
            monthlyChecks++
            hasMonthly
        }
    }

    @Test
    fun unreadUpdateShowsBadgeEvenWhenOtherSourcesAreOff() {
        assertTrue(alert(unreadUpdate = true, statsEnabled = false, hasMonthly = false))
    }

    @Test
    fun unreadUpdateWinsWithoutReadingMonthlyReport() {
        assertTrue(alert(unreadUpdate = true, statsEnabled = true, hasMonthly = true))
        assertEquals(0, monthlyChecks)
    }

    @Test
    fun monthlyReportDoesNotLightWhenStatsDisabled() {
        assertFalse(alert(unreadUpdate = false, statsEnabled = false, hasMonthly = true))
        assertEquals(0, monthlyChecks)
    }

    @Test
    fun monthlyReportLightsOnlyWhenThereIsACandidate() {
        assertFalse(alert(unreadUpdate = false, statsEnabled = true, hasMonthly = false))
        assertTrue(alert(unreadUpdate = false, statsEnabled = true, hasMonthly = true))
    }

    @Test
    fun monthlyCandidateDrivesTheBadge() {
        // 上月打了 600 字、还没展示过：有可自动弹窗的月报。
        val data = TypingStatsData()
        data.add(LocalDate.of(2026, 11, 10).toEpochDay().toInt(), Day.CHARS, 600)
        val today = LocalDate.of(2026, 12, 2).toEpochDay().toInt()
        assertTrue(settingsButtonAlert(false, true) {
            TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 0) != null
        })
        // 已经展示过（记到 202611）：不再亮。
        assertFalse(settingsButtonAlert(false, true) {
            TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 202611) != null
        })
        // 上月字数不够：不亮。
        val sparse = TypingStatsData()
        sparse.add(LocalDate.of(2026, 11, 10).toEpochDay().toInt(), Day.CHARS, 100)
        assertFalse(settingsButtonAlert(false, true) {
            TypingMonthlyReportCalculator.autoPopupCandidate(sparse, today, lastAutoShownYearMonthCode = 0) != null
        })
    }
}
