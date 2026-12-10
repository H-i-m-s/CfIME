package com.kingzcheung.xime.tapmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 指纹只有两段：格式版本、调用方给的根标识。同一个根每次算出来一模一样，尺寸一概不进指纹。
 */
class TapLayoutFingerprintTest {
    /** 拼法就是「版本|根标识」；同一个根连算两次一样。 */
    @Test
    fun fingerprintIsTheSchemeAndTheRootId() {
        val once = tapLayoutFingerprint("kb/26")
        assertEquals("tap3|kb/26", once)
        assertEquals(once, tapLayoutFingerprint("kb/26"))
        // 恰好两段：根标识里的分隔符不许混进来，读文件时才拆得回版本和根。
        assertEquals(2, once.split('|').size)
    }

    /** 二十六键、十四键、十七键各是一套根，指纹互不相同。 */
    @Test
    fun differentRootsGetDifferentFingerprints() {
        val qwerty = tapLayoutFingerprint("kb/26")
        val fourteen = tapLayoutFingerprint("kb/14")
        val seventeen = tapLayoutFingerprint("kb/17")
        assertEquals(3, setOf(qwerty, fourteen, seventeen).size)
    }

    /** 制表符、换行、超长内容都收进一行：指纹原样写进文件，不能把文件的结构弄坏。 */
    @Test
    fun aMessyRootIdStillGivesOneReadableLine() {
        val messy = "a\tb|c\nd\re" + "x".repeat(500)
        val once = tapLayoutFingerprint(messy)
        assertFalse(once.contains('\t'))
        assertFalse(once.contains('\n'))
        assertFalse(once.contains('\r'))
        assertEquals(2, once.split('|').size)
        assertEquals(once, tapLayoutFingerprint(messy))
        // 长度上限：版本前缀，加上截断后的根标识。
        assertTrue(once.length <= "tap3|".length + 64)
    }

    /** 空的根标识给一个占位符，指纹仍是完整的两段。 */
    @Test
    fun anEmptyRootIdGetsAPlaceholder() {
        val value = tapLayoutFingerprint("")
        assertEquals("tap3|_", value)
        assertEquals(2, value.split('|').size)
    }
}
