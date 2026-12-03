package com.kingzcheung.xime.delivery

import android.net.Uri
import android.view.inputmethod.InputContentInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class ImageDeliveryTest {
    private val uri: Uri = mock()
    private val content: InputContentInfo = mock { on { contentUri } doReturn uri }

    /** 记下每一次副作用调用的假实现，四件副作用的成败都由构造参数决定。 */
    private class RecordingPorts(
        private val commitResult: Boolean = false,
        private val forwardResult: ForwardResult = ForwardResult.NoTarget,
        private val pasteResult: Boolean = false,
    ) : DeliveryPorts {
        val calls = mutableListOf<String>()

        override fun commit(content: InputContentInfo): Boolean = commitResult.also { calls += "commit" }

        override fun forward(uri: Uri, packageName: String?): ForwardResult =
            forwardResult.also { calls += "forward" }

        override fun paste(): Boolean = pasteResult.also { calls += "paste" }

        override fun copyToClipboard() {
            calls += "copy"
        }
    }

    @Test fun aCommitEndsTheAttemptBeforeAnythingElseRuns() {
        val ports = RecordingPorts(commitResult = true)

        val result = ImageDelivery(ports).deliver(content, "com.tencent.mobileqq")

        assertEquals(DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.COMMIT_CONTENT), result)
        assertEquals(listOf("commit"), ports.calls)
    }

    @Test fun aStartedForwardEndsTheAttemptBeforeTheClipboardIsTouched() {
        val ports = RecordingPorts(forwardResult = ForwardResult.Started(ImageForwardTarget.QQ))

        val result = ImageDelivery(ports).deliver(content, "com.tencent.mobileqq")

        assertEquals(DeliveryResult(DeliveryOutcome.HandedOff(ImageForwardTarget.QQ), DeliveryChannel.FORWARD), result)
        assertEquals(listOf("commit", "forward"), ports.calls)
    }

    @Test fun aRefusedForwardFallsBackToAClipboardPaste() {
        val ports = RecordingPorts(pasteResult = true)

        val result = ImageDelivery(ports).deliver(content, "com.tencent.mm")

        assertEquals(DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.CLIPBOARD_PASTE), result)
        assertEquals(listOf("commit", "forward", "copy", "paste"), ports.calls)
        assertEquals(1, ports.calls.count { it == "copy" })
    }

    @Test fun aFailedPasteLeavesTheImageInTheClipboardForTheUser() {
        val ports = RecordingPorts(forwardResult = ForwardResult.LaunchFailed(ImageForwardTarget.TIM, IllegalStateException("no activity")))

        val result = ImageDelivery(ports).deliver(content, "com.tencent.tim")

        assertEquals(DeliveryResult(DeliveryOutcome.Copied, DeliveryChannel.CLIPBOARD_ONLY), result)
        assertEquals(listOf("commit", "forward", "copy", "paste"), ports.calls)
        assertEquals(1, ports.calls.count { it == "copy" })
    }

    @Test fun everyPathRunsTheChannelsInOrderAndNoneTwice() {
        val order = listOf("commit", "forward", "copy", "paste")
        val scenarios = listOf(
            RecordingPorts(commitResult = true),
            RecordingPorts(forwardResult = ForwardResult.Started(ImageForwardTarget.QQ)),
            RecordingPorts(pasteResult = true),
            RecordingPorts(),
        )

        scenarios.forEach { ports ->
            ImageDelivery(ports).deliver(content, "com.tencent.mobileqq")

            val positions = ports.calls.map { order.indexOf(it) }
            assertTrue("${ports.calls} 越过了还没失败的那一档", positions.zipWithNext().all { (a, b) -> a < b })
            assertEquals("${ports.calls} 重复调用了同一档", ports.calls.size, ports.calls.distinct().size)
        }
    }
}
