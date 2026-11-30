package com.kingzcheung.xime.stats

/**
 * 语音上屏的来源：本地识别、云端识别，或某个语音插件。
 * [id] 只用来存盘和分组；[label] 只用来显示和存盘，不参与 id。纯 Kotlin，电脑上能直接测。
 */
data class VoiceStatsRoute(val id: String, val label: String) {
    companion object {
        val UNKNOWN = VoiceStatsRoute("unknown", "其他")
        val LOCAL = VoiceStatsRoute("local", "本地")
        val CLOUD = VoiceStatsRoute("cloud", "云端")

        /**
         * 插件来源。[pluginId] 是插件自己的 ID，只留 ASCII 字母数字和 `_ . -`，其他字符换成 `_`；
         * [pluginName] 是插件显示名，去掉换行和 `;`，最多 40 个字符，空的时候依次退回插件 ID、「插件」。
         */
        fun plugin(pluginId: String, pluginName: String): VoiceStatsRoute {
            val id = pluginId.map { if (it.isAsciiNameChar()) it else '_' }.joinToString("").ifEmpty { "unnamed" }
            val name = pluginName.map { if (it == '\n' || it == '\r' || it == ';') ' ' else it }
                .joinToString("").trim().take(40)
                .ifEmpty { pluginId.trim().take(40) }
                .ifEmpty { "插件" }
            return VoiceStatsRoute("plugin:$id", name)
        }

        private fun Char.isAsciiNameChar(): Boolean =
            (this in 'a'..'z') || (this in 'A'..'Z') || (this in '0'..'9') || this == '_' || this == '.' || this == '-'
    }
}
