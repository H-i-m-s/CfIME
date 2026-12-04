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

    /** QQ 系宿主：先转发，成功了就不再碰提交。 */
    @Test fun aRegisteredHostForwardsBeforeItCommits() {
        val ports = RecordingPorts(commitResult = true, forwardResult = ForwardResult.Started(ImageForwardTarget.QQ))

        val result = ImageDelivery(ports).deliver(content, "com.tencent.mobileqq")

        assertEquals(DeliveryResult(DeliveryOutcome.HandedOff(ImageForwardTarget.QQ), DeliveryChannel.FORWARD), result)
        assertEquals(listOf("forward"), ports.calls)
    }

    /** QQ 系宿主：转发起不来时才回头试提交。 */
    @Test fun aRegisteredHostFallsBackToCommitWhenForwardingFails() {
        val ports = RecordingPorts(commitResult = true)

        val result = ImageDelivery(ports).deliver(content, "com.tencent.mobileqq")

        assertEquals(DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.COMMIT_CONTENT), result)
        assertEquals(listOf("forward", "commit"), ports.calls)
    }

    /** 不在册的宿主：先提交，成功了就结束。 */
    @Test fun anUnregisteredHostCommitsBeforeAnythingElseRuns() {
        val ports = RecordingPorts(commitResult = true)

        val result = ImageDelivery(ports).deliver(content, "com.example.notepad")

        assertEquals(DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.COMMIT_CONTENT), result)
        assertEquals(listOf("commit"), ports.calls)
    }

    /** 不在册的宿主：提交不成、转发无入口，落到剪贴板粘贴。 */
    @Test fun anUnregisteredHostFallsBackToAClipboardPaste() {
        val ports = RecordingPorts(pasteResult = true)

        val result = ImageDelivery(ports).deliver(content, "com.example.notepad")

        assertEquals(DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.CLIPBOARD_PASTE), result)
        assertEquals(listOf("commit", "forward", "copy", "paste"), ports.calls)
        assertEquals(1, ports.calls.count { it == "copy" })
    }

    /** 全都失败：图片留在剪贴板里，剪贴板只写一次。 */
    @Test fun aFailedPasteLeavesTheImageInTheClipboardForTheUser() {
        val ports = RecordingPorts(
            forwardResult = ForwardResult.LaunchFailed(ImageForwardTarget.TIM, IllegalStateException("no activity")),
        )

        val result = ImageDelivery(ports).deliver(content, "com.tencent.tim")

        assertEquals(DeliveryResult(DeliveryOutcome.Copied, DeliveryChannel.CLIPBOARD_ONLY), result)
        assertEquals(listOf("forward", "commit", "copy", "paste"), ports.calls)
        assertEquals(1, ports.calls.count { it == "copy" })
    }

    /** 同一条链上粘贴只在写剪贴板之后出现，且最多一次。 */
    @Test fun theClipboardIsWrittenOnceAndBeforeAnyPasteOnEveryPath() {
        val scenarios = listOf(
            RecordingPorts(commitResult = true),
            RecordingPorts(forwardResult = ForwardResult.Started(ImageForwardTarget.QQ)),
            RecordingPorts(pasteResult = true),
            RecordingPorts(),
        )

        scenarios.forEach { ports ->
            ImageDelivery(ports).deliver(content, "com.tencent.mobileqq")

            assertTrue("${ports.calls} 写了不止一次剪贴板", ports.calls.count { it == "copy" } <= 1)
            val copyAt = ports.calls.indexOf("copy")
            val pasteAt = ports.calls.indexOf("paste")
            if (copyAt >= 0 && pasteAt >= 0) {
                assertTrue("${ports.calls} 在写剪贴板之前就粘贴了", copyAt < pasteAt)
            }
        }
    }
}
