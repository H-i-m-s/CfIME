package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 两层索引的边界行为，不依赖基准文件。 */
class NgramTrieEdgeCaseTest {

    @Test
    fun `空树的所有查询都返回空或零`() {
        val trie = NgramTrie()

        assertTrue(trie.next(listOf("学")).isEmpty())
        assertTrue(trie.next(emptyList()).isEmpty())
        assertEquals(0f, trie.getFrequency(listOf("学")), 0f)
        assertEquals(0f, trie.getFrequency(emptyList()), 0f)
        assertEquals(0L, trie.observations(listOf("学")))
        assertEquals(0L, trie.observations(emptyList()))
        assertTrue(trie.getAllEntries().isEmpty())
        assertEquals(0, trie.size())
    }

    @Test
    fun `插入空列表不抛异常也不改变状态`() {
        val trie = NgramTrie()
        trie.insert(emptyList())
        trie.insert(emptyList(), 5)
        assertEquals(0, trie.size())
        assertTrue(trie.getAllEntries().isEmpty())

        trie.insert(listOf("学", "习"), 4)
        trie.insert(emptyList(), 3)
        assertEquals(listOf(listOf("学", "习") to 4), trie.getAllEntries())
        assertEquals(4, trie.size())
    }

    @Test
    fun `次数不是正数时拒绝插入`() {
        val trie = NgramTrie()

        assertThrows(IllegalArgumentException::class.java) { trie.insert(listOf("学"), 0) }
        assertThrows(IllegalArgumentException::class.java) { trie.insert(listOf("学"), -3) }
        assertThrows(IllegalArgumentException::class.java) { trie.insert(listOf("学", "习"), 0) }

        assertEquals(0, trie.size())
        assertTrue(trie.getAllEntries().isEmpty())
    }

    @Test
    fun `同一组 tokens 插入多次次数累加`() {
        val trie = NgramTrie()
        trie.insert(listOf("学", "习"))
        trie.insert(listOf("学", "习"))
        trie.insert(listOf("学", "习"), 3)

        assertEquals(listOf(listOf("学", "习") to 5), trie.getAllEntries())
        assertEquals(5, trie.size())
        assertEquals(1f, trie.next(listOf("学")).single().second, 1e-6f)
        assertEquals(1f, trie.getFrequency(listOf("学", "习")), 1e-6f)
        assertEquals(5L, trie.observations(listOf("学")))
    }

    @Test
    fun `clear 之后所有查询归零`() {
        val trie = NgramTrie()
        trie.insert(listOf("学", "习"), 2)
        trie.insert(listOf("学", "生"), 3)
        assertEquals(5, trie.size())

        trie.clear()

        assertEquals(0, trie.size())
        assertTrue(trie.getAllEntries().isEmpty())
        assertTrue(trie.next(listOf("学")).isEmpty())
        assertTrue(trie.next(emptyList()).isEmpty())
        assertEquals(0f, trie.getFrequency(listOf("学", "习")), 0f)
        assertEquals(0L, trie.observations(listOf("学")))
        assertEquals(0L, trie.observations(emptyList()))

        trie.insert(listOf("学", "习"), 1)
        assertEquals(1, trie.size())
    }
}
