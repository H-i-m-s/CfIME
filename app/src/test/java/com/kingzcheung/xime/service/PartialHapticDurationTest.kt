package com.kingzcheung.xime.service

import android.app.Application
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PartialHapticDurationTest {
    /**
     * 本地行为：设备有线性马达的 click 原语时，按下和长按都交给原语，时长相不参与；
     * 自定义时长只在没有原语可用、也没被厂商通道接走时才生效。
     * （上游同名用例名 `exposedPressAndLongPressDurationsReachTheMotor`，口径是自定义的 37/63 毫秒直达马达。）
     */
    @Test fun hardwareClickPrimitiveWinsOverTheCustomDurations() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vibrator = app.getSystemService(VibratorManager::class.java)!!.defaultVibrator
        val motor = shadowOf(vibrator)
        val click = VibrationEffect.Composition.PRIMITIVE_CLICK
        val tick = VibrationEffect.Composition.PRIMITIVE_TICK
        motor.setHasVibrator(true)
        motor.setSupportedPrimitives(listOf(click))
        assertTrue(vibrator.areAllPrimitivesSupported(click))
        assertFalse(vibrator.areAllPrimitivesSupported(click, tick))
        SettingsPreferences.setHapticMode(app, "enabled")
        SettingsPreferences.setVibrationPressDuration(app, 37)
        SettingsPreferences.setVibrationLongPressDuration(app, 63)
        val feedback = FeedbackManager(app)
        feedback.initialize()
        try {
            val view = View(app)
            feedback.hapticFeedback(view)
            assertEquals(click, motor.primitiveSegmentsInPrimitiveEffects.single().id)
            // 长按也是满强度一下，走同一个原语，不换成 63 毫秒的单震。
            // （上游口径：按下 37L、长按 63L 两个毫秒值直接到马达。）
            feedback.hapticFeedback(view, longPress = true)
            assertEquals(click, motor.primitiveSegmentsInPrimitiveEffects.last().id)
            assertEquals(-1L, motor.milliseconds)
        } finally {
            feedback.release()
        }
    }

    @Test fun hardwareClickKeepsItsOwnDurationWhenBothPrimitivesExist() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vibrator = app.getSystemService(VibratorManager::class.java)!!.defaultVibrator
        val motor = shadowOf(vibrator)
        val click = VibrationEffect.Composition.PRIMITIVE_CLICK
        motor.setHasVibrator(true)
        motor.setSupportedPrimitives(listOf(click, VibrationEffect.Composition.PRIMITIVE_TICK))
        SettingsPreferences.setHapticMode(app, "enabled")
        SettingsPreferences.setVibrationPressDuration(app, 37)
        val feedback = FeedbackManager(app)
        feedback.initialize()
        try {
            feedback.hapticFeedback(View(app))
            assertEquals(click, motor.primitiveSegmentsInPrimitiveEffects.single().id)
        } finally {
            feedback.release()
        }
    }
}
