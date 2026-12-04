package com.kingzcheung.xime.delivery

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kingzcheung.xime.util.FileLogger

sealed interface ForwardResult {
    /** 转发页已经拉起来了，接下来交给用户在那边选好友。 */
    data class Started(val target: ImageForwardTarget) : ForwardResult

    /** 目标不在册：调用方没给包名，或者给的是我们不认识的包。 */
    data object NoTarget : ForwardResult

    /** 目标在册但没起来：多半是那个包没装，或者装了却没有这个入口类。 */
    data class LaunchFailed(val target: ImageForwardTarget, val cause: Throwable) : ForwardResult
}

/**
 * 把图片交给 [ImageForwardTarget] 里的某个应用去转发。
 *
 * 是一条只管「起没起来」的通道：不弹选择器，不退回按包名隐式分发，也不预先判断对方装没装。
 * 装没装这件事最后会以「起不来」的形式出现，由调用方决定要不要换一条路。
 */
object ImageForwarder {
    private const val TAG = "ImageForwarder"

    fun forward(context: Context, contentUri: Uri, packageName: String?): ForwardResult {
        val target = ImageForwardTarget.byPackage(packageName) ?: return ForwardResult.NoTarget
        // 显式指定组件时系统不会替我们带授权，得自己先给；给不出去也不影响后面的启动尝试，
        // 但转发页会拿到一张读不出来的图，界面只会表现为发送失败，所以这一行必须能看见。
        runCatching {
            context.grantUriPermission(target.packageName, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.onFailure {
            FileLogger.w(TAG, "读权限未授给 ${target.packageName}（$contentUri），转发页可能读不到这张图", it)
        }
        return runCatching { context.startActivity(ImageForwardIntent.create(contentUri, target)) }
            .fold(
                onSuccess = {
                    // 把图片交给别的应用是一个值得留痕的时刻，警告级保证正式包也能看见。
                    FileLogger.w(TAG, "已把 $contentUri 交给 ${target.packageName}（${target.entryClass}）转发")
                    ForwardResult.Started(target)
                },
                onFailure = {
                    FileLogger.w(TAG, "转发启动失败：${target.packageName}/${target.entryClass}", it)
                    ForwardResult.LaunchFailed(target, it)
                },
            )
    }
}
}
