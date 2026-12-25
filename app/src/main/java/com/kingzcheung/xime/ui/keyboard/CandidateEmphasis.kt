package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import com.kingzcheung.xime.settings.SelectedCandidateColorMode
import com.kingzcheung.xime.settings.SelectedCandidateColorSettings
import com.kingzcheung.xime.settings.StudioTypographyConfig

/**
 * 选中候选词的底色透明度：候选栏主字条、外框滑动的选中底、硬件候选网格的选中底都按它把强调色叠到候选栏底色上。
 * 只用于算颜色（见 [selectedHighlightBackground]），画选中底的地方仍按原样各画各的。
 */
internal const val SELECTED_CANDIDATE_HIGHLIGHT_ALPHA = 0.2f
/** 选中候选词对选中底的对比度下限，与 [readableThemeText] 的 4.5 同一标准。 */
internal const val SELECTED_CANDIDATE_MIN_CONTRAST = 4.5f
/** 自动配色时首选词与普通候选字色至少要拉开的对比度：浅色字不能和普通浅灰白字糊在一起。 */
internal const val SELECTED_CANDIDATE_MIN_SEPARATION = 1.5f
private const val AUTO_COLOR_SEARCH_STEP = 0.025f
private const val AUTO_COLOR_SEARCH_STEPS = 40

/**
 * 「突出显示选中词」开关与「首选词字色」设置的一份快照。
 * 由 [com.kingzcheung.xime.ui.theme.XimeTheme] 监听 SharedPreferences 变更提供，候选栏、硬件候选条在绘制端读取。
 */
@Immutable
data class CandidateEmphasis(
    val emphasizeSelected: Boolean = true,
    val colorSettings: SelectedCandidateColorSettings = SelectedCandidateColorSettings(),
)

internal val LocalCandidateEmphasis = compositionLocalOf { CandidateEmphasis() }

/**
 * 候选词的有效字重：绘制和量宽共用这一个函数。
 *
 * - 普通候选（或「突出显示选中词」关闭）：皮肤排版覆盖设了候选字重就用该基础字重，否则 [FontWeight.Normal]；
 *   与 [StudioTypographyConfig.candidateWeightOr] 对未选中项的行为一致。
 * - 选中候选且开关开启：皮肤设了基础字重就在基础之上加一档（上限 900），没设就用 [FontWeight.Medium]；
 *   关闭时严格等于普通候选字重，选中只靠底色标出。
 */
internal fun candidateWeightFor(
    typo: StudioTypographyConfig,
    isSelected: Boolean,
    emphasizeSelected: Boolean,
): FontWeight {
    val base = typo.candidateTextWeight?.coerceIn(StudioTypographyConfig.MIN_WEIGHT, StudioTypographyConfig.MAX_WEIGHT)
    val normal = base?.let { FontWeight(it) } ?: FontWeight.Normal
    if (!isSelected || !emphasizeSelected) return normal
    return if (base != null) FontWeight((base + 100).coerceAtMost(StudioTypographyConfig.MAX_WEIGHT)) else FontWeight.Medium
}

/** 候选栏实际承托底色：栏自有背景不透明（且不是 Unspecified）时叠在主题表面 [themeSurface] 上，透明时就是主题表面。 */
internal fun candidateStripSurface(backgroundColor: Color, themeSurface: Color): Color {
    val surface = themeSurface.copy(alpha = 1f)
    return if (backgroundColor == Color.Unspecified || backgroundColor.alpha <= 0f) surface
        else backgroundColor.compositeOver(surface)
}

/** 选中候选词叠上强调色底之后的实际背景颜色。 */
internal fun selectedHighlightBackground(
    stripSurface: Color,
    accent: Color,
    highlightAlpha: Float = SELECTED_CANDIDATE_HIGHLIGHT_ALPHA,
): Color = accent.copy(alpha = highlightAlpha).compositeOver(stripSurface)

/**
 * 自动首选词色（纯函数，不依赖 Android View）：
 * 以主题强调色（不透明）为起点，向白、向黑两个方向按 [AUTO_COLOR_SEARCH_STEP] 小步搜索，
 * 取同时满足「对叠了选中底的背景对比度 >= 4.5」与「与普通候选字色对比度 >= 1.5」、且离强调色最近的一色。
 * 强调色本身已满足两条就原样返回；两个方向都找不到时先退一步，取满足背景对比度的候选里与普通字色对比度最高的，
 * 连背景对比度都达不到才向背景最反差的一端（黑或白）修正到够读。
 */
internal fun autoSelectedCandidateColor(
    normalText: Color,
    stripSurface: Color,
    accent: Color,
    highlightAlpha: Float = SELECTED_CANDIDATE_HIGHLIGHT_ALPHA,
): Color {
    val highlightBg = selectedHighlightBackground(stripSurface, accent, highlightAlpha)
    val start = accent.copy(alpha = 1f)
    val normal = normalText.copy(alpha = 1f)
    fun onBackground(color: Color) = textContrast(color, highlightBg)
    fun awayFromNormal(color: Color) = textContrast(color, normal)
    fun usable(color: Color) = onBackground(color) >= SELECTED_CANDIDATE_MIN_CONTRAST &&
        awayFromNormal(color) >= SELECTED_CANDIDATE_MIN_SEPARATION
    if (usable(start)) return start
    fun search(endpoint: Color): Pair<Color, Int>? {
        for (step in 1..AUTO_COLOR_SEARCH_STEPS) {
            val candidate = lerp(start, endpoint, (step * AUTO_COLOR_SEARCH_STEP).coerceAtMost(1f))
            if (usable(candidate)) return candidate to step
        }
        return null
    }
    val towardWhite = search(Color.White)
    val towardBlack = search(Color.Black)
    listOfNotNull(towardWhite, towardBlack).minByOrNull { it.second }?.let { return it.first }
    var fallback: Color? = null
    var separation = -1f
    for (endpoint in listOf(Color.White, Color.Black)) {
        for (step in 1..AUTO_COLOR_SEARCH_STEPS) {
            val candidate = lerp(start, endpoint, (step * AUTO_COLOR_SEARCH_STEP).coerceAtMost(1f))
            if (onBackground(candidate) < SELECTED_CANDIDATE_MIN_CONTRAST) continue
            val apart = awayFromNormal(candidate)
            if (apart > separation) {
                separation = apart
                fallback = candidate
            }
        }
    }
    return fallback ?: readableThemeText(start, highlightBg)
}

/**
 * 候选词主字（含跟随的注释）的有效字色，绘制端统一按这里决策。
 *
 * 未选中，或「突出显示选中词」关闭：一律用普通候选字色 [normalText]（关闭时选中项只用底色标出）。
 * 选中且开启时按优先级：
 * 1. 用户自定义色（[SelectedCandidateColorSettings.customArgbFor]，深浅通用或深浅分别）：优先于皮肤首选词色槽，
 *    字色按不透明处理，只对叠了选中底的背景做 >= 4.5 的保底微调，不强制与普通字色拉开；
 * 2. 自动模式且皮肤显式设了首选词色 [skinSelectedTextColor]：尊重皮肤色，只在对比度不足 4.5 时向黑/白端微调；
 * 3. 其余按 [autoSelectedCandidateColor] 自动配色（自定义模式下还没设色的那一档也落到这里，不回退皮肤色）。
 */
internal fun candidateTextColorFor(
    isSelected: Boolean,
    emphasizeSelected: Boolean,
    normalText: Color,
    stripSurface: Color,
    accent: Color,
    skinSelectedTextColor: Color?,
    settings: SelectedCandidateColorSettings,
    isDarkTheme: Boolean,
    highlightAlpha: Float = SELECTED_CANDIDATE_HIGHLIGHT_ALPHA,
): Color {
    if (!isSelected || !emphasizeSelected) return normalText
    val highlightBg = selectedHighlightBackground(stripSurface, accent, highlightAlpha)
    settings.customArgbFor(isDarkTheme)?.let { return readableThemeText(Color(it), highlightBg) }
    if (settings.mode == SelectedCandidateColorMode.AUTO && skinSelectedTextColor != null) {
        return readableThemeText(skinSelectedTextColor, highlightBg)
    }
    return autoSelectedCandidateColor(normalText, stripSurface, accent, highlightAlpha)
}

/**
 * 候选栏 / 硬件候选条在绘制端解析选中候选词的字色：读 [LocalCandidateEmphasis]，用普通候选的有效字色
 * [normalText]（毛玻璃时是 [readableThemeText] 处理后的色）与候选栏实际承托底色 [stripSurface] 算最终色。
 * 毛玻璃托底要拿它当参数来算，免得托底把用户自定义色与皮肤首选词色盖掉。
 */
@Composable
internal fun rememberSelectedCandidateTextColor(
    normalText: Color,
    stripSurface: Color,
    accent: Color,
    skinSelectedTextColor: Color?,
    isDarkTheme: Boolean,
): Color {
    val emphasis = LocalCandidateEmphasis.current
    return remember(emphasis, normalText, stripSurface, accent, skinSelectedTextColor, isDarkTheme) {
        candidateTextColorFor(
            isSelected = true,
            emphasizeSelected = emphasis.emphasizeSelected,
            normalText = normalText,
            stripSurface = stripSurface,
            accent = accent,
            skinSelectedTextColor = skinSelectedTextColor,
            settings = emphasis.colorSettings,
            isDarkTheme = isDarkTheme,
        )
    }
}

/** 给候选栏配色换上按设置解析出的选中字色（不走毛玻璃托底的绘制路径用，如实体键盘贴底工具条里的候选行）。 */
@Composable
internal fun CandidateBarVisuals.withResolvedSelectedText(
    stripSurface: Color,
    normalText: Color = textColor,
): CandidateBarVisuals = copy(
    selectedTextColor = rememberSelectedCandidateTextColor(normalText, stripSurface, accentColor, skinSelectedTextColor, isDarkTheme),
)
