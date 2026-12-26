package com.kingzcheung.xime.service

import android.content.Context
import com.kingzcheung.xime.data.PersonalKaomoji

/**
 * Quick-send form transitions. The form's fields in [InputUIState] change only here, so every way
 * of opening it (new, edit, OCR review) and every way of closing it (its button, the tool panel,
 * the window hiding, the compact toolbar) leaves the same state behind.
 */
internal object QuickSendTransitions {
    fun open(
        state: InputUIState,
        itemId: Long? = null,
        text: String = "",
        code: String = "",
        ocr: Boolean = false,
        kaomoji: Boolean = false,
    ) =
        state.copy(
            showQuickSendForm = true, ocrDraft = ocr,
            quickSendFormFocused = true, quickSendCodeFocused = false,
            quickSendEditingItemId = itemId,
            quickSendEditingItemText = text,
            quickSendEditingItemCode = if (kaomoji) "" else code,
            quickSendKaomojiDraft = kaomoji,
            quickSendFormError = null,
            enterKeyText = if (kaomoji) "回车" else "换行",
        )

    fun close(state: InputUIState, enterKeyText: String) = state.copy(
        showQuickSendForm = false, ocrDraft = false,
        quickSendFormFocused = false, quickSendCodeFocused = false,
        quickSendEditingItemId = null, quickSendEditingItemText = "", quickSendEditingItemCode = "",
        quickSendKaomojiDraft = false,
        quickSendFormError = null,
        enterKeyText = enterKeyText,
    )

    /** 保存失败原因只跟着这一次打开的表单走：写入后由弹窗内联显示，改动文本或重试成功时清掉。 */
    fun withFormError(state: InputUIState, message: String?) = state.copy(quickSendFormError = message)

    /** Draft text always uses a newline key (or single-line return for kaomoji); focus changes never submit the form. */
    fun textFocus(state: InputUIState, focused: Boolean) =
        if (focused) state.copy(
            quickSendFormFocused = true,
            quickSendCodeFocused = false,
            enterKeyText = if (state.kaomojiDraft) "回车" else "换行",
        )
        else state.copy(quickSendFormFocused = false, quickSendCodeFocused = false)

    /** Enter in the one-line code field only returns to the text, never saves. */
    fun codeFocus(state: InputUIState, focused: Boolean) =
        if (focused) state.copy(quickSendFormFocused = true, quickSendCodeFocused = true, enterKeyText = "下一步")
        else state.copy(quickSendCodeFocused = false)
}

/**
 * Opens the quick-send form. Only one keyboard editor takes typed text at a time: clipboard search
 * and the tool panel close, and an overlay (the clipboard board) is left, since its full-screen
 * layer would swallow the form's touches.
 */
internal fun XimeInputMethodService.openQuickSend(
    itemId: Long? = null,
    text: String = "",
    code: String = "",
    ocr: Boolean = false,
    kaomoji: Boolean = false,
) {
    closeClipboardSearch(openBoard = false)
    closeToolPanel()
    keyboardViewModel.closeOverlay()
    uiState.value = QuickSendTransitions.open(uiState.value, itemId, text, code, ocr, kaomoji)
}

/**
 * Saves a kaomoji draft into the personal list. Returns null once stored, or the reason it was
 * rejected; nothing is written to the clipboard or favorite phrases either way.
 */
internal fun saveKaomojiDraft(context: Context, text: String): String? =
    when (val result = PersonalKaomoji.validate(context, text)) {
        is PersonalKaomoji.ValidationResult.Valid -> {
            PersonalKaomoji.add(context, result.face)
            null
        }
        is PersonalKaomoji.ValidationResult.Invalid -> result.message
    }

/** Closes the quick-send form if it is open; its editors no longer take input. */
internal fun XimeInputMethodService.closeQuickSend() {
    val state = uiState.value
    if (!state.showQuickSendForm && !state.quickSendFormFocused) return
    // 常用语的待处理表单跟着表单一起清：返回键、收起键盘、被别的面板顶掉都不经过表单的取消按钮。
    com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(this).clearPendingForm()
    uiState.value = QuickSendTransitions.close(state, editorEnterKeyText())
    QuickSendFormEditTextHolder.editText = null
    QuickSendFormCodeEditTextHolder.editText = null
}
