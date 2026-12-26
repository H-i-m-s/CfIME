package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.tapmodel.TAP_FIELD_BOUNDARY_POSITION_BASE
import com.kingzcheung.xime.tapmodel.TapFieldGeometry
import com.kingzcheung.xime.tapmodel.TapOffsetLearning
import com.kingzcheung.xime.tapmodel.measurable
import java.util.concurrent.atomic.AtomicInteger

/**
 * 这套键盘的落点指纹（见 [com.kingzcheung.xime.tapmodel.tapLayoutFingerprint]）：非 null 表示这套键盘参与
 * ——26 键、14 键、17 键与 ClearFlow 的字母键盘，开关开着；null 表示不参与（其余布局、开关关着）。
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
 * 落点校准看到的一颗键：位置号、代表字母、矩形（像素，键盘根坐标）、点按送出的字串。
 *
 * 一颗键一项。合并键（十四键、十七键）在判定与场里也是一颗键——它的第二个字母不在这张表里，
 * 不是被掐掉的，是根本没放进来（见 [LetterGeometry.tapFieldKeys]）。每颗键因此只有一个唯一位置，
 * 判定找「最近的键」时不会因为两颗字母坐标重合而永远判成平局。
 *
 * 位置号与代表字母各管一头：判定、场、存盘都只认位置号（键在哪），代表字母只在两处用——删除键报上来的是
 * 字母，要靠它换回位置（见 [LetterGeometry.letterPositions]）；改判到这颗键时要送出什么（[send]）。
 */
internal class TapKey(
    /**
     * 这颗键的位置号：它第一个字母在**来源那套**标准排布里是第几颗（见 tapFieldSourcePositions）。
     * 当前布局合并了两颗、换了字母排列，这个号都不变——数据能共用、不跟着键数移位，靠的就是这一点。
     * 来源里没有这个字母的键拿不到号，也就不进落点表（不判也不记）。
     */
    val position: Int,
    /** 代表字母（合并键是组里第一个）：只在「删掉的是哪个字母」换回位置号时用到。 */
    val letter: Char,
    /** 这颗键的矩形（像素，键盘根坐标）。 */
    val rect: LetterKeyRect,
    /** 点按这颗键送出的字串：单字母键是它自己，十四键的合并键是整组两个字母（见 [com.kingzcheung.xime.rime.MergedLetterInput.tapValue]）。 */
    val send: String,
    /**
     * 这颗键只划界：非字母键（回车、删除、上档、切符号、空格、标点、侧栏键等）只进几何与最近键竞争，
     * 不接改判、不记样本、不作为 [LetterTapCalibration] 的目标。位置号在 [TAP_FIELD_BOUNDARY_POSITION_BASE] 及以上。
     */
    val boundary: Boolean = false,
    /** 划界键的短标签（设置页示意图里的占位文字）；字母键为空串。 */
    val label: String = "",
)

/**
 * 把键表换算成判定与场共用的那一份坐标：长度从像素换成 dp。只做换算，不增不减——进来几颗键就出去几颗。
 *
 * 两边必须同单位：场里的修正量、格距都是 dp（见 [com.kingzcheung.xime.tapmodel.TapOffsetConfig]），
 * 判定拿像素的落点去减 dp 的修正量，挪出来的位置会差一个密度倍，改判就全乱。
 *
 * 量不全的矩形换算不出宽高，光栅化会直接把它判坏，跳过——判定那边就当这颗键没量出来。
 */
internal fun tapFieldRectsOf(keys: List<TapKey>, pixelsPerDp: Float): Map<Int, LetterKeyRect> {
    val rects = LinkedHashMap<Int, LetterKeyRect>(keys.size)
    for (key in keys) {
        val rect = key.rect
        if (!rect.measurable) continue
        rects[key.position] = LetterKeyRect(
            x = rect.x / pixelsPerDp,
            y = rect.y / pixelsPerDp,
            width = rect.width / pixelsPerDp,
            height = rect.height / pixelsPerDp,
        )
    }
    return rects
}

/**
 * 把键表换算成场要的那套几何。
 *
 * 键盘区取键的外接框——场只在有键的那一片取值，别处不需要修正量，半格的多余由光栅化自己处理。
 * 一个量得全的键都没有、键盘区宽高为零、或者单位是坏数时返回 null：这种几何算出来的场处处为零，
 * 看起来像在工作、其实什么都没学，不如当作没量出来（判定也就不改判）。
 */
internal fun tapFieldGeometryOf(
    keys: List<TapKey>,
    pixelsPerDp: Float,
    layoutVersion: Int,
): TapFieldGeometry? {
    // 密度为 0 或非有限数时除出来是无穷大或 NaN，几何构造会直接抛；这一版当作没量出来。
    if (!pixelsPerDp.isFinite() || pixelsPerDp <= 0f) return null
    val rects = tapFieldRectsOf(keys, pixelsPerDp)
    if (rects.isEmpty()) return null
    var left = Float.MAX_VALUE
    var top = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    var bottom = -Float.MAX_VALUE
    for (rect in rects.values) {
        left = minOf(left, rect.x)
        top = minOf(top, rect.y)
        right = maxOf(right, rect.x + rect.width)
        bottom = maxOf(bottom, rect.y + rect.height)
    }
    // 划界键的短标签按位置号带进几何，只给设置页示意图在占位格上写字用。
    val labels = LinkedHashMap<Int, String>()
    for (key in keys) {
        if (key.position >= TAP_FIELD_BOUNDARY_POSITION_BASE && key.label.isNotEmpty()) {
            labels[key.position] = key.label
        }
    }
    return TapFieldGeometry(layoutVersion, rects, left, top, right, bottom, labels)
}

/**
 * 一颗字母键上的落点校准：把「这一下要不要改判」和「出字后记一笔落点」接到这一下点按上。
 *
 * 从头到尾按位置号说话：判出来的是「该是哪颗键」，记的是「哪颗键的落点」。字母是这颗键此刻印的东西，
 * 换一种排列就变，而位置不变——数据因此能跨字母排列共用（见 [com.kingzcheung.xime.tapmodel.TapOffsetData]）。
 *
 * 合并键（十四键、十七键）在键表里只占一项、一个位置号：判定与记录都按这颗键。滑出的第二个字母走另一条路，
 * 既不判也不记。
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
    /**
     * 这颗键的代表字母（小写）：键表上一颗键一项，它就是这颗键在键表里的身份。判定与记录用它的位置号
     * （见 [TapKey.position]），字母本身只在键表里查一次。
     */
    private val letter: Char,
    /** 这颗键现在上屏的大小写（Shift 开着时是大写）：改判后的字母跟着它，和原来送出的字保持同一种写法。 */
    private val uppercase: Boolean,
    /**
     * 这套键盘的键表（像素，键盘根坐标）：一颗键一项，按下时取一次。
     * 判之前换算成 dp（见 [tapFieldRectsOf]）：场里的数按 dp 存，两边不同单位会差一个密度倍。
     */
    private val geometry: () -> List<TapKey>,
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
     * 按下时判一次，返回「这一下出字」要执行的动作：判好的位置与落点都缓存在里面，这一笔手势的每条出字路径
     * 都执行同一个动作。返回 null 表示这颗键没有位置数据，整笔都不接——调用方照旧走普通点按，既不判也不记。
     *
     * [x]、[y] 是落点在这颗键里的比例（0..1，左上角为 0）。
     */
    fun press(x: Float, y: Float): (() -> Unit)? {
        // 换算用的密度坏了就量不出位置，等同于没有几何。
        if (!pixelsPerDp.isFinite() || pixelsPerDp <= 0f) return null
        val keys = geometry()
        // 先确认这颗键在键表里：不在就说明这套几何没量到它（分体键盘右半区那几颗镜像键就把几何置空了，
        // 量崩的那一版也凑不齐，分体拆开的合并键第二颗也不在表里）。这颗键的位置不知道，落点无从归一化，
        // 记进去只会把另一个位置的样本混进同一颗键的均值里，两边都不对。按代表字母找就够了：一颗键一项、
        // 代表字母不重复，找得到就是它自己；不会因为另一颗键的代表字母恰好对上而放行。
        // 划界键只有哨兵字母，这里再排一遍边界，保证任何情况下都不会把字母改判到只划界的非字母键上。
        val key = keys.firstOrNull { it.letter == letter && !it.boundary } ?: return null
        // 按住符号键当 Ctrl 时点字母是发快捷键，不是打字：不判也不记，交回普通点按。
        if (ctrlHeld()) return null
        val sent = TapOffsetLearning.fix(key.position, x, y, tapFieldRectsOf(keys, pixelsPerDp))
        return { commit(key.position, sent, x, y) }
    }

    /**
     * 这一下真正出字（点按、提前出字都走到这里）。[sent] 是按下时判好的结论，null 表示没改判。
     *
     * 记的是**实际送出的那颗键**，改判过就是改判到的那一颗。这是简化：判错会自我强化——记错的那颗
     * 键会越来越像用户想按的键，而想按的那颗反而学不到。现在靠收缩、衰减、偏移上限，以及「删掉重打」的
     * 负样本（见 TapOffsetLearning）把它拉回来。
     *
     * 记之前再看一眼 Ctrl：按下之后才按住的（按住符号键当 Ctrl 会锁住）这一下就成了快捷键，不该记。
     *
     * 几何一路传下去：「删掉重打」对上之后要把这一次的落点换算到新键上，得用两颗键的矩形；短历史里那条
     * 也要按实际送出的那颗键换算一次。
     */
    private fun commit(pressed: Int, sent: Int?, x: Float, y: Float) {
        if (ctrlHeld()) {
            tap()
            return
        }
        if (sent == null) {
            TapOffsetLearning.record(position = pressed, pressed = pressed, x = x, y = y) { rectsOf(geometry()) }
            tap()
            return
        }
        TapOffsetLearning.record(position = sent, pressed = pressed, x = x, y = y) { rectsOf(geometry()) }
        deliver(sendToken(sent))
    }

    /** 模型按位置号存，所以记录那一路要的是「位置号 → 矩形」。 */
    private fun rectsOf(keys: List<TapKey>): Map<Int, LetterKeyRect> =
        keys.associate { it.position to it.rect }

    /**
     * 改判到这颗键上时要送出的字串：取那颗键自己送的东西（合并键是整组，单字母键是它自己）。
     *
     * Shift 开着时收成它第一个字母的大写——那就是 Shift 状态下点那颗键会送出的字串
     * （见 [com.kingzcheung.xime.rime.MergedLetterInput.tapValue]：合并键的组只在未 Shift 时送）。
     * 取不到那颗键时（几何刚换过）退回自己的代表字母：宁可送出自己这一颗，也不要送一个空字串上屏。
     */
    private fun sendToken(target: Int): String {
        val send = geometry().firstOrNull { it.position == target }?.send ?: letter.toString()
        return if (uppercase) send.first().uppercaseChar().toString() else send
    }
}
