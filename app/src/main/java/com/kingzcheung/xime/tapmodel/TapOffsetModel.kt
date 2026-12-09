package com.kingzcheung.xime.tapmodel

/**
 * 落点偏移模型：两层统计。纯 Kotlin，不碰 Android，电脑上能直接测。
 *
 * 存两份统计，每份三个量（样本数、横向偏移之和、纵向偏移之和）：
 * - 键层：26 个字母各一份，主模型；
 * - 全区：整块键盘一份，兜底。
 * 一次观测同时进这两处。取偏移时横纵各算一遍：
 * ```
 * offset_global = sum_g / (n_g + K_global)
 * offset_key    = (sum_k + K_key × offset_global) / (n_k + K_key)
 * ```
 * 键没有样本时分子是 K × 全区、分母是 K，结果严格等于全区；全都没数据就是 0。这是公式本身的
 * 性质，不是「样本超过多少才启用」的门槛：样本增加时从全区平滑过渡到这颗键自己的平均值。
 * 最后各自截断到 ±limit。
 *
 * 中间不设行层：按行切没有证据，中文拼音几乎用全部字母，每颗键迟早攒够自己的样本，行层只在
 * 很短的冷启动窗口里有分量，却会把一颗键的习惯漏给整行。
 *
 * 累加量用双精度：一颗键打上几十万下时，单精度会慢慢偏掉。
 */
class TapOffsetModel(
    val config: TapOffsetConfig = TapOffsetConfig(),
) {
    private var globalSamples = 0.0
    private val globalSums = DoubleArray(AXES)

    private val keySamples = DoubleArray(LETTERS)
    private val keySums = Array(AXES) { DoubleArray(LETTERS) }

    /**
     * 记一次观测。[dx]、[dy] 是归一化的落点偏移，[weight] 是这个样本算几次（同一批同类落点可以
     * 一次记多条）。只收 26 个小写字母：别的键没有「该往哪纠」这回事；非有限值、非正权重也不记，
     * 宁可少学，也不让坏数据把整层带偏。
     */
    fun observe(letter: Char, dx: Float, dy: Float, weight: Float = 1f) {
        if (!(weight > 0f) || !weight.isFinite() || !dx.isFinite() || !dy.isFinite()) return
        if (letter < 'a' || letter > 'z') return
        val w = weight.toDouble()
        globalSamples += w
        globalSums[HORIZONTAL] += dx * w
        globalSums[VERTICAL] += dy * w
        val key = letter - 'a'
        keySamples[key] += w
        keySums[HORIZONTAL][key] += dx * w
        keySums[VERTICAL][key] += dy * w
    }

    /** [letter] 这一下的横向偏移（已收缩、已截断）；不在 a-z 里时给 0。 */
    fun offsetX(letter: Char): Float = offset(letter, HORIZONTAL)

    /** [letter] 这一下的纵向偏移（已收缩、已截断）；不在 a-z 里时给 0。 */
    fun offsetY(letter: Char): Float = offset(letter, VERTICAL)

    private fun offset(letter: Char, axis: Int): Float {
        if (letter < 'a' || letter > 'z') return 0f
        val global = globalSums[axis] / (globalSamples + config.shrinkGlobal)
        val key = letter - 'a'
        val n = keySamples[key]
        val blended = if (n > 0.0) {
            (keySums[axis][key] + config.shrinkKey * global) / (n + config.shrinkKey)
        } else {
            global
        }
        val limit = config.limit
        return blended.toFloat().coerceIn(-limit, limit)
    }

    private companion object {
        const val HORIZONTAL = 0
        const val VERTICAL = 1
        const val AXES = 2
        const val LETTERS = 26
    }
}
