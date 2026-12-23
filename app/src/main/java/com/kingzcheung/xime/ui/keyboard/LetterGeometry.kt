package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.keyboard.SpellingKeyGeometry
import com.kingzcheung.xime.keyboard.encodeLetterNeighbors

/**
 * Main-thread layout collector. Only immutable encoded maps cross into the input queue.
 *
 * [spreadMergedKeys]：自建布局里的合并键（a、s 合一个键）。以前只认一个字母的键，合并键不登记，凑不齐 26 个字母，
 * 邻键表交空的，「邻键纠错」开着也不纠（「按到旁边的键时也能出想打的词」做不到）。开了这个时合并键上的每个字母
 * 都记进邻键表：同一个键上的字母距离为 0，不互为邻键；按偏到旁边的键照常纠。只给邻键表用，滑行的键位（[snapshot]）不变。
 * 14 键有自己固定的邻键表（按 [com.kingzcheung.xime.keyboard.FOURTEEN_KEY_NEIGHBORS] 量键位，12-14 起），不开。
 *
 * 落点校准用的是第三张表（[tapFieldKeys]）：一颗键一项，合并键只算一颗、代表字母是组里第一个。
 * 三张表各管各的：邻键表要全部字母，滑行要单字母键，落点校准要「一颗键一个唯一位置」。
 *
 * 落点校准那张表按位置号（[TapKey.position]）排，号不是这里数的，是来源那套的标准排布给的
 * （见 tapFieldSourcePositions）：当前布局合并了键、换了排列，同一个键的号都不会变。
 */
class LetterGeometry(
    private val publish: (String) -> Unit,
    private val spelling: SpellingKeyGeometry? = null,
    private val spreadMergedKeys: Boolean = false,
    private val glideSemicolon: Boolean = false,
    /**
     * 合并键点按送整组（十四键）还是只送代表字母（其余合并键布局）：落点校准的键表要记下
     * 每颗键「送出的是什么」，改判到它时才能送出同一种东西（见 [TapKey.send]）。
     */
    private val mergedKeysSendGroup: Boolean = false,
    /**
     * 来源那套标准排布给的位置号（代表字母 → 位置号，见 tapFieldSourcePositions）。里面没有的字母不进
     * 落点校准那张表，也不占号。
     */
    private val tapPositions: Map<Char, Int> = emptyMap(),
) {
    private val keys = mutableMapOf<Char, LetterKeyRect>()
    private var semicolon: LetterKeyRect? = null
    private val spellingKeys = mutableMapOf<Char, LetterKeyRect>()
    private val mergedKeys = mutableMapOf<Char, LetterKeyRect>()
    /** 所有单个字母的键（含 ä ñ й），给不走引擎的纠错量距离用，见 [com.kingzcheung.xime.keyboard.LiveLetterKeys]。 */
    private val letterKeys = mutableMapOf<Char, LetterKeyRect>()

    /** 落点校准的键表：位置号 → 这颗键。合并键只占一项，第二个字母从不进来。 */
    private val tapKeys = LinkedHashMap<Int, TapKey>()

    /** [tapFieldRevision] 的可观察底层：某颗 tap key 的实测矩形真的变了才加一（见 [putTapKey]）。 */
    private val tapFieldRevisionState = mutableIntStateOf(0)

    /**
     * 落点校准键表的版本计数，从 0 开始只增。某颗键的实测矩形（像素，x/y/宽/高）变了、或者这颗键第一次量到时才动；
     * 同一矩形的重复上报不动。键盘布局在组合里读它，据此重新算签名、决定要不要重造落点几何。
     */
    internal val tapFieldRevision: Int get() = tapFieldRevisionState.intValue

    /** [group]：这个键上的字母（合并键是整组，如 "as"），没有时按 [text]。 */
    fun place(text: String, rect: Rect, group: String? = null) {
        if (spelling != null) {
            val code = group?.let { spelling.codeOfGroup?.invoke(it) } ?: spelling.code(text) ?: return
            val measured = LetterKeyRect(rect.left, rect.top, rect.width, rect.height)
            if (spellingKeys.put(code, measured) != measured) publish(spelling.encode(spellingKeys))
            return
        }
        val measured = LetterKeyRect(rect.left, rect.top, rect.width, rect.height)
        text.lowercase().singleOrNull()?.takeIf { it.isLetter() }?.let { letter ->
            if (letterKeys.put(letter, measured) != measured) com.kingzcheung.xime.keyboard.LiveLetterKeys.publish(letterKeys)
        }
        // 微软双拼的 ing 键可能显示为全角「；」。按原键值登记，只参与滑行，不改邻键表。
        if (glideSemicolon && group == ";") {
            semicolon = measured
            return
        }
        val key = text.lowercase().singleOrNull()?.takeIf { it in 'a'..'z' }
        if (key != null) {
            if (keys.put(key, measured) != measured) publishNeighbors()
            // 单字母键：自己就是一颗键，点按送它自己。布局没给它号的话就不进表（不判也不记）。
            tapPositions[key]?.let { position -> putTapKey(position, TapKey(position, key, measured, key.toString())) }
            return
        }
        // 合并键（一个键帽两个字母）：两颗字母共用一个矩形。
        val letters = group?.lowercase()?.takeIf { it.length > 1 && it.all { c -> c in 'a'..'z' } } ?: return
        // 落点校准这边它就是一颗键：代表字母是组里第一个，第二个字母根本不进这张表。
        tapPositions[letters[0]]?.let { position ->
            putTapKey(position, TapKey(
                position = position,
                letter = letters[0],
                rect = measured,
                send = if (mergedKeysSendGroup) letters else letters.take(1),
            ))
        }
        // 邻键表只在自建合并键布局上要合并键的字母：十四键、十七键在引擎里有自己固定的表，交上去会把它覆盖掉。
        if (!spreadMergedKeys) return
        var merged = false
        for (letter in letters) if (mergedKeys.put(letter, measured) != measured) merged = true
        if (merged) publishNeighbors()
    }

    /** 写一颗键进落点校准键表；只有矩形真的变了（或这颗键第一次量到）才动 [tapFieldRevision]。 */
    private fun putTapKey(position: Int, key: TapKey) {
        val previous = tapKeys.put(position, key)
        if (previous?.rect != key.rect) tapFieldRevisionState.intValue++
    }

    private fun publishNeighbors() = publish(encodeLetterNeighbors(if (mergedKeys.isEmpty()) keys else mergedKeys + keys))

    /** 当前各字母键的根坐标矩形（滑行识别用）。 */
    fun snapshot(): Map<Char, LetterKeyRect> =
        semicolon?.takeIf { keys.size == 26 }?.let { keys + (';' to it) } ?: keys.toMap()

    /**
     * 落点校准的键表：一颗键一项（位置号、代表字母、矩形、它送出的是什么）。合并键只算一颗，第二个字母不在这里。
     *
     * 与 [snapshot] 分开：滑行认的是单字母键的位置，把合并键加进去会改变它认到的键位；邻键表也是。
     */
    internal fun tapFieldKeys(): List<TapKey> = tapKeys.values.toList()

    /**
     * 键表上的「代表字母 → 位置号」：删除键报上来的是字母，而短历史只认位置号，中间靠这张表换算。
     *
     * 与 [tapPositions] 不同：那张是布局给的（包含几何里还没量出来的键），这张只包含真的量到了、
     * 进了落点校准键表的键——没量到的键本来就不参与，删掉它也不该算。
     */
    fun letterPositions(): Map<Char, Int> = tapKeys.values.associate { it.letter to it.position }
}

val LocalLetterGeometry = staticCompositionLocalOf<LetterGeometry?> { null }
