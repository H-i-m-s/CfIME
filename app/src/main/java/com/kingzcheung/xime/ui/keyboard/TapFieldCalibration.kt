package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.tapmodel.TapFieldGeometry
import com.kingzcheung.xime.tapmodel.TapOffsetLearning
import com.kingzcheung.xime.tapmodel.measurable
import java.util.concurrent.atomic.AtomicInteger

/**
 * 这套键盘的落点指纹（见 [com.kingzcheung.xime.tapmodel.tapLayoutFingerprint]）：非 null 表示这套键盘参与
 * ——26 键全拼、开关开着；null 表示不参与（其余布局、开关关着）。
 *
 * 按键只读这一个值来决定接不接：为 null 时判定与记录一概不建，一次也不碰，整套零开销。
 * 由键盘布局在落位之后提供（见 [KeyboardLayout]），是这套键盘的身份，不是当前统计——统计变化不必让按键重组。
 */
internal val LocalTapFieldCalibration = staticCompositionLocalOf<String?> { null }

/** 这一版键位的版本号，每量出一版新的字母几何取一个（只增、不重复）。 */
private val layoutVersions = AtomicInteger()

/** 取一个还没用过的键位版本号，随几何一起送进模型，判定拿它对场里那一版比。 */
internal fun nextTapFieldLayoutVersion(): Int = layoutVersions.incrementAndGet()

/**
 * 把量出来的字母键矩形换算成判定与场共用的那一份坐标：长度从像素换成 dp。
 *
 * 两边必须同单位：场里的修正量、格距都是 dp（见 [com.kingzcheung.xime.tapmodel.TapOffsetConfig]），
 * 判定拿像素的落点去减 dp 的修正量，挪出来的位置会差一个密度倍，改判就全乱。
 *
 * 非字母键（分号、空格）没有偏移可学；量不全的矩形换算不出宽高，光栅化会直接把它判坏，两者都跳过。
 */
internal fun tapFieldRectsOf(rects: Map<Char, LetterKeyRect>, pixelsPerDp: Float): Map<Char, LetterKeyRect> {
    val keys = LinkedHashMap<Char, LetterKeyRect>(rects.size)
    for ((letter, rect) in rects) {
        if (letter < 'a' || letter > 'z' || !rect.measurable) continue
        keys[letter] = LetterKeyRect(
            x = rect.x / pixelsPerDp,
            y = rect.y / pixelsPerDp,
            width = rect.width / pixelsPerDp,
            height = rect.height / pixelsPerDp,
        )
    }
    return keys
}

/**
 * 把量出来的字母键矩形换算成场要的那套几何。
 *
 * 键盘区取字母键的外接框——场只在有字母的那一片取值，别处不需要修正量，半格的多余由光栅化自己处理。
 * 一个量得全的字母键都没有、键盘区宽高为零、或者单位是坏数时返回 null：这种几何算出来的场处处为零，
 * 看起来像在工作、其实什么都没学，不如当作没量出来（判定也就不改判）。
 */
internal fun tapFieldGeometryOf(
    rects: Map<Char, LetterKeyRect>,
    pixelsPerDp: Float,
    layoutVersion: Int,
): TapFieldGeometry? {
    // 密度为 0 或非有限数时除出来是无穷大或 NaN，几何构造会直接抛；这一版当作没量出来。
    if (!pixelsPerDp.isFinite() || pixelsPerDp <= 0f) return null
    val keys = tapFieldRectsOf(rects, pixelsPerDp)
    if (keys.isEmpty()) return null
    var left = Float.MAX_VALUE
    var top = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    var bottom = -Float.MAX_VALUE
    for (key in keys.values) {
        left = minOf(left, key.x)
        top = minOf(top, key.y)
        right = maxOf(right, key.x + key.width)
        bottom = maxOf(bottom, key.y + key.height)
    }
    return TapFieldGeometry(layoutVersion, keys, left, top, right, bottom)
}

/**
 * 一颗单字母键上的落点校准：把「这一下要不要改判」和「出字后记一笔落点」接到这一下点按上。
 *
 * 拆成两步是因为两者时机不同：[fix] 在按下时算一次（结论由手势自己存着，这一笔手势的每条出字路径都用它），
 * [commit] 在真正出字时才调——被滑行接管、被取消、没出字的那一下不该记进样本。
 *
 * 按键自己的按下高亮、气泡、音效都不经过这里：用户看到的是按了这颗键，出来的可能是旁边那颗。
 * 用不上的场合整个对象不建（见 [LocalTapFieldCalibration]），按键也就一次都不碰。
 */
internal class LetterTapCalibration(
    /** 这颗键自己的字母（小写）。判定、记录都按它，模型也只收小写。 */
    private val letter: Char,
    /** 这颗键现在上屏的大小写（Shift 开着时是大写）：改判后的字母跟着它，和原来送出的字保持同一种写法。 */
    private val uppercase: Boolean,
    /**
     * 各字母键的矩形（像素，键盘根坐标）。按下时取一次，只有判定要用，记录不用。
     * 判之前换算成 dp（见 [tapFieldRectsOf]）：场里的数按 dp 存，两边不同单位会差一个密度倍。
     */
    private val geometry: () -> Map<Char, LetterKeyRect>,
    /** 一 dp 是多少像素（见 [tapFieldRectsOf]）。 */
    private val pixelsPerDp: Float,
    /** 现在是不是按着符号键当 Ctrl：那是快捷键，不是打字，既不判也不记。 */
    private val ctrlHeld: () -> Boolean,
    /** 没改判时照旧点按（这一下不走别的路）。 */
    private val tap: () -> Unit,
    /** 改判过：把结果字母上屏。点按原本送的是这颗键自己的字母，这里要换成别的。 */
    private val deliver: (String) -> Unit,
) {
    /**
     * 按下时判一次：返回要改判成的字母，null 表示照旧（也包括按着 Ctrl 的快捷键）。
     * [x]、[y] 是落点在这颗键里的比例（0..1，左上角为 0）。
     */
    fun fix(x: Float, y: Float): Char? {
        if (ctrlHeld()) return null
        if (!pixelsPerDp.isFinite() || pixelsPerDp <= 0f) return null
        return TapOffsetLearning.fix(letter, x, y, tapFieldRectsOf(geometry(), pixelsPerDp))
    }

    /**
     * 这一下真正出字（点按、提前出字都走到这里）。[sent] 是 [fix] 在按下时给的结果，null 表示没改判。
     *
     * 记的是**实际送出的字母**，改判过就是改判后的那颗。这是简化：判错会自我强化——记错的那颗键会越来越
     * 像用户想按的键，而想按的那颗反而学不到。现在只有收缩、衰减和偏移上限在压着它；「删掉重打、改选纠错
     * 候选」那套负样本还没有，后续单独补。补上之前，这个风险就写在记录这一步。
     */
    fun commit(sent: Char?, x: Float, y: Float) {
        if (ctrlHeld()) {
            tap()
            return
        }
        if (sent == null) {
            TapOffsetLearning.record(letter, x, y)
            tap()
            return
        }
        TapOffsetLearning.record(sent, x, y)
        deliver(if (uppercase) sent.uppercaseChar().toString() else sent.toString())
    }
}
