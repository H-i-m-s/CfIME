package com.kingzcheung.xime.settings

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.BottomLiftAction
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LayoutPrefs
import com.kingzcheung.xime.ui.keyboard.normalizeBottomLiftSidePadding
import com.kingzcheung.xime.ui.theme.CustomImageTheme
import com.kingzcheung.xime.ui.theme.KeyShape
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.LiquidGlassStrength
import com.kingzcheung.xime.ui.theme.VisualStyle
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 皮肤包管理（摘自 Cj settings/StudioSkinPackageManager.kt，全文件）。
 *
 * 与 Cj 的差异（Cf 当前版本的取舍）：
 * - `appearance.json` 含 `emojiSizeScale`（Emoji 显示大小，缺省保留本机值）与可选深色独立背景图
 *   `customBgDarkFile` / `customBgDarkSeparate`（缺省 null 保留本机值；格式版本不变）；
 * - `preeditStyle`：Cj 取 `docked` / `bubble` / `line`，Cf 取 `bubble` / `line` / `block` / `strip`，导入导出按
 *   [StudioSkinPackageManager.importedPreeditStyle] / [StudioSkinPackageManager.exportedPreeditStyle] 互转；
 * - `visualStyle`：导出写 Cf 当前真实的样式名（ORIGINAL / NEON / GLASS / FACET，已废弃的 FROST 归 ORIGINAL）；
 *   Cj 只认 ORIGINAL / NEON，读到 FACET / GLASS 会走它自己的回退路径，同一台 Cf 设备导出再导入不丢样式；
 * - `bottomLiftSidePadding` / `bottomLiftCompactBottomRow` 与 `emojiSizeScale` 随 `appearance` 导出导入，旧包或 Cj 包缺字段时保留本机值。
 */
data class ExportedCustomLayout(
    val layout: CustomKeyboardLayout,
    val symbols: Map<String, String> = emptyMap(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("formatVersion", 3)
        put("name", layout.name)
        put("rows", layout.rows.joinToString("/") { it.joinToString(",") })
        put("redVowels", layout.redVowels)
        put("redMoved", layout.redMoved)
        // v3 旧包没有这两项：新增可选键，旧版与 Cj 忽略多余字段，导入再导出不丢模板与落点来源。
        put("source", layout.source)
        put("frame", layout.frame.storageId)
        if (layout.widths.isNotEmpty()) {
            put("widths", JSONObject().apply { layout.widths.forEach { (k, w) -> put(k, w.toDouble()) } })
        }
        if (symbols.isNotEmpty()) {
            put("symbols", JSONObject().apply { symbols.forEach { (k, v) -> put(k, v) } })
        }
    }

    companion object {
        fun fromJson(obj: JSONObject?): ExportedCustomLayout? {
            if (obj == null) return null
            val rawName = obj.optString("name").trim().take(32)
            if (rawName.isEmpty()) return null
            val rowsStr = obj.optString("rows").trim()
            if (rowsStr.isEmpty()) return null
            val rows = rowsStr.split('/').map { it.split(',') }
            val cells = rows.flatten()
            val widths = buildMap {
                val saved = obj.optJSONObject("widths")
                saved?.keys()?.forEach { key ->
                    val width = saved.optDouble(key).toFloat()
                    if (key in cells && width.isFinite() && width > 0f) {
                        put(key, width.coerceIn(CustomKeyboardLayout.MIN_WIDTH, CustomKeyboardLayout.MAX_WIDTH))
                    }
                }
            }
            val source = obj.optString("source", "").trim()
            // 旧包没有 frame：按行形状推断（四排蜂窝认得出，其余 standard），存规范标识而不是空串。
            val frameId = LetterFrameTemplate.fromStorageIdOrNull(obj.optString("frame", ""))?.storageId
                ?: CustomKeyboardLayout.defaultFrameIdForRows(rows)
            val layout = CustomKeyboardLayout(
                id = CustomKeyboardLayout.fresh().id,
                name = rawName,
                rows = rows,
                redVowels = obj.optBoolean("redVowels", false),
                redMoved = obj.optBoolean("redMoved", true),
                widths = widths,
                source = source,
                frameId = frameId,
            )
            if (!layout.valid()) return null
            val symbols = buildMap {
                val saved = obj.optJSONObject("symbols")
                saved?.keys()?.forEach { key ->
                    if (key.startsWith("up.") || key.startsWith("down.")) {
                        put(key, saved.optString(key, ""))
                    }
                }
            }
            return ExportedCustomLayout(layout = layout, symbols = symbols)
        }
    }
}

data class SkinExportOptions(
    val skinName: String = "我的自定义皮肤",
    val includeStyle: Boolean = true,
    val includeAppearance: Boolean = true,
    val includeGeometry: Boolean = true,
    val includeFonts: Boolean = true,
    /** 是否一并打包当前激活的自定义按键音效方案（含默认音与单键音效）。 */
    val includeKeySounds: Boolean = false,
    /** 要一并打包导出的自定义布局 ID 集合（为空则不打包自定义布局）。 */
    val customLayoutIds: Set<String> = emptySet(),
    /** 仅导出 custom:* 作用域下的几何（用于从布局页导出纯布局包时只带走自定义布局功能键尺寸）。 */
    val customGeometryOnly: Boolean = false,
) {
    val hasAnyContent: Boolean
        get() = includeStyle || includeAppearance || includeGeometry || includeFonts || includeKeySounds || customLayoutIds.isNotEmpty()
}

data class SkinExportStats(
    val imageCount: Int,
    val imageBytes: Long,
    val fontCount: Int,
    val fontBytes: Long,
    val layoutCount: Int = 0,
    val keySoundCount: Int = 0,
    val keySoundPackName: String? = null,
    val keySoundBytes: Long = 0L,
    val skippedGifBackground: Boolean = false,
    val skippedSlideCount: Int = 0,
) {
    val totalBytes: Long get() = imageBytes + fontBytes + keySoundBytes
    fun formattedFontSize(): String = formatBytes(fontBytes)
    fun formattedImageSize(): String = formatBytes(imageBytes)
    fun formattedKeySoundSize(): String = formatBytes(keySoundBytes)
    companion object {
        internal fun formatBytes(bytes: Long): String = when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}

data class SkinPackageAppearance(
    val themeId: String? = null,
    val visualStyle: String? = null,
    val keyShape: String? = null,
    val frostedEnabled: Boolean? = null,
    val frostedLightEnabled: Boolean? = null,
    val frostedDarkEnabled: Boolean? = null,
    val frostedLightBlur: Float? = null,
    val frostedLightBgOpacity: Float? = null,
    val frostedLightKeyOpacity: Float? = null,
    val frostedLightPanelCustom: Boolean? = null,
    val frostedDarkBlur: Float? = null,
    val frostedDarkBgOpacity: Float? = null,
    val frostedDarkKeyOpacity: Float? = null,
    val liquidGlass: Boolean? = null,
    val liquidGlassStrength: String? = null,
    val keyTextScale: Float? = null,
    val emojiSizeScale: Float? = null,
    val uppercaseKeyLabels: Boolean? = null,
    val chineseUppercaseKeyLabels: Boolean? = null,
    val preeditStyle: String? = null,
    val cornerHintOpacity: Float? = null,
    val bottomPosition: String? = null,
    val bottomAdjustmentDp: Int? = null,
    val bottomLiftActions: Boolean? = null,
    val bottomLiftLeftAction: String? = null,
    val bottomLiftRightAction: String? = null,
    val bottomLiftSidePadding: Int? = null,
    val bottomLiftCompactBottomRow: Boolean? = null,
    val bottomLiftCursor: Boolean? = null,
    val bottomLiftCursorLongPressSelect: Boolean? = null,
    val customBgLightFile: String? = null,
    val customBgDarkFile: String? = null,
    val customBgDarkSeparate: Boolean? = null,
    val customBgBaseThemeId: String? = null,
    val customBgPlacement: String? = null,
    val customBgVeilLight: Float? = null,
    val customBgVeilDark: Float? = null,
) {
    val hasBottomLiftSettings: Boolean
        get() = bottomPosition != null || bottomAdjustmentDp != null ||
            bottomLiftActions != null || bottomLiftLeftAction != null || bottomLiftRightAction != null ||
            bottomLiftSidePadding != null || bottomLiftCompactBottomRow != null ||
            bottomLiftCursor != null || bottomLiftCursorLongPressSelect != null

    /** 把包里的底部留白设置合并到当前偏好；包内没有的字段保留本机值。 */
    internal fun applyToLayout(current: LayoutPrefs): LayoutPrefs = current.copy(
        bottomLiftActions = bottomLiftActions ?: current.bottomLiftActions,
        bottomLiftLeftAction = bottomLiftLeftAction?.let {
            BottomLiftAction.fromId(it, current.bottomLiftLeftAction)
        } ?: current.bottomLiftLeftAction,
        bottomLiftRightAction = bottomLiftRightAction?.let {
            BottomLiftAction.fromId(it, current.bottomLiftRightAction)
        } ?: current.bottomLiftRightAction,
        bottomLiftSidePadding = bottomLiftSidePadding?.let(::normalizeBottomLiftSidePadding)
            ?: current.bottomLiftSidePadding,
        bottomLiftCompactBottomRow = bottomLiftCompactBottomRow ?: current.bottomLiftCompactBottomRow,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        themeId?.let { put("themeId", it) }
        visualStyle?.let { put("visualStyle", it) }
        keyShape?.let { put("keyShape", it) }
        frostedEnabled?.let { put("frostedEnabled", it) }
        frostedLightEnabled?.let { put("frostedLightEnabled", it) }
        frostedDarkEnabled?.let { put("frostedDarkEnabled", it) }
        frostedLightBlur?.let { put("frostedLightBlur", it.toDouble()) }
        frostedLightBgOpacity?.let { put("frostedLightBgOpacity", it.toDouble()) }
        frostedLightKeyOpacity?.let { put("frostedLightKeyOpacity", it.toDouble()) }
        frostedLightPanelCustom?.let { put("frostedLightPanelCustom", it) }
        frostedDarkBlur?.let { put("frostedDarkBlur", it.toDouble()) }
        frostedDarkBgOpacity?.let { put("frostedDarkBgOpacity", it.toDouble()) }
        frostedDarkKeyOpacity?.let { put("frostedDarkKeyOpacity", it.toDouble()) }
        liquidGlass?.let { put("liquidGlass", it) }
        liquidGlassStrength?.let { put("liquidGlassStrength", it) }
        keyTextScale?.let { put("keyTextScale", it.toDouble()) }
        emojiSizeScale?.let { put("emojiSizeScale", it.toDouble()) }
        uppercaseKeyLabels?.let { put("uppercaseKeyLabels", it) }
        chineseUppercaseKeyLabels?.let { put("chineseUppercaseKeyLabels", it) }
        preeditStyle?.let { put("preeditStyle", it) }
        cornerHintOpacity?.let { put("cornerHintOpacity", it.toDouble()) }
        bottomPosition?.let { put("bottomPosition", it) }
        bottomAdjustmentDp?.let { put("bottomAdjustmentDp", it) }
        bottomLiftActions?.let { put("bottomLiftActions", it) }
        bottomLiftLeftAction?.let { put("bottomLiftLeftAction", it) }
        bottomLiftRightAction?.let { put("bottomLiftRightAction", it) }
        bottomLiftSidePadding?.let { put("bottomLiftSidePadding", it) }
        bottomLiftCompactBottomRow?.let { put("bottomLiftCompactBottomRow", it) }
        bottomLiftCursor?.let { put("bottomLiftCursor", it) }
        bottomLiftCursorLongPressSelect?.let { put("bottomLiftCursorLongPressSelect", it) }
        customBgLightFile?.let { put("customBgLightFile", it) }
        customBgDarkFile?.let { put("customBgDarkFile", it) }
        customBgDarkSeparate?.let { put("customBgDarkSeparate", it) }
        customBgBaseThemeId?.let { put("customBgBaseThemeId", it) }
        customBgPlacement?.let { put("customBgPlacement", it) }
        customBgVeilLight?.let { put("customBgVeilLight", it.toDouble()) }
        customBgVeilDark?.let { put("customBgVeilDark", it.toDouble()) }
    }

    companion object {
        fun fromJson(obj: JSONObject?): SkinPackageAppearance? {
            if (obj == null) return null
            fun optStr(k: String) = if (obj.has(k)) obj.optString(k).trim().takeIf { it.isNotEmpty() } else null
            fun optBool(k: String) = if (obj.has(k)) obj.optBoolean(k) else null
            fun optFloat(k: String) = if (obj.has(k)) obj.optDouble(k).toFloat().takeIf { it.isFinite() } else null
            fun optInt(k: String) = if (obj.has(k)) obj.optInt(k) else null
            return SkinPackageAppearance(
                themeId = optStr("themeId"),
                visualStyle = optStr("visualStyle"),
                keyShape = optStr("keyShape"),
                frostedEnabled = optBool("frostedEnabled"),
                frostedLightEnabled = optBool("frostedLightEnabled"),
                frostedDarkEnabled = optBool("frostedDarkEnabled"),
                frostedLightBlur = optFloat("frostedLightBlur"),
                frostedLightBgOpacity = optFloat("frostedLightBgOpacity"),
                frostedLightKeyOpacity = optFloat("frostedLightKeyOpacity"),
                frostedLightPanelCustom = optBool("frostedLightPanelCustom"),
                frostedDarkBlur = optFloat("frostedDarkBlur"),
                frostedDarkBgOpacity = optFloat("frostedDarkBgOpacity"),
                frostedDarkKeyOpacity = optFloat("frostedDarkKeyOpacity"),
                liquidGlass = optBool("liquidGlass"),
                liquidGlassStrength = optStr("liquidGlassStrength"),
                keyTextScale = optFloat("keyTextScale"),
                emojiSizeScale = optFloat("emojiSizeScale"),
                uppercaseKeyLabels = optBool("uppercaseKeyLabels"),
                chineseUppercaseKeyLabels = optBool("chineseUppercaseKeyLabels"),
                preeditStyle = optStr("preeditStyle"),
                cornerHintOpacity = optFloat("cornerHintOpacity"),
                bottomPosition = optStr("bottomPosition"),
                bottomAdjustmentDp = optInt("bottomAdjustmentDp"),
                bottomLiftActions = optBool("bottomLiftActions"),
                bottomLiftLeftAction = optStr("bottomLiftLeftAction"),
                bottomLiftRightAction = optStr("bottomLiftRightAction"),
                bottomLiftSidePadding = optInt("bottomLiftSidePadding"),
                bottomLiftCompactBottomRow = optBool("bottomLiftCompactBottomRow"),
                bottomLiftCursor = optBool("bottomLiftCursor"),
                bottomLiftCursorLongPressSelect = optBool("bottomLiftCursorLongPressSelect"),
                customBgLightFile = optStr("customBgLightFile"),
                customBgDarkFile = optStr("customBgDarkFile"),
                customBgDarkSeparate = optBool("customBgDarkSeparate"),
                customBgBaseThemeId = optStr("customBgBaseThemeId"),
                customBgPlacement = optStr("customBgPlacement"),
                customBgVeilLight = optFloat("customBgVeilLight"),
                customBgVeilDark = optFloat("customBgVeilDark"),
            )
        }

        fun captureCurrent(
            context: Context,
            requireCompleteCustomBg: Boolean = false,
        ): SkinPackageAppearance {
            val profiles = FrostedGlassPreferences.readProfiles(context)
            val input = KeyboardInputPreferences.read(context)
            val currentThemeId = SettingsPreferences.getKeyboardTheme(context)
            val isCustomBgActive = currentThemeId == CustomImageTheme.ID
            val mainSrc = if (isCustomBgActive) CustomImageTheme.imageSource(context) else null
            val rawMainBgFile = mainSrc?.let { CustomImageTheme.resolveFile(context, it) }
            val mainBgFile = rawMainBgFile
                ?.takeIf {
                    it.length() <= StudioSkinPackageManager.MAX_PACKAGE_ANIMATED_BG_BYTES ||
                        !StudioSkinPackageManager.isAnimatedImageFile(it)
                }
            if (requireCompleteCustomBg && isCustomBgActive && rawMainBgFile != null && mainBgFile == null) {
                throw IllegalArgumentException("当前动态背景超过皮肤包 16 MB 上限，无法完整备份，已中止操作")
            }
            val darkRequested = isCustomBgActive && mainBgFile != null && CustomImageTheme.isDarkSeparateEnabled(context)
            val darkSrc = if (darkRequested) CustomImageTheme.darkImageSource(context) else null
            val rawDarkBgFile = darkSrc?.let { CustomImageTheme.resolveFile(context, it) }
            val darkBgFile = rawDarkBgFile
                ?.takeIf {
                    it.length() <= StudioSkinPackageManager.MAX_PACKAGE_ANIMATED_BG_BYTES ||
                        !StudioSkinPackageManager.isAnimatedImageFile(it)
                }
            if (requireCompleteCustomBg && darkRequested && rawDarkBgFile != null && darkBgFile == null) {
                throw IllegalArgumentException("当前深色动态背景超过皮肤包 16 MB 上限，无法完整备份，已中止操作")
            }
            val effectiveThemeId = if (isCustomBgActive && mainBgFile == null) {
                CustomImageTheme.baseFor(context, currentThemeId)
            } else currentThemeId
            return SkinPackageAppearance(
                themeId = effectiveThemeId,
                visualStyle = StudioSkinPackageManager.exportedVisualStyleName(SettingsPreferences.getVisualStyle(context)),
                keyShape = SettingsPreferences.getKeyShape(context).name,
                frostedEnabled = profiles.light.enabled || profiles.dark.enabled,
                frostedLightEnabled = profiles.light.enabled,
                frostedDarkEnabled = profiles.dark.enabled,
                frostedLightBlur = profiles.light.blurRadiusDp,
                frostedLightBgOpacity = profiles.light.backgroundOpacity,
                frostedLightKeyOpacity = profiles.light.keyOpacity,
                frostedLightPanelCustom = profiles.light.lightPanelCustom,
                frostedDarkBlur = profiles.dark.blurRadiusDp,
                frostedDarkBgOpacity = profiles.dark.backgroundOpacity,
                frostedDarkKeyOpacity = profiles.dark.keyOpacity,
                liquidGlass = SettingsPreferences.glassLiquid(context),
                liquidGlassStrength = SettingsPreferences.glassLiquidStrength(context),
                keyTextScale = input.keyTextScale,
                emojiSizeScale = input.emojiSizeScale,
                uppercaseKeyLabels = input.uppercaseKeyLabels,
                chineseUppercaseKeyLabels = input.chineseUppercaseKeyLabels,
                preeditStyle = StudioSkinPackageManager.exportedPreeditStyle(SettingsPreferences.preeditStyle(context)),
                cornerHintOpacity = input.cornerHintOpacity,
                bottomPosition = SettingsPreferences.keyboardBottomPosition(context).name,
                bottomAdjustmentDp = SettingsPreferences.getKeyboardBottomAdjustmentDp(context),
                bottomLiftActions = input.bottomLiftActions,
                bottomLiftLeftAction = input.bottomLiftLeftAction.id,
                bottomLiftRightAction = input.bottomLiftRightAction.id,
                bottomLiftSidePadding = input.bottomLiftSidePadding,
                bottomLiftCompactBottomRow = input.bottomLiftCompactBottomRow,
                bottomLiftCursor = input.bottomLiftCursor,
                bottomLiftCursorLongPressSelect = input.bottomLiftCursorLongPressSelect,
                customBgLightFile = mainBgFile?.name,
                customBgDarkFile = darkBgFile?.name,
                customBgDarkSeparate = if (darkRequested && darkBgFile != null) true else null,
                customBgBaseThemeId = if (mainBgFile != null) CustomImageTheme.baseFor(context, currentThemeId) else null,
                customBgPlacement = if (mainBgFile != null) CustomImageTheme.placement(context).encode() else null,
                customBgVeilLight = if (mainBgFile != null) CustomImageTheme.veil(context, false) else null,
                customBgVeilDark = if (mainBgFile != null) CustomImageTheme.veil(context, true) else null,
            )
        }
    }
}

data class VoicePadSkinPackage(
    val barCardSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    val barDeleteSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    val barMicSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    val barSendSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    val barCornerRadiusDp: Float? = null,
    val barKeyCornerRadiusDp: Float? = null,
    val orbSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    val orbHideOutline: Boolean? = null,
) {
    val isEmpty: Boolean
        get() = barCardSkin.isEmpty && barDeleteSkin.isEmpty && barMicSkin.isEmpty && barSendSkin.isEmpty &&
            barCornerRadiusDp == null && barKeyCornerRadiusDp == null && orbSkin.isEmpty && orbHideOutline == null

    fun referencedImageNames(): Set<String> = linkedSetOf<String>().apply {
        listOf(barCardSkin, barDeleteSkin, barMicSkin, barSendSkin, orbSkin).forEach { slot ->
            slot.imageFile?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }
    }

    fun remapImages(map: (String) -> String?): VoicePadSkinPackage {
        fun VoicePadSlotSkin.remapped(): VoicePadSlotSkin {
            val mapped = imageFile?.trim()?.takeIf { it.isNotEmpty() }?.let(map)
            return copy(imageFile = mapped, imageCrop = if (mapped != null) imageCrop else null)
        }
        return copy(
            barCardSkin = barCardSkin.remapped(),
            barDeleteSkin = barDeleteSkin.remapped(),
            barMicSkin = barMicSkin.remapped(),
            barSendSkin = barSendSkin.remapped(),
            orbSkin = orbSkin.remapped(),
        )
    }

    fun applyTo(base: FloatingVoicePadConfig): FloatingVoicePadConfig = base.copy(
        barCardSkin = barCardSkin,
        barDeleteSkin = barDeleteSkin,
        barMicSkin = barMicSkin,
        barSendSkin = barSendSkin,
        barCornerRadiusDp = barCornerRadiusDp,
        barKeyCornerRadiusDp = barKeyCornerRadiusDp,
        orbSkinBgArgb = orbSkin.bgArgb,
        orbSkinFgArgb = orbSkin.fgArgb,
        orbSkinImageFile = orbSkin.imageFile,
        orbSkinImageCrop = orbSkin.imageCrop,
        orbSkinImageAlpha = orbSkin.imageAlpha,
        orbHideOutline = orbHideOutline ?: base.orbHideOutline,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        fun slotToJson(slot: VoicePadSlotSkin): JSONObject? {
            if (slot.isEmpty) return null
            return JSONObject().apply {
                slot.bgArgb?.let { put("bgArgb", it) }
                slot.fgArgb?.let { put("fgArgb", it) }
                slot.imageFile?.takeIf { it.isNotBlank() }?.let { file ->
                    put("imageFile", file)
                    slot.imageCrop?.normalized()?.let { c ->
                        put("imageCrop", "${c.scale},${c.panX},${c.panY}")
                    }
                    put("imageAlpha", slot.imageAlpha.coerceIn(0.1f, 1f).toDouble())
                }
            }
        }
        slotToJson(barCardSkin)?.let { put("barCardSkin", it) }
        slotToJson(barDeleteSkin)?.let { put("barDeleteSkin", it) }
        slotToJson(barMicSkin)?.let { put("barMicSkin", it) }
        slotToJson(barSendSkin)?.let { put("barSendSkin", it) }
        barCornerRadiusDp?.let { put("barCornerRadiusDp", it.toDouble()) }
        barKeyCornerRadiusDp?.let { put("barKeyCornerRadiusDp", it.toDouble()) }
        slotToJson(orbSkin)?.let { put("orbSkin", it) }
        orbHideOutline?.let { put("orbHideOutline", it) }
    }

    companion object {
        private fun parseCrop(raw: String?): StudioImageCropTransform? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(',')
            if (parts.size != 3) return null
            val s = parts[0].toFloatOrNull() ?: return null
            val x = parts[1].toFloatOrNull() ?: return null
            val y = parts[2].toFloatOrNull() ?: return null
            return StudioImageCropTransform(s, x, y).normalized()
        }

        private fun slotFromJson(obj: JSONObject?): VoicePadSlotSkin {
            if (obj == null) return VoicePadSlotSkin()
            val bgArgb = if (obj.has("bgArgb") && !obj.isNull("bgArgb")) obj.optInt("bgArgb") else null
            val fgArgb = if (obj.has("fgArgb") && !obj.isNull("fgArgb")) obj.optInt("fgArgb") else null
            val imageFile = if (obj.has("imageFile") && !obj.isNull("imageFile")) {
                obj.optString("imageFile").trim().takeIf { it.isNotEmpty() }
            } else null
            val cropRaw = if (imageFile != null && obj.has("imageCrop") && !obj.isNull("imageCrop")) {
                obj.optString("imageCrop")
            } else null
            val crop = parseCrop(cropRaw)
            val alpha = if (obj.has("imageAlpha")) obj.optDouble("imageAlpha", 1.0).toFloat() else 1f
            return VoicePadSlotSkin(
                bgArgb = bgArgb,
                fgArgb = fgArgb,
                imageFile = imageFile,
                imageCrop = crop,
                imageAlpha = if (alpha.isFinite()) alpha.coerceIn(0.1f, 1f) else 1f,
            )
        }

        fun fromJson(obj: JSONObject?): VoicePadSkinPackage? {
            if (obj == null) return null
            val barCorner = if (obj.has("barCornerRadiusDp") && !obj.isNull("barCornerRadiusDp")) {
                obj.optDouble("barCornerRadiusDp").toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 28f)
            } else null
            val barKeyCorner = if (obj.has("barKeyCornerRadiusDp") && !obj.isNull("barKeyCornerRadiusDp")) {
                obj.optDouble("barKeyCornerRadiusDp").toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 24f)
            } else null
            val orbHideOutline = if (obj.has("orbHideOutline") && !obj.isNull("orbHideOutline")) {
                obj.optBoolean("orbHideOutline")
            } else null
            val pkg = VoicePadSkinPackage(
                barCardSkin = slotFromJson(obj.optJSONObject("barCardSkin")),
                barDeleteSkin = slotFromJson(obj.optJSONObject("barDeleteSkin")),
                barMicSkin = slotFromJson(obj.optJSONObject("barMicSkin")),
                barSendSkin = slotFromJson(obj.optJSONObject("barSendSkin")),
                barCornerRadiusDp = barCorner,
                barKeyCornerRadiusDp = barKeyCorner,
                orbSkin = slotFromJson(obj.optJSONObject("orbSkin")),
                orbHideOutline = orbHideOutline,
            )
            return pkg.takeUnless { it.isEmpty }
        }

        fun captureCurrent(context: Context): VoicePadSkinPackage {
            val cfg = FloatingVoicePadPreferences.read(context)
            val hasAny = cfg.hasCustomBarSkin || cfg.hasCustomOrbSkin || cfg.orbHideOutline
            if (!hasAny) return VoicePadSkinPackage()
            return VoicePadSkinPackage(
                barCardSkin = cfg.barCardSkin,
                barDeleteSkin = cfg.barDeleteSkin,
                barMicSkin = cfg.barMicSkin,
                barSendSkin = cfg.barSendSkin,
                barCornerRadiusDp = cfg.barCornerRadiusDp,
                barKeyCornerRadiusDp = cfg.barKeyCornerRadiusDp,
                orbSkin = VoicePadSlotSkin(
                    bgArgb = cfg.orbSkinBgArgb,
                    fgArgb = cfg.orbSkinFgArgb,
                    imageFile = cfg.orbSkinImageFile,
                    imageCrop = cfg.orbSkinImageCrop,
                    imageAlpha = cfg.orbSkinImageAlpha,
                ),
                orbHideOutline = cfg.orbHideOutline,
            )
        }
    }
}

data class SkinImportPreview(
    val stagingDir: File,
    val skinName: String,
    val formatVersion: Int,
    val createdAtMs: Long,
    val style: KeyCustomStyleConfig,
    val appearance: SkinPackageAppearance?,
    val imageFiles: List<String>,
    val fontFiles: List<String>,
    val customLayouts: List<ExportedCustomLayout> = emptyList(),
    val voicePadSkin: VoicePadSkinPackage? = null,
    val keySoundPackFile: File? = null,
    val keySoundPackName: String? = null,
    val manifestHasStyle: Boolean? = null,
    val manifestHasVoicePadSkin: Boolean? = null,
    /** 导入成功后保存为本地皮肤槽位时的默认名称（取压缩包文件名去 .zip，缺省回退包内名称）；非外部导入的预览为 null。 */
    val defaultSlotName: String? = null,
) {
    val hasGeometry: Boolean
        get() = style.globalCornerRadiusDp != null || style.rowHeightWeights.isNotEmpty() || style.geometry.isNotEmpty() ||
            style.row2LeftGapMode != null || style.row2RightGapMode != null ||
            style.scopedRow2Gaps.isNotEmpty() ||
            style.upCornerAlign != null || style.downCornerAlign != null ||
            style.upCornerVisibility.isNotEmpty() || style.downCornerVisibility.isNotEmpty()
    val hasVoicePadSkin: Boolean
        get() = voicePadSkin != null && !voicePadSkin.isEmpty
    val hasKeySounds: Boolean
        get() = keySoundPackFile != null
    val hasPaletteOrSkins: Boolean
        get() = !style.lightPalette.isEmpty || !style.darkPalette.isEmpty ||
            style.lightSkins.isNotEmpty() || style.darkSkins.isNotEmpty() ||
            !style.skinImages.isEmpty || style.stickers.isNotEmpty() || style.transparentKeys ||
            style.keyShadowEnabled != null ||
            style.shareLightDarkSkin ||
            !style.dockedPreedit.isEmpty || !style.floatingPreedit.isEmpty ||
            !style.customSpaceLabel.isNullOrEmpty() || !style.customEnglishSpaceLabel.isNullOrEmpty() || !style.showSpaceIcon ||
            !style.customDeleteLabel.isNullOrEmpty() || !style.showDeleteIcon ||
            !style.customSymbolLabel.isNullOrEmpty() || !style.customNumberLabel.isNullOrEmpty() ||
            hasVoicePadSkin
    val hasTypography: Boolean
        get() = !style.typography.isEmpty
    val hasStyle: Boolean
        get() = manifestHasStyle ?: (hasPaletteOrSkins || imageFiles.isNotEmpty())
    val hasCustomLayouts: Boolean
        get() = customLayouts.isNotEmpty()
}

data class SkinImportOptions(
    val applyStyle: Boolean = true,
    val applyAppearance: Boolean = true,
    val applyBottomLift: Boolean = false,
    val applyGeometry: Boolean = true,
    val applyFonts: Boolean = true,
    val applyKeySounds: Boolean = true,
    val applyCustomLayouts: Boolean = true,
    /** 为 true 时保留本机空格/删除文字习惯（导入他人皮肤包）；为 false 时完整还原槽位自身设定。 */
    val preserveLocalKeyHabits: Boolean = true,
    /** 为 null 时导入包内全部自定义布局；非空时按索引勾选子集。 */
    val selectedLayoutIndices: Set<Int>? = null,
    /** 为 true 且本次导入会修改当前外观/样式/几何/字体时，先将当前皮肤备份到本地保存位。 */
    val backupCurrentBeforeApply: Boolean = false,
    /** 为 true 且本次导入持久化成功后，把导入后的当前皮肤保存为本地皮肤槽位，同名槽位覆盖更新。 */
    val saveImportedToSlot: Boolean = false,
)

data class SkinApplyResult(
    val config: KeyCustomStyleConfig,
    val importedLayoutNames: List<String> = emptyList(),
    val backupSlotName: String? = null,
    /** 本次导入后保存到的本地皮肤槽位名；未开启保存时为 null。 */
    val savedSlotName: String? = null,
)

/** 应用内本地保存的皮肤槽位元数据（对应 files/studio_saved_skins/slot_<id>.zip）。 */
data class SavedSkinSlot(
    val id: String,
    val name: String,
    val updatedAtMs: Long,
    val sizeBytes: Long,
    val imageCount: Int = 0,
    val fontCount: Int = 0,
    val themeId: String? = null,
    val lightBgArgb: Int? = null,
    val lightKeyBgArgb: Int? = null,
    val lightAccentArgb: Int? = null,
    val darkBgArgb: Int? = null,
    val darkKeyBgArgb: Int? = null,
    val darkAccentArgb: Int? = null,
) {
    fun toMetaJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("updatedAtMs", updatedAtMs)
        put("sizeBytes", sizeBytes)
        put("imageCount", imageCount)
        put("fontCount", fontCount)
        themeId?.let { put("themeId", it) }
        lightBgArgb?.let { put("lightBgArgb", it) }
        lightKeyBgArgb?.let { put("lightKeyBgArgb", it) }
        lightAccentArgb?.let { put("lightAccentArgb", it) }
        darkBgArgb?.let { put("darkBgArgb", it) }
        darkKeyBgArgb?.let { put("darkKeyBgArgb", it) }
        darkAccentArgb?.let { put("darkAccentArgb", it) }
    }

    companion object {
        fun fromMetaJson(obj: JSONObject?): SavedSkinSlot? {
            if (obj == null) return null
            val id = obj.optString("id").trim().takeIf { it.isNotEmpty() } ?: return null
            val name = obj.optString("name").trim().ifEmpty { "未命名皮肤" }
            fun optIntOrNull(k: String) = if (obj.has(k) && !obj.isNull(k)) obj.optInt(k) else null
            return SavedSkinSlot(
                id = id,
                name = name,
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                imageCount = obj.optInt("imageCount", 0),
                fontCount = obj.optInt("fontCount", 0),
                themeId = if (obj.has("themeId") && !obj.isNull("themeId")) obj.optString("themeId").takeIf { it.isNotBlank() } else null,
                lightBgArgb = optIntOrNull("lightBgArgb"),
                lightKeyBgArgb = optIntOrNull("lightKeyBgArgb"),
                lightAccentArgb = optIntOrNull("lightAccentArgb"),
                darkBgArgb = optIntOrNull("darkBgArgb"),
                darkKeyBgArgb = optIntOrNull("darkKeyBgArgb"),
                darkAccentArgb = optIntOrNull("darkAccentArgb"),
            )
        }
    }
}

/**
 * 视觉工坊自定义皮肤包 (.zip) 导出与导入管理器。
 *
 * 包内结构：
 * - `manifest.json`：版本、名称、创建时间与清单元数据
 * - `style.json`：`KeyCustomStyleStore.encode` 序列化结果（仅保留导出勾选项）
 * - `appearance.json`：可选的配套基础主题、按键形状、玻璃效果与字号/大小写设置
 * - `custom_layouts.json`：可选的自定义布局列表（formatVersion 3）
 * - `skins/<file>`：仅打包实际被引用的按键/背景贴图
 * - `fonts/<file>`：可选打包实际被引用的自定义字体
 * - `voice_pad_skin.json`：可选打包悬浮语音条 / 单钮球独立皮肤（与 Cj 包格式一致）
 * - `key_sound_pack.zip`：可选打包当前激活的自定义按键音效方案
 */
object StudioSkinPackageManager {
    const val FORMAT_VERSION = 1
    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_STYLE = "style.json"
    private const val ENTRY_APPEARANCE = "appearance.json"
    private const val ENTRY_CUSTOM_LAYOUTS = "custom_layouts.json"
    private const val ENTRY_VOICE_PAD_SKIN = "voice_pad_skin.json"
    private const val ENTRY_KEY_SOUND_PACK = "key_sound_pack.zip"
    private const val DIR_SKINS = "skins/"
    private const val DIR_FONTS = "fonts/"

    private const val MAX_ENTRIES = 120
    private const val MAX_JSON_BYTES = 2L * 1024L * 1024L
    private const val MAX_SINGLE_IMAGE_BYTES = 16L * 1024L * 1024L
    internal const val MAX_PACKAGE_ANIMATED_BG_BYTES = MAX_SINGLE_IMAGE_BYTES
    private const val MAX_TOTAL_IMAGE_BYTES = 48L * 1024L * 1024L
    private const val MAX_SINGLE_FONT_BYTES = 64L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 112L * 1024L * 1024L

    /** 导出文件名前缀；分享缓存目录里的旧文件按它清理。 */
    private const val EXPORT_FILE_PREFIX = "cfime-skin-"

    /** 图片背景图（GIF 或动态 WebP）是否带动画帧：超过单张上限的动图背景不进分享包。 */
    internal fun isAnimatedImageFile(file: File): Boolean =
        file.extension.equals("gif", ignoreCase = true) || StudioSkinImageManager.detectAnimatedFile(file) != null

    /**
     * 导出的视觉样式名：原样保留 Cf 当前的样式（ORIGINAL / NEON / GLASS / FACET），已不提供给用户选择的 FROST 写成 ORIGINAL。
     * Cj 只认 ORIGINAL / NEON，多的值它会自己跳过或回退，不在这里降级——同一台 Cf 设备导出再导入才不会丢掉「柔光折面」。
     * 入参通常是 [SettingsPreferences.getVisualStyle] 的返回值（已经过 forKeyboard，GLASS 会被它归为 ORIGINAL）。
     */
    internal fun exportedVisualStyleName(style: VisualStyle): String =
        if (style == VisualStyle.FROST) VisualStyle.ORIGINAL.name else style.name

    /**
     * 编码区样式映射（appearance.json 的 preeditStyle）。
     * - Cj：docked（贴边一体）/ bubble（气泡）/ line（候选栏内小行）
     * - Cf：bubble / line / block（贴边方块）/ strip（顶上一行）
     * 依据第 5 单 resolvePreeditPreviewStyle 的对应：bubble↔bubble、line↔line、block / strip↔docked。
     * 导入 docked 选 block：Cj 的 docked 紧贴候选栏上沿、宽度随编码长度伸缩，Cf 里最接近的是同样贴边、宽度随字走的方块；
     * strip 会整行加高键盘，改变键盘高度。导出时 Cf 的 block 与 strip 都写回 docked。
     */
    internal fun importedPreeditStyle(raw: String?): String? = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        "docked" -> SettingsPreferences.PREEDIT_STYLE_BLOCK
        SettingsPreferences.PREEDIT_STYLE_BUBBLE -> SettingsPreferences.PREEDIT_STYLE_BUBBLE
        SettingsPreferences.PREEDIT_STYLE_LINE -> SettingsPreferences.PREEDIT_STYLE_LINE
        SettingsPreferences.PREEDIT_STYLE_BLOCK -> SettingsPreferences.PREEDIT_STYLE_BLOCK
        SettingsPreferences.PREEDIT_STYLE_STRIP -> SettingsPreferences.PREEDIT_STYLE_STRIP
        else -> null
    }

    internal fun exportedPreeditStyle(cfStyle: String): String = when (cfStyle) {
        SettingsPreferences.PREEDIT_STYLE_LINE -> "line"
        SettingsPreferences.PREEDIT_STYLE_BLOCK, SettingsPreferences.PREEDIT_STYLE_STRIP -> "docked"
        else -> "bubble"
    }

    fun suggestedFileName(skinName: String): String {
        val safe = skinName.trim()
            .replace(Regex("[^\\p{L}\\p{N}_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .ifEmpty { "custom" }
            .take(28)
        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        return "$EXPORT_FILE_PREFIX$safe-$stamp.zip"
    }

    /** 统计当前皮肤实际引用的贴图与字体体积，供导出弹窗显示（含统一背景图的动图/轮播按需提示信息）。 */
    fun computeExportStats(context: Context, style: KeyCustomStyleConfig): SkinExportStats {
        val voicePadImages = VoicePadSkinPackage.captureCurrent(context).referencedImageNames()
        val imgs = (referencedSkinImageNames(style) + voicePadImages)
            .mapNotNull { StudioSkinImageManager.resolveFile(context, it) }
            .toMutableList()
        val isCustomBg = SettingsPreferences.getKeyboardTheme(context) == CustomImageTheme.ID
        var skippedGif = false
        var skippedSlides = 0
        if (isCustomBg) {
            val mainSrc = CustomImageTheme.imageSource(context)
            val mainFile = CustomImageTheme.resolveFile(context, mainSrc)
            if (mainFile != null) {
                if (isAnimatedImageFile(mainFile) && mainFile.length() > MAX_PACKAGE_ANIMATED_BG_BYTES) {
                    skippedGif = true
                } else {
                    imgs.add(mainFile)
                }
            }
            if (CustomImageTheme.isDarkSeparateEnabled(context)) {
                val darkSrc = CustomImageTheme.darkImageSource(context)
                val darkFile = CustomImageTheme.resolveFile(context, darkSrc)
                if (darkFile != null) {
                    if (isAnimatedImageFile(darkFile) && darkFile.length() > MAX_PACKAGE_ANIMATED_BG_BYTES) {
                        skippedGif = true
                    } else {
                        imgs.add(darkFile)
                    }
                }
            }
            skippedSlides = CustomImageTheme.slides(context, BackgroundMotionPreferences.read(context).slides).size
        }
        val fonts = referencedFontNames(style).mapNotNull { StudioFontManager.resolveFile(context, it) }
        val activeSoundPack = runCatching { CustomKeySoundManager.activePack(context) }.getOrNull()
            ?.takeIf { it.totalConfiguredCount > 0 }
        val soundBytes = if (activeSoundPack != null) {
            runCatching { CustomKeySoundManager.exportPackZipBytes(context, activeSoundPack.id).size.toLong() }
                .getOrDefault(0L)
        } else 0L
        return SkinExportStats(
            imageCount = imgs.size,
            imageBytes = imgs.sumOf { it.length() },
            fontCount = fonts.size,
            fontBytes = fonts.sumOf { it.length() },
            keySoundCount = if (soundBytes > 0L) (activeSoundPack?.totalConfiguredCount ?: 0) else 0,
            keySoundPackName = if (soundBytes > 0L) activeSoundPack?.name else null,
            keySoundBytes = soundBytes,
            skippedGifBackground = skippedGif,
            skippedSlideCount = skippedSlides,
        )
    }

    private fun resolveExportImageFile(context: Context, name: String): File? =
        StudioSkinImageManager.resolveFile(context, name)
            ?: CustomImageTheme.resolveFile(context, name)

    fun exportToUri(
        context: Context,
        uri: Uri,
        style: KeyCustomStyleConfig,
        options: SkinExportOptions,
    ): Result<SkinExportStats> = runCatching {
        require(options.hasAnyContent) { "请至少勾选一项要导出的内容" }
        val appearance = if (options.includeAppearance) SkinPackageAppearance.captureCurrent(context) else null
        val voicePadSkin = if (options.includeStyle) VoicePadSkinPackage.captureCurrent(context).takeUnless { it.isEmpty } else null
        val exportedLayouts = captureSelectedCustomLayouts(context, options.customLayoutIds)
        val exportedKeySound = captureActiveKeySoundPack(context, options.includeKeySounds)
        val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入目标文件")
        out.use { stream ->
            writePackageZip(
                output = stream,
                style = style,
                appearance = appearance,
                options = options,
                resolveSkinFile = { resolveExportImageFile(context, it) },
                resolveFontFile = { StudioFontManager.resolveFile(context, it) },
                customLayouts = exportedLayouts,
                voicePadSkin = voicePadSkin,
                keySoundPackName = exportedKeySound?.first,
                keySoundPackBytes = exportedKeySound?.second,
            )
        }
    }

    /** 导出到缓存目录并返回 FileProvider Uri，供系统一键分享到微信/QQ。 */
    fun exportForShare(
        context: Context,
        style: KeyCustomStyleConfig,
        options: SkinExportOptions,
    ): Result<Pair<Uri, SkinExportStats>> = runCatching {
        require(options.hasAnyContent) { "请至少勾选一项要导出的内容" }
        val shareDir = File(context.cacheDir, "stats_share").apply { mkdirs() }
        // 清理之前的临时皮肤包，避免缓存堆积
        clearSharedPackages(shareDir)
        val file = File(shareDir, suggestedFileName(options.skinName))
        val appearance = if (options.includeAppearance) SkinPackageAppearance.captureCurrent(context) else null
        val voicePadSkin = if (options.includeStyle) VoicePadSkinPackage.captureCurrent(context).takeUnless { it.isEmpty } else null
        val exportedLayouts = captureSelectedCustomLayouts(context, options.customLayoutIds)
        val exportedKeySound = captureActiveKeySoundPack(context, options.includeKeySounds)
        val stats = file.outputStream().use { stream ->
            writePackageZip(
                output = stream,
                style = style,
                appearance = appearance,
                options = options,
                resolveSkinFile = { resolveExportImageFile(context, it) },
                resolveFontFile = { StudioFontManager.resolveFile(context, it) },
                customLayouts = exportedLayouts,
                voicePadSkin = voicePadSkin,
                keySoundPackName = exportedKeySound?.first,
                keySoundPackBytes = exportedKeySound?.second,
            )
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        uri to stats
    }

    /** 当前激活且已配置内容的音效方案打成 `key_sound_pack.zip` 字节；未勾选或没内容时返回 null。 */
    private fun captureActiveKeySoundPack(context: Context, includeKeySounds: Boolean): Pair<String, ByteArray>? {
        if (!includeKeySounds) return null
        val pack = runCatching { CustomKeySoundManager.activePack(context) }.getOrNull()
            ?.takeIf { it.totalConfiguredCount > 0 } ?: return null
        val bytes = runCatching { CustomKeySoundManager.exportPackZipBytes(context, pack.id) }.getOrNull()
            ?.takeIf { it.isNotEmpty() } ?: return null
        return pack.name to bytes
    }

    private fun clearSharedPackages(shareDir: File) {
        shareDir.listFiles { f -> f.isFile && f.name.startsWith(EXPORT_FILE_PREFIX) && f.name.endsWith(".zip") }
            ?.forEach { it.delete() }
    }

    private fun captureSelectedCustomLayouts(context: Context, ids: Set<String>): List<ExportedCustomLayout> {
        if (ids.isEmpty()) return emptyList()
        val all = runCatching { CustomKeyboardLayouts.load(context) }.getOrDefault(emptyList())
        return all.filter { it.id in ids }.map { layout ->
            val symbols = if (CustomLayoutSymbols.editable(layout)) {
                runCatching { CustomLayoutSymbols.load(context, layout) }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
            ExportedCustomLayout(layout = layout, symbols = symbols)
        }
    }

    internal fun writePackageZip(
        output: OutputStream,
        style: KeyCustomStyleConfig,
        appearance: SkinPackageAppearance?,
        options: SkinExportOptions,
        resolveSkinFile: (String) -> File?,
        resolveFontFile: (String) -> File?,
        customLayouts: List<ExportedCustomLayout> = emptyList(),
        voicePadSkin: VoicePadSkinPackage? = null,
        keySoundPackName: String? = null,
        keySoundPackBytes: ByteArray? = null,
    ): SkinExportStats {
        // 按导出勾选裁剪 style（不污染本地原配置）
        val skinRenameMap = linkedMapOf<String, String>()
        val skinFilesToPack = linkedMapOf<String, File>()
        val skinArchiveByDigest = linkedMapOf<String, String>()
        fun registerSkinAsset(file: File): String? {
            val safeName = sanitizeLeafName(file.name) ?: return null
            val digest = fileSha256Hex(file)
            if (digest != null) {
                skinArchiveByDigest[digest]?.let { return it }
            }
            val archiveName = if (safeName !in skinFilesToPack) {
                safeName
            } else {
                val ext = safeName.substringAfterLast('.', "webp")
                val base = safeName.substringBeforeLast('.').take(28)
                val tag = digest?.take(8) ?: skinFilesToPack.size.toString()
                var cand = "${base}_$tag.$ext"
                var seq = 2
                while (cand in skinFilesToPack) {
                    cand = "${base}_${tag}_${seq++}.$ext"
                }
                cand
            }
            skinFilesToPack[archiveName] = file
            if (digest != null) skinArchiveByDigest[digest] = archiveName
            return archiveName
        }
        if (options.includeStyle) {
            val allStyleImages = linkedSetOf<String>().apply {
                addAll(referencedSkinImageNames(style))
                if (voicePadSkin != null && !voicePadSkin.isEmpty) addAll(voicePadSkin.referencedImageNames())
            }
            for (rawName in allStyleImages) {
                val file = resolveSkinFile(rawName) ?: continue
                val archiveName = registerSkinAsset(file) ?: continue
                skinRenameMap[rawName] = archiveName
            }
        }
        var effectiveAppearance = appearance
        if (options.includeAppearance && appearance != null) {
            val mappedLight = appearance.customBgLightFile?.let { rawName ->
                resolveSkinFile(rawName)?.let(::registerSkinAsset) ?: rawName
            }
            val mappedDark = appearance.customBgDarkFile?.let { rawName ->
                resolveSkinFile(rawName)?.let(::registerSkinAsset) ?: rawName
            }
            effectiveAppearance = appearance.copy(
                customBgLightFile = mappedLight,
                customBgDarkFile = mappedDark,
            )
        }

        val fontRenameMap = linkedMapOf<String, String>()
        val fontFilesToPack = linkedMapOf<String, File>()
        val fontArchiveByDigest = linkedMapOf<String, String>()
        if (options.includeFonts) {
            for (rawName in referencedFontNames(style)) {
                val file = resolveFontFile(rawName) ?: continue
                val safeName = sanitizeLeafName(file.name) ?: continue
                val digest = fileSha256Hex(file)
                val existingByDigest = digest?.let { fontArchiveByDigest[it] }
                val archiveName = if (existingByDigest != null) {
                    existingByDigest
                } else if (safeName !in fontFilesToPack) {
                    safeName
                } else {
                    val ext = safeName.substringAfterLast('.', "ttf")
                    val base = safeName.substringBeforeLast('.').take(28)
                    val tag = digest?.take(8) ?: fontFilesToPack.size.toString()
                    var cand = "${base}_$tag.$ext"
                    var seq = 2
                    while (cand in fontFilesToPack) {
                        cand = "${base}_${tag}_${seq++}.$ext"
                    }
                    cand
                }
                fontRenameMap[rawName] = archiveName
                fontFilesToPack[archiveName] = file
                if (digest != null) fontArchiveByDigest[digest] = archiveName
            }
        }

        val exportedGeometry = when {
            !options.includeGeometry -> emptyMap()
            options.customGeometryOnly -> style.geometry.filterKeys { it.startsWith("${KeyCustomStyleConfig.SCOPE_CUSTOM}:") }
            else -> style.geometry
        }

        val baseStyle = if (options.includeStyle) style else KeyCustomStyleConfig.EMPTY
        val includeFullGeometry = options.includeGeometry && !options.customGeometryOnly
        val normalizedStyle = baseStyle.copy(
            enabled = options.includeStyle || options.includeGeometry || options.includeFonts,
            globalCornerRadiusDp = if (includeFullGeometry) style.globalCornerRadiusDp else null,
            rowHeightWeights = if (includeFullGeometry) style.rowHeightWeights else emptyMap(),
            row2LeftGapMode = if (includeFullGeometry) style.row2LeftGapMode else null,
            row2RightGapMode = if (includeFullGeometry) style.row2RightGapMode else null,
            scopedRow2Gaps = when {
                !options.includeGeometry -> emptyMap()
                options.customGeometryOnly -> style.scopedRow2Gaps.filterKeys { it == KeyCustomStyleConfig.SCOPE_CUSTOM }
                else -> style.scopedRow2Gaps
            },
            upCornerAlign = if (includeFullGeometry) style.upCornerAlign else null,
            downCornerAlign = if (includeFullGeometry) style.downCornerAlign else null,
            upCornerVisibility = when {
                !options.includeGeometry -> emptyMap()
                options.customGeometryOnly -> style.upCornerVisibility.filterKeys { it.startsWith("${KeyCustomStyleConfig.SCOPE_CUSTOM}:") }
                else -> style.upCornerVisibility
            },
            downCornerVisibility = when {
                !options.includeGeometry -> emptyMap()
                options.customGeometryOnly -> style.downCornerVisibility.filterKeys { it.startsWith("${KeyCustomStyleConfig.SCOPE_CUSTOM}:") }
                else -> style.downCornerVisibility
            },
            geometry = exportedGeometry,
            typography = if (options.includeFonts) {
                remapTypographyFonts(style.typography) { fontRenameMap[it] }
            } else if (options.includeStyle) {
                style.typography.copy(
                    globalFontFile = null,
                    keyFontFile = null,
                    keyLabelFontFile = null,
                    candidateFontFile = null,
                    commentFontFile = null,
                )
            } else {
                StudioTypographyConfig.EMPTY
            },
            skinImages = if (options.includeStyle) remapSkinImages(style.skinImages) { skinRenameMap[it] } else StudioSkinImagesConfig.EMPTY,
            stickers = if (options.includeStyle) remapStickers(style.stickers) { skinRenameMap[it] } else emptyList(),
            lightSkins = if (options.includeStyle) remapKeySkins(style.lightSkins) { skinRenameMap[it] } else emptyMap(),
            darkSkins = if (options.includeStyle) remapKeySkins(style.darkSkins) { skinRenameMap[it] } else emptyMap(),
            dockedPreedit = if (options.includeStyle) remapPreedit(style.dockedPreedit, options.includeFonts, { skinRenameMap[it] }, { fontRenameMap[it] }) else StudioPreeditStyleConfig.EMPTY,
            floatingPreedit = if (options.includeStyle) remapPreedit(style.floatingPreedit, options.includeFonts, { skinRenameMap[it] }, { fontRenameMap[it] }) else StudioPreeditStyleConfig.EMPTY,
        )

        val imageBytes = skinFilesToPack.values.sumOf { it.length() }
        val fontBytes = fontFilesToPack.values.sumOf { it.length() }
        val manifest = JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("skinName", options.skinName.trim().ifEmpty { "自定义配置包" }.take(40))
            put("createdAtMs", System.currentTimeMillis())
            put("imageCount", skinFilesToPack.size)
            put("fontCount", fontFilesToPack.size)
            put("layoutCount", customLayouts.size)
            put("hasStyle", options.includeStyle)
            put("hasAppearance", effectiveAppearance != null)
            put("hasGeometry", options.includeGeometry)
            put("hasKeySounds", keySoundPackBytes != null)
            if (options.includeStyle) put("hasVoicePadSkin", voicePadSkin != null && !voicePadSkin.isEmpty)
            if (!keySoundPackName.isNullOrBlank()) put("keySoundPackName", keySoundPackName)
        }
        val manifestText = manifest.toString(2)
        val styleText = KeyCustomStyleStore.encode(normalizedStyle)
        val appearanceText = effectiveAppearance?.toJson()?.toString(2)
        val effectiveVoicePadSkin = if (options.includeStyle && voicePadSkin != null && !voicePadSkin.isEmpty) {
            voicePadSkin.remapImages { skinRenameMap[it] }.takeUnless { it.isEmpty }
        } else null
        val voicePadSkinText = effectiveVoicePadSkin?.toJson()?.toString(2)
        val layoutsText = if (customLayouts.isNotEmpty()) {
            val arr = JSONArray()
            customLayouts.forEach { arr.put(it.toJson()) }
            arr.toString(2)
        } else null

        // 导出上限与导入上限严格对齐，避免导出后软件自身无法打开或覆盖破坏已有槽位。
        val soundBytes = keySoundPackBytes?.size?.toLong() ?: 0L
        val plannedEntries = 2 + (if (appearanceText != null) 1 else 0) + (if (layoutsText != null) 1 else 0) +
            (if (voicePadSkinText != null) 1 else 0) + (if (keySoundPackBytes != null) 1 else 0) +
            skinFilesToPack.size + fontFilesToPack.size
        require(plannedEntries <= MAX_ENTRIES) { "皮肤包内文件数量超过上限（$MAX_ENTRIES）" }
        for ((name, file) in skinFilesToPack) {
            require(file.length() <= MAX_SINGLE_IMAGE_BYTES) { "贴图 $name 超过单张 ${MAX_SINGLE_IMAGE_BYTES / (1024 * 1024)} MB 上限" }
        }
        require(imageBytes <= MAX_TOTAL_IMAGE_BYTES) { "贴图总大小超过 ${MAX_TOTAL_IMAGE_BYTES / (1024 * 1024)} MB 上限" }
        for ((name, file) in fontFilesToPack) {
            require(file.length() <= MAX_SINGLE_FONT_BYTES) { "字体 $name 超过单文件 ${MAX_SINGLE_FONT_BYTES / (1024 * 1024)} MB 上限" }
        }
        val jsonBytes = manifestText.toByteArray(Charsets.UTF_8).size.toLong() +
            styleText.toByteArray(Charsets.UTF_8).size.toLong() +
            (appearanceText?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L) +
            (layoutsText?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L) +
            (voicePadSkinText?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L)
        require(jsonBytes + imageBytes + fontBytes + soundBytes <= MAX_TOTAL_BYTES) {
            "皮肤包展开总大小超过 ${MAX_TOTAL_BYTES / (1024 * 1024)} MB 上限，请减少字体、音效或贴图后重试"
        }

        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            writeJsonEntry(zip, ENTRY_MANIFEST, manifestText)
            writeJsonEntry(zip, ENTRY_STYLE, styleText)
            if (appearanceText != null) {
                writeJsonEntry(zip, ENTRY_APPEARANCE, appearanceText)
            }
            if (layoutsText != null) {
                writeJsonEntry(zip, ENTRY_CUSTOM_LAYOUTS, layoutsText)
            }
            if (voicePadSkinText != null) {
                writeJsonEntry(zip, ENTRY_VOICE_PAD_SKIN, voicePadSkinText)
            }
            if (keySoundPackBytes != null) {
                zip.putNextEntry(ZipEntry(ENTRY_KEY_SOUND_PACK))
                zip.write(keySoundPackBytes)
                zip.closeEntry()
            }
            for ((name, file) in skinFilesToPack) {
                writeFileEntry(zip, "$DIR_SKINS$name", file)
            }
            for ((name, file) in fontFilesToPack) {
                writeFileEntry(zip, "$DIR_FONTS$name", file)
            }
        }
        return SkinExportStats(
            imageCount = skinFilesToPack.size,
            imageBytes = imageBytes,
            fontCount = fontFilesToPack.size,
            fontBytes = fontBytes,
            layoutCount = customLayouts.size,
            keySoundCount = if (keySoundPackBytes != null) 1 else 0,
            keySoundPackName = keySoundPackName,
            keySoundBytes = soundBytes,
        )
    }

    /** 读取所选文档的显示文件名；查询失败或缺失时返回 null，不影响导入。 */
    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()

    /** 由压缩包文件名（去 .zip）得出本地槽位默认名称；文件名为空时返回 null 交给调用方回退。 */
    private fun slotNameFromFileName(displayName: String?): String? {
        val raw = displayName?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val base = if (raw.endsWith(".zip", ignoreCase = true)) raw.dropLast(4) else raw
        return base.trim().take(32).ifEmpty { null }
    }

    /** 解包到临时目录并校验所有 JSON、贴图与字体，供导入二次确认弹窗预览。 */
    fun inspectUri(context: Context, uri: Uri): Result<SkinImportPreview> = runCatching {
        val stagingRoot = File(context.cacheDir, "studio_skin_import").apply { mkdirs() }
        // 清理遗留旧暂存目录
        stagingRoot.listFiles()?.filter { it.isDirectory && System.currentTimeMillis() - it.lastModified() > 30 * 60_000L }
            ?.forEach { it.deleteRecursively() }
        val staging = File(stagingRoot, "pkg_${System.nanoTime()}").apply { mkdirs() }
        val inspected = try {
            val stream = context.contentResolver.openInputStream(uri) ?: error("无法读取所选皮肤包")
            stream.use { input ->
                inspectPackageZip(
                    input = input,
                    stagingDir = staging,
                    verifyImage = { f ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                        StudioSkinImageManager.isValidSkinImageBounds(opts.outWidth, opts.outHeight)
                    },
                    verifyFont = { f ->
                        runCatching { Typeface.createFromFile(f) != null }.getOrDefault(false)
                    },
                )
            }
        } catch (e: Throwable) {
            staging.deleteRecursively()
            throw e
        }
        // 默认槽位名优先取压缩包文件名，取不到时回退包内 skinName（其缺省已是「导入的配置包」）。
        val slotName = slotNameFromFileName(queryDisplayName(context, uri)) ?: inspected.skinName
        inspected.copy(defaultSlotName = slotName)
    }

    internal fun inspectPackageZip(
        input: InputStream,
        stagingDir: File,
        verifyImage: (File) -> Boolean,
        verifyFont: (File) -> Boolean,
    ): SkinImportPreview {
        val skinsStage = File(stagingDir, "skins").apply { mkdirs() }
        val fontsStage = File(stagingDir, "fonts").apply { mkdirs() }
        var manifestRaw: String? = null
        var styleRaw: String? = null
        var appearanceRaw: String? = null
        var customLayoutsRaw: String? = null
        var voicePadSkinRaw: String? = null
        var keySoundPackFile: File? = null
        val imageNames = mutableListOf<String>()
        val fontNames = mutableListOf<String>()
        val seenEntries = hashSetOf<String>()
        var entryCount = 0
        var totalBytes = 0L
        var totalImageBytes = 0L

        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "皮肤包内文件数量过多" }
                val name = entry.name.replace('\\', '/')
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                if (name.startsWith("__MACOSX/")) {
                    val skipped = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                    totalBytes += skipped.size
                    zip.closeEntry()
                    continue
                }
                require(!name.startsWith("/") && !name.contains("..")) { "皮肤包包含非法路径：$name" }
                require(seenEntries.add(name)) { "皮肤包包含重复条目：$name" }
                when {
                    name == ENTRY_MANIFEST -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        manifestRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_STYLE -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        styleRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_APPEARANCE -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        appearanceRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_CUSTOM_LAYOUTS -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        customLayoutsRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_VOICE_PAD_SKIN -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        voicePadSkinRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_KEY_SOUND_PACK -> {
                        val dest = File(stagingDir, ENTRY_KEY_SOUND_PACK)
                        val written = copyLimited(zip, dest, MAX_SINGLE_IMAGE_BYTES, totalBytes)
                        totalBytes += written
                        require(written > 0L) { "自定义音效包数据为空" }
                        keySoundPackFile = dest
                    }
                    name.startsWith(DIR_SKINS) -> {
                        val leaf = sanitizeLeafName(name.removePrefix(DIR_SKINS))
                            ?: error("贴图文件名不合法：$name")
                        require(leaf !in imageNames) { "贴图文件名重复：$leaf" }
                        val dest = File(skinsStage, leaf)
                        val written = copyLimited(zip, dest, MAX_SINGLE_IMAGE_BYTES, totalBytes)
                        totalBytes += written
                        totalImageBytes += written
                        require(totalImageBytes <= MAX_TOTAL_IMAGE_BYTES) {
                            "贴图总大小超过 ${MAX_TOTAL_IMAGE_BYTES / (1024 * 1024)} MB 上限"
                        }
                        require(verifyImage(dest)) { "贴图文件损坏或格式无效：$leaf" }
                        imageNames.add(leaf)
                    }
                    name.startsWith(DIR_FONTS) -> {
                        val leaf = sanitizeLeafName(name.removePrefix(DIR_FONTS))
                            ?: error("字体文件名不合法：$name")
                        require(leaf !in fontNames) { "字体文件名重复：$leaf" }
                        val lower = leaf.lowercase(Locale.ROOT)
                        require(lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc")) {
                            "不支持的字体格式：$leaf"
                        }
                        val dest = File(fontsStage, leaf)
                        val written = copyLimited(zip, dest, MAX_SINGLE_FONT_BYTES, totalBytes)
                        totalBytes += written
                        require(written >= 128L && verifyFont(dest)) { "字体文件损坏或无法解析：$leaf" }
                        fontNames.add(leaf)
                    }
                    else -> {
                        // 忽略未知辅助文件，但不放任超大条目
                        val skipped = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += skipped.size
                    }
                }
                zip.closeEntry()
            }
        }

        val parsedLayouts = customLayoutsRaw?.let { raw ->
            try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val obj = arr.optJSONObject(i) ?: error("第 ${i + 1} 个布局节点格式无效")
                    ExportedCustomLayout.fromJson(obj) ?: error("第 ${i + 1} 个自定义布局数据不完整")
                }
            } catch (e: Throwable) {
                throw IllegalArgumentException("custom_layouts.json 已损坏：${e.message ?: "格式错误"}")
            }
        }.orEmpty()
        val rawStyle = styleRaw ?: if (parsedLayouts.isNotEmpty() || keySoundPackFile != null) null else error("这不是有效的 CfIME 配置包（缺少 style.json）")
        val manifestObj = manifestRaw?.let { raw ->
            try {
                JSONObject(raw)
            } catch (e: Throwable) {
                throw IllegalArgumentException("manifest.json 已损坏：${e.message ?: "格式错误"}")
            }
        }
        val version = manifestObj?.optInt("formatVersion", FORMAT_VERSION) ?: FORMAT_VERSION
        require(version in 1..FORMAT_VERSION) { "该配置包版本较新（v$version），请更新输入法后再导入" }
        val skinName = manifestObj?.optString("skinName")?.trim()?.takeIf { it.isNotEmpty() } ?: "导入的配置包"
        val createdAtMs = manifestObj?.optLong("createdAtMs", 0L) ?: 0L
        val decodedStyle = rawStyle?.let { raw ->
            try {
                KeyCustomStyleStore.decodeStrict(raw)
            } catch (e: Throwable) {
                throw IllegalArgumentException("style.json 已损坏：${e.message ?: "格式错误"}")
            }
        } ?: KeyCustomStyleConfig.EMPTY
        val appearance = appearanceRaw?.let { raw ->
            try {
                SkinPackageAppearance.fromJson(JSONObject(raw))
            } catch (e: Throwable) {
                throw IllegalArgumentException("appearance.json 已损坏：${e.message ?: "格式错误"}")
            }
        }
        if (appearance != null) {
            appearance.customBgLightFile?.let { bg ->
                require(sanitizeLeafName(bg) != null) { "appearance.json 包含非法背景图引用：$bg" }
            }
            appearance.customBgDarkFile?.let { bg ->
                require(sanitizeLeafName(bg) != null) { "appearance.json 包含非法深色背景图引用：$bg" }
            }
        }
        val parsedVoicePadSkin = voicePadSkinRaw?.let { raw ->
            try {
                VoicePadSkinPackage.fromJson(JSONObject(raw))
            } catch (e: Throwable) {
                throw IllegalArgumentException("voice_pad_skin.json 已损坏：${e.message ?: "格式错误"}")
            }
        }
        if (parsedVoicePadSkin != null) {
            parsedVoicePadSkin.referencedImageNames().forEach { img ->
                require(sanitizeLeafName(img) != null) { "voice_pad_skin.json 包含非法贴图引用：$img" }
            }
        }
        val manifestHasStyle = if (manifestObj != null && manifestObj.has("hasStyle")) {
            manifestObj.optBoolean("hasStyle")
        } else {
            null
        }
        val manifestHasVoicePadSkin = if (manifestObj != null && manifestObj.has("hasVoicePadSkin")) {
            manifestObj.optBoolean("hasVoicePadSkin")
        } else {
            null
        }
        val keySoundPackName = manifestObj?.optString("keySoundPackName")?.trim()?.takeIf { it.isNotEmpty() }
        return SkinImportPreview(
            stagingDir = stagingDir,
            skinName = skinName,
            formatVersion = version,
            createdAtMs = createdAtMs,
            style = decodedStyle,
            appearance = appearance,
            imageFiles = imageNames.sorted(),
            fontFiles = fontNames.sorted(),
            customLayouts = parsedLayouts,
            voicePadSkin = parsedVoicePadSkin,
            keySoundPackFile = keySoundPackFile,
            keySoundPackName = keySoundPackName,
            manifestHasStyle = manifestHasStyle,
            manifestHasVoicePadSkin = manifestHasVoicePadSkin,
        )
    }

    /** 原子应用已校验的暂存皮肤/配置包，并清理临时目录。 */
    private val fontApplyGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val appearanceApplyGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private fun fileSha256Hex(file: File): String? = runCatching {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** 将 [tmpFile] 原子发布到 [targetFile]：绝不先删旧文件再写新文件，失败时保留或回滚旧文件。 */
    internal fun atomicReplaceFile(tmpFile: File, targetFile: File) {
        require(tmpFile.isFile && tmpFile.length() > 0L) { "临时文件无效" }
        // POSIX/Android 同目录 renameTo 可直接原子替换已有目标文件。
        if (tmpFile.renameTo(targetFile)) return
        val backup = File(targetFile.parentFile, "${targetFile.name}.bak")
        if (backup.exists()) backup.delete()
        val hadTarget = targetFile.isFile
        if (hadTarget && !targetFile.renameTo(backup)) {
            targetFile.copyTo(backup, overwrite = true)
            targetFile.delete()
        }
        try {
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            if (backup.exists()) backup.delete()
        } catch (t: Throwable) {
            if (targetFile.exists()) targetFile.delete()
            if (hadTarget && backup.isFile) {
                if (!backup.renameTo(targetFile)) {
                    runCatching { backup.copyTo(targetFile, overwrite = true); backup.delete() }
                }
            }
            throw t
        }
    }

    internal fun resolveTargetVisualStyle(
        raw: String?,
        resetMissingToDefaults: Boolean,
    ): VisualStyle? {
        val parsed = if (raw.isNullOrBlank()) null else {
            VisualStyle.entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) || it.id.equals(raw, ignoreCase = true)
            }?.let(VisualStyle::forKeyboard)
        }
        return parsed ?: if (resetMissingToDefaults) VisualStyle.ORIGINAL else null
    }

    private fun runOnMainThread(block: () -> Unit) {
        val mainLooper = runCatching { android.os.Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || android.os.Looper.myLooper() == mainLooper) {
            block()
        } else {
            android.os.Handler(mainLooper).post(block)
        }
    }

    private val importLock = Any()

    fun applyImportedPackageDetailed(
        context: Context,
        preview: SkinImportPreview,
        options: SkinImportOptions,
    ): Result<SkinApplyResult> = runCatching {
        synchronized(importLock) {
        try {
            val current = KeyCustomStyleStore.load(context)
            val stamp = System.currentTimeMillis()
            val shouldApplyStyle = options.applyStyle && (preview.hasStyle || !options.preserveLocalKeyHabits)
            val shouldApplyGeometry = options.applyGeometry && (preview.hasGeometry || !options.preserveLocalKeyHabits)
            val shouldApplyFonts = options.applyFonts
            val shouldTouchStyleStore = shouldApplyStyle || shouldApplyGeometry || shouldApplyFonts
            val shouldBackupCurrent = options.backupCurrentBeforeApply &&
                (shouldApplyStyle || options.applyAppearance || shouldApplyGeometry || shouldApplyFonts)
            val backupSlotName = if (shouldBackupCurrent) {
                val name = "导入前备份 ${SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(stamp))}"
                saveCurrentToSlot(context, current, name, markActive = false, requireCompleteCustomBg = true).getOrThrow().name
            } else {
                null
            }

            // 先准备自定义布局列表并验证本机布局读取正常，避免后面半途失败留下半套换肤状态。
            val chosenLayouts = if (options.applyCustomLayouts && preview.customLayouts.isNotEmpty()) {
                preview.customLayouts.filterIndexed { idx, _ ->
                    options.selectedLayoutIndices == null || idx in options.selectedLayoutIndices
                }
            } else {
                emptyList()
            }
            val newlyCopiedSkins = mutableListOf<String>()
            val newlyCopiedFonts = mutableListOf<String>()
            val newlyImportedLayoutIds = mutableListOf<String>()
            var importedSoundPackId: String? = null
            val prevActiveSoundPackId = runCatching { CustomKeySoundManager.activePackId(context) }.getOrNull()
            val prevSoundStyle = SettingsPreferences.getPrefsPublic(context)
                .getString(com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE, null)
            var savedStyleStore = false
            var savedVoicePadSkin = false
            var touchedAppearancePrefs = false
            var touchedBottomLiftPrefs = false
            var touchedAppearanceInputPrefs = false
            var touchedBottomLiftInputPrefs = false
            var customBgRollback: CustomImageTheme.RollbackSnapshot? = null
            var obsoleteOldSkins: Set<String> = emptySet()
            var savedSlotName: String? = null
            var createdSavedSlotId: String? = null

            // 事务前像快照：任意阶段抛错时按逆序补偿回滚，杜绝半套换肤残留。
            // 事务前快照：导入失败时回滚悬浮语音皮肤。
            val prevVoicePad = FloatingVoicePadPreferences.read(context)
            var nextVoicePad = prevVoicePad
            val prevThemeId = SettingsPreferences.getKeyboardTheme(context)
            val prevVisualStyle = SettingsPreferences.getVisualStyle(context)
            val prevKeyShape = SettingsPreferences.getKeyShape(context)
            val prevFrosted = FrostedGlassPreferences.readProfiles(context)
            val prevLiquid = SettingsPreferences.glassLiquid(context)
            val prevLiquidStrength = SettingsPreferences.glassLiquidStrength(context)
            val prevPreeditStyle = SettingsPreferences.preeditStyle(context)
            val prevBottomPosition = SettingsPreferences.keyboardBottomPosition(context)
            val prevBottomAdjustmentDp = SettingsPreferences.getKeyboardBottomAdjustmentDp(context)
            val prevInputPrefs = KeyboardInputPreferences.read(context)
            var pendingMainVisualStyle: VisualStyle? = null
            var pendingMainKeyShape: KeyShape? = null
            var pendingThemeReload = false

            var finalConfig = current
            try {
            if (shouldTouchStyleStore) {
                val skinsDestDir = StudioSkinImageManager.skinsDir(context)
                val skinMap = linkedMapOf<String, String>()
                if (shouldApplyStyle) {
                    // 仅将 style 与悬浮语音皮肤实际引用的贴图复制到 studio_skins/；静态键盘背景图由下方 CustomImageTheme 直接写入 rime/themes/，避免双份拷贝。
                    val styleReferencedImages = linkedSetOf<String>().apply {
                        addAll(referencedSkinImageNames(preview.style))
                        preview.voicePadSkin?.let { addAll(it.referencedImageNames()) }
                    }
                    var imgIndex = 0
                    for (leaf in preview.imageFiles) {
                        if (leaf !in styleReferencedImages) continue
                        val src = File(File(preview.stagingDir, "skins"), leaf)
                        if (!src.isFile) continue
                        val ext = leaf.substringAfterLast('.', "webp").lowercase(Locale.ROOT)
                        val base = leaf.substringBeforeLast('.').take(24)
                        val targetName = "imp_${stamp}_${imgIndex++}_$base.$ext"
                        val dest = File(skinsDestDir, targetName)
                        src.copyTo(dest, overwrite = true)
                        newlyCopiedSkins.add(targetName)
                        skinMap[leaf] = targetName
                    }
                }

                val fontMap = linkedMapOf<String, String>()
                if (shouldApplyFonts) {
                    val fontsDestDir = StudioFontManager.fontsDir(context)
                    for (leaf in preview.fontFiles) {
                        val src = File(File(preview.stagingDir, "fonts"), leaf)
                        if (!src.isFile) continue
                        val srcDigest = fileSha256Hex(src)
                        val direct = File(fontsDestDir, leaf)
                        val sameAsDirect = direct.isFile && direct.length() == src.length() &&
                            srcDigest != null && fileSha256Hex(direct) == srcDigest
                        val targetName = if (sameAsDirect) {
                            leaf
                        } else if (!direct.exists()) {
                            src.copyTo(direct, overwrite = true)
                            newlyCopiedFonts.add(leaf)
                            leaf
                        } else {
                            val ext = leaf.substringAfterLast('.', "ttf")
                            val base = leaf.substringBeforeLast('.').take(28)
                            val digestTag = (srcDigest?.take(8) ?: (stamp % 10000).toString())
                            var alt = "${base}_$digestTag.$ext"
                            var altFile = File(fontsDestDir, alt)
                            val sameAsAlt = altFile.isFile && altFile.length() == src.length() &&
                                srcDigest != null && fileSha256Hex(altFile) == srcDigest
                            if (!sameAsAlt) {
                                // 若摘要前 8 位重名但内容不同，绝不覆盖已有字体文件（否则回滚会误删旧字体）。
                                if (altFile.exists()) {
                                    alt = "${base}_${digestTag}_${stamp}.$ext"
                                    altFile = File(fontsDestDir, alt)
                                }
                                src.copyTo(altFile, overwrite = false)
                                newlyCopiedFonts.add(alt)
                            }
                            alt
                        }
                        fontMap[leaf] = targetName
                    }
                }

                val incoming = preview.style
                val baseTypography = if (shouldApplyStyle) incoming.typography else current.typography
                val mergedTypography = if (shouldApplyFonts) {
                    val remapped = remapTypographyFonts(
                        baseTypography.copy(
                            globalFontFile = incoming.typography.globalFontFile,
                            keyFontFile = incoming.typography.keyFontFile,
                            keyLabelFontFile = incoming.typography.keyLabelFontFile,
                            candidateFontFile = incoming.typography.candidateFontFile,
                            commentFontFile = incoming.typography.commentFontFile,
                        ),
                    ) { fontMap[it] }
                    // 导入外部包且对方未指定字根字体时保留本机字根字体；在自己保存的皮肤槽位间切换时完整还原槽位字体（不互相串字）。
                    if (options.preserveLocalKeyHabits && remapped.keyLabelFontFile == null && current.typography.keyLabelFontFile != null) {
                        remapped.copy(keyLabelFontFile = current.typography.keyLabelFontFile)
                    } else {
                        remapped
                    }
                } else {
                    baseTypography.copy(
                        globalFontFile = current.typography.globalFontFile,
                        keyFontFile = current.typography.keyFontFile,
                        keyLabelFontFile = current.typography.keyLabelFontFile,
                        candidateFontFile = current.typography.candidateFontFile,
                        commentFontFile = current.typography.commentFontFile,
                        overrideColorFont = current.typography.overrideColorFont,
                    )
                }

                val mergedGeometry = when {
                    !shouldApplyGeometry -> current.geometry
                    shouldApplyStyle -> incoming.geometry
                    else -> current.geometry + incoming.geometry
                }
                val mergedRowHeights = when {
                    !shouldApplyGeometry -> current.rowHeightWeights
                    shouldApplyStyle -> incoming.rowHeightWeights
                    incoming.rowHeightWeights.isEmpty() -> current.rowHeightWeights
                    else -> current.rowHeightWeights + incoming.rowHeightWeights
                }
                val mergedGlobalCorner = when {
                    !shouldApplyGeometry -> current.globalCornerRadiusDp
                    shouldApplyStyle -> incoming.globalCornerRadiusDp
                    else -> incoming.globalCornerRadiusDp ?: current.globalCornerRadiusDp
                }

                val (mergedRow2Left, mergedRow2Right, mergedScopedRow2Gaps) = if (shouldApplyGeometry) {
                    mergeRow2GapSettings(
                        current = current,
                        incoming = incoming,
                        replaceAll = shouldApplyStyle || !options.preserveLocalKeyHabits,
                    )
                } else {
                    Triple(current.row2LeftGapMode, current.row2RightGapMode, current.scopedRow2Gaps)
                }

                val mergedUpCornerVis = if (shouldApplyGeometry) {
                    if (options.preserveLocalKeyHabits) current.upCornerVisibility + incoming.upCornerVisibility
                    else incoming.upCornerVisibility
                } else current.upCornerVisibility
                val mergedDownCornerVis = if (shouldApplyGeometry) {
                    if (options.preserveLocalKeyHabits) current.downCornerVisibility + incoming.downCornerVisibility
                    else incoming.downCornerVisibility
                } else current.downCornerVisibility

                finalConfig = if (shouldApplyStyle) {
                    incoming.copy(
                        enabled = true,
                        globalCornerRadiusDp = mergedGlobalCorner,
                        rowHeightWeights = mergedRowHeights,
                        geometry = mergedGeometry,
                        typography = mergedTypography,
                        skinImages = remapSkinImages(incoming.skinImages) { skinMap[it] },
                        stickers = remapStickers(incoming.stickers) { skinMap[it] },
                        lightSkins = remapKeySkins(incoming.lightSkins) { skinMap[it] },
                        darkSkins = remapKeySkins(incoming.darkSkins) { skinMap[it] },
                        dockedPreedit = remapPreedit(incoming.dockedPreedit, shouldApplyFonts, { skinMap[it] }, { fontMap[it] }, current.dockedPreedit.fontFile),
                        floatingPreedit = remapPreedit(incoming.floatingPreedit, shouldApplyFonts, { skinMap[it] }, { fontMap[it] }, current.floatingPreedit.fontFile),
                        // 保留本机按键习惯时沿用本机隐藏底排键；否则完整还原皮肤包内的底排隐藏配置。
                        hiddenKeys = if (options.preserveLocalKeyHabits) current.hiddenKeys else incoming.hiddenKeys,
                        customSpaceLabel = if (options.preserveLocalKeyHabits) (incoming.customSpaceLabel ?: current.customSpaceLabel) else incoming.customSpaceLabel,
                        customEnglishSpaceLabel = if (options.preserveLocalKeyHabits) (incoming.customEnglishSpaceLabel ?: current.customEnglishSpaceLabel) else incoming.customEnglishSpaceLabel,
                        showSpaceIcon = incoming.showSpaceIcon,
                        customDeleteLabel = if (options.preserveLocalKeyHabits) (incoming.customDeleteLabel ?: current.customDeleteLabel) else incoming.customDeleteLabel,
                        showDeleteIcon = incoming.showDeleteIcon,
                        customSymbolLabel = if (options.preserveLocalKeyHabits) (incoming.customSymbolLabel ?: current.customSymbolLabel) else incoming.customSymbolLabel,
                        customNumberLabel = if (options.preserveLocalKeyHabits) (incoming.customNumberLabel ?: current.customNumberLabel) else incoming.customNumberLabel,
                        upCornerAlign = if (shouldApplyGeometry) {
                            if (options.preserveLocalKeyHabits) (incoming.upCornerAlign ?: current.upCornerAlign) else incoming.upCornerAlign
                        } else current.upCornerAlign,
                        downCornerAlign = if (shouldApplyGeometry) {
                            if (options.preserveLocalKeyHabits) (incoming.downCornerAlign ?: current.downCornerAlign) else incoming.downCornerAlign
                        } else current.downCornerAlign,
                        upCornerVisibility = mergedUpCornerVis,
                        downCornerVisibility = mergedDownCornerVis,
                        row2LeftGapMode = mergedRow2Left,
                        row2RightGapMode = mergedRow2Right,
                        scopedRow2Gaps = mergedScopedRow2Gaps,
                    )
                } else {
                    current.copy(
                        enabled = true,
                        globalCornerRadiusDp = mergedGlobalCorner,
                        rowHeightWeights = mergedRowHeights,
                        geometry = mergedGeometry,
                        typography = mergedTypography,
                        upCornerAlign = if (shouldApplyGeometry) {
                            if (options.preserveLocalKeyHabits) (incoming.upCornerAlign ?: current.upCornerAlign) else incoming.upCornerAlign
                        } else current.upCornerAlign,
                        downCornerAlign = if (shouldApplyGeometry) {
                            if (options.preserveLocalKeyHabits) (incoming.downCornerAlign ?: current.downCornerAlign) else incoming.downCornerAlign
                        } else current.downCornerAlign,
                        upCornerVisibility = mergedUpCornerVis,
                        downCornerVisibility = mergedDownCornerVis,
                        row2LeftGapMode = mergedRow2Left,
                        row2RightGapMode = mergedRow2Right,
                        scopedRow2Gaps = mergedScopedRow2Gaps,
                    )
                }

                // 同步 commit 落地新配置，确认写入磁盘后才在流程末尾回收旧贴图，避免崩溃/写入失败导致引用悬空。
                val oldImages = referencedSkinImageNames(current) + prevVoicePad.referencedSkinFiles()
                check(KeyCustomStyleStore.saveSync(context, finalConfig)) { "无法保存皮肤配置" }
                savedStyleStore = true
                if (shouldApplyStyle) {
                    val incomingVoice = preview.voicePadSkin?.takeUnless { it.isEmpty }
                    if (incomingVoice != null) {
                        val remappedVoice = incomingVoice.remapImages { skinMap[it] }
                        nextVoicePad = remappedVoice.applyTo(prevVoicePad)
                        check(FloatingVoicePadPreferences.saveSync(context, nextVoicePad)) { "无法保存悬浮语音皮肤配置" }
                        savedVoicePadSkin = true
                    } else if (
                        !options.preserveLocalKeyHabits &&
                        preview.manifestHasVoicePadSkin == false &&
                        (prevVoicePad.hasCustomBarSkin || prevVoicePad.hasCustomOrbSkin || prevVoicePad.orbHideOutline)
                    ) {
                        nextVoicePad = VoicePadSkinPackage(orbHideOutline = false).applyTo(prevVoicePad)
                        check(FloatingVoicePadPreferences.saveSync(context, nextVoicePad)) { "无法恢复悬浮语音默认皮肤" }
                        savedVoicePadSkin = true
                    }
                    // 旧包未记录 hasVoicePadSkin 时仍保留用户已配好的语音球动图与轮廓开关。
                    val newImages = referencedSkinImageNames(finalConfig) + nextVoicePad.referencedSkinFiles()
                    obsoleteOldSkins = oldImages - newImages
                }
            }

            // 应用可选配套基础外观（主题 / 视觉样式 / 按键形状 / 玻璃与液态玻璃强度 / 字号）与底部留白设置
            val app = preview.appearance
            val resetMissingToDefaults = !options.preserveLocalKeyHabits
            fun parseKeyShape(raw: String?): KeyShape? {
                if (raw.isNullOrBlank()) return null
                return KeyShape.entries.firstOrNull {
                    it.name.equals(raw, ignoreCase = true) || it.id.equals(raw, ignoreCase = true)
                }
            }
            if (app != null && (options.applyAppearance || options.applyBottomLift)) {
                var applyAppearanceInput = false
                var applyBottomLiftInput = false
                if (options.applyAppearance) {
                    touchedAppearancePrefs = true
                    val stagedSkins = File(preview.stagingDir, "skins")
                    val verifiedImages = preview.imageFiles.toSet()
                    fun resolveVerifiedBg(raw: String?): File? {
                        val leaf = sanitizeLeafName(raw ?: return null) ?: return null
                        if (leaf !in verifiedImages) return null
                        return File(stagedSkins, leaf).takeIf { it.isFile }
                    }
                    val mainBgFile = resolveVerifiedBg(app.customBgLightFile)
                    val darkBgFile = resolveVerifiedBg(app.customBgDarkFile)
                    if (mainBgFile != null) {
                        customBgRollback = CustomImageTheme.captureRollbackSnapshot(context)
                        CustomImageTheme.restoreFromPackage(
                            context = context,
                            mainImageFile = mainBgFile,
                            darkImageFile = darkBgFile,
                            darkSeparateEnabled = app.customBgDarkSeparate == true,
                            placementEncoded = app.customBgPlacement,
                            veilLight = app.customBgVeilLight,
                            veilDark = app.customBgVeilDark,
                            baseThemeId = app.customBgBaseThemeId,
                            preserveLocalDark = app.customBgDarkSeparate == null,
                        )
                    }
                    app.themeId?.let { id ->
                        val validCustomBg = id == CustomImageTheme.ID && mainBgFile != null
                        if (validCustomBg || KeyboardThemes.themes.any { it.id == id }) {
                            SettingsPreferences.setKeyboardTheme(context, id)
                        }
                    }
                    // 仅在包内显式携带 visualStyle，或非「保留本地习惯」切换整套皮肤槽位时归位 ORIGINAL；
                    // 避免保留本地习惯导入缺省包时误清用户已开启的霓光描边/柔光折面。
                    val targetVisualStyle = resolveTargetVisualStyle(app.visualStyle, resetMissingToDefaults)
                    if (targetVisualStyle != null) {
                        SettingsPreferences.getPrefsPublic(context).edit()
                            .putString(SettingsPreferences.KEY_VISUAL_STYLE, targetVisualStyle.id)
                            .apply()
                    }

                    val targetShape = parseKeyShape(app.keyShape)
                        ?: if (resetMissingToDefaults) KeyShape.ROUNDED else null
                    if (targetShape != null) {
                        SettingsPreferences.getPrefsPublic(context).edit()
                            .putString(SettingsPreferences.KEY_KEY_SHAPE, targetShape.id)
                            .apply()
                    }

                    val lightEnabled = app.frostedLightEnabled ?: app.frostedEnabled ?: if (resetMissingToDefaults) false else null
                    val darkEnabled = app.frostedDarkEnabled ?: app.frostedEnabled ?: if (resetMissingToDefaults) false else null
                    if (lightEnabled != null || darkEnabled != null) {
                        val existing = FrostedGlassPreferences.readProfiles(context)
                        val light = existing.light.copy(
                            enabled = lightEnabled ?: existing.light.enabled,
                            blurRadiusDp = app.frostedLightBlur ?: existing.light.blurRadiusDp,
                            backgroundOpacity = app.frostedLightBgOpacity ?: existing.light.backgroundOpacity,
                            keyOpacity = app.frostedLightKeyOpacity ?: existing.light.keyOpacity,
                            lightPanelCustom = app.frostedLightPanelCustom ?: existing.light.lightPanelCustom,
                        )
                        val dark = existing.dark.copy(
                            enabled = darkEnabled ?: existing.dark.enabled,
                            blurRadiusDp = app.frostedDarkBlur ?: existing.dark.blurRadiusDp,
                            backgroundOpacity = app.frostedDarkBgOpacity ?: existing.dark.backgroundOpacity,
                            keyOpacity = app.frostedDarkKeyOpacity ?: existing.dark.keyOpacity,
                        )
                        FrostedGlassPreferences.saveProfiles(context, FrostedGlassProfiles(light = light, dark = dark))
                    }
                    val targetLiquid = app.liquidGlass ?: if (resetMissingToDefaults) false else null
                    if (targetLiquid != null) SettingsPreferences.setGlassLiquid(context, targetLiquid)
                    val targetLiquidStrength = app.liquidGlassStrength
                        ?: if (resetMissingToDefaults) LiquidGlassStrength.STANDARD.id else null
                    if (targetLiquidStrength != null) {
                        SettingsPreferences.setGlassLiquidStrength(context, targetLiquidStrength)
                    }
                    importedPreeditStyle(app.preeditStyle)?.let { SettingsPreferences.setPreeditStyle(context, it) }
                    applyAppearanceInput = true
                }
                if (options.applyBottomLift && app.hasBottomLiftSettings) {
                    touchedBottomLiftPrefs = true
                    app.bottomPosition?.let { posName ->
                        runCatching { SettingsPreferences.KeyboardBottomPosition.valueOf(posName) }.getOrNull()?.let { pos ->
                            SettingsPreferences.setKeyboardBottomPosition(context, pos)
                        }
                    }
                    app.bottomAdjustmentDp?.let { adj ->
                        SettingsPreferences.setKeyboardBottomAdjustmentDp(context, adj)
                    }
                    applyBottomLiftInput = true
                }
                if (applyAppearanceInput || applyBottomLiftInput) {
                    touchedAppearanceInputPrefs = applyAppearanceInput
                    touchedBottomLiftInputPrefs = applyBottomLiftInput
                    val latest = KeyboardInputPreferences.read(context)
                    val nextAppearance = if (applyAppearanceInput) latest.appearance.copy(
                        keyTextScale = app.keyTextScale ?: latest.appearance.keyTextScale,
                        emojiSizeScale = app.emojiSizeScale?.let { KeyboardInputPreferences.normalizeEmojiSizeScale(it) }
                            ?: latest.appearance.emojiSizeScale,
                        uppercaseKeyLabels = app.uppercaseKeyLabels ?: latest.appearance.uppercaseKeyLabels,
                        chineseUppercaseKeyLabels = app.chineseUppercaseKeyLabels ?: latest.appearance.chineseUppercaseKeyLabels,
                        cornerHintOpacity = app.cornerHintOpacity ?: latest.appearance.cornerHintOpacity,
                    ) else latest.appearance
                    val nextLayout = if (applyBottomLiftInput) app.applyToLayout(latest.layout) else latest.layout
                    val nextGesture = if (applyBottomLiftInput) latest.gesture.copy(
                        bottomLiftCursor = app.bottomLiftCursor ?: latest.gesture.bottomLiftCursor,
                        bottomLiftCursorLongPressSelect = app.bottomLiftCursorLongPressSelect ?: latest.gesture.bottomLiftCursorLongPressSelect,
                    ) else latest.gesture
                    latest.copy(appearance = nextAppearance, gesture = nextGesture, layout = nextLayout).save(context)
                }
                if (options.applyAppearance) {
                    pendingMainVisualStyle = resolveTargetVisualStyle(app.visualStyle, resetMissingToDefaults)
                    pendingMainKeyShape = parseKeyShape(app.keyShape) ?: if (resetMissingToDefaults) KeyShape.ROUNDED else null
                    pendingThemeReload = true
                }
            } else if (app == null && resetMissingToDefaults && options.applyStyle) {
                touchedAppearancePrefs = true
                // 极早期不含 appearance 节点的本地皮肤槽位：切换时仍将视觉样式、键形与玻璃归位默认，防止前一套样式残留。
                SettingsPreferences.getPrefsPublic(context).edit()
                    .putString(SettingsPreferences.KEY_VISUAL_STYLE, VisualStyle.ORIGINAL.id)
                    .putString(SettingsPreferences.KEY_KEY_SHAPE, KeyShape.ROUNDED.id)
                    .apply()
                val existing = FrostedGlassPreferences.readProfiles(context)
                FrostedGlassPreferences.saveProfiles(context, existing.withEnabled(false))
                SettingsPreferences.setGlassLiquid(context, false)
                SettingsPreferences.setGlassLiquidStrength(context, LiquidGlassStrength.STANDARD.id)
                pendingMainVisualStyle = VisualStyle.ORIGINAL
                pendingMainKeyShape = KeyShape.ROUNDED
                pendingThemeReload = true
            }

            // 导入勾选的自定义布局（自动新 ID + 自动重名去重 + 同步 Rime 方案与自定义符号）
            val importedNames = mutableListOf<String>()
            if (chosenLayouts.isNotEmpty()) {
                val existingNames = runCatching { CustomKeyboardLayouts.load(context).map { it.name }.toMutableSet() }
                    .getOrDefault(mutableSetOf())
                for (entry in chosenLayouts) {
                    val uniqueName = uniqueImportedLayoutName(entry.layout.name, existingNames)
                    val freshLayout = entry.layout.copy(
                        id = CustomKeyboardLayout.fresh().id,
                        name = uniqueName,
                    )
                    // 在 save() 之前先登记新 ID，确保即便 save() 中途抛错也能在 catch 中清理半写入的 schema/JSON。
                    newlyImportedLayoutIds.add(freshLayout.id)
                    CustomKeyboardLayouts.save(context, freshLayout)
                    existingNames.add(uniqueName)
                    importedNames.add(uniqueName)
                    if (entry.symbols.isNotEmpty() && CustomLayoutSymbols.editable(freshLayout)) {
                        CustomLayoutSymbols.save(context, freshLayout, entry.symbols)
                    }
                }
            }

            // 导入勾选的自定义按键音效包（新建独立方案并激活，失败时按事务回滚删除）
            if (options.applyKeySounds) {
                val stagedSound = preview.keySoundPackFile?.takeIf { it.isFile && it.length() > 0L }
                if (stagedSound != null) {
                    val res = CustomKeySoundManager.importPackZipBytes(
                        context = context,
                        zipBytes = stagedSound.readBytes(),
                        packName = preview.keySoundPackName ?: preview.skinName,
                    )
                    importedSoundPackId = res.packId.takeIf { it.isNotBlank() }
                    SettingsPreferences.getPrefsPublic(context).edit()
                        .putString(
                            com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE,
                            CustomKeySoundManager.STYLE_CUSTOM,
                        )
                        .apply()
                }
            }

            // 全部持久化阶段成功后再回收旧贴图并按代发布主线程主题/字体状态。
            if (obsoleteOldSkins.isNotEmpty()) {
                for (obsolete in obsoleteOldSkins) {
                    StudioSkinImageManager.deleteFile(context, obsolete)
                }
                StudioSkinImageManager.clearMemoryCache()
            } else if (shouldApplyStyle) {
                StudioSkinImageManager.clearMemoryCache()
            }

            if (pendingThemeReload || pendingMainVisualStyle != null || pendingMainKeyShape != null) {
                val appGen = appearanceApplyGeneration.incrementAndGet()
                val syncedVisualStyle = pendingMainVisualStyle
                val syncedShape = pendingMainKeyShape
                runOnMainThread {
                    if (appearanceApplyGeneration.get() == appGen) {
                        if (syncedVisualStyle != null) {
                            SettingsPreferences.setVisualStyle(context, syncedVisualStyle)
                        }
                        if (syncedShape != null) {
                            SettingsPreferences.setKeyShape(context, syncedShape)
                        }
                        KeyboardThemes.reload(context)
                    }
                }
            }

            if (shouldTouchStyleStore) {
                val activeTypo = finalConfig.activeTypography()
                val gen = fontApplyGeneration.incrementAndGet()
                runOnMainThread {
                    if (fontApplyGeneration.get() == gen) {
                        AppFonts.setStudioFontOverride(
                            keyFontFile = activeTypo.resolvedKeyFont(),
                            candidateFontFile = activeTypo.resolvedCandidateFont(),
                            commentFontFile = activeTypo.resolvedCommentFont(),
                            keyLabelFontFile = activeTypo.resolvedKeyLabelFont(),
                            forceReload = true,
                        )
                    }
                }
            }
            if (options.preserveLocalKeyHabits && (shouldApplyStyle || options.applyAppearance || shouldApplyGeometry || options.applyFonts)) {
                setActiveSavedSlotId(context, null)
            }
            if (options.saveImportedToSlot) {
                val targetName = (preview.defaultSlotName?.trim()?.takeIf { it.isNotEmpty() } ?: preview.skinName)
                    .trim()
                    .take(32)
                // 同名槽位直接覆盖更新，同一压缩包反复导入不产生第二份槽位。
                val existingSlot = listSavedSlots(context).firstOrNull { it.name.trim() == targetName }
                val saved = saveCurrentToSlot(
                    context = context,
                    style = finalConfig,
                    slotName = targetName,
                    overwriteSlotId = existingSlot?.id,
                    markActive = true,
                ).getOrThrow()
                savedSlotName = saved.name
                if (existingSlot == null) createdSavedSlotId = saved.id
            }
            SkinApplyResult(
                config = finalConfig,
                importedLayoutNames = importedNames,
                backupSlotName = backupSlotName,
                savedSlotName = savedSlotName,
            )
            } catch (t: Throwable) {
                // 本次失败发生在主线程字体发布之前，绝不递增 fontApplyGeneration 以免吞掉先前成功导入的字体刷新；
                // 仅在触及外观偏好时递增 appearanceApplyGeneration 并回滚刷新。
                val rollbackAppGen = if (touchedAppearancePrefs) appearanceApplyGeneration.incrementAndGet() else -1L
                importedSoundPackId?.let { packId ->
                    runCatching { CustomKeySoundManager.deletePack(context, packId) }
                    runCatching {
                        if (prevActiveSoundPackId != null) {
                            CustomKeySoundManager.selectPack(context, prevActiveSoundPackId)
                        }
                        val editor = SettingsPreferences.getPrefsPublic(context).edit()
                        if (prevSoundStyle != null) {
                            editor.putString(com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE, prevSoundStyle)
                        } else {
                            editor.remove(com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE)
                        }
                        editor.apply()
                    }
                }
                for (layoutId in newlyImportedLayoutIds.asReversed()) {
                    runCatching { CustomKeyboardLayouts.delete(context, layoutId) }
                }
                if (touchedAppearanceInputPrefs || touchedBottomLiftInputPrefs) {
                    runCatching { prevInputPrefs.save(context) }
                }
                if (touchedBottomLiftPrefs) {
                    runCatching { SettingsPreferences.setKeyboardBottomPosition(context, prevBottomPosition) }
                    runCatching { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, prevBottomAdjustmentDp) }
                }
                customBgRollback?.let { snap ->
                    runCatching { CustomImageTheme.restoreRollbackSnapshot(context, snap) }
                }
                if (touchedAppearancePrefs) {
                    runCatching {
                        SettingsPreferences.setKeyboardTheme(context, prevThemeId)
                        SettingsPreferences.getPrefsPublic(context).edit()
                            .putString(SettingsPreferences.KEY_VISUAL_STYLE, prevVisualStyle.id)
                            .putString(SettingsPreferences.KEY_KEY_SHAPE, prevKeyShape.id)
                            .commit()
                        FrostedGlassPreferences.saveProfiles(context, prevFrosted)
                        SettingsPreferences.setGlassLiquid(context, prevLiquid)
                        SettingsPreferences.setGlassLiquidStrength(context, prevLiquidStrength)
                        SettingsPreferences.setPreeditStyle(context, prevPreeditStyle)
                    }
                    runOnMainThread {
                        if (appearanceApplyGeneration.get() == rollbackAppGen) {
                            SettingsPreferences.setVisualStyle(context, prevVisualStyle)
                            SettingsPreferences.setKeyShape(context, prevKeyShape)
                            KeyboardThemes.reload(context)
                        }
                    }
                }
                if (savedVoicePadSkin) {
                    runCatching { FloatingVoicePadPreferences.saveSync(context, prevVoicePad) }
                }
                if (savedStyleStore) {
                    runCatching { KeyCustomStyleStore.saveSync(context, current) }
                }
                for (copied in newlyCopiedSkins) {
                    runCatching { StudioSkinImageManager.deleteFile(context, copied) }
                }
                for (fontName in newlyCopiedFonts) {
                    runCatching { File(StudioFontManager.fontsDir(context), fontName).delete() }
                }
                // 仅清理本次导入新建的槽位；覆盖已有槽位时由 saveCurrentToSlot 自身负责回滚，不删除旧槽位。
                createdSavedSlotId?.let { slotId -> runCatching { deleteSavedSlot(context, slotId) } }
                throw t
            } finally {
                customBgRollback?.cleanup()
            }
        } finally {
            preview.stagingDir.deleteRecursively()
        }
        }
    }

    internal fun uniqueImportedLayoutName(baseName: String, existingNames: Set<String>): String {
        val clean = baseName.trim().take(32).ifEmpty { "导入的布局" }
        if (clean !in existingNames) return clean
        var n = 2
        while (n < 1000) {
            val suffix = " $n"
            val candidate = clean.take(32 - suffix.length).trimEnd() + suffix
            if (candidate !in existingNames) return candidate
            n++
        }
        return clean.take(24) + "_" + (System.currentTimeMillis() % 100000)
    }

    fun discardPreview(preview: SkinImportPreview?) {
        preview?.stagingDir?.deleteRecursively()
    }

    private fun savedSlotsDir(context: Context): File =
        File(context.filesDir, "studio_saved_skins").apply { mkdirs() }

    private fun slotZipFile(context: Context, slotId: String): File =
        File(savedSlotsDir(context), "slot_${sanitizeSlotId(slotId)}.zip")

    private fun slotMetaFile(context: Context, slotId: String): File =
        File(savedSlotsDir(context), "slot_${sanitizeSlotId(slotId)}.meta.json")

    private fun sanitizeSlotId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(40).ifEmpty { "s${System.currentTimeMillis()}" }

    @Volatile private var cachedSavedSlots: List<SavedSkinSlot>? = null
    internal val savedSlotsRevision = MutableStateFlow(0)

    /** 读取最近一次枚举好的本地皮肤槽位摘要，供皮肤面板首帧零转圈直接渲染。 */
    fun peekCachedSavedSlots(): List<SavedSkinSlot>? = cachedSavedSlots

    fun invalidateSavedSlotsCache() {
        cachedSavedSlots = null
        savedSlotsRevision.value += 1
    }

    /** 列出所有应用内本地皮肤保存位（按最近保存倒序）。 */
    fun listSavedSlots(context: Context): List<SavedSkinSlot> {
        val dir = savedSlotsDir(context)
        val metas = dir.listFiles { f -> f.isFile && f.name.startsWith("slot_") && f.name.endsWith(".meta.json") }
            .orEmpty()
        val list = metas.mapNotNull { metaFile ->
            runCatching {
                val parsed = SavedSkinSlot.fromMetaJson(JSONObject(metaFile.readText(Charsets.UTF_8))) ?: return@mapNotNull null
                val zip = slotZipFile(context, parsed.id)
                if (!zip.isFile) null else parsed.copy(sizeBytes = zip.length())
            }.getOrNull()
        }.sortedByDescending { it.updatedAtMs }
        cachedSavedSlots = list
        return list
    }

    /** 合并第二排留白设置：增量几何导入按作用域与左右侧合并，完整换肤/槽位恢复按整表替换。 */
    internal fun mergeRow2GapSettings(
        current: KeyCustomStyleConfig,
        incoming: KeyCustomStyleConfig,
        replaceAll: Boolean,
    ): Triple<String?, String?, Map<String, Row2GapOverride>> {
        if (replaceAll) {
            return Triple(incoming.row2LeftGapMode, incoming.row2RightGapMode, incoming.scopedRow2Gaps)
        }
        val mergedScoped = current.scopedRow2Gaps.toMutableMap()
        incoming.scopedRow2Gaps.forEach { (scope, inc) ->
            val prev = mergedScoped[scope]
            val merged = Row2GapOverride(
                left = inc.left ?: prev?.left,
                right = inc.right ?: prev?.right,
            )
            if (!merged.isEmpty) mergedScoped[scope] = merged
        }
        return Triple(
            incoming.row2LeftGapMode ?: current.row2LeftGapMode,
            incoming.row2RightGapMode ?: current.row2RightGapMode,
            mergedScoped,
        )
    }

    /** 将当前键盘外观、配色、贴图、圆角与字体保存到本地皮肤槽位（支持新建或覆盖）。 */
    fun saveCurrentToSlot(
        context: Context,
        style: KeyCustomStyleConfig,
        slotName: String,
        overwriteSlotId: String? = null,
        markActive: Boolean = true,
        requireCompleteCustomBg: Boolean = false,
    ): Result<SavedSkinSlot> = runCatching {
        val cleanName = slotName.trim().ifEmpty { "我的皮肤" }.take(32)
        val id = overwriteSlotId?.let(::sanitizeSlotId) ?: "skin_${System.currentTimeMillis()}"
        val zipFile = slotZipFile(context, id)
        val tmpZip = File(zipFile.parentFile, "${zipFile.name}.tmp")
        val metaFile = slotMetaFile(context, id)
        val tmpMeta = File(metaFile.parentFile, "${metaFile.name}.tmp")
        val zipBackup = File(zipFile.parentFile, "${zipFile.name}.prev")
        val appearance = SkinPackageAppearance.captureCurrent(context, requireCompleteCustomBg = requireCompleteCustomBg)
        val voicePadSkin = VoicePadSkinPackage.captureCurrent(context).takeUnless { it.isEmpty }
        val options = SkinExportOptions(
            skinName = cleanName,
            includeStyle = true,
            includeAppearance = true,
            includeGeometry = true,
            includeFonts = referencedFontNames(style).isNotEmpty(),
        )
        val slot: SavedSkinSlot
        try {
            tmpZip.outputStream().use { stream ->
                writePackageZip(
                    output = stream,
                    style = style,
                    appearance = appearance,
                    options = options,
                    resolveSkinFile = { resolveExportImageFile(context, it) },
                    resolveFontFile = { StudioFontManager.resolveFile(context, it) },
                    voicePadSkin = voicePadSkin,
                )
                stream.flush()
                runCatching { stream.fd.sync() }
            }
            // 发布前用正式读取器完整回读校验临时包（JSON、贴图尺寸、字体、预算上限），确保新包一定可打开再覆盖旧槽位。
            val verifyStage = File(context.cacheDir, "studio_skin_verify_${System.nanoTime()}").apply { mkdirs() }
            try {
                tmpZip.inputStream().use { verifyIn ->
                    inspectPackageZip(
                        input = verifyIn,
                        stagingDir = verifyStage,
                        verifyImage = { f ->
                            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(f.absolutePath, opts)
                            StudioSkinImageManager.isValidSkinImageBounds(opts.outWidth, opts.outHeight)
                        },
                        verifyFont = { f ->
                            runCatching { Typeface.createFromFile(f) != null }.getOrDefault(false)
                        },
                    )
                }
            } finally {
                verifyStage.deleteRecursively()
            }
            val stats = statsFromCounts(style, voicePadSkin, tmpZip.length())
            val baseScheme = appearance.themeId?.let { KeyboardThemes.getThemeById(it) } ?: KeyboardThemes.getThemeById(SettingsPreferences.getKeyboardTheme(context))
            val lightPal = style.lightPalette
            val darkPal = style.darkPalette
            slot = SavedSkinSlot(
                id = id,
                name = cleanName,
                updatedAtMs = System.currentTimeMillis(),
                sizeBytes = tmpZip.length(),
                imageCount = stats.first,
                fontCount = stats.second,
                themeId = appearance.themeId,
                lightBgArgb = lightPal.keyboardBgArgb ?: baseScheme.keyboardBgLight.toArgbCompat(),
                lightKeyBgArgb = lightPal.keyBgArgb ?: baseScheme.keyBgLight.toArgbCompat(),
                lightAccentArgb = lightPal.accentArgb ?: baseScheme.accentLight.toArgbCompat(),
                darkBgArgb = darkPal.keyboardBgArgb ?: baseScheme.keyboardBgDark.toArgbCompat(),
                darkKeyBgArgb = darkPal.keyBgArgb ?: baseScheme.keyBgDark.toArgbCompat(),
                darkAccentArgb = darkPal.accentArgb ?: baseScheme.accentDark.toArgbCompat(),
            )
            tmpMeta.outputStream().use { out ->
                out.write(slot.toMetaJson().toString(2).toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            val hadExistingZip = zipFile.isFile
            if (hadExistingZip) {
                zipBackup.delete()
                zipFile.copyTo(zipBackup, overwrite = true)
            }
            atomicReplaceFile(tmpZip, zipFile)
            try {
                atomicReplaceFile(tmpMeta, metaFile)
            } catch (t: Throwable) {
                if (hadExistingZip && zipBackup.isFile) {
                    runCatching { atomicReplaceFile(zipBackup, zipFile) }
                } else {
                    runCatching { zipFile.delete() }
                }
                throw t
            } finally {
                runCatching { zipBackup.delete() }
            }
        } catch (t: Throwable) {
            runCatching { tmpZip.delete() }
            runCatching { tmpMeta.delete() }
            runCatching { zipBackup.delete() }
            throw t
        }
        if (markActive) setActiveSavedSlotId(context, id)
        invalidateSavedSlotsCache()
        slot
    }

    /** 仅清空纯外观属性（调色、贴图、贴纸、编码外观、字体、圆角与共用开关），保留几何手感与按键文字习惯。 */
    internal fun resetSkinAppearanceFields(config: KeyCustomStyleConfig): KeyCustomStyleConfig =
        config.copy(
            globalCornerRadiusDp = null,
            lightSkins = emptyMap(),
            darkSkins = emptyMap(),
            lightPalette = StudioPaletteOverride(),
            darkPalette = StudioPaletteOverride(),
            typography = StudioTypographyConfig.EMPTY,
            skinImages = StudioSkinImagesConfig.EMPTY,
            stickers = emptyList(),
            transparentKeys = false,
            keyShadowEnabled = null,
            shareLightDarkSkin = false,
            sharedSkinBaseDark = false,
            dockedPreedit = StudioPreeditStyleConfig.EMPTY,
            floatingPreedit = StudioPreeditStyleConfig.EMPTY,
        ).withGeometryScope(null).let { it.copy(enabled = it.hasAnyOverride) }

    /** 一键还原默认外观：保留已保存的本地皮肤槽位、按键宽窄与行高、隐藏键、自定义文字、底部留白、悬浮语音球皮肤与自定义布局。 */
    fun resetAppearanceToDefaults(context: Context): Result<KeyCustomStyleConfig> = runCatching {
        synchronized(importLock) {
            val current = KeyCustomStyleStore.load(context)
            val prevVoicePad = FloatingVoicePadPreferences.read(context)
            val prevThemeId = SettingsPreferences.getKeyboardTheme(context)
            val prevVisualStyle = SettingsPreferences.getVisualStyle(context)
            val prevKeyShape = SettingsPreferences.getKeyShape(context)
            val prevFrosted = FrostedGlassPreferences.readProfiles(context)
            val prevLiquid = SettingsPreferences.glassLiquid(context)
            val prevLiquidStrength = SettingsPreferences.glassLiquidStrength(context)
            val prevActiveSlotId = getActiveSavedSlotId(context)
            val prevCornerHintOpacity = KeyboardInputPreferences.read(context).cornerHintOpacity
            val hasCustomBg = CustomImageTheme.hasImage(context) ||
                CustomImageTheme.darkImageSource(context) != null ||
                prevThemeId == CustomImageTheme.ID
            val bgRollback = if (hasCustomBg) {
                CustomImageTheme.captureRollbackSnapshot(context)
            } else {
                null
            }
            val oldImages = referencedSkinImageNames(current) + prevVoicePad.referencedSkinFiles()
            val resetConfig = resetSkinAppearanceFields(current)
            var savedStyle = false
            var savedPrefs = false
            var savedInputPrefs = false
            try {
                check(KeyCustomStyleStore.saveSync(context, resetConfig)) { "无法保存默认外观" }
                savedStyle = true
                if (hasCustomBg) {
                    CustomImageTheme.delete(context)
                }
                SettingsPreferences.setKeyboardTheme(context, SettingsPreferences.defaultKeyboardTheme)
                check(
                    SettingsPreferences.getPrefsPublic(context).edit()
                        .putString(SettingsPreferences.KEY_VISUAL_STYLE, VisualStyle.ORIGINAL.id)
                        .putString(SettingsPreferences.KEY_KEY_SHAPE, KeyShape.ROUNDED.id)
                        .remove(KEY_ACTIVE_SAVED_SLOT_ID)
                        .commit(),
                ) { "无法保存默认主题设置" }
                savedPrefs = true
                FrostedGlassPreferences.saveProfiles(context, prevFrosted.withEnabled(false))
                SettingsPreferences.setGlassLiquid(context, false)
                SettingsPreferences.setGlassLiquidStrength(context, LiquidGlassStrength.STANDARD.id)
                KeyboardInputPreferences.read(context).let { latest ->
                    latest.copy(appearance = latest.appearance.copy(cornerHintOpacity = 1f)).save(context)
                }
                savedInputPrefs = true

                // 所有偏好确认写入成功后再回收不再被引用的旧贴图（保留语音球皮肤引用）。
                val keepImages = referencedSkinImageNames(resetConfig) + prevVoicePad.referencedSkinFiles()
                for (obsolete in (oldImages - keepImages)) {
                    StudioSkinImageManager.deleteFile(context, obsolete)
                }
                StudioSkinImageManager.clearMemoryCache()

                val appGen = appearanceApplyGeneration.incrementAndGet()
                runOnMainThread {
                    if (appearanceApplyGeneration.get() == appGen) {
                        SettingsPreferences.setVisualStyle(context, VisualStyle.ORIGINAL)
                        SettingsPreferences.setKeyShape(context, KeyShape.ROUNDED)
                        KeyboardThemes.reload(context)
                    }
                }
                val fontGen = fontApplyGeneration.incrementAndGet()
                runOnMainThread {
                    if (fontApplyGeneration.get() == fontGen) {
                        AppFonts.setStudioFontOverride(
                            keyFontFile = null,
                            candidateFontFile = null,
                            commentFontFile = null,
                            keyLabelFontFile = null,
                            forceReload = true,
                        )
                    }
                }
                resetConfig
            } catch (t: Throwable) {
                if (savedStyle) runCatching { KeyCustomStyleStore.saveSync(context, current) }
                if (bgRollback != null) {
                    runCatching { CustomImageTheme.restoreRollbackSnapshot(context, bgRollback) }
                }
                if (savedPrefs) {
                    runCatching { SettingsPreferences.setKeyboardTheme(context, prevThemeId) }
                    runCatching {
                        val editor = SettingsPreferences.getPrefsPublic(context).edit()
                            .putString(SettingsPreferences.KEY_VISUAL_STYLE, prevVisualStyle.id)
                            .putString(SettingsPreferences.KEY_KEY_SHAPE, prevKeyShape.id)
                        if (prevActiveSlotId != null) editor.putString(KEY_ACTIVE_SAVED_SLOT_ID, prevActiveSlotId)
                        else editor.remove(KEY_ACTIVE_SAVED_SLOT_ID)
                        editor.commit()
                    }
                    runCatching { FrostedGlassPreferences.saveProfiles(context, prevFrosted) }
                    runCatching { SettingsPreferences.setGlassLiquid(context, prevLiquid) }
                    runCatching { SettingsPreferences.setGlassLiquidStrength(context, prevLiquidStrength) }
                }
                if (savedInputPrefs) {
                    runCatching {
                        KeyboardInputPreferences.read(context).let { latest ->
                            latest.copy(appearance = latest.appearance.copy(cornerHintOpacity = prevCornerHintOpacity))
                                .save(context)
                        }
                    }
                }
                throw t
            } finally {
                bgRollback?.cleanup()
            }
        }
    }

    private const val KEY_ACTIVE_SAVED_SLOT_ID = "studio_active_saved_skin_slot_id"

    fun getActiveSavedSlotId(context: Context): String? =
        SettingsPreferences.getPrefsPublic(context).getString(KEY_ACTIVE_SAVED_SLOT_ID, null)
            ?.takeIf { it.isNotBlank() }

    fun setActiveSavedSlotId(context: Context, slotId: String?) {
        val editor = SettingsPreferences.getPrefsPublic(context).edit()
        if (slotId.isNullOrBlank()) editor.remove(KEY_ACTIVE_SAVED_SLOT_ID)
        else editor.putString(KEY_ACTIVE_SAVED_SLOT_ID, slotId)
        editor.apply()
    }

    /** 直接套用本地保存的皮肤槽位（供键盘内快速切换面板调用，无需先打开设置页）。 */
    fun applySavedSlot(context: Context, slotId: String): Result<SkinApplyResult> {
        val inspected = inspectSavedSlot(context, slotId).getOrElse { return Result.failure(it) }
        return try {
            applyImportedPackageDetailed(
                context = context,
                preview = inspected,
                options = SkinImportOptions(
                    applyStyle = true,
                    applyAppearance = true,
                    applyBottomLift = false,
                    applyGeometry = true,
                    applyFonts = true,
                    applyCustomLayouts = false,
                    preserveLocalKeyHabits = false,
                ),
            ).onSuccess {
                setActiveSavedSlotId(context, slotId)
            }
        } finally {
            discardPreview(inspected)
        }
    }

    private fun androidx.compose.ui.graphics.Color.toArgbCompat(): Int {
        val a = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        val r = (red * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (green * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = (blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun statsFromCounts(
        style: KeyCustomStyleConfig,
        voicePadSkin: VoicePadSkinPackage? = null,
        @Suppress("UNUSED_PARAMETER") bytes: Long,
    ): Pair<Int, Int> =
        (referencedSkinImageNames(style) + voicePadSkin?.referencedImageNames().orEmpty()).size to referencedFontNames(style).size

    /** 解包本地保存槽位，供可视化预览界面展示或套用。 */
    fun inspectSavedSlot(context: Context, slotId: String): Result<SkinImportPreview> = runCatching {
        val zipFile = slotZipFile(context, slotId)
        require(zipFile.isFile) { "该本地皮肤槽位不存在或已被删除" }
        val stagingRoot = File(context.cacheDir, "studio_skin_import").apply { mkdirs() }
        stagingRoot.listFiles()?.filter { it.isDirectory && System.currentTimeMillis() - it.lastModified() > 30 * 60_000L }
            ?.forEach { it.deleteRecursively() }
        val staging = File(stagingRoot, "slot_${System.nanoTime()}").apply { mkdirs() }
        try {
            val preview = zipFile.inputStream().use { input ->
                inspectPackageZip(
                    input = input,
                    stagingDir = staging,
                    verifyImage = { f ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                        StudioSkinImageManager.isValidSkinImageBounds(opts.outWidth, opts.outHeight)
                    },
                    verifyFont = { f ->
                        runCatching { Typeface.createFromFile(f) != null }.getOrDefault(false)
                    },
                )
            }
            val metaName = runCatching {
                SavedSkinSlot.fromMetaJson(JSONObject(slotMetaFile(context, slotId).readText(Charsets.UTF_8)))?.name
            }.getOrNull()
            if (!metaName.isNullOrBlank()) preview.copy(skinName = metaName) else preview
        } catch (e: Throwable) {
            staging.deleteRecursively()
            throw e
        }
    }

    fun renameSavedSlot(context: Context, slotId: String, newName: String): Result<SavedSkinSlot> = runCatching {
        val clean = newName.trim().take(32)
        require(clean.isNotEmpty()) { "皮肤名称不能为空" }
        val metaFile = slotMetaFile(context, slotId)
        require(metaFile.isFile) { "槽位不存在" }
        val old = SavedSkinSlot.fromMetaJson(JSONObject(metaFile.readText(Charsets.UTF_8))) ?: error("槽位数据损坏")
        val updated = old.copy(name = clean, updatedAtMs = System.currentTimeMillis())
        val tmpMeta = File(metaFile.parentFile, "${metaFile.name}.tmp")
        try {
            tmpMeta.outputStream().use { out ->
                out.write(updated.toMetaJson().toString(2).toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            atomicReplaceFile(tmpMeta, metaFile)
        } catch (t: Throwable) {
            tmpMeta.delete()
            throw t
        }
        invalidateSavedSlotsCache()
        updated
    }

    fun deleteSavedSlot(context: Context, slotId: String): Boolean {
        val zipFile = slotZipFile(context, slotId)
        val metaFile = slotMetaFile(context, slotId)
        if (zipFile.exists()) zipFile.delete()
        if (metaFile.exists()) metaFile.delete()
        if (getActiveSavedSlotId(context) == slotId && !zipFile.exists() && !metaFile.exists()) {
            setActiveSavedSlotId(context, null)
        }
        invalidateSavedSlotsCache()
        return !zipFile.exists() && !metaFile.exists()
    }

    fun shareSavedSlot(context: Context, slot: SavedSkinSlot): Result<Uri> = runCatching {
        val src = slotZipFile(context, slot.id)
        require(src.isFile) { "该本地皮肤文件不存在" }
        val shareDir = File(context.cacheDir, "stats_share").apply { mkdirs() }
        clearSharedPackages(shareDir)
        val dst = File(shareDir, suggestedFileName(slot.name))
        src.copyTo(dst, overwrite = true)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dst)
    }

    internal fun referencedSkinImageNames(style: KeyCustomStyleConfig): Set<String> = linkedSetOf<String>().apply {
        val s = style.skinImages
        listOf(
            s.unifiedKeyOverlayLightFile,
            s.unifiedKeyOverlayDarkFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
        style.lightSkins.values.forEach { it.imageFile?.trim()?.takeIf { n -> n.isNotEmpty() }?.let(::add) }
        style.darkSkins.values.forEach { it.imageFile?.trim()?.takeIf { n -> n.isNotEmpty() }?.let(::add) }
        listOf(
            style.dockedPreedit.bgImageLightFile,
            style.dockedPreedit.bgImageDarkFile,
            style.floatingPreedit.bgImageLightFile,
            style.floatingPreedit.bgImageDarkFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
        style.stickers.forEach { st -> st.imageFile.trim().takeIf { it.isNotEmpty() }?.let(::add) }
    }

    /** 仅当贴图既不被主键盘也不被悬浮语音球引用时才删除文件，避免共享去重资产被误删。 */
    internal fun deleteSkinImageIfUnused(context: Context, style: KeyCustomStyleConfig, fileName: String?) {
        val clean = fileName?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val inUse = clean in referencedSkinImageNames(style) ||
            clean in FloatingVoicePadPreferences.read(context).referencedSkinFiles()
        if (!inUse) StudioSkinImageManager.deleteFile(context, clean)
    }

    internal fun referencedFontNames(style: KeyCustomStyleConfig): Set<String> = linkedSetOf<String>().apply {
        val t = style.typography
        listOf(
            t.globalFontFile,
            t.keyFontFile,
            t.keyLabelFontFile,
            t.candidateFontFile,
            t.commentFontFile,
            style.dockedPreedit.fontFile,
            style.floatingPreedit.fontFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
    }

    private fun remapPreedit(
        p: StudioPreeditStyleConfig,
        includeFonts: Boolean,
        mapSkin: (String) -> String?,
        mapFont: (String) -> String?,
        fallbackFont: String? = null,
    ): StudioPreeditStyleConfig = p.copy(
        bgImageLightFile = p.bgImageLightFile?.let(mapSkin),
        bgImageDarkFile = p.bgImageDarkFile?.let(mapSkin),
        fontFile = if (includeFonts) p.fontFile?.let(mapFont) else fallbackFont,
    )

    private fun remapStickers(
        stickers: List<StudioStickerItem>,
        map: (String) -> String?,
    ): List<StudioStickerItem> = stickers.mapNotNull { st ->
        val mapped = map(st.imageFile) ?: return@mapNotNull null
        st.copy(imageFile = mapped).normalized()
    }

    private fun remapSkinImages(s: StudioSkinImagesConfig, map: (String) -> String?): StudioSkinImagesConfig = s.copy(
        unifiedKeyOverlayLightFile = s.unifiedKeyOverlayLightFile?.let(map),
        unifiedKeyOverlayDarkFile = s.unifiedKeyOverlayDarkFile?.let(map),
    )

    private fun remapKeySkins(
        skins: Map<String, KeySkinOverride>,
        map: (String) -> String?,
    ): Map<String, KeySkinOverride> = buildMap {
        for ((k, v) in skins) {
            val mapped = v.copy(imageFile = v.imageFile?.let(map))
            if (!mapped.isEmpty) put(k, mapped)
        }
    }

    private fun remapTypographyFonts(
        t: StudioTypographyConfig,
        map: (String) -> String?,
    ): StudioTypographyConfig = t.copy(
        globalFontFile = t.globalFontFile?.let(map),
        keyFontFile = t.keyFontFile?.let(map),
        keyLabelFontFile = t.keyLabelFontFile?.let(map),
        candidateFontFile = t.candidateFontFile?.let(map),
        commentFontFile = t.commentFontFile?.let(map),
    )

    private fun sanitizeLeafName(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || '/' in trimmed || '\\' in trimmed || ".." in trimmed || trimmed == ".") return null
        return trimmed
    }

    private fun writeJsonEntry(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun writeFileEntry(zip: ZipOutputStream, entryName: String, file: File) {
        zip.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { input -> input.copyTo(zip, bufferSize = 16 * 1024) }
        zip.closeEntry()
    }

    private fun readLimited(input: InputStream, maxSingle: Long, currentTotal: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var readTotal = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            readTotal += n
            require(readTotal <= maxSingle && currentTotal + readTotal <= MAX_TOTAL_BYTES) {
                "皮肤包体积超出安全上限"
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun copyLimited(input: InputStream, dest: File, maxSingle: Long, currentTotal: Long): Long {
        val buf = ByteArray(16 * 1024)
        var readTotal = 0L
        dest.outputStream().use { out ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                readTotal += n
                require(readTotal <= maxSingle && currentTotal + readTotal <= MAX_TOTAL_BYTES) {
                    "皮肤包内单个资源体积超出安全上限"
                }
                out.write(buf, 0, n)
            }
            out.fd.sync()
        }
        return readTotal
    }
}
