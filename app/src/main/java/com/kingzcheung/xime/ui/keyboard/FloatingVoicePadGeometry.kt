package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.FloatingVoiceOrbDirection
import com.kingzcheung.xime.settings.FloatingVoicePadPosition
import kotlin.math.abs
import kotlin.math.hypot

/** 悬浮语音小键盘定位像素结果（左上角坐标）。 */
internal data class VoicePadPixelOffset(val x: Float, val y: Float)

/** 按比例坐标计算悬浮语音小键盘在安全视口内的像素左上角。 */
internal fun resolveVoicePadOffset(
    hostWidthPx: Float,
    hostHeightPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
    position: FloatingVoicePadPosition,
    edgeMarginPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    bottomEdgeMarginPx: Float = edgeMarginPx,
): VoicePadPixelOffset {
    val minX = edgeMarginPx
    val maxX = (hostWidthPx - contentWidthPx - edgeMarginPx).coerceAtLeast(minX)
    val minY = (safeTopPx + edgeMarginPx).coerceAtLeast(edgeMarginPx)
    val maxY = (hostHeightPx - contentHeightPx - safeBottomPx - bottomEdgeMarginPx).coerceAtLeast(minY)
    val x = minX + (maxX - minX) * position.xFraction.coerceIn(0f, 1f)
    val y = minY + (maxY - minY) * position.yFraction.coerceIn(0f, 1f)
    return VoicePadPixelOffset(x, y)
}

/** 将拖动后的像素左上角夹紧到安全视口内。 */
internal fun clampVoicePadOffset(
    x: Float,
    y: Float,
    hostWidthPx: Float,
    hostHeightPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
    edgeMarginPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    bottomEdgeMarginPx: Float = edgeMarginPx,
): VoicePadPixelOffset {
    val minX = edgeMarginPx
    val maxX = (hostWidthPx - contentWidthPx - edgeMarginPx).coerceAtLeast(minX)
    val minY = (safeTopPx + edgeMarginPx).coerceAtLeast(edgeMarginPx)
    val maxY = (hostHeightPx - contentHeightPx - safeBottomPx - bottomEdgeMarginPx).coerceAtLeast(minY)
    return VoicePadPixelOffset(
        x = if (x.isFinite()) x.coerceIn(minX, maxX) else minX,
        y = if (y.isFinite()) y.coerceIn(minY, maxY) else minY,
    )
}

/** 将像素左上角换算回 0..1 比例坐标用于持久化。 */
internal fun voicePadFractionFromOffset(
    x: Float,
    y: Float,
    hostWidthPx: Float,
    hostHeightPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
    edgeMarginPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    bottomEdgeMarginPx: Float = edgeMarginPx,
): FloatingVoicePadPosition {
    val minX = edgeMarginPx
    val maxX = (hostWidthPx - contentWidthPx - edgeMarginPx).coerceAtLeast(minX)
    val minY = (safeTopPx + edgeMarginPx).coerceAtLeast(edgeMarginPx)
    val maxY = (hostHeightPx - contentHeightPx - safeBottomPx - bottomEdgeMarginPx).coerceAtLeast(minY)
    val fx = if (maxX > minX) ((x - minX) / (maxX - minX)).coerceIn(0f, 1f) else 0.5f
    val fy = if (maxY > minY) ((y - minY) / (maxY - minY)).coerceIn(0f, 1f) else 0.85f
    return FloatingVoicePadPosition(fx, fy)
}

/**
 * 语音悬浮窗 / 单钮球通用拖杆位置判定（带滞回防抖，仅在非拖动时调用）：
 * - 当底部距下边沿余量 < [handleHeightPx]（且上方有足够空间放拖杆）时，松手后拖杆翻到正上方，使本体可直接贴屏幕底边；
 * - 当往上拖至底部余量 >= [handleHeightPx] + [hysteresisPx] 后松手，拖杆归位到正下方。
 */
internal fun resolveVoiceOrbHandleAbove(
    orbTopPx: Float,
    orbHeightPx: Float,
    hostHeightPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    edgeMarginPx: Float,
    handleHeightPx: Float,
    hysteresisPx: Float,
    currentlyAbove: Boolean,
    bottomEdgeMarginPx: Float = edgeMarginPx,
): Boolean {
    val topSpacePx = orbTopPx - (safeTopPx + edgeMarginPx)
    if (topSpacePx < handleHeightPx) return false
    val bottomSpacePx = (hostHeightPx - safeBottomPx - bottomEdgeMarginPx) - (orbTopPx + orbHeightPx)
    return if (currentlyAbove) {
        bottomSpacePx < handleHeightPx + hysteresisPx
    } else {
        bottomSpacePx < handleHeightPx
    }
}

/** 单钮球四向滑动方向判定；未达阈值时返回 null。 */
internal fun classifyVoiceOrbSwipe(
    dx: Float,
    dy: Float,
    thresholdPx: Float,
): FloatingVoiceOrbDirection? {
    val dist = hypot(dx, dy)
    if (dist < thresholdPx) return null
    return if (abs(dx) >= abs(dy)) {
        if (dx < 0f) FloatingVoiceOrbDirection.LEFT else FloatingVoiceOrbDirection.RIGHT
    } else {
        if (dy < 0f) FloatingVoiceOrbDirection.UP else FloatingVoiceOrbDirection.DOWN
    }
}

/** 录音中手指滑出取消半径则进入红色取消提醒态。 */
internal fun isVoicePadCancelArmed(
    dx: Float,
    dy: Float,
    cancelRadiusPx: Float,
): Boolean = hypot(dx, dy) >= cancelRadiusPx

/** 录音中按距离给取消提示渐变进度（0..1）。 */
internal fun voicePadCancelPull(
    dx: Float,
    dy: Float,
    cancelRadiusPx: Float,
): Float {
    if (cancelRadiusPx <= 0f) return 0f
    return (hypot(dx, dy) / cancelRadiusPx).coerceIn(0f, 1f)
}

/** 长按录音开启上下滑分流时的松手判定结果。 */
internal enum class VoiceHoldSwipeOutcome { NONE, SEND, CANCEL }

/**
 * 长按录音上下滑分流判定：
 * - [reverse] == false（默认）：上滑超过 [thresholdPx] 为发送，下滑超过 [thresholdPx] 为取消；
 * - [reverse] == true：下滑发送，上滑取消；
 * - 水平位移大于竖直位移或未达阈值时返回 NONE（松手仅上屏不发送）。
 */
internal fun classifyVoiceHoldSwipe(
    dx: Float,
    dy: Float,
    thresholdPx: Float,
    reverse: Boolean,
): VoiceHoldSwipeOutcome {
    if (thresholdPx <= 0f) return VoiceHoldSwipeOutcome.NONE
    if (abs(dy) < thresholdPx || abs(dy) < abs(dx) * 0.85f) return VoiceHoldSwipeOutcome.NONE
    val swipedUp = dy < 0f
    val isSend = if (reverse) !swipedUp else swipedUp
    return if (isSend) VoiceHoldSwipeOutcome.SEND else VoiceHoldSwipeOutcome.CANCEL
}

/**
 * 单钮球滑动距离连删步数：沿主方向滑过 [triggerPx] 后先记第 1 步，
 * 之后每多滑 [stepPx] 额外记 1 步。
 */
internal fun voiceOrbDistanceDeleteSteps(
    directionalDistancePx: Float,
    triggerPx: Float,
    stepPx: Float,
): Int {
    if (directionalDistancePx < triggerPx || stepPx <= 0f) return 0
    return 1 + ((directionalDistancePx - triggerPx) / stepPx).toInt()
}
