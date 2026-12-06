package com.kingzcheung.xime.stats

import com.kingzcheung.xime.stats.TypingStatsData.Combo
import com.kingzcheung.xime.stats.TypingStatsData.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingStatsComboTest {
    private fun combo(source: Source = Source.PINYIN, lang: String = "zh", langName: String = "中文",
        scheme: String = "pinyin", schemeName: String = "拼音", layout: String = "qwerty", layoutName: String = "26键",
        custom: Boolean = false, direct: Boolean = false, hardware: Boolean = false, ascii: Boolean = false) =
        TypingStatsCombo.of(source, lang, langName, scheme, schemeName, layout, layoutName, custom, direct, hardware, ascii)

    @Test
    fun combosSeparateLanguageSchemeAndLayout() {
        assertEquals(TypingStatsCombo("kb/zh/pinyin/qwerty", "中文 · 拼音 · 26键"), combo())
        assertEquals(TypingStatsCombo("kb/zh/pinyin/t9", "中文 · 拼音 · 九键"), combo(Source.T9, layout = "t9", layoutName = "九键"))
        assertEquals("kb/zh/pinyin/qwerty_14", combo(layout = "qwerty_14", layoutName = "14键").id)
        // 九键双拼和 26 键双拼是两种
        assertEquals("kb/zh/double_pinyin/t9", combo(Source.T9, scheme = "double_pinyin", schemeName = "双拼", layout = "t9", layoutName = "九键").id)
        assertEquals("kb/zh/double_pinyin/qwerty", combo(Source.DOUBLE_PINYIN, scheme = "double_pinyin", schemeName = "双拼").id)
        // 各语言自己的 26 键合成一种；英文、西班牙语不写方案
        assertEquals(TypingStatsCombo("kb/en/direct/qwerty", "英文 · 26键"),
            combo(Source.ENGLISH, "en", "英文", "direct", "直接输入", "qwerty_en", direct = true))
        assertEquals("kb/es/direct/qwerty", combo(Source.ENGLISH, "es", "西班牙语", "direct", "直接输入", "qwerty_spanish", direct = true).id)
        // 内置字母布局记名字
        assertEquals(TypingStatsCombo("kb/en/direct/colemak", "英文 · Colemak"),
            combo(Source.ENGLISH, "en", "英文", "direct", "直接输入", "colemak", "Colemak", direct = true))
    }

    @Test
    fun userNamedLayoutsVoiceHandwritingAndHardwareKeyboard() {
        assertEquals(TypingStatsCombo("kb/zh/double_pinyin/custom", "中文 · 双拼 · 自定义布局"),
            combo(scheme = "double_pinyin", schemeName = "双拼", layout = "custom_pinyin_0123", layoutName = "我的秘密布局", custom = true))
        assertEquals(TypingStatsCombo.VOICE, combo(Source.VOICE))
        assertEquals(TypingStatsCombo("hand/zh", "中文 · 手写"), combo(Source.HANDWRITING, layout = "handwriting"))
        assertEquals(TypingStatsCombo("hw/zh/pinyin", "中文 · 拼音 · 实体键盘"), combo(hardware = true))
        assertEquals(TypingStatsCombo("hw/en", "英文 · 实体键盘"), combo(Source.ENGLISH, "en", "英文", "direct", "直接输入", direct = true, hardware = true))
        // 中文里切到英文打的字母记到「英文」那一行（和英文键盘同一行），不算中文字
        assertEquals(TypingStatsCombo("kb/en/direct/qwerty_14", "英文 · 14键"),
            combo(Source.ENGLISH, scheme = "double_pinyin", schemeName = "双拼", layout = "qwerty_14", layoutName = "14键", ascii = true))
        assertEquals(TypingStatsCombo("kb/en/direct/qwerty", "英文 · 26键"), combo(Source.ENGLISH, ascii = true))
        assertEquals(TypingStatsCombo("hw/en", "英文 · 实体键盘"), combo(Source.ENGLISH, hardware = true, ascii = true))
        assertEquals("字母/分", TypingStatsCombo.speedUnit(combo(Source.ENGLISH, ascii = true).id))
        // id 里只留安全字符，存盘的一行不会被拆坏
        assertEquals("kb/zh/pinyin/a_b_c", combo(layout = "a=b\nc").id)
    }

    @Test
    fun comboCountsRoundTripAndMerge() {
        val data = TypingStatsData()
        val c = data.combo("kb/zh/pinyin/t9", "中文 · 拼音 · 九键")!!
        c.counts[Combo.CHARS] = 500; c.counts[Combo.TYPE_MS] = 600_000; c.counts[Combo.TYPE_CHARS] = 450
        data.markComboDay(c, 100); data.markComboDay(c, 100); data.markComboDay(c, 101)
        assertEquals(2, c.days)
        val back = TypingStatsData.decode(data.encode())
        assertEquals(data.encode(), back.encode())
        assertEquals("中文 · 拼音 · 九键", back.combos.getValue("kb/zh/pinyin/t9").label)
        assertEquals(45L, back.combos.getValue("kb/zh/pinyin/t9").speed())

        // 读盘前记下的新计数和盘上的旧计数同一天：天数不重复算
        val fresh = TypingStatsData()
        val f = fresh.combo("kb/zh/pinyin/t9", "中文 · 拼音 · 九键")!!
        f.counts[Combo.CHARS] = 20; fresh.markComboDay(f, 101)
        val merged = back.plus(fresh).combos.getValue("kb/zh/pinyin/t9")
        assertEquals(520, merged.chars)
        assertEquals(2, merged.days)
        assertEquals(101, merged.counts[Combo.LAST_DAY])
        val nextDay = TypingStatsData().apply { markComboDay(combo("kb/zh/pinyin/t9", "x")!!, 102) }
        assertEquals(3, back.plus(nextDay).combos.getValue("kb/zh/pinyin/t9").days)
    }

    @Test
    fun oldFilesWithoutCombosStillLoadAndBrokenComboLinesAreSkipped() {
        val back = TypingStatsData.decode("v=1\ntotal=5\nc/kb/zh/pinyin/qwerty=7,x;中文 · 拼音 · 26键\nc/=1;空")
        assertEquals(5, back.total[TypingStatsData.Day.CHARS])
        assertEquals(1, back.combos.size)
        assertEquals(7, back.combos.getValue("kb/zh/pinyin/qwerty").chars)
        assertTrue(TypingStatsData.decode("v=1\ntotal=5").combos.isEmpty())
    }

    @Test
    fun comboKindsAreCapped() {
        val data = TypingStatsData()
        repeat(TypingStatsData.MAX_COMBOS) { assertTrue(data.combo("kb/x/$it", "x") != null) }
        assertNull(data.combo("kb/x/extra", "x"))
        assertTrue(data.combo("kb/x/0", "x") != null)
    }

    private fun sampleStats(): TypingStatsData {
        val data = TypingStatsData()
        data.combo("kb/zh/pinyin/qwerty", "中文 · 拼音 · 26键")!!.apply {
            counts[Combo.CHARS] = 34_000; counts[Combo.TYPE_MS] = 60_000; counts[Combo.TYPE_CHARS] = 62
            counts[Combo.KEYS] = 300; counts[Combo.DELETES] = 20; counts[Combo.KEY_CHARS] = 100
            counts[Combo.DAYS] = 12
        }
        data.combo("kb/en/direct/qwerty", "英文 · 26键")!!.apply {
            counts[Combo.CHARS] = 2_000; counts[Combo.TYPE_MS] = 60_000; counts[Combo.TYPE_CHARS] = 180; counts[Combo.DAYS] = 3
        }
        data.combo("voice", "语音")!!.apply { counts[Combo.CHARS] = 900; counts[Combo.DAYS] = 2 }
        data.combo("kb/zh/pinyin/t9", "中文 · 拼音 · 九键")!!.apply { counts[Combo.CHARS] = 5 }
        return data
    }

    /** 一行在分享文字里应当写成的一句话，和卡片上那一行的四个元素一一对应。 */
    private fun expectedLine(r: SpeedRow): String =
        "${r.label}：${r.speedText}，${r.detail.replace(" · ", "，")}，占比 ${Math.round(r.ratio * 100)}%"

    @Test
    fun shareTextHasOnlyBuiltInNamesAndNumbers() {
        val text = TypingStatsText.shareText(sampleStats(), "手机", "1.15.40", TypingStatsMode.ALL)
        assertEquals("""
            我的 CfIME 打字速度(手机)
            各输入方式速度
            中文 · 拼音 · 26键：62 字/分，码长 2.8，使用 12 天，3.4 万 字，占比 100%
            英文 · 26键：180 字母/分，使用 3 天，2,000 字母，占比 6%
            语音：—，使用 2 天，900 字，占比 3%
            中文 · 拼音 · 九键：—，使用 0 天，5 字，占比 0%
            ${speedRowsCaption(TypingStatsMode.ALL)}
            仅含统计数字，不含输入内容 · CfIME 1.15.40
        """.trimIndent(), text)
        // 字少的行也照样列出来，分享不再按字数剔除
        assertTrue(text.contains("中文 · 拼音 · 九键：—，使用 0 天，5 字，占比 0%"))
        // 打字视图不带语音那一行
        assertFalse(TypingStatsText.shareText(sampleStats(), "手机", "1", TypingStatsMode.TYPING).contains("语音："))
    }

    @Test
    fun shareTextLinesMatchCardRowsInEveryMode() {
        val data = sampleStats()
        for (mode in TypingStatsMode.entries) {
            val rows = speedRows(data, mode)
            val lines = TypingStatsText.shareText(data, "手机", "1.15.40", mode).lines()
            assertEquals("我的 CfIME 打字速度(手机)", lines.first())
            assertEquals(speedRowsTitle(mode), lines[1])
            assertEquals("仅含统计数字，不含输入内容 · CfIME 1.15.40", lines.last())
            if (rows.isEmpty()) {
                assertEquals(4, lines.size)
                assertEquals(speedRowsEmpty(mode), lines[2])
            } else {
                assertEquals(rows.size + 4, lines.size)
                rows.forEachIndexed { i, r -> assertEquals(expectedLine(r), lines[2 + i]) }
                assertEquals(speedRowsCaption(mode), lines[lines.size - 2])
            }
        }
    }

    @Test
    fun allModeVoiceRowCarriesOverallVoiceSpeed() {
        val data = TypingStatsData()
        data.add(100, TypingStatsData.Day.VOICE_CHARS, 600)
        data.add(100, TypingStatsData.Day.VOICE_MS, 60_000)
        data.combo("voice", "语音")!!.counts[Combo.CHARS] = 600
        assertEquals(600L, data.voiceSpeed())
        val row = speedRows(data, TypingStatsMode.ALL).single()
        assertEquals("语音", row.label)
        assertEquals("600 字/分", row.speedText)
        assertTrue(TypingStatsText.shareText(data, "手机", "1", TypingStatsMode.ALL).contains("语音：600 字/分"))
    }

    @Test
    fun shareTextOnEmptyDataWritesTheCardEmptyText() {
        val empty = TypingStatsData()
        assertEquals(listOf("我的 CfIME 打字速度(手机)", "各输入方式速度",
            "暂无数据。按语言、方案、布局分别统计。", "仅含统计数字，不含输入内容 · CfIME 1"),
            TypingStatsText.shareText(empty, "手机", "1", TypingStatsMode.ALL).lines())
        val voice = TypingStatsText.shareText(empty, "手机", "1", TypingStatsMode.VOICE).lines()
        assertEquals("语音来源速度", voice[1])
        assertEquals("暂无语音记录。", voice[2])
    }

    @Test
    fun speedRowsKeepEveryRowAndMeasureRatioAgainstLargestRow() {
        val data = TypingStatsData()
        repeat(12) { i -> data.combo("kb/x/$i", "行$i")!!.counts[Combo.CHARS] = i * 10L + 1 }
        val rows = speedRows(data, TypingStatsMode.TYPING)
        assertEquals(12, rows.size)
        assertEquals("行11", rows.first().label)
        assertEquals("行0", rows.last().label)
        assertEquals(1.0, rows.first().ratio, 1e-9)
        assertEquals(1.0 / 111, rows.last().ratio, 1e-9)
        assertTrue(TypingStatsText.shareText(data, "手机", "1", TypingStatsMode.TYPING).contains("行0："))
    }

    @Test
    fun voiceModeListsEveryVoiceRouteWithItsOwnSpeed() {
        val data = TypingStatsData()
        data.addVoice(100, 9, 600, VoiceStatsRoute.plugin("stt_a", "某插件"), 60_000)
        data.addVoice(100, 9, 40, VoiceStatsRoute.LOCAL, 10_000)
        val rows = speedRows(data, TypingStatsMode.VOICE)
        assertEquals(listOf("某插件", "本地"), rows.map { it.label })
        assertEquals(listOf("600 字/分", "240 字/分"), rows.map { it.speedText })
        assertEquals(listOf("使用 1 天 · 600 字", "使用 1 天 · 40 字"), rows.map { it.detail })
        assertEquals(1.0, rows[0].ratio, 1e-9)
        assertEquals(40.0 / 600, rows[1].ratio, 1e-9)
        val lines = TypingStatsText.shareText(data, "手机", "1", TypingStatsMode.VOICE).lines()
        assertEquals("某插件：600 字/分，使用 1 天，600 字，占比 100%", lines[2])
        assertEquals("某插件：600 字/分，使用 1 天，600 字，占比 100%", expectedLine(rows[0]))
        assertEquals("语速按连续说话时长计算；字数是语音上屏的字。", lines[lines.size - 2])
    }
}
