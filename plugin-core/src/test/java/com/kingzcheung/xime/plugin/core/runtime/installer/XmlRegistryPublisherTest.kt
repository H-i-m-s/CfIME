package com.kingzcheung.xime.plugin.core.runtime.installer

import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.plugin.core.model.Publisher
import com.kingzcheung.xime.plugin.core.model.TrustLevel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 注册表里 `<publisher>` 标签的读写回归测试。
 *
 * 这个标签是后加的：老用户的 plugins.xml 里只有 `<source>`。所以读取端必须能在缺标签、
 * 标签值被改坏的情况下按安装通道推导出出版方，且推导结果与引入 publisher 之前的信任判定一致，
 * 否则升级后老插件的「官方 / 第三方」标记会集体变样。
 */
class XmlRegistryPublisherTest {

    @Test
    fun `老注册表没有 publisher 标签时按安装通道推导`() {
        val imported = single(source = "FILE", publisher = null)
        assertEquals(Publisher.THIRD_PARTY, imported.publisher)
        assertEquals(TrustLevel.THIRD_PARTY, imported.trustLevel)

        val fromStore = single(source = "REMOTE", publisher = null)
        assertEquals(Publisher.OFFICIAL, fromStore.publisher)
        assertEquals(TrustLevel.TRUSTED, fromStore.trustLevel)

        assertEquals(Publisher.OFFICIAL, single(source = "ASSET", publisher = null).publisher)
        assertEquals(Publisher.OFFICIAL, single(source = "SYSTEM", publisher = null).publisher)
    }

    @Test
    fun `publisher 取值无法识别时回退到按安装通道推导`() {
        // 认不出的字样不抛异常，也不让插件消失：FILE 来源仍判第三方。
        assertEquals(Publisher.THIRD_PARTY, single(source = "FILE", publisher = "MOONSHOT").publisher)
        // 枚举名写成小写同样认不出（写盘的是大写枚举名，认不出就走兜底）。
        assertEquals(Publisher.OFFICIAL, single(source = "REMOTE", publisher = "third_party").publisher)
        // 空标签等于没写。
        assertEquals(Publisher.OFFICIAL, single(source = "REMOTE", publisher = "  ").publisher)
    }

    @Test
    fun `publisher 标签写了就以它为准，不再看安装通道`() {
        // 第三方源上架的插件同样是从商店下载（source=REMOTE），但出版方是第三方。
        val thirdPartyFromStore = single(source = "REMOTE", publisher = "THIRD_PARTY")
        assertEquals(Publisher.THIRD_PARTY, thirdPartyFromStore.publisher)
        assertEquals(TrustLevel.THIRD_PARTY, thirdPartyFromStore.trustLevel)

        assertEquals(Publisher.OFFICIAL, single(source = "FILE", publisher = "OFFICIAL").publisher)
    }

    private fun single(source: String, publisher: String?): PluginInfo {
        val publisherNode = if (publisher == null) "" else "<publisher>$publisher</publisher>"
        val xml = """
            <plugins>
              <plugin>
                <id>demo</id>
                <name>示例</name>
                <path>/data/files/plugins/demo/main.lua</path>
                <source>$source</source>
                $publisherNode
              </plugin>
            </plugins>
        """.trimIndent()
        return XmlManager.parsePluginsXmlContent(xml).single()
    }
}
