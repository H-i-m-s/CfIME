package com.kingzcheung.xime.service

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class T9IdleOneTest {
    @Test fun idleDigitOneCommitsLiteralOneAndReportsHandled() = runBlocking {
        val committed = mutableListOf<String>()
        val handled = commitIdleT9One(hasPartial = false, engineIdle = { true }) { committed += it }
        assertTrue(handled)
        assertEquals(listOf("1"), committed)
    }

    @Test fun partialSelectionKeepsDigitOneAsSegmentation() = runBlocking {
        val committed = mutableListOf<String>()
        val handled = commitIdleT9One(hasPartial = true, engineIdle = { true }) { committed += it }
        assertFalse(handled)
        assertTrue(committed.isEmpty())
    }

    @Test fun queuedEngineWorkKeepsDigitOneAsSegmentation() = runBlocking {
        val committed = mutableListOf<String>()
        val handled = commitIdleT9One(hasPartial = false, engineIdle = { false }) { committed += it }
        assertFalse(handled)
        assertTrue(committed.isEmpty())
    }
}
