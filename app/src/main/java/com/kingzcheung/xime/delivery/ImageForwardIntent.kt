package com.kingzcheung.xime.delivery

import android.content.ComponentName
import android.content.Intent
import android.net.Uri

/**
 * 图片转发意图的构造：只把「一个图片地址 + 一个目标应用」变成一次显式分享。
 *
 * 刻意不附剪贴板数据：附了它，QQ 会当作「收件人已经指定」，跳过选人列表，
 * 直接给出一个带号码的送达确认页，而那个号码在 QQ 里无效，发送按钮按下去没有反应。
 * 只留图片地址时，QQ 打开的是最近转发与最近聊天的选人列表。
 * 读权限由 [ImageForwarder] 显式授予，不依赖系统对剪贴板数据的自动授权。
 */
object ImageForwardIntent {
    /** 通配：转发页只认「这是图片」，具体格式由接收方自己从流里读。 */
    const val MIME_TYPE = "image/*"

    fun create(contentUri: Uri, target: ImageForwardTarget): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            component = ComponentName(target.packageName, target.entryClass)
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    // 与讯飞交给 QQ 时用的组合一致：复用栈上已有的 QQ，而不是再压一个新任务。
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
}
