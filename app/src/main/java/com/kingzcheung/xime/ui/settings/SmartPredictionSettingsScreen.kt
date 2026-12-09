package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.AutoFixHigh
import androidx.compose.material.icons.twotone.DeleteOutline
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.twotone.Backspace
import androidx.compose.material.icons.automirrored.twotone.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.twotone.FiberManualRecord
import androidx.compose.material.icons.twotone.History
import androidx.compose.material.icons.twotone.Lock
import androidx.compose.material.icons.twotone.NotInterested
import androidx.compose.material.icons.twotone.School
import androidx.compose.material.icons.twotone.TouchApp
import androidx.compose.material.icons.twotone.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.settings.PhraseKind
import com.kingzcheung.xime.settings.PhraseMatchPreferences
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.viewmodel.SmartPredictionSettingsViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPredictionSettingsContent(
    onBack: () -> Unit,
    /** 进「不再推荐的搭配」页；渲染与预览里不给，这一行就点不动。 */
    onOpenBlockedAssociations: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: SmartPredictionSettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingImport by remember { mutableStateOf<android.net.Uri?>(null) }
    val exportFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportLearningData) }
    val importFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> pendingImport = uri }
    pendingImport?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("导入学习文件或文字") },
            text = { Text("新增：保留已学的，加入文件里的内容。\n替换：用文件内容替换已学的。\n也可以选普通文字文件，当作打过一遍来学。") },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pendingImport = null; viewModel.importLearningData(uri, merge = false) }) { Text("替换") }
                    Button(onClick = { pendingImport = null; viewModel.importLearningData(uri, merge = true) }) { Text("新增") }
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { pendingImport = null }) { Text("取消") } }
        )
    }

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { message ->
            viewModel.showToast(message)
            viewModel.clearToast()
        }
    }

    KeyboardSettingsScaffold("智能联想", onBack, preview = pendingImport == null,
        example = if (uiState.isEnabled) com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Associations
            else com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Keyboard) { modifier ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(
            state = listState,
            modifier = modifier.settingsGutterScroll(listState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding(top = 8.dp, bottom = 8.dp)
        ) {
            item {
                SettingsSection(title = "功能开关", content = {
                    // 上游 1.16.8 把这几个开关抽成了 [PredictionSwitches]（只包启用联想那一个开关）。这里保留我们的整段：
                    // 除了启用联想，还有「候选按前文排序」「候选随选择调整」，都是我们这边加的开关。
                    Row(
                        modifier = Modifier.settingsSearchAnchor("启用智能联想")
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "启用智能联想",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "上屏后接着给出下一个词；英文直接输入时补全单词",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.PREDICTION)
                        }
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Switch(
                                checked = uiState.isEnabled,
                                onCheckedChange = { viewModel.setEnabled(it) },
                                colors = SwitchDefaults.colors()
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 「个人联想学习」（默认开）：和上面那个总开关是两个层次——总开关关掉整块联想都不出；
                    // 这个关掉联想照出，只是不再把新打的词学进个人联想与个人词频，已学到的照常出、照常参与排序。
                    var associationLearning by remember {
                        mutableStateOf(SettingsPreferences.isPersonalAssociationLearningEnabled(context))
                    }
                    SettingsToggleItem(
                        icon = Icons.TwoTone.School,
                        title = "个人联想学习",
                        subtitle = "把新打的词学进个人联想与个人词频；关掉只是不再学新的，已学到的照常出",
                        checked = associationLearning,
                        onCheckedChange = {
                            associationLearning = it
                            SettingsPreferences.setPersonalAssociationLearningEnabled(context, it)
                        },
                        lockMessage = if (uiState.isEnabled) null else "智能联想关着时不需要",
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 「候选按前文排序」（默认开）：26 键、双拼、14 键开始一段输入时，用宿主光标前的文字给这一段的第一句排序。
                    // 九键与滑行本来就这么排，不受这个开关管；开关只写引擎选项，不换方案、不清正在打的编码。
                    var followContext by remember {
                        mutableStateOf(SettingsPreferences.isCandidateLeftContextEnabled(context))
                    }
                    SettingsToggleItem(
                        icon = Icons.TwoTone.History,
                        title = "候选按前文排序",
                        subtitle = "按光标前的文字为该段候选排序；仅句中输入时生效，关闭后只看当前输入",
                        checked = followContext,
                        onCheckedChange = {
                            followContext = it
                            SettingsPreferences.setCandidateLeftContextEnabled(context, it)
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 「候选随选择调整」（默认开）：同上文下他没选首选词而选过的词，排候选时往前靠。
                    // 关掉只是停用：不再记新的，引擎也不再读；已学到的搭配留在文件里，重新打开继续生效。
                    var followChoice by remember {
                        mutableStateOf(SettingsPreferences.isCandidateSelectionBiasEnabled(context))
                    }
                    SettingsToggleItem(
                        icon = Icons.TwoTone.TouchApp,
                        title = "候选随选择调整",
                        subtitle = "同一上文中选过的词前移、改过的词后移；累计两次后生效",
                        checked = followChoice,
                        onCheckedChange = {
                            followChoice = it
                            SettingsPreferences.setCandidateSelectionBiasEnabled(context, it)
                        },
                    )
                })
            }

            item {
                // 「短语匹配长度」（用户 12-05）：「我的短语」出候选要打几位编码，中文、英文、数字可以共用一个值，也可以各自设。
                // 每条短语按自己的编码长度算门槛，短编码不会被长门槛打死；第 7 档是「打全」，不当成前 7 位。见 PhraseMatchPreferences。
                var phraseLengthUnified by remember { mutableStateOf(PhraseMatchPreferences.isUnified(context)) }
                var phraseLengthAll by remember { mutableIntStateOf(PhraseMatchPreferences.unifiedLength(context)) }
                var phraseLengths by remember {
                    mutableStateOf(PhraseKind.entries.associateWith { PhraseMatchPreferences.storedLength(context, it) })
                }
                SettingsSection(title = "短语匹配长度", content = {
                    Row(
                        modifier = Modifier.settingsSearchAnchor("统一设定")
                            .fillMaxWidth()
                            .toggleable(value = phraseLengthUnified, role = Role.Switch, onValueChange = { on ->
                                phraseLengthUnified = on
                                PhraseMatchPreferences.setUnified(context, on)
                                // 第一次切开时上面那个方法已把统一值写进没存过的那几项，这里重读一次让页面跟上。
                                phraseLengths = PhraseKind.entries.associateWith {
                                    PhraseMatchPreferences.storedLength(context, it)
                                }
                            })
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "统一设定",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "中文、英文、数字共用一个长度；关闭后分别设定",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = phraseLengthUnified, onCheckedChange = null,
                            colors = settingsSwitchColors())
                    }
                    if (phraseLengthUnified) {
                        SettingsRowDivider()
                        PhraseMatchLengthSlider(
                            heading = null,
                            subtitle = null,
                            length = phraseLengthAll,
                            sliderTag = "phrase-match-length-unified-slider",
                            onLengthChange = {
                                phraseLengthAll = it
                                PhraseMatchPreferences.setUnifiedLength(context, it)
                            },
                        )
                    } else {
                        PhraseKind.entries.forEach { kind ->
                            SettingsRowDivider()
                            val (heading, subtitle) = phraseKindText(kind)
                            PhraseMatchLengthSlider(
                                heading = heading,
                                subtitle = subtitle,
                                length = phraseLengths.getValue(kind),
                                sliderTag = "phrase-match-length-slider:${kind.name}",
                                onLengthChange = { length ->
                                    PhraseMatchPreferences.setLength(context, kind, length)
                                    phraseLengths = phraseLengths + (kind to length)
                                },
                            )
                        }
                    }
                })
            }

            item {
                val context = LocalContext.current
                val filesDir = context.filesDir
                var learning by remember {
                    mutableStateOf(
                        SettingsPreferences.getPrefsPublic(context).getBoolean(
                            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.PERSONAL_CHINESE_GLIDE_LEARNING_KEY,
                            true,
                        )
                    )
                }
                var stats by remember { mutableStateOf(com.kingzcheung.xime.glide.PersonalGlideCalibration.stats(filesDir)) }
                var sentenceRerank by remember {
                    mutableStateOf(
                        SettingsPreferences.getPrefsPublic(context).getBoolean(
                            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_GLIDE_SENTENCE_RERANK_KEY,
                            true,
                        )
                    )
                }
                SettingsSection(title = "滑行自学习", content = {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.AutoAwesome,
                        title = "本地滑行自学习",
                        subtitle = "记住你的指腹落点、常用词和改过的错，让中文滑行越用越准；只存本机，不上传",
                        checked = learning,
                        onCheckedChange = { on ->
                            learning = on
                            SettingsPreferences.getPrefsPublic(context).edit()
                                .putBoolean(
                                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.PERSONAL_CHINESE_GLIDE_LEARNING_KEY,
                                    on,
                                ).apply()
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Text(
                        text = "已学 ${stats.sampleCount} 条轨迹、${stats.phraseCount} 个短语、${stats.confusionCount} 处纠正",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    SettingsItem(
                        icon = Icons.AutoMirrored.TwoTone.Undo,
                        title = "还原默认滑行参数",
                        subtitle = "只恢复解码权重，保留指腹偏移、常用词和轨迹样本",
                        onClick = {
                            val hadCustom = com.kingzcheung.xime.glide.PersonalGlideCalibration.resetParams(filesDir)
                            android.widget.Toast.makeText(
                                context,
                                if (hadCustom) "已还原默认滑行参数" else "当前已是默认参数",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                            stats = com.kingzcheung.xime.glide.PersonalGlideCalibration.stats(filesDir)
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    SettingsItem(
                        icon = Icons.TwoTone.DeleteOutline,
                        title = "清空自学习数据",
                        subtitle = "删掉本机积累的轨迹、常用词、纠正记录与调参结果",
                        onClick = {
                            com.kingzcheung.xime.glide.PersonalGlideCalibration.clear(filesDir)
                            stats = com.kingzcheung.xime.glide.PersonalGlideCalibration.stats(filesDir)
                            android.widget.Toast.makeText(context, "已清空自学习数据", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    SettingsToggleItem(
                        icon = Icons.TwoTone.AutoFixHigh,
                        title = "滑行整句重排",
                        subtitle = "抬手后把前几名候选各自换成整句，按词模型挑最通顺的那句当首选；首选一时变差了就关掉，回到只按轨迹排",
                        checked = sentenceRerank,
                        onCheckedChange = { on ->
                            sentenceRerank = on
                            SettingsPreferences.getPrefsPublic(context).edit()
                                .putBoolean(
                                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_GLIDE_SENTENCE_RERANK_KEY,
                                    on,
                                ).apply()
                        },
                    )
                })
            }

            if (uiState.isEnabled) {
                item {
                    var spaceCommitEnabled by remember {
                        mutableStateOf(SettingsPreferences.isSpaceCommitAssociationEnabled(context))
                    }
                    var singleMode by remember {
                        mutableStateOf(SettingsPreferences.isSingleAssociationMode(context))
                    }
                    Column { SettingsSection(title = "联想行为", content = {
                        SettingsToggleItem(
                            icon = Icons.TwoTone.AutoAwesome,
                            title = "空格上屏联想候选",
                            subtitle = "有联想词时，按空格上屏第一个",
                            checked = spaceCommitEnabled,
                            onCheckedChange = {
                                spaceCommitEnabled = it
                                SettingsPreferences.setSpaceCommitAssociationEnabled(context, it)
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        AssociationModeRow(
                            title = "连续联想",
                            subtitle = "选了联想词后接着出下一批，接不上时自动停",
                            isSelected = !singleMode,
                            onClick = {
                                singleMode = false
                                SettingsPreferences.setAssociationSingleMode(context, false)
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        AssociationModeRow(
                            title = "单次联想",
                            subtitle = "选一个联想词就停，下次打字再出",
                            isSelected = singleMode,
                            onClick = {
                                singleMode = true
                                SettingsPreferences.setAssociationSingleMode(context, true)
                            }
                        )
                    })
                    // 「退格直接删字」「删字后给同音字」11-01 搬到 按键与手势 › 删除键，这里只指个路，不放第二个开关。
                    SettingsNote("退格直接删字、删字后给同音字在「按键与手势 › 删除键」。", jumps = listOf("按键与手势 › 删除键"))
                    }
                }
            }

            item {
                // 与键盘菜单「无痕」是同一个开关，两边改动立即互相反映。
                val toggles = com.kingzcheung.xime.ui.keyboard.rememberQuickToggleStates()
                SettingsSection(title = "无痕", content = {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.VisibilityOff,
                        title = "无痕模式",
                        subtitle = "不学习打过的词，不记录剪贴板",
                        checked = toggles.incognito,
                        onCheckedChange = { SettingsPreferences.setIncognito(context, it) }
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 删掉刚上屏的词不学习（B站反馈 10-31，默认开）；无痕开着时本来就什么都不学，置灰。
                    var unlearnRejected by remember { mutableStateOf(SettingsPreferences.isUnlearnRejectedCommit(context)) }
                    SettingsToggleItem(
                        icon = Icons.AutoMirrored.TwoTone.Backspace,
                        title = "删掉刚打的词不学习",
                        subtitle = "刚上屏又被删掉的词，不记进词库和联想",
                        checked = unlearnRejected,
                        onCheckedChange = {
                            unlearnRejected = it
                            SettingsPreferences.setUnlearnRejectedCommit(context, it)
                        },
                        lockMessage = if (toggles.incognito) "无痕模式开着时不需要" else null,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 锁定词序（专业打字手，11-18，默认关）：候选顺序固定，每个位置都能盲打。
                    var lockWordOrder by remember { mutableStateOf(SettingsPreferences.isLockWordOrder(context)) }
                    SettingsToggleItem(
                        icon = Icons.TwoTone.Lock,
                        title = "锁定词序",
                        subtitle = "候选顺序固定，不随使用改变，也不记新词",
                        checked = lockWordOrder,
                        onCheckedChange = {
                            lockWordOrder = it
                            SettingsPreferences.setLockWordOrder(context, it)
                        },
                        lockMessage = if (toggles.incognito) "无痕模式开着时不需要" else null,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 学习标记（用户 11-19 要开关；11-25 小铅笔换成小圆点；11-27 他要笔／点／关自己选，默认点）：关掉只是不画，照常学习。
                    var learnedMarkStyle by remember { mutableStateOf(SettingsPreferences.learnedMarkStyle(context)) }
                    LearnedMarkChoice(learnedMarkStyle) {
                        learnedMarkStyle = it
                        SettingsPreferences.setLearnedMarkStyle(context, it)
                    }
                })
            }

            item {
                LearningDataControls(
                    unique = uiState.cacheSize, observations = uiState.observations,
                    profileSize = uiState.profileSize, busy = uiState.isSaving,
                    status = uiState.learningStatus,
                    selectionPairs = uiState.selectionPairs?.toString() ?: "—",
                    onSave = viewModel::saveUserData, onRefresh = viewModel::refreshCacheSize,
                    onExport = { exportFile.launch("CfIME-personal-learning.json") },
                    // 不按类型筛：md、srt 等在很多手机上没有 text/plain 类型，选了再看内容是不是文字（用户 11-15：md 都选不了）
                    onImport = { importFile.launch(arrayOf("*/*")) },
                    onOpenBlocked = onOpenBlockedAssociations,
                )
            }
        }
    }
}

@Composable
internal fun PredictionSwitches(chineseEnabled: Boolean, loading: Boolean, onChineseChange: (Boolean) -> Unit) {
    SettingsSection(title = "功能开关") {
        SettingsToggleItem(
            icon = Icons.TwoTone.AutoAwesome,
            title = "中文上屏联想",
            subtitle = "上屏后提示常接的中文词语",
            checked = chineseEnabled,
            onCheckedChange = onChineseChange,
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.PREDICTION,
            // 模型加载中不能再拨：加载在后台线程里取消不掉，这时关掉，加载跑完模型又装回去，开关显示关、联想实际还开着。
            enabled = !loading,
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        HorizontalDivider()
        EnglishSuggestionToggles()
    }
}

@Composable
private fun AssociationModeRow(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.settingsSearchAnchor(title)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(selected = isSelected, onClick = onClick)
    }
}

/**
 * 短语匹配长度的滑条： [heading] 为 null 时只有一行「长度」，否则先写一类的名字和示例编码。
 * 右侧一直显示当前档位的说法，滑条下面标 1 到 6 和「全」。
 */
@Composable
private fun PhraseMatchLengthSlider(
    heading: String?,
    subtitle: String?,
    length: Int,
    sliderTag: String,
    onLengthChange: (Int) -> Unit,
) {
    var slider by remember(length) { mutableFloatStateOf(length.toFloat()) }
    val shown = slider.roundToInt()
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
        if (heading != null) {
            Text(heading, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("长度", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f))
            Text(phraseMatchLengthText(shown), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = slider,
            onValueChange = { slider = it },
            onValueChangeFinished = {
                val next = slider.roundToInt()
                if (next != length) onLengthChange(next)
            },
            valueRange = PhraseMatchPreferences.MIN_LENGTH.toFloat()..PhraseMatchPreferences.MAX_LENGTH.toFloat(),
            // 1..7 共 7 档，中间 5 格。
            steps = PhraseMatchPreferences.MAX_LENGTH - PhraseMatchPreferences.MIN_LENGTH - 1,
            modifier = Modifier.testTag(sliderTag),
        )
        SliderScaleMarks(
            range = PhraseMatchPreferences.MIN_LENGTH.toFloat()..PhraseMatchPreferences.MAX_LENGTH.toFloat(),
            marks = (PhraseMatchPreferences.MIN_LENGTH until PhraseMatchPreferences.FULL)
                .map { SliderMark(it.toFloat(), "$it") } +
                SliderMark(PhraseMatchPreferences.FULL.toFloat(), "全"),
            highlight = length.toFloat(),
        )
    }
}

/** 一类的名字和示例编码：界面上要的说法，不放进偏好存储。 */
private fun phraseKindText(kind: PhraseKind): Pair<String, String> = when (kind) {
    PhraseKind.CHINESE -> "中文短语" to "拼音编码，如 nihao"
    PhraseKind.ENGLISH -> "英文短语" to "字母编码，如 yx"
    PhraseKind.DIGITS -> "数字短语" to "数字编码，如 12345"
}

/** 档位的说法：1 到 6 是「打满 N 位」，7 是「打全」（编码多长就打多长，不是前 7 位）。 */
private fun phraseMatchLengthText(length: Int): String =
    if (length >= PhraseMatchPreferences.FULL) "打全" else "打满 $length 位"

@Composable
internal fun LearningDataControls(
    unique: Int, observations: Long, profileSize: Int, busy: Boolean, status: String,
    /** 已学搭配条数，读不到时是「—」：异步读，不堵设置页。 */
    selectionPairs: String = "—",
    onSave: () -> Unit, onRefresh: () -> Unit, onExport: () -> Unit, onImport: () -> Unit,
    /** 进「不再推荐的搭配」：这些搭配写在与学习数据同一个目录里，所以入口放在这一节。 */
    onOpenBlocked: () -> Unit,
) {
    SettingsSection(title = "用户学习数据") {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("本机学习：$unique 种组合 · 累计 $observations 次")
            Text("个人语料方案：$profileSize 条联想", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("已学搭配 $selectionPairs 条", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("打字时自动学习，可导入导出。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Stack actions so large fonts and narrow keyboards cannot clip labels.
            Button(onClick = onExport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("导出文件") }
            OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("导入学习文件") }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        }
        SettingsRowDivider()
        SettingsItem(
            icon = Icons.TwoTone.NotInterested,
            title = "不再推荐的搭配",
            subtitle = "查看并撤销长按联想词时选过「不再推荐」的搭配",
            onClick = onOpenBlocked,
            showArrow = true,
        )
    }
}
