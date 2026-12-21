package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import android.graphics.Typeface
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.keyboard.KeyboardDimensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BubbleSkinGeometryTest {
    private fun bubble(textScale: Float = 1f, keyCornerRadiusDp: Float? = null): BubbleDrawData =
        if (keyCornerRadiusDp == null) {
            measureSwipeBubble(
                SwipeState(isPressed = true, pressedText = "q"),
                Rect(100f, 400f, 200f, 500f),
                Color.White,
                Color.Black,
                Color.Blue,
                100f,
                1200f,
                Density(1f),
                56f,
                keyLabelTypeface = Typeface.DEFAULT,
                textScale = textScale,
            )!!
        } else {
            measureSwipeBubble(
                SwipeState(isPressed = true, pressedText = "q"),
                Rect(100f, 400f, 200f, 500f),
                Color.White,
                Color.Black,
                Color.Blue,
                100f,
                1200f,
                Density(1f),
                56f,
                keyLabelTypeface = Typeface.DEFAULT,
                textScale = textScale,
                keyCornerRadiusDp = keyCornerRadiusDp,
            )!!
        }

    @Test
    fun keyTextScaleAndCornerRadiusIncreaseBubbleTextAndCorner() {
        val base = bubble()
        val scaled = bubble(textScale = 1.5f, keyCornerRadiusDp = 12f)
        assertTrue(scaled.textSizePx > base.textSizePx)
        assertTrue(scaled.cornerRadiusPx > base.cornerRadiusPx)
    }

    @Test
    fun defaultBubbleCornerEqualsOriginalBubbleCornerRadius() {
        val default = bubble()
        val expected = with(Density(1f)) { KeyboardDimensions.BubbleCornerRadius.toPx() } *
            adaptiveBubbleScale(adaptiveKeyContentScale(100f, 56f))
        assertEquals(expected, default.cornerRadiusPx, 0.001f)
    }

    @Test
    fun defaultsMatchExplicitDefaultArguments() {
        val base = bubble()
        val explicit = bubble(textScale = 1f, keyCornerRadiusDp = KeyboardDimensions.BubbleCornerRadius.value)
        assertEquals(base.textSizePx, explicit.textSizePx, 0.001f)
        assertEquals(base.cornerRadiusPx, explicit.cornerRadiusPx, 0.001f)
    }
}
