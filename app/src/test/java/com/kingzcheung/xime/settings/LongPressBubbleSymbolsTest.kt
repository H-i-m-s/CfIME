package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 长按气泡的「编辑」：保存、删到 0 行、同步到同布局另一语言、恢复默认。
 * 存的是按布局+中英文作用域的覆盖（[LongPressBubbleSymbols]），读配置时并进这一键的 long_press.values（[KeysConfigHelper.withLongPressBubbles]）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LongPressBubbleSymbolsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private val qwertyZh get() = LongPressBubbleScope.Layout(InputLayout.QWERTY.id, false)
    private val qwertyEn get() = LongPressBubbleScope.Layout(InputLayout.QWERTY.id, true)
    private val fourteenZh get() = LongPressBubbleScope.Layout(InputLayout.MERGED14.id, false)
    private val seventeenZh get() = LongPressBubbleScope.Layout("qwerty_17", false)
    private val customId = "custom_pinyin_" + "a".repeat(32)
    private val customZh get() = LongPressBubbleScope.Layout(customId, false)

    // xime.yaml 里 u 的长按候选。
    private val assetU = listOf("u", "U", "ū", "ú", "ǔ", "ù", "ü")
    private val assetI = listOf("i", "I", "ī", "í", "ǐ", "ì")

    @Before fun clean() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        KeysConfigHelper.loadConfig(app)
    }

    @Test fun `saving a list replaces the items of that bubble`() {
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", listOf("ā", "á", "ǎ"))
        // 重新读配置（键盘上立刻生效的那一步）之后这一键就是新列表。
        assertEquals(listOf("ā", "á", "ǎ"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        assertEquals(listOf("ā", "á", "ǎ"), KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.map { it.label })
        // 保存的每一项都是上屏文本：label 和 value 同一个值。
        assertEquals(listOf("ā", "á", "ǎ"), KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.map { it.value })
        assertTrue(KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.all { it.action == GestureAction.COMMIT })
        // 别的键、另一种语言都不动。
        assertEquals(assetI, KeysConfigHelper.longPressBubbleTexts(qwertyZh, "i"))
        assertNull(LongPressBubbleSymbols.load(app, qwertyEn)["u"])
    }

    @Test fun `an empty list takes the bubble away`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", emptyList())
        // 存的是「显式空列表」，不是「没有覆盖」：这一键有覆盖，值是空的。
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        assertEquals(emptyList<String>(), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        assertTrue(KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values.isEmpty())
        // 键盘按 values 出气泡：空了就不出（KeyboardLayout 的 longPressLabels 用 ifEmpty 退回 null）。
        assertNull(KeysConfigHelper.getKeyGesture("u", false)!!.longPress!!.values
            .map { it.label }.filter { it.isNotEmpty() }.ifEmpty { null })
        // 别的键照旧。
        assertEquals(assetI, KeysConfigHelper.longPressBubbleTexts(qwertyZh, "i"))
    }

    @Test fun `chinese and english keep their own lists`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", listOf("中"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyEn, "u", listOf("en"))
        assertEquals(listOf("中"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        assertEquals(listOf("en"), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "u"))
        // 只清中文那一套，英文还在。
        KeysConfigHelper.resetAllLongPressBubbleTexts(app, qwertyZh)
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        assertEquals(listOf("en"), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "u"))
    }

    @Test fun `same key in different layouts stays isolated`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "l", listOf("二十六"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, fourteenZh, "l", listOf("十四"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, seventeenZh, "l", listOf("十七"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, customZh, "l", listOf("自建"))

        assertEquals(listOf("二十六"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "l"))
        assertEquals(listOf("十四"), KeysConfigHelper.longPressBubbleTexts(fourteenZh, "l"))
        assertEquals(listOf("十七"), KeysConfigHelper.longPressBubbleTexts(seventeenZh, "l"))
        assertEquals(listOf("自建"), KeysConfigHelper.longPressBubbleTexts(customZh, "l"))
        assertNull(LongPressBubbleSymbols.load(app, LongPressBubbleScope.Layout(InputLayout.QWERTY.id, true))["l"])

        // 切方案时每套手势只套自己布局的覆盖。
        KeysConfigHelper.setActiveKeyboardSchema("pinyin_14jian")
        assertEquals(listOf("十四"), KeysConfigHelper.getKeyGesture("l", false)!!.longPress!!.values.map { it.label })
        KeysConfigHelper.setActiveKeyboardSchema("pinyin_17jian")
        assertEquals(listOf("十七"), KeysConfigHelper.getKeyGesture("l", false)!!.longPress!!.values.map { it.label })
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        assertEquals(listOf("二十六"), KeysConfigHelper.getKeyGesture("l", false)!!.longPress!!.values.map { it.label })
    }

    @Test fun `syncing one key changes the same key of the other language only`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", listOf("x", "y"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, fourteenZh, "l", listOf("十四"))
        KeysConfigHelper.saveLongPressBubbleTextsTo(app, qwertyZh, "u", listOf("x", "y"))
        assertEquals(listOf("x", "y"), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "u"))
        // 中文这一边自己不变。
        assertEquals(listOf("x", "y"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        // 别的键、别的布局都不跟着变。
        assertNull(LongPressBubbleSymbols.load(app, qwertyEn)["i"])
        assertEquals(listOf("十四"), KeysConfigHelper.longPressBubbleTexts(fourteenZh, "l"))
        assertTrue(LongPressBubbleSymbols.load(app, LongPressBubbleScope.Layout(InputLayout.MERGED14.id, true)).isEmpty())
    }

    @Test fun `syncing every key copies only the same layout's opposite slot`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", listOf("x"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "i", emptyList())
        KeysConfigHelper.saveLongPressBubbleTexts(app, fourteenZh, "l", listOf("十四"))
        KeysConfigHelper.syncAllLongPressBubbleTexts(app, qwertyZh)
        assertEquals(listOf("x"), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "u"))
        assertEquals(emptyList<String>(), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "i"))
        assertEquals(mapOf("u" to listOf("x"), "i" to emptyList()), LongPressBubbleSymbols.load(app, qwertyEn))
        // 中文这一套和别的布局都不动。
        assertEquals(listOf("x"), KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        assertEquals(listOf("十四"), KeysConfigHelper.longPressBubbleTexts(fourteenZh, "l"))
        assertTrue(LongPressBubbleSymbols.load(app, LongPressBubbleScope.Layout(InputLayout.MERGED14.id, true)).isEmpty())
    }

    @Test fun `resetting one scope leaves other layouts alone`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", listOf("中"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyEn, "u", listOf("en"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, fourteenZh, "l", listOf("十四"))
        KeysConfigHelper.resetLongPressBubbleTexts(app, qwertyZh, "u")
        assertNull(LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        assertEquals(listOf("en"), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "u"))
        assertEquals(listOf("十四"), KeysConfigHelper.longPressBubbleTexts(fourteenZh, "l"))
        KeysConfigHelper.resetAllLongPressBubbleTexts(app, fourteenZh)
        assertNull(LongPressBubbleSymbols.load(app, fourteenZh)["l"])
        assertEquals(listOf("en"), KeysConfigHelper.longPressBubbleTexts(qwertyEn, "u"))
    }

    @Test fun `scope ids separate layout ids containing colons and percent signs`() {
        val colon = LongPressBubbleScope.Layout("custom:a%b", false)
        val plain = LongPressBubbleScope.Layout("custom", false)
        assertNotEquals(colon.id, plain.id)
        LongPressBubbleSymbols.save(app, colon, "u", listOf("冒号"))
        LongPressBubbleSymbols.save(app, plain, "u", listOf("普通"))
        assertEquals(listOf("冒号"), LongPressBubbleSymbols.load(app, colon)["u"])
        assertEquals(listOf("普通"), LongPressBubbleSymbols.load(app, plain)["u"])
        val all = LongPressBubbleSymbols.loadAllLayoutScopes(app)
        assertEquals(listOf("冒号"), all[colon]?.candidates?.get("u"))
        assertEquals(listOf("普通"), all[plain]?.candidates?.get("u"))
    }

    @Test fun `english overrides are stored in the english scope`() {
        LongPressBubbleSymbols.save(app, qwertyEn, "u", listOf("en"))
        assertEquals(listOf("en"), LongPressBubbleSymbols.load(app, qwertyEn)["u"])
        assertFalse(LongPressBubbleSymbols.load(app, qwertyZh).containsKey("u"))
        LongPressBubbleSymbols.save(app, qwertyZh, "u", listOf("中"))
        assertEquals(listOf("中"), LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        assertEquals(listOf("en"), LongPressBubbleSymbols.load(app, qwertyEn)["u"])
    }

    @Test fun `default goes back to the values in the assets`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", listOf("z"))
        KeysConfigHelper.resetLongPressBubbleTexts(app, qwertyZh, "u")
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
        assertNull(LongPressBubbleSymbols.load(app, qwertyZh)["u"])
        // 删到 0 行再恢复默认也一样回来。
        KeysConfigHelper.saveLongPressBubbleTexts(app, qwertyZh, "u", emptyList())
        KeysConfigHelper.resetAllLongPressBubbleTexts(app, qwertyZh)
        assertEquals(assetU, KeysConfigHelper.longPressBubbleTexts(qwertyZh, "u"))
    }

    @Test fun `fourteen merged key saves and reloads under its original group`() {
        KeysConfigHelper.saveLongPressBubbleTexts(app, fourteenZh, "qw", listOf("七", "秋"))
        KeysConfigHelper.saveLongPressBubbleTexts(app, fourteenZh, "l", listOf("十四"))
        assertEquals(listOf("七", "秋"), KeysConfigHelper.longPressBubbleTexts(fourteenZh, "qw"))
        assertEquals(listOf("十四"), KeysConfigHelper.longPressBubbleTexts(fourteenZh, "l"))
        // 拆开后的单字母不另存记录，也不串到 26 键。
        assertNull(LongPressBubbleSymbols.load(app, fourteenZh)["q"])
        assertNull(LongPressBubbleSymbols.load(app, fourteenZh)["w"])
        assertNull(LongPressBubbleSymbols.load(app, qwertyZh)["qw"])

        KeysConfigHelper.setActiveKeyboardSchema("pinyin_14jian")
        assertEquals(listOf("七", "秋"), KeysConfigHelper.getKeyGesture("qw", false)!!.longPress!!.values.map { it.label })
        assertEquals(listOf("十四"), KeysConfigHelper.getKeyGesture("l", false)!!.longPress!!.values.map { it.label })

        KeysConfigHelper.resetLongPressBubbleTexts(app, fourteenZh, "qw")
        assertNull(LongPressBubbleSymbols.load(app, fourteenZh)["qw"])
        assertTrue(KeysConfigHelper.longPressBubbleTexts(fourteenZh, "qw").isNotEmpty())
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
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
        assertTrue("$mergedKey 应有长按候选", KeysConfigHelper.longPressBubbleTexts(seventeenZh, mergedKey).isNotEmpty())
        KeysConfigHelper.saveLongPressBubbleTexts(app, seventeenZh, mergedKey, listOf("q", "Q"))
        assertEquals(listOf("q", "Q"), KeysConfigHelper.longPressBubbleTexts(seventeenZh, mergedKey))
        assertEquals(listOf("q", "Q"), KeysConfigHelper.getKeyGesture(mergedKey, false)!!.longPress!!.values.map { it.label })
        KeysConfigHelper.resetLongPressBubbleTexts(app, seventeenZh, mergedKey)
        assertTrue(KeysConfigHelper.longPressBubbleTexts(seventeenZh, mergedKey).size > 2)
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
    }

    @Test fun `lines are trimmed, blank lines dropped and duplicates removed`() {
        assertEquals(listOf("a", "b"), LongPressBubbleSymbols.clean(listOf("  a ", "", "   ", "b", "a")))
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.clean(listOf("", " ")))
        // 项数不拦：多少项都存，长按气泡多了就分多行显示（不在保存时截断）。
        assertEquals(13, LongPressBubbleSymbols.clean((1..13).map { "s$it" }).size)
    }

    @Test fun `stored values survive in an order and keep symbols with spaces`() {
        val values = listOf("a b", "（", "ū", "…")
        LongPressBubbleSymbols.save(app, qwertyZh, "we", values)
        assertEquals(values, LongPressBubbleSymbols.load(app, qwertyZh)["we"])
        // 空列表存得下、也读得回来。
        LongPressBubbleSymbols.save(app, qwertyZh, "we", emptyList())
        assertTrue(LongPressBubbleSymbols.load(app, qwertyZh).containsKey("we"))
        assertEquals(emptyList<String>(), LongPressBubbleSymbols.load(app, qwertyZh)["we"])
        assertFalse(LongPressBubbleSymbols.load(app, qwertyZh).isEmpty())
    }
}
