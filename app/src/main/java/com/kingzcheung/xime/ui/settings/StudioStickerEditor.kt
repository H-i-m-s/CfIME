package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.ImageBitmap
import com.kingzcheung.xime.settings.KeyboardHeightProfiles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.StudioSkinImageManager
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.settings.StudioStickerItem
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import com.kingzcheung.xime.ui.keyboard.StudioStickerLayer
import com.kingzcheung.xime.ui.keyboard.resolveStickerBounds
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 视觉工坊：键盘装饰贴纸编辑器（方向 A）。
 * 支持多张 PNG/WebP 透明贴纸、键盘前/键盘后层级切换、上边沿超出 48dp 显示、画布直接拖拽定位与精调。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioStickerEditorCard(
    context: Context,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    var stickers by remember(customStyle.stickers) { mutableStateOf(customStyle.stickers) }
    var selectedId by remember { mutableStateOf<String?>(customStyle.stickers.lastOrNull()?.id) }
    var importing by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }

    LaunchedEffect(stickers) {
        if (stickers.isEmpty()) {
            selectedId = null
        } else if (selectedId == null || stickers.none { it.id == selectedId }) {
            selectedId = stickers.last().id
        }
    }

    fun persistStickers(next: List<StudioStickerItem>) {
        stickers = next
        KeyCustomStyleStore.save(context, customStyle.withStickers { next })
    }

    fun updateSelected(transform: (StudioStickerItem) -> StudioStickerItem) {
        val id = selectedId ?: return
        val next = stickers.map { if (it.id == id) transform(it).normalized() else it }
        persistStickers(next)
    }

    fun removeSticker(target: StudioStickerItem) {
        val next = stickers.filterNot { it.id == target.id }
        val updatedConfig = customStyle.withStickers { next }
        val stillUsed = target.imageFile in StudioSkinPackageManager.referencedSkinImageNames(updatedConfig)
        if (!stillUsed) {
            StudioSkinImageManager.deleteFile(context, target.imageFile)
        }
        stickers = next
        KeyCustomStyleStore.save(context, updatedConfig)
    }

    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (stickers.size >= StudioStickerItem.MAX_COUNT) {
            Toast.makeText(context, "最多同时添加 ${StudioStickerItem.MAX_COUNT} 张贴纸", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        importing = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                StudioSkinImageManager.importStickerImage(context, uri)
            }
            importing = false
            res.onSuccess { fileName ->
                val item = StudioStickerItem(
                    id = "st_${System.currentTimeMillis()}",
                    imageFile = fileName,
                    xFraction = 0.82f,
                    yFraction = 0.02f,
                    widthFraction = 0.24f,
                    behindKeys = false,
                    allowTopOverhang = true,
                )
                val next = stickers + item
                selectedId = item.id
                persistStickers(next)
                Toast.makeText(context, "已添加贴纸，可在预览框内直接拖动位置", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "导入贴纸失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().settingsSearchAnchor("键盘装饰贴纸", bleed = 4.dp, bleedVertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("键盘装饰贴纸（支持 PNG 透明图）", style = MaterialTheme.typography.labelLarge)
                Text(
                    "每张贴纸可独立设为「键盘后（不挡键字）」或「键盘前（触控穿透）」，并支持上边沿超出候选栏/键盘顶边最多 48dp，随本地皮肤槽位与皮肤包保存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    enabled = !importing && stickers.size < StudioStickerItem.MAX_COUNT,
                    onClick = {
                        runCatching { stickerPicker.launch(arrayOf("image/*")) }
                            .onFailure { Toast.makeText(context, "无法打开系统图片选择器", Toast.LENGTH_SHORT).show() }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (importing) "导入中…"
                        else "添加贴纸（${stickers.size}/${StudioStickerItem.MAX_COUNT}）",
                    )
                }
                if (stickers.isNotEmpty()) {
                    OutlinedButton(
                        enabled = !importing,
                        onClick = { confirmClearAll = true },
                    ) {
                        Text("清空")
                    }
                }
            }

            if (stickers.isNotEmpty()) {
                StickerInteractivePreviewCanvas(
                    context = context,
                    customStyle = customStyle,
                    isDark = isDark,
                    stickers = stickers,
                    selectedId = selectedId,
                    onSelect = { selectedId = it },
                    onLiveDrag = { id, dxFrac, dyFrac ->
                        stickers = stickers.map { st ->
                            if (st.id == id) {
                                st.copy(
                                    xFraction = st.xFraction + dxFrac,
                                    yFraction = st.yFraction + dyFrac,
                                ).normalized()
                            } else st
                        }
                    },
                    onDragEnd = { persistStickers(stickers) },
                )

                // 贴纸切换条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    stickers.forEachIndexed { idx, st ->
                        val isSelected = st.id == selectedId
                        val thumb = rememberStudioSkinImage(st.imageFile)
                        Surface(
                            modifier = Modifier.clickable { selectedId = st.id },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (isSelected) 1.5.dp else 0.75.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            alpha = if (st.enabled) 1f else 0.35f,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "贴纸 ${idx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            append(if (st.behindKeys) "键盘后" else "键盘前")
                                            if (!st.enabled) append(" 已隐藏")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    }
                }

                val selected = stickers.firstOrNull { it.id == selectedId }
                if (selected != null) {
                    val selectedIdx = stickers.indexOfFirst { it.id == selected.id }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // 层级：键盘后 / 键盘前
                    Text("显示层级", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsChoiceChip(
                            selected = selected.behindKeys,
                            onClick = { updateSelected { it.copy(behindKeys = true) } },
                            label = "键盘后（不挡键字）",
                            modifier = Modifier.weight(1f),
                        )
                        SettingsChoiceChip(
                            selected = !selected.behindKeys,
                            onClick = { updateSelected { it.copy(behindKeys = false) } },
                            label = "键盘前（浮于按键上方）",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    StudioSwitchRow(
                        title = "允许上边沿超出显示（最多 48dp）",
                        subtitle = "开启后贴纸可向上探出候选栏/键盘顶边做装饰，不顶高应用且触摸自动穿透",
                        checked = selected.allowTopOverhang,
                    ) { allow ->
                        updateSelected { it.copy(allowTopOverhang = allow) }
                    }

                    // 快捷位置与管理操作
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SettingsChoiceChip(
                            selected = false,
                            onClick = { updateSelected { it.copy(xFraction = 0.50f, yFraction = -0.02f, allowTopOverhang = true) } },
                            label = "顶边居中",
                        )
                        SettingsChoiceChip(
                            selected = false,
                            onClick = { updateSelected { it.copy(xFraction = 0.14f, yFraction = 0.00f, allowTopOverhang = true) } },
                            label = "左上角",
                        )
                        SettingsChoiceChip(
                            selected = false,
                            onClick = { updateSelected { it.copy(xFraction = 0.86f, yFraction = 0.00f, allowTopOverhang = true) } },
                            label = "右上角",
                        )
                        SettingsChoiceChip(
                            selected = false,
                            onClick = { updateSelected { it.copy(xFraction = 0.86f, yFraction = 0.82f) } },
                            label = "右下角",
                        )
                        SettingsChoiceChip(
                            selected = selected.flipX,
                            onClick = { updateSelected { it.copy(flipX = !it.flipX) } },
                            label = "水平翻转",
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { updateSelected { it.copy(enabled = !it.enabled) } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                if (selected.enabled) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (selected.enabled) "隐藏" else "显示", fontSize = 12.sp)
                        }
                        if (stickers.size > 1) {
                            OutlinedButton(
                                enabled = selectedIdx < stickers.lastIndex,
                                onClick = {
                                    if (selectedIdx in 0 until stickers.lastIndex) {
                                        val m = stickers.toMutableList()
                                        val cur = m.removeAt(selectedIdx)
                                        m.add(selectedIdx + 1, cur)
                                        persistStickers(m)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Outlined.ArrowUpward, "上移一层", modifier = Modifier.size(16.dp))
                            }
                            OutlinedButton(
                                enabled = selectedIdx > 0,
                                onClick = {
                                    if (selectedIdx > 0) {
                                        val m = stickers.toMutableList()
                                        val cur = m.removeAt(selectedIdx)
                                        m.add(selectedIdx - 1, cur)
                                        persistStickers(m)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Outlined.ArrowDownward, "下移一层", modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { removeSticker(selected) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("删除")
                        }
                    }

                    // 大小 / 旋转 / 不透明度 / 位置微调
                    StudioSliderRow(
                        title = "贴纸大小",
                        valueLabel = "${(selected.widthFraction * 100f).roundToInt()}%",
                        value = selected.widthFraction,
                        valueRange = StudioStickerItem.MIN_WIDTH_FRACTION..StudioStickerItem.MAX_WIDTH_FRACTION,
                        steps = 0,
                    ) { v ->
                        updateSelected { it.copy(widthFraction = (v * 100f).roundToInt() / 100f) }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.weight(1f)) {
                            StudioSliderRow(
                                title = "旋转角度",
                                valueLabel = "${selected.rotationDeg.roundToInt()}°",
                                value = selected.rotationDeg,
                                valueRange = -180f..180f,
                                steps = 0,
                            ) { v ->
                                val snapped = if (kotlin.math.abs(v) < 4f) 0f else v.roundToInt().toFloat()
                                updateSelected { it.copy(rotationDeg = snapped) }
                            }
                        }
                        if (kotlin.math.abs(selected.rotationDeg) >= 1f) {
                            TextButton(onClick = { updateSelected { it.copy(rotationDeg = 0f) } }) {
                                Text("回正")
                            }
                        }
                    }

                    StudioSliderRow(
                        title = "贴纸不透明度",
                        valueLabel = "${(selected.alpha * 100f).roundToInt()}%",
                        value = selected.alpha,
                        valueRange = StudioStickerItem.MIN_ALPHA..1f,
                        steps = 17,
                    ) { v ->
                        val snapped = (v * 20f).roundToInt() / 20f
                        updateSelected { it.copy(alpha = snapped) }
                    }

                    StudioSliderRow(
                        title = "横向位置",
                        valueLabel = "${(selected.xFraction * 100f).roundToInt()}%",
                        value = selected.xFraction,
                        valueRange = StudioStickerItem.MIN_X..StudioStickerItem.MAX_X,
                        steps = 0,
                    ) { v ->
                        updateSelected { it.copy(xFraction = (v * 100f).roundToInt() / 100f) }
                    }

                    StudioSliderRow(
                        title = "纵向位置（负值即探出顶边）",
                        valueLabel = "${(selected.yFraction * 100f).roundToInt()}%",
                        value = selected.yFraction,
                        valueRange = StudioStickerItem.MIN_Y..StudioStickerItem.MAX_Y,
                        steps = 0,
                    ) { v ->
                        updateSelected { it.copy(yFraction = (v * 100f).roundToInt() / 100f) }
                    }
                }
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清空全部装饰贴纸？") },
            text = { Text("将移除当前键盘上的全部 ${stickers.size} 张装饰贴纸。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    val oldFiles = stickers.map { it.imageFile }.toSet()
                    val updatedConfig = customStyle.withStickers { emptyList() }
                    val stillUsed = StudioSkinPackageManager.referencedSkinImageNames(updatedConfig)
                    for (file in oldFiles - stillUsed) {
                        StudioSkinImageManager.deleteFile(context, file)
                    }
                    stickers = emptyList()
                    selectedId = null
                    KeyCustomStyleStore.save(context, updatedConfig)
                }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun StickerInteractivePreviewCanvas(
    context: Context,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    stickers: List<StudioStickerItem>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onLiveDrag: (id: String, dxFraction: Float, dyFraction: Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val themeId = remember { SettingsPreferences.getKeyboardTheme(context) }
    val basePalette = remember(themeId, isDark) { resolveKeyboardPalette(themeId, isDark) }
    val pal = customStyle.paletteFor(isDark)
    val kbBg = pal.keyboardBgArgb?.let(::Color) ?: basePalette.background
    val keyBg = pal.keyBgArgb?.let(::Color) ?: basePalette.key
    val keyFg = pal.keyTextArgb?.let(::Color) ?: basePalette.text
    val fnBg = pal.functionKeyBgArgb?.let(::Color) ?: basePalette.function
    val accent = pal.accentArgb?.let(::Color) ?: basePalette.accent
    val transparentKeys = customStyle.transparentKeys
    val bgFile = remember(isDark, customStyle) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayFile(context, isDark)
    }
    val bgImg = rememberUnifiedBgFileBitmap(bgFile)
    val bgVeil = remember(isDark, customStyle) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayVeil(context, isDark)
    }
    val keyImgAlpha = customStyle.skinImages.keyImageAlpha.coerceIn(0.1f, 1f)
    val cfg = LocalConfiguration.current
    val realScreenW = cfg.screenWidthDp.coerceAtLeast(320).toFloat()
    val realScreenH = cfg.screenHeightDp.coerceAtLeast(480)
    val realKbHeightDp = remember(realScreenW, realScreenH) {
        KeyboardHeightProfiles.selected(context, floating = false, landscape = false, hostHeightDp = realScreenH).toFloat()
    }
    val realBottomPadDp = remember { SettingsPreferences.getKeyboardBottomPaddingDp(context).coerceAtLeast(0).toFloat() }
    val bottomBarBg = pal.bottomBarBgArgb?.let(::Color) ?: kbBg

    val visibleStickers = stickers.filter { it.enabled && it.imageFile.isNotBlank() }
    val behindStickers = visibleStickers.filter { it.behindKeys }
    val behindOverhang = behindStickers.filter { it.allowTopOverhang }
    val frontClipped = visibleStickers.filter { !it.behindKeys && !it.allowTopOverhang }
    val frontOverhang = visibleStickers.filter { !it.behindKeys && it.allowTopOverhang }

    val selectedSticker = stickers.firstOrNull { it.id == selectedId }
    val selectedBitmap = rememberStudioSkinImage(selectedSticker?.imageFile)
    val allBitmaps = stickers.associate { it.id to rememberStudioSkinImage(it.imageFile) }

    val currentStickers by rememberUpdatedState(stickers)
    val currentSelectedId by rememberUpdatedState(selectedId)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnLiveDrag by rememberUpdatedState(onLiveDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentBitmaps by rememberUpdatedState(allBitmaps)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "拖动预览（手指直接拖动贴纸调整位置）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
        ) {
            val density = LocalDensity.current
            // 预览严格按用户真实屏幕宽度、真实键盘高度与底部留白等比缩放，贴纸坐标系锚定在主键盘区（不含底部留白）。
            val previewScale = (maxWidth.value / realScreenW).coerceIn(0.45f, 1.2f)
            val overhangDp = (StudioStickerItem.MAX_TOP_OVERHANG_DP * previewScale).dp
            val mainCardHeightDp = (realKbHeightDp * previewScale).dp
            val bottomLiftHeightDp = (realBottomPadDp * previewScale).dp
            val fullCardHeightDp = mainCardHeightDp + bottomLiftHeightDp
            val totalHeightDp = overhangDp + fullCardHeightDp
            val cardWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val cardHeightPx = with(density) { mainCardHeightDp.toPx() }.coerceAtLeast(1f)
            val overhangPx = with(density) { overhangDp.toPx() }.coerceAtLeast(1f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(totalHeightDp)
                    .pointerInput(cardWidthPx, cardHeightPx, overhangPx) {
                        detectTapGestures { pos ->
                            // 从最上层往下做旋转逆变换命中测试
                            val hit = currentStickers.asReversed().firstOrNull { st ->
                                val bmp = currentBitmaps[st.id] ?: return@firstOrNull false
                                val b = resolveStickerBounds(st, bmp.width, bmp.height, cardWidthPx, cardHeightPx, overhangPx)
                                val dx = pos.x - b.centerX
                                val dy = pos.y - b.centerY
                                val rad = Math.toRadians(-st.rotationDeg.toDouble())
                                val lx = dx * cos(rad) - dy * sin(rad)
                                val ly = dx * sin(rad) + dy * cos(rad)
                                kotlin.math.abs(lx) <= (b.widthPx / 2f).coerceAtLeast(20f) &&
                                    kotlin.math.abs(ly) <= (b.heightPx / 2f).coerceAtLeast(20f)
                            }
                            if (hit != null) currentOnSelect(hit.id)
                        }
                    }
                    .pointerInput(cardWidthPx, cardHeightPx) {
                        detectDragGestures(
                            onDragEnd = { currentOnDragEnd() },
                            onDragCancel = { currentOnDragEnd() },
                        ) { change, dragAmount ->
                            val id = currentSelectedId ?: return@detectDragGestures
                            change.consume()
                            currentOnLiveDrag(id, dragAmount.x / cardWidthPx, dragAmount.y / cardHeightPx)
                        }
                    },
            ) {
                // 上边沿 48dp 超界示意带底纹
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(overhangDp)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Text(
                        "上边沿超出区（最多 48dp，触摸穿透）",
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }

                // 1) 键盘后 + 允许超界：仅绘制顶边以上的探出部分
                if (behindOverhang.isNotEmpty()) {
                    StudioStickerLayer(
                        stickers = behindOverhang,
                        cardWidthPx = cardWidthPx,
                        cardHeightPx = cardHeightPx,
                        topOverhangPx = overhangPx,
                        clipTopBandOnly = true,
                    )
                }

                // 2) 模拟键盘卡片主体（含候选栏 + 3 排按键 + 底排 + 真实底部留白示意）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = overhangDp)
                        .height(fullCardHeightDp)
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                        .background(kbBg),
                ) {
                    if (bgImg != null) {
                        Image(
                            bitmap = bgImg,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (bgVeil > 0.001f) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background((if (isDark) Color.Black else Color.White).copy(alpha = bgVeil)),
                            )
                        }
                    }

                    // 键盘后层贴纸（卡片内部：位于背景图之上、按键之下，坐标系与主键盘区对齐）
                    if (behindStickers.isNotEmpty()) {
                        StudioStickerLayer(
                            stickers = behindStickers,
                            cardWidthPx = cardWidthPx,
                            cardHeightPx = cardHeightPx,
                            topOverhangPx = 0f,
                        )
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // 候选栏 + 模拟按键（严格占满 mainCardHeightDp）
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(mainCardHeightDp)
                                .padding(horizontal = 5.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((34f * previewScale).dp)
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("候选词", fontSize = 10.sp, color = accent, fontWeight = FontWeight.SemiBold)
                                Text("贴纸", fontSize = 10.sp, color = keyFg.copy(alpha = 0.85f))
                                Text("预览", fontSize = 10.sp, color = keyFg.copy(alpha = 0.75f))
                            }
                            val rows = listOf(
                                listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
                                listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
                                listOf("Z", "X", "C", "V", "B", "N", "M"),
                            )
                            val keyFill = if (transparentKeys) Color.Transparent else keyBg
                            val fnFill = if (transparentKeys) Color.Transparent else fnBg
                            @Composable
                            fun ResolvedKey(
                                keyId: String,
                                label: String,
                                defaultBg: Color,
                                defaultFg: Color,
                                isFn: Boolean,
                                modifier: Modifier,
                            ) {
                                val resolved = customStyle.resolveSkinColors(keyId, isDark, defaultBg, defaultFg, isFunctionKey = isFn)
                                val imgFile = customStyle.resolveKeyImageFile(keyId, isDark)
                                val img = rememberStudioSkinImage(imgFile)
                                val imgAlpha = customStyle.resolveKeyImageAlpha(keyId, isDark)
                                StickerPreviewMiniKey(
                                    label = label,
                                    bg = resolved?.first ?: defaultBg,
                                    fg = resolved?.second ?: defaultFg,
                                    img = img,
                                    imgAlpha = if (imgFile != null) imgAlpha else keyImgAlpha,
                                    modifier = modifier,
                                )
                            }
                            val row2LeftGap = customStyle.effectiveRow2LeftGapMode()
                            val row2RightGap = customStyle.effectiveRow2RightGapMode()
                            rows.forEachIndexed { rIdx, letters ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (rIdx == 1 && row2LeftGap == KeyCustomStyleConfig.ROW2_GAP_KEEP) Spacer(Modifier.weight(0.5f))
                                    if (rIdx == 2) {
                                        ResolvedKey("shift", "⇧", fnFill, keyFg, true, Modifier.weight(1.4f).fillMaxHeight())
                                    }
                                    letters.forEachIndexed { cIdx, ch ->
                                        val w = when {
                                            rIdx == 1 && cIdx == 0 && row2LeftGap == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> 1.5f
                                            rIdx == 1 && cIdx == letters.lastIndex && row2RightGap == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> 1.5f
                                            else -> 1f
                                        }
                                        ResolvedKey(ch.lowercase(), ch, keyFill, keyFg, false, Modifier.weight(w).fillMaxHeight())
                                    }
                                    if (rIdx == 1 && row2RightGap == KeyCustomStyleConfig.ROW2_GAP_KEEP) Spacer(Modifier.weight(0.5f))
                                    if (rIdx == 2) {
                                        val delLabel = if (customStyle.showDeleteIcon) "⌫" else customStyle.customDeleteLabel.orEmpty()
                                        ResolvedKey("delete", delLabel, fnFill, keyFg, true, Modifier.weight(1.4f).fillMaxHeight())
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                ResolvedKey("symbol", "!@#", fnFill, keyFg, true, Modifier.weight(1.3f).fillMaxHeight())
                                ResolvedKey("number", "123", fnFill, keyFg, true, Modifier.weight(1.2f).fillMaxHeight())
                                val spaceLabel = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() }
                                    ?: if (customStyle.showSpaceIcon) "␣" else "空格"
                                ResolvedKey("space", spaceLabel, keyFill, keyFg, false, Modifier.weight(4.5f).fillMaxHeight())
                                ResolvedKey("comma", "，", keyFill, keyFg, false, Modifier.weight(1.1f).fillMaxHeight())
                                ResolvedKey("enter", "↵", accent, Color.White, true, Modifier.weight(1.9f).fillMaxHeight())
                            }
                        }
                        if (bottomLiftHeightDp > 0.5.dp) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bottomLiftHeightDp)
                                    .background(bottomBarBg.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "底部留白 ${realBottomPadDp.roundToInt()}dp",
                                    fontSize = 8.sp,
                                    color = keyFg.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }

                    // 键盘前 + 裁切在卡片内
                    if (frontClipped.isNotEmpty()) {
                        StudioStickerLayer(
                            stickers = frontClipped,
                            cardWidthPx = cardWidthPx,
                            cardHeightPx = cardHeightPx,
                            topOverhangPx = 0f,
                        )
                    }
                }

                // 3) 键盘前 + 允许上边沿超出
                if (frontOverhang.isNotEmpty()) {
                    StudioStickerLayer(
                        stickers = frontOverhang,
                        cardWidthPx = cardWidthPx,
                        cardHeightPx = cardHeightPx,
                        topOverhangPx = overhangPx,
                    )
                }

                // 顶边虚线分界线 + 选中贴纸边框指示
                val dashColor = MaterialTheme.colorScheme.primary
                val borderLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                Canvas(Modifier.fillMaxSize()) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    drawLine(
                        color = borderLineColor,
                        start = Offset(0f, overhangPx),
                        end = Offset(size.width, overhangPx),
                        strokeWidth = 1.5f,
                        pathEffect = dashEffect,
                    )
                    if (selectedSticker != null && selectedBitmap != null) {
                        val b = resolveStickerBounds(
                            selectedSticker,
                            selectedBitmap.width,
                            selectedBitmap.height,
                            cardWidthPx,
                            cardHeightPx,
                            overhangPx,
                        )
                        withTransform({
                            translate(left = b.centerX, top = b.centerY)
                            if (selectedSticker.rotationDeg != 0f) {
                                rotate(degrees = selectedSticker.rotationDeg, pivot = Offset.Zero)
                            }
                        }) {
                            drawRect(
                                color = dashColor,
                                topLeft = Offset(-b.widthPx / 2f, -b.heightPx / 2f),
                                size = Size(b.widthPx, b.heightPx),
                                style = Stroke(width = 2.5f, pathEffect = dashEffect),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickerPreviewMiniKey(
    label: String,
    bg: Color,
    fg: Color,
    img: ImageBitmap? = null,
    imgAlpha: Float = 1f,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = imgAlpha.coerceIn(0.1f, 1f),
                modifier = Modifier.matchParentSize(),
            )
        }
        if (label.isNotEmpty()) {
            Text(label, fontSize = 9.sp, color = fg, maxLines = 1)
        }
    }
}
