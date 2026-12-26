package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.keyDividerFrame
import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial
import com.kingzcheung.xime.ui.theme.liquidGlassCap

import android.annotation.SuppressLint
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.twotone.EmojiEmotions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.DisplayMode
import com.kingzcheung.xime.settings.ButtonLayout
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.RailKeyRole
import com.kingzcheung.xime.settings.RailSide
import com.kingzcheung.xime.settings.RailSlot
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.handwriting.HandwritingLanguages
import com.kingzcheung.xime.handwriting.HandwritingRegion
import com.kingzcheung.xime.handwriting.KeyboardHandwritingRecognizer
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker
import com.kingzcheung.xime.handwriting.OverlappedHandwritingRecognizer
import com.kingzcheung.xime.handwriting.rememberHandwritingInk
import com.kingzcheung.xime.perf.KeyboardHandwritingTrace
import com.kingzcheung.xime.settings.swipeHandlerFor
import com.kingzcheung.xime.keyboard.GestureAction

/** 半角 → 全角标点映射，中文模式下键帽显示用。提交仍走半角由 Rime 处理。 */
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.KeyboardDimensions
import com.kingzcheung.xime.util.PermissionHelper
import com.kingzcheung.xime.util.CharInfo
import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.util.SubcharHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import com.kingzcheung.xime.viewmodel.ShiftMode
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.TextUnit



@Composable
fun KeyboardLayout(
    onKeyPress: (String) -> Unit,
    viewModel: KeyboardViewModel,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    isAsciiMode: Boolean,
    modifier: Modifier = Modifier,
    /** 打字中的状态；只给 Shift 键读（Shift 键分词、「ing 放在 Shift 键上」），整块键盘不读它，免得每按一键整块重组。 */
    candidateState: androidx.compose.runtime.State<com.kingzcheung.xime.service.CandidateState>? = null,
    /**
     * 键盘手写（见 [keyboardHandwriting]）：一笔（或几笔）写完停顿后交出按时间序切好的各段候选，
     * 显示候选栏是上层的事。为 null 时键盘手写一律不开启。
     */
    onKeyboardHandwriting: ((List<OverlappedHandwritingRecognizer.Segment>) -> Unit)? = null,
    /** 边写边识别的预览：每一笔抬手先认一遍，结果先放候选栏，停顿到了再用正式结果覆盖。为 null 时不预览。 */
    onKeyboardHandwritingPreview: ((List<OverlappedHandwritingRecognizer.Segment>) -> Unit)? = null,
    /** 拼音组合中（候选区是拼音）时手写一律不接管：一开始打字，手写就不能抢走触摸。 */
    handwritingBlocked: androidx.compose.runtime.State<Boolean>? = null,
    /**
     * 空格起笔的控制器：26 键（这里）和九键各往下发一份（见 [LocalSpaceStrokeController]），
     * 笔画、假名、数字、符号页的 SpaceKeyButton 取到 null，空格照旧。
     */
    spaceStroke: SpaceStrokeController? = null,
    /**
     * 手写的区域表（键盘本体、控制行、删除键、功能键）：默认自己建一份，由这里名下的按键登记。
     * 笔画输入在键盘外沿那一层也要用同一套判起手区域，键盘层建一份传下来，两者看到的键位才是同一份。
     */
    gestureAreas: KeyboardHandwritingAreas? = null,
    /**
     * 上层清手写时自增的信号（见 KeyboardView）：队列清了候选、撤了预览，会话语迹也得一起收掉，
     * 否则下一笔会把旧笔迹整段重新认一遍。为 null 时不监听。
     */
    handwritingClearSignal: androidx.compose.runtime.State<Int>? = null,
) {
    // 配置或方案变化时，行列与间距一起更新。
    val cfgVer by KeysConfigHelper.configVersion.collectAsState()
    // Chinese layout schemas, and the arrangement English / Japanese romaji chose, share one component.
    val letterLayout = remember(cfgVer, isAsciiMode, uiState.currentSchemaId) {
        KeysConfigHelper.letterLayout(uiState.currentSchemaId, isAsciiMode)
    }
    // 日语 26 键长音 ー（「26 键 › 长音键」）：默认 L 键就是长音，键盘不变；「L 右侧单独键」在 l 后面加一个 ー 键；
    // 「代替 Shift」左下角 Shift 键点按是 ー。配置里关掉了 Shift 键（geometry.shift_key）时改放 L 右侧。
    val shiftKeyConfigured = remember(cfgVer, uiState.currentSchemaId, isAsciiMode) {
        KeysConfigHelper.letterGeometryOverride(uiState.currentSchemaId, isAsciiMode)?.shiftKeyEnabled != false
    }
    val longVowelKey = japaneseLongVowelKey(LocalKeyboardInputPreferences.current.japaneseLongVowelKey, isAsciiMode, uiState.inputProfile)
    val choonpuBesideL = longVowelKey == JapaneseLongVowelKey.SEPARATE ||
        longVowelKey == JapaneseLongVowelKey.SHIFT && !shiftKeyConfigured
    // 注音「对齐排列」（键盘布局设置，默认关）：四排注音键上下对齐，ㄦ 和删除键挪到底排（ZhuyinKeys.alignedRows）。
    val zhuyinAligned = !isAsciiMode && uiState.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ZHUYIN &&
        LocalKeyboardInputPreferences.current.zhuyinAligned
    val keyRows = remember(cfgVer, isAsciiMode, uiState.currentSchemaId, letterLayout, choonpuBesideL, zhuyinAligned) {
        (letterLayout?.typingRows() ?: KeysConfigHelper.getKeyRows(uiState.currentSchemaId, isAsciiMode))
            .let { if (choonpuBesideL) withChoonpuKey(it) else it }
            .let { if (zhuyinAligned) com.kingzcheung.xime.service.ZhuyinKeys.alignedRows(it) else it }
    }
    // Typewise honeycomb: a fourth letter row, short rows offset half a key, hexagonal letter caps.
    val honeycomb = letterLayout?.honeycomb == true
    val splitKeyboard = LocalKeyboardInputPreferences.current.splitKeyboardEnabled &&
        supportsSplitKeyboard(uiState.currentSchemaId, isAsciiMode)
    // 「邻键纠错」全拼、双拼共用（11-03 统一）：关了两边都不交键位表，引擎不纠。开着时双拼只在两个键拼不成任何音节时纠
    // （按偏成 wp 原来一个候选都没有，见 [letterNeighborsForEngine]）；「双拼邻键纠错」（默认关）再开才整串都纠。
    val doublePinyin = uiState.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
    val neighborCorrection = !isAsciiMode && LocalKeyboardInputPreferences.current.neighborCorrection
    val doublePinyinCorrection = LocalKeyboardInputPreferences.current.doublePinyinCorrection
    // 注音键帽是注音符号：按大千键码量键位（ZhuyinKeys.neighborGeometry），同样跟「邻键纠错」。
    val zhuyinNeighbors = !isAsciiMode && uiState.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ZHUYIN
    // 自建合并键布局（a、s 合一个键）：合并键上的字母也登记位置，邻键表才齐、才交给引擎（14 键用自己固定的表，不在这里）。
    val spreadMergedKeys = !isAsciiMode && letterLayout?.mergedGroups?.isNotEmpty() == true &&
        uiState.inputProfile.layout != com.kingzcheung.xime.settings.InputLayout.MERGED14
    // Shared physical frame and bottom-row spacing for 14/26 keys. The paired
    // alphabet keys still occupy their own five-column rows inside that frame.
    // （排在 geometry 前面：它在造几何时要告诉 LetterGeometry 合并键点按送整组。）
    val fourteenKey = !isAsciiMode && uiState.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
    // 落点校准的位置号：按**来源那套**的标准排布算（见 tapFieldSourcePositions），不是按当前这套的行——当前这套
    // 合并了键、换了字母排列，号都不该跟着动。配置变了（cfgVer）或者换了布局就重算，与键表一起换。
    val tapFieldPositions = remember(cfgVer, uiState.inputProfile) {
        com.kingzcheung.xime.settings.tapFieldSourcePositions(uiState.inputProfile)
    }
    val geometry = remember(cfgVer, keyRows, neighborCorrection, doublePinyin, doublePinyinCorrection, uiState.currentSchemaId, splitKeyboard,
        zhuyinNeighbors, spreadMergedKeys, fourteenKey) {
        LetterGeometry({ encoded ->
            callbacks.onLetterNeighbors?.invoke(uiState.currentSchemaId,
                // 14 键双拼照旧整串纠（以前写死的表只跟「邻键纠错」），不按「双拼邻键纠错」只纠拼不成的。
                com.kingzcheung.xime.keyboard.letterNeighborsForEngine(encoded, neighborCorrection,
                    doublePinyin && !fourteenKey, doublePinyinCorrection))
        }, when {
            zhuyinNeighbors -> com.kingzcheung.xime.service.ZhuyinKeys.neighborGeometry
            fourteenKey -> com.kingzcheung.xime.keyboard.FOURTEEN_KEY_NEIGHBORS
            else -> null
        }, spreadMergedKeys,
            mergedKeysSendGroup = fourteenKey, tapPositions = tapFieldPositions)
    }
    DisposableEffect(geometry) {
        callbacks.onLetterNeighbors?.invoke(uiState.currentSchemaId, "")
        onDispose { }
    }
    // 逗号键分词（默认关）：中文全拼、双拼时标点键多一个 ' 角标，字母键角标里的 ' 打拼音时也是分词。
    val syllableSplit = syllableSplitActive(LocalKeyboardInputPreferences.current.syllableSplitKey, isAsciiMode, uiState.inputProfile)
    // 英文和西、德、法、意语：打单词时 Shift 键写 '，点一下打撇号（what's）；没在打词时照旧是 Shift。
    val shiftApostrophe = apostropheSplitActive(LocalKeyboardInputPreferences.current.shiftSyllableSplit, isAsciiMode, uiState.inputProfile)
    // 双拼键位提示（默认关）：双拼字母键盘每个键写出 zh/ch/sh 和韵母，和双拼方案页的键位图一样。设置写的是「用双拼时，按键上
    // 显示声母和韵母」，以前 14 键和自建合并键布局不显示；现在合并键把两个字母的提示接起来写（[forKey]），字小了自动缩、分两行。
    val dpKeyHints = if (doublePinyin && !isAsciiMode &&
        LocalKeyboardInputPreferences.current.doublePinyinKeyHints) remember(uiState.currentSchemaId, cfgVer) {
        com.kingzcheung.xime.settings.DoublePinyinSchemes.find(uiState.currentSchemaId)?.let { scheme ->
            // 自带键盘的双拼（乱序十七）键帽已经写着声母（Zh、HP），提示只写韵母，不在角上再写一遍 zh。
            doublePinyinKeyHints(scheme).let { hints -> if (scheme.ownLayout == null) hints else hints.mapValues { it.value.copy(initial = null) } }
        }
    } else null
    // 「ing 放在 Shift 键上」（默认关）：第二排不补分号键（KeysConfigHelper.setSemicolonOnShift，KeyboardView 交给它），
    // 微软双拼打了声母等韵母时，左下角的 Shift 键换成 ing（SemicolonShiftKey）。
    val semicolonOnShift = LocalKeyboardInputPreferences.current.doublePinyinSemicolonOnShift
    val schemeUsesSemicolon = remember(uiState.currentSchemaId, cfgVer) {
        com.kingzcheung.xime.settings.DoublePinyinSchemes.find(uiState.currentSchemaId)?.usesSemicolon == true
    }
    // 注音（大千）：11 列，下面三行 10 键缩进半键，没有 Shift，删除键在第四行末尾。
    val zhuyin = !isAsciiMode && uiState.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ZHUYIN
    // 数字行（默认关）：字母上方一排，键和顺序在「按键符号 → 数字行」里改；注音不加（见 [numberRowShown]）。
    val numberRowPrefs = LocalKeyboardInputPreferences.current
    val numberKeys = remember(numberRowPrefs.numberRow, zhuyin, numberRowPrefs.sideSymbols) {
        if (numberRowShown(numberRowPrefs.numberRow, zhuyin)) numberRowPrefs.numberRowKeys() else emptyList()
    }
    val numberRowWeight = if (numberKeys.isEmpty()) 0f else numberRowHeightWeight(numberRowPrefs.numberRowFullHeight)
    val metricContext = LocalContext.current
    val metricDisplay = LocalView.current.display
    val metricConfiguration = LocalConfiguration.current
    val pixelsPerDp = LocalDensity.current.density
    val physicalTargetCellDp = remember(metricContext, metricDisplay, metricConfiguration, pixelsPerDp) {
        keyboardPhysicalMetrics(metricContext, metricDisplay, pixelsPerDp)
            ?.dpFromMillimeters(CALIBRATED_QWERTY_PITCH_MM)
    }
    // 分体 = 正常 26 键 + 每行中线处同宽的一条缝：错位、键宽、按键功能都与正常键盘一致。
    val splitGap = LocalSplitKeyboardGap.current
    val splitGapSetting = LocalSplitGapPreview.current?.value ?: LocalKeyboardInputPreferences.current.let {
        if (metricConfiguration.screenWidthDp > metricConfiguration.screenHeightDp) it.splitGapLandscape else it.splitGapPortrait
    }
    val splitOuterDp = splitOuterSetting(LocalSplitOuterPreview.current?.value, LocalKeyboardInputPreferences.current.let {
        if (metricConfiguration.screenWidthDp > metricConfiguration.screenHeightDp) it.splitOuterLandscape else it.splitOuterPortrait
    })
    // 键盘区在窗口里的左边（px）：折叠屏上要知道折痕落在键盘的哪里。
    var splitAreaLeftPx by remember { mutableStateOf(Float.NaN) }
    BoxWithConstraints(modifier.then(if (splitKeyboard && splitGap != null)
        Modifier.onGloballyPositioned { splitGap.reportAreaTop(it.boundsInWindow().top) } else Modifier)
        .then(if (splitKeyboard) Modifier.onGloballyPositioned {
            val left = it.boundsInWindow().left
            if (left != splitAreaLeftPx) splitAreaLeftPx = left
        } else Modifier)) {
    val splitGutterDp = SplitKeyboardGeometry.gutterDp(uiState.isFloatingMode)
    val keyboardHeight = maxHeight
    // 折叠屏内屏（竖折痕从键盘中间过，12-04 他转来的三星内屏截图）：两半各自居中在折痕两边那块屏，外侧留白，
    // 键大小和不留白时一样，只是挪到那块屏中间。还没量到位置时按键盘在窗口里居中算（固定分体本来就铺满居中）。
    val foldPanels = if (!splitKeyboard) null else KeyboardFoldState.fold?.let { fold ->
        val areaLeft = if (splitAreaLeftPx.isNaN()) (fold.windowWidth - maxWidth.value) / 2f else splitAreaLeftPx / pixelsPerDp
        FoldKeyboardGeometry.splitPanels(fold, areaLeft, areaLeft + maxWidth.value)
    }
    val baseSplitGapFraction = if (splitKeyboard) SplitKeyboardGeometry.resolvedGap(
        splitGapSetting, maxWidth.value, splitGutterDp, physicalTargetCellDp, foldPanels) else 0f
    // 外侧留白：用户拖过外侧边就按他拖的（0 = 贴边，任何屏都一样）；没拖过时平常贴边，折叠屏内屏居中在折痕两边。
    val splitPlacement = if (!splitKeyboard) null else SplitPlacement.resolve(maxWidth.value, baseSplitGapFraction,
        splitGutterDp, foldPanels, splitOuterDp)
    val foldSides = splitPlacement?.takeIf { it.hasSides }?.sides
    val splitAreaWidth = splitPlacement?.areaWidth(maxWidth.value) ?: maxWidth.value
    val splitGapFraction = splitPlacement?.gapFraction ?: baseSplitGapFraction
    val splitGapDp = (splitGapFraction * splitAreaWidth).dp
    // 工具栏、候选栏也只排在两半上面，不排到外侧留白里。只有分体排键的这一份写；退场时只清自己写的（[SplitKeyboardGap.releaseOuter]）。
    if (splitGap != null && splitKeyboard) {
        val outer = foldSides?.takeUnless { splitAreaLeftPx.isNaN() }?.let { (left, right) ->
            (splitAreaLeftPx + left * pixelsPerDp) to (splitAreaLeftPx + (maxWidth.value - right) * pixelsPerDp)
        }
        val outerOwner = remember { Any() }
        androidx.compose.runtime.SideEffect { splitGap.updateOuter(outerOwner, outer) }
        DisposableEffect(splitGap) { onDispose { splitGap.releaseOuter(outerOwner) } }
    }
    // 「中文键盘字母显示大写」：键盘里读 uppercaseKeyLabels 的地方（26 键三种行、14 键左右滑提示）按当前语言取值，只用于显示，不保存。
    val keyLabelPrefs = LocalKeyboardInputPreferences.current.let {
        it.copy(appearance = it.appearance.copy(uppercaseKeyLabels = letterLabelsUppercase(it, isAsciiMode, uiState.inputProfile)))
    }
    // 分体两半贴住左右边：不套用居中的键宽上限。
    CompositionLocalProvider(LocalKeyboardExplicitWidth provides (LocalKeyboardExplicitWidth.current || splitKeyboard),
        LocalDoublePinyinKeyHints provides dpKeyHints, LocalKeyboardInputPreferences provides keyLabelPrefs,
        LocalSpaceStrokeController provides spaceStroke) {
    KeyboardKeySpacingScope(Modifier.fillMaxSize().then(foldSides?.let { (left, right) ->
            Modifier.absolutePadding(left = left.dp, right = right.dp) } ?: Modifier),
        columns = letterBodyColumns(letterLayout, keyRows, fourteenKey),
        // 数字行和字母行共用键盘高度：多一排就按多出的份数算每排高度，键高与纵缝跟着变。
        rows = letterBodyBaseRowUnits(letterLayout) + numberRowWeight,
        widthFraction = if (splitKeyboard) SplitKeyboardGeometry.keyWidthFraction(
            splitAreaWidth, splitGapFraction, splitGutterDp) else 1f,
        policy = letterBodyVisualPolicy(letterLayout),
        allowShrink = uiState.isFloatingMode,
        applyGutter = true,
        growthSpacing = KeysConfigHelper.getKeyboardKeyConfig().spacingFor("qwerty"),
        // 分体两半贴边、中缝按 8dp 外边距算（SplitKeyboardGeometry.gutterDp），加宽按键不改分体。
        widenKeys = LocalKeyboardInputPreferences.current.wideKeys && !splitKeyboard,
    ) { bodyModifier ->
    val splitCellDp = LocalKeyboardKeyVisualMetrics.current.cellWidthDp
    val middleRowHasTenUnits = keyRows.getOrNull(1)?.sumOf { it.length } == 10
    val letterRowGeometry = standardLetterRowGeometry(
        keyRows = keyRows,
        cellWidthDp = splitCellDp,
        hasCustomLayout = letterLayout != null,
        isSplit = false,
        physicalTargetCellDp = physicalTargetCellDp,
        stagger = if (middleRowHasTenUnits) 0f else LocalKeyboardInputPreferences.current.let {
            resolvedQwertyStagger(it.qwertyStagger, it.qwertyStaggerCustom, splitCellDp, physicalTargetCellDp)
        },
    )
    // xime.custom.yaml keyboard.<section>.geometry：第二行缩进、删除键份数、Shift 开关和份数，写了哪项换哪项。
    // 方案换用应用内自定义布局时同样生效。
    val geometryOverride = remember(cfgVer, uiState.currentSchemaId, isAsciiMode) {
        KeysConfigHelper.letterGeometryOverride(uiState.currentSchemaId, isAsciiMode)
    }
    val overrideRowInset = geometryOverride?.middleRowInset?.let { cells ->
        (cells * firstRowCellDp(splitCellDp, letterKeyboardColumns(keyRows, fourteenKey),
            keyRows.firstOrNull().orEmpty(), weighted = fourteenKey || letterLayout != null)).dp
    }
    val standardRowInset = overrideRowInset ?: letterRowGeometry?.middleRowInsetDp?.dp
    // geometry.shift_key：关掉时第三行不放 Shift（份数按 0 算），写了 weight 按它；默认照旧。
    val shiftKeyShown = geometryOverride?.shiftKeyEnabled != false
    val frameSideKeyWeight = letterRowGeometry?.outerKeyWeight ?: 1.4f
    val letterSideKeyWeight = if (!shiftKeyShown) 0f else geometryOverride?.shiftKeyWeight ?: frameSideKeyWeight
    val splitWeighted = letterLayout != null || fourteenKey
    val baseRow1 = keyRows.getOrElse(1) { listOf("a", "s", "d", "f", "g", "h", "j", "k", "l") }
    val splitRow1InsetDp = standardRowInset
        ?: if ((if (splitWeighted) baseRow1.sumOf { it.length } else baseRow1.size) > 9) 0.dp else 16.dp
    // 14 键分体：跨中线的双字母键拆成两个单字母键，其余行与键不变。
    val pairedRows = if (splitKeyboard && fourteenKey && keyRows.size >= 3) listOf(
        SplitKeyboardGeometry.splitStraddlingPairs(keyRows[0], 0f),
        SplitKeyboardGeometry.splitStraddlingPairs(keyRows[1], splitRow1InsetDp.value / splitCellDp.coerceAtLeast(1f)),
        SplitKeyboardGeometry.splitStraddlingPairs(keyRows[2], letterSideKeyWeight),
    ) + keyRows.drop(3) else keyRows
    // 按住 !@# 当 Ctrl：俄、韩语键盘的字母键按位置发 26 键同一格的 Ctrl+字母（用户 11-17）。
    // 键区节点跨方案、中英切换保留：换新的 shiftSlideTargets 不等布局回调就知道键区在哪（用户 12-07 拖线没了）。
    val keyboardArea = remember { KeyboardArea() }
    val shiftSlideTargets = remember(uiState.currentSchemaId, isAsciiMode) {
        ShiftSlideTargets(ctrlLetterOf = KeysConfigHelper::ctrlLetter, area = keyboardArea)
    }
    val dragSpace = LocalKeyDragSpace.current
    val shiftMode by viewModel.shiftMode.collectAsStateWithLifecycle()
    // 14 键按住 Shift 拖动时，双字母键拆回单字母键，键帽显示手指实际停的那个字母；松开 Shift 恢复（用户 10-21）。
    // 按住符号键当 Ctrl 时同样拆开，每个字母各显示自己的快捷键（用户 10-24）；和键面一起等按满时限或拖出才拆，点一下开符号不闪（10-31）。
    // Shift 亮着（单次、锁定、按住）时也拆开：大写只能是一个确定的字母，点哪个出哪个，bn 不再只出 B（10-27）。
    // 按字母数定宽，拆开后每个字母的位置和宽度不变。
    // 自建布局的合并键（we、rt）按住 Ctrl 或 Shift 拖动时同样拆开，各显示自己的快捷键（用户 11-17）；大写不拆，点按照旧。
    // 分体时左右两半按合并键的格数切，拆开会挪动切点，先不拆。
    val customPairs = letterLayout != null && !honeycomb && !splitKeyboard && letterLayout.mergedGroups.isNotEmpty() &&
        (shiftSlideTargets.dragging || shiftSlideTargets.ctrlFaces)
    val renderRows = if (customPairs || fourteenKey && (shiftSlideTargets.dragging || shiftSlideTargets.ctrlFaces || shiftMode.isShifted)) pairedRows.mapIndexed { index, row ->
        if (index > 2) row else row.flatMap { key ->
            if (key.length == 2 && key.all { it.lowercaseChar() in 'a'..'z' }) listOf(key.take(1), key.drop(1)) else listOf(key)
        }
    } else pairedRows
    // 导入的键盘把下滑标签写成长助记（乱序十七的 "a ia ua"）：整块键盘的下滑标签改写在键底部一行，见 [LocalLongSwipeDownLabels]。
    val longSwipeDownLabels = remember(cfgVer, isAsciiMode, uiState.currentSchemaId, keyRows) {
        KeysConfigHelper.hasLongSwipeDownLabels(keyRows, isAsciiMode)
    }
    // 「合并键均匀排布」：自建字母排列和 14 键（默认关）；分体按 26 键中线拆左右，仍严格对齐。
    val evenMergedKeys = (letterLayout != null || fourteenKey) && !splitKeyboard &&
        LocalKeyboardInputPreferences.current.evenMergedKeys
    val splitRow0 = renderRows.getOrElse(0) { listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p") }
    val splitRow1 = renderRows.getOrElse(1) { listOf("a", "s", "d", "f", "g", "h", "j", "k", "l") }
    val splitRow2 = renderRows.getOrElse(2) { listOf("z", "x", "c", "v", "b", "n", "m") }
    val isShifted = shiftMode.isShifted

    val context = LocalContext.current
    val kbColors = KeysConfigHelper.getKeyboardColors()
    val longToColor: (Long) -> Color = { if (it > 0xFFFFFF) Color(it) else Color(0xFF000000 or it) }
    val activePalette = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current
    val keyboardBackgroundColor = activePalette?.background
        ?: KeyboardThemes.getKeyboardBackgroundColor(uiState.themeId, uiState.isDarkTheme)
    val themeScheme = KeyboardThemes.getRenderingScheme(uiState.themeId)
    val themeSpecialKeyColor = activePalette?.function
        ?: KeyboardThemes.getSpecialKeyColor(uiState.themeId, uiState.isDarkTheme)
    val specialKeyBackgroundColor = activePalette?.function ?: com.kingzcheung.xime.ui.theme.resolvedSpecialKeyColor(
        themeScheme, uiState.isDarkTheme,
        (if (uiState.isDarkTheme) kbColors.specialKeyBgColorDark else kbColors.specialKeyBgColor)?.let(longToColor)
    )
    val specialKeyTextColor = activePalette?.functionText ?: if (uiState.isDarkTheme) Color.White
        else KeyboardThemes.getSpecialKeyTextColor(uiState.themeId, false)
    val kbShadow = KeysConfigHelper.getKeyboardShadow()
    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    val isDarkTheme = uiState.isDarkTheme
    val isVoiceMode = uiState.isVoiceMode
    val isVoiceSticky = uiState.voiceSticky
    // 逗号键分词开着时，角标上屏的 ' 改走按键：打拼音时是分词，没在打拼音时照旧上屏 '。关着时原样不动。
    val onCommitText: ((String) -> Unit)? = remember<((String) -> Unit)?>(callbacks.onCommitText, onKeyPress, syllableSplit) {
        val commit = callbacks.onCommitText
        if (!syllableSplit || commit == null) commit
        else { text: String -> if (cornerTypesSeparator(true, text)) onKeyPress(SYLLABLE_SEPARATOR) else commit(text) }
    }
    // 手势动作这条回调会传进行级容器（[KeyboardRowWithConfig] 的 BoxWithConstraints 子组合拿参数的
    // 身份当内容身份），每次重组新建的 lambda 会让整行重建。
    // 身份用 remember 稳住，逻辑放 rememberUpdatedState 里逐次换成最新那份：内层现读 uiState、viewModel、
    // callbacks，调用时取到的仍是当时的实现，与原来内联写法的行为一致。
    val currentOnGestureActionState = rememberUpdatedState<(GestureAction, String) -> Unit> { action, value ->
        when (action) {
            GestureAction.SWITCH_ROUTE -> {
                com.kingzcheung.xime.keyboard.switchRouteOverlay(value)?.let { viewModel.showOverlay(it) }
            }
            GestureAction.TOGGLE_ASCII -> {
                FileLogger.i("XimeKeyboard", "earth key toggle_ascii tapped, ui ascii=${uiState.isAsciiMode}")
                viewModel.resetShift()
                callbacks.onKeyPress("ime_switch", uiState.isAsciiMode)
            }
            GestureAction.DELETE -> {
                callbacks.onKeyPress("delete", false)
            }
            GestureAction.TOGGLE_SYMBOLS -> {
                callbacks.onKeyPress("mode_change", false)
            }
            GestureAction.TOGGLE_SHIFT -> {
                viewModel.toggleShift()
            }
            else -> callbacks.onGestureAction?.invoke(action, value) ?: Unit
        }
    }
    val swipeUpHintsEnabledState = remember {
        mutableStateOf(
            SettingsPreferences.isSwipeUpHintsEnabled(
                context
            )
        )
    }
    var swipeUpHintsEnabled by swipeUpHintsEnabledState
    val swipeDownHintsEnabledState = remember {
        mutableStateOf(
            SettingsPreferences.isSwipeDownHintsEnabled(
                context
            )
        )
    }
    var swipeDownHintsEnabled by swipeDownHintsEnabledState

    // 监听设置变化
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                when (key) {
                    SettingsPreferences.KEY_SWIPE_UP_HINTS_ENABLED ->
                        swipeUpHintsEnabled = SettingsPreferences.isSwipeUpHintsEnabled(context)

                    SettingsPreferences.KEY_SWIPE_DOWN_HINTS_ENABLED ->
                        swipeDownHintsEnabled = SettingsPreferences.isSwipeDownHintsEnabled(context)
                }
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(Unit) {
        SubcharHelper.init(context)
    }

    val swipeBubble = rememberSwipeBubbleController()
    val keyboardBoundsState = remember { mutableStateOf(Rect(0f, 0f, 0f, 0f)) }
    var keyboardBounds by keyboardBoundsState
    val liveKeyboardBounds = remember { LiveBounds() }
    // 键盘手写要的三个区域（键盘根节点、控制行、删除键）的布局坐标。
    // 不用 mutableStateOf 存 LayoutCoordinates：每次布局都是新对象，写进 state 会让整块键盘每次布局都重组一轮。
    // 判定在 pointerInput 里按需读，只需要拿到"最新那个对象"，不需要触发重组。
    // 区域表：键盘层传下来一份就用它（笔画输入也要看同一份），否则自己建一份。
    val ownHandwritingAreas = remember { KeyboardHandwritingAreas() }
    val handwritingAreas = gestureAreas ?: ownHandwritingAreas
    // 字母键自己登记的上下滑目标（矩形 + 已算好的闭包），键盘手写挂起超时时按按下点查这张表代发下滑。
    val longPressMenuKeyboard: () -> Rect = remember(liveKeyboardBounds) { { liveKeyboardBounds.current(keyboardBounds, "keyboard") } }
    // 键盘手写（默认关）：整个字母键盘都能写字，字母键照旧点按。
    // 判定看 KeyboardHandwritingTracker，识别看 KeyboardHandwritingRecognizer，挂载看 [keyboardHandwriting]。
    val handwritingPrefs = LocalKeyboardInputPreferences.current
    // 「跟随主题」的墨色走项目里那条推导，背景用键盘自己的底色（不是键帽颜色）。这一句不能挪进条件分支：
    // 无论用户选没选颜色都要执行，否则组合顺序会随开关变化。
    val themeHandwritingInkColor = rememberHandwritingInk(keyboardBackgroundColor)
    // 能用手写模型的语言；中文、英文、日语都能，下面再把日语排除（这一版的识别入口不含假名模板）。
    val handwritingRecognitionLanguage =
        HandwritingLanguages.recognitionLanguageForKeyboard(uiState.inputProfile.language)
    // 书写区就是全部按键：26 键及其变体、14 键、17/18 键与自建合并键都能手写，
    // 布局能不能用由能力表（LayoutFeature.KEYBOARD_HANDWRITING）判断，不再按布局种类排除。
    // 另外还要：开关开着、上层真给了回调（否则认出来也没地方送）、语言能识别且不是日语。
    val keyboardHandwritingOn = handwritingPrefs.keyboardHandwriting &&
        onKeyboardHandwriting != null &&
        handwritingRecognitionLanguage != null &&
        handwritingRecognitionLanguage != InputLanguage.JAPANESE &&
        com.kingzcheung.xime.settings.LayoutFeatures.supports(
            com.kingzcheung.xime.settings.LayoutFeature.KEYBOARD_HANDWRITING, uiState.inputProfile)
    val handwritingScope = rememberCoroutineScope()
    val handwritingPauseMs = handwritingPrefs.handwritingPauseSeconds
    val handwritingContext = LocalContext.current.applicationContext
    val handwritingRecognizer = remember(handwritingRecognitionLanguage, handwritingContext) {
        handwritingRecognitionLanguage?.let { KeyboardHandwritingRecognizer(handwritingContext, it) }
    }
    // 回调每次重组都可能是新的 lambda，会话却活得比一次重组长：用 rememberUpdatedState 包一道，免得把旧回调封存进去。
    val currentOnKeyboardHandwriting by rememberUpdatedState(onKeyboardHandwriting)
    val currentOnKeyboardHandwritingPreview by rememberUpdatedState(onKeyboardHandwritingPreview)
    val currentOnKeyPress by rememberUpdatedState(onKeyPress)
    // 边写边识别的开关也现读：会话比一次重组长，remember 块里捕到的是旧值。
    val recognizeWhileWriting by rememberUpdatedState(handwritingPrefs.handwritingRecognizeWhileWriting)
    val keyboardHandwritingSession = remember(handwritingScope, keyboardHandwritingOn, handwritingRecognizer, handwritingPauseMs) {
        val recognizer = handwritingRecognizer
        if (!keyboardHandwritingOn || recognizer == null) null else HandwritingInputSession(
            handwritingScope,
            { (handwritingPauseMs * 1000).toLong() },
            recognize = { strokes ->
                recognizer.recognize(strokes, (handwritingPauseMs * 1000).toLong())
            },
            onNewCharacter = {
                // 落笔就先把模型加载上（已加载时只是两次判断），照手写页的做法（见 HandwritingKeyboardLayout）：
                // 键盘收起后模型会卸载，等停顿到了再在识别里现加载要等几秒。
                val language = handwritingRecognitionLanguage
                if (language != null) handwritingScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    com.kingzcheung.xime.handwriting.HandwritingEngine.warmUp(handwritingContext, language)
                }
            },
            onRecognition = { segments -> currentOnKeyboardHandwriting?.invoke(segments) },
            onKey = { key -> currentOnKeyPress(key) },
            // 边写边识别只给中文：英文要按停顿分词（有状态），不能提前认。
            recognizeEarly = {
                recognizeWhileWriting && handwritingRecognitionLanguage == InputLanguage.CHINESE
            },
            onPreview = { segments -> currentOnKeyboardHandwritingPreview?.invoke(segments) },
        )
    }
    val handwritingDensity = LocalDensity.current
    val keyboardHandwritingTracker = remember(keyboardHandwritingOn, handwritingDensity) {
        if (!keyboardHandwritingOn) null else KeyboardHandwritingTracker(
            config = KeyboardHandwritingTracker.Config(
                letterThresholdDp = 40f,
                judgeWindowMs = 300L,
            ),
            density = handwritingDensity,
            // 键高每次判定现读：取键盘上各字母键高的中位数，和滑行量键高的做法一致。
            // 换布局、缩放、悬浮键盘时跟着实际键高走，不用固定 dp。
            keyHeightPx = {
                geometry.snapshot().values.map { it.height }.sorted()
                    .let { it.getOrNull(it.size / 2) } ?: 0f
            },
            writingArea = { _, _ -> true },
            // 每次 down 现读一遍矩形：矩形对象换新（布局、旋转、换布局）后不必重建 tracker。
            // 拼音组合中一律按“删除键”处理：不接管、整笔归按键，与删除键同一条“永不起笔”通路。
            regionAt = { x, y ->
                if (handwritingBlocked?.value == true) HandwritingRegion.DELETE_KEY
                else keyboardHandwritingRegionAt(handwritingAreas, x, y)
            },
        )
    }
    // 换输入框：旧框里的笔迹不该留在新框上，判定状态也要回到 Idle，
    // 否则新框第一次点按会被当成会话中的笔画吞掉。
    val handwritingInputGeneration = uiState.inputSessionId
    LaunchedEffect(handwritingInputGeneration) {
        keyboardHandwritingSession?.clear("input_session")
        keyboardHandwritingTracker?.endSession()
    }
    // 上层清了手写（撤预览、确认上屏、切面板…）时会话跟着收掉：只在队列里清是不够的，
    // 会话语迹还在，下一笔会把旧笔迹整段重新认一遍。
    // 信号与两个对象一起做 key：会话被重建时这段重订阅，又从一个值开始，不会误清一次。
    val handwritingClearState = handwritingClearSignal
    if (handwritingClearState != null) {
        LaunchedEffect(handwritingClearState, keyboardHandwritingSession, keyboardHandwritingTracker) {
            // 快照流一开始先交当前值，那只是“订阅上了”，不是一次“清手写”：跳过。
            var subscribed = false
            androidx.compose.runtime.snapshotFlow { handwritingClearState.value }.collect {
                if (subscribed) {
                    keyboardHandwritingSession?.clear("discard")
                    keyboardHandwritingTracker?.endSession()
                }
                subscribed = true
            }
        }
    }
    // 一开始拼音就收尾：正在写的字不再等识别，判定回到 Idle，免得拼音上屏后手写又接上。
    // 反过来，组合结束那一刻（候选上屏、或拼音被打空）开 200ms 的手写抑制：这一瞬间手指在键盘上轻蹭一下，
    // 不该被当成一个字的首笔（用户 12-02）。时间基准用 uptimeMillis，与触摸事件的 eventTime 一致。
    var wasComposing by remember { mutableStateOf(false) }
    // key 只放状态对象本身，**不放它的值**。在组合期读取 `.value` 会让整块键盘（含三十三个键）
    // 订阅「是否正在组合」，而输入从无到有那一刻它翻一下，33 个键全部重算一遍（真机实测 25–35 ms）。
    // 值放到快照流里读：只在真的变化时跑这里，不进组合，也就不会把键带上。
    LaunchedEffect(handwritingBlocked) {
        androidx.compose.runtime.snapshotFlow { handwritingBlocked?.value == true }.collect { composing ->
            if (composing) {
                keyboardHandwritingSession?.clear("composition")
                keyboardHandwritingTracker?.endSession()
            } else if (wasComposing) {
                // 只认“从组合中回到非组合”这个下降沿：首次进入组合、本来就不在组合中时不开抑制。
                keyboardHandwritingTracker?.suppressAfterInput(SystemClock.uptimeMillis())
            }
            wasComposing = composing
        }
    }
    // 识别完（或没认出）再过一会儿结束会话：中间接着写仍算同一次手写，超过时限后再落笔重新按首笔判定。
    // 带上输入框那一代：换框时这段延迟跟着作废重来，不会在新框的第一笔上把会话掐掉。
    KeyboardHandwritingSessionEnd(keyboardHandwritingSession, keyboardHandwritingTracker, handwritingInputGeneration)
    // 布局被换掉（切到手写页、换布局、开关手写）时会话跟着被销毁，没有任何 clear 会被调到。
    // 诊断探针在这里补一条，否则日志里看到会话凭空消失。
    DisposableEffect(keyboardHandwritingSession) {
        onDispose {
            val session = keyboardHandwritingSession
            if (session != null && KeyboardHandwritingTrace.ENABLED) {
                KeyboardHandwritingTrace.sessionEnd("dispose", session.strokes.size)
            }
        }
    }
    // 滑行：英文 26 键出整词（「滑行输入」）；中文全拼、双拼 26 键（含分体、自定义字母排列）出一个词的编码交给 Rime
    // （「中文滑行输入」，单独的开关，默认关）。整键盘滑动移动光标与其冲突时让位。
    // 角标照常按两个角标提示开关显示，滑行不改它（用户 10-31：不能改他的习惯）。
    val glidePrefs = LocalKeyboardInputPreferences.current
    val glideProfile = uiState.inputProfile
    // 合并键布局（14 键、自建合并键）的字母键左右滑已经选字母，不再滑行。
    val mergedLetterLayout = letterSwipeAvailable(fourteenKey, letterLayout?.mergedGroups?.isNotEmpty() == true)
    // 导入的自定义编码方案在「滑行输入」里给它选了全拼或某套双拼时也滑行（#303）。
    val chineseGlideEncoding = if (isAsciiMode || mergedLetterLayout || !glidePrefs.chineseGlideActive) null else
        com.kingzcheung.xime.glide.chineseGlideEncoding(glideProfile, uiState.currentSchemaId, glidePrefs.externalGlideEncodings)
    val chineseGlide = chineseGlideEncoding != null
    val englishGlide = isAsciiMode && !mergedLetterLayout && !zhuyinNeighbors &&
        glidePrefs.englishGlideActive && callbacks.onGlideWord != null
    // 拆字模式的状态：candidateState 不能在组合里逐值读（见参数注释），这里只抽一个布尔值——
    // 只有进/出拆字模式时它才变，候选怎样刷新都不会惊动整块键盘。
    val radicalGlideActiveState = remember(candidateState) {
        androidx.compose.runtime.derivedStateOf { candidateState?.value?.isRadicalLookup == true }
    }
    val radicalGlideActive by radicalGlideActiveState
    // 抬手那一层现读（见 onGlideTrace / onGlideProgress）：在组合外读，不上订阅。
    val radicalGlideOn: () -> Boolean = { radicalGlideActive }
    val glideEnabled = (englishGlide || chineseGlide && callbacks.onGlideCode != null ||
        // 拆字模式自成一条：部件码不进 Rime，与上面两条拼音、英文滑行无关。
        // 进来的多是九键、14 键用户（键盘被临时换成 26 键），方案还是原来那个，
        // 上面两条都不成立，不单开这一条就根本没有轨迹可接。
        radicalGlideActive && callbacks.onRadicalGlideCode != null) &&
        !(isVoiceMode && !isVoiceSticky) &&
        // 与键盘手写互斥：两者都读字母区的整条轨迹，同时开着会抢同一笔。
        !keyboardHandwritingOn
    val glideTrail = remember { GlideTrail() }
    val glideScope = rememberCoroutineScope()
    val glideContext = LocalContext.current.applicationContext
    // 实时预览（「滑行时实时显示词」，默认关）：手指移动中每隔 [GLIDE_PREVIEW_INTERVAL_MS] 在后台按当前整条轨迹识别一次，
    // 写出现在抬手会出的词；同一时间只算一个，抬手时作废没算完的，不拖慢抬手后的识别。
    val glidePreviewOn = glideEnabled && glidePrefs.glidePreview
    val glidePreview = remember { GlidePreviewJob() }
    val onGlideProgress: ((() -> GlideTrace) -> Unit)? = if (!glidePreviewOn) null else progress@{ points ->
        // 拆字模式没有滑行预览（抬手才结算）：拼音/英文的预览一条都不开，也不往候选栏写。
        if (radicalGlideOn()) return@progress
        val gesture = glideTrail.gesture
        if (glidePreview.gesture != gesture) {
            glidePreview.start(gesture)
            glidePreview.english = if (chineseGlide) null else runCatching { callbacks.glidePreviewer?.invoke() }.getOrNull()
            glidePreview.left = if (chineseGlide) runCatching { callbacks.compositionLeftContext() }.getOrNull() else null
        }
        glidePreview.points = points
        if (glidePreview.job?.isActive == true) { glidePreview.moved = true; return@progress }
        val chinese = chineseGlide
        val doublePinyin = if (chinese) chineseGlideEncoding?.doublePinyin else null
        val english = glidePreview.english
        val left = glidePreview.left
        val shift = viewModel.shiftMode.value
        val case: (String) -> String = { word -> com.kingzcheung.xime.glide.glideCased(word, shift.isShifted,
            shift == com.kingzcheung.xime.viewmodel.ShiftMode.CAPS) }
        glidePreview.job = glideScope.launch {
            do {
                glidePreview.moved = false
                val keys = geometry.snapshot()
                val traced = glidePreview.points?.invoke() ?: break
                val xs = traced.xs
                val ys = traced.ys
                val ts = traced.ts
                if (keys.size < 26) break
                // 弧长与点数防抖：保持 60ms 调度节奏不变，仅在手指抖动或轨迹未前进时跳过冗余解码。
                if (!glidePreview.needsDecode(xs, ys, ts)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.delay(GLIDE_PREVIEW_INTERVAL_MS) }
                    continue
                }
                val preview = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching {
                        val keyboard = com.kingzcheung.xime.glide.GlideLexicon.keyboard(keys)
                        if (chinese) {
                            // 有上文走预览入口：候选上限、束宽、时间预算都按预览档位，也不裁尾。
                            (if (left.isNullOrEmpty()) com.kingzcheung.xime.glide.GlideLexicon.chineseDecoder(glideContext, keyboard, doublePinyin).decode(xs, ys, limit = 1)
                            else com.kingzcheung.xime.glide.GlideLexicon.decodePreview(glideContext, keyboard, doublePinyin, xs, ys, left))
                                .firstOrNull()?.word?.let { it to null }
                        } else {
                            val candidates = com.kingzcheung.xime.glide.GlideLexicon.decoder(glideContext, keyboard).decode(xs, ys)
                            if (candidates.isEmpty()) null else {
                                val shown = english?.invoke(candidates, case) ?: GlideEnglishPreview(case(candidates.first().word),
                                    candidates.map { case(it.word) })
                                null to shown
                            }
                        }
                    }.getOrNull()
                }
                // 抬手或已经开始下一笔：这次的结果不再显示。
                if (glideTrail.gesture != gesture || glideTrail.points.isEmpty()) break
                if (chinese) callbacks.onGlidePreviewCode?.invoke(preview?.first.orEmpty(), uiState.inputSessionId, gesture)
                else preview?.second?.let { callbacks.onGlideEnglishPreview?.invoke(it, uiState.inputSessionId) }
                // 歇一会儿再看手指有没有动，限制识别频率（在后台计时，不占主线程）。
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.delay(GLIDE_PREVIEW_INTERVAL_MS) }
            } while (glidePreview.moved)
        }
    }
    // 拆字模式抬手结算（本单不做滑行过程中的预览）：轨迹 → 当前键位上的字母串 → 交给拆字控制器。
    // 不经过拼音/英文那两条：部件码没有音节也没词表，借任何一条都会被改成别的词。
    val onRadicalGlideTrace: (FloatArray, FloatArray) -> Unit = radicalTrace@{ xs, ys ->
        glidePreview.stop()
        val keys = geometry.snapshot()
        // 键位一个都拿不到（重建中）就算了：没有键心就分不出点落在哪。
        if (keys.isEmpty()) return@radicalTrace
        // 输入框归属在抬手时定下，与中文/英文滑行同一个口子：交回去时按这个上下文对一遍，
        // 识别完之前换了输入框，这一笔就作废。
        val inputContext = runCatching { callbacks.captureInputContext() }.getOrNull() ?: return@radicalTrace
        val keyboard = com.kingzcheung.xime.glide.GlideLexicon.keyboard(keys)
        glideScope.launch {
            // 几何换算放后台（与拼音/英文识别同一个习惯），结果回命令队列里交给控制器。
            val letters = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                com.kingzcheung.xime.radical.RadicalGlidePath.letters(xs, ys, keyboard)
            }
            // 太短的一笔（点一下就抬）当没滑，不动编码。
            if (letters.isEmpty()) return@launch
            kotlinx.coroutines.withContext(inputContext) { callbacks.onRadicalGlideCode?.invoke(letters) }
        }
    }
    val onGlideTrace: (GlideTrace) -> Unit = trace@{ stroke ->
        val xs = stroke.xs
        val ys = stroke.ys
        // 拆字模式：滑行只做几何换码（RadicalGlidePath），不走原有的中文/英文解码，也不进 Rime。
        if (radicalGlideOn()) {
            onRadicalGlideTrace(xs, ys)
            return@trace
        }
        glidePreview.stop()
        val heldPreview = if (chineseGlide) callbacks.onGlidePreviewHold?.invoke() else callbacks.onEnglishGlidePreviewHold?.invoke()
        if (heldPreview == null) callbacks.onGlidePreviewEnd?.invoke()
        val keys = geometry.snapshot()
        if (keys.size < 26) {
            com.kingzcheung.xime.util.FileLogger.w("GlideDrop",
                com.kingzcheung.xime.glide.glideDropNote("keys_lt_26", keys, xs, ys, heldPreview != null))
            heldPreview?.let { callbacks.onGlidePreviewFinish?.invoke(it, false) }; return@trace
        }
        // 输入框归属在抬手时确定；识别完成前切换输入框则作废。
        val inputContext = runCatching { callbacks.captureInputContext() }.getOrNull() ?: run {
            com.kingzcheung.xime.util.FileLogger.w("GlideDrop",
                com.kingzcheung.xime.glide.glideDropNote("no_input_context", keys, xs, ys, heldPreview != null))
            heldPreview?.let { callbacks.onGlidePreviewFinish?.invoke(it, false) }; return@trace
        }
        val shift = viewModel.shiftMode.value
        // 中文：双拼按当前方案换码，全拼为空。
        val doublePinyin = chineseGlideEncoding?.doublePinyin
        val chinese = chineseGlide
        // 中文按前文选编码（组合为空时光标前已上屏的字）：在主线程读，识别在后台。
        // 这一笔开过实时预览就用预览开头那份：这时光标前已经有预览写进去的组合文字。
        val left = if (!chinese) null else com.kingzcheung.xime.glide.ChineseGlideContext.leftAtRelease(
            glideTrail.gesture, glidePreview.gesture, glidePreview.left) { runCatching { callbacks.compositionLeftContext() }.getOrNull() }
        // 这一笔的采样时刻（与 xs/ys 同一批）：中文滑行记轨迹用，对不上就当一个都不给（样本里会按等间隔补）。
        val glideTs = stroke.ts.let { if (it.size == xs.size) it else LongArray(0) }
        // 中文滑行的本机自学习（默认开）：无痕、密码框、终端里一律不记。
        val learningGlide = chineseGlide && glidePrefs.personalChineseGlideLearning &&
            !com.kingzcheung.xime.settings.IncognitoState.active &&
            !com.kingzcheung.xime.service.TerminalEditor.active
        // 方案标识与方向桶：识别时按它们取个人校准，交出去时随 dispatch 带去服务层记录。
        val glideSchemaKey = if (chinese) (doublePinyin?.id ?: "pinyin") else ""
        val glideBucket = if (chinese) {
            com.kingzcheung.xime.glide.PersonalGlideCalibration.bucketFor(keys, letterLayout?.frame?.hasSideRails == true)
        } else "p"
        glideScope.launch {
            var handedOff = false
            try {
            val baseKeyboard = com.kingzcheung.xime.glide.GlideLexicon.keyboard(keys)
            val candidates = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                // 词表读不出来时这一笔当没认出，不闪退（用户 11-12）。
                com.kingzcheung.xime.glide.GlideLexicon.decodeStroke(glideContext,
                    baseKeyboard, chinese, doublePinyin, xs, ys, left,
                    ts = glideTs.takeIf { it.isNotEmpty() },
                    schemaKey = glideSchemaKey,
                    bucket = glideBucket,
                    personalCalibration = learningGlide)
            }
            if (candidates.isEmpty()) {
                // 很短又认不出词：快打时手指一抖被当成了滑行，按点了起点那个键算，不吞这一下（用户 11-11）。
                val tapKey = com.kingzcheung.xime.glide.shortGlideTapKey(keys, xs, ys)?.toString()
                if (tapKey == null) com.kingzcheung.xime.util.FileLogger.w("GlideDrop",
                    com.kingzcheung.xime.glide.glideDropNote("no_candidates", keys, xs, ys, heldPreview != null))
                tapKey?.let { key ->
                    val value = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(key,
                        KeysConfigHelper.getKeyCommitValue(key, isAsciiMode), false, shift.isShifted)
                    kotlinx.coroutines.withContext(inputContext) { onKeyPress(value) }
                }
                return@launch
            }
            viewModel.onCharacterTyped()
            if (chinese) {
                val dispatch = com.kingzcheung.xime.glide.ChineseGlideDispatch(
                    candidates = candidates,
                    keyboard = baseKeyboard,
                    xs = xs,
                    ys = ys,
                    ts = glideTs,
                    bucket = glideBucket,
                    schemaKey = glideSchemaKey,
                    leftContext = left,
                    previewToken = heldPreview,
                    personalLearning = learningGlide,
                    fixedTwoKey = doublePinyin != null,
                )
                // 「滑行整句重排」开关（本地设置页有）关掉时照旧用几何第一名；重排与自学习记录全在服务层。
                kotlinx.coroutines.withContext(inputContext) {
                    (if (glidePrefs.chineseGlideSentenceRerank) callbacks.onGlideCandidates?.invoke(dispatch) else null)
                        ?: callbacks.onGlideCode?.invoke(
                            candidates.first().word,
                            com.kingzcheung.xime.glide.chineseGlideAlternatives(candidates),
                            heldPreview,
                        )
                }
                handedOff = true
                return@launch
            }
            val case: (String) -> String = { word -> com.kingzcheung.xime.glide.glideCased(word, shift.isShifted,
                shift == com.kingzcheung.xime.viewmodel.ShiftMode.CAPS) }
            kotlinx.coroutines.withContext(inputContext) { callbacks.onGlideWord?.invoke(candidates, case) }
            handedOff = heldPreview != null && callbacks.onGlideWord != null
            } finally {
                if (!handedOff) heldPreview?.let { callbacks.onGlidePreviewFinish?.invoke(it, false) }
            }
        }
    }
    // 提前读入词表，第一次滑行不必等待。拆字滑行不读任何词表（部件码没有词表），跳过。
    LaunchedEffect(glideEnabled, chineseGlide) {
        if (glideEnabled && !radicalGlideOn()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                if (chineseGlide) com.kingzcheung.xime.glide.GlideLexicon.pinyin(glideContext)
                else {
                    com.kingzcheung.xime.glide.GlideLexicon.words(glideContext)
                    com.kingzcheung.xime.glide.GlideLexicon.bigrams(glideContext)
                }
            }
        }
    }

    fun processSwipeState(state: SwipeState, bounds: Rect) {
        // 按键和键盘都按这一刻的位置算，见 [LiveBounds]。
        val origin = liveKeyboardBounds.current(keyboardBounds, "keyboard")
        val newState = if (state.isSwipeDown && state.swipeText != null) {
            state.copy(charInfos = SubcharHelper.parseSwipeDownText(state.swipeText))
        } else {
            state
        }
        swipeBubble.update(
            newState,
            Rect(
                left = bounds.left - origin.left,
                top = bounds.top - origin.top,
                right = bounds.right - origin.left,
                bottom = bounds.bottom - origin.top
            )
        )
    }
    // 各行容器（[KeyboardRowWithConfig] 的 BoxWithConstraints 子组合）同样拿 onSwipeStateChange 的身份当内容身份：
    // 外面那层 { state, bounds -> processSwipeState(...) } 每次重组都是新实例，会让整行重建。
    // 身份用 remember 稳住，内层经 rememberUpdatedState 调到最新那份 processSwipeState；
    // 它每次调用都现读 liveKeyboardBounds、keyboardBounds 与 swipeBubble，不缓存任何状态。
    val currentProcessSwipeState by rememberUpdatedState<(SwipeState, Rect) -> Unit> { state, bounds ->
        processSwipeState(state, bounds)
    }
    val onSwipeStateChange: (SwipeState, Rect) -> Unit =
        remember { { state, bounds -> currentProcessSwipeState(state, bounds) } }



    // 键缝动效的光层（默认关，关着时是 null）；蜂窝布局没有横平竖直的键缝，不画。
    val gapLight = rememberKeyGapLight(allowed = !honeycomb)
    // 大小写的显示一变就扩开或收回一次；只看状态，按下、松开不会各触发一次。
    KeyGapLightCase(gapLight, isShifted)
    // 按住符号键当 Ctrl：键面换成快捷键时从符号键扩开，换回字母时收回；中英、语言切换时从语言键扩开（用户 11-14）。
    KeyGapLightMode(gapLight, shiftSlideTargets.ctrlFaces, on = shiftSlideTargets.ctrlFaces)
    KeyGapLightMode(gapLight, isAsciiMode to uiState.currentSchemaId)
    // 换了一块新键盘、收起符号页时，从刚才点的切换键扩开（用户 11-22，见 KeyGapLightHandoff）。
    KeyGapLightUncover(gapLight)

    // 按键落点校准（默认关）：按这套键盘的**来源**那一套看形态——二十六键、十四键、十七键（自建布局记着它
    // 复制自哪一套，见 tapFieldSource；合并了两颗、只改了字母排列的二十六键变体仍在同一套数据里学）。
    // 语言与方案不是门槛：同一颗键在中文全拼、双拼、英文下是同一颗，学到的偏移也该是同一份；英文态还是那块
    // 二十六键，照样接。（哪套算数见 tapFieldSupported，设置里的行与面板也读它；九键、手写、笔画、日文假名、
    // 数字键盘不接。）
    // 开关单独读（不在 KeyboardInputPreferences 里，理由见 TapFieldCalibrationPreferences）：只在布局时读一次，
    // 它的键在 watchedKeys 里，设置页改了会把这个布局重新组合一遍，于是重新读到这里。
    val tapFieldProfile = uiState.inputProfile
    val tapFieldOn = com.kingzcheung.xime.settings.tapFieldSupported(tapFieldProfile) &&
        com.kingzcheung.xime.settings.TapFieldCalibrationPreferences.isOn(context)
    // 根标识（kb/26 这样的指纹）由 tapFieldFingerprint 拼：设置里的面板要知道该看哪一节，
    // 两边得是同一个拼法；拿不到根（不接的形态）时它是 null。
    val tapFieldFingerprint = if (!tapFieldOn) null
        else com.kingzcheung.xime.settings.tapFieldFingerprint(tapFieldProfile)
    // 几何和它的版本跟着实测键位走：LetterGeometry.place 量到字母键矩形，某颗键的矩形真的变了才动
    // tapFieldRevision（见 LetterGeometry.tapFieldRevision）。这里读它，用当前实测矩形（dp）算签名，只有签名
    // 变了才取新版本号、重造一版几何。键宽、键高、行高、对齐、合并键、密度这些改了都会体现在实测矩形上；
    // 签名没变的重组不取版本号、不新建几何对象。
    // 用 tapFieldKeys 而不是 snapshot：那里是一颗键一项（合并键也在里面，代表字母是组里第一个）。
    val tapFieldGeometry = if (tapFieldFingerprint == null) null else {
        // 先读可观察的版本计数：矩形变了它才增，本层跟着它重组。
        val tapFieldRevision = geometry.tapFieldRevision
        val tapFieldSignature = remember(geometry, tapFieldRevision, pixelsPerDp) {
            com.kingzcheung.xime.tapmodel.tapFieldGeometrySignature(
                tapFieldRectsOf(geometry.tapFieldKeys(), pixelsPerDp))
        }
        remember(tapFieldSignature) {
            tapFieldGeometryOf(geometry.tapFieldKeys(), pixelsPerDp, nextTapFieldLayoutVersion())
        }
    }
    // 这套键盘换了（转屏、切方案、改布局、开关动了）就换一套数据；指纹为 null 时不读盘、不存盘，整套零开销。
    // 槽位数（26/14/17）与键表的「字母 → 位置号」一起送进去：存盘按槽位数认那一节，删除键报上来的字母
    // 要靠后者换回位置号（见 TapOffsetLearning.noteDeleted）。
    LaunchedEffect(tapFieldFingerprint, tapFieldGeometry, geometry) {
        com.kingzcheung.xime.tapmodel.TapOffsetLearning.use(
            context.applicationContext.filesDir,
            tapFieldFingerprint,
            com.kingzcheung.xime.settings.tapFieldSlots(tapFieldProfile),
            tapFieldGeometry,
            geometry.letterPositions(),
        )
    }
    // 「柔和度」是偏好，模型只认幂次（换算见 TapFieldCalibrationPreferences.power）：每次接上这套键盘时把上次
    // 调好的值告诉它一次（与模型上的一样就不重算，见 TapOffsetLearning.setFieldPower）。面板改了它也是直接改
    // 模型，不必等到下一次布局。
    LaunchedEffect(tapFieldOn) {
        if (tapFieldOn) com.kingzcheung.xime.tapmodel.TapOffsetLearning.setFieldPower(
            com.kingzcheung.xime.settings.TapFieldCalibrationPreferences.power(context))
    }

    // 26 / 14 / 自建 / 扩展 section 各自独立的几何作用域，皮肤覆盖只在对应域内生效（Cj KeyboardLayout 693–703）。
    val activeSection = if (!isAsciiMode) KeysConfigHelper.mergedSectionForSchema(uiState.currentSchemaId) else null
    val layoutGeometryScope = when {
        letterLayout != null -> com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_CUSTOM
        fourteenKey -> com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_FOURTEEN
        activeSection != null -> com.kingzcheung.xime.settings.KeyCustomStyleConfig.sectionScope(activeSection)
        else -> null
    }
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .withGeometryScope(layoutGeometryScope)
    // 键上手写占不占字母键上下滑：「快速上下滑动出角标」开着（默认）不占，字母键快速上下滑照常出角标；
    // 关掉才是上游规则，手写接管上下滑、拖动要多走 [KEYBOARD_HANDWRITING_CLAIM_KEYS]，角标临时仅长按。
    val handwritingOccupiesSwipe = keyboardHandwritingOn && !handwritingPrefs.keyboardHandwritingQuickCorner
    CompositionLocalProvider(
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides customKeyStyle,
        LocalKeyGapLight provides gapLight,
        LocalFourteenKeyLayout provides fourteenKey,
        LocalLongVowelOnL provides (longVowelKey == JapaneseLongVowelKey.L_KEY),
        LocalLetterGeometry provides geometry,
        LocalTapFieldCalibration provides tapFieldFingerprint,
        LocalCustomLayout provides letterLayout,
        LocalEvenMergedKeys provides evenMergedKeys,
        LocalLongSwipeDownLabels provides longSwipeDownLabels,
        LocalHoneycombKeys provides honeycomb,
        LocalCustomAccent provides KeyboardThemes.getPrimaryColor(uiState.themeId, uiState.isDarkTheme),
        LocalShiftSlideTargets provides shiftSlideTargets,
        LocalLongPressMenuKeyboard provides longPressMenuKeyboard,
        // 滑行开着：字母键的拖动交给滑行；角标方式是长按类时竖直推也归滑行（角标走长按菜单），
        // 滑动类（滑动输入、滑动＋气泡）时上下滑仍归角标（快速拂动出角标，见 keySwipeRoute）。
        // 手写只在关掉「快速上下滑动出角标」时才占上下滑（上游规则）；默认开着时手写不占，字母键自身的上下滑原封不动。
        LocalLetterGlide provides (glideEnabled || handwritingOccupiesSwipe || LocalPenWritesOnKeyboard.current),
        LocalLetterDragClaimKeys provides (if (handwritingOccupiesSwipe || LocalPenWritesOnKeyboard.current)
            KEYBOARD_HANDWRITING_CLAIM_KEYS else com.kingzcheung.xime.glide.GlideTracker.MIN_SPAN_KEYS),
        LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
        LocalEnterKeyColors provides KeyboardKeyColors(activePalette?.enter ?: KeyboardThemes.getEnterKeyColor(uiState.themeId, uiState.isDarkTheme), specialKeyTextColor),
        LocalFunctionKeyColors provides KeyboardKeyColors(specialKeyBackgroundColor, specialKeyTextColor),
        LocalKeyVisualPadding provides customKeyStyle.resolveVisualPadding(null, PaddingValues(
            horizontal = kbKey.spacingFor("qwerty").first?.dp ?: 2.dp,
            vertical = kbKey.spacingFor("qwerty").second?.dp ?: 2.dp,
        )),
    ) {
    // 界面块整块搬进 [KeyboardLayoutSceneContent]：界面块要的引用与取值在这里装一次，
    // 块里不再逐层捕获几十个局部变量，重复的派生值也只算这一遍。
    val scene = KeyboardLayoutScene(
        viewModel = viewModel,
        uiState = uiState,
        callbacks = callbacks,
        onKeyPress = onKeyPress,
        isAsciiMode = isAsciiMode,
        candidateState = candidateState,
        handwritingBlocked = handwritingBlocked,
        swipeUpHintsEnabledState = swipeUpHintsEnabledState,
        swipeDownHintsEnabledState = swipeDownHintsEnabledState,
        keyboardBoundsState = keyboardBoundsState,
        currentOnGestureActionState = currentOnGestureActionState,
        cfgVer = cfgVer,
        shiftMode = shiftMode,
        keyRows = keyRows,
        numberKeys = numberKeys,
        geometryOverride = geometryOverride,
        shiftSlideTargets = shiftSlideTargets,
        onCommitText = onCommitText,
        swipeBubble = swipeBubble,
        keyboardHandwritingSession = keyboardHandwritingSession,
        glideTrail = glideTrail,
        gapLight = gapLight,
        letterLayout = letterLayout,
        shiftKeyConfigured = shiftKeyConfigured,
        themeHandwritingInkColor = themeHandwritingInkColor,
        onSwipeStateChange = onSwipeStateChange,
        longVowelKey = longVowelKey,
        doublePinyin = doublePinyin,
        kbColors = kbColors,
        longToColor = longToColor,
        themeScheme = themeScheme,
        handwritingPrefs = handwritingPrefs,
        fourteenKey = fourteenKey,
        splitKeyboard = splitKeyboard,
        honeycomb = honeycomb,
        shiftApostrophe = shiftApostrophe,
        semicolonOnShift = semicolonOnShift,
        schemeUsesSemicolon = schemeUsesSemicolon,
        splitCellDp = splitCellDp,
        letterRowGeometry = letterRowGeometry,
        overrideRowInset = overrideRowInset,
        standardRowInset = standardRowInset,
        shiftKeyShown = shiftKeyShown,
        frameSideKeyWeight = frameSideKeyWeight,
        letterSideKeyWeight = letterSideKeyWeight,
        splitWeighted = splitWeighted,
        splitRow1InsetDp = splitRow1InsetDp,
        pairedRows = pairedRows,
        customPairs = customPairs,
        renderRows = renderRows,
        splitRow0 = splitRow0,
        splitRow1 = splitRow1,
        splitRow2 = splitRow2,
        kbShadow = kbShadow,
        syllableSplit = syllableSplit,
        zhuyin = zhuyin,
        zhuyinAligned = zhuyinAligned,
        numberRowPrefs = numberRowPrefs,
        numberRowWeight = numberRowWeight,
        splitGap = splitGap,
        keyLabelPrefs = keyLabelPrefs,
        dragSpace = dragSpace,
        evenMergedKeys = evenMergedKeys,
        isShifted = isShifted,
        keyboardBackgroundColor = keyboardBackgroundColor,
        specialKeyBackgroundColor = specialKeyBackgroundColor,
        specialKeyTextColor = specialKeyTextColor,
        isVoiceMode = isVoiceMode,
        isVoiceSticky = isVoiceSticky,
        handwritingAreas = handwritingAreas,
        keyboardHandwritingOn = keyboardHandwritingOn,
        glideEnabled = glideEnabled,
        keyboardHeight = keyboardHeight,
        splitGapDp = splitGapDp,
    )

    Box(
        modifier = bodyModifier
            .onGloballyPositioned { coordinates ->
                keyboardBounds = coordinates.boundsInRoot()
                liveKeyboardBounds.coordinates = coordinates
                shiftSlideTargets.track(coordinates, dragSpace)
                // 手写的区域判定用这个节点自己的本地坐标系，与 pointerInput 给的 down/move 同一个空间。
                handwritingAreas.keyboard = coordinates
            }
            // 轨迹原点与键位同用键盘卡片坐标（未旋转时与 boundsInRoot 相同），旋转的悬浮键盘滑行落在手指下的键。
            .glideTyping(glideEnabled, geometry, { shiftSlideTargets.keyboardBounds.topLeft }, glideTrail, onGlideTrace, onGlideProgress,
                onEnd = { glidePreview.stop(); callbacks.onGlidePreviewEnd?.invoke() },
                sampleLayoutTag = if (letterLayout?.frame?.hasSideRails == true) "clearflow" else "qwerty")
            // 键盘手写与滑行同层：两者都先看后挡，判定接管后才 consume（见 [keyboardHandwriting]）。
            // 关着或对象缺失时不挂；这里先判空再传，免得靠 `!!`。
            .then(
                if (keyboardHandwritingTracker != null && keyboardHandwritingSession != null)
                    Modifier.keyboardHandwriting(
                        enabled = keyboardHandwritingOn,
                        tracker = keyboardHandwritingTracker,
                        session = keyboardHandwritingSession,
                        ignorePen = LocalPenWritesOnKeyboard.current,
                    )
                else Modifier
            )

    ) {
        scene.KeyboardLayoutSceneContent(boxScope = this)
    }

    }
    }
    }
    }
}

/**
 * 键盘布局界面块用到的引用与取值。界面块整块搬进 [KeyboardLayoutSceneContent]，
 * 引用不变的对象与纯取值都在这里装一次带进去；派生值只在父函数里算一遍，界面块不再各算一份。
 */
@Stable
private class KeyboardLayoutScene(
    val viewModel: KeyboardViewModel,
    val uiState: KeyboardUiState,
    val callbacks: KeyboardCallbacks,
    val onKeyPress: (String) -> Unit,
    val isAsciiMode: Boolean,
    val candidateState: State<com.kingzcheung.xime.service.CandidateState>?,
    val handwritingBlocked: State<Boolean>?,
    private val swipeUpHintsEnabledState: MutableState<Boolean>,
    private val swipeDownHintsEnabledState: MutableState<Boolean>,
    private val keyboardBoundsState: MutableState<Rect>,
    private val currentOnGestureActionState: State<(GestureAction, String) -> Unit>,
    val cfgVer: Int,
    val shiftMode: ShiftMode,
    val keyRows: List<List<String>>,
    val numberKeys: List<String>,
    val geometryOverride: com.kingzcheung.xime.settings.LetterGeometryOverride?,
    val shiftSlideTargets: ShiftSlideTargets,
    val onCommitText: ((String) -> Unit)?,
    val swipeBubble: SwipeBubbleController,
    val keyboardHandwritingSession: HandwritingInputSession?,
    val glideTrail: GlideTrail,
    val gapLight: KeyGapLightField?,
    val letterLayout: com.kingzcheung.xime.settings.CustomKeyboardLayout?,
    val shiftKeyConfigured: Boolean,
    val themeHandwritingInkColor: Color,
    val onSwipeStateChange: (SwipeState, Rect) -> Unit,
    val longVowelKey: JapaneseLongVowelKey?,
    val doublePinyin: Boolean,
    val kbColors: com.kingzcheung.xime.settings.KeyboardColorsConfig,
    val longToColor: (Long) -> Color,
    val themeScheme: com.kingzcheung.xime.ui.theme.KeyboardColorScheme,
    val handwritingPrefs: KeyboardInputPreferences,
    val fourteenKey: Boolean,
    val splitKeyboard: Boolean,
    val honeycomb: Boolean,
    val shiftApostrophe: Boolean,
    val semicolonOnShift: Boolean,
    val schemeUsesSemicolon: Boolean,
    val splitCellDp: Float,
    val letterRowGeometry: LetterRowGeometry?,
    val overrideRowInset: Dp?,
    val standardRowInset: Dp?,
    val shiftKeyShown: Boolean,
    val frameSideKeyWeight: Float,
    val letterSideKeyWeight: Float,
    val splitWeighted: Boolean,
    val splitRow1InsetDp: Dp,
    val pairedRows: List<List<String>>,
    val customPairs: Boolean,
    val renderRows: List<List<String>>,
    val splitRow0: List<String>,
    val splitRow1: List<String>,
    val splitRow2: List<String>,
    val kbShadow: com.kingzcheung.xime.settings.KeyboardShadowConfig,
    val syllableSplit: Boolean,
    val zhuyin: Boolean,
    val zhuyinAligned: Boolean,
    val numberRowPrefs: KeyboardInputPreferences,
    val numberRowWeight: Float,
    val splitGap: SplitKeyboardGap?,
    val keyLabelPrefs: KeyboardInputPreferences,
    val dragSpace: KeyDragSpace,
    val evenMergedKeys: Boolean,
    val isShifted: Boolean,
    val keyboardBackgroundColor: Color,
    val specialKeyBackgroundColor: Color,
    val specialKeyTextColor: Color,
    val isVoiceMode: Boolean,
    val isVoiceSticky: Boolean,
    val handwritingAreas: KeyboardHandwritingAreas,
    val keyboardHandwritingOn: Boolean,
    val glideEnabled: Boolean,
    val keyboardHeight: Dp,
    val splitGapDp: Dp,
) {
    var swipeUpHintsEnabled by swipeUpHintsEnabledState
    var swipeDownHintsEnabled by swipeDownHintsEnabledState
    val keyboardBounds by keyboardBoundsState
    val currentOnGestureAction by currentOnGestureActionState
}

/**
 * 键盘布局的界面块：键缝光层、键帽、手势层、手写与滑行覆盖层、语音图标都在这一层里画。
 * 引用与取值从场景取，剩下的派生值在下面按原样重算，所以这一层只带少数几个参数。
 */
@Composable
private fun KeyboardLayoutScene.KeyboardLayoutSceneContent(
    boxScope: BoxScope,
) {
    // 界面块原本画在键盘那个 Box 里：铺满父容器的修饰符得在它的作用域里造，造好再带进来。
    val parentSize = with(boxScope) { Modifier.matchParentSize() }
    // 界面块自己用的派生值：从场景里的取值、状态与 CompositionLocal 重算，表达式与原来一字不差。
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    // 长按配置和编辑面板按原始未拆分的布局键（拆开的单字母、分体拆出的字母都归回原合并键）。
    val longPressKeyMap = remember(keyRows) { longPressOriginalKeyMap(keyRows) }
    val choonpuOnShift = longVowelKey == JapaneseLongVowelKey.SHIFT && shiftKeyConfigured
    // 英文和西、德、法、意语：同一个开关让标点键多一个 ' 角标，打单词时它接进词里（what's），见 apostropheSplitActive。
    val apostropheKey = apostropheSplitActive(LocalKeyboardInputPreferences.current.syllableSplitKey, isAsciiMode, uiState.inputProfile)
    // Shift 键分词（默认关）：同样只管中文全拼、双拼；关着时 Shift 键原样不动。
    val shiftSplit = syllableSplitActive(LocalKeyboardInputPreferences.current.shiftSyllableSplit, isAsciiMode, uiState.inputProfile)
    val shiftComposingSplit: (() -> Boolean)? = if (shiftSplit && candidateState != null)
        remember(candidateState) { { shiftTapTypesSeparator(true, candidateState.value.isComposing) } }
        else if (shiftApostrophe && candidateState != null)
        remember(candidateState) { { typingWord(candidateState.value.pendingEnglishText) } } else null
    val ingOnShift = if (semicolonOnShift && schemeUsesSemicolon && doublePinyin && !isAsciiMode && !fourteenKey &&
        candidateState != null) remember(candidateState) {
        androidx.compose.runtime.derivedStateOf { awaitsDoublePinyinFinal(candidateState.value.inputText) }
    } else null

    val standardRowEndInset = overrideRowInset ?: letterRowGeometry?.middleRowEndInsetDp?.dp
    val letterDeleteKeyWeight = geometryOverride?.deleteKeyWeight ?: letterRowGeometry?.deleteKeyWeight ?: 1.4f
    val letterBottomWeight = letterRowGeometry?.bottomLetterWeight ?: 7f
    // 14 键拆开时每个字母各占原合并键的一半，拆开前后不跳位；没拆或没打开时为 null，按键自己的份数。
    val renderSpans: List<List<Float>>? = if (customPairs && letterLayout != null)
        pairedRows.take(3).map { row -> splitPairSpans(row, evenMergedKeys, letterLayout.widths) }
    else if (evenMergedKeys && fourteenKey && renderRows !== pairedRows)
        pairedRows.take(3).map { splitPairSpans(it, true) } else null
    // 每行左半的键数；-1 表示不分体。
    val splitAt0 = if (splitKeyboard) SplitKeyboardGeometry.leftCount(splitRow0, 0f, splitWeighted,
        letterLayout?.rowWidths(splitRow0)) else -1
    val splitAt1 = if (splitKeyboard) SplitKeyboardGeometry.leftCount(splitRow1,
        splitRow1InsetDp.value / splitCellDp.coerceAtLeast(1f), splitWeighted,
        letterLayout?.rowWidths(splitRow1)) else -1
    val splitAt2 = if (splitKeyboard) SplitKeyboardGeometry.leftCount(splitRow2, letterSideKeyWeight, splitWeighted,
        letterLayout?.rowWidths(splitRow2)) else -1
    // 「右半边也放 G 键」只在 26 键分体时生效；14 键、注音、蜂窝和不分体的键盘不受影响。
    val splitRightG = splitKeyboard && !fourteenKey && !zhuyin && !honeycomb &&
        LocalKeyboardInputPreferences.current.splitRightG
    val activePalette = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current
    val keyBackgroundColor = activePalette?.key
        ?: KeyboardThemes.getKeyBgColorOverride(uiState.themeId, uiState.isDarkTheme)
        ?: if (uiState.isDarkTheme) longToColor(kbColors.keyBgColorDark) else longToColor(kbColors.keyBgColor)
    val keyTextColor = activePalette?.text
        ?: KeyboardThemes.getKeyTextColorOverride(uiState.themeId, uiState.isDarkTheme)
        ?: if (uiState.isDarkTheme) longToColor(kbColors.keyTextColorDark) else longToColor(kbColors.keyTextColor)
    val bubbleBgColor = activePalette?.function ?: if (uiState.isDarkTheme) themeScheme.specialKeyDark
        else themeScheme.specialKeyLight
    val shadowEnabled = customKeyStyle.resolveKeyShadowEnabled(kbShadow.enabled)
    val shadowElevation = kbShadow.elevation.dp
    val shadowShapeRadius = kbShadow.shapeRadius.dp
    val schemaName = uiState.schemaName
    val enterKeyText = uiState.enterKeyText
    val isSttEnabled = uiState.isSttEnabled
    val onKeyPressDown = callbacks.onKeyPressDown
    val onKeyRelease = callbacks.onKeyRelease
    val onVoiceModeChange = callbacks.onVoiceModeChange
    val onGestureAction: (GestureAction, String) -> Unit =
        remember { { action, value -> currentOnGestureAction(action, value) } }
    // 用户选了颜色就原样用他选的那一色，没选（null）才回到主题墨色；与手写板同一条规则。
    val keyboardHandwritingInkColor = handwritingPrefs.handwritingInkColor
        ?.let { Color(it.toInt()) } ?: themeHandwritingInkColor

    // 最先画 = 在所有键帽底下，只从键缝里露出来。
    KeyGapLightLayer(gapLight, parentSize)
    KeyboardSwipeBubbleOverlay(swipeBubble, bubbleBgColor, keyTextColor,
        KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme), keyboardBounds.width)
    if (glideEnabled) GlideTrailOverlay(glideTrail,
        KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme),
        parentSize.zIndex(1f))
    // 手写笔迹：与手写板同一组偏好和同一个渲染入口，颜色同样「选了就用、没选跟主题」。
    if (keyboardHandwritingOn && keyboardHandwritingSession != null) {
        KeyboardHandwritingOverlay(
            session = keyboardHandwritingSession,
            color = keyboardHandwritingInkColor,
            modifier = parentSize.zIndex(1f),
            // 组合中就一笔不画：误触手写后接着打字，旧笔画不该压在键盘上。
            hiddenWhileComposing = handwritingBlocked,
        )
    }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(bottom = KeyboardGridBottomMargin)
                    .then(if (splitKeyboard) Modifier.testTag("split-keyboard") else Modifier),
        ) {
            // Hexagon caps reach a sixth of a row beyond their cell; keep that room above the
            // first row and below the last letter row (five equal rows share the height).
            val honeycombOverhang = if (honeycomb) (keyboardHeight - 8.dp) / 32 else 0.dp

            // 删除键：26 键在第三行末尾，注音在第四行末尾。
            // 有笔画时（钩子由键盘层提供，见 SpaceStroke）：点、长按都先把最后一笔删掉，删到一笔不剩以后
            // 这一次按下就不再碰编码；按住才开始新的一下时先解锁上一次的「笔画删完」状态。
            // 键盘手写攒着没确认的候选时同一格先摘手写（钩子在键盘层的按键分发外层），摘空以后靠抬手解锁。
            val strokeBackspace = LocalStrokeFilterBackspace.current
            val strokeRelease = LocalStrokeDeleteRelease.current
            val handwritingRelease = LocalHandwritingDeleteRelease.current
            val deleteKey: @Composable (Modifier) -> Unit = { keyModifier ->
                val deleteTargetId = remember { Any() }
                var deleteBounds by remember { mutableStateOf(Rect.Zero) }
                val deleteCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                    "delete", LocalKeyboardInputPreferences.current.ctrlBindings
                )
                val deleteCtrlEnabled = deleteCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
                val deleteCtrlLabel = if (shiftSlideTargets.ctrlFaces && deleteCtrlEnabled) {
                    com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(deleteCtrlBinding)
                } else null
                DisposableEffect(shiftSlideTargets) { onDispose { shiftSlideTargets.remove(deleteTargetId) } }
                SideEffect {
                    if (deleteCtrlEnabled && deleteBounds != Rect.Zero) {
                        shiftSlideTargets.putBackspace(deleteTargetId, deleteBounds)
                    } else {
                        shiftSlideTargets.remove(deleteTargetId)
                    }
                }
                SwipeableIconKeyButton(
                    icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                    onClick = { if (strokeBackspace?.invoke() != true &&
                        !(deleteCtrlEnabled && shiftSlideTargets.ctrlBackspace())) onKeyPress("delete") },
                    backgroundColor = specialKeyBackgroundColor,
                    iconColor = specialKeyTextColor,
                    modifier = keyModifier
                        .fillMaxHeight().testTag("qwerty-delete-key").semantics { contentDescription = "删除" }
                        // 删除键上禁止起笔：链尾追加，矩形按实际落位算（26 键在第三行，注音在字母行末尾）。
                        .onGloballyPositioned {
                            handwritingAreas.deleteKey = it
                            deleteBounds = dragSpace.bounds(it)
                        },
                    swipeText = DELETE_CLEAR_HINT,
                    onSwipe = { onKeyPress("clear_composition") },
                    onLongClick = { if (strokeBackspace?.invoke() != true &&
                        !(deleteCtrlEnabled && shiftSlideTargets.ctrlBackspace())) onKeyPress("delete") },
                    onPress = { strokeRelease?.invoke(); onKeyPressDown?.invoke("delete") },
                    // 抬手：手写那一层「摘空后不再碰正文」到此结束，下一次按下才恢复。
                    onRelease = { handwritingRelease?.invoke(); onKeyRelease?.invoke("delete") },
                    followSymbolSwipeDirection = true,
                    upFeedback = KeyFlickFeedback.DELETE,
                    swipeUpLabel = "上滑清空",
                    downFeedback = KeyFlickFeedback.UNDO,
                    swipeDownLabel = "下滑撤回",
                    onSwipeUp = { onKeyPress("clear_all") },
                    onSwipeDown = { onKeyPress("undo_clear") },
                    distanceDelete = true,
                    onSwipeStateChange = onSwipeStateChange,
                    shadowEnabled = shadowEnabled,
                    shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius,
                    ctrlFaceLabel = deleteCtrlLabel,
                )
            }

            // 侧栏外框（ClearFlow）与标准底排共用同一份功能键实现，只把各自的位置修饰符传进去。
            // 回车目标的登记状态留在键盘作用域里只建一次，侧栏与底排不会各注册一份。
            val enterTargetId = remember { Any() }
            var enterBounds by remember { mutableStateOf(Rect.Zero) }
            val enterShown = !(isVoiceMode && !isVoiceSticky)
            val shiftEnter: () -> Unit = {
                onGestureAction(GestureAction.COMMAND, com.kingzcheung.xime.keyboard.CtrlShortcuts.SHIFT_ENTER_COMMAND)
            }
            val enterCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                "enter", LocalKeyboardInputPreferences.current.ctrlBindings
            )
            val enterCtrlEnabled = enterCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
            val enterCtrlLabel = com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(enterCtrlBinding)
            DisposableEffect(shiftSlideTargets) { onDispose { shiftSlideTargets.remove(enterTargetId) } }
            androidx.compose.runtime.SideEffect {
                if (enterShown && enterBounds != Rect.Zero) {
                    shiftSlideTargets.putEnter(enterTargetId, enterBounds,
                        ctrlEnabled = enterCtrlEnabled, shiftEnter = shiftEnter)
                } else {
                    shiftSlideTargets.remove(enterTargetId)
                    enterBounds = Rect.Zero
                }
            }
            val shiftKeySlot: @Composable (Modifier) -> Unit = { slotModifier ->
                if (shiftKeyShown) CompositionLocalProvider(LocalHoneycombEdge provides if (honeycomb) HoneycombEdge.START else null) {
                    val shiftModifier = slotModifier
                        .onGloballyPositioned { handwritingAreas.functionKeys["shift"] = it }
                    SemicolonShiftKey(
                        ingActive = ingOnShift,
                        onKeyPress = onKeyPress,
                        onKeyPressDown = onKeyPressDown,
                        backgroundColor = specialKeyBackgroundColor,
                        textColor = specialKeyTextColor,
                        modifier = shiftModifier,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                    ) {
                    ShiftCapsKeyButton(
                        viewModel = viewModel,
                        shiftMode = shiftMode,
                        onKeyPress = onKeyPress,
                        onKeyPressDown = onKeyPressDown,
                        backgroundColor = specialKeyBackgroundColor,
                        iconColor = specialKeyTextColor,
                        accentColor = KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme),
                        panelColor = keyboardBackgroundColor,
                        modifier = shiftModifier
                            .fillMaxHeight(),
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                        composingSplit = shiftComposingSplit,
                        composingSplitLabel = if (shiftSplit) "分词" else SYLLABLE_SEPARATOR,
                        splitRedundant = if (shiftSplit && candidateState != null) {
                            { candidateState.value.inputText.endsWith(SYLLABLE_SEPARATOR) }
                        } else null,
                        tapKey = CHOONPU_INPUT.takeIf { choonpuOnShift },
                        tapLabel = CHOONPU_KEY.takeIf { choonpuOnShift },
                    )
                    }
                }
            }
            val languageKeySlot: @Composable (Modifier) -> Unit = { slotModifier ->
                val k4KeyGesture = KeysConfigHelper.getKeyGesture("earth", isAsciiMode)
                val k4TapAction = k4KeyGesture?.tap?.action
                // 无 tap 手势配置时回退地球键默认语义：地球图标 + 中英切换。
                val isEarthDefaultTap = k4KeyGesture?.tap == null
                val k4TapValue = k4KeyGesture?.tap?.value?.takeIf { it.isNotEmpty() } ?: "ime_switch"
                val k4TapLabel = k4KeyGesture?.tap?.label?.takeIf { it.isNotEmpty() } ?: "中"
                val k4Icon: Painter? = k4KeyGesture?.tap?.icon?.takeIf { it.isNotEmpty() }?.let { iconName ->
                    val iv = when (iconName) {
                        "language", "globe" -> Icons.Default.Language
                        else -> null
                    }
                    iv?.let { rememberVectorPainter(it) }
                } ?: if (isEarthDefaultTap) rememberVectorPainter(Icons.Default.Language) else null
                val k4SwipeUpRaw = k4KeyGesture?.swipeUp
                val k4SwipeUpLabel = if (isAsciiMode)
                    (k4SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                    else (k4SwipeUpRaw?.label?.takeIf { it.isNotEmpty() } ?: k4SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                val k4SwipeUpValue = k4SwipeUpRaw?.value?.takeIf { it.isNotEmpty() }
                    ?: k4SwipeUpRaw?.label?.takeIf { it.isNotEmpty() }
                val k4SwipeUpAction = k4SwipeUpRaw?.action
                val k4SwipeDownRaw = k4KeyGesture?.swipeDown
                val k4SwipeDownLabel = k4SwipeDownRaw?.label?.takeIf { it.isNotEmpty() }
                val k4SwipeDownAction = k4SwipeDownRaw?.action
                val k4SwipeDownValue = k4SwipeDownRaw?.value
                val k4SwipeDownDisplay = k4SwipeDownRaw?.display ?: DisplayMode.BOTH
                val k4SwipeDownBubbleText = if (k4SwipeDownDisplay != DisplayMode.KEY) k4SwipeDownLabel else null
                val k4LongPressConfig = k4KeyGesture?.longPress
                val k4LongPressDisplay = k4LongPressConfig?.display ?: "key"
                val k4LongPressLabels = if (k4LongPressDisplay == "bubble") {
                    k4LongPressConfig?.values?.map { it.label }?.filter { it.isNotEmpty() }
                        ?.ifEmpty { null }
                } else null
                val k4LongPressGestureMap = if (k4LongPressDisplay == "bubble") {
                    k4LongPressConfig?.values?.associateBy { it.label }
                } else null
                val k4OnClick: () -> Unit = remember(k4TapAction, k4TapValue, onKeyPress, onGestureAction) {
                    {
                        if (k4TapAction != null && k4TapAction != GestureAction.COMMIT) {
                            onGestureAction?.invoke(k4TapAction, k4TapValue)
                        } else {
                            onKeyPress(k4TapValue)
                        }
                    }
                }
                val k4OnSwipe: ((String) -> Unit)? = if (k4SwipeUpValue != null && k4SwipeUpAction != GestureAction.NONE) {
                    remember(k4SwipeUpValue, onKeyPress) { { onKeyPress(k4SwipeUpValue) } }
                } else null
                val k4OnSwipeDown: ((String) -> Unit)? = if (k4SwipeDownAction != null && k4SwipeDownLabel != null) {
                    remember(k4SwipeDownAction, k4SwipeDownValue, k4SwipeDownLabel, onKeyPress, onGestureAction, onCommitText) {
                        val label = k4SwipeDownLabel
                        { _: String ->
                            if (k4SwipeDownAction == GestureAction.COMMIT) {
                                (onCommitText ?: onKeyPress)(k4SwipeDownValue?.ifEmpty { label } ?: label)
                            } else {
                                onGestureAction.invoke(k4SwipeDownAction, k4SwipeDownValue?.ifEmpty { label } ?: label)
                            }
                            Unit
                        }
                    }
                } else null
                val k4OnLongPressSelect: ((String) -> Unit)? = remember(k4LongPressGestureMap, onGestureAction, onCommitText, onKeyPress) {
                    { selectedLabel: String ->
                        val gesture = k4LongPressGestureMap?.get(selectedLabel)
                        if (gesture != null && gesture.action != GestureAction.COMMIT) {
                            onGestureAction.invoke(gesture.action!!, gesture.value.ifEmpty { selectedLabel })
                        } else {
                            commitLongPressChoice(selectedLabel, onCommitText, onKeyPress)
                        }
                        Unit
                    }
                }
                val langModifier = slotModifier
                    .onGloballyPositioned { handwritingAreas.functionKeys["lang"] = it }
                if ((k4TapAction == GestureAction.TOGGLE_ASCII && k4Icon != null || isEarthDefaultTap) && k4LongPressLabels == null) {
                    LanguageKeyButton(
                        icon = k4Icon ?: rememberVectorPainter(Icons.Default.Language),
                        onClick = k4OnClick,
                        backgroundColor = specialKeyBackgroundColor,
                        iconColor = specialKeyTextColor,
                        modifier = langModifier,
                        onPress = { onKeyPressDown?.invoke(k4TapValue) },
                        onRelease = { onKeyRelease?.invoke(k4TapValue) },
                        swipeText = k4SwipeUpLabel.takeIf { it.isNotEmpty() },
                        swipeDownText = k4SwipeDownBubbleText,
                        swipeDownKeyLabel = if (k4SwipeDownDisplay != DisplayMode.BUBBLE) k4SwipeDownLabel else null,
                        onSwipe = k4OnSwipe,
                        onSwipeDown = k4OnSwipeDown,
                        onSwipeStateChange = onSwipeStateChange,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                    )
                } else {
                    LanguageKeyButton(
                        layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                        text = k4TapLabel,
                        onClick = k4OnClick,
                        backgroundColor = specialKeyBackgroundColor,
                        textColor = specialKeyTextColor,
                        modifier = langModifier,
                        icon = k4Icon,
                        swipeText = k4SwipeUpLabel.takeIf { it.isNotEmpty() },
                        swipeDownText = k4SwipeDownBubbleText,
                        swipeDownKeyLabel = if ((k4SwipeDownDisplay == DisplayMode.KEY || k4SwipeDownDisplay == DisplayMode.BOTH)) k4SwipeDownLabel else null,
                        onSwipe = k4OnSwipe,
                        onSwipeDown = k4OnSwipeDown,
                        onSwipeStateChange = onSwipeStateChange,
                        onPress = { onKeyPressDown?.invoke(k4TapValue) },
                        onRelease = { onKeyRelease?.invoke(k4TapValue) },
                        onLongPressSelect = k4OnLongPressSelect,
                        longPressItems = k4LongPressLabels,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                    )
                }
            }
            val enterKeySlot: @Composable (Modifier) -> Unit = { slotModifier ->
                ActionKeyButton(
                    text = heldEnterText(enterKeyText, shiftSlideTargets.ctrlFaces && enterCtrlEnabled,
                        shiftMode == ShiftMode.HELD, enterCtrlLabel),
                    onClick = {
                        if (!(enterCtrlEnabled && shiftSlideTargets.ctrlEnter())) {
                            if (viewModel.shiftMode.value == ShiftMode.HELD) {
                                // 算用过 Shift：松开 Shift 不再当点按切大小写。
                                viewModel.onCharacterTyped()
                                shiftEnter()
                            } else onKeyPress("enter")
                        }
                    },
                    backgroundColor = specialKeyBackgroundColor,
                    textColor = specialKeyTextColor,
                    modifier = slotModifier.testTag("qwerty-enter-key")
                        .onGloballyPositioned {
                            enterBounds = dragSpace.bounds(it)
                            handwritingAreas.functionKeys["enter"] = it
                        },
                    onPress = { onKeyPressDown?.invoke("enter") },
                    onRelease = { onKeyRelease?.invoke("enter") },
                    shadowEnabled = shadowEnabled,
                    shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius,
                    // 「回车发送」时长按换行（#169）；按着 !@# 时照旧 Ctrl+回车。
                    onLongClick = enterLongPressNewline(enterKeyText) {
                        if (!(enterCtrlEnabled && shiftSlideTargets.ctrlEnter())) shiftEnter()
                    },
                    ctrlFaceLabel = if (shiftSlideTargets.ctrlFaces && enterCtrlEnabled) enterCtrlLabel else null,
                )
            }
            // 一个模式键（!@# 或 123）：底排按各自槽位权重摆两格，侧栏只有一个符号面板槽时摆主格。
            val modeKeySlot: @Composable (Int, Modifier) -> Unit = { slot, keyModifier ->
                val modePrefs = LocalKeyboardInputPreferences.current
                val modeCtrlSwipeAction = LocalKeyboardInputActions.current.onLetterSwipeAction
                KeyboardModeKey(
                    slot = slot, onKeyPress = onKeyPress,
                    backgroundColor = specialKeyBackgroundColor,
                    textColor = specialKeyTextColor,
                    modifier = keyModifier,
                    onKeyPressDown = onKeyPressDown,
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius,
                    ctrlTargets = shiftSlideTargets,
                    onCtrlShortcut = { targetChar ->
                        val binding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                            com.kingzcheung.xime.keyboard.CtrlShortcuts.keyIdFor(targetChar),
                            modePrefs.ctrlBindings,
                            modePrefs.t9CtrlShortcuts,
                        )
                        when {
                            binding == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE -> Unit
                            binding == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_TOGGLE_ASCII ->
                                onGestureAction(GestureAction.TOGGLE_ASCII, "")
                            binding.startsWith("ctrl:") ->
                                onGestureAction(GestureAction.COMMAND, binding)
                            else -> modeCtrlSwipeAction?.invoke(binding)
                        }
                    },
                    allowMergedCtrlDrag = modePrefs.compactBottomRow,
                )
            }
            // 侧栏只有一个符号面板槽：取底排当前排列顺序里第一个没被皮肤隐藏的模式键（主模式格），
            // 点按进入符号或数字页，按住当 Ctrl 的交互与底排完全同一份实现。
            val symbolPanelKeySlot: @Composable (Modifier) -> Unit = { slotModifier ->
                val modePrefs = LocalKeyboardInputPreferences.current
                val slots = if (modePrefs.compactBottomRow) listOf(2)
                    else com.kingzcheung.xime.keyboard.modeSlotOrder(modePrefs.swapModeKeys)
                val visible = slots.filter { slot ->
                    !customKeyStyle.isKeyHidden(if (slot == 1) "symbol" else "number")
                }
                val slot = visible.firstOrNull() ?: slots.first()
                modeKeySlot(slot, slotModifier.onGloballyPositioned {
                    handwritingAreas.functionKeys["mode-rail"] = it
                })
            }
            // 侧栏每个角色的内容：语音模式画半透明占位；其余角色复用底排/标准行的同一份实现。
            val railRoleSlot: @Composable (RailSide, RailSlot, Modifier) -> Unit = { side, slot, slotModifier ->
                if (isVoiceMode && !isVoiceSticky) {
                    DummyKeyButton(
                        backgroundColor = (if (slot.letterSurface) keyBackgroundColor else specialKeyBackgroundColor).copy(alpha = 0.5f),
                        modifier = slotModifier,
                    )
                } else when (slot.role) {
                    RailKeyRole.SHIFT -> shiftKeySlot(slotModifier)
                    RailKeyRole.LANGUAGE -> languageKeySlot(slotModifier.testTag("rail-language-key"))
                    RailKeyRole.SPACE -> SpaceKeyButton(
                        onClick = { onKeyPress("space") },
                        backgroundColor = keyBackgroundColor,
                        textColor = keyTextColor,
                        schemaName = if (isAsciiMode) "英文" else if (side == RailSide.LEFT) schemaName else "",
                        modifier = slotModifier.onGloballyPositioned {
                            handwritingAreas.writableKeys[if (side == RailSide.LEFT) "space0" else "space1"] = it
                        },
                        onPress = { onKeyPressDown?.invoke("space") },
                        onRelease = { onKeyRelease?.invoke("space") },
                        isVoiceMode = isVoiceMode,
                        voiceSticky = isVoiceSticky,
                        isSttEnabled = isSttEnabled,
                        onVoiceModeChange = onVoiceModeChange,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                        testTag = if (side == RailSide.LEFT) "rail-space-left" else "rail-space-right",
                    )
                    RailKeyRole.SYMBOL_PANEL -> symbolPanelKeySlot(slotModifier)
                    RailKeyRole.BACKSPACE -> deleteKey(slotModifier)
                    RailKeyRole.ENTER -> enterKeySlot(slotModifier)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = honeycombOverhang),
                verticalArrangement = Arrangement.Top,
            ) {
                // 数字行：点按原样上屏，和字母键上角标的数字同一条路；分体时左右各占一半，中缝与字母行对齐。
                if (numberKeys.isNotEmpty()) {
                    val numberSplitAt = numberRowSplitAt(numberKeys.size, splitKeyboard)
                    Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_NUM, numberRowWeight))) {
                        if (isVoiceMode && !isVoiceSticky) {
                            DummyKeyboardRow(
                                keys = numberKeys,
                                keySpans = numberRowSpans(numberKeys.size, numberSplitAt),
                                weightedLetters = false,
                                keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                splitAt = numberSplitAt, splitGap = splitGapDp, splitRow = NUMBER_ROW_SPLIT_ROW,
                            )
                        } else {
                            NumberKeyRow(
                                keys = numberKeys,
                                splitAt = numberSplitAt,
                                splitGap = splitGapDp,
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                                onInput = { text -> (onCommitText ?: onKeyPress)(text) },
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                onSwipeStateChange = onSwipeStateChange,
                            )
                        }
                    }
                }

                val railLetterLayout = letterLayout?.takeIf { it.frame.hasSideRails }
                // 键面写什么就上屏什么：只有与当前宽度一致的全角标点走普通按键；
                // 半角模式下滑的全角标点、中文状态的半角标点都原样上屏，避免被宽度设置转回去。
                val punctuationFull = LocalKeyboardPunctuation.current?.full ?: !isAsciiMode
                val directEnglishPunct = isAsciiMode || uiState.inputProfile.language.typesLettersDirectly
                val japaneseBottomPunct = LocalKeyboardPunctuation.current?.japanese == true && !directEnglishPunct
                val commitPunctuation: (String) -> Unit = { text ->
                    if (isAsciiMode || (punctuationFull && text.any { it.code > 0x7E })) onKeyPress(text)
                    else (callbacks.onCommitExactText ?: onCommitText ?: onKeyPress)(text)
                }
                if (railLetterLayout != null) {
                    // 侧栏外框模板没有底部控制行：清掉手写区域里的控制行坐标（keyboardHandwritingRegionAt
                    // 用 isAttached 过滤已拆下的节点，这里再显式置空作为双重保险）；切回标准布局时原底排重新测量写回。
                    SideEffect { handwritingAreas.controlRow = null }
                    DisposableEffect(railLetterLayout.frame, handwritingAreas) {
                        onDispose { handwritingAreas.controlRow = null }
                    }
                    RailLetterFrameBody(
                        layout = railLetterLayout,
                        rows = keyRows,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        splitMerged = customPairs,
                        isVoicePlaceholder = isVoiceMode && !isVoiceSticky,
                        isShifted = isShifted,
                        isAsciiMode = isAsciiMode,
                        config = KeyboardRowConfig(
                            keyBackgroundColor = keyBackgroundColor,
                            keyTextColor = keyTextColor,
                            keyboardBackgroundColor = keyboardBackgroundColor,
                            shadowEnabled = shadowEnabled,
                            shadowElevation = shadowElevation,
                            shadowShapeRadius = shadowShapeRadius,
                        ),
                        longPressKeyMap = longPressKeyMap,
                        onKeyPress = onKeyPress,
                        onKeyPressDown = onKeyPressDown,
                        onKeyRelease = onKeyRelease,
                        swipeDownHintsEnabled = swipeDownHintsEnabled,
                        swipeUpHintsEnabled = swipeUpHintsEnabled,
                        onCommitText = onCommitText,
                        onGestureAction = onGestureAction,
                        onSwipeStateChange = onSwipeStateChange,
                        commitPunctuation = commitPunctuation,
                        directEnglishPunctuation = directEnglishPunct,
                        japanesePunctuation = japaneseBottomPunct,
                        roleSlot = railRoleSlot,
                    )
                } else {
                // 第一行
                if (isVoiceMode && !isVoiceSticky) {
                    Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_0, 1f))) {
                        DummyKeyboardRow(
                            keys = renderRows.getOrNull(0).orEmpty(),
                            keySpans = renderSpans?.getOrNull(0),
                            weightedLetters = LocalCustomLayout.current != null || fourteenKey,
                            keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                            keyboardBackgroundColor = keyboardBackgroundColor,
                            splitAt = splitAt0, splitGap = splitGapDp, splitRow = 0,
                        )
                    }
                } else {
                    Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_0, 1f))) {
                        val row0 = renderRows.getOrElse(0) { listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p") }
                        KeyboardRowWithConfig(
                            keys = row0,
                            longPressKeyMap = longPressKeyMap,
                            keySpans = renderSpans?.getOrNull(0),
                            rowId = "r0",
                            edgeInset = if (honeycomb) (splitCellDp / 2f).dp else 0.dp,
                            onKeyPress = onKeyPress,
                            config = KeyboardRowConfig(
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            ),
                            isShifted = isShifted,
                            isAsciiMode = isAsciiMode,
                            onSwipeStateChange = onSwipeStateChange,
                            onKeyPressDown = onKeyPressDown,
                            onKeyRelease = onKeyRelease,
                            swipeDownHintsEnabled = swipeDownHintsEnabled,
                            swipeUpHintsEnabled = swipeUpHintsEnabled,
                            onCommitText = onCommitText,
                            onGestureAction = onGestureAction,
                            configVersion = cfgVer,
                            splitAt = splitAt0, splitGap = splitGapDp, splitRow = 0,
                        )
                    }
                }

                // 第二行
                val row1Raw = renderRows.getOrElse(1) { listOf("a", "s", "d", "f", "g", "h", "j", "k", "l") }
                val row1InsetDp = if (zhuyin) (splitCellDp / 2f).dp else standardRowInset
                    ?: if ((if (LocalCustomLayout.current != null) row1Raw.sumOf { it.length } else row1Raw.size) > 9) 0.dp else 16.dp
                val (rawRow1Start, rawRow1End) = if (zhuyinAligned) 0f to 0f else fourteenHomeRowInsets(fourteenKey, evenMergedKeys,
                    row1InsetDp.value, (standardRowEndInset ?: row1InsetDp).value)
                val row2GapEligible = !splitKeyboard && !zhuyin && !honeycomb &&
                    row1Raw.size >= 2 && (rawRow1Start > 0f || rawRow1End > 0f)
                val row2GapLayout = run {
                    val row1Base = pairedRows.getOrElse(1) { row1Raw }
                    val fallbackGlobal = isStandardNineKeyRow1(
                        row1 = row1Base,
                        customWidths = row1Base.associateWith { key ->
                            (letterLayout?.widths?.get(key) ?: 1f) * customKeyStyle.widthScaleFor(key.lowercase())
                        },
                    )
                    resolveRow2GapLayout(
                        leftMode = if (row2GapEligible) customKeyStyle.effectiveRow2LeftGapMode(fallbackGlobal)
                        else com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP,
                        rightMode = if (row2GapEligible) customKeyStyle.effectiveRow2RightGapMode(fallbackGlobal)
                        else com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP,
                        rawStartInsetDp = rawRow1Start,
                        rawEndInsetDp = rawRow1End,
                        defaultExtendLastKeyToEdge = fourteenHomeRowLastKeyToEdge(fourteenKey, row1Raw, evenMergedKeys),
                    )
                }
                if (isVoiceMode && !isVoiceSticky) {
                    // 右半补 G 时行尾留白交给这一行自己算（右半贴到行尾），与正常按键行一致。
                    val voiceRow1Start = if (row2GapLayout.extendFirstKeyToEdge) 0.dp else row2GapLayout.startInsetDp.dp
                    val voiceRow1End = if (splitRightG || row2GapLayout.extendLastKeyToEdge) 0.dp else row2GapLayout.endInsetDp.dp
                    val voiceRow1Spans = if (row2GapEligible &&
                        (row2GapLayout.extendFirstKeyToEdge || row2GapLayout.extendLastKeyToEdge)
                    ) {
                        val unitDp = splitCellDp.coerceAtLeast(1f)
                        (renderSpans?.getOrNull(1)
                            ?: row1Raw.map { letterLayout?.widths?.get(it) ?: letterKeySpan(it, splitWeighted, evenMergedKeys) })
                            .mapIndexed { idx, base ->
                                base +
                                    (if (idx == 0 && row2GapLayout.extendFirstKeyToEdge) rawRow1Start / unitDp else 0f) +
                                    (if (idx == row1Raw.lastIndex && row2GapLayout.extendLastKeyToEdge) rawRow1End / unitDp else 0f)
                            }
                    } else renderSpans?.getOrNull(1)
                    Box(
                        modifier = Modifier
                            .weight(customKeyStyle.rowHeightWeight(
                                com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_1, 1f))
                            .padding(start = voiceRow1Start, end = voiceRow1End)
                    ) {
                        DummyKeyboardRow(
                            keys = row1Raw,
                            keySpans = voiceRow1Spans,
                            weightedLetters = LocalCustomLayout.current != null || fourteenKey,
                            keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                            keyboardBackgroundColor = keyboardBackgroundColor,
                            splitAt = splitAt1, splitGap = splitGapDp, splitRow = 1,
                            splitRightG = splitRightG, endInset = standardRowEndInset ?: 16.dp,
                        )
                    }
                } else {
                    Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_1, 1f))) {
                        KeyboardRowWithConfig(
                            keys = row1Raw,
                            longPressKeyMap = longPressKeyMap,
                            keySpans = renderSpans?.getOrNull(1),
                            rowId = "r1",
                            onKeyPress = onKeyPress,
                            config = KeyboardRowConfig(
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            ),
                            isShifted = isShifted,
                            isAsciiMode = isAsciiMode,
                            edgeInset = row2GapLayout.startInsetDp.dp,
                            edgeEndInset = row2GapLayout.endInsetDp.dp,
                            extendFirstKeyToEdge = row2GapLayout.extendFirstKeyToEdge,
                            extendLastKeyToEdge = row2GapLayout.extendLastKeyToEdge,
                            onSwipeStateChange = onSwipeStateChange,
                            onKeyPressDown = onKeyPressDown,
                            onKeyRelease = onKeyRelease,
                            swipeDownHintsEnabled = swipeDownHintsEnabled,
                            swipeUpHintsEnabled = swipeUpHintsEnabled,
                            onCommitText = onCommitText,
                            onGestureAction = onGestureAction,
                            configVersion = cfgVer,
                            splitAt = splitAt1, splitGap = splitGapDp, splitRow = 1,
                            splitRightG = splitRightG,
                        )
                    }
                }

                // 第三行
                if (isVoiceMode && !isVoiceSticky) {
                    Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_2, 1f))) {
                        DummyBottomRow(
                            keys = renderRows.getOrNull(2).orEmpty(),
                            keySpans = renderSpans?.getOrNull(2),
                            weightedLetters = LocalCustomLayout.current != null || fourteenKey,
                            keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                            specialKeyBackgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                            keyboardBackgroundColor = keyboardBackgroundColor,
                            sideKeyWeight = if (!shiftKeyShown) 0f else geometryOverride?.shiftKeyWeight
                                ?: if (letterRowGeometry != null) letterSideKeyWeight else 1.2f,
                            endKeyWeight = geometryOverride?.deleteKeyWeight
                                ?: if (letterRowGeometry != null) letterDeleteKeyWeight else 1.2f,
                            letterWeight = letterBottomWeight,
                            splitAt = splitAt2, splitGap = splitGapDp,
                        )
                    }
                } else if (zhuyin) {
                    // 注音第三行同第二行：10 键缩进半键，没有 Shift 和删除键。
                    Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_2, 1f))) {
                        KeyboardRowWithConfig(
                            keys = renderRows.getOrNull(2).orEmpty(),
                            longPressKeyMap = longPressKeyMap,
                            onKeyPress = onKeyPress,
                            rowId = "zhuyin2",
                            config = KeyboardRowConfig(
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            ),
                            isShifted = false,
                            isAsciiMode = isAsciiMode,
                            edgeInset = if (zhuyinAligned) 0.dp else (splitCellDp / 2f).dp,
                            onSwipeStateChange = onSwipeStateChange,
                            onKeyPressDown = onKeyPressDown,
                            onKeyRelease = onKeyRelease,
                            swipeDownHintsEnabled = swipeDownHintsEnabled,
                            swipeUpHintsEnabled = swipeUpHintsEnabled,
                            onCommitText = onCommitText,
                            onGestureAction = onGestureAction,
                            configVersion = cfgVer,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        shiftKeySlot(Modifier.weight(letterSideKeyWeight * customKeyStyle.widthScaleFor("shift"))
                            .reportTapBoundary("bottom:shift", "上档"))

                            val bottomKeys = renderRows.getOrElse(2) { listOf("z", "x", "c", "v", "b", "n", "m") }
                            val bottomLayout = LocalCustomLayout.current
                            val bottomEvenMerged = LocalEvenMergedKeys.current
                            val bottomWeighted = bottomLayout != null || fourteenKey
                            // 调过宽度的键按调过的格数，其余仍按字母数/合并键均匀排布的规则。
                            fun bottomWeight(key: String): Float =
                                if (!bottomWeighted) 1f
                                else bottomLayout?.widths?.get(key) ?: letterKeySpan(key, true, bottomEvenMerged)
                            // 14 键的 m 与 26 键的 m 同位同宽；删除键保持与 Shift 对称的宽度。
                            // 宽屏错位让删除键比 Shift 宽时，m 只借这部分富余的一半，最多一个键宽。
                            val fourteenMExtra = if (fourteenKey && splitAt2 < 0 && bottomKeys.lastOrNull()?.length == 1)
                                fourteenMBorrowedWeight(frameSideKeyWeight, letterDeleteKeyWeight) else 0f
                            val bottomSegments = if (splitAt2 < 0) listOf(bottomKeys)
                                else listOf(bottomKeys.take(splitAt2), bottomKeys.drop(splitAt2))
                            bottomSegments.forEachIndexed { segment, segmentKeys ->
                            if (segment > 0) SplitGapSpacer(2, splitGapDp)
                            Row(
                                modifier = Modifier
                                    .weight(if (splitAt2 < 0) letterBottomWeight + fourteenMExtra else segmentKeys
                                        .sumOf { bottomWeight(it).toDouble() }.toFloat().coerceAtLeast(0.001f))
                                    .fillMaxHeight(),
                            ) {
                            segmentKeys.forEachIndexed { bottomKeyIndex, key ->
                                // 只有长按这条线按原合并键；点按、上下滑、角标、键宽仍用渲染后的显示键。
                                val longPressKey = longPressKeyMap[key] ?: key
                                val keyUpHints = customKeyStyle.resolveUpCornerVisible(key, swipeUpHintsEnabled)
                                val keyDownHints = customKeyStyle.resolveDownCornerVisible(key, swipeDownHintsEnabled)
                                // 「按键符号」给这个键设的上下滑动作（如 Z X C V 预设）：角标写动作名，动作由 SwipeableKeyButton 套用。
                                val (boundUpLabel, boundDownLabel) = letterSwipeCornerLabels(key)
                                val rawSwipeUpLabel = boundUpLabel ?: KeysConfigHelper.getSwipeUpLabel(key, isAsciiMode)
                                val disableHiddenUpCorner = cornerSwipeDisabled(
                                    LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe, keyUpHints, !rawSwipeUpLabel.isNullOrEmpty())
                                val swipeUpText =
                                    if (keyUpHints && !disableHiddenUpCorner) rawSwipeUpLabel else null
                                val swipeUpAction = KeysConfigHelper.getSwipeUpAction(key, isAsciiMode)
                                val swipeUpDisplay = if (boundUpLabel != null) DisplayMode.BOTH else KeysConfigHelper.getSwipeUpDisplay(key, isAsciiMode)
                                val swipeUpKeyLabel =
                                    if (swipeUpDisplay != DisplayMode.BUBBLE && keyUpHints) swipeUpText else ""
                                val swipeUpCommitValue = KeysConfigHelper.getSwipeUpCommitValue(key, isAsciiMode)
                                val swipeDownRaw =
                                    KeysConfigHelper.getKeyGesture(key, isAsciiMode)?.swipeDown
                                val swipeDownLabel =
                                    swipeDownRaw?.label?.takeIf { it.isNotEmpty() }
                                val swipeDownAction = swipeDownRaw?.action
                                val swipeDownValue = swipeDownRaw?.value
                                val swipeDownDisplay = swipeDownRaw?.display ?: DisplayMode.BOTH
                                val swipeDownBubbleText = if (swipeDownDisplay != DisplayMode.KEY && keyDownHints) swipeDownLabel else null
                                val disableHiddenDownCorner = cornerSwipeDisabled(
                                    LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe, keyDownHints, swipeDownLabel != null || boundDownLabel != null)
                                val longPressConfig =
                                    KeysConfigHelper.getKeyGesture(longPressKey, isAsciiMode)?.longPress
                                // 长按气泡的项、排在手下的项都按输入记忆一份：每次组合都新建列表，按键组件就会一直
                                // 判定参数变了，整块键盘每按一键重刷一遍（见 [letterMenuCenterItems]）。
                                val longPressAccentLetters = KeysConfigHelper.longPressLetters(isAsciiMode)
                                val longPressDisplay = (longPressConfig?.display ?: "key").takeIf {
            letterLongPressMenuAllowed(longPressKey, LocalKeyboardInputPreferences.current.letterLongPressMenu ||
                LocalLetterGlide.current || longPressAccentLetters.isNotEmpty()) } ?: "key"
                                val longPressLabels = remember(longPressKey, isShifted, longPressDisplay, longPressConfig, longPressAccentLetters) {
                                    if (longPressDisplay == "bubble") {
                                        longPressConfig?.values?.map { longPressShownLabel(it.label, isShifted, longPressAccentLetters) }
                                            ?.filter { it.isNotEmpty() }?.ifEmpty { null }
                                    } else null
                                }
                                val longPressCenterItems = remember(longPressKey, longPressLabels, isShifted, longPressAccentLetters) {
                                    letterMenuCenterItems(longPressKey, longPressLabels, isShifted, longPressAccentLetters)
                                }
                                // 非字母键（中排分号、撇号、注音等）接上长按气泡覆盖与上推编辑；纯字母键原样返回。
                                val rowLongPress = resolveRowLongPressWithEdit(
                                    key = longPressKey,
                                    english = isAsciiMode,
                                    currentLabels = longPressLabels,
                                    currentCenterItems = longPressCenterItems,
                                )
                                val longPressGestureMap = if (longPressDisplay == "bubble") {
                                    longPressConfig?.values?.associateBy { longPressShownLabel(it.label, isShifted, KeysConfigHelper.longPressLetters(isAsciiMode)) }
                                } else null

                                val rawCommitValue = KeysConfigHelper.getKeyCommitValue(key, isAsciiMode)
                                val commitValue = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(
            key, rawCommitValue, LocalFourteenKeyLayout.current, isShifted)
                                val displayText = KeysConfigHelper.getKeyDisplayLabel(key, isAsciiMode,
            isShifted || LocalKeyboardInputPreferences.current.uppercaseKeyLabels).let { semicolonKeyLabel(key, isAsciiMode, it) }.let { longVowelKeyLabel(key, it, LocalLongVowelOnL.current) }

                                val onClick = remember(key, commitValue, onKeyPress) { { onKeyPress(commitValue) } }
                                val onPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
                                val onRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
                                // 第三排这段不走 KeyboardRowWithConfig：自建布局在这一排混排的标点等非字母键也在这里补划界，空位 `_` 不报。
                                val normalizedRowKey = key.lowercase()
                                val isLetterRowKey = normalizedRowKey.isNotEmpty() && normalizedRowKey.all { it in 'a'..'z' }
                                val baseRowCellModifier = Modifier.weight((if (bottomWeighted) (renderSpans?.getOrNull(2)?.getOrNull(bottomKeys.indexOf(key))
                                    ?: bottomWeight(key)) +
                                    (if (key === bottomKeys.last()) fourteenMExtra else 0f) else 1f)
                                    * customKeyStyle.widthScaleFor(key.lowercase()))
                                    .testTag("qwerty-key:$key")
                                val rowCellModifier = if (isLetterRowKey || key == com.kingzcheung.xime.settings.CustomKeyboardLayout.EMPTY_SLOT) baseRowCellModifier
                                    else baseRowCellModifier.reportTapBoundary("row3:$segment:$bottomKeyIndex", key)
                                val onSwipeDown = if (!disableHiddenDownCorner && swipeDownAction != null && swipeDownAction != GestureAction.NONE && swipeDownLabel != null) {
                                    remember(key, onKeyPress, onGestureAction, onCommitText, swipeDownAction, swipeDownValue, swipeDownLabel) {
                                        val label = swipeDownLabel
                                        { _: String ->
                                            if (swipeDownAction == GestureAction.COMMIT) {
                                                (onCommitText ?: onKeyPress)(swipeDownValue?.ifEmpty { label } ?: label)
                                            } else {
                                                onGestureAction?.invoke(
                                                    swipeDownAction,
                                                    swipeDownValue?.ifEmpty { label } ?: label)
                                            }
                                            Unit
                                        }
                                    }
                                } else null
                                val onLongPressSelect: ((String) -> Unit)? = remember(longPressKey, longPressGestureMap, onGestureAction, onCommitText, onKeyPress) { { selectedLabel: String ->
                                    val gesture = longPressGestureMap?.get(selectedLabel)
                                    if (gesture != null && gesture.action != GestureAction.COMMIT) {
                                        onGestureAction?.invoke(
                                            gesture.action!!,
                                            gesture.value.ifEmpty { selectedLabel })
                                    } else {
                                        // 气泡里显示的是 Shift 后的大写（È），送出的仍是原字母（è），大小写照点按一样由 Shift 决定。
                                        commitLongPressChoice(gesture?.label ?: selectedLabel, onCommitText, onKeyPress, KeysConfigHelper.longPressLetters(isAsciiMode))
                                    }
                                    Unit
                                } }

                                // 上滑回调也缓存：其余几个回调都缓存了，只漏这一个，导致每次组合都是新对象，
                                // 按键认为参数一直在变，跳过重算失效，整行十个键跟着全部重算。
                                val onSwipe: ((String) -> Unit)? = if (!disableHiddenUpCorner && swipeUpCommitValue != null && swipeUpAction != GestureAction.NONE) {
                                    remember(key, swipeUpCommitValue, swipeUpAction, onCommitText, onKeyPress, onGestureAction) {
                                        { _: String ->
                                            if (swipeUpAction == null || swipeUpAction == GestureAction.COMMIT) {
                                                (onCommitText ?: onKeyPress)(swipeUpCommitValue)
                                            } else {
                                                onGestureAction?.invoke(swipeUpAction, swipeUpCommitValue)
                                            }
                                            Unit
                                        }
                                    }
                                } else null

                                SwipeableKeyButton(
                                    layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                                    followSymbolSwipeDirection = true,
                                    text = displayText,
                                    letterGroup = if (isShifted) key.uppercase() else key,
                                    onLetterSelection = onKeyPress,
                                    onClick = onClick,
                                    backgroundColor = keyBackgroundColor,
                                    textColor = keyTextColor,
                                    modifier = rowCellModifier,
                                    swipeText = swipeUpText,
                                    accentLongPressPriority = longPressLabels != null && KeysConfigHelper.longPressLetters(isAsciiMode).isNotEmpty(),
                                    symbolInputText = if (disableHiddenUpCorner) null else symbolInputValue(swipeUpCommitValue, swipeUpAction),
                                    symbolInputDownText = if (disableHiddenDownCorner) null else symbolInputValue(swipeDownLabel, swipeDownAction),
                                    swipeDownText = if (disableHiddenDownCorner) null else swipeDownBubbleText,
                                    swipeUpKeyLabel = swipeUpKeyLabel,
                                    swipeDownKeyLabel = boundDownLabel?.takeIf { keyDownHints }
                ?: if ((swipeDownDisplay == DisplayMode.KEY || swipeDownDisplay == DisplayMode.BOTH) && keyDownHints) swipeDownLabel else null,
                                    onSwipe = onSwipe,
                                    onSwipeDown = onSwipeDown,
                                    onSwipeStateChange = onSwipeStateChange,
                                    onPress = onPress,
                                    onRelease = onRelease,
                                    onLongPressSelect = onLongPressSelect,
                                    longPressItems = rowLongPress.items,
                                    longPressCenterItems = rowLongPress.centerItems,
                                    onLongPressEdit = rowLongPress.editAction,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                )
                            }
                        }
                        }

                        CompositionLocalProvider(LocalHoneycombEdge provides if (honeycomb) HoneycombEdge.END else null) {
                        deleteKey(Modifier.weight((letterDeleteKeyWeight - fourteenMExtra) * customKeyStyle.widthScaleFor("delete"))
                            .reportTapBoundary("bottom:delete", "删除"))
                        }
                    }
                }

                // 蜂窝布局的第四行字母（zxcvbnm），与第二行同宽对齐。注音的第四行 10 键，删除键在末尾占一键半宽。
                renderRows.getOrNull(3)?.let { row3 ->
                    Row(modifier = Modifier.weight(1f)) {
                        if (isVoiceMode && !isVoiceSticky) DummyKeyboardRow(
                            keys = row3, weightedLetters = true,
                            keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                            keyboardBackgroundColor = keyboardBackgroundColor,
                        ) else KeyboardRowWithConfig(
                            modifier = Modifier.weight(row3.size.toFloat()),
                            keys = row3,
                            longPressKeyMap = longPressKeyMap,
                            rowId = "r3",
                            onKeyPress = onKeyPress,
                            config = KeyboardRowConfig(
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            ),
                            isShifted = isShifted,
                            isAsciiMode = isAsciiMode,
                            onSwipeStateChange = onSwipeStateChange,
                            onKeyPressDown = onKeyPressDown,
                            onKeyRelease = onKeyRelease,
                            swipeDownHintsEnabled = swipeDownHintsEnabled,
                            swipeUpHintsEnabled = swipeUpHintsEnabled,
                            onCommitText = onCommitText,
                            onGestureAction = onGestureAction,
                            configVersion = cfgVer,
                        )
                        // 删除键原来只有一个注音键宽，挨着 ㄥ 容易按错（#375）：加宽到一键半，这一行十个键各窄一点。
                        // 对齐排列时删除键在底排（下面「注音对齐排列的 ㄦ 和删除键」）。
                        if (zhuyin && !zhuyinAligned && !(isVoiceMode && !isVoiceSticky)) deleteKey(
                            Modifier.weight(ZHUYIN_DELETE_KEY_WEIGHT).reportTapBoundary("zhuyin:delete", "删除")
                        )
                    }
                    Spacer(Modifier.height(honeycombOverhang))
                }

                // 底排保留共用权重及逗号/地球等宽；宽屏实体字母错位不移动底排。
                // 注音的底排同 26 键的比例（首行 11 键不是旧式布局）。
                val bottomPrefs = LocalKeyboardInputPreferences.current
                // 「紧凑一行」：!@# 并入 123、不画语言切换键、空格居中加长；母开关关着时它存着也不生效。
                val compactBottomRow = bottomPrefs.compactBottomRow
                val bottom = letterKeyboardBottomRow(keyRows, fourteenKey || zhuyin, compact = compactBottomRow)
                // 皮肤几何：隐藏键与单键宽度倍率。被隐藏的键不画，其权重补给空格，行总宽保持不变。
                val symbolHidden = customKeyStyle.isKeyHidden("symbol")
                val numberHidden = customKeyStyle.isKeyHidden("number")
                val languageHidden = customKeyStyle.isKeyHidden("language")
                val modeSlots = if (compactBottomRow) listOf(2)
                    else com.kingzcheung.xime.keyboard.modeSlotOrder(numberRowPrefs.swapModeKeys)
                fun modeSlotHidden(slot: Int): Boolean = if (slot == 1) symbolHidden else numberHidden
                val hiddenBottomWeight = modeSlots.count { modeSlotHidden(it) } * bottom.mode +
                    if (languageHidden && !compactBottomRow) bottom.language else 0f
                val commaWeightScale = customKeyStyle.widthScaleFor("comma")
                val periodWeightScale = customKeyStyle.widthScaleFor("period")
                val spaceWeightScale = customKeyStyle.widthScaleFor("space")
                // 空格左侧逗号、右侧句号；只开逗号时沿用原配置的逗号键。
                val commaOnLeft = bottomPrefs.qwertyCommaKey && !customKeyStyle.isKeyHidden("comma")
                // 注音对齐排列：空格右边放 ㄦ 和删除键，不放句号键（句号在逗号键上滑和长按里）。
                val periodOnRight = bottomPrefs.qwertyPeriodKey && !zhuyinAligned && !customKeyStyle.isKeyHidden("period")
                val (leftPunctuation, rightPunctuation) = spacePunctuationKeys(commaOnLeft, periodOnRight,
                    punctuationFull, english = isAsciiMode || uiState.inputProfile.language.typesLettersDirectly,
                    japanese = LocalKeyboardPunctuation.current?.japanese == true)
                val punctuationCount = (if (commaOnLeft) 1 else 0) + (if (periodOnRight) 1 else 0)
                val zhuyinBottomKeyWeight = bottom.punctuation * com.kingzcheung.xime.service.ZhuyinKeys.ALIGNED_BOTTOM_KEY_WEIGHT
                val defaultBottomSpaceWeight = bottom.space + bottom.punctuation * (1 - punctuationCount) + hiddenBottomWeight -
                    if (zhuyinAligned) zhuyinBottomKeyWeight * 2 else 0f
                // 皮肤几何：底排的模式键/回车按数字与符号面板的列宽对齐；注音对齐排列、分体键盘不参与。
                val symbolAligned = !splitKeyboard && !zhuyinAligned && !symbolHidden && customKeyStyle.isAlignedToPanelColumn("symbol")
                val numberAligned = !splitKeyboard && !zhuyinAligned && !numberHidden && customKeyStyle.isAlignedToPanelColumn("number")
                val enterAligned = !splitKeyboard && !zhuyinAligned && customKeyStyle.isAlignedToPanelColumn("enter")
                val alignedBottom = if (symbolAligned || numberAligned || enterAligned) {
                    val qwertyMetrics = LocalKeyboardKeyVisualMetrics.current
                    val seamless = KeyShapes.current.isSeamless
                    val widenedPanel = bottomPrefs.wideKeys
                    val basePanelPolicy = if (widenedPanel) KeyVisualPolicy.Qwerty.widened() else KeyVisualPolicy.Qwerty
                    val effectivePanelPolicy = when {
                        LocalKeyboardExplicitWidth.current -> basePanelPolicy.copy(
                            maxKeyWidth = Float.MAX_VALUE,
                            minGutter = if (seamless) 0f else basePanelPolicy.minGutter,
                        )
                        seamless -> basePanelPolicy.copy(minGutter = 0f)
                        else -> basePanelPolicy
                    }
                    val panelInsetFloor = when {
                        seamless -> 0f
                        widenedPanel -> minOf(8f, KeyVisualPolicy.WideKeysGutter)
                        else -> 8f
                    }
                    val keyboardWidthDp = with(LocalDensity.current) { keyboardBounds.width.toDp().value }
                    val panelMetrics = keyboardGridMetrics(
                        policy = effectivePanelPolicy,
                        availableWidthDp = keyboardWidthDp,
                        availableHeightDp = keyboardHeight.value,
                        columns = 10f,
                        rows = 4f,
                        verticalInsetDp = if (seamless) 0f else 8f,
                        allowShrink = uiState.isFloatingMode,
                        horizontalInsetDp = panelInsetFloor,
                        applyGutter = true,
                        widthFraction = 1f,
                        growthSpacing = if (seamless) (0f to 0f) else KeysConfigHelper.getKeyboardKeyConfig().spacingFor("number"),
                    )
                    val panelTopSpace = if (seamless) 0f else panelMetrics.topSpaceDp
                    val panelBottomSpace = if (seamless) 0f else panelMetrics.bottomSpaceDp
                    val panelInnerW = (keyboardWidthDp - 2f * panelMetrics.gutterX).coerceAtLeast(1f)
                    val panelInnerH = (keyboardHeight.value - panelTopSpace - panelBottomSpace - KeyboardGridBottomMargin.value)
                        .coerceAtLeast(1f)
                    val qwertyInnerW = (keyboardWidthDp - 2f * qwertyMetrics.gutterX).coerceAtLeast(1f)
                    resolveAlignedBottomRowWeights(
                        bottom = bottom,
                        panelInnerWidthDp = panelInnerW,
                        panelInnerHeightDp = panelInnerH,
                        panelGutterDp = panelMetrics.gutterX,
                        qwertyInnerWidthDp = qwertyInnerW,
                        qwertyGutterDp = qwertyMetrics.gutterX,
                        symbolVisible = !symbolHidden,
                        numberVisible = !numberHidden,
                        commaVisible = commaOnLeft,
                        periodVisible = rightPunctuation != null,
                        languageVisible = !languageHidden,
                        symbolAligned = symbolAligned,
                        numberAligned = numberAligned,
                        enterAligned = enterAligned,
                        symbolScale = customKeyStyle.widthScaleFor("symbol"),
                        numberScale = customKeyStyle.widthScaleFor("number"),
                        commaScale = commaWeightScale,
                        periodScale = periodWeightScale,
                        languageScale = customKeyStyle.widthScaleFor("language"),
                        enterScale = customKeyStyle.widthScaleFor("enter"),
                        spaceScale = spaceWeightScale,
                    )
                } else null
                val symbolKeyWeight = alignedBottom?.symbol
                    ?: if (symbolHidden) 0f else bottom.mode * customKeyStyle.widthScaleFor("symbol")
                val numberKeyWeight = alignedBottom?.number
                    ?: if (numberHidden) 0f else bottom.mode * customKeyStyle.widthScaleFor("number")
                val commaKeyWeight = alignedBottom?.comma ?: bottom.punctuation * commaWeightScale
                val periodKeyWeight = alignedBottom?.period ?: bottom.punctuation * periodWeightScale
                val languageKeyWeight = alignedBottom?.language ?: bottom.language * customKeyStyle.widthScaleFor("language")
                val enterKeyWeight = alignedBottom?.enter ?: bottom.enter * customKeyStyle.widthScaleFor("enter")
                val bottomSpaceWeight = alignedBottom?.space ?: defaultBottomSpaceWeight * spaceWeightScale
                // 逗号键分词：有逗号键放逗号键左下角，只开句号键放句号键。
                val (leftSplit, rightSplit) = syllableSplitOnPunctuation(syllableSplit || apostropheKey, leftPunctuation, rightPunctuation)
                // 注音键盘长按逗号出配置里的标点气泡；其余所有字母/合并键盘的底排逗号、句号键长按弹出快捷标点条（收口 D25）。
                val commaLongPress = zhuyinCommaLongPressItems(zhuyin, isAsciiMode, KeysConfigHelper.getKeyGesture("'", isAsciiMode))
                @Composable
                fun RowScope.PunctuationKey(
                    key: SpacePunctuationKey,
                    tag: String,
                    split: Boolean = false,
                    longPress: List<String>? = null,
                    longPressCenter: List<String> = emptyList(),
                    longPressFixed: Boolean = false,
                    weight: Float? = null,
                    punctId: String = "comma",
                ) =
                    // 主副字符已按全角/半角写定并原样上屏；键面不能再转一次，否则角标与副字符的宽度相反。
                    CompositionLocalProvider(LocalKeyboardPunctuation provides null) {
                    val punctCfgVer by KeysConfigHelper.configVersion.collectAsState()
                    // 底排标点覆盖：英文键盘用英文作用域，日语且非英文用日语，其余中文。
                    val (tapOverride, upOverride, downOverride) = remember(
                        punctCfgVer, punctId, directEnglishPunct, japaneseBottomPunct,
                    ) {
                        KeysConfigHelper.bottomPunctuationValues(punctId, directEnglishPunct, japaneseBottomPunct)
                    }
                    // 底排标点键长按气泡的保留键与编辑作用域；
                    // 原始覆盖为 null 时用传进来的默认快捷标点条，保持默认外观与行为不变。
                    val editScope = KeysConfigHelper.currentLongPressScope(directEnglishPunct)
                    val bubbleKey = bottomPunctuationBubbleKey(punctId)
                    val resolvedLongPress = remember(
                        punctCfgVer, punctId, directEnglishPunct, editScope,
                        longPress, longPressCenter, longPressFixed,
                    ) {
                        resolveBottomPunctuationLongPress(
                            defaultItems = longPress,
                            defaultCenterItems = longPressCenter,
                            defaultFixedOrder = longPressFixed,
                            savedOverride = KeysConfigHelper.longPressBubbleOverride(editScope, bubbleKey),
                        )
                    }
                    val punctuationEditAction = rememberBottomPunctuationEditAction(
                        key = bubbleKey,
                        english = directEnglishPunct,
                        defaultTexts = longPress.orEmpty(),
                        titleKeyLabel = bottomPunctuationTitle(punctId),
                        enabled = !resolvedLongPress.items.isNullOrEmpty(),
                    )
                    // 点按空串按未覆盖处理，避免键上没主字；非空覆盖替换点按字符和上屏值。
                    val primaryText = tapOverride?.takeIf { it.isNotEmpty() } ?: key.primary
                    // 上方覆盖优先，空串显式关闭；没存覆盖时沿用默认副字符（旧行为）。
                    val upText = (upOverride ?: key.alternate).ifEmpty { null }
                    // 下方显式字符优先于分词；显式空串关掉该方向（含分词）；没存才沿用分词。
                    val customDown = downOverride?.ifEmpty { null }
                    val downIsSplit = downOverride == null && split
                    val downText: String? = if (downIsSplit) SYLLABLE_SEPARATOR else customDown
                    // 未自定义时保持旧的固定上滑/分词方向规则；显式自定义了上方或下方字符就按角标方向语义滑出。
                    val followSymbolDirection = !upOverride.isNullOrEmpty() || customDown != null ||
                        (!keyLabelPrefs.bottomPunctuationSwipeUp && !downIsSplit)
                    val keyUpHints = customKeyStyle.resolveUpCornerVisible(punctId, swipeUpHintsEnabled)
                    val keyDownHints = customKeyStyle.resolveDownCornerVisible(punctId, swipeDownHintsEnabled)
                    SwipeableKeyButton(
                        layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                        // 带分词的标点键不跟角标方向翻：' 画在左下角就下滑分词、副标点上滑（11-24 反馈「中文逗号下滑分词失效」）。
                        followSymbolSwipeDirection = followSymbolDirection,
                        keepSymbolSwipeOnLongPress = keyLabelPrefs.bottomPunctuationSwipeUp,
                        text = primaryText,
                        onClick = { commitPunctuation(primaryText) },
                        backgroundColor = keyBackgroundColor,
                        textColor = keyTextColor,
                        modifier = Modifier.weight(weight ?: bottom.punctuation).testTag(tag)
                            .onGloballyPositioned { handwritingAreas.writableKeys["punct-$tag"] = it }
                            .reportTapBoundary("bottom:punct:$tag", primaryText),
                        swipeText = upText?.takeIf { keyUpHints },
                        symbolInputText = upText,
                        onSwipe = upText?.let { text -> { _ -> commitPunctuation(text) } },
                        // 分词占另一个方向；固定上滑副标点时，分词始终下滑。
                        swipeDownText = downText,
                        symbolInputDownText = if (downIsSplit) null else customDown,
                        swipeDownKeyLabel = when {
                            downIsSplit -> if (keyDownHints) SYLLABLE_SEPARATOR else null
                            else -> downText?.takeIf { keyDownHints }
                        },
                        onSwipeDown = when {
                            downIsSplit -> { _ -> onKeyPress(SYLLABLE_SEPARATOR) }
                            customDown != null -> { _ -> commitPunctuation(customDown) }
                            else -> null
                        },
                        onSwipeStateChange = onSwipeStateChange,
                        onPress = { onKeyPressDown?.invoke(primaryText) },
                        onRelease = { onKeyRelease?.invoke(primaryText) },
                        onLongPressSelect = if (resolvedLongPress.items.isNullOrEmpty()) null else { label ->
                            if (zhuyin) (callbacks.onCommitExactText ?: onCommitText ?: onKeyPress)(label)
                            else commitPunctuation(label)
                        },
                        onLongPressEdit = punctuationEditAction,
                        longPressItems = resolvedLongPress.items,
                        longPressCenterItems = resolvedLongPress.centerItems,
                        longPressFixedOrder = resolvedLongPress.fixedOrder,
                        longPressMenuFirst = resolvedLongPress.items != null,
                        longPressTimeoutMillis = bottomPrefs.symbolLongPressMs,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                    )
                    }
                // 第四行（控制行）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(customKeyStyle.rowHeightWeight(
                            com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_BOTTOM, 1f))
                        // 控制行按键优先：判定要按这一行的矩形把阈值抬到 80dp。
                        .onGloballyPositioned { handwritingAreas.controlRow = it },
                ) {
                    if (isVoiceMode && !isVoiceSticky) {
                        DummyKeyButton(
                            backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                            modifier = Modifier.weight(bottom.mode * (if (compactBottomRow) 1 else 2))
                        )
                        if (commaOnLeft) DummyKeyButton(
                            backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                            modifier = Modifier.weight(bottom.punctuation)
                        )
                    } else {
                        // 紧凑一行时 !@# 并入 123，只画一个模式键；按住照样当 Ctrl，见 allowMergedCtrlDrag。
                        for (slot in modeSlots) {
                            if (modeSlotHidden(slot)) continue
                            modeKeySlot(slot, Modifier.weight(if (slot == 1) symbolKeyWeight else numberKeyWeight)
                                .onGloballyPositioned { handwritingAreas.functionKeys["mode$slot"] = it }
                                .reportTapBoundary("bottom:mode:$slot", if (slot == 1) "符号" else "数字"))
                        }

                        if (leftPunctuation != null) {
                            if (commaLongPress != null) {
                                PunctuationKey(leftPunctuation, "qwerty-punctuation-key", leftSplit, commaLongPress,
                                    weight = commaKeyWeight)
                            } else {
                                val leftMenu = KeyLongPressCatalog.bottomPunctuationMenu(
                                    primary = leftPunctuation.primary,
                                    alternate = leftPunctuation.alternate,
                                    rightSide = false,
                                    asciiMode = directEnglishPunct,
                                )
                                PunctuationKey(
                                    leftPunctuation,
                                    "qwerty-punctuation-key",
                                    leftSplit,
                                    longPress = leftMenu.items,
                                    longPressCenter = leftMenu.centerItems,
                                    longPressFixed = true,
                                    weight = commaKeyWeight,
                                )
                            }
                        }
                        else if (commaOnLeft) {
                        // 逗号 — 从配置读取 "'"
                        val k2KeyGesture = KeysConfigHelper.getKeyGesture("'", isAsciiMode)
                        val k2TapAction = k2KeyGesture?.tap?.action
                        val k2TapValue = k2KeyGesture?.tap?.value?.takeIf { it.isNotEmpty() }
                            ?: k2KeyGesture?.tap?.label?.takeIf { it.isNotEmpty() }
                            ?: if (isAsciiMode) "," else "，"
                        val k2TapLabel = k2KeyGesture?.tap?.label?.takeIf { it.isNotEmpty() } ?: k2TapValue
                        val k2SwipeUpRaw = k2KeyGesture?.swipeUp
                        val k2SwipeUpLabel = if (isAsciiMode)
                            (k2SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                            else (k2SwipeUpRaw?.label?.takeIf { it.isNotEmpty() } ?: k2SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                        val k2SwipeUpValue = k2SwipeUpRaw?.value?.takeIf { it.isNotEmpty() }
                            ?: k2SwipeUpRaw?.label?.takeIf { it.isNotEmpty() }
                        val k2SwipeUpDisplay = k2SwipeUpRaw?.display ?: DisplayMode.BOTH
                        val k2SwipeUpCommitValue = k2SwipeUpValue
                        val k2SwipeDownRaw = k2KeyGesture?.swipeDown
                        val k2SwipeDownLabel = k2SwipeDownRaw?.label?.takeIf { it.isNotEmpty() }
                        val k2SwipeDownAction = k2SwipeDownRaw?.action
                        val k2SwipeDownValue = k2SwipeDownRaw?.value
                        val k2SwipeDownDisplay = k2SwipeDownRaw?.display ?: DisplayMode.BOTH
                        val k2SwipeDownBubbleText = if (k2SwipeDownDisplay != DisplayMode.KEY) k2SwipeDownLabel else null
                        val k2HideCornerSwipe = LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe
                        val k2KeyUpHints = customKeyStyle.resolveUpCornerVisible("comma", swipeUpHintsEnabled)
                        val k2KeyDownHints = customKeyStyle.resolveDownCornerVisible("comma", swipeDownHintsEnabled)
                        val disableHiddenUpCorner = cornerSwipeDisabled(k2HideCornerSwipe, k2KeyUpHints, k2SwipeUpLabel.isNotEmpty())
                        val disableHiddenDownCorner = cornerSwipeDisabled(k2HideCornerSwipe, k2KeyDownHints, k2SwipeDownLabel != null)
                        val k2LongPressConfig = k2KeyGesture?.longPress
                        val k2LongPressDisplay = k2LongPressConfig?.display ?: "key"
                        val k2LongPressLabels = if (k2LongPressDisplay == "bubble") {
                            k2LongPressConfig?.values?.map { it.label }?.filter { it.isNotEmpty() }
                                ?.ifEmpty { null }
                        } else null
                        val k2LongPressGestureMap = if (k2LongPressDisplay == "bubble") {
                            k2LongPressConfig?.values?.associateBy { it.label }
                        } else null
                        val k2OnClick: () -> Unit = remember(k2TapAction, k2TapValue, onKeyPress, onGestureAction) {
                            {
                                if (k2TapAction != null && k2TapAction != GestureAction.COMMIT) {
                                    onGestureAction?.invoke(k2TapAction, k2TapValue)
                                } else {
                                    onKeyPress(k2TapValue)
                                }
                            }
                        }
                        val k2OnSwipeDown: ((String) -> Unit)? = if (!disableHiddenDownCorner && k2SwipeDownAction != null && k2SwipeDownLabel != null) {
                            remember(k2SwipeDownAction, k2SwipeDownValue, k2SwipeDownLabel, onKeyPress, onGestureAction, onCommitText) {
                                val label = k2SwipeDownLabel
                                { _: String ->
                                    if (k2SwipeDownAction == GestureAction.COMMIT) {
                                        (onCommitText ?: onKeyPress)(k2SwipeDownValue?.ifEmpty { label } ?: label)
                                    } else {
                                        onGestureAction?.invoke(k2SwipeDownAction, k2SwipeDownValue?.ifEmpty { label } ?: label)
                                    }
                                    Unit
                                }
                            }
                        } else null
                        val k2OnLongPressSelect: ((String) -> Unit)? = remember(k2LongPressGestureMap, onGestureAction, onCommitText, onKeyPress) {
                            { selectedLabel: String ->
                                val gesture = k2LongPressGestureMap?.get(selectedLabel)
                                if (gesture != null && gesture.action != GestureAction.COMMIT) {
                                    onGestureAction?.invoke(gesture.action!!, gesture.value.ifEmpty { selectedLabel })
                                } else {
                                    // 气泡里写的就是要上屏的写法（如全角时选半角 , .），不再随全角/半角转换。
                                    (callbacks.onCommitExactText ?: onCommitText ?: onKeyPress)(selectedLabel)
                                }
                                Unit
                            }
                        }
                        if (k2TapAction == GestureAction.TOGGLE_ASCII) {
                            LanguageKeyButton(
                                icon = rememberVectorPainter(Icons.Default.Language),
                                onClick = k2OnClick,
                                backgroundColor = specialKeyBackgroundColor,
                                iconColor = specialKeyTextColor,
                                modifier = Modifier.weight(commaKeyWeight).testTag("qwerty-punctuation-key")
                                    .reportTapBoundary("bottom:k2-punct", k2TapLabel),
                                onPress = { onKeyPressDown?.invoke(k2TapValue) },
                                onRelease = { onKeyRelease?.invoke(k2TapValue) },
                                swipeText = if (disableHiddenUpCorner) null else k2SwipeUpLabel,
                                swipeDownText = if (disableHiddenDownCorner) null else k2SwipeDownBubbleText,
                                swipeDownKeyLabel = if (!disableHiddenDownCorner && k2SwipeDownDisplay != DisplayMode.BUBBLE) k2SwipeDownLabel else null,
                                onSwipe = if (!disableHiddenUpCorner && k2SwipeUpCommitValue != null) { { onKeyPress(k2SwipeUpCommitValue) } } else null,
                                onSwipeDown = k2OnSwipeDown,
                                onSwipeStateChange = onSwipeStateChange,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            )
                        } else {
                            SwipeableKeyButton(
                                layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                                followSymbolSwipeDirection = true,
                                text = k2TapLabel,
                                onClick = k2OnClick,
                                backgroundColor = keyBackgroundColor,
                                textColor = keyTextColor,
                                modifier = Modifier.weight(commaKeyWeight).testTag("qwerty-punctuation-key")
                                    .reportTapBoundary("bottom:k2-punct", k2TapLabel),
                                swipeText = if (disableHiddenUpCorner) null else k2SwipeUpLabel,
                                symbolInputText = if (disableHiddenUpCorner) null else symbolInputValue(k2SwipeUpCommitValue, k2SwipeUpRaw?.action),
                                swipeDownText = if (disableHiddenDownCorner) null else k2SwipeDownBubbleText,
                                swipeDownKeyLabel = if (!disableHiddenDownCorner && (k2SwipeDownDisplay == DisplayMode.KEY || k2SwipeDownDisplay == DisplayMode.BOTH)) k2SwipeDownLabel else null,
                                onSwipe = if (!disableHiddenUpCorner && k2SwipeUpCommitValue != null) { { onKeyPress(k2SwipeUpCommitValue) } } else null,
                                onSwipeDown = k2OnSwipeDown,
                                onSwipeStateChange = onSwipeStateChange,
                                onPress = { onKeyPressDown?.invoke(k2TapValue) },
                                onRelease = { onKeyRelease?.invoke(k2TapValue) },
                                onLongPressSelect = k2OnLongPressSelect,
                                longPressItems = k2LongPressLabels,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            )
                        }
                        }
                    }

                    // 分体时空格在中线处分成左右两块，两块都是完整的空格键。
                    val spaceParts = if (splitKeyboard) SplitKeyboardGeometry.spaceSplit(bottom, bottomSpaceWeight,
                        bottom.mode * (if (compactBottomRow) 1f else 2f) +
                            if (commaOnLeft) bottom.punctuation else 0f).toList()
                        else listOf(bottomSpaceWeight)
                    spaceParts.forEachIndexed { part, spaceWeight ->
                        if (part > 0) SplitGapSpacer(3, splitGapDp)
                        SpaceKey(
                            schemaName = if (part == 0) schemaName else "",
                            isAsciiMode = isAsciiMode && part == 0,
                            isSttEnabled = isSttEnabled,
                            isVoiceMode = isVoiceMode,
                            voiceSticky = isVoiceSticky,
                            keyBackgroundColor = keyBackgroundColor,
                            keyTextColor = keyTextColor,
                            shadowEnabled = shadowEnabled,
                            shadowElevation = shadowElevation,
                            shadowShapeRadius = shadowShapeRadius,
                            modifier = Modifier.weight(spaceWeight)
                                .onGloballyPositioned { handwritingAreas.writableKeys["space$part"] = it }
                                .reportTapBoundary("bottom:space:$part", "空格"),
                            onKeyPress = onKeyPress,
                            onKeyPressDown = onKeyPressDown,
                            onKeyRelease = onKeyRelease,
                            onVoiceModeChange = onVoiceModeChange,
                        )
                    }

                    if (rightPunctuation != null) {
                        if (isVoiceMode && !isVoiceSticky) DummyKeyButton(
                            backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                            modifier = Modifier.weight(bottom.punctuation)
                        ) else {
                            val rightMenu = KeyLongPressCatalog.bottomPunctuationMenu(
                                primary = rightPunctuation.primary,
                                alternate = rightPunctuation.alternate,
                                rightSide = true,
                                asciiMode = directEnglishPunct,
                            )
                            PunctuationKey(
                                rightPunctuation,
                                "qwerty-period-key",
                                rightSplit,
                                longPress = rightMenu.items,
                                longPressCenter = rightMenu.centerItems,
                                longPressFixed = true,
                                weight = periodKeyWeight,
                                punctId = "period",
                            )
                        }
                    }

                    // 注音对齐排列的 ㄦ 和删除键：同 Gboard 直线型，排在空格右边。
                    if (zhuyinAligned) {
                        if (isVoiceMode && !isVoiceSticky) {
                            DummyKeyButton(
                                backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight(zhuyinBottomKeyWeight)
                            )
                            DummyKeyButton(
                                backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight(zhuyinBottomKeyWeight)
                            )
                        } else {
                            KeyboardRowWithConfig(
                                modifier = Modifier.weight(zhuyinBottomKeyWeight).fillMaxHeight(),
                                keys = listOf(com.kingzcheung.xime.service.ZhuyinKeys.ALIGNED_BOTTOM_KEY),
                                longPressKeyMap = longPressKeyMap,
                                rowId = "zhuyin-bottom",
                                onKeyPress = onKeyPress,
                                config = KeyboardRowConfig(
                                    keyBackgroundColor = keyBackgroundColor,
                                    keyTextColor = keyTextColor,
                                    keyboardBackgroundColor = keyboardBackgroundColor,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                ),
                                isShifted = false,
                                isAsciiMode = isAsciiMode,
                                onSwipeStateChange = onSwipeStateChange,
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                onCommitText = onCommitText,
                                onGestureAction = onGestureAction,
                                configVersion = cfgVer,
                            )
                            deleteKey(Modifier.weight(zhuyinBottomKeyWeight).reportTapBoundary("bottom:zhuyin-delete", "删除"))
                        }
                    }

                    // 中/英切换 + 回车（硬编码 + 配置驱动）
                    if (isVoiceMode && !isVoiceSticky) {
                        // 紧凑一行不给语言键留格（权重 0），也就不画占位。
                        if (!compactBottomRow) DummyKeyButton(
                            backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                            modifier = Modifier.weight(bottom.language)
                        )
                        DummyKeyButton(
                            backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                            modifier = Modifier.weight(bottom.enter)
                        )
                    } else {
                        // earth — 从配置读取（紧凑一行或皮肤隐藏语言键时不画）；侧栏模板不受底排的隐藏开关影响。
                        if (!compactBottomRow && !languageHidden) languageKeySlot(
                            Modifier.weight(languageKeyWeight).reportTapBoundary("bottom:language", "语言")
                        )

                        // 回车 — 硬编码。按住 !@# 时另一根手指点回车、或从 !@# 拖到回车上松手：Ctrl+回车，发送（用户 11-03）。
                        // 按住 Shift 点回车、或从 Shift 拖到回车上松手：Shift+回车，换行（用户 11-04）。
                        // 只认手指按着的 Shift：自动大写、单次大写、大写锁定时的回车照常（不把句首回车变成换行）。
                        enterKeySlot(Modifier.weight(enterKeyWeight).reportTapBoundary("bottom:enter", "回车"))
                    }
                }
                }
            }

        }

    ShiftSlideLine(shiftSlideTargets, { shiftSlideTargets.keyboardBounds.topLeft },
        KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme), parentSize)

    // 语音模式中央麦克风图标
    if (isVoiceMode && !isVoiceSticky) {
        Box(
            modifier = parentSize,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "语音输入",
                tint = keyTextColor.copy(alpha = 0.6f),
                modifier = Modifier.size(64.dp)
            )
        }
    }
}

@Composable
private fun DummyKeyboardRow(
    keys: List<String>,
    weightedLetters: Boolean,
    /** 每个键的份数（14 键拆开时，见 [splitPairSpans]）；null 按 [letterKeySpan]。 */
    keySpans: List<Float>? = null,
    keyBackgroundColor: Color,
    keyboardBackgroundColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    splitAt: Int = -1,
    splitGap: Dp = 0.dp,
    splitRow: Int = 0,
    /** 分体中排右半补 G（同 [KeyboardRowWithConfig]）；为 true 时行尾留白 [endInset] 由这里计算，外层不再留。 */
    splitRightG: Boolean = false,
    endInset: Dp = 0.dp,
) {
    val customLayout = LocalCustomLayout.current
    val evenMerged = LocalEvenMergedKeys.current
    fun spanOf(key: String): Float =
        customLayout?.widths?.get(key) ?: letterKeySpan(key, weightedLetters, evenMerged)
    if (!splitRightG) {
        Row(
            modifier = modifier
                .fillMaxWidth(),
        ) {
            keys.forEachIndexed { index, key ->
                if (index == splitAt) SplitGapSpacer(splitRow, splitGap)
                DummyKeyButton(
                    backgroundColor = keyBackgroundColor,
                    modifier = Modifier.weight(keySpans?.getOrNull(index) ?: spanOf(key))
                )
            }
            if (splitAt == keys.size) SplitGapSpacer(splitRow, splitGap)
        }
        return
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = if (splitAt in 0..keys.size) splitGap.coerceAtMost(maxWidth) else 0.dp
        val unitWidth = (maxWidth - endInset - gap) / keys.size.coerceAtLeast(1)
        val homeRow = SplitKeyboardGeometry.homeRowWithRightG(keys, splitAt, !weightedLetters,
            gap.value, endInset.value, unitWidth.value)
        Row(Modifier.fillMaxWidth().padding(end = homeRow.endInset.dp)) {
            homeRow.keys.forEachIndexed { index, key ->
                if (index == splitAt) SplitGapSpacer(splitRow, homeRow.gap.dp)
                DummyKeyButton(
                    backgroundColor = keyBackgroundColor,
                    modifier = Modifier.weight(spanOf(key))
                )
            }
            if (splitAt == homeRow.keys.size) SplitGapSpacer(splitRow, homeRow.gap.dp)
        }
    }
}

@Composable
private fun DummyBottomRow(
    keys: List<String>,
    weightedLetters: Boolean,
    /** 每个键的份数（14 键拆开时）；null 按 [letterKeySpan]。 */
    keySpans: List<Float>? = null,
    keyBackgroundColor: Color,
    specialKeyBackgroundColor: Color,
    keyboardBackgroundColor: Color = Color.Transparent,
    sideKeyWeight: Float = 1.2f,
    endKeyWeight: Float = sideKeyWeight,
    letterWeight: Float = 7f,
    splitAt: Int = -1,
    splitGap: Dp = 0.dp,
) {
    val customLayout = LocalCustomLayout.current
    val evenMerged = LocalEvenMergedKeys.current
    fun spanOf(key: String): Float =
        customLayout?.widths?.get(key) ?: letterKeySpan(key, weightedLetters, evenMerged)
    Row(
        modifier = Modifier
            .fillMaxWidth(),
    ) {
        // geometry.shift_key 关掉时没有 Shift（份数 0），占位行也不画。
        if (sideKeyWeight > 0f) DummyKeyButton(
            backgroundColor = specialKeyBackgroundColor,
            modifier = Modifier.weight(sideKeyWeight)
        )
        val segments = if (splitAt < 0) listOf(keys) else listOf(keys.take(splitAt), keys.drop(splitAt))
        segments.forEachIndexed { segment, segmentKeys ->
            if (segment > 0) SplitGapSpacer(2, splitGap)
            Row(
                modifier = Modifier
                    .weight(if (splitAt < 0) letterWeight else segmentKeys
                        .sumOf { spanOf(it).toDouble() }.toFloat().coerceAtLeast(0.001f))
                    .fillMaxHeight(),
            ) {
                segmentKeys.forEach { key ->
                    DummyKeyButton(
                        backgroundColor = keyBackgroundColor,
                        modifier = Modifier.weight(keySpans?.getOrNull(keys.indexOf(key)) ?: spanOf(key))
                    )
                }
            }
        }
        DummyKeyButton(
            backgroundColor = specialKeyBackgroundColor,
            modifier = Modifier.weight(endKeyWeight)
        )
    }
}

@Composable
internal fun DummyKeyButton(
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(com.kingzcheung.xime.ui.theme.keyCapShape(LocalKeyCornerRadius.current))
            .background(frostedKeyColor(backgroundColor, Color.White,
                LocalKeyboardInputPreferences.current.frostedGlass, opacityScale = 0.5f))
    )
}

@Composable
fun KeyboardRowWithConfig(
    keys: List<String>,
    /** 每个键的份数，与 [keys] 一一对应（14 键拆开时，见 [splitPairSpans]）；null 按 [letterKeySpan]。 */
    keySpans: List<Float>? = null,
    onKeyPress: (String) -> Unit,
    config: KeyboardRowConfig,
    isShifted: Boolean,
    isAsciiMode: Boolean = false,
    @SuppressLint("ModifierParameter") modifier: Modifier = Modifier,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null,
    swipeDownHintsEnabled: Boolean = true,
    swipeUpHintsEnabled: Boolean = true,
    onCommitText: ((String) -> Unit)? = null,
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
    configVersion: Int = 0,
    edgeInset: Dp = 0.dp,
    edgeStartInset: Dp = edgeInset,
    edgeEndInset: Dp = edgeInset,
    /** 第一个键画到行首（标准 26 键第二排左侧延伸 A 键填满留白）。 */
    extendFirstKeyToEdge: Boolean = false,
    /** 最后一个键画到行尾（14 键的 l 与 p 右边对齐，或标准 26 键第二排右侧延伸 L 键填满留白）。 */
    extendLastKeyToEdge: Boolean = false,
    /** 分体：在第 [splitAt] 个键之前插入宽 [splitGap] 的中缝；-1 不分体。 */
    splitAt: Int = -1,
    splitGap: Dp = 0.dp,
    splitRow: Int = 0,
    /** 分体中排右半开头再放一个 G（设置「右半边也放 G 键」），见 [SplitKeyboardGeometry.homeRowWithRightG]。 */
    splitRightG: Boolean = false,
    /** 显示键 → 原始未拆分布局键（[longPressOriginalKeyMap]）；只长按这条线用，其余路径仍按显示键。 */
    longPressKeyMap: Map<String, String> = emptyMap(),
    /** 这行在键盘上的稳定标识：非字母键划界测量的 slotKey 要带它，才能同屏每颗键各自唯一。 */
    rowId: String = "",
) {
    val customLayout = LocalCustomLayout.current
    // 14 键合并键与自定义布局一样按字母数占位，和 26 键同一网格对齐。
    val weighted = customLayout != null || LocalFourteenKeyLayout.current
    // 「合并键均匀排布」打开时合并键少占、单字母键多占，整行宽度不变（见 [letterKeySpan]）；
    // 自建布局单独调过宽度的键优先按调过的格数。
    val evenMerged = LocalEvenMergedKeys.current
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val baseSpans = keySpans?.takeIf { it.size == keys.size }
        ?: keys.map { customLayout?.widths?.get(it) ?: letterKeySpan(it, weighted, evenMerged) }
    // 皮肤几何：单键宽度倍率（键名按小写字母，与皮肤键 id 一致）；未开启自定义时仍用原份数。
    val spans = if (!customKeyStyle.isActive) baseSpans
        else keys.mapIndexed { idx, k -> baseSpans[idx] * customKeyStyle.widthScaleFor(k.lowercase()) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val totalWeight = spans.sum().coerceAtLeast(1f)
    // 无间距键帽：行首行尾的留空归零（它既是键帽内缩，也算在键的宽度里；留着会让行首尾两个键变宽）。
    // 蜂窝布局的六边形靠这半格错位，不改。
    val seamless = KeyShapes.current.isSeamless && !LocalHoneycombKeys.current
    val startInset = if (seamless) 0.dp else edgeStartInset.coerceAtMost(maxWidth / 4)
    val endInset = if (seamless) 0.dp else edgeEndInset.coerceAtMost(maxWidth / 4)
    val gap = if (splitAt in 0..keys.size) splitGap.coerceAtMost(maxWidth) else 0.dp
    val unitWidth = (maxWidth - startInset - endInset - gap) / totalWeight
    // 没打开或不适用时原样返回：键、缝宽、行尾留白都不变。
    val homeRow = SplitKeyboardGeometry.homeRowWithRightG(keys, splitAt, splitRightG && !weighted,
        gap.value, endInset.value, unitWidth.value)
    val rowKeys = homeRow.keys
    val rowGap = homeRow.gap.dp
    val rowEndInset = homeRow.endInset.dp
    val letterGeometry = LocalLetterGeometry.current
    Row(
        modifier = Modifier.fillMaxWidth(),
    ) {
        rowKeys.forEachIndexed { index, key ->
            if (index == splitAt) SplitGapSpacer(splitRow, rowGap)
            val longPressKey = longPressKeyMap[key] ?: key
            // 行内混排的非字母键（自定义布局的标点等）也要参与落点校准划界；空位 `_` 不算键，不报。
            // 字母键（含合并键）走已有的字母几何登记，不在这里重复测量。
            val normalizedKey = key.lowercase()
            val isLetterKey = normalizedKey.isNotEmpty() && normalizedKey.all { it in 'a'..'z' }
            val cellModifier = Modifier.weight((unitWidth * (spans.getOrNull(index) ?: letterKeySpan(key, weighted, evenMerged)) +
                (if (index == 0) startInset else 0.dp) + (if (index == rowKeys.lastIndex) rowEndInset else 0.dp)).value.coerceAtLeast(1f))
                .testTag(if (index == homeRow.mirrorIndex) "qwerty-key-right:$key" else "qwerty-key:$key")
            val keyModifier = if (isLetterKey || key == com.kingzcheung.xime.settings.CustomKeyboardLayout.EMPTY_SLOT) cellModifier
                else cellModifier.reportTapBoundary("keyrow:$rowId:$index", key)
            // 补上的 G 不登记字母位置：滑行与邻键纠错仍只认左半那个 G。
            CompositionLocalProvider(LocalLetterGeometry provides if (index == homeRow.mirrorIndex) null else letterGeometry) {
                LetterKeyCap(
                    key = key,
                    modifier = keyModifier,
                    longPressKey = longPressKey,
                    isShifted = isShifted,
                    isAsciiMode = isAsciiMode,
                    config = config,
                    onKeyPress = onKeyPress,
                    onKeyPressDown = onKeyPressDown,
                    onKeyRelease = onKeyRelease,
                    swipeDownHintsEnabled = swipeDownHintsEnabled,
                    swipeUpHintsEnabled = swipeUpHintsEnabled,
                    onCommitText = onCommitText,
                    onGestureAction = onGestureAction,
                    onSwipeStateChange = onSwipeStateChange,
                    edgeContentPadding = PaddingValues(
                        start = if (index == 0 && !extendFirstKeyToEdge) startInset else 0.dp,
                        end = if (index == rowKeys.lastIndex && !extendLastKeyToEdge) rowEndInset else 0.dp,
                    ),
                )
            }
        }
        if (splitAt == rowKeys.size) SplitGapSpacer(splitRow, rowGap)
    }
    }
}

@Composable
internal fun ShiftCapsKeyButton(
    viewModel: KeyboardViewModel,
    shiftMode: ShiftMode,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    backgroundColor: Color,
    iconColor: Color,
    accentColor: Color,
    panelColor: Color,
    modifier: Modifier = Modifier,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** Shift 键分词（默认关）：返回 true 时点按是分词 '，键面写 [composingSplitLabel]；null 为普通 Shift。 */
    composingSplit: (() -> Boolean)? = null,
    /** 中文打拼音时写「分词」；英文等打单词时写 '（打的就是撇号）。 */
    composingSplitLabel: String = "分词",
    /** 返回 true 时点「分词」不再送 '（拼音末尾已经是分词符，#464）。 */
    splitRedundant: (() -> Boolean)? = null,
    /**
     * 点按送出的键（日语长音键「代替 Shift」：ー）；非 null 时键面写 [tapLabel]，按住满 [SHIFT_TAP_KEY_HOLD_MS] 才是按住 Shift，
     * 松手前没打别的键就照 Shift 的点按切换大小写（[shiftTapKeyLongPressAction]）。null 为普通 Shift。
     */
    tapKey: String? = null,
    tapLabel: String? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val targets = LocalShiftSlideTargets.current
    val dragSpace = LocalKeyDragSpace.current
    // 在这里读「是否在打拼音」，变化时只重组 Shift 键。
    val splitLabel = composingSplit?.invoke() == true
    val currentSplit by rememberUpdatedState(composingSplit)
    val currentSplitRedundant by rememberUpdatedState(splitRedundant)
    val suppressCursorMove = LocalSuppressCursorMove.current
    val currentPress by rememberUpdatedState(onKeyPressDown)
    // 松手给「按键抬起震动」，和字母键一样（用户 11-23）。
    val currentRelease by rememberUpdatedState(keyReleaseOrShared(null, onKeyPressDown != null))
    val currentKey by rememberUpdatedState(onKeyPress)
    val currentTapKey by rememberUpdatedState(tapKey)
    val currentGapLight by rememberUpdatedState(LocalKeyGapLight.current)
    // 「点一下 Shift 锁定大写」（默认关）：开着时点按直接锁定/解锁，见 [shiftTapAction]。
    val currentTapLocks by rememberUpdatedState(LocalKeyboardInputPreferences.current.shiftTapLocks)
    var bounds by remember { mutableStateOf(Rect.Zero) }

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    // 皮肤：颜色、圆角、内距、单键贴图与整图覆盖（Cj KeyboardLayout 2449–2462）。
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customSkin = customStyle.resolveSkinColors("shift", customStyleDark, backgroundColor, iconColor)
    val shiftSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        customStyle.resolveKeyImageFile("shift", customStyleDark),
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
    )
    val shiftSkinImageAlpha = customStyle.resolveKeyImageAlpha("shift", customStyleDark)
    val shiftUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "shift")
    val shiftUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val shiftLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("shift", customStyleDark, backgroundColor)
    val shiftPadding = customStyle.resolveVisualPadding("shift", scaledKeyVisualPadding())
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp
        else customStyle.resolveCornerRadius("shift", LocalKeyCornerRadius.current)
    val honeycombEdge = LocalHoneycombEdge.current
    val keyClipShape = remember(keyCornerRadius, honeycombEdge) {
        honeycombEdge?.let(::HalfHexagonShape) ?: com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius)
    }

    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha)
    }

    val baseColors = shiftKeyColors(backgroundColor, iconColor, accentColor, panelColor,
        frostedGlass, shiftMode, isPressed,
        legacyStateColor = if (isPressed) darkenColor(backgroundColor, 0.1f)
        else if (shiftMode == ShiftMode.CAPS) darkenColor(backgroundColor, 0.2f)
        else if (shiftMode == ShiftMode.SINGLE) darkenColor(backgroundColor, 0.1f)
        else backgroundColor,
        opacityScale = glassFunctionKeyScale(backgroundColor),
        functionDepth = glassFunctionKeyDepth(backgroundColor))
    val colors = if (customSkin != null) {
        val bg = customSkinStateFill(
            base = customSkin.first,
            ink = customSkin.second,
            isPressed = isPressed,
            darkenFactor = 0.12f,
        )
        // 透明键帽在大小写开启时用强调色写图标，除非皮肤另外指定了文字色（Cj 2491–2494）。
        val fg = if (customSkin.first.alpha < 0.05f &&
            (shiftMode == ShiftMode.SINGLE || shiftMode == ShiftMode.CAPS) &&
            customStyle.skinFor("shift", customStyleDark)?.textColorArgb == null
        ) accentColor else customSkin.second
        baseColors.copy(background = bg, foreground = fg)
    } else baseColors
    // 键帽底色透明时，有单键贴图或整图覆盖照旧算可见（Cj 2497）。
    val shiftCapVisible = shiftUnifiedOverlayImage != null || shiftSkinImage != null ||
        (customSkin?.first ?: colors.background).alpha > 0.01f
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density,
        colors.background, frostedGlass.enabled, shiftCapVisible, shiftSkinImage, shiftUnifiedOverlayImage) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && shiftCapVisible &&
            shiftSkinImage == null && shiftUnifiedOverlayImage == null) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
            val color = crispShadowColor(colors.background)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    // 液态玻璃：和字母键（keyGlow）同一条件，开着时 Shift 键帽也画玻璃亮边，不再只画视觉样式（11-19 用户「Shift 键还是没有液态玻璃」）。
    // 以前 Shift 不经过 keyGlow，只改过底色，玻璃边从来没画上。蜂窝布局照旧不画；键帽全透明且无贴图时不额外画玻璃框（Cj 2515）。
    val liquidCap = shiftCapVisible && frostedGlass.enabled && honeycombEdge == null && !LocalHoneycombKeys.current &&
        com.kingzcheung.xime.ui.theme.LiquidGlass.enabled(androidx.compose.ui.platform.LocalContext.current)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .testTag("shift-key")
            .onGloballyPositioned { bounds = Rect(dragSpace.point(it), it.size.toSize()) }
            .pointerInput(viewModel, targets) {
                var lastTap = Long.MIN_VALUE
                var typedAtLastTap = viewModel.typedCharacterCount
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    isPressed = true
                    suppressCursorMove.value = true
                    currentPress?.invoke("shift")
                    // An intervening letter breaks a double tap even if Shift started in uppercase.
                    if (viewModel.typedCharacterCount != typedAtLastTap) lastTap = Long.MIN_VALUE
                    // 点按另有用途时（长音键）不一按下就亮 Shift：按满时限才算按住，点按时整块键帽不闪大写。
                    val tapOutput = currentTapKey
                    // 键面已是「分词」（打拼音中）：这一按只管分词，不按住 Shift、不拖出大写，键盘不闪大写，
                    // 也不会按住打出大写字母把拼音打断（#464）。
                    val splitTap = tapOutput == null && currentSplit?.invoke() == true
                    var holding = tapOutput == null && !splitTap
                    // 按住 Shift 之前按下、还没抬的字母先按原样出（见 KeyPressOrder），不被这次 Shift 变成大写。
                    if (holding) KeyPressOrder.settleAll()
                    if (holding) viewModel.beginShiftHold()
                    var released = false
                    var dragged = false
                    var upTime = down.uptimeMillis
                    try {
                        while (true) {
                            // 拖出去以后不再计时（交给滑到字母上的大写），只等松手。
                            val event = if (holding || dragged || splitTap) awaitPointerEvent()
                                else withTimeoutOrNull((down.uptimeMillis + SHIFT_TAP_KEY_HOLD_MS - upTime).coerceAtLeast(1L)) { awaitPointerEvent() }
                            if (event == null) {
                                viewModel.beginShiftHold()
                                holding = true
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!holding) upTime = change.uptimeMillis
                            if (change.isConsumed) break
                            val pointer = bounds.topLeft + change.position
                            dragged = dragged || !bounds.contains(pointer) ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            if (dragged && !holding && !splitTap) {
                                viewModel.beginShiftHold()
                                holding = true
                            }
                            val target = if (dragged && !splitTap) targets?.move(bounds, pointer) else null
                            change.consume()
                            if (!change.pressed) {
                                released = true
                                upTime = change.uptimeMillis
                                // 这个键松手要生效了（分词、长音、切大小写）：比它早按下、还没抬的字母先出。
                                KeyPressOrder.settleAll()
                                // 键缝动效：从 Shift 拖到字母上松手，大写收到那个字母上（换成按键区里的位置）。
                                if (dragged && target != null && targets != null && targets.keyboardBounds.contains(target.bounds.center)) {
                                    currentGapLight?.aim(target.bounds.center - targets.keyboardBounds.topLeft)
                                }
                                if (dragged) target?.commit?.invoke()
                                break
                            }
                        }
                    } finally {
                        val used = holding && viewModel.endShiftHold()
                        targets?.finish()
                        isPressed = false
                        suppressCursorMove.value = false
                        currentRelease?.invoke()
                        if (tapOutput != null) {
                            // 长音键：点按送 ー；按住没打别的键松手，照 Shift 点按切换（小写→单次大写→锁定→小写）。
                            // 计时没赶上（松手事件先到）时按事件时间判断，不把长按当成点按。
                            if (released && !dragged && !used) {
                                if (!holding && upTime - down.uptimeMillis < SHIFT_TAP_KEY_HOLD_MS) currentKey(tapOutput)
                                else currentKey(shiftTapKeyLongPressAction(viewModel.shiftMode.value))
                            }
                            lastTap = Long.MIN_VALUE
                        } else if (splitTap) {
                            // 只有短按插入分词；长按、拖走无效果；末尾已经是分词符就不再连着加。
                            if (released && !dragged && !used && upTime - down.uptimeMillis < 350L &&
                                currentSplitRedundant?.invoke() != true) currentKey(SYLLABLE_SEPARATOR)
                            lastTap = Long.MIN_VALUE
                        } else if (released && !dragged && !used && upTime - down.uptimeMillis < 350L) {
                            // 打拼音时点按插入分词；不算进双击，连点两下不会锁成大写。
                            if (currentSplit?.invoke() == true) {
                                currentKey(SYLLABLE_SEPARATOR)
                                lastTap = Long.MIN_VALUE
                            } else {
                                val doubleTap = lastTap != Long.MIN_VALUE && down.uptimeMillis - lastTap in 0..viewConfiguration.doubleTapTimeoutMillis
                                val action = shiftTapAction(currentTapLocks, doubleTap)
                                currentKey(action)
                                typedAtLastTap = viewModel.typedCharacterCount
                                lastTap = if (action == "shift_single") upTime else Long.MIN_VALUE
                            }
                        } else lastTap = Long.MIN_VALUE
                    }
                }
            }
            .padding(shiftPadding)
            // 键缝动效：Shift 自己按下不画线，只登记位置，大写出现时从它扩开。
            .then(keyGapLightSource(GapLightKind.NONE, caseAnchor = true, visualPadding = shiftPadding))
            .then(run {
                // 键底色与贴图/整图覆盖同一层（Cj KeyboardLayout 2599–2607）：贴图盖在底色之上，仍在键帽裁切内。
                val capFill = Modifier.background(colors.background).drawKeyCapSkinImage(
                    unifiedOverlayImage = shiftUnifiedOverlayImage,
                    unifiedOverlayAlpha = shiftUnifiedOverlayAlpha,
                    singleKeyImage = shiftSkinImage,
                    singleKeyAlpha = shiftSkinImageAlpha,
                    isPressed = isPressed,
                    singleKeyBgOverlay = shiftLayeredSingleKeyBg,
                    singleKeyCrop = customStyle.resolveKeyImageCrop("shift", customStyleDark),
                )
                when {
                    // 无框、键帽全透明：不画材质描边（阴影已在 shadowModifier 里取消），只剩键底色与贴图。
                    KeyShapes.current.isBorderless || !shiftCapVisible ->
                        (if (honeycombEdge != null) Modifier.honeycombCap() else Modifier)
                            .clip(keyClipShape).then(capFill)
                    // 分割框：同样不画材质，改成每个键格内侧一圈细线。
                    KeyShapes.current.hasDividerFrame ->
                        (if (honeycombEdge != null) Modifier.honeycombCap() else Modifier)
                            .clip(keyClipShape).then(capFill)
                            .keyDividerFrame(candidateDividerColor(
                                com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.text ?: colors.foreground))
                    liquidCap -> Modifier.liquidGlassCap(shadowModifier.clip(keyClipShape).then(capFill), com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius))
                    else -> (if (honeycombEdge != null) Modifier.honeycombCap() else shadowModifier)
                        .clip(keyClipShape)
                        .then(capFill).visualMaterial(VisualStyles.current, com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius), com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED)
                }
            }),
        contentAlignment = Alignment.Center
    ) {
        // 空心箭头＝小写，实心＝下一个字母大写，实心加底横线＝大写锁定。
        // Shift 键分词开着并且在打拼音：键面写「分词」，点了就是它（印什么出什么）。
        if (splitLabel) Text(composingSplitLabel, color = colors.foreground,
            fontSize = if (composingSplitLabel.length > 1) 14.sp else 20.sp, maxLines = 1,
            modifier = Modifier.testTag("shift-key-split"))
        else if (tapLabel != null) {
            // 长音键：中间是 ー，右上角小箭头表示长按是 Shift（实心、带横线同普通 Shift 键）。
            Text(tapLabel, color = colors.foreground, fontSize = 20.sp, maxLines = 1,
                modifier = Modifier.testTag("shift-key-tap"))
            Icon(
                imageVector = ShiftKeyIcons.forMode(shiftMode),
                contentDescription = ShiftKeyIcons.description(shiftMode),
                tint = colors.foreground.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 5.dp).size(12.dp)
            )
        }
        else Icon(
            imageVector = ShiftKeyIcons.forMode(shiftMode),
            contentDescription = ShiftKeyIcons.description(shiftMode),
            tint = colors.foreground,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * 横屏紧凑版按键 — 主字符和上滑字符垂直堆叠居中
 */
@Composable
fun SwipeableKeyButtonLandscape(
    text: String,
    onClick: () -> Unit,
    letterGroup: String? = null,
    onLetterSelection: ((String) -> Unit)? = null,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    swipeText: String? = null,
    accentLongPressPriority: Boolean = false,
    symbolInputText: String? = null,
    symbolInputDownText: String? = null,
    swipeDownText: String? = null,
    swipeUpKeyLabel: String? = null,
    swipeDownKeyLabel: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onLongPressSelect: ((String) -> Unit)? = null,
    longPressItems: List<String>? = null,
    longPressCenterItems: List<String> = emptyList(),
    /** 气泡出来后往上推打开的「编辑」（长按气泡符号），见 [KeyButton] 的 onLongPressEdit。 */
    onLongPressEdit: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    swipeFontSize: androidx.compose.ui.unit.TextUnit = 10.sp,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
) {

    SwipeableKeyButton(text = text, onClick = onClick, letterGroup = letterGroup, onLetterSelection = onLetterSelection, backgroundColor = backgroundColor,
        followSymbolSwipeDirection = true,
        textColor = textColor, modifier = modifier, swipeText = swipeText, swipeDownText = swipeDownText,
        accentLongPressPriority = accentLongPressPriority,
        symbolInputText = symbolInputText, symbolInputDownText = symbolInputDownText,
        swipeUpKeyLabel = swipeUpKeyLabel, swipeDownKeyLabel = swipeDownKeyLabel,
        onSwipe = onSwipe, onSwipeDown = onSwipeDown, onPress = onPress, onRelease = onRelease,
        onLongPressSelect = onLongPressSelect, longPressItems = longPressItems, longPressCenterItems = longPressCenterItems,
        onLongPressEdit = onLongPressEdit,
        fontSize = if (fontSize == TextUnit.Unspecified) 14.sp else fontSize, swipeFontSize = swipeFontSize,
        onSwipeStateChange = onSwipeStateChange, shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
}

@Composable
fun CompactKeyboardRowWithConfig(
    keys: List<String>,
    onKeyPress: (String) -> Unit,
    config: KeyboardRowConfig,
    isShifted: Boolean,
    isAsciiMode: Boolean = false,
    modifier: Modifier = Modifier,
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null,
    swipeDownHintsEnabled: Boolean = true,
    swipeUpHintsEnabled: Boolean = true,
    onCommitText: ((String) -> Unit)? = null,
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    configVersion: Int = 0,
    /** 显示键 → 原始未拆分布局键（[longPressOriginalKeyMap]）；拿不到时按显示键，只影响长按。 */
    longPressKeyMap: Map<String, String> = emptyMap(),
) {
    Row(
        modifier = modifier
            .fillMaxSize(),
    ) {
        keys.forEach { key ->
            val longPressKey = longPressKeyMap[key] ?: key
            val compactKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
            val keyUpHints = compactKeyStyle.resolveUpCornerVisible(key, swipeUpHintsEnabled)
            val keyDownHints = compactKeyStyle.resolveDownCornerVisible(key, swipeDownHintsEnabled)
            // 「按键符号」给这个键设的上下滑动作（如 Z X C V 预设）：角标写动作名，动作由 SwipeableKeyButton 套用。
            val (boundUpLabel, boundDownLabel) = letterSwipeCornerLabels(key)
            val rawSwipeUpLabel = boundUpLabel ?: KeysConfigHelper.getSwipeUpLabel(key, isAsciiMode)
            val disableHiddenUpCorner = cornerSwipeDisabled(
                LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe, keyUpHints, !rawSwipeUpLabel.isNullOrEmpty())
            val swipeUpText = if (keyUpHints && !disableHiddenUpCorner) rawSwipeUpLabel else null
            val swipeUpAction = KeysConfigHelper.getSwipeUpAction(key, isAsciiMode)
            val swipeUpDisplay = if (boundUpLabel != null) DisplayMode.BOTH else KeysConfigHelper.getSwipeUpDisplay(key, isAsciiMode)
            val swipeUpKeyLabel =
                if (swipeUpDisplay != DisplayMode.BUBBLE && keyUpHints) swipeUpText else ""
            val swipeUpCommitValue = KeysConfigHelper.getSwipeUpCommitValue(key, isAsciiMode)
            val swipeDownRaw = KeysConfigHelper.getKeyGesture(key, isAsciiMode)?.swipeDown
            val swipeDownLabel = swipeDownRaw?.label?.takeIf { it.isNotEmpty() }
            val swipeDownAction = swipeDownRaw?.action
            val swipeDownValue = swipeDownRaw?.value
            val swipeDownDisplay = swipeDownRaw?.display ?: DisplayMode.BOTH
            val swipeDownBubbleText =
                if (swipeDownDisplay != DisplayMode.KEY && keyDownHints) swipeDownLabel else null
            val disableHiddenDownCorner = cornerSwipeDisabled(
                LocalKeyboardInputPreferences.current.hideCornerDisablesSwipe, keyDownHints, swipeDownLabel != null || boundDownLabel != null)
            val swipeDownKeyLabel = boundDownLabel?.takeIf { keyDownHints }
                ?: if ((swipeDownDisplay == DisplayMode.KEY || swipeDownDisplay == DisplayMode.BOTH) && keyDownHints) swipeDownLabel else null

            // 长按气泡的项、排在手下的项都按输入记忆一份：每次组合都新建列表，按键组件就会一直判定参数变了，
            // 整块键盘每按一键重刷一遍（见 [letterMenuCenterItems]）。
            val longPressConfig = KeysConfigHelper.getKeyGesture(longPressKey, isAsciiMode)?.longPress
            val longPressAccentLetters = KeysConfigHelper.longPressLetters(isAsciiMode)
            val longPressDisplay = (longPressConfig?.display ?: "key").takeIf {
                letterLongPressMenuAllowed(longPressKey, LocalKeyboardInputPreferences.current.letterLongPressMenu ||
                    LocalLetterGlide.current || longPressAccentLetters.isNotEmpty()) } ?: "key"
            val longPressLabels = remember(longPressKey, isShifted, longPressDisplay, longPressConfig, longPressAccentLetters) {
                if (longPressDisplay == "bubble") {
                    longPressConfig?.values?.map { longPressShownLabel(it.label, isShifted, longPressAccentLetters) }?.filter { it.isNotEmpty() }
                        ?.ifEmpty { null }
                } else null
            }
            val longPressCenterItems = remember(longPressKey, longPressLabels, isShifted, longPressAccentLetters) {
                letterMenuCenterItems(longPressKey, longPressLabels, isShifted, longPressAccentLetters)
            }
            // 非字母键（中排分号、撇号、注音等）接上长按气泡覆盖与上推编辑；纯字母键原样返回。
            val rowLongPress = resolveRowLongPressWithEdit(
                key = longPressKey,
                english = isAsciiMode,
                currentLabels = longPressLabels,
                currentCenterItems = longPressCenterItems,
            )
            val longPressGestureMap = if (longPressDisplay == "bubble") {
                longPressConfig?.values?.associateBy { longPressShownLabel(it.label, isShifted, KeysConfigHelper.longPressLetters(isAsciiMode)) }
            } else null

            val rawCommitValue = KeysConfigHelper.getKeyCommitValue(key, isAsciiMode)
            val commitValue = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(
                key, rawCommitValue, LocalFourteenKeyLayout.current, isShifted)
            val compactDisplayText = KeysConfigHelper.getKeyDisplayLabel(key, isAsciiMode,
                isShifted || LocalKeyboardInputPreferences.current.uppercaseKeyLabels).let { semicolonKeyLabel(key, isAsciiMode, it) }.let { longVowelKeyLabel(key, it, LocalLongVowelOnL.current) }
            val compactOnClick = remember(key, commitValue, onKeyPress) { { onKeyPress(commitValue) } }
            val compactOnPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
            val compactOnRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
            val compactOnSwipeDown: ((String) -> Unit)? = if (!disableHiddenDownCorner && swipeDownAction != null && swipeDownAction != GestureAction.NONE && swipeDownLabel != null) {
                remember(key, onKeyPress, onGestureAction, onCommitText, swipeDownAction, swipeDownValue, swipeDownLabel) {
                    val label = swipeDownLabel
                    { _: String ->
                        if (swipeDownAction == GestureAction.COMMIT) {
                            (onCommitText ?: onKeyPress)(swipeDownValue?.ifEmpty { label } ?: label)
                        } else {
                            onGestureAction?.invoke(
                                swipeDownAction,
                                swipeDownValue?.ifEmpty { label } ?: label!!)
                        }
                        Unit
                    }
                }
            } else null
            val compactOnLongPressSelect: ((String) -> Unit)? = remember(longPressKey, longPressGestureMap, onGestureAction, onCommitText, onKeyPress) { { selectedLabel: String ->
                val gesture = longPressGestureMap?.get(selectedLabel)
                if (gesture != null && gesture.action != GestureAction.COMMIT) {
                    onGestureAction?.invoke(
                        gesture.action!!,
                        gesture.value.ifEmpty { selectedLabel })
                } else {
                    // 气泡里显示的是 Shift 后的大写（È），送出的仍是原字母（è），大小写照点按一样由 Shift 决定。
                    commitLongPressChoice(gesture?.label ?: selectedLabel, onCommitText, onKeyPress, KeysConfigHelper.longPressLetters(isAsciiMode))
                }
                Unit
            } }

            SwipeableKeyButtonLandscape(
                text = compactDisplayText,
                letterGroup = if (isShifted) key.uppercase() else key,
                onLetterSelection = onKeyPress,
                onClick = compactOnClick,
                backgroundColor = config.keyBackgroundColor,
                textColor = config.keyTextColor,
                modifier = Modifier.weight(LocalCustomLayout.current?.widths?.get(key)
                    ?: if (LocalCustomLayout.current != null) key.length.toFloat() else 1f),
                swipeText = swipeUpText,
                accentLongPressPriority = longPressLabels != null && KeysConfigHelper.longPressLetters(isAsciiMode).isNotEmpty(),
                symbolInputText = if (disableHiddenUpCorner) null else symbolInputValue(swipeUpCommitValue, swipeUpAction),
                symbolInputDownText = if (disableHiddenDownCorner) null else symbolInputValue(swipeDownLabel, swipeDownAction),
                swipeDownText = if (disableHiddenDownCorner) null else swipeDownBubbleText,
                swipeUpKeyLabel = swipeUpKeyLabel,
                swipeDownKeyLabel = swipeDownKeyLabel,
                onSwipe = if (!disableHiddenUpCorner && swipeUpCommitValue != null && swipeUpAction != GestureAction.NONE) { {
                    if (swipeUpAction == null || swipeUpAction == GestureAction.COMMIT) {
                        (onCommitText ?: onKeyPress)(swipeUpCommitValue)
                    } else {
                        onGestureAction?.invoke(swipeUpAction, swipeUpCommitValue)
                    }
                    Unit
                } } else null,
                onSwipeDown = compactOnSwipeDown,
                onSwipeStateChange = onSwipeStateChange,
                onPress = compactOnPress,
                onRelease = compactOnRelease,
                onLongPressSelect = compactOnLongPressSelect,
                longPressItems = rowLongPress.items,
                longPressCenterItems = rowLongPress.centerItems,
                onLongPressEdit = rowLongPress.editAction,
                fontSize = config.fontSize,
                swipeFontSize = config.swipeFontSize,
                shadowEnabled = config.shadowEnabled,
                shadowElevation = config.shadowElevation,
                shadowShapeRadius = config.shadowShapeRadius,
            )
        }
    }
}

/** QWERTY 空格键 */
@Composable
private fun SpaceKey(
    schemaName: String,
    isAsciiMode: Boolean,
    isSttEnabled: Boolean,
    isVoiceMode: Boolean,
    voiceSticky: Boolean,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    modifier: Modifier = Modifier,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    onVoiceModeChange: ((Boolean) -> Unit)?,
) {

    SpaceKeyButton(onClick = { onKeyPress("space") }, backgroundColor = keyBackgroundColor,
        textColor = keyTextColor, schemaName = if (isAsciiMode) "英文" else schemaName,
        modifier = modifier, onPress = { onKeyPressDown?.invoke("space") },
        onRelease = { onKeyRelease?.invoke("space") }, isVoiceMode = isVoiceMode,
        voiceSticky = voiceSticky, isSttEnabled = isSttEnabled, onVoiceModeChange = onVoiceModeChange,
        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
}

/**
 * 长按菜单选中的小写字母当作点按：拼音组词中接到编码后面，不先上屏首选（h + 长按 g 不再变成「和g」）。
 * 其他字符（大写、变音字母、符号）照旧直接上屏。
 */
/**
 * 长按气泡里这个键盘自己的重音字母（è é ñ ä…）跟着 Shift 显示大写，和键帽一致（用户 11-09：Shift 后还显示 è é）。
 * 只改显示；ß 这类没有单个大写字母的照旧，标点、数字和别的语言的字母不动。
 */
internal fun longPressShownLabel(label: String, isShifted: Boolean, accentLetters: String): String {
    if (!isShifted || label.length != 1 || label[0] !in accentLetters || label[0].isUpperCase()) return label
    return label.uppercase().takeIf { it.length == 1 && it[0] in accentLetters } ?: label
}

internal fun commitLongPressChoice(label: String, onCommitText: ((String) -> Unit)?, onKeyPress: (String) -> Unit,
    accentLetters: String = "") {
    // 西班牙、德、法、俄语键盘长按出的 á、ä、ё 也是字母：像点按一样接进正在打的词，补全才认得出整个词；
    // 韩语长按出的 ㄲ 同样交给组字。大写的照旧直接上屏。
    val letter = label.length == 1 && (label[0] in 'a'..'z' ||
        !label[0].isUpperCase() && label[0] in accentLetters)
    if (letter) {
        // 特意选了小写：句首也不自动大写（#465）。
        com.kingzcheung.xime.service.ExplicitLowercase.mark(label)
        onKeyPress(label)
    } else (onCommitText ?: onKeyPress)(label)
}

/**
 * 键盘把按下的字母交给按键线程前套上 Shift：Shift 开着时长按气泡里特意选的小写（[explicitLowercase]）不再转成大写，
 * 也不按 Shift 处理（按着 Shift 长按 K 选 k 上屏 k，11-23 平板复测）；其余照旧由 Shift 决定大小写。
 */
internal fun shiftedKeyPress(key: String, shift: com.kingzcheung.xime.viewmodel.ShiftMode, explicitLowercase: Boolean): Pair<String, Boolean> =
    if (shift.isShifted && explicitLowercase && key.length == 1 && key[0] in 'a'..'z') key to false
    else shift.applyToKey(key) to shift.isShifted

/**
 * 26 键中文、英文的单字母键长按气泡里排在手指下的项：点按得不到的那个大小写在先（平时点按是小写，长按松手就是大写；
 * Shift 按着时反过来），另一个挨着。带声调、变音的字母往外排（群友 11-23）。气泡里没有这对大小写、
 * 或是字母语言键盘（[accentLetters] 不空：西班牙、德、俄语等，长按要的是 ñ、ä 这类）时不排，照旧。
 */
internal fun letterMenuCenterItems(key: String, labels: List<String>?, isShifted: Boolean, accentLetters: String): List<String> {
    if (labels == null || accentLetters.isNotEmpty() || key.length !in 1..2 || !key.all { it.lowercaseChar() in 'a'..'z' }) return emptyList()
    // 14 键合并键（qw）：两个大写在前、两个小写在后，松手不挪是左边那个字母的大写（11-24 长按方案）。
    val upper = key.map { it.uppercase() }
    val lower = key.map { it.lowercase() }
    if (!labels.containsAll(upper) || !labels.containsAll(lower)) return emptyList()
    return if (isShifted) lower + upper else upper + lower
}

/**
 * 字母键长按的大小写（及带音调字母）气泡默认关：它会打断上下拖动输入角标（用户 10-20）。
 * 打开“长按弹出字母气泡”才恢复；非字母键（标点、地球键等）的长按不受影响。
 */
internal fun letterLongPressMenuAllowed(key: String, enabled: Boolean): Boolean =
    // 字母键是 1～2 个字母（26 键 q、14 键 qw）；earth 之类的功能键名不算。
    enabled || key.length !in 1..2 || !key.all { it in 'a'..'z' || it in 'A'..'Z' }

/** 注音第四行末尾删除键的宽度（按一个注音键算）。 */
internal const val ZHUYIN_DELETE_KEY_WEIGHT = 1.5f

/** 键盘手写：识别完之后再等多久结束会话（毫秒）。这段时间里接着算写字，过了就重新按首笔判定。 */
private const val KEYBOARD_HANDWRITING_END_DELAY_MS = 600L

/**
 * 键盘手写区域判定用到的三个节点坐标：键盘根节点、控制行、删除键。
 * 普通持有类而不是 Compose state：只在布局回调里赋值、在触摸回调里读，赋值不需要引发重组。
 * 布局重建后字段可能指向已拆下的节点，[keyboardHandwritingRegionAt] 拿不到根节点时退回字母区。
 *
 * 公开而不是内部：笔画输入从键盘外沿那一层也要用同一份判定（见 [keyboardStrokeRegionAt]），
 * 那份表由键盘层建好、上下文相传下去。
 */
class KeyboardHandwritingAreas {
    var keyboard: LayoutCoordinates? = null
    var controlRow: LayoutCoordinates? = null
    var deleteKey: LayoutCoordinates? = null
    /** 第一笔不能起笔的功能键（Shift、!@#、123、地球、回车），按 id 记位置。 */
    val functionKeys = mutableMapOf<String, LayoutCoordinates>()
    /** 底排能起笔的键（空格、逗号、句号），剩下的底排键都算功能键。 */
    val writableKeys = mutableMapOf<String, LayoutCoordinates>()
}

/**
 * 起手点落在哪个区域（坐标：键盘根节点本地坐标，与 tracker 的 down/move/up 一致）。
 *
 * 删除键先判：它可能落在控制行之外（26 键在第三行末尾），先判不会误伤；顺序只是防御。
 * 功能键先于控制行：Shift 在字母区，不属于控制行。
 * 底排里只有空格和逗号句号能起笔，其余（!@#、123、地球、回车）归功能键。
 */
internal fun keyboardHandwritingRegionAt(
    areas: KeyboardHandwritingAreas, x: Float, y: Float,
): HandwritingRegion {
    val kc = areas.keyboard?.takeIf { it.isAttached } ?: return HandwritingRegion.LETTER
    val point = Offset(x, y)
    areas.deleteKey?.takeIf { it.isAttached }?.let { if (kc.localBoundingBoxOf(it).contains(point)) return HandwritingRegion.DELETE_KEY }
    if (areas.functionKeys.values.any { it.isAttached && kc.localBoundingBoxOf(it).contains(point) }) return HandwritingRegion.FUNCTION_KEY
    areas.controlRow?.takeIf { it.isAttached }?.let {
        if (kc.localBoundingBoxOf(it).contains(point)) {
            val writable = areas.writableKeys.values.any { key -> key.isAttached && kc.localBoundingBoxOf(key).contains(point) }
            return if (writable) HandwritingRegion.LETTER else HandwritingRegion.FUNCTION_KEY
        }
    }
    return HandwritingRegion.LETTER
}

/**
 * 键盘手写会话的收尾：识别完（CANDIDATES / NO_RESULT）或笔迹被清掉（IDLE）之后等一小会儿，
 * 再结束 tracker 的会话——这段时间里接着写仍算同一次手写（笔迹叠在一起重新认），
 * 过了时限再落笔就回到“首笔判定”，不用等用户点什么。
 *
 * 单独写成一个 composable 是为了只在这一小段里读 [HandwritingInputSession.phase]：
 * 它是个 mutableState，在 KeyboardLayout 函体里读会让整块键盘（几百个键）跟着重组。
 *
 * [generation] 是输入框那一代：换框时让正在跑的延迟作废重来，不会在新框已经落笔后拿旧计时结束会话。
 */
@Composable
private fun KeyboardHandwritingSessionEnd(
    session: HandwritingInputSession?,
    tracker: KeyboardHandwritingTracker?,
    generation: Any?,
) {
    if (session == null || tracker == null) return
    val phase = session.phase
    LaunchedEffect(phase, generation) {
        if (phase != HandwritingPhase.WRITING && phase != HandwritingPhase.WAITING && phase != HandwritingPhase.RECOGNIZING) {
            delay(KEYBOARD_HANDWRITING_END_DELAY_MS)
            tracker.endSession()
        }
    }
}
