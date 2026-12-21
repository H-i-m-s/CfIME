package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.ui.keyboard.DEFAULT_BOTTOM_LIFT_SIDE_PADDING
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.CustomImageTheme
import com.kingzcheung.xime.ui.theme.ThemeImagePlacement
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SkinPackageAppearanceTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clean() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
    }

    @After
    fun cleanBackgroundFiles() {
        File(SchemaManager.getRimeDir(app), "themes").listFiles()
            ?.filter { it.name.startsWith("custom-keyboard-bg-") }
            ?.forEach { it.delete() }
    }

    @Test
    fun bottomLiftSidePaddingAndCompactRowTravelThroughAppearanceJson() {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putInt(KeyboardInputPreferences.BOTTOM_LIFT_SIDE_PADDING_KEY, 33)
            .putBoolean(KeyboardInputPreferences.BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY, true)
            .commit()

        val captured = SkinPackageAppearance.captureCurrent(app)
        assertEquals(33, captured.bottomLiftSidePadding)
        assertEquals(true, captured.bottomLiftCompactBottomRow)
        assertTrue(captured.hasBottomLiftSettings)

        val decoded = SkinPackageAppearance.fromJson(JSONObject(captured.toJson().toString()))!!
        assertEquals(33, decoded.bottomLiftSidePadding)
        assertEquals(true, decoded.bottomLiftCompactBottomRow)
    }

    @Test
    fun oldPackageWithoutNewFieldsKeepsLocalBottomLiftValues() {
        val local = KeyboardInputPreferences.read(app).layout.copy(
            bottomLiftActions = false,
            bottomLiftSidePadding = 27,
            bottomLiftCompactBottomRow = true,
        )
        val old = SkinPackageAppearance.fromJson(JSONObject("""{"bottomLiftActions":true}"""))!!
        assertNull(old.bottomLiftSidePadding)
        assertNull(old.bottomLiftCompactBottomRow)
        assertTrue(old.hasBottomLiftSettings)

        val merged = old.applyToLayout(local)
        assertEquals(true, merged.bottomLiftActions)
        assertEquals(27, merged.bottomLiftSidePadding)
        assertTrue(merged.bottomLiftCompactBottomRow)
    }

    @Test
    fun newFieldsAloneCountAsBottomLiftSettingsAndNormalizeSidePadding() {
        val local = KeyboardInputPreferences.read(app).layout.copy(
            bottomLiftActions = false,
            bottomLiftSidePadding = 27,
            bottomLiftCompactBottomRow = true,
        )
        val onlyNew = SkinPackageAppearance(bottomLiftSidePadding = 40, bottomLiftCompactBottomRow = false)
        assertTrue(onlyNew.hasBottomLiftSettings)
        val merged = onlyNew.applyToLayout(local)
        assertEquals(40, merged.bottomLiftSidePadding)
        assertFalse(merged.bottomLiftCompactBottomRow)
        assertFalse(merged.bottomLiftActions)

        val outOfRange = SkinPackageAppearance(bottomLiftSidePadding = 999).applyToLayout(local)
        assertEquals(DEFAULT_BOTTOM_LIFT_SIDE_PADDING, outOfRange.bottomLiftSidePadding)
    }

    @Test
    fun emojiDisplaySizeTravelsThroughAppearanceJsonAndOldPackageKeepsLocal() {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putFloat(KeyboardInputPreferences.EMOJI_SIZE_SCALE_KEY, 1.45f)
            .commit()

        val captured = SkinPackageAppearance.captureCurrent(app)
        assertEquals(1.45f, captured.emojiSizeScale!!, 0f)

        val decoded = SkinPackageAppearance.fromJson(JSONObject(captured.toJson().toString()))!!
        assertEquals(1.45f, decoded.emojiSizeScale!!, 0f)

        val old = SkinPackageAppearance.fromJson(JSONObject("""{"bottomLiftActions":true}"""))!!
        assertNull(old.emojiSizeScale)
        assertEquals(1.45f, KeyboardInputPreferences.read(app).emojiSizeScale, 0f)
    }

    @Test
    fun darkBackgroundFieldsTravelThroughAppearanceJsonAndOldPackageKeepsThemNull() {
        val themes = File(SchemaManager.getRimeDir(app), "themes").apply { mkdirs() }
        val main = File(themes, "custom-keyboard-bg-101.jpg").apply { writeBytes(byteArrayOf(1)) }
        val dark = File(themes, "custom-keyboard-bg-dark-101.jpg").apply { writeBytes(byteArrayOf(2)) }
        CustomImageTheme.commit(app, "themes/${main.name}", "mint_green", ThemeImagePlacement.DEFAULT)
        CustomImageTheme.commitDark(app, "themes/${dark.name}")
        SettingsPreferences.setKeyboardTheme(app, CustomImageTheme.ID)

        val captured = SkinPackageAppearance.captureCurrent(app)
        assertEquals(main.name, captured.customBgLightFile)
        assertEquals(dark.name, captured.customBgDarkFile)
        assertEquals(true, captured.customBgDarkSeparate)

        val decoded = SkinPackageAppearance.fromJson(JSONObject(captured.toJson().toString()))!!
        assertEquals(main.name, decoded.customBgLightFile)
        assertEquals(dark.name, decoded.customBgDarkFile)
        assertEquals(true, decoded.customBgDarkSeparate)

        CustomImageTheme.setDarkSeparateEnabled(app, false)
        val off = SkinPackageAppearance.captureCurrent(app)
        assertNull(off.customBgDarkFile)
        assertNull(off.customBgDarkSeparate)

        val old = SkinPackageAppearance.fromJson(JSONObject("""{"customBgLightFile":"custom-keyboard-bg-1.jpg"}"""))!!
        assertNull(old.customBgDarkFile)
        assertNull(old.customBgDarkSeparate)
    }
}
