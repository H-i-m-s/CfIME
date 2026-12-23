package com.kingzcheung.xime.delivery

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImageShareTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val authority = "com.sss.cfime.fileprovider"
    private val uri = Uri.parse("content://com.sss.cfime.fileprovider/clipboard_images/1.png")

    /**
     * ClipData.newUri 会向 ContentResolver 要 MIME 类型，Robolectric 会落到清单里的 FileProvider。
     * FileProvider 判路径归属时拿正斜杠拼出的根去比对路径，Windows 主机上路径分隔符是反斜杠，
     * 必然报 "Resolved path jumped beyond configured root"。挂一个只答类型的替身隔离宿主机的路径分隔符。
     */
    @Before fun answerImageTypeWithoutFileProvider() {
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ) = null
            override fun getType(uri: Uri) = "image/png"
            override fun insert(uri: Uri, values: ContentValues?) = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        }
        provider.attachInfo(app, ProviderInfo().apply { authority = this@ImageShareTest.authority })
        ShadowContentResolver.registerProviderInternal(authority, provider)
    }

    /** 让指定的启动步骤失败的上下文，其余操作照旧落到真上下文。转发页意图带组件，选择器不带，借此区分两步。 */
    private class ProbeContext(
        base: Context,
        private val failForwardLaunch: Boolean = false,
        private val failChooserLaunch: Boolean = false,
    ) : ContextWrapper(base) {
        override fun startActivity(intent: Intent) {
            val isForwardPage = intent.component != null
            if (isForwardPage && failForwardLaunch) throw ActivityNotFoundException("no forward page for ${intent.component}")
            if (!isForwardPage && failChooserLaunch) throw ActivityNotFoundException("no chooser")
            super.startActivity(intent)
        }
    }

    /** 取出选择器里包着的那个分享意图。 */
    private fun Intent.chooserTarget(): Intent = requireNotNull(getParcelableExtra(Intent.EXTRA_INTENT))

    @Test fun aRegisteredTargetHandsOffToItsForwardPage() {
        assertEquals(
            ImageShare.Result.HandedOff(ImageForwardTarget.QQ),
            ImageShare.share(app, uri, "com.tencent.mobileqq"),
        )

        val started = requireNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(Intent.ACTION_SEND, started.action)
        assertEquals(
            ComponentName("com.tencent.mobileqq", "com.tencent.mobileqq.activity.JumpActivity"),
            started.component,
        )
    }

    @Test fun aFailedForwardFallsBackToTheChooser() {
        val result = ImageShare.share(ProbeContext(app, failForwardLaunch = true), uri, "com.tencent.tim")

        assertEquals(ImageShare.Result.ChooserShown, result)
        val started = requireNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        val send = started.chooserTarget()
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(ImageForwardIntent.MIME_TYPE, send.type)
        assertEquals(uri, send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertNotNull(send.clipData)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test fun anUnknownOrBlankPackageGoesStraightToTheChooser() {
        for (preferred in listOf("com.tencent.mm", null, "")) {
            assertEquals(ImageShare.Result.ChooserShown, ImageShare.share(app, uri, preferred))

            val started = requireNotNull(shadowOf(app).nextStartedActivity)
            assertEquals(Intent.ACTION_CHOOSER, started.action)
            val send = started.chooserTarget()
            assertEquals(ImageForwardIntent.MIME_TYPE, send.type)
            assertEquals(uri, send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            // Robolectric 里没有装任何能收图片的应用，收窄判断不会通过。
            assertNull(send.`package`)
        }
    }

    @Test fun aFailedChooserLaunchComesBackAsNoReceiver() {
        val result = ImageShare.share(ProbeContext(app, failChooserLaunch = true), uri, null)

        assertEquals(ImageShare.Result.NoReceiver, result)
    }
}
