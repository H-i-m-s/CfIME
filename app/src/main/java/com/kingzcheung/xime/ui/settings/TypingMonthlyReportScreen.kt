package com.kingzcheung.xime.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.CalendarMonth
import androidx.compose.material.icons.twotone.Schedule
import androidx.compose.material.icons.twotone.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.stats.TypingMonthlyReport
import com.kingzcheung.xime.stats.TypingMonthlyReportCalculator
import com.kingzcheung.xime.stats.TypingStats
import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * 输入法打字月报页：
 * - 纯本机按日计数汇总，不联网、不记录任何输入文字；
 * - 月份切换，也可从设置首页每月 1 号起的自动弹窗进来（见 [TypingMonthlyReportPopupDialog]）；
 * - 分享长图只有统计数字。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypingMonthlyReportScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val todayEpochDay = remember { TypingStats.today() }
    var stats by remember { mutableStateOf<TypingStatsData?>(null) }
    var sharing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        stats = withContext(Dispatchers.IO) { TypingStats.snapshot(context) }
    }

    val loadedStats = stats ?: TypingStatsData()
    val months = remember(loadedStats, todayEpochDay) {
        TypingMonthlyReportCalculator.availableMonths(loadedStats, todayEpochDay)
    }
    val defaultSelection = remember(months, todayEpochDay) {
        val today = LocalDate.ofEpochDay(todayEpochDay.toLong())
        val prevYm = YearMonth.of(today.year, today.monthValue).minusMonths(1)
        val prevPair = prevYm.year to prevYm.monthValue
        val prevReport = TypingMonthlyReportCalculator.build(loadedStats, prevPair.first, prevPair.second, todayEpochDay)
        if (prevReport.totalChars >= TypingMonthlyReportCalculator.BANNER_MIN_CHARS && prevPair in months) {
            prevPair
        } else {
            months.first()
        }
    }
    var selectedYm by remember(defaultSelection) { mutableStateOf(defaultSelection) }
    val report = remember(loadedStats, selectedYm, todayEpochDay) {
        TypingMonthlyReportCalculator.build(loadedStats, selectedYm.first, selectedYm.second, todayEpochDay)
    }

    // 主动打开查看上月完整月报时记下已读，后续不再自动弹同一个月
    LaunchedEffect(report.yearMonthCode, report.isCurrentMonth) {
        if (!report.isCurrentMonth) {
            SettingsPreferences.markMonthlyReportShown(context, report.yearMonthCode)
        }
    }

    val shareColors = reportShareColors()

    fun shareMonthlyCard() {
        if (sharing) return
        sharing = true
        scope.launch {
            runCatching {
                val uri = withContext(Dispatchers.IO) {
                    TypingMonthlyReportShare.writeCard(context, report, BuildConfig.VERSION_NAME, shareColors)
                }
                TypingMonthlyReportShare.shareCard(context, uri, report)
            }.onFailure {
                Toast.makeText(context, "生成分享图失败，请稍后重试", Toast.LENGTH_SHORT).show()
            }
            sharing = false
        }
    }

    Scaffold(
        modifier = Modifier.testTag("typing-monthly-report"),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("打字月报", modifier = Modifier.settingsSearchAnchor("打字月报")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = ::shareMonthlyCard,
                        enabled = !sharing && report.totalChars > 0L,
                    ) {
                        Icon(Icons.TwoTone.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("分享长图")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                months.forEach { (y, m) ->
                    val today = LocalDate.ofEpochDay(todayEpochDay.toLong())
                    val isCur = today.year == y && today.monthValue == m
                    val label = if (isCur) "${y}年${m}月(本月)" else "${y}年${m}月"
                    FilterChip(
                        selected = selectedYm.first == y && selectedYm.second == m,
                        onClick = { selectedYm = y to m },
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }

            TypingMonthlyReportBody(
                report = report,
                sharing = sharing,
                onShare = ::shareMonthlyCard,
            )
        }
    }
}

@Composable
private fun reportShareColors(): TypingStatsShare.CardColors = TypingStatsShare.CardColors(
    background = MaterialTheme.colorScheme.surface.toArgb(),
    onBackground = MaterialTheme.colorScheme.onSurface.toArgb(),
    muted = MaterialTheme.colorScheme.onSurfaceVariant.toArgb(),
    accent = MaterialTheme.colorScheme.primary.toArgb(),
)

/**
 * 每月 1 号起首次进入设置时主动弹出的月报全尺寸弹窗（关闭只记该月月报已看过）。
 */
@Composable
internal fun TypingMonthlyReportPopupDialog(
    report: TypingMonthlyReport,
    onDismiss: () -> Unit,
    onOpenFullHistory: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }

    val shareColors = reportShareColors()

    fun shareMonthlyCard() {
        if (sharing) return
        sharing = true
        scope.launch {
            runCatching {
                val uri = withContext(Dispatchers.IO) {
                    TypingMonthlyReportShare.writeCard(context, report, BuildConfig.VERSION_NAME, shareColors)
                }
                TypingMonthlyReportShare.shareCard(context, uri, report)
            }.onFailure {
                Toast.makeText(context, "生成分享图失败，请稍后重试", Toast.LENGTH_SHORT).show()
            }
            sharing = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 22.dp)
                .testTag("typing-monthly-report-popup"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.TwoTone.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "${report.month} 月打字月报",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            onDismiss()
                            onOpenFullHistory()
                        }) {
                            Text("查看往期", style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "关闭")
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TypingMonthlyReportBody(
                        report = report,
                        sharing = sharing,
                        onShare = ::shareMonthlyCard,
                    )
                }
            }
        }
    }
}

@Composable
private fun TypingMonthlyReportBody(
    report: TypingMonthlyReport,
    sharing: Boolean,
    onShare: () -> Unit,
) {
    // 核心总览（称号 + 字数 + 环比 + 连续打卡）
    MonthlyHeroCard(report)

    // 每日打字节奏柱图
    MonthlyDailyChartCard(report)

    // 星期分布柱图（周一到周日）
    MonthlyWeekdayCard(report)

    // 效率、码长、专注时长与省力账单
    MonthlyEfficiencyAndSavingsSection(report)

    // 第二层：本月 24 小时作息画像（老月份无分桶时自动隐藏）
    if (report.hourlyChars.isNotEmpty()) {
        MonthlyChronotypeCard(report)
    }

    // 第二层：本月输入方式占比条
    if (report.sourceBreakdown.isNotEmpty()) {
        MonthlySourceBreakdownCard(report)
    }

    // 第二层：本月最爱按错的键 & 纠错类型分布
    if (report.fixBreakdown.isNotEmpty() || report.topWrongPairs.isNotEmpty()) {
        MonthlyCorrectionDetailsCard(report)
    }

    // 长图分享按钮
    FilledTonalButton(
        onClick = onShare,
        enabled = !sharing && report.totalChars > 0L,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.TwoTone.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (sharing) "正在生成分享图…" else "生成本月打字长图分享")
    }

    SettingsNote("月报全部由本机计数生成，不记录任何输入内容，不上传服务器。")

    Spacer(Modifier.height(10.dp))
}

@Composable
private fun MonthlyHeroCard(report: TypingMonthlyReport) {
    val mom = remember(report) { TypingMonthlyReportCalculator.momDeltaLabel(report.totalChars, report.prevMonthChars) }
    val momStory = remember(report) { TypingMonthlyReportCalculator.momStorySentence(report.totalChars, report.prevMonthChars) }
    val equivalent = remember(report.totalChars) { TypingMonthlyReportCalculator.equivalentSentence(report.totalChars) }
    val persona = remember(report) { TypingMonthlyReportCalculator.monthlyPersona(report) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.TwoTone.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = report.shortHeadline,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = TypingMonthlyReportCalculator.formatCount(report.totalChars),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "字",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
                if (mom != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Text(
                            text = mom,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // 称号徽章放在大字数正下方，右边跟一句人设点评
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.TwoTone.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = persona.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Text(
                    text = persona.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = equivalent,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (momStory != null) {
                Text(
                    text = momStory,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "活跃 ${report.activeDays}/${report.daysInPeriod} 天",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "日均 ${TypingMonthlyReportCalculator.formatCount(report.avgCharsPerActiveDay)} 字",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (report.longestStreakInMonth > 0) {
                    Text(
                        text = "最长连打 ${report.longestStreakInMonth} 天",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyDailyChartCard(report: TypingMonthlyReport) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outlineVariant
    val maxDay = remember(report.dailyChars) { (report.dailyChars.maxOrNull() ?: 0L).coerceAtLeast(1L) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "每日打字节奏",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (report.bestDayOfMonth != null && report.bestDayChars > 0L) {
                    Text(
                        text = "峰值 ${report.month}月${report.bestDayOfMonth}日 (${TypingMonthlyReportCalculator.formatCount(report.bestDayChars)} 字)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp),
            ) {
                val n = report.dailyChars.size.coerceAtLeast(1)
                val gap = 3.dp.toPx()
                val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
                val minH = 3.dp.toPx()
                report.dailyChars.forEachIndexed { idx, chars ->
                    val ratio = chars.toFloat() / maxDay.toFloat()
                    val h = if (chars > 0L) (size.height * ratio).coerceAtLeast(6.dp.toPx()) else minH
                    val x = idx * (barW + gap)
                    val isPeak = report.bestDayOfMonth != null && idx + 1 == report.bestDayOfMonth && chars > 0L
                    drawRoundRect(
                        color = when {
                            isPeak -> accent
                            chars > 0L -> accent.copy(alpha = 0.55f)
                            else -> muted.copy(alpha = 0.45f)
                        },
                        topLeft = Offset(x, size.height - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("1 日", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("15 日", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${report.dailyChars.size} 日", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TypingMonthlyReportCalculator.peakDayStory(report)?.let { story ->
                Text(
                    text = story,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonthlyWeekdayCard(report: TypingMonthlyReport) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outlineVariant
    val maxVal = remember(report.weekdayChars) { (report.weekdayChars.maxOrNull() ?: 0L).coerceAtLeast(1L) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "星期分布",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                report.busiestWeekdayIndex?.let { idx ->
                    Text(
                        text = "${TypingMonthlyReportCalculator.weekdayName(idx)}最爱打字",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(84.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                report.weekdayChars.forEachIndexed { idx, chars ->
                    val isPeak = idx == report.busiestWeekdayIndex && chars > 0L
                    val fraction = if (chars > 0L) (chars.toFloat() / maxVal.toFloat()).coerceIn(0.14f, 1f) else 0.06f
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height((58f * fraction).dp)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(
                                    when {
                                        isPeak -> accent
                                        chars > 0L -> accent.copy(alpha = 0.48f)
                                        else -> muted.copy(alpha = 0.45f)
                                    },
                                ),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = TypingMonthlyReportCalculator.weekdayName(idx).removePrefix("周"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Normal,
                            color = if (isPeak) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            TypingMonthlyReportCalculator.weekdayContrastSentence(report)?.let { contrast ->
                Text(
                    text = contrast,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonthlyEfficiencyAndSavingsSection(report: TypingMonthlyReport) {
    val speedValue = report.avgSpeed?.let { "$it 字/分" } ?: "—"
    val firstPickValue = report.firstPickRate?.let { "${"%.1f".format(it * 100)}%" } ?: "—"
    val kpcValue = report.keysPerChar?.let { "${"%.2f".format(it)} 键/字" } ?: "—"
    val deleteRateValue = report.deleteRate?.let { "${"%.1f".format(it * 100)}%" } ?: "—"
    val durationValue = TypingMonthlyReportCalculator.formatDuration(report.activeMs)
    val keysCaption = if (report.totalKeys > 0L) "累计敲击 ${TypingMonthlyReportCalculator.formatCount(report.totalKeys)} 下" else "连续打字专注时长"
    val distanceValue = TypingMonthlyReportCalculator.fingerDistanceValue(report.totalKeys)
    val distanceCaption = TypingMonthlyReportCalculator.fingerDistanceCaption(report.totalKeys)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MonthlyStatTile("平均手速", speedValue, "连续打字净速度", modifier = Modifier.weight(1f).fillMaxHeight())
            MonthlyStatTile("首选命中率", firstPickValue, "一打即中第一候选", modifier = Modifier.weight(1f).fillMaxHeight())
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MonthlyStatTile("平均码长", kpcValue, "每字平均按键次数", modifier = Modifier.weight(1f).fillMaxHeight())
            MonthlyStatTile("回删率", deleteRateValue, "删除键占总按键比", modifier = Modifier.weight(1f).fillMaxHeight())
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MonthlyStatTile("专注打字时长", durationValue, keysCaption, modifier = Modifier.weight(1f).fillMaxHeight())
            MonthlyStatTile("指尖运动量", distanceValue, distanceCaption, modifier = Modifier.weight(1f).fillMaxHeight())
        }

        // 省力账单通栏卡片，和每日节奏/星期分布同一种格式
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "省力账单",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "少敲 ${TypingMonthlyReportCalculator.formatCount(report.savedKeystrokesEstimate)} 下",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MonthlySavingsChip("纠错救回", "${TypingMonthlyReportCalculator.formatCount(report.corrections)} 次", Modifier.weight(1f))
                    MonthlySavingsChip("联想补全", "${TypingMonthlyReportCalculator.formatCount(report.assocChars)} 字", Modifier.weight(1f))
                    MonthlySavingsChip("剪贴板粘贴", "${TypingMonthlyReportCalculator.formatCount(report.pastedChars)} 字", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MonthlyChronotypeCard(report: TypingMonthlyReport) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outlineVariant
    val maxHour = remember(report.hourlyChars) { (report.hourlyChars.maxOrNull() ?: 0L).coerceAtLeast(1L) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.TwoTone.Schedule, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text("24 小时作息画像", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                report.chronotypeLabel?.let { tag ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(76.dp)) {
                val n = 24
                val gap = 3.dp.toPx()
                val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
                report.hourlyChars.take(24).forEachIndexed { h, chars ->
                    val ratio = chars.toFloat() / maxHour.toFloat()
                    val bh = if (chars > 0L) (size.height * ratio).coerceAtLeast(5.dp.toPx()) else 2.dp.toPx()
                    val x = h * (barW + gap)
                    val isPeak = h == report.peakHour && chars > 0L
                    drawRoundRect(
                        color = when {
                            isPeak -> accent
                            chars > 0L -> accent.copy(alpha = 0.55f)
                            else -> muted.copy(alpha = 0.4f)
                        },
                        topLeft = Offset(x, size.height - bh),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0 点", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("6 点", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("12 点", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("18 点", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = report.peakHour?.let { "高峰 ${it} 点" } ?: "23 点",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthlySourceBreakdownCard(report: TypingMonthlyReport) {
    val total = remember(report.sourceBreakdown) { report.sourceBreakdown.sumOf { it.second }.coerceAtLeast(1L) }
    val palette = listOf(
        Color(0xFF2563EB),
        Color(0xFF059669),
        Color(0xFFD97706),
        Color(0xFF7C3AED),
        Color(0xFFDB2777),
        Color(0xFF0891B2),
        Color(0xFF6B7280),
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("本月输入方式占比", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(999.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                report.sourceBreakdown.forEachIndexed { idx, (_, chars) ->
                    val weight = (chars.toFloat() / total.toFloat()).coerceAtLeast(0.02f)
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .fillMaxSize()
                            .background(palette[idx % palette.size]),
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                report.sourceBreakdown.forEachIndexed { idx, (source, chars) ->
                    val pct = (chars * 100.0 / total).let { if (it < 1.0) "<1%" else "${it.toInt()}%" }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(palette[idx % palette.size]),
                        )
                        Text(
                            text = "${source.label} $pct",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthlyCorrectionDetailsCard(report: TypingMonthlyReport) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("本月手滑与纠错记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            TypingMonthlyReportCalculator.topWrongPairStory(report)?.let { story ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = story,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }
            if (report.fixBreakdown.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    report.fixBreakdown.forEach { (fix, count) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        ) {
                            Text(
                                text = "${fix.label} ${TypingMonthlyReportCalculator.formatCount(count)} 次",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            if (report.topWrongPairs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "最容易按错的键（都已被 CfIME 兜住）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    report.topWrongPairs.forEachIndexed { idx, (typed, intended, count) ->
                        val desc = if (typed == intended) {
                            "第 ${idx + 1} 名：多按了「${typed.uppercaseChar()}」键（$count 次）"
                        } else {
                            "第 ${idx + 1} 名：想按「${intended.uppercaseChar()}」按成「${typed.uppercaseChar()}」（$count 次）"
                        }
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthlySavingsChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun MonthlyStatTile(
    title: String,
    value: String,
    caption: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 月报长图分享（纯数据，只有统计数字）。
 */
internal object TypingMonthlyReportShare {
    private const val DIR = "stats_share"

    fun writeCard(
        context: Context,
        report: TypingMonthlyReport,
        version: String,
        colors: TypingStatsShare.CardColors,
    ): Uri {
        val bitmap = render(report, version, colors)
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, "typing-monthly-${report.yearMonthCode}.png")
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun shareCard(context: Context, uri: Uri, report: TypingMonthlyReport) {
        val badge = TypingMonthlyReportCalculator.monthlyBadge(report)
        val summary = buildString {
            append("${report.headline}（$badge）：共打出 ${TypingMonthlyReportCalculator.formatCount(report.totalChars)} 字")
            if (report.corrections > 0L) append("，纠错救回 ${report.corrections} 次")
            report.avgSpeed?.let { append("，平均手速 $it 字/分") }
            append("。")
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, summary)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "分享打字月报").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun render(
        report: TypingMonthlyReport,
        version: String,
        colors: TypingStatsShare.CardColors,
    ): Bitmap {
        val width = 1080
        val height = 1320
        val pad = 72f
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val textIsLight = android.graphics.Color.luminance(colors.onBackground) > 0.5f
        canvas.drawColor(if (textIsLight) 0xFF1C1B1F.toInt() else 0xFFFFFFFF.toInt())
        canvas.drawColor(colors.background)

        val titlePaint = makePaint(colors.accent, 38f, bold = true)
        val badgePaint = makePaint(colors.accent, 32f, bold = true)
        val heroPaint = makePaint(colors.onBackground, 108f, bold = true)
        val unitPaint = makePaint(colors.muted, 40f)
        val bodyPaint = makePaint(colors.muted, 32f)
        val cardTitlePaint = makePaint(colors.muted, 28f)
        val cardValPaint = makePaint(colors.onBackground, 48f, bold = true)
        val accentValPaint = makePaint(colors.accent, 48f, bold = true)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.accent }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.muted; alpha = 45 }
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (textIsLight) 0xFF282A30.toInt() else 0xFFF3F4F8.toInt()
        }

        var y = pad + 42f
        val persona = TypingMonthlyReportCalculator.monthlyPersona(report)
        canvas.drawText(report.shortHeadline, pad, y, titlePaint)
        canvas.drawText(persona.badge, width - pad - badgePaint.measureText(persona.badge), y, badgePaint)

        y += 116f
        val countStr = TypingMonthlyReportCalculator.formatCount(report.totalChars)
        canvas.drawText(countStr, pad, y, heroPaint)
        canvas.drawText(" 字", pad + heroPaint.measureText(countStr) + 8f, y - 6f, unitPaint)
        y += 48f
        canvas.drawText(persona.tagline, pad, y, bodyPaint)
        y += 44f
        canvas.drawText(TypingMonthlyReportCalculator.equivalentSentence(report.totalChars), pad, y, bodyPaint)
        y += 44f
        val activeLine = buildString {
            append("活跃 ${report.activeDays}/${report.daysInPeriod} 天")
            if (report.longestStreakInMonth > 0) append("  |  最长连打 ${report.longestStreakInMonth} 天")
            TypingMonthlyReportCalculator.momDeltaLabel(report.totalChars, report.prevMonthChars)?.let {
                append("  |  $it")
            }
        }
        canvas.drawText(activeLine, pad, y, bodyPaint)

        // 每日柱状图
        y += 46f
        val chartTop = y
        val chartH = 190f
        val chartW = width - pad * 2
        val n = report.dailyChars.size.coerceAtLeast(1)
        val maxDay = (report.dailyChars.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val gap = 8f
        val barW = ((chartW - gap * (n - 1)) / n).coerceAtLeast(6f)
        report.dailyChars.forEachIndexed { idx, c ->
            val h = if (c > 0L) (chartH * c / maxDay).coerceAtLeast(14f) else 8f
            val x = pad + idx * (barW + gap)
            val isPeak = report.bestDayOfMonth != null && idx + 1 == report.bestDayOfMonth && c > 0L
            val paint = if (c > 0L) {
                barPaint.apply { alpha = if (isPeak) 255 else 150 }
            } else trackPaint
            canvas.drawRoundRect(RectF(x, chartTop + chartH - h, x + barW, chartTop + chartH), barW / 2f, barW / 2f, paint)
        }
        y = chartTop + chartH + 46f

        // 2x3 指标卡
        val cardGap = 24f
        val cardW = (chartW - cardGap) / 2f
        val cardH = 136f
        val tiles = listOf(
            Triple("平均手速", report.avgSpeed?.let { "$it 字/分" } ?: "—", false),
            Triple("首选命中率", report.firstPickRate?.let { "${"%.1f".format(it * 100)}%" } ?: "—", false),
            Triple("平均码长", report.keysPerChar?.let { "${"%.2f".format(it)} 键/字" } ?: "—", false),
            Triple("专注时长", TypingMonthlyReportCalculator.formatDuration(report.activeMs), false),
            Triple("悄悄救回错按", "${TypingMonthlyReportCalculator.formatCount(report.corrections)} 次", report.corrections > 0L),
            Triple(
                "省力账单",
                "少敲 ${TypingMonthlyReportCalculator.formatCount(report.savedKeystrokesEstimate)} 下",
                report.savedKeystrokesEstimate > 0L,
            ),
        )
        tiles.forEachIndexed { i, (label, value, highlight) ->
            val col = i % 2
            val row = i / 2
            val left = pad + col * (cardW + cardGap)
            val top = y + row * (cardH + cardGap)
            canvas.drawRoundRect(RectF(left, top, left + cardW, top + cardH), 22f, 22f, cardBgPaint)
            canvas.drawText(label, left + 26f, top + 46f, cardTitlePaint)
            canvas.drawText(value, left + 26f, top + 106f, if (highlight) accentValPaint else cardValPaint)
        }

        // 页脚（若当月有作息/主输入方式分桶，顺手补一句亮点标签）
        val highlightLine = buildList {
            report.chronotypeLabel?.let { add("作息：$it") }
            report.busiestWeekdayIndex?.let { add("最忙：${TypingMonthlyReportCalculator.weekdayName(it)}") }
            report.sourceBreakdown.firstOrNull()?.let { add("主力：${it.first.label}") }
        }.joinToString("  |  ")
        if (highlightLine.isNotEmpty()) {
            canvas.drawText(highlightLine, pad, height - pad - 54f, titlePaint)
        }
        canvas.drawText(
            "仅含本机统计数字，不含输入内容 | CfIME $version",
            pad,
            height - pad,
            bodyPaint,
        )
        return bitmap
    }

    private fun makePaint(color: Int, size: Float, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}
