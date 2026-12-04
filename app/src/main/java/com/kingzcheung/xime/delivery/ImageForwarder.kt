package com.kingzcheung.xime.delivery

import android.content.ComponentName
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
        probeEntry(context, target)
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
                    // 警告级：正式包里调试级日志不落盘，这几行是排查转发停在哪一步的唯一依据。
                    FileLogger.w(TAG, "已把 $contentUri 交给 ${target.packageName}（${target.entryClass}）转发")
                    ForwardResult.Started(target)
                },
                onFailure = {
                    // 起不来时要能分清是类不存在、没导出权限，还是别的原因，否则只能干猜。
                    FileLogger.w(TAG, "转发启动失败：${target.packageName}/${target.entryClass}", it)
                    ForwardResult.LaunchFailed(target, it)
                },
            )
    }

    /** 启动前先看一眼目标入口在不在、能不能被外部拉起，结果只写日志，不改变任何行为。 */
    private fun probeEntry(context: Context, target: ImageForwardTarget) {
        val name = ComponentName(target.packageName, target.entryClass)
        val info = runCatching { context.packageManager.getActivityInfo(name, 0) }.getOrNull()
        val verdict = when {
            info == null -> "查不到（没装、类已改名，或清单里没声明对该包的可见性）"
            !info.exported -> "存在但未导出，外部应用无法直接启动"
            else -> "存在且可外部启动"
        }
        FileLogger.w(TAG, "转发入口探测：${target.packageName}/${target.entryClass} → $verdict")
    }
}
