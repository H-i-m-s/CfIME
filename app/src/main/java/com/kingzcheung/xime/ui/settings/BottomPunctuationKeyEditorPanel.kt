package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR
import com.kingzcheung.xime.ui.keyboard.spacePunctuationKeys
import com.kingzcheung.xime.ui.keyboard.syllableSplitOnPunctuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 底排标点（空格旁逗号键 / 句号键）的字符覆盖编辑面板：中文 / 英文 / 日语三个作用域各自保存，
 * 每个作用域下逗号键、句号键各有 点按 / 上方滑动 / 下方滑动 三个槽位。
 * - 点按留空 = 按默认；上方 / 下方留空 = 显式关闭该方向（下方关闭时也不分词）；
 * - 恢复默认只删当前作用域、当前标点键的三个槽位，不影响另一标点键或其他作用域；
 * - 保存写覆盖表后立即回调 [onOverridesSaved]，让所在页签的底排预览同步刷新。
 */
@Composable
internal fun BottomPunctuationKeyEditorPanel(
    context: Context,
    isComma: Boolean,
    defaultScope: QwertySwipeSymbols.BottomPunctuationScope,
    inputSettings: KeyboardInputPreferences,
    onOverridesSaved: (QwertySwipeSymbols.BottomPunctuationScope, Map<String, String>) -> Unit = { _, _ -> },
) {
    val coroutineScope = rememberCoroutineScope()
    val persistMutex = remember { Mutex() }
    val id = if (isComma) QwertySwipeSymbols.COMMA_KEY else QwertySwipeSymbols.PERIOD_KEY
    var scopeSelection by remember(defaultScope) { mutableStateOf(defaultScope) }
    var overrides by remember(id, scopeSelection) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, scopeSelection))
    }
    var statusMessage by remember(id, scopeSelection) { mutableStateOf("") }

    val englishScope = scopeSelection == QwertySwipeSymbols.BottomPunctuationScope.EN
    val japaneseScope = scopeSelection == QwertySwipeSymbols.BottomPunctuationScope.JA
    val (defComma, defPeriod) = remember(
        inputSettings.qwertyCommaKey, inputSettings.qwertyPeriodKey, englishScope, japaneseScope,
    ) {
        spacePunctuationKeys(
            comma = inputSettings.qwertyCommaKey,
            period = inputSettings.qwertyPeriodKey,
            fullWidth = true,
            english = englishScope,
            japanese = japaneseScope,
        )
    }
    val defKey = if (isComma) defComma else defPeriod
    val defTap = defKey?.primary.orEmpty()
    val defUp = defKey?.alternate.orEmpty()
    // 下方默认是分词 '（仅中文/英文且分词落在当前键上时），日语不分子，默认无下方字符。
    val splitOnThisKey = !japaneseScope && inputSettings.syllableSplitKey &&
        syllableSplitOnPunctuation(true, defComma, defPeriod).let { if (isComma) it.first else it.second }
    val defDown = if (splitOnThisKey) SYLLABLE_SEPARATOR else ""

    // 输入框显示当前生效值；留空保存就是显式空串（点按除外，点按空串按默认不落键）。
    var tapText by remember(id, scopeSelection, overrides, defTap) {
        mutableStateOf(overrides["tap.$id"].orEmpty())
    }
    var upText by remember(id, scopeSelection, overrides, defUp) {
        mutableStateOf(overrides["up.$id"] ?: defUp)
    }
    var downText by remember(id, scopeSelection, overrides, defDown) {
        mutableStateOf(overrides["down.$id"] ?: defDown)
    }

    fun persist(targetScope: QwertySwipeSymbols.BottomPunctuationScope, next: Map<String, String>, successMessage: String) {
        overrides = next
        onOverridesSaved(targetScope, next)
        statusMessage = ""
        coroutineScope.launch {
            val result = runCatching {
                persistMutex.withLock {
                    withContext(Dispatchers.IO) {
                        QwertySwipeSymbols.saveBottomPunctuation(context, targetScope, next)
                    }
                }
            }
            statusMessage = result.fold(
                onSuccess = { successMessage },
                onFailure = { "保存失败：${it.message}" },
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().settingsSearchAnchor("底排标点", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("底排标点", style = MaterialTheme.typography.titleSmall)
        ScrollableRowWithHint {
            QwertySwipeSymbols.BottomPunctuationScope.entries.forEach { target ->
                SettingsChoiceChip(
                    selected = scopeSelection == target,
                    onClick = { scopeSelection = target },
                    label = { Text(target.label) },
                )
            }
        }
        OutlinedTextField(
            value = tapText,
            onValueChange = { tapText = it },
            label = { Text("点按字符") },
            placeholder = { if (defTap.isNotEmpty()) Text(defTap) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = upText,
                onValueChange = { upText = it },
                label = { Text("上方滑动") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = downText,
                onValueChange = { downText = it },
                label = { Text("下方滑动") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "点按字符留空按默认；上方/下方滑动留空会关闭该方向；「恢复默认」清除当前作用域这个键的全部自定义。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                val targetScope = scopeSelection
                val next = overrides.toMutableMap()
                // 点按空串或等于默认都不落键（点按空串按默认处理）。
                if (tapText.isEmpty() || tapText == defTap) next.remove("tap.$id") else next["tap.$id"] = tapText
                // 上/下方与默认不同才落键：清空等于显式空串，关闭该方向。
                if (upText == defUp) next.remove("up.$id") else next["up.$id"] = upText
                if (downText == defDown) next.remove("down.$id") else next["down.$id"] = downText
                persist(targetScope, next.toMap(), "已保存")
            }) { Text("保存") }
            TextButton(onClick = {
                val targetScope = scopeSelection
                val next = overrides - setOf("tap.$id", "up.$id", "down.$id")
                persist(targetScope, next, "已恢复默认")
            }) { Text("恢复默认") }
            if (statusMessage.isNotBlank()) {
                Text(
                    statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
