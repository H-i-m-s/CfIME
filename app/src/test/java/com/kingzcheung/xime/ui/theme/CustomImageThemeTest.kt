package com.kingzcheung.xime.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** 「我的图片」：只在图片还在时出现，配色和遮罩沿用选图时的主题。 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class CustomImageThemeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val themes = KeyboardThemes.themes.filter { it.id != CustomImageTheme.ID }

    private fun choose(base: String): File {
        val file = File(SchemaManager.getRimeDir(context), "themes/custom-keyboard-bg-1.jpg")
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1))
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString("custom_theme_image_src", "themes/custom-keyboard-bg-1.jpg")
            .putString("custom_theme_image_base", base).commit()
        return file
    }

    private fun darkFile(name: String = "custom-keyboard-bg-dark-1.jpg"): File {
        val file = File(SchemaManager.getRimeDir(context), "themes/$name")
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(2))
        return file
    }

    @After fun clear() {
        SettingsPreferences.getPrefsPublic(context).edit()
            .remove("custom_theme_image_src").remove("custom_theme_image_base")
            .remove("custom_theme_image_src_dark").remove("custom_theme_image_dark_separate")
            .remove("custom_theme_image_placement")
            .remove("custom_theme_image_veil_light").remove("custom_theme_image_veil_dark")
            .remove(com.kingzcheung.xime.settings.BackgroundMotionPreferences.KEY_SLIDES).commit()
        File(SchemaManager.getRimeDir(context), "themes").listFiles()
            ?.filter { it.name.startsWith("custom-keyboard-bg-") }?.forEach { it.delete() }
    }

    @Test fun absentUntilAnImageIsChosen() {
        assertNull(CustomImageTheme.build(context, themes))
        choose("mint_green").delete()
        assertNull(CustomImageTheme.build(context, themes))
    }

    @Test fun keepsTheBaseColoursAndTintsTheImageWithItsBackground() {
        choose("mint_green")
        val base = themes.first { it.id == "mint_green" }
        val custom = CustomImageTheme.build(context, themes)!!
        assertEquals(CustomImageTheme.ID, custom.id)
        assertEquals(base.keyBgLight, custom.keyBgLight)
        assertEquals(base.candidateTextColorDark, custom.candidateTextColorDark)
        val bg = custom.keyboardBackground!!
        assertEquals("image", bg.type)
        assertEquals("themes/custom-keyboard-bg-1.jpg", bg.src)
        assertEquals((base.keyboardBgLight.toArgb() and 0xFFFFFF).toLong(), bg.overlayColor)
        assertEquals((base.keyboardBgDark.toArgb() and 0xFFFFFF).toLong(), bg.overlayColorDark)
        assertEquals(ThemeIconColors.forTheme("mint_green"), ThemeIconColors.forTheme(CustomImageTheme.ID))
    }

    @Test fun glassHasNoSolidBackgroundSoSoftBlueIsUsed() {
        choose(TransparentGlassTheme.ID)
        assertEquals(themes.first { it.id == SoftBlueTheme.ID }.keyBgLight, CustomImageTheme.build(context, themes)!!.keyBgLight)
    }

    @Test fun oldSettingsWithoutPlacementStillCoverCentred() {
        choose("mint_green")
        val bg = CustomImageTheme.build(context, themes)!!.keyboardBackground!!
        assertEquals("cover", bg.fit)
        assertEquals(1f, bg.zoom)
        assertEquals(0.5f, bg.alignX)
        assertEquals(0.5f, bg.alignY)
    }

    @Test fun commitKeepsTheAdjustedPlacementAndRemovesOtherImages() {
        val old = choose("mint_green")
        val fresh = File(old.parentFile, "custom-keyboard-bg-2.jpg").apply { writeBytes(byteArrayOf(2)) }
        CustomImageTheme.commit(context, "themes/custom-keyboard-bg-2.jpg", "mint_green",
            ThemeImagePlacement("fit_height", 1f, 0f, 0.5f))
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        val bg = CustomImageTheme.build(context, themes)!!.keyboardBackground!!
        assertEquals("themes/custom-keyboard-bg-2.jpg", bg.src)
        assertEquals("fit_height", bg.fit)
        assertEquals(0f, bg.alignX)
    }

    @Test fun cancellingANewPickDeletesOnlyThatFile() {
        val inUse = choose("mint_green")
        val picked = File(inUse.parentFile, "custom-keyboard-bg-3.jpg").apply { writeBytes(byteArrayOf(3)) }
        CustomImageTheme.discard(context, "themes/custom-keyboard-bg-3.jpg")
        assertFalse(picked.exists())
        // 调整已在用的图片后取消，不能把它删掉。
        CustomImageTheme.discard(context, "themes/custom-keyboard-bg-1.jpg")
        assertTrue(inUse.exists())
    }

    /** 删掉第一张而后面还有图：下一张顶上来，铺满居中；配色和其余的顺序不变，文件改成主图的名字。 */
    @Test fun removingTheFirstImagePromotesTheNextOne() {
        val old = choose("mint_green")
        CustomImageTheme.commit(context, "themes/custom-keyboard-bg-1.jpg", "mint_green",
            ThemeImagePlacement("fit_height", 1.4f, 0.2f, 0.5f))
        val dir = old.parentFile!!
        val slides = listOf("a", "b").map { name ->
            File(dir, "custom-keyboard-bg-slide-$name.jpg").apply { writeBytes(byteArrayOf(2)) }
            "themes/custom-keyboard-bg-slide-$name.jpg"
        }
        com.kingzcheung.xime.settings.BackgroundMotionPreferences.setSlides(context, slides)

        assertTrue(CustomImageTheme.promoteNextSlide(context))
        val main = CustomImageTheme.imageSource(context)!!
        assertTrue(main, main.startsWith("themes/custom-keyboard-bg-") && !main.contains("slide-"))
        assertFalse("旧主图删掉", old.exists())
        assertFalse("顶上来的那张不再留着轮播文件名", File(dir, "custom-keyboard-bg-slide-a.jpg").exists())
        assertEquals(listOf("themes/custom-keyboard-bg-slide-b.jpg"),
            com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(context).slides)
        assertEquals(ThemeImagePlacement.DEFAULT, CustomImageTheme.placement(context))
        assertEquals(themes.first { it.id == "mint_green" }.keyBgLight, CustomImageTheme.build(context, themes)!!.keyBgLight)

        assertTrue(CustomImageTheme.promoteNextSlide(context))
        assertEquals(emptyList<String>(), com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(context).slides)
        assertFalse("只剩一张时不动，由确认后的删除处理", CustomImageTheme.promoteNextSlide(context))
        assertTrue(CustomImageTheme.hasImage(context))
        assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("custom-keyboard-bg-") })
    }

    @Test fun deleteRemovesTheThemeAndReturnsTheBase() {
        val file = choose("mint_green")
        assertEquals("mint_green", CustomImageTheme.delete(context))
        assertFalse(file.exists())
        assertFalse(CustomImageTheme.hasImage(context))
        assertNull(CustomImageTheme.build(context, themes))
    }

    /** 遮罩没调过时与原来一样 72%；浅色、深色各自存，超出 0~90% 的值收回范围里。 */
    @Test fun veilDefaultsToTheOldStrengthAndIsStoredPerAppearance() {
        choose("mint_green")
        val untouched = CustomImageTheme.build(context, themes)!!.keyboardBackground!!
        assertEquals(0.72f, untouched.overlayAlpha!!, 1e-6f)
        assertEquals(0.72f, untouched.overlayAlphaDark!!, 1e-6f)

        CustomImageTheme.setVeil(context, dark = false, value = 0.3f)
        CustomImageTheme.setVeil(context, dark = true, value = 0.55f)
        val tuned = CustomImageTheme.build(context, themes)!!.keyboardBackground!!
        assertEquals(0.3f, tuned.overlayAlpha!!, 1e-6f)
        assertEquals(0.55f, tuned.overlayAlphaDark!!, 1e-6f)

        CustomImageTheme.setVeil(context, dark = false, value = -1f)
        CustomImageTheme.setVeil(context, dark = true, value = 2f)
        assertEquals(0f, CustomImageTheme.veil(context, dark = false), 1e-6f)
        assertEquals(CustomImageTheme.MAX_VEIL, CustomImageTheme.veil(context, dark = true), 1e-6f)
    }

    /** 调整页预览用传进来的遮罩，和存好后的键盘一样。 */
    @Test fun previewUsesTheGivenVeil() {
        val bg = CustomImageTheme.preview(themes, "mint_green", "themes/custom-keyboard-bg-1.jpg",
            ThemeImagePlacement.DEFAULT, veilLight = 0.2f, veilDark = 0.4f)!!.keyboardBackground!!
        assertEquals(0.2f, bg.overlayAlpha!!, 1e-6f)
        assertEquals(0.4f, bg.overlayAlphaDark!!, 1e-6f)
    }

    /** 第一次选图时主题表里还没有「我的图片」：调整页预览按沿用的主题取键色，不能落到全局的半透明白键。 */
    @Test fun previewTakesKeyColoursFromTheBaseBeforeTheImageIsSaved() {
        val id = CustomImageTheme.previewColorThemeId(themes, PureBlackTheme.ID)
        assertEquals(PureBlackTheme.ID, id)
        val base = themes.first { it.id == PureBlackTheme.ID }
        assertEquals(base.keyBgDark, KeyboardThemes.getKeyBgColorOverride(id, true))
        assertEquals(base.keyTextColorDark, KeyboardThemes.getKeyTextColorOverride(id, true))
        assertEquals(SoftBlueTheme.ID, CustomImageTheme.previewColorThemeId(themes, TransparentGlassTheme.ID))
    }

    /** 11-09 用户：图片和配色是两个系统。开着图片换配色，只换图片下面的颜色，图片和摆放不动。 */
    @Test fun changingTheSchemeKeepsTheImage() {
        choose("mint_green")
        CustomImageTheme.setBase(context, SoftBlueTheme.ID)
        val custom = CustomImageTheme.build(context, themes)!!
        val blue = themes.first { it.id == SoftBlueTheme.ID }
        assertEquals(blue.keyBgLight, custom.keyBgLight)
        assertEquals("themes/custom-keyboard-bg-1.jpg", custom.keyboardBackground!!.src)
        assertEquals(SoftBlueTheme.ID, CustomImageTheme.baseFor(context, CustomImageTheme.ID))
    }

    @Test fun iosGradientCannotSitUnderTheImage() {
        assertFalse(CustomImageTheme.canUnderlay(themes.first { it.id == TransparentGlassTheme.ID }))
        assertTrue(CustomImageTheme.canUnderlay(themes.first { it.id == SoftBlueTheme.ID }))
    }

    @Test fun darkSeparateImageIsBuiltOnlyWhenEnabled() {
        val main = choose("mint_green")
        // activeDisplayFile 只在当前主题就是「我的图片」时给文件。
        SettingsPreferences.setKeyboardTheme(context, CustomImageTheme.ID)
        val dark = darkFile()
        CustomImageTheme.commitDark(context, "themes/${dark.name}")
        CustomImageTheme.setDarkSeparateEnabled(context, false)
        val shared = CustomImageTheme.build(context, themes)!!.keyboardBackground!!
        assertEquals("themes/${main.name}", shared.src)
        assertNull(shared.srcDark)
        assertEquals(main, CustomImageTheme.activeDisplayFile(context, true))

        CustomImageTheme.setDarkSeparateEnabled(context, true)
        val separate = CustomImageTheme.build(context, themes)!!.keyboardBackground!!
        assertEquals("themes/${main.name}", separate.src)
        assertEquals("themes/${dark.name}", separate.srcDark)
        assertEquals(dark, CustomImageTheme.activeDisplayFile(context, true))
        assertEquals(main, CustomImageTheme.activeDisplayFile(context, false))
    }

    @Test fun commitKeepsTheDarkImageWhileCommitDarkClearsOldDarkImages() {
        val main = choose("mint_green")
        val dark1 = darkFile("custom-keyboard-bg-dark-1.jpg")
        CustomImageTheme.commitDark(context, "themes/${dark1.name}")
        val dark2 = darkFile("custom-keyboard-bg-dark-2.jpg")
        CustomImageTheme.commitDark(context, "themes/${dark2.name}")
        assertFalse(dark1.exists())
        assertTrue(dark2.exists())

        val freshMain = File(main.parentFile, "custom-keyboard-bg-2.jpg").apply { writeBytes(byteArrayOf(3)) }
        CustomImageTheme.commit(context, "themes/${freshMain.name}", "mint_green", ThemeImagePlacement.DEFAULT)
        assertFalse(main.exists())
        assertTrue(freshMain.exists())
        assertTrue(dark2.exists())
        assertEquals("themes/${dark2.name}", CustomImageTheme.darkImageSource(context))
        assertTrue(CustomImageTheme.isDarkSeparateEnabled(context))
    }

    @Test fun discardClearAndDeleteHandleTheDarkImage() {
        val main = choose("mint_green")
        val dark = darkFile()
        CustomImageTheme.commitDark(context, "themes/${dark.name}")
        val picked = darkFile("custom-keyboard-bg-dark-3.jpg")
        CustomImageTheme.discard(context, "themes/${picked.name}")
        assertFalse(picked.exists())
        CustomImageTheme.discard(context, "themes/${dark.name}")
        assertTrue(dark.exists())

        CustomImageTheme.clearDarkImage(context)
        assertFalse(dark.exists())
        assertNull(CustomImageTheme.darkImageSource(context))
        assertTrue(CustomImageTheme.isDarkSeparateEnabled(context))

        val dark2 = darkFile("custom-keyboard-bg-dark-4.jpg")
        CustomImageTheme.commitDark(context, "themes/${dark2.name}")
        assertEquals("mint_green", CustomImageTheme.delete(context))
        assertFalse(main.exists())
        assertFalse(dark2.exists())
        assertNull(CustomImageTheme.darkImageSource(context))
        assertFalse(CustomImageTheme.isDarkSeparateEnabled(context))
        assertNull(SettingsPreferences.getPrefsPublic(context).getString("custom_theme_image_src_dark", null))
    }

    @Test fun rollbackSnapshotRestoresTheDarkImageAndKeys() {
        val main = choose("mint_green")
        val dark = darkFile()
        CustomImageTheme.commitDark(context, "themes/${dark.name}")
        val snapshot = CustomImageTheme.captureRollbackSnapshot(context)
        try {
            val freshMain = File(main.parentFile, "custom-keyboard-bg-9.jpg").apply { writeBytes(byteArrayOf(9)) }
            CustomImageTheme.commit(context, "themes/${freshMain.name}", "mint_green", ThemeImagePlacement.DEFAULT)
            CustomImageTheme.clearDarkImage(context)
            assertNull(CustomImageTheme.darkImageSource(context))
            assertFalse(dark.exists())

            CustomImageTheme.restoreRollbackSnapshot(context, snapshot)
            assertEquals("themes/${main.name}", CustomImageTheme.imageSource(context))
            assertEquals("themes/${dark.name}", CustomImageTheme.darkImageSource(context))
            assertTrue(CustomImageTheme.isDarkSeparateEnabled(context))
            assertTrue("原主图与深色图都恢复", main.exists() && dark.exists())
            assertFalse("本次新增的主图被清理", freshMain.exists())
        } finally {
            snapshot.cleanup()
        }
    }

    @Test fun restoreFromPackageHandlesDarkFieldsAndPreservesLocalDarkForOldPackages() {
        val main = choose("mint_green")
        val oldDark = darkFile("custom-keyboard-bg-dark-1.jpg")
        CustomImageTheme.commitDark(context, "themes/${oldDark.name}")

        val pkgMain = File(main.parentFile, "custom-keyboard-bg-pkg-main.jpg").apply { writeBytes(byteArrayOf(4)) }
        assertTrue(CustomImageTheme.restoreFromPackage(context, pkgMain, null, false, null, null, null, null, preserveLocalDark = true))
        assertEquals("themes/${oldDark.name}", CustomImageTheme.darkImageSource(context))
        assertTrue(CustomImageTheme.isDarkSeparateEnabled(context))
        assertTrue(oldDark.exists())

        val pkgMain2 = File(main.parentFile, "custom-keyboard-bg-pkg-main2.jpg").apply { writeBytes(byteArrayOf(5)) }
        val pkgDark = File(main.parentFile, "custom-keyboard-bg-dark-pkg.jpg").apply { writeBytes(byteArrayOf(6)) }
        assertTrue(CustomImageTheme.restoreFromPackage(context, pkgMain2, pkgDark, true, null, null, null, null))
        val newDark = CustomImageTheme.darkImageSource(context)!!
        assertTrue(newDark.startsWith("themes/custom-keyboard-bg-dark-"))
        assertTrue(CustomImageTheme.isDarkSeparateEnabled(context))
        assertTrue(CustomImageTheme.resolveFile(context, newDark)!!.isFile)

        val pkgMain3 = File(main.parentFile, "custom-keyboard-bg-pkg-main3.jpg").apply { writeBytes(byteArrayOf(7)) }
        assertTrue(CustomImageTheme.restoreFromPackage(context, pkgMain3, null, false, null, null, null, null, preserveLocalDark = false))
        assertNull(CustomImageTheme.darkImageSource(context))
        assertFalse(CustomImageTheme.isDarkSeparateEnabled(context))
    }
}
