package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import com.kingzcheung.xime.settings.SelectedCandidateColorMode
import com.kingzcheung.xime.settings.SelectedCandidateColorSettings
import com.kingzcheung.xime.settings.StudioTypographyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「突出显示选中词」与「首选词字色」的纯逻辑：字重、自动配色、皮肤色保底与优先级、开关关闭时的行为。
 * 绘制位置（CandidateItem / FixedCandidateStrip / 硬件候选条）都调这里同一组函数。
 */
class CandidateEmphasisTest {
    private val lightNormal = Color(0xFF454545)
    private val lightSurface = Color(0xFFF2F2F2)
    private val lightAccent = Color(0xFF1A73E8)
    private val darkNormal = Color(0xFFE0E0E0)
    private val darkSurface = Color(0xFF121212)
    private val darkAccent = Color(0xFF8AB4F8)
    private val skinSelected = Color(0xFF2C4D85)

    private fun assertReadableOnHighlight(color: Color, normalText: Color, stripSurface: Color, accent: Color) {
        val highlightBg = selectedHighlightBackground(stripSurface, accent)
        assertTrue(
            "对选中底对比度不足：${textContrast(color, highlightBg)}",
            textContrast(color, highlightBg) >= SELECTED_CANDIDATE_MIN_CONTRAST,
        )
        assertTrue(
            "与普通候选字色拉不开：${textContrast(color, normalText)}",
            textContrast(color, normalText) >= SELECTED_CANDIDATE_MIN_SEPARATION,
        )
        assertEquals(1f, color.alpha, 0f)
    }

    @Test fun weightAndColorFollowEmphasisSwitchForEachSkinBaseWeight() {
        // 皮肤基础字重：没设 / 400 / 600；开启时选中分别为 Medium / 500 / 700。
        val cases = listOf<Pair<Int?, FontWeight>>(
            null to FontWeight.Medium,
            400 to FontWeight(500),
            600 to FontWeight(700),
        )
        for ((base, selectedWhenOn) in cases) {
            val typo = StudioTypographyConfig(candidateTextWeight = base)
            val normalWeight = base?.let { FontWeight(it) } ?: FontWeight.Normal
            // 关闭开关：选中项与普通项字重一致，皮肤基础字重对未选中项的行为不变。
            assertEquals(normalWeight, candidateWeightFor(typo, isSelected = false, emphasizeSelected = false))
            assertEquals(normalWeight, candidateWeightFor(typo, isSelected = true, emphasizeSelected = false))
            // 开启开关：未选中仍是普通字重，选中加粗一档。
            assertEquals(normalWeight, candidateWeightFor(typo, isSelected = false, emphasizeSelected = true))
            assertEquals(selectedWhenOn, candidateWeightFor(typo, isSelected = true, emphasizeSelected = true))

            // 关闭开关：前景色回到普通候选字色（自定义色、皮肤色都不生效）。
            val off = SelectedCandidateColorSettings(
                mode = SelectedCandidateColorMode.CUSTOM_UNIVERSAL, universalArgb = 0xFF112233.toInt(),
            )
            assertEquals(
                lightNormal,
                candidateTextColorFor(
                    isSelected = true, emphasizeSelected = false,
                    normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                    skinSelectedTextColor = skinSelected, settings = off, isDarkTheme = false,
                ),
            )
            // 开启开关：前景色为解析出的首选词色（皮肤显式色可读时原样用；皮肤没设时用自动算法色）。
            val onWithSkin = candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                skinSelectedTextColor = skinSelected, settings = SelectedCandidateColorSettings(),
                isDarkTheme = false,
            )
            assertEquals(skinSelected, onWithSkin)
            val onAuto = candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                skinSelectedTextColor = null, settings = SelectedCandidateColorSettings(),
                isDarkTheme = false,
            )
            assertEquals(autoSelectedCandidateColor(lightNormal, lightSurface, lightAccent), onAuto)
            assertNotEquals(lightNormal, onAuto)
            assertReadableOnHighlight(onAuto, lightNormal, lightSurface, lightAccent)
        }
    }

    @Test fun autoColorSeparatesFromNormalTextOnLightSurface() {
        val color = autoSelectedCandidateColor(lightNormal, lightSurface, lightAccent)
        assertReadableOnHighlight(color, lightNormal, lightSurface, lightAccent)
        assertNotEquals(lightNormal, color)
    }

    @Test fun autoColorSeparatesFromNormalTextWhenAccentMatchesDarkNormal() {
        // 深底：强调色与普通候选字色几乎相同（都是 #E0E0E0），自动色仍要同时满足两条。
        val color = autoSelectedCandidateColor(darkNormal, darkSurface, Color(0xFFE0E0E0))
        assertReadableOnHighlight(color, darkNormal, darkSurface, Color(0xFFE0E0E0))
        assertNotEquals(darkNormal, color)
    }

    @Test fun autoColorSeparatesFromNormalTextForBlackWhiteTheme() {
        // 黑白主题：强调色 #454545 与普通字色相同。
        val color = autoSelectedCandidateColor(lightNormal, lightSurface, Color(0xFF454545))
        assertReadableOnHighlight(color, lightNormal, lightSurface, Color(0xFF454545))
        assertNotEquals(lightNormal, color)
    }

    @Test fun autoKeepsReadableSkinColorAndOnlyFixesUnreadableOnes() {
        val settings = SelectedCandidateColorSettings()
        val kept = candidateTextColorFor(
            isSelected = true, emphasizeSelected = true,
            normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
            skinSelectedTextColor = skinSelected, settings = settings, isDarkTheme = false,
        )
        assertEquals(skinSelected, kept)
        // 透明皮肤色按不透明处理。
        assertEquals(
            skinSelected,
            candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                skinSelectedTextColor = skinSelected.copy(alpha = 0.5f), settings = settings, isDarkTheme = false,
            ),
        )
        // 可读的皮肤色不为了与普通字色拉开而改动：它与普通字色的对比度可以低于 1.5。
        assertTrue(textContrast(kept, lightNormal) < SELECTED_CANDIDATE_MIN_SEPARATION)

        val unreadableSkin = Color(0xFFDDDDDD)
        val fixed = candidateTextColorFor(
            isSelected = true, emphasizeSelected = true,
            normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
            skinSelectedTextColor = unreadableSkin, settings = settings, isDarkTheme = false,
        )
        assertNotEquals(unreadableSkin, fixed)
        assertEquals(1f, fixed.alpha, 0f)
        assertTrue(
            textContrast(fixed, selectedHighlightBackground(lightSurface, lightAccent)) >= SELECTED_CANDIDATE_MIN_CONTRAST,
        )
    }

    @Test fun customColorWinsOverSkinAndOnlyKeepsReadabilityFloor() {
        val universal = SelectedCandidateColorSettings(
            mode = SelectedCandidateColorMode.CUSTOM_UNIVERSAL,
            universalArgb = 0xFF112233.toInt(),
            lightArgb = 0xFFFF0000.toInt(),
            darkArgb = 0xFF00FF00.toInt(),
        )
        // 深浅通用：两种模式取同一色（忽略深浅分档与皮肤色槽）。
        assertEquals(
            Color(0xFF112233),
            candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                skinSelectedTextColor = skinSelected, settings = universal, isDarkTheme = false,
            ),
        )
        assertEquals(
            Color(0xFF112233),
            candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                skinSelectedTextColor = skinSelected, settings = universal, isDarkTheme = true,
            ),
        )

        // 自定义色自身对比度不足时只做保底微调。
        val unreadableCustom = Color(0xFFEEEEEE)
        val floored = candidateTextColorFor(
            isSelected = true, emphasizeSelected = true,
            normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
            skinSelectedTextColor = skinSelected,
            settings = SelectedCandidateColorSettings(
                SelectedCandidateColorMode.CUSTOM_UNIVERSAL, universalArgb = unreadableCustom.toArgb(),
            ),
            isDarkTheme = false,
        )
        assertNotEquals(unreadableCustom, floored)
        assertEquals(1f, floored.alpha, 0f)
        assertTrue(
            textContrast(floored, selectedHighlightBackground(lightSurface, lightAccent)) >= SELECTED_CANDIDATE_MIN_CONTRAST,
        )

        val separate = SelectedCandidateColorSettings(
            mode = SelectedCandidateColorMode.CUSTOM_SEPARATE,
            universalArgb = 0xFF112233.toInt(),
            lightArgb = 0xFF2C4D85.toInt(),
            darkArgb = 0xFFDCE6FA.toInt(),
        )
        assertEquals(
            Color(0xFF2C4D85),
            candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
                skinSelectedTextColor = skinSelected, settings = separate, isDarkTheme = false,
            ),
        )
        assertEquals(
            Color(0xFFDCE6FA),
            candidateTextColorFor(
                isSelected = true, emphasizeSelected = true,
                normalText = darkNormal, stripSurface = darkSurface, accent = darkAccent,
                skinSelectedTextColor = skinSelected, settings = separate, isDarkTheme = true,
            ),
        )

        // 自定义模式还没选色时落到自动配色，不回退皮肤色。
        val auto = candidateTextColorFor(
            isSelected = true, emphasizeSelected = true,
            normalText = lightNormal, stripSurface = lightSurface, accent = lightAccent,
            skinSelectedTextColor = skinSelected,
            settings = SelectedCandidateColorSettings(SelectedCandidateColorMode.CUSTOM_UNIVERSAL),
            isDarkTheme = false,
        )
        assertEquals(autoSelectedCandidateColor(lightNormal, lightSurface, lightAccent), auto)
    }

    @Test fun switchOffAlwaysDrawsPlainCandidateColor() {
        val settingsList = listOf(
            SelectedCandidateColorSettings(),
            SelectedCandidateColorSettings(SelectedCandidateColorMode.CUSTOM_UNIVERSAL, universalArgb = 0xFF112233.toInt()),
            SelectedCandidateColorSettings(
                SelectedCandidateColorMode.CUSTOM_SEPARATE,
                lightArgb = 0xFF2C4D85.toInt(),
                darkArgb = 0xFFDCE6FA.toInt(),
            ),
        )
        for (dark in listOf(false, true)) {
            val normal = if (dark) darkNormal else lightNormal
            val surface = if (dark) darkSurface else lightSurface
            val accent = if (dark) darkAccent else lightAccent
            for (settings in settingsList) {
                // 开关关闭：选中项回到普通字色。
                assertEquals(
                    normal,
                    candidateTextColorFor(
                        isSelected = true, emphasizeSelected = false,
                        normalText = normal, stripSurface = surface, accent = accent,
                        skinSelectedTextColor = skinSelected, settings = settings, isDarkTheme = dark,
                    ),
                )
                // 非选中项：无论开关与配置都是普通字色。
                assertEquals(
                    normal,
                    candidateTextColorFor(
                        isSelected = false, emphasizeSelected = true,
                        normalText = normal, stripSurface = surface, accent = accent,
                        skinSelectedTextColor = skinSelected, settings = settings, isDarkTheme = dark,
                    ),
                )
            }
        }
    }
}
