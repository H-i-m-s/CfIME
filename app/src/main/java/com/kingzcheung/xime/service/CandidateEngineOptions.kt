package com.kingzcheung.xime.service

/**
 * 输入法推给 Rime 引擎的候选选项组装：纯数据进、有序选项表出，不碰 Context、偏好与引擎。
 *
 * 选项名里带 `_off` 的取反：选项为真表示关掉对应的引擎能力（详见各调用处注释与引擎补丁）。
 * 名称与极性是引擎侧约定（lua 与 native 补丁按名字读），改动必须同步引擎那边。
 */
internal object CandidateEngineOptions {
    /** 由设置页开关决定、且要同步进 librime user.yaml（var/option/<name>）的方案开关。 */
    val PERSISTED_IN_USER_CONFIG: Set<String> = setOf("traditionalization", "emoji")

    /** 组装所需的全部开关取值，由调用方从偏好与界面状态读出。 */
    data class Input(
        val mixedInput: Boolean,
        val traditional: Boolean,
        val isCangjie: Boolean,
        val isZhuyin: Boolean,
        val datetime: Boolean,
        val leftContextEnabled: Boolean,
        val selectionBiasEnabled: Boolean,
        val emoji: Boolean,
        val emojiExpanded: Boolean,
        val symbolNames: Boolean,
        val chemicalFormulas: Boolean,
        val greekLetters: Boolean,
        val cylmAlternative: Boolean,
        val persist: Boolean,
        val rareChars: Boolean,
        val japaneseKanji: Boolean,
        val koreanHanja: Boolean,
        val cantoneseChars: Boolean,
        val neighbor: Boolean,
        val typoOmission: Boolean,
        val typoExtra: Boolean,
        val typoSwap: Boolean,
        val t9TypingCorrection: Boolean,
        val lLetter: Boolean,
    )

    fun build(input: Input): List<Pair<String, Boolean>> = buildList {
        add("cyime_mixed_input" to input.mixedInput)
        add("traditionalization" to input.traditional)
        // 仓颉码表本身是繁体，反过来用 simplification（开着繁体就不转简体）。
        if (input.isCangjie) add("simplification" to !input.traditional)
        if (input.isZhuyin) {
            add("zh_tw" to true) // 声调表使用台湾字形，简体输出在声调筛选后转换。
            add("zhuyin_simplified" to !input.traditional) // 注音也跟「繁体输出」：关时转简体。
        }
        add("_cyime_datetime_off" to !input.datetime)
        // 「候选按前文排序」「候选随选择调整」「扩充候选表情」是引擎运行时开关，不写 user.yaml，不换方案。
        add("_cyime_left_context_off" to !input.leftContextEnabled)
        add("_cyime_selection_bias_off" to !input.selectionBiasEnabled)
        add("emoji" to input.emoji)
        add("_cyime_emoji_expanded_off" to !input.emojiExpanded)
        add("cyime_symbol_names" to input.symbolNames)
        add("cyime_chemical_formulas" to input.chemicalFormulas)
        add("cyime_greek_letters" to input.greekLetters)
        if (input.persist || input.cylmAlternative) add("cyime_cylm_alternative" to input.cylmAlternative)
        add("cyime_rare_chars" to input.rareChars)
        // 日文汉字、韩文汉字、粤语字，同一个 lua 按各自的选项查各自的表。
        add("cyime_japanese_kanji" to input.japaneseKanji)
        add("cyime_korean_hanja" to input.koreanHanja)
        add("cyime_cantonese_chars" to input.cantoneseChars)
        // 九键停一下后的数字纠错跟「拼音纠错」的开关走：点按、顺序纠错受邻键纠错总开关约束，漏键纠错不乘邻键（和双拼停顿漏键一样）。选项为真 = 关。
        add("_cyime_digit_tap_off" to !input.neighbor)
        add("_cyime_digit_swap_off" to !(input.neighbor && input.typoSwap))
        add("_cyime_digit_omission_off" to !input.typoOmission)
        // 九键打字时纠错：选项为真 = 开，和上面几个反过来。
        add("cyime_t9_typing_correction" to input.t9TypingCorrection)
        // 双拼停一下后的纠错：少打一个键跟漏键纠错（不受邻键纠错约束）；同一键多按、两个键打反要先开邻键纠错。
        add("_cyime_pause_omission_off" to !input.typoOmission)
        add("_cyime_pause_extra_off" to !(input.neighbor && input.typoExtra))
        add("_cyime_pause_swap_off" to !(input.neighbor && input.typoSwap))
        // 14 键打字时的邻键纠错跟「邻键纠错」走。
        add("_cyime_merged_neighbor_off" to !input.neighbor)
        add("_cyime_l_letter" to input.lLetter)
    }
}
