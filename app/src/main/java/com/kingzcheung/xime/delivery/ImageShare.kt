package com.kingzcheung.xime.delivery

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kingzcheung.xime.util.FileLogger

/**
 * 对外分享图片的唯一入口：优先交给在册目标的转发页，走不通时退回系统选择器。
 *
 * 与 [ImageDelivery] 的四档编排不同，这里不碰提交与剪贴板，只负责「把图片转给别的应用」。
 */
object ImageShare {
    private const val TAG = "ImageShare"

    sealed interface Result {
        /** 在册目标的转发页已经拉起来了，接下来由用户在那边选好友。 */
        data class HandedOff(val target: ImageForwardTarget) : Result

        /** 系统选择器已经弹出，接收方由用户自己挑。 */
        data object ChooserShown : Result

        /** 选择器也没能起来，设备上没有能接收图片的入口。 */
        data object NoReceiver : Result
    }

    fun share(context: Context, contentUri: Uri, preferredPackage: String?): Result {
        val target = ImageForwardTarget.byPackage(preferredPackage)
        if (target != null) {
            when (val forwarded = ImageForwarder.forward(context, contentUri, target.packageName)) {
                is ForwardResult.Started -> return Result.HandedOff(forwarded.target)
                // 在册但没起来（没装、没入口），以及理论上走不到的 NoTarget，一律退回选择器。
                is ForwardResult.LaunchFailed, ForwardResult.NoTarget -> Unit
            }
        }
        return showChooser(context, contentUri, preferredPackage)
    }

    private fun showChooser(context: Context, contentUri: Uri, preferredPackage: String?): Result {
        val send = Intent(Intent.ACTION_SEND).apply {
            // 通配 image/*：具体格式由接收方自己从流里读，免得某个接收方不认某个具体 MIME。
            type = ImageForwardIntent.MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newUri(context.contentResolver, "图片", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (!preferredPackage.isNullOrBlank()) {
            val targeted = Intent(send).setPackage(preferredPackage)
            if (targeted.resolveActivity(context.packageManager) != null) {
                send.setPackage(preferredPackage)
                // 显式指定包名后系统不会替我们带授权，得自己先给；给不出去不影响启动尝试，
                // 但接收方会拿到一张读不出来的图，所以这一行必须能看见。
                runCatching {
                    context.grantUriPermission(preferredPackage, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }.onFailure {
                    FileLogger.w(TAG, "读权限未授给 $preferredPackage（$contentUri），接收方可能读不到这张图", it)
                }
            }
        }
        val chooser = Intent.createChooser(send, "分享图片").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(chooser) }.fold(
            onSuccess = { Result.ChooserShown },
            onFailure = {
                FileLogger.w(TAG, "分享选择器启动失败：没有可接收图片的应用", it)
                Result.NoReceiver
            },
        )
    }
}
