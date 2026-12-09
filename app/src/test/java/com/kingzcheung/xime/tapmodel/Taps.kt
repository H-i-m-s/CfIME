package com.kingzcheung.xime.tapmodel

/**
 * 按 [count] 次同一个落点，缓冲填满时顺手结算一次。
 * 结算结果与分几批写无关（见 batchesMatchPerTapDecay），所以测试里这样分批不影响期望值。
 */
internal fun TapOffsetModel.press(letter: Char, count: Int, dx: Float, dy: Float = 0f): TapOffsetModel {
    var left = count
    while (left > 0) {
        val chunk = minOf(left, config.bufferCapacity)
        repeat(chunk) { record(letter, dx, dy) }
        flush()
        left -= chunk
    }
    return this
}
