package com.kingzcheung.xime.radical

import com.kingzcheung.xime.glide.GlideKeyboard
import kotlin.math.hypot
import kotlin.math.min

/**
 * 滑行轨迹 → 部件码字母串。只做几何，不做任何语言判断。
 *
 * 拆字的部件码是任意小写字母串（baishao、ren、kou…），没有音节可切，也没有词表可比：
 * 拼音滑行那条带音节约束和语言模型，英文滑行那条带词表，套到部件码上只会把码纠正成读音相近的词。
 * 所以这里只保留最轻的一层：采样点落在哪个字母键上 → 相邻去重 → 截断。
 *
 * 键位只从 [GlideKeyboard] 取（各字母键的键心与键宽），不另造坐标系统：
 * 轨迹和键位本来就同在键盘卡片坐标里（见 KeyboardLayout 里滑行的坐标原点）。
 *
 * 纯计算：不读状态、不碰 Context、不查索引，可以在后台线程调用。
 */
internal object RadicalGlidePath {
    /** 采样点少于这么多当没滑（手指点一下就走）。 */
    private const val MIN_SAMPLES = 3

    /** 整笔路程短于这么多键宽当没滑：点按也会走到抬手这一步，手指几乎没动。 */
    private const val MIN_PATH_KEYS = 0.5f

    /** 采样点离最近的字母键心在这个范围内才算落在该键上（单位：键宽）。 */
    private const val CAPTURE_KEYS = 0.9f

    /** 来回抖的判定：中间那一段最深也得进到离自己键心这么近，才算真的划过（单位：键宽）。 */
    private const val JITTER_DEPTH_KEYS = 0.4f

    /** 来回抖的判定：中间那一段从上一个字母走过来的路程短于这么多键宽，才可能是蹭了一下（单位：键宽）。 */
    private const val JITTER_PATH_KEYS = 1.0f

    /** 一段落在同一个键上的连续采样：[path] 是从上一个字母的点走到本段的路程，[closest] 是离键心最近的距离。 */
    private class Run(val letter: Char, var path: Float, var closest: Float)

    /**
     * 把一条轨迹换成部件码。
     *
     * 返回纯小写字母串，长度不超过 [maxLength]（默认就是拆字编码的上限）。
     * 轨迹太短（点一下就走）返回空串，调用方当作没滑。
     */
    fun letters(
        xs: FloatArray,
        ys: FloatArray,
        keyboard: GlideKeyboard,
        maxLength: Int = MAX_CODE_LENGTH,
    ): String {
        val count = min(xs.size, ys.size)
        if (maxLength <= 0 || count < MIN_SAMPLES) return ""
        val centers = keyboard.centers
        if (centers.isEmpty()) return ""
        val unit = keyboard.keyUnit
        val radius = CAPTURE_KEYS * unit

        // 手指有没有真的走过一段：点按留下的几个点几乎重合，不按滑行算。
        var travel = 0f
        for (i in 1 until count) travel += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        if (travel < MIN_PATH_KEYS * unit) return ""

        // 先按采样点落在哪个键上切成段。落在空格、删除、回车、标点上的点（离所有字母键心都远）直接跳过，
        // 序列从这一段接着往下走，不因为经过非字母键就断开。
        val runs = ArrayList<Run>(count)
        var previous = '\u0000'
        var since = 0f
        for (i in 0 until count) {
            if (i > 0) since += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            var hit = '\u0000'
            var distance = radius
            for ((letter, center) in centers) {
                if (letter < 'a' || letter > 'z') continue
                val d = hypot(xs[i] - center.first, ys[i] - center.second)
                if (d <= distance) {
                    distance = d
                    hit = letter
                }
            }
            if (hit == '\u0000') continue
            if (hit == previous) {
                // 同一个键上的连续点只算一个字母；顺手记下这一段离键心最近到了哪儿。
                val run = runs[runs.size - 1]
                if (distance < run.closest) run.closest = distance
                since = 0f
                continue
            }
            runs += Run(hit, since, distance)
            previous = hit
            since = 0f
        }
        if (runs.isEmpty()) return ""

        // 相邻去重之外再挡一次抖动：A→B→A 里 B 那一段又浅又短（只在键缝附近蹭），不算划过 B。
        // 真划过去的，B 那一段会摸到键心附近，留下。
        val kept = ArrayList<Run>(runs.size)
        for (run in runs) {
            val last = kept.lastOrNull()
            val before = if (kept.size >= 2) kept[kept.size - 2] else null
            if (last != null && before != null && last.letter != run.letter && run.letter == before.letter &&
                last.closest > JITTER_DEPTH_KEYS * unit && last.path < JITTER_PATH_KEYS * unit
            ) {
                kept.removeAt(kept.size - 1)
                before.path += last.path + run.path
                if (run.closest < before.closest) before.closest = run.closest
                continue
            }
            kept += run
        }

        val out = StringBuilder(min(kept.size, maxLength))
        for (run in kept) {
            if (out.length >= maxLength) break
            out.append(run.letter)
        }
        return out.toString()
    }
}
