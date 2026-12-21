package com.kingzcheung.xime.service

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import com.kingzcheung.xime.platform.HapticTune
import org.junit.Test
import org.mockito.kotlin.*

class FeedbackManagerTest {
    private fun manager(mode: HapticMode): FeedbackManager = FeedbackManager(mock<Context>()).also {
        FeedbackManager::class.java.getDeclaredField("hapticMode").apply { isAccessible = true }.set(it, mode)
    }

    @Test fun `key sounds that waited behind a stuck play are dropped`() {
        org.junit.Assert.assertFalse(FeedbackManager.soundIsStale(postedAt = 1_000L, now = 1_150L))
        org.junit.Assert.assertTrue(FeedbackManager.soundIsStale(postedAt = 1_000L, now = 2_003L))
    }

    @Test fun `key sound never plays on the calling thread`() {
        val src = java.io.File("src/main/java/com/kingzcheung/xime/service/FeedbackManager.kt").readText()
        val body = src.substringAfter("fun playKeySound(").substringBefore("\n    }\n")
        val posted = body.indexOf("soundHandler().post")
        org.junit.Assert.assertTrue(posted > 0)
        org.junit.Assert.assertTrue(body.indexOf("pool.play(") > posted)
        org.junit.Assert.assertTrue(body.indexOf("mutedForCapture(") > posted)
    }

    @Test fun `no sound thread is started while nothing can play`() {
        val m = manager(HapticMode.Enabled)
        m.playKeySound()
        val handler = FeedbackManager::class.java.getDeclaredField("soundHandler").apply { isAccessible = true }.get(m)
        org.junit.Assert.assertNull(handler)
    }

    @Test fun `cursor steps use text movement feedback and honor disabled mode`() {
        val view = mock<View>()
        manager(HapticMode.Enabled).hapticFeedback(view, type = KeyFeedbackType.CURSOR_STEP)
        verify(view).performHapticFeedback(eq(HapticFeedbackConstants.TEXT_HANDLE_MOVE), any())
        clearInvocations(view)
        manager(HapticMode.Disabled).hapticFeedback(view, type = KeyFeedbackType.CURSOR_STEP)
        verifyNoInteractions(view)
    }

    @Test fun `caret step vibration follows its own switch`() {
        val view = mock<View>()
        val m = manager(HapticMode.Enabled)
        m.cursorStepFeedback(view)
        verify(view).performHapticFeedback(eq(HapticFeedbackConstants.TEXT_HANDLE_MOVE), any())
        clearInvocations(view)
        FeedbackManager::class.java.getDeclaredField("cursorStepHaptic").apply { isAccessible = true }.set(m, false)
        m.cursorStepFeedback(view)
        verifyNoInteractions(view)
    }

    @Test fun `pen erasing plays its own sound with a light tick`() {
        org.junit.Assert.assertEquals("handwriting_erase", KeyFeedbackType.HANDWRITING_ERASE.sound)
        val view = mock<View>()
        manager(HapticMode.Enabled).hapticFeedback(view, type = KeyFeedbackType.HANDWRITING_ERASE)
        verify(view).performHapticFeedback(eq(HapticFeedbackConstants.TEXT_HANDLE_MOVE), any())
    }

    @Test fun `typing retains keyboard haptics independently of cursor ticks`() {
        val view = mock<View>()
        manager(HapticMode.Enabled).performKeyPressDownEffect("delete", view)
        verify(view).performHapticFeedback(eq(HapticFeedbackConstants.KEYBOARD_TAP), any())
    }
    @Test fun `physical keyboard typing keys share the soft keyboard sounds`() {
        fun sound(code: Int, repeat: Int = 0, ctrl: Boolean = false, alt: Boolean = false, meta: Boolean = false) =
            HardwareKeySound.soundFor(code, repeat, ctrl, alt, meta)
        org.junit.Assert.assertEquals("standard", sound(android.view.KeyEvent.KEYCODE_A))
        org.junit.Assert.assertEquals("standard", sound(android.view.KeyEvent.KEYCODE_7))
        org.junit.Assert.assertEquals("standard", sound(android.view.KeyEvent.KEYCODE_SLASH))
        org.junit.Assert.assertEquals("standard", sound(android.view.KeyEvent.KEYCODE_NUMPAD_5))
        org.junit.Assert.assertEquals("space", sound(android.view.KeyEvent.KEYCODE_SPACE))
        org.junit.Assert.assertEquals("enter", sound(android.view.KeyEvent.KEYCODE_NUMPAD_ENTER))
        org.junit.Assert.assertEquals("delete", sound(android.view.KeyEvent.KEYCODE_DEL))
    }

    @Test fun `physical modifiers shortcuts and auto repeat stay silent`() {
        listOf(android.view.KeyEvent.KEYCODE_SHIFT_LEFT, android.view.KeyEvent.KEYCODE_CTRL_RIGHT,
            android.view.KeyEvent.KEYCODE_ALT_LEFT, android.view.KeyEvent.KEYCODE_META_LEFT,
            android.view.KeyEvent.KEYCODE_CAPS_LOCK, android.view.KeyEvent.KEYCODE_BACK,
            android.view.KeyEvent.KEYCODE_VOLUME_UP).forEach {
            org.junit.Assert.assertNull("$it", HardwareKeySound.soundFor(it, 0, false, false, false))
        }
        org.junit.Assert.assertNull(HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_C, 0, true, false, false))
        org.junit.Assert.assertNull(HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_TAB, 0, false, true, false))
        org.junit.Assert.assertNull(HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_A, 3, false, false, false))
        org.junit.Assert.assertNull(HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_SPACE, 3, false, false, false))
        org.junit.Assert.assertNull(HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_ENTER, 3, false, false, false))
    }

    @Test fun `held physical delete sounds on every repeat like the soft delete key`() {
        org.junit.Assert.assertEquals("delete", HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_DEL, 3, false, false, false))
        org.junit.Assert.assertEquals("delete", HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_FORWARD_DEL, 1, false, false, false))
        org.junit.Assert.assertNull(HardwareKeySound.soundFor(android.view.KeyEvent.KEYCODE_DEL, 3, true, false, false))
    }

    @Test fun `both keyboards default to Rain75 and an explicit screen sound stays selected`() {
        org.junit.Assert.assertEquals("mahjong", FeedbackManager.resolveKeySoundStyle(null, hardware = true))
        org.junit.Assert.assertEquals("mahjong", FeedbackManager.resolveKeySoundStyle(null, hardware = false))
        org.junit.Assert.assertEquals("default", FeedbackManager.resolveKeySoundStyle("default", hardware = false))
        // 「经典音色」只给屏幕键盘选（docs/usage.md），实体键盘选它仍用 Rain75。
        org.junit.Assert.assertEquals("mahjong", FeedbackManager.resolveKeySoundStyle("default", hardware = true))
        org.junit.Assert.assertEquals("mahjong", FeedbackManager.resolveKeySoundStyle("mahjong", hardware = false))
        org.junit.Assert.assertEquals("custom", FeedbackManager.resolveKeySoundStyle("custom", hardware = false))
        org.junit.Assert.assertEquals("custom", FeedbackManager.resolveKeySoundStyle("custom", hardware = true))
    }

    @Test fun `removed crisp style falls back to default`() {
        org.junit.Assert.assertEquals("default", FeedbackManager.resolveKeySoundStyle("crisp", hardware = false))
        org.junit.Assert.assertEquals("mahjong", FeedbackManager.resolveKeySoundStyle("crisp", hardware = true))
    }

    @Test fun `key sounds stay system sounds unless screen-recording capture is switched on`() {
        org.junit.Assert.assertEquals(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, FeedbackManager.soundUsage(false))
        org.junit.Assert.assertEquals(android.media.AudioAttributes.USAGE_GAME, FeedbackManager.soundUsage(true))
    }

    @Test fun `capturable key sounds stay quiet in silent and vibrate mode`() {
        org.junit.Assert.assertTrue(FeedbackManager.mutedByRinger(true, android.media.AudioManager.RINGER_MODE_SILENT))
        org.junit.Assert.assertTrue(FeedbackManager.mutedByRinger(true, android.media.AudioManager.RINGER_MODE_VIBRATE))
        org.junit.Assert.assertFalse(FeedbackManager.mutedByRinger(true, android.media.AudioManager.RINGER_MODE_NORMAL))
        // 默认的系统提示音由系统自己静音，这里不重复拦截。
        org.junit.Assert.assertFalse(FeedbackManager.mutedByRinger(false, android.media.AudioManager.RINGER_MODE_SILENT))
    }

    @Test fun `capturable key sounds follow do not disturb like system sounds`() {
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        val none = android.app.NotificationManager.INTERRUPTION_FILTER_NONE
        val alarms = android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS
        org.junit.Assert.assertFalse(FeedbackManager.mutedByDnd(true, all, systemSoundsAllowed = false))
        org.junit.Assert.assertTrue(FeedbackManager.mutedByDnd(true, priority, systemSoundsAllowed = false))
        org.junit.Assert.assertFalse(FeedbackManager.mutedByDnd(true, priority, systemSoundsAllowed = true))
        org.junit.Assert.assertTrue(FeedbackManager.mutedByDnd(true, none, systemSoundsAllowed = true))
        org.junit.Assert.assertTrue(FeedbackManager.mutedByDnd(true, alarms, systemSoundsAllowed = true))
        // 不可录屏时是系统提示音，勿扰由系统处理。
        org.junit.Assert.assertFalse(FeedbackManager.mutedByDnd(false, none, systemSoundsAllowed = false))
    }

    @Test fun `plain motors get pulses long enough to be felt`() {
        org.junit.Assert.assertEquals(45L, FeedbackManager.plainMotorDurationMs(longPress = false, light = false))
        org.junit.Assert.assertEquals(30L, FeedbackManager.plainMotorDurationMs(longPress = false, light = true))
        org.junit.Assert.assertEquals(70L, FeedbackManager.plainMotorDurationMs(longPress = true, light = false))
    }

    @Test fun `linear motors without click effects get short pulses instead of a buzz`() {
        org.junit.Assert.assertEquals(15L, FeedbackManager.fallbackPulseMs(samsungTuned = false, hasAmplitudeControl = true, longPress = false, light = false))
        org.junit.Assert.assertEquals(10L, FeedbackManager.fallbackPulseMs(samsungTuned = false, hasAmplitudeControl = true, longPress = false, light = true))
        org.junit.Assert.assertEquals(30L, FeedbackManager.fallbackPulseMs(samsungTuned = false, hasAmplitudeControl = true, longPress = true, light = false))
        // 三星（Tab S8 转子马达）和不能调振幅的马达保持原来的长度。
        org.junit.Assert.assertEquals(45L, FeedbackManager.fallbackPulseMs(samsungTuned = true, hasAmplitudeControl = true, longPress = false, light = false))
        org.junit.Assert.assertEquals(45L, FeedbackManager.fallbackPulseMs(samsungTuned = false, hasAmplitudeControl = false, longPress = false, light = false))
    }

    @Test fun `only samsung keeps its own tuned haptics`() {
        org.junit.Assert.assertTrue(FeedbackManager.isSamsungTuned(com.kingzcheung.xime.platform.DeviceVendor.of("samsung")))
        org.junit.Assert.assertTrue(FeedbackManager.isSamsungTuned(com.kingzcheung.xime.platform.DeviceVendor.of("Samsung")))
        org.junit.Assert.assertFalse(FeedbackManager.isSamsungTuned(com.kingzcheung.xime.platform.DeviceVendor.of("Xiaomi")))
        org.junit.Assert.assertFalse(FeedbackManager.isSamsungTuned(com.kingzcheung.xime.platform.DeviceVendor.of("Google")))
        org.junit.Assert.assertFalse(FeedbackManager.isSamsungTuned(com.kingzcheung.xime.platform.DeviceVendor.of(null)))
    }

    @Test fun `following system rides the system strength while enabled keeps its own`() {
        // 跟随系统：标触摸反馈，让系统那根强度滑杆管这一下。
        org.junit.Assert.assertEquals(
            18, // VibrationAttributes.USAGE_TOUCH
            FeedbackManager.hapticUsageFor(HapticMode.FollowingSystem, samsungTuned = false, systemHapticEnabled = true)
        )
        // 启用：换成物理模拟用途（34）。同样是反馈类，不会被当成媒体振动静音（魅族 21 上的教训），
        // 但不吃触摸强度，设置里调的强度不会被系统再缩一次——两边叠加才是双重衰减。
        org.junit.Assert.assertEquals(
            34,
            FeedbackManager.hapticUsageFor(HapticMode.Enabled, samsungTuned = false, systemHapticEnabled = true)
        )
        // 三星按实测调过，照旧；系统触感关着时不标，保留「启用」强制震。
        org.junit.Assert.assertEquals(
            -1, FeedbackManager.hapticUsageFor(HapticMode.Enabled, samsungTuned = true, systemHapticEnabled = true)
        )
        org.junit.Assert.assertEquals(
            -1, FeedbackManager.hapticUsageFor(HapticMode.Enabled, samsungTuned = false, systemHapticEnabled = false)
        )
        org.junit.Assert.assertEquals(
            -1, FeedbackManager.hapticUsageFor(HapticMode.Disabled, samsungTuned = false, systemHapticEnabled = true)
        )
    }

    @Test fun `enabled mode is marked as touch feedback except on samsung, vivo or with system haptics off`() {
        // 11-16 魅族 21（Flyme 12.6）：「启用」不标用途时一下都不震。
        org.junit.Assert.assertTrue(FeedbackManager.enabledUsesTouchUsage(enabled = true, samsungTuned = false, systemHapticEnabled = true))
        // 三星按实测调过，vivo / iQOO（OriginOS）「启用」不标用途改走裸脉冲；系统触感关着时触摸反馈会被拦，「启用」照旧强制震。
        org.junit.Assert.assertFalse(FeedbackManager.enabledUsesTouchUsage(enabled = true, samsungTuned = true, systemHapticEnabled = true))
        org.junit.Assert.assertFalse(FeedbackManager.enabledUsesTouchUsage(enabled = true, samsungTuned = false, systemHapticEnabled = true,
            vendor = com.kingzcheung.xime.platform.DeviceVendor.VIVO))
        org.junit.Assert.assertTrue(FeedbackManager.enabledUsesTouchUsage(enabled = true, samsungTuned = false, systemHapticEnabled = true,
            vendor = com.kingzcheung.xime.platform.DeviceVendor.XIAOMI))
        org.junit.Assert.assertFalse(FeedbackManager.enabledUsesTouchUsage(enabled = true, samsungTuned = false, systemHapticEnabled = false))
        org.junit.Assert.assertFalse(FeedbackManager.enabledUsesTouchUsage(enabled = false, samsungTuned = false, systemHapticEnabled = true))
    }

    @Test fun `samsung, huawei, honor and vivo skip the system key haptic`() {
        org.junit.Assert.assertTrue(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("samsung")))
        org.junit.Assert.assertTrue(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("HUAWEI")))
        org.junit.Assert.assertTrue(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("huawei")))
        org.junit.Assert.assertFalse(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("Xiaomi")))
        org.junit.Assert.assertTrue(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("HONOR")))
        org.junit.Assert.assertTrue(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("vivo")))
        org.junit.Assert.assertTrue(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("iQOO")))
        org.junit.Assert.assertFalse(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of("Google")))
        org.junit.Assert.assertFalse(FeedbackManager.bypassesSystemKeyHaptic(com.kingzcheung.xime.platform.DeviceVendor.of(null)))
    }

    @Test fun `only vivo and iqoo bypass primitive compositions to use short one-shot pulses`() {
        org.junit.Assert.assertTrue(FeedbackManager.bypassesHapticPrimitives(com.kingzcheung.xime.platform.DeviceVendor.of("vivo")))
        org.junit.Assert.assertTrue(FeedbackManager.bypassesHapticPrimitives(com.kingzcheung.xime.platform.DeviceVendor.of("iQOO")))
        listOf("samsung", "Xiaomi", "OPPO", "HUAWEI", "HONOR", "Google", null).forEach { m ->
            org.junit.Assert.assertFalse("$m", FeedbackManager.bypassesHapticPrimitives(com.kingzcheung.xime.platform.DeviceVendor.of(m)))
        }
    }

    @Test fun `other vendors follow the system key haptic unless the user tuned it`() {
        fun prefers(samsung: Boolean = false, custom: Boolean = false, duration: Long = 0L, amplitude: Int = 0,
                    primitives: Boolean = false, systemOn: Boolean = true) =
            FeedbackManager.prefersSystemHaptic(samsung, custom, duration, amplitude, primitives, systemOn)
        // 跟随系统：小米这类机型交给系统按键触感，有没有原语都一样。
        org.junit.Assert.assertTrue(prefers())
        org.junit.Assert.assertTrue(prefers(primitives = true))
        // 三星保持原来的原语 / 45 ms 路径。
        org.junit.Assert.assertFalse(prefers(samsung = true))
        // 「启用」且调了时长或振幅：按用户的设置自己震。
        org.junit.Assert.assertFalse(prefers(custom = true, amplitude = 120))
        org.junit.Assert.assertFalse(prefers(custom = true, duration = 20L))
        // 「启用」未调参数：支持原语时仍用原语，不支持时用系统触感；系统触感关着时自己震。
        org.junit.Assert.assertFalse(prefers(custom = true, primitives = true))
        org.junit.Assert.assertTrue(prefers(custom = true))
        org.junit.Assert.assertFalse(prefers(custom = true, systemOn = false))
    }

    @Test fun `held delete vibrates on every repeat like a single tap`() {
        val view = mock<View>()
        val m = manager(HapticMode.Enabled)
        // 单点：两下相隔 150 ms，每下都震。
        m.performKeyPressDownEffect("delete", view, nowUptime = 1_000L)
        m.performKeyPressDownEffect("delete", view, nowUptime = 1_150L)
        verify(view, times(2)).performHapticFeedback(eq(HapticFeedbackConstants.KEYBOARD_TAP), any())
        clearInvocations(view)
        // 按住（12-06 起）：每 30 ms 连删一下，振动间隔就是标准档的 30 ms，删一下震一下，每下仍是按键的 KEYBOARD_TAP。
        (1..10).forEach { m.performKeyPressDownEffect("delete", view, nowUptime = 1_150L + it * 30L) }
        verify(view, times(10)).performHapticFeedback(eq(HapticFeedbackConstants.KEYBOARD_TAP), any())
        // 其他键不受影响。
        clearInvocations(view)
        m.performKeyPressDownEffect("a", view, nowUptime = 2_000L)
        m.performKeyPressDownEffect("a", view, nowUptime = 2_010L)
        verify(view, times(2)).performHapticFeedback(eq(HapticFeedbackConstants.KEYBOARD_TAP), any())
    }

    @Test fun `delete repeat timing`() {
        org.junit.Assert.assertFalse(FeedbackManager.isDeleteRepeat(500L, 0L))
        org.junit.Assert.assertTrue(FeedbackManager.isDeleteRepeat(530L, 500L))
        org.junit.Assert.assertFalse(FeedbackManager.isDeleteRepeat(600L, 500L))
        org.junit.Assert.assertFalse(FeedbackManager.deleteRepeatHapticDue(560L, 500L))
        org.junit.Assert.assertTrue(FeedbackManager.deleteRepeatHapticDue(600L, 500L))
    }

    @Test fun `delete repeat speed keeps the standard interval and vibrates on every repeat`() {
        val standard = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.DEFAULT
        org.junit.Assert.assertEquals(30L, standard.intervalMs)
        org.junit.Assert.assertEquals(FeedbackManager.DELETE_REPEAT_GAP_MS, standard.repeatGapMs)
        val speeds = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries
        speeds.zipWithNext().forEach { (slower, faster) ->
            org.junit.Assert.assertTrue(faster.intervalMs < slower.intervalMs)
            org.junit.Assert.assertTrue(faster.hapticGapMs < slower.hapticGapMs)
        }
        speeds.forEach { speed ->
            // 12-06 起删一下震一下：每一档的振动间隔都等于该档的连删间隔，没有隔两三下才震的档。
            org.junit.Assert.assertEquals(speed.name, speed.intervalMs, speed.hapticGapMs)
            org.junit.Assert.assertEquals(speed.name, speed.hapticGapMs, FeedbackManager.deleteRepeatHapticGapMs(speed, 0L))
            // 连删的下一下仍算连删，手指连点（>= 100 ms）不算。
            org.junit.Assert.assertTrue(FeedbackManager.isDeleteRepeat(1000L + speed.intervalMs + 15L, 1000L, speed.repeatGapMs))
            org.junit.Assert.assertFalse(FeedbackManager.isDeleteRepeat(1120L, 1000L, speed.repeatGapMs))
        }
        // 「长按振动时长」调长时把间隔拉成那一下的长度；调得比档位间隔还短（或没调）时就是档位本身的间隔。
        val fast = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.FAST
        val slow = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.SLOW
        org.junit.Assert.assertEquals(120L, FeedbackManager.deleteRepeatHapticGapMs(fast, 100L))
        org.junit.Assert.assertEquals(slow.hapticGapMs, FeedbackManager.deleteRepeatHapticGapMs(slow, 20L))
    }

    @Test fun `only repeated delete sounds cut off the previous one`() {
        org.junit.Assert.assertTrue(FeedbackManager.chokesPrevious("delete"))
        listOf("standard", "space", "enter", "voice_start").forEach {
            org.junit.Assert.assertFalse(it, FeedbackManager.chokesPrevious(it))
        }
    }

    @Test fun `feedback actions retain semantic types across keyboard layouts`() {
        mapOf(
            "a" to KeyFeedbackType.CHARACTER, "あ" to KeyFeedbackType.CHARACTER,
            "2" to KeyFeedbackType.NUMBER, "，" to KeyFeedbackType.SYMBOL,
            "space" to KeyFeedbackType.SPACE, "enter" to KeyFeedbackType.ENTER,
            "clear_all" to KeyFeedbackType.DELETE, "ime_switch" to KeyFeedbackType.MODE_SWITCH,
            "japanese_convert" to KeyFeedbackType.MODIFIER, "japanese_left" to KeyFeedbackType.NAVIGATION,
            "select_arrow_right" to KeyFeedbackType.NAVIGATION, "select_paragraph_start" to KeyFeedbackType.NAVIGATION,
            "copy" to KeyFeedbackType.EDITING, "toolbar" to KeyFeedbackType.TOOLBAR,
            "cursor_step" to KeyFeedbackType.CURSOR_STEP,
            "handwriting_erase" to KeyFeedbackType.HANDWRITING_ERASE,
        ).forEach { (action, expected) -> org.junit.Assert.assertEquals(action, expected, KeyFeedbackType.fromKey(action)) }
    }

    @Test fun `built-in sound styles are not overridden by custom per-key sounds`() {
        val ids = mapOf(
            "standard" to 1,
            "enter" to 2,
            "mahjong:standard" to 11,
            "mahjong:enter" to 12,
            "custom:standard" to 21,
            "custom:enter" to 22,
            "custom_key:a" to 31,
            "custom_key:enter" to 32,
        )
        // 切回 Rain75 线性轴或经典音色时，不被自定义单键钢琴音拦截（2A）。
        org.junit.Assert.assertEquals(11, FeedbackManager.selectSoundId(ids, "mahjong", "standard", "a"))
        org.junit.Assert.assertEquals(12, FeedbackManager.selectSoundId(ids, "mahjong", "enter", null))
        org.junit.Assert.assertEquals(1, FeedbackManager.selectSoundId(ids, "default", "standard", "a"))
        org.junit.Assert.assertEquals(2, FeedbackManager.selectSoundId(ids, "default", "enter", null))

        // 选中自定义音效时：优先单键，其次同名功能键单键（剪贴板上屏 keyId=null 命中 custom_key:enter），再回退旧槽位与默认音（3A）。
        org.junit.Assert.assertEquals(31, FeedbackManager.selectSoundId(ids, "custom", "standard", "a"))
        org.junit.Assert.assertEquals(32, FeedbackManager.selectSoundId(ids, "custom", "enter", null))
        val withoutPerKeyEnter = ids - "custom_key:enter"
        org.junit.Assert.assertEquals(22, FeedbackManager.selectSoundId(withoutPerKeyEnter, "custom", "enter", null))
        val standardOnly = withoutPerKeyEnter - "custom:enter"
        org.junit.Assert.assertEquals(21, FeedbackManager.selectSoundId(standardOnly, "custom", "enter", null))
        org.junit.Assert.assertEquals(21, FeedbackManager.selectSoundId(standardOnly, "custom", "standard", "toolbar"))
    }

    @Test fun `symbol keys hit their own sound then fall back to the symbol role`() {
        val ids = mapOf(
            "custom:standard" to 21,
            "custom_key:symbol" to 41,
            "custom_key:sym_ff1f" to 42,
            "custom_key:comma" to 43,
        )
        fun norm(raw: String) = com.kingzcheung.xime.settings.CustomKeySoundManager.normalizeSoundKeyId(raw)
        // 具体符号键（？）设了音效就用它。
        org.junit.Assert.assertEquals(42, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("？")))
        // 没单独设音效的符号键（！）回退到符号格/符号键的 symbol 角色音。
        org.junit.Assert.assertEquals(41, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("！")))
        // 具体标点（，）设了用自己那条，没设则回退 symbol 角色。
        org.junit.Assert.assertEquals(43, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("，")))
        org.junit.Assert.assertEquals(41, FeedbackManager.selectSoundId(ids - "custom_key:comma", "custom", "standard", norm("，")))
        // 符号格整体（_symbol_cell）与 !@# 符号键归到同一个键，按下符号键就命中。
        org.junit.Assert.assertEquals(41, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("_symbol_cell")))
        org.junit.Assert.assertEquals(41, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("!@#")))
        // 普通键不受符号回退影响。
        org.junit.Assert.assertEquals(21, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("a")))
        org.junit.Assert.assertEquals(21, FeedbackManager.selectSoundId(ids, "custom", "standard", norm("2")))
        // 内置音色不被单键音效拦截，符号键也一样。
        org.junit.Assert.assertEquals(1, FeedbackManager.selectSoundId(ids + ("standard" to 1), "default", "standard", norm("？")))
    }

    // 以下两条只测抽出来的纯函数：JVM 上不真发振动，也不 mock Vibrator 去数调用次数。

    @Test fun `vendor waveform owns the length so tuned milliseconds stop applying`() {
        fun duration(custom: Boolean, vendor: Boolean, longPress: Boolean, press: Long = 50L, long: Long = 80L) =
            FeedbackManager.effectiveDuration(custom, vendor, longPress, press, long)
        // 厂商通道接管：波形自己定长短，用户设的毫秒数必须归零——不归零就是线性马达持续通电那个「嗡」。
        org.junit.Assert.assertEquals(0L, duration(custom = true, vendor = true, longPress = false))
        org.junit.Assert.assertEquals(0L, duration(custom = true, vendor = true, longPress = true))
        // 没有厂商通道时保持原义：用户设多少就是多少，长按/连删取长按那一项。
        org.junit.Assert.assertEquals(50L, duration(custom = true, vendor = false, longPress = false))
        org.junit.Assert.assertEquals(80L, duration(custom = true, vendor = false, longPress = true))
        // 跟随系统时用户值时有时无（旧版本残留），一律不参与。
        org.junit.Assert.assertEquals(0L, duration(custom = false, vendor = false, longPress = false))
        org.junit.Assert.assertEquals(0L, duration(custom = false, vendor = false, longPress = true))
    }

    @Test fun `only plain presses go to the vendor channel`() {
        val stepped: HapticTune = HapticTune.Stepped(4)
        // 按下、长按、连删（light 为 false）都归厂商通道；连续和分档两种形态都算接管。
        org.junit.Assert.assertTrue(FeedbackManager.vendorTakesOver(stepped, keyUp = false, light = false))
        org.junit.Assert.assertTrue(FeedbackManager.vendorTakesOver(HapticTune.Continuous, keyUp = false, light = false))
        // 抬手、光标步进、手写擦除是更轻的触感，继续走原链路。
        org.junit.Assert.assertFalse(FeedbackManager.vendorTakesOver(stepped, keyUp = true, light = true))
        org.junit.Assert.assertFalse(FeedbackManager.vendorTakesOver(stepped, keyUp = true, light = false))
        org.junit.Assert.assertFalse(FeedbackManager.vendorTakesOver(stepped, keyUp = false, light = true))
        // 本机没有厂商通道。
        org.junit.Assert.assertFalse(FeedbackManager.vendorTakesOver(null, keyUp = false, light = false))
    }

    @Test fun `key up feedback honors its switch and bypasses silent system release shortcut`() {
        val view = mock<View>()
        val m = manager(HapticMode.Enabled)
        // 默认关闭抬起振动时绝不触发。
        m.hapticFeedback(view, keyUp = true)
        verifyNoInteractions(view)
        // 开启抬起振动后，非 JVM-vibrator 兜底路径仍可触发 KEYBOARD_RELEASE（实机 API 30+ 走原语/预设/短脉冲）。
        FeedbackManager::class.java.getDeclaredField("hapticOnKeyUp").apply { isAccessible = true }.set(m, true)
        m.hapticFeedback(view, keyUp = true)
        verify(view).performHapticFeedback(eq(HapticFeedbackConstants.KEYBOARD_RELEASE), any())
        // 源码门禁：keyUp 不走 prefersSystemHaptic 提前 return，避免 OEM 对 KEYBOARD_RELEASE 返回 true 却静音（#1151）。
        val src = java.io.File("src/main/java/com/kingzcheung/xime/service/FeedbackManager.kt").readText()
        org.junit.Assert.assertTrue(src.contains("if (!keyUp && prefersSystemHaptic("))
    }

    @Test fun `expanded pinyin rail does not double-vibrate on press and release`() {
        // #1151：SizedExpandedLeftRail 的 T9CandidateItem 按下已调 onKeyPressDown，onRailPinyinSelect 不能再调 onHapticFeedback。
        val kv = java.io.File("src/main/java/com/kingzcheung/xime/ui/keyboard/KeyboardView.kt").readText()
        val railBlock = kv.substringAfter("onRailPinyinSelect = {").substringBefore("onDelete = {")
        org.junit.Assert.assertFalse("onRailPinyinSelect/onCommitText 不应重复触发 onHapticFeedback", railBlock.contains("onHapticFeedback"))
    }
}
