package com.kingzcheung.xime

import android.os.Bundle
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.kingzcheung.xime.ui.settings.settingsSwitchColors
import kotlin.math.roundToInt
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import com.kingzcheung.xime.ui.keyboard.ShiftKeyIcons
import androidx.compose.material.icons.automirrored.filled.Backspace
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.letterKeyboardFrame
import com.kingzcheung.xime.ui.keyboard.resolvedQwertyStagger
import androidx.compose.material.icons.filled.MoreVert
import com.kingzcheung.xime.ui.settings.DictionaryEmptyLine
import com.kingzcheung.xime.ui.settings.SettingsListRow
import com.kingzcheung.xime.ui.settings.SettingsNote
import com.kingzcheung.xime.ui.settings.SettingsRowDivider
import com.kingzcheung.xime.ui.settings.SettingsSection
import com.kingzcheung.xime.ui.settings.settingsVerticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.customLayoutKeyColors
import com.kingzcheung.xime.ui.theme.XimeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CustomLayoutActivity : ComponentActivity() {
    companion object { const val EXTRA_LANGUAGE = "layout_menu_language" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { com.kingzcheung.xime.ui.i18n.ProvideUiTranslations {
            var darkMode by remember { mutableIntStateOf(SettingsPreferences.getDarkMode(this)) }
            var themeId by remember { mutableStateOf(SettingsPreferences.getKeyboardTheme(this)) }
            DisposableEffect(Unit) {
                val prefs = SettingsPreferences.getPrefsPublic(this@CustomLayoutActivity)
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                    darkMode = SettingsPreferences.getDarkMode(this@CustomLayoutActivity)
                    themeId = SettingsPreferences.getKeyboardTheme(this@CustomLayoutActivity)
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val dark = when (darkMode) { 0 -> false; 1 -> true; else -> isSystemInDarkTheme() }
            SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            // Match MainActivity and the IME: do not fall back to the YAML dark-theme ID.
            XimeTheme(darkTheme = dark, themeId = themeId) {
                Surface(Modifier.fillMaxSize()) { com.kingzcheung.xime.ui.settings.SettingsWidthLimit {
                    CustomLayoutManager(themeId, dark,
                        initialLanguage = intent.getStringExtra(EXTRA_LANGUAGE)?.let(InputLanguage::fromId),
                        editSymbols = intent.getBooleanExtra("edit_symbols", false),
                        symbolTarget = intent.getStringExtra("symbol_target"),
                        createNew = savedInstanceState == null && intent.getBooleanExtra("create_layout", false)) { finish() }
                } }
            }
        }}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomLayoutManager(themeId: String, dark: Boolean, createNew: Boolean = false,
    editSymbols: Boolean = false, symbolTarget: String? = null, initialLanguage: InputLanguage? = null, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    /**
     * 空白新建时填的来源：当前正在用的那套布局的 id（与落点校准认的「当前键盘」同一个判断）。
     * 只在新建那一刻读一次；编辑器怎么展示、怎么改，下一单做。
     */
    val currentLayoutId = remember(context) {
        InputProfiles.current(SettingsPreferences.getCurrentSchema(context)).layout.id
    }
    var layouts by remember { mutableStateOf<List<CustomKeyboardLayout>>(emptyList()) }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var rowText by rememberSaveable { mutableStateOf("") }
    var widthText by rememberSaveable { mutableStateOf("") }
    var red by rememberSaveable { mutableStateOf(false) }
    var redMoved by rememberSaveable { mutableStateOf(true) }
    var source by rememberSaveable { mutableStateOf("") }
    /** 正在编辑的布局的外框模板标识；新建与旧布局都走规范值，空串时草稿按行形状推断。 */
    var frameId by rememberSaveable { mutableStateOf("") }
    var pickingSource by remember { mutableStateOf(false) }
    /** 「来源布局」那一项的可选值：只取决于存着的布局与当前这一份草稿，不随按键排列变。 */
    val sourceOptions = remember(layouts, id, source) { layoutSourceOptions(layouts, id, source) }
    var selected by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var importedExactSwipe by remember { mutableStateOf(DoublePinyinSchemes.importedExactSwipe(context)) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf(false) }
    var symbols by rememberSaveable { mutableStateOf(editSymbols) }
    // 首次读取期间旋转也要继续新建。恢复已有草稿时，不能再用空白布局覆盖它。
    var pendingCreate by rememberSaveable { mutableStateOf(createNew) }
    if (symbols) {
        com.kingzcheung.xime.ui.settings.QwertySymbolEditor(
            onBack = { if (editSymbols) close() else symbols = false }, initialTarget = symbolTarget)
        return
    }
    fun edit(layout: CustomKeyboardLayout) {
        id = layout.id; name = layout.name; rowText = layout.withSpareSlot().rows.joinToString("/") { it.joinToString(",") }
        widthText = encodeWidths(layout.widths)
        red = layout.redVowels; redMoved = layout.redMoved; source = layout.source; selected = null; message = ""
        frameId = layout.frame.storageId
    }
    fun draft(): CustomKeyboardLayout {
        val rows = rowText.split('/').map { it.split(',') }
        val resolvedFrameId = frameId.ifEmpty { CustomKeyboardLayout.defaultFrameIdForRows(rows) }
        return CustomKeyboardLayout(id.orEmpty(), name.trim(), rows, red, redMoved,
            decodeWidths(widthText), source, frameId = resolvedFrameId)
    }
    fun update(layout: CustomKeyboardLayout) {
        rowText = layout.rows.joinToString("/") { it.joinToString(",") }
        widthText = encodeWidths(layout.widths)
    }
    fun back() { if (id != null) discard = true else close() }
    BackHandler { back() }
    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.load(context) } }
            .onSuccess {
                layouts = it
                if (pendingCreate && id == null) edit(CustomKeyboardLayout.fresh(currentLayoutId))
                pendingCreate = false
            }
            .onFailure { message = "无法读取布局：${it.message}" }
    }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == CustomKeyboardLayouts.STATUS) message = prefs.getString(key, "").orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(if (id == null) "布局管理" else "编辑布局") },
                navigationIcon = {
                    IconButton(onClick = { back() }, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface)
            )
        },
        floatingActionButton = {
            if (id == null) FloatingActionButton(onClick = { if (!busy) edit(CustomKeyboardLayout.fresh(currentLayoutId)) },
                containerColor = MaterialTheme.colorScheme.primary) {
                Icon(Icons.Default.Add, contentDescription = "新建布局", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    ) { paddingValues ->
    val page = Modifier.fillMaxSize().padding(paddingValues).imePadding()
    if (id == null) {
        com.kingzcheung.xime.ui.settings.LayoutMenuManagement(initialLanguage, message, page) {
            SettingsSection(title = com.kingzcheung.xime.ui.settings.KEY_EDITOR_TITLE) {
                SettingsListRow("26键", "固定字母排列 · 各输入方案共用符号") {
                    TextButton(onClick = { symbols = true }) { Text("编辑符号") }
                }
            }
            SettingsSection(title = "我的布局") {
                if (layouts.isEmpty()) DictionaryEmptyLine("还没有自定义布局，点 + 新建")
                layouts.forEachIndexed { index, layout ->
                    if (index > 0) SettingsRowDivider()
                    CustomLayoutRow(layout, enabled = !busy, onEdit = { edit(layout) },
                        onCopy = { edit(layout.copy(id = CustomKeyboardLayout.fresh().id, name = (layout.name.take(27) + " 副本"),
                            source = rootCopySource(layout))) },
                        onDelete = { deleteId = layout.id })
                }
            }
            if (layouts.any { it.mergedGroups.isNotEmpty() }) SettingsSection(title = "导入方案配合并键") {
                com.kingzcheung.xime.ui.settings.SettingsToggleItem(Icons.Filled.MoreVert, "滑动精确选字母",
                    "导入的方案（如万象 Pro）用在合并键布局上时，左滑、右滑只选键上的那一个字母。" +
                        "打开后每次部署要多编一份很大的拼写索引，带辅助码的方案可能多等几分钟；" +
                        "关着时点按和滑动都按键上任一字母查词，部署和 26 键一样快。自带拼音和双拼不受这个开关影响",
                    checked = importedExactSwipe,
                    lockMessage = if (busy) "正在应用更改" else null,
                    onCheckedChange = { on ->
                        importedExactSwipe = on
                        busy = true
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.setImportedExactSwipe(context, on) } }
                                .onFailure { message = "无法应用：${it.message}"; importedExactSwipe = !on }
                            busy = false
                        }
                    })
            }
            SettingsNote("可调整字母排列和键宽，保留原词库。自建的单字母布局可用于英文直接输入、英文单词和日文罗马字。")
            if (message.isNotBlank()) SettingsNote(message)
        }
    } else {
        Column(page.settingsVerticalScroll().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsSection(title = "布局名称") {
            OutlinedTextField(value = name, onValueChange = { name = it.take(32) }, label = { Text("布局名称") },
                modifier = Modifier.fillMaxWidth().padding(16.dp), singleLine = true, enabled = !busy)
            }
            val layout = draft()
            SettingsSection(title = "按键排列") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("长按字母键 0.3 秒后拖动换位。点按可调宽、合并或拆分。", style = MaterialTheme.typography.bodySmall)
            if (layout.mergedGroups.isNotEmpty()) Text("左滑输入合并键的前一个字母，右滑输入后一个字母，可在「按键与手势」里关闭。",
                style = MaterialTheme.typography.bodySmall)
            Text("调宽后，同排其他键会缩窄。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val prefs = rememberKeyboardInputPreferences()
            var autoShift by remember { mutableFloatStateOf(1.5f) }
            var autoDelete by remember { mutableFloatStateOf(1.5f) }
            if (layout.frame.supportsRowSideKeyWidths) Text("Shift 和退格可单独调宽，默认跟随方案和屏宽。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CustomLayoutGrid(layout, selected, !busy, themeId, dark, prefs, { shift, delete ->
                autoShift = shift
                autoDelete = delete
            }, { selected = it }, { from, to ->
                val changed = layout.swap(from, to)
                if (changed == layout && from != to) message = "跨行交换需要相同宽度；请先拆分合并键。"
                update(changed)
            })
            if (layout.frame.supportsSpareSlot) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("中排显示分号键")
                    Text("在第二排增加分号键，也可长按拖到其他位置", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = layout.hasSemicolon(), onCheckedChange = { update(layout.setSemicolonEnabled(it)); selected = null }, enabled = !busy,
                    colors = settingsSwitchColors())
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selected?.let { update(layout.merge(it)) }; selected = null },
                    enabled = !busy && selected != null && layout.merge(selected!!) != layout) { Text("合并右侧") }
                OutlinedButton(onClick = { selected?.let { update(layout.split(it)) }; selected = null },
                    enabled = !busy && selected?.length == 2) { Text("拆分") }
                TextButton(onClick = { update(layout.copy(rows = layout.frame.editorResetRows, widths = emptyMap())); selected = null }, enabled = !busy) { Text("恢复原位") }
            }
            val adjusting = selected?.takeIf { key -> key != CustomKeyboardLayout.EMPTY_SLOT && (layout.supportsSideKey(key) || layout.rows.any { key in it }) }
            if (adjusting != null) {
                val side = layout.supportsSideKey(adjusting)
                val min = if (side) CustomKeyboardLayout.MIN_SIDE_WIDTH else CustomKeyboardLayout.MIN_WIDTH
                val value = layout.widths[adjusting] ?: when (adjusting) {
                    CustomKeyboardLayout.SHIFT -> autoShift
                    CustomKeyboardLayout.DELETE -> autoDelete
                    else -> adjusting.length.toFloat()
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("「${layoutKeyName(adjusting)}」键宽", modifier = Modifier.weight(1f))
                    Text(if (side && adjusting !in layout.widths) "自动" else "${"%.1f".format(value)} 格", style = MaterialTheme.typography.labelLarge)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("窄", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = value.coerceIn(min, CustomKeyboardLayout.MAX_WIDTH),
                        onValueChange = { update(layout.withWidth(adjusting, it)) },
                        valueRange = min..CustomKeyboardLayout.MAX_WIDTH,
                        steps = ((CustomKeyboardLayout.MAX_WIDTH - min) * 10).roundToInt() - 1, enabled = !busy,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    Text("宽", style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = { update(layout.copy(widths = layout.widths - adjusting)) },
                        enabled = !busy && adjusting in layout.widths) { Text("默认") }
                }
            }
            }
            }
            SettingsSection(title = "学习来源") {
            SettingsListRow("来源布局", "决定它学到的落点记在哪一份数据里。",
                Modifier.clickable(enabled = !busy) { pickingSource = true }) {
                Text(sourceOptions.firstOrNull { it.first == source }?.second.orEmpty(),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            }
            SettingsSection(title = "按键强调") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("强调元音 A E I O U", modifier = Modifier.weight(1f))
                Switch(checked = red, onCheckedChange = { red = it }, enabled = !busy, colors = settingsSwitchColors())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("强调改位字母", modifier = Modifier.weight(1f))
                Switch(checked = redMoved, onCheckedChange = { redMoved = it }, enabled = !busy, colors = settingsSwitchColors())
            }
            Text("开启后，对应字母的文字和按键底色随主题强调；两个选项均关闭时使用普通按键颜色。备用空位不显示在键盘中。只有开启“中排显示分号键”才增加分号按键。", style = MaterialTheme.typography.bodySmall)
            }
            }
            Button(modifier = Modifier.fillMaxWidth(), enabled = !busy && layout.valid(), onClick = {
                busy = true; message = "正在保存布局…"
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.save(context, layout); CustomKeyboardLayouts.load(context) } }
                        .onSuccess { layouts = it; id = null; message = SettingsPreferences.getPrefsPublic(context).getString(CustomKeyboardLayouts.STATUS, "已保存").orEmpty() }
                        .onFailure { message = "保存失败：${it.message}" }
                    busy = false
                }
            }) { Text(if (busy) "保存中…" else "保存布局") }
            if (message.isNotBlank()) SettingsNote(message)
        }
    }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("放弃未保存的修改？") },
        confirmButton = { TextButton(onClick = { discard = false; id = null }) { Text("放弃") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
    if (pickingSource) AlertDialog(onDismissRequest = { pickingSource = false }, title = { Text("来源布局") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("改了以后，学到的落点会记到另一套数据里，原来那套留在原处。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp))
                sourceOptions.forEach { (value, label) ->
                    val choose = { source = value; pickingSource = false }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = choose),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = value == source, onClick = choose)
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (value == source) FontWeight.Medium else FontWeight.Normal)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickingSource = false }) { Text("取消") } })
    deleteId?.let { target -> AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("删除自定义布局？") },
        text = { Text("仅删除此布局，保留词库和学习记录。若正在使用此布局，将切换至中文 26 键。") },
        confirmButton = { TextButton(onClick = {
            deleteId = null; busy = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { CustomKeyboardLayouts.delete(context, target); CustomKeyboardLayouts.load(context) } }
                    .onSuccess { layouts = it; message = "布局已删除" }.onFailure { message = "删除失败：${it.message}" }
                busy = false
            }
        }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleteId = null }) { Text("取消") } }) }
}

/**
 * 「来源布局」那一项的可选值：26 键那几套内置排列（含 Colemak、Typewise 这类）、14 键、17 键，再是别的自建
 * 布局，最后是「这套布局自己」（空串＝自己就是基础）。
 *
 * 名字都用布局自己的名字（内置排列的名字、14 键/17 键、其他自建布局的名字），不另起一套说法。
 * 存着的值不在这几项里时（例如从九键新建的布局，记下来的来源是九键）把它自己也列进去，
 * 否则当前那一项就标不出来。
 *
 * internal 而不是 private：这份「哪一项是当前值、有哪些可选」的排法由测试核着，界面怎么画不归它。
 */
internal fun layoutSourceOptions(layouts: List<CustomKeyboardLayout>, editingId: String?,
    current: String): List<Pair<String, String>> {
    val options = buildList {
        add(InputLayout.QWERTY.id to InputLayout.QWERTY.displayName)
        BuiltinLetterLayouts.all.forEach { add(it.id to it.name) }
        add(InputLayout.MERGED14.id to InputLayout.MERGED14.displayName)
        add(InputLayout.MERGED17.id to InputLayout.MERGED17.displayName)
        layouts.filter { it.id != editingId }.forEach { add(it.id to it.name) }
    }
    val extra = if (current.isNotEmpty() && options.none { it.first == current }) {
        listOf(current to InputProfiles.resolveLayout(current, CustomKeyboardLayouts.find(current)).displayName)
    } else {
        emptyList()
    }
    return options + extra + ("" to "这套布局自己")
}

/** 布局管理里的一个布局：点整行编辑，复制和删除在「更多」里，和词库页的一行一样。 */
@Composable
private fun CustomLayoutRow(layout: CustomKeyboardLayout, enabled: Boolean,
    onEdit: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    SettingsListRow(layout.name, "${layout.typingRows().sumOf { it.size }}个按键 · ${layout.movedLetters().size}个字母改位",
        Modifier.clickable(enabled = enabled, onClick = onEdit)) {
        Box {
            IconButton(onClick = { menu = true }, enabled = enabled) { Icon(Icons.Default.MoreVert, "更多") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("编辑") }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text("复制") }, onClick = { menu = false; onCopy() })
                DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() })
            }
        }
    }
}

// 编辑器里一个按键的位置和实际宽度；单独调过宽度的键在网格里也是那个宽窄。
private fun layoutKeyName(key: String) = when (key) {
    CustomKeyboardLayout.SHIFT -> "Shift"
    CustomKeyboardLayout.DELETE -> "退格"
    else -> key.uppercase()
}

private data class LayoutKeyPlacement(val key: String, val x: Dp, val y: Dp, val width: Dp)

@Composable
private fun CustomLayoutGrid(layout: CustomKeyboardLayout, selected: String?, enabled: Boolean, theme: String, dark: Boolean,
    prefs: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences, onDefaults: (Float, Float) -> Unit,
    onSelect: (String) -> Unit, onSwap: (String, String) -> Unit) {
    val accent = com.kingzcheung.xime.ui.theme.KeyboardThemes.getPrimaryColor(theme, dark)
    val keyBackground = com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyBackgroundColor(theme, dark)
    val keyForeground = com.kingzcheung.xime.ui.theme.KeyboardThemes.getKeyTextColor(theme, dark)
    val bounds = remember { mutableMapOf<String, Rect>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val currentSwap by rememberUpdatedState(onSwap)
    val config = LocalViewConfiguration.current
    val density = LocalDensity.current
    val dragConfig = remember(config) { object : ViewConfiguration by config { override val longPressTimeoutMillis = 300L } }
    CompositionLocalProvider(LocalViewConfiguration provides dragConfig) {
        val rowPitch = 64.dp
        val keyHeight = 58.dp
        val gap = 3.dp
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()
                .height(rowPitch * (layout.rows.size - 1).coerceAtLeast(0) + keyHeight)
                .onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
                // 中央字母区按模板列数分格；标准三排为 10 格，ClearFlow 画装满宽的 6 格中央区，四角锚点另外画。
                // 本预览不含两侧功能栏，实盘侧栏由键盘渲染层绘制。
                val columns = layout.frame.centralColumns
                val slot = (maxWidth - gap * (columns - 1)) / columns
                val pitch = slot + gap
                val keyboardFrame = letterKeyboardFrame(layout.typingRows())
                val stagger = resolvedQwertyStagger(prefs.qwertyStagger, prefs.qwertyStaggerCustom, pitch.value, null)
                val geometry = keyboardFrame?.geometry(pitch.value, stagger)
                if (geometry != null) SideEffect { onDefaults(geometry.outerKeyWeight, geometry.deleteKeyWeight) }
                val positions = layout.rows.flatMapIndexed { rowIndex, row ->
                    // 上游 1.16.8 这里改成按几何体的重量把第三行（Shift 键 + 字母 + 删除键）重新分配到 10 格，
                    // 用 geometry.bottomLetterWeight / sideWidth 算；我们这边用 layout.rowWidths 的做法能对齐键盘预览，保留。
                    val widths = layout.rowWidths(row)
                    var column = (columns - row.sumOf { it.length }) / 2f
                    row.mapIndexed { index, key ->
                        val x = pitch * column
                        column += widths[index]
                        LayoutKeyPlacement(key, x, rowPitch * rowIndex,
                            (pitch * widths[index] - gap).coerceAtLeast(1.dp))
                    }
                }
                positions.forEach { placement ->
                    val letter = placement.key
                    key(letter) {
                        val side = layout.supportsSideKey(letter)
                        val isDragging = dragging == letter
                        val position by animateOffsetAsState(
                            if (isDragging) pointer - origin - anchor else with(density) { Offset(placement.x.toPx(), placement.y.toPx()) },
                            animationSpec = if (isDragging) snap() else tween(180), label = "layout-key-position")
                        val scale by animateFloatAsState(if (isDragging) 1.06f else 1f, tween(120), label = "layout-key-lift")
                        val emptyOutline = if (target == letter || selected == letter) accent else MaterialTheme.colorScheme.outlineVariant
                        val colors = customLayoutKeyColors(layout, letter, keyBackground, keyForeground, accent)
                        Surface(color = if (letter == CustomKeyboardLayout.EMPTY_SLOT) androidx.compose.ui.graphics.Color.Transparent else colors.first, contentColor = colors.second, shape = RoundedCornerShape(9.dp),
                            shadowElevation = if (isDragging) 6.dp else 0.dp,
                            border = if (letter == CustomKeyboardLayout.EMPTY_SLOT) null else BorderStroke(if (target == letter || selected == letter) 2.dp else 1.dp,
                                if (target == letter || selected == letter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
                                .drawBehind {
                                    if (letter == CustomKeyboardLayout.EMPTY_SLOT) drawRoundRect(emptyOutline,
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(),
                                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                                }
                                .width(placement.width).height(58.dp)
                                .zIndex(if (isDragging) 1f else 0f).graphicsLayer { scaleX = scale; scaleY = scale }
                                .semantics { contentDescription = if (side) "${layoutKeyName(letter)}，点按调宽" else if (letter == CustomKeyboardLayout.EMPTY_SLOT) "备用空位，长按拖动" else "按键${letter.uppercase()}，长按拖动" }
                                .onGloballyPositioned { bounds[letter] = it.boundsInRoot() }
                                .clickable(enabled) { onSelect(letter) }
                                .pointerInput(letter, enabled, layout.rows) {
                                    if (enabled && !side) detectDragGesturesAfterLongPress(
                                        onDragStart = { local -> anchor = local; pointer = (bounds[letter]?.topLeft ?: Offset.Zero) + local; dragging = letter },
                                        onDragEnd = { target?.let { currentSwap(letter, it) }; dragging = null; target = null },
                                        onDragCancel = { dragging = null; target = null },
                                        onDrag = { change, delta -> change.consume(); pointer += delta
                                            target = bounds.entries.firstOrNull { it.key != letter && it.key in layout.rows.flatten() && it.value.contains(pointer) }?.key })
                                }) {
                            Box(contentAlignment = Alignment.Center) {
                                // 上游 1.16.8 把上面这段画字抽成了 [LayoutKeyLabel]（内容一样），顺便给两侧的 Shift/删除键画图标；
                                // 这里用它的写法，字号自适应的逻辑没变。
                                if (side) Icon(
                                    if (letter == CustomKeyboardLayout.SHIFT) ShiftKeyIcons.Off else Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = null, modifier = Modifier.padding(3.dp).size(20.dp), tint = keyForeground)
                                else LayoutKeyLabel(layout, letter, placement.width, colors, accent, keyForeground)
                            }
                        }
                    }
                }
                // 外框自带的四角锚点是固定键帽：不可拖动、不可点选，只显示文字。
                layout.frame.anchors.forEach { frameAnchor ->
                    key("anchor-${frameAnchor.rowIndex}-${frameAnchor.startColumn}") {
                        Surface(
                            color = keyBackground,
                            contentColor = keyForeground,
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .offset(x = pitch * frameAnchor.startColumn, y = rowPitch * frameAnchor.rowIndex)
                                .width((pitch - gap).coerceAtLeast(1.dp))
                                .height(keyHeight),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(frameAnchor.text, color = keyForeground, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
            if (dragging != null) Text("${dragging!!.uppercase()} → ${target?.uppercase() ?: "拖到目标按键"}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LayoutKeyLabel(layout: CustomKeyboardLayout, letter: String, width: Dp,
    colors: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>,
    accent: androidx.compose.ui.graphics.Color, keyForeground: androidx.compose.ui.graphics.Color) {
    val density = LocalDensity.current
    val label = if (letter == CustomKeyboardLayout.EMPTY_SLOT) "空位" else letter.uppercase()
    // 单字符被裁也不会换行，直接按键帽内宽设字号；双字符按排版结果缩小。
    val fontSize = if (label.length == 1) with(density) {
        (width - 3.dp).toSp().value.coerceIn(3f, 19f).sp
    } else 17.sp
    androidx.compose.foundation.text.BasicText(
        com.kingzcheung.xime.ui.keyboard.customLayoutLabel(layout, label, colors.first, accent, keyForeground),
        style = LocalTextStyle.current.copy(color = colors.second, fontSize = fontSize),
        autoSize = if (label.length == 1) null else androidx.compose.foundation.text.TextAutoSize.StepBased(
            minFontSize = 3.sp, maxFontSize = 17.sp, stepSize = 1.sp),
        modifier = Modifier.padding(horizontal = 1.dp), maxLines = 1)
}

/** 编辑器里的键宽明细：以 `键=格数` 用分号连接，能直接放进 rememberSaveable。 */
private fun encodeWidths(widths: Map<String, Float>): String =
    widths.entries.joinToString(";") { "${it.key}=${it.value}" }

// 旧草稿中「;=1.5」的分号是键名，只有后面不跟等号的分号才分隔条目。
private val widthEntrySeparator = Regex(";(?!=)")

private fun decodeWidths(text: String): Map<String, Float> = buildMap {
    text.split(widthEntrySeparator).forEach { entry ->
        val at = entry.indexOf('=')
        if (at <= 0) return@forEach
        entry.substring(at + 1).toFloatOrNull()?.let { put(entry.substring(0, at), it) }
    }
}
