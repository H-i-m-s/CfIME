package com.kingzcheung.xime.platform

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * 厂商触感通道的探测结果与档位换算。纯 JVM：这里没有任何厂商私有类，探测必须落回 SYSTEM 且不抛异常，
 * 真机上各家的可用性由各自的 probe() 在初始化日志里报出来。
 *
 * 「某厂商 → 某通道」只在明确不依赖类加载的路径上断言（锤子不做探测，直接认自己的通道）；
 * 依赖反射的判定不测「可用」，只测它抽出来的纯函数部分（档位到效果编号、参数名）。
 */
class HapticProfileTest {

    private val system = HapticProfile(HapticChannel.SYSTEM, null)

    @Test fun `vendors whose private classes are missing stay on the system channel`() {
        // 这四家都要先反射查类（小米查 miui 触感类、魅族查 FlymeFeature、OPPO 查线性马达、华为查 VibratorEx），
        // JVM 上一个都不在，所以只能落回 SYSTEM——顺带保证探测在无关环境里不抛。
        listOf(DeviceVendor.XIAOMI, DeviceVendor.MEIZU, DeviceVendor.OPPO, DeviceVendor.HUAWEI).forEach { vendor ->
            assertEquals(vendor.name, system, VendorHaptics.profile(vendor))
        }
    }

    @Test fun `vendors that never take over report the system profile`() {
        listOf(DeviceVendor.SAMSUNG, DeviceVendor.VIVO, DeviceVendor.HONOR, DeviceVendor.OTHER).forEach { vendor ->
            assertEquals(vendor.name, system, VendorHaptics.profile(vendor))
        }
    }

    @Test fun `smartisan takes its own single step channel without probing`() {
        assertEquals(
            HapticProfile(HapticChannel.SMARTISAN, HapticTune.Stepped(1)),
            VendorHaptics.profile(DeviceVendor.SMARTISAN)
        )
    }

    @Test fun `oplus four steps map to the waveform effects iflytek uses`() {
        assertEquals(68, oplusEffectType(1))
        assertEquals(0, oplusEffectType(2))
        assertEquals(1, oplusEffectType(3))
        assertEquals(69, oplusEffectType(4))
    }

    @Test fun `flyme five steps map to the private haptic ids`() {
        assertEquals(22502, flymeHapticId(1))
        assertEquals(31022, flymeHapticId(2))
        assertEquals(31008, flymeHapticId(3))
        assertEquals(30900, flymeHapticId(4))
        assertEquals(31003, flymeHapticId(5))
    }

    @Test fun `huawei five steps map to the grade parameter names`() {
        (1..HUAWEI_LEVELS).forEach { level ->
            assertEquals("haptic.grade.strength$level", huaweiVibratorName(level))
        }
    }

    @Test fun `xiaomi amplitude 0 means engine default and 255 means full strength`() {
        assertNull(MiuiHaptics.intensityFor(0))
        assertEquals(1.0, MiuiHaptics.intensityFor(255)!!, 0.0001)
        assertEquals(0.502, MiuiHaptics.intensityFor(128)!!, 0.01)
    }

    @Test fun `probes fall back quietly when the vendor classes are missing`() {
        assertFalse(FlymeHaptics.probe())
        assertFalse(OplusHaptics.probe())
        assertFalse(HuaweiHaptics.probe())
    }

    @Test fun `every vendor gets a profile without throwing`() {
        DeviceVendor.entries.forEach { vendor -> VendorHaptics.profile(vendor) }
    }

    @Test fun `oplus needs the real service once a context is given`() {
        // 带 context 的重载在 JVM 上取不到 "linearmotor" 服务，必须落回 SYSTEM；
        // 「类在就报可用」正是这次要修的那个假承诺。
        assertEquals(system, VendorHaptics.profile(DeviceVendor.OPPO, mock<Context>()))
    }
}
