package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyboardHeightProfiles
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.ui.keyboard.KeyVisualPolicy
import com.kingzcheung.xime.ui.keyboard.KeyboardGridBottomMargin
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.NineGridFrame
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.candidateBarHeightDp
import com.kingzcheung.xime.ui.keyboard.candidateBarScale
import com.kingzcheung.xime.ui.keyboard.keyboardGridMetrics
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.resolveAlignedBottomRowWeights
import com.kingzcheung.xime.ui.theme.KeyShapes
import kotlin.math.roundToInt

/**
 * 皮肤工坊与真实键盘共享的 4 排按键区几何尺寸（扣除候选栏高度与外边距，单一数据源）。
 * 统一供给：按键页交互预览行高、底行权重、单键贴图裁剪比例、整图按键覆盖裁剪比例。
 */
internal data class StudioKeyBodyMetrics(
    val screenWidthDp: Float,
    val totalHeightDp: Float,
    val bodyHeightDp: Float,
    val innerWidthDp: Float,
    val innerHeightDp: Float,
    val gutterXDp: Float,
    val gapXDp: Float,
    val gapYDp: Float,
) {
    /** 整图按键皮肤覆盖在 4 排按键主体（不含候选栏）上的真实宽高比。 */
    fun unifiedOverlayAspectRatio(): Float =
        (innerWidthDp / innerHeightDp.coerceAtLeast(1f)).coerceIn(1.1f, 2.8f)

    /** 真实键盘 4 排单行键帽高度（dp，已按行高权重分配并扣除行间距）。 */
    fun rowCapHeightsDp(customStyle: KeyCustomStyleConfig): List<Float> {
        val weights = listOf(
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_0, 1f).coerceAtLeast(0.4f),
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_1, 1f).coerceAtLeast(0.4f),
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_2, 1f).coerceAtLeast(0.4f),
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f).coerceAtLeast(0.4f),
        )
        val totalW = weights.sum().coerceAtLeast(0.1f)
        return weights.map { w ->
            (innerHeightDp * (w / totalW) - gapYDp).coerceAtLeast(24f)
        }
    }

    /** 预览卡片内 4 排等比缩放后的行高（dp 整数），使预览 4 排纵横比与真键盘保持一致。 */
    fun previewRowHeightsIntDp(
        customStyle: KeyCustomStyleConfig,
        previewWidthDp: Float = (screenWidthDp - 56f).coerceAtLeast(220f),
    ): List<Int> {
        val scale = (previewWidthDp / innerWidthDp.coerceAtLeast(1f)).coerceIn(0.65f, 1.0f)
        return rowCapHeightsDp(customStyle).map { h ->
            (h * scale).roundToInt().coerceIn(42, 80)
        }
    }
}

/** 与真键盘 KeyboardLayout 完全一致的底排按键可见性与归一化权重。 */
internal data class StudioBottomRowWeights(
    val symbol: Float,
    val number: Float,
    val comma: Float,
    val space: Float,
    val period: Float,
    val language: Float,
    val enter: Float,
    val symbolVisible: Boolean,
    val numberVisible: Boolean,
    val commaVisible: Boolean,
    val periodVisible: Boolean,
    val languageVisible: Boolean,
) {
    val totalWeight: Float
        get() = (symbol + number + comma + space + period + language + enter).coerceAtLeast(0.01f)

    /** 查询底排某按键占整行宽度的真实比例；若该键当前已隐藏则返回 null。 */
    fun widthFractionOf(keyId: String): Float? {
        val w = when (keyId) {
            "symbol" -> if (symbolVisible) symbol else 0f
            "number" -> if (numberVisible) number else 0f
            "comma" -> if (commaVisible) comma else 0f
            "space" -> space
            "period" -> if (periodVisible) period else 0f
            "language" -> if (languageVisible) language else 0f
            "enter" -> enter
            else -> return null
        }
        return if (w > 0f) w / totalWeight else null
    }
}

/** 计算与真键盘 KeyboardLayout 一致的 4 排按键主体几何参数（纯函数，可直接单测）。 */
internal fun resolveStudioKeyBodyMetrics(
    screenWidthDp: Float,
    totalHeightDp: Float,
    wideKeys: Boolean,
    seamless: Boolean,
    growthSpacing: Pair<Float?, Float?>? = null,
): StudioKeyBodyMetrics {
    val safeW = screenWidthDp.coerceAtLeast(300f)
    val safeTotalH = totalHeightDp.coerceAtLeast(160f)
    val barScale = candidateBarScale(safeW, safeTotalH)
    val bodyHeightDp = (safeTotalH - candidateBarHeightDp(barScale)).coerceAtLeast(160f)
    val basePolicy = if (wideKeys) KeyVisualPolicy.Qwerty.widened() else KeyVisualPolicy.Qwerty
    val effectivePolicy = if (seamless) basePolicy.copy(minGutter = 0f) else basePolicy
    val insetFloor = when {
        seamless -> 0f
        wideKeys -> minOf(8f, KeyVisualPolicy.WideKeysGutter)
        else -> 8f
    }
    val panelMetrics = keyboardGridMetrics(
        policy = effectivePolicy,
        availableWidthDp = safeW,
        availableHeightDp = bodyHeightDp,
        columns = 10f,
        rows = 4f,
        verticalInsetDp = if (seamless) 0f else 8f,
        allowShrink = false,
        horizontalInsetDp = insetFloor,
        applyGutter = true,
        widthFraction = 1f,
        growthSpacing = if (seamless) (0f to 0f) else growthSpacing,
    )
    val topSpace = if (seamless) 0f else panelMetrics.topSpaceDp
    val bottomSpace = if (seamless) 0f else panelMetrics.bottomSpaceDp
    val innerWidthDp = (safeW - 2f * panelMetrics.gutterX).coerceAtLeast(1f)
    val innerHeightDp = (bodyHeightDp - topSpace - bottomSpace - KeyboardGridBottomMargin.value).coerceAtLeast(1f)
    val gapXDp = ((panelMetrics.insetX ?: 0f) * 2f).coerceAtLeast(0f)
    val gapYDp = ((panelMetrics.insetY ?: 0f) * 2f).coerceAtLeast(0f)
    return StudioKeyBodyMetrics(
        screenWidthDp = safeW,
        totalHeightDp = safeTotalH,
        bodyHeightDp = bodyHeightDp,
        innerWidthDp = innerWidthDp,
        innerHeightDp = innerHeightDp,
        gutterXDp = panelMetrics.gutterX,
        gapXDp = gapXDp,
        gapYDp = gapYDp,
    )
}

/**
 * 计算与真键盘 KeyboardLayout 完全一致的底排权重：
 * 隐藏的符号/数字/逗号/句号/语言键不再占宽，其剩余宽度如实分配给空格键。
 */
internal fun resolveStudioBottomRowWeights(
    bodyMetrics: StudioKeyBodyMetrics,
    bottomWeights: QwertyBottomRowWeights,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences,
): StudioBottomRowWeights {
    val splitEnabled = inputSettings.splitKeyboardEnabled
    // 紧凑档（[QwertyBottomRowWeights.modeCount] 为 1）只剩一个 123 模式键，!@# 已并入其中，符号键按不显示算。
    val symbolVisible = bottomWeights.modeCount > 1 && !customStyle.isKeyHidden("symbol")
    val numberVisible = !customStyle.isKeyHidden("number")
    val languageVisible = bottomWeights.language > 0f && !customStyle.isKeyHidden("language")
    val commaVisible = inputSettings.qwertyCommaKey && !customStyle.isKeyHidden("comma")
    val periodVisible = inputSettings.qwertyPeriodKey && !customStyle.isKeyHidden("period")

    val symbolAligned = !splitEnabled && symbolVisible && customStyle.isAlignedToPanelColumn("symbol")
    val numberAligned = !splitEnabled && numberVisible && customStyle.isAlignedToPanelColumn("number")
    val enterAligned = !splitEnabled && customStyle.isAlignedToPanelColumn("enter")
    val anyAligned = symbolAligned || numberAligned || enterAligned

    if (!anyAligned) {
        // 被隐藏的键不占宽，剩下多少模式键就只留多少份模式键权重（紧凑档共 1 个）。
        val visibleModeCount = (if (symbolVisible) 1 else 0) + (if (numberVisible) 1 else 0)
        val hiddenModeWeight = bottomWeights.mode * (bottomWeights.modeCount - visibleModeCount).coerceAtLeast(0)
        val hiddenLanguageWeight = if (bottomWeights.language > 0f && !languageVisible) bottomWeights.language else 0f
        val punctuationCount = (if (commaVisible) 1 else 0) + (if (periodVisible) 1 else 0)
        val spaceW = (bottomWeights.space + bottomWeights.punctuation * (1 - punctuationCount) +
            hiddenModeWeight + hiddenLanguageWeight).coerceAtLeast(1f) * customStyle.widthScaleFor("space")
        return StudioBottomRowWeights(
            symbol = if (symbolVisible) bottomWeights.mode * customStyle.widthScaleFor("symbol") else 0f,
            number = if (numberVisible) bottomWeights.mode * customStyle.widthScaleFor("number") else 0f,
            comma = if (commaVisible) bottomWeights.punctuation * customStyle.widthScaleFor("comma") else 0f,
            space = spaceW,
            period = if (periodVisible) bottomWeights.punctuation * customStyle.widthScaleFor("period") else 0f,
            language = if (languageVisible) bottomWeights.language * customStyle.widthScaleFor("language") else 0f,
            enter = bottomWeights.enter * customStyle.widthScaleFor("enter"),
            symbolVisible = symbolVisible,
            numberVisible = numberVisible,
            commaVisible = commaVisible,
            periodVisible = periodVisible,
            languageVisible = languageVisible,
        )
    }

    val resolved = resolveAlignedBottomRowWeights(
        bottom = bottomWeights,
        panelInnerWidthDp = bodyMetrics.innerWidthDp,
        panelInnerHeightDp = bodyMetrics.innerHeightDp,
        panelGutterDp = bodyMetrics.gutterXDp,
        qwertyInnerWidthDp = bodyMetrics.innerWidthDp,
        qwertyGutterDp = bodyMetrics.gutterXDp,
        symbolVisible = symbolVisible,
        numberVisible = numberVisible,
        commaVisible = commaVisible,
        periodVisible = periodVisible,
        languageVisible = languageVisible,
        symbolAligned = symbolAligned,
        numberAligned = numberAligned,
        enterAligned = enterAligned,
        symbolScale = customStyle.widthScaleFor("symbol"),
        numberScale = customStyle.widthScaleFor("number"),
        commaScale = customStyle.widthScaleFor("comma"),
        periodScale = customStyle.widthScaleFor("period"),
        languageScale = customStyle.widthScaleFor("language"),
        enterScale = customStyle.widthScaleFor("enter"),
        spaceScale = customStyle.widthScaleFor("space"),
    )
    val total = bottomWeights.total
    return StudioBottomRowWeights(
        symbol = if (symbolVisible) resolved.symbol * total else 0f,
        number = if (numberVisible) resolved.number * total else 0f,
        comma = if (commaVisible) resolved.comma * total else 0f,
        space = resolved.space * total,
        period = if (periodVisible) resolved.period * total else 0f,
        language = if (languageVisible) resolved.language * total else 0f,
        enter = resolved.enter * total,
        symbolVisible = symbolVisible,
        numberVisible = numberVisible,
        commaVisible = commaVisible,
        periodVisible = periodVisible,
        languageVisible = languageVisible,
    )
}

/**
 * 计算单键独立贴图裁剪框的真实宽高比：
 * - 复用 [bodyMetrics] 扣除候选栏后的真实单排键高与列宽；
 * - 底排按键（symbol/number/comma/space/period/language/enter）直接读取 [bottomRow] 真实占比；
 * - 若当前正在编辑已隐藏的底排键，则按其恢复显示后的默认占比兜底。
 */
internal fun resolveStudioSingleKeyAspectRatio(
    keyId: String,
    bodyMetrics: StudioKeyBodyMetrics,
    bottomRow: StudioBottomRowWeights,
    customStyle: KeyCustomStyleConfig,
    bottomWeights: QwertyBottomRowWeights = QwertyBottomRowWeights.Standard,
): Float {
    val rowCapHeights = bodyMetrics.rowCapHeightsDp(customStyle)
    val scopeName = customStyle.geometryScope
    val isWideGrid = scopeName in setOf("t9", "number", "stroke") ||
        keyId.startsWith("t9_") || keyId.startsWith("stroke_") ||
        (keyId.length == 1 && keyId[0] in '0'..'9')
    val isMergedGrid = scopeName in setOf("14key", "luan17") ||
        (keyId.length == 2 && keyId.all { it.isLetter() })
    val isBottomKey = keyId in setOf("symbol", "number", "comma", "space", "period", "language", "enter")

    val cellW = when {
        keyId.startsWith("numrow_") -> bodyMetrics.innerWidthDp / 10f
        isBottomKey && isWideGrid -> {
            val baseFrac = when (keyId) {
                "space" -> 0.40f
                "enter" -> 0.18f
                "language" -> 0.14f
                else -> 0.18f
            }
            bodyMetrics.innerWidthDp * baseFrac * customStyle.widthScaleFor(keyId)
        }
        isBottomKey -> {
            val frac = bottomRow.widthFractionOf(keyId) ?: run {
                val fallbackW = when (keyId) {
                    "symbol", "number" -> bottomWeights.mode
                    "comma", "period" -> bottomWeights.punctuation
                    "language" -> bottomWeights.language.coerceAtLeast(1f)
                    "enter" -> bottomWeights.enter
                    else -> bottomWeights.space
                } * customStyle.widthScaleFor(keyId)
                (fallbackW / bottomWeights.total).coerceIn(0.08f, 0.75f)
            }
            bodyMetrics.innerWidthDp * frac
        }
        keyId == "shift" || keyId == "delete" ->
            bodyMetrics.innerWidthDp * (if (isWideGrid) 0.18f else 0.15f) * customStyle.widthScaleFor(keyId)
        isWideGrid -> bodyMetrics.innerWidthDp * 0.22f * customStyle.widthScaleFor(keyId)
        isMergedGrid -> bodyMetrics.innerWidthDp * 0.20f * customStyle.widthScaleFor(keyId)
        else -> (bodyMetrics.innerWidthDp / 10f) * customStyle.widthScaleFor(keyId)
    }

    val rowIndex = when {
        keyId.startsWith("numrow_") -> -1
        isBottomKey -> 3
        keyId == "shift" || keyId == "delete" -> 2
        else -> 0
    }
    val capH = if (rowIndex < 0) 34f else rowCapHeights[rowIndex]
    val insetDp = (customStyle.geometryFor(keyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f)
    val finalW = (cellW - bodyMetrics.gapXDp - insetDp * 2f).coerceAtLeast(16f)
    val finalH = (capH - insetDp * 2f).coerceAtLeast(16f)
    return (finalW / finalH).coerceIn(STUDIO_MIN_CROP_ASPECT, STUDIO_MAX_CROP_ASPECT)
}

@Composable
internal fun rememberStudioKeyBodyMetrics(
    context: Context,
    inputSettings: KeyboardInputPreferences = rememberKeyboardInputPreferences(),
): StudioKeyBodyMetrics {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat().coerceAtLeast(300f)
    val seamless = KeyShapes.current.isSeamless
    return remember(context, screenWidthDp, inputSettings.wideKeys, seamless) {
        val totalHeightDp = KeyboardHeightProfiles.fixed(context, landscape = false).toFloat()
        val growthSpacing = if (seamless) (0f to 0f) else KeysConfigHelper.getKeyboardKeyConfig().spacingFor("number")
        resolveStudioKeyBodyMetrics(
            screenWidthDp = screenWidthDp,
            totalHeightDp = totalHeightDp,
            wideKeys = inputSettings.wideKeys,
            seamless = seamless,
            growthSpacing = growthSpacing,
        )
    }
}


/**
 * 九键与笔画预览共用的骨架计划（直接引用真键盘 [NineGridFrame] 权重与合并回车规则，消除预览双回车与比例分叉）。
 */
internal data class NineGridRightSlot(
    val keyId: String,
    val label: String,
    val rowSpan: Int,
    val special: Boolean,
)

internal data class NineGridPreviewPlan(
    val sideWeight: Float = NineGridFrame.SIDE,
    val mainWeight: Float = NineGridFrame.MAIN,
    val actionWeight: Float = NineGridFrame.ACTION,
    val bottomModeWeight: Float = NineGridFrame.BOTTOM_MODE,
    val bottomSpaceWeight: Float = NineGridFrame.BOTTOM_SPACE,
    val bottomLanguageWeight: Float = NineGridFrame.BOTTOM_LANGUAGE,
    val sidePanelRowSpan: Int,
    val showSymbolKey: Boolean,
    val rightSlots: List<NineGridRightSlot>,
) {
    fun heightForSpan(rowHeightDp: Int, gapDp: Int, span: Int): Int =
        rowHeightDp * span + gapDp * (span - 1).coerceAtLeast(0)
}

internal fun resolveNineGridPreviewPlan(
    mergeZeroIntoEnter: Boolean,
    symbolHidden: Boolean,
    enterLabel: String,
): NineGridPreviewPlan {
    val rightSlots = if (mergeZeroIntoEnter) {
        listOf(
            NineGridRightSlot("delete", "⌫", rowSpan = 1, special = true),
            NineGridRightSlot("reset", "重输", rowSpan = 1, special = true),
            NineGridRightSlot("enter", enterLabel, rowSpan = 2, special = true),
        )
    } else {
        listOf(
            NineGridRightSlot("delete", "⌫", rowSpan = 1, special = true),
            NineGridRightSlot("reset", "重输", rowSpan = 1, special = true),
            NineGridRightSlot("0", "0", rowSpan = 1, special = false),
            NineGridRightSlot("enter", enterLabel, rowSpan = 1, special = true),
        )
    }
    return NineGridPreviewPlan(
        sidePanelRowSpan = if (symbolHidden) 4 else 3,
        showSymbolKey = !symbolHidden,
        rightSlots = rightSlots,
    )
}

/** 根据按键视觉角色选择静态/动态贴图解码预算，避免普通单键按整屏背景规格解码（16x 像素浪费）。 */
internal fun studioKeyImageBucket(keyId: String?): StudioSkinImageBucket = when (keyId) {
    "space", "enter", "side_t9", "side_stroke", "side_number" -> StudioSkinImageBucket.KEY_WIDE
    else -> StudioSkinImageBucket.KEY
}

/** 复用键盘级整图位图的同时遵守单键 `hideUnifiedOverlay` 隐藏规则。 */
internal fun KeyCustomStyleConfig.previewUnifiedOverlayForKey(
    isDark: Boolean,
    keyId: String?,
    sharedUnifiedImage: androidx.compose.ui.graphics.ImageBitmap?,
): androidx.compose.ui.graphics.ImageBitmap? =
    if (sharedUnifiedImage != null && resolveUnifiedKeyOverlayFile(isDark, keyId) != null) sharedUnifiedImage else null

/**
 * 归一化键盘按键轮廓单元（0..1 相对按键主体区域），统一供给：
 * 1) 整图按键皮肤裁剪弹窗（StudioSkinEditorDialog）的按键参考轮廓；
 * 2) 背景图编辑页预览（ThemeKeyboardPreview）的实时键盘排布。
 * 单一数据源确保预览轮廓与真实键盘的布局、数字行、第二排留白、隐藏底排键、合并回车完全一致。
 */
internal data class StudioOutlineCell(
    val keyId: String,
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
    val widthFraction: Float,
    val heightFraction: Float,
    val isSpecial: Boolean = false,
    val isEnter: Boolean = false,
)

private data class OutlineRowItem(
    val keyId: String,
    val label: String,
    val weight: Float,
    val isSpecial: Boolean = false,
    val isEnter: Boolean = false,
    val isSpacer: Boolean = false,
)

internal fun buildStudioKeyboardOutlineCells(
    form: KeyboardFormChip,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences,
    bodyMetrics: StudioKeyBodyMetrics,
    showNumberRow: Boolean = inputSettings.numberRow,
    t9MergeZeroIntoEnter: Boolean = inputSettings.t9MergeZeroIntoEnter,
    strokeMergeZeroIntoEnter: Boolean = inputSettings.strokeMergeZeroIntoEnter,
): List<StudioOutlineCell> {
    val cells = mutableListOf<StudioOutlineCell>()
    val r0W = customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_0, 1f).coerceAtLeast(0.4f)
    val r1W = customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_1, 1f).coerceAtLeast(0.4f)
    val r2W = customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_2, 1f).coerceAtLeast(0.4f)
    val r3W = customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f).coerceAtLeast(0.4f)

    if (form == KeyboardFormChip.T9 || form == KeyboardFormChip.STROKE) {
        val isT9 = form == KeyboardFormChip.T9
        val mergeZero = if (isT9) t9MergeZeroIntoEnter else strokeMergeZeroIntoEnter
        val symbolHidden = customStyle.isKeyHidden("symbol")
        val numberHidden = customStyle.isKeyHidden("number")
        val languageHidden = customStyle.isKeyHidden("language")
        val plan = resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = mergeZero,
            symbolHidden = symbolHidden,
            enterLabel = "↵",
        )
        val totalColW = plan.sideWeight + plan.mainWeight + plan.actionWeight
        val sideWFrac = plan.sideWeight / totalColW
        val mainWFrac = plan.mainWeight / totalColW
        val actionWFrac = plan.actionWeight / totalColW
        val rowWeights = listOf(r0W, r1W, r2W, r3W)
        val totalRowW = rowWeights.sum().coerceAtLeast(0.1f)
        val rowTops = FloatArray(4)
        val rowHeights = FloatArray(4)
        var accY = 0f
        for (i in 0 until 4) {
            rowTops[i] = accY
            rowHeights[i] = rowWeights[i] / totalRowW
            accY += rowHeights[i]
        }
        // 左侧标点/符号侧栏：符号键隐藏时占满 4 排，否则占前 3 排 + 第 4 排符号键
        val sideSpanH = (0 until plan.sidePanelRowSpan).sumOf { rowHeights[it].toDouble() }.toFloat()
        cells += StudioOutlineCell(
            keyId = if (isT9) "side_t9" else "side_stroke",
            label = "符",
            xFraction = 0f,
            yFraction = rowTops[0],
            widthFraction = sideWFrac,
            heightFraction = sideSpanH,
            isSpecial = true,
        )
        if (plan.showSymbolKey) {
            cells += StudioOutlineCell(
                keyId = "symbol",
                label = customStyle.resolvedSymbolLabel(),
                xFraction = 0f,
                yFraction = rowTops[3],
                widthFraction = sideWFrac,
                heightFraction = rowHeights[3],
                isSpecial = true,
            )
        }
        // 中间 3x3 宫格
        val gridLabels = if (isT9) {
            listOf(
                listOf("分词", "ABC", "DEF"),
                listOf("GHI", "JKL", "MNO"),
                listOf("PQRS", "TUV", "WXYZ"),
            )
        } else {
            listOf(
                listOf("一", "丨", "丿"),
                listOf("丶", "乛", "*"),
                listOf("分词", "，", "。"),
            )
        }
        val cellW = mainWFrac / 3f
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                cells += StudioOutlineCell(
                    keyId = "${if (isT9) "t9" else "stroke"}_${r * 3 + c + 1}",
                    label = gridLabels[r][c],
                    xFraction = sideWFrac + c * cellW,
                    yFraction = rowTops[r],
                    widthFraction = cellW,
                    heightFraction = rowHeights[r],
                )
            }
        }
        // 中间底排（123 / 空格 / 语言）：隐藏的键把宽度补给空格
        val bottomItems = buildList {
            if (!numberHidden) add(OutlineRowItem("number", customStyle.resolvedNumberLabel(), plan.bottomModeWeight, isSpecial = true))
            val extraSpace = (if (numberHidden) plan.bottomModeWeight else 0f) +
                (if (languageHidden) plan.bottomLanguageWeight else 0f)
            add(OutlineRowItem("space", "空格", plan.bottomSpaceWeight + extraSpace))
            if (!languageHidden) add(OutlineRowItem("language", "🌐", plan.bottomLanguageWeight, isSpecial = true))
        }
        val bottomSum = bottomItems.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var bx = sideWFrac
        bottomItems.forEach { item ->
            val w = mainWFrac * (item.weight / bottomSum)
            cells += StudioOutlineCell(
                keyId = item.keyId,
                label = item.label,
                xFraction = bx,
                yFraction = rowTops[3],
                widthFraction = w,
                heightFraction = rowHeights[3],
                isSpecial = item.isSpecial,
            )
            bx += w
        }
        // 右侧动作列（删除 / 重输 / 0 / 回车，合并 0 时回车跨 2 排）
        var rCursor = 0
        plan.rightSlots.forEach { slot ->
            val spanEnd = (rCursor + slot.rowSpan).coerceAtMost(4)
            val spanH = (rCursor until spanEnd).sumOf { rowHeights[it].toDouble() }.toFloat()
            cells += StudioOutlineCell(
                keyId = slot.keyId,
                label = slot.label,
                xFraction = sideWFrac + mainWFrac,
                yFraction = rowTops[rCursor.coerceAtMost(3)],
                widthFraction = actionWFrac,
                heightFraction = spanH,
                isSpecial = slot.special,
                isEnter = slot.keyId == "enter",
            )
            rCursor = spanEnd
        }
        return cells
    }

    val isFourteen = form == KeyboardFormChip.FOURTEEN
    val includeNumRow = showNumberRow
    val numRowKeys = if (includeNumRow) inputSettings.numberRowKeys().ifEmpty {
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    } else emptyList()

    val rows = mutableListOf<Pair<Float, List<OutlineRowItem>>>()
    if (includeNumRow) {
        rows += 0.72f to numRowKeys.mapIndexed { idx, raw ->
            OutlineRowItem(KeyCustomStyleConfig.numberRowKeyId(idx, raw), raw, 1f)
        }
    }
    if (isFourteen) {
        rows += r0W to listOf("QW", "ER", "TY", "UI", "OP").map { k ->
            OutlineRowItem(k.lowercase(), k, customStyle.widthScaleFor(k.lowercase()))
        }
        rows += r1W to listOf("AS", "DF", "GH", "JK", "L").map { k ->
            OutlineRowItem(k.lowercase(), k, customStyle.widthScaleFor(k.lowercase()))
        }
        rows += r2W to buildList {
            add(OutlineRowItem("shift", "⇧", 1.3f * customStyle.widthScaleFor("shift"), isSpecial = true))
            listOf("ZX", "CV", "BN", "M").forEach { k ->
                add(OutlineRowItem(k.lowercase(), k, customStyle.widthScaleFor(k.lowercase())))
            }
            add(OutlineRowItem("delete", "⌫", 1.3f * customStyle.widthScaleFor("delete"), isSpecial = true))
        }
    } else {
        rows += r0W to listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P").map { k ->
            val id = k.lowercase()
            OutlineRowItem(id, if (inputSettings.uppercaseKeyLabels) k else id, customStyle.widthScaleFor(id))
        }
        val row2Letters = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")
        val row2LeftGap = customStyle.effectiveRow2LeftGapMode()
        val row2RightGap = customStyle.effectiveRow2RightGapMode()
        rows += r1W to buildList {
            if (row2LeftGap == KeyCustomStyleConfig.ROW2_GAP_KEEP) {
                add(OutlineRowItem("_gap_l", "", 0.5f, isSpacer = true))
            }
            row2Letters.forEachIndexed { idx, k ->
                val id = k.lowercase()
                val baseW = when {
                    idx == 0 && row2LeftGap == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> 1.5f
                    idx == row2Letters.lastIndex && row2RightGap == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> 1.5f
                    else -> 1f
                }
                add(OutlineRowItem(id, if (inputSettings.uppercaseKeyLabels) k else id, baseW * customStyle.widthScaleFor(id)))
            }
            if (row2RightGap == KeyCustomStyleConfig.ROW2_GAP_KEEP) {
                add(OutlineRowItem("_gap_r", "", 0.5f, isSpacer = true))
            }
        }
        rows += r2W to buildList {
            add(OutlineRowItem("shift", "⇧", 1.4f * customStyle.widthScaleFor("shift"), isSpecial = true))
            listOf("Z", "X", "C", "V", "B", "N", "M").forEach { k ->
                val id = k.lowercase()
                add(OutlineRowItem(id, if (inputSettings.uppercaseKeyLabels) k else id, customStyle.widthScaleFor(id)))
            }
            add(OutlineRowItem("delete", "⌫", 1.4f * customStyle.widthScaleFor("delete"), isSpecial = true))
        }
    }

    // 底排权重与真键盘同一套，紧凑一行（!@# 并入 123、不画语言键）时换紧凑档。
    val bottom = resolveStudioBottomRowWeights(
        bodyMetrics = bodyMetrics,
        bottomWeights = if (inputSettings.compactBottomRow) QwertyBottomRowWeights.Compact else QwertyBottomRowWeights.Standard,
        customStyle = customStyle,
        inputSettings = inputSettings,
    )
    rows += r3W to buildList {
        if (bottom.symbolVisible) add(OutlineRowItem("symbol", customStyle.resolvedSymbolLabel(), bottom.symbol, isSpecial = true))
        if (bottom.numberVisible) add(OutlineRowItem("number", customStyle.resolvedNumberLabel(), bottom.number, isSpecial = true))
        if (bottom.commaVisible) add(OutlineRowItem("comma", "，", bottom.comma))
        add(OutlineRowItem("space", "空格", bottom.space))
        if (bottom.periodVisible) add(OutlineRowItem("period", "。", bottom.period))
        // Cf 没有 Cj 的「语言键放空格左侧」设置，底排语言键固定在句号与回车之间，与 KeyboardLayout 一致。
        if (bottom.languageVisible) {
            add(OutlineRowItem("language", "🌐", bottom.language, isSpecial = true))
        }
        add(OutlineRowItem("enter", "↵", bottom.enter, isSpecial = true, isEnter = true))
    }

    val totalRowWeight = rows.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.1f)
    var curY = 0f
    rows.forEach { (rowW, items) ->
        val rowH = rowW / totalRowWeight
        val colSum = items.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var curX = 0f
        items.forEach { item ->
            val wFrac = item.weight / colSum
            if (!item.isSpacer) {
                cells += StudioOutlineCell(
                    keyId = item.keyId,
                    label = item.label,
                    xFraction = curX,
                    yFraction = curY,
                    widthFraction = wFrac,
                    heightFraction = rowH,
                    isSpecial = item.isSpecial,
                    isEnter = item.isEnter,
                )
            }
            curX += wFrac
        }
        curY += rowH
    }
    return cells
}

// 以下枚举抄自 Cj SpatialZoneSettingsScreen.kt:145（本文件引用它，而分区屏尚未自带），原属文件搬入后删除。
internal enum class KeyboardFormChip(val label: String) {
    QWERTY("26键"),
    T9("9键"),
    FOURTEEN("14键"),
    CUSTOM("自定义布局"),
    NUMBER("数字"),
    STROKE("笔画"),
    SYMBOL("符号"),
    HANDWRITING("手写"),
}
