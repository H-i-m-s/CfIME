package com.kingzcheung.xime.platform

import android.os.Build
import android.view.Surface
import android.view.SurfaceControl
import android.view.Window

/**
 * 给一个窗口所在的画面直接报帧率（Android 12 起）。
 *
 * 为什么需要它：窗口属性里的 preferredRefreshRate 和 preferredDisplayModeId 是早先表达「我要高刷」的方式，
 * 官方从 Android 11 起就标注不推荐；有的系统（例如 HyperOS）收下这两个字段却不采纳，窗口照旧按低档合成。
 * 实测：窗口属性 preferredDisplayModeId 已经指向 120 的模式，dumpsys display 的 mActiveModeId 还是 60。
 * 从 Android 12 起官方给出的正路是给画面本身报帧率，系统会把它和同屏其它画面一起算，
 * 并且不再把 targetSdk 31 以上应用的渲染帧率擅自降到屏幕刷新率的分频。
 *
 * 传 null 表示撤掉这次投票、交还系统（等价于帧率 0）。
 */
internal object WindowFrameRate {
    /** 是否支持直接给画面报帧率。 */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * 给 [window] 的根画面报帧率。[rate] 为 null 时撤票。
     *
     * 用 [Surface.FRAME_RATE_COMPATIBILITY_DEFAULT]：普通界面（不是视频、不是游戏）该用这个，
     * FIXED_SOURCE 是留给视频的，用错会让系统把这一层当成固定帧率的视频源。
     * 用 [Surface.CHANGE_FRAME_RATE_ALWAYS]：要的就是立刻切，不满足于「只在无缝时切」。
     */
    fun vote(window: Window, rate: Float?) {
        // 直接写版本判断：属性形式的 supported 只是给外部查询用的，lint 认不出它对 API 的保护。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            val surfaceControl = window.decorView.rootSurfaceControl ?: return
            SurfaceControl.Transaction()
                .setFrameRate(
                    surfaceControl,
                    rate ?: 0f,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    Surface.CHANGE_FRAME_RATE_ALWAYS,
                )
                .apply()
        }
    }
}
