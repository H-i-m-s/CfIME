package com.kingzcheung.xime.settings.core

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingCodecTest {
    private enum class Sample { Alpha, Beta }

    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var prefs: SharedPreferences

    @Before fun setUp() {
        prefs = app.getSharedPreferences("settings_core_codec_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun <T> write(codec: SettingCodec<T>, key: String, value: T) {
        val editor = prefs.edit()
        codec.write(editor, key, value)
        assertTrue(editor.commit())
    }

    @Test fun absentKeyReadsNullForEveryBuiltInCodec() {
        assertNull(SettingCodecs.boolean.read(prefs, "absent_bool"))
        assertNull(SettingCodecs.nonEmptyString.read(prefs, "absent_string"))
        assertNull(SettingCodecs.int.read(prefs, "absent_int"))
        assertNull(SettingCodecs.long.read(prefs, "absent_long"))
        assertNull(SettingCodecs.float.read(prefs, "absent_float"))
        assertNull(SettingCodecs.stringSet.read(prefs, "absent_set"))
        assertNull(SettingCodecs.enum<Sample>().read(prefs, "absent_enum"))
    }

    @Test fun scalarCodecsRoundTripValues() {
        write(SettingCodecs.boolean, "bool_key", true)
        assertEquals(true, SettingCodecs.boolean.read(prefs, "bool_key"))

        write(SettingCodecs.nonEmptyString, "string_key", "hello")
        assertEquals("hello", SettingCodecs.nonEmptyString.read(prefs, "string_key"))

        write(SettingCodecs.int, "int_key", -7)
        assertEquals(-7, SettingCodecs.int.read(prefs, "int_key"))

        write(SettingCodecs.long, "long_key", 1234567890123L)
        assertEquals(1234567890123L, SettingCodecs.long.read(prefs, "long_key"))

        write(SettingCodecs.float, "float_key", 1.5f)
        assertEquals(1.5f, SettingCodecs.float.read(prefs, "float_key"))
    }

    @Test fun nonEmptyStringRejectsEmptyWriteAndSkipsStoredEmptyString() {
        assertThrows(IllegalArgumentException::class.java) {
            write(SettingCodecs.nonEmptyString, "empty_key", "")
        }
        prefs.edit().putString("stored_empty", "").commit()
        assertNull(SettingCodecs.nonEmptyString.read(prefs, "stored_empty"))
    }

    @Test fun enumCodecRoundTripsNameAndTreatsUnknownNameAsNull() {
        val codec = SettingCodecs.enum<Sample>()
        write(codec, "enum_key", Sample.Beta)
        assertEquals("Beta", prefs.getString("enum_key", null))
        assertEquals(Sample.Beta, codec.read(prefs, "enum_key"))

        prefs.edit().putString("enum_key", "Missing").commit()
        assertNull(codec.read(prefs, "enum_key"))
    }

    @Test fun stringSetCodecCopiesOnWriteAndRead() {
        val codec = SettingCodecs.stringSet
        val incoming = mutableSetOf("a")
        write(codec, "set_key", incoming)
        incoming += "b"
        assertEquals(setOf("a"), codec.read(prefs, "set_key"))

        val firstRead = codec.read(prefs, "set_key")
        assertNotNull(firstRead)
        @Suppress("UNCHECKED_CAST")
        val mutableCopy = firstRead as MutableSet<String>
        mutableCopy += "c"
        assertEquals(setOf("a"), codec.read(prefs, "set_key"))
        assertEquals(setOf("a"), prefs.getStringSet("set_key", emptySet()))
    }
}
