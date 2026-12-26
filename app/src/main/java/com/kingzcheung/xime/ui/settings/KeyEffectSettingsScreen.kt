package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.selection.selectableGroup
import com.kingzcheung.xime.settings.KeyFaceLight
import com.kingzcheung.xime.settings.PerformanceCosts
import com.kingzcheung.xime.viewmodel.KeyEffectUiState
import com.kingzcheung.xime.settings.KeysConfigHelper
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import com.kingzcheung.xime.ui.keyboard.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.platform.HapticTune
import com.kingzcheung.xime.viewmodel.KeyEffectSettingsViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyEffectSettingsContent(
    onBack: () -> Unit
) {
    val viewModel: KeyEffectSettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    KeyboardSettingsScaffold("按键效果", onBack, preview = true) { modifier ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(
            state = listState,
            modifier = modifier.settingsGutterScroll(listState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()
        ) {
            item {
                SettingsSection(title = "按键音效", content = {
                    Row(
                        modifier = Modifier.settingsSearchAnchor("启用按键音")
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "启用按键音",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "按键时播放音效",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.soundEnabled,
                            onCheckedChange = { viewModel.setSoundEnabled(it) }
                        )
                    }

                    if (uiState.soundEnabled) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        // 按键音色：和音量一样是按键音的从属行，按键音关掉时一起隐藏；写入即时生效（FeedbackManager 监听这个键）。
                        KeySoundStyleSetting(onOpenSingleKeySound = null)
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        Column(
                            modifier = Modifier.settingsSearchAnchor("音量大小").padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "音量大小",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${uiState.soundVolume}%",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Slider(
                                value = uiState.soundVolume.toFloat(),
                                onValueChange = { viewModel.setSoundVolume(it.toInt()) },
                                valueRange = 0f..100f,
                                steps = 19
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        KeySoundCapturableSetting()
                    }
                })
            }

            item {
                SettingsSection(title = "振动反馈", content = {
                    Column(modifier = Modifier.settingsSearchAnchor("触觉反馈模式").padding(16.dp)) {
                        Text(
                            text = "触觉反馈模式",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            // 有人调了半天不知道强弱在哪调（用户转述 10-31）：直接说强弱归谁管。
                            // 但本机有厂商通道时，档位是我们自己发下去的，根本不读系统强度，
                            // 再说「在系统设置里调」就是把人往错的地方引。
                            text = if (uiState.hapticTune != null) "跟随系统：交给系统处理"
                                else "跟随系统：强弱在系统设置里调",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // 卡片高度按字号算：图示两行文字 + 间距 + 卡片内外边距 + 下方标题，大字体下也不裁字。
                        val hapticRowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
                            HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp()
                        } + 4.dp + 32.dp + 6.dp + 4.dp
                        Row(
                            modifier = Modifier.fillMaxWidth().height(maxOf(104.dp, hapticRowHeight)),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "following_system" to "跟随系统",
                                "enabled" to "启用",
                                "disabled" to "关闭"
                            ).forEach { (value, label) ->
                                IllustratedChoiceCard(label, uiState.hapticMode == value,
                                    onClick = { viewModel.setHapticMode(value) },
                                    modifier = Modifier.weight(1f), tag = "haptic-mode:$value") {
                                    HapticModeIllustration(value)
                                }
                            }
                        }
                    }

                    if (uiState.hapticMode != "disabled") {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        Row(
                            modifier = Modifier.settingsSearchAnchor("按键抬起振动")
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "按键抬起振动",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "手指抬起时也振动一下",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.hapticOnKeyUp,
                                onCheckedChange = { viewModel.setHapticOnKeyUp(it) }
                            )
                        }
                    }

                    if (uiState.hapticMode == "enabled") {
                        val tune = uiState.hapticTune
                        // 厂商通道接管后，触感长短由厂商自己的波形决定；再叠上用户设的毫秒数，
                        // 等于让线性马达持续通电，声音会从「哒」变成「嗡」（用户实测反馈的就是这个）。
                        // 所以厂商通道走自己的档位/强度控件，没有厂商通道的用下面两条强度滑条。
                        // 厂商通道给的档位都是有限几档，滑到整数就落档；只有一档等于没得调，就不给控件了。
                        if (tune is HapticTune.Stepped && tune.levels >= 2) {
                            val levels = tune.levels
                            // 老用户可能存着超出本机档数的值（4 档机型存的 4 档，换到 2 档机型上），
                            // 显示和滑条都按本机档数夹住，不然滑条会停在轨道外面。
                            val pressLevel = uiState.pressLevel.coerceIn(1, levels)
                            val longPressLevel = uiState.longPressLevel.coerceIn(1, levels)
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Column(modifier = Modifier.settingsSearchAnchor("按键振动档位").padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "按键振动档位",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    // 档位是离散编号，显示百分比或 0..255 会让人以为在调强度数值。
                                    Text(
                                        text = "第 $pressLevel 档",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                // steps 数的是中间档：两档时 steps 为 0，滑条连续拉，靠 roundToInt 落档。
                                Slider(
                                    value = pressLevel.toFloat(),
                                    onValueChange = { viewModel.setPressLevel(it.roundToInt().coerceIn(1, levels)) },
                                    valueRange = 1f..levels.toFloat(),
                                    steps = levels - 2
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Column(modifier = Modifier.settingsSearchAnchor("长按振动档位").padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "长按振动档位",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "第 $longPressLevel 档",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Slider(
                                    value = longPressLevel.toFloat(),
                                    onValueChange = { viewModel.setLongPressLevel(it.roundToInt().coerceIn(1, levels)) },
                                    valueRange = 1f..levels.toFloat(),
                                    steps = levels - 2
                                )
                            }
                        } else if (tune == HapticTune.Continuous) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Column(modifier = Modifier.settingsSearchAnchor("按键振动振幅").padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "按键振动振幅",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (uiState.pressAmplitude == 0) "系统默认" else "${uiState.pressAmplitude}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Slider(
                                    value = uiState.pressAmplitude.toFloat(),
                                    onValueChange = { viewModel.setPressAmplitude(it.toInt()) },
                                    valueRange = 0f..255f,
                                    steps = 50
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Column(modifier = Modifier.settingsSearchAnchor("长按振动振幅").padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "长按振动振幅",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (uiState.longPressAmplitude == 0) "系统默认" else "${uiState.longPressAmplitude}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Slider(
                                    value = uiState.longPressAmplitude.toFloat(),
                                    onValueChange = { viewModel.setLongPressAmplitude(it.toInt()) },
                                    valueRange = 0f..255f,
                                    steps = 50
                                )
                            }
                            Text(
                                text = "设为 0 时用默认强度",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                            )
                        } else if (tune == null) {
                            // 12-07：原来四条滑条（点按/长按 × 时长 ms/振幅 0–255），要懂马达参数才会调，多数机器上又只有一种起作用。
                            // 合成两条强度滑条：每档同时定好时长和振幅，机器认哪个用哪个；拖到哪档就按那档振一下（见 VibrationStrength）。
                            val view = androidx.compose.ui.platform.LocalView.current
                            val context = androidx.compose.ui.platform.LocalContext.current
                            val feedback = androidx.compose.runtime.remember {
                                com.kingzcheung.xime.service.FeedbackManager(context.applicationContext).also { it.initialize() }
                            }
                            androidx.compose.runtime.DisposableEffect(feedback) { onDispose { feedback.release() } }
                            @Composable
                            fun StrengthRow(title: String, detail: String, longPress: Boolean, duration: Int, amplitude: Int,
                                tag: String, save: (Int, Int) -> Unit) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            val level = com.kingzcheung.xime.settings.VibrationStrength.levelOf(duration, amplitude, uiState.hapticPrimitives)
                            SettingsChoiceRow(title, detail) {
                                SettingsStepSlider(com.kingzcheung.xime.settings.VibrationStrength.LEVELS.toList(), level,
                                    label = com.kingzcheung.xime.settings.VibrationStrength::label, default = 0, tag = tag,
                                    onChange = { next ->
                                        if (next != level) {
                                            val (d, a) = com.kingzcheung.xime.settings.VibrationStrength.values(next,
                                                uiState.hapticPrimitives, uiState.hasAmplitudeControl)
                                            save(d, a)
                                            // 每换一档振一下，手上感觉到就是键盘里的样子。
                                            view.post { feedback.hapticFeedback(view, longPress = longPress) }
                                        }
                                    },
                                    onCommit = {})
                            }
                        }
                            StrengthRow("点按振动", "打字时每个键的振动", false, uiState.pressDuration, uiState.pressAmplitude,
                                "vibration-press-strength") { d, a ->
                                viewModel.setPressDuration(d); viewModel.setPressAmplitude(a)
                            }
                            StrengthRow("长按振动", "长按出符号、连删时的振动", true, uiState.longPressDuration, uiState.longPressAmplitude,
                                "vibration-long-press-strength") { d, a ->
                                viewModel.setLongPressDuration(d); viewModel.setLongPressAmplitude(a)
                            }
                            // 说明文字跟着上面实际给出了哪种控件走，没控件就不解释。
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
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                                )
                            }
                        }
                    }
                })
            }
            item {
                KeyVisualEffectSettings(
                    uiState, viewModel::setFaceLight, viewModel::setKeyAnimationEnabled,
                    viewModel::setGapLightEnabled, viewModel::setGapLight,
                )
            }
        }
    }
}

@Composable
internal fun KeyVisualEffectSettings(
    state: KeyEffectUiState,
    onLightChange: (KeyFaceLight) -> Unit,
    onAnimationChange: (Boolean) -> Unit,
    onGapLightChange: (Boolean) -> Unit,
    onGapLightConfigChange: (com.kingzcheung.xime.settings.KeyGapLightConfig) -> Unit,
) {
    val light = KeyFaceLight.from(state.keyHighlightEnabled, state.keyGlowEnabled)
    val gapLight = state.gapLight
    SettingsSection(title = "键面光效") {
        Column(Modifier.selectableGroup()) {
            TierRow("关闭", "按下时键面颜色不变。", light == KeyFaceLight.OFF) { onLightChange(KeyFaceLight.OFF) }
            SettingsRowDivider()
            TierRow("仅亮灭", "按下变色，松手立即恢复。", light == KeyFaceLight.HIGHLIGHT) { onLightChange(KeyFaceLight.HIGHLIGHT) }
            SettingsRowDivider()
            TierRow("炫光", "按住发光，松手后逐渐淡出。", light == KeyFaceLight.GLOW) { onLightChange(KeyFaceLight.GLOW) }
            PerformanceCostNote(PerformanceCosts.Item.KEY_GLOW, Modifier.padding(start = 56.dp, end = 12.dp, bottom = 8.dp))
        }
    }
    Spacer(Modifier.height(16.dp))
    SettingsSection(title = "其他动效", content = {
        Column(Modifier.padding(16.dp)) {
            KeyVisualEffectToggle("键帽回弹", "点按时键帽缩放回弹。",
                state.keyAnimationEnabled, onAnimationChange, PerformanceCosts.Item.KEY_ANIMATION)
            Spacer(Modifier.height(12.dp))
            KeyVisualEffectToggle("键缝动效", "点按时光沿键缝扩散",
                gapLight.enabled, onGapLightChange, PerformanceCosts.Item.KEY_GAP_LIGHT)
            if (gapLight.enabled) KeyGapLightDetailSettings(gapLight, onGapLightConfigChange)
            Spacer(Modifier.height(12.dp))
            CandidateMotionToggle()
            Spacer(Modifier.height(12.dp))
            Text("点按下方按键预览。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            val preview = rememberKeyboardInputPreferences().let { next ->
                next.copy(appearance = next.appearance.copy(
                    keyHighlightEnabled = state.keyHighlightEnabled, keyGlowEnabled = state.keyGlowEnabled,
                    keyAnimationEnabled = state.keyAnimationEnabled, gapLight = gapLight))
            }
            CompositionLocalProvider(LocalKeyboardInputPreferences provides preview,
                LocalKeyCornerRadius provides KeysConfigHelper.getKeyboardKeyConfig().cornerRadius.dp) {
                // 预览也带键缝光层：和键盘上一样画在键帽底下，从这四个键的键缝里露出来。
                val gapLightField = rememberKeyGapLight()
                CompositionLocalProvider(LocalKeyGapLight provides gapLightField) {
                    Box(Modifier.fillMaxWidth().height(56.dp)) {
                        KeyGapLightLayer(gapLightField, Modifier.matchParentSize())
                        Row(Modifier.fillMaxSize()) {
                            listOf("A", "あ", "123").forEach { label ->
                                KeyButton(label, {}, MaterialTheme.colorScheme.secondaryContainer,
                                    MaterialTheme.colorScheme.onSecondaryContainer, Modifier.weight(1f))
                            }
                            ActionKeyButton("删除", {}, MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    })
}

/** 候选出现动效（默认关）：开始打字、候选换一批时候选从下方滑上来淡入。所有布局和实体键盘候选条共用这一个开关。 */
@Composable
private fun CandidateMotionToggle() {
    val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(androidx.compose.ui.platform.LocalContext.current)
    var enabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.kingzcheung.xime.settings.KeyEffectPreferences.candidateMotionEnabled(prefs)) }
    Row(Modifier.settingsSearchAnchor("候选出现动效", bleed = 16.dp).fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = enabled, role = Role.Switch, onValueChange = {
            enabled = it
            com.kingzcheung.xime.settings.KeyEffectPreferences.setCandidateMotionEnabled(prefs, it)
        }),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("候选出现动效", style = MaterialTheme.typography.bodyLarge)
            Text("开始打字、候选换一批时，候选从下方滑上来淡入。关着时直接出现，不晃。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@Composable
private fun KeyVisualEffectToggle(title: String, description: String, enabled: Boolean, onChange: (Boolean) -> Unit,
    costItem: PerformanceCosts.Item) {
    Row(Modifier.settingsSearchAnchor(title, bleed = 16.dp).fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PerformanceCostNote(costItem)
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}

/** 键缝动效的细调项：样式、六根滑条、七个分项开关。改了立即生效，下面的预览行可以直接点着看。 */
@Composable
private fun KeyGapLightDetailSettings(
    config: com.kingzcheung.xime.settings.KeyGapLightConfig,
    onChange: (com.kingzcheung.xime.settings.KeyGapLightConfig) -> Unit,
) {
    val ranges = com.kingzcheung.xime.settings.KeyGapLightPreferences
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("样式", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
            HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp()
        } + 4.dp + 32.dp + 6.dp + 4.dp
        Row(Modifier.fillMaxWidth().height(maxOf(96.dp, rowHeight)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                com.kingzcheung.xime.settings.KeyGapLightStyle.TRACE to ("┼" to "沿键缝走"),
                com.kingzcheung.xime.settings.KeyGapLightStyle.FRAME to ("□" to "方框扩开"),
                com.kingzcheung.xime.settings.KeyGapLightStyle.DIAMOND to ("◇" to "菱形扩开"),
            ).forEach { (style, art) ->
                IllustratedChoiceCard(style.title, config.style == style, onClick = { onChange(config.copy(style = style)) },
                    modifier = Modifier.weight(1f), tag = "key-gap-light-style:${style.id}") {
                    val primary = MaterialTheme.colorScheme.primary
                    Text(art.first, fontSize = 20.sp, lineHeight = 24.sp, color = primary)
                    Spacer(Modifier.height(4.dp))
                    Text(art.second, fontSize = 12.sp, lineHeight = 16.sp, color = primary, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        KeyGapLightSlider("速度", "%.2f 倍".format(config.speed), config.speed, ranges.SPEED_RANGE, 5) {
            onChange(config.copy(speed = it))
        }
        KeyGapLightSlider("范围", "%.1f 个键".format(config.reach), config.reach, ranges.REACH_RANGE, 5) {
            onChange(config.copy(reach = it))
        }
        KeyGapLightSlider("线宽", "%.1f".format(config.widthDp), config.widthDp, ranges.WIDTH_RANGE, 5) {
            onChange(config.copy(widthDp = it))
        }
        KeyGapLightSlider("亮度", "${Math.round(config.brightness * 100)}%", config.brightness, ranges.BRIGHTNESS_RANGE, 6) {
            onChange(config.copy(brightness = it))
        }
        KeyGapLightSlider("拖尾", "${Math.round(config.tail * 100)}%", config.tail, ranges.TAIL_RANGE, 9) {
            onChange(config.copy(tail = it))
        }
        KeyGapLightSlider("层数", "${config.layers} 道", config.layers.toFloat(),
            ranges.LAYERS_RANGE.first.toFloat()..ranges.LAYERS_RANGE.last.toFloat(), ranges.LAYERS_RANGE.last - ranges.LAYERS_RANGE.first - 1) {
            onChange(config.copy(layers = Math.round(it)))
        }
        // 画多少跟这三根滑条走：调大了每帧要画的线段更多。
        Text("调大更耗电。", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        // 每一种单独记性能开销（用户 11-11「性能一定要分的细一点」）：觉得卡可以只关最费的那种。
        // 每种动效的代价项见 PerformanceCosts.Item.KEY_GAP_LIGHT_*。
        KeyGapLightEventToggle("打字", "按键时光线往四周走。", config.typing, PerformanceCosts.Item.KEY_GAP_LIGHT_TYPING) { onChange(config.copy(typing = it)) }
        KeyGapLightEventToggle("删除", "删除时光线往回收。", config.delete, PerformanceCosts.Item.KEY_GAP_LIGHT_DELETE) { onChange(config.copy(delete = it)) }
        KeyGapLightEventToggle("上屏和发送", "点空格、回车时的光效", config.commit, PerformanceCosts.Item.KEY_GAP_LIGHT_COMMIT) { onChange(config.copy(commit = it)) }
        KeyGapLightEventToggle("切换大小写", "切换大小写、中英、语言和符号页时整块键盘的光效", config.switch, PerformanceCosts.Item.KEY_GAP_LIGHT_SWITCH) { onChange(config.copy(switch = it)) }
        KeyGapLightEventToggle("长按进度", "按住时沿键边显示进度", config.hold, PerformanceCosts.Item.KEY_GAP_LIGHT_HOLD) { onChange(config.copy(hold = it)) }
        KeyGapLightEventToggle("空格移光标", "滑动空格移动光标时的光效", config.space, PerformanceCosts.Item.KEY_GAP_LIGHT_SPACE) { onChange(config.copy(space = it)) }
        KeyGapLightEventToggle("语音音量", "说话时键缝显示音量", config.voice, PerformanceCosts.Item.KEY_GAP_LIGHT_VOICE) { onChange(config.copy(voice = it)) }
    }
}

@Composable
private fun KeyGapLightSlider(title: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
    steps: Int, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(8.dp))
            Text(valueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

/** 整行开关：标题、一行说明、这一种的性能开销、右侧 Switch。 */
@Composable
private fun KeyGapLightEventToggle(title: String, description: String, checked: Boolean,
    costItem: com.kingzcheung.xime.settings.PerformanceCosts.Item, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PerformanceCostNote(costItem)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * 录屏时包含按键音：按键音的从属行，按键音关掉时一起隐藏；默认关。
 * 键名与 FeedbackManager.KEY_SOUND_CAPTURABLE 相同，FeedbackManager 监听这个键即时切换。
 */
@Composable
internal fun KeySoundCapturableSetting(embedded: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
    var capturable by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(prefs.getBoolean(
            com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_CAPTURABLE,
            com.kingzcheung.xime.service.FeedbackManager.DEFAULT_SOUND_CAPTURABLE))
    }
    val onChange: (Boolean) -> Unit = {
        capturable = it
        prefs.edit().putBoolean(com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_CAPTURABLE, it).apply()
    }
    Row(Modifier.settingsSearchAnchor("录屏时包含按键音").fillMaxWidth().toggleable(value = capturable, role = Role.Switch, onValueChange = onChange)
        .then(if (embedded) Modifier.padding(vertical = 4.dp) else Modifier.padding(16.dp)),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("录屏时包含按键音",
                style = if (embedded) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = if (embedded) FontWeight.Normal else FontWeight.Medium)
            Text("录屏时能录到按键音",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = capturable, onCheckedChange = null)
    }
}
/** 按键音色选择：Rain75 紫薇轴、经典音色或自定义导入音效。 */
@Composable
internal fun KeySoundStyleSetting(
    embedded: Boolean = false,
    onOpenSingleKeySound: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
    val key = com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE
    // 以前选过已删的「清脆」（crisp）按默认显示，和 FeedbackManager 的处理一致；订阅偏好变化，其他页面切换时同步刷新。
    var style by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(
            prefs.getString(key, null), hardware = false))
    }
    androidx.compose.runtime.DisposableEffect(prefs, key) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == key) {
                style = com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(
                    prefs.getString(key, null), hardware = false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    Column(
        modifier = Modifier
            .settingsSearchAnchor("按键音色")
            .then(if (embedded) Modifier else Modifier.padding(16.dp)),
    ) {
        Text(text = "按键音色", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(text = "换一种整体按键音色，或管理自定义音效方案包；单键独立音效仅在选中「自定义音效」时生效", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(8.dp))
        val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
            HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp() * 2
        } + 4.dp + 32.dp + 6.dp + 4.dp
        Row(modifier = Modifier.fillMaxWidth().height(maxOf(104.dp, rowHeight)),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("mahjong", "Rain75 紫薇轴", "▣" to "默认线性轴"),
                Triple("default", "经典音色", "♪" to "屏幕原音"),
                Triple(com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM, "自定义音效", "♫" to "音效方案包"),
            ).forEach { (value, label, art) ->
                IllustratedChoiceCard(label, style == value, onClick = {
                    style = value
                    prefs.edit().putString(key, value).apply()
                }, modifier = Modifier.weight(1f), tag = "key-sound-style:$value", titleMaxLines = 2) {
                    val primary = MaterialTheme.colorScheme.primary
                    Text(art.first, fontSize = 20.sp, lineHeight = 24.sp, color = primary)
                    Spacer(Modifier.height(4.dp))
                    Text(art.second, fontSize = 12.sp, lineHeight = 16.sp, color = primary, maxLines = 1)
                }
            }
        }
        if (style == com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM) {
            Spacer(modifier = Modifier.height(12.dp))
            CustomKeySoundSettingsPanel(onOpenSingleKeySound = onOpenSingleKeySound)
        }
    }
}

internal fun previewCustomSoundFile(context: android.content.Context, file: java.io.File?) {
    if (file == null || !file.exists()) {
        android.widget.Toast.makeText(context, "未找到可试听的音频文件", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    val vol = (com.kingzcheung.xime.settings.SettingsPreferences.getSoundVolume(context) / 100f).coerceIn(0.15f, 1f)
    runCatching {
        val mp = android.media.MediaPlayer()
        mp.setAudioAttributes(com.kingzcheung.xime.service.FeedbackManager.buildSoundAudioAttributes(capturable = false))
        mp.setDataSource(file.absolutePath)
        mp.setVolume(vol, vol)
        mp.setOnCompletionListener { runCatching { it.release() } }
        mp.setOnErrorListener { player, _, _ -> runCatching { player.release() }; true }
        mp.prepare()
        mp.start()
    }.onFailure {
        android.widget.Toast.makeText(context, "试听失败：${it.message ?: "音频无法解码"}", android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun CustomKeySoundSettingsPanel(
    onOpenSingleKeySound: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var rev by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val packs = androidx.compose.runtime.remember(rev) {
        com.kingzcheung.xime.settings.CustomKeySoundManager.listPacks(context)
    }
    val activePackId = androidx.compose.runtime.remember(rev) {
        com.kingzcheung.xime.settings.CustomKeySoundManager.activePackId(context)
    }
    val activePack = packs.firstOrNull { it.id == activePackId } ?: packs.firstOrNull()
    val slots = activePack?.slots.orEmpty()
    val keySounds = activePack?.keySounds.orEmpty()
    val standardInfo = slots[com.kingzcheung.xime.settings.CustomKeySoundSlot.STANDARD]
    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showSaveDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var saveAsClone by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    var renamingPack by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<com.kingzcheung.xime.settings.CustomKeySoundPack?>(null)
    }
    var deletingPack by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<com.kingzcheung.xime.settings.CustomKeySoundPack?>(null)
    }
    var packNameInput by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }

    val defaultAudioLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val res = runCatching {
                com.kingzcheung.xime.settings.CustomKeySoundManager.importFromUri(
                    context,
                    com.kingzcheung.xime.settings.CustomKeySoundSlot.STANDARD,
                    uri,
                )
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                busy = false
                res.onSuccess { info ->
                    rev++
                    android.widget.Toast.makeText(
                        context,
                        "已导入默认通用按键音：${info.displayName}",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(
                        context,
                        err.message ?: "导入音频失败",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val zipPackLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val res = runCatching {
                com.kingzcheung.xime.settings.CustomKeySoundManager.importPackZipFromUri(context, uri)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                busy = false
                res.onSuccess { pack ->
                    rev++
                    val parts = buildList {
                        if (pack.importedSlots.isNotEmpty()) {
                            add(pack.importedSlots.joinToString("、") { it.label })
                        }
                        if (pack.importedKeyCount > 0) {
                            add("${pack.importedKeyCount} 个单键音效")
                        }
                    }.joinToString("，")
                    val warn = if (pack.skippedReasons.isNotEmpty()) "（另有 ${pack.skippedReasons.size} 项音频缺失或校验未通过已跳过）" else ""
                    val title = pack.packName.ifBlank { "音效包" }
                    android.widget.Toast.makeText(
                        context,
                        "已保存并启用「$title」：$parts$warn",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(
                        context,
                        err.message ?: "导入音效包失败",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val zipExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val res = runCatching {
                com.kingzcheung.xime.settings.CustomKeySoundManager.exportActivePackZipToUri(context, uri)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                busy = false
                res.onSuccess { count ->
                    android.widget.Toast.makeText(
                        context,
                        "已导出当前音效方案（共 $count 项配置）",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(
                        context,
                        err.message ?: "导出音效包失败",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    if (showSaveDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(if (saveAsClone) "另存为新音效方案" else "新建空白音效方案") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = packNameInput,
                    onValueChange = { packNameInput = it.take(32) },
                    singleLine = true,
                    label = { Text("方案名称") },
                    placeholder = { Text("例如：青轴 / 麻将音 / 轻柔") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val name = packNameInput.trim().ifBlank { "自定义音效" }
                        val saved = if (saveAsClone) {
                            com.kingzcheung.xime.settings.CustomKeySoundManager.saveActiveAsNewPack(context, name)
                        } else {
                            com.kingzcheung.xime.settings.CustomKeySoundManager.createPack(context, name, activate = true)
                        }
                        showSaveDialog = false
                        rev++
                        android.widget.Toast.makeText(context, "已保存并切换至「${saved.name}」", android.widget.Toast.LENGTH_SHORT).show()
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showSaveDialog = false }) { Text("取消") }
            },
        )
    }

    val targetRename = renamingPack
    if (targetRename != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renamingPack = null },
            title = { Text("重命名音效方案") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = packNameInput,
                    onValueChange = { packNameInput = it.take(32) },
                    singleLine = true,
                    label = { Text("新名称") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val next = packNameInput.trim()
                        if (next.isNotEmpty()) {
                            com.kingzcheung.xime.settings.CustomKeySoundManager.renamePack(context, targetRename.id, next)
                            rev++
                        }
                        renamingPack = null
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { renamingPack = null }) { Text("取消") }
            },
        )
    }

    val targetDelete = deletingPack
    if (targetDelete != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingPack = null },
            title = { Text("删除音效方案") },
            text = { Text("确定删除「${targetDelete.name}」及其音频文件吗？此操作不可撤销。") },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        com.kingzcheung.xime.settings.CustomKeySoundManager.deletePack(context, targetDelete.id)
                        deletingPack = null
                        rev++
                        android.widget.Toast.makeText(context, "已删除「${targetDelete.name}」", android.widget.Toast.LENGTH_SHORT).show()
                    },
                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deletingPack = null }) { Text("取消") }
            },
        )
    }

    androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onOpenSingleKeySound != null) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "单键独立音效已迁移至「按键」标签页",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "在这里负责整套音效方案的导入导出、新建切换与默认通用音设置；如需给任意单个按键（字母、空格、回车、删除、符号等）单独配音或用格式刷批量复制，请前往「按键 -> 选中按键 -> 单键音效」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        androidx.compose.material3.OutlinedButton(
                            onClick = onOpenSingleKeySound,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("前往设置单键音效", fontSize = 12.sp)
                        }
                    }
                }
            }

            Text(
                text = "自定义音效包与格式规范",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = com.kingzcheung.xime.settings.CustomKeySoundManager.FORMAT_REQUIREMENT_TEXT,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                androidx.compose.material3.OutlinedButton(
                    enabled = !busy,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    onClick = {
                        zipPackLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
                    },
                ) {
                    Text("导入音效包 (.zip)", fontSize = 12.sp)
                }
                androidx.compose.material3.OutlinedButton(
                    enabled = !busy && activePack != null && activePack.totalConfiguredCount > 0,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    onClick = {
                        val safeName = (activePack?.name ?: "自定义音效").replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        zipExportLauncher.launch("${safeName}.zip")
                    },
                ) {
                    Text("导出音效包 (.zip)", fontSize = 12.sp)
                }
                androidx.compose.material3.OutlinedButton(
                    enabled = !busy,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    onClick = {
                        saveAsClone = activePack != null && activePack.totalConfiguredCount > 0
                        packNameInput = if (saveAsClone && activePack != null) "${activePack.name} 副本" else "新音效方案"
                        showSaveDialog = true
                    },
                ) {
                    Text(if (activePack != null && activePack.totalConfiguredCount > 0) "另存为方案" else "新建方案", fontSize = 12.sp)
                }
            }

            if (packs.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "已保存的音效方案（${packs.size}）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (pack in packs) {
                        val selected = pack.id == activePack?.id
                        val summaryParts = buildList {
                            if (pack.slots.isNotEmpty()) {
                                add("全局 ${pack.slots.size} 项")
                            }
                            if (pack.keySounds.isNotEmpty()) {
                                add("单键 ${pack.keySounds.size} 键")
                            }
                        }
                        val slotSummary = if (summaryParts.isEmpty()) "未配置音频" else summaryParts.joinToString(" / ")
                        androidx.compose.material3.Surface(
                            onClick = {
                                if (com.kingzcheung.xime.settings.CustomKeySoundManager.selectPack(context, pack.id)) {
                                    rev++
                                }
                            },
                            enabled = !busy && !selected,
                            modifier = Modifier.fillMaxWidth(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surface,
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            ),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                    Text(
                                        text = if (selected) "${pack.name}（使用中）" else pack.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = slotSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.TextButton(
                                        enabled = !busy,
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        onClick = {
                                            packNameInput = pack.name
                                            renamingPack = pack
                                        },
                                    ) { Text("改名", fontSize = 12.sp) }
                                    androidx.compose.material3.TextButton(
                                        enabled = !busy,
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        onClick = { deletingPack = pack },
                                    ) { Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (activePack != null) "当前方案默认音：${activePack.name}" else "默认通用按键音",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (activePack != null && activePack.totalConfiguredCount > 0) {
                    androidx.compose.material3.TextButton(
                        enabled = !busy,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        onClick = {
                            com.kingzcheung.xime.settings.CustomKeySoundManager.clearActivePackSlots(context)
                            rev++
                            android.widget.Toast.makeText(context, "已清空当前方案全部音效（未配置时回退内置音色）", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Text("清空当前方案", fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = com.kingzcheung.xime.settings.CustomKeySoundSlot.STANDARD.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    val detail = if (standardInfo != null) {
                        val kb = ((standardInfo.sizeBytes + 1023L) / 1024L).coerceAtLeast(1L)
                        val dur = standardInfo.durationMs?.let { " / ${it}ms" }.orEmpty()
                        "${standardInfo.displayName} (${kb}KB$dur)"
                    } else {
                        "剪贴板、工具栏、候选栏及未单独设置按键的默认兜底音色（剪贴板上屏优先跟随回车键单键音效）"
                    }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (standardInfo != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (standardInfo != null) {
                        androidx.compose.material3.TextButton(
                            enabled = !busy,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            onClick = {
                                previewCustomSoundFile(
                                    context,
                                    com.kingzcheung.xime.settings.CustomKeySoundManager.resolveSlotFile(
                                        context,
                                        com.kingzcheung.xime.settings.CustomKeySoundSlot.STANDARD,
                                    ),
                                )
                            },
                        ) { Text("试听", fontSize = 12.sp) }
                        androidx.compose.material3.TextButton(
                            enabled = !busy,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            onClick = {
                                com.kingzcheung.xime.settings.CustomKeySoundManager.clearSlot(
                                    context,
                                    com.kingzcheung.xime.settings.CustomKeySoundSlot.STANDARD,
                                )
                                rev++
                            },
                        ) { Text("清除", fontSize = 12.sp) }
                    }
                    androidx.compose.material3.OutlinedButton(
                        enabled = !busy,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        onClick = {
                            defaultAudioLauncher.launch(com.kingzcheung.xime.settings.CustomKeySoundManager.SUPPORTED_MIME_TYPES)
                        },
                    ) { Text(if (standardInfo != null) "更换" else "选择", fontSize = 12.sp) }
                }
            }
            if (keySounds.isNotEmpty()) {
                Text(
                    text = "当前方案已配置 ${keySounds.size} 个单键独立音效，导出 ZIP 时将一并打包。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
