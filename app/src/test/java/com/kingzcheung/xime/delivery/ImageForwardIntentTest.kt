package com.kingzcheung.xime.delivery

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImageForwardIntentTest {
    private val uri = Uri.parse("content://com.sss.cfime.fileprovider/clipboard_images/1.png")

    @Test fun itSendsAWildcardImageToTheGivenEntry() {
        val intent = ImageForwardIntent.create(uri, ImageForwardTarget.QQ)

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/*", intent.type)
        assertEquals(
            ComponentName("com.tencent.mobileqq", "com.tencent.mobileqq.activity.JumpActivity"),
            intent.component,
        )
    }

    @Suppress("DEPRECATION")
    @Test fun theImageTravelsAsBothAStreamAndAClip() {
        val intent = ImageForwardIntent.create(uri, ImageForwardTarget.QQ)

        assertEquals(uri, intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        val clip = requireNotNull(intent.clipData)
        assertEquals("图片", clip.description.label)
        assertEquals(1, clip.itemCount)
        assertEquals(uri, clip.getItemAt(0).uri)
    }

    @Test fun itCarriesBothTheReadGrantAndTheNewTaskFlag() {
        val flags = ImageForwardIntent.create(uri, ImageForwardTarget.TIM).flags

        assertTrue(flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun everyTargetGetsItsOwnComponent() {
        ImageForwardTarget.entries.forEach { target ->
            assertEquals(
                ComponentName(target.packageName, "com.tencent.mobileqq.activity.JumpActivity"),
                ImageForwardIntent.create(uri, target).component,
            )
        }
    }
}
