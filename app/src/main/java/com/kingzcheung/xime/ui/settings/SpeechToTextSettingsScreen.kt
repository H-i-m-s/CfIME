package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material.icons.twotone.RecordVoiceOver
import androidx.compose.material.icons.twotone.CloudQueue
import androidx.compose.material.icons.twotone.Computer
import androidx.compose.material.icons.twotone.Memory
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.automirrored.twotone.VolumeOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import com.kingzcheung.xime.speech.VoiceOtherAudio
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.PluginIcon
import com.kingzcheung.xime.plugin.core.model.PluginCategory
import com.kingzcheung.xime.plugin.core.api.AsrPlugin
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.speech.AsrBackendFactory
import com.kingzcheung.xime.speech.SpeechRoute
import com.kingzcheung.xime.speech.SpeechRouteResolver
import com.kingzcheung.xime.speech.TranscribeRouteMode
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 「屏蔽外放音」一行：右边写当前选的，点开单选框（样式同首页「界面语言」）。 */
@Composable
private fun VoiceOtherAudioItem() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(SettingsPreferences.getSttOtherAudio(context)) }
    var picking by remember { mutableStateOf(false) }
    SettingsItem(icon = Icons.AutoMirrored.TwoTone.VolumeOff, title = "屏蔽外放音",
        subtitle = "说话时压低或暂停正在放的音乐、视频", status = current.label, onClick = { picking = true })
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text("屏蔽外放音") },
        text = {
            Column {
                VoiceOtherAudio.entries.forEach { mode ->
                    val choose = {
                        picking = false
                        if (mode != current) { current = mode; SettingsPreferences.setSttOtherAudio(context, mode) }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = choose)
                        .testTag("voice-other-audio:${mode.id}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == current, onClick = choose)
                        Spacer(Modifier.width(8.dp))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (mode == current) FontWeight.Medium else FontWeight.Normal)
                    }
                }
                // 用户 11-12 转来：抖音暂停后不会接着放。接着放要播放的应用自己做，输入法替不了。
                Text("暂停播放：有的应用说完后不会接着放，这时选「压低音量」。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text("关闭") } },
    )
}

private data class VoiceModelIdleOption(
    val id: String,
    val label: String,
    val description: String,
    val refinerMinutes: Int,
    val engineMinutes: Int,
)

private val voiceModelIdleOptions = listOf(
    VoiceModelIdleOption("1m", "闲置 1 分钟后释放", "最省内存，下次说话需重新加载模型", 1, 1),
    VoiceModelIdleOption("10m", "闲置 10 分钟后释放", "短时间连续用秒开，久不用自动省内存", 5, 10),
    VoiceModelIdleOption("30m", "闲置 30 分钟后释放", "半小时内秒开，适合经常语音输入", 5, 30),
    VoiceModelIdleOption("keep", "常驻内存不释放", "随时秒开不等待，会常驻占用约 200~300 MB 内存", 0, 0),
)

private fun voiceModelIdleLabel(engineMinutes: Int): String = when {
    engineMinutes <= 0 -> "常驻不释放"
    engineMinutes == 1 -> "1 分钟后释放"
    engineMinutes == 10 -> "10 分钟后释放"
    engineMinutes == 30 -> "30 分钟后释放"
    else -> "${engineMinutes} 分钟后释放"
}

/** 「本地模型释放时机」一行：直白说明多久后自动释放内存，不再用模糊的高中低配。 */
@Composable
private fun VoiceModelIdleReleaseItem() {
    val context = LocalContext.current
    var engineMinutes by remember { mutableStateOf(SettingsPreferences.getSttEngineIdleMinutes(context)) }
    var picking by remember { mutableStateOf(false) }
    SettingsItem(
        icon = Icons.TwoTone.Memory,
        title = "本地模型空闲释放",
        subtitle = "不用语音时自动卸载模型以释放内存，需要时按需加载",
        status = voiceModelIdleLabel(engineMinutes),
        onClick = { picking = true },
    )
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text("本地模型空闲释放") },
        text = {
            Column {
                voiceModelIdleOptions.forEach { opt ->
                    val selected = engineMinutes == opt.engineMinutes
                    val choose = {
                        picking = false
                        engineMinutes = opt.engineMinutes
                        SettingsPreferences.setSttIdleLadder(context, opt.refinerMinutes, opt.engineMinutes)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(onClick = choose)
                            .testTag("voice-idle-release:${opt.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = choose)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(
                                opt.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            )
                            Text(
                                opt.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text("关闭") } },
    )
}

@Composable
private fun SpeechModeOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "已选中",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class TranscribeRouteOption(
    val mode: TranscribeRouteMode,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
)

private val transcribeRouteOptions = listOf(
    TranscribeRouteOption(
        mode = TranscribeRouteMode.FOLLOW,
        icon = Icons.TwoTone.GraphicEq,
        title = "跟随语音输入设置",
        subtitle = "默认。键盘语音选本机就用本机，选在线就云端优先、失败回退本机",
    ),
    TranscribeRouteOption(
        mode = TranscribeRouteMode.LOCAL,
        icon = Icons.TwoTone.Memory,
        title = "只用本机",
        subtitle = "录音只用已下载的本地模型，音频不上传",
    ),
    TranscribeRouteOption(
        mode = TranscribeRouteMode.CLOUD,
        icon = Icons.TwoTone.CloudQueue,
        title = "只用云端",
        subtitle = "录音上传到所选的在线语音或语音插件，失败不自动改用本机",
    ),
)

@Composable
private fun TranscribeProviderRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 录音转文字识别方式：与键盘听写共用 [SpeechRouteResolver] 的路线判定。 */
@Composable
private fun TranscribeRouteSettingsSection() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(SettingsPreferences.getTranscribeRouteMode(context)) }
    var cloudProviderId by remember { mutableStateOf(SettingsPreferences.getTranscribeCloudProviderId(context)) }
    var cloudRefine by remember { mutableStateOf(SettingsPreferences.isTranscribeCloudRefine(context)) }
    val providers = SpeechRouteResolver.onlineProviders(context)
    val resolved = SpeechRouteResolver.resolveTranscribe(context, mode, cloudProviderId)
    val statusText = when (val route = resolved.route) {
        is SpeechRoute.Local -> "当前生效：本机模型"
        is SpeechRoute.Online -> "当前生效：云端 · ${route.label}"
        null -> "当前不可用：${resolved.unavailableReason.orEmpty()}"
    }
    val selectedOnlineId = SettingsPreferences.getSttOnlinePluginId(context)
    val inheritedProvider = providers.firstOrNull { it.id == selectedOnlineId }
        ?: providers.firstOrNull { !it.builtIn }
    val inheritedSubtitle = inheritedProvider?.let {
        "当前继承：${it.label}" + if (it.configured) "" else "（未配置）"
    } ?: "当前继承：在线语音还没选好"

    SettingsSection(title = "录音转文字识别方式", searchKey = "录音转文字识别方式") {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            transcribeRouteOptions.forEach { option ->
                SpeechModeOptionCard(
                    icon = option.icon,
                    title = option.title,
                    subtitle = option.subtitle,
                    selected = mode == option.mode,
                    tag = "transcribe-route-${option.mode.id}",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        mode = option.mode
                        SettingsPreferences.setTranscribeRouteMode(context, option.mode)
                    },
                )
            }
            if (mode == TranscribeRouteMode.CLOUD) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "云端识别供应商",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TranscribeProviderRow(
                        label = "与语音输入相同",
                        subtitle = inheritedSubtitle,
                        selected = cloudProviderId.isEmpty(),
                        tag = "transcribe-cloud-provider:inherit",
                        onClick = {
                            cloudProviderId = ""
                            SettingsPreferences.setTranscribeCloudProviderId(context, "")
                        },
                    )
                    providers.forEach { provider ->
                        TranscribeProviderRow(
                            label = provider.label,
                            subtitle = buildString {
                                append(if (provider.builtIn) "内置在线语音" else "语音插件")
                                if (!provider.configured) append(" · 未配置")
                            },
                            selected = cloudProviderId == provider.id,
                            tag = "transcribe-cloud-provider:${provider.id}",
                            onClick = {
                                cloudProviderId = provider.id
                                SettingsPreferences.setTranscribeCloudProviderId(context, provider.id)
                            },
                        )
                    }
                }
            }
            if (mode != TranscribeRouteMode.LOCAL) {
                Column(Modifier.fillMaxWidth().testTag("transcribe-cloud-refine")) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "云端初稿再用本机精修",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = cloudRefine,
                            onCheckedChange = {
                                cloudRefine = it
                                SettingsPreferences.setTranscribeCloudRefine(context, it)
                            },
                        )
                    }
                    Text(
                        text = "已下载 Qwen3-ASR 0.6B 时，云端识别完再用本机大模型改一遍错字；关闭则只用云端结果",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (resolved.route == null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("transcribe-route-status"),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechToTextSettingsContent(
    onBack: () -> Unit,
    onNavigateToPluginSettings: (String) -> Unit = {},
    onNavigateToSetupGuide: () -> Unit = {},
) {
    val context = LocalContext.current
    val onlineApi = com.kingzcheung.xime.speech.OnlineSpeechApi
    // 1.15.40～1.15.50 在线语音插件的设置搬进内置接口；只搬一次，先于下面读线路与配置。
    remember { onlineApi.migrateFromPlugin(context) }
    // 识别方式上下两处与在线文本校正共用：当前是否走本地识别（与设置里的 stt_use_local 同步）。
    var useLocalSpeech by remember { mutableStateOf(SettingsPreferences.isSttUseLocal(context)) }
    // 在线语音线路与插件实例的共享刷新计数：页面恢复、切换线路、改密钥、启用插件后重读。
    var speechRouteTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        speechRouteTick++
        useLocalSpeech = SettingsPreferences.isSttUseLocal(context)
    }
    // 自己装的语音插件（市场以外导入的也算）走哪一路：11-03 在线语音改回内置（1.15.51）时选插件的那几行跟着删了，
    // 装了语音插件也选不上（11-24 群友「插件的语音接口被封死了」），这里补回选择。
    // 清单按「装了哪些」取，不再按「启用了哪些」取：市场装完默认不启用的插件以前在这页根本不出现，
    // 用户装了豆包语音还是看不到（11-24）。实例另取一份，有实例才算这一路现在真能用。
    val loadedAsr = remember(speechRouteTick) { ExtensionManager.getLoadedAsrPlugins() }
    val asrRoutes = remember(speechRouteTick) {
        ExtensionManager.getPluginsByCategory(PluginCategory.ASR).map { info ->
            AsrRouteRow(id = info.id, name = info.name,
                enabled = SettingsPreferences.isPluginEnabled(context, info.id),
                plugin = loadedAsr[info.id])
        }
    }
    // 当前选中的在线语音线路：偏好里选的是已装语音插件就用它，否则退回内置接口。
    var onlineRouteId by remember(speechRouteTick) {
        mutableStateOf(SettingsPreferences.getSttOnlinePluginId(context)
            .takeIf { id -> asrRoutes.any { it.id == id } } ?: onlineApi.BUILTIN_ID)
    }
    val onlineRoutePlugin = asrRoutes.firstOrNull { it.id == onlineRouteId }
    val onlineRouteReady = onlineRoutePlugin?.isReady() ?: onlineApi.isConfigured(context)
    val onlineProviderLabel = onlineRoutePlugin?.name ?: onlineApi.config(context).let { config ->
        onlineApi.presets.firstOrNull { it.url == config.baseUrl }?.name ?: "自定义接口"
    }

    var saveTuningAudio by remember {
        mutableStateOf(SettingsPreferences.isSttDebugRecord(context))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("语音转文本", style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .settingsVerticalScroll()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // 语音总开关放在页内最上面（以前挂在首页那一行上，进来反而找不到）。
            var sttEnabled by remember { mutableStateOf(SettingsPreferences.isSttEnabled(context)) }
            SettingsSection(title = "语音输入") {
                SettingsToggleItem(icon = Icons.TwoTone.GraphicEq, title = "语音转文本",
                    subtitle = if (sttEnabled) "点工具栏麦克风说话，转成文字"
                        else "关着时不显示麦克风，也不下载语音模型",
                    subtitleJumps = listOf("按键与手势 › 长按空格"),
                    checked = sttEnabled, onCheckedChange = { sttEnabled = it; SettingsPreferences.setSttEnabled(context, it) })
                // 连续语音：别人提的需求，默认关（VoicePillResume）。只在语音打开时生效，关着语音就不显示。
                // 原名「开车连续语音」：开车只是用户举的例子（11-12），改叫连续语音、换掉汽车图标；设置键名不变。
                if (sttEnabled) {
                    // 屏蔽外放音：用户 11-04 要的，选项照他的截图，默认不屏蔽（VoiceAudioFocus）。
                    VoiceOtherAudioItem()
                    var pillResume by remember { mutableStateOf(SettingsPreferences.isSttPillResume(context)) }
                    SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver, title = "连续语音",
                        subtitle = "发完消息后在同一个输入框里接着听",
                        checked = pillResume, onCheckedChange = { pillResume = it; SettingsPreferences.setSttPillResume(context, it) })
                    // 不限时长/锁屏后台续听：只在连续语音开着时生效（VoicePillResume 同样要求语音、连续语音、本开关三者都开）。
                    if (pillResume) {
                        var pillResumeUnlimited by remember { mutableStateOf(SettingsPreferences.isSttPillResumeUnlimited(context)) }
                        SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver, title = "锁屏与长时间后保持连续语音",
                            subtitle = "不限制 10 分钟与同一应用，锁屏解锁或后台重启后唤起键盘即自动续听，直到手动点停麦（密码框与通话中仍保护不开麦）",
                            checked = pillResumeUnlimited,
                            onCheckedChange = { pillResumeUnlimited = it; SettingsPreferences.setSttPillResumeUnlimited(context, it) })
                    }
                    // #309：骑车等手不方便时戴蓝牙耳机说话。默认关，用手机麦克风。
                    var bluetoothMic by remember { mutableStateOf(SettingsPreferences.isSttBluetoothMic(context)) }
                    SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver, title = "用蓝牙耳机的麦克风",
                        subtitle = "连着蓝牙耳机时用耳机收音；说话时耳机里的音乐会暂时变成通话音质",
                        checked = bluetoothMic, onCheckedChange = { bluetoothMic = it; SettingsPreferences.setSttBluetoothMic(context, it) })
                    // 隔空输入（用户 11-02 要的，参照微信）：默认关；走剪贴板同步已配对的电脑。
                    var remoteTyping by remember { mutableStateOf(SettingsPreferences.isSttRemoteTyping(context)) }
                    val computers = com.kingzcheung.xime.clipboard.sync.WindowsDevices.saved.value
                    SettingsToggleItem(icon = Icons.TwoTone.Computer, title = "隔空输入",
                        subtitle = if (computers.isEmpty()) "说的话发到电脑上，需先在「剪贴板同步」连上电脑"
                            else "说的话发到电脑上，不在手机上屏",
                        checked = remoteTyping, onCheckedChange = { remoteTyping = it; SettingsPreferences.setSttRemoteTyping(context, it) })
                }
            }

            // 识别方式（Cj SpeechToTextSettingsScreen 434–511 的两张模式卡，按 Cf 现有偏好与在线接口状态接线）：
            // 本地离线 = useLocalSpeech；在线优先需当前选中的在线线路已就绪，未就绪时只提示不切换，避免误把语音发去空接口。
            var needOnlineKeyHint by remember { mutableStateOf(false) }
            val onlineCardSubtitle = when {
                onlineRouteReady -> "$onlineProviderLabel，失败回退本地"
                onlineRoutePlugin != null -> "$onlineProviderLabel 未就绪，去插件页配置"
                else -> "需先填写 API 密钥"
            }
            val onlineUnreadyHint = if (onlineRoutePlugin != null)
                "请先到「扩展 › 插件」里给「$onlineProviderLabel」填好接口并启用，完成后自动切到「在线优先」。"
            else "请先在下方填写 API 密钥，填好后自动切到「在线优先」。"
            SettingsSection(title = "识别方式", searchKey = "识别方式") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (OfflineAsrSettings.isSupported()) {
                            SpeechModeOptionCard(
                                icon = Icons.TwoTone.Memory,
                                title = "本地离线",
                                subtitle = "本机模型直接识别，无需联网",
                                selected = useLocalSpeech,
                                tag = "speech-mode-offline",
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = {
                                    needOnlineKeyHint = false
                                    SettingsPreferences.setSttUseLocal(context, true)
                                    useLocalSpeech = true
                                },
                            )
                        }
                        SpeechModeOptionCard(
                            icon = Icons.TwoTone.CloudQueue,
                            title = "在线优先",
                            subtitle = onlineCardSubtitle,
                            selected = !useLocalSpeech,
                            tag = "speech-mode-online",
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = {
                                if (onlineRouteReady) {
                                    needOnlineKeyHint = false
                                    SettingsPreferences.setSttOnlinePluginId(context, onlineRouteId)
                                    SettingsPreferences.setSttUseLocal(context, false)
                                    useLocalSpeech = false
                                } else {
                                    needOnlineKeyHint = true
                                }
                            },
                        )
                    }
                    if (needOnlineKeyHint && !onlineRouteReady) {
                        Text(
                            text = onlineUnreadyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            TranscribeRouteSettingsSection()
            TranscribeSettingsEntry()
            // 模型名（Paraformer、SenseVoice…）多数人看不懂：先给一个按手机和用法自动选好的入口。
            SettingsSection(title = "不知道怎么选") {
                SettingsItem(icon = Icons.TwoTone.Tune, title = "按设备推荐配置",
                    subtitle = "回答几个问题，选好语音模型",
                    onClick = onNavigateToSetupGuide, showArrow = true)
            }

            SettingsSection(title = "语音标点") { SpeechPunctuationSettings() }

            SettingsSection(title = "数字") { SpeechNumberSettings() }

            SettingsSection(title = "纠错") { SpeechCorrectionSettings() }

            val scope = rememberCoroutineScope()

            if (OfflineAsrSettings.isSupported()) {
                // 不再有「使用本地模型」开关：一律先用本地模型；在线接口测试通过后才可选「优先使用在线接口」。
                run {
                    // 「本地识别」一组公开版里只剩一句「常驻、释放在性能与省电里设置」的提示，什么也改不了，排版还上松下紧
                    // （用户 11-12「不明所以」）：去掉。常驻与释放照旧只在「性能与省电」设置，那页搜「语音」能找到。
                    // 调优录音是开发者工具：只在自用测试包和调试包里显示，这组也只在那时出现。
                    if (com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG) SettingsSection(title = "本地识别") {
                        Column(Modifier.settingsSearchAnchor("保存语音调优录音").fillMaxWidth().padding(16.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "保存语音调优录音",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = saveTuningAudio,
                                    onCheckedChange = {
                                        saveTuningAudio = it
                                        SettingsPreferences.setSttDebugRecord(context, it)
                                    },
                                )
                            }
                            Text(
                                text = "录音只存在本机，用来改进断句和模型；最多留 300 段或 500 MB，不会上传。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 本地模型下载与管理
                    OfflineAsrSettings.ModelSection()
                    SettingsSection(title = "本地模型内存管理") { VoiceModelIdleReleaseItem() }
                }
            }

            if (com.kingzcheung.xime.speech.VoiceTextCorrectionApi.isSupported()) {
                OnlineTextCorrectionSection(useLocal = useLocalSpeech)
                OnlineSpeechApiSection(
                    routes = asrRoutes,
                    route = onlineRouteId,
                    onRouteSelected = { id ->
                        SettingsPreferences.setSttOnlinePluginId(context, id)
                        onlineRouteId = id
                    },
                    useLocal = useLocalSpeech,
                    onUseLocalChanged = { useLocalSpeech = it },
                    tick = speechRouteTick,
                    onRoutesChanged = { speechRouteTick++ },
                )
            }

            FloatingVoicePadSettingsSection()

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** 语音页里的一行可选在线语音插件：插件本身的信息，加上它已加载的实例（没起来时为 null）。 */
internal data class AsrRouteRow(val id: String, val name: String, val enabled: Boolean, val plugin: AsrPlugin?)

/** 插件这一路此刻能不能用：已启用、有实例，且实例自己说配置好了。 */
private fun AsrRouteRow.isReady(): Boolean =
    enabled && plugin?.let { p -> runCatching { p.isConfigured() }.getOrDefault(false) } == true

private fun formatCorrectionTimeout(ms: Int): String = when (ms) {
    1000 -> "1 秒"
    else -> "$ms 毫秒"
}

/**
 * 混合语音「本地识别 + 在线文本校正」（#919）：
 * 与 [OnlineSpeechApiSection] 的音频识别地址、密钥、模型完全独立，不上传任何原始录音；
 * 密钥单独保存在 `voice_text_correction`，不进备份，离线版不显示。
 */
@Composable
internal fun OnlineTextCorrectionSection(
    useLocal: Boolean = SettingsPreferences.isSttUseLocal(LocalContext.current),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = com.kingzcheung.xime.speech.VoiceTextCorrectionApi
    val saved = remember { api.config(context) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var apiKey by remember { mutableStateOf(saved.apiKey) }
    var model by remember { mutableStateOf(saved.model) }
    var enabled by remember { mutableStateOf(SettingsPreferences.isSttOnlineCorrection(context)) }
    var timeoutMs by remember { mutableStateOf(SettingsPreferences.getSttOnlineCorrectionTimeoutMs(context)) }
    var expanded by remember {
        mutableStateOf(api.presets.none { it.url == saved.baseUrl && it.model == saved.model })
    }
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(api.presets.none { it.url == saved.baseUrl }) }
    var status by remember { mutableStateOf(api.status(context)) }
    var testing by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(api.isConfigured(context)) }
    var providerLabel by remember { mutableStateOf(api.providerLabel(context)) }

    fun save() {
        api.save(context, com.kingzcheung.xime.speech.VoiceTextCorrectionApi.Config(baseUrl, apiKey, model))
        status = api.status(context)
        configured = api.isConfigured(context)
        providerLabel = api.providerLabel(context)
        if (!configured && enabled) {
            enabled = false
            SettingsPreferences.setSttOnlineCorrection(context, false)
        }
    }

    val lockReason = when {
        !useLocal -> "已被『优先使用在线语音』锁定：仅在本地识别启用时生效"
        !configured -> "请先在下方填写 API 密钥"
        else -> null
    }

    SettingsSection(title = "在线文本校正") {
        SettingsToggleItem(
            icon = Icons.TwoTone.Tune,
            title = "本地识别后在线校正",
            subtitle = "本地边说边出字，松手后将识别文字发给在线模型校正同音字（服务商：$providerLabel）；不上传录音，无痕模式、密码框及超时自动用本地结果",
            checked = enabled && useLocal && configured,
            lockMessage = lockReason,
            onCheckedChange = { next ->
                if (configured && useLocal) {
                    enabled = next
                    SettingsPreferences.setSttOnlineCorrection(context, next)
                }
            },
        )
        SettingsChoiceRow(
            title = "校正等待上限",
            detail = "超过 ${formatCorrectionTimeout(timeoutMs)} 仍未返回时立即上屏本地结果，不阻塞打字",
        ) {
            SettingsSegmented(
                options = api.TIMEOUT_OPTIONS_MS,
                selected = timeoutMs,
                label = ::formatCorrectionTimeout,
                tag = "speech-correction-timeout",
                enabled = useLocal,
                onSelect = { next ->
                    timeoutMs = next
                    SettingsPreferences.setSttOnlineCorrectionTimeoutMs(context, next)
                },
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box {
                androidx.compose.material3.OutlinedButton(
                    onClick = { menu = true },
                    enabled = !testing,
                    modifier = Modifier.testTag("speech-correction-preset"),
                ) {
                    Text(
                        if (custom) "自定义接口"
                        else api.presets.firstOrNull { it.url == baseUrl }?.name ?: "自定义接口"
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                ) {
                    api.presets.forEach { preset ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(preset.name) },
                            onClick = {
                                if (baseUrl != preset.url) apiKey = ""
                                baseUrl = preset.url
                                model = preset.model
                                custom = false
                                expanded = false
                                menu = false
                                save()
                            },
                        )
                    }
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("自定义接口") },
                        onClick = {
                            custom = true
                            expanded = true
                            menu = false
                        },
                    )
                }
            }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起校正接口配置" else "修改校正接口配置")
            }
            if (expanded) {
                androidx.compose.material3.OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; save() },
                    label = { Text("接口地址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speech-correction-api-url"),
                )
            }
            androidx.compose.material3.OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; save() },
                label = { Text("API 密钥") },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("speech-correction-api-key"),
            )
            if (expanded) {
                androidx.compose.material3.OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; save() },
                    label = { Text("校正模型") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speech-correction-api-model"),
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "状态：$status",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.startsWith("可用")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testTag("speech-correction-api-status"),
                )
                androidx.compose.material3.OutlinedButton(
                    enabled = !testing && configured,
                    onClick = {
                        save()
                        testing = true
                        status = "测试中…"
                        scope.launch {
                            status = withContext(Dispatchers.IO) { api.test(context) }
                            testing = false
                        }
                    },
                    modifier = Modifier.testTag("speech-correction-api-test"),
                ) {
                    Text("检测连接")
                }
            }
            Text(
                "密钥仅保存在本机，不随备份导出。仅发送当次识别文本与语种，不上传原始音频、输入框上下文或剪贴板；第三方接口的数据留存受所选服务商约束。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 内置在线语音：接口地址、密钥、模型直接填在这里，一个测试按钮和接口状态，不用装插件。
 * 密钥只存本机、不进备份。打开「优先使用在线语音」后说话先走在线，失败或没网时这段改用本地模型。
 *
 * 当前线路、本地/在线偏好、待选路线清单由 [SpeechToTextSettingsContent] 统一持有并传入，
 * 上方「识别方式」卡与这里的开关、行共用同一份状态。
 */
@Composable
internal fun OnlineSpeechApiSection(
    routes: List<AsrRouteRow> = emptyList(),
    route: String = com.kingzcheung.xime.speech.OnlineSpeechApi.BUILTIN_ID,
    onRouteSelected: (String) -> Unit = {},
    useLocal: Boolean = SettingsPreferences.isSttUseLocal(LocalContext.current),
    onUseLocalChanged: (Boolean) -> Unit = {},
    tick: Int = 0,
    onRoutesChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = com.kingzcheung.xime.speech.OnlineSpeechApi
    val saved = remember { api.config(context) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var apiKey by remember { mutableStateOf(saved.apiKey) }
    var model by remember { mutableStateOf(saved.model) }
    var appId by remember { mutableStateOf(saved.appId) }
    var bodyTemplate by remember { mutableStateOf(saved.bodyTemplate) }
    var textPath by remember { mutableStateOf(saved.textPath) }
    var enableDdc by remember { mutableStateOf(saved.enableDdc) }
    var useHotwords by remember { mutableStateOf(saved.useHotwords) }
    var useDialogContext by remember { mutableStateOf(saved.useDialogContext) }
    var expanded by remember { mutableStateOf(saved.bodyTemplate.isNotBlank() || api.presets.none { it.url == saved.baseUrl && it.model == saved.model }) }
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(api.presets.none { it.url == saved.baseUrl }) }
    var status by remember { mutableStateOf(api.status(context)) }
    var testing by remember { mutableStateOf(false) }
    var configured by remember(tick) { mutableStateOf(api.isConfigured(context)) }
    // 选中的插件没启用、没起来、或接口没填好，都算这一路不可用。以前查不到就落到内置接口的状态上，
    // 选了个停用的插件也显示能用，说话时其实用不上。
    fun routeReady(id: String): Boolean = if (id == api.BUILTIN_ID) configured
        else routes.firstOrNull { it.id == id }?.isReady() == true
    // 正在启用并加载的插件 id，以及启用失败时要留在页面上的一句话。
    var enabling by remember { mutableStateOf<String?>(null) }
    var routeError by remember { mutableStateOf<String?>(null) }
    fun save() {
        api.save(
            context,
            com.kingzcheung.xime.speech.OnlineSpeechApi.Config(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                appId = appId,
                bodyTemplate = bodyTemplate,
                textPath = textPath,
                useHotwords = useHotwords,
                useDialogContext = useDialogContext,
                enableDdc = enableDdc,
            ),
        )
        status = api.status(context)
        val wasConfigured = configured
        configured = api.isConfigured(context)
        // 内置接口从没配好到配好（或反过来）：上方「在线优先」卡的可用性与副标题跟着刷新。
        if (configured != wasConfigured) onRoutesChanged()
        if (route == api.BUILTIN_ID && !configured && !useLocal) {
            SettingsPreferences.setSttUseLocal(context, true)
            onUseLocalChanged(true)
        }
    }
    fun choose(id: String) {
        onRouteSelected(id)
        // 换到还没填好的那一路：先关掉优先在线，免得说话时落到别的插件上。
        if (!routeReady(id) && !useLocal) {
            SettingsPreferences.setSttUseLocal(context, true)
            onUseLocalChanged(true)
        }
    }
    // 点没启用的那一行：先启用再加载，起来之后直接选中它。启用和加载都在 IO 上做，设置页不跟着卡。
    fun enableAndUse(row: AsrRouteRow) {
        if (enabling != null) return
        enabling = row.id
        routeError = null
        scope.launch {
            val instance = withContext(Dispatchers.IO) {
                runCatching {
                    SettingsPreferences.setPluginEnabled(context, row.id, true)
                    PluginManager.launchPlugin(row.id)
                }.getOrDefault(false)
            }.let { ok -> if (ok) PluginManager.getPluginInstance(row.id) as? AsrPlugin else null }
            enabling = null
            if (instance != null) {
                onRouteSelected(row.id)
                // 接口还没填就先别开着「优先在线」，免得说话时落到别处；填好后开关自己会回来。
                if (!useLocal && !runCatching { instance.isConfigured() }.getOrDefault(false)) {
                    SettingsPreferences.setSttUseLocal(context, true)
                    onUseLocalChanged(true)
                }
            } else {
                // 失败不静默：页面上留一句，行本身也会变成「没加载」。
                routeError = "「${row.name}」没有启用成功，到「插件管理」里看错误"
            }
            onRoutesChanged() // 清单和实例都重读一遍，行上的状态跟着变
        }
    }
    // 火山引擎(豆包)：密钥一栏是 API Key 或 Access Token，模型一栏是资源 ID，旧版鉴权多一栏 App ID。
    val volcengine = com.kingzcheung.xime.speech.VolcengineSpeechApi.isVolcengine(baseUrl)
    SettingsSection(title = "在线语音") {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { menu = true }, enabled = !testing) {
                    Text(if (custom) "自定义接口" else api.presets.firstOrNull { it.url == baseUrl }?.name ?: "自定义接口")
                }
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    api.presets.forEach { preset ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                            if (baseUrl != preset.url) { apiKey = ""; appId = "" }
                            baseUrl = preset.url; model = preset.model; bodyTemplate = ""; textPath = ""
                            custom = false; expanded = false; menu = false; save()
                        })
                    }
                    androidx.compose.material3.DropdownMenuItem(text = { Text("自定义接口") }, onClick = {
                        custom = true; expanded = true; menu = false
                    })
                }
            }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起接口配置" else "修改接口配置") }
            if (expanded) androidx.compose.material3.OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it; save() },
                label = { Text("接口地址") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("speech-api-url"))
            if (volcengine && (expanded || appId.isNotBlank())) androidx.compose.material3.OutlinedTextField(value = appId, onValueChange = { appId = it; save() },
                label = { Text("App ID") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("speech-api-app-id"))
            androidx.compose.material3.OutlinedTextField(value = apiKey, onValueChange = { apiKey = it; save() },
                label = { Text(if (!volcengine) "API 密钥" else if (appId.isBlank()) "API Key" else "Access Token") }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("speech-api-key"))
            if (expanded) androidx.compose.material3.OutlinedTextField(value = model, onValueChange = { model = it; save() },
                label = { Text(if (volcengine) "资源 ID" else "模型") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("speech-api-model"))
            if (expanded && !volcengine) {
                androidx.compose.material3.OutlinedTextField(value = bodyTemplate, onValueChange = { bodyTemplate = it; save() },
                    label = { Text("自定义 POST 请求体（可选）") }, supportingText = { Text("留空沿用服务商格式。自定义时填完整地址，JSON 可用 {{audio}}、{{model}} 和 {{language}} 作为字符串值。") },
                    modifier = Modifier.fillMaxWidth())
                if (bodyTemplate.isNotBlank()) androidx.compose.material3.OutlinedTextField(value = textPath, onValueChange = { textPath = it; save() },
                    label = { Text("响应文字路径（可选）") }, placeholder = { Text("例如 data.text") }, modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("状态：$status", style = MaterialTheme.typography.bodyMedium,
                    color = if (status.startsWith("可用")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testTag("speech-api-status"))
                androidx.compose.material3.OutlinedButton(enabled = !testing && configured, onClick = {
                    save(); testing = true; status = "测试中…"
                    scope.launch {
                        status = withContext(Dispatchers.IO) { api.test(context) }
                        testing = false
                    }
                }, modifier = Modifier.testTag("speech-api-test")) { Text("检测连接") }
            }
            Text(if (volcengine) "新版填 API Key。旧版在接口配置里填写 App ID 和 Access Token。" else "密钥保存在本机。检测连接会向所选服务发送一秒测试静音。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // 装了语音插件才出现：上面的内置接口和每个插件各一行，点哪行用哪一路；插件的接口在它自己的插件页里填。
        if (routes.isNotEmpty()) {
            SettingsItem(icon = Icons.TwoTone.GraphicEq, title = "上面填的接口",
                subtitle = if (route == api.BUILTIN_ID) "在线语音用这一路" else "点击切换语音服务",
                status = if (route == api.BUILTIN_ID) "正在用" else null,
                onClick = { choose(api.BUILTIN_ID) })
            routes.forEach { row ->
                val chosen = row.id == route && row.enabled
                // 启用着却没实例：加载失败（脚本报错、与主应用版本不兼容）。行留着并说明，不悄悄藏掉。
                val loadFailed = row.enabled && row.plugin == null
                SettingsItem(icon = Icons.TwoTone.GraphicEq, title = row.name,
                    subtitle = when {
                        enabling == row.id -> "正在启用…"
                        !row.enabled -> "点一下启用这个插件，用它做在线语音"
                        loadFailed -> "插件没有加载成功，到「插件管理」里看错误"
                        chosen -> if (routeReady(row.id)) "在线语音用这个插件"
                            else "先在「扩展 › 插件」里这个插件的页面填好接口"
                        else -> "点一下改用这个插件"
                    },
                    status = when {
                        chosen -> "正在用"
                        loadFailed -> "没加载"
                        else -> null
                    },
                    statusTone = if (loadFailed) SettingsStatusTone.WARNING else SettingsStatusTone.NEUTRAL,
                    // 没加载成功的一行只是让人看见，点不动。
                    onClick = if (loadFailed) null else {
                        { if (row.enabled) choose(row.id) else enableAndUse(row) }
                    })
            }
            routeError?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        if (volcengine) {
            SettingsToggleItem(icon = Icons.TwoTone.GraphicEq, title = "口语顺滑（去口水词）",
                subtitle = "清理「嗯、啊、那个」等口水词并顺滑口误；需要逐字听写时关闭",
                checked = enableDdc, onCheckedChange = { enableDdc = it; save() })
            SettingsToggleItem(icon = Icons.TwoTone.GraphicEq, title = "在线语音使用个人热词",
                subtitle = "仅向火山官方接口随请求附带少量常用专名与纠错词（无痕与密码框自动关闭）",
                checked = useHotwords, onCheckedChange = { useHotwords = it; save() })
            SettingsToggleItem(icon = Icons.TwoTone.GraphicEq, title = "在线语音使用输入框前文",
                subtitle = "附带光标前约一句（最多 64 字）辅助识别同音词（无痕与密码框自动关闭）",
                checked = useDialogContext, onCheckedChange = { useDialogContext = it; save() })
        }
        if (routeReady(route)) SettingsToggleItem(icon = Icons.TwoTone.GraphicEq, title = "优先使用在线语音",
            subtitle = "在线识别失败或没有网络时改用本地模型",
            // 与上方「在线优先」卡共用同一个本地/在线偏好，不再各记一份。
            checked = !useLocal, onCheckedChange = { preferOnline ->
                if (preferOnline) SettingsPreferences.setSttOnlinePluginId(context, route)
                SettingsPreferences.setSttUseLocal(context, !preferOnline)
                onUseLocalChanged(!preferOnline)
            })
    }
}

private enum class VoicePadSkinSlot(
    val label: String,
    val bgLabel: String,
    val fgLabel: String,
    val cropTarget: SkinCropTarget,
    val isOrb: Boolean = false,
) {
    BAR_CARD("卡片背景", "卡片底色", "顶栏图标色", SkinCropTarget.VOICE_BAR_BG),
    BAR_DELETE("删除键", "删除键底色", "删除图标色", SkinCropTarget.VOICE_BAR_KEY),
    BAR_MIC("语音键", "语音键底色", "语音图标色", SkinCropTarget.VOICE_BAR_KEY),
    BAR_SEND("发送键", "发送键底色", "发送文字色", SkinCropTarget.VOICE_BAR_KEY),
    ORB("单钮语音球", "语音球底色", "图标角标色", SkinCropTarget.VOICE_ORB, isOrb = true),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingVoicePadSettingsSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val revision = com.kingzcheung.xime.settings.FloatingVoicePadPreferences.revision
    var config by remember(context, revision) {
        mutableStateOf(com.kingzcheung.xime.settings.FloatingVoicePadPreferences.read(context))
    }
    var pickingDirection by remember { mutableStateOf<com.kingzcheung.xime.settings.FloatingVoiceOrbDirection?>(null) }
    var pickingBarEnterTrigger by remember { mutableStateOf<com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger?>(null) }
    // 形态专属设置标签：0=悬浮语音条, 1=单钮语音球（语音条与单钮球各自独有配置跟标签走，全局设置始终展示）
    val orbOnlyAnchors = remember { setOf("单钮球不显示轮廓", "闲置自动半透明", "单钮球四向滑动") }
    val barOnlyAnchors = remember { setOf("换行发送键自定义") }
    var detailTab by remember {
        val reqKeys = SettingsSearchFocus.request?.keys.orEmpty()
        mutableIntStateOf(
            when {
                reqKeys.any { it in orbOnlyAnchors } -> 1
                reqKeys.any { it in barOnlyAnchors } -> 0
                config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB -> 1
                else -> 0
            },
        )
    }
    LaunchedEffect(config.style) {
        val reqKeys = SettingsSearchFocus.request?.keys.orEmpty()
        if (reqKeys.none { it in orbOnlyAnchors || it in barOnlyAnchors }) {
            detailTab = if (config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB) 1 else 0
        }
    }
    val pendingDetailSearch = SettingsSearchFocus.request
    LaunchedEffect(pendingDetailSearch) {
        val keys = pendingDetailSearch?.keys.orEmpty()
        when {
            keys.any { it in orbOnlyAnchors } -> detailTab = 1
            keys.any { it in barOnlyAnchors } -> detailTab = 0
        }
    }
    var selectedBarSlot by remember { mutableStateOf(VoicePadSkinSlot.BAR_CARD) }
    val activeSkinSlot = if (detailTab == 1) VoicePadSkinSlot.ORB else selectedBarSlot
    // Pair(slot, isBg)
    var pickingColorTarget by remember { mutableStateOf<Pair<VoicePadSkinSlot, Boolean>?>(null) }

    // 皮肤裁剪编辑器状态（语音条 4 槽位 + 单钮球共用）
    var pendingPickSlot by remember { mutableStateOf<VoicePadSkinSlot?>(null) }
    var editingSkinSlot by remember { mutableStateOf<VoicePadSkinSlot?>(null) }
    var editingSkinBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var editingSkinAnimatedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var editingSkinAnimatedFile by remember { mutableStateOf<String?>(null) }
    var editingSkinInitialCrop by remember { mutableStateOf<com.kingzcheung.xime.settings.StudioImageCropTransform?>(null) }
    var savingSkin by remember { mutableStateOf(false) }

    fun readSlotSkin(cfg: com.kingzcheung.xime.settings.FloatingVoicePadConfig, slot: VoicePadSkinSlot): com.kingzcheung.xime.settings.VoicePadSlotSkin =
        when (slot) {
            VoicePadSkinSlot.BAR_CARD -> cfg.barCardSkin
            VoicePadSkinSlot.BAR_DELETE -> cfg.barDeleteSkin
            VoicePadSkinSlot.BAR_MIC -> cfg.barMicSkin
            VoicePadSkinSlot.BAR_SEND -> cfg.barSendSkin
            VoicePadSkinSlot.ORB -> com.kingzcheung.xime.settings.VoicePadSlotSkin(
                bgArgb = cfg.orbSkinBgArgb,
                fgArgb = cfg.orbSkinFgArgb,
                imageFile = cfg.orbSkinImageFile,
                imageCrop = cfg.orbSkinImageCrop,
                imageAlpha = cfg.orbSkinImageAlpha,
            )
        }

    fun writeSlotSkin(
        cfg: com.kingzcheung.xime.settings.FloatingVoicePadConfig,
        slot: VoicePadSkinSlot,
        skin: com.kingzcheung.xime.settings.VoicePadSlotSkin,
    ): com.kingzcheung.xime.settings.FloatingVoicePadConfig = when (slot) {
        VoicePadSkinSlot.BAR_CARD -> cfg.copy(barCardSkin = skin)
        VoicePadSkinSlot.BAR_DELETE -> cfg.copy(barDeleteSkin = skin)
        VoicePadSkinSlot.BAR_MIC -> cfg.copy(barMicSkin = skin)
        VoicePadSkinSlot.BAR_SEND -> cfg.copy(barSendSkin = skin)
        VoicePadSkinSlot.ORB -> cfg.copy(
            orbSkinBgArgb = skin.bgArgb,
            orbSkinFgArgb = skin.fgArgb,
            orbSkinImageFile = skin.imageFile,
            orbSkinImageCrop = skin.imageCrop,
            orbSkinImageAlpha = skin.imageAlpha,
        )
    }

    fun slotAspectRatio(cfg: com.kingzcheung.xime.settings.FloatingVoicePadConfig, slot: VoicePadSkinSlot): Float {
        if (slot.isOrb) return 1.0f
        val cardW = cfg.barWidthDp.coerceAtLeast(180f)
        val cardH = cfg.barHeightDp.coerceAtLeast(80f)
        if (slot == VoicePadSkinSlot.BAR_CARD) return (cardW / cardH).coerceIn(1.3f, 3.8f)
        val topBarH = (cardH * 0.40f).coerceIn(38f, 64f)
        val keyRowH = (cardH - topBarH - 14f).coerceAtLeast(32f)
        val rowInnerW = (cardW - 16f - 12f).coerceAtLeast(120f)
        val keyW = if (slot == VoicePadSkinSlot.BAR_MIC) rowInnerW * 0.50f else rowInnerW * 0.25f
        return (keyW / keyRowH).coerceIn(0.6f, 3.6f)
    }

    fun closeSkinEditor() {
        editingSkinBmp?.recycle()
        editingSkinBmp = null
        editingSkinSlot = null
        editingSkinAnimatedUri = null
        editingSkinAnimatedFile = null
        editingSkinInitialCrop = null
    }

    val skinPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val slot = pendingPickSlot ?: activeSkinSlot
        pendingPickSlot = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val isAnim = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedUri(context, uri) != null
            }
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(context, uri)
            }
            res.onSuccess { bmp ->
                editingSkinBmp?.recycle()
                editingSkinSlot = slot
                editingSkinBmp = bmp
                editingSkinAnimatedUri = if (isAnim) uri else null
                editingSkinAnimatedFile = null
                editingSkinInitialCrop = null
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取图片失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchReAdjustSkin(slot: VoicePadSkinSlot, fileName: String) {
        val currentCrop = readSlotSkin(config, slot).imageCrop
        scope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val f = com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, fileName)
                    ?: return@withContext Result.failure<android.graphics.Bitmap>(IllegalStateException("动图文件不存在"))
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(f)
            }
            res.onSuccess { bmp ->
                editingSkinBmp?.recycle()
                editingSkinSlot = slot
                editingSkinBmp = bmp
                editingSkinAnimatedUri = null
                editingSkinAnimatedFile = fileName
                editingSkinInitialCrop = currentCrop
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取动图失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun updateConfig(transform: com.kingzcheung.xime.settings.FloatingVoicePadConfig.() -> com.kingzcheung.xime.settings.FloatingVoicePadConfig) {
        config = com.kingzcheung.xime.settings.FloatingVoicePadPreferences.update(context, transform)
    }

    SettingsSection(title = "悬浮语音小键盘", searchKey = "悬浮语音小键盘") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "在键盘更多菜单或工具栏点击「语音小键盘」即可打开，卡片外区域完全穿透游戏画面；拖动底部小横条移动位置，长按底部小横条即可调出缩放与透明度调节条。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SpeechModeOptionCard(
                    icon = com.kingzcheung.xime.keyboard.VoicePadIcon,
                    title = "悬浮语音条",
                    subtitle = "语音、删除、发送三键齐全，支持独立皮肤与常用语",
                    selected = config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.BAR,
                    tag = "voice-pad-style-bar",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        detailTab = 0
                        updateConfig { copy(style = com.kingzcheung.xime.settings.FloatingVoicePadStyle.BAR) }
                    },
                )
                SpeechModeOptionCard(
                    icon = com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon,
                    title = "单钮语音球",
                    subtitle = "极简圆钮加底部小把手，支持四向滑动与独立皮肤",
                    selected = config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB,
                    tag = "voice-pad-style-orb",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        detailTab = 1
                        updateConfig { copy(style = com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB) }
                    },
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        SettingsToggleItem(
            icon = com.kingzcheung.xime.keyboard.VoicePadIcon,
            title = "按住说话松手自动发送",
            subtitle = "按住说话松手后自动触发发送（与「长按上下滑发送 / 取消」互斥）",
            checked = config.releaseAutoSend,
            onCheckedChange = { checked ->
                var notice: String? = null
                updateConfig {
                    val (next, msg) = withReleaseAutoSend(checked)
                    notice = msg
                    next
                }
                notice?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
            },
        )

        SettingsToggleItem(
            icon = Icons.Outlined.SwapVert,
            title = "长按录音时上下滑发送 / 取消",
            subtitle = if (config.holdSwipeSendCancel) {
                if (config.holdSwipeReverse) "当前：下滑发送、上滑取消、停中间松手仅上屏（与松手自动发送互斥）"
                else "当前：上滑发送、下滑取消、停中间松手仅上屏（与松手自动发送互斥）"
            } else {
                "开启后按住说话可上滑直接发送、下滑取消，松手默认仅上屏（自动关闭松手自动发送）"
            },
            checked = config.holdSwipeSendCancel,
            onCheckedChange = { checked ->
                var notice: String? = null
                updateConfig {
                    val (next, msg) = withHoldSwipeSendCancel(checked)
                    notice = msg
                    next
                }
                notice?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
            },
        )

        if (config.holdSwipeSendCancel) {
            SettingsToggleItem(
                icon = Icons.Outlined.SwapVert,
                title = "反转上下滑发送 / 取消方向",
                subtitle = if (config.holdSwipeReverse) "已反转：下滑触发发送，上滑触发取消" else "默认：上滑触发发送，下滑触发取消",
                checked = config.holdSwipeReverse,
                onCheckedChange = { checked -> updateConfig { copy(holdSwipeReverse = checked) } },
            )
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        if (detailTab == 1) {
            SettingsToggleItem(
                icon = com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon,
                title = "单钮球不显示轮廓",
                subtitle = "隐藏单钮语音球最外层的圆形边框描边，适合透明贴图或极简风格",
                checked = config.orbHideOutline,
                onCheckedChange = { checked -> updateConfig { copy(orbHideOutline = checked) } },
            )

            SettingsToggleItem(
                icon = com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon,
                title = "闲置自动半透明",
                subtitle = "无操作隐藏移动把手时同步淡化单钮语音球至 20%，减少画面遮挡，触碰立即恢复",
                checked = config.orbIdleDim,
                onCheckedChange = { checked -> updateConfig { copy(orbIdleDim = checked) } },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        // 当前形态独立外观与皮肤（语音条 4 槽位 / 单钮球）
        val activeSlotSkin = readSlotSkin(config, activeSkinSlot)
        val canResetCurrentTab = if (detailTab == 0) config.hasCustomBarSkin else config.hasCustomOrbSkin
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("语音悬浮窗自定义皮肤")
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (detailTab == 0) "悬浮语音条独立皮肤" else "单钮语音球独立皮肤",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (canResetCurrentTab) {
                    TextButton(
                        onClick = {
                            if (detailTab == 0) {
                                val oldFiles = listOfNotNull(
                                    config.barCardSkin.imageFile,
                                    config.barDeleteSkin.imageFile,
                                    config.barMicSkin.imageFile,
                                    config.barSendSkin.imageFile,
                                )
                                updateConfig { clearBarSkin() }
                                oldFiles.distinct().forEach { file ->
                                    if (file.isNotBlank() && file !in config.referencedSkinFiles()) {
                                        com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, file)
                                    }
                                }
                            } else {
                                val oldFile = config.orbSkinImageFile
                                updateConfig { clearOrbSkin() }
                                if (!oldFile.isNullOrBlank() && oldFile !in config.referencedSkinFiles()) {
                                    com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, oldFile)
                                }
                            }
                        },
                    ) { Text(if (detailTab == 0) "恢复语音条默认" else "恢复语音球默认") }
                }
            }
            Text(
                text = if (detailTab == 0) {
                    "支持为语音条背景及语音/删除/发送三颗按钮分别定制贴图、动图与配色；留空项自动继承主键盘皮肤。"
                } else {
                    "支持为单钮语音球定制贴图、动图、底色与图标角标色；留空项自动继承主键盘皮肤。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (detailTab == 0) {
                val barSlots = listOf(
                    VoicePadSkinSlot.BAR_CARD,
                    VoicePadSkinSlot.BAR_MIC,
                    VoicePadSkinSlot.BAR_DELETE,
                    VoicePadSkinSlot.BAR_SEND,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    barSlots.forEach { slot ->
                        val selected = selectedBarSlot == slot
                        val customized = !readSlotSkin(config, slot).isEmpty
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedBarSlot = slot },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (selected) 1.2.dp else 0.8.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (customized) "${slot.label}*" else slot.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 贴图 / 动图导入与操作
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        pendingPickSlot = activeSkinSlot
                        skinPicker.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (activeSlotSkin.imageFile != null) "更换${activeSkinSlot.label}贴图" else "导入贴图 / 动图", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (activeSlotSkin.imageFile != null) {
                    val fileName = activeSlotSkin.imageFile
                    if (com.kingzcheung.xime.settings.StudioSkinImageManager.isAnimatedFileName(context, fileName)) {
                        OutlinedButton(onClick = { launchReAdjustSkin(activeSkinSlot, fileName) }) {
                            Text("调位置")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            updateConfig {
                                writeSlotSkin(this, activeSkinSlot, activeSlotSkin.copy(imageFile = null, imageCrop = null))
                            }
                            if (fileName !in config.referencedSkinFiles()) {
                                com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, fileName)
                            }
                        },
                    ) { Text("清除图") }
                }
            }
            if (activeSlotSkin.imageFile != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${activeSkinSlot.label}贴图不透明度", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${(activeSlotSkin.imageAlpha * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = activeSlotSkin.imageAlpha,
                    onValueChange = { v ->
                        val alpha = (v * 20f).roundToInt() / 20f
                        updateConfig {
                            writeSlotSkin(this, activeSkinSlot, activeSlotSkin.copy(imageAlpha = alpha))
                        }
                    },
                    valueRange = 0.1f..1f,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val bgSwatch = activeSlotSkin.bgArgb?.let(::Color) ?: MaterialTheme.colorScheme.surfaceContainerHigh
                val fgSwatch = activeSlotSkin.fgArgb?.let(::Color) ?: MaterialTheme.colorScheme.onSurface
                OutlinedButton(
                    onClick = {
                        val target = activeSkinSlot to true
                        pickingColorTarget = if (pickingColorTarget == target) null else target
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(bgSwatch)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (activeSlotSkin.bgArgb != null) "${activeSkinSlot.bgLabel}*" else activeSkinSlot.bgLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = {
                        val target = activeSkinSlot to false
                        pickingColorTarget = if (pickingColorTarget == target) null else target
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(fgSwatch)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (activeSlotSkin.fgArgb != null) "${activeSkinSlot.fgLabel}*" else activeSkinSlot.fgLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 原位展开调色面板（不另建 Dialog 窗口，全键盘弹出时零闪动、不抢焦点）
            val inlineColorTarget = pickingColorTarget?.takeIf { it.first == activeSkinSlot }
            if (inlineColorTarget != null) {
                val (slot, isBg) = inlineColorTarget
                val cur = readSlotSkin(config, slot)
                val fallbackColor = if (isBg) MaterialTheme.colorScheme.surfaceContainerHigh.toArgb() else MaterialTheme.colorScheme.onSurface.toArgb()
                val label = if (isBg) slot.bgLabel else slot.fgLabel
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${slot.label} $label",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { pickingColorTarget = null }) { Text("收起") }
                        }
                        StudioHsvaColorPicker(
                            title = label,
                            currentArgb = if (isBg) cur.bgArgb else cur.fgArgb,
                            fallbackArgb = fallbackColor,
                            includeAlpha = true,
                            onColorChange = { argb ->
                                updateConfig {
                                    val next = readSlotSkin(this, slot)
                                    writeSlotSkin(this, slot, if (isBg) next.copy(bgArgb = argb) else next.copy(fgArgb = argb))
                                }
                            },
                            onReset = {
                                updateConfig {
                                    val next = readSlotSkin(this, slot)
                                    writeSlotSkin(this, slot, if (isBg) next.copy(bgArgb = null) else next.copy(fgArgb = null))
                                }
                            },
                        )
                    }
                }
            }

            if (detailTab == 0) {
                // 语音条卡片与按键圆角独立微调
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("语音条外框圆角", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = config.barCornerRadiusDp?.let { "${it.roundToInt()} dp" } ?: "默认（15 dp）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (config.barCornerRadiusDp != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "重置",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { updateConfig { copy(barCornerRadiusDp = null) } }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Slider(
                    value = config.barCornerRadiusDp ?: 15f,
                    onValueChange = { v -> updateConfig { copy(barCornerRadiusDp = v.roundToInt().toFloat()) } },
                    valueRange = 0f..28f,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("语音条按键圆角", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = config.barKeyCornerRadiusDp?.let { "${it.roundToInt()} dp" } ?: "跟随全局",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (config.barKeyCornerRadiusDp != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "跟随全局",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { updateConfig { copy(barKeyCornerRadiusDp = null) } }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Slider(
                    value = config.barKeyCornerRadiusDp ?: 10f,
                    onValueChange = { v -> updateConfig { copy(barKeyCornerRadiusDp = v.roundToInt().toFloat()) } },
                    valueRange = 0f..24f,
                )
            }
        }

        if (detailTab == 0) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingsSearchAnchor("换行发送键自定义")
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Swipe,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "换行 / 发送键自定义",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { updateConfig { resetBarEnterDefaults() } },
                        modifier = Modifier.testTag("voice-bar-enter-reset"),
                    ) {
                        Text("恢复默认")
                    }
                }
                Text(
                    text = "自定义语音条右侧按键的点按、上滑和下滑触发动作，支持发送、换行、空格、清空、撤回、连续语音锁定或自定义文本。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger.entries.forEach { trigger ->
                    val action = config.barEnterAction(trigger)
                    val customText = config.barEnterCustomText(trigger)
                    val options = if (trigger == com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger.TAP) {
                        com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.TAP_OPTIONS
                    } else {
                        com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.SWIPE_OPTIONS
                    }
                    val active = action != com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.NONE
                    val pillBg = if (active) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val pillFg = if (active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val expandedTrigger = pickingBarEnterTrigger == trigger
                    val summaryLabel = if (action == com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.CUSTOM_TEXT) {
                        "自定义：${com.kingzcheung.xime.settings.FloatingVoicePadConfig.formatCustomTextPreview(customText, maxChars = 12, emptyFallback = "未设置")}"
                    } else {
                        action.label
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pickingBarEnterTrigger = if (expandedTrigger) null else trigger }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("voice-bar-enter:${trigger.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = trigger.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(48.dp),
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(
                                    width = if (expandedTrigger) 1.2.dp else 0.8.dp,
                                    color = if (expandedTrigger) MaterialTheme.colorScheme.primary else pillFg.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable { pickingBarEnterTrigger = if (expandedTrigger) null else trigger }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = summaryLabel,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = pillFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "点击更换动作",
                                tint = pillFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (expandedTrigger) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            FlowRow(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                options.forEach { opt ->
                                    SettingsChoiceChip(
                                        selected = opt == action,
                                        onClick = {
                                            pickingBarEnterTrigger = null
                                            updateConfig { withBarEnterAction(trigger, opt) }
                                        },
                                        label = opt.label,
                                        modifier = Modifier.testTag("voice-bar-enter-action:${trigger.id}:${opt.id}"),
                                    )
                                }
                            }
                        }
                    }
                    if (action == com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.CUSTOM_TEXT) {
                        OutlinedTextField(
                            value = customText,
                            onValueChange = { text -> updateConfig { withBarEnterCustomText(trigger, text.take(64)) } },
                            singleLine = true,
                            label = { Text("${trigger.label}自定义输入内容") },
                            placeholder = { Text("例如：好的 / 马上来") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 54.dp, end = 6.dp, bottom = 4.dp)
                                .testTag("voice-bar-enter-custom:${trigger.id}"),
                        )
                    }
                }
            }
        }

        if (detailTab == 1) {
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("单钮球四向滑动")
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Swipe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "单钮球四向滑动自定义",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { updateConfig { resetDefaultSwipes() } },
                    modifier = Modifier.testTag("voice-pad-reset-swipes"),
                ) {
                    Text("恢复默认")
                }
            }
            Text(
                text = "点击右侧动作胶囊即可自由更换任意方向触发的功能，开关控制该方向是否启用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            com.kingzcheung.xime.settings.FloatingVoiceOrbDirection.entries.forEach { dir ->
                val enabled = config.isEnabled(dir)
                val rawAction = config.rawAction(dir)
                val effective = config.effectiveAction(dir)
                val pillBg = if (enabled && rawAction != com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val pillFg = if (enabled && rawAction != com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val expandedDir = pickingDirection == dir
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { pickingDirection = if (expandedDir) null else dir }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("voice-orb-dir:${dir.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = dir.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(48.dp),
                    )
                    // 醒目的可点击动作选择胶囊（带下拉箭头），原位展开选择不另建弹窗，避免全键盘闪动
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .border(
                                width = if (expandedDir) 1.2.dp else 0.8.dp,
                                color = if (expandedDir) MaterialTheme.colorScheme.primary else pillFg.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(999.dp),
                            )
                            .clickable { pickingDirection = if (expandedDir) null else dir }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val orbActionText = when {
                            !enabled -> "已关闭（${rawAction.shortLabel.ifEmpty { "无" }}）"
                            effective == com.kingzcheung.xime.settings.FloatingVoiceOrbAction.CUSTOM_TEXT ->
                                "自定义：${com.kingzcheung.xime.settings.FloatingVoicePadConfig.formatCustomTextPreview(config.customText(dir), maxChars = 12, emptyFallback = "未设置")}"
                            else -> effective.label
                        }
                        Text(
                            text = orbActionText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = pillFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "点击更换动作",
                            tint = pillFg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = enabled && rawAction != com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE,
                        onCheckedChange = { on ->
                            if (on && rawAction == com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE) {
                                pickingDirection = dir
                            } else {
                                updateConfig { withDirectionEnabled(dir, on) }
                            }
                        },
                        modifier = Modifier.testTag("voice-orb-dir-switch:${dir.id}"),
                    )
                }
                if (expandedDir) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            com.kingzcheung.xime.settings.FloatingVoiceOrbAction.entries.forEach { action ->
                                val selected = action == effective
                                SettingsChoiceChip(
                                    selected = selected,
                                    onClick = {
                                        pickingDirection = null
                                        updateConfig { withDirectionAction(dir, action) }
                                    },
                                    label = action.label,
                                    modifier = Modifier.testTag("voice-orb-action:${dir.id}:${action.id}"),
                                )
                            }
                        }
                    }
                }
                if (enabled && effective == com.kingzcheung.xime.settings.FloatingVoiceOrbAction.CUSTOM_TEXT) {
                    OutlinedTextField(
                        value = config.customText(dir),
                        onValueChange = { text -> updateConfig { withDirectionCustomText(dir, text.take(64)) } },
                        singleLine = true,
                        label = { Text("${dir.label}自定义输入内容") },
                        placeholder = { Text("例如：收到 / 集合") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 54.dp, end = 6.dp, bottom = 4.dp)
                            .testTag("voice-orb-custom:${dir.id}"),
                    )
                }
            }
        }
        }
    }

    // 皮肤裁剪编辑器（语音条 4 槽位 + 单钮球共用）
    val activeSkinBmp = editingSkinBmp
    val activeEditingSlot = editingSkinSlot
    if (activeSkinBmp != null && activeEditingSlot != null) {
        val isAnim = editingSkinAnimatedUri != null || editingSkinAnimatedFile != null
        val animFile = remember(editingSkinAnimatedFile) {
            editingSkinAnimatedFile?.let { com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, it) }
        }
        val aspectRatio = remember(config.barWidthDp, config.barHeightDp, activeEditingSlot) {
            slotAspectRatio(config, activeEditingSlot)
        }
        val (outW, outH) = remember(activeEditingSlot, aspectRatio) {
            resolveCropOutputSize(activeEditingSlot.cropTarget, aspectRatio)
        }
        StudioSkinEditorDialog(
            target = activeEditingSlot.cropTarget,
            sourceBitmap = activeSkinBmp,
            isDarkPreview = false,
            saving = savingSkin,
            isAnimated = isAnim,
            isReAdjust = editingSkinAnimatedFile != null,
            initialCrop = editingSkinInitialCrop,
            animatedPreviewUri = editingSkinAnimatedUri,
            animatedPreviewFile = animFile,
            aspectRatioOverride = aspectRatio,
            onDismiss = { closeSkinEditor() },
            onConfirm = { scale, panX, panY, _ ->
                val crop = com.kingzcheung.xime.settings.StudioImageCropTransform(scale, panX, panY).normalized()
                val reAdjust = editingSkinAnimatedFile
                val animUri = editingSkinAnimatedUri
                if (reAdjust != null) {
                    val cur = readSlotSkin(config, activeEditingSlot)
                    updateConfig { writeSlotSkin(this, activeEditingSlot, cur.copy(imageCrop = crop)) }
                    android.widget.Toast.makeText(context, "已更新${activeEditingSlot.label}动图位置", android.widget.Toast.LENGTH_SHORT).show()
                    closeSkinEditor()
                    return@StudioSkinEditorDialog
                }
                savingSkin = true
                scope.launch {
                    val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val isCardBg = activeEditingSlot == VoicePadSkinSlot.BAR_CARD
                        if (animUri != null) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.importAnimatedImage(
                                context = context,
                                uri = animUri,
                                prefix = activeEditingSlot.cropTarget.prefix,
                                maxBytes = if (isCardBg) {
                                    com.kingzcheung.xime.settings.StudioSkinImageManager.MAX_OVERLAY_ANIMATED_BYTES
                                } else {
                                    com.kingzcheung.xime.settings.StudioSkinImageManager.MAX_KEY_ANIMATED_BYTES
                                },
                                bucket = if (isCardBg) {
                                    com.kingzcheung.xime.settings.StudioSkinImageBucket.BACKGROUND
                                } else {
                                    com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY
                                },
                            )
                        } else {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.renderAndSaveCropped(
                                context = context,
                                source = activeSkinBmp,
                                targetWidth = outW,
                                targetHeight = outH,
                                scale = scale,
                                panXFraction = panX,
                                panYFraction = panY,
                                prefix = activeEditingSlot.cropTarget.prefix,
                                preserveTransparency = true,
                            )
                        }
                    }
                    savingSkin = false
                    saved.onSuccess { fileName ->
                        val cur = readSlotSkin(config, activeEditingSlot)
                        val old = cur.imageFile
                        updateConfig {
                            writeSlotSkin(
                                this,
                                activeEditingSlot,
                                cur.copy(
                                    imageFile = fileName,
                                    imageCrop = if (animUri != null) crop else null,
                                ),
                            )
                        }
                        if (!old.isNullOrBlank() && old != fileName && old !in config.referencedSkinFiles()) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, old)
                        }
                        android.widget.Toast.makeText(
                            context,
                            if (animUri != null) "已应用${activeEditingSlot.label}动图皮肤" else "已应用${activeEditingSlot.label}贴图皮肤",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                        closeSkinEditor()
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "保存皮肤失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}
