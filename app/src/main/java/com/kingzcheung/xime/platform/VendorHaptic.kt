package com.kingzcheung.xime.platform

import android.content.Context
import android.view.View

/** 按键触感实际走哪条路。SYSTEM 表示不接管，仍走 AOSP 公共路径。 */
enum class HapticChannel { SYSTEM, MIUI, OPLUS, FLYME, HUAWEI, SMARTISAN }

/** 一次探测的结果：走哪条通道，本机怎么调。 */
data class HapticProfile(val channel: HapticChannel, val tune: HapticTune?)

/**
 * 真正下发振动的一次性句柄。level 与 intensity 按 profile 里的 tune 解释，不适用的一方传 0。
 *
 * 做成句柄而不是一组静态方法，是因为几家都把反射出来的 Method、构造好的实例缓存在这里：
 * 按键路径上不能反复 Class.forName 和 getMethod。
 */
internal interface VendorHapticHandle {

    /**
     * 发一次按键触感。view 可能为 null（魅族那条要走 View 的私有触感，其余不用）。
     * 返回 false 表示这条通道这次没发出去，调用方应降级。
     */
    fun play(view: View?, level: Int, intensity: Int): Boolean

    /**
     * 是否必须在主线程发。魅族那条走的是 View 的私有触感，只能在主线程调；
     * 其余几家都是跨进程直发（反射到厂商类，最终落 Vibrator），与线程无关。
     *
     * 跨进程发振动是同步的：主线程发出去后要等触感服务返回，系统忙的时候这一等能到几十毫秒，
     * 而它正好在按键链路最前端。对于不依赖 View 的通道，把它交给自备线程发，主线程就不必等。
     */
    val requiresMainThread: Boolean get() = false

    fun release()
}

/**
 * 各厂商私有触感通道的入口：探测一次定 profile，第一次真要发振动时再建句柄。
 *
 * 探测和建句柄分开，是为了让「能不能接管」在键盘初始化时就有答案（决定走哪条按键路径），
 * 而类加载、反射、bind 服务这些动作压到第一次按键。非对应厂商必须提前返回，
 * 不能执行 Class.forName，否则在无关机型上留下 hidden API 日志。
 */
internal object VendorHaptics {

    /** 不接管时的统一结果：没有可调项，调用方保持原有链路。 */
    private val systemProfile = HapticProfile(HapticChannel.SYSTEM, null)

    /**
     * 按厂商探测。只探测一次，结果缓存；非对应厂商直接返回 SYSTEM。
     * 任何异常都落回 SYSTEM，探测失败不能影响键盘能不能用。
     *
     * 不传 context 的版本留给纯 JVM 单测和拿不到 context 的地方：只能验类在不在。
     */
    fun profile(vendor: DeviceVendor): HapticProfile = profileOf(vendor, null)

    /**
     * 有 context 时走这一条：OPPO 那边会把 "linearmotor" 服务真取出来验明正身，
     * 类在而服务不在的 ROM 不再谎报可用（其余四家行为不变，它们不需要服务就能判定）。
     */
    fun profile(vendor: DeviceVendor, context: Context): HapticProfile = profileOf(vendor, context)

    private fun profileOf(vendor: DeviceVendor, context: Context?): HapticProfile = when (vendor) {
        DeviceVendor.MEIZU ->
            if (FlymeHaptics.probe()) HapticProfile(HapticChannel.FLYME, HapticTune.Stepped(FLYME_LEVELS))
            else systemProfile
        DeviceVendor.OPPO ->
            if (OplusHaptics.probe(context)) HapticProfile(HapticChannel.OPLUS, HapticTune.Stepped(OPLUS_LEVELS))
            else systemProfile
        // 小米保持原样：探测结果和效果 id 都还在 MiuiHaptics 里，这里只是把结论统一成 profile。
        DeviceVendor.XIAOMI -> MiuiHaptics.profile(vendor)
        DeviceVendor.HUAWEI ->
            if (HuaweiHaptics.probe()) HapticProfile(HapticChannel.HUAWEI, HapticTune.Stepped(HUAWEI_LEVELS))
            else systemProfile
        // 锤子没有能提前问一句的接口（见 SmartisanHaptics），直接认这条通道；发不出去由调用方当次降级。
        DeviceVendor.SMARTISAN ->
            HapticProfile(HapticChannel.SMARTISAN, HapticTune.Stepped(SMARTISAN_LEVELS))
        // 三星、vivo、荣耀和原生安卓不接管：继续走 AOSP 公共路径，行为一个字都不变。
        DeviceVendor.SAMSUNG, DeviceVendor.VIVO, DeviceVendor.HONOR, DeviceVendor.OTHER -> systemProfile
    }

    /**
     * 按探测结果建句柄。SYSTEM 或建不出来返回 null。
     * 构造要轻：这里只拿反射出来的类和方法、系统服务引用，不 bind 服务、不发振动。
     */
    fun create(profile: HapticProfile, context: Context): VendorHapticHandle? = when (profile.channel) {
        HapticChannel.SYSTEM -> null
        HapticChannel.MIUI -> MiuiHaptics.create(context)
        HapticChannel.OPLUS -> OplusHaptics.create(context)
        HapticChannel.FLYME -> FlymeHaptics.create()
        HapticChannel.HUAWEI -> HuaweiHaptics.create()
        HapticChannel.SMARTISAN -> SmartisanHaptics.create(context)
    }
}
