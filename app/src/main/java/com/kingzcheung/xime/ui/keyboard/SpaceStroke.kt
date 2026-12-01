package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset

/**
 * 26 键和九键空格起笔的控制器：手势那一半在 [SpaceKeyButton]，笔迹和判定结果那一半在键盘层。
 * 没有任何状态自己往外冒，四个回调都由键盘层给：
 * - [canTrigger] 能不能起笔。每次滑动瞬间才读一次，候选状态因此不会把整块键盘拖进重组。
 * - [onDrawingChanged] 这一笔开始 / 结束。结束时不管判出什么都调用。
 * - [onInkPoint] 新增一个墨水点（键盘根坐标）；null 表示擦掉这一笔的笔迹。
 * - [onStrokeTriggered] 一笔画完，交出判定的笔形。
 */
class SpaceStrokeController(
    val canTrigger: () -> Boolean,
    val onDrawingChanged: (Boolean) -> Unit,
    val onInkPoint: (Offset?) -> Unit,
    val onStrokeTriggered: (Char) -> Unit,
)

/**
 * 由 26 键和九键两处提供；数字页、符号页、手写页、笔画键盘取到 null，空格行为一点不变。
 * 用 static 版本：它只在开关打开、进入/离开能不能起笔的那些状态时才换值，不需要逐帧监听。
 */
internal val LocalSpaceStrokeController = staticCompositionLocalOf<SpaceStrokeController?> { null }

/**
 * 删除键删掉最后画的一笔（返回是否真删了）。提供方在键盘层（KeyboardView）：26 键、九键的删除键
 * 先问它，返回 true 就不发删除键；取到 null（数字、符号、手写、笔画页）就不做。
 */
internal val LocalStrokeFilterBackspace = staticCompositionLocalOf<(() -> Boolean)?> { null }

/**
 * 笔画删完、退格回到删编码时解锁一次：键盘层用它结束「这一下不再删编码」的状态，下一次按下才恢复。
 * 取到 null 就不做。
 */
internal val LocalStrokeDeleteRelease = staticCompositionLocalOf<(() -> Unit)?> { null }
