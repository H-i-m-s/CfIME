package com.kingzcheung.xime.delivery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageForwardTargetTest {
    @Test fun theThreePackagesMapToTheirOwnEntry() {
        assertEquals(ImageForwardTarget.QQ, ImageForwardTarget.byPackage("com.tencent.mobileqq"))
        assertEquals(ImageForwardTarget.QQ_LITE, ImageForwardTarget.byPackage("com.tencent.qqlite"))
        assertEquals(ImageForwardTarget.TIM, ImageForwardTarget.byPackage("com.tencent.tim"))
    }

    @Test fun theThreeShareTheSameEntryClass() {
        val entryClasses = ImageForwardTarget.entries.map { it.entryClass }.distinct()

        assertEquals(listOf("com.tencent.mobileqq.activity.JumpActivity"), entryClasses)
    }

    @Test fun eachTargetHasItsOwnDisplayName() {
        assertEquals("QQ", ImageForwardTarget.QQ.displayName)
        assertEquals("QQ 轻聊版", ImageForwardTarget.QQ_LITE.displayName)
        assertEquals("TIM", ImageForwardTarget.TIM.displayName)
    }

    @Test fun nothingElseIsATarget() {
        assertNull(ImageForwardTarget.byPackage(null))
        assertNull(ImageForwardTarget.byPackage(""))
        assertNull(ImageForwardTarget.byPackage("com.tencent.mm"))
        assertNull(ImageForwardTarget.byPackage("com.tencent.mobileqq.activity.JumpActivity"))
    }
}
