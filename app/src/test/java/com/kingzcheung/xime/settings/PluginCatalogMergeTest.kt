package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多源目录合并：同标识只留一条，官方胜出，被丢弃的条目要能被记录。 */
class PluginCatalogMergeTest {

    private fun plugin(id: String, name: String = id) = MarketPlugin(id = id, name = name)

    private fun catalog(id: String, official: Boolean, vararg plugins: MarketPlugin) =
        PluginSourceCatalog(sourceId = id, sourceName = id, official = official, plugins = plugins.toList())

    @Test
    fun `同标识冲突时官方胜出，被丢弃的标识记在返回值里`() {
        val merged = mergePluginCatalogs(
            listOf(
                // 第三方先出现：顺序不能影响结果，否则先连上的源就能冒充官方。
                catalog("preset-third-party", false, plugin("demo", "第三方版"), plugin("only-third")),
                catalog("official", true, plugin("demo", "官方版")),
            )
        )

        assertEquals(listOf("demo", "only-third"), merged.plugins.map { it.plugin.id })
        val winner = merged.plugins.first { it.plugin.id == "demo" }
        assertEquals("官方版", winner.plugin.name)
        assertTrue(winner.official)
        assertEquals("official", winner.sourceId)

        assertEquals(listOf(DiscardedPlugin("demo", "preset-third-party")), merged.discarded)
    }

    @Test
    fun `官方内部多条线路重复按标识去重，不算冲突`() {
        val merged = mergePluginCatalogs(
            listOf(
                catalog("official", true, plugin("a"), plugin("a")),
                catalog("official", true, plugin("a"), plugin("b")),
            )
        )

        assertEquals(listOf("a", "b"), merged.plugins.map { it.plugin.id })
        assertTrue("同一出版方的线路镜像不是冲突", merged.discarded.isEmpty())
    }

    @Test
    fun `第三方之间撞标识也只留一条并记下后到的那个`() {
        val merged = mergePluginCatalogs(
            listOf(
                catalog("third-a", false, plugin("x")),
                catalog("third-b", false, plugin("x")),
            )
        )

        assertEquals(listOf("x"), merged.plugins.map { it.plugin.id })
        assertEquals("third-a", merged.plugins.single().sourceId)
        assertFalse(merged.plugins.single().official)
        assertEquals(listOf(DiscardedPlugin("x", "third-b")), merged.discarded)
    }

    @Test
    fun `同一源的多条线路重复不记冲突`() {
        val merged = mergePluginCatalogs(
            listOf(catalog("third-a", false, plugin("x")), catalog("third-a", false, plugin("x")))
        )

        assertEquals(listOf("x"), merged.plugins.map { it.plugin.id })
        assertTrue(merged.discarded.isEmpty())
    }

    @Test
    fun `没有标识的条目跳过`() {
        val merged = mergePluginCatalogs(
            listOf(catalog("official", true, plugin("", "无标识")), catalog("third-a", false, plugin("ok")))
        )

        assertEquals(listOf("ok"), merged.plugins.map { it.plugin.id })
        assertTrue(merged.discarded.isEmpty())
    }
}
