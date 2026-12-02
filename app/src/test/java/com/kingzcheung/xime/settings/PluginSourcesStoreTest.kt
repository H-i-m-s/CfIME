package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 插件源存储：官方源谁都改不动，预置源删掉就是删掉（不会被读取悄悄种回来）。
 *
 * 用 Robolectric 是因为存储落在 SharedPreferences，官方源的基址又来自全局配置的读取。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PluginSourcesStoreTest {

    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clearStoredSources() {
        context.getSharedPreferences(PluginSources.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `官方源在增删改三个入口都被拒绝`() {
        val before = PluginSources.sources(context)
        val official = before.first()
        assertEquals(PluginSources.OFFICIAL_ID, official.id)
        assertTrue(official.official)
        assertFalse(official.deletable)

        assertEquals(
            PluginSourceUpdate.Reason.OFFICIAL_IMMUTABLE,
            reason(PluginSources.add(context, PluginSources.OFFICIAL_ID, "冒充官方", listOf("https://example.com/")))
        )
        assertEquals(
            PluginSourceUpdate.Reason.OFFICIAL_IMMUTABLE,
            reason(PluginSources.update(context, PluginSources.OFFICIAL_ID, "改名", listOf("https://example.com/")))
        )
        assertEquals(
            PluginSourceUpdate.Reason.OFFICIAL_IMMUTABLE,
            reason(PluginSources.remove(context, PluginSources.OFFICIAL_ID))
        )

        assertEquals("三个入口都拒绝之后列表一字未动", before, PluginSources.sources(context))
    }

    @Test
    fun `预置源删掉后不会被自动种回，恢复默认订阅能加回来且不重复`() {
        assertTrue(hasPreset())

        assertTrue(PluginSources.remove(context, PluginSources.PRESET_THIRD_PARTY_ID) is PluginSourceUpdate.Success)
        assertFalse("删掉就是删掉", hasPreset())
        assertFalse("再读一次也不该自动种回", hasPreset())

        PluginSources.restoreDefaults(context)
        assertEquals(1, countPreset())

        PluginSources.restoreDefaults(context)
        assertEquals("恢复默认订阅重复调用不该出现第二条", 1, countPreset())
    }

    @Test
    fun `预置源地址为空时视为未配置`() {
        val preset = PluginSources.sources(context).single { it.id == PluginSources.PRESET_THIRD_PARTY_ID }

        // 地址常量填上值之后这条断言依然成立：configured 直接跟着地址走。
        assertEquals(PluginSources.PRESET_THIRD_PARTY_BASE_URL.isNotBlank(), preset.configured)
        assertEquals(preset.configured, PluginSources.configuredSources(context).any { it.id == preset.id })
    }

    @Test
    fun `空地址与非 https 地址被拒绝，https 地址可以加`() {
        assertEquals(
            PluginSourceUpdate.Reason.BLANK_ADDRESS,
            reason(PluginSources.add(context, "mine", "我的源", emptyList()))
        )
        assertEquals(
            PluginSourceUpdate.Reason.BLANK_ADDRESS,
            reason(PluginSources.add(context, "mine", "我的源", listOf("https://a.example/", " ")))
        )
        assertEquals(
            PluginSourceUpdate.Reason.NOT_HTTPS,
            reason(PluginSources.add(context, "mine", "我的源", listOf("http://a.example/")))
        )

        val added = PluginSources.add(context, "mine", "我的源", listOf("https://a.example/"))
        assertTrue(added is PluginSourceUpdate.Success)
        assertEquals(
            listOf("https://a.example/"),
            (added as PluginSourceUpdate.Success).sources.single { it.id == "mine" }.baseUrls
        )

        assertEquals(
            PluginSourceUpdate.Reason.DUPLICATE_ID,
            reason(PluginSources.add(context, "mine", "又一个", listOf("https://b.example/")))
        )
    }

    private fun hasPreset() = PluginSources.sources(context).any { it.id == PluginSources.PRESET_THIRD_PARTY_ID }

    private fun countPreset() = PluginSources.sources(context).count { it.id == PluginSources.PRESET_THIRD_PARTY_ID }

    private fun reason(update: PluginSourceUpdate): PluginSourceUpdate.Reason =
        (update as? PluginSourceUpdate.Rejected)?.reason
            ?: throw AssertionError("预期被拒绝，实际是 $update")
}
