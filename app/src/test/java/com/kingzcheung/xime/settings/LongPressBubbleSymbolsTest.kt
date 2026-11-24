package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 长按气泡的「编辑」（用户 11-24）：保存、删到 0 行、同步到另一种语言、恢复默认。
 * 存的是覆盖（[LongPressBubbleSymbols]），读配置时并进这一键的 long_press.values（[KeysConfigHelper.withLongPressBubbles]）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LongPressBubbleSymbolsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)

    // xime.yaml 里 u 的长按候选。
    private val assetU = listOf("u", "U", "ū", "ú", "ǔ", "ù", "û", "ü")
    private val assetI = listOf("i", "I", "ī", "í", "ǐ", "ì", "î", "ï")

    @Before fun clean() {
        prefs.edit().clear().commit()
        KeysConfigHelper.loadConfig(app)
    }

    @Test fun `saving a list replaces the items of that bubble`() {
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts("u", false))
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, listOf("ā", "á", "ǎ"))
        // 重新读配置（键盘上立刻生效的那一步）之后这一键就是新列表。
        assertEquals(listOf("ā", "á", "ǎ"), KeysConfigHelper.longPressBubbleTexts("u", false))
        assertEquals(listOf("ā", "á", "ǎ"), KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.map { it.label })
        // 保存的每一项都是上屏文本：label 和 value 同一个值。
        assertEquals(listOf("ā", "á", "ǎ"), KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.map { it.value })
        assertTrue(KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.all { it.action == GestureAction.COMMIT })
        // 别的键、另一种语言都不动。
        assertEquals(assetI, KeysConfigHelper.longPressBubbleTexts("i", false))
        assertNull(LongPressBubbleSymbols.load(app, true)["u"])
    }

    @Test fun `an empty list takes the bubble away`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, emptyList())
        // 存的是「显式空列表」，不是「没有覆盖」：这一键有覆盖，值是空的。
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.load(app, false)["u"])
        assertEquals(emptyList<String>(), KeysConfigHelper.longPressBubbleTexts("u", false))
        assertTrue(KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.isEmpty())
        // 键盘按 values 出气泡：空了就不出（KeyboardLayout 的 longPressLabels 用 ifEmpty 退回 null）。
        assertNull(KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values
            .map { it.label }.filter { it.isNotEmpty() }.ifEmpty { null })
        // 别的键照旧。
        assertEquals(assetI, KeysConfigHelper.longPressBubbleTexts("i", false))
    }

    @Test fun `chinese and english keep their own lists`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, listOf("中"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", true, listOf("en"))
        assertEquals(listOf("中"), KeysConfigHelper.longPressBubbleTexts("u", false))
        assertEquals(listOf("en"), KeysConfigHelper.longPressBubbleTexts("u", true))
        // 只清中文那一套，英文还在。
        KeysConfigHelper.resetAllLongPressBubbleTexts(app, false)
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts("u", false))
        assertEquals(listOf("en"), KeysConfigHelper.longPressBubbleTexts("u", true))
    }

    @Test fun `syncing one key changes the same key of the other language`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, listOf("x", "y"))
        KeysConfigHelper.saveLongPressBubbleTextsTo(app, "u", false, listOf("x", "y"))
        assertEquals(listOf("x", "y"), KeysConfigHelper.longPressBubbleTexts("u", true))
        // 中文这一边自己不变。
        assertEquals(listOf("x", "y"), KeysConfigHelper.longPressBubbleTexts("u", false))
        // 别的键没有跟着变。
        assertNull(LongPressBubbleSymbols.load(app, true)["i"])
    }

    @Test fun `syncing every key copies the whole set`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, listOf("x"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, "i", false, emptyList())
        KeysConfigHelper.syncAllLongPressBubbleTexts(app, false)
        assertEquals(listOf("x"), KeysConfigHelper.longPressBubbleTexts("u", true))
        assertEquals(emptyList<String>(), KeysConfigHelper.longPressBubbleTexts("i", true))
        assertEquals(mapOf("u" to listOf("x"), "i" to emptyList()), LongPressBubbleSymbols.load(app, true))
        // 英文这一套原来没有的键不会被抄过来。
        assertEquals(listOf("x"), KeysConfigHelper.longPressBubbleTexts("u", false))
    }

    @Test fun `english overrides are stored under the english prefix`() {
        // 前缀写反了运行时也自洽（读写同一个函数），但存进去的键名就是反的，以后迁移会互换用户数据。
        LongPressBubbleSymbols.save(app, english = true, key = "u", values = listOf("en"))
        assertEquals("en", prefs.getString("long_press_bubble_en:u", null))
        assertFalse("英文那套不该存在中文前缀下：${prefs.all.keys}",
            prefs.all.keys.any { it == "long_press_bubble_zh:u" })
        LongPressBubbleSymbols.save(app, english = false, key = "u", values = listOf("中"))
        assertEquals("中", prefs.getString("long_press_bubble_zh:u", null))
        assertEquals("en", prefs.getString("long_press_bubble_en:u", null))
    }

    @Test fun `default goes back to the values in the assets`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, listOf("z"))
        KeysConfigHelper.resetLongPressBubbleTexts(app, "u", false)
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts("u", false))
        assertNull(LongPressBubbleSymbols.load(app, false)["u"])
        // 删到 0 行再恢复默认也一样回来。
        KeysConfigHelper.saveLongPressBubbleTexts(app, "u", false, emptyList())
        KeysConfigHelper.resetAllLongPressBubbleTexts(app, false)
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts("u", false))
    }

    @Test fun `merging keeps action items and drops the ones deleted in the panel`() {
        // 这一键除了 commit 还有动作项：编辑面板只列出来，保存时按原顺序写回。
        fun config() = mapOf("u" to KeyGestureConfig(longPress = LongPressConfig("bubble", listOf(
            GestureDef(label = "u", value = "u", action = GestureAction.COMMIT),
            GestureDef(label = "复制", value = "copy", action = GestureAction.COPY),
            GestureDef(label = "粘贴", value = "paste", action = GestureAction.PASTE),
        ))))
        val kept = KeysConfigHelper.withLongPressBubbles(config(), mapOf("u" to listOf("ā")), emptyMap())
        assertEquals(listOf("ā", "复制", "粘贴"), kept["u"]!!.longPress!!.values.map { it.label })
        val dropped = KeysConfigHelper.withLongPressBubbles(config(), mapOf("u" to listOf("ā")), mapOf("u" to listOf("复制")))
        assertEquals(listOf("ā", "粘贴"), dropped["u"]!!.longPress!!.values.map { it.label })
        // 没被覆盖的键原样返回。
        val keepAll = KeysConfigHelper.withLongPressBubbles(config(), emptyMap(), emptyMap())
        assertEquals(config(), keepAll)
    }

    @Test fun `a merged key gets its own list after the layout is applied`() {
        // 合并键（we）的候选项是布局把手写键拼出来的，覆盖要在算完布局之后落上去。
        KeysConfigHelper.setActiveKeyboardSchema("pinyin_17jian")
        val mergedKey = KeysConfigHelper.getKeyRows("pinyin_17jian", false).flatten().first { it.length == 2 }
        assertTrue("$mergedKey 应有长按候选", KeysConfigHelper.longPressBubbleTexts(mergedKey, false).isNotEmpty())
        KeysConfigHelper.saveLongPressBubbleTexts(app, mergedKey, false, listOf("q", "Q"))
        assertEquals(listOf("q", "Q"), KeysConfigHelper.longPressBubbleTexts(mergedKey, false))
        KeysConfigHelper.resetLongPressBubbleTexts(app, mergedKey, false)
        assertTrue(KeysConfigHelper.longPressBubbleTexts(mergedKey, false).size > 2)
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
    }

    @Test fun `lines are trimmed, blank lines dropped and duplicates removed`() {
        assertEquals(listOf("a", "b"), LongPressBubbleSymbols.clean(listOf("  a ", "", "   ", "b", "a")))
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.clean(listOf("", " ")))
        // 12 项是提示，不是硬拦：存得下多少就存多少。
        assertEquals(13, LongPressBubbleSymbols.clean((1..13).map { "s$it" }).size)
        assertTrue(LongPressBubbleSymbols.MAX_ITEMS == 12)
    }

    @Test fun `stored values survive in an order and keep symbols with spaces`() {
        val values = listOf("a b", "（", "ū", "…")
        LongPressBubbleSymbols.save(app, false, "we", values)
        assertEquals(values, LongPressBubbleSymbols.load(app, false)["we"])
        // 空列表存得下、也读得回来。
        LongPressBubbleSymbols.save(app, false, "we", emptyList())
        assertTrue(LongPressBubbleSymbols.load(app, false).containsKey("we"))
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.load(app, false)["we"])
        assertFalse(LongPressBubbleSymbols.load(app, false).isEmpty())
    }
}
