package com.kingzcheung.xime.settings.core

import android.content.Context
import android.content.SharedPreferences

/** 默认值的来源。 */
enum class SettingOrigin {
    /** 用户亲手设置（在元数据显式集合中有记录）。 */
    EXPLICIT_USER,

    /** 值存储里已有该键或来自旧键回退，但不在显式集合里。 */
    LEGACY_STORED,

    /** 推荐规则算出。 */
    RECOMMENDATION,

    /** 固定工厂默认或普通规则算出。 */
    FACTORY_DEFAULT,
}

/** 求默认值时可用的上下文。 */
data class DefaultContext(
    val context: Context,
    val scope: SettingScope,
    val firstInstallVersionCode: Long?,
    val currentVersionCode: Long,
)

/** 默认值规则：固定值，或根据上下文求值的规则。 */
sealed interface DefaultRule<T> {
    val origin: SettingOrigin

    fun evaluateDefault(context: DefaultContext): T

    data class Fixed<T>(val value: T) : DefaultRule<T> {
        override val origin: SettingOrigin get() = SettingOrigin.FACTORY_DEFAULT

        override fun evaluateDefault(context: DefaultContext): T = value
    }

    data class Rule<T>(
        val evaluate: (DefaultContext) -> T,
        override val origin: SettingOrigin = SettingOrigin.RECOMMENDATION,
    ) : DefaultRule<T> {
        init {
            require(origin == SettingOrigin.RECOMMENDATION || origin == SettingOrigin.FACTORY_DEFAULT) {
                "默认规则来源只能是 RECOMMENDATION 或 FACTORY_DEFAULT：$origin"
            }
        }

        override fun evaluateDefault(context: DefaultContext): T = evaluate(context)
    }

    companion object {
        fun <T> fixed(value: T): DefaultRule<T> = Fixed(value)

        fun <T> rule(
            origin: SettingOrigin = SettingOrigin.RECOMMENDATION,
            evaluate: (DefaultContext) -> T,
        ): DefaultRule<T> = Rule(evaluate, origin)

        /**
         * 按首次安装版本号阈值区分新旧默认：首次安装版本 ≥ [cutoffVersionCode] 用 [freshValue]，
         * 否则用 [existingValue]；首次安装版本未知（null）时保守沿用 [existingValue]。
         */
        fun <T> byFirstInstallVersion(
            cutoffVersionCode: Long,
            freshValue: T,
            existingValue: T,
        ): DefaultRule<T> = Rule(
            evaluate = { context ->
                val firstInstall = context.firstInstallVersionCode
                if (firstInstall != null && firstInstall >= cutoffVersionCode) freshValue else existingValue
            },
            origin = SettingOrigin.FACTORY_DEFAULT,
        )
    }
}

/**
 * 一个设置项的描述：存储键、编解码器、默认值规则、作用域与兜底方式。
 *
 * 求值顺序：候选作用域存储键 → [legacyValue]（旧键只读回退）→ [recommendationValue]（设备推荐回退层，
 * 与用户显式值分开存）→ [defaultRule]（固定默认或普通规则）。
 */
class SettingSpec<T>(
    val key: String,
    val codec: SettingCodec<T>,
    val defaultRule: DefaultRule<T>,
    val defaultScope: SettingScope = SettingScope.Global,
    val fallbackScopes: List<SettingScope> = emptyList(),
    val legacyValue: ((SharedPreferences) -> T?)? = null,
    /** 设备推荐值：返回 null 表示没有推荐，继续走 [defaultRule]；纯读取，绝不写盘。 */
    val recommendationValue: ((SharedPreferences, DefaultContext) -> T?)? = null,
    val normalize: (T) -> T = { it },
) {
    init {
        require(key.isNotBlank()) { "设置键不能为空" }
        require(!key.contains(SettingScope.SEPARATOR)) {
            "设置键不能包含作用域分隔符「${SettingScope.SEPARATOR}」：$key"
        }
    }

    fun storageKey(scope: SettingScope): String = SettingScope.storageKey(key, scope)
}

/** [SettingStore.resolve] 的结果：生效值、来源类型与实际提供该值的作用域。 */
data class ResolvedSetting<T>(
    val value: T,
    val origin: SettingOrigin,
    val sourceScope: SettingScope,
)
