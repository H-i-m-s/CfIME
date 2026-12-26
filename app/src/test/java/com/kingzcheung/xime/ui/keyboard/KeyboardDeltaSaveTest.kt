package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 第 2 单：save() 只写真正变化的项，未触碰的默认值不再被冻结进存储；
 * read() 是纯读取，不再顺手把默认值写盘。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KeyboardDeltaSaveTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var prefs: SharedPreferences

    @Before
    fun clean() {
        prefs = app.getSharedPreferences("kime_settings", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        app.getSharedPreferences("cfime_settings_core_meta", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** 干净存储下只改一个开关：只写这一个键，未触碰的默认值保持键不存在。 */
    @Test
    fun changingOneSwitchDoesNotFreezeUntouchedDefaults() {
        val cur = KeyboardInputPreferences.read(app)
        cur.copy(language = cur.language.copy(candidateEmojiExpanded = false)).save(app)

        assertTrue(prefs.contains(KeyboardInputPreferences.CANDIDATE_EMOJI_EXPANDED_KEY))
        assertFalse(prefs.getBoolean(KeyboardInputPreferences.CANDIDATE_EMOJI_EXPANDED_KEY, true))

        val untouchedKeys = listOf(
            "neighbor_correction",
            KeyboardInputPreferences.SYMBOL_NAMES_KEY,
            "bottom_punctuation_swipe_up_v3",
            "qwerty_period_key_v2",
            "glide_typing_v2",
            KeyboardInputPreferences.CANDIDATE_EMOJI_KEY,
            KeyboardInputPreferences.EMAIL_SUFFIXES_KEY,
            KeyboardInputPreferences.ADDRESS_FIELDS_ENGLISH_KEY,
        )
        for (key in untouchedKeys) assertFalse("未触碰的键被冻结进存储：$key", prefs.contains(key))
        assertFalse(prefs.contains(KeySlides.SETS_KEY))
        assertFalse(prefs.contains(CornerModes.MIGRATED_KEY))
        assertEquals(setOf(KeyboardInputPreferences.CANDIDATE_EMOJI_EXPANDED_KEY), prefs.all.keys)

        val after = KeyboardInputPreferences.read(app)
        assertFalse(after.candidateEmojiExpanded)
        assertTrue(after.neighborCorrection)
        assertTrue(after.symbolNames)
        assertTrue(after.qwertyPeriodKey)
        // 以后改代码里的默认值：未写过的键仍按新默认返回。
        assertFalse(prefs.contains("neighbor_correction"))
        assertTrue(prefs.getBoolean("neighbor_correction", true))
        assertFalse(prefs.getBoolean("neighbor_correction", false))
    }

    /** 数值字段单独改也只写它自己；无差值保存不新增任何键。 */
    @Test
    fun singleSliderFieldWritesAloneAndNoDiffSaveAddsNothing() {
        val cur = KeyboardInputPreferences.read(app)
        cur.copy(gesture = cur.gesture.copy(fourteenLetterSwipeDp = 30f)).save(app)

        assertEquals(30f, prefs.getFloat("fourteen_letter_swipe_dp", 0f), 0f)
        assertEquals(30f, KeyboardInputPreferences.read(app).fourteenLetterSwipeDp, 0f)
        assertFalse(prefs.contains(KeySlides.SETS_KEY))
        listOf(
            "neighbor_correction",
            KeyboardInputPreferences.SYMBOL_NAMES_KEY,
            "bottom_punctuation_swipe_up_v3",
            "qwerty_period_key_v2",
            "glide_typing_v2",
            KeyboardInputPreferences.CANDIDATE_EMOJI_KEY,
            KeyboardInputPreferences.EMAIL_SUFFIXES_KEY,
            KeyboardInputPreferences.ADDRESS_FIELDS_ENGLISH_KEY,
        ).forEach { assertFalse("未触碰的键被冻结进存储：$it", prefs.contains(it)) }
        assertEquals(setOf("fourteen_letter_swipe_dp"), prefs.all.keys)

        val before = HashMap(prefs.all)
        val now = KeyboardInputPreferences.read(app)
        now.copy(gesture = now.gesture.copy(fourteenLetterSwipeDp = now.fourteenLetterSwipeDp)).save(app)
        assertEquals(before, HashMap(prefs.all))
    }

    /** 滑动块组整组写：新滑动键、SETS 标记一起写，旧开关清掉。 */
    @Test
    fun changingSlideBlockWritesWholeGroupAndDropsLegacyKeys() {
        prefs.edit().putBoolean("glide_typing_v2", true).commit()
        val cur = KeyboardInputPreferences.read(app)
        assertTrue(cur.glideTyping)
        cur.toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true).save(app)

        assertTrue(prefs.getBoolean(KeySlides.SETS_KEY, false))
        val after = KeyboardInputPreferences.read(app)
        assertTrue(KeySlide.GLIDE in after.keySlides[SlideKeyboard.CHINESE_LETTERS])
        assertTrue(KeyboardInputPreferences.LEGACY_SLIDE_KEYS.none { prefs.contains(it) })
    }

    /** read() 为纯读取：不认识、也没写过的 reverse_symbol_swipe 读完后依然不存在，prefs 快照不变。 */
    @Test
    fun readHasNoStorageSideEffects() {
        val before = HashMap(prefs.all)
        KeyboardInputPreferences.read(app)
        assertEquals(before, HashMap(prefs.all))
        assertFalse(prefs.contains("reverse_symbol_swipe"))

        prefs.edit()
            .putBoolean(KeyboardInputPreferences.CANDIDATE_EMOJI_EXPANDED_KEY, false)
            .putString(SlideKeyboard.T9.prefKey, "CORNER")
            .putBoolean(KeySlides.SETS_KEY, true)
            .putBoolean(CornerModes.MIGRATED_KEY, true)
            .commit()
        val beforeWithStored = HashMap(prefs.all)
        KeyboardInputPreferences.read(app)
        assertEquals(beforeWithStored, HashMap(prefs.all))
        assertFalse(prefs.contains("reverse_symbol_swipe"))
    }
}
