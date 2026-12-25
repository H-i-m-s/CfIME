package com.kingzcheung.xime.settings.core

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager

/**
 * 统一设置存储与解析入口。
 *
 * 值存在 [valuePrefs] 里（键来自 [SettingSpec] 与作用域），显式覆盖记录、首次安装版本号等元数据存在独立的
 * [metaPrefs] 里，不混进主设置值文件。所有读取方法都绝不调用 edit() 或写入存储。
 */
class SettingStore(
    context: Context,
    private val valuePrefs: SharedPreferences,
    private val metaPrefs: SharedPreferences,
    private val currentVersionCodeProvider: () -> Long = { readPackageVersionCode(context) },
) {
    private val appContext: Context = context.applicationContext ?: context
    private val lock = Any()

    /** 纯读取解析：当前作用域 → 回退作用域 → 旧键只读兜底 → 默认值规则。 */
    fun <T> resolve(spec: SettingSpec<T>, scope: SettingScope = spec.defaultScope): ResolvedSetting<T> =
        synchronized(lock) {
            val explicitKeys = explicitKeysSnapshot()
            val candidates = ArrayList<SettingScope>(1 + spec.fallbackScopes.size)
            candidates += scope
            for (fallback in spec.fallbackScopes) {
                if (fallback !in candidates) candidates += fallback
            }

            for (candidate in candidates) {
                val fullKey = spec.storageKey(candidate)
                if (!valuePrefs.contains(fullKey)) continue
                val stored = spec.codec.read(valuePrefs, fullKey) ?: continue
                val origin = if (fullKey in explicitKeys) SettingOrigin.EXPLICIT_USER else SettingOrigin.LEGACY_STORED
                return ResolvedSetting(spec.normalize(stored), origin, candidate)
            }

            val legacy = spec.legacyValue?.invoke(valuePrefs)
            if (legacy != null) {
                return ResolvedSetting(spec.normalize(legacy), SettingOrigin.LEGACY_STORED, scope)
            }

            val defaultContext = DefaultContext(
                context = appContext,
                scope = scope,
                firstInstallVersionCode = firstInstallVersionCodeInternal(),
                currentVersionCode = currentVersionCodeProvider(),
            )
            val defaultValue = spec.defaultRule.evaluateDefault(defaultContext)
            return ResolvedSetting(
                value = spec.normalize(defaultValue),
                origin = spec.defaultRule.origin,
                sourceScope = scope,
            )
        }

    /** 该项在该作用域当前是否有用户显式覆盖：值键存在且在显式集合中（纯读取）。 */
    fun isExplicit(spec: SettingSpec<*>, scope: SettingScope = spec.defaultScope): Boolean =
        synchronized(lock) {
            val fullKey = spec.storageKey(scope)
            valuePrefs.contains(fullKey) && fullKey in explicitKeysSnapshot()
        }

    /** 写入单个作用域的完整存储键并记入显式覆盖集合。 */
    fun <T> setByUser(spec: SettingSpec<T>, value: T, scope: SettingScope = spec.defaultScope) {
        synchronized(lock) {
            val normalized = spec.normalize(value)
            val fullKey = spec.storageKey(scope)
            valuePrefs.edit().also { spec.codec.write(it, fullKey, normalized) }.apply()

            val explicitKeys = explicitKeysSnapshot().toMutableSet()
            explicitKeys += fullKey
            metaPrefs.edit().putStringSet(KEY_EXPLICIT_USER_KEYS, HashSet(explicitKeys)).apply()
        }
    }

    /** 删除该作用域对应的单个存储键与显式记录，回到未设置状态（不会把默认值写回存储）。 */
    fun reset(spec: SettingSpec<*>, scope: SettingScope = spec.defaultScope) {
        synchronized(lock) {
            val fullKey = spec.storageKey(scope)
            if (valuePrefs.contains(fullKey)) {
                valuePrefs.edit().remove(fullKey).apply()
            }

            val explicitKeys = explicitKeysSnapshot().toMutableSet()
            if (explicitKeys.remove(fullKey)) {
                metaPrefs.edit().putStringSet(KEY_EXPLICIT_USER_KEYS, HashSet(explicitKeys)).apply()
            }
        }
    }

    /** 记录首次安装版本号；元数据里已有值时绝不覆盖。 */
    fun recordFirstInstallVersionIfAbsent(versionCode: Long) {
        synchronized(lock) {
            if (metaPrefs.contains(KEY_FIRST_INSTALL_VERSION_CODE)) return
            metaPrefs.edit().putLong(KEY_FIRST_INSTALL_VERSION_CODE, versionCode).apply()
        }
    }

    /** 只读查询首次安装版本号，未记录时返回 null 且不写入。 */
    fun firstInstallVersionCode(): Long? = synchronized(lock) { firstInstallVersionCodeInternal() }

    private fun firstInstallVersionCodeInternal(): Long? =
        if (metaPrefs.contains(KEY_FIRST_INSTALL_VERSION_CODE)) {
            metaPrefs.getLong(KEY_FIRST_INSTALL_VERSION_CODE, 0L)
        } else {
            null
        }

    private fun explicitKeysSnapshot(): Set<String> =
        HashSet(metaPrefs.getStringSet(KEY_EXPLICIT_USER_KEYS, emptySet()).orEmpty())

    companion object {
        /** 现有主设置值文件。 */
        const val VALUE_PREFS_NAME = "kime_settings"

        /** 核心元数据文件，独立于主设置值文件。 */
        const val META_PREFS_NAME = "cfime_settings_core_meta"

        private const val KEY_EXPLICIT_USER_KEYS = "explicit_user_keys"
        private const val KEY_FIRST_INSTALL_VERSION_CODE = "first_install_version_code"

        /** 从项目现有主设置文件与独立元数据文件创建存储。 */
        fun create(context: Context): SettingStore {
            val appContext = context.applicationContext ?: context
            return SettingStore(
                context = appContext,
                valuePrefs = appContext.getSharedPreferences(VALUE_PREFS_NAME, Context.MODE_PRIVATE),
                metaPrefs = appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE),
            )
        }
    }
}

private fun readPackageVersionCode(context: Context): Long =
    try {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    } catch (_: PackageManager.NameNotFoundException) {
        0L
    }
