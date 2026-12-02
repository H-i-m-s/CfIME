package com.kingzcheung.xime.plugin.core.runtime.installer

import com.kingzcheung.xime.plugin.core.model.PluginSource
import com.kingzcheung.xime.plugin.core.model.Publisher
import com.kingzcheung.xime.plugin.core.util.PluginSignatureUtil
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 安装时出版方的取值。
 *
 * 为什么不直接跑 installPlugin：装一个插件要真实的 Application 与插件包，plugin-core 的单测没有
 * Android 运行时。安装路径构造插件信息时调用的就是这个函数，把「传 null 时按通道推导」钉在这里，
 * 等于钉住了现有调用点（全都不传这个参数）装完之后的身份。
 */
class InstallPublisherDefaultTest {

    @Test
    fun `不传 publisher 时安装结果的身份与按安装通道判定完全一致`() {
        for (source in PluginSource.entries) {
            val publisher = InstallerManager.resolvePublisher(source, null)
            assertEquals(
                "source=$source 的兜底推导必须复现引入 publisher 之前的信任判定",
                PluginSignatureUtil.classifyLuaPlugin(source),
                PluginSignatureUtil.classifyByPublisher(publisher)
            )
        }
    }

    @Test
    fun `显式传入 publisher 时不再看安装通道`() {
        assertEquals(
            Publisher.THIRD_PARTY,
            InstallerManager.resolvePublisher(PluginSource.REMOTE, Publisher.THIRD_PARTY)
        )
        assertEquals(
            Publisher.OFFICIAL,
            InstallerManager.resolvePublisher(PluginSource.FILE, Publisher.OFFICIAL)
        )
    }
}
