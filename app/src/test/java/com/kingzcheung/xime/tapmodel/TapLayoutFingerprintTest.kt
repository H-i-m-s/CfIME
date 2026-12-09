package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 指纹只由几何和布局身份算：同样的键盘每次一模一样，键宽或宽高比变了就不同。
 */
class TapLayoutFingerprintTest {
    private val layout = tapLayoutId("zh", "pinyin", "qwerty", customLayout = false)

    /** 与 [Keyboards.qwerty] 排法相同，但键宽键高换成 [size]。 */
    private fun keys(size: Float): Map<Char, LetterKeyRect> =
        Keyboards.qwerty().mapValues { (_, rect) -> LetterKeyRect(rect.x, rect.y, size, size) }

    private fun fingerprint(
        rects: Map<Char, LetterKeyRect> = keys(100f),
        width: Float = 1000f,
        height: Float = 400f,
        density: Float = 2.75f,
        layoutId: String = layout,
    ): String? = tapLayoutFingerprint(layoutId, rects, width, height, density)

    /** 同样的几何连算两次一样；键的遍历顺序换了也一样。 */
    @Test
    fun sameGeometryGivesTheSameFingerprint() {
        val first = fingerprint()
        assertNotNull(first)
        assertEquals(first, fingerprint())
        assertEquals(first, fingerprint(rects = Keyboards.qwerty().toList().reversed().toMap()))
    }

    /** 键宽变了（用户把按键改宽、改了键盘高度导致重新排版）指纹就不同。 */
    @Test
    fun widerKeysChangeTheFingerprint() {
        val base = fingerprint()
        assertFalse(base == fingerprint(rects = keys(140f)))
        assertFalse(base == fingerprint(rects = keys(60f)))
    }

    /** 宽高比变了（竖屏、横屏、悬浮）指纹就不同；两位小数以内的小抖动算同一套。 */
    @Test
    fun keyboardShapeChangesTheFingerprint() {
        val base = fingerprint()
        assertFalse(base == fingerprint(height = 800f))
        assertFalse(base == fingerprint(width = 1200f))
        assertEquals(base, fingerprint(height = 400.4f))
        assertFalse(base == fingerprint(height = 401f))
    }

    /** 布局标识最后一段不同就是另一套键盘；自建布局改名字不算换键盘。 */
    @Test
    fun layoutIdSeparatesLanguagesSchemesAndCustomLayouts() {
        val pinyin = tapLayoutId("zh", "pinyin", "qwerty", customLayout = false)
        val english = tapLayoutId("en", "direct", "qwerty", customLayout = false)
        val custom = tapLayoutId("zh", "pinyin", "花叔的布局", customLayout = true)
        val renamed = tapLayoutId("zh", "pinyin", "another", customLayout = true)
        assertEquals(3, setOf(pinyin, english, custom).size)
        assertEquals(custom, renamed)
        assertNotNull(fingerprint(layoutId = custom))
        assertFalse(fingerprint(layoutId = pinyin) == fingerprint(layoutId = english))
    }

    /** 布局标识里的分隔符、制表符不许带进指纹：指纹要原样写进一行文本，还得能按 | 拆回四段。 */
    @Test
    fun layoutIdStaysOneField() {
        val messy = tapLayoutId("zh", "pinyin", "a\tb|c\nd", customLayout = false)
        val value = fingerprint(layoutId = messy)
        assertNotNull(value)
        assertFalse(value!!.contains('\t'))
        assertFalse(value.contains('\n'))
        assertEquals(4, value.split('|').size)
    }

    /** 字母之外的键不参与：它们迟早会被量进来，但不该改写指纹。 */
    @Test
    fun nonLetterKeysDoNotCount() {
        val withPunctuation = keys(100f) + (',' to LetterKeyRect(0f, 0f, 20f, 100f))
        assertEquals(fingerprint(), fingerprint(rects = withPunctuation))
    }

    /** 量不出来的几何没有指纹：这次不学，也不要拿假的指纹去认领别的键盘的数据。 */
    @Test
    fun unmeasurableGeometryHasNoFingerprint() {
        assertNull(fingerprint(rects = emptyMap()))
        assertNull(fingerprint(width = 0f))
        assertNull(fingerprint(height = Float.NaN))
        assertNull(fingerprint(density = 0f))
        assertNull(fingerprint(density = Float.POSITIVE_INFINITY))
    }
}
