package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.QueryStats
import androidx.compose.material.icons.twotone.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.kingzcheung.xime.ui.i18n.Text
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.stats.TypingStats
import com.kingzcheung.xime.stats.TypingStatsCombo
import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.stats.TypingStatsData.Day
import com.kingzcheung.xime.stats.TypingStatsMode
import com.kingzcheung.xime.stats.TypingStatsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 打字统计（设置首页「智能」组或标题栏右边的小字进来）：今天、每天、时段、效率、纠错、趣味换算。
 * 只读本机计数，不联网、不记文字；卡片用 [SettingsSection]，跟着主题和玻璃走。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypingStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var data by remember { mutableStateOf<TypingStatsData?>(null) }
    var enabled by remember { mutableStateOf(TypingStats.isEnabled(context)) }
    LaunchedEffect(Unit) { data = withContext(Dispatchers.IO) { TypingStats.snapshot(context) } }
    val today = remember { TypingStats.today() }
    var mode by remember { mutableStateOf(TypingStatsMode.ALL) }

    Scaffold(modifier = Modifier.testTag("typing-stats"), containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text("打字统计") }, navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val stats = data ?: TypingStatsData()
            TodayCard(stats, today, mode) { mode = mode.next() }
            DailyCard(stats, today, mode)
            HoursCard(stats, mode)
            EfficiencyCard(stats, mode)
            ComboSpeedCard(stats, mode)
            if (mode != TypingStatsMode.VOICE) CorrectionCard(stats)
            FunCard(stats, mode)
            SettingsSection(title = "设置", content = {
                SettingsToggleItem(Icons.TwoTone.QueryStats, "记录打字统计", "关闭后停止计数，已有数据保留",
                    checked = enabled, onCheckedChange = { enabled = it; TypingStats.setEnabled(context, it) },
                    costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.TYPING_STATS)
            })
            SettingsNote("只在本机计数，不记录输入内容，不联网。密码框和无痕模式不计数。")
        }
    }
}

// ---------- 卡片 ----------

@Composable
private fun TodayCard(stats: TypingStatsData, today: Int, mode: TypingStatsMode, onCycleMode: () -> Unit) {
    val cumulative = stats.cumulativeChars(mode)
    val title = TypingStatsText.titleFor(cumulative)
    SettingsSection(title = "今天", content = {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(TypingStatsText.count(stats.chars(today, mode)), fontSize = 44.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary, lineHeight = 46.sp)
                        Text(" 字", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    TypingStatsText.nextTitle(cumulative)?.let { (next, left) ->
                        Text("距「${next.name}」还差 ${TypingStatsText.count(left)} 字", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    ModePill(mode, onCycleMode)
                    Spacer(Modifier.height(12.dp))
                    Text("${title.badge} ${title.name}", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == TypingStatsMode.VOICE) {
                    MiniStat(stats.voiceSpeed(today)?.toString() ?: "—", "语速 字/分", Modifier.weight(1f))
                    MiniStat(formatDuration(stats.voiceMs(today)), "今日录音", Modifier.weight(1f))
                    MiniStat("${stats.streak(mode, today)}", "连续天数", Modifier.weight(1f))
                    MiniStat(TypingStatsText.count(cumulative), "累计语音", Modifier.weight(1f))
                } else {
                    MiniStat(stats.speed(today)?.toString() ?: "—", "速度 字/分", Modifier.weight(1f))
                    MiniStat(stats.bestSpeed.takeIf { it > 0 }?.toString() ?: "—", "最快 字/分", Modifier.weight(1f))
                    MiniStat("${stats.streak(mode, today)}", "连续天数", Modifier.weight(1f))
                    MiniStat(TypingStatsText.count(cumulative), "累计字数", Modifier.weight(1f))
                }
            }
        }
    })
}

/** 右上角的「全部 / 打字 / 语音」小药丸，点一下换下一个视图。 */
@Composable
private fun ModePill(mode: TypingStatsMode, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50))
        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(mode.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 4.dp))
        Icon(Icons.TwoTone.SwapHoriz, "切换统计视图", tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun MiniStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
        .padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun DailyCard(stats: TypingStatsData, today: Int, mode: TypingStatsMode) {
    var year by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    SettingsSection(title = "每日字数", content = {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("近 30 天", !year) { year = false }
                Pill("全年", year) { year = true }
            }
            Spacer(Modifier.height(12.dp))
            if (!year) {
                val values = (29 downTo 0).map { stats.chars(today - it, mode) }
                val max = values.max().coerceAtLeast(1)
                Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                    val gap = 3.dp.toPx()
                    val w = (size.width - gap * 29) / 30
                    values.forEachIndexed { i, v ->
                        val h = if (v == 0L) 2.dp.toPx() else (size.height * v / max).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(if (v == 0L) empty else accent, Offset(i * (w + gap), size.height - h), Size(w, h),
                            CornerRadius(2.dp.toPx()))
                    }
                }
                AxisLabels(listOf("30 天前", "今天"))
                Text("单日最高 ${TypingStatsText.count(stats.bestDayCharsFor(mode))} 字", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            } else {
                // 像日历一样一列一周：53 列 × 7 行，最右一列是这周，颜色越深打得越多。
                val weekday = Math.floorMod(today + 3, 7) // 1970-01-01 是星期四；0 = 星期一
                val start = today - weekday - 52 * 7
                val max = (start..today).maxOf { stats.chars(it, mode) }.coerceAtLeast(1)
                Canvas(Modifier.fillMaxWidth().aspectRatio(53f / 7f)) {
                    val gap = 1.5.dp.toPx()
                    val cell = (size.width - gap * 52) / 53
                    for (d in start..today) {
                        val col = (d - start) / 7
                        val row = (d - start) % 7
                        val v = stats.chars(d, mode)
                        val color = if (v == 0L) empty else accent.copy(alpha = 0.25f + 0.75f * v / max)
                        drawRoundRect(color, Offset(col * (cell + gap), row * (cell + gap)), Size(cell, cell),
                            CornerRadius(1.5.dp.toPx()))
                    }
                }
                AxisLabels(listOf("一年前", "本周"))
                val activeDays = (start..today).count { stats.chars(it, mode) > 0 }
                Text("近一年活跃 $activeDays 天", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
    })
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp))
}

@Composable
private fun AxisLabels(labels: List<String>) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun HoursCard(stats: TypingStatsData, mode: TypingStatsMode) {
    val accent = MaterialTheme.colorScheme.tertiary
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val values = stats.hoursFor(mode)
    val peak = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0 }
    SettingsSection(title = "时段分布", content = {
        Column(Modifier.padding(16.dp)) {
            val max = values.max().coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(56.dp)) {
                val gap = 2.dp.toPx()
                val w = (size.width - gap * 23) / 24
                values.forEachIndexed { i, v ->
                    val h = if (v == 0L) 2.dp.toPx() else (size.height * v / max).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(if (v == 0L) empty else accent, Offset(i * (w + gap), size.height - h), Size(w, h),
                        CornerRadius(2.dp.toPx()))
                }
            }
            AxisLabels(listOf("0 点", "6", "12", "18", "23 点"))
            if (peak != null) Text("高峰 $peak:00–${peak + 1}:00", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    })
}

/** 比例条上的一格：名字、字数、取色下标（[sourceColors] 里的位置，超出时循环）。 */
private data class Slice(val label: String, val chars: Long, val colorIndex: Int)

/** 效率卡：全部看得全部指标，打字只看键盘指标，语音只看语音指标；下面一条比例条跟着变。 */
@Composable
private fun EfficiencyCard(stats: TypingStatsData, mode: TypingStatsMode) {
    val colors = sourceColors()
    val slices = when (mode) {
        TypingStatsMode.ALL -> TypingStatsData.Source.entries.mapIndexed { i, s -> Slice(s.label, stats.sources[i], i) }
        TypingStatsMode.TYPING -> TypingStatsData.Source.entries.mapIndexedNotNull { i, s ->
            if (s == TypingStatsData.Source.VOICE) null else Slice(s.label, stats.sources[i], i)
        }
        // 语音按来源分：本地、云端，插件往后排，颜色按顺序循环。
        TypingStatsMode.VOICE -> stats.voiceRouteList().mapIndexed { i, r -> Slice(r.label, r.chars, i) }
    }
    SettingsSection(title = "效率", content = {
        Column(Modifier.padding(16.dp)) {
            when (mode) {
                TypingStatsMode.ALL, TypingStatsMode.TYPING -> {
                    StatRow("平均码长", stats.keysPerChar()?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—")
                    StatRow("首选率", stats.firstPickRate()?.let(TypingStatsText::percent) ?: "—")
                    StatRow("联想上屏", "${TypingStatsText.count(stats.total[Day.ASSOC_CHARS])} 字")
                    StatRow("粘贴", "${TypingStatsText.count(stats.total[Day.PASTED])} 字")
                    if (mode == TypingStatsMode.ALL) {
                        StatRow("语音占比", stats.voiceShare()?.let(TypingStatsText::percent) ?: "—")
                    }
                }
                TypingStatsMode.VOICE -> {
                    StatRow("语音字数", "${TypingStatsText.count(stats.cumulativeChars(TypingStatsMode.VOICE))} 字")
                    StatRow("语速", stats.voiceSpeed()?.let { "$it 字/分" } ?: "—")
                    StatRow("录音时长", formatDuration(stats.voiceMs()))
                }
            }
            val sum = slices.sumOf { it.chars }
            if (sum > 0) {
                Spacer(Modifier.height(10.dp))
                ProportionBar(slices, colors)
                Spacer(Modifier.height(8.dp))
                ProportionLegend(slices, colors)
            } else if (mode == TypingStatsMode.VOICE) {
                // 这一版之前没有按来源记：字数有，来源是空的。
                Spacer(Modifier.height(10.dp))
                Text(if (stats.cumulativeChars(TypingStatsMode.VOICE) > 0) "语音来源从本版开始记录。" else "暂无语音记录。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    })
}

/** 构成条：一段一种输入方式，宽度按字数。 */
@Composable
private fun ProportionBar(slices: List<Slice>, colors: List<Color>) {
    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
        slices.forEach { s ->
            if (s.chars > 0) Box(Modifier.weight(s.chars.toFloat()).fillMaxSize()
                .background(colors[s.colorIndex % colors.size]))
        }
    }
}

/** 构成条下面的图例：色块、名字、百分比。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProportionLegend(slices: List<Slice>, colors: List<Color>) {
    val sum = slices.sumOf { it.chars }
    if (sum <= 0) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        slices.forEach { s ->
            if (s.chars > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(colors[s.colorIndex % colors.size]))
                Text(" ${s.label} ${TypingStatsText.percent(s.chars.toDouble() / sum)}",
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** 速度卡上的一行：名字、速度、小字、条宽用的字数。 */
private data class SpeedRow(val label: String, val speed: String, val detail: String, val chars: Long)

/** 三种视图各自的行：全部、打字来自各输入方式；语音来自语音来源。 */
private fun speedRowsOf(stats: TypingStatsData, mode: TypingStatsMode): List<SpeedRow> = when (mode) {
    TypingStatsMode.ALL -> stats.comboList().map { c ->
        val speed = if (c.id == TypingStatsCombo.VOICE.id) stats.voiceSpeed()?.let { "$it 字/分" } else TypingStatsText.speedText(c)
        SpeedRow(c.label, speed ?: "—", TypingStatsText.comboDetail(c), c.chars)
    }
    TypingStatsMode.TYPING -> stats.comboList().filter { it.id != TypingStatsCombo.VOICE.id }.map { c ->
        SpeedRow(c.label, TypingStatsText.speedText(c) ?: "—", TypingStatsText.comboDetail(c), c.chars)
    }
    TypingStatsMode.VOICE -> stats.voiceRouteList().map { r ->
        SpeedRow(r.label, TypingStatsData.voiceSpeedOf(r.chars, r.ms)?.let { "$it 字/分" } ?: "—",
            "使用 ${r.days} 天 · ${TypingStatsText.count(r.chars)} 字", r.chars)
    }
}

/**
 * 各输入方式（语言 · 方案 · 布局）分开的速度和用量，字多的在前；下面两个按钮把它做成图或文字分享。
 * 从加了这张卡的版本开始分开记，之前的字只在总数里。语音视图换成按语音来源列，不留分享入口。
 */
@Composable
private fun ComboSpeedCard(stats: TypingStatsData, mode: TypingStatsMode) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember(stats, mode) { speedRowsOf(stats, mode) }
    val version = com.kingzcheung.xime.BuildConfig.VERSION_NAME
    val scheme = MaterialTheme.colorScheme
    val cardColors = TypingStatsShare.CardColors(background = scheme.surface.toArgb(), onBackground = scheme.onSurface.toArgb(),
        muted = scheme.onSurfaceVariant.toArgb(), accent = scheme.primary.toArgb())
    // 语音视图不分享；打字视图分享出去的文字和图里都不带「语音」那一行。
    val includeVoice = mode != TypingStatsMode.TYPING
    SettingsSection(title = if (mode == TypingStatsMode.VOICE) "语音来源速度" else "各输入方式速度", content = {
        Column(Modifier.padding(16.dp)) {
            if (rows.isEmpty()) {
                Text(if (mode == TypingStatsMode.VOICE) "暂无语音记录。" else "暂无数据。按语言、方案、布局分别统计。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val max = rows.maxOf { it.chars }.coerceAtLeast(1)
                rows.forEach { r ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(r.speed, style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(r.detail, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))) {
                            Box(Modifier.fillMaxWidth((r.chars.toFloat() / max).coerceIn(0.02f, 1f)).fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
                Text(when (mode) {
                    TypingStatsMode.ALL -> "速度按连续输入时间计算；语音按说话时长计算。"
                    TypingStatsMode.TYPING -> "速度按连续输入时间计算。"
                    TypingStatsMode.VOICE -> "语速按连续说话时长计算。"
                }, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                if (mode != TypingStatsMode.VOICE) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton(onClick = { TypingStatsShare.shareText(context, stats, version, includeVoice) }) { Text("分享文字") }
                        FilledTonalButton(onClick = {
                            scope.launch {
                                val uri = runCatching {
                                    withContext(Dispatchers.IO) {
                                        TypingStatsShare.writeCard(context, stats, version, cardColors, includeVoice)
                                    }
                                }.getOrNull()
                                if (uri != null) TypingStatsShare.shareCard(context, uri, stats, version, includeVoice)
                                else TypingStatsShare.shareText(context, stats, version, includeVoice)
                            }
                        }) { Text("分享图片") }
                    }
                }
            }
        }
    })
}

/** 七种输入方式的颜色：第一种跟主题色，其余固定色相，深色主题下调亮。 */
@Composable
private fun sourceColors(): List<Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val fixed = listOf(0xFF7E57C2, 0xFF26A69A, 0xFFFFA726, 0xFF42A5F5, 0xFFEC407A, 0xFF8D6E63).map {
        val c = Color(it)
        if (dark) Color.White.copy(alpha = 0.15f).compositeOver(c) else c
    }
    return listOf(MaterialTheme.colorScheme.primary) + fixed
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun CorrectionCard(stats: TypingStatsData) {
    val fixes = stats.fixes
    SettingsSection(title = "纠错", content = {
        Column(Modifier.padding(16.dp)) {
            StatRow("自动纠错", "${TypingStatsText.count(stats.total[Day.CORRECTIONS])} 次")
            StatRow(TypingStatsData.Fix.entries.joinToString(" · ") { it.label },
                fixes.joinToString(" · ") { TypingStatsText.count(it) })
            StatRow("删除键占比", stats.deleteRate()?.let(TypingStatsText::percent) ?: "—")
            val wrong = stats.wrongKeyCounts()
            if (wrong.any { it > 0 }) {
                Spacer(Modifier.height(10.dp))
                WrongKeyHeatmap(wrong)
                val pairs = stats.topWrongPairs(3).filter { it.first != it.second }
                if (pairs.isNotEmpty()) Text(
                    "常见误触：" + pairs.joinToString("　") { (typed, intended, _) -> "$intended→$typed" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            } else {
                Text("暂无误触记录。26 键、双拼选用纠错候选后显示。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    })
}

/** 一块小键盘，按错越多的键越红。 */
@Composable
private fun WrongKeyHeatmap(wrong: LongArray) {
    val max = wrong.max().coerceAtLeast(1)
    val red = Color(0xFFE53935)
    val keyBase = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { c ->
                    val v = wrong[c - 'a']
                    val strength = v.toFloat() / max
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (v > 0) red.copy(alpha = 0.15f + 0.7f * strength) else keyBase),
                        contentAlignment = Alignment.Center) {
                        Text(c.toString(), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                            color = if (strength > 0.5f) Color.White else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun FunCard(stats: TypingStatsData, mode: TypingStatsMode) {
    SettingsSection(title = "累计", content = {
        Column(Modifier.padding(16.dp)) {
            when (mode) {
                TypingStatsMode.VOICE -> {
                    val chars = stats.cumulativeChars(TypingStatsMode.VOICE)
                    StatRow("语音字数", "${TypingStatsText.count(chars)} 字")
                    StatRow("录音时长", formatDuration(stats.voiceMs()))
                    StatRow("折合 800 字作文", "${TypingStatsText.count(chars / TypingStatsText.ESSAY_CHARS)} 篇")
                }
                TypingStatsMode.ALL, TypingStatsMode.TYPING -> {
                    val essays = stats.cumulativeChars(mode) / TypingStatsText.ESSAY_CHARS
                    StatRow("按键次数", TypingStatsText.count(stats.total[Day.KEYS]))
                    StatRow("输入时长", formatDuration(stats.total[Day.ACTIVE_MS]))
                    StatRow("折合 800 字作文", "${TypingStatsText.count(essays)} 篇")
                }
            }
        }
    })
}

private fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes 分钟" else "${minutes / 60} 小时 ${minutes % 60} 分钟"
}
