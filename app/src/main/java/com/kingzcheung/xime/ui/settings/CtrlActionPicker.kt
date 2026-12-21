package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.CtrlShortcuts
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences

/**
 * 按住符号/数字键当 Ctrl 时某键的快捷动作选择器：
 * 可选不触发、常用内置动作、输入自定义文字或展开其余 Ctrl+字母；
 * 「恢复默认」删显式项回到该键默认；显式项为空或等于默认时也删掉，不留重复的表项。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyCtrlActionPicker(
    keyId: String,
    keyTitle: String,
    inputSettings: KeyboardInputPreferences,
    context: Context,
    showHeader: Boolean = true,
) {
    val defaultBinding = CtrlShortcuts.defaultBindingFor(keyId)
    val explicit = inputSettings.ctrlBindings[keyId]
    val resolvedRaw = CtrlShortcuts.resolveBinding(
        keyId, inputSettings.ctrlBindings, inputSettings.t9CtrlShortcuts
    )
    val resolved = CtrlShortcuts.canonicalBinding(resolvedRaw)
    val isDefaultSelected = explicit == null && !(keyId.startsWith("t9_") && keyId.length == 4 && keyId[3] in inputSettings.t9CtrlShortcuts)
    val isDisabled = resolved == CtrlShortcuts.ACTION_NONE
    val isCustomText = resolved.startsWith("text:")
    val activeExtraLetter = CtrlShortcuts.extraLetterActions.firstOrNull { (ch, _) ->
        resolved == "ctrl:$ch"
    }
    var wantCustomText by remember(keyId) { mutableStateOf(isCustomText) }
    var customTextDraft by remember(keyId, resolved) {
        mutableStateOf(if (isCustomText) resolved.removePrefix("text:") else "")
    }
    var showStandardLetters by rememberSaveable(keyId) { mutableStateOf(false) }
    val showCustomText = isCustomText || wantCustomText

    fun saveBinding(action: String?) {
        val normalized = action?.let { CtrlShortcuts.canonicalBinding(it) }
        updateInputPreferences(context) { current ->
            val next = current.ctrlBindings.toMutableMap()
            if (normalized.isNullOrEmpty() || normalized == defaultBinding) next.remove(keyId) else next[keyId] = normalized
            val nextLegacyT9 = if (keyId.startsWith("t9_") && keyId.length == 4) {
                current.t9CtrlShortcuts - keyId[3]
            } else current.t9CtrlShortcuts
            current.copy(ctrlBindings = next, t9CtrlShortcuts = nextLegacyT9)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().settingsSearchAnchor("按键快捷动作（Ctrl 触发）", bleed = 4.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showHeader) {
            Text("按键快捷动作（Ctrl 触发）", style = MaterialTheme.typography.labelLarge)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "按住已开启 Ctrl 的 !@# 或 123 键并滑到或另指点按$keyTitle 时触发；当前：${CtrlShortcuts.bindingLabel(resolved)}。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!isDefaultSelected) {
                TextButton(
                    onClick = {
                        wantCustomText = false
                        saveBinding(null)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("恢复默认") }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsChoiceChip(
                selected = isDisabled && !wantCustomText,
                onClick = {
                    wantCustomText = false
                    saveBinding(CtrlShortcuts.ACTION_NONE)
                },
                label = { Text("不触发") },
            )
            CtrlShortcuts.quickActions.forEach { (id, title) ->
                SettingsChoiceChip(
                    selected = resolved == id && !wantCustomText,
                    onClick = {
                        wantCustomText = false
                        saveBinding(id)
                    },
                    label = { Text(title) },
                )
            }
            SettingsChoiceChip(
                selected = showCustomText,
                onClick = { wantCustomText = true },
                label = { Text("输入自定义文字") },
            )
            SettingsChoiceChip(
                selected = !showStandardLetters && activeExtraLetter != null && !wantCustomText,
                onClick = { showStandardLetters = !showStandardLetters },
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(if (showStandardLetters) "收起其他 Ctrl+字母" else "展开其他 Ctrl+字母")
                        Icon(
                            imageVector = if (showStandardLetters) {
                                Icons.Default.KeyboardArrowUp
                            } else {
                                Icons.Default.KeyboardArrowDown
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                },
            )
        }
        if (showStandardLetters) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CtrlShortcuts.extraLetterActions.forEach { (ch, name) ->
                    val cmd = "ctrl:$ch"
                    SettingsChoiceChip(
                        selected = resolved == cmd && !wantCustomText,
                        onClick = {
                            wantCustomText = false
                            saveBinding(cmd)
                        },
                        label = { Text(if (name != null) "$name ${ch.uppercase()}" else "Ctrl+${ch.uppercase()}") },
                    )
                }
            }
        }
        if (showCustomText) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = customTextDraft,
                    onValueChange = { customTextDraft = it },
                    label = {
                        Text(
                            "Ctrl 触发时直接输入的文字",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = customTextDraft.isNotEmpty(),
                    onClick = { saveBinding("text:$customTextDraft") },
                ) { Text("保存文字") }
            }
        }
    }
}
