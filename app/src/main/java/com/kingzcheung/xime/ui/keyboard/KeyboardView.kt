package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.originalRemainingStart
import com.kingzcheung.xime.service.isSingleCharacter
import androidx.compose.ui.zIndex

import androidx.compose.ui.draw.drawWithContent
import com.kingzcheung.xime.util.InputLatencyTrace

import androidx.compose.ui.platform.testTag

import android.content.res.Configuration
import com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult
import com.kingzcheung.xime.clipboard.ClipboardFavoriteStore
import com.kingzcheung.xime.clipboard.submitClipboardDraft
import com.kingzcheung.xime.service.QuickSendFormEditTextHolder
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingzcheung.xime.handwriting.HandwritingCandidate
import com.kingzcheung.xime.handwriting.KeyboardHandwritingTracker
import com.kingzcheung.xime.handwriting.renderStrokes
import com.kingzcheung.xime.handwriting.StrokePathCache
import com.kingzcheung.xime.handwriting.StrokeStyleParams
import com.kingzcheung.xime.keyboard.textMainType
import com.kingzcheung.xime.keyboard.underlyingPage
import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.keyboard.CtrlShortcuts
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.MainType
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.keyboard.PanelType
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.keyboard.ToolbarAction
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import com.kingzcheung.xime.keyboard.QuickActionLayout
import com.kingzcheung.xime.keyboard.resolveToolbarButtonItem
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.rime.isRadicalSession
import com.kingzcheung.xime.rime.shouldShow
import com.kingzcheung.xime.rime.shouldShowInExpanded
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.CandidateStrokePick
import com.kingzcheung.xime.service.highlightedCandidateIndex
import com.kingzcheung.xime.service.shownPreedit
import com.kingzcheung.xime.service.focusedT9AssociationIndex
import com.kingzcheung.xime.service.usesT9CandidateNavigation
import com.kingzcheung.xime.service.showsTypedEnglishWord
import com.kingzcheung.xime.service.ExpandedCandidatePager
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.gloss.CandidateGlossary
import com.kingzcheung.xime.ui.menubar.ClipboardView
import com.kingzcheung.xime.ui.menubar.SchemaListView
import com.kingzcheung.xime.ui.menubar.ToolbarCustomizeView
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.ui.theme.cySwapFadeIn
import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.util.PermissionHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

val LocalStretchFactor = compositionLocalOf { 1f }
val LocalSuppressCursorMove = compositionLocalOf { mutableStateOf(false) }
internal val LocalDeleteDrag = staticCompositionLocalOf<(() -> DeleteDragSession)?> { null }

/** How long startup may take before the loading panel shows "正在加载词库" and its progress bar. */
internal const val DEPLOY_NOTICE_DELAY_MS = 600L

/**
 * 留白快捷按钮的长按提示弹过哪一代：和业务代数（谁改的设置、存在设置页那三个键里）分开存，
 * 两边互不覆盖，升级、恢复备份也不会把业务代数当成已看过。
 */
private const val BOTTOM_LIFT_ENABLE_HINT_SEEN_KEY = "bottom_lift_actions_hint_seen_gen"
private const val BOTTOM_LIFT_LEFT_HINT_SEEN_KEY = "bottom_lift_left_hint_seen_gen"
private const val BOTTOM_LIFT_RIGHT_HINT_SEEN_KEY = "bottom_lift_right_hint_seen_gen"

/**
 * 首选上拖选改局部（PR #363）：26 键全拼和双拼都有（11-18 全拼也接上，原来只有双拼，全拼上找不到）；
 * 内置 14 键全拼、双拼也有（11-20：引擎按合并键编码对字，已能换词；按键换成合并键的大写代表字母，见 [sentenceEditKey]）。
 * 自建布局里每个键都只出一个字母的（没有双字母合并键，如乱序十七）也有，和 26 键一样（PR #516）。
 * 九键、自建双字母合并键布局等其它方案照旧用长按首选里的拆词重选，两种入口不同时出现。
 */
internal fun usesSentenceDragEdit(profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    (profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
        profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN) &&
        (profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC ||
            profile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 ||
            (profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.MERGED &&
                com.kingzcheung.xime.settings.KeysConfigHelper.isSingleLetterSection(profile.layout.id)))

/**
 * 九键全拼首选上的拖选（11-20）：九键的引擎处理器全进程只有一个，开不了隔离会话列词，所以不开改局部的面板，
 * 而是走长按拆词已有的九键重选：从拖选开头所在的词起重选，光标放到拖选最后一个字后面，候选栏就只给这几个字。
 * 和 26 键一样，有了拖选就不再出长按拆词。九键双拼的注释是全拼、对不上数字键数，不打开。
 */
internal fun usesT9DragReselect(profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN &&
        profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9

/**
 * 首选上拖选改局部默认开（11-24 他：「默认打开 你只能在6个字以上生效」；11-26 他：5 个字也要能改，门槛放到 5 个字），
 * 只给 5 个字以上的首选：更短的长按要能调词频、删词、固定位置，
 * 所以开关关着或首选不到 [SENTENCE_DRAG_MIN_CHARS] 个字时不接拖选，长按照旧出调词频的卡片，卡片上面那排分词点哪一段就从哪一段重选。
 */
internal const val SENTENCE_DRAG_MIN_CHARS = 5

internal fun sentenceDragApplies(firstCandidate: String?, enabled: Boolean): Boolean =
    enabled && (firstCandidate?.length ?: 0) >= SENTENCE_DRAG_MIN_CHARS

/**
 * 拖选改局部时按下的键接到编码后面的样子；不是编码键时为 null。26 键是小写字母；内置 14 键的合并键（qw）
 * 换成大写代表字母（Q），同打字时送给引擎的一样，l、m 和点选的单个字母照旧小写。
 */
internal fun sentenceEditKey(key: String, merged14: Boolean): String? = when {
    com.kingzcheung.xime.rime.MergedLetterInput.isGroup(key, merged14) -> key.first().uppercase()
    key.length == 1 && (key[0].lowercaseChar() in 'a'..'z' || key == ";" || key == "'") -> key.lowercase()
    else -> null
}

/** Keep choices for the unconfirmed suffix when an earlier candidate is selected. */
internal fun remainingSentenceSyllables(
    selected: List<com.kingzcheung.xime.rime.PinyinSyllableOption>, consumed: Int,
): List<com.kingzcheung.xime.rime.PinyinSyllableOption> = selected
    .filter { it.start >= consumed }
    .map { it.copy(start = it.start - consumed, end = it.end - consumed) }

/**
 * 候选栏用到的全部状态载体，打成一包交给 [KeyboardCandidateBar]。
 *
 * 字段顺序与原参数表一致，类型原样保留，全部是 val。
 *
 * 这里必须是 data class：调用方每次重组都会新建一个实例，接收方按结构相等判断参数有没有变，
 * 字段引用没变就算相等，整条候选栏照旧可以跳过；换成普通类则每次都不相等，
 * 父级一重组候选栏就整段重跑，上一单守住的组合隔离会被破掉。
 *
 * 没有加 @Stable / @Immutable，稳定性先交给编译器自己推断。
 */
private data class CandidateBarSources(
    val candidateState: State<CandidateState>,
    val glideRimePreview: State<RimeProcessResult?>,
    val glideEnglishPreview: State<GlideEnglishPreview?>,
    val glideCandidatePreview: State<String>,
    val candidateStrokeChars: MutableState<String>,
    val voiceAmplitudeState: State<Float>,
    val voiceSpectrumState: State<FloatArray>,
    val predictionTransition: kotlinx.coroutines.flow.StateFlow<Boolean>?,
    val candidatePageExpandedState: State<Boolean>,
    val candidatePageOpeningState: MutableIntState,
    val candidateStripExtendedState: State<Boolean>,
    val singleCharFilterState: State<Boolean>,
    val deletePendingState: MutableState<DeletePendingWord?>,
    val preeditEditSessionState: MutableState<com.kingzcheung.xime.rime.PinyinEditSession?>,
    val handwritingCandidatesState: MutableState<List<String>>,
    val visibleBarCandidatesState: MutableState<List<String>>,
    val visibleBarAssociationsState: MutableState<List<String>>,
    val visibleBarCandidateRevisionState: MutableLongState,
    val visibleBarUsesExpandedState: MutableState<Boolean>,
    val sentenceEditState: MutableState<com.kingzcheung.xime.service.SentenceEditSession?>,
    val sentenceCodeState: MutableState<String>,
    val sentenceWordState: MutableState<String>,
    val sentenceWordCodeState: MutableState<String>,
    val sentenceConfirmedState: MutableState<List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>>,
    val sentenceWordsState: MutableState<List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>>,
    val sentenceWordsCodeState: MutableState<String?>,
    val sentenceWordsSelectionState: MutableState<List<com.kingzcheung.xime.rime.PinyinSyllableOption>>,
    val sentenceSelectedState: MutableState<List<com.kingzcheung.xime.rime.PinyinSyllableOption>>,
    val sentenceReplaceOnTypeState: MutableState<Boolean>,
    val sentenceJustSelectedState: MutableState<Boolean>,
    val preeditOrigin: MutableState<PreeditOrigin?>,
    val sentenceDragOwnerState: MutableState<com.kingzcheung.xime.service.SentenceEditSession?>,
    val candidateBarScaleState: MutableFloatState,
)

/**
 * 键盘主界面里的那一条候选栏：主候选栏、展开态顶部那一行、手写页底部那条、面板工具栏都走这里。
 *
 * 这块原先写在 [KeyboardView] 函数体里的局部组合 lambda（renderCandidateBar）中。搬成顶层函数后
 * 组合边界不变：候选状态、滑行预览、笔画串这些每次按键都会变的值，仍然只在这条栏自己的组合范围里读，
 * 所以一次按键只重组这一条栏，不连带整块键盘。参数里传的是状态对象本身，不是读出来的值。
 *
 * 状态载体统一走 [sources] 一个参数：调用点只传一个引用，主方法不必为这次调用腾出一长串连续槽位。
 * 函数开头把它们接回与原块同名的局部变量，因此正文逐字未改，读写时机、remember 的 key 与副作用时机也都留在原处。
 */
@Composable
private fun KeyboardCandidateBar(
    // 要画的那一页：主键盘页、工具栏、面板工具栏都走这一条。
    barPage: KeyboardPage,
    // 候选栏用到的全部状态载体（候选数据、滑行预览、笔画串、语音、句内编辑…），三处调用共用一个实例。
    sources: CandidateBarSources,
    // 剩下的只读值与入口函数：按值传。
    candidateStrokeTable: CandidateStrokeTable?,
    state: KeyboardUiState,
    viewModel: KeyboardViewModel,
    callbacks: KeyboardCallbacks,
    page: KeyboardPage,
    inputPreferences: KeyboardInputPreferences,
    inlineEditor: InlineQuickActionEditor,
    inlineSuggestions: List<*>,
    hardwareCandidateHighlight: Int?,
    hardwareKeyboardConnected: Boolean,
    isHandwritingPage: Boolean,
    showHandwritingCandidates: Boolean,
    handwritingComments: List<String>,
    handwritingContext: android.content.Context,
    quickContext: android.content.Context,
    toolbarQuickActions: List<ToolbarAction>,
    toolbarFeedback: () -> Unit,
    startInlineEditing: (() -> Unit)?,
    keyBgColor: Color,
    accentColor: Color,
    candidateTextColor: Color,
    candidateSelectedTextColor: Color,
    dividerColor: Color,
    drawPreeditEditor: (@Composable () -> Unit)?,
    drawFloatingPreeditEditor: (@Composable (androidx.compose.ui.unit.Dp, Color, androidx.compose.ui.graphics.Shadow?) -> Unit)?,
    sentenceReplacement: (com.kingzcheung.xime.service.SentenceEditSession) -> String,
    applySentenceEdit: (Boolean) -> Unit,
    selectSentenceCandidate: (com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate) -> Unit,
    refreshSentenceWords: (com.kingzcheung.xime.service.SentenceEditSession) -> Unit,
    updateSentenceDrag: (Int, Int, Long) -> Unit,
    endSentenceDrag: () -> Unit,
    closeSentenceEdit: () -> Unit,
    closePreeditEditor: () -> Unit,
    openPreeditEditor: (Int?) -> Unit,
    selectHandwriting: (Int) -> Unit,
    clearHandwriting: () -> Unit,
) {
    // 接回与原块同名的局部变量：字段与原状态是同一个对象，读写时机与搬之前一致。
    val candidateState = sources.candidateState
    val glideRimePreview = sources.glideRimePreview
    val glideEnglishPreview = sources.glideEnglishPreview
    val glideCandidatePreview = sources.glideCandidatePreview
    val candidateStrokeChars = sources.candidateStrokeChars
    val voiceAmplitudeState = sources.voiceAmplitudeState
    val voiceSpectrumState = sources.voiceSpectrumState
    val predictionTransition = sources.predictionTransition
    val candidatePageExpanded by sources.candidatePageExpandedState
    var candidatePageOpening by sources.candidatePageOpeningState
    val candidateStripExtended by sources.candidateStripExtendedState
    val singleCharFilter by sources.singleCharFilterState
    var deletePending by sources.deletePendingState
    var preeditEditSession by sources.preeditEditSessionState
    var handwritingCandidates by sources.handwritingCandidatesState
    var visibleBarCandidates by sources.visibleBarCandidatesState
    var visibleBarAssociations by sources.visibleBarAssociationsState
    var visibleBarCandidateRevision by sources.visibleBarCandidateRevisionState
    var visibleBarUsesExpanded by sources.visibleBarUsesExpandedState
    var sentenceEdit by sources.sentenceEditState
    var sentenceCode by sources.sentenceCodeState
    var sentenceWord by sources.sentenceWordState
    var sentenceWordCode by sources.sentenceWordCodeState
    var sentenceConfirmed by sources.sentenceConfirmedState
    var sentenceWords by sources.sentenceWordsState
    var sentenceWordsCode by sources.sentenceWordsCodeState
    var sentenceWordsSelection by sources.sentenceWordsSelectionState
    var sentenceSelected by sources.sentenceSelectedState
    var sentenceReplaceOnType by sources.sentenceReplaceOnTypeState
    var sentenceJustSelected by sources.sentenceJustSelectedState
    val preeditOrigin = sources.preeditOrigin
    val sentenceDragOwnerState = sources.sentenceDragOwnerState
    val candidateBarScaleState = sources.candidateBarScaleState

    // 收起的候选栏滑到后面接上展开列表时，数据源同展开态（不打开展开页）。
    val expandedDataMode = (candidatePageExpanded || candidateStripExtended) &&
        candidateState.value.expandedCandidatesLoaded

    val cs = candidateState.value
    val liveGlide = glideRimePreview.value
    val englishGlide = glideEnglishPreview.value
    // 已经画出的笔画串：收起态候选栏和展开页都拿它筛，先读出来（为空表示没画）。
    val strokePrefix = candidateStrokeChars.value
    androidx.compose.runtime.SideEffect { com.kingzcheung.xime.service.KeyLatencyProbe.composed() }
    // 展开态候选栏数据源：全量列表（筛选态取单字子列表，仍是同源关系）。
    // 每项携带全量原索引：筛选态过滤掉词组后位置索引 ≠ 全局索引，
    // 点选/长按必须经 first 换算回全局索引，与展开页 globalIndices 同口径
    val railBase = if (expandedDataMode) {
        if (singleCharFilter) {
            cs.expandedCandidates.withIndex()
                .mapNotNull { (i, c) -> if (c.text.isSingleCharacter()) i to c else null }
        } else {
            cs.expandedCandidates.withIndex().map { it.index to it.value }
        }
    } else {
        emptyList()
    }
    // 展开态这一行就是展开页的第一行，和下面的候选走同一串笔画：不筛的话上面一排没画过的字、
    // 下面却是筛过的，展开页「接在栏里已显示的那几个之后」也会接错。一条都不剩就退回不筛。
    // 非空表示这一行真的在按笔画筛（空格提交首选也靠它判断）。
    val railStrokeKept = candidateStrokeTable
        ?.takeIf { expandedDataMode && strokePrefix.isNotEmpty() }
        ?.let { table -> railBase.filter { table.matches(it.second.text, strokePrefix) }.takeIf { it.isNotEmpty() } }
    val railExpanded = railStrokeKept ?: railBase
    // 释义模式只换显示用注释；点选仍按索引回到原候选数据（九键靠其中的拼音定位）。
    val glossRevision = CandidateGlossary.revision
    val glossChinese = !state.isAsciiMode && state.inputProfile.language == InputLanguage.CHINESE
    // 按住 Shift（屏幕键、物理键或九键长按“下一项”）时有英文的候选中英对调，此时点选上屏英文。
    val shiftModeNow by viewModel.shiftMode.collectAsStateWithLifecycle()
    val glossSwap = glossChinese &&
        CandidateGlossary.swapHeld(shiftModeNow == com.kingzcheung.xime.viewmodel.ShiftMode.HELD)
    // 拆字注音：展开态这一行用的是展开页数据（railExpanded），注释里已经是读音（见 RadicalReading），
    // 释义／Shift 对调不能再顶掉它；没注入读音时这个值也是 false，原路不变。
    val radicalReadingExpandedBar = expandedDataMode &&
        shouldShowInExpanded(LocalContext.current, isRadicalSession(cs.inputText, cs.isRadicalLookup))
    // 拆字注音（位置：候选旁边）：收起态的候选行里，注释已经是读音，同样不能被释义或 Shift 对调顶掉。
    // 上面那条只管用展开页数据的那一行；候选行与它是两条路，两边都得护着，否则开着释义时读音就变成英文了。
    val radicalReadingStrip = shouldShow(LocalContext.current,
        isRadicalSession(cs.inputText, cs.isRadicalLookup))
    // 收起态候选栏按已画的笔画筛：只留首字笔画对得上的候选。记的是原索引——筛过之后栏里的位置
    // 与引擎位置不再一一对应，点选、长按都要先经它换算回引擎索引，和展开态 railExpanded 的
    // first 是同一套用法。
    // 这一串为空表示不筛（位置就是原索引）：没画笔画、码表还没读到、展开态（上面 railExpanded 自己筛）、
    // 计算器、最近剪贴板，以及手写、滑行预览、句内编辑这些候选不从引擎候选列表来的分支。
    val strokeFilterable = sentenceEdit == null && !showHandwritingCandidates && !isHandwritingPage &&
        liveGlide == null && englishGlide == null && !cs.showsCalculator && !expandedDataMode &&
        !cs.isShowingRecentClipboard
    val strokeBarFilter = remember(cs.candidates, strokePrefix, candidateStrokeTable, strokeFilterable) {
        val table = candidateStrokeTable
        if (!strokeFilterable || strokePrefix.isEmpty() || table == null) null
        else cs.candidates.indices.filter { table.matches(cs.candidates[it], strokePrefix) }
            // 一笔都不剩就退回原候选：可能只是画错了一笔，也可能这个方案的字根本不在笔画表里
            // （日文罗马名之类），空候选栏一个都点不了，比多留几个候选更糟。
            .takeIf { it.isNotEmpty() }
    }
    // 拖选改的是引擎的首选（回调只给字符位置，不带候选索引）：笔画把真正的首选筛掉时，
    // 栏里第一个已经不是它，拖选会改到别的字上，只能等首选还在原位时再放行。
    val strokeKeepsFirstCandidate = strokeBarFilter == null || strokeBarFilter.first() == 0
    // 联想也按同一串笔画筛：九键没在组字时栏里只剩联想，空格上滑那时刚好用来画笔画。
    // 记的同样是原索引——筛过之后栏里的位置与引擎位置不再对应，点选要先经它换算回去。
    // 英文待定词不进：那个原词不在联想列表里，序号对不上。一条都不剩就当作没筛，和候选那边一致。
    val strokeAssociationFilterable = strokeFilterable && cs.pendingEnglishText.isEmpty()
    val strokeAssociationFilter = remember(
        cs.associationCandidates, strokePrefix, candidateStrokeTable, strokeAssociationFilterable) {
        val table = candidateStrokeTable
        if (!strokeAssociationFilterable || strokePrefix.isEmpty() || table == null) null
        else cs.associationCandidates.indices
            .filter { table.matches(cs.associationCandidates[it], strokePrefix) }
            .takeIf { it.isNotEmpty() }
    }
    // 候选行最左那一格显示的笔画：跟随「笔画编码显示成 一丨丿丶乛」，没画笔画时给空串（那一格不出现）。
    val strokeGlyphLabels = rememberStrokeGlyphLabels()
    val strokeBarLabel = when {
        strokePrefix.isEmpty() -> ""
        strokeGlyphLabels -> candidateStrokeLabel(strokePrefix)
        else -> strokePrefix
    }
    // 空格提交首选在服务层读这个结论（见 CandidateStrokePick）：栏里第一个显示的就是它，
    // 所以每重组一次就重新写一次，写空就是没在筛。
    // 撑开态栏里用的是全量列表，筛出来的那个是全局原索引，得单独给一份：
    // 两套筛选只有一套在生效（收起态那套要求 !expandedDataMode），所以这里二选一，不会互相覆盖；
    // 不单独给的话撑开之后结论被写成空，空格又去提交引擎第一个，跟栏里显示的第一个对不上。
    val strokeFirstPick = if (sentenceEdit != null || showHandwritingCandidates) null
        else if (expandedDataMode) railStrokeKept?.firstOrNull()?.first
        else strokeBarFilter?.firstOrNull()
    // 联想那一份直接用上面那串筛的结果：展开态、手写候选、句内编辑时它自己就是空。
    SideEffect {
        CandidateStrokePick.publish(strokeFirstPick, strokeAssociationFilter?.firstOrNull(), cs.engineRevision)
    }
    val candidateBarState = remember(
        cs.candidates, cs.candidateComments, cs.inputText, cs.preeditText, cs.isComposing,
        cs.associationCandidates, cs.pendingEnglishText, cs.englishFirstCompletionPending, cs.isShowingRecentClipboard, cs.hasNextPage,
        cs.calculatorCandidates, handwritingCandidates, handwritingComments, showHandwritingCandidates,
        railExpanded, expandedDataMode, isHandwritingPage, cs.smsVerificationCode, cs.clipboardImage, cs.clipboardExtractedCount,
        cs.candidateFocus, cs.engineRevision, cs.candidateActions, state.inputProfile,
        hardwareCandidateHighlight, glossRevision, glossChinese, glossSwap,
        liveGlide, englishGlide, sentenceEdit, sentenceCode, sentenceWord, sentenceWords, sentenceConfirmed,
        strokeBarFilter, strokeAssociationFilter, radicalReadingExpandedBar, radicalReadingStrip, cs.isRadicalLookup,
    ) {
        if (sentenceEdit != null) {
            val owner = sentenceEdit!!
            CandidateBarState.ChineseCandidates(
                candidates = listOf(owner.sentence(sentenceReplacement(owner))) + sentenceWords.map { it.text },
                comments = emptyList(), inputText = sentenceCode, preeditText = sentenceCode,
                hasMore = sentenceWords.isNotEmpty(),
            )
        } else if (showHandwritingCandidates) {
            CandidateBarState.AssociationOnly(
                candidates = handwritingCandidates,
                comments = handwritingComments,
                highlightIndex = 0,
            )
        } else if (isHandwritingPage) {
            CandidateBarState.Idle
        } else if (englishGlide != null) {
            CandidateBarState.AssociationOnly(candidates = englishGlide.candidates, highlightIndex = 0)
        } else if (liveGlide != null) {
            val texts = liveGlide.candidates.map { it.text }
            val comments = liveGlide.candidates.map { it.comment }
            val (shownTexts, shownComments) = when {
                glossSwap -> CandidateGlossary.swapped(texts, comments)
                glossChinese -> texts to CandidateGlossary.annotate(texts, comments)
                else -> texts to comments
            }
            CandidateBarState.ChineseCandidates(
                candidates = shownTexts, comments = shownComments,
                inputText = liveGlide.inputText, preeditText = liveGlide.preeditText,
                hasMore = liveGlide.hasNextPage,
            )
        } else if (cs.englishFirstCompletionPending && cs.pendingEnglishText.isNotEmpty() &&
            (state.isAsciiMode || state.inputProfile.typesLettersDirectly)) {
            CandidateBarState.Idle
        } else {
            // 计算器结果只看候选状态自己带的标记（GitHub #289），不受展开页数据影响。
            val calculator = cs.showsCalculator
            val expandedBar = expandedDataMode && !calculator
            val barTexts = if (expandedBar) railExpanded.map { it.second.text } else cs.candidates
            val barComments = if (expandedBar) railExpanded.map { it.second.comment } else cs.candidateComments
            // 跟着候选下标走的都要在这里一起挑：候选栏上显示的就是文本和注释两项
            // （自造词、纠错标记按词文本索引，不随位置走）；漏掉一项就会注释串到别的字上。
            val (keptTexts, keptComments) = if (strokeBarFilter == null) barTexts to barComments
            else strokeBarFilter.map { cs.candidates[it] } to
                strokeBarFilter.map { cs.candidateComments.getOrNull(it).orEmpty() }
            val (shownTexts, shownComments) = when {
                // 拆字读音（位置候选旁边／只在展开页）：这一行就是展开页的第一行，与页面其余候选同一规矩。
                radicalReadingExpandedBar -> keptTexts to keptComments
                // 候选行里的拆字读音：同一个道理，释义与 Shift 对调都不接。
                radicalReadingStrip -> keptTexts to keptComments
                glossSwap -> CandidateGlossary.swapped(keptTexts, keptComments)
                glossChinese -> keptTexts to CandidateGlossary.annotate(keptTexts, keptComments)
                else -> keptTexts to keptComments
            }
            CandidateBarState.from(
                candidates = shownTexts,
                candidateComments = shownComments,
                inputText = cs.inputText,
                preeditText = cs.shownPreedit(state.inputProfile),
                isComposing = cs.isComposing,
                associationCandidates = when {
                    // 筛选中换成筛后的那几项（这时也没有待定的英文原词）。
                    strokeAssociationFilter != null -> strokeAssociationFilter.map { cs.associationCandidates[it] }
                    cs.showsTypedEnglishWord -> listOf(cs.pendingEnglishText) + cs.associationCandidates
                    else -> cs.associationCandidates
                },
                isShowingRecentClipboard = cs.isShowingRecentClipboard,
                hasNextPage = cs.hasNextPage,
                isCalculatorActive = calculator,
                smsVerificationCode = cs.smsVerificationCode,
                clipboardImage = cs.clipboardImage,
                clipboardExtractedCount = cs.clipboardExtractedCount,
                // 筛过之后「下一项」的位序对不上栏里的位置，候选高亮就停在第一个。
                highlightIndex = if (expandedDataMode || strokeBarFilter != null ||
                    !cs.usesT9CandidateNavigation(state.inputProfile)) 0
                    else cs.highlightedCandidateIndex,
                // 实体键盘的高亮是引擎索引：笔画筛过之后位置对不上，先不给高亮（那一位可能已经被筛掉）。
                hardwareHighlightIndex = if (strokeBarFilter == null) hardwareCandidateHighlight else null,
                // 联想筛过时高亮同样对不上，先不给（那一项可能已经被筛掉）。
                associationHighlightIndex = if (strokeAssociationFilter == null) cs.focusedT9AssociationIndex
                    else null,
                // 英文补全不出 ▾，同 1.15.101（11-21 恢复）。
                expandAssociations = cs.pendingEnglishText.isEmpty(),
            )
        }
    }

    val predictionPending = predictionTransition?.collectAsStateWithLifecycle()?.value == true
    var previousBar by remember(state.inputSessionId) { mutableStateOf<CandidateBarState?>(null) }
    SideEffect {
        if (candidateBarState is CandidateBarState.ChineseCandidates || candidateBarState is CandidateBarState.AssociationOnly) {
            previousBar = candidateBarState
        } else if (candidateBarState is CandidateBarState.Idle && !predictionPending) {
            previousBar = null
        }
    }
    val holdingBar = predictionPending && candidateBarState is CandidateBarState.Idle && previousBar != null
    val correctionVisible = rememberCorrectionMarksVisible()
    val doublePinyinKeysShown = rememberDoublePinyinKeysShown()
    val correctionScheme = remember(state.currentSchemaId) {
        com.kingzcheung.xime.settings.DoublePinyinSchemes.find(state.currentSchemaId)
    }
    // 候选上方那行拼音不管「显示纠错标记」开没开都显示首选的纠正读音；候选旁边的只在开着时显示。
    val allCorrectionMarks = remember(cs.correctedCandidates, correctionScheme, doublePinyinKeysShown) {
        when {
            correctionScheme == null || !doublePinyinKeysShown -> cs.correctedCandidates
            else -> cs.correctedCandidates.mapValues { (_, marks) ->
                com.kingzcheung.xime.rime.CorrectionMarks.doublePinyin(marks, correctionScheme)
            }
        }
    }
    val correctionMarks = if (correctionVisible) allCorrectionMarks else emptyMap()
    // 贴边拼音的纠正读音可以关（#586）：关掉时照打的字母显示，和气泡一样。
    val lineCorrected = rememberPreeditLineCorrected()
    // 「拼音显示声调」：双拼显示按键时拼音是按键不是拼法，不标。
    val preeditToneData = rememberPreeditToneData(inputPreferences.preeditTones &&
        !(correctionScheme != null && doublePinyinKeysShown))
    // 「显示自造词角标」关着时不画小圆点，候选宽度也按没角标算；学习照常。
    val learnedMarkVisible = rememberLearnedMarkVisible()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalLearnedCandidates provides if (learnedMarkVisible) cs.learnedCandidates else emptySet(),
        LocalCorrectedCandidates provides correctionMarks,
        LocalPreeditLineCorrections provides if (lineCorrected) allCorrectionMarks else emptyMap(),
        LocalPreeditToneData provides preeditToneData,
        // 笔画方案的编码在组字区里自己画（11-23）。
        LocalStrokeGlyphDrawing provides (!state.isAsciiMode &&
            state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.STROKE),
        LocalSentenceSelection provides sentenceDragOwnerState,
        LocalPreeditOrigin provides preeditOrigin,
        LocalSentenceCandidateHighlight provides sentenceEdit?.let { owner ->
            val replacement = sentenceReplacement(owner)
            SentenceCandidateHighlight(owner.sentence(replacement), owner.start, owner.start + replacement.length)
        },
        LocalCorrectionFullScheme provides correctionScheme.takeIf { !doublePinyinKeysShown }) {
    ScaledCandidateBar(candidateBarScaleState.floatValue) {
    CandidateBar(
        modifier = Modifier.then(if (holdingBar) Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        .changes.forEach { it.consume() }
                }
            }
        } else Modifier)
            .clipboardPanelExpandGesture().drawWithContent {
            drawContent()
            InputLatencyTrace.finish(candidateState.value.traceEventId, "draw-submitted")
        },
        state = if (barPage is KeyboardPage.Overlay || candidateBarState is CandidateBarState.ClipboardDisplay &&
            (state.voiceSticky || state.isHandwritingMode || viewModel.hasTemporaryHandwriting))
            CandidateBarState.Idle else if (holdingBar) previousBar!! else candidateBarState,
        glidePreviewText = glideCandidatePreview.value,
        isGlidePreview = liveGlide != null || englishGlide != null,
        directEnglishInput = state.isAsciiMode || state.inputProfile.typesLettersDirectly,
        strokeLabel = strokeBarLabel,
        page = barPage,
        candidatePageExpanded = candidatePageExpanded,
        commentsAreGlosses = glossChinese && CandidateGlossary.isLoaded && !radicalReadingStrip,
        // 数字键在服务层按引擎索引取候选，筛过之后栏里的序号与它对不上，标出来只会点错字。
        showNumberLabels = hardwareKeyboardConnected && !state.isAsciiMode && cs.pendingEnglishText.isEmpty() &&
            !showHandwritingCandidates && !expandedDataMode && strokeBarFilter == null,
        isFloatingMode = state.isFloatingMode,
        isVoiceSticky = state.voiceSticky,
        voiceAmplitude = voiceAmplitudeState.value,
        voiceSpectrum = voiceSpectrumState.value,
        voiceRecognitionState = state.voiceRecognitionState,
        voicePluginName = state.voicePluginName,
        toolbarActions = toolbarQuickActions,
        visuals = CandidateBarVisuals(
            backgroundColor = Color.Transparent,
            textColor = candidateTextColor,
            dividerColor = dividerColor,
            accentColor = accentColor,
            selectedTextColor = candidateSelectedTextColor,
            isDarkTheme = state.isDarkTheme,
            preeditBackgroundColor = keyBgColor,
        ),
        callbacks = CandidateBarCallbacks(
            onVisibleCandidatesChanged = {
                visibleBarCandidates = it
                visibleBarCandidateRevision = cs.engineRevision
                visibleBarUsesExpanded = expandedDataMode
            },
            onVisibleAssociationsChanged = { visibleBarAssociations = it },
            onReorderToolbar = if (inlineEditor.active) null else callbacks.onUpdateToolbarButtons,
            // 点最左那格已画的笔画：清空笔画，候选回到完整列表。
            // 两件事必须一起做：只清笔画串的话候选栏恢复了，空格提交却还是上一个筛出来的字。
            onStrokeLabelClick = {
                toolbarFeedback()
                candidateStrokeChars.value = ""
                CandidateStrokePick.clear()
            },
            onCancelInput = {
                if (sentenceEdit != null) {
                    closeSentenceEdit()
                    viewModel.setCandidatePageExpanded(false)
                    return@CandidateBarCallbacks
                }
                closePreeditEditor()
                toolbarFeedback()
                viewModel.setCandidatePageExpanded(false)
                if (showHandwritingCandidates) {
                    clearHandwriting()
                } else if (candidateBarState is CandidateBarState.AssociationOnly &&
                    cs.pendingEnglishText.isEmpty() && callbacks.onClearAssociation != null) {
                    callbacks.onClearAssociation.invoke()
                } else {
                    callbacks.onKeyPress("clear_composition", false)
                }
            },
            onDismissClipboardPreview = {
                toolbarFeedback()
                callbacks.onDismissClipboardPreview?.invoke()
            },
            onOpenClipboard = {
                toolbarFeedback()
                callbacks.onDismissClipboardPreview?.invoke()
                viewModel.showOverlay(OverlayRoute.Clipboard(0))
            },
            onClipboardImageSelect = callbacks.onClipboardImageSelect,
            onExpandClipboardImages = callbacks.onExpandClipboardImages,
            onCandidateSelect = select@{ index ->
                if (sentenceEdit != null) {
                    if (index == 0) applySentenceEdit(true)
                    else if (sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected) sentenceWords.getOrNull(index - 1)?.let { selectSentenceCandidate(it) }
                    return@select
                }
                if (liveGlide != null || englishGlide != null) return@select
                if (!showHandwritingCandidates && !callbacks.isCandidateSnapshotCurrent(cs)) return@select
                closePreeditEditor()
                if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                    selectHandwriting(index)
                } else if (expandedDataMode && !cs.showsCalculator) {
                    // 展开态候选栏数据源=全量列表（筛选态为其单字子列表）：
                    // 位置索引经 railExpanded 换算全局索引再走全局链路
                    val globalIndex = railExpanded.getOrNull(index)?.first
                    if (globalIndex != null) {
                        callbacks.onGlobalCandidateSelect?.invoke(globalIndex)
                    }
                } else {
                    // 笔画筛过之后位置≠引擎索引：和展开态 railExpanded 一样，先换算回去再走原链路，
                    // 上面那条 isCandidateSnapshotCurrent 照旧管着这一批候选是不是还在。
                    callbacks.onCandidateSelect(strokeBarFilter?.getOrNull(index) ?: index)
                }
            },
            onCandidateStripScrolled = {
                if (sentenceEdit != null) return@CandidateBarCallbacks
                // 展开着滑候选栏：收起展开页，候选栏接着用展开列表滑下去，同一个候选不出现两次。
                if (candidatePageExpanded) {
                    viewModel.setCandidateStripExtended(true)
                    viewModel.setCandidatePageExpanded(false)
                }
            },
            onCandidateStripNearEnd = {
                // 只在引擎第一页、没有键盘焦点时接：展开列表从第一个候选排起，位置才对得上。
                if (!candidatePageExpanded && !showHandwritingCandidates && cs.hasNextPage &&
                    !cs.hasPrevPage && cs.candidateFocus == null) callbacks.onExtendCandidateStrip?.invoke()
            },
            onCandidateLongPress = { index ->
                if (sentenceEdit != null) return@CandidateBarCallbacks
                // 手写候选：读手写列表（不是引擎列表），长按＝忘掉这个字从手写里学到的笔迹
                val handwritingWord = if (showHandwritingCandidates) handwritingCandidates.getOrNull(index) else null
                val railEntry = if (expandedDataMode && !showHandwritingCandidates) railExpanded.getOrNull(index) else null
                // 取词、判断是不是首选、删词都用原索引：笔画筛过之后栏里的位置靠它换算，
                // 展开态用 railExpanded 里的全局索引，两样都没有时位置就是原索引。
                val barIndex = railEntry?.first ?: strokeBarFilter?.getOrNull(index) ?: index
                val word = railEntry?.second?.text
                    ?: cs.candidates.getOrNull(barIndex)
                if (showHandwritingCandidates) {
                    if (!handwritingWord.isNullOrEmpty()) deletePending = DeletePendingWord(handwritingWord,
                        "忘掉「$handwritingWord」从手写里学到的笔迹？内置的写法和训练样本照常能认。") {
                        com.kingzcheung.xime.handwriting.HandwritingTemplates.forget(handwritingContext, handwritingWord)
                    }
                } else if (!word.isNullOrEmpty()) {
                    val parts = sentenceParts(callbacks, cs, word, first = barIndex == 0, state.inputProfile, inputPreferences.sentenceDragEdit)
                    deletePending = DeletePendingWord(word, pin = pinChoice(callbacks, cs, word), parts = parts) {
                        if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                        if (railEntry != null) {
                            callbacks.onGlobalCandidateDelete?.invoke(railEntry.first)
                        } else {
                            callbacks.onCandidateDelete?.invoke(barIndex)
                        }
                    }
                }
            },
            onSentenceSelectionChange = { start, end -> updateSentenceDrag(start, end, cs.engineRevision) },
            onSentenceSelectionEnd = { endSentenceDrag() },
            onSentenceSelection = if (sentenceEdit == null && !showHandwritingCandidates && !glossSwap &&
                !state.isAsciiMode && usesSentenceDragEdit(state.inputProfile) && strokeKeepsFirstCandidate &&
                !expandedDataMode && sentenceDragApplies(cs.candidates.firstOrNull(), inputPreferences.sentenceDragEdit)) { start, end ->
                callbacks.onOpenSentenceEdit?.invoke(start, end, cs.engineRevision) { owner ->
                    if (owner != null && callbacks.isCandidateSnapshotCurrent(cs)) {
                        closePreeditEditor()
                        sentenceEdit = owner
                        sentenceCode = owner.originalCode
                        sentenceWord = owner.originalWord
                        sentenceWordCode = owner.originalCode
                        sentenceReplaceOnType = true
                        sentenceJustSelected = false
                        callbacks.onSentencePreview?.invoke(owner, sentenceCode)
                        refreshSentenceWords(owner)
                        viewModel.setCandidatePageExpanded(true)
                    } else if (callbacks.isCandidateSnapshotCurrent(cs)) {
                        android.widget.Toast.makeText(quickContext, "这句话暂时无法按字对应编码", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            } else if (sentenceEdit == null && !showHandwritingCandidates && !glossSwap && !state.isAsciiMode &&
                usesT9DragReselect(state.inputProfile) && callbacks.onReselectSentenceRange != null &&
                !expandedDataMode && sentenceDragApplies(cs.candidates.firstOrNull(), inputPreferences.sentenceDragEdit)) { start, end ->
                val sentence = cs.candidates.firstOrNull()
                if (sentence != null && callbacks.isCandidateSnapshotCurrent(cs))
                    callbacks.onReselectSentenceRange?.invoke(sentence, start, end)
            } else null,
            onClearAssociation = {
                toolbarFeedback()
                if (showHandwritingCandidates) {
                    clearHandwriting()
                } else {
                    callbacks.onClearAssociation?.invoke()
                }
            },
            onLogoClick = {
                toolbarFeedback()
                viewModel.showOverlay(OverlayRoute.Menu)
            },
            onBack = {
                toolbarFeedback()
                if (inlineEditor.active) inlineEditor.cancel()
                if (page is KeyboardPage.Overlay) {
                    viewModel.backFromOverlay()
                } else if (isHandwritingPage) {
                    callbacks.onHandwritingToggle?.invoke()
                } else if (showHandwritingCandidates) {
                    clearHandwriting()
                } else if (page is KeyboardPage.Panel) {
                    viewModel.exitPanel()
                } else {
                    viewModel.setCandidatePageExpanded(false)
                }
            },
            onHideKeyboard = {
                toolbarFeedback()
                callbacks.onHideKeyboard?.invoke()
                viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
            },
            onSaveQuickActions = {
                toolbarFeedback()
                callbacks.onUpdateQuickActions?.invoke(inlineEditor.finish())
            },
            onEditQuickActions = startInlineEditing,
            onCollapseCandidates = {
                toolbarFeedback()
                viewModel.setCandidatePageExpanded(false)
            },
            onShowMoreCandidates = {
                toolbarFeedback()
                candidatePageOpening++
                viewModel.setCandidatePageExpanded(true)
                // 拉取跨页全量候选（展开页数据源，含首次展开）
                if (sentenceEdit == null && candidateBarState !is CandidateBarState.AssociationOnly) callbacks.onRequestExpandedCandidates?.invoke()
            },
            onInputTextClick = {
                if (candidateState.value.inputText.isNotEmpty()) {
                    callbacks.onClipboardSelect?.invoke(candidateState.value.inputText)
                }
            },
            onAssociationSelect = select@{ index ->
                if (englishGlide != null || liveGlide != null) return@select
                if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                    selectHandwriting(index)
                } else {
                    // 栏里的位置要换算回引擎序号：筛过之后两者不再一一对应，找不到就按原序号走。
                    callbacks.onAssociationSelect?.invoke(strokeAssociationFilter?.getOrNull(index) ?: index)
                    // 展开着点栏里的联想和点展开页里的一样：上屏后收起。
                    if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                }
            },
        ),
        inlineSuggestions = if (barPage is KeyboardPage.Overlay) emptyList<Any>() else inlineSuggestions,
        showPreeditPreview = preeditEditSession == null,
        inlinePreeditEditor = drawPreeditEditor,
        floatingPreeditEditor = drawFloatingPreeditEditor,
        onEditPreedit = if (liveGlide == null && englishGlide == null && glideCandidatePreview.value.isEmpty() && !state.isAsciiMode && !isHandwritingPage &&
            com.kingzcheung.xime.rime.PinyinEditBuffer.supports(state.currentSchemaId) &&
            callbacks.onOpenPreeditEditor != null) ({ letters: Int? ->
            // 点在拼音哪里，打开会话时就在同一条队列任务里直接定位到该光标，不先画旧光标。
            openPreeditEditor(letters)
        }) else null,
    )
    }
    }
    }

@Composable
fun KeyboardView(
    viewModel: KeyboardViewModel,
    state: KeyboardUiState,
    callbacks: KeyboardCallbacks,
    modifier: Modifier = Modifier,
    inlineSuggestions: List<*> = listOf<Any>(),
    resizeOverlay: (@Composable () -> Unit)? = null,
    onCardPositioned: (left: Int, top: Int, right: Int, bottom: Int) -> Unit = { _: Int, _: Int, _: Int, _: Int -> },
    /** 悬浮卡片外四角角标把手的热区（窗口坐标），宿主并进触摸区；角标没亮时为空表。 */
    onCornerHandlesPositioned: (List<android.graphics.Rect>) -> Unit = {},
    candidateState: State<CandidateState> = remember { mutableStateOf(CandidateState()) },
    predictionTransition: kotlinx.coroutines.flow.StateFlow<Boolean>? = null,
    glideCandidatePreview: State<String> = remember { mutableStateOf("") },
    glideRimePreview: State<RimeProcessResult?> = remember { mutableStateOf(null) },
    glideEnglishPreview: State<GlideEnglishPreview?> = remember { mutableStateOf(null) },
    voiceAmplitudeState: State<Float> = remember { mutableFloatStateOf(0f) },
    voiceSpectrumState: State<FloatArray> = remember { mutableStateOf(FloatArray(16)) },
    /**
     * 非按键交互（符号/表情面板、菜单栏、候选栏按钮等）的振动钩子。
     * 按键本身的反馈走 onKeyPressDown 回调（服务层 FeedbackManager），
     * 此处只覆盖没有经过按键回调链路的点击交互，宿主按按键振动同款语义实现。
     */
    onHapticFeedback: (() -> Unit)? = null,
    /** 固定键盘底边的系统留白，与 Service 正常显示分支完全相同。 */
    fixedBottomInsetDp: Int = 0,
    fixedHeightRange: IntRange? = null,
    inputSessionManagedByHost: Boolean = false,
    /** Index in the displayed candidate source, including the expanded page's optional filter. */
    hardwareCandidateHighlight: Int? = null,
    /** Number shortcuts are useful only while a physical keyboard is connected. */
    hardwareKeyboardConnected: Boolean = false,
    /** Exact fixed-mode destination supplied by the service; absent means docking is unavailable. */
    dockTarget: KeyboardDockTarget? = null,
    onPreviewArrangePositioned: ((android.graphics.Rect) -> Unit)? = null,
    previewLetterLayout: Boolean = false,
    // Older hosts can discard the separate window touch region when the lock moves into the footer.
    onFloatingLockPositioned: ((android.graphics.Rect?) -> Unit)? = null,
) {
    if (onFloatingLockPositioned != null) {
        LaunchedEffect(onFloatingLockPositioned) { onFloatingLockPositioned(null) }
    }
    // 状态栏按钮走一次完整按键反馈，声音和振动均由用户设置控制。
    val toolbarFeedback = { callbacks.onKeyPressDown?.invoke("toolbar"); Unit }
    // Docking defaults also depend on reloaded gaps when the visible size stays unchanged.
    KeysConfigHelper.configVersion.collectAsStateWithLifecycle().value
    val pageKeyboardState by viewModel.keyboardState.collectAsStateWithLifecycle()
    // The host publishes language and scheme together. Navigation can still carry the previous
    // letter keyboard for a frame after a switch. Use the host for both key routing and rendering.
    val hostLetterLayout = inputSessionManagedByHost && state.currentSchemaId.isNotEmpty() &&
        (pageKeyboardState == KeyboardLayoutState.English || pageKeyboardState == KeyboardLayoutState.Chinese)
    val keyboardState = if (previewLetterLayout || hostLetterLayout) initialKeyboardLayoutState(state.isAsciiMode, state.currentSchemaId) else pageKeyboardState
    val pickedKaomoji = remember(state.inputSessionId) { ArrayDeque<String>() }
    val sessionPage by viewModel.page.collectAsStateWithLifecycle()
    val page = if (previewLetterLayout) KeyboardPage.Main(MainType.FULL) else sessionPage
    val underlyingPage = page.underlyingPage()
    val overlayVisibility = remember { MutableTransitionState(false) }
    overlayVisibility.targetState = page is KeyboardPage.Overlay
    val overlayVisible = overlayVisibility.currentState || overlayVisibility.targetState || !overlayVisibility.isIdle
    // The same host also retains the toolbar and panel throughout the closing animation.
    var retainedOverlay by remember { mutableStateOf<KeyboardPage.Overlay?>(null) }
    (page as? KeyboardPage.Overlay)?.let { if (retainedOverlay != it) retainedOverlay = it }
    val textLayout by viewModel.lastMainLayout.collectAsStateWithLifecycle()
    val candidatePageExpandedState = viewModel.candidatePageExpanded.collectAsStateWithLifecycle()
    val candidatePageExpanded by candidatePageExpandedState
    val candidatePageOpeningState = remember { mutableIntStateOf(0) }
    var candidatePageOpening by candidatePageOpeningState
    val candidateStripExtendedState = viewModel.candidateStripExtended.collectAsStateWithLifecycle()
    val candidateStripExtended by candidateStripExtendedState
    // 符号页与数字页同属键盘页：直接换页，不走工具覆盖层的揭幕动画，也不在动画期间吞掉点击。
    val symbolPageSwap = ((page as? KeyboardPage.Overlay) ?: retainedOverlay)?.route is OverlayRoute.Symbol
    val overlayReveal = rememberKeyboardPanelRevealState(page is KeyboardPage.Overlay, overlayVisibility,
        instant = symbolPageSwap)
    val candidateReveal = rememberKeyboardPanelRevealState(candidatePageExpanded)
    val singleCharFilterState = viewModel.singleCharFilter.collectAsStateWithLifecycle()
    val singleCharFilter by singleCharFilterState

    // 候选展开页自动收起：编码删空（无候选也无联想）时不留空页。
    // 展开态是候选栏的在位扩展（非 Overlay），删除实时更新页内候选，删空即回到键盘。
    CollapseEmptyCandidatePage(candidatePageExpanded, candidateState, callbacks.isDeleteDragging) {
        viewModel.setCandidatePageExpanded(false)
    }
    val viewState by viewModel.viewState.collectAsStateWithLifecycle()
    val isLandscape = if (state.isFloatingMode) false
        else LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    SideEffect {
        val isHandwriting = underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING
        val active = isHandwriting || (
            (keyboardState is KeyboardLayoutState.Chinese || keyboardState is KeyboardLayoutState.Stroke || keyboardState is KeyboardLayoutState.T9Pinyin)
            && underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.FULL
        )
        if (!previewLetterLayout) callbacks.onKeyboardModeChange?.invoke(active)
    }

    val t9Controller = remember(viewModel) {
        viewModel.bindT9Controller(callbacks)
    }
    val nineFuzzyReadings = rememberNineKeyFuzzyReadings(state.currentSchemaId, state.inputProfile)
    SideEffect {
        viewModel.bindT9Controller(callbacks)
        t9Controller.fuzzyReadings = nineFuzzyReadings
    }

    LaunchedEffect(inputSessionManagedByHost, state.inputSessionId, state.t9ResetSignal) {
        // The service synchronizes before accepting input. A delayed effect from an old
        // composition must not roll that editor boundary back to an obsolete session.
        if (!inputSessionManagedByHost) viewModel.synchronizeInputSession(
            state.inputSessionId, state.t9ResetSignal, state.isAsciiMode, state.currentSchemaId
        )
    }

    LaunchedEffect(state.isAsciiMode, state.currentSchemaId, previewLetterLayout) {
        if (previewLetterLayout) return@LaunchedEffect
        FileLogger.i("XimeKeyboard", "AsciiModeChanged: isAsciiMode=${state.isAsciiMode}, schemaId=${state.currentSchemaId}, kb=$keyboardState, vs=$viewState, page=$page")
        viewModel.dispatch(
            KeyboardDispatchAction.AsciiModeChanged(state.isAsciiMode, state.currentSchemaId)
        )
    }

    // 键盘 ascii 同步点（attach/detach）：键盘上下文切换时，
    // 先保存离开键盘的记忆，再按进入键盘的记忆同步引擎。
    var lastAsciiContext by remember { mutableStateOf<AsciiKeyboardContext?>(null) }
    val inSettingsPreview = onPreviewArrangePositioned != null
    LaunchedEffect(viewState, inSettingsPreview) {
        val prevContext = lastAsciiContext
        val curContext = viewState.asciiContext()
        lastAsciiContext = curContext
        if (inSettingsPreview || prevContext == null || prevContext == curContext) return@LaunchedEffect
        viewModel.asciiStateMachine.saveMemory(prevContext, state.isAsciiMode)
        val target = viewModel.asciiStateMachine.targetFor(curContext, state.isAsciiMode)
        if (target != null) {
            FileLogger.i("XimeKeyboard", "ascii sync: ${prevContext.name}(${state.isAsciiMode}) -> ${curContext.name}($target)")
            callbacks.onKeyPress("ime_switch", false)
        }
    }

    LaunchedEffect(keyboardState) {
        FileLogger.i("XimeKeyboard", "keyboardState switched: $keyboardState, vs=$viewState, page=$page, ascii=${state.isAsciiMode}")
    }

    val kbShadow = KeysConfigHelper.getKeyboardShadow()
    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    val palette = com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(state.themeId, state.isDarkTheme)
    val keyboardBgColor = palette.background
    val keyBgColor = palette.key
    val keyTextColor = palette.text
    val accentColor = palette.accent
    val themeScheme = KeyboardThemes.getRenderingScheme(state.themeId)
    val themeSpecialKeyColor = KeyboardThemes.getSpecialKeyColor(state.themeId, state.isDarkTheme)
    // 悬浮拖动条颜色：键盘背景（渐变取各色平均，纯色取本色）与按键文字色各半，始终不透明。
    val floatingDragIndicatorColor = remember(themeScheme, state.isDarkTheme, keyboardBgColor, keyTextColor) {
        val bg = themeScheme.keyboardBackground
        val hexes = if (bg != null && bg.type == "gradient") (if (state.isDarkTheme) bg.colorsDark ?: bg.colors else bg.colors) else null
        val base = if (!hexes.isNullOrEmpty()) {
            val colors = hexes.map { Color(0xFF000000 or it) }
            Color(colors.map { it.red }.average().toFloat(), colors.map { it.green }.average().toFloat(),
                colors.map { it.blue }.average().toFloat())
        } else keyboardBgColor.copy(alpha = 1f)
        lerp(base, keyTextColor.copy(alpha = 1f), 0.5f)
    }
    val specialKeyBgColor = palette.function
    val specialKeyTextColor = palette.functionText
    val candidateTextColor = palette.candidateText
    val candidateSelectedTextColor = palette.selectedText
    val dividerColor = if (state.isDarkTheme) androidx.compose.ui.graphics.Color(0xFF3C4043) else androidx.compose.ui.graphics.Color(0xFFDADCE0)

    val clipboardTab = (page as? KeyboardPage.Overlay)?.let {
        (it.route as? OverlayRoute.Clipboard)?.tab
    } ?: 0
    val footerDp = LocalConfiguration.current.floatingFooterHeightDp
    val screenW = LocalConfiguration.current.screenWidthDp
    val screenH = LocalConfiguration.current.screenHeightDp
    val wideFloating = !isT9Schema(state.currentSchemaId) && state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD && keyboardState !is KeyboardLayoutState.Stroke
    val keyboardContext = androidx.compose.ui.platform.LocalContext.current
    val portraitHeight = SettingsPreferences.getKeyboardHeightDp(androidx.compose.ui.platform.LocalContext.current, false)
    // Service resolves normal geometry before sizing the IME window; expanded panels keep that width.
    val cardWidthDp = state.keyboardWidthDp.takeIf { it > 0 } ?: resolvedFloatingWidth(
        screenWidth = screenW,
        screenHeight = screenH,
        height = LocalClipboardPanelExpansion.current?.collapsedHeight ?: state.keyboardHeightDp,
        portraitHeight = portraitHeight,
        wide = wideFloating,
        overrideWidth = if (state.resizePreviewWidthDp > 0) state.resizePreviewWidthDp else state.floatingWidthDp,
    )
    val floatScaleFactor = if (state.isFloatingMode) cardWidthDp.toFloat() / screenW.toFloat() else 0.85f
    // 调节态不再读取 window 坐标，也不再依赖 onGloballyPositioned 回灌。
    // 预览矩形直接使用 KeyboardView 根容器的本地坐标；真实卡片、边框、命中共用这一份 Rect。
    val resizeActive = resizeOverlay != null
    val opacityEditingState = remember(resizeActive) { mutableStateOf(false) }
    val resizeControlDensity = LocalDensity.current
    val storedInputPreferences = rememberKeyboardInputPreferences(state.isDarkTheme)
    // 屏幕太窄（手机竖屏）时分体自动用完整键盘：整个键盘（字母区、中缝、调节框）都按不分体排；
    // 转到够宽的方向再分开。存着的「分体键盘」不改。
    val splitFitsScreen = SplitKeyboardGeometry.fitsScreen(LocalConfiguration.current.screenWidthDp)
    val inputPreferences = remember(storedInputPreferences, splitFitsScreen) {
        if (storedInputPreferences.splitKeyboardEnabled && !splitFitsScreen)
            storedInputPreferences.copy(splitKeyboardEnabled = false) else storedInputPreferences
    }
    // 「ing 放在 Shift 键上」决定 26 键第二排补不补分号键；只由输入法自己的键盘交给 KeysConfigHelper（设置页的预览不改它）。
    LaunchedEffect(inputPreferences.doublePinyinSemicolonOnShift) {
        com.kingzcheung.xime.settings.KeysConfigHelper.setSemicolonOnShift(inputPreferences.doublePinyinSemicolonOnShift)
    }
    // 分体中缝：服务提供同一份测量，触摸区与玻璃模糊也据此避开中缝。
    val splitKeyboardGap = LocalSplitKeyboardGap.current ?: remember { SplitKeyboardGap() }
    val splitGapPreview = remember(resizeActive) { mutableStateOf<Float?>(null) }
    // 面板或展开候选盖住字母键盘时，不能在它们上面挖出中缝。
    // 两半靠中缝的角和卡片外侧四角同一圆角：悬浮四角圆，固定看「顶部圆角」「底部圆角」（GitHub #78）。
    val splitCornerPx = with(LocalDensity.current) { FloatingKeyboardCardCorner.toPx() }
    val splitRoundedTop = rememberRoundedKeyboardTop()
    val splitRoundedBottom = rememberRoundedKeyboardBottom()
    SideEffect {
        splitKeyboardGap.updateExposed(!(candidatePageExpanded || overlayVisible))
        splitKeyboardGap.updateFilled(inputPreferences.fillBlankAreas)
        splitKeyboardGap.updateCorners(splitCornerPx, state.isFloatingMode || splitRoundedTop,
            state.isFloatingMode || splitRoundedBottom)
    }
    val keyboardLayerOpacity = state.keyboardOpacity
    val previewModifier = if (resizeOverlay != null && !state.isFloatingMode) Modifier.graphicsLayer {
        alpha = keyboardLayerOpacity
        compositingStrategy = CompositingStrategy.Offscreen
    } else Modifier
    // 动态背景：背景图换到最底下单独一层（KeyboardBackgroundMotionLayer），每帧只动这一层；面板或展开候选盖住键盘时钟停。
    val backgroundMotion = com.kingzcheung.xime.ui.theme.LocalKeyboardBackgroundMotion.current
        ?.takeIf { !state.handwritingExpanded }
    val backgroundImageSlot = remember(backgroundMotion != null) {
        if (backgroundMotion != null) com.kingzcheung.xime.ui.theme.BackgroundImageSlot() else null
    }
    if (backgroundMotion != null) SideEffect { backgroundMotion.covered = candidatePageExpanded || overlayVisible }
    // Compose background and keys into the same layer before applying opacity.
    // 动态背景开着：键盘本体单独一层。背景每动一帧，导航条、玻璃键这些按动态背景画的地方要重画，
    // 每次都会让整个界面的根重新录一遍；不在这层里时整块键盘（每个键的底、阴影）都跟着重录（11-23 平板：每帧主线程约 10 ms）。
    // 单独一层后根只录一句「画这一层」，这层本身不动就不重录。不改样子：没有透明度、不离屏。
    val motionIsolation = if (backgroundMotion != null) Modifier.graphicsLayer() else Modifier
    val contentModifier = if (state.handwritingExpanded) previewModifier else motionIsolation.then(previewModifier)
    // 背景单独一段：悬浮时在卡片里往下画到拖动条底（bleedBottomOut/In），整张卡片一张图。
    val contentPaint = if (state.handwritingExpanded) null else Modifier
        .keyboardBackground(themeScheme.keyboardBackground, state.isDarkTheme, keyboardBgColor,
            imageSlot = backgroundImageSlot)
        .splitGapCutout(splitKeyboardGap)
    val panelMaterial = Modifier.inheritKeyboardBackground(!state.handwritingExpanded)
    // 面板透出键盘本身的背景时（玻璃，或图片、渐变主题），面板下面的按键要挖掉；见 panelSeesKeyboardBackground。
    val panelsSeeKeyboardBackground = panelSeesKeyboardBackground(inputPreferences.frostedGlass.enabled,
        themeScheme.keyboardBackground)
    // 全屏手写时表情、编辑(方向)等面板回到手写页非全屏时的大小（11-05），不再铺满整个屏幕。
    val handwritingOverlaySlot = handwritingPanelSlot(state.handwritingExpanded, state.handwritingNormalHeightDp,
        state.handwritingControlsWidthDp, state.handwritingControlsOffsetX, state.keyboardWidthDp, state.keyboardHeightDp)
    val floatingBottomClearance = remember(state.isFloatingMode) { mutableFloatStateOf(0f) }
    // 上拉变悬浮后接着跟手：换模式时这一层不变，由它接着读手指。
    val undockFollow = remember { KeyboardUndockFollow() }
    // 键缝动效的语音音量条：只交给光层一个取音量的函数，音量在光层里读，变了不重组键盘。没在听时是 0。
    val gapLightListening = androidx.compose.runtime.rememberUpdatedState(
        state.voiceRecognitionState == com.kingzcheung.xime.speech.RecognitionState.LISTENING)
    val gapLightVoice: () -> Float = remember(voiceAmplitudeState) {
        { if (gapLightListening.value) microphoneLevel(voiceAmplitudeState.value) else 0f }
    }
    val inlineMotionScope = rememberCoroutineScope()
    val inlineEditor = remember(state.inputSessionId) { InlineQuickActionEditor(inlineMotionScope) }
    var showInlineSaveHint by remember(state.inputSessionId) { mutableStateOf(false) }
    LaunchedEffect(inlineEditor.active) {
        showInlineSaveHint = inlineEditor.active
        if (inlineEditor.active) {
            kotlinx.coroutines.delay(2500)
            showInlineSaveHint = false
        }
    }
    LaunchedEffect(page) {
        if ((page as? KeyboardPage.Overlay)?.route != OverlayRoute.Menu && inlineEditor.active) inlineEditor.cancel()
    }
    // 设置里「在菜单里直接编辑」关着时，菜单右上角不出编辑按钮，和以前一样；编辑中被关掉就放弃这次编辑。
    val inlineEditingEnabled = rememberInlineQuickActionEditing()
    LaunchedEffect(inlineEditingEnabled) { if (!inlineEditingEnabled && inlineEditor.active) inlineEditor.cancel() }
    val punctuationFull = !state.isAsciiMode && !state.inputProfile.language.typesLettersDirectly && (state.schemaSwitches.firstOrNull { it.name == "full_shape" }?.currentIndex?.let { it == 1 }
        ?: SettingsPreferences.punctuationFullWidth(androidx.compose.ui.platform.LocalContext.current, true))
    // 打开了「跟随全角半角」的字母键角标按它换写法（KeysConfigHelper.getKeyGesture）；在画键之前更新。
    com.kingzcheung.xime.settings.KeysConfigHelper.cornerFullWidth = punctuationFull
    // 按住空格说话滑到右上角锁定：空格和键区右上角浮出的锁按钮共用这一份状态（SpaceVoiceLock）。
    val spaceVoiceLock = remember { SpaceVoiceLockState() }
    // 工具栏剪贴板图标的当前位置与它的一次性长按提示：图标真画出来了才知道锚到哪儿，也才提示。
    var toolbarClipboardBounds by remember { mutableStateOf(Rect.Zero) }
    var toolbarClipboardHint by remember { mutableStateOf<String?>(null) }
    val reportToolbarBounds: (String, Rect) -> Unit = { id, rect ->
        if (id == ToolbarButton.CLIPBOARD.id && toolbarClipboardBounds != rect) toolbarClipboardBounds = rect
    }
    CompositionLocalProvider(
        LocalInlineQuickActionEditor provides inlineEditor,
        LocalToolbarActionBounds provides reportToolbarBounds,
        LocalSpaceVoiceLock provides spaceVoiceLock,
        LocalKeyGapLightVoice provides gapLightVoice,
        LocalKeyboardUndockFollow provides undockFollow,
        LocalKeyboardResizeOpacityEditing provides opacityEditingState.takeIf { resizeActive },
        LocalSplitKeyboardGap provides splitKeyboardGap,
        LocalDpPerMillimeter provides rememberDpPerMillimeter(),
        LocalSplitGapPreview provides splitGapPreview.takeIf { resizeActive },
        LocalFloatingBottomClearance provides if (state.isFloatingMode) floatingBottomClearance else null,
        com.kingzcheung.xime.ui.theme.LocalMaterialPalette provides
            com.kingzcheung.xime.ui.theme.MaterialPalette(keyboardBgColor, accentColor),
        LocalKeyboardExplicitWidth provides (state.keyboardWidthDp > 0 || (!state.isFloatingMode && (state.fixedWidthDp > 0 || resizeActive))),
        LocalModeSlotWeight provides if (
            page.textMainType() != MainType.HANDWRITING &&
            (textLayout is KeyboardLayoutState.Chinese || textLayout is KeyboardLayoutState.English) &&
            (state.isAsciiMode || state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD) &&
            !(inputPreferences.splitKeyboardEnabled && supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode))
        ) 0.5f else 0.8f,
        LocalKeyCornerRadius provides kbKey.cornerRadius.dp,
        // 汉字按当前输入语言的写法画（见 inputTextLocaleTag）：注音按台湾字形（#371：大陆字形把 ㄧ 画成竖线），
        // 简体按大陆字形，日语、韩语各按自己的；日文系统上打中文不再是日本写法。系统字体没有那种字形时不变。
        androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.let { base ->
            inputTextLocaleTag(state.inputProfile.language, state.inputProfile.scheme, inputPreferences.traditionalOutput)
                ?.let { base.copy(localeList = remember(it) { androidx.compose.ui.text.intl.LocaleList(it) }) } ?: base
        },
        LocalTextModeLabel provides when {
            page.textMainType() == MainType.HANDWRITING -> state.inputProfile.language.displayName
            textLayout is KeyboardLayoutState.English -> "ABC"
            state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD ||
                com.kingzcheung.xime.service.JapaneseTyping.usesKanaCase(state.currentSchemaId, false) -> "あいう"
            else -> state.inputProfile.language.displayName
        },
        LocalKeyboardPunctuation provides if (state.isCalculatorMode &&
            state.inputProfile.language != com.kingzcheung.xime.settings.InputLanguage.JAPANESE) null else KeyboardPunctuation(
            // 全角/半角只作用于中文与日文：英文键盘（含不开 ascii 的英文单词方案）的键面提示与上滑标点保持半角
            full = punctuationFull,
            japanese = state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.JAPANESE,
            chinese = !state.isAsciiMode && state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE),
        LocalKeyboardInputPreferences provides inputPreferences,
        LocalDeleteDrag provides callbacks.startDeleteDrag.takeUnless {
            page.textMainType() == MainType.HANDWRITING || !inputPreferences.swipeDistanceDelete },
        LocalEnterKeyColors provides KeyboardKeyColors(KeyboardThemes.getEnterKeyColor(state.themeId, state.isDarkTheme), specialKeyTextColor),
        LocalFunctionKeyColors provides KeyboardKeyColors(specialKeyBgColor, specialKeyTextColor),
        LocalKeyboardInputActions provides KeyboardInputActions(
            englishLetters = state.isAsciiMode,
            onLetterSwipeAction = { action ->
                when {
                    action.startsWith("text:") -> callbacks.onCommitText?.invoke(action.removePrefix("text:"))
                    action == "clipboard" -> viewModel.showOverlay(OverlayRoute.Clipboard(0))
                    else -> callbacks.onToolbarEditingAction?.invoke(action)
                }
            },
            onCursorMove = callbacks.onCursorMove,
            onCursorMoveVertical = callbacks.onCursorMoveVertical,
            // 进入移光标时键盘不压淡、不盖字（用户 11-15：遮罩把键缝动效挡住了）；提示写在空格自己上面（SpaceKeyButton）。
            onCursorModeChange = { if (it) callbacks.onPreeditCursorMove?.invoke("preedit_cursor:0") },
            onVoiceModeChange = callbacks.onVoiceModeChange,
            onVoiceToggle = callbacks.onVoiceStickyToggle,
            onVoiceHoldEnd = callbacks.onVoiceHoldEnd,
            onVoiceHoldCancel = callbacks.onVoiceHoldCancel,
            isSttEnabled = state.isSttEnabled,
            schemas = com.kingzcheung.xime.settings.InputModes.available(state.schemas),
            currentInputModeId = com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode),
            fieldNativeModeId = state.currentSchemaId.takeIf { state.isAddressField },
            onSwitchSchema = callbacks.onSwitchSchema,
            onCommitText = callbacks.onCommitText,
            onKeyFeedbackEffect = callbacks.onKeyFeedbackEffect,
            onCommitExactText = callbacks.onCommitExactText,
            isVoiceMode = state.isVoiceMode,
            voiceSticky = state.voiceSticky,
        ),
    ) {
    // 留白快捷按钮在屏幕上的位置（root 坐标）：用来判断按钮是否真的画出来、提示气泡锚到哪儿。
    var bottomLiftLeftBounds by remember { mutableStateOf(Rect.Zero) }
    var bottomLiftRightBounds by remember { mutableStateOf(Rect.Zero) }
    var bottomLiftHintHostBounds by remember { mutableStateOf(Rect.Zero) }
    var bottomLiftLeftHint by remember { mutableStateOf<String?>(null) }
    var bottomLiftRightHint by remember { mutableStateOf<String?>(null) }
    // 调节态的坐标宿主。Service 在“悬浮 + 调节”时把这一层扩成整个可用 IME 区域；
    // 因而这里的 (0,0) 就是卡片与调节框共同使用的唯一坐标原点。
    BoxWithConstraints(modifier = Modifier.undockFollowTracker(undockFollow).then(modifier).fillMaxSize()) {
        val hostWidthPx = with(resizeControlDensity) { maxWidth.toPx() }
        val hostHeightPx = with(resizeControlDensity) { maxHeight.toPx() }
        val dragBarPx = with(resizeControlDensity) { footerDp.dp.toPx() }

        val hostLandscape = screenW > screenH
        val hostHeightDp = maxHeight.value.roundToInt().coerceAtLeast(1)
        val heightFloorDp = rememberKeyboardHeightFloorDp()
        val fixedRange = fixedHeightRange ?: keyboardHeightBounds(screenH, hostLandscape, minHeightDp = heightFloorDp)
        val minBottomPx = state.floatingMinOffsetY.coerceAtLeast(0) * resizeControlDensity.density
        val normalFloatingRect = floatingCardRect(
            hostWidthPx = hostWidthPx,
            hostHeightPx = hostHeightPx,
            widthPx = (state.keyboardWidthDp.takeIf { it > 0 }?.toFloat()
                ?: (maxWidth.value * floatScaleFactor)) * resizeControlDensity.density,
            totalHeightPx = state.keyboardHeightDp * resizeControlDensity.density + dragBarPx,
            horizontalOffsetPx = state.floatingOffsetX * resizeControlDensity.density,
            bottomOffsetPx = state.floatingOffsetY * resizeControlDensity.density,
            minBottomInsetPx = minBottomPx,
        )
        // 转着的悬浮键盘按旋转规则摆的位置可能超出直角限位；调节从它真实所在的位置开始。
        val rotatedFloatingRect = if (state.isFloatingMode) floatingRotatedCardRect(hostWidthPx, hostHeightPx,
            normalFloatingRect.width, normalFloatingRect.height, state.floatingOffsetX.toFloat(),
            state.floatingOffsetY.toFloat(), state.floatingMinOffsetY.coerceAtLeast(0).toFloat(),
            state.floatingRotation, resizeControlDensity.density, footerDp) else null
        val seedPreviewRect = if (state.isFloatingMode) rotatedFloatingRect ?: normalFloatingRect else fixedKeyboardRect(
            hostWidthPx, hostHeightPx,
            state.keyboardHeightDp * resizeControlDensity.density,
            state.keyboardBottomPaddingDp.coerceAtLeast(0) * resizeControlDensity.density,
            fixedBottomInsetDp.coerceAtLeast(0) * resizeControlDensity.density,
            widthPx = (state.keyboardWidthDp.takeIf { it > 0 }
                ?: resolvedFixedKeyboardWidth(maxWidth.value.roundToInt(), state.fixedWidthDp)) * resizeControlDensity.density,
            horizontalOffsetPx = state.fixedOffsetX * resizeControlDensity.density,
            density = resizeControlDensity.density,
        )
        // 调节里关掉分体时退回的非分体位置：分体期间服务不改存着的宽度和水平位置（见 onGeometryChange），
        // 所以一进调节就是分体的也能退回原来的窄键盘。悬浮没存过宽度时为 null，保持原样。
        val nonSplitPreviewRect = if (state.isFloatingMode)
            (state.resizePreviewWidthDp.takeIf { it > 0 } ?: state.floatingWidthDp.takeIf { it > 0 })?.let { widthDp ->
                floatingCardRect(
                    hostWidthPx = hostWidthPx,
                    hostHeightPx = hostHeightPx,
                    widthPx = widthDp * resizeControlDensity.density,
                    totalHeightPx = state.keyboardHeightDp * resizeControlDensity.density + dragBarPx,
                    horizontalOffsetPx = state.floatingOffsetX * resizeControlDensity.density,
                    bottomOffsetPx = state.floatingOffsetY * resizeControlDensity.density,
                    minBottomInsetPx = minBottomPx,
                )
            }
        else fixedKeyboardRect(
            hostWidthPx, hostHeightPx,
            state.keyboardHeightDp * resizeControlDensity.density,
            state.keyboardBottomPaddingDp.coerceAtLeast(0) * resizeControlDensity.density,
            fixedBottomInsetDp.coerceAtLeast(0) * resizeControlDensity.density,
            widthPx = resolvedFixedKeyboardWidth(maxWidth.value.roundToInt(), state.fixedWidthDp) * resizeControlDensity.density,
            horizontalOffsetPx = state.fixedOffsetX * resizeControlDensity.density,
            density = resizeControlDensity.density,
        )
        // 只在进入调节、切模式或视口变化时创建事务。主题/透明度/偏好监听不能重置它。
        val sessionKey = listOf(resizeActive, state.isFloatingMode, maxWidth, maxHeight, fixedBottomInsetDp,
            state.keyboardBottomPaddingDp)
        val initialPreviewRect = remember(sessionKey) { seedPreviewRect }
        val initialPadding = remember(sessionKey) { state.keyboardBottomPaddingDp }
        val resizePreviewRect = remember(sessionKey) { mutableStateOf(initialPreviewRect) }
        val previewPaddingDp = remember(sessionKey) { mutableIntStateOf(initialPadding) }
        // 调节界面里转动的角度：只在本次调节里改，确认才写回，取消即丢。
        val resizeRotation = remember(sessionKey) { mutableFloatStateOf(if (state.isFloatingMode) state.floatingRotation else 0f) }
        val renderedBottomPaddingDp = if (resizeActive && !state.isFloatingMode)
            previewPaddingDp.intValue else state.keyboardBottomPaddingDp
        // 调节键盘时底部留白在被拖动改高度，不当移光标区。
        val bottomLiftCursorOn = inputPreferences.bottomLiftCursor && !resizeActive && !state.isFloatingMode
        // 留白快捷按钮：调节尺寸、悬浮时都不响应（与移光标同一套禁用条件）。
        val bottomLiftActionsOn = inputPreferences.bottomLiftActions && !resizeActive && !state.isFloatingMode
        // 快捷按钮刚打开、或左右换了功能：进主键盘且按钮真画出来时，在有长按意义的按钮上方各提醒 3 秒，一代只提醒一次。
        LaunchedEffect(
            page is KeyboardPage.Main,
            inputPreferences.bottomLiftActions,
            inputPreferences.bottomLiftLeftAction,
            inputPreferences.bottomLiftRightAction,
            inputPreferences.languageKeyImePicker,
            renderedBottomPaddingDp >= BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP,
            bottomLiftLeftBounds,
            bottomLiftRightBounds,
            bottomLiftActionsOn,
            state.inputSessionId,
        ) {
            val buttonsVisible = page is KeyboardPage.Main && bottomLiftActionsOn &&
                renderedBottomPaddingDp >= BOTTOM_LIFT_ACTION_MIN_HEIGHT_DP &&
                bottomLiftLeftBounds != Rect.Zero && bottomLiftRightBounds != Rect.Zero
            if (!buttonsVisible) {
                bottomLiftLeftHint = null
                bottomLiftRightHint = null
                return@LaunchedEffect
            }
            val hintPrefs = SettingsPreferences.getPrefsPublic(keyboardContext)
            val enableGen = hintPrefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_ENABLE_GEN_KEY, 0)
            val seenEnableGen = hintPrefs.getInt(BOTTOM_LIFT_ENABLE_HINT_SEEN_KEY, 0)
            val leftGen = hintPrefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_HINT_GEN_KEY, 0)
            val seenLeftGen = hintPrefs.getInt(BOTTOM_LIFT_LEFT_HINT_SEEN_KEY, 0)
            val rightGen = hintPrefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_HINT_GEN_KEY, 0)
            val seenRightGen = hintPrefs.getInt(BOTTOM_LIFT_RIGHT_HINT_SEEN_KEY, 0)
            val fromSwitch = enableGen > seenEnableGen
            val changedLeft = leftGen > seenLeftGen
            val changedRight = rightGen > seenRightGen
            if (!fromSwitch && !changedLeft && !changedRight) return@LaunchedEffect
            val leftText = if (fromSwitch || changedLeft)
                inputPreferences.bottomLiftLeftAction.longPressHint(inputPreferences.languageKeyImePicker) else null
            val rightText = if (fromSwitch || changedRight)
                inputPreferences.bottomLiftRightAction.longPressHint(inputPreferences.languageKeyImePicker) else null
            // 代数先记下：这一轮没得弹（两个动作都没有长按）也要记，免得下次进来又白算一遍。
            hintPrefs.edit()
                .putInt(BOTTOM_LIFT_ENABLE_HINT_SEEN_KEY, enableGen)
                .putInt(BOTTOM_LIFT_LEFT_HINT_SEEN_KEY, leftGen)
                .putInt(BOTTOM_LIFT_RIGHT_HINT_SEEN_KEY, rightGen)
                .apply()
            if (leftText == null && rightText == null) return@LaunchedEffect
            bottomLiftLeftHint = leftText
            bottomLiftRightHint = rightText
            try {
                kotlinx.coroutines.delay(3000L)
            } finally {
                bottomLiftLeftHint = null
                bottomLiftRightHint = null
            }
        }

    FloatingKeyboardContainer(
        isFloatingMode = state.isFloatingMode,
        opacity = keyboardLayerOpacity,
        scaleFactor = floatScaleFactor,
        // KeyButton already fits text to the actual key bounds; do not shrink it again against the tablet screen.
        fontScaleFactor = 1f,
        offsetX = state.floatingOffsetX,
        offsetY = state.floatingOffsetY,
        minOffsetY = state.floatingMinOffsetY,
        availableHeightDp = state.floatingScreenHeightDp,
        // A floating card holds the search results and bar above its keys; without them in its height
        // the results squeezed the keys.
        contentHeightDp = state.keyboardHeightDp + clipboardSearchExtraHeight(
            state.isFloatingMode && state.clipboardSearchVisible, state.clipboardSearchResultsHeight,
            state.clipboardSearchInline) + state.emojiSearchAreaHeightDp + state.preeditStripDp,
        temporaryExtraHeightDp = clipboardSearchExtraHeight(
            state.isFloatingMode && state.clipboardSearchVisible, state.clipboardSearchResultsHeight,
            state.clipboardSearchInline) + state.emojiSearchAreaHeightDp + state.preeditStripDp,
        // 拖角调的是键盘本身：面板多出来的这一截不参与拖动。
        panelExtraHeightDp = state.keyboardPanelExtraHeightDp,
        bottomContentPaddingDp = renderedBottomPaddingDp,
        bottomKeyClearance = floatingBottomClearance,
        fixedWidthDp = state.fixedWidthDp,
        fixedOffsetX = state.fixedOffsetX,
        resolvedWidthDp = state.keyboardWidthDp,
        dockTarget = dockTarget,
        backgroundColor = keyboardBgColor,
        dragIndicatorColor = floatingDragIndicatorColor,
        onDrag = { dx, dy -> callbacks.onFloatingKeyboardDrag?.invoke(dx, dy) },
        onDragEnd = { callbacks.onFloatingKeyboardDragEnd?.invoke() },
        onDock = { callbacks.onFloatingModeChange?.invoke(false) },
        // 固定键盘顶边的把手：往上拉变悬浮，和工具栏「悬浮」同一个切换。平板都有；手机上卡片比屏幕窄时也有
        // （横屏收窄居中、两边露出应用，看着就像悬浮，用户往上拽就该真的变悬浮，GitHub #155 等好几人当成悬浮）。
        onUndock = callbacks.onFloatingModeChange?.takeIf {
            val configuration = LocalConfiguration.current
            val cardWidthDp = state.keyboardWidthDp.takeIf { w -> w > 0 }
                ?: resolvedFixedKeyboardWidth(configuration.screenWidthDp, state.fixedWidthDp)
            !state.isFloatingMode && !resizeActive && !state.isHandwritingMode &&
                (configuration.smallestScreenWidthDp >= 600 || cardWidthDp < configuration.screenWidthDp - 1)
        }?.let { change -> { change(true) } },
        rotationDegrees = state.floatingRotation,
        previewRotationState = if (resizeActive && state.isFloatingMode) resizeRotation else null,
        previewRectState = if (resizeActive) resizePreviewRect else null,
        onCardPositioned = onCardPositioned,
        // 普通悬浮：亮着的四角角标拖动即调大小，点一下打开调节界面。剪贴板搜索临时撑高卡片时不调，
        // 表情搜索也一样：撑高的那一截不归键盘本体。
        onCornerResize = callbacks.onFloatingKeyboardResize?.takeIf {
            state.isFloatingMode && !resizeActive && !state.clipboardSearchVisible && !state.handwritingExpanded &&
                !state.emojiSearchVisible
        }?.let { save ->
            { g: ResizeGeometry ->
                // 拖动中卡片照旧画着面板那一截，几何里的高度也带着它；存下来的是主体高度，
                // 所以先扣掉面板额外高度，再按主体高度的范围夹一次，免得收起面板后键盘还停在拖面板时的高度。
                // 宽度与偏移照旧。
                val bodyHeightDp = floatingCornerResizeBodyHeight(
                    g.heightDp, state.keyboardPanelExtraHeightDp, hostHeightDp, hostLandscape)
                save(g.widthDp, bodyHeightDp, g.horizontalOffsetDp, g.bottomOffsetDp)
            }
        },
        cornerResizeAspect = KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind),
        cornerResizeHeightOnly = inputPreferences.splitKeyboardEnabled &&
            supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode),
        onCornerTap = callbacks.onKeyboardResize,
        onCornerHandlesPositioned = onCornerHandlesPositioned,
        sidesFilled = inputPreferences.fillBlankAreas && !state.handwritingExpanded,
    ) {
        // 候选栏随键盘半速放大：按卡片实际尺寸算，调节尺寸时跟着预览走；剪贴板上拉和搜索时卡片临时变高，不跟。
        // 放大基数的高度用「实测盒高」与主体键盘高度里较小的那个，见下面 onSizeChanged；面板撑高的那一截不算候选栏。
        val barScaleFrozen = LocalClipboardPanelExpansion.current != null || state.clipboardSearchVisible
        val candidateBarScaleState = remember {
            mutableFloatStateOf(candidateBarScale(
                (if (state.isFloatingMode) cardWidthDp else state.keyboardWidthDp.takeIf { it > 0 }
                    ?: state.fixedWidthDp.takeIf { it > 0 } ?: screenW).toFloat(),
                state.keyboardHeightDp.toFloat()))
        }
        // 「候选字大小」超过 22sp 时候选栏整条放大的倍数（11-22）；面板让开候选栏时要按放大后的高度算。
        val candidateZoom = candidateTextZoom(rememberCandidateTextSize())
        // 候选栏上面那一截的高度（翻译栏、工具面板、剪贴板搜索、拼音编辑条）；菜单等面板据此让开工具栏，见 belowCandidateBar。
        val aboveCandidateBarPx = remember { mutableIntStateOf(0) }
        val backgroundBleed = LocalFloatingBackgroundBleed.current?.takeIf { state.isFloatingMode }
        val bleedPx = if (contentPaint != null) backgroundBleed?.px ?: 0 else 0
        SideEffect { backgroundBleed?.consumed = contentPaint != null }
        Box(modifier = Modifier.fillMaxSize()
            // 提示气泡就画在这一层里，位置基准也从这一层量：锚点是 root 坐标，靠它换算成盒内位置。
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                if (bounds != bottomLiftHintHostBounds) bottomLiftHintHostBounds = bounds
            }
            .then(contentModifier)
            .then(if (contentPaint == null) Modifier else Modifier.bleedBottomOut(bleedPx).then(contentPaint).bleedBottomIn(bleedPx))
            .inlineQuickActionGestures(inlineEditor)
            .onSizeChanged { size ->
            if (!barScaleFrozen && size.width > 0 && size.height > 0) {
                val boxHeightDp = size.height / resizeControlDensity.density - renderedBottomPaddingDp
                // 高度取实测盒高与主体键盘高度里较小的那个：手写、语音、数字页这些面板可以把盒子撑得比键盘本身高
                // （最多到键盘的 160%，手写 200%），只按实测高度算候选栏就会跟着放大，候选栏一高又把面板起点往下推，
                // 面板白白少一排。调节尺寸时实测盒高就是预览高度，主体高度也跟着预览走，取较小者两边都不误；
                // 刚起来还没算出主体高度（0）时退回实测值。
                val bodyHeightDp = state.keyboardBodyHeightDp.takeIf { it > 0 }?.toFloat()
                candidateBarScaleState.floatValue = candidateBarScale(size.width / resizeControlDensity.density,
                    if (bodyHeightDp != null) minOf(boxHeightDp, bodyHeightDp) else boxHeightDp)
            }
        }) {
        if (backgroundMotion != null && backgroundImageSlot != null) {
            KeyboardBackgroundMotionLayer(backgroundImageSlot, backgroundMotion, splitKeyboardGap,
                glass = inputPreferences.frostedGlass.enabled, bleedPx = bleedPx)
        }
        // 长按候选删除自造词：确认覆盖层状态（键盘视图内渲染，不弹独立
        // 窗口——焦点型弹窗会抢焦点导致 IME 被系统收起）
        // 长按删除待确认项：词文本 + 确认后执行（候选栏/展开页共用同一确认覆盖层）
        // 换输入框、关掉再打开键盘或候选变化后，未确认的删除自动取消，避免回来后误点。
        val deletePendingState = remember(state.inputSessionId) { mutableStateOf<DeletePendingWord?>(null) }
        var deletePending by deletePendingState
        // 候选变化就取消待确认的删除。用观察代替把候选状态当 remember 的 key：在这一层读候选状态，
        // 每按一个键都会让整块键盘重组（1.12.36 实测每键约 30 帧）。
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { candidateState.value.engineRevision to candidateState.value.inputText }
                .drop(1).collect { deletePending = null }
        }
        val preeditEditSessionState = remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) {
            mutableStateOf<com.kingzcheung.xime.rime.PinyinEditSession?>(null)
        }
        var preeditEditSession by preeditEditSessionState
        val sentenceEditState = remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) {
            mutableStateOf<com.kingzcheung.xime.service.SentenceEditSession?>(null)
        }
        var sentenceEdit by sentenceEditState
        // 拖选范围只给拼音条读：把 State 本身交下去，拖动每换一个字只重绘拼音条，不重绘整块键盘（1.15.100 放大镜卡）。
        val sentenceDragOwnerState = remember { mutableStateOf<com.kingzcheung.xime.service.SentenceEditSession?>(null) }
        var sentenceDragOwner by sentenceDragOwnerState
        var sentenceDragRange by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var sentenceDragRequest by remember { mutableIntStateOf(0) }
        var sentenceDragLoading by remember { mutableStateOf(false) }
        fun showSentenceDrag(owner: com.kingzcheung.xime.service.SentenceEditSession) {
            val range = sentenceDragRange ?: return
            val current = candidateState.value
            if (current.engineRevision != owner.snapshot.revision || current.candidates.firstOrNull() != owner.snapshot.sentence ||
                range.first < 0 || range.first >= range.second || range.second >= owner.snapshot.boundaries.size) return
            val next = owner.copy(start = range.first, end = range.second)
            sentenceDragOwner = next
            callbacks.onSentenceDragPreview?.invoke(next)
        }
        fun updateSentenceDrag(start: Int, end: Int, revision: Long) {
            sentenceDragRange = start to end
            val owner = sentenceDragOwner
            if (owner != null) { showSentenceDrag(owner); return }
            if (sentenceDragLoading) return
            sentenceDragLoading = true
            val request = ++sentenceDragRequest
            callbacks.onOpenSentenceEdit?.invoke(start, end, revision) { result ->
                if (request == sentenceDragRequest) {
                    sentenceDragLoading = false
                    if (result != null && sentenceDragRange != null) showSentenceDrag(result)
                }
            } ?: run { sentenceDragLoading = false }
        }
        fun endSentenceDrag() {
            sentenceDragRequest++
            sentenceDragLoading = false
            sentenceDragRange = null
            sentenceDragOwner = null
            callbacks.onSentenceDragPreview?.invoke(null)
        }
        val sentenceCodeState = remember { mutableStateOf("") }
        var sentenceCode by sentenceCodeState
        val sentenceWordState = remember { mutableStateOf("") }
        var sentenceWord by sentenceWordState
        val sentenceWordCodeState = remember { mutableStateOf("") }
        var sentenceWordCode by sentenceWordCodeState
        val sentenceConfirmedState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) }
        var sentenceConfirmed by sentenceConfirmedState
        val sentenceWordsState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) }
        var sentenceWords by sentenceWordsState
        val sentenceWordsCodeState = remember { mutableStateOf<String?>(null) }
        var sentenceWordsCode by sentenceWordsCodeState
        val sentenceWordsSelectionState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) }
        var sentenceWordsSelection by sentenceWordsSelectionState
        var sentenceOptions by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) }
        val sentenceSelectedState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) }
        var sentenceSelected by sentenceSelectedState
        var sentenceChoicesCode by remember { mutableStateOf("") }
        val sentenceReplaceOnTypeState = remember { mutableStateOf(false) }
        var sentenceReplaceOnType by sentenceReplaceOnTypeState
        val sentenceJustSelectedState = remember { mutableStateOf(false) }
        var sentenceJustSelected by sentenceJustSelectedState
        var sentenceRequest by remember { mutableIntStateOf(0) }
        var sentenceApplying by remember { mutableStateOf(false) }
        fun sentenceReplacement(owner: com.kingzcheung.xime.service.SentenceEditSession): String =
            if (sentenceConfirmed.isNotEmpty()) sentenceConfirmed.joinToString("") { it.text } + sentenceWord
            else if (sentenceCode.isEmpty()) "" else sentenceWord.ifEmpty {
                if (sentenceCode == owner.originalCode) owner.originalWord else ""
            }
        val sentenceContext = LocalContext.current
        fun refreshSentenceWords(owner: com.kingzcheung.xime.service.SentenceEditSession) {
            val code = sentenceCode
            if (sentenceChoicesCode != code) {
                sentenceChoicesCode = code
                sentenceSelected = emptyList()
            }
            val selected = sentenceSelected
            val request = ++sentenceRequest
            callbacks.onSentenceCandidates?.invoke(owner, code, selected, sentenceConfirmed.joinToString("") { it.code }) { result ->
                if (sentenceEdit === owner && request == sentenceRequest) {
                    sentenceWords = result.words
                    sentenceWordsCode = code
                    sentenceWordsSelection = selected
                    sentenceOptions = result.options
                    if (code != owner.originalCode || selected.isNotEmpty()) {
                        val preferred = result.words.firstOrNull { it.code == code } ?: result.words.firstOrNull()
                        sentenceWord = preferred?.text.orEmpty()
                        sentenceWordCode = preferred?.code.orEmpty()
                    }
                }
            }
        }
        fun closeSentenceEdit() {
            sentenceEdit?.let { callbacks.onEndSentencePreview?.invoke(it) }
            sentenceEdit = null
            callbacks.onSentenceHorizontalDelete = null
            sentenceWords = emptyList()
            sentenceWordsCode = null
            sentenceWordsSelection = emptyList()
            sentenceConfirmed = emptyList()
            sentenceOptions = emptyList()
            sentenceSelected = emptyList()
            sentenceChoicesCode = ""
            sentenceJustSelected = false
            sentenceRequest++
            sentenceApplying = false
        }
        fun previewSentenceCode(owner: com.kingzcheung.xime.service.SentenceEditSession) {
            callbacks.onSentencePreview?.invoke(owner, sentenceConfirmed.joinToString("") { it.code } + sentenceCode)
        }
        fun finishSentenceEdit(commit: Boolean, segments: List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>) {
            val owner = sentenceEdit ?: return
            if (sentenceApplying) return
            val code = segments.joinToString("") { it.code }
            val word = segments.joinToString("") { it.text }
            if (code == owner.originalCode && word == owner.originalWord) {
                closeSentenceEdit()
                viewModel.setCandidatePageExpanded(false)
                if (commit) callbacks.onCandidateSelect(0)
                return
            }
            sentenceApplying = true
            callbacks.onApplySentenceEdit?.invoke(owner, segments, commit) { success ->
                if (sentenceEdit === owner) {
                    sentenceApplying = false
                    if (success) { closeSentenceEdit(); viewModel.setCandidatePageExpanded(false) }
                    else android.widget.Toast.makeText(sentenceContext, "选词状态已变化，请重试", android.widget.Toast.LENGTH_SHORT).show()
                }
            } ?: run { sentenceApplying = false }
        }
        fun selectSentenceCandidate(candidate: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate, commit: Boolean = false) {
            val owner = sentenceEdit ?: return
            if (sentenceApplying || candidate.code.isEmpty() || !sentenceCode.startsWith(candidate.code)) return
            val segments = sentenceConfirmed + candidate
            val remaining = sentenceCode.drop(candidate.code.length).trimStart('\'')
            if (remaining.isEmpty()) {
                finishSentenceEdit(commit, segments)
            } else {
                val previousWord = sentenceWord
                val originalSuffix = owner.originalRemainingStart(remaining, segments.joinToString("") { it.code })
                    ?.let { owner.snapshot.sentence.substring(it, owner.end) }.orEmpty()
                val consumed = sentenceCode.length - remaining.length
                sentenceSelected = remainingSentenceSyllables(sentenceSelected, consumed)
                sentenceChoicesCode = remaining
                sentenceConfirmed = segments
                sentenceJustSelected = true
                sentenceCode = remaining
                sentenceWord = if (previousWord.startsWith(candidate.text)) previousWord.drop(candidate.text.length) else originalSuffix
                sentenceWordCode = ""
                sentenceReplaceOnType = false
                previewSentenceCode(owner)
                refreshSentenceWords(owner)
            }
        }
        fun applySentenceEdit(commit: Boolean) {
            if (sentenceApplying) return
            if (sentenceCode.isEmpty()) {
                finishSentenceEdit(commit, sentenceConfirmed)
            } else if (sentenceWord.isNotEmpty() && sentenceWordCode.isNotEmpty()) {
                selectSentenceCandidate(
                    sentenceWords.firstOrNull { it.text == sentenceWord && it.code == sentenceWordCode &&
                        sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected }
                        ?: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate(sentenceWord, sentenceWordCode), commit)
            }
        }
        var preeditRequest by remember(state.inputSessionId, state.currentSchemaId) { mutableIntStateOf(0) }
        var preeditFrame by remember { mutableStateOf<com.kingzcheung.xime.rime.PinyinEditSession?>(null) }
        var preeditOpening by remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) { mutableStateOf(false) }
        val pendingPreeditMoves = remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) { mutableListOf<String>() }
        fun editPreedit(key: String? = null, caret: Int? = null, text: String? = null) {
            val owner = preeditEditSession ?: return
            callbacks.onLivePreeditEdit?.invoke(owner, key, caret, text) { next ->
                if (owner.isActive() && preeditEditSession === owner) {
                    preeditFrame = next
                    if (next == null || next.text.isEmpty()) { preeditEditSession = null; preeditFrame = null; preeditRequest++ }
                }
            }
        }
        fun closePreeditEditor() {
            // Queued keystrokes must finish before a following commit/candidate event.
            // Ownership checks still reject work after a host or schema change.
            preeditEditSession = null
            callbacks.onPreeditKeyInput = null
            callbacks.onDismissPreeditEditor = null
            preeditFrame = null
            preeditOpening = false
            pendingPreeditMoves.clear()
            preeditRequest++
        }
        fun openPreeditEditor(initialLetters: Int? = null) {
            val open = callbacks.onOpenPreeditEditor ?: return
            if (preeditOpening) return
            preeditOpening = true
            val request = ++preeditRequest
            open(initialLetters) { session ->
                if (request == preeditRequest) {
                    preeditOpening = false
                    preeditEditSession = session
                    preeditFrame = session
                    val moves = pendingPreeditMoves.toList()
                    pendingPreeditMoves.clear()
                    if (session != null) {
                        viewModel.setCandidatePageExpanded(false)
                        moves.forEach { editPreedit(key = it) }
                    }
                }
            }
        }
        SideEffect {
            callbacks.onSentenceHorizontalDelete = if (sentenceEdit != null) ({
                if (sentenceEdit != null) callbacks.onPreeditKeyInput?.invoke("clear_all")
            }) else null
            callbacks.onPreeditCursorMove = { key ->
                when {
                    state.quickSendFormFocused || state.toolPanelInputFocused -> false
                    sentenceEdit != null -> false
                    preeditEditSession != null -> { editPreedit(key = key); true }
                    !state.isAsciiMode && state.inputProfile.capabilities.editableCode &&
                        callbacks.onOpenPreeditEditor != null &&
                        (preeditOpening || candidateState.value.isComposing || candidateState.value.inputText.isNotEmpty()) -> {
                        // Opening is asynchronous. Retain every step, and never leak it to
                        // the host even if this composition cannot currently be edited.
                        pendingPreeditMoves.add(key)
                        openPreeditEditor()
                        true
                    }
                    else -> false
                }
            }
            callbacks.onDismissPreeditEditor = when {
                sentenceEdit != null -> ({ closeSentenceEdit(); viewModel.setCandidatePageExpanded(false) })
                preeditEditSession != null || preeditOpening -> ({ closePreeditEditor() })
                else -> null
            }
            callbacks.onPreeditKeyInput = if (sentenceEdit != null) ({ key ->
                val owner = sentenceEdit
                val typed = sentenceEditKey(key,
                    state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 && !state.isAsciiMode)
                when {
                    owner == null -> false
                    sentenceApplying -> true
                    key == "space" || key == "enter" -> { applySentenceEdit(false); true }
                    key == "clear_all" || key == "clear_composition" -> {
                        sentenceCode = ""
                        sentenceWord = ""
                        sentenceWordCode = ""
                        sentenceConfirmed = emptyList()
                        sentenceReplaceOnType = false
                        sentenceJustSelected = false
                        previewSentenceCode(owner)
                        refreshSentenceWords(owner)
                        if (!callbacks.isDeleteDragging()) viewModel.setCandidatePageExpanded(false)
                        true
                    }
                    key == "delete" -> {
                        if ((sentenceJustSelected || sentenceCode.isEmpty()) && sentenceConfirmed.isNotEmpty()) {
                            val previous = sentenceConfirmed.last()
                            val prefixLength = previous.code.length
                            sentenceSelected = previous.selected + sentenceSelected.map {
                                it.copy(start = it.start + prefixLength, end = it.end + prefixLength)
                            }
                            sentenceCode = previous.code + sentenceCode
                            sentenceChoicesCode = sentenceCode
                            sentenceConfirmed = sentenceConfirmed.dropLast(1)
                            sentenceWord = previous.text + sentenceWord
                        } else {
                            sentenceCode = if (sentenceReplaceOnType) "" else sentenceCode.dropLast(1)
                            if (sentenceCode.isEmpty()) sentenceWord = ""
                        }
                        sentenceJustSelected = false
                        sentenceReplaceOnType = false
                        sentenceWordCode = ""
                        previewSentenceCode(owner)
                        refreshSentenceWords(owner)
                        if (sentenceCode.isEmpty()) viewModel.setCandidatePageExpanded(false)
                        true
                    }
                    typed != null -> {
                        sentenceCode = (if (sentenceReplaceOnType) "" else sentenceCode) + typed
                        sentenceJustSelected = false
                        sentenceReplaceOnType = false
                        sentenceWordCode = ""
                        previewSentenceCode(owner)
                        refreshSentenceWords(owner)
                        true
                    }
                    else -> true
                }
            }) else if (preeditEditSession != null) ({ key ->
                val t9 = preeditEditSession?.isT9 == true
                // 笔画键盘：分词键插分词号，通配键插 *，和笔画一样插在光标处（11-22）。
                val strokeCode = !t9 && state.inputProfile.capabilities.editableStrokeCode
                if (key.startsWith("preedit_cursor:")) {
                    editPreedit(key = key); true
                } else if (strokeCode && (key == "word_separator" || key == "*")) {
                    editPreedit(key = if (key == "*") "*" else "'"); true
                } else if (key == "delete" || key == "'" || key.length == 1 &&
                    (key[0].lowercaseChar() in 'a'..'z' || t9 && key[0] in '1'..'9') ||
                    // 14 键的合并键（qw）：挪过光标后接着点，插在光标处（11-13：原来关掉编辑，插到哪、显示什么都乱）。
                    com.kingzcheung.xime.rime.MergedLetterInput.isGroup(key,
                        state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 && !state.isAsciiMode)) {
                    editPreedit(key = key); true
                } else { closePreeditEditor(); false }
            }) else null
        }
        DisposableEffect(callbacks) {
            onDispose {
                callbacks.onDismissPreeditEditor = null
                callbacks.onPreeditKeyInput = null
                callbacks.onSentenceHorizontalDelete = null
                callbacks.onPreeditCursorMove = null
                preeditRequest++
                pendingPreeditMoves.clear()
                preeditEditSession?.invalidate()
                endSentenceDrag()
                closeSentenceEdit()
            }
        }
        LaunchedEffect(underlyingPage, resizeOverlay != null, inputPreferences.showCodeInCandidateBar) { closePreeditEditor() }
        val closePreeditOnEmpty by rememberUpdatedState { closePreeditEditor() }
        LaunchedEffect(Unit) {
            snapshotFlow { candidateState.value.isComposing || candidateState.value.inputText.isNotEmpty() }
                .collect { composing -> if (!composing) closePreeditOnEmpty() }
        }
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { candidateState.value.engineRevision }.collect { revision ->
                val owner = sentenceEdit
                if (owner != null && !sentenceApplying && revision != owner.snapshot.revision) closeSentenceEdit()
            }
        }
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { callbacks.isDeleteDragging() }.collect { dragging ->
                if (!dragging && sentenceEdit != null && sentenceCode.isEmpty()) viewModel.setCandidatePageExpanded(false)
            }
        }

        // 工具栏与菜单共用一组入口：动作、开/关状态和按键反馈相同，放在哪一处都一样。
        val quickContext = LocalContext.current
        val quickToggles = rememberQuickToggleStates()
        // 开无痕前先确认：菜单里一碰就开，之后复制的内容不再进剪贴板，用户不知道为什么。关掉不用确认。
        var incognitoConfirm by remember(state.inputSessionId) { mutableStateOf(false) }
        // 中文全拼、双拼 26 键：菜单里的「滑行输入」开关的是「中文滑行输入」（其他中文键盘不滑行，不出现）。
        val chineseGlideMenu = !state.isAsciiMode &&
            com.kingzcheung.xime.glide.chineseGlideSupported(state.inputProfile, state.currentSchemaId,
                inputPreferences.externalGlideEncodings)
        // 九键：菜单里的「滑行输入」开关「九键滑行」（用户 11-09：开了以后键盘上找不到地方关）。
        val nineGlideMenu = state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9
        val traditionalSwitchApplies = !state.isAsciiMode && !state.isHandwritingMode &&
            state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
            state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.PINYIN,
                com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN, com.kingzcheung.xime.settings.InputScheme.CANGJIE,
                com.kingzcheung.xime.settings.InputScheme.ZHUYIN)
        // 长按剪贴板（留白按钮、工具栏图标）：面板直接落在常用语。常用语还空着就照常落在历史，
        // 免得把人送进一个空页面；面板本来就开着时不置标记，免得下次点开又跳回常用语。
        val clipboardFavorites = remember(quickContext) { ClipboardFavoriteStore.getInstance(quickContext) }
        fun openClipboardOnFavorites() {
            val panelOpen = (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
            if (!panelOpen && clipboardFavorites.items.value.isNotEmpty()) clipboardFavorites.setReturnToFavorites(true)
            viewModel.toggleOverlay(OverlayRoute.Clipboard(0))
        }
        fun quickAction(id: String): ToolbarAction? {
            val item = resolveToolbarButtonItem(id, state.toolbarPluginButtons) ?: return null
            val widthSwitch = if (state.isAsciiMode) null else state.schemaSwitches.firstOrNull { it.name == "full_shape" }
            val onClick: () -> Unit = when (item) {
                is ToolbarButtonItem.Builtin -> when (item.button) {
                    ToolbarButton.EMOJI -> ({ viewModel.toggleOverlay(OverlayRoute.Emoji) })
                    ToolbarButton.CLIPBOARD -> ({ viewModel.toggleOverlay(OverlayRoute.Clipboard(0)) })
                    // 拆字：进入/退出 App 侧的拆字模式。编码、候选和按键分流全在服务层，
                    // 候选栏由服务层发布的状态刷新；没有这条回调时不出这个入口（点了也没处可去）。
                    ToolbarButton.RADICAL_LOOKUP -> callbacks.onRadicalLookupToggle?.let { toggle -> ({ toggle() }) } ?: return null
                    ToolbarButton.OCR -> ({
                        com.kingzcheung.xime.ocr.OcrGallerySelection.uri.value = null
                        viewModel.toggleOverlay(OverlayRoute.Ocr)
                    })
                    ToolbarButton.SCHEMA -> ({ viewModel.toggleOverlay(OverlayRoute.SchemaList) })
                    ToolbarButton.SYMBOL -> ({ viewModel.toggleOverlay(OverlayRoute.Symbol) })
                    ToolbarButton.FLOAT -> ({ viewModel.closeOverlay(); callbacks.onKeyboardResize?.invoke() })
                    ToolbarButton.HANDWRITING_LOOKUP -> ({
                        if (!state.isHandwritingMode && !viewModel.hasTemporaryHandwriting) {
                            if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                            else callbacks.onCommitCandidateBeforeModeChange?.invoke()
                        }
                        callbacks.onHandwritingToggle?.invoke()
                    })
                    ToolbarButton.EDIT -> ({ viewModel.toggleOverlay(OverlayRoute.Edit) })
                    ToolbarButton.SETTINGS -> ({ callbacks.onSettings?.invoke(); viewModel.closeOverlay() })
                    // 字幕是独立全屏页面，键盘随之收起，麦克风交给字幕页。没装「字幕」插件就不出现（排列页也不列）。
                    ToolbarButton.CAPTION -> if (com.kingzcheung.xime.ui.caption.CaptionPlugin.isActive(quickContext))
                        ({ viewModel.closeOverlay(); com.kingzcheung.xime.ui.caption.CaptionActivity.open(quickContext) }) else return null
                    ToolbarButton.ARRANGE -> ({ viewModel.showOverlay(OverlayRoute.ToolbarCustomize) })
                    // 布局手势开关只在适用的布局出现；排列页用同一规则（[quickAction] 为 null 即不列出）。
                    ToolbarButton.KEYBOARD_HANDWRITING,
                    ToolbarButton.STROKE_INPUT,
                    ToolbarButton.GLIDE, ToolbarButton.T9_FLICK, ToolbarButton.FOURTEEN_SWIPE,
                    ToolbarButton.KANA_HINTS, ToolbarButton.FLICK_DISC ->
                        if (item.button.appliesTo(state.inputProfile.layout.kind) &&
                            // 滑行开关：英文 26 键开关英文滑行，中文全拼、双拼 26 键开关中文滑行，九键开关九键滑行；
                            // 被「键盘滑动」占用时不出现。
                            (item.button != ToolbarButton.GLIDE ||
                                ((nineGlideMenu || state.isAsciiMode || chineseGlideMenu) && inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD)))
                            ({ item.button.flipGesture(quickContext, inputPreferences, chineseGlideMenu, nineGlideMenu) }) else return null
                    ToolbarButton.SOUND -> ({
                        SettingsPreferences.setSoundAndVibrationEnabled(quickContext, !(quickToggles.sound || quickToggles.vibration))
                    })
                    ToolbarButton.FLOATING -> ({
                        viewModel.closeOverlay()
                        callbacks.onFloatingModeChange?.invoke(!state.isFloatingMode)
                    })
                    ToolbarButton.GLASS -> ({
                        val glass = com.kingzcheung.xime.settings.FrostedGlassPreferences.read(quickContext)
                        com.kingzcheung.xime.settings.FrostedGlassPreferences.save(quickContext, glass.copy(enabled = !glass.enabled))
                    })
                    ToolbarButton.INCOGNITO -> ({
                        if (quickToggles.incognito) SettingsPreferences.setIncognito(quickContext, false)
                        else incognitoConfirm = true
                    })
                    // 英文状态标点固定半角，入口不出现，避免“点了看不到变化，实际却改了状态”。
                    ToolbarButton.FULL_SHAPE -> widthSwitch?.let { sw -> { callbacks.onToggleSchemaSwitch?.invoke(sw) } } ?: return null
                    // 拼音、双拼、仓颉、注音共用一个简繁开关。
                    ToolbarButton.TRADITIONAL -> if (traditionalSwitchApplies) ({
                        inputPreferences.copy(traditionalOutput = !inputPreferences.traditionalOutput).save(quickContext)
                    }) else return null
                    // 「语音转文本」关着时麦克风入口不出现（工具栏和菜单都是），不再显示一个点了只弹提示的图标。
                    ToolbarButton.VOICE -> if (!state.isSttEnabled) return null else ({
                        if (PermissionHelper.hasRecordAudioPermission(quickContext)) {
                            if (!state.isVoiceMode) {
                                if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                                else callbacks.onCommitCandidateBeforeModeChange?.invoke()
                            }
                            callbacks.onVoiceStickyToggle?.invoke()
                        } else {
                            android.widget.Toast.makeText(quickContext, "需要麦克风权限才能使用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                            PermissionHelper.requestRecordAudioPermission(quickContext)
                        }
                    })
                }
                is ToolbarButtonItem.Plugin -> ({
                    if (item.action == "open_panel") {
                        // 这个插件的面板开着时再点一次是关上（翻译栏原来点了又重新打开一遍，只能点叉关）。
                        if (toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId))
                            callbacks.onToolPanelClose?.invoke()
                        else callbacks.onOpenToolPanel?.invoke(item.pluginId)
                    }
                })
            }
            val settingsEntry = com.kingzcheung.xime.ui.settings.menuSettingsEntry(item)
            val openSettings: (() -> Unit)? = settingsEntry?.let { entry -> {
                toolbarFeedback()
                com.kingzcheung.xime.ui.settings.SettingsSearchFocus.open(entry)
                callbacks.onSettingsPage?.invoke(entry.target)
                viewModel.closeOverlay()
            } }
            // 插件按钮（翻译）：工具栏上长按弹出插件给的列表，滑到一项松手就选
            val pressMenu = (item as? ToolbarButtonItem.Plugin)?.takeIf { it.action == "open_panel" }?.let { plugin ->
                val load = callbacks.onToolPanelQuickOptions ?: return@let null
                val choose = callbacks.onToolPanelQuickSelect ?: return@let null
                com.kingzcheung.xime.keyboard.ToolbarPressMenu(load = { load(plugin.pluginId) },
                    onChoose = { key, option -> toolbarFeedback(); choose(plugin.pluginId, key, option) })
            }
            return ToolbarAction(item, onLongClick = openSettings, pressMenu = pressMenu, active = if (item is ToolbarButtonItem.Plugin)
                item.action == "open_panel" && toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId)
                else item is ToolbarButtonItem.Builtin && when (item.button) {
                ToolbarButton.EDIT -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Edit
                ToolbarButton.EMOJI -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Emoji ||
                    state.emojiSearchVisible
                ToolbarButton.CLIPBOARD -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
                ToolbarButton.OCR -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Ocr
                ToolbarButton.SYMBOL -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Symbol
                ToolbarButton.SCHEMA -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SchemaList
                // 表情、剪贴板等面板盖住手写板时只亮面板那个按钮（#185）
                ToolbarButton.HANDWRITING_LOOKUP -> handwritingToolbarActive(page,
                    state.isHandwritingMode || viewModel.hasTemporaryHandwriting)
                ToolbarButton.VOICE -> state.voiceSticky
                ToolbarButton.SOUND -> quickToggles.sound || quickToggles.vibration
                ToolbarButton.FLOATING -> state.isFloatingMode
                ToolbarButton.GLASS -> inputPreferences.frostedGlass.enabled
                ToolbarButton.INCOGNITO -> quickToggles.incognito
                in ToolbarButton.LAYOUT_GESTURE_GROUP -> item.button.gestureOn(inputPreferences, chineseGlideMenu, nineGlideMenu)
                ToolbarButton.FULL_SHAPE -> widthSwitch?.let { it.states.getOrNull(it.currentIndex) == "全角" } == true
                ToolbarButton.TRADITIONAL -> inputPreferences.traditionalOutput
                else -> false
            }) {
                toolbarFeedback()
                onClick()
            }
        }
        // 无痕只在它自己的位置（工具栏或菜单）显示开启状态，不额外插入图标。
        // 工具栏上的剪贴板按钮长按进常用语（onLongPress）；菜单里那一条仍是长按进设置页（onLongClick）。
        fun toolbarAction(id: String): ToolbarAction? = quickAction(id)?.let { action ->
            if ((action.item as? ToolbarButtonItem.Builtin)?.button == ToolbarButton.CLIPBOARD)
                action.copy(onLongPress = {
                    toolbarFeedback()
                    openClipboardOnFavorites()
                })
            else action
        }
        val toolbarQuickActions = (if (inlineEditor.active) inlineEditor.toolbar else state.toolbarButtons).mapNotNull(::toolbarAction)
        val menuQuickActions = (if (inlineEditor.active) inlineEditor.menu else state.menuButtons).mapNotNull(::quickAction)
        val unusedQuickActions = if (inlineEditor.active) inlineEditor.unused.mapNotNull(::quickAction) else emptyList()
        // 工具栏剪贴板图标有了新长按：第一次画在主键盘上时在它上方提醒 3 秒，全设备只提一次。
        // 调节尺寸、悬浮、英文页也都有工具栏，但提示只给平时的固定键盘。
        LaunchedEffect(
            page is KeyboardPage.Main,
            resizeActive,
            state.isFloatingMode,
            toolbarClipboardBounds,
            toolbarQuickActions.any { it.item.id == ToolbarButton.CLIPBOARD.id },
            state.inputSessionId,
        ) {
            val iconShown = page is KeyboardPage.Main && !resizeActive && !state.isFloatingMode &&
                toolbarClipboardBounds != Rect.Zero &&
                toolbarQuickActions.any { it.item.id == ToolbarButton.CLIPBOARD.id }
            if (!iconShown) {
                toolbarClipboardHint = null
                return@LaunchedEffect
            }
            val hintPrefs = SettingsPreferences.getPrefsPublic(keyboardContext)
            if (hintPrefs.getBoolean(KeyboardInputPreferences.CLIPBOARD_FAVORITES_HINT_SEEN_KEY, false)) {
                return@LaunchedEffect
            }
            hintPrefs.edit().putBoolean(KeyboardInputPreferences.CLIPBOARD_FAVORITES_HINT_SEEN_KEY, true).apply()
            toolbarClipboardHint = "长按进入常用语"
            try {
                kotlinx.coroutines.delay(3000L)
            } finally {
                toolbarClipboardHint = null
            }
        }
        val startInlineEditing: (() -> Unit)? = callbacks.onUpdateQuickActions?.takeIf { inlineEditingEnabled }?.let { {
            toolbarFeedback()
            inlineEditor.start(QuickActionLayout(state.toolbarButtons, state.menuButtons),
                toolbarQuickActions.map { it.item.id }, menuQuickActions.map { it.item.id },
                (ToolbarButton.CUSTOMIZABLE.map { it.id } + state.toolbarPluginButtons.map { it.id })
                    .distinct().filter { quickAction(it) != null })
        } }
        // 面板高度包含工具栏/候选栏；按键区只分配剩余高度。
        // Service 以整张卡片顶部上报避让区域，不能只上报按键区。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (onPreviewArrangePositioned != null) Modifier.clearAndSetSemantics {} else Modifier)
        ) {
            val handwritingCandidatesState = remember(state.inputSessionId, state.inputProfile.language) { mutableStateOf<List<String>>(emptyList()) }
            var handwritingCandidates by handwritingCandidatesState
            var handwritingClearSignal by remember(state.inputSessionId, state.inputProfile.language) { mutableIntStateOf(0) }
            val handwritingPending = remember(state.inputSessionId, state.inputProfile.language) { HandwritingCandidateQueue() }
            fun refreshHandwritingCandidates() {
                handwritingCandidates = handwritingPending.candidates
            }
            fun clearHandwriting() {
                handwritingPending.clear()
                handwritingCandidates = emptyList()
                handwritingClearSignal++
            }
            val handwritingContext = LocalContext.current
            fun selectHandwriting(index: Int) {
                callbacks.onKeyPressDown?.invoke("standard")
                handwritingPending.select(index)?.let {
                    callbacks.onCommitText?.invoke(it)
                    // 假名 / 字母边用边学：选中的字记成这次笔迹的新模板（英文新词前补的空格不算）
                    com.kingzcheung.xime.handwriting.HandwritingTemplates.learnSelection(handwritingContext, it.trim())
                    clearHandwriting()
                }
            }
            fun confirmHandwriting() {
                handwritingPending.confirmAll().takeIf { it.isNotEmpty() }?.let {
                    callbacks.onCommitText?.invoke(it)
                    // 空格确认的首选和点选一样学（只有整段是一个字时才学，无痕时不学）
                    com.kingzcheung.xime.handwriting.HandwritingTemplates.learnSelection(handwritingContext, it.trim())
                }
                clearHandwriting()
            }
            DisposableEffect(handwritingPending) {
                viewModel.confirmPendingHandwriting = { if (handwritingPending.size > 0) confirmHandwriting() }
                onDispose { viewModel.confirmPendingHandwriting = null }
            }

            // 数据源（展开与否即切换点）：展开态下候选栏与展开页同吃全量列表
            // （expandedCandidates，展开时服务层重新拉取）；非展开态候选栏保持
            // 引擎当前页（"每页候选词数"）
            val isHandwritingPage = underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING
            // Panel/input-session changes discard unconfirmed ink, never alter host text.
            LaunchedEffect(isHandwritingPage, state.inputSessionId, state.inputProfile.language) {
                clearHandwriting()
            }
            // 键盘手写：26 键（及其变体）在中文、英文下可以整块键盘写字，候选同样走这条队列。
            // 假名九键不出（KeyboardLayout 里也只给中文、英文两个分支接回调）。
            // 拼音组合中（候选区是拼音）一律不手写：开始打字之后，手写既不能接管触摸，也不能把候选摆上去。
            val handwritingBlocked = remember { derivedStateOf { candidateState.value.isComposing } }
            val keyboardHandwritingActive = inputPreferences.keyboardHandwriting &&
                !handwritingBlocked.value &&
                state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC &&
                (state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE ||
                    state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH)
            // 一开始拼音就把还没确认的手写候选丢掉：否则拼音上屏后它们会再冒出来。
            LaunchedEffect(handwritingBlocked.value) {
                if (handwritingBlocked.value) clearHandwriting()
            }
            val showHandwritingCandidates = (isHandwritingPage || keyboardHandwritingActive) && handwritingCandidates.isNotEmpty()
            // 中文手写候选的注释是读音（带声调），忘了读音的字写出来对一下；释义模式下也显示读音。
            val handwritingChinese = (isHandwritingPage || keyboardHandwritingActive) && state.inputProfile.language == InputLanguage.CHINESE
            val wubiHints = handwritingChinese && inputPreferences.handwritingWubiHints &&
                state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.WUBI,
                    com.kingzcheung.xime.settings.InputScheme.WUBI_PINYIN)
            LaunchedEffect(handwritingChinese, wubiHints) {
                if (handwritingChinese && !wubiHints) com.kingzcheung.xime.handwriting.HanziPinyin.load(handwritingContext)
            }
            val hanziPinyinRevision = com.kingzcheung.xime.handwriting.HanziPinyin.revision
            val handwritingComments = if (wubiHints) androidx.compose.runtime.key(state.currentSchemaId, handwritingCandidates) {
                androidx.compose.runtime.produceState<List<String>>(emptyList()) {
                    if (handwritingCandidates.isNotEmpty()) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.kingzcheung.xime.rime.RimeEngine.getInstance().currentSchemeCodes(state.currentSchemaId, handwritingCandidates)
                    }
                }.value
            } else remember(handwritingCandidates, handwritingChinese, hanziPinyinRevision) {
                if (handwritingChinese) com.kingzcheung.xime.handwriting.HanziPinyin.comments(handwritingCandidates) else emptyList()
            }

            KeyboardQuickSendFormArea(state, viewModel, callbacks, keyTextColor, keyBgColor, accentColor)

            KeyboardToolPanelArea(state, callbacks, keyTextColor, keyBgColor, accentColor)

            KeyboardClipboardSearchArea(state, viewModel, callbacks, candidateState, keyTextColor, keyBgColor, accentColor)

            val editFrame = preeditFrame.takeIf { inputPreferences.showCodeInCandidateBar && preeditEditSession != null }
            // 点小签、气泡时记下拼音原来在哪，编辑条从那里渐渐长成原样（11-21）；编辑条关掉就清掉。
            val preeditOrigin = remember { mutableStateOf<PreeditOrigin?>(null) }
            // 拼音在键盘里（候选上方一行或候选栏左侧）时，点开的编辑条放在候选栏里，走这条。
            val drawPreeditEditor: (@Composable () -> Unit)? = if (editFrame == null) null else ({
                DisposableEffect(Unit) { onDispose { preeditOrigin.value = null } }
                PreeditEditorBar(editFrame, keyBgColor, candidateTextColor, accentColor,
                    onClose = { closePreeditEditor() },
                    onCaret = { editPreedit(caret = it) },
                    onReplace = { editPreedit(text = it) },
                    preedit = candidateState.value.preeditText,
                    openFrom = preeditOrigin.value)
            })
            // 浮在应用上的编辑条：不另开窗口，直接换掉拼音气泡里的内容（同一个 Popup、同一块模糊，切换时不闪、不变大小）。
            val drawFloatingPreeditEditor: (@Composable (androidx.compose.ui.unit.Dp, Color, androidx.compose.ui.graphics.Shadow?) -> Unit)? =
                if (editFrame == null) null else ({ editorWidth, floatingColor, textShadow ->
                    PreeditEditorContent(editFrame, keyBgColor, candidateTextColor, accentColor,
                        onClose = { closePreeditEditor() },
                        onCaret = { editPreedit(caret = it) },
                        onReplace = { editPreedit(text = it) },
                        preedit = candidateState.value.preeditText,
                        floatingColor = floatingColor,
                        textShadow = textShadow,
                        modifier = Modifier.width(editorWidth))
                })

            // 长按气泡最右那格「编辑」打开的面板：同样是键盘窗口里的浮层，浮在键盘上方。
            LongPressBubbleEditor()

            // 候选栏与展开页共用：展开页从同一版本中实际显示的候选之后接着排。
            val visibleBarAssociationsState = remember(singleCharFilter) { mutableStateOf(emptyList<String>()) }
            var visibleBarAssociations by visibleBarAssociationsState
            val visibleBarCandidatesState = remember(singleCharFilter) { mutableStateOf(emptyList<String>()) }
            var visibleBarCandidates by visibleBarCandidatesState
            val visibleBarCandidateRevisionState = remember(singleCharFilter) { mutableLongStateOf(Long.MIN_VALUE) }
            var visibleBarCandidateRevision by visibleBarCandidateRevisionState
            val visibleBarUsesExpandedState = remember(singleCharFilter) { mutableStateOf(false) }
            var visibleBarUsesExpanded by visibleBarUsesExpandedState
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.inputText }.drop(1).collect {
                    visibleBarAssociations = emptyList()
                }
            }
            // 上屏后换了一组联想：栏里上一组放下了几个不再作数，展开页按新的一组重新接。
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.associationCandidates }.drop(1).collect {
                    visibleBarAssociations = emptyList()
                }
            }
            // 空格起笔累积的笔画串：每画完一笔追加一个笔形。候选栏拿它筛（见 strokeBarFilter），
            // 空格手势拿它累加，两边都在这一层之下，所以放在这里。
            val candidateStrokeChars = remember { mutableStateOf("") }
            // 候选码表四万多行：两个开关都关着就不去读，省一次 IO 和常驻内存。
            val candidateStrokeTable = if (inputPreferences.spaceStrokeFilter || inputPreferences.strokeInput)
                rememberCandidateStrokeTable() else null

            val cs = candidateState.value
            val liveGlide = glideRimePreview.value
            val englishGlide = glideEnglishPreview.value
            // 已经画出的笔画串：收起态候选栏和展开页都拿它筛，先读出来（为空表示没画）。
            val strokePrefix = candidateStrokeChars.value
            androidx.compose.runtime.SideEffect { com.kingzcheung.xime.service.KeyLatencyProbe.composed() }
            // 展开态候选栏数据源：全量列表（筛选态取单字子列表，仍是同源关系）。
            // 每项携带全量原索引：筛选态过滤掉词组后位置索引 ≠ 全局索引，
            // 点选/长按必须经 first 换算回全局索引，与展开页 globalIndices 同口径
            val railBase = if (expandedDataMode) {
                if (singleCharFilter) {
                    cs.expandedCandidates.withIndex()
                        .mapNotNull { (i, c) -> if (c.text.isSingleCharacter()) i to c else null }
                } else {
                    cs.expandedCandidates.withIndex().map { it.index to it.value }
                }
            } else {
                emptyList()
            }
            // 展开态这一行就是展开页的第一行，和下面的候选走同一串笔画：不筛的话上面一排没画过的字、
            // 下面却是筛过的，展开页「接在栏里已显示的那几个之后」也会接错。一条都不剩就退回不筛。
            // 非空表示这一行真的在按笔画筛（空格提交首选也靠它判断）。
            val railStrokeKept = candidateStrokeTable
                ?.takeIf { expandedDataMode && strokePrefix.isNotEmpty() }
                ?.let { table -> railBase.filter { table.matches(it.second.text, strokePrefix) }.takeIf { it.isNotEmpty() } }
            val railExpanded = railStrokeKept ?: railBase
            // 释义模式只换显示用注释；点选仍按索引回到原候选数据（九键靠其中的拼音定位）。
            val glossRevision = CandidateGlossary.revision
            val glossChinese = !state.isAsciiMode && state.inputProfile.language == InputLanguage.CHINESE
            // 按住 Shift（屏幕键、物理键或九键长按“下一项”）时有英文的候选中英对调，此时点选上屏英文。
            val shiftModeNow by viewModel.shiftMode.collectAsStateWithLifecycle()
            val glossSwap = glossChinese &&
                CandidateGlossary.swapHeld(shiftModeNow == com.kingzcheung.xime.viewmodel.ShiftMode.HELD)
            // 拆字注音：展开态这一行用的是展开页数据（railExpanded），注释里已经是读音（见 RadicalReading），
            // 释义／Shift 对调不能再顶掉它；没注入读音时这个值也是 false，原路不变。
            val radicalReadingExpandedBar = expandedDataMode &&
                shouldShowInExpanded(LocalContext.current, isRadicalSession(cs.inputText, cs.isRadicalLookup))
            // 收起态候选栏按已画的笔画筛：只留首字笔画对得上的候选。记的是原索引——筛过之后栏里的位置
            // 与引擎位置不再一一对应，点选、长按都要先经它换算回引擎索引，和展开态 railExpanded 的
            // first 是同一套用法。
            // 这一串为空表示不筛（位置就是原索引）：没画笔画、码表还没读到、展开态（上面 railExpanded 自己筛）、
            // 计算器、最近剪贴板，以及手写、滑行预览、句内编辑这些候选不从引擎候选列表来的分支。
            val strokeFilterable = sentenceEdit == null && !showHandwritingCandidates && !isHandwritingPage &&
                liveGlide == null && englishGlide == null && !cs.showsCalculator && !expandedDataMode &&
                !cs.isShowingRecentClipboard
            val strokeBarFilter = remember(cs.candidates, strokePrefix, candidateStrokeTable, strokeFilterable) {
                val table = candidateStrokeTable
                if (!strokeFilterable || strokePrefix.isEmpty() || table == null) null
                else cs.candidates.indices.filter { table.matches(cs.candidates[it], strokePrefix) }
                    // 一笔都不剩就退回原候选：可能只是画错了一笔，也可能这个方案的字根本不在笔画表里
                    // （日文罗马名之类），空候选栏一个都点不了，比多留几个候选更糟。
                    .takeIf { it.isNotEmpty() }
            }
            // 拖选改的是引擎的首选（回调只给字符位置，不带候选索引）：笔画把真正的首选筛掉时，
            // 栏里第一个已经不是它，拖选会改到别的字上，只能等首选还在原位时再放行。
            val strokeKeepsFirstCandidate = strokeBarFilter == null || strokeBarFilter.first() == 0
            // 候选行最左那一格显示的笔画：跟随「笔画编码显示成 一丨丿丶乛」，没画笔画时给空串（那一格不出现）。
            val strokeGlyphLabels = rememberStrokeGlyphLabels()
            val strokeBarLabel = when {
                strokePrefix.isEmpty() -> ""
                strokeGlyphLabels -> candidateStrokeLabel(strokePrefix)
                else -> strokePrefix
            }
            // 空格提交首选在服务层读这个结论（见 CandidateStrokePick）：栏里第一个显示的就是它，
            // 所以每重组一次就重新写一次，写空就是没在筛。
            // 撑开态栏里用的是全量列表，筛出来的那个是全局原索引，得单独给一份：
            // 两套筛选只有一套在生效（收起态那套要求 !expandedDataMode），所以这里二选一，不会互相覆盖；
            // 不单独给的话撑开之后结论被写成空，空格又去提交引擎第一个，跟栏里显示的第一个对不上。
            val strokeFirstPick = if (sentenceEdit != null || showHandwritingCandidates) null
                else if (expandedDataMode) railStrokeKept?.firstOrNull()?.first
                else strokeBarFilter?.firstOrNull()
            SideEffect { CandidateStrokePick.publish(strokeFirstPick, cs.engineRevision) }
            val candidateBarState = remember(
                cs.candidates, cs.candidateComments, cs.inputText, cs.preeditText, cs.isComposing,
                cs.associationCandidates, cs.pendingEnglishText, cs.englishFirstCompletionPending, cs.isShowingRecentClipboard, cs.hasNextPage,
                cs.calculatorCandidates, handwritingCandidates, handwritingComments, showHandwritingCandidates,
                railExpanded, expandedDataMode, isHandwritingPage, cs.smsVerificationCode, cs.clipboardImage, cs.clipboardExtractedCount,
                cs.candidateFocus, cs.engineRevision, cs.candidateActions, state.inputProfile,
                hardwareCandidateHighlight, glossRevision, glossChinese, glossSwap,
                liveGlide, englishGlide, sentenceEdit, sentenceCode, sentenceWord, sentenceWords, sentenceConfirmed,
                strokeBarFilter, radicalReadingExpandedBar,
            ) {
                if (sentenceEdit != null) {
                    val owner = sentenceEdit!!
                    CandidateBarState.ChineseCandidates(
                        candidates = listOf(owner.sentence(sentenceReplacement(owner))) + sentenceWords.map { it.text },
                        comments = emptyList(), inputText = sentenceCode, preeditText = sentenceCode,
                        hasMore = sentenceWords.isNotEmpty(),
                    )
                } else if (showHandwritingCandidates) {
                    CandidateBarState.AssociationOnly(
                        candidates = handwritingCandidates,
                        comments = handwritingComments,
                        highlightIndex = 0,
                    )
                } else if (isHandwritingPage) {
                    CandidateBarState.Idle
                } else if (englishGlide != null) {
                    CandidateBarState.AssociationOnly(candidates = englishGlide.candidates, highlightIndex = 0)
                } else if (liveGlide != null) {
                    val texts = liveGlide.candidates.map { it.text }
                    val comments = liveGlide.candidates.map { it.comment }
                    val (shownTexts, shownComments) = when {
                        glossSwap -> CandidateGlossary.swapped(texts, comments)
                        glossChinese -> texts to CandidateGlossary.annotate(texts, comments)
                        else -> texts to comments
                    }
                    CandidateBarState.ChineseCandidates(
                        candidates = shownTexts, comments = shownComments,
                        inputText = liveGlide.inputText, preeditText = liveGlide.preeditText,
                        hasMore = liveGlide.hasNextPage,
                    )
                } else if (cs.englishFirstCompletionPending && cs.pendingEnglishText.isNotEmpty() &&
                    (state.isAsciiMode || state.inputProfile.typesLettersDirectly)) {
                    CandidateBarState.Idle
                } else {
                    // 计算器结果只看候选状态自己带的标记（GitHub #289），不受展开页数据影响。
                    val calculator = cs.showsCalculator
                    val expandedBar = expandedDataMode && !calculator
                    val barTexts = if (expandedBar) railExpanded.map { it.second.text } else cs.candidates
                    val barComments = if (expandedBar) railExpanded.map { it.second.comment } else cs.candidateComments
                    // 跟着候选下标走的都要在这里一起挑：候选栏上显示的就是文本和注释两项
                    // （自造词、纠错标记按词文本索引，不随位置走）；漏掉一项就会注释串到别的字上。
                    val (keptTexts, keptComments) = if (strokeBarFilter == null) barTexts to barComments
                    else strokeBarFilter.map { cs.candidates[it] } to
                        strokeBarFilter.map { cs.candidateComments.getOrNull(it).orEmpty() }
                    val (shownTexts, shownComments) = when {
                        // 拆字读音（位置候选旁边／只在展开页）：这一行就是展开页的第一行，与页面其余候选同一规矩。
                        radicalReadingExpandedBar -> keptTexts to keptComments
                        glossSwap -> CandidateGlossary.swapped(keptTexts, keptComments)
                        glossChinese -> keptTexts to CandidateGlossary.annotate(keptTexts, keptComments)
                        else -> keptTexts to keptComments
                    }
                    CandidateBarState.from(
                        candidates = shownTexts,
                        candidateComments = shownComments,
                        inputText = cs.inputText,
                        preeditText = cs.shownPreedit(state.inputProfile),
                        isComposing = cs.isComposing,
                        associationCandidates = if (cs.showsTypedEnglishWord) {
                            listOf(cs.pendingEnglishText) + cs.associationCandidates
                        } else {
                            cs.associationCandidates
                        },
                        isShowingRecentClipboard = cs.isShowingRecentClipboard,
                        hasNextPage = cs.hasNextPage,
                        isCalculatorActive = calculator,
                        smsVerificationCode = cs.smsVerificationCode,
                        clipboardImage = cs.clipboardImage,
                        clipboardExtractedCount = cs.clipboardExtractedCount,
                        highlightIndex = if (expandedDataMode || !cs.usesT9CandidateNavigation(state.inputProfile)) 0
                            else cs.highlightedCandidateIndex,
                        // 实体键盘的高亮是引擎索引：笔画筛过之后位置对不上，先不给高亮（那一位可能已经被筛掉）。
                        hardwareHighlightIndex = if (strokeBarFilter == null) hardwareCandidateHighlight else null,
                        associationHighlightIndex = cs.focusedT9AssociationIndex,
                        // 英文补全不出 ▾，同 1.15.101（11-21 恢复）。
                        expandAssociations = cs.pendingEnglishText.isEmpty(),
                        // 拆字模式：编码栏里只有部件码、没有 uU 前缀，读音显示靠这个标记认出拆字输入。
                        radicalLookup = cs.isRadicalLookup,
                    )
                }
            }

            val predictionPending = predictionTransition?.collectAsStateWithLifecycle()?.value == true
            var previousBar by remember(state.inputSessionId) { mutableStateOf<CandidateBarState?>(null) }
            SideEffect {
                if (candidateBarState is CandidateBarState.ChineseCandidates || candidateBarState is CandidateBarState.AssociationOnly) {
                    previousBar = candidateBarState
                } else if (candidateBarState is CandidateBarState.Idle && !predictionPending) {
                    previousBar = null
                }
            }
            val holdingBar = predictionPending && candidateBarState is CandidateBarState.Idle && previousBar != null
            val correctionVisible = rememberCorrectionMarksVisible()
            val doublePinyinKeysShown = rememberDoublePinyinKeysShown()
            val correctionScheme = remember(state.currentSchemaId) {
                com.kingzcheung.xime.settings.DoublePinyinSchemes.find(state.currentSchemaId)
            }
            // 候选上方那行拼音不管「显示纠错标记」开没开都显示首选的纠正读音；候选旁边的只在开着时显示。
            val allCorrectionMarks = remember(cs.correctedCandidates, correctionScheme, doublePinyinKeysShown) {
                when {
                    correctionScheme == null || !doublePinyinKeysShown -> cs.correctedCandidates
                    else -> cs.correctedCandidates.mapValues { (_, marks) ->
                        com.kingzcheung.xime.rime.CorrectionMarks.doublePinyin(marks, correctionScheme)
                    }
                }
            }
            val correctionMarks = if (correctionVisible) allCorrectionMarks else emptyMap()
            // 贴边拼音的纠正读音可以关（#586）：关掉时照打的字母显示，和气泡一样。
            val lineCorrected = rememberPreeditLineCorrected()
            // 「拼音显示声调」：双拼显示按键时拼音是按键不是拼法，不标。
            val preeditToneData = rememberPreeditToneData(inputPreferences.preeditTones &&
                !(correctionScheme != null && doublePinyinKeysShown))
            // 「显示自造词角标」关着时不画小圆点，候选宽度也按没角标算；学习照常。
            val learnedMarkVisible = rememberLearnedMarkVisible()
            androidx.compose.runtime.CompositionLocalProvider(
                LocalLearnedCandidates provides if (learnedMarkVisible) cs.learnedCandidates else emptySet(),
                LocalCorrectedCandidates provides correctionMarks,
                LocalPreeditLineCorrections provides if (lineCorrected) allCorrectionMarks else emptyMap(),
                LocalPreeditToneData provides preeditToneData,
                // 笔画方案的编码在组字区里自己画（11-23）。
                LocalStrokeGlyphDrawing provides (!state.isAsciiMode &&
                    state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.STROKE),
                LocalSentenceSelection provides sentenceDragOwnerState,
                LocalPreeditOrigin provides preeditOrigin,
                LocalSentenceCandidateHighlight provides sentenceEdit?.let { owner ->
                    val replacement = sentenceReplacement(owner)
                    SentenceCandidateHighlight(owner.sentence(replacement), owner.start, owner.start + replacement.length)
                },
                LocalCorrectionFullScheme provides correctionScheme.takeIf { !doublePinyinKeysShown }) {
            ScaledCandidateBar(candidateBarScaleState.floatValue) {
            CandidateBar(
                modifier = Modifier.then(if (holdingBar) Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                .changes.forEach { it.consume() }
                        }
                    }
                } else Modifier)
                    .clipboardPanelExpandGesture().drawWithContent {
                    drawContent()
                    InputLatencyTrace.finish(candidateState.value.traceEventId, "draw-submitted")
                },
                state = if (barPage is KeyboardPage.Overlay || candidateBarState is CandidateBarState.ClipboardDisplay &&
                    (state.voiceSticky || state.isHandwritingMode || viewModel.hasTemporaryHandwriting))
                    CandidateBarState.Idle else if (holdingBar) previousBar!! else candidateBarState,
                glidePreviewText = glideCandidatePreview.value,
                isGlidePreview = liveGlide != null || englishGlide != null,
                directEnglishInput = state.isAsciiMode || state.inputProfile.typesLettersDirectly,
                strokeLabel = strokeBarLabel,
                page = barPage,
                candidatePageExpanded = candidatePageExpanded,
                commentsAreGlosses = glossChinese && CandidateGlossary.isLoaded,
                // 数字键在服务层按引擎索引取候选，筛过之后栏里的序号与它对不上，标出来只会点错字。
                showNumberLabels = hardwareKeyboardConnected && !state.isAsciiMode && cs.pendingEnglishText.isEmpty() &&
                    !showHandwritingCandidates && !expandedDataMode && strokeBarFilter == null,
                isFloatingMode = state.isFloatingMode,
                isVoiceSticky = state.voiceSticky,
                voiceAmplitude = voiceAmplitudeState.value,
                voiceSpectrum = voiceSpectrumState.value,
                voiceRecognitionState = state.voiceRecognitionState,
                voicePluginName = state.voicePluginName,
                toolbarActions = toolbarQuickActions,
                visuals = CandidateBarVisuals(
                    backgroundColor = Color.Transparent,
                    textColor = candidateTextColor,
                    dividerColor = dividerColor,
                    accentColor = accentColor,
                    selectedTextColor = candidateSelectedTextColor,
                    isDarkTheme = state.isDarkTheme,
                    preeditBackgroundColor = keyBgColor,
                ),
                callbacks = CandidateBarCallbacks(
                    onVisibleCandidatesChanged = {
                        visibleBarCandidates = it
                        visibleBarCandidateRevision = cs.engineRevision
                        visibleBarUsesExpanded = expandedDataMode
                    },
                    onVisibleAssociationsChanged = { visibleBarAssociations = it },
                    onReorderToolbar = if (inlineEditor.active) null else callbacks.onUpdateToolbarButtons,
                    // 点最左那格已画的笔画：清空笔画，候选回到完整列表。
                    // 两件事必须一起做：只清笔画串的话候选栏恢复了，空格提交却还是上一个筛出来的字。
                    onStrokeLabelClick = {
                        toolbarFeedback()
                        candidateStrokeChars.value = ""
                        CandidateStrokePick.clear()
                    },
                    onCancelInput = {
                        if (sentenceEdit != null) {
                            closeSentenceEdit()
                            viewModel.setCandidatePageExpanded(false)
                            return@CandidateBarCallbacks
                        }
                        closePreeditEditor()
                        toolbarFeedback()
                        viewModel.setCandidatePageExpanded(false)
                        if (showHandwritingCandidates) {
                            clearHandwriting()
                        } else if (candidateBarState is CandidateBarState.AssociationOnly &&
                            cs.pendingEnglishText.isEmpty() && callbacks.onClearAssociation != null) {
                            callbacks.onClearAssociation.invoke()
                        } else {
                            callbacks.onKeyPress("clear_composition", false)
                        }
                    },
                    onDismissClipboardPreview = {
                        toolbarFeedback()
                        callbacks.onDismissClipboardPreview?.invoke()
                    },
                    onOpenClipboard = {
                        toolbarFeedback()
                        callbacks.onDismissClipboardPreview?.invoke()
                        viewModel.showOverlay(OverlayRoute.Clipboard(0))
                    },
                    onClipboardImageSelect = callbacks.onClipboardImageSelect,
                    onExpandClipboardImages = callbacks.onExpandClipboardImages,
                    onCandidateSelect = select@{ index ->
                        if (sentenceEdit != null) {
                            if (index == 0) applySentenceEdit(true)
                            else if (sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected) sentenceWords.getOrNull(index - 1)?.let { selectSentenceCandidate(it) }
                            return@select
                        }
                        if (liveGlide != null || englishGlide != null) return@select
                        if (!showHandwritingCandidates && !callbacks.isCandidateSnapshotCurrent(cs)) return@select
                        closePreeditEditor()
                        if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                            selectHandwriting(index)
                        } else if (expandedDataMode && !cs.showsCalculator) {
                            // 展开态候选栏数据源=全量列表（筛选态为其单字子列表）：
                            // 位置索引经 railExpanded 换算全局索引再走全局链路
                            val globalIndex = railExpanded.getOrNull(index)?.first
                            if (globalIndex != null) {
                                callbacks.onGlobalCandidateSelect?.invoke(globalIndex)
                            }
                        } else {
                            // 笔画筛过之后位置≠引擎索引：和展开态 railExpanded 一样，先换算回去再走原链路，
                            // 上面那条 isCandidateSnapshotCurrent 照旧管着这一批候选是不是还在。
                            callbacks.onCandidateSelect(strokeBarFilter?.getOrNull(index) ?: index)
                        }
                    },
                    onCandidateStripScrolled = {
                        if (sentenceEdit != null) return@CandidateBarCallbacks
                        // 展开着滑候选栏：收起展开页，候选栏接着用展开列表滑下去，同一个候选不出现两次。
                        if (candidatePageExpanded) {
                            viewModel.setCandidateStripExtended(true)
                            viewModel.setCandidatePageExpanded(false)
                        }
                    },
                    onCandidateStripNearEnd = {
                        // 只在引擎第一页、没有键盘焦点时接：展开列表从第一个候选排起，位置才对得上。
                        if (!candidatePageExpanded && !showHandwritingCandidates && cs.hasNextPage &&
                            !cs.hasPrevPage && cs.candidateFocus == null) callbacks.onExtendCandidateStrip?.invoke()
                    },
                    onCandidateLongPress = { index ->
                        if (sentenceEdit != null) return@CandidateBarCallbacks
                        // 手写候选：读手写列表（不是引擎列表），长按＝忘掉这个字从手写里学到的笔迹
                        val handwritingWord = if (showHandwritingCandidates) handwritingCandidates.getOrNull(index) else null
                        val railEntry = if (expandedDataMode && !showHandwritingCandidates) railExpanded.getOrNull(index) else null
                        // 取词、判断是不是首选、删词都用原索引：笔画筛过之后栏里的位置靠它换算，
                        // 展开态用 railExpanded 里的全局索引，两样都没有时位置就是原索引。
                        val barIndex = railEntry?.first ?: strokeBarFilter?.getOrNull(index) ?: index
                        val word = railEntry?.second?.text
                            ?: cs.candidates.getOrNull(barIndex)
                        if (showHandwritingCandidates) {
                            if (!handwritingWord.isNullOrEmpty()) deletePending = DeletePendingWord(handwritingWord,
                                "忘掉「$handwritingWord」从手写里学到的笔迹？内置的写法和训练样本照常能认。") {
                                com.kingzcheung.xime.handwriting.HandwritingTemplates.forget(handwritingContext, handwritingWord)
                            }
                        } else if (!word.isNullOrEmpty()) {
                            val parts = sentenceParts(callbacks, cs, word, first = barIndex == 0, state.inputProfile, inputPreferences.sentenceDragEdit)
                            deletePending = DeletePendingWord(word, pin = pinChoice(callbacks, cs, word), parts = parts) {
                                if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                                if (railEntry != null) {
                                    callbacks.onGlobalCandidateDelete?.invoke(railEntry.first)
                                } else {
                                    callbacks.onCandidateDelete?.invoke(barIndex)
                                }
                            }
                        }
                    },
                    onSentenceSelectionChange = { start, end -> updateSentenceDrag(start, end, cs.engineRevision) },
                    onSentenceSelectionEnd = ::endSentenceDrag,
                    onSentenceSelection = if (sentenceEdit == null && !showHandwritingCandidates && !glossSwap &&
                        !state.isAsciiMode && usesSentenceDragEdit(state.inputProfile) && strokeKeepsFirstCandidate &&
                        !expandedDataMode && sentenceDragApplies(cs.candidates.firstOrNull(), inputPreferences.sentenceDragEdit)) { start, end ->
                        callbacks.onOpenSentenceEdit?.invoke(start, end, cs.engineRevision) { owner ->
                            if (owner != null && callbacks.isCandidateSnapshotCurrent(cs)) {
                                closePreeditEditor()
                                sentenceEdit = owner
                                sentenceCode = owner.originalCode
                                sentenceWord = owner.originalWord
                                sentenceWordCode = owner.originalCode
                                sentenceReplaceOnType = true
                                sentenceJustSelected = false
                                callbacks.onSentencePreview?.invoke(owner, sentenceCode)
                                refreshSentenceWords(owner)
                                viewModel.setCandidatePageExpanded(true)
                            } else if (callbacks.isCandidateSnapshotCurrent(cs)) {
                                android.widget.Toast.makeText(quickContext, "这句话暂时无法按字对应编码", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else if (sentenceEdit == null && !showHandwritingCandidates && !glossSwap && !state.isAsciiMode &&
                        usesT9DragReselect(state.inputProfile) && callbacks.onReselectSentenceRange != null &&
                        !expandedDataMode && sentenceDragApplies(cs.candidates.firstOrNull(), inputPreferences.sentenceDragEdit)) { start, end ->
                        val sentence = cs.candidates.firstOrNull()
                        if (sentence != null && callbacks.isCandidateSnapshotCurrent(cs))
                            callbacks.onReselectSentenceRange?.invoke(sentence, start, end)
                    } else null,
                    onClearAssociation = {
                        toolbarFeedback()
                        if (showHandwritingCandidates) {
                            clearHandwriting()
                        } else {
                            callbacks.onClearAssociation?.invoke()
                        }
                    },
                    onLogoClick = {
                        toolbarFeedback()
                        viewModel.showOverlay(OverlayRoute.Menu)
                    },
                    onBack = {
                        toolbarFeedback()
                        if (inlineEditor.active) inlineEditor.cancel()
                        if (page is KeyboardPage.Overlay) {
                            viewModel.backFromOverlay()
                        } else if (isHandwritingPage) {
                            callbacks.onHandwritingToggle?.invoke()
                        } else if (showHandwritingCandidates) {
                            clearHandwriting()
                        } else if (page is KeyboardPage.Panel) {
                            viewModel.exitPanel()
                        } else {
                            viewModel.setCandidatePageExpanded(false)
                        }
                    },
                    onHideKeyboard = {
                        toolbarFeedback()
                        callbacks.onHideKeyboard?.invoke()
                        viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
                    },
                    onSaveQuickActions = {
                        toolbarFeedback()
                        callbacks.onUpdateQuickActions?.invoke(inlineEditor.finish())
                    },
                    onEditQuickActions = startInlineEditing,
                    onCollapseCandidates = {
                        toolbarFeedback()
                        viewModel.setCandidatePageExpanded(false)
                    },
                    onShowMoreCandidates = {
                        toolbarFeedback()
                        candidatePageOpening++
                        viewModel.setCandidatePageExpanded(true)
                        // 拉取跨页全量候选（展开页数据源，含首次展开）
                        if (sentenceEdit == null && candidateBarState !is CandidateBarState.AssociationOnly) callbacks.onRequestExpandedCandidates?.invoke()
                    },
                    onInputTextClick = {
                        if (candidateState.value.inputText.isNotEmpty()) {
                            callbacks.onClipboardSelect?.invoke(candidateState.value.inputText)
                        }
                    },
                    onAssociationSelect = select@{ index ->
                        if (englishGlide != null || liveGlide != null) return@select
                        if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                            selectHandwriting(index)
                        } else {
                            callbacks.onAssociationSelect?.invoke(index)
                            // 展开着点栏里的联想和点展开页里的一样：上屏后收起。
                            if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                        }
                    },
                ),
                inlineSuggestions = if (barPage is KeyboardPage.Overlay) emptyList<Any>() else inlineSuggestions,
                showPreeditPreview = preeditEditSession == null,
                inlinePreeditEditor = drawPreeditEditor,
                floatingPreeditEditor = drawFloatingPreeditEditor,
                onEditPreedit = if (liveGlide == null && englishGlide == null && glideCandidatePreview.value.isEmpty() && !state.isAsciiMode && !isHandwritingPage &&
                    com.kingzcheung.xime.rime.PinyinEditBuffer.supports(state.currentSchemaId) &&
                    callbacks.onOpenPreeditEditor != null) ({ letters: Int? ->
                    // 点在拼音哪里，打开会话时就在同一条队列任务里直接定位到该光标，不先画旧光标。
                    openPreeditEditor(letters)
                }) else null,
            )
            // 表情搜索区：和剪贴板搜索同一个位置——候选栏上方的一块，键盘主体（候选栏、工具栏、主键盘）
            // 整个留在下面。它算在「候选栏上面那一截」里（下面的标记量得到），面板照旧只盖按键。
            if (state.emojiSearchVisible) ExpressionSearchArea(
                heightDp = state.emojiSearchAreaHeightDp,
                compact = state.emojiSearchCompact,
                // 一级还没选时二级行列哪一类：进来前面板停在哪个页签就列哪一类；插件页签不按类型收窄。
                pageKind = expressionKindOfTab(viewModel.expressionPanel.tabId),
                textColor = keyTextColor,
                accentColor = accentColor,
                // 正在拼的拼音在结果区里才读：按一下键只重组结果区。
                composing = { candidateState.value.let { if (it.isComposing) it.shownPreedit(state.inputProfile) else "" } },
                pickedKaomoji = pickedKaomoji,
                onPick = { text ->
                    // 点搜索结果：出字的反馈和点表情格一样；字进应用，不进搜索框。
                    val effect = callbacks.onKeyFeedbackEffect
                    if (effect != null) effect(text) else onHapticFeedback?.invoke()
                    callbacks.onExpressionSearchPick?.invoke(text)
                },
                onHapticFeedback = onHapticFeedback,
                onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
                onClose = { toolbarFeedback(); viewModel.toggleEmojiSearch() },
            )
            // 量候选栏的顶边：不占地方的标记，位置就是上面各栏加起来的高度。
            Spacer(Modifier.onPlaced { aboveCandidateBarPx.intValue = it.positionInParent().y.roundToInt() })
            // Opening a tool must not insert a row and shrink the underlying handwriting canvas.
            // 「整行」拼音是候选栏上面多出来的一行，只给这条主候选栏（键盘已按 preeditStripDp 加高）。
            if (!state.handwritingExpanded || candidatePageExpanded) {
                CompositionLocalProvider(LocalPreeditStripRow provides state.preeditStripDp.dp) {
                    KeyboardCandidateBar(
                        page,
                        candidateBarSources,
                        candidateStrokeTable,
                        state,
                        viewModel,
                        callbacks,
                        page,
                        inputPreferences,
                        inlineEditor,
                        inlineSuggestions,
                        hardwareCandidateHighlight,
                        hardwareKeyboardConnected,
                        isHandwritingPage,
                        showHandwritingCandidates,
                        handwritingComments,
                        handwritingContext,
                        quickContext,
                        toolbarQuickActions,
                        toolbarFeedback,
                        startInlineEditing,
                        keyBgColor,
                        accentColor,
                        candidateTextColor,
                        candidateSelectedTextColor,
                        dividerColor,
                        drawPreeditEditor,
                        drawFloatingPreeditEditor,
                        { owner -> sentenceReplacement(owner) },
                        { commit -> applySentenceEdit(commit) },
                        { candidate -> selectSentenceCandidate(candidate) },
                        { owner -> refreshSentenceWords(owner) },
                        { start, end, revision -> updateSentenceDrag(start, end, revision) },
                        { endSentenceDrag() },
                        { closeSentenceEdit() },
                        { closePreeditEditor() },
                        { initialLetters -> openPreeditEditor(initialLetters) },
                        { index -> selectHandwriting(index) },
                        { clearHandwriting() },
                    )
                }
            }

            val renderExpandedCandidates: @Composable () -> Unit = {
                val cs = candidateState.value
                // 候选展开页：候选栏的在位展开态（顶部即真实候选栏，实时跟随编码/删除变化）。
                // 数据源为服务层的跨页全量候选（expandedCandidates），行分组惰性渲染
                // （LazyColumn 只画可见行），可上下滑动 + 翻页键滚动一屏，不驱动 rime 翻页。
                val allExpanded = candidateState.value.expandedCandidates
                // 左栏符号复刻当前键盘左栏：九键/笔画各自的可自定义 side_symbols
                // （configVersion 参与重组，保证设置改动后刷新）；其余布局用默认快捷符号
                val configVersion by KeysConfigHelper.configVersion.collectAsStateWithLifecycle()
                val customRailSymbols = remember(configVersion, keyboardState) {
                    when (keyboardState) {
                        is KeyboardLayoutState.T9Pinyin -> KeysConfigHelper.getT9SideSymbols()
                        is KeyboardLayoutState.Stroke -> KeysConfigHelper.getStrokeSideSymbols()
                        else -> null
                    }
                }
                val isT9Layout = keyboardState is KeyboardLayoutState.T9Pinyin
                val syllableRevision = candidateState.value.engineRevision
                val canChooseSyllable = sentenceEdit == null && !isT9Layout && !state.isAsciiMode &&
                    state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
                    state.inputProfile.capabilities.editablePinyin && candidateState.value.isComposing
                val merged14 = state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
                var syllableChoices by remember(state.inputSessionId, state.currentSchemaId, merged14) {
                    mutableStateOf<com.kingzcheung.xime.rime.PinyinSyllableChoices?>(null)
                }
                var syllableRequest by remember { mutableIntStateOf(0) }
                LaunchedEffect(canChooseSyllable, syllableRevision, state.inputSessionId, state.currentSchemaId, merged14) {
                    val request = ++syllableRequest
                    if (!canChooseSyllable) syllableChoices = null
                    else callbacks.onRequestPinyinSyllables?.invoke(syllableRevision) { choices ->
                        if (request == syllableRequest && candidateState.value.engineRevision == syllableRevision)
                            syllableChoices = choices
                    }
                    try { kotlinx.coroutines.awaitCancellation() }
                    finally { if (request == syllableRequest) syllableRequest++ }
                }
                val railPinyinOptions =
                    if (isT9Layout) t9Controller.firstOptions.map { it.pinyin }
                    else syllableChoices?.labels.orEmpty()
                val railPinyinNear = if (isT9Layout) t9Controller.firstOptions.map { it.near } else emptyList()
                val railSelectedPinyinIndex =
                    if (isT9Layout && t9Controller.leftPanelState ==
                        T9InputController.LeftPanelState.SELECTION
                    ) t9Controller.firstOptions.indexOf(t9Controller.selectedOption)
                    else if (!isT9Layout) syllableChoices?.selectedIndex ?: -1 else -1
                // 仅过滤并保留引擎索引；换行在候选区测得实际可用宽度后进行。
                val glossExpanded = !state.isAsciiMode && state.inputProfile.language == InputLanguage.CHINESE
                val expandedGlossRevision = CandidateGlossary.revision
                // 拆字注音：展开页这批候选的注释已被服务层换成读音（见 RadicalReading.shouldShowInExpanded），
                // 英文释义不能再顶掉它。
                val radicalReadingExpanded = shouldShowInExpanded(LocalContext.current, isRadicalSession(cs.inputText, cs.isRadicalLookup))
                // 展开页和上面的候选栏是两个组合范围，笔画串得在这里单独读一次（为空表示没画）。
                val strokePagePrefix = candidateStrokeChars.value
                val currentEntries = remember(allExpanded, singleCharFilter, visibleBarCandidates, glossExpanded,
                    expandedGlossRevision, strokePagePrefix, radicalReadingExpanded, candidateStrokeTable) {
                    val base = ExpandedCandidatePager.filterIndices(allExpanded, singleCharFilter)
                    // 展开页再接一层笔画筛（首字前缀，和收起态同一个判定）。码表在界面层，
                    // 不往服务层的分页器里传；筛完仍带全局原索引，点选不用改。
                    // 一条都不剩就退回不筛，和收起态一致：画错一笔不该看到一个空页面。
                    val table = candidateStrokeTable
                    val indices = if (strokePagePrefix.isEmpty() || table == null) base
                        else base.filter { table.matches(allExpanded[it].text, strokePagePrefix) }.takeIf { it.isNotEmpty() } ?: base
                    indices.map { gi ->
                        val comment = allExpanded[gi].comment
                        CandidateEntry(allExpanded[gi].text,
                            if (glossExpanded && !radicalReadingExpanded) CandidateGlossary.annotate(allExpanded[gi].text, comment) else comment, gi)
                    }.let { entries ->
                        // Exclude only the exact rendered prefix; preserve native selection indices.
                        remainingCandidates(entries, visibleBarCandidates)
                    }
                }
                var lastExpandedFrame by remember(candidatePageOpening, state.inputSessionId, singleCharFilter) {
                    mutableStateOf(0L to emptyList<CandidateEntry>())
                }
                val expandedReady = cs.expandedCandidatesLoaded && visibleBarUsesExpanded &&
                    visibleBarCandidateRevision == cs.engineRevision
                SideEffect {
                    if (expandedReady) lastExpandedFrame = cs.engineRevision to currentEntries
                }
                // Keep the previous frame until both sides have measured the new revision.
                val expandedEntries = if (!expandedReady && cs.candidates.isNotEmpty()) lastExpandedFrame.second else currentEntries
                val displayedExpandedRevision = if (!expandedReady && cs.candidates.isNotEmpty()) lastExpandedFrame.first else cs.engineRevision
                val candidateQwerty = remember(configVersion, keyboardState, state.inputProfile,
                    inputPreferences.splitKeyboardEnabled, underlyingPage) {
                    val ascii = keyboardState is KeyboardLayoutState.English
                    val usesQwerty = underlyingPage == KeyboardPage.Main(MainType.FULL) &&
                        (ascii || keyboardState is KeyboardLayoutState.Chinese &&
                            state.inputProfile.layout.kind in setOf(
                                com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC,
                                com.kingzcheung.xime.settings.LayoutKind.MERGED))
                    if (!usesQwerty) null else {
                        val custom = KeysConfigHelper.letterLayout(state.currentSchemaId, ascii)
                        candidateQwertyGeometry(custom?.typingRows() ?: KeysConfigHelper.getKeyRows(state.currentSchemaId, ascii),
                            fourteenKey = !ascii && state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14,
                            custom = custom != null,
                            split = inputPreferences.splitKeyboardEnabled && supportsSplitKeyboard(state.currentSchemaId, ascii))
                    }
                }
                val barAssociationCount = visibleBarAssociations.size
                // 栏里的联想序号：英文打字时第一个是已打的原词（[associationWordAt] 同一规矩），展开页接着往下排。
                val barAssociationWords = if (cs.showsTypedEnglishWord)
                    listOf(cs.pendingEnglishText) + cs.associationCandidates else cs.associationCandidates
                // 笔画在筛时候选栏里没有联想，展开页也不列：栏里的位序那时和引擎位序对不上，接着排会接错项。
                val strokeHidesAssociations = strokePagePrefix.isNotEmpty() && candidateStrokeTable != null
                // 有笔画时展开页退格键的滑动全部变成清笔画；没笔画时传 null，展开页的手势一点不变。
                val clearStrokeFilter: (() -> Unit)? = if (strokePagePrefix.isEmpty()) null else ({
                    candidateStrokeChars.value = ""
                    CandidateStrokePick.clear()
                })
                CandidatePage(
                    state = CandidatePageState(
                        candidates = sentenceEdit?.let {
                            val entries = sentenceWords.mapIndexed { index, word -> CandidateEntry(word.text, globalIndex = index) }
                            remainingCandidates(entries, visibleBarCandidates.drop(1))
                        }
                            ?: expandedEntries,
                        engineRevision = displayedExpandedRevision,
                        associationCandidates = if (sentenceEdit != null || strokeHidesAssociations) emptyList()
                            else barAssociationWords.drop(barAssociationCount),
                        backgroundColor = keyboardBgColor,
                        textColor = candidateTextColor,
                        keyBackgroundColor = keyBgColor,
                        bottomPaddingDp = renderedBottomPaddingDp,
                        singleCharFilter = singleCharFilter,
                        railSymbols = if (sentenceEdit != null || canChooseSyllable && merged14) emptyList() else customRailSymbols?.takeIf { it.isNotEmpty() },
                        railPinyinOptions = if (sentenceEdit != null) sentenceOptions.map { it.pinyin } else railPinyinOptions,
                        railPinyinNear = railPinyinNear,
                        choosingMergedLetter = syllableChoices?.letterGroup != null,
                        railSelectedPinyinIndex = if (sentenceEdit != null) sentenceOptions.indexOfFirst { it.selected } else railSelectedPinyinIndex,
                        railAccentColor = accentColor,
                        enterKeyText = state.enterKeyText,
                        matchT9Geometry = isT9Layout,
                        qwertyGeometry = candidateQwerty,
                        floating = state.isFloatingMode,
                        inputText = cs.inputText,
                        // 拆字模式无前缀可看，展开页的读音显示靠这个标记（同候选栏）。
                        radicalLookup = cs.isRadicalLookup,
                    ),
                    callbacks = CandidatePageCallbacks(
                        // 展开页里左右划收回：只在「候选滑到头回弹展开」打开时有（11-21 他：默认关，同 1.15.101）。
                        onCollapse = if (inputPreferences.candidateSwipeExpand) {
                            {
                                toolbarFeedback()
                                viewModel.setCandidatePageExpanded(false)
                            }
                        } else null,
                        onCandidateSelect = { entry ->
                            if (sentenceEdit != null) {
                                if (sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected) sentenceWords.getOrNull(entry.globalIndex)?.let {
                                    selectSentenceCandidate(it)
                                }
                                return@CandidatePageCallbacks
                            }
                            if (!expandedReady || !candidateState.value.expandedCandidatesLoaded) return@CandidatePageCallbacks
                            if (!callbacks.isCandidateSnapshotCurrent(cs)) return@CandidatePageCallbacks
                            // entry.globalIndex 即跨页全局索引（引擎侧 select_candidate）
                            callbacks.onGlobalCandidateSelect?.invoke(entry.globalIndex)
                        },
                        onCandidateLongPress = { entry ->
                            if (sentenceEdit != null) return@CandidatePageCallbacks
                            if (!expandedReady || !candidateState.value.expandedCandidatesLoaded) return@CandidatePageCallbacks
                            // 长按删除自造词：与候选栏共用确认弹窗
                            val word = cs.expandedCandidates
                                .getOrNull(entry.globalIndex)?.text
                            if (!word.isNullOrEmpty()) {
                                onHapticFeedback?.invoke()
                                val parts = sentenceParts(callbacks, cs, word, first = entry.globalIndex == 0, state.inputProfile, inputPreferences.sentenceDragEdit)
                                deletePending = DeletePendingWord(word, pin = pinChoice(callbacks, cs, word), parts = parts) {
                                    if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                                    callbacks.onGlobalCandidateDelete?.invoke(entry.globalIndex)
                                }
                            }
                        },
                        onToggleSingleCharFilter = {
                            onHapticFeedback?.invoke()
                            viewModel.toggleSingleCharFilter()
                            if (viewModel.singleCharFilter.value) callbacks.onSingleCharFilterOn?.invoke()
                        }.takeIf { sentenceEdit == null && (cs.isComposing || cs.candidates.isNotEmpty()) },
                        onAssociationSelect = select@{ index ->
                            val sourceIndex = index + barAssociationCount
                            val word = barAssociationWords.getOrNull(sourceIndex) ?: return@select
                            val current = candidateState.value
                            if (cs.pendingEnglishText != current.pendingEnglishText ||
                                com.kingzcheung.xime.service.associationWordAt(current, sourceIndex) != word) return@select
                            callbacks.onAssociationSelect?.invoke(sourceIndex)
                            viewModel.setCandidatePageExpanded(false)
                        },
                        onRailPinyinSelect = { index ->
                            onHapticFeedback?.invoke()
                            if (sentenceEdit != null) {
                                val owner = sentenceEdit
                                val option = sentenceOptions.getOrNull(index).takeIf { sentenceWordsCode == sentenceCode }
                                if (owner != null && option != null) {
                                    sentenceSelected = sentenceSelected.takeWhile { it.end <= option.start } + option
                                    refreshSentenceWords(owner)
                                }
                            } else if (isT9Layout) {
                                // 与九键键盘左栏同语义：切换音节选项，引擎重组后
                                // 服务层重拉全量候选，展开页内容随之刷新
                                t9Controller.firstOptions.getOrNull(index)?.let {
                                    t9Controller.onChoiceSelected(it)
                                }
                            } else {
                                val snapshot = syllableChoices
                                if (snapshot != null && snapshot.engineRevision == candidateState.value.engineRevision) {
                                    val request = syllableRequest
                                    callbacks.onSelectPinyinSyllable?.invoke(snapshot, index) { updated ->
                                        if (request == syllableRequest) syllableChoices = updated
                                    }
                                }
                            }
                        },
                        onCommitText = { text ->
                            onHapticFeedback?.invoke()
                            if (customRailSymbols != null) {
                                // 九键/笔画左栏符号：与键盘本体左栏同路径（onKeyPress，
                                // 由 rime punctuator 决定顶屏/上屏行为）
                                callbacks.onKeyPress(text, false)
                            } else {
                                callbacks.onCommitText?.invoke(text)
                            }
                        },
                        onDelete = {
                            // 有笔画时退格先退最后一笔：画错了要能退，不能把正打着拼音的字删了。
                            // 退到没有笔画，筛选自己就恢复完整（筛选和空格的结论都按空串处理）。
                            if (candidateStrokeChars.value.isNotEmpty()) {
                                candidateStrokeChars.value = candidateStrokeChars.value.dropLast(1)
                            } else if (isT9Layout) {
                                // 与九键键盘本体退格键（T9KeyboardLayout.handleDelete）
                                // 完全同路径：T9 撤销模型（删未分配数字/撤销左栏选择/
                                // 撤销上屏），buffer→rime 经 FlushRimeInput 同步；
                                // 引擎不消费时才转服务层普通删除。此前直接走
                                // onKeyPress("delete") 缺 flush，T9 buffer 已回退但
                                // rime composition 不刷新，表现为连按多次才删掉
                                t9Controller.onDeleted { result ->
                                    when (result) {
                                        T9InputController.DeleteResult.UNDO_COMMIT ->
                                            t9Controller.clearRimeAndResend()
                                        T9InputController.DeleteResult.NOT_CONSUMED ->
                                            callbacks.onKeyPress("delete", false)
                                        else -> {}
                                    }
                                }
                            } else {
                                // 与九键左栏同一规则：选过拼音时，删除键先撤销最后选的那个拼音，没有可撤销的才删字。
                                val snapshot = syllableChoices
                                val undo = callbacks.onUndoPinyinSyllable
                                if (snapshot != null && snapshot.chosen > 0 && undo != null &&
                                    snapshot.engineRevision == candidateState.value.engineRevision) {
                                    val request = syllableRequest
                                    undo(snapshot, { callbacks.onKeyPress("delete", false) }) { updated ->
                                        if (request == syllableRequest) syllableChoices = updated
                                    }
                                } else {
                                    callbacks.onKeyPress("delete", false)
                                }
                            }
                        },
                        onClearStrokeFilter = clearStrokeFilter,
                        onClear = { callbacks.onKeyPress("clear_all", false) },
                        onEnter = {
                            callbacks.onKeyPress("enter", false)
                        },
                        onKeyPressDown = callbacks.onKeyPressDown,
                        onKeyRelease = callbacks.onKeyRelease,
                        onClearComposition = { callbacks.onKeyPress("clear_composition", false) },
                        onUndoClear = { callbacks.onKeyPress("undo_clear", false) },
                    ),
                    pageScrollEvents = viewModel.expandedPageScrollEvents,
                    onHapticFeedback = onHapticFeedback,
                    modifier = panelMaterial.fillMaxSize()
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth().testTag("keyboard-underlay")) {
            // 空格起笔画的那一笔：只画不筛。点表按键盘本层坐标存（进来时减掉根偏移），
            // 所以键盘移动、换悬浮位置时手上这一笔不用重算。
            val candidateStrokeInk = remember { androidx.compose.runtime.mutableStateListOf<com.kingzcheung.xime.handwriting.StrokePoint>() }
            var candidateStrokeRoot by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
            // 「跟随主题」的墨色无论用户选没选颜色都要推导一次，不能放进条件分支，否则组合顺序会随偏好变。
            val candidateStrokeThemeInk = com.kingzcheung.xime.handwriting.rememberHandwritingInk(keyboardBgColor)
            // 选了颜色就原样用，不做对比度修正；没选才回到主题墨色。手写笔与手指共用一个墨色。
            val candidateStrokeInkColor = inputPreferences.handwritingInkColor
                ?.let { Color(it.toInt()) } ?: candidateStrokeThemeInk
            // 样式与粗细倍率同样取偏好值。
            val candidateStrokeStyle = inputPreferences.handwritingInkStyle
            val candidateStrokeParams = StrokeStyleParams(widthScale = inputPreferences.handwritingInkWidth)
            // 这条路径上只有正在写的那一笔，已完成笔迹始终是空的；缓存照规矩由 composition 持有。
            val candidateStrokePaths = remember { StrokePathCache() }
            fun updateCandidateStrokeInk(point: androidx.compose.ui.geometry.Offset?) {
                if (point == null) candidateStrokeInk.clear()
                else (point - candidateStrokeRoot).let { candidateStrokeInk.add(com.kingzcheung.xime.handwriting.StrokePoint(it.x, it.y)) }
            }
            // 画完一笔（空格起笔和键盘笔画输入共用这一串）：累加成串，筛掉的候选变少时顺手把栏撑开一点。
            val triggerStroke: (Char) -> Unit = { ch ->
                // 最多留 8 笔：再多就是在猜字，也没人会记得自己画了哪几笔。
                candidateStrokeChars.value = (candidateStrokeChars.value + ch).takeLast(8)
                // 筛完候选变少了，栏里还是原来那么窄：撑开一点，让筛过的更多字看得到。
                // 已经撑到最大、没有候选、展开页开着时不用撑（那几种情况下撑不开或没必要）。
                if (!candidatePageExpanded && !candidateStripExtended &&
                    candidateState.value.candidates.isNotEmpty()) callbacks.onExtendCandidateStrip?.invoke()
            }
            // 这一笔画判定出来的笔形累加成串（见外层的 candidateStrokeChars），候选栏拿它筛。
            val spaceStrokeController = remember(candidatePageExpanded, state.isAsciiMode,
                showHandwritingCandidates, state.inputProfile.language, candidateStrokeTable, state.inputSessionId,
                state.currentSchemaId, inputPreferences.spaceStrokeFilter) {
                SpaceStrokeController(
                    // 每次滑动瞬间才读：候选每按一键都变，写成入参会把整块键盘拖进重组。
                    // 撑开的候选栏也接：展开态那一串候选同样按笔画筛过了，可以接着画第二笔、第三笔。
                    // 只在中文方案里接：笔画表是汉字表，日文罗马字之类画一笔只会把候选筛空。
                    canTrigger = {
                        inputPreferences.spaceStrokeFilter && !candidatePageExpanded &&
                            !state.isAsciiMode && state.inputProfile.language == InputLanguage.CHINESE &&
                            !showHandwritingCandidates && candidateStrokeTable != null &&
                            candidateState.value.let { cs ->
                                cs.isComposing || cs.candidates.isNotEmpty() || cs.associationCandidates.isNotEmpty()
                            }
                    },
                    // 起笔不清笔画串：连着画几笔要累加成串（见 onStrokeTriggered）。
                    onDrawingChanged = { },
                    onInkPoint = ::updateCandidateStrokeInk,
                    onStrokeTriggered = triggerStroke,
                )
            }
            // 笔画串只管当前那一轮候选：下面每一条变了都是新一轮，旧笔画留着就会筛掉对的字。
            // 空格提交的结论同样属于上一轮，和笔画串放在一起清。
            // 换方案、换输入会话、进出英文。
            // 换键盘布局同样是新一轮：26 键切九键、九键切走，上一种布局画的那几笔不能带到下一种。
            LaunchedEffect(state.inputSessionId, state.currentSchemaId, state.isAsciiMode, state.inputProfile.layout) {
                candidateStrokeChars.value = ""
                CandidateStrokePick.clear()
            }
            // 拼音改了（再打一个字母、退格）。
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.inputText }.drop(1).collect {
                    candidateStrokeChars.value = ""
                    CandidateStrokePick.clear()
                }
            }
            // 上屏后换了一组联想：前一组留下的笔画与这一组首选对不上。
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.associationCandidates }.drop(1).collect {
                    candidateStrokeChars.value = ""
                    CandidateStrokePick.clear()
                }
            }
            // 离开组词（上屏、清空）：没有候选可筛了。
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.isComposing }.collect { composing ->
                    if (!composing) {
                        candidateStrokeChars.value = ""
                        CandidateStrokePick.clear()
                    }
                }
            }
            // 候选页展开或收起：展开时把笔画留着（收起态画一笔、展开看更多，看到的还得是筛过的），
            // 只把空格提交的结论作废（展开态按不到空格）；收起时才连笔画一起清，回到收起态就是新一轮。
            LaunchedEffect(candidatePageExpanded) {
                CandidateStrokePick.clear()
                if (!candidatePageExpanded) candidateStrokeChars.value = ""
            }
            // 开关关掉：这一串不再有用；重新打开时也从空白开始。
            LaunchedEffect(inputPreferences.spaceStrokeFilter) {
                candidateStrokeChars.value = ""
                CandidateStrokePick.clear()
            }
            val clipboardPanel = LocalClipboardPanelExpansion.current
            val stableUnderlayState = if (clipboardPanel != null) {
                val normal = state.copy(keyboardHeightDp = clipboardPanel.collapsedHeight)
                remember(normal) { normal }
            } else state
            // 换布局（26/14/9、全键/手写/语音）或进出数字、常用符号页时新键盘快速淡入；不吞连点。
            // 中英切换不算换布局：直接换字，不淡入（深色主题下淡入看起来像黑了一下）。
            // 符号页收起（直接换页，没有揭幕）回到键盘时，键盘也同样淡入。
            val symbolPageShown = (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Symbol
            val underlaySwapKey = when (underlyingPage) {
                is KeyboardPage.Main -> listOf(underlyingPage.type, state.inputProfile.layout, symbolPageShown)
                is KeyboardPage.Panel -> listOf(underlyingPage.type, symbolPageShown)
                else -> null
            }
            Column(Modifier.clipboardUnderlaySize(clipboardPanel, state.keyboardHeightDp)
                .fillMaxSize()
                .then(if (state.themeId == com.kingzcheung.xime.ui.theme.TransparentGlassTheme.ID) Modifier
                    else Modifier.cySwapFadeIn(underlaySwapKey, instantKey = listOf(state.isAsciiMode, state.inputProfile.language)))
                // 展开候选页和按键是同一格、同样大（剪贴板拉高、全屏手写除外）：按它的进度在本层坐标里挖，铺满时整层不画，不靠量出来的窗口位置。
                .excludeRevealedKeyboardPanels(panelsSeeKeyboardBackground, candidateReveal, overlayReveal,
                    covering = candidateReveal.takeIf { clipboardPanel == null && !state.handwritingExpanded }).then(
                if (candidatePageExpanded || overlayVisible) Modifier.clearAndSetSemantics {} else Modifier
            // 全屏手写开着工具面板时书写区仍露在面板上方，照旧不动它。
            ).blockCoveredKeyboardTouches((candidatePageExpanded || overlayVisible) && !state.handwritingExpanded)
                // 墨水画在键盘内容之上：先记录本层左上角在根坐标里的位置（手指位置进来时减它），
                // 再在内容画完后盖一层笔迹。还没落笔时不画。
                .onGloballyPositioned { candidateStrokeRoot = it.localToRoot(androidx.compose.ui.geometry.Offset.Zero) }
                .drawWithContent {
                    drawContent()
                    if (candidateStrokeInk.isNotEmpty()) {
                        renderStrokes(emptyList(), candidateStrokeInk,
                            candidateStrokeInkColor, transparentPaper = true, cache = candidateStrokePaths,
                            style = candidateStrokeStyle, params = candidateStrokeParams)
                    }
                }) {
            val isMainKeyboard = underlyingPage is KeyboardPage.Main
            if (isMainKeyboard) {
                val mainType = (underlyingPage as KeyboardPage.Main).type
                when (mainType) {
                    MainType.FULL -> {
                        val suppressCursorMove = remember { mutableStateOf(false) }
                        val cursorMod = keyboardSwipeCursor(callbacks.onCursorMove, inputPreferences, suppressCursorMove)
                        // 笔画输入（整块键盘上的第三种手势）：有候选时在按键区画一笔，按起笔笔形筛掉重码。
                        // 判定核心复用键盘手写那一个（KeyboardHandwritingTracker），只换一套参数；手势见 [keyboardStrokeInput]。
                        val strokeGeometry = remember { KeyboardStrokeGeometry() }
                        val strokeAreas = remember { KeyboardHandwritingAreas() }
                        val strokeDensity = LocalDensity.current
                        val strokeLayoutKind = state.inputProfile.layout.kind
                        val strokeTracker = remember(strokeDensity, strokeLayoutKind) {
                            KeyboardHandwritingTracker(
                                config = KeyboardHandwritingTracker.Config(
                                    // 写笔画不像写字要拖那么远：一横常常只有几毫米，接管距离压到 12dp。
                                    // 接管距离和手势那边「一笔至少多长」必须一致（都是 16dp）：接管得更早的话，
                                    // 12～16dp 这一小段会先被接管、再因为太短被丢掉，这一下既没画成笔画也吞掉了按键。
                                    letterThresholdDp = 16f,
                                    // 长按窗口沿用：按下超过这么久还没接管，算长按或拖拽。
                                    judgeWindowMs = 300L,
                                    // 候选窗口沿用：竖直向下先让给按键的下滑符号，扛过这 200ms 再算笔画。
                                    candidateWindowMs = 200L,
                                ),
                                density = strokeDensity,
                                // 键高每次判定现读：26 键量到的控制行就是一行键的高度，九键没有这一行，按四排均分。
                                // 换布局、缩放、悬浮键盘时跟着实际尺寸走，和手写那边一样不写死 dp。
                                keyHeightPx = {
                                    strokeAreas.controlRow?.takeIf { it.isAttached }?.size?.height?.toFloat()
                                        ?: (strokeGeometry.height / 4f)
                                },
                                writingArea = { _, _ ->
                                    // 每次起笔才读一遍：候选每按一键都变，写成入参会把整块键盘拖进重组。
                                    !candidatePageExpanded && sentenceEdit == null &&
                                        candidateState.value.let {
                                            it.isComposing || it.candidates.isNotEmpty() || it.associationCandidates.isNotEmpty()
                                        }
                                },
                                regionAt = { x, y ->
                                    // 九键没有手写那套区域数据，按比例划；26 键照手写那份（删除键、功能键、控制行都不起笔）。
                                    if (strokeLayoutKind == com.kingzcheung.xime.settings.LayoutKind.T9)
                                        nineKeyStrokeRegionAt(strokeGeometry.width, strokeGeometry.height, x, y)
                                    else keyboardStrokeRegionAt(strokeAreas, strokeGeometry, x, y)
                                },
                            )
                        }
                        // 开关、语言、布局这些变了才重新挂手势；候选、展开页、句内编辑在起笔那一刻现读。
                        val strokeInputEnabled = inputPreferences.strokeInput && !state.isAsciiMode &&
                            state.inputProfile.language == InputLanguage.CHINESE &&
                            (strokeLayoutKind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC ||
                                strokeLayoutKind == com.kingzcheung.xime.settings.LayoutKind.T9) &&
                            candidateStrokeTable != null
                        // 有笔画时删除键先删笔画：两个钩子都在键盘层给，26 键和九键的删除键路径先问它们。
                        // 删到一笔不剩以后同一次按下（含长按连删、横滑连删）不再碰编码，下一次按下才恢复。
                        val strokeDeletePress = remember { StrokeDeletePress() }
                        val strokeBackspace: () -> Boolean = remember {
                            {
                                val chars = candidateStrokeChars.value
                                when {
                                    chars.isNotEmpty() -> {
                                        candidateStrokeChars.value = chars.dropLast(1)
                                        if (chars.length == 1) strokeDeletePress.spent = true
                                        true
                                    }
                                    // 同一次按下里笔画已经删光：吞掉，不落到删编码。
                                    strokeDeletePress.spent -> true
                                    else -> false
                                }
                            }
                        }
                        // 「解锁」放在下一次按下开始时（删除键的 onPress）：这一次按下之后又能删字了。
                        val strokeRelease: () -> Unit = remember { { strokeDeletePress.spent = false } }
                        // 有笔画时横滑删除删的是笔画：按拖动量一次退几笔；没有笔画照旧交给服务层删字。
                        val strokeDeleteDrag: (() -> DeleteDragSession)? = remember(callbacks.startDeleteDrag, inputPreferences.swipeDistanceDelete) {
                            callbacks.startDeleteDrag?.takeIf { inputPreferences.swipeDistanceDelete }?.let { base ->
                                { if (candidateStrokeChars.value.isEmpty()) base() else strokeBackspaceDeleteDrag(strokeBackspace) }
                            }
                        }

                        val fullScreenOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "shift" -> viewModel.toggleShift()
                                "shift_single" -> viewModel.singleTapShift()
                                "shift_caps" -> viewModel.doubleTapShift()
                                // 拼音留在候选栏，点符号时连同字母原样上屏（和九键一致）。
                                "symbol", "mode_change", "mode_change_symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                                "number", "mode_change_number" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
                                // Keep legacy configuration commands compatible; default keys use the direct symbol route.
                                "mode_change_common_symbol" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.COMMON_SYMBOL)
                                }
                                "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                                else -> {
                                    // 连续触摸可能早于下一次重组，提交时读取真实 Shift 状态。
                                    val shift = viewModel.shiftMode.value
                                    val (shiftedKey, shifted) = shiftedKeyPress(key, shift,
                                        com.kingzcheung.xime.service.ExplicitLowercase.isPending(key))
                                    callbacks.onKeyPress(shiftedKey, shifted)
                                    if (shift == com.kingzcheung.xime.viewmodel.ShiftMode.HELD ||
                                        !com.kingzcheung.xime.service.JapaneseTyping.usesKanaCase(state.currentSchemaId, state.isAsciiMode)) {
                                        viewModel.onCharacterTyped()
                                    }
                                }
                            }
                        }
                        val numberOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.returnToTextKeyboard()
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val symbolOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.returnToTextKeyboard()
                                "?123" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.NUMBER)
                                    callbacks.onKeyPress("clear_composition", false)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val commonSymbolOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.returnToTextKeyboard()
                                "number" -> {
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val strokeOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.setKeyboardState(keyboardState.transition(
                                    KeyboardLayoutAction.SwitchToFull, state.isAsciiMode
                                ))
                                "number" -> viewModel.enterPanel(PanelType.NUMBER)
                                "symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                                "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val t9OnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.setKeyboardState(
                                    initialKeyboardLayoutState(state.isAsciiMode, state.currentSchemaId)
                                )
                                "number" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
                                "symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                                "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                                "ime_switch" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    callbacks.onKeyPress(key, false)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val currentOnKeyPress = when (keyboardState) {
                            is KeyboardLayoutState.Chinese,
                            is KeyboardLayoutState.English -> fullScreenOnKeyPress
                            is KeyboardLayoutState.Number -> numberOnKeyPress
                            is KeyboardLayoutState.CommonSymbol -> commonSymbolOnKeyPress
                            is KeyboardLayoutState.Stroke -> strokeOnKeyPress
                            is KeyboardLayoutState.T9Pinyin -> t9OnKeyPress
                            is KeyboardLayoutState.Symbol -> symbolOnKeyPress
                        }
                        CompositionLocalProvider(
                            LocalSuppressCursorMove provides suppressCursorMove,
                            // 符号页收起时主键盘从「返回」那个位置扩开（键缝动效的切换扩散，用户 11-22）。
                            LocalKeyboardCoveredBySymbols provides symbolPageShown,
                            // 有笔画时删除键先删笔画（见 SpaceStroke 里的两个钩子）：26 键、九键的删除键路径都先问它们。
                            LocalStrokeFilterBackspace provides strokeBackspace,
                            LocalStrokeDeleteRelease provides strokeRelease,
                            // 有笔画时横滑删除也删笔画（一次可退几笔）；没有笔画照旧交给服务层。
                            LocalDeleteDrag provides strokeDeleteDrag,
                        ) {
                            KeyboardLayoutScreen(
                                keyboardState = keyboardState,
                                uiState = stableUnderlayState,
                                candidateState = candidateState,
                                handwritingBlocked = handwritingBlocked,
                                viewModel = viewModel,
                                spaceStroke = spaceStrokeController,
                                gestureAreas = strokeAreas,
                                callbacks = if (previewLetterLayout) remember { KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}) }
                                    else callbacks,
                                onKeyPress = { key ->
                                    // 键盘手写攒着候选时，按键先结清候选（与手写页同一套规则），免得候选栏遮住 Rime 候选、
                                    // 或者空格、回车、删除对候选无效。
                                    if (keyboardHandwritingActive && handwritingPending.size > 0 &&
                                        (keyboardState is KeyboardLayoutState.Chinese || keyboardState is KeyboardLayoutState.English)) {
                                        when (key) {
                                            "delete" -> { handwritingPending.deleteLast(); refreshHandwritingCandidates() }
                                            "clear_all", "clear_composition" -> clearHandwriting()
                                            // 有候选时空格只确认，不再多打一个空格；英文照手写页补一个词间空格
                                            "space" -> {
                                                confirmHandwriting()
                                                if (state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH) {
                                                    callbacks.onCommitText?.invoke(" ")
                                                }
                                            }
                                            // 其余键（字母、数字、标点、回车）先确认候选，再照常按键
                                            else -> { confirmHandwriting(); currentOnKeyPress(key) }
                                        }
                                    } else {
                                        currentOnKeyPress(key)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                                    // 笔画在光标手势之前：两者都先看后挡，笔画这一层判定成立就抢下这一批事件。
                                    .keyboardStrokeInput(
                                        enabled = strokeInputEnabled,
                                        tracker = strokeTracker,
                                        geometry = strokeGeometry,
                                        onInkPoint = ::updateCandidateStrokeInk,
                                        onStroke = triggerStroke,
                                    )
                                    .then(cursorMod),
                                t9Controller = t9Controller,
                                // 键盘手写：字母键上写出来的字和手写页一样进这条候选队列（同一个 handwritingPending）。
                                // 拼音组合中不接：已经开始打拼音，手写结果不能盖掉拼音候选。
                                onKeyboardHandwriting = { segments ->
                                    if (!handwritingBlocked.value) {
                                        handwritingPending.append(segments)
                                        refreshHandwritingCandidates()
                                    }
                                },
                                // 边写边识别的预览：每笔抬手先认一遍，结果暂放到候选栏。
                                // 停顿到了走上面的 append，append 会把预览撤掉再追加（不会重复）。
                                onKeyboardHandwritingPreview = { segments ->
                                    if (!handwritingBlocked.value) {
                                        handwritingPending.preview(segments)
                                        refreshHandwritingCandidates()
                                    }
                                },
                            )
                            KeyboardBottomLiftStrip(
                                state = state, viewModel = viewModel, callbacks = callbacks, inputPreferences = inputPreferences,
                                palette = palette, page = page, keyboardState = keyboardState, handwritingPending = handwritingPending,
                                clearHandwriting = { clearHandwriting() }, onHapticFeedback = onHapticFeedback,
                                heightDp = renderedBottomPaddingDp, cursorEnabled = bottomLiftCursorOn, actionsEnabled = bottomLiftActionsOn,
                                onOpenFavorites = { openClipboardOnFavorites() },
                                onButtonBounds = { isLeft, bounds ->
                                    if (isLeft) { if (bottomLiftLeftBounds != bounds) bottomLiftLeftBounds = bounds }
                                    else if (bottomLiftRightBounds != bounds) bottomLiftRightBounds = bounds
                                },
                            )
                        }
                    }

                    MainType.HANDWRITING -> {
                        HandwritingKeyboardLayout(
                            floating = state.isFloatingMode,
                            language = state.inputProfile.language,
                            onUnsupportedExit = { viewModel.showOverlay(OverlayRoute.SchemaList) },
                            unsupportedExitLabel = "选择输入方案",
                            expanded = state.handwritingExpanded,
                            expandedControlsWidthDp = state.handwritingControlsWidthDp,
                            expandedControlsOffsetX = state.handwritingControlsOffsetX,
                            // 底排按键按主体键盘高度算，不用现在这份（含面板额外高度）的可用高度。
                            bodyHeightDp = state.keyboardBodyHeightDp,
                            expandedCandidateBar = { renderCandidateBar(underlyingPage) },
                            panelBackgroundColor = keyboardBgColor,
                            sessionKey = state.inputSessionId,
                            bottomPaddingDp = 0,
                            onKeyPress = { key ->
                                when (key) {
                                    "expand" -> callbacks.onHandwritingExpand?.invoke(true)
                                    "collapse" -> callbacks.onHandwritingExpand?.invoke(false)
                                    "delete" -> {
                                        if (handwritingPending.size > 0) {
                                            handwritingPending.deleteLast()
                                            refreshHandwritingCandidates()
                                        } else callbacks.onKeyPress("delete", false)
                                    }
                                    "clear_all", "clear_composition" -> {
                                        if (handwritingPending.size > 0) clearHandwriting()
                                        else callbacks.onKeyPress(key, false)
                                    }
                                    // 板上没笔迹时的删除键撤回：放回上次清空的文字；还有没选的手写候选时不动，免得插到候选前面。
                                    "undo_clear" -> if (handwritingPending.size == 0) callbacks.onKeyPress("undo_clear", false)
                                    "symbol" -> { clearHandwriting(); viewModel.showOverlay(OverlayRoute.Symbol) }
                                    "number" -> { clearHandwriting(); viewModel.enterPanel(PanelType.NUMBER) }
                                    "ime_switch" -> {
                                        // 与其他键盘同一个语言键：按设置在语言间来回切（以前写死切到英文，切过去就回不来）
                                        clearHandwriting()
                                        callbacks.onKeyPress("ime_switch", false)
                                    }
                                    // 有候选时空格只确认候选，不再多打一个空格；没有候选才打空格。
                                    // 英文的空格本来就是词与词的分隔：确认候选后照样打一个空格（否则整句英文一个空格都没有）
                                    "space" -> if (handwritingPending.size > 0) {
                                        confirmHandwriting()
                                        if (state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH) callbacks.onCommitText?.invoke(" ")
                                    } else callbacks.onCommitText?.invoke(" ")
                                    "enter" -> { confirmHandwriting(); callbacks.onKeyPress("enter", false) }
                                    else -> { confirmHandwriting(); callbacks.onCommitText?.invoke(key) }
                                }
                            },
                            onNewCharacter = { handwritingPending.newInk() },
                            onRecognition = { segments ->
                                if (segments.any { it.replacesPending }) handwritingPending.clear()
                                handwritingPending.append(segments)
                                refreshHandwritingCandidates()
                            },
                            // 边写边识别：每写完一笔候选栏就换成当前笔迹的结果，点它直接上屏并清掉笔迹
                            onPreview = { segments ->
                                handwritingPending.preview(segments)
                                refreshHandwritingCandidates()
                            },
                            onButtonFeedback = { key ->
                                callbacks.onKeyPressDown?.invoke(key)
                            },
                            clearSignal = handwritingClearSignal,
                            keyBackgroundColor = keyBgColor,
                            keyTextColor = keyTextColor,
                            specialKeyBackgroundColor = specialKeyBgColor,
                            specialKeyTextColor = specialKeyTextColor,
                            modifier = Modifier.weight(1f),
                        )
                        KeyboardBottomLiftStrip(
                            state = state, viewModel = viewModel, callbacks = callbacks, inputPreferences = inputPreferences,
                            palette = palette, page = page, keyboardState = keyboardState, handwritingPending = handwritingPending,
                            clearHandwriting = { clearHandwriting() }, onHapticFeedback = onHapticFeedback,
                            heightDp = renderedBottomPaddingDp, cursorEnabled = bottomLiftCursorOn, actionsEnabled = bottomLiftActionsOn,
                            onOpenFavorites = { openClipboardOnFavorites() },
                            onButtonBounds = { isLeft, bounds ->
                                if (isLeft) { if (bottomLiftLeftBounds != bounds) bottomLiftLeftBounds = bounds }
                                else if (bottomLiftRightBounds != bounds) bottomLiftRightBounds = bounds
                            },
                        )
                    }

                    MainType.STROKE -> {
                        // Stroke is handled via keyboardState within FULL for now
                    }

                    MainType.VOICE -> {
                        VoiceKeyboardLayout(
                            keyBackgroundColor = keyBgColor,
                            keyTextColor = keyTextColor,
                            specialKeyBackgroundColor = specialKeyBgColor,
                            keyboardBackgroundColor = keyboardBgColor,
                            modifier = Modifier.weight(1f),
                            isDarkTheme = state.isDarkTheme,
                            themeId = state.themeId,
                            bottomActive = state.voiceBottomActive,
                            leftActive = state.voiceLeftActive,
                            rightActive = state.voiceRightActive,
                            pluginName = state.voicePluginName,
                            recognitionState = state.voiceRecognitionState,
                            recognizedText = state.voiceRecognizedText,
                            amplitude = voiceAmplitudeState.value,
                            spectrum = voiceSpectrumState.value
                        )
                    }
                }
            }

            val isPanelKeyboard = underlyingPage is KeyboardPage.Panel
            if (isPanelKeyboard) {
                val panelType = (underlyingPage as KeyboardPage.Panel).type
                val japaneseNumberPage = !state.isAsciiMode &&
                    state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD
                val numberSpacing = kbKey.spacingFor(numberKeyboardSpacingSection(state.inputProfile, state.isAsciiMode))
                val panelSuppressCursorMove = remember { mutableStateOf(false) }
                val panelCursorMod = keyboardSwipeCursor(callbacks.onCursorMove, inputPreferences, panelSuppressCursorMove)
                CompositionLocalProvider(LocalSuppressCursorMove provides panelSuppressCursorMove,
                    LocalKeyReleaseFeedback provides callbacks.onKeyRelease) {
                when (panelType) {
                    PanelType.NUMBER -> NumberKeyboardLayout(
                        onKeyPress = { key ->
                            when (key) {
                                "abc" -> viewModel.exitPanel()
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        },
                        keyBackgroundColor = keyBgColor,
                        keyTextColor = keyTextColor,
                        specialKeyBackgroundColor = specialKeyBgColor,
                        bubbleBackgroundColor = themeSpecialKeyColor,
                        keyboardBackgroundColor = keyboardBgColor,
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        keySpacingX = numberSpacing.first?.dp,
                        keySpacingY = numberSpacing.second?.dp,
                        isJapaneseKana = japaneseNumberPage,
                        enterKeyText = state.enterKeyText,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        specialKeyTextColor = specialKeyTextColor,
                        modifier = Modifier.weight(1f).fillMaxWidth().then(panelCursorMod)
                    )

                    PanelType.COMMON_SYMBOL -> CommonSymbolKeyboardLayout(
                        onKeyPress = { key ->
                            when (key) {
                                "abc" -> {
                                    viewModel.exitPanel()
                                }
                                "number" -> {
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        },
                        isAsciiMode = state.isAsciiMode,
                        enterKeyText = state.enterKeyText,
                        initialAsciiMode = viewModel.asciiStateMachine.targetFor(
                            AsciiKeyboardContext.SYMBOL_PANEL, state.isAsciiMode
                        ) ?: state.isAsciiMode,
                        keyBackgroundColor = keyBgColor,
                        keyTextColor = keyTextColor,
                        specialKeyBackgroundColor = specialKeyBgColor,
                        bubbleBackgroundColor = themeSpecialKeyColor,
                        keyboardBackgroundColor = keyboardBgColor,
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        keySpacingX = kbKey.spacingFor("symbol").first?.dp,
                        keySpacingY = kbKey.spacingFor("symbol").second?.dp,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        specialKeyTextColor = specialKeyTextColor,
                        modifier = Modifier.weight(1f).fillMaxWidth().then(panelCursorMod)
                    )

                }
                }
                KeyboardBottomLiftStrip(
                    state = state, viewModel = viewModel, callbacks = callbacks, inputPreferences = inputPreferences,
                    palette = palette, page = page, keyboardState = keyboardState, handwritingPending = handwritingPending,
                    clearHandwriting = { clearHandwriting() }, onHapticFeedback = onHapticFeedback,
                    heightDp = renderedBottomPaddingDp, cursorEnabled = bottomLiftCursorOn, actionsEnabled = bottomLiftActionsOn,
                    onOpenFavorites = { openClipboardOnFavorites() },
                    onButtonBounds = { isLeft, bounds ->
                        if (isLeft) { if (bottomLiftLeftBounds != bounds) bottomLiftLeftBounds = bounds }
                        else if (bottomLiftRightBounds != bounds) bottomLiftRightBounds = bounds
                    },
                )
            }
            } // Full candidate panel reveals over the complete keyboard body.
            KeyboardPanelReveal(
                candidatePageExpanded,
                Modifier.matchParentSize()
                    .excludeRevealedKeyboardPanels(panelsSeeKeyboardBackground, overlayReveal)
                    .then(if (overlayVisible) Modifier.clearAndSetSemantics {} else Modifier),
                revealState = candidateReveal,
            ) {
                CompositionLocalProvider(LocalKeyCornerRadius provides kbKey.cornerRadius.dp,
                    LocalCandidateBarScale provides candidateBarScaleState.floatValue) {
                    // The closing curtain retains its content. A quick reopen must start a new list.
                    key(candidatePageOpening, state.inputSessionId) {
                        renderExpandedCandidates()
                    }
                }
            }
            // Expanded handwriting has its own bottom candidate bar. Tool navigation floats
            // above its canvas, so opening and closing a tool leave its geometry unchanged.
            // 只画当前真的在覆盖页上的那一栏：面板收起后这里若还留着，画布中间会空悬一条点不动的工具栏（12-04）。
            // 用当前页判断，不用「保留的覆盖页」，后者在收起后按设计仍然存在。
            if (state.handwritingExpanded && !candidatePageExpanded && overlayVisible && page is KeyboardPage.Overlay) {
                retainedOverlay?.let { toolbarPage ->
                    // 面板的工具栏放在平时键盘的顶边（面板回到平时大小，上面留着全屏手写区）。
                    val toolbarSlot = handwritingOverlaySlot
                    Box((if (toolbarSlot == null) Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        else Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = (toolbarSlot.heightDp - candidateBarHeightDp(candidateBarScaleState.floatValue * candidateZoom)).coerceAtLeast(0f).dp)
                            .absoluteOffset(x = toolbarSlot.offsetXDp.dp).width(toolbarSlot.widthDp.dp))
                        .keyboardPanelBackground(keyboardBgColor)
                        .then(if (!overlayVisibility.targetState) Modifier.clearAndSetSemantics {} else Modifier)) {
                        KeyboardCandidateBar(
                            toolbarPage,
                            candidateBarSources,
                            candidateStrokeTable,
                            state,
                            viewModel,
                            callbacks,
                            page,
                            inputPreferences,
                            inlineEditor,
                            inlineSuggestions,
                            hardwareCandidateHighlight,
                            hardwareKeyboardConnected,
                            isHandwritingPage,
                            showHandwritingCandidates,
                            handwritingComments,
                            handwritingContext,
                            quickContext,
                            toolbarQuickActions,
                            toolbarFeedback,
                            startInlineEditing,
                            keyBgColor,
                            accentColor,
                            candidateTextColor,
                            candidateSelectedTextColor,
                            dividerColor,
                            drawPreeditEditor,
                            drawFloatingPreeditEditor,
                            { owner -> sentenceReplacement(owner) },
                            { commit -> applySentenceEdit(commit) },
                            { candidate -> selectSentenceCandidate(candidate) },
                            { owner -> refreshSentenceWords(owner) },
                            { start, end, revision -> updateSentenceDrag(start, end, revision) },
                            { endSentenceDrag() },
                            { closeSentenceEdit() },
                            { closePreeditEditor() },
                            { initialLetters -> openPreeditEditor(initialLetters) },
                            { index -> selectHandwriting(index) },
                            { clearHandwriting() },
                        )
                        if (!overlayVisibility.targetState) {
                            Box(Modifier.matchParentSize().clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) {})
                        }
                    }
                }
            }
            // 按住空格说话时键区右上角浮出的锁按钮（SpaceVoiceLock）：最上面一层，不接触摸、不占布局。
            SpaceVoiceLockLayer(spaceVoiceLock, accentColor, keyBgColor, Modifier.matchParentSize().zIndex(30f))
            }

            val configuration = LocalConfiguration.current
            val isLandscapeBottom = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }

        // 长按提示气泡：留白快捷按钮与工具栏剪贴板图标共用这一层，画在面板之上、锚在按钮上方（位置回调给的是 root 坐标）。
        BottomLiftHintPills(
            hints = listOfNotNull(
                bottomLiftLeftHint?.let { BottomLiftHint(it, bottomLiftLeftBounds, "hint-bottom-lift-left-long-press") },
                bottomLiftRightHint?.let { BottomLiftHint(it, bottomLiftRightBounds, "hint-bottom-lift-right-long-press") },
                toolbarClipboardHint?.let { BottomLiftHint(it, toolbarClipboardBounds, "hint-toolbar-clipboard-long-press") },
            ),
            hostBoundsInRoot = bottomLiftHintHostBounds,
            textColor = keyTextColor,
        )

        state.voiceNotice?.let { notice ->
            Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
                Text(notice, color = keyTextColor, fontSize = 13.sp, maxLines = 2,
                    modifier = Modifier.padding(8.dp).background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("voice-notice"))
            }
        }

        // 点了还在部署的方案：只在键盘上方一行转圈说在准备，不盖住键盘；好了自动换上（用户 11-23）。
        state.schemePreparing?.let { name ->
            Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(8.dp).background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("scheme-preparing")) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), color = keyTextColor, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在准备「$name」，好了自动换上", color = keyTextColor, fontSize = 13.sp, maxLines = 1)
                }
            }
        }

        state.rejectedCommitText?.let { rejected ->
            Box(Modifier.matchParentSize().then(Modifier.zIndex(20f))) {
                RejectedCommitOverlay(rejected, keyboardBgColor, keyTextColor,
                    callbacks.onRetryRejectedCommit, callbacks.onCancelRejectedCommit)
            }
        }

        KeyboardDeployOverlay(state, keyboardBgColor, keyTextColor, callbacks.onSwitchKeyboard, callbacks.onHideKeyboard)

        // 长按候选忘掉学习记录：键盘视图内确认覆盖层（同窗口不夺焦点，
        // 避免焦点型弹窗导致 IME 被系统收起）；确认后按来源分发——
        // 候选栏走当前页索引，展开页走全局索引。
        deletePending?.let { pending ->
            ForgetLearningConfirm(pending.word, pending.message, Modifier.matchParentSize(),
                onCancel = { onHapticFeedback?.invoke(); deletePending = null },
                onConfirm = { onHapticFeedback?.invoke(); deletePending = null; pending.onConfirm() },
                pinned = pending.pin?.pinned,
                onPin = { onHapticFeedback?.invoke(); deletePending = null; pending.pin?.apply?.invoke() },
                pinnedPlace = pending.pin?.pinnedPlace ?: 0,
                placeHere = pending.pin?.placeHere ?: 0,
                onPinHere = { onHapticFeedback?.invoke(); deletePending = null; pending.pin?.applyHere?.invoke() },
                parts = pending.parts?.words,
                onPart = { part ->
                    onHapticFeedback?.invoke(); deletePending = null
                    pending.parts?.reselect?.invoke(part)
                    // 重选这个词：收起展开页，候选栏就是这个词的其它写法。
                    viewModel.setCandidatePageExpanded(false)
                })
        }

        // A route change replaces only the panel content, never restarts the reveal host.
            val overlayBarHeight = (candidateBarHeightDp(candidateBarScaleState.floatValue * candidateZoom) +
                state.preeditStripDp).dp
            KeyboardPanelReveal(
                visible = page is KeyboardPage.Overlay,
                modifier = (handwritingOverlaySlot?.let { slot ->
                    Modifier.align(Alignment.BottomCenter).absoluteOffset(x = slot.offsetXDp.dp).width(slot.widthDp.dp)
                        .height((slot.heightDp - candidateBarHeightDp(candidateBarScaleState.floatValue * candidateZoom)).coerceAtLeast(0f).dp)
                } ?: Modifier.fillMaxSize().belowCandidateBar(aboveCandidateBarPx, overlayBarHeight))
                    .testTag("keyboard-overlay"),
                visibility = overlayVisibility,
                revealState = overlayReveal,
            ) {
            // 面板里换页（菜单进剪贴板、表情和符号互换等）新页快速淡入；符号页打开没有揭幕，打开本身也淡入。
            Box(Modifier.fillMaxSize().then(if (state.themeId == com.kingzcheung.xime.ui.theme.TransparentGlassTheme.ID &&
                retainedOverlay?.route is OverlayRoute.Symbol) Modifier else Modifier.cySwapFadeIn(retainedOverlay?.route?.let { it::class },
                fadeOnFirst = symbolPageSwap))) {
            when (val p = retainedOverlay) {
                is KeyboardPage.Overlay -> when (p.route) {
                    is OverlayRoute.Menu -> MenuBar(
                        state = MenuBarState(
                            isVisible = true,
                            isDarkTheme = state.isDarkTheme,
                            darkMode = state.darkMode,
                            backgroundColor = keyboardBgColor,
                            keyBgColor = keyBgColor,
                            keyTextColor = keyTextColor,
                            isFloatingMode = state.isFloatingMode,
                            schemaSwitches = state.schemaSwitches,
                            isAsciiMode = state.isAsciiMode,
                        ),
                        actions = menuQuickActions,
                        hiddenActions = unusedQuickActions,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                    )
                    is OverlayRoute.Ocr -> com.kingzcheung.xime.ocr.OcrCameraPanel(
                        active = (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Ocr,
                        background = keyboardBgColor, textColor = keyTextColor, accent = accentColor,
                        onClose = { viewModel.closeOverlay(); com.kingzcheung.xime.ocr.DocumentOcrActivity.finishHost() },
                        onConfirmed = { callbacks.onReviewOcrText?.invoke(it) },
                        modifier = Modifier.fillMaxSize().padding(bottom = renderedBottomPaddingDp.dp),
                    )
                    is OverlayRoute.SchemaList -> SchemaListView(
                        availableSchemas = state.schemas,
                        schemas = com.kingzcheung.xime.settings.InputModes.inCurrentLanguage(state.schemas,
                            com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode)),
                        currentSchemaId = com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode),
                        backgroundColor = keyboardBgColor,
                        accentColor = accentColor,
                        keyTextColor = keyTextColor,
                        keyBgColor = keyBgColor,
                        onSelectSchema = { schemaId ->
                            callbacks.onSwitchSchema?.invoke(schemaId)
                            viewModel.closeOverlay()
                        },
                        onSelectLayout = { schemaId ->
                            (callbacks.onSwitchSchemaForLayout ?: callbacks.onSwitchSchema)?.invoke(schemaId)
                            viewModel.closeOverlay()
                        },
                        listInstalled = true,
                        onClose = { viewModel.closeOverlay() },
                        modifier = panelMaterial.fillMaxSize().padding(bottom = renderedBottomPaddingDp.dp)
                    )
                    is OverlayRoute.Clipboard -> ClipboardView(
                        clipboardItems = state.clipboardItems,
                        quickSendItems = state.quickSendItems,
                        selectedTab = p.route.tab,
                        backgroundColor = keyboardBgColor,
                        keyTextColor = keyTextColor,
                        keyBgColor = keyBgColor,
                        viewModel = viewModel,
                        onSelectItem = { text ->
                            callbacks.onClipboardRecordCommitted?.invoke()
                            callbacks.onClipboardSelect?.invoke(text)
                            // The board's "close after paste" switch (also in settings); off keeps it open.
                            if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(keyboardContext)) viewModel.leaveClipboard()
                        },
                        onSplitWords = { text, _ -> viewModel.pushOverlay(OverlayRoute.SplitWords(text)) },
                        onBack = { viewModel.leaveClipboard() },
                        onClipboardTabChange = { viewModel.pushOverlay(OverlayRoute.Clipboard(it)) },
                        bottomPaddingDp = renderedBottomPaddingDp,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                        onQuickSendAddClick = {
                            viewModel.closeOverlay()
                            callbacks.onShowQuickSendForm?.invoke()
                        },
                        onQuickSendEditItem = { id, text, code ->
                            viewModel.closeOverlay()
                            callbacks.onQuickSendEditItem?.invoke(id, text, code)
                        },
                        onPullRemote = callbacks.onClipboardPullRemote,
                        pullRemoteAvailable = state.clipboardSyncEnabled,
                        onImageSelect = { image ->
                            callbacks.onClipboardRecordCommitted?.invoke()
                            callbacks.onClipboardImageSelect?.invoke(image)
                        },
                        onImageShare = callbacks.onClipboardImageShare,
                        onSystemImagePaste = callbacks.onClipboardImageSystemPaste,
                        imagesExpanded = state.clipboardImagesExpanded,
                        onExpandImages = callbacks.onExpandClipboardImages,
                        onCollapseImages = callbacks.onCollapseClipboardImages,
                        onRecognizeDocument = { viewModel.showOverlay(OverlayRoute.Ocr) },
                        onOpenSearch = callbacks.onClipboardSearchOpen,
                        onTranslateText = callbacks.onClipboardTranslate?.takeIf { callbacks.clipboardTranslateAvailable() },
                    )
                    is OverlayRoute.ToolbarCustomize -> ToolbarCustomizeView(
                        toolbarButtons = state.toolbarButtons,
                        menuButtons = state.menuButtons,
                        // 排列页只列当前键盘工具栏／菜单里真会出现的入口，与菜单一致。
                        isShown = { quickAction(it) != null },
                        pluginButtons = state.toolbarPluginButtons,
                        keyTextColor = keyTextColor,
                        backgroundColor = keyboardBgColor,
                        accentColor = accentColor,
                        keyBgColor = keyBgColor,
                        onUpdateQuickActions = callbacks.onUpdateQuickActions,
                        onDismiss = { viewModel.closeOverlay() },
                        bottomPaddingDp = renderedBottomPaddingDp,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight().then(if (onPreviewArrangePositioned == null)
                            Modifier else Modifier.onGloballyPositioned {
                                val r = it.boundsInWindow()
                                onPreviewArrangePositioned(android.graphics.Rect(r.left.toInt(), r.top.toInt(),
                                    kotlin.math.ceil(r.right).toInt(), kotlin.math.ceil(r.bottom).toInt()))
                            })
                    )
                    is OverlayRoute.Edit -> {
                        val editAction: (String) -> Unit = { action ->
                            if (action != "select_reset") callbacks.onKeyPressDown?.invoke(action)
                            when (action) {
                                "delete" -> callbacks.onKeyPress("delete", false)
                                "enter" -> callbacks.onKeyPress("enter", false)
                                else -> callbacks.onToolbarEditingAction?.invoke(action)
                            }
                        }
                        EditKeyboardLayout(
                            onAction = editAction,
                            showBackKey = false,
                            onBack = { toolbarFeedback(); viewModel.closeOverlay() },
                            backgroundColor = keyboardBgColor,
                            textColor = keyTextColor,
                            accentColor = accentColor,
                            keyBgColor = keyBgColor,
                            bottomPaddingDp = renderedBottomPaddingDp,
                            keyCornerRadius = kbKey.cornerRadius.dp,
                            shadowEnabled = kbShadow.enabled,
                            shadowElevation = kbShadow.elevation.dp,
                            shadowShapeRadius = kbShadow.shapeRadius.dp,
                            modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                            enterKeyText = state.enterKeyText,
                        )
                    }
                    is OverlayRoute.Emoji -> EmojiKeyboardLayout(
                        pickedKaomoji = pickedKaomoji,
                        // 右下角浮键的删除键跟主键盘删除键共用一套：点按、连删、滑删、上下滑清空/撤回都走按键路由。
                        onDeleteKey = { key -> callbacks.onKeyPress(key, false) },
                        onKeyPressDown = callbacks.onKeyPressDown,
                        onKeyRelease = callbacks.onKeyRelease,
                        onEmojiSelect = { emoji ->
                            when (emoji) {
                                // 表情面板右下角的回车键：走主键盘回车同一个按键入口、同一套判定，
                                // 按输入框动作决定发送、换行还是搜索，也会受「回车发送」设置影响。
                                "enter" -> callbacks.onKeyPress("enter", false)
                                else -> {
                                    // 点表情、颜文字同点符号格子：出字时给按键音和振动，走主键盘同一套反馈
                                    // （开关、强度、厂商曲线一致）；以前这里只震不响（11-29「有的没有音效、有的没有震动」）。
                                    val effect = callbacks.onKeyFeedbackEffect
                                    if (effect != null) effect(emoji) else onHapticFeedback?.invoke()
                                    // 顔文字和表情插件的成品文本须保留原字符，不受标点全半角影响。
                                    (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(emoji)
                                }
                            }
                        },
                        onImageEmojiSelect = callbacks.onCommitImage,
                        onBack = { viewModel.closeOverlay() },
                        backgroundColor = keyboardBgColor,
                        textColor = keyTextColor,
                        accentColor = accentColor,
                        bottomPaddingDp = renderedBottomPaddingDp,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                        onHapticFeedback = onHapticFeedback,
                        // 回车键的键面文字跟主键盘回车取自同一处：输入框动作决定它是发送、搜索还是换行。
                        enterKeyText = state.enterKeyText,
                        // 和主键盘回车一样：键面写着「发送」时长按换行（#169），其余时候长按不算点一下。
                        onEnterLongPress = enterLongPressNewline(state.enterKeyText) {
                            callbacks.onGestureAction?.invoke(GestureAction.COMMAND, CtrlShortcuts.SHIFT_ENTER_COMMAND)
                        },
                        // 面板停在哪儿（页签、分类、滚动位置）存在面板外面：进搜索时面板要离开界面，回来照它复原。
                        memory = viewModel.expressionPanel,
                        // 放大镜：进搜索区（搜索区画在键盘主体上方，面板这时收起来）。
                        onSearchToggle = { viewModel.toggleEmojiSearch() },
                    )
                    // 底栏「中文」「123」是 KeyButton，松手震动靠 LocalKeyReleaseFeedback（11-23 平板实测只震一下）；
                    // 符号格是点按（松手才出字、才震），不走这里，不会震两次。
                    is OverlayRoute.Symbol -> CompositionLocalProvider(LocalKeyReleaseFeedback provides callbacks.onKeyRelease) { SymbolKeyboardLayout(
                        onKeyPressDown = callbacks.onKeyPressDown,
                        onKeyRelease = callbacks.onKeyRelease,
                        isFloatingMode = state.isFloatingMode,
                        onSelectExact = { symbol ->
                            (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(symbol)
                        },
                        onSelect = { symbol ->
                            // 删除键的清空、撤回同其他键盘（11-05「部分页面的删除键功能缺失」）。
                            // 按键音和振动已在删除键按下时给（onKeyPressDown），这里不再补一次振动。
                            if (symbol == "delete" || symbol == "clear_all" || symbol == "undo_clear") {
                                callbacks.onKeyPress(symbol, false)
                            } else {
                                callbacks.onCommitText?.invoke(symbol)
                            }
                        },
                        onBack = { viewModel.returnToTextKeyboard() },
                        onNumber = {
                            callbacks.onCommitTypedBeforeModeChange?.invoke()
                            viewModel.enterPanel(PanelType.NUMBER)
                        },
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        specialKeyBackgroundColor = specialKeyBgColor,
                        specialKeyTextColor = specialKeyTextColor,
                        backgroundColor = keyboardBgColor,
                        textColor = keyTextColor,
                        accentColor = accentColor,
                        keyBgColor = keyBgColor,
                        bottomPaddingDp = renderedBottomPaddingDp,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                        onHapticFeedback = onHapticFeedback,
                    ) }
                    is OverlayRoute.SplitWords -> SplitWordsView(
                        text = p.route.text,
                        backgroundColor = keyboardBgColor,
                        viewModel = viewModel,
                        onBack = { viewModel.popOverlay() },
                        onNavigateToQuickSend = { viewModel.pushOverlay(OverlayRoute.Clipboard(1)) },
                        // 分词面板的字来自剪贴板：按粘贴上屏，不算打出来的字（11-27 打字统计一天 1.5 万字）。
                        onConfirmText = { text ->
                            callbacks.onClipboardPartSelect?.invoke(text, p.route.text) ?: callbacks.onCommitText?.invoke(text)
                        },
                        bottomPaddingDp = renderedBottomPaddingDp,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight()
                    )
                    is OverlayRoute.ToolPanel -> InfoPanel(
                        title = state.toolPanelTitle,
                        nodes = state.toolPanelUiNodes ?: emptyList(),
                        items = state.toolPanelItems,
                        isLoading = state.toolPanelLoading,
                        backgroundColor = keyboardBgColor,
                        textColor = keyTextColor,
                        accentColor = accentColor,
                        itemBgColor = keyBgColor,
                        bottomPaddingDp = renderedBottomPaddingDp,
                        onClose = { callbacks.onToolPanelClose?.invoke() },
                        onAction = { actionId -> callbacks.onToolPanelAction?.invoke(actionId) },
                        onItemClick = { item -> callbacks.onToolPanelItemClick?.invoke(item) },
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight()
                    )
                }
                else -> {}
            }
            }
        }
        InlineQuickActionOverlay(inlineEditor, toolbarQuickActions + menuQuickActions, showInlineSaveHint,
            keyBgColor, keyTextColor, accentColor)
        // 画在面板之后：从菜单或打开着的面板上点「无痕」时，确认卡也在最上面。
        if (incognitoConfirm) {
            KeyboardConfirmCard(
                title = "开启无痕模式？",
                message = "开启后打字不学新词、不调选词顺序，新复制的内容不会记进剪贴板；已有的剪贴板记录照常能用。再点一次「无痕」就关闭。",
                confirmLabel = "开启",
                destructive = false,
                tag = "incognito-confirm",
                modifier = Modifier.matchParentSize(),
                onCancel = { onHapticFeedback?.invoke(); incognitoConfirm = false },
                onConfirm = {
                    onHapticFeedback?.invoke()
                    incognitoConfirm = false
                    SettingsPreferences.setIncognito(quickContext, true)
                })
        }
    }
    } // FloatingKeyboardContainer: resize overlay must stay outside the floating card.
    resizeOverlay?.let { controls ->
        val splitActive = inputPreferences.splitKeyboardEnabled &&
            supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode)
        val splitLandscape = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
        val splitContext = LocalContext.current
        val splitPitchDp = rememberCalibratedKeyPitchDp()
        val splitGapSetting = splitGapPreview.value
            ?: if (splitLandscape) inputPreferences.splitGapLandscape else inputPreferences.splitGapPortrait
        // 只订阅预览矩形的宽度：纯移动时位置变、宽度不变，不让整个 KeyboardView 重算。
        val resizePreviewWidthPx by remember(sessionKey) { derivedStateOf { resizePreviewRect.value.width } }
        val splitGapFraction = SplitKeyboardGeometry.resolvedGap(splitGapSetting,
            resizePreviewWidthPx / resizeControlDensity.density,
            SplitKeyboardGeometry.gutterDp(state.isFloatingMode), splitPitchDp)
        KeyboardResizeControlsHost(
            previewRect = resizePreviewRect,
            initialRect = initialPreviewRect,
            previewPaddingDp = previewPaddingDp,
            fixedHeightRange = fixedRange,
            fixedBottomInsetDp = fixedBottomInsetDp,
            bounds = if (state.isFloatingMode) floatingViewportBounds(hostWidthPx, hostHeightPx, minBottomPx)
                else ResizeRect(0f, 0f, hostWidthPx,
                    (hostHeightPx - fixedBottomInsetDp * resizeControlDensity.density).coerceAtLeast(1f)),
            initialBottomPaddingDp = initialPadding,
            bottomKeyClearance = floatingBottomClearance,
            density = resizeControlDensity,
            aspectLimits = KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind, splitActive, splitGapFraction),
            squareSnap = KeyboardSquareSnap.forLayout(state.inputProfile.layout.kind, splitActive, splitGapFraction,
                inputPreferences.wideKeys, numberRow = inputPreferences.numberRow,
                numberRowFullHeight = inputPreferences.numberRowFullHeight)
                ?.copy(candidateZoom = candidateTextZoom(rememberCandidateTextSize())),
            splitGapFraction = splitGapSetting,
            splitPitchDp = splitPitchDp,
            onSplitGapChange = { splitGapPreview.value = it },
            onSplitGapCommit = {
                splitGapPreview.value?.let { SettingsPreferences.setSplitGapFraction(splitContext, splitLandscape, it) }
            },
            rotation = if (state.isFloatingMode) resizeRotation else null,
            nonSplitRect = nonSplitPreviewRect,
            controls = controls,
        )
    }
}
}
}

@Composable
private fun KeyboardResizeControlsHost(
    previewRect: androidx.compose.runtime.MutableState<ResizeRect>,
    initialRect: ResizeRect,
    previewPaddingDp: androidx.compose.runtime.MutableIntState,
    fixedHeightRange: IntRange,
    fixedBottomInsetDp: Int,
    bounds: ResizeRect,
    initialBottomPaddingDp: Int,
    bottomKeyClearance: State<Float>,
    density: androidx.compose.ui.unit.Density,
    aspectLimits: KeyboardAspectLimits,
    squareSnap: KeyboardSquareSnap?,
    splitGapFraction: Float?,
    splitPitchDp: Float?,
    onSplitGapChange: (Float) -> Unit,
    onSplitGapCommit: () -> Unit,
    rotation: androidx.compose.runtime.MutableFloatState?,
    nonSplitRect: ResizeRect?,
    controls: @Composable () -> Unit,
) {
    // The controls and measured keyboard share one live rectangle.
    val session = KeyboardResizePreviewState(
        rect = previewRect.value,
        initialRect = initialRect,
        onRectChange = { previewRect.value = it },
        bounds = bounds,
        fixedHeightRange = fixedHeightRange,
        fixedBottomInsetDp = fixedBottomInsetDp,
        bottomPaddingDp = previewPaddingDp.intValue,
        floatingBottomClearanceDp = bottomKeyClearance.value,
        initialBottomPaddingDp = initialBottomPaddingDp,
        onBottomPaddingChange = { previewPaddingDp.intValue = it },
        aspectLimits = aspectLimits,
        squareSnap = squareSnap,
        splitGapFraction = splitGapFraction,
        splitPitchDp = splitPitchDp,
        onSplitGapChange = onSplitGapChange,
        onSplitGapCommit = onSplitGapCommit,
        rotation = rotation,
        nonSplitRect = nonSplitRect,
    )
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalKeyboardResizePreviewState provides session,
    ) {
        Box(Modifier.fillMaxSize()) { controls() }
    }
}

/**
 * 长按候选的卡片：忘掉学习记录；引擎候选还能固定（[pinned] 非空：false 显示「固定」，true 显示「取消固定」）。
 * 没固定、现在排第 2 位以后（[placeHere] ≥ 2）时多一个「固定在第 N 位」：锁在现在的位置，别的词照常学习；
 * 这时原来的「固定」写成「固定第一」。已固定时 [pinnedPlace] 说明固定在哪（0 排第一）。
 */
@Composable
internal fun ForgetLearningConfirm(word: String, message: String?, modifier: Modifier,
    onCancel: () -> Unit, onConfirm: () -> Unit, pinned: Boolean? = null, onPin: () -> Unit = {},
    parts: List<String>? = null, onPart: (Int) -> Unit = {},
    pinnedPlace: Int = 0, placeHere: Int = 0, onPinHere: () -> Unit = {}) {
    if (pinned == null) {
        KeyboardConfirmCard(
            title = "忘掉学习",
            message = message ?: "忘掉「$word」的学习记录？词库里本来有的词会回到原来的位置，自己打出来的新词会消失。",
            confirmLabel = "忘掉",
            destructive = true,
            tag = "forget-learning-confirm",
            modifier = modifier, onCancel = onCancel, onConfirm = onConfirm,
            parts = parts, onPart = onPart)
        return
    }
    // 用户 11-16：说明太长、按钮名不合适。改成图标加短名「固定首位」「固定当前位置(N)」「取消固定」「忘记」，
    // 一行排开都看得见；说明只在已固定时留一行「已固定在第 N 位」。
    val here = !pinned && placeHere >= 2
    val actions = buildList {
        if (pinned) add(PinCardAction("取消固定", "forget-learning-confirm-extra", PinCardIcon.Unpin, onClick = onPin))
        else {
            add(PinCardAction("固定首位", "forget-learning-confirm-extra", PinCardIcon.Pin, onClick = onPin))
            if (here) add(PinCardAction("固定当前位置($placeHere)", "forget-learning-confirm-extra2",
                PinCardIcon.PinAt(placeHere), onClick = onPinHere))
        }
        add(PinCardAction("忘记", "forget-learning-confirm-forget", PinCardIcon.Forget, destructive = true, onClick = onConfirm))
    }
    CandidatePinCard(word, message ?: if (pinned && pinnedPlace >= 1) "已固定在第 $pinnedPlace 位" else null,
        actions, modifier, onCancel, parts, onPart)
}

private sealed interface PinCardIcon {
    data object Pin : PinCardIcon
    data class PinAt(val place: Int) : PinCardIcon
    data object Unpin : PinCardIcon
    data object Forget : PinCardIcon
}

private class PinCardAction(val label: String, val tag: String, val icon: PinCardIcon,
    val destructive: Boolean = false, val onClick: () -> Unit)

/** 长按引擎候选的卡片：标题、最多一行说明、一行等宽的图标按钮；右上角 × 和点卡片外面都是取消。 */
@Composable
private fun CandidatePinCard(word: String, note: String?, actions: List<PinCardAction>, modifier: Modifier,
    onCancel: () -> Unit, parts: List<String>?, onPart: (Int) -> Unit) {
    val cardColors = keyboardCardColors()
    val tag = "forget-learning-confirm"
    Box(
        modifier = modifier
            .background(cardColors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCancel)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 360.dp),
            colors = CardDefaults.cardColors(containerColor = cardColors.card)
        ) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("「$word」", style = MaterialTheme.typography.titleMedium, color = cardColors.text,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    androidx.compose.material3.IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Close, contentDescription = "取消", tint = cardColors.text.copy(alpha = .7f))
                    }
                }
                Column(Modifier.padding(end = 8.dp).weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (!parts.isNullOrEmpty()) {
                        Text("点一个词重选", style = MaterialTheme.typography.bodySmall, color = cardColors.text.copy(alpha = .7f))
                        Spacer(Modifier.height(6.dp))
                        SentencePartChips(parts, cardColors.text, tag, onPart)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (note != null) {
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = cardColors.text.copy(alpha = .7f),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    actions.forEach { action ->
                        val tint = if (action.destructive) MaterialTheme.colorScheme.error else cardColors.text
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardColors.text.copy(alpha = .08f))
                                .clickable(onClick = action.onClick)
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                                .testTag(action.tag),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            PinCardIconView(action.icon, tint)
                            Spacer(Modifier.height(4.dp))
                            Text(action.label, style = MaterialTheme.typography.labelMedium, color = tint,
                                textAlign = TextAlign.Center, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinCardIconView(icon: PinCardIcon, tint: Color) {
    val size = Modifier.size(22.dp)
    when (icon) {
        PinCardIcon.Pin -> Icon(Icons.Default.PushPin, null, size, tint)
        PinCardIcon.Forget -> Icon(Icons.Default.DeleteOutline, null, size, tint)
        // 取消固定：图钉上画一道斜杠。
        PinCardIcon.Unpin -> Icon(Icons.Outlined.PushPin, null, size.drawWithContent {
            drawContent()
            drawLine(tint, androidx.compose.ui.geometry.Offset(2.dp.toPx(), 2.dp.toPx()),
                androidx.compose.ui.geometry.Offset(this.size.width - 2.dp.toPx(), this.size.height - 2.dp.toPx()),
                strokeWidth = 2.dp.toPx())
        }, tint)
        // 固定到当前位置：图钉右下角带位置数字。
        is PinCardIcon.PinAt -> Box(size) {
            Icon(Icons.Default.PushPin, null, Modifier.size(18.dp).align(Alignment.TopStart), tint)
            Text("${icon.place}", color = tint, fontSize = 10.sp, lineHeight = 10.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

/**
 * 键盘内的确认卡（忘掉学习、开启无痕）。和剪贴板删除确认同一套卡片颜色：按键色卡片、主题字色，
 * 不用 Material 底（深色 iOS 上曾是白卡）。点卡片外面等于取消。
 */
@Composable
internal fun KeyboardConfirmCard(title: String, message: String, confirmLabel: String, destructive: Boolean,
    tag: String, modifier: Modifier, onCancel: () -> Unit, onConfirm: () -> Unit,
    extraLabel: String? = null, onExtra: () -> Unit = {},
    /** 第二个附加按钮（长按候选的「固定在第 N 位」）；按钮多了一行放不下就换行。 */
    extra2Label: String? = null, onExtra2: () -> Unit = {},
    /** 长按首选整句时拆出的词；点一个只重选它。 */
    parts: List<String>? = null, onPart: (Int) -> Unit = {}) {
    val cardColors = keyboardCardColors()
    Box(
        modifier = modifier
            .background(cardColors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 300.dp),
            colors = CardDefaults.cardColors(containerColor = cardColors.card)
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = cardColors.text
                )
                // 说明和整句拆词放进能上下滑的一段，按钮固定在卡片底下：键盘矮、按钮多（加了「固定」「固定在第 N 位」）
                // 时说明再长也只是这段变短可滑，「忘掉」不会被挤出卡片（#391）。
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (!parts.isNullOrEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "点一个词重选",
                        style = MaterialTheme.typography.bodySmall,
                        color = cardColors.text.copy(alpha = .7f)
                    )
                    Spacer(Modifier.height(6.dp))
                    SentencePartChips(parts, cardColors.text, tag, onPart)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cardColors.text.copy(alpha = .7f)
                )
                }
                Spacer(Modifier.height(12.dp))
                ConfirmCardButtons {
                    TextButton(onClick = onCancel) {
                        Text("取消", color = cardColors.text.copy(alpha = .7f))
                    }
                    if (extraLabel != null) {
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = onExtra, modifier = Modifier.testTag("$tag-extra")) {
                            Text(extraLabel, color = cardColors.text)
                        }
                    }
                    if (extra2Label != null) {
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = onExtra2, modifier = Modifier.testTag("$tag-extra2")) {
                            Text(extra2Label, color = cardColors.text)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = onConfirm) {
                        Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else cardColors.text)
                    }
                }
            }
        }
    }
}

/** 长按删除待确认项：词文本 + 用户确认后执行的删除动作（候选栏/展开页共用）。 */
private data class DeletePendingWord(
    val word: String,
    /** 弹窗说明；为空时用词库学习的说明。 */
    val message: String? = null,
    /** 引擎候选的固定按钮；null＝不显示（手写候选、没在组词）。 */
    val pin: PinChoice? = null,
    /** 长按首选整句时拆出的词；null＝不是整句（不显示）。 */
    val parts: SentenceParts? = null,
    val onConfirm: () -> Unit,
)

/** 长按首选整句：拆出的词，以及点了第几个词后去重选。 */
private class SentenceParts(val words: List<String>, val reselect: (Int) -> Unit)

/**
 * 首选是引擎组出来的整句（两个词以上）时拆成词；其它候选、拿不到（引擎正忙）都不拆。
 * 26 键全拼和双拼用首选上的拖选改局部（PR #363），不再出拆词；其它方案还没有拖选，照旧出拆词。
 */
private fun sentenceParts(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState,
    word: String, first: Boolean, profile: com.kingzcheung.xime.settings.InputProfile, dragEdit: Boolean): SentenceParts? {
    val reselect = callbacks.onReselectSentenceWord ?: return null
    // 开着拖选时只在长句上拖选；短句或开关关着没有拖选，回到卡片里拆词重选，两种入口仍不同时出现。
    if ((usesSentenceDragEdit(profile) || usesT9DragReselect(profile)) && sentenceDragApplies(word, dragEdit)) return null
    if (!first || !cs.isComposing || cs.candidates.firstOrNull() != word) return null
    val words = callbacks.sentenceWords(word)?.takeIf { it.size >= 2 } ?: return null
    return SentenceParts(words) { target ->
        if (callbacks.isCandidateSnapshotCurrent(cs)) reselect(words, target)
    }
}

/** 整句拆出的词，一行排不下就换行；每个词一个按钮。 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SentencePartChips(parts: List<String>, textColor: Color, tag: String, onPart: (Int) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        parts.forEachIndexed { index, part ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(textColor.copy(alpha = .1f))
                    .clickable { onPart(index) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("$tag-part-$index"),
                contentAlignment = Alignment.Center
            ) {
                Text(part, style = MaterialTheme.typography.titleMedium, color = textColor)
            }
        }
    }
}

/** 卡片底部的按钮，一行放不下（多了「固定在第 N 位」）就换行。 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ConfirmCardButtons(content: @Composable () -> Unit) {
    // 和原来的 Row 一样按内容宽，放得下时位置不变；放不下才换行。
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.End,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

/** 固定在第几位最多到这里（三页九个），和 candidate_pins.h 的 kMaxPlace 一致。 */
private const val MAX_PIN_PLACE = 27

/**
 * 长按卡片的固定按钮：现在是否已固定（[pinnedPlace] 固定在第几位，0 排第一），按下后切换；
 * [placeHere] ≥ 2 时还能「固定在第 N 位」（[applyHere]）。
 */
private class PinChoice(val pinned: Boolean, val pinnedPlace: Int = 0, val placeHere: Int = 0,
    val applyHere: (() -> Unit)? = null, val apply: () -> Unit)

/** 引擎候选长按时查一次固定状态；拿不到（没在组词、引擎正忙）就不显示固定按钮。 */
private fun pinChoice(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState, word: String): PinChoice? {
    val onPin = callbacks.onCandidatePin ?: return null
    if (!cs.isComposing) return null
    val places = callbacks.candidatePinPlaces(word)
    val pinned = if (places != null) places.getOrElse(0) { -1 } >= 0 else callbacks.candidatePinState(word) ?: return null
    val menuPlace = places?.getOrNull(1) ?: 0
    val onPinAt = callbacks.onCandidatePinAt?.takeIf { !pinned && menuPlace in 2..MAX_PIN_PLACE }
    return PinChoice(pinned, pinnedPlace = places?.getOrNull(0)?.coerceAtLeast(0) ?: 0,
        placeHere = if (onPinAt != null) menuPlace else 0,
        applyHere = onPinAt?.let { at -> { if (callbacks.isCandidateSnapshotCurrent(cs)) at(word, menuPlace) } }) {
        if (callbacks.isCandidateSnapshotCurrent(cs)) onPin(word, !pinned)
    }
}

/**
 * The clipboard above the search field, showing what the field matches as it is typed: committed
 * text, plus the word still being composed (its pinyin initials; on the 9-key keypad, its keys).
 * The composition is read here, so each key recomposes only this board, not the whole keyboard.
 */
@Composable
private fun ClipboardSearchResults(
    clipboard: com.kingzcheung.xime.clipboard.ClipboardManager,
    candidateState: State<CandidateState>,
    t9: Boolean,
    profile: com.kingzcheung.xime.settings.InputProfile,
    items: List<com.kingzcheung.xime.clipboard.ClipboardItem>,
    callbacks: KeyboardCallbacks,
    onRemoveText: (List<Long>) -> Unit,
    modifier: Modifier,
    showControls: Boolean = true,
) {
    val field by clipboard.boardQuery.collectAsStateWithLifecycle()
    val composing = candidateState.value.let { if (it.isComposing) it.shownPreedit(profile) else "" }
    val query = remember(field, composing, t9) { com.kingzcheung.xime.clipboard.ClipboardLiveQuery(field, composing, t9) }
    // The space is there from the first frame; the results rise into it with the panel motion.
    // Only the layer moves, so nothing is measured or recomposed while it runs.
    val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, keyboardPanelMotion(true)) }
    Box(modifier.clipToBounds()) {
    com.kingzcheung.xime.ui.menubar.ConnectedClipboardBoard(
        items, initialImages = false, expanded = false,
        onBack = {}, onQuickSend = {},
        onSelectText = { text -> callbacks.onClipboardSearchSelect?.invoke(text) },
        onRemoveText = onRemoveText, onAddQuick = {}, onSplit = { _, _ -> },
        onImageSelect = { image -> callbacks.onClipboardSearchImageSelect?.invoke(image) },
        onImageShare = { _, _ -> }, onSystemPaste = {}, onPullRemote = null,
        keepQueryOnDispose = true, liveQuery = query, showControls = showControls,
        modifier = Modifier.fillMaxSize().graphicsLayer {
            translationY = (1f - reveal.value) * size.height
            alpha = reveal.value
        },
    )
    }
}

/**
 * 「键盘滑动」移光标：在键盘上横着滑过 60dp 后按格移动光标。字母键盘（含九键、笔画）和数字页、常用符号页共用这一套；
 * 以前只有字母键盘接了，切到数字页、常用符号页就滑不动（用户反馈 10-31「左右快捷横移在部分界面不可用」）。
 * [suppressCursorMove] 由页面里的语言键、退格左滑等置位，这一下手势不再当成移光标。
 */
@Composable
private fun keyboardSwipeCursor(onCursorMove: ((Int) -> Unit)?, inputPreferences: KeyboardInputPreferences,
    suppressCursorMove: androidx.compose.runtime.MutableState<Boolean>): Modifier {
    val currentOnCursorMove = rememberUpdatedState(onCursorMove)
    val cursorUnitPx = rememberCursorUnitPx()
    val cursorRootView = LocalView.current.rootView
    if (onCursorMove == null || inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD) return Modifier
    return Modifier.pointerInput(inputPreferences.cursorStepDp, inputPreferences.cursorSwipeLines, cursorUnitPx) {
        val fallbackStepPx = inputPreferences.cursorStepDp * cursorUnitPx
        val activationThresholdPx = 60.dp.toPx()
        awaitEachGesture {
            suppressCursorMove.value = false
            val down = awaitFirstDown(requireUnconsumed = false)
            var isCursorGesture = false
            val cursorSteps = CursorStepAccumulator(fallbackStepPx)
            var lastX = down.position.x

            do {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y

                if (!change.pressed) {
                    if (isCursorGesture) {
                        event.changes.forEach { it.consume() }
                        SpaceAfterCursorGuard.mark(change.uptimeMillis)
                    }
                    break
                }
                if (suppressCursorMove.value || change.isConsumed) break
                if (abs(dx) > abs(dy) * 4f) {

                    if (!isCursorGesture && abs(dx) > activationThresholdPx) {
                        isCursorGesture = true
                        lastX = change.position.x
                        CursorLineMetrics.request()
                    }

                    if (isCursorGesture) {
                        event.changes.forEach { it.consume() }
                        cursorSteps.stepPx = lineCursorStepPx(cursorRootView.width / 2f,
                            inputPreferences.cursorSwipeLines, CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                        val steps = cursorSteps.move(change.position.x - lastX)
                        lastX = change.position.x
                        if (steps != 0) currentOnCursorMove.value?.invoke(steps)
                    }
                }
            } while (true)
        }
    }
}

/** 工具栏上这个插件的按钮对应的面板正开着：再点是关，按钮亮着。 */
internal fun toolPanelOpenFor(visible: Boolean, openPluginId: String, pluginId: String): Boolean =
    visible && openPluginId == pluginId

/**
 * 「笔画编码显示成 一丨丿丶乛」（默认关）：候选栏那一小格也跟着变，开着是笔形，关着是 hspnz。
 * 这个开关在键盘开着时也能被改（设置、备份恢复、方案补丁重写），所以监听而不是只读一次。
 */
@Composable
private fun rememberStrokeGlyphLabels(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    val key = com.kingzcheung.xime.settings.SpellingPatches.STROKE_GLYPH_PREEDIT_KEY
    var glyphs by remember(preferences) {
        mutableStateOf(com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(context))
    }
    DisposableEffect(preferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || changed == key)
                glyphs = com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(context)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return glyphs
}

/**
 * 底部留白的快捷按钮：字母/九键、手写、面板三处画的是同一条留白。
 * 六个动作闭包、激活判定和留白本身都在这里配好，三处调用点画的是同一条，只是所在容器不同。
 */
@Composable
private fun KeyboardBottomLiftStrip(
    state: KeyboardUiState,
    viewModel: KeyboardViewModel,
    callbacks: KeyboardCallbacks,
    inputPreferences: KeyboardInputPreferences,
    palette: com.kingzcheung.xime.ui.theme.KeyboardPalette,
    page: KeyboardPage,
    keyboardState: KeyboardLayoutState,
    handwritingPending: HandwritingCandidateQueue,
    clearHandwriting: () -> Unit,
    onHapticFeedback: (() -> Unit)?,
    heightDp: Int,
    cursorEnabled: Boolean,
    actionsEnabled: Boolean,
    onOpenFavorites: () -> Unit,
    onButtonBounds: (isLeft: Boolean, bounds: Rect) -> Unit,
) {
    val quickContext = LocalContext.current
    val underlyingPage = page.underlyingPage()
    val switchLanguageFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        // 先把还没上屏的手写清掉，或者把打了一半的编码交上去，然后再切语言。
        val handwritingOnScreen = (underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING) ||
            handwritingPending.size > 0
        if (handwritingOnScreen) clearHandwriting() else callbacks.onCommitTypedBeforeModeChange?.invoke()
        callbacks.onKeyPress("ime_switch", false)
    }
    val openLanguageListFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        // 「语言键弹系统输入法」开着就走系统原生选择器，关着开语言方案列表浮层。
        if (inputPreferences.languageKeyImePicker) callbacks.onSwitchKeyboard?.invoke()
        else viewModel.toggleOverlay(OverlayRoute.SchemaList)
    }
    val openClipboardFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        viewModel.toggleOverlay(OverlayRoute.Clipboard(0))
    }
    // 长按剪贴板按钮：和工具栏那一枚同一套做法，面板直接落在常用语。
    val openFavoritesFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        onOpenFavorites()
    }
    val toggleVoiceFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        if (PermissionHelper.hasRecordAudioPermission(quickContext)) {
            if (!state.isVoiceMode) {
                if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                else callbacks.onCommitCandidateBeforeModeChange?.invoke()
            }
            callbacks.onVoiceStickyToggle?.invoke()
        } else {
            android.widget.Toast.makeText(quickContext, "需要麦克风权限才能使用语音输入", android.widget.Toast.LENGTH_SHORT).show()
            PermissionHelper.requestRecordAudioPermission(quickContext)
        }
    }
    val hideKeyboardFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        callbacks.onHideKeyboard?.invoke()
        viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
    }
    fun bottomLiftActionActive(action: BottomLiftAction): Boolean = when (action) {
        BottomLiftAction.CLIPBOARD -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
        BottomLiftAction.VOICE -> state.isVoiceMode || state.voiceSticky
        BottomLiftAction.LANGUAGE -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.SchemaList
        BottomLiftAction.HIDE_KEYBOARD -> false
    }
    BottomLiftSpacer(
        heightDp = heightDp,
        cursorEnabled = cursorEnabled,
        onCursorMove = callbacks.onCursorMove,
        actionsVisible = inputPreferences.bottomLiftActions,
        actionsEnabled = actionsEnabled,
        leftAction = inputPreferences.bottomLiftLeftAction,
        rightAction = inputPreferences.bottomLiftRightAction,
        leftActive = bottomLiftActionActive(inputPreferences.bottomLiftLeftAction),
        rightActive = bottomLiftActionActive(inputPreferences.bottomLiftRightAction),
        textColor = palette.text,
        accentColor = palette.accent,
        onSwitchLanguage = switchLanguageFromBottomLift,
        onOpenLanguageList = openLanguageListFromBottomLift,
        onOpenClipboard = openClipboardFromBottomLift,
        onOpenFavorites = openFavoritesFromBottomLift,
        onToggleVoice = toggleVoiceFromBottomLift,
        onHideKeyboard = hideKeyboardFromBottomLift,
        onLeftButtonBounds = { bounds -> onButtonBounds(true, bounds) },
        onRightButtonBounds = { bounds -> onButtonBounds(false, bounds) },
    )
}

/**
 * 快速发送与 OCR 复核两套表单：有 OCR 草稿先走复核，其余是剪贴板/常用语表单。
 * 分组、常用语存储、待处理标记都在函数内部现取，调用点只传状态、回调与配色。
 */
@Composable
private fun KeyboardQuickSendFormArea(
    state: KeyboardUiState,
    viewModel: KeyboardViewModel,
    callbacks: KeyboardCallbacks,
    keyTextColor: Color,
    keyBgColor: Color,
    accentColor: Color,
) {
    if (state.showQuickSendForm && state.ocrDraft) {
        val ocrContext = LocalContext.current
        com.kingzcheung.xime.ocr.OcrReviewEditor(
            text = state.quickSendEditingItemText, textColor = keyTextColor, background = keyBgColor, accent = accentColor,
            onFocus = { callbacks.onQuickSendFormFocusChange?.invoke(it) },
            onSave = { text ->
                val result = com.kingzcheung.xime.ocr.saveOcrDraft(ocrContext, text)
                if (result == ClipboardDraftSaveResult.ACCEPTED) callbacks.onHideQuickSendForm?.invoke()
                else QuickSendFormEditTextHolder.editText?.error = result.errorMessage
            },
            onCancel = { callbacks.onHideQuickSendForm?.invoke(); viewModel.closeOverlay() },
            onRetake = { callbacks.onHideQuickSendForm?.invoke(); viewModel.showOverlay(OverlayRoute.Ocr) },
        )
    } else if (state.showQuickSendForm) {
        val clipboardContext = LocalContext.current
        val clipboardGroups = com.kingzcheung.xime.clipboard.ClipboardGroupStore.getInstance(clipboardContext)
        val favoriteStore = remember(clipboardContext) { ClipboardFavoriteStore.getInstance(clipboardContext) }
        // 历史那边的标题原样保留（同一份文案与同一套缓存）：编辑中看 id，新增时看是不是从某个分组的标签页点开。
        // Opened from a group's tab: the record goes into that group and is not fixed, so the title says so.
        val historyTitle = remember(state.quickSendEditingItemId) {
            if (state.quickSendEditingItemId != null) "编辑剪贴板"
            else clipboardGroups.addTargetGroup()?.let { "新增到「${it.name}」" } ?: "新增固定"
        }
        // 常用语来源由待处理表单决定；没有标记时这次就是历史表单。
        val formTitle = when (favoriteStore.peekPendingForm()) {
            is ClipboardFavoriteStore.PendingForm.Add -> "新增常用语"
            is ClipboardFavoriteStore.PendingForm.EditText -> "编辑常用语"
            null -> historyTitle
        }
        QuickSendFormArea(
            title = formTitle,
            backgroundColor = Color.Transparent,
            textColor = keyTextColor,
            accentColor = accentColor,
            isFocused = state.quickSendFormFocused,
            initialText = state.quickSendEditingItemText,
            initialCode = state.quickSendEditingItemCode,
            cardBgColor = keyBgColor,
            editingItemId = state.quickSendEditingItemId,
            onClose = { text: String, code: String ->
                android.util.Log.d("QuickSendForm", "onClose: textLen=${text.length}, editingId=${state.quickSendEditingItemId}, showForm=${state.showQuickSendForm}")
                val pendingFavoriteForm = favoriteStore.peekPendingForm()
                val result = when (pendingFavoriteForm) {
                    // 常用语表单只写常用语存储：新增走加入接口，编辑按它自己的负编号改，不碰历史的更新。
                    is ClipboardFavoriteStore.PendingForm.Add -> {
                        if (favoriteStore.addText(text, code)) ClipboardDraftSaveResult.ACCEPTED
                        else ClipboardDraftSaveResult.EMPTY_TEXT
                    }
                    is ClipboardFavoriteStore.PendingForm.EditText -> {
                        if (favoriteStore.updateText(pendingFavoriteForm.id, text, code)) ClipboardDraftSaveResult.ACCEPTED
                        else ClipboardDraftSaveResult.MISSING_ITEM
                    }
                    null -> submitClipboardDraft(
                        text, code, state.quickSendEditingItemId,
                        // Added from a group's tab: the new record goes into that group (not fixed).
                        add = { newText, newCode -> viewModel.addPinnedText(newText, newCode, clipboardGroups.takeAddTarget()) },
                        update = viewModel::updateClipboardItem,
                    )
                }
                if (result == ClipboardDraftSaveResult.ACCEPTED) {
                    favoriteStore.clearPendingForm()
                    callbacks.onHideQuickSendForm?.invoke()
                } else {
                    QuickSendFormEditTextHolder.editText?.apply {
                        error = result.errorMessage
                        requestFocus()
                    }
                }
            },
            onCancel = {
                clipboardGroups.takeAddTarget()
                favoriteStore.clearPendingForm()
                callbacks.onHideQuickSendForm?.invoke()
            },
            onFocusChange = { focused: Boolean ->
                callbacks.onQuickSendFormFocusChange?.invoke(focused)
            },
            onCodeFocusChange = { focused: Boolean ->
                callbacks.onQuickSendCodeFocusChange?.invoke(focused)
            },
        )
    }
}

/** 工具面板本体：翻译栏（LIVE）与紧凑编辑面板（非 PASSIVE）两种形态，PASSIVE 纯展示面板不在这里。 */
@Composable
private fun KeyboardToolPanelArea(
    state: KeyboardUiState,
    callbacks: KeyboardCallbacks,
    keyTextColor: Color,
    keyBgColor: Color,
    accentColor: Color,
) {
    // ACTIVE 输入面板在候选栏上方（需要 EditText 输入，保留候选栏可见）；
    // PASSIVE 纯展示面板走 Overlay 全屏（KeyboardView 底部 Overlay 分支渲染 InfoPanel）
    if (state.toolPanelVisible && state.toolPanelDisplay == "LIVE") {
        // 翻译栏：一行，圆钮和提示由插件给（第一个按钮、第一段文字）
        val nodes = state.toolPanelUiNodes.orEmpty()
        // 插件给了语言选择就画「源 ⇄ 目标」，标成 fallback 的圆钮（给旧版本用的换语言钮）和箭头不当圆钮
        val selects = nodes.filter { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.SELECT && !it.key.isNullOrBlank() }
        val swap = nodes.firstOrNull { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.BUTTON && it.style == "swap" }
        val chip = nodes.firstOrNull { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.BUTTON &&
            it.style != "swap" && (selects.isEmpty() || it.style != "fallback") }
        val hintNode = nodes.firstOrNull { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.TEXT }
        ToolPanelBar(
            chipLabel = chip?.label,
            hint = hintNode?.value ?: state.toolPanelTitle,
            isFocused = state.toolPanelInputFocused,
            isLoading = state.toolPanelLoading,
            textColor = keyTextColor,
            accentColor = accentColor,
            cardBgColor = keyBgColor,
            onChipClick = { chip?.key?.let { callbacks.onToolPanelAction?.invoke(it) } },
            onClose = { callbacks.onToolPanelClose?.invoke() },
            onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
            onTextChange = { text -> callbacks.onToolPanelTextChange?.invoke(text) },
            selects = selects.take(2),
            showSwap = swap?.key != null && selects.size >= 2,
            onSelect = { key, option ->
                callbacks.onToolPanelAction?.invoke(com.kingzcheung.xime.service.toolPanelSelectAction(key, option))
            },
            onSwap = { swap?.key?.let { callbacks.onToolPanelAction?.invoke(it) } },
            downloadProgress = state.toolPanelDownloadProgress,
        )
    } else if (state.toolPanelVisible && state.toolPanelDisplay != "PASSIVE") {
        ToolPanel(
            title = state.toolPanelTitle,
            isFocused = state.toolPanelInputFocused,
            isLoading = state.toolPanelLoading,
            initialText = state.toolPanelPrefillText,
            backgroundColor = Color.Transparent,
            textColor = keyTextColor,
            accentColor = accentColor,
            cardBgColor = keyBgColor,
            onClose = { callbacks.onToolPanelClose?.invoke() },
            onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
            // 手机横屏：一行的面板（高度和窗口用同一个数，见 toolPanelExtraHeight）。
            heightDp = if (state.toolPanelCompact) TOOL_PANEL_COMPACT_HEIGHT else TOOL_PANEL_HEIGHT,
            statusText = if (state.toolPanelCompact) "" else null,
            singleLine = state.toolPanelCompact,
            inline = state.toolPanelCompact,
        )
    }
}

/**
 * 剪贴板搜索：键盘尺寸和位置不变。搜索框就是工具面板（同一组件、同一位置）；
 * 上面是剪贴板，用剪贴板上拉展开的高度和动画打开，只显示搜索结果。
 */
@Composable
private fun KeyboardClipboardSearchArea(
    state: KeyboardUiState,
    viewModel: KeyboardViewModel,
    callbacks: KeyboardCallbacks,
    candidateState: State<CandidateState>,
    keyTextColor: Color,
    keyBgColor: Color,
    accentColor: Color,
) {
    if (state.clipboardSearchVisible) {
        val clipboardContext = androidx.compose.ui.platform.LocalContext.current
        val clipboard = remember(clipboardContext) {
            com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(clipboardContext) }
        ClipboardSearchResults(clipboard, candidateState, isT9Schema(state.currentSchemaId), state.inputProfile,
            state.clipboardItems, callbacks, viewModel::removeClipboardItems,
            Modifier.fillMaxWidth().height(state.clipboardSearchResultsHeight.dp),
            showControls = !state.clipboardSearchInline)
        ToolPanel(
            title = "搜索剪贴板",
            isFocused = true,
            backgroundColor = Color.Transparent,
            textColor = keyTextColor,
            accentColor = accentColor,
            cardBgColor = keyBgColor,
            onClose = { callbacks.onClipboardSearchClose?.invoke() },
            onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
            heightDp = clipboardSearchPanelHeight(state.clipboardSearchInline),
            hint = "文字或拼音首字母",
            statusText = "",
            singleLine = true,
            onTextChange = { clipboard.boardQuery.value = it },
            inline = state.clipboardSearchInline,
        )
    }
}

/**
 * 部署遮罩：点了还没部署好的方案时只在键盘上方转圈说在准备，不盖住键盘；好了自动换上。
 * A short startup (the IME service recreated, the engine still resident) must not flash
 * "正在加载词库" and a progress bar on every keyboard open. The plain panel still covers the
 * keys at once (input stays gated by InputReadiness); the words and bar follow only when
 * loading really takes a while, or right away for an error.
 */
@Composable
private fun KeyboardDeployOverlay(
    state: KeyboardUiState,
    keyboardBgColor: Color,
    keyTextColor: Color,
    onSwitchKeyboard: (() -> Unit)?,
    onHideKeyboard: (() -> Unit)?,
) {
    var deployNoticeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.isDeploying) {
        deployNoticeVisible = false
        if (state.isDeploying) {
            kotlinx.coroutines.delay(DEPLOY_NOTICE_DELAY_MS)
            deployNoticeVisible = true
        }
    }
    if (state.isDeploying) {
        val isError = state.deploymentMessage.contains("超时") || state.deploymentMessage.contains("失败")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                // 不透明的键盘底色：玻璃下面板几乎透明，挡不住下面的按键和文字。
                .background(keyboardBgColor.copy(alpha = 0.97f))
                .testTag("deploy-overlay")
                .clickable {},
            contentAlignment = Alignment.Center
        ) {
            if (deployNoticeVisible || isError) Column(
                modifier = Modifier.padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "正在加载词库",
                    color = keyTextColor,
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                )
                if (!isError) {
                    Spacer(modifier = Modifier.height(10.dp))
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.width(180.dp).testTag("deploy-progress"),
                        color = keyTextColor, trackColor = keyTextColor.copy(alpha = 0.18f))
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Text(
                    text = state.deploymentMessage.ifEmpty { "正在初始化..." },
                    color = keyTextColor.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                )
                if (isError) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在自动处理，未就绪前无法输入",
                        color = keyTextColor.copy(alpha = 0.5f),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = "首次使用或更新后需要一点时间，完成后自动恢复键盘；期间的按键不会补输入",
                        color = keyTextColor.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { onSwitchKeyboard?.invoke() }) {
                        Text("切换输入法", color = keyTextColor)
                    }
                    TextButton(onClick = { onHideKeyboard?.invoke() }) {
                        Text("收起", color = keyTextColor)
                    }
                }
            }
        }
    }
}
