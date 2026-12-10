package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 落点数据分几节、哪套键盘算数：只看键盘形态，与语言、方案无关。
 *
 * 二十六键一律 `kb/26`、十四键一律 `kb/14`、十七键一律 `kb/17`；别的形态没有这一节。
 */
class TapFieldScopeTest {

    private fun profile(
        language: InputLanguage = InputLanguage.CHINESE,
        scheme: InputScheme = InputScheme.PINYIN,
        layout: InputLayout = InputLayout.QWERTY,
    ): InputProfile = InputProfile(language, scheme, layout, EngineProfile.Direct)

    /** 二十六键：中文全拼、双拼、英文，以及别的语言别的方案，都是同一节。 */
    @Test
    fun everyTwentySixKeyBoardSharesOneRoot() {
        val boards = listOf(
            profile(),
            profile(scheme = InputScheme.DOUBLE_PINYIN),
            profile(language = InputLanguage.ENGLISH, scheme = InputScheme.DIRECT),
            profile(language = InputLanguage.JAPANESE, scheme = InputScheme.ROMAJI),
            profile(language = InputLanguage.FRENCH, scheme = InputScheme.DIRECT),
            // 自建的字母布局也是二十六键的形态。
            profile(layout = InputLayout("custom_letter_42", "我的布局", LayoutKind.ALPHABETIC)),
        )
        for (board in boards) {
            assertTrue(tapFieldSupported(board))
            assertEquals("tap3|kb/26", tapFieldFingerprint(board))
        }
    }

    /** 十四键的两个版本（全拼、双拼）同一节；十七键自己一节。 */
    @Test
    fun theMergedKeyboardsHaveTheirOwnRoots() {
        assertEquals("tap3|kb/14", tapFieldFingerprint(profile(layout = InputLayout.MERGED14)))
        assertEquals("tap3|kb/14", tapFieldFingerprint(
            profile(scheme = InputScheme.DOUBLE_PINYIN, layout = InputLayout.MERGED14),
        ))
        assertEquals("tap3|kb/17", tapFieldFingerprint(profile(layout = InputLayout.MERGED17)))
    }

    /** 三个根各不相同。 */
    @Test
    fun theThreeRootsAreDistinct() {
        val roots = listOf(
            tapFieldFingerprint(profile()),
            tapFieldFingerprint(profile(layout = InputLayout.MERGED14)),
            tapFieldFingerprint(profile(layout = InputLayout.MERGED17)),
        )
        assertEquals(3, roots.toSet().size)
    }

    /** 位置数：二十六键 26 个、十四键 14 个、十七键 17 个；不接的形态一个位置也没有。 */
    @Test
    fun slotCountFollowsTheKeyboard() {
        assertEquals(26, tapFieldSlots(profile()))
        assertEquals(26, tapFieldSlots(profile(scheme = InputScheme.DOUBLE_PINYIN)))
        assertEquals(26, tapFieldSlots(profile(language = InputLanguage.ENGLISH, scheme = InputScheme.DIRECT)))
        assertEquals(14, tapFieldSlots(profile(layout = InputLayout.MERGED14)))
        assertEquals(17, tapFieldSlots(profile(layout = InputLayout.MERGED17)))
        assertEquals(0, tapFieldSlots(profile(layout = InputLayout.T9)))
    }

    /** 九键、手写（含英文手写）、笔画、日文假名、数字键盘，以及十八键、乱序十七、自建合并键布局，都不接。 */
    @Test
    fun otherKeyboardsHaveNoRoot() {
        val boards = listOf(
            profile(layout = InputLayout.T9),
            profile(layout = InputLayout.HANDWRITING),
            profile(layout = InputLayout.HANDWRITING, language = InputLanguage.ENGLISH, scheme = InputScheme.DIRECT),
            profile(layout = InputLayout.STROKE),
            profile(layout = InputLayout.KANA),
            profile(layout = InputLayout.NUMBER),
            profile(layout = InputLayout.ZHUYIN),
            profile(layout = InputLayout("qwerty_18", "18键", LayoutKind.MERGED)),
            profile(layout = InputLayout("qwerty_lxsq17", "乱序17键", LayoutKind.MERGED)),
            profile(layout = InputLayout("custom_merged", "我的合并布局", LayoutKind.MERGED)),
        )
        for (board in boards) {
            assertFalse(tapFieldSupported(board))
            assertNull(tapFieldFingerprint(board))
        }
    }
}
