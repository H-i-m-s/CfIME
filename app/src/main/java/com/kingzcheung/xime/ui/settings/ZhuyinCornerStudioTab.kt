package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.service.ZhuyinKeys
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.ZhuyinSwipeSymbols
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主键盘按键区 › 布局 › 注音（启用或使用注音方案，或搜索直达时显示）：
 * 支持为大千 41 颗注音键自定义上滑 / 下滑角标符号，预览跟随 Cf 的「注音键盘对齐排列」开关：
 * 默认交错排列（ㄦ 在第一排），开启对齐后 ㄦ 与退格键挪到底排。
 */
@Composable
internal fun ZhuyinCornerStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val aligned = inputSettings.zhuyinAligned
    var values by remember(tick) { mutableStateOf(KeysConfigHelper.zhuyinSymbolEditorValues(context)) }
    var selectedKey by rememberSaveable { mutableStateOf(ZhuyinSwipeSymbols.keys.first()) }
    var statusMsg by remember { mutableStateOf("") }

    val previewRows = remember(aligned) {
        if (aligned) ZhuyinKeys.alignedRows(ZhuyinSwipeSymbols.rows) else ZhuyinSwipeSymbols.rows
    }

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = aligned,
            onClick = {
                inputSettings.copy(layout = inputSettings.layout.copy(zhuyinAligned = !aligned)).save(context)
            },
            label = "注音键盘对齐排列",
            modifier = Modifier.settingsSearchAnchor("注音键盘对齐排列", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    StudioPanelCard(
        title = "注音键位角标预览",
        scope = "点选任意注音键可自定义上滑 / 下滑角标符号（留空可关闭该方向角标）",
    ) {
        val accent = MaterialTheme.colorScheme.primary
        val keyBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (isDark) 0.75f else 0.9f)
        val keyFg = MaterialTheme.colorScheme.onSurface
        val subFg = MaterialTheme.colorScheme.onSurfaceVariant

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            previewRows.forEachIndexed { rowIdx, row ->
                val indentWeight = if (!aligned && rowIdx > 0) 0.5f else 0f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (indentWeight > 0f) Spacer(Modifier.weight(indentWeight))
                    row.forEach { ch ->
                        ZhuyinPreviewKeyTile(
                            glyph = ch,
                            upText = values["up.$ch"].orEmpty(),
                            downText = values["down.$ch"].orEmpty(),
                            selected = selectedKey == ch,
                            keyBg = keyBg,
                            keyFg = keyFg,
                            subFg = subFg,
                            accent = accent,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            onClick = {
                                selectedKey = ch
                                statusMsg = ""
                            },
                        )
                    }
                    if (indentWeight > 0f) Spacer(Modifier.weight(indentWeight))
                }
            }
            if (aligned) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = keyBg.copy(alpha = 0.45f),
                        modifier = Modifier
                            .weight(6.5f)
                            .fillMaxHeight(),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("底排功能键与空格（对齐模式下 ㄦ 位于右侧）", fontSize = 10.sp, color = subFg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    ZhuyinPreviewKeyTile(
                        glyph = ZhuyinKeys.ALIGNED_BOTTOM_KEY,
                        upText = values["up.${ZhuyinKeys.ALIGNED_BOTTOM_KEY}"].orEmpty(),
                        downText = values["down.${ZhuyinKeys.ALIGNED_BOTTOM_KEY}"].orEmpty(),
                        selected = selectedKey == ZhuyinKeys.ALIGNED_BOTTOM_KEY,
                        keyBg = keyBg,
                        keyFg = keyFg,
                        subFg = subFg,
                        accent = accent,
                        modifier = Modifier
                            .weight(1.2f)
                            .fillMaxHeight(),
                        onClick = {
                            selectedKey = ZhuyinKeys.ALIGNED_BOTTOM_KEY
                            statusMsg = ""
                        },
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = keyBg.copy(alpha = 0.45f),
                        modifier = Modifier
                            .weight(2.3f)
                            .fillMaxHeight(),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("退格 / 回车", fontSize = 10.sp, color = subFg, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    val activeKey = selectedKey
    var upText by remember(activeKey, values) { mutableStateOf(values["up.$activeKey"].orEmpty()) }
    var downText by remember(activeKey, values) { mutableStateOf(values["down.$activeKey"].orEmpty()) }

    StudioPanelCard(
        title = "注音键「$activeKey」",
        scope = "自定义该键上滑与下滑输入的角标符号（修改后自动同步到备份）",
    ) {
        key("zhuyin-corner-$activeKey") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = upText,
                    onValueChange = { upText = it },
                    label = { Text("上方符号") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = downText,
                    onValueChange = { downText = it },
                    label = { Text("下方符号") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = {
                val existing = ZhuyinSwipeSymbols.load(context)
                val nextOverrides = existing + ("up.$activeKey" to upText) + ("down.$activeKey" to downText)
                scope.launch {
                    withContext(Dispatchers.IO) { ZhuyinSwipeSymbols.save(context, nextOverrides) }
                    values = KeysConfigHelper.zhuyinSymbolEditorValues(context)
                    statusMsg = "已保存「$activeKey」"
                }
            }) { Text("保存此键") }
            TextButton(onClick = {
                val existing = ZhuyinSwipeSymbols.load(context)
                val nextOverrides = existing - setOf("up.$activeKey", "down.$activeKey")
                scope.launch {
                    withContext(Dispatchers.IO) { ZhuyinSwipeSymbols.save(context, nextOverrides) }
                    values = KeysConfigHelper.zhuyinSymbolEditorValues(context)
                    statusMsg = "已恢复此键默认"
                }
            }) { Text("恢复此键") }
            TextButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { ZhuyinSwipeSymbols.save(context, emptyMap()) }
                    values = KeysConfigHelper.zhuyinSymbolEditorValues(context)
                    statusMsg = "已恢复全部注音默认角标"
                }
            }) { Text("恢复全部") }
        }
        if (statusMsg.isNotBlank()) {
            Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ZhuyinPreviewKeyTile(
    glyph: String,
    upText: String,
    downText: String,
    selected: Boolean,
    keyBg: Color,
    keyFg: Color,
    subFg: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(7.dp)
    val hintStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 8.sp,
        lineHeight = 9.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else keyBg)
            .border(
                BorderStroke(
                    width = if (selected) 1.5.dp else 0.5.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                ),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        if (upText.isNotEmpty()) {
            Text(
                text = upText,
                style = hintStyle,
                color = if (selected) accent else subFg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
        Text(
            text = glyph,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else keyFg,
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center),
        )
        if (downText.isNotEmpty()) {
            Text(
                text = downText,
                style = hintStyle,
                color = if (selected) accent else subFg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}
