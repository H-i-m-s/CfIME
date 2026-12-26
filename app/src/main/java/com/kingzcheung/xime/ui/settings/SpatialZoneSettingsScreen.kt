package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.twotone.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.keyboard.KeyboardPanelLaunch
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.CandidateCommentContent
import com.kingzcheung.xime.settings.CandidateCommentMode
import com.kingzcheung.xime.settings.CandidateRightKey
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.settings.LetterLayouts
import com.kingzcheung.xime.settings.OrientationLayouts
import com.kingzcheung.xime.settings.RadicalReadingPlace
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SkinExportOptions
import com.kingzcheung.xime.settings.SkinImportOptions
import com.kingzcheung.xime.settings.SkinImportPreview
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP
import com.kingzcheung.xime.ui.keyboard.BOTTOM_LIFT_SIDE_PADDING_MAX
import com.kingzcheung.xime.ui.keyboard.BOTTOM_LIFT_SIDE_PADDING_MIN
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.bottomLiftIcon
import com.kingzcheung.xime.ui.keyboard.openSideSymbolEditor
import com.kingzcheung.xime.ui.keyboard.rememberInlineQuickActionEditing
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.KeyShape
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette
import com.kingzcheung.xime.viewmodel.KeyEffectSettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 空间直觉设置的四大视觉显示块：首页打开直接看到实时键盘预览，点哪块区域进入哪块区域的专属分区页。
 * 摘自 Cj SpatialZoneSettingsScreen.kt:130-143。
 */
internal enum class SettingsZone(val key: String, val title: String) {
    PREEDIT("preedit", "编码显示区"),
    CANDIDATE("candidate", "候选栏与工具栏"),
    KEYBOARD("keyboard", "主键盘按键区"),
    BOTTOM_LIFT("bottom_lift", "底部留白与快捷栏");

    companion object {
        fun fromKey(key: String?): SettingsZone = entries.firstOrNull { it.key == key } ?: KEYBOARD
    }
}

/** 当前生效的自定义布局（不是内置方案自带 section 时返回 section id）。摘 Cj :156-164。 */
private fun detectActiveExtraSection(context: Context): String? {
    val schemaId = SettingsPreferences.getCurrentSchema(context)
    if (CustomKeyboardLayouts.isCustom(schemaId)) return null
    val sec = KeysConfigHelper.mergedSectionForSchema(schemaId) ?: return null
    if (sec == InputLayout.MERGED14.id || sec in LetterLayouts.sectionLayoutIds) return null
    return sec
}

/** 当前输入方案的键盘形态；Cj 用 InputProfiles.current，Cf 的等价接口是 InputProfiles.describe。摘 Cj :166-178。 */
internal fun detectActiveFormChip(context: Context): KeyboardFormChip {
    val schemaId = SettingsPreferences.getCurrentSchema(context)
    if (CustomKeyboardLayouts.isCustom(schemaId)) return KeyboardFormChip.CUSTOM
    val profile = InputProfiles.describe(schemaId)
    return when (profile.layout.kind) {
        LayoutKind.T9 -> KeyboardFormChip.T9
        LayoutKind.MERGED -> KeyboardFormChip.FOURTEEN
        LayoutKind.STROKE_KEYPAD -> KeyboardFormChip.STROKE
        LayoutKind.NUMBER -> KeyboardFormChip.NUMBER
        LayoutKind.HANDWRITING -> KeyboardFormChip.HANDWRITING
        else -> KeyboardFormChip.QWERTY
    }
}

private data class CanvasPalette(
    val kbBg: Color,
    val keyBg: Color,
    val specialBg: Color,
    val enterBg: Color,
    val keyText: Color,
    val specialText: Color,
    val candBg: Color,
    val preeditBg: Color,
    val preeditText: Color,
    val candText: Color,
    val candSelectedText: Color,
    val bottomBg: Color,
)

/**
 * 画布配色：以键盘主题（KeyboardColorScheme）为底，叠加皮肤调色板（KeyCustomStyleConfig.paletteFor）与候选栏中性色。
 * 编码条颜色走 [resolvePreeditPreviewStyle]：bubble 读悬浮配置，line 底透明（用候选栏底），block / strip 读贴边配置。
 */
private fun resolveCanvasColors(
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences? = null,
): CanvasPalette {
    val p = customStyle.paletteFor(isDark)
    val kbBg = p.keyboardBgArgb?.let(::Color) ?: if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
    val keyBg = p.keyBgArgb?.let(::Color) ?: if (isDark) scheme.keyBgDark else scheme.keyBgLight
    val specialBg = p.functionKeyBgArgb?.let(::Color) ?: if (isDark) scheme.specialKeyDark else scheme.specialKeyLight
    val enterBg = p.enterKeyBgArgb?.let(::Color) ?: (if (isDark) scheme.enterKeyDark else scheme.enterKeyLight) ?: specialBg
    val keyText = p.keyTextArgb?.let(::Color) ?: if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
    val specialText = p.functionKeyTextArgb?.let(::Color)
        ?: (if (isDark) scheme.specialKeyTextColorDark else scheme.specialKeyTextColorLight) ?: keyText
    val candBg = p.candidateBarBgArgb?.let(::Color) ?: if (isDark) scheme.candidateBarBgDark else scheme.candidateBarBgLight
    val neutral = resolveNeutralCandidateInputPalette(isDark)
    val candText = p.candidateTextArgb?.let(::Color) ?: neutral.candidateText
    val candSelectedText = p.candidateSelectedTextArgb?.let(::Color) ?: neutral.selectedText
    val preeditStyle = inputSettings?.preeditStyle ?: SettingsPreferences.PREEDIT_STYLE_BUBBLE
    val preeditPreview = resolvePreeditPreviewStyle(
        preeditStyle = preeditStyle,
        scheme = scheme,
        isDark = isDark,
        customStyle = customStyle,
        defaultFloatingOpacity = inputSettings?.preeditBubbleOpacity
            ?: SettingsPreferences.DEFAULT_PREEDIT_BUBBLE_OPACITY,
    )
    val inCandidateBar = inputSettings?.inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR
    // 编码条（画在候选栏里）才走皮肤样式；显示在输入框时预览条只是占位，保持原样。
    val preeditBg = if (!inCandidateBar) specialBg.copy(alpha = 0.6f)
        else if (preeditPreview.isInlineLine) candBg else preeditPreview.bgColor
    val preeditText = if (!inCandidateBar) candText else preeditPreview.textColor
    val bottomBg = p.bottomBarBgArgb?.let(::Color) ?: specialBg.copy(alpha = 0.45f)
    return CanvasPalette(
        kbBg = kbBg,
        keyBg = keyBg,
        specialBg = specialBg,
        enterBg = enterBg,
        keyText = keyText,
        specialText = specialText,
        candBg = candBg,
        preeditBg = preeditBg,
        preeditText = preeditText,
        candText = candText,
        candSelectedText = candSelectedText,
        bottomBg = bottomBg,
    )
}

/** 背景图片按文件解码成位图；Cf 没有 Cj 的 rememberUnifiedBgFileBitmap，这里用一个最小的等价物。 */
@Composable
private fun rememberDisplayBitmap(file: java.io.File?): ImageBitmap? {
    return remember(file?.path, file?.lastModified()) {
        file?.takeIf { it.isFile }?.let {
            runCatching { android.graphics.BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull()
        }
    }
}

/* ========================================================================== */
/* 首页交互式键盘总览画布：四个真实分区显示块，点击直达对应分区页                 */
/* ========================================================================== */

@Composable
internal fun SpatialHomeKeyboardCanvas(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    onOpenZone: (SettingsZone) -> Unit,
) {
    val themeId = remember(tick) { SettingsPreferences.getKeyboardTheme(context) }
    val darkMode = remember(tick) { SettingsPreferences.getDarkMode(context) }
    val systemDark = isSystemInDarkTheme()
    val isDark = when (darkMode) {
        0 -> false
        1 -> true
        else -> systemDark
    }
    val scheme = remember(themeId, tick) { KeyboardThemes.getThemeById(themeId) }
    val activeForm = remember(tick) { detectActiveFormChip(context) }

    LaunchedEffect(customStyle.typography) {
        val t = customStyle.activeTypography()
        AppFonts.setStudioFontOverride(
            keyFontFile = t.resolvedKeyFont(),
            candidateFontFile = t.resolvedCandidateFont(),
            commentFontFile = t.resolvedCommentFont(),
        )
    }

    val rawColors = resolveCanvasColors(scheme, isDark, customStyle, inputSettings)
    val homeCardBg = MaterialTheme.colorScheme.surfaceContainerLow
    val homeBarBg = MaterialTheme.colorScheme.surfaceContainer
    fun syncHomeBlack(c: Color, fallback: Color): Color =
        if (isDark && c.alpha > 0.5f && c.luminance() < 0.015f) fallback else c
    val colors = rawColors.copy(
        kbBg = syncHomeBlack(rawColors.kbBg, homeCardBg),
        candBg = syncHomeBlack(rawColors.candBg, homeBarBg),
        preeditBg = syncHomeBlack(rawColors.preeditBg, homeBarBg),
        bottomBg = syncHomeBlack(rawColors.bottomBg, homeBarBg),
    )
    val previewBgFile = remember(tick, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayFile(context, isDark)
    }
    val previewBgImg = rememberDisplayBitmap(previewBgFile)
    val previewBgVeil = remember(tick, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayVeil(context, isDark)
    }
    val keyShape = remember(tick) { SettingsPreferences.getKeyShape(context) }
    val keyCorner = customStyle.resolveCornerRadius(null, 7.dp).coerceAtMost(14.dp)
    val typo = customStyle.activeTypography()
    val keyFont = AppFonts.keyFontFamily
    val candFont = AppFonts.candidateFontFamily
    val keyWeight = typo.keyWeightOr(FontWeight.Normal)

    val homeZoneBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
    val homeSampleTextStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        lineHeight = 13.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // 1. 编码显示区热块
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .height(32.dp)
                    .clickable { onOpenZone(SettingsZone.PREEDIT) },
                shape = RoundedCornerShape(8.dp),
                color = colors.preeditBg,
                border = homeZoneBorder,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = when {
                            !inputSettings.showPreeditPreview -> "编码隐藏"
                            inputSettings.inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX -> "ming'tian（输入框）"
                            else -> "ming'tian"
                        },
                        style = homeSampleTextStyle.copy(
                            fontFamily = candFont,
                            fontWeight = typo.preeditWeightOr(FontWeight.Medium),
                        ),
                        color = colors.preeditText,
                        maxLines = 1,
                    )
                    ZoneMiniHintBadge("编码")
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.TwoTone.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "点击键盘对应部位进入设置",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        // 整块键盘画布容器
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.kbBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (previewBgImg != null) {
                    Image(
                        bitmap = previewBgImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    if (previewBgVeil > 0.001f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background((if (isDark) Color.Black else Color.White).copy(alpha = previewBgVeil)),
                        )
                    }
                }
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // 2. 候选栏与工具栏热块
                    fun contrastRatio(a: Color, b: Color): Float {
                        val l1 = maxOf(a.luminance(), b.luminance())
                        val l2 = minOf(a.luminance(), b.luminance())
                        return (l1 + 0.05f) / (l2 + 0.05f)
                    }
                    val candRef = if (previewBgImg != null && previewBgVeil > 0.001f) {
                        if (isDark) Color.Black else Color.White
                    } else colors.kbBg
                    val readableCandSelected = if (contrastRatio(colors.candSelectedText, candRef) >= 3.0f) {
                        colors.candSelectedText
                    } else if (candRef.luminance() > 0.45f) Color(0xFF1C1C1E) else Color(0xFFF5F5F7)
                    val readableCandNormal = if (contrastRatio(colors.candText, candRef) >= 3.0f) {
                        colors.candText
                    } else if (candRef.luminance() > 0.45f) Color(0xFF48484A) else Color(0xFFD0D0D4)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clickable { onOpenZone(SettingsZone.CANDIDATE) },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        border = homeZoneBorder,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "明天",
                                color = readableCandSelected,
                                fontWeight = typo.candidateWeightOr(FontWeight.SemiBold, isSelected = true),
                                fontFamily = candFont,
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Text(
                                "明天下午",
                                color = readableCandNormal,
                                fontWeight = typo.candidateWeightOr(FontWeight.Normal, isSelected = false),
                                fontFamily = candFont,
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Text(
                                "明天见",
                                color = readableCandNormal,
                                fontWeight = typo.candidateWeightOr(FontWeight.Normal, isSelected = false),
                                fontFamily = candFont,
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Spacer(Modifier.weight(1f))
                            ZoneMiniHintBadge("候选/工具栏")
                        }
                    }

                    // 3. 主键盘按键区热块（按当前键盘形态画真实按键轮廓）
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenZone(SettingsZone.KEYBOARD) },
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Transparent,
                        border = homeZoneBorder,
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                            val previewTypo = if (activeForm == KeyboardFormChip.T9 || activeForm == KeyboardFormChip.STROKE) {
                                typo.forNineGrid()
                            } else typo
                            StudioOutlineKeyboardPreview(
                                form = activeForm,
                                colors = colors,
                                inputSettings = inputSettings,
                                customStyle = customStyle,
                                isDark = isDark,
                                keyShape = keyShape,
                                keyCorner = keyCorner,
                                keyWeight = previewTypo.keyWeightOr(FontWeight.Normal),
                                keyFont = keyFont,
                                keyTextScale = previewTypo.keyTextScale ?: 1f,
                                modifier = Modifier.fillMaxWidth().height(132.dp),
                            )
                        }
                    }

                    // 4. 底部留白与快捷栏热块
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clickable { onOpenZone(SettingsZone.BOTTOM_LIFT) },
                        shape = RoundedCornerShape(8.dp),
                        color = colors.bottomBg,
                        border = homeZoneBorder,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (inputSettings.bottomLiftActions) inputSettings.bottomLiftLeftAction.label else " ",
                                color = colors.keyText.copy(alpha = 0.8f),
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Spacer(Modifier.weight(1f))
                            ZoneMiniHintBadge("底栏留白")
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (inputSettings.bottomLiftActions) inputSettings.bottomLiftRightAction.label else " ",
                                color = colors.keyText.copy(alpha = 0.8f),
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoneMiniHintBadge(label: String) {
    Surface(
        modifier = Modifier.height(20.dp),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Default,
                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                softWrap = false,
                maxLines = 1,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/* ========================================================================== */
/* 四分区二级页：局部预览 + 分区横向标签 + 滚动内容                               */
/* ========================================================================== */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SpatialZoneSettingsScreen(
    zone: SettingsZone,
    initialTabKey: String? = null,
    onBack: () -> Unit,
    onThemeChanged: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    val scrollScope = rememberCoroutineScope()
    var prefRev by remember { mutableIntStateOf(0) }
    val systemDark = isSystemInDarkTheme()
    val darkMode = remember(prefRev) { SettingsPreferences.getDarkMode(context) }
    val effectiveDark = when (darkMode) {
        0 -> false
        1 -> true
        else -> systemDark
    }
    val themeId = remember(prefRev) { SettingsPreferences.getKeyboardTheme(context) }
    val scheme = remember(themeId, prefRev) { KeyboardThemes.getThemeById(themeId) }

    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> prefRev++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val zoneTabs = remember(zone) { SettingsZoneStructure.tabs(zone) }
    val initialSelection = remember(zone, initialTabKey) { SettingsZoneStructure.resolve(zone, initialTabKey) }
    // 这一页实例在路由里写的主标签（tab 里写的那个，不是用户点芯片后临时换到的）：
    // 路由没带主标签或不认识时为 null，不接外部来的定位请求。
    val routePrimaryKey = remember(zone, initialTabKey) { SettingsZoneStructure.routePrimary(zone, initialTabKey) }
    // 本页在设置导航图里的条目 id（认领高亮时区分同一路由的新旧两页）；不在导航图里时为 null。
    val pageId = settingsPageId()
    // 这一页实例的创建时刻（与请求登记同一个时钟）：同一路由的新旧两页路由一样，只能靠时刻分开。
    val pageCreatedAt = remember { SettingsSearchFocus.pageCreatedAt() }
    var activePrimaryKey by rememberSaveable(zone.key, initialTabKey) { mutableStateOf(initialSelection.primaryKey) }
    var activeSubTabKey by rememberSaveable(zone.key, initialTabKey) { mutableStateOf(initialSelection.subKey) }
    var previewExpanded by rememberSaveable(zone.key) { mutableStateOf(true) }
    val contentScrollState = rememberScrollState()

    /** 按落点切到对应主标签与子标签；调用方已核对落点属于本分区。 */
    fun applyPlace(place: SettingsPlace) {
        activePrimaryKey = place.primary
        activeSubTabKey = SettingsZoneStructure.resolvedSubKey(place)
    }

    fun selectPrimary(key: String) {
        val primary = SettingsZoneStructure.primary(zone, key) ?: return
        activePrimaryKey = primary.key
        activeSubTabKey = primary.defaultSubKey
    }

    // 搜索点开结果后请求已经在手上（点结果时就登记了），新页按落点切到目标页并接管请求；
    // 落点是别的分区、没有落点，或本页比请求创建更早（同路由旧页、同分区另页）都不动本页。
    val searchFocusRequest = SettingsSearchFocus.request
    LaunchedEffect(searchFocusRequest, pageId, zone, routePrimaryKey) {
        val r = searchFocusRequest ?: return@LaunchedEffect
        val place = r.place ?: return@LaunchedEffect
        if (!r.targetsPage(zone, routePrimaryKey, pageCreatedAt)) return@LaunchedEffect
        applyPlace(place)
        pageId?.let { r.bind(it) }
    }
    LaunchedEffect(activePrimaryKey) {
        if (SettingsSearchFocus.request == null && contentScrollState.value != 0) {
            contentScrollState.scrollTo(0)
        }
    }
    val resetScrollToTop: () -> Unit = {
        scrollScope.launch {
            if (SettingsSearchFocus.request == null && contentScrollState.value != 0) {
                contentScrollState.scrollTo(0)
            }
        }
    }

    // 皮肤包导出/导入（Cj SpatialZoneSettingsScreen.kt:617-730）：外观标签的「贴图配置」与模板面板的回调都到这里
    var exportDialogOpen by remember { mutableStateOf(false) }
    var pendingExportOptions by remember { mutableStateOf(SkinExportOptions()) }
    var importPreview by remember { mutableStateOf<SkinImportPreview?>(null) }
    var skinIoBusy by remember { mutableStateOf(false) }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        skinIoBusy = true
        scrollScope.launch {
            val res = withContext(Dispatchers.IO) {
                StudioSkinPackageManager.exportToUri(context, uri, customStyle, pendingExportOptions)
            }
            skinIoBusy = false
            res.onSuccess { stats ->
                val parts = buildList {
                    if (stats.imageCount > 0) add("${stats.imageCount} 张贴图")
                    if (stats.fontCount > 0) add("${stats.fontCount} 个字体")
                    if (stats.layoutCount > 0) add("${stats.layoutCount} 个自定义布局")
                }
                val detail = if (parts.isEmpty()) "" else "（含 ${parts.joinToString("，")}）"
                android.widget.Toast.makeText(context, "已导出配置包$detail", android.widget.Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "导出配置包失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        skinIoBusy = true
        scrollScope.launch {
            val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.inspectUri(context, uri) }
            skinIoBusy = false
            res.onSuccess { preview ->
                StudioSkinPackageManager.discardPreview(importPreview)
                importPreview = preview
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "解析配置包失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchImportPicker() {
        importZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    if (exportDialogOpen) {
        ZonePackageExportDialog(
            context = context,
            customStyle = customStyle,
            prefRev = prefRev,
            busy = skinIoBusy,
            onDismiss = { exportDialogOpen = false },
            onShare = { opts ->
                exportDialogOpen = false
                skinIoBusy = true
                scrollScope.launch {
                    val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.exportForShare(context, customStyle, opts) }
                    skinIoBusy = false
                    res.onSuccess { (shareUri, _) ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "分享自定义配置包")) }
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "生成分享包失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSaveFile = { opts ->
                pendingExportOptions = opts
                exportDialogOpen = false
                exportZipLauncher.launch(StudioSkinPackageManager.suggestedFileName(opts.skinName))
            },
        )
    }

    val activeImport = importPreview
    if (activeImport != null) {
        ZonePackageImportDialog(
            preview = activeImport,
            busy = skinIoBusy,
            onDismiss = {
                StudioSkinPackageManager.discardPreview(activeImport)
                importPreview = null
            },
            onConfirm = { opts ->
                skinIoBusy = true
                scrollScope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StudioSkinPackageManager.applyImportedPackageDetailed(context, activeImport, opts)
                    }
                    skinIoBusy = false
                    importPreview = null
                    res.onSuccess { applied ->
                        prefRev++
                        onThemeChanged()
                        val layoutHint = if (applied.importedLayoutNames.isNotEmpty()) {
                            "，已导入布局：${applied.importedLayoutNames.joinToString("、")}"
                        } else ""
                        val backupHint = if (applied.backupSlotName != null) "，已备份原皮肤" else ""
                        val savedHint = applied.savedSlotName?.let { "，已保存到本地皮肤位「$it」" }.orEmpty()
                        android.widget.Toast.makeText(context, "已导入「${activeImport.skinName}」$layoutHint$backupHint$savedHint", android.widget.Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "套用配置包失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    val currentTabKey = activePrimaryKey
    val selectedPrimaryIdx = zoneTabs.indexOfFirst { it.key == activePrimaryKey }.coerceAtLeast(0)
    val previewExample = when (zone) {
        SettingsZone.CANDIDATE, SettingsZone.PREEDIT -> KeyboardPanelLaunch.Example.Candidates
        else -> KeyboardPanelLaunch.Example.Keyboard
    }

    // 说明里的「」指路：有落点且就是本分区，就按落点切页并高亮；落点在别的分区或没有落点（别页设置），
    // 交给外层页面跳转。不再按锚点名猜子标签，落点合法性由类型与索引测试保证。
    val parentJump = LocalSettingsJump.current
    val zoneJump: (SettingsSearchEntry) -> Unit = { entry ->
        val place = entry.place
        if (place != null && place.zone == zone) {
            applyPlace(place)
            SettingsSearchFocus.open(entry)
            // 页内指路是本实例自己切的（创建早于请求），直接把请求归给本页，旧页锚点不抢。
            pageId?.let { SettingsSearchFocus.request?.bind(it) }
        } else {
            parentJump?.invoke(entry)
        }
    }

    // 底部留白校准的气泡状态挂在页面这一层，内容里点开的气泡由它定位
    val bottomBubble = remember { BottomLiftBubbleState() }
    if (LocalOnBackPressedDispatcherOwner.current != null && bottomBubble.isOpen) {
        BackHandler { bottomBubble.dismiss() }
    }

    CompositionLocalProvider(LocalSettingsJump provides zoneJump) {
        KeyboardSettingsScaffold(
            title = zone.title,
            onBack = onBack,
            preview = true,
            example = previewExample,
            actions = {
                TextButton(onClick = { previewExpanded = !previewExpanded }) {
                    Text(if (previewExpanded) "收起预览" else "展开预览")
                }
            },
        ) { contentMod ->
            Column(modifier = contentMod) {
                if (previewExpanded) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        ZoneLocalPreviewStrip(
                            zone = zone,
                            context = context,
                            tick = prefRev,
                            scheme = scheme,
                            isDark = effectiveDark,
                            inputSettings = inputSettings,
                            customStyle = customStyle,
                        )
                    }
                }

                // 只有一个分页的区（底部留白与快捷栏）不画分页条。
                if (zoneTabs.size > 1) {
                    if (zoneTabs.size >= 5) {
                        ScrollableTabRowWithHint(
                            selectedTabIndex = selectedPrimaryIdx,
                            edgePadding = 12.dp,
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary,
                            indicator = {
                                TabRowDefaults.PrimaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(selectedPrimaryIdx, matchContentSize = true),
                                    color = MaterialTheme.colorScheme.primary,
                                    height = 3.dp,
                                )
                            },
                        ) {
                            zoneTabs.forEach { tab ->
                                val selected = tab.key == activePrimaryKey
                                Tab(
                                    selected = selected,
                                    onClick = {
                                        selectPrimary(tab.key)
                                        resetScrollToTop()
                                    },
                                    selectedContentColor = MaterialTheme.colorScheme.primary,
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    text = {
                                        Text(tab.label, maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                                    },
                                )
                            }
                        }
                    } else {
                        PrimaryTabRow(
                            selectedTabIndex = selectedPrimaryIdx,
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary,
                            indicator = {
                                TabRowDefaults.PrimaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(selectedPrimaryIdx, matchContentSize = true),
                                    color = MaterialTheme.colorScheme.primary,
                                    height = 3.dp,
                                )
                            },
                        ) {
                            zoneTabs.forEach { tab ->
                                val selected = tab.key == activePrimaryKey
                                Tab(
                                    selected = selected,
                                    onClick = {
                                        selectPrimary(tab.key)
                                        resetScrollToTop()
                                    },
                                    selectedContentColor = MaterialTheme.colorScheme.primary,
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    text = {
                                        Text(tab.label, maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                                    },
                                )
                            }
                        }
                    }
                }

                val tick = prefRev
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .bottomLiftBubbleTouches(bottomBubble)
                        .settingsVerticalScroll(contentScrollState)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (zone) {
                        SettingsZone.PREEDIT -> PreeditZoneBody(
                            tabKey = currentTabKey,
                            context = context,
                            tick = tick,
                            inputSettings = inputSettings,
                            scheme = scheme,
                            isDark = effectiveDark,
                            customStyle = customStyle,
                            onNavigate = onNavigate,
                        )
                        SettingsZone.CANDIDATE -> CandidateZoneBody(
                            tabKey = currentTabKey,
                            context = context,
                            tick = tick,
                            inputSettings = inputSettings,
                            onNavigate = onNavigate,
                        )
                        SettingsZone.KEYBOARD -> KeyboardZoneBody(
                            tabKey = currentTabKey,
                            subTabKey = activeSubTabKey,
                            context = context,
                            tick = tick,
                            themeId = themeId,
                            darkMode = darkMode,
                            isDark = effectiveDark,
                            scheme = scheme,
                            inputSettings = inputSettings,
                            customStyle = customStyle,
                            onThemeChanged = onThemeChanged,
                            onExportSkin = { exportDialogOpen = true },
                            onImportSkin = { launchImportPicker() },
                            onNavigate = onNavigate,
                            onOpenSingleKeySound = {
                                zoneJump(
                                    settingsPlaceEntry(
                                        "单键音效",
                                        "",
                                        SettingsPlace(SettingsZone.KEYBOARD, "keys"),
                                        anchor = "单键音效",
                                    ),
                                )
                            },
                            onSelectSubTab = { key -> activeSubTabKey = key },
                            onResetScroll = resetScrollToTop,
                        )
                        SettingsZone.BOTTOM_LIFT -> FixedBottomCalibrationSettings(bottomBubble)
                    }
                }
            }
        }
    }
}

/* ========================================================================== */
/* 四分区内容体                                                                */
/* ========================================================================== */

@Composable
private fun PreeditZoneBody(
    tabKey: String,
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    onNavigate: (String) -> Unit,
) {
    if (tabKey == "display") {
        var inputTextLocation by remember { mutableStateOf(SettingsPreferences.getInputTextLocation(context)) }
        StudioPanelCard(
            title = "编码显示位置",
            scope = "未上屏的编码显示在输入框还是候选栏",
            searchKeys = listOf("编码显示", "编码显示位置"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(150.dp).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CodeDisplayCard(
                    title = "显示在输入框",
                    isSelected = inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX,
                    showCodeInInputBox = true,
                    onClick = {
                        inputTextLocation = SettingsPreferences.INPUT_TEXT_INPUT_BOX
                        SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_INPUT_BOX)
                    },
                    modifier = Modifier.weight(1f),
                )
                CodeDisplayCard(
                    title = "显示在候选栏",
                    isSelected = inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
                    showCodeInInputBox = false,
                    onClick = {
                        inputTextLocation = SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR
                        SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
                var showPreview by remember(tick) { mutableStateOf(SettingsPreferences.showPreeditPreview(context)) }
                StudioSwitchRow(
                    title = "显示拼音编辑栏",
                    subtitle = "打字时显示拼音，部分方案可点按修改",
                    checked = showPreview,
                ) {
                    showPreview = it
                    SettingsPreferences.setShowPreeditPreview(context, it)
                }
                if (showPreview) {
                    var preeditStyle by remember(tick) { mutableStateOf(SettingsPreferences.preeditStyle(context)) }
                    var preeditAlign by remember(tick) { mutableStateOf(SettingsPreferences.preeditAlign(context)) }
                    val styles = listOf(
                        Triple(SettingsPreferences.PREEDIT_STYLE_BUBBLE, "气泡", "浮在键盘上方，会挡住一点输入框"),
                        Triple(SettingsPreferences.PREEDIT_STYLE_LINE, "小标签", "贴着键盘上边，和拼音一样宽，不挡输入框"),
                        Triple(SettingsPreferences.PREEDIT_STYLE_BLOCK, "方块", "比小标签更高、字更大，不挡输入框"),
                        Triple(SettingsPreferences.PREEDIT_STYLE_STRIP, "整行", "键盘加高一行放拼音，和键盘连成一块。"),
                    )
                    val aligns = listOf(
                        SettingsPreferences.PREEDIT_ALIGN_LEFT to "靠左",
                        SettingsPreferences.PREEDIT_ALIGN_CENTER to "居中",
                        SettingsPreferences.PREEDIT_ALIGN_RIGHT to "靠右",
                    )
                    Column(
                        Modifier.fillMaxWidth().settingsSearchAnchor("拼音位置", bleed = 16.dp, bleedVertical = 6.dp),
                    ) {
                        Text("拼音位置", style = MaterialTheme.typography.titleSmall)
                        styles.chunked(2).forEach { pair ->
                            Row(
                                Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { (style, label, _) ->
                                    PreeditStyleCard(
                                        title = label,
                                        style = style,
                                        isSelected = preeditStyle == style,
                                        onClick = {
                                            preeditStyle = style
                                            SettingsPreferences.setPreeditStyle(context, style)
                                        },
                                        modifier = Modifier.weight(1f),
                                        align = preeditAlign,
                                    )
                                }
                            }
                        }
                        styles.firstOrNull { it.first == preeditStyle }?.let { (_, _, description) ->
                            Text(
                                description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().settingsSearchAnchor("拼音靠哪边", bleed = 16.dp, bleedVertical = 6.dp),
                    ) {
                        Text("拼音靠哪边", style = MaterialTheme.typography.titleSmall)
                        Row(
                            Modifier.fillMaxWidth().height(140.dp).padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            aligns.forEach { (align, label) ->
                                PreeditStyleCard(
                                    title = label,
                                    style = preeditStyle,
                                    isSelected = preeditAlign == align,
                                    onClick = {
                                        preeditAlign = align
                                        SettingsPreferences.setPreeditAlign(context, align)
                                    },
                                    modifier = Modifier.weight(1f),
                                    align = align,
                                    testTag = "preedit-align:$align",
                                )
                            }
                        }
                    }
                    if (preeditStyle != SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
                        var lineCorrected by remember(tick) { mutableStateOf(SettingsPreferences.preeditLineCorrected(context)) }
                        StudioSwitchRow(
                            title = "拼音显示改正后的读音",
                            subtitle = "首选是纠错来的词时，拼音换成改正后的读音，改动的字母标红。关掉时照打的字母显示",
                            checked = lineCorrected,
                        ) {
                            lineCorrected = it
                            SettingsPreferences.setPreeditLineCorrected(context, it)
                        }
                    }
                    if (preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
                        var bubbleOpacity by remember(tick) { mutableStateOf(SettingsPreferences.preeditBubbleOpacity(context)) }
                        StudioSliderRow(
                            title = "拼音气泡不透明度",
                            valueLabel = "${(bubbleOpacity * 100).roundToInt()}%",
                            value = bubbleOpacity.coerceIn(0.2f, 1f),
                            valueRange = 0.2f..1f,
                            steps = 15,
                            searchAliases = listOf("拼音气泡不透明度"),
                        ) {
                            bubbleOpacity = SettingsPreferences.normalizePreeditBubbleOpacity(it)
                            SettingsPreferences.setPreeditBubbleOpacity(context, bubbleOpacity)
                        }
                    }
                    var preeditTones by remember(tick) { mutableStateOf(SettingsPreferences.preeditTones(context)) }
                    StudioSwitchRow(
                        title = "拼音显示声调",
                        subtitle = "按首选字标调，如 jiù'shì'zhè'yàng，只改显示",
                        checked = preeditTones,
                    ) {
                        preeditTones = it
                        SettingsPreferences.setPreeditTones(context, it)
                    }
                }
            }
        }
        // 编码区皮肤样式（Cj 的「编码外观样式」面板，位置对应 Cj SpatialZoneSettingsScreen.kt:1008-1011）：
        // 只当编码预览开着且显示在候选栏时才有意义。
        if (inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR &&
            SettingsPreferences.showPreeditPreview(context)
        ) {
            StudioPanelCard(
                title = "编码区皮肤样式",
                scope = "自定义颜色、尺寸、字体、边框与背景图，随当前编码形态联动",
                searchKeys = listOf("编码区外观", "拼音气泡"),
            ) {
                val preeditStyle = SettingsPreferences.preeditStyle(context)
                // Cf 的「小标签」用只改对齐/字号/字色的精简面板；气泡读悬浮配置，方块与整行共用贴边配置。
                if (preeditStyle == SettingsPreferences.PREEDIT_STYLE_LINE) {
                    StudioPreeditInlineLinePanel(
                        context = context,
                        scheme = scheme,
                        isDark = isDark,
                        customStyle = customStyle,
                    )
                } else {
                    StudioPreeditCustomizationPanel(
                        context = context,
                        activePreeditMode = preeditStyle,
                        scheme = scheme,
                        isDark = isDark,
                        customStyle = customStyle,
                        defaultFloatingOpacity = inputSettings.preeditBubbleOpacity,
                    )
                }
            }
        }
    } else {
        var showPreview by remember(tick) { mutableStateOf(SettingsPreferences.showPreeditPreview(context)) }
        StudioPanelCard(title = "编码预览开关", scope = "控制打字时的编码展示策略") {
            StudioSwitchRow(
                title = "显示编码预览",
                subtitle = "打字时显示未上屏的拼音编码",
                checked = showPreview,
            ) {
                showPreview = it
                SettingsPreferences.setShowPreeditPreview(context, it)
            }
            // Cj 的「展开候选时显示编码」(showPreeditOnExpandedCandidates) Cf 没有对应偏好，不搬；
            // 编码区皮肤样式只作用于现行的四种形态（bubble ↔ 悬浮，line ↔ 极简小行，block/strip ↔ 贴边）。
        }
        StudioPanelCard(title = "拼音纠错与双拼编码", scope = "编码纠错提示与双拼原始编码展示") {
            DoublePinyinRawPreeditToggle()
            var showCorrectionMarks by remember(tick) { mutableStateOf(SettingsPreferences.showCorrectionMarks(context)) }
            StudioSwitchRow(
                title = "显示纠错标记",
                subtitle = "在纠错候选旁显示改正后的拼音",
                checked = showCorrectionMarks,
            ) {
                showCorrectionMarks = it
                SettingsPreferences.setShowCorrectionMarks(context, it)
            }
        }
        StudioPanelCard(title = "语言与辅助码", scope = "Cf 独有的辅助码与日语输入设置") {
            StudioJumpLinkRow("辅助码", "字形、声调辅助码，候选栏辅键与笔画筛选", onClick = { onNavigate(SettingsRoutes.AuxCode) })
            StudioJumpLinkRow("日语输入", "假名输入直出、长音键与日语候选显示", onClick = { onNavigate(SettingsRoutes.JapaneseInput) })
            StudioJumpLinkRow("语言与方案", "启用哪些语言、输入方案与切换顺序", onClick = { onNavigate("languages") })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateZoneBody(
    tabKey: String,
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    onNavigate: (String) -> Unit,
) {
    when (tabKey) {
        "display" -> {
            CandidateDisplayTab(context = context, tick = tick)
        }
        "smart" -> {
            var predictionOn by remember(tick) { mutableStateOf(SettingsPreferences.isSmartPredictionEnabled(context)) }
            StudioPanelCard(
                title = "智能联想",
                scope = "选词上屏后自动预测下一词，关闭时下方联想行为一并停用",
                searchKeys = listOf("智能联想", "联想行为"),
            ) {
                StudioSwitchRow(
                    title = "启用智能联想",
                    subtitle = "选词上屏后在候选栏推荐后续衔接词；英文直接输入时补全单词",
                    checked = predictionOn,
                    searchAliases = listOf("智能词组联想"),
                ) {
                    predictionOn = it
                    SettingsPreferences.setSmartPredictionEnabled(context, it)
                }
                if (predictionOn) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    var deleteSkipAssoc by remember(tick) { mutableStateOf(SettingsPreferences.isDeleteSkipsAssociation(context)) }
                    StudioSwitchRow(
                        title = "有联想时退格直接删字",
                        subtitle = "按退格直接删除前字，不先收起联想",
                        checked = deleteSkipAssoc,
                        searchAliases = listOf("退格直接删字"),
                    ) {
                        deleteSkipAssoc = it
                        SettingsPreferences.setDeleteSkipsAssociation(context, it)
                    }
                    var spaceCommitAssoc by remember(tick) { mutableStateOf(SettingsPreferences.isSpaceCommitAssociationEnabled(context)) }
                    StudioSwitchRow(
                        title = "空格上屏联想候选",
                        subtitle = "候选栏显示联想词时，按空格上屏第一个联想词",
                        checked = spaceCommitAssoc,
                    ) {
                        spaceCommitAssoc = it
                        SettingsPreferences.setSpaceCommitAssociationEnabled(context, it)
                    }
                    val singleAssoc = remember(tick) { SettingsPreferences.isSingleAssociationMode(context) }
                    var singleMode by remember(tick, singleAssoc) { mutableStateOf(singleAssoc) }
                    Text("联想方式", style = MaterialTheme.typography.labelLarge)
                    ScrollableRowWithHint {
                        SettingsChoiceChip(
                            selected = !singleMode,
                            onClick = { singleMode = false; SettingsPreferences.setAssociationSingleMode(context, false) },
                            label = { Text("连续联想", maxLines = 1) },
                            modifier = Modifier.settingsSearchAnchor("连续联想", bleed = 4.dp, bleedVertical = 2.dp),
                        )
                        SettingsChoiceChip(
                            selected = singleMode,
                            onClick = { singleMode = true; SettingsPreferences.setAssociationSingleMode(context, true) },
                            label = { Text("单次联想", maxLines = 1) },
                            modifier = Modifier.settingsSearchAnchor("单次联想", bleed = 4.dp, bleedVertical = 2.dp),
                        )
                    }
                }
            }
            StudioPanelCard(title = "候选纠错与编辑", scope = "独立生效，不依赖智能联想开关") {
                var deleteRecovery by remember(tick) { mutableStateOf(SettingsPreferences.isDeleteRecovery(context)) }
                StudioSwitchRow(
                    title = "删字后给出同音字",
                    subtitle = "删除刚上屏的字时在候选栏提供同音替换",
                    checked = deleteRecovery,
                    searchAliases = listOf("删字后给同音字"),
                ) {
                    deleteRecovery = it
                    SettingsPreferences.setDeleteRecovery(context, it)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioJumpLinkRow(
                    title = "无痕、词频学习与短语候选",
                    subtitle = "管理无痕模式、锁定词序、个人学习数据与数字/英文出短语",
                    onClick = { onNavigate(SettingsRoutes.SmartPrediction) },
                )
            }
            StudioPanelCard(title = "智能与纠错相关页", scope = "Cf 独有的错词反馈、屏蔽联想与性能设置") {
                StudioJumpLinkRow("错词反馈", "查看、上传打错的句子的反馈记录", onClick = { onNavigate(SettingsRoutes.TypoReport) })
                StudioJumpLinkRow("不再推荐的搭配", "长按联想词选过「不再推荐」的搭配，可以查看和撤销", onClick = { onNavigate(SettingsRoutes.BlockedAssociations) })
                StudioJumpLinkRow("智能联想与学习数据", "个人词频、滑行自学习、词库与复位", onClick = { onNavigate(SettingsRoutes.SmartPrediction) })
            }
        }
        else -> {
            // 工具栏：沿用 Cf 现有的工具栏按钮多选（摘 Cj CandidateZoneBody :1137-1197）
            val activeIds = remember(tick) { SettingsPreferences.getToolbarButtons(context) }
            val activeSet = remember(activeIds) { activeIds.toSet() }
            val candidates = remember { ToolbarButton.CUSTOMIZABLE.filter { it != ToolbarButton.CAPTION } }
            StudioPanelCard(
                title = "顶部工具栏快捷按钮",
                scope = "点击勾选显示在键盘顶部工具栏的快捷图标",
                searchKeys = listOf("工具栏按钮"),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    candidates.forEach { btn ->
                        val selected = btn.id in activeSet
                        SettingsChoiceChip(
                            selected = selected,
                            onClick = {
                                val next = if (selected) activeIds.filterNot { it == btn.id } else activeIds + btn.id
                                if (next.isNotEmpty()) SettingsPreferences.setToolbarButtons(context, next)
                            },
                            label = { Text(btn.label, style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(imageVector = btn.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "键盘展开工具栏后，点击右上角编辑图标可自由拖拽排序",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        SettingsPreferences.setToolbarButtons(context, ToolbarButton.DEFAULT_VISIBLE.map { it.id })
                    }) {
                        Text("恢复默认", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            StudioPanelCard(
                title = "在菜单里直接编辑",
                scope = "在展开的菜单里直接调整按钮顺序和显示",
                searchKeys = listOf("菜单编辑", "直接编辑", "菜单直接编辑"),
                headerActions = {
                    Switch(
                        checked = rememberInlineQuickActionEditing(),
                        onCheckedChange = { SettingsPreferences.setInlineQuickActionEditing(context, it) },
                        colors = settingsSwitchColors(),
                    )
                },
            ) {}
            StudioPanelCard(title = "工具栏与面板相关页", scope = "排列、剪贴板分组与工具栏位置") {
                StudioJumpLinkRow(
                    title = "工具栏与菜单排列",
                    subtitle = "工具栏和菜单里放什么、怎么排",
                    onClick = { onNavigate(SettingsRoutes.ToolbarArrange) },
                )
                StudioJumpLinkRow(
                    title = "剪贴板分组",
                    subtitle = "新建、重命名、排序剪贴板分组",
                    onClick = { onNavigate(SettingsRoutes.ClipboardGroups) },
                )
                StudioJumpLinkRow(
                    title = "面板高度",
                    subtitle = "手写、剪贴板、表情等面板各自的高度",
                    onClick = { onNavigate(SettingsRoutes.PanelHeight) },
                )
            }
        }
    }
}

/** 候选显示：字号、字重、间距、每页数、候选栏按钮、注释与拆字注音（内容照 Cf LayoutDisplaySettingsScreen 的候选词页搬入分区）。 */
@Composable
private fun CandidateDisplayTab(context: Context, tick: Int) {
    StudioPanelCard(
        title = "候选栏排布与显示",
        scope = "候选字号、字重、间距、每页候选数与注释",
        searchKeys = listOf("候选词"),
    ) {
        val candidateTextSizePref = remember(tick) { SettingsPreferences.getCandidateTextSize(context) }
        var candidateTextSize by remember(candidateTextSizePref) { mutableStateOf(candidateTextSizePref.toFloat()) }
        val defaultSp = SettingsPreferences.DEFAULT_CANDIDATE_TEXT_SIZE
        val shownSp = candidateTextSize.roundToInt()
        Column(Modifier.fillMaxWidth().settingsSearchAnchor("候选字号")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("候选字大小", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(12.dp))
                Text("$shownSp sp", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                if (shownSp == defaultSp) {
                    Spacer(Modifier.width(6.dp))
                    Text("默认", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        candidateTextSize = defaultSp.toFloat()
                        SettingsPreferences.setCandidateTextSize(context, defaultSp)
                    },
                    enabled = shownSp != defaultSp,
                ) { Text("恢复默认") }
            }
            Spacer(Modifier.height(4.dp))
            CandidateTextSizeCard(candidateTextSize = candidateTextSize, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.Slider(
                value = candidateTextSize,
                onValueChange = { candidateTextSize = it },
                onValueChangeFinished = {
                    SettingsPreferences.setCandidateTextSize(context, candidateTextSize.roundToInt())
                },
                valueRange = com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP.toFloat()..
                    com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP.toFloat(),
                steps = com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP -
                    com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP - 1,
            )
            SliderScaleMarks(
                range = com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP.toFloat()..
                    com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP.toFloat(),
                marks = listOf(
                    SliderMark(com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP.toFloat(), "12"),
                    SliderMark(defaultSp.toFloat(), "$defaultSp", "默认"),
                    SliderMark(com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_FIT_SP.toFloat(), "22"),
                    SliderMark(33f, "33"),
                    SliderMark(com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP.toFloat(), "44"),
                ),
                highlight = defaultSp.toFloat(),
            )
            Text(
                "超过 22 时候选栏会变高",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        CandidateWeightSetting()
        SelectedCandidateColorSetting()
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        var wideSpacing by remember(tick) { mutableStateOf(SettingsPreferences.isWideCandidateSpacing(context)) }
        StudioSwitchRow(
            title = "候选词间距加宽",
            subtitle = "候选之间留宽一些，用竖线隔开",
            checked = wideSpacing,
            searchAliases = listOf("候选词间距加宽"),
        ) {
            wideSpacing = it
            SettingsPreferences.setWideCandidateSpacing(context, it)
        }
        CandidateSpacingLegend(wideSpacing)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        val swipeExpand = remember(tick) { SettingsPreferences.isCandidateSwipeExpand(context) }
        val pageSizePref = remember(tick) { SettingsPreferences.getPageSize(context) }
        val effectiveValue = if (pageSizePref == 0) 20f else pageSizePref.toFloat()
        var pageSizeSlider by remember(effectiveValue) { mutableStateOf(effectiveValue) }
        Column(Modifier.settingsSearchAnchor("每页候选词数")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每页候选词数", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (swipeExpand) "一屏" else "${pageSizeSlider.toInt()} 个",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            androidx.compose.material3.Slider(
                value = pageSizeSlider,
                onValueChange = { pageSizeSlider = it },
                onValueChangeFinished = { SettingsPreferences.setPageSize(context, pageSizeSlider.toInt()) },
                valueRange = 20f..50f,
                steps = 29,
                enabled = !swipeExpand,
            )
            Text(
                text = if (swipeExpand) "已开启「左右滑展开候选」，每页显示的数量由候选栏宽度决定。滑至末尾后继续拖动可展开全部候选。关闭后可自定义每页数量。"
                    else "下次打字时生效",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }

    var rightKey by remember(tick) { mutableStateOf(SettingsPreferences.candidateRightKey(context)) }
    var swipeExpand by remember(tick) { mutableStateOf(SettingsPreferences.isCandidateSwipeExpand(context)) }
    val rightKeyCloses = rightKey == CandidateRightKey.CLOSE
    var closeClearsCandidates by remember(tick) { mutableStateOf(SettingsPreferences.isClassicCloseClearsCandidates(context)) }

    StudioPanelCard(
        title = "候选栏按钮",
        scope = "候选栏右端的键、左右滑展开与取消键",
    ) {
        Column(
            Modifier.fillMaxWidth().settingsSearchAnchor("候选栏右边的键"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            listOf(CandidateRightKey.EXPAND, CandidateRightKey.CLOSE, CandidateRightKey.HIDE).forEach { mode ->
                CandidateModeCard(
                    mode = mode,
                    name = candidateRightKeyName(mode),
                    selected = rightKey == mode,
                    onClick = {
                        SettingsPreferences.setCandidateRightKey(context, mode)
                        rightKey = SettingsPreferences.candidateRightKey(context)
                        swipeExpand = SettingsPreferences.isCandidateSwipeExpand(context)
                    },
                    closeClearsCandidates = closeClearsCandidates,
                )
            }
        }
        StudioSwitchRow(
            title = "左右滑展开候选",
            subtitle = "滑至末尾后继续拖动可展开，向左或向右滑动可收起",
            checked = swipeExpand,
            enabled = rightKey == CandidateRightKey.EXPAND,
        ) {
            swipeExpand = it
            SettingsPreferences.setCandidateSwipeExpand(context, it)
        }
        if (swipeExpand) {
            var pullThreshold by remember(tick) { mutableStateOf(SettingsPreferences.candidatePullThresholdDp(context)) }
            val defaultPull = SettingsPreferences.DEFAULT_CANDIDATE_PULL_THRESHOLD_DP
            StudioSliderRow(
                title = "左右滑展开距离",
                valueLabel = "${pullThreshold.toInt()} dp" + if (pullThreshold == defaultPull) " · 默认" else "",
                value = pullThreshold,
                valueRange = SettingsPreferences.MIN_CANDIDATE_PULL_THRESHOLD_DP..SettingsPreferences.MAX_CANDIDATE_PULL_THRESHOLD_DP,
                steps = ((SettingsPreferences.MAX_CANDIDATE_PULL_THRESHOLD_DP - SettingsPreferences.MIN_CANDIDATE_PULL_THRESHOLD_DP) / 4f).toInt() - 1,
                searchAliases = listOf("左右滑展开距离"),
            ) {
                pullThreshold = SettingsPreferences.normalizeCandidatePullThresholdDp(it)
                SettingsPreferences.setCandidatePullThresholdDp(context, pullThreshold)
            }
        }
        var sentenceDragEdit by remember(tick) { mutableStateOf(SettingsPreferences.isSentenceDragEdit(context)) }
        StudioSwitchRow(
            title = "拖选长句片段重新选词",
            subtitle = "首选词达到 5 个字时，长按并横向拖动可选中片段重新选词。长按不拖动可固定或删除。",
            checked = sentenceDragEdit,
            searchAliases = listOf("拖选长句片段重新选词"),
        ) {
            sentenceDragEdit = it
            SettingsPreferences.setSentenceDragEdit(context, it)
        }
        if (!rightKeyCloses) {
            var showCandidateCancel by remember(tick) { mutableStateOf(SettingsPreferences.shouldShowCandidateCancelButton(context)) }
            StudioSwitchRow(
                title = "显示 ‹ 取消键",
                subtitle = "",
                checked = showCandidateCancel,
                searchAliases = listOf("显示 ‹ 取消键"),
            ) {
                showCandidateCancel = it
                SettingsPreferences.setShowCandidateCancelButton(context, it)
            }
            var associationCancelCross by remember(tick) { mutableStateOf(SettingsPreferences.isAssociationCancelCross(context)) }
            StudioSwitchRow(
                title = "关联想用 ⊗",
                subtitle = "联想时在候选栏左侧显示 ⊗，点击可关闭联想。隐藏取消键时仍显示此按钮。",
                checked = associationCancelCross,
                searchAliases = listOf("关联想用 ⊗"),
            ) {
                associationCancelCross = it
                SettingsPreferences.setAssociationCancelCross(context, it)
            }
        } else {
            StudioSwitchRow(
                title = "× 连候选一起关",
                subtitle = "一并清空候选，与上游一致",
                checked = closeClearsCandidates,
                searchAliases = listOf("× 连候选一起关"),
            ) {
                closeClearsCandidates = it
                SettingsPreferences.setClassicCloseClearsCandidates(context, it)
            }
        }
    }

    var commentMode by remember(tick) { mutableStateOf(SettingsPreferences.candidateCommentMode(context)) }
    var commentContent by remember(tick) { mutableStateOf(SettingsPreferences.candidateCommentContent(context)) }
    StudioPanelCard(title = "注释", scope = "候选旁的拼音、释义与辅助码注释") {
        Column(Modifier.settingsSearchAnchor("候选注释")) {
            Text("候选注释", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text("自动：宽时显示，窄时隐藏", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().choiceCardRowHeight(136.dp).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CandidateCommentMode.entries.forEach { mode ->
                    IllustratedChoiceCard(
                        title = when (mode) {
                            CandidateCommentMode.AUTO -> "自动"
                            CandidateCommentMode.SHOW -> "显示"
                            CandidateCommentMode.HIDE -> "隐藏"
                        },
                        selected = commentMode == mode,
                        onClick = {
                            commentMode = mode
                            SettingsPreferences.setCandidateCommentMode(context, mode)
                            com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                            com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
                        },
                        modifier = Modifier.weight(1f),
                        tag = "candidate-comments:${mode.name}",
                    ) { CandidateCommentIllustration(mode) }
                }
            }
        }
        if (commentMode != CandidateCommentMode.HIDE) {
            Column(Modifier.fillMaxWidth().settingsSearchAnchor("候选注释内容")) {
                Text("候选注释内容", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    "释义：中文候选显示英文，英文候选显示中文；辅助码：显示形码表或方案编码提示",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().choiceCardRowHeight(136.dp).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CandidateCommentContent.entries.forEach { content ->
                        IllustratedChoiceCard(
                            title = when (content) {
                                CandidateCommentContent.PINYIN -> "拼音"
                                CandidateCommentContent.GLOSS -> "释义"
                                CandidateCommentContent.AUX_CODE -> "辅助码"
                            },
                            selected = commentContent == content,
                            onClick = {
                                if ((content == CandidateCommentContent.GLOSS || content == CandidateCommentContent.AUX_CODE) &&
                                    commentMode == CandidateCommentMode.AUTO
                                ) {
                                    commentMode = CandidateCommentMode.SHOW
                                    SettingsPreferences.setCandidateCommentMode(context, commentMode)
                                }
                                commentContent = content
                                SettingsPreferences.setCandidateCommentContent(context, content)
                                com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                                com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
                            },
                            modifier = Modifier.weight(1f),
                            tag = "candidate-comment-content:${content.name}",
                        ) { CandidateCommentContentIllustration(content) }
                    }
                }
            }
            // 手写候选只在注释内容显示时才有意义：从旧页 LayoutDisplaySettingsScreen 的注释设置同步过来，
            // 让「手写候选显示五笔编码」在分区页也有自己的锚点（此前只在旧页，分区页只能靠「注释」分组兜底定位）。
            val wubiPrefs = SettingsPreferences.getPrefsPublic(context)
            var wubiHints by remember(tick) {
                mutableStateOf(wubiPrefs.getBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, SettingsPreferences.DEFAULT_HANDWRITING_WUBI_HINTS))
            }
            StudioSwitchRow(
                title = "手写候选显示五笔编码",
                subtitle = "用五笔方案时，手写候选显示五笔编码",
                checked = wubiHints,
            ) { enabled ->
                wubiHints = enabled
                wubiPrefs.edit().putBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, enabled).apply()
            }
        }
    }

    StudioPanelCard(title = "拆字注音", scope = "打 uU 拆字时在候选旁显示读音") {
        var radicalReading by remember(tick) { mutableStateOf(SettingsPreferences.radicalReading(context)) }
        StudioSwitchRow(
            title = "拆字时显示读音",
            subtitle = "候选旁边显示这个字怎么读（带声调）",
            checked = radicalReading,
        ) {
            radicalReading = it
            SettingsPreferences.setRadicalReading(context, it)
        }
        if (radicalReading) {
            val place = remember(tick) { SettingsPreferences.radicalReadingPlace(context) }
            var chosenPlace by remember(tick, place) { mutableStateOf(place) }
            Column(Modifier.fillMaxWidth()) {
                RadicalReadingPlace.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                chosenPlace = option
                                SettingsPreferences.setRadicalReadingPlace(context, option)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = chosenPlace == option, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (option) {
                                    RadicalReadingPlace.ROW -> "候选旁边"
                                    RadicalReadingPlace.ABOVE -> "候选行上方"
                                    RadicalReadingPlace.EXPANDED -> "只在展开页"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                when (option) {
                                    RadicalReadingPlace.ROW -> "读音排在字右边，占宽度，第一屏候选会少几个"
                                    RadicalReadingPlace.ABOVE -> "读音显示在候选行上方，只显示当前选中那个字"
                                    RadicalReadingPlace.EXPANDED -> "收起时不显示，拉开展开页才能看到读音"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyboardZoneBody(
    tabKey: String,
    subTabKey: String?,
    context: Context,
    tick: Int,
    themeId: String,
    darkMode: Int,
    isDark: Boolean,
    scheme: KeyboardColorScheme,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    onThemeChanged: () -> Unit,
    onExportSkin: () -> Unit,
    onImportSkin: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenSingleKeySound: () -> Unit,
    onSelectSubTab: (String) -> Unit,
    onResetScroll: () -> Unit,
) {
    when (tabKey) {
        "function" -> KeyboardFunctionTabBody(
            context = context,
            inputSettings = inputSettings,
            subTabKey = subTabKey,
            onNavigate = onNavigate,
            onSelectSubTab = onSelectSubTab,
            onResetScroll = onResetScroll,
        )
        "size" -> {
            StudioPanelCard(
                title = "整盘尺寸与边框",
                scope = "竖屏高度、各排高度比例、宽按键、悬浮锁定与分体设置",
                searchKeys = listOf("键盘尺寸与位置"),
            ) {
                FrameAndSizePanel(context, tick, inputSettings, customStyle)
            }
            StudioPanelCard(title = "尺寸与面板高度", scope = "拖动边框调键盘大小、面板各自的高度") {
                StudioJumpLinkRow(
                    title = "调整键盘尺寸",
                    subtitle = "点「调整尺寸」后拖动边框调键盘高度、宽度、悬浮与透明度",
                    onClick = { onNavigate(SettingsRoutes.KeyboardResize) },
                )
                StudioJumpLinkRow(
                    title = "面板高度",
                    subtitle = "手写、剪贴板、表情等面板各自比主体键盘高多少",
                    onClick = { onNavigate(SettingsRoutes.PanelHeight) },
                )
            }
        }
        "skin" -> {
            val skinTabs = SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "skin")
            ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
                skinTabs.forEach { sub ->
                    SettingsChoiceChip(
                        selected = subTabKey == sub.key,
                        onClick = { onSelectSubTab(sub.key); onResetScroll() },
                        label = sub.label,
                    )
                }
            }
            when (subTabKey) {
                "color" -> StudioPanelCard(
                    title = "全自由调色板",
                    scope = "逐区域调节背景、键帽、候选与强调色",
                ) {
                    StudioFullColorPalettePanel(context, scheme, isDark, customStyle)
                }
                "image" -> StudioPanelCard(
                    title = "背景图、键帽贴图与配置包",
                    scope = "键盘背景图与动态背景、整图覆盖、单键贴图与装饰贴纸",
                    searchKeys = listOf("背景图片"),
                ) {
                    StudioSkinImagesPanel(
                        context = context,
                        isDark = isDark,
                        customStyle = customStyle,
                        onExportSkin = onExportSkin,
                        onImportSkin = onImportSkin,
                        onAppliedSlot = onThemeChanged,
                    )
                }
                "font" -> StudioPanelCard(
                    title = "字体库、键帽文字与角标",
                    scope = "自定义字体导入分配、各处文字大小与粗细、键帽文字与角标",
                ) {
                    StudioTypographyAndFontPanel(context = context, customStyle = customStyle, inputSettings = inputSettings)
                    // Cf 现有的键面文字与角标设置（键帽大小写、上下角标显示与不透明度、双拼键位提示）
                    KeyboardAppearanceSettings()
                }
                else -> StudioPanelCard(
                    title = "主题、材质与键帽形状",
                    scope = "深浅色、配色方案、视觉样式、按键形状与玻璃材质",
                    searchKeys = listOf("主题与外观", "材质效果", "透明度与模糊"),
                ) {
                    SkinAndKeyLookPanel(
                        context = context,
                        tick = tick,
                        themeId = themeId,
                        darkMode = darkMode,
                        isDark = isDark,
                        customStyle = customStyle,
                        onThemeChanged = onThemeChanged,
                    )
                    // 配色方案预览卡、桌面图标与玻璃参数微调面板仍在旧页（图标设置只在那里有入口），保留这个出口。
                    StudioJumpLinkRow(
                        title = "完整主题与外观设置",
                        subtitle = "配色方案预览卡、桌面图标设置与完整玻璃参数",
                        onClick = { onNavigate(SettingsRoutes.themeDetailed()) },
                    )
                }
            }
        }
        "keys" -> {
            val activeForm = remember(tick) { detectActiveFormChip(context) }
            var formIdx by rememberSaveable(subTabKey) { mutableIntStateOf(activeForm.ordinal) }
            // 方案自带 / 导入的扩展布局（如乱序17键）单独成一个芯片，排在「自定义布局」之后
            val extraSections = remember(tick) { KeysConfigHelper.availableExtraSectionLayouts(context) }
            val zhuyinTabAvailable = remember(tick, subTabKey) {
                subTabKey == "zhuyin" ||
                    SettingsPreferences.getCurrentSchema(context) == "cyime_zhuyin" ||
                    "cyime_zhuyin" in com.kingzcheung.xime.settings.SchemaManager.getEnabledSchemas(context)
            }
            val defaultZhuyinSelected = remember(subTabKey, zhuyinTabAvailable) {
                subTabKey == "zhuyin" ||
                    (subTabKey == null && zhuyinTabAvailable && SettingsPreferences.getCurrentSchema(context) == "cyime_zhuyin")
            }
            val defaultExtraSection = remember(tick, extraSections, defaultZhuyinSelected) {
                if (subTabKey != null || defaultZhuyinSelected) null
                else detectActiveExtraSection(context)?.takeIf { sec -> extraSections.any { it.section == sec } }
            }
            var selectedExtraSection by rememberSaveable(subTabKey, defaultExtraSection) {
                mutableStateOf(defaultExtraSection)
            }
            var zhuyinSelected by rememberSaveable(subTabKey, defaultZhuyinSelected) {
                mutableStateOf(defaultZhuyinSelected)
            }
            val activeExtra = if (zhuyinSelected) null else selectedExtraSection?.let { sec -> extraSections.firstOrNull { it.section == sec } }
            ScrollableRowWithHint(
                fadeColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.settingsSearchAnchor("键盘布局", bleed = 4.dp, bleedVertical = 4.dp),
            ) {
                KeyboardFormChip.entries.forEachIndexed { idx, chip ->
                    val chipAnchor = when (chip) {
                        KeyboardFormChip.QWERTY -> "26 键"
                        KeyboardFormChip.T9 -> "九键"
                        KeyboardFormChip.FOURTEEN -> "14 键"
                        else -> chip.label
                    }
                    SettingsChoiceChip(
                        selected = !zhuyinSelected && formIdx == idx && activeExtra == null,
                        onClick = { zhuyinSelected = false; selectedExtraSection = null; formIdx = idx; onResetScroll() },
                        label = chip.label,
                        modifier = Modifier.settingsSearchAnchor(chipAnchor, bleed = 4.dp, bleedVertical = 4.dp),
                    )
                    if (chip == KeyboardFormChip.CUSTOM) {
                        extraSections.forEach { ext ->
                            SettingsChoiceChip(
                                selected = !zhuyinSelected && activeExtra?.section == ext.section,
                                onClick = { zhuyinSelected = false; selectedExtraSection = ext.section; onResetScroll() },
                                label = ext.displayName,
                            )
                        }
                        if (zhuyinTabAvailable) {
                            SettingsChoiceChip(
                                selected = zhuyinSelected,
                                onClick = { zhuyinSelected = true; selectedExtraSection = null; onResetScroll() },
                                label = "注音",
                                modifier = Modifier.settingsSearchAnchor("注音", bleed = 4.dp, bleedVertical = 4.dp),
                            )
                        }
                    }
                }
            }
            val currentForm = KeyboardFormChip.entries.getOrElse(formIdx) { KeyboardFormChip.QWERTY }
            if (zhuyinSelected) {
                ZhuyinCornerStudioTab(
                    context = context,
                    tick = tick,
                    inputSettings = inputSettings,
                    isDark = isDark,
                )
            } else if (activeExtra != null) {
                SectionLayoutStudioTab(
                    context = context,
                    layout = activeExtra,
                    tick = tick,
                    inputSettings = inputSettings,
                    isDark = isDark,
                )
            } else when (currentForm) {
                KeyboardFormChip.QWERTY -> QwertyStudioTab(
                    context = context,
                    tick = tick,
                    inputSettings = inputSettings,
                    customStyle = customStyle,
                    isDark = isDark,
                    hintsUp = inputSettings.swipeUpHints,
                    hintsDown = inputSettings.swipeDownHints,
                    onOpenCustomLayout = { selectedExtraSection = null; formIdx = KeyboardFormChip.CUSTOM.ordinal },
                )
                KeyboardFormChip.T9 -> T9StudioTab(context, tick, inputSettings, isDark)
                KeyboardFormChip.FOURTEEN -> FourteenStudioTab(context, tick, inputSettings, isDark)
                KeyboardFormChip.CUSTOM -> CustomLayoutStudioTab(context, tick, inputSettings, isDark)
                KeyboardFormChip.NUMBER -> NumberKeyboardStudioSection(context, tick, inputSettings, isDark)
                KeyboardFormChip.STROKE -> StrokeKeyboardStudioSection(context, tick, inputSettings, isDark)
                KeyboardFormChip.SYMBOL -> SymbolKeyboardStudioSection(context, tick, inputSettings, isDark)
                // 手写形态保持第 4 单的接法：不进视觉工坊的手写页签，沿用 Cf 自己的手写设置入口。
                KeyboardFormChip.HANDWRITING -> StudioPanelCard(
                    title = "手写 · 沿用 Cf 现有手写设置",
                    scope = "手写模式、键盘手写与笔迹样式在专属设置页里调整",
                ) {
                    StudioJumpLinkRow(
                        title = "手写设置",
                        subtitle = "手写输入、键盘手写与笔迹样式",
                        onClick = { onNavigate(SettingsRoutes.Handwriting) },
                    )
                }
            }
            StudioPanelCard(title = "布局与按键", scope = "布局管理、自定义按键与各布局输入页") {
                StudioJumpLinkRow(
                    title = "布局管理",
                    subtitle = "选择切换栏里的布局，编辑自定义布局",
                    onClick = {
                        context.startActivity(android.content.Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java))
                    },
                )
                StudioJumpLinkRow(
                    title = KEY_EDITOR_TITLE,
                    subtitle = "每个键的符号和滑动动作、角标输入与反转方向、侧栏和数字行",
                    onClick = { openKeyEditor(context) },
                )
                StudioJumpLinkRow(
                    title = "26 键",
                    subtitle = "中英混输、邻键纠错、模糊音、标点与回车",
                    onClick = { onNavigate(LayoutInputCategory.Qwerty.route) },
                )
                StudioJumpLinkRow(
                    title = "九键与 14 键",
                    subtitle = "中英混输、拂动选字母、双字母键",
                    onClick = { onNavigate(LayoutInputCategory.Nine.route) },
                )
                StudioJumpLinkRow(
                    title = "滑行输入",
                    subtitle = "英语、中文全键盘与九键连续滑行",
                    onClick = { onNavigate(LayoutInputCategory.Glide.route) },
                )
            }
            StudioPanelCard(
                title = "分体与键宽",
                scope = "分体键盘、填满留空处、加宽按键与均匀排布",
            ) {
                val kb = rememberKeyboardInputPreferences()
                StudioSwitchRow(
                    title = "分体键盘",
                    subtitle = "26 键和 14 键分成左右两半，九键分成数字和字母两半；竖屏不分，折叠屏展开时可以分",
                    checked = kb.splitKeyboardEnabled,
                ) { SettingsPreferences.setSplitKeyboardEnabled(context, it) }
                StudioSwitchRow(
                    title = "右半边也放 G 键",
                    subtitle = "分体时右半边也有一个 G 键",
                    checked = kb.splitRightG,
                    enabled = kb.splitKeyboardEnabled,
                ) { SettingsPreferences.setSplitRightGEnabled(context, it) }
                StudioSwitchRow(
                    title = "填满留空处",
                    subtitle = "用键盘背景填满分体中缝和两侧空白",
                    checked = kb.fillBlankAreas,
                ) { SettingsPreferences.setKeyboardBlankFilled(context, it) }
                StudioSwitchRow(
                    title = "加宽按键",
                    subtitle = "缩小边距和键缝，按键更宽",
                    checked = kb.wideKeys,
                ) { SettingsPreferences.setWideKeysEnabled(context, it) }
                StudioSwitchRow(
                    title = "合并键均匀排布",
                    subtitle = "14 键等合并键布局里，各键宽度更均匀",
                    checked = kb.evenMergedKeys,
                    enabled = !kb.splitKeyboardEnabled,
                    searchAliases = listOf("合并键均匀排布"),
                ) { SettingsPreferences.setEvenMergedKeysEnabled(context, it) }
            }
            LayoutAndSymbolsExtras(context = context, tick = tick)
            StudioPanelCard(title = "手写与布局贡献", scope = "手写布局设置、训练与样本贡献") {
                StudioJumpLinkRow("手写设置", "手写输入、键盘手写与笔迹样式", onClick = { onNavigate(SettingsRoutes.Handwriting) })
                StudioJumpLinkRow("手写训练", "手写样本训练与贡献题", onClick = { onNavigate(SettingsRoutes.HandwritingTraining) })
                StudioJumpLinkRow("手写贡献", "上传手写样本改进识别", onClick = { onNavigate(SettingsRoutes.HandwritingContribute) })
                StudioJumpLinkRow("滑行贡献", "上传滑行练习样本", onClick = { onNavigate(SettingsRoutes.GlideContribute) })
            }
        }
        else -> SoundHapticVisualTabBody(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            subTabKey = subTabKey,
            onOpenSingleKeySound = onOpenSingleKeySound,
            onSelectSubTab = onSelectSubTab,
            onResetScroll = onResetScroll,
        )
    }
}

@Composable
private fun KeyboardFunctionTabBody(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    subTabKey: String?,
    onNavigate: (String) -> Unit,
    onSelectSubTab: (String) -> Unit = {},
    onResetScroll: () -> Unit = {},
) {
    val fnTabs = SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "function")
    val activeSub = subTabKey ?: fnTabs.first().key
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        fnTabs.forEach { sub ->
            SettingsChoiceChip(
                selected = activeSub == sub.key,
                onClick = { onSelectSubTab(sub.key); onResetScroll() },
                label = sub.label,
            )
        }
    }
    when (activeSub) {
        "gesture" -> {
            // 沿用 Cf 现有的「按键与手势」页组件（原 LayoutDisplaySettingsScreen 的 gestures 页），内容不重写
            InputExperienceSettings(setOf(InputExperiencePart.SPECULATION), "共通输入")
            KeyGestureSettingsSections(trailing = {
                KeyEditorJumpRow(
                    "改每个键的符号和滑动动作",
                    "哪个键出什么、26 键与九键滑动动作，在「$KEY_EDITOR_TITLE」里",
                    "gestures-key-editor-jump",
                )
            })
            EnglishLongPressSettings()
            InputExperienceSettings(setOf(InputExperiencePart.DELETE), "删除键")
            InputExperienceSettings(setOf(InputExperiencePart.CURSOR), "光标与空格")
            InputExperienceSettings(setOf(InputExperiencePart.EDGE), "屏幕边缘")
            InputExperienceSettings(
                setOf(InputExperiencePart.TIMING), "时长与距离",
                collapsedSummary = "空格与语言键长按、光标灵敏度",
            )
            StudioPanelCard(title = "手势相关页", scope = "按键技巧、落点校准与面板排列") {
                StudioJumpLinkRow("按键技巧", "Shift、Ctrl、空格、删除键的小技巧", onClick = { onNavigate(SettingsRoutes.KeyTips) })
                StudioJumpLinkRow("落点校准", "查看本机学到的按键落点并清除校准数据", onClick = { onNavigate(SettingsRoutes.TapFieldPanel) })
                StudioJumpLinkRow("工具栏与菜单排列", "工具栏和菜单里放什么、怎么排", onClick = { onNavigate(SettingsRoutes.ToolbarArrange) })
            }
        }
        "glide" -> {
            val kb = rememberKeyboardInputPreferences()
            StudioPanelCard(
                title = "滑行输入开关",
                scope = "英文、中文全键盘与九键连续滑行",
                searchKeys = listOf("滑行输入"),
            ) {
                StudioSwitchRow(
                    title = "中文 26 键滑行输入",
                    subtitle = "在中文全拼/双拼字母键盘上连续滑过字母组词",
                    checked = kb.chineseGlideTyping,
                    searchAliases = listOf("中文滑行"),
                ) { enabled ->
                    kb.copy(glide = kb.glide.copy(chineseGlideTyping = enabled)).save(context)
                }
                StudioSwitchRow(
                    title = "英文 26 键滑行输入",
                    subtitle = "在英文键盘上滑行输入单词",
                    checked = kb.glideTyping,
                    searchAliases = listOf("英文滑行"),
                ) { enabled ->
                    kb.copy(glide = kb.glide.copy(glideTyping = enabled)).save(context)
                }
                StudioSwitchRow(
                    title = "九键滑行输入",
                    subtitle = "在九键上连续滑过数字格组词",
                    checked = kb.t9GlideTyping,
                    searchAliases = listOf("九键滑行"),
                ) { enabled ->
                    kb.copy(glide = kb.glide.copy(t9GlideTyping = enabled)).save(context)
                }
                StudioSwitchRow(
                    title = "滑行实时预览",
                    subtitle = "手指滑动过程中实时在候选栏预演词组",
                    checked = kb.glidePreview,
                    searchAliases = listOf("滑行时实时显示词"),
                ) { enabled ->
                    kb.copy(glide = kb.glide.copy(glidePreview = enabled)).save(context)
                }
                StudioSwitchRow(
                    title = "个人中文滑行自学习",
                    subtitle = "根据你的指法习惯自动微调中文滑行轨迹权重",
                    checked = kb.personalChineseGlideLearning,
                    searchAliases = listOf("个人整句滑行自递进校准"),
                ) { enabled ->
                    kb.copy(glide = kb.glide.copy(personalChineseGlideLearning = enabled)).save(context)
                }
                StudioSwitchRow("逐字删除中文滑行", "按退格一次只删掉滑行输入的一个字", checked = kb.deleteChineseGlideCharacter) { enabled ->
                    kb.copy(glide = kb.glide.copy(deleteChineseGlideCharacter = enabled)).save(context)
                }
            }
            StudioPanelCard(title = "滑行输入相关页", scope = "滑行练习与学习数据") {
                StudioJumpLinkRow("滑行贡献", "上传滑行练习样本改进识别", onClick = { onNavigate(SettingsRoutes.GlideContribute) })
                StudioJumpLinkRow("智能联想与学习数据", "个人词频、滑行自学习与复位", onClick = { onNavigate(SettingsRoutes.SmartPrediction) })
            }
        }
        else -> {
            StudioPanelCard(
                title = "26 键与双拼专属功能",
                scope = "双拼方案与语言规则入口",
                searchKeys = listOf("26 键"),
            ) {
                // 双拼键位提示只在「外观 › 字体库、键帽文字与角标」保留一份（搜索 skin:font 指向那里），不在这里重复。
                DoublePinyinRawPreeditToggle()
                StudioJumpLinkRow(
                    title = "双拼方案",
                    subtitle = "小鹤、自然码、微软双拼与自定义双拼方案",
                    onClick = { onNavigate(SettingsRoutes.DoublePinyin) },
                )
                StudioJumpLinkRow(
                    title = "更多中英文输入与纠错规则",
                    subtitle = "中英混输、邻键纠错、模糊音、英文自动空格与句首大写已统一收敛至语言与方案",
                    onClick = { onNavigate("languages") },
                )
            }
        }
    }
}

@Composable
private fun SoundHapticVisualTabBody(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    subTabKey: String?,
    onOpenSingleKeySound: () -> Unit = {},
    onSelectSubTab: (String) -> Unit = {},
    onResetScroll: () -> Unit = {},
) {
    val soundTabs = SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "sound")
    val activeSub = subTabKey ?: soundTabs.first().key
    val vm: KeyEffectSettingsViewModel = viewModel()
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        soundTabs.forEach { sub ->
            SettingsChoiceChip(
                selected = activeSub == sub.key,
                onClick = { onSelectSubTab(sub.key); onResetScroll() },
                label = sub.label,
            )
        }
    }
    when (activeSub) {
        "click" -> StudioPanelCard(
            title = "按键音效",
            scope = "按键音开关与音量；内置音色、自定义音色与自定义音效方案包、单键独立音效",
            searchKeys = listOf("按键音效"),
        ) {
            StudioSwitchRow(
                title = "启用按键音",
                subtitle = "打字按键时播放提示音效",
                checked = uiState.soundEnabled,
                searchAliases = listOf("启用按键音"),
            ) { vm.setSoundEnabled(it) }
            if (uiState.soundEnabled) {
                StudioSliderRow(
                    title = "音量大小",
                    valueLabel = "${uiState.soundVolume}%",
                    value = uiState.soundVolume.toFloat().coerceIn(0f, 100f),
                    valueRange = 0f..100f,
                    steps = 19,
                    searchAliases = listOf("音量大小"),
                ) { vm.setSoundVolume(it.roundToInt()) }
                KeySoundStyleSetting(embedded = true, onOpenSingleKeySound = onOpenSingleKeySound)
                KeySoundCapturableSetting(embedded = true)
            }
        }
        "haptic" -> StudioPanelCard(
            title = "振动反馈",
            scope = "系统默认或自定义线性马达强度/时长",
            searchKeys = listOf("振动反馈", "触觉反馈模式"),
        ) {
            val hapticRowHeight = with(LocalDensity.current) {
                HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp()
            } + 4.dp + 32.dp + 6.dp + 4.dp
            Row(
                modifier = Modifier.fillMaxWidth().height(maxOf(104.dp, hapticRowHeight)),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "following_system" to "跟随系统",
                    "enabled" to "自定义启用",
                    "disabled" to "关闭",
                ).forEach { (value, label) ->
                    IllustratedChoiceCard(
                        title = label,
                        selected = uiState.hapticMode == value,
                        onClick = { vm.setHapticMode(value) },
                        modifier = Modifier.weight(1f),
                        tag = "zone-haptic-mode:$value",
                    ) { HapticModeIllustration(value) }
                }
            }
            if (uiState.hapticMode != "disabled") {
                StudioSwitchRow(
                    title = "按键抬起振动",
                    subtitle = "手指松开按键时额外追加一次轻振动",
                    checked = uiState.hapticOnKeyUp,
                    searchAliases = listOf("按键抬起振动"),
                ) { vm.setHapticOnKeyUp(it) }
            }
            if (uiState.hapticMode == "enabled") {
                val tune = uiState.hapticTune
                // 厂商通道接管后，触感长短由厂商自己的波形决定，再叠用户设的毫秒数会变成嗡嗡声，
                // 所以厂商通道走档位/振幅控件，普通机型走合成强度滑条；显隐与旧按键效果页一致。
                if (tune is com.kingzcheung.xime.platform.HapticTune.Stepped && tune.levels >= 2) {
                    val levels = tune.levels
                    val pressLevel = uiState.pressLevel.coerceIn(1, levels)
                    val longPressLevel = uiState.longPressLevel.coerceIn(1, levels)
                    StudioSliderRow(
                        title = "按键振动档位",
                        valueLabel = "第 $pressLevel 档",
                        value = pressLevel.toFloat(),
                        valueRange = 1f..levels.toFloat(),
                        steps = levels - 2,
                    ) { vm.setPressLevel(it.roundToInt().coerceIn(1, levels)) }
                    StudioSliderRow(
                        title = "长按振动档位",
                        valueLabel = "第 $longPressLevel 档",
                        value = longPressLevel.toFloat(),
                        valueRange = 1f..levels.toFloat(),
                        steps = levels - 2,
                    ) { vm.setLongPressLevel(it.roundToInt().coerceIn(1, levels)) }
                } else if (tune == com.kingzcheung.xime.platform.HapticTune.Continuous) {
                    StudioSliderRow(
                        title = "按键振动振幅",
                        valueLabel = if (uiState.pressAmplitude == 0) "系统默认" else "${uiState.pressAmplitude}",
                        value = uiState.pressAmplitude.toFloat().coerceIn(0f, 255f),
                        valueRange = 0f..255f,
                        steps = 50,
                    ) { vm.setPressAmplitude(it.roundToInt()) }
                    StudioSliderRow(
                        title = "长按振动振幅",
                        valueLabel = if (uiState.longPressAmplitude == 0) "系统默认" else "${uiState.longPressAmplitude}",
                        value = uiState.longPressAmplitude.toFloat().coerceIn(0f, 255f),
                        valueRange = 0f..255f,
                        steps = 50,
                    ) { vm.setLongPressAmplitude(it.roundToInt()) }
                    Text(
                        text = "设为 0 时用默认强度",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (tune == null) {
                    // 合成两条强度滑条：每档同时定好时长和振幅，机器认哪个用哪个；拖到哪档就按那档振一下。
                    val view = androidx.compose.ui.platform.LocalView.current
                    val feedback = remember {
                        com.kingzcheung.xime.service.FeedbackManager(context.applicationContext).also { it.initialize() }
                    }
                    DisposableEffect(feedback) { onDispose { feedback.release() } }
                    // 名字取唯一的：SettingsRowScanner 按函数名认包装行，两个设置页里同名的局部组件只会认先扫到的那一个，
                    // 另一边的内部调用会被当成标题拼出来的行。
                    @Composable
                    fun VibrationStrengthRow(title: String, detail: String, longPress: Boolean,
                        duration: Int, amplitude: Int, tag: String, save: (Int, Int) -> Unit) {
                        val level = com.kingzcheung.xime.settings.VibrationStrength.levelOf(
                            duration, amplitude, uiState.hapticPrimitives)
                        SettingsChoiceRow(title, detail) {
                            SettingsStepSlider(com.kingzcheung.xime.settings.VibrationStrength.LEVELS.toList(), level,
                                label = com.kingzcheung.xime.settings.VibrationStrength::label, default = 0,
                                tag = tag, onChange = { next ->
                                    if (next != level) {
                                        val (d, a) = com.kingzcheung.xime.settings.VibrationStrength.values(next,
                                            uiState.hapticPrimitives, uiState.hasAmplitudeControl)
                                        save(d, a)
                                        // 每换一档振一下，手上感觉到就是键盘里的样子。
                                        view.post { feedback.hapticFeedback(view, longPress = longPress) }
                                    }
                                }, onCommit = {})
                        }
                    }
                    VibrationStrengthRow("点按振动", "打字时每个键的振动", false, uiState.pressDuration,
                        uiState.pressAmplitude, "vibration-press-strength") { d, a ->
                        vm.setPressDuration(d); vm.setPressAmplitude(a)
                    }
                    VibrationStrengthRow("长按振动", "长按出符号、连删时的振动", true, uiState.longPressDuration,
                        uiState.longPressAmplitude, "vibration-long-press-strength") { d, a ->
                        vm.setLongPressDuration(d); vm.setLongPressAmplitude(a)
                    }
                    val tuneNote: String? = when {
                        uiState.hapticPrimitives -> "设为 0 时用默认强度"
                        uiState.hasAmplitudeControl -> "设为 0 时用系统默认振动"
                        else -> null
                    }
                    if (tuneNote != null) {
                        Text(
                            text = tuneNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        else -> {
            // 沿用 Cf 现有的键面光效/动效设置组件（原「按键效果」页的后半段）
            KeyVisualEffectSettings(
                state = uiState,
                onLightChange = vm::setFaceLight,
                onAnimationChange = vm::setKeyAnimationEnabled,
                onGapLightChange = vm::setGapLightEnabled,
                onGapLightConfigChange = vm::setGapLight,
            )
        }
    }
}

/* ========================================================================== */
/* 分区局部实时预览（只渲染当前分区）                                            */
/* ========================================================================== */

@Composable
private fun ZoneLocalPreviewStrip(
    zone: SettingsZone,
    context: Context,
    tick: Int,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val colors = resolveCanvasColors(scheme, isDark, customStyle, inputSettings)
    val typo = customStyle.activeTypography()
    val candFont = AppFonts.candidateFontFamily
    val keyFont = AppFonts.keyFontFamily
    val keyCorner = customStyle.resolveCornerRadius(null, 7.dp).coerceAtMost(14.dp)
    val previewBgImg = rememberDisplayBitmap(
        remember(tick, isDark) { com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayFile(context, isDark) },
    )
    when (zone) {
        SettingsZone.PREEDIT, SettingsZone.CANDIDATE -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.kbBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    if (previewBgImg != null) {
                        Image(
                            bitmap = previewBgImg,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (zone == SettingsZone.PREEDIT) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = colors.preeditBg,
                            ) {
                                Text(
                                    if (inputSettings.showPreeditPreview) "ming'tian" else "编码预览已关闭",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = candFont,
                                        fontWeight = typo.preeditWeightOr(FontWeight.Medium),
                                    ),
                                    color = colors.preeditText,
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = colors.candBg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "明天", color = colors.candSelectedText, fontFamily = candFont,
                                    fontWeight = typo.candidateWeightOr(FontWeight.SemiBold, true),
                                )
                                Text(
                                    "明天下午", color = colors.candText, fontFamily = candFont,
                                    fontWeight = typo.candidateWeightOr(FontWeight.Normal, false),
                                )
                                Text(
                                    "明天见", color = colors.candText, fontFamily = candFont,
                                    fontWeight = typo.candidateWeightOr(FontWeight.Normal, false),
                                )
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = colors.candText.copy(alpha = 0.65f),
                                )
                            }
                        }
                    }
                }
            }
        }
        SettingsZone.KEYBOARD -> {
            val activeForm = remember(tick) { detectActiveFormChip(context) }
            val keyShape = remember(tick) { SettingsPreferences.getKeyShape(context) }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.kbBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    if (previewBgImg != null) {
                        Image(
                            bitmap = previewBgImg,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    Box(Modifier.padding(6.dp)) {
                        val previewTypo = if (activeForm == KeyboardFormChip.T9 || activeForm == KeyboardFormChip.STROKE) {
                            typo.forNineGrid()
                        } else typo
                        StudioOutlineKeyboardPreview(
                            form = activeForm,
                            colors = colors,
                            inputSettings = inputSettings,
                            customStyle = customStyle,
                            isDark = isDark,
                            keyShape = keyShape,
                            keyCorner = keyCorner,
                            keyWeight = previewTypo.keyWeightOr(FontWeight.Normal),
                            keyFont = keyFont,
                            keyTextScale = previewTypo.keyTextScale ?: 1f,
                            modifier = Modifier.fillMaxWidth().height(112.dp),
                        )
                    }
                }
            }
        }
        SettingsZone.BOTTOM_LIFT -> {
            // 留白高度跟「底部位置 / 抬高 / 调低」当前的值走，tick 变了就重读；0 就是没留白，整条不画。
            val liftHeightDp = remember(tick) {
                SettingsPreferences.getKeyboardBottomPaddingDp(context).coerceIn(0, BOTTOM_LIFT_PREVIEW_MAX_HEIGHT_DP)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.kbBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PreviewBottomRow(colors = colors, inputSettings = inputSettings, customStyle = customStyle, keyFont = keyFont, typo = typo)
                    if (liftHeightDp > 0) {
                        PreviewBottomLiftStrip(heightDp = liftHeightDp, colors = colors, inputSettings = inputSettings)
                    }
                }
            }
        }
    }
}

/**
 * 「布局与符号」「数字键盘」两组设置：照 Cf LayoutDisplaySettingsScreen.kt:186-256、318-438 的首页内容
 * 搬进主键盘按键区 · 布局标签（原来在 layout_display 整页上，分区重构后入口在这里，搜索锚点名不变）。
 */
@Composable
private fun LayoutAndSymbolsExtras(context: Context, tick: Int) {
    StudioPanelCard(title = "布局与符号", scope = "横竖屏布局、标点符号、回车与表情行为") {
        var perOrientation by remember(tick) { mutableStateOf(OrientationLayouts.isEnabled(context)) }
        StudioSwitchRow(
            title = "横竖屏分开记布局",
            subtitle = "横屏、竖屏和折叠屏的两块屏各用各的布局",
            checked = perOrientation,
        ) {
            perOrientation = it
            OrientationLayouts.setEnabled(context, it)
        }
        var punctuationCandidate by remember(tick) { mutableStateOf(SettingsPreferences.isPunctuationCommitsCandidateEnabled(context)) }
        StudioSwitchRow(
            title = "标点上屏首选",
            subtitle = "打字时点标点，先上屏首选再接标点",
            checked = punctuationCandidate,
        ) {
            punctuationCandidate = it
            SettingsPreferences.setPunctuationCommitsCandidateEnabled(context, it)
        }
        var pairedSymbols by remember(tick) { mutableStateOf(SettingsPreferences.isPairedSymbolsEnabled(context)) }
        StudioSwitchRow(
            title = "输入成对符号",
            subtitle = "输入左括号、左引号时自动补上右半边",
            checked = pairedSymbols,
        ) {
            pairedSymbols = it
            SettingsPreferences.setPairedSymbolsEnabled(context, it)
        }
        var digitSmartPunctuation by remember(tick) { mutableStateOf(SettingsPreferences.isDigitSmartPunctuationEnabled(context)) }
        StudioSwitchRow(
            title = "数字后标点自动半角",
            subtitle = "数字后句号先上半角「.」，紧接着再点一次变「。」；逗号、冒号（日语含顿号）后续非数字再转全角；关闭则原样上屏全角，退格一次可转半角",
            checked = digitSmartPunctuation,
        ) {
            digitSmartPunctuation = it
            SettingsPreferences.setDigitSmartPunctuationEnabled(context, it)
        }
        var smartPunctuation by remember(tick) { mutableStateOf(com.kingzcheung.xime.service.SmartPunctuation.isEnabled(context)) }
        StudioSwitchRow(
            title = "智能标点",
            subtitle = "数字或英文字母后的标点按半角上屏，接着打汉字再改回全角",
            checked = smartPunctuation,
        ) {
            smartPunctuation = it
            com.kingzcheung.xime.service.SmartPunctuation.setEnabled(context, it)
        }
        var symbolReturn by remember(tick) { mutableStateOf(SettingsPreferences.isSymbolReturnAfterPickEnabled(context)) }
        StudioSwitchRow(
            title = "选完符号自动返回",
            subtitle = "在符号页点一个符号后回到打字键盘",
            checked = symbolReturn,
        ) {
            symbolReturn = it
            SettingsPreferences.setSymbolReturnAfterPickEnabled(context, it)
        }
        var emojiReturn by remember(tick) { mutableStateOf(SettingsPreferences.isEmojiReturnAfterPickEnabled(context)) }
        StudioSwitchRow(
            title = "选完 Emoji 自动返回",
            subtitle = "选中表情后回到打字键盘",
            checked = emojiReturn,
        ) {
            emojiReturn = it
            SettingsPreferences.setEmojiReturnAfterPickEnabled(context, it)
        }
        var enterSends by remember(tick) { mutableStateOf(SettingsPreferences.isEnterSendsEnabled(context)) }
        StudioSwitchRow(
            title = "回车发送",
            subtitle = if (enterSends) "应用支持时点按发送，长按换行" else "回车换行，!@# + 回车发送",
            checked = enterSends,
        ) {
            enterSends = it
            SettingsPreferences.setEnterSendsEnabled(context, it)
        }
        if (remember(tick) { com.kingzcheung.xime.settings.SchemaManager.isSchemaEnabled(context, "cyime_zhuyin") }) {
            val kb = rememberKeyboardInputPreferences()
            StudioSwitchRow(
                title = "注音键盘对齐排列",
                subtitle = "注音键上下对齐，ㄦ 和删除键放到最下面一排；关掉是大千的交错排法",
                checked = kb.zhuyinAligned,
            ) { enabled ->
                kb.copy(layout = kb.layout.copy(zhuyinAligned = enabled)).save(context)
            }
        }
    }
    val kb = rememberKeyboardInputPreferences()
    StudioPanelCard(title = "数字键盘", scope = "数字键盘、数字行与数字短语") {
        var autoNumberKeyboard by remember(tick) { mutableStateOf(SettingsPreferences.isAutoNumberKeyboardEnabled(context)) }
        StudioSwitchRow(
            title = "数字框自动数字键盘",
            subtitle = "在号码、验证码等输入框里自动打开数字键盘",
            checked = autoNumberKeyboard,
        ) {
            autoNumberKeyboard = it
            SettingsPreferences.setAutoNumberKeyboardEnabled(context, it)
        }
        var keyboardPageMemory by remember(tick) { mutableStateOf(SettingsPreferences.isKeyboardPageMemoryEnabled(context)) }
        StudioSwitchRow(
            title = "记住上次停在的数字/符号页",
            subtitle = "收起键盘时停在数字键盘或符号页，下次在同一个应用里打开还在这页；数字框、密码框照输入框的要求",
            checked = keyboardPageMemory,
        ) {
            keyboardPageMemory = it
            SettingsPreferences.setKeyboardPageMemoryEnabled(context, it)
        }
        NumberPadOrderChoice()
        StudioJumpLinkRow(
            title = "数字键盘左栏符号",
            subtitle = "数字键盘左侧一列的符号",
            onClick = { openSideSymbolEditor(context, SideSymbolTarget.NUMBER) },
        )
        StudioSwitchRow(
            title = "数字行",
            subtitle = "在 26 键、14 键字母上方加一排数字",
            checked = kb.numberRow,
        ) { SettingsPreferences.setNumberRowEnabled(context, it) }
        if (kb.numberRow) {
            StudioSwitchRow(
                title = "数字行和字母一样高",
                subtitle = "关着时数字行矮一点。键盘总高不变",
                checked = kb.numberRowFullHeight,
            ) { SettingsPreferences.setNumberRowFullHeight(context, it) }
        }
        var digitPhrases by remember(tick) { mutableStateOf(com.kingzcheung.xime.service.DigitPhrases.isEnabled(context)) }
        StudioSwitchRow(
            title = "数字出短语",
            subtitle = "数字对得上编码开头时给出「我的短语」",
            checked = digitPhrases,
        ) {
            digitPhrases = it
            com.kingzcheung.xime.service.DigitPhrases.setEnabled(context, it)
        }
        var englishPhrases by remember(tick) { mutableStateOf(com.kingzcheung.xime.service.EnglishPhrases.isEnabled(context)) }
        StudioSwitchRow(
            title = "英文出短语",
            subtitle = "英文打出短语编码时，候选里给出「我的短语」",
            checked = englishPhrases,
        ) {
            englishPhrases = it
            com.kingzcheung.xime.service.EnglishPhrases.setEnabled(context, it)
        }
        var numberHistory by remember(tick) { mutableStateOf(com.kingzcheung.xime.service.NumberHistory.isEnabled(context)) }
        StudioSwitchRow(
            title = "联想常用数字",
            subtitle = "打过的常用长数字，打开头时直接给出",
            checked = numberHistory,
        ) {
            numberHistory = it
            com.kingzcheung.xime.service.NumberHistory.setEnabled(context, it)
        }
    }
}

/** 顶部预览里留白条的图标边长上限：比真键盘的 24dp 小一号，跟预览底排 26dp 的高度相称。 */
private const val BOTTOM_LIFT_PREVIEW_ICON_MAX_DP = 20f
/** 顶部预览的留白条最多画这么高；真键盘的留白可以更高，预览只按这个上限示意。 */
private const val BOTTOM_LIFT_PREVIEW_MAX_HEIGHT_DP = 56

/**
 * 分区预览的底排：宽度比例直接取真键盘底排权重 [QwertyBottomRowWeights]，
 * 紧凑一行时 !@# 并入 123、不画语言键，与真键盘（com.kingzcheung.xime.ui.keyboard.letterKeyboardBottomRow）同一套。
 */
@Composable
private fun PreviewBottomRow(
    colors: CanvasPalette,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    keyFont: FontFamily?,
    typo: com.kingzcheung.xime.settings.StudioTypographyConfig,
) {
    val weights = if (inputSettings.compactBottomRow) QwertyBottomRowWeights.Compact else QwertyBottomRowWeights.Standard
    Row(
        modifier = Modifier.fillMaxWidth().height(26.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val keyWeight = typo.keyWeightOr(FontWeight.Normal)
        data class Key(val label: String, val weight: Float, val special: Boolean = false, val enter: Boolean = false)
        val keys = buildList {
            if (weights.modeCount > 1) add(Key(customStyle.resolvedSymbolLabel(), weights.mode, special = true))
            add(Key(customStyle.resolvedNumberLabel(), weights.mode, special = true))
            add(Key("，", weights.punctuation))
            add(Key("空格", weights.space))
            add(Key("。", weights.punctuation))
            if (weights.language > 0f) add(Key("🌐", weights.language, special = true))
            add(Key("↵", weights.enter, enter = true))
        }
        keys.forEach { k ->
            val bg = when {
                k.enter -> colors.enterBg
                k.special -> colors.specialBg
                else -> colors.keyBg
            }
            val fg = if (k.special || k.enter) colors.specialText else colors.keyText
            Box(
                modifier = Modifier
                    .weight(k.weight)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Text(k.label, color = fg, fontSize = 9.sp, fontWeight = keyWeight, fontFamily = keyFont, maxLines = 1)
            }
        }
    }
}

/**
 * 顶部预览里的留白条：高度就是「底部位置 / 抬高 / 调低」当前的留白高度。
 * 快捷按钮开着且高度到了真键盘画按钮的门槛时，按两侧边距在两头各画一枚图标，空闲时只有图标没有色块；
 * 高度不够或开关关着就是一条空的底色横条。
 */
@Composable
private fun PreviewBottomLiftStrip(
    heightDp: Int,
    colors: CanvasPalette,
    inputSettings: KeyboardInputPreferences,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(heightDp.dp),
        shape = RoundedCornerShape(8.dp),
        color = colors.bottomBg,
    ) {
        if (inputSettings.bottomLiftActions && heightDp >= BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP) {
            val sidePadding = inputSettings.bottomLiftSidePadding
                .coerceIn(BOTTOM_LIFT_SIDE_PADDING_MIN, BOTTOM_LIFT_SIDE_PADDING_MAX).dp
            // 图标跟着留白高度缩，缩法与真键盘 BottomLiftSpacer 一样，只是预览里上限小一号。
            val iconSize = minOf(BOTTOM_LIFT_PREVIEW_ICON_MAX_DP.dp, heightDp.dp * 0.72f)
            val tint = colors.keyText.copy(alpha = 0.78f)
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = sidePadding),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = inputSettings.bottomLiftLeftAction.bottomLiftIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                )
                Icon(
                    imageVector = inputSettings.bottomLiftRightAction.bottomLiftIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}

/**
 * 用 Cf 已有的键区轮廓几何（StudioKeyboardGeometry.buildStudioKeyboardOutlineCells）画一张按键示意图。
 * 按当前配色（含皮肤调色板）与单键皮肤颜色（resolveSkinColors）画色块与文字；
 * 逐键贴图、角标与滑动动作仍不在此预览中展示。
 */
@Composable
private fun StudioOutlineKeyboardPreview(
    form: KeyboardFormChip,
    colors: CanvasPalette,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    keyShape: KeyShape,
    keyCorner: Dp,
    keyWeight: FontWeight,
    keyFont: FontFamily?,
    keyTextScale: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val cells = remember(form, customStyle, inputSettings, bodyMetrics, keyShape) {
        buildStudioKeyboardOutlineCells(
            form = form,
            customStyle = customStyle,
            inputSettings = inputSettings,
            bodyMetrics = bodyMetrics,
        )
    }
    val corner = if (keyShape.isSeamless) 0.dp else keyCorner
    val inset = if (keyShape.isSeamless) 0.dp else 1.dp
    val fontSize = (10.5f * keyTextScale.coerceIn(0.6f, 1.8f)).sp
    Layout(
        modifier = modifier,
        content = {
            cells.forEach { cell ->
                val baseBg = when {
                    cell.isEnter -> colors.enterBg
                    cell.isSpecial -> colors.specialBg
                    else -> colors.keyBg
                }
                val baseFg = if (cell.isSpecial || cell.isEnter) colors.specialText else colors.keyText
                val resolved = customStyle.resolveSkinColors(
                    cell.keyId,
                    isDark,
                    baseBg,
                    baseFg,
                    isFunctionKey = cell.isSpecial || cell.isEnter,
                )
                val bg = resolved?.first ?: baseBg
                val fg = resolved?.second ?: baseFg
                Box(
                    modifier = Modifier
                        .padding(inset / 2f)
                        .clip(com.kingzcheung.xime.ui.theme.keyCapShape(corner))
                        .background(bg)
                        .alpha(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cell.label,
                        color = fg,
                        fontSize = fontSize,
                        fontWeight = keyWeight,
                        fontFamily = keyFont,
                        maxLines = 1,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val insetPx = inset.roundToPx()
        val placeables = measurables.mapIndexed { index, measurable ->
            val cell = cells[index]
            val cellW = (cell.widthFraction * width).roundToInt().coerceAtLeast(1) - insetPx
            val cellH = (cell.heightFraction * height).roundToInt().coerceAtLeast(1) - insetPx
            measurable.measure(Constraints.fixed(cellW.coerceAtLeast(1), cellH.coerceAtLeast(1)))
        }
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val cell = cells[index]
                placeable.placeRelative(
                    (cell.xFraction * width).roundToInt() + insetPx / 2,
                    (cell.yFraction * height).roundToInt() + insetPx / 2,
                )
            }
        }
    }
}

/* ========================================================================== */
/* 可复用配置包导出/导入弹窗（支持皮肤 + 自定义布局自由勾选，Cj :2813-3020）     */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZonePackageExportDialog(
    context: Context,
    customStyle: KeyCustomStyleConfig,
    prefRev: Int,
    busy: Boolean,
    onDismiss: () -> Unit,
    onShare: (SkinExportOptions) -> Unit,
    onSaveFile: (SkinExportOptions) -> Unit,
) {
    val exportStats = remember(customStyle) { StudioSkinPackageManager.computeExportStats(context, customStyle) }
    val savedCustomLayouts = remember(prefRev) {
        runCatching { CustomKeyboardLayouts.load(context) }.getOrDefault(emptyList())
    }
    var skinName by remember { mutableStateOf("我的自定义配置") }
    var includeStyle by remember { mutableStateOf(true) }
    var includeAppearance by remember { mutableStateOf(true) }
    var includeGeometry by remember { mutableStateOf(true) }
    var includeFonts by remember { mutableStateOf(exportStats.fontCount > 0) }
    var includeKeySounds by remember { mutableStateOf(false) }
    var includeCustomLayouts by remember { mutableStateOf(savedCustomLayouts.isNotEmpty()) }
    var selectedLayoutIds by remember(savedCustomLayouts) { mutableStateOf(savedCustomLayouts.map { it.id }.toSet()) }
    val effectiveLayoutIds = if (includeCustomLayouts) selectedLayoutIds else emptySet()
    val hasAnySelection = includeStyle || includeAppearance || includeGeometry ||
        (includeFonts && exportStats.fontCount > 0) ||
        (includeKeySounds && exportStats.keySoundCount > 0) ||
        effectiveLayoutIds.isNotEmpty()
    fun buildOpts() = SkinExportOptions(
        skinName = skinName.trim().ifEmpty { "自定义配置包" },
        includeStyle = includeStyle,
        includeAppearance = includeAppearance,
        includeGeometry = includeGeometry,
        includeFonts = includeFonts && exportStats.fontCount > 0,
        includeKeySounds = includeKeySounds && exportStats.keySoundCount > 0,
        customLayoutIds = effectiveLayoutIds,
        customGeometryOnly = !includeStyle && !includeAppearance && effectiveLayoutIds.isNotEmpty(),
    )
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("导出皮肤与布局配置包 (.zip)") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = skinName,
                    onValueChange = { skinName = it.take(36) },
                    label = { Text("配置包名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                StudioSwitchRow("包含配色、贴图、编码区与悬浮语音皮肤", "当前引用 ${exportStats.imageCount} 张贴图（${exportStats.formattedImageSize()}）", includeStyle) { includeStyle = it }
                StudioSwitchRow("附带基础主题、玻璃、字号与留白预设", "含键盘背景图、底部留白、左右边距与快捷按钮配置", includeAppearance) { includeAppearance = it }
                if (includeAppearance && (exportStats.skippedGifBackground || exportStats.skippedSlideCount > 0)) {
                    val skippedDesc = buildList {
                        if (exportStats.skippedGifBackground) add("GIF 动图背景")
                        if (exportStats.skippedSlideCount > 0) add("${exportStats.skippedSlideCount} 张轮播图片")
                    }.joinToString("与")
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "提示：当前背景包含$skippedDesc。为控制分享包体积，超过 16 MB 的动图和轮播列表不会打入压缩包；16 MB 以内的动图背景可正常导出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
                StudioSwitchRow("包含单键宽窄与行高几何", "含自定义布局独立功能键尺寸", includeGeometry) { includeGeometry = it }
                if (exportStats.fontCount > 0) {
                    StudioSwitchRow("包含自定义字体（${exportStats.fontCount} 个，${exportStats.formattedFontSize()}）", "群内轻分享可关闭", includeFonts) { includeFonts = it }
                }
                if (exportStats.keySoundCount > 0) {
                    val packSuffix = exportStats.keySoundPackName?.let { "$it，" }.orEmpty()
                    StudioSwitchRow(
                        "包含自定义按键音效（${packSuffix}${exportStats.keySoundCount} 项，${exportStats.formattedKeySoundSize()}）",
                        "含默认按键音与单键自定义音效，群内轻分享可关闭",
                        includeKeySounds,
                    ) { includeKeySounds = it }
                }
                if (savedCustomLayouts.isNotEmpty()) {
                    StudioSwitchRow("包含自定义布局（已选 ${effectiveLayoutIds.size}/${savedCustomLayouts.size}）", "连同键位、键宽与自定义符号一起打包", includeCustomLayouts) { includeCustomLayouts = it }
                    if (includeCustomLayouts) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            savedCustomLayouts.forEach { layout ->
                                val checked = layout.id in selectedLayoutIds
                                SettingsChoiceChip(
                                    selected = checked,
                                    onClick = { selectedLayoutIds = if (checked) selectedLayoutIds - layout.id else selectedLayoutIds + layout.id },
                                    label = { Text(layout.name) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = !busy && hasAnySelection, onClick = { onShare(buildOpts()) }) { Text("直接分享") }
                Button(enabled = !busy && hasAnySelection, onClick = { onSaveFile(buildOpts()) }) { Text("保存到文件") }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZonePackageImportDialog(
    preview: SkinImportPreview,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (SkinImportOptions) -> Unit,
) {
    var applyStyle by remember(preview) { mutableStateOf(preview.hasStyle) }
    var applyAppearance by remember(preview) { mutableStateOf(preview.appearance != null) }
    var applyBottomLift by remember(preview) { mutableStateOf(false) }
    var applyGeometry by remember(preview) { mutableStateOf(preview.hasGeometry) }
    var applyFonts by remember(preview) {
        mutableStateOf(preview.fontFiles.isNotEmpty() || preview.hasTypography || preview.hasStyle || preview.appearance != null)
    }
    var applyKeySounds by remember(preview) { mutableStateOf(preview.hasKeySounds) }
    var applyCustomLayouts by remember(preview) { mutableStateOf(preview.hasCustomLayouts) }
    var selectedLayoutIndices by remember(preview) { mutableStateOf(preview.customLayouts.indices.toSet()) }
    var backupCurrent by remember(preview) { mutableStateOf(false) }
    var saveToSlot by remember(preview) { mutableStateOf(true) }
    val effectiveIndices = if (applyCustomLayouts) selectedLayoutIndices else emptySet()
    val willOverwriteLook = (applyStyle && preview.hasStyle) ||
        (applyAppearance && preview.appearance != null) ||
        (applyGeometry && preview.hasGeometry) ||
        (applyFonts && (preview.fontFiles.isNotEmpty() || preview.hasTypography || preview.hasStyle || preview.appearance != null))
    val hasSelection = (applyStyle && preview.hasStyle) ||
        (applyAppearance && preview.appearance != null) ||
        (applyBottomLift && preview.appearance?.hasBottomLiftSettings == true) ||
        (applyGeometry && preview.hasGeometry) ||
        (applyFonts && (preview.fontFiles.isNotEmpty() || preview.hasTypography)) ||
        (applyKeySounds && preview.hasKeySounds) ||
        effectiveIndices.isNotEmpty()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("导入配置包「${preview.skinName}」") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (preview.hasStyle || preview.appearance != null) {
                    SkinPackageVisualPreviewCard(preview = preview)
                }
                if (preview.hasStyle) {
                    val styleSubtitle = if (preview.hasVoicePadSkin) {
                        "含悬浮语音条 / 单钮球独立皮肤；关闭则保留当前配色与贴图"
                    } else {
                        "关闭则保留当前配色与贴图"
                    }
                    StudioSwitchRow("套用配色、贴图、贴纸与编码区样式", styleSubtitle, applyStyle) { applyStyle = it }
                }
                if (preview.appearance != null) StudioSwitchRow("套用基础主题、视觉样式与玻璃/圆角预设", "关闭则保留当前主题与视觉样式", applyAppearance) { applyAppearance = it }
                if (preview.appearance?.hasBottomLiftSettings == true) StudioSwitchRow("套用底部留白与底栏快捷按钮", "含高度、左右边距、底栏与左右快捷按钮", applyBottomLift) { applyBottomLift = it }
                if (preview.hasGeometry) StudioSwitchRow("套用单键宽窄与行高几何", "关闭则保留当前键宽", applyGeometry) { applyGeometry = it }
                if (preview.fontFiles.isNotEmpty()) {
                    StudioSwitchRow("导入并套用包内字体（${preview.fontFiles.size} 个）", "关闭则保留当前字体", applyFonts) { applyFonts = it }
                } else if (preview.hasTypography) {
                    StudioSwitchRow("套用包内字重与字体排版设置", "关闭则保留当前字体排版", applyFonts) { applyFonts = it }
                } else if (preview.hasStyle || preview.appearance != null) {
                    StudioSwitchRow("同步清除原皮肤字体（恢复默认）", "此皮肤包不含自定义字体，开启后不沿用上一套皮肤的字体", applyFonts) { applyFonts = it }
                }
                if (preview.hasKeySounds) {
                    val packLabel = preview.keySoundPackName?.let { "（$it）" }.orEmpty()
                    StudioSwitchRow(
                        "导入并启用包内按键音效$packLabel",
                        "保存为独立音效方案并立即启用，不覆盖现有方案",
                        applyKeySounds,
                    ) { applyKeySounds = it }
                }
                if (preview.hasCustomLayouts) {
                    StudioSwitchRow("导入自定义布局（已选 ${effectiveIndices.size}/${preview.customLayouts.size}）", "自动避开重名，不会覆盖现有布局", applyCustomLayouts) { applyCustomLayouts = it }
                    if (applyCustomLayouts) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            preview.customLayouts.forEachIndexed { idx, item ->
                                val checked = idx in selectedLayoutIndices
                                SettingsChoiceChip(
                                    selected = checked,
                                    onClick = { selectedLayoutIndices = if (checked) selectedLayoutIndices - idx else selectedLayoutIndices + idx },
                                    label = { Text(item.layout.name) },
                                )
                            }
                        }
                    }
                }
                if (willOverwriteLook) {
                    StudioSwitchRow(
                        "导入前备份当前皮肤到本地保存位",
                        "建议自调过皮肤时开启，避免覆盖后无法恢复",
                        backupCurrent,
                    ) { backupCurrent = it }
                }
                StudioSwitchRow(
                    "导入后保存到本地皮肤位",
                    "以压缩包文件名作为皮肤名保存为本地槽位，同名槽位会被覆盖更新；关闭则只套用不保存",
                    saveToSlot,
                ) { saveToSlot = it }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && hasSelection,
                onClick = {
                    onConfirm(
                        SkinImportOptions(
                            applyStyle = applyStyle,
                            applyAppearance = applyAppearance,
                            applyBottomLift = applyBottomLift,
                            applyGeometry = applyGeometry,
                            applyFonts = applyFonts,
                            applyKeySounds = applyKeySounds && preview.hasKeySounds,
                            applyCustomLayouts = applyCustomLayouts && effectiveIndices.isNotEmpty(),
                            selectedLayoutIndices = effectiveIndices,
                            backupCurrentBeforeApply = backupCurrent && willOverwriteLook,
                            saveImportedToSlot = saveToSlot,
                        ),
                    )
                },
            ) { Text(if (busy) "导入中…" else "确认导入") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
    )
}
