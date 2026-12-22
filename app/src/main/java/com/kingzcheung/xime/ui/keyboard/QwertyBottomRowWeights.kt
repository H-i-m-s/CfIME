package com.kingzcheung.xime.ui.keyboard

internal data class QwertyBottomRowWeights(
    val mode: Float, val punctuation: Float, val space: Float, val language: Float, val enter: Float,
    /** 底排画几个模式键：标准档 !@# 与 123 各一个，紧凑档只剩一个 123。 */
    val modeCount: Int = 2,
) {
    val total: Float get() = mode * modeCount + punctuation + space + language + enter
    companion object {
        // 总权重10：逗号、地球各占1个字母键；符号/数字入口各加宽20%。
        val Standard = QwertyBottomRowWeights(1.2f, 1f, 3.9f, 1f, 1.7f)
        // 紧凑一行（「底部留白快捷按钮 › 紧凑一行」）：!@# 并入 123、不画语言切换键；
        // 123 与回车等宽（1.8），空格延长并在两侧保持对称居中，总重仍是 10。
        val Compact = QwertyBottomRowWeights(1.8f, 1f, 5.4f, 0f, 1.8f, modeCount = 1)
        val Legacy = QwertyBottomRowWeights(0.7f, 0.6f, 3f, 0.8f, 1.2f)
    }
}

// 以下两段与 Cj（ui/keyboard/QwertyBottomRowWeights.kt）同名定义一致，供 StudioKeyboardGeometry 底排对齐计算使用。
internal data class PanelAlignedBottomWeights(
    val symbol: Float,
    val number: Float,
    val comma: Float,
    val space: Float,
    val period: Float,
    val language: Float,
    val enter: Float,
)

/**
 * 与数字/符号面板底排同源对齐的 26 键 / 14 键底排权重：
 * - [panelInnerWidthDp] / [panelInnerHeightDp] 为数字/符号面板减去外边距与底边距后的真实内容区；
 * - [panelGutterDp] / [qwertyGutterDp] 用于两面板外边距不同（如 14 键或开启数字行）时仍按屏幕绝对边缘对齐；
 * - 返回的权重之和严格等于 1.0，避免因其余按键拥挤压缩对齐键导致漂移。
 */
internal fun resolveAlignedBottomRowWeights(
    bottom: QwertyBottomRowWeights,
    panelInnerWidthDp: Float,
    panelInnerHeightDp: Float,
    panelGutterDp: Float,
    qwertyInnerWidthDp: Float,
    qwertyGutterDp: Float,
    symbolVisible: Boolean,
    numberVisible: Boolean,
    commaVisible: Boolean,
    periodVisible: Boolean,
    languageVisible: Boolean,
    symbolAligned: Boolean,
    numberAligned: Boolean,
    enterAligned: Boolean,
    symbolScale: Float,
    numberScale: Float,
    commaScale: Float,
    periodScale: Float,
    languageScale: Float,
    enterScale: Float,
    spaceScale: Float = 1f,
): PanelAlignedBottomWeights {
    val safePanelW = panelInnerWidthDp.coerceAtLeast(1f)
    val safePanelH = panelInnerHeightDp.coerceAtLeast(1f)
    val panelCols = symbolGridGeometry(safePanelW, (safePanelH * 0.75f).coerceAtLeast(1f)).columns.toFloat()
    val compactBottom = panelCols <= 4f
    val baseModeWeight = if (compactBottom) 0.78f else 1f
    val baseEnterWeight = if (compactBottom) 0.84f else 1f
    val numberBottomCenter = if (compactBottom) {
        (panelCols - baseModeWeight * 2f - baseEnterWeight).coerceAtLeast(1.5f)
    } else {
        (panelCols - 3f).coerceAtLeast(1.5f)
    }
    val panelBottomTotal = baseModeWeight * 2f + baseEnterWeight + numberBottomCenter
    val modeCellDp = safePanelW * (baseModeWeight / panelBottomTotal)
    val enterCellDp = safePanelW * (baseEnterWeight / panelBottomTotal)
    val safeQwertyInner = qwertyInnerWidthDp.coerceAtLeast(1f)

    // 两侧贴边键按屏幕绝对边缘对齐，第 2 个键按面板单格宽度对齐。
    val edgeAlignFrac = ((panelGutterDp + modeCellDp - qwertyGutterDp) / safeQwertyInner).coerceIn(0.08f, 0.35f)
    val cellAlignFrac = (modeCellDp / safeQwertyInner).coerceIn(0.08f, 0.35f)
    val enterAlignFrac = ((panelGutterDp + enterCellDp - qwertyGutterDp) / safeQwertyInner).coerceIn(0.08f, 0.35f)

    val symFrac = when {
        !symbolVisible -> 0f
        symbolAligned -> edgeAlignFrac
        else -> (bottom.mode * symbolScale) / bottom.total
    }
    val numFrac = when {
        !numberVisible -> 0f
        numberAligned -> if (!symbolVisible) edgeAlignFrac else cellAlignFrac
        else -> (bottom.mode * numberScale) / bottom.total
    }
    val entFrac = if (enterAligned) enterAlignFrac else (bottom.enter * enterScale) / bottom.total

    val alignedSum = (if (symbolVisible && symbolAligned) symFrac else 0f) +
        (if (numberVisible && numberAligned) numFrac else 0f) +
        (if (enterAligned) entFrac else 0f)

    val unalignedSym = if (symbolVisible && !symbolAligned) symFrac else 0f
    val unalignedNum = if (numberVisible && !numberAligned) numFrac else 0f
    val unalignedEnt = if (!enterAligned) entFrac else 0f
    val rawComma = if (commaVisible) (bottom.punctuation * commaScale) / bottom.total else 0f
    val rawPeriod = if (periodVisible) (bottom.punctuation * periodScale) / bottom.total else 0f
    val rawLang = if (languageVisible) (bottom.language * languageScale) / bottom.total else 0f
    val unalignedNonSpaceSum = unalignedSym + unalignedNum + rawComma + rawPeriod + rawLang + unalignedEnt

    val minSpaceFrac = 0.16f
    val remaining = (1f - alignedSum).coerceAtLeast(minSpaceFrac)
    val spaceFrac: Float
    val scaleOther: Float
    if (unalignedNonSpaceSum <= 1e-4f) {
        spaceFrac = (remaining - unalignedNonSpaceSum).coerceAtLeast(minSpaceFrac)
        scaleOther = 1f
    } else {
        // 空格以扣掉其余未对齐键后的剩余为基准权重，再乘单键比例，与其余未对齐键一起按权重比例分剩余宽度。
        val spaceRaw = (remaining - unalignedNonSpaceSum).coerceAtLeast(0f) * spaceScale
        val pool = spaceRaw + unalignedNonSpaceSum
        val normalizedSpace = spaceRaw * remaining / pool
        if (normalizedSpace >= minSpaceFrac) {
            spaceFrac = normalizedSpace
            scaleOther = remaining / pool
        } else {
            spaceFrac = minSpaceFrac
            scaleOther = ((remaining - minSpaceFrac).coerceAtLeast(0.05f)) / unalignedNonSpaceSum
        }
    }

    return PanelAlignedBottomWeights(
        symbol = if (symbolVisible && symbolAligned) symFrac else unalignedSym * scaleOther,
        number = if (numberVisible && numberAligned) numFrac else unalignedNum * scaleOther,
        comma = rawComma * scaleOther,
        space = spaceFrac,
        period = rawPeriod * scaleOther,
        language = rawLang * scaleOther,
        enter = if (enterAligned) entFrac else unalignedEnt * scaleOther,
    )
}
