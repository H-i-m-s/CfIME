package com.kingzcheung.xime.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 键盘「设置」按钮的未读新版本红点：支持更新、开着自动检查、版本比装着的新且没看过、没被跳过才亮。 */
class UpdateBadgeTest {

    private fun unread(
        supported: Boolean = true,
        autoCheck: Boolean = true,
        current: String = "1.16.0",
        available: String? = "1.16.1",
        seen: String? = null,
        skipped: String? = null,
    ) = unreadUpdateBadge(supported, autoCheck, current, available, seen, skipped)

    @Test
    fun newerUnseenReleaseShowsBadge() {
        assertTrue(unread())
    }

    @Test
    fun noAvailableOrNotNewerReleaseStaysSilent() {
        assertFalse(unread(available = null))
        assertFalse(unread(available = ""))
        assertFalse(unread(available = "1.16.0"))
        assertFalse(unread(available = "1.15.9"))
    }

    @Test
    fun elderOrStoreBuildNeverShowsBadge() {
        assertFalse(unread(supported = false))
    }

    @Test
    fun autoCheckOffHidesBadge() {
        assertFalse(unread(autoCheck = false))
    }

    @Test
    fun seenVersionClearsBadgeUntilANewerOneArrives() {
        assertFalse(unread(seen = "1.16.1"))
        assertFalse(unread(available = "1.16.1", seen = "1.17.0"))
        assertTrue(unread(available = "1.16.2", seen = "1.16.1"))
    }

    @Test
    fun skippedVersionStaysSilentAndALaterOneLightsAgain() {
        assertFalse(unread(available = "1.16.1", skipped = "1.16.1"))
        assertFalse(unread(available = "1.16.1", skipped = "1.16.3"))
        assertTrue(unread(available = "1.16.3", skipped = "1.16.1"))
    }

    @Test
    fun nextSeenVersionOnlyMovesForward() {
        assertNull(nextSeenUpdateBadgeVersion("1.16.1", ""))
        assertEquals("1.16.1", nextSeenUpdateBadgeVersion(null, "1.16.1"))
        assertEquals("1.16.1", nextSeenUpdateBadgeVersion("1.16.0", "1.16.1"))
        assertNull(nextSeenUpdateBadgeVersion("1.16.1", "1.16.1"))
        assertNull(nextSeenUpdateBadgeVersion("1.17.0", "1.16.1"))
    }

    @Test
    fun markingSeenClearsUnreadStateForThatVersion() {
        val seen = nextSeenUpdateBadgeVersion(seenVersion = null, version = "1.16.1")!!
        assertFalse(unread(seen = seen))
        assertTrue(unread(available = "1.16.2", seen = seen))
    }
}
