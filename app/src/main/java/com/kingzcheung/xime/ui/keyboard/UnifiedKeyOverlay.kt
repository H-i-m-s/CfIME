package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleDark
import com.kingzcheung.xime.settings.StudioImageCropTransform
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import kotlin.math.roundToInt

/**
 * 整图覆盖按键皮肤的键区容器坐标持有者：
 * 外层键区网格更新 snapshot 状态，仅在每颗键帽的绘制阶段读取，不触发组合重组；
 * 调节键宽、行高、键盘高度或圆角时零错位、零额外切片内存，且首帧即自动对齐。
 */
internal class UnifiedKeyOverlayHost {
    var boundsInRoot: Rect by mutableStateOf(Rect.Zero)
}

internal val LocalUnifiedKeyOverlayHost = staticCompositionLocalOf<UnifiedKeyOverlayHost?> { null }

internal fun Modifier.registerUnifiedKeyOverlayHost(host: UnifiedKeyOverlayHost): Modifier =
    onGloballyPositioned { coords ->
        val next = coords.boundsInRoot()
        if (host.boundsInRoot != next) {
            host.boundsInRoot = next
        }
    }

@Composable
internal fun rememberUnifiedKeyOverlayImage(
    customStyle: KeyCustomStyleConfig = LocalKeyCustomStyleConfig.current,
    isDark: Boolean = LocalKeyCustomStyleDark.current,
    keyId: String? = null,
): ImageBitmap? {
    val file = customStyle.resolveUnifiedKeyOverlayFile(isDark, keyId)
    return rememberStudioSkinImage(file, StudioSkinImageBucket.BACKGROUND)
}

/**
 * 在键帽 `.clip(keyClipShape)` 内部按层绘制键帽皮肤：
 * 1. [unifiedOverlayImage]（全局整图，按 [LocalUnifiedKeyOverlayHost] 实时坐标无缝裁切）；
 * 2. [singleKeyBgOverlay]（开启「允许单键皮肤叠加/覆盖」时的单键背景色，不透明为替换、半透明为叠加染色）；
 * 3. [singleKeyImage]（单键独立贴图/动图，实图盖住底层、透明 PNG/GIF 自然叠在整图之上）。
 */
internal fun Modifier.drawKeyCapSkinImage(
    unifiedOverlayImage: ImageBitmap?,
    unifiedOverlayAlpha: Float,
    singleKeyImage: ImageBitmap?,
    singleKeyAlpha: Float,
    isPressed: Boolean = false,
    singleKeyBgOverlay: Color? = null,
    unifiedOverlayCrop: StudioImageCropTransform? = null,
    singleKeyCrop: StudioImageCropTransform? = null,
): Modifier {
    val hasBgOverlay = singleKeyBgOverlay != null && singleKeyBgOverlay.alpha > 0.001f
    if (unifiedOverlayImage == null && singleKeyImage == null && !hasBgOverlay) return this
    return composed {
        val host = LocalUnifiedKeyOverlayHost.current
        val currentStyle = LocalKeyCustomStyleConfig.current
        val effectiveUnifiedCrop = unifiedOverlayCrop
            ?: currentStyle.resolveUnifiedKeyOverlayCrop(LocalKeyCustomStyleDark.current)
        val unifiedOnTop = currentStyle.skinImages.unifiedKeyOverlayOnTop
        val unifiedAnimated = rememberStudioAnimatedSkin(unifiedOverlayImage)
        val singleAnimated = rememberStudioAnimatedSkin(singleKeyImage)
        var selfBounds by remember { mutableStateOf(Rect.Zero) }
        val trackBounds = if (unifiedOverlayImage != null && host != null) {
            Modifier.onGloballyPositioned { coords ->
                val next = coords.boundsInRoot()
                if (selfBounds != next) {
                    selfBounds = next
                }
            }
        } else Modifier
        this.then(trackBounds).drawBehind {
            val pressFactor = if (isPressed) 0.78f else 1f
            fun drawUnifiedLayer() {
                if (unifiedOverlayImage == null) return
                val alpha = (unifiedOverlayAlpha * pressFactor).coerceIn(0f, 1f)
                val srcW = (unifiedAnimated?.width ?: unifiedOverlayImage.width).toFloat().coerceAtLeast(1f)
                val srcH = (unifiedAnimated?.height ?: unifiedOverlayImage.height).toFloat().coerceAtLeast(1f)
                val hostRect = host?.boundsInRoot ?: Rect.Zero
                val keyRect = selfBounds
                // 无合法宿主坐标时（如候选展开页右侧栏等独立按钮）跳过整图绘制，避免把整张图缩绘平铺进单颗按键。
                if (hostRect.width > 1f && hostRect.height > 1f && keyRect.width > 0.5f && keyRect.height > 0.5f) {
                    val cropTransform = effectiveUnifiedCrop ?: StudioImageCropTransform.DEFAULT
                    val b = cropTransform.computeDrawBounds(srcW, srcH, hostRect.width, hostRect.height)
                    val drawW = b.width.roundToInt().coerceAtLeast(1)
                    val drawH = b.height.roundToInt().coerceAtLeast(1)
                    val dx = (b.left - (keyRect.left - hostRect.left)).roundToInt()
                    val dy = (b.top - (keyRect.top - hostRect.top)).roundToInt()
                    val dstOffset = IntOffset(dx, dy)
                    val dstSize = IntSize(drawW, drawH)
                    if (unifiedAnimated != null) {
                        drawStudioAnimatedSkin(unifiedAnimated, dstOffset, dstSize, alpha)
                    } else {
                        drawImage(
                            image = unifiedOverlayImage,
                            dstOffset = dstOffset,
                            dstSize = dstSize,
                            alpha = alpha,
                        )
                    }
                }
            }
            fun drawSingleKeyLayer() {
                if (hasBgOverlay && singleKeyBgOverlay != null) {
                    val overlayColor = if (isPressed) {
                        Color(
                            red = (singleKeyBgOverlay.red * 0.82f).coerceIn(0f, 1f),
                            green = (singleKeyBgOverlay.green * 0.82f).coerceIn(0f, 1f),
                            blue = (singleKeyBgOverlay.blue * 0.82f).coerceIn(0f, 1f),
                            alpha = singleKeyBgOverlay.alpha,
                        )
                    } else singleKeyBgOverlay
                    drawRect(color = overlayColor)
                }
                if (singleKeyImage != null) {
                    val alpha = (singleKeyAlpha * pressFactor).coerceIn(0f, 1f)
                    val srcW = (singleAnimated?.width ?: singleKeyImage.width).toFloat().coerceAtLeast(1f)
                    val srcH = (singleAnimated?.height ?: singleKeyImage.height).toFloat().coerceAtLeast(1f)
                    val cropTransform = singleKeyCrop ?: StudioImageCropTransform.DEFAULT
                    val b = cropTransform.computeDrawBounds(srcW, srcH, size.width, size.height)
                    val drawW = b.width.roundToInt().coerceAtLeast(1)
                    val drawH = b.height.roundToInt().coerceAtLeast(1)
                    val dx = b.left.roundToInt()
                    val dy = b.top.roundToInt()
                    if (singleAnimated != null) {
                        drawStudioAnimatedSkin(singleAnimated, IntOffset(dx, dy), IntSize(drawW, drawH), alpha)
                    } else {
                        drawImage(
                            image = singleKeyImage,
                            dstOffset = IntOffset(dx, dy),
                            dstSize = IntSize(drawW, drawH),
                            alpha = alpha,
                        )
                    }
                }
            }
            if (unifiedOnTop) {
                drawSingleKeyLayer()
                drawUnifiedLayer()
            } else {
                drawUnifiedLayer()
                drawSingleKeyLayer()
            }
        }
    }
}
