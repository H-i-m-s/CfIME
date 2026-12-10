package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.TapFieldCalibrationPreferences
import com.kingzcheung.xime.settings.tapFieldFingerprint
import com.kingzcheung.xime.settings.tapFieldSupported
import com.kingzcheung.xime.tapmodel.TapFieldSnapshot
import com.kingzcheung.xime.tapmodel.TapOffsetLearning
import com.kingzcheung.xime.ui.i18n.Text
import kotlin.math.roundToInt

/**
 * 按键落点校准学到了什么：这套键盘攒了多少样本、每颗键学到的落点偏在哪、影响范围怎么调，以及清掉它。
 *
 * 只读加两个动作（调影响范围、清除）：不改判定、不改记录与写盘的时机。
 * 数据来自 [TapOffsetLearning.panel]——模型刚发布的那份场快照，判定读的是同一份，所以这一页不加锁，
 * 也不去碰只在结算线程上读的模型内部量。
 *
 * 刷新只有三种：打开（或重新进）这一页时读一次；滑条动了会重算并发布；底部清完之后发一份新的。没有定时器。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapFieldPanelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // 开关只读一次：这一页是「看 + 调 + 清」，改开关要退出去再进来（和设置页其他条目一个节奏）。
    val enabled = remember(context) { TapFieldCalibrationPreferences.isOn(context) }
    // 这套键盘参不参与：和键盘侧接不接按键读的是同一个判断（见 tapFieldSupported）。
    val profile = remember(context) {
        InputProfiles.current(SettingsPreferences.getCurrentSchema(context))
    }
    val supported = remember(profile) { tapFieldSupported(profile) }
    // 进页面就把要展示的那一套读回内存并发布一份：键盘收起久了内存里已经被放掉，开关关着时键盘那边更是
    // 压根没参与过，得按这套键盘的指纹自己把它那一节读出来（见 TapOffsetLearning.showPanel）。
    LaunchedEffect(Unit) {
        TapOffsetLearning.showPanel(context.applicationContext.filesDir,
            if (supported) tapFieldFingerprint(profile) else null)
    }
    val snapshot by TapOffsetLearning.panel
    var confirming by remember { mutableStateOf(false) }

    Scaffold(modifier = Modifier.testTag("tap-field-panel"), containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text("按键落点校准") }, navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("只统计本机落点，不上传。样本攒得越多，修正越准。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!enabled) {
                // 关着也进得来（看历史数据），但要说清楚不会再有新的。
                Text("已关闭，不会记录新的落点。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!supported) {
                Text("这套键盘不是 26 键全拼中文拼音，落点校准不在它上面学习；切到 26 键全拼后再回来。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PanelSummary(snapshot)
            PanelKeys(snapshot)
            PanelRange(snapshot, editable = supported)
            PanelClear(enabled = supported) { confirming = true }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("清除学习数据") },
            text = { Text("清除后重新学习，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    TapOffsetLearning.reset()
                }) { Text("清除") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
        )
    }
}

/** 顶部那一行四个数：累计样本、有数据的键数、纠正次数、丢弃条数。 */
@Composable
private fun PanelSummary(snapshot: TapFieldSnapshot) {
    SettingsSection(title = "概况") {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelStat(snapshot.globalSamples.toString(), "样本", Modifier.weight(1f))
            PanelStat("${snapshot.keysWithData} / ${TapFieldSnapshot.LETTERS}", "有数据的键", Modifier.weight(1f))
            PanelStat(snapshot.negatives.toString(), "纠正", Modifier.weight(1f))
            PanelStat(snapshot.drops.toString(), "丢弃", Modifier.weight(1f))
        }
    }
}

@Composable
private fun PanelStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 26 颗键按键盘的样子排三行：中间、下面两行各缩进半格、一格半，和手指实际够到的位置对得上。 */
@Composable
private fun PanelKeys(snapshot: TapFieldSnapshot) {
    SettingsSection(title = "各键落点") {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelKeyRow("qwertyuiop", inset = 0f, snapshot = snapshot)
            PanelKeyRow("asdfghjkl", inset = 0.5f, snapshot = snapshot)
            PanelKeyRow("zxcvbnm", inset = 1.5f, snapshot = snapshot)
        }
    }
}

@Composable
private fun PanelKeyRow(letters: String, inset: Float, snapshot: TapFieldSnapshot) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inset > 0f) Spacer(Modifier.weight(inset))
        letters.forEach { letter -> PanelKeyCell(letter, snapshot, Modifier.weight(1f)) }
        if (inset > 0f) Spacer(Modifier.weight(inset))
    }
}

/**
 * 一颗键：字母在左上，样本数在右下，中间那个点就是学到的期望落点——按这颗键自己的偏移在格子里挪，
 * 偏移为零就正正落在正中。没有数据的键整个淡下去、点画成空心圈，一眼能和有数据的分开。
 */
@Composable
private fun PanelKeyCell(letter: Char, snapshot: TapFieldSnapshot, modifier: Modifier = Modifier) {
    val samples = snapshot.samples(letter)
    val empty = samples <= 0f
    val faint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    BoxWithConstraints(
        modifier.height(44.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (empty) 0.18f else 0.45f))
            .testTag("tap-field-key:$letter"),
    ) {
        Text(letter.toString(), style = MaterialTheme.typography.labelMedium,
            color = if (empty) faint else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 2.dp))
        Text(samples.roundToInt().toString(), style = MaterialTheme.typography.labelSmall, color = faint,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 2.dp))
        // 偏移以键宽、键高为 1（结算时截到 ±1/4 格，见 TapOffsetConfig.limit），乘格子尺寸就是这一格里的位置：
        // 往右偏就落在右半边。没数据的键取 0、点留在正中——快照里这种键的偏移是「退回全区」的值（判定靠它），
        // 不是「它自己的落点」，直接画上去会变成所有空键都往同一个方向偏。
        val dx = if (empty) 0f else snapshot.offsets.offsetX(letter)
        val dy = if (empty) 0f else snapshot.offsets.offsetY(letter)
        val dot = Modifier.align(Alignment.Center)
            .offset(x = maxWidth * dx, y = maxHeight * dy)
            .size(6.dp)
        if (empty) {
            Box(dot.border(1.dp, faint, CircleShape))
        } else {
            Box(dot.background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

/**
 * 「影响范围」：值就是场里的幂次。越大越接近「只有最近的键说了算」，单颗键的修正只能在近处起作用；
 * 越小越平缓，一颗键的习惯会摊到更远。拖一下就在后台重算，不用退出页面。
 */
@Composable
private fun PanelRange(snapshot: TapFieldSnapshot, editable: Boolean) {
    // 滑条以自己这份为准：重算在后台线上跑，回来要几毫秒，直接绑在发布值上推手会发涩。
    // 初值取自场快照里的幂次——模型一直在内存里，面板打开时就它是最新的。
    var power by remember { mutableStateOf(snapshot.fieldPower) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("影响范围", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            Text(power.roundToInt().toString(), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("单颗键的修正能波及多远", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = power,
            onValueChange = { raw ->
                val next = raw.roundToInt().toFloat()
                if (next != power) {
                    power = next
                    TapOffsetLearning.setFieldPower(next)
                }
            },
            valueRange = POWER_MIN..POWER_MAX,
            steps = (POWER_MAX - POWER_MIN).toInt() - 1,
            enabled = editable,
            modifier = Modifier.testTag("tap-field-power"),
        )
        Row(Modifier.fillMaxWidth()) {
            Text("波及更远", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text("只在近处", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PanelClear(enabled: Boolean, onClear: () -> Unit) {
    Button(onClick = onClear, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
        Text("清除学习数据")
    }
}

/** 幂次的滑条端点：整数一档，默认 8（见 TapOffsetConfig.fieldPower）。 */
private const val POWER_MIN = 1f
private const val POWER_MAX = 20f
