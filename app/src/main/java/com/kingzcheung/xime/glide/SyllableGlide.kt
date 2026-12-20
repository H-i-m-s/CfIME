package com.kingzcheung.xime.glide

import java.util.PriorityQueue
import kotlin.math.acos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 可微调的音节连续滑行解码参数（默认值与原始基线一致，可由本机历史回放调优更新）。 */
data class SyllableGlideParams(
    val hitWeight: Float = SyllableGlide.HIT_WEIGHT,
    val segmentWeight: Float = SyllableGlide.SEGMENT_WEIGHT,
    val keyCost: Float = SyllableGlide.KEY_COST,
    val repeatCost: Float = SyllableGlide.REPEAT_COST,
    val detourWeight: Float = SyllableGlide.DETOUR_WEIGHT,
    val syllableCost: Float = SyllableGlide.SYLLABLE_COST,
    val syllablePrior: Float = SyllableGlide.SYLLABLE_PRIOR,
    val pauseBonus: Float = SyllableGlide.PAUSE_BONUS,
    val hitRadius: Float = SyllableGlide.HIT_RADIUS,
    val straightTolerance: Float = SyllableGlide.STRAIGHT_TOLERANCE,
)

data class ScoredCode(
    val code: String,
    val cost: Float,
    val geomCost: Float = cost,
    val lmCost: Float = 0f,
    val fromJointBeam: Boolean = false,
)

/**
 * 中文滑行按音节逐键识别：
 * 在音节前缀树 × 轨迹位置 DAG 上先做反向最短剩余代价表 [rem]，再做前向精确 K-Best A* 搜索，
 * 保留中间分叉路径，避免长句（5～12 字）在单一维特比槽位被截断。
 *
 * 速度停顿微特征用在两处：音节边界这一侧给整音节加分（[SyllableGlideParams.pauseBonus]），
 * 键这一侧对「明显停留过却被一条边跨过去」的键加漏认罚（[LatticeContext.dwellSkipPenalty]）。
 */
class SyllableGlide(
    private val keyboard: GlideKeyboard,
    syllables: List<String>,
    private val params: SyllableGlideParams = SyllableGlideParams(),
    /** 同键连按（如九键 shi=744、双拼 zhe+dui=943384）每次附加的几何代价；26 键默认 [KEY_COST] + [REPEAT_COST]，九键大键同键连按无额外位移应大幅降低。 */
    private val repeatStepCost: Float = KEY_COST + REPEAT_COST,
) {
    private val charArr: CharArray
    private val syllableCostArr: FloatArray
    private val syllableIdArr: IntArray
    private val nodeKey: IntArray
    /** 扁平化子转移表：childAt[node * keyCount + keyIdx] = 目标节点或 -1，消除热循环装箱与哈希查找。 */
    private val childAt: IntArray
    private val rootChild: IntArray
    private val hasChildArr: BooleanArray
    /** 按字母键分组的前缀树节点表：反向 DP 只遍历当前帧 nearKeys 命中的节点，并将 segmentCost 提到节点循环外。 */
    private val nodesByKey: Array<IntArray>

    internal val syllableList: List<String>
    internal val syllableToId: Map<String, Int>
    /** 是否为固定两键双拼方案（如首道/小鹤/自然码）：作为双拼专用弯段次级边与同键停留抵扣开关，全拼保持原行为。 */
    internal val isFixedTwoKey: Boolean

    private val keys: CharArray = keyboard.centers.keys.toCharArray()
    private val keyCount: Int = keys.size
    private val keyIndexMap: Map<Char, Int> = keys.withIndex().associate { (idx, ch) -> ch to idx }
    private val keyX = FloatArray(keys.size) { keyboard.centers.getValue(keys[it]).first / keyboard.keyUnit }
    private val keyY = FloatArray(keys.size) { keyboard.centers.getValue(keys[it]).second / keyboard.keyUnit }

    init {
        val chars = ArrayList<Char>()
        val children = ArrayList<HashMap<Char, Int>>()
        val sCosts = ArrayList<Float>()
        val sIds = ArrayList<Int>()
        chars += ' '; children += HashMap(); sCosts += Float.NaN; sIds += -1

        val distinct = syllables.filter { syllable -> syllable.isNotEmpty() && syllable.all { keyboard.centers.containsKey(it) } }.distinct()
        syllableList = distinct
        isFixedTwoKey = distinct.isNotEmpty() && distinct.all { it.length == 2 }
        val idMap = HashMap<String, Int>(distinct.size * 2)
        val logMax = ln(distinct.size + 1.0).toFloat()
        distinct.forEachIndexed { rank, syllable ->
            idMap[syllable] = rank
            var node = 0
            for (c in syllable) {
                node = children[node].getOrPut(c) {
                    chars += c; children += HashMap(); sCosts += Float.NaN; sIds += -1
                    chars.size - 1
                }
            }
            if (sCosts[node].isNaN()) {
                sCosts[node] = params.syllableCost + params.syllablePrior * ln(rank + 2.0).toFloat() / logMax
                sIds[node] = rank
            }
        }
        syllableToId = idMap

        val nodeCount = chars.size
        charArr = CharArray(nodeCount) { chars[it] }
        syllableCostArr = FloatArray(nodeCount) { sCosts[it] }
        syllableIdArr = IntArray(nodeCount) { sIds[it] }
        nodeKey = IntArray(nodeCount) { idx -> if (idx == 0) -1 else (keyIndexMap[chars[idx]] ?: -1) }
        childAt = IntArray(nodeCount * keyCount) { -1 }
        hasChildArr = BooleanArray(nodeCount)
        for (node in 0 until nodeCount) {
            val map = children[node]
            if (map.isNotEmpty()) {
                hasChildArr[node] = true
                val base = node * keyCount
                for ((ch, target) in map) {
                    val kIdx = keyIndexMap[ch]
                    if (kIdx != null) childAt[base + kIdx] = target
                }
            }
        }
        rootChild = IntArray(keyCount) { k -> childAt[k] }
        val groups = Array(keyCount) { ArrayList<Int>() }
        for (node in 1 until nodeCount) {
            val k = nodeKey[node]
            if (k >= 0) groups[k].add(node)
        }
        nodesByKey = Array(keyCount) { k -> groups[k].toIntArray() }
    }

    /** 兼容旧接口：最多返回 [limit] 串编码。 */
    fun decode(xs: FloatArray, ys: FloatArray, limit: Int = 3): List<String> =
        decodeScored(xs, ys, ts = null, limit = limit).map { it.code }

    /**
     * 返回最多 [limit] 串带代价的多路径音节编码；若提供时间戳 [ts]，在明显减速停顿处为完整音节边界加分。
     */
    fun decodeScored(xs: FloatArray, ys: FloatArray, ts: LongArray? = null, limit: Int = 12): List<ScoredCode> {
        if (xs.size < 2 || xs.size != ys.size || limit <= 0) return emptyList()
        val ctx = buildLatticeContext(xs, ys, ts) ?: return emptyList()
        return decodeScoredFromContext(ctx, limit)
    }

    /** 复用已构建的 [LatticeContext] 执行经典 K-Best A* 兜底搜索，绝不重复构建反向 DP 表。 */
    internal fun decodeScoredFromContext(
        ctx: LatticeContext,
        limit: Int = 12,
        deadlineNs: Long = Long.MAX_VALUE,
        onBestPath: ((IntArray, IntArray) -> Unit)? = null,
    ): List<ScoredCode> {
        if (limit <= 0) return emptyList()
        val px = ctx.px
        val py = ctx.py
        val pause = ctx.pause
        val step = ctx.step
        val nearKeys = ctx.nearKeys
        val straightUntil = ctx.straightUntil
        val relaxedStraightUntil = ctx.relaxedStraightUntil
        val remMove = ctx.remMove
        val rem = ctx.rem
        val n = ctx.n
        val last = ctx.last

        val pq = PriorityQueue<AStarState>(64) { a, b -> a.f.compareTo(b.f) }
        for (k in nearKeys[0]) {
            val target = rootChild[k]
            if (target < 0) continue
            val h = rem[0][target]
            if (!h.isFinite()) continue
            val g = params.hitWeight * dist(px[0], py[0], keyX[k], keyY[k])
            pq.add(AStarState(i = 0, node = target, repeatUsed = false, g = g, f = g + h, code = keys[k].toString(), prev = null))
        }

        val results = ArrayList<ScoredCode>(limit)
        val seenCodes = HashSet<String>(limit * 2)
        val maxQueueSize = maxOf(limit * 140, n * 24, 960).coerceAtMost(6000)
        var expansions = 0
        val maxExpansions = maxOf(limit * 180, n * 32, 1200).coerceAtMost(8000)
        val repeatEdge = repeatStepCost

        while (pq.isNotEmpty() && results.size < limit && expansions < maxExpansions) {
            if ((expansions and 63) == 0 && System.nanoTime() >= deadlineNs) break
            val cur = pq.poll() ?: break
            expansions++
            val i = cur.i
            val node = cur.node
            val endWeight = syllableCostArr[node]
            val canEnd = !endWeight.isNaN()

            if (i == last) {
                if (canEnd && seenCodes.add(cur.code)) {
                    if (onBestPath != null && results.isEmpty()) {
                        val frames = ArrayList<Int>()
                        val hitKeys = ArrayList<Int>()
                        var state: AStarState? = cur
                        while (state != null) {
                            frames.add(state.i)
                            hitKeys.add(nodeKey[state.node])
                            state = state.prev
                        }
                        frames.reverse(); hitKeys.reverse()
                        onBestPath(frames.toIntArray(), hitKeys.toIntArray())
                    }
                    results += ScoredCode(cur.code, cur.g + endWeight)
                    if (results.size >= limit) break
                }
            }

            val k = nodeKey[node]
            if (k >= 0) {
                val baseRow = node * keyCount
                val boundaryWeight = if (canEnd) endWeight - params.pauseBonus * pause[i] else 0f
                val intraRepeatEdge = intraRepeatEdgeCost(pause[i])

                if (!cur.repeatUsed) {
                    val c = charArr[node]
                    val target = childAt[baseRow + k]
                    if (target >= 0) {
                        val h = remMove[i][target]
                        if (h.isFinite()) {
                            val g = cur.g + intraRepeatEdge
                            pq.add(AStarState(i, target, true, g, g + h, cur.code + c, cur))
                        }
                    }
                    if (canEnd) {
                        val target0 = rootChild[k]
                        if (target0 >= 0) {
                            val h = remMove[i][target0]
                            if (h.isFinite()) {
                                val g = cur.g + repeatEdge + boundaryWeight
                                pq.add(AStarState(i, target0, true, g, g + h, cur.code + c, cur))
                            }
                        }
                    }
                }

                val strictMaxJ = straightUntil[i]
                val maxJ = relaxedStraightUntil[i]
                for (j in i + 1..maxJ) {
                    val candidatesAtJ = nearKeys[j]
                    val remJ = rem[j]
                    val secondaryPenalty = if (j > strictMaxJ) SECONDARY_STRAIGHT_PENALTY else 0f
                    val arcSmooth = ctx.edgeArcSmoothness(i, j)
                    val transitPen = ctx.transitKeyPenalty(j)
                    for (idx in candidatesAtJ.indices) {
                        val next = candidatesAtJ[idx]
                        if (next == k) continue
                        val target = childAt[baseRow + next]
                        val target0 = if (canEnd) rootChild[next] else -1
                        if (target < 0 && target0 < 0) continue
                        val h1 = if (target >= 0) remJ[target] else Float.POSITIVE_INFINITY
                        val h0 = if (target0 >= 0) remJ[target0] else Float.POSITIVE_INFINITY
                        if (!h1.isFinite() && !h0.isFinite()) continue
                        val stepEdge = segmentCostWithArc(px, py, i, j, k, next, step, arcSmooth) + params.keyCost +
                            params.hitWeight * dist(px[j], py[j], keyX[next], keyY[next]) + secondaryPenalty + transitPen +
                            ctx.dwellSkipPenalty(i, j, k, next)
                        val c = keys[next]
                        if (h1.isFinite()) {
                            val g = cur.g + stepEdge
                            pq.add(AStarState(j, target, false, g, g + h1, cur.code + c, cur))
                        }
                        if (h0.isFinite()) {
                            val g = cur.g + stepEdge + boundaryWeight
                            pq.add(AStarState(j, target0, false, g, g + h0, cur.code + c, cur))
                        }
                    }
                }
            }
            if (pq.size > maxQueueSize) {
                val kept = ArrayList<AStarState>(maxQueueSize / 2)
                repeat(maxQueueSize / 2) { pq.poll()?.let(kept::add) }
                pq.clear()
                pq.addAll(kept)
            }
        }
        return results
    }

    /** 单音节在轨迹上的一条晶格边：从给定起点帧出发，结束于 [endFrame]，对应音节 [sylId]。 */
    internal data class SyllableSpan(
        val endFrame: Int,
        val sylId: Int,
        val lastKey: Int,
        val cost: Float,
    )

    /** 供 P1 联合束搜索与经典兜底共享的轨迹网格与反向精确剩余代价表。 */
    internal inner class LatticeContext(
        val px: FloatArray,
        val py: FloatArray,
        val pause: FloatArray,
        val speedKwPerSec: FloatArray,
        val transitStrength: FloatArray,
        val transitPrefix: FloatArray,
        val arcBreakPrefix: IntArray,
        val hasTrustedTs: Boolean,
        val step: Float,
        val nearKeys: Array<IntArray>,
        val straightUntil: IntArray,
        val relaxedStraightUntil: IntArray,
        val remMove: Array<FloatArray>,
        val rem: Array<FloatArray>,
        val bestGlobalCost: Float,
    ) {
        val n: Int get() = px.size
        val last: Int get() = px.size - 1
        val keyCount: Int get() = this@SyllableGlide.keyCount
        val repeatEdgeCost: Float get() = repeatStepCost

        private val spanCache = arrayOfNulls<List<SyllableSpan>>(px.size * keys.size)
        private val minRemBoundaryCache = FloatArray(px.size * keys.size) { Float.NaN }

        /**
         * 明显停留的帧，升序稀疏表：帧号、停顿强度、该帧近键集里最近的键（同距取键序靠前者，无近键记 -1）。
         * 一条真实轨迹里往往只有几帧，收成稀疏表后查询成本与边的跨度无关。
         */
        private val dwellFrameCount = (0 until px.size).count { isDwellFrame(it) }
        private val dwellFrames = IntArray(dwellFrameCount)
        private val dwellFrameStrength = FloatArray(dwellFrameCount)
        private val dwellFrameNearestKey = IntArray(dwellFrameCount)

        init {
            var slot = 0
            for (frame in 0 until px.size) {
                if (!isDwellFrame(frame)) continue
                var nearest = -1
                var nearestDist = Float.POSITIVE_INFINITY
                for (k in nearKeys[frame]) {
                    val d = dist(px[frame], py[frame], keyX[k], keyY[k])
                    if (d < nearestDist) {
                        nearestDist = d
                        nearest = k
                    }
                }
                dwellFrames[slot] = frame
                dwellFrameStrength[slot] = pause[frame]
                dwellFrameNearestKey[slot] = nearest
                slot++
            }
        }

        /** 明显停留：时间戳可信，这一帧既比整笔中位速度慢到 [DWELL_PAUSE_THRESHOLD] 之上，绝对速度也不高于 [DWELL_MAX_SPEED]。 */
        private fun isDwellFrame(frame: Int): Boolean =
            hasTrustedTs && pause[frame] >= DWELL_PAUSE_THRESHOLD && speedKwPerSec[frame] <= DWELL_MAX_SPEED

        fun edgeArcSmoothness(fromFrame: Int, toFrame: Int): Float =
            computeEdgeArcSmoothness(fromFrame, toFrame, transitPrefix, arcBreakPrefix, hasTrustedTs)

        fun transitKeyPenalty(frame: Int): Float =
            if (hasTrustedTs && frame in 1 until last) TRANSIT_KEY_PENALTY * transitStrength[frame] else 0f

        /**
         * 漏认停顿键罚：边 [fromFrame]→[toFrame] 的区间里若有明显停留、且该帧最近的键既不是起点键 [fromKey]
         * 也不是终点键 [toKey]，说明这条边把一个手指停过的键当成路过丢掉了，按区间内最强的停顿证据计一份罚。
         *
         * 依据：少认一个键省下的是那条边的键费 0.45 加落点距离项，直线划过七键的用例里合计约 0.67；
         * 罚在满停顿处取 [DWELL_SKIP_PENALTY] 0.9，扣掉 0.67 后仍留余量，pause 高于 0.75 的停留都翻不过来。
         * 匀速滑行与时间戳不可信时 pause 恒为 0，罚恒为 0。
         *
         * 成本：二分定位到 [fromFrame] 之后，只遍历落在区间内的那几帧停顿，与边的跨度无关。
         */
        fun dwellSkipPenalty(fromFrame: Int, toFrame: Int, fromKey: Int, toKey: Int): Float {
            var lo = 0
            var hi = dwellFrames.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (dwellFrames[mid] <= fromFrame) lo = mid + 1 else hi = mid
            }
            var strongest = 0f
            while (lo < dwellFrames.size) {
                val frame = dwellFrames[lo]
                if (frame >= toFrame) break
                val strength = dwellFrameStrength[lo]
                if (strength > strongest) {
                    val nearest = dwellFrameNearestKey[lo]
                    if (nearest != fromKey && nearest != toKey) strongest = strength
                }
                lo++
            }
            return DWELL_SKIP_PENALTY * strongest
        }

        fun startHitCost(frame: Int, keyIdx: Int): Float =
            params.hitWeight * dist(px[frame], py[frame], keyX[keyIdx], keyY[keyIdx])

        fun moveTransitionCost(fromFrame: Int, toFrame: Int, fromKey: Int, toKey: Int): Float {
            val secondaryPenalty = if (toFrame > straightUntil[fromFrame]) SECONDARY_STRAIGHT_PENALTY else 0f
            val arcSmooth = edgeArcSmoothness(fromFrame, toFrame)
            return segmentCostWithArc(px, py, fromFrame, toFrame, fromKey, toKey, step, arcSmooth) + params.keyCost +
                params.hitWeight * dist(px[toFrame], py[toFrame], keyX[toKey], keyY[toKey]) +
                secondaryPenalty + transitKeyPenalty(toFrame) + dwellSkipPenalty(fromFrame, toFrame, fromKey, toKey)
        }

        fun minRemainingAfterBoundary(frame: Int, prevKey: Int): Float {
            if (frame >= last) return 0f
            val slot = frame * keyCount + prevKey
            val cached = minRemBoundaryCache[slot]
            if (!cached.isNaN()) return cached
            var best = Float.POSITIVE_INFINITY
            val strictMaxJ = straightUntil[frame]
            val maxJ = relaxedStraightUntil[frame]
            for (j in frame + 1..maxJ) {
                val cands = nearKeys[j]
                val remJ = rem[j]
                val secPen = if (j > strictMaxJ) SECONDARY_STRAIGHT_PENALTY else 0f
                val transitPen = transitKeyPenalty(j)
                for (idx in cands.indices) {
                    val next = cands[idx]
                    if (next == prevKey) continue
                    val target = rootChild[next]
                    if (target < 0) continue
                    val r = remJ[target]
                    if (r.isFinite()) {
                        val est = params.keyCost + secPen + transitPen + r
                        if (est < best) best = est
                    }
                }
            }
            val repTarget = rootChild[prevKey]
            if (repTarget >= 0) {
                val r = remMove[frame][repTarget]
                if (r.isFinite()) {
                    val est = repeatEdgeCost + r
                    if (est < best) best = est
                }
            }
            minRemBoundaryCache[slot] = best
            return best
        }

        /** 按需提取从 ([startFrame], [firstKey]) 出发的全部可行单音节边，并按起点缓存；按「累计代价+剩余下界」筛选避免短边挤满。 */
        fun syllablesFrom(startFrame: Int, firstKey: Int, slack: Float = 3.2f): List<SyllableSpan> {
            val slot = startFrame * keyCount + firstKey
            spanCache[slot]?.let { return it }
            val startNode = rootChild[firstKey]
            if (startNode < 0) {
                spanCache[slot] = emptyList()
                return emptyList()
            }
            val baseRem = rem[startFrame][startNode]
            if (!baseRem.isFinite()) {
                spanCache[slot] = emptyList()
                return emptyList()
            }
            val cutoff = baseRem + slack
            val bestByEndSyl = HashMap<Long, SyllableSpan>(24)

            fun dfs(frame: Int, node: Int, accCost: Float, repeatUsed: Boolean) {
                val endWeight = syllableCostArr[node]
                if (!endWeight.isNaN()) {
                    val sylId = syllableIdArr[node]
                    if (sylId >= 0) {
                        val boundaryWeight = if (frame < last) endWeight - params.pauseBonus * pause[frame] else endWeight
                        val total = accCost + boundaryWeight
                        val key = (frame.toLong() shl 16) or (sylId.toLong() and 0xFFFFL)
                        val old = bestByEndSyl[key]
                        if (old == null || total < old.cost) {
                            bestByEndSyl[key] = SyllableSpan(frame, sylId, nodeKey[node], total)
                        }
                    }
                }
                if (!hasChildArr[node]) return
                val k = nodeKey[node]
                if (k < 0) return
                val baseRow = node * keyCount

                if (!repeatUsed) {
                    val repTarget = childAt[baseRow + k]
                    if (repTarget >= 0) {
                        val r = remMove[frame][repTarget]
                        val nextCost = accCost + intraRepeatEdgeCost(pause[frame])
                        if (r.isFinite() && nextCost + r <= cutoff) {
                            dfs(frame, repTarget, nextCost, true)
                        }
                    }
                }

                if (frame >= last) return
                val strictMaxJ = straightUntil[frame]
                val maxJ = relaxedStraightUntil[frame]
                for (j in frame + 1..maxJ) {
                    val cands = nearKeys[j]
                    val remJ = rem[j]
                    val secPen = if (j > strictMaxJ) SECONDARY_STRAIGHT_PENALTY else 0f
                    val arcSmooth = edgeArcSmoothness(frame, j)
                    val transitPen = transitKeyPenalty(j)
                    for (idx in cands.indices) {
                        val next = cands[idx]
                        if (next == k) continue
                        val target = childAt[baseRow + next]
                        if (target < 0) continue
                        val r = remJ[target]
                        if (!r.isFinite()) continue
                        val nextCost = accCost + segmentCostWithArc(px, py, frame, j, k, next, step, arcSmooth) + params.keyCost +
                            params.hitWeight * dist(px[j], py[j], keyX[next], keyY[next]) + secPen + transitPen +
                            dwellSkipPenalty(frame, j, k, next)
                        if (nextCost + r <= cutoff) {
                            dfs(j, target, nextCost, false)
                        }
                    }
                }
            }

            dfs(startFrame, startNode, 0f, false)
            val result = if (bestByEndSyl.isEmpty()) {
                emptyList()
            } else {
                bestByEndSyl.values
                    .sortedBy { sp -> sp.cost + minRemainingAfterBoundary(sp.endFrame, sp.lastKey) }
                    .take(28)
            }
            spanCache[slot] = result
            return result
        }
    }

    /**
     * 构建轨迹网格与反向精确剩余代价表，供 P1 联合束搜索与经典兜底共享。
     * 外层按 nearKeys[i] 枚举键、将 segmentCost 提到节点循环外并配合扁平子表，消除长句 40ms+ 瓶颈。
     */
    internal fun buildLatticeContext(
        xs: FloatArray,
        ys: FloatArray,
        ts: LongArray? = null,
        deadlineNs: Long = Long.MAX_VALUE,
    ): LatticeContext? {
        val first = buildRawLatticeContext(xs, ys, ts, deadlineNs) ?: return null
        var frames: IntArray? = null
        var hitKeys: IntArray? = null
        decodeScoredFromContext(first, limit = 1, deadlineNs = deadlineNs, onBestPath = { f, k ->
            frames = f; hitKeys = k
        })
        val offset = pathOffset(first.px, first.py, frames, hitKeys) ?: return first
        return buildRawLatticeContext(xs, ys, ts, deadlineNs, offset[0], offset[1]) ?: first
    }

    private fun buildRawLatticeContext(
        xs: FloatArray,
        ys: FloatArray,
        ts: LongArray? = null,
        deadlineNs: Long = Long.MAX_VALUE,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ): LatticeContext? {
        if (xs.size < 2 || xs.size != ys.size) return null
        val unit = keyboard.keyUnit
        val kin = resampleWithKinematics(
            FloatArray(xs.size) { xs[it] / unit },
            FloatArray(ys.size) { ys[it] / unit },
            ts,
        )
        val n = kin.px.size
        if (n < 2) return null
        val px = if (offsetX == 0f && offsetY == 0f) kin.px else FloatArray(n) { kin.px[it] - offsetX }
        val py = if (offsetX == 0f && offsetY == 0f) kin.py else FloatArray(n) { kin.py[it] - offsetY }
        val pause = kin.pause
        val step = pathLength(px, py) / (n - 1)
        val nearKeys = Array(n) { i ->
            keys.indices.filter { k -> dist(px[i], py[i], keyX[k], keyY[k]) <= params.hitRadius }.toIntArray()
        }
        val straightUntil = IntArray(n) { i ->
            var j = i + 1
            while (j < n) {
                val dev = maxDeviation(px, py, i, j)
                val det = (j - i) * step - dist(px[i], py[i], px[j], py[j])
                val okStrict = dev <= params.straightTolerance && det <= params.straightTolerance
                val okFastArc = !okStrict && kin.hasTrustedTs && j - i >= 2 &&
                    computeEdgeArcSmoothness(i, j, kin.transitPrefix, kin.arcBreakPrefix, kin.hasTrustedTs) >= FAST_ARC_MIN_SMOOTH &&
                    dev <= FAST_ARC_TOLERANCE && det <= FAST_ARC_TOLERANCE
                if (!okStrict && !okFastArc) break
                j++
            }
            j - 1
        }
        val strictCtx = runBackwardDp(
            px, py, pause, kin.speedKwPerSec, kin.transitStrength, kin.transitPrefix, kin.arcBreakPrefix, kin.hasTrustedTs,
            step, nearKeys, straightUntil, straightUntil, deadlineNs,
        )
        val relaxedTolerance = max(params.straightTolerance, SECONDARY_STRAIGHT_TOLERANCE)
        if (!isFixedTwoKey || relaxedTolerance <= params.straightTolerance) {
            return strictCtx
        }
        // 严格 0.50 路径已连通且代价健康时直接返回，零额外分支开销、绝不拖累短句 Top-1；
        // 仅在严格图断路（或整笔几何代价明显偏高）时，启用 0.50..0.65 带罚次级弯边救回圆角断路轨迹。
        val needRelaxedFallback = strictCtx == null || strictCtx.bestGlobalCost > (n - 1) * RELAXED_TRIGGER_COST_PER_FRAME
        if (!needRelaxedFallback) return strictCtx
        val relaxedStraightUntil = IntArray(n) { i ->
            var j = straightUntil[i] + 1
            while (j < n && maxDeviation(px, py, i, j) <= relaxedTolerance &&
                (j - i) * step - dist(px[i], py[i], px[j], py[j]) <= relaxedTolerance) j++
            j - 1
        }
        return runBackwardDp(
            px, py, pause, kin.speedKwPerSec, kin.transitStrength, kin.transitPrefix, kin.arcBreakPrefix, kin.hasTrustedTs,
            step, nearKeys, straightUntil, relaxedStraightUntil, deadlineNs,
        ) ?: strictCtx
    }

    private fun runBackwardDp(
        px: FloatArray,
        py: FloatArray,
        pause: FloatArray,
        speedKwPerSec: FloatArray,
        transitStrength: FloatArray,
        transitPrefix: FloatArray,
        arcBreakPrefix: IntArray,
        hasTrustedTs: Boolean,
        step: Float,
        nearKeys: Array<IntArray>,
        straightUntil: IntArray,
        relaxedStraightUntil: IntArray,
        deadlineNs: Long,
    ): LatticeContext? {
        val n = px.size
        val nodes = charArr.size
        val last = n - 1
        val remMove = Array(n) { FloatArray(nodes) { Float.POSITIVE_INFINITY } }
        val rem = Array(n) { FloatArray(nodes) { Float.POSITIVE_INFINITY } }

        val remMoveLast = remMove[last]
        val remLast = rem[last]
        for (k in nearKeys[last]) {
            for (node in nodesByKey[k]) {
                val endWeight = syllableCostArr[node]
                if (!endWeight.isNaN()) {
                    remMoveLast[node] = endWeight
                    remLast[node] = endWeight
                }
            }
        }

        val repeatEdge = repeatStepCost
        for (i in last downTo 0) {
            if ((i and 15) == 0 && System.nanoTime() >= deadlineNs) return null
            val nearI = nearKeys[i]
            if (nearI.isEmpty()) continue
            val remMoveI = remMove[i]
            val remI = rem[i]
            val pauseBonusI = params.pauseBonus * pause[i]
            val intraRepeatEdge = intraRepeatEdgeCost(pause[i])
            val strictMaxJ = straightUntil[i]
            val maxJ = relaxedStraightUntil[i]

            for (kIdx in nearI.indices) {
                val k = nearI[kIdx]
                val kNodes = nodesByKey[k]
                if (kNodes.isEmpty()) continue
                for (j in i + 1..maxJ) {
                    val candidatesAtJ = nearKeys[j]
                    val remJ = rem[j]
                    val secPen = if (j > strictMaxJ) SECONDARY_STRAIGHT_PENALTY else 0f
                    val arcSmooth = computeEdgeArcSmoothness(i, j, transitPrefix, arcBreakPrefix, hasTrustedTs)
                    val transitPen = if (hasTrustedTs && j in 1 until last) TRANSIT_KEY_PENALTY * transitStrength[j] else 0f
                    for (idx in candidatesAtJ.indices) {
                        val next = candidatesAtJ[idx]
                        if (next == k) continue
                        val stepEdge = segmentCostWithArc(px, py, i, j, k, next, step, arcSmooth) + params.keyCost +
                            params.hitWeight * dist(px[j], py[j], keyX[next], keyY[next]) + secPen + transitPen
                        val rootTarget = rootChild[next]
                        val rootRem = if (rootTarget >= 0) remJ[rootTarget] else Float.POSITIVE_INFINITY
                        val rootHasRem = rootRem.isFinite()
                        for (nIdx in kNodes.indices) {
                            val node = kNodes[nIdx]
                            var best = remMoveI[node]
                            val target = childAt[node * keyCount + next]
                            if (target >= 0) {
                                val r = remJ[target]
                                if (r.isFinite()) {
                                    val cand = stepEdge + r
                                    if (cand < best) best = cand
                                }
                            }
                            if (rootHasRem) {
                                val endW = syllableCostArr[node]
                                if (!endW.isNaN()) {
                                    val cand = stepEdge + endW - pauseBonusI + rootRem
                                    if (cand < best) best = cand
                                }
                            }
                            remMoveI[node] = best
                        }
                    }
                }

                // 写入 remI 并做同位置至多一次重复松弛（基于 remMoveI，保证 DAG 无环）。
                val rootSame = rootChild[k]
                val rootSameRem = if (rootSame >= 0) remMoveI[rootSame] else Float.POSITIVE_INFINITY
                val rootSameFinite = rootSameRem.isFinite()
                for (nIdx in kNodes.indices) {
                    val node = kNodes[nIdx]
                    var best = min(remI[node], remMoveI[node])
                    val sameTarget = childAt[node * keyCount + k]
                    if (sameTarget >= 0) {
                        val r = remMoveI[sameTarget]
                        if (r.isFinite()) {
                            val cand = intraRepeatEdge + r
                            if (cand < best) best = cand
                        }
                    }
                    if (rootSameFinite) {
                        val endW = syllableCostArr[node]
                        if (!endW.isNaN()) {
                            val cand = repeatEdge + endW - pauseBonusI + rootSameRem
                            if (cand < best) best = cand
                        }
                    }
                    remI[node] = best
                }
            }
        }

        var bestGlobal = Float.POSITIVE_INFINITY
        for (k in nearKeys[0]) {
            val target = rootChild[k]
            if (target < 0) continue
            val h = rem[0][target]
            if (h.isFinite()) {
                val total = params.hitWeight * dist(px[0], py[0], keyX[k], keyY[k]) + h
                if (total < bestGlobal) bestGlobal = total
            }
        }
        if (!bestGlobal.isFinite()) return null
        return LatticeContext(
            px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs,
            step, nearKeys, straightUntil, relaxedStraightUntil, remMove, rem, bestGlobal,
        )
    }

    /**
     * 整笔偏移（键宽）：首选路径各命中点离键心的平均偏差，把轨迹挪回去再认。
     * 命中点不到 [OFFSET_MIN_HITS] 个不挪（短笔量不准），最多挪 [OFFSET_MAX]。
     */
    private fun pathOffset(px: FloatArray, py: FloatArray, frames: IntArray?, hitKeys: IntArray?): FloatArray? {
        if (frames == null || hitKeys == null || frames.size != hitKeys.size || frames.size < OFFSET_MIN_HITS) return null
        var dx = 0f
        var dy = 0f
        for (idx in frames.indices) {
            val frame = frames[idx]
            val key = hitKeys[idx]
            if (frame !in px.indices || key !in keys.indices) return null
            dx += px[frame] - keyX[key]
            dy += py[frame] - keyY[key]
        }
        val hits = frames.size
        val ox = (dx / hits).coerceIn(-OFFSET_MAX, OFFSET_MAX)
        val oy = (dy / hits).coerceIn(-OFFSET_MAX, OFFSET_MAX)
        return if (ox == 0f && oy == 0f) null else floatArrayOf(ox, oy)
    }

    /** 双拼合法同键音节（如 ee/ii/vv）若在当前帧有减速停留证据，按停顿强度抵扣部分 repeatCost。 */
    private fun intraRepeatEdgeCost(pauseVal: Float): Float {
        val base = repeatStepCost
        return if (isFixedTwoKey && pauseVal > 0f) (base - SAME_KEY_DWELL_DISCOUNT * pauseVal).coerceAtLeast(params.keyCost)
        else base
    }

    private class AStarState(
        val i: Int,
        val node: Int,
        val repeatUsed: Boolean,
        val g: Float,
        val f: Float,
        val code: String,
        val prev: AStarState?,
    )

    private fun segmentCost(px: FloatArray, py: FloatArray, i: Int, j: Int, a: Int, b: Int, step: Float): Float =
        segmentCostWithArc(px, py, i, j, a, b, step, arcSmooth = 0f)

    private fun segmentCostWithArc(
        px: FloatArray,
        py: FloatArray,
        i: Int,
        j: Int,
        a: Int,
        b: Int,
        step: Float,
        arcSmooth: Float,
    ): Float {
        var sum = 0f
        for (m in i + 1 until j) sum += pointToSegment(px[m], py[m], keyX[a], keyY[a], keyX[b], keyY[b])
        val arcLen = (j - i) * step
        val detour = (arcLen - dist(px[i], py[i], px[j], py[j])).coerceAtLeast(0f)
        if (arcSmooth <= 0f) {
            return params.segmentWeight * sum * step + params.detourWeight * detour
        }
        val segMult = 1f - ARC_SEG_RELIEF * arcSmooth
        val detourMult = 1f - ARC_DETOUR_RELIEF * arcSmooth
        val rawArea = sum * step
        val effectiveArea = if (arcLen > ARC_REF_SPAN && rawArea > 0f) {
            val dampedLen = ARC_REF_SPAN + (arcLen - ARC_REF_SPAN) * (1f - ARC_SPAN_DAMPING * arcSmooth)
            rawArea * (dampedLen / arcLen)
        } else rawArea
        return params.segmentWeight * segMult * effectiveArea + params.detourWeight * detourMult * detour
    }

    internal class ResampledKinematics(
        val px: FloatArray,
        val py: FloatArray,
        val pause: FloatArray,
        val speedKwPerSec: FloatArray,
        val transitStrength: FloatArray,
        val transitPrefix: FloatArray,
        val arcBreakPrefix: IntArray,
        val hasTrustedTs: Boolean,
    )

    companion object {
        const val STEP = 0.25f
        const val MAX_POINTS = 260
        const val HIT_RADIUS = 1.0f
        const val HIT_WEIGHT = 1.5f
        const val SEGMENT_WEIGHT = 1.5f
        const val KEY_COST = 0.45f
        const val REPEAT_COST = 0.6f
        const val DETOUR_WEIGHT = 3.0f
        const val SYLLABLE_COST = 0.2f
        const val SYLLABLE_PRIOR = 0.6f
        const val PAUSE_BONUS = 0.22f
        /**
         * 明显停留的判据：时间戳可信，pause 比整笔中位速度慢到 [DWELL_PAUSE_THRESHOLD] 之上，
         * 且该帧绝对速度不高于 [DWELL_MAX_SPEED] 键宽/秒。
         *
         * 只用相对降幅判不住：整笔都慢时相对值看不出停留，等间隔采样配不等步长时
         * （短步长帧天然就比中位数慢）也会把一路快滑的帧当成停留，罚于是成片生效、搜索被拖慢。
         * 绝对速度这道门限把「真停下」和「只是比同笔中位数慢」分开。
         *
         * [DWELL_MAX_SPEED] 取 4.6：目标用例停顿帧的绝对速度约 4.3 键宽/秒，快滑过境的门是 9，
         * 取在两者之间、靠近真停留的一侧，真停住的那几帧都收得住，快滑帧一律不算；
         * [DWELL_PAUSE_THRESHOLD] 0.45 高于快滑过境的 0.32 与弯段转折的 0.40，普通减速不算停留。
         * [DWELL_SKIP_PENALTY]：漏认一键省下约 0.67（键费 0.45 加落点距离项），罚 0.9 扣完仍留余量。
         */
        const val DWELL_SKIP_PENALTY = 0.9f
        /** 首选路径命中点至少这么多个才挪整笔，最多挪这么远（键宽）。 */
        const val OFFSET_MIN_HITS = 6
        const val OFFSET_MAX = 0.6f
        const val DWELL_PAUSE_THRESHOLD = 0.45f
        const val DWELL_MAX_SPEED = 4.6f
        const val STRAIGHT_TOLERANCE = 0.5f
        /** 双拼弯段次级直线容差上限（仅针对固定两键方案），次级边额外叠加 [SECONDARY_STRAIGHT_PENALTY]。 */
        const val SECONDARY_STRAIGHT_TOLERANCE = 0.65f
        const val SECONDARY_STRAIGHT_PENALTY = 0.48f
        /** 仅当严格 0.50 路径断路或均帧代价超过该阈值时才回退启用 0.65 次级弯边。 */
        private const val RELAXED_TRIGGER_COST_PER_FRAME = 0.42f
        /** 双拼同键音节（如 ee/ii/vv）局部减速停留时的 repeatCost 最大抵扣量。 */
        const val SAME_KEY_DWELL_DISCOUNT = 0.30f

        /** 快滑平滑过境特征参数：仅在可信时间戳且局部速度超过 [FAST_SPEED_START]（键宽/秒）时平滑启用，慢滑保持原行为。 */
        const val FAST_SPEED_START = 9.0f
        const val FAST_SPEED_FULL = 16.0f
        const val TRANSIT_MAX_PAUSE = 0.32f
        const val TRANSIT_MAX_TURN_RAD = 0.48f
        const val CORNER_PEAK_MIN_RAD = 0.32f
        const val ARC_MAX_INTERIOR_TURN = 0.48f
        const val ARC_MAX_INTERIOR_PAUSE = 0.40f
        const val TRANSIT_KEY_PENALTY = 0.26f
        const val ARC_SEG_RELIEF = 0.35f
        const val ARC_DETOUR_RELIEF = 0.35f
        const val ARC_REF_SPAN = 2.8f
        const val ARC_SPAN_DAMPING = 0.35f
        const val FAST_ARC_TOLERANCE = 0.60f
        const val FAST_ARC_MIN_SMOOTH = 0.40f

        private fun computeEdgeArcSmoothness(
            i: Int,
            j: Int,
            transitPrefix: FloatArray,
            arcBreakPrefix: IntArray,
            hasTrustedTs: Boolean,
        ): Float {
            if (!hasTrustedTs || j - i < 2) return 0f
            if (arcBreakPrefix[j] != arcBreakPrefix[i + 1]) return 0f
            return ((transitPrefix[j] - transitPrefix[i + 1]) / (j - i - 1).toFloat()).coerceIn(0f, 1f)
        }

        private fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
            val dx = ax - bx; val dy = ay - by
            return sqrt(dx * dx + dy * dy)
        }

        private fun pointToSegment(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
            val vx = bx - ax; val vy = by - ay
            val length = vx * vx + vy * vy
            val t = if (length <= 0f) 0f else (((x - ax) * vx + (y - ay) * vy) / length).coerceIn(0f, 1f)
            return dist(x, y, ax + t * vx, ay + t * vy)
        }

        private fun pathLength(xs: FloatArray, ys: FloatArray): Float {
            var total = 0f
            for (i in 1 until xs.size) total += dist(xs[i - 1], ys[i - 1], xs[i], ys[i])
            return total
        }

        private fun maxDeviation(px: FloatArray, py: FloatArray, i: Int, j: Int): Float {
            var worst = 0f
            for (m in i + 1 until j) worst = max(worst, pointToSegment(px[m], py[m], px[i], py[i], px[j], py[j]))
            return worst
        }

        internal fun resampleByStep(xs: FloatArray, ys: FloatArray): Pair<FloatArray, FloatArray> {
            val total = pathLength(xs, ys)
            val step = max(STEP, total / (MAX_POINTS - 1))
            val count = max(2, (total / step).toInt() + 1)
            return GlideDecoder.resampleTo(xs, ys, count)
        }

        internal fun resampleWithPause(xs: FloatArray, ys: FloatArray, ts: LongArray?): Triple<FloatArray, FloatArray, FloatArray> {
            val kin = resampleWithKinematics(xs, ys, ts)
            return Triple(kin.px, kin.py, kin.pause)
        }

        internal fun resampleWithKinematics(xs: FloatArray, ys: FloatArray, ts: LongArray?): ResampledKinematics {
            val (px, py) = resampleByStep(xs, ys)
            val n = px.size
            val pause = FloatArray(n)
            val speedKwPerSec = FloatArray(n)
            val transitStrength = FloatArray(n)
            val transitPrefix = FloatArray(n + 1)
            val arcBreakPrefix = IntArray(n + 1)
            if (ts == null || ts.size != xs.size || xs.size < 3 || n < 2) {
                return ResampledKinematics(px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs = false)
            }

            val totalDtMs = ts.last() - ts.first()
            if (totalDtMs < 15L) {
                return ResampledKinematics(px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs = false)
            }

            val segSpeed = FloatArray(xs.size - 1)
            val cumDist = FloatArray(xs.size)
            var monotonic = true
            for (k in 0 until xs.size - 1) {
                val d = dist(xs[k], ys[k], xs[k + 1], ys[k + 1])
                cumDist[k + 1] = cumDist[k] + d
                val rawDt = ts[k + 1] - ts[k]
                if (rawDt < 0L) monotonic = false
                val dtMs = rawDt.coerceAtLeast(1L).toFloat()
                segSpeed[k] = d / dtMs
            }
            val sortedSpeeds = segSpeed.filter { it > 0f }.sorted()
            val medianSpeed = sortedSpeeds.getOrNull(sortedSpeeds.size / 2)
                ?: return ResampledKinematics(px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs = false)
            val total = cumDist.last()
            if (medianSpeed <= 0f || total <= 0f) {
                return ResampledKinematics(px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs = false)
            }

            var origIdx = 0
            for (i in 0 until n) {
                val targetD = total * i / max(1, n - 1)
                while (origIdx < cumDist.size - 2 && cumDist[origIdx + 1] < targetD) origIdx++
                val v = segSpeed[origIdx]
                pause[i] = ((medianSpeed - v) / medianSpeed).coerceIn(0f, 1f)
                speedKwPerSec[i] = v * 1000f
            }

            if (!monotonic) {
                return ResampledKinematics(px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs = false)
            }

            val step = total / max(1, n - 1)
            val angleWin = max(1, (0.45f / max(step, 0.05f)).roundToInt())
            val turnAngle = FloatArray(n)
            for (i in 1 until n - 1) {
                val prev = max(0, i - angleWin)
                val next = min(n - 1, i + angleWin)
                val v1x = px[i] - px[prev]; val v1y = py[i] - py[prev]
                val v2x = px[next] - px[i]; val v2y = py[next] - py[i]
                val l1 = sqrt(v1x * v1x + v1y * v1y)
                val l2 = sqrt(v2x * v2x + v2y * v2y)
                if (l1 > 1e-4f && l2 > 1e-4f) {
                    val cosA = ((v1x * v2x + v1y * v2y) / (l1 * l2)).coerceIn(-1f, 1f)
                    turnAngle[i] = acos(cosA)
                }
            }

            val smoothPause = FloatArray(n)
            for (i in 1 until n - 1) {
                val lo = max(0, i - 1)
                val hi = min(n - 1, i + 1)
                var speedSum = 0f
                for (t in lo..hi) speedSum += speedKwPerSec[t]
                val speed = speedSum / (hi - lo + 1)
                // 用 3 帧平滑速度算过境停顿，屏蔽 120Hz 触控单帧时间取整抖动，同时保留真实停留减速。
                val sp = ((medianSpeed * 1000f - speed) / (medianSpeed * 1000f)).coerceIn(0f, 1f)
                smoothPause[i] = sp
                val speedFactor = ((speed - FAST_SPEED_START) / (FAST_SPEED_FULL - FAST_SPEED_START)).coerceIn(0f, 1f)
                val lowPauseFactor = ((TRANSIT_MAX_PAUSE - sp) / TRANSIT_MAX_PAUSE).coerceIn(0f, 1f)
                val isCornerPeak = turnAngle[i] >= CORNER_PEAK_MIN_RAD &&
                    turnAngle[i] >= turnAngle[i - 1] && turnAngle[i] >= turnAngle[i + 1]
                val noCornerFactor = if (isCornerPeak) 0f
                else ((TRANSIT_MAX_TURN_RAD - turnAngle[i]) / TRANSIT_MAX_TURN_RAD).coerceIn(0f, 1f)
                transitStrength[i] = speedFactor * lowPauseFactor * noCornerFactor
            }

            for (i in 0 until n) {
                transitPrefix[i + 1] = transitPrefix[i] + transitStrength[i]
                val isBreak = i in 1 until (n - 1) &&
                    (turnAngle[i] > ARC_MAX_INTERIOR_TURN || smoothPause[i] > ARC_MAX_INTERIOR_PAUSE)
                arcBreakPrefix[i + 1] = arcBreakPrefix[i] + if (isBreak) 1 else 0
            }

            return ResampledKinematics(px, py, pause, speedKwPerSec, transitStrength, transitPrefix, arcBreakPrefix, hasTrustedTs = true)
        }
    }
}
