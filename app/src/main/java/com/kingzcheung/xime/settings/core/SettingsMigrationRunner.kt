package com.kingzcheung.xime.settings.core

import android.content.SharedPreferences

/** 一步版本化设置迁移：版本号从 1 起递增，[migrate] 只操作值存储。 */
data class SettingsMigration(
    val version: Int,
    val description: String,
    val migrate: (SharedPreferences) -> Unit,
) {
    init {
        require(version >= 1) { "迁移版本号必须从 1 起：$version" }
        require(description.isNotBlank()) { "迁移说明不能为空" }
    }
}

/** 一次 [SettingsMigrationRunner.runPending] 的结果。 */
data class MigrationRunResult(
    val appliedVersions: List<Int>,
    val currentVersion: Int,
)

/** 某步迁移执行后写入元数据失败。 */
class MigrationCommitException(
    val failedVersion: Int,
    val appliedVersions: List<Int>,
) : IllegalStateException("迁移版本 $failedVersion 写入元数据失败；本次已成功：$appliedVersions")

/**
 * 在值存储上按版本号顺序执行尚未执行的迁移，每步完成后立刻把版本号持久化到元数据存储。
 * 重复调用幂等：已执行过的版本不会再次执行。
 */
class SettingsMigrationRunner(
    private val valuePrefs: SharedPreferences,
    private val metaPrefs: SharedPreferences,
) {
    private val lock = Any()

    /** 当前已执行到的迁移版本号，未执行过任何迁移时为 0。 */
    fun currentVersion(): Int = synchronized(lock) { metaPrefs.getInt(KEY_CURRENT_VERSION, 0) }

    fun runPending(migrations: Collection<SettingsMigration>): MigrationRunResult = synchronized(lock) {
        val duplicates = migrations.groupBy { it.version }
            .filterValues { it.size > 1 }
            .keys
            .sorted()
        require(duplicates.isEmpty()) { "迁移版本号重复：$duplicates" }

        var current = metaPrefs.getInt(KEY_CURRENT_VERSION, 0)
        val applied = mutableListOf<Int>()
        for (migration in migrations.sortedBy { it.version }) {
            if (migration.version <= current) continue
            migration.migrate(valuePrefs)
            val committed = metaPrefs.edit().putInt(KEY_CURRENT_VERSION, migration.version).commit()
            if (!committed) throw MigrationCommitException(migration.version, applied.toList())
            applied += migration.version
            current = migration.version
        }
        MigrationRunResult(appliedVersions = applied.toList(), currentVersion = current)
    }

    private companion object {
        const val KEY_CURRENT_VERSION = "settings_migration_version"
    }
}
