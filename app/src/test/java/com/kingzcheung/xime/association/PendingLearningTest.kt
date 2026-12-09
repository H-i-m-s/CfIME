package com.kingzcheung.xime.association

import com.kingzcheung.xime.association.PendingLearning.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 上屏后把文字删掉或改掉时，这次上屏学到的搭配不该留在学习表里：挂起记录按位置核对，
 * 被删掉或被改掉的那些丢弃，没被碰到的保留。
 */
class PendingLearningTest {

    /** 按上屏顺序把文字累积到光标前，模拟连续上屏之后再回头改动。 */
    private class Composer {
        val queue = PendingLearning()
        var text = ""

        fun type(word: String, calls: List<LearningCall> = emptyList()): List<Entry> {
            text += word
            return queue.enqueue(Entry(word, calls), text)
        }

        /** 上屏那一下不读输入框（快照为 null），位置交给队列按追加算。 */
        fun typeWithoutSnapshot(word: String, calls: List<LearningCall> = emptyList()): List<Entry> {
            text += word
            return queue.enqueue(Entry(word, calls), null)
        }
    }

    private fun composerOf(vararg words: String) = Composer().apply { words.forEach { type(it) } }

    @Test fun textStillSittingInTheInputKeepsItsLearning() {
        val composer = Composer()
        composer.type("明天开会", listOf(LearningCall.Input("明天开会", preceding = "我们说好", wordContext = "我们说好")))
        assertTrue(composer.queue.discardMissing(composer.text + "，别迟到").isEmpty())
        assertEquals(1, composer.queue.size)
    }

    @Test fun deletingTheMiddleWordDropsOnlyThatEntry() {
        val composer = composerOf("明天", "开会", "吧")
        assertEquals(listOf("开会"), composer.queue.discardMissing("明天吧").map { it.text })
        assertEquals(listOf("明天", "吧"), composer.queue.drain().map { it.text })
    }

    @Test fun rewritingTheMiddleWordDropsOnlyTheRewrittenEntry() {
        val composer = composerOf("明天", "开会", "吧")
        assertEquals(listOf("开会"), composer.queue.discardMissing("明天聚会吧").map { it.text })
        assertEquals(listOf("明天", "吧"), composer.queue.drain().map { it.text })
    }

    @Test fun deletingTheLaterCopyOfTheSameWordDropsOnlyThatCopy() {
        val composer = Composer()
        composer.type("好的", listOf(LearningCall.Input("好的")))
        composer.type("好的", listOf(LearningCall.Input("好的", preceding = "好的", previousCommit = "好的")))
        // 只剩一份「好的」：靠位置能认出留下的是先打的那一条，后打的这条判定为删掉。
        val dropped = composer.queue.discardMissing("好的")
        assertEquals(listOf(LearningCall.Input("好的", preceding = "好的", previousCommit = "好的")),
            dropped.single().calls)
        assertEquals(listOf(LearningCall.Input("好的")), composer.queue.drain().single().calls)
    }

    @Test fun bothCopiesStillPresentKeepsBothEntries() {
        val composer = composerOf("好的", "好的")
        assertTrue(composer.queue.discardMissing(composer.text).isEmpty())
        assertEquals(2, composer.queue.size)
    }

    @Test fun shortWordSwallowedByTheNextCommitDropsOnlyTheShortOne() {
        val composer = composerOf("的", "好的")
        // 「的」整个落在后一条「好的」里，删掉它不影响后一条。
        assertEquals(listOf("的"), composer.queue.discardMissing("好的").map { it.text })
        assertEquals(listOf("好的"), composer.queue.drain().map { it.text })
    }

    @Test fun growingTextDropsNothing() {
        val composer = composerOf("明天")
        assertTrue(composer.queue.discardMissing("明天开会").isEmpty())
        // 宿主在末尾补个空格也算变长，删除段为空。
        assertTrue(composer.queue.discardMissing("明天开会 ").isEmpty())
        assertEquals(1, composer.queue.size)
    }

    @Test fun deletingEverythingAndTypingSomethingElseDropsEveryEntry() {
        val composer = composerOf("明天", "开会", "吧")
        assertEquals(listOf("明天", "开会", "吧"), composer.queue.discardMissing("别的内容").map { it.text })
        assertEquals(0, composer.queue.size)
    }

    @Test fun deletingAndRetypingTheSameTextKeepsIt() {
        val composer = composerOf("明天开会")
        // 删空的当下取不到光标前的文字，核对不做判定；等原样打回来再核对，文字还在原处。
        assertTrue(composer.queue.discardMissing("").isEmpty())
        assertTrue(composer.queue.discardMissing(composer.text).isEmpty())
        assertEquals(1, composer.queue.size)
    }

    @Test fun missingInputMeansNoJudging() {
        val queue = PendingLearning()
        queue.enqueue(Entry("明天", emptyList()), "明天")
        assertTrue(queue.discardMissing(null).isEmpty())
        assertTrue(queue.discardMissing("").isEmpty())
        assertEquals(1, queue.size)
    }

    @Test fun missingSnapshotPositionsTheCommitAtTheEndOfTheSnapshot() {
        val composer = Composer()
        // 取不到快照时按追加定位：位置照样算得出来，删掉了就能判出来。
        composer.typeWithoutSnapshot("明天")
        assertEquals(listOf("明天"), composer.queue.discardMissing("别的内容").map { it.text })
        assertEquals(0, composer.queue.size)
    }

    @Test fun entriesWithoutTextAreNeverJudged() {
        val queue = PendingLearning()
        // 这次上屏根本没有文字（纯符号）：位置无从谈起，任何核对都保留。
        queue.enqueue(Entry("", listOf(LearningCall.Boundary(prefix = "明天", committed = "。"))), null)
        assertTrue(queue.discardMissing("别的内容").isEmpty())
        assertEquals(1, queue.size)
    }

    @Test fun confirmedClearDropsEverythingWithoutLookingAtPositions() {
        val composer = composerOf("明天", "开会")
        // 整框清空：光标前一个字不剩，挂起的整批直接丢，不必等下一次核对按整段判掉。
        assertEquals(listOf("明天", "开会"), composer.queue.discardAll().map { it.text })
        assertEquals(0, composer.queue.size)
    }

    @Test fun overflowLandsTheOldestEntriesInOrder() {
        val composer = Composer()
        repeat(12) { assertTrue(composer.type("第${it}条").isEmpty()) }
        assertEquals(12, composer.queue.size)
        assertEquals(listOf("第0条"), composer.type("第12条").map { it.text })
        assertEquals(12, composer.queue.size)
        assertEquals("第1条", composer.queue.drain().first().text)
    }
}
