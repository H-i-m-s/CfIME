package com.kingzcheung.xime.ui.settings

import android.graphics.Bitmap
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.StudioImageCropTransform
import com.kingzcheung.xime.settings.StudioSkinImageManager
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class SkinCropTarget(
    val title: String,
    val animatedTitle: String,
    val aspectRatio: Float,
    val outputWidth: Int,
    val outputHeight: Int,
    val prefix: String,
    val preserveAlpha: Boolean,
    val isKeyboardBg: Boolean,
    val sampleLabel: String = "",
) {
    UNIFIED_KEY_OVERLAY_LIGHT("裁剪整图按键皮肤", "调整整图按键动图", 1.5f, 1080, 720, "key_ov_light", true, true),
    UNIFIED_KEY_OVERLAY_DARK("裁剪深色专用整图按键皮肤", "调整深色整图按键动图", 1.5f, 1080, 720, "key_ov_dark", true, true),
    SPACE_KEY("裁剪空格键贴图", "调整空格键动图", 3.5f, 560, 160, "key_space", true, false, "空格"),
    ENTER_KEY("裁剪回车键贴图", "调整回车键动图", 1.35f, 320, 240, "key_enter", true, false, "↵"),
    SINGLE_KEY("裁剪单键独立贴图", "调整单键独立动图", 0.9f, 240, 266, "key_single", true, false, "键"),
    VOICE_ORB("裁剪单钮语音球贴图", "调整单钮语音球动图", 1.0f, 256, 256, "voice_orb", true, false, ""),
    VOICE_BAR_BG("裁剪语音条背景图", "调整语音条背景动图", 2.38f, 720, 302, "voice_bar_bg", true, false, ""),
    VOICE_BAR_KEY("裁剪语音条按键贴图", "调整语音条按键动图", 1.15f, 320, 278, "voice_bar_key", true, false, ""),
    PREEDIT_BG_DOCKED("裁剪贴边编码区背景图", "调整贴边编码区动图", 3.6f, 720, 200, "preedit_dock", true, false, "da'kl'Bvj"),
    PREEDIT_BG_FLOATING("裁剪悬浮编码区背景图", "调整悬浮编码区动图", 3.6f, 720, 200, "preedit_float", true, false, "da'kl'Bvj"),
}

internal const val STUDIO_MIN_CROP_ASPECT = 0.45f
internal const val STUDIO_MAX_CROP_ASPECT = 6.5f

/** 按目标长边与实际宽高比计算静态图导出尺寸，保证预览框与真实按键/键区比例严格一致。 */
internal fun resolveCropOutputSize(
    target: SkinCropTarget,
    aspectRatioOverride: Float? = null,
): Pair<Int, Int> {
    val ratio = (aspectRatioOverride ?: target.aspectRatio).coerceIn(STUDIO_MIN_CROP_ASPECT, STUDIO_MAX_CROP_ASPECT)
    if (aspectRatioOverride == null) return target.outputWidth to target.outputHeight
    val longSide = max(target.outputWidth, target.outputHeight).coerceAtLeast(160)
    return if (ratio >= 1f) {
        val w = longSide
        val h = (longSide / ratio).roundToInt().coerceAtLeast(96)
        w to h
    } else {
        val h = longSide
        val w = (longSide * ratio).roundToInt().coerceAtLeast(96)
        w to h
    }
}

/**
 * 内置简易皮肤图片裁剪与适配编辑器：
 * - 支持双指捏合缩放 / 单指拖动微调位置，也提供精确滑块（缩放、左右、上下）；
 * - 静态图按输出尺寸裁剪导出；动图无损保留原动画并仅记录裁剪/取景参数，支持实时动画预览与二次调位置；
 * - 键盘背景模式按真实键区比例叠加 4 排键区参考线；按键/编码区贴图模式按当前布局实际按键比例显示。
 */
@Composable
internal fun StudioSkinEditorDialog(
    target: SkinCropTarget,
    sourceBitmap: Bitmap,
    isDarkPreview: Boolean,
    saving: Boolean = false,
    isAnimated: Boolean = false,
    isReAdjust: Boolean = false,
    initialCrop: StudioImageCropTransform? = null,
    animatedPreviewUri: Uri? = null,
    animatedPreviewFile: File? = null,
    aspectRatioOverride: Float? = null,
    onDismiss: () -> Unit,
    onConfirm: (scale: Float, panXFraction: Float, panYFraction: Float, veil: Float) -> Unit,
) {
    val context = LocalContext.current
    val previewImage = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
    val effectiveAspectRatio = (aspectRatioOverride ?: target.aspectRatio).coerceIn(STUDIO_MIN_CROP_ASPECT, STUDIO_MAX_CROP_ASPECT)
    val (resolvedOutW, resolvedOutH) = remember(target, aspectRatioOverride) {
        resolveCropOutputSize(target, aspectRatioOverride)
    }
    val init = initialCrop ?: StudioImageCropTransform.DEFAULT
    var scale by remember(sourceBitmap, initialCrop) {
        mutableFloatStateOf(init.scale.coerceIn(StudioImageCropTransform.MIN_SCALE, StudioImageCropTransform.MAX_SCALE))
    }
    var panX by remember(sourceBitmap, initialCrop) { mutableFloatStateOf(init.panX.coerceIn(-1f, 1f)) }
    var panY by remember(sourceBitmap, initialCrop) { mutableFloatStateOf(init.panY.coerceIn(-1f, 1f)) }

    var animatedDrawable by remember(animatedPreviewUri, animatedPreviewFile, isAnimated) {
        mutableStateOf<Drawable?>(null)
    }
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(animatedPreviewUri, animatedPreviewFile, isAnimated) {
        if (!isAnimated || (animatedPreviewUri == null && animatedPreviewFile == null)) {
            animatedDrawable = null
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            StudioSkinImageManager.decodeAnimatedPreviewDrawable(
                context = context,
                uri = animatedPreviewUri,
                file = animatedPreviewFile,
            )
        }
        animatedDrawable = decoded
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && decoded is AnimatedImageDrawable) {
            decoded.start()
            while (isActive) {
                withFrameNanos {
                    frameTick = frameTick + 1
                }
            }
        }
    }

    DisposableEffect(animatedDrawable) {
        val current = animatedDrawable
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && current is AnimatedImageDrawable) {
                runCatching { current.stop() }
            }
        }
    }

    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    val activeForm = remember(context, target.isKeyboardBg) {
        if (target.isKeyboardBg) detectActiveFormChip(context) else KeyboardFormChip.QWERTY
    }
    val bodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val outlineCells = remember(target.isKeyboardBg, activeForm, customStyle, inputSettings, bodyMetrics) {
        if (target.isKeyboardBg) {
            buildStudioKeyboardOutlineCells(
                form = activeForm,
                customStyle = customStyle,
                inputSettings = inputSettings,
                bodyMetrics = bodyMetrics,
            )
        } else emptyList()
    }
    val outlineCornerDp = remember(context) { KeysConfigHelper.getKeyboardKeyConfig().cornerRadius.coerceIn(0, 16).toFloat() }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isAnimated) target.animatedTitle else target.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (isAnimated) {
                                "无损保留动图，支持缩小或放大后拖动自由摆放"
                            } else {
                                "支持缩小居中或自由摆放，导出 ${resolvedOutW}x${resolvedOutH} 适配文件"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            enabled = !saving,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            onClick = {
                                val srcW = (animatedDrawable?.intrinsicWidth?.takeIf { it > 0 } ?: sourceBitmap.width).toFloat()
                                val srcH = (animatedDrawable?.intrinsicHeight?.takeIf { it > 0 } ?: sourceBitmap.height).toFloat()
                                scale = StudioImageCropTransform.fitInsideScale(
                                    srcWidth = srcW,
                                    srcHeight = srcH,
                                    dstWidth = resolvedOutW.toFloat(),
                                    dstHeight = resolvedOutH.toFloat(),
                                )
                                panX = 0f
                                panY = 0f
                            },
                        ) { Text("完整适应") }
                        TextButton(
                            enabled = !saving,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            onClick = {
                                scale = 1.0f
                                panX = 0f
                                panY = 0f
                            },
                        ) { Text("居中复位") }
                    }
                }

                // 实时裁剪视口：严格按真实键盘键区 / 当前布局按键的宽高比显示
                val previewBoxModifier = if (target.isKeyboardBg || effectiveAspectRatio >= 1.8f) {
                    Modifier.fillMaxWidth().aspectRatio(effectiveAspectRatio)
                } else {
                    Modifier
                        .height(170.dp)
                        .aspectRatio(effectiveAspectRatio)
                        .align(Alignment.CenterHorizontally)
                }

                Box(
                    modifier = previewBoxModifier
                        .clip(
                            if (target == SkinCropTarget.VOICE_ORB) androidx.compose.foundation.shape.CircleShape
                            else RoundedCornerShape(if (target.isKeyboardBg) 14.dp else 18.dp),
                        )
                        .pointerInput(sourceBitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(
                                    StudioImageCropTransform.MIN_SCALE,
                                    StudioImageCropTransform.MAX_SCALE,
                                )
                                scale = nextScale
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val srcW = (animatedDrawable?.intrinsicWidth?.takeIf { it > 0 } ?: sourceBitmap.width).toFloat().coerceAtLeast(1f)
                                val srcH = (animatedDrawable?.intrinsicHeight?.takeIf { it > 0 } ?: sourceBitmap.height).toFloat().coerceAtLeast(1f)
                                val baseScale = max(w / srcW, h / srcH)
                                val drawW = srcW * baseScale * nextScale
                                val drawH = srcH * baseScale * nextScale
                                val panRangeX = abs(drawW - w) / 2f
                                val panRangeY = abs(drawH - h) / 2f
                                if (panRangeX > 1f) panX = (panX + pan.x / panRangeX).coerceIn(-1f, 1f)
                                if (panRangeY > 1f) panY = (panY + pan.y / panRangeY).coerceIn(-1f, 1f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // 透明贴图棋盘格底
                        if (target.preserveAlpha) {
                            val cell = 10.dp.toPx()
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
                        }
                        val anim = animatedDrawable
                        val srcW = (anim?.intrinsicWidth?.takeIf { it > 0 } ?: previewImage.width).toFloat().coerceAtLeast(1f)
                        val srcH = (anim?.intrinsicHeight?.takeIf { it > 0 } ?: previewImage.height).toFloat().coerceAtLeast(1f)
                        val bounds = StudioImageCropTransform(scale, panX, panY).computeDrawBounds(
                            srcWidth = srcW,
                            srcHeight = srcH,
                            dstWidth = size.width,
                            dstHeight = size.height,
                        )
                        val left = bounds.left.roundToInt()
                        val top = bounds.top.roundToInt()
                        val w = bounds.width.roundToInt().coerceAtLeast(1)
                        val h = bounds.height.roundToInt().coerceAtLeast(1)

                        if (anim != null) {
                            @Suppress("UNUSED_EXPRESSION")
                            frameTick
                            drawIntoCanvas { canvas ->
                                anim.setBounds(left, top, left + w, top + h)
                                anim.alpha = 255
                                anim.draw(canvas.nativeCanvas)
                            }
                        } else {
                            drawImage(
                                image = previewImage,
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize(w, h),
                            )
                        }

                        if (target.isKeyboardBg) {
                            // 按当前真实生效键盘布局绘制轮廓参考线（含数字行、第二排留白、隐藏底排键、九键/笔画/14键与合并回车）
                            val outline = (if (isDarkPreview) Color.White else Color.Black).copy(alpha = 0.30f)
                            val keyFill = (if (isDarkPreview) Color.White else Color.Black).copy(alpha = 0.08f)
                            val pad = 4.dp.toPx()
                            val innerW = (size.width - pad * 2f).coerceAtLeast(1f)
                            val innerH = (size.height - pad * 2f).coerceAtLeast(1f)
                            val halfGapX = 1.5.dp.toPx()
                            val halfGapY = 2.dp.toPx()
                            val cornerPx = (outlineCornerDp * 0.65f).dp.toPx().coerceIn(0f, 8.dp.toPx())
                            outlineCells.forEach { cell ->
                                val x = pad + cell.xFraction * innerW + halfGapX
                                val y = pad + cell.yFraction * innerH + halfGapY
                                val w = (cell.widthFraction * innerW - halfGapX * 2f).coerceAtLeast(2f)
                                val h = (cell.heightFraction * innerH - halfGapY * 2f).coerceAtLeast(2f)
                                drawRoundRect(
                                    color = keyFill,
                                    topLeft = Offset(x, y),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(cornerPx),
                                )
                                drawRoundRect(
                                    color = outline,
                                    topLeft = Offset(x, y),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(cornerPx),
                                    style = Stroke(width = 0.8.dp.toPx()),
                                )
                            }
                        } else if (target == SkinCropTarget.VOICE_ORB) {
                            drawCircle(
                                color = Color(0x883B82F6),
                                radius = (minOf(size.width, size.height) / 2f - 1.dp.toPx()).coerceAtLeast(1f),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        } else {
                            drawRoundRect(
                                color = Color(0x883B82F6),
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = CornerRadius(18.dp.toPx()),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }

                    if (!target.isKeyboardBg && target.sampleLabel.isNotEmpty()) {
                        val isPreedit = target == SkinCropTarget.PREEDIT_BG_DOCKED || target == SkinCropTarget.PREEDIT_BG_FLOATING
                        Text(
                            text = target.sampleLabel,
                            fontSize = if (isPreedit) 18.sp else 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDarkPreview) Color.White.copy(alpha = 0.9f) else Color(0xFF1F1F1F).copy(alpha = 0.9f),
                        )
                    }
                }

                // 精确滑块区
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("缩放倍率", style = MaterialTheme.typography.labelMedium)
                        Text("${String.format("%.2f", scale)}x", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = scale,
                        onValueChange = { scale = it },
                        valueRange = StudioImageCropTransform.MIN_SCALE..StudioImageCropTransform.MAX_SCALE,
                    )

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("左右位置", style = MaterialTheme.typography.labelMedium)
                        Text("${(panX * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(value = panX, onValueChange = { panX = it }, valueRange = -1f..1f)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("上下位置", style = MaterialTheme.typography.labelMedium)
                        Text("${(panY * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(value = panY, onValueChange = { panY = it }, valueRange = -1f..1f)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !saving,
                        onClick = { onConfirm(scale, panX, panY, 0f) },
                    ) {
                        Text(
                            when {
                                saving -> "处理中…"
                                isAnimated && isReAdjust -> "保存位置"
                                isAnimated -> "应用动图"
                                else -> "裁剪并应用"
                            }
                        )
                    }
                }
            }
        }
    }
}
