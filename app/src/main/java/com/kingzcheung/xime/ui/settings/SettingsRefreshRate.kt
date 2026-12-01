package com.kingzcheung.xime.ui.settings

import android.app.Activity
import android.view.Display
import com.kingzcheung.xime.platform.WindowFrameRate

/**
 * 设置页要高刷（用户 11-16：进设置锁 60 帧，只有开发者选项「强制停用动态刷新率」才 120；
 * 11-30：HyperOS 上改完仍是 60，实测窗口属性 preferredDisplayModeId 已经指向 120 的模式，
 * dumpsys display 的 mActiveModeId 还是 60，说明系统收了这个字段却没采纳）。
 *
 * 现在三种说法一起给：窗口的 preferredRefreshRate、preferredDisplayModeId，加上直接给画面报帧率。
 * 前两个是早先的表达方式，官方从 Android 11 起不推荐；第三个是 Android 12 起的正路。
 * 三者指向同一个目标（同分辨率下的最高档），系统认哪条都是同一个结果，不冲突。
 *
 * 只动设置这一处 Activity，键盘窗口由 [com.kingzcheung.xime.ui.keyboard.ImeHighRefresh] 管。
 */
internal object SettingsRefreshRate {
    data class Mode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

    /** 同分辨率里刷新率最高的模式；它就是当前模式或比当前不高时返回 null（不改）。 */
    fun pickHighest(current: Mode, modes: List<Mode>): Int? {
        val best = modes.filter { it.width == current.width && it.height == current.height }
            .maxByOrNull { it.refreshRate } ?: return null
        return best.id.takeIf { best.refreshRate > current.refreshRate + 0.5f }
    }

    /** 同分辨率里刷新率最高的模式本身，不看当前是多少：投票要一直投，不能因为“已经是最高”就不吭声。 */
    fun highestOf(current: Mode, modes: List<Mode>): Mode? =
        modes.filter { it.width == current.width && it.height == current.height }
            .maxByOrNull { it.refreshRate }

    fun apply(activity: Activity) {
        runCatching {
            @Suppress("DEPRECATION")
            val display: Display = activity.windowManager.defaultDisplay
            fun Display.Mode.toMode() = Mode(modeId, physicalWidth, physicalHeight, refreshRate)
            val best = highestOf(display.mode.toMode(), display.supportedModes.map { it.toMode() }) ?: return

            val window = activity.window
            val lp = window.attributes
            val changed = lp.preferredRefreshRate != best.refreshRate || lp.preferredDisplayModeId != best.id
            if (changed) {
                lp.preferredRefreshRate = best.refreshRate
                lp.preferredDisplayModeId = best.id
                window.attributes = lp
            }
            // onCreate 时根画面还没挂上，直接报帧率会拿到 null；等第一帧画完再报。
            window.decorView.post { WindowFrameRate.vote(window, best.refreshRate) }
        }
    }
}
