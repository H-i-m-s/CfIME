package com.kingzcheung.xime.ui.settings

import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.MenuBook
import androidx.compose.material.icons.twotone.AppSettingsAlt
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.Backup
import androidx.compose.material.icons.twotone.CalendarMonth
import androidx.compose.material.icons.twotone.CloudDownload
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Draw
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Info
import androidx.compose.material.icons.twotone.KeyboardAlt
import androidx.compose.material.icons.twotone.Language
import androidx.compose.material.icons.twotone.MoreHoriz
import androidx.compose.material.icons.twotone.Storage
import androidx.compose.material.icons.twotone.Storefront
import androidx.compose.material.icons.twotone.ToggleOn
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.stats.TypingMonthlyReport
import com.kingzcheung.xime.stats.TypingMonthlyReportCalculator
import com.kingzcheung.xime.stats.TypingStats
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsMainContent(
    onNavigateToMarket: () -> Unit = {},
    onNavigateToDictionary: () -> Unit,
    onNavigateToModelLocal: () -> Unit = {},
    onNavigateToSmartPrediction: () -> Unit,
    onNavigateToSpeechToText: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToClipboard: () -> Unit = {},
    onNavigateToBackup: () -> Unit = {},
    onNavigateToHardwareKeyboard: () -> Unit = {},
    onNavigateToLanguages: () -> Unit = {},
    onNavigateToRoute: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var searchQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var entryStatus by remember { mutableStateOf(readMainEntryStatus(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // 实时监听偏好与自定义皮肤变更，让首页键盘总览始终反映最新配置（摘 Cj 首页 :119-139）。
    var prefRev by remember { mutableIntStateOf(0) }
    // 每次回到首页（含冷启动与切页返回）自增：月报自动弹窗每次回前台只判断一次。
    var resumeVisitTick by remember { mutableIntStateOf(0) }
    var autoMonthlyReportPopup by remember { mutableStateOf<TypingMonthlyReport?>(null) }
    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> prefRev++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(lifecycle) {
        // 系统输入法选择框关闭、插拔键盘都不一定触发 resume，停留在本页时定时刷新。
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            prefRev++
            resumeVisitTick++
            while (true) {
                entryStatus = readMainEntryStatus(context)
                kotlinx.coroutines.delay(500)
            }
        }
    }

    val waitingModelBytes by com.kingzcheung.xime.model.DefaultModelInstaller.waitingForWifiBytes.collectAsState()
    val updateState by com.kingzcheung.xime.update.AppUpdater.state.collectAsState()
    LaunchedEffect(Unit) { com.kingzcheung.xime.update.AppUpdater.checkIfDue(context) }
    val skippedUpdate by com.kingzcheung.xime.update.AppUpdater.skipped.collectAsState()
    val updatePrompt = rememberAppUpdatePrompt()
    AppUpdatePromptDialogs(updatePrompt)
    // 更新内容弹窗真弹出来了，就把该版本记成已看，键盘「设置」红点随之消掉（只记一次，不随重组重复写）。
    LaunchedEffect(updatePrompt.notesFor?.version) {
        updatePrompt.notesFor?.version?.let { com.kingzcheung.xime.update.AppUpdater.markUpdateBadgeSeen(context, it) }
    }
    // 轻量版没装好整句模型时首页顶上一行进度。
    val sentenceModel by com.kingzcheung.xime.model.SentenceModelGuarantee.status.collectAsState()
    LaunchedEffect(Unit) { com.kingzcheung.xime.model.SentenceModelGuarantee.ensure(context) }
    var showReleaseNotesNotice by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        showReleaseNotesNotice = withContext(Dispatchers.IO) { com.kingzcheung.xime.update.ReleaseNotes.shouldPromptNow(context) }
    }
    // 每月 1 号起第一次回到设置首页时，弹出刚结束的上一个自然月的月报：打字量够且该月没弹过才弹，
    // 弹过的年月记进偏好（SettingsPreferences.lastMonthlyReportShownYm），同一个月不会再弹。
    LaunchedEffect(resumeVisitTick) {
        if (resumeVisitTick <= 0) return@LaunchedEffect
        val report = withContext(Dispatchers.IO) {
            if (!TypingStats.isEnabled(context)) return@withContext null
            TypingMonthlyReportCalculator.autoPopupCandidate(
                stats = TypingStats.snapshot(context),
                todayEpochDay = TypingStats.today(),
                lastAutoShownYearMonthCode = SettingsPreferences.lastMonthlyReportShownYm(context),
            )
        } ?: return@LaunchedEffect
        SettingsPreferences.markMonthlyReportShown(context, report.yearMonthCode)
        autoMonthlyReportPopup = report
    }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeBottomDp = with(density) { imeBottomPx.toDp() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            MediumTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                actions = { TypingStatsTitleEntry { onNavigateToRoute(SettingsRoutes.TypingStats) } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    navigationIconContentColor = Color.Unspecified,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = Color.Unspecified
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.settingsGutterScroll(listState, scrollBehavior.nestedScrollConnection)
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp),
            // Keep drawing behind the transparent IME gutters. IME space belongs to
            // scroll content, not a clipped full-width viewport below the toolbar.
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = maxOf(innerPadding.calculateBottomPadding(), imeBottomDp) + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "search_bar") { SettingsSearchField(searchQuery, { searchQuery = it }) }
            com.kingzcheung.xime.model.SentenceModelGuarantee.noticeText(sentenceModel)?.let { notice ->
                item(key = "sentence_model_notice") {
                    SettingsSection(title = stringResource(R.string.section_model_download), searchKey = "模型下载", content = {
                        SettingsItem(
                            icon = Icons.TwoTone.CloudDownload,
                            title = "整句模型还没装好", searchKey = "整句模型还没装好",
                            subtitle = notice,
                            status = if (sentenceModel is com.kingzcheung.xime.model.SentenceModelGuarantee.Status.Downloading) "下载中" else "自动重试",
                            statusTone = SettingsStatusTone.WARNING,
                            // 点进模型管理看进度，也可以在那里改下完整或精简（下好切换为生效档，小模型保留）。
                            onClick = onNavigateToModelLocal
                        )
                    })
                }
            }
            if (waitingModelBytes > 0) item(key = "wifi_model") {
                SettingsSection(title = stringResource(R.string.section_model_download), searchKey = "模型下载", content = {
                    SettingsItem(
                        icon = Icons.TwoTone.CloudDownload,
                        title = stringResource(R.string.item_wait_wifi_title), searchKey = "等连上 Wi-Fi 再下载模型",
                        subtitle = stringResource(R.string.item_wait_wifi_summary, formatModelMegabytes(waitingModelBytes)),
                        status = stringResource(R.string.status_wait_wifi),
                        statusTone = SettingsStatusTone.WARNING,
                        onClick = { com.kingzcheung.xime.model.DefaultModelInstaller.allowMeteredDownload(context) }
                    )
                })
            }
            pendingUpdate(updateState)
                // 跳过的版本不在首页提示；已经开始下载的照常显示进度。
                ?.takeIf { updateState !is com.kingzcheung.xime.update.AppUpdateState.Available ||
                    !com.kingzcheung.xime.update.AppUpdater.isSkipped(it, skippedUpdate) }
                ?.let { release ->
                    item(key = "app_update") {
                        // 首页真的展示了更新提示，就把该版本记成已看，键盘「设置」红点随之消掉。
                        LaunchedEffect(release.version) {
                            com.kingzcheung.xime.update.AppUpdater.markUpdateBadgeSeen(context, release.version)
                        }
                        AppUpdateHomeNotice(updateState, release,
                            onShowNotes = { updatePrompt.notesFor = release },
                            onOpenAbout = onNavigateToAbout)
                    }
                }
            if (showReleaseNotesNotice) item(key = "release_notes_notice") {
                ReleaseNotesHomeNotice(
                    onOpen = {
                        showReleaseNotesNotice = false
                        onNavigateToRoute(SettingsRoutes.ReleaseNotes)
                    },
                    onDismiss = {
                        showReleaseNotesNotice = false
                        com.kingzcheung.xime.update.ReleaseNotes.markSeen(context)
                    },
                )
            }
            if (searchQuery.isNotBlank()) item(key = "search_results") {
                SettingsSearchResults(searchQuery) { entry ->
                    if (entry.target == SEARCH_TARGET_CUSTOM_LAYOUT) {
                        context.startActivity(Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java))
                    } else if (isKeyEditorTarget(entry.target)) openKeyEditorTarget(context, entry.target)
                    else onNavigateToRoute(entry.target)
                }
            }
            // 「配置选择」只在输入法还没启用或没选中时出现在最上面。
            if (!entryStatus.imeEnabled || !entryStatus.imeSelected) item(key = "ime_setup") {
                SettingsSection(title = stringResource(R.string.section_setup), searchKey = "配置选择", content = {
                    SettingsItem(
                        icon = Icons.TwoTone.AppSettingsAlt,
                        title = stringResource(R.string.item_enable_ime_title), searchKey = "启用输入法",
                        subtitle = stringResource(R.string.item_enable_ime_summary),
                        status = if (entryStatus.imeEnabled) stringResource(R.string.status_set) else stringResource(R.string.status_not_set),
                        statusTone = if (entryStatus.imeEnabled) SettingsStatusTone.OK else SettingsStatusTone.WARNING,
                        onClick = {
                            val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                            context.startActivity(intent)
                        }
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    SettingsItem(
                        icon = Icons.TwoTone.ToggleOn,
                        title = stringResource(R.string.item_select_ime_title), searchKey = "选择输入法",
                        subtitle = stringResource(R.string.item_select_ime_summary),
                        status = if (entryStatus.imeSelected) stringResource(R.string.status_set) else stringResource(R.string.status_not_set),
                        statusTone = if (entryStatus.imeSelected) SettingsStatusTone.OK else SettingsStatusTone.WARNING,
                        onClick = {
                            val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
                            imm.showInputMethodPicker()
                        }
                    )
                })
            }

            // 核心：交互式实时键盘预览画布（点四个真实分区直接进入对应分区设置页）
            item(key = "spatial_canvas") {
                SpatialHomeKeyboardCanvas(
                    context = context,
                    tick = prefRev,
                    inputSettings = inputSettings,
                    customStyle = customStyle,
                    onOpenZone = { zone -> onNavigateToRoute(SettingsRoutes.zone(zone.key)) },
                )
            }

            // 键盘下方双列紧凑卡片入口（保留 Cf 自有入口：智能联想、手写、按设备推荐配置等）
            item(key = "non_spatial_header") {
                Text(
                    text = "功能与系统",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }
            item(key = "module_grid") {
                val availableRelease = pendingUpdate(updateState)
                val modules = listOf(
                    HomeModuleItem(
                        icon = Icons.TwoTone.Language,
                        title = stringResource(R.string.item_languages_title),
                        subtitle = "双拼与中英规则",
                        onClick = onNavigateToLanguages,
                    ),
                    HomeModuleItem(
                        icon = Icons.AutoMirrored.TwoTone.MenuBook,
                        title = stringResource(R.string.item_dictionary_title),
                        subtitle = "短语与查词",
                        onClick = onNavigateToDictionary,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.AutoAwesome,
                        title = stringResource(R.string.item_prediction_title),
                        subtitle = "联想、纠错与学习",
                        onClick = onNavigateToSmartPrediction,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.GraphicEq,
                        title = "语音输入",
                        subtitle = if (entryStatus.sttEnabled) "已启用听写" else "离线与在线",
                        onClick = onNavigateToSpeechToText,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.Draw,
                        title = stringResource(R.string.item_handwriting_title),
                        subtitle = "手写输入与训练",
                        onClick = { onNavigateToRoute(SettingsRoutes.Handwriting) },
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.ContentPaste,
                        title = stringResource(R.string.item_clipboard_title),
                        subtitle = "面板与同步",
                        onClick = onNavigateToClipboard,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.KeyboardAlt,
                        title = stringResource(R.string.item_hardware_title),
                        subtitle = if (entryStatus.keyboardConnected) "实体键盘已连" else "外接与蓝牙",
                        subtitleHighlightColor = if (entryStatus.keyboardConnected) {
                            val dark = MaterialTheme.colorScheme.background.red * 0.299f +
                                MaterialTheme.colorScheme.background.green * 0.587f +
                                MaterialTheme.colorScheme.background.blue * 0.114f < 0.5f
                            if (dark) Color(0xFF64B5F6) else Color(0xFF1976D2)
                        } else null,
                        onClick = onNavigateToHardwareKeyboard,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.Storefront,
                        title = stringResource(R.string.item_extensions_title),
                        subtitle = "方案与插件",
                        onClick = onNavigateToMarket,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.CalendarMonth,
                        title = "打字月报",
                        subtitle = "月度回顾与分享长图",
                        onClick = { onNavigateToRoute(SettingsRoutes.TypingMonthlyReport) },
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.Storage,
                        title = "存储空间",
                        subtitle = "空间占用与清理",
                        onClick = { onNavigateToRoute(SettingsRoutes.StorageSpace) },
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.Backup,
                        title = "备份与配置包",
                        subtitle = "整机与分享",
                        onClick = onNavigateToBackup,
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.Tune,
                        title = "按设备推荐配置",
                        subtitle = "检测设备并选方案",
                        onClick = { onNavigateToRoute(SettingsRoutes.SetupGuide) },
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.MoreHoriz,
                        title = stringResource(R.string.item_other_title),
                        subtitle = "性能与语言",
                        onClick = { onNavigateToRoute(SettingsRoutes.Other) },
                    ),
                    HomeModuleItem(
                        icon = Icons.TwoTone.Info,
                        title = stringResource(R.string.item_about_title),
                        subtitle = when {
                            availableRelease != null -> "发现 ${availableRelease.version}"
                            else -> "版本与鸣谢"
                        },
                        onClick = onNavigateToAbout,
                    ),
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    modules.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { mod ->
                                HomeModuleCard(item = mod, modifier = Modifier.weight(1f).fillMaxHeight())
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    autoMonthlyReportPopup?.let { report ->
        TypingMonthlyReportPopupDialog(
            report = report,
            onDismiss = { autoMonthlyReportPopup = null },
            onOpenFullHistory = {
                autoMonthlyReportPopup = null
                onNavigateToRoute(SettingsRoutes.TypingMonthlyReport)
            },
        )
    }
}

/** 首页入口右侧的状态：输入法启用/选中、实体键盘连接、当前主题。 */
internal data class MainEntryStatus(
    val imeEnabled: Boolean = false,
    val imeSelected: Boolean = false,
    val keyboardConnected: Boolean = false,
    val themeName: String = "",
    val sttEnabled: Boolean = false,
)

internal fun readMainEntryStatus(context: android.content.Context): MainEntryStatus {
    val input = context.getSystemService(android.content.Context.INPUT_SERVICE) as? android.hardware.input.InputManager
    val devices: List<android.view.InputDevice> =
        input?.let { manager -> manager.inputDeviceIds.map { id -> manager.getInputDevice(id) }.filterNotNull() }.orEmpty()
    val theme = com.kingzcheung.xime.ui.theme.KeyboardThemes.getThemeById(SettingsPreferences.getKeyboardTheme(context)).name
    val glass = com.kingzcheung.xime.settings.FrostedGlassPreferences.read(context).enabled
    return MainEntryStatus(
        imeEnabled = isCyimeEnabled(context),
        imeSelected = isCyimeSelected(context),
        keyboardConnected = com.kingzcheung.xime.service.hasPhysicalTextKeyboard(devices,
            com.kingzcheung.xime.settings.HardwareKeyboardPreferences.typedKeyboards(context)),
        themeName = if (glass) context.getString(R.string.status_glass_suffix, theme) else theme,
        sttEnabled = SettingsPreferences.isSttEnabled(context),
    )
}

/** 下载提示里的大小：和模型管理里写的 MB 一样按 1024 × 1024 字节算，取整。 */
internal fun formatModelMegabytes(bytes: Long): String = "${(bytes + 524_288) / 1_048_576} MB"

/** 首页双列入口卡片的一项（摘 Cj SettingsMainScreen.kt:712-810，去掉赞助红标一类）。 */
private data class HomeModuleItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val subtitleHighlightColor: Color? = null,
    val onClick: () -> Unit,
)

@Composable
private fun HomeModuleCard(
    item: HomeModuleItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = item.onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (item.subtitleHighlightColor != null) FontWeight.Medium else FontWeight.Normal,
                    color = item.subtitleHighlightColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 标题栏右边一行小字：今天打了多少字，点进打字统计。关掉统计后不显示。 */
@androidx.compose.runtime.Composable
private fun TypingStatsTitleEntry(onClick: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var summary by remember { mutableStateOf<com.kingzcheung.xime.stats.TypingStatsData?>(null) }
    LaunchedEffect(lifecycle) {
        // 从统计页关掉后回到首页要跟着变，所以每次回到前台都重读一次。
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            summary = if (!com.kingzcheung.xime.stats.TypingStats.isEnabled(context)) null
                else withContext(Dispatchers.IO) { com.kingzcheung.xime.stats.TypingStats.snapshot(context) }
        }
    }
    val stats = summary ?: return
    val today = com.kingzcheung.xime.stats.TypingStats.today()
    TextButton(onClick = onClick) {
        Text("今天 ${com.kingzcheung.xime.stats.TypingStatsText.count(stats.chars(today))} 字",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
    }
}
