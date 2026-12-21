package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SkinAuditFixesTest {
    @Test fun textOnlySingleKeySkinDoesNotCountAsExplicitBgOverride() {
        val textOnly = KeyCustomStyleConfig(
            enabled = true,
            lightSkins = mapOf("a" to KeySkinOverride(textColorArgb = 0xFFFF0000.toInt())),
        )
        assertFalse(textOnly.hasExplicitBgOverride("a", isDark = false))

        val withBg = KeyCustomStyleConfig(
            enabled = true,
            lightSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF112233.toInt())),
        )
        assertTrue(withBg.hasExplicitBgOverride("a", isDark = false))

        val transparent = KeyCustomStyleConfig(enabled = true, transparentKeys = true)
        assertTrue(transparent.hasExplicitBgOverride("a", isDark = false))
    }

    @Test fun explicitLeftPreeditAlignIsKeptInsteadOfFallingBackToGlobalPreference() {
        val cfg = KeyCustomStyleConfig.EMPTY.withDockedPreedit {
            it.copy(align = StudioPreeditStyleConfig.ALIGN_LEFT)
        }
        assertEquals(StudioPreeditStyleConfig.ALIGN_LEFT, cfg.dockedPreedit.align)
        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(cfg))
        assertEquals(StudioPreeditStyleConfig.ALIGN_LEFT, decoded.activeDockedPreedit().align)
        assertEquals(StudioPreeditStyleConfig.ALIGN_LEFT, decoded.activeDockedPreedit().normalizedAlign())
    }

    @Test fun atomicReplaceFileReplacesTargetCleanlyAndLeavesNoTempFile() {
        val dir = createTempDirectory("cjime_atomic_slot").toFile()
        try {
            val target = File(dir, "slot_1.zip").apply { writeText("old-content") }
            val tmp = File(dir, "slot_1.zip.tmp").apply { writeText("new-content-verified") }
            StudioSkinPackageManager.atomicReplaceFile(tmp, target)
            assertEquals("new-content-verified", target.readText())
            assertFalse(tmp.exists())
            assertFalse(File(dir, "slot_1.zip.bak").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
