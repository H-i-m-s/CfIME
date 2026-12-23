package com.kingzcheung.xime.service

import android.widget.EditText

/**
 * Where typed and committed text goes: the host editor or one of the keyboard's own editors.
 * Clipboard search and the emoji panel's search bar both type through the tool-panel editor.
 * When several internal flags are set, quick send wins, then emoji search, then the panel flags,
 * as only one of them can be open (each opening drops the others).
 */
internal sealed interface InputTarget {
    object Host : InputTarget
    data class QuickSend(val code: Boolean) : InputTarget
    object ToolPanel : InputTarget
    object ClipboardSearch : InputTarget
    /** 表情面板的搜索条：主键盘打的字进搜索框，不上屏到背后的应用。 */
    object EmojiSearch : InputTarget
    /** 长按气泡编辑面板：键盘按键经 Rime 组字、选候选后直接写进面板的输入框。 */
    object LongPressBubble : InputTarget

    val isInternal: Boolean get() = this !== Host

    /** The keyboard's own editor for this target; null for the host or a panel not composed yet. */
    fun editText(): EditText? = when (this) {
        Host -> null
        is QuickSend -> if (code) QuickSendFormCodeEditTextHolder.editText else QuickSendFormEditTextHolder.editText
        ToolPanel, ClipboardSearch, EmojiSearch -> ToolPanelEditTextHolder.editText
        LongPressBubble -> LongPressBubbleEditTextHolder.editText
    }
}

/**
 * The tool-panel focus flag after its field gains or loses view focus. While clipboard search or
 * emoji search is open its field is the only place keys go, so a lost view focus (switching layout
 * from the toolbar, 10-30) must not send typing to the app behind it; only closing search ends it.
 */
internal fun InputUIState.toolPanelFocusAfter(viewFocused: Boolean): Boolean =
    viewFocused || clipboardSearchVisible || emojiSearchVisible

internal val InputUIState.inputTarget: InputTarget get() = when {
    quickSendFormFocused -> InputTarget.QuickSend(code = quickSendCodeFocused)
    // 长按气泡编辑面板开着时键盘只服务于它的输入框（包括中文组字、英文和符号）。
    LongPressBubbleEditTextHolder.editText != null -> InputTarget.LongPressBubble
    // 表情搜索排在工具面板前面：它开着时工具面板一定已经关掉了（见 applyEmojiSearchInput），
    // 这里多一层保险，免得两个开关同时为真时字去了别处。
    emojiSearchVisible -> InputTarget.EmojiSearch
    toolPanelInputFocused -> if (clipboardSearchVisible) InputTarget.ClipboardSearch else InputTarget.ToolPanel
    else -> InputTarget.Host
}

/** 键盘自己的输入框里在光标处插入（有选中就替换）；光标放到插入内容后面。 */
internal fun EditText.insertAtCursor(value: String) {
    // 长按编辑框里正显示着还没选词的拼音时，插入的字直接把它顶掉，不把拼音留在正文前面。
    if (this is com.kingzcheung.xime.ui.keyboard.BubbleEditorField && replaceComposingPreviewWith(value)) return
    val start = selectionStart.coerceAtLeast(0).coerceAtMost(length())
    val end = selectionEnd.coerceAtLeast(start).coerceAtMost(length())
    text?.replace(start, end, value)
    try { setSelection(start + value.length) } catch (_: Exception) {}
}

/** 同上面：有选中就删选中，否则删光标前一个字（整字：表情、国旗、带变体的字不拆成半个）。 */
internal fun EditText.deleteAtCursor() {
    // 删到组字拼音上时先把拼音收掉，下一键从干净的光标位置开始。
    if (this is com.kingzcheung.xime.ui.keyboard.BubbleEditorField && clearComposingPreview()) return
    val content = text ?: return
    val selection = internalBackspaceRange(content, selectionStart, selectionEnd) ?: return
    content.delete(selection.first, selection.last + 1)
    try { setSelection(selection.first) } catch (_: Exception) {}
}

/**
 * 键盘自己的输入框（新增固定、剪贴板搜索、工具面板、长按气泡符号编辑）里点一下删除删哪一段，和应用里的退格一样：
 * 有选区删选区，否则删光标前一个完整的字（表情、国旗、带变体的字不拆成半个）。没东西可删时为 null。
 */
internal fun internalBackspaceRange(text: CharSequence, selectionStart: Int, selectionEnd: Int): IntRange? {
    // 往回拖出的选区起点在终点后面；没有光标时是 -1。
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(start, text.length)
    if (end > start) return start until end
    if (start == 0) return null
    // 只看光标前一小段：长草稿每删一下不整段拷贝；最长的组合表情也远短于这个窗口。
    val windowStart = (start - 64).coerceAtLeast(0)
    val window = text.subSequence(windowStart, start).toString()
    return (windowStart + graphemeStartBefore(window, window.length)) until start
}
