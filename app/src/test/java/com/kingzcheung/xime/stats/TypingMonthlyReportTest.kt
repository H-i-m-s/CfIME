package com.kingzcheung.xime.stats

import com.kingzcheung.xime.stats.TypingStatsData.Day
import com.kingzcheung.xime.stats.TypingStatsData.Fix
import com.kingzcheung.xime.stats.TypingStatsData.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 打字月报：按月汇总按日计数，以及每月 1 号起自动弹窗的判定（计算器本身不碰偏好与界面）。 */
class TypingMonthlyReportTest {

    @Test
    fun buildAggregatesTheMonthFromDailyCounts() {
        val data = TypingStatsData()
        // 2026-10：1000 字，作上月对比
        data.add(LocalDate.of(2026, 10, 10).toEpochDay().toInt(), Day.CHARS, 1000)

        // 2026-11：5、6、7 日连打三天，18 日一天打 600 字
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        val nov6 = LocalDate.of(2026, 11, 6).toEpochDay().toInt()
        val nov7 = LocalDate.of(2026, 11, 7).toEpochDay().toInt()
        val nov18 = LocalDate.of(2026, 11, 18).toEpochDay().toInt()

        data.add(nov5, Day.CHARS, 400)
        data.add(nov5, Day.KEY_CHARS, 400)
        data.add(nov5, Day.KEYS, 800)
        data.add(nov5, Day.DELETES, 40)
        data.add(nov5, Day.CORRECTIONS, 12)
        data.add(nov5, Day.ASSOC_CHARS, 50)
        data.add(nov5, Day.PASTED, 20)
        data.add(nov5, Day.PICKS, 100)
        data.add(nov5, Day.FIRST_PICKS, 80)
        data.add(nov5, Day.TYPE_CHARS, 200)
        data.add(nov5, Day.TYPE_MS, 120_000) // 200 字 / 2 分钟 = 100 字/分

        data.add(nov6, Day.CHARS, 200)
        data.add(nov7, Day.CHARS, 200)
        data.add(nov18, Day.CHARS, 600)
        data.add(nov18, Day.CORRECTIONS, 28)
        data.add(nov18, Day.ASSOC_CHARS, 90)
        data.add(nov18, Day.ACTIVE_MS, 60_000) // 旧算法记下的时间也算进「输入时长」

        val today = LocalDate.of(2026, 12, 15).toEpochDay().toInt()
        val nov = TypingMonthlyReportCalculator.build(data, 2026, 11, today)

        assertEquals(202611, nov.yearMonthCode)
        assertFalse(nov.isCurrentMonth)
        assertEquals(1400L, nov.totalChars)
        assertEquals(4, nov.activeDays)
        assertEquals(30, nov.daysInPeriod)
        assertEquals(3, nov.longestStreakInMonth)
        assertEquals(350L, nov.avgCharsPerActiveDay) // 1400 / 4
        assertEquals(18, nov.bestDayOfMonth)
        assertEquals(600L, nov.bestDayChars)
        assertEquals(40L, nov.corrections)
        assertEquals(140L, nov.assocChars)
        assertEquals(20L, nov.pastedChars)
        assertEquals(40L * 4L + 140L * 2L + 20L * 2L, nov.savedKeystrokesEstimate)
        assertEquals(100L, nov.avgSpeed)
        assertEquals(180_000L, nov.activeMs) // 新算法 120 秒 + 旧算法 60 秒
        assertEquals(0.8, nov.firstPickRate!!, 0.001)
        assertEquals(0.05, nov.deleteRate!!, 0.001)
        assertEquals(1.9, nov.keysPerChar!!, 0.01) // (800 - 40) / 400
        assertEquals(1000L, nov.prevMonthChars)
        assertEquals("较上月 +40%", TypingMonthlyReportCalculator.momDeltaLabel(nov.totalChars, nov.prevMonthChars))
        assertEquals("比上月多聊了 400 字，输出火力拉满",
            TypingMonthlyReportCalculator.momStorySentence(nov.totalChars, nov.prevMonthChars))
        // 周一..周日：11-05 周四、11-06 周五、11-07 周六、11-18 周三
        assertEquals(listOf(0L, 0L, 600L, 400L, 200L, 200L, 0L), nov.weekdayChars)
        assertEquals(2, nov.busiestWeekdayIndex)

        val months = TypingMonthlyReportCalculator.availableMonths(data, today)
        assertEquals(listOf(2026 to 12, 2026 to 11, 2026 to 10), months)
    }

    @Test
    fun currentMonthCountsOnlyUpToToday() {
        val data = TypingStatsData()
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay().toInt()
        val dec20 = LocalDate.of(2026, 12, 20).toEpochDay().toInt()
        data.add(dec1, Day.CHARS, 100)
        data.add(dec20, Day.CHARS, 200)
        // 今天 12-10：20 日那天的记录还没到，不算进本月
        val today = LocalDate.of(2026, 12, 10).toEpochDay().toInt()
        val dec = TypingMonthlyReportCalculator.build(data, 2026, 12, today)

        assertTrue(dec.isCurrentMonth)
        assertEquals(10, dec.daysInPeriod)
        assertEquals(100L, dec.totalChars)
        assertEquals(31, dec.dailyChars.size)
        assertEquals(0L, dec.dailyChars[19])
        assertEquals("稳健表达者", TypingMonthlyReportCalculator.monthlyPersona(dec).badge)
        assertTrue(TypingMonthlyReportCalculator.equivalentSentence(0L).contains("CfIME"))
    }

    @Test
    fun autoPopupCandidateRespectsThresholdAndLastAutoShownMonth() {
        val data = TypingStatsData()
        val today = LocalDate.of(2026, 12, 1).toEpochDay().toInt()
        val nov20 = LocalDate.of(2026, 11, 20).toEpochDay().toInt()

        // 不满 500 字不弹
        data.add(nov20, Day.CHARS, 300)
        assertNull(TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 0))

        // 累计到 500 字以上：12 月 1 日起弹出 11 月这一份
        data.add(nov20, Day.CHARS, 300)
        val candidate = TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 0)
        assertNotNull(candidate)
        assertEquals(202611, candidate!!.yearMonthCode)
        assertEquals(600L, candidate.totalChars)

        // 弹过 202611 之后不再重弹
        assertNull(TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 202611))
    }

    @Test
    fun autoPopupOnlyShowsLatestCompletedMonthEvenAfterLongAbsence() {
        val data = TypingStatsData()
        data.add(LocalDate.of(2026, 9, 10).toEpochDay().toInt(), Day.CHARS, 2_000)
        data.add(LocalDate.of(2026, 10, 10).toEpochDay().toInt(), Day.CHARS, 3_000)
        data.add(LocalDate.of(2026, 11, 10).toEpochDay().toInt(), Day.CHARS, 4_000)

        val dec5 = LocalDate.of(2026, 12, 5).toEpochDay().toInt()
        // 攒了 9、10、11 三个月没打开设置，也只弹最近结束的 11 月
        val latest = TypingMonthlyReportCalculator.autoPopupCandidate(data, dec5, lastAutoShownYearMonthCode = 0)
        assertNotNull(latest)
        assertEquals(202611, latest!!.yearMonthCode)
        // 标记看过 11 月后，不会回头补弹 10 月或 9 月
        assertNull(TypingMonthlyReportCalculator.autoPopupCandidate(data, dec5, lastAutoShownYearMonthCode = 202611))
    }

    @Test
    fun layer2ProfileBuildsFromMonthBucketAndHidesForOldMonths() {
        val data = TypingStatsData()
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        val nov18 = LocalDate.of(2026, 11, 18).toEpochDay().toInt()
        data.add(nov5, Day.CHARS, 600)
        data.add(nov18, Day.CHARS, 100)
        data.recordMonthCommit(nov5, hour = 23, source = Source.DOUBLE_PINYIN, chars = 400)
        data.recordMonthCommit(nov5, hour = 0, source = Source.DOUBLE_PINYIN, chars = 200)
        data.recordMonthCommit(nov18, hour = 10, source = Source.VOICE, chars = 100)
        repeat(5) { data.recordPick(nov5, 0, "nu=ni hao") }
        repeat(2) { data.recordPick(nov18, 1, "zhogn=zhong") }

        val restored = TypingStatsData.decode(data.encode())
        val today = LocalDate.of(2026, 12, 15).toEpochDay().toInt()
        val nov = TypingMonthlyReportCalculator.build(restored, 2026, 11, today)

        assertTrue(nov.hasLayer2Details)
        assertEquals(23, nov.peakHour)
        assertEquals("深夜话痨", nov.chronotypeLabel)
        assertEquals(23, nov.hourlyChars.indexOf(400L))
        assertEquals(Source.DOUBLE_PINYIN, nov.sourceBreakdown.first().first)
        assertEquals(600L, nov.sourceBreakdown.first().second)
        assertEquals(Source.VOICE, nov.sourceBreakdown.last().first)
        assertEquals(100L, nov.sourceBreakdown.last().second)
        assertEquals(Fix.REPLACE, nov.fixBreakdown.first().first)
        assertEquals(5L, nov.fixBreakdown.first().second)
        assertEquals(listOf(Triple('u', 'i', 5L)), nov.topWrongPairs)

        // 没有月桶的月份不显示第二层
        val oct = TypingMonthlyReportCalculator.build(restored, 2026, 10, today)
        assertFalse(oct.hasLayer2Details)
        assertTrue(oct.hourlyChars.isEmpty())
        assertTrue(oct.sourceBreakdown.isEmpty())
        assertTrue(oct.fixBreakdown.isEmpty())
        assertTrue(oct.topWrongPairs.isEmpty())
        assertNull(oct.chronotypeLabel)
    }

    @Test
    fun chronotypeThresholdsMatchHourShares() {
        fun hours(vararg pairs: Pair<Int, Long>): List<Long> = LongArray(24).also { arr ->
            pairs.forEach { (h, v) -> arr[h] = v }
        }.toList()
        assertEquals("深夜话痨", TypingMonthlyReportCalculator.classifyChronotype(hours(23 to 20, 10 to 80)))
        assertEquals("晨间高效党", TypingMonthlyReportCalculator.classifyChronotype(hours(7 to 25, 15 to 75)))
        assertEquals("午休冲浪手", TypingMonthlyReportCalculator.classifyChronotype(hours(13 to 25, 18 to 75)))
        assertEquals("夜间畅聊派", TypingMonthlyReportCalculator.classifyChronotype(hours(20 to 35, 10 to 65)))
        // 均衡：早晨 20%、午休 0%、夜间 20%、深夜 0%，四项都不越阈值。
        assertEquals("全天均衡型", TypingMonthlyReportCalculator.classifyChronotype(hours(9 to 20, 15 to 30, 17 to 30, 21 to 20)))
    }

    @Test
    fun layer2PersonaBranchesAndWrongPairStories() {
        val today = LocalDate.of(2026, 12, 1).toEpochDay().toInt()
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()

        val night = TypingStatsData().apply {
            add(nov5, Day.CHARS, 6_000)
            recordMonthCommit(nov5, 23, Source.DOUBLE_PINYIN, 6_000)
            repeat(8) { recordPick(nov5, 0, "nu=ni hao") }
        }
        val nightReport = TypingMonthlyReportCalculator.build(night, 2026, 11, today)
        assertEquals("午夜键盘诗人", TypingMonthlyReportCalculator.monthlyPersona(nightReport).badge)
        assertTrue(TypingMonthlyReportCalculator.topWrongPairStory(nightReport)!!.contains("冤家键"))

        val voice = TypingStatsData().apply {
            add(nov5, Day.CHARS, 1_000)
            recordMonthCommit(nov5, 10, Source.VOICE, 800)
            recordMonthCommit(nov5, 10, Source.PINYIN, 200)
            recordPick(nov5, 0, "niii=ni")
        }
        val voiceReport = TypingMonthlyReportCalculator.build(voice, 2026, 11, today)
        assertEquals("能说绝不手打", TypingMonthlyReportCalculator.monthlyPersona(voiceReport).badge)
        assertTrue(TypingMonthlyReportCalculator.topWrongPairStory(voiceReport)!!.contains("多按一下"))
    }

    @Test
    fun personaAndStoriesFollowTheMonthMetrics() {
        val data = TypingStatsData()
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        data.add(nov5, Day.CHARS, 6_000)
        data.add(nov5, Day.KEYS, 40_000)
        data.add(nov5, Day.TYPE_CHARS, 2_000)
        data.add(nov5, Day.TYPE_MS, 1_400_000) // 2000 字 / 1400 秒 ≈ 85 字/分
        repeat(60) { data.recordPick(nov5, index = 0, correction = "nu=ni hao") }
        val today = LocalDate.of(2026, 12, 1).toEpochDay().toInt()
        val report = TypingMonthlyReportCalculator.build(data, 2026, 11, today)

        assertEquals(85L, report.avgSpeed)
        assertEquals(60L, report.corrections)
        val persona = TypingMonthlyReportCalculator.monthlyPersona(report)
        assertEquals("手速快过大脑", persona.badge)
        assertTrue(persona.tagline.isNotBlank())
        assertEquals("约 600 米", TypingMonthlyReportCalculator.fingerDistanceValue(report.totalKeys))
        assertTrue(TypingMonthlyReportCalculator.fingerDistanceCaption(report.totalKeys).contains("操场"))
        assertTrue(TypingMonthlyReportCalculator.peakDayStory(report)!!.contains("11 月 5 日"))
        assertEquals("23 分钟", TypingMonthlyReportCalculator.formatDuration(report.activeMs))
    }
}
