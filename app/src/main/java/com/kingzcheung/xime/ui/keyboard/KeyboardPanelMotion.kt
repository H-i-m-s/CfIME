package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import com.kingzcheung.xime.ui.theme.CyMotion
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.*

internal fun <T> keyboardPanelMotion(expanding: Boolean): TweenSpec<T> = CyMotion.panel(expanding)

internal data class HandwritingExpansion(val fraction: Float, val active: Boolean)

/**
 * 面板比主体键盘多出来的那一截此刻的状态。
 *
 * [target] 窗口停在的额外高度（dp，整数，不逐帧插值）：变高时立刻等于新目标，变矮时先留在原处，
 * 等收起动画走完才落到新目标。窗口只在这一步改高，动画期间不动它。
 * [fraction] 揭示进度：0 表示只露出主体键盘那一层，1 表示额外高度全部露出。额外高度为 0 时恒为 1。
 */
internal data class PanelExtraMotion(val target: Int, val fraction: Float)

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
 *
 * 动画只改一个数：已经露出多少 dp。窗口那一侧的高度取「目标」与「窗口现在停在哪里」里较大的那个，
 * 所以变高当帧就长到目标，变矮则留在原处，等进度收完才落下——整段过程里窗口只改一两次高度，
 * 中间的高度差由调用方在绘制阶段裁掉，键盘不会逐帧重排（见 [revealPanelTopClip]）。
 */
@Composable
internal fun rememberPanelExtraHeight(target: Int, page: Any?, instant: Boolean): PanelExtraMotion {
    val configuration = LocalConfiguration.current
    // 已经露出多少 dp。进度不单独存，除以下面那个高度就是进度，两个数天然对齐。
    val revealed = remember { Animatable(target.toFloat()) }
    // 窗口现在停在的额外高度。变高时当帧跟上，变矮时只在本轮动画走完之后才落。
    val occupied = remember { mutableIntStateOf(target) }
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
        // 先记下窗口已经长到哪：变高之后再换页要从这里往回收，不会先跳回主体高度。
        occupied.intValue = maxOf(target, occupied.intValue)
        // 打断时直接改朝新目标走，不排队：animateTo 从当前位置接着走。
        if (pageChanged && !snapNow) revealed.animateTo(value, tween(CyMotion.LONG_EXIT, easing = CyMotion.Standard))
        else revealed.snapTo(value)
        // 走到目标了才把窗口落到新高度。中途被打断时这行不会执行（协程已取消），窗口留在原处。
        occupied.intValue = target
    }
    val held = maxOf(target, occupied.intValue)
    val fraction = if (held <= 0) 1f else (revealed.value / held).coerceIn(0f, 1f)
    return PanelExtraMotion(held, fraction)
}

/**
 * 只在绘制阶段把内容顶部 [topDp] 那一截裁掉，其余照画；尺寸、布局、触摸一概不动。
 *
 * 换页时内容一次按最终高度排好，多出来的那一截先不画，再按揭示进度一帧帧放开，看起来像长出来/收回去，
 * 实际没有一帧改过窗口或容器高度。[topDp] 为 0 时原样返回：不加节点、不建图层，绘制结果与不加时完全一致。
 */
internal fun Modifier.revealPanelTopClip(topDp: Int): Modifier =
    if (topDp <= 0) this
    else drawWithContent {
        clipRect(top = topDp * density) { this@drawWithContent.drawContent() }
    }
