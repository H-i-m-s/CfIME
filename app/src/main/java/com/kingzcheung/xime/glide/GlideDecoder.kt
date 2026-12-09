package com.kingzcheung.xime.glide

import kotlin.math.sqrt
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * 英文滑行识别：把手指轨迹与词表中每个词“经过各字母键中心”的折线比较。
 *
 * 坐标统一除以键宽 [GlideKeyboard.keyUnit]，轨迹与模板都按弧长重采样到 [SAMPLES] 点，
 * 先用起点、终点距离筛掉绝大多数词，再对剩余词做带约束的 DTW；
 * 形状代价加上起止点偏差和词频先验（按 english.txt 的频率排名）排序。
 * 相邻重复字母合并（hello 与 helo 轨迹相同），同一轨迹的词按词频区分。
 * 源自 tools/glide_lab 的离线基线，只返回候选，不提交文字。
 */
class GlideKeyboard(val keyUnit: Float, val centers: Map<Char, Pair<Float, Float>>) {
    init {
        require(keyUnit.isFinite() && keyUnit > 0f)
    }

    /** 同一布局（键位置按 1/8 键宽量化）复用模板。 */
    val revision: Int = centers.entries.sortedBy { it.key }.fold(17) { hash, (key, point) ->
        31 * (31 * (31 * hash + key.code) + (point.first / keyUnit * 8f).toInt()) + (point.second / keyUnit * 8f).toInt()
    }
}

/**
 * [cost] 含词频先验，用来排序；[shape] 只算轨迹（形状与起止点），按上下文重排时与双词表相加。
 * [listed]：编码在滑行词表里（雾凇常用词）；按音节拼出来的词表外编码为假。
 * [longReserved]：双拼长句在末尾预留到的名额；只影响后级整句重排送不送进预演池、排第几位，
 * 不参与排序，也不改变最终上屏选择。
 */
data class GlideCandidate(
    val word: String,
    val cost: Float,
    val shape: Float = cost,
    val listed: Boolean = true,
    val longReserved: Boolean = false,
)

/**
 * 中文滑行首选之后给的备选编码：只要词表里的（11-16：「你吗斯里克」「你吗思路个」这种按音节拼出来、
 * 词库里没有的串，Rime 只能逐字凑句，不能当备选）。首选照旧交给 Rime，和点按打字一样。
 */
fun chineseGlideAlternatives(candidates: List<GlideCandidate>): List<String> =
    candidates.drop(1).filter { it.listed }.map { it.word }

/**
 * [maxEndpoint]：起点、终点离词的首末键中心最远多少（单位：键宽）；九键的键大、键少，收紧到不含上下相邻键，
 * 否则每次要比对的词多好几倍。
 */
class GlideDecoder(
    private val keyboard: GlideKeyboard,
    words: List<String>,
    private val maxEndpoint: Float = MAX_ENDPOINT,
    /** 中文：另按音节逐键认一遍（[SyllableGlide]），词表里没有的连划（如「印度一」）也能出整串编码。 */
    syllables: List<String>? = null,
    syllableParams: SyllableGlideParams = SyllableGlideParams(),
    /** 轨迹至少多长（键宽）才认；九键另给（[T9Glide.MIN_PATH]）。 */
    private val minPath: Float = MIN_PATH_KEYS,
    /**
     * 常用短语表（只有全拼给，见 [GlideLexicon.chineseDecoder]）：按音节 + 联合束出整句之后，
     * 首选是词表外编码时再按短语表复核一字之差的长码（ganxiezhuochi → ganxiezhichi），见 [reconcilePhrase]。
     */
    private val phrases: (() -> GlidePhrases?)? = null,
) {
    private val syllableGlide = syllables?.let { SyllableGlide(keyboard, it, syllableParams) }
    /** [shape] 是合并相邻重复字母后的写法，形状相同的词只比一次。 */
    private class Template(val word: String, val shape: String, val prior: Float, val xs: FloatArray, val ys: FloatArray)

    /** 起止点够近的词：[endpoints] 是起止点偏差的代价，[least] 是加上词频和形状下界后，这个词代价至少多少。 */
    private class Reachable(val template: Template, val endpoints: Float, val least: Float)

    private val templates: List<Template>
    /** 各词首末键中心另存成连续数组：每一笔都要扫一遍全部词，绝大多数词在这一步就筛掉，不必去碰各词的模板。 */
    private val known: Set<String>
    private val startX: FloatArray
    private val startY: FloatArray
    private val endX: FloatArray
    private val endY: FloatArray
    val revision: Int get() = keyboard.revision

    init {
        val count = words.size.coerceAtLeast(1)
        val logMax = ln(count + 1.0).toFloat()
        templates = words.withIndex().mapNotNull { (rank, word) ->
            if (word.length !in 1..MAX_WORD || !word.all { keyboard.centers.containsKey(it) }) return@mapNotNull null
            val code = collapseRepeats(word)
            val px = FloatArray(code.length) { keyboard.centers.getValue(code[it]).first / keyboard.keyUnit }
            val py = FloatArray(code.length) { keyboard.centers.getValue(code[it]).second / keyboard.keyUnit }
            val (xs, ys) = resample(px, py)
            Template(word, code, ln(rank + 2.0).toFloat() / logMax, xs, ys)
        }
        known = templates.mapTo(HashSet()) { it.word }
        startX = FloatArray(templates.size) { templates[it].xs[0] }
        startY = FloatArray(templates.size) { templates[it].ys[0] }
        endX = FloatArray(templates.size) { templates[it].xs[SAMPLES - 1] }
        endY = FloatArray(templates.size) { templates[it].ys[SAMPLES - 1] }
    }

    val size: Int get() = templates.size
    internal fun syllableList(): List<String>? = syllableGlide?.syllableList
    internal fun syllableToId(): Map<String, Int>? = syllableGlide?.syllableToId

    /**
     * 和 [candidate] 形状完全一样（只差连按同一个键）的词表词，按同一笔的形状代价加各自的词频先验算代价；不含它自己。
     * 九键滑行按前文、习惯重排时，这些词识别本身分不出来，都要拿来比（#214）。
     */
    fun sameShape(candidate: GlideCandidate): List<GlideCandidate> {
        val shape = collapseRepeats(candidate.word)
        return templates.asSequence().filter { it.shape == shape && it.word != candidate.word }
            .map { GlideCandidate(it.word, candidate.shape + it.prior * PRIOR_WEIGHT, candidate.shape) }
            .toList()
    }

    /** [xs]/[ys] 为与键中心同一坐标系的轨迹点；轨迹过短或没有足够接近的词时返回空表。 */
    fun decode(xs: FloatArray, ys: FloatArray, limit: Int = 6, ts: LongArray? = null): List<GlideCandidate> =
        decodeWithJointLm(xs, ys, limit, ts)

    internal fun decodeWithJointLm(
        xs: FloatArray,
        ys: FloatArray,
        limit: Int = 6,
        ts: LongArray? = null,
        wordTrie: ChineseWordTrie? = null,
        lm: com.kingzcheung.xime.speech.WordLanguageModel? = null,
        leftContext: String? = null,
        isPreview: Boolean = false,
    ): List<GlideCandidate> {
        // 不要候选时直接空手回去：后面的堆按「已凑够 limit 个」判提前退出，零或负数会让它去读一个空堆。
        if (limit <= 0) return emptyList()
        if (xs.size < 2 || xs.size != ys.size) return emptyList()
        val unit = keyboard.keyUnit
        val qx = FloatArray(xs.size) { xs[it] / unit }
        val qy = FloatArray(ys.size) { ys[it] / unit }
        if (pathLength(qx, qy) < minPath) return emptyList()
        val (sx, sy) = resample(qx, qy)
        val envelope = Envelope(sx, sy)
        val last = SAMPLES - 1
        // 先比平方（略放宽）筛掉远的词，留下的再照原样开方比较，结果与直接开方一样。
        val near = maxEndpoint * maxEndpoint * 1.001f
        val reachable = ArrayList<Reachable>()
        for (index in templates.indices) {
            val ax = sx[0] - startX[index]; val ay = sy[0] - startY[index]
            if (ax * ax + ay * ay > near) continue
            val bx = sx[last] - endX[index]; val by = sy[last] - endY[index]
            if (bx * bx + by * by > near) continue
            val template = templates[index]
            val start = hypot(sx[0] - template.xs[0], sy[0] - template.ys[0])
            if (start > maxEndpoint) continue
            val end = hypot(sx[last] - template.xs[last], sy[last] - template.ys[last])
            if (end > maxEndpoint) continue
            // 下界（几十次加法）已超过形状上限的词，DTW 算完只会更大。
            val lower = envelope.lowerBound(template.xs, template.ys, start, end)
            if (lower > MAX_SHAPE + BOUND_SLACK) continue
            val endpoints = (start + end) / 2f * ENDPOINT_WEIGHT
            reachable += Reachable(template, endpoints, endpoints + template.prior * PRIOR_WEIGHT + lower)
        }
        // 按“代价至少多少”从小到大算 DTW：前几名很快凑齐，后面的词下界一超过第 limit 名就全部不用算。
        // 形状相同的词起止点一样、只差词频，仍按词频先后算到，与逐个算的结果一样。
        reachable.sortBy { it.least }
        val results = ArrayList<GlideCandidate>()
        val shapes = HashMap<String, Float>()
        // 已有 limit 个候选后，第 limit 好的代价；比它差的词不必算完。
        val kept = java.util.PriorityQueue<Float>(limit.coerceAtLeast(1), reverseOrder())
        for (item in reachable) {
            if (kept.size >= limit && item.least > kept.peek() + BOUND_SLACK) break
            val template = item.template
            val fixed = item.endpoints + template.prior * PRIOR_WEIGHT
            val bound = if (kept.size < limit) MAX_SHAPE else min(MAX_SHAPE, kept.peek() - fixed)
            val shape = shapes.getOrPut(template.shape) { dtw(sx, sy, template.xs, template.ys, bound) }
            if (shape > MAX_SHAPE) continue
            val geometry = shape + item.endpoints
            val cost = geometry + template.prior * PRIOR_WEIGHT
            results += GlideCandidate(template.word, cost, geometry)
            if (kept.size < limit) kept += cost else if (cost < kept.peek()) { kept.poll(); kept += cost }
        }
        // 联合束与经典兜底共享同一份 LatticeContext，整笔最多构建一次反向 DP 表。
        val isFixedTwoKey = syllableGlide?.isFixedTwoKey == true
        val syllableBudget = if (isFixedTwoKey && !isPreview) max(limit * 2 + 4, 24) else max(limit * 2, 12)
        val latticeCtx = syllableGlide?.buildLatticeContext(xs, ys, ts)
        val jointBeam = if (latticeCtx != null && wordTrie != null) {
            ChineseLatticeBeam.decodeFromContext(
                ctx = latticeCtx,
                wordTrie = wordTrie,
                lm = lm,
                leftContext = leftContext,
                limit = syllableBudget,
                beamWidth = if (isPreview) ChineseLatticeBeam.PREVIEW_BEAM_WIDTH else ChineseLatticeBeam.RELEASE_BEAM_WIDTH,
                budgetMs = if (isPreview) 10L else 18L,
            )
        } else emptyList()
        val scoredSyllables = if (jointBeam.size >= syllableBudget || latticeCtx == null) {
            jointBeam
        } else {
            val fallback = syllableGlide.decodeScoredFromContext(latticeCtx, limit = syllableBudget)
            if (jointBeam.isEmpty()) fallback
            else {
                val seen = jointBeam.mapTo(HashSet(syllableBudget * 2)) { it.code }
                val basePenalty = (jointBeam.lastOrNull()?.cost ?: 0f) + 0.35f
                val minFb = fallback.firstOrNull()?.cost ?: 0f
                jointBeam + fallback.filter { seen.add(it.code) }.map {
                    ScoredCode(it.code, basePenalty + (it.cost - minFb))
                }.take(syllableBudget - jointBeam.size)
            }
        }
        val strokePathLen = pathLength(qx, qy)
        val leadShapeLen = scoredSyllables.firstOrNull()?.code?.let { collapseRepeats(it).length } ?: 0
        val hasLongTwoKey = isFixedTwoKey && scoredSyllables.any { it.code.length >= 12 }
        val veryLongSentence = leadShapeLen > 24
        // 整笔统一采样尺度与词表外先验（不再在同一笔内混用 32/64 点和 1.5/0.8 先验），
        // 既避免错误短码领跑把长句拖进 32 点短档（由轨迹弧长或存在长码共同触发 64 点），又避免 6 字噪声码靠先验差反压 4–5 字正解。
        val longSentence = !veryLongSentence && (leadShapeLen > 10 || (hasLongTwoKey && strokePathLen >= 6.5f))
        val sampleCount = when {
            veryLongSentence -> VERY_LONG_SAMPLES
            longSentence -> LONG_SAMPLES
            else -> SAMPLES
        }
        val (rx, ry) = if (sampleCount != SAMPLES) resampleTo(qx, qy, sampleCount) else (sx to sy)
        val maxShape = when {
            veryLongSentence -> VERY_LONG_MAX_SHAPE
            longSentence -> LONG_MAX_SHAPE
            else -> MAX_SHAPE
        }
        val unlistedPrior = if (sampleCount != SAMPLES) LONG_UNLISTED_PRIOR else UNLISTED_PRIOR
        val shapesN = if (sampleCount != SAMPLES) HashMap<String, Float>() else shapes
        val bestSyllableCost = scoredSyllables.firstOrNull()?.cost ?: 0f
        var bestJointGeom = Float.POSITIVE_INFINITY
        var bestJointLm = Float.POSITIVE_INFINITY
        for (sc in scoredSyllables) {
            if (sc.fromJointBeam) {
                if (sc.geomCost < bestJointGeom) bestJointGeom = sc.geomCost
                if (sc.lmCost < bestJointLm) bestJointLm = sc.lmCost
            }
        }
        val resultIdxByWord = HashMap<String, Int>(results.size * 2)
        val shapeCounts = HashMap<String, Int>()
        for (i in results.indices) {
            val existing = results[i]
            resultIdxByWord[existing.word] = i
            val s = collapseRepeats(existing.word)
            shapeCounts[s] = (shapeCounts[s] ?: 0) + 1
        }
        var jointSameShapeReserved = 0
        val longTwoKeyCodes = HashSet<String>()
        scoredSyllables.forEachIndexed { rank, scored ->
            val code = scored.code
            if (code.length > MAX_SENTENCE_KEYS) return@forEachIndexed
            val spreadCost = if (scored.fromJointBeam && bestJointGeom.isFinite() && bestJointLm.isFinite()) {
                val geomSpread = ((scored.geomCost - bestJointGeom) * JOINT_GEOM_SPREAD_WEIGHT).coerceIn(0f, 0.8f)
                val lmSpread = ((scored.lmCost - bestJointLm) * JOINT_LM_SPREAD_WEIGHT).coerceIn(0f, 0.9f)
                geomSpread + lmSpread
            } else {
                ((scored.cost - bestSyllableCost) * SYLLABLE_SPREAD_WEIGHT).coerceIn(0f, 1.2f)
            }

            // 若同码已由模板路入池，合并联合束的语言证据而不是直接跳过，避免丢失 Trigram 扶正优势。
            val existingIdx = resultIdxByWord[code]
            if (existingIdx != null) {
                if (scored.fromJointBeam && bestJointLm.isFinite()) {
                    val prev = results[existingIdx]
                    val lmBonus = (0.18f - ((scored.lmCost - bestJointLm) * JOINT_LM_SPREAD_WEIGHT).coerceIn(0f, 0.36f))
                        .coerceIn(-0.18f, 0.18f)
                    results[existingIdx] = prev.copy(cost = prev.cost - lmBonus)
                }
                return@forEachIndexed
            }

            val shape = collapseRepeats(code)
            val currentShapeCount = shapeCounts[shape] ?: 0
            // 联合束前 2 名允许突破一次模板路占满的同形配额，避免被单模板词挤出候选池。
            val allowExtraJoint = scored.fromJointBeam && rank < 2 && jointSameShapeReserved < 2
            if (currentShapeCount >= MAX_SAME_SHAPE_CANDIDATES && !allowExtraJoint) return@forEachIndexed

            val isLongTwoKey = isFixedTwoKey && code.length >= 12
            val px = FloatArray(shape.length) { keyboard.centers.getValue(shape[it]).first / unit }
            val py = FloatArray(shape.length) { keyboard.centers.getValue(shape[it]).second / unit }
            val (tx, ty) = resampleTo(px, py, sampleCount)
            val start = hypot(rx[0] - tx[0], ry[0] - ty[0])
            val end = hypot(rx[sampleCount - 1] - tx[sampleCount - 1], ry[sampleCount - 1] - ty[sampleCount - 1])
            if (start > maxEndpoint || end > maxEndpoint) return@forEachIndexed
            val dtwScore = if (sampleCount != SAMPLES) {
                shapesN.getOrPut(shape) { dtwN(rx, ry, tx, ty, sampleCount, maxShape) }
            } else {
                shapes.getOrPut(shape) { dtw(sx, sy, tx, ty) }
            }
            if (dtwScore > maxShape) return@forEachIndexed
            val geometry = dtwScore + (start + end) / 2f * ENDPOINT_WEIGHT
            val isKnown = code in known
            val priorPenalty = if (isKnown) PRIOR_WEIGHT * 0.5f else unlistedPrior * PRIOR_WEIGHT
            resultIdxByWord[code] = results.size
            results += GlideCandidate(
                word = code,
                cost = geometry + priorPenalty + spreadCost + rank * SYLLABLE_TIE_COST,
                shape = geometry,
                listed = isKnown,
            )
            if (isLongTwoKey) longTwoKeyCodes.add(code)
            shapeCounts[shape] = currentShapeCount + 1
            if (currentShapeCount >= MAX_SAME_SHAPE_CANDIDATES) jointSameShapeReserved++
        }
        val sorted = results.sortedWith(compareBy<GlideCandidate> { it.cost }.thenBy { it.word })
        // 两条收尾（普通截断、双拼长码预留）都只算出候选，统一在最后过一遍短语复核：整笔只有一个出口。
        val ordered = if (!isFixedTwoKey || limit < 6 || longTwoKeyCodes.isEmpty()) {
            sorted.take(limit)
        } else {
            reserveLongTwoKeys(sorted, limit, longTwoKeyCodes)
        }
        return reconcilePhrase(qx, qy, ordered)
    }

    /** 双拼长句（≥6 音节）在完整帧覆盖并过 DTW 门槛的前提下，于末尾最多预留 2 个竞争名额送入后级 Rime 重排，不抢占前 3 名。 */
    private fun reserveLongTwoKeys(sorted: List<GlideCandidate>, limit: Int, longTwoKeyCodes: Set<String>): List<GlideCandidate> {
        val top = sorted.take(limit).toMutableList()
        var reservedCount = 0
        if (sorted.size > limit) {
            val missingLongs = sorted.drop(limit).filter { it.word in longTwoKeyCodes }.take(LONG_RESERVE_SLOTS)
            var replaceAt = top.lastIndex
            for (longCand in missingLongs) {
                while (replaceAt >= 3 && top[replaceAt].word in longTwoKeyCodes) replaceAt--
                if (replaceAt < 3) break
                top[replaceAt] = longCand.copy(longReserved = true)
                reservedCount++
                replaceAt--
            }
        }
        // 本来就落在末尾区（第 6 位往后）的双拼长句也打上标记：后级 Rime 只预演 8 条、还会提前退出，不标记就会被整段跳过。
        if (reservedCount < LONG_RESERVE_SLOTS) {
            val reserveFloor = (ChineseSentenceGlideScorer.MAX_PREVIEW_CANDIDATES - LONG_RESERVE_SLOTS).coerceAtLeast(3)
            for (i in reserveFloor until top.size) {
                if (reservedCount >= LONG_RESERVE_SLOTS) break
                val c = top[i]
                if (!c.longReserved && c.word in longTwoKeyCodes) {
                    top[i] = c.copy(longReserved = true)
                    reservedCount++
                }
            }
        }
        return top
    }

    /**
     * 常用短语复核（上游 1.16.5 的滑行出短语）：首选是按音节拼出来的词表外编码时，在同一块短语表里找一字之差的长码，
     * 几何分够得上就顶到首位，其余候选顺序原样、短语码若已在列表里则移除置前。三道门是我们整句能力的保护带：
     * 没给短语表（双拼、英文、九键）、首选是词表词（那一段交给联合束与后级整句重排）、码长不在表内，任一成立都不介入。
     */
    private fun reconcilePhrase(qx: FloatArray, qy: FloatArray, ordered: List<GlideCandidate>): List<GlideCandidate> {
        val first = ordered.firstOrNull() ?: return ordered
        if (phrases == null || first.listed || first.word.length !in GlidePhrases.LENGTHS) return ordered
        val nearby = phrases()?.matches(first.word).orEmpty()
        if (nearby.isEmpty()) return ordered
        val best = matchPhrase(qx, qy, first.word, nearby) ?: return ordered
        // 短语只有拼音，汉字仍交给 Rime；代价沿用原首选（只减一个音节顺位），最终名次由后级整句重排与语言模型决定。
        val promoted = first.copy(word = best, cost = first.cost - SYLLABLE_RANK_COST)
        // 顶上首位，总条数不变：调用方按 limit 要几条就给几条（预览只取一条时不能变成两条）。
        return (listOf(promoted) + ordered.filterNot { it.word == best }).take(ordered.size)
    }

    /** 短语复核用的整笔代价：整笔与候选都按 [PHRASE_SAMPLES] 点等距采样，词表内外各自的 32 点代价分不出一字之差。 */
    private inner class FinePath(xs: FloatArray, ys: FloatArray) {
        private val samples = resampleTo(xs, ys, PHRASE_SAMPLES)

        fun cost(code: String): Float {
            val (sx, sy) = samples
            val px = FloatArray(code.length)
            val py = FloatArray(code.length)
            for (i in code.indices) {
                val point = keyboard.centers[code[i]] ?: return Float.POSITIVE_INFINITY
                px[i] = point.first / keyboard.keyUnit
                py[i] = point.second / keyboard.keyUnit
            }
            val (tx, ty) = resampleTo(px, py, sx.size)
            return dtwN(sx, sy, tx, ty, sx.size, MAX_SHAPE, PHRASE_BAND)
        }
    }

    /** 只复核近邻短语：允许比原码好这么多（[PHRASE_SLACK]），绝对偏差也不超过 [MAX_PHRASE_SHAPE]；短语码本身是词表词的不抢。 */
    private fun matchPhrase(xs: FloatArray, ys: FloatArray, first: String, matches: List<String>): String? {
        val path = FinePath(xs, ys)
        var bound = min(MAX_PHRASE_SHAPE, path.cost(first) + PHRASE_SLACK)
        var best: String? = null
        for (phrase in matches) {
            if (phrase in known) continue
            val score = path.cost(phrase)
            if (score < bound) { best = phrase; bound = score }
        }
        return best
    }

    companion object {
        const val SAMPLES = 32
        const val LONG_SAMPLES = 64
        const val VERY_LONG_SAMPLES = 96
        const val MAX_WORD = 20
        const val MAX_SENTENCE_KEYS = 72
        const val MIN_PATH_KEYS = 0.75f
        const val MAX_ENDPOINT = 1.0f
        const val MAX_SHAPE = 1.0f
        const val LONG_MAX_SHAPE = 1.2f
        const val VERY_LONG_MAX_SHAPE = 1.35f
        const val ENDPOINT_WEIGHT = 0.35f
        /** 下界与 DTW 求和顺序不同，浮点误差留一点余量，保证筛掉的词 DTW 算完也一定超过 bound。 */
        private const val BOUND_SLACK = 1e-4f
        /** 常用词与罕见词之间最多差这么多形状代价（单位：键宽）。 */
        const val PRIOR_WEIGHT = 0.2f
        /** 词表外、按音节认出的编码的词频先验（词表内 0～1）。 */
        const val UNLISTED_PRIOR = 1.5f
        /** 长句（>10 键）必然不在 3 万词表内，适度降低词表外先验惩罚避免被短词压制。 */
        const val LONG_UNLISTED_PRIOR = 0.8f
        const val SYLLABLE_RANK_COST = 0.05f
        const val SYLLABLE_SPREAD_WEIGHT = 0.08f
        const val JOINT_GEOM_SPREAD_WEIGHT = 0.04f
        /** 保留联合束中 Trigram LM 的相对分差（约 0.028/nat），避免被二次 0.08 缩放稀释。 */
        const val JOINT_LM_SPREAD_WEIGHT = 0.35f
        const val SYLLABLE_TIE_COST = 0.005f
        const val MAX_SAME_SHAPE_CANDIDATES = 2
        private const val LONG_RESERVE_SLOTS = 2
        /** 短语复核的采样密度：整笔与候选都要按同一密度，一字之差才分得出来。 */
        private const val PHRASE_SAMPLES = 64
        /** 短语与整笔形状的最远代价，与 [PHRASE_SAMPLES] 同一密度标定。 */
        private const val MAX_PHRASE_SHAPE = 0.60f
        /** 原码按同一密度重算后允许再差这么多，覆盖两种采样的细微出入。 */
        private const val PHRASE_SLACK = 0.10f
        /** 短语复核的 DTW 带宽按 32 点（四分之一）标定，比 64 点时也不放大。 */
        private const val PHRASE_BAND = 8

        internal fun collapseRepeats(word: String): String = buildString {
            for (char in word) if (isEmpty() || last() != char) append(char)
        }

        private fun pathLength(xs: FloatArray, ys: FloatArray): Float {
            var length = 0f
            for (i in 1 until xs.size) length += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            return length
        }

        /** 按弧长等距取样；停顿不增加样本。单点（单字母词）重复同一点。 */
        internal fun resample(xs: FloatArray, ys: FloatArray): Pair<FloatArray, FloatArray> = resampleTo(xs, ys, SAMPLES)

        /** 按弧长等距取 [count] 点。 */
        internal fun resampleTo(xs: FloatArray, ys: FloatArray, count: Int): Pair<FloatArray, FloatArray> {
            val outX = FloatArray(count)
            val outY = FloatArray(count)
            val cumulative = FloatArray(xs.size)
            for (i in 1 until xs.size) cumulative[i] = cumulative[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            val total = cumulative.last()
            if (total <= 0f) {
                outX.fill(xs[0]); outY.fill(ys[0])
                return outX to outY
            }
            var segment = 1
            for (sample in 0 until count) {
                val target = total * sample / (count - 1)
                while (segment < xs.lastIndex && cumulative[segment] < target) segment++
                val length = cumulative[segment] - cumulative[segment - 1]
                val fraction = if (length <= 0f) 0f else ((target - cumulative[segment - 1]) / length).coerceIn(0f, 1f)
                outX[sample] = xs[segment - 1] + fraction * (xs[segment] - xs[segment - 1])
                outY[sample] = ys[segment - 1] + fraction * (ys[segment] - ys[segment - 1])
            }
            return outX to outY
        }

        /** 两点距离；比 kotlin.math.hypot（走 Math.hypot，防溢出但慢很多）快，坐标都是几个键宽，不会溢出。 */
        private fun hypot(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)

        /** DTW 的带宽：第 i 个样本只与对方第 i±[BAND] 个样本对齐。 */
        private const val BAND = SAMPLES / 4

        /**
         * 轨迹每个样本附近（±[BAND]）的外接矩形。DTW 路径上模板的每个样本至少对齐一个带宽内的轨迹样本，
         * 所以“模板各样本到对应矩形的距离”之和不超过 DTW 代价，可作下界（LB_Keogh），每个词只算 [SAMPLES] 次距离。
         */
        private class Envelope(xs: FloatArray, ys: FloatArray) {
            private val minX = FloatArray(SAMPLES); private val maxX = FloatArray(SAMPLES)
            private val minY = FloatArray(SAMPLES); private val maxY = FloatArray(SAMPLES)

            init {
                for (j in 0 until SAMPLES) {
                    var x0 = Float.POSITIVE_INFINITY; var x1 = Float.NEGATIVE_INFINITY
                    var y0 = Float.POSITIVE_INFINITY; var y1 = Float.NEGATIVE_INFINITY
                    for (i in max(0, j - BAND)..min(SAMPLES - 1, j + BAND)) {
                        x0 = min(x0, xs[i]); x1 = max(x1, xs[i]); y0 = min(y0, ys[i]); y1 = max(y1, ys[i])
                    }
                    minX[j] = x0; maxX[j] = x1; minY[j] = y0; maxY[j] = y1
                }
            }

            /**
             * 与 [dtw] 同一单位（按样本数归一）。DTW 首尾固定，首样本、末样本的那一格必在路径上，
             * 直接用已算好的起点距离 [start]、终点距离 [end]。
             */
            fun lowerBound(bx: FloatArray, by: FloatArray, start: Float, end: Float): Float {
                var sum = start + end
                for (j in 1 until SAMPLES - 1) {
                    val dx = if (bx[j] < minX[j]) minX[j] - bx[j] else if (bx[j] > maxX[j]) bx[j] - maxX[j] else 0f
                    val dy = if (by[j] < minY[j]) minY[j] - by[j] else if (by[j] > maxY[j]) by[j] - maxY[j] else 0f
                    if (dx != 0f || dy != 0f) sum += hypot(dx, dy)
                }
                return sum / SAMPLES
            }
        }

        /**
         * 首尾固定、带宽为四分之一的 DTW，按样本数归一。
         * 一整行都超过 [bound]（不超过 [MAX_SHAPE]）时提前结束、当作筛掉：累计代价逐行只增不减，
         * 最后的结果只会更大，这个词反正进不了前几名，排出的候选与算完一样。
         */
        private fun dtw(ax: FloatArray, ay: FloatArray, bx: FloatArray, by: FloatArray, bound: Float = MAX_SHAPE): Float =
            dtwN(ax, ay, bx, by, SAMPLES, bound)

        /** [band]：第 i 个样本只与对方第 i±band 个样本对齐，默认仍是样本数的四分之一；短语复核按标定值另给。 */
        private fun dtwN(ax: FloatArray, ay: FloatArray, bx: FloatArray, by: FloatArray, n: Int, bound: Float,
                         band: Int = max(1, n / 4)): Float {
            var previous = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
            var current = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
            previous[0] = 0f
            for (i in 1..n) {
                current.fill(Float.POSITIVE_INFINITY)
                var rowMin = Float.POSITIVE_INFINITY
                for (j in max(1, i - band)..min(n, i + band)) {
                    current[j] = hypot(ax[i - 1] - bx[j - 1], ay[i - 1] - by[j - 1]) +
                        min(previous[j - 1], min(previous[j], current[j - 1]))
                    if (current[j] < rowMin) rowMin = current[j]
                }
                if (rowMin > bound * n) return Float.POSITIVE_INFINITY
                val swap = previous
                previous = current
                current = swap
            }
            return previous[n] / n
        }
    }
}
