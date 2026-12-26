package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.settings.core.SettingStore
import com.kingzcheung.xime.settings.core.SettingsMigration
import com.kingzcheung.xime.settings.core.SettingsMigrationRunner
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.util.FileLogger

/**
 * 启动时的统一版本化设置迁移入口。
 *
 * 一次性设置迁移都收在这里，按版本号升序各执行一次；执行到哪一步记在独立元数据文件
 * （[SettingStore.META_PREFS_NAME]）里，不混进主设置值文件。每步内部幂等并尊重旧迁移标记；
 * 迁移失败只记日志，绝不让应用启动崩溃。
 */
object AppSettingsMigrations {
    private const val TAG = "AppSettingsMigrations"

    /** 升级安装或读不到安装时间时的首次安装版本号：小于任何正常 cutoff，后续分流保守走旧默认。 */
    private const val UPGRADE_UNKNOWN_VERSION = -1L

    /**
     * 全部迁移：版本号固定 1..5，只增不改。每步的旧标记保护见各步说明。
     * 对外暴露为 internal，方便测试用独立存储逐条验证。
     */
    internal fun migrations(context: Context): List<SettingsMigration> = listOf(
        // 删字/滑动清空旧键「滑动清空时跳过联想」并入 delete_skips_association，并删旧键。
        // 与以前首次读取时的迁移等价，只落盘一次；新键已有用户值时不覆盖。
        SettingsMigration(1, "退格删字旧键 clear_swipe_skips_association 并入 delete_skips_association") { prefs ->
            val oldKey = SettingsPreferences.KEY_CLEAR_SWIPE_SKIPS_ASSOCIATION
            if (prefs.contains(oldKey)) {
                val oldOn = prefs.getBoolean(oldKey, false)
                val editor = prefs.edit().remove(oldKey)
                if (oldOn && !prefs.contains(SettingsPreferences.KEY_DELETE_SKIPS_ASSOCIATION)) {
                    editor.putBoolean(SettingsPreferences.KEY_DELETE_SKIPS_ASSOCIATION, true)
                }
                check(editor.commit()) { "无法迁移退格删字旧键" }
            }
        },
        // 旧版横竖屏各只有一份透明度（存着固定键里）：拆成固定、悬浮两份落盘，原函数内部幂等。
        SettingsMigration(2, "旧单值键盘透明度拆分到固定与悬浮") { prefs ->
            SettingsPreferences.splitLegacyKeyboardOpacity(prefs, isLandscape = false)
            SettingsPreferences.splitLegacyKeyboardOpacity(prefs, isLandscape = true)
        },
        // 固定角标滑动方向的推荐默认：只写 device_recommended_reverse_symbol_swipe，不写 reverse_symbol_swipe 用户键。
        // 用户键或推荐键已存在时跳过，幂等。固定后包更新导致 lastUpdateTime 变化不再翻转默认结果。
        SettingsMigration(3, "固定角标滑动方向推荐默认") { prefs ->
            val userKey = KeyboardInputPreferences.REVERSE_SYMBOL_SWIPE_KEY
            val recommendedKey = DeviceRecommendations.key(userKey)
            if (!prefs.contains(userKey) && !prefs.contains(recommendedKey)) {
                val recommended = KeyboardInputPreferences.freshInstallReverseSymbolSwipeDefault(context, prefs)
                check(prefs.edit().putBoolean(recommendedKey, recommended).commit()) { "无法固定角标滑动方向推荐默认" }
            }
        },
        // 原 1.15.7「使用本地模型」旧开关的一次性强推：函数内部看 stt_use_local_reset_v1，
        // 以前做过的老用户直接跳过，不会再次把用户关掉的 stt_use_local 强改回 true。
        SettingsMigration(4, "语音本地模型旧强推迁移（stt_use_local_reset_v1）") { _ ->
            SettingsPreferences.migrateSttUseLocalOnce(context)
        },
        // 原新装默认主题补全：函数内部看 cyime_soft_blue_v1，做过的老用户跳过，未做过的只补缺省键。
        SettingsMigration(5, "默认主题补全旧迁移（cyime_soft_blue_v1）") { _ ->
            SettingsPreferences.applyForkThemeDefaults(context)
        },
    )

    /**
     * 在解锁后的主设置文件上执行待执行的迁移，并记录首次安装版本号（供以后按首装版本分流默认值）。
     * 任何失败只记日志，不影响应用启动。
     */
    fun run(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching {
            val valuePrefs = SettingsPreferences.getPrefsPublic(appContext)
            // 迁移进度与首装版本记在独立元数据文件，与主值文件隔离。
            val metaPrefs = appContext.getSharedPreferences(SettingStore.META_PREFS_NAME, Context.MODE_PRIVATE)
            SettingsMigrationRunner(valuePrefs, metaPrefs).runPending(migrations(appContext))
            recordFirstInstallVersionIfNeeded(appContext, SettingStore.create(appContext))
        }.onFailure { FileLogger.e(TAG, "设置迁移失败", it) }
    }

    /**
     * 记录首次安装版本号：安卓只提供安装时间戳，没有首装 versionCode。
     * 只有未更新过的全新安装（`firstInstallTime == lastUpdateTime`）才记当前版本号；
     * 升级安装或读不到安装时间都记 `-1`，小于任何正常 cutoff，后续按键版本分流的默认走旧值分支。
     * 元数据里已有记录时绝不覆盖。
     */
    internal fun recordFirstInstallVersionIfNeeded(context: Context, store: SettingStore) {
        val versionCode = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (info.firstInstallTime == info.lastUpdateTime) BuildConfig.VERSION_CODE.toLong() else UPGRADE_UNKNOWN_VERSION
        }.getOrDefault(UPGRADE_UNKNOWN_VERSION)
        store.recordFirstInstallVersionIfAbsent(versionCode)
    }
}
