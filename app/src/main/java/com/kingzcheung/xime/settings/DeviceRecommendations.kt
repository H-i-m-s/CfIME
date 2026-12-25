package com.kingzcheung.xime.settings

import android.content.SharedPreferences

/**
 * 设备首启推荐默认值：与用户显式设置分开存。
 *
 * 推荐键统一是 `device_recommended_` + 用户设置键，直接存在主设置文件 kime_settings 里。
 * 前缀是 `device_`，因此 [BackupManager.stripDeviceState] 会自动把它们从备份里剔除，
 * 备份恢复到别的设备时不会把旧机器的推荐值当成用户选择带走；换机后按新机器重新推荐。
 * 读取顺序一律是「用户键 → 推荐键 → 代码回退」：用户改过写的是同名用户键，永久优先于推荐值。
 */
object DeviceRecommendations {
    const val PREFIX = "device_recommended_"

    /** 推荐键的完整键名。拼出来的键不会被设置源码扫描器认成字面量设置键。 */
    fun key(userKey: String): String = PREFIX + userKey

    /** 纯读取推荐默认值；推荐键不存在时返回 [fallback]，绝不写盘。 */
    fun booleanDefault(prefs: SharedPreferences, userKey: String, fallback: Boolean): Boolean =
        prefs.getBoolean(key(userKey), fallback)
}
