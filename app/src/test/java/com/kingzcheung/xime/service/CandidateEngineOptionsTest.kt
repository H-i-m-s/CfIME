package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 第 4 单：推给引擎的候选选项组装是纯函数，用金样列表锁定顺序、条件与极性。 */
class CandidateEngineOptionsTest {
    private fun input(
        mixedInput: Boolean = true,
        traditional: Boolean = true,
        isCangjie: Boolean = false,
        isZhuyin: Boolean = false,
        datetime: Boolean = true,
        leftContextEnabled: Boolean = true,
        selectionBiasEnabled: Boolean = true,
        emoji: Boolean = true,
        emojiExpanded: Boolean = true,
        symbolNames: Boolean = true,
        chemicalFormulas: Boolean = true,
        greekLetters: Boolean = true,
        cylmAlternative: Boolean = false,
        persist: Boolean = false,
        rareChars: Boolean = true,
        japaneseKanji: Boolean = true,
        koreanHanja: Boolean = true,
        cantoneseChars: Boolean = true,
        neighbor: Boolean = true,
        typoOmission: Boolean = true,
        typoExtra: Boolean = true,
        typoSwap: Boolean = true,
        t9TypingCorrection: Boolean = true,
        lLetter: Boolean = true,
    ): CandidateEngineOptions.Input = CandidateEngineOptions.Input(
        mixedInput = mixedInput,
        traditional = traditional,
        isCangjie = isCangjie,
        isZhuyin = isZhuyin,
        datetime = datetime,
        leftContextEnabled = leftContextEnabled,
        selectionBiasEnabled = selectionBiasEnabled,
        emoji = emoji,
        emojiExpanded = emojiExpanded,
        symbolNames = symbolNames,
        chemicalFormulas = chemicalFormulas,
        greekLetters = greekLetters,
        cylmAlternative = cylmAlternative,
        persist = persist,
        rareChars = rareChars,
        japaneseKanji = japaneseKanji,
        koreanHanja = koreanHanja,
        cantoneseChars = cantoneseChars,
        neighbor = neighbor,
        typoOmission = typoOmission,
        typoExtra = typoExtra,
        typoSwap = typoSwap,
        t9TypingCorrection = t9TypingCorrection,
        lLetter = lLetter,
    )

    private fun byName(options: List<Pair<String, Boolean>>): Map<String, Boolean> = options.toMap()

    @Test fun defaultLikeAllOnInputProducesExactExpectedListInOrder() {
        // 普通方案、不落盘、不开备选纠错：输出 23 项，顺序与极性逐项固定
        val actual = CandidateEngineOptions.build(input())
        val expected = listOf(
            "cyime_mixed_input" to true,
            "traditionalization" to true,
            "_cyime_datetime_off" to false,
            "_cyime_left_context_off" to false,
            "_cyime_selection_bias_off" to false,
            "emoji" to true,
            "_cyime_emoji_expanded_off" to false,
            "cyime_symbol_names" to true,
            "cyime_chemical_formulas" to true,
            "cyime_greek_letters" to true,
            "cyime_rare_chars" to true,
            "cyime_japanese_kanji" to true,
            "cyime_korean_hanja" to true,
            "cyime_cantonese_chars" to true,
            "_cyime_digit_tap_off" to false,
            "_cyime_digit_swap_off" to false,
            "_cyime_digit_omission_off" to false,
            "cyime_t9_typing_correction" to true,
            "_cyime_pause_omission_off" to false,
            "_cyime_pause_extra_off" to false,
            "_cyime_pause_swap_off" to false,
            "_cyime_merged_neighbor_off" to false,
            "_cyime_l_letter" to true,
        )
        assertEquals(expected, actual)
    }

    @Test fun offPolarityFlagsInvertOnlyTheirOwnFlags() {
        // 全关输入：非反相开关跟着 false，带 _off 的全部反相成 true
        val allOff = CandidateEngineOptions.build(
            input(
                mixedInput = false, traditional = false, datetime = false, leftContextEnabled = false,
                selectionBiasEnabled = false, emoji = false, emojiExpanded = false, symbolNames = false,
                chemicalFormulas = false, greekLetters = false, rareChars = false, japaneseKanji = false,
                koreanHanja = false, cantoneseChars = false, neighbor = false, typoOmission = false,
                typoExtra = false, typoSwap = false, t9TypingCorrection = false, lLetter = false,
            ),
        )
        val offFlags = listOf(
            "_cyime_datetime_off", "_cyime_left_context_off", "_cyime_selection_bias_off",
            "_cyime_emoji_expanded_off", "_cyime_digit_tap_off", "_cyime_digit_swap_off",
            "_cyime_digit_omission_off", "_cyime_pause_omission_off", "_cyime_pause_extra_off",
            "_cyime_pause_swap_off", "_cyime_merged_neighbor_off",
        )
        val plainFlags = listOf(
            "cyime_mixed_input", "traditionalization", "emoji", "cyime_symbol_names", "cyime_chemical_formulas",
            "cyime_greek_letters", "cyime_rare_chars", "cyime_japanese_kanji", "cyime_korean_hanja",
            "cyime_cantonese_chars", "cyime_t9_typing_correction", "_cyime_l_letter",
        )
        assertEquals(offFlags.size + plainFlags.size, allOff.size)
        for (name in offFlags) assertEquals("全关时反相选项应为 true：$name", true, byName(allOff).getValue(name))
        for (name in plainFlags) assertEquals("全关时正向选项应为 false：$name", false, byName(allOff).getValue(name))

        // 邻键纠错关、漏键纠错开：九键漏键纠错不乘邻键总开关，仍开着；双拼停顿漏键同样不乘邻键，也开着
        val neighborOffTypoOn = byName(CandidateEngineOptions.build(input(neighbor = false, typoOmission = true)))
        assertEquals(true, neighborOffTypoOn.getValue("_cyime_digit_tap_off"))
        assertEquals(true, neighborOffTypoOn.getValue("_cyime_digit_swap_off"))
        assertEquals(false, neighborOffTypoOn.getValue("_cyime_digit_omission_off"))
        assertEquals(false, neighborOffTypoOn.getValue("_cyime_pause_omission_off"))
        // 多键、打反两种双拼停顿纠错要邻键纠错开着
        assertEquals(true, neighborOffTypoOn.getValue("_cyime_pause_extra_off"))
        assertEquals(true, neighborOffTypoOn.getValue("_cyime_pause_swap_off"))
        assertEquals(true, neighborOffTypoOn.getValue("_cyime_merged_neighbor_off"))

        // 邻键纠错关且漏键纠错也关：两项漏键选项都关掉
        val neighborOffTypoOff = byName(CandidateEngineOptions.build(input(neighbor = false, typoOmission = false)))
        assertEquals(true, neighborOffTypoOff.getValue("_cyime_digit_omission_off"))
        assertEquals(true, neighborOffTypoOff.getValue("_cyime_pause_omission_off"))

        // 逐项单独翻一个开关：只有它自己的选项变化，其余与全开基准一致
        val baseline = byName(CandidateEngineOptions.build(input()))
        val singleFlips = listOf(
            Triple("datetime", input(datetime = false), "_cyime_datetime_off"),
            Triple("leftContextEnabled", input(leftContextEnabled = false), "_cyime_left_context_off"),
            Triple("selectionBiasEnabled", input(selectionBiasEnabled = false), "_cyime_selection_bias_off"),
            Triple("emojiExpanded", input(emojiExpanded = false), "_cyime_emoji_expanded_off"),
        )
        for ((label, flippedInput, changedOption) in singleFlips) {
            val flipped = byName(CandidateEngineOptions.build(flippedInput))
            val expected = baseline.toMutableMap()
            expected[changedOption] = true
            assertEquals("只有 $changedOption 应该变：$label", expected, flipped)
        }
    }

    @Test fun schemeAndPersistConditionalsMatchLegacyRules() {
        assertEquals(setOf("traditionalization", "emoji"), CandidateEngineOptions.PERSISTED_IN_USER_CONFIG)

        // 普通方案：不出 simplification、zh_tw、zhuyin_simplified
        val plain = byName(CandidateEngineOptions.build(input()))
        assertFalse("simplification" in plain)
        assertFalse("zh_tw" in plain)
        assertFalse("zhuyin_simplified" in plain)

        // 仓颉：紧跟 traditionalization 多一项 simplification，取值是「不转简」
        val cangjieTraditional = CandidateEngineOptions.build(input(isCangjie = true, traditional = true))
        assertEquals(24, cangjieTraditional.size)
        assertEquals("traditionalization", cangjieTraditional[1].first)
        assertEquals("simplification" to false, cangjieTraditional[2])
        assertFalse("zh_tw" in byName(cangjieTraditional))
        val cangjieSimplified = byName(CandidateEngineOptions.build(input(isCangjie = true, traditional = false)))
        assertEquals(true, cangjieSimplified.getValue("simplification"))

        // 注音：紧跟 traditionalization 多 zh_tw（恒为 true）与 zhuyin_simplified（跟繁体输出取反）
        val zhuyinTraditional = CandidateEngineOptions.build(input(isZhuyin = true, traditional = true))
        assertEquals(25, zhuyinTraditional.size)
        assertEquals("traditionalization", zhuyinTraditional[1].first)
        assertEquals("zh_tw" to true, zhuyinTraditional[2])
        assertEquals("zhuyin_simplified" to false, zhuyinTraditional[3])
        assertFalse("simplification" in byName(zhuyinTraditional))
        val zhuyinSimplified = byName(CandidateEngineOptions.build(input(isZhuyin = true, traditional = false)))
        assertEquals(true, zhuyinSimplified.getValue("zh_tw"))
        assertEquals(true, zhuyinSimplified.getValue("zhuyin_simplified"))

        // 全拼长句备选：cylmAlternative=false 且 persist=false 时不出；任一为真都出，值跟 cylmAlternative
        assertFalse("cyime_cylm_alternative" in byName(CandidateEngineOptions.build(input(cylmAlternative = false, persist = false))))
        assertEquals(false, byName(CandidateEngineOptions.build(input(cylmAlternative = false, persist = true))).getValue("cyime_cylm_alternative"))
        assertEquals(true, byName(CandidateEngineOptions.build(input(cylmAlternative = true, persist = false))).getValue("cyime_cylm_alternative"))
        assertEquals(true, byName(CandidateEngineOptions.build(input(cylmAlternative = true, persist = true))).getValue("cyime_cylm_alternative"))
        // 落盘时该项位置与旧逻辑一致：在希腊字母之后、生僻字之前
        val persisted = CandidateEngineOptions.build(input(persist = true)).map { it.first }
        assertEquals("cyime_greek_letters", persisted[persisted.indexOf("cyime_cylm_alternative") - 1])
        assertEquals("cyime_rare_chars", persisted[persisted.indexOf("cyime_cylm_alternative") + 1])
    }

    @Test fun allEmittedOptionNamesAreUniqueWithinEveryMode() {
        assertEquals(23, CandidateEngineOptions.build(input()).size)
        assertEquals(24, CandidateEngineOptions.build(input(persist = true)).size)
        assertEquals(24, CandidateEngineOptions.build(input(isCangjie = true)).size)
        assertEquals(25, CandidateEngineOptions.build(input(isZhuyin = true)).size)
        assertEquals(26, CandidateEngineOptions.build(input(isZhuyin = true, persist = true)).size)
        assertEquals(27, CandidateEngineOptions.build(input(isCangjie = true, isZhuyin = true, persist = true)).size)

        val modes = listOf(
            input(),
            input(isCangjie = true, traditional = false),
            input(isZhuyin = true, traditional = false),
            input(isCangjie = true, isZhuyin = true),
            input(persist = true, cylmAlternative = true),
            input(
                mixedInput = false, traditional = false, datetime = false, leftContextEnabled = false,
                selectionBiasEnabled = false, emoji = false, emojiExpanded = false, symbolNames = false,
                chemicalFormulas = false, greekLetters = false, rareChars = false, japaneseKanji = false,
                koreanHanja = false, cantoneseChars = false, neighbor = false, typoOmission = false,
                typoExtra = false, typoSwap = false, t9TypingCorrection = false, lLetter = false,
            ),
        )
        for (mode in modes) {
            val names = CandidateEngineOptions.build(mode).map { it.first }
            assertEquals("选项名重复：$names", names.distinct().size, names.size)
            assertTrue(names.isNotEmpty())
        }
    }
}
