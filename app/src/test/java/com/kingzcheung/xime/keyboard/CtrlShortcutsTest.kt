package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CtrlShortcutsTest {
    @Test
    fun selectAllCopyCutPasteUseEditPanelActions() {
        assertEquals("select_all", CtrlShortcuts.editingAction('a'))
        assertEquals("select_all", CtrlShortcuts.editingAction('A'))
        assertEquals("copy", CtrlShortcuts.editingAction('c'))
        assertEquals("cut", CtrlShortcuts.editingAction('x'))
        assertEquals("paste", CtrlShortcuts.editingAction('v'))
    }

    @Test
    fun otherLettersStayCtrlKeyEvents() {
        // 重做走编辑面板（见 redoGoesThroughEditingPanel）；其余字母交给应用自己处理。
        for (letter in listOf('z', 's', 'f', 'w', 't', 'b', 'q')) assertNull(CtrlShortcuts.editingAction(letter))
    }

    @Test
    fun enterHasItsOwnCommand() {
        assertEquals(CtrlShortcuts.ENTER_COMMAND, CtrlShortcuts.command(CtrlShortcuts.ENTER))
        // ctrl:enter 不是字母命令，不会被当成 Ctrl+E 之类发出去。
        assertNull(CtrlShortcuts.letterOf(CtrlShortcuts.ENTER_COMMAND))
        assertEquals("ctrl:c", CtrlShortcuts.command('C'))
    }

    // 用户 11-13：按住 !@# 点删除是 Ctrl+删除，有自己的命令，不会被当成字母。
    @Test
    fun backspaceHasItsOwnCommandAndCtrlKeyEvents() {
        assertEquals(CtrlShortcuts.BACKSPACE_COMMAND, CtrlShortcuts.command(CtrlShortcuts.BACKSPACE))
        assertNull(CtrlShortcuts.letterOf(CtrlShortcuts.BACKSPACE_COMMAND))
    }

    /** 用户 11-03、11-14：九键 1 关闭 2 刷新 3 重做 4 全选 5 剪切 6 查找 7 撤销 8 复制 9 粘贴。 */
    @Test
    fun t9DigitsMapToTheRequestedShortcuts() {
        val expected = mapOf('1' to "关闭", '2' to "刷新", '3' to "重做", '4' to "全选", '5' to "剪切",
            '6' to "查找", '7' to "撤销", '8' to "复制", '9' to "粘贴")
        for ((digit, label) in expected) {
            val letter = CtrlShortcuts.t9Letter(digit)!!
            assertEquals("$digit", label, CtrlShortcuts.label(letter))
        }
        // 4/5/8/9 和 26 键一样走编辑面板的全选、剪切、复制、粘贴。
        assertEquals("select_all", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('4')!!))
        assertEquals("cut", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('5')!!))
        assertEquals("copy", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('8')!!))
        assertEquals("paste", CtrlShortcuts.editingAction(CtrlShortcuts.t9Letter('9')!!))
        assertNull(CtrlShortcuts.t9Letter('0'))
        assertNull(CtrlShortcuts.t9Letter('a'))
    }

    @Test
    fun redoGoesThroughEditingPanel() {
        assertEquals("redo", CtrlShortcuts.editingAction('y'))
        assertEquals("redo", CtrlShortcuts.editingAction('Y'))
    }

    @Test
    fun defaultBindingsCoverAllLettersSpaceDeleteEnterAndT9Digits() {
        for (letter in 'a'..'z') {
            assertEquals("ctrl:$letter", CtrlShortcuts.defaultBindingFor(letter.toString()))
        }
        assertEquals(CtrlShortcuts.ACTION_TOGGLE_ASCII, CtrlShortcuts.defaultBindingFor("space"))
        assertEquals(CtrlShortcuts.ENTER_COMMAND, CtrlShortcuts.defaultBindingFor("enter"))
        assertEquals(CtrlShortcuts.BACKSPACE_COMMAND, CtrlShortcuts.defaultBindingFor("delete"))
        val t9 = mapOf('1' to 'w', '2' to 'r', '3' to 'y', '4' to 'a', '5' to 'x', '6' to 'f', '7' to 'z', '8' to 'c', '9' to 'v')
        for ((digit, letter) in t9) {
            assertEquals("ctrl:$letter", CtrlShortcuts.defaultBindingFor("t9_$digit"))
            assertEquals(CtrlShortcuts.faceLabel("ctrl:$letter"), CtrlShortcuts.faceLabel(CtrlShortcuts.defaultBindingFor("t9_$digit")))
        }
    }

    @Test
    fun resolutionPrefersExplicitBindingThenLegacyT9ThenDefault() {
        // 没有显式项：九键读旧覆盖，其他键读默认。
        assertEquals("ctrl:p", CtrlShortcuts.resolveBinding("t9_2", emptyMap(), mapOf('2' to 'p')))
        assertEquals("ctrl:a", CtrlShortcuts.resolveBinding("a", emptyMap(), mapOf('2' to 'p')))
        assertEquals(CtrlShortcuts.ACTION_TOGGLE_ASCII, CtrlShortcuts.resolveBinding("space", emptyMap(), mapOf(' ' to 'a')))
        // 显式项压过旧覆盖和默认，包括显式不触发。
        assertEquals("none", CtrlShortcuts.resolveBinding("t9_2", mapOf("t9_2" to "none"), mapOf('2' to 'p')))
        assertEquals("text:好", CtrlShortcuts.resolveBinding("t9_2", mapOf("t9_2" to "text:好"), mapOf('2' to 'p')))
        assertEquals("ctrl:v", CtrlShortcuts.resolveBinding("t9_2", mapOf("t9_2" to "ctrl:v"), mapOf('2' to 'p')))
        assertEquals("none", CtrlShortcuts.resolveBinding("space", mapOf("space" to "none")))
        // 空串不算显式项：与没有这一项一样，九键仍先读旧版覆盖（这里被旧覆盖成 p）。
        assertEquals("ctrl:p", CtrlShortcuts.resolveBinding("t9_2", mapOf("t9_2" to ""), mapOf('2' to 'p')))
        assertEquals("ctrl:b", CtrlShortcuts.resolveBinding("b", mapOf("b" to "")))
    }

    @Test
    fun keyIdsMapLayoutTargetsToBindingKeys() {
        assertEquals("space", CtrlShortcuts.keyIdFor(' '))
        assertEquals("enter", CtrlShortcuts.keyIdFor('\n'))
        assertEquals("delete", CtrlShortcuts.keyIdFor('\b'))
        assertEquals("t9_1", CtrlShortcuts.keyIdFor('1'))
        assertEquals("t9_9", CtrlShortcuts.keyIdFor('9'))
        assertEquals("a", CtrlShortcuts.keyIdFor('A'))
    }

    @Test
    fun bindingsAndT9OverridesRoundTrip() {
        val bindings = mapOf(
            "space" to "text:你好",
            "a" to "none",
            "t9_1" to "ctrl:v",
            "enter" to "ctrl:enter",
        )
        val encoded = CtrlShortcuts.encodeBindings(bindings)
        assertEquals(bindings, CtrlShortcuts.parseBindings(encoded))
        // 没有制表符或值为空的行丢掉。
        assertEquals(mapOf("a" to "none"), CtrlShortcuts.parseBindings("badline\n\tvalue\na\tnone\nempty\t"))

        val overrides = mapOf('1' to 'Q', '5' to 'b', '0' to 'z', '2' to 'r')
        assertEquals(mapOf('1' to 'q', '5' to 'b'), CtrlShortcuts.parseT9Overrides(CtrlShortcuts.encodeT9Overrides(overrides)))
        assertEquals("", CtrlShortcuts.encodeT9Overrides(emptyMap()))
        assertEquals(emptyMap<Char, Char>(), CtrlShortcuts.parseT9Overrides(""))
    }

    @Test
    fun faceLabelsHideDisabledAndShowShortActions() {
        assertNull(CtrlShortcuts.faceLabel(CtrlShortcuts.ACTION_NONE))
        assertNull(CtrlShortcuts.faceLabel(""))
        assertEquals("中/英", CtrlShortcuts.faceLabel(CtrlShortcuts.ACTION_TOGGLE_ASCII))
        assertEquals("发送", CtrlShortcuts.faceLabel(CtrlShortcuts.ENTER_COMMAND))
        assertEquals("删词", CtrlShortcuts.faceLabel(CtrlShortcuts.BACKSPACE_COMMAND))
        assertEquals("全选", CtrlShortcuts.faceLabel("ctrl:a"))
        assertEquals("重做", CtrlShortcuts.faceLabel("ctrl:y"))
        assertEquals("你好", CtrlShortcuts.faceLabel("text:你好世界"))
        assertNull(CtrlShortcuts.faceLabel("text:   "))
        assertEquals("不触发", CtrlShortcuts.bindingLabel(CtrlShortcuts.ACTION_NONE))
    }

    // 拆字开关可配成 Ctrl 触发动作（如 Ctrl+U 进/退拆字）：排在选择器末尾，键面和设置页都写「拆字」。
    @Test
    fun radicalLookupIsTheLastQuickAction() {
        assertEquals("radical_lookup", ToolbarButton.RADICAL_LOOKUP.id)
        assertTrue(CtrlShortcuts.quickActions.contains("radical_lookup" to "拆字"))
        assertEquals("radical_lookup" to "拆字", CtrlShortcuts.quickActions.last())
        assertEquals(1, CtrlShortcuts.quickActions.count { it.first == "radical_lookup" })
    }

    @Test
    fun radicalLookupHasFaceAndBindingLabels() {
        assertEquals("拆字", CtrlShortcuts.faceLabel("radical_lookup"))
        assertEquals("拆字", CtrlShortcuts.bindingLabel("radical_lookup"))
    }

    @Test
    fun radicalLookupBindingStaysCanonicalAndLeavesDefaultUntouched() {
        assertEquals("radical_lookup", CtrlShortcuts.canonicalBinding("radical_lookup"))
        // 显式绑到 U 就按绑定值走；没有显式项时 U 仍是原来的 Ctrl+U。
        assertEquals("radical_lookup", CtrlShortcuts.resolveBinding("u", mapOf("u" to "radical_lookup")))
        assertEquals("ctrl:u", CtrlShortcuts.resolveBinding("u", emptyMap()))
    }
}
