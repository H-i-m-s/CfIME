package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CandidateLeftContextTest {
    @Test fun staleHostSnapshotFallsBackToTheCommittedTextAssociationUses() {
        // 刚上屏“开会”，宿主还没回显：读回空串
        assertEquals("明天开会", CandidateLeftContext.resolve("", "明天开会", 16))
        // 宿主只回显了刚上屏之前的那一截
        assertEquals("明天开会", CandidateLeftContext.resolve("明天", "明天开会", 16))
        // 宿主只回显了刚上屏文本的前缀
        assertEquals("明天开会", CandidateLeftContext.resolve("明", "明天开会", 16))
        // 已知已上屏文字比窗口长时只取最后 length 个字
        assertEquals("请".repeat(16), CandidateLeftContext.resolve("", "请".repeat(25), 16))
    }

    @Test fun hostTextThatIsMoreCompleteWins() {
        // 进框时框里已有草稿，宿主读到的比已知的已上屏文字更长
        assertEquals("草稿明天开会", CandidateLeftContext.resolve("草稿明天开会", "明天开会", 16))
        // 已知文字后面宿主又多了字
        assertEquals("明天开会了", CandidateLeftContext.resolve("明天开会了", "明天开会", 16))
    }

    @Test fun hostTextConsistentWithTheKnownTextIsUsedAsIs() {
        assertEquals("明天开会", CandidateLeftContext.resolve("明天开会", "明天开会", 16))
        // 已知文字 25 字、宿主按窗口只读了最后 16 字：这是同一份文字，照旧用宿主读到的
        val known = "请".repeat(25)
        val hostWindow = known.takeLast(16)
        assertEquals(hostWindow, CandidateLeftContext.resolve(hostWindow, known, 16))
    }

    @Test fun movedCaretOrExternallyChangedTextFollowsTheHost() {
        assertEquals("今天下雨", CandidateLeftContext.resolve("今天下雨", "明天开会", 16))
        // 只和已知上文的后半截相同：不是“少最后一段”的旧快照，以宿主为准
        assertEquals("开会", CandidateLeftContext.resolve("开会", "明天开会", 16))
    }

    @Test fun withoutKnownTextOrUnreadableHostThereIsNothingToMerge() {
        assertEquals("", CandidateLeftContext.resolve("", "", 16))
        assertEquals("草稿", CandidateLeftContext.resolve("草稿", "", 16))
        // 宿主读不到：不拿已知文字顶替，按“没有历史”算
        assertNull(CandidateLeftContext.resolve(null, "明天开会", 16))
    }

    @Test fun restrictedTargetsHaveNoLeftContext() {
        // 键盘自己的输入框、密码框、九键分段没结束：一律没有上文，也不去读宿主
        val neverRead = { error("restricted target must not read host") }
        assertNull(CandidateLeftContext.read(internalTarget = true, t9Partial = false, secret = false,
            host = neverRead, known = "明天开会", length = 16))
        assertNull(CandidateLeftContext.read(internalTarget = false, t9Partial = false, secret = true,
            host = neverRead, known = "明天开会", length = 16))
        assertNull(CandidateLeftContext.read(internalTarget = false, t9Partial = true, secret = false,
            host = neverRead, known = "明天开会", length = 16))
        // 宿主读不到、读宿主抛异常：都按“没有历史”算
        assertNull(CandidateLeftContext.read(internalTarget = false, t9Partial = false, secret = false,
            host = { null }, known = "明天开会", length = 16))
        assertNull(CandidateLeftContext.read(internalTarget = false, t9Partial = false, secret = false,
            host = { throw IllegalStateException("dead remote") }, known = "明天开会", length = 16))
    }

    @Test fun readableHostGetsTheCorrectedLeftContext() {
        assertEquals("明天开会", CandidateLeftContext.read(internalTarget = false, t9Partial = false, secret = false,
            host = { "" }, known = "明天开会", length = 16))
        assertEquals("草稿", CandidateLeftContext.read(internalTarget = false, t9Partial = false, secret = false,
            host = { "草稿" }, known = "", length = 16))
    }
}
