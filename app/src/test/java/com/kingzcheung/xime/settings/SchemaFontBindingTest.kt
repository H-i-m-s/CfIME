package com.kingzcheung.xime.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemaFontBindingTest {

    @Test
    fun `empty when neither explicit nor bundled fonts`() {
        assertTrue(SchemaFontBinding().isEmpty)
        assertTrue(SchemaFontBinding(explicit = KeyboardFontPartial(), bundledFonts = emptyList()).isEmpty)
    }

    @Test
    fun `empty when explicit fields are blank`() {
        val blank = KeyboardFontPartial(keyFont = "", keyLabelFont = " ", candidateFont = "", commentFont = " ")
        assertTrue(SchemaFontBinding(explicit = blank).isEmpty)
    }

    @Test
    fun `not empty when any explicit font field is set`() {
        assertFalse(SchemaFontBinding(explicit = KeyboardFontPartial(keyFont = "fonts/a.ttf")).isEmpty)
        assertFalse(SchemaFontBinding(explicit = KeyboardFontPartial(keyLabelFont = "rime:roots.ttf")).isEmpty)
        assertFalse(SchemaFontBinding(explicit = KeyboardFontPartial(candidateFont = "fonts/b.ttf")).isEmpty)
        assertFalse(SchemaFontBinding(explicit = KeyboardFontPartial(commentFont = "fonts/c.ttf")).isEmpty)
    }

    @Test
    fun `not empty when bundled fonts present without explicit`() {
        assertFalse(SchemaFontBinding(bundledFonts = listOf("fonts/tiger.ttf")).isEmpty)
        assertFalse(SchemaFontBinding(explicit = KeyboardFontPartial(), bundledFonts = listOf("fonts/tiger.ttf")).isEmpty)
    }
}
