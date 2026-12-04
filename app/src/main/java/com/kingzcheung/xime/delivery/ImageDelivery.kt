package com.kingzcheung.xime.delivery

import android.net.Uri
import android.view.inputmethod.InputContentInfo

/** 图片能走的四档通道，顺序就是从强到弱：先让输入框收下，再往外交给别人的转发页，最后才动系统剪贴板。 */
internal enum class DeliveryChannel {
    /** 作为输入内容直接提交给输入框，最理想的一档：图片进了宿主，用户什么都不用做。 */
    COMMIT_CONTENT,

    /** 交给外部应用的转发页，用户在那边自己完成发送。 */
    FORWARD,

    /** 写进系统剪贴板并触发一次粘贴，等于替用户按了粘贴键。 */
    CLIPBOARD_PASTE,

    /** 只写进系统剪贴板，剩下的交给用户自己粘。 */
    CLIPBOARD_ONLY,
}

internal sealed interface DeliveryOutcome {
    /** 图片已经在宿主的输入框里了。 */
    data object Delivered : DeliveryOutcome

    /** 图片连同一次转发请求一起交给了外部应用，成败由用户在那边决定。 */
    data class HandedOff(val target: ImageForwardTarget) : DeliveryOutcome

    /** 图片只落在系统剪贴板里，需要用户自己粘一下。 */
    data object Copied : DeliveryOutcome
}

/** 这一次实际生效的是哪一档，以及由此得到的结局。 */
internal data class DeliveryResult(val outcome: DeliveryOutcome, val channel: DeliveryChannel)

/**
 * 编排需要用到的那四件副作用，由服务层实现。
 *
 * 图片本身在构造时已经绑好，所以复制和粘贴都不带参数：一次投递只处理同一张图。
 */
internal interface DeliveryPorts {
    fun commit(content: InputContentInfo): Boolean

    fun forward(uri: Uri, packageName: String?): ForwardResult

    fun paste(): Boolean

    fun copyToClipboard()
}

/**
 * 把一次图片投递编成固定的四档尝试。
 *
 * 这里只做顺序判断，不碰任何 Android 接口：每一档的成败都由 [DeliveryPorts] 报告，
 * 所以这套编排可以脱离设备单独验证。一档确定失败才会走下一档，剪贴板最多写一次。
 */
internal class ImageDelivery(private val ports: DeliveryPorts) {
    fun deliver(content: InputContentInfo, packageName: String?): DeliveryResult {
        // QQ 系宿主对「提交内容」的回应是弹一张发不出去的确认页（它收下图片却停在那里），
        // 对「外部分享」才是正常的选人流程。所以对在册宿主把转发提到最前面。
        val forwardFirst = ImageForwardTarget.byPackage(packageName) != null
        if (!forwardFirst && ports.commit(content)) {
            return DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.COMMIT_CONTENT)
        }
        when (val forwarded = ports.forward(content.contentUri, packageName)) {
            is ForwardResult.Started ->
                return DeliveryResult(DeliveryOutcome.HandedOff(forwarded.target), DeliveryChannel.FORWARD)
            // 没装、没入口、起不来，对用户是同一件事：这一档过不去，接着往下试。
            ForwardResult.NoTarget, is ForwardResult.LaunchFailed -> Unit
        }
        // 转发都没成，再回头试提交：那是最后一根稻草，总比什么都不做要好。
        if (forwardFirst && ports.commit(content)) {
            return DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.COMMIT_CONTENT)
        }
        // 先写再粘，且只写这一次：粘贴失败也不用重写，剪贴板里那张图还是好的。
        ports.copyToClipboard()
        if (ports.paste()) {
            return DeliveryResult(DeliveryOutcome.Delivered, DeliveryChannel.CLIPBOARD_PASTE)
        }
        return DeliveryResult(DeliveryOutcome.Copied, DeliveryChannel.CLIPBOARD_ONLY)
    }
}
