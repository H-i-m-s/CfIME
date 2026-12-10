package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 哪套键盘算数、以及它的指纹长什么样：键盘侧（决定接不接按键、读写哪一节）与设置里的学习情况页
 * （决定这一页能不能用、看哪一节）读的都是这两样，所以拼法只能有一处。
 */
class TapFieldScopeTest {

    private fun profile(
        language: InputLanguage = InputLanguage.CHINESE,
        scheme: InputScheme = InputScheme.PINYIN,
        layout: InputLayout = InputLayout.QWERTY,
    ): InputProfile = InputProfile(language, scheme, layout, EngineProfile.Direct)

    @Test
    fun fullPinyinIsSupported() {
        assertTrue(tapFieldSupported(profile()))
        assertEquals("tap3|kb/zh/pinyin/qwerty", tapFieldFingerprint(profile()))
    }

    /** 合并键布局：十四键、十七键各算一套，各存一节。 */
    @Test
    fun mergedLetterKeyboardsAreSupported() {
        assertTrue(tapFieldSupported(profile(layout = InputLayout.MERGED14)))
        assertEquals("tap3|kb/zh/pinyin/qwerty_14", tapFieldFingerprint(profile(layout = InputLayout.MERGED14)))
        assertTrue(tapFieldSupported(profile(layout = InputLayout.MERGED17)))
        assertEquals("tap3|kb/zh/pinyin/qwerty_17", tapFieldFingerprint(profile(layout = InputLayout.MERGED17)))
    }

    @Test
    fun otherKeyboardsAreNotSupported() {
        assertFalse(tapFieldSupported(profile(scheme = InputScheme.DOUBLE_PINYIN)))
        assertFalse(tapFieldSupported(profile(language = InputLanguage.ENGLISH, scheme = InputScheme.DIRECT)))
        // 十四键的双拼版本：那套的语义是声韵不是字母。
        assertFalse(tapFieldSupported(profile(scheme = InputScheme.DOUBLE_PINYIN, layout = InputLayout.MERGED14)))
        // 十八键、乱序十七各有自己的键位，不在这一单里。
        assertFalse(tapFieldSupported(profile(layout = InputLayout("qwerty_18", "18键", LayoutKind.MERGED))))
        assertFalse(tapFieldSupported(profile(layout = InputLayout(LXSQ17_SECTION, "乱序17键", LayoutKind.MERGED))))
        // 九键不是「一颗键一个字母」的那套。
        assertFalse(tapFieldSupported(profile(layout = InputLayout.T9)))
    }

    /** 自建字母布局按它自己的布局标识分家，不并成一段。 */
    @Test
    fun customLetterLayoutsGetTheirOwnSection() {
        val custom = InputLayout("custom_pinyin_42", "我的布局", LayoutKind.ALPHABETIC)
        assertTrue(tapFieldSupported(profile(layout = custom)))
        assertEquals("tap3|kb/zh/pinyin/custom_pinyin_42", tapFieldFingerprint(profile(layout = custom)))
    }
}
