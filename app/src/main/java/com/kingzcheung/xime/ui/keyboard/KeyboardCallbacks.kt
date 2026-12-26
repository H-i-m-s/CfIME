package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.rime.RimeComposition
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState

/**
 * 键盘的全部回调。
 *
 * 回调按界面区域分在十个分组里，本类持有十个分组引用，并在下面露同名的平接口：
 * 调用方照旧写 `callbacks.onXxx`，不必知道分组怎么分。
 *
 * 不可变的回调在构造时从分组里取过来存成字段（分组里的都是 val，取值一次与每次转发等价），
 * 这样才能在调用方保持智能转换（带自定义 getter 的属性不行）；
 * 运行中会被换掉的几个（var）只能转发给分组，不然就有两份状态。
 *
 * 为什么分组：dex 单个方法的寄存器号只有 8 位（见 AGENTS.md「寄存器上限」）。
 * 156 个参数一次构造，加上 data class 自动生成的 copy 与 156 个 componentN，
 * 正式包里构造方法用到 260 个寄存器，越界后运行时字节码校验失败（因此继续加回调只能加在分组里）。
 * 各分组的构造点也彼此独立（见 [com.kingzcheung.xime.service.rememberImeKeyboardCallbacks]），
 * R8 内联不会把它们再并回一个方法。
 */
class KeyboardCallbacks(
    val core: CoreCallbacks,
    val glide: GlideCallbacks,
    val t9: T9Callbacks,
    val candidate: CandidateCallbacks,
    val preedit: PreeditCallbacks,
    val clipboard: ClipboardCallbacks,
    val toolPanel: ToolPanelCallbacks,
    val inputMode: InputModeCallbacks,
    val floating: FloatingCallbacks,
    val system: SystemCallbacks,
) {

    val onKeyPress: (String, Boolean) -> Unit = core.onKeyPress
    val onLetterNeighbors: ((String, String) -> Unit)? = core.onLetterNeighbors
    val onGlideWord: ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> Unit)? = glide.onGlideWord
    val onGlideCode: ((String, List<String>, Long?) -> Unit)? = glide.onGlideCode
    val onRadicalGlideCode: ((String) -> Unit)? = glide.onRadicalGlideCode
    val onGlideCandidates: ((com.kingzcheung.xime.glide.ChineseGlideDispatch) -> Unit)? = glide.onGlideCandidates
    val onT9GlideAlternatives: ((String, List<String>) -> Unit)? = glide.onT9GlideAlternatives
    val glidePreviewer: (() -> ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> GlideEnglishPreview)?)? = glide.glidePreviewer
    val onGlideEnglishPreview: ((GlideEnglishPreview, Long) -> Unit)? = glide.onGlideEnglishPreview
    val onGlidePreviewCode: ((String, Long, Int) -> Unit)? = glide.onGlidePreviewCode
    val onGlidePreviewText: ((String, Long) -> Unit)? = glide.onGlidePreviewText
    val onGlidePreviewEnd: (() -> Unit)? = glide.onGlidePreviewEnd
    val onGlidePreviewHold: (() -> Long?)? = glide.onGlidePreviewHold
    val onEnglishGlidePreviewHold: (() -> Long?)? = glide.onEnglishGlidePreviewHold
    val onGlidePreviewFinish: ((Long, Boolean) -> Unit)? = glide.onGlidePreviewFinish
    val inputAdmissionTicket: () -> Long? = core.inputAdmissionTicket
    val captureInputContext: () -> kotlin.coroutines.CoroutineContext = core.captureInputContext
    val t9LeftContext: () -> String? = t9.t9LeftContext
    val t9GlideComposition: () -> String = t9.t9GlideComposition
    val inputCommands: com.kingzcheung.xime.rime.InputCommandQueue? = core.inputCommands
    val onT9UnconsumedDelete: (suspend (com.kingzcheung.xime.keyboard.RepeatInput?) -> Unit)? = t9.onT9UnconsumedDelete
    val onKeyPressDown: ((String) -> Unit)? = core.onKeyPressDown
    val onKeyRelease: ((String) -> Unit)? = core.onKeyRelease
    val onCandidateSelect: (Int) -> Unit = candidate.onCandidateSelect
    val onNextCandidate: (com.kingzcheung.xime.service.CandidateState) -> Unit = candidate.onNextCandidate
    val onPreviousCandidate: (com.kingzcheung.xime.service.CandidateState) -> Unit = candidate.onPreviousCandidate
    val onRetryRejectedCommit: () -> Unit = candidate.onRetryRejectedCommit
    val onCancelRejectedCommit: () -> Unit = candidate.onCancelRejectedCommit
    val isCandidateSnapshotCurrent: (com.kingzcheung.xime.service.CandidateState) -> Boolean = candidate.isCandidateSnapshotCurrent
    val onOpenPreeditEditor: ((Int?, (com.kingzcheung.xime.rime.PinyinEditSession?) -> Unit) -> Unit)? = preedit.onOpenPreeditEditor
    val onOpenSentenceEdit: ((Int, Int, Long, (com.kingzcheung.xime.service.SentenceEditSession?) -> Unit) -> Unit)? = preedit.onOpenSentenceEdit
    val onSentenceCandidates: ((com.kingzcheung.xime.service.SentenceEditSession, String, List<com.kingzcheung.xime.rime.PinyinSyllableOption>, String, (com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidates) -> Unit) -> Unit)? = preedit.onSentenceCandidates
    val onApplySentenceEdit: ((com.kingzcheung.xime.service.SentenceEditSession, List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>, Boolean, (Boolean) -> Unit) -> Unit)? = preedit.onApplySentenceEdit
    val onSentencePreview: ((com.kingzcheung.xime.service.SentenceEditSession, String) -> Unit)? = preedit.onSentencePreview
    val onSentenceDragPreview: ((com.kingzcheung.xime.service.SentenceEditSession?) -> Unit)? = preedit.onSentenceDragPreview
    val onEndSentencePreview: ((com.kingzcheung.xime.service.SentenceEditSession) -> Unit)? = preedit.onEndSentencePreview
    var onT9RefreshAfterPreeditEdit: (() -> Unit)?
        get() = preedit.onT9RefreshAfterPreeditEdit
        set(value) { preedit.onT9RefreshAfterPreeditEdit = value }
    var onDismissPreeditEditor: (() -> Unit)?
        get() = preedit.onDismissPreeditEditor
        set(value) { preedit.onDismissPreeditEditor = value }
    var onExitPreeditEditor: (() -> Unit)?
        get() = preedit.onExitPreeditEditor
        set(value) { preedit.onExitPreeditEditor = value }
    var onPreeditKeyInput: ((String) -> Boolean)?
        get() = preedit.onPreeditKeyInput
        set(value) { preedit.onPreeditKeyInput = value }
    var onConsumeStrokeDelete: (() -> Boolean)?
        get() = preedit.onConsumeStrokeDelete
        set(value) { preedit.onConsumeStrokeDelete = value }
    var onStrokeFilterSpace: (() -> Boolean)?
        get() = preedit.onStrokeFilterSpace
        set(value) { preedit.onStrokeFilterSpace = value }
    var onSentenceGlideCode: ((String) -> Boolean)?
        get() = preedit.onSentenceGlideCode
        set(value) { preedit.onSentenceGlideCode = value }
    var onSentenceHorizontalDelete: (() -> Unit)?
        get() = preedit.onSentenceHorizontalDelete
        set(value) { preedit.onSentenceHorizontalDelete = value }
    var onPreeditCursorMove: ((String) -> Boolean)?
        get() = preedit.onPreeditCursorMove
        set(value) { preedit.onPreeditCursorMove = value }
    val onLivePreeditEdit: ((com.kingzcheung.xime.rime.PinyinEditSession, String?, Int?, String?, (com.kingzcheung.xime.rime.PinyinEditSession?) -> Unit) -> Unit)? = preedit.onLivePreeditEdit
    val onCandidateDelete: ((Int) -> Unit)? = candidate.onCandidateDelete
    val onGlobalCandidateSelect: ((Int) -> Unit)? = candidate.onGlobalCandidateSelect
    val onGlobalCandidateDelete: ((Int) -> Unit)? = candidate.onGlobalCandidateDelete
    val onEmojiCandidateTone: ((index: Int, global: Boolean, base: String, toned: String) -> Unit)? = candidate.onEmojiCandidateTone
    val candidatePinState: (String) -> Boolean? = candidate.candidatePinState
    val onCandidatePin: ((String, Boolean) -> Unit)? = candidate.onCandidatePin
    val candidatePinPlaces: (String) -> IntArray? = candidate.candidatePinPlaces
    val onCandidatePinAt: ((String, Int) -> Unit)? = candidate.onCandidatePinAt
    val sentenceWords: (String) -> List<String>? = candidate.sentenceWords
    val onReselectSentenceWord: ((List<String>, Int) -> Unit)? = candidate.onReselectSentenceWord
    val onReselectSentenceRange: ((String, Int, Int) -> Unit)? = candidate.onReselectSentenceRange
    val onRequestExpandedCandidates: (() -> Unit)? = candidate.onRequestExpandedCandidates
    val onExtendCandidateStrip: (() -> Unit)? = candidate.onExtendCandidateStrip
    val onSingleCharFilterOn: (() -> Unit)? = candidate.onSingleCharFilterOn
    val onRequestPinyinSyllables: ((Long, (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = candidate.onRequestPinyinSyllables
    val onSelectPinyinSyllable: ((com.kingzcheung.xime.rime.PinyinSyllableChoices, Int, (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = candidate.onSelectPinyinSyllable
    val onUndoPinyinSyllable: ((com.kingzcheung.xime.rime.PinyinSyllableChoices, () -> Unit, (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = candidate.onUndoPinyinSyllable
    val onAssociationSelect: ((Int) -> Unit)? = candidate.onAssociationSelect
    val onClearAssociation: (() -> Unit)? = candidate.onClearAssociation
    /** 长按联想词「不再推荐」：能屏蔽时返回弹窗要写的上文（最长的那条词级上文），null＝不能屏蔽。 */
    val associationBlockContext: ((String) -> String?)? = candidate.associationBlockContext
    /** 长按联想词「不再推荐」的确认：把这个「上文 → 词」的搭配记进屏蔽表。 */
    val onAssociationBlock: ((String) -> Unit)? = candidate.onAssociationBlock
    val onToggleDarkMode: (() -> Unit)? = system.onToggleDarkMode
    val onClipboard: (() -> Unit)? = clipboard.onClipboard
    val onDismissInlineSuggestions: (() -> Unit)? = system.onDismissInlineSuggestions
    val onDismissClipboardPreview: (() -> Unit)? = clipboard.onDismissClipboardPreview
    val onClipboardSelect: ((String) -> Unit)? = clipboard.onClipboardSelect
    val onClipboardPartSelect: ((String, String) -> Unit)? = clipboard.onClipboardPartSelect
    val onClipboardRecordCommitted: (() -> Unit)? = clipboard.onClipboardRecordCommitted
    val onClipboardImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = clipboard.onClipboardImageSelect
    val onClipboardImageShare: ((com.kingzcheung.xime.clipboard.ClipboardImage, String?) -> Unit)? = clipboard.onClipboardImageShare
    val onClipboardImageSystemPaste: (() -> Unit)? = clipboard.onClipboardImageSystemPaste
    val onExpandClipboardImages: (() -> Unit)? = clipboard.onExpandClipboardImages
    val onCollapseClipboardImages: (() -> Unit)? = clipboard.onCollapseClipboardImages
    val onCommitText: ((String) -> Unit)? = core.onCommitText
    val onKeyFeedbackEffect: ((String) -> Unit)? = core.onKeyFeedbackEffect
    val onDeleteText: ((Int) -> Unit)? = core.onDeleteText
    val onKeyboardResize: (() -> Unit)? = floating.onKeyboardResize
    val onReloadConfig: (() -> Unit)? = system.onReloadConfig
    val onSettings: (() -> Unit)? = system.onSettings
    val onSettingsPage: ((String) -> Unit)? = system.onSettingsPage
    val onSwitchSchema: ((String) -> Unit)? = system.onSwitchSchema
    val onSwitchSchemaForLayout: ((String) -> Unit)? = system.onSwitchSchemaForLayout
    val onHandwritingExpand: ((Boolean) -> Unit)? = inputMode.onHandwritingExpand
    val onHandwritingToggle: (() -> Unit)? = inputMode.onHandwritingToggle
    val onRadicalLookupToggle: (() -> Unit)? = inputMode.onRadicalLookupToggle
    val onToggleSchemaSwitch: ((SchemaSwitchUiState) -> Unit)? = system.onToggleSchemaSwitch
    val onHideKeyboard: (() -> Unit)? = system.onHideKeyboard
    val onSwitchKeyboard: (() -> Unit)? = system.onSwitchKeyboard
    val onBasicText: ((String) -> Unit)? = system.onBasicText
    val onBasicKeyCode: ((Int) -> Unit)? = system.onBasicKeyCode
    val onRetryEngine: (() -> Unit)? = system.onRetryEngine
    val onToolbarEditingAction: ((String) -> Unit)? = toolPanel.onToolbarEditingAction
    val onCommitImage: ((String) -> Unit)? = core.onCommitImage
    val onVoiceModeChange: ((Boolean) -> Unit)? = inputMode.onVoiceModeChange
    val onVoiceStickyToggle: (() -> Unit)? = inputMode.onVoiceStickyToggle
    val onVoiceHoldStart: (() -> Unit)? = inputMode.onVoiceHoldStart
    val onVoiceHoldEnd: (() -> Unit)? = inputMode.onVoiceHoldEnd
    val onVoiceHoldEndAutoSend: ((Boolean) -> Unit)? = inputMode.onVoiceHoldEndAutoSend
    val onVoiceHoldCancel: (() -> Unit)? = inputMode.onVoiceHoldCancel
    val onVoiceNormalLock: (() -> Unit)? = inputMode.onVoiceNormalLock
    val onVoiceContinuousLock: (() -> Unit)? = inputMode.onVoiceContinuousLock
    val onPageDown: (() -> Unit)? = core.onPageDown
    val onPageUp: (() -> Unit)? = core.onPageUp
    val onCursorMove: ((Int) -> Unit)? = core.onCursorMove
    val onCursorMoveVertical: ((Int) -> Unit)? = core.onCursorMoveVertical
    val onGestureAction: ((GestureAction, String) -> Unit)? = core.onGestureAction
    val onUpdateToolbarButtons: ((List<String>) -> Unit)? = toolPanel.onUpdateToolbarButtons
    val onUpdateQuickActions: ((com.kingzcheung.xime.keyboard.QuickActionLayout) -> Unit)? = toolPanel.onUpdateQuickActions
    val onOpenToolPanel: ((pluginId: String) -> Unit)? = toolPanel.onOpenToolPanel
    val onToolPanelClose: (() -> Unit)? = toolPanel.onToolPanelClose
    val onToolPanelItemClick: ((com.kingzcheung.xime.plugin.core.api.PluginResultItem) -> Unit)? = toolPanel.onToolPanelItemClick
    val onToolPanelAction: ((actionId: String) -> Unit)? = toolPanel.onToolPanelAction
    val onToolPanelQuickOptions: (suspend (pluginId: String) -> com.kingzcheung.xime.keyboard.PressMenuOptions?)? = toolPanel.onToolPanelQuickOptions
    val onToolPanelQuickSelect: ((pluginId: String, key: String, option: String) -> Unit)? = toolPanel.onToolPanelQuickSelect
    val onToolPanelFocusChange: ((Boolean) -> Unit)? = toolPanel.onToolPanelFocusChange
    val onToolPanelTextChange: ((String) -> Unit)? = toolPanel.onToolPanelTextChange
    val onClipboardSearchOpen: (() -> Unit)? = clipboard.onClipboardSearchOpen
    val onClipboardSearchClose: (() -> Unit)? = clipboard.onClipboardSearchClose
    val onClipboardSearchSubmit: (() -> Unit)? = clipboard.onClipboardSearchSubmit
    val onClipboardSearchSelect: ((String) -> Unit)? = clipboard.onClipboardSearchSelect
    val onClipboardSearchImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = clipboard.onClipboardSearchImageSelect
    val onClipboardTranslate: ((String) -> Unit)? = clipboard.onClipboardTranslate
    val clipboardTranslateAvailable: () -> Boolean = clipboard.clipboardTranslateAvailable
    val onClipboardTranslateCopy: ((String) -> Unit)? = clipboard.onClipboardTranslateCopy
    val onOpenTranslateSettings: (() -> Unit)? = clipboard.onOpenTranslateSettings
    val onKeyboardModeChange: ((Boolean) -> Unit)? = core.onKeyboardModeChange
    val onDismissDeploying: (() -> Unit)? = system.onDismissDeploying
    val onFloatingModeChange: ((Boolean) -> Unit)? = floating.onFloatingModeChange
    val onFloatingKeyboardDrag: ((dx: Float, dy: Float) -> Unit)? = floating.onFloatingKeyboardDrag
    val onFloatingKeyboardDragEnd: (() -> Unit)? = floating.onFloatingKeyboardDragEnd
    val onFloatingKeyboardRotate: ((degrees: Float) -> Unit)? = floating.onFloatingKeyboardRotate
    val onFloatingKeyboardResize: ((widthDp: Int, heightDp: Int, offsetXDp: Int, bottomOffsetDp: Int) -> Unit)? = floating.onFloatingKeyboardResize
    val onFloatingVoicePadChange: ((Boolean) -> Unit)? = floating.onFloatingVoicePadChange
    val onFloatingVoicePadContinuousToggle: (() -> Unit)? = floating.onFloatingVoicePadContinuousToggle
    val onFloatingVoicePadTouchRegionsChanged: ((List<android.graphics.Rect>) -> Unit)? = floating.onFloatingVoicePadTouchRegionsChanged
    val onOneHandedToggle: (() -> Unit)? = floating.onOneHandedToggle
    val onOneHandedSwitchSide: (() -> Unit)? = floating.onOneHandedSwitchSide
    val onOneHandedExpand: (() -> Unit)? = floating.onOneHandedExpand
    val onT9ReplaceFullPinyin: ((String) -> Unit)? = t9.onT9ReplaceFullPinyin
    val onT9RightCommitUndone: ((Int) -> Unit)? = t9.onT9RightCommitUndone
    var onT9RightCandidateWillBeSelected: (suspend (String?, String?, Int, Long) -> Boolean?)?
        get() = t9.onT9RightCandidateWillBeSelected
        set(value) { t9.onT9RightCandidateWillBeSelected = value }
    val onT9SwitchAway: (() -> Unit)? = t9.onT9SwitchAway
    var onT9ForceSendToRime: (suspend () -> Unit)?
        get() = t9.onT9ForceSendToRime
        set(value) { t9.onT9ForceSendToRime = value }
    var onT9RunLiteralInput: ((suspend () -> Unit) -> Unit)?
        get() = t9.onT9RunLiteralInput
        set(value) { t9.onT9RunLiteralInput = value }
    var onT9CompositionCleared: (() -> Unit)?
        get() = t9.onT9CompositionCleared
        set(value) { t9.onT9CompositionCleared = value }
    var onFilterT9Candidates: ((List<String>, List<String>) -> Pair<List<String>, List<String>>)?
        get() = t9.onFilterT9Candidates
        set(value) { t9.onFilterT9Candidates = value }
    var onT9RefreshComposition: ((RimeComposition, List<com.kingzcheung.xime.service.T9CandidateInjection>) -> Unit)?
        get() = t9.onT9RefreshComposition
        set(value) { t9.onT9RefreshComposition = value }
    val onTCandidateTransform: ((RimeProcessResult) -> List<com.kingzcheung.xime.service.T9CandidateInjection>?)? = t9.onTCandidateTransform
    val onShowQuickSendForm: (() -> Unit)? = toolPanel.onShowQuickSendForm
    val onReviewOcrText: ((String) -> Unit)? = toolPanel.onReviewOcrText
    val onClipboardPullRemote: (() -> Unit)? = clipboard.onClipboardPullRemote
    val onHideQuickSendForm: (() -> Unit)? = toolPanel.onHideQuickSendForm
    val onQuickSendEditItem: ((Long, String, String) -> Unit)? = toolPanel.onQuickSendEditItem
    val onQuickSendFormFocusChange: ((Boolean) -> Unit)? = toolPanel.onQuickSendFormFocusChange
    val onQuickSendCodeFocusChange: ((Boolean) -> Unit)? = toolPanel.onQuickSendCodeFocusChange
    val onQuickSendFormErrorChange: ((String?) -> Unit)? = toolPanel.onQuickSendFormErrorChange
    val onCommitCandidateBeforeModeChange: (() -> Unit)? = core.onCommitCandidateBeforeModeChange
    val onCommitTypedBeforeModeChange: (() -> Unit)? = core.onCommitTypedBeforeModeChange
    val onJapaneseKanaAction: ((JapaneseKanaAction) -> Unit)? = inputMode.onJapaneseKanaAction
    val onCommitExactText: ((String) -> Unit)? = core.onCommitExactText
    val onExpressionSearchPick: ((String) -> Unit)? = toolPanel.onExpressionSearchPick
    val onDeleteKaomoji: ((String?) -> String?)? = toolPanel.onDeleteKaomoji
    val startDeleteDrag: (() -> DeleteDragSession)? = core.startDeleteDrag
    val isDeleteDragging: () -> Boolean = core.isDeleteDragging
    val startDeleteHold: (() -> DeleteHoldSession)? = core.startDeleteHold
    val onUndoForget: (() -> Unit)? = core.onUndoForget
    val onDismissForgetUndo: (() -> Unit)? = core.onDismissForgetUndo
    val onDismissVoiceNotice: (() -> Unit)? = core.onDismissVoiceNotice
    val onTypoReport: (() -> Unit)? = system.onTypoReport
    val onFeedbackLog: (() -> Unit)? = system.onFeedbackLog
    val onCancelSchemePreparing: (() -> Unit)? = system.onCancelSchemePreparing
    val glideLeftContext: () -> String? = glide.glideLeftContext
    val compositionLeftContext: () -> String? = glide.compositionLeftContext
    val onT9CommitIdleOne: (suspend () -> Boolean)? = t9.onT9CommitIdleOne
    val onT9ConsumeAuxDelete: (() -> Boolean)? = t9.onT9ConsumeAuxDelete
    val updatedTapIndex: (com.kingzcheung.xime.service.CandidateState, Int, Boolean) -> Int? = candidate.updatedTapIndex
    val onEmojiSearchOpen: (() -> Unit)? = toolPanel.onEmojiSearchOpen
    val onEmojiSearchSelect: ((String) -> Unit)? = toolPanel.onEmojiSearchSelect
    val onAddPersonalKaomoji: (() -> Unit)? = toolPanel.onAddPersonalKaomoji

    /** 只有按键与候选栏两条的最小集合（键盘预览用）。 */
    constructor(
        onKeyPress: (String, Boolean) -> Unit,
        onCandidateSelect: (Int) -> Unit,
    ) : this(
        core = CoreCallbacks(onKeyPress = onKeyPress),
        glide = GlideCallbacks(),
        t9 = T9Callbacks(),
        candidate = CandidateCallbacks(onCandidateSelect = onCandidateSelect),
        preedit = PreeditCallbacks(),
        clipboard = ClipboardCallbacks(),
        toolPanel = ToolPanelCallbacks(),
        inputMode = InputModeCallbacks(),
        floating = FloatingCallbacks(),
        system = SystemCallbacks(),
    )
}

/** 按键与输入提交（25 个）。 */
data class CoreCallbacks(
    val onKeyPress: (String, Boolean) -> Unit,
    val onLetterNeighbors: ((String, String) -> Unit)? = null,
    val inputAdmissionTicket: () -> Long? = { 0L },
    val captureInputContext: () -> kotlin.coroutines.CoroutineContext = { kotlin.coroutines.EmptyCoroutineContext },
    val inputCommands: com.kingzcheung.xime.rime.InputCommandQueue? = null,
    val onKeyPressDown: ((String) -> Unit)? = null,
    val onKeyRelease: ((String) -> Unit)? = null,
    val onCommitText: ((String) -> Unit)? = null,
    /**
     * 按一下键的反馈（音效 + 触感，走 FeedbackManager，尊重用户的音效/振动设置）：
     * 键盘自己的动作（如长按气泡往上推打开编辑）要像按那个键一样响一下时用，[String] 是键名。
     */
    val onKeyFeedbackEffect: ((String) -> Unit)? = null,
    val onDeleteText: ((Int) -> Unit)? = null,
    val onCommitImage: ((String) -> Unit)? = null,
    val onPageDown: (() -> Unit)? = null,
    val onPageUp: (() -> Unit)? = null,
    val onCursorMove: ((Int) -> Unit)? = null,
    val onCursorMoveVertical: ((Int) -> Unit)? = null,
    val onGestureAction: ((GestureAction, String) -> Unit)? = null,
    val onKeyboardModeChange: ((Boolean) -> Unit)? = null,
    /**
     * 切到语音/手写前调用。
     * 服务层负责上屏首位候选词或待确认英文，再由键盘层切换布局。
     */
    val onCommitCandidateBeforeModeChange: (() -> Unit)? = null,
    /** 打拼音时切到数字面板、按中/英键：按打的字母原样上屏（不上屏首选，Gboard 规则，用户 2026-10-24）。 */
    val onCommitTypedBeforeModeChange: (() -> Unit)? = null,
    /** Explicit symbol categories commit the chosen glyph without width conversion. */
    val onCommitExactText: ((String) -> Unit)? = null,
    /** Create a gesture-local editor; its argument is the net number of characters to remove
     *  before the caret, or minus the number to remove after it (right swipe = forward delete). */
    val startDeleteDrag: (() -> DeleteDragSession)? = null,
    val isDeleteDragging: () -> Boolean = { false },
    /** 删除键按住连删开始：返回的会话在松手时结束，这次删掉的字能下滑撤回。 */
    val startDeleteHold: (() -> DeleteHoldSession)? = null,
    /** 长按删除候选后键盘顶上的「撤销」：把刚删的放回。 */
    val onUndoForget: (() -> Unit)? = null,
    /** 左右滑走「已忘记…」那一行：只收起提示（和 3 秒到时、按键收起同一条路），词库结果不动。 */
    val onDismissForgetUndo: (() -> Unit)? = null,
    /** 左右滑走顶部语音提示条：只收起提示。 */
    val onDismissVoiceNotice: (() -> Unit)? = null
)

/** 滑行（九键、中文 26 键、拆字、英文）（15 个）。 */
data class GlideCallbacks(
    /**
     * 英文滑行：识别出的候选（去撇号的小写写法和轨迹代价）与按 Shift 改大小写的规则；
     * 输入法按上下文（连着划时连同上一个词）选出上屏的词，其余作为可替换的英文候选。
     */
    val onGlideWord: ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> Unit)? = null,
    /** 中文滑行：识别出的一个词的编码（全拼或双拼），按点按同一路径接进当前编码；其后几个编码作候选栏里的备选。 */
    val onGlideCode: ((String, List<String>, Long?) -> Unit)? = null,
    /**
     * 拆字模式滑行：抬手后按当前键位把轨迹换成部件码字母串（见 `RadicalGlidePath`），
     * 由服务层逐个交给拆字控制器，与点按字母同一个入口。空串表示这一笔太短，当没滑。
     */
    val onRadicalGlideCode: ((String) -> Unit)? = null,
    /** 中文连续整句滑行（本地个人自递进模式）：传递多候选路径与轨迹，由后端联合语言模型重排并自校准。 */
    val onGlideCandidates: ((com.kingzcheung.xime.glide.ChineseGlideDispatch) -> Unit)? = null,
    /** 九键滑行：这一笔要打入的数字串和同一笔的备选词，在打入之前登记；候选栏在首选之后给出（#214）。 */
    val onT9GlideAlternatives: ((String, List<String>) -> Unit)? = null,
    /** 英文滑行实时预览：每笔开头取一次，返回按上下文算“现在抬手会上屏什么”的函数（可在后台线程调用）。 */
    val glidePreviewer: (() -> ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> GlideEnglishPreview)?)? = null,
    val onGlideEnglishPreview: ((GlideEnglishPreview, Long) -> Unit)? = null,
    val onGlidePreviewCode: ((String, Long, Int) -> Unit)? = null,
    val onGlidePreviewText: ((String, Long) -> Unit)? = null,
    val onGlidePreviewEnd: (() -> Unit)? = null,
    val onGlidePreviewHold: (() -> Long?)? = null,
    val onEnglishGlidePreviewHold: (() -> Long?)? = null,
    val onGlidePreviewFinish: ((Long, Boolean) -> Unit)? = null,
    /** 滑行（九键、中文 26 键）按前文排序用的上文：光标前已上屏的字，正在组合时再接上组合里排第一的那句；null 表示未知。 */
    val glideLeftContext: () -> String? = { null },
    /**
     * 中文 26 键、双拼的滑行实时预览与抬手识别按前文排序用的上文：光标前已上屏的字，正在组合
     * （候选栏还留着编码、九键分段没结束）时为 null。和候选引擎新组合开始读的那份（
     * [T9Callbacks.t9LeftContext]）分开：这里组合中途也会读，要的就是「正在组词就不读」。
     */
    val compositionLeftContext: () -> String? = { null }
)

/** 九键（15 个）。 */
data class T9Callbacks(
    /** 九键开始新一段组合时交给引擎的上文：与 26 键、双拼、14 键候选共用同一份校正过的已上屏文字（见 XimeInputMethodService.readCandidateLeftContext）；null 表示没有可用历史。 */
    val t9LeftContext: () -> String? = { null },
    /**
     * 九键滑行抬手时组合里已有的数字（先打 hua 再划 xing 时是 482）；分段上屏过一部分、不是纯数字、没在打字时为空。
     * 同一条线上的编码按它挑（[com.kingzcheung.xime.glide.T9Glide.preferJoint]）。
     */
    val t9GlideComposition: () -> String = { "" },
    val onT9UnconsumedDelete: (suspend (com.kingzcheung.xime.keyboard.RepeatInput?) -> Unit)? = null,
    val onT9ReplaceFullPinyin: ((String) -> Unit)? = null,
    /**
     * 回退最近一次 T9 半提交：清除累积的半提交文本（及输入框中已上屏的文字）。
     * @param count 需回删的文本长度（由 C++ T9UndoManager 计算并消费）
     */
    val onT9RightCommitUndone: ((Int) -> Unit)? = null,
    /**
     * 右侧候选词即将被 RIME select 前同步通知 T9 控制器。
     * 返回 true 表示控制器判断输入序列已被该候选词完整消费。
     * @param pinyin RIME 候选词注释
     * @param text 候选词文本（可空），用于 C++ (comment, text) 双条件精确定位
     * @param textLength 候选词文字长度（汉字数），0 表示未知
     */
    var onT9RightCandidateWillBeSelected: (suspend (String?, String?, Int, Long) -> Boolean?)? = null,
    /**
     * T9 键盘切换离开（至数字/英文键盘）时调用。
     * 服务层负责提交首位候选词并清理 T9 状态。
     */
    val onT9SwitchAway: (() -> Unit)? = null,
    /**
     * 强制 T9 控制器重新发送当前 inputBuffer 到 RIME。
     * 用于右侧候选 partial commit 后，RIME composition 被清除需要重新构建。
     */
    var onT9ForceSendToRime: (suspend () -> Unit)? = null,
    /** 与普通九键触摸共用 FIFO，字面提交也等待之前的输入。 */
    var onT9RunLiteralInput: ((suspend () -> Unit) -> Unit)? = null,
    /** 引擎已在队列中清空，仅同步复位 T9 控制器显示状态。 */
    var onT9CompositionCleared: (() -> Unit)? = null,
    /**
     * T9 候选词过滤器。服务层在获取 RIME 候选词后调用，由键盘层根据
     * [com.kingzcheung.xime.rime.T9InputController.selectionHistory] 过滤不匹配的候选词。
     * @param candidates 候选词文本列表
     * @param comments 候选词拼音注释列表
     * @return 过滤后的 (候选词列表, 注释列表)
     */
    var onFilterT9Candidates: ((List<String>, List<String>) -> Pair<List<String>, List<String>>)? = null,
    /**
     * T9 键盘状态变更后通知服务层刷新 UI（候选区、preedit 等）。
     * 携带 flush 后一次取回的 composition，服务层直接应用，避免内部重复 getComposition。
     */
    var onT9RefreshComposition: ((RimeComposition, List<com.kingzcheung.xime.service.T9CandidateInjection>) -> Unit)? = null,
    /** T9 候选词变换（hotPath 插件能力）：T9 控制器后台取数后调用，
     *  返回带引擎锚点的插件候选注入列表（text 追加项），null/空 = 不干预。 */
    val onTCandidateTransform: ((RimeProcessResult) -> List<com.kingzcheung.xime.service.T9CandidateInjection>?)? = null,
    /** 在原按键队列里提交空闲状态的 1，返回 false 时仍按分词键处理。 */
    val onT9CommitIdleOne: (suspend () -> Boolean)? = null,
    /** 九键退格前先退当前末尾的辅助码（声调、笔画或引导态），返回 true 表示本次退格已消费。 */
    val onT9ConsumeAuxDelete: (() -> Boolean)? = null
)

/** 候选栏（28 个）。 */
data class CandidateCallbacks(
    val onCandidateSelect: (Int) -> Unit,
    val onNextCandidate: (com.kingzcheung.xime.service.CandidateState) -> Unit = {},
    val onPreviousCandidate: (com.kingzcheung.xime.service.CandidateState) -> Unit = {},
    val onRetryRejectedCommit: () -> Unit = {},
    val onCancelRejectedCommit: () -> Unit = {},
    /** Validate the rendered list again when a tap or delayed deletion is delivered. */
    val isCandidateSnapshotCurrent: (com.kingzcheung.xime.service.CandidateState) -> Boolean = { true },
    // 长按候选删除自造词：index 为候选栏显示索引（候选栏→服务层透传）
    val onCandidateDelete: ((Int) -> Unit)? = null,
    /**
     * 候选展开页点选（本地分页）：globalIndex 为跨页全量候选列表中的索引，
     * 服务层走 select_candidate 全局索引（区别于候选栏的当前页内索引）。
     */
    val onGlobalCandidateSelect: ((Int) -> Unit)? = null,
    /** 候选展开页长按删除自造词：globalIndex 为跨页全量候选列表中的索引。 */
    val onGlobalCandidateDelete: ((Int) -> Unit)? = null,
    /**
     * 长按候选里的表情选了一个肤色：照常选这个候选（index；global 为真时是展开列表的全局索引），上屏时表情换成 toned
     * （原表情 base）。null＝不出肤色。
     */
    val onEmojiCandidateTone: ((index: Int, global: Boolean, base: String, toned: String) -> Unit)? = null,
    /** 长按卡片的「固定」：这个词在当前编码下是否已固定；null＝不能固定（不显示按钮）。 */
    val candidatePinState: (String) -> Boolean? = { null },
    /** 固定（true）或取消固定（false）当前编码下的这个词。 */
    val onCandidatePin: ((String, Boolean) -> Unit)? = null,
    /**
     * 长按卡片的位置：[固定在第几位（-1 没固定、0 排第一、N 第 N 位）, 现在排第几（0 没找到）]；
     * null＝不能固定。
     */
    val candidatePinPlaces: (String) -> IntArray? = { null },
    /** 固定在第 N 位：当前编码下这个词锁在这个位置，没固定的词照常学习。 */
    val onCandidatePinAt: ((String, Int) -> Unit)? = null,
    /** 长按首选时拆出的词：首选是引擎组出来的整句（两个词以上）才有，否则 null。 */
    val sentenceWords: (String) -> List<String>? = { null },
    /** 长按卡片里点了整句的第几个词：只重选这个词，前后的字不动。 */
    val onReselectSentenceWord: ((List<String>, Int) -> Unit)? = null,
    /** 九键首选上拖选了第 start 到 end 个字（首选、start、end）：从这里重选，见 [usesT9DragReselect]。 */
    val onReselectSentenceRange: ((String, Int, Int) -> Unit)? = null,
    /** 用户展开候选页时请求服务层拉取跨页全量候选（本地分页数据源）。 */
    val onRequestExpandedCandidates: (() -> Unit)? = null,
    /** 收起的候选栏滑到最后几个：服务层把展开列表接到候选栏后面。 */
    val onExtendCandidateStrip: (() -> Unit)? = null,
    /** 展开页打开了「单字」：服务层在已读候选里单字不够时接着往后读。 */
    val onSingleCharFilterOn: (() -> Unit)? = null,
    val onRequestPinyinSyllables: ((Long, (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = null,
    val onSelectPinyinSyllable: ((com.kingzcheung.xime.rime.PinyinSyllableChoices, Int,
        (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = null,
    /** Takes back the last chosen syllable; the second lambda runs when nothing was taken back. */
    val onUndoPinyinSyllable: ((com.kingzcheung.xime.rime.PinyinSyllableChoices, () -> Unit,
        (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit) -> Unit)? = null,
    val onAssociationSelect: ((Int) -> Unit)? = null,
    val onClearAssociation: (() -> Unit)? = null,
    /**
     * 长按联想词「不再推荐」的第一步：能屏蔽时给出弹窗里要写的上文（最长的那条词级上文），不能屏蔽返回 null。
     * null 的来源：没有可用的联想上文、词里不全是汉字、无痕、智能联想关着。
     * 判断和弹窗文案取同一处，不在视图里另算一遍。
     */
    val associationBlockContext: ((String) -> String?)? = null,
    /** 长按联想词「不再推荐」的第二步：确认后把这个「上文 → 词」的搭配记进屏蔽表。 */
    val onAssociationBlock: ((String) -> Unit)? = null,
    /** Revalidate only a short tap when the rendered list has since been replaced. */
    val updatedTapIndex: (com.kingzcheung.xime.service.CandidateState, Int, Boolean) -> Int? = { _, _, _ -> null }
)

/** 组合区与整句编辑（17 个）。 */
data class PreeditCallbacks(
    val onOpenPreeditEditor: ((Int?, (com.kingzcheung.xime.rime.PinyinEditSession?) -> Unit) -> Unit)? = null,
    val onOpenSentenceEdit: ((Int, Int, Long, (com.kingzcheung.xime.service.SentenceEditSession?) -> Unit) -> Unit)? = null,
    val onSentenceCandidates: ((com.kingzcheung.xime.service.SentenceEditSession, String, List<com.kingzcheung.xime.rime.PinyinSyllableOption>, String, (com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidates) -> Unit) -> Unit)? = null,
    val onApplySentenceEdit: ((com.kingzcheung.xime.service.SentenceEditSession, List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>, Boolean, (Boolean) -> Unit) -> Unit)? = null,
    val onSentencePreview: ((com.kingzcheung.xime.service.SentenceEditSession, String) -> Unit)? = null,
    val onSentenceDragPreview: ((com.kingzcheung.xime.service.SentenceEditSession?) -> Unit)? = null,
    val onEndSentencePreview: ((com.kingzcheung.xime.service.SentenceEditSession) -> Unit)? = null,
    var onT9RefreshAfterPreeditEdit: (() -> Unit)? = null,
    /** Installed by the visible editor; the IME service consumes Back before hiding. */
    var onDismissPreeditEditor: (() -> Unit)? = null,
    /**
     * 用户自己关掉拼音编辑条（点 ×、返回键）：先把引擎光标放回编码末尾再关。只关不放回时，
     * 光标留在编码中间看不见，之后退格删的是光标前的字母、删到开头就没反应（12-06 平板 ni|hao）。
     * 选候选、九键左栏、下一项、滑行等照旧用 [onDismissPreeditEditor]，光标位置有意义。
     */
    var onExitPreeditEditor: (() -> Unit)? = null,
    var onPreeditKeyInput: ((String) -> Boolean)? = null,
    var onConsumeStrokeDelete: (() -> Boolean)? = null,
    /** 笔画筛选开着时空格上屏筛出来的首选（#991）；返回 true 表示已处理。 */
    var onStrokeFilterSpace: (() -> Boolean)? = null,
    var onSentenceGlideCode: ((String) -> Boolean)? = null,
    var onSentenceHorizontalDelete: (() -> Unit)? = null,
    /** Touch cursor gestures can enter preedit editing; physical arrows never call this. */
    var onPreeditCursorMove: ((String) -> Boolean)? = null,
    val onLivePreeditEdit: ((com.kingzcheung.xime.rime.PinyinEditSession, String?, Int?, String?, (com.kingzcheung.xime.rime.PinyinEditSession?) -> Unit) -> Unit)? = null
)

/** 剪贴板（含搜索与翻译）（20 个）。 */
data class ClipboardCallbacks(
    val onClipboard: (() -> Unit)? = null,
    val onDismissClipboardPreview: (() -> Unit)? = null,
    val onClipboardSelect: ((String) -> Unit)? = null,
    /** 剪贴板分词面板里选好的几段上屏（text, 原来那条剪贴板）：按粘贴上屏，不算打字。 */
    val onClipboardPartSelect: ((String, String) -> Unit)? = null,
    /** A clipboard record (text or picture) was put into the text from the clipboard board. */
    val onClipboardRecordCommitted: (() -> Unit)? = null,
    val onClipboardImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = null,
    val onClipboardImageShare: ((com.kingzcheung.xime.clipboard.ClipboardImage, String?) -> Unit)? = null,
    val onClipboardImageSystemPaste: (() -> Unit)? = null,
    val onExpandClipboardImages: (() -> Unit)? = null,
    val onCollapseClipboardImages: (() -> Unit)? = null,
    /** Clipboard search bar: open (from the clipboard board), close, submit to the board, paste a result. */
    val onClipboardSearchOpen: (() -> Unit)? = null,
    val onClipboardSearchClose: (() -> Unit)? = null,
    val onClipboardSearchSubmit: (() -> Unit)? = null,
    val onClipboardSearchSelect: ((String) -> Unit)? = null,
    val onClipboardSearchImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = null,
    /** 剪贴板长按「翻译」：打开输入法自带的独立翻译面板；[clipboardTranslateAvailable] 为 false 时菜单里没有这一项。 */
    val onClipboardTranslate: ((String) -> Unit)? = null,
    val clipboardTranslateAvailable: () -> Boolean = { true },
    /** 剪贴板翻译面板「复制」：把译文写入系统剪贴板并提示。 */
    val onClipboardTranslateCopy: ((String) -> Unit)? = null,
    /** 剪贴板翻译面板「配置在线接口 / 接口设置」：跳转到翻译接口设置页。 */
    val onOpenTranslateSettings: (() -> Unit)? = null,
    /**
     * 从剪贴板面板主动拉取远端剪贴板内容（仅剪贴板同步已启用时非空）。
     * 由剪贴板面板导航头的「拉取」按钮触发。
     */
    val onClipboardPullRemote: (() -> Unit)? = null
)

/** 工具面板、工具栏、快捷发送、表情搜索（23 个）。 */
data class ToolPanelCallbacks(
    /**
     * 插件工具栏按钮点击（manifest 声明的 action，如 open_panel）触发。
     * 宿主据此打开对应插件的通用面板。
     */
    val onOpenToolPanel: ((pluginId: String) -> Unit)? = null,
    /**
     * 通用工具面板关闭。
     */
    val onToolPanelClose: (() -> Unit)? = null,
    /**
     * 通用工具面板候选条目点击（AI 生成结果上屏，宿主处理选区替换/追加）。
     */
    val onToolPanelItemClick: ((com.kingzcheung.xime.plugin.core.api.PluginResultItem) -> Unit)? = null,
    /**
     * passive 纯展示面板的 action 节点点击（InfoPanel）：通知插件 actionId 并刷新面板数据。
     */
    val onToolPanelAction: ((actionId: String) -> Unit)? = null,
    /** 工具栏长按插件按钮：取插件给的长按列表（翻译的目标语言）；没有就是 null。 */
    val onToolPanelQuickOptions: (suspend (pluginId: String) -> com.kingzcheung.xime.keyboard.PressMenuOptions?)? = null,
    /** 长按列表里选了一项：翻译栏开着就换，没开就打开再换。 */
    val onToolPanelQuickSelect: ((pluginId: String, key: String, option: String) -> Unit)? = null,
    /**
     * 通用工具面板输入框焦点变化。
     */
    val onToolPanelFocusChange: ((Boolean) -> Unit)? = null,
    /** 翻译栏（display: live）里的字变了。 */
    val onToolPanelTextChange: ((String) -> Unit)? = null,
    val onToolbarEditingAction: ((String) -> Unit)? = null,
    val onUpdateToolbarButtons: ((List<String>) -> Unit)? = null,
    /** 工具栏与菜单同时更新：排列编辑器跨区拖动后一次保存。 */
    val onUpdateQuickActions: ((com.kingzcheung.xime.keyboard.QuickActionLayout) -> Unit)? = null,
    val onShowQuickSendForm: (() -> Unit)? = null,
    val onReviewOcrText: ((String) -> Unit)? = null,
    val onHideQuickSendForm: (() -> Unit)? = null,
    val onQuickSendEditItem: ((Long, String, String) -> Unit)? = null,
    val onQuickSendFormFocusChange: ((Boolean) -> Unit)? = null,
    /** 快捷发送表单"触发编码"输入框焦点变化（决定按键输入路由到编码框）。 */
    val onQuickSendCodeFocusChange: ((Boolean) -> Unit)? = null,
    /** 快捷发送表单保存失败原因变化（null 为清除），弹窗内联红字据此显示。 */
    val onQuickSendFormErrorChange: ((String?) -> Unit)? = null,
    /**
     * 表情搜索里点了一条结果：字进应用输入框。搜索开着时键盘自己的输入框占着输入目标（打的字都进去），
     * 所以这一条不能走 [onCommitExactText]（那会落进搜索框），由服务层直接交给 InputConnection。
     */
    val onExpressionSearchPick: ((String) -> Unit)? = null,
    val onDeleteKaomoji: ((String?) -> String?)? = null,
    /** 表情搜索：同一个搜索框（打开、关闭、回车同剪贴板搜索），[onEmojiSearchSelect] 上屏点中的表情。 */
    val onEmojiSearchOpen: (() -> Unit)? = null,
    val onEmojiSearchSelect: ((String) -> Unit)? = null,
    /** 打开「添加颜文字」键盘输入框，保存或取消后回到「颜文字 › 我的」。 */
    val onAddPersonalKaomoji: (() -> Unit)? = null
)

/** 语音、手写、拆字、日文假名（12 个）。 */
data class InputModeCallbacks(
    val onHandwritingExpand: ((Boolean) -> Unit)? = null,
    val onHandwritingToggle: (() -> Unit)? = null,
    /** 工具栏「拆字」：进入/退出拆字模式。按键路由和候选都由服务层的拆字控制器接管，这里只切模式。 */
    val onRadicalLookupToggle: (() -> Unit)? = null,
    val onVoiceModeChange: ((Boolean) -> Unit)? = null,
    val onVoiceStickyToggle: (() -> Unit)? = null,
    /** 按住说话开始（空格长按 / 悬浮语音小键盘按住）：当次为普通语音，不续听。 */
    val onVoiceHoldStart: (() -> Unit)? = null,
    val onVoiceHoldEnd: (() -> Unit)? = null,
    /** 按住说话松手：按是否自动发送结束会话。 */
    val onVoiceHoldEndAutoSend: ((Boolean) -> Unit)? = null,
    val onVoiceHoldCancel: (() -> Unit)? = null,
    /** 长按左锁：这一轮按普通语音走，不连续续听（不改设置里的连续语音开关）。 */
    val onVoiceNormalLock: (() -> Unit)? = null,
    /** 长按右锁：这一轮按连续语音走（不改设置里的连续语音开关）。 */
    val onVoiceContinuousLock: (() -> Unit)? = null,
    /** 假名按序进入 Rime；变音仅修改仍在组合中的末尾编码。 */
    val onJapaneseKanaAction: ((JapaneseKanaAction) -> Unit)? = null
)

/** 悬浮键盘与悬浮语音小键盘（12 个）。 */
data class FloatingCallbacks(
    val onKeyboardResize: (() -> Unit)? = null,
    val onFloatingModeChange: ((Boolean) -> Unit)? = null,
    val onFloatingKeyboardDrag: ((dx: Float, dy: Float) -> Unit)? = null,
    val onFloatingKeyboardDragEnd: (() -> Unit)? = null,
    /** 调节界面确认：保存新的悬浮旋转角（度）。位置随调节结果一起保存。 */
    val onFloatingKeyboardRotate: ((degrees: Float) -> Unit)? = null,
    /** 普通悬浮态拖四角角标松手：保存新的悬浮宽高与位置（不经过调节界面）。 */
    val onFloatingKeyboardResize: ((widthDp: Int, heightDp: Int, offsetXDp: Int, bottomOffsetDp: Int) -> Unit)? = null,
    /** 进入/退出悬浮语音小键盘（语音条 / 单钮球）。 */
    val onFloatingVoicePadChange: ((Boolean) -> Unit)? = null,
    /** 悬浮语音小键盘上切换连续语音（未在听时开麦，在听时收尾）。 */
    val onFloatingVoicePadContinuousToggle: (() -> Unit)? = null,
    /** 悬浮语音小键盘上报当前可触摸矩形（窗口坐标），宿主并进触摸区。 */
    val onFloatingVoicePadTouchRegionsChanged: ((List<android.graphics.Rect>) -> Unit)? = null,
    val onOneHandedToggle: (() -> Unit)? = null,
    val onOneHandedSwitchSide: (() -> Unit)? = null,
    val onOneHandedExpand: (() -> Unit)? = null
)

/** 设置、方案切换、诊断上报（17 个）。 */
data class SystemCallbacks(
    val onToggleDarkMode: (() -> Unit)? = null,
    val onDismissInlineSuggestions: (() -> Unit)? = null,
    val onReloadConfig: (() -> Unit)? = null,
    val onSettings: (() -> Unit)? = null,
    val onSettingsPage: ((String) -> Unit)? = null,
    val onSwitchSchema: ((String) -> Unit)? = null,
    /** 在「布局」一排点了布局：和 [onSwitchSchema] 一样换方案，但开着手写时回到键盘，不再重开手写。 */
    val onSwitchSchemaForLayout: ((String) -> Unit)? = null,
    val onToggleSchemaSwitch: ((SchemaSwitchUiState) -> Unit)? = null,
    val onHideKeyboard: (() -> Unit)? = null,
    val onSwitchKeyboard: (() -> Unit)? = null,
    val onDismissDeploying: (() -> Unit)? = null,
    /** 引擎起不来时的基础键盘：文字直接上屏、删除回车发系统按键、「重试」马上再准备一次（12-13 P0 排查 R02）。 */
    val onBasicText: ((String) -> Unit)? = null,
    val onBasicKeyCode: ((Int) -> Unit)? = null,
    val onRetryEngine: (() -> Unit)? = null,
    // ---- 上游 1.16.8 新增的回调：原本接在平构造函数末尾，分组后按界面区域归到各组 ----

    /** 菜单「打错了」：记下正在打的键和候选，打开「打错的句子」页。 */
    val onTypoReport: (() -> Unit)? = null,
    /** 菜单「录日志」：开始录；正在录时结束并打开「问题反馈」。 */
    val onFeedbackLog: (() -> Unit)? = null,
    /** 「正在准备」时点「先不换」：不等了，留在现在的键盘。 */
    val onCancelSchemePreparing: (() -> Unit)? = null
)
