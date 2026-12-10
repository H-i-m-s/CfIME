package com.kingzcheung.xime.tapmodel

/**
 * 这颗字母在 [Keyboards] 那套键位上的位置号。测试里写字母是为了看得懂，真正进模型的都是号。
 */
internal fun pos(letter: Char): Int = Keyboards.positions.getValue(letter)

/**
 * 按 [count] 次同一个位置的落点，缓冲填满时顺手结算一次。
 * 结算结果与分几批写无关（见 batchesMatchPerTapDecay），所以测试里这样分批不影响期望值。
 */
internal fun TapOffsetModel.recordEvery(position: Int, count: Int, dx: Float, dy: Float = 0f): TapOffsetModel {
    var left = count
    while (left > 0) {
        val chunk = minOf(left, config.bufferCapacity)
        repeat(chunk) { record(position, dx, dy) }
        flush()
        left -= chunk
    }
    return this
}

/** 同上，只是入口写字母：位置号由 [Keyboards] 那套键位换算。 */
internal fun TapOffsetModel.press(letter: Char, count: Int, dx: Float, dy: Float = 0f): TapOffsetModel =
    recordEvery(pos(letter), count, dx, dy)
