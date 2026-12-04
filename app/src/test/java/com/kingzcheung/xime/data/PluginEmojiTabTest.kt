package com.kingzcheung.xime.data

import com.kingzcheung.xime.plugin.core.api.PluginIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 页签组装：同标识合并、顺序、显示名、图标，以及空输入。 */
class PluginEmojiTabTest {

    private fun category(
        name: String,
        icon: String = "🎭",
        pluginIcon: PluginIcon? = null,
    ): EmojiCategory = EmojiCategory(
        name = name,
        icon = icon,
        pluginIcon = pluginIcon,
        emojis = emptyList(),
        isPlugin = true,
        pluginId = "pkg",
        group = "tab",
    )

    @Test
    fun `同标识合并成一个页签，分类按输入顺序`() {
        val first = category("甲")
        val second = category("乙")
        val third = category("丙")
        val tabs = assemblePluginEmojiTabs(
            listOf(
                PluginEmojiTabDraft("pets", null, first),
                PluginEmojiTabDraft("pets", null, second),
                PluginEmojiTabDraft("pets", null, third),
            )
        )
        assertEquals(1, tabs.size)
        assertEquals(listOf(first, second, third), tabs[0].categories)
    }

    @Test
    fun `页签顺序等于标识第一次出现的顺序`() {
        val a1 = category("a1")
        val b1 = category("b1")
        val a2 = category("a2")
        val tabs = assemblePluginEmojiTabs(
            listOf(
                PluginEmojiTabDraft("a", null, a1),
                PluginEmojiTabDraft("b", null, b1),
                PluginEmojiTabDraft("a", null, a2),
            )
        )
        assertEquals(listOf("a", "b"), tabs.map { it.id })
        assertEquals(listOf(a1, a2), tabs[0].categories)
        assertEquals(listOf(b1), tabs[1].categories)
    }

    @Test
    fun `显示名取组内第一个写了名字的，都没写就用标识`() {
        val named = assemblePluginEmojiTabs(
            listOf(
                PluginEmojiTabDraft("pets", null, category("甲")),
                PluginEmojiTabDraft("pets", "宠物", category("乙")),
                PluginEmojiTabDraft("pets", "别的名字", category("丙")),
            )
        )
        assertEquals("宠物", named[0].name)

        val unnamed = assemblePluginEmojiTabs(listOf(PluginEmojiTabDraft("misc", null, category("杂项"))))
        assertEquals("misc", unnamed[0].name)
    }

    @Test
    fun `图标取组内第一个分类的插件图标，没有就用分类图标`() {
        val image = PluginIcon(assetName = "/tmp/icon.png")
        val withIcon = assemblePluginEmojiTabs(
            listOf(
                PluginEmojiTabDraft("pets", null, category("甲", pluginIcon = image)),
                PluginEmojiTabDraft("pets", null, category("乙", pluginIcon = PluginIcon(text = "乙"))),
            )
        )
        assertEquals(image, withIcon[0].icon)

        val withoutIcon = assemblePluginEmojiTabs(
            listOf(PluginEmojiTabDraft("misc", null, category("杂项", icon = "🐾")))
        )
        assertEquals(PluginIcon(text = "🐾"), withoutIcon[0].icon)
    }

    @Test
    fun `空输入给空列表`() {
        assertTrue(assemblePluginEmojiTabs(emptyList()).isEmpty())
    }
}
