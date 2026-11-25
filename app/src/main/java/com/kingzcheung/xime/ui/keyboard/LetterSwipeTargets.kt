package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** 一个字母键在键盘坐标里的矩形，以及它自己的上滑、下滑动作（已按角标开关、反向、自定义动作算好）。 */
internal class LetterSwipeTarget(
    val bounds: Rect,
    val onUp: (() -> Unit)?,
    val onDown: (() -> Unit)?,
)

/**
 * 字母键的上下滑目标表，坐标与键盘手写的手势坐标一致（键盘节点本地坐标）。
 * 键盘手写在延迟判定后按按下点查表，直接调按键自己的闭包：角标开关、反向、用户自定义的滑动动作
 * 都还是按键那一份，不复制逻辑。
 */
internal class LetterSwipeTargets {
    private val targets = mutableMapOf<Any, LetterSwipeTarget>()
    fun register(id: Any, target: LetterSwipeTarget) { targets[id] = target }
    fun unregister(id: Any) { targets.remove(id) }
    fun at(point: Offset): LetterSwipeTarget? = targets.values.firstOrNull { it.bounds.contains(point) }
}

/** 当前键盘的目标表；不在键盘里或没提供时为 null。 */
internal val LocalLetterSwipeTargets = staticCompositionLocalOf<LetterSwipeTargets?> { null }
