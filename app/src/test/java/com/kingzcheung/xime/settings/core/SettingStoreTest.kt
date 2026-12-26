package com.kingzcheung.xime.settings.core

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.platform.DirectBoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingStoreTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var valuePrefs: SharedPreferences
    private lateinit var metaPrefs: SharedPreferences
    private lateinit var store: SettingStore

    @Before fun setUp() {
        valuePrefs = app.getSharedPreferences("settings_core_store_values_test", Context.MODE_PRIVATE)
        metaPrefs = app.getSharedPreferences("settings_core_store_meta_test", Context.MODE_PRIVATE)
        valuePrefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
        store = SettingStore(app, valuePrefs, metaPrefs) { 300L }
    }

    @Test fun cleanStoreResolvesFactoryDefault() {
        val spec = SettingSpec("enabled", SettingCodecs.boolean, DefaultRule.Fixed(false))
        val resolved = store.resolve(spec)
        assertEquals(false, resolved.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, resolved.origin)
        assertEquals(SettingScope.Global, resolved.sourceScope)
        assertFalse(store.isExplicit(spec))
        assertTrue(valuePrefs.all.isEmpty())
    }

    @Test fun explicitFalseWithOldDefaultWinsOverNewTrueDefault() {
        val oldSpec = SettingSpec("explicit_false", SettingCodecs.boolean, DefaultRule.Fixed(false))
        assertEquals(false, store.resolve(oldSpec).value)

        store.setByUser(oldSpec, false)
        val newSpec = SettingSpec("explicit_false", SettingCodecs.boolean, DefaultRule.Fixed(true))
        val resolved = store.resolve(newSpec)
        assertEquals(false, resolved.value)
        assertEquals(SettingOrigin.EXPLICIT_USER, resolved.origin)
        assertTrue(store.isExplicit(newSpec))

        val untouchedOld = SettingSpec("untouched_default", SettingCodecs.boolean, DefaultRule.Fixed(false))
        assertEquals(false, store.resolve(untouchedOld).value)
        val untouchedNew = SettingSpec("untouched_default", SettingCodecs.boolean, DefaultRule.Fixed(true))
        val afterDefaultChange = store.resolve(untouchedNew)
        assertEquals(true, afterDefaultChange.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, afterDefaultChange.origin)
    }

    @Test fun firstInstallVersionSplitsFreshAndExistingDefaults() {
        val rule = DefaultRule.byFirstInstallVersion(cutoffVersionCode = 200, freshValue = false, existingValue = true)
        fun spec() = SettingSpec("versioned_feature", SettingCodecs.boolean, rule)

        // 未记录首次安装版本：保守按旧装默认；解析是纯读取，元数据里仍不写入首次安装版本
        val unrecorded = store.resolve(spec())
        assertEquals(true, unrecorded.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, unrecorded.origin)
        assertTrue(metaPrefs.all.isEmpty())
        assertNull(store.firstInstallVersionCode())

        store.recordFirstInstallVersionIfAbsent(100)
        assertEquals(100L, store.firstInstallVersionCode())
        assertEquals(true, store.resolve(spec()).value)

        // 已有记录后不会被覆盖
        store.recordFirstInstallVersionIfAbsent(200)
        assertEquals(100L, store.firstInstallVersionCode())

        metaPrefs.edit().clear().commit()
        store.recordFirstInstallVersionIfAbsent(200)
        assertEquals(200L, store.firstInstallVersionCode())
        val fresh = store.resolve(spec())
        assertEquals(false, fresh.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, fresh.origin)

        store.recordFirstInstallVersionIfAbsent(999)
        assertEquals(200L, store.firstInstallVersionCode())
    }

    @Test fun legacyStoredValueIsProtectedAndNotExplicitUntilUserSetsIt() {
        valuePrefs.edit().putBoolean("legacy_flag", false).commit()
        val oldDefaultSpec = SettingSpec("legacy_flag", SettingCodecs.boolean, DefaultRule.Fixed(false))
        val legacy = store.resolve(oldDefaultSpec)
        assertEquals(false, legacy.value)
        assertEquals(SettingOrigin.LEGACY_STORED, legacy.origin)
        assertFalse(store.isExplicit(oldDefaultSpec))

        val newDefaultSpec = SettingSpec("legacy_flag", SettingCodecs.boolean, DefaultRule.Fixed(true))
        val afterNewDefault = store.resolve(newDefaultSpec)
        assertEquals(false, afterNewDefault.value)
        assertEquals(SettingOrigin.LEGACY_STORED, afterNewDefault.origin)
        assertFalse(store.isExplicit(newDefaultSpec))

        store.setByUser(newDefaultSpec, false)
        val explicit = store.resolve(newDefaultSpec)
        assertEquals(false, explicit.value)
        assertEquals(SettingOrigin.EXPLICIT_USER, explicit.origin)
        assertTrue(store.isExplicit(newDefaultSpec))
    }

    @Test fun narrowMockContextMissingMetaPrefsFallsBackToEmptyPreferences() {
        // 只给主设置文件打桩的旧式测试上下文：元数据文件返回 null，不应抛异常。
        valuePrefs.edit().putBoolean("mock_flag", true).commit()
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.getSharedPreferences(any(), any())).thenAnswer { invocation ->
            if (invocation.getArgument<String>(0) == SettingStore.VALUE_PREFS_NAME) valuePrefs else null
        }

        val store = SettingStore.create(context)
        val spec = SettingSpec("mock_flag", SettingCodecs.boolean, DefaultRule.Fixed(false))
        val resolved = store.resolve(spec)
        assertTrue(resolved.value)
        assertEquals(SettingOrigin.LEGACY_STORED, resolved.origin)
        assertFalse(store.isExplicit(spec))
        assertSame(DirectBoot.lockedEmptyPreferences, SettingStore.metaPrefsFor(context))
    }

    @Test fun readOnlyQueriesHaveNoSideEffectsAndNormalizeDoesNotRewriteStorage() {
        valuePrefs.edit()
            .putInt("volume", 500)
            .putBoolean("stored_flag", true)
            .putString("old_key", "old")
            .commit()
        val volumeSpec = SettingSpec(
            key = "volume",
            codec = SettingCodecs.int,
            defaultRule = DefaultRule.Fixed(0),
            normalize = { it.coerceIn(0, 100) },
        )
        val legacySpec = SettingSpec(
            key = "new_key",
            codec = SettingCodecs.nonEmptyString,
            defaultRule = DefaultRule.Fixed("default"),
            legacyValue = { prefs -> prefs.getString("old_key", null) },
        )
        val storedFlagSpec = SettingSpec("stored_flag", SettingCodecs.boolean, DefaultRule.Fixed(false))
        val unsetSpec = SettingSpec("unset_key", SettingCodecs.int, DefaultRule.Fixed(7))

        val beforeValues = HashMap(valuePrefs.all)
        val beforeMeta = HashMap(metaPrefs.all)

        val volume = store.resolve(volumeSpec)
        assertEquals(100, volume.value)
        assertEquals(SettingOrigin.LEGACY_STORED, volume.origin)
        assertEquals(SettingScope.Global, volume.sourceScope)

        val legacy = store.resolve(legacySpec)
        assertEquals("old", legacy.value)
        assertEquals(SettingOrigin.LEGACY_STORED, legacy.origin)

        val storedFlag = store.resolve(storedFlagSpec)
        assertEquals(true, storedFlag.value)
        assertEquals(SettingOrigin.LEGACY_STORED, storedFlag.origin)

        val unset = store.resolve(unsetSpec)
        assertEquals(7, unset.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, unset.origin)
        assertEquals(SettingScope.Global, unset.sourceScope)

        assertFalse(store.isExplicit(unsetSpec))
        assertNull(store.firstInstallVersionCode())

        assertEquals(beforeValues, valuePrefs.all)
        assertEquals(beforeMeta, metaPrefs.all)
        assertEquals(500, valuePrefs.getInt("volume", 0))
        assertFalse(valuePrefs.contains("new_key"))
        assertEquals("old", valuePrefs.getString("old_key", null))
    }

    @Test fun setByUserWritesOnlyTargetScopeKeyAndScopesFallBackInOrder() {
        valuePrefs.edit().putString("unrelated", "keep").commit()
        val spec = SettingSpec(
            key = "scoped_feature",
            codec = SettingCodecs.boolean,
            defaultRule = DefaultRule.Fixed(false),
            fallbackScopes = listOf(SettingScope.Global),
        )
        val layout26 = SettingScope.Named("layout", "26")
        val layout27 = SettingScope.Named("layout", "27")
        val globalKey = spec.storageKey(SettingScope.Global)
        val layout26Key = spec.storageKey(layout26)
        val keysBefore = valuePrefs.all.keys.toSet()

        store.setByUser(spec, true)
        assertEquals(keysBefore + globalKey, valuePrefs.all.keys.toSet())
        assertEquals("keep", valuePrefs.getString("unrelated", null))
        assertTrue(store.isExplicit(spec, SettingScope.Global))
        assertEquals(setOf(globalKey), metaPrefs.getStringSet("explicit_user_keys", emptySet()))

        val inLayout26BeforeOverride = store.resolve(spec, layout26)
        assertEquals(true, inLayout26BeforeOverride.value)
        assertEquals(SettingScope.Global, inLayout26BeforeOverride.sourceScope)
        assertFalse(store.isExplicit(spec, layout26))

        store.setByUser(spec, false, layout26)
        assertEquals(keysBefore + globalKey + layout26Key, valuePrefs.all.keys.toSet())
        assertEquals("keep", valuePrefs.getString("unrelated", null))
        assertEquals(setOf(globalKey, layout26Key), metaPrefs.getStringSet("explicit_user_keys", emptySet()))

        val inLayout26 = store.resolve(spec, layout26)
        assertEquals(false, inLayout26.value)
        assertEquals(SettingOrigin.EXPLICIT_USER, inLayout26.origin)
        assertEquals(layout26, inLayout26.sourceScope)

        val inLayout27 = store.resolve(spec, layout27)
        assertEquals(true, inLayout27.value)
        assertEquals(SettingOrigin.EXPLICIT_USER, inLayout27.origin)
        assertEquals(SettingScope.Global, inLayout27.sourceScope)

        store.reset(spec, layout26)
        assertFalse(valuePrefs.contains(layout26Key))
        assertFalse(store.isExplicit(spec, layout26))
        assertEquals("keep", valuePrefs.getString("unrelated", null))
        val afterLayoutReset = store.resolve(spec, layout26)
        assertEquals(true, afterLayoutReset.value)
        assertEquals(SettingScope.Global, afterLayoutReset.sourceScope)
        assertEquals(setOf(globalKey), metaPrefs.getStringSet("explicit_user_keys", emptySet()))

        store.reset(spec)
        assertFalse(valuePrefs.contains(globalKey))
        assertFalse(store.isExplicit(spec))
        val afterGlobalReset = store.resolve(spec)
        assertEquals(false, afterGlobalReset.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, afterGlobalReset.origin)
        assertEquals(SettingScope.Global, afterGlobalReset.sourceScope)
        assertEquals(keysBefore, valuePrefs.all.keys.toSet())
        assertEquals("keep", valuePrefs.getString("unrelated", null))
        assertEquals(emptySet<String>(), metaPrefs.getStringSet("explicit_user_keys", emptySet()))
    }

    @Test fun legacyReaderIsOnlyUsedUntilCanonicalValueIsSet() {
        valuePrefs.edit().putString("old_setting_key", "old").commit()
        var legacyCalls = 0
        val spec = SettingSpec(
            key = "canonical_key",
            codec = SettingCodecs.nonEmptyString,
            defaultRule = DefaultRule.Fixed("default"),
            legacyValue = { prefs ->
                legacyCalls++
                prefs.getString("old_setting_key", null)
            },
        )

        val fromLegacy = store.resolve(spec)
        assertEquals("old", fromLegacy.value)
        assertEquals(SettingOrigin.LEGACY_STORED, fromLegacy.origin)
        assertEquals(1, legacyCalls)
        assertFalse(valuePrefs.contains("canonical_key"))
        assertEquals("old", valuePrefs.getString("old_setting_key", null))
        assertTrue(metaPrefs.all.isEmpty())

        store.setByUser(spec, "new")
        val explicit = store.resolve(spec)
        assertEquals("new", explicit.value)
        assertEquals(SettingOrigin.EXPLICIT_USER, explicit.origin)
        assertEquals(1, legacyCalls)
        assertEquals("old", valuePrefs.getString("old_setting_key", null))

        store.resolve(spec)
        assertEquals(1, legacyCalls)
    }

    @Test fun isExplicitBecomesFalseWhenValueKeyIsRemovedExternally() {
        val spec = SettingSpec("externally_removed", SettingCodecs.boolean, DefaultRule.Fixed(false))
        store.setByUser(spec, true)
        assertTrue(store.isExplicit(spec))

        valuePrefs.edit().remove(spec.storageKey(SettingScope.Global)).commit()
        assertFalse(store.isExplicit(spec))
        val resolved = store.resolve(spec)
        assertEquals(false, resolved.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, resolved.origin)
    }

    @Test fun setByUserNormalizesBeforeWriting() {
        val spec = SettingSpec(
            key = "normalized_volume",
            codec = SettingCodecs.int,
            defaultRule = DefaultRule.Fixed(0),
            normalize = { it.coerceIn(0, 100) },
        )
        store.setByUser(spec, 500)
        assertEquals(100, valuePrefs.getInt("normalized_volume", -1))
        assertEquals(100, store.resolve(spec).value)
    }

    @Test fun recommendationAppliesAfterLegacyButBeforeDefaultWithoutWriting() {
        var versionCalls = 0
        val versioned = SettingStore(app, valuePrefs, metaPrefs) { versionCalls++; 300L }
        var seenPrefs: SharedPreferences? = null
        var seenContext: DefaultContext? = null
        val spec = SettingSpec(
            key = "recommended_flag",
            codec = SettingCodecs.boolean,
            defaultRule = DefaultRule.Fixed(true),
            legacyValue = { prefs ->
                if (prefs.contains("recommended_flag_old")) prefs.getBoolean("recommended_flag_old", false) else null
            },
            recommendationValue = { prefs, context ->
                seenPrefs = prefs
                seenContext = context
                if (prefs.contains("device_recommended_recommended_flag")) {
                    prefs.getBoolean("device_recommended_recommended_flag", true)
                } else {
                    null
                }
            },
        )
        val beforeMeta = HashMap(metaPrefs.all)

        // 推荐键不存在：不误标 RECOMMENDATION，走固定默认
        val factory = versioned.resolve(spec)
        assertEquals(true, factory.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, factory.origin)
        assertEquals(1, versionCalls)
        assertSame(valuePrefs, seenPrefs)
        assertEquals(300L, seenContext?.currentVersionCode)
        assertEquals(SettingScope.Global, seenContext?.scope)
        assertFalse(valuePrefs.contains("recommended_flag"))

        // 推荐键存在：推荐值在固定默认之前生效，标记 RECOMMENDATION
        valuePrefs.edit().putBoolean("device_recommended_recommended_flag", false).commit()
        val recommended = versioned.resolve(spec)
        assertEquals(false, recommended.value)
        assertEquals(SettingOrigin.RECOMMENDATION, recommended.origin)
        assertEquals(SettingScope.Global, recommended.sourceScope)

        // 旧键回退比推荐更优先，且到旧键为止不构造 DefaultContext
        valuePrefs.edit().putBoolean("recommended_flag_old", true).commit()
        versionCalls = 0
        val legacy = versioned.resolve(spec)
        assertEquals(true, legacy.value)
        assertEquals(SettingOrigin.LEGACY_STORED, legacy.origin)
        assertEquals(0, versionCalls)

        // 用户值存储键最优先；命中存储时不构造 DefaultContext（纯读，开销不变）
        valuePrefs.edit().putBoolean("recommended_flag", false).commit()
        versionCalls = 0
        val stored = versioned.resolve(spec)
        assertEquals(false, stored.value)
        assertEquals(SettingOrigin.LEGACY_STORED, stored.origin)
        assertEquals(0, versionCalls)

        // 整个推荐/旧键/默认过程不写盘：值文件只有测试自己写的三个键，元数据文件没动
        assertEquals(
            setOf("device_recommended_recommended_flag", "recommended_flag_old", "recommended_flag"),
            valuePrefs.all.keys,
        )
        assertEquals(beforeMeta, metaPrefs.all)
    }

    @Test fun recommendationValueIsNormalized() {
        val store = SettingStore(app, valuePrefs, metaPrefs) { 300L }
        val spec = SettingSpec(
            key = "normalized_recommendation",
            codec = SettingCodecs.int,
            defaultRule = DefaultRule.Fixed(0),
            recommendationValue = { _, _ -> 500 },
            normalize = { it.coerceIn(0, 100) },
        )
        val resolved = store.resolve(spec)
        assertEquals(100, resolved.value)
        assertEquals(SettingOrigin.RECOMMENDATION, resolved.origin)
        assertTrue(valuePrefs.all.isEmpty())
    }

    @Test fun fixedDefaultWithoutRecommendationSkipsDefaultContext() {
        var versionCalls = 0
        val counting = SettingStore(app, valuePrefs, metaPrefs) { versionCalls++; 300L }
        val spec = SettingSpec("pure_fixed", SettingCodecs.boolean, DefaultRule.Fixed(true))

        // 纯固定默认快路径：固定默认 + 无推荐，干净存储下不构造 DefaultContext
        val resolved = counting.resolve(spec)
        assertEquals(true, resolved.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, resolved.origin)
        assertEquals(0, versionCalls)
        assertTrue(valuePrefs.all.isEmpty())
        assertTrue(metaPrefs.all.isEmpty())

        // 对比：带安装版本规则的默认仍需要 DefaultContext，会问一次版本提供方
        val versionedSpec = SettingSpec(
            "versioned_without_recommendation",
            SettingCodecs.boolean,
            DefaultRule.byFirstInstallVersion(cutoffVersionCode = 100, freshValue = true, existingValue = false),
        )
        counting.resolve(versionedSpec)
        assertEquals(1, versionCalls)
    }

    @Test fun storesSharingTheSameMetaPrefsKeepExplicitKeysUnderAlternatingAndConcurrentWrites() {
        // 两个独立实例共享同一对偏好文件：锁按元数据文件实例共享，读-改-写显式集合不互相覆盖
        val storeA = SettingStore(app, valuePrefs, metaPrefs) { 300L }
        val storeB = SettingStore(app, valuePrefs, metaPrefs) { 300L }
        val first = SettingSpec("shared_first", SettingCodecs.boolean, DefaultRule.Fixed(false))
        val second = SettingSpec("shared_second", SettingCodecs.boolean, DefaultRule.Fixed(false))

        // 连续交替 setByUser/reset：每一步都从上一次的结果接着来
        storeA.setByUser(first, true)
        storeB.setByUser(second, true)
        assertEquals(setOf("shared_first", "shared_second"), metaPrefs.getStringSet("explicit_user_keys", emptySet()))
        storeA.setByUser(first, false)
        assertEquals(setOf("shared_first", "shared_second"), metaPrefs.getStringSet("explicit_user_keys", emptySet()))
        storeB.reset(second)
        assertEquals(setOf("shared_first"), metaPrefs.getStringSet("explicit_user_keys", emptySet()))
        storeA.reset(first)
        assertEquals(emptySet<String>(), metaPrefs.getStringSet("explicit_user_keys", emptySet()))

        // 两个线程各写自己的键：共用锁保证谁也不会把对方刚写进去的显式键盖掉
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())
        val start = CountDownLatch(1)
        val rounds = 100
        val workers = listOf(
            thread { try { start.await(); repeat(rounds) { storeA.setByUser(first, true) } } catch (t: Throwable) { errors += t } },
            thread { try { start.await(); repeat(rounds) { storeB.setByUser(second, false) } } catch (t: Throwable) { errors += t } },
        )
        start.countDown()
        workers.forEach { it.join(5_000) }
        assertEquals(emptyList<Throwable>(), errors)
        assertEquals(setOf("shared_first", "shared_second"), metaPrefs.getStringSet("explicit_user_keys", emptySet()))
        assertTrue(storeA.isExplicit(first))
        assertTrue(storeB.isExplicit(second))
    }

    @Test fun namedScopeRejectsSeparatorsAndMapsSeparately() {
        assertThrows(IllegalArgumentException::class.java) { SettingScope.Named("", "1") }
        assertThrows(IllegalArgumentException::class.java) { SettingScope.Named("layout@x", "1") }
        assertThrows(IllegalArgumentException::class.java) { SettingScope.Named("layout", "1:2") }
        assertEquals("k", SettingScope.storageKey("k", SettingScope.Global))
        assertEquals("k@layout:26", SettingScope.storageKey("k", SettingScope.Named("layout", "26")))
        assertEquals(
            "k@lang:zh",
            SettingScope.storageKey("k", SettingScope.Named("lang", "zh")),
        )
    }
}
