package com.kingzcheung.xime.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 小米触感直连的判定逻辑。纯 JVM：这里没有 miui 类，探测必须落到不可用且不抛异常，
 * 真机上的可用性由 [MiuiHaptics.probe] 在初始化日志里报出来。
 */
class MiuiHapticsTest {

    @Test fun `xiaomi with the miui class on board uses the direct channel`() {
        assertEquals(HapticChannel.MIUI, MiuiHaptics.channelFor(DeviceVendor.XIAOMI, miuiAvailable = true))
    }

    @Test fun `xiaomi without the miui class keeps the system channel`() {
        assertEquals(HapticChannel.SYSTEM, MiuiHaptics.channelFor(DeviceVendor.XIAOMI, miuiAvailable = false))
    }

    @Test fun `other vendors never get the miui channel`() {
        listOf(DeviceVendor.SAMSUNG, DeviceVendor.HUAWEI, DeviceVendor.OPPO, DeviceVendor.OTHER).forEach { vendor ->
            assertEquals(vendor.name, HapticChannel.SYSTEM, MiuiHaptics.channelFor(vendor, miuiAvailable = true))
        }
    }

    @Test fun `haptic engine 2 uses effect 7 and everything else falls back to 3`() {
        assertEquals(7, MiuiHaptics.keyboardEffectId("2.0"))
        assertEquals(3, MiuiHaptics.keyboardEffectId("1.0"))
        assertEquals(3, MiuiHaptics.keyboardEffectId(null))
    }

    @Test fun `amplitude 0 means engine default and 255 means full strength`() {
        assertNull(MiuiHaptics.intensityFor(0))
        assertEquals(1.0, MiuiHaptics.intensityFor(255)!!, 0.0001)
        assertEquals(0.502, MiuiHaptics.intensityFor(128)!!, 0.01)
    }

    @Test fun `probing a non xiaomi device reports unavailable`() {
        assertFalse(MiuiHaptics.probe(DeviceVendor.OTHER).available)
    }

    @Test fun `probing xiaomi without miui classes on the jvm reports unavailable`() {
        assertFalse(MiuiHaptics.probe(DeviceVendor.XIAOMI).available)
    }
}
