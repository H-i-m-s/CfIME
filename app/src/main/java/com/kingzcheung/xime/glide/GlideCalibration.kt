package com.kingzcheung.xime.glide

import kotlin.math.abs

/**
 * 一笔滑行的起止落点（只留这两个触点，选词之前不落盘轨迹与上屏文字）。
 * 端点偏移的学习与排序（[learn]、[rank]）在此；本机自校准已统一走 [PersonalGlideCalibration]，
 * 旧的按上下文存盘的校准对象已删除，`GlideAlternatives.Entry.contact` 仍引用本类。
 */
class GlideEndpoints(
    private val profile: String, private val keyboard: GlideKeyboard,
    private val x0: Float, private val y0: Float, private val x1: Float, private val y1: Float,
    val original: String,
) {
    private fun error(key: Char, start: Boolean): Pair<Float, Float>? {
        val center = keyboard.centers[key] ?: return null
        val dx = ((if (start) x0 else x1) - center.first) / keyboard.keyUnit
        val dy = ((if (start) y0 else y1) - center.second) / keyboard.keyUnit
        return if (dx * dx + dy * dy <= 1f) dx to dy else null
    }

    // The same intended word can lose to different intermediate letters. Accumulate only
    // confirmed corrections for that code, not every time the decoder agrees with itself.
    private fun key(code: String): String {
        var fingerprint = 1125899906842597L
        for (c in code) fingerprint = fingerprint * 131 + c.code
        return "$profile/${keyboard.revision}/$fingerprint"
    }

    private fun offsets(code: String): FloatArray? {
        val start = error(code.first(), true) ?: return null
        val end = error(code.last(), false) ?: return null
        return floatArrayOf(start.first, start.second, end.first, end.second)
    }

    internal fun learn(chosen: String, previous: (String) -> String?, save: (String, String) -> Unit) {
        if (chosen.isEmpty() || chosen == original || abs(chosen.length - original.length) > 1 || (original.length < 4 && original.length != chosen.length)) return
        val sample = offsets(chosen) ?: return
        val id = key(chosen)
        val old = previous(id)?.split(',')?.mapNotNull(String::toFloatOrNull)?.takeIf { it.size == 5 }
        val n = old?.first()?.coerceIn(0f, 7f) ?: 0f
        if (old != null) for (i in sample.indices) sample[i] = (old[i + 1] * n + sample[i]) / (n + 1)
        save(id, (n + 1).toString() + "," + sample.joinToString(","))
    }

    internal fun rank(items: List<GlideCandidate>, read: (String) -> String?): List<GlideCandidate> {
        if (items.size < 2 || original.isEmpty()) return items
        var best = 0
        var cost = items.first().cost
        for (i in 1 until items.size) {
            val candidate = items[i]
            if (!candidate.listed || abs(candidate.word.length - original.length) > 1 ||
                candidate.cost - items[0].cost > .15f) continue
            val learned = read(key(candidate.word))?.split(',')?.mapNotNull(String::toFloatOrNull) ?: continue
            if (learned.size != 5 || learned[0] < 2f) continue
            val sample = offsets(candidate.word) ?: continue
            var distance = 0f
            for (j in sample.indices) distance += (sample[j] - learned[j+1]) * (sample[j] - learned[j+1])
            if (original.length < 4 && distance > .16f) continue
            val credit = .15f * (1f - distance).coerceIn(0f, 1f)
            if (credit > 0 && candidate.cost - credit < cost) {
                best = i
                cost = candidate.cost - credit
            }
        }
        if (best == 0) return items
        return items.toMutableList().apply { add(0, removeAt(best)) }
    }
}
