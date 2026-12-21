package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.KeyboardFontConfig
import com.kingzcheung.xime.settings.KeyboardFontPartial
import com.kingzcheung.xime.settings.SchemaFontBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFontsSignatureTest {

    private val global = KeyboardFontConfig()
    private val binding = SchemaFontBinding(
        explicit = KeyboardFontPartial(keyFont = "fonts/key.ttf"),
        bundledFonts = listOf("fonts/roots.ttf"),
    )

    @Test
    fun `signature is stable for identical inputs and treats null as empty`() {
        assertEquals(
            computeFontsSignature(global, "wubi", binding, null, null, null, null),
            computeFontsSignature(global, "wubi", binding, null, null, null, null),
        )
        assertEquals(
            computeFontsSignature(global, "", null, null, null, null, null),
            computeFontsSignature(global, "", null, "", "", "", ""),
        )
    }

    @Test
    fun `signature changes with schema binding and schema id`() {
        val base = computeFontsSignature(global, "wubi", binding, null, null, null, null)
        assertNotEquals(base, computeFontsSignature(global, "cangjie", binding, null, null, null, null))
        assertNotEquals(base, computeFontsSignature(global, "wubi", null, null, null, null, null))
        assertNotEquals(
            base,
            computeFontsSignature(
                global, "wubi",
                SchemaFontBinding(explicit = KeyboardFontPartial(keyFont = "fonts/other.ttf")),
                null, null, null, null,
            ),
        )
        assertNotEquals(
            base,
            computeFontsSignature(
                global, "wubi",
                SchemaFontBinding(explicit = binding.explicit, bundledFonts = listOf("fonts/roots2.ttf")),
                null, null, null, null,
            ),
        )
    }

    @Test
    fun `signature changes with studio override and global font config`() {
        val base = computeFontsSignature(global, "wubi", binding, null, null, null, null)
        assertNotEquals(base, computeFontsSignature(global, "wubi", binding, "studio.ttf", null, null, null))
        assertNotEquals(base, computeFontsSignature(global, "wubi", binding, null, null, "studio_cand.ttf", null))
        assertNotEquals(
            base,
            computeFontsSignature(KeyboardFontConfig(keyFont = "global.ttf"), "wubi", binding, null, null, null, null),
        )
    }

    @Test
    fun `primary font priority is studio then schema explicit then global`() {
        assertEquals("studio", pickPrimaryFont({ "studio" }, { "explicit" }, { "global" }))
        assertEquals("explicit", pickPrimaryFont({ null }, { "explicit" }, { "global" }))
        assertEquals("global", pickPrimaryFont({ null }, { null }, { "global" }))
        assertNull(pickPrimaryFont<String>({ null }, { null }, { null }))
    }

    @Test
    fun `lower priority font sources are not resolved when a higher one exists`() {
        var explicitResolved = false
        var globalResolved = false
        assertEquals(
            "studio",
            pickPrimaryFont(
                studio = { "studio" },
                explicit = { explicitResolved = true; "explicit" },
                global = { globalResolved = true; "global" },
            ),
        )
        assertFalse(explicitResolved)
        assertFalse(globalResolved)

        var studioResolved = false
        assertEquals(
            "explicit",
            pickPrimaryFont(
                studio = { studioResolved = true; null },
                explicit = { "explicit" },
                global = { error("global must not be resolved") },
            ),
        )
        assertTrue(studioResolved)
    }
}
