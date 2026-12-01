package com.kingzcheung.xime.platform

import android.content.Context
import android.view.View
import java.lang.reflect.Method

/** 一次性的探测结果：这台机器有没有 miui 触感类、该用哪个效果 id。 */
internal data class ProbeResult(val available: Boolean, val effectId: Int)

/** 小米私有触感类。讯飞输入法在小米机型上反射同一个类，用它为键盘调过的波形。 */
private const val MIUI_HAPTIC_CLASS = "miui.util.HapticFeedbackUtil"

/** 小米触感引擎版本；两个大版本的效果编号对不上，2.0 和 1.0 要取不同的 id。 */
private const val HAPTIC_VERSION_PROP = "sys.haptic.version"

/** 2.0 引擎的键盘点击是 7 号，1.0 引擎是 3 号（与讯飞在小米机型上的取值一致）。 */
private const val EFFECT_ID_V2 = 7
private const val EFFECT_ID_V1 = 3

/** 带强度的重载要把这次振动标成物理按键反馈，系统才按触感强度而不是媒体强度处理。 */
private const val USAGE_PHYSICAL_EMULATION = "USAGE_PHYSICAL_EMULATION"

private val INT_CLASS = Int::class.javaPrimitiveType!!
private val DOUBLE_CLASS = Double::class.javaPrimitiveType!!

/**
 * 读 sys.haptic.version。这个属性只在 SystemProperties 里有，反射读；任何一步失败都返回 null，
 * 效果 id 落到 1.0 的 3 号（宁可给老编号，不要给一个这台机器可能不认识的 id）。
 */
private fun readHapticVersion(): String? = runCatching {
    val clazz = Class.forName("android.os.SystemProperties")
    val get = clazz.getMethod("get", String::class.java, String::class.java)
    get.invoke(null, HAPTIC_VERSION_PROP, null) as? String
}.getOrNull()

/**
 * 小米 HyperOS 的按键触感直连。AOSP 公共通道（View.performHapticFeedback(KEYBOARD_TAP)）在小米上
 * 由系统自己映射，波形不如厂商给键盘调的那套；讯飞在小米机型上反射 miui.util.HapticFeedbackUtil
 * 直连触感服务，这里搬同一条路。
 *
 * 判定只在初始化时做一次，之后按键路径上只读 FeedbackManager 里那个 [HapticChannel] 字段：
 * 类加载和 SystemProperties 反射都不便宜，不能出现在每一下按键里。
 */
internal object MiuiHaptics {

    /** 进程内只探测一次。 */
    @Volatile
    private var cached: ProbeResult? = null

    /** 只有小米厂商且探测到 miui 触感类可用才走直连；其余机型一个字都不变（仍走 AOSP 公共通道）。 */
    fun channelFor(vendor: DeviceVendor, miuiAvailable: Boolean): HapticChannel =
        if (vendor == DeviceVendor.XIAOMI && miuiAvailable) HapticChannel.MIUI else HapticChannel.SYSTEM

    /** 效果 id：2.0 引擎用 7，其余（1.0、读不到版本）用 3。 */
    fun keyboardEffectId(hapticVersion: String?): Int =
        if (hapticVersion == "2.0") EFFECT_ID_V2 else EFFECT_ID_V1

    /**
     * 统一成 [HapticProfile]：小米的强度是连续的（0..255 换算成比例），所以是可滑的连续档；
     * 类不在或没有线性马达时就报 SYSTEM，调用方保持原有链路。
     */
    fun profile(vendor: DeviceVendor): HapticProfile =
        if (probe(vendor).available) HapticProfile(HapticChannel.MIUI, HapticTune.Continuous)
        else HapticProfile(HapticChannel.SYSTEM, null)

    /** 可用才建句柄。构造 [MiuiHapticHandle] 会反射查类，但只查一次（句柄由调用方缓存在按键路径外）。 */
    fun create(context: Context): VendorHapticHandle? =
        if (probe(AndroidPlatform.vendor).available) MiuiHapticHandle(context) else null

    /**
     * 设置页的振幅是 1..255 的绝对振幅，带强度的重载要的是比例；0 表示「引擎默认」，
     * 返回 null 让调用方走单参版本，与「跟随系统」模式下 amplitude 就是 0 的既有语义对得上。
     */
    fun intensityFor(amplitude: Int): Double? =
        if (amplitude <= 0) null else amplitude.coerceAtMost(255) / 255.0

    /**
     * 静态探测，不 new 实例：构造 HapticFeedbackUtil 可能去 bind 触感服务，放在键盘启动路径上会拖慢
     * 首次弹出。实例由 [MiuiHapticHandle] 在第一次真要发振动时才创建。
     *
     * 非小米设备直接返回，不碰 Class.forName，免得在无关机型上留下 hidden API 日志。
     * JVM 单测里没有 miui 类，同样落到不可用，不抛异常。
     */
    fun probe(vendor: DeviceVendor): ProbeResult {
        if (vendor != DeviceVendor.XIAOMI) return ProbeResult(available = false, effectId = EFFECT_ID_V1)
        cached?.let { return it }
        return synchronized(this) { cached ?: detect().also { cached = it } }
    }

    private fun detect(): ProbeResult {
        val effectId = keyboardEffectId(readHapticVersion())
        return runCatching {
            val clazz = Class.forName(MIUI_HAPTIC_CLASS)
            // 线性马达是首要门槛：转子马达机型上这套扩展触感没有对应波形。这是静态无参方法。
            val linearMotor = clazz.getMethod("isSupportLinearMotorVibrate").invoke(null) as? Boolean ?: false
            // 这里不验效果 id：isSupportExtHapticFeedback(int) 在 miui 实现里是实例方法（miuix 的
            // HapticFeedbackCompat 也是拿 HapticFeedbackUtil 实例调它），静态探测阶段没有实例，
            // 调不到；而在这个阶段建实例又会让键盘启动路径去 bind 触感服务。效果 id 认不认，
            // 由 performExtHapticFeedback 的返回值反映（见 MiuiHapticHandle.playKey），失败当次降级。
            // 讯飞在小米机型上也是直接发 3/7 号，不做预验。
            ProbeResult(available = linearMotor, effectId = effectId)
        }.getOrDefault(ProbeResult(available = false, effectId = effectId))
    }
}

/**
 * 真正下发振动的一次性实例。反射出来的 Method 和构造好的实例都缓存在这里，按键路径上不再做查找。
 *
 * 构造失败（HyperOS 改了类名或签名）时整体退化为不可用，[playKey] 一律返回 false，
 * 由调用方当次降级到原有链路，不抛异常出界。
 */
internal class MiuiHapticHandle(context: Context) : VendorHapticHandle {

    private class Parts(
        val instance: Any?,
        val play: Method?,
        val playWithIntensity: Method?,
        val releaseFn: Method?
    )

    private val parts: Parts = runCatching {
        val clazz = Class.forName(MIUI_HAPTIC_CLASS)
        val play = clazz.getMethod("performExtHapticFeedback", INT_CLASS)
        // 带强度的重载只有部分机型有，没有就退回单参版本（引擎默认强度）。
        val playWithIntensity = runCatching {
            clazz.getMethod("performExtHapticFeedback", INT_CLASS, DOUBLE_CLASS, String::class.java)
        }.getOrNull()
        val releaseFn = clazz.getMethod("release")
        // 第二个参数传 true：打开扩展触感，和小米自带输入法的用法一致。
        val instance = clazz.getConstructor(Context::class.java, Boolean::class.javaPrimitiveType)
            .newInstance(context, true)
        Parts(instance, play, playWithIntensity, releaseFn)
    }.getOrDefault(Parts(null, null, null, null))

    private val effectId: Int = MiuiHaptics.keyboardEffectId(readHapticVersion())

    /** 强度为 null 时走单参版本（引擎默认强度）；任何异常都返回 false，让调用方继续原有链路。 */
    fun playKey(intensity: Double?): Boolean {
        val target = parts.instance ?: return false
        return runCatching {
            val result = when {
                intensity != null && parts.playWithIntensity != null ->
                    parts.playWithIntensity.invoke(target, effectId, intensity, USAGE_PHYSICAL_EMULATION)
                parts.play != null -> parts.play.invoke(target, effectId)
                else -> return false
            }
            // 返回 Boolean 时以它为准（部分机型用返回值表示服务有没有接），拿不到返回值就当作已发出。
            result as? Boolean ?: true
        }.getOrDefault(false)
    }

    /** 统一接口：小米只有连续强度，level 不适用；intensity 与 [playKey] 同一套语义（0 表示引擎默认）。 */
    override fun play(view: View?, level: Int, intensity: Int): Boolean =
        playKey(MiuiHaptics.intensityFor(intensity))

    override fun release() {
        val target = parts.instance ?: return
        runCatching { parts.releaseFn?.invoke(target) }
    }
}
