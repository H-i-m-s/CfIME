package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.numberRowShiftSymbol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NumberRowBindingsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clean() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
    }

    @Test
    fun `pref key matches cj and default slot is unbound with corners hidden`() {
        assertEquals("number_row_key_configs_v1", NumberRowBindings.PREF_KEY)
        val config = NumberRowSlotConfig()
        assertNull(config.tapAction)
        assertNull(config.tapLabel)
        assertNull(config.longPressAction)
        assertNull(config.upSymbol)
        assertNull(config.downSymbol)
        assertFalse(config.showCornerHints)
    }

    @Test
    fun `actions encode and parse each type and fall back to text or none`() {
        assertNull(NumberRowBindings.encodeAction(NumberRowAction.None))
        assertEquals(NumberRowAction.None, NumberRowBindings.parseAction(null))
        assertEquals(NumberRowAction.None, NumberRowBindings.parseAction(""))
        assertNull(NumberRowBindings.encodeAction(NumberRowAction.Text("")))
        assertNull(NumberRowBindings.encodeAction(NumberRowAction.KeyAction("  ")))
        assertNull(NumberRowBindings.encodeAction(NumberRowAction.ToolbarAction("")))
        assertNull(NumberRowBindings.encodeAction(NumberRowAction.LaunchApp(" ")))

        val actions = listOf(
            NumberRowAction.Text("@"),
            NumberRowAction.Text("hello"),
            NumberRowAction.KeyAction("undo"),
            NumberRowAction.ToolbarAction(ToolbarButton.SCHEMA.id),
            NumberRowAction.ToolbarAction("plugin_translate", "翻译"),
            NumberRowAction.LaunchApp("com.example.app"),
            NumberRowAction.LaunchApp("com.example.app", "示例"),
        )
        for (action in actions) {
            val encoded = NumberRowBindings.encodeAction(action)!!
            assertEquals(action, NumberRowBindings.parseAction(encoded))
        }
        assertEquals(NumberRowAction.Text("plain"), NumberRowBindings.parseAction("plain"))
        assertEquals(NumberRowAction.None, NumberRowBindings.parseAction("text:"))
        assertEquals(NumberRowAction.None, NumberRowBindings.parseAction("key:"))
        assertEquals(NumberRowAction.None, NumberRowBindings.parseAction("toolbar:"))
        assertEquals(NumberRowAction.None, NumberRowBindings.parseAction("app:"))
    }

    @Test
    fun `resolved actions and symbols keep defaults while explicit empty strings disable a direction`() {
        val base = NumberRowSlotConfig()
        assertEquals(NumberRowAction.Text("1"), NumberRowBindings.resolvedTapAction("1", base))
        assertEquals(NumberRowAction.None, NumberRowBindings.resolvedLongPressAction(base))
        assertEquals(NumberRowAction.Text("1"), NumberRowBindings.resolvedTapAction("1", base.copy(tapAction = "text:")))
        assertEquals(
            NumberRowAction.Text("你好"),
            NumberRowBindings.resolvedTapAction("1", base.copy(tapAction = "text:你好")),
        )
        assertEquals(
            NumberRowAction.KeyAction("undo"),
            NumberRowBindings.resolvedTapAction("1", base.copy(tapAction = "key:undo")),
        )
        assertEquals(
            NumberRowAction.KeyAction("undo"),
            NumberRowBindings.resolvedLongPressAction(base.copy(longPressAction = "key:undo")),
        )

        assertEquals("!", NumberRowBindings.resolvedUpSymbol("1", base))
        assertEquals(")", NumberRowBindings.resolvedDownSymbol("0", base))
        assertEquals(numberRowShiftSymbol("1"), NumberRowBindings.resolvedUpSymbol("1", base))
        assertEquals(numberRowShiftSymbol("1"), NumberRowBindings.resolvedDownSymbol("1", base))
        assertEquals("", NumberRowBindings.resolvedUpSymbol("@", base))
        assertEquals("", NumberRowBindings.resolvedDownSymbol("@", base))
        assertNull(numberRowShiftSymbol("@"))

        assertEquals("", NumberRowBindings.resolvedUpSymbol("1", base.copy(upSymbol = "")))
        assertEquals("", NumberRowBindings.resolvedDownSymbol("1", base.copy(downSymbol = "")))
        assertEquals("↑", NumberRowBindings.resolvedUpSymbol("1", base.copy(upSymbol = "↑")))
        assertEquals("↓", NumberRowBindings.resolvedDownSymbol("1", base.copy(downSymbol = "↓")))
    }

    @Test
    fun `config list codec preserves explicit empty symbols and tolerates malformed data`() {
        val configs = listOf(
            NumberRowSlotConfig(),
            NumberRowSlotConfig(
                tapAction = "text:@",
                tapLabel = "邮箱",
                longPressAction = "key:undo",
                upSymbol = "↑",
                downSymbol = "",
                showCornerHints = true,
            ),
            NumberRowSlotConfig(tapAction = "toolbar:plugin_translate|翻译", upSymbol = ""),
        )
        assertEquals(configs, NumberRowBindings.decodeConfigs(NumberRowBindings.encodeConfigs(configs)))
        assertEquals(
            List(3) { NumberRowSlotConfig() },
            NumberRowBindings.decodeConfigs("""[null,{},1]"""),
        )
        assertTrue(NumberRowBindings.decodeConfigs(null).isEmpty())
        assertTrue(NumberRowBindings.decodeConfigs("").isEmpty())
        assertTrue(NumberRowBindings.decodeConfigs("   ").isEmpty())
        assertTrue(NumberRowBindings.decodeConfigs("{not json").isEmpty())
        assertTrue(NumberRowBindings.decodeConfigs("{}").isEmpty())
    }

    @Test
    fun `align pads and truncates while materialize freezes derived symbols only when null`() {
        val existing = listOf(
            NumberRowSlotConfig(tapAction = "text:a"),
            NumberRowSlotConfig(upSymbol = "", downSymbol = "↓"),
            NumberRowSlotConfig(upSymbol = "↑"),
        )
        val aligned = NumberRowBindings.alignConfigs(5, existing)
        assertEquals(5, aligned.size)
        assertEquals(existing, aligned.take(3))
        assertEquals(NumberRowSlotConfig(), aligned[3])
        assertEquals(listOf(existing[0]), NumberRowBindings.alignConfigs(1, existing))

        val materialized = NumberRowBindings.materializeUpSymbols(listOf("1", "@", "0"), existing)
        assertEquals(
            NumberRowSlotConfig(tapAction = "text:a", upSymbol = "!", downSymbol = "!"),
            materialized[0],
        )
        assertEquals(NumberRowSlotConfig(upSymbol = "", downSymbol = "↓"), materialized[1])
        assertEquals(NumberRowSlotConfig(upSymbol = "↑", downSymbol = ")"), materialized[2])
        assertEquals(
            listOf(NumberRowSlotConfig(upSymbol = "@", downSymbol = "@")),
            NumberRowBindings.materializeUpSymbols(listOf("2"), emptyList()),
        )
    }

    @Test
    fun `loadSlots aligns configs with the key list and resetAll restores ten defaults`() {
        val prefs = SettingsPreferences.getPrefsPublic(app)
        prefs.edit()
            .putString(SideSymbolTarget.NUMBER_ROW.prefKey, "1\n@")
            .putString(NumberRowBindings.PREF_KEY, NumberRowBindings.encodeConfigs(listOf(NumberRowSlotConfig(tapAction = "text:你"))))
            .commit()
        val (keys, configs) = NumberRowBindings.loadSlots(app)
        assertEquals(listOf("1", "@"), keys)
        assertEquals(listOf(NumberRowSlotConfig(tapAction = "text:你"), NumberRowSlotConfig()), configs)
        assertEquals(listOf(NumberRowSlotConfig(tapAction = "text:你")), NumberRowBindings.loadSlotConfigs(app))

        NumberRowBindings.resetAll(app)
        val (resetKeys, resetConfigs) = NumberRowBindings.loadSlots(app)
        assertEquals(SideSymbolTarget.NUMBER_ROW_DEFAULT, resetKeys)
        assertEquals(List(10) { NumberRowSlotConfig() }, resetConfigs)
        assertTrue(NumberRowBindings.loadSlotConfigs(app).isEmpty())
        assertNull(prefs.getString(SideSymbolTarget.NUMBER_ROW.prefKey, null))
        assertNull(prefs.getString(NumberRowBindings.PREF_KEY, null))
    }

    @Test
    fun `move and delete freeze the moved or kept slot default symbols before saving`() {
        NumberRowBindings.saveSlots(
            app,
            listOf("1", "2", "3"),
            listOf(
                NumberRowSlotConfig(tapAction = "text:一"),
                NumberRowSlotConfig(tapAction = "text:二"),
                NumberRowSlotConfig(tapAction = "text:三"),
            ),
        )
        assertEquals(1, NumberRowBindings.moveSlot(app, 0, 1))
        val moved = NumberRowBindings.loadSlots(app)
        assertEquals(listOf("2", "1", "3"), moved.first)
        assertEquals("text:二", moved.second[0].tapAction)
        assertEquals("@", moved.second[0].upSymbol)
        assertEquals("@", moved.second[0].downSymbol)
        assertEquals("text:一", moved.second[1].tapAction)
        assertEquals("!", moved.second[1].upSymbol)
        assertEquals("!", moved.second[1].downSymbol)
        assertEquals("text:三", moved.second[2].tapAction)
        assertEquals("#", moved.second[2].upSymbol)

        NumberRowBindings.resetAll(app)
        NumberRowBindings.saveSlots(
            app,
            listOf("1", "2", "3"),
            listOf(
                NumberRowSlotConfig(tapAction = "text:一"),
                NumberRowSlotConfig(tapAction = "text:二"),
                NumberRowSlotConfig(tapAction = "text:三"),
            ),
        )
        assertEquals(1, NumberRowBindings.deleteSlot(app, 1))
        val deleted = NumberRowBindings.loadSlots(app)
        assertEquals(listOf("1", "3"), deleted.first)
        assertEquals("text:一", deleted.second[0].tapAction)
        assertEquals("!", deleted.second[0].upSymbol)
        assertEquals("text:三", deleted.second[1].tapAction)
        assertEquals("#", deleted.second[1].upSymbol)
        assertEquals("#", deleted.second[1].downSymbol)

        NumberRowBindings.moveSlot(app, 5, 0)
        NumberRowBindings.deleteSlot(app, 5)
        assertEquals(listOf("1", "3"), NumberRowBindings.loadSlots(app).first)
    }

    @Test
    fun `the last remaining slot cannot be deleted`() {
        NumberRowBindings.saveSlots(
            app,
            listOf("1"),
            listOf(NumberRowSlotConfig(tapAction = "text:只此一键")),
        )
        assertEquals(0, NumberRowBindings.deleteSlot(app, 0))
        val remaining = NumberRowBindings.loadSlots(app)
        assertEquals(listOf("1"), remaining.first)
        assertEquals(listOf(NumberRowSlotConfig(tapAction = "text:只此一键")), remaining.second)
    }

    @Test
    fun `addSlot picks an unused candidate and updateSlot changes key text and config together`() {
        NumberRowBindings.saveSlots(app, listOf("1", "2"), emptyList())
        assertEquals(2, NumberRowBindings.addSlot(app))
        assertEquals(listOf("1", "2", "-"), NumberRowBindings.loadSlots(app).first)
        assertEquals(NumberRowSlotConfig(), NumberRowBindings.loadSlots(app).second.last())

        assertEquals(3, NumberRowBindings.addSlot(app, "★"))
        assertEquals(listOf("1", "2", "-", "★"), NumberRowBindings.loadSlots(app).first)

        NumberRowBindings.updateSlot(app, 1, newSlotText = "3") {
            it.copy(tapAction = "text:改", showCornerHints = true)
        }
        val updated = NumberRowBindings.loadSlots(app)
        assertEquals(listOf("1", "3", "-", "★"), updated.first)
        assertEquals("text:改", updated.second[1].tapAction)
        assertTrue(updated.second[1].showCornerHints)
        assertEquals(NumberRowSlotConfig(), updated.second[3])
    }

    @Test
    fun `compact labels and summaries shorten built-in shortcuts and app names`() {
        assertEquals("撤销", NumberRowBindings.actionSummaryLabel(NumberRowAction.KeyAction("undo")))
        // 未知动作 id 原样回显（自定义/插件动作名要看得见），不套内置标签。
        assertEquals("missing", NumberRowBindings.actionSummaryLabel(NumberRowAction.KeyAction("missing")))
        assertEquals("输入方式", NumberRowBindings.actionSummaryLabel(NumberRowAction.ToolbarAction(ToolbarButton.SCHEMA.id)))
        assertEquals("插件名", NumberRowBindings.actionSummaryLabel(NumberRowAction.ToolbarAction("plugin_x", "插件名")))
        assertEquals("plugin_x", NumberRowBindings.actionSummaryLabel(NumberRowAction.ToolbarAction("plugin_x")))
        assertEquals("示例", NumberRowBindings.actionSummaryLabel(NumberRowAction.LaunchApp("com.example.app", "示例")))
        assertEquals("app", NumberRowBindings.actionSummaryLabel(NumberRowAction.LaunchApp("com.example.app")))
        assertEquals("fallback", NumberRowBindings.actionSummaryLabel(NumberRowAction.None, "fallback"))
        assertEquals("不存在的动作", NumberRowBindings.actionSummaryLabel(NumberRowAction.None, "不存在的动作"))

        val toolbarLabels = mapOf(
            ToolbarButton.SCHEMA.id to "方式",
            "language" to "中英",
            ToolbarButton.FLOAT.id to "调节",
            ToolbarButton.VOICE_PAD.id to "浮音",
            ToolbarButton.RADICAL_LOOKUP.id to "拼字",
            ToolbarButton.SOUND.id to "声振",
            ToolbarButton.DAY_NIGHT.id to "明暗",
            ToolbarButton.FULL_SHAPE.id to "全半",
            ToolbarButton.GLIDE.id to "滑行",
            ToolbarButton.T9_FLICK.id to "拂动",
            ToolbarButton.FOURTEEN_SWIPE.id to "滑选",
            ToolbarButton.FLICK_DISC.id to "圆盘",
        )
        for ((id, label) in toolbarLabels) {
            assertEquals(
                "$id compact label",
                label,
                NumberRowBindings.compactKeycapLabel(NumberRowAction.ToolbarAction(id), "1"),
            )
        }
        assertEquals("长名", NumberRowBindings.compactKeycapLabel(NumberRowAction.ToolbarAction("x", "长名字啊"), "1"))
        assertEquals("xyz", NumberRowBindings.compactKeycapLabel(NumberRowAction.ToolbarAction("x", "xyz"), "1"))

        assertEquals("1", NumberRowBindings.compactKeycapLabel(NumberRowAction.None, "1"))
        assertEquals("你好", NumberRowBindings.compactKeycapLabel(NumberRowAction.Text("你好"), "1"))
        assertEquals("自定", NumberRowBindings.compactKeycapLabel(NumberRowAction.Text("你好"), "1", "自定"))
        assertEquals("相机", NumberRowBindings.compactKeycapLabel(NumberRowAction.LaunchApp("com.cam", "相机"), "1"))
        assertEquals("ca", NumberRowBindings.compactKeycapLabel(NumberRowAction.LaunchApp("com.cam", "camera"), "1"))

        assertEquals(
            "邮箱",
            NumberRowBindings.resolvedTapDisplayLabel(
                "1",
                NumberRowSlotConfig(tapAction = "text:hello", tapLabel = "邮箱"),
            ),
        )
        assertEquals(
            "方式",
            NumberRowBindings.resolvedTapDisplayLabel("1", NumberRowSlotConfig(tapAction = "toolbar:schema")),
        )
        assertEquals("1", NumberRowBindings.resolvedTapDisplayLabel("1", NumberRowSlotConfig()))
    }
}
