package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

/**
 * 图标键的图标位图缓存。
 *
 * 功能键（删除、回车、符号、语音、方向键……）是用矢量图标画的。矢量图标每画一次都要把路径描述从头解析一遍、
 * 逐段连成一条 Path；键盘整块重画时每个图标键都重做一次，真机上单帧能占到三十多毫秒。这里把图标渲染成
 * 一张位图，之后每帧只画这张位图，路径解析只发生在第一次。
 *
 * 缓存放在组合之外（进程内单例），不用 remember：整块键盘重画时组合节点可能被重建，remember 会跟着失效，
 * 缓存就白做了。
 *
 * 键由图标本体、目标像素尺寸和排版方向一起决定：
 *  - 图标本体：不同图标是不同图；
 *  - 像素尺寸：图标在窄键盘上会被缩小，只按图标做键会拿到别的尺寸的位图；
 *  - 排版方向：从右到左的语言里，自动镜像的图标（删除、回车）会左右翻转，翻转发生在渲染时，转成位图后
 *    就固定下来了，方向也得进键里。
 *
 * 颜色不进键：图标按原样渲染成带透明度的位图，画的时候用颜色滤镜套上目标颜色，换主题、滑动时图标变色
 * 都不需要重新渲染。缓存最多留 [LIMIT] 张，满了丢最久没用过的那张（图标尺寸只有几种，正常到不了上限）。
 */
internal object KeyIconBitmapCache {
    /** 缓存上限。一个图标在一种尺寸、一种排版方向下占一条，几十条足够覆盖所有键盘。 */
    private const val LIMIT = 64

    /** 按最近使用排序（最近用过的在最后）；满了从头上丢。 */
    private val bitmaps = LinkedHashMap<Key, ImageBitmap>(32, 0.75f, true)

    private data class Key(
        val painter: Painter,
        val widthPx: Int,
        val heightPx: Int,
        val layoutDirection: LayoutDirection,
    )

    /**
     * 取 [painter] 在 [widthPx] × [heightPx] 下的位图，第一次要时渲染，之后直接给。
     * 尺寸不合法或渲染失败时返回 null，调用方自己退回逐帧画。
     */
    @Synchronized
    fun get(
        painter: Painter,
        widthPx: Int,
        heightPx: Int,
        density: Density,
        layoutDirection: LayoutDirection,
    ): ImageBitmap? {
        if (widthPx <= 0 || heightPx <= 0) return null
        val key = Key(painter, widthPx, heightPx, layoutDirection)
        bitmaps[key]?.let { return it }
        val image = runCatching { render(painter, widthPx, heightPx, density, layoutDirection) }.getOrNull()
            ?: return null
        bitmaps[key] = image
        while (bitmaps.size > LIMIT) bitmaps.remove(bitmaps.keys.first())
        return image
    }

    /** 按实际像素尺寸渲染一份，不先画小图再放大。 */
    private fun render(
        painter: Painter,
        widthPx: Int,
        heightPx: Int,
        density: Density,
        layoutDirection: LayoutDirection,
    ): ImageBitmap {
        val image = ImageBitmap(widthPx, heightPx)
        val targetSize = Size(widthPx.toFloat(), heightPx.toFloat())
        // 画布和要画的尺寸一样大，图标正好铺满，不留边也不缩放；排版方向照传，自动镜像的图标才会翻对。
        CanvasDrawScope().draw(density, layoutDirection, Canvas(image), targetSize) {
            with(painter) { draw(targetSize) }
        }
        return image
    }
}

/**
 * 图标键的图标：语义、尺寸和原来的 [androidx.compose.material3.Icon] 一样，画的时候走 [KeyIconBitmapCache]。
 *
 * 只有一条不同：颜色在画的时候用颜色滤镜套上，所以同一个图标换色不用重做位图。
 * 缓存取不到（尺寸为 0 或者渲染失败）时退回直接把图标画在当前画布上，至少图标还在。
 */
@Composable
internal fun CachedIcon(
    painter: Painter,
    tint: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val colorFilter = remember(tint) { ColorFilter.tint(tint) }
    // 和 Material 的 Icon 一样：给了描述才建语义节点，读屏念的就是这句话。
    val semanticsModifier = remember(contentDescription) {
        if (contentDescription == null) {
            Modifier
        } else {
            Modifier.semantics {
                this.contentDescription = contentDescription
                this.role = Role.Image
            }
        }
    }
    Box(
        modifier
            .drawBehind {
                val widthPx = size.width.roundToInt()
                val heightPx = size.height.roundToInt()
                val bitmap = KeyIconBitmapCache.get(painter, widthPx, heightPx, density, layoutDirection)
                if (bitmap != null) {
                    drawImage(bitmap, colorFilter = colorFilter)
                } else {
                    with(painter) { draw(size) }
                }
            }
            .then(semanticsModifier)
    )
}
