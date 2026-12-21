package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Keyboard
import androidx.compose.material.icons.twotone.Language
import androidx.compose.material.icons.twotone.Palette
import androidx.compose.material.icons.twotone.Security
import androidx.compose.material.icons.twotone.SpaceBar
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.rime.PreparationProgress
import com.kingzcheung.xime.settings.ChineseSchemas
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.FrostedGlassPreferences
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.CursorChoices
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.keyboard.keyboardHeightBounds
import kotlinx.coroutines.CancellationException
import com.kingzcheung.xime.ui.theme.KeyShape
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.LiquidGlassStrength
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val SETUP_WIZARD_PAGE_COUNT = 5

internal enum class WizardHeightPreset(val label: String, val deltaDp: Int, val previewHeightDp: Int) {
    COMPACT("紧凑", -26, 98),
    STANDARD("适中", 0, 114),
    COMFORTABLE("舒适", 26, 130),
}

internal fun wizardHeightDpForPreset(
    preset: WizardHeightPreset,
    defaultHeightDp: Int,
    bounds: IntRange,
): Int = (defaultHeightDp + preset.deltaDp).coerceIn(bounds.first, bounds.last)

internal fun resolveWizardHeightPreset(
    currentHeightDp: Int,
    defaultHeightDp: Int,
): WizardHeightPreset = when {
    currentHeightDp <= defaultHeightDp - 13 -> WizardHeightPreset.COMPACT
    currentHeightDp >= defaultHeightDp + 13 -> WizardHeightPreset.COMFORTABLE
    else -> WizardHeightPreset.STANDARD
}

internal enum class WizardBottomLiftPreset(val label: String, val paddingDp: Int, val previewBarDp: Int) {
    FLUSH("贴底", 0, 0),
    STANDARD("适中留白", 28, 22),
    HIGH("偏高舒适", 44, 30),
}

internal fun resolveWizardBottomLiftPreset(paddingDp: Int): WizardBottomLiftPreset = when {
    paddingDp <= 8 -> WizardBottomLiftPreset.FLUSH
    paddingDp >= 36 -> WizardBottomLiftPreset.HIGH
    else -> WizardBottomLiftPreset.STANDARD
}

/**
 * 新装设置向导（横滑 5 页预配置卡片流）：
 * 在后台部署词库期间让用户 15 秒完成主力输入方式、布局手感、外观与高频效率开关的预配置，
 * 最后一页完成系统输入法切换，并自然衔接已有的 9 页功能亮点。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SetupWizardPagerContent(
    status: SetupStatus,
    onEnable: () -> Unit,
    onSchemas: () -> Unit,
    onRetry: () -> Unit,
    onSwitch: () -> Unit,
    onFinish: () -> Unit,
    pickerFallbackHint: String? = null,
    onOpenImeSettings: () -> Unit = {},
    onOpenHighlights: (page: Int) -> Unit,
    progress: PreparationProgress.State = PreparationProgress.State(),
    stepElapsedMs: Long = 0L,
    stall: PreparationStall? = null,
    onExportLog: () -> Unit = {},
    onRestart: () -> Unit = {},
    showSkipDetection: Boolean = false,
    onSkipDetection: () -> Unit = {},
    showMigration: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { SETUP_WIZARD_PAGE_COUNT })
    var showDeployDetailDialog by remember { mutableStateOf(false) }

    // 真实配置状态（修改即实时写入持久化存储，与设置首页完全同源）
    val random17Scheme = remember { DoublePinyinScheme.ALL_BUILTINS.firstOrNull { it.ownLayout != null } }
    var currentSchema by remember { mutableStateOf(SettingsPreferences.getCurrentSchema(context)) }
    var schemaSwitching by remember { mutableStateOf(false) }
    var schemaTip by remember { mutableStateOf<String?>(null) }
    var pendingSchemaId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSchemaLabel by rememberSaveable { mutableStateOf<String?>(null) }

    val defaultHeightDp = remember(context) { SettingsPreferences.getDefaultKeyboardHeightDp(context, isLandscape = false) }
    val portraitScreenHeightDp = maxOf(
        context.resources.configuration.screenHeightDp,
        context.resources.configuration.screenWidthDp,
    )
    val heightBounds = remember(portraitScreenHeightDp) { keyboardHeightBounds(portraitScreenHeightDp, landscape = false) }
    var heightPreset by remember {
        mutableStateOf(resolveWizardHeightPreset(SettingsPreferences.getKeyboardHeightDp(context, false), defaultHeightDp))
    }
    var numberRow by remember { mutableStateOf(SettingsPreferences.isNumberRowEnabled(context)) }
    var bottomLiftPreset by remember {
        mutableStateOf(resolveWizardBottomLiftPreset(SettingsPreferences.getKeyboardBottomPaddingDp(context)))
    }
    var soundEnabled by remember { mutableStateOf(SettingsPreferences.isSoundEnabled(context)) }
    var vibrationEnabled by remember { mutableStateOf(SettingsPreferences.isVibrationEnabled(context)) }

    var darkMode by remember { mutableIntStateOf(SettingsPreferences.getDarkMode(context)) }
    var themeId by remember { mutableStateOf(SettingsPreferences.getKeyboardTheme(context)) }
    var keyShape by remember { mutableStateOf(SettingsPreferences.getKeyShape(context)) }
    var frostedEnabled by remember { mutableStateOf(FrostedGlassPreferences.read(context).enabled) }
    var liquidGlassEnabled by remember { mutableStateOf(SettingsPreferences.glassLiquid(context)) }
    var liquidGlassStrength by remember {
        mutableStateOf(LiquidGlassStrength.of(SettingsPreferences.glassLiquidStrength(context)))
    }

    var inputPrefs by remember { mutableStateOf(KeyboardInputPreferences.read(context)) }
    var localLearning by remember { mutableStateOf(SettingsPreferences.isPersonalAssociationLearningEnabled(context)) }

    // 若用户在词库部署过程中预设了方案，部署一就绪后串行应用；成功或失败后再清键，并正确透传协程取消。
    LaunchedEffect(status.ready, pendingSchemaId) {
        val targetId = pendingSchemaId ?: return@LaunchedEffect
        val targetLabel = pendingSchemaLabel ?: targetId
        if (!status.ready) return@LaunchedEffect
        schemaSwitching = true
        try {
            val msg = activateOnboardingSchema(context, targetId, targetLabel)
            currentSchema = SettingsPreferences.getCurrentSchema(context)
            schemaTip = msg
            if (pendingSchemaId == targetId) {
                pendingSchemaId = null
                pendingSchemaLabel = null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            schemaTip = "切换失败：${t.message ?: "请稍后重试"}"
            if (pendingSchemaId == targetId) {
                pendingSchemaId = null
                pendingSchemaLabel = null
            }
        } finally {
            schemaSwitching = false
        }
    }

    fun pickSchema(schemaId: String, label: String) {
        if (status.preparing) {
            // 部署进行中仅暂存可恢复的方案 ID 与高亮态，不并发写 Rime 文件
            pendingSchemaId = schemaId
            pendingSchemaLabel = label
            currentSchema = schemaId
            schemaTip = "已预设「$label」，词库准备完成后自动生效"
            return
        }
        if (schemaSwitching) return
        schemaSwitching = true
        schemaTip = "正在设置「$label」…"
        pendingSchemaId = null
        pendingSchemaLabel = null
        scope.launch {
            try {
                val msg = activateOnboardingSchema(context, schemaId, label)
                currentSchema = SettingsPreferences.getCurrentSchema(context)
                schemaTip = msg
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                schemaTip = "切换失败：${t.message ?: "请稍后重试"}"
            } finally {
                schemaSwitching = false
            }
        }
    }

    fun updateInputPrefs(transform: KeyboardInputPreferences.() -> KeyboardInputPreferences) {
        updateInputPreferences(context) { it.transform() }
        inputPrefs = KeyboardInputPreferences.read(context)
    }

    val previewDark = when (darkMode) {
        0 -> false
        1 -> true
        else -> isSystemInDarkTheme()
    }
    val allThemes = remember {
        KeyboardThemes.reload(context)
        KeyboardThemes.themes
    }
    val selectedTheme = remember(themeId, allThemes) {
        allThemes.firstOrNull { it.id == themeId } ?: KeyboardThemes.getThemeById(themeId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "欢迎使用 CfIME",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    DeployStatusPill(
                        status = status,
                        onClick = {
                            if (status.error != null) onRetry()
                            else showDeployDetailDialog = true
                        },
                    )
                    if (pagerState.currentPage < SETUP_WIZARD_PAGE_COUNT - 1) {
                        TextButton(
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(SETUP_WIZARD_PAGE_COUNT - 1) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text("跳过", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                },
            )
        },
        bottomBar = {
            SetupWizardBottomBar(
                currentPage = pagerState.currentPage,
                pageCount = SETUP_WIZARD_PAGE_COUNT,
                status = status,
                onPrev = {
                    if (pagerState.currentPage > 0) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    }
                },
                onNext = {
                    if (pagerState.currentPage < SETUP_WIZARD_PAGE_COUNT - 1) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                onSelectPage = { page ->
                    scope.launch { pagerState.animateScrollToPage(page) }
                },
                onPrimaryFinalAction = {
                    when {
                        status.complete -> onFinish()
                        !status.imeEnabled -> onEnable()
                        status.ready -> {
                            if (pickerFallbackHint != null) onOpenImeSettings() else onSwitch()
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (status.preparing) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .testTag("setup-wizard-deploy-banner"),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = status.detail ?: "正在后台首次初始化词库，可先完成下方配置，就绪后自动生效",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("setup-wizard-pager"),
            ) { page ->
            when (page) {
                0 -> WizardPageInputMethod(
                    status = status,
                    currentSchema = currentSchema,
                    random17Id = random17Scheme?.id,
                    random17Name = random17Scheme?.name,
                    switching = schemaSwitching,
                    statusTip = schemaTip,
                    progress = progress,
                    stepElapsedMs = stepElapsedMs,
                    stall = stall,
                    onEnable = onEnable,
                    onRetry = onRetry,
                    onExportLog = onExportLog,
                    onRestart = onRestart,
                    showSkipDetection = showSkipDetection,
                    onSkipDetection = onSkipDetection,
                    showMigration = showMigration,
                    onPickSchema = ::pickSchema,
                    onSchemas = onSchemas,
                )
                1 -> WizardPageLayoutAndFeel(
                    currentSchema = currentSchema,
                    random17Id = random17Scheme?.id,
                    numberRow = numberRow,
                    heightPreset = heightPreset,
                    bottomLiftPreset = bottomLiftPreset,
                    bottomLiftCursor = inputPrefs.bottomLiftCursor,
                    soundEnabled = soundEnabled,
                    vibrationEnabled = vibrationEnabled,
                    onNumberRowChange = { enabled ->
                        numberRow = enabled
                        SettingsPreferences.setNumberRowEnabled(context, enabled)
                    },
                    onHeightPresetChange = { preset ->
                        heightPreset = preset
                        val targetDp = wizardHeightDpForPreset(preset, defaultHeightDp, heightBounds)
                        SettingsPreferences.setKeyboardHeightDp(context, targetDp, isLandscape = false)
                    },
                    onBottomLiftPresetChange = { preset ->
                        bottomLiftPreset = preset
                        SettingsPreferences.setKeyboardBottomPaddingDp(context, preset.paddingDp)
                        if (preset.paddingDp > 0 && !inputPrefs.bottomLiftActions) {
                            updateInputPrefs { copy(layout = layout.copy(bottomLiftActions = true)) }
                        }
                    },
                    onBottomLiftCursorChange = { enabled ->
                        updateInputPrefs { copy(gesture = gesture.copy(bottomLiftCursor = enabled)) }
                    },
                    onSoundChange = { enabled ->
                        soundEnabled = enabled
                        SettingsPreferences.setSoundEnabled(context, enabled)
                    },
                    onVibrationChange = { enabled ->
                        vibrationEnabled = enabled
                        SettingsPreferences.setVibrationEnabled(context, enabled)
                    },
                )
                2 -> WizardPageAppearance(
                    darkMode = darkMode,
                    previewDark = previewDark,
                    selectedTheme = selectedTheme,
                    themes = allThemes,
                    keyShape = keyShape,
                    frostedEnabled = frostedEnabled,
                    liquidGlassEnabled = liquidGlassEnabled,
                    liquidGlassStrength = liquidGlassStrength,
                    onDarkModeChange = { mode ->
                        darkMode = mode
                        SettingsPreferences.setDarkMode(context, mode)
                    },
                    onThemeSelect = { scheme ->
                        themeId = scheme.id
                        SettingsPreferences.setKeyboardTheme(context, scheme.id)
                        KeyboardThemes.reload(context)
                    },
                    onKeyShapeSelect = { shape ->
                        keyShape = shape
                        SettingsPreferences.setKeyShape(context, shape)
                    },
                    onFrostedChange = { enabled ->
                        frostedEnabled = enabled
                        val current = FrostedGlassPreferences.read(context)
                        FrostedGlassPreferences.save(context, current.copy(enabled = enabled))
                        if (!enabled && liquidGlassEnabled) {
                            liquidGlassEnabled = false
                            SettingsPreferences.setGlassLiquid(context, false)
                        }
                    },
                    onLiquidGlassChange = { enabled ->
                        liquidGlassEnabled = enabled
                        SettingsPreferences.setGlassLiquid(context, enabled)
                        if (enabled && !frostedEnabled) {
                            frostedEnabled = true
                            val current = FrostedGlassPreferences.read(context)
                            FrostedGlassPreferences.save(context, current.copy(enabled = true))
                        }
                    },
                    onLiquidGlassStrengthChange = { strength ->
                        liquidGlassStrength = strength
                        SettingsPreferences.setGlassLiquidStrength(context, strength.id)
                    },
                )
                3 -> WizardPageEfficiencyHabits(
                    isDoublePinyin = DoublePinyinScheme.BUILTINS.any { it.id == currentSchema },
                    inputPrefs = inputPrefs,
                    localLearning = localLearning,
                    onSpaceHoldChange = { action ->
                        updateInputPrefs { CursorChoices.withSpaceHold(this, action) }
                    },
                    onChineseGlideChange = { enabled ->
                        updateInputPrefs { withChineseGlideTyping(enabled) }
                    },
                    onEnglishGlideChange = { enabled ->
                        updateInputPrefs { withGlideTyping(enabled) }
                    },
                    onNeighborCorrectionChange = { enabled ->
                        updateInputPrefs { copy(language = language.copy(neighborCorrection = enabled)) }
                    },
                    onDoublePinyinCorrectionChange = { enabled ->
                        updateInputPrefs { copy(language = language.copy(doublePinyinCorrection = enabled)) }
                    },
                    onLocalLearningChange = { enabled ->
                        localLearning = enabled
                        SettingsPreferences.setPersonalAssociationLearningEnabled(context, enabled)
                    },
                )
                else -> WizardPageFinishAndHighlights(
                    status = status,
                    pickerFallbackHint = pickerFallbackHint,
                    onEnable = onEnable,
                    onRetry = onRetry,
                    onSwitch = onSwitch,
                    onOpenImeSettings = onOpenImeSettings,
                    onOpenHighlights = onOpenHighlights,
                )
            }
        }
        }
    }

    if (showDeployDetailDialog) {
        AlertDialog(
            onDismissRequest = { showDeployDetailDialog = false },
            title = {
                Text(
                    when {
                        status.ready -> "词库已就绪"
                        status.error != null -> "词库准备需要处理"
                        else -> "正在后台准备词库"
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        status.ready -> {
                            Text("已准备好的方案：${status.schemas.joinToString("、")}。")
                            Text(
                                "你现在就可以自由滑完前面的偏好卡片，最后一步切换到 CfIME 即可开始输入。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        status.error != null -> {
                            Text(status.error, color = MaterialTheme.colorScheme.error)
                        }
                        else -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("首次使用正在后台部署词库与方案，你可以继续向右滑动先调好键盘习惯，部署完成后顶部会自动变绿提示。")
                            status.detail?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            stall?.let { PreparationStallNotice(it, onExportLog, onRestart) }
                        }
                    }
                }
            },
            confirmButton = {
                if (status.error != null) {
                    Button(onClick = {
                        showDeployDetailDialog = false
                        onRetry()
                    }) { Text("重试准备") }
                } else {
                    TextButton(onClick = { showDeployDetailDialog = false }) { Text("知道了") }
                }
            },
        )
    }
}

@Composable
private fun DeployStatusPill(
    status: SetupStatus,
    onClick: () -> Unit,
) {
    val pulseTransition = rememberInfiniteTransition(label = "deployPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "deployDotAlpha",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            status.error != null -> MaterialTheme.colorScheme.errorContainer
            status.ready -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "deployPillBg",
    )
    val fgColor = when {
        status.error != null -> MaterialTheme.colorScheme.onErrorContainer
        status.ready -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(
            0.8.dp,
            when {
                status.error != null -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                status.ready -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .padding(end = 4.dp)
            .testTag("setup-wizard-deploy-pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                status.ready -> {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(13.dp),
                    )
                }
                status.error != null -> {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(13.dp),
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Text(
                text = when {
                    status.ready -> "词库已就绪"
                    status.error != null -> "准备失败"
                    else -> "词库准备中"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fgColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WizardPageContainer(
    stepLabel: String,
    title: String,
    subtitle: String = "",
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(7.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Text(
                text = stepLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun WizardSectionCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WizardPageInputMethod(
    status: SetupStatus,
    currentSchema: String,
    random17Id: String?,
    random17Name: String?,
    switching: Boolean,
    statusTip: String?,
    progress: PreparationProgress.State,
    stepElapsedMs: Long,
    stall: PreparationStall?,
    onEnable: () -> Unit,
    onRetry: () -> Unit,
    onExportLog: () -> Unit,
    onRestart: () -> Unit,
    showSkipDetection: Boolean,
    onSkipDetection: () -> Unit,
    showMigration: Boolean,
    onPickSchema: (String, String) -> Unit,
    onSchemas: () -> Unit,
) {
    val shapeAndSpecialOptions = remember {
        listOf(
            "wubi86" to "五笔 86",
            "wubi98" to "五笔 98",
            "flypy" to "小鹤音形",
            "cyime_cangjie" to "仓颉",
            "cyime_quick" to "速成",
            "stroke" to "笔画",
            "cyime_zhuyin" to "注音",
        ) + com.kingzcheung.xime.settings.BuiltinLetterLayouts.all.map { it.id to it.name }
    }
    val shapeAndSpecialIds = remember(shapeAndSpecialOptions) { shapeAndSpecialOptions.map { it.first }.toSet() }
    val activePreset = remember(currentSchema, random17Id) {
        resolvePresetForSchema(currentSchema, random17Id)
    }
    var showDoublePinyinRow by remember(activePreset) {
        mutableStateOf(activePreset == QuickLayoutPreset.DOUBLE_PINYIN)
    }
    var showShapeAndSpecialRow by remember(currentSchema) {
        mutableStateOf(currentSchema in shapeAndSpecialIds)
    }
    val currentLabel = remember(currentSchema, shapeAndSpecialOptions) {
        DoublePinyinScheme.ALL_BUILTINS.firstOrNull { it.id == currentSchema }?.name
            ?: shapeAndSpecialOptions.firstOrNull { it.first == currentSchema }?.second
            ?: ChineseSchemas.displayName(currentSchema, currentSchema)
    }

    WizardPageContainer(
        stepLabel = "01 / 05",
        title = "先启用键盘，再选顺手的打字方式",
        subtitle = "后台正在自动准备词库，趁这会儿先挑好习惯的键盘，准备完就能直接用。",
    ) {
        // 1. 系统启用状态卡
        WizardSectionCard(highlighted = !status.imeEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (status.imeEnabled) Icons.Default.CheckCircle else Icons.TwoTone.Keyboard,
                    contentDescription = null,
                    tint = if (status.imeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (status.imeEnabled) "已在系统设置中启用 CfIME" else "第一步：在系统中启用 CfIME",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (!status.imeEnabled) {
                Button(
                    onClick = onEnable,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("去系统设置启用")
                }
            }
        }

        if (showSkipDetection) {
            Text(
                text = "已经在系统设置里启用、也能用 CfIME 打字，这里还是没变？有的手机读不到启用状态。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onSkipDetection, modifier = Modifier.fillMaxWidth()) {
                Text("跳过检测并开始使用")
            }
        }

        // 2. 词库准备进度（Cf 的部署分段、重试原因、卡住检测与日志导出）
        WizardPreparationCard(
            status = status,
            progress = progress,
            stepElapsedMs = stepElapsedMs,
            stall = stall,
            onRetry = onRetry,
            onExportLog = onExportLog,
            onRestart = onRestart,
        )

        // 3. 主力输入方式预选卡
        WizardSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "主力键盘与方案",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = currentLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val presets = buildList {
                    add(QuickLayoutPreset.FULL_26)
                    add(QuickLayoutPreset.NINE_KEY)
                    add(QuickLayoutPreset.DOUBLE_PINYIN)
                    add(QuickLayoutPreset.FOURTEEN_KEY)
                    if (random17Id != null) add(QuickLayoutPreset.RANDOM_17)
                }
                presets.forEach { preset ->
                    val selected = (activePreset == preset && currentSchema !in shapeAndSpecialIds) ||
                        (preset == QuickLayoutPreset.DOUBLE_PINYIN && showDoublePinyinRow)
                    SettingsChoiceChip(
                        selected = selected,
                        enabled = !switching,
                        onClick = {
                            when (preset) {
                                QuickLayoutPreset.FULL_26 -> {
                                    showDoublePinyinRow = false
                                    showShapeAndSpecialRow = false
                                    onPickSchema("rime_ice", "26 键全拼")
                                }
                                QuickLayoutPreset.NINE_KEY -> {
                                    showDoublePinyinRow = false
                                    showShapeAndSpecialRow = false
                                    onPickSchema("t9_pinyin", "九键")
                                }
                                QuickLayoutPreset.DOUBLE_PINYIN -> {
                                    showDoublePinyinRow = true
                                    showShapeAndSpecialRow = false
                                    if (activePreset != QuickLayoutPreset.DOUBLE_PINYIN) {
                                        val first = DoublePinyinScheme.BUILTINS.first()
                                        onPickSchema(first.id, first.name)
                                    }
                                }
                                QuickLayoutPreset.FOURTEEN_KEY -> {
                                    showDoublePinyinRow = false
                                    showShapeAndSpecialRow = false
                                    onPickSchema("pinyin_14jian", "14 键")
                                }
                                QuickLayoutPreset.RANDOM_17 -> {
                                    showDoublePinyinRow = false
                                    showShapeAndSpecialRow = false
                                    if (random17Id != null && random17Name != null) {
                                        onPickSchema(random17Id, random17Name)
                                    }
                                }
                            }
                        },
                        label = preset.label,
                    )
                }
                SettingsChoiceChip(
                    selected = showShapeAndSpecialRow || currentSchema in shapeAndSpecialIds,
                    enabled = !switching,
                    onClick = {
                        val next = !showShapeAndSpecialRow
                        showShapeAndSpecialRow = next
                        if (next) showDoublePinyinRow = false
                    },
                    label = if (showShapeAndSpecialRow) "形码 / 特殊布局 ▲" else "形码 / 特殊布局 ▼",
                )
            }

            if (showDoublePinyinRow) {
                Text(
                    text = "选择你的双拼键位",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DoublePinyinScheme.BUILTINS.forEach { dp ->
                        SettingsChoiceChip(
                            selected = currentSchema == dp.id,
                            enabled = !switching,
                            onClick = { onPickSchema(dp.id, dp.name) },
                            label = dp.name.removeSuffix("双拼"),
                        )
                    }
                }
            }

            if (showShapeAndSpecialRow) {
                Text(
                    text = "内置形码、笔画、注音与异形字母排列",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    shapeAndSpecialOptions.forEach { (id, name) ->
                        SettingsChoiceChip(
                            selected = currentSchema == id,
                            enabled = !switching,
                            onClick = { onPickSchema(id, name) },
                            label = name,
                        )
                    }
                }
            }

            statusTip?.let { tip ->
                Text(
                    text = tip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "外语方案、自建合并布局或导入万象 / 雾凇方案",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onSchemas,
                    enabled = !status.preparing,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(if (status.preparing) "准备完可选" else "更多方案")
                }
            }
        }

        if (showMigration) CyimeMigrationCard()
    }
}

@Composable
private fun WizardPreparationCard(
    status: SetupStatus,
    progress: PreparationProgress.State,
    stepElapsedMs: Long,
    stall: PreparationStall?,
    onRetry: () -> Unit,
    onExportLog: () -> Unit,
    onRestart: () -> Unit,
) {
    WizardSectionCard(highlighted = status.preparing) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = when {
                    status.ready -> Icons.Default.CheckCircle
                    status.error != null -> Icons.Default.ErrorOutline
                    else -> Icons.TwoTone.Keyboard
                },
                contentDescription = null,
                tint = if (status.ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = when {
                    status.ready -> "输入方案已就绪"
                    status.error != null -> "词库准备需要处理"
                    else -> "正在准备词库"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
        }
        when {
            status.preparing -> {
                val step = progress.step?.takeIf { it != PreparationProgress.Step.DONE }
                if (step == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(
                    progress = { PreparationProgress.fraction(progress) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "正在准备词库，首次使用可能需要几分钟…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (step != null) {
                    Text(
                        text = "第 ${step.ordinal + 1}/${PreparationProgress.Step.entries.size - 1} 步：${step.label}（${stepElapsedMs / 1000} 秒）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (step == PreparationProgress.Step.COMPILE && progress.total > 0) {
                        Text(
                            text = "已编译词典 ${progress.done}/${progress.total}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (progress.detail.isNotEmpty()) {
                        Text(
                            text = progress.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                status.detail?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                stall?.let { PreparationStallNotice(it, onExportLog, onRestart) }
            }
            status.error != null -> {
                Text(
                    text = status.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onRetry) { Text("重试准备") }
            }
            else -> Text(
                text = status.schemas.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WizardPageLayoutAndFeel(
    currentSchema: String,
    random17Id: String?,
    numberRow: Boolean,
    heightPreset: WizardHeightPreset,
    bottomLiftPreset: WizardBottomLiftPreset,
    bottomLiftCursor: Boolean,
    soundEnabled: Boolean,
    vibrationEnabled: Boolean,
    onNumberRowChange: (Boolean) -> Unit,
    onHeightPresetChange: (WizardHeightPreset) -> Unit,
    onBottomLiftPresetChange: (WizardBottomLiftPreset) -> Unit,
    onBottomLiftCursorChange: (Boolean) -> Unit,
    onSoundChange: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
) {
    val preset = remember(currentSchema, random17Id) { resolvePresetForSchema(currentSchema, random17Id) }
    val showNumberRowControl = preset != QuickLayoutPreset.NINE_KEY &&
        currentSchema != "stroke" && currentSchema != "cyime_zhuyin"

    WizardPageContainer(
        stepLabel = "02 / 05",
        title = "调好按键高度、留白与手感",
    ) {
        // 实时迷你键盘高度与留白示意（跟随第 1 页选中的实际方案变化）
        WizardMiniLayoutPreview(
            currentSchema = currentSchema,
            preset = preset,
            showNumberRow = showNumberRowControl && numberRow,
            heightPreset = heightPreset,
            bottomLiftPreset = bottomLiftPreset,
            bottomLiftCursor = bottomLiftCursor,
        )

        WizardSectionCard {
            if (showNumberRowControl) {
                WizardToggleRow(
                    title = "顶部独立数字行",
                    subtitle = "在字母键上方常驻 1 到 0 数字键，输密码和数字更省事",
                    checked = numberRow,
                    onCheckedChange = onNumberRowChange,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "键盘高度",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WizardHeightPreset.entries.forEach { item ->
                        WizardSegmentedPill(
                            label = item.label,
                            selected = heightPreset == item,
                            onClick = { onHeightPresetChange(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "全面屏底部留白",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WizardBottomLiftPreset.entries.forEach { item ->
                        WizardSegmentedPill(
                            label = item.label,
                            selected = bottomLiftPreset == item,
                            onClick = { onBottomLiftPresetChange(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (bottomLiftPreset != WizardBottomLiftPreset.FLUSH) {
                    WizardToggleRow(
                        title = "在底部留白区左右滑移光标",
                        subtitle = "手指在键盘下方留白处左右滑动即可精细移动光标",
                        checked = bottomLiftCursor,
                        onCheckedChange = onBottomLiftCursorChange,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "按键反馈",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WizardSegmentedPill(
                        label = if (vibrationEnabled) "震动：开" else "震动：关",
                        selected = vibrationEnabled,
                        onClick = { onVibrationChange(!vibrationEnabled) },
                        modifier = Modifier.weight(1f),
                    )
                    WizardSegmentedPill(
                        label = if (soundEnabled) "按键音：开" else "按键音：关",
                        selected = soundEnabled,
                        onClick = { onSoundChange(!soundEnabled) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun WizardMiniLayoutPreview(
    currentSchema: String,
    preset: QuickLayoutPreset?,
    showNumberRow: Boolean,
    heightPreset: WizardHeightPreset,
    bottomLiftPreset: WizardBottomLiftPreset,
    bottomLiftCursor: Boolean,
) {
    val bodyHeight by animateDpAsState(targetValue = heightPreset.previewHeightDp.dp, label = "wizPreviewBodyH")
    val liftHeight by animateDpAsState(targetValue = bottomLiftPreset.previewBarDp.dp, label = "wizPreviewLiftH")
    val kbBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val keyBg = MaterialTheme.colorScheme.surface
    val fnBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
    val builtinLetterLayout = remember(currentSchema) {
        com.kingzcheung.xime.settings.BuiltinLetterLayouts.all.firstOrNull { it.id == currentSchema }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = kbBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bodyHeight),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showNumberRow) {
                    Row(
                        modifier = Modifier.fillMaxWidth().weight(0.8f),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").forEach { n ->
                            MiniKeyCell(n, keyBg, ink, RoundedCornerShape(4.dp), Modifier.weight(1f).fillMaxSize())
                        }
                    }
                }
                when {
                    preset == QuickLayoutPreset.NINE_KEY -> {
                        val rows = listOf(
                            listOf("，。", "ABC", "DEF"),
                            listOf("GHI", "JKL", "MNO"),
                            listOf("PQRS", "TUV", "WXYZ"),
                        )
                        rows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MiniKeyCell("符", fnBg, ink, RoundedCornerShape(6.dp), Modifier.weight(0.75f).fillMaxSize())
                                row.forEach { label ->
                                    MiniKeyCell(label, keyBg, ink, RoundedCornerShape(6.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                MiniKeyCell("删", fnBg, ink, RoundedCornerShape(6.dp), Modifier.weight(0.75f).fillMaxSize())
                            }
                        }
                    }
                    preset == QuickLayoutPreset.FOURTEEN_KEY -> {
                        val rows = listOf(
                            listOf("QW", "ER", "TY", "UI", "OP"),
                            listOf("AS", "DF", "GH", "JK", "L"),
                            listOf("ZX", "CV", "BN", "M"),
                        )
                        rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (idx == 2) MiniKeyCell("⇧", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(0.8f).fillMaxSize())
                                row.forEach { label ->
                                    MiniKeyCell(label, keyBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                if (idx == 2) MiniKeyCell("⌫", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(0.8f).fillMaxSize())
                            }
                        }
                    }
                    preset == QuickLayoutPreset.RANDOM_17 -> {
                        val rows = listOf(
                            listOf("HP", "SR", "ZH", "B", "G", "W"),
                            listOf("L", "D", "Y", "J", "N", "CQ"),
                            listOf("K", "TX", "M", "F", "Z"),
                        )
                        rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                row.forEach { label ->
                                    MiniKeyCell(label, keyBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                if (idx == 2) MiniKeyCell("⌫", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1f).fillMaxSize())
                            }
                        }
                    }
                    currentSchema == "stroke" -> {
                        val rows = listOf(
                            listOf("一", "丨", "丿"),
                            listOf("丶", "乙", "通配"),
                            listOf("分词", "清屏", "符号"),
                        )
                        rows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MiniKeyCell("符", fnBg, ink, RoundedCornerShape(6.dp), Modifier.weight(0.75f).fillMaxSize())
                                row.forEach { label ->
                                    MiniKeyCell(label, keyBg, ink, RoundedCornerShape(6.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                MiniKeyCell("删", fnBg, ink, RoundedCornerShape(6.dp), Modifier.weight(0.75f).fillMaxSize())
                            }
                        }
                    }
                    currentSchema == "cyime_zhuyin" -> {
                        val rows = listOf(
                            listOf("ㄅ", "ㄉ", "ˇ", "ˋ", "ㄓ", "ˊ", "˙", "ㄚ", "ㄞ", "ㄢ", "ㄦ"),
                            listOf("ㄆ", "ㄊ", "ㄍ", "ㄐ", "ㄔ", "ㄗ", "ㄧ", "ㄛ", "ㄟ", "ㄣ"),
                            listOf("ㄇ", "ㄋ", "ㄎ", "ㄑ", "ㄕ", "ㄘ", "ㄨ", "ㄜ", "ㄠ", "ㄤ"),
                            listOf("ㄈ", "ㄌ", "ㄏ", "ㄒ", "ㄖ", "ㄙ", "ㄩ", "ㄝ", "ㄡ", "ㄥ"),
                        )
                        rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                row.forEach { ch ->
                                    MiniKeyCell(ch, keyBg, ink, RoundedCornerShape(4.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                if (idx == 3) MiniKeyCell("⌫", fnBg, ink, RoundedCornerShape(4.dp), Modifier.weight(1.2f).fillMaxSize())
                            }
                        }
                    }
                    builtinLetterLayout != null -> {
                        val rows = builtinLetterLayout.rows.map { r ->
                            r.filter { it != com.kingzcheung.xime.settings.CustomKeyboardLayout.EMPTY_SLOT }
                                .map { it.uppercase() }
                        }.filter { it.isNotEmpty() }
                        rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                if (idx == rows.lastIndex) MiniKeyCell("⇧", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1.1f).fillMaxSize())
                                row.forEach { label ->
                                    MiniKeyCell(label, keyBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                if (idx == rows.lastIndex) MiniKeyCell("⌫", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1.1f).fillMaxSize())
                            }
                        }
                    }
                    else -> {
                        val rows = listOf(
                            listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
                            listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
                            listOf("Z", "X", "C", "V", "B", "N", "M"),
                        )
                        rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = if (idx == 1) 10.dp else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                if (idx == 2) {
                                    MiniKeyCell("⇧", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1.3f).fillMaxSize())
                                }
                                row.forEach { ch ->
                                    MiniKeyCell(ch, keyBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1f).fillMaxSize())
                                }
                                if (idx == 2) {
                                    MiniKeyCell("⌫", fnBg, ink, RoundedCornerShape(5.dp), Modifier.weight(1.3f).fillMaxSize())
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().weight(0.95f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MiniKeyCell("123", fnBg, ink, RoundedCornerShape(6.dp), Modifier.weight(1.2f).fillMaxSize())
                    MiniKeyCell("空格", keyBg, ink, RoundedCornerShape(6.dp), Modifier.weight(3.2f).fillMaxSize())
                    MiniKeyCell("回车", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, RoundedCornerShape(6.dp), Modifier.weight(1.3f).fillMaxSize())
                }
            }

            if (liftHeight > 0.dp) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(liftHeight)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.TwoTone.Language,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (bottomLiftCursor) "← 左右滑动移光标 →" else "底部留白区",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (bottomLiftCursor) MaterialTheme.colorScheme.primary else ink.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.TwoTone.ContentPaste,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WizardPageAppearance(
    darkMode: Int,
    previewDark: Boolean,
    selectedTheme: KeyboardColorScheme,
    themes: List<KeyboardColorScheme>,
    keyShape: KeyShape,
    frostedEnabled: Boolean,
    liquidGlassEnabled: Boolean,
    liquidGlassStrength: LiquidGlassStrength,
    onDarkModeChange: (Int) -> Unit,
    onThemeSelect: (KeyboardColorScheme) -> Unit,
    onKeyShapeSelect: (KeyShape) -> Unit,
    onFrostedChange: (Boolean) -> Unit,
    onLiquidGlassChange: (Boolean) -> Unit,
    onLiquidGlassStrengthChange: (LiquidGlassStrength) -> Unit,
) {
    WizardPageContainer(
        stepLabel = "03 / 05",
        title = "挑一套顺眼的第一眼皮肤",
        subtitle = "支持自带渐变、毛玻璃与液态玻璃；进首页还能给每颗按键单独贴图换动图。",
    ) {
        WizardThemeLivePreview(
            scheme = selectedTheme,
            isDark = previewDark,
            keyShape = keyShape,
            frostedEnabled = frostedEnabled,
            liquidGlassEnabled = liquidGlassEnabled,
            liquidGlassStrength = liquidGlassStrength,
        )

        WizardSectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "明暗模式",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(2 to "跟随系统", 0 to "浅色", 1 to "深色").forEach { (mode, label) ->
                        WizardSegmentedPill(
                            label = label,
                            selected = darkMode == mode,
                            onClick = { onDarkModeChange(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "配色主题",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = selectedTheme.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    themes.forEach { scheme ->
                        val active = scheme.id == selectedTheme.id
                        val swatchBg = if (previewDark) scheme.keyboardBgDark else scheme.keyboardBgLight
                        val swatchAccent = if (previewDark) scheme.accentDark else scheme.accentLight
                        Surface(
                            onClick = { onThemeSelect(scheme) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (active) 1.5.dp else 0.8.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (scheme.keyboardBackground?.type == "gradient") {
                                                Modifier.keyboardBackground(
                                                    scheme.keyboardBackground,
                                                    previewDark,
                                                    swatchBg,
                                                    frostedGlass = FrostedGlassConfig(enabled = false),
                                                )
                                            } else Modifier.background(swatchBg),
                                        )
                                        .border(1.5.dp, swatchAccent, CircleShape),
                                )
                                Text(
                                    text = scheme.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "按键形态",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val activeShapeBucket = when (keyShape) {
                        KeyShape.BORDERLESS -> KeyShape.BORDERLESS
                        KeyShape.SHARP -> KeyShape.SHARP
                        KeyShape.DIVIDER_GRID -> KeyShape.DIVIDER_GRID
                        else -> KeyShape.ROUNDED
                    }
                    listOf(
                        KeyShape.ROUNDED to "圆角矩形",
                        KeyShape.SHARP to "直角",
                        KeyShape.BORDERLESS to "无框",
                        KeyShape.DIVIDER_GRID to "分割框",
                    ).forEach { (shape, label) ->
                        WizardSegmentedPill(
                            label = label,
                            selected = activeShapeBucket == shape,
                            onClick = { onKeyShapeSelect(shape) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            WizardToggleRow(
                title = "毛玻璃半透明背景",
                subtitle = "透出下方应用页面层次感，之后可细调模糊与不透明度",
                checked = frostedEnabled,
                onCheckedChange = onFrostedChange,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            WizardToggleRow(
                title = "液态玻璃",
                subtitle = "",
                checked = liquidGlassEnabled,
                onCheckedChange = onLiquidGlassChange,
            )

            if (liquidGlassEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "液态玻璃强度",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LiquidGlassStrength.entries.forEach { strength ->
                            WizardSegmentedPill(
                                label = strength.label,
                                selected = liquidGlassStrength == strength,
                                onClick = { onLiquidGlassStrengthChange(strength) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardThemeLivePreview(
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    keyShape: KeyShape,
    frostedEnabled: Boolean,
    liquidGlassEnabled: Boolean,
    liquidGlassStrength: LiquidGlassStrength,
) {
    val kbBg = if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
    val keyBgBase = if (isDark) scheme.keyBgDark else scheme.keyBgLight
    val fnBgBase = if (isDark) scheme.specialKeyDark else scheme.specialKeyLight
    val enterBgBase = (if (isDark) scheme.enterKeyDark else scheme.enterKeyLight) ?: fnBgBase
    val keyInk = if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
    val fnInk = (if (isDark) scheme.specialKeyTextColorDark else scheme.specialKeyTextColorLight) ?: keyInk
    val neutralCand = resolveNeutralCandidateInputPalette(isDark)
    val liquidActive = frostedEnabled && liquidGlassEnabled && !keyShape.isSeamless
    val effectiveKeyBg = when {
        keyShape.isBorderless -> Color.Transparent
        liquidActive -> keyBgBase.copy(alpha = if (isDark) 0.56f else 0.78f)
        frostedEnabled -> keyBgBase.copy(alpha = 0.72f)
        else -> keyBgBase
    }
    val effectiveFnBg = when {
        keyShape.isBorderless -> Color.Transparent
        liquidActive -> fnBgBase.copy(alpha = if (isDark) 0.58f else 0.78f)
        frostedEnabled -> fnBgBase.copy(alpha = 0.72f)
        else -> fnBgBase
    }
    val cellShape = RoundedCornerShape(if (keyShape.isSeamless) 0.dp else 6.dp)
    val cellGap: Dp = if (keyShape.isSeamless) 0.dp else 4.dp
    val dividerBorder = when {
        keyShape.hasDividerFrame -> BorderStroke(0.5.dp, keyInk.copy(alpha = 0.16f))
        liquidActive -> BorderStroke(
            width = liquidGlassStrength.strokeDp.coerceIn(0.8f, 1.7f).dp,
            color = Color.White.copy(
                alpha = when (liquidGlassStrength) {
                    LiquidGlassStrength.STANDARD -> if (isDark) 0.28f else 0.65f
                    LiquidGlassStrength.STRONG -> if (isDark) 0.44f else 0.82f
                    LiquidGlassStrength.STRONGEST -> if (isDark) 0.62f else 0.95f
                },
            ),
        )
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = kbBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (scheme.keyboardBackground != null) {
                        Modifier.keyboardBackground(
                            scheme.keyboardBackground,
                            isDark,
                            kbBg,
                            frostedGlass = FrostedGlassConfig(enabled = false),
                        )
                    } else Modifier,
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "明天",
                        color = neutralCand.selectedText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = "明天下午",
                        color = neutralCand.candidateText,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = "明天见",
                        color = neutralCand.candidateText,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.weight(1f))
                    if (frostedEnabled) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = keyBgBase.copy(alpha = 0.55f),
                        ) {
                            Text(
                                text = if (liquidActive) "液态玻璃(${liquidGlassStrength.label})" else "毛玻璃",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = keyInk,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(28.dp),
                    horizontalArrangement = Arrangement.spacedBy(cellGap),
                ) {
                    listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P").forEach { ch ->
                        MiniKeyCell(ch, effectiveKeyBg, keyInk, cellShape, Modifier.weight(1f).fillMaxSize(), dividerBorder)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(28.dp).padding(horizontal = if (keyShape.isSeamless) 0.dp else 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(cellGap),
                ) {
                    listOf("A", "S", "D", "F", "G", "H", "J", "K", "L").forEach { ch ->
                        MiniKeyCell(ch, effectiveKeyBg, keyInk, cellShape, Modifier.weight(1f).fillMaxSize(), dividerBorder)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(28.dp),
                    horizontalArrangement = Arrangement.spacedBy(cellGap),
                ) {
                    MiniKeyCell("123", effectiveFnBg, fnInk, cellShape, Modifier.weight(1.2f).fillMaxSize(), dividerBorder)
                    MiniKeyCell("空格", effectiveKeyBg, keyInk, cellShape, Modifier.weight(3.2f).fillMaxSize(), dividerBorder)
                    MiniKeyCell("发送", enterBgBase.copy(alpha = if (frostedEnabled) 0.85f else 1f), fnInk, cellShape, Modifier.weight(1.3f).fillMaxSize(), dividerBorder)
                }
            }
        }
    }
}

@Composable
private fun WizardPageEfficiencyHabits(
    isDoublePinyin: Boolean,
    inputPrefs: KeyboardInputPreferences,
    localLearning: Boolean,
    onSpaceHoldChange: (SpaceHoldAction) -> Unit,
    onChineseGlideChange: (Boolean) -> Unit,
    onEnglishGlideChange: (Boolean) -> Unit,
    onNeighborCorrectionChange: (Boolean) -> Unit,
    onDoublePinyinCorrectionChange: (Boolean) -> Unit,
    onLocalLearningChange: (Boolean) -> Unit,
) {
    WizardPageContainer(
        stepLabel = "04 / 05",
        title = "开启顺手的高频效率习惯",
        subtitle = "都是日常最常用到的核心体验，后续在设置里随时可以微调。",
    ) {
        WizardSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.TwoTone.SpaceBar, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("长按空格键做什么", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    SpaceHoldAction.CURSOR to "移动光标",
                    SpaceHoldAction.VOICE_TOGGLE to "按住说话",
                    SpaceHoldAction.REPEAT to "连续空格",
                ).forEach { (action, label) ->
                    WizardSegmentedPill(
                        label = label,
                        selected = CursorChoices.spaceHold(inputPrefs) == action,
                        onClick = { onSpaceHoldChange(action) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        WizardSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.TwoTone.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("纠错与滑行输入", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            WizardToggleRow(
                title = "邻键智能纠错",
                subtitle = "按歪、错按或漏按时自动纠正整句候选",
                checked = inputPrefs.neighborCorrection,
                onCheckedChange = onNeighborCorrectionChange,
            )
            if (isDoublePinyin) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                WizardToggleRow(
                    title = "双拼专项纠错",
                    checked = inputPrefs.neighborCorrection && inputPrefs.doublePinyinCorrection,
                    enabled = inputPrefs.neighborCorrection,
                    onCheckedChange = onDoublePinyinCorrectionChange,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            WizardToggleRow(
                title = "中文滑行输入",
                subtitle = "26 键上不抬手指连划拼出整词",
                checked = inputPrefs.chineseGlideTyping,
                onCheckedChange = onChineseGlideChange,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            WizardToggleRow(
                title = "英文滑行输入",
                subtitle = "英文键盘直接连划出词并自动纠错",
                checked = inputPrefs.glideTyping,
                onCheckedChange = onEnglishGlideChange,
            )
        }

        WizardSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.TwoTone.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("本地自学习与隐私", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            WizardToggleRow(
                title = "记住我的常用词与输入习惯",
                subtitle = "越用越顺手，长按候选忘记词条后不会再推荐",
                checked = localLearning,
                onCheckedChange = onLocalLearningChange,
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ) {
                Text(
                    text = "输入内容与学习记录默认仅保存在手机本地，不上传服务器；在线语音与云同步需你手动开启。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WizardPageFinishAndHighlights(
    status: SetupStatus,
    pickerFallbackHint: String?,
    onEnable: () -> Unit,
    onRetry: () -> Unit,
    onSwitch: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onOpenHighlights: (Int) -> Unit,
) {
    WizardPageContainer(
        stepLabel = "05 / 05",
        title = "切换到 CfIME，准备开始打字",
        subtitle = "刚刚的偏好都已经保存好，完成下面切换即可立刻体验。",
    ) {
        // 1. 启用状态
        WizardChecklistRow(
            index = 1,
            title = "启用 CfIME",
            done = status.imeEnabled,
            stateLabel = if (status.imeEnabled) "已启用" else "待启用",
        ) {
            if (!status.imeEnabled) {
                Button(onClick = onEnable, modifier = Modifier.fillMaxWidth()) {
                    Text("去系统设置启用")
                }
            }
        }

        // 2. 词库准备状态
        WizardChecklistRow(
            index = 2,
            title = "准备输入方案",
            done = status.ready,
            stateLabel = when {
                status.preparing -> "准备中"
                status.error != null -> "需要处理"
                status.ready -> "已就绪"
                else -> "待准备"
            },
        ) {
            when {
                status.preparing -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        text = status.detail ?: "正在后台准备词库，可以顺手点下方卡片先看看 $FeatureHighlightCount 大功能亮点…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                status.error != null -> {
                    Text(status.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onRetry) { Text("重试准备") }
                }
                else -> {
                    Text(
                        text = status.schemas.joinToString("、"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 3. 切换到 CfIME
        WizardChecklistRow(
            index = 3,
            title = "切换到 CfIME",
            done = status.imeEnabled && status.imeSelected,
            stateLabel = if (status.imeEnabled && status.imeSelected) "已切换" else "待切换",
        ) {
            if (!status.imeEnabled || !status.imeSelected) {
                val canSwitch = status.imeEnabled && status.ready
                if (pickerFallbackHint == null) {
                    Text(
                        text = "启用并准备完成后，在系统输入法选择器中选中 CfIME。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onSwitch,
                        enabled = canSwitch,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("选择 CfIME")
                    }
                } else {
                    Text(
                        text = pickerFallbackHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onOpenImeSettings,
                        enabled = canSwitch,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("去系统设置选择 CfIME")
                    }
                    TextButton(
                        onClick = onSwitch,
                        enabled = canSwitch,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("仍用输入法选择框")
                    }
                }
            }
        }

        if (status.complete) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = "✓ 已全部就绪，点击底部「开始使用」即可进入主页",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        // 衔接 9 页功能亮点卡片
        Surface(
            onClick = { onOpenHighlights(0) },
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup-wizard-open-highlights"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Icon(
                            imageVector = Icons.TwoTone.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(8.dp).size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "探索 CfIME $FeatureHighlightCount 大功能亮点",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        0 to "局部改词",
                        2 to "游戏悬浮语音",
                        3 to "双拼专项纠错",
                        5 to "剪贴板拆字",
                        6 to "单键动图皮肤",
                        9 to "物理键盘",
                    ).forEach { (targetPage, tag) ->
                        Surface(
                            onClick = { onOpenHighlights(targetPage) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardChecklistRow(
    index: Int,
    title: String,
    done: Boolean,
    stateLabel: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    WizardSectionCard(highlighted = done) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.size(24.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (done) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    } else {
                        Text(
                            text = index.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stateLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        content()
    }
}

@Composable
private fun SetupWizardBottomBar(
    currentPage: Int,
    pageCount: Int,
    status: SetupStatus,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onPrimaryFinalAction: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // 胶囊指示点（借鉴平滑展开视觉）
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(pageCount) { idx ->
                            val selected = idx == currentPage
                            val width by animateDpAsState(targetValue = if (selected) 18.dp else 6.dp, label = "wizDotW")
                            val color by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                                label = "wizDotC",
                            )
                            Box(
                                modifier = Modifier
                                    .width(width)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(color)
                                    .clickable { onSelectPage(idx) },
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (currentPage > 0) {
                        TextButton(onClick = onPrev) {
                            Text("上一步")
                        }
                    }
                    if (currentPage < pageCount - 1) {
                        Button(
                            onClick = onNext,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Text("下一步")
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        val finalLabel = when {
                            status.complete -> "开始使用"
                            !status.imeEnabled -> "去启用"
                            status.ready -> "选择 CfIME"
                            else -> "等待词库就绪"
                        }
                        val finalEnabled = status.complete || !status.imeEnabled || status.ready
                        Button(
                            onClick = onPrimaryFinalAction,
                            enabled = finalEnabled,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Text(finalLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardToggleRow(
    title: String,
    subtitle: String = "",
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val _unusedSubtitle = subtitle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun WizardSegmentedPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsChoiceChip(
        selected = selected,
        onClick = onClick,
        label = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun MiniKeyCell(
    label: String,
    bg: Color,
    fg: Color,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
) {
    Surface(
        shape = shape,
        color = bg,
        border = border,
        modifier = modifier,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = fg,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
