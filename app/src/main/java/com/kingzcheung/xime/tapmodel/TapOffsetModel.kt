package com.kingzcheung.xime.tapmodel

import kotlin.math.pow

/**
 * 采样与结算。纯 Kotlin，不碰 Android，电脑上能直接测；线程由接入侧提供，这里一个都不建。
 *
 * 分成三层，各碰各的东西：
 * - 写作层 [record]：按键线程调用，只把一次落点追加进环缓冲，不碰统计、不做乘法、不加锁、不分配；
 * - 结算层 [flush]：后台线程调用，把缓冲里的样本一次取走，整批衰减并累加到统计上，算出新的偏移，
 *   构造一份新的 [TapOffsetSnapshot] 换上去；
 * - 读取层 [snapshot]：判定线程只读这份不可变快照，永远看不到结算到一半的状态。
 *
 * 统计一共 81 个数，分两份：键层（26 个字母各一份样本数、横向和、纵向和）与全区（各一份）。
 * 每按一次就把这两层都乘一次衰减系数 λ，再把样本加进去：
 * ```
 * n = n × λ + 1，sumX = sumX × λ + dx，sumY = sumY × λ + dy
 * ```
 * 整批结算与逐次结算完全等价：一批 k 条里最新的样本权重 1，往前每退一条多乘一个 λ，旧数据整体
 * 乘 λ^k，所以结算不必真的一条一条衰减。
 *
 * 取偏移（结算时才做）横纵各算一遍，然后截断到 ±limit：
 * ```
 * offset_global = sum_g / (n_g + K_global)
 * offset_key    = (sum_k + K_key × offset_global) / (n_k + K_key)
 * ```
 * 键没有样本时结果严格等于全区；全都没数据就是 0。收缩管「样本少」，衰减管「样本旧」。
 *
 * 并发：写入是单生产者、结算是单消费者。缓冲用两个只增不减的序号 `produced`/`consumed`
 * （都是 @Volatile）表示占用，写入只在 `produced` 的位置落一条、写完再推 `produced`；
 * 结算先读 `produced` 的快照，拷贝 [consumed, produced) 这一段，再推 `consumed`。
 * 因此写入不会阻塞读取，结算也不会读到写了一半的记录。
 *
 * 统计整份能取出（[export]）与灌入（[load]），存盘在 [TapOffsetStore]：灌入后立刻发布一份新快照，
 * 判定侧下一次读到的就是新数据；取与灌都从后台的存盘线程来，和结算互斥。
 */
class TapOffsetModel(
    val config: TapOffsetConfig = TapOffsetConfig(),
) {
    private val capacity = config.bufferCapacity

    // ---- 写作层：单生产者，只碰这几个数组和两个计数 ----

    private val letters = CharArray(capacity)
    private val dxs = FloatArray(capacity)
    private val dys = FloatArray(capacity)

    @Volatile
    private var produced = 0L

    @Volatile
    private var consumed = 0L

    @Volatile
    private var drops = 0L

    /** 已经写进缓冲的条数（含已被结算取走的）。 */
    val written: Long get() = produced

    /** 因为缓冲满被丢掉的条数。 */
    val dropped: Long get() = drops

    // ---- 结算层：只有结算线程碰 ----

    /** 81 个数：键层（样本、横向和、纵向和各 26 份）在前，全区（三个各一份）在后。整批衰减就是一遍循环乘。 */
    private val data = DoubleArray(SIZE)
    private val decay = 0.5.pow(1.0 / config.halfLifeTaps)

    /** 这批样本的加权累计，按字母分开；每次结算开头清零。 */
    private val batchSamples = DoubleArray(LETTERS)
    private val batchSumsX = DoubleArray(LETTERS)
    private val batchSumsY = DoubleArray(LETTERS)

    // ---- 读取层：整体替换，永不原地改 ----

    /** 当前的偏移快照。结算时构造一份新的整体换上去，读者拿到的永远是完整的一份。 */
    @Volatile
    var snapshot: TapOffsetSnapshot =
        TapOffsetSnapshot(FloatArray(TapOffsetSnapshot.SIZE), config.band, config.margin)
        private set

    /**
     * 这份统计属于哪套键盘（见 [tapLayoutFingerprint]），[load] 时定下来；还没装载过时是 null。
     * 落盘时按它认数据，所以由模型自己拿着，不让调用方另外再传一个、传错了把旧数据写成新指纹。
     */
    @Volatile
    var fingerprint: String? = null
        private set

    /**
     * 记一次按键：落点是相对键中心的 [dx]、[dy]（已按键宽、键高归一化）。
     *
     * 只写缓冲，不碰统计、不做乘法。缓冲满了就丢掉这一条并记账——不覆盖旧样本，也不在这里临时结算。
     * 只收 26 个小写字母，非有限值也不算，免得坏数据占掉容量。
     */
    fun record(letter: Char, dx: Float, dy: Float) {
        if (letter < 'a' || letter > 'z' || !dx.isFinite() || !dy.isFinite()) return
        val end = produced
        if (end - consumed >= capacity) {
            drops += 1
            return
        }
        val slot = (end % capacity).toInt()
        letters[slot] = letter
        dxs[slot] = dx
        dys[slot] = dy
        // 三条都写完了才推序号：结算读到这个序号时，记录一定已经完整。
        produced = end + 1
    }

    /**
     * 把缓冲里的样本一次取走、结算、换上新快照。没有样本时直接返回：不动任何计数，也不换快照，
     * 高频调用也只多读两个序号。
     *
     * 加锁是为了和 [export]、[load] 互斥：那两处也从别的线程整份读写统计，不能读到一个算了一半的表。
     */
    @Synchronized
    fun flush() {
        val end = produced
        val start = consumed
        if (end == start) return
        val count = (end - start).toInt()
        batchSamples.fill(0.0)
        batchSumsX.fill(0.0)
        batchSumsY.fill(0.0)
        var batchN = 0.0
        var batchX = 0.0
        var batchY = 0.0
        // 从最新往回走：最新的样本权重 1，往前每退一条多乘一个 λ。循环跑完，weight 正好是 λ^count。
        var weight = 1.0
        for (i in count - 1 downTo 0) {
            val slot = ((start + i) % capacity).toInt()
            val key = letters[slot] - 'a'
            val x = dxs[slot].toDouble()
            val y = dys[slot].toDouble()
            batchSamples[key] += weight
            batchSumsX[key] += weight * x
            batchSumsY[key] += weight * y
            batchN += weight
            batchX += weight * x
            batchY += weight * y
            weight *= decay
        }
        // 这批已经拷进临时量，缓冲立刻还给写作侧。
        consumed = end
        // 旧数据整体老化这一次（λ^count），再把这批加权样本加上去。
        for (i in data.indices) data[i] *= weight
        for (k in 0 until LETTERS) {
            if (batchSamples[k] > 0.0) {
                data[KEY_SAMPLES + k] += batchSamples[k]
                data[KEY_SUMS_X + k] += batchSumsX[k]
                data[KEY_SUMS_Y + k] += batchSumsY[k]
            }
        }
        data[GLOBAL_SAMPLES] += batchN
        data[GLOBAL_SUMS_X] += batchX
        data[GLOBAL_SUMS_Y] += batchY
        snapshot = TapOffsetSnapshot(buildOffsets(), config.band, config.margin)
    }

    /**
     * 取一份统计与它的指纹，用来落盘。整份拷走，之后结算继续跑也不影响这一份。
     */
    @Synchronized
    fun export(): TapOffsetData = TapOffsetData.of(fingerprint, data)

    /**
     * 换成另一份统计：读盘、换键盘时用。缓冲里还没结算的样本一并丢掉——它们属于上一份数据，
     * 算进新数据就是把别的键盘的落点混了进来。写完后立刻发布一份新快照，判定侧下一次读到的就是新数据。
     */
    @Synchronized
    fun load(loaded: TapOffsetData) {
        System.arraycopy(loaded.stats, 0, data, 0, data.size)
        consumed = produced
        snapshot = TapOffsetSnapshot(buildOffsets(), config.band, config.margin)
        fingerprint = loaded.fingerprint
    }

    /**
     * 这颗键现在还记得多少次按下（衰减后的样本数），收敛到 1/(1-λ)。只在结算线程上读，
     * 给观测和测试核对用；判定走 [snapshot]，不碰这里。
     */
    @Synchronized
    fun samples(letter: Char): Double =
        if (letter < 'a' || letter > 'z') 0.0 else data[KEY_SAMPLES + (letter - 'a')]

    private fun buildOffsets(): FloatArray {
        val out = FloatArray(TapOffsetSnapshot.SIZE)
        val n = data[GLOBAL_SAMPLES]
        val globalX = data[GLOBAL_SUMS_X] / (n + config.shrinkGlobal)
        val globalY = data[GLOBAL_SUMS_Y] / (n + config.shrinkGlobal)
        out[TapOffsetSnapshot.GLOBAL_X] = clamp(globalX)
        out[TapOffsetSnapshot.GLOBAL_Y] = clamp(globalY)
        for (k in 0 until LETTERS) {
            val count = data[KEY_SAMPLES + k]
            if (count > 0.0) {
                out[k] = clamp((data[KEY_SUMS_X + k] + config.shrinkKey * globalX) / (count + config.shrinkKey))
                out[TapOffsetSnapshot.KEY_Y + k] =
                    clamp((data[KEY_SUMS_Y + k] + config.shrinkKey * globalY) / (count + config.shrinkKey))
            } else {
                out[k] = clamp(globalX)
                out[TapOffsetSnapshot.KEY_Y + k] = clamp(globalY)
            }
        }
        return out
    }

    private fun clamp(value: Double): Float = value.toFloat().coerceIn(-config.limit, config.limit)

    /** 统计的布局（哪一段是哪颗键的哪个量）以 [TapOffsetData] 为准，这里只是简写，免得两处各写一套下标。 */
    private companion object {
        const val LETTERS = TapOffsetData.LETTERS
        const val KEY_SAMPLES = TapOffsetData.KEY_SAMPLES
        const val KEY_SUMS_X = TapOffsetData.KEY_SUMS_X
        const val KEY_SUMS_Y = TapOffsetData.KEY_SUMS_Y
        const val GLOBAL_SAMPLES = TapOffsetData.GLOBAL_SAMPLES
        const val GLOBAL_SUMS_X = TapOffsetData.GLOBAL_SUMS_X
        const val GLOBAL_SUMS_Y = TapOffsetData.GLOBAL_SUMS_Y
        const val SIZE = TapOffsetData.SIZE
    }
}
