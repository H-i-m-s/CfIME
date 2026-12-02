package com.kingzcheung.xime.stats

/**
 * 速度卡上的一行：名字、速度（没有就算「—」）、小字、字数，以及这一行在本卡里占的比例。
 * 页面、分享文字、分享图片都从这一份行取数，卡片上有什么，分享就有什么。纯 Kotlin，电脑上能测。
 */
data class SpeedRow(
    val label: String,
    val speedText: String,
    val detail: String,
    val chars: Long,
    /** 本行字数占本卡字数最多那行的比例（0..1），比例条就按它画。 */
    val ratio: Double,
)

/** 比例条最短也留一点，免得字数很少的行看着像没有。页面和分享图片用同一个值。 */
const val SPEED_BAR_MIN_RATIO = 0.02

/** 卡片的区块标题。 */
fun speedRowsTitle(mode: TypingStatsMode): String = when (mode) {
    TypingStatsMode.VOICE -> "语音来源速度"
    else -> "各输入方式速度"
}

/** 卡片底部的口径说明：字数怎么数、速度按什么算。页面、分享文字、分享图片共用这一句。 */
fun speedRowsCaption(mode: TypingStatsMode): String = when (mode) {
    TypingStatsMode.ALL ->
        "字数：上屏的字，含标点、语音、手写，删掉的不扣；粘贴和一下出一大段的（插件、翻译、短语、分词）不算。" +
            "速度：只算按键打出的字，按一下最多算两个，语音按说话时长另算；停顿超过 5 秒不计时；英文按字母另算。" +
            "最快：连续打满 1 分钟、30 个字，超过 300 字/分不算。"
    TypingStatsMode.TYPING ->
        "字数：上屏的字，含标点、手写，删掉的不扣；粘贴和一下出一大段的（插件、翻译、短语、分词）不算。" +
            "速度：只算按键打出的字，按一下最多算两个；停顿超过 5 秒不计时；英文按字母另算。" +
            "最快：连续打满 1 分钟、30 个字，超过 300 字/分不算。"
    TypingStatsMode.VOICE -> "语速按连续说话时长计算；字数是语音上屏的字。"
}

/** 一行都没有时卡片上写的话，分享也写这一句。 */
fun speedRowsEmpty(mode: TypingStatsMode): String =
    if (mode == TypingStatsMode.VOICE) "暂无语音记录。" else "暂无数据。按语言、方案、布局分别统计。"

/**
 * 这张卡在各视图下显示的行：全部和打字按「语言 · 方案 · 布局」分，语音按语音来源分，字多的在前。
 * 不按字数剔除、不按行数截断：页面和分享看到的是同一份。
 */
fun speedRows(stats: TypingStatsData, mode: TypingStatsMode): List<SpeedRow> {
    val rows = when (mode) {
        TypingStatsMode.ALL -> stats.comboList().map { c ->
            // 「语音」那一行不走组合的连续打字计数，用整体语速。
            val speed = if (c.id == TypingStatsCombo.VOICE.id) stats.voiceSpeed()?.let { "$it 字/分" }
                else TypingStatsText.speedText(c)
            speedRow(c.label, speed, TypingStatsText.comboDetail(c), c.chars)
        }
        TypingStatsMode.TYPING -> stats.comboList().filter { it.id != TypingStatsCombo.VOICE.id }.map { c ->
            speedRow(c.label, TypingStatsText.speedText(c), TypingStatsText.comboDetail(c), c.chars)
        }
        TypingStatsMode.VOICE -> stats.voiceRouteList().map { r ->
            speedRow(r.label, TypingStatsData.voiceSpeedOf(r.chars, r.ms)?.let { "$it 字/分" },
                "使用 ${r.days} 天 · ${TypingStatsText.count(r.chars)} 字", r.chars)
        }
    }
    val max = rows.maxOfOrNull { it.chars }?.coerceAtLeast(1) ?: 1
    return rows.map { it.copy(ratio = it.chars.toDouble() / max) }
}

private fun speedRow(label: String, speed: String?, detail: String, chars: Long): SpeedRow =
    SpeedRow(label, speed ?: "—", detail, chars, ratio = 0.0)
