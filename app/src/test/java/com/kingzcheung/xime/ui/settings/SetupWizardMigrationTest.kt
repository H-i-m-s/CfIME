package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 首次引导里的「从 CyIME 迁移」：装了原版（com.cyletix.cyime）且还没迁移过才摆出来。 */
class SetupWizardMigrationTest {
    @Test fun installedAndNotMigratedShowsEntry() {
        assertTrue(showMigrationEntry(cyimeInstalled = true, migrated = false))
    }

    @Test fun notInstalledHidesEntry() {
        assertFalse(showMigrationEntry(cyimeInstalled = false, migrated = false))
    }

    @Test fun migratedHidesEntry() {
        assertFalse(showMigrationEntry(cyimeInstalled = true, migrated = true))
        assertFalse(showMigrationEntry(cyimeInstalled = false, migrated = true))
    }
}
