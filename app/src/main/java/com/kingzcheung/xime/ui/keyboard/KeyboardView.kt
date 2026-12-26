package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.originalRemainingStart
import com.kingzcheung.xime.service.retypedOriginal
import com.kingzcheung.xime.service.reselectRange
import com.kingzcheung.xime.service.shownCode
import com.kingzcheung.xime.service.isSingleCharacter
import androidx.compose.ui.zIndex

import androidx.compose.ui.draw.drawWithContent
import com.kingzcheung.xime.util.InputLatencyTrace

import androidx.compose.ui.platform.testTag

import android.content.res.Configuration
import com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult
import com.kingzcheung.xime.clipboard.ClipboardFavoriteStore
import com.kingzcheung.xime.clipboard.submitClipboardDraft
import com.kingzcheung.xime.data.PersonalKaomoji
import com.kingzcheung.xime.service.QuickSendFormEditTextHolder
import com.kingzcheung.xime.service.saveKaomojiDraft
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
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
import androidx.compose.ui.draw.drawBehind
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
import com.kingzcheung.xime.perf.KeyboardHandwritingTrace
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
import com.kingzcheung.xime.keyboard.holdOpensList
import com.kingzcheung.xime.keyboard.hasSupportedAction
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.rime.isRadicalSession
import com.kingzcheung.xime.rime.shouldShow
import com.kingzcheung.xime.rime.shouldShowInExpanded
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.CandidateStrokePick
import com.kingzcheung.xime.service.isDeletionRecovery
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
import com.kingzcheung.xime.ui.theme.CyMotion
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
/** 删除键按住连删开始时调；松手后这次删掉的字能下滑撤回（12-07）。 */
internal val LocalDeleteHold = staticCompositionLocalOf<(() -> DeleteHoldSession)?> { null }

/** 加载页多久没有进展（准备没换步、没写新文件）算卡住，给出「重新启动输入法」；和设置向导的超时一样长。 */
internal const val DEPLOY_STALL_MS = 180_000L

/** 加载页盖了多久算「比平时久」：自动显示停在哪一步的那一行并写日志（用户 12-08：一分钟没好就是哪里出问题了）。 */
internal const val DEPLOY_SLOW_MS = 60_000L

/** 这次加载页从什么时候盖上的（整个进程一份）：键盘收起再弹出、视图重建都不重新计时，撤掉时清零。 */
private var deployOverlaySince = 0L

/**
 * 删除键这一下结束（抬手）：手写那一层用它解锁「摘空以后不再碰正文」，下一次按下才恢复。
 * 提供方在键盘层，和 [LocalDeleteDrag] 同处于字母键盘那一支；取到 null（其他布局）就不做。
 */
internal val LocalHandwritingDeleteRelease = staticCompositionLocalOf<(() -> Unit)?> { null }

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
 * 合并键布局里每个键点按只送一个小写字母的也有：乱序十七（PR #516）、自建的双字母合并键布局（十八键、二十键，we 键送 w）。
 * 12-07 群友（自建均匀十八键 + 自然码）：长按候选不能局部修改，开关开着也没用，是这里只放了每键一个字母的布局。
 * 引擎按同一套合并键拼写对字（和 14 键一样），改的时候按的键原样接到编码后面，不用换。
 * 九键、送大写或符号的导入布局等其它方案照旧用长按首选里的拆词重选，两种入口不同时出现。
 * 开不开由 [com.kingzcheung.xime.settings.LayoutFeatures] 按布局能力定（12-07 起），这里不再列布局名单：
 * 新建的布局只要按的键能原样接到编码后面，自动就有。
 */
internal fun usesSentenceDragEdit(profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    com.kingzcheung.xime.settings.LayoutTraits.of(profile.layout).let { traits ->
        traits.tap != com.kingzcheung.xime.settings.TapCode.DIGIT && com.kingzcheung.xime.settings.LayoutFeatures.supports(
            com.kingzcheung.xime.settings.LayoutFeature.SENTENCE_DRAG_EDIT, profile, traits)
    }

/**
 * 九键全拼首选上的拖选（11-20）：九键的引擎处理器全进程只有一个，开不了隔离会话列词，所以不开改局部的面板，
 * 而是走长按拆词已有的九键重选：从拖选开头所在的词起重选，光标放到拖选最后一个字后面，候选栏就只给这几个字。
 * 和 26 键一样，有了拖选就不再出长按拆词。九键双拼的注释是全拼、对不上数字键数，不打开。
 */
internal fun usesT9DragReselect(profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    com.kingzcheung.xime.settings.LayoutTraits.of(profile.layout).let { traits ->
        traits.tap == com.kingzcheung.xime.settings.TapCode.DIGIT && com.kingzcheung.xime.settings.LayoutFeatures.supports(
            com.kingzcheung.xime.settings.LayoutFeature.SENTENCE_DRAG_EDIT, profile, traits)
    }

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

/**
 * 改局部时编码泡里的编码（见 [shownCode]）：合并键布局（14 键、自建十八键等）上原句那段换成读音，
 * 双拼按这个方案的双拼键对键数；「双拼编码显示全拼」开着时和编码条一样显示全拼。26 键照原样显示。
 */
internal fun sentenceShownCode(owner: com.kingzcheung.xime.service.SentenceEditSession, code: String, confirmedCode: String,
    profile: com.kingzcheung.xime.settings.InputProfile, ascii: Boolean, context: android.content.Context): String {
    if (ascii || profile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.MERGED) return code
    val doublePinyin = profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
    return owner.shownCode(code, confirmedCode, mergedKeys = true,
        keysOf = if (doublePinyin) ({ reading -> com.kingzcheung.xime.rime.doublePinyinReading(reading, owner.schema) }) else ({ reading -> reading }),
        fullPinyin = doublePinyin && !com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(context))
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
private class PendingSyllableEdit(val owner: com.kingzcheung.xime.rime.PinyinSyllableChoices, var deletes: Int)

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
    // 句内编辑与候选栏可见状态整包放进一个载体（见 [SentenceEditState]）。
    // 载体按字段做结构相等，里面装的是同一批 MutableState，所以这一层的「引用没变就算没变」照旧成立。
    val sentence: SentenceEditState,
    val preeditOrigin: MutableState<PreeditOrigin?>,
    val candidateBarScaleState: MutableFloatState,
)

/**
 * 画完一笔的统一出口：键盘笔画输入手势、空格起笔、候选栏展开态画的那一笔、展开页底部笔画行点的，全都走这里。
 *
 * 正在打拼音（有组词、不在改句子里某个词、非英文、当前布局能用辅助码）时把这笔交给引擎：
 * 发一个笔画条件键（[com.kingzcheung.xime.service.AuxCodeController.STROKE_FILTER_PREFIX]），
 * 和「辅」小键盘里的笔画是同一条条件，整句候选一起筛，空格上屏的是筛过的，退格一笔一笔退；这时不写本地笔画串。
 * 引擎收不了的情形（只剩联想词已上屏、在改句子里某个词、布局不支持辅助码、非中文）照旧记到本地笔画串上，
 * 由界面层按候选首字筛眼前的候选（见 [CandidateStrokeTable]）。
 */
private fun CandidateBarSources.pushCandidateStroke(
    code: Char,
    callbacks: KeyboardCallbacks,
    state: KeyboardUiState,
) {
    val current = candidateState.value
    if (current.isComposing && sentence.editState.value == null && !state.isAsciiMode &&
        com.kingzcheung.xime.service.AuxCodeController.layoutSupports(state.inputProfile)) {
        callbacks.onKeyPress(
            com.kingzcheung.xime.service.AuxCodeController.STROKE_FILTER_PREFIX + code.lowercaseChar(), false)
        return
    }
    // 本地串最多留 8 笔：再多就是在猜字，也没人会记得自己画了哪几笔。
    candidateStrokeChars.value = (candidateStrokeChars.value + code).takeLast(8)
    // 筛完候选变少了，栏里还是原来那么窄：撑开一点，让筛过的更多字看得到。
    // 已经撑到最大、没有候选、展开页开着时不用撑（那几种情况下撑不开或没必要）。
    if (!candidatePageExpandedState.value && !candidateStripExtendedState.value && current.candidates.isNotEmpty())
        callbacks.onExtendCandidateStrip?.invoke()
}

/**
 * 本地笔画串非空时把「删除键先删最后一笔」挂到 [KeyboardCallbacks.onConsumeStrokeDelete]，为空时摘掉：
 * 26 键、九键的删除键先问 [LocalStrokeFilterBackspace]，发删除键之前还会再问这个钩子
 * （`ImeKeyRouter.routeKeyPress` 与 [t9Delete]），钩子只在本地串非空时挂上、也只在那时真删，
 * 不会和前者抢同一次删除。笔画交给引擎时不写本地串，这里挂的是 null，退格照旧由引擎删那一笔。
 *
 * 单独一个小组合块：只有它订阅本地串非空与否，画一笔不让整块键盘跟着重组。
 */
@Composable
private fun ConsumeLocalStrokeDeleteEffect(callbacks: KeyboardCallbacks, candidateStrokeChars: MutableState<String>) {
    val hasStroke = candidateStrokeChars.value.isNotEmpty()
    DisposableEffect(callbacks, hasStroke) {
        callbacks.onConsumeStrokeDelete = if (hasStroke) ({
            // 和键盘层那个 [LocalStrokeFilterBackspace] 钩子同一规矩：只在本地串非空时真删。
            val chars = candidateStrokeChars.value
            if (chars.isEmpty()) false
            else {
                candidateStrokeChars.value = chars.dropLast(1)
                true
            }
        }) else null
        onDispose { callbacks.onConsumeStrokeDelete = null }
    }
}

/**
 * 清空已画的笔画串：候选回到完整列表。两件事必须一起做：只清笔画串的话候选栏恢复了，
 * 空格提交却还是上一个筛出来的字（见 [CandidateStrokePick]）。
 */
private fun CandidateBarSources.clearCandidateStroke() {
    candidateStrokeChars.value = ""
    CandidateStrokePick.clear()
}

/**
 * 候选栏回调的稳定外壳。
 *
 * 候选行的候选排在一个按约束重新分发的子组合里（BoxWithConstraints／SubcomposeLayout）：内容只要捕获到「新的回调对象」，
 * 这层子组合就会整条拆掉重建，无障碍语义树跟着全量重算。而 [CandidateBarCallbacks] 是 data class，函数字段按身份比较，
 * 每帧现场构造的那一份永远不相等——候选词一个都没变（只是移动光标、工具栏状态变了）也要重建一次。
 *
 * 回调里真正随每帧变化的是「当时的状态」（当前候选、高亮、光标、句内编辑会话…），不是「按下去做什么」；
 * 所以这里交给候选栏的实例只在「可选回调的有无」变化时才换一个，其余时候一直是同一个。
 * 每个入口都转发到最近一次重组构造出来的那一份，走的是 [rememberUpdatedState]，不是构造时的值快照——
 * 按下的那一刻读到的仍是最新状态与最新逻辑，不会点到旧候选、长按到旧内容。
 *
 * 为什么只有「有无」进 key：候选栏拿回调做的分支判断只有 `!= null`（▾ 展开、剪贴板图片展开、长按选段、长按联想、工具栏排序、快捷动作编辑）。
 * 那几个回调在别处已经随状态变成 null（句内编辑里不给排序、滑行预览里不给选段），把 null 冻住会多出无作用的入口。
 *
 * 注意：传给这里的 [fresh] 必须每帧重新构造。不要把构造搬进 remember 块——那样每个回调里捕获的都是构造那一刻的值，
 * 所有「行为条件」（句内编辑在不在、是不是展开态、是不是手写候选…）都会冻住，点候选选错字就从这条路上来。
 */
@Composable
private fun rememberCandidateBarCallbacks(fresh: CandidateBarCallbacks): CandidateBarCallbacks {
    val latest = rememberUpdatedState(fresh)
    return remember(
        fresh.onClipboardImageSelect != null,
        fresh.onExpandClipboardImages != null,
        fresh.onReorderToolbar != null,
        fresh.onSentenceSelection != null,
        fresh.onEditQuickActions != null,
        fresh.onAssociationLongPress != null,
    ) {
        CandidateBarCallbacks(
            onCandidateSelect = { index -> latest.value.onCandidateSelect(index) },
            onVisibleCandidatesChanged = { shown -> latest.value.onVisibleCandidatesChanged?.invoke(shown) },
            onVisibleAssociationsChanged = { shown -> latest.value.onVisibleAssociationsChanged?.invoke(shown) },
            onLogoClick = { latest.value.onLogoClick?.invoke() },
            onBack = { latest.value.onBack?.invoke() },
            onHideKeyboard = { latest.value.onHideKeyboard?.invoke() },
            onShowMoreCandidates = { latest.value.onShowMoreCandidates?.invoke() },
            onClearAssociation = { latest.value.onClearAssociation?.invoke() },
            onInputTextClick = { latest.value.onInputTextClick?.invoke() },
            onAssociationSelect = { index -> latest.value.onAssociationSelect?.invoke(index) },
            onDismissClipboardPreview = { latest.value.onDismissClipboardPreview?.invoke() },
            onOpenClipboard = { latest.value.onOpenClipboard?.invoke() },
            // 下面几个可选回调只在「有」的时候才转发：null 会被候选栏读成「没有这个入口」。
            onClipboardImageSelect = if (fresh.onClipboardImageSelect != null) { image ->
                latest.value.onClipboardImageSelect?.invoke(image)
            } else null,
            // 无参的那个用括号把 lambda 包起来，免得和外层 if 分支的语句块混在一起。
            onExpandClipboardImages = if (fresh.onExpandClipboardImages != null)
                ({ latest.value.onExpandClipboardImages?.invoke() }) else null,
            onCancelInput = { latest.value.onCancelInput?.invoke() },
            onStrokeLabelClick = { latest.value.onStrokeLabelClick?.invoke() },
            onCollapseCandidates = { latest.value.onCollapseCandidates?.invoke() },
            onReorderToolbar = if (fresh.onReorderToolbar != null) { ids ->
                latest.value.onReorderToolbar?.invoke(ids)
            } else null,
            onCandidateLongPress = { index -> latest.value.onCandidateLongPress?.invoke(index) },
            onAssociationLongPress = if (fresh.onAssociationLongPress != null) { index ->
                latest.value.onAssociationLongPress?.invoke(index)
            } else null,
            onSentenceSelection = if (fresh.onSentenceSelection != null) { start, end ->
                latest.value.onSentenceSelection?.invoke(start, end)
            } else null,
            onSentenceSelectionChange = { start, end -> latest.value.onSentenceSelectionChange?.invoke(start, end) },
            onSentenceSelectionEnd = { latest.value.onSentenceSelectionEnd?.invoke() },
            onCandidateStripScrolled = { latest.value.onCandidateStripScrolled?.invoke() },
            onCandidateStripNearEnd = { latest.value.onCandidateStripNearEnd?.invoke() },
            onSaveQuickActions = { latest.value.onSaveQuickActions?.invoke() },
            onEditQuickActions = if (fresh.onEditQuickActions != null)
                ({ latest.value.onEditQuickActions?.invoke() }) else null,
        )
    }
}

/**
 * 视觉工坊皮肤调色板覆盖：皮肤的 12 色槽逐项覆盖主题派生色，未设的槽沿用主题色。
 * 同 Cj KeyboardView.kt 的 rememberKeyboardVisualBundle（Cj 4144–4253 行）里 `palette` 那一段。
 */
private fun studioSkinPalette(
    base: com.kingzcheung.xime.ui.theme.KeyboardPalette,
    customPalette: com.kingzcheung.xime.settings.StudioPaletteOverride,
): com.kingzcheung.xime.ui.theme.KeyboardPalette {
    if (customPalette.isEmpty) return base
    return base.copy(
        background = customPalette.keyboardBgArgb?.let(::Color) ?: base.background,
        key = customPalette.keyBgArgb?.let(::Color) ?: base.key,
        text = customPalette.keyTextArgb?.let(::Color) ?: base.text,
        accent = customPalette.accentArgb?.let(::Color) ?: base.accent,
        function = customPalette.functionKeyBgArgb?.let(::Color) ?: base.function,
        functionText = customPalette.functionKeyTextArgb?.let(::Color) ?: base.functionText,
        enter = customPalette.enterKeyBgArgb?.let(::Color) ?: base.enter,
        candidateText = customPalette.candidateTextArgb?.let(::Color) ?: base.candidateText,
        selectedText = customPalette.candidateSelectedTextArgb?.let(::Color) ?: base.selectedText,
        surface = customPalette.keyboardBgArgb?.let(::Color) ?: base.surface,
    )
}

/**
 * 候选栏那一次调用除状态载体（[CandidateBarSources]）与调用点自己那两页之外要带的只读值：
 * 手写这一组状态、候选栏配色、拼音编辑条的两个子组合、工具栏与常用语，以及句内编辑的入口函数。
 *
 * [KeyboardCandidateBar] 的入参有四五十个，键盘里三处调用带的几乎同一份。收进这个载体以后，
 * 调用点只传一个引用（见 [KeyboardCandidateBarSlot]），键盘那一层的组合块不必为二十多个值各留一个捕获位与寄存器。
 * 里面装的都是每帧现算的值或状态对象本身，读取时机没有变。
 */
private data class CandidateBarInputs(
    val sources: CandidateBarSources,
    val candidateStrokeTable: CandidateStrokeTable?,
    val isHandwritingPage: Boolean,
    val handwritingGuard: Boolean,
    val showHandwritingCandidatesState: State<Boolean>,
    val handwritingChineseState: State<Boolean>,
    val handwritingJapaneseState: State<Boolean>,
    val wubiHintsState: State<Boolean>,
    val handwritingContext: android.content.Context,
    val quickContext: android.content.Context,
    val toolbarQuickActions: List<ToolbarAction>,
    val toolbarFeedback: () -> Unit,
    val startInlineEditing: (() -> Unit)?,
    val keyBgColor: Color,
    val accentColor: Color,
    val candidateTextColor: Color,
    val candidateSelectedTextColor: Color,
    val dividerColor: Color,
    val drawPreeditEditor: (@Composable () -> Unit)?,
    val drawFloatingPreeditEditor: (@Composable (androidx.compose.ui.unit.Dp, Color, androidx.compose.ui.graphics.Shadow?) -> Unit)?,
    val sentence: SentenceEditState,
    val sentenceContext: android.content.Context,
    val closePreeditEditor: () -> Unit,
    val openPreeditEditor: (Int?) -> Unit,
    val selectHandwriting: (Int) -> Unit,
    val clearHandwriting: () -> Unit,
    val candidateBarBgColor: Color,
    /** 皮肤调色板显式设的首选词字色（未设是 null），候选栏据此区分皮肤色与算法自动色。 */
    val candidateSkinSelectedTextColor: Color? = null,
)

/**
 * 键盘里放候选栏的三处共用的入口：主候选栏、全屏手写展开的那一栏、全屏手写之上覆盖页的工具栏。
 * 状态载体与按值输入各一个引用（[CandidateBarSources]、[CandidateBarInputs]），会话状态与回调从场景取，
 * 调用点只剩要画的那一页和候选栏对照的那一页；句内编辑那几个入口函数在这里从载体接到栏上，与搬之前逐一相同。
 */
@Composable
private fun KeyboardViewScene.KeyboardCandidateBarSlot(
    barPage: KeyboardPage,
    page: KeyboardPage,
    inputs: CandidateBarInputs,
    onStrokeInk: ((androidx.compose.ui.geometry.Offset?) -> Unit)? = null,
) {
    val sentence = inputs.sentence
    KeyboardCandidateBar(
        barPage = barPage,
        sources = inputs.sources,
        candidateStrokeTable = inputs.candidateStrokeTable,
        state = state,
        viewModel = viewModel,
        callbacks = callbacks,
        page = page,
        inputPreferences = inputPreferences,
        inlineEditor = inlineEditor,
        inlineSuggestions = inlineSuggestions,
        hardwareCandidateHighlight = hardwareCandidateHighlight,
        hardwareKeyboardConnected = hardwareKeyboardConnected,
        isHandwritingPage = inputs.isHandwritingPage,
        handwritingGuard = inputs.handwritingGuard,
        showHandwritingCandidatesState = inputs.showHandwritingCandidatesState,
        handwritingChineseState = inputs.handwritingChineseState,
        handwritingJapaneseState = inputs.handwritingJapaneseState,
        wubiHintsState = inputs.wubiHintsState,
        handwritingContext = inputs.handwritingContext,
        quickContext = inputs.quickContext,
        toolbarQuickActions = inputs.toolbarQuickActions,
        toolbarFeedback = inputs.toolbarFeedback,
        startInlineEditing = inputs.startInlineEditing,
        keyBgColor = inputs.keyBgColor,
        accentColor = inputs.accentColor,
        candidateTextColor = inputs.candidateTextColor,
        candidateSelectedTextColor = inputs.candidateSelectedTextColor,
        dividerColor = inputs.dividerColor,
        drawPreeditEditor = inputs.drawPreeditEditor,
        drawFloatingPreeditEditor = inputs.drawFloatingPreeditEditor,
        sentenceReplacement = { owner -> sentence.replacement(owner) },
        applySentenceEdit = { commit -> sentence.applyEdit(commit, callbacks, viewModel, inputs.sentenceContext) },
        selectSentenceCandidate = { candidate -> sentence.selectCandidate(candidate, false, callbacks, viewModel, inputs.sentenceContext) },
        refreshSentenceWords = { owner -> sentence.refreshWords(owner, callbacks) },
        updateSentenceDrag = { start, end, revision -> sentence.updateDrag(start, end, revision, candidateState, callbacks) },
        endSentenceDrag = { sentence.endDrag(callbacks) },
        closeSentenceEdit = { sentence.closeEdit(callbacks) },
        closePreeditEditor = inputs.closePreeditEditor,
        openPreeditEditor = inputs.openPreeditEditor,
        selectHandwriting = inputs.selectHandwriting,
        clearHandwriting = inputs.clearHandwriting,
        onStrokeInk = onStrokeInk,
        onHapticFeedback = onHapticFeedback,
        candidateBarBgColor = inputs.candidateBarBgColor,
        candidateSkinSelectedTextColor = inputs.candidateSkinSelectedTextColor,
    )
}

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
    // 候选栏按下先问手写触摸守卫（见 HandwritingTouchGuard）：手写页、键盘手写（含笔）写着时碰到候选栏不算选字。
    handwritingGuard: Boolean,
    // 手写这一组判断往下传的是状态对象，不传读出来的值：它们都挂着「是否正在组合」，
    // 在上一层的组合范围里读值会把整块键盘（三十三个键）绑上重组。传对象，读就落在候选栏自己的组合范围；
    // 栏里用 `by` 委托读，lambda 按下的那一刻取到的也是当时的值，不是构造时的快照。
    showHandwritingCandidatesState: State<Boolean>,
    handwritingChineseState: State<Boolean>,
    handwritingJapaneseState: State<Boolean>,
    wubiHintsState: State<Boolean>,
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
    /**
     * 展开页开着时在这条栏上画一笔的墨迹回调；null 表示这条栏不接笔画（其余两处调用）。
     * 判定条件在栏里算：手写候选那个状态是按状态对象传下来的，在父层读值会把整块键盘绑上重组。
     */
    onStrokeInk: ((androidx.compose.ui.geometry.Offset?) -> Unit)? = null,
    onHapticFeedback: (() -> Unit)? = null,
    /** 候选栏底色；皮肤调色板设了候选栏底色槽时传入，默认透明（沿用原样）。 */
    candidateBarBgColor: Color = Color.Transparent,
    /** 皮肤调色板显式设的首选词字色；null 表示皮肤没配，自动模式下按算法配色。 */
    candidateSkinSelectedTextColor: Color? = null,
) {
    com.kingzcheung.xime.perf.PerfProbe.recompose(com.kingzcheung.xime.perf.PerfProbe.RECOMPOSE_CANDIDATE)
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
    var visibleBarCandidates by sources.sentence.visibleBarCandidatesState
    var visibleBarAssociations by sources.sentence.visibleBarAssociationsState
    var visibleBarCandidateRevision by sources.sentence.visibleBarCandidateRevisionState
    var visibleBarUsesExpanded by sources.sentence.visibleBarUsesExpandedState
    var sentenceEdit by sources.sentence.editState
    var sentenceCode by sources.sentence.codeState
    var sentenceWord by sources.sentence.wordState
    var sentenceWordCode by sources.sentence.wordCodeState
    var sentenceConfirmed by sources.sentence.confirmedState
    var sentenceWords by sources.sentence.wordsState
    var sentenceWordsCode by sources.sentence.wordsCodeState
    var sentenceWordsSelection by sources.sentence.wordsSelectionState
    var sentenceSelected by sources.sentence.selectedState
    var sentenceReplaceOnType by sources.sentence.replaceOnTypeState
    var sentenceJustSelected by sources.sentence.justSelectedState
    val preeditOrigin = sources.preeditOrigin
    val sentenceDragOwnerState = sources.sentence.dragOwnerState
    val candidateBarScaleState = sources.candidateBarScaleState

    // 手写这一组判断的读值都留在这一条栏里（原因见参数处）；`by` 委托的每次访问都取当时的值。
    val showHandwritingCandidates by showHandwritingCandidatesState
    val handwritingChinese by handwritingChineseState
    val handwritingJapanese by handwritingJapaneseState
    val wubiHints by wubiHintsState
    // 中文手写候选的注释是读音（带声调），忘了读音的字写出来对一下；日语手写候选是假名读音（KANJIDIC2）。
    // 五笔方案下注释本来就是编码，走另一条：同一方案内按候选查编码。
    val hanziPinyinRevision = com.kingzcheung.xime.handwriting.HanziPinyin.revision
    val japaneseKanjiRevision = com.kingzcheung.xime.handwriting.JapaneseKanjiReadings.revision
    val handwritingComments = if (wubiHints) androidx.compose.runtime.key(state.currentSchemaId, handwritingCandidates) {
        androidx.compose.runtime.produceState<List<String>>(emptyList()) {
            if (handwritingCandidates.isNotEmpty()) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.rime.RimeEngine.getInstance().currentSchemeCodes(state.currentSchemaId, handwritingCandidates)
            }
        }.value
    } else remember(handwritingCandidates, handwritingChinese, handwritingJapanese, hanziPinyinRevision, japaneseKanjiRevision) {
        when {
            handwritingChinese -> com.kingzcheung.xime.handwriting.HanziPinyin.comments(handwritingCandidates)
            handwritingJapanese -> com.kingzcheung.xime.handwriting.JapaneseKanjiReadings.comments(handwritingCandidates)
            else -> emptyList()
        }
    }

    // 收起的候选栏滑到后面接上展开列表时，数据源同展开态（不打开展开页）。
    val expandedDataMode = (candidatePageExpanded || candidateStripExtended) &&
        candidateState.value.expandedCandidatesLoaded

    val cs = candidateState.value
    val liveGlide = glideRimePreview.value
    val englishGlide = glideEnglishPreview.value
    // 已经画出的笔画串：收起态候选栏和展开页都拿它筛，先读出来（为空表示没画）。
    val strokePrefix = candidateStrokeChars.value
    androidx.compose.runtime.SideEffect { com.kingzcheung.xime.service.KeyLatencyProbe.composed() }
    // 展开态 / 收起态同一份笔画筛开关：四个笔画开关（笔画输入、空格键笔画筛选、候选页笔画按钮、打拼音时划笔画）
    // 任一开着才画笔筛候选（1.16.13；四个都关着时不再干扰双拼直接辅助与普通选词）。
    val strokeFilterAllowed = expandedStrokeFilterShown(
        isAsciiMode = state.isAsciiMode,
        showHandwritingCandidates = showHandwritingCandidates,
        hasStrokeTable = candidateStrokeTable != null,
        isChinese = state.inputProfile.language == InputLanguage.CHINESE,
        strokeToneEnabled = inputPreferences.auxCodeStroke,
        strokeAssistSlideEnabled = inputPreferences.strokeAssistSlideActive,
        strokeInputEnabled = inputPreferences.strokeInput,
        spaceStrokeFilterEnabled = inputPreferences.spaceStrokeFilter,
    )
    val strokeActive = strokeFilterAllowed && strokePrefix.isNotEmpty() && candidateStrokeTable != null
    // 展开态候选栏数据源：全量列表（筛选态取单字子列表，仍是同源关系）。
    // 每项携带全量原索引：筛选态过滤掉词组后位置索引 ≠ 全局索引，
    // 点选/长按必须经 first 换算回全局索引，与展开页 globalIndices 同口径
    val railBase = if (expandedDataMode) {
        if (singleCharFilter) {
            cs.expandedCandidates.withIndex()
                .mapNotNull { (i, c) -> if (!c.expandedOnly && c.text.isSingleCharacter()) i to c else null }
        } else {
            // 只给展开页的额外候选（expandedOnly）不占候选中那行：它们在展开页才排得下。
            cs.expandedCandidates.withIndex().filter { !it.value.expandedOnly }.map { it.index to it.value }
        }
    } else {
        emptyList()
    }
    // 展开态这一行就是展开页的第一行，和下面的候选走同一串笔画：不筛的话上面一排没画过的字、
    // 下面却是筛过的，展开页「接在栏里已显示的那几个之后」也会接错。一条都不剩就退回不筛。
    // 非空表示这一行真的在按笔画筛（空格提交首选也靠它判断）。
    val railStrokeKept = candidateStrokeTable
        ?.takeIf { expandedDataMode && strokeActive }
        ?.let { table -> railBase.filter { table.matches(it.second.text, strokePrefix) }.takeIf { it.isNotEmpty() } }
    val railExpanded = railStrokeKept ?: railBase
    // 释义模式只换显示用注释；点选仍按索引回到原候选数据（九键靠其中的拼音定位）。
    val glossRevision = CandidateGlossary.revision
    val auxCommentRevision = com.kingzcheung.xime.rime.AuxCodeComments.revision
    val auxCommentActive = com.kingzcheung.xime.rime.AuxCodeComments.isActive
    val glossChinese = !state.isAsciiMode && state.inputProfile.language == InputLanguage.CHINESE
    // 日语候选的释义读音（1.16.13）：和中文释义同一个位置，一次字典或汉字读音有更新就重算。
    val japaneseDictRevision = com.kingzcheung.xime.gloss.JapaneseDictionary.revision
    val glossJapanese = !state.isAsciiMode && state.inputProfile.language == InputLanguage.JAPANESE &&
        com.kingzcheung.xime.settings.SettingsPreferences.isJapaneseCandidateReadingsEnabled(handwritingContext)
    LaunchedEffect(glossJapanese) {
        if (glossJapanese) {
            com.kingzcheung.xime.gloss.JapaneseDictionary.load(handwritingContext)
            com.kingzcheung.xime.handwriting.JapaneseKanjiReadings.load(handwritingContext)
        }
    }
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
        !cs.isShowingRecentClipboard && strokeActive
    val strokeBarFilter = remember(cs.candidates, strokePrefix, candidateStrokeTable, strokeFilterable) {
        val table = candidateStrokeTable
        if (!strokeFilterable || table == null) null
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
        if (!strokeAssociationFilterable || table == null) null
        else cs.associationCandidates.indices
            .filter { table.matches(cs.associationCandidates[it], strokePrefix) }
            .takeIf { it.isNotEmpty() }
    }
    // 候选行最左那一格显示的笔画：跟随「笔画编码显示成 一丨丿丶乛」，没画笔画时给空串（那一格不出现）。
    val strokeGlyphLabels = rememberStrokeGlyphLabels()
    val strokeBarLabel = when {
        !strokeActive -> ""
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
    // 笔画筛选后按空格：上屏筛出来的第一个（所见首选），不是引擎原来的首选（#991：hc 首选「号」，
    // 筛横折后首选「好」，空格却上了「号」）。和点栏里第一个候选走同一条换算；筛完首选本来就是原首选时照旧走空格自己的路。
    val strokeSpaceGlobal = !showHandwritingCandidates && expandedDataMode && !cs.showsCalculator
    val strokeSpaceOriginal = when {
        !strokeActive || sentenceEdit != null || showHandwritingCandidates || liveGlide != null || englishGlide != null -> null
        strokeSpaceGlobal -> railExpanded.firstOrNull()?.first
        else -> strokeBarFilter?.firstOrNull()?.takeIf { it != 0 }
    }
    SideEffect {
        callbacks.onStrokeFilterSpace = strokeSpaceOriginal?.let { original ->
            {
                val selected = if (callbacks.isCandidateSnapshotCurrent(cs)) original
                    else callbacks.updatedTapIndex(cs, original, strokeSpaceGlobal)
                if (selected == null) false
                else if (strokeSpaceGlobal) {
                    callbacks.onGlobalCandidateSelect?.let { closePreeditEditor(); sources.clearCandidateStroke(); it(selected); true } ?: false
                } else {
                    closePreeditEditor(); sources.clearCandidateStroke(); callbacks.onCandidateSelect(selected); true
                }
            }
        }
    }
    // 进入改局部（长按拖选打开、改词时直接拖另一段重选、九键长按换同字共用）：从这一段原来的字和编码开始。
    fun beginSentenceEdit(owner: com.kingzcheung.xime.service.SentenceEditSession) {
        closePreeditEditor()
        sources.sentence.begin(owner, callbacks, viewModel)
    }
    // 九键长按卡片上点一个字（他 12-07「九键也能长按换字」）：和首选上拖单字同一条路，用原句的字界和读音换同音字。
    fun openT9SameReading(start: Int, end: Int, snapshot: CandidateState) {
        callbacks.onOpenSentenceEdit?.invoke(start, end, snapshot.engineRevision) { owner ->
            if (owner != null && callbacks.isCandidateSnapshotCurrent(snapshot)) beginSentenceEdit(owner)
            else if (callbacks.isCandidateSnapshotCurrent(snapshot))
                android.widget.Toast.makeText(quickContext, "这句话暂时无法按字对应编码", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val candidateBarState = remember(
        cs.candidates, cs.candidateComments, cs.inputText, cs.preeditText, cs.isComposing,
        cs.associationCandidates, cs.pendingEnglishText, cs.englishFirstCompletionPending, cs.isShowingRecentClipboard, cs.hasNextPage, cs.hasExpandedExtras,
        cs.calculatorCandidates, handwritingCandidates, handwritingComments, showHandwritingCandidates,
        railExpanded, expandedDataMode, isHandwritingPage, cs.smsVerificationCode, cs.clipboardImage, cs.clipboardExtractedCount,
        cs.candidateFocus, cs.engineRevision, cs.candidateActions, state.inputProfile,
        hardwareCandidateHighlight, glossRevision, japaneseDictRevision, japaneseKanjiRevision,
        auxCommentRevision, auxCommentActive, glossChinese, glossJapanese, glossSwap,
        liveGlide, englishGlide, sentenceEdit, sentenceCode, sentenceWord, sentenceWords, sentenceConfirmed,
        strokeBarFilter, strokeAssociationFilter, radicalReadingExpandedBar, radicalReadingStrip, cs.isRadicalLookup,
        cs.auxCodeLabel, cs.isDeletionRecovery,
    ) {
        // 诊断探针要的那一项：这一次分派走了哪个分支。名字直接写在分支里，不另立一套判断。
        var barBranch = "idle"
        val barState = if (sentenceEdit != null) {
            barBranch = "sentence_edit"
            val owner = sentenceEdit!!
            CandidateBarState.ChineseCandidates(
                candidates = listOf(owner.sentence(sentenceReplacement(owner))) + sentenceWords.map { it.text },
                comments = emptyList(), inputText = sentenceCode,
                // 改局部时编码泡里的编码：合并键布局把原句那段换成读音（1.16.13）。
                preeditText = sentenceShownCode(owner, sentenceCode, sentenceConfirmed.joinToString("") { it.code },
                    state.inputProfile, state.isAsciiMode, quickContext),
                hasMore = sentenceWords.isNotEmpty(),
            )
        } else if (showHandwritingCandidates) {
            barBranch = "handwriting"
            // 键盘手写与拼音共用同一个候选框（用户 12-08）：候选用手写队列那一份，渲染、点选、长按、
            // 那格键全走拼音候选同一条路，不再另立一套纯联想态的规矩。
            // 「已经写出的字」只放在编码区显示，不进任何引擎判断；写字板（手写页）那边不写，
            // 那里本来就没有编码，多一行只会把板子挤歪。
            CandidateBarState.fromHandwriting(
                candidates = handwritingCandidates,
                comments = handwritingComments,
                writtenText = if (isHandwritingPage) "" else handwritingCandidates.firstOrNull().orEmpty(),
            )
        } else if (isHandwritingPage) {
            barBranch = "handwriting_page"
            // 笔迹确认后与拼音共用上屏联想；新笔迹的识别候选仍由上面的分支优先显示。
            if (handwritingChinese && cs.associationCandidates.isNotEmpty())
                CandidateBarState.AssociationOnly(candidates = cs.associationCandidates)
            // 还没写字时出刚到的短信验证码（交给候选栏前只留验证码，见 smsCodeOnly）：以前手写页一律空着，
            // 停在手写页收验证码就看不到（用户 12-08「不太稳定」）。
            else if (cs.isShowingRecentClipboard && (cs.candidates.isNotEmpty() || cs.clipboardImage != null))
                CandidateBarState.ClipboardDisplay(candidates = cs.candidates, smsVerificationCode = cs.smsVerificationCode,
                    image = cs.clipboardImage, extractedCount = cs.clipboardExtractedCount.coerceIn(0, cs.candidates.size))
            else CandidateBarState.Idle
        } else if (englishGlide != null) {
            barBranch = "english_glide"
            CandidateBarState.AssociationOnly(candidates = englishGlide.candidates, highlightIndex = 0)
        } else if (liveGlide != null) {
            barBranch = "chinese_glide"
            val texts = liveGlide.candidates.map { it.text }
            val comments = liveGlide.candidates.map { it.comment }
            val (shownTexts, shownComments) = when {
                glossSwap -> CandidateGlossary.swapped(texts, comments)
                glossChinese && auxCommentActive -> texts to com.kingzcheung.xime.rime.AuxCodeComments.annotate(texts, comments)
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
            barBranch = "english_completion_wait"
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
                glossChinese && auxCommentActive -> keptTexts to com.kingzcheung.xime.rime.AuxCodeComments.annotate(keptTexts, keptComments)
                glossChinese -> keptTexts to CandidateGlossary.annotate(keptTexts, keptComments)
                glossJapanese -> keptTexts to com.kingzcheung.xime.gloss.JapaneseDictionary.annotate(keptTexts, keptComments)
                else -> keptTexts to keptComments
            }
            val bar = CandidateBarState.from(
                candidates = shownTexts,
                candidateComments = shownComments,
                inputText = cs.inputText,
                // 辅助码只显示在拼音后面（“辅 ky·ˋ”），不进编码、不随回车上屏；无拼音展示串时也保留辅助码标签。
                preeditText = cs.shownPreedit(state.inputProfile).ifEmpty { cs.inputText }.let { shown ->
                    when {
                        cs.auxCodeLabel.isEmpty() -> shown
                        shown.isEmpty() -> cs.auxCodeLabel
                        else -> "$shown ${cs.auxCodeLabel}"
                    }
                },
                isComposing = cs.isComposing,
                associationCandidates = when {
                    // 筛选中换成筛后的那几项（这时也没有待定的英文原词）。
                    strokeAssociationFilter != null -> strokeAssociationFilter.map { cs.associationCandidates[it] }
                    cs.showsTypedEnglishWord -> listOf(cs.pendingEnglishText) + cs.associationCandidates
                    else -> cs.associationCandidates
                },
                isShowingRecentClipboard = cs.isShowingRecentClipboard,
                // 展开页里还有只给展开页的额外候选（日期格式等）或隐藏项：候选栏也得出 ▾（1.16.13）。
                hasNextPage = cs.hasNextPage || (cs.candidates.isNotEmpty() &&
                    (cs.hasExpandedExtras || (expandedDataMode && cs.expandedCandidates.any { it.expandedOnly }))),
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
                // 拆字模式：编码栏里只有部件码、没有 uU 前缀，读音显示靠这个标记认出拆字输入。
                radicalLookup = cs.isRadicalLookup,
                // 删字后放回的那一组同音候选：不能当普通联想拦退格、被空格上屏。
                deletionRecovery = cs.isDeletionRecovery,
            )
            // 这一支内部还会分成拼音候选、纯联想、空闲三种，按真正构造出来的那个认。
            barBranch = when (bar) {
                is CandidateBarState.ChineseCandidates -> "pinyin"
                is CandidateBarState.AssociationOnly -> "association"
                else -> "idle"
            }
            bar
        }
        if (KeyboardHandwritingTrace.ENABLED) {
            KeyboardHandwritingTrace.barDispatch(
                branch = barBranch,
                candidates = candidateBarCandidateCount(barState),
                // 引擎侧这一刻的候选与联想：手写候选有没有把它们顶掉，看这两个数。
                engineCandidates = cs.candidates.size,
                associations = cs.associationCandidates.size,
                showHandwriting = showHandwritingCandidates,
                // 交给渲染的那份状态是不是手写来源（只有手写候选那一支会置这个标记）。
                handwritingSource = barState is CandidateBarState.ChineseCandidates && barState.handwriting,
            )
        }
        barState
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
    // 笔画手势：只给传了墨迹回调的那条栏挂（主候选栏，上游的位置）。在展开页上画一笔要同时满足：
    // 展开页开着、笔画筛开着（开关、码表、非英文、非手写候选，与筛候选同一个判据）。不满足时原样返回 Modifier，不接管触摸。
    val strokeGesture = if (onStrokeInk == null) Modifier else Modifier.candidateStrokeGesture(
        enabled = candidatePageExpanded && strokeFilterAllowed,
        onStroke = { code -> sources.pushCandidateStroke(code, callbacks, state) },
        onInk = onStrokeInk,
    )
    androidx.compose.runtime.CompositionLocalProvider(
        // 手写候选不是引擎候选：「学过」标记、纠错读音这些属于引擎那边的装饰不往它们身上套。
        LocalLearnedCandidates provides
            if (learnedMarkVisible && !showHandwritingCandidates) cs.learnedCandidates else emptySet(),
        // 「学习标记」选小铅笔就画铅笔，否则画小圆点（默认）。
        LocalLearnedMarkPen provides (rememberLearnedMarkStyle() == com.kingzcheung.xime.settings.LearnedMarkStyle.PEN),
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
    val shapeAuxActive = inputPreferences.doublePinyinAuxCode &&
        com.kingzcheung.xime.service.AuxCodeController.shapeAuxSupports(state.inputProfile, hardwareKeyboardConnected)
    val auxBarChipShown = auxCodeChipShown(
        layoutSupports = com.kingzcheung.xime.service.AuxCodeController.layoutSupports(state.inputProfile),
        isAsciiMode = state.isAsciiMode,
        isComposing = cs.isComposing,
        inputText = cs.inputText,
        auxCodeOpen = cs.auxCodeOpen,
        chipTriggerEnabled = inputPreferences.auxCodeShowChip,
        strokeToneEnabled = inputPreferences.auxCodeStroke || inputPreferences.auxCodeTone,
        shapeAuxActive = shapeAuxActive,
    )
    ScaledCandidateBar(candidateBarScaleState.floatValue) {
    CandidateBar(
        // 写字时手指、手掌、字顶上的点碰到候选栏不算选字（见 HandwritingTouchGuard）；
        // 候选栏上那套笔画手势照旧只在展开态接，受守卫遮住的按下不会起笔。
        modifier = Modifier.handwritingCandidateGuard(handwritingGuard || showHandwritingCandidates)
            .then(strokeGesture)
            .then(if (holdingBar) Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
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
            com.kingzcheung.xime.perf.PerfProbe.mark(com.kingzcheung.xime.perf.PerfProbe.DRAW)
            com.kingzcheung.xime.perf.PerfProbe.endKey()
            com.kingzcheung.xime.perf.PerfProbe.pulse()
            com.kingzcheung.xime.perf.PerfProbe.tickFrame()
        },
        state = if (barPage is KeyboardPage.Overlay || candidateBarState is CandidateBarState.ClipboardDisplay &&
            viewModel.hasTemporaryHandwriting)
            CandidateBarState.Idle
            // 手写页、语音常驻时不出刚复制的内容，但刚到的短信验证码照样出：验证码在哪种键盘上都要能点（12-08）。
            else if (candidateBarState is CandidateBarState.ClipboardDisplay && (state.voiceSticky || state.isHandwritingMode))
                CandidateBarState.smsCodeOnly(candidateBarState)
            else if (holdingBar) previousBar!! else candidateBarState,
        glidePreviewText = glideCandidatePreview.value,
        isGlidePreview = liveGlide != null || englishGlide != null,
        directEnglishInput = state.isAsciiMode || state.inputProfile.typesLettersDirectly,
        // 中文手写候选的注释是读音（带声调），日语手写候选是假名读音（KANJIDIC2）。
        handwritingReadings = handwritingChinese || handwritingJapanese,
        // 统一辅助码入口（12-08）：候选栏右侧的「辅」，只在用户开了开关、当前真有可补的辅助码时画。
        auxCodeShown = auxBarChipShown,
        auxCodeOpen = cs.auxCodeOpen,
        onAuxCode = {
            onHapticFeedback?.invoke()
            callbacks.onKeyPress(com.kingzcheung.xime.service.AuxCodeController.KEY, false)
        },
        strokeLabel = strokeBarLabel,
        page = barPage,
        candidatePageExpanded = candidatePageExpanded,
        // 上游 1.16.13 把已输入的笔画串从左边那格挪到顶部拼音行（见 strokePreedit）；那格本地用 strokeLabel。
        strokeFilterLabel = "",
        strokePreedit = strokeBarLabel,
        // #860 改局部时左边总有一个写着「取消」的键：放弃这次修改，回到改之前的整句（不上屏、不清空）。
        editCancelLabel = if (sentenceEdit != null && !strokeActive) "取消" else "",
        commentsAreGlosses = glossChinese && CandidateGlossary.isLoaded && !radicalReadingStrip &&
            // 手写候选旁边的注释是读音（或五笔编码），不是释义。
            !showHandwritingCandidates,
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
            backgroundColor = candidateBarBgColor,
            textColor = candidateTextColor,
            dividerColor = dividerColor,
            accentColor = accentColor,
            selectedTextColor = candidateSelectedTextColor,
            isDarkTheme = state.isDarkTheme,
            preeditBackgroundColor = keyBgColor,
            skinSelectedTextColor = candidateSkinSelectedTextColor,
        ),
        // 回调每帧都重建（里面的状态都会变），交给候选栏的是稳定外壳（见 rememberCandidateBarCallbacks）：
        // 数据没变时实例不变，候选行的子组合不会被拆掉重建。
        callbacks = rememberCandidateBarCallbacks(CandidateBarCallbacks(
            onVisibleCandidatesChanged = {
                // 手写候选不是引擎候选：报上去会让展开页把同名的引擎候选当成「栏里已经显示的」跳过去。
                if (!showHandwritingCandidates) {
                    visibleBarCandidates = it
                    visibleBarCandidateRevision = cs.engineRevision
                    visibleBarUsesExpanded = expandedDataMode
                }
            },
            onVisibleAssociationsChanged = { visibleBarAssociations = it },
            onReorderToolbar = if (inlineEditor.active) null else callbacks.onUpdateToolbarButtons,
            // 点最左那格已画的笔画：清空笔画，候选回到完整列表。
            onStrokeLabelClick = {
                toolbarFeedback()
                sources.clearCandidateStroke()
            },
            onCancelInput = {
                if (sources.sentence.applyingState.value && sentenceEdit?.t9SameReading == true) return@CandidateBarCallbacks
                if (cs.isDeletionRecovery && cs.deletionRecovery !== candidateState.value.associationCandidates) return@CandidateBarCallbacks
                // 正在按笔画筛：这一格先清笔画（和上游 1.16.13 一样），清完再按一次才清编码。
                if (strokeActive) { sources.clearCandidateStroke(); return@CandidateBarCallbacks }
                if (sentenceEdit != null) {
                    closeSentenceEdit()
                    viewModel.setCandidatePageExpanded(false)
                    return@CandidateBarCallbacks
                }
                closePreeditEditor()
                toolbarFeedback()
                viewModel.setCandidatePageExpanded(false)
                // 有手写候选时这格清手写、纯联想时只关联想、其余清编码，归谁只看 [candidateCancelAction]。
                // 手写页与键盘手写在这里都一样：清掉没确认的手写，留在原页（退出在 onBack）。
                when (candidateCancelAction(showHandwritingCandidates, candidateBarState,
                    cs.pendingEnglishText.isNotEmpty(), callbacks.onClearAssociation != null)) {
                    CandidateCancelAction.CLEAR_HANDWRITING -> clearHandwriting()
                    CandidateCancelAction.CLEAR_ASSOCIATION -> callbacks.onClearAssociation?.invoke()
                    CandidateCancelAction.CLEAR_COMPOSITION -> callbacks.onKeyPress("clear_composition", false)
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
                val global = !showHandwritingCandidates && expandedDataMode && !cs.showsCalculator
                // 单字/笔画筛选后的栏内位置要先还原成所见列表的全局或原页位置，再核对这一个词。
                val original = if (global) railExpanded.getOrNull(index)?.first ?: return@select
                    else strokeBarFilter?.getOrNull(index) ?: index
                val selected = if (showHandwritingCandidates || callbacks.isCandidateSnapshotCurrent(cs)) original
                    else callbacks.updatedTapIndex(cs, original, global) ?: return@select
                closePreeditEditor()
                if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                    selectHandwriting(index)
                } else if (global) {
                    callbacks.onGlobalCandidateSelect?.invoke(selected)
                } else {
                    callbacks.onCandidateSelect(selected)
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
                    val first = barIndex == 0
                    val parts = sentenceParts(callbacks, cs, word, first = first, state.inputProfile, inputPreferences.sentenceDragEdit)
                    // 九键长按首选：多一排首选里的字，点一个字换同音字；表情候选多一排肤色。
                    val swap = if (glossSwap) null else t9SameReadingSwap(callbacks, cs, word, first, state.inputProfile,
                        state.isAsciiMode) { start, end -> openT9SameReading(start, end, cs) }
                    val tones = emojiTones(callbacks, cs, word, state.inputProfile) { toned ->
                        if (callbacks.isCandidateSnapshotCurrent(cs)) callbacks.onEmojiCandidateTone?.invoke(
                            railEntry?.first ?: barIndex, railEntry != null, word, toned)
                    }
                    deletePending = DeletePendingWord(word, pin = pinChoice(callbacks, cs, word), parts = parts,
                        swap = swap, tones = tones) {
                        if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                        if (railEntry != null) {
                            callbacks.onGlobalCandidateDelete?.invoke(railEntry.first)
                        } else {
                            callbacks.onCandidateDelete?.invoke(barIndex)
                        }
                    }
                }
            },
            // 长按联想词「不再推荐」：两个回调都到位才有这个入口，缺一个就退回栏里的「只吸收长按」。
            // 不是联想那一排的时候（句内编辑拆出来的词、手写候选、滑行预览）不给：那些词不属于这个上文的联想。
            onAssociationLongPress = callbacks.associationBlockContext?.let { blockContext ->
                callbacks.onAssociationBlock?.let { onBlock ->
                    { index: Int ->
                        val barWord = when {
                            sentenceEdit != null || showHandwritingCandidates ||
                                liveGlide != null || englishGlide != null -> null
                            // 笔画筛过之后栏里的位置不是引擎那份的序号：和上面选联想同一道换算。
                            strokeAssociationFilter != null ->
                                strokeAssociationFilter.getOrNull(index)?.let { cs.associationCandidates.getOrNull(it) }
                            // 打英文时栏里第一个是已打的原词，后面的才是联想。
                            cs.showsTypedEnglishWord ->
                                if (index == 0) cs.pendingEnglishText else cs.associationCandidates.getOrNull(index - 1)
                            else -> cs.associationCandidates.getOrNull(index)
                        }
                        val word = barWord?.takeIf { it.isNotEmpty() }
                        val context = word?.let(blockContext)
                        if (word != null && context != null) {
                            // 复用长按候选那套确认覆盖层与状态机：同一个 deletePending，同一个卡片，只是文案不同。
                            deletePending = DeletePendingWord(
                                word = word,
                                message = "以后说完「$context」，不再推荐「$word」？",
                                title = "不再推荐",
                                confirmLabel = "不再推荐",
                                onConfirm = { onBlock(word) },
                            )
                        }
                    }
                }
            },
            // 改词时重新拖选只在首选上标出范围，松手才换段；不去动输入框里的预览。
            onSentenceSelectionChange = { start, end -> if (sentenceEdit == null) updateSentenceDrag(start, end, cs.engineRevision) },
            onSentenceSelectionEnd = { if (sentenceEdit == null) endSentenceDrag() },
            // 全拼、双拼、14 键、自建布局与九键：按住首选整句往上滑选字，单字走句内改，多字在九键按首选拖另一段重选。
            allowSingleCharacterEdit = usesSentenceDragEdit(state.inputProfile) || usesT9DragReselect(state.inputProfile),
            // #860 改词时选错了位置：不用先退出，直接在首选上长按拖另一段。
            onSentenceSelection = if (sentenceEdit != null && sentenceEdit?.t9SameReading == false) { start, end ->
                sources.sentence.reselect(start, end, callbacks, viewModel)
            } else if (sentenceEdit == null && !showHandwritingCandidates && !glossSwap &&
                !state.isAsciiMode && (usesSentenceDragEdit(state.inputProfile) ||
                    (usesT9DragReselect(state.inputProfile) && callbacks.onReselectSentenceRange != null)) &&
                strokeKeepsFirstCandidate && !expandedDataMode &&
                sentenceDragApplies(cs.candidates.firstOrNull(), inputPreferences.sentenceDragEdit)) { start, end ->
                // 按字数不按 UTF-16 长度：补充平面的生僻字（𠮷）占两个 char，仍是一个字，走单字改。
                if (usesT9DragReselect(state.inputProfile) && spansSeveralCharacters(cs.candidates.firstOrNull(), start, end)) {
                    val sentence = cs.candidates.firstOrNull()
                    if (sentence != null && callbacks.isCandidateSnapshotCurrent(cs))
                        callbacks.onReselectSentenceRange?.invoke(sentence, start, end)
                } else openT9SameReading(start, end, cs)
            } else null,
            onClearAssociation = {
                toolbarFeedback()
                // 手写候选走候选态，那格键归取消键（见 onCancelInput），走不到这里。
                callbacks.onClearAssociation?.invoke()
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
                // 栏里的位置要换算回引擎序号：筛过之后两者不再一一对应，找不到就按原序号走。
                callbacks.onAssociationSelect?.invoke(strokeAssociationFilter?.getOrNull(index) ?: index)
                // 展开着点栏里的联想和点展开页里的一样：上屏后收起。
                if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
            },
        )),
        inlineSuggestions = if (barPage is KeyboardPage.Overlay) emptyList<Any>() else inlineSuggestions,
        showPreeditPreview = preeditEditSession == null,
        inlinePreeditEditor = drawPreeditEditor,
        floatingPreeditEditor = drawFloatingPreeditEditor,
        onEditPreedit = if (liveGlide == null && englishGlide == null && glideCandidatePreview.value.isEmpty() && !state.isAsciiMode && !isHandwritingPage &&
            // 手写时候选栏里那串是「已经写出的字」，不是编码，点开拼音编辑条改它没有意义。
            !showHandwritingCandidates &&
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
    onSideControlsPositioned: (List<android.graphics.Rect>) -> Unit = {},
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
    /**
     * 长按档振动钩子（菜单里直接编辑抓起按钮时用），与 [onHapticFeedback] 走同一个宿主实现；
     * 为空时退回 [onHapticFeedback]，预览或不传的调用点行为与原来一致。
     */
    onLongPressHaptic: (() -> Unit)? = null,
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
    /** 为上边沿超界贴纸在卡片顶部预留的透明高度（dp，Cj KeyboardView 253–254）；固定模式下已算进窗口高度，不进避让与触摸区。 */
    topOverhangDp: Int = 0,
    /** 屏幕键盘的临时提示要画在卡片上沿之外那条带里（不占候选栏）；Service 据此临时加高顶部探出带。 */
    onTopNoticeBandNeeded: (Boolean) -> Unit = {},
    /** 提示条本体在窗口里的矩形：显示期间并进输入法可点区，消失传 null。 */
    onTopNoticeBounds: (android.graphics.Rect?) -> Unit = {},
    /** 当前模式能不能在卡片上沿之外留出提示带（Service 按自己那组模式条件算，与窗口加高同一判断）。 */
    topNoticeOverhangAllowed: Boolean = false,
    /** IME 窗口在屏期间；悬浮语音小键盘的拖杆闲置自动隐藏据此判定（Cj KeyboardView 249）。 */
    windowShown: Boolean = true,
) {
    com.kingzcheung.xime.perf.PerfProbe.recompose(com.kingzcheung.xime.perf.PerfProbe.RECOMPOSE_KEYBOARD)
    LaunchedEffect(Unit) { com.kingzcheung.xime.perf.PerfProbe.onKeyboardShowEnd() }
    if (onFloatingLockPositioned != null) {
        LaunchedEffect(onFloatingLockPositioned) { onFloatingLockPositioned(null) }
    }
    // Docking defaults also depend on reloaded gaps when the visible size stays unchanged.
    val keysCfgVersion by KeysConfigHelper.configVersion.collectAsStateWithLifecycle()
    val pageKeyboardLayoutState = viewModel.keyboardState.collectAsStateWithLifecycle()
    val pageKeyboardState by pageKeyboardLayoutState
    // The host publishes language and scheme together. Navigation can still carry the previous
    // letter keyboard for a frame after a switch. Use the host for both key routing and rendering.
    val hostLetterLayout = inputSessionManagedByHost && state.currentSchemaId.isNotEmpty() &&
        (pageKeyboardState == KeyboardLayoutState.English || pageKeyboardState == KeyboardLayoutState.Chinese)
    val keyboardState = if (previewLetterLayout || hostLetterLayout) initialKeyboardLayoutState(state.isAsciiMode, state.currentSchemaId) else pageKeyboardState
    val pickedKaomoji = remember(state.inputSessionId) { ArrayDeque<String>() }
    val sessionPageState = viewModel.page.collectAsStateWithLifecycle()
    val sessionPage by sessionPageState
    val page = if (previewLetterLayout) KeyboardPage.Main(MainType.FULL) else sessionPage
    val underlyingPage = page.underlyingPage()
    val overlayVisibility = remember { MutableTransitionState(false) }
    overlayVisibility.targetState = page is KeyboardPage.Overlay
    val overlayVisible = overlayVisibility.currentState || overlayVisibility.targetState || !overlayVisibility.isIdle
    // The same host also retains the toolbar and panel throughout the closing animation.
    val retainedOverlayState = remember { mutableStateOf<KeyboardPage.Overlay?>(null) }
    var retainedOverlay by retainedOverlayState
    (page as? KeyboardPage.Overlay)?.let { if (retainedOverlay != it) retainedOverlay = it }
    val textLayout by viewModel.lastMainLayout.collectAsStateWithLifecycle()
    val candidatePageExpandedState = viewModel.candidatePageExpanded.collectAsStateWithLifecycle()
    val candidatePageExpanded by candidatePageExpandedState
    val candidatePageOpeningState = remember { mutableIntStateOf(0) }
    val candidateStripExtendedState = viewModel.candidateStripExtended.collectAsStateWithLifecycle()
    // 符号页与数字页同属键盘页：直接换页，不走工具覆盖层的揭幕动画，也不在动画期间吞掉点击。
    val symbolPageSwap = ((page as? KeyboardPage.Overlay) ?: retainedOverlay)?.route is OverlayRoute.Symbol
    val overlayReveal = rememberKeyboardPanelRevealState(page is KeyboardPage.Overlay, overlayVisibility,
        instant = symbolPageSwap)
    val candidateReveal = rememberKeyboardPanelRevealState(candidatePageExpanded)
    val singleCharFilterState = viewModel.singleCharFilter.collectAsStateWithLifecycle()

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

    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    val customKeyStyle = com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig()
    LaunchedEffect(state.currentSchemaId, keysCfgVersion, customKeyStyle.isActive, customKeyStyle.typography) {
        val typo = customKeyStyle.activeTypography()
        val binding = if (state.currentSchemaId.isNotEmpty()) {
            KeysConfigHelper.getSchemaFontBinding(state.currentSchemaId)
        } else null
        AppFonts.syncEffectiveFontsAsync(
            schemaId = state.currentSchemaId,
            binding = binding,
            keyFontFile = typo.resolvedKeyFont(),
            candidateFontFile = typo.resolvedCandidateFont(),
            commentFontFile = typo.resolvedCommentFont(),
            keyLabelFontFile = typo.resolvedKeyLabelFont(),
        )
    }
    val customPalette = customKeyStyle.paletteFor(state.isDarkTheme)
    val palette = studioSkinPalette(
        com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(state.themeId, state.isDarkTheme),
        customPalette,
    )
    val keyboardBgColor = palette.background
    val keyTextColor = palette.text
    val accentColor = palette.accent
    val themeScheme = KeyboardThemes.getRenderingScheme(state.themeId)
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
    // 屏幕键盘的临时提示（忘记撤销、语音出错、整句模型未装好）统一走同一个出口，画在卡片上沿之外那条带里，
    // 候选栏不再被盖住；带的高度由 Service 按需要临时加上。
    val sentenceModelNoticeState = remember { mutableStateOf<String?>(null) }
    val topNotice = resolveKeyboardTopNotice(
        voiceNotice = state.voiceNotice,
        forgetUndoMessage = state.forgetUndoMessage,
        sentenceModelNotice = sentenceModelNoticeState.value,
        canUndoForget = com.kingzcheung.xime.service.CandidateForgetUndo.canUndo.value,
        onUndoForget = callbacks.onUndoForget,
        onDismissForgetUndo = callbacks.onDismissForgetUndo,
        onDismissVoiceNotice = callbacks.onDismissVoiceNotice,
        onSentenceModelClick = {
            keyboardContext.startActivity(com.kingzcheung.xime.service.settingsActivityIntent(
                keyboardContext, com.kingzcheung.xime.ui.settings.SettingsRoutes.ModelLocal))
        },
    )
    val topNoticeBandAllowed = topNoticeOverhangAllowed && !state.handwritingExpanded && !resizeActive &&
        !inSettingsPreview && !state.isFloatingVoicePad
    val wantTopNoticeBand = topNotice != null && topNoticeBandAllowed
    val reportTopNoticeBand by rememberUpdatedState(onTopNoticeBandNeeded)
    SideEffect { reportTopNoticeBand(wantTopNoticeBand) }
    DisposableEffect(Unit) { onDispose { reportTopNoticeBand(false) } }
    // 带还没长出来（Service 下一帧才加高）时先不画，旧覆盖层已让位，最多空一帧。
    val showTopNoticeInBand = wantTopNoticeBand && topOverhangDp >= KEYBOARD_TOP_NOTICE_BAND_DP
    val opacityEditingState = remember(resizeActive) { mutableStateOf(false) }
    val resizeControlDensity = LocalDensity.current
    val storedInputPreferences = rememberKeyboardInputPreferences(state.isDarkTheme)
    // 手机竖屏、屏幕太窄时分体自动用完整键盘：整个键盘（字母区、中缝、调节框）都按不分体排；
    // 转到够宽的方向、折叠屏展开（窗口跨折痕）再分开。存着的「分体键盘」不改。读折痕：开合时跟着重组。
    val splitFitsScreen = SplitKeyboardGeometry.fitsScreen(LocalConfiguration.current, KeyboardFoldState.fold)
    // 键上滑动按键盘选（他 12-13）：屏幕上是哪类键盘就只留那类键盘选的一种，下面所有按键代码读这一份（见 KeySlides）。
    // 数字、符号页、注音、假名、笔画键盘为 null：键上滑行、笔画筛选、键盘手写都关，角标照存着的方式。
    val slideKeyboard = SlideKeyboard.of(state.inputProfile, state.isAsciiMode, keyboardState.isFullKeyboard)
    // 空格上的布局名换布局后淡出（他 12-13）：开关和布局矩阵都在这里定，空格键只看合出来的一个值。
    val spaceNameFade = storedInputPreferences.spaceNameFade && com.kingzcheung.xime.settings.LayoutFeatures.supports(
        com.kingzcheung.xime.settings.LayoutFeature.SPACE_NAME_FADE, state.inputProfile)
    val inputPreferences = remember(storedInputPreferences, splitFitsScreen, slideKeyboard, spaceNameFade) {
        val base = if (storedInputPreferences.splitKeyboardEnabled && !splitFitsScreen)
            storedInputPreferences.copy(layout = storedInputPreferences.layout.copy(splitKeyboardEnabled = false))
        else storedInputPreferences
        base.forSlideKeyboard(slideKeyboard).copy(slideView = true, spaceNameFade = spaceNameFade)
    }
    // 「ing 放在 Shift 键上」与「中排显示分号键」决定 26 键第二排补不补分号键；只由输入法自己的键盘交给 KeysConfigHelper（设置页的预览不改它）。
    LaunchedEffect(inputPreferences.doublePinyinSemicolonOnShift, inputPreferences.qwertySemicolonKey) {
        com.kingzcheung.xime.settings.KeysConfigHelper.setSemicolonOnShift(inputPreferences.doublePinyinSemicolonOnShift)
        com.kingzcheung.xime.settings.KeysConfigHelper.setQwertySemicolonKey(inputPreferences.qwertySemicolonKey)
    }
    // 英文长按弹出哪些分类（他 12-14）：同上，只由输入法自己的键盘交给 KeysConfigHelper，长按列表在那里按分类排。
    LaunchedEffect(inputPreferences.englishLongPress) {
        com.kingzcheung.xime.settings.KeysConfigHelper.setEnglishLongPress(inputPreferences.englishLongPress)
    }
    // 分体中缝：服务提供同一份测量，触摸区与玻璃模糊也据此避开中缝。
    val splitKeyboardGap = LocalSplitKeyboardGap.current ?: remember { SplitKeyboardGap() }
    val splitGapPreview = remember(resizeActive) { mutableStateOf<Float?>(null) }
    // 外侧边（dp）：调节中的预览；负数是「重置」回自动。
    val splitOuterPreview = remember(resizeActive) { mutableStateOf<Float?>(null) }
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
    // 动态背景：背景图换到最底下单独一层（KeyboardBackgroundMotionLayer），每帧只动这一层；面板或展开候选盖住键盘时钟停。
    val backgroundMotion = com.kingzcheung.xime.ui.theme.LocalKeyboardBackgroundMotion.current
        ?.takeIf { !state.handwritingExpanded }
    val backgroundImageSlot = remember(backgroundMotion != null) {
        if (backgroundMotion != null) com.kingzcheung.xime.ui.theme.BackgroundImageSlot() else null
    }
    if (backgroundMotion != null) SideEffect { backgroundMotion.covered = candidatePageExpanded || overlayVisible }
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
    // 设置里「在菜单里直接编辑」关着时，菜单右上角不出编辑按钮、菜单里照旧有「排列」卡片，和以前一样；编辑中被关掉就放弃这次编辑。
    val inlineEditingEnabled = rememberInlineQuickActionEditing()
    // 「点此编辑」（前三次打开菜单）与「点此保存」（进入编辑后一秒）两种提示的状态与时序。
    val inlineHints = rememberInlineQuickActionHintState(
        state.inputSessionId,
        (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Menu,
        inlineEditor,
        inlineEditingEnabled,
        keyboardContext,
    )
    LaunchedEffect(inlineEditingEnabled) { if (!inlineEditingEnabled && inlineEditor.active) inlineEditor.cancel() }
    LaunchedEffect(page) {
        if ((page as? KeyboardPage.Overlay)?.route != OverlayRoute.Menu && inlineEditor.active) inlineEditor.cancel()
    }
    val punctuationFull = !state.isAsciiMode && !state.inputProfile.language.typesLettersDirectly && (state.schemaSwitches.firstOrNull { it.name == "full_shape" }?.currentIndex?.let { it == 1 }
        ?: SettingsPreferences.punctuationFullWidth(androidx.compose.ui.platform.LocalContext.current))
    // 打开了「跟随全角半角」的字母键角标按它换写法（KeysConfigHelper.getKeyGesture）；在画键之前更新。
    com.kingzcheung.xime.settings.KeysConfigHelper.cornerFullWidth = punctuationFull
    // 按住空格说话滑到右上角锁定：空格和键区右上角浮出的锁按钮共用这一份状态（SpaceVoiceLock）。
    val spaceVoiceLock = remember { SpaceVoiceLockState() }
    // 工具栏剪贴板图标的当前位置与它的一次性长按提示：图标真画出来了才知道锚到哪儿，也才提示。
    val toolbarClipboardBoundsState = remember { mutableStateOf(Rect.Zero) }
    var toolbarClipboardBounds by toolbarClipboardBoundsState
    val toolbarClipboardHintState = remember { mutableStateOf<String?>(null) }
    val reportToolbarBounds: (String, Rect) -> Unit = { id, rect ->
        if (id == ToolbarButton.CLIPBOARD.id && toolbarClipboardBounds != rect) toolbarClipboardBounds = rect
    }
    // 数字行绑定的工具栏/插件功能要调到场景里才算得出的 quickAction：场景每帧把当前实现填进来（同 Cj toolbarActionInvoker）。
    // 在 provider 之前取：下面 LocalKeyboardInputActions 的作用域回调里就引用了它。
    val toolbarActionInvoker = remember { arrayOfNulls<(String) -> Unit>(1) }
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
        LocalSplitOuterPreview provides splitOuterPreview.takeIf { resizeActive },
        LocalSplitJoinMotion provides if (resizeActive) remember(state.isFloatingMode, screenW, screenH) {
            SplitJoinMotion()
        } else null,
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
        LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides customKeyStyle,
        com.kingzcheung.xime.settings.LocalKeyCustomStyleDark provides customKeyStyle.effectiveSkinDark(state.isDarkTheme),
        com.kingzcheung.xime.ui.theme.LocalKeyboardPalette provides palette,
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
            (page is KeyboardPage.Main && page.type == MainType.HANDWRITING) || !inputPreferences.swipeDistanceDelete },
        LocalDeleteHold provides callbacks.startDeleteHold,
        LocalEnterKeyColors provides KeyboardKeyColors(palette.enter, specialKeyTextColor),
        LocalFunctionKeyColors provides KeyboardKeyColors(specialKeyBgColor, specialKeyTextColor),
        LocalKeyboardInputActions provides KeyboardInputActions(
            englishLetters = state.isAsciiMode,
            onLetterSwipeAction = { action ->
                when {
                    action.startsWith("text:") -> callbacks.onCommitText?.invoke(action.removePrefix("text:"))
                    action == "clipboard" -> viewModel.showOverlay(OverlayRoute.Clipboard(0))
                    action == "hide_keyboard" -> {
                        callbacks.onHideKeyboard?.invoke()
                        viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
                    }
                    action == "expand_candidates" -> {
                        val cs = candidateState.value
                        if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                        else if (cs.candidates.isNotEmpty() || cs.associationCandidates.isNotEmpty()) {
                            viewModel.setCandidatePageExpanded(true)
                            if (cs.candidates.isNotEmpty()) callbacks.onRequestExpandedCandidates?.invoke()
                        }
                    }
                    action == ToolbarButton.RADICAL_LOOKUP.id -> callbacks.onRadicalLookupToggle?.invoke()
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
            onToolbarAction = { id -> toolbarActionInvoker[0]?.invoke(id) },
            onLaunchApp = { pkg, label ->
                com.kingzcheung.xime.settings.NumberRowBindings.launchCustomApp(keyboardContext, pkg, label)
            },
            isVoiceMode = state.isVoiceMode,
            voiceSticky = state.voiceSticky,
        ),
    ) {
    // 留白快捷按钮在屏幕上的位置（root 坐标）：用来判断按钮是否真的画出来、提示气泡锚到哪儿。
    val bottomLiftLeftBoundsState = remember { mutableStateOf(Rect.Zero) }
    var bottomLiftLeftBounds by bottomLiftLeftBoundsState
    val bottomLiftRightBoundsState = remember { mutableStateOf(Rect.Zero) }
    var bottomLiftRightBounds by bottomLiftRightBoundsState
    val bottomLiftHintHostBoundsState = remember { mutableStateOf(Rect.Zero) }
    val bottomLiftLeftHintState = remember { mutableStateOf<String?>(null) }
    var bottomLiftLeftHint by bottomLiftLeftHintState
    val bottomLiftRightHintState = remember { mutableStateOf<String?>(null) }
    var bottomLiftRightHint by bottomLiftRightHintState
    // 界面块整块搬进 [KeyboardViewSceneContent]：引用不变的对象装一次，块里不再逐层捕获几十个局部变量。
    val scene = KeyboardViewScene(
        viewModel = viewModel,
        state = state,
        callbacks = callbacks,
        inlineSuggestions = inlineSuggestions,
        resizeOverlay = resizeOverlay,
        candidateState = candidateState,
        predictionTransition = predictionTransition,
        glideCandidatePreview = glideCandidatePreview,
        glideRimePreview = glideRimePreview,
        glideEnglishPreview = glideEnglishPreview,
        voiceAmplitudeState = voiceAmplitudeState,
        voiceSpectrumState = voiceSpectrumState,
        hardwareCandidateHighlight = hardwareCandidateHighlight,
        hardwareKeyboardConnected = hardwareKeyboardConnected,
        onPreviewArrangePositioned = onPreviewArrangePositioned,
        onHapticFeedback = onHapticFeedback,
        onLongPressHaptic = onLongPressHaptic,
        previewLetterLayout = previewLetterLayout,
        inputSessionManagedByHost = inputSessionManagedByHost,
        pageKeyboardLayoutState = pageKeyboardLayoutState,
        sessionPageState = sessionPageState,
        overlayVisibility = overlayVisibility,
        retainedOverlayState = retainedOverlayState,
        candidatePageExpandedState = candidatePageExpandedState,
        candidatePageOpeningState = candidatePageOpeningState,
        candidateStripExtendedState = candidateStripExtendedState,
        singleCharFilterState = singleCharFilterState,
        inlineHintState = inlineHints,
        toolbarClipboardBoundsState = toolbarClipboardBoundsState,
        toolbarClipboardHintState = toolbarClipboardHintState,
        bottomLiftLeftBoundsState = bottomLiftLeftBoundsState,
        bottomLiftRightBoundsState = bottomLiftRightBoundsState,
        bottomLiftHintHostBoundsState = bottomLiftHintHostBoundsState,
        bottomLiftLeftHintState = bottomLiftLeftHintState,
        bottomLiftRightHintState = bottomLiftRightHintState,
        pickedKaomoji = pickedKaomoji,
        overlayReveal = overlayReveal,
        candidateReveal = candidateReveal,
        t9Controller = t9Controller,
        inputPreferences = inputPreferences,
        splitKeyboardGap = splitKeyboardGap,
        backgroundImageSlot = backgroundImageSlot,
        inlineEditor = inlineEditor,
        inlineEditingEnabled = inlineEditingEnabled,
        spaceVoiceLock = spaceVoiceLock,
        topOverhangDp = topOverhangDp,
        topNoticeBandAllowed = topNoticeBandAllowed,
        toolbarActionInvoker = toolbarActionInvoker,
    )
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

    // 上边沿探出的贴纸（Cj KeyboardView 1058–1086）：只在主键盘页、非手写、非调节/预览、无面板盖着时出超界带；
    // behindKeys 的探出部分画在卡片后面，其余画在卡片前面。
    val overhangStickers = if (!state.handwritingExpanded && !resizeActive && !inSettingsPreview &&
        !candidatePageExpanded && !overlayVisible && page is KeyboardPage.Main && topOverhangDp > 0)
        customKeyStyle.activeStickers().filter { it.allowTopOverhang } else emptyList()
    val behindOverhangStickers = overhangStickers.filter { it.behindKeys }
    val frontOverhangStickers = overhangStickers.filter { !it.behindKeys }

    // 带侧栏外框的自定义布局（ClearFlow）：悬浮四角缩放与调节框都按模板 8 × 5 外框口径算，不分体。
    val railCustom = remember(keysCfgVersion, state.currentSchemaId, state.isAsciiMode) {
        KeysConfigHelper.letterLayout(state.currentSchemaId, state.isAsciiMode)?.takeIf { it.frame.hasSideRails }
    }

    if (state.isFloatingVoicePad) {
        FloatingVoicePad(
            isVoiceMode = state.isVoiceMode,
            windowShown = windowShown,
            awakeSessionId = state.inputSessionId,
            voiceContinuousSession = state.voiceContinuousSession,
            voiceRecognitionState = state.voiceRecognitionState,
            voiceAmplitudeProvider = { voiceAmplitudeState.value },
            voiceNotice = state.voiceNotice,
            enterKeyText = state.enterKeyText,
            isDarkTheme = state.isDarkTheme,
            keyboardBackground = themeScheme.keyboardBackground,
            cardBgColor = keyboardBgColor,
            keyBgColor = palette.key,
            specialKeyBgColor = specialKeyBgColor,
            enterKeyBgColor = palette.enter,
            keyTextColor = keyTextColor,
            specialKeyTextColor = specialKeyTextColor,
            accentColor = accentColor,
            minBottomDp = state.floatingMinOffsetY,
            onKeyPress = { key -> callbacks.onKeyPress(key, false) },
            onKeyPressDown = { key -> callbacks.onKeyPressDown?.invoke(key) },
            onKeyPressRelease = { key -> callbacks.onKeyRelease?.invoke(key) },
            onVoiceSend = {
                callbacks.onToolbarEditingAction?.invoke("send")
                    ?: callbacks.onKeyPress("enter", false)
            },
            onNewline = {
                callbacks.onToolbarEditingAction?.invoke("newline")
                    ?: callbacks.onCommitText?.invoke("\n")
            },
            onCommitText = { text -> callbacks.onCommitText?.invoke(text) },
            onVoiceStickyToggle = { callbacks.onVoiceStickyToggle?.invoke() },
            onVoiceHoldStart = { callbacks.onVoiceHoldStart?.invoke() },
            onVoiceHoldEnd = { autoSend ->
                callbacks.onVoiceHoldEndAutoSend?.invoke(autoSend)
                    ?: callbacks.onVoiceHoldEnd?.invoke()
            },
            onVoiceHoldCancel = { callbacks.onVoiceHoldCancel?.invoke() },
            onVoiceContinuousToggle = {
                callbacks.onFloatingVoicePadContinuousToggle?.invoke()
                    ?: callbacks.onVoiceStickyToggle?.invoke()
            },
            onExitToKeyboard = { callbacks.onFloatingVoicePadChange?.invoke(false) },
            onHideKeyboard = { callbacks.onHideKeyboard?.invoke() },
            onOpenVoiceSettings = {
                val entry = com.kingzcheung.xime.ui.settings.menuSettingsEntry(
                    com.kingzcheung.xime.keyboard.ToolbarButtonItem.Builtin(com.kingzcheung.xime.keyboard.ToolbarButton.VOICE_PAD),
                )
                if (entry != null) {
                    com.kingzcheung.xime.ui.settings.SettingsSearchFocus.open(entry)
                    callbacks.onSettingsPage?.invoke(entry.target)
                } else {
                    callbacks.onSettingsPage?.invoke(com.kingzcheung.xime.ui.settings.SettingsRoutes.SpeechToText)
                }
            },
            onTouchRegionsChanged = { rects ->
                callbacks.onFloatingVoicePadTouchRegionsChanged?.invoke(rects)
            },
        )
    } else {
    // 整句模型未装好的提示在外面算（单独的组合函数，候选状态变了只重组它），算出来的字给顶部提示条统一出口。
    KeyboardSentenceModelNoticeProbe(
        candidateState = candidateState,
        inputSessionId = state.inputSessionId,
        allowed = !previewLetterLayout && onPreviewArrangePositioned == null && !state.isVoiceMode,
        keyboardContext = keyboardContext,
        out = sentenceModelNoticeState,
    )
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
        cornerResizeAspect = if (railCustom != null) KeyboardAspectLimits.RailLetters
            else KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind),
        cornerResizeHeightOnly = inputPreferences.splitKeyboardEnabled &&
            supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode),
        onCornerTap = callbacks.onKeyboardResize,
        onCornerHandlesPositioned = onCornerHandlesPositioned,
        onOneHandedSwitchSide = callbacks.onOneHandedSwitchSide,
        onOneHandedExpand = callbacks.onOneHandedExpand,
        onOneHandedResize = callbacks.onKeyboardResize,
        onOneHandedHaptic = onHapticFeedback,
        onSideControlsPositioned = onSideControlsPositioned,
        oneHandedAllowed = !state.handwritingExpanded &&
            !(inputPreferences.splitKeyboardEnabled && splitsFullWidth(state.currentSchemaId, state.isAsciiMode, state.isFloatingMode)),
        sidesFilled = inputPreferences.fillBlankAreas && !state.handwritingExpanded,
        unifiedSideBackdrop = if (!state.handwritingExpanded && backgroundMotion == null) {
            Modifier.keyboardBackground(themeScheme.keyboardBackground, state.isDarkTheme, keyboardBgColor,
                imageSlot = backgroundImageSlot)
        } else null,
        // 分体两半按屏幕对称：挖孔或横屏导航栏只在一边时，另一边也往里让同样多。
        symmetricSides = inputPreferences.splitKeyboardEnabled && !state.handwritingExpanded &&
            splitsFullWidth(state.currentSchemaId, state.isAsciiMode, state.isFloatingMode),
        // 贴纸顶部探出（Cj KeyboardView 1058–1086）：主键盘页、非手写、非调节/预览、无面板盖着时生效。
        topOverhangDp = if (state.handwritingExpanded || resizeActive || inSettingsPreview) 0 else topOverhangDp,
        behindOverhangOverlay = if (behindOverhangStickers.isEmpty()) null else
            { cardW, cardH, overhangPx ->
                StudioStickerLayer(
                    stickers = behindOverhangStickers,
                    cardWidthPx = cardW,
                    cardHeightPx = cardH,
                    topOverhangPx = overhangPx,
                    clipTopBandOnly = true,
                )
            },
        frontOverhangOverlay = if (frontOverhangStickers.isEmpty() && !showTopNoticeInBand) null else
            { cardW, cardH, overhangPx ->
                if (frontOverhangStickers.isNotEmpty()) StudioStickerLayer(
                    stickers = frontOverhangStickers,
                    cardWidthPx = cardW,
                    cardHeightPx = cardH,
                    topOverhangPx = overhangPx,
                    clipTopBandOnly = false,
                )
                if (showTopNoticeInBand) topNotice?.let { notice ->
                    KeyboardTopNoticeOverlay(
                        notice = notice,
                        keyTextColor = keyTextColor,
                        keyboardBgColor = keyboardBgColor,
                        cardWidthPx = cardW,
                        overhangPx = overhangPx,
                        onBounds = onTopNoticeBounds,
                    )
                }
            },
    ) {
        scene.KeyboardViewSceneContent(renderedBottomPaddingDp = renderedBottomPaddingDp)
    } // FloatingKeyboardContainer: resize overlay must stay outside the floating card.
    }
    resizeOverlay?.let { controls ->
        // 调节框按分体画（外侧贴边、拖中缝）：26/14 键和固定九键都是；比例上下限、正方形吸附仍只给 26/14 键按分体算。
        val splitActive = inputPreferences.splitKeyboardEnabled &&
            splitsFullWidth(state.currentSchemaId, state.isAsciiMode, state.isFloatingMode)
        val letterSplit = splitActive && supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode)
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
            aspectLimits = if (railCustom != null) KeyboardAspectLimits.RailLetters
                else KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind, letterSplit, splitGapFraction),
            squareSnap = (railCustom?.let { KeyboardSquareSnap.forCustomLayout(it.frame,
                    wideKeys = inputPreferences.wideKeys, numberRow = inputPreferences.numberRow,
                    numberRowFullHeight = inputPreferences.numberRowFullHeight) }
                ?: KeyboardSquareSnap.forLayout(state.inputProfile.layout.kind, letterSplit, splitGapFraction,
                    inputPreferences.wideKeys, numberRow = inputPreferences.numberRow,
                    numberRowFullHeight = inputPreferences.numberRowFullHeight))
                ?.copy(candidateZoom = candidateTextZoom(rememberCandidateTextSize())),
            splitGapFraction = splitGapSetting,
            splitPitchDp = splitPitchDp,
            onSplitGapChange = { splitGapPreview.value = it },
            onSplitGapCommit = {
                splitGapPreview.value?.let { SettingsPreferences.setSplitGapFraction(splitContext, splitLandscape, it) }
                splitOuterPreview.value?.let { SettingsPreferences.setSplitOuterDp(splitContext, splitLandscape, it) }
            },
            splitOuterDp = splitOuterSetting(splitOuterPreview.value,
                if (splitLandscape) inputPreferences.splitOuterLandscape else inputPreferences.splitOuterPortrait),
            onSplitOuterChange = { splitOuterPreview.value = it },
            rotation = if (state.isFloatingMode) resizeRotation else null,
            nonSplitRect = nonSplitPreviewRect,
            controls = controls,
        )
    }
}
}
}

/**
 * 键盘主视图界面块用到的引用。界面块整块搬进 [KeyboardViewScene]，这些对象引用在组合期内不变，
 * 装在一起带一个参数进去，不必每个都占一个参数位。
 */
@Stable
private class KeyboardViewScene(
    val viewModel: KeyboardViewModel,
    val state: KeyboardUiState,
    val callbacks: KeyboardCallbacks,
    val inlineSuggestions: List<*>,
    val resizeOverlay: (@Composable () -> Unit)?,
    val candidateState: State<CandidateState>,
    val predictionTransition: kotlinx.coroutines.flow.StateFlow<Boolean>?,
    val glideCandidatePreview: State<String>,
    val glideRimePreview: State<RimeProcessResult?>,
    val glideEnglishPreview: State<GlideEnglishPreview?>,
    val voiceAmplitudeState: State<Float>,
    val voiceSpectrumState: State<FloatArray>,
    val hardwareCandidateHighlight: Int?,
    val hardwareKeyboardConnected: Boolean,
    val onPreviewArrangePositioned: ((android.graphics.Rect) -> Unit)?,
    val onHapticFeedback: (() -> Unit)?,
    val onLongPressHaptic: (() -> Unit)?,
    val previewLetterLayout: Boolean,
    val inputSessionManagedByHost: Boolean,
    private val pageKeyboardLayoutState: State<KeyboardLayoutState>,
    private val sessionPageState: State<KeyboardPage>,
    val overlayVisibility: MutableTransitionState<Boolean>,
    private val retainedOverlayState: MutableState<KeyboardPage.Overlay?>,
    val candidatePageExpandedState: State<Boolean>,
    val candidatePageOpeningState: MutableIntState,
    val candidateStripExtendedState: State<Boolean>,
    val singleCharFilterState: State<Boolean>,
    private val inlineHintState: InlineQuickActionHintState,
    private val toolbarClipboardBoundsState: MutableState<Rect>,
    private val toolbarClipboardHintState: MutableState<String?>,
    private val bottomLiftLeftBoundsState: MutableState<Rect>,
    private val bottomLiftRightBoundsState: MutableState<Rect>,
    private val bottomLiftHintHostBoundsState: MutableState<Rect>,
    private val bottomLiftLeftHintState: MutableState<String?>,
    private val bottomLiftRightHintState: MutableState<String?>,
    val pickedKaomoji: ArrayDeque<String>,
    val overlayReveal: KeyboardPanelRevealState,
    val candidateReveal: KeyboardPanelRevealState,
    val t9Controller: T9InputController,
    val inputPreferences: KeyboardInputPreferences,
    val splitKeyboardGap: SplitKeyboardGap,
    val backgroundImageSlot: com.kingzcheung.xime.ui.theme.BackgroundImageSlot?,
    val inlineEditor: InlineQuickActionEditor,
    val inlineEditingEnabled: Boolean,
    val spaceVoiceLock: SpaceVoiceLockState,
    /** 为上边沿超界贴纸在卡片顶部预留的透明高度（dp），贴纸层按它算超界带。 */
    val topOverhangDp: Int,
    /** 顶部提示改画在卡片上沿之外那条带里：场景里那几条旧的覆盖层都要让位，不再盖候选栏。 */
    val topNoticeBandAllowed: Boolean,
    /** 场景里算出的 toolbar / 插件按钮动作执行器，供数字行绑定调用。 */
    val toolbarActionInvoker: Array<((String) -> Unit)?>,
) {
    val pageKeyboardState by pageKeyboardLayoutState
    val sessionPage by sessionPageState
    var retainedOverlay by retainedOverlayState
    val candidatePageExpanded by candidatePageExpandedState
    var candidatePageOpening by candidatePageOpeningState
    val candidateStripExtended by candidateStripExtendedState
    val singleCharFilter by singleCharFilterState
    var showInlineSaveHint: Boolean
        get() = inlineHintState.showInlineSaveHint
        set(value) { inlineHintState.showInlineSaveHint = value }
    var showInlineEditHint: Boolean
        get() = inlineHintState.showInlineEditHint
        set(value) { inlineHintState.showInlineEditHint = value }
    var showSaveHintForCurrentMenuOpen: Boolean
        get() = inlineHintState.showSaveHintForCurrentMenuOpen
        set(value) { inlineHintState.showSaveHintForCurrentMenuOpen = value }
    var toolbarClipboardBounds by toolbarClipboardBoundsState
    var toolbarClipboardHint by toolbarClipboardHintState
    var bottomLiftLeftBounds by bottomLiftLeftBoundsState
    var bottomLiftRightBounds by bottomLiftRightBoundsState
    var bottomLiftHintHostBounds by bottomLiftHintHostBoundsState
    var bottomLiftLeftHint by bottomLiftLeftHintState
    var bottomLiftRightHint by bottomLiftRightHintState
}

/**
 * 菜单面板显示的入口：菜单里直接编辑开着时不显示「排列」卡片（排列改在菜单里直接拖）。
 * 关着时「排列」一定显示：保存的菜单里有它就按原位，没有它（旧版排列页可以把它移进「不使用」）
 * 就补在末尾，否则关了直接编辑后菜单里没有任何入口能去排序。
 * 只影响显示，保存的菜单顺序不动；编辑保存时「排列」由 [InlineQuickActionEditor.finish] 的 restoreHidden 按原位放回。
 */
private fun menuPanelIds(ids: List<String>, inlineEditingEnabled: Boolean): List<String> = when {
    inlineEditingEnabled -> ids.filter { it != ToolbarButton.ARRANGE.id }
    ToolbarButton.ARRANGE.id in ids -> ids
    else -> ids + ToolbarButton.ARRANGE.id
}

/** 「点此编辑」提示已经累计显示过几次（前 3 次打开菜单各一次）。 */
private const val KEY_INLINE_EDIT_HINT_COUNT = "inline_quick_action_edit_hint_count"

/**
 * 菜单里直接编辑的两种提示（对齐 CJ 的 KeyboardHintOverlayState）：
 * 「点此编辑」在前 3 次打开菜单时指着右上角铅笔出现一秒；点铅笔进入编辑后「点此保存」在勾号旁出现一秒。
 * 提示状态按输入会话重建（同场景里其它提示状态），已提示次数存偏好，不随会话归零。
 */
private class InlineQuickActionHintState(initialEditHintShownTotal: Int) {
    var editHintShownTotal by mutableIntStateOf(initialEditHintShownTotal)
    var showSaveHintForCurrentMenuOpen by mutableStateOf(false)
    var showInlineSaveHint by mutableStateOf(false)
    var showInlineEditHint by mutableStateOf(false)
}

@Composable
private fun rememberInlineQuickActionHintState(
    inputSessionId: Long,
    menuOverlayOpen: Boolean,
    inlineEditor: InlineQuickActionEditor,
    inlineEditingEnabled: Boolean,
    context: android.content.Context,
): InlineQuickActionHintState {
    val hintPrefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    val state = remember(inputSessionId, hintPrefs) {
        InlineQuickActionHintState(initialEditHintShownTotal = hintPrefs.getInt(KEY_INLINE_EDIT_HINT_COUNT, 0))
    }
    LaunchedEffect(state.showInlineSaveHint) {
        if (state.showInlineSaveHint) {
            kotlinx.coroutines.delay(1000L)
            state.showInlineSaveHint = false
        }
    }
    LaunchedEffect(inlineEditor.active) {
        if (!inlineEditor.active) state.showInlineSaveHint = false
    }
    LaunchedEffect(menuOverlayOpen, inlineEditingEnabled) {
        if (!menuOverlayOpen) {
            state.showInlineEditHint = false
            state.showSaveHintForCurrentMenuOpen = false
            return@LaunchedEffect
        }
        // 开关关着时菜单上没有铅笔，提示也不计数，免得把三次机会白白花掉。
        if (!inlineEditor.active && inlineEditingEnabled && state.editHintShownTotal < 3) {
            val nextCount = state.editHintShownTotal + 1
            state.editHintShownTotal = nextCount
            hintPrefs.edit().putInt(KEY_INLINE_EDIT_HINT_COUNT, nextCount).apply()
            state.showSaveHintForCurrentMenuOpen = true
            state.showInlineEditHint = true
            kotlinx.coroutines.delay(1000L)
            state.showInlineEditHint = false
        } else {
            state.showInlineEditHint = false
            state.showSaveHintForCurrentMenuOpen = false
        }
    }
    return state
}

/**
 * 键盘主视图的界面块：候选栏、键盘页、工具栏、面板、覆盖层都在这一层里画。
 * 引用不变的对象从场景取，其余派生值在下面按原样重算，所以这一层不带几十个参数。
 */
@Composable
private fun KeyboardViewScene.KeyboardViewSceneContent(renderedBottomPaddingDp: Int) {
    // 可见键盘上画着语音波形/频谱（候选栏、语音键盘）：在屏期间登记为频谱消费者。
    // 没有消费者时录音线程跳过每块 FFT，只算音量（见 SpeechRecognitionManager）。
    DisposableEffect(Unit) {
        com.kingzcheung.xime.speech.SpeechRecognitionManager.acquireSpectrumConsumer()
        onDispose { com.kingzcheung.xime.speech.SpeechRecognitionManager.releaseSpectrumConsumer() }
    }
    // 界面块自己用的派生值。
    // 状态栏按钮走一次完整按键反馈，声音和振动均由用户设置控制。
    val toolbarFeedback = { callbacks.onKeyPressDown?.invoke("toolbar"); Unit }
    val hostLetterLayout = inputSessionManagedByHost && state.currentSchemaId.isNotEmpty() &&
        (pageKeyboardState == KeyboardLayoutState.English || pageKeyboardState == KeyboardLayoutState.Chinese)
    val keyboardState = if (previewLetterLayout || hostLetterLayout) initialKeyboardLayoutState(state.isAsciiMode, state.currentSchemaId) else pageKeyboardState
    // 菜单里的布局手势开关按当前这一类键盘取状态、写回，不再看任意键盘的全局开关。
    val slideKeyboard = SlideKeyboard.of(state.inputProfile, state.isAsciiMode, keyboardState.isFullKeyboard)
    val page = if (previewLetterLayout) KeyboardPage.Main(MainType.FULL) else sessionPage
    val underlyingPage = page.underlyingPage()
    val overlayVisible = overlayVisibility.currentState || overlayVisibility.targetState || !overlayVisibility.isIdle
    val symbolPageSwap = ((page as? KeyboardPage.Overlay) ?: retainedOverlay)?.route is OverlayRoute.Symbol
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val kbShadow = KeysConfigHelper.getKeyboardShadow().let { raw ->
        raw.copy(enabled = customKeyStyle.resolveKeyShadowEnabled(raw.enabled))
    }
    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    // 贴纸（Cj KeyboardView 1135–1142、5118–5125）：仅主键盘页、非手写、非调节/预览、无面板盖着时画；
    // behindKeys 在按键下方，其余在按键上方（上边沿能探出的那部分由容器超界带画在卡片之上）。
    val showStickersHere = !state.handwritingExpanded && resizeOverlay == null && onPreviewArrangePositioned == null &&
        !candidatePageExpanded && !overlayVisible && page is KeyboardPage.Main
    val stickerBottomInsetPx = with(LocalDensity.current) { renderedBottomPaddingDp.coerceAtLeast(0).dp.toPx() }
    val activeStickers = if (showStickersHere) customKeyStyle.activeStickers() else emptyList()
    val behindStickers = activeStickers.filter { it.behindKeys }
    val customPalette = customKeyStyle.paletteFor(state.isDarkTheme)
    val palette = studioSkinPalette(
        com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(state.themeId, state.isDarkTheme),
        customPalette,
    )
    val keyboardBgColor = palette.background
    val keyBgColor = palette.key
    val keyTextColor = palette.text
    val accentColor = palette.accent
    val themeScheme = KeyboardThemes.getRenderingScheme(state.themeId)
    val themeSpecialKeyColor = KeyboardThemes.getSpecialKeyColor(state.themeId, state.isDarkTheme)
    val specialKeyBgColor = palette.function
    val specialKeyTextColor = palette.functionText
    // 候选栏文字色与底色：皮肤的候选槽覆盖中性候选配色（Cj KeyboardView 4175–4182）。
    val neutralUiPalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(state.isDarkTheme)
    val candidateTextColor = customPalette.candidateTextArgb?.let(::Color) ?: neutralUiPalette.candidateText
    val candidateSelectedTextColor = customPalette.candidateSelectedTextArgb?.let(::Color) ?: neutralUiPalette.selectedText
    // 皮肤显式设的首选词色单列一份：selectedTextColor 合并了中性默认色，分不出是不是皮肤配的，而「自动」只尊重皮肤显式色。
    val candidateSkinSelectedTextColor = customPalette.candidateSelectedTextArgb?.let(::Color)
    val candidateBarBgColor = customPalette.candidateBarBgArgb?.let(::Color) ?: Color.Transparent
    val dividerColor = if (state.isDarkTheme) androidx.compose.ui.graphics.Color(0xFF3C4043) else androidx.compose.ui.graphics.Color(0xFFDADCE0)
    val screenW = LocalConfiguration.current.screenWidthDp
    val screenH = LocalConfiguration.current.screenHeightDp
    val wideFloating = !isT9Schema(state.currentSchemaId) && state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD && keyboardState !is KeyboardLayoutState.Stroke
    val keyboardContext = androidx.compose.ui.platform.LocalContext.current
    val portraitHeight = SettingsPreferences.getKeyboardHeightDp(androidx.compose.ui.platform.LocalContext.current, false)
    val cardWidthDp = state.keyboardWidthDp.takeIf { it > 0 } ?: resolvedFloatingWidth(
        screenWidth = screenW,
        screenHeight = screenH,
        height = LocalClipboardPanelExpansion.current?.collapsedHeight ?: state.keyboardHeightDp,
        portraitHeight = portraitHeight,
        wide = wideFloating,
        overrideWidth = if (state.resizePreviewWidthDp > 0) state.resizePreviewWidthDp else state.floatingWidthDp,
    )
    val resizeActive = resizeOverlay != null
    val resizeControlDensity = LocalDensity.current
    val keyboardLayerOpacity = state.keyboardOpacity
    val previewModifier = if (resizeOverlay != null && !state.isFloatingMode) Modifier.graphicsLayer {
        alpha = keyboardLayerOpacity
        compositingStrategy = CompositingStrategy.Offscreen
    } else Modifier
    val backgroundMotion = com.kingzcheung.xime.ui.theme.LocalKeyboardBackgroundMotion.current
        ?.takeIf { !state.handwritingExpanded }
    // Compose background and keys into the same layer before applying opacity.
    // 动态背景开着：键盘本体单独一层。背景每动一帧，导航条、玻璃键这些按动态背景画的地方要重画，
    // 每次都会让整个界面的根重新录一遍；不在这层里时整块键盘（每个键的底、阴影）都跟着重录（11-23 平板：每帧主线程约 10 ms）。
    // 单独一层后根只录一句「画这一层」，这层本身不动就不重录。不改样子：没有透明度、不离屏。
    val motionIsolation = if (backgroundMotion != null) Modifier.graphicsLayer() else Modifier
    val contentModifier = if (state.handwritingExpanded) previewModifier else motionIsolation.then(previewModifier)
    // 背景单独一段：悬浮时在卡片里往下画到拖动条底（bleedBottomOut/In），整张卡片一张图。
    // 皮肤键盘底色半透明时毛玻璃面板跟着该透明度走（Cj KeyboardView 4196–4198）。
    val effectiveBgFrosted = if (customPalette.keyboardBgArgb != null && inputPreferences.frostedGlass.enabled && keyboardBgColor.alpha < 0.99f) {
        inputPreferences.frostedGlass.copy(backgroundOpacity = keyboardBgColor.alpha, lightPanelCustom = true)
    } else inputPreferences.frostedGlass
    val bottomBarBgColor = customPalette.bottomBarBgArgb?.let(::Color)
    val contentPaint = if (state.handwritingExpanded) null else Modifier
        .keyboardBackground(themeScheme.keyboardBackground, state.isDarkTheme, keyboardBgColor,
            frostedGlass = effectiveBgFrosted, imageSlot = backgroundImageSlot)
        .then(if (customPalette.keyboardBgArgb != null && !inputPreferences.frostedGlass.enabled && themeScheme.keyboardBackground?.type != "image") {
            Modifier.background(keyboardBgColor)
        } else Modifier)
        // 底部留白条：皮肤设了底栏底色槽时按留白高度画一条（Cj KeyboardView 4208–4223）。
        .then(if (bottomBarBgColor != null && renderedBottomPaddingDp > 0 && !state.isFloatingMode) {
            Modifier.drawBehind {
                val stripH = (renderedBottomPaddingDp * density).coerceAtMost(size.height)
                if (stripH > 0f) {
                    drawRect(
                        color = bottomBarBgColor,
                        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - stripH),
                        size = androidx.compose.ui.geometry.Size(size.width, stripH),
                    )
                }
            }
        } else Modifier)
        .splitGapCutout(splitKeyboardGap)
    val panelMaterial = Modifier.inheritKeyboardBackground(!state.handwritingExpanded)
    // 面板透出键盘本身的背景时（玻璃，或图片、渐变主题），面板下面的按键要挖掉；见 panelSeesKeyboardBackground。
    val panelsSeeKeyboardBackground = panelSeesKeyboardBackground(inputPreferences.frostedGlass.enabled,
        themeScheme.keyboardBackground)
    // 全屏手写时表情、编辑(方向)等面板回到手写页非全屏时的大小（11-05），不再铺满整个屏幕。
    val handwritingOverlaySlot = handwritingPanelSlot(state.handwritingExpanded, state.handwritingNormalHeightDp,
        state.handwritingControlsWidthDp, state.handwritingControlsOffsetX, state.keyboardWidthDp, state.keyboardHeightDp)
        // 调节键盘时底部留白在被拖动改高度，不当移光标区。
        val bottomLiftCursorOn = inputPreferences.bottomLiftCursor && !resizeActive && !state.isFloatingMode
        val bottomLiftActionsOn = inputPreferences.bottomLiftActions && !resizeActive && !state.isFloatingMode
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
    // 外侧留白统一由键盘背景画时，卡片这层不再重复画底色（见 unifiedSideBackdrop）。
    val skipCardPaint = LocalUnifiedSideBackdropActive.current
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
        .then(if (contentPaint == null || skipCardPaint) Modifier else Modifier.bleedBottomOut(bleedPx).then(contentPaint).bleedBottomIn(bleedPx))
        .inlineQuickActionGestures(inlineEditor, onHapticFeedback, onLongPressHaptic)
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
    // 键下方的贴纸层：纯视觉、不可触摸，盖在背景之上、所有按键与面板之下。
    if (behindStickers.isNotEmpty()) {
        StudioStickerLayer(stickers = behindStickers, bottomInsetPx = stickerBottomInsetPx)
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
    // 句内编辑（拖选改局部、逐词重选）整套状态与操作，连同候选栏可见状态，收进一个载体（见 [SentenceEditState]）。
    // 收之前它们是十几个长期存活的状态加七个局部函数，在方法余下范围内都算存活值，每个都要占一个寄存器；
    // 收之后父方法里只剩 `sentence` 一个引用。各状态仍然由下面的 remember 创建，key 与创建时机一点没动，
    // 载体只是把这些对象装在一起（它本身不带状态），所以每次重组新建一份不影响任何状态的生命周期。
    val sentence = SentenceEditState(
        candidateState = candidateState,
        // 换输入会话、换方案、进出英文时会话重开；其余状态不跟这三个 key 走，各自的寿命不变。
        editState = remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) {
            mutableStateOf<com.kingzcheung.xime.service.SentenceEditSession?>(null)
        },
        codeState = remember { mutableStateOf("") },
        wordState = remember { mutableStateOf("") },
        wordCodeState = remember { mutableStateOf("") },
        confirmedState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) },
        wordsState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) },
        wordsCodeState = remember { mutableStateOf<String?>(null) },
        wordsSelectionState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) },
        optionsState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) },
        selectedState = remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) },
        choicesCodeState = remember { mutableStateOf("") },
        replaceOnTypeState = remember { mutableStateOf(false) },
        justSelectedState = remember { mutableStateOf(false) },
        requestState = remember { mutableIntStateOf(0) },
        applyingState = remember { mutableStateOf(false) },
        // 拖选范围只给拼音条读：把 State 本身交下去，拖动每换一个字只重绘拼音条，不重绘整块键盘（1.15.100 放大镜卡）。
        dragOwnerState = remember { mutableStateOf<com.kingzcheung.xime.service.SentenceEditSession?>(null) },
        dragRangeState = remember { mutableStateOf<Pair<Int, Int>?>(null) },
        dragRequestState = remember { mutableIntStateOf(0) },
        dragLoadingState = remember { mutableStateOf(false) },
        // 候选栏与展开页共用：展开页从同一版本中实际显示的候选之后接着排。
        // 几项都由候选栏写、展开页读，重开时机跟着单字筛选走，和句内编辑一包交下去。
        visibleBarCandidatesState = remember(singleCharFilter) { mutableStateOf(emptyList<String>()) },
        visibleBarAssociationsState = remember(singleCharFilter) { mutableStateOf(emptyList<String>()) },
        visibleBarCandidateRevisionState = remember(singleCharFilter) { mutableLongStateOf(Long.MIN_VALUE) },
        visibleBarUsesExpandedState = remember(singleCharFilter) { mutableStateOf(false) },
    )
    // 选词应用失败时的提示用（只在用户看得见的那一次失败里弹）。
    val sentenceContext = LocalContext.current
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
        callbacks.onExitPreeditEditor = null
        preeditFrame = null
        preeditOpening = false
        pendingPreeditMoves.clear()
        preeditRequest++
    }
    // 点 ×、返回键：引擎光标先回编码末尾（排在已按的键后面），再关。回执到时编辑条已关，不再画。
    fun exitPreeditEditor() {
        if (preeditEditSession != null) editPreedit(key = "preedit_cursor:end")
        closePreeditEditor()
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
        // 这一块在组合之外执行，读的是副作用那一刻的值，所以直接取 .value，不留委托。
        callbacks.onSentenceHorizontalDelete = if (sentence.editState.value != null) ({
            if (sentence.editState.value != null) callbacks.onPreeditKeyInput?.invoke("clear_all")
        }) else null
        callbacks.onPreeditCursorMove = { key ->
            when {
                state.quickSendFormFocused || state.toolPanelInputFocused -> false
                sentence.editState.value != null -> false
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
            sentence.editState.value != null -> ({ sentence.closeEdit(callbacks); viewModel.setCandidatePageExpanded(false) })
            preeditEditSession != null || preeditOpening -> ({ closePreeditEditor() })
            else -> null
        }
        callbacks.onExitPreeditEditor = if (sentence.editState.value == null && (preeditEditSession != null || preeditOpening))
            ({ exitPreeditEditor() }) else null
        callbacks.onPreeditKeyInput = if (sentence.editState.value != null) ({ key ->
            val owner = sentence.editState.value
            val typed = sentenceEditKey(key,
                state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 && !state.isAsciiMode)
            when {
                owner == null -> false
                sentence.applyingState.value -> true
                key == "space" || key == "enter" -> { sentence.applyEdit(false, callbacks, viewModel, sentenceContext); true }
                key == "clear_all" || key == "clear_composition" -> {
                    sentence.codeState.value = ""
                    sentence.wordState.value = ""
                    sentence.wordCodeState.value = ""
                    sentence.confirmedState.value = emptyList()
                    sentence.replaceOnTypeState.value = false
                    sentence.justSelectedState.value = false
                    sentence.previewCode(owner, callbacks)
                    sentence.refreshWords(owner, callbacks)
                    if (!callbacks.isDeleteDragging()) viewModel.setCandidatePageExpanded(false)
                    true
                }
                key == "delete" -> {
                    if ((sentence.justSelectedState.value || sentence.codeState.value.isEmpty()) &&
                        sentence.confirmedState.value.isNotEmpty()) {
                        val previous = sentence.confirmedState.value.last()
                        val prefixLength = previous.code.length
                        sentence.selectedState.value = previous.selected + sentence.selectedState.value.map {
                            it.copy(start = it.start + prefixLength, end = it.end + prefixLength)
                        }
                        sentence.codeState.value = previous.code + sentence.codeState.value
                        sentence.choicesCodeState.value = sentence.codeState.value
                        sentence.confirmedState.value = sentence.confirmedState.value.dropLast(1)
                        sentence.wordState.value = previous.text + sentence.wordState.value
                    } else {
                        sentence.codeState.value =
                            if (sentence.replaceOnTypeState.value) "" else sentence.codeState.value.dropLast(1)
                        if (sentence.codeState.value.isEmpty()) sentence.wordState.value = ""
                    }
                    sentence.justSelectedState.value = false
                    sentence.replaceOnTypeState.value = false
                    sentence.wordCodeState.value = ""
                    sentence.previewCode(owner, callbacks)
                    sentence.refreshWords(owner, callbacks)
                    if (sentence.codeState.value.isEmpty()) viewModel.setCandidatePageExpanded(false)
                    true
                }
                typed != null -> {
                    sentence.codeState.value =
                        (if (sentence.replaceOnTypeState.value) "" else sentence.codeState.value) + typed
                    sentence.justSelectedState.value = false
                    sentence.replaceOnTypeState.value = false
                    sentence.wordCodeState.value = ""
                    sentence.previewCode(owner, callbacks)
                    sentence.refreshWords(owner, callbacks)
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
            callbacks.onExitPreeditEditor = null
            callbacks.onPreeditKeyInput = null
            callbacks.onConsumeStrokeDelete = null
            callbacks.onSentenceHorizontalDelete = null
            callbacks.onPreeditCursorMove = null
            preeditRequest++
            pendingPreeditMoves.clear()
            preeditEditSession?.invalidate()
            sentence.endDrag(callbacks)
            sentence.closeEdit(callbacks)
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
            val owner = sentence.editState.value
            if (owner != null && !sentence.applyingState.value && revision != owner.snapshot.revision)
                sentence.closeEdit(callbacks)
        }
    }
    LaunchedEffect(state.inputSessionId) {
        snapshotFlow { callbacks.isDeleteDragging() }.collect { dragging ->
            if (!dragging && sentence.editState.value != null && sentence.codeState.value.isEmpty())
                viewModel.setCandidatePageExpanded(false)
        }
    }

    // 工具栏与菜单共用一组入口：动作、开/关状态和按键反馈相同，放在哪一处都一样。
    val quickContext = LocalContext.current
    val quickToggles = rememberQuickToggleStates()
    // 开无痕前先确认：菜单里一碰就开，之后复制的内容不再进剪贴板，用户不知道为什么。关掉不用确认。
    var incognitoConfirm by remember(state.inputSessionId) { mutableStateOf(false) }
    // 卡上的「下次不再提示」：跟弹卡同一个作用域，换输入会话（关掉键盘、换输入框）回到不勾。
    var incognitoDontAskAgain by remember(state.inputSessionId) { mutableStateOf(false) }
    // 中文全拼、双拼 26 键：菜单里的「滑行输入」开关的是「中文滑行输入」（其他中文键盘不滑行，不出现）。
    val chineseGlideMenu = !state.isAsciiMode &&
        com.kingzcheung.xime.glide.chineseGlideSupported(state.inputProfile, state.currentSchemaId,
            inputPreferences.externalGlideEncodings)
    // 九键：菜单里的「滑行输入」开关「九键滑行」（用户 11-09：开了以后键盘上找不到地方关）。
    val nineGlideMenu = state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9
    // 滑行开关：英文 26 键开关英文滑行，中文全拼、双拼 26 键开关中文滑行，九键开关九键滑行；
    // 被「键盘滑动」设成移动光标时整条字母区轨迹归光标手势，滑行暂时不可用。
    val glideContextAvailable = nineGlideMenu || state.isAsciiMode || chineseGlideMenu
    val glideBlockedByCursor = inputPreferences.cursorGesture == CursorGestureMode.KEYBOARD
    val traditionalSwitchApplies = !state.isAsciiMode && !state.isHandwritingMode &&
        state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
        state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.PINYIN,
            com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN, com.kingzcheung.xime.settings.InputScheme.CANGJIE,
            com.kingzcheung.xime.settings.InputScheme.ZHUYIN)
    // 英文状态标点固定半角，没有全角/半角可切。
    val widthSwitch = if (state.isAsciiMode) null else state.schemaSwitches.firstOrNull { it.name == "full_shape" }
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
        // 当前布局/状态不支持时不再隐藏：保留卡片、置灰显示，点击只弹原因提示（在返回前统一拦截）。
        var enabled = true
        var disabledReason: String? = null
        val onClick: () -> Unit = when (item) {
            // 空位只占一格，点了没反应（[ToolbarButtonItem.Blank]）。
            is ToolbarButtonItem.Blank -> ({})
            is ToolbarButtonItem.Builtin -> when (item.button) {
                ToolbarButton.EMOJI -> ({ viewModel.toggleOverlay(OverlayRoute.Emoji) })
                ToolbarButton.CLIPBOARD -> ({
                    // 从「常用语」直接切到「剪贴板」时，定位到「全部」（#874）。
                    if (((page as? KeyboardPage.Overlay)?.route as? OverlayRoute.Clipboard)?.phrases == true) {
                        com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(quickContext).clearBoardPosition()
                    }
                    viewModel.toggleOverlay(OverlayRoute.Clipboard(0))
                })
                // 常用语：打开时落在排在最前的分组（没有分组就是「全部」）；常用语开着时点它收起，剪贴板开着时点它切到常用语（#874）。
                ToolbarButton.PHRASES -> ({ viewModel.toggleOverlay(OverlayRoute.Clipboard(0, phrases = true)) })
                ToolbarButton.TYPO_REPORT -> ({ viewModel.closeOverlay(); callbacks.onTypoReport?.invoke(); Unit })
                ToolbarButton.FEEDBACK_LOG -> ({ viewModel.closeOverlay(); callbacks.onFeedbackLog?.invoke(); Unit })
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
                    Unit
                })
                ToolbarButton.EDIT -> ({ viewModel.toggleOverlay(OverlayRoute.Edit) })
                ToolbarButton.SETTINGS -> ({ callbacks.onSettings?.invoke(); viewModel.closeOverlay() })
                // 字幕是独立全屏页面，键盘随之收起，麦克风交给字幕页。没装「字幕」插件就不出现（排列页也不列）。
                ToolbarButton.CAPTION -> if (com.kingzcheung.xime.ui.caption.CaptionPlugin.isActive(quickContext))
                    ({ viewModel.closeOverlay(); com.kingzcheung.xime.ui.caption.CaptionActivity.open(quickContext) }) else return null
                ToolbarButton.TRANSCRIBE -> if (com.kingzcheung.xime.transcribe.TranscribePlugin.isActive(quickContext))
                    ({ viewModel.closeOverlay(); com.kingzcheung.xime.transcribe.TranscribeActivity.open(quickContext) }) else return null
                ToolbarButton.ARRANGE -> ({ viewModel.showOverlay(OverlayRoute.ToolbarCustomize) })
                // 布局手势开关在不适用的语言/布局下置灰保留（原因见 [gestureUnavailableReason]）；
                // 排列页另用 [quickActionListedInArrange] 保持只列当前键盘适用的入口。
                ToolbarButton.KEYBOARD_HANDWRITING,
                ToolbarButton.STROKE_INPUT,
                ToolbarButton.GLIDE, ToolbarButton.T9_FLICK, ToolbarButton.FOURTEEN_SWIPE,
                ToolbarButton.KANA_HINTS, ToolbarButton.FLICK_DISC -> {
                    item.button.gestureUnavailableReason(state.inputProfile, glideContextAvailable, glideBlockedByCursor)
                        ?.let { reason ->
                            enabled = false
                            disabledReason = reason
                        }
                    ({ item.button.flipGesture(quickContext, chineseGlideMenu, nineGlideMenu, slideKeyboard); Unit })
                }
                ToolbarButton.SOUND -> ({
                    SettingsPreferences.setSoundAndVibrationEnabled(quickContext, !(quickToggles.sound || quickToggles.vibration))
                })
                ToolbarButton.FLOATING -> ({
                    viewModel.closeOverlay()
                    callbacks.onFloatingModeChange?.invoke(!state.isFloatingMode)
                    Unit
                })
                ToolbarButton.VOICE_PAD -> ({
                    viewModel.closeOverlay()
                    callbacks.onFloatingVoicePadChange?.invoke(!state.isFloatingVoicePad)
                    Unit
                })
                ToolbarButton.ONE_HANDED -> ({
                    viewModel.closeOverlay()
                    callbacks.onOneHandedToggle?.invoke()
                    Unit
                })
                ToolbarButton.GLASS -> ({
                    val glass = com.kingzcheung.xime.settings.FrostedGlassPreferences.read(quickContext)
                    com.kingzcheung.xime.settings.FrostedGlassPreferences.save(quickContext, glass.copy(enabled = !glass.enabled))
                })
                // 深色模式：现在是深色就换成浅色，反之亦然；跟随系统时改成固定的另一种（service.toggleDarkMode）。
                // 设置页里的键盘预览没有服务回调，直接改同一项设置。
                ToolbarButton.DAY_NIGHT -> callbacks.onToggleDarkMode
                    ?: ({ SettingsPreferences.setDarkMode(quickContext, if (state.isDarkTheme) 0 else 1) })
                ToolbarButton.SKIN -> ({ viewModel.toggleOverlay(OverlayRoute.SkinPicker) })
                ToolbarButton.INCOGNITO -> ({
                    if (quickToggles.incognito) SettingsPreferences.setIncognito(quickContext, false)
                    else if (SettingsPreferences.shouldSkipIncognitoConfirm(quickContext)) SettingsPreferences.setIncognito(quickContext, true)
                    else incognitoConfirm = true
                })
                // 英文状态标点固定半角，入口置灰并说明原因，避免“点了看不到变化，实际却改了状态”。
                ToolbarButton.FULL_SHAPE -> widthSwitch?.let { sw -> { callbacks.onToggleSchemaSwitch?.invoke(sw); Unit } } ?: run {
                    enabled = false
                    disabledReason = "英文状态下标点固定半角，无需切换全角/半角"
                    ({})
                }
                // 拼音、双拼、仓颉、注音共用一个简繁开关；其他语言或方案下置灰。
                ToolbarButton.TRADITIONAL -> if (traditionalSwitchApplies) ({
                    inputPreferences.copy(language = inputPreferences.language.copy(traditionalOutput = !inputPreferences.traditionalOutput)).save(quickContext)
                }) else {
                    enabled = false
                    disabledReason = "当前语言或输入方案不支持简繁切换"
                    ({})
                }
                // 「语音转文本」总开关关着时入口置灰（工具栏和菜单都是），长按仍可进入语音设置开启。
                ToolbarButton.VOICE -> {
                    if (!state.isSttEnabled) {
                        enabled = false
                        disabledReason = "语音转文本总开关已关闭，长按可进入语音设置开启"
                    }
                    ({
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
                        Unit
                    })
                }
            }
            is ToolbarButtonItem.Plugin -> ({
                if (item.hasSupportedAction()) {
                    // 这个插件的面板开着时再点一次是关上（翻译栏原来点了又重新打开一遍，只能点叉关）。
                    if (toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId))
                        callbacks.onToolPanelClose?.invoke()
                    else callbacks.onOpenToolPanel?.invoke(item.pluginId)
                    Unit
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
        // 工具栏长按只有两种（12-14，他：「我之前不是长按是拖动顺序吗」）：插件自己要的列表（翻译选目标语言，他 11-14 要的），
        // 其余按钮按满两秒拖动排序。内置按钮不弹任何列表，见 ToolbarButtonItem.holdOpensList。
        val pressMenu = (item as? ToolbarButtonItem.Plugin)?.takeIf { it.holdOpensList() }?.let { plugin ->
            val load = callbacks.onToolPanelQuickOptions ?: return@let null
            val choose = callbacks.onToolPanelQuickSelect ?: return@let null
            com.kingzcheung.xime.keyboard.ToolbarPressMenu(load = { load(plugin.pluginId) },
                onChoose = { key, option -> toolbarFeedback(); choose(plugin.pluginId, key, option) })
        }
        val activeState = if (item is ToolbarButtonItem.Plugin)
            item.hasSupportedAction() && toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId)
            else item is ToolbarButtonItem.Builtin && when (item.button) {
            ToolbarButton.EDIT -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Edit
            ToolbarButton.EMOJI -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Emoji ||
                state.emojiSearchVisible
            ToolbarButton.CLIPBOARD -> ((page as? KeyboardPage.Overlay)?.route as? OverlayRoute.Clipboard)?.phrases == false
            ToolbarButton.PHRASES -> ((page as? KeyboardPage.Overlay)?.route as? OverlayRoute.Clipboard)?.phrases == true
            ToolbarButton.OCR -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Ocr
            ToolbarButton.SYMBOL -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Symbol
            ToolbarButton.SCHEMA -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SchemaList
            // 表情、剪贴板等面板盖住手写板时只亮面板那个按钮（#185）
            ToolbarButton.HANDWRITING_LOOKUP -> handwritingToolbarActive(page,
                state.isHandwritingMode || viewModel.hasTemporaryHandwriting)
            ToolbarButton.VOICE -> state.voiceSticky
            ToolbarButton.SOUND -> quickToggles.sound || quickToggles.vibration
            ToolbarButton.FLOATING -> state.isFloatingMode
            ToolbarButton.VOICE_PAD -> state.isFloatingVoicePad
            ToolbarButton.ONE_HANDED -> oneHandedMenuActive(state, screenW,
                inputPreferences.splitKeyboardEnabled && splitsFullWidth(state.currentSchemaId, state.isAsciiMode, state.isFloatingMode))
            ToolbarButton.GLASS -> inputPreferences.frostedGlass.enabled
            ToolbarButton.DAY_NIGHT -> state.isDarkTheme
            ToolbarButton.SKIN -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SkinPicker
            ToolbarButton.INCOGNITO -> quickToggles.incognito
            in ToolbarButton.LAYOUT_GESTURE_GROUP -> item.button.gestureOn(inputPreferences, chineseGlideMenu, nineGlideMenu, slideKeyboard)
            ToolbarButton.FULL_SHAPE -> widthSwitch?.let { it.states.getOrNull(it.currentIndex) == "全角" } == true
            ToolbarButton.TRADITIONAL -> inputPreferences.traditionalOutput
            else -> false
        }
        val actionEnabled = enabled
        val actionReason = disabledReason ?: "当前状态下不可用"
        // 不可用项点击统一在这里拦下：弹原因、不切换、不关闭菜单；长按跳设置照旧走 onLongClick。
        val guardedClick: () -> Unit = {
            if (!actionEnabled) {
                android.widget.Toast.makeText(quickContext, actionReason, android.widget.Toast.LENGTH_SHORT).show()
            } else {
                toolbarFeedback()
                onClick()
            }
        }
        return ToolbarAction(item, active = actionEnabled && activeState, enabled = actionEnabled,
            disabledReason = if (actionEnabled) null else actionReason,
            onLongClick = openSettings, pressMenu = pressMenu, onClick = guardedClick)
    }
    // 排列页与菜单里直接编辑的候选池只列当前键盘会出现的入口（保持与置灰保留前的列表范围一致）：
    // 布局手势看适用条件，全角/半角、简繁、语音看各自开关状态；插件按钮、字幕、录音转文字、拆字仍由 [quickAction] 是否可得决定。
    fun quickActionListedInArrange(id: String): Boolean {
        val item = resolveToolbarButtonItem(id, state.toolbarPluginButtons) ?: return false
        if (item is ToolbarButtonItem.Builtin) {
            val applicable = when (item.button) {
                in ToolbarButton.LAYOUT_GESTURE_GROUP ->
                    item.button.gestureUnavailableReason(state.inputProfile, glideContextAvailable, glideBlockedByCursor) == null
                ToolbarButton.FULL_SHAPE -> widthSwitch != null
                ToolbarButton.TRADITIONAL -> traditionalSwitchApplies
                ToolbarButton.VOICE -> state.isSttEnabled
                else -> true
            }
            if (!applicable) return false
        }
        return quickAction(id) != null
    }
    toolbarActionInvoker[0] = { id -> quickAction(id)?.onClick?.invoke() }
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
    val menuQuickActions = menuPanelIds(if (inlineEditor.active) inlineEditor.menu else state.menuButtons, inlineEditingEnabled)
        .mapNotNull(::quickAction)
    val unusedQuickActions = if (inlineEditor.active)
        inlineEditor.unused.filter(::quickActionListedInArrange).mapNotNull(::quickAction) else emptyList()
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
        // 菜单刚打开还在提示「点此编辑」的时候点了铅笔：换成提示「点此保存」。
        if (showSaveHintForCurrentMenuOpen) {
            showSaveHintForCurrentMenuOpen = false
            showInlineSaveHint = true
        }
        inlineEditor.start(QuickActionLayout(state.toolbarButtons, state.menuButtons),
            toolbarQuickActions.map { it.item.id }, menuQuickActions.map { it.item.id },
            // 「排列」不列进可添加的候选：菜单里直接编辑时菜单面板本来就不显示它，加进去也看不到。
            (ToolbarButton.CUSTOMIZABLE.map { it.id } + state.toolbarPluginButtons.map { it.id })
                .distinct().filter { it != ToolbarButton.ARRANGE.id && quickActionListedInArrange(it) })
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
        // 清手写的信号：手写页（HandwritingKeyboardLayout）与 26 键（KeyboardLayout）各收一份，
        // 在信号变化时把手写的会话语迹一起收掉。自己不读值，所以传下去的是状态对象。
        val handwritingClearSignalState = remember(state.inputSessionId, state.inputProfile.language) { mutableIntStateOf(0) }
        var handwritingClearSignal by handwritingClearSignalState
        val handwritingWordsContext = LocalContext.current.applicationContext
        // 回调每次重组都可能是新的对象，会话里的前文读取要现读最新那份（和手写板同一套，见 HandwritingSentenceRank）。
        val latestHandwritingCallbacks = rememberUpdatedState(callbacks)
        val handwritingPending = remember(state.inputSessionId, state.inputProfile.language) {
            val chinese = state.inputProfile.language == InputLanguage.CHINESE
            HandwritingCandidateQueue(
                isWord = com.kingzcheung.xime.handwriting.HandwritingWords::contains,
                // 中文手写过一遍词组模型并看前文（同中文滑行用的那份模型和前文，见 HandwritingSentenceRank）
                sentenceRank = { left ->
                    if (!chinese) null
                    else com.kingzcheung.xime.glide.ChineseGlideContext.model(handwritingWordsContext.filesDir)
                        ?.let { com.kingzcheung.xime.handwriting.HandwritingSentenceRank(it, left) }
                },
                leftContext = { latestHandwritingCallbacks.value.glideLeftContext() },
            )
        }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.handwriting.HandwritingWords.load(handwritingWordsContext)
            }
        }
        /**
         * 记一条候选队列快照。
         *
         * [source] 是这次刷新的来源：预览更新、定稿追加、删除一个、清空；
         * 同时带上编码与预编辑长度，一次复现里就能看出「输入框里还留着编码」。
         */
        fun traceHandwritingQueue(source: String) {
            if (!KeyboardHandwritingTrace.ENABLED) return
            val counts = handwritingPending.counts()
            val candidate = candidateState.value
            KeyboardHandwritingTrace.queue(
                source = source,
                preview = counts.preview,
                confirmed = counts.confirmed,
                pending = counts.pending,
                codeLength = candidate.inputText.length,
                preeditLength = candidate.preeditText.length,
            )
        }
        fun refreshHandwritingCandidates(source: String) {
            handwritingCandidates = handwritingPending.candidates
            traceHandwritingQueue(source)
        }

        /**
         * 清掉还没确认的手写候选。
         *
         * [reason] 只给诊断探针用（开始组合、换输入框、取消键、切面板…），不影响清的方式。
         */
        fun clearHandwriting(reason: String = "other") {
            if (KeyboardHandwritingTrace.ENABLED) {
                KeyboardHandwritingTrace.clear(reason, handwritingCandidates.size)
            }
            handwritingPending.clear()
            handwritingCandidates = emptyList()
            handwritingClearSignal++
            traceHandwritingQueue("clear")
        }
        val handwritingContext = LocalContext.current
        fun selectHandwriting(index: Int) {
            callbacks.onKeyPressDown?.invoke("standard")
            handwritingPending.select(index)?.let {
                callbacks.onCommitText?.invoke(it)
                // 假名 / 字母边用边学：选中的字记成这次笔迹的新模板（英文新词前补的空格不算）
                com.kingzcheung.xime.handwriting.HandwritingTemplates.learnSelection(handwritingContext, it.trim())
                clearHandwriting("select")
            }
        }
        fun confirmHandwriting() {
            handwritingPending.confirmAll().takeIf { it.isNotEmpty() }?.let {
                callbacks.onCommitText?.invoke(it)
                // 空格确认的首选和点选一样学（只有整段是一个字时才学，无痕时不学）
                com.kingzcheung.xime.handwriting.HandwritingTemplates.learnSelection(handwritingContext, it.trim())
            }
            clearHandwriting("confirm")
        }
        DisposableEffect(handwritingPending) {
            viewModel.confirmPendingHandwriting = { if (handwritingPending.size > 0) confirmHandwriting() }
            onDispose { viewModel.confirmPendingHandwriting = null }
        }
        // 删除键的手写那一层：候选栏上有手写候选就由它吃下这一下（已定稿的摘一个、只有预览的整份作废），
        // 吃空以后同一次按下不再删正文（见 HandwritingDelete）。
        val handwritingDelete = remember(handwritingPending) {
            HandwritingDelete(
                hasCandidate = { handwritingPending.hasCandidates },
                deleteOne = {
                    if (handwritingPending.hasConfirmed) {
                        handwritingPending.deleteLast()
                        refreshHandwritingCandidates("delete")
                    } else {
                        // 只有预览：这批笔迹还没定稿，整份作废。走 clearHandwriting 才会把会话语迹一起清掉，
                        // 否则下一笔会把旧笔迹整段重新认一遍（见 KeyboardLayout 里那个信号）。
                        clearHandwriting("discard")
                    }
                },
            )
        }

        // 数据源（展开与否即切换点）：展开态下候选栏与展开页同吃全量列表
        // （expandedCandidates，展开时服务层重新拉取）；非展开态候选栏保持
        // 引擎当前页（"每页候选词数"）
        val isHandwritingPage = underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING
        // Panel/input-session changes discard unconfirmed ink, never alter host text.
        LaunchedEffect(isHandwritingPage, state.inputSessionId, state.inputProfile.language) {
            clearHandwriting("input_session")
        }
        // 键盘手写：26 键（及其变体）在中文、英文下可以整块键盘写字，候选同样走这条队列。
        // 假名九键不出（KeyboardLayout 里也只给中文、英文两个分支接回调）。
        // 拼音组合中（候选区是拼音）一律不手写：开始打字之后，手写既不能接管触摸，也不能把候选摆上去。
        // 下面这几项都退成「能算出结论的那份状态」：这一层只定义、不读值。
        // 一旦在组合期读，整块键盘（含三十三个键）就会订阅「是否正在组合」，
        // 而输入从无到有那一刻它正好翻转，33 个键因此全部重算（真机实测 25–35 ms）。
        // 读值推给真正用它的两处：候选栏在自己那一段组合范围里读（见 KeyboardCandidateBar 的参数），
        // 按键回调在按下的那一刻读。判断内容一字未改，只是换了读的地方。
        val handwritingBlocked = remember { derivedStateOf { candidateState.value.isComposing } }
        val keyboardHandwritingActive = remember(inputPreferences.keyboardHandwriting, state.inputProfile) {
            derivedStateOf {
                keyboardHandwritingAllowed(
                    enabled = inputPreferences.keyboardHandwriting,
                    composing = handwritingBlocked.value,
                    supported = com.kingzcheung.xime.settings.LayoutFeatures.supports(
                        com.kingzcheung.xime.settings.LayoutFeature.KEYBOARD_HANDWRITING, state.inputProfile),
                    language = state.inputProfile.language,
                )
            }
        }
        // 键盘上用笔写字（支持中/英/日全键盘及英文 ASCII 模式）：笔划过就是写字，手指照常；能力表 PEN_KEYBOARD_INK。
        // 和上面的手指键盘手写共用同一份候选队列；笔迹由键区外层画（penKeyboardInk），手指照旧走 KeyboardLayout 自己那条。
        val penInkLanguage = if (state.isAsciiMode) InputLanguage.ENGLISH else state.inputProfile.language
        val penInkOn = inputPreferences.penKeyboardInk && StylusSeen.seen && !isHandwritingPage &&
            underlyingPage is KeyboardPage.Main &&
            com.kingzcheung.xime.handwriting.HandwritingLanguages.supports(penInkLanguage) &&
            com.kingzcheung.xime.settings.LayoutFeatures.supports(
                com.kingzcheung.xime.settings.LayoutFeature.PEN_KEYBOARD_INK, state.inputProfile)
        // 认完以后的按键（[HandwritingInputSession.press] 先认完这一笔再交过来）：同手写板，空格上屏首选，删除删候选。
        // 按键处理写在下面键盘那一段（要用到 fullScreenOnKeyPress），这里只留个位置；不是 State，改它不重组。
        val keyboardInkKey = remember { arrayOfNulls<(String) -> Unit>(1) }
        val inkKeyBase = remember { arrayOfNulls<(String) -> Unit>(1) }
        // 键盘上的防手掌误触（笔按着、刚离开时手指落下不算），「键盘上用笔写字」开着就防，英文、数字页也一样。
        val keyboardPalm = remember { KeyboardPalmGuard() }
        val keyboardInk = if (!penInkOn) null else rememberKeyboardInk(
            sessionKey = state.inputSessionId,
            canStart = { !handwritingBlocked.value },
            inkColor = com.kingzcheung.xime.handwriting.rememberHandwritingInk(keyboardBgColor),
            language = penInkLanguage,
            onNewCharacter = { handwritingPending.newInk() },
            pendingTail = { handwritingPending.tail() },
            onRecognition = { segments ->
                handwritingPending.append(segments)
                refreshHandwritingCandidates("append")
            },
            onPreview = { segments ->
                handwritingPending.preview(segments)
                refreshHandwritingCandidates("preview")
            },
            onKey = { key -> keyboardInkKey[0]?.invoke(key) },
            // 手指在字母键上写归 KeyboardLayout 自己的会话（onKeyboardHandwriting），这一轮只接笔。
            fingers = false,
            pen = penInkOn,
        )
        // 没认出字（笔画太乱、模型没就绪）：清掉笔迹，字母键马上能打字，不卡在「接着写」的状态。
        LaunchedEffect(keyboardInk) {
            val session = keyboardInk?.session ?: return@LaunchedEffect
            snapshotFlow { session.phase }.collect {
                if (it == HandwritingPhase.NO_RESULT) session.clear()
            }
        }
        // 一开始拼音就把还没确认的手写候选丢掉：否则拼音上屏后它们会再冒出来。
        // key 只放状态对象、不放它的值：组合期读值会让这一层订阅「是否正在组合」，输入从无到有那一刻翻转，
        // 就会把下面的候选栏与键盘一起拖进重组。值放到快照流里读，只在真的变化时处理。
        LaunchedEffect(handwritingBlocked) {
            androidx.compose.runtime.snapshotFlow { handwritingBlocked.value }.collect { composing ->
                if (KeyboardHandwritingTrace.ENABLED) {
                    val candidate = candidateState.value
                    KeyboardHandwritingTrace.composition(composing, candidate.inputText.length, candidate.preeditText.length)
                }
                if (composing) clearHandwriting("composition")
            }
        }
        // 手写页、键盘手写（手指）与笔写字（键盘上用笔）共用这一段「手写到底在不在管候选」，下面几条都由它派生。
        // 笔写的字由外层的 [rememberKeyboardInk] 认进同一个队列。
        val handwritingActive = remember(isHandwritingPage, keyboardHandwritingActive, keyboardInk) {
            derivedStateOf {
                isHandwritingPage || keyboardHandwritingActive.value ||
                    keyboardInk != null && handwritingCandidatesState.value.isNotEmpty()
            }
        }
        val showHandwritingCandidates = remember(handwritingActive, handwritingCandidatesState) {
            derivedStateOf { handwritingActive.value && handwritingCandidatesState.value.isNotEmpty() }
        }
        // 中文手写候选的注释是读音（带声调），忘了读音的字写出来对一下；释义模式下也显示读音。
        val handwritingChinese = remember(handwritingActive, state.inputProfile) {
            derivedStateOf { handwritingActive.value && state.inputProfile.language == InputLanguage.CHINESE }
        }
        // 日语手写候选的注释是假名读音（KANJIDIC2），忘了读音的字写出来对一下。
        val handwritingJapanese = remember(handwritingActive, state.inputProfile) {
            derivedStateOf {
                handwritingActive.value && state.inputProfile.language == InputLanguage.JAPANESE &&
                    SettingsPreferences.isJapaneseHandwritingReadingsEnabled(handwritingContext)
            }
        }
        // 五笔方案下注释本来就是编码，读音那条路整条不走；四个条件与原式一致。
        val wubiHints = remember(handwritingChinese, inputPreferences.handwritingWubiHints, state.inputProfile) {
            derivedStateOf {
                handwritingChinese.value && inputPreferences.handwritingWubiHints &&
                    state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.WUBI,
                        com.kingzcheung.xime.settings.InputScheme.WUBI_PINYIN)
            }
        }
        // 读音表只在「中文手写、又不是五笔提示」或「日语手写」时才需要。key 同样只放状态对象，条件在协程里判断：
        // 这样「是否中文手写」翻转时这里照旧会跑，而这一层不会订阅它。
        // key 放对象同时保证：换方案、换布局把这两个状态换成新实例时，这里闭包里的也是新实例。
        LaunchedEffect(handwritingChinese, handwritingJapanese, wubiHints) {
            androidx.compose.runtime.snapshotFlow {
                (handwritingChinese.value && !wubiHints.value) to handwritingJapanese.value
            }.collect { (chinese, japanese) ->
                if (chinese) com.kingzcheung.xime.handwriting.HanziPinyin.load(handwritingContext)
                if (japanese) com.kingzcheung.xime.handwriting.JapaneseKanjiReadings.load(handwritingContext)
            }
        }
        // 手写候选的注释（读音／五笔编码）不在这里算：它要读上面这两个结论，算在这里就把整块键盘带上了。
        // 计算搬进候选栏自己，见 KeyboardCandidateBar 开头（时机仍是候选栏重组的那一刻）。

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
                onClose = { exitPreeditEditor() },
                onCaret = { editPreedit(caret = it) },
                onReplace = { editPreedit(text = it) },
                preedit = candidateState.value.preeditText,
                openFrom = preeditOrigin.value)
        })
        // 浮在应用上的编辑条：不另开窗口，直接换掉拼音气泡里的内容（同一个 Popup、同一块模糊，切换时不闪、不变大小）。
        val drawFloatingPreeditEditor: (@Composable (androidx.compose.ui.unit.Dp, Color, androidx.compose.ui.graphics.Shadow?) -> Unit)? =
            if (editFrame == null) null else ({ editorWidth, floatingColor, textShadow ->
                PreeditEditorContent(editFrame, keyBgColor, candidateTextColor, accentColor,
                    onClose = { exitPreeditEditor() },
                    onCaret = { editPreedit(caret = it) },
                    onReplace = { editPreedit(text = it) },
                    preedit = candidateState.value.preeditText,
                    floatingColor = floatingColor,
                    textShadow = textShadow,
                    modifier = Modifier.width(editorWidth))
            })

        // 长按气泡最右那格「编辑」打开的面板：同样是键盘窗口里的浮层，浮在键盘上方。
        LongPressBubbleEditor(candidateState, state.inputProfile)

        // 候选栏与展开页共用：展开页从同一版本中实际显示的候选之后接着排。
        // 四个状态的声明跟着句内编辑那一包提到了外层（见 [SentenceEditState]），这里只剩把它们归零的副作用。
        LaunchedEffect(Unit) {
            snapshotFlow { candidateState.value.inputText }.drop(1).collect {
                sentence.visibleBarAssociationsState.value = emptyList()
            }
        }
        // 上屏后换了一组联想：栏里上一组放下了几个不再作数，展开页按新的一组重新接。
        LaunchedEffect(Unit) {
            snapshotFlow { candidateState.value.associationCandidates }.drop(1).collect {
                sentence.visibleBarAssociationsState.value = emptyList()
            }
        }
        // 界面层兜底的笔画串：引擎收不了这一笔时（只剩联想词、句内改局部、布局不支持辅助码、非中文）
        // 才记在这里，候选栏和展开页拿它按候选首字筛（见 strokeBarFilter、pushCandidateStroke）。
        // 四个笔画入口（键盘笔画输入、空格起笔、候选栏展开态画的、展开页底部笔画行点的）都往这里送，都在这一层之下。
        val candidateStrokeChars = remember { mutableStateOf("") }
        // 本地串非空时把「删除键先删一笔」挂到回调上，详见 [ConsumeLocalStrokeDeleteEffect]。
        ConsumeLocalStrokeDeleteEffect(callbacks, candidateStrokeChars)
        // 四个笔画开关（笔画输入、空格键笔画筛选、候选页笔画按钮、打拼音时划笔画）任一开着，
        // 候选栏与展开页的笔画显示和按笔画筛才可能用到码表；四个都关着就不去读，省一次 IO 和常驻内存。
        val strokeFeatureOn = inputPreferences.strokeInput || inputPreferences.spaceStrokeFilter ||
            inputPreferences.auxCodeStroke || inputPreferences.strokeAssistSlideActive
        val candidateStrokeTable = if (strokeFeatureOn) rememberCandidateStrokeTable() else null

        // 空格起笔画的那一笔：只画不筛。点表按键盘本层坐标存（进来时减掉根偏移），
        // 所以键盘移动、换悬浮位置时手上这一笔不用重算。
        // 展开页和候选条画的那几笔也往这里送，三处用的是同一个墨迹列表。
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

        // 候选栏的状态载体打成一个包：三处调用共用这一个实例，调用点只传一个引用。
        val handwritingBarGuard = isHandwritingPage || keyboardInk != null
        // 这里只传状态对象本身，取值仍然发生在候选栏自己的组合范围里。
        // 组装放进 [rememberCandidateBarSources]：场景里那一批字段直接从场景取，这一层只交手里的状态对象。
        val candidateBarSources = rememberCandidateBarSources(
            candidateStrokeChars = candidateStrokeChars,
            deletePendingState = deletePendingState,
            preeditEditSessionState = preeditEditSessionState,
            handwritingCandidatesState = handwritingCandidatesState,
            sentence = sentence,
            preeditOrigin = preeditOrigin,
            candidateBarScaleState = candidateBarScaleState,
        )
        // 候选栏除状态载体外的其余按值输入，同样打成一个包：键盘里三处调用带着几乎同一份，
        // 打包以后键盘那一层的组合块只捕获这一个引用（见 [KeyboardCandidateBarSlot]）。
        val candidateBarInputs = CandidateBarInputs(
            sources = candidateBarSources,
            candidateStrokeTable = candidateStrokeTable,
            isHandwritingPage = isHandwritingPage,
            handwritingGuard = handwritingBarGuard,
            showHandwritingCandidatesState = showHandwritingCandidates,
            handwritingChineseState = handwritingChinese,
            handwritingJapaneseState = handwritingJapanese,
            wubiHintsState = wubiHints,
            handwritingContext = handwritingContext,
            quickContext = quickContext,
            toolbarQuickActions = toolbarQuickActions,
            toolbarFeedback = toolbarFeedback,
            startInlineEditing = startInlineEditing,
            keyBgColor = keyBgColor,
            accentColor = accentColor,
            candidateTextColor = candidateTextColor,
            candidateSelectedTextColor = candidateSelectedTextColor,
            dividerColor = dividerColor,
            drawPreeditEditor = drawPreeditEditor,
            drawFloatingPreeditEditor = drawFloatingPreeditEditor,
            sentence = sentence,
            sentenceContext = sentenceContext,
            closePreeditEditor = { closePreeditEditor() },
            openPreeditEditor = { initialLetters -> openPreeditEditor(initialLetters) },
            selectHandwriting = { index -> selectHandwriting(index) },
            clearHandwriting = { clearHandwriting("cancel_key") },
            candidateBarBgColor = candidateBarBgColor,
            candidateSkinSelectedTextColor = candidateSkinSelectedTextColor,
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
                KeyboardCandidateBarSlot(
                    barPage = page,
                    page = page,
                    inputs = candidateBarInputs,
                    onStrokeInk = ::updateCandidateStrokeInk,
                )
            }
        }

        // 展开页的正文搬进 ExpandedCandidatePage 以后，父方法这边只剩这一份按值打好的包：
        // 候选状态走 candidateBarSources（与候选栏共用的同一实例），其余输入按值传，
        // 揭幕层与它的修饰符原样留在下面。
        val expandedCandidatePage = rememberExpandedCandidatePageContext(
            keyboardState = keyboardState,
            underlyingPage = underlyingPage,
            candidateStrokeTable = candidateStrokeTable,
            keyboardBgColor = keyboardBgColor,
            candidateTextColor = candidateTextColor,
            keyBgColor = keyBgColor,
            accentColor = accentColor,
            renderedBottomPaddingDp = renderedBottomPaddingDp,
            panelMaterial = panelMaterial,
            sentence = sentence,
            sentenceContext = sentenceContext,
            handwritingCandidatesShown = showHandwritingCandidates,
        )
        Box(Modifier.weight(1f).fillMaxWidth().testTag("keyboard-underlay")) {
        // 画完一笔（空格起笔和键盘笔画输入共用这一个出口）：打拼音时交给引擎，引擎收不了的才累加到本地串，
        // 筛掉的候选变少时顺手把栏撑开一点（见 [CandidateBarSources.pushCandidateStroke]）。
        val triggerStroke: (Char) -> Unit = { ch -> candidateBarSources.pushCandidateStroke(ch, callbacks, state) }
        // 这一笔画判定出来的笔形累加成串（见外层的 candidateStrokeChars），候选栏拿它筛。
        // 「是否在显示手写候选」不在 key 里：它是状态对象，值在 canTrigger 被调用的那一刻读，
        // 写成 key 只能拿对象自己比（不会变），还会把值读回这一层。
        val spaceStrokeController = remember(candidatePageExpanded, state.isAsciiMode,
            state.inputProfile.language, candidateStrokeTable, state.inputSessionId,
            state.currentSchemaId, inputPreferences.spaceStrokeFilter) {
            SpaceStrokeController(
                // 每次滑动瞬间才读：候选每按一键都变，写成入参会把整块键盘拖进重组。
                // 撑开的候选栏也接：展开态那一串候选同样按笔画筛过了，可以接着画第二笔、第三笔。
                // 只在中文方案里接：笔画表是汉字表，日文罗马字之类画一笔只会把候选筛空。
                canTrigger = {
                    inputPreferences.spaceStrokeFilter && !candidatePageExpanded &&
                        !state.isAsciiMode && state.inputProfile.language == InputLanguage.CHINESE &&
                        !showHandwritingCandidates.value && candidateStrokeTable != null &&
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
        // 四个笔画开关（笔画输入、空格键笔画筛选、候选页笔画按钮、打拼音时划笔画）任一个变了：
        // 这一串不再有用；重新打开时也从空白开始。
        LaunchedEffect(
            inputPreferences.strokeInput,
            inputPreferences.spaceStrokeFilter,
            inputPreferences.auxCodeStroke,
            inputPreferences.strokeAssistSlideActive,
        ) {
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
                                !candidatePageExpanded && sentence.editState.value == null &&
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
                    // 横滑删除：有笔画删笔画、候选栏上有手写候选删手写，都没有照旧交给服务层删字。
                    // 三条并列的判断收在 [deleteKeyTarget] 一处（点按、按住连删问的是同一个结论）。
                    val letterDeleteDrag: (() -> DeleteDragSession)? = remember(callbacks.startDeleteDrag, inputPreferences.swipeDistanceDelete) {
                        callbacks.startDeleteDrag?.takeIf { inputPreferences.swipeDistanceDelete }?.let { base ->
                            {
                                when (deleteKeyTarget(candidateStrokeChars.value, handwritingPending.hasCandidates)) {
                                    DeleteKeyTarget.STROKE -> steppedDeleteDrag(strokeBackspace)
                                    DeleteKeyTarget.HANDWRITING -> steppedDeleteDrag { handwritingDelete.backspace() }
                                    DeleteKeyTarget.TEXT -> base()
                                }
                            }
                        }
                    }

                    // 这个回调每次组合都是新对象，而下游十几个按键回调的缓存都拿它当依据，一换就全部失效，
                    // 整行键跟着重算。固定身份，内部改读最新状态。
                    val latestKeyState = rememberUpdatedState(state)
                    val latestKeyCallbacks = rememberUpdatedState(callbacks)
                    val fullScreenOnKeyPress: (String) -> Unit = remember(viewModel) {
                        { key ->
                        when (key) {
                            "shift" -> viewModel.toggleShift()
                            "shift_single" -> viewModel.singleTapShift()
                            "shift_caps" -> viewModel.doubleTapShift()
                            // 拼音留在候选栏，点符号时连同字母原样上屏（和九键一致）。
                            "symbol", "mode_change", "mode_change_symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                            "number", "mode_change_number" -> {
                                latestKeyCallbacks.value.onCommitTypedBeforeModeChange?.invoke()
                                viewModel.enterPanel(PanelType.NUMBER)
                            }
                            // Keep legacy configuration commands compatible; default keys use the direct symbol route.
                            "mode_change_common_symbol" -> {
                                latestKeyCallbacks.value.onCommitTypedBeforeModeChange?.invoke()
                                viewModel.enterPanel(PanelType.COMMON_SYMBOL)
                            }
                            "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                            else -> {
                                // 连续触摸可能早于下一次重组，提交时读取真实 Shift 状态。
                                val shift = viewModel.shiftMode.value
                                val (shiftedKey, shifted) = shiftedKeyPress(key, shift,
                                    com.kingzcheung.xime.service.ExplicitLowercase.isPending(key))
                                latestKeyCallbacks.value.onKeyPress(shiftedKey, shifted)
                                if (shift == com.kingzcheung.xime.viewmodel.ShiftMode.HELD ||
                                    !com.kingzcheung.xime.service.JapaneseTyping.usesKanaCase(latestKeyState.value.currentSchemaId, latestKeyState.value.isAsciiMode)) {
                                    viewModel.onCharacterTyped()
                                }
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
                    // 笔写的字在键区上时按键先交给会话（认完这一笔再按，见 [HandwritingInputSession.press]）；
                    // 认完以后的按键走 [onKeyboardInkKey]（同手写板：空格上屏首选、删除删候选），底子是这个键区自己的处理。
                    val onKeyboardInkKey: (String) -> Unit = { key ->
                        val base = inkKeyBase[0] ?: fullScreenOnKeyPress
                        when {
                            handwritingPending.size == 0 -> base(key)
                            key == "delete" -> { handwritingPending.deleteLast(); refreshHandwritingCandidates("delete") }
                            key == "clear_all" || key == "clear_composition" -> clearHandwriting("clear_key")
                            key == "space" -> confirmHandwriting()
                            key.startsWith("shift") -> base(key)
                            else -> { confirmHandwriting(); base(key) }
                        }
                    }
                    keyboardInkKey[0] = onKeyboardInkKey
                    fun inkAware(base: (String) -> Unit): (String) -> Unit = { key ->
                        val ink = keyboardInk
                        inkKeyBase[0] = base
                        when {
                            ink == null -> base(key)
                            ink.session.hasInk && !key.startsWith("shift") -> ink.session.press(key)
                            else -> onKeyboardInkKey(key)
                        }
                    }
                    val currentOnKeyPress = when (keyboardState) {
                        // 中文那个底子身份固定，包一层以后仍用 remember 稳住，免得下游按键回调的缓存每次重组全失效。
                        is KeyboardLayoutState.Chinese -> remember(fullScreenOnKeyPress, keyboardInk) { inkAware(fullScreenOnKeyPress) }
                        is KeyboardLayoutState.English -> fullScreenOnKeyPress
                        is KeyboardLayoutState.Number -> numberOnKeyPress
                        is KeyboardLayoutState.CommonSymbol -> commonSymbolOnKeyPress
                        is KeyboardLayoutState.Stroke -> inkAware(strokeOnKeyPress)
                        is KeyboardLayoutState.T9Pinyin -> inkAware(t9OnKeyPress)
                        is KeyboardLayoutState.Symbol -> symbolOnKeyPress
                    }
                    // 外这层包装也固定身份：它一旦每次新建，下游按键回调的缓存跟着全部失效。
                    val latestKeyboardState = rememberUpdatedState(keyboardState)
                    val latestCallbacksForPress = rememberUpdatedState(callbacks)
                    val stableKeyboardPress: (String) -> Unit = remember(currentOnKeyPress, handwritingDelete) {
                        press@{ key ->
                            val letterHandwriting = keyboardHandwritingActive.value &&
                                (latestKeyboardState.value is KeyboardLayoutState.Chinese || latestKeyboardState.value is KeyboardLayoutState.English)
                            // 候选栏上有手写候选时删除键归手写：已定稿的摘一个，只有预览的整份作废，
                            // 吃空以后同一次按下不再删正文。有没有候选由 HandwritingDelete 自己问（含预览）。
                            val isDelete = key == "delete"
                            val swallowed = letterHandwriting && isDelete && handwritingDelete.backspace()
                            if (KeyboardHandwritingTrace.ENABLED) {
                                KeyboardHandwritingTrace.key(
                                    category = handwritingKeyCategory(key),
                                    // 类别是按键名分的，实测里删除键的位置被记成了字母，所以再把两个名字单独标出来。
                                    // 只回答「是不是这两个」，键名本身不写进日志。
                                    isDelete = isDelete,
                                    isBackspace = key == "backspace",
                                    handwriting = letterHandwriting,
                                    pending = handwritingPending.size,
                                    confirmed = handwritingPending.counts().confirmed,
                                    drawn = handwritingCandidatesState.value.size,
                                    swallowed = swallowed,
                                )
                            }
                            if (swallowed) return@press
                            // 键盘手写攒着候选时，其余按键先结清候选（与手写页同一套规则），免得候选栏遮住 Rime 候选、
                            // 或者空格、回车对候选无效。
                            if (letterHandwriting && handwritingPending.hasCandidates) {
                                val category = handwritingKeyCategory(key)
                                when {
                                    key == "clear_all" || key == "clear_composition" -> clearHandwriting("clear_key")
                                    // 有候选时空格只确认，不再多打一个空格；英文照手写页补一个词间空格
                                    category == "space" -> {
                                        confirmHandwriting()
                                        if (latestKeyState.value.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH) {
                                            latestCallbacksForPress.value.onCommitText?.invoke(" ")
                                        }
                                    }
                                    // 字母、数字：已定稿的先确认再打键；只有预览的这批笔迹还没定下来，
                                    // 这一下就作废它（不确认、不上屏），免得写出来的怪字被当成候选上屏。
                                    (category == "letter" || category == "digit") && !handwritingPending.hasConfirmed -> {
                                        clearHandwriting("discard")
                                        currentOnKeyPress(key)
                                    }
                                    // 其余键（标点、回车、其他功能键）先确认候选，再照常按键
                                    else -> { confirmHandwriting(); currentOnKeyPress(key) }
                                }
                            } else {
                                currentOnKeyPress(key)
                            }
                        }
                    }
                    // 整图覆盖按按键区容器坐标裁切（Cj KeyboardView 3444、3450、3457）：容器更新自己的位置上坐标，键帽只读当前值。
                    val unifiedKeyOverlayHost = remember { UnifiedKeyOverlayHost() }
                    CompositionLocalProvider(
                        LocalSuppressCursorMove provides suppressCursorMove,
                        // 符号页收起时主键盘从「返回」那个位置扩开（键缝动效的切换扩散，用户 11-22）。
                        LocalKeyboardCoveredBySymbols provides symbolPageShown,
                        // 有笔画时删除键先删笔画（见 SpaceStroke 里的两个钩子）：26 键、九键的删除键路径都先问它们。
                        LocalStrokeFilterBackspace provides strokeBackspace,
                        LocalStrokeDeleteRelease provides strokeRelease,
                        // 抬手解锁手写那一层「摘空后不再碰正文」（见 HandwritingDelete）。
                        LocalHandwritingDeleteRelease provides handwritingDelete::release,
                        // 横滑删除：有笔画删笔画、候选栏上有手写候选删手写，都没有照旧交给服务层。
                        LocalDeleteDrag provides letterDeleteDrag,
                        // 笔在键盘上写字开着：笔的轨迹不算滑行（笔写字或按手指按键，见 penKeyboardInk）。
                        LocalPenWritesOnKeyboard provides (keyboardInk?.pen == true),
                        LocalUnifiedKeyOverlayHost provides unifiedKeyOverlayHost,
                    ) {
                        // 辅助码的笔画 + 声调小键盘盖在键区上（AuxCodeController 开了「辅」且用小键盘时）。
                        val auxPad by remember(candidateState) {
                            derivedStateOf { candidateState.value.auxCodePad }
                        }
                        // 「打拼音时划笔画」（键上滑动选「笔画筛选」，KeySlide.STROKE）：打拼音时在键区短划一笔，
                        // 判出的笔形走笔画统一出口 [CandidateBarSources.pushCandidateStroke]（打拼音时交给引擎，
                        // 引擎收不了的才回落本地串）。
                        // 只看当前键盘投影过的偏好：strokeAssistSlideActive 只在当前键盘选了 STROKE 时为真，与它冲突的滑行、
                        // 九键滑动/拂动、合并键选字母在设置层已互斥，不用逐个判。这里只守几条：
                        // - 笔画输入手势（strokeInputEnabled）开着时这一笔归 keyboardStrokeInput，否则同一次触摸会被两套笔画手势各判一遍、发出两笔；
                        // - 辅小键盘盖在键区上（auxPad）时点的是小键盘的键，不接；键盘预览态不接；手写候选在屏时不接（同上游）；
                        // - 只在正在组词（isComposing）时接，只剩联想词与空闲时都不接，键上滑动照旧出角标。
                        val strokeSlideOn by remember(
                            candidateState,
                            inputPreferences.strokeAssistSlideActive,
                            state.isAsciiMode,
                            state.inputProfile,
                            auxPad,
                            candidateStrokeTable,
                            showHandwritingCandidates,
                            strokeInputEnabled,
                            previewLetterLayout,
                        ) {
                            derivedStateOf {
                                inputPreferences.strokeAssistSlideActive && !state.isAsciiMode && !auxPad &&
                                    com.kingzcheung.xime.settings.LayoutFeatures.supports(
                                        com.kingzcheung.xime.settings.LayoutFeature.KEY_SLIDE_STROKE, state.inputProfile) &&
                                    candidateStrokeTable != null && !showHandwritingCandidates.value &&
                                    candidateState.value.isComposing && !previewLetterLayout && !strokeInputEnabled
                            }
                        }
                        // 键区此刻是否由「打拼音时划笔画」接管，按上游约定提供给键帽（[LocalStrokeAssistSlideActive]）：
                        // compositionLocalOf 跟着「在不在组词」变，只有读它的地方重组。目前键帽不读它（见 KeyButton 注释）。
                        CompositionLocalProvider(LocalStrokeAssistSlideActive provides strokeSlideOn) {
                        // weight 从键区提到这层 Box：键区原来就是这一格的唯一占用者，权重改挂在盒子上，
                        // 辅助码关着时盒子只装键区一个孩子，键区的尺寸、位置与点击区域与改动前一致。
                        // 笔写字、防手掌放在最外面：先于笔画滑动、滑行和按键看到触摸。
                        // 键区短划挂在 Box 上：只在键区这一格接笔，不碰候选栏与底栏；它与 [keyboardStrokeInput] 二选一（见 strokeSlideOn）。
                        Box(Modifier.weight(1f).registerUnifiedKeyOverlayHost(unifiedKeyOverlayHost)
                            .penKeyboardInk(inputPreferences.penKeyboardInk, keyboardInk, keyboardPalm)
                            .keyboardStrokeAssistGesture(
                                enabled = strokeSlideOn,
                                onStroke = { code -> candidateBarSources.pushCandidateStroke(code, callbacks, state) },
                                onInk = ::updateCandidateStrokeInk,
                            )) {
                        KeyboardLayoutScreen(
                            keyboardState = keyboardState,
                            uiState = stableUnderlayState,
                            candidateState = candidateState,
                            handwritingBlocked = handwritingBlocked,
                            viewModel = viewModel,
                            spaceStroke = spaceStrokeController,
                            gestureAreas = strokeAreas,
                            // 同一个清手写信号也交给 26 键：撤预览、确认上屏、切面板这些时刻，
                            // 只清队列不够，会话语迹得一起收掉（见 KeyboardLayout 里那个 LaunchedEffect）。
                            handwritingClearSignal = handwritingClearSignalState,
                            callbacks = if (previewLetterLayout) remember { KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}) }
                                else callbacks,
                            onKeyPress = stableKeyboardPress,
                            // 尺寸由外层 Box 给（weight 在盒子上），这里铺满盒子即可，不再自己带 weight。
                            modifier = Modifier.fillMaxSize()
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
                                val composing = handwritingBlocked.value
                                if (KeyboardHandwritingTrace.ENABLED) {
                                    KeyboardHandwritingTrace.recognition(
                                        preview = false,
                                        segments = segments.size,
                                        composing = composing,
                                        codeLength = candidateState.value.inputText.length,
                                    )
                                }
                                if (!composing) {
                                    handwritingPending.append(segments)
                                    refreshHandwritingCandidates("append")
                                }
                            },
                            // 边写边识别的预览：每笔抬手先认一遍，结果暂放到候选栏。
                            // 停顿到了走上面的 append，append 会把预览撤掉再追加（不会重复）。
                            onKeyboardHandwritingPreview = { segments ->
                                val composing = handwritingBlocked.value
                                if (KeyboardHandwritingTrace.ENABLED) {
                                    KeyboardHandwritingTrace.recognition(
                                        preview = true,
                                        segments = segments.size,
                                        composing = composing,
                                        codeLength = candidateState.value.inputText.length,
                                    )
                                }
                                if (!composing) {
                                    handwritingPending.preview(segments)
                                    refreshHandwritingCandidates("preview")
                                }
                            },
                        )
                        if (auxPad && !previewLetterLayout) AuxCodePad(
                            onKeyPress = { key -> callbacks.onKeyPress(key, false) },
                            onKeyPressDown = callbacks.onKeyPressDown,
                            onKeyRelease = callbacks.onKeyRelease,
                            onDelete = {
                                if (keyboardState !is KeyboardLayoutState.T9Pinyin) {
                                    callbacks.onKeyPress("delete", false)
                                } else {
                                    t9Delete(t9Controller, callbacks) { callbacks.onKeyPress(it, false) }
                                }
                            },
                            showStrokes = inputPreferences.auxCodeStroke,
                            showTones = inputPreferences.auxCodeTone,
                            keyBackgroundColor = keyBgColor, keyTextColor = keyTextColor,
                            specialKeyBackgroundColor = specialKeyBgColor, specialKeyTextColor = specialKeyTextColor,
                            panelColor = keyboardBgColor,
                            modifier = Modifier.matchParentSize(),
                        )
                        // 笔写的字画在键帽上面，不接触摸。
                        if (keyboardInk?.pen == true) KeyboardInkOverlay(keyboardInk, Modifier.matchParentSize())
                        }
                        }
                        KeyboardBottomLiftStrip(
                            state = state, viewModel = viewModel, callbacks = callbacks, inputPreferences = inputPreferences,
                            palette = palette, page = page, keyboardState = keyboardState, handwritingPending = handwritingPending,
                            clearHandwriting = { clearHandwriting("bottom_lift") }, onHapticFeedback = onHapticFeedback,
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
                        expandedCandidateBar = {
                            KeyboardCandidateBarSlot(
                                barPage = underlyingPage,
                                page = page,
                                inputs = candidateBarInputs,
                            )
                        },
                        panelBackgroundColor = keyboardBgColor,
                        sessionKey = state.inputSessionId,
                        bottomPaddingDp = 0,
                        onKeyPress = { key ->
                            when (key) {
                                "expand" -> callbacks.onHandwritingExpand?.invoke(true)
                                "collapse" -> callbacks.onHandwritingExpand?.invoke(false)
                                "delete" -> when {
                                    // 已定稿的摘一个；只有预览的这批笔迹还没定下来，整份作废（走 clearHandwriting 才连会话语迹一起清）
                                    handwritingPending.hasConfirmed -> {
                                        handwritingPending.deleteLast()
                                        refreshHandwritingCandidates("delete")
                                    }
                                    handwritingPending.hasCandidates -> clearHandwriting("discard")
                                    else -> callbacks.onKeyPress("delete", false)
                                }
                                "clear_all", "clear_composition" -> {
                                    if (handwritingPending.hasCandidates) clearHandwriting("clear_key")
                                    else callbacks.onKeyPress(key, false)
                                }
                                // 板上没笔迹时的删除键撤回：放回上次清空的文字；还有没选的手写候选时不动，免得插到候选前面。
                                "undo_clear" -> if (!handwritingPending.hasCandidates) callbacks.onKeyPress("undo_clear", false)
                                "symbol" -> { clearHandwriting("panel"); viewModel.showOverlay(OverlayRoute.Symbol) }
                                "number" -> { clearHandwriting("panel"); viewModel.enterPanel(PanelType.NUMBER) }
                                "ime_switch" -> {
                                    // 与其他键盘同一个语言键：按设置在语言间来回切（以前写死切到英文，切过去就回不来）
                                    clearHandwriting("ime_switch")
                                    callbacks.onKeyPress("ime_switch", false)
                                }
                                // 有候选时空格只确认候选，不再多打一个空格；没有候选才打空格。
                                // 英文的空格本来就是词与词的分隔：确认候选后照样打一个空格（否则整句英文一个空格都没有）
                                "space" -> if (handwritingPending.hasCandidates) {
                                    confirmHandwriting()
                                    if (state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH) callbacks.onCommitText?.invoke(" ")
                                } else callbacks.onCommitText?.invoke(" ")
                                "enter" -> { confirmHandwriting(); callbacks.onKeyPress("enter", false) }
                                else -> { confirmHandwriting(); callbacks.onCommitText?.invoke(key) }
                            }
                        },
                        onNewCharacter = { handwritingPending.newInk() },
                        pendingTail = { handwritingPending.tail() },
                        onRecognition = { segments ->
                            if (segments.any { it.replacesPending }) handwritingPending.clear()
                            handwritingPending.append(segments)
                            refreshHandwritingCandidates("append")
                        },
                        // 边写边识别：每写完一笔候选栏就换成当前笔迹的结果，点它直接上屏并清掉笔迹
                        onPreview = { segments ->
                            handwritingPending.preview(segments)
                            refreshHandwritingCandidates("preview")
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
                        clearHandwriting = { clearHandwriting("bottom_lift") }, onHapticFeedback = onHapticFeedback,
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
                clearHandwriting = { clearHandwriting("bottom_lift") }, onHapticFeedback = onHapticFeedback,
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
            CompositionLocalProvider(LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
                LocalCandidateBarScale provides candidateBarScaleState.floatValue) {
                // The closing curtain retains its content. A quick reopen must start a new list.
                key(candidatePageOpening, state.inputSessionId) {
                    ExpandedCandidatePage(candidateBarSources, expandedCandidatePage)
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
                    KeyboardCandidateBarSlot(
                        barPage = toolbarPage,
                        page = page,
                        inputs = candidateBarInputs,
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

    // 卡片之上的提示与确认层（长按提示气泡、语音提示、忘记撤销、整句模型、方案部署、等待方案、
    // 被拒的上屏文本、长按删除候选的确认卡）整段搬进 [KeyboardSceneNoticeLayers]：
    // 这些层只按一两个颜色和几个状态画，搬出去以后主界面块不必为它们的中途值留寄存器。
    KeyboardSceneNoticeLayers(
        scene = this@KeyboardViewSceneContent,
        keyTextColor = keyTextColor,
        keyboardBgColor = keyboardBgColor,
        keyboardContext = keyboardContext,
        deletePendingState = deletePendingState,
    )

    // 覆盖面板（菜单、剪贴板、表情、符号、工具面板……）整段搬进 [KeyboardOverlayPanel]：
    // 十来个路由分支各自带的回调与颜色只在那一层用，不留在主界面块里。
    KeyboardOverlayPanel(
        scene = this@KeyboardViewSceneContent,
        keyboardBgColor = keyboardBgColor,
        keyBgColor = keyBgColor,
        keyTextColor = keyTextColor,
        accentColor = accentColor,
        specialKeyBgColor = specialKeyBgColor,
        specialKeyTextColor = specialKeyTextColor,
        panelMaterial = panelMaterial,
        menuQuickActions = menuQuickActions,
        unusedQuickActions = unusedQuickActions,
        quickAction = { id -> quickAction(id) },
        quickActionListedInArrange = { id -> quickActionListedInArrange(id) },
        toolbarFeedback = toolbarFeedback,
        keyboardContext = keyboardContext,
        kbShadow = kbShadow,
        kbKey = kbKey,
        renderedBottomPaddingDp = renderedBottomPaddingDp,
        aboveCandidateBarPx = aboveCandidateBarPx,
        handwritingOverlaySlot = handwritingOverlaySlot,
        candidateZoom = candidateZoom,
        symbolPageSwap = symbolPageSwap,
        page = page,
        candidateBarScaleState = candidateBarScaleState,
    )
    InlineQuickActionOverlay(inlineEditor, toolbarQuickActions + menuQuickActions, showInlineSaveHint,
        keyBgColor, keyTextColor, accentColor, showEditHint = showInlineEditHint)
    // 画在面板之后：从菜单或打开着的面板上点「无痕」时，确认卡也在最上面。
    if (incognitoConfirm) {
        KeyboardConfirmCard(
            title = "开启无痕模式？",
            message = "开启后打字不学新词、不调选词顺序，新复制的内容不会记进剪贴板；已有的剪贴板记录照常能用。再点一次「无痕」就关闭。",
            confirmLabel = "开启",
            destructive = false,
            tag = "incognito-confirm",
            modifier = Modifier.matchParentSize(),
            checkboxLabel = "下次不再提示",
            checked = incognitoDontAskAgain,
            onCheckedChange = { incognitoDontAskAgain = it },
            onCancel = { onHapticFeedback?.invoke(); incognitoConfirm = false; incognitoDontAskAgain = false },
            onConfirm = {
                onHapticFeedback?.invoke()
                if (incognitoDontAskAgain) SettingsPreferences.setSkipIncognitoConfirm(quickContext, true)
                incognitoConfirm = false
                incognitoDontAskAgain = false
                SettingsPreferences.setIncognito(quickContext, true)
            })
    }
    // 键上方的贴纸层（Cj KeyboardView 5118–5125）：上边沿能探出的已由容器超界带画在卡片之上，卡片内只留其余。
    val frontInCardStickers = if (showStickersHere) {
        if (topOverhangDp > 0) activeStickers.filter { !it.behindKeys && !it.allowTopOverhang }
        else activeStickers.filter { !it.behindKeys }
    } else emptyList()
    if (frontInCardStickers.isNotEmpty()) {
        StudioStickerLayer(stickers = frontInCardStickers, bottomInsetPx = stickerBottomInsetPx)
    }
    }
}

/**
 * 候选栏的状态载体：场景里那一批状态（候选数据、滑行预览、语音、展开页…）直接从场景取，
 * 调用方只交手里的状态对象。装在这里而不在界面块里，界面块不必为十多个入参留出一长段连续寄存器。
 */
@Composable
private fun KeyboardViewScene.rememberCandidateBarSources(
    candidateStrokeChars: MutableState<String>,
    deletePendingState: MutableState<DeletePendingWord?>,
    preeditEditSessionState: MutableState<com.kingzcheung.xime.rime.PinyinEditSession?>,
    handwritingCandidatesState: MutableState<List<String>>,
    sentence: SentenceEditState,
    preeditOrigin: MutableState<PreeditOrigin?>,
    candidateBarScaleState: MutableFloatState,
): CandidateBarSources = CandidateBarSources(
    candidateState = candidateState,
    glideRimePreview = glideRimePreview,
    glideEnglishPreview = glideEnglishPreview,
    glideCandidatePreview = glideCandidatePreview,
    candidateStrokeChars = candidateStrokeChars,
    voiceAmplitudeState = voiceAmplitudeState,
    voiceSpectrumState = voiceSpectrumState,
    predictionTransition = predictionTransition,
    candidatePageExpandedState = candidatePageExpandedState,
    candidatePageOpeningState = candidatePageOpeningState,
    candidateStripExtendedState = candidateStripExtendedState,
    singleCharFilterState = singleCharFilterState,
    deletePendingState = deletePendingState,
    preeditEditSessionState = preeditEditSessionState,
    handwritingCandidatesState = handwritingCandidatesState,
    sentence = sentence,
    preeditOrigin = preeditOrigin,
    candidateBarScaleState = candidateBarScaleState,
)

/**
 * 展开候选页的按值输入：场景里的会话状态与回调从场景取，句内编辑那两个入口函数在这里从 [sentence] 接上，
 * 调用方只交这一页自己的那几个值。和 [rememberCandidateBarSources] 同理，界面块不为那一长串入参留寄存器。
 */
@Composable
private fun KeyboardViewScene.rememberExpandedCandidatePageContext(
    keyboardState: KeyboardLayoutState,
    underlyingPage: KeyboardPage,
    candidateStrokeTable: CandidateStrokeTable?,
    keyboardBgColor: Color,
    candidateTextColor: Color,
    keyBgColor: Color,
    accentColor: Color,
    renderedBottomPaddingDp: Int,
    panelMaterial: Modifier,
    sentence: SentenceEditState,
    sentenceContext: android.content.Context,
    handwritingCandidatesShown: State<Boolean>,
): ExpandedCandidatePageContext = ExpandedCandidatePageContext(
    keyboardState = keyboardState,
    state = state,
    viewModel = viewModel,
    callbacks = callbacks,
    inputPreferences = inputPreferences,
    t9Controller = t9Controller,
    underlyingPage = underlyingPage,
    candidateStrokeTable = candidateStrokeTable,
    keyboardBgColor = keyboardBgColor,
    candidateTextColor = candidateTextColor,
    keyBgColor = keyBgColor,
    accentColor = accentColor,
    renderedBottomPaddingDp = renderedBottomPaddingDp,
    panelMaterial = panelMaterial,
    onHapticFeedback = onHapticFeedback,
    sentenceOptionsState = sentence.optionsState,
    refreshSentenceWords = { owner -> sentence.refreshWords(owner, callbacks) },
    selectSentenceCandidate = { candidate -> sentence.selectCandidate(candidate, false, callbacks, viewModel, sentenceContext) },
    handwritingCandidatesShown = handwritingCandidatesShown,
)

/**
 * 键盘卡片之上的提示与确认层：长按提示气泡、语音提示、忘记撤销、整句模型未就绪、方案部署、等待方案、
 * 被拒的上屏文本、长按删除候选的确认卡。都只按一两个颜色和几个状态画，和按键区分开放在这一层，
 * 主界面块就不必为这些提示的中途值各留一个寄存器。
 * 场景里的会话状态、回调与各层的锚点位置取进来当局部名，正文与搬来之前一字不差。
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.KeyboardSceneNoticeLayers(
    scene: KeyboardViewScene,
    keyTextColor: Color,
    keyboardBgColor: Color,
    keyboardContext: android.content.Context,
    deletePendingState: MutableState<DeletePendingWord?>,
) {
    val state = scene.state
    val viewModel = scene.viewModel
    val callbacks = scene.callbacks
    val candidateState = scene.candidateState
    val previewLetterLayout = scene.previewLetterLayout
    val onPreviewArrangePositioned = scene.onPreviewArrangePositioned
    val onHapticFeedback = scene.onHapticFeedback
    val bottomLiftLeftHint = scene.bottomLiftLeftHint
    val bottomLiftLeftBounds = scene.bottomLiftLeftBounds
    val bottomLiftRightHint = scene.bottomLiftRightHint
    val bottomLiftRightBounds = scene.bottomLiftRightBounds
    val bottomLiftHintHostBounds = scene.bottomLiftHintHostBounds
    val toolbarClipboardHint = scene.toolbarClipboardHint
    val toolbarClipboardBounds = scene.toolbarClipboardBounds
    var deletePending by deletePendingState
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
        if (!scene.topNoticeBandAllowed) {
            KeyboardVoiceNoticeLayer(notice, keyTextColor, keyboardBgColor, callbacks.onDismissVoiceNotice)
        }
    }

    if (!scene.topNoticeBandAllowed) {
        // 长按删除候选后的「已忘记… 撤销」一行；改画到卡片上沿之外以后这里不再出。
        state.forgetUndoMessage?.let { message ->
            KeyboardForgetUndoLayer(
                message,
                keyTextColor,
                keyboardBgColor,
                callbacks.onUndoForget.takeIf { com.kingzcheung.xime.service.CandidateForgetUndo.canUndo.value },
                callbacks.onDismissForgetUndo,
            )
        }
    }
    // 轻量版整句模型没装好：不打字时键盘顶上一行进度（12-14 他）。同上，单独一个函数。
    KeyboardSentenceModelNoticeLayer(candidateState, state.inputSessionId,
        !scene.topNoticeBandAllowed && !previewLetterLayout && onPreviewArrangePositioned == null && !state.isVoiceMode &&
            state.voiceNotice == null && state.forgetUndoMessage == null,
        keyTextColor, keyboardBgColor, keyboardContext)

    // 点了还在部署的方案：只在键盘上方一行转圈说在准备，不盖住键盘；好了自动换上（用户 11-23）。
    state.schemePreparing?.let { name ->
        SplitGapTouchCover()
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

    KeyboardDeployOverlay(state, keyboardBgColor, keyTextColor, callbacks.onSwitchKeyboard, callbacks.onHideKeyboard,
        engineUnavailable = state.engineUnavailable, onBasicText = callbacks.onBasicText,
        onBasicKeyCode = callbacks.onBasicKeyCode, onRetryEngine = callbacks.onRetryEngine)

    // 长按候选忘掉学习记录：键盘视图内确认覆盖层（同窗口不夺焦点，
    // 避免焦点型弹窗导致 IME 被系统收起）；确认后按来源分发——
    // 候选栏走当前页索引，展开页走全局索引。
    deletePending?.let { pending ->
        ForgetLearningConfirm(pending.word, pending.message, Modifier.matchParentSize(),
            onCancel = { onHapticFeedback?.invoke(); deletePending = null },
            onConfirm = { onHapticFeedback?.invoke(); deletePending = null; pending.onConfirm() },
            // 联想词「不再推荐」复用这一张卡：标题与按钮换成屏蔽的说法，其余一字不改。
            title = pending.title,
            confirmLabel = pending.confirmLabel,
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
            },
            swapChars = pending.swap?.words,
            onSwapChar = { char ->
                // 换同音字打开的是展开页里的同音字列表，不收起展开页。
                onHapticFeedback?.invoke(); deletePending = null
                pending.swap?.reselect?.invoke(char)
            },
            tones = pending.tones?.variants,
            onTone = { toned -> onHapticFeedback?.invoke(); deletePending = null; pending.tones?.pick?.invoke(toned) })
    }
}

/**
 * 覆盖面板这一层：候选页与覆盖页共用的揭幕宿主，以及按当前路由摆进去的菜单、OCR、方案列表、皮肤选择、
 * 剪贴板、工具栏排列、编辑键盘、表情、符号、分词、剪贴板翻译与工具面板。
 * 每个分支各自带的颜色、回调与修饰符只在那一支里用，整段搬来这里以后，主界面块不为一棵路由树留寄存器。
 * 场景里的面板开关、路由与回调取进来当局部名，正文与搬来之前一字不差。
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.KeyboardOverlayPanel(
    scene: KeyboardViewScene,
    keyboardBgColor: Color,
    keyBgColor: Color,
    keyTextColor: Color,
    accentColor: Color,
    specialKeyBgColor: Color,
    specialKeyTextColor: Color,
    panelMaterial: Modifier,
    menuQuickActions: List<ToolbarAction>,
    unusedQuickActions: List<ToolbarAction>,
    quickAction: (String) -> ToolbarAction?,
    /** 排列页只列当前键盘会出现的入口（见 KeyboardView 里的同名判断）。 */
    quickActionListedInArrange: (String) -> Boolean,
    toolbarFeedback: () -> Unit,
    keyboardContext: android.content.Context,
    kbShadow: com.kingzcheung.xime.settings.KeyboardShadowConfig,
    kbKey: com.kingzcheung.xime.settings.KeyboardKeyConfig,
    renderedBottomPaddingDp: Int,
    aboveCandidateBarPx: MutableIntState,
    handwritingOverlaySlot: HandwritingPanelSlot?,
    candidateZoom: Float,
    symbolPageSwap: Boolean,
    page: KeyboardPage,
    candidateBarScaleState: MutableFloatState,
) {
    val state = scene.state
    val viewModel = scene.viewModel
    val callbacks = scene.callbacks
    val onPreviewArrangePositioned = scene.onPreviewArrangePositioned
    val onHapticFeedback = scene.onHapticFeedback
    val overlayReveal = scene.overlayReveal
    val overlayVisibility = scene.overlayVisibility
    val pickedKaomoji = scene.pickedKaomoji
    val retainedOverlay = scene.retainedOverlay
    // A route change replaces only the panel content, never restarts the reveal host.
    val overlayBarHeight = (candidateBarHeightDp(candidateBarScaleState.floatValue * candidateZoom) +
        state.preeditStripDp).dp
    KeyboardPanelReveal(
        visible = page is KeyboardPage.Overlay,
        modifier = (handwritingOverlaySlot?.let { slot ->
            Modifier.align(Alignment.BottomCenter).absoluteOffset(x = slot.offsetXDp.dp).width(slot.widthDp.dp)
                .height((slot.heightDp - candidateBarHeightDp(candidateBarScaleState.floatValue * candidateZoom)).coerceAtLeast(0f).dp)
        } ?: Modifier.fillMaxSize()
            .belowCandidateBar(aboveCandidateBarPx, overlayBarHeight))
            .testTag("keyboard-overlay"),
        visibility = overlayVisibility,
        revealState = overlayReveal,
    ) {
    // 面板里换页（菜单进剪贴板、表情和符号互换等）新页快速淡入；符号页打开没有揭幕，打开本身也淡入。
    Box(Modifier.fillMaxSize().then(if (state.themeId == com.kingzcheung.xime.ui.theme.TransparentGlassTheme.ID &&
        retainedOverlay?.route is OverlayRoute.Symbol) Modifier else Modifier.cySwapFadeIn(retainedOverlay?.route?.let { it::class },
        fadeOnFirst = symbolPageSwap, slideDp = 8.dp))) {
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
                schemaSwitches = state.schemaSwitches,
                onToggleSchemaSwitch = callbacks.onToggleSchemaSwitch,
                modifier = panelMaterial.fillMaxSize().padding(bottom = renderedBottomPaddingDp.dp)
            )
            is OverlayRoute.SkinPicker -> com.kingzcheung.xime.ui.menubar.SkinPickerView(
                backgroundColor = keyboardBgColor,
                accentColor = accentColor,
                keyTextColor = keyTextColor,
                keyBgColor = keyBgColor,
                onApplied = { viewModel.closeOverlay() },
                onOpenSettings = {
                    viewModel.closeOverlay()
                    val entry = com.kingzcheung.xime.ui.settings.SettingsSearchIndex
                        .firstOrNull { it.title == "本地皮肤保存位" }
                    if (entry != null) {
                        com.kingzcheung.xime.ui.settings.SettingsSearchFocus.open(entry)
                        callbacks.onSettingsPage?.invoke(entry.target)
                    } else {
                        callbacks.onSettings?.invoke()
                    }
                },
                onHapticFeedback = onHapticFeedback,
                modifier = panelMaterial.fillMaxSize(),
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
                onTranslateText = { text ->
                    val handler = callbacks.onClipboardTranslate
                    if (handler != null) handler(text)
                    else viewModel.pushOverlay(OverlayRoute.ClipboardTranslate(text))
                },
                phrases = p.route.phrases,
                // 记录下的小块（他 12-13）：和整条一样按粘贴上屏、听「上屏后自动关闭」，带着原文判断固定/分组的私密上屏。
                onSelectPart = callbacks.onClipboardPartSelect?.let { select -> { part: String, source: String ->
                    callbacks.onClipboardRecordCommitted?.invoke()
                    select(part, source)
                    if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(keyboardContext)) viewModel.leaveClipboard()
                } },
                onFeedback = toolbarFeedback,
            )
            is OverlayRoute.ToolbarCustomize -> ToolbarCustomizeView(
                toolbarButtons = state.toolbarButtons,
                menuButtons = state.menuButtons,
                // 排列页只列当前键盘工具栏／菜单里真会出现的入口，与菜单一致；置灰保留的手势项不因非 null 混进来。
                isShown = { quickActionListedInArrange(it) },
                isActive = { quickAction(it)?.active == true },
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
                onAddPersonalKaomoji = callbacks.onAddPersonalKaomoji,
                // 面板停在哪儿（页签、分类、滚动位置）存在面板外面：进搜索时面板要离开界面，回来照它复原。
                memory = viewModel.expressionPanel,
                // 放大镜：进搜索区（搜索区画在键盘主体上方，面板这时收起来）。
                onSearchToggle = { viewModel.toggleEmojiSearch() },
            )
            // 底栏「中文」「123」是 KeyButton，松手震动靠 LocalKeyReleaseFeedback（11-23 平板实测只震一下）；
            // 符号格是点按（松手才出字、才震），不走这里，不会震两次。
            // 符号页也提供整图覆盖的坐标宿主（Cj KeyboardView 4884–4924），符号键照画同一张整图。
            is OverlayRoute.Symbol -> {
                val symbolOverlayHost = remember { UnifiedKeyOverlayHost() }
                CompositionLocalProvider(
                    LocalKeyReleaseFeedback provides callbacks.onKeyRelease,
                    LocalUnifiedKeyOverlayHost provides symbolOverlayHost,
                ) { SymbolKeyboardLayout(
                onKeyPressDown = callbacks.onKeyPressDown,
                onKeyRelease = callbacks.onKeyRelease,
                isFloatingMode = state.isFloatingMode,
                onSelectExact = { symbol ->
                    (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(symbol)
                },
                onSelect = { symbol ->
                    // 删除键的清空、撤回同其他键盘（11-05「部分页面的删除键功能缺失」）。
                    // 空格、回车也是按键动作，不能把代号当文本上屏。
                    // 按键音和振动已在按下时给（onKeyPressDown），这里不再补一次振动。
                    if (isSymbolPanelKeyAction(symbol)) {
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
                modifier = panelMaterial.fillMaxWidth().fillMaxHeight().registerUnifiedKeyOverlayHost(symbolOverlayHost),
                onHapticFeedback = onHapticFeedback,
            ) }
            }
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
            is OverlayRoute.ClipboardTranslate -> ClipboardTranslateView(
                text = p.route.text,
                backgroundColor = keyboardBgColor,
                textColor = keyTextColor,
                accentColor = accentColor,
                cardBgColor = keyBgColor,
                onBack = { viewModel.backFromOverlay() },
                onInsert = { translated ->
                    callbacks.onClipboardRecordCommitted?.invoke()
                    (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(translated)
                    if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(keyboardContext)) viewModel.leaveClipboard()
                    else viewModel.backFromOverlay()
                },
                onCopy = { translated ->
                    val copy = callbacks.onClipboardTranslateCopy
                    if (copy != null) copy(translated)
                    else com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(keyboardContext)
                        .copyToSystemClipboard(translated)
                },
                onOpenApiSettings = callbacks.onOpenTranslateSettings,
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
    splitOuterDp: Float?,
    onSplitOuterChange: (Float) -> Unit,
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
        splitOuterDp = splitOuterDp,
        onSplitOuterChange = onSplitOuterChange,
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
 * 联想词的「不再推荐」也走这一张（[title]／[confirmLabel] 换字），不另起一套弹窗。
 */
@Composable
internal fun ForgetLearningConfirm(word: String, message: String?, modifier: Modifier,
    onCancel: () -> Unit, onConfirm: () -> Unit, pinned: Boolean? = null, onPin: () -> Unit = {},
    parts: List<String>? = null, onPart: (Int) -> Unit = {},
    pinnedPlace: Int = 0, placeHere: Int = 0, onPinHere: () -> Unit = {},
    swapChars: List<String>? = null, onSwapChar: (Int) -> Unit = {},
    /** 长按候选里能换肤色的表情：原色和 5 种肤色，点一个上屏那个（[onTone]）。 */
    tones: List<String>? = null, onTone: (String) -> Unit = {},
    title: String? = null, confirmLabel: String? = null) {
    if (pinned == null && tones.isNullOrEmpty()) {
        KeyboardConfirmCard(
            title = title ?: "忘掉学习",
            message = message ?: "忘掉「$word」的学习记录？词库里本来有的词会回到原来的位置，自己打出来的新词会消失。",
            confirmLabel = confirmLabel ?: "忘掉",
            destructive = true,
            tag = "forget-learning-confirm",
            modifier = modifier, onCancel = onCancel, onConfirm = onConfirm,
            parts = parts, onPart = onPart)
        return
    }
    // 用户 11-16：说明太长、按钮名不合适。改成图标加短名「固定首位」「固定当前位置(N)」「取消固定」「忘记」，
    // 一行排开都看得见；说明只在已固定时留一行「已固定在第 N 位」。
    val here = pinned == false && placeHere >= 2
    val actions = buildList {
        // 不能固定（[pinned] 为 null）时只有表情肤色才走到这里：不出固定按钮。
        when (pinned) {
            true -> add(PinCardAction("取消固定", "forget-learning-confirm-extra", PinCardIcon.Unpin, onClick = onPin))
            false -> {
                add(PinCardAction("固定首位", "forget-learning-confirm-extra", PinCardIcon.Pin, onClick = onPin))
                if (here) add(PinCardAction("固定当前位置($placeHere)", "forget-learning-confirm-extra2",
                    PinCardIcon.PinAt(placeHere), onClick = onPinHere))
            }
            null -> Unit
        }
        add(PinCardAction("忘记", "forget-learning-confirm-forget", PinCardIcon.Forget, destructive = true, onClick = onConfirm))
    }
    CandidatePinCard(word, message ?: if (pinned == true && pinnedPlace >= 1) "已固定在第 $pinnedPlace 位" else null,
        actions, modifier, onCancel, parts, onPart, swapChars, onSwapChar, tones, onTone)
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
    onCancel: () -> Unit, parts: List<String>?, onPart: (Int) -> Unit,
    swapChars: List<String>? = null, onSwapChar: (Int) -> Unit = {},
    tones: List<String>? = null, onTone: (String) -> Unit = {}) {
    SplitGapTouchCover()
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
                    if (!tones.isNullOrEmpty()) {
                        Text("点一个肤色上屏", style = MaterialTheme.typography.bodySmall, color = cardColors.text.copy(alpha = .7f))
                        Spacer(Modifier.height(6.dp))
                        EmojiToneChips(tones, cardColors.text, tag, onTone)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (!parts.isNullOrEmpty()) {
                        Text("点一个词重选", style = MaterialTheme.typography.bodySmall, color = cardColors.text.copy(alpha = .7f))
                        Spacer(Modifier.height(6.dp))
                        SentencePartChips(parts, cardColors.text, tag, onPart)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (!swapChars.isNullOrEmpty()) {
                        Text("点一个字换同音字", style = MaterialTheme.typography.bodySmall, color = cardColors.text.copy(alpha = .7f))
                        Spacer(Modifier.height(6.dp))
                        SentencePartChips(swapChars, cardColors.text, "$tag-char", onSwapChar)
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

/** 长按表情卡片里的一行肤色：等宽排开，一个格子一个表情，点了上屏它。 */
@Composable
private fun EmojiToneChips(tones: List<String>, textColor: Color, tag: String, onTone: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        tones.forEachIndexed { i, tone ->
            Box(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(textColor.copy(alpha = .08f))
                    .clickable { onTone(tone) }
                    .padding(vertical = 8.dp)
                    .testTag("$tag-tone-$i"),
                contentAlignment = Alignment.Center
            ) { Text(tone, fontSize = 24.sp, lineHeight = 28.sp, maxLines = 1) }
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
    parts: List<String>? = null, onPart: (Int) -> Unit = {},
    /** 复选框（无痕的「下次不再提示」）：和取消、确认排成一行；要显示时两个按钮之外不能再有附加按钮。 */
    checkboxLabel: String? = null, checked: Boolean = false, onCheckedChange: ((Boolean) -> Unit)? = null) {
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
                if (checkboxLabel != null && onCheckedChange != null && extraLabel == null && extra2Label == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onCheckedChange(!checked) }
                                )
                                .testTag("$tag-checkbox"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                modifier = Modifier.size(18.dp),
                                colors = CheckboxDefaults.colors(
                                    uncheckedColor = cardColors.text.copy(alpha = 0.6f),
                                ),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = checkboxLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = cardColors.text.copy(alpha = 0.85f),
                                maxLines = 1,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onCancel, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                Text("取消", color = cardColors.text.copy(alpha = .7f))
                            }
                            TextButton(onClick = onConfirm, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else cardColors.text)
                            }
                        }
                    }
                } else {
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
}

/** 长按删除待确认项：词文本 + 用户确认后执行的删除动作（候选栏/展开页/物理键盘候选窗共用）。 */
internal data class DeletePendingWord(
    val word: String,
    /** 弹窗说明；为空时用词库学习的说明。 */
    val message: String? = null,
    /** 引擎候选的固定按钮；null＝不显示（手写候选、没在组词）。 */
    val pin: PinChoice? = null,
    /** 长按首选整句时拆出的词；null＝不是整句（不显示）。 */
    val parts: SentenceParts? = null,
    /** 九键长按首选：首选里能换同音字的每个字，点了就换那个字；null＝不显示。 */
    val swap: SentenceParts? = null,
    /** 长按候选里的表情：它的肤色（原色在前），点一个上屏那个肤色；null＝不是能换肤色的表情（不显示）。 */
    val tones: EmojiTones? = null,
    /** 卡片标题与确认按钮上的字；null＝沿用「忘掉学习／忘掉」（长按候选、忘词那条）。 */
    val title: String? = null,
    val confirmLabel: String? = null,
    val onConfirm: () -> Unit,
)

/** 候选里的表情能换的肤色（[com.kingzcheung.xime.data.EmojiSkinTone.variants]），和点了某个肤色后怎么上屏。 */
internal class EmojiTones(val variants: List<String>, val pick: (String) -> Unit)

/**
 * 候选里的表情（「候选里显示表情」）长按换肤色（12-07 他：「调整颜色的那种 emoji 可以支持长按」）：候选栏上表情最多一个
 * （引擎 emoji_limit.h），肤色不一个个摆出来，长按这一个表情在卡片里选。不是能换肤色的表情、不在组词时不出。
 */
internal fun emojiTones(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState, word: String,
    profile: com.kingzcheung.xime.settings.InputProfile, pick: (String) -> Unit): EmojiTones? {
    if (callbacks.onEmojiCandidateTone == null || !cs.isComposing) return null
    // 所有布局都有（LayoutFeatures 里不对布局提要求），走同一个登记，布局矩阵测试才管得到它。
    if (!com.kingzcheung.xime.settings.LayoutFeatures.supports(com.kingzcheung.xime.settings.LayoutFeature.CANDIDATE_EMOJI, profile)) return null
    val variants = com.kingzcheung.xime.data.EmojiSkinTone.variants(word).takeIf { it.size > 1 } ?: return null
    return EmojiTones(variants, pick)
}

/** 长按首选整句：拆出的词，以及点了第几个词后去重选。 */
internal class SentenceParts(val words: List<String>, val reselect: (Int) -> Unit)

/**
 * 首选是引擎组出来的整句（两个词以上）时拆成词；其它候选、拿不到（引擎正忙）都不拆。
 * 26 键全拼和双拼用首选上的拖选改局部（PR #363），不再出拆词；其它方案或物理键盘候选窗没有拖选时出拆词。
 */
internal fun sentenceParts(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState,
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

/**
 * 九键长按首选（他 12-07「九键也能长按换字」）：卡片上多一排首选里的字，点一个字就用原句的读音换同音字。
 * 以前单字长按、短句长按只出「固定首位」卡片，换同音字只能在 5 个字以上的首选上往上拖。
 * 只给九键全拼正在组词的首选；没有能换的汉字（英文、数字）时为 null。
 */
private fun t9SameReadingSwap(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState,
    word: String, first: Boolean, profile: com.kingzcheung.xime.settings.InputProfile, asciiMode: Boolean,
    open: (Int, Int) -> Unit): SentenceParts? {
    if (asciiMode || !usesT9DragReselect(profile) || callbacks.onOpenSentenceEdit == null) return null
    if (!first || !cs.isComposing || cs.candidates.firstOrNull() != word) return null
    val spans = t9SwappableCharacters(word).takeIf { it.isNotEmpty() } ?: return null
    return SentenceParts(spans.map { word.substring(it.first, it.last + 1) }) { target ->
        val span = spans.getOrNull(target) ?: return@SentenceParts
        if (callbacks.isCandidateSnapshotCurrent(cs)) open(span.first, span.last + 1)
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
internal class PinChoice(val pinned: Boolean, val pinnedPlace: Int = 0, val placeHere: Int = 0,
    val applyHere: (() -> Unit)? = null, val apply: () -> Unit)

/** 引擎候选长按时查一次固定状态；拿不到（没在组词、引擎正忙）就不显示固定按钮。 */
internal fun pinChoice(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState, word: String): PinChoice? {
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
        onTranslateText = callbacks.onClipboardTranslate,
        keepQueryOnDispose = true, liveQuery = query, showControls = showControls,
        onFeedback = { callbacks.onKeyPressDown?.invoke("toolbar") },
        modifier = Modifier.fillMaxSize().graphicsLayer {
            translationY = (1f - reveal.value) * size.height
            alpha = reveal.value
        },
    )
    }
}

/**
 * 「键盘滑动」移光标：在键盘上横着滑过「键盘面板滑动光标」的起滑距离后按格移动光标。字母键盘（含九键、笔画）和数字页、常用符号页共用这一套；
 * 以前只有字母键盘接了，切到数字页、常用符号页就滑不动（用户反馈 10-31「左右快捷横移在部分界面不可用」）。
 * [suppressCursorMove] 由页面里的语言键、退格左滑等置位，按在这些键上的那根手指不当成移光标。
 * 一指按住 Shift、另一指在键盘上滑是选中文字，同长按空格移光标（用户 11-22）；跟哪根手指见 [KeyboardSwipeFingers]。
 * 只认真按着的 Shift：单次大写（含句首自动大写）亮着时滑动照旧只移光标，不变成选中。
 */
@Composable
internal fun keyboardSwipeCursor(onCursorMove: ((Int) -> Unit)?, inputPreferences: KeyboardInputPreferences,
    suppressCursorMove: androidx.compose.runtime.MutableState<Boolean>): Modifier {
    val currentOnCursorMove = rememberUpdatedState(onCursorMove)
    val cursorUnitPx = rememberCursorUnitPx()
    val cursorRootView = LocalView.current.rootView
    if (onCursorMove == null || inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD) return Modifier
    return Modifier.pointerInput(inputPreferences.cursorStepDp, inputPreferences.cursorSwipeLines, cursorUnitPx) {
        val fallbackStepPx = inputPreferences.cursorStepDp * cursorUnitPx
        val activationThresholdPx = KEYBOARD_SWIPE_CURSOR_START_DP.dp.toPx()
        awaitEachGesture {
            suppressCursorMove.value = false
            val first = awaitFirstDown(requireUnconsumed = false)
            val fingers = KeyboardSwipeFingers<androidx.compose.ui.input.pointer.PointerId>()
            fingers.onEvent(listOf(first.id), suppressCursorMove.value, active = false)
            var trackedId = fingers.tracked
            var origin = first.position
            var isCursorGesture = false
            var cursorSteps = CursorStepAccumulator(fallbackStepPx)
            var lastX = first.position.x
            fun stopCursor(uptimeMillis: Long?) {
                if (isCursorGesture) {
                    uptimeMillis?.let { SpaceAfterCursorGuard.mark(it) }
                    SpaceCursorShift.end()
                }
                isCursorGesture = false
            }

            try {
                do {
                    // 未起滑前走 Main，让 Shift、语言键与键内手势先判；一旦进入移光标改走 Initial，
                    // 跨行纵向偏移时不丢失捕获，也防止子按键在抬手时误出字或误触角标（#933）。
                    val pass = if (isCursorGesture) androidx.compose.ui.input.pointer.PointerEventPass.Initial
                        else androidx.compose.ui.input.pointer.PointerEventPass.Main
                    val event = awaitPointerEvent(pass)
                    val downs = event.changes.filter { it.pressed && !it.previousPressed }
                    fingers.onEvent(downs.map { it.id }, suppressCursorMove.value, isCursorGesture)
                    if (fingers.tracked != trackedId) {
                        trackedId = fingers.tracked
                        downs.firstOrNull { it.id == trackedId }?.let {
                            origin = it.position
                            lastX = it.position.x
                            cursorSteps = CursorStepAccumulator(fallbackStepPx)
                        }
                    }
                    val change = trackedId?.let { id -> event.changes.firstOrNull { it.id == id } }
                    if (change != null && change !in downs) {
                        val dx = change.position.x - origin.x
                        val dy = change.position.y - origin.y
                        if (!change.pressed) {
                            if (isCursorGesture) change.consume()
                            stopCursor(change.uptimeMillis)
                            fingers.release(change.id)
                            trackedId = null
                        } else if (change.isConsumed && !isCursorGesture) {
                            // 键自己接走了这根手指（退格左滑、角标上下滑等）：这根不再移光标，同原来。
                            stopCursor(null)
                            fingers.release(change.id)
                            trackedId = null
                        } else if (isCursorGesture || keyboardSwipeHorizontal(dx, dy)) {
                            if (!isCursorGesture && kotlin.math.abs(dx) > activationThresholdPx) {
                                isCursorGesture = true
                                lastX = change.position.x
                                // 按住 Shift 滑是选中；单次大写不算（见上）。
                                SpaceCursorShift.begin(oneShotShift = false)
                                CursorLineMetrics.request()
                            }

                            if (isCursorGesture) {
                                change.consume()
                                cursorSteps.stepPx = lineCursorStepPx(cursorRootView.width / 2f,
                                    inputPreferences.cursorSwipeLines, CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                                val steps = cursorSteps.move(change.position.x - lastX)
                                lastX = change.position.x
                                if (steps != 0) currentOnCursorMove.value?.invoke(steps)
                            }
                        }
                    }
                    // 还有手指按着（比如按住 Shift 的那根）就接着等：松开滑动的手指再滑一次照样能移、能选。
                } while (event.changes.any { it.pressed })
            } finally {
                if (isCursorGesture) SpaceCursorShift.end()
            }
        }
    }
}

/** 工具栏上这个插件的按钮对应的面板正开着：再点是关，按钮亮着。 */
internal fun toolPanelOpenFor(visible: Boolean, openPluginId: String, pluginId: String): Boolean =
    visible && openPluginId == pluginId

/** 这条提示水平方向滑走多远算「滑走」（12-11）：跟手走到这里就收起，不到就弹回原位。 */
private const val FORGET_UNDO_SWIPE_DISMISS_DP = 48

/**
 * 键盘顶上的一行语音提示：和忘记撤销提示同一位置、同样能左右滑走（滑走只收起提示）。
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.KeyboardVoiceNoticeLayer(
    message: String, keyTextColor: Color, keyboardBgColor: Color, onDismiss: (() -> Unit)? = null,
) {
    val swipeScope = rememberCoroutineScope()
    val dismissOnSwipe: () -> Unit = onDismiss ?: {}
    val dismissAtPx = with(LocalDensity.current) { FORGET_UNDO_SWIPE_DISMISS_DP.dp.toPx() }
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(message) { settleJob?.cancel(); swipeOffsetPx = 0f }
    Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
        Row(Modifier.padding(8.dp)
            .graphicsLayer { translationX = swipeOffsetPx }
            .background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
            .then(if (onDismiss == null) Modifier else Modifier.pointerInput(onDismiss) {
                detectHorizontalDragGestures(
                    onDragStart = { settleJob?.cancel() },
                    onDragCancel = {
                        settleJob = swipeScope.launch {
                            animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                        }
                    },
                    onDragEnd = {
                        if (abs(swipeOffsetPx) >= dismissAtPx) {
                            dismissOnSwipe()
                        } else {
                            settleJob = swipeScope.launch {
                                animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        swipeOffsetPx += dragAmount
                    },
                )
            })
            .padding(horizontal = 12.dp, vertical = 6.dp).testTag("voice-notice"),
            verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = keyTextColor, fontSize = 13.sp, maxLines = 2)
        }
    }
}

/**
 * 长按删除候选后盖在键盘顶上的一行：说删掉了什么，右边「撤销」（12-07）。和语音提示同一个位置、同一个样子；
 * 只盖这一行，下面的键照常能按（按键、选字就收起，见 CandidateForgetUndo）。
 * 12-11：这一行能像通知一样左右滑走，向左向右都算；滑走只收起提示，刚删的词库结果不动。
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.KeyboardForgetUndoLayer(
    message: String, keyTextColor: Color, keyboardBgColor: Color, onUndo: (() -> Unit)?,
    onDismiss: (() -> Unit)? = null,
) {
    // 手势挂在这一行上，不挂外面 matchParentSize 的 Box：那层是整块键盘的覆盖层，挂上去会吃掉下面按键的
    // 点击和滑动。跟手时只改平移、不淡出（用户 12-11：滑到后半段发涩，也不要透明度）；没滑够松手弹回原位。
    val swipeScope = rememberCoroutineScope()
    val dismissOnSwipe: () -> Unit = onDismiss ?: {}
    val dismissAtPx = with(LocalDensity.current) { FORGET_UNDO_SWIPE_DISMISS_DP.dp.toPx() }
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(message) { settleJob?.cancel(); swipeOffsetPx = 0f }
    Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
        Row(Modifier.padding(8.dp)
            // 只改 graphicsLayer 的平移：每帧只重画，不重新测量/重新放置，也不加透明图层（12-11 用户：后半段发涩）。
            .graphicsLayer { translationX = swipeOffsetPx }
            .background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
            .then(if (onDismiss == null) Modifier else Modifier.pointerInput(onDismiss) {
                detectHorizontalDragGestures(
                    // 起滑时先停掉上一次的回弹，免得动画和跟手抢着写同一个位置。
                    onDragStart = { settleJob?.cancel() },
                    onDragCancel = {
                        settleJob = swipeScope.launch {
                            animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                        }
                    },
                    onDragEnd = {
                        // 滑够阈值：收回提示（和 3 秒到时、按键收起同一条路，dismiss() 本身幂等）。
                        if (abs(swipeOffsetPx) >= dismissAtPx) {
                            dismissOnSwipe()
                        } else {
                            settleJob = swipeScope.launch {
                                animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        swipeOffsetPx += dragAmount
                    },
                )
            })
            .padding(start = 12.dp).testTag("forget-undo"), verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = keyTextColor, fontSize = 13.sp, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
            if (onUndo != null) TextButton(onClick = onUndo, modifier = Modifier.testTag("forget-undo-action")) {
                Text("撤销", color = keyTextColor, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            } else Spacer(Modifier.width(12.dp))
        }
    }
}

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
    // 切换输入法：弹系统的输入法选择器，走语言键「弹系统输入法」同一个回调，不另写一套。
    // 顺序和语言键那条一样：先振动，再把没上屏的内容交出去，最后才弹选择器。
    // 不先交的话，系统选择器弹出的瞬间输入法失焦，预编辑里的半截编码、手写页的笔迹就没了。
    val switchImeFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        val handwritingOnScreen = (underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING) ||
            handwritingPending.size > 0
        if (handwritingOnScreen) clearHandwriting() else callbacks.onCommitTypedBeforeModeChange?.invoke()
        callbacks.onSwitchKeyboard?.invoke()
    }
    // 表情：和工具栏那一枚同一个浮层入口，开着就关。
    val openEmojiFromBottomLift: () -> Unit = {
        onHapticFeedback?.invoke()
        viewModel.toggleOverlay(OverlayRoute.Emoji)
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
        // 和工具栏那一枚表情按钮同一个判定：面板盖着表情，或者表情里正在搜。
        BottomLiftAction.EMOJI -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Emoji ||
            state.emojiSearchVisible
        BottomLiftAction.VOICE -> state.isVoiceMode || state.voiceSticky
        BottomLiftAction.LANGUAGE -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.SchemaList
        // 系统输入法列表是系统弹窗，拿不到状态；常用语模式活在剪贴板面板内部，键盘侧读不到。
        // 这两项不在键盘侧另建跨界面状态，一律不亮。
        BottomLiftAction.IME_SWITCH, BottomLiftAction.FAVORITES, BottomLiftAction.HIDE_KEYBOARD -> false
    }
    BottomLiftSpacer(
        heightDp = heightDp,
        cursorEnabled = cursorEnabled,
        onCursorMove = callbacks.onCursorMove,
        actionsVisible = inputPreferences.bottomLiftActions,
        actionsEnabled = actionsEnabled,
        leftAction = inputPreferences.bottomLiftLeftAction,
        rightAction = inputPreferences.bottomLiftRightAction,
        sidePaddingDp = inputPreferences.bottomLiftSidePadding,
        leftActive = bottomLiftActionActive(inputPreferences.bottomLiftLeftAction),
        rightActive = bottomLiftActionActive(inputPreferences.bottomLiftRightAction),
        textColor = palette.text,
        accentColor = palette.accent,
        onSwitchLanguage = switchLanguageFromBottomLift,
        onOpenLanguageList = openLanguageListFromBottomLift,
        onSwitchIme = switchImeFromBottomLift,
        onOpenClipboard = openClipboardFromBottomLift,
        onOpenFavorites = openFavoritesFromBottomLift,
        onToggleVoice = toggleVoiceFromBottomLift,
        onOpenEmoji = openEmojiFromBottomLift,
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
        // 颜文字草稿只存个人颜文字列表，标题与剪贴板/常用语表单分开；其余来源由待处理表单决定。
        val formTitle = if (state.kaomojiDraft) "添加颜文字" else when (favoriteStore.peekPendingForm()) {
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
            singleLineEditor = state.kaomojiDraft,
            hintText = if (state.kaomojiDraft) "输入颜文字" else "输入剪贴板内容",
            emptyErrorText = if (state.kaomojiDraft) PersonalKaomoji.RejectReason.EMPTY.message
                else ClipboardDraftSaveResult.EMPTY_TEXT.errorMessage,
            errorText = state.quickSendFormError,
            onErrorChange = { message -> callbacks.onQuickSendFormErrorChange?.invoke(message) },
            onClose = { text: String, code: String ->
                if (state.kaomojiDraft) {
                    // 颜文字草稿只写个人颜文字列表；不碰剪贴板分组、常用语与待处理标记。
                    val message = saveKaomojiDraft(clipboardContext, text)
                    if (message == null) callbacks.onHideQuickSendForm?.invoke()
                    else {
                        callbacks.onQuickSendFormErrorChange?.invoke(message)
                        QuickSendFormEditTextHolder.editText?.requestFocus()
                    }
                } else {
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
                        callbacks.onQuickSendFormErrorChange?.invoke(result.errorMessage)
                        QuickSendFormEditTextHolder.editText?.requestFocus()
                    }
                }
            },
            onCancel = {
                if (!state.kaomojiDraft) {
                    clipboardGroups.takeAddTarget()
                    favoriteStore.clearPendingForm()
                }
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
    engineUnavailable: Boolean = false,
    onBasicText: ((String) -> Unit)? = null,
    onBasicKeyCode: ((Int) -> Unit)? = null,
    onRetryEngine: (() -> Unit)? = null,
) {
    var deployNoticeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.isDeploying) {
        deployNoticeVisible = false
        if (state.isDeploying) {
            kotlinx.coroutines.delay(DEPLOY_NOTICE_DELAY_MS)
            deployNoticeVisible = true
        }
    }
    // 卡住了（12-07 群友：更新后一直在加载，等了大半天，重启手机才好）：三分钟没有任何进展就给「重新启动输入法」，
    // 效果和重启手机一样，不用真去重启手机。进展看准备的每一步、编译时 build 目录里的文件，正常编译会不断写文件，一般不会误给；真点了，librime 按校验和判断，编好的词库不重编。
    var stalled by remember { mutableStateOf(false) }
    // 只在盖着时看进展：平时设置里编译词库不该让键盘跟着重组。
    val progress = if (state.isDeploying)
        com.kingzcheung.xime.rime.PreparationProgress.state.collectAsStateWithLifecycle().value else null
    val lastProgressAt = progress?.lastChangeAt ?: 0L
    LaunchedEffect(state.isDeploying, lastProgressAt) {
        stalled = false
        if (!state.isDeploying) { deployOverlaySince = 0L; return@LaunchedEffect }
        val now = android.os.SystemClock.elapsedRealtime()
        if (deployOverlaySince == 0L) deployOverlaySince = now
        val quietSince = maxOf(deployOverlaySince, lastProgressAt)
        kotlinx.coroutines.delay((quietSince + DEPLOY_STALL_MS - now).coerceAtLeast(0L))
        stalled = true
        val seconds = (android.os.SystemClock.elapsedRealtime() - quietSince) / 1000
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.kingzcheung.xime.service.ImeRestart.logStall(seconds)
        }
    }
    // 等了多久，每秒走一次；只在盖着时走。
    var now by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.isDeploying) {
        while (state.isDeploying) {
            now = android.os.SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(1_000L)
        }
    }
    val since = deployOverlaySince
    // 这次盖上以后报过的进度才显示：上一次准备留下的记录不算。
    val freshProgress = progress?.takeIf { since > 0L && it.lastChangeAt >= since }
    val stepLine = freshProgress?.let { progressState ->
        val step = progressState.step?.takeIf { it != com.kingzcheung.xime.rime.PreparationProgress.Step.DONE }
        listOfNotNull(step?.let { "第 ${it.ordinal + 1}/${com.kingzcheung.xime.rime.PreparationProgress.Step.entries.size - 1} 步 ${it.label}" },
            progressState.detail.takeIf { it.isNotEmpty() }).joinToString("：")
    }.orEmpty()
    val slow = state.isDeploying && since > 0L && now - since >= DEPLOY_SLOW_MS
    val slowReport = if (slow && progress != null) com.kingzcheung.xime.rime.PreparationProgress.slowReport(
        progress, com.kingzcheung.xime.BuildConfig.VERSION_NAME, since, now) else ""
    val context = androidx.compose.ui.platform.LocalContext.current
    // 正在算的是导入方案在合并键布局上的拼写索引，而且开着「滑动精确选字母」：这就是慢的原因，直接告诉用户去哪关。
    val slowCause = if (!slow) "" else freshProgress?.detail?.let(com.kingzcheung.xime.rime.PreparationProgress::targetOf)
        ?.takeIf { com.kingzcheung.xime.settings.DoublePinyinSchemes.importedLayoutBase(it) != null &&
            com.kingzcheung.xime.settings.DoublePinyinSchemes.importedExactSwipe(context) }
        ?.let { "这是导入方案在合并键布局上的拼写索引，开着「滑动精确选字母」时要算几分钟。嫌慢可在「布局管理」里关掉这个开关" }.orEmpty()
    LaunchedEffect(slow) {
        if (slow) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.kingzcheung.xime.rime.PreparationProgress.logSlow(
                com.kingzcheung.xime.rime.PreparationProgress.slowReport(
                    com.kingzcheung.xime.rime.PreparationProgress.state.value,
                    com.kingzcheung.xime.BuildConfig.VERSION_NAME, since, android.os.SystemClock.elapsedRealtime()))
        }
    }
    if (state.isDeploying) {
        SplitGapTouchCover()
        // 引擎连着失败或卡住：不再盖一张只能等的加载页，给不经过引擎的基础键盘，照样能打字（12-13 P0 排查 R02）。
        if (engineUnavailable && onBasicText != null && onBasicKeyCode != null) {
            Box(Modifier.fillMaxWidth().fillMaxHeight().testTag("deploy-overlay")) {
                BasicFallbackKeyboard(state.deploymentMessage.ifEmpty { "输入法引擎没能启动，先用基础键盘打字" },
                    keyTextColor, keyboardBgColor.copy(alpha = 0.97f), onBasicText, onBasicKeyCode, onRetryEngine, onSwitchKeyboard)
            }
            return
        }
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
                // 正在做哪一步、哪个文件（和设置向导第 2 步同一份进度）。
                if (stepLine.isNotEmpty()) Text(
                    text = stepLine,
                    color = keyTextColor.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("deploy-step")
                )
                if (isError) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在自动处理，未就绪前无法输入",
                        color = keyTextColor.copy(alpha = 0.5f),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                } else if (slowReport.isEmpty()) {
                    // 等久了换成下面那一行定位信息，键盘高度有限，不两段都放。
                    Text(
                        text = "首次使用或更新后需要一点时间，完成后自动恢复键盘；期间的按键不会补输入",
                        color = keyTextColor.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                    )
                }
                if (slowReport.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "比平时久。把这一页截图发给开发者就能定位：\n$slowReport" +
                            if (slowCause.isEmpty()) "" else "\n$slowCause",
                        color = keyTextColor.copy(alpha = 0.85f),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("deploy-slow")
                    )
                }
                if (stalled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "好几分钟没有进展了。点「重新启动输入法」，和重启手机一样，词库和学习记录不会丢",
                        color = keyTextColor.copy(alpha = 0.85f),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (stalled) TextButton(onClick = { com.kingzcheung.xime.service.ImeRestart.restart() },
                        modifier = Modifier.testTag("deploy-restart")) {
                        Text("重新启动输入法", color = keyTextColor)
                    }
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

/**
 * 候选展开页：候选栏的在位展开态（顶部即真实候选栏），只负责页内的渲染。揭幕那一层
 * （[KeyboardPanelReveal]）与它的修饰符留在调用点，位置和层级都不变。
 *
 * 这块原先写在 [KeyboardView] 函数体里的局部组合 lambda（renderExpandedCandidates）中，外面套一层
 * [KeyboardPanelReveal]。父方法里长期存活的东西每一样都占一个寄存器，270 行的正文连同它内部那些
 * 闭包一起搬出来以后，父方法在调用点只需要握着 [sources] 与 [env] 两个引用。
 *
 * 候选状态统一走 [sources] 一个参数：可见候选、关联词、修订号、是否使用展开态、句内编辑这几项
 * 都被候选栏与展开页共用，传的是状态对象本身，取值仍然发生在展开页自己的组合范围里，所以一次按键
 * 不会连带重组整块键盘。其余输入按值打一份在 [env] 里。
 *
 * 函数开头把它们接回与原块同名的局部变量，因此正文逐字未改，remember 的 key 与副作用时机也都留在原处。
 */
@Composable
private fun ExpandedCandidatePage(
    // 候选状态载体：与候选栏共用同一个实例（见 [CandidateBarSources]）。
    sources: CandidateBarSources,
    // 这一块要用的其余输入：布局、界面状态、回调、配色、底部留白、句内编辑入口。
    env: ExpandedCandidatePageContext,
) {
    // 接回与原块同名的局部变量：字段与原状态是同一个对象，读写时机与搬之前一致。
    val candidateState = sources.candidateState
    val candidateStrokeChars = sources.candidateStrokeChars
    var candidatePageOpening by sources.candidatePageOpeningState
    val singleCharFilter by sources.singleCharFilterState
    var deletePending by sources.deletePendingState
    val visibleBarCandidates by sources.sentence.visibleBarCandidatesState
    val visibleBarAssociations by sources.sentence.visibleBarAssociationsState
    val visibleBarCandidateRevision by sources.sentence.visibleBarCandidateRevisionState
    val visibleBarUsesExpanded by sources.sentence.visibleBarUsesExpandedState
    val sentenceEdit by sources.sentence.editState
    val sentenceCode by sources.sentence.codeState
    val sentenceWords by sources.sentence.wordsState
    val sentenceWordsCode by sources.sentence.wordsCodeState
    val sentenceWordsSelection by sources.sentence.wordsSelectionState
    var sentenceSelected by sources.sentence.selectedState
    val sentenceOptions by env.sentenceOptionsState
    val keyboardState = env.keyboardState
    val state = env.state
    val viewModel = env.viewModel
    val callbacks = env.callbacks
    val inputPreferences = env.inputPreferences
    val t9Controller = env.t9Controller
    val underlyingPage = env.underlyingPage
    val candidateStrokeTable = env.candidateStrokeTable
    val keyboardBgColor = env.keyboardBgColor
    val candidateTextColor = env.candidateTextColor
    val keyBgColor = env.keyBgColor
    val accentColor = env.accentColor
    val renderedBottomPaddingDp = env.renderedBottomPaddingDp
    val panelMaterial = env.panelMaterial
    val onHapticFeedback = env.onHapticFeedback
    val refreshSentenceWords = env.refreshSentenceWords
    val selectSentenceCandidate = env.selectSentenceCandidate
    val showHandwritingCandidates by env.handwritingCandidatesShown
    val pageContext = LocalContext.current
    val cs = candidateState.value
    // 候选展开页：候选栏的在位展开态（顶部即真实候选栏，实时跟随编码/删除变化）。
    // 数据源为服务层的跨页全量候选（expandedCandidates），行分组惰性渲染
    // （LazyColumn 只画可见行），可上下滑动 + 翻页键滚动一屏，不驱动 rime 翻页。
    val allExpanded = candidateState.value.expandedCandidates
    // 左栏符号复刻当前键盘左栏：九键/笔画各自的可自定义 side_symbols
    // （configVersion 参与重组，保证设置改动后刷新）；其余布局用默认快捷符号。
    // 默认标点跟着全角/半角，和键盘左栏同一份（SideSymbolTarget.defaults，GitHub 620）：1.16.13 起与键盘左栏同源，
    // 不再读那两份只在设置里存的旧值，否则开着全角时两边点出来的标点不一样。
    val configVersion by KeysConfigHelper.configVersion.collectAsStateWithLifecycle()
    val railFullWidth = LocalKeyboardPunctuation.current?.full ?: true
    val customRailSymbols = remember(configVersion, keyboardState, railFullWidth) {
        when (keyboardState) {
            is KeyboardLayoutState.T9Pinyin -> SideSymbolTarget.T9.defaults(railFullWidth)
            is KeyboardLayoutState.Stroke -> SideSymbolTarget.STROKE.defaults(railFullWidth)
            else -> null
        }
    }
    val isT9Layout = keyboardState is KeyboardLayoutState.T9Pinyin
    val syllableRevision = candidateState.value.engineRevision
    // 九键左边本来就是拼音栏（LayoutFeatures 里登记的例外）；别的布局，内置、自建、合并键都有。
    val canChooseSyllable = sentenceEdit == null && !isT9Layout && !state.isAsciiMode &&
        com.kingzcheung.xime.settings.LayoutFeatures.supports(
            com.kingzcheung.xime.settings.LayoutFeature.SYLLABLE_RAIL, state.inputProfile) &&
        state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
        state.inputProfile.capabilities.editablePinyin && candidateState.value.isComposing
    val merged14 = state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
    // 选音和撤销已经返回新一版读音时留到下一帧：换码后旧快照不再暴露，退格也不会误删原码。
    var syllableSnapshot by remember(state.inputSessionId, state.currentSchemaId, merged14, canChooseSyllable) {
        mutableStateOf<com.kingzcheung.xime.rime.PinyinSyllableChoices?>(null)
    }
    val syllableChoices = syllableSnapshot?.takeIf { it.engineRevision == syllableRevision }
    // 查询简拼读音时既不露出会直接上屏的符号，也不沿用上一次输入的可点选项。
    var syllablePending by remember(state.inputSessionId, state.currentSchemaId, merged14, syllableRevision, canChooseSyllable) {
        mutableStateOf(canChooseSyllable && syllableSnapshot?.engineRevision != syllableRevision &&
            callbacks.onRequestPinyinSyllables != null)
    }
    var syllableRequest by remember { mutableIntStateOf(0) }
    var pendingEdit by remember { mutableStateOf<PendingSyllableEdit?>(null) }
    DisposableEffect(state.inputSessionId, state.currentSchemaId, merged14, canChooseSyllable) {
        onDispose { pendingEdit = null }
    }
    fun currentSyllable(owner: com.kingzcheung.xime.rime.PinyinSyllableChoices): Boolean {
        val current = candidateState.value
        return current.isComposing && owner.inputSessionId == state.inputSessionId &&
            owner.schemaId == state.currentSchemaId &&
            owner.engineRevision == current.engineRevision && owner.inputText == current.inputText
    }

    /**
     * 一次读音编辑：[index] 为空表示撤销。同一刻只发一次，连按退格累加到这次编辑的删除次数上，
     * 等它回来按最新的锁定数接着处理；换码或换输入框之后到达的回复直接丢掉。
     */
    fun editSyllable(owner: com.kingzcheung.xime.rime.PinyinSyllableChoices, index: Int?, deletes: Int = 0) {
        val edit = PendingSyllableEdit(owner, deletes)
        pendingEdit = edit
        fun finish(updated: com.kingzcheung.xime.rime.PinyinSyllableChoices?, notConsumed: Boolean = false) {
            if (pendingEdit !== edit) return
            pendingEdit = null
            // 选音被拒（回复空）时原快照仍有效；换码后才到达的失败回调不能触发普通删除。
            val next = updated ?: owner
            if (!currentSyllable(next)) return
            syllableSnapshot = next
            if (owner.inputText != next.inputText) return
            if (notConsumed) edit.deletes++
            if (edit.deletes == 0) return
            if (!notConsumed && next.chosen > 0 && callbacks.onUndoPinyinSyllable != null) {
                editSyllable(next, null, edit.deletes - 1)
            } else {
                repeat(edit.deletes) { if (currentSyllable(next)) callbacks.onKeyPress("delete", false) }
            }
        }
        if (index != null) callbacks.onSelectPinyinSyllable?.invoke(owner, index) { finish(it) }
        else callbacks.onUndoPinyinSyllable?.invoke(owner, { finish(null, notConsumed = true) }) { finish(it) }
    }
    LaunchedEffect(canChooseSyllable, syllableRevision, state.inputSessionId, state.currentSchemaId, merged14) {
        val request = ++syllableRequest
        if (pendingEdit?.owner?.engineRevision != syllableRevision) pendingEdit = null
        if (syllablePending) callbacks.onRequestPinyinSyllables?.invoke(syllableRevision) { choices ->
            if (request == syllableRequest && candidateState.value.engineRevision == syllableRevision) {
                syllableSnapshot = choices
                syllablePending = false
            }
        }
        try { kotlinx.coroutines.awaitCancellation() }
        finally { if (request == syllableRequest) syllableRequest++ }
    }

    /** 展开页退格：有笔画先退笔画；九键走 T9 撤销；其余先撤销最后选的读音，真的没东西可撤才删字。 */
    fun deleteInExpandedPage() {
        if (candidateStrokeChars.value.isNotEmpty()) {
            candidateStrokeChars.value = candidateStrokeChars.value.dropLast(1)
            return
        }
        if (isT9Layout && sentenceEdit?.t9SameReading == true) {
            // 九键换同字开着稿子：这一下退格归草稿，不去动底下的数字串（底下的九键正常是直接删）。
            if (!sources.sentence.applyingState.value) {
                sources.sentence.closeEdit(callbacks)
                viewModel.setCandidatePageExpanded(false)
            }
            return
        }
        if (isT9Layout) {
            t9Controller.onDeleted { result ->
                when (result) {
                    T9InputController.DeleteResult.UNDO_COMMIT -> t9Controller.clearRimeAndResend()
                    T9InputController.DeleteResult.NOT_CONSUMED -> callbacks.onKeyPress("delete", false)
                    else -> {}
                }
            }
            return
        }
        val snapshot = syllableSnapshot
        val edit = pendingEdit
        // 正在补辅助码 / 筛字时退格是删辅助码，不先撤销选的读音。
        val hasAux = candidateState.value.auxCodeOpen || candidateState.value.auxCodeLabel.isNotEmpty()
        if (!hasAux && edit != null && edit.owner.letterGroup == null && currentSyllable(edit.owner)) {
            // 上一次编辑还没回来：这一下排到同一次编辑后面，等它返回最新的锁定数再接。
            edit.deletes++
        } else if (!hasAux && snapshot != null && snapshot.chosen > 0 && currentSyllable(snapshot) &&
            callbacks.onUndoPinyinSyllable != null) {
            editSyllable(snapshot, null)
        } else {
            callbacks.onKeyPress("delete", false)
        }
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
    val expandedAuxRevision = com.kingzcheung.xime.rime.AuxCodeComments.revision
    val expandedAuxActive = com.kingzcheung.xime.rime.AuxCodeComments.isActive
    // 日语候选的释义读音（1.16.13）：和中文释义同一个位置。
    val glossExpandedJapanese = !state.isAsciiMode && state.inputProfile.language == InputLanguage.JAPANESE &&
        com.kingzcheung.xime.settings.SettingsPreferences.isJapaneseCandidateReadingsEnabled(pageContext)
    val expandedJaRevision = com.kingzcheung.xime.gloss.JapaneseDictionary.revision
    val japaneseKanjiRevision = com.kingzcheung.xime.handwriting.JapaneseKanjiReadings.revision
    // 拆字注音：展开页这批候选的注释已被服务层换成读音（见 RadicalReading.shouldShowInExpanded），
    // 英文释义不能再顶掉它。
    val radicalReadingExpanded = shouldShowInExpanded(pageContext, isRadicalSession(cs.inputText, cs.isRadicalLookup))
    // 展开页和上面的候选栏是两个组合范围，笔画串得在这里单独读一次（为空表示没画）。
    val strokePagePrefix = candidateStrokeChars.value
    // 笔画筛开关与候选栏同一份（1.16.13）：四个笔画开关（笔画输入、空格键笔画筛选、候选页笔画按钮、打拼音时划笔画）
    // 任一开着就允许显示。
    val strokePageShown = expandedStrokeFilterShown(
        isAsciiMode = state.isAsciiMode,
        showHandwritingCandidates = showHandwritingCandidates,
        hasStrokeTable = candidateStrokeTable != null,
        isChinese = state.inputProfile.language == InputLanguage.CHINESE,
        strokeToneEnabled = inputPreferences.auxCodeStroke,
        strokeAssistSlideEnabled = inputPreferences.strokeAssistSlideActive,
        strokeInputEnabled = inputPreferences.strokeInput,
        spaceStrokeFilterEnabled = inputPreferences.spaceStrokeFilter,
    )
    // 「允许显示」与「正在按本地串筛」的分别：底部笔画行、候选栏笔画手势只看允许（见 strokePageShown），
    // 还没画过笔画、或者笔画已经交给引擎（本地串为空）时也要显示，点了才画得出第一笔。
    // 而按本地串筛候选、藏联想、退格清笔画要有本地笔画串才算数：笔画交给引擎时是引擎那边在筛，不经这里。
    val strokePageActive = strokePageShown && strokePagePrefix.isNotEmpty() && candidateStrokeTable != null
    val currentEntries = remember(allExpanded, singleCharFilter, visibleBarCandidates, glossExpanded, glossExpandedJapanese,
        expandedGlossRevision, expandedJaRevision, japaneseKanjiRevision, expandedAuxRevision, expandedAuxActive,
        strokePagePrefix, strokePageActive, radicalReadingExpanded, candidateStrokeTable) {
        val base = ExpandedCandidatePager.filterIndices(allExpanded, singleCharFilter)
        // 展开页再接一层笔画筛（首字前缀，和收起态同一个判定）。码表在界面层，
        // 不往服务层的分页器里传；筛完仍带全局原索引，点选不用改。
        // 一条都不剩就退回不筛，和收起态一致：画错一笔不该看到一个空页面。
        val table = candidateStrokeTable
        val indices = if (!strokePageActive || table == null) base
            else base.filter { table.matches(allExpanded[it].text, strokePagePrefix) }.takeIf { it.isNotEmpty() } ?: base
        indices.map { gi ->
            val comment = allExpanded[gi].comment
            CandidateEntry(allExpanded[gi].text,
                when {
                    radicalReadingExpanded -> comment
                    glossExpanded && expandedAuxActive -> com.kingzcheung.xime.rime.AuxCodeComments.annotate(allExpanded[gi].text, comment)
                    glossExpanded -> CandidateGlossary.annotate(allExpanded[gi].text, comment)
                    glossExpandedJapanese -> com.kingzcheung.xime.gloss.JapaneseDictionary.annotate(listOf(allExpanded[gi].text), listOf(comment)).first()
                    else -> comment
                }, gi)
        }.let { entries ->
            // Exclude only the exact rendered bar prefix while keeping the expanded-only extras the bar skipped.
            val expandedOnlyIndices = allExpanded.indices.filterTo(HashSet()) { allExpanded[it].expandedOnly }
            remainingCandidates(entries, visibleBarCandidates, expandedOnlyIndices)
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
                split = inputPreferences.splitKeyboardEnabled && supportsSplitKeyboard(state.currentSchemaId, ascii),
                // 底排「紧凑一行」时模式键更宽：展开候选页的左右栏要跟着对齐。
                compact = inputPreferences.compactBottomRow,
                customLayout = custom)
        }
    }
    val barAssociationCount = visibleBarAssociations.size
    // 栏里的联想序号：英文打字时第一个是已打的原词（[associationWordAt] 同一规矩），展开页接着往下排。
    val barAssociationWords = if (cs.showsTypedEnglishWord)
        listOf(cs.pendingEnglishText) + cs.associationCandidates else cs.associationCandidates
    // 笔画在筛时候选栏里没有联想，展开页也不列：栏里的位序那时和引擎位序对不上，接着排会接错项。
    val strokeHidesAssociations = strokePageActive
    // 有笔画时展开页退格键的滑动全部变成清笔画；没笔画时传 null，展开页的手势一点不变。
    val clearStrokeFilter: (() -> Unit)? = if (strokePagePrefix.isEmpty()) null else ({ sources.clearCandidateStroke() })
    // 九键长按卡片上点一个字（他 12-07「九键也能长按换字」）：和首选上拖单字同一条路，用原句的字界和读音换同音字。
    fun openT9SameReading(start: Int, end: Int, snapshot: CandidateState) {
        callbacks.onOpenSentenceEdit?.invoke(start, end, snapshot.engineRevision) { owner ->
            if (owner != null && callbacks.isCandidateSnapshotCurrent(snapshot))
                sources.sentence.begin(owner, callbacks, viewModel)
            else if (callbacks.isCandidateSnapshotCurrent(snapshot))
                android.widget.Toast.makeText(pageContext, "这句话暂时无法按字对应编码", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    CandidatePage(
        state = CandidatePageState(
            candidates = sentenceEdit?.let {
                val entries = sentenceWords.mapIndexed { index, word -> CandidateEntry(word.text, globalIndex = index) }
                remainingCandidates(entries, visibleBarCandidates.drop(1))
            }
                ?: expandedEntries,
            barHasCandidates = sentenceEdit == null && visibleBarCandidates.isNotEmpty(),
            engineRevision = displayedExpandedRevision,
            associationCandidates = if (sentenceEdit != null || strokeHidesAssociations) emptyList()
                else barAssociationWords.drop(barAssociationCount),
            // 笔画行只要开关允许就给（见 strokePageShown）：四个笔画开关都关着、英文、手写候选、码表没读到时不给；
            // 不要求已经有本地笔画串，笔画交给引擎时本地串一直是空的，点了才画得出第一笔。
            onStroke = if (strokePageShown) ({ code: Char -> sources.pushCandidateStroke(code, callbacks, state) }) else null,
            strokeCode = strokePagePrefix,
            onClearStrokes = clearStrokeFilter,
            backgroundColor = keyboardBgColor,
            textColor = candidateTextColor,
            keyBackgroundColor = keyBgColor,
            bottomPaddingDp = renderedBottomPaddingDp,
            singleCharFilter = singleCharFilter,
            // 拼音还在组字、却查不出能改的读音（导入方案的编码对不上、打了辅助码）：左栏空着，
            // 不换成会直接上屏的标点（#847）；不在组字时 canChooseSyllable 为假，照旧是快捷标点。
            railSymbols = if (sentenceEdit != null || syllablePending || canChooseSyllable && (merged14 || syllableChoices == null))
                emptyList() else customRailSymbols?.takeIf { it.isNotEmpty() },
            railPinyinOptions = if (sentenceEdit != null) sentenceOptions.map { it.pinyin } else railPinyinOptions,
            // 读音条从哪个音节开始：选完一个音节、列表换成下一个音节时这里变，列表才回顶部。
            railSyllableStart = syllableChoices?.options?.firstOrNull()?.start,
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
            // 单字过滤那一批有多大：笔画过滤后可见行数不变时，展开页靠它区分是不是新一批。
            singleCharacterSourceSize = if (singleCharFilter) allExpanded.size else 0,
        ),
        callbacks = CandidatePageCallbacks(
            // 纵向展开候选列表只做上下滚动，禁止列表区左右横滑拖拽（候选栏顶条自身的左右拉收起不受影响）。
            onCollapse = null,
            onCandidateSelect = { entry ->
                if (sentenceEdit != null) {
                    if (sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected) sentenceWords.getOrNull(entry.globalIndex)?.let {
                        selectSentenceCandidate(it)
                    }
                    return@CandidatePageCallbacks
                }
                if (!expandedReady || !candidateState.value.expandedCandidatesLoaded) return@CandidatePageCallbacks
                val selected = if (callbacks.isCandidateSnapshotCurrent(cs)) entry.globalIndex
                    else callbacks.updatedTapIndex(cs, entry.globalIndex, true) ?: return@CandidatePageCallbacks
                // entry.globalIndex 即跨页全局索引（引擎侧 select_candidate）
                callbacks.onGlobalCandidateSelect?.invoke(selected)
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
                    // 九键长按首选：多一排首选里的字，点一个字换同音字；表情候选多一排肤色。
                    val swap = t9SameReadingSwap(callbacks, cs, word, entry.globalIndex == 0,
                        state.inputProfile, state.isAsciiMode) { start, end -> openT9SameReading(start, end, cs) }
                    val tones = emojiTones(callbacks, cs, word, state.inputProfile) { toned ->
                        if (callbacks.isCandidateSnapshotCurrent(cs))
                            callbacks.onEmojiCandidateTone?.invoke(entry.globalIndex, true, word, toned)
                    }
                    deletePending = DeletePendingWord(word, pin = pinChoice(callbacks, cs, word), parts = parts,
                        swap = swap, tones = tones) {
                        if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                        callbacks.onGlobalCandidateDelete?.invoke(entry.globalIndex)
                    }
                }
            },
            onToggleSingleCharFilter = {
                onHapticFeedback?.invoke()
                viewModel.toggleSingleCharFilter()
            }.takeIf { sentenceEdit == null && (cs.isComposing || cs.candidates.isNotEmpty()) },
            // 只看单字时滑到末尾再接一批：原来写在切换那一格上（点一次就拉），改成与上游一致的滚动预取。
            onMoreSingleCharacters = callbacks.onSingleCharFilterOn.takeIf {
                sentenceEdit == null && singleCharFilter && cs.expandedCandidatesLoaded &&
                    (expandedReady || currentEntries.isEmpty())
            },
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
                if (sentenceEdit != null) {
                    val owner = sentenceEdit
                    val option = sentenceOptions.getOrNull(index).takeIf { sentenceWordsCode == sentenceCode }
                    if (owner != null && option != null) {
                        clearStrokeFilter?.invoke()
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
                    if (snapshot != null && currentSyllable(snapshot) && pendingEdit == null &&
                        callbacks.onSelectPinyinSyllable != null) {
                        editSyllable(snapshot, index)
                    }
                }
            },
            onCommitText = { text ->
                if (customRailSymbols != null) {
                    // 九键/笔画左栏符号：与键盘本体左栏同路径（onKeyPress，
                    // 由 rime punctuator 决定顶屏/上屏行为）
                    callbacks.onKeyPress(text, false)
                } else {
                    callbacks.onCommitText?.invoke(text)
                }
            },
            onDelete = { deleteInExpandedPage() },
            onClearStrokeFilter = clearStrokeFilter,
            onClear = { clearStrokeFilter?.invoke(); callbacks.onKeyPress("clear_all", false) },
            onEnter = {
                callbacks.onKeyPress("enter", false)
            },
            onKeyPressDown = callbacks.onKeyPressDown,
            onKeyRelease = callbacks.onKeyRelease,
            onClearComposition = { clearStrokeFilter?.invoke(); callbacks.onKeyPress("clear_composition", false) },
            onUndoClear = { callbacks.onKeyPress("undo_clear", false) },
        ),
        pageScrollEvents = viewModel.expandedPageScrollEvents,
        onHapticFeedback = onHapticFeedback,
        modifier = panelMaterial.fillMaxSize()
    )
}

/**
 * [ExpandedCandidatePage] 的按值输入：布局、界面状态、回调、配色、底部留白，以及句内编辑的三个入口。
 *
 * 这些值在父方法里都是每次重组现算的普通值，不是状态对象，所以打成一个包传进来不影响读取时机。
 * 候选状态不在这里，见 [CandidateBarSources]。
 */
private data class ExpandedCandidatePageContext(
    val keyboardState: KeyboardLayoutState,
    val state: KeyboardUiState,
    val viewModel: KeyboardViewModel,
    val callbacks: KeyboardCallbacks,
    val inputPreferences: KeyboardInputPreferences,
    val t9Controller: T9InputController,
    val underlyingPage: KeyboardPage,
    val candidateStrokeTable: CandidateStrokeTable?,
    /** 现在是不是在用手写候选（展开页的笔画筛开关要它）：状态对象，值由展开页自己读。 */
    val handwritingCandidatesShown: State<Boolean>,
    val keyboardBgColor: Color,
    val candidateTextColor: Color,
    val keyBgColor: Color,
    val accentColor: Color,
    val renderedBottomPaddingDp: Int,
    val panelMaterial: Modifier,
    val onHapticFeedback: (() -> Unit)?,
    val sentenceOptionsState: State<List<com.kingzcheung.xime.rime.PinyinSyllableOption>>,
    val refreshSentenceWords: (com.kingzcheung.xime.service.SentenceEditSession) -> Unit,
    val selectSentenceCandidate: (com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate) -> Unit,
)

/**
 * 句内编辑（拖选改局部、逐词重选）整套状态与操作，连同配套的候选栏可见状态。
 *
 * 收拢之前，这些是主函数体里十几个长期存活的状态加七个局部函数：状态本身、局部函数，以及它们捕获的引用，
 * 在整个方法余下的范围内都算存活值，R8 按同时存活的值分寄存器，每一个都占一个槽，父方法因此逼近 256 的上限。
 * 收进这个类以后，父方法里只剩一个引用，状态本身仍然是父方法里那些 remember 建出来的同一批对象，
 * 读的地方照旧用 `by` 委托，谁读谁重组，重组语义没有变化。
 *
 * 这里只装不建：构造函数收的是已经建好的状态对象，remember 的 key 与创建时机都留在父方法。
 * 也没有另加通知机制，方法就是原来局部函数里那些逐句赋值，读写仍然落在同一批 MutableState 上。
 *
 * 必须是 data class：候选栏的状态包（[CandidateBarSources]）每次重组新建，靠结构相等判断参数变没变，
 * 而这里的实例同样每次重组新建，只有按字段比较，才能把「里面装的还是同一批状态对象」这个事实传上去。
 * 类里没有状态，状态的生命周期全在父方法的 remember 里，因此多一个壳子不影响任何东西。
 */
private data class SentenceEditState(
    /** 底下候选的当前状态，九键换同字确认前核对它有没有变。 */
    val candidateState: State<com.kingzcheung.xime.service.CandidateState>,
    /**
     * 句子编辑会话。换输入会话、换方案、进出英文时由父方法重建（原来这个状态自己带这三个 key）；
     * 其余状态不随那几个 key 重建，这里原样接收，不改变它们各自的寿命。
     */
    val editState: MutableState<com.kingzcheung.xime.service.SentenceEditSession?>,
    /** 还没确认的编码：喂给引擎，也是候选栏显示的那一段。 */
    val codeState: MutableState<String>,
    /** 当前待确认的那个词。 */
    val wordState: MutableState<String>,
    val wordCodeState: MutableState<String>,
    /** 已经选定的分段，按顺序拼成整句。 */
    val confirmedState: MutableState<List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>>,
    /** 引擎给的、当前编码下的候选词。 */
    val wordsState: MutableState<List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>>,
    /** [wordsState] 对应的编码与音节选择：两者都对上，才认为这批候选还属于这一次输入。 */
    val wordsCodeState: MutableState<String?>,
    val wordsSelectionState: MutableState<List<com.kingzcheung.xime.rime.PinyinSyllableOption>>,
    /** 音节选项表与已选音节：改局部的面板用它换字。 */
    val optionsState: MutableState<List<com.kingzcheung.xime.rime.PinyinSyllableOption>>,
    val selectedState: MutableState<List<com.kingzcheung.xime.rime.PinyinSyllableOption>>,
    /** 已选音节是在哪个编码下选的：编码一变，旧的选项就作废。 */
    val choicesCodeState: MutableState<String>,
    /** 边打边替换：刚打开编辑时打一个字，就把原来那个词换掉。 */
    val replaceOnTypeState: MutableState<Boolean>,
    /** 刚选过一个词：删除键先撤回那一次选择，而不是删编码。 */
    val justSelectedState: MutableState<Boolean>,
    /** 候选请求号：异步回来的结果对不上号就丢掉。 */
    val requestState: MutableIntState,
    /** 正在应用选词结果：期间不接受新的选词与按键。 */
    val applyingState: MutableState<Boolean>,
    /** 拖选改局部时正在预览的那一段。 */
    val dragOwnerState: MutableState<com.kingzcheung.xime.service.SentenceEditSession?>,
    val dragRangeState: MutableState<Pair<Int, Int>?>,
    val dragRequestState: MutableIntState,
    val dragLoadingState: MutableState<Boolean>,
    /** 候选栏此刻显示着什么：展开页从这一版之后接着排。 */
    val visibleBarCandidatesState: MutableState<List<String>>,
    val visibleBarAssociationsState: MutableState<List<String>>,
    val visibleBarCandidateRevisionState: MutableLongState,
    val visibleBarUsesExpandedState: MutableState<Boolean>,
) {
    /** 这次编辑要显示、要提交的整句：已确认的词接上当前词；什么都没确认时还是原句。 */
    fun replacement(owner: com.kingzcheung.xime.service.SentenceEditSession): String {
        val confirmed = confirmedState.value
        val code = codeState.value
        val word = wordState.value
        return if (confirmed.isNotEmpty()) confirmed.joinToString("") { it.text } + word
        else if (code.isEmpty()) "" else word.ifEmpty { if (code == owner.originalCode) owner.originalWord else "" }
    }

    /** 进入改局部（长按拖选打开、改词时直接拖另一段重选、九键长按换同字共用）：从这一段原来的字和编码开始。 */
    fun begin(
        owner: com.kingzcheung.xime.service.SentenceEditSession,
        callbacks: KeyboardCallbacks,
        viewModel: KeyboardViewModel,
    ) {
        editState.value = owner
        codeState.value = owner.originalCode
        wordState.value = owner.originalWord
        wordCodeState.value = owner.originalCode
        replaceOnTypeState.value = true
        justSelectedState.value = false
        callbacks.onSentencePreview?.invoke(owner, owner.originalCode)
        refreshWords(owner, callbacks)
        viewModel.setCandidatePageExpanded(true)
    }

    /** #860 改词时选错了位置：不用先退出，直接在首选上长按拖另一段。这次没确认的修改放弃，换到新的一段从原文开始改。 */
    fun reselect(
        displayStart: Int,
        displayEnd: Int,
        callbacks: KeyboardCallbacks,
        viewModel: KeyboardViewModel,
    ) {
        val owner = editState.value ?: return
        if (applyingState.value || owner.t9SameReading) return
        val range = owner.reselectRange(displayStart, displayEnd, replacement(owner).length) ?: return
        if (range.first == owner.start && range.second == owner.end) return
        val next = owner.copy(start = range.first, end = range.second)
        closeEdit(callbacks)
        begin(next, callbacks, viewModel)
    }

    /**
     * 把拖到的那一段换成预览：先核对会话还是不是同一个（修订号、原句、范围都要对得上），
     * 对不上就保持原样，免得手底下的拖动画到已经换掉的候选上。
     */
    fun showDrag(
        owner: com.kingzcheung.xime.service.SentenceEditSession,
        candidateState: State<com.kingzcheung.xime.service.CandidateState>,
        callbacks: KeyboardCallbacks,
    ) {
        val range = dragRangeState.value ?: return
        val current = candidateState.value
        if (current.engineRevision != owner.snapshot.revision ||
            current.candidates.firstOrNull() != owner.snapshot.sentence ||
            range.first < 0 || range.first >= range.second || range.second >= owner.snapshot.boundaries.size) return
        val next = owner.copy(start = range.first, end = range.second)
        dragOwnerState.value = next
        callbacks.onSentenceDragPreview?.invoke(next)
    }

    /** 拖动每换一个字来一次：已经有会话就直接换范围，没有的才去开一个（同一时刻只开一个）。 */
    fun updateDrag(
        start: Int,
        end: Int,
        revision: Long,
        candidateState: State<com.kingzcheung.xime.service.CandidateState>,
        callbacks: KeyboardCallbacks,
    ) {
        dragRangeState.value = start to end
        val owner = dragOwnerState.value
        if (owner != null) { showDrag(owner, candidateState, callbacks); return }
        if (dragLoadingState.value) return
        dragLoadingState.value = true
        // 先取新号再发查询：回来的回执要拿这同一个新号跟当前号比，对得上才收。
        val request = dragRequestState.intValue + 1
        dragRequestState.intValue = request
        callbacks.onOpenSentenceEdit?.invoke(start, end, revision) { result ->
            if (request == dragRequestState.intValue) {
                dragLoadingState.value = false
                if (result != null && dragRangeState.value != null) showDrag(result, candidateState, callbacks)
            }
        } ?: run { dragLoadingState.value = false }
    }

    /** 松手：请求号推进一格让在飞的结果作废，预览一并撤掉。 */
    fun endDrag(callbacks: KeyboardCallbacks) {
        dragRequestState.intValue = dragRequestState.intValue + 1
        dragLoadingState.value = false
        dragRangeState.value = null
        dragOwnerState.value = null
        callbacks.onSentenceDragPreview?.invoke(null)
    }

    /**
     * 按当前编码重新问一次候选词。已经选过音节的，编码一变就把旧的作废；
     * 回来的结果要对得上请求号、也对得上会话，才写进状态。
     */
    fun refreshWords(
        owner: com.kingzcheung.xime.service.SentenceEditSession,
        callbacks: KeyboardCallbacks,
    ) {
        val code = codeState.value
        if (choicesCodeState.value != code) {
            choicesCodeState.value = code
            selectedState.value = emptyList()
        }
        val selected = selectedState.value
        // Typing or deleting clears the word code. Restore the original
        // synchronously so Space cannot race a lookup or accept a stale prefix.
        val original = owner.retypedOriginal(code, confirmedState.value.isNotEmpty(), selected.isNotEmpty())
        if (original != null) {
            wordState.value = original.text
            wordCodeState.value = original.code
        }
        // 先取新号再发查询：回来的回执要拿这同一个新号跟当前号比，对得上才收。
        val request = requestState.intValue + 1
        requestState.intValue = request
        callbacks.onSentenceCandidates?.invoke(owner, code, selected,
            confirmedState.value.joinToString("") { it.code }) { result ->
            if (editState.value === owner && request == requestState.intValue) {
                wordsState.value = result.words
                wordsCodeState.value = code
                wordsSelectionState.value = selected
                optionsState.value = result.options
                if (original == null) {
                    val preferred = result.words.firstOrNull { it.code == code } ?: result.words.firstOrNull()
                    wordState.value = preferred?.text.orEmpty()
                    wordCodeState.value = preferred?.code.orEmpty()
                }
            }
        }
    }

    /** 关掉句内编辑：预览收掉，剩下的状态全部归零，在飞的请求与回执一并作废。 */
    fun closeEdit(callbacks: KeyboardCallbacks) {
        editState.value?.let { callbacks.onEndSentencePreview?.invoke(it) }
        editState.value = null
        callbacks.onSentenceHorizontalDelete = null
        wordsState.value = emptyList()
        wordsCodeState.value = null
        wordsSelectionState.value = emptyList()
        confirmedState.value = emptyList()
        optionsState.value = emptyList()
        selectedState.value = emptyList()
        choicesCodeState.value = ""
        justSelectedState.value = false
        requestState.intValue = requestState.intValue + 1
        applyingState.value = false
    }

    /** 把「已确认的词 + 当前编码」递给宿主预览：从句内编辑继续打字时走这条。 */
    fun previewCode(owner: com.kingzcheung.xime.service.SentenceEditSession, callbacks: KeyboardCallbacks) {
        callbacks.onSentencePreview?.invoke(owner,
            confirmedState.value.joinToString("") { it.code } + codeState.value)
    }

    /**
     * 确认整句（[commit] 为真时直接上屏）：和原句一模一样就当没改过，直接关掉；
     * 否则交给宿主应用，回来时还要核对会话是不是同一个。
     */
    fun finishEdit(
        commit: Boolean,
        segments: List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>,
        callbacks: KeyboardCallbacks,
        viewModel: KeyboardViewModel,
        context: android.content.Context,
    ) {
        val owner = editState.value ?: return
        if (applyingState.value) return
        if (owner.t9SameReading && candidateState.value.let {
                it.engineRevision != owner.snapshot.revision ||
                    it.candidates.firstOrNull() != owner.snapshot.sentence
            }) {
            closeEdit(callbacks)
            viewModel.setCandidatePageExpanded(false)
            return
        }
        val code = segments.joinToString("") { it.code }
        val word = segments.joinToString("") { it.text }
        if (code == owner.originalCode && word == owner.originalWord) {
            closeEdit(callbacks)
            viewModel.setCandidatePageExpanded(false)
            if (commit) callbacks.onCandidateSelect(0)
            return
        }
        applyingState.value = true
        callbacks.onApplySentenceEdit?.invoke(owner, segments, commit) { success ->
            if (editState.value === owner) {
                applyingState.value = false
                if (success) { closeEdit(callbacks); viewModel.setCandidatePageExpanded(false) }
                else android.widget.Toast.makeText(context, "选词状态已变化，请重试", android.widget.Toast.LENGTH_SHORT).show()
            }
        } ?: run { applyingState.value = false }
    }

    /** 从候选项里选一个词：吃掉的编码从前面切掉，剩下的继续选；切完就整句确认。 */
    fun selectCandidate(
        candidate: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate,
        commit: Boolean,
        callbacks: KeyboardCallbacks,
        viewModel: KeyboardViewModel,
        context: android.content.Context,
    ) {
        val owner = editState.value ?: return
        val code = codeState.value
        if (applyingState.value || candidate.code.isEmpty() || !code.startsWith(candidate.code)) return
        if (owner.t9SameReading) {
            if (candidate.code != owner.originalCode || candidate.text.length != 1) return
            // 点一下先预览整句（不碰底下的九键数字串）；确认才写回，取消原样。
            if (commit) finishEdit(true, listOf(candidate), callbacks, viewModel, context)
            else {
                wordState.value = candidate.text
                wordCodeState.value = candidate.code
            }
            return
        }
        val segments = confirmedState.value + candidate
        val remaining = code.drop(candidate.code.length).trimStart('\'')
        if (remaining.isEmpty()) {
            finishEdit(commit, segments, callbacks, viewModel, context)
        } else {
            val previousWord = wordState.value
            val originalSuffix = owner.originalRemainingStart(remaining, segments.joinToString("") { it.code })
                ?.let { owner.snapshot.sentence.substring(it, owner.end) }.orEmpty()
            val consumed = code.length - remaining.length
            selectedState.value = remainingSentenceSyllables(selectedState.value, consumed)
            choicesCodeState.value = remaining
            confirmedState.value = segments
            justSelectedState.value = true
            codeState.value = remaining
            wordState.value = if (previousWord.startsWith(candidate.text)) previousWord.drop(candidate.text.length) else originalSuffix
            wordCodeState.value = ""
            replaceOnTypeState.value = false
            previewCode(owner, callbacks)
            refreshWords(owner, callbacks)
        }
    }

    /** 空格、回车、上屏按钮：还有待确认的词就先把它选进去，编码已经打完就整句确认。 */
    fun applyEdit(
        commit: Boolean,
        callbacks: KeyboardCallbacks,
        viewModel: KeyboardViewModel,
        context: android.content.Context,
    ) {
        if (applyingState.value) return
        val owner = editState.value ?: return
        val code = codeState.value
        val word = wordState.value
        val wordCode = wordCodeState.value
        // 选了前半、后半还是原来的字（候选栏上显示的就是原来的字）：按原来的字逐字确认。以前这时回车、空格什么都不做。
        // 回车只确认修改、回到候选，不上屏（他 12-06）。
        val restStart = if (code.isNotEmpty() && wordCode.isEmpty() && confirmedState.value.isNotEmpty())
            owner.originalRemainingStart(code, confirmedState.value.joinToString("") { it.code }) else null
        if (code.isEmpty()) {
            finishEdit(commit, confirmedState.value, callbacks, viewModel, context)
        } else if (restStart != null && !owner.t9SameReading) {
            val bounds = owner.snapshot.boundaries
            finishEdit(commit, confirmedState.value + (restStart until owner.end).map {
                com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate(owner.snapshot.sentence[it].toString(),
                    owner.snapshot.input.substring(bounds[it], bounds[it + 1]).trim('\'', ' '))
            }, callbacks, viewModel, context)
        } else if (word.isNotEmpty() && wordCode.isNotEmpty()) {
            selectCandidate(
                wordsState.value.firstOrNull { it.text == word && it.code == wordCode &&
                    wordsCodeState.value == code && wordsSelectionState.value == selectedState.value }
                    ?: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate(word, wordCode),
                commit, callbacks, viewModel, context)
        }
    }
}

/**
 * 诊断探针用的按键类别：日志里只记「字母、数字、标点、空格、回车、删除、功能键」，
 * 键上的字本身不进日志（见 [KeyboardHandwritingTrace]）。
 */
private fun handwritingKeyCategory(key: String): String = when {
    key == "space" -> "space"
    key == "enter" -> "enter"
    key == "delete" -> "delete"
    key.isNotEmpty() && key.all { it.isLetter() } -> "letter"
    key.length == 1 && key[0].isDigit() -> "digit"
    key.length == 1 && !key[0].isISOControl() -> "punct"
    else -> "func"
}

/** 诊断探针用：候选栏这一份状态里实际摆了几个候选。 */
private fun candidateBarCandidateCount(bar: CandidateBarState): Int = when (bar) {
    is CandidateBarState.ChineseCandidates -> bar.candidates.size
    is CandidateBarState.AssociationOnly -> bar.candidates.size
    is CandidateBarState.EnglishCandidates -> bar.candidates.size
    is CandidateBarState.ClipboardDisplay -> bar.candidates.size
    is CandidateBarState.Calculator -> bar.candidates.size
    CandidateBarState.Idle -> 0
}
