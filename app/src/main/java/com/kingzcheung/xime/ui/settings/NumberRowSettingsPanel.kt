package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.LaunchableAppInfo
import com.kingzcheung.xime.settings.LetterSwipeBindings
import com.kingzcheung.xime.settings.NumberRowAction
import com.kingzcheung.xime.settings.NumberRowBindings
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class NumberRowActionKind(val label: String) {
    NONE("无"),
    TEXT("输入字符"),
    KEY_ACTION("按键功能"),
    TOOLBAR("工具栏功能"),
    APP("启动应用"),
}

private fun NumberRowAction.kind(): NumberRowActionKind = when (this) {
    NumberRowAction.None -> NumberRowActionKind.NONE
    is NumberRowAction.Text -> NumberRowActionKind.TEXT
    is NumberRowAction.KeyAction -> NumberRowActionKind.KEY_ACTION
    is NumberRowAction.ToolbarAction -> NumberRowActionKind.TOOLBAR
    is NumberRowAction.LaunchApp -> NumberRowActionKind.APP
}

/**
 * 放在「数字行「x」」标题同一行靠右位置的「删除 / 恢复默认」按钮组。
 */
@Composable
internal fun NumberRowHeaderActions(
    context: Context,
    slotIndex: Int,
    inputSettings: KeyboardInputPreferences,
    onSelectionChange: (newIndex: Int, newStyleId: String, newLabel: String) -> Unit,
) {
    val keys = inputSettings.numberRowKeys()
    val safeIndex = slotIndex.coerceIn(0, (keys.size - 1).coerceAtLeast(0))
    var showResetConfirm by remember { mutableStateOf(false) }

    fun notifySelection(targetIndex: Int) {
        val (updatedKeys, updatedConfigs) = NumberRowBindings.loadSlots(context)
        if (updatedKeys.isEmpty()) return
        val idx = targetIndex.coerceIn(0, updatedKeys.lastIndex)
        val raw = updatedKeys[idx]
        val cfg = updatedConfigs.getOrNull(idx) ?: return
        val styleId = KeyCustomStyleConfig.numberRowKeyId(idx, raw)
        val label = NumberRowBindings.resolvedTapDisplayLabel(raw, cfg)
        onSelectionChange(idx, styleId, label)
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = {
                val nextIdx = NumberRowBindings.deleteSlot(context, safeIndex)
                notifySelection(nextIdx)
            },
            enabled = keys.size > 1,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                "删除",
                fontSize = 12.sp,
                color = if (keys.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
        }
        TextButton(
            onClick = { showResetConfirm = true },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text("恢复默认", fontSize = 12.sp)
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("恢复数字行默认设置") },
            text = { Text("将恢复为 1 到 0 共 10 个按键，并清空所有数字行自定义点按、长按和角标设置。") },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    NumberRowBindings.resetAll(context)
                    notifySelection(0)
                }) { Text("恢复默认") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 数字行单键独立配置面板：
 * - 点按 / 长按：支持输入字符、普通按键功能、全部工具栏（含插件）功能、启动自定义手机应用。
 * - 上下角标：左右并排输入框，仅支持符号输入，每键独立开关控制是否在键面显示角标（默认关）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NumberRowSingleKeyPanel(
    context: Context,
    slotIndex: Int,
    inputSettings: KeyboardInputPreferences,
    onSelectionChange: (newIndex: Int, newStyleId: String, newLabel: String) -> Unit,
) {
    val keys = inputSettings.numberRowKeys()
    if (keys.isEmpty()) return
    val safeIndex = slotIndex.coerceIn(0, keys.lastIndex)
    val configs = NumberRowBindings.alignConfigs(keys.size, inputSettings.numberRowSlotConfigs)
    val slotText = keys[safeIndex]
    val slotCfg = configs[safeIndex]
    val tapAction = NumberRowBindings.resolvedTapAction(slotText, slotCfg)
    val lpAction = NumberRowBindings.resolvedLongPressAction(slotCfg)
    val upSymbol = NumberRowBindings.resolvedUpSymbol(slotText, slotCfg)
    val downSymbol = NumberRowBindings.resolvedDownSymbol(slotText, slotCfg)

    val pluginToolbarOptions = remember(context) {
        ExtensionManager.getAllInstalledPlugins()
            .filter { SettingsPreferences.isPluginEnabled(context, it.id) }
            .flatMap { info ->
                info.toolbarButtons.map { btn -> btn.id to btn.label.ifBlank { btn.id } }
            }
    }

    var appPickerTarget by remember { mutableStateOf<String?>(null) }

    fun notifyAfterMutation(targetIndex: Int) {
        val (updatedKeys, updatedConfigs) = NumberRowBindings.loadSlots(context)
        if (updatedKeys.isEmpty()) return
        val idx = targetIndex.coerceIn(0, updatedKeys.lastIndex)
        val raw = updatedKeys[idx]
        val cfg = updatedConfigs.getOrNull(idx) ?: return
        val styleId = KeyCustomStyleConfig.numberRowKeyId(idx, raw)
        val label = NumberRowBindings.resolvedTapDisplayLabel(raw, cfg)
        onSelectionChange(idx, styleId, label)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().settingsSearchAnchor("数字行按键动作", bleed = 4.dp, bleedVertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NumberRowActionSection(
                title = "点按功能",
                subtitle = "可输入字符，或绑定按键功能、工具栏功能、启动手机应用",
                allowNone = false,
                slotKey = "tap-$safeIndex",
                currentAction = tapAction,
                defaultText = slotText,
                pluginToolbarOptions = pluginToolbarOptions,
                onActionChange = { action ->
                    when (action) {
                        NumberRowAction.None -> Unit
                        is NumberRowAction.Text -> {
                            NumberRowBindings.updateSlot(context, safeIndex, newSlotText = action.text) {
                                it.copy(tapAction = null, tapLabel = null)
                            }
                            notifyAfterMutation(safeIndex)
                        }
                        is NumberRowAction.LaunchApp -> {
                            NumberRowBindings.updateSlot(context, safeIndex) {
                                it.copy(tapAction = NumberRowBindings.encodeAction(action), tapLabel = null)
                            }
                            notifyAfterMutation(safeIndex)
                        }
                        else -> {
                            NumberRowBindings.updateSlot(context, safeIndex) {
                                it.copy(tapAction = NumberRowBindings.encodeAction(action))
                            }
                            notifyAfterMutation(safeIndex)
                        }
                    }
                },
                onPickApp = { appPickerTarget = "tap" },
            )

            if (tapAction is NumberRowAction.KeyAction || tapAction is NumberRowAction.ToolbarAction ||
                tapAction is NumberRowAction.LaunchApp) {
                val autoLabel = NumberRowBindings.compactKeycapLabel(tapAction, slotText, null)
                var customLabelInput by remember(safeIndex, slotCfg.tapLabel) {
                    mutableStateOf(slotCfg.tapLabel.orEmpty())
                }
                OutlinedTextField(
                    value = customLabelInput,
                    onValueChange = { raw ->
                        val trimmed = raw.take(16)
                        customLabelInput = trimmed
                        NumberRowBindings.updateSlot(context, safeIndex) {
                            it.copy(tapLabel = trimmed.takeIf { s -> s.isNotBlank() })
                        }
                        notifyAfterMutation(safeIndex)
                    },
                    label = {
                        val hint = when {
                            tapAction is NumberRowAction.LaunchApp ->
                                "自定义键面文字（留空显示应用图标，填字则显示文字）"
                            inputSettings.shortcutActionShowIcons ->
                                "自定义键面文字（留空显示图标，填字则显示文字）"
                            else -> "自定义键面文字（选填，留空显示「$autoLabel」）"
                        }
                        Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    singleLine = true,
                    trailingIcon = if (customLabelInput.isNotEmpty()) {
                        { 
                            IconButton(onClick = {
                                customLabelInput = ""
                                NumberRowBindings.updateSlot(context, safeIndex) { it.copy(tapLabel = null) }
                                notifyAfterMutation(safeIndex)
                            }) {
                                Icon(Icons.Default.Clear, contentDescription = "清除自定义键面文字")
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ShortcutActionShowIconsSwitchRow(context, inputSettings)

            HorizontalDivider()

            NumberRowActionSection(
                title = "长按功能",
                subtitle = "长按此键直接触发所选功能（默认无，保留数字长按上标与分数菜单）",
                allowNone = true,
                slotKey = "lp-$safeIndex",
                currentAction = lpAction,
                defaultText = "",
                pluginToolbarOptions = pluginToolbarOptions,
                onActionChange = { action ->
                    NumberRowBindings.updateSlot(context, safeIndex) {
                        it.copy(longPressAction = NumberRowBindings.encodeAction(action))
                    }
                },
                onPickApp = { appPickerTarget = "lp" },
            )
        }

        HorizontalDivider()

        Column(
            modifier = Modifier.fillMaxWidth().settingsSearchAnchor("数字行槽位", bleed = 4.dp, bleedVertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "上下角标（仅符号）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            StudioSwitchRow(
                title = "显示此键角标",
                subtitle = "开启后在键面上绘制上下角标（默认关闭，关闭时仍可上下盲滑输入）",
                checked = slotCfg.showCornerHints,
            ) { checked ->
                NumberRowBindings.updateSlot(context, safeIndex) {
                    it.copy(showCornerHints = checked)
                }
            }

            var upInput by remember(safeIndex, upSymbol) { mutableStateOf(upSymbol) }
            var downInput by remember(safeIndex, downSymbol) { mutableStateOf(downSymbol) }
            val showHints = slotCfg.showCornerHints
            val hiddenState = if (inputSettings.hideCornerDisablesSwipe) "已隐藏，上下滑停用" else "已隐藏，可盲滑"

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = upInput,
                    onValueChange = { value ->
                        upInput = value
                        NumberRowBindings.updateSlot(context, safeIndex) { it.copy(upSymbol = value) }
                    },
                    label = {
                        Text(
                            if (showHints) "上方角标" else "上方角标（$hiddenState）",
                            fontSize = if (showHints) TextUnit.Unspecified else 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    trailingIcon = if (upInput.isNotEmpty()) {
                        {
                            IconButton(onClick = {
                                upInput = ""
                                NumberRowBindings.updateSlot(context, safeIndex) { it.copy(upSymbol = "") }
                            }) {
                                Icon(Icons.Default.Clear, contentDescription = "清空上方角标")
                            }
                        }
                    } else null,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = downInput,
                    onValueChange = { value ->
                        downInput = value
                        NumberRowBindings.updateSlot(context, safeIndex) { it.copy(downSymbol = value) }
                    },
                    label = {
                        Text(
                            if (showHints) "下方角标" else "下方角标（$hiddenState）",
                            fontSize = if (showHints) TextUnit.Unspecified else 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    trailingIcon = if (downInput.isNotEmpty()) {
                        {
                            IconButton(onClick = {
                                downInput = ""
                                NumberRowBindings.updateSlot(context, safeIndex) { it.copy(downSymbol = "") }
                            }) {
                                Icon(Icons.Default.Clear, contentDescription = "清空下方角标")
                            }
                        }
                    } else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (appPickerTarget != null) {
        val target = appPickerTarget
        LaunchableAppPickerDialog(
            context = context,
            onDismiss = { appPickerTarget = null },
            onSelect = { app ->
                val action = NumberRowAction.LaunchApp(app.packageName, app.label)
                val encoded = NumberRowBindings.encodeAction(action)
                if (target == "tap") {
                    NumberRowBindings.updateSlot(context, safeIndex) { it.copy(tapAction = encoded, tapLabel = null) }
                    notifyAfterMutation(safeIndex)
                } else {
                    NumberRowBindings.updateSlot(context, safeIndex) { it.copy(longPressAction = encoded) }
                }
                appPickerTarget = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NumberRowActionSection(
    title: String,
    subtitle: String,
    allowNone: Boolean,
    slotKey: String,
    currentAction: NumberRowAction,
    defaultText: String,
    pluginToolbarOptions: List<Pair<String, String>>,
    onActionChange: (NumberRowAction) -> Unit,
    onPickApp: () -> Unit,
) {
    var selectedKind by remember(slotKey, currentAction.kind()) { mutableStateOf(currentAction.kind()) }
    val kinds = remember(allowNone) {
        if (allowNone) NumberRowActionKind.entries
        else NumberRowActionKind.entries.filter { it != NumberRowActionKind.NONE }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            kinds.forEach { kind ->
                SettingsChoiceChip(
                    selected = selectedKind == kind,
                    onClick = {
                        selectedKind = kind
                        when (kind) {
                            NumberRowActionKind.NONE -> onActionChange(NumberRowAction.None)
                            NumberRowActionKind.TEXT -> {
                                val text = (currentAction as? NumberRowAction.Text)?.text
                                    ?: defaultText.takeIf { it.isNotEmpty() }
                                if (!text.isNullOrEmpty()) onActionChange(NumberRowAction.Text(text))
                            }
                            NumberRowActionKind.KEY_ACTION -> {
                                if (currentAction !is NumberRowAction.KeyAction) {
                                    LetterSwipeBindings.actions.entries.firstOrNull()?.key?.let {
                                        onActionChange(NumberRowAction.KeyAction(it))
                                    }
                                }
                            }
                            NumberRowActionKind.TOOLBAR -> {
                                if (currentAction !is NumberRowAction.ToolbarAction) {
                                    val first = ToolbarButton.CUSTOMIZABLE.first()
                                    onActionChange(NumberRowAction.ToolbarAction(first.id, first.label))
                                }
                            }
                            NumberRowActionKind.APP -> {
                                if (currentAction !is NumberRowAction.LaunchApp) {
                                    onPickApp()
                                }
                            }
                        }
                    },
                    label = kind.label,
                )
            }
        }

        when (selectedKind) {
            NumberRowActionKind.NONE -> Unit
            NumberRowActionKind.TEXT -> {
                var textInput by remember(slotKey, currentAction) {
                    mutableStateOf((currentAction as? NumberRowAction.Text)?.text ?: defaultText)
                }
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { value ->
                        textInput = value
                        if (value.isNotEmpty()) {
                            onActionChange(NumberRowAction.Text(value))
                        } else if (allowNone) {
                            onActionChange(NumberRowAction.None)
                        }
                    },
                    label = { Text(if (allowNone) "长按输入的字符或短语" else "点按输入的字符或短语") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            NumberRowActionKind.KEY_ACTION -> {
                val activeId = (currentAction as? NumberRowAction.KeyAction)?.actionId
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LetterSwipeBindings.actions.forEach { (id, label) ->
                        SettingsChoiceChip(
                            selected = activeId == id,
                            onClick = { onActionChange(NumberRowAction.KeyAction(id)) },
                            label = label,
                        )
                    }
                }
            }
            NumberRowActionKind.TOOLBAR -> {
                val activeId = (currentAction as? NumberRowAction.ToolbarAction)?.buttonId
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ToolbarButton.CUSTOMIZABLE.forEach { btn ->
                        SettingsChoiceChip(
                            selected = activeId == btn.id,
                            onClick = { onActionChange(NumberRowAction.ToolbarAction(btn.id, btn.label)) },
                            label = btn.label,
                        )
                    }
                    pluginToolbarOptions.forEach { (id, label) ->
                        SettingsChoiceChip(
                            selected = activeId == id,
                            onClick = { onActionChange(NumberRowAction.ToolbarAction(id, label)) },
                            label = label,
                        )
                    }
                }
            }
            NumberRowActionKind.APP -> {
                val bound = currentAction as? NumberRowAction.LaunchApp
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                bound?.appLabel?.ifBlank { bound.packageName } ?: "尚未选择应用",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (bound != null) {
                                Text(
                                    bound.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        OutlinedButton(onClick = onPickApp) {
                            Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (bound == null) "选择应用" else "更换应用")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaunchableAppPickerDialog(
    context: Context,
    onDismiss: () -> Unit,
    onSelect: (LaunchableAppInfo) -> Unit,
) {
    var apps by remember { mutableStateOf<List<LaunchableAppInfo>?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            NumberRowBindings.loadInstalledLaunchableApps(context)
        }
    }

    val filtered = remember(apps, query) {
        val list = apps ?: return@remember emptyList()
        val q = query.trim().lowercase()
        if (q.isEmpty()) list
        else list.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要启动的应用") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索应用名称或包名") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "清除搜索")
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    apps == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    filtered.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("未找到可启动的应用", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            items(filtered, key = { it.packageName }) { app ->
                                val bitmap = remember(app.packageName) {
                                    runCatching { app.icon?.toBitmap(72, 72)?.asImageBitmap() }.getOrNull()
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelect(app) }
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap,
                                            contentDescription = null,
                                            modifier = Modifier.size(34.dp),
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.Apps,
                                            contentDescription = null,
                                            modifier = Modifier.size(34.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            app.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
