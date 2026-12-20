package com.kingzcheung.xime.ui.keyboard

/**
 * 测试里只给用得着的那几组回调，其余分组取空实现。
 * 生产构造按界面区域拆成十组，测试不必每组都写出来。
 */
internal fun testKeyboardCallbacks(
    core: CoreCallbacks,
    candidate: CandidateCallbacks = CandidateCallbacks(onCandidateSelect = {}),
    glide: GlideCallbacks = GlideCallbacks(),
    t9: T9Callbacks = T9Callbacks(),
    preedit: PreeditCallbacks = PreeditCallbacks(),
    clipboard: ClipboardCallbacks = ClipboardCallbacks(),
    toolPanel: ToolPanelCallbacks = ToolPanelCallbacks(),
    inputMode: InputModeCallbacks = InputModeCallbacks(),
    floating: FloatingCallbacks = FloatingCallbacks(),
    system: SystemCallbacks = SystemCallbacks(),
): KeyboardCallbacks = KeyboardCallbacks(
    core = core,
    glide = glide,
    t9 = t9,
    candidate = candidate,
    preedit = preedit,
    clipboard = clipboard,
    toolPanel = toolPanel,
    inputMode = inputMode,
    floating = floating,
    system = system,
)
