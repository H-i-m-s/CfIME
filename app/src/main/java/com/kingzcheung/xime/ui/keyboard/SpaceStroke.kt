package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset

/**
 * 26 键空格起笔的控制器：手势那一半在 [SpaceKeyButton]，笔迹和判定结果那一半在键盘层。
 * 没有任何状态自己往外冒，四个回调都由键盘层给：
 * - [canTrigger] 能不能起笔。每次滑动瞬间才读一次，候选状态因此不会把整块键盘拖进重组。
 * - [onDrawingChanged] 这一笔开始 / 结束。结束时不管判出什么都调用。
 * - [onInkPoint] 新增一个墨水点（键盘根坐标）；null 表示擦掉这一笔的笔迹。
 * - [onStrokeTriggered] 一笔画完，交出判定的笔形。
 */
internal class SpaceStrokeController(
    val canTrigger: () -> Boolean,
    val onDrawingChanged: (Boolean) -> Unit,
    val onInkPoint: (Offset?) -> Unit,
    val onStrokeTriggered: (Char) -> Unit,
)

/**
 * 只在 26 键那一处提供；九键、数字页、符号页、手写页、笔画键盘取到 null，空格行为一点不变。
 * 用 static 版本：它只在开关打开、进入/离开能不能起笔的那些状态时才换值，不需要逐帧监听。
 */
internal val LocalSpaceStrokeController = staticCompositionLocalOf<SpaceStrokeController?> { null }

/**
 * 候选页退格删掉最后画的一笔（返回是否真删了）。本单只定义，没人提供，取到 null 就不做。
 */
internal val LocalStrokeFilterBackspace = staticCompositionLocalOf<(() -> Boolean)?> { null }

/**
 * 笔画删完、退格回到删编码时解锁一次。本单只定义，没人提供，取到 null 就不做。
 */
internal val LocalStrokeDeleteRelease = staticCompositionLocalOf<(() -> Unit)?> { null }
