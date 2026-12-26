package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LetterFrameTemplate
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.TapFieldCalibrationPreferences
import com.kingzcheung.xime.settings.tapFieldFingerprint
import com.kingzcheung.xime.settings.tapFieldSourcePositions
import com.kingzcheung.xime.settings.tapFieldSupported
import com.kingzcheung.xime.tapmodel.TAP_FIELD_BOUNDARY_POSITION_BASE
import com.kingzcheung.xime.tapmodel.TapField
import com.kingzcheung.xime.tapmodel.TapFieldCenterOffset
import com.kingzcheung.xime.tapmodel.TapFieldGeometry
import com.kingzcheung.xime.tapmodel.TapFieldSnapshot
import com.kingzcheung.xime.tapmodel.TapOffsetLearning
import com.kingzcheung.xime.tapmodel.tapFieldCenterOffsets
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 按键落点校准学到了什么：这套键盘攒了多少样本（累计多少下、现在还记着多少）、判定实际给每颗键划了多大一块
 * （键盘图上每颗键中间那个圆点是那块区域的中心）、柔和度怎么调，以及清掉它。
 *
 * 只读加两个动作（调柔和度、清除）：不改判定、不改记录与写盘的时机。
 * 数据来自 [TapOffsetLearning.panel]——模型刚发布的那份场快照，判定读的是同一份，所以这一页不加锁，
 * 也不去碰只在结算线程上读的模型内部量。
 *
 * 键盘图按当前这套键盘实际的行来画（从键盘配置里取，不在这一页另拦一份）：二十六键十、九、七，十四键五、五、四，
 * 十七键六、六、五；ClearFlow 五排四、六、六、六、四，按中央六列网格缩进。合并键在图上是一颗键的位置，标它的代表字母。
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
    // 这一页的图按当前这套键盘实际的行来画：从键盘配置里取 section 的行（十四键 5/5/4、十七键 6/6/5、
    // 二十六键 10/9/7、ClearFlow 4/6/6/6/4），合并键的 ID 就是组内字母拼接。配置还没读进来时先读一次（设置里其他页也是这么做的）；
    // 代码布局（九键、笔画这类）没有行数据，拿来是空表，那种键盘本来也没有“每颗键”可言。
    //
    // 这份行必须与键盘那边同源：键盘按当前方案取行（见 KeyboardLayout 里的 keyRows），这里按配置预览取。
    // 两边现在结果一样，但只是约定——改了其中一边（多一颗、少一颗、换顺序），另一边的格子会静默对错位置，
    // 不报错，只是数字落到别的键上。
    val rows = remember(context, profile.layout) {
        if (!KeysConfigHelper.hasLoadedLayoutBindings) KeysConfigHelper.loadConfig(context)
        KeysConfigHelper.previewKeyRows(profile.layout, profile.language)
    }
    // 当前这套布局的外框模板：自建与预设布局从布局对象上取（和 rows 同一个查找），内置三排这类没有自建行，
    // 按标准三排算。示意图的行跨度只取决于模板的中央列数（见 panelRowSpanFor）。
    val frame = remember(rows, profile.layout) {
        CustomKeyboardLayouts.find(profile.layout.id)?.frame ?: LetterFrameTemplate.STANDARD_ROWS
    }
    // 图上画的键与它们的位置号：图按当前布局的行画（rows），取数用位置号——位置号来自**来源那套**的标准排布
    // （见 tapFieldSourcePositions：当前布局合并了键、换了排列，号也不跟着动），键盘那边用的是同一个函数，
    // 两边差一位，图上的格子就对不上真正学到的那颗键。
    val positions = remember(rows, profile) { tapFieldSourcePositions(profile) }
    // 图上真画出来的那些字母键的位置号（按行序）：分母与「有数据的键」只看这些——一套合并过的布局键数比来源
    // 那套少，拿来源的位置数当分母会凭空多出几颗不存在的键。已量到几何时按几何里的字母键算（与实际画的格子一致）。
    val rowDrawnPositions = remember(rows, positions) {
        rows.flatMap { row -> row.mapNotNull(::panelKeyLetter) }.mapNotNull { positions[it] }
    }
    val drawnPositions = snapshot.geometry?.let { geometry ->
        geometry.rects.keys.filter { it < TAP_FIELD_BOUNDARY_POSITION_BASE }.sorted()
    } ?: rowDrawnPositions
    // 进页面就把要展示的那一套读回内存并发布一份：键盘收起久了内存里已经被放掉，开关关着时键盘那边更是
    // 压根没参与过，得按这套键盘的指纹自己把它那一节读出来（见 TapOffsetLearning.showPanel）。
    // 柔和度是偏好，模型只认幂次：模型活在进程内存里，重启之后模型上是默认值，先把上次调好的那份（换算成
    // 幂次）告诉它，这一层的宽窄才是用户调过的样子。
    LaunchedEffect(Unit) {
        if (supported) TapOffsetLearning.setFieldPower(TapFieldCalibrationPreferences.power(context))
        TapOffsetLearning.showPanel(context.applicationContext.filesDir, tapFieldFingerprint(profile))
    }
    // 面板开着期间统计不能被放掉：键盘收起一段时间后输入法服务会把它从内存里清掉（见 TapOffsetLearning.releaseMemory），
    // 清掉之后这一页再拖滑条，重算出来的是空的一份，样本数与每颗键的数字全变成零，而盘上那份一直都在。
    // 进来挂上、离开摘掉；离开时若期间被挡过一次性释放，由 TapOffsetLearning 补放（见 exitPanel）。
    DisposableEffect(Unit) {
        TapOffsetLearning.enterPanel()
        onDispose { TapOffsetLearning.exitPanel() }
    }
    val snapshot by TapOffsetLearning.panel
    // 每颗键的判定区域中心（见 tapFieldCenterOffsets）：放到后台协程里算，算好之前先按 (0, 0) 画。
    // remember 与 LaunchedEffect 都绑在快照上：新快照一发布（包括拖柔和度滑条时每动一下就换一份）
    // 上一次计算立刻取消、圆点先回到正中再换上新值；放组合期同步算的话每铺一遍点都要在下一帧之前算完，
    // 铺点加逐点判定会把拖动拖涩。
    val keyCenters = remember(snapshot) { mutableStateOf(emptyMap<Int, TapFieldCenterOffset>()) }
    LaunchedEffect(snapshot) {
        keyCenters.value = withContext(Dispatchers.Default) { tapFieldCenterOffsets(snapshot) }
    }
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
                Text("这套键盘不是 26 键、14 键、17 键、ClearFlow 的字母键盘，落点校准不在它上面学习；切到其中一种再回来。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PanelSummary(snapshot, drawnPositions)
            if (rows.isNotEmpty() || snapshot.geometry != null) {
                PanelKeys(snapshot, rows, positions, keyCenters.value, panelRowSpanFor(frame))
            }
            PanelRange(editable = supported)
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

/**
 * 顶部概况：两行五个数。第一行是「累计、样本、有数据的键」，第二行是「纠正、丢弃」。
 *
 * 两个计数不是一回事：样本是衰减后的加权量（旧数据打折、收敛在一个常数附近），回答「现在还记着多少」；
 * 累计只增不减，回答「一共攒过多少」。
 *
 * 两行按同样的份数分列（每项一份、行尾空一份），上下两行的列宽才对得上；第二行只有两项，末尾留一个空位占着
 * 第三列，不然两项会被拉到各占一半，数字就与上一行对不齐。
 *
 * 「有数据的键」的分母是图上画出来的键数（[drawnPositions]），不是固定的 26，也不是来源那套的位置数：
 * 十四键上写 7/14，十七键上写 9/17，合并过两颗的二十六键变体写 7/25。拿不到这套键盘的行（代码布局这类）时
 * 这个数无所指，就不列它（位置空着），其余四项照旧。
 */
@Composable
private fun PanelSummary(snapshot: TapFieldSnapshot, drawnPositions: List<Int>) {
    SettingsSection(title = "概况") {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PanelStat(snapshot.totalTaps.toString(), "累计", Modifier.weight(1f))
                PanelStat(snapshot.globalSamples.toString(), "样本", Modifier.weight(1f))
                if (drawnPositions.isNotEmpty()) {
                    PanelStat(
                        "${drawnPositions.count { snapshot.samples(it) > 0f }} / ${drawnPositions.size}",
                        "有数据的键",
                        Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PanelStat(snapshot.negatives.toString(), "纠正", Modifier.weight(1f))
                PanelStat(snapshot.drops.toString(), "丢弃", Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
            }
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

/**
 * 这套键盘的键盘图。
 *
 * 已经量到这套键盘的几何（[TapFieldSnapshot.geometry]）时，直接按实测矩形比例画整张键盘图（字母键和各种
 * 只划界的非字母占位格都画），容器宽高比取外层框的宽高比，场底色与格子严丝合缝同一坐标系。
 * 还没量到几何时退回按行合成的示意网格：行从键盘配置里取（[rows]），不在这一页硬写那三排二十六键，
 * [rowSpan] 是一行占几份宽（见 [panelRowSpanFor]）：标准三排系为十份，ClearFlow 的中央字母区为六列。
 *
 * 整块区域铺一层场的底色（见 [PanelFieldLayer]），字键画在它上面。
 */
@Composable
private fun PanelKeys(
    snapshot: TapFieldSnapshot,
    rows: List<List<String>>,
    positions: Map<Char, Int>,
    centers: Map<Int, TapFieldCenterOffset>,
    rowSpan: Float,
) {
    val field = snapshot.field
    val geometry = snapshot.geometry
    SettingsSection(title = "各键落点") {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (geometry != null) {
                PanelGeometryMap(snapshot, geometry, positions, centers)
            } else {
                Box(Modifier.fillMaxWidth()) {
                    PanelFieldLayer(field, snapshot.fieldScaleX, Modifier.matchParentSize())
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rows.forEach { row -> PanelKeyRow(row, snapshot, positions, centers, rowSpan) }
                    }
                }
            }
            Text(
                when {
                    field == null && geometry == null -> "还没量到这套键盘的尺寸：用它打几个字再回来看这一层。"
                    field == null -> "还没有可画的底色：用它打几个字再回来看这一层。"
                    geometry == null -> "底色只画横向修正：偏冷往左、偏暖往右，越深改得越多。"
                    else -> "底色只画横向修正：偏冷往左、偏暖往右，越深改得越多。淡色块是不参与改判的功能键与标点，只用来圈定边缘字母的判定范围。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 按实测几何画的键盘图：外层框宽高比取键盘外框宽高比，每颗键按自己相对外框的位置与宽高比例摆放，
 * 所以格子不变形、位置与真键盘一致。场底色铺满同一个容器（场的光栅边界就是 [TapFieldGeometry] 的四条边）。
 *
 * 字母键画字母、样本数与判定区域中心圆点；只划界的非字母键画成低存在感淡色底格与短标签，不画圆点与样本数。
 */
@Composable
private fun PanelGeometryMap(
    snapshot: TapFieldSnapshot,
    geometry: TapFieldGeometry,
    positions: Map<Char, Int>,
    centers: Map<Int, TapFieldCenterOffset>,
) {
    val totalW = geometry.right - geometry.left
    val totalH = geometry.bottom - geometry.top
    if (!(totalW > 0f) || !(totalH > 0f)) return
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().aspectRatio(totalW / totalH),
    ) {
        PanelFieldLayer(snapshot.field, snapshot.fieldScaleX, Modifier.matchParentSize())
        val mapWidth = maxWidth
        val mapHeight = maxHeight
        for ((position, rect) in geometry.rects) {
            val cellModifier = Modifier
                .offset(
                    x = mapWidth * ((rect.x - geometry.left) / totalW),
                    y = mapHeight * ((rect.y - geometry.top) / totalH),
                )
                .width(mapWidth * (rect.width / totalW))
                .height(mapHeight * (rect.height / totalH))
            if (position < TAP_FIELD_BOUNDARY_POSITION_BASE) {
                val letter = positions.entries.firstOrNull { it.value == position }?.key
                    ?: ('a' + position.coerceIn(0, 25))
                PanelMappedLetterCell(letter, position, snapshot, centers, cellModifier)
            } else {
                PanelMappedBoundaryCell(geometry.labels[position].orEmpty(), cellModifier)
            }
        }
    }
}

/** 实测比例图里的一颗字母键：左上字母、右下样本数、中间按区域中心偏移的圆点（无数据时空心淡圈）。 */
@Composable
private fun PanelMappedLetterCell(
    letter: Char,
    position: Int,
    snapshot: TapFieldSnapshot,
    centers: Map<Int, TapFieldCenterOffset>,
    modifier: Modifier = Modifier,
) {
    val samples = snapshot.samples(position)
    val empty = samples <= 0f
    val faint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    val center = centers[position] ?: TapFieldCenterOffset.Zero
    BoxWithConstraints(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (empty) 0.18f else 0.45f))
            .testTag("tap-field-key:$letter"),
    ) {
        Text(letter.toString(), style = MaterialTheme.typography.labelSmall, fontSize = 10.sp,
            color = if (empty) faint else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 3.dp, top = 1.dp))
        Text(samples.roundToInt().toString(), style = MaterialTheme.typography.labelSmall, fontSize = 8.sp,
            color = faint,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = 1.dp))
        val dot = Modifier.align(Alignment.Center)
            .offset(x = maxWidth * center.dx, y = maxHeight * center.dy)
            .size(5.dp)
        if (empty) {
            Box(dot.border(1.dp, faint, CircleShape))
        } else {
            Box(dot.background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

/** 实测比例图里的一颗只划界的非字母键：低存在感淡色底格与短标签，不画圆点、不画样本数。 */
@Composable
private fun PanelMappedBoundaryCell(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) {
        if (label.isNotEmpty()) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f), maxLines = 1)
        }
    }
}

/**
 * 键盘图背后那一层：场的网格铺满这整块区域，一格一块半透明的颜色。
 *
 * 横向修正往左是冷色、往右是暖色，深浅是这一格被往那个方向推了多少——除以满色对应的量
 * （[TapFieldSnapshot.fieldScaleX]）取绝对值。纵向那道不画：冷暖只有两端，两个方向叠在一格里
 * 就分不清是被往哪边推了。
 *
 * 看的正是「过渡有多宽」：幂次小，冷暖从一颗键漫到下一颗；幂次大，颜色只在键心附近浓、到键边就淡了。
 * 滑条一动，后台按新幂次重算出一张场、快照整体换一份，这一层跟着重画。
 *
 * 颜色相近的相邻格并成一段再画：整块区域有几千格，拖滑条时每帧都要重画，一格一笔会明显发涩。
 */
@Composable
private fun PanelFieldLayer(field: TapField?, scaleX: Float, modifier: Modifier = Modifier) {
    if (field == null || scaleX <= 0f) return
    Canvas(modifier) {
        val cellWidth = size.width / field.columns
        val cellHeight = size.height / field.rows
        for (row in 0 until field.rows) {
            val top = row * cellHeight
            var start = 0
            var step = fieldStep(field.correctionX(0, row) / scaleX)
            // 走到 columns 那一步是为了把最后一段也收掉：那一步的「下一格」不存在，给一个用不上的值。
            for (column in 1..field.columns) {
                val next = if (column == field.columns) Int.MIN_VALUE
                else fieldStep(field.correctionX(column, row) / scaleX)
                if (next != step) {
                    drawFieldCell(step, start * cellWidth, top, (column - start) * cellWidth, cellHeight)
                    start = column
                    step = next
                }
            }
        }
    }
}

/** 修正量除以满色量，量化到 [FIELD_STEPS] 档：同档的相邻格就能并成一段画。 */
private fun fieldStep(ratio: Float): Int = (ratio.coerceIn(-1f, 1f) * FIELD_STEPS).roundToInt()

/** 一段同色的格子：冷暖由方向定，深浅由大小定；落在零上（这一片没被推过）就不画。 */
private fun DrawScope.drawFieldCell(step: Int, left: Float, top: Float, width: Float, height: Float) {
    if (step == 0) return
    val alpha = (abs(step).toFloat() / FIELD_STEPS * FIELD_MAX_ALPHA).coerceAtMost(FIELD_MAX_ALPHA)
    val color = if (step < 0) FIELD_COOL else FIELD_WARM
    // 宽高各多画半像素：格子按浮点数切，少画一点就会在行与行、段与段之间留下一条发丝缝。
    drawRect(color.copy(alpha = alpha), Offset(left, top), Size(width + 0.5f, height + 0.5f))
}

/**
 * 一行键。每颗键按它有几个字母占份：合并键占两份、单字母键占一份（与真实键宽的比例一致）；整行排满 [rowSpan] 份时
 * 与手指够到的位置对得上，少的那几份从两端平分缩进——十四键、十七键的第二、三排就是这样短一截。
 * 二十六键十、九、七三排也是同一条算式，缩进仍是 0、半格、一格半；ClearFlow 的中央区是六列宽网格，
 * 第一、五排各四颗字母两端各缩进一格，第二至四排满六列不缩进。
 */
@Composable
private fun PanelKeyRow(
    ids: List<String>,
    snapshot: TapFieldSnapshot,
    positions: Map<Char, Int>,
    centers: Map<Int, TapFieldCenterOffset>,
    rowSpan: Float = PANEL_ROW_SPAN,
) {
    val inset = panelRowInset(ids, rowSpan)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inset > 0f) Spacer(Modifier.weight(inset))
        ids.forEach { id ->
            // 拿到布局给的位置号才画：没有号的键不在落点表里，画了也是空的。
            val letter = panelKeyLetter(id)
            val position = letter?.let { positions[it] }
            if (letter != null && position != null) {
                PanelKeyCell(position, letter, snapshot, centers, Modifier.weight(panelKeySpan(id)))
            }
        }
        if (inset > 0f) Spacer(Modifier.weight(inset))
    }
}

/**
 * 这一行两端各缩进几份：整行排满 [rowSpan] 份（默认十份），短的那几份平分到两端。
 *
 * ClearFlow 五排的中央字母区是 6 列宽网格（第一、五排 4 个字母两端各缩进 1 格，第二至四排满 6 列），
 * 示意图只画字母行、不画两侧栏，所以按 [LetterFrameTemplate.centralColumns]（6）当行跨度时，缩进与
 * 真实中央键格一致。
 */
internal fun panelRowInset(ids: List<String>, rowSpan: Float = PANEL_ROW_SPAN): Float =
    ((rowSpan - ids.fold(0f) { sum, id -> sum + panelKeySpan(id) }) / 2f).coerceAtLeast(0f)

/**
 * 示意图的一行占几份宽：带侧栏的五排模板（如 ClearFlow）按它中央字母区的列数 [LetterFrameTemplate.centralColumns]，
 * 其余模板仍按二十六键的十份基准。
 *
 * 位置号与数据仍取 [tapFieldSourcePositions] 与当前快照，和键盘侧同源；这里只决定每排缩进多少。
 */
internal fun panelRowSpanFor(frame: LetterFrameTemplate): Float =
    if (frame.hasSideRails) frame.centralColumns.toFloat() else PANEL_ROW_SPAN

/** 一颗键在图上占几份：合并键两个字母占两份，单字母键一份。 */
internal fun panelKeySpan(id: String): Float = if (id.length > 1) 2f else 1f

/** 这个键 ID 的代表字母（合并键取第一个字母）；不是字母键的（标点、功能键）返回空。 */
internal fun panelKeyLetter(id: String): Char? =
    id.firstOrNull()?.lowercaseChar()?.takeIf { it in 'a'..'z' }

/**
 * 一颗键：字母在左上，样本数在右下，中间那个点是判定实际划给这颗键的区域的中心——把那套键盘按采样间距
 * 铺满点，逐点走与打字相同的判定，归到这颗键的点求平均，再相对键的几何中心换算成比例位移
 * （见 tapFieldCenterOffsets）。点正正落在正中，就是区域中心与几何中心重合。
 *
 * 没有数据的键整个淡下去、点画成空心圈，一眼能和有数据的分开；位置照样按区域中心画——那块区域是
 * 整个判定流程分给这颗键的，不由它自己攒下的样本决定，空键一样会跟着全区偏移到某个方向去。
 */
@Composable
private fun PanelKeyCell(
    position: Int,
    letter: Char,
    snapshot: TapFieldSnapshot,
    centers: Map<Int, TapFieldCenterOffset>,
    modifier: Modifier = Modifier,
) {
    val samples = snapshot.samples(position)
    val empty = samples <= 0f
    val faint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    // 判定区域中心还没算好（或几何里没有这颗键）时按 (0, 0) 画，点先留在正中。
    val center = centers[position] ?: TapFieldCenterOffset.Zero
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
        // 位移以键宽、键高为 1（见 TapFieldCenterOffset），乘格子尺寸就是这一格里的位置：往右下偏就落在
        // 右下半边。两轴都跟；超出格子的部分由上面这层裁剪切掉。
        val dot = Modifier.align(Alignment.Center)
            .offset(x = maxWidth * center.dx, y = maxHeight * center.dy)
            .size(6.dp)
        if (empty) {
            Box(dot.border(1.dp, faint, CircleShape))
        } else {
            Box(dot.background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

/**
 * 「柔和度」：越大，单颗键的修正摊得越远。滑条上这个是柔和度，不是场里的幂次：两者反着算、相加恒为 21
 * （见 [TapFieldCalibrationPreferences.softnessToPower]），柔和度大就是幂次小、场更平缓。
 * 拖一下就在后台按新幂次重算，不用退出页面；同时把柔和度写回偏好，下次开机还是这个值。
 */
@Composable
private fun PanelRange(editable: Boolean) {
    val context = LocalContext.current
    // 滑条以自己这份为准：重算在后台线上跑，回来要几毫秒，直接绑在发布值上推手会发涩。
    // 初值取偏好里那个——进页时已经换算成幂次告诉过模型了（见上面的 LaunchedEffect），两边是同一个数。
    var softness by remember { mutableStateOf(TapFieldCalibrationPreferences.softness(context)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("柔和度", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            Text(softness.roundToInt().toString(), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("越大，单颗键的修正摊得越远", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = softness,
            onValueChange = { raw ->
                val next = raw.roundToInt().toFloat()
                if (next != softness) {
                    softness = next
                    // 两处一起改：模型（这一会话立刻按新幂次重算）与偏好（下次开机还是这个值）。模型只认幂次，
                    // 取整后的柔和度到这里才换算过去；偏好存的是柔和度本身。
                    TapOffsetLearning.setFieldPower(TapFieldCalibrationPreferences.softnessToPower(next))
                    TapFieldCalibrationPreferences.setSoftness(context, next)
                }
            },
            valueRange = TapFieldCalibrationPreferences.SOFTNESS_MIN..TapFieldCalibrationPreferences.SOFTNESS_MAX,
            steps = (TapFieldCalibrationPreferences.SOFTNESS_MAX - TapFieldCalibrationPreferences.SOFTNESS_MIN)
                .toInt() - 1,
            enabled = editable,
            modifier = Modifier.testTag("tap-field-softness"),
        )
        Row(Modifier.fillMaxWidth()) {
            Text("只在近处", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text("波及更远", style = MaterialTheme.typography.labelSmall,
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

/** 默认的一行“十份”基准：二十六键每排最多十颗，合并键占两份；侧栏模板按中央列数另算（见 [panelRowSpanFor]）。 */
private const val PANEL_ROW_SPAN = 10f

/** 场那一层的颜色：冷的一端、暖的一端。深浅只看修正量的大小，色相不参与——它只表示往哪边推。 */
private val FIELD_COOL = Color(0xFF2E62C8)
private val FIELD_WARM = Color(0xFFD0533C)

/** 一格最多铺到多深：再深就把键和点压住了。 */
private const val FIELD_MAX_ALPHA = 0.45f

/** 一格量化成几档深浅：同档的相邻格并成一段画，颜色差到这个量级已经看不出来。 */
private const val FIELD_STEPS = 32f
