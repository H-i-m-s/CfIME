package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.SavedSkinSlot
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SkinExportStats
import com.kingzcheung.xime.settings.SkinImportOptions
import com.kingzcheung.xime.settings.SkinImportPreview
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.LocalUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.UnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.drawKeyCapSkinImage
import com.kingzcheung.xime.ui.keyboard.drawStudioSticker
import com.kingzcheung.xime.ui.keyboard.registerUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 皮肤包的导入前预览、本地皮肤保存位卡片（摘自 Cj ui/settings/StudioSkinPreviewAndSlots.kt，全文件）。
 * 深色预览时若包内启用了深色独立背景图且带图，则取深色图，否则沿用主背景图；
 * 深浅共用皮肤集时遮罩仍按生效的那一套取 light / dark。
 */
@Composable
private fun rememberStagedSkinBitmap(stagingDir: File, fileName: String?): ImageBitmap? {
    return remember(stagingDir.absolutePath, fileName) {
        if (fileName.isNullOrBlank()) return@remember null
        val file = File(File(stagingDir, "skins"), fileName)
        if (!file.isFile) return@remember null
        runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
    }
}

/**
 * 皮肤包可视化键盘预览卡片（支持一键切换浅色/深色预览）。
 * 直接读取暂存包内的配色、圆角、基础主题与贴图，在导入外部皮肤包和查看本地槽位时共用。
 */
@Composable
internal fun SkinPackageVisualPreviewCard(
    preview: SkinImportPreview,
    initialDark: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var previewDark by remember(preview.stagingDir.absolutePath, initialDark) { mutableStateOf(initialDark) }
    val baseScheme = remember(preview.appearance?.themeId) {
        val id = preview.appearance?.themeId
        if (!id.isNullOrBlank()) KeyboardThemes.getThemeById(id) else KeyboardThemes.themes.first()
    }
    val palette = preview.style.paletteFor(previewDark)
    val bgColor = palette.keyboardBgArgb?.let(::Color) ?: if (previewDark) baseScheme.keyboardBgDark else baseScheme.keyboardBgLight
    val keyBgColor = palette.keyBgArgb?.let(::Color) ?: if (previewDark) baseScheme.keyBgDark else baseScheme.keyBgLight
    val keyTextColor = palette.keyTextArgb?.let(::Color) ?: if (previewDark) baseScheme.keyTextColorDark else baseScheme.keyTextColorLight
    val specialBgColor = palette.functionKeyBgArgb?.let(::Color) ?: if (previewDark) baseScheme.specialKeyDark else baseScheme.specialKeyLight
    val specialTextColor = palette.functionKeyTextArgb?.let(::Color) ?: (if (previewDark) baseScheme.specialKeyTextColorDark else baseScheme.specialKeyTextColorLight) ?: keyTextColor
    val enterBgColor = palette.enterKeyBgArgb?.let(::Color) ?: (if (previewDark) baseScheme.enterKeyDark else baseScheme.enterKeyLight) ?: if (previewDark) baseScheme.accentDark else baseScheme.accentLight
    val neutralUiPalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(previewDark)
    val candBgColor = palette.candidateBarBgArgb?.let(::Color) ?: if (previewDark) baseScheme.candidateBarBgDark else baseScheme.candidateBarBgLight
    val candTextColor = palette.candidateTextArgb?.let(::Color) ?: neutralUiPalette.candidateText
    val candSelectedTextColor = palette.candidateSelectedTextArgb?.let(::Color) ?: neutralUiPalette.selectedText

    val effectiveDark = preview.style.effectiveSkinDark(previewDark)
    val bgFile = preview.appearance?.let { app ->
        if (effectiveDark && app.customBgDarkSeparate == true) app.customBgDarkFile ?: app.customBgLightFile
        else app.customBgLightFile
    }
    val bgImg = rememberStagedSkinBitmap(preview.stagingDir, bgFile)
    val bgVeil = preview.appearance?.let { app ->
        (if (effectiveDark) app.customBgVeilDark else app.customBgVeilLight)?.coerceIn(0f, 0.9f)
    } ?: 0f
    val unifiedOverlayImg = rememberStagedSkinBitmap(
        preview.stagingDir,
        preview.style.resolveUnifiedKeyOverlayFile(previewDark),
    )
    val unifiedOverlayAlpha = preview.style.resolveUnifiedKeyOverlayAlpha()
    val overlayHost = remember { UnifiedKeyOverlayHost() }
    val keyCorner = (preview.style.globalCornerRadiusDp ?: 7f).coerceIn(0f, KeyCustomStyleConfig.MAX_CORNER_DP).dp
    val transparentKeys = preview.style.isTransparentKeysActive

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("皮肤效果预览", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsChoiceChip(selected = !previewDark, onClick = { previewDark = false }, label = "浅色")
                SettingsChoiceChip(selected = previewDark, onClick = { previewDark = true }, label = "深色")
            }
        }

        val useSchemeBg = palette.keyboardBgArgb == null && bgImg == null && baseScheme.keyboardBackground != null
        val candTransparent = palette.candidateBarBgArgb == null && (bgImg != null || useSchemeBg)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = bgColor,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (useSchemeBg) {
                            Modifier.keyboardBackground(
                                baseScheme.keyboardBackground,
                                previewDark,
                                bgColor,
                                frostedGlass = FrostedGlassConfig(enabled = false),
                            )
                        } else Modifier,
                    ),
            ) {
                if (bgImg != null) {
                    Image(
                        bitmap = bgImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    if (bgVeil > 0.01f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background((if (previewDark) Color.Black else Color.White).copy(alpha = bgVeil.coerceIn(0f, 0.85f))),
                        )
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    @Composable
                    fun PreviewKey(
                        keyId: String,
                        label: String,
                        defaultBg: Color,
                        defaultFg: Color,
                        isFn: Boolean,
                        modifier: Modifier,
                    ) {
                        val baseBg = if (transparentKeys) Color.Transparent else defaultBg
                        val resolved = preview.style.resolveSkinColors(keyId, previewDark, baseBg, defaultFg, isFunctionKey = isFn)
                        val perKeyImgFile = preview.style.resolveKeyImageFile(keyId, previewDark)
                        val perKeyImg = rememberStagedSkinBitmap(preview.stagingDir, perKeyImgFile)
                        val perKeyImgAlpha = preview.style.resolveKeyImageAlpha(keyId, previewDark)
                        val perKeyImgCrop = preview.style.resolveKeyImageCrop(keyId, previewDark)
                        val keyUnifiedImg = if (preview.style.shouldDrawUnifiedOverlayForKey(keyId, previewDark)) unifiedOverlayImg else null
                        val keyUnifiedCrop = preview.style.resolveUnifiedKeyOverlayCrop(previewDark, keyId)
                        val layeredBg = preview.style.resolveUnifiedLayeredSingleKeyBg(keyId, previewDark, baseBg)
                        val effectiveFg = resolved?.second ?: defaultFg
                        MiniPreviewKey(
                            label = label,
                            bg = resolved?.first ?: baseBg,
                            fg = effectiveFg,
                            unifiedOverlayImg = keyUnifiedImg,
                            unifiedOverlayAlpha = unifiedOverlayAlpha,
                            unifiedOverlayCrop = keyUnifiedCrop,
                            singleImg = perKeyImg,
                            singleImgAlpha = perKeyImgAlpha,
                            singleImgCrop = perKeyImgCrop,
                            singleKeyBgOverlay = layeredBg,
                            corner = preview.style.resolveCornerRadius(keyId, keyCorner),
                            modifier = modifier,
                        )
                    }

                    // 候选栏预览条
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (candTransparent) Color.Transparent else candBgColor)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("预览", color = candSelectedTextColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("皮肤", color = candTextColor, fontSize = 11.sp, maxLines = 1)
                        Text("效果", color = candTextColor.copy(alpha = 0.82f), fontSize = 11.sp, maxLines = 1)
                        Text("配色", color = candTextColor.copy(alpha = 0.72f), fontSize = 11.sp, maxLines = 1)
                    }

                    // 3 排字母 + 底排功能键（共享同一套整图覆盖按键皮肤坐标系）
                    CompositionLocalProvider(LocalUnifiedKeyOverlayHost provides overlayHost) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .registerUnifiedKeyOverlayHost(overlayHost),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val rows = listOf(
                                listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
                                listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
                                listOf("Z", "X", "C", "V", "B", "N", "M"),
                            )
                            val row2LeftGap = preview.style.effectiveRow2LeftGapMode()
                            val row2RightGap = preview.style.effectiveRow2RightGapMode()
                            rows.forEachIndexed { rIdx, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(26.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (rIdx == 1 && row2LeftGap == KeyCustomStyleConfig.ROW2_GAP_KEEP) Spacer(Modifier.weight(0.5f))
                                    if (rIdx == 2) {
                                        PreviewKey("shift", "⇧", specialBgColor, specialTextColor, true, Modifier.weight(1.5f).fillMaxHeight())
                                    }
                                    row.forEachIndexed { cIdx, ch ->
                                        val w = when {
                                            rIdx == 1 && cIdx == 0 && row2LeftGap == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> 1.5f
                                            rIdx == 1 && cIdx == row.lastIndex && row2RightGap == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> 1.5f
                                            else -> 1f
                                        }
                                        PreviewKey(ch.lowercase(), ch, keyBgColor, keyTextColor, false, Modifier.weight(w).fillMaxHeight())
                                    }
                                    if (rIdx == 1 && row2RightGap == KeyCustomStyleConfig.ROW2_GAP_KEEP) Spacer(Modifier.weight(0.5f))
                                    if (rIdx == 2) {
                                        val delLabel = when {
                                            preview.style.showDeleteIcon -> "⌫"
                                            else -> preview.style.customDeleteLabel?.takeIf { it.isNotEmpty() } ?: "清空"
                                        }
                                        PreviewKey(
                                            keyId = "delete",
                                            label = delLabel,
                                            defaultBg = specialBgColor,
                                            defaultFg = specialTextColor,
                                            isFn = true,
                                            modifier = Modifier.weight(1.5f).fillMaxHeight(),
                                        )
                                    }
                                }
                            }

                            // 底排功能键与空格预览
                            Row(
                                modifier = Modifier.fillMaxWidth().height(26.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                val spaceLabel = preview.style.customSpaceLabel?.takeIf { it.isNotEmpty() }
                                    ?: if (preview.style.showSpaceIcon) "␣" else "空格"
                                PreviewKey("symbol", preview.style.resolvedSymbolLabel(), specialBgColor, specialTextColor, true, Modifier.weight(1.3f).fillMaxHeight())
                                PreviewKey("number", preview.style.resolvedNumberLabel(), specialBgColor, specialTextColor, true, Modifier.weight(1.2f).fillMaxHeight())
                                PreviewKey(
                                    keyId = "space",
                                    label = spaceLabel,
                                    defaultBg = keyBgColor,
                                    defaultFg = keyTextColor,
                                    isFn = false,
                                    modifier = Modifier.weight(4.5f).fillMaxHeight(),
                                )
                                PreviewKey("comma", "，", specialBgColor, specialTextColor, true, Modifier.weight(1.1f).fillMaxHeight())
                                PreviewKey("enter", "↵", enterBgColor, Color.White, true, Modifier.weight(1.9f).fillMaxHeight())
                            }
                        }
                    }
                }
                // 皮肤包内贴纸预览
                val previewStickers = preview.style.stickers.filter { it.enabled && it.imageFile.isNotBlank() }
                if (previewStickers.isNotEmpty()) {
                    val stagedStickers = previewStickers.map { it to rememberStagedSkinBitmap(preview.stagingDir, it.imageFile) }
                    androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                        for ((st, bmp) in stagedStickers) {
                            if (bmp != null) {
                                drawStudioSticker(st, bmp, size.width, size.height, 0f)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPreviewKey(
    label: String,
    bg: Color,
    fg: Color,
    unifiedOverlayImg: ImageBitmap?,
    unifiedOverlayAlpha: Float,
    unifiedOverlayCrop: com.kingzcheung.xime.settings.StudioImageCropTransform? = null,
    singleImg: ImageBitmap?,
    singleImgAlpha: Float,
    singleImgCrop: com.kingzcheung.xime.settings.StudioImageCropTransform? = null,
    singleKeyBgOverlay: Color? = null,
    corner: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .clip(com.kingzcheung.xime.ui.theme.keyCapShape(corner))
            .background(bg)
            .drawKeyCapSkinImage(
                unifiedOverlayImage = unifiedOverlayImg,
                unifiedOverlayAlpha = unifiedOverlayAlpha,
                singleKeyImage = singleImg,
                singleKeyAlpha = singleImgAlpha,
                singleKeyBgOverlay = singleKeyBgOverlay,
                unifiedOverlayCrop = unifiedOverlayCrop,
                singleKeyCrop = singleImgCrop,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 贴图配置页里的「皮肤包与本地保存位」区块：
 * 支持将当前配色/贴图/字体一键存入本地槽位、可视化预览后一键切换、重命名、覆盖、删除以及导出/导入外部 zip。
 */
@Composable
internal fun SavedSkinSlotsCard(
    context: Context,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    onExportSkin: (() -> Unit)?,
    onImportSkin: (() -> Unit)?,
    onAppliedSlot: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var slotsRev by remember { mutableIntStateOf(0) }
    var slots by remember { mutableStateOf<List<SavedSkinSlot>>(emptyList()) }
    var saveDialogOpen by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    var overwriteConfirm by remember { mutableStateOf<SavedSkinSlot?>(null) }
    var busy by remember { mutableStateOf(false) }

    var previewingSlot by remember { mutableStateOf<SavedSkinSlot?>(null) }
    var slotPreview by remember { mutableStateOf<SkinImportPreview?>(null) }
    var renameTarget by remember { mutableStateOf<SavedSkinSlot?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<SavedSkinSlot?>(null) }
    var resetDialogOpen by remember { mutableStateOf(false) }
    val slotsRevision by StudioSkinPackageManager.savedSlotsRevision.collectAsState()

    LaunchedEffect(slotsRev, slotsRevision) {
        slots = withContext(Dispatchers.IO) { StudioSkinPackageManager.listSavedSlots(context) }
    }
    DisposableEffect(Unit) {
        onDispose {
            StudioSkinPackageManager.discardPreview(slotPreview)
        }
    }

    fun openSlotPreview(slot: SavedSkinSlot) {
        if (busy) return
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.inspectSavedSlot(context, slot.id) }
            busy = false
            res.onSuccess { p ->
                StudioSkinPackageManager.discardPreview(slotPreview)
                previewingSlot = slot
                slotPreview = p
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取皮肤预览失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().settingsSearchAnchor("本地皮肤保存位", bleed = 4.dp, bleedVertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("皮肤包与本地保存位", style = MaterialTheme.typography.labelLarge)
                    TextButton(
                        enabled = !busy,
                        onClick = { resetDialogOpen = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) { Text("还原默认外观", fontSize = 12.sp) }
                }
                Text(
                    "可将当前调色、贴图与圆角保存到本机槽位随时预览切换，或导出分享给他人。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    enabled = !busy,
                    onClick = {
                        saveName = "我的皮肤 ${slots.size + 1}"
                        saveDialogOpen = true
                    },
                    modifier = Modifier.weight(1.1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Outlined.Save, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("保存当前", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (onImportSkin != null) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = onImportSkin,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text("导入包", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (onExportSkin != null) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = onExportSkin,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text("导出分享", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (slots.isEmpty()) {
                Text(
                    "暂无本地保存位。点击「保存当前」即可将当前配色和贴图存为一套方案。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text("本地皮肤槽位（${slots.size}）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    slots.forEach { slot ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !busy) { openSlotPreview(slot) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                // 双色缩略色卡（浅色 + 深色背景与主色点）
                                SkinSlotSwatchBadge(slot)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        slot.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val timeStr = if (slot.updatedAtMs > 0L) dateFmt.format(Date(slot.updatedAtMs)) else ""
                                    val sizeStr = SkinExportStats.formatBytes(slot.sizeBytes)
                                    val extra = buildList {
                                        if (slot.imageCount > 0) add("${slot.imageCount}图")
                                        if (slot.fontCount > 0) add("${slot.fontCount}字体")
                                        add(sizeStr)
                                        if (timeStr.isNotEmpty()) add(timeStr)
                                    }.joinToString(" / ")
                                    Text(
                                        extra,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { openSlotPreview(slot) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Outlined.Visibility, "预览并应用", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (saveDialogOpen) {
        AlertDialog(
            onDismissRequest = { if (!busy) saveDialogOpen = false },
            title = { Text("保存到本地皮肤位") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it.take(32) },
                        label = { Text("皮肤名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "保存内容含配色、贴图、圆角、字体与静态背景；隐藏键、底部留白及 GIF/轮播背景保持本机习惯，切槽时不覆盖。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (slots.isNotEmpty()) {
                        Text(
                            "点选下方槽位可直接覆盖更新：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            slots.chunked(2).forEach { rowSlots ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowSlots.forEach { existing ->
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable(enabled = !busy) {
                                                    saveName = existing.name
                                                    overwriteConfirm = existing
                                                },
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                SkinSlotSwatchBadge(existing)
                                                Text(
                                                    existing.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                    if (rowSlots.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        val name = saveName.trim().ifEmpty { "我的皮肤" }
                        saveDialogOpen = false
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                StudioSkinPackageManager.saveCurrentToSlot(context, customStyle, slotName = name, overwriteSlotId = null)
                            }
                            busy = false
                            res.onSuccess {
                                slotsRev++
                                Toast.makeText(context, "已保存到「${it.name}」", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "保存皮肤位失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { saveDialogOpen = false }) { Text("取消") } },
        )
    }

    val overwriting = overwriteConfirm
    if (overwriting != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) overwriteConfirm = null },
            title = { Text("覆盖本地皮肤位") },
            text = { Text("将用当前外观覆盖「${overwriting.name}」。") },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        val name = saveName.trim().ifEmpty { "我的皮肤" }
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                StudioSkinPackageManager.saveCurrentToSlot(context, customStyle, slotName = name, overwriteSlotId = overwriting.id)
                            }
                            busy = false
                            res.onSuccess {
                                slotsRev++
                                overwriteConfirm = null
                                saveDialogOpen = false
                                Toast.makeText(context, "已覆盖「${it.name}」", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "覆盖皮肤位失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) { Text("覆盖") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { overwriteConfirm = null }) { Text("取消") }
            },
        )
    }

    val activeSlot = previewingSlot
    val activePreview = slotPreview
    if (activeSlot != null && activePreview != null) {
        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    StudioSkinPackageManager.discardPreview(activePreview)
                    slotPreview = null
                    previewingSlot = null
                }
            },
            title = { Text("皮肤预览「${activeSlot.name}」") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SkinPackageVisualPreviewCard(preview = activePreview, initialDark = isDark)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                renameTarget = activeSlot
                                renameInput = activeSlot.name
                            },
                        ) {
                            Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("重命名")
                        }
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.shareSavedSlot(context, activeSlot) }
                                    busy = false
                                    res.onSuccess { uri ->
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/zip"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching { context.startActivity(Intent.createChooser(intent, "分享皮肤「${activeSlot.name}」")) }
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.message ?: "分享失败", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("分享")
                        }
                        TextButton(
                            enabled = !busy,
                            onClick = { deleteTarget = activeSlot },
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("删除")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                StudioSkinPackageManager.applyImportedPackageDetailed(
                                    context,
                                    activePreview,
                                    SkinImportOptions(
                                        applyStyle = true,
                                        applyAppearance = true,
                                        applyBottomLift = false,
                                        applyGeometry = true,
                                        applyFonts = true,
                                        applyCustomLayouts = false,
                                        preserveLocalKeyHabits = false,
                                    ),
                                )
                            }
                            busy = false
                            slotPreview = null
                            previewingSlot = null
                            res.onSuccess {
                                StudioSkinPackageManager.setActiveSavedSlotId(context, activeSlot.id)
                                onAppliedSlot()
                                Toast.makeText(context, "已切换到「${activeSlot.name}」", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "切换皮肤失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) { Text(if (busy) "切换中…" else "应用此皮肤") }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        StudioSkinPackageManager.discardPreview(activePreview)
                        slotPreview = null
                        previewingSlot = null
                    },
                ) { Text("关闭") }
            },
        )
    }

    val renaming = renameTarget
    if (renaming != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名皮肤位") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it.take(32) },
                    label = { Text("新名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = renaming
                    val nextName = renameInput.trim()
                    renameTarget = null
                    if (nextName.isEmpty()) return@Button
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.renameSavedSlot(context, target.id, nextName) }
                        res.onSuccess { updated ->
                            slotsRev++
                            if (previewingSlot?.id == updated.id) previewingSlot = updated
                            Toast.makeText(context, "已重命名为「${updated.name}」", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } },
        )
    }

    val deleting = deleteTarget
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除本地皮肤「${deleting.name}」？") },
            text = { Text("仅删除此本地保存位，不会影响当前正在使用的键盘皮肤。") },
            confirmButton = {
                Button(onClick = {
                    val target = deleting
                    deleteTarget = null
                    if (previewingSlot?.id == target.id) {
                        StudioSkinPackageManager.discardPreview(slotPreview)
                        slotPreview = null
                        previewingSlot = null
                    }
                    scope.launch {
                        withContext(Dispatchers.IO) { StudioSkinPackageManager.deleteSavedSlot(context, target.id) }
                        slotsRev++
                        Toast.makeText(context, "已删除「${target.name}」", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }

    if (resetDialogOpen) {
        val unsavedCustomLook = StudioSkinPackageManager.getActiveSavedSlotId(context) == null &&
            (customStyle.hasAnyOverride || SettingsPreferences.getKeyboardTheme(context) != SettingsPreferences.defaultKeyboardTheme)
        AlertDialog(
            onDismissRequest = { if (!busy) resetDialogOpen = false },
            title = { Text("还原默认外观？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("将清除当前配色与调色、背景图、单键与整图贴图、贴纸、编码区外观、自定义字体、角标透明度及圆角，恢复默认外观。")
                    Text(
                        "已保存的本地皮肤槽位、按键宽窄与行高、隐藏键、自定义按键文字、底部留白、悬浮语音球皮肤与自定义布局均会保留。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (unsavedCustomLook) {
                        Text(
                            "当前外观尚未保存到本地槽位，还原后无法撤销。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.resetAppearanceToDefaults(context) }
                            busy = false
                            resetDialogOpen = false
                            res.onSuccess {
                                onAppliedSlot()
                                Toast.makeText(context, "已还原默认外观", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "还原默认外观失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) { Text("还原", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { resetDialogOpen = false }) { Text("取消") } },
        )
    }
}

@Composable
internal fun SkinSlotSwatchBadge(slot: SavedSkinSlot) {
    val lightBg = slot.lightBgArgb?.let(::Color) ?: Color(0xFFECEFF3)
    val lightKey = slot.lightKeyBgArgb?.let(::Color) ?: Color.White
    val darkBg = slot.darkBgArgb?.let(::Color) ?: Color(0xFF1C1C1E)
    val darkKey = slot.darkKeyBgArgb?.let(::Color) ?: Color(0xFF2C2C2E)
    val accent = (slot.lightAccentArgb ?: slot.darkAccentArgb)?.let(::Color) ?: MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .size(width = 42.dp, height = 30.dp)
            .clip(RoundedCornerShape(8.dp)),
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxHeight().background(lightBg),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(lightKey))
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxHeight().background(darkBg),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
        }
    }
}
