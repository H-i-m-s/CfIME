package com.kingzcheung.xime.delivery

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImageForwarderTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val uri = Uri.parse("content://com.sss.cfime.fileprovider/clipboard_images/1.png")

    /** 让某一步照指定方式失败的上下文；其余操作照旧落到真上下文。 */
    private class ProbeContext(
        base: Context,
        private val grantFails: Boolean = false,
        private val launchFails: Boolean = false,
    ) : ContextWrapper(base) {
        override fun grantUriPermission(toPackage: String, uri: Uri, modeFlags: Int) {
            if (grantFails) throw SecurityException("no provider for $uri")
            super.grantUriPermission(toPackage, uri, modeFlags)
        }

        override fun startActivity(intent: Intent) {
            if (launchFails) throw ActivityNotFoundException("no activity for ${intent.component}")
            super.startActivity(intent)
        }
    }

    @Test fun anUnknownPackageHasNoTargetAndStartsNothing() {
        assertEquals(ForwardResult.NoTarget, ImageForwarder.forward(app, uri, "com.tencent.mm"))
        assertEquals(ForwardResult.NoTarget, ImageForwarder.forward(app, uri, null))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun aKnownPackageOpensItsForwardPage() {
        assertEquals(ForwardResult.Started(ImageForwardTarget.QQ), ImageForwarder.forward(app, uri, "com.tencent.mobileqq"))

        val started = requireNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(Intent.ACTION_SEND, started.action)
        assertEquals(
            ComponentName("com.tencent.mobileqq", "com.tencent.mobileqq.activity.JumpActivity"),
            started.component,
        )
        val flags = started.flags
        assertTrue(flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun aLaunchFailureComesBackAsAResultInsteadOfCrashing() {
        val result = ImageForwarder.forward(ProbeContext(app, launchFails = true), uri, "com.tencent.tim")

        val failed = requireNotNull(result as? ForwardResult.LaunchFailed)
        assertEquals(ImageForwardTarget.TIM, failed.target)
        assertTrue(failed.cause is ActivityNotFoundException)
    }

    @Test fun aRefusedGrantDoesNotStopTheLaunch() {
        val probe = ProbeContext(app, grantFails = true)

        assertEquals(ForwardResult.Started(ImageForwardTarget.QQ), ImageForwarder.forward(probe, uri, "com.tencent.mobileqq"))
        assertEquals(ImageForwardTarget.QQ.packageName, shadowOf(app).nextStartedActivity?.component?.packageName)
    }
}
