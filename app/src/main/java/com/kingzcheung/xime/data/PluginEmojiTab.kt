package com.kingzcheung.xime.data

import com.kingzcheung.xime.plugin.core.api.PluginIcon
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities

/**
 * 插件声明的一级页签（manifest.capabilities.emoji 的 `group` / `groupName`）：
 * 标识相同的插件分类都归到这里，插件之间可以互相挂靠。
 *
 * 只描述插件页签。内置的 Emoji、颜文字两页不在这里：内容和渲染路径都不是插件这一套，
 * 面板自己画，插件页签是另开的一页。
 */
data class PluginEmojiTab(
    /** 页签标识：跨插件挂载认的是它，与显示名无关；内置两页的标识不许占用（见 [reservedIds]）。 */
    val id: String,
    /** 显示名：组内第一个写了 `groupName` 的分类说了算，都没写就用 [id]。 */
    val name: String,
    /** 图标：组内第一个分类的插件图标；插件没给图标，就用分类图标兜底（插件分类是 🎭）。 */
    val icon: PluginIcon,
    /** 按声明顺序排好的分类：插件加载顺序在前，插件内分类顺序在后。 */
    val categories: List<EmojiCategory>,
) {
    companion object {
        /**
         * 内置两页的标识。插件声明成这两个值一律视作未声明：既不让插件冒充内置页签，
         * 也不让别的插件借这两个名字把内容塞进内置页。
         */
        val reservedIds: Set<String> = setOf(
            PluginCapabilities.EmojiCapabilities.PANEL_EMOJI,
            PluginCapabilities.EmojiCapabilities.PANEL_KAOMOJI,
        )
    }
}
