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

    @Test
    fun otherKeyboardsAreNotSupported() {
        assertFalse(tapFieldSupported(profile(scheme = InputScheme.DOUBLE_PINYIN)))
        assertFalse(tapFieldSupported(profile(layout = InputLayout.MERGED14)))
        assertFalse(tapFieldSupported(profile(language = InputLanguage.ENGLISH, scheme = InputScheme.DIRECT)))
    }

    /** 自建字母布局按它自己的布局标识分家，不并成一段。 */
    @Test
    fun customLetterLayoutsGetTheirOwnSection() {
        val custom = InputLayout("custom_pinyin_42", "我的布局", LayoutKind.ALPHABETIC)
        assertTrue(tapFieldSupported(profile(layout = custom)))
        assertEquals("tap3|kb/zh/pinyin/custom_pinyin_42", tapFieldFingerprint(profile(layout = custom)))
    }
}
