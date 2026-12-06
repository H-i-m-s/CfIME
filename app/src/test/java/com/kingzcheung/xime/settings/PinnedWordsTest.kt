package com.kingzcheung.xime.settings

import com.kingzcheung.xime.viewmodel.PinnedWord
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「固定的词」的分组与显示（见 [PinnedWords]）：同一个词的多条固定合成一行、编码并排，
 * 位次一样只写一次、不一样逐条带上，编码多了截断，0 和 1 都是首位。
 */
class PinnedWordsTest {
    @Test
    fun `the same word under several codes becomes one row with the codes side by side`() {
        // 顺序故意打乱：组里的条目自己按编码排，和引擎读出来的次序一致。
        val pins = listOf(
            PinnedWord("de", "の", 0),
            PinnedWord("33", "の", 0),
            PinnedWord("DE", "の", 0),
        )
        val groups = PinnedWords.group(pins)
        assertEquals(1, groups.size)
        assertEquals("の", groups[0].word)
        assertEquals(listOf("33", "DE", "de"), groups[0].codes)
        // 位次全一样：只写一次。
        assertEquals("33 / DE / de · 首位", groups[0].codeText)
    }

    @Test
    fun `the same place is written once`() {
        val group = PinnedWords.group(listOf(
            PinnedWord("9464", "亻 亍", 3),
            PinnedWord("ZG", "亻 亍", 3),
        )).single()
        assertEquals("9464 / ZG · 第 3 位", group.codeText)
    }

    @Test
    fun `different places carry each code's own place`() {
        val group = PinnedWords.group(listOf(
            PinnedWord("33", "の", 0),
            PinnedWord("DE", "の", 2),
            PinnedWord("de", "の", 1),
        )).single()
        assertEquals(listOf(0, 2, 1), group.places)
        assertEquals("33·首位 / DE·第 2 位 / de·首位", group.codeText)
    }

    @Test
    fun `place 0 and place 1 are the same first place`() {
        assertEquals("首位", PinnedWords.placeText(0))
        assertEquals("首位", PinnedWords.placeText(1))
        assertEquals("第 2 位", PinnedWords.placeText(2))
        // 0 和 1 混在一条里也算同一个位次，只写一次。
        val group = PinnedWords.group(listOf(
            PinnedWord("33", "の", 0),
            PinnedWord("DE", "の", 1),
        )).single()
        assertEquals("33 / DE · 首位", group.codeText)
    }

    @Test
    fun `more than three codes are cut and end with an ellipsis`() {
        val pins = listOf("a", "b", "c", "d").map { PinnedWord(it, "x", 0) }
        val group = PinnedWords.group(pins).single()
        assertEquals("a / b / c … · 首位", group.codeText)
        // 截断只发生在副标题上：组自己还带着全部条目，详情窗口里逐条取消还按这些走。
        assertEquals(4, group.pins.size)
    }

    @Test
    fun `a single code is a row of its own`() {
        val group = PinnedWords.group(listOf(PinnedWord("33", "的", 5))).single()
        assertEquals(listOf("33"), group.codes)
        assertEquals(listOf(5), group.places)
        assertEquals("33 · 第 5 位", group.codeText)
    }

    @Test
    fun `rows follow the smallest code of each group`() {
        val groups = PinnedWords.group(listOf(
            PinnedWord("z", "乙", 0),
            PinnedWord("33", "甲", 0),
            PinnedWord("a", "乙", 0),
        ))
        assertEquals(listOf("甲", "乙"), groups.map { it.word })
    }

    @Test
    fun `search keeps the whole row when the word or any of its codes matches`() {
        val groups = PinnedWords.group(listOf(
            PinnedWord("33", "甲", 0),
            PinnedWord("DE", "甲", 0),
            PinnedWord("ZG", "乙", 0),
        ))
        assertEquals(listOf("甲"), PinnedWords.search(groups, "DE").map { it.word })
        assertEquals(listOf("乙"), PinnedWords.search(groups, "zg").map { it.word })
        assertEquals(listOf("甲"), PinnedWords.search(groups, "甲").map { it.word })
        assertEquals(emptyList<String>(), PinnedWords.search(groups, "zz").map { it.word })
        assertEquals(groups, PinnedWords.search(groups, ""))
    }
}
