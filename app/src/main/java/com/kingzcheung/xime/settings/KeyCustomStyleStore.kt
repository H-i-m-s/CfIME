package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 视觉工坊全局全自由调色板覆盖（浅色 / 深色分开保存，每个色槽均携带完整 ARGB 透明度）。
 * 所有字段均为可选，null 表示继承当前主题默认色。
 */
data class StudioPaletteOverride(
    /** 键盘整体底色（支持半透明叠在背景图上）。 */
    val keyboardBgArgb: Int? = null,
    /** 底部留白 / 底部导航区背景色。 */
    val bottomBarBgArgb: Int? = null,
    /** 候选栏背景色。 */
    val candidateBarBgArgb: Int? = null,
    /** 普通按键（字母/数字）底色。 */
    val keyBgArgb: Int? = null,
    /** 普通按键主字色。 */
    val keyTextArgb: Int? = null,
    /** 按键角标 / 上滑提示副字色。 */
    val keySubTextArgb: Int? = null,
    /** 功能键（Shift / 删除 / 符号 / 切换语言等）底色。 */
    val functionKeyBgArgb: Int? = null,
    /** 功能键文字与图标色。 */
    val functionKeyTextArgb: Int? = null,
    /** 回车 / 发送键底色。 */
    val enterKeyBgArgb: Int? = null,
    /** 候选次选词文字色。 */
    val candidateTextArgb: Int? = null,
    /** 候选首选词文字色。 */
    val candidateSelectedTextArgb: Int? = null,
    /** 强调色（光标、焦点高亮、选中态）。 */
    val accentArgb: Int? = null,
) {
    val isEmpty: Boolean
        get() = keyboardBgArgb == null &&
            bottomBarBgArgb == null &&
            candidateBarBgArgb == null &&
            keyBgArgb == null &&
            keyTextArgb == null &&
            keySubTextArgb == null &&
            functionKeyBgArgb == null &&
            functionKeyTextArgb == null &&
            enterKeyBgArgb == null &&
            candidateTextArgb == null &&
            candidateSelectedTextArgb == null &&
            accentArgb == null
}

/**
 * 视觉工坊全局文字排版与自定义字体覆盖（跨浅色 / 深色共用）。
 * 字体路径为相对于应用私有目录 `studio_fonts/` 的文件名（或绝对私有路径）。
 */
data class StudioTypographyConfig(
    /** 按键主字大小倍率（0.70f..1.50f，字母/数字/符号键盘）。 */
    val keyTextScale: Float? = null,
    /** 按键主字字重（100..900，步进 100，字母/数字/符号键盘）。 */
    val keyTextWeight: Int? = null,
    /** 字母键盘按键主字垂直偏移（dp，-12f..12f，负值上移、正值下移；九键/笔画不生效）。 */
    val keyTextOffsetYDp: Float? = null,
    /** 按键角标 / 上滑副字大小倍率（0.70f..1.60f，字母/数字/符号键盘）。 */
    val keySubTextScale: Float? = null,
    /** 按键角标 / 上滑副字字重（100..900，字母/数字/符号键盘）。 */
    val keySubTextWeight: Int? = null,
    /** 九键 / 笔画按键主字大小倍率（0.70f..1.50f，独立于 26/14 键）。 */
    val t9KeyTextScale: Float? = null,
    /** 九键 / 笔画按键主字字重（100..900）。 */
    val t9KeyTextWeight: Int? = null,
    /** 九键 / 笔画按键角标大小倍率（0.70f..1.60f）。 */
    val t9KeySubTextScale: Float? = null,
    /** 九键 / 笔画按键角标字重（100..900）。 */
    val t9KeySubTextWeight: Int? = null,
    /** 候选词大小倍率（0.70f..1.50f）。 */
    val candidateTextScale: Float? = null,
    /** 候选词字重（100..900）。 */
    val candidateTextWeight: Int? = null,
    /** 拼音预编辑字号倍率（0.70f..1.60f）。 */
    val preeditTextScale: Float? = null,
    /** 拼音预编辑字重（100..900）。 */
    val preeditTextWeight: Int? = null,
    /** 候选注释字号倍率（0.70f..1.60f）。 */
    val commentTextScale: Float? = null,
    /** 导入的全局统一字体（存于 `studio_fonts/` 下，未单独指定的分区自动继承）。 */
    val globalFontFile: String? = null,
    /** 按键区独立字体（为空时继承 [globalFontFile]）。 */
    val keyFontFile: String? = null,
    /** 字根 / 键面角标独立字体（不自动继承全局字体，防止装饰字体覆盖形码字根）。 */
    val keyLabelFontFile: String? = null,
    /** 候选词独立字体（为空时继承 [globalFontFile]）。 */
    val candidateFontFile: String? = null,
    /** 注释独立字体（为空时继承 [globalFontFile]）。 */
    val commentFontFile: String? = null,
    /** 彩色字体（COLR/CPAL/SVG/CBDT/sbix）配色模式：false=保留字体原色（默认），true=使用自定义文字色单色化覆盖。 */
    val overrideColorFont: Boolean = false,
) {
    val isEmpty: Boolean
        get() = keyTextScale == null &&
            keyTextWeight == null &&
            keyTextOffsetYDp == null &&
            keySubTextScale == null &&
            keySubTextWeight == null &&
            t9KeyTextScale == null &&
            t9KeyTextWeight == null &&
            t9KeySubTextScale == null &&
            t9KeySubTextWeight == null &&
            candidateTextScale == null &&
            candidateTextWeight == null &&
            preeditTextScale == null &&
            preeditTextWeight == null &&
            commentTextScale == null &&
            globalFontFile.isNullOrBlank() &&
            keyFontFile.isNullOrBlank() &&
            keyLabelFontFile.isNullOrBlank() &&
            candidateFontFile.isNullOrBlank() &&
            commentFontFile.isNullOrBlank() &&
            !overrideColorFont

    fun resolvedKeyFont(): String? = keyFontFile?.takeIf { it.isNotBlank() } ?: globalFontFile?.takeIf { it.isNotBlank() }

    /** 返回九键 / 笔画布局生效的排版视角：按键主字与角标独立取九键套，候选/预编辑/字体仍共享全局。 */
    fun forNineGrid(): StudioTypographyConfig = copy(
        keyTextScale = t9KeyTextScale,
        keyTextWeight = t9KeyTextWeight,
        keyTextOffsetYDp = null,
        keySubTextScale = t9KeySubTextScale,
        keySubTextWeight = t9KeySubTextWeight,
    )
    fun resolvedKeyLabelFont(): String? = keyLabelFontFile?.takeIf { it.isNotBlank() }
    fun resolvedCandidateFont(): String? = candidateFontFile?.takeIf { it.isNotBlank() } ?: globalFontFile?.takeIf { it.isNotBlank() }
    fun resolvedCommentFont(): String? = commentFontFile?.takeIf { it.isNotBlank() } ?: globalFontFile?.takeIf { it.isNotBlank() }

    fun keyWeightOr(default: FontWeight): FontWeight =
        keyTextWeight?.coerceIn(100, 900)?.let { FontWeight(it) } ?: default

    fun keySubWeightOr(default: FontWeight): FontWeight =
        keySubTextWeight?.coerceIn(100, 900)?.let { FontWeight(it) } ?: default

    fun candidateWeightOr(default: FontWeight, isSelected: Boolean): FontWeight {
        val base = candidateTextWeight?.coerceIn(100, 900) ?: return default
        return FontWeight(if (isSelected) (base + 100).coerceAtMost(900) else base)
    }

    fun preeditWeightOr(default: FontWeight): FontWeight =
        preeditTextWeight?.coerceIn(100, 900)?.let { FontWeight(it) } ?: default

    companion object {
        val EMPTY = StudioTypographyConfig()
        const val MIN_TEXT_SCALE = 0.70f
        const val MAX_TEXT_SCALE = 1.50f
        const val MAX_SUB_TEXT_SCALE = 1.60f
        const val MIN_WEIGHT = 100
        const val MAX_WEIGHT = 900
        const val MIN_OFFSET_Y_DP = -12f
        const val MAX_OFFSET_Y_DP = 12f
    }
}

/**
 * 单个按键的几何与圆角覆盖（跨浅色/深色共用）。
 * 所有字段均为可选，null 表示继承全局/默认。
 */
data class KeyGeometryOverride(
    /** 行内宽度倍率（0.6f..2.0f），默认 1.0f；同排其他键按权重等比让出或补足。 */
    val widthScale: Float? = null,
    /** 单键视觉内缩调整（dp，-1.5f..8.0f）：负值更饱满，正值更小巧，不破坏触摸区与行对齐。 */
    val visualInsetDp: Float? = null,
    /** 单键圆角半径（dp，0f..24f）。 */
    val cornerRadiusDp: Float? = null,
    /** 26 键 / 14 键底排的符号、数字、回车键：与数字/符号键盘底部列宽保持对齐。 */
    val alignToPanelColumn: Boolean = false,
) {
    val isEmpty: Boolean get() = widthScale == null && visualInsetDp == null && cornerRadiusDp == null && !alignToPanelColumn
}

/**
 * 动图/非破坏性皮肤贴图的显示裁剪变换（与简易裁剪编辑器坐标语义完全一致）：
 * - [scale]：附加缩放倍率（0.05f..3f，1f 表示 center-crop 恰好铺满目标框，小于 1f 可缩小并在框内自由摆放）；
 * - [panX] / [panY]：水平/垂直平移占可移动余量的比例（-1f..1f，0f 为居中）。
 */
data class StudioImageCropTransform(
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    val isDefault: Boolean
        get() = kotlin.math.abs(scale - 1f) < 0.001f &&
            kotlin.math.abs(panX) < 0.001f &&
            kotlin.math.abs(panY) < 0.001f

    fun normalized(): StudioImageCropTransform? {
        val s = scale.takeIf { it.isFinite() }?.coerceIn(MIN_SCALE, MAX_SCALE) ?: 1f
        val x = panX.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
        val y = panY.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
        val rounded = StudioImageCropTransform(
            scale = (s * 1000f).roundToInt() / 1000f,
            panX = (x * 1000f).roundToInt() / 1000f,
            panY = (y * 1000f).roundToInt() / 1000f,
        )
        return rounded.takeUnless { it.isDefault }
    }

    /** 计算源图在目标区域内的绘制起点与宽高（px）。 */
    fun computeDrawBounds(
        srcWidth: Float,
        srcHeight: Float,
        dstWidth: Float,
        dstHeight: Float,
    ): DrawBounds {
        val sw = srcWidth.coerceAtLeast(1f)
        val sh = srcHeight.coerceAtLeast(1f)
        val dw = dstWidth.coerceAtLeast(1f)
        val dh = dstHeight.coerceAtLeast(1f)
        val baseScale = maxOf(dw / sw, dh / sh)
        val safeScale = scale.takeIf { it.isFinite() }?.coerceIn(MIN_SCALE, MAX_SCALE) ?: 1f
        val finalScale = baseScale * safeScale
        val drawW = sw * finalScale
        val drawH = sh * finalScale
        val panRangeX = kotlin.math.abs(drawW - dw) / 2f
        val panRangeY = kotlin.math.abs(drawH - dh) / 2f
        val px = panX.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
        val py = panY.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
        val dx = (dw - drawW) / 2f + px * panRangeX
        val dy = (dh - drawH) / 2f + py * panRangeY
        return DrawBounds(left = dx, top = dy, width = drawW, height = drawH)
    }

    data class DrawBounds(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    )

    companion object {
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 3f
        val DEFAULT = StudioImageCropTransform()

        fun fitInsideScale(
            srcWidth: Float,
            srcHeight: Float,
            dstWidth: Float,
            dstHeight: Float,
        ): Float {
            val sw = srcWidth.coerceAtLeast(1f)
            val sh = srcHeight.coerceAtLeast(1f)
            val dw = dstWidth.coerceAtLeast(1f)
            val dh = dstHeight.coerceAtLeast(1f)
            val coverScale = maxOf(dw / sw, dh / sh)
            val containScale = minOf(dw / sw, dh / sh)
            return (containScale / coverScale).coerceIn(MIN_SCALE, MAX_SCALE)
        }

        fun computeDefaultBounds(
            srcWidth: Float,
            srcHeight: Float,
            dstWidth: Float,
            dstHeight: Float,
        ): DrawBounds = DEFAULT.computeDrawBounds(srcWidth, srcHeight, dstWidth, dstHeight)
    }
}

/**
 * 视觉工坊自定义图片皮肤配置（整图按键皮肤与单键贴图不透明度，文件存放在隔离目录 `filesDir/studio_skins/`）。
 */
data class StudioSkinImagesConfig(
    /** 开启「整图覆盖按键皮肤」：用一张整图按实时坐标无缝铺满全部键帽。 */
    val unifiedKeyOverlayEnabled: Boolean = false,
    /** 允许个别按键的单键背景色与单键贴图叠加/覆盖在全局整图之上（默认关，关闭时保持纯整图且保留原有单键数据）。 */
    val unifiedKeyOverlayAllowSingleKey: Boolean = false,
    /** 允许单键叠加时，整图绘制在单键贴图之上（默认关=整图在单键下方；开启后适合把透明 PNG 装饰整图盖在单键贴图上）。 */
    val unifiedKeyOverlayOnTop: Boolean = false,
    /** 是否开启「深色模式单独使用另一张整图按键皮肤」（默认关，浅/深共用主图）。 */
    val unifiedKeyOverlayDarkEnabled: Boolean = false,
    /** 主整图覆盖按键皮肤文件名（默认浅/深共用）。 */
    val unifiedKeyOverlayLightFile: String? = null,
    /** 主整图覆盖按键皮肤的非破坏性裁剪变换（动图取景用）。 */
    val unifiedKeyOverlayLightCrop: StudioImageCropTransform? = null,
    /** 深色模式专用整图覆盖按键皮肤文件名（仅开启深色独立开关时生效）。 */
    val unifiedKeyOverlayDarkFile: String? = null,
    /** 深色模式专用整图覆盖按键皮肤的非破坏性裁剪变换（动图取景用）。 */
    val unifiedKeyOverlayDarkCrop: StudioImageCropTransform? = null,
    /** 整图覆盖按键皮肤不透明度（0.1f..1f）。 */
    val unifiedKeyOverlayAlpha: Float = 1.0f,
    /** 单键贴图默认不透明度（0.1f..1f）。 */
    val keyImageAlpha: Float = 1.0f,
) {
    val isEmpty: Boolean
        get() = !unifiedKeyOverlayEnabled &&
            !unifiedKeyOverlayAllowSingleKey &&
            !unifiedKeyOverlayOnTop &&
            !unifiedKeyOverlayDarkEnabled &&
            unifiedKeyOverlayLightFile.isNullOrBlank() &&
            unifiedKeyOverlayDarkFile.isNullOrBlank()

    fun unifiedKeyOverlayFileFor(isDark: Boolean): String? =
        if (isDark && unifiedKeyOverlayDarkEnabled) {
            unifiedKeyOverlayDarkFile?.takeIf { it.isNotBlank() } ?: unifiedKeyOverlayLightFile?.takeIf { it.isNotBlank() }
        } else {
            unifiedKeyOverlayLightFile?.takeIf { it.isNotBlank() }
        }

    fun unifiedKeyOverlayCropFor(isDark: Boolean): StudioImageCropTransform? =
        if (isDark && unifiedKeyOverlayDarkEnabled) {
            if (!unifiedKeyOverlayDarkFile.isNullOrBlank()) unifiedKeyOverlayDarkCrop
            else unifiedKeyOverlayLightCrop
        } else {
            unifiedKeyOverlayLightCrop
        }

    companion object {
        val EMPTY = StudioSkinImagesConfig()
    }
}

/**
 * 单个按键的独立皮肤覆盖（浅色 / 深色分开保存，切换暗黑模式不串色）。
 */
data class KeySkinOverride(
    /** 自定义背景色 ARGB（不含透明度覆写前的基色）。 */
    val bgColorArgb: Int? = null,
    /** 自定义文字/图标色 ARGB；为空且设置了背景色时自动按亮度反色。 */
    val textColorArgb: Int? = null,
    /** 背景不透明度（0f..1f）。 */
    val bgAlpha: Float? = null,
    /** 单键独立贴图文件名（存于 `studio_skins/`，优先级高于分组按键贴图）。 */
    val imageFile: String? = null,
    /** 单键独立贴图不透明度（0.1f..1f），与纯色背景透明度 [bgAlpha] 解耦，避免 0% 透明底压暗贴图。 */
    val imageAlpha: Float? = null,
    /** 单键独立贴图的非破坏性裁剪变换（动图取景用）。 */
    val imageCrop: StudioImageCropTransform? = null,
    /** 在开启「允许单键皮肤叠加/覆盖」时，单独隐藏这颗键上的全局整图（仅显示此键自身底色/贴图或透出底层背景）。 */
    val hideUnifiedOverlay: Boolean = false,
) {
    val hasColorOverride: Boolean get() = bgColorArgb != null || textColorArgb != null || bgAlpha != null
    val isEmpty: Boolean get() = !hasColorOverride && imageFile.isNullOrBlank() && imageAlpha == null && imageCrop == null && !hideUnifiedOverlay
}

/**
 * 单个编码显示区（贴边一体 / 悬浮窗口各自独立保存）的完整自定义外观配置。
 * 支持浅深色文字、背景、透明度、自定义背景图、边框、圆角、高度、水平内边距、对齐与独立字体/字号/字重。
 */
data class StudioPreeditStyleConfig(
    /** 最小高度（dp，20f..64f）；为空时走模式默认高度。 */
    val heightDp: Float? = null,
    /** 水平内边距（dp，4f..28f）；为空时走模式默认。 */
    val horizontalPaddingDp: Float? = null,
    /** 圆角半径（dp，0f..24f）；贴边模式作用顶两角（底边直角紧贴候选栏），悬浮模式作用四角。 */
    val cornerRadiusDp: Float? = null,
    /** 对齐方式（left / center / right）；贴边模式决定在候选栏上方的靠齐位置。 */
    val align: String? = null,
    /** 字号倍率（0.70f..1.60f）；为空时回退全局 preeditTextScale 或默认字号。 */
    val textScale: Float? = null,
    /** 字重（100..900，步进 100）；为空时回退全局 preeditTextWeight 或 Normal。 */
    val textWeight: Int? = null,
    /** 独立字体文件名（位于 StudioFontManager 字体目录）；为空时跟随候选/全局字体。 */
    val fontFile: String? = null,
    /** 浅色模式文字颜色 ARGB。 */
    val lightTextArgb: Int? = null,
    /** 深色模式文字颜色 ARGB。 */
    val darkTextArgb: Int? = null,
    /** 浅色模式背景颜色 ARGB。 */
    val lightBgArgb: Int? = null,
    /** 深色模式背景颜色 ARGB。 */
    val darkBgArgb: Int? = null,
    /** 背景不透明度（0f..1f）；为空时贴边跟键盘，悬浮按气泡不透明度。 */
    val bgAlpha: Float? = null,
    /** 主背景图文件名（默认浅/深共用，位于 studio_skins/）。 */
    val bgImageLightFile: String? = null,
    /** 主背景图的非破坏性裁剪变换（动图取景用）。 */
    val bgImageLightCrop: StudioImageCropTransform? = null,
    /** 是否开启「深色模式单独使用另一张背景图」（默认关，浅/深共用主图）。 */
    val bgImageDarkEnabled: Boolean = false,
    /** 深色模式专用背景图文件名（仅开启深色独立开关时生效）。 */
    val bgImageDarkFile: String? = null,
    /** 深色模式专用背景图的非破坏性裁剪变换（动图取景用）。 */
    val bgImageDarkCrop: StudioImageCropTransform? = null,
    /** 背景图不透明度（0.1f..1f）。 */
    val bgImageAlpha: Float? = null,
    /** 浅色模式边框颜色 ARGB。 */
    val lightBorderArgb: Int? = null,
    /** 深色模式边框颜色 ARGB。 */
    val darkBorderArgb: Int? = null,
    /** 边框宽度（dp，0f..3f）。 */
    val borderWidthDp: Float? = null,
) {
    val isEmpty: Boolean
        get() = heightDp == null &&
            horizontalPaddingDp == null &&
            cornerRadiusDp == null &&
            align.isNullOrBlank() &&
            textScale == null &&
            textWeight == null &&
            fontFile.isNullOrBlank() &&
            lightTextArgb == null &&
            darkTextArgb == null &&
            lightBgArgb == null &&
            darkBgArgb == null &&
            bgAlpha == null &&
            bgImageLightFile.isNullOrBlank() &&
            !bgImageDarkEnabled &&
            bgImageDarkFile.isNullOrBlank() &&
            bgImageAlpha == null &&
            lightBorderArgb == null &&
            darkBorderArgb == null &&
            borderWidthDp == null

    fun textArgbFor(isDark: Boolean): Int? = if (isDark) darkTextArgb else lightTextArgb
    fun bgArgbFor(isDark: Boolean): Int? = if (isDark) darkBgArgb else lightBgArgb
    fun borderArgbFor(isDark: Boolean): Int? = if (isDark) darkBorderArgb else lightBorderArgb

    fun bgImageFileFor(isDark: Boolean): String? =
        if (isDark && bgImageDarkEnabled) {
            bgImageDarkFile?.takeIf { it.isNotBlank() } ?: bgImageLightFile?.takeIf { it.isNotBlank() }
        } else {
            bgImageLightFile?.takeIf { it.isNotBlank() }
        }

    fun bgImageCropFor(isDark: Boolean): StudioImageCropTransform? =
        if (isDark && bgImageDarkEnabled) {
            if (!bgImageDarkFile.isNullOrBlank()) bgImageDarkCrop
            else bgImageLightCrop
        } else {
            bgImageLightCrop
        }

    fun normalizedAlign(): String = when (align) {
        ALIGN_CENTER, ALIGN_RIGHT -> align
        else -> ALIGN_LEFT
    }

    fun resolvedWeight(fallback: FontWeight): FontWeight =
        textWeight?.coerceIn(MIN_WEIGHT, MAX_WEIGHT)?.let { FontWeight(it) } ?: fallback

    fun normalized(): StudioPreeditStyleConfig {
        fun cleanName(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() }
        fun normStep(v: Float?, min: Float, max: Float, step: Float): Float? =
            v?.takeIf { it.isFinite() }?.let { (it.coerceIn(min, max) / step).roundToInt() * step }
        val cleanLightImg = cleanName(bgImageLightFile)
        val cleanDarkImg = cleanName(bgImageDarkFile)
        return StudioPreeditStyleConfig(
            heightDp = normStep(heightDp, MIN_HEIGHT_DP, MAX_HEIGHT_DP, 1f),
            horizontalPaddingDp = normStep(horizontalPaddingDp, MIN_H_PADDING_DP, MAX_H_PADDING_DP, 1f),
            cornerRadiusDp = normStep(cornerRadiusDp, MIN_CORNER_DP, MAX_CORNER_DP, 1f),
            align = align?.takeIf { it == ALIGN_LEFT || it == ALIGN_CENTER || it == ALIGN_RIGHT }?.takeUnless { it == ALIGN_LEFT },
            textScale = normStep(textScale, MIN_TEXT_SCALE, MAX_TEXT_SCALE, 0.05f)?.takeUnless { it == 1f },
            textWeight = textWeight?.coerceIn(MIN_WEIGHT, MAX_WEIGHT)?.let { ((it + 50) / 100) * 100 },
            fontFile = cleanName(fontFile),
            lightTextArgb = lightTextArgb,
            darkTextArgb = darkTextArgb,
            lightBgArgb = lightBgArgb,
            darkBgArgb = darkBgArgb,
            bgAlpha = normStep(bgAlpha, 0f, 1f, 0.05f),
            bgImageLightFile = cleanLightImg,
            bgImageLightCrop = if (cleanLightImg != null) bgImageLightCrop?.normalized() else null,
            bgImageDarkEnabled = bgImageDarkEnabled,
            bgImageDarkFile = cleanDarkImg,
            bgImageDarkCrop = if (cleanDarkImg != null) bgImageDarkCrop?.normalized() else null,
            bgImageAlpha = normStep(bgImageAlpha, 0.1f, 1f, 0.05f),
            lightBorderArgb = lightBorderArgb,
            darkBorderArgb = darkBorderArgb,
            borderWidthDp = normStep(borderWidthDp, 0f, MAX_BORDER_DP, 0.5f)?.takeUnless { it <= 0f },
        )
    }

    companion object {
        val EMPTY = StudioPreeditStyleConfig()
        const val ALIGN_LEFT = "left"
        const val ALIGN_CENTER = "center"
        const val ALIGN_RIGHT = "right"
        const val MIN_HEIGHT_DP = 20f
        const val MAX_HEIGHT_DP = 64f
        const val MIN_H_PADDING_DP = 4f
        const val MAX_H_PADDING_DP = 28f
        const val MIN_CORNER_DP = 0f
        const val MAX_CORNER_DP = 24f
        const val MIN_TEXT_SCALE = 0.70f
        const val MAX_TEXT_SCALE = 1.60f
        const val MIN_WEIGHT = 100
        const val MAX_WEIGHT = 900
        const val MAX_BORDER_DP = 3f
    }
}

/**
 * 键盘装饰贴纸项：支持单张独立控制键盘前/后层级，以及上边沿超出候选栏/键盘顶边（最多 48dp）显示。
 */
data class StudioStickerItem(
    val id: String,
    val imageFile: String,
    /** 贴纸中心 X 相对键盘卡片宽度的比例（0.5 为居中）。 */
    val xFraction: Float = 0.84f,
    /** 贴纸中心 Y 相对键盘卡片高度的比例（0 为候选栏/键盘顶边，负值向上超出）。 */
    val yFraction: Float = 0.02f,
    /** 贴纸宽度相对键盘卡片宽度的比例（0.06..0.90）。 */
    val widthFraction: Float = 0.24f,
    /** 顺时针旋转角度（-180..180）。 */
    val rotationDeg: Float = 0f,
    /** 不透明度（0.1..1.0）。 */
    val alpha: Float = 1f,
    /** true=键盘后（背景之上、按键之下，不遮字）；false=键盘前（按键上方，触控完全穿透）。 */
    val behindKeys: Boolean = false,
    /** true=允许上边沿超出键盘/候选栏顶部（最多 48dp，不顶高宿主应用且触控穿透）。 */
    val allowTopOverhang: Boolean = true,
    /** 水平镜像翻转。 */
    val flipX: Boolean = false,
    /** 快捷显隐开关。 */
    val enabled: Boolean = true,
) {
    fun normalized(): StudioStickerItem = copy(
        xFraction = xFraction.coerceIn(MIN_X, MAX_X),
        yFraction = yFraction.coerceIn(MIN_Y, MAX_Y),
        widthFraction = widthFraction.coerceIn(MIN_WIDTH_FRACTION, MAX_WIDTH_FRACTION),
        rotationDeg = rotationDeg.coerceIn(-180f, 180f),
        alpha = alpha.coerceIn(MIN_ALPHA, 1f),
    )

    companion object {
        const val MAX_COUNT = 8
        const val MAX_TOP_OVERHANG_DP = 48
        const val MIN_X = -0.25f
        const val MAX_X = 1.25f
        const val MIN_Y = -0.45f
        const val MAX_Y = 1.15f
        const val MIN_WIDTH_FRACTION = 0.06f
        const val MAX_WIDTH_FRACTION = 0.90f
        const val MIN_ALPHA = 0.1f
    }
}

data class Row2GapOverride(
    val left: String? = null,
    val right: String? = null,
) {
    val isEmpty: Boolean get() = left == null && right == null
}

/**
 * 独立隔离的单键样式与几何自定义配置。
 *
 * - 默认 [EMPTY]（`enabled = false` 且无任何覆盖），主线键盘渲染走 O(1) 空判断快路径，零开销、零行为变更。
 * - 不做单键跨行顶高，仅支持「整行高度比例」+「单键宽窄」+「单键视觉内缩」+「全局/单键圆角」+「单键皮肤与透明度」。
 */
data class KeyCustomStyleConfig(
    val enabled: Boolean = false,
    /** 全局连续圆角半径（dp，0f..24f）；为 null 时保持原 KeyShape / 主题配置。 */
    val globalCornerRadiusDp: Float? = null,
    /** 整行高度倍率（键名：num / row0 / row1 / row2 / bottom，范围 0.7f..1.4f）。 */
    val rowHeightWeights: Map<String, Float> = emptyMap(),
    /** 按稳定 keyId 保存的几何覆盖（宽度、视觉内缩、单键圆角）。 */
    val geometry: Map<String, KeyGeometryOverride> = emptyMap(),
    /** 浅色模式下的单键皮肤覆盖。 */
    val lightSkins: Map<String, KeySkinOverride> = emptyMap(),
    /** 深色模式下的单键皮肤覆盖。 */
    val darkSkins: Map<String, KeySkinOverride> = emptyMap(),
    /** 浅色模式下的全局全自由调色板覆盖。 */
    val lightPalette: StudioPaletteOverride = StudioPaletteOverride(),
    /** 深色模式下的全局全自由调色板覆盖。 */
    val darkPalette: StudioPaletteOverride = StudioPaletteOverride(),
    /** 全局文字大小、粗细与自定义字体覆盖。 */
    val typography: StudioTypographyConfig = StudioTypographyConfig.EMPTY,
    /** 键盘背景图与按键贴图皮肤配置。 */
    val skinImages: StudioSkinImagesConfig = StudioSkinImagesConfig.EMPTY,
    /** 键盘装饰贴纸列表（按列表顺序从底到顶绘制）。 */
    val stickers: List<StudioStickerItem> = emptyList(),
    /** 一键无按键边框（全键透明键帽）：所有按键底色与框线设为全透明，仍允许单键单独设色/贴图覆盖。 */
    val transparentKeys: Boolean = false,
    /** 全局按键阴影开关覆盖：null=跟随 xime.yaml（默认开启），false=关闭 1dp 底部阴影，true=强制开启。 */
    val keyShadowEnabled: Boolean? = null,
    /** 全局深浅色共用一套自定义皮肤（调色、单键皮肤、整图覆盖、编码区样式共用基准一套）。 */
    val shareLightDarkSkin: Boolean = false,
    /** 开启 [shareLightDarkSkin] 时的基准外观（false=共用浅色套，true=共用深色套）。 */
    val sharedSkinBaseDark: Boolean = false,
    /** 贴边一体编码显示区独立外观配置。 */
    val dockedPreedit: StudioPreeditStyleConfig = StudioPreeditStyleConfig.EMPTY,
    /** 悬浮编码显示区独立外观配置。 */
    val floatingPreedit: StudioPreeditStyleConfig = StudioPreeditStyleConfig.EMPTY,
    /** 隐藏的底排可选功能键 ID（如 "symbol" / "number" / "language" / "comma" / "period"）。 */
    val hiddenKeys: Set<String> = emptySet(),
    /** 自定义中文空格键显示文字（非空时替代默认方案名）。 */
    val customSpaceLabel: String? = null,
    /** 自定义英文空格键显示文字（非空时替代默认「英文」，与中文独立控制）。 */
    val customEnglishSpaceLabel: String? = null,
    /** 是否显示空格键上的空格小符号图标（默认 true）。 */
    val showSpaceIcon: Boolean = true,
    /** 自定义删除键上方文字（非空时替代默认「清空」提示字）。 */
    val customDeleteLabel: String? = null,
    /** 是否显示删除键上的退格图标（默认 true）。 */
    val showDeleteIcon: Boolean = true,
    /** 自定义符号切换键文字（非空时替代默认「!@#」）。 */
    val customSymbolLabel: String? = null,
    /** 自定义数字切换键文字（非空时替代默认「123」）。 */
    val customNumberLabel: String? = null,
    /** 按键上方角标水平对齐："start" / "center" / "end"（null 默认靠右 end）。 */
    val upCornerAlign: String? = null,
    /** 按键下方角标水平对齐："start" / "center" / "end"（null 默认靠左 start）。 */
    val downCornerAlign: String? = null,
    /** 单键上方角标显隐三态覆盖（scopedKeyId -> true=强制显示, false=强制隐藏；不在表内=跟随全局）。 */
    val upCornerVisibility: Map<String, Boolean> = emptyMap(),
    /** 单键下方角标显隐三态覆盖（scopedKeyId -> true=强制显示, false=强制隐藏；不在表内=跟随全局）。 */
    val downCornerVisibility: Map<String, Boolean> = emptyMap(),
    /** 标准 26 键第二排左侧（A 键左）留白填充模式：null=保留留白，"neighbor"=延伸邻键填满，"stretch"=整排均分填满。 */
    val row2LeftGapMode: String? = null,
    /** 标准 26 键第二排右侧（L 键右）留白填充模式：null=保留留白，"neighbor"=延伸邻键填满，"stretch"=整排均分填满。 */
    val row2RightGapMode: String? = null,
    /** 按布局作用域隔离的第二排留白覆盖（"k14" / "custom"）；未覆盖时 k14 保持留白，custom 仅 9 单字母键回退全局。 */
    val scopedRow2Gaps: Map<String, Row2GapOverride> = emptyMap(),
    /** 运行时布局几何作用域（不落盘）：null=26 键默认，"custom"/"k14"/"t9"/"number"/"stroke" 各自隔离。 */
    val geometryScope: String? = null,
) {
    val hasAnyOverride: Boolean
        get() = globalCornerRadiusDp != null ||
            rowHeightWeights.isNotEmpty() ||
            geometry.isNotEmpty() ||
            lightSkins.isNotEmpty() ||
            darkSkins.isNotEmpty() ||
            !lightPalette.isEmpty ||
            !darkPalette.isEmpty ||
            !typography.isEmpty ||
            !skinImages.isEmpty ||
            stickers.isNotEmpty() ||
            transparentKeys ||
            keyShadowEnabled != null ||
            shareLightDarkSkin ||
            !dockedPreedit.isEmpty ||
            !floatingPreedit.isEmpty ||
            hiddenKeys.isNotEmpty() ||
            !customSpaceLabel.isNullOrEmpty() ||
            !customEnglishSpaceLabel.isNullOrEmpty() ||
            !showSpaceIcon ||
            !customDeleteLabel.isNullOrEmpty() ||
            !showDeleteIcon ||
            !customSymbolLabel.isNullOrEmpty() ||
            !customNumberLabel.isNullOrEmpty() ||
            upCornerAlign != null ||
            downCornerAlign != null ||
            upCornerVisibility.isNotEmpty() ||
            downCornerVisibility.isNotEmpty() ||
            row2LeftGapMode != null ||
            row2RightGapMode != null ||
            scopedRow2Gaps.isNotEmpty()

    /** 只有总开关开启且确实存在至少一项覆盖时才介入生产渲染。 */
    val isActive: Boolean get() = enabled && hasAnyOverride

    private fun hiddenKeyStorageId(keyId: String): String = when (geometryScope) {
        SCOPE_T9, SCOPE_STROKE -> "$geometryScope:$keyId"
        else -> keyId
    }

    fun isKeyHidden(keyId: String): Boolean = isActive && hiddenKeyStorageId(keyId) in hiddenKeys

    fun withKeyHidden(keyId: String, hidden: Boolean): KeyCustomStyleConfig {
        val storageId = hiddenKeyStorageId(keyId)
        val next = if (hidden) hiddenKeys + storageId else hiddenKeys - storageId
        return copy(enabled = true, hiddenKeys = next)
    }

    fun withSpaceStyle(
        label: String? = customSpaceLabel,
        englishLabel: String? = customEnglishSpaceLabel,
        showIcon: Boolean = showSpaceIcon,
    ): KeyCustomStyleConfig = copy(
        enabled = true,
        customSpaceLabel = label?.take(48)?.takeIf { it.isNotEmpty() },
        customEnglishSpaceLabel = englishLabel?.take(48)?.takeIf { it.isNotEmpty() },
        showSpaceIcon = showIcon,
    )

    fun withDeleteStyle(
        label: String? = customDeleteLabel,
        showIcon: Boolean = showDeleteIcon,
    ): KeyCustomStyleConfig = copy(
        enabled = true,
        customDeleteLabel = label?.take(24)?.takeIf { it.isNotEmpty() },
        showDeleteIcon = showIcon,
    )

    fun withSymbolLabel(label: String?): KeyCustomStyleConfig = copy(
        enabled = true,
        customSymbolLabel = label?.takeCodePoints(12)?.takeIf { it.isNotEmpty() },
    )

    fun withNumberLabel(label: String?): KeyCustomStyleConfig = copy(
        enabled = true,
        customNumberLabel = label?.takeCodePoints(12)?.takeIf { it.isNotEmpty() },
    )

    fun resolvedSymbolLabel(defaultLabel: String = "!@#"): String =
        if (isActive) customSymbolLabel?.takeIf { it.isNotEmpty() } ?: defaultLabel else defaultLabel

    fun resolvedNumberLabel(defaultLabel: String = "123"): String =
        if (isActive) customNumberLabel?.takeIf { it.isNotEmpty() } ?: defaultLabel else defaultLabel

    fun scopedCornerVisibilityKey(keyId: String, scope: String? = geometryScope): String {
        val cleanKey = keyId.lowercase()
        val cleanScope = scope?.trim()?.takeIf { it.isNotEmpty() } ?: return cleanKey
        return if (cleanKey.contains(':')) cleanKey else "$cleanScope:$cleanKey"
    }

    fun rawUpCornerVisibility(keyId: String, scope: String? = geometryScope): Boolean? =
        upCornerVisibility[scopedCornerVisibilityKey(keyId, scope)]

    fun rawDownCornerVisibility(keyId: String, scope: String? = geometryScope): Boolean? =
        downCornerVisibility[scopedCornerVisibilityKey(keyId, scope)]

    fun resolveUpCornerVisible(keyId: String, globalEnabled: Boolean, scope: String? = geometryScope): Boolean =
        if (!isActive) globalEnabled else (rawUpCornerVisibility(keyId, scope) ?: globalEnabled)

    fun resolveDownCornerVisible(keyId: String, globalEnabled: Boolean, scope: String? = geometryScope): Boolean =
        if (!isActive) globalEnabled else (rawDownCornerVisibility(keyId, scope) ?: globalEnabled)

    fun withCornerVisibility(
        keyId: String,
        up: Boolean? = rawUpCornerVisibility(keyId),
        down: Boolean? = rawDownCornerVisibility(keyId),
        scope: String? = geometryScope,
    ): KeyCustomStyleConfig {
        val storageKey = scopedCornerVisibilityKey(keyId, scope)
        val nextUp = if (up == null) upCornerVisibility - storageKey else upCornerVisibility + (storageKey to up)
        val nextDown = if (down == null) downCornerVisibility - storageKey else downCornerVisibility + (storageKey to down)
        return copy(
            enabled = if (up != null || down != null) true else enabled,
            upCornerVisibility = nextUp,
            downCornerVisibility = nextDown,
        )
    }

    fun withCornerAlign(
        up: String? = upCornerAlign,
        down: String? = downCornerAlign,
    ): KeyCustomStyleConfig {
        val normUp = up?.takeIf { it in setOf("start", "center", "end") && it != "end" }
        val normDown = down?.takeIf { it in setOf("start", "center", "end") && it != "start" }
        return copy(enabled = true, upCornerAlign = normUp, downCornerAlign = normDown)
    }

    private fun normRow2Gap(value: String?, allowKeep: Boolean = false): String? =
        value?.takeIf {
            it == ROW2_GAP_EXTEND_NEIGHBOR ||
                it == ROW2_GAP_STRETCH_ROW ||
                (allowKeep && it == ROW2_GAP_KEEP)
        }

    fun effectiveRow2LeftGapMode(fallbackToGlobal: Boolean = true): String {
        if (!isActive) return ROW2_GAP_KEEP
        val raw = when (geometryScope) {
            null -> row2LeftGapMode
            SCOPE_FOURTEEN -> scopedRow2Gaps[SCOPE_FOURTEEN]?.left
            SCOPE_CUSTOM -> scopedRow2Gaps[SCOPE_CUSTOM]?.left
                ?: if (fallbackToGlobal) row2LeftGapMode else null
            else -> null
        }
        return normRow2Gap(raw) ?: ROW2_GAP_KEEP
    }

    fun effectiveRow2RightGapMode(fallbackToGlobal: Boolean = true): String {
        if (!isActive) return ROW2_GAP_KEEP
        val raw = when (geometryScope) {
            null -> row2RightGapMode
            SCOPE_FOURTEEN -> scopedRow2Gaps[SCOPE_FOURTEEN]?.right
            SCOPE_CUSTOM -> scopedRow2Gaps[SCOPE_CUSTOM]?.right
                ?: if (fallbackToGlobal) row2RightGapMode else null
            else -> null
        }
        return normRow2Gap(raw) ?: ROW2_GAP_KEEP
    }

    fun withRow2GapMode(
        left: String? = null,
        right: String? = null,
        fallbackToGlobal: Boolean = true,
    ): KeyCustomStyleConfig = when (geometryScope) {
        SCOPE_FOURTEEN -> {
            val cur = scopedRow2Gaps[SCOPE_FOURTEEN] ?: Row2GapOverride()
            val next = Row2GapOverride(
                left = if (left != null) normRow2Gap(left) else cur.left,
                right = if (right != null) normRow2Gap(right) else cur.right,
            )
            val map = if (next.isEmpty) scopedRow2Gaps - SCOPE_FOURTEEN
            else scopedRow2Gaps + (SCOPE_FOURTEEN to next)
            copy(enabled = true, scopedRow2Gaps = map)
        }
        SCOPE_CUSTOM -> {
            val cur = scopedRow2Gaps[SCOPE_CUSTOM] ?: Row2GapOverride()
            fun resolve(incoming: String?, current: String?): String? {
                if (incoming == null) return current
                val normalized = normRow2Gap(incoming, allowKeep = fallbackToGlobal)
                return if (normalized == ROW2_GAP_KEEP && !fallbackToGlobal) null else normalized
            }
            val next = Row2GapOverride(
                left = resolve(left, cur.left),
                right = resolve(right, cur.right),
            )
            val map = if (next.isEmpty) scopedRow2Gaps - SCOPE_CUSTOM
            else scopedRow2Gaps + (SCOPE_CUSTOM to next)
            copy(enabled = true, scopedRow2Gaps = map)
        }
        else -> copy(
            enabled = true,
            row2LeftGapMode = if (left != null) normRow2Gap(left) else row2LeftGapMode,
            row2RightGapMode = if (right != null) normRow2Gap(right) else row2RightGapMode,
        )
    }

    /** 贴边一体编码区当前生效的自定义配置。 */
    fun activeDockedPreedit(): StudioPreeditStyleConfig = if (isActive) dockedPreedit else StudioPreeditStyleConfig.EMPTY

    /** 悬浮编码区当前生效的自定义配置。 */
    fun activeFloatingPreedit(): StudioPreeditStyleConfig = if (isActive) floatingPreedit else StudioPreeditStyleConfig.EMPTY

    fun withDockedPreedit(update: (StudioPreeditStyleConfig) -> StudioPreeditStyleConfig): KeyCustomStyleConfig =
        copy(enabled = true, dockedPreedit = update(dockedPreedit).normalized())

    fun resetDockedPreedit(): KeyCustomStyleConfig = copy(dockedPreedit = StudioPreeditStyleConfig.EMPTY)

    fun withFloatingPreedit(update: (StudioPreeditStyleConfig) -> StudioPreeditStyleConfig): KeyCustomStyleConfig =
        copy(enabled = true, floatingPreedit = update(floatingPreedit).normalized())

    fun resetFloatingPreedit(): KeyCustomStyleConfig = copy(floatingPreedit = StudioPreeditStyleConfig.EMPTY)

    /** 全键透明键帽（无按键边框）是否生效。 */
    val isTransparentKeysActive: Boolean get() = isActive && transparentKeys

    fun withTransparentKeys(transparent: Boolean): KeyCustomStyleConfig =
        copy(enabled = if (transparent) true else enabled, transparentKeys = transparent)

    /** 解析生效的按键阴影开关：仅总开关开启且显式设置过覆盖值时接管默认值。 */
    fun resolveKeyShadowEnabled(defaultEnabled: Boolean): Boolean =
        if (isActive && keyShadowEnabled != null) keyShadowEnabled else defaultEnabled

    fun withKeyShadowEnabled(shadowEnabled: Boolean?): KeyCustomStyleConfig =
        copy(enabled = if (shadowEnabled != null) true else enabled, keyShadowEnabled = shadowEnabled)

    /** 深浅色共用自定义皮肤开启时统一落到基准套，关闭时原样返回 [isDark]。 */
    fun effectiveSkinDark(isDark: Boolean): Boolean =
        if (shareLightDarkSkin) sharedSkinBaseDark else isDark

    fun withShareLightDarkSkin(shared: Boolean, currentDark: Boolean): KeyCustomStyleConfig =
        if (shared) {
            copy(enabled = true, shareLightDarkSkin = true, sharedSkinBaseDark = currentDark)
        } else {
            copy(shareLightDarkSkin = false)
        }

    fun activeSkinImages(): StudioSkinImagesConfig = if (isActive) skinImages else StudioSkinImagesConfig.EMPTY

    /** 当前生效的可见装饰贴纸列表。 */
    fun activeStickers(): List<StudioStickerItem> =
        if (isActive) stickers.filter { it.enabled && it.imageFile.isNotBlank() } else emptyList()

    /** 存在允许上边沿超出的启用贴纸时，为键盘顶部预留透明超界区高度（dp，不计入宿主避让与触摸区）。 */
    fun requiredStickerTopOverhangDp(): Int =
        if (activeStickers().any { it.allowTopOverhang }) StudioStickerItem.MAX_TOP_OVERHANG_DP else 0

    fun withStickers(update: (List<StudioStickerItem>) -> List<StudioStickerItem>): KeyCustomStyleConfig =
        copy(
            enabled = true,
            stickers = update(stickers)
                .filter { it.imageFile.isNotBlank() }
                .take(StudioStickerItem.MAX_COUNT)
                .map { it.normalized() },
        )

    /** 「整图覆盖按键皮肤」开关是否已开启（含尚未选图状态，用于单键皮肤设置页自动暂停并隐藏背景/贴图项）。 */
    val isUnifiedKeyOverlayEnabled: Boolean
        get() = isActive && skinImages.unifiedKeyOverlayEnabled

    /** 「整图覆盖按键皮肤」是否处于实际生效状态（开关打开且已配置覆盖图）。 */
    fun isUnifiedKeyOverlayActive(isDark: Boolean): Boolean =
        isActive && skinImages.unifiedKeyOverlayEnabled && skinImages.unifiedKeyOverlayFileFor(effectiveSkinDark(isDark)) != null

    /** 单键皮肤编辑页是否应暂停并隐藏背景色与单键贴图（仅整图生效且未允许单键叠加时暂停）。 */
    fun isUnifiedOverlayPausedForSingleKey(isDark: Boolean): Boolean =
        isUnifiedKeyOverlayActive(isDark) && !skinImages.unifiedKeyOverlayAllowSingleKey

    /** 指定按键是否应绘制全局整图（关闭允许叠加时全盘绘制；开启允许叠加时，若该键显式隐藏全局整图则跳过）。 */
    fun shouldDrawUnifiedOverlayForKey(keyId: String?, isDark: Boolean): Boolean {
        if (!isUnifiedKeyOverlayActive(isDark)) return false
        if (!skinImages.unifiedKeyOverlayAllowSingleKey) return true
        return skinFor(keyId, isDark)?.hideUnifiedOverlay != true
    }

    fun resolveUnifiedKeyOverlayFile(isDark: Boolean, keyId: String? = null): String? {
        if (!isActive || !skinImages.unifiedKeyOverlayEnabled) return null
        if (keyId != null && !shouldDrawUnifiedOverlayForKey(keyId, isDark)) return null
        return skinImages.unifiedKeyOverlayFileFor(effectiveSkinDark(isDark))
    }

    fun resolveUnifiedKeyOverlayCrop(isDark: Boolean, keyId: String? = null): StudioImageCropTransform? {
        if (!isActive || !skinImages.unifiedKeyOverlayEnabled) return null
        if (keyId != null && !shouldDrawUnifiedOverlayForKey(keyId, isDark)) return null
        return skinImages.unifiedKeyOverlayCropFor(effectiveSkinDark(isDark))?.normalized()
    }

    fun resolveUnifiedKeyOverlayAlpha(): Float =
        skinImages.unifiedKeyOverlayAlpha.coerceIn(0.1f, 1f)

    /**
     * 在全局整图之上叠加绘制的单键背景色（用于开启「允许单键皮肤叠加/覆盖」且该键未隐藏全局整图时）：
     * 实色直接覆盖替换整图，半透明色自然叠在整图之上；未配置单键背景色/不透明度时返回 null。
     */
    fun resolveUnifiedLayeredSingleKeyBg(keyId: String?, isDark: Boolean, baseBg: Color): Color? {
        if (!skinImages.unifiedKeyOverlayAllowSingleKey || !shouldDrawUnifiedOverlayForKey(keyId, isDark)) return null
        val skin = resolvedSingleKeySkin(keyId, isDark) ?: return null
        if (skin.bgColorArgb == null && skin.bgAlpha == null) return null
        val raw = skin.bgColorArgb?.let(::Color) ?: baseBg
        val alpha = skin.bgAlpha?.coerceIn(0f, 1f) ?: raw.alpha
        return raw.copy(alpha = alpha)
    }

    private fun isUnscopedSkinKey(keyId: String): Boolean {
        val bare = keyId.substringAfterLast(':')
        return bare in ALL_FUNCTION_IDS ||
            bare in EXTRA_FUNCTION_IDS ||
            bare.startsWith("numrow_") ||
            bare == GROUP_FUNCTION_SKIN_ID ||
            bare.startsWith("side_") ||
            bare.startsWith("stroke_") ||
            bare.startsWith("_symbol_") ||
            bare == "at"
    }

    private fun usesNumberScopedSkin(keyId: String, scope: String?): Boolean =
        scope == SCOPE_NUMBER && !keyId.contains(':') && keyId in NUMBER_SCOPED_SHARED_KEYS

    /**
     * 按布局作用域隔离跨布局会重名的单键皮肤：
     * - 数字键盘（SCOPE_NUMBER）内的功能键/共享键独立按 `number:<keyId>` 存储，未覆写时回退读取全局裸键；
     * - 其他布局共享的功能键/数字行，以及自身已带面板命名空间的专用键（side_* / stroke_* / _symbol_* / at）统一使用裸 key；
     * - 字母/合并键（26 键裸键，14 键/自建/扩展 section 各自隔离）与数字键（t9 / number 各自隔离）按 `<scope>:<keyId>` 存储。
     */
    fun scopedSkinKey(keyId: String, scope: String? = geometryScope): String {
        if (keyId.contains(':')) return keyId
        if (usesNumberScopedSkin(keyId, scope)) return "$SCOPE_NUMBER:$keyId"
        if (isUnscopedSkinKey(keyId)) return keyId
        val cleanScope = scope?.trim()?.takeIf { it.isNotEmpty() } ?: return keyId
        return "$cleanScope:$keyId"
    }

    /** 忽略 enabled 总开关读取当前作用域下单键皮肤（供编辑面板回显）。 */
    fun rawSkinFor(keyId: String?, isDark: Boolean): KeySkinOverride? =
        keyId?.let { skinsFor(isDark)[scopedSkinKey(it)] }

    private fun resolvedSingleKeySkin(keyId: String?, isDark: Boolean): KeySkinOverride? {
        if (!isActive || keyId == null) return null
        if (isMergedKeyId(keyId)) {
            val direct = rawSkinFor(keyId, isDark)
            val bgSrc = if (direct != null && (direct.bgColorArgb != null || direct.bgAlpha != null)) {
                direct
            } else {
                keyId.firstNotNullOfOrNull { ch ->
                    rawSkinFor(ch.toString(), isDark)?.takeIf { it.bgColorArgb != null || it.bgAlpha != null }
                }
            }
            val merged = KeySkinOverride(
                bgColorArgb = direct?.bgColorArgb ?: bgSrc?.bgColorArgb,
                textColorArgb = direct?.textColorArgb,
                bgAlpha = direct?.bgAlpha ?: bgSrc?.bgAlpha,
                imageFile = direct?.imageFile ?: bgSrc?.imageFile,
                imageAlpha = direct?.imageAlpha ?: bgSrc?.imageAlpha,
                imageCrop = if (direct?.imageFile != null) direct.imageCrop else bgSrc?.imageCrop,
                hideUnifiedOverlay = direct?.hideUnifiedOverlay == true || bgSrc?.hideUnifiedOverlay == true,
            )
            return merged.takeUnless { it.isEmpty }
        }
        return skinFor(keyId, isDark)
    }

    fun resolveKeyImageFile(keyId: String?, isDark: Boolean): String? {
        if (!isActive || keyId == null || isUnifiedOverlayPausedForSingleKey(isDark)) return null
        return skinFor(keyId, isDark)?.imageFile?.takeIf { it.isNotBlank() }
    }

    fun resolveKeyImageCrop(keyId: String?, isDark: Boolean): StudioImageCropTransform? {
        if (!isActive || keyId == null || isUnifiedOverlayPausedForSingleKey(isDark)) return null
        val skin = skinFor(keyId, isDark) ?: return null
        if (skin.imageFile.isNullOrBlank()) return null
        return skin.imageCrop?.normalized()
    }

    fun resolveKeyImageAlpha(keyId: String?, isDark: Boolean): Float {
        if (!isActive) return 1f
        val singleAlpha = skinFor(keyId, isDark)?.imageAlpha
        return (singleAlpha ?: skinImages.keyImageAlpha).coerceIn(0.1f, 1f)
    }

    fun withSkinImages(update: (StudioSkinImagesConfig) -> StudioSkinImagesConfig): KeyCustomStyleConfig {
        val raw = update(skinImages)
        fun cleanName(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() }
        val cleanLight = cleanName(raw.unifiedKeyOverlayLightFile)
        val cleanDark = cleanName(raw.unifiedKeyOverlayDarkFile)
        val normalized = StudioSkinImagesConfig(
            unifiedKeyOverlayEnabled = raw.unifiedKeyOverlayEnabled,
            unifiedKeyOverlayAllowSingleKey = raw.unifiedKeyOverlayAllowSingleKey,
            unifiedKeyOverlayOnTop = raw.unifiedKeyOverlayOnTop,
            unifiedKeyOverlayDarkEnabled = raw.unifiedKeyOverlayDarkEnabled,
            unifiedKeyOverlayLightFile = cleanLight,
            unifiedKeyOverlayLightCrop = if (cleanLight != null) raw.unifiedKeyOverlayLightCrop?.normalized() else null,
            unifiedKeyOverlayDarkFile = cleanDark,
            unifiedKeyOverlayDarkCrop = if (cleanDark != null) raw.unifiedKeyOverlayDarkCrop?.normalized() else null,
            unifiedKeyOverlayAlpha = raw.unifiedKeyOverlayAlpha.coerceIn(0.1f, 1f),
            keyImageAlpha = raw.keyImageAlpha.coerceIn(0.1f, 1f),
        )
        return copy(enabled = true, skinImages = normalized)
    }

    fun paletteFor(isDark: Boolean): StudioPaletteOverride =
        if (!isActive) StudioPaletteOverride() else if (effectiveSkinDark(isDark)) darkPalette else lightPalette

    fun rawPaletteFor(isDark: Boolean): StudioPaletteOverride =
        if (effectiveSkinDark(isDark)) darkPalette else lightPalette

    fun activeTypography(): StudioTypographyConfig {
        if (!isActive) return StudioTypographyConfig.EMPTY
        return if (geometryScope == SCOPE_T9 || geometryScope == SCOPE_STROKE) {
            typography.forNineGrid()
        } else {
            typography
        }
    }

    fun withPalette(isDark: Boolean, update: (StudioPaletteOverride) -> StudioPaletteOverride): KeyCustomStyleConfig {
        val targetDark = effectiveSkinDark(isDark)
        val next = update(rawPaletteFor(targetDark))
        return if (targetDark) copy(enabled = true, darkPalette = next) else copy(enabled = true, lightPalette = next)
    }

    fun resetPalette(isDark: Boolean): KeyCustomStyleConfig =
        if (effectiveSkinDark(isDark)) copy(darkPalette = StudioPaletteOverride()) else copy(lightPalette = StudioPaletteOverride())

    fun withTypography(update: (StudioTypographyConfig) -> StudioTypographyConfig): KeyCustomStyleConfig {
        val raw = update(typography)
        fun normScale(v: Float?, max: Float): Float? =
            v?.takeIf { it.isFinite() }?.let { (it.coerceIn(StudioTypographyConfig.MIN_TEXT_SCALE, max) * 20f).roundToInt() / 20f }
                ?.takeUnless { it == 1f }
        fun normWeight(v: Int?): Int? =
            v?.coerceIn(StudioTypographyConfig.MIN_WEIGHT, StudioTypographyConfig.MAX_WEIGHT)
                ?.let { ((it + 50) / 100) * 100 }
        fun normOffsetY(v: Float?): Float? =
            v?.takeIf { it.isFinite() }
                ?.let { (it.coerceIn(StudioTypographyConfig.MIN_OFFSET_Y_DP, StudioTypographyConfig.MAX_OFFSET_Y_DP) * 2f).roundToInt() / 2f }
                ?.takeUnless { it == 0f }
        val clean = StudioTypographyConfig(
            keyTextScale = normScale(raw.keyTextScale, StudioTypographyConfig.MAX_TEXT_SCALE),
            keyTextWeight = normWeight(raw.keyTextWeight),
            keyTextOffsetYDp = normOffsetY(raw.keyTextOffsetYDp),
            keySubTextScale = normScale(raw.keySubTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            keySubTextWeight = normWeight(raw.keySubTextWeight),
            t9KeyTextScale = normScale(raw.t9KeyTextScale, StudioTypographyConfig.MAX_TEXT_SCALE),
            t9KeyTextWeight = normWeight(raw.t9KeyTextWeight),
            t9KeySubTextScale = normScale(raw.t9KeySubTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            t9KeySubTextWeight = normWeight(raw.t9KeySubTextWeight),
            candidateTextScale = normScale(raw.candidateTextScale, StudioTypographyConfig.MAX_TEXT_SCALE),
            candidateTextWeight = normWeight(raw.candidateTextWeight),
            preeditTextScale = normScale(raw.preeditTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            preeditTextWeight = normWeight(raw.preeditTextWeight),
            commentTextScale = normScale(raw.commentTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            globalFontFile = raw.globalFontFile?.trim()?.takeIf { it.isNotEmpty() },
            keyFontFile = raw.keyFontFile?.trim()?.takeIf { it.isNotEmpty() },
            keyLabelFontFile = raw.keyLabelFontFile?.trim()?.takeIf { it.isNotEmpty() },
            candidateFontFile = raw.candidateFontFile?.trim()?.takeIf { it.isNotEmpty() },
            commentFontFile = raw.commentFontFile?.trim()?.takeIf { it.isNotEmpty() },
            overrideColorFont = raw.overrideColorFont,
        )
        return copy(enabled = true, typography = clean)
    }

    fun resetTypography(): KeyCustomStyleConfig = copy(typography = StudioTypographyConfig.EMPTY)

    fun skinsFor(isDark: Boolean): Map<String, KeySkinOverride> =
        if (effectiveSkinDark(isDark)) darkSkins else lightSkins

    private fun isMergedKeyId(keyId: String?): Boolean =
        keyId != null && keyId != "at" && keyId.length in 2..3 && keyId.all { it in 'a'..'z' || it == ';' }

    private fun mergedFallbackId(keyId: String?, contains: (String) -> Boolean): String? {
        if (keyId == null) return null
        if (contains(keyId)) return keyId
        if (isMergedKeyId(keyId)) {
            for (ch in keyId) {
                val single = ch.toString()
                if (contains(single)) return single
            }
        }
        return null
    }

    fun directSkinFor(keyId: String?, isDark: Boolean): KeySkinOverride? {
        if (!isActive || keyId == null) return null
        return rawSkinFor(keyId, isDark)
    }

    fun skinFor(keyId: String?, isDark: Boolean): KeySkinOverride? {
        if (!isActive || keyId == null) return null
        rawSkinFor(keyId, isDark)?.let { return it }
        if (usesNumberScopedSkin(keyId, geometryScope)) {
            skinsFor(isDark)[keyId]?.let { return it }
        }
        if (isMergedKeyId(keyId)) {
            for (ch in keyId) {
                rawSkinFor(ch.toString(), isDark)?.let { return it }
            }
        }
        return null
    }

    /**
     * 合并键（两字母，如 qw/er/as）左右字母各自的文字色覆盖：
     * - 若合并键自身（如 "er"）显式设置了文字色，则整键统一用该色，此处返回 null；
     * - 否则仅在当前布局作用域下分别读取左字母与右字母的单键文字色，绝不串读 26 键字母色。
     */
    fun resolveMergedLetterColors(keyId: String?, isDark: Boolean): Pair<Color?, Color?>? {
        if (!isActive || keyId == null || keyId.length != 2 || !keyId.all { it in 'a'..'z' || it == ';' }) return null
        if (rawSkinFor(keyId, isDark)?.textColorArgb != null) return null
        val left = rawSkinFor(keyId[0].toString(), isDark)?.textColorArgb?.let(::Color)
        val right = rawSkinFor(keyId[1].toString(), isDark)?.textColorArgb?.let(::Color)
        return if (left != null || right != null) left to right else null
    }

    fun withGeometryScope(scope: String?): KeyCustomStyleConfig =
        if (geometryScope == scope) this else copy(geometryScope = scope)

    fun scopedGeometryKey(keyId: String, scope: String? = geometryScope): String {
        val cleanScope = scope?.trim()?.takeIf { it.isNotEmpty() } ?: return keyId
        return if (keyId.contains(':')) keyId else "$cleanScope:$keyId"
    }

    /** 忽略 enabled 总开关直接读取当前作用域下存储的原始几何覆盖，供编辑面板滑块回显。 */
    fun rawGeometryFor(keyId: String?, scope: String? = geometryScope): KeyGeometryOverride? {
        if (keyId == null) return null
        val scoped = scopedGeometryKey(keyId, scope)
        geometry[scoped]?.let { return it }
        if (scope != null) return null
        val resolved = mergedFallbackId(keyId) { it in geometry } ?: return null
        return geometry[resolved]
    }

    fun geometryFor(keyId: String?, scope: String? = geometryScope): KeyGeometryOverride? {
        if (!isActive || keyId == null) return null
        return rawGeometryFor(keyId, scope)
    }

    fun resolveCornerRadius(keyId: String?, baseDp: Dp): Dp {
        if (!isActive) return baseDp
        val custom = geometryFor(keyId)?.cornerRadiusDp ?: globalCornerRadiusDp ?: return baseDp
        return custom.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP).dp
    }

    fun resolveVisualPadding(keyId: String?, base: PaddingValues): PaddingValues {
        if (!isActive || keyId == null) return base
        val delta = geometryFor(keyId)?.visualInsetDp ?: return base
        val start = (base.calculateStartPadding(LayoutDirection.Ltr).value + delta).coerceIn(0f, 12f).dp
        val end = (base.calculateEndPadding(LayoutDirection.Ltr).value + delta).coerceIn(0f, 12f).dp
        val top = (base.calculateTopPadding().value + delta).coerceIn(0f, 12f).dp
        val bottom = (base.calculateBottomPadding().value + delta).coerceIn(0f, 12f).dp
        return PaddingValues(start = start, top = top, end = end, bottom = bottom)
    }

    fun widthScaleFor(keyId: String?, scope: String? = geometryScope): Float {
        if (!isActive || keyId == null) return 1f
        val scoped = scopedGeometryKey(keyId, scope)
        val direct = geometry[scoped]?.widthScale
        // 自定义布局未单独设该键宽度时回退到 26 键全局键宽，避免用户在 26 键调整宽窄后中文自定义布局不生效。
        val fallback = if (direct == null && scope == SCOPE_CUSTOM) geometry[keyId]?.widthScale else null
        return (direct ?: fallback ?: 1f).coerceIn(MIN_WIDTH_SCALE, MAX_WIDTH_SCALE)
    }

    fun isAlignedToPanelColumn(keyId: String?, scope: String? = geometryScope): Boolean {
        if (!isActive || keyId == null) return false
        val scoped = scopedGeometryKey(keyId, scope)
        return geometry[scoped]?.alignToPanelColumn == true
    }

    /** 是否对任意字母键（单字母、分号或合并字母键，排除 shift/space/delete/enter/tab 等功能键）启用了非 1.0 的自定义宽度缩放。 */
    val hasCustomLetterWidth: Boolean
        get() = isActive && geometry.any { (id, g) ->
            val bare = id.substringAfterLast(':')
            g.widthScale != null && kotlin.math.abs(g.widthScale - 1f) > 0.01f &&
                bare != "tab" &&
                bare.length in 1..3 &&
                bare.all { it in 'a'..'z' || it == ';' }
        }

    fun rowHeightWeight(rowId: String, baseWeight: Float = 1f): Float {
        if (!isActive) return baseWeight
        val mult = (rowHeightWeights[rowId] ?: 1f).coerceIn(MIN_ROW_HEIGHT_SCALE, MAX_ROW_HEIGHT_SCALE)
        return (baseWeight * mult).coerceAtLeast(0.4f)
    }

    fun groupSkinFor(isDark: Boolean, isFunctionKey: Boolean): KeySkinOverride? {
        if (!isActive) return null
        val key = if (isFunctionKey) GROUP_FUNCTION_SKIN_ID else scopedSkinKey(GROUP_LETTER_SKIN_ID)
        return skinsFor(isDark)[key]?.takeIf { it.hasColorOverride }
    }

    private fun applyColorOverride(
        skin: KeySkinOverride,
        baseBg: Color,
        baseText: Color,
        globalTextOverrideArgb: Int? = null,
    ): Pair<Color, Color> {
        val hasCustomBg = skin.bgColorArgb != null || skin.bgAlpha != null
        val rawBg = when {
            skin.bgColorArgb != null -> Color(skin.bgColorArgb)
            isTransparentKeysActive && !hasCustomBg -> Color.Transparent
            else -> baseBg
        }
        val alpha = skin.bgAlpha?.coerceIn(0f, 1f) ?: rawBg.alpha
        val finalBg = rawBg.copy(alpha = alpha)
        val finalText = when {
            skin.textColorArgb != null -> Color(skin.textColorArgb)
            // 用户在自由调色板显式设置了全局按键主字色/功能键字色时，直接使用调色板目标色，
            // 不依赖调用方传入的 baseText，也避免被单键底色的自动黑白反色覆盖。
            globalTextOverrideArgb != null -> Color(globalTextOverrideArgb)
            skin.bgColorArgb != null && alpha >= 0.35f ->
                if (rawBg.luminance() > 0.52f) Color(0xFF1F1F1F) else Color(0xFFF5F5F5)
            else -> baseText
        }
        return finalBg to finalText
    }

    /** 判断指定按键是否显式覆盖了背景色/透明度（只改文字色时返回 false，避免毛玻璃按键退回实色填充）。 */
    fun hasExplicitBgOverride(
        keyId: String?,
        isDark: Boolean,
        isFunctionKey: Boolean = false,
    ): Boolean {
        if (isTransparentKeysActive) return true
        val fnKey = isFunctionKey || (keyId != null && (keyId in ALL_FUNCTION_IDS || keyId in EXTRA_FUNCTION_IDS))
        val p = paletteFor(isDark)
        val paletteBgArgb = when {
            keyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
            fnKey -> p.functionKeyBgArgb
            else -> p.keyBgArgb
        }
        // 整图覆盖生效时，单键背景由 drawKeyCapSkinImage 叠画；底层键帽仅在调色板显式半透明/全透明时覆盖，否则保留主题/毛玻璃底色，避免透明 PNG 整图让键帽底色消失、暗色文字隐身。
        if (shouldDrawUnifiedOverlayForKey(keyId, isDark)) {
            return paletteBgArgb != null && Color(paletteBgArgb).alpha < 0.99f
        }
        if (!isActive) return false
        val direct = skinFor(keyId, isDark)
        if (direct != null && (direct.bgColorArgb != null || direct.bgAlpha != null)) return true
        if (keyId != null && isMergedKeyId(keyId)) {
            if (keyId.any { ch -> rawSkinFor(ch.toString(), isDark)?.let { it.bgColorArgb != null || it.bgAlpha != null } == true }) {
                return true
            }
        }
        val uncataloguedKey = keyId == null || (keyId !in ALL_LETTER_IDS && keyId !in ALL_FUNCTION_IDS)
        if (uncataloguedKey) {
            groupSkinFor(isDark, fnKey)?.let { groupSkin ->
                if (groupSkin.bgColorArgb != null || groupSkin.bgAlpha != null) return true
            }
        }
        if (paletteBgArgb == null) return false
        return Color(paletteBgArgb).alpha < 0.99f
    }

    /**
     * 计算单键实际背景色与文字色；若只改了背景色未改文字色，按亮度自动给高对比文字色。
     * 返回 null 表示该键没有皮肤覆盖，直接沿用原主题/毛玻璃链路。
     */
    fun resolveSkinColors(
        keyId: String?,
        isDark: Boolean,
        baseBg: Color,
        baseText: Color,
        isFunctionKey: Boolean = false,
    ): Pair<Color, Color>? {
        val p = paletteFor(isDark)
        val usesSpecialTextSlot = isFunctionKey || (keyId != null && keyId in SPECIAL_TEXT_FUNCTION_IDS)
        val globalTextOverrideArgb = if (usesSpecialTextSlot) p.functionKeyTextArgb else p.keyTextArgb
        // 开启「整图覆盖按键皮肤」且该键未隐藏全局整图时：
        // 底层键帽保留主题/调色板底色（实色整图直接盖住；透明 PNG 整图则露出键帽底色，避免暗字和数字隐身）；
        // 仅当用户显式开启「全键透明无边框」或调色板底色透明度为 0 时才透明。
        if (shouldDrawUnifiedOverlayForKey(keyId, isDark)) {
            val fnKey = isFunctionKey || (keyId != null && (keyId in ALL_FUNCTION_IDS || keyId in EXTRA_FUNCTION_IDS))
            val paletteBgArgb = when {
                keyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
                fnKey -> p.functionKeyBgArgb
                else -> p.keyBgArgb
            }
            val underlyingBg = when {
                isTransparentKeysActive -> Color.Transparent
                paletteBgArgb != null -> Color(paletteBgArgb)
                else -> baseBg
            }
            if (!skinImages.unifiedKeyOverlayAllowSingleKey) {
                val fgOverride = skinFor(keyId, isDark)?.textColorArgb?.let(::Color)
                return underlyingBg to (fgOverride ?: globalTextOverrideArgb?.let(::Color) ?: baseText)
            }
            val skin = resolvedSingleKeySkin(keyId, isDark)
            val finalText = if (skin != null && skin.hasColorOverride) {
                applyColorOverride(skin, underlyingBg, baseText, globalTextOverrideArgb).second
            } else {
                globalTextOverrideArgb?.let(::Color) ?: baseText
            }
            return underlyingBg to finalText
        }
        val skin = resolvedSingleKeySkin(keyId, isDark)?.takeIf { it.hasColorOverride }
        if (skin != null && skin.hasColorOverride) {
            return applyColorOverride(skin, baseBg, baseText, globalTextOverrideArgb)
        }
        if (isTransparentKeysActive) {
            return Color.Transparent to (globalTextOverrideArgb?.let(::Color) ?: baseText)
        }
        if (!isActive) return null
        val fnKey = isFunctionKey || (keyId != null && (keyId in ALL_FUNCTION_IDS || keyId in EXTRA_FUNCTION_IDS))
        val uncataloguedKey = keyId == null || (keyId !in ALL_LETTER_IDS && keyId !in ALL_FUNCTION_IDS)
        if (uncataloguedKey) {
            groupSkinFor(isDark, fnKey)?.let { groupSkin ->
                return applyColorOverride(groupSkin, baseBg, baseText, globalTextOverrideArgb)
            }
        }
        // 全局调色板显式设定了半透明/全透明背景时，优先尊重该透明度，避免被毛玻璃默认按键不透明度强行盖回。
        val paletteBgArgb = when {
            keyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
            fnKey -> p.functionKeyBgArgb
            else -> p.keyBgArgb
        } ?: return null
        val paletteBg = Color(paletteBgArgb)
        return if (paletteBg.alpha < 0.99f) paletteBg to (globalTextOverrideArgb?.let(::Color) ?: baseText) else null
    }

    /**
     * 解析该键在未设置单键覆写时实际继承到的背景色 ARGB（数字键盘未覆写时优先回退全局同名键 > 组批量色 > 外层外观调色板），
     * 均未配置时返回 null（表示跟随主题默认）。
     */
    fun inheritedBgArgb(keyId: String?, isDark: Boolean, isFunctionKey: Boolean = false): Int? {
        if (keyId != null && usesNumberScopedSkin(keyId, geometryScope)) {
            skinsFor(isDark)[keyId]?.let { fallback ->
                val rgb = fallback.bgColorArgb
                if (rgb != null) {
                    val a = ((fallback.bgAlpha ?: 1f).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                    return (a shl 24) or (rgb and 0x00FFFFFF)
                }
            }
        }
        val fnKey = isFunctionKey || (keyId != null && (keyId in ALL_FUNCTION_IDS || keyId in EXTRA_FUNCTION_IDS))
        val uncataloguedKey = keyId == null || (keyId !in ALL_LETTER_IDS && keyId !in ALL_FUNCTION_IDS)
        if (uncataloguedKey) {
            groupSkinFor(isDark, fnKey)?.let { group ->
                val rgb = group.bgColorArgb
                if (rgb != null) {
                    val a = ((group.bgAlpha ?: 1f).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                    return (a shl 24) or (rgb and 0x00FFFFFF)
                }
            }
        }
        val p = paletteFor(isDark)
        return when {
            keyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
            fnKey -> p.functionKeyBgArgb
            else -> p.keyBgArgb
        }
    }

    /**
     * 解析该键在未设置单键覆写时实际继承到的文字/图标色 ARGB（数字键盘未覆写时优先回退全局同名键 > 组批量色 > 外层外观调色板），
     * 均未配置时返回 null（表示跟随主题默认）。
     */
    fun inheritedTextArgb(keyId: String?, isDark: Boolean, isFunctionKey: Boolean = false): Int? {
        if (keyId != null && usesNumberScopedSkin(keyId, geometryScope)) {
            skinsFor(isDark)[keyId]?.textColorArgb?.let { return it }
        }
        val fnKey = isFunctionKey || (keyId != null && (keyId in ALL_FUNCTION_IDS || keyId in EXTRA_FUNCTION_IDS))
        val uncataloguedKey = keyId == null || (keyId !in ALL_LETTER_IDS && keyId !in ALL_FUNCTION_IDS)
        if (uncataloguedKey) {
            groupSkinFor(isDark, fnKey)?.textColorArgb?.let { return it }
        }
        val p = paletteFor(isDark)
        val usesSpecialTextSlot = isFunctionKey || (keyId != null && keyId in SPECIAL_TEXT_FUNCTION_IDS)
        return if (usesSpecialTextSlot) p.functionKeyTextArgb else p.keyTextArgb
    }

    /** 侧栏符号条（数字/九键/笔画左侧栏）实际背景色与文字色：支持独立单键皮肤、全键透明、批量按键底色及自动高对比反色。 */
    fun resolveSideRailSkin(sideKeyId: String?, isDark: Boolean, baseBg: Color, baseText: Color): Pair<Color, Color>? {
        if (!isActive) return null
        if (sideKeyId != null) {
            resolveSkinColors(sideKeyId, isDark, baseBg, baseText, isFunctionKey = false)?.let { return it }
        }
        if (isTransparentKeysActive) return Color.Transparent to baseText
        return resolveSkinColors(null, isDark, baseBg, baseText, isFunctionKey = false)
    }

    fun withGlobalCorner(dp: Float?): KeyCustomStyleConfig {
        val clean = dp?.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP)?.roundToInt()?.toFloat()
        return copy(enabled = true, globalCornerRadiusDp = clean)
    }

    fun withRowHeight(rowId: String, scale: Float?): KeyCustomStyleConfig {
        val clean = scale?.let { (it.coerceIn(MIN_ROW_HEIGHT_SCALE, MAX_ROW_HEIGHT_SCALE) * 20f).roundToInt() / 20f }
        val next = if (clean == null || clean == 1f) rowHeightWeights - rowId else rowHeightWeights + (rowId to clean)
        return copy(enabled = true, rowHeightWeights = next)
    }

    fun withGeometry(
        keyId: String,
        scope: String? = geometryScope,
        update: (KeyGeometryOverride) -> KeyGeometryOverride,
    ): KeyCustomStyleConfig {
        val targetKey = scopedGeometryKey(keyId, scope)
        val prev = geometry[targetKey] ?: KeyGeometryOverride()
        val raw = update(prev)
        val preserveUnitWidth = scope == SCOPE_CUSTOM && geometry[keyId]?.widthScale != null
        val normalized = KeyGeometryOverride(
            widthScale = raw.widthScale?.let { (it.coerceIn(MIN_WIDTH_SCALE, MAX_WIDTH_SCALE) * 10f).roundToInt() / 10f }
                ?.takeUnless { it == 1f && !preserveUnitWidth },
            visualInsetDp = raw.visualInsetDp?.let { (it.coerceIn(MIN_INSET_DP, MAX_INSET_DP) * 2f).roundToInt() / 2f }
                ?.takeUnless { it == 0f },
            cornerRadiusDp = raw.cornerRadiusDp?.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP)?.roundToInt()?.toFloat(),
            alignToPanelColumn = raw.alignToPanelColumn,
        )
        val next = if (normalized.isEmpty) geometry - targetKey else geometry + (targetKey to normalized)
        return copy(enabled = true, geometry = next)
    }

    fun clearGeometry(keyId: String, scope: String? = geometryScope): KeyCustomStyleConfig {
        val targetKey = scopedGeometryKey(keyId, scope)
        return copy(geometry = geometry - targetKey)
    }

    fun withSkin(keyId: String, isDark: Boolean, update: (KeySkinOverride) -> KeySkinOverride): KeyCustomStyleConfig {
        val targetDark = effectiveSkinDark(isDark)
        val currentMap = skinsFor(targetDark)
        val targetKey = scopedSkinKey(keyId)
        val prev = currentMap[targetKey] ?: KeySkinOverride()
        val raw = update(prev)
        val cleanImg = raw.imageFile?.trim()?.takeIf { it.isNotEmpty() }
        val normalized = KeySkinOverride(
            bgColorArgb = raw.bgColorArgb,
            textColorArgb = raw.textColorArgb,
            bgAlpha = raw.bgAlpha?.let { (it.coerceIn(0f, 1f) * 20f).roundToInt() / 20f },
            imageFile = cleanImg,
            imageAlpha = raw.imageAlpha?.let { (it.coerceIn(0.1f, 1f) * 20f).roundToInt() / 20f },
            imageCrop = if (cleanImg != null) raw.imageCrop?.normalized() else null,
            hideUnifiedOverlay = raw.hideUnifiedOverlay,
        )
        val nextMap = if (normalized.isEmpty) currentMap - targetKey else currentMap + (targetKey to normalized)
        return if (targetDark) copy(enabled = true, darkSkins = nextMap) else copy(enabled = true, lightSkins = nextMap)
    }

    fun applySkinToKeys(keyIds: Collection<String>, isDark: Boolean, skin: KeySkinOverride?): KeyCustomStyleConfig {
        val targetDark = effectiveSkinDark(isDark)
        val nextMap = skinsFor(targetDark).toMutableMap()
        val clear = skin == null || skin.isEmpty
        for (id in keyIds) {
            val targetKey = scopedSkinKey(id)
            if (clear) nextMap.remove(targetKey) else nextMap[targetKey] = skin
        }
        val colorOnlyGroup = skin?.copy(imageFile = null, imageAlpha = null, imageCrop = null)?.takeIf { it.hasColorOverride }
        val isBulkLetters = keyIds.containsAll(ALL_LETTER_IDS) || (
            !geometryScope.isNullOrBlank() &&
                keyIds.size >= 8 &&
                keyIds.all { it.length in 1..2 && it.all { ch -> ch in 'a'..'z' || ch == ';' } }
            )
        if (isBulkLetters) {
            val groupKey = scopedSkinKey(GROUP_LETTER_SKIN_ID)
            if (clear || colorOnlyGroup == null) nextMap.remove(groupKey)
            else nextMap[groupKey] = colorOnlyGroup
        }
        if (keyIds.containsAll(ALL_FUNCTION_IDS)) {
            if (clear || colorOnlyGroup == null) nextMap.remove(GROUP_FUNCTION_SKIN_ID)
            else nextMap[GROUP_FUNCTION_SKIN_ID] = colorOnlyGroup
        }
        return if (targetDark) copy(enabled = true, darkSkins = nextMap) else copy(enabled = true, lightSkins = nextMap)
    }

    fun clearAllSkins(isDark: Boolean): KeyCustomStyleConfig =
        if (effectiveSkinDark(isDark)) copy(darkSkins = emptyMap()) else copy(lightSkins = emptyMap())

    fun resetKey(keyId: String): KeyCustomStyleConfig {
        val targetSkin = scopedSkinKey(keyId)
        return copy(
            geometry = geometry - scopedGeometryKey(keyId),
            lightSkins = lightSkins - targetSkin,
            darkSkins = darkSkins - targetSkin,
        )
    }

    companion object {
        val EMPTY = KeyCustomStyleConfig()
        const val MIN_CORNER_DP = 0f
        const val MAX_CORNER_DP = 24f
        const val MIN_WIDTH_SCALE = 0.6f
        const val MAX_WIDTH_SCALE = 2.0f
        const val MIN_INSET_DP = -1.5f
        const val MAX_INSET_DP = 8.0f
        const val MIN_ROW_HEIGHT_SCALE = 0.7f
        const val MAX_ROW_HEIGHT_SCALE = 1.65f

        const val ROW_NUM = "num"
        const val ROW_0 = "row0"
        const val ROW_1 = "row1"
        const val ROW_2 = "row2"
        const val CORNER_ALIGN_START = "start"
        const val CORNER_ALIGN_CENTER = "center"
        const val CORNER_ALIGN_END = "end"
        const val ROW2_GAP_KEEP = "keep"
        const val ROW2_GAP_EXTEND_NEIGHBOR = "neighbor"
        const val ROW2_GAP_STRETCH_ROW = "stretch"
        const val ROW_BOTTOM = "bottom"

        val ALL_LETTER_IDS: List<String> = ('a'..'z').map { it.toString() }
        val ALL_NUMBER_ROW_IDS: List<String> = (1..9).map { "numrow_$it" } + "numrow_0"
        val ALL_FUNCTION_IDS: List<String> = listOf("shift", "delete", "symbol", "number", "comma", "space", "period", "language", "enter", "reset")
        val EXTRA_FUNCTION_IDS: Set<String> = setOf("back", "expand", "lock", "more")
        /** 数字键盘支持独立覆写涂色（与 26 键等布局互不串色、未设时自动回退全局裸键）的功能/共享键。 */
        val NUMBER_SCOPED_SHARED_KEYS: Set<String> = setOf("space", "period", "delete", "enter", "symbol", "back", "at")
        /** 实盘接收 specialKeyTextColor（功能键字/图标色）而非 keyTextColor（按键主字色）的键位集合。 */
        private val SPECIAL_TEXT_FUNCTION_IDS: Set<String> = setOf("shift", "delete", "symbol", "number", "language", "enter", "reset", "back", "expand", "lock", "more")
        const val GROUP_LETTER_SKIN_ID = "_group_letter"
        const val GROUP_FUNCTION_SKIN_ID = "_group_function"
        const val SCOPE_CUSTOM = "custom"
        const val SCOPE_FOURTEEN = "k14"
        const val SCOPE_T9 = "t9"
        const val SCOPE_NUMBER = "number"
        const val SCOPE_STROKE = "stroke"
        const val SCOPE_SYMBOL = "symbol"

        /** 方案自带或导入的扩展键盘 section（如乱序17键 qwerty_lxsq17）独立作用域，与 26 键完全隔离。 */
        fun sectionScope(section: String): String = "section:${section.trim()}"
        val ALL_STROKE_IDS: List<String> = listOf("stroke_h", "stroke_s", "stroke_p", "stroke_n", "stroke_z", "stroke_star", "stroke_split", "comma", "period")

        /** 数字行单键稳定样式 ID（数字 0-9 用 `numrow_<digit>`，自定义符号槽位用 `numrow_slot_<index>`）。 */
        fun numberRowKeyId(index: Int, label: String): String {
            val trimmed = label.trim()
            return if (trimmed.length == 1 && trimmed[0] in '0'..'9') "numrow_$trimmed"
            else "numrow_slot_$index"
        }

        /** 精选单键皮肤调色板（兼容浅深两套）。 */
        val SKIN_SWATCHES: List<Pair<String, Int>> = listOf(
            "纯白" to Color(0xFFFFFFFF).toArgb(),
            "浅灰" to Color(0xFFE5E7EB).toArgb(),
            "深灰" to Color(0xFF374151).toArgb(),
            "炭黑" to Color(0xFF18181B).toArgb(),
            "晴空蓝" to Color(0xFF3B82F6).toArgb(),
            "薄荷绿" to Color(0xFF10B981).toArgb(),
            "樱花粉" to Color(0xFFF472B6).toArgb(),
            "薰衣草" to Color(0xFFA78BFA).toArgb(),
            "暖琥珀" to Color(0xFFF59E0B).toArgb(),
            "珊瑚橙" to Color(0xFFFB7185).toArgb(),
        )
    }
}

val LocalKeyCustomStyleConfig = staticCompositionLocalOf { KeyCustomStyleConfig.EMPTY }
val LocalKeyCustomStyleDark = staticCompositionLocalOf { false }

/**
 * 独立存储管理，写进单独的 SharedPreferences 键 `key_custom_styles_v1`，与主线所有旧偏好键完全隔离。
 */
object KeyCustomStyleStore {
    const val PREF_KEY = "key_custom_styles_v1"

    @Volatile private var cachedRawJson: String? = null
    @Volatile private var cachedConfig: KeyCustomStyleConfig = KeyCustomStyleConfig.EMPTY

    fun load(context: Context): KeyCustomStyleConfig {
        val raw = SettingsPreferences.getPrefsPublic(context).getString(PREF_KEY, null)
        if (raw.isNullOrBlank()) {
            cachedRawJson = null
            cachedConfig = KeyCustomStyleConfig.EMPTY
            return KeyCustomStyleConfig.EMPTY
        }
        if (raw == cachedRawJson) return cachedConfig
        val decoded = decode(raw)
        cachedRawJson = raw
        cachedConfig = decoded
        return decoded
    }

    fun save(context: Context, config: KeyCustomStyleConfig) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        // 剥离运行时 geometryScope 再写入全局缓存，防止九键/数字/14键等子页保存后污染 26 键默认作用域。
        val unscoped = config.withGeometryScope(null)
        val effective = if (!unscoped.hasAnyOverride && !unscoped.enabled) KeyCustomStyleConfig.EMPTY else unscoped
        val encoded = encode(effective)
        cachedRawJson = encoded
        cachedConfig = effective
        // 显式写入空 JSON 而非删键，确保源机重置工坊后经整机备份恢复到目标机时能可靠清除旧样式。
        prefs.edit().putString(PREF_KEY, encoded).apply()
    }

    /** 事务型同步落盘：仅当 SharedPreferences commit() 确已写入磁盘后才更新内存缓存并返回 true。 */
    internal fun saveSync(context: Context, config: KeyCustomStyleConfig): Boolean {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val unscoped = config.withGeometryScope(null)
        val effective = if (!unscoped.hasAnyOverride && !unscoped.enabled) KeyCustomStyleConfig.EMPTY else unscoped
        val encoded = encode(effective)
        val committed = prefs.edit().putString(PREF_KEY, encoded).commit()
        if (committed) {
            cachedRawJson = encoded
            cachedConfig = effective
        }
        return committed
    }

    fun resetAll(context: Context) {
        val encoded = encode(KeyCustomStyleConfig.EMPTY)
        cachedRawJson = encoded
        cachedConfig = KeyCustomStyleConfig.EMPTY
        SettingsPreferences.getPrefsPublic(context).edit().putString(PREF_KEY, encoded).apply()
    }

    /**
     * 仅恢复「基础设置」而未勾选「外观媒体」时使用：
     * 恢复调色、几何、圆角、角标、文案与开关等纯配置，同时保留目标机当前的贴图、贴纸与字体文件引用，避免引用悬空失效。
     */
    internal fun mergeSettingsPreservingLocalMedia(
        incoming: KeyCustomStyleConfig,
        current: KeyCustomStyleConfig,
    ): KeyCustomStyleConfig {
        fun mergeSkins(
            inc: Map<String, KeySkinOverride>,
            cur: Map<String, KeySkinOverride>,
        ): Map<String, KeySkinOverride> {
            val out = linkedMapOf<String, KeySkinOverride>()
            val allKeys = linkedSetOf<String>().apply {
                addAll(inc.keys)
                addAll(cur.keys)
            }
            for (k in allKeys) {
                val iSkin = inc[k]
                val cSkin = cur[k]
                val merged = when {
                    iSkin != null -> iSkin.copy(
                        imageFile = cSkin?.imageFile,
                        imageAlpha = cSkin?.imageAlpha,
                        imageCrop = cSkin?.imageCrop,
                    )
                    cSkin != null && cSkin.imageFile != null -> KeySkinOverride(
                        imageFile = cSkin.imageFile,
                        imageAlpha = cSkin.imageAlpha,
                        imageCrop = cSkin.imageCrop,
                    )
                    else -> null
                }
                if (merged != null && !merged.isEmpty) out[k] = merged
            }
            return out
        }

        fun mergePreedit(
            inc: StudioPreeditStyleConfig,
            cur: StudioPreeditStyleConfig,
        ): StudioPreeditStyleConfig = inc.copy(
            fontFile = cur.fontFile,
            bgImageLightFile = cur.bgImageLightFile,
            bgImageLightCrop = cur.bgImageLightCrop,
            bgImageDarkEnabled = cur.bgImageDarkEnabled,
            bgImageDarkFile = cur.bgImageDarkFile,
            bgImageDarkCrop = cur.bgImageDarkCrop,
            bgImageAlpha = cur.bgImageAlpha,
        )

        val mergedTypography = incoming.typography.copy(
            globalFontFile = current.typography.globalFontFile,
            keyFontFile = current.typography.keyFontFile,
            keyLabelFontFile = current.typography.keyLabelFontFile,
            candidateFontFile = current.typography.candidateFontFile,
            commentFontFile = current.typography.commentFontFile,
        )
        return incoming.copy(
            typography = mergedTypography,
            skinImages = current.skinImages,
            stickers = current.stickers,
            lightSkins = mergeSkins(incoming.lightSkins, current.lightSkins),
            darkSkins = mergeSkins(incoming.darkSkins, current.darkSkins),
            dockedPreedit = mergePreedit(incoming.dockedPreedit, current.dockedPreedit),
            floatingPreedit = mergePreedit(incoming.floatingPreedit, current.floatingPreedit),
        )
    }

    fun encode(config: KeyCustomStyleConfig): String {
        val root = JSONObject()
        root.put("enabled", config.enabled)
        if (config.transparentKeys) root.put("tKeys", true)
        config.keyShadowEnabled?.let { root.put("keyShadow", it) }
        if (config.shareLightDarkSkin) {
            root.put("shareLD", true)
            if (config.sharedSkinBaseDark) root.put("shareLDDark", true)
        }
        if (config.hiddenKeys.isNotEmpty()) {
            val arr = org.json.JSONArray()
            config.hiddenKeys.sorted().forEach { arr.put(it) }
            root.put("hiddenKeys", arr)
        }
        config.customSpaceLabel?.takeIf { it.isNotEmpty() }?.let { root.put("spaceLabel", it) }
        config.customEnglishSpaceLabel?.takeIf { it.isNotEmpty() }?.let { root.put("englishSpaceLabel", it) }
        if (!config.showSpaceIcon) root.put("showSpaceIcon", false)
        config.customDeleteLabel?.takeIf { it.isNotEmpty() }?.let { root.put("deleteLabel", it) }
        if (!config.showDeleteIcon) root.put("showDeleteIcon", false)
        config.customSymbolLabel?.takeIf { it.isNotEmpty() }?.let { root.put("symbolLabel", it) }
        config.customNumberLabel?.takeIf { it.isNotEmpty() }?.let { root.put("numberLabel", it) }
        config.upCornerAlign?.let { root.put("upCornerAlign", it) }
        config.downCornerAlign?.let { root.put("downCornerAlign", it) }
        if (config.upCornerVisibility.isNotEmpty()) {
            val obj = JSONObject()
            config.upCornerVisibility.toSortedMap().forEach { (k, v) -> obj.put(k, v) }
            root.put("upCornerVis", obj)
        }
        if (config.downCornerVisibility.isNotEmpty()) {
            val obj = JSONObject()
            config.downCornerVisibility.toSortedMap().forEach { (k, v) -> obj.put(k, v) }
            root.put("downCornerVis", obj)
        }
        config.row2LeftGapMode?.let { root.put("row2LeftGap", it) }
        config.row2RightGapMode?.let { root.put("row2RightGap", it) }
        if (config.scopedRow2Gaps.isNotEmpty()) {
            val scopedGaps = JSONObject()
            config.scopedRow2Gaps.forEach { (scopeKey, gap) ->
                if (!gap.isEmpty) {
                    val obj = JSONObject()
                    gap.left?.let { obj.put("left", it) }
                    gap.right?.let { obj.put("right", it) }
                    scopedGaps.put(scopeKey, obj)
                }
            }
            if (scopedGaps.length() > 0) root.put("scopedRow2Gaps", scopedGaps)
        }
        config.globalCornerRadiusDp?.let { root.put("globalCorner", it.toDouble()) }
        if (config.rowHeightWeights.isNotEmpty()) {
            val rows = JSONObject()
            config.rowHeightWeights.forEach { (k, v) -> rows.put(k, v.toDouble()) }
            root.put("rowHeights", rows)
        }
        if (config.geometry.isNotEmpty()) {
            val geo = JSONObject()
            config.geometry.forEach { (k, g) ->
                if (!g.isEmpty) {
                    val obj = JSONObject()
                    g.widthScale?.let { obj.put("w", it.toDouble()) }
                    g.visualInsetDp?.let { obj.put("i", it.toDouble()) }
                    g.cornerRadiusDp?.let { obj.put("r", it.toDouble()) }
                    if (g.alignToPanelColumn) obj.put("alignPanel", true)
                    geo.put(k, obj)
                }
            }
            root.put("geometry", geo)
        }
        fun encodeCrop(c: StudioImageCropTransform?): JSONObject? {
            val n = c?.normalized() ?: return null
            return JSONObject().apply {
                put("s", n.scale.toDouble())
                put("x", n.panX.toDouble())
                put("y", n.panY.toDouble())
            }
        }
        fun encodeSkins(map: Map<String, KeySkinOverride>): JSONObject {
            val out = JSONObject()
            map.forEach { (k, s) ->
                if (!s.isEmpty) {
                    val obj = JSONObject()
                    s.bgColorArgb?.let { obj.put("bg", it) }
                    s.textColorArgb?.let { obj.put("fg", it) }
                    s.bgAlpha?.let { obj.put("a", it.toDouble()) }
                    s.imageFile?.let { obj.put("img", it) }
                    s.imageAlpha?.let { obj.put("ia", it.toDouble()) }
                    if (s.imageFile != null) encodeCrop(s.imageCrop)?.let { obj.put("ic", it) }
                    if (s.hideUnifiedOverlay) obj.put("hUOv", true)
                    out.put(k, obj)
                }
            }
            return out
        }
        if (config.lightSkins.isNotEmpty()) root.put("lightSkins", encodeSkins(config.lightSkins))
        if (config.darkSkins.isNotEmpty()) root.put("darkSkins", encodeSkins(config.darkSkins))
        fun encodePalette(p: StudioPaletteOverride): JSONObject {
            val out = JSONObject()
            p.keyboardBgArgb?.let { out.put("kbBg", it) }
            p.bottomBarBgArgb?.let { out.put("botBg", it) }
            p.candidateBarBgArgb?.let { out.put("candBg", it) }
            p.keyBgArgb?.let { out.put("keyBg", it) }
            p.keyTextArgb?.let { out.put("keyFg", it) }
            p.keySubTextArgb?.let { out.put("subFg", it) }
            p.functionKeyBgArgb?.let { out.put("fnBg", it) }
            p.functionKeyTextArgb?.let { out.put("fnFg", it) }
            p.enterKeyBgArgb?.let { out.put("entBg", it) }
            p.candidateTextArgb?.let { out.put("candFg", it) }
            p.candidateSelectedTextArgb?.let { out.put("selFg", it) }
            p.accentArgb?.let { out.put("acc", it) }
            return out
        }
        if (!config.lightPalette.isEmpty) root.put("lightPalette", encodePalette(config.lightPalette))
        if (!config.darkPalette.isEmpty) root.put("darkPalette", encodePalette(config.darkPalette))
        if (!config.typography.isEmpty) {
            val t = config.typography
            val out = JSONObject()
            t.keyTextScale?.let { out.put("kScale", it.toDouble()) }
            t.keyTextWeight?.let { out.put("kW", it) }
            t.keyTextOffsetYDp?.let { out.put("kOffY", it.toDouble()) }
            t.keySubTextScale?.let { out.put("sScale", it.toDouble()) }
            t.keySubTextWeight?.let { out.put("sW", it) }
            t.t9KeyTextScale?.let { out.put("t9KScale", it.toDouble()) }
            t.t9KeyTextWeight?.let { out.put("t9KW", it) }
            t.t9KeySubTextScale?.let { out.put("t9SScale", it.toDouble()) }
            t.t9KeySubTextWeight?.let { out.put("t9SW", it) }
            t.candidateTextScale?.let { out.put("cScale", it.toDouble()) }
            t.candidateTextWeight?.let { out.put("cW", it) }
            t.preeditTextScale?.let { out.put("pScale", it.toDouble()) }
            t.preeditTextWeight?.let { out.put("pW", it) }
            t.commentTextScale?.let { out.put("mScale", it.toDouble()) }
            t.globalFontFile?.let { out.put("gFont", it) }
            t.keyFontFile?.let { out.put("kFont", it) }
            t.keyLabelFontFile?.let { out.put("lFont", it) }
            t.candidateFontFile?.let { out.put("cFont", it) }
            t.commentFontFile?.let { out.put("mFont", it) }
            if (t.overrideColorFont) out.put("ovColF", true)
            root.put("typography", out)
        }
        if (!config.skinImages.isEmpty) {
            val s = config.skinImages
            val out = JSONObject()
            if (s.unifiedKeyOverlayEnabled) out.put("uOvEn", true)
            if (s.unifiedKeyOverlayAllowSingleKey) out.put("uOvSk", true)
            if (s.unifiedKeyOverlayOnTop) out.put("uOvTop", true)
            if (s.unifiedKeyOverlayDarkEnabled) out.put("uOvDEn", true)
            s.unifiedKeyOverlayLightFile?.let { out.put("uOvL", it) }
            if (s.unifiedKeyOverlayLightFile != null) encodeCrop(s.unifiedKeyOverlayLightCrop)?.let { out.put("uOvLC", it) }
            s.unifiedKeyOverlayDarkFile?.let { out.put("uOvD", it) }
            if (s.unifiedKeyOverlayDarkFile != null) encodeCrop(s.unifiedKeyOverlayDarkCrop)?.let { out.put("uOvDC", it) }
            out.put("uOvA", s.unifiedKeyOverlayAlpha.toDouble())
            out.put("kAlpha", s.keyImageAlpha.toDouble())
            root.put("skinImages", out)
        }
        fun encodePreedit(p: StudioPreeditStyleConfig): JSONObject = JSONObject().apply {
            p.heightDp?.let { put("h", it.toDouble()) }
            p.horizontalPaddingDp?.let { put("hp", it.toDouble()) }
            p.cornerRadiusDp?.let { put("r", it.toDouble()) }
            p.align?.let { put("al", it) }
            p.textScale?.let { put("ts", it.toDouble()) }
            p.textWeight?.let { put("tw", it) }
            p.fontFile?.let { put("ff", it) }
            p.lightTextArgb?.let { put("lt", it) }
            p.darkTextArgb?.let { put("dt", it) }
            p.lightBgArgb?.let { put("lb", it) }
            p.darkBgArgb?.let { put("db", it) }
            p.bgAlpha?.let { put("ba", it.toDouble()) }
            p.bgImageLightFile?.let { put("il", it) }
            if (p.bgImageLightFile != null) encodeCrop(p.bgImageLightCrop)?.let { put("ilC", it) }
            if (p.bgImageDarkEnabled) put("idEn", true)
            p.bgImageDarkFile?.let { put("id", it) }
            if (p.bgImageDarkFile != null) encodeCrop(p.bgImageDarkCrop)?.let { put("idC", it) }
            p.bgImageAlpha?.let { put("ia", it.toDouble()) }
            p.lightBorderArgb?.let { put("lbd", it) }
            p.darkBorderArgb?.let { put("dbd", it) }
            p.borderWidthDp?.let { put("bw", it.toDouble()) }
        }
        if (!config.dockedPreedit.isEmpty) root.put("dockedPreedit", encodePreedit(config.dockedPreedit))
        if (!config.floatingPreedit.isEmpty) root.put("floatingPreedit", encodePreedit(config.floatingPreedit))
        if (config.stickers.isNotEmpty()) {
            val arr = org.json.JSONArray()
            config.stickers.take(StudioStickerItem.MAX_COUNT).forEach { st ->
                val cleanImg = st.imageFile.trim()
                if (cleanImg.isNotEmpty()) {
                    val item = st.normalized()
                    arr.put(JSONObject().apply {
                        put("id", item.id)
                        put("img", cleanImg)
                        put("x", item.xFraction.toDouble())
                        put("y", item.yFraction.toDouble())
                        put("w", item.widthFraction.toDouble())
                        if (item.rotationDeg != 0f) put("rot", item.rotationDeg.toDouble())
                        if (item.alpha < 0.999f) put("a", item.alpha.toDouble())
                        if (item.behindKeys) put("behind", true)
                        if (!item.allowTopOverhang) put("overhang", false)
                        if (item.flipX) put("flipX", true)
                        if (!item.enabled) put("en", false)
                    })
                }
            }
            if (arr.length() > 0) root.put("stickers", arr)
        }
        return root.toString()
    }

    fun decode(raw: String?): KeyCustomStyleConfig {
        if (raw.isNullOrBlank()) return KeyCustomStyleConfig.EMPTY
        return runCatching { decodeStrict(raw) }.getOrDefault(KeyCustomStyleConfig.EMPTY)
    }

    /** 严格解码：供皮肤包导入校验使用，JSON 损坏直接抛异常而不静默回退为空样式。 */
    internal fun decodeStrict(raw: String): KeyCustomStyleConfig {
        require(raw.isNotBlank()) { "style.json 内容为空" }
        val root = JSONObject(raw)
        val enabled = root.optBoolean("enabled", false)
        val transparentKeys = root.optBoolean("tKeys", false)
        val keyShadowEnabled = if (root.has("keyShadow")) root.optBoolean("keyShadow") else null
        val globalCorner = if (root.has("globalCorner")) root.optDouble("globalCorner").toFloat()
            .takeIf { it.isFinite() }?.coerceIn(KeyCustomStyleConfig.MIN_CORNER_DP, KeyCustomStyleConfig.MAX_CORNER_DP) else null
        val rowHeights = buildMap {
            root.optJSONObject("rowHeights")?.let { obj ->
                val it = obj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val v = obj.optDouble(k, 1.0).toFloat()
                    if (v.isFinite()) put(k, v.coerceIn(KeyCustomStyleConfig.MIN_ROW_HEIGHT_SCALE, KeyCustomStyleConfig.MAX_ROW_HEIGHT_SCALE))
                }
            }
        }
        val geometry = buildMap {
            root.optJSONObject("geometry")?.let { obj ->
                val it = obj.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val item = obj.optJSONObject(k) ?: continue
                        val g = KeyGeometryOverride(
                            widthScale = if (item.has("w")) item.optDouble("w").toFloat().takeIf { f -> f.isFinite() }
                                ?.coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE) else null,
                            visualInsetDp = if (item.has("i")) item.optDouble("i").toFloat().takeIf { f -> f.isFinite() }
                                ?.coerceIn(KeyCustomStyleConfig.MIN_INSET_DP, KeyCustomStyleConfig.MAX_INSET_DP) else null,
                            cornerRadiusDp = if (item.has("r")) item.optDouble("r").toFloat().takeIf { f -> f.isFinite() }
                                ?.coerceIn(KeyCustomStyleConfig.MIN_CORNER_DP, KeyCustomStyleConfig.MAX_CORNER_DP) else null,
                            alignToPanelColumn = item.optBoolean("alignPanel", false),
                        )
                        if (!g.isEmpty) put(k, g)
                    }
                }
            }
            fun decodeCrop(obj: JSONObject?): StudioImageCropTransform? {
                if (obj == null) return null
                val s = obj.optDouble("s", 1.0).toFloat()
                val x = obj.optDouble("x", 0.0).toFloat()
                val y = obj.optDouble("y", 0.0).toFloat()
                return StudioImageCropTransform(scale = s, panX = x, panY = y).normalized()
            }
            fun decodeSkins(obj: JSONObject?): Map<String, KeySkinOverride> = buildMap {
                if (obj == null) return@buildMap
                val it = obj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val item = obj.optJSONObject(k) ?: continue
                    val imgFile = if (item.has("img")) item.optString("img").trim().takeIf { it.isNotEmpty() } else null
                    val s = KeySkinOverride(
                        bgColorArgb = if (item.has("bg")) item.optInt("bg") else null,
                        textColorArgb = if (item.has("fg")) item.optInt("fg") else null,
                        bgAlpha = if (item.has("a")) item.optDouble("a").toFloat().takeIf { f -> f.isFinite() }
                            ?.coerceIn(0f, 1f) else null,
                        imageFile = imgFile,
                        imageAlpha = if (item.has("ia")) item.optDouble("ia").toFloat().takeIf { f -> f.isFinite() }
                            ?.coerceIn(0.1f, 1f) else null,
                        imageCrop = if (imgFile != null) decodeCrop(item.optJSONObject("ic")) else null,
                        hideUnifiedOverlay = item.optBoolean("hUOv", false),
                    )
                    if (!s.isEmpty) put(k, s)
                }
            }
            fun decodePalette(obj: JSONObject?): StudioPaletteOverride {
                if (obj == null) return StudioPaletteOverride()
                fun optArgb(key: String) = if (obj.has(key)) obj.optInt(key) else null
                return StudioPaletteOverride(
                    keyboardBgArgb = optArgb("kbBg"),
                    bottomBarBgArgb = optArgb("botBg"),
                    candidateBarBgArgb = optArgb("candBg"),
                    keyBgArgb = optArgb("keyBg"),
                    keyTextArgb = optArgb("keyFg"),
                    keySubTextArgb = optArgb("subFg"),
                    functionKeyBgArgb = optArgb("fnBg"),
                    functionKeyTextArgb = optArgb("fnFg"),
                    enterKeyBgArgb = optArgb("entBg"),
                    candidateTextArgb = optArgb("candFg"),
                    candidateSelectedTextArgb = optArgb("selFg"),
                    accentArgb = optArgb("acc"),
                )
            }
            fun decodeTypography(obj: JSONObject?): StudioTypographyConfig {
                if (obj == null) return StudioTypographyConfig.EMPTY
                fun optScale(key: String, max: Float) =
                    if (obj.has(key)) obj.optDouble(key).toFloat().takeIf { it.isFinite() }
                        ?.coerceIn(StudioTypographyConfig.MIN_TEXT_SCALE, max) else null
                fun optWeight(key: String) =
                    if (obj.has(key)) obj.optInt(key).coerceIn(StudioTypographyConfig.MIN_WEIGHT, StudioTypographyConfig.MAX_WEIGHT) else null
                fun optOffsetY(key: String) =
                    if (obj.has(key)) obj.optDouble(key).toFloat().takeIf { it.isFinite() }
                        ?.let { (it.coerceIn(StudioTypographyConfig.MIN_OFFSET_Y_DP, StudioTypographyConfig.MAX_OFFSET_Y_DP) * 2f).roundToInt() / 2f }
                        ?.takeUnless { it == 0f } else null
                fun optStr(key: String) =
                    if (obj.has(key)) obj.optString(key).trim().takeIf { it.isNotEmpty() } else null
                return StudioTypographyConfig(
                    keyTextScale = optScale("kScale", StudioTypographyConfig.MAX_TEXT_SCALE),
                    keyTextWeight = optWeight("kW"),
                    keyTextOffsetYDp = optOffsetY("kOffY"),
                    keySubTextScale = optScale("sScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    keySubTextWeight = optWeight("sW"),
                    t9KeyTextScale = optScale("t9KScale", StudioTypographyConfig.MAX_TEXT_SCALE),
                    t9KeyTextWeight = optWeight("t9KW"),
                    t9KeySubTextScale = optScale("t9SScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    t9KeySubTextWeight = optWeight("t9SW"),
                    candidateTextScale = optScale("cScale", StudioTypographyConfig.MAX_TEXT_SCALE),
                    candidateTextWeight = optWeight("cW"),
                    preeditTextScale = optScale("pScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    preeditTextWeight = optWeight("pW"),
                    commentTextScale = optScale("mScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    globalFontFile = optStr("gFont"),
                    keyFontFile = optStr("kFont"),
                    keyLabelFontFile = optStr("lFont"),
                    candidateFontFile = optStr("cFont"),
                    commentFontFile = optStr("mFont"),
                    overrideColorFont = obj.optBoolean("ovColF", false),
                )
            }
            fun decodeSkinImages(obj: JSONObject?): StudioSkinImagesConfig {
                if (obj == null) return StudioSkinImagesConfig.EMPTY
                fun optStr(k: String) = if (obj.has(k)) obj.optString(k).trim().takeIf { it.isNotEmpty() } else null
                val lightFile = optStr("uOvL")
                val darkFile = optStr("uOvD")
                return StudioSkinImagesConfig(
                    unifiedKeyOverlayEnabled = obj.optBoolean("uOvEn", false),
                    unifiedKeyOverlayAllowSingleKey = obj.optBoolean("uOvSk", false),
                    unifiedKeyOverlayOnTop = obj.optBoolean("uOvTop", false),
                    unifiedKeyOverlayDarkEnabled = if (obj.has("uOvDEn")) obj.optBoolean("uOvDEn", false) else !darkFile.isNullOrBlank(),
                    unifiedKeyOverlayLightFile = lightFile,
                    unifiedKeyOverlayLightCrop = if (lightFile != null) decodeCrop(obj.optJSONObject("uOvLC")) else null,
                    unifiedKeyOverlayDarkFile = darkFile,
                    unifiedKeyOverlayDarkCrop = if (darkFile != null) decodeCrop(obj.optJSONObject("uOvDC")) else null,
                    unifiedKeyOverlayAlpha = obj.optDouble("uOvA", 1.0).toFloat().takeIf { it.isFinite() }
                        ?.coerceIn(0.1f, 1f) ?: 1f,
                    keyImageAlpha = obj.optDouble("kAlpha", 1.0).toFloat().takeIf { it.isFinite() }
                        ?.coerceIn(0.1f, 1f) ?: 1f,
                )
            }
            fun decodePreedit(obj: JSONObject?): StudioPreeditStyleConfig {
                if (obj == null) return StudioPreeditStyleConfig.EMPTY
                fun optFloat(k: String) = if (obj.has(k)) obj.optDouble(k).toFloat().takeIf { it.isFinite() } else null
                fun optInt(k: String) = if (obj.has(k)) obj.optInt(k) else null
                fun optStr(k: String) = if (obj.has(k)) obj.optString(k).trim().takeIf { it.isNotEmpty() } else null
                val lightImg = optStr("il")
                val darkImg = optStr("id")
                return StudioPreeditStyleConfig(
                    heightDp = optFloat("h"),
                    horizontalPaddingDp = optFloat("hp"),
                    cornerRadiusDp = optFloat("r"),
                    align = optStr("al"),
                    textScale = optFloat("ts"),
                    textWeight = optInt("tw"),
                    fontFile = optStr("ff"),
                    lightTextArgb = optInt("lt"),
                    darkTextArgb = optInt("dt"),
                    lightBgArgb = optInt("lb"),
                    darkBgArgb = optInt("db"),
                    bgAlpha = optFloat("ba"),
                    bgImageLightFile = lightImg,
                    bgImageLightCrop = if (lightImg != null) decodeCrop(obj.optJSONObject("ilC")) else null,
                    bgImageDarkEnabled = if (obj.has("idEn")) obj.optBoolean("idEn", false) else !darkImg.isNullOrBlank(),
                    bgImageDarkFile = darkImg,
                    bgImageDarkCrop = if (darkImg != null) decodeCrop(obj.optJSONObject("idC")) else null,
                    bgImageAlpha = optFloat("ia"),
                    lightBorderArgb = optInt("lbd"),
                    darkBorderArgb = optInt("dbd"),
                    borderWidthDp = optFloat("bw"),
                ).normalized()
            }
            val hiddenSet = buildSet {
                val arr = root.optJSONArray("hiddenKeys")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }
            val customSpaceLabel = if (root.has("spaceLabel")) {
                root.optString("spaceLabel").take(48).takeIf { it.isNotEmpty() }
            } else null
            val customEnglishSpaceLabel = if (root.has("englishSpaceLabel")) {
                root.optString("englishSpaceLabel").take(48).takeIf { it.isNotEmpty() }
            } else null
            val showSpaceIcon = root.optBoolean("showSpaceIcon", true)
            val customDeleteLabel = if (root.has("deleteLabel")) {
                root.optString("deleteLabel").take(24).takeIf { it.isNotEmpty() }
            } else null
            val showDeleteIcon = root.optBoolean("showDeleteIcon", true)
            val customSymbolLabel = if (root.has("symbolLabel")) {
                root.optString("symbolLabel").takeCodePoints(12).takeIf { it.isNotEmpty() }
            } else null
            val customNumberLabel = if (root.has("numberLabel")) {
                root.optString("numberLabel").takeCodePoints(12).takeIf { it.isNotEmpty() }
            } else null
            val upCornerAlign = if (root.has("upCornerAlign")) {
                root.optString("upCornerAlign").takeIf { it in setOf("start", "center", "end") && it != "end" }
            } else null
            val downCornerAlign = if (root.has("downCornerAlign")) {
                root.optString("downCornerAlign").takeIf { it in setOf("start", "center", "end") && it != "start" }
            } else null
            fun decodeCornerVisibility(name: String): Map<String, Boolean> = buildMap {
                val obj = root.optJSONObject(name) ?: return@buildMap
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next().trim().lowercase()
                    if (key.isEmpty()) continue
                    val value = obj.opt(key)
                    if (value is Boolean) put(key, value)
                }
            }
            val upCornerVisibility = decodeCornerVisibility("upCornerVis")
            val downCornerVisibility = decodeCornerVisibility("downCornerVis")
            val row2LeftGapMode = if (root.has("row2LeftGap")) {
                root.optString("row2LeftGap").takeIf {
                    it == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR || it == KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW
                }
            } else null
            val row2RightGapMode = if (root.has("row2RightGap")) {
                root.optString("row2RightGap").takeIf {
                    it == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR || it == KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW
                }
            } else null
            val scopedRow2Gaps = buildMap {
                val obj = root.optJSONObject("scopedRow2Gaps") ?: return@buildMap
                val validValues = setOf(
                    KeyCustomStyleConfig.ROW2_GAP_KEEP,
                    KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
                    KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
                )
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val scopeKey = keys.next()
                    if (scopeKey != KeyCustomStyleConfig.SCOPE_FOURTEEN && scopeKey != KeyCustomStyleConfig.SCOPE_CUSTOM) continue
                    val item = obj.optJSONObject(scopeKey) ?: continue
                    val left = if (item.has("left")) item.optString("left").takeIf { it in validValues } else null
                    val right = if (item.has("right")) item.optString("right").takeIf { it in validValues } else null
                    val entry = Row2GapOverride(left = left, right = right)
                    if (!entry.isEmpty) put(scopeKey, entry)
                }
            }
            val stickers = buildList {
                val arr = root.optJSONArray("stickers")
                if (arr != null) {
                    for (i in 0 until arr.length().coerceAtMost(StudioStickerItem.MAX_COUNT)) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val img = obj.optString("img").trim().takeIf { it.isNotEmpty() } ?: continue
                        val id = obj.optString("id").trim().ifEmpty { "st_$i" }
                        val x = obj.optDouble("x", 0.84).toFloat().takeIf { it.isFinite() } ?: 0.84f
                        val y = obj.optDouble("y", 0.02).toFloat().takeIf { it.isFinite() } ?: 0.02f
                        val w = obj.optDouble("w", 0.24).toFloat().takeIf { it.isFinite() } ?: 0.24f
                        val rot = obj.optDouble("rot", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f
                        val alpha = obj.optDouble("a", 1.0).toFloat().takeIf { it.isFinite() } ?: 1f
                        add(
                            StudioStickerItem(
                                id = id,
                                imageFile = img,
                                xFraction = x,
                                yFraction = y,
                                widthFraction = w,
                                rotationDeg = rot,
                                alpha = alpha,
                                behindKeys = obj.optBoolean("behind", false),
                                allowTopOverhang = obj.optBoolean("overhang", true),
                                flipX = obj.optBoolean("flipX", false),
                                enabled = obj.optBoolean("en", true),
                            ).normalized()
                        )
                    }
                }
            }
            return KeyCustomStyleConfig(
                enabled = enabled,
                globalCornerRadiusDp = globalCorner,
                rowHeightWeights = rowHeights,
                geometry = geometry,
                lightSkins = decodeSkins(root.optJSONObject("lightSkins")),
                darkSkins = decodeSkins(root.optJSONObject("darkSkins")),
                lightPalette = decodePalette(root.optJSONObject("lightPalette")),
                darkPalette = decodePalette(root.optJSONObject("darkPalette")),
                typography = decodeTypography(root.optJSONObject("typography")),
                skinImages = decodeSkinImages(root.optJSONObject("skinImages")),
                stickers = stickers,
                transparentKeys = transparentKeys,
                keyShadowEnabled = keyShadowEnabled,
                shareLightDarkSkin = root.optBoolean("shareLD", false),
                sharedSkinBaseDark = root.optBoolean("shareLDDark", false),
                dockedPreedit = decodePreedit(root.optJSONObject("dockedPreedit")),
                floatingPreedit = decodePreedit(root.optJSONObject("floatingPreedit")),
                hiddenKeys = hiddenSet,
                customSpaceLabel = customSpaceLabel,
                customEnglishSpaceLabel = customEnglishSpaceLabel,
                showSpaceIcon = showSpaceIcon,
                customDeleteLabel = customDeleteLabel,
                showDeleteIcon = showDeleteIcon,
                customSymbolLabel = customSymbolLabel,
                customNumberLabel = customNumberLabel,
                upCornerAlign = upCornerAlign,
                downCornerAlign = downCornerAlign,
                upCornerVisibility = upCornerVisibility,
                downCornerVisibility = downCornerVisibility,
                row2LeftGapMode = row2LeftGapMode,
                row2RightGapMode = row2RightGapMode,
                scopedRow2Gaps = scopedRow2Gaps,
            )
    }

    /** 根据按键标签或语义推算稳定 keyId，避免改坏生产组件调用签名。 */
    fun inferStyleKeyId(
        explicitId: String? = null,
        letterGroup: String? = null,
        text: String? = null,
        contentDescription: String? = null,
    ): String? {
        if (!explicitId.isNullOrBlank()) return explicitId
        val candidate = (letterGroup ?: text)?.trim()?.lowercase()
        if (!candidate.isNullOrEmpty() && (
                (candidate.length == 1 && candidate[0] in '0'..'9') ||
                (candidate.length in 1..3 && candidate.all { it in 'a'..'z' || it == ';' })
            )
        ) {
            return candidate
        }
        val tag = (contentDescription ?: text)?.trim() ?: return null
        return when (tag) {
            "删除", "⌫", "delete" -> "delete"
            "回车", "发送", "搜索", "完成", "确定", "前往", "下一步", "下一个", "换行", "↵" -> "enter"
            "!@#", "符号", "Ctrl" -> "symbol"
            "123", "数字" -> "number"
            ",", "，" -> "comma"
            ".", "。" -> "period"
            "@" -> "at"
            "中", "英", "中/英", "中英", "EN", "CN", "语言", "语言切换", "切换语言", "🌐" -> "language"
            "空格", "English", "拼音" -> "space"
            "Shift", "大写", "⇧" -> "shift"
            "重输" -> "reset"
            "下一项" -> "0"
            "一" -> "stroke_h"
            "丨" -> "stroke_s"
            "丿" -> "stroke_p"
            "丶" -> "stroke_n"
            "乛" -> "stroke_z"
            "*" -> "stroke_star"
            "分词" -> "stroke_split"
            "返回", "ABC" -> "back"
            "全屏手写", "收起全屏手写" -> "expand"
            "锁定", "取消锁定" -> "lock"
            "更多" -> "more"
            else -> null
        }
    }
}

private fun String.takeCodePoints(maxCodePoints: Int): String {
    if (maxCodePoints <= 0 || isEmpty()) return ""
    val total = codePointCount(0, length)
    if (total <= maxCodePoints) return this
    return substring(0, offsetByCodePoints(0, maxCodePoints))
}

@Composable
fun rememberKeyCustomStyleConfig(): KeyCustomStyleConfig {
    val context = LocalContext.current
    var config by remember(context) { mutableStateOf(KeyCustomStyleStore.load(context)) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == KeyCustomStyleStore.PREF_KEY) {
                config = KeyCustomStyleStore.load(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return config
}
