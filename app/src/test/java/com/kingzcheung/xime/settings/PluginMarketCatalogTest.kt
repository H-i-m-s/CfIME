package com.kingzcheung.xime.settings

import com.kingzcheung.xime.plugin.core.model.Publisher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多源目录：一个源挂掉不影响别的源、同标识官方胜出且落在官方分组、随包插件归官方、安装前的归属校验。
 *
 * 全是纯逻辑：不联网，也不碰 Context。
 */
class PluginMarketCatalogTest {

    private val officialSource = PluginSourceEntry(
        id = PluginSources.OFFICIAL_ID, name = "官方",
        baseUrls = listOf("https://index.example.com/store/"),
        official = true, deletable = false,
    )
    private val thirdSource = PluginSourceEntry(
        id = PluginSources.PRESET_THIRD_PARTY_ID, name = "SSS 的插件源",
        baseUrls = listOf("https://third.example.com/store/"),
        official = false, deletable = true,
    )

    private fun plugin(id: String, name: String = id, vararg versions: String) = MarketPlugin(
        id = id, name = name, currentVersion = versions.firstOrNull().orEmpty(),
        versions = versions.map { PluginVersion(version = it) },
    )

    private fun succeeded(source: PluginSourceEntry, vararg plugins: MarketPlugin) = SourceCatalogResult(
        sourceId = source.id, sourceName = source.name, official = source.official,
        plugins = plugins.toList(), endpoint = "example.com",
    )

    private fun failed(source: PluginSourceEntry, reason: String) = SourceCatalogResult(
        sourceId = source.id, sourceName = source.name, official = source.official,
        failureReason = reason,
    )

    @Test
    fun `一个源失败只影响它自己，别的源照常有结果`() {
        val snapshot = buildMarketCatalog(
            listOf(failed(thirdSource, "连接超时"), succeeded(officialSource, plugin("a", "A")))
        )

        assertEquals(listOf("a"), snapshot.entries.map { it.plugin.id })
        assertEquals("连接超时", snapshot.sources.single { it.sourceId == thirdSource.id }.failureReason)
        assertNull(snapshot.sources.single { it.sourceId == officialSource.id }.failureReason)
    }

    @Test
    fun `官方源失败时第三方条目照样在，整体不会退化成随包目录`() {
        val bundled = PluginsDirectIndex(plugins = listOf(plugin("caption", "字幕", "0.1.0")))
        val snapshot = buildMarketCatalog(
            listOf(failed(officialSource, "HTTP 500"), succeeded(thirdSource, plugin("ext", "扩展", "1.0"))),
            bundled,
        )

        // 第三方源的条目在，而且不属于官方；官方那头只剩随包内容（离线可用的那几条）。
        val ext = snapshot.entries.single { it.plugin.id == "ext" }
        assertEquals(thirdSource.id, ext.sourceId)
        assertFalse(ext.official)
        assertEquals(officialSource.id, snapshot.entries.single { it.plugin.id == "caption" }.sourceId)
        assertEquals("HTTP 500", snapshot.sources.single { it.sourceId == officialSource.id }.failureReason)
    }

    @Test
    fun `同标识冲突官方胜出，并且落在官方分组里`() {
        // 第三方先给：顺序不该影响结果，否则先连上的源就能冒充官方。
        val snapshot = buildMarketCatalog(
            listOf(
                succeeded(thirdSource, plugin("demo", "第三方版", "1.0")),
                succeeded(officialSource, plugin("demo", "官方版", "1.0")),
            )
        )

        assertEquals(listOf("demo"), snapshot.entries.map { it.plugin.id })
        val winner = snapshot.entries.single()
        assertEquals("官方版", winner.plugin.name)
        assertEquals(officialSource.id, winner.sourceId)
        assertTrue(winner.official)
        assertEquals(listOf(DiscardedPlugin("demo", thirdSource.id)), snapshot.discarded)
    }

    @Test
    fun `第三方条目算第三方出版方，官方条目算官方`() {
        assertEquals(Publisher.OFFICIAL, publisherOf(officialSource))
        assertEquals(Publisher.THIRD_PARTY, publisherOf(thirdSource))

        val snapshot = buildMarketCatalog(
            listOf(succeeded(thirdSource, plugin("ext", "扩展", "1.0")), succeeded(officialSource, plugin("o", "O", "1.0")))
        )
        val ext = snapshot.entries.single { it.plugin.id == "ext" }
        assertFalse(ext.official)
        assertEquals(Publisher.THIRD_PARTY, publisherOf(thirdSource))
    }

    @Test
    fun `归属校验拒绝源与条目错配，也拒绝目录里没有的版本`() {
        val officialEntry = MergedPlugin(
            plugin = plugin("demo", "官方版", "1.0"),
            sourceId = officialSource.id, sourceName = officialSource.name, official = true,
        )
        val thirdEntry = MergedPlugin(
            plugin = plugin("ext", "扩展", "1.0"),
            sourceId = thirdSource.id, sourceName = thirdSource.name, official = false,
        )
        val v1 = PluginVersion(version = "1.0")

        // 拿第三方源去装官方目录里的包，以及反过来，都必须被拒绝。
        assertNotNull(checkPluginOwnership(thirdSource, officialEntry, v1))
        assertNotNull(checkPluginOwnership(officialSource, thirdEntry, v1))
        // 对得上就放行。
        assertNull(checkPluginOwnership(officialSource, officialEntry, v1))
        assertNull(checkPluginOwnership(thirdSource, thirdEntry, v1))
        // 版本对不上同样拒绝：版本号以该源目录里登记的为准。
        assertNotNull(checkPluginOwnership(thirdSource, thirdEntry, PluginVersion(version = "9.9")))
    }

    @Test
    fun `随包插件并进官方源，第三方源拿不到随包目录`() {
        val bundled = PluginsDirectIndex(plugins = listOf(plugin("caption", "字幕", "0.1.0")))
        val snapshot = buildMarketCatalog(
            listOf(
                succeeded(officialSource, plugin("ai_reply", "AI 回复", "0.7.0")),
                succeeded(thirdSource, plugin("ext", "扩展", "1.0")),
            ),
            bundled,
        )

        val caption = snapshot.entries.single { it.plugin.id == "caption" }
        assertEquals(officialSource.id, caption.sourceId)
        assertTrue(caption.official)
        assertTrue(
            "随包插件只属于官方源",
            snapshot.entries.filter { it.plugin.id == "caption" }.all { it.sourceId == officialSource.id },
        )
    }

    @Test
    fun `已下架插件对所有源都过滤`() {
        val retired = "com.kingzcheung.xime.plugin.ai_translate"
        val snapshot = buildMarketCatalog(
            listOf(
                succeeded(officialSource, plugin(retired, "旧翻译", "1.0")),
                succeeded(thirdSource, plugin(retired, "旧翻译", "1.0"), plugin("ok", "OK", "1.0")),
            )
        )

        assertEquals(listOf("ok"), snapshot.entries.map { it.plugin.id })
    }
}
