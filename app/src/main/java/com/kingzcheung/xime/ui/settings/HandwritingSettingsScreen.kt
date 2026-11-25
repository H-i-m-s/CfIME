package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.twotone.ModelTraining
import androidx.compose.material.icons.twotone.Inventory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.VolunteerActivism
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences

/**
 * 手写的设置都放在这一页（用户 10-21 要求和语音分开）：停顿识别、公式标记、手写模型。
 * 「改进手写」只留一个写字入口（用户 11-05 合并）：公开包是「贡献手写样本」；「装到我的设备」和调试包是
 * 「手写训练」，贡献题和原「手写数据采集」（自己的文字）都在它的题库菜单里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingSettingsContent(
    onBack: () -> Unit,
    onOpenModels: () -> Unit = {},
    onOpenTraining: () -> Unit = {},
    onOpenContribute: () -> Unit = {},
    devTools: Boolean = com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG,
) {
    val context = LocalContext.current
    var keyboardPrefs by remember { mutableStateOf(KeyboardInputPreferences.read(context)) }
    Scaffold(modifier = Modifier.testTag("handwriting-settings"), containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text("手写") }, navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            HandwritingSettings()
            SettingsSection(title = "键盘手写", content = {
                SettingsToggleItem(Icons.TwoTone.Gesture, "键盘手写",
                    "在整个字母键盘上手写，字母键照常点按。与滑行输入二选一",
                    checked = keyboardPrefs.keyboardHandwriting,
                    onCheckedChange = { keyboardPrefs = keyboardPrefs.copy(keyboardHandwriting = it); keyboardPrefs.save(context) },
                    lockMessage = "需先关闭「英文滑行」「中文滑行」和「九键滑行」"
                        .takeIf { !keyboardPrefs.keyboardHandwriting &&
                            (keyboardPrefs.glideTyping || keyboardPrefs.chineseGlideTyping || keyboardPrefs.t9GlideTyping) })
                // 手写只占“写字”：字母键长按回到原生气泡，不再按「长按输入」上屏角标（用户 11-25）。
                SettingsNote("开着时，字母键长按弹出长按气泡，不受「长按输入」角标设置影响；上下角标靠快速上下滑动输入。")
            })
            SettingsSection(title = "手写模型", content = {
                SettingsItem(Icons.TwoTone.Inventory, "已安装的手写模型",
                    "切换或删除手写模型", onClick = onOpenModels, showArrow = true)
            })
            SettingsSection(title = "改进手写", content = {
                if (devTools) {
                    SettingsItem(Icons.TwoTone.ModelTraining, "手写训练",
                        "按题写字，导出训练或贡献给作者", onClick = onOpenTraining, showArrow = true)
                } else {
                    SettingsItem(Icons.TwoTone.VolunteerActivism, "贡献手写样本",
                        "按题写字，分享或上传给作者训练手写模型", onClick = onOpenContribute, showArrow = true)
                }
            })
        }
    }
}
