package com.kingzcheung.xime.keyboard

/**
 * 「长按删除速度」。按住删除键连删的间隔和振动的最小间隔一起换档。
 *
 * 2026-12-06：按用户要求，连删的振动改回「每删一下震一下」，振动间隔与连删间隔相同。
 * 之前是十月三十一日为了去掉「一下接一下连成一长串嗡」而改成隔两三下才震一次，
 * 现在的需求反过来：要密集。密度靠间隔追平连删，不靠加长单次振动。
 */
enum class DeleteRepeatSpeed(val label: String, val intervalMs: Long, val hapticGapMs: Long) {
    SLOW("慢", 60L, 60L),
    SLOWER("较慢", 45L, 45L),
    STANDARD("标准", 30L, 30L),
    FASTER("较快", 22L, 22L),
    FAST("快", 16L, 16L);

    /** 离上一下这么近的只能是连删，手指连点到不了；标准档是原来的 80 ms，慢档也不超过 100 ms，快速连点照常每下都振。 */
    val repeatGapMs: Long get() = minOf(intervalMs + 50L, 100L)

    companion object {
        const val KEY = "delete_repeat_speed"
        val DEFAULT = STANDARD
        fun fromName(name: String?): DeleteRepeatSpeed = entries.firstOrNull { it.name == name } ?: DEFAULT
        /** 设置页滑条的位置（0 = 慢）。 */
        fun fromIndex(index: Int): DeleteRepeatSpeed = entries[index.coerceIn(0, entries.lastIndex)]
    }
}
