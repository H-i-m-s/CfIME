package com.kingzcheung.xime.platform

import android.view.View
import java.lang.reflect.Method

/** 华为的振动扩展类，只有 EMUI / HarmonyOS 里有；无参构造，可以随时 new。 */
private const val VIBRATOR_EX_CLASS = "com.huawei.android.os.VibratorEx"

/** 触感分级参数：值是等级阈值，回 "unsupport" 的机型没有分级触感。 */
private const val GRADE_PARAM = "haptic.grade.value"

/** 分级触感的开关名前缀，后面接 1..5。 */
private const val GRADE_VIBRATOR_PREFIX = "haptic.grade.strength"

/** 档位数：华为按 haptic.grade.strength1..5 五档给强度。 */
internal const val HUAWEI_LEVELS = 5

/** 档位到 haptic.grade.strengthN 的参数名。名字是华为定死的串，按等级直接拼，不另建表。 */
internal fun huaweiVibratorName(level: Int): String = GRADE_VIBRATOR_PREFIX + level.coerceIn(1, HUAWEI_LEVELS)

/**
 * 华为的按键触感。EMUI / HarmonyOS 的触感强度不是振幅，而是 haptic.grade.strengthN 这几个开关，
 * 系统自己有一张强度表；讯飞在华为机型上就是先问支持、再按名字打开对应的那一项。
 *
 * 这里用反射调系统里真实存在的 VibratorEx，不自己造占位类：占位类在真机上等于什么都没有。
 */
internal object HuaweiHaptics {

    @Volatile
    private var cached: Boolean? = null

    /** 只建一次 VibratorEx 去问参数；它不 bind 任何服务（就是读系统属性），代价可以接受。 */
    fun probe(): Boolean {
        cached?.let { return it }
        return synchronized(this) { cached ?: detect().also { cached = it } }
    }

    private fun detect(): Boolean = runCatching {
        val clazz = Class.forName(VIBRATOR_EX_CLASS)
        val instance = clazz.getConstructor().newInstance()
        val grade = clazz.getMethod("getHwParameter", String::class.java).invoke(instance, GRADE_PARAM) as? String
        // 空串和 "unsupport" 都表示这台机器没有分级触感；有阈值串才说明能按档打开。
        // 先换成非空串再比较：带 ignoreCase 的 equals 只挂在非空 String 上，可空接收者匹配不到。
        val text = grade.orEmpty()
        text.isNotEmpty() && !text.equals("unsupport", ignoreCase = true)
    }.getOrDefault(false)

    fun create(): VendorHapticHandle? = if (probe()) HuaweiHapticHandle() else null
}

/** 一次性句柄：反射出来的实例和两个方法都缓存着，按键路径上只剩 invoke。 */
internal class HuaweiHapticHandle : VendorHapticHandle {

    private class Parts(val instance: Any, val isSupport: Method, val setVibrator: Method)

    private val parts: Parts? = runCatching {
        val clazz = Class.forName(VIBRATOR_EX_CLASS)
        Parts(
            instance = clazz.getConstructor().newInstance(),
            isSupport = clazz.getMethod("isSupportHwVibrator", String::class.java),
            setVibrator = clazz.getMethod("setHwVibrator", String::class.java)
        )
    }.getOrNull()

    override fun play(view: View?, level: Int, intensity: Int): Boolean {
        val current = parts ?: return false
        val name = huaweiVibratorName(level)
        return runCatching {
            // 不支持的档位调下去会抛 IllegalArgumentException，先问一句，别拿异常当判断。
            if (current.isSupport.invoke(current.instance, name) != true) return@runCatching false
            current.setVibrator.invoke(current.instance, name)
            true
        }.getOrDefault(false)
    }

    override fun release() {
        // VibratorEx 没有 release，句柄作废时靠 GC 回收。
    }
}
