package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.material.icons.twotone.Inventory
import androidx.compose.material.icons.twotone.ModelTraining
import androidx.compose.material.icons.twotone.Swipe
import androidx.compose.material.icons.twotone.VolunteerActivism
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.handwriting.SPenInkBlue
import com.kingzcheung.xime.handwriting.StrokePathCache
import com.kingzcheung.xime.handwriting.StrokePoint
import com.kingzcheung.xime.handwriting.StrokeStyle
import com.kingzcheung.xime.handwriting.StrokeStyleParams
import com.kingzcheung.xime.handwriting.rememberHandwritingInk
import com.kingzcheung.xime.handwriting.renderStrokes
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.normalizeHandwritingInkWidth
import com.kingzcheung.xime.ui.theme.LocalKeyboardPalette
import kotlin.math.roundToInt

/**
 * 手写的设置都放在这一页（用户 10-21 要求和语音分开）：笔迹、停顿识别、公式标记、手写模型。
 * 「改进手写」只留一个写字入口（用户 11-05 合并）：公开包是「贡献手写样本」；「装到我的设备」和调试包是
 * 「手写训练」，贡献题和原「手写数据采集」（自己的文字）都在它的题库菜单里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingSettingsContent(
    onBack: () -> Unit,
    onOpenModels: () -> Unit = {},
    onOpenTraining: () -> Unit = {},
    onOpenContribute: () -> Unit = {},
    devTools: Boolean = com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG,
) {
    val context = LocalContext.current
    var keyboardPrefs by remember { mutableStateOf(KeyboardInputPreferences.read(context)) }
    Scaffold(modifier = Modifier.testTag("handwriting-settings"), containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text("手写") }, navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            HandwritingSettings()
            SettingsSection(title = "笔迹") {
                HandwritingInkSection(keyboardPrefs) { updated -> keyboardPrefs = updated; updated.save(context) }
            }
            SettingsSection(title = "键盘手写", content = {
                SettingsToggleItem(Icons.TwoTone.Gesture, "键盘手写",
                    "在整个字母键盘上手写，字母键照常点按。与滑行输入二选一，打开会关掉英文、中文滑行",
                    checked = keyboardPrefs.keyboardHandwriting,
                    onCheckedChange = {
                        keyboardPrefs = keyboardPrefs.withKeyboardHandwriting(it)
                        keyboardPrefs.save(context)
                    })
                SettingsToggleItem(Icons.TwoTone.Swipe, "快速上下滑动出角标",
                    "开着：键盘手写不占用字母键的上下滑，快速上下滑动照常出角标，手写只在判定成立后接管；" +
                        "关掉：按上游规则，手写占用上下滑，角标临时改成「仅长按」",
                    checked = keyboardPrefs.keyboardHandwritingQuickCorner,
                    onCheckedChange = {
                        keyboardPrefs = keyboardPrefs.copy(handwriting = keyboardPrefs.handwriting.copy(keyboardHandwritingQuickCorner = it))
                        keyboardPrefs.save(context)
                    })
                // 手写只占“写字”：默认开着「快速上下滑动出角标」，字母键的上下滑和长按照旧按「角标输入方式」走（用户 11-25）。
                SettingsNote("「快速上下滑动出角标」开着时，字母键的上下滑和长按照旧按「角标输入方式」走，手写只在判定成立后接管；关掉后按上游规则，字母键上下滑归手写，角标临时只长按。")
                SettingsNote("键盘手写仅在中文拼音/双拼的字母键布局（26 键、14/17 键等）生效；在九键、英文等布局下，菜单中的键盘手写会置灰，不可开启。")
            })
            SettingsSection(title = "手写模型", content = {
                SettingsItem(Icons.TwoTone.Inventory, "已安装的手写模型",
                    "切换或删除手写模型", onClick = onOpenModels, showArrow = true)
            })
            SettingsSection(title = "改进手写", content = {
                if (devTools) {
                    SettingsItem(Icons.TwoTone.ModelTraining, "手写训练",
                        "按题写字，导出训练或贡献给作者", onClick = onOpenTraining, showArrow = true)
                } else {
                    SettingsItem(Icons.TwoTone.VolunteerActivism, "贡献手写样本",
                        "按题写字，分享或上传给作者训练手写模型", onClick = onOpenContribute, showArrow = true)
                }
            })
        }
    }
}

// ===== 笔迹：样式、颜色、粗细 =====

/** 样式卡片的两项。显示名放在设置页，[StrokeStyle] 里不掺中文。 */
private val INK_STYLES = listOf(StrokeStyle.PEN to "钢笔", StrokeStyle.BRUSH to "毛笔")

/** 自定义颜色的饱和度写死，只让用户调色相和明度。 */
private const val INK_CUSTOM_SATURATION = 0.70f

/** 色相滑杆的彩虹轨道，首尾同色，绕回去是连着的。 */
private val RAINBOW_HUES = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF),
    Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
)

/**
 * 颜色预设，[argb] 为 null 是「跟随键盘主题」（偏好里存 null）。
 * 手写笔蓝用项目原有的 S Pen 蓝（[SPenInkBlue]），不是另取一色。
 */
private val INK_COLOR_PRESETS = listOf(
    InkColorPreset("跟随主题", null),
    InkColorPreset("墨黑", 0xFF202124L),
    InkColorPreset("手写笔蓝", SPenInkBlue.toArgb().toLong() and 0xFFFFFFFFL),
    InkColorPreset("靛青", 0xFF33418FL),
    InkColorPreset("朱砂", 0xFFB23A2EL),
    InkColorPreset("赭石", 0xFF8C5A2BL),
    InkColorPreset("松绿", 0xFF1F6F55L),
    InkColorPreset("紫", 0xFF7A4FBFL),
    InkColorPreset("白", 0xFFFFFFFFL),
)

private data class InkColorPreset(val label: String, val argb: Long?)

/** 颜色在偏好里与界面上都按 32 位 ARGB 的 Long 走，转换只在这两个函数里。 */
private fun inkColorOf(argb: Long): Color = Color(argb.toInt())

private fun inkArgbOf(hue: Float, brightness: Float): Long =
    android.graphics.Color.HSVToColor(floatArrayOf(hue, INK_CUSTOM_SATURATION, brightness)).toLong() and 0xFFFFFFFFL

private fun inkHsvOf(color: Color): FloatArray =
    FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it) }

/** 笔迹的三段设置。样式卡、色点、粗细滑杆后面都跟着同一段示意笔迹，全部走真实渲染器。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HandwritingInkSection(
    prefs: KeyboardInputPreferences,
    onChange: (KeyboardInputPreferences) -> Unit,
) {
    // 示意笔迹的底色：键盘主题的键面颜色（深浅已经按当前主题解过），取不到退回设置页卡片色。
    val keyFace = LocalKeyboardPalette.current?.key?.copy(alpha = 1f) ?: MaterialTheme.colorScheme.surface
    // 「跟随主题」用的墨色：项目现成的推导，在这块示意底色上算出读得清的一色。
    val themeInk = rememberHandwritingInk(keyFace)
    val current = prefs.handwritingInkColor
    val customSelected = current != null && INK_COLOR_PRESETS.none { it.argb == current }
    var customOpen by remember { mutableStateOf(customSelected) }
    // 两条滑杆记住自己的位置；起点取当前笔色（跟随主题时取主题墨色）的色相与明度。
    val startColor = current?.let(::inkColorOf) ?: themeInk
    var hue by remember { mutableFloatStateOf(inkHsvOf(startColor)[0]) }
    var brightness by remember { mutableFloatStateOf(inkHsvOf(startColor)[2]) }
    // 展开自定义就按滑杆的颜色预览、存盘；否则按已选的颜色，没选就跟随主题。
    val ink = if (customOpen) inkColorOf(inkArgbOf(hue, brightness)) else startColor

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // 1. 样式
        Column(Modifier.settingsSearchAnchor("笔迹样式").fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("样式", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().choiceCardRowHeight(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                INK_STYLES.forEach { (style, label) ->
                    IllustratedChoiceCard(title = label, selected = prefs.handwritingInkStyle == style,
                        onClick = { onChange(prefs.copy(handwriting = prefs.handwriting.copy(handwritingInkStyle = style))) },
                        modifier = Modifier.weight(1f), tag = "handwriting-ink-style:${style.name}") {
                        HandwritingInkSample(style, ink, prefs.handwritingInkWidth)
                    }
                }
            }
            SettingsNote("钢笔一笔到头粗细不变；毛笔一笔里有提按，起笔顿、收笔出锋。")
        }
        SettingsRowDivider()
        // 2. 颜色
        Column(Modifier.settingsSearchAnchor("笔迹颜色").fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("颜色", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                INK_COLOR_PRESETS.forEach { preset ->
                    val argb = preset.argb
                    InkSwatch(tag = "handwriting-ink-color:${preset.label}", label = preset.label,
                        selected = current == argb,
                        onClick = {
                            customOpen = false
                            onChange(prefs.copy(handwriting = prefs.handwriting.copy(handwritingInkColor = argb)))
                        }) {
                        if (argb == null) {
                            // 跟随主题：一半主题墨色、一半键面底色，看得出它跟着底下那块走。
                            Canvas(Modifier.fillMaxSize()) {
                                drawCircle(themeInk)
                                drawArc(keyFace, startAngle = 90f, sweepAngle = 180f, useCenter = true,
                                    topLeft = Offset.Zero, size = size)
                            }
                        } else {
                            Box(Modifier.fillMaxSize().background(inkColorOf(argb)))
                        }
                    }
                }
                // 自定义颜色：彩虹点，点一下展开下面的两条滑杆。
                InkSwatch(tag = "handwriting-ink-color:custom", label = "自定义颜色", selected = customSelected,
                    onClick = {
                        // 展开时两条滑杆先对齐到现在用的颜色，免得一展开就变成另一个色。
                        if (!customOpen) {
                            val hsv = inkHsvOf(startColor)
                            hue = hsv[0]
                            brightness = hsv[2]
                        }
                        customOpen = !customOpen
                    }) {
                    Box(Modifier.fillMaxSize().background(Brush.sweepGradient(RAINBOW_HUES)))
                }
            }
            if (customOpen) {
                Text("色相：${hue.roundToInt()}°")
                InkSlider(tag = "handwriting-ink-hue", value = hue, valueRange = 0f..360f, steps = 0,
                    gradient = Brush.horizontalGradient(RAINBOW_HUES), thumb = ink,
                    onValueChange = { hue = it },
                    onValueChangeFinished = { onChange(prefs.copy(handwriting = prefs.handwriting.copy(handwritingInkColor = inkArgbOf(hue, brightness)))) })
                Text("明度：${(brightness * 100).roundToInt()}%")
                InkSlider(tag = "handwriting-ink-lightness", value = brightness, valueRange = 0.15f..0.95f, steps = 15,
                    gradient = Brush.horizontalGradient(
                        listOf(inkColorOf(inkArgbOf(hue, 0.15f)), inkColorOf(inkArgbOf(hue, 0.95f)))),
                    thumb = ink,
                    onValueChange = { brightness = it },
                    onValueChangeFinished = { onChange(prefs.copy(handwriting = prefs.handwriting.copy(handwritingInkColor = inkArgbOf(hue, brightness)))) })
            }
            SettingsNote(if (customOpen) "自定义颜色的饱和度固定 70%，只调色相和明度；颜色原样用，不按底色自动调深浅。"
            else "跟键盘主题时用主题墨色；颜色原样用，不按底色自动调深浅。")
            HandwritingInkSample(prefs.handwritingInkStyle, ink, prefs.handwritingInkWidth)
        }
        SettingsRowDivider()
        // 3. 粗细
        Column(Modifier.settingsSearchAnchor("笔迹粗细").fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 拖动时只改本地值，松手才存；示意笔迹跟着本地值走，看得见变化。
            var width by remember(prefs.handwritingInkWidth) { mutableFloatStateOf(prefs.handwritingInkWidth) }
            Text("粗细：${(width * 100).roundToInt()}%", style = MaterialTheme.typography.titleSmall)
            Slider(value = width, modifier = Modifier.testTag("handwriting-ink-width"),
                onValueChange = { width = normalizeHandwritingInkWidth(it) },
                onValueChangeFinished = { onChange(prefs.copy(handwriting = prefs.handwriting.copy(handwritingInkWidth = width))) },
                valueRange = 0.6f..2f, steps = 13)
            SettingsNote("60%–200%，100% 是原来的粗细。")
            HandwritingInkSample(prefs.handwritingInkStyle, ink, width)
        }
    }
}

/** 一个色点：外圈是选中描边（强调色），里面由 [content] 画出这个预设的样子。 */
@Composable
private fun InkSwatch(
    tag: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.testTag(tag).size(34.dp).clip(CircleShape).clickable(onClick = onClick)
        .border(if (selected) 2.dp else 0.5.dp, ring, CircleShape)
        .padding(if (selected) 3.dp else 4.dp)
        .semantics { this.selected = selected; contentDescription = label },
        contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().clip(CircleShape), content = content)
    }
}

/** 色相、明度共用一条滑杆：轨道整条按渐变自己画，拇指是当前笔色（白圈压边，彩虹上也看得见）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InkSlider(
    tag: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    gradient: Brush,
    thumb: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Slider(value = value, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange, steps = steps, modifier = Modifier.testTag(tag),
        colors = SliderDefaults.colors(activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
        thumb = {
            Box(Modifier.size(18.dp).clip(CircleShape).background(thumb)
                .border(1.5.dp, Color.White, CircleShape).border(0.5.dp, Color.Black.copy(alpha = .3f), CircleShape))
        },
        track = { _ ->
            Spacer(Modifier.fillMaxWidth().height(12.dp).drawBehind {
                // Slider 在两端给拇指各让半个直径，轨道补到整行宽，两头圆角才对得上。
                val cap = size.height / 2f
                drawRoundRect(gradient, Offset(-cap, 0f), Size(size.width + cap * 2f, size.height), CornerRadius(cap))
            })
        })
}

/**
 * 示意笔迹：一块模拟键面（键盘主题的键面颜色），用 [renderStrokes] 真画一笔。
 * 样式、颜色、粗细倍率都走真的渲染器和真的路径缓存，设置页看到的就是键盘上会画出来的样子。
 */
@Composable
internal fun HandwritingInkSample(
    style: StrokeStyle,
    ink: Color,
    widthScale: Float,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
) {
    val cache = remember { StrokePathCache() }
    val keyFace = LocalKeyboardPalette.current?.key?.copy(alpha = 1f) ?: MaterialTheme.colorScheme.surface
    BoxWithConstraints(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(6.dp)).background(keyFace)
        .testTag("handwriting-ink-sample:${style.name}")) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        // 宽画布上不要把这一笔横向拉成一条：笔迹按固定宽高比居中，卡片里和整页里的样子一致。
        val boxWidth = minOf(widthPx, heightPx * SAMPLE_ASPECT)
        val boxLeft = (widthPx - boxWidth) / 2f
        // 点按画布尺寸算一次；尺寸没变就沿用同一份点，缓存按笔画对象引用复用路径。
        val stroke = remember(boxLeft, boxWidth, heightPx) { handwritingSampleStroke(boxWidth, heightPx, boxLeft) }
        Canvas(Modifier.fillMaxSize()) {
            renderStrokes(strokes = listOf(stroke), currentStroke = emptyList(), color = ink,
                cache = cache, style = style, params = StrokeStyleParams(widthScale))
        }
    }
}

/** 起笔、收笔的点给得稀（慢），行笔的点给得密（快）：毛笔的提按全靠这个速度差显出来。 */
private const val SAMPLE_ENTRY_MS = 38L
private const val SAMPLE_ARC_MS = 8L
private const val SAMPLE_EXIT_MS = 30L
private const val SAMPLE_ARC_STEPS = 14

/** 示意笔迹的宽高比（宽 ÷ 高）：卡片里和整页里都按这个比例画，不被横向拉长。 */
private const val SAMPLE_ASPECT = 2.6f

/**
 * 示意笔迹的折线（0..1 归一化，y 向下）：竖着落笔（慢，毛笔在这里顿住）→ 折向右下（转角约 115°，
 * 超过毛笔换用角平分线的门槛，转折看得见）→ 一段二次曲线的长弧（快，行笔提起变细）→ 往上收笔（慢，压成锋）。
 * 时间是累加的毫秒，与键盘上真实的点一样；点只有手指的，不带压感。
 */
internal fun handwritingSampleStroke(width: Float, height: Float, left: Float = 0f): List<StrokePoint> {
    val points = ArrayList<StrokePoint>(32)
    var timeMs = 0L
    fun add(x: Float, y: Float, step: Long) {
        timeMs += step
        points += StrokePoint(left + x * width, y * height, timeMs = timeMs)
    }
    // 起笔：从上往下压，点稀疏。
    listOf(0.24f to 0.10f, 0.235f to 0.20f, 0.228f to 0.30f, 0.22f to 0.40f, 0.21f to 0.50f, 0.205f to 0.58f)
        .forEachIndexed { i, (x, y) -> add(x, y, if (i == 0) 0L else SAMPLE_ENTRY_MS) }
    // 转折后的长弧：二次曲线，点密。
    val startX = 0.205f
    val startY = 0.58f
    val controlX = 0.52f
    val controlY = 0.46f
    val endX = 0.86f
    val endY = 0.66f
    for (i in 1..SAMPLE_ARC_STEPS) {
        val t = i / SAMPLE_ARC_STEPS.toFloat()
        val u = 1f - t
        add(u * u * startX + 2f * u * t * controlX + t * t * endX,
            u * u * startY + 2f * u * t * controlY + t * t * endY, SAMPLE_ARC_MS)
    }
    // 收笔：往上收，点又变稀。
    listOf(0.895f to 0.60f, 0.925f to 0.52f, 0.95f to 0.42f).forEach { (x, y) -> add(x, y, SAMPLE_EXIT_MS) }
    return points
}
