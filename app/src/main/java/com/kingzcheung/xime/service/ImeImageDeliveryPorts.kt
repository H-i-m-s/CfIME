package com.kingzcheung.xime.service

import android.content.Intent
import android.net.Uri
import android.view.inputmethod.InputContentInfo
import com.kingzcheung.xime.clipboard.ClipboardImage
import com.kingzcheung.xime.delivery.DeliveryPorts
import com.kingzcheung.xime.delivery.ForwardResult
import com.kingzcheung.xime.delivery.ImageForwarder

/**
 * 一次剪贴板图片投递要用到的四件副作用，全部落在输入法服务上。
 *
 * 图片在构造时绑定：一次投递一个实例，复制和粘贴不必再传参，也就不会两次投递串到同一张图上。
 */
internal class ImeImageDeliveryPorts(
    private val service: XimeInputMethodService,
    private val image: ClipboardImage,
) : DeliveryPorts {
    /** 与原来的贴图方法同一套判定：取当前连接与输入框，授读权限（失败不影响），再交给协议层。 */
    override fun commit(content: InputContentInfo): Boolean {
        val connection = service.currentInputConnection ?: return false
        val editor = service.currentInputEditorInfo ?: return false
        runCatching {
            service.grantUriPermission(editor.packageName, content.contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return ImagePasteProtocol.commit(connection, editor, content)
    }

    override fun forward(uri: Uri, packageName: String?): ForwardResult =
        ImageForwarder.forward(service, uri, packageName)

    /**
     * 现取连接，不复用投递开始时的那个：走到这一档说明可能刚试过转发，
     * 那一步已经把外部页面拉起来了，旧连接这时多半已经失效。
     */
    override fun paste(): Boolean = runCatching {
        service.currentInputConnection?.performContextMenuAction(android.R.id.paste) == true
    }.getOrDefault(false)

    override fun copyToClipboard() {
        service.clipboardManager.copyImageUriToSystemClipboard(image)
    }
}
