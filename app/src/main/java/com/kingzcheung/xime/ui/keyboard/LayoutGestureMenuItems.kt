package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 布局手势开关（[ToolbarButton.LAYOUT_GESTURE_GROUP]）和普通入口一样可在「排列」里隐藏、排序；
 * 只在适用的布局出现（排列页同样只列出当前键盘会出现的）；这里决定适用布局、开关状态和存储键。
 * 「滑行输入」按当前键盘管两个开关：英文 26 键是英文滑行，中文全拼、双拼 26 键（[chinese] 为真）是「中文滑行输入」，
 * 两个开关各自独立，开英文不会顺带开中文（用户 10-31）。九键（[nine] 为真）上它管「九键滑行」：
 * 以前九键菜单里没有滑行开关，开了九键滑行在键盘上关不掉（用户 11-09）。
 * 「键盘手写」只在 26 键出现，和两个 26 键滑行互斥；九键滑行不互斥（键盘手写在九键上不生效）。
 * 「笔画输入」在 26 键和九键都有：两处都是按键区画一笔筛候选，和键盘手写、三个滑行开关都抢同一笔。
 */
internal fun ToolbarButton.appliesTo(kind: LayoutKind): Boolean = when (this) {
    ToolbarButton.KEYBOARD_HANDWRITING -> kind == LayoutKind.ALPHABETIC
    ToolbarButton.STROKE_INPUT -> kind == LayoutKind.ALPHABETIC || kind == LayoutKind.T9
    ToolbarButton.GLIDE -> kind == LayoutKind.ALPHABETIC || kind == LayoutKind.T9
    ToolbarButton.T9_FLICK -> kind == LayoutKind.T9
    ToolbarButton.FOURTEEN_SWIPE -> kind == LayoutKind.MERGED
    ToolbarButton.KANA_HINTS -> kind == LayoutKind.KANA_KEYPAD
    ToolbarButton.FLICK_DISC -> kind in setOf(LayoutKind.T9, LayoutKind.MERGED, LayoutKind.KANA_KEYPAD)
    else -> true
}

internal fun ToolbarButton.gestureOn(prefs: KeyboardInputPreferences, chinese: Boolean = false, nine: Boolean = false): Boolean = when (this) {
    ToolbarButton.KEYBOARD_HANDWRITING -> prefs.keyboardHandwritingActive
    ToolbarButton.STROKE_INPUT -> prefs.strokeInput
    ToolbarButton.GLIDE -> if (nine) prefs.t9GlideActive else if (chinese) prefs.chineseGlideActive else prefs.englishGlideActive
    ToolbarButton.T9_FLICK -> prefs.t9FlickLettersActive
    ToolbarButton.FOURTEEN_SWIPE -> prefs.fourteenLetterSwipeActive
    ToolbarButton.KANA_HINTS -> prefs.kanaDirectionHints
    ToolbarButton.FLICK_DISC -> prefs.flickDirectionDisc
    else -> false
}

/**
 * 不归「键上滑动」管的开关的存储键（旧键随新键一起写，保持读取兼容）。
 * 滑行、拂动、左右选字母走 [keySlideTarget]，只存 key_slide_* 一份，这里不列（12-14 查重复）。
 * 本地独有的「键盘手写」「笔画输入」仍各有一个存储键：手写保存时会归并进 key_slide_*。
 */
internal fun ToolbarButton.gestureKeys(): List<String> = when (this) {
    ToolbarButton.KEYBOARD_HANDWRITING -> listOf(KeyboardInputPreferences.KEYBOARD_HANDWRITING_KEY)
    ToolbarButton.STROKE_INPUT -> listOf(KeyboardInputPreferences.STROKE_INPUT_KEY)
    ToolbarButton.KANA_HINTS -> listOf("kana_direction_hints")
    ToolbarButton.FLICK_DISC -> listOf("flick_direction_disc_v2", "flick_direction_disc")
    else -> emptyList()
}

/** 菜单里滑行、拂动、左右选字母三个开关就是当前键盘「键上滑动」的一项（12-13）：管哪个键盘、哪一项。 */
internal fun ToolbarButton.keySlideTarget(chinese: Boolean = false, nine: Boolean = false): Pair<SlideKeyboard, KeySlide>? = when (this) {
    ToolbarButton.GLIDE -> (if (nine) SlideKeyboard.T9 else if (chinese) SlideKeyboard.CHINESE_LETTERS else SlideKeyboard.OTHER_LETTERS) to KeySlide.GLIDE
    ToolbarButton.T9_FLICK -> SlideKeyboard.T9 to KeySlide.KEY_LETTERS
    ToolbarButton.FOURTEEN_SWIPE -> SlideKeyboard.MERGED to KeySlide.KEY_LETTERS
    else -> null
}

/**
 * 滑行、拂动、左右选字母：读存着的设置，只改这一个键盘的「键上滑动」（开 = 加上它、冲突的关掉，关 = 拿掉它，一样不剩退回角标），
 * 别的键盘不动，没有锁。
 * 其余开关也读存着的设置再改这一项，不用键盘视图那份（[KeyboardInputPreferences.forSlideKeyboard] 换算过，存盘会把刚改的开关冲掉）；
 * 本地新加的键盘手写、笔画输入走偏好层共享函数。
 */
internal fun ToolbarButton.flipGesture(context: Context, chinese: Boolean = false, nine: Boolean = false) {
    keySlideTarget(chinese, nine)?.let { (keyboard, slide) ->
        val stored = KeyboardInputPreferences.read(context)
        stored.toggleKeySlide(keyboard, slide, slide !in stored.keySlides[keyboard]).save(context)
        return
    }
    val stored = KeyboardInputPreferences.read(context)
    val next = !gestureOn(stored, chinese, nine)
    // 手写、笔画输入与 26 键滑行走偏好层那一组共享函数，开关和设置页改的是同一个规则（互斥在这里，不在按钮里）。
    val updated = when {
        this == ToolbarButton.KEYBOARD_HANDWRITING -> stored.withKeyboardHandwriting(next)
        this == ToolbarButton.STROKE_INPUT -> stored.withStrokeInput(next)
        else -> null
    }
    if (updated != null) {
        updated.save(context)
        return
    }
    val edit = SettingsPreferences.getPrefsPublic(context).edit()
    gestureKeys().forEach { edit.putBoolean(it, next) }
    edit.apply()
}
