package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import com.kingzcheung.xime.ui.theme.CyMotion
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.*
import kotlin.math.roundToInt

internal fun <T> keyboardPanelMotion(expanding: Boolean): TweenSpec<T> = CyMotion.panel(expanding)

internal data class HandwritingExpansion(val fraction: Float, val active: Boolean)

/**
 * Keep the full host and its normal app inset until the closing animation has actually finished.
 * [instant]：按记忆恢复全屏时直接全屏不播展开动画（11-05）；只有点「全屏手写」才动画展开，收起照旧动画。
 */
@Composable
internal fun rememberHandwritingExpansion(enabled: Boolean, expanded: Boolean, session: Long,
    instant: Boolean = false): HandwritingExpansion {
    val visibility = remember(enabled, session) { MutableTransitionState(false) }
    visibility.targetState = enabled && expanded
    val snapOpen = instant && visibility.targetState
    val transition = updateTransition(visibility, label = "handwriting-fullscreen")
    val fraction by transition.animateFloat(transitionSpec = {
        if (instant && targetState) snap<Float>() else keyboardPanelMotion(targetState)
    }, label = "handwriting-size") {
        if (it) 1f else 0f
    }
    return HandwritingExpansion(if (!enabled) 0f else if (snapOpen) 1f else fraction,
        enabled && (visibility.currentState || visibility.targetState || !visibility.isIdle))
}

/**
 * 面板比主体键盘多出来的那一截（dp），页面上有可调高度的面板时窗口跟着它长、退出时落回主体高度。
 *
 * 只有换页（[page] 变了）才播动画：[CyMotion.LONG_EXIT]（180 ms）走完，与关面板的时长一致，键盘不会先矮一截再长。
 * 其余让目标值变化的时刻直接到位，不播动画：第一次组合、窗口重新显示（[instant]）、横竖屏或分屏这类配置变化——
 * 这几种场合插值出来只会像键盘在抖；设置里改百分比、可用高度变了同理，落下一页再说。
 * 全屏手写、剪贴板拉满、实体键盘条、语音收起、调节尺寸时的额外高度由各自那段代码决定，传进来的 [target] 是 0。
 */
@Composable
internal fun rememberPanelExtraHeight(target: Int, page: Any?, instant: Boolean): Int {
    val configuration = LocalConfiguration.current
    val extra = remember { Animatable(target.toFloat()) }
    val first = remember { booleanArrayOf(true) }
    val lastPage = remember { arrayOf<Any?>(page) }
    val lastConfiguration = remember { arrayOf<Any?>(configuration) }
    LaunchedEffect(page, target, instant, configuration) {
        val value = target.toFloat()
        // 标记先记下再播动画：动画中途被新目标打断时，记账不能丢，否则下一帧会被当成第一次组合。
        val pageChanged = !first[0] && lastPage[0] != page
        val snapNow = first[0] || instant || lastConfiguration[0] != configuration
        first[0] = false
        lastPage[0] = page
        lastConfiguration[0] = configuration
        if (pageChanged && !snapNow) extra.animateTo(value, tween(CyMotion.LONG_EXIT, easing = CyMotion.Standard))
        else extra.snapTo(value)
    }
    return extra.value.roundToInt()
}
