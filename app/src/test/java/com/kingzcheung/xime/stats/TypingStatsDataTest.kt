package com.kingzcheung.xime.stats

import com.kingzcheung.xime.stats.TypingStatsData.Day
import com.kingzcheung.xime.stats.TypingStatsData.Fix
import com.kingzcheung.xime.stats.TypingStatsData.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TypingStatsDataTest {
    @Test
    fun countsCharsWithoutWhitespaceAndKeepsSupplementaryAsOne() {
        assertEquals(4, TypingStatsText.countChars("你好 ab"))
        assertEquals(2, TypingStatsText.countChars("😀𠀀"))
        assertEquals(0, TypingStatsText.countChars(" \n"))
    }

    @Test
    fun totalsSurvivePruningOfOldDays() {
        val data = TypingStatsData()
        data.add(10, Day.CHARS, 100)
        data.add(500, Day.CHARS, 5)
        data.prune(500)
        assertEquals(0, data.chars(10))
        assertEquals(105, data.total[Day.CHARS])
        assertEquals(100, data.bestDayChars)
        assertEquals(10, data.bestDay)
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val data = TypingStatsData()
        data.add(20000, Day.CHARS, 1234)
        data.add(20001, Day.KEYS, 77)
        data.hours[21] = 900
        data.sources[TypingStatsData.Source.VOICE.ordinal] = 33
        data.recordPick(20001, 2, "nu=ni hao")
        data.bestSpeed = 88
        val back = TypingStatsData.decode(data.encode())
        assertEquals(data.encode(), back.encode())
        assertEquals(1234, back.chars(20000))
        assertEquals(88, back.bestSpeed)
    }

    @Test
    fun oldBestSpeedIsKeptButNotShown() {
        // 1.16 以前的文件：best= 第一格是旧算法的最快纪录
        val back = TypingStatsData.decode("v=1\ntotal=5\nbest=570,300,12")
        assertEquals(0, back.bestSpeed)
        assertEquals(570, back.legacyBestSpeed)
        assertEquals(300, back.bestDayChars)
        back.bestSpeed = 96
        val again = TypingStatsData.decode(back.encode())
        assertEquals(96, again.bestSpeed)
        assertEquals(570, again.legacyBestSpeed)
        assertEquals(12, again.bestDay)
    }

    @Test
    fun brokenLinesAreSkipped() {
        val back = TypingStatsData.decode("v=1\ntotal=5,x,7\ngarbage\nd12=3\npairs=9999:4,1:2\nbest=oops")
        assertEquals(5, back.total[Day.CHARS])
        assertEquals(0, back.total[Day.PASTED])
        assertEquals(3, back.chars(12))
        assertEquals(2, back.wrongPairs[1])
        assertEquals(0, back.bestSpeed)
    }

    @Test
    fun mergeAddsCountsAndKeepsBestRecords() {
        val stored = TypingStatsData().apply { add(1, Day.CHARS, 50); bestSpeed = 60 }
        val fresh = TypingStatsData().apply { add(1, Day.CHARS, 20); add(2, Day.CHARS, 10); bestSpeed = 40 }
        val merged = stored.plus(fresh)
        assertEquals(70, merged.chars(1))
        assertEquals(80, merged.total[Day.CHARS])
        assertEquals(60, merged.bestSpeed)
        assertEquals(70, merged.bestDayChars)
        assertEquals(1, merged.bestDay)
    }

    @Test
    fun pickCountsFirstCandidateAndCorrectionKinds() {
        val data = TypingStatsData()
        data.recordPick(1, 0, "")
        data.recordPick(1, 1, "nu=ni hao")      // typed u for i: a replace
        data.recordPick(1, 0, "zhogn=zhong")    // swapped g and n
        data.recordPick(1, 0, "zhng=zhong")     // missing o
        data.recordPick(1, 0, "niii=ni")        // two extra i
        data.recordPick(1, 0, "ni hao")         // marks without a fix are not a correction
        assertEquals(6, data.total[Day.PICKS])
        assertEquals(5, data.total[Day.FIRST_PICKS])
        assertEquals(4, data.total[Day.CORRECTIONS])
        assertEquals(1, data.fixes[TypingStatsData.Fix.REPLACE.ordinal])
        assertEquals(1, data.fixes[TypingStatsData.Fix.SWAP.ordinal])
        assertEquals(1, data.fixes[TypingStatsData.Fix.MISSING.ordinal])
        assertEquals(2, data.fixes[TypingStatsData.Fix.EXTRA.ordinal])
        // wanted i, pressed u
        assertEquals(1, data.wrongPairs[('u' - 'a') * 26 + ('i' - 'a')])
        assertEquals(listOf(Triple('i', 'i', 2L), Triple('u', 'i', 1L)), data.topWrongPairs(2))
        assertEquals(1, data.wrongKeyCounts()['u' - 'a'])
    }

    @Test
    fun streakAllowsTodayToBeEmptyYet() {
        val data = TypingStatsData()
        data.add(8, Day.CHARS, 1); data.add(9, Day.CHARS, 1)
        assertEquals(2, data.streak(10))
        data.add(10, Day.CHARS, 1)
        assertEquals(3, data.streak(10))
        assertEquals(0, data.streak(12))
    }

    @Test
    fun ratiosNeedEnoughData() {
        val data = TypingStatsData()
        assertNull(data.keysPerChar())
        assertNull(data.firstPickRate())
        assertNull(data.speed(1))
        data.add(1, Day.KEYS, 260); data.add(1, Day.DELETES, 20); data.add(1, Day.KEY_CHARS, 100)
        assertEquals(2.4, data.keysPerChar()!!, 1e-9)
        data.add(1, Day.ACTIVE_MS, 60_000); data.add(1, Day.ACTIVE_CHARS, 300)
        // 旧算法记的（偏高）不再拿来算速度，只进输入时长
        assertNull(data.speed(1))
        data.add(1, Day.TYPE_MS, 60_000); data.add(1, Day.TYPE_CHARS, 75)
        assertEquals(75L, data.speed(1))
        assertEquals(120_000L, data.typingMs())
    }

    @Test
    fun firstPickRateByDayNeedsTwentyPicksThatDay() {
        val data = TypingStatsData()
        // 当天 20 次点选里 15 次选第一个：0.75
        data.add(5, Day.PICKS, 20); data.add(5, Day.FIRST_PICKS, 15)
        assertEquals(0.75, data.firstPickRate(5)!!, 1e-9)
        // 没有记录的日期返回 null
        assertNull(data.firstPickRate(9))
        // 当天只有 19 次点选：样本不够，返回 null
        data.add(6, Day.PICKS, 19); data.add(6, Day.FIRST_PICKS, 19)
        assertNull(data.firstPickRate(6))
        // 再来一次点选且选的是第一个，恰好 20 次：有值
        data.add(6, Day.PICKS, 1); data.add(6, Day.FIRST_PICKS, 1)
        assertEquals(1.0, data.firstPickRate(6)!!, 1e-9)
    }

    @Test
    fun firstPickRateByDayIsolatedFromOtherDaysAndTotals() {
        val data = TypingStatsData()
        data.add(5, Day.PICKS, 20); data.add(5, Day.FIRST_PICKS, 15)
        data.add(7, Day.PICKS, 20); data.add(7, Day.FIRST_PICKS, 2)
        // 各天各算各的
        assertEquals(0.75, data.firstPickRate(5)!!, 1e-9)
        assertEquals(0.1, data.firstPickRate(7)!!, 1e-9)
        // 无参累计口径不变：两天合起来 17 / 40
        assertEquals(17.0 / 40.0, data.firstPickRate()!!, 1e-9)
    }

    @Test
    fun monthBucketsEncodeDecodeAndPruneAcrossYears() {
        val data = TypingStatsData()
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        data.recordMonthCommit(nov5, hour = 23, source = Source.DOUBLE_PINYIN, chars = 400)
        data.recordMonthCommit(nov5, hour = 9, source = Source.VOICE, chars = 100)
        data.recordMonthCommit(nov5, hour = 5, source = Source.PINYIN, chars = 0) // 0 字不建
        data.recordPick(nov5, 0, "nu=ni hao")
        data.recordPick(nov5, 1, "zhng=zhong")
        data.recordPick(nov5, 0, "niii=ni")

        val encoded = data.encode()
        assertTrue(encoded.contains("mh202611="))
        assertTrue(encoded.contains("ms202611="))
        assertTrue(encoded.contains("mf202611="))
        assertTrue(encoded.contains("mp202611="))
        val back = TypingStatsData.decode(encoded)
        assertEquals(encoded, back.encode())
        val mb = back.months.getValue(202611)
        assertEquals(400L, mb.hours[23])
        assertEquals(100L, mb.hours[9])
        assertEquals(0L, mb.hours[5])
        assertEquals(400L, mb.sources[Source.DOUBLE_PINYIN.ordinal])
        assertEquals(100L, mb.sources[Source.VOICE.ordinal])
        assertEquals(1L, mb.fixes[Fix.REPLACE.ordinal])
        assertEquals(1L, mb.fixes[Fix.MISSING.ordinal])
        assertEquals(2L, mb.fixes[Fix.EXTRA.ordinal])
        assertEquals(listOf(Triple('i', 'i', 2L), Triple('u', 'i', 1L)), mb.topWrongPairs(3))
        assertTrue(mb.hasAnyData())

        // 老文件没有月桶行：月桶自然为空
        assertTrue(TypingStatsData.decode("v=1\ntotal=5").months.isEmpty())

        // prune 只留当前月往前数 14 个月（含下一个月），跨年按 YYYYMM 数值比较
        val keep = TypingStatsData()
        val old = LocalDate.of(2024, 10, 15).toEpochDay().toInt()
        val first = LocalDate.of(2024, 11, 15).toEpochDay().toInt()
        val newYear = LocalDate.of(2025, 1, 15).toEpochDay().toInt()
        val todayDay = LocalDate.of(2026, 1, 20).toEpochDay().toInt()
        keep.recordMonthCommit(old, 9, Source.PINYIN, 1)
        keep.recordMonthCommit(first, 9, Source.PINYIN, 1)
        keep.recordMonthCommit(newYear, 9, Source.PINYIN, 1)
        keep.recordMonthCommit(todayDay, 9, Source.PINYIN, 1)
        keep.prune(todayDay)
        assertEquals(setOf(202411, 202501, 202601), keep.months.keys)
    }

    @Test
    fun monthBucketsMergeBySumAndByMax() {
        val day = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        val a = TypingStatsData().apply {
            recordMonthCommit(day, 9, Source.T9, 100)
            recordPick(day, 0, "nu=ni hao")
        }
        val b = TypingStatsData().apply {
            recordMonthCommit(day, 10, Source.T9, 30)
            recordMonthCommit(day, 9, Source.PINYIN, 20)
            recordPick(day, 0, "nu=ni hao")
            recordPick(day, 0, "nu=ni hao")
        }
        val summed = a.plus(b).months.getValue(202611)
        // plus 是逐项相加：9 点 100 + 20（b 的全拼也记在同一小时桶）。
        assertEquals(120L, summed.hours[9])
        assertEquals(30L, summed.hours[10])
        assertEquals(130L, summed.sources[Source.T9.ordinal])
        assertEquals(20L, summed.sources[Source.PINYIN.ordinal])
        assertEquals(3L, summed.fixes[Fix.REPLACE.ordinal])

        val maxed = a.maxWith(b).months.getValue(202611)
        assertEquals(100L, maxed.hours[9])
        assertEquals(30L, maxed.hours[10])
        assertEquals(100L, maxed.sources[Source.T9.ordinal])
        assertEquals(2L, maxed.fixes[Fix.REPLACE.ordinal])
    }

    @Test
    fun textFormatsAndTitles() {
        assertEquals("1,234", TypingStatsText.count(1234))
        assertEquals("1.2 万", TypingStatsText.count(12_345))
        assertEquals("41 万", TypingStatsText.count(410_000))
        assertEquals("初来乍到", TypingStatsText.titleFor(0).name)
        assertEquals("笔耕不辍", TypingStatsText.titleFor(10_000).name)
        assertEquals("百万字作者", TypingStatsText.titleFor(5_000_000).name)
        assertNull(TypingStatsText.nextTitle(2_000_000))
        val (next, left) = TypingStatsText.nextTitle(999)!!
        assertEquals("渐入佳境", next.name)
        assertEquals(1, left)
        assertTrue(TypingStatsText.titles.zipWithNext().all { (a, b) -> a.min < b.min })
    }

    @Test
    fun percentOneDecimalKeepsOneDecimalPlace() {
        assertEquals("85.6%", TypingStatsText.percentOneDecimal(0.856))
        assertEquals("75.0%", TypingStatsText.percentOneDecimal(0.75))
        assertEquals("100.0%", TypingStatsText.percentOneDecimal(1.0))
        assertEquals("75.1%", TypingStatsText.percentOneDecimal(0.751))
        // 超出 0~1 的值按边界截断
        assertEquals("100.0%", TypingStatsText.percentOneDecimal(1.5))
        assertEquals("0.0%", TypingStatsText.percentOneDecimal(-0.2))
    }

    @Test
    fun comboDetailShowsFirstPickRateWithOneDecimal() {
        val counts = LongArray(TypingStatsData.Combo.SIZE)
        counts[TypingStatsData.Combo.PICKS] = 20
        counts[TypingStatsData.Combo.FIRST_PICKS] = 15
        val combo = TypingStatsData.ComboStats("kb/zh/t9", "九键", counts)
        assertTrue(TypingStatsText.comboDetail(combo).contains("首选 75.0%"))
    }
}
