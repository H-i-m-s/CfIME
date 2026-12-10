package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.tapmodel.TapFieldGeometry
import com.kingzcheung.xime.tapmodel.TapOffsetLearning
import com.kingzcheung.xime.tapmodel.measurable
import java.util.concurrent.atomic.AtomicInteger

/**
 * 这套键盘的落点指纹（见 [com.kingzcheung.xime.tapmodel.tapLayoutFingerprint]）：非 null 表示这套键盘参与
 * ——中文拼音的 26 键、14 键、17 键，开关开着；null 表示不参与（其余布局、开关关着）。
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
 *
 * 同一位置只留第一个字母：合并键（十四键、十七键）上两颗字母登记的是同一个矩形，判定要找「最近的键」时
 * 两颗字母坐标完全重合、距离必然相等，于是永远判成平局、一次都不改判——接上了看着像在工作，实际什么都没发生。
 * 只留一个字母、一颗键就只有一个唯一位置，比较才有胜负。留的是 [rects] 里排在前面的那个，
 * 也就是合并键的代表字母（见 [LetterGeometry.tapFieldKeys]）。
 */
internal fun tapFieldRectsOf(rects: Map<Char, LetterKeyRect>, pixelsPerDp: Float): Map<Char, LetterKeyRect> {
    val keys = LinkedHashMap<Char, LetterKeyRect>(rects.size)
    // 已经占到位置的矩形（像素，与 [rects] 里那几份同一尺度）：两颗字母用的是同一个矩形，按值比就够。
    val taken = ArrayList<LetterKeyRect>(rects.size)
    for ((letter, rect) in rects) {
        if (letter < 'a' || letter > 'z' || !rect.measurable) continue
        if (taken.contains(rect)) continue
        taken += rect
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
 * 一颗字母键上的落点校准：把「这一下要不要改判」和「出字后记一笔落点」接到这一下点按上。
 *
 * 合并键（十四键、十七键）按第一个字母算：点按送出的就是它，判定用的几何也按位置去重、只留第一个字母
 * （见 [tapFieldRectsOf]），滑出的第二个字母走另一条路，既不判也不记。
 *
 * 拆成两步是因为两者时机不同：[press] 在按下时算一次（结论与落点缓存在它返回的那个动作里，这一笔手势的每条
 * 出字路径都执行它），真正出字时才记样本——被滑行接管、被取消、没出字的那一下不该记进样本。
 *
 * 「这颗键没有位置数据」与「这颗键不值得改判」是两件事：前者根本不接（[press] 返回 null），一个样本也不该
 * 产生；后者是判过之后不改判，照旧要记。所以这条判断留在这里，不挤进判定函数——判定返回空同时包含
 * 「算过了，不用改」和「没得判」两种含义，记录侧分不开它们。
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
     * 按下时判一次，返回「这一下出字」要执行的动作：判好的字母与落点都缓存在里面，这一笔手势的每条出字路径
     * 都执行同一个动作。返回 null 表示这颗键没有位置数据，整笔都不接——调用方照旧走普通点按，既不判也不记。
     *
     * [x]、[y] 是落点在这颗键里的比例（0..1，左上角为 0）。
     */
    fun press(x: Float, y: Float): (() -> Unit)? {
        // 换算用的密度坏了就量不出位置，等同于没有几何。
        if (!pixelsPerDp.isFinite() || pixelsPerDp <= 0f) return null
        val rects = geometry()
        // 表为空、或者这颗字母自己没登记（分体键盘右半区那几颗镜像键就把几何置空了）：这颗键的位置不知道，
        // 落点无从归一化，记进去只会把另一个位置的样本混进同一颗字母的均值里，两边都不对。
        if (rects[letter]?.measurable != true) return null
        // 按住符号键当 Ctrl 时点字母是发快捷键，不是打字：不判也不记，交回普通点按。
        if (ctrlHeld()) return null
        val sent = TapOffsetLearning.fix(letter, x, y, tapFieldRectsOf(rects, pixelsPerDp))
        return { commit(sent, x, y) }
    }

    /**
     * 这一下真正出字（点按、提前出字都走到这里）。[sent] 是按下时判好的结论，null 表示没改判。
     *
     * 记的是**实际送出的字母**，改判过就是改判后的那颗。这是简化：判错会自我强化——记错的那颗键会越来越
     * 像用户想按的键，而想按的那颗反而学不到。现在靠收缩、衰减、偏移上限，以及「删掉重打」的负样本
     * （见 TapOffsetLearning）把它拉回来。
     *
     * 记之前再看一眼 Ctrl：按下之后才按住的（按住符号键当 Ctrl 会锁住）这一下就成了快捷键，不该记。
     *
     * 几何一路传下去：「删掉重打」对上之后要把这一次的落点换算到新键上，得用两颗键的矩形；短历史里那条
     * 也要按实际送出的字母换算一次。
     */
    private fun commit(sent: Char?, x: Float, y: Float) {
        if (ctrlHeld()) {
            tap()
            return
        }
        if (sent == null) {
            TapOffsetLearning.record(letter = letter, pressed = letter, x = x, y = y, geometry = geometry)
            tap()
            return
        }
        TapOffsetLearning.record(letter = sent, pressed = letter, x = x, y = y, geometry = geometry)
        deliver(if (uppercase) sent.uppercaseChar().toString() else sent.toString())
    }
}
