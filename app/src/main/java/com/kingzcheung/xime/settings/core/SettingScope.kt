package com.kingzcheung.xime.settings.core

/**
 * 设置值的作用域：全局一份，或按某个维度 + 编号分开存（例如按布局、按语言、按屏幕方向）。
 *
 * 非全局作用域的完整存储键由 [storageKey] 生成，构造 [Named] 时校验维度与编号不含分隔符，
 * 保证不同的 (维度, 编号) 不会映射到同一个存储键。
 */
sealed interface SettingScope {
    data object Global : SettingScope

    data class Named(val dimension: String, val id: String) : SettingScope {
        init {
            requireSafePart(dimension, "维度")
            requireSafePart(id, "编号")
        }

        private companion object {
            fun requireSafePart(part: String, label: String) {
                require(part.isNotEmpty()) { "作用域$label 不能为空" }
                require(!part.contains(SettingScope.SEPARATOR)) {
                    "作用域$label 不能包含分隔符「${SettingScope.SEPARATOR}」：$part"
                }
                require(!part.contains(SettingScope.DIMENSION_ID_SEPARATOR)) {
                    "作用域$label 不能包含分隔符「${SettingScope.DIMENSION_ID_SEPARATOR}」：$part"
                }
            }
        }
    }

    companion object {
        const val SEPARATOR = "@"
        const val DIMENSION_ID_SEPARATOR = ":"

        /** 把 (设置键, 作用域) 映射成确定且无歧义的完整存储键。 */
        fun storageKey(settingKey: String, scope: SettingScope): String {
            require(settingKey.isNotBlank()) { "设置键不能为空" }
            require(!settingKey.contains(SEPARATOR)) {
                "设置键不能包含作用域分隔符「$SEPARATOR」：$settingKey"
            }
            return when (scope) {
                Global -> settingKey
                is Named -> "$settingKey$SEPARATOR${scope.dimension}$DIMENSION_ID_SEPARATOR${scope.id}"
            }
        }
    }
}
