package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import com.kingzcheung.xime.settings.PinGroups
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.settings.PhraseLineBreaks
import com.kingzcheung.xime.settings.PinnedGroup
import com.kingzcheung.xime.settings.PinnedWords
import com.kingzcheung.xime.viewmodel.CustomPhraseUiState
import com.kingzcheung.xime.viewmodel.CustomPhraseViewModel
import com.kingzcheung.xime.viewmodel.MAX_PHRASE_PLACE
import com.kingzcheung.xime.viewmodel.PinnedWord
import com.kingzcheung.xime.viewmodel.phrasePlace
import kotlinx.coroutines.withTimeoutOrNull

/** 取消固定后留给撤回的时间，到点才真正写进引擎。 */
private const val UNPIN_UNDO_MILLIS = 3_000L

/**
 * 词库：我的短语（打编码出固定短语）、导入词库（下载/导入、开关、删除）、删掉的候选（旧版本藏起来的词）、
 * 查词（一个词在内置词库、导入词库、我的短语里有没有，编码是什么）。四个标签同一种排法：顶部一个输入框，
 * 下面一行一条，连成和其他设置页一样的卡片（SettingsGroupRow），不放说明段落。短语对所有键盘通用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionarySettingsContent(
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onCellDictionaries: () -> Unit = {},
    onContribute: () -> Unit = {},
) {
    var selectedDictTab by remember { mutableIntStateOf(0) }
    val customPhraseVM: CustomPhraseViewModel = viewModel(key = "dict_custom_phrase")
    val customPhraseState by customPhraseVM.uiState.collectAsStateWithLifecycle()
    // 取消固定后的「撤回」提示条挂在这页的 Scaffold 上，固定的词那一栏要用同一个 state。
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { customPhraseVM.loadShared() }
    // 页面整体让到键盘上方：键盘开着时右下角「+」也点得到（11-03 平板复现：键盘盖住了添加按钮）。
    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("词库") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = { TextButton(onClick = onContribute) { Text("贡献") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        floatingActionButton = {
            if (selectedDictTab == 0) {
                FloatingActionButton(
                    onClick = { customPhraseVM.showAddDialog() },
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(Icons.Default.Add, contentDescription = "添加短语", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            PrimaryTabRow(selectedTabIndex = selectedDictTab, containerColor = MaterialTheme.colorScheme.surface) {
                listOf("我的短语", "导入词库", "删掉的候选", "查词").forEachIndexed { index, title ->
                    // 四个标签平分一行，窄屏一格不到 90dp：文字标签自带左右各 16dp 留白，「删掉的候选」放不下
                    // 被截成「删掉的候」（#352）。自己排内容，左右只留 4dp。
                    Tab(selected = selectedDictTab == index, onClick = { selectedDictTab = index }) {
                        Box(Modifier.height(48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text(title, maxLines = 1, softWrap = false, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            when (selectedDictTab) {
                1 -> CellDictionarySettingsContent(onBack = onBack, embedded = true)
                2 -> T9SuppressionPanel()
                3 -> DictionaryLookupPanel()
                else -> CustomPhraseTabContent(viewModel = customPhraseVM, uiState = customPhraseState,
                    snackbarHostState = snackbarHostState)
            }
        }
    }
}

/** The search box every tab starts with. */
@Composable
internal fun DictionarySearchField(value: String, onValueChange: (String) -> Unit, placeholder: String,
                                   modifier: Modifier = Modifier,
                                   shape: androidx.compose.ui.graphics.Shape = OutlinedTextFieldDefaults.shape,
                                   leadingIcon: (@Composable () -> Unit)? = null,
                                   trailingIcon: (@Composable () -> Unit)? = null) {
    // 进页面不抢焦点、不弹键盘：手指按到搜索框才允许它拿焦点（11-03：从键盘菜单进词库时搜索框自己弹出键盘）。
    var touched by remember { mutableStateOf(false) }
    OutlinedTextField(value = value, onValueChange = onValueChange, placeholder = { Text(placeholder) },
        singleLine = true, shape = shape, leadingIcon = leadingIcon, trailingIcon = trailingIcon, modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); touched = true }
            }
            .focusProperties { canFocus = touched })
}

/** A tab with nothing to list: one plain line in the middle. */
@Composable
internal fun DictionaryEmptyLine(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 导入短语那里的说明：文件每行几列、认哪些别的格式。 */
private const val PHRASE_FILE_FORMAT = "每行：短语 Tab 编码 Tab 排序 Tab 固定在第几位，后两列可不填" +
    "（只填固定位置时排序留空）。也认 Gboard 导出的个人词库、搜狗和 QQ 拼音的短语（编码,位置=短语）"

@Composable
private fun CustomPhraseTabContent(
    viewModel: CustomPhraseViewModel,
    uiState: CustomPhraseUiState,
    snackbarHostState: SnackbarHostState,
) {
    val listState = rememberLazyListState()
    // 固定的词：同一个词只占一行，几个编码并排。点了取消的先进「待生效」，列表里先当它没了。
    val pinnedGroups = remember(uiState.pins, uiState.pendingUnpins, uiState.searchQuery) {
        val pending = uiState.pendingUnpins.toSet()
        PinnedWords.search(PinnedWords.group(uiState.pins.filterNot { it in pending }), uiState.searchQuery)
    }
    // 详情窗口按词打开，内容每回都用上面这份列表重算：取消一条少一条，整组没了窗口也跟着关。
    var detailWord by remember { mutableStateOf<String?>(null) }
    val detailGroup = pinnedGroups.firstOrNull { it.word == detailWord }
    LaunchedEffect(detailGroup) { if (detailGroup == null && detailWord != null) detailWord = null }

    // 取消的那一笔：提示条挂 3 秒，点「撤回」就整个不算，到期才写进引擎。用 Indefinite 自己计时，
    // 系统的 Short/Long 不是 3 秒。又取消了一笔时这里随待生效的东西一起重启，提示条换成新的，不排队。
    LaunchedEffect(uiState.pendingUnpins) {
        val pending = uiState.pendingUnpins
        if (pending.isEmpty()) return@LaunchedEffect
        val word = PhraseLineBreaks.shown(pending.first().word)
        val message = if (pending.size > 1) "已取消 $word · ${pending.size} 处固定" else "已取消 $word 的固定"
        val result = withTimeoutOrNull(UNPIN_UNDO_MILLIS) {
            snackbarHostState.showSnackbar(message, actionLabel = "撤回", duration = SnackbarDuration.Indefinite)
        }
        if (result == SnackbarResult.ActionPerformed) viewModel.undoUnpin()
        else {
            snackbarHostState.currentSnackbarData?.dismiss()
            viewModel.commitUnpin()
        }
    }
    // 离开页面：还没到期的取消立刻生效，不把「已经没了」的固定悬在半空。
    DisposableEffect(Unit) { onDispose { viewModel.commitUnpin() } }
    // 从文件导入短语（#298）：Gboard 导出的个人词库，或每行「短语 Tab 编码」的文本。
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importPhrases) }
    // 导出我的短语：和导入同一种格式，再导入原样还原（排序、固定位置都在）。
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(viewModel::exportPhrases) }
    LazyColumn(state = listState, modifier = Modifier.settingsGutterScroll(listState).fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp)) {
        item {
            DictionarySearchField(uiState.searchQuery, viewModel::setSearchQuery, "搜索短语或编码",
                Modifier.fillMaxWidth().padding(bottom = 12.dp))
        }
        item(key = "phrase_import") {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { importLauncher.launch(arrayOf("text/*")) },
                        modifier = Modifier.testTag("phrase-import")) { Text("从文件导入短语") }
                    if (uiState.entries.isNotEmpty())
                        TextButton(onClick = { exportLauncher.launch("我的短语.txt") },
                            modifier = Modifier.testTag("phrase-export")) { Text("导出短语") }
                }
                Text(uiState.importMessage ?: PHRASE_FILE_FORMAT,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            uiState.isLoading -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            uiState.groups.isEmpty() -> item { DictionaryEmptyLine("还没有短语，点 + 添加") }
            uiState.filteredGroups.isEmpty() -> item { DictionaryEmptyLine("没有找到") }
            else -> itemsIndexed(uiState.filteredGroups, key = { _, group -> "cp_${group.word}" }) { row, group ->
                // 一条是一组：同内容的行合成一条，编码斜杠并排。编辑、删除按组自己带着的行走，不用组的序号。
                SettingsGroupRow(row, uiState.filteredGroups.size) {
                    val shownWord = PhraseLineBreaks.shown(group.word)
                    SettingsListRow(shownWord, group.codeText,
                        Modifier.clickable { viewModel.setEditing(group); viewModel.showEditDialog() }) {
                        IconButton(onClick = { viewModel.deleteGroup(group.rows) }) {
                            Icon(Icons.Default.Delete, contentDescription = "删除$shownWord",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        // 固定的词：长按候选「固定」「固定在第 N 位」的，和短语填了第几位的。同一份 cyime_pins.txt，在这里能取消。
        // 同一个词在几个键盘下各存一条，列表里合成一行、编码并排；点行看逐条，右边的取消固定把整个词一起取消。
        if (!uiState.isLoading && pinnedGroups.isNotEmpty()) {
            item(key = "pins_title") { SettingsGroupTitle("固定的词", Modifier.padding(top = 12.dp)) }
            itemsIndexed(pinnedGroups, key = { _, group -> "pin_${group.word}" }) { row, group ->
                SettingsGroupRow(row, pinnedGroups.size) {
                    SettingsListRow(PhraseLineBreaks.shown(group.word), "编码 ${group.codeText}",
                        Modifier.clickable { detailWord = group.word }) {
                        // 一行是一个词：这里的取消固定把这个词在所有编码下的固定一起取消，3 秒内能撤回。
                        TextButton(onClick = { viewModel.stageUnpin(group.pins) }) { Text("取消固定") }
                    }
                }
            }
        }
    }

    if (detailGroup != null) {
        PinnedDetailSheet(group = detailGroup, snackbarHostState = snackbarHostState,
            onCancel = { pin -> viewModel.stageUnpin(listOf(pin)) },
            onDismiss = { detailWord = null })
    }

    if (uiState.showAddDialog) {
        PhraseEditDialog(
            title = "添加短语",
            word = uiState.editWord,
            code = uiState.editCode,
            weight = uiState.editWeight,
            place = uiState.editPlace,
            onWordChange = viewModel::setEditWord,
            onCodeChange = viewModel::setEditCode,
            onWeightChange = viewModel::setEditWeight,
            onPlaceChange = viewModel::setEditPlace,
            onConfirm = { viewModel.addEntry(uiState.editWord, uiState.editCode, uiState.editWeight.toIntOrNull(),
                phrasePlace(uiState.editPlace)); viewModel.hideAddDialog() },
            onDismiss = viewModel::hideAddDialog,
        )
    }
    if (uiState.showEditDialog) {
        PhraseEditDialog(
            title = "编辑短语",
            word = uiState.editWord,
            code = uiState.editCode,
            weight = uiState.editWeight,
            place = uiState.editPlace,
            // 无编码的组只填内容和编码（填了编码就搬进短语表）：权重、固定位本来就没地方写。
            showExtras = uiState.editCoded,
            onWordChange = viewModel::setEditWord,
            onCodeChange = viewModel::setEditCode,
            onWeightChange = viewModel::setEditWeight,
            onPlaceChange = viewModel::setEditPlace,
            onConfirm = { viewModel.updateGroup(uiState.editRows, uiState.editWord, uiState.editCode,
                uiState.editWeight.toIntOrNull(), phrasePlace(uiState.editPlace)); viewModel.hideEditDialog() },
            onDismiss = viewModel::hideEditDialog,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PhraseEditDialog(
    title: String,
    word: String,
    code: String,
    weight: String,
    place: String,
    onWordChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onWeightChange: (String) -> Unit,
    onPlaceChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** 显示权重和「固定在第几位」：无编码的组不显示，它的编码是按读音算的，这两项没有地方写。 */
    showExtras: Boolean = true,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowInsetsPadding(SheetOuterInsets),
        sheetState = rememberModalBottomSheetState(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        contentWindowInsets = sheetContentInsets,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            // 短语可以多行（发票抬头、地址）：回车换行，粘贴多行原样保留。
            OutlinedTextField(value = word, onValueChange = onWordChange,
                label = { Text("短语") }, maxLines = 6, modifier = Modifier.fillMaxWidth())
            // 编码可以留空，也可以写多个（斜杠分隔）：留空的靠读音进候选，保存时写进另一份文件。
            OutlinedTextField(value = code, onValueChange = onCodeChange,
                label = { Text("编码") }, placeholder = { Text("留空则按短语读音匹配，多个以 / 分隔") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            if (showExtras) {
                OutlinedTextField(value = weight, onValueChange = onWeightChange,
                    label = { Text("排序(可不填，数字大的在前)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                // 搜狗「zm,1=」那样指定第几位：锁在这个位置，别的词照常学习；各键盘按自己打出的编码固定。
                OutlinedTextField(value = place, onValueChange = onPlaceChange,
                    label = { Text("固定在第几位(可不填，1–$MAX_PHRASE_PLACE)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth())
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onConfirm, enabled = word.isNotBlank()) { Text("保存") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * 「固定的词」的详情：标题是词，下面一条固定一行（编码、位次、取消）。弹层和 [PhraseEditDialog] 同一个样式。
 * 条目不在这个函数里存：外面每回按当前列表算好 [group] 传进来，取消一条这里就少一行；
 * 这一组没了（取消光了、或者上面关掉了弹层），外面就不再调这个函数。
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PinnedDetailSheet(
    group: PinnedGroup,
    snackbarHostState: SnackbarHostState,
    onCancel: (PinnedWord) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.windowInsetsPadding(SheetOuterInsets),
        sheetState = rememberModalBottomSheetState(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        contentWindowInsets = sheetContentInsets,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(PhraseLineBreaks.shown(group.word), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            group.pins.forEach { pin ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pin.code, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(PinnedWords.placeText(pin.place), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onCancel(pin) }) { Text("取消") }
                }
            }
            // 弹层盖住了页面底部的提示条，这里挂同一个 SnackbarHostState：取消一条以后还能点「撤回」。
            SnackbarHost(snackbarHostState)
            Spacer(Modifier.height(8.dp))
        }
    }
}
