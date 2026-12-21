package com.kingzcheung.xime.service

/**
 * 键盘「设置」按钮红点的组合判定：优先显示未读新版本；没有未读更新时，统计开着且存在未读月报才亮。
 * [hasMonthlyReport] 只在需要时求值（读打字统计要碰磁盘，更新提醒或统计关掉时不必读）。
 */
internal fun settingsButtonAlert(
    unreadUpdate: Boolean,
    statsEnabled: Boolean,
    hasMonthlyReport: () -> Boolean,
): Boolean = unreadUpdate || (statsEnabled && hasMonthlyReport())
