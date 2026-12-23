package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 旧版全局前缀（按 english:Boolean 共享）迁到 v2 作用域存储。
 * 这里直接用旧前缀字面量造数据，属于迁移测试允许出现旧前缀的位置。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LongPressBubbleMigrationTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)
    private val sep = '\u001E'

    private val customId = "custom_pinyin_" + "a".repeat(32)
    private val customLayoutsFile get() = File(app.filesDir, "custom-keyboard-layouts.json")

    private val qwertyZh get() = LongPressBubbleScope.Layout(InputLayout.QWERTY.id, false)
    private val qwertyEn get() = LongPressBubbleScope.Layout(InputLayout.QWERTY.id, true)
    private val fourteenZh get() = LongPressBubbleScope.Layout(InputLayout.MERGED14.id, false)
    private val seventeenZh get() = LongPressBubbleScope.Layout("qwerty_17", false)
    private val customZh get() = LongPressBubbleScope.Layout(customId, false)
    private val customEn get() = LongPressBubbleScope.Layout(customId, true)
    private val colemakZh get() = LongPressBubbleScope.Layout("pinyin_colemak", false)
    private val colemakEn get() = LongPressBubbleScope.Layout("pinyin_colemak", true)

    @Before fun clean() {
        prefs.edit().clear().commit()
        customLayoutsFile.delete()
    }

    @After fun cleanupFiles() {
        customLayoutsFile.delete()
    }

    private fun writeCustomLayout() {
        customLayoutsFile.writeText(
            """[{"formatVersion":4,"id":"$customId","name":"自建","rows":"q,w,e,r,t,y,u,i,o,p/a,s,d,f,g,h,j,k,l/z,x,c,v,b,n,m","redVowels":false,"redMoved":false,"source":"","widths":{}}]"""
        )
    }

    @Test fun `legacy global overrides are distributed to every layout that owns the key`() {
        writeCustomLayout()
        prefs.edit()
            .putString("long_press_bubble_zh:l", "二十六")
            .putString("long_press_bubble_zh:i", "")
            .putString("long_press_bubble_zh:we", "w${sep}e")
            .putString("long_press_bubble_actions_zh:u", "复制${sep}粘贴")
            .putString("long_press_bubble_en:l", "en-l")
            .putString("long_press_bubble_en:u", "")
            .putString("long_press_bubble_actions_en:l", "复制")
            .commit()

        KeysConfigHelper.loadConfig(app)

        // 旧 zh 分发到所有中文槽位里拥有该键的布局。
        assertEquals(listOf("二十六"), LongPressBubbleSymbols.load(app, qwertyZh)["l"])
        assertEquals(listOf("二十六"), LongPressBubbleSymbols.load(app, fourteenZh)["l"])
        assertEquals(listOf("二十六"), LongPressBubbleSymbols.load(app, seventeenZh)["l"])
        assertEquals(listOf("二十六"), LongPressBubbleSymbols.load(app, customZh)["l"])
        assertEquals(listOf("二十六"), LongPressBubbleSymbols.load(app, colemakZh)["l"])
        // 显式空列表保留成空列表，不是没有覆盖。
        assertTrue(LongPressBubbleSymbols.load(app, qwertyZh).containsKey("i"))
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.load(app, qwertyZh)["i"])
        // 合并键只分给真正拥有 we 的布局（17 键有，14 键是 qw/er 没有 we）。
        assertEquals(listOf("w", "e"), LongPressBubbleSymbols.load(app, seventeenZh)["we"])
        assertNull(LongPressBubbleSymbols.load(app, fourteenZh)["we"])
        // 删掉的动作项按拥有该键的布局分发。
        assertEquals(listOf("复制", "粘贴"), LongPressBubbleSymbols.loadDroppedActions(app, qwertyZh)["u"])
        assertNull(LongPressBubbleSymbols.loadDroppedActions(app, fourteenZh)["u"])

        // 旧 en 只进英文槽位，不进中文槽位。
        assertEquals(listOf("en-l"), LongPressBubbleSymbols.load(app, qwertyEn)["l"])
        assertEquals(listOf("en-l"), LongPressBubbleSymbols.load(app, customEn)["l"])
        assertEquals(listOf("en-l"), LongPressBubbleSymbols.load(app, colemakEn)["l"])
        assertTrue(LongPressBubbleSymbols.load(app, qwertyEn).containsKey("u"))
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.load(app, qwertyEn)["u"])
        assertEquals(listOf("复制"), LongPressBubbleSymbols.loadDroppedActions(app, qwertyEn)["l"])
        assertNull(LongPressBubbleSymbols.load(app, qwertyEn)["i"])

        // 迁移后的数据能正常通过配置层和编辑面板读取。
        assertEquals(listOf("二十六"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "l"))

        // 旧前缀全部清掉，并写好迁移版本标记。
        assertTrue(prefs.all.keys.none { key ->
            key.startsWith("long_press_bubble_zh:") || key.startsWith("long_press_bubble_en:") ||
                key.startsWith("long_press_bubble_actions_zh:") || key.startsWith("long_press_bubble_actions_en:") ||
                key.startsWith("t9_long_press_letters:") || key.startsWith("t9_long_press_extras:")
        })
        assertEquals(LongPressBubbleSymbols.MIGRATION_VERSION,
            prefs.getString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, null))
    }

    @Test fun `legacy t9 letters and extras migrate keeping null and empty`() {
        prefs.edit()
            .putString("t9_long_press_letters:2", "A${sep}B")
            .putString("t9_long_press_letters:3", "")
            .putString("t9_long_press_extras:2", "①${sep}②")
            .commit()

        KeysConfigHelper.loadConfig(app)

        assertEquals(listOf("A", "B"), T9LongPressBubble.bottomItems(app, "2"))
        assertEquals(listOf("①", "②"), T9LongPressBubble.extras(app, "2"))
        // 空列表（删空底部一行）和没覆盖过（null）保持区别。
        assertEquals(emptyList<String>(), T9LongPressBubble.bottomItems(app, "3"))
        assertNull(T9LongPressBubble.bottomItems(app, "4"))
        assertNull(T9LongPressBubble.extras(app, "4"))
        val cells = T9LongPressBubble.cells(app, "2", listOf("a", "b", "c"))
        assertEquals(listOf("①", "②"), cells.extras)
        assertEquals(listOf("A", "B"), cells.bottomItems)

        assertNull(prefs.getString("t9_long_press_letters:2", null))
        assertNull(prefs.getString("t9_long_press_letters:3", null))
        assertNull(prefs.getString("t9_long_press_extras:2", null))
        assertEquals(LongPressBubbleSymbols.MIGRATION_VERSION,
            prefs.getString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, null))
    }

    @Test fun `migration is idempotent and old prefixes are ignored afterwards`() {
        prefs.edit().putString("long_press_bubble_zh:u", "旧").commit()
        KeysConfigHelper.loadConfig(app)
        assertEquals(listOf("旧"), LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        assertEquals(LongPressBubbleSymbols.MIGRATION_VERSION,
            prefs.getString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, null))

        // 即便以后旧前缀又出现了（旧版本写回、备份恢复等），迁移已完成就不再读它，也不会再改 v2。
        prefs.edit().putString("long_press_bubble_zh:u", "后来又出现").commit()
        KeysConfigHelper.loadConfig(app)
        assertEquals(listOf("旧"), LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        assertEquals(listOf("旧"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))

        // 重复加载不重复分发、不改结果。
        KeysConfigHelper.loadConfig(app)
        assertEquals(listOf("旧"), LongPressBubbleSymbols.load(app, qwertyZh)["u"])
    }

    @Test fun `failed verification keeps legacy data and leaves the marker unset`() {
        prefs.edit()
            .putString("long_press_bubble_zh:u", "旧")
            .putString("long_press_bubble_actions_zh:u", "复制")
            .commit()
        val targets = mapOf(qwertyZh to setOf("u"), qwertyEn to setOf("u"))

        assertFalse(LongPressBubbleMigration.migrate(app, targets) { _ -> false })

        // 旧数据还在，标记没写；下次加载可以重试。
        assertEquals("旧", prefs.getString("long_press_bubble_zh:u", null))
        assertEquals("复制", prefs.getString("long_press_bubble_actions_zh:u", null))
        assertNull(prefs.getString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, null))

        // 重试（上次已写入一部分新记录也能幂等覆盖）成功后才清旧数据并写标记。
        assertTrue(LongPressBubbleMigration.migrate(app, targets))
        assertNull(prefs.getString("long_press_bubble_zh:u", null))
        assertNull(prefs.getString("long_press_bubble_actions_zh:u", null))
        assertEquals(LongPressBubbleSymbols.MIGRATION_VERSION,
            prefs.getString(LongPressBubbleSymbols.MIGRATION_VERSION_KEY, null))
        assertEquals(listOf("旧"), LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        assertEquals(listOf("复制"), LongPressBubbleSymbols.loadDroppedActions(app, qwertyZh)["u"])
    }
}
