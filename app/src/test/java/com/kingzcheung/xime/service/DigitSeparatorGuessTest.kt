package com.kingzcheung.xime.service

import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * 数字后的句号（小数点保持半角）、逗号、冒号（11-25 他：小数点、千分位、12:30 要半角，句子里数字后面接的逗号冒号要全角，不用删了重打）。
 * 这里按「输入法上屏前先问一下 [DigitSeparatorGuess]」的顺序模拟一个输入框。
 */
class DigitSeparatorGuessTest {
    private class Field(var text: String = "") {
        var caret: Int? = null
        var selectionEnd: Int? = null
        var readable = true
        private val cursor get() = caret ?: text.length
        private fun replaceFrom(start: Int, value: String) {
            text = text.replaceRange(start, cursor, value)
            if (caret != null) caret = start + value.length
        }
        val ic: InputConnection = Proxy.newProxyInstance(InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)) { _, method, args ->
            when (method.name) {
                "getTextBeforeCursor" -> text.take(cursor).takeLast(args[0] as Int)
                "getExtractedText" -> if (!readable) null else ExtractedText().apply {
                    startOffset = (cursor - 1).coerceAtLeast(0)
                    selectionStart = cursor - startOffset
                    selectionEnd = (this@Field.selectionEnd ?: cursor) - startOffset
                }
                "deleteSurroundingText" -> { replaceFrom(cursor - (args[0] as Int), ""); true }
                "commitText" -> { replaceFrom(cursor, args[0].toString()); true }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private val guess = DigitSeparatorGuess()
    private var now = 1000L

    /** 输入法上屏一段字：先问 guess，再上屏（同一个键再点时 guess 已经办完）。 */
    private fun Field.type(s: String) {
        if (!guess.beforeCommit(ic, s, now)) text += s
        now += 100
    }

    /** 点中文键盘的「。」「，」「：」：光标前是数字时先上半角并记下。 */
    private fun Field.punct(key: String) {
        val half = DigitSeparatorGuess.halfFor(key)
        if (half != null && DigitSeparatorGuess.digitBefore(text)) { type(half.toString()); guess.arm(half) } else type(key)
    }

    @Test fun decimalAndThousandsStayHalfWidth() {
        val f = Field()
        f.type("3"); f.punct("。"); f.type("1"); f.type("4")
        assertEquals("3.14", f.text)
        val g = Field()
        g.type("1"); g.punct("，"); g.type("0"); g.type("0"); g.type("0")
        assertEquals("1,000", g.text)
    }

    @Test fun clockTimeStaysHalfWidth() {
        val f = Field()
        f.type("12"); f.punct("："); f.type("3"); f.type("0")
        assertEquals("12:30", f.text)
    }

    @Test fun colonMapsToHalfWidthColon() {
        assertEquals(DigitSeparatorGuess.Spec(':', '：'), DigitSeparatorGuess.specFor("："))
        assertEquals(DigitSeparatorGuess.Spec(':', '：'), DigitSeparatorGuess.specFor("：", japanese = true))
        assertEquals("：", DigitSeparatorGuess.fullFor(':').toString())
    }

    @Test fun aChineseWordAfterTurnsItIntoChinesePunctuation() {
        // 光标前不是数字：「。」照常直接上全角。
        val f = Field("共3个")
        f.punct("。")
        assertEquals("共3个。", f.text)
        val g = Field("我有3")
        g.punct("，"); g.type("你有")
        assertEquals("我有3，你有", g.text)
        // 已经在文字里的数字（不是刚打的）也一样。
        val h = Field("第2条在这里写着5")
        h.punct("，"); h.type("下")
        assertEquals("第2条在这里写着5，下", h.text)
        // 冒号同样：接着打汉字转回全角「：」，同一个键再点也只改不加（#1027）。
        val i = Field("会议在8")
        i.punct("："); i.type("点")
        assertEquals("会议在8：点", i.text)
        val j = Field("5")
        j.punct("："); j.punct("：")
        assertEquals("同一个键再点只改不加", "5：", j.text)
        assertTrue(guess.undoOnDelete(j.ic, now))
        assertEquals("5:", j.text)
    }

    @Test fun otherPunctuationSpaceAndSameKeyAgain() {
        val f = Field("5")
        f.punct("，"); f.type("“")
        assertEquals("5，“", f.text)
        val g = Field("5")
        g.punct("。"); g.punct("。")
        assertEquals("同一个键再点只改不加", "5。", g.text)
        // 句号之后打空格：小数点保持半角，空格照常上屏。
        val h = Field("5")
        h.punct("。"); h.type(" ")
        assertEquals("5. ", h.text)
    }

    @Test fun backspaceRightAfterTheChangeUndoesIt() {
        // 逗号：跟上空格时改成全角，紧接着退格改回半角连同空格一起退掉。
        val f = Field("5")
        f.punct("，"); f.type(" ")
        assertEquals("5， ", f.text)
        assertTrue(guess.undoOnDelete(f.ic, now))
        assertEquals("5,", f.text)
        // 撤销过就留着半角，后面打汉字不再改。
        f.type("版")
        assertEquals("5,版", f.text)
        // 句号再点一次改成全角后紧接着退格改回半角（小数点）。
        val g = Field("5")
        g.punct("。"); g.punct("。")
        assertEquals("5。", g.text)
        assertTrue(guess.undoOnDelete(g.ic, now))
        assertEquals("5.", g.text)
        // 改成全角是被汉字带出来的（逗号）：退格照常删汉字。
        val h = Field("5")
        h.punct("，"); h.type("好")
        assertEquals("5，好", h.text)
        assertFalse(guess.undoOnDelete(h.ic, now))
        // 过了一会儿、或中间又打了别的：退格照常。
        val k = Field("5")
        k.punct("，"); k.type(" ")
        assertFalse(guess.undoOnDelete(k.ic, now + DigitSeparatorGuess.UNDO_WINDOW_MS + 1))
    }

    @Test fun leavesTheFieldAloneWhenItChanged() {
        val f = Field("5")
        f.punct("。")
        f.text = "5.x"   // 光标挪了、应用改了文字
        f.type("好")
        assertEquals("5.x好", f.text)
        // 光标前不是数字：「。」照常是全角，什么都不记。
        val g = Field("好")
        g.punct("。"); g.type("吗")
        assertEquals("好。吗", g.text)
    }

    @Test fun enterKeepsDecimalPointHalfWidth() {
        // 回车发送前：小数点不改，也不记退格撤销。
        val f = Field("价格是5")
        f.punct("。")
        assertEquals("价格是5.", f.text)
        guess.beforeEnter(f.ic, newline = false, now = now)
        assertEquals("价格是5.", f.text)
        assertFalse(guess.undoOnDelete(f.ic, now))

        // 回车换行前同样只清掉待定状态，保持半角，换行照常上屏。
        val g = Field("4")
        g.punct("。")
        guess.beforeEnter(g.ic, newline = true, now = now)
        g.text += "\n"
        assertEquals("4.\n", g.text)
        assertFalse(guess.undoOnDelete(g.ic, now))
    }

    @Test fun enterStillConvertsCommaAndColonToFullWidth() {
        val comma = Field("价格是5")
        comma.punct("，")
        guess.beforeEnter(comma.ic, newline = false, now = now)
        assertEquals("价格是5，", comma.text)

        val colon = Field("会议在8")
        colon.punct("：")
        guess.beforeEnter(colon.ic, newline = true, now = now)
        colon.text += "\n"
        assertEquals("会议在8：\n", colon.text)
        assertTrue(guess.undoOnDelete(colon.ic, now))
        assertEquals("会议在8:", colon.text)
    }

    @Test fun japaneseIdeographicCommaAndPeriodWorkAfterDigits() {
        fun Field.jpPunct(key: String) {
            val spec = DigitSeparatorGuess.specFor(key, japanese = true)
            if (spec != null && DigitSeparatorGuess.digitBefore(text)) {
                type(spec.half.toString())
                guess.arm(spec.half, spec.full)
            } else type(key)
        }
        val num = Field("1")
        num.jpPunct("、"); num.type("0"); num.type("0"); num.type("0")
        assertEquals("1,000", num.text)

        val prose = Field("3")
        prose.jpPunct("、"); prose.type("日本")
        assertEquals("3、日本", prose.text)

        val periodProse = Field("3")
        periodProse.jpPunct("。"); periodProse.type("日本")
        assertEquals("小数点同样保持半角", "3.日本", periodProse.text)

        val sameKey = Field("5")
        sameKey.jpPunct("、"); sameKey.jpPunct("、")
        assertEquals("5、", sameKey.text)
        assertTrue(guess.undoOnDelete(sameKey.ic, now))
        assertEquals("5,", sameKey.text)

        // 中文模式下「、」是顿号，不参与数字后半角规则。
        assertEquals(null, DigitSeparatorGuess.specFor("、", japanese = false))
    }

    private fun Field.direct(full: Char, half: Char) {
        val before = DigitSeparatorGuess.collapsedCaret(ic)
        type(full.toString())
        guess.armDirectFullWidth(ic, before, full, half, now)
    }

    @Test fun movingTheCaretDoesNotRewriteAnEarlierPeriod() {
        val f = Field("这里。最后1")
        f.direct('。', '.')
        f.caret = 3
        assertFalse(guess.undoOnDelete(f.ic, now))
        assertEquals("这里。最后1。", f.text)
    }

    @Test fun reportingAnotherCaretThenReturningDoesNotRearmUndo() {
        val f = Field("2。最后1")
        f.direct('。', '.')
        f.caret = 2
        guess.selectionChanged(2, 2)
        f.caret = f.text.length
        assertFalse(guess.undoOnDelete(f.ic, now))
        assertEquals("2。最后1。", f.text)
    }

    @Test fun staleSelectionCallbackKeepsUndoAtTheRealCaret() {
        val f = Field("最后1")
        f.direct('。', '.')
        guess.selectionChanged(0, 0)
        assertTrue(guess.undoOnDelete(f.ic, now))
        assertEquals("最后1.", f.text)
    }

    @Test fun anotherEditorWithTheSameContentsCannotUseTheUndo() {
        val f = Field("1")
        f.direct('。', '.')
        val other = Field(f.text)
        assertFalse(guess.undoOnDelete(other.ic, now))
        assertEquals("1。", other.text)
        assertFalse(guess.undoOnDelete(f.ic, now))
    }

    @Test fun unreadableOrNonCollapsedSelectionFallsBackToOrdinaryBackspace() {
        for (selection in listOf("unreadable", "range")) {
            val f = Field("12")
            f.direct('。', '.')
            if (selection == "range") f.selectionEnd = 2 else f.readable = false
            assertFalse(guess.undoOnDelete(f.ic, now))
            assertEquals("12。", f.text)
        }
    }

    @Test fun newlineUndoIsBoundToThePositionAfterTheNewline() {
        val f = Field("4")
        f.punct("，")
        guess.beforeEnter(f.ic, newline = true, now)
        f.text += "\n"
        assertTrue(guess.undoOnDelete(f.ic, now))
        assertEquals("4,", f.text)
    }

    @Test fun decimalPointStaysHalfWidthAfterSpaceChineseEnglishSymbolsAndDigits() {
        val space = Field("5")
        space.punct("。"); space.type(" ")
        assertEquals("5. ", space.text)

        val chinese = Field("第2条在这里写着5")
        chinese.punct("。"); chinese.type("下")
        assertEquals("第2条在这里写着5.下", chinese.text)

        // 切到英文键盘打英文，小数点不变。
        val english = Field("3")
        english.punct("。"); english.type("Abc")
        assertEquals("3.Abc", english.text)

        val symbol = Field("5")
        symbol.punct("。"); symbol.type("“")
        assertEquals("5.“", symbol.text)

        val digit = Field("1")
        digit.punct("。"); digit.type("2")
        assertEquals("1.2", digit.text)

        // 全角数字沿用现有判定。
        val wide = Field("３")
        wide.punct("。"); wide.type("２")
        assertEquals("３.２", wide.text)
    }

    @Test fun hardwarePeriodAfterDigitStaysHalfWidth() {
        // 实体键盘数字后的半角 . 同样只待定半角，后续上屏英文不改回全角，同键再点才变「。」。
        val f = Field("3")
        f.type(".")
        guess.arm('.')
        f.type("Abc")
        assertEquals("3.Abc", f.text)

        val g = Field("5")
        g.type(".")
        guess.arm('.')
        g.type("。")
        assertEquals("5。", g.text)
    }

    @Test fun tappingPeriodAgainRightAfterDecimalPointTurnsItChinese() {
        val f = Field("1")
        f.punct("。")
        assertEquals("1.", f.text)
        f.punct("。")
        assertEquals("只有一个标点", "1。", f.text)
        assertTrue(guess.undoOnDelete(f.ic, now))
        assertEquals("1.", f.text)
    }

    @Test fun periodStaysHalfWidthAfterOtherKeysAreCommitted() {
        // 先上屏了空格：待定清掉，后面再点句号只是另一个标点，不回头改小数点。
        val space = Field("5")
        space.punct("。"); space.type(" ")
        space.type("。")
        assertEquals("5. 。", space.text)

        val letter = Field("1")
        letter.punct("。"); letter.type("a"); letter.type("。")
        assertEquals("1.a。", letter.text)

        // 待定还在、但光标前不是严格的「数字 + .」：不改，照常上屏。
        val moved = Field("5")
        moved.punct("。")
        moved.text = "5.x"
        moved.type("。")
        assertEquals("5.x。", moved.text)
    }

    @Test fun disabledSmartPunctuationCommitsFullWidthDirectlyAndSingleBackspaceTurnsHalfWidth() {
        val f = Field("3")
        // 关闭自动半角时：直接上屏全角「。」，紧接着按一次退格改成半角「.」。
        f.direct('。', '.')
        assertEquals("3。", f.text)
        assertTrue(guess.undoOnDelete(f.ic, now + 500))
        assertEquals("3.", f.text)
        // 第二次退格不再拦截，照常删除。
        assertFalse(guess.undoOnDelete(f.ic, now + 600))

        // 日语「、」同样适用。
        val jp = Field("1")
        jp.direct('、', ',')
        assertTrue(guess.undoOnDelete(jp.ic, now + 200))
        assertEquals("1,", jp.text)

        // 中文「：」同样适用：直接上屏全角，一次退格转半角「:」（#1027）。
        val colon = Field("12")
        colon.direct('：', ':')
        assertEquals("12：", colon.text)
        assertTrue(guess.undoOnDelete(colon.ic, now + 200))
        assertEquals("12:", colon.text)

        // 直接上屏全角后接着打字，不再触发退格转半角。
        val keep = Field("3")
        keep.direct('。', '.')
        keep.type("好")
        assertEquals("3。好", keep.text)
        assertFalse(guess.undoOnDelete(keep.ic, now + 200))
    }
}
