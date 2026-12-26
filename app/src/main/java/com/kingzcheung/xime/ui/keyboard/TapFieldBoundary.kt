package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * 把一颗非字母键登记成落点校准的「划界键」（见 [LetterGeometry.placeBoundary]）：只进几何与最近键竞争，
 * 不接改判、不记样本。
 *
 * [slotKey] 必须在同屏每个物理槽位各自唯一且稳定：同一颗键重复上报同一矩形不会动版本号，但不同位置的
 * 两个键撞了同一个 [slotKey]，后写的矩形会把先写的覆盖掉——所以唯一标识由具体摆放处（行、列、侧栏侧与
 * 序号）拼出来，不在复用的键 lambda 里写死。内置键帽文字会随 Shift / 中英变，不能当标识。
 *
 * 只在落点校准参与的键盘上生效：开关关着、这套布局不支持（[LocalTapFieldCalibration] 为 null）、
 * 或这棵子树被特意摘了几何（分体右半补上的镜像键）时一次都不量。坐标口径与字母键相同
 * （见 [com.kingzcheung.xime.ui.keyboard.KeyButton]：悬浮键盘卡片坐标优先，否则键盘根坐标）。
 */
@Composable
internal fun Modifier.reportTapBoundary(slotKey: String, label: String = ""): Modifier {
    if (slotKey.isEmpty() || LocalTapFieldCalibration.current == null) return this
    val geometry = LocalLetterGeometry.current ?: return this
    val dragSpace = LocalKeyDragSpace.current
    return this.onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInRoot()
        val rect = if (dragSpace.card == null) bounds else dragSpace.bounds(coordinates)
        geometry.placeBoundary(slotKey, rect, label)
    }
}
