package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class PhraseMatchPreferencesTest {
    private val context = mock<Context>()
    private val prefs = mock<SharedPreferences>()
    private val editor = mock<SharedPreferences.Editor>()
    private val values = mutableMapOf<String, Any>()

    @Before
    fun setUp() {
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(prefs.contains(any())).thenAnswer { values.containsKey(it.getArgument<String>(0)) }
        whenever(prefs.getBoolean(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Boolean ?: it.getArgument<Boolean>(1)
        }
        whenever(prefs.getInt(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Int ?: it.getArgument<Int>(1)
        }
        whenever(editor.putBoolean(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Boolean>(1); editor
        }
        whenever(editor.putInt(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Int>(1); editor
        }
    }

    @Test
    fun freshInstallWaitsForTheWholeCode() {
        assertTrue(PhraseMatchPreferences.isUnified(context))
        PhraseKind.entries.forEach {
            assertEquals(PhraseMatchPreferences.FULL, PhraseMatchPreferences.length(context, it))
            assertEquals(PhraseMatchPreferences.FULL, PhraseMatchPreferences.storedLength(context, it))
        }
        assertEquals(PhraseMatchPreferences.FULL, PhraseMatchPreferences.unifiedLength(context))
        // 只是读，不写偏好。
        assertTrue(values.isEmpty())
    }

    @Test
    fun unifiedOnReadsTheSharedLengthForEveryKind() {
        PhraseMatchPreferences.setUnifiedLength(context, 3)
        PhraseKind.entries.forEach {
            assertEquals(3, PhraseMatchPreferences.length(context, it))
            // 统一值不动单项自己存的：关掉统一后它们还是打全。
            assertEquals(PhraseMatchPreferences.FULL, PhraseMatchPreferences.storedLength(context, it))
        }
    }

    @Test
    fun firstSwitchToSeparateInheritsTheUnifiedLength() {
        PhraseMatchPreferences.setUnifiedLength(context, 2)
        PhraseMatchPreferences.setUnified(context, false)
        assertFalse(PhraseMatchPreferences.isUnified(context))
        PhraseKind.entries.forEach {
            assertEquals(2, PhraseMatchPreferences.storedLength(context, it))
            assertEquals(2, PhraseMatchPreferences.length(context, it))
        }
    }

    @Test
    fun secondSwitchKeepsEachKindItsOwnLength() {
        PhraseMatchPreferences.setUnifiedLength(context, 2)
        PhraseMatchPreferences.setUnified(context, false)
        PhraseMatchPreferences.setLength(context, PhraseKind.CHINESE, 1)
        PhraseMatchPreferences.setLength(context, PhraseKind.DIGITS, 5)
        // 切回统一：读统一值，单项自己的值留着。
        PhraseMatchPreferences.setUnified(context, true)
        assertEquals(2, PhraseMatchPreferences.length(context, PhraseKind.CHINESE))
        assertEquals(1, PhraseMatchPreferences.storedLength(context, PhraseKind.CHINESE))
        assertEquals(5, PhraseMatchPreferences.storedLength(context, PhraseKind.DIGITS))
        // 再切开：各自保留，没被上一次的统一值覆盖。
        PhraseMatchPreferences.setUnified(context, false)
        assertEquals(1, PhraseMatchPreferences.length(context, PhraseKind.CHINESE))
        assertEquals(2, PhraseMatchPreferences.length(context, PhraseKind.ENGLISH))
        assertEquals(5, PhraseMatchPreferences.length(context, PhraseKind.DIGITS))
    }

    @Test
    fun switchBackToUnifiedWritesNothingPerKind() {
        PhraseMatchPreferences.setLength(context, PhraseKind.CHINESE, 3)
        PhraseMatchPreferences.setUnified(context, true)
        assertTrue(PhraseMatchPreferences.isUnified(context))
        assertEquals(3, PhraseMatchPreferences.storedLength(context, PhraseKind.CHINESE))
        PhraseKind.entries.filter { it != PhraseKind.CHINESE }.forEach {
            assertFalse("不该写入 ${PhraseMatchPreferences.keyOf(it)}",
                values.containsKey(PhraseMatchPreferences.keyOf(it)))
        }
    }

    @Test
    fun writtenLengthsAreClampedToOneToSeven() {
        PhraseMatchPreferences.setUnifiedLength(context, 90)
        assertEquals(PhraseMatchPreferences.MAX_LENGTH, PhraseMatchPreferences.unifiedLength(context))
        PhraseMatchPreferences.setUnifiedLength(context, -3)
        assertEquals(PhraseMatchPreferences.MIN_LENGTH, PhraseMatchPreferences.unifiedLength(context))
        PhraseMatchPreferences.setLength(context, PhraseKind.ENGLISH, 0)
        assertEquals(PhraseMatchPreferences.MIN_LENGTH, PhraseMatchPreferences.storedLength(context, PhraseKind.ENGLISH))
        PhraseMatchPreferences.setLength(context, PhraseKind.ENGLISH, 99)
        assertEquals(PhraseMatchPreferences.MAX_LENGTH, PhraseMatchPreferences.storedLength(context, PhraseKind.ENGLISH))
    }

    @Test
    fun fullThresholdMeansTheWholeCodeNotSevenCharacters() {
        val full = PhraseMatchPreferences.FULL
        // 11 位的手机号短语：打 7 位、10 位都不算打全。
        assertFalse(PhraseMatchPreferences.reached(7, 11, full))
        assertFalse(PhraseMatchPreferences.reached(10, 11, full))
        assertTrue(PhraseMatchPreferences.reached(11, 11, full))
        // 具体位数：够到门槛或打满编码即算。
        assertFalse(PhraseMatchPreferences.reached(1, 5, 2))
        assertTrue(PhraseMatchPreferences.reached(2, 5, 2))
        assertTrue(PhraseMatchPreferences.reached(4, 5, 4))
        // 门槛比编码长：打满这条编码就算，短编码不被打死。
        assertFalse(PhraseMatchPreferences.reached(1, 2, 4))
        assertTrue(PhraseMatchPreferences.reached(2, 2, 4))
    }
}
