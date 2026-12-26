package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.settings.core.DefaultRule
import com.kingzcheung.xime.settings.core.SettingCodecs
import com.kingzcheung.xime.settings.core.SettingSpec
import com.kingzcheung.xime.settings.core.SettingStore
import com.kingzcheung.xime.settings.core.SettingsMigrationRunner
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.SoftBlueTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 第 3 单：设备首启推荐与用户显式设置分开、读取无写盘副作用、一次性迁移收进版本化迁移器。
 * 测试直接用独立运行器在主设置文件和元数据文件上跑 [AppSettingsMigrations.migrations]。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppSettingsMigrationsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var prefs: SharedPreferences
    private lateinit var metaPrefs: SharedPreferences
    private lateinit var runner: SettingsMigrationRunner

    @Before fun setUp() {
        prefs = app.getSharedPreferences(SettingStore.VALUE_PREFS_NAME, Context.MODE_PRIVATE)
        metaPrefs = app.getSharedPreferences(SettingStore.META_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
        runner = SettingsMigrationRunner(prefs, metaPrefs)
    }

    @After fun tearDown() {
        // 同进程其他 Robolectric 测试共用主设置文件：清掉本类写入的推荐键与迁移状态。
        prefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
    }

    private fun runMigrations() = runner.runPending(AppSettingsMigrations.migrations(app))

    @Test fun deleteSkipsAssociationLegacyKeyIsReadWithoutWritingThenMigrated() {
        prefs.edit().putBoolean(SettingsPreferences.KEY_CLEAR_SWIPE_SKIPS_ASSOCIATION, true).commit()

        // 迁移前纯读取：识别旧键但不删旧键、不写新键
        assertTrue(SettingsPreferences.isDeleteSkipsAssociation(app))
        assertTrue(prefs.contains(SettingsPreferences.KEY_CLEAR_SWIPE_SKIPS_ASSOCIATION))
        assertFalse(prefs.contains(SettingsPreferences.KEY_DELETE_SKIPS_ASSOCIATION))

        val first = runMigrations()
        assertEquals(listOf(1, 2, 3, 4, 5), first.appliedVersions)
        assertFalse(prefs.contains(SettingsPreferences.KEY_CLEAR_SWIPE_SKIPS_ASSOCIATION))
        assertTrue(prefs.getBoolean(SettingsPreferences.KEY_DELETE_SKIPS_ASSOCIATION, false))
        assertTrue(SettingsPreferences.isDeleteSkipsAssociation(app))

        // 幂等：再跑一遍不会重复执行
        val second = runMigrations()
        assertTrue(second.appliedVersions.isEmpty())
        assertTrue(SettingsPreferences.isDeleteSkipsAssociation(app))
    }

    @Test fun deleteSkipsAssociationLegacyOffDoesNotCreateNewKey() {
        prefs.edit().putBoolean(SettingsPreferences.KEY_CLEAR_SWIPE_SKIPS_ASSOCIATION, false).commit()

        assertFalse(SettingsPreferences.isDeleteSkipsAssociation(app))
        assertFalse(prefs.contains(SettingsPreferences.KEY_DELETE_SKIPS_ASSOCIATION))

        runMigrations()
        assertFalse(prefs.contains(SettingsPreferences.KEY_CLEAR_SWIPE_SKIPS_ASSOCIATION))
        assertFalse(prefs.contains(SettingsPreferences.KEY_DELETE_SKIPS_ASSOCIATION))
        assertFalse(SettingsPreferences.isDeleteSkipsAssociation(app))
    }

    @Test fun legacyOpacityIsReadWithoutSplittingThenMigrated() {
        val landscape = true
        val legacyKey = SettingsPreferences.keyboardOpacityKey(false, landscape)
        val floatingKey = SettingsPreferences.keyboardOpacityKey(true, landscape)
        prefs.edit()
            .putFloat(legacyKey, 0.5f)
            .putBoolean("floating_mode_landscape", true)
            .commit()

        // 迁移前纯读取：按拆分后的归属计算，不落盘
        assertEquals(0.5f, SettingsPreferences.getKeyboardOpacity(app, true, landscape), 0f)
        assertEquals(1f, SettingsPreferences.getKeyboardOpacity(app, false, landscape), 0f)
        assertFalse(prefs.contains(floatingKey))
        assertFalse(prefs.contains(SettingsPreferences.keyboardOpacityKey(true, false)))

        runMigrations()
        assertTrue(prefs.contains(floatingKey))
        assertEquals(0.5f, prefs.getFloat(floatingKey, -1f), 0f)
        assertEquals(1f, prefs.getFloat(legacyKey, -1f), 0f)
        assertEquals(0.5f, SettingsPreferences.getKeyboardOpacity(app, true, landscape), 0f)
        assertEquals(1f, SettingsPreferences.getKeyboardOpacity(app, false, landscape), 0f)
    }

    @Test fun removedThemeFallsBackWithoutRewritingStoredChoice() {
        prefs.edit().putString("keyboard_theme", "858AdvanceColor").commit()

        assertEquals(SoftBlueTheme.ID, SettingsPreferences.getKeyboardTheme(app))
        assertEquals("858AdvanceColor", prefs.getString("keyboard_theme", null))
    }

    @Test fun reverseSymbolSwipeRecommendationIsPinnedWithoutWritingUserKey() {
        runMigrations()
        val recommendedKey = DeviceRecommendations.key(KeyboardInputPreferences.REVERSE_SYMBOL_SWIPE_KEY)
        assertTrue(prefs.contains(recommendedKey))
        assertFalse(prefs.contains(KeyboardInputPreferences.REVERSE_SYMBOL_SWIPE_KEY))
        val pinned = prefs.getBoolean(recommendedKey, false)
        assertEquals(pinned, KeyboardInputPreferences.read(app).reverseSymbolSwipe)

        // 推荐值固定后读取只看推荐键：翻转推荐键即翻转结果，不再按当前安装状态重算
        prefs.edit().putBoolean(recommendedKey, !pinned).commit()
        assertEquals(!pinned, KeyboardInputPreferences.read(app).reverseSymbolSwipe)
        assertFalse(prefs.contains(KeyboardInputPreferences.REVERSE_SYMBOL_SWIPE_KEY))

        // 用户显式选择写用户键，永远优先于推荐键
        prefs.edit().putBoolean(KeyboardInputPreferences.REVERSE_SYMBOL_SWIPE_KEY, pinned).commit()
        assertEquals(pinned, KeyboardInputPreferences.read(app).reverseSymbolSwipe)
    }

    @Test fun legacyMigrationMarkersAreRespectedAndNotForcedAgain() {
        prefs.edit()
            .putBoolean("stt_use_local_reset_v1", true)
            .putBoolean(SettingsPreferences.KEY_STT_USE_LOCAL, false)
            .putBoolean("cyime_soft_blue_v1", true)
            .commit()

        runMigrations()

        // 做过旧迁移的老用户：手动关掉的本地模型不被 v4 强改回 true；v5 也不再补主题与深色键
        assertFalse(prefs.getBoolean(SettingsPreferences.KEY_STT_USE_LOCAL, true))
        assertFalse(prefs.contains("keyboard_theme"))
        assertFalse(prefs.contains("dark_mode"))
        assertTrue(prefs.getBoolean("stt_use_local_reset_v1", false))
        assertTrue(prefs.getBoolean("cyime_soft_blue_v1", false))
    }

    @Test fun unmarkedInstallRunsLegacySttAndThemeMigrationsOnce() {
        runMigrations()

        assertTrue(prefs.getBoolean(SettingsPreferences.KEY_STT_USE_LOCAL, false))
        assertTrue(prefs.getBoolean("stt_use_local_reset_v1", false))
        assertTrue(prefs.contains("keyboard_theme"))
        assertTrue(prefs.contains("dark_mode"))
        assertTrue(prefs.getBoolean("cyime_soft_blue_v1", false))

        // 用户之后手动关闭本地模型，再次启动不会再被强改回来
        SettingsPreferences.setSttUseLocal(app, false)
        runMigrations()
        assertFalse(prefs.getBoolean(SettingsPreferences.KEY_STT_USE_LOCAL, true))
    }

    @Test fun unknownFirstInstallVersionTakesExistingDefaultBranch() {
        val store = SettingStore(app, prefs, metaPrefs) { 300L }
        val spec = SettingSpec(
            "versioned_feature", SettingCodecs.boolean,
            DefaultRule.byFirstInstallVersion(cutoffVersionCode = 100, freshValue = false, existingValue = true),
        )

        store.recordFirstInstallVersionIfAbsent(-1L)
        assertEquals(-1L, store.firstInstallVersionCode())
        assertEquals(true, store.resolve(spec).value)
    }

    @Test fun firstInstallVersionIsRecordedOnlyForFreshOrUnknownInstall() {
        val store = SettingStore(app, prefs, metaPrefs) { 300L }
        val packageName = app.packageName
        val shadowPackageManager = shadowOf(app.packageManager)

        fun installTimes(firstInstallTime: Long, lastUpdateTime: Long) = shadowPackageManager.installPackage(
            PackageInfo().apply {
                this.packageName = packageName
                this.firstInstallTime = firstInstallTime
                this.lastUpdateTime = lastUpdateTime
            })

        // 升级安装（首装时间 != 最后更新时间）：不知道首装版本，记 -1 保守走旧默认
        metaPrefs.edit().clear().commit()
        installTimes(firstInstallTime = 1_000L, lastUpdateTime = 2_000L)
        AppSettingsMigrations.recordFirstInstallVersionIfNeeded(app, store)
        assertEquals(-1L, store.firstInstallVersionCode())

        // 读不到安装信息（包名不存在）：同样记 -1
        metaPrefs.edit().clear().commit()
        val unknownPackage = object : ContextWrapper(app) {
            override fun getPackageName(): String = "com.sss.cfime.missing"
        }
        AppSettingsMigrations.recordFirstInstallVersionIfNeeded(unknownPackage, store)
        assertEquals(-1L, store.firstInstallVersionCode())

        // 全新安装（首装时间 == 最后更新时间）：记当前版本号
        metaPrefs.edit().clear().commit()
        installTimes(firstInstallTime = 1_000L, lastUpdateTime = 1_000L)
        AppSettingsMigrations.recordFirstInstallVersionIfNeeded(app, store)
        assertEquals(BuildConfig.VERSION_CODE.toLong(), store.firstInstallVersionCode())
    }

    @Test fun deviceRecommendationAppliesUntilUserChoosesAndUserWinsAfterwards() {
        // 什么都没存时的原默认不变
        assertTrue(KeyEffectPreferences.highlightEnabled(prefs))
        assertFalse(KeyEffectPreferences.glowEnabled(prefs))
        assertFalse(KeyEffectPreferences.animationEnabled(prefs))
        assertTrue(SettingsPreferences.isSingleAssociationMode(app))

        prefs.edit()
            .putBoolean(DeviceRecommendations.key(KeyEffectPreferences.HIGHLIGHT), false)
            .putBoolean(DeviceRecommendations.key(KeyEffectPreferences.GLOW), true)
            .putBoolean(DeviceRecommendations.key(SettingsPreferences.KEY_ASSOCIATION_SINGLE_MODE), false)
            .commit()

        // 用户键没写时读推荐值；动画自己的推荐键没写时仍跟随炫光的推荐值
        assertFalse(KeyEffectPreferences.highlightEnabled(prefs))
        assertTrue(KeyEffectPreferences.glowEnabled(prefs))
        assertTrue(KeyEffectPreferences.animationEnabled(prefs))
        assertFalse(SettingsPreferences.isSingleAssociationMode(app))

        // 用户显式选择写的是用户键，优先于推荐值
        prefs.edit()
            .putBoolean(KeyEffectPreferences.HIGHLIGHT, true)
            .putBoolean(KeyEffectPreferences.GLOW, false)
            .putBoolean(KeyEffectPreferences.ANIMATION, false)
            .commit()
        SettingsPreferences.setAssociationSingleMode(app, true)
        assertTrue(KeyEffectPreferences.highlightEnabled(prefs))
        assertFalse(KeyEffectPreferences.glowEnabled(prefs))
        assertFalse(KeyEffectPreferences.animationEnabled(prefs))
        assertTrue(SettingsPreferences.isSingleAssociationMode(app))
        assertTrue(prefs.getBoolean(KeyEffectPreferences.HIGHLIGHT, false))
    }
}
