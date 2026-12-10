package com.kingzcheung.xime.ui.keyboard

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
 * 都记进邻键表：同一个键上的字母距离为 0，不互为邻键；按偏到旁边的键照常纠。滑行的键位（[snapshot]）不变。
 * 14 键有自己固定的邻键表，不开。
 *
 * 合并键的矩形不管开不开这个都记下来：落点校准要用它（见 [tapFieldKeys]），而那份自己按位置去重、
 * 每颗键只留第一个字母。
 */
class LetterGeometry(
    private val publish: (String) -> Unit,
    private val spelling: SpellingKeyGeometry? = null,
    private val spreadMergedKeys: Boolean = false,
    private val glideSemicolon: Boolean = false,
) {
    private val keys = mutableMapOf<Char, LetterKeyRect>()
    private var semicolon: LetterKeyRect? = null
    private val spellingKeys = mutableMapOf<Char, LetterKeyRect>()
    private val mergedKeys = mutableMapOf<Char, LetterKeyRect>()

    /** [group]：这个键上的字母（合并键是整组，如 "as"），没有时按 [text]。 */
    fun place(text: String, rect: Rect, group: String? = null) {
        if (spelling != null) {
            val code = spelling.code(text) ?: return
            val measured = LetterKeyRect(rect.left, rect.top, rect.width, rect.height)
            if (spellingKeys.put(code, measured) != measured) publish(spelling.encode(spellingKeys))
            return
        }
        val measured = LetterKeyRect(rect.left, rect.top, rect.width, rect.height)
        // 微软双拼的 ing 键可能显示为全角「；」。按原键值登记，只参与滑行，不改邻键表。
        if (glideSemicolon && group == ";") {
            semicolon = measured
            return
        }
        val key = text.lowercase().singleOrNull()?.takeIf { it in 'a'..'z' }
        if (key != null) {
            if (keys.put(key, measured) != measured) publishNeighbors()
            return
        }
        // 合并键（一个键帽两个字母）：两颗字母共用一个矩形。邻键表要不要算它们看 [spreadMergedKeys]——
        // 十四键、十七键在引擎里有自己固定的表，把它们交上去会把它覆盖掉；落点校准则总要它们（按位置去重）。
        val letters = group?.lowercase()?.takeIf { it.length > 1 && it.all { c -> c in 'a'..'z' } } ?: return
        var merged = false
        for (letter in letters) if (mergedKeys.put(letter, measured) != measured) merged = true
        if (merged && spreadMergedKeys) publishNeighbors()
    }

    private fun publishNeighbors() = publish(
        encodeLetterNeighbors(if (spreadMergedKeys && mergedKeys.isNotEmpty()) mergedKeys + keys else keys)
    )

    /** 当前各字母键的根坐标矩形（滑行识别用）。 */
    fun snapshot(): Map<Char, LetterKeyRect> =
        semicolon?.takeIf { keys.size == 26 }?.let { keys + (';' to it) } ?: keys.toMap()

    /**
     * 落点校准用的字母键矩形：单字母键，加上合并键上的字母（两颗字母共用一个矩形，由调用侧按位置去重，
     * 只留第一个字母——见 tapFieldRectsOf）。
     *
     * 与 [snapshot] 分开：滑行认的是单字母键的位置，把合并键加进去会改变它认到的键位；邻键表也是。
     */
    fun tapFieldKeys(): Map<Char, LetterKeyRect> = if (mergedKeys.isEmpty()) keys.toMap() else keys + mergedKeys
}

val LocalLetterGeometry = staticCompositionLocalOf<LetterGeometry?> { null }
