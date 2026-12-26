package com.kingzcheung.xime.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentUsageStoreTest {

    @Test
    fun `新值置顶`() {
        val result = RecentUsageStore.record(listOf("a", "b"), "c")
        assertEquals(listOf("c", "a", "b"), result)
    }

    @Test
    fun `已存在的值置顶去重`() {
        val result = RecentUsageStore.record(listOf("a", "b", "c"), "b")
        assertEquals(listOf("b", "a", "c"), result)
    }

    @Test
    fun `重复点击同一值不产生重复项`() {
        var list = emptyList<String>()
        repeat(5) { list = RecentUsageStore.record(list, "x") }
        assertEquals(listOf("x"), list)
    }

    @Test
    fun `超出上限截断末尾`() {
        var list = emptyList<String>()
        for (i in 0 until RecentUsageStore.MAX_COUNT + 5) {
            list = RecentUsageStore.record(list, "k$i")
        }
        assertEquals(RecentUsageStore.MAX_COUNT, list.size)
        assertEquals("k${RecentUsageStore.MAX_COUNT + 4}", list.first())
        assertEquals("k5", list.last())
    }

    @Test
    fun `空列表首次记录`() {
        assertEquals(listOf("a"), RecentUsageStore.record(emptyList(), "a"))
    }

    @Test
    fun `删除存在的项并保留其余顺序`() {
        val result = RecentUsageStore.remove(listOf("a", "b", "c"), "b")
        assertEquals(listOf("a", "c"), result)
    }

    @Test
    fun `删除不存在的项返回原列表`() {
        val list = listOf("a", "b")
        assertEquals(list, RecentUsageStore.remove(list, "x"))
    }

    @Test
    fun `删除首尾项不影响其他项顺序`() {
        val list = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "d"), RecentUsageStore.remove(list, "a"))
        assertEquals(listOf("a", "b", "c"), RecentUsageStore.remove(list, "d"))
    }
}
