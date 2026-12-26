package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.twotone.Gesture
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.twotone.Dialpad
import androidx.compose.material.icons.twotone.Height
import androidx.compose.material.icons.twotone.FormatListNumbered
import androidx.compose.material.icons.twotone.FormatBold
import androidx.compose.material.icons.twotone.FormatColorFill
import androidx.compose.material.icons.twotone.AspectRatio
import androidx.compose.material.icons.twotone.DataObject
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material.icons.twotone.RecordVoiceOver
import androidx.compose.material.icons.twotone.Spellcheck
import androidx.compose.material.icons.twotone.EmojiSymbols
import androidx.compose.material.icons.twotone.EmojiEmotions
import androidx.compose.material.icons.twotone.DashboardCustomize
import androidx.compose.material.icons.twotone.ScreenRotation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.twotone.Send
import androidx.compose.material.icons.twotone.Straighten
import androidx.compose.material.icons.twotone.ViewWeek
import androidx.compose.material.icons.twotone.Reorder
import androidx.compose.material.icons.twotone.VerticalAlignBottom
import androidx.compose.material.icons.twotone.Keyboard
import androidx.compose.material.icons.twotone.Lightbulb
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SelectedCandidateColorMode
import com.kingzcheung.xime.settings.SelectedCandidateColorSettings
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.StudioPaletteOverride
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.ui.keyboard.BOTTOM_LIFT_SIDE_PADDING_MAX
import com.kingzcheung.xime.ui.keyboard.BOTTOM_LIFT_SIDE_PADDING_MIN
import com.kingzcheung.xime.ui.keyboard.candidateStripSurface
import com.kingzcheung.xime.ui.keyboard.candidateTextColorFor
import com.kingzcheung.xime.ui.keyboard.BottomLiftAction
import com.kingzcheung.xime.ui.keyboard.DEFAULT_BOTTOM_LIFT_SIDE_PADDING
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.bottomLiftIcon
import com.kingzcheung.xime.ui.keyboard.normalizeBottomLiftSidePadding
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette
import kotlin.math.roundToInt

/** 「键盘布局」里各布局一行的图标：26 键用键盘，九键与 14 键用拨号盘，滑行输入用手势。 */
private val LayoutInputCategory.icon: androidx.compose.ui.graphics.vector.ImageVector
    get() = when (this) {
        LayoutInputCategory.Qwerty -> Icons.TwoTone.Keyboard
        LayoutInputCategory.Nine -> Icons.TwoTone.Dialpad
        LayoutInputCategory.Glide -> Icons.TwoTone.Gesture
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutDisplaySettingsContent(
    onBack: () -> Unit,
    onOpenLayout: (String) -> Unit = {},
    /** 首页或设置搜索直接打开某个子页；返回回到进来的地方。 */
    initialPage: String? = null,
) {
    // One index page; each group opens as its own sub-page. Settings themselves are unchanged.
    var openPage by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(initialPage?.takeIf { p -> LayoutDisplayPages.any { it.first == p } })
    }
    // 首页直接进入的子页（候选词、按键与手势）返回首页，不经过「键盘布局」。
    val direct = initialPage != null
    SettingsSubPages(openPage, onBack = { if (direct) onBack() else openPage = null }, handleBack = !direct) { page ->
        LayoutDisplayPage(page, onBack, onOpenLayout, openPage = { openPage = it },
            closePage = { if (direct) onBack() else openPage = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayoutDisplayPage(
    page: String?,
    onBack: () -> Unit,
    onOpenLayout: (String) -> Unit,
    openPage: (String) -> Unit,
    closePage: () -> Unit,
) {
    val context = LocalContext.current
    val pageTitle = LayoutDisplayPages.firstOrNull { it.first == page }?.second
    // 「左右滑展开候选」放在这一层：「候选栏按钮」里开关它，「候选样式」里的「每页候选词数」跟着改说法（11-22 他：两个要配套）。
    var swipeExpand by remember { mutableStateOf(SettingsPreferences.isCandidateSwipeExpand(context)) }
    // 候选栏两种用法：默认（1.15.101）／经典（右边一格关）。存的还是两个旧开关，名字不改：经典 = 左右滑展开 + 关闭键放右边。
    // 11-24 加第三种「收键盘」（= 1.15.103）。
    var rightKey by remember { mutableStateOf(SettingsPreferences.candidateRightKey(context)) }
    val rightKeyCloses = rightKey == com.kingzcheung.xime.settings.CandidateRightKey.CLOSE
    // 「经典」右端的关闭键连候选一起关（12-06 他，默认关）：卡片里的开关改这一项。
    var closeClearsCandidates by remember { mutableStateOf(SettingsPreferences.isClassicCloseClearsCandidates(context)) }
    // 底部留白气泡的状态放在这一层：气泡画在列表项里，但关闭它、认它那两枚圆的命中区都得挂在列表上。
    val bottomLiftBubble = remember { BottomLiftBubbleState() }
    // 气泡不抢焦点（抢了会把页面上的触摸全截走），返回键就落在这里接。
    if (LocalOnBackPressedDispatcherOwner.current != null && bottomLiftBubble.isOpen) {
        BackHandler { bottomLiftBubble.dismiss() }
    }

    KeyboardSettingsScaffold(pageTitle ?: "键盘布局", { if (page != null) closePage() else onBack() },
        preview = true, example = if (page == "candidates") com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Candidates
            else com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Keyboard) { modifier ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(
            state = listState,
            // 气泡开着时的判断挂在列表自己身上：它只是看，不拦，所以列表照常滚。
            modifier = modifier.bottomLiftBubbleTouches(bottomLiftBubble).settingsGutterScroll(listState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()
        ) {
            if (page == null) item {
                SettingsSection(title = "各布局", content = {
                    val japanese = com.kingzcheung.xime.settings.LanguagePreferences.japaneseOn(context)
                    LayoutInputCategory.entries.forEachIndexed { index, category ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        SettingsItem(category.icon, category.title, category.description(japanese),
                            onClick = { onOpenLayout(category.route) }, showArrow = true)
                    }
                })
            }
            if (page == "bottom_gap") item {
                FixedBottomCalibrationSettings(bottomLiftBubble)
            }
            if (page == null) item {
                SettingsSection(title = "布局与符号", content = {
                    SettingsItem(Icons.TwoTone.DashboardCustomize, "布局管理", "选择切换栏里的布局，编辑自定义布局",
                        onClick = { context.startActivity(android.content.Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java)) },
                        showArrow = true)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var perOrientation by remember {
                        mutableStateOf(com.kingzcheung.xime.settings.OrientationLayouts.isEnabled(context))
                    }
                    SettingsToggleItem(Icons.TwoTone.ScreenRotation, "横竖屏分开记布局",
                        "横屏、竖屏和折叠屏的两块屏各用各的布局",
                        checked = perOrientation, onCheckedChange = {
                            perOrientation = it; com.kingzcheung.xime.settings.OrientationLayouts.setEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingsItem(Icons.TwoTone.EmojiSymbols, KEY_EDITOR_TITLE, "每个键的符号和滑动动作（26 键、九键）、角标输入与反转方向、侧栏和数字行",
                        onClick = { openKeyEditor(context) }, showArrow = true)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var punctuationCandidate by remember {
                        mutableStateOf(SettingsPreferences.isPunctuationCommitsCandidateEnabled(context))
                    }
                    SettingsToggleItem(Icons.TwoTone.Spellcheck, "标点上屏首选",
                        "打字时点标点，先上屏首选再接标点",
                        checked = punctuationCandidate, onCheckedChange = {
                            punctuationCandidate = it; SettingsPreferences.setPunctuationCommitsCandidateEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var pairedSymbols by remember { mutableStateOf(SettingsPreferences.isPairedSymbolsEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.DataObject, "输入成对符号",
                        "输入左括号、左引号时自动补上右半边",
                        checked = pairedSymbols, onCheckedChange = {
                            pairedSymbols = it; SettingsPreferences.setPairedSymbolsEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var digitSmartPunctuation by remember { mutableStateOf(SettingsPreferences.isDigitSmartPunctuationEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.Dialpad, "数字后标点自动半角",
                        "数字后句号先上半角「.」，紧接着再点一次变「。」；逗号、冒号（日语含顿号）后续非数字再转全角；关闭则原样上屏全角，退格一次可转半角",
                        checked = digitSmartPunctuation, onCheckedChange = {
                            digitSmartPunctuation = it; SettingsPreferences.setDigitSmartPunctuationEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var smartPunctuation by remember { mutableStateOf(com.kingzcheung.xime.service.SmartPunctuation.isEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.Translate, "智能标点",
                        "数字或英文字母后的标点按半角上屏，接着打汉字再改回全角",
                        checked = smartPunctuation, onCheckedChange = {
                            smartPunctuation = it
                            com.kingzcheung.xime.service.SmartPunctuation.setEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var symbolReturn by remember { mutableStateOf(SettingsPreferences.isSymbolReturnAfterPickEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.EmojiSymbols, "选完符号自动返回",
                        "在符号页点一个符号后回到打字键盘",
                        checked = symbolReturn, onCheckedChange = {
                            symbolReturn = it; SettingsPreferences.setSymbolReturnAfterPickEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var emojiReturn by remember { mutableStateOf(SettingsPreferences.isEmojiReturnAfterPickEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.EmojiEmotions, "选完 Emoji 自动返回",
                        "选中表情后回到打字键盘",
                        checked = emojiReturn, onCheckedChange = {
                            emojiReturn = it
                            SettingsPreferences.setEmojiReturnAfterPickEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    var enterSends by remember { mutableStateOf(SettingsPreferences.isEnterSendsEnabled(context)) }
                    SettingsToggleItem(Icons.AutoMirrored.TwoTone.Send, "回车发送",
                        // 随开关换说法（上游 1.16.8）：开着教「点按发送、长按换行」，关着教「!@# + 回车」这个快捷键。
                        if (enterSends) "应用支持时点按发送，长按换行" else "回车换行，!@# + 回车发送",
                        checked = enterSends, onCheckedChange = {
                            enterSends = it; SettingsPreferences.setEnterSendsEnabled(context, it)
                        })
                })
            }
            if (page == null) item {
                SettingsSection(title = "分体与键宽", content = {
                    val split = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().splitKeyboardEnabled
                    SettingsToggleItem(SplitKeyboardIcon, "分体键盘",
                        "26 键和 14 键分成左右两半，九键分成数字和字母两半；竖屏不分，折叠屏展开时可以分",
                        checked = split, onCheckedChange = { SettingsPreferences.setSplitKeyboardEnabled(context, it) })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    val rightG = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().splitRightG
                    SettingsToggleItem(Icons.TwoTone.Keyboard, "右半边也放 G 键",
                        "分体时右半边也有一个 G 键",
                        checked = rightG, onCheckedChange = { SettingsPreferences.setSplitRightGEnabled(context, it) },
                        lockMessage = if (split) null else "打开上面的「分体键盘」后可用")
                    if (split) SplitRightGLegend(rightG)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    val filled = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().fillBlankAreas
                    SettingsToggleItem(Icons.TwoTone.FormatColorFill, "填满留空处",
                        "用键盘背景填满分体中缝和两侧空白",
                        checked = filled, onCheckedChange = { SettingsPreferences.setKeyboardBlankFilled(context, it) })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    val wideKeys = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().wideKeys
                    SettingsToggleItem(Icons.TwoTone.Straighten, "加宽按键",
                        "缩小边距和键缝，按键更宽",
                        checked = wideKeys, onCheckedChange = { SettingsPreferences.setWideKeysEnabled(context, it) })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    val evenMerged = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().evenMergedKeys
                    SettingsToggleItem(Icons.TwoTone.ViewWeek, "合并键均匀排布",
                        "14 键等合并键布局里，各键宽度更均匀",
                        checked = evenMerged, onCheckedChange = { SettingsPreferences.setEvenMergedKeysEnabled(context, it) },
                        // 分体按 26 键中线拆左右，均匀排布在分体时不起作用：置灰并说明，不让它看着开着却没用。
                        lockMessage = if (split) "关闭「分体键盘」后可用" else null)
                    if (!split) EvenMergedKeysLegend(evenMerged)
                    // 注音键盘两种排法（#271/#272、注音用户 11-26，同 Gboard「交错排列的注音键盘」开关）：只在开了注音时显示。
                    if (remember(context) { com.kingzcheung.xime.settings.SchemaManager.isSchemaEnabled(context, "cyime_zhuyin") }) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        val input = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
                        SettingsToggleItem(Icons.TwoTone.ViewWeek, "注音键盘对齐排列",
                            "注音键上下对齐，ㄦ 和删除键放到最下面一排；关掉是大千的交错排法",
                            checked = input.zhuyinAligned, onCheckedChange = { input.copy(layout = input.layout.copy(zhuyinAligned = it)).save(context) })
                    }
                })
            }
            if (page == null) item {
                SettingsSection(title = "尺寸与位置", content = {
                    SettingsItem(Icons.TwoTone.AspectRatio, keyboardPanelTitle(com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Panel.RESIZE),
                        "高度、宽度、悬浮、透明度",
                        onClick = { onOpenLayout(SettingsRoutes.KeyboardResize) }, showArrow = true)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 面板高度（12-02）：手写、剪贴板、表情等页面各自比主体键盘高多少，按百分比跟着键盘高度走，
                    // 所以放在「键盘尺寸与位置」旁边，调完键盘高度不用再进来重设。
                    SettingsItem(Icons.TwoTone.Height, "面板高度", "手写、剪贴板、表情等面板各自的高度",
                        onClick = { onOpenLayout(SettingsRoutes.PanelHeight) }, showArrow = true)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingsItem(Icons.TwoTone.VerticalAlignBottom, "底部留白校准", "调整键盘底排的高度",
                        onClick = { openPage("bottom_gap") }, showArrow = true)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    SettingsItem(Icons.TwoTone.Reorder, keyboardPanelTitle(com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Panel.ARRANGE),
                        "工具栏和菜单里放什么、怎么排",
                        onClick = { onOpenLayout(SettingsRoutes.ToolbarArrange) }, showArrow = true)
                })
            }
            if (page == null) item {
                SettingsSection(title = "数字键盘", content = {
                    var autoNumberKeyboard by remember {
                        mutableStateOf(SettingsPreferences.isAutoNumberKeyboardEnabled(context))
                    }
                    Row(
                        modifier = Modifier.settingsSearchAnchor("数字框自动数字键盘")
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "数字框自动数字键盘",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "在号码、验证码等输入框里自动打开数字键盘",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoNumberKeyboard,
                            onCheckedChange = { newValue ->
                                autoNumberKeyboard = newValue
                                SettingsPreferences.setAutoNumberKeyboardEnabled(context, newValue)
                            }
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 群友 12-13：关键盘时在数字键，下次打开也在数字键。默认关（#334 要的是收起就回字母页）。
                    // 按应用记；数字框、密码框、网址邮箱框照输入框（KeyboardPageMemory）。所有布局都开（LayoutFeature.KEYBOARD_PAGE_MEMORY）。
                    var keyboardPageMemory by remember {
                        mutableStateOf(SettingsPreferences.isKeyboardPageMemoryEnabled(context))
                    }
                    Row(
                        modifier = Modifier.settingsSearchAnchor("记住上次停在的数字/符号页")
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "记住上次停在的数字/符号页",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "收起键盘时停在数字键盘或符号页，下次在同一个应用里打开还在这页；数字框、密码框照输入框的要求",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = keyboardPageMemory,
                            onCheckedChange = { newValue ->
                                keyboardPageMemory = newValue
                                SettingsPreferences.setKeyboardPageMemoryEnabled(context, newValue)
                            }
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 数字位置（11-22 群里有人要，默认 1 2 3 在上不变）：两张小键盘图点选，见 NumberPadOrderChoice.kt。
                    NumberPadOrderChoice()
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 数字键盘左栏（用户 11-09）：进「按键符号 → 数字侧栏」改字、加减格子、调顺序。
                    SettingsItem(Icons.TwoTone.EmojiSymbols, "左栏符号",
                        "数字键盘左侧一列的符号",
                        onClick = { com.kingzcheung.xime.ui.keyboard.openSideSymbolEditor(context,
                            com.kingzcheung.xime.ui.keyboard.SideSymbolTarget.NUMBER) },
                        showArrow = true, searchKey = "数字键盘左栏符号")
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 数字行（默认关）：点开关打开，点这一行进「按键符号 → 数字行」改键和顺序。
                    val numberRowPrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
                    val numberRow = numberRowPrefs.numberRow
                    SettingsToggleItem(Icons.TwoTone.FormatListNumbered, "数字行",
                        "在 26 键、14 键字母上方加一排数字",
                        checked = numberRow, onCheckedChange = { SettingsPreferences.setNumberRowEnabled(context, it) },
                        onClick = { com.kingzcheung.xime.ui.keyboard.openSideSymbolEditor(context,
                            com.kingzcheung.xime.ui.keyboard.SideSymbolTarget.NUMBER_ROW) },
                        showArrow = true)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 数字行和字母一样高（#444，默认关）：只在数字行开着时显示。
                    if (numberRow) {
                        SettingsToggleItem(Icons.TwoTone.FormatListNumbered, "数字行和字母一样高",
                            "关着时数字行矮一点。键盘总高不变",
                            checked = numberRowPrefs.numberRowFullHeight,
                            onCheckedChange = { SettingsPreferences.setNumberRowFullHeight(context, it) })
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                    // 打数字出短语（别人请求；11-24 起默认开）：见 service/DigitPhrases.kt。
                    var digitPhrases by remember { mutableStateOf(com.kingzcheung.xime.service.DigitPhrases.isEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.Dialpad, "数字出短语",
                        "数字对得上编码开头时给出「我的短语」，打几位在「短语匹配长度」里调",
                        checked = digitPhrases, onCheckedChange = {
                            digitPhrases = it
                            com.kingzcheung.xime.service.DigitPhrases.setEnabled(context, it)
                        },
                        costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.DIGIT_PHRASES)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 英文出短语（别人请求 #269，11-29 起默认开）：见 service/EnglishPhrases.kt。
                    var englishPhrases by remember { mutableStateOf(com.kingzcheung.xime.service.EnglishPhrases.isEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.Dialpad, "英文出短语",
                        "英文打出短语编码时，候选里给出「我的短语」",
                        checked = englishPhrases, onCheckedChange = {
                            englishPhrases = it
                            com.kingzcheung.xime.service.EnglishPhrases.setEnabled(context, it)
                        })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    // 联想常用数字（用户 11-04 要求，默认开）：见 service/NumberHistory.kt。关掉即清空记下的数字。
                    var numberHistory by remember { mutableStateOf(com.kingzcheung.xime.service.NumberHistory.isEnabled(context)) }
                    SettingsToggleItem(Icons.TwoTone.Dialpad, "联想常用数字",
                        "打过的常用长数字，打开头时直接给出",
                        checked = numberHistory, onCheckedChange = {
                            numberHistory = it
                            com.kingzcheung.xime.service.NumberHistory.setEnabled(context, it)
                        })
                })
            }
            if (page == "candidates") item {
                // 11-22 他：「拼音位置这么重要的东西还是放最后?」候选词页按常用程度排：拼音显示 → 候选样式 → 候选栏按钮 → 注释；
                // 各组里也是常用的在前。只换位置，键和默认值都没动。
                SettingsSection(title = "拼音显示", content = {
                    var inputTextLocation by remember {
                        mutableStateOf(SettingsPreferences.getInputTextLocation(context))
                    }

                    Column(Modifier.settingsSearchAnchor("编码显示")) {
                        Text(
                            text = "编码显示",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
                        )
                        Text(
                            text = "未上屏的编码显示在哪里",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, bottom = 12.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CodeDisplayCard(
                                title = "显示在输入框",
                                isSelected = inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX,
                                showCodeInInputBox = true,
                                onClick = {
                                    inputTextLocation = SettingsPreferences.INPUT_TEXT_INPUT_BOX
                                    SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_INPUT_BOX)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CodeDisplayCard(
                                title = "显示在候选栏",
                                isSelected = inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
                                showCodeInInputBox = false,
                                onClick = {
                                    inputTextLocation = SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR
                                    SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
                        var showPreview by remember { mutableStateOf(SettingsPreferences.showPreeditPreview(context)) }
                        SettingsToggleItem(Icons.TwoTone.DataObject, "显示拼音编辑栏", "打字时显示拼音，部分方案可点按修改",
                            showPreview, { showPreview = it; SettingsPreferences.setShowPreeditPreview(context, it) })
                        if (showPreview) {
                            // 拼音位置三选一（11-19）：默认照旧浮在键盘上方的气泡；「紧贴候选上方」是贴在键盘边框上的小签（11-20 他按微信那张图定的）；
                            // 「候选栏左侧」11-20 他要求去掉，存过的（含老开关「拼音放在键盘内」）按小签读。两张图例卡，和上面「编码显示」一个样（11-20「同样需要设置图例」）。
                            // 11-21 他：「总共是 4 种样式，每种都能调整位置，左中右」——四张样式卡（两行），下面三张靠哪边的卡。
                            var preeditStyle by remember { mutableStateOf(SettingsPreferences.preeditStyle(context)) }
                            var preeditAlign by remember { mutableStateOf(SettingsPreferences.preeditAlign(context)) }
                            val styles = listOf(
                                Triple(SettingsPreferences.PREEDIT_STYLE_BUBBLE, "气泡", "浮在键盘上方，会挡住一点输入框"),
                                Triple(SettingsPreferences.PREEDIT_STYLE_LINE, "小标签", "贴着键盘上边，和拼音一样宽，不挡输入框"),
                                Triple(SettingsPreferences.PREEDIT_STYLE_BLOCK, "方块", "比小标签更高、字更大，不挡输入框"),
                                Triple(SettingsPreferences.PREEDIT_STYLE_STRIP, "整行", "键盘加高一行放拼音，和键盘连成一块。"),
                            )
                            val aligns = listOf(
                                SettingsPreferences.PREEDIT_ALIGN_LEFT to "靠左",
                                SettingsPreferences.PREEDIT_ALIGN_CENTER to "居中",
                                SettingsPreferences.PREEDIT_ALIGN_RIGHT to "靠右",
                            )
                            Column(Modifier.fillMaxWidth().settingsSearchAnchor("拼音位置", bleed = 16.dp, bleedVertical = 6.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text("拼音位置", style = MaterialTheme.typography.titleSmall)
                                styles.chunked(2).forEach { pair ->
                                    Row(Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        pair.forEach { (style, label, _) ->
                                            PreeditStyleCard(title = label, style = style, isSelected = preeditStyle == style,
                                                onClick = { preeditStyle = style; SettingsPreferences.setPreeditStyle(context, style) },
                                                modifier = Modifier.weight(1f), align = preeditAlign)
                                        }
                                    }
                                }
                                styles.firstOrNull { it.first == preeditStyle }?.let { (_, _, description) ->
                                    Text(description, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                            Column(Modifier.fillMaxWidth().settingsSearchAnchor("拼音靠哪边", bleed = 16.dp, bleedVertical = 6.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text("拼音靠哪边", style = MaterialTheme.typography.titleSmall)
                                // 140dp：贴边方块比小签高一截（11-21 图例按实际比例画），130dp 时方块会把键盘挤出卡片。
                                Row(Modifier.fillMaxWidth().height(140.dp).padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    aligns.forEach { (align, label) ->
                                        PreeditStyleCard(title = label, style = preeditStyle, isSelected = preeditAlign == align,
                                            onClick = { preeditAlign = align; SettingsPreferences.setPreeditAlign(context, align) },
                                            modifier = Modifier.weight(1f), align = align, testTag = "preedit-align:$align")
                                    }
                                }
                            }
                            // 贴边拼音显示纠正读音（#586，默认开 = 原来的样子）：只在小标签、方块、整行时显示，气泡本来就照打的字母。
                            if (preeditStyle != SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
                                var lineCorrected by remember { mutableStateOf(SettingsPreferences.preeditLineCorrected(context)) }
                                SettingsToggleItem(Icons.TwoTone.Spellcheck, "拼音显示改正后的读音",
                                    "首选是纠错来的词时，拼音换成改正后的读音，改动的字母标红。关掉时照打的字母显示",
                                    lineCorrected, { lineCorrected = it; SettingsPreferences.setPreeditLineCorrected(context, it) })
                            }
                            // 拼音气泡底色可调透明（用户 11-01「我就喜欢透明度」）；点开的编辑条用同一个值（11-16）。只在键盘上方会浮出气泡时显示。
                            val bubblePrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
                            // 选「显示在输入框」时没有气泡；页面上的选择先于键盘偏好刷新，所以也看本页的选择。
                            if (inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR &&
                                bubblePrefs.preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE && bubblePrefs.showCodeInCandidateBar) {
                                var bubbleOpacity by remember(bubblePrefs.preeditBubbleOpacity) { mutableStateOf(bubblePrefs.preeditBubbleOpacity) }
                                Column(
                                    modifier = Modifier.settingsSearchAnchor("拼音气泡不透明度")
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                ) {
                                    Text(
                                        text = "拼音气泡不透明度：${kotlin.math.round(bubbleOpacity * 100).toInt()}%",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "调低更透明",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = bubbleOpacity,
                                        onValueChange = { bubbleOpacity = SettingsPreferences.normalizePreeditBubbleOpacity(it) },
                                        onValueChangeFinished = { SettingsPreferences.setPreeditBubbleOpacity(context, bubbleOpacity) },
                                        valueRange = 0.2f..1f,
                                        steps = 15
                                    )
                                }
                            }
                            // 拼音标调（用户 11-20「能不能在拼音上显示声调」）：只改气泡／小签里的显示，默认关。
                            var preeditTones by remember { mutableStateOf(SettingsPreferences.preeditTones(context)) }
                            SettingsToggleItem(Icons.TwoTone.RecordVoiceOver, "拼音显示声调",
                                "按首选字标调，如 jiù'shì'zhè'yàng，只改显示",
                                preeditTones, { preeditTones = it; SettingsPreferences.setPreeditTones(context, it) })
                        }
                    }
                    // 不常改的两项放在这一组最后（11-22 他：按常用程度排）。
                    DoublePinyinRawPreeditToggle()
                    var showCorrectionMarks by remember { mutableStateOf(SettingsPreferences.showCorrectionMarks(context)) }
                    SettingsToggleItem(Icons.TwoTone.Spellcheck, "显示纠错标记",
                        "在纠错候选旁显示改正后的拼音",
                        showCorrectionMarks, { showCorrectionMarks = it; SettingsPreferences.setShowCorrectionMarks(context, it) })
                })
            }
            if (page == "candidates") item {
                SettingsSection(title = "候选样式", content = {
                    val candidateTextSizePref = SettingsPreferences.getCandidateTextSize(context)
                    var candidateTextSize by remember(candidateTextSizePref) {
                        mutableStateOf(candidateTextSizePref.toFloat())
                    }

                    Column(
                        modifier = Modifier.settingsSearchAnchor("候选字大小").padding(16.dp)
                    ) {
                        // 当前字号、默认位置和恢复默认（用户 11-22：「没有任何刻度，我甚至都不知道原来默认在哪里」）。
                        val defaultSp = SettingsPreferences.DEFAULT_CANDIDATE_TEXT_SIZE
                        val shownSp = kotlin.math.round(candidateTextSize).toInt()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "候选字大小",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "$shownSp sp",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("candidate-text-size-value")
                            )
                            if (shownSp == defaultSp) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "默认",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    candidateTextSize = defaultSp.toFloat()
                                    SettingsPreferences.setCandidateTextSize(context, defaultSp)
                                },
                                enabled = shownSp != defaultSp,
                                modifier = Modifier.testTag("candidate-text-size-reset")
                            ) { Text("恢复默认") }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        CandidateTextSizeCard(
                            candidateTextSize = candidateTextSize,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Slider(
                            value = candidateTextSize,
                            onValueChange = { candidateTextSize = it },
                            onValueChangeFinished = {
                                SettingsPreferences.setCandidateTextSize(context, kotlin.math.round(candidateTextSize).toInt())
                            },
                            // 上限 22 → 44（用户 11-22）；超过 22 时候选栏跟着变高，默认 19 不变。
                            valueRange = com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP.toFloat()..
                                com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP.toFloat(),
                            steps = com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP -
                                com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP - 1
                        )
                        SliderScaleMarks(
                            range = com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP.toFloat()..
                                com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP.toFloat(),
                            marks = listOf(
                                SliderMark(com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MIN_SP.toFloat(), "12"),
                                SliderMark(defaultSp.toFloat(), "$defaultSp", "默认"),
                                SliderMark(com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_FIT_SP.toFloat(), "22"),
                                SliderMark(33f, "33"),
                                SliderMark(com.kingzcheung.xime.ui.keyboard.CANDIDATE_TEXT_SIZE_MAX_SP.toFloat(), "44"),
                            ),
                            highlight = defaultSp.toFloat(),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "超过 22 时候选栏会变高",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    CandidateWeightSetting()
                    SelectedCandidateColorSetting()
                    HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    var wideCandidateSpacing by remember {
                        mutableStateOf(SettingsPreferences.isWideCandidateSpacing(context))
                    }
                    Row(
                        modifier = Modifier.settingsSearchAnchor("候选词间距加宽")
                            .fillMaxWidth()
                            .testTag("wide-candidate-spacing-setting")
                            .toggleable(
                                value = wideCandidateSpacing,
                                role = Role.Switch,
                                onValueChange = {
                                    wideCandidateSpacing = it
                                    SettingsPreferences.setWideCandidateSpacing(context, it)
                                },
                            )
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("候选词间距加宽", style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium)
                            Text("候选之间留宽一些，用竖线隔开",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = wideCandidateSpacing, onCheckedChange = null)
                    }
                    CandidateSpacingLegend(wideCandidateSpacing)
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    // 开了「左右滑展开候选」：候选栏只排一屏，露全最后半截那个再往左拉就展开全部，用不上这个数（11-22 他：
                    // 「一个屏幕就是一页」）。存的数不动，关掉开关后照旧按它。
                    val pageSizePref = SettingsPreferences.getPageSize(context)
                    val effectiveValue = if (pageSizePref == 0) 20f else pageSizePref.toFloat()
                    var pageSizeSlider by remember(effectiveValue) {
                        mutableStateOf(effectiveValue)
                    }

                    Column(
                        modifier = Modifier.settingsSearchAnchor("每页候选词数").padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "每页候选词数",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (swipeExpand) "一屏" else "${pageSizeSlider.toInt()} 个",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Slider(
                            value = pageSizeSlider,
                            onValueChange = { pageSizeSlider = it },
                            onValueChangeFinished = {
                                val intValue = pageSizeSlider.toInt()
                                SettingsPreferences.setPageSize(context, intValue)
                            },
                            valueRange = 20f..50f,
                            steps = 29,
                            enabled = !swipeExpand,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (swipeExpand) "已开启「左右滑展开候选」，每页显示的数量由候选栏宽度决定。滑至末尾后继续拖动可展开全部候选。关闭后可自定义每页数量。"
                                else "下次打字时生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                })
            }
            // 候选栏左右的按钮（11-02 整理：原来 11 行挤在一张「候选词」卡片里，按用途拆成四组）。
            // 11-24 他：「当时不是让你这样做的吗，为什么做出来不一样」——照 11-23 他认可的效果图做（cand-mode-picker-1123/mock.png）：
            // 卡片里一行名字＋标签＋圆点，下面是真样子的候选栏和说明；卡片下面三个开关没有图标。
            // 和效果图不同的只有他后来自己要改的：名字「默认」「经典」、去掉小标题、开关叫「左右滑展开候选」、锁住时能点过去、
            // 去掉「按压高亮」、两边都能拉（「左右拉」），以及第三张卡「收键盘」（= 1.15.103，同一个样子）。
            if (page == "candidates") item {
                Column {
                SettingsSection(title = "候选栏按钮", content = {
                    // 锚点名「候选栏右边的键」留着不显示，给搜索和「左右滑展开候选」锁定说明里的跳转用。
                    Column(Modifier.settingsSearchAnchor("候选栏右边的键").fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 11-25 他：「顺序不对」——默认、经典在前，后加的「右侧收起」放最后。
                        for (mode in listOf(com.kingzcheung.xime.settings.CandidateRightKey.EXPAND,
                            com.kingzcheung.xime.settings.CandidateRightKey.CLOSE,
                            com.kingzcheung.xime.settings.CandidateRightKey.HIDE)) {
                            CandidateModeCard(mode, candidateRightKeyName(mode), rightKey == mode, onClick = {
                                // 「收键盘」「经典」右边不放 ▾/▴，展开只能靠滑，所以一并打开左右滑；选回「默认」时恢复成原来的样子。
                                SettingsPreferences.setCandidateRightKey(context, mode)
                                rightKey = SettingsPreferences.candidateRightKey(context)
                                swipeExpand = SettingsPreferences.isCandidateSwipeExpand(context)
                            }, closeClearsCandidates = closeClearsCandidates)
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    // 11-23 他选：左右滑单独一个开关，「默认」也能滑（▾/▴ 照旧在）；默认关。「收键盘」「经典」靠它展开，锁成开着。
                    CandidateSwitchRow("左右滑展开候选", "滑至末尾后继续拖动可展开，向左或向右滑动可收起", swipeExpand, {
                        swipeExpand = it
                        SettingsPreferences.setCandidateSwipeExpand(context, it)
                    // 锁住时说清是谁锁的，「」里点一下跳到上面那张卡并高亮（11-24 他：找不着在哪改、也跳不过去）。
                    }, lockMessage = if (rightKey != com.kingzcheung.xime.settings.CandidateRightKey.EXPAND)
                        "「${candidateRightKeyName(rightKey)}」仅支持滑动展开候选。请将「${candidateRightKeyName(rightKey)}」改为「默认」，再关闭此选项。" else null)
                    if (swipeExpand) {
                        var pullThreshold by remember { mutableStateOf(SettingsPreferences.candidatePullThresholdDp(context)) }
                        val defaultPullDp = SettingsPreferences.DEFAULT_CANDIDATE_PULL_THRESHOLD_DP
                        Column(Modifier.settingsSearchAnchor("左右滑展开距离").fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("左右滑展开距离", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.width(12.dp))
                                Text("${pullThreshold.toInt()} dp", style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("candidate-pull-threshold-value"))
                                if (pullThreshold == defaultPullDp) {
                                    Spacer(Modifier.width(6.dp))
                                    Text("默认", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        pullThreshold = defaultPullDp
                                        SettingsPreferences.setCandidatePullThresholdDp(context, defaultPullDp)
                                    },
                                    enabled = pullThreshold != defaultPullDp,
                                    modifier = Modifier.testTag("candidate-pull-threshold-reset"),
                                ) { Text("恢复默认") }
                            }
                            Text("拉出这么远松手就展开或收起，越小越灵敏，越大越不易误触",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Slider(
                                value = pullThreshold,
                                onValueChange = { pullThreshold = SettingsPreferences.normalizeCandidatePullThresholdDp(it) },
                                onValueChangeFinished = { SettingsPreferences.setCandidatePullThresholdDp(context, pullThreshold) },
                                valueRange = SettingsPreferences.MIN_CANDIDATE_PULL_THRESHOLD_DP..SettingsPreferences.MAX_CANDIDATE_PULL_THRESHOLD_DP,
                                steps = ((SettingsPreferences.MAX_CANDIDATE_PULL_THRESHOLD_DP - SettingsPreferences.MIN_CANDIDATE_PULL_THRESHOLD_DP) / 4f).toInt() - 1,
                                modifier = Modifier.testTag("candidate-pull-threshold-slider"),
                            )
                        }
                    }
                    // 首选上拖选改局部（11-24 他：默认打开，只给长句；11-26 门槛从超过 6 个字放到 5 个字）；按住不拖、关着时长按首选照旧出固定、删除的卡片。
                    var sentenceDragEdit by remember { mutableStateOf(SettingsPreferences.isSentenceDragEdit(context)) }
                    CandidateSwitchRow("拖选长句片段重新选词", "首选词达到 5 个字时，长按并横向拖动可选中片段重新选词。长按不拖动可固定或删除。全拼和双拼的 26 键、14 键及自建布局（含十八键等合并键布局）支持上滑后左右滑动修改单字。九键全拼完整输入后，可上滑选择同音字，点击整句确认，按退格取消。",
                        sentenceDragEdit, {
                            sentenceDragEdit = it
                            SettingsPreferences.setSentenceDragEdit(context, it)
                        }, tag = "sentence-drag-edit-setting")
                    // 这两个只管左边的键；「经典」时取消在右边，不显示。两个各管各的（11-24 用户反馈：取消键关了联想就没法关）：
                    // 「显示 ‹ 取消键」只管打字时的「‹」，「关联想用 ⊗」开着时联想左边就是 ⊗，不看取消键开没开。存的键名不变。
                    if (!rightKeyCloses) {
                        var showCandidateCancel by remember {
                            mutableStateOf(SettingsPreferences.shouldShowCandidateCancelButton(context))
                        }
                        var associationCancelCross by remember {
                            mutableStateOf(SettingsPreferences.isAssociationCancelCross(context))
                        }
                        CandidateSwitchRow("显示 ‹ 取消键", "", showCandidateCancel, {
                            showCandidateCancel = it
                            SettingsPreferences.setShowCandidateCancelButton(context, it)
                        }, tag = "candidate-cancel-setting")
                        CandidateSwitchRow("关联想用 ⊗", "联想时在候选栏左侧显示 ⊗，点击可关闭联想。隐藏取消键时仍显示此按钮。", associationCancelCross, {
                            associationCancelCross = it
                            SettingsPreferences.setAssociationCancelCross(context, it)
                        }, tag = "association-cancel-cross-setting")
                    } else {
                        // 12-06 他：「经典」右端那一格归这里管，和其他开关排在一起，不塞进卡片里。
                        CandidateSwitchRow("× 连候选一起关", "一并清空候选，与上游一致", closeClearsCandidates, {
                            closeClearsCandidates = it
                            SettingsPreferences.setClassicCloseClearsCandidates(context, it)
                        }, tag = "classic-close-clears-candidates-setting")
                    }
                    Spacer(Modifier.height(4.dp))
                    // 「候选栏按钮按压高亮」去掉（11-24 他：关着按下去也亮，有没有都一样）。按下时照旧有默认的高亮。
                })
                // 效果图卡片下面那一行小字。选了「收键盘」「经典」时开关上已经写着为什么锁住，不再重复。
                if (rightKey == com.kingzcheung.xime.settings.CandidateRightKey.EXPAND) {
                    GlyphText("默认关闭。开启后仍保留右侧的 ▾ 按钮。", Modifier.padding(start = 4.dp, top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                }
            }
            if (page == "candidates") item {
                SettingsSection(title = "注释", content = {
                    var commentMode by remember { mutableStateOf(SettingsPreferences.candidateCommentMode(context)) }
                    Column(Modifier.settingsSearchAnchor("候选注释")) {
                        Text("候选注释", style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
                        Text("自动：宽时显示，窄时隐藏",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp))
                        Row(Modifier.fillMaxWidth().choiceCardRowHeight(136.dp).padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.kingzcheung.xime.settings.CandidateCommentMode.entries.forEach { mode ->
                                IllustratedChoiceCard(when (mode) {
                                    com.kingzcheung.xime.settings.CandidateCommentMode.AUTO -> "自动"
                                    com.kingzcheung.xime.settings.CandidateCommentMode.SHOW -> "显示"
                                    com.kingzcheung.xime.settings.CandidateCommentMode.HIDE -> "隐藏"
                                }, commentMode == mode,
                                    onClick = {
                                        commentMode = mode
                                        SettingsPreferences.setCandidateCommentMode(context, mode)
                                        com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                                        com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
                                    },
                                    modifier = Modifier.weight(1f), tag = "candidate-comments:${mode.name}") {
                                    CandidateCommentIllustration(mode)
                                }
                            }
                        }
                    }

                    // 注释隐藏时内容选项无意义：整段不显示，也不会触发释义词典下载。
                    if (commentMode != com.kingzcheung.xime.settings.CandidateCommentMode.HIDE) {
                        val prefs = SettingsPreferences.getPrefsPublic(context)
                        var wubiHints by remember { mutableStateOf(prefs.getBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, SettingsPreferences.DEFAULT_HANDWRITING_WUBI_HINTS)) }
                        SettingsToggleItem(Icons.TwoTone.FormatColorFill, "手写候选显示五笔编码",
                            "用五笔方案时，手写候选显示五笔编码", wubiHints, {
                                wubiHints = it
                                prefs.edit().putBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, it).apply()
                            })
                        var commentContent by remember { mutableStateOf(SettingsPreferences.candidateCommentContent(context)) }
                        Column(Modifier.settingsSearchAnchor("候选注释内容")) {
                            Text("候选注释内容", style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
                            // 九键「去掉 0 键，回车加高」开着时没有「下一项」，不写九键那半句（用户 11-15）。
                            Text("释义：中文候选显示英文，英文候选显示中文；辅助码：显示形码表或方案编码提示",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp))
                            var glossDownloadRequest by remember { mutableStateOf(0) }
                            if (commentContent == com.kingzcheung.xime.settings.CandidateCommentContent.GLOSS) {
                                GlossDictionaryStatus(glossDownloadRequest)
                            } else if (commentContent == com.kingzcheung.xime.settings.CandidateCommentContent.AUX_CODE) {
                                val shapeCode = com.kingzcheung.xime.settings.SpellingPatches.auxCode(context)
                                Text(
                                    if (shapeCode != null) "当前使用「${shapeCode.title}」标注候选编码（可在「辅助码 → 形码表」切换）"
                                    else "未选内置形码表时保留方案自带注释（含 helpcode / hint）；也可在「辅助码 → 形码表」选用自然码或小鹤形码",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                            }
                            Row(Modifier.fillMaxWidth().choiceCardRowHeight(136.dp).padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.kingzcheung.xime.settings.CandidateCommentContent.entries.forEach { content ->
                                    IllustratedChoiceCard(when (content) {
                                        com.kingzcheung.xime.settings.CandidateCommentContent.PINYIN -> "拼音"
                                        com.kingzcheung.xime.settings.CandidateCommentContent.GLOSS -> "释义"
                                        com.kingzcheung.xime.settings.CandidateCommentContent.AUX_CODE -> "辅助码"
                                    }, commentContent == content,
                                        onClick = {
                                            // 刚选释义且词典没下载：直接开始下载，不让用户去商店找。
                                            if (content == com.kingzcheung.xime.settings.CandidateCommentContent.GLOSS &&
                                                commentContent != content) glossDownloadRequest++
                                            // 「自动」在手机竖屏（候选栏不到 480dp）不显示注释，选了释义/辅助码也看不到：
                                            // 自动改成显示，上面的选择跟着变，想窄屏隐藏可以再改回自动。
                                            if ((content == com.kingzcheung.xime.settings.CandidateCommentContent.GLOSS ||
                                                    content == com.kingzcheung.xime.settings.CandidateCommentContent.AUX_CODE) &&
                                                commentMode == com.kingzcheung.xime.settings.CandidateCommentMode.AUTO) {
                                                commentMode = com.kingzcheung.xime.settings.CandidateCommentMode.SHOW
                                                SettingsPreferences.setCandidateCommentMode(context, commentMode)
                                            }
                                            commentContent = content
                                            SettingsPreferences.setCandidateCommentContent(context, content)
                                            com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                                            com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
                                        },
                                        modifier = Modifier.weight(1f), tag = "candidate-comment-content:${content.name}") {
                                        CandidateCommentContentIllustration(content)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                })
            }

            // 拆字注音单独一张卡（uU／u'u 拆字）：只影响拆字时候选旁的读音，与「注释」卡里的候选注释互不读取、互不影响。
            if (page == "candidates") item {
                SettingsSection(title = "拆字注音", content = {
                    var radicalReading by remember { mutableStateOf(SettingsPreferences.radicalReading(context)) }
                    var radicalReadingPlace by remember {
                        mutableStateOf(SettingsPreferences.radicalReadingPlace(context))
                    }
                    Text("只在打 uU 拆字时生效，与上面的候选注释互不影响",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp))
                    SettingsToggleItem(Icons.TwoTone.RecordVoiceOver, "拆字时显示读音",
                        "候选旁边显示这个字怎么读（带声调）", radicalReading, {
                            radicalReading = it
                            SettingsPreferences.setRadicalReading(context, it)
                        })
                    // 读音关着就没什么位置可选，整段不显示。
                    if (radicalReading) {
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                            com.kingzcheung.xime.settings.RadicalReadingPlace.entries.forEach { place ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    radicalReadingPlace = place
                                    SettingsPreferences.setRadicalReadingPlace(context, place)
                                }.testTag("radical-reading-place:${place.name}").padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = radicalReadingPlace == place, onClick = null)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(when (place) {
                                            com.kingzcheung.xime.settings.RadicalReadingPlace.ROW -> "候选旁边"
                                            com.kingzcheung.xime.settings.RadicalReadingPlace.ABOVE -> "候选行上方"
                                            com.kingzcheung.xime.settings.RadicalReadingPlace.EXPANDED -> "只在展开页"
                                        }, style = MaterialTheme.typography.bodyLarge)
                                        Text(when (place) {
                                            com.kingzcheung.xime.settings.RadicalReadingPlace.ROW -> "读音排在字右边，占宽度，第一屏候选会少几个"
                                            com.kingzcheung.xime.settings.RadicalReadingPlace.ABOVE -> "读音显示在候选行上方，只显示当前选中那个字"
                                            com.kingzcheung.xime.settings.RadicalReadingPlace.EXPANDED -> "收起时不显示，拉开展开页才能看到读音"
                                        }, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                })
            }

            if (page == "key_tips") item { KeyTipsSettings() }
            // 12-18 他批的结构：选键盘 → 键上手势 → 角标输入方式 → 所有键盘共用 → 试一下（KeyGestureSettingsSections）。
            if (page == "gestures") item {
                KeyGestureSettingsSections(trailing = {
                    KeyEditorJumpRow("改每个键的符号和滑动动作", "哪个键出什么、26 键与九键滑动动作，在「$KEY_EDITOR_TITLE」里",
                        "gestures-key-editor-jump")
                })
            }
            // 英文长按弹出哪些分类（他 12-14）：长按弹不弹由每个键盘的角标输入方式管，弹出什么在这里勾。
            if (page == "gestures") item { EnglishLongPressSettings() }
            // 预输入这一行不属于哪一组手势，单开一节「共通输入」。
            if (page == "gestures") item { InputExperienceSettings(setOf(InputExperiencePart.SPECULATION), "共通输入") }
            if (page == "gestures") item { InputExperienceSettings(setOf(InputExperiencePart.DELETE), "删除键") }
            if (page == "gestures") item { InputExperienceSettings(setOf(InputExperiencePart.CURSOR), "光标与空格") }
            if (page == "gestures") item { InputExperienceSettings(setOf(InputExperiencePart.EDGE), "屏幕边缘") }
            // 大多数人不会去调的时长、距离滑条收在一起，默认收起（用户 10-31）；设置搜索点中会自动展开。
            if (page == "gestures") item {
                InputExperienceSettings(setOf(InputExperiencePart.TIMING), "时长与距离",
                    collapsedSummary = "空格与语言键长按、光标灵敏度")
            }
            // 隐藏操作的说明（用户 10-31）：这一页最下面一行，点进去是「按键技巧」；它不是设置，不占上面的位置。
            if (page == "gestures") item {
                SettingsSection(title = "说明", searchKey = "按键技巧入口", content = {
                    SettingsItem(Icons.TwoTone.Lightbulb, "按键技巧",
                        "Shift、Ctrl、空格、删除键的小技巧", showArrow = true,
                        onClick = { onOpenLayout("${SettingsRoutes.LayoutDisplay}?page=key_tips") })
                })
            }
        }
    }
}

/** 普通 Activity 中的校准入口，底边手势被系统拦走时仍可点按。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixedBottomCalibrationSettings(bubble: BottomLiftBubbleState) {
    val context = LocalContext.current
    var bottomPosition by remember(context) { mutableStateOf(SettingsPreferences.keyboardBottomPosition(context)) }
    var adjustment by remember(context) { mutableIntStateOf(SettingsPreferences.getKeyboardBottomAdjustmentDp(context)) }
    // 手填的系统手势条高度（0 = 没填）与键盘量到的值分开记，量到的值只用来显示和当滑条的起点。
    var systemHeight by remember(context) {
        mutableIntStateOf(SettingsPreferences.getKeyboardBottomSystemHeightDp(context) ?: 0)
    }
    var measuredSystemHeight by remember(context) {
        mutableIntStateOf(SettingsPreferences.getKeyboardBottomMeasuredSystemHeightDp(context) ?: 0)
    }
    var diagnostic by remember(context) { mutableStateOf(SettingsPreferences.getKeyboardBottomDiagnostic(context)) }
    var bottomLiftActions by remember(context) {
        mutableStateOf(SettingsPreferences.getPrefsPublic(context)
            .getBoolean(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_KEY,
                KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_ACTIONS))
    }
    var bottomLiftCompactBottomRow by remember(context) {
        mutableStateOf(SettingsPreferences.getPrefsPublic(context)
            .getBoolean(KeyboardInputPreferences.BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY,
                KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_COMPACT_BOTTOM_ROW))
    }
    var bottomLiftLeftAction by remember(context) {
        mutableStateOf(BottomLiftAction.fromId(
            SettingsPreferences.getPrefsPublic(context)
                .getString(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_ACTION_KEY, null),
            BottomLiftAction.LANGUAGE))
    }
    var bottomLiftRightAction by remember(context) {
        mutableStateOf(BottomLiftAction.fromId(
            SettingsPreferences.getPrefsPublic(context)
                .getString(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_ACTION_KEY, null),
            BottomLiftAction.CLIPBOARD))
    }
    // 两侧边距：拖动时只动本地，松手才写设置（见下面的滑条）。
    var bottomLiftSidePadding by remember(context) {
        mutableIntStateOf(normalizeBottomLiftSidePadding(SettingsPreferences.getPrefsPublic(context)
            .getInt(KeyboardInputPreferences.BOTTOM_LIFT_SIDE_PADDING_KEY, DEFAULT_BOTTOM_LIFT_SIDE_PADDING)))
    }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SettingsPreferences.KEY_KEYBOARD_BOTTOM_POSITION || key == SettingsPreferences.KEY_KEYBOARD_BOTTOM_DIAGNOSTIC ||
                SettingsPreferences.isBottomCalibrationKey(key)) {
                bottomPosition = SettingsPreferences.keyboardBottomPosition(context)
                adjustment = SettingsPreferences.getKeyboardBottomAdjustmentDp(context)
                diagnostic = SettingsPreferences.getKeyboardBottomDiagnostic(context)
                systemHeight = SettingsPreferences.getKeyboardBottomSystemHeightDp(context) ?: 0
            }
            // 键盘量到新的系统手势条高度会写一次，这一页跟着换当前值。
            if (key?.startsWith(SettingsPreferences.KEY_KEYBOARD_BOTTOM_SYSTEM_HEIGHT_MEASURED_DP) == true) {
                measuredSystemHeight = SettingsPreferences.getKeyboardBottomMeasuredSystemHeightDp(context) ?: 0
            }
            // 留白按钮的开关与左右功能可能在别处改（恢复备份、性能项），这一页跟着刷新。
            if (key == KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_KEY) {
                bottomLiftActions = prefs.getBoolean(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_KEY,
                    KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_ACTIONS)
            }
            if (key == KeyboardInputPreferences.BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY) {
                bottomLiftCompactBottomRow = prefs.getBoolean(KeyboardInputPreferences.BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY,
                    KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_COMPACT_BOTTOM_ROW)
            }
            if (key == KeyboardInputPreferences.BOTTOM_LIFT_LEFT_ACTION_KEY) {
                bottomLiftLeftAction = BottomLiftAction.fromId(
                    prefs.getString(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_ACTION_KEY, null), BottomLiftAction.LANGUAGE)
            }
            if (key == KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_ACTION_KEY) {
                bottomLiftRightAction = BottomLiftAction.fromId(
                    prefs.getString(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_ACTION_KEY, null), BottomLiftAction.CLIPBOARD)
            }
            if (key == KeyboardInputPreferences.BOTTOM_LIFT_SIDE_PADDING_KEY) {
                bottomLiftSidePadding = normalizeBottomLiftSidePadding(
                    prefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_SIDE_PADDING_KEY,
                        DEFAULT_BOTTOM_LIFT_SIDE_PADDING))
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    // 三档都从所选位置往下调（键盘那边到 0 为止）、往上抬，只存一套（11-19：原来跟着隐藏的贴底开关换存储，切档时数值会变）。
    val lowest = -80
    val value = adjustment.coerceAtLeast(lowest)
    val reference = "「${bottomPosition.label}」的位置"
    val position = when {
        value == 0 -> "底部留白 0 dp"
        value > 0 -> "从${reference}抬高 ${value} dp"
        else -> "从${reference}调低 ${-value} dp"
    }
    SettingsSection("固定键盘", showTitle = false) {
        // 「底部位置」三选一（11-08）：原「手势导航时键盘贴底」开关并进来，下面的留白在所选位置上微调。
        Column(Modifier.fillMaxWidth().settingsSearchAnchor("底部位置", bleed = 16.dp, bleedVertical = 6.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("底部位置", style = MaterialTheme.typography.titleSmall)
            SettingsPreferences.KeyboardBottomPosition.entries.forEach { option ->
                Row(Modifier.fillMaxWidth().clickable { SettingsPreferences.setKeyboardBottomPosition(context, option) }
                    .testTag("bottom-position:${option.name}").padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = bottomPosition == option, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(option.label, style = MaterialTheme.typography.bodyLarge)
                        Text(option.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(position, style = MaterialTheme.typography.titleSmall)
            Text("只调整键盘留白，系统导航按钮由手机设置控制",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // 三个按钮先在一行里排，窄屏放不下时「恢复默认」整个换到下一行。
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, (value - 2).coerceAtLeast(lowest)) },
                    enabled = value > lowest) { Text("调低") }
                OutlinedButton(onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, (value + 2).coerceAtMost(80)) },
                    enabled = value < 80) { Text("抬高") }
                TextButton(onClick = { SettingsPreferences.resetKeyboardBottomCalibration(context) },
                    modifier = Modifier.testTag("bottom-calibration-reset"),
                    enabled = bottomPosition != SettingsPreferences.KeyboardBottomPosition.AUTO || adjustment != 0) { Text("恢复默认") }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        BottomSystemHeightSettings(
            value = systemHeight,
            measured = measuredSystemHeight,
            onChange = { systemHeight = it },
            onCommit = { SettingsPreferences.setKeyboardBottomSystemHeightDp(context, systemHeight) },
            onReset = {
                SettingsPreferences.clearKeyboardBottomSystemHeightDp(context)
                systemHeight = 0
            },
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        Row(Modifier.fillMaxWidth()
            .settingsSearchAnchor("底部留白快捷按钮", bleed = 16.dp, bleedVertical = 6.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("底部留白快捷按钮", style = MaterialTheme.typography.titleSmall)
                Text("底部留白足够高时，在左右两侧显示可自定义的快捷按钮",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = bottomLiftActions,
                modifier = Modifier.testTag("bottom-lift-actions-switch"),
                onCheckedChange = { enabled ->
                    val prefs = SettingsPreferences.getPrefsPublic(context)
                    val editor = prefs.edit().putBoolean(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_KEY, enabled)
                    // 从关到开记一代；键盘进主键盘时据此把长按用法提醒一次，同一代只提醒一次。
                    if (enabled && !bottomLiftActions) {
                        editor.putInt(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_ENABLE_GEN_KEY,
                            prefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_ENABLE_GEN_KEY, 0) + 1)
                    }
                    editor.apply()
                    bottomLiftActions = enabled
                },
            )
        }
        if (bottomLiftActions) {
            HorizontalDivider(Modifier.padding(start = 32.dp, end = 16.dp))
            // 两组胶囊换成「留白条预览 + 气泡 + 两侧边距滑条」：预览里的两枚圆就是选功能的入口，
            // 边距滑条拖哪里，预览里的圆就在哪里。
            BottomLiftStripSettings(
                bubble = bubble,
                leftAction = bottomLiftLeftAction,
                rightAction = bottomLiftRightAction,
                sidePadding = bottomLiftSidePadding,
                onSidePaddingChange = { bottomLiftSidePadding = it },
                onSidePaddingCommit = {
                    SettingsPreferences.getPrefsPublic(context).edit()
                        .putInt(KeyboardInputPreferences.BOTTOM_LIFT_SIDE_PADDING_KEY,
                            normalizeBottomLiftSidePadding(bottomLiftSidePadding))
                        .apply()
                },
                onSelect = { side, action ->
                    val prefs = SettingsPreferences.getPrefsPublic(context)
                    val editor = prefs.edit()
                    // 换功能各自记一代，键盘进主键盘时据此把新的长按用法提醒一次（与原来两组胶囊一样）。
                    when (side) {
                        BottomLiftSide.LEFT -> {
                            editor.putString(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_ACTION_KEY, action.id)
                                .putInt(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_HINT_GEN_KEY,
                                    prefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_HINT_GEN_KEY, 0) + 1)
                            bottomLiftLeftAction = action
                        }
                        BottomLiftSide.RIGHT -> {
                            editor.putString(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_ACTION_KEY, action.id)
                                .putInt(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_HINT_GEN_KEY,
                                    prefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_HINT_GEN_KEY, 0) + 1)
                            bottomLiftRightAction = action
                        }
                    }
                    editor.apply()
                },
            )
        }
        HorizontalDivider(Modifier.padding(start = 32.dp, end = 16.dp))
        Row(Modifier.fillMaxWidth()
            .settingsSearchAnchor("紧凑一行", bleed = 16.dp, bleedVertical = 6.dp)
            .padding(start = 32.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("紧凑一行", style = MaterialTheme.typography.titleSmall)
                // 紧凑一行会隐掉主键盘底排的切换中英文键：留白左右都没设「语言切换」时把这句话写成警告色。
                val hasBottomLiftLanguage = bottomLiftLeftAction == BottomLiftAction.LANGUAGE ||
                    bottomLiftRightAction == BottomLiftAction.LANGUAGE
                Text(
                    if (hasBottomLiftLanguage)
                        "底排只留一个 123 键（!@# 并入其中），不显示语言切换键，空格居中加长"
                    else
                        "注意：当前留白左右按钮均未设为「语言切换」，开启此项后会隐去主键盘底排的切换中英文键，请确认已保留其他切换入口",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasBottomLiftLanguage) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                )
                // 它是上面那个开关的子项：母开关关着时不生效，写明原因（同其他被锁住的项）。
                if (!bottomLiftActions) SettingsLockNote("打开「底部留白快捷按钮」后可用")
            }
            Switch(
                checked = bottomLiftCompactBottomRow && bottomLiftActions,
                enabled = bottomLiftActions,
                colors = settingsSwitchColors(),
                modifier = Modifier.testTag("bottom-lift-compact-bottom-row-switch"),
                onCheckedChange = { enabled ->
                    SettingsPreferences.getPrefsPublic(context).edit()
                        .putBoolean(KeyboardInputPreferences.BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY, enabled)
                        .apply()
                    bottomLiftCompactBottomRow = enabled
                },
            )
        }
        // 底部诊断（11-19）：反馈「被挡住」「底下有缝」时把这一行一起发来，就知道是哪种手机、系统报了什么、按哪一步判断的。
        diagnostic?.let { line ->
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Column(Modifier.fillMaxWidth().settingsSearchAnchor("底部诊断").padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("底部诊断", style = MaterialTheme.typography.titleSmall)
                Text("底部被挡住或有缝时，复制这一行发给作者",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("bottom-diagnostic"))
                }
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(line)) }) { Text("复制") }
            }
        }
    }
}

/** 留白条左右两侧：气泡一次只开一边。 */
internal enum class BottomLiftSide { LEFT, RIGHT }

/** 预览条高度写死 56dp：设置页看不见真键盘，不跟用户实际拖出的留白高度走（那个可能只有几 dp）。 */
private val BOTTOM_LIFT_PREVIEW_HEIGHT = 56.dp
/** 预览里圆按钮与图标的直径。 */
private val BOTTOM_LIFT_PREVIEW_BUTTON = 44.dp
private val BOTTOM_LIFT_PREVIEW_ICON = 22.dp
/** 气泡宽度、尖角尺寸、尖角与圆的间距、气泡离屏幕边的最小距离。 */
private val BOTTOM_LIFT_BUBBLE_WIDTH = 176.dp
private val BUBBLE_ARROW_WIDTH = 14.dp
private val BUBBLE_ARROW_HEIGHT = 8.dp
private val BUBBLE_GAP = 6.dp
private val BUBBLE_SCREEN_MARGIN = 8.dp
/**
 * 气泡里一行的高度；卡片高度按行数算（行高乘当前可选项数，再加统一的内边距），
 * 才能在组合阶段算出它放不放得下。四行时还是原来那个 172dp（40 × 4 + 12）。
 */
private val BUBBLE_ROW_HEIGHT = 40.dp
/** 卡片上下内边距；列容器用的也是这个值，行高乘行数再加它两倍就是卡片高。 */
private val BUBBLE_VERTICAL_PADDING = 6.dp

/** 卡片高度：行数跟着 [BottomLiftAction] 的项数走，加一项就多一行，不多也不少。 */
private fun bottomLiftBubbleHeight(rowCount: Int): Dp =
    BUBBLE_ROW_HEIGHT * rowCount + BUBBLE_VERTICAL_PADDING * 2
/** 尖角离开气泡靠内那一端的距离：正好对着 44dp 圆的中心。 */
private val BUBBLE_ARROW_INSET = 30.dp

/**
 * 「底部留白快捷按钮」开关下面那一块：留白条预览、选功能的气泡、两侧边距滑条。
 * 哪一边的气泡开着由这里管，预览只负责画两枚圆并把点击报上来。
 */
@Composable
private fun BottomLiftStripSettings(
    bubble: BottomLiftBubbleState,
    leftAction: BottomLiftAction,
    rightAction: BottomLiftAction,
    sidePadding: Int,
    onSidePaddingChange: (Int) -> Unit,
    onSidePaddingCommit: () -> Unit,
    onSelect: (BottomLiftSide, BottomLiftAction) -> Unit,
) {
    // 开合只由 [bubble] 这一个状态说了算：两枚圆的点击（同一颗再点关、换一颗换边）、点外面、按返回、
    // 选中一项，全部落到它上面；气泡自己不判断开合，也就不会再出现「先被关掉又被点开」的闪。
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BottomLiftStripPreview(
            leftAction = leftAction,
            rightAction = rightAction,
            sidePadding = sidePadding,
            onCircleClick = bubble::toggle,
            onLeftBounds = { bubble.leftBounds = it },
            onRightBounds = { bubble.rightBounds = it },
        )
        Text(
            "点两枚圆可以更换左右按钮的功能",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BottomLiftSidePaddingSlider(sidePadding, onSidePaddingChange, onSidePaddingCommit)
    }
    val side = bubble.openSide
    if (side != null) {
        BottomLiftActionBubble(
            side = side,
            selected = if (side == BottomLiftSide.LEFT) leftAction else rightAction,
            circleBounds = if (side == BottomLiftSide.LEFT) bubble.leftBounds else bubble.rightBounds,
            onPick = { action ->
                onSelect(side, action)
                bubble.dismiss()
            },
        )
    }
}

/** 留白条示意：一条定高的横向区域，两枚圆按当前边距靠向两端，圆就是选功能的入口。 */
@Composable
private fun BottomLiftStripPreview(
    leftAction: BottomLiftAction,
    rightAction: BottomLiftAction,
    sidePadding: Int,
    onCircleClick: (BottomLiftSide) -> Unit,
    onLeftBounds: (Rect) -> Unit,
    onRightBounds: (Rect) -> Unit,
) {
    val padding = sidePadding.coerceIn(BOTTOM_LIFT_SIDE_PADDING_MIN, BOTTOM_LIFT_SIDE_PADDING_MAX).dp
    Box(
        Modifier.fillMaxWidth().height(BOTTOM_LIFT_PREVIEW_HEIGHT).testTag("bottom-lift-strip-preview")
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
            .padding(horizontal = padding),
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            BottomLiftStripCircle(
                action = leftAction,
                searchAnchor = "底部留白左侧按钮功能",
                testTag = "bottom-lift-preview-left",
                onClick = { onCircleClick(BottomLiftSide.LEFT) },
                onBounds = onLeftBounds,
            )
            BottomLiftStripCircle(
                action = rightAction,
                searchAnchor = "底部留白右侧按钮功能",
                testTag = "bottom-lift-preview-right",
                onClick = { onCircleClick(BottomLiftSide.RIGHT) },
                onBounds = onRightBounds,
            )
        }
    }
}

/** 预览里的一枚圆：画图标，点一下交给页面切换；位置报上去给气泡定位、给列表上的手势层认命中。 */
@Composable
private fun BottomLiftStripCircle(
    action: BottomLiftAction,
    searchAnchor: String,
    testTag: String,
    onClick: () -> Unit,
    onBounds: (Rect) -> Unit,
) {
    Box(
        modifier = Modifier.settingsSearchAnchor(searchAnchor, bleed = 6.dp, bleedVertical = 6.dp)
            .size(BOTTOM_LIFT_PREVIEW_BUTTON)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .onGloballyPositioned { onBounds(it.boundsInWindow()) }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = action.bottomLiftIcon,
            contentDescription = action.label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(BOTTOM_LIFT_PREVIEW_ICON),
        )
    }
}

/**
 * 气泡落在哪儿：只按被点那颗圆的实测矩形算（窗口坐标），不掺弹窗系统给的 anchorBounds——
 * 那是「调用气泡的那一层」（整段设置内容）的矩形，页面一滚就和圆没关系了。
 * 尖角朝哪、卡片贴圆的上边还是下边，都由这里同一个判断给出，外面不再单独算一遍。
 */
private class BottomLiftBubblePosition(
    private val circleBounds: Rect,
    cardHeightPx: Int,
    arrowHeightPx: Int,
    private val gapPx: Int,
    private val marginPx: Int,
    private val arrowInsetPx: Float,
) : PopupPositionProvider {
    /** 圆上方放得下整张卡片（含尖角与间距）就放上面，否则翻到圆下面。圆还没量到时先当放得下。 */
    val placedAbove: Boolean = circleBounds == Rect.Zero ||
        circleBounds.top - gapPx - (cardHeightPx + arrowHeightPx) >= marginPx

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        // 参数 anchorBounds 有意不用：它指的是调用气泡的那一层（整段设置内容），不是那颗圆。
        // 水平对着圆心（再把它钳在屏幕边距内），竖直就贴在圆的上边或下边。
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = (circleBounds.center.x - arrowInsetPx).roundToInt().coerceIn(marginPx, maxX)
        val y = if (placedAbove) circleBounds.top - popupContentSize.height - gapPx
        else circleBounds.bottom + gapPx
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
        return IntOffset(x, y.roundToInt().coerceIn(marginPx, maxY))
    }
}

/** 窗口坐标下这个点算不算落在矩形里；还没量到（全零）的矩形一律不算命中。 */
private fun Rect.containsPoint(x: Float, y: Float): Boolean =
    this != Rect.Zero && x >= left && x < right && y >= top && y < bottom

/**
 * 底部留白气泡的状态：住在页面那一层。气泡本身画在列表项里，但关闭和那两枚圆的命中区
 * 挂在列表上，两边共用这一份状态。
 */
internal class BottomLiftBubbleState {
    var openSide by mutableStateOf<BottomLiftSide?>(null)
    /** 两枚圆在窗口里的位置（圆的实测值）。 */
    var leftBounds by mutableStateOf(Rect.Zero)
    var rightBounds by mutableStateOf(Rect.Zero)
    /** 列表自己在窗口里的左上角：手势层拿到的是列表内的坐标，比圆的实测位置前要先加上它。 */
    var listOrigin by mutableStateOf(Offset.Zero)
    val isOpen: Boolean get() = openSide != null

    /** 同一颗圆再点关掉，另一颗直接换过去。 */
    fun toggle(side: BottomLiftSide) { openSide = if (openSide == side) null else side }
    fun dismiss() { openSide = null }
}

/**
 * 气泡开着时挂在列表上的一层判断。不盖一层遮罩：盖住就把事件全截走，页面就滚不动了。
 * - 落在两枚圆的矩形里：交给开关，并吃掉这次按下，免得下面的按钮再收一次
 * - 手指挪过触摸阈值：这是一次滑动，收起气泡但不消费，列表照常滚
 * - 几乎没动就抬起：这是一次点击，收起气泡并吃掉抬起，免得顺手切换下面的开关
 * 气泡卡片在另一个窗口里，这里的判断碰不到它。
 */
internal fun Modifier.bottomLiftBubbleTouches(bubble: BottomLiftBubbleState): Modifier = this
    // 记下列表在窗口里的原点：圆的矩形是窗口坐标，手势坐标是列表内的。
    .onGloballyPositioned { bubble.listOrigin = it.boundsInWindow().topLeft }
    .pointerInput(bubble) {
        val slop = viewConfiguration.touchSlop
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial)
                    .changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                if (!bubble.isOpen) continue
                val x = down.position.x + bubble.listOrigin.x
                val y = down.position.y + bubble.listOrigin.y
                val onCircle = when {
                    bubble.leftBounds.containsPoint(x, y) -> BottomLiftSide.LEFT
                    bubble.rightBounds.containsPoint(x, y) -> BottomLiftSide.RIGHT
                    else -> null
                }
                if (onCircle != null) {
                    bubble.toggle(onCircle)
                    // 吃掉这次按下：底下那颗圆自己的点击不再触发，开合只在开关这一处发生。
                    down.consume()
                }
                var dragged = false
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (onCircle == null && !dragged) {
                            bubble.dismiss()
                            change.consume()
                        }
                        break
                    }
                    if (onCircle == null && !dragged && (change.position - down.position).getDistance() > slop) {
                        dragged = true
                        bubble.dismiss()
                    }
                }
            }
        }
    }

/** 气泡尖角：朝下就是气泡在圆上方，朝上就是放到了下方。 */
@Composable
private fun BottomLiftBubbleArrow(pointingDown: Boolean, color: Color, centerXPx: Float) {
    val density = LocalDensity.current
    val widthPx = with(density) { BUBBLE_ARROW_WIDTH.toPx() }
    val bubbleWidthPx = with(density) { BOTTOM_LIFT_BUBBLE_WIDTH.toPx() }
    val left = (centerXPx - widthPx / 2f).coerceIn(0f, (bubbleWidthPx - widthPx).coerceAtLeast(0f))
    Box(Modifier.fillMaxWidth().height(BUBBLE_ARROW_HEIGHT)) {
        Canvas(Modifier.size(BUBBLE_ARROW_WIDTH, BUBBLE_ARROW_HEIGHT).offset { IntOffset(left.roundToInt(), 0) }) {
            val path = Path().apply {
                if (pointingDown) {
                    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height)
                } else {
                    moveTo(0f, size.height); lineTo(size.width, size.height); lineTo(size.width / 2f, 0f)
                }
                close()
            }
            drawPath(path, color)
        }
    }
}

/**
 * 选功能的气泡：只画那张卡片，按被点那颗圆的实测矩形摆（尖角对圆心、不出屏、上方放不下翻到下面）。
 * 关不关、换不换边全由页面那一处状态说了算；它不碰卡片以外的触摸，页面才滚得动。
 * 窗口不抢焦点：抢了就成了触摸模态，页面上的滑动全被它截走。
 */
@Composable
private fun BottomLiftActionBubble(
    side: BottomLiftSide,
    selected: BottomLiftAction,
    circleBounds: Rect,
    onPick: (BottomLiftAction) -> Unit,
) {
    val density = LocalDensity.current
    val cardHeight = bottomLiftBubbleHeight(BottomLiftAction.entries.size)
    val cardHeightPx = with(density) { cardHeight.roundToPx() }
    val arrowHeightPx = with(density) { BUBBLE_ARROW_HEIGHT.roundToPx() }
    val gapPx = with(density) { BUBBLE_GAP.roundToPx() }
    val marginPx = with(density) { BUBBLE_SCREEN_MARGIN.roundToPx() }
    // 尖角对着圆心：圆在左侧就靠卡片左端，在右侧就靠右端，卡片往屏内伸，不会伸到屏外。
    val arrowInsetPx = with(density) {
        (if (side == BottomLiftSide.LEFT) BUBBLE_ARROW_INSET else BOTTOM_LIFT_BUBBLE_WIDTH - BUBBLE_ARROW_INSET).toPx()
    }
    // 位置只从圆的矩形算一次，尖角方向也从同一份结果里拿。
    val position = remember(circleBounds, cardHeightPx, arrowHeightPx, gapPx, marginPx, arrowInsetPx) {
        BottomLiftBubblePosition(circleBounds, cardHeightPx, arrowHeightPx, gapPx, marginPx, arrowInsetPx)
    }
    val placedAbove = position.placedAbove
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Popup(
        popupPositionProvider = position,
        // 这个窗只负责画：不抢焦点、不管点外面、也不管返回键（返回在页面上接），
        // 关不关全由页面那个状态决定。
        onDismissRequest = null,
        properties = PopupProperties(focusable = false, dismissOnBackPress = false,
            dismissOnClickOutside = false, clippingEnabled = false),
    ) {
        Column(Modifier.width(BOTTOM_LIFT_BUBBLE_WIDTH)) {
            if (!placedAbove) BottomLiftBubbleArrow(pointingDown = false, color = surfaceColor, centerXPx = arrowInsetPx)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surfaceColor,
                shadowElevation = 6.dp,
                modifier = Modifier.width(BOTTOM_LIFT_BUBBLE_WIDTH).height(cardHeight)
                    .testTag("bottom-lift-action-bubble"),
            ) {
                Column(Modifier.padding(horizontal = 6.dp, vertical = BUBBLE_VERTICAL_PADDING)) {
                    BottomLiftAction.entries.forEach { action ->
                        val isSelected = action == selected
                        Row(
                            Modifier.fillMaxWidth().weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .then(if (isSelected) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier)
                                .clickable(role = Role.Button) { onPick(action) }
                                .testTag("bottom-lift-bubble:${action.id}")
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = action.bottomLiftIcon,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                action.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (placedAbove) BottomLiftBubbleArrow(pointingDown = true, color = surfaceColor, centerXPx = arrowInsetPx)
        }
    }
}

/** 两侧边距：标题行右侧写当前值，滑条 4–96 逐 1dp，拖动实时改预览，松手才写设置。 */
@Composable
private fun BottomLiftSidePaddingSlider(
    value: Int,
    onChange: (Int) -> Unit,
    onCommit: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().settingsSearchAnchor("两侧边距", bleed = 16.dp, bleedVertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("两侧边距", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("$value dp", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("上面两枚圆离键盘左右两边的距离", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(BOTTOM_LIFT_SIDE_PADDING_MIN, BOTTOM_LIFT_SIDE_PADDING_MAX)) },
            onValueChangeFinished = onCommit,
            valueRange = BOTTOM_LIFT_SIDE_PADDING_MIN.toFloat()..BOTTOM_LIFT_SIDE_PADDING_MAX.toFloat(),
            // 4–96 逐 1dp：中间的档数是「跨度 − 1」，默认 15 刚好落在格子上。
            steps = BOTTOM_LIFT_SIDE_PADDING_MAX - BOTTOM_LIFT_SIDE_PADDING_MIN - 1,
            modifier = Modifier.testTag("bottom-lift-side-padding"),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("贴边 4", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("靠中间 96", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * 系统手势条高度：手机在键盘底下留的那条（手势条，或系统画的切换输入法 / 收起键盘按钮）有多高。
 * 量得不准的机型在这里手填一个值，键盘按它兜底；不填时用键盘量到的值（[measured]）。
 */
@Composable
private fun BottomSystemHeightSettings(
    value: Int,
    measured: Int,
    onChange: (Int) -> Unit,
    onCommit: () -> Unit,
    onReset: () -> Unit,
) {
    val min = SettingsPreferences.KEYBOARD_BOTTOM_SYSTEM_HEIGHT_MIN_DP
    val max = SettingsPreferences.KEYBOARD_BOTTOM_SYSTEM_HEIGHT_MAX_DP
    Column(Modifier.fillMaxWidth().settingsSearchAnchor("系统手势条高度", bleed = 16.dp, bleedVertical = 6.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("系统手势条高度", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        value > 0 -> "$value dp"
                        measured > 0 -> "跟随系统（量到 $measured dp）"
                        else -> "跟随系统"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("bottom-system-height-value"),
                )
            }
            TextButton(onClick = onReset, enabled = value > 0,
                modifier = Modifier.testTag("bottom-system-height-reset")) { Text("恢复默认") }
        }
        Text("键盘底下留给系统手势条的高度，量得不准时改这里；不填按量到的值",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = (if (value > 0) value else measured).coerceIn(min, max).toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(min, max)) },
            onValueChangeFinished = onCommit,
            valueRange = min.toFloat()..max.toFloat(),
            // 1–80 逐 1dp：中间的档数是「跨度 − 1」。
            steps = max - min - 1,
            modifier = Modifier.testTag("bottom-system-height-slider"),
        )
    }
}

/** 「键盘布局」之外直接从首页进入的两页：route, title, one-line description. */
internal val LayoutDisplayPages = listOf(
    Triple("bottom_gap", "底部留白校准", "调整键盘底排的高度"),
    Triple("candidates", "候选词", "字号、注释、按钮、编码显示"),
    Triple("gestures", "按键与手势", "角标、删除键、空格、光标"),
    // 不在首页列出，从「按键与手势」最下面进入。
    Triple("key_tips", "按键技巧", "Shift、Ctrl、空格、删除键的小技巧"),
)

/** 按键显示：字号、键帽大小写、角标与双拼键位提示、点按气泡、顶部样式和底部圆角；放在「主题与外观」。 */
@Composable
internal fun KeyboardAppearanceSettings() {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        InputExperienceSettings(setOf(InputExperiencePart.KEY_TEXT), "键盘上显示的字")
                SettingsSection(title = "角标与气泡", content = {
                    // 11-01：去掉和「双拼键位提示」的互锁和「和角标一起显示」开关；都开着时键面自动分层（KeyButton 的 dpWithCorners）。
                    val keyPrefs = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
                    // 上下角标的显示、不透明度 12-04 放进了「自定义按键 › 键上显示」；12-14 放回这里（不改键的人也找得到）。
                    // 和「自定义按键 › 键上显示」是同一个组件、同一份设置。
                    CornerHintVisibilitySettings(Modifier.padding(16.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    CornerHintOpacitySetting(Modifier.padding(16.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 双拼键位提示（11-01 从「双拼方案」页搬来，存的值不变）：和角标同在键面上，放一起。
                    Row(
                        modifier = Modifier.settingsSearchAnchor("双拼键位提示")
                            .fillMaxWidth()
                            .testTag("double-pinyin-key-hints")
                            .toggleable(value = keyPrefs.doublePinyinKeyHints, role = Role.Switch) {
                                keyPrefs.copy(language = keyPrefs.language.copy(doublePinyinKeyHints = it)).save(context)
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "双拼键位提示",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "用双拼时，按键上显示声母和韵母",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.DOUBLE_PINYIN_KEY_HINTS)
                        }
                        Switch(checked = keyPrefs.doublePinyinKeyHints, onCheckedChange = null)
                    }
                    // 图例：上面的角标显示、不透明度和双拼键位提示开关一起实时变化。
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                        KeyFaceHintsLegend(keyPrefs.swipeUpHints, keyPrefs.swipeDownHints, keyPrefs.doublePinyinKeyHints,
                            keyPrefs.cornerHintOpacity)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 功能键不显示提示字（GitHub #11 #60，别人的需求，默认关）：空格的方案名、删除键的「清空」、重输键的「重输」。
                    Row(
                        modifier = Modifier.settingsSearchAnchor("功能键不显示提示字")
                            .fillMaxWidth()
                            .testTag("hide-function-key-hints")
                            .toggleable(value = keyPrefs.hideFunctionKeyHints, role = Role.Switch) {
                                keyPrefs.copy(appearance = keyPrefs.appearance.copy(hideFunctionKeyHints = it)).save(context)
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "功能键不显示提示字",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "删除、重输键和按住空格移光标时不写提示字",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.HIDE_FUNCTION_KEY_HINTS)
                        }
                        Switch(checked = keyPrefs.hideFunctionKeyHints, onCheckedChange = null)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    // 空格上的布局名换布局后淡出（他 12-13，群友嫌「中文26键」几个字多余，默认开）：
                    // 换布局时还看得到是哪个布局，1 秒多后淡成空格图标。所有布局的空格都是同一个键（LayoutFeature.SPACE_NAME_FADE）。
                    Row(
                        modifier = Modifier.settingsSearchAnchor("空格上的布局名换布局后淡出")
                            .fillMaxWidth()
                            .testTag("space-name-fade")
                            .toggleable(value = keyPrefs.spaceNameFade, role = Role.Switch) {
                                keyPrefs.copy(appearance = keyPrefs.appearance.copy(spaceNameFade = it)).save(context)
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "空格上的布局名换布局后淡出",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "换布局时空格写出「中文26键」等，1 秒多后淡成空格图标；关掉一直显示",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = keyPrefs.spaceNameFade, onCheckedChange = null)
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    val showPressBubble = keyPrefs.showPressBubble
                    Row(
                        modifier = Modifier.settingsSearchAnchor("点按弹出气泡")
                            .fillMaxWidth()
                            .toggleable(value = showPressBubble, role = Role.Switch) {
                                SettingsPreferences.setShowPressBubble(context, it)
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "点按弹出气泡",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "按下时在键上方显示放大的字",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.PRESS_BUBBLE)
                        }
                        Switch(checked = showPressBubble, onCheckedChange = null)
                    }
                })
                SettingsSection(title = "键盘顶部样式", content = {
                    // 11-01：主题页「柔化顶部边缘」并进来成三选一；存的还是「顶部圆角」「柔化顶部边缘」两个值，见 KeyboardTopStyle。
                    val roundedTop = com.kingzcheung.xime.ui.keyboard.rememberRoundedKeyboardTop()
                    val softTopEdge = com.kingzcheung.xime.ui.keyboard.rememberGlassSoftTopEdge()
                    val glassOn = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences().frostedGlass.enabled
                    val topStyle = com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle.of(roundedTop, softTopEdge, glassOn)
                    Column(Modifier.settingsSearchAnchor("键盘顶部样式").fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth().choiceCardRowHeight(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle.entries.forEach { style ->
                                val enabled = style != com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle.SOFT || glassOn
                                IllustratedChoiceCard(style.label, topStyle == style, enabled = enabled,
                                    onClick = {
                                        SettingsPreferences.setRoundedKeyboardTop(context, style.roundedTop)
                                        SettingsPreferences.setGlassSoftTopEdge(context, style.softTopEdge)
                                    },
                                    modifier = Modifier.weight(1f), tag = "keyboard-top-style:${style.name}") {
                                    KeyboardTopStyleIllustration(style)
                                }
                            }
                        }
                        Text(when (topStyle) {
                            com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle.ROUNDED -> "固定键盘顶部两角是圆角。"
                            com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle.SQUARE -> "固定键盘顶部是直角。"
                            com.kingzcheung.xime.ui.keyboard.KeyboardTopStyle.SOFT -> "固定键盘上沿渐变过渡。"
                        } + "悬浮键盘不受影响。", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!glassOn) SettingsNote("「柔化」要先打开「材质效果 › 玻璃效果」", jumps = listOf("材质效果 › 玻璃效果"))
                    }
                })
                SettingsSection(title = "键盘底部样式", content = {
                    var rounded by remember { mutableStateOf(SettingsPreferences.roundedKeyboardBottom(context)) }
                    Row(
                        Modifier.settingsSearchAnchor("键盘底部圆角").fillMaxWidth().testTag("rounded-keyboard-bottom-setting")
                            .toggleable(value = rounded, role = Role.Switch, onValueChange = {
                                rounded = it
                                SettingsPreferences.setRoundedKeyboardBottom(context, it)
                            }).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("键盘底部圆角", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (rounded) "底部圆角，系统按钮下保留底色"
                                else "底部直角，导航栏跟键盘同色",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = rounded, onCheckedChange = null)
                    }
                })
    }
}

/** 手写：停顿识别、公式标记；放在「语音与手写」。 */
@Composable
internal fun HandwritingSettings() {
    InputExperienceSettings(setOf(InputExperiencePart.HANDWRITING), "手写")
}

/**
 * 「候选栏按钮」下面三个开关的一行，照效果图：没有图标，名字和说明里的 ‹ ⊗ 画成候选栏上的图标。
 * 被锁住（[lockMessage]）时开关拨不动，说明下面写原因，「」里点一下跳过去。
 */
@Composable
private fun CandidateSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String? = null,
    lockMessage: String? = null,
) {
    val locked = lockMessage != null
    Row(
        Modifier.settingsSearchAnchor(title).fillMaxWidth()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .then(if (locked) Modifier else Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            GlyphText(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium)
            if (subtitle.isNotEmpty()) GlyphText(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            if (lockMessage != null) SettingsLockNote(lockMessage)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = !locked, colors = settingsSwitchColors())
    }
}

/** 候选栏三种用法的卡片名（11-24 他定默认、经典；11-25 他嫌「收键盘」蠢，改「右侧收起」）。 */
internal fun candidateRightKeyName(mode: com.kingzcheung.xime.settings.CandidateRightKey): String = when (mode) {
    com.kingzcheung.xime.settings.CandidateRightKey.EXPAND -> "默认"
    com.kingzcheung.xime.settings.CandidateRightKey.HIDE -> "右侧收起"
    com.kingzcheung.xime.settings.CandidateRightKey.CLOSE -> "经典"
}

@Composable
internal fun CandidateWeightSetting() {
    val context = LocalContext.current
    SettingsToggleItem(Icons.TwoTone.FormatBold, "突出显示选中词",
        "关闭后只用底色标出选中词",
        checked = com.kingzcheung.xime.ui.theme.LocalSelectedCandidateWeight.current == FontWeight.Medium,
        onCheckedChange = { SettingsPreferences.setEmphasizeSelectedCandidate(context, it) })
}

/** 「首选词字色」弹层编辑的目标色槽：深浅通用，或浅色 / 深色各自一个。 */
private enum class SelectedColorSlot(val label: String, val tag: String) {
    UNIVERSAL("深浅通用首选词色", "universal"),
    LIGHT("浅色首选词色", "light"),
    DARK("深色首选词色", "dark"),
}

/**
 * 「首选词字色」在某一深浅下没设自定义色时当作初始色的那一个自动色。
 * 与候选栏自动配色同一个纯函数，取料按当前皮肤配色 [skin]：皮肤显式设了首选词色就显式用皮肤色，
 * 普通字色、强调色、承托底色优先取皮肤调色板，未设的槽才回退主题 / 中性色。
 */
private fun autoSelectedCandidateColorPreview(themeId: String, dark: Boolean, skin: StudioPaletteOverride): Color {
    val palette = resolveKeyboardPalette(themeId, dark)
    val neutral = resolveNeutralCandidateInputPalette(dark)
    return candidateTextColorFor(
        isSelected = true,
        emphasizeSelected = true,
        normalText = skin.candidateTextArgb?.let(::Color) ?: neutral.candidateText,
        // 真实候选栏的承托底色是键盘底色（皮肤设了就是皮肤色，否则主题底色），候选栏自有背景再叠上去。
        stripSurface = candidateStripSurface(
            skin.candidateBarBgArgb?.let(::Color) ?: Color.Transparent,
            skin.keyboardBgArgb?.let(::Color) ?: palette.background,
        ),
        accent = skin.accentArgb?.let(::Color) ?: palette.accent,
        skinSelectedTextColor = skin.candidateSelectedTextArgb?.let(::Color),
        settings = SelectedCandidateColorSettings(),
        isDarkTheme = dark,
    )
}

/**
 * 「首选词字色」：开启「突出显示选中词」时，选中的首选词用哪个字色。
 * 自动（跟随皮肤/主题配色）/ 自定义（深浅通用）/ 自定义（深浅分别），可随时「恢复自动」；
 * 色值保留在存储里，切回自定义模式时沿用上次的颜色。开关关着时只用底色，这一项仍可预先设好。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun SelectedCandidateColorSetting() {
    val context = LocalContext.current
    var settings by remember(context) { mutableStateOf(SettingsPreferences.selectedCandidateColorSettings(context)) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in SettingsPreferences.SELECTED_CANDIDATE_COLOR_KEYS) {
                settings = SettingsPreferences.selectedCandidateColorSettings(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val darkMode = SettingsPreferences.getDarkMode(context)
    val darkNow = when (darkMode) {
        0 -> false
        1 -> true
        else -> isSystemInDarkTheme()
    }
    val themeId = SettingsPreferences.getKeyboardTheme(context)
    // 当前生效的皮肤配色（未开视觉工坊皮肤时全空，按主题 / 中性色取料）：色块与取色器初始色都和真实候选栏同源。
    val customStyle = rememberKeyCustomStyleConfig()
    val lightSkin = customStyle.paletteFor(false)
    val darkSkin = customStyle.paletteFor(true)
    // 深色主题与 XimeTheme 里的 effectiveThemeId 同口径：深色优先取配置中深色那一档主题。
    val darkThemeId = remember(themeId) { KeysConfigHelper.loadThemeIdForMode(context, true).ifEmpty { themeId } }
    val lightAuto = remember(themeId, lightSkin) { autoSelectedCandidateColorPreview(themeId, dark = false, skin = lightSkin) }
    val darkAuto = remember(darkThemeId, darkSkin) { autoSelectedCandidateColorPreview(darkThemeId, dark = true, skin = darkSkin) }
    val universalColor = settings.universalArgb?.let(::Color) ?: if (darkNow) darkAuto else lightAuto
    val lightColor = settings.lightArgb?.let(::Color) ?: lightAuto
    val darkColor = settings.darkArgb?.let(::Color) ?: darkAuto
    // 两个色块各自一个取色弹层，同一刻只开一个。
    var editing by remember { mutableStateOf<SelectedColorSlot?>(null) }

    Column(
        Modifier.settingsSearchAnchor("首选词字色").fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("首选词字色", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(
            "开启“突出显示选中词”后生效，关闭时只用底色标出",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SettingsChoiceChip(
                selected = settings.mode == SelectedCandidateColorMode.AUTO,
                onClick = { SettingsPreferences.setSelectedCandidateColorMode(context, SelectedCandidateColorMode.AUTO) },
                label = "自动",
            )
            SettingsChoiceChip(
                selected = settings.mode == SelectedCandidateColorMode.CUSTOM_UNIVERSAL,
                onClick = { SettingsPreferences.setSelectedCandidateColorMode(context, SelectedCandidateColorMode.CUSTOM_UNIVERSAL) },
                label = "自定义（深浅通用）",
            )
            SettingsChoiceChip(
                selected = settings.mode == SelectedCandidateColorMode.CUSTOM_SEPARATE,
                onClick = { SettingsPreferences.setSelectedCandidateColorMode(context, SelectedCandidateColorMode.CUSTOM_SEPARATE) },
                label = "自定义（深浅分别）",
            )
        }
        when (settings.mode) {
            SelectedCandidateColorMode.AUTO -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ColorSwatchPreview(color = if (darkNow) darkAuto else lightAuto, modifier = Modifier.size(18.dp))
                Text("按当前主题自动配色", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SelectedCandidateColorMode.CUSTOM_UNIVERSAL -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectedCandidateColorSwatch(SelectedColorSlot.UNIVERSAL, universalColor) { editing = SelectedColorSlot.UNIVERSAL }
            }
            SelectedCandidateColorMode.CUSTOM_SEPARATE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectedCandidateColorSwatch(SelectedColorSlot.LIGHT, lightColor) { editing = SelectedColorSlot.LIGHT }
                SelectedCandidateColorSwatch(SelectedColorSlot.DARK, darkColor) { editing = SelectedColorSlot.DARK }
            }
        }
        TextButton(
            onClick = { SettingsPreferences.setSelectedCandidateColorMode(context, SelectedCandidateColorMode.AUTO) },
            enabled = settings.mode != SelectedCandidateColorMode.AUTO,
        ) { Text("恢复自动") }
    }

    val slot = editing
    if (slot != null) {
        val saved = when (slot) {
            SelectedColorSlot.UNIVERSAL -> settings.universalArgb
            SelectedColorSlot.LIGHT -> settings.lightArgb
            SelectedColorSlot.DARK -> settings.darkArgb
        }
        val fallback = when (slot) {
            SelectedColorSlot.UNIVERSAL -> if (darkNow) darkAuto else lightAuto
            SelectedColorSlot.LIGHT -> lightAuto
            SelectedColorSlot.DARK -> darkAuto
        }
        AlertDialog(
            onDismissRequest = { editing = null },
            text = {
                StudioHsvaColorPicker(
                    title = slot.label,
                    currentArgb = saved,
                    fallbackArgb = fallback.toArgb(),
                    includeAlpha = false,
                    fallbackLabel = "当前自动配色",
                    onColorChange = { argb ->
                        when (slot) {
                            SelectedColorSlot.UNIVERSAL -> SettingsPreferences.setSelectedCandidateColorUniversal(context, argb)
                            SelectedColorSlot.LIGHT -> SettingsPreferences.setSelectedCandidateColorLight(context, argb)
                            SelectedColorSlot.DARK -> SettingsPreferences.setSelectedCandidateColorDark(context, argb)
                        }
                    },
                    onReset = {
                        when (slot) {
                            SelectedColorSlot.UNIVERSAL -> SettingsPreferences.setSelectedCandidateColorUniversal(context, null)
                            SelectedColorSlot.LIGHT -> SettingsPreferences.setSelectedCandidateColorLight(context, null)
                            SelectedColorSlot.DARK -> SettingsPreferences.setSelectedCandidateColorDark(context, null)
                        }
                    },
                )
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("完成") } },
        )
    }
}

/** 首选词字色的一枚可点色块：预览当前生效色，点开取色弹层。 */
@Composable
private fun SelectedCandidateColorSwatch(slot: SelectedColorSlot, color: Color, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick).testTag("selected-candidate-color-${slot.tag}"),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ColorSwatchPreview(color = color, modifier = Modifier.size(18.dp))
            Text(slot.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
