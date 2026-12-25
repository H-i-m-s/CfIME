package com.kingzcheung.xime.settings.core

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsMigrationRunnerTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var valuePrefs: SharedPreferences
    private lateinit var metaPrefs: SharedPreferences
    private lateinit var runner: SettingsMigrationRunner

    @Before fun setUp() {
        valuePrefs = app.getSharedPreferences("settings_core_migration_values_test", Context.MODE_PRIVATE)
        metaPrefs = app.getSharedPreferences("settings_core_migration_meta_test", Context.MODE_PRIVATE)
        valuePrefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
        runner = SettingsMigrationRunner(valuePrefs, metaPrefs)
    }

    @Test fun pendingMigrationsRunOnceInVersionOrderAndPersistEachStep() {
        val executed = mutableListOf<Int>()
        val versionSeenBeforeStep = mutableMapOf<Int, Int>()
        fun migration(version: Int) = SettingsMigration(version, "迁移 $version") { prefs ->
            executed += version
            versionSeenBeforeStep[version] = runner.currentVersion()
            prefs.edit().putInt("migrated_$version", version).commit()
        }

        val result = runner.runPending(listOf(migration(3), migration(1), migration(2)))
        assertEquals(listOf(1, 2, 3), result.appliedVersions)
        assertEquals(3, result.currentVersion)
        assertEquals(listOf(1, 2, 3), executed)
        // 每步执行时，前一步的版本号已持久化
        assertEquals(listOf(0, 1, 2), listOf(versionSeenBeforeStep[1], versionSeenBeforeStep[2], versionSeenBeforeStep[3]))
        assertEquals(3, runner.currentVersion())
        assertEquals(3, valuePrefs.getInt("migrated_3", 0))

        // 幂等：再传一遍不执行任何步骤
        val second = runner.runPending(listOf(migration(1), migration(2), migration(3)))
        assertTrue(second.appliedVersions.isEmpty())
        assertEquals(3, second.currentVersion)
        assertEquals(listOf(1, 2, 3), executed)
    }

    @Test fun alreadyAppliedVersionsAreSkipped() {
        val executed = mutableListOf<Int>()
        fun migration(version: Int) = SettingsMigration(version, "迁移 $version") { executed += version }

        runner.runPending(listOf(migration(1)))
        assertEquals(listOf(1), executed)
        assertEquals(1, runner.currentVersion())

        val result = runner.runPending(listOf(migration(2), migration(1)))
        assertEquals(listOf(2), result.appliedVersions)
        assertEquals(2, result.currentVersion)
        assertEquals(listOf(1, 2), executed)
    }

    @Test fun duplicateVersionNumbersAreRejectedBeforeAnyMigrationRuns() {
        var executed = 0
        val migrations = listOf(
            SettingsMigration(2, "第一次 2") { executed++ },
            SettingsMigration(2, "重复 2") { executed++ },
        )
        assertThrows(IllegalArgumentException::class.java) {
            runner.runPending(migrations)
        }
        assertEquals(0, executed)
        assertEquals(0, runner.currentVersion())
    }

    @Test fun failedCommitStopsLaterMigrationsAndReportsAppliedVersions() {
        var commitsAllowed = 1
        val failingMeta = object : SharedPreferences by metaPrefs {
            override fun edit(): SharedPreferences.Editor {
                val delegate = metaPrefs.edit()
                val editor = object : SharedPreferences.Editor by delegate {
                    override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                        delegate.putInt(key, value)
                        return this
                    }

                    override fun commit(): Boolean {
                        if (commitsAllowed > 0) {
                            commitsAllowed--
                            return delegate.commit()
                        }
                        return false
                    }
                }
                return editor
            }
        }
        val failingRunner = SettingsMigrationRunner(valuePrefs, failingMeta)
        val executed = mutableListOf<Int>()
        fun migration(version: Int) = SettingsMigration(version, "迁移 $version") { executed += version }

        val error = assertThrows(MigrationCommitException::class.java) {
            failingRunner.runPending(listOf(migration(1), migration(2), migration(3)))
        }
        assertEquals(2, error.failedVersion)
        assertEquals(listOf(1), error.appliedVersions)
        assertEquals(listOf(1, 2), executed)
        assertEquals(1, failingRunner.currentVersion())
        assertEquals(1, runner.currentVersion())
    }
}
