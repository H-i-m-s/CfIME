package com.kingzcheung.xime.delivery

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri

/**
 * 图片转发意图的构造：只把「一个图片地址 + 一个目标应用」变成一次显式分享。
 *
 * 不碰 Context，所以这里既不给权限、也不读文件、也不问文件在不在。
 * 那些事都要 Context，属于 [ImageForwarder] 那一层。
 */
object ImageForwardIntent {
    /** 通配：转发页只认「这是图片」，具体格式由接收方自己从流里读。 */
    const val MIME_TYPE = "image/*"

    /** 剪贴板数据的标签，接收方需要从剪贴板取地址时会看到它。 */
    const val CLIP_LABEL = "图片"

    fun create(contentUri: Uri, target: ImageForwardTarget): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            component = ComponentName(target.packageName, target.entryClass)
            putExtra(Intent.EXTRA_STREAM, contentUri)
            // ACTION_SEND 只带 EXTRA_STREAM 时，部分应用不看它、只看剪贴板。
            clipData = ClipData.newRawUri(CLIP_LABEL, contentUri)
            // 输入法自己不是前台 Activity，起外部页面必须带新任务标记。
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
