package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.BuiltinLetterLayouts
import com.kingzcheung.xime.settings.CornerVariant
import com.kingzcheung.xime.settings.CustomKeyboardLayout
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.CustomLayoutSymbols
import com.kingzcheung.xime.settings.FourteenKeySymbols
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LetterSwipeBindings
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.settings.RailSide
import com.kingzcheung.xime.settings.SectionLayoutSymbols
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.newCopyDraftOf
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.AnchorSlot
import com.kingzcheung.xime.ui.keyboard.KeySlide
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LetterSlot
import com.kingzcheung.xime.ui.keyboard.NineGridFrame
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons
import com.kingzcheung.xime.ui.keyboard.SlideKeyboard
import com.kingzcheung.xime.ui.keyboard.UnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.copy
import com.kingzcheung.xime.ui.keyboard.drawKeyCapSkinImage
import com.kingzcheung.xime.ui.keyboard.fourteenHomeRowLastKeyToEdge
import com.kingzcheung.xime.ui.keyboard.isStandardNineKeyRow1
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.letterKeyboardFrame
import com.kingzcheung.xime.ui.keyboard.modeSlotOrder
import com.kingzcheung.xime.ui.keyboard.planRailFrameRow
import com.kingzcheung.xime.ui.keyboard.registerUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.rememberUnifiedKeyOverlayImage
import com.kingzcheung.xime.ui.keyboard.spacePunctuationKeys
import com.kingzcheung.xime.ui.keyboard.toggleKeySlide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 皮肤编辑器「布局工作区」页签：整盘尺寸与边框（[FrameAndSizePanel]）与各键盘形态的页签
 * （26 键 / 九键 / 14 键 / 自定义布局 / 数字 / 符号 / 笔画）。摘自 Cj KeyboardVisualStudioScreen.kt。
 * 共享件（预览键帽、功能键面板、单键几何与皮肤、皮肤与音效格式刷、单键音效面板）在同包 KeyboardWorkspaceParts.kt。
 * 与 Cj 的差异：
 * - 方案自带扩展布局页签（Cj SectionLayoutStudioTab）已迁入，差异见该函数上方注释；
 * - Ctrl 触发数据层（ctrlBindings / t9CtrlShortcuts / CtrlShortcuts.quickActions）已迁入：
 *   KeyCtrlActionPicker 与按键滑动动作里的「Ctrl 触发」已接上；
 * - 数字行槽位绑定（NumberRowBindings）已迁入：数字行单键面板与预览都按槽位配置显示；
 * - 中英文 26 键角标同步已迁入：英文 26 键可跟随中文角标（自动转半角），并可按当前 variant 一键同步；
 * - 底排标点覆盖（QwertySwipeSymbols.loadBottomPunctuation / saveBottomPunctuation）已迁入，
 *   四个字母布局页签的逗号/句号分支共用 BottomPunctuationKeyEditorPanel；
 * - Cf 没有 languageKeyOnLeft：语言键固定画在空格之后、回车之前；
 * - Cf 的 KeyboardInputPreferences 没有 update()：统一走 KeyboardWorkspaceParts.kt 的 updateInputPreferences；
 * - 九键 / 14 键的「拂动选字母」「九键滑行」「双字母左右滑」按 Cf 的键上手势（KeySlide）读写，
 *   九键滑行与 14 键左右滑的预览态与 Cj 的旧开关字段保持一致（toggleKeySlide 会同步旧字段）。
 */
internal enum class KeyFunctionTarget(val title: String) {
    SHIFT("Shift 大小写键"),
    DELETE("删除键"),
    SYMBOL("符号键 (!@#)"),
    NUMBER("数字键 (123)"),
    LANGUAGE("语言 / 切换键"),
    SPACE("空格键"),
    ENTER("回车键"),
    COMMA("逗号标点键"),
    PERIOD("句号标点键"),
    NUMBER_ROW("数字行"),
    ROW2_LEFT_GAP("第二排左侧留白 (A 键左)"),
    ROW2_RIGHT_GAP("第二排右侧留白 (L 键右)"),
    SIDE_T9("九键左栏符号"),
    T9_GRID("九键数字键"),
}

@Composable
internal fun FrameAndSizePanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val isLandscapeNow = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val heightDp = remember(tick) { SettingsPreferences.getKeyboardHeightDp(context, isLandscape = false) }
    val floating = remember(tick, isLandscapeNow) { SettingsPreferences.isFloatingMode(context, isLandscape = isLandscapeNow) }
    val roundedBottom = remember(tick) { SettingsPreferences.roundedKeyboardBottom(context) }

    StudioSliderRow(
        title = "竖屏固定键盘高度",
        valueLabel = if (heightDp <= 0) "自动默认" else "$heightDp dp",
        value = (if (heightDp <= 0) 260 else heightDp).toFloat().coerceIn(180f, 380f),
        valueRange = 180f..380f,
        steps = 39,
    ) { SettingsPreferences.setKeyboardHeightDp(context, (it / 5f).roundToInt() * 5, isLandscape = false) }
    if (heightDp > 0) {
        TextButton(onClick = { SettingsPreferences.setKeyboardHeightDp(context, 0, isLandscape = false) }) {
            Text("恢复竖屏默认高度")
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text("各排高度比例（整行缩放，不破坏对齐）", style = MaterialTheme.typography.labelLarge)
    listOf(
        KeyCustomStyleConfig.ROW_NUM to "数字行高度",
        KeyCustomStyleConfig.ROW_0 to "第一排（Q–P）高度",
        KeyCustomStyleConfig.ROW_1 to "第二排（A–L）高度",
        KeyCustomStyleConfig.ROW_2 to "第三排（Shift–⌫）高度",
        KeyCustomStyleConfig.ROW_BOTTOM to "底排（空格/回车）高度",
    ).forEach { (rowId, label) ->
        val cur = customStyle.rowHeightWeights[rowId] ?: 1f
        StudioSliderRow(
            title = label,
            valueLabel = "${(cur * 100f).roundToInt()}%",
            value = cur.coerceIn(KeyCustomStyleConfig.MIN_ROW_HEIGHT_SCALE, KeyCustomStyleConfig.MAX_ROW_HEIGHT_SCALE),
            valueRange = KeyCustomStyleConfig.MIN_ROW_HEIGHT_SCALE..KeyCustomStyleConfig.MAX_ROW_HEIGHT_SCALE,
            steps = 18,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withRowHeight(rowId, v))
        }
    }
    if (customStyle.rowHeightWeights.isNotEmpty()) {
        TextButton(onClick = { KeyCustomStyleStore.save(context, customStyle.copy(rowHeightWeights = emptyMap())) }) {
            Text("恢复各排默认高度比例")
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    val floatingLocked = com.kingzcheung.xime.ui.keyboard.rememberFloatingGeometryLocked()
    var perOrientation by remember(tick) {
        mutableStateOf(com.kingzcheung.xime.settings.OrientationLayouts.isEnabled(context))
    }
    StudioSwitchRow("横竖屏分开记布局", "横屏、竖屏和折叠屏的两块屏各用各的布局", perOrientation) {
        perOrientation = it
        com.kingzcheung.xime.settings.OrientationLayouts.setEnabled(context, it)
    }
    StudioSwitchRow("悬浮键盘模式", "卡片式悬浮显示，可自由拖动（按当前横竖屏独立记忆）", floating) {
        SettingsPreferences.setFloatingMode(context, it, isLandscape = isLandscapeNow)
    }
    StudioSwitchRow(
        "锁定悬浮键盘位置和大小",
        "锁定后不能移动或缩放，长按底部横条可解锁",
        floatingLocked,
    ) {
        SettingsPreferences.setFloatingGeometryLocked(context, it)
    }
    StudioSwitchRow("底部圆角与透明导航栏", "底部圆角并使系统导航栏透明", roundedBottom) {
        SettingsPreferences.setRoundedKeyboardBottom(context, it)
    }
    StudioSwitchRow("加宽按键", "缩小左右边距和横向键缝，键帽更宽", inputSettings.wideKeys) {
        SettingsPreferences.setWideKeysEnabled(context, it)
    }
    StudioSwitchRow("分体键盘", "键盘左右分栏排布（适合大屏或双手）", inputSettings.splitKeyboardEnabled) {
        SettingsPreferences.setSplitKeyboardEnabled(context, it)
    }
    if (inputSettings.splitKeyboardEnabled) {
        StudioSwitchRow("分体右半边补充 G 键", "右半中排多放一个 G 键", inputSettings.splitRightG, searchAliases = listOf("右半边也放 G 键")) {
            SettingsPreferences.setSplitRightGEnabled(context, it)
        }
    }
    StudioSwitchRow("填满键盘中缝与两侧空白", "用键盘底色填满分体中缝及窄键盘两侧镂空区域", inputSettings.fillBlankAreas, searchAliases = listOf("填满分体中缝与两侧空白", "填满留空处")) {
        SettingsPreferences.setKeyboardBlankFilled(context, it)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QwertyStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    hintsUp: Boolean,
    hintsDown: Boolean,
    onOpenCustomLayout: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var english by rememberSaveable { mutableStateOf(false) }
    val variant = CornerVariant.of(inputSettings.numberRow, hintsUp, hintsDown)
    var selectedLetter by rememberSaveable { mutableStateOf<String?>("a") }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    /** 0 = 符号/功能, 1 = 尺寸与圆角, 2 = 单键皮肤, 3 = 单键音效 */
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "隐藏「!@# 符号」键" in keys || "按住此键当 Ctrl 快捷键" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name; keySubTab = 0
            }
            "Ctrl 触发绑定" in keys || "按键快捷动作（Ctrl 触发）" in keys -> {
                selectedLetter = "a"; selectedFn = null; keySubTab = 0
            }
            "隐藏「123 数字」键" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.NUMBER.name; keySubTab = 0
            }
            "隐藏「语言键」" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.LANGUAGE.name; keySubTab = 0
            }
            "空格左侧逗号键" in keys || "隐藏「，」逗号键" in keys || "空格两侧的标点" in keys || "底排标点" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.COMMA.name; keySubTab = 0
            }
            "空格右侧句号键" in keys || "隐藏「。」句号键" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.PERIOD.name; keySubTab = 0
            }
            "切换键盘保持对齐" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.ENTER.name; keySubTab = 1
            }
            "第二排两侧留白" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name; keySubTab = 0
            }
            "显示空格小符号 (␣)" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SPACE.name; keySubTab = 2
            }
            "显示删除图标 (⌫)" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name; keySubTab = 2
            }
            "自定义符号键文字" in keys || "自定义符号/数字键文字" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name; keySubTab = 2
            }
            "自定义数字键文字" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.NUMBER.name; keySubTab = 2
            }
            "删除键上下滑动作" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name; keySubTab = 0
            }
            "回车键上下滑动作" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.ENTER.name; keySubTab = 0
            }
            "符号键松手打开符号的时限" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name; keySubTab = 0
            }
            "空格键长按与手势行为" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SPACE.name; keySubTab = 0
            }
            "删除键其他行为" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name; keySubTab = 0
            }
            "Shift 锁定与分词行为" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SHIFT.name; keySubTab = 0
            }
            "长按语言键行为与触发时长" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.LANGUAGE.name; keySubTab = 0
            }
            "回车键发送与换行行为" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.ENTER.name; keySubTab = 0
            }
            "单键宽窄与内缩圆角" in keys -> {
                keySubTab = 1
            }
            "单键皮肤" in keys -> {
                keySubTab = 2
            }
            "单键音效" in keys -> {
                keySubTab = 3
            }
        }
    }
    var syncRev by remember { mutableIntStateOf(0) }
    var values by remember(english, variant, syncRev) {
        mutableStateOf(KeysConfigHelper.qwertySymbolEditorValues(context, english, variant))
    }
    var originalOverrides by remember(english, variant, syncRev) {
        mutableStateOf(QwertySwipeSymbols.load(context, english, variant))
    }
    var originalValues by remember(english, variant, syncRev) {
        mutableStateOf(values)
    }
    var swipes by remember(english, variant, syncRev) {
        mutableStateOf(LetterSwipeBindings.load(context, english))
    }
    var followOverrides by remember(english, variant, syncRev) {
        mutableStateOf(QwertySwipeSymbols.loadFollows(context, english, variant))
    }
    val bottomPunctScope = if (english) QwertySwipeSymbols.BottomPunctuationScope.EN else QwertySwipeSymbols.BottomPunctuationScope.ZH
    var bottomPunctOverrides by remember(english, tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, bottomPunctScope))
    }
    var statusMsg by remember { mutableStateOf("") }
    var englishFollowZh by remember(tick, syncRev) {
        mutableStateOf(QwertySwipeSymbols.isEnglishFollowChinese(context))
    }
    var showSyncDialog by remember { mutableStateOf(false) }
    val persistMutex = remember { Mutex() }
    val latestEnglish by rememberUpdatedState(english)
    val latestVariant by rememberUpdatedState(variant)
    val latestScopeSyncRev by rememberUpdatedState(syncRev)

    fun persistLetter(
        nextValues: Map<String, String>,
        nextSwipes: Map<String, String> = swipes,
        nextFollows: Map<String, Boolean> = followOverrides,
        notice: String = "已保存",
        removedOverrideKeys: Set<String> = emptySet(),
    ) {
        // 相对「本次点击前的界面值 values」计算增量补丁，确保慢 IO 下 A->B->A 连续保存也能按序写回 A。
        val targetEnglish = english
        val targetVariant = variant
        val targetSyncRev = syncRev
        val prevValues = values
        val addedOrUpdated = nextValues.filter { (k, v) -> prevValues[k] != v }
        val targetSwipes = nextSwipes.toMap()
        val targetFollows = nextFollows.toMap()
        values = nextValues
        swipes = targetSwipes
        followOverrides = targetFollows
        scope.launch {
            val savedSnapshot = runCatching {
                persistMutex.withLock {
                    withContext(Dispatchers.IO) {
                        val latestPersisted = QwertySwipeSymbols.load(context, targetEnglish, targetVariant)
                        val merged = (latestPersisted - removedOverrideKeys) + addedOrUpdated
                        QwertySwipeSymbols.save(context, targetEnglish, merged, targetSwipes, targetVariant, targetFollows)
                        merged
                    }
                }
            }
            val sameScope = latestEnglish == targetEnglish &&
                latestVariant == targetVariant &&
                latestScopeSyncRev == targetSyncRev
            savedSnapshot.onSuccess { merged ->
                if (sameScope) {
                    originalOverrides = merged
                    originalValues = nextValues
                    statusMsg = notice
                }
            }.onFailure { err ->
                if (sameScope) {
                    statusMsg = "保存失败（已保留未保存内容，请重试）：${err.message}"
                }
            }
        }
    }

    // 语言切换 + 结构并行开关条
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(selected = !english, onClick = { english = false }, label = { Text("中文 26 键") })
        SettingsChoiceChip(selected = english, onClick = { english = true }, label = { Text("英文 26 键") })
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    val cornerStateLabel = CornerVariant.of(inputSettings.numberRow, hintsUp, hintsDown).label
    Text(
        "当前状态：${if (english) "英文" else "中文"} 26 键（$cornerStateLabel）。点字母键可改角标与滑动动作，点第二排两侧占位格可关闭留白。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val follows = QwertySwipeSymbols.follows(english, variant, followOverrides)
    val reverseSwipe = inputSettings.reverseSymbolSwipe
    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKey(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelect(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKey(targetStyleId, null) else onSelect()
    }

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
    var selectedNumRowIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedNumRowId by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabel by rememberSaveable { mutableStateOf("1") }

    // 26 键完整交互示意图
    val qwertyUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val qwertyUnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val qwertyUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val qwertyBodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val qwertyRowHeights = remember(qwertyBodyMetrics, customStyle) {
        qwertyBodyMetrics.previewRowHeightsIntDp(customStyle)
    }
    val qwertyBottomWeights = remember(qwertyBodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = qwertyBodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }
    StudioBrushKeyboardHost(qwertyUnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKey(id, paint) }) {
    Column(
        modifier = Modifier.registerUnifiedKeyOverlayHost(qwertyUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                slotConfigs = inputSettings.numberRowSlotConfigs,
                selectedIndex = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIndex else null,
                shortcutActionShowIcons = inputSettings.shortcutActionShowIcons,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { idx, styleId, label ->
                    paintOrSelect(styleId) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIndex = idx
                        selectedNumRowId = styleId
                        selectedNumRowLabel = label
                    }
                },
            )
        }

        val rows = QwertySwipeSymbols.rows.map { r -> r.map(Char::toString) }
        val defaultKeyBg = studioPreviewKeyBg(customStyle, isDark, special = false, styleKeyId = null, fallback = MaterialTheme.colorScheme.surfaceVariant)
        val defaultKeyText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurfaceVariant)
        val defaultSpecialBg = studioPreviewKeyBg(customStyle, isDark, special = true, styleKeyId = null, fallback = MaterialTheme.colorScheme.surfaceContainerHighest)

        rows.forEachIndexed { rowIdx, row ->
            val rowH = qwertyRowHeights.getOrElse(rowIdx) { 50 }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rowIdx == 1) {
                    Row2GapEdgeChip(
                        mode = customStyle.effectiveRow2LeftGapMode(),
                        isLeft = true,
                        edgeKeyLabel = "A",
                        selected = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                        weight = 0.5f,
                        heightDp = rowH,
                    ) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                        statusMsg = ""
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⇧",
                        weight = 1.5f * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelect("shift") { selectedLetter = null; selectedFn = KeyFunctionTarget.SHIFT.name } }
                }
                row.forEach { key ->
                    val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                    val (boundUpAct, boundDownAct) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
                    val boundUpIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundUpAct) else null
                    val boundDownIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundDownAct) else null
                    val isSel = selectedLetter == key && activeFn == null
                    val keyRadius = customStyle.resolveCornerRadius(key, 8.dp)
                    val customSkin = customStyle.resolveSkinColors(key, isDark, defaultKeyBg, defaultKeyText)
                    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
                    val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
                    val capBg = when {
                        customSkin != null -> customSkin.first
                        isSel -> MaterialTheme.colorScheme.secondaryContainer
                        else -> defaultKeyBg
                    }
                    val capText = customSkin?.second ?: defaultKeyText
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerPreviewColor = studioSubColor ?: capText
                    val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                    val isPaintedKey = isBrushPaintedKey(key)
                    Box(
                        modifier = Modifier
                            .weight(1f * customStyle.widthScaleFor(key))
                            .height(rowH.dp)
                            .padding(extraInset)
                            .registerBrushKey(key),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowH.dp)
                                .clickable {
                                    paintOrSelect(key) { selectedLetter = key; selectedFn = null; statusMsg = "" }
                                },
                            shape = com.kingzcheung.xime.ui.theme.keyCapShape(keyRadius),
                            color = capBg,
                            border = when {
                                isPaintedKey -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                else -> null
                            },
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .drawKeyCapSkinImage(
                                        unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, qwertyUnifiedImg),
                                        unifiedOverlayAlpha = qwertyUnifiedAlpha,
                                        singleKeyImage = keyImg,
                                        singleKeyAlpha = keyImgAlpha,
                                        singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultKeyBg),
                                        unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                        singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                                    )
                            ) {
                                StudioPreviewLetterKeyContent(
                                    label = key.uppercase(),
                                    labelColor = capText,
                                    customStyle = customStyle,
                                    showUp = customStyle.resolveUpCornerVisible(key, hintsUp),
                                    upText = boundUp ?: values["up.$key"].orEmpty(),
                                    upIcon = boundUpIcon,
                                    upTint = if (boundUp != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                    upUnderline = boundUp == null && "up.$key" in follows,
                                    showDown = customStyle.resolveDownCornerVisible(key, hintsDown),
                                    downText = boundDown ?: values["down.$key"].orEmpty(),
                                    downIcon = boundDownIcon,
                                    downTint = if (boundDown != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                    downUnderline = boundDown == null && "down.$key" in follows,
                                )
                            }
                        }
                    }
                }
                if (rowIdx == 1) {
                    Row2GapEdgeChip(
                        mode = customStyle.effectiveRow2RightGapMode(),
                        isLeft = false,
                        edgeKeyLabel = "L",
                        selected = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP,
                        weight = 0.5f,
                        heightDp = rowH,
                    ) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                        statusMsg = ""
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⌫",
                        weight = 1.5f * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelect("delete") { selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name } }
                }
            }
        }

        StudioPreviewBottomRow(
            bottom = qwertyBottomWeights,
            rowHeightDp = qwertyRowHeights[3],
            spacingDp = 3,
            activeFn = activeFn,
            customStyle = customStyle,
            inputSettings = inputSettings,
            isDark = isDark,
            english = english,
            bottomPunctOverrides = bottomPunctOverrides,
            showUpHints = hintsUp,
            showDownHints = hintsDown,
            onSelectFn = { keyId, target ->
                paintOrSelect(keyId) { selectedLetter = null; selectedFn = target.name }
            },
        )
    }
    }
    StudioHiddenBottomKeysBar(
        bottom = qwertyBottomWeights,
        activeFn = activeFn,
        customStyle = customStyle,
        english = english,
        bottomPunctOverrides = bottomPunctOverrides,
        onSelectFn = { keyId, target ->
            paintOrSelect(keyId) { selectedLetter = null; selectedFn = target.name }
        },
    )

    // 下方原位属性卡片（点哪里显示哪里）
    val activeStyleKeyId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.NUMBER_ROW -> selectedNumRowId
        else -> if (activeFn == null) selectedLetter else null
    }
    val activeFnTitle = if (activeFn == KeyFunctionTarget.NUMBER_ROW) "数字行「$selectedNumRowLabel」" else activeFn?.title.orEmpty()

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitle,
            scope = "功能键行为与单键外观",
            headerActions = if (activeFn == KeyFunctionTarget.NUMBER_ROW) ({
                NumberRowHeaderActions(
                    context = context,
                    slotIndex = selectedNumRowIndex,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndex = newIdx
                        selectedNumRowId = newStyleId
                        selectedNumRowLabel = newLabel
                    },
                )
            }) else null,
        ) {
            if (activeStyleKeyId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                    SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                    SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(
                    context = context,
                    keyId = activeStyleKeyId,
                    label = activeFnTitle,
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    englishMode = english,
                    hideFunctionKeyHints = inputSettings.hideFunctionKeyHints,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (activeStyleKeyId != null && keySubTab == 3) {
                PerKeySoundPanel(context, activeStyleKeyId, activeFnTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.NUMBER_ROW -> NumberRowSingleKeyPanel(
                    context = context,
                    slotIndex = selectedNumRowIndex,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndex = newIdx
                        selectedNumRowId = newStyleId
                        selectedNumRowLabel = newLabel
                    },
                )
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(context, isLeft = true, customStyle = customStyle)
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(context, isLeft = false, customStyle = customStyle)
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    HideKeySwitchRow(
                        context = context,
                        keyId = if (isComma) "comma" else "period",
                        label = if (isComma) "底排逗号" else "底排句号",
                        customStyle = customStyle,
                    )
                    BottomPunctuationKeyEditorPanel(
                        context = context,
                        isComma = isComma,
                        defaultScope = bottomPunctScope,
                        inputSettings = inputSettings,
                        onOverridesSaved = { savedScope, values ->
                            if (savedScope == bottomPunctScope) bottomPunctOverrides = values
                        },
                    )
                }
                else -> Unit
            }
        }
    } else if (selectedLetter != null) {
        val key = selectedLetter!!
        val upKey = "up.$key"
        val downKey = "down.$key"
        var upText by remember(key, english, variant, values) { mutableStateOf(values[upKey].orEmpty()) }
        var downText by remember(key, english, variant, values) { mutableStateOf(values[downKey].orEmpty()) }
        val upFollow = upKey in follows
        val downFollow = downKey in follows

        val rightNeighbor = key.singleOrNull()?.let { ch ->
            QwertySwipeSymbols.rows.firstOrNull { ch in it }?.let { r ->
                val idx = r.indexOf(ch)
                if (idx >= 0 && idx + 1 < r.length) r[idx + 1].toString() else null
            }
        }

        StudioPanelCard(
            title = "按键「${key.uppercase()}」",
            scope = "${if (english) "英文" else "中文"} 26 键 - $cornerStateLabel",
        ) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            if (keySubTab == 1) {
                PerKeyGeometryPanel(context, key, "按键「${key.uppercase()}」", customStyle)
            } else if (keySubTab == 2) {
                PerKeySkinPanel(context, key, "按键「${key.uppercase()}」", customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (keySubTab == 3) {
                PerKeySoundPanel(context, key, "按键「${key.uppercase()}」", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else {
                val keyHintsUp = customStyle.resolveUpCornerVisible(key, hintsUp)
                val keyHintsDown = customStyle.resolveDownCornerVisible(key, hintsDown)
                PerKeyCornerVisibilitySection(
                    context = context,
                    keyId = key,
                    customStyle = customStyle,
                    globalUp = hintsUp,
                    globalDown = hintsDown,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                var showHiddenCorners by rememberSaveable { mutableStateOf(false) }
                val hasHiddenCorner = !keyHintsUp || !keyHintsDown
                // 开了「隐藏角标时同步关闭对应滑动触发」时，隐藏的那一侧滑动已经停用，不给编辑（写了也滑不出来）。
                val canEditHidden = hasHiddenCorner && !inputSettings.hideCornerDisablesSwipe
                val showUpEditor = keyHintsUp || (canEditHidden && showHiddenCorners)
                val showDownEditor = keyHintsDown || (canEditHidden && showHiddenCorners)

                if (showUpEditor || showDownEditor) {
                    key("qwerty-corner-$key-$english-$variant") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showUpEditor) {
                                OutlinedTextField(
                                    value = upText,
                                    onValueChange = { upText = it },
                                    label = {
                                        Text(
                                            if (keyHintsUp) "上方角标" else "上方角标（已隐藏，可盲滑）",
                                            fontSize = if (keyHintsUp) androidx.compose.ui.unit.TextUnit.Unspecified else 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (showDownEditor) {
                                OutlinedTextField(
                                    value = downText,
                                    onValueChange = { downText = it },
                                    label = {
                                        Text(
                                            if (keyHintsDown) "下方角标" else "下方角标（已隐藏，可盲滑）",
                                            fontSize = if (keyHintsDown) androidx.compose.ui.unit.TextUnit.Unspecified else 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (showUpEditor xor showDownEditor) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (!english) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showUpEditor) {
                                SettingsChoiceChip(
                                    selected = upFollow,
                                    onClick = { persistLetter(values, swipes, followOverrides + (upKey to !upFollow), "已切换全半角跟随") },
                                    label = { Text("上方跟随全半角") },
                                )
                            }
                            if (showDownEditor) {
                                SettingsChoiceChip(
                                    selected = downFollow,
                                    onClick = { persistLetter(values, swipes, followOverrides + (downKey to !downFollow), "已切换全半角跟随") },
                                    label = { Text("下方跟随全半角") },
                                )
                            }
                        }
                    }
                }
                if (canEditHidden) {
                    TextButton(
                        onClick = { showHiddenCorners = !showHiddenCorners },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Text(
                            if (showHiddenCorners) "收起已隐藏角标" else "编辑已隐藏的角标（仍可盲滑输入）",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showUpEditor || showDownEditor) {
                        Button(onClick = {
                            persistLetter(values + (upKey to upText) + (downKey to downText), notice = "已保存 ${key.uppercase()} 键")
                        }) { Text("保存此键") }
                    }
                    if (rightNeighbor != null) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                val pairName = "${key.uppercase()}${rightNeighbor.uppercase()}"
                                val created = CustomKeyboardLayout.fresh()
                                    .copy(name = "26键合键($pairName)")
                                    .merge(key)
                                runCatching {
                                    withContext(Dispatchers.IO) { CustomKeyboardLayouts.save(context, created) }
                                }.onSuccess {
                                    statusMsg = "已派生个人合键布局并合并「$pairName」，前往「自定义布局」可继续合并"
                                    onOpenCustomLayout()
                                }.onFailure { statusMsg = "合并失败：${it.message}" }
                            }
                        }) { Text("与右侧 ${rightNeighbor.uppercase()} 合并") }
                    }
                }
                if (statusMsg.isNotBlank()) {
                    Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                QwertyLetterSwipeActionSection(
                    letter = key,
                    swipes = swipes,
                    reverseSwipe = reverseSwipe,
                    onUpdateSwipe = { slot, actionId ->
                        val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                        persistLetter(values, nextSwipes, followOverrides, notice = "已更新 ${key.uppercase()} 键滑动动作")
                    },
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("中英文 26 键角标同步", style = MaterialTheme.typography.labelLarge)
        StudioSwitchRow(
            title = "英文跟随中文角标（自动转半角）",
            subtitle = "开启后英文 26 键实时复用中文角标并自动转为半角符号，无需两边分别维护",
            checked = englishFollowZh,
        ) { enabled ->
            englishFollowZh = enabled
            scope.launch {
                runCatching {
                    persistMutex.withLock {
                        withContext(Dispatchers.IO) { QwertySwipeSymbols.setEnglishFollowChinese(context, enabled) }
                    }
                }.onSuccess {
                    syncRev++
                    statusMsg = if (enabled) "已开启：英文 26 键实时跟随中文角标（自动转半角）" else "已关闭实时跟随，英文 26 键独立维护"
                }.onFailure { err ->
                    englishFollowZh = !enabled
                    statusMsg = "保存失败：${err.message}"
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("一键同步中文角标到英文", bleed = 4.dp, bleedVertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { showSyncDialog = true }) {
                Text("一键同步中文角标到英文")
            }
        }
        ShortcutActionShowIconsSwitchRow(context, inputSettings, includeSearchAnchor = true)
    }

    if (showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("同步中文角标到英文") },
            text = {
                Text("会将中文 26 键当前角标方案的 52 个上下角标与滑动动作复制到英文 26 键，并覆盖英文 26 键现有的角标与滑动动作（只影响当前角标方案）；中文底排标点有自定义时一并同步。请选择同步方式：")
            },
            confirmButton = {
                Button(onClick = {
                    val targetVariant = variant
                    showSyncDialog = false
                    scope.launch {
                        runCatching {
                            persistMutex.withLock {
                                withContext(Dispatchers.IO) {
                                    QwertySwipeSymbols.syncChineseToEnglish(context, targetVariant, convertToHalfWidth = true)
                                }
                            }
                        }.onSuccess {
                            syncRev++
                            statusMsg = "已将中文角标同步到英文（自动转半角）"
                        }.onFailure { statusMsg = "同步失败：${it.message}" }
                    }
                }) { Text("自动转半角（推荐）") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val targetVariant = variant
                        showSyncDialog = false
                        scope.launch {
                            runCatching {
                                persistMutex.withLock {
                                    withContext(Dispatchers.IO) {
                                        QwertySwipeSymbols.syncChineseToEnglish(context, targetVariant, convertToHalfWidth = false)
                                    }
                                }
                            }.onSuccess {
                                syncRev++
                                statusMsg = "已将中文角标原样同步到英文"
                            }.onFailure { statusMsg = "同步失败：${it.message}" }
                        }
                    }) { Text("原样复制") }
                    TextButton(onClick = { showSyncDialog = false }) { Text("取消") }
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QwertyLetterSwipeActionSection(
    letter: String,
    swipes: Map<String, String>,
    reverseSwipe: Boolean,
    onUpdateSwipe: (slot: String, actionId: String) -> Unit,
    allowedDirections: List<String> = listOf("up", "down", "left", "right"),
    context: Context = LocalContext.current,
    inputSettings: KeyboardInputPreferences = rememberKeyboardInputPreferences(),
    enableCtrlTrigger: Boolean = true,
) {
    val upperDir = LetterSwipeBindings.upperDirection(reverseSwipe)
    val lowerDir = LetterSwipeBindings.lowerDirection(reverseSwipe)
    val ctrlKeyId = letter.takeIf { enableCtrlTrigger && it.length == 1 && it[0].lowercaseChar() in 'a'..'z' }?.lowercase()
    val triggerModes = if (ctrlKeyId != null) allowedDirections + "ctrl" else allowedDirections
    val defaultDir = if (upperDir in allowedDirections) upperDir else allowedDirections.first()
    var selectedDir by rememberSaveable(triggerModes) { mutableStateOf(defaultDir) }
    if (selectedDir !in triggerModes) selectedDir = defaultDir
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if (ctrlKeyId != null && ("Ctrl 触发绑定" in keys || "按键快捷动作（Ctrl 触发）" in keys)) {
            selectedDir = "ctrl"
        }
    }

    val isCtrlMode = selectedDir == "ctrl" && ctrlKeyId != null
    val slot = "$letter.$selectedDir"
    val swipeBinding = swipes[slot].orEmpty()
    val ctrlExplicit = if (ctrlKeyId != null) inputSettings.ctrlBindings[ctrlKeyId].orEmpty() else ""

    val isCustomText = swipeBinding.startsWith("text:")
    var wantCustomText by remember(letter, selectedDir) { mutableStateOf(isCustomText) }
    var customTextDraft by remember(letter, selectedDir, swipeBinding) {
        mutableStateOf(if (isCustomText) swipeBinding.removePrefix("text:") else "")
    }
    val showCustomText = isCustomText || wantCustomText

    val boundSummary = buildList {
        allowedDirections.forEach { dir ->
            val b = swipes["$letter.$dir"] ?: return@forEach
            val dirName = LetterSwipeBindings.directions[dir] ?: dir
            val label = LetterSwipeBindings.actions[b] ?: "文字「${b.removePrefix("text:")}」"
            add("$dirName $label")
        }
        if (ctrlKeyId != null && ctrlExplicit.isNotEmpty() && ctrlExplicit != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE) {
            add("Ctrl ${com.kingzcheung.xime.keyboard.CtrlShortcuts.bindingLabel(ctrlExplicit)}")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("按键快捷动作", style = MaterialTheme.typography.labelLarge)
        Text(
            if (ctrlKeyId != null) {
                "为「${letter.uppercase()}」键配置各方向滑动动作及按住 Ctrl 时的触发功能；未设滑动动作时，上下滑默认输入角标，左右滑默认无动作。"
            } else {
                "为「${letter.uppercase()}」键上下滑绑定编辑动作或常用短语（左右滑保留给选字母）；未绑定时上下滑默认输入角标。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (boundSummary.isNotEmpty()) {
            Text(
                "已自定义：${boundSummary.joinToString(" / ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            allowedDirections.forEach { dir ->
                val dirTitle = LetterSwipeBindings.directions.getValue(dir)
                val hasCustom = !swipes["$letter.$dir"].isNullOrEmpty()
                val selected = selectedDir == dir
                Surface(
                    onClick = { selectedDir = dir },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (selected) 1.2.dp else 0.8.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (hasCustom) "$dirTitle*" else dirTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (ctrlKeyId != null) {
                val ctrlEffective = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                    ctrlKeyId,
                    inputSettings.ctrlBindings,
                    inputSettings.t9CtrlShortcuts,
                )
                val hasActiveCustomCtrl = ctrlExplicit.isNotEmpty() &&
                    ctrlEffective != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
                val selected = selectedDir == "ctrl"
                Surface(
                    onClick = { selectedDir = "ctrl" },
                    modifier = Modifier.weight(1.25f),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (selected) 1.2.dp else 0.8.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (hasActiveCustomCtrl) "Ctrl触发*" else "Ctrl触发",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (isCtrlMode && ctrlKeyId != null) {
            KeyCtrlActionPicker(
                keyId = ctrlKeyId,
                keyTitle = "「${letter.uppercase()}」键",
                inputSettings = inputSettings,
                context = context,
                showHeader = false,
            )
        } else {
            val isCornerDir = selectedDir == upperDir || selectedDir == lowerDir
            val dirHint = when (selectedDir) {
                upperDir -> "当前触发：${LetterSwipeBindings.directions.getValue(selectedDir)}（对应上方角标方向）"
                lowerDir -> "当前触发：${LetterSwipeBindings.directions.getValue(selectedDir)}（对应下方角标方向）"
                else -> "当前触发：${LetterSwipeBindings.directions.getValue(selectedDir)}（默认无动作）"
            }
            Text(dirHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SettingsChoiceChip(
                    selected = swipeBinding.isEmpty() && !wantCustomText,
                    onClick = {
                        wantCustomText = false
                        onUpdateSwipe(slot, "")
                    },
                    label = { Text(if (isCornerDir) "默认（输入角标）" else "无动作") },
                )
                LetterSwipeBindings.actions.forEach { (id, title) ->
                    SettingsChoiceChip(
                        selected = swipeBinding == id && !wantCustomText,
                        onClick = {
                            wantCustomText = false
                            onUpdateSwipe(slot, id)
                        },
                        label = { Text(title) },
                    )
                }
                SettingsChoiceChip(
                    selected = showCustomText,
                    onClick = { wantCustomText = true },
                    label = { Text("输入自定义文字") },
                )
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
                                "滑动直接输入的文字",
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
                        onClick = { onUpdateSwipe(slot, "text:$customTextDraft") },
                    ) { Text("保存文字") }
                }
            }
        }
    }
}

/**
 * 设置搜索跳到九键「单键音效」时要选中的目标：(功能分组, 单键 keyId)。
 * 停在左栏符号（没有单键音效）时切到九键数字键；keyId 用裸数字，与 T9KeyboardLayout 按下时传给 onKeyPressDown 的键一致。
 */
internal fun t9SoundSearchTarget(selectedFn: String, selectedT9StyleId: String?, selectedT9Digit: String): Pair<String, String?> =
    if (selectedT9StyleId == null && selectedFn == KeyFunctionTarget.SIDE_T9.name) {
        KeyFunctionTarget.T9_GRID.name to selectedT9Digit
    } else {
        selectedFn to selectedT9StyleId
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun T9StudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val t9CustomStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_T9)
    var selectedFn by rememberSaveable { mutableStateOf(KeyFunctionTarget.SIDE_T9.name) }
    var selectedT9Digit by rememberSaveable { mutableStateOf("2") }
    var selectedT9StyleId by rememberSaveable { mutableStateOf<String?>(null) }
    var t9SubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "隐藏「!@# 符号」键" in keys -> {
                selectedFn = KeyFunctionTarget.SYMBOL.name; selectedT9StyleId = "symbol"; t9SubTab = 0
            }
            "隐藏「123 数字」键" in keys -> {
                selectedFn = KeyFunctionTarget.NUMBER.name; selectedT9StyleId = "number"; t9SubTab = 0
            }
            "隐藏「语言键」" in keys -> {
                selectedFn = KeyFunctionTarget.LANGUAGE.name; selectedT9StyleId = "language"; t9SubTab = 0
            }
            "单键音效" in keys -> {
                val target = t9SoundSearchTarget(selectedFn, selectedT9StyleId, selectedT9Digit)
                selectedFn = target.first
                selectedT9StyleId = target.second
                t9SubTab = 3
            }
            "拖到候选选词的距离" in keys || "滑动触发距离" in keys -> {
                selectedFn = KeyFunctionTarget.T9_GRID.name
                selectedT9StyleId = null
                t9SubTab = 0
            }
            "快捷功能显示为图标" in keys -> {
                selectedFn = KeyFunctionTarget.T9_GRID.name
                selectedT9StyleId = "2"
                selectedT9Digit = "2"
                t9SubTab = 0
            }
        }
    }
    var t9Swipes by remember(tick) { mutableStateOf(LetterSwipeBindings.loadT9(context)) }
    val active = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn } ?: KeyFunctionTarget.SIDE_T9

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyT9(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, t9CustomStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectT9(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyT9(targetStyleId, null) else onSelect()
    }

    val t9FlickEffective = KeySlide.KEY_LETTERS in inputSettings.keySlides[SlideKeyboard.T9]
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.t9MergeZeroIntoEnter,
            onClick = { updateInputPreferences(context) { p -> p.copy(layout = p.layout.copy(t9MergeZeroIntoEnter = !p.t9MergeZeroIntoEnter)) } },
            label = { Text("去 0 键加高回车") },
            modifier = Modifier.settingsSearchAnchor("去掉 0 键，回车加高", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = t9FlickEffective,
            onClick = {
                updateInputPreferences(context) { p ->
                    p.toggleKeySlide(SlideKeyboard.T9, KeySlide.KEY_LETTERS, !t9FlickEffective)
                }
            },
            label = { Text("九键拂动选字母") },
            modifier = Modifier.settingsSearchAnchor("拂动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        if (t9FlickEffective) {
            SettingsChoiceChip(
                selected = inputSettings.flickDirectionDisc,
                onClick = { updateInputPreferences(context) { p -> p.copy(gesture = p.gesture.copy(flickDirectionDisc = !p.flickDirectionDisc)) } },
                label = { Text("拂动方向圆盘") },
                modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
            )
        }
        SettingsChoiceChip(
            selected = inputSettings.t9GlideTyping,
            onClick = {
                updateInputPreferences(context) { p ->
                    p.toggleKeySlide(SlideKeyboard.T9, KeySlide.GLIDE, !inputSettings.t9GlideTyping)
                }
            },
            label = { Text("九键滑行") },
        )
    }

    Text(
        "点左栏改侧栏符号，点中间 1-9 或任意功能键可编辑滑动动作、尺寸圆角与单键皮肤（支持格式刷复制）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    // 九键交互示意图（与真实 T9KeyboardLayout 共用 NineGridFrame 权重与合并回车骨架）
    val t9UnifiedHost = remember { UnifiedKeyOverlayHost() }
    val t9UnifiedImg = rememberUnifiedKeyOverlayImage(t9CustomStyle, isDark)
    val t9UnifiedAlpha = t9CustomStyle.resolveUnifiedKeyOverlayAlpha()
    val t9Plan = remember(inputSettings.t9MergeZeroIntoEnter, t9CustomStyle) {
        resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = inputSettings.t9MergeZeroIntoEnter,
            symbolHidden = t9CustomStyle.isKeyHidden("symbol"),
            enterLabel = "↵",
        )
    }
    val t9RowH = 54
    val t9Gap = 4
    StudioBrushKeyboardHost(t9UnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKeyT9(id, paint) }) {
    Row(
        Modifier
            .fillMaxWidth()
            .registerUnifiedKeyOverlayHost(t9UnifiedHost)
            .settingsSearchAnchor("九键滑动动作", bleed = 4.dp, bleedVertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(t9Gap.dp),
    ) {
        // 第 1 列：左侧符号栏 + 底排 !@#（与真键盘 NineGridFrame.SIDE 一致：隐藏符号键时侧栏占满 4 排）
        Column(Modifier.weight(t9Plan.sideWeight), verticalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
            val sideSel = active == KeyFunctionTarget.SIDE_T9
            StudioSideBarPreview(
                symbols = SideSymbolTarget.T9.resolve(inputSettings.symbolsFor(SideSymbolTarget.T9)).take(if (t9Plan.showSymbolKey) 4 else 5),
                selected = sideSel,
                heightDp = t9Plan.heightForSpan(t9RowH, t9Gap, t9Plan.sidePanelRowSpan),
                customStyle = t9CustomStyle,
                styleKeyId = "side_t9",
                isDark = isDark,
                modifier = Modifier.fillMaxWidth(),
            ) { paintOrSelectT9("side_t9") { selectedFn = KeyFunctionTarget.SIDE_T9.name; selectedT9StyleId = null } }
            if (t9Plan.showSymbolKey) {
                StudioBoxKeyCap(
                    label = t9CustomStyle.resolvedSymbolLabel(),
                    selected = active == KeyFunctionTarget.SYMBOL,
                    special = true,
                    heightDp = t9RowH,
                    customStyle = t9CustomStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                ) {
                    paintOrSelectT9("symbol") { selectedFn = KeyFunctionTarget.SYMBOL.name; selectedT9StyleId = "symbol" }
                }
            }
        }

        // 第 2 列：中间 3x3 数字键 + 底排 123 / 语言 / 空格（与真键盘 NineGridFrame.MAIN 一致）
        Column(Modifier.weight(t9Plan.mainWeight), verticalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
            listOf(
                listOf("1" to "1 分词", "2" to "2 ABC", "3" to "3 DEF"),
                listOf("4" to "4 GHI", "5" to "5 JKL", "6" to "6 MNO"),
                listOf("7" to "7 PQRS", "8" to "8 TUV", "9" to "9 WXYZ"),
            ).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
                    row.forEach { (digit, label) ->
                        val gridSel = active == KeyFunctionTarget.T9_GRID && selectedT9StyleId == digit
                        val boundActionId = t9Swipes["$digit.lower"]
                        val boundAction = boundActionId?.let { LetterSwipeBindings.actions[it] }
                        val boundActionIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundActionId) else null
                        val defBg = studioPreviewKeyBg(
                            t9CustomStyle, isDark, special = false, styleKeyId = digit,
                            fallback = if (gridSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        val defText = studioPreviewKeyText(t9CustomStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
                        val customSkin = t9CustomStyle.resolveSkinColors(digit, isDark, defBg, defText)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(t9CustomStyle.resolveKeyImageFile(digit, isDark), studioKeyImageBucket(digit))
                        val keyImgAlpha = t9CustomStyle.resolveKeyImageAlpha(digit, isDark)
                        val radius = t9CustomStyle.resolveCornerRadius(digit, 8.dp)
                        val extraInset = (t9CustomStyle.geometryFor(digit)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        val isPaintedT9 = isBrushPaintedKey(digit)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(t9RowH.dp)
                                .padding(extraInset)
                                .registerBrushKey(digit),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable {
                                        paintOrSelectT9(digit) {
                                            selectedT9Digit = digit
                                            selectedT9StyleId = digit
                                            selectedFn = KeyFunctionTarget.T9_GRID.name
                                        }
                                    },
                                shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
                                color = customSkin?.first ?: defBg,
                                border = when {
                                    isPaintedT9 -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                    gridSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else -> null
                                },
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .drawKeyCapSkinImage(
                                            unifiedOverlayImage = t9CustomStyle.previewUnifiedOverlayForKey(isDark, digit, t9UnifiedImg),
                                            unifiedOverlayAlpha = t9UnifiedAlpha,
                                            singleKeyImage = keyImg,
                                            singleKeyAlpha = keyImgAlpha,
                                            singleKeyBgOverlay = t9CustomStyle.resolveUnifiedLayeredSingleKeyBg(digit, isDark, defBg),
                                            unifiedOverlayCrop = t9CustomStyle.resolveUnifiedKeyOverlayCrop(isDark, digit),
                                            singleKeyCrop = t9CustomStyle.resolveKeyImageCrop(digit, isDark),
                                        )
                                ) {
                                    val t9SubColor = t9CustomStyle.paletteFor(isDark).keySubTextArgb?.let {
                                        val c = Color(it)
                                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = customSkin?.second ?: defText,
                                            maxLines = 1,
                                        )
                                        if (boundAction != null && t9CustomStyle.resolveDownCornerVisible(digit, inputSettings.swipeDownHints)) {
                                            if (boundActionIcon != null) {
                                                Icon(
                                                    imageVector = boundActionIcon,
                                                    contentDescription = boundAction,
                                                    tint = t9SubColor ?: MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            } else {
                                                Text(
                                                    boundAction,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = t9SubColor ?: MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val t9NumberHidden = t9CustomStyle.isKeyHidden("number")
            val t9LangHidden = t9CustomStyle.isKeyHidden("language")
            val t9SpaceWeight = (t9Plan.bottomSpaceWeight +
                (if (t9NumberHidden) t9Plan.bottomModeWeight else 0f) +
                (if (t9LangHidden) t9Plan.bottomLanguageWeight else 0f)) * t9CustomStyle.widthScaleFor("space")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
                if (!t9NumberHidden) {
                    StudioKeyCap(
                        t9CustomStyle.resolvedNumberLabel(),
                        t9Plan.bottomModeWeight * t9CustomStyle.widthScaleFor("number"),
                        active == KeyFunctionTarget.NUMBER,
                        special = true,
                        heightDp = t9RowH,
                        customStyle = t9CustomStyle,
                        styleKeyId = "number",
                        isDark = isDark,
                    ) {
                        paintOrSelectT9("number") { selectedFn = KeyFunctionTarget.NUMBER.name; selectedT9StyleId = "number" }
                    }
                }
                StudioKeyCap(
                    t9CustomStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                    t9SpaceWeight,
                    active == KeyFunctionTarget.SPACE,
                    special = false,
                    heightDp = t9RowH,
                    customStyle = t9CustomStyle,
                    styleKeyId = "space",
                    isDark = isDark,
                ) {
                    paintOrSelectT9("space") { selectedFn = KeyFunctionTarget.SPACE.name; selectedT9StyleId = "space" }
                }
                if (!t9LangHidden) {
                    StudioKeyCap(
                        "🌐",
                        t9Plan.bottomLanguageWeight * t9CustomStyle.widthScaleFor("language"),
                        active == KeyFunctionTarget.LANGUAGE,
                        special = true,
                        heightDp = t9RowH,
                        customStyle = t9CustomStyle,
                        styleKeyId = "language",
                        isDark = isDark,
                    ) {
                        paintOrSelectT9("language") { selectedFn = KeyFunctionTarget.LANGUAGE.name; selectedT9StyleId = "language" }
                    }
                }
            }
        }

        // 第 3 列：右侧功能列（合并 0 时单一双高回车，不再在底排重复绘制回车）
        Column(Modifier.weight(t9Plan.actionWeight), verticalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
            t9Plan.rightSlots.forEach { slot ->
                val isSelected = when (slot.keyId) {
                    "delete" -> active == KeyFunctionTarget.DELETE
                    "enter" -> active == KeyFunctionTarget.ENTER && selectedT9StyleId == "enter"
                    else -> active == KeyFunctionTarget.T9_GRID && selectedT9StyleId == slot.keyId
                }
                StudioBoxKeyCap(
                    label = slot.label,
                    selected = isSelected,
                    special = slot.special,
                    heightDp = t9Plan.heightForSpan(t9RowH, t9Gap, slot.rowSpan),
                    customStyle = t9CustomStyle,
                    styleKeyId = slot.keyId,
                    isDark = isDark,
                ) {
                    paintOrSelectT9(slot.keyId) {
                        selectedT9StyleId = slot.keyId
                        selectedFn = when (slot.keyId) {
                            "delete" -> KeyFunctionTarget.DELETE.name
                            "enter" -> KeyFunctionTarget.ENTER.name
                            else -> KeyFunctionTarget.T9_GRID.name
                        }
                    }
                }
            }
        }
    }
    }

    val t9HiddenKeys = listOf(
        "symbol" to t9CustomStyle.resolvedSymbolLabel(),
        "number" to t9CustomStyle.resolvedNumberLabel(),
        "language" to "语言",
    )
        .filter { (id, _) -> t9CustomStyle.isKeyHidden(id) }
    if (t9HiddenKeys.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已隐藏键：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            t9HiddenKeys.forEach { (id, label) ->
                val targetFn = when (id) {
                    "symbol" -> KeyFunctionTarget.SYMBOL
                    "number" -> KeyFunctionTarget.NUMBER
                    else -> KeyFunctionTarget.LANGUAGE
                }
                SettingsChoiceChip(
                    selected = active == targetFn,
                    onClick = { paintOrSelectT9(id) { selectedFn = targetFn.name; selectedT9StyleId = id } },
                    label = { Text(label) },
                )
            }
        }
    }

    val activeStyleId: String? = selectedT9StyleId ?: when (active) {
        KeyFunctionTarget.SIDE_T9 -> "side_t9"
        KeyFunctionTarget.T9_GRID -> selectedT9Digit
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.LANGUAGE -> "language"
        else -> null
    }
    val isT9SideRail = active == KeyFunctionTarget.SIDE_T9
    val activeStyleLabel = when (activeStyleId) {
        "side_t9" -> "九键左侧符号栏"
        "reset" -> "重输键"
        "0" -> "0 / 下一项键"
        in LetterSwipeBindings.t9Digits -> "数字键「$activeStyleId」"
        else -> active.title
    }

    StudioPanelCard(title = activeStyleLabel, scope = if (isT9SideRail) "左侧符号栏内容与皮肤" else "9 键形态与单键外观") {
        if (activeStyleId != null) {
            ScrollableRowWithHint {
                SettingsChoiceChip(
                    selected = t9SubTab == 0 || (isT9SideRail && t9SubTab == 1),
                    onClick = { t9SubTab = 0 },
                    label = { Text("按键功能") },
                )
                if (!isT9SideRail) {
                    SettingsChoiceChip(selected = t9SubTab == 1, onClick = { t9SubTab = 1 }, label = { Text("尺寸圆角") })
                }
                SettingsChoiceChip(
                    selected = t9SubTab == 2,
                    onClick = { t9SubTab = 2 },
                    label = { Text(if (isT9SideRail) "侧栏皮肤" else "单键皮肤") },
                )
                if (!isT9SideRail) {
                    SettingsChoiceChip(selected = t9SubTab == 3, onClick = { t9SubTab = 3 }, label = { Text("单键音效") })
                }
            }
        }
        if (activeStyleId != null && !isT9SideRail && t9SubTab == 1) {
            val t9AllowWidth = activeStyleId !in LetterSwipeBindings.t9Digits &&
                activeStyleId !in setOf("delete", "reset", "0")
            PerKeyGeometryPanel(
                context = context,
                keyId = activeStyleId,
                label = activeStyleLabel,
                customStyle = t9CustomStyle,
                allowWidth = t9AllowWidth,
                widthDisabledHint = "九键主九宫格与右侧功能列为固定等宽结构，不支持单键宽窄调节；可继续调节内缩与圆角。",
            )
        } else if (activeStyleId != null && t9SubTab == 2) {
            PerKeySkinPanel(context, activeStyleId, activeStyleLabel, t9CustomStyle, isDark, skinBrush) {
                skinBrush = it
                if (it != null) soundBrush = null
            }
        } else if (activeStyleId != null && !isT9SideRail && t9SubTab == 3) {
            PerKeySoundPanel(context, activeStyleId, activeStyleLabel, soundBrush) {
                soundBrush = it
                if (it != null) skinBrush = null
            }
        } else when (active) {
            KeyFunctionTarget.SIDE_T9 -> SideSymbolEditor(SideSymbolTarget.T9)
            KeyFunctionTarget.T9_GRID -> {
                PerKeyCornerVisibilitySection(
                    context = context,
                    keyId = selectedT9Digit,
                    customStyle = t9CustomStyle,
                    globalUp = inputSettings.swipeUpHints,
                    globalDown = inputSettings.swipeDownHints,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val swipeDirName = LetterSwipeBindings.directions.getValue(
                    LetterSwipeBindings.lowerDirection(inputSettings.reverseSymbolSwipe)
                )
                val gestureTaken = inputSettings.t9FlickLetters || inputSettings.t9GlideTyping
                val slot = "$selectedT9Digit.lower"
                val currentAction = t9Swipes[slot].orEmpty()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("数字键「$selectedT9Digit」${swipeDirName}动作", style = MaterialTheme.typography.labelLarge)
                    if (t9Swipes.isNotEmpty()) {
                        TextButton(onClick = {
                            t9Swipes = emptyMap()
                            LetterSwipeBindings.saveT9(context, emptyMap())
                        }) { Text("清空全部") }
                    }
                }
                Text(
                    text = if (gestureTaken) {
                        "提示：当前已开启「九键拂动选字母」或「九键滑行」，${swipeDirName}手势可能被字母拂动或滑行优先占用。"
                    } else {
                        "在九键 1-9 上${swipeDirName}可触发选中的编辑功能；反方向滑动照常直接输入数字。点上方九键数字格可快速切换。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (mapOf("" to "不设") + LetterSwipeBindings.actions).forEach { (id, title) ->
                        SettingsChoiceChip(
                            selected = currentAction == id,
                            onClick = {
                                val next = if (id.isEmpty()) t9Swipes - slot else t9Swipes + (slot to id)
                                t9Swipes = next
                                LetterSwipeBindings.saveT9(context, next)
                            },
                            label = { Text(title) },
                        )
                    }
                }
                val summary = LetterSwipeBindings.t9Digits.mapNotNull { d ->
                    t9Swipes["$d.lower"]?.let { LetterSwipeBindings.actions[it] }?.let { "$d $it" }
                }
                if (summary.isNotEmpty()) {
                    Text(
                        text = "当前已绑定（${swipeDirName}）：${summary.joinToString(" / ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                KeyCtrlActionPicker(
                    keyId = "t9_$selectedT9Digit",
                    keyTitle = "九键数字「$selectedT9Digit」",
                    inputSettings = inputSettings,
                    context = context,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ShortcutActionShowIconsSwitchRow(context, inputSettings)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioSliderRow(
                    title = "「下一项」拖选候选距离",
                    valueLabel = "${inputSettings.candidateDragPercent.roundToInt()}%",
                    value = inputSettings.candidateDragPercent.coerceIn(20f, 80f),
                    valueRange = 20f..80f,
                    steps = 5,
                    searchAliases = listOf("拖到候选选词的距离"),
                ) { updateInputPreferences(context) { p -> p.copy(gesture = p.gesture.copy(candidateDragPercent = (it / 10f).roundToInt() * 10f)) } }
                if (inputSettings.t9FlickLetters) {
                    StudioSliderRow(
                        title = "滑动触发距离",
                        valueLabel = "${inputSettings.fourteenLetterSwipeDp.roundToInt()} dp",
                        value = inputSettings.fourteenLetterSwipeDp.coerceIn(12f, 72f),
                        valueRange = 12f..72f,
                        steps = 29,
                ) { updateInputPreferences(context) { p -> p.copy(fourteenLetterSwipeDp = (it / 2f).roundToInt() * 2f) } }
                }
                StudioSliderRow(
                    title = "长按符号触发时长",
                    valueLabel = "${"%.2f".format(inputSettings.symbolLongPressSeconds)} 秒",
                    value = inputSettings.symbolLongPressSeconds.coerceIn(0.1f, 1f),
                    valueRange = 0.1f..1f,
                    steps = 17,
                ) { updateInputPreferences(context) { p -> p.copy(symbolLongPressSeconds = (it * 20f).roundToInt() / 20f) } }
            }
            KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
            KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
            KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick, inputSettings)
            KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", t9CustomStyle)
            KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", t9CustomStyle)
            KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, t9CustomStyle)
            else -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FourteenStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
    var values by remember(tick) {
        val defaults = buildMap {
            FourteenKeySymbols.up.forEach { (k, v) -> put("up.$k", v) }
            FourteenKeySymbols.down.forEach { (k, v) -> put("down.$k", v) }
        }
        mutableStateOf(defaults + FourteenKeySymbols.load(context))
    }
    var swipes by remember(tick) {
        mutableStateOf(LetterSwipeBindings.load(context, english = false, scope = KeyCustomStyleConfig.SCOPE_FOURTEEN))
    }
    var selectedKey by rememberSaveable { mutableStateOf<String?>("qw") }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    var bottomPunctOverrides by remember(tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, QwertySwipeSymbols.BottomPunctuationScope.ZH))
    }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "第二排两侧留白" in keys -> {
                selectedKey = null
                selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                keySubTab = 0
            }
            "底排标点" in keys -> {
                selectedKey = null
                selectedFn = KeyFunctionTarget.COMMA.name
                keySubTab = 0
            }
            "单键音效" in keys -> {
                keySubTab = 3
            }
            "快捷功能显示为图标" in keys -> {
                selectedFn = null
                if (selectedKey == null) selectedKey = "qw"
                keySubTab = 0
            }
        }
    }
    var statusMsg by remember { mutableStateOf("") }
    val reverseSwipe = inputSettings.reverseSymbolSwipe
    val fourteenSwipeOn = KeySlide.KEY_LETTERS in inputSettings.keySlides[SlideKeyboard.MERGED]

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
            modifier = Modifier.settingsSearchAnchor("合并键均匀排布", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = fourteenSwipeOn,
            onClick = {
                updateInputPreferences(context) { p ->
                    p.toggleKeySlide(SlideKeyboard.MERGED, KeySlide.KEY_LETTERS, !fourteenSwipeOn)
                }
            },
            label = { Text("双字母左右滑") },
            modifier = Modifier.settingsSearchAnchor("左右滑动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        if (fourteenSwipeOn) {
            SettingsChoiceChip(
                selected = inputSettings.flickDirectionDisc,
                onClick = { updateInputPreferences(context) { p -> p.copy(gesture = p.gesture.copy(flickDirectionDisc = !p.flickDirectionDisc)) } },
                label = { Text("拂动方向圆盘") },
                modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
            )
        }
    }

    Text(
        "点任意合并键或功能键即可修改角标符号、隐藏按键、尺寸圆角与单键皮肤。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKey14(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelect14(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKey14(targetStyleId, null) else onSelect()
    }

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
    var selectedNumRowIndex14 by rememberSaveable { mutableIntStateOf(0) }
    var selectedNumRowId14 by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabel14 by rememberSaveable { mutableStateOf("1") }

    val k14UnifiedHost = remember { UnifiedKeyOverlayHost() }
    val k14UnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val k14UnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val k14BodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val k14RowHeights = remember(k14BodyMetrics, customStyle) {
        k14BodyMetrics.previewRowHeightsIntDp(customStyle)
    }
    val k14BottomWeights = remember(k14BodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = k14BodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }
    StudioBrushKeyboardHost(k14UnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKey14(id, paint) }) {
    Column(
        modifier = Modifier.registerUnifiedKeyOverlayHost(k14UnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                slotConfigs = inputSettings.numberRowSlotConfigs,
                selectedIndex = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIndex14 else null,
                shortcutActionShowIcons = inputSettings.shortcutActionShowIcons,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { idx, styleId, label ->
                    paintOrSelect14(styleId) {
                        selectedKey = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIndex14 = idx
                        selectedNumRowId14 = styleId
                        selectedNumRowLabel14 = label
                        statusMsg = ""
                    }
                },
            )
        }

        @Composable
        fun RowScope.K14PreviewKeyCap(key: String, keyWeight: Float, rowHeightDp: Int) {
            val isSel = activeFn == null && selectedKey == key
            val defaultBg = studioPreviewKeyBg(
                customStyle, isDark, special = false, styleKeyId = key,
                fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            )
            val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
            val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
            val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
            val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
            val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
            val radius = customStyle.resolveCornerRadius(key, 8.dp)
            val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
            val isPainted14 = isBrushPaintedKey(key)
            Box(
                modifier = Modifier
                    .weight(keyWeight.coerceAtLeast(0.45f))
                    .height(rowHeightDp.dp)
                    .padding(extraInset)
                    .registerBrushKey(key),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeightDp.dp)
                        .clickable { paintOrSelect14(key) { selectedFn = null; selectedKey = key; statusMsg = "" } },
                    shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
                    color = customSkin?.first ?: defaultBg,
                    border = when {
                        isPainted14 -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                        isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else -> null
                    },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(rowHeightDp.dp)
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, k14UnifiedImg),
                                unifiedOverlayAlpha = k14UnifiedAlpha,
                                singleKeyImage = keyImg,
                                singleKeyAlpha = keyImgAlpha,
                                singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultBg),
                                unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                            )
                    ) {
                        val studioSubColor14 = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                            val c = Color(it)
                            c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                        }
                        val cornerColor14 = studioSubColor14
                            ?: (customSkin?.second ?: defaultText).copy(alpha = 0.72f)
                        val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                        val (boundUpAct, boundDownAct) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
                        val boundUpIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundUpAct) else null
                        val boundDownIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundDownAct) else null
                        StudioPreviewLetterKeyContent(
                            label = key.uppercase(),
                            labelColor = customSkin?.second ?: defaultText,
                            mergedLetterColors = mergedLetterColors,
                            customStyle = customStyle,
                            showUp = customStyle.resolveUpCornerVisible(key, inputSettings.swipeUpHints),
                            upText = boundUp ?: values["up.$key"].orEmpty(),
                            upIcon = boundUpIcon,
                            upTint = if (boundUp != null) (studioSubColor14 ?: MaterialTheme.colorScheme.primary) else cornerColor14,
                            showDown = customStyle.resolveDownCornerVisible(key, inputSettings.swipeDownHints),
                            downText = boundDown ?: values["down.$key"].orEmpty(),
                            downIcon = boundDownIcon,
                            downTint = if (boundDown != null) (studioSubColor14 ?: MaterialTheme.colorScheme.primary) else cornerColor14,
                        )
                    }
                }
            }
        }

        // 与真机 KeyboardLayout + LetterKeyboardFrame 对齐：
        // 第 1 行 10 格铺满；第 2 行 9 字母左右各半格占位（可独立切换保留留白 / 延伸邻键 / 整排均分，默认保留 14 键 L 延伸规则）；
        // 第 3 行 Shift(1.5) + 字母区(7.0) + 删除(1.5)。
        FourteenKeySymbols.rows.forEachIndexed { rowIdx, row ->
            val rowH = k14RowHeights.getOrElse(rowIdx) { 50 }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (rowIdx) {
                    1 -> {
                        val extendRightDefault = fourteenHomeRowLastKeyToEdge(true, row, inputSettings.evenMergedKeys)
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2LeftGapMode(fallbackToGlobal = false),
                            isLeft = true,
                            edgeKeyLabel = row.first().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                            weight = 0.5f,
                            heightDp = rowH,
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                            statusMsg = ""
                        }
                        val rawSpans = row.map { k ->
                            (letterKeySpan(k, true, inputSettings.evenMergedKeys) * customStyle.widthScaleFor(k)).coerceAtLeast(0.45f)
                        }
                        val rawSum = rawSpans.sum().coerceAtLeast(0.01f)
                        val baseTarget = 9f
                        Row(Modifier.weight(baseTarget), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEachIndexed { idx, key ->
                                K14PreviewKeyCap(key, rawSpans[idx] / rawSum * baseTarget, rowH)
                            }
                        }
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2RightGapMode(fallbackToGlobal = false),
                            isLeft = false,
                            edgeKeyLabel = row.last().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP,
                            weight = 0.5f,
                            heightDp = rowH,
                            keepLabel = if (extendRightDefault) "贴\n边" else "留\n白",
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                            statusMsg = ""
                        }
                    }
                    2 -> {
                        StudioKeyCap(
                            label = "⇧",
                            weight = 1.5f * customStyle.widthScaleFor("shift"),
                            selected = activeFn == KeyFunctionTarget.SHIFT,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "shift",
                            isDark = isDark,
                        ) { paintOrSelect14("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; statusMsg = "" } }
                        Row(Modifier.weight(7f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { key ->
                                val baseSpan = letterKeySpan(key, true, inputSettings.evenMergedKeys)
                                K14PreviewKeyCap(key, baseSpan * customStyle.widthScaleFor(key), rowH)
                            }
                        }
                        StudioKeyCap(
                            label = "⌫",
                            weight = 1.5f * customStyle.widthScaleFor("delete"),
                            selected = activeFn == KeyFunctionTarget.DELETE,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "delete",
                            isDark = isDark,
                        ) { paintOrSelect14("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; statusMsg = "" } }
                    }
                    else -> {
                        row.forEach { key ->
                            val baseSpan = letterKeySpan(key, true, inputSettings.evenMergedKeys)
                            K14PreviewKeyCap(key, baseSpan * customStyle.widthScaleFor(key), rowH)
                        }
                    }
                }
            }
        }

        StudioPreviewBottomRow(
            bottom = k14BottomWeights,
            rowHeightDp = k14RowHeights[3],
            spacingDp = 3,
            activeFn = activeFn,
            customStyle = customStyle,
            inputSettings = inputSettings,
            isDark = isDark,
            english = false,
            bottomPunctOverrides = bottomPunctOverrides,
            showUpHints = true,
            showDownHints = true,
            onSelectFn = { keyId, target ->
                paintOrSelect14(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
            },
        )
    }
    }
    StudioHiddenBottomKeysBar(
        bottom = k14BottomWeights,
        activeFn = activeFn,
        customStyle = customStyle,
        english = false,
        bottomPunctOverrides = bottomPunctOverrides,
        onSelectFn = { keyId, target ->
            paintOrSelect14(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
        },
    )

    val activeStyleKeyId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.NUMBER_ROW -> selectedNumRowId14
        else -> if (activeFn == null) selectedKey else null
    }
    val activeFnTitle14 = when (activeFn) {
        KeyFunctionTarget.NUMBER_ROW -> "数字行「$selectedNumRowLabel14」"
        KeyFunctionTarget.ROW2_LEFT_GAP -> "第二排左侧留白 (AS 键左)"
        KeyFunctionTarget.ROW2_RIGHT_GAP -> "第二排右侧留白 (L 键右)"
        else -> activeFn?.title.orEmpty()
    }

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitle14,
            scope = "14 键功能键行为与单键外观",
            headerActions = if (activeFn == KeyFunctionTarget.NUMBER_ROW) ({
                NumberRowHeaderActions(
                    context = context,
                    slotIndex = selectedNumRowIndex14,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndex14 = newIdx
                        selectedNumRowId14 = newStyleId
                        selectedNumRowLabel14 = newLabel
                    },
                )
            }) else null,
        ) {
            if (activeStyleKeyId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                    SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                    SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle14, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(context, activeStyleKeyId, activeFnTitle14, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (activeStyleKeyId != null && keySubTab == 3) {
                PerKeySoundPanel(context, activeStyleKeyId, activeFnTitle14, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.NUMBER_ROW -> NumberRowSingleKeyPanel(
                    context = context,
                    slotIndex = selectedNumRowIndex14,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndex14 = newIdx
                        selectedNumRowId14 = newStyleId
                        selectedNumRowLabel14 = newLabel
                    },
                )
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(
                    context = context,
                    isLeft = true,
                    customStyle = customStyle,
                    leftKeyLabel = "AS",
                    rightKeyLabel = "L",
                    fallbackToGlobal = false,
                    scopeHint = "仅对内置 14 键第二排生效，与 26 键独立保存；选择「整排均分填满」并同步到另一侧后，再将 L 键宽调至 2.0x 即可对齐第一排。上方预览中的占位格保持常驻，方便随时切换。",
                )
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(
                    context = context,
                    isLeft = false,
                    customStyle = customStyle,
                    leftKeyLabel = "AS",
                    rightKeyLabel = "L",
                    fallbackToGlobal = false,
                    scopeHint = "仅对内置 14 键第二排生效，与 26 键独立保存；选择「整排均分填满」并同步到另一侧后，再将 L 键宽调至 2.0x 即可对齐第一排。上方预览中的占位格保持常驻，方便随时切换。",
                    defaultKeepDesc = if (!inputSettings.evenMergedKeys) "关闭「合键均匀排布」时，L 键默认向右延伸贴齐 OP 边缘" else null,
                )
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    HideKeySwitchRow(
                        context = context,
                        keyId = if (isComma) "comma" else "period",
                        label = if (isComma) "底排逗号" else "底排句号",
                        customStyle = customStyle,
                    )
                    BottomPunctuationKeyEditorPanel(
                        context = context,
                        isComma = isComma,
                        defaultScope = QwertySwipeSymbols.BottomPunctuationScope.ZH,
                        inputSettings = inputSettings,
                        onOverridesSaved = { savedScope, values ->
                            if (savedScope == QwertySwipeSymbols.BottomPunctuationScope.ZH) bottomPunctOverrides = values
                        },
                    )
                }
                else -> Unit
            }
        }
    } else if (selectedKey != null) {
        val key = selectedKey!!
        var upText by remember(key, values) { mutableStateOf(values["up.$key"].orEmpty()) }
        var downText by remember(key, values) { mutableStateOf(values["down.$key"].orEmpty()) }

        StudioPanelCard(title = "14 键「${key.uppercase()}」", scope = "角标符号、尺寸圆角、单键皮肤与单键音效") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, key, "14 键「${key.uppercase()}」", customStyle)
                2 -> PerKeySkinPanel(
                    context = context,
                    keyId = key,
                    label = "14 键「${key.uppercase()}」",
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    bulkLetterKeyIds = FourteenKeySymbols.keys,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, key, "14 键「${key.uppercase()}」", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> {
                    PerKeyCornerVisibilitySection(
                        context = context,
                        keyId = key,
                        customStyle = customStyle,
                        globalUp = inputSettings.swipeUpHints,
                        globalDown = inputSettings.swipeDownHints,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    key("fourteen-key-$key") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val next = values + ("up.$key" to upText) + ("down.$key" to downText)
                            values = next
                            scope.launch {
                                withContext(Dispatchers.IO) { FourteenKeySymbols.save(context, next) }
                                statusMsg = "已保存"
                            }
                        }) { Text("保存此键") }
                        if (statusMsg.isNotBlank()) Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    QwertyLetterSwipeActionSection(
                        letter = key,
                        swipes = swipes,
                        reverseSwipe = reverseSwipe,
                        allowedDirections = listOf("up", "down"),
                        onUpdateSwipe = { slot, actionId ->
                            val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                            swipes = nextSwipes
                            LetterSwipeBindings.save(context, english = false, bindings = nextSwipes, scope = KeyCustomStyleConfig.SCOPE_FOURTEEN)
                            statusMsg = "已更新 ${key.uppercase()} 键上下滑动作"
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ShortcutActionShowIconsSwitchRow(context, inputSettings)
                }
            }
        }
    }
}

/* ========================================================================== */
/* Tab 4b: 方案自带 / 导入扩展布局（如乱序17键、17键、18键，独立作用域隔离）      */
/* ========================================================================== */

/**
 * 方案自带 / 导入扩展布局的按键编辑页签（Cj V2.3 KeyboardVisualStudioScreen.kt:3591-4002）。
 * 每个 section 独立作用域（[KeyCustomStyleConfig.sectionScope]），不与 26 键串色或串滑动动作。
 * 与 Cj 的差异：
 * - Cf 没有 symbolKeyCtrlEnabled / numberKeyCtrlEnabled，符号键 / 数字键的「按住当 Ctrl」开关不搬；
 * - Shift 分支用 Cf 的 [ShiftKeyPanel]；删除键与逗号 / 句号分支用 Cf 的偏好层字段经 [updateInputPreferences] 写回。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionLayoutStudioTab(
    context: Context,
    layout: KeysConfigHelper.ExtraSectionLayout,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val sectionScope = remember(layout.section) { KeyCustomStyleConfig.sectionScope(layout.section) }
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(sectionScope)
    val sectionKeys = remember(layout.section, layout.rows) {
        SectionLayoutSymbols.keys(layout.rows)
    }
    var values by remember(layout.section, tick) {
        mutableStateOf(KeysConfigHelper.sectionSymbolEditorValues(context, layout.section))
    }
    var swipes by remember(layout.section, tick) {
        mutableStateOf(LetterSwipeBindings.load(context, english = false, scope = sectionScope))
    }
    var selectedKey by rememberSaveable(layout.section) { mutableStateOf<String?>(sectionKeys.firstOrNull()) }
    var selectedFn by rememberSaveable(layout.section) { mutableStateOf<String?>(null) }
    var keySubTab by rememberSaveable(layout.section) { mutableIntStateOf(0) }
    var statusMsg by remember(layout.section) { mutableStateOf("") }
    var bottomPunctOverrides by remember(tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, QwertySwipeSymbols.BottomPunctuationScope.ZH))
    }
    val reverseSwipe = inputSettings.reverseSymbolSwipe
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if ("底排标点" in keys) {
            selectedKey = null
            selectedFn = KeyFunctionTarget.COMMA.name
            keySubTab = 0
        }
        if ("快捷功能显示为图标" in keys) {
            selectedFn = null
            if (selectedKey == null) selectedKey = sectionKeys.firstOrNull()
            keySubTab = 0
        }
    }

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeySec(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectSec(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeySec(targetStyleId, null) else onSelect()
    }

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    val secGeometry = remember(layout.section, tick) { KeysConfigHelper.sectionGeometry(layout.section) }
    val secShowShift = secGeometry?.shiftKeyEnabled != false
    val secShiftWeight = secGeometry?.shiftKeyWeight ?: 1.4f
    val secDeleteWeight = secGeometry?.deleteKeyWeight ?: 1.4f
    val secBodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val secRowHeights = remember(secBodyMetrics, customStyle) {
        secBodyMetrics.previewRowHeightsIntDp(customStyle)
    }

    val activeFn = selectedFn?.let { name -> KeyFunctionTarget.entries.firstOrNull { it.name == name } }
    val activeStyleKeyId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        else -> if (activeFn == null) selectedKey else null
    }
    val secUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val secBottomWeights = remember(secBodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = secBodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }

    StudioPanelCard(
        title = "${layout.displayName}交互预览",
        scope = "独立作用域（不与 26 键串色或串滑动动作），点任意键编辑",
    ) {
        skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
        soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
        StudioBrushKeyboardHost(secUnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKeySec(id, paint) }) {
        Column(
            modifier = Modifier.registerUnifiedKeyOverlayHost(secUnifiedHost),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            layout.rows.forEachIndexed { rowIdx, row ->
                val isLastRow = rowIdx == layout.rows.lastIndex && layout.rows.size >= 3
                val rowH = secRowHeights.getOrElse(rowIdx) { 50 }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isLastRow && secShowShift) {
                        StudioKeyCap(
                            label = "⇧",
                            weight = secShiftWeight * customStyle.widthScaleFor("shift"),
                            selected = activeFn == KeyFunctionTarget.SHIFT,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "shift",
                            isDark = isDark,
                        ) { paintOrSelectSec("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; statusMsg = "" } }
                    }
                    row.forEach { rawKey ->
                        val key = rawKey.lowercase()
                        val isSel = activeFn == null && selectedKey == key
                        // 与实盘 KeyboardLayout 对齐：section 布局按等宽 1f × 单键宽度倍率排布。
                        val keyWeight = 1f * customStyle.widthScaleFor(key)
                        val defaultBg = studioPreviewKeyBg(
                            customStyle, isDark, special = false, styleKeyId = key,
                            fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
                        val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
                        val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
                        val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
                        val radius = customStyle.resolveCornerRadius(key, 8.dp)
                        val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        val isPaintedSec = isBrushPaintedKey(key)
                        Box(
                            modifier = Modifier
                                .weight(keyWeight.coerceAtLeast(0.45f))
                                .height(rowH.dp)
                                .padding(extraInset)
                                .registerBrushKey(key),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowH.dp)
                                    .clickable { paintOrSelectSec(key) { selectedFn = null; selectedKey = key; statusMsg = "" } },
                                shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
                                color = customSkin?.first ?: defaultBg,
                                border = when {
                                    isPaintedSec -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                    isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else -> null
                                },
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(rowH.dp)
                                        .drawKeyCapSkinImage(
                                            unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, unifiedImg),
                                            unifiedOverlayAlpha = unifiedAlpha,
                                            singleKeyImage = keyImg,
                                            singleKeyAlpha = keyImgAlpha,
                                            singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultBg),
                                            unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                            singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                                        )
                                ) {
                                    val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                                    val (boundUpAct, boundDownAct) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
                                    val boundUpIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundUpAct) else null
                                    val boundDownIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundDownAct) else null
                                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                                        val c = Color(it)
                                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                                    }
                                    val cornerColor = studioSubColor
                                        ?: (customSkin?.second ?: defaultText).copy(alpha = 0.72f)
                                    StudioPreviewLetterKeyContent(
                                        label = KeysConfigHelper.sectionKeyDisplayLabel(layout.section, key),
                                        labelColor = customSkin?.second ?: defaultText,
                                        mergedLetterColors = mergedLetterColors,
                                        customStyle = customStyle,
                                        showUp = customStyle.resolveUpCornerVisible(key, inputSettings.swipeUpHints),
                                        upText = boundUp ?: values["up.$key"].orEmpty(),
                                        upIcon = boundUpIcon,
                                        upTint = if (boundUp != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerColor,
                                        showDown = customStyle.resolveDownCornerVisible(key, inputSettings.swipeDownHints),
                                        downText = boundDown ?: values["down.$key"].orEmpty(),
                                        downIcon = boundDownIcon,
                                        downTint = if (boundDown != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerColor,
                                    )
                                }
                            }
                        }
                    }
                    if (isLastRow) {
                        StudioKeyCap(
                            label = "⌫",
                            weight = secDeleteWeight * customStyle.widthScaleFor("delete"),
                            selected = activeFn == KeyFunctionTarget.DELETE,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "delete",
                            isDark = isDark,
                        ) { paintOrSelectSec("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; statusMsg = "" } }
                    }
                }
            }
            StudioPreviewBottomRow(
                bottom = secBottomWeights,
                rowHeightDp = secRowHeights[3],
                spacingDp = 4,
                activeFn = activeFn,
                customStyle = customStyle,
                inputSettings = inputSettings,
                isDark = isDark,
                english = false,
                bottomPunctOverrides = bottomPunctOverrides,
                showUpHints = false,
                showDownHints = false,
                onSelectFn = { keyId, target ->
                    paintOrSelectSec(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
                },
            )
        }
        }
        StudioHiddenBottomKeysBar(
            bottom = secBottomWeights,
            activeFn = activeFn,
            customStyle = customStyle,
            english = false,
            bottomPunctOverrides = bottomPunctOverrides,
            onSelectFn = { keyId, target ->
                paintOrSelectSec(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
            },
        )
    }

    if (activeFn != null && activeStyleKeyId != null) {
        StudioPanelCard(title = activeFn.title, scope = "${layout.displayName}功能键行为与单键外观") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, activeStyleKeyId, activeFn.title, customStyle)
                2 -> PerKeySkinPanel(
                    context = context,
                    keyId = activeStyleKeyId,
                    label = activeFn.title,
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    hideFunctionKeyHints = inputSettings.hideFunctionKeyHints,
                    bulkLetterKeyIds = sectionKeys,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, activeStyleKeyId, activeFn.title, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> when (activeFn) {
                    KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                    KeyFunctionTarget.DELETE -> {
                        StudioSwitchRow("编码时清空全部", "未开启时仅清空当前拼音编码", inputSettings.clearAllWhileComposing) { enabled ->
                            updateInputPreferences(context) { it.copy(deleteKey = it.deleteKey.copy(clearAllWhileComposing = enabled)) }
                        }
                        StudioSwitchRow("仅清空光标前内容", "开启后清空只删光标之前，保留光标后正文", inputSettings.clearBeforeCursorOnly) { enabled ->
                            updateInputPreferences(context) { it.copy(deleteKey = it.deleteKey.copy(clearBeforeCursorOnly = enabled)) }
                        }
                    }
                    KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                        val isComma = activeFn == KeyFunctionTarget.COMMA
                        HideKeySwitchRow(
                            context = context,
                            keyId = if (isComma) "comma" else "period",
                            label = if (isComma) "底排逗号" else "底排句号",
                            customStyle = customStyle,
                        )
                        BottomPunctuationKeyEditorPanel(
                            context = context,
                            isComma = isComma,
                            defaultScope = QwertySwipeSymbols.BottomPunctuationScope.ZH,
                            inputSettings = inputSettings,
                            onOverridesSaved = { savedScope, values ->
                                if (savedScope == QwertySwipeSymbols.BottomPunctuationScope.ZH) bottomPunctOverrides = values
                            },
                        )
                    }
                    else -> {
                        // Cj 的 SYMBOL / NUMBER 分支是「按住当 Ctrl 快捷键」开关（symbolKeyCtrlEnabled / numberKeyCtrlEnabled），Cf 没有，不搬。
                        Text(
                            "可切换到上方「尺寸圆角」「单键皮肤」或「单键音效」自定义此功能键。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    } else if (selectedKey != null) {
        val key = selectedKey!!
        var upText by remember(layout.section, key, values) { mutableStateOf(values["up.$key"].orEmpty()) }
        var downText by remember(layout.section, key, values) { mutableStateOf(values["down.$key"].orEmpty()) }
        StudioPanelCard(title = "${layout.displayName}「${key.uppercase()}」", scope = "独立角标符号、上下滑动作、尺寸圆角、单键皮肤与音效") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, key, "${layout.displayName}「${key.uppercase()}」", customStyle)
                2 -> PerKeySkinPanel(
                    context = context,
                    keyId = key,
                    label = "${layout.displayName}「${key.uppercase()}」",
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    bulkLetterKeyIds = sectionKeys,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, key, "${layout.displayName}「${key.uppercase()}」", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> {
                    PerKeyCornerVisibilitySection(
                        context = context,
                        keyId = key,
                        customStyle = customStyle,
                        globalUp = inputSettings.swipeUpHints,
                        globalDown = inputSettings.swipeDownHints,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    key("section-${layout.section}-$key") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val existing = SectionLayoutSymbols.load(context, layout.section, layout.rows)
                            val nextOverrides = existing + ("up.$key" to upText) + ("down.$key" to downText)
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    SectionLayoutSymbols.save(context, layout.section, layout.rows, nextOverrides)
                                }
                                values = KeysConfigHelper.sectionSymbolEditorValues(context, layout.section)
                                statusMsg = "已保存"
                            }
                        }) { Text("保存此键") }
                        TextButton(onClick = {
                            val existing = SectionLayoutSymbols.load(context, layout.section, layout.rows)
                            val nextOverrides = existing - setOf("up.$key", "down.$key")
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    SectionLayoutSymbols.save(context, layout.section, layout.rows, nextOverrides)
                                }
                                values = KeysConfigHelper.sectionSymbolEditorValues(context, layout.section)
                                statusMsg = "已恢复默认符号"
                            }
                        }) { Text("恢复默认") }
                        if (statusMsg.isNotBlank()) Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    QwertyLetterSwipeActionSection(
                        letter = key,
                        swipes = swipes,
                        reverseSwipe = reverseSwipe,
                        allowedDirections = if (key.length == 2) listOf("up", "down") else listOf("up", "down", "left", "right"),
                        onUpdateSwipe = { slot, actionId ->
                            val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                            swipes = nextSwipes
                            LetterSwipeBindings.save(context, english = false, bindings = nextSwipes, scope = sectionScope)
                            statusMsg = "已更新 ${key.uppercase()} 键滑动动作"
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ShortcutActionShowIconsSwitchRow(context, inputSettings)
                }
            }
        }
    }
}

/**
 * 「自定义布局」页签能选的布局：用户保存的在前，内置字母排列（Colemak、Typewise 等）在后；
 * 已保存过调整版的内置排列以保存的那份为准，不重复列出。
 * 内置排列与用户布局共用 `SCOPE_CUSTOM` 这一份单键几何、皮肤与滑动动作作用域（运行时 KeyboardLayout 按 letterLayout != null 取它），
 * 所以在这里选到哪个就能直接编辑哪个。
 */
internal fun customLayoutStudioChoices(saved: List<CustomKeyboardLayout>): List<CustomKeyboardLayout> =
    saved + BuiltinLetterLayouts.all.filter { builtin -> saved.none { it.id == builtin.id } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomLayoutStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
    var savedLayouts by remember { mutableStateOf(CustomKeyboardLayouts.load(context)) }
    val layouts = remember(savedLayouts) { customLayoutStudioChoices(savedLayouts) }
    var activeId by rememberSaveable { mutableStateOf(layouts.firstOrNull()?.id) }
    var draft by remember { mutableStateOf(layouts.firstOrNull { it.id == activeId } ?: layouts.firstOrNull()) }
    // 0: 排布与键宽 1: 符号与滑动动作 2: 尺寸与圆角 3: 单键皮肤 4: 单键音效
    var editTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    var fnSubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "第二排两侧留白" in keys -> {
                selectedKey = null
                selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                fnSubTab = 0
            }
            "底排标点" in keys -> {
                selectedKey = null
                selectedFn = KeyFunctionTarget.COMMA.name
                fnSubTab = 0
            }
            "单键音效" in keys -> {
                if (selectedFn != null) {
                    fnSubTab = 3
                } else {
                    if (selectedKey == null) {
                        selectedKey = draft?.rows?.firstOrNull()?.firstOrNull()
                    }
                    editTab = 4
                }
            }
            "快捷功能显示为图标" in keys -> {
                selectedFn = null
                if (selectedKey == null) selectedKey = draft?.rows?.firstOrNull()?.firstOrNull()
                editTab = 1
            }
        }
    }
    var swapSourceKey by rememberSaveable { mutableStateOf<String?>(null) }
    var symbolValues by remember(activeId, editTab) {
        val layout = draft
        mutableStateOf(
            if (layout != null && CustomLayoutSymbols.editable(layout)) CustomLayoutSymbols.load(context, layout)
            else emptyMap()
        )
    }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var bottomPunctOverrides by remember(tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, QwertySwipeSymbols.BottomPunctuationScope.ZH))
    }
    var swipes by remember(tick) {
        mutableStateOf(LetterSwipeBindings.load(context, english = false, scope = KeyCustomStyleConfig.SCOPE_CUSTOM))
    }
    val reverseSwipe = inputSettings.reverseSymbolSwipe

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyCustom(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectCustom(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyCustom(targetStyleId, null) else onSelect()
    }

    val fourteenSwipeOn = KeySlide.KEY_LETTERS in inputSettings.keySlides[SlideKeyboard.MERGED]
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        layouts.forEach { item ->
            SettingsChoiceChip(
                selected = activeId == item.id,
                onClick = { activeId = item.id; draft = item; selectedKey = null; selectedFn = null; swapSourceKey = null; msg = "" },
                label = { Text(item.name) },
            )
        }
        OutlinedButton(
            onClick = {
                val created = CustomKeyboardLayout.fresh().copy(name = "自定义 ${savedLayouts.size + 1}")
                draft = created
                activeId = created.id
                selectedKey = null
                selectedFn = null
                swapSourceKey = null
                editTab = 0
                msg = "已新建草稿，调好后点「保存排布并生效」"
            },
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("新建布局")
        }
    }

    val current = draft
    if (current == null) {
        StudioPanelCard(title = "暂无自定义布局", scope = "点击上方「新建布局」即可开始排布、合键、换位与调肤") {
            Text(
                "支持单键合并右侧、拆回单键、点击互换键位、按 0.1 格调整键宽、配置合键符号，以及完整的单键尺寸圆角与皮肤自定义。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
            modifier = Modifier.settingsSearchAnchor("合并键均匀排布", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = fourteenSwipeOn,
            onClick = {
                updateInputPreferences(context) { p ->
                    p.toggleKeySlide(SlideKeyboard.MERGED, KeySlide.KEY_LETTERS, !fourteenSwipeOn)
                }
            },
            label = { Text("双字母左右滑") },
            modifier = Modifier.settingsSearchAnchor("左右滑动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        if (fourteenSwipeOn) {
            SettingsChoiceChip(
                selected = inputSettings.flickDirectionDisc,
                onClick = { updateInputPreferences(context) { p -> p.copy(gesture = p.gesture.copy(flickDirectionDisc = !p.flickDirectionDisc)) } },
                label = { Text("拂动方向圆盘") },
                modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
            )
        }
    }

    // 侧栏符号面板槽与实盘同一规则：紧凑底排固定走槽 2，否则按当前模式键顺序取第一个未被皮肤隐藏的模式键。
    val symbolPanelSlot = remember(inputSettings.compactBottomRow, inputSettings.swapModeKeys, customStyle) {
        val slots = if (inputSettings.compactBottomRow) listOf(2) else modeSlotOrder(inputSettings.swapModeKeys)
        val visible = slots.filter { slot -> !customStyle.isKeyHidden(if (slot == 1) "symbol" else "number") }
        visible.firstOrNull() ?: slots.first()
    }
    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
    swapSourceKey?.let { src ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "换位模式：点另一个字母键与「${src.uppercase()}」互换位置（不同排需同宽）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                TextButton(onClick = { swapSourceKey = null }) { Text("取消") }
            }
        }
    }

    // 按真实宽度比例绘制完整自定义布局示意图（含数字行、Shift/删除、底排功能键）
    val rowUnitsMax = current.rows.maxOfOrNull { row ->
        row.filter { it != CustomKeyboardLayout.EMPTY_SLOT }.sumOf { current.widthOf(it).toDouble() }
    }?.coerceAtLeast(1.0) ?: 10.0
    var selectedNumRowIndexCustom by rememberSaveable { mutableIntStateOf(0) }
    var selectedNumRowIdCustom by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabelCustom by rememberSaveable { mutableStateOf("1") }

    val customUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val customUnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val customUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val customBodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val customRowHeights = remember(customBodyMetrics, customStyle) {
        customBodyMetrics.previewRowHeightsIntDp(customStyle)
    }
    val customBottomWeights = remember(customBodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = customBodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }
    StudioBrushKeyboardHost(customUnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKeyCustom(id, paint) }) {
    Column(
        modifier = Modifier.registerUnifiedKeyOverlayHost(customUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                slotConfigs = inputSettings.numberRowSlotConfigs,
                selectedIndex = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIndexCustom else null,
                shortcutActionShowIcons = inputSettings.shortcutActionShowIcons,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { idx, styleId, label ->
                    paintOrSelectCustom(styleId) {
                        selectedKey = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIndexCustom = idx
                        selectedNumRowIdCustom = styleId
                        selectedNumRowLabelCustom = label
                        swapSourceKey = null
                        msg = ""
                    }
                },
            )
        }

        val customFrame = letterKeyboardFrame(current.rows.map { r -> r.filter { it != CustomKeyboardLayout.EMPTY_SLOT } })

        @Composable
        fun RowScope.CustomPreviewKeyCap(key: String, keyWeight: Float, rowHeightDp: Int) {
            val isSel = activeFn == null && selectedKey == key
            val isSwapSrc = swapSourceKey == key
            val defaultBg = studioPreviewKeyBg(
                customStyle, isDark, special = false, styleKeyId = key,
                fallback = if (isSel || isSwapSrc) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            )
            val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
            val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
            val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
            val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
            val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
            val radius = customStyle.resolveCornerRadius(key, 8.dp)
            val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
            val isPaintedCustom = isBrushPaintedKey(key)
            val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
            val (boundUpAct, boundDownAct) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
            val boundUpIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundUpAct) else null
            val boundDownIcon = if (inputSettings.shortcutActionShowIcons) ShortcutActionIcons.keyActionIcon(boundDownAct) else null
            Box(
                modifier = Modifier
                    .weight(keyWeight.coerceAtLeast(0.45f))
                    .height(rowHeightDp.dp)
                    .padding(extraInset)
                    .registerBrushKey(key),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = !busy) {
                            val src = swapSourceKey
                            if (src != null) {
                                if (src == key) {
                                    swapSourceKey = null
                                } else {
                                    val swapped = current.swap(src, key)
                                    if (swapped == current) {
                                        msg = "跨行互换需要两个键字母数一致"
                                    } else {
                                        draft = swapped
                                        selectedKey = key
                                        msg = "已互换「${src.uppercase()}」与「${key.uppercase()}」（记得点保存排布）"
                                    }
                                    swapSourceKey = null
                                }
                            } else {
                                paintOrSelectCustom(key) {
                                    selectedFn = null
                                    selectedKey = key
                                    msg = ""
                                }
                            }
                        },
                    shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
                    color = customSkin?.first ?: defaultBg,
                    border = when {
                        isPaintedCustom -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                        isSwapSrc -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                        isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else -> null
                    },
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, customUnifiedImg),
                                unifiedOverlayAlpha = customUnifiedAlpha,
                                singleKeyImage = keyImg,
                                singleKeyAlpha = keyImgAlpha,
                                singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultBg),
                                unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                            )
                    ) {
                        val studioSubColorCustom = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                            val c = Color(it)
                            c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                        }
                        val cornerColorCustom = studioSubColorCustom
                            ?: (customSkin?.second ?: defaultText).copy(alpha = 0.72f)
                        val showDownSymbol = editTab == 1 || boundDown != null
                        StudioPreviewLetterKeyContent(
                            label = key.uppercase(),
                            labelColor = customSkin?.second ?: defaultText,
                            mergedLetterColors = mergedLetterColors,
                            customStyle = customStyle,
                            showUp = (editTab == 1 || boundUp != null) && customStyle.resolveUpCornerVisible(key, inputSettings.swipeUpHints),
                            upText = boundUp ?: symbolValues["up.$key"].orEmpty(),
                            upIcon = boundUpIcon,
                            upTint = if (boundUp != null) (studioSubColorCustom ?: MaterialTheme.colorScheme.primary) else cornerColorCustom,
                            showDown = if (showDownSymbol) customStyle.resolveDownCornerVisible(key, inputSettings.swipeDownHints) else true,
                            downText = if (showDownSymbol) (boundDown ?: symbolValues["down.$key"].orEmpty()) else "${"%.1f".format(current.widthOf(key))}",
                            downIcon = if (showDownSymbol) boundDownIcon else null,
                            downTint = if (showDownSymbol) {
                                if (boundDown != null) (studioSubColorCustom ?: MaterialTheme.colorScheme.primary) else cornerColorCustom
                            } else {
                                customSkin?.second?.copy(alpha = 0.72f) ?: MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            downCenterOverride = !showDownSymbol,
                        )
                    }
                }
            }
        }

        /**
         * 侧栏外框四角锚点的预览键帽：`,` `.` 在实盘接底排标点覆盖，所以可点开对应底排标点面板；
         * `!` `?` 是模板默认符号、不挂底排符号面板，这里只做展示，不响应点击与换位。
         */
        @Composable
        fun RowScope.RailAnchorPreviewCap(text: String, keyWeight: Float, rowHeightDp: Int) {
            val target = when (text) {
                "," -> KeyFunctionTarget.COMMA
                "." -> KeyFunctionTarget.PERIOD
                else -> null
            }
            val styleKeyId = when (text) {
                "," -> "comma"
                "." -> "period"
                else -> "anchor:$text"
            }
            val isSel = target != null && activeFn == target
            val defaultBg = studioPreviewKeyBg(
                customStyle, isDark, special = false, styleKeyId = styleKeyId,
                fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            )
            val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
            val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText)
            val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
            val label = when (text) {
                "," -> bottomPunctOverrides["tap.${QwertySwipeSymbols.COMMA_KEY}"]?.takeIf { it.isNotEmpty() } ?: ","
                "." -> bottomPunctOverrides["tap.${QwertySwipeSymbols.PERIOD_KEY}"]?.takeIf { it.isNotEmpty() } ?: "."
                else -> text
            }
            val baseModifier = Modifier.weight(keyWeight.coerceAtLeast(0.1f)).height(rowHeightDp.dp)
            Surface(
                modifier = if (target != null) {
                    baseModifier.clickable(enabled = !busy) {
                        paintOrSelectCustom(styleKeyId) {
                            selectedKey = null
                            selectedFn = target.name
                            swapSourceKey = null
                            msg = ""
                        }
                    }
                } else baseModifier,
                shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
                color = customSkin?.first ?: defaultBg,
                border = if (isSel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(label, color = customSkin?.second ?: defaultText, style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        /** 侧栏一列预览：槽高按 [railPreviewSlotHeightsDp] 与中央行对齐，每槽复用 [StudioKeyCap]。 */
        @Composable
        fun RowScope.RailPreviewSide(side: RailSide, rowHeightsDp: List<Int>) {
            val sideFrame = current.frame
            val slots = sideFrame.railSlots(side)
            if (slots.isEmpty()) return
            val widthUnits = if (side == RailSide.LEFT) sideFrame.leftRailWidthUnits else sideFrame.rightRailWidthUnits
            val slotHeights = railPreviewSlotHeightsDp(rowHeightsDp, slots, 3)
            Column(Modifier.weight(widthUnits), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                slots.forEachIndexed { index, slot ->
                    val spec = railPreviewRoleSpec(slot.role, symbolPanelSlot)
                    val slotHeight = slotHeights[index]
                    Row(Modifier.fillMaxWidth().height(slotHeight.dp)) {
                        StudioKeyCap(
                            label = spec.label,
                            weight = 1f,
                            selected = activeFn == spec.target,
                            special = true,
                            heightDp = slotHeight,
                            customStyle = customStyle,
                            styleKeyId = spec.styleKeyId,
                            isDark = isDark,
                        ) {
                            paintOrSelectCustom(spec.styleKeyId) {
                                selectedKey = null
                                selectedFn = spec.target.name
                                swapSourceKey = null
                                msg = ""
                            }
                        }
                    }
                }
            }
        }

        if (!current.frame.hasSideRails) current.rows.forEachIndexed { rowIdx, row ->
            val visibleKeys = row.filter { it != CustomKeyboardLayout.EMPTY_SLOT }
            val rowH = customRowHeights.getOrElse(rowIdx) { 50 }
            fun previewBaseWidth(key: String): Float =
                current.widths[key] ?: letterKeySpan(key, true, inputSettings.evenMergedKeys)
            val units = visibleKeys.sumOf { current.widthOf(it).toDouble() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rowIdx == 2) {
                    // 与实盘 KeyboardLayout 对齐：标准字母帧用 (10 - rowUnits[2]) / 2，非标准帧用 1.4f。
                    val sideWeight = if (customFrame != null) ((10f - customFrame.rowUnits[2]) * 0.5f).coerceAtLeast(1.0f) else 1.4f
                    val middleWeight = customFrame?.rowUnits?.get(2)?.toFloat()
                        ?: visibleKeys.sumOf { (previewBaseWidth(it) * customStyle.widthScaleFor(it)).toDouble() }.toFloat().coerceAtLeast(1f)
                    StudioKeyCap(
                        label = "⇧",
                        weight = sideWeight * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelectCustom("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; swapSourceKey = null; msg = "" } }
                    Row(Modifier.weight(middleWeight), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        visibleKeys.forEach { key ->
                            CustomPreviewKeyCap(key, previewBaseWidth(key) * customStyle.widthScaleFor(key), rowH)
                        }
                    }
                    StudioKeyCap(
                        label = "⌫",
                        weight = sideWeight * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelectCustom("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; swapSourceKey = null; msg = "" } }
                } else {
                    // 第二排有留白时（非蜂窝、非 10 键满宽），两侧占位格常驻便于直接切换留白模式，与实盘对齐。
                    val halfGap = if (rowIdx == 1 && customFrame != null) {
                        ((10f - customFrame.rowUnits[1]) * 0.5f).coerceAtLeast(0f)
                    } else if (units < rowUnitsMax - 1e-3) {
                        ((rowUnitsMax - units) / 2.0).toFloat()
                    } else 0f
                    val showRow2GapChips = rowIdx == 1 && !current.honeycomb && halfGap > 0f && visibleKeys.size >= 2
                    val row2FallbackGlobal = isStandardNineKeyRow1(
                        visibleKeys,
                        customWidths = visibleKeys.associateWith { key ->
                            (current.widths[key] ?: 1f) * customStyle.widthScaleFor(key.lowercase())
                        },
                    )
                    if (showRow2GapChips) {
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2LeftGapMode(row2FallbackGlobal),
                            isLeft = true,
                            edgeKeyLabel = visibleKeys.first().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                            weight = halfGap,
                            heightDp = rowH,
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                            swapSourceKey = null
                            msg = ""
                        }
                    } else if (halfGap > 0f) {
                        Spacer(Modifier.weight(halfGap))
                    }
                    val rawSpans = visibleKeys.map { (previewBaseWidth(it) * customStyle.widthScaleFor(it)).coerceAtLeast(0.45f) }
                    val rawSum = rawSpans.sum().coerceAtLeast(0.01f)
                    val targetRowTotal = if (rowIdx == 1 && customFrame != null) {
                        (10f - halfGap * 2f).coerceAtLeast(1f)
                    } else {
                        (rowUnitsMax.toFloat() - halfGap * 2f).coerceAtLeast(1f)
                    }
                    Row(Modifier.weight(targetRowTotal), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        visibleKeys.forEachIndexed { idx, key ->
                            val w = rawSpans[idx] / rawSum * targetRowTotal
                            CustomPreviewKeyCap(key, w, rowH)
                        }
                    }
                    if (showRow2GapChips) {
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2RightGapMode(row2FallbackGlobal),
                            isLeft = false,
                            edgeKeyLabel = visibleKeys.last().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP,
                            weight = halfGap,
                            heightDp = rowH,
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                            swapSourceKey = null
                            msg = ""
                        }
                    } else if (halfGap > 0f) {
                        Spacer(Modifier.weight(halfGap))
                    }
                }
            }
        } else {
            val railFrame = current.frame
            val railRowHeights = List(railFrame.letterRowCount) { index -> customRowHeights.getOrElse(index) { 50 } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                RailPreviewSide(RailSide.LEFT, railRowHeights)
                Column(
                    Modifier.weight(railFrame.centralColumns.toFloat()),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for (rowIndex in 0 until railFrame.letterRowCount) {
                        val rowH = railRowHeights[rowIndex]
                        val cells = current.rows.getOrNull(rowIndex).orEmpty()
                            .filter { it != CustomKeyboardLayout.EMPTY_SLOT }
                        Row(
                            Modifier.fillMaxWidth().height(rowH.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            planRailFrameRow(current, rowIndex, cells).forEach { slot ->
                                when (slot) {
                                    is LetterSlot -> CustomPreviewKeyCap(
                                        slot.key,
                                        slot.weight * customStyle.widthScaleFor(slot.key.lowercase()),
                                        rowH,
                                    )
                                    is AnchorSlot -> RailAnchorPreviewCap(slot.anchor.text, slot.weight, rowH)
                                }
                            }
                        }
                    }
                }
                RailPreviewSide(RailSide.RIGHT, railRowHeights)
            }
        }

        if (current.frame.hasBottomControlRow) {
            StudioPreviewBottomRow(
                bottom = customBottomWeights,
                rowHeightDp = customRowHeights[3],
                spacingDp = 3,
                activeFn = activeFn,
                customStyle = customStyle,
                inputSettings = inputSettings,
                isDark = isDark,
                english = false,
                bottomPunctOverrides = bottomPunctOverrides,
                showUpHints = true,
                showDownHints = true,
                onSelectFn = { keyId, target ->
                    paintOrSelectCustom(keyId) { selectedKey = null; selectedFn = target.name; swapSourceKey = null; msg = "" }
                },
            )
        }
    }
    }
    if (current.frame.hasBottomControlRow) {
        StudioHiddenBottomKeysBar(
            bottom = customBottomWeights,
            activeFn = activeFn,
            customStyle = customStyle,
            english = false,
            bottomPunctOverrides = bottomPunctOverrides,
            onSelectFn = { keyId, target ->
                paintOrSelectCustom(keyId) { selectedKey = null; selectedFn = target.name; swapSourceKey = null; msg = "" }
            },
        )
    }

    val activeFnStyleId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.NUMBER_ROW -> selectedNumRowIdCustom
        else -> null
    }
    val customRow1Keys = current.rows.getOrNull(1)?.filter { it != CustomKeyboardLayout.EMPTY_SLOT }.orEmpty()
    val customLeftKeyLabel = customRow1Keys.firstOrNull()?.uppercase() ?: "首键"
    val customRightKeyLabel = customRow1Keys.lastOrNull()?.uppercase() ?: "尾键"
    val customRow2FallbackGlobal = isStandardNineKeyRow1(
        customRow1Keys,
        customWidths = customRow1Keys.associateWith { key ->
            (current.widths[key] ?: 1f) * customStyle.widthScaleFor(key.lowercase())
        },
    )
    val activeFnTitleCustom = when (activeFn) {
        KeyFunctionTarget.NUMBER_ROW -> "数字行「$selectedNumRowLabelCustom」"
        KeyFunctionTarget.ROW2_LEFT_GAP -> "第二排左侧留白 ($customLeftKeyLabel 键左)"
        KeyFunctionTarget.ROW2_RIGHT_GAP -> "第二排右侧留白 ($customRightKeyLabel 键右)"
        else -> activeFn?.title.orEmpty()
    }

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitleCustom,
            scope = "自定义布局功能键行为、隐藏与单键外观",
            headerActions = if (activeFn == KeyFunctionTarget.NUMBER_ROW) ({
                NumberRowHeaderActions(
                    context = context,
                    slotIndex = selectedNumRowIndexCustom,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndexCustom = newIdx
                        selectedNumRowIdCustom = newStyleId
                        selectedNumRowLabelCustom = newLabel
                    },
                )
            }) else null,
        ) {
            if (activeFnStyleId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = fnSubTab == 0, onClick = { fnSubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = fnSubTab == 1, onClick = { fnSubTab = 1 }, label = { Text("尺寸圆角") })
                    SettingsChoiceChip(selected = fnSubTab == 2, onClick = { fnSubTab = 2 }, label = { Text("单键皮肤") })
                    SettingsChoiceChip(selected = fnSubTab == 3, onClick = { fnSubTab = 3 }, label = { Text("单键音效") })
                }
            }
            if (activeFnStyleId != null && fnSubTab == 1) {
                PerKeyGeometryPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle)
            } else if (activeFnStyleId != null && fnSubTab == 2) {
                PerKeySkinPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (activeFnStyleId != null && fnSubTab == 3) {
                PerKeySoundPanel(context, activeFnStyleId, activeFnTitleCustom, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.NUMBER_ROW -> NumberRowSingleKeyPanel(
                    context = context,
                    slotIndex = selectedNumRowIndexCustom,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndexCustom = newIdx
                        selectedNumRowIdCustom = newStyleId
                        selectedNumRowLabelCustom = newLabel
                    },
                )
                KeyFunctionTarget.ROW2_LEFT_GAP, KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(
                    context = context,
                    isLeft = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                    customStyle = customStyle,
                    leftKeyLabel = customLeftKeyLabel,
                    rightKeyLabel = customRightKeyLabel,
                    fallbackToGlobal = customRow2FallbackGlobal,
                    scopeHint = if (customRow2FallbackGlobal) {
                        "自定义布局独立保存；当前第二排为 9 个单字母且未改宽，未单独修改时沿用 26 键设置。上方预览中的占位格保持常驻，方便随时切换。"
                    } else {
                        "自定义布局独立保存，与 26 键互不影响；选择「整排均分填满」并同步到另一侧后，再调整首尾或单键宽度即可自然对齐。上方预览中的占位格保持常驻，方便随时切换。"
                    },
                )
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    if (!current.frame.hasSideRails) {
                        HideKeySwitchRow(
                            context = context,
                            keyId = if (isComma) "comma" else "period",
                            label = if (isComma) "底排逗号" else "底排句号",
                            customStyle = customStyle,
                        )
                    }
                    BottomPunctuationKeyEditorPanel(
                        context = context,
                        isComma = isComma,
                        defaultScope = QwertySwipeSymbols.BottomPunctuationScope.ZH,
                        inputSettings = inputSettings,
                        onOverridesSaved = { savedScope, values ->
                            if (savedScope == QwertySwipeSymbols.BottomPunctuationScope.ZH) bottomPunctOverrides = values
                        },
                    )
                }
                else -> Unit
            }
        }
    } else {
        val sel = selectedKey?.takeIf { k -> current.rows.any { k in it } }
        StudioPanelCard(
            title = if (sel != null) "自定义布局「${current.name}」- 按键「${sel.uppercase()}」" else "自定义布局「${current.name}」",
            scope = "排布键宽、合键符号、单键尺寸圆角、单键皮肤与单键音效",
        ) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = editTab == 0, onClick = { editTab = 0 }, label = { Text("排布与键宽") })
                SettingsChoiceChip(selected = editTab == 1, onClick = { editTab = 1 }, label = { Text("符号") })
                SettingsChoiceChip(selected = editTab == 2, onClick = { editTab = 2 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = editTab == 3, onClick = { editTab = 3 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = editTab == 4, onClick = { editTab = 4 }, label = { Text("单键音效") })
            }
            when (editTab) {
                0 -> {
                    if (sel != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { swapSourceKey = if (swapSourceKey == sel) null else sel },
                            ) { Text(if (swapSourceKey == sel) "取消换位" else "交换位置") }
                            OutlinedButton(
                                enabled = !busy && current.merge(sel) != current,
                                onClick = { draft = current.merge(sel); selectedKey = null; swapSourceKey = null },
                            ) { Text("合并右侧") }
                            OutlinedButton(
                                enabled = !busy && sel.length == 2,
                                onClick = { draft = current.split(sel); selectedKey = null; swapSourceKey = null },
                            ) { Text("拆回单键") }
                            TextButton(
                                enabled = !busy && current.widthOf(sel) != sel.length.toFloat(),
                                onClick = { draft = current.withWidth(sel, sel.length.toFloat()) },
                            ) { Text("恢复默认宽") }
                        }
                        StudioSliderRow(
                            title = "「${sel.uppercase()}」键宽",
                            valueLabel = "${"%.1f".format(current.widthOf(sel))} 格",
                            value = current.widthOf(sel).coerceIn(CustomKeyboardLayout.MIN_WIDTH, CustomKeyboardLayout.MAX_WIDTH),
                            valueRange = CustomKeyboardLayout.MIN_WIDTH..CustomKeyboardLayout.MAX_WIDTH,
                            steps = 24,
                        ) { draft = current.withWidth(sel, it) }
                    } else {
                        Text(
                            "先点上方示意图中的任意一个字母键，即可交换位置、合并右侧、拆分或按 0.1 格调宽；点功能键可编辑功能、隐藏或改皮肤。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (current.frame.supportsSpareSlot) {
                        StudioSwitchRow("独立分号键", "在中排末尾增加独立分号键", current.hasSemicolon()) {
                            draft = current.setSemicolonEnabled(it); selectedKey = null; swapSourceKey = null
                        }
                    }
                    StudioSwitchRow("强调元音 A E I O U", "元音键使用主题强调色", current.redVowels) {
                        draft = current.copy(redVowels = it)
                    }
                    StudioSwitchRow("强调改位字母", "移位后的字母高亮显示", current.redMoved) {
                        draft = current.copy(redMoved = it)
                    }
                    val isSavedLayout = savedLayouts.any { it.id == current.id }
                    var confirmDeleteLayout by remember(current.id) { mutableStateOf(false) }
                    if (confirmDeleteLayout) {
                        AlertDialog(
                            onDismissRequest = { confirmDeleteLayout = false },
                            title = { Text("删除自定义布局") },
                            text = { Text("确定删除「${current.name}」吗？删除后该布局的排布与按键配置将一并移除。") },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        confirmDeleteLayout = false
                                        busy = true
                                        msg = "正在删除布局..."
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    CustomKeyboardLayouts.delete(context, current.id)
                                                    CustomKeyboardLayouts.load(context)
                                                }
                                            }.onSuccess { reloaded ->
                                                savedLayouts = reloaded
                                                val next = customLayoutStudioChoices(reloaded).firstOrNull()
                                                activeId = next?.id
                                                draft = next
                                                selectedKey = null
                                                selectedFn = null
                                                swapSourceKey = null
                                                msg = "已删除布局"
                                            }.onFailure { msg = "删除失败：${it.message}" }
                                            busy = false
                                        }
                                    },
                                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                            },
                            dismissButton = {
                                TextButton(onClick = { confirmDeleteLayout = false }) { Text("取消") }
                            },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(
                            enabled = !busy && current.valid(),
                            onClick = {
                                busy = true
                                msg = "正在保存布局..."
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            CustomKeyboardLayouts.save(context, current)
                                            CustomKeyboardLayouts.load(context)
                                        }
                                    }.onSuccess { reloaded ->
                                        savedLayouts = reloaded
                                        draft = reloaded.firstOrNull { it.id == current.id } ?: current
                                        msg = "已保存并生效"
                                    }.onFailure { msg = "保存失败：${it.message}" }
                                    busy = false
                                }
                            },
                        ) { Text(if (busy) "保存中..." else "保存排布并生效") }
                        if (BuiltinLetterLayouts.find(current.id) != null) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    val copy = newCopyDraftOf(current, usedNames = savedLayouts.map { it.name }.toSet())
                                    busy = true
                                    msg = "正在另存副本..."
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                CustomKeyboardLayouts.save(context, copy)
                                                CustomKeyboardLayouts.load(context)
                                            }
                                        }.onSuccess { reloaded ->
                                            savedLayouts = reloaded
                                            activeId = copy.id
                                            draft = reloaded.firstOrNull { it.id == copy.id } ?: copy
                                            selectedKey = null
                                            selectedFn = null
                                            swapSourceKey = null
                                            msg = "已另存为「${copy.name}」并生效"
                                        }.onFailure { msg = "另存失败：${it.message}" }
                                        busy = false
                                    }
                                },
                            ) { Text("另存为副本") }
                        }
                        if (isSavedLayout) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { confirmDeleteLayout = true },
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier.testTag("custom-layout-delete"),
                            ) { Text("删除布局") }
                        } else {
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    val fallback = customLayoutStudioChoices(savedLayouts).firstOrNull { it.id == current.id }
                                        ?: layouts.firstOrNull()
                                    activeId = fallback?.id
                                    draft = fallback
                                    selectedKey = null
                                    selectedFn = null
                                    swapSourceKey = null
                                    msg = "已放弃草稿"
                                },
                            ) { Text("放弃草稿", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                1 -> {
                    if (sel != null) {
                        PerKeyCornerVisibilitySection(
                            context = context,
                            keyId = sel,
                            customStyle = customStyle,
                            globalUp = inputSettings.swipeUpHints,
                            globalDown = inputSettings.swipeDownHints,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        if (CustomLayoutSymbols.editable(current)) {
                            var upText by remember(sel, symbolValues) { mutableStateOf(symbolValues["up.$sel"].orEmpty()) }
                            var downText by remember(sel, symbolValues) { mutableStateOf(symbolValues["down.$sel"].orEmpty()) }
                            key("custom-symbol-$sel") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = {
                                    val next = symbolValues + ("up.$sel" to upText) + ("down.$sel" to downText)
                                    symbolValues = next
                                    scope.launch {
                                        withContext(Dispatchers.IO) { CustomLayoutSymbols.save(context, current, next) }
                                        msg = "已保存 ${sel.uppercase()} 符号"
                                    }
                                }) { Text("保存符号") }
                                if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                        if (sel.all { it in 'a'..'z' }) {
                            val dirs = if (sel.length == 2 || current.mergedGroups.isNotEmpty()) listOf("up", "down")
                                else listOf("up", "down", "left", "right")
                            QwertyLetterSwipeActionSection(
                                letter = sel,
                                swipes = swipes,
                                reverseSwipe = reverseSwipe,
                                allowedDirections = dirs,
                                onUpdateSwipe = { slot, actionId ->
                                    val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                                    swipes = nextSwipes
                                    LetterSwipeBindings.save(context, english = false, bindings = nextSwipes, scope = KeyCustomStyleConfig.SCOPE_CUSTOM)
                                    msg = "已更新 ${sel.uppercase()} 键滑动动作"
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            ShortcutActionShowIconsSwitchRow(context, inputSettings)
                        }
                    } else {
                        Text("点上方示意图中的合并键或单字母键即可修改它的上下符号和滑动动作。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                2 -> {
                    if (sel != null) {
                        PerKeyGeometryPanel(context, sel, "按键「${sel.uppercase()}」", customStyle)
                    } else {
                        Text("先点上方示意图中的任意按键，即可调整它的宽窄比例、视觉内缩与圆角。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                3 -> {
                    if (sel != null) {
                        PerKeySkinPanel(
                            context = context,
                            keyId = sel,
                            label = "按键「${sel.uppercase()}」",
                            customStyle = customStyle,
                            isDark = isDark,
                            activeBrush = skinBrush,
                            bulkLetterKeyIds = CustomLayoutSymbols.keys(current),
                        ) {
                            skinBrush = it
                            if (it != null) soundBrush = null
                        }
                    } else {
                        Text("先点上方示意图中的任意按键，即可编辑独立背景色、文字色、贴图与格式刷。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    if (sel != null) {
                        PerKeySoundPanel(context, sel, "按键「${sel.uppercase()}」", soundBrush) {
                            soundBrush = it
                            if (it != null) skinBrush = null
                        }
                    } else {
                        Text("先点上方示意图中的任意按键，即可设置此键的独立音频与音效格式刷。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NumberKeyboardStudioSection(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER)
    var selectedTarget by rememberSaveable { mutableStateOf("side_number") }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            keys.any { it in setOf("数字键盘返回键与 123 同位", "数字键盘互换符号与返回键", "左下角互换「返回」与「!@#」") } -> {
                selectedTarget = "back"
                keySubTab = 0
            }
            "单键音效" in keys -> {
                // 数字键盘实际敲击传的是键面字符（“5”），这里选中央的数字 5 作为默认目标。
                if (selectedTarget == "side_number") selectedTarget = "5"
                keySubTab = 3
            }
        }
    }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyNumber(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectNumber(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyNumber(targetStyleId, null) else onSelect()
    }

    var autoNumberKeyboard by remember(tick) {
        mutableStateOf(SettingsPreferences.isAutoNumberKeyboardEnabled(context))
    }
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = autoNumberKeyboard,
            onClick = {
                autoNumberKeyboard = !autoNumberKeyboard
                SettingsPreferences.setAutoNumberKeyboardEnabled(context, autoNumberKeyboard)
            },
            label = { Text("数字框自动数字键盘") },
            modifier = Modifier.settingsSearchAnchor("数字框自动数字键盘", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    Text(
        "点左栏改算术符号，点任意数字键或功能键可调节尺寸圆角、单键皮肤与单键音效（均支持格式刷复制）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    // 与实盘 NumberKeyboardLayout 共用 NineGridFrame 比例（左 0.8 / 中 3.4 / 右 0.8；底排 0.85 / 0.85 / 1.7 / 0.8 / 0.8；四排等高）。
    val numRowH = 52
    val numRailH = numRowH * 3 + 4 * 2
    val numModeWeight = NineGridFrame.BOTTOM_MODE
    val numZeroWeight = NineGridFrame.MAIN - 2f * numModeWeight
    val numDotWeight = NineGridFrame.ACTION
    val numberUnifiedHost = remember { UnifiedKeyOverlayHost() }
    StudioBrushKeyboardHost(numberUnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKeyNumber(id, paint) }) {
    Column(
        modifier = Modifier.fillMaxWidth().registerUnifiedKeyOverlayHost(numberUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val sideSel = selectedTarget == "side_number"
        StudioSideBarPreview(
            symbols = SideSymbolTarget.NUMBER.resolve(inputSettings.symbolsFor(SideSymbolTarget.NUMBER)).take(4),
            selected = sideSel,
            heightDp = numRailH,
            customStyle = customStyle,
            styleKeyId = "side_number",
            isDark = isDark,
            modifier = Modifier.weight(NineGridFrame.SIDE),
        ) { paintOrSelectNumber("side_number") { selectedTarget = "side_number" } }

        Column(Modifier.weight(NineGridFrame.MAIN), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { d ->
                        StudioKeyCap(
                            label = d,
                            weight = 1f * customStyle.widthScaleFor(d),
                            selected = selectedTarget == d,
                            special = false,
                            heightDp = numRowH,
                            customStyle = customStyle,
                            styleKeyId = d,
                            isDark = isDark,
                        ) { paintOrSelectNumber(d) { selectedTarget = d } }
                    }
                }
            }
        }

        Column(Modifier.weight(NineGridFrame.ACTION), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioBoxKeyCap("⌫", selectedTarget == "delete", special = true, heightDp = numRowH, customStyle = customStyle, styleKeyId = "delete", isDark = isDark) {
                paintOrSelectNumber("delete") { selectedTarget = "delete" }
            }
            StudioBoxKeyCap(
                customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                selectedTarget == "space",
                special = false,
                heightDp = numRowH,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelectNumber("space") { selectedTarget = "space" } }
            StudioBoxKeyCap("@", selectedTarget == "at", special = false, heightDp = numRowH, customStyle = customStyle, styleKeyId = "at", isDark = isDark) {
                paintOrSelectNumber("at") { selectedTarget = "at" }
            }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // Cj 读 numberKeyboardSwapSymbolReturn；Cf 同一件事的偏好是 swapModeKeys，默认顺序为「!@#」「返回」。
        val leftPair = if (inputSettings.swapModeKeys) {
            listOf("back" to "返回", "symbol" to customStyle.resolvedSymbolLabel())
        } else {
            listOf("symbol" to customStyle.resolvedSymbolLabel(), "back" to "返回")
        }
        leftPair.forEach { (id, label) ->
            StudioKeyCap(
                label = label,
                weight = numModeWeight * customStyle.widthScaleFor(id),
                selected = selectedTarget == id,
                special = true,
                heightDp = numRowH,
                customStyle = customStyle,
                styleKeyId = id,
                isDark = isDark,
            ) { paintOrSelectNumber(id) { selectedTarget = id } }
        }
        StudioKeyCap(
            label = "0",
            weight = numZeroWeight * customStyle.widthScaleFor("0"),
            selected = selectedTarget == "0",
            special = false,
            heightDp = numRowH,
            customStyle = customStyle,
            styleKeyId = "0",
            isDark = isDark,
        ) { paintOrSelectNumber("0") { selectedTarget = "0" } }
        StudioKeyCap(
            label = ".",
            weight = numDotWeight * customStyle.widthScaleFor("period"),
            selected = selectedTarget == "period",
            special = false,
            heightDp = numRowH,
            customStyle = customStyle,
            styleKeyId = "period",
            isDark = isDark,
        ) { paintOrSelectNumber("period") { selectedTarget = "period" } }
        StudioKeyCap(
            label = "↵",
            weight = NineGridFrame.ACTION * customStyle.widthScaleFor("enter"),
            selected = selectedTarget == "enter",
            special = true,
            heightDp = numRowH,
            customStyle = customStyle,
            styleKeyId = "enter",
            isDark = isDark,
        ) { paintOrSelectNumber("enter") { selectedTarget = "enter" } }
    }
    }
    }

    if (selectedTarget == "side_number") {
        var sideSubTab by rememberSaveable { mutableIntStateOf(0) }
        StudioPanelCard(title = "数字左侧符号栏", scope = "编辑符号内容或自定义侧栏颜色与贴图", searchKeys = listOf("数字键盘左栏符号")) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = sideSubTab == 0, onClick = { sideSubTab = 0 }, label = { Text("符号编辑") })
                SettingsChoiceChip(selected = sideSubTab == 1, onClick = { sideSubTab = 1 }, label = { Text("侧栏皮肤") })
            }
            if (sideSubTab == 1) {
                PerKeySkinPanel(context, "side_number", "数字左侧符号栏", customStyle, isDark, skinBrush) { skinBrush = it }
            } else {
                SideSymbolEditor(SideSymbolTarget.NUMBER)
            }
        }
    } else {
        val targetTitle = when (selectedTarget) {
            "delete" -> "删除键"
            "space" -> "空格键"
            "at" -> "@ 键"
            "back" -> "返回键"
            "symbol" -> "!@# 符号键"
            "period" -> "小数点键"
            "enter" -> "回车键"
            else -> "数字键「$selectedTarget」"
        }
        val hasFunctionTab = selectedTarget in setOf("delete", "space", "back", "symbol", "enter")
        val effectiveSubTab = if (!hasFunctionTab && keySubTab == 0) 2 else keySubTab
        StudioPanelCard(
            title = targetTitle,
            scope = if (hasFunctionTab) "数字键盘功能与单键外观" else "数字单键尺寸圆角、皮肤与音效",
        ) {
            ScrollableRowWithHint {
                if (hasFunctionTab) {
                    SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = effectiveSubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(
                    context = context,
                    keyId = selectedTarget,
                    label = targetTitle,
                    customStyle = customStyle,
                    allowWidth = selectedTarget !in setOf("delete", "space", "at"),
                    widthDisabledHint = "数字键盘右侧功能列宽度由整列决定，不支持单键宽窄调节；可继续调节内缩与圆角。",
                )
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, selectedTarget, targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings)
                    "space" -> SpaceKeyPanel(context, inputSettings)
                    "enter" -> EnterKeyPanel(context, tick, inputSettings)
                    "back", "symbol" -> StudioSwitchRow(
                        title = "数字键盘返回键与 123 同位",
                        subtitle = "开启后数字键盘左下角依次为「!@#」「返回」，与主键盘「!@#」「123」位置一一对应",
                        checked = inputSettings.swapModeKeys,
                        searchAliases = listOf("数字键盘互换符号与返回键", "左下角互换「返回」与「!@#」"),
                    ) { enabled ->
                        updateInputPreferences(context) { p -> p.copy(layout = p.layout.copy(swapModeKeys = enabled)) }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SymbolKeyboardStudioSection(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_SYMBOL)
    var selectedTarget by rememberSaveable { mutableStateOf("back") }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if ("单键音效" in keys) {
            keySubTab = 2
        }
    }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeySymbol(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectSymbol(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeySymbol(targetStyleId, null) else onSelect()
    }

    Text(
        "符号键盘按键与底栏：点任意按键或分类栏可独立调节宽度、内缩、圆角、单键皮肤与单键音效（支持格式刷复制），点符号格可编辑常用符号与外观。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    val previewSymbols = remember(inputSettings) {
        SideSymbolTarget.COMMON.resolve(inputSettings.symbolsFor(SideSymbolTarget.COMMON)).take(12)
    }
    val rightScales = listOf("delete", "space", "symbol_lock")
        .map { customStyle.widthScaleFor(it) }
        .filter { kotlin.math.abs(it - 1f) > 0.005f }
    val rightWeight = if (rightScales.isEmpty()) 1f else rightScales.average().toFloat()

    val symbolUnifiedHost = remember { UnifiedKeyOverlayHost() }
    StudioBrushKeyboardHost(symbolUnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKeySymbol(id, paint) }) {
    Column(
        modifier = Modifier.fillMaxWidth().registerUnifiedKeyOverlayHost(symbolUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(4f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(0..3, 4..7, 8..11).forEach { range ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    range.forEach { idx ->
                        val sym = previewSymbols.getOrElse(idx) { "#" }
                        StudioKeyCap(
                            label = sym,
                            weight = 1f,
                            selected = selectedTarget == "_symbol_cell",
                            special = false,
                            heightDp = 46,
                            customStyle = customStyle,
                            styleKeyId = "_symbol_cell",
                            isDark = isDark,
                        ) { paintOrSelectSymbol("_symbol_cell") { selectedTarget = "_symbol_cell" } }
                    }
                }
            }
        }
        Column(Modifier.weight(rightWeight), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioBoxKeyCap("⌫", selectedTarget == "delete", special = true, heightDp = 46, customStyle = customStyle, styleKeyId = "delete", isDark = isDark) {
                paintOrSelectSymbol("delete") { selectedTarget = "delete" }
            }
            StudioBoxKeyCap(
                customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                selectedTarget == "space",
                special = false,
                heightDp = 46,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelectSymbol("space") { selectedTarget = "space" } }
            StudioBoxKeyCap("锁定", selectedTarget == "symbol_lock", special = false, heightDp = 46, customStyle = customStyle, styleKeyId = "symbol_lock", isDark = isDark) {
                paintOrSelectSymbol("symbol_lock") { selectedTarget = "symbol_lock" }
            }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StudioKeyCap(
            label = "中文",
            weight = 1f * customStyle.widthScaleFor("back"),
            selected = selectedTarget == "back",
            special = true,
            customStyle = customStyle,
            styleKeyId = "back",
            isDark = isDark,
        ) { paintOrSelectSymbol("back") { selectedTarget = "back" } }
        StudioKeyCap(
            label = customStyle.resolvedNumberLabel(),
            weight = 1f * customStyle.widthScaleFor("number"),
            selected = selectedTarget == "number",
            special = true,
            customStyle = customStyle,
            styleKeyId = "number",
            isDark = isDark,
        ) { paintOrSelectSymbol("number") { selectedTarget = "number" } }
        StudioKeyCap(
            label = "最近 常用 中 英",
            weight = 2f * customStyle.widthScaleFor("_symbol_category"),
            selected = selectedTarget == "_symbol_category",
            special = true,
            customStyle = customStyle,
            styleKeyId = "_symbol_category",
            isDark = isDark,
        ) { paintOrSelectSymbol("_symbol_category") { selectedTarget = "_symbol_category" } }
        StudioKeyCap(
            label = "↵",
            weight = 1f * customStyle.widthScaleFor("enter"),
            selected = selectedTarget == "enter",
            special = true,
            customStyle = customStyle,
            styleKeyId = "enter",
            isDark = isDark,
        ) { paintOrSelectSymbol("enter") { selectedTarget = "enter" } }
    }
    }
    }

    val targetTitle = when (selectedTarget) {
        "_symbol_cell" -> "符号格"
        "_symbol_category" -> "符号分类栏"
        "back" -> "返回键盘键（中文）"
        "number" -> "123 数字键"
        "delete" -> "删除键"
        "space" -> "空格键"
        "symbol_lock" -> "符号面板锁定键"
        "enter" -> "回车键"
        else -> "符号键盘按键"
    }
    if (selectedTarget == "_symbol_cell") {
        var cellSubTab by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(SettingsSearchFocus.request) {
            val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
            if ("单键音效" in keys) {
                cellSubTab = 3
            }
        }
        StudioPanelCard(title = "符号格与常用符号", scope = "编辑常用符号内容、圆角内缩、单键皮肤与单键音效", searchKeys = listOf("符号键盘底栏", "符号键盘尺寸")) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = cellSubTab == 0, onClick = { cellSubTab = 0 }, label = { Text("常用符号") })
                SettingsChoiceChip(selected = cellSubTab == 1, onClick = { cellSubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = cellSubTab == 2, onClick = { cellSubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = cellSubTab == 3, onClick = { cellSubTab = 3 }, label = { Text("单键音效") })
            }
            when (cellSubTab) {
                1 -> PerKeyGeometryPanel(
                    context = context,
                    keyId = "_symbol_cell",
                    label = targetTitle,
                    customStyle = customStyle,
                    allowWidth = false,
                    widthDisabledHint = "符号格由网格列数统一排布，不支持单格宽窄调节；可继续调节内缩与圆角。",
                )
                2 -> PerKeySkinPanel(context, "_symbol_cell", targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, "_symbol_cell", targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> SideSymbolEditor(SideSymbolTarget.COMMON)
            }
        }
    } else {
        val effectiveSubTab = keySubTab.coerceIn(0, 2)
        StudioPanelCard(
            title = targetTitle,
            scope = "符号键盘独立宽度、内缩圆角、单键皮肤与单键音效",
            searchKeys = listOf("符号键盘底栏", "符号键盘尺寸", "符号分类栏"),
        ) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键音效") })
            }
            when (effectiveSubTab) {
                0 -> PerKeyGeometryPanel(context, selectedTarget, targetTitle, customStyle)
                1 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                else -> PerKeySoundPanel(context, selectedTarget, targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StrokeKeyboardStudioSection(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_STROKE)
    // 选中的目标："side" | "stroke_h".."period" | "0" | "reset" | "delete" | "symbol" | "number" | "space" | "language" | "enter"
    var selectedTarget by rememberSaveable { mutableStateOf("stroke_h") }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if ("单键音效" in keys) {
            if (selectedTarget == "side") selectedTarget = "stroke_h"
            keySubTab = 3
        }
    }

    val strokeGrid = remember {
        listOf(
            listOf(Triple("一", "1", "stroke_h"), Triple("丨", "2", "stroke_s"), Triple("丿", "3", "stroke_p")),
            listOf(Triple("丶", "4", "stroke_n"), Triple("乛", "5", "stroke_z"), Triple("*", "6", "stroke_star")),
            listOf(Triple("分词", "7", "stroke_split"), Triple("，", "8", "comma"), Triple("。", "9", "period")),
        )
    }

    val strokeScope = rememberCoroutineScope()
    var strokeGlyphPreedit by remember(tick) { mutableStateOf(com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(context)) }
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.strokeMergeZeroIntoEnter,
            onClick = { updateInputPreferences(context) { p -> p.copy(layout = p.layout.copy(strokeMergeZeroIntoEnter = !p.strokeMergeZeroIntoEnter)) } },
            label = { Text("去掉 0 键并加高回车") },
            modifier = Modifier.settingsSearchAnchor("笔画去掉 0 键，回车加高", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = strokeGlyphPreedit,
            onClick = {
                val next = !strokeGlyphPreedit
                strokeGlyphPreedit = next
                com.kingzcheung.xime.settings.SpellingPatches.setStrokeGlyphPreedit(context, next)
                strokeScope.launch(Dispatchers.IO) { runCatching { com.kingzcheung.xime.settings.SpellingPatches.apply(context) } }
            },
            label = { Text("笔画编码显示成 一丨丿丶乛") },
            modifier = Modifier.settingsSearchAnchor("笔画编码显示成 一丨丿丶乛", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    Text(
        "点任意笔画键、左侧符号栏或功能键，直接调整尺寸圆角、单键皮肤与功能行为。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyStroke(targetId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectStroke(targetId: String) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyStroke(targetId, null) else selectedTarget = targetId
    }
    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    // 笔画键盘交互示意图（与真实 StrokeKeyboardLayout 共用 NineGridFrame 权重与合并回车骨架）
    val strokeUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val strokeUnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val strokeUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val strokePlan = remember(inputSettings.strokeMergeZeroIntoEnter, customStyle) {
        resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = inputSettings.strokeMergeZeroIntoEnter,
            symbolHidden = customStyle.isKeyHidden("symbol"),
            enterLabel = "确定",
        )
    }
    val strokeRowH = 54
    val strokeGap = 4
    StudioBrushKeyboardHost(strokeUnifiedHost, skinBrush, soundBrush, { id, paint -> applyBrushKeyStroke(id, paint) }) {
    Row(
        Modifier.fillMaxWidth().registerUnifiedKeyOverlayHost(strokeUnifiedHost),
        horizontalArrangement = Arrangement.spacedBy(strokeGap.dp),
    ) {
        // 左侧符号栏 + !@#（NineGridFrame.SIDE：隐藏符号键时侧栏占满 4 排）
        Column(Modifier.weight(strokePlan.sideWeight), verticalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
            StudioSideBarPreview(
                symbols = SideSymbolTarget.STROKE.resolve(inputSettings.symbolsFor(SideSymbolTarget.STROKE)).take(if (strokePlan.showSymbolKey) 4 else 5),
                selected = selectedTarget == "side",
                heightDp = strokePlan.heightForSpan(strokeRowH, strokeGap, strokePlan.sidePanelRowSpan),
                customStyle = customStyle,
                styleKeyId = "side_stroke",
                isDark = isDark,
                footerLabel = "侧栏",
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (skinBrush != null) {
                    applyBrushKeyStroke("side_stroke", null)
                } else {
                    selectedTarget = "side"
                }
            }
            if (strokePlan.showSymbolKey) {
                StudioBoxKeyCap(
                    label = customStyle.resolvedSymbolLabel(),
                    selected = selectedTarget == "symbol",
                    special = true,
                    heightDp = strokeRowH,
                    customStyle = customStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                ) { paintOrSelectStroke("symbol") }
            }
        }

        // 中间 3x3 笔画键 + 底排 123 / 空格 / 语言（NineGridFrame.MAIN）
        Column(Modifier.weight(strokePlan.mainWeight), verticalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
            strokeGrid.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
                    row.forEach { (label, digit, id) ->
                        val isSel = selectedTarget == id
                        val defaultBg = studioPreviewKeyBg(
                            customStyle, isDark, special = false, styleKeyId = id,
                            fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
                        val customSkin = customStyle.resolveSkinColors(id, isDark, defaultBg, defaultText)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(id, isDark), studioKeyImageBucket(id))
                        val keyImgAlpha = customStyle.resolveKeyImageAlpha(id, isDark)
                        val radius = customStyle.resolveCornerRadius(id, 8.dp)
                        val extraInset = (customStyle.geometryFor(id)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        val resolvedStrokeUnified = customStyle.previewUnifiedOverlayForKey(isDark, id, strokeUnifiedImg)
                        val isPaintedStroke = isBrushPaintedKey(id)
                        Box(
                            modifier = Modifier
                                .weight(customStyle.widthScaleFor(id).coerceAtLeast(0.45f))
                                .height(strokeRowH.dp)
                                .padding(extraInset)
                                .registerBrushKey(id),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(strokeRowH.dp)
                                    .clickable { paintOrSelectStroke(id) },
                                shape = com.kingzcheung.xime.ui.theme.keyCapShape(radius),
                                color = if (keyImg != null || resolvedStrokeUnified != null) Color.Transparent else (customSkin?.first ?: defaultBg),
                                border = when {
                                    isPaintedStroke -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                    isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else -> null
                                },
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(strokeRowH.dp)
                                        .drawKeyCapSkinImage(
                                            unifiedOverlayImage = resolvedStrokeUnified,
                                            unifiedOverlayAlpha = strokeUnifiedAlpha,
                                            singleKeyImage = keyImg,
                                            singleKeyAlpha = keyImgAlpha,
                                            singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(id, isDark, defaultBg),
                                            unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, id),
                                            singleKeyCrop = customStyle.resolveKeyImageCrop(id, isDark),
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            digit,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = (customSkin?.second ?: defaultText).copy(alpha = 0.65f),
                                            maxLines = 1,
                                        )
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = customSkin?.second ?: defaultText,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val strokeNumberHidden = customStyle.isKeyHidden("number")
            val strokeLangHidden = customStyle.isKeyHidden("language")
            val strokeSpaceWeight = (strokePlan.bottomSpaceWeight +
                (if (strokeNumberHidden) strokePlan.bottomModeWeight else 0f) +
                (if (strokeLangHidden) strokePlan.bottomLanguageWeight else 0f)) * customStyle.widthScaleFor("space")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
                if (!strokeNumberHidden) {
                    StudioKeyCap(
                        label = customStyle.resolvedNumberLabel(),
                        weight = strokePlan.bottomModeWeight * customStyle.widthScaleFor("number"),
                        selected = selectedTarget == "number",
                        special = true,
                        heightDp = strokeRowH,
                        customStyle = customStyle,
                        styleKeyId = "number",
                        isDark = isDark,
                    ) { paintOrSelectStroke("number") }
                }
                StudioKeyCap(
                    label = "空格",
                    weight = strokeSpaceWeight,
                    selected = selectedTarget == "space",
                    special = false,
                    heightDp = strokeRowH,
                    customStyle = customStyle,
                    styleKeyId = "space",
                    isDark = isDark,
                ) { paintOrSelectStroke("space") }
                if (!strokeLangHidden) {
                    StudioKeyCap(
                        label = "🌐",
                        weight = strokePlan.bottomLanguageWeight * customStyle.widthScaleFor("language"),
                        selected = selectedTarget == "language",
                        special = true,
                        heightDp = strokeRowH,
                        customStyle = customStyle,
                        styleKeyId = "language",
                        isDark = isDark,
                    ) { paintOrSelectStroke("language") }
                }
            }
        }

        // 右侧功能列：退格 / 重输 / 0(或加高回车) / 确定（NineGridFrame.ACTION）
        Column(Modifier.weight(strokePlan.actionWeight), verticalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
            strokePlan.rightSlots.forEach { slot ->
                StudioBoxKeyCap(
                    label = slot.label,
                    selected = selectedTarget == slot.keyId,
                    special = slot.special,
                    heightDp = strokePlan.heightForSpan(strokeRowH, strokeGap, slot.rowSpan),
                    customStyle = customStyle,
                    styleKeyId = slot.keyId,
                    isDark = isDark,
                ) { paintOrSelectStroke(slot.keyId) }
            }
        }
    }
    }

    val strokeHiddenKeys = listOf(
        "symbol" to customStyle.resolvedSymbolLabel(),
        "number" to customStyle.resolvedNumberLabel(),
        "language" to "语言",
    )
        .filter { (id, _) -> customStyle.isKeyHidden(id) }
    if (strokeHiddenKeys.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已隐藏键：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            strokeHiddenKeys.forEach { (id, label) ->
                SettingsChoiceChip(
                    selected = selectedTarget == id,
                    onClick = { paintOrSelectStroke(id) },
                    label = { Text(label) },
                )
            }
        }
    }

    val targetTitle = when (selectedTarget) {
        "side" -> "笔画左侧符号栏"
        "stroke_h" -> "笔画键「一」"
        "stroke_s" -> "笔画键「丨」"
        "stroke_p" -> "笔画键「丿」"
        "stroke_n" -> "笔画键「丶」"
        "stroke_z" -> "笔画键「乛」"
        "stroke_star" -> "通配键「*」"
        "stroke_split" -> "笔画「分词」键"
        "comma" -> "逗号键「，」"
        "period" -> "句号键「。」"
        "0" -> "0 / 下一项键"
        "reset" -> "重输键"
        "delete" -> "删除键"
        "symbol" -> "符号键 !@#"
        "number" -> "数字键 123"
        "space" -> "空格键"
        "language" -> "语言键"
        "enter" -> "确定 / 回车键"
        else -> "笔画按键"
    }

    if (selectedTarget == "side") {
        var strokeSideSubTab by rememberSaveable { mutableIntStateOf(0) }
        StudioPanelCard(title = "笔画左侧符号栏", scope = "编辑符号内容或自定义侧栏颜色与贴图") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = strokeSideSubTab == 0, onClick = { strokeSideSubTab = 0 }, label = { Text("符号编辑") })
                SettingsChoiceChip(selected = strokeSideSubTab == 1, onClick = { strokeSideSubTab = 1 }, label = { Text("侧栏皮肤") })
            }
            if (strokeSideSubTab == 1) {
                PerKeySkinPanel(context, "side_stroke", "笔画左侧符号栏", customStyle, isDark, skinBrush) { skinBrush = it }
            } else {
                SideSymbolEditor(SideSymbolTarget.STROKE)
            }
        }
    } else {
        val hasFunctionTab = selectedTarget in setOf("delete", "symbol", "number", "space", "language", "enter", "0")
        val effectiveSubTab = if (!hasFunctionTab && keySubTab == 0) 2 else keySubTab
        StudioPanelCard(
            title = targetTitle,
            scope = if (hasFunctionTab) "笔画键盘功能与单键外观" else "笔画单键尺寸圆角、皮肤与音效",
        ) {
            ScrollableRowWithHint {
                if (hasFunctionTab) {
                    SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = effectiveSubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(context, selectedTarget, targetTitle, customStyle)
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, selectedTarget, targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings)
                    "symbol" -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                    "number" -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                    "space" -> SpaceKeyPanel(context, inputSettings)
                    "language" -> LanguageKeyPanel(context, inputSettings, customStyle)
                    "enter" -> {
                        StudioSwitchRow(
                            "去掉 0 键并加高回车",
                            "回车占两格，0 改为回车上下滑输入",
                            inputSettings.strokeMergeZeroIntoEnter,
                        ) { updateInputPreferences(context) { p -> p.copy(layout = p.layout.copy(strokeMergeZeroIntoEnter = it)) } }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        EnterKeyPanel(context, tick, inputSettings)
                    }
                    "0" -> {
                        StudioSwitchRow(
                            "去掉 0 键并加高回车",
                            "回车占两格，0 改为回车上下滑输入",
                            inputSettings.strokeMergeZeroIntoEnter,
                        ) { updateInputPreferences(context) { p -> p.copy(layout = p.layout.copy(strokeMergeZeroIntoEnter = it)) } }
                    }
                    else -> Unit
                }
            }
        }
    }
}

