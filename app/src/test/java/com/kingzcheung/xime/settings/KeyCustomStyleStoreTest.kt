package com.kingzcheung.xime.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyCustomStyleStoreTest {

    @Test
    fun defaultEmptyConfigIsInactiveAndPassesThroughUnchanged() {
        val empty = KeyCustomStyleConfig.EMPTY
        assertFalse(empty.isActive)
        assertEquals(8.dp, empty.resolveCornerRadius("a", 8.dp))
        assertEquals(1f, empty.widthScaleFor("a"), 0.0001f)
        assertEquals(1f, empty.rowHeightWeight(KeyCustomStyleConfig.ROW_0, 1f), 0.0001f)
        assertNull(empty.resolveSkinColors("a", isDark = false, Color.White, Color.Black))
    }

    @Test
    fun roundTripSerializationPreservesGeometrySkinsAndRowHeights() {
        val blue = Color(0xFF3B82F6).toArgb()
        val darkCard = Color(0xFF1E293B).toArgb()
        val original = KeyCustomStyleConfig.EMPTY
            .withGlobalCorner(14f)
            .withRowHeight(KeyCustomStyleConfig.ROW_BOTTOM, 1.2f)
            .withGeometry("space") { it.copy(widthScale = 1.4f, cornerRadiusDp = 20f, visualInsetDp = -1f) }
            .withSkin("enter", isDark = false) { it.copy(bgColorArgb = blue, bgAlpha = 0.85f) }
            .withSkin("enter", isDark = true) { it.copy(bgColorArgb = darkCard, bgAlpha = 0.7f) }

        val encoded = KeyCustomStyleStore.encode(original)
        val decoded = KeyCustomStyleStore.decode(encoded)

        assertTrue(decoded.isActive)
        assertEquals(14f, decoded.globalCornerRadiusDp!!, 0.01f)
        assertEquals(1.2f, decoded.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f), 0.01f)
        assertEquals(20.dp, decoded.resolveCornerRadius("space", 8.dp))
        assertEquals(14.dp, decoded.resolveCornerRadius("a", 8.dp))
        assertEquals(1.4f, decoded.widthScaleFor("space"), 0.01f)

        val padded = decoded.resolveVisualPadding("space", PaddingValues(2.dp))
        assertEquals(1.dp, padded.calculateStartPadding(LayoutDirection.Ltr))

        val lightEnter = decoded.resolveSkinColors("enter", isDark = false, Color.Gray, Color.Black)
        assertNotNull(lightEnter)
        assertEquals(0.85f, lightEnter!!.first.alpha, 0.01f)

        val darkEnter = decoded.resolveSkinColors("enter", isDark = true, Color.Gray, Color.White)
        assertNotNull(darkEnter)
        assertEquals(0.7f, darkEnter!!.first.alpha, 0.01f)
        // Dark background automatically chooses light legible ink when textColorArgb is null
        assertEquals(Color(0xFFF5F5F5), darkEnter.second)
    }

    @Test
    fun disablingMasterSwitchImmediatelyDeactivatesAllOverridesWithoutDeletingThem() {
        val cfg = KeyCustomStyleConfig.EMPTY
            .withGlobalCorner(18f)
            .withGeometry("a") { it.copy(widthScale = 1.5f) }
            .copy(enabled = false)

        assertTrue(cfg.hasAnyOverride)
        assertFalse(cfg.isActive)
        assertEquals(8.dp, cfg.resolveCornerRadius("a", 8.dp))
        assertEquals(1f, cfg.widthScaleFor("a"), 0.0001f)
    }

    @Test
    fun batchApplyAndResetKeyWorkCleanly() {
        val skin = KeySkinOverride(bgColorArgb = Color(0xFFF472B6).toArgb(), bgAlpha = 0.6f)
        val cfg = KeyCustomStyleConfig.EMPTY.applySkinToKeys(KeyCustomStyleConfig.ALL_LETTER_IDS, isDark = false, skin = skin)
        assertEquals(26 + 1, cfg.lightSkins.size)
        assertTrue(KeyCustomStyleConfig.GROUP_LETTER_SKIN_ID in cfg.lightSkins)
        assertTrue(cfg.darkSkins.isEmpty())

        val afterResetA = cfg.resetKey("a")
        assertEquals(25 + 1, afterResetA.lightSkins.size)
        assertNull(afterResetA.skinFor("a", isDark = false))
    }

    @Test
    fun inferStyleKeyIdRecognizesLettersDigitsMergedPairsAndFunctions() {
        assertEquals("a", KeyCustomStyleStore.inferStyleKeyId(text = "A"))
        assertEquals("as", KeyCustomStyleStore.inferStyleKeyId(letterGroup = "AS", text = "AS"))
        assertEquals("5", KeyCustomStyleStore.inferStyleKeyId(text = "5"))
        assertEquals("delete", KeyCustomStyleStore.inferStyleKeyId(contentDescription = "删除"))
        assertEquals("enter", KeyCustomStyleStore.inferStyleKeyId(contentDescription = "发送"))
        assertEquals("comma", KeyCustomStyleStore.inferStyleKeyId(text = "，"))
        assertEquals("language", KeyCustomStyleStore.inferStyleKeyId(text = "语言切换"))
        assertEquals("language", KeyCustomStyleStore.inferStyleKeyId(text = "中英"))
        assertEquals("symbol", KeyCustomStyleStore.inferStyleKeyId(text = "!@#"))
        assertEquals("symbol", KeyCustomStyleStore.inferStyleKeyId(text = "Ctrl"))
        assertEquals("number", KeyCustomStyleStore.inferStyleKeyId(text = "123"))
        assertEquals("space", KeyCustomStyleStore.inferStyleKeyId(explicitId = "space", text = "小鹤双拼"))
        assertEquals("stroke_h", KeyCustomStyleStore.inferStyleKeyId(text = "一"))
        assertEquals("stroke_s", KeyCustomStyleStore.inferStyleKeyId(text = "丨"))
        assertEquals("stroke_p", KeyCustomStyleStore.inferStyleKeyId(text = "丿"))
        assertEquals("stroke_n", KeyCustomStyleStore.inferStyleKeyId(text = "丶"))
        assertEquals("stroke_z", KeyCustomStyleStore.inferStyleKeyId(text = "乛"))
        assertEquals("stroke_star", KeyCustomStyleStore.inferStyleKeyId(text = "*"))
        assertEquals("stroke_split", KeyCustomStyleStore.inferStyleKeyId(text = "分词"))
        assertEquals("reset", KeyCustomStyleStore.inferStyleKeyId(text = "重输"))
        assertEquals("0", KeyCustomStyleStore.inferStyleKeyId(text = "下一项"))
    }

    @Test
    fun separateSymbolAndNumberSkinsAndIndependentImageAlphaWork() {
        val original = KeyCustomStyleConfig.EMPTY
            .withSkin("symbol", isDark = false) { it.copy(bgAlpha = 0f, imageFile = "sym.webp") }
            .withSkin("number", isDark = false) { it.copy(imageFile = "num.webp", imageAlpha = 0.65f) }
            .withSkin("q", isDark = false) { it.copy(imageFile = "q.webp", imageAlpha = 0.8f) }
            .withPalette(isDark = false) { it.copy(functionKeyBgArgb = 0x00FFFFFF) }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(original))
        assertEquals("sym.webp", decoded.resolveKeyImageFile("symbol", isDark = false))
        assertEquals("num.webp", decoded.resolveKeyImageFile("number", isDark = false))
        // Setting bgAlpha = 0f must not crush image alpha to 0.1f when imageAlpha is unset.
        assertEquals(1.0f, decoded.resolveKeyImageAlpha("symbol", isDark = false), 0.001f)
        assertEquals(0.65f, decoded.resolveKeyImageAlpha("number", isDark = false), 0.001f)
        // Merged pair falls back to left single-letter image & imageAlpha.
        assertEquals("q.webp", decoded.resolveKeyImageFile("qw", isDark = false))
        assertEquals(0.8f, decoded.resolveKeyImageAlpha("qw", isDark = false), 0.001f)
        // Explicit transparent Studio global palette is honored instead of yielding to frosted glass opacity.
        val shiftBg = decoded.resolveSkinColors("shift", isDark = false, Color.White, Color.Black)
        assertNotNull(shiftBg)
        assertEquals(0f, shiftBg!!.first.alpha, 0.001f)
    }

    @Test
    fun mergedLetterKeyFallsBackToSingleLetterSkinAndZeroAlphaShadowIsTransparent() {
        val zeroSkin = KeySkinOverride(bgColorArgb = Color.White.toArgb(), bgAlpha = 0f)
        val cfg = KeyCustomStyleConfig.EMPTY
            .applySkinToKeys(KeyCustomStyleConfig.ALL_LETTER_IDS, isDark = false, skin = zeroSkin)
        val qwSkin = cfg.resolveSkinColors("qw", isDark = false, Color.White, Color.Black)
        assertNotNull(qwSkin)
        assertEquals(0f, qwSkin!!.first.alpha, 0.0001f)

        assertEquals(Color.Transparent, com.kingzcheung.xime.ui.keyboard.crispShadowColor(Color.White.copy(alpha = 0f)))
        assertEquals(Color.Transparent, com.kingzcheung.xime.ui.keyboard.crispShadowColor(Color.Black.copy(alpha = 0f)))
        assertEquals(0.05f, com.kingzcheung.xime.ui.keyboard.crispShadowColor(Color.White.copy(alpha = 0.5f)).alpha, 0.001f)
    }

    @Test
    fun roundTripPreservesFullPaletteAndTypographyAndRespectsMasterToggle() {
        val original = KeyCustomStyleConfig.EMPTY
            .withPalette(isDark = false) {
                it.copy(
                    keyboardBgArgb = 0xE6F4F6FA.toInt(),
                    bottomBarBgArgb = 0xCCDDEEFF.toInt(),
                    candidateBarBgArgb = 0xF0FFFFFF.toInt(),
                    keyBgArgb = 0xFFFFFFFF.toInt(),
                    keyTextArgb = 0xCC111827.toInt(),
                    keySubTextArgb = 0x994B5563.toInt(),
                    functionKeyBgArgb = 0xFFDBEAFE.toInt(),
                    functionKeyTextArgb = 0xB31D4ED8.toInt(),
                    enterKeyBgArgb = 0xFF2563EB.toInt(),
                    candidateTextArgb = 0xFF334155.toInt(),
                    candidateSelectedTextArgb = 0xFF1D4ED8.toInt(),
                    accentArgb = 0xFF3B82F6.toInt(),
                )
            }
            .withTypography {
                it.copy(
                    keyTextScale = 1.15f,
                    keyTextWeight = 600,
                    keySubTextScale = 1.2f,
                    keySubTextWeight = 500,
                    candidateTextScale = 1.1f,
                    candidateTextWeight = 700,
                    preeditTextScale = 1.25f,
                    preeditTextWeight = 600,
                    commentTextScale = 0.9f,
                    globalFontFile = "MiSans.ttf",
                    candidateFontFile = "LXGW.otf",
                    overrideColorFont = true,
                )
            }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(original))
        assertTrue(decoded.isActive)
        val lp = decoded.paletteFor(isDark = false)
        assertEquals(0xE6F4F6FA.toInt(), lp.keyboardBgArgb)
        assertEquals(0xCCDDEEFF.toInt(), lp.bottomBarBgArgb)
        assertEquals(0xF0FFFFFF.toInt(), lp.candidateBarBgArgb)
        assertEquals(0xCC111827.toInt(), lp.keyTextArgb)
        assertEquals(0xB31D4ED8.toInt(), lp.functionKeyTextArgb)
        assertEquals(0x994B5563.toInt(), lp.keySubTextArgb)
        assertTrue(decoded.paletteFor(isDark = true).isEmpty)

        val typo = decoded.activeTypography()
        assertEquals(1.15f, typo.keyTextScale!!, 0.01f)
        assertEquals(600, typo.keyTextWeight)
        assertEquals("MiSans.ttf", typo.resolvedKeyFont())
        assertEquals("LXGW.otf", typo.resolvedCandidateFont())
        assertEquals("MiSans.ttf", typo.resolvedCommentFont())
        assertTrue(typo.overrideColorFont)

        val paused = decoded.copy(enabled = false)
        assertTrue(paused.paletteFor(isDark = false).isEmpty)
        assertTrue(paused.activeTypography().isEmpty)
    }

    @Test
    fun studioHsvaAndHexRoundTripAccurately() {
        val sample = 0xCC3B82F6.toInt()
        val hsva = com.kingzcheung.xime.ui.settings.StudioHsva.fromArgb(sample)
        val back = hsva.toArgb()
        // Allow ±1 channel rounding tolerance
        for (shift in listOf(24, 16, 8, 0)) {
            val a = (sample ushr shift) and 0xFF
            val b = (back ushr shift) and 0xFF
            assertTrue("Channel diff too large: $a vs $b", kotlin.math.abs(a - b) <= 1)
        }
        assertEquals(sample, com.kingzcheung.xime.ui.settings.parseHexArgb("#CC3B82F6"))
        assertEquals(0x803B82F6.toInt(), com.kingzcheung.xime.ui.settings.parseHexArgb("3B82F6", fallbackAlpha = 0x80))
        assertNull(com.kingzcheung.xime.ui.settings.parseHexArgb("XYZ"))
    }

    @Test
    fun skinImagesRoundTripAndUnifiedOverlayPauseWork() {
        val cfg = KeyCustomStyleConfig.EMPTY
            .withSkinImages {
                it.copy(
                    unifiedKeyOverlayEnabled = true,
                    unifiedKeyOverlayDarkEnabled = true,
                    unifiedKeyOverlayLightFile = "ov_light_1.webp",
                    unifiedKeyOverlayDarkFile = "ov_dark_1.webp",
                    unifiedKeyOverlayAlpha = 0.85f,
                    keyImageAlpha = 0.9f,
                )
            }
            .withSkin("a", isDark = false) {
                it.copy(
                    bgColorArgb = 0xFF112233.toInt(),
                    textColorArgb = 0xAAFFEEDD.toInt(),
                    imageFile = "single_a.webp",
                )
            }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertTrue(decoded.isActive)
        // Unified key overlay uses separate dark image only when unifiedKeyOverlayDarkEnabled is true
        assertTrue(decoded.isUnifiedKeyOverlayEnabled)
        assertTrue(decoded.isUnifiedKeyOverlayActive(isDark = false))
        assertTrue(decoded.isUnifiedKeyOverlayActive(isDark = true))
        assertEquals("ov_light_1.webp", decoded.resolveUnifiedKeyOverlayFile(isDark = false))
        assertEquals("ov_dark_1.webp", decoded.resolveUnifiedKeyOverlayFile(isDark = true))
        val sharedMode = decoded.withSkinImages { it.copy(unifiedKeyOverlayDarkEnabled = false) }
        assertEquals("ov_light_1.webp", sharedMode.resolveUnifiedKeyOverlayFile(isDark = true))
        assertEquals(0.85f, decoded.resolveUnifiedKeyOverlayAlpha(), 0.001f)
        assertNull(decoded.resolveKeyImageFile("a", isDark = false))
        val resolvedPaused = decoded.resolveSkinColors("a", isDark = false, Color.White, Color.Black)
        // Per-key bg is paused under unified overlay, while theme baseBg is preserved so transparent PNG overlays keep keycaps visible
        assertEquals(Color.White, resolvedPaused?.first)
        assertEquals(Color(0xAAFFEEDD.toInt()), resolvedPaused?.second)
        // Explicit transparentKeys still makes keycaps transparent beneath the unified overlay
        val transparentOverlay = decoded.withTransparentKeys(true)
        assertEquals(Color.Transparent, transparentOverlay.resolveSkinColors("a", isDark = false, Color.White, Color.Black)?.first)

        // Turning off unified key overlay immediately restores per-key bg & image without losing saved data
        val resumed = decoded.withSkinImages { it.copy(unifiedKeyOverlayEnabled = false) }
        assertFalse(resumed.isUnifiedKeyOverlayActive(isDark = false))
        assertNull(resumed.resolveUnifiedKeyOverlayFile(isDark = false))
        assertEquals("single_a.webp", resumed.resolveKeyImageFile("a", isDark = false))
        val resolvedResumed = resumed.resolveSkinColors("a", isDark = false, Color.White, Color.Black)
        assertEquals(Color(0xFF112233.toInt()), resolvedResumed?.first)
        assertEquals(Color(0xAAFFEEDD.toInt()), resolvedResumed?.second)

        // unifiedKeyOverlayOnTop defaults to false and round-trips through JSON cleanly
        assertFalse(decoded.skinImages.unifiedKeyOverlayOnTop)
        val onTopCfg = decoded.withSkinImages { it.copy(unifiedKeyOverlayAllowSingleKey = true, unifiedKeyOverlayOnTop = true) }
        val onTopDecoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(onTopCfg))
        assertTrue(onTopDecoded.skinImages.unifiedKeyOverlayAllowSingleKey)
        assertTrue(onTopDecoded.skinImages.unifiedKeyOverlayOnTop)
    }

    @Test
    fun keyLabelFontSlotRoundTripsAndDoesNotInheritGlobalFont() {
        val withGlobalOnly = KeyCustomStyleConfig.EMPTY.withTypography {
            it.copy(globalFontFile = "MiSans.ttf")
        }
        val decodedGlobal = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(withGlobalOnly))
        assertEquals("MiSans.ttf", decodedGlobal.activeTypography().resolvedKeyFont())
        assertNull(decodedGlobal.activeTypography().resolvedKeyLabelFont())

        val withRadicalFont = withGlobalOnly.withTypography {
            it.copy(keyLabelFontFile = "${StudioFontManager.RIME_FONT_PREFIX}tiger.ttf")
        }
        val decodedRadical = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(withRadicalFont))
        assertEquals("rime:tiger.ttf", decodedRadical.activeTypography().resolvedKeyLabelFont())
        assertEquals("MiSans.ttf", decodedRadical.activeTypography().resolvedKeyFont())
    }

    @Test
    fun nineGridTypographyIsIndependentFromLetterKeyboardAndRoundTrips() {
        val config = KeyCustomStyleConfig.EMPTY.withTypography {
            it.copy(
                keyTextScale = 1.25f,
                keyTextWeight = 700,
                keySubTextScale = 1.15f,
                keySubTextWeight = 600,
                t9KeyTextScale = 0.85f,
                t9KeyTextWeight = 500,
                t9KeySubTextScale = 0.90f,
                t9KeySubTextWeight = 400,
                globalFontFile = "MiSans.ttf",
            )
        }
        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(config))

        // Letter keyboards (26-key default null scope and 14-key) keep their own scales & weights.
        for (scope in listOf(null, KeyCustomStyleConfig.SCOPE_FOURTEEN)) {
            val letterTypo = decoded.withGeometryScope(scope).activeTypography()
            assertEquals(1.25f, letterTypo.keyTextScale!!, 0.001f)
            assertEquals(700, letterTypo.keyTextWeight)
            assertEquals(1.15f, letterTypo.keySubTextScale!!, 0.001f)
            assertEquals(600, letterTypo.keySubTextWeight)
            assertEquals("MiSans.ttf", letterTypo.resolvedKeyFont())
        }

        // T9 and Stroke read the independent nine-grid scales & weights while sharing global font.
        for (scope in listOf(KeyCustomStyleConfig.SCOPE_T9, KeyCustomStyleConfig.SCOPE_STROKE)) {
            val nineTypo = decoded.withGeometryScope(scope).activeTypography()
            assertEquals(0.85f, nineTypo.keyTextScale!!, 0.001f)
            assertEquals(500, nineTypo.keyTextWeight)
            assertEquals(0.90f, nineTypo.keySubTextScale!!, 0.001f)
            assertEquals(400, nineTypo.keySubTextWeight)
            assertEquals("MiSans.ttf", nineTypo.resolvedKeyFont())
        }

        // Setting only letter scale must NOT blow up T9 (stays null -> default 1.0x).
        val letterOnly = KeyCustomStyleConfig.EMPTY.withTypography { it.copy(keyTextScale = 1.35f) }
        assertNull(letterOnly.withGeometryScope(KeyCustomStyleConfig.SCOPE_T9).activeTypography().keyTextScale)
        assertEquals(1.35f, letterOnly.withGeometryScope(null).activeTypography().keyTextScale!!, 0.001f)
    }

    @Test
    fun transparentKeysMakesAllKeysTransparentWhilePreservingPerKeyOverridesAndReversibility() {
        val baseBg = Color(0xFFFFFFFF)
        val baseFnBg = Color(0xFFE0E5EC)
        val baseEnterBg = Color(0xFF3B82F6)
        val baseText = Color(0xFF1F1F1F)

        // Start with custom palette + transparentKeys ON + one per-key override on enter & text-only override on "a"
        val cfg = KeyCustomStyleConfig.EMPTY
            .withPalette(isDark = false) { it.copy(keyBgArgb = Color(0xFFFAF0E6).toArgb()) }
            .withTransparentKeys(true)
            .withSkin("enter", isDark = false) { it.copy(bgColorArgb = Color(0xFF10B981).toArgb()) }
            .withSkin("a", isDark = false) { it.copy(textColorArgb = Color(0xFFE11D48).toArgb()) }

        assertTrue(cfg.isActive)
        assertTrue(cfg.isTransparentKeysActive)

        // Ordinary letter, function key, unknown keyId, and stroke key all become transparent
        val qSkin = cfg.resolveSkinColors("q", isDark = false, baseBg = baseBg, baseText = baseText)!!
        assertEquals(0f, qSkin.first.alpha, 0.0001f)
        assertEquals(baseText, qSkin.second)

        val delSkin = cfg.resolveSkinColors("delete", isDark = false, baseBg = baseFnBg, baseText = baseText)!!
        assertEquals(0f, delSkin.first.alpha, 0.0001f)
        assertEquals(baseText, delSkin.second)

        val unknownSkin = cfg.resolveSkinColors(null, isDark = false, baseBg = baseBg, baseText = baseText)!!
        assertEquals(0f, unknownSkin.first.alpha, 0.0001f)

        // Explicit per-key background override on Enter wins over transparentKeys
        val enterSkin = cfg.resolveSkinColors("enter", isDark = false, baseBg = baseEnterBg, baseText = baseText)!!
        assertEquals(Color(0xFF10B981), enterSkin.first)
        assertEquals(1f, enterSkin.first.alpha, 0.0001f)

        // Text-only per-key override on "a" keeps transparent cap while applying custom text color
        val aSkin = cfg.resolveSkinColors("a", isDark = false, baseBg = baseBg, baseText = baseText)!!
        assertEquals(0f, aSkin.first.alpha, 0.0001f)
        assertEquals(Color(0xFFE11D48), aSkin.second)

        // JSON encode/decode round-trip preserves transparentKeys
        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertTrue(decoded.transparentKeys)
        assertTrue(decoded.isTransparentKeysActive)
        assertEquals(0f, decoded.resolveSkinColors("q", false, baseBg, baseText)!!.first.alpha, 0.0001f)
        assertEquals(Color(0xFF10B981), decoded.resolveSkinColors("enter", false, baseEnterBg, baseText)!!.first)
        // Turning off transparentKeys restores original palette untouched
        val restored = decoded.withTransparentKeys(false)
        assertFalse(restored.transparentKeys)
        assertFalse(restored.isTransparentKeysActive)
        assertEquals(Color(0xFFFAF0E6).toArgb(), restored.paletteFor(false).keyBgArgb)
        assertNull(restored.resolveSkinColors("q", false, baseBg, baseText))
    }

    @Test
    fun bulkLetterAndFunctionAlphaPropagatesToCustomSymbolsNumberSymbolAndHandwritingKeys() {
        val baseBg = Color(0xFFFFFFFF)
        val baseFnBg = Color(0xFFE0E5EC)
        val baseText = Color(0xFF1F1F1F)
        val transparentSkin = KeySkinOverride(bgAlpha = 0f)

        // 1. New bulk apply writes wildcard group skins alongside explicit letter/function keys
        val cfg = KeyCustomStyleConfig.EMPTY
            .applySkinToKeys(KeyCustomStyleConfig.ALL_LETTER_IDS, isDark = false, skin = transparentSkin)
            .applySkinToKeys(KeyCustomStyleConfig.ALL_FUNCTION_IDS, isDark = false, skin = transparentSkin)

        // Custom 26-key symbol / handwriting custom symbol / symbol-grid cell (keyId == null)
        assertEquals(0f, cfg.resolveSkinColors(null, false, baseBg, baseText)!!.first.alpha, 0.0001f)
        // Number keyboard digits 0..9 and "@"
        assertEquals(0f, cfg.resolveSkinColors("5", false, baseBg, baseText)!!.first.alpha, 0.0001f)
        assertEquals(0f, cfg.resolveSkinColors(KeyCustomStyleStore.inferStyleKeyId(text = "@"), false, baseBg, baseText)!!.first.alpha, 0.0001f)
        // Secondary function buttons: 返回 / 全屏手写 / 锁定 / 符号分类栏
        assertEquals("back", KeyCustomStyleStore.inferStyleKeyId(text = "返回"))
        assertEquals("expand", KeyCustomStyleStore.inferStyleKeyId(contentDescription = "全屏手写"))
        assertEquals("lock", KeyCustomStyleStore.inferStyleKeyId(contentDescription = "锁定"))
        assertEquals(0f, cfg.resolveSkinColors("back", false, baseFnBg, baseText, isFunctionKey = true)!!.first.alpha, 0.0001f)
        assertEquals(0f, cfg.resolveSkinColors("expand", false, baseFnBg, baseText, isFunctionKey = true)!!.first.alpha, 0.0001f)
        assertEquals(0f, cfg.resolveSkinColors("_symbol_category", false, baseFnBg, baseText, isFunctionKey = true)!!.first.alpha, 0.0001f)
        // Side symbol rail (Number / T9 / Stroke)
        assertEquals(0f, cfg.resolveSideRailSkin(null, false, baseBg, baseText)!!.first.alpha, 0.0001f)

        // Resetting a single letter key "a" must leave "a" at default (not hijacked by wildcard group skin)
        val resetA = cfg.applySkinToKeys(listOf("a"), isDark = false, skin = null)
        assertNull(resetA.resolveSkinColors("a", false, baseBg, baseText))
        // Custom symbol keys still keep transparent group skin
        assertEquals(0f, resetA.resolveSkinColors(null, false, baseBg, baseText)!!.first.alpha, 0.0001f)
    }

    @Test
    fun dockedAndFloatingPreeditStylesRoundTripIndependently() {
        val cfg = KeyCustomStyleConfig.EMPTY
            .withDockedPreedit {
                it.copy(
                    heightDp = 30f,
                    horizontalPaddingDp = 14f,
                    cornerRadiusDp = 12f,
                    align = StudioPreeditStyleConfig.ALIGN_CENTER,
                    textScale = 1.15f,
                    textWeight = 600,
                    fontFile = "DockFont.ttf",
                    lightTextArgb = 0xFF1E293B.toInt(),
                    lightBgArgb = 0xFFE2F3EE.toInt(),
                    bgAlpha = 0.95f,
                    bgImageLightFile = "preedit_dock_1.webp",
                    borderWidthDp = 1f,
                    lightBorderArgb = 0xFF94A3B8.toInt(),
                )
            }
            .withFloatingPreedit {
                it.copy(
                    heightDp = 42f,
                    horizontalPaddingDp = 16f,
                    cornerRadiusDp = 16f,
                    textScale = 1.3f,
                    textWeight = 700,
                    fontFile = "FloatFont.otf",
                    darkTextArgb = 0xFFF8FAFC.toInt(),
                    darkBgArgb = 0xFF0F172A.toInt(),
                    bgAlpha = 0.75f,
                    bgImageLightFile = "preedit_float_main.webp",
                    bgImageDarkEnabled = true,
                    bgImageDarkFile = "preedit_float_dark.webp",
                    bgImageAlpha = 0.85f,
                )
            }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertTrue(decoded.isActive)
        val dock = decoded.activeDockedPreedit()
        val flt = decoded.activeFloatingPreedit()

        assertEquals(30f, dock.heightDp!!, 0.01f)
        assertEquals(14f, dock.horizontalPaddingDp!!, 0.01f)
        assertEquals(12f, dock.cornerRadiusDp!!, 0.01f)
        assertEquals(StudioPreeditStyleConfig.ALIGN_CENTER, dock.normalizedAlign())
        assertEquals("DockFont.ttf", dock.fontFile)
        assertEquals("preedit_dock_1.webp", dock.bgImageFileFor(isDark = false))
        assertEquals("preedit_dock_1.webp", dock.bgImageFileFor(isDark = true))

        assertEquals(42f, flt.heightDp!!, 0.01f)
        assertEquals(16f, flt.cornerRadiusDp!!, 0.01f)
        assertEquals("FloatFont.otf", flt.fontFile)
        assertEquals(0xFF0F172A.toInt(), flt.bgArgbFor(isDark = true))
        assertNull(flt.bgArgbFor(isDark = false))
        assertTrue(flt.bgImageDarkEnabled)
        assertEquals("preedit_float_main.webp", flt.bgImageFileFor(isDark = false))
        assertEquals("preedit_float_dark.webp", flt.bgImageFileFor(isDark = true))
        // Closing dark-separate switch falls back to shared main image even in dark mode
        assertEquals("preedit_float_main.webp", flt.copy(bgImageDarkEnabled = false).bgImageFileFor(isDark = true))
    }

    @Test
    fun mergedKeyResolvesLeftAndRightLetterColorsIndependently() {
        val red = Color(0xFFEF4444).toArgb()
        val green = Color(0xFF22C55E).toArgb()
        val blue = Color(0xFF3B82F6).toArgb()

        val onlyLeft = KeyCustomStyleConfig.EMPTY
            .withSkin("e", isDark = false) { it.copy(textColorArgb = red) }
        val leftPair = onlyLeft.resolveMergedLetterColors("er", isDark = false)
        assertEquals(Color(red), leftPair?.first)
        assertNull(leftPair?.second)
        // Left-only text override must not hijack whole-key resolvedText onto right letter
        assertNull(onlyLeft.resolveSkinColors("er", isDark = false, Color.White, Color.Black))

        val bothLetters = onlyLeft
            .withSkin("r", isDark = false) { it.copy(textColorArgb = green) }
        val bothPair = bothLetters.resolveMergedLetterColors("er", isDark = false)
        assertEquals(Color(red), bothPair?.first)
        assertEquals(Color(green), bothPair?.second)

        // Direct merged-key text override takes precedence over individual left/right colors
        val directMerged = bothLetters
            .withSkin("er", isDark = false) { it.copy(textColorArgb = blue) }
        assertNull(directMerged.resolveMergedLetterColors("er", isDark = false))
        assertEquals(Color(blue), directMerged.resolveSkinColors("er", isDark = false, Color.White, Color.Black)?.second)
    }

    @Test
    fun hiddenKeysSpaceStyleAndCornerAlignRoundTrip() {
        val original = KeyCustomStyleConfig.EMPTY
            .withKeyHidden("symbol", true)
            .withKeyHidden("language", true)
            .withSpaceStyle(
                label = "晨语输入",
                showIcon = false,
            )
            .withCornerAlign(
                up = KeyCustomStyleConfig.CORNER_ALIGN_START,
                down = KeyCustomStyleConfig.CORNER_ALIGN_END,
            )

        assertTrue(original.isActive)
        assertTrue(original.isKeyHidden("symbol"))
        assertTrue(original.isKeyHidden("language"))
        assertFalse(original.isKeyHidden("number"))
        assertFalse(original.showSpaceIcon)

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(original))
        assertTrue(decoded.isActive)
        assertEquals(setOf("symbol", "language"), decoded.hiddenKeys)
        assertEquals("晨语输入", decoded.customSpaceLabel)
        assertFalse(decoded.showSpaceIcon)
        assertEquals(KeyCustomStyleConfig.CORNER_ALIGN_START, decoded.upCornerAlign)
        assertEquals(KeyCustomStyleConfig.CORNER_ALIGN_END, decoded.downCornerAlign)
        assertEquals("at", KeyCustomStyleStore.inferStyleKeyId(text = "@"))

        // Master toggle pauses hidden keys & space/corner overrides
        val paused = decoded.copy(enabled = false)
        assertFalse(paused.isKeyHidden("symbol"))
    }

    @Test
    fun numberRowStyleIdsAreIndependentFromNumberKeyboardAndRoundTrip() {
        assertEquals("numrow_1", KeyCustomStyleConfig.numberRowKeyId(0, "1"))
        assertEquals("numrow_0", KeyCustomStyleConfig.numberRowKeyId(9, "0"))
        assertEquals("numrow_slot_2", KeyCustomStyleConfig.numberRowKeyId(2, "@"))
        assertEquals(10, KeyCustomStyleConfig.ALL_NUMBER_ROW_IDS.size)

        val numRowSkin = KeySkinOverride(
            bgColorArgb = Color(0xFF0EA5E9).toArgb(),
            textColorArgb = Color(0xFFFFFFFF).toArgb(),
            bgAlpha = 0.85f,
        )
        val cfg = KeyCustomStyleConfig.EMPTY
            .applySkinToKeys(KeyCustomStyleConfig.ALL_NUMBER_ROW_IDS, isDark = false, skin = numRowSkin)
            .withGeometry("numrow_1") { it.copy(widthScale = 1.2f, cornerRadiusDp = 12f) }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        // Number row keys resolve their custom skin & geometry
        val resolved = decoded.resolveSkinColors("numrow_1", isDark = false, Color.White, Color.Black)
        assertNotNull(resolved)
        assertEquals(0.85f, resolved!!.first.alpha, 0.01f)
        assertEquals(Color.White, resolved.second)
        assertEquals(1.2f, decoded.widthScaleFor("numrow_1"), 0.01f)
        assertEquals(12.dp, decoded.resolveCornerRadius("numrow_1", 6.dp))

        // T9 / Number keyboard digit "1" remains completely unaffected
        assertNull(decoded.resolveSkinColors("1", isDark = false, Color.White, Color.Black))
        assertEquals(1f, decoded.widthScaleFor("1"), 0.01f)
    }

    @Test
    fun mergedKeysPreserveInheritedBackgroundSyncWithBulkLettersAndSupportSemicolon() {
        assertEquals(";", KeyCustomStyleStore.inferStyleKeyId(letterGroup = ";", text = ";"))
        assertEquals("l;", KeyCustomStyleStore.inferStyleKeyId(letterGroup = "l;", text = "L;"))
        assertEquals("qwe", KeyCustomStyleStore.inferStyleKeyId(letterGroup = "qwe", text = "QWE"))

        val pink = Color(0xFFF472B6).toArgb()
        val blue = Color(0xFF3B82F6).toArgb()
        val yellow = Color(0xFFFACC15).toArgb()
        val cfg = KeyCustomStyleConfig.EMPTY
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
            .withSkin("q", isDark = false) { it.copy(bgColorArgb = pink, bgAlpha = 0.8f) }
            .withSkin("qw", isDark = false) { it.copy(textColorArgb = yellow) }

        val resolved = cfg.resolveSkinColors("qw", isDark = false, Color.White, Color.Black)
        assertNotNull(resolved)
        assertEquals(Color(pink).copy(alpha = 0.8f), resolved!!.first)
        assertEquals(Color(yellow), resolved.second)

        val fourteenLetterIds = listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "l", "zx", "cv", "bn", "m")
        val bulkUpdated = cfg.applySkinToKeys(
            fourteenLetterIds,
            isDark = false,
            skin = KeySkinOverride(bgColorArgb = blue, bgAlpha = 1f, textColorArgb = Color.White.toArgb()),
        )
        val afterBulk = bulkUpdated.resolveSkinColors("qw", isDark = false, Color.White, Color.Black)
        assertNotNull(afterBulk)
        assertEquals(Color(blue), afterBulk!!.first)
        assertEquals(Color.White, afterBulk.second)
    }

    @Test
    fun perLayoutGeometryScopeIsolatesCustomAndOtherLayoutsFrom26Key() {
        val customScoped = KeyCustomStyleConfig.EMPTY
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
            .withGeometry("shift") { it.copy(widthScale = 0.7f, visualInsetDp = -1f, cornerRadiusDp = 12f) }
        val encoded = KeyCustomStyleStore.encode(customScoped)
        val decoded = KeyCustomStyleStore.decode(encoded)

        // 26 键（未指定作用域）不受自定义布局 Shift 窄化影响
        assertEquals(1f, decoded.widthScaleFor("shift"), 0.0001f)
        assertNull(decoded.geometryFor("shift"))
        assertEquals(8.dp, decoded.resolveCornerRadius("shift", 8.dp))

        // 自定义布局读到自己的 scoped Shift 几何
        val customView = decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
        assertEquals(0.7f, customView.widthScaleFor("shift"), 0.0001f)
        assertEquals(12.dp, customView.resolveCornerRadius("shift", 8.dp))

        // 14 键同样独立，不串改自定义布局或 26 键
        val k14View = decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
        assertEquals(1f, k14View.widthScaleFor("shift"), 0.0001f)

        // 清除自定义布局 Shift 几何不影响 26 键写入的值；未单独设 custom:shift 时自定义布局回退继承 26 键键宽
        val both = decoded.withGeometry("shift") { it.copy(widthScale = 1.3f) }
        assertEquals(0.7f, both.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM).widthScaleFor("shift"), 0.0001f)
        val clearedCustom = both.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM).clearGeometry("shift")
        assertEquals(1.3f, clearedCustom.withGeometryScope(null).widthScaleFor("shift"), 0.0001f)
        assertEquals(1.3f, clearedCustom.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM).widthScaleFor("shift"), 0.0001f)
        // 自定义布局显式设为 1.0x 时仍可覆盖 26 键的 1.3x
        val resetToUnit = both.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
            .withGeometry("shift") { it.copy(widthScale = 1f) }
        assertEquals(1f, resetToUnit.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM).widthScaleFor("shift"), 0.0001f)
        assertEquals(1.3f, resetToUnit.withGeometryScope(null).widthScaleFor("shift"), 0.0001f)
    }

    @Test
    fun alignToPanelColumnPersistsAcrossScopesAndMasterToggle() {
        val cfg = KeyCustomStyleConfig.EMPTY
            .withGeometry("enter") { it.copy(alignToPanelColumn = true) }
            .withGeometry("symbol", scope = KeyCustomStyleConfig.SCOPE_FOURTEEN) { it.copy(alignToPanelColumn = true) }
            .withGeometry("number", scope = KeyCustomStyleConfig.SCOPE_FOURTEEN) { it.copy(alignToPanelColumn = true) }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertTrue(decoded.isAlignedToPanelColumn("enter"))
        assertFalse(decoded.isAlignedToPanelColumn("symbol"))
        assertTrue(decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN).isAlignedToPanelColumn("symbol"))
        assertTrue(decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN).isAlignedToPanelColumn("number"))
        assertFalse(decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN).isAlignedToPanelColumn("enter"))
        assertFalse(decoded.copy(enabled = false).isAlignedToPanelColumn("enter"))
    }

    @Test
    fun spaceAndDeleteLabelsAndIconTogglesRoundTrip() {
        val cfg = KeyCustomStyleConfig.EMPTY
            .withSpaceStyle(label = "我的空格", englishLabel = "EN Space", showIcon = false)
            .withDeleteStyle(label = "退格", showIcon = false)

        assertTrue(cfg.hasAnyOverride)
        assertEquals("EN Space", cfg.customEnglishSpaceLabel)
        assertEquals("退格", cfg.customDeleteLabel)
        assertFalse(cfg.showDeleteIcon)

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertEquals("我的空格", decoded.customSpaceLabel)
        assertEquals("EN Space", decoded.customEnglishSpaceLabel)
        assertFalse(decoded.showSpaceIcon)
        assertEquals("退格", decoded.customDeleteLabel)
        assertFalse(decoded.showDeleteIcon)

        val restored = decoded
            .withSpaceStyle(englishLabel = "")
            .withDeleteStyle(label = "", showIcon = true)
        val decodedRestored = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(restored))
        assertNull(decodedRestored.customEnglishSpaceLabel)
        assertNull(decodedRestored.customDeleteLabel)
        assertTrue(decodedRestored.showDeleteIcon)
    }

    @Test
    fun stickersRoundTripAndOverhangCalculation() {
        val frontOverhang = StudioStickerItem(
            id = "s1",
            imageFile = "sticker_cat.webp",
            xFraction = 0.85f,
            yFraction = -0.08f,
            widthFraction = 0.26f,
            rotationDeg = -12f,
            alpha = 0.9f,
            behindKeys = false,
            allowTopOverhang = true,
            flipX = true,
            enabled = true,
        )
        val behindClipped = StudioStickerItem(
            id = "s2",
            imageFile = "sticker_flower.webp",
            xFraction = 0.2f,
            yFraction = 0.7f,
            widthFraction = 0.35f,
            behindKeys = true,
            allowTopOverhang = false,
            enabled = false,
        )
        val cfg = KeyCustomStyleConfig.EMPTY.withStickers { listOf(frontOverhang, behindClipped) }

        assertTrue(cfg.hasAnyOverride)
        assertEquals(1, cfg.activeStickers().size)
        assertEquals(StudioStickerItem.MAX_TOP_OVERHANG_DP, cfg.requiredStickerTopOverhangDp())

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertEquals(2, decoded.stickers.size)
        assertEquals(frontOverhang, decoded.stickers[0])
        assertEquals(behindClipped, decoded.stickers[1])
        assertEquals(StudioStickerItem.MAX_TOP_OVERHANG_DP, decoded.requiredStickerTopOverhangDp())

        val noOverhang = decoded.withStickers { list -> list.map { it.copy(allowTopOverhang = false) } }
        assertEquals(0, noOverhang.requiredStickerTopOverhangDp())
        assertFalse(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences().spaceStrokeFilter)
    }

    @Test
    fun row2EdgeGapModesRoundTripAndResetCleanly() {
        val cfg = KeyCustomStyleConfig.EMPTY
            .withRow2GapMode(
                left = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
                right = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            )
        assertTrue(cfg.hasAnyOverride)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, cfg.effectiveRow2LeftGapMode())
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, cfg.effectiveRow2RightGapMode())

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, decoded.effectiveRow2LeftGapMode())
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, decoded.effectiveRow2RightGapMode())

        val paused = decoded.copy(enabled = false)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, paused.effectiveRow2LeftGapMode())
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, paused.effectiveRow2RightGapMode())

        val restored = decoded.withRow2GapMode(
            left = KeyCustomStyleConfig.ROW2_GAP_KEEP,
            right = KeyCustomStyleConfig.ROW2_GAP_KEEP,
        )
        assertFalse(restored.hasAnyOverride)
    }

    @Test
    fun globalPaletteKeyTextColorTakesEffectOverSingleKeyBackgroundAutoContrast() {
        val pink = Color(0xFFE91E63)
        val blue = Color(0xFF2196F3)
        val singleKeyBgOnly = KeyCustomStyleConfig.EMPTY
            .withSkin("a", isDark = false) { it.copy(bgColorArgb = 0xFFFFFFFF.toInt(), bgAlpha = 1f) }
            .withPalette(isDark = false) { it.copy(keyTextArgb = 0xFFE91E63.toInt()) }

        // 有全局按键主字色时，单键仅设背景色不得用自动黑白反色覆盖掉全局主字色
        val resolvedA = singleKeyBgOnly.resolveSkinColors("a", isDark = false, baseBg = Color.Gray, baseText = pink)
        assertEquals(pink, resolvedA?.second)

        // 若单键显式设置了独立文字色，单键文字色优先级仍高于全局主字色
        val withExplicitSingleText = singleKeyBgOnly.withSkin("a", isDark = false) {
            it.copy(textColorArgb = 0xFF2196F3.toInt())
        }
        val resolvedExplicit = withExplicitSingleText.resolveSkinColors("a", isDark = false, baseBg = Color.Gray, baseText = pink)
        assertEquals(blue, resolvedExplicit?.second)

        // 若没有设置全局按键主字色，单键仅设白色底色时仍保留自动深色反色兜底
        val withoutGlobalText = KeyCustomStyleConfig.EMPTY
            .withSkin("a", isDark = false) { it.copy(bgColorArgb = 0xFFFFFFFF.toInt(), bgAlpha = 1f) }
        val resolvedFallback = withoutGlobalText.resolveSkinColors("a", isDark = false, baseBg = Color.Gray, baseText = Color.White)
        assertEquals(Color(0xFF1F1F1F), resolvedFallback?.second)
    }

    @Test
    fun studioImageCropTransformComputeBoundsAndNormalization() {
        assertNull(StudioImageCropTransform.DEFAULT.normalized())
        assertNull(StudioImageCropTransform(scale = 1.0001f, panX = 0.0002f, panY = -0.0002f).normalized())

        val clamped = StudioImageCropTransform(scale = 5f, panX = -2.5f, panY = 3.2f).normalized()!!
        assertEquals(3f, clamped.scale, 0.001f)
        assertEquals(-1f, clamped.panX, 0.001f)
        assertEquals(1f, clamped.panY, 0.001f)

        assertNull(StudioImageCropTransform(scale = Float.NaN, panX = Float.POSITIVE_INFINITY, panY = Float.NEGATIVE_INFINITY).normalized())

        // 400x200 source into 200x200 target -> baseScale = 1.0 -> drawW = 400, drawH = 200, extraX = 100
        val center = StudioImageCropTransform.DEFAULT.computeDrawBounds(400f, 200f, 200f, 200f)
        assertEquals(-100f, center.left, 0.01f)
        assertEquals(0f, center.top, 0.01f)
        assertEquals(400f, center.width, 0.01f)
        assertEquals(200f, center.height, 0.01f)

        val panRight = StudioImageCropTransform(scale = 1f, panX = 1f, panY = 0f).computeDrawBounds(400f, 200f, 200f, 200f)
        assertEquals(0f, panRight.left, 0.01f)

        val panLeft = StudioImageCropTransform(scale = 1f, panX = -1f, panY = 0f).computeDrawBounds(400f, 200f, 200f, 200f)
        assertEquals(-200f, panLeft.left, 0.01f)

        // Zoom 2x -> drawW = 800, drawH = 400, extraX = 300, extraY = 100
        val zoomed = StudioImageCropTransform(scale = 2f, panX = 0.5f, panY = -0.5f).computeDrawBounds(400f, 200f, 200f, 200f)
        assertEquals(800f, zoomed.width, 0.01f)
        assertEquals(400f, zoomed.height, 0.01f)
        assertEquals(-300f + 150f, zoomed.left, 0.01f)
        assertEquals(-100f - 50f, zoomed.top, 0.01f)

        // Shrunk below 1x: 200x200 square GIF placed into 560x160 spacebar
        val fitScale = StudioImageCropTransform.fitInsideScale(200f, 200f, 560f, 160f)
        assertEquals(160f / 560f, fitScale, 0.001f)
        val fitCenter = StudioImageCropTransform(scale = fitScale, panX = 0f, panY = 0f).computeDrawBounds(200f, 200f, 560f, 160f)
        assertEquals(160f, fitCenter.width, 0.05f)
        assertEquals(160f, fitCenter.height, 0.05f)
        assertEquals(200f, fitCenter.left, 0.05f)
        assertEquals(0f, fitCenter.top, 0.05f)

        // Shrunk image can pan freely from left edge (0) to right edge (560 - 160 = 400)
        val fitLeft = StudioImageCropTransform(scale = fitScale, panX = -1f, panY = 0f).computeDrawBounds(200f, 200f, 560f, 160f)
        assertEquals(0f, fitLeft.left, 0.05f)
        val fitRight = StudioImageCropTransform(scale = fitScale, panX = 1f, panY = 0f).computeDrawBounds(200f, 200f, 560f, 160f)
        assertEquals(400f, fitRight.left, 0.05f)

        // Minimum scale clamps to 0.05f and survives normalization
        val tiny = StudioImageCropTransform(scale = 0.01f, panX = 0.5f, panY = -0.5f).normalized()!!
        assertEquals(0.05f, tiny.scale, 0.001f)
        assertEquals(0.5f, tiny.panX, 0.001f)
        assertEquals(-0.5f, tiny.panY, 0.001f)
    }

    @Test
    fun animatedCropTransformsRoundTripAcrossOverlaySingleKeyAndPreedit() {
        val ovLightCrop = StudioImageCropTransform(scale = 1.75f, panX = -0.4f, panY = 0.6f)
        val ovDarkCrop = StudioImageCropTransform(scale = 2.2f, panX = 0.25f, panY = -0.3f)
        val spaceCrop = StudioImageCropTransform(scale = 1.5f, panX = 0.8f, panY = -0.2f)
        val preeditCrop = StudioImageCropTransform(scale = 2.0f, panX = -0.5f, panY = 0.5f)

        val cfg = KeyCustomStyleConfig.EMPTY
            .withSkinImages {
                it.copy(
                    unifiedKeyOverlayEnabled = true,
                    unifiedKeyOverlayAllowSingleKey = true,
                    unifiedKeyOverlayDarkEnabled = true,
                    unifiedKeyOverlayLightFile = "ov_light.gif",
                    unifiedKeyOverlayLightCrop = ovLightCrop,
                    unifiedKeyOverlayDarkFile = "ov_dark.webp",
                    unifiedKeyOverlayDarkCrop = ovDarkCrop,
                )
            }
            .withSkin("space", isDark = false) {
                it.copy(imageFile = "space_anim.gif", imageCrop = spaceCrop)
            }
            .withDockedPreedit {
                it.copy(
                    bgImageLightFile = "preedit_anim.gif",
                    bgImageLightCrop = preeditCrop,
                )
            }

        val json = KeyCustomStyleStore.encode(cfg)
        val decoded = KeyCustomStyleStore.decode(json)

        assertEquals(ovLightCrop.normalized(), decoded.resolveUnifiedKeyOverlayCrop(isDark = false))
        assertEquals(ovDarkCrop.normalized(), decoded.resolveUnifiedKeyOverlayCrop(isDark = true))
        assertEquals(spaceCrop.normalized(), decoded.resolveKeyImageCrop("space", isDark = false))
        assertEquals(preeditCrop.normalized(), decoded.dockedPreedit.bgImageCropFor(isDark = false))
        assertEquals(preeditCrop.normalized(), decoded.dockedPreedit.bgImageCropFor(isDark = true))

        // Clearing image file drops stale crop transform
        val cleared = decoded
            .withSkinImages { it.copy(unifiedKeyOverlayLightFile = null) }
            .withSkin("space", isDark = false) { it.copy(imageFile = null) }
            .withDockedPreedit { it.copy(bgImageLightFile = null) }
        assertNull(cleared.skinImages.unifiedKeyOverlayLightCrop)
        assertNull(cleared.resolveKeyImageCrop("space", isDark = false))
        assertNull(cleared.dockedPreedit.bgImageLightCrop)

        // Default crop omits crop JSON fields
        val defaultOnly = KeyCustomStyleConfig.EMPTY
            .withSkin("space", isDark = false) {
                it.copy(imageFile = "space_static.webp", imageCrop = StudioImageCropTransform.DEFAULT)
            }
        val defaultJson = KeyCustomStyleStore.encode(defaultOnly)
        assertFalse(defaultJson.contains("\"ic\""))

        // mergeSettingsPreservingLocalMedia keeps local animated crops intact
        val merged = KeyCustomStyleStore.mergeSettingsPreservingLocalMedia(
            incoming = KeyCustomStyleConfig.EMPTY.withGlobalCorner(10f),
            current = decoded,
        )
        assertEquals(ovLightCrop.normalized(), merged.skinImages.unifiedKeyOverlayLightCrop)
        assertEquals(spaceCrop.normalized(), merged.skinsFor(false)["space"]?.imageCrop)
        assertEquals(preeditCrop.normalized(), merged.dockedPreedit.bgImageLightCrop)
    }

    @Test
    fun sectionAndCustomLayoutSkinsDoNotLeakFromQwertyWhileFunctionKeysShare() {
        val qwertyRed = 0xFFE11D48.toInt()
        val lxsqBlue = 0xFF2563EB.toInt()
        val spaceGreen = 0xFF10B981.toInt()
        val cfg = KeyCustomStyleConfig.EMPTY
            .withSkin("a", isDark = false) { it.copy(bgColorArgb = qwertyRed) }
            .withSkin("z", isDark = false) { it.copy(bgColorArgb = qwertyRed) }
            .withSkin("space", isDark = false) { it.copy(bgColorArgb = spaceGreen) }
            .withGeometryScope(KeyCustomStyleConfig.sectionScope("qwerty_lxsq17"))
            .withSkin("a", isDark = false) { it.copy(bgColorArgb = lxsqBlue) }

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))

        // 26 键仍保持红色
        val qwerty = decoded.withGeometryScope(null)
        assertEquals(qwertyRed, qwerty.skinFor("a", isDark = false)?.bgColorArgb)
        assertEquals(spaceGreen, qwerty.skinFor("space", isDark = false)?.bgColorArgb)

        // 乱序 17 键读到自己的蓝色 a，合并键 zx 不串读 26 键的 z，空格共享绿色
        val lxsq = decoded.withGeometryScope(KeyCustomStyleConfig.sectionScope("qwerty_lxsq17"))
        assertEquals(lxsqBlue, lxsq.skinFor("a", isDark = false)?.bgColorArgb)
        assertNull(lxsq.skinFor("z", isDark = false))
        assertNull(lxsq.skinFor("zx", isDark = false))
        assertEquals(spaceGreen, lxsq.skinFor("space", isDark = false)?.bgColorArgb)

        // 自定义布局与 14 键同样不串读 26 键单字母皮肤
        val custom = decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
        assertNull(custom.skinFor("a", isDark = false))
        assertNull(custom.skinFor("zx", isDark = false))
        assertEquals(spaceGreen, custom.skinFor("space", isDark = false)?.bgColorArgb)
    }

    @Test
    fun panelUniqueKeysStayUnprefixedWhileT9AndNumberDigitsIsolate() {
        val t9Color = 0xFF0EA5E9.toInt()
        val numColor = 0xFFF59E0B.toInt()
        val railColor = 0xFF8B5CF6.toInt()
        val strokeColor = 0xFF14B8A6.toInt()

        val cfg = KeyCustomStyleConfig.EMPTY
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_T9)
            .withSkin("1", isDark = false) { it.copy(bgColorArgb = t9Color) }
            .withSkin("side_t9", isDark = false) { it.copy(bgColorArgb = railColor) }
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER)
            .withSkin("1", isDark = false) { it.copy(bgColorArgb = numColor) }
            .withSkin("side_number", isDark = false) { it.copy(bgColorArgb = railColor) }
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_STROKE)
            .withSkin("stroke_h", isDark = false) { it.copy(bgColorArgb = strokeColor) }
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_SYMBOL)
            .withSkin("_symbol_cell", isDark = false) { it.copy(bgColorArgb = strokeColor) }

        // 自身已带面板命名空间的专用键不产生 t9:side_t9 / stroke:stroke_h 冗余双前缀
        assertTrue("side_t9" in cfg.lightSkins)
        assertTrue("side_number" in cfg.lightSkins)
        assertTrue("stroke_h" in cfg.lightSkins)
        assertTrue("_symbol_cell" in cfg.lightSkins)
        assertFalse("t9:side_t9" in cfg.lightSkins)
        assertFalse("stroke:stroke_h" in cfg.lightSkins)
        assertFalse("symbol:_symbol_cell" in cfg.lightSkins)

        // 九键与数字键盘的数字键 1 各自按作用域隔离
        assertTrue("t9:1" in cfg.lightSkins)
        assertTrue("number:1" in cfg.lightSkins)
        assertEquals(t9Color, cfg.withGeometryScope(KeyCustomStyleConfig.SCOPE_T9).skinFor("1", false)?.bgColorArgb)
        assertEquals(numColor, cfg.withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER).skinFor("1", false)?.bgColorArgb)
    }

    @Test
    fun inheritedPaletteColorsFlowIntoNumberAndSymbolKeysWhenSingleKeyUnset() {
        val keyBg = 0xFF3C2B73.toInt()
        val keyText = 0xFFFFFFFF.toInt()
        val fnBg = 0xFF15386B.toInt()
        val fnText = 0xFFFFF0D4.toInt()
        val enterBg = 0xFF0A4DA2.toInt()
        val cfg = KeyCustomStyleConfig.EMPTY.withPalette(isDark = false) {
            it.copy(
                keyBgArgb = keyBg,
                keyTextArgb = keyText,
                functionKeyBgArgb = fnBg,
                functionKeyTextArgb = fnText,
                enterKeyBgArgb = enterBg,
            )
        }
        val numCfg = cfg.withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER)
        assertEquals(keyBg, numCfg.inheritedBgArgb("2", isDark = false))
        assertEquals(keyText, numCfg.inheritedTextArgb("2", isDark = false))
        assertEquals(fnBg, numCfg.inheritedBgArgb("back", isDark = false))
        assertEquals(fnText, numCfg.inheritedTextArgb("back", isDark = false))
        assertEquals(enterBg, numCfg.inheritedBgArgb("enter", isDark = false))

        val symCfg = cfg.withGeometryScope(KeyCustomStyleConfig.SCOPE_SYMBOL)
        assertEquals(keyBg, symCfg.inheritedBgArgb("_symbol_cell", isDark = false))
        assertEquals(keyText, symCfg.inheritedTextArgb("_symbol_cell", isDark = false))
        assertEquals(fnBg, symCfg.inheritedBgArgb("back", isDark = false))
        assertEquals(fnText, symCfg.inheritedTextArgb("back", isDark = false))
    }
}
