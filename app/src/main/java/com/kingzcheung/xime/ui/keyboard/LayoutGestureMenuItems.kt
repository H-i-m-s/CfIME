package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.LayoutFeature
import com.kingzcheung.xime.settings.LayoutFeatures
import com.kingzcheung.xime.settings.LayoutKind

/**
 * 布局手势开关（[ToolbarButton.LAYOUT_GESTURE_GROUP]）和普通入口一样可在「排列」里隐藏、排序；
 * 这里决定适用布局、开关状态和存储键。不适用的布局下，菜单、工具栏里已保存的位置置灰保留，
 * 点击只弹原因提示（[gestureUnavailableReason]）；排列页仍只列出当前键盘适用的入口。
 * 「滑行输入」按当前键盘管两个开关：英文 26 键是英文滑行，中文全拼、双拼 26 键（[chinese] 为真）是「中文滑行输入」，
 * 两个开关各自独立，开英文不会顺带开中文（用户 10-31）。九键（[nine] 为真）上它管「九键滑行」：
 * 以前九键菜单里没有滑行开关，开了九键滑行在键盘上关不掉（用户 11-09）。
 * 「键盘手写」只在中文 26 键和合并键生效，和同一键盘的滑行互斥；九键、英文及其他语言下在菜单里置灰。
 * 「笔画输入」在中文 26 键和九键出现：两处都是按键区画一笔筛候选。笔画输入只在有候选时接管那一笔，
 * 没候选时那一笔归滑行，所以它和滑行输入不互斥（用户 12-22）；和键盘手写是真抢同一片按键区，互斥。
 */
internal fun ToolbarButton.appliesTo(profile: InputProfile): Boolean {
    val kind = profile.layout.kind
    return when (this) {
        // 键盘手写：能力表要求拼音/双拼方案的字母键布局（26 键与 14/17 键合并键），且只在中文下出现。
        // 「哪些布局有字母键」由能力表判（LayoutNeed.LETTER_KEYS 只在 26 键、合并键上成立），这里只补语言。
        ToolbarButton.KEYBOARD_HANDWRITING -> profile.language == InputLanguage.CHINESE &&
            LayoutFeatures.supports(LayoutFeature.KEYBOARD_HANDWRITING, profile)
        // 笔画输入：中文 26 键与九键；英文/其他语言及合并键、注音、假名不出现。
        ToolbarButton.STROKE_INPUT -> profile.language == InputLanguage.CHINESE &&
            (kind == LayoutKind.ALPHABETIC || kind == LayoutKind.T9)
        ToolbarButton.GLIDE -> kind == LayoutKind.ALPHABETIC || kind == LayoutKind.T9
        ToolbarButton.T9_FLICK -> kind == LayoutKind.T9
        ToolbarButton.FOURTEEN_SWIPE -> kind == LayoutKind.MERGED
        ToolbarButton.KANA_HINTS -> kind == LayoutKind.KANA_KEYPAD
        ToolbarButton.FLICK_DISC -> kind in setOf(LayoutKind.T9, LayoutKind.MERGED, LayoutKind.KANA_KEYPAD)
        else -> true
    }
}

/**
 * 布局手势开关在当前语言和布局下不能用时的原因（给普通用户看的通俗说法）；可用时为 null。
 * 除语言和布局外，「滑行输入」还受两个状态影响：[glideContextAvailable] 为假表示当前不是英文、
 * 中文全拼/双拼 26 键或九键；[glideBlockedByCursor] 为真表示「键盘滑动」设成了移动光标，
 * 整条字母区轨迹归光标手势，滑行暂时不能用。
 */
internal fun ToolbarButton.gestureUnavailableReason(
    profile: InputProfile,
    glideContextAvailable: Boolean = true,
    glideBlockedByCursor: Boolean = false,
): String? {
    if (!appliesTo(profile)) return when (this) {
        ToolbarButton.KEYBOARD_HANDWRITING ->
            if (profile.language == InputLanguage.CHINESE) "键盘手写需要字母键布局（如 26 键、14/17 键），当前键盘不支持"
            else "键盘手写仅支持中文输入"
        ToolbarButton.STROKE_INPUT -> "笔画输入仅在中文 26 键或九键可用"
        ToolbarButton.GLIDE -> "滑行输入仅在 26 键或九键可用"
        ToolbarButton.T9_FLICK -> "拂动选字母仅在九键可用"
        ToolbarButton.FOURTEEN_SWIPE -> "左右滑选字母仅在合并键布局可用"
        ToolbarButton.KANA_HINTS -> "假名提示仅在假名键盘可用"
        ToolbarButton.FLICK_DISC -> "拂动圆盘仅在九键、合并键或假名键盘可用"
        else -> "当前键盘不支持该功能"
    }
    if (this == ToolbarButton.GLIDE) {
        if (!glideContextAvailable) return "滑行输入仅在英文 26 键、中文全拼/双拼 26 键或九键可用"
        if (glideBlockedByCursor) return "左右滑已设为移动光标，滑行输入暂不可用"
    }
    return null
}

internal fun ToolbarButton.gestureOn(
    prefs: KeyboardInputPreferences,
    chinese: Boolean = false,
    nine: Boolean = false,
    keyboard: SlideKeyboard? = null,
): Boolean = when (this) {
    // 键盘手写在 keySlides 里按键盘存：问当前这一类键盘有没有它，不再看「任意键盘开着」的旧开关。
    ToolbarButton.KEYBOARD_HANDWRITING -> keyboard?.let { KeySlide.HANDWRITING in prefs.keySlides[it] }
        ?: prefs.keyboardHandwritingActive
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
internal fun ToolbarButton.keySlideTarget(
    chinese: Boolean = false,
    nine: Boolean = false,
    keyboard: SlideKeyboard? = null,
): Pair<SlideKeyboard, KeySlide>? = when (this) {
    ToolbarButton.GLIDE -> (keyboard ?: if (nine) SlideKeyboard.T9
        else if (chinese) SlideKeyboard.CHINESE_LETTERS else SlideKeyboard.OTHER_LETTERS) to KeySlide.GLIDE
    ToolbarButton.T9_FLICK -> (keyboard ?: SlideKeyboard.T9) to KeySlide.KEY_LETTERS
    ToolbarButton.FOURTEEN_SWIPE -> (keyboard ?: SlideKeyboard.MERGED) to KeySlide.KEY_LETTERS
    else -> null
}

/**
 * 滑行、拂动、左右选字母、键盘手写：读存着的设置，只改当前这一类键盘的「键上滑动」，
 * 别的键盘不动；冲突项由 [KeySlides.toggle]/[KeySlides.with] 按规则关掉。
 * 笔画输入本身是全局开关，开启时只清掉它会接管的类别键盘（中文 26、九键）上的手写，不动滑行
 * （笔画输入只在有候选时接管那一笔，没候选时那一笔归滑行，见 [KeyboardInputPreferences.withStrokeInput]）。
 */
internal fun ToolbarButton.flipGesture(
    context: Context,
    chinese: Boolean = false,
    nine: Boolean = false,
    keyboard: SlideKeyboard? = null,
) {
    val stored = KeyboardInputPreferences.read(context)
    keySlideTarget(chinese, nine, keyboard)?.let { (target, slide) ->
        val on = slide !in stored.keySlides[target]
        stored.toggleKeySlide(target, slide, on).save(context)
        return
    }
    when (this) {
        ToolbarButton.KEYBOARD_HANDWRITING -> {
            // 只有中文 26 键和中文合并键能存手写；没给类别时沿用旧调用方的默认（中文 26 键）。
            val target = keyboard ?: SlideKeyboard.CHINESE_LETTERS
            if (KeySlide.HANDWRITING !in target.options) return
            val on = KeySlide.HANDWRITING !in stored.keySlides[target]
            var updated = stored.toggleKeySlide(target, KeySlide.HANDWRITING, on)
            // 手写与笔画输入抢同一片按键区：开手写要关掉笔画输入（单开关，别无选择）。
            if (on) updated = updated.withStrokeInput(false)
            updated.save(context)
            return
        }
        ToolbarButton.STROKE_INPUT -> {
            val on = !stored.strokeInput
            if (!on) {
                stored.copy(handwriting = stored.handwriting.copy(strokeInput = false)).save(context)
                return
            }
            // 笔画输入在中文 26 键和九键生效；打开时只清这两类键盘上与它真冲突的键盘手写，滑行照旧留着
            // （笔画输入只在有候选时接管那一笔，没候选时那一笔归滑行，用户 12-22），别的键盘保持原样。
            var slides = stored.keySlides
            for (target in listOf(SlideKeyboard.CHINESE_LETTERS, SlideKeyboard.T9)) {
                slides = slides.set(target, slides[target] - setOf(KeySlide.HANDWRITING))
            }
            stored.copy(
                gesture = stored.gesture.copy(keySlides = slides),
                handwriting = stored.handwriting.copy(strokeInput = true),
            ).withLegacyFromSlides().save(context)
            return
        }
        else -> Unit
    }
    val next = !gestureOn(stored, chinese, nine, keyboard)
    val edit = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context).edit()
    gestureKeys().forEach { edit.putBoolean(it, next) }
    edit.apply()
}
