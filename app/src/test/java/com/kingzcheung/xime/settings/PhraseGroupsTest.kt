package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「我的短语」的分组与保存（见 [PhraseGroups]）：同内容多行合成一组、编码框拆成多个编码、
 * 新增取并集、编辑按框里的覆盖、有编码和无编码两个文件之间的搬迁。
 */
class PhraseGroupsTest {
    /** 短语表的两行 a、一列 b，再加一条没填编码的 c：编码短语在前、无编码的在后。 */
    private val entries = listOf(
        DictEntry("甲", "a1", 10),
        DictEntry("甲", "a2", 20),
        DictEntry("乙", "b1"),
        DictEntry("丙", ""),
    )
    private val codedCount = 3

    @Test
    fun `same content becomes one group and keeps the code order`() {
        val groups = PhraseGroups.group(entries, codedCount)
        assertEquals(listOf("甲", "乙", "丙"), groups.map { it.word })
        assertEquals(listOf("a1", "a2"), groups[0].codes)
        assertEquals(listOf(0, 1), groups[0].rows)
        // 组自己带着行在整份列表里的位置，不是组的序号。
        assertEquals(listOf(2), groups[1].rows)
        assertEquals(listOf(3), groups[2].rows)
    }

    @Test
    fun `different content stays apart`() {
        val groups = PhraseGroups.group(entries, codedCount)
        assertEquals(3, groups.size)
    }

    @Test
    fun `a phrase without a code is a group of its own with no codes`() {
        val group = PhraseGroups.group(entries, codedCount).last()
        assertEquals("丙", group.word)
        assertTrue(group.codes.isEmpty())
        assertFalse(group.coded)
    }

    @Test
    fun `search hits the whole group by any of its codes`() {
        val groups = PhraseGroups.group(entries, codedCount)
        assertEquals(listOf("甲"), PhraseGroups.search(groups, "a2").map { it.word })
        assertEquals(listOf("乙"), PhraseGroups.search(groups, "B1").map { it.word })
        assertEquals(listOf("丙"), PhraseGroups.search(groups, "丙").map { it.word })
        assertEquals(emptyList<String>(), PhraseGroups.search(groups, "zz").map { it.word })
        assertEquals(groups, PhraseGroups.search(groups, ""))
    }

    @Test
    fun `adding a code joins the existing group and keeps the old one`() {
        val current = listOf(DictEntry("甲", "a"))
        val save = PhraseGroups.add(current, 1, "甲", listOf("b"), null)
        assertEquals(listOf(DictEntry("甲", "a"), DictEntry("甲", "b")), save.coded)
        assertEquals(emptyList<String>(), save.noCode)
    }

    @Test
    fun `adding a code the group already has changes nothing`() {
        val current = listOf(DictEntry("甲", "a"))
        val save = PhraseGroups.add(current, 1, "甲", listOf("a"), null)
        assertEquals(current, save.coded)
        assertEquals(emptyList<String>(), save.noCode)
    }

    @Test
    fun `adding a code to a phrase without one moves it into the table`() {
        val current = listOf(DictEntry("乙", "b"), DictEntry("甲", ""))
        val save = PhraseGroups.add(current, 1, "甲", listOf("a"), null)
        assertEquals(listOf(DictEntry("乙", "b"), DictEntry("甲", "a")), save.coded)
        assertEquals(emptyList<String>(), save.noCode)
    }

    @Test
    fun `editing replaces the codes instead of adding to them`() {
        val current = listOf(DictEntry("甲", "a"), DictEntry("甲", "b"), DictEntry("乙", "z"))
        val save = PhraseGroups.rewrite(current, 3, listOf(0, 1), "甲", listOf("c"), null)
        assertEquals(listOf(DictEntry("甲", "c"), DictEntry("乙", "z")), save.coded)
    }

    @Test
    fun `clearing the codes moves the group out of the table`() {
        val save = PhraseGroups.rewrite(listOf(DictEntry("甲", "a"), DictEntry("乙", "z")), 2, listOf(0), "甲", emptyList(), null)
        assertEquals(listOf(DictEntry("乙", "z")), save.coded)
        assertEquals(listOf("甲"), save.noCode)
    }

    @Test
    fun `giving a phrase its first code moves it into the table`() {
        val current = listOf(DictEntry("乙", "z"), DictEntry("甲", ""))
        val save = PhraseGroups.rewrite(current, 1, listOf(1), "甲", listOf("a", "b"), null)
        assertEquals(listOf(DictEntry("乙", "z"), DictEntry("甲", "a"), DictEntry("甲", "b")), save.coded)
        assertEquals(emptyList<String>(), save.noCode)
    }

    @Test
    fun `a weight written once lands on every row of the group`() {
        val current = listOf(DictEntry("甲", "a"), DictEntry("甲", "b", 20))
        val save = PhraseGroups.add(current, 2, "甲", listOf("c"), 99)
        assertEquals(listOf(99, 99, 99), save.coded.map { it.weight })
    }

    @Test
    fun `deleting a group removes its rows from both files`() {
        val current = listOf(DictEntry("甲", "a"), DictEntry("甲", "b"), DictEntry("乙", ""), DictEntry("丙", ""))
        val save = PhraseGroups.remove(current, 2, listOf(0, 1, 2))
        assertEquals(emptyList<DictEntry>(), save.coded)
        assertEquals(listOf("丙"), save.noCode)
    }

    @Test
    fun `codes are split on both slashes and cleared of spaces and repeats`() {
        assertEquals(listOf("a", "b", "c"), PhraseGroups.splitCodes("a / b／c // a"))
        assertEquals(listOf("a", "b"), PhraseGroups.splitCodes("  a/  / b / "))
        assertEquals(listOf("a"), PhraseGroups.splitCodes("a/a/a"))
        assertEquals(emptyList<String>(), PhraseGroups.splitCodes("   "))
    }
}
