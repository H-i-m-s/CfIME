package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 纯 Kotlin HSVA 表示，便于 JVM 单测且无浮点漂移。 */
internal data class StudioHsva(
    val h: Float, // 0..360
    val s: Float, // 0..1
    val v: Float, // 0..1
    val a: Float, // 0..1
) {
    fun toArgb(): Int {
        val hh = ((h % 360f) + 360f) % 360f
        val ss = s.coerceIn(0f, 1f)
        val vv = v.coerceIn(0f, 1f)
        val c = vv * ss
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = vv - c
        val (r1, g1, b1) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val ai = (a.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val ri = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val gi = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val bi = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    companion object {
        fun fromArgb(argb: Int): StudioHsva {
            val a = ((argb ushr 24) and 0xFF) / 255f
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val cMax = max(r, max(g, b))
            val cMin = min(r, min(g, b))
            val delta = cMax - cMin
            val h = when {
                delta < 1e-6f -> 0f
                cMax == r -> 60f * (((g - b) / delta) % 6f)
                cMax == g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }
            val s = if (cMax < 1e-6f) 0f else delta / cMax
            return StudioHsva(h, s, cMax, a)
        }
    }
}

internal fun formatArgbHex(argb: Int, includeAlpha: Boolean = true): String =
    if (includeAlpha) String.format("#%08X", argb)
    else String.format("#%06X", argb and 0xFFFFFF)

internal fun parseHexArgb(raw: String, fallbackAlpha: Int = 0xFF): Int? {
    val clean = raw.trim().removePrefix("#").uppercase()
    return when (clean.length) {
        6 -> clean.toLongOrNull(16)?.let { ((fallbackAlpha and 0xFF) shl 24) or it.toInt() }
        8 -> clean.toLongOrNull(16)?.toInt()
        else -> null
    }
}

private val HUE_RAINBOW = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000),
)

private val QUICK_START_COLORS = listOf(
    0xFFFFFFFF.toInt(),
    0xFFF2F3F7.toInt(),
    0xFF2B2F36.toInt(),
    0xFF14161A.toInt(),
    0xFF3B82F6.toInt(),
    0xFF10B981.toInt(),
    0xFFF472B6.toInt(),
    0xFFA78BFA.toInt(),
    0xFFF59E0B.toInt(),
    0xFFEF4444.toInt(),
)

/**
 * 全自由 HSVA 滑块取色器：
 * - 色相 H（0–360°）、饱和度 S（0–100%）、明度 V（0–100%）、可选透明度 A（0–100%）；
 * - 支持直接输入/粘贴 #RRGGBB 或 #AARRGGBB 色码；
 * - 底部附一排快捷起步色点，但完全不限制颜色范围。
 */
@Composable
internal fun StudioHsvaColorPicker(
    title: String,
    currentArgb: Int?,
    fallbackArgb: Int,
    includeAlpha: Boolean = true,
    fallbackLabel: String = "当前跟随主题默认",
    onColorChange: (Int) -> Unit,
    onReset: (() -> Unit)? = null,
) {
    val effectiveArgb = currentArgb ?: fallbackArgb
    var hsva by remember { mutableStateOf(StudioHsva.fromArgb(effectiveArgb)) }
    // 外部切换色槽或重置时同步滑块，避免纯白/纯黑拖拽时丢失已选色相 H
    LaunchedEffect(effectiveArgb) {
        if (hsva.toArgb() != effectiveArgb) {
            val parsed = StudioHsva.fromArgb(effectiveArgb)
            val preserveHue = parsed.s < 0.01f || parsed.v < 0.01f
            hsva = if (preserveHue) parsed.copy(h = hsva.h) else parsed
        }
    }
    var hexInput by remember(effectiveArgb) { mutableStateOf(formatArgbHex(effectiveArgb, includeAlpha)) }

    fun emit(next: StudioHsva) {
        hsva = next
        val argb = next.toArgb()
        hexInput = formatArgbHex(argb, includeAlpha)
        onColorChange(argb)
    }

    val pureHueColor = remember(hsva.h) { Color(StudioHsva(hsva.h, 1f, 1f, 1f).toArgb()) }
    val opaqueColor = remember(hsva.h, hsva.s, hsva.v) { Color(hsva.copy(a = 1f).toArgb()) }
    val liveColor = Color(hsva.toArgb())

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ColorSwatchPreview(color = liveColor, modifier = Modifier.size(34.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = if (currentArgb == null) fallbackLabel else formatArgbHex(effectiveArgb, includeAlpha),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onReset != null && currentArgb != null) {
                TextButton(
                    onClick = onReset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("恢复默认", fontSize = 12.sp)
                }
            }
        }

        // 1. 色相 H
        GradientColorSlider(
            label = "色相 H",
            valueText = "${hsva.h.roundToInt()}°",
            fraction = (hsva.h / 360f).coerceIn(0f, 1f),
            colors = HUE_RAINBOW,
            thumbColor = pureHueColor,
            onFractionChange = { f -> emit(hsva.copy(h = (f * 360f).coerceIn(0f, 360f))) },
        )

        // 2. 饱和度 S
        GradientColorSlider(
            label = "饱和度 S",
            valueText = "${(hsva.s * 100f).roundToInt()}%",
            fraction = hsva.s.coerceIn(0f, 1f),
            colors = listOf(Color(StudioHsva(hsva.h, 0f, hsva.v, 1f).toArgb()), Color(StudioHsva(hsva.h, 1f, hsva.v, 1f).toArgb())),
            thumbColor = opaqueColor,
            onFractionChange = { f -> emit(hsva.copy(s = f.coerceIn(0f, 1f))) },
        )

        // 3. 明度 V
        GradientColorSlider(
            label = "明度 V",
            valueText = "${(hsva.v * 100f).roundToInt()}%",
            fraction = hsva.v.coerceIn(0f, 1f),
            colors = listOf(Color.Black, Color(StudioHsva(hsva.h, hsva.s, 1f, 1f).toArgb())),
            thumbColor = opaqueColor,
            onFractionChange = { f -> emit(hsva.copy(v = f.coerceIn(0f, 1f))) },
        )

        // 4. 不透明度 A
        if (includeAlpha) {
            GradientColorSlider(
                label = "不透明度 A",
                valueText = "${(hsva.a * 100f).roundToInt()}%",
                fraction = hsva.a.coerceIn(0f, 1f),
                colors = listOf(opaqueColor.copy(alpha = 0f), opaqueColor),
                thumbColor = liveColor,
                checkerboard = true,
                onFractionChange = { f -> emit(hsva.copy(a = f.coerceIn(0f, 1f))) },
            )
        }

        // HEX 色码直输 + 快捷起步色
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = hexInput,
                onValueChange = { text ->
                    hexInput = text.take(9)
                    parseHexArgb(text, fallbackAlpha = (hsva.a * 255f).roundToInt())?.let { parsed ->
                        val next = StudioHsva.fromArgb(parsed).let {
                            if (includeAlpha) it else it.copy(a = 1f)
                        }
                        hsva = next
                        onColorChange(next.toArgb())
                    }
                },
                singleLine = true,
                label = { Text(if (includeAlpha) "色码 #AARRGGBB" else "色码 #RRGGBB", fontSize = 11.sp) },
                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                modifier = Modifier.width(142.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("快捷起步", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QUICK_START_COLORS.take(5).forEach { swatch ->
                        QuickSwatchDot(swatch) {
                            val next = StudioHsva.fromArgb(swatch).copy(a = if (includeAlpha) hsva.a else 1f)
                            emit(next)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QUICK_START_COLORS.drop(5).forEach { swatch ->
                        QuickSwatchDot(swatch) {
                            val next = StudioHsva.fromArgb(swatch).copy(a = if (includeAlpha) hsva.a else 1f)
                            emit(next)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSwatchDot(argb: Int, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(1.dp, outline, CircleShape)
            .clickable(onClick = onClick)
    )
}

@Composable
internal fun ColorSwatchPreview(color: Color, modifier: Modifier = Modifier) {
    val border = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, border, RoundedCornerShape(8.dp))
    ) {
        val cell = 6.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) Color(0xFFE5E7EB) else Color(0xFFFFFFFF),
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell),
                )
            }
        }
        drawRect(color = color)
    }
}

@Composable
private fun GradientColorSlider(
    label: String,
    valueText: String,
    fraction: Float,
    colors: List<Color>,
    thumbColor: Color,
    checkerboard: Boolean = false,
    onFractionChange: (Float) -> Unit,
) {
    val currentCallback by rememberUpdatedState(onFractionChange)
    var widthPx by remember { mutableIntStateOf(1) }
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        currentCallback((offset.x / widthPx.toFloat()).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        currentCallback((change.position.x / widthPx.toFloat()).coerceIn(0f, 1f))
                    }
                }
        ) {
            val trackH = 12.dp.toPx()
            val thumbR = 9.dp.toPx()
            val pad = thumbR
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val top = (size.height - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            if (checkerboard) {
                val cell = 4.dp.toPx()
                val cols = floor(usableW / cell).toInt() + 1
                val rows = floor(trackH / cell).toInt() + 1
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val x = pad + c * cell
                        val y = top + r * cell
                        val w = min(cell, pad + usableW - x)
                        val h = min(cell, top + trackH - y)
                        if (w > 0f && h > 0f) {
                            drawRect(
                                color = if ((r + c) % 2 == 0) Color(0xFFD1D5DB) else Color(0xFFFFFFFF),
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                            )
                        }
                    }
                }
            }
            drawRoundRect(
                brush = Brush.horizontalGradient(colors = colors, startX = pad, endX = pad + usableW),
                topLeft = Offset(pad, top),
                size = Size(usableW, trackH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = outlineColor,
                topLeft = Offset(pad, top),
                size = Size(usableW, trackH),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )
            val cx = pad + usableW * fraction.coerceIn(0f, 1f)
            val cy = size.height / 2f
            drawCircle(color = Color.White, radius = thumbR + 1.5.dp.toPx(), center = Offset(cx, cy))
            drawCircle(color = Color(0x33000000), radius = thumbR + 1.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            drawCircle(color = thumbColor, radius = thumbR - 1.dp.toPx(), center = Offset(cx, cy))
        }
    }
}
