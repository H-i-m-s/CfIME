package com.kingzcheung.xime.stats

import com.kingzcheung.xime.stats.TypingStatsData.Day
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 语音统计的数据层：按天/按小时/按来源记，以及分视图取数和存盘。 */
class TypingStatsVoiceDataTest {
    @Test
    fun voiceIsRecordedByDayHourAndRoute() {
        val data = TypingStatsData()
        // CHARS 由调用方记，语音的字也在里面；VOICE_CHARS 只算语音那一份。
        data.add(5, Day.CHARS, 100)
        data.addVoice(5, 9, 40, VoiceStatsRoute.LOCAL, 12_000)
        data.addVoice(5, 9, 10, VoiceStatsRoute.CLOUD, 3_000)
        assertEquals(100, data.chars(5, TypingStatsMode.ALL))
        assertEquals(50, data.chars(5, TypingStatsMode.VOICE))
        assertEquals(50, data.chars(5, TypingStatsMode.TYPING))
        assertEquals(50, data.days.getValue(5)[Day.VOICE_CHARS])
        assertEquals(15_000, data.days.getValue(5)[Day.VOICE_MS])
        assertEquals(50, data.voiceHours[9])
        assertEquals(0, data.voiceHours[10])
        assertEquals(15_000, data.voiceMs())
        assertEquals(15_000, data.voiceMs(5))
        assertEquals(0, data.voiceMs(6))
        assertEquals(listOf("local", "cloud"), data.voiceRouteList().map { it.id })
    }

    @Test
    fun zeroVoiceRecordIsIgnored() {
        val data = TypingStatsData()
        data.addVoice(5, 9, 0, VoiceStatsRoute.LOCAL, 0)
        assertTrue(data.voiceRoutes.isEmpty())
        assertEquals(0, data.voiceMs())
        assertTrue(data.days.isEmpty())
    }

    @Test
    fun cumulativeVoiceUsesSourceTotalWhileSpeedUsesVoiceColumns() {
        val data = TypingStatsData()
        data.add(1, Day.CHARS, 30)
        // 本版之前的语音只记在输入方式的总和里，没有单独的字数和时长。
        data.sources[TypingStatsData.Source.VOICE.ordinal] = 30
        assertEquals(30, data.cumulativeChars(TypingStatsMode.VOICE))
        assertEquals(30, data.cumulativeChars(TypingStatsMode.TYPING))
        assertEquals(30, data.cumulativeChars(TypingStatsMode.ALL))
        assertNull(data.voiceSpeed())
    }

    @Test
    fun typingHoursDropVoiceHours() {
        val data = TypingStatsData()
        data.hours[8] = 60
        data.hours[20] = 5
        data.addVoice(1, 8, 40, VoiceStatsRoute.CLOUD, 9_000)
        data.addVoice(1, 20, 10, VoiceStatsRoute.CLOUD, 9_000)
        assertEquals(60, data.hoursFor(TypingStatsMode.ALL)[8])
        assertEquals(20, data.hoursFor(TypingStatsMode.TYPING)[8])
        // 20 点只有 5 个字，扣完归 0，不出现负数
        assertEquals(0, data.hoursFor(TypingStatsMode.TYPING)[20])
        assertEquals(40, data.hoursFor(TypingStatsMode.VOICE)[8])
        assertEquals(10, data.hoursFor(TypingStatsMode.VOICE)[20])
        assertEquals(0, data.hoursFor(TypingStatsMode.VOICE)[0])
    }

    @Test
    fun voiceSpeedNeedsEnoughCharsAndTime() {
        val data = TypingStatsData()
        data.addVoice(1, 10, 20, VoiceStatsRoute.LOCAL, 20_000)
        assertEquals(60L, data.voiceSpeed())
        assertEquals(60L, data.voiceSpeed(1))
        // 说话不到 5 秒的那天不出速度，但累计里照样算字数
        data.addVoice(2, 10, 30, VoiceStatsRoute.LOCAL, 4_999)
        assertNull(data.voiceSpeed(2))
        assertEquals(120L, data.voiceSpeed())
        val few = TypingStatsData()
        few.addVoice(1, 10, 9, VoiceStatsRoute.LOCAL, 60_000)
        assertNull(few.voiceSpeed())
        assertNull(few.voiceSpeed(1))
    }

    @Test
    fun voiceShareUsesSourceTotal() {
        val data = TypingStatsData()
        data.add(1, Day.CHARS, 80)
        data.sources[TypingStatsData.Source.VOICE.ordinal] = 20
        assertEquals(0.25, data.voiceShare()!!, 1e-9)
        val small = TypingStatsData()
        small.add(1, Day.CHARS, 19)
        small.sources[TypingStatsData.Source.VOICE.ordinal] = 5
        assertNull(small.voiceShare())
    }

    @Test
    fun voiceCountsSurviveEncodeDecode() {
        val data = TypingStatsData()
        data.add(500, Day.CHARS, 120)
        data.addVoice(500, 21, 30, VoiceStatsRoute.CLOUD, 8_000)
        data.addVoice(500, 21, 10, VoiceStatsRoute.plugin("acme.stt", "Acme\nCloud;STT"), 2_000)
        val text = data.encode()
        assertTrue(text.contains("vh="))
        assertTrue(text.contains("r/cloud="))
        val back = TypingStatsData.decode(text)
        assertEquals(text, back.encode())
        assertEquals(120, back.chars(500, TypingStatsMode.ALL))
        assertEquals(40, back.chars(500, TypingStatsMode.VOICE))
        assertEquals(40, back.voiceHours[21])
        assertEquals(10_000, back.voiceMs())
        assertEquals("cloud", back.voiceRouteList().first().id)
        val plugin = back.voiceRoutes.getValue("plugin:acme.stt")
        assertEquals("Acme Cloud STT", plugin.label)
        assertEquals(10, plugin.chars)
        assertEquals(2_000, plugin.ms)
        assertEquals(1, plugin.days)
        assertEquals(500, plugin.lastDay)
    }

    @Test
    fun oldFileWithoutVoiceLinesStillReads() {
        val back = TypingStatsData.decode("v=1\ntotal=100,5\nd500=100,5\n")
        assertEquals(100, back.chars(500, TypingStatsMode.ALL))
        assertEquals(0, back.chars(500, TypingStatsMode.VOICE))
        assertEquals(100, back.chars(500, TypingStatsMode.TYPING))
        assertEquals(0, back.voiceMs())
        assertNull(back.voiceSpeed())
        assertEquals(0, back.voiceHours.sum())
        assertTrue(back.voiceRoutes.isEmpty())
        // 空 id 的 r/ 行跳过
        assertTrue(TypingStatsData.decode("r/=1,2,3,4;x\n").voiceRoutes.isEmpty())
    }

    @Test
    fun mergeKeepsVoiceRoutesAndCountsDaysOnce() {
        val stored = TypingStatsData().apply {
            add(7, Day.CHARS, 10)
            addVoice(7, 9, 10, VoiceStatsRoute.LOCAL, 5_000)
        }
        val fresh = TypingStatsData().apply {
            add(7, Day.CHARS, 5)
            addVoice(7, 9, 5, VoiceStatsRoute.LOCAL, 3_000)
        }
        val merged = stored.plus(fresh)
        val route = merged.voiceRoutes.getValue("local")
        assertEquals(15, route.chars)
        assertEquals(8_000, route.ms)
        assertEquals(1, route.days)      // 同一天只算一次
        assertEquals(7, route.lastDay)
        assertEquals(15, merged.voiceHours[9])
        assertEquals(15, merged.chars(7, TypingStatsMode.VOICE))

        // 换了另一天：天数照加，名字用后一份的
        val other = TypingStatsData().apply { addVoice(8, 9, 20, VoiceStatsRoute("local", "本机"), 6_000) }
        val merged2 = merged.plus(other)
        val route2 = merged2.voiceRoutes.getValue("local")
        assertEquals("本机", route2.label)
        assertEquals(35, route2.chars)
        assertEquals(2, route2.days)
        assertEquals(8, route2.lastDay)
        assertEquals(35, merged2.voiceHours[9])
    }

    @Test
    fun pluginRouteCleansIdAndLabel() {
        val route = VoiceStatsRoute.plugin("acme stt/v2中文", "  Acme;云\n识别  ")
        assertEquals("plugin:acme_stt_v2__", route.id)
        assertEquals("Acme 云 识别", route.label)
        val unnamed = VoiceStatsRoute.plugin("", "")
        assertEquals("plugin:unnamed", unnamed.id)
        assertEquals("插件", unnamed.label)
        assertEquals(40, VoiceStatsRoute.plugin("p", "字".repeat(50)).label.length)
    }

    @Test
    fun modeCyclesAndBestDayAndStreakFollowTheView() {
        assertEquals(TypingStatsMode.TYPING, TypingStatsMode.ALL.next())
        assertEquals(TypingStatsMode.VOICE, TypingStatsMode.TYPING.next())
        assertEquals(TypingStatsMode.ALL, TypingStatsMode.VOICE.next())
        val data = TypingStatsData()
        data.add(8, Day.CHARS, 60); data.addVoice(8, 9, 60, VoiceStatsRoute.LOCAL, 60_000)
        data.add(9, Day.CHARS, 100); data.addVoice(9, 9, 10, VoiceStatsRoute.LOCAL, 10_000)
        assertEquals(100, data.bestDayCharsFor(TypingStatsMode.ALL))
        assertEquals(90, data.bestDayCharsFor(TypingStatsMode.TYPING))
        assertEquals(60, data.bestDayCharsFor(TypingStatsMode.VOICE))
        assertEquals(2, data.streak(TypingStatsMode.VOICE, 9))
        assertEquals(1, data.streak(TypingStatsMode.TYPING, 9))
    }
}
