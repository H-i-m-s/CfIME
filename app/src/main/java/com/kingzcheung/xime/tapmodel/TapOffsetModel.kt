package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * 采样与结算。纯 Kotlin，不碰 Android，电脑上能直接测；线程由接入侧提供，这里一个都不建。
 *
 * 分成三层，各碰各的东西：
 * - 写作层 [record]：按键线程调用，只把一次落点追加进环缓冲，不碰统计、不做乘法、不加锁、不分配；
 * - 结算层 [flush]：后台线程调用，把缓冲里的样本一次取走，整批衰减并累加到统计上，算出新的偏移，
 *   构造一份新的 [TapOffsetSnapshot] 换上去；
 * - 读取层 [snapshot]、[fieldSnapshot]：判定线程只读这两份不可变快照，永远看不到结算到一半的状态。
 *
 * 统计分两份：键层（每个位置各一份样本数、横向和、纵向和）与全区（各一份）。
 * 位置号是这颗键的第一个字母在**来源那套**标准排布里是第几颗（见 [TapOffsetData]），与字母无关；
 * 26 键二十六个位置、十四键十四个、十七键十七个——槽位数随根变，由 [load] 带进来的那份数据把它定下来。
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
 * 结算完偏移之后，如果收到过这套键盘的几何（[setGeometry]），顺手把偏移光栅化成一张位移场
 * （[rasterizeTapField]），与偏移、版本、几个计数封成一份 [TapFieldSnapshot] 整体换上（[fieldSnapshot]）。
 * 场是从偏移算出来的，两者必须成对发布；只发偏移的话，判定就会拿旧统计的场去挪新数据下的落点。
 *
 * 统计整份能取出（[export]）与灌入（[load]），存盘在 [TapOffsetStore]：灌入后立刻发布一份新快照，
 * 判定侧下一次读到的就是新数据；取与灌都从后台的存盘线程来，和结算互斥。
 */
class TapOffsetModel(
    val config: TapOffsetConfig = TapOffsetConfig(),
) {
    private val capacity = config.bufferCapacity

    // ---- 写作层：单生产者，只碰这几个数组和两个计数 ----

    private val positions = IntArray(capacity)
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

    /** 因为缓冲满被丢掉的条数。它是「这一份数据期间」的数：换一套数据、清空之后从头算（见 [load]）。 */
    val dropped: Long get() = drops

    /**
     * 负样本（删掉重打对上过的）累计条数。它跟着这份数据走：落盘时写进这一节，[load] 时从盘上恢复，
     * 换一套键盘各算各的；只有清空数据（写一份空数据进去）才会归零。
     *
     * 只在写作线程（出字的那一条）上自增，读的人在别处（结算发布快照、面板），所以是 @Volatile。
     */
    @Volatile
    var negatives: Long = 0L
        private set

    /**
     * 这套键盘一共攒下过多少下落点：每收下一条样本加一（见 [record]），**只增不减、不衰减**。
     *
     * 与「加权样本数」（结算里那组按半衰期打折的量）是两回事：那个回答「现在还记着多少」，收敛在一个常数附近；
     * 它回答「一共记过多少」。它跟着这份数据走：落盘时写进这一节，[load] 时从盘上恢复，
     * 换一套键盘各算各的；只有清空数据（写一份空数据进去）才会归零。
     *
     * 只在写作线程（出字的那一条）上自增，读的人在别处（结算发布快照、面板），所以是 @Volatile。
     */
    @Volatile
    var totalTaps: Long = 0L
        private set

    /**
     * 这套键盘有几个位置（26 / 14 / 17）：换根时由 [load] 带进来的那份数据定下来，结算与发布都按它走。
     *
     * 写作线程也读它（在门口挡住不在这套键盘里的落点号），所以是 @Volatile；改它只在 [resize] 里、也就那把锁里。
     */
    @Volatile
    var slots = INITIAL_SLOTS
        private set

    // ---- 结算层：只有结算线程碰 ----

    /** 全区三份在前，每个位置三份在后（见 [TapOffsetData]）。整批衰减就是一遍循环乘。 */
    private var data = DoubleArray(TapOffsetData.sizeOf(slots))
    private val decay = 0.5.pow(1.0 / config.halfLifeTaps)

    /** 这批样本的加权累计，按位置分开；每次结算开头清零。换根时跟着重新分配（见 [resize]）。 */
    private var batchSamples = DoubleArray(slots)
    private var batchSumsX = DoubleArray(slots)
    private var batchSumsY = DoubleArray(slots)

    // ---- 读取层：整体替换，永不原地改 ----

    /** 当前的偏移快照。结算时构造一份新的整体换上去，读者拿到的永远是完整的一份。 */
    @Volatile
    var snapshot: TapOffsetSnapshot =
        TapOffsetSnapshot(FloatArray(TapOffsetSnapshot.sizeOf(slots)), config.band, config.margin)
        private set

    /**
     * 判定侧该读的这一份：偏移、位移场、布局版本与几个计数。结算与装载各自构造一份整体换上去，
     * 不加锁读——它是个 volatile 引用，读到的要么是旧的、要么是新的。
     *
     * 只关心偏移的调用方仍可读 [snapshot]，两者是同一个对象；但场与偏移要一起用的时候必须读这里。
     */
    @Volatile
    var fieldSnapshot: TapFieldSnapshot =
        TapFieldSnapshot(
            offsets = snapshot,
            field = null,
            geometry = null,
            layoutVersion = TapFieldSnapshot.NO_LAYOUT,
            fieldScaleX = 0f,
            globalSamples = 0L,
            keysWithData = 0,
            keySamples = FloatArray(slots),
            drops = 0L,
            negatives = 0L,
            totalTaps = 0L,
            fieldPower = config.fieldPower,
        )
        private set

    /**
     * 位移场的幂次（见 [TapOffsetConfig.fieldPower]）：越大越接近「只有最近的键说了算」，越小摊得越开。
     *
     * 可以改，见 [setFieldPower]；默认取配置里的值。换数据、清空都不动它：这是整套键盘的调法，
     * 不是某一套数据的属性。
     */
    @Volatile
    private var fieldPower = config.fieldPower

    // ---- 几何：调用方量好布局后送进来，结算时读一遍 ----

    /**
     * 这套键盘的几何，由调用方在布局量好之后送进来（[setGeometry]）。没有它就只学偏移、不算场。
     * 写入在量布局的那一侧，读取在结算线程；volatile 换引用，读到的要么是旧的、要么是新的。
     */
    @Volatile
    private var geometry: TapFieldGeometry? = null

    // ---- 统计属于哪套键盘，见 [tapLayoutFingerprint] ----

    /**
     * 这份统计属于哪套键盘（见 [tapLayoutFingerprint]），[load] 时定下来；还没装载过时是 null。
     * 落盘时按它认数据，所以由模型自己拿着，不让调用方另外再传一个、传错了把旧数据写成新指纹。
     */
    @Volatile
    var fingerprint: String? = null
        private set

    /**
     * 记一次按键：落点是相对键心的 [dx]、[dy]（已按键宽、键高归一化），记在 [position] 这个位置上。
     *
     * 校验过（位置在、两个轴都是有限值）就先把累计落点数 [totalTaps] 加一，再往缓冲里放；缓冲满了就把这一条
     * 丢掉并记账——不覆盖旧样本，也不在这里临时结算，但这一下仍算攒过一次，所以计数加在缓冲那一关之前。
     * 位置号不在这套键盘里的（换过根以后的旧记录）、轴不是有限值的，都不算，免得坏数据占掉容量。
     */
    fun record(position: Int, dx: Float, dy: Float) {
        if (position < 0 || position >= slots || !dx.isFinite() || !dy.isFinite()) return
        totalTaps += 1
        val end = produced
        if (end - consumed >= capacity) {
            drops += 1
            return
        }
        val slot = (end % capacity).toInt()
        positions[slot] = position
        dxs[slot] = dx
        dys[slot] = dy
        // 三条都写完了才推序号：结算读到这个序号时，记录一定已经完整。
        produced = end + 1
    }

    /**
     * 记一次负样本的落点：这个落点其实属于 [position] 这个位置，但当时被判成了别的键，用户删掉重打对上了
     * （判据见 [positionsAdjacent] 与 [offsetInKey]）。
     *
     * 走的就是 [record] 那条路：同一个环缓冲、同一条衰减、同一个收缩与截断，不另开统计，累计落点数也在那里
     * 一并加一。也不给更高权重：
     * n 在公式里是「这块落了多少次」，收缩（n + K）与半衰期都按它调，把一份落点记成两份等于凭空多一个样本，
     * 模型只会更自信，均值却只挪一格。修正的力量来自「这个位置那里又多了一次真实落点」。
     *
     * 计数无条件加：它记的是「被改对过多少次」，不是「存进去了多少条」——缓冲满被丢掉的那一次也是一次纠正。
     */
    fun recordNegative(position: Int, dx: Float, dy: Float) {
        record(position, dx, dy)
        negatives += 1
    }

    /**
     * 把缓冲里的样本一次取走、结算、换上新快照。没有样本时直接返回：不动任何计数，也不换快照，
     * 高频调用也只多读两个序号。
     *
     * 加锁是为了和 [export]、[load] 互斥：那两处也从别的线程整份读写统计，不能读到一个算了一半的表。
     * 光栅化也在这把锁里做：它读的正是刚算完的这份统计，算出来的场必须与偏移一起换上去，
     * 否则中途 [load] 换掉数据，这里就会把用旧统计算出来的场盖到新数据上。两者都在后台线程上跑，
     * 代价只是存盘要等这一张场算完。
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
            val position = positions[slot]
            val x = dxs[slot].toDouble()
            val y = dys[slot].toDouble()
            // 换过根之后槽位数少了：超出这套键盘的那几条不算进统计（衰减仍然按它们的位置走）。
            if (position in 0 until slots) {
                batchSamples[position] += weight
                batchSumsX[position] += weight * x
                batchSumsY[position] += weight * y
            }
            batchN += weight
            batchX += weight * x
            batchY += weight * y
            weight *= decay
        }
        // 这批已经拷进临时量，缓冲立刻还给写作侧。
        consumed = end
        // 旧数据整体老化这一次（λ^count），再把这批加权样本加上去。
        for (i in data.indices) data[i] *= weight
        for (position in 0 until slots) {
            val samples = batchSamples[position]
            if (samples > 0.0) {
                data[TapOffsetData.samplesIndex(position)] += samples
                data[TapOffsetData.sumsXIndex(position)] += batchSumsX[position]
                data[TapOffsetData.sumsYIndex(position)] += batchSumsY[position]
            }
        }
        data[TapOffsetData.GLOBAL_SAMPLES] += batchN
        data[TapOffsetData.GLOBAL_SUMS_X] += batchX
        data[TapOffsetData.GLOBAL_SUMS_Y] += batchY
        val offsets = TapOffsetSnapshot(buildOffsets(), config.band, config.margin)
        snapshot = offsets
        publishField(offsets)
    }

    /**
     * 取一份统计与它的指纹，用来落盘。整份拷走，之后结算继续跑也不影响这一份。
     *
     * 纠正次数与累计落点数一并带走：它们都是这份数据的一部分（见 [TapOffsetData.negatives]、
     * [TapOffsetData.totalTaps]），落盘不带上它们，键盘收收放放就把它们丢了。
     */
    @Synchronized
    fun export(): TapOffsetData = TapOffsetData.of(slots, fingerprint, data, negatives, totalTaps)

    /**
     * 接收一套键盘的几何，供结算时算位移场。可以反复调用，后来的覆盖先前的：换语言、转屏、
     * 改键宽都会走到这里。
     *
     * 只存下来，不当场重算：场是拿当前统计计算的，等下一次 [flush] 与那一轮的偏移一起发布。
     * 中间这段旧场还在，但它带着旧的布局版本与几何签名，判定侧对不上就不会用（见 [correctTapByField]）。
     * 要让判定立刻按新几何走，紧接着调一次 [rebuildField]。
     */
    fun setGeometry(geometry: TapFieldGeometry) {
        this.geometry = geometry
    }

    /**
     * 用当前统计与已经收下的几何重算一张场，换上去。几何变了、统计却没变时用它：只调 [setGeometry]
     * 要等下一批样本结算才会换场，那之前判定拿的还是按旧几何算出来的场——同一套布局下调了行高、
     * 挪了按键就是这样，场里的数会按旧坐标挪新落点。
     *
     * 与 [flush] 同一把锁：算场要读 [data]，中途被 [load] 换掉，就会把按旧统计算出来的场盖到新数据上。
     * 光栅化要数遍全表，所以由后台线程在送几何的那一侧调，不放量布局的主线程。
     */
    @Synchronized
    fun rebuildField() {
        // 偏移没变，场必须与它成对：拿同一份快照去算（见 [TapFieldSnapshot]）。
        publishField(snapshot)
    }

    /**
     * 改位移场的幂次并立即重建场（面板上那条「柔和度」滑条经偏好换算成这个幂次）。
     *
     * 幂次只决定场怎么摊，不影响每颗键的偏移与样本：所以不碰统计、不衰减、不换偏移，只把场按新幂次重算一遍
     * 换上去。与结算同一把锁：光栅化要读本统计，中途被 [load] 换掉，就会把按旧统计算出来的场盖到新数据上。
     *
     * 重算要数遍全表，调用方在后台线上调；改的时候用户不在打字，慢一点没关系。
     */
    @Synchronized
    fun setFieldPower(power: Float) {
        require(power.isFinite() && power > 0f) { "fieldPower: $power" }
        fieldPower = power
        publishField(snapshot)
    }

    /**
     * 换成另一份统计：读盘、换键盘时用。缓冲里还没结算的样本一并丢掉——它们属于上一份数据，
     * 算进新数据就是把别的键盘的落点混了进来。写完后立刻发布一份新快照，判定侧下一次读到的就是新数据；
     * 场也一并重算：数据换了场不换，判定就还在按旧数据挪落点。
     *
     * 纠正次数与累计落点数跟着数据走：从 [TapOffsetData.negatives]、[TapOffsetData.totalTaps] 恢复，装载不会把
     * 它们清零；丢弃条数只描述本次驻留，换一套、或者被清空之后新的一轮从头算。
     */
    @Synchronized
    fun load(loaded: TapOffsetData) {
        resize(loaded.slots)
        System.arraycopy(loaded.stats, 0, data, 0, data.size)
        consumed = produced
        // 先换数再发布：下面那一份快照要把新的数带出去，反了就是「数据已换、计数还是上一套的」。
        // 纠正次数与累计落点数都是这份数据的属性，跟着盘上那一份走；丢弃条数只说这一次驻留，归零。
        negatives = loaded.negatives
        totalTaps = loaded.totalTaps
        drops = 0L
        val offsets = TapOffsetSnapshot(buildOffsets(), config.band, config.margin)
        snapshot = offsets
        publishField(offsets)
        fingerprint = loaded.fingerprint
    }

    /**
     * 这颗键现在还记得多少次按下（衰减后的样本数），收敛到 1/(1-λ)。只在结算线程上读，
     * 给观测和测试核对用；判定走 [snapshot]，不碰这里。
     */
    @Synchronized
    fun samples(position: Int): Double =
        if (position < 0 || position >= slots) 0.0 else data[TapOffsetData.samplesIndex(position)]

    /** 换根（26 ↔ 14 ↔ 17）：统计与批量的格子数跟着变，旧统计整份作废——换数据本来就是整份换。 */
    private fun resize(newSlots: Int) {
        if (newSlots == slots) return
        slots = newSlots
        data = DoubleArray(TapOffsetData.sizeOf(newSlots))
        batchSamples = DoubleArray(newSlots)
        batchSumsX = DoubleArray(newSlots)
        batchSumsY = DoubleArray(newSlots)
    }

    private fun buildOffsets(): FloatArray {
        val out = FloatArray(TapOffsetSnapshot.sizeOf(slots))
        val n = data[TapOffsetData.GLOBAL_SAMPLES]
        val globalX = data[TapOffsetData.GLOBAL_SUMS_X] / (n + config.shrinkGlobal)
        val globalY = data[TapOffsetData.GLOBAL_SUMS_Y] / (n + config.shrinkGlobal)
        out[TapOffsetSnapshot.GLOBAL_X] = clamp(globalX)
        out[TapOffsetSnapshot.GLOBAL_Y] = clamp(globalY)
        for (position in 0 until slots) {
            val count = data[TapOffsetData.samplesIndex(position)]
            val index = TapOffsetSnapshot.indexOf(position)
            if (count > 0.0) {
                out[index] = clamp(
                    (data[TapOffsetData.sumsXIndex(position)] + config.shrinkKey * globalX) / (count + config.shrinkKey),
                )
                out[index + 1] = clamp(
                    (data[TapOffsetData.sumsYIndex(position)] + config.shrinkKey * globalY) / (count + config.shrinkKey),
                )
            } else {
                out[index] = clamp(globalX)
                out[index + 1] = clamp(globalY)
            }
        }
        return out
    }

    private fun clamp(value: Double): Float = value.toFloat().coerceIn(-config.limit, config.limit)

    /**
     * 拿刚算完的偏移与手里的几何算一张位移场，与偏移、版本、计数封成一份新的 [TapFieldSnapshot] 整体换上去。
     * 只在 [flush]、[load] 里调，也就在那把锁里：这时 [data] 已经定下来，不会有人在这中间改它。
     *
     * 没有几何时场为空、版本取 [TapFieldSnapshot.NO_LAYOUT]：判定退回纯几何，也就是不改判。
     * 偏移照样发布——学到的偏移还有别的用处，不该因为差一套几何就不更新。
     */
    private fun publishField(offsets: TapOffsetSnapshot) {
        val geometry = geometry
        // 每颗键的样本数一并写进快照：面板要看「哪颗键攒了多少」，而这量原来只能从结算线程读。
        val samples = FloatArray(slots) { data[TapOffsetData.samplesIndex(it)].toFloat() }
        fieldSnapshot = TapFieldSnapshot(
            offsets = offsets,
            field = geometry?.let { rasterizeField(offsets, it) },
            geometry = geometry,
            layoutVersion = geometry?.layoutVersion ?: TapFieldSnapshot.NO_LAYOUT,
            fieldScaleX = fullScaleX(geometry),
            // 样本数是衰减累加出来的小数，读的人要的是「攒了多少下」，取整即可。
            globalSamples = data[TapOffsetData.GLOBAL_SAMPLES].roundToLong(),
            keysWithData = countKeysWithData(),
            keySamples = samples,
            // 丢弃、负样本与累计落点数都由写作侧推，这里只是顺手抄一个当下的值；它们的更新与结算不同步，差这一拍没有影响。
            drops = drops,
            negatives = negatives,
            totalTaps = totalTaps,
            fieldPower = fieldPower,
        )
    }

    /**
     * 只取字母键矩形（位置号 < 划界键起点且不超出槽位数）：划界键的偏移恒为 0，
     * 混进逆距离加权会把边缘字母的场修正量往 0 稀释；标尺也只按字母键算。
     */
    private fun letterRectsOf(geometry: TapFieldGeometry): Map<Int, LetterKeyRect> =
        geometry.rects.filterKeys { it < TAP_FIELD_BOUNDARY_POSITION_BASE && it < slots }

    /**
     * 满色对应的横向修正量（dp）：偏移上限是「占键宽的比例」，换成 dp 得乘键宽——取各字母键的平均值。
     *
     * 光栅化时每一格限幅到这个上限乘它最近那颗键的宽，键宽不同的键盘上同一个比例换出来的长度也不同，
     * 所以看场的时候不能拿「最大的那一格」当满色（一换幂次，最大处就变了，深浅就没得比）。
     * 划界键不参与平均，宽空格、宽回车不会把标尺拉漂；过滤后一个字母键都不剩时退回全部矩形，防除零。
     */
    private fun fullScaleX(geometry: TapFieldGeometry?): Float {
        if (geometry == null) return 0f
        val letterRects = letterRectsOf(geometry).values.ifEmpty { geometry.rects.values }
        var widthSum = 0f
        for (rect in letterRects) widthSum += rect.width
        return config.limit * widthSum / letterRects.size
    }

    /** 把每颗字母键的比例偏移与几何交给光栅化：场里的数是长度（dp），偏移要以键宽、键高换算，见 [rasterizeTapField]。划界键不参与。 */
    private fun rasterizeField(offsets: TapOffsetSnapshot, geometry: TapFieldGeometry): TapField =
        rasterizeTapField(
            layoutVersion = geometry.layoutVersion,
            geometrySignature = geometry.geometrySignature,
            keys = letterRectsOf(geometry).map { (position, rect) ->
                TapFieldKey(
                    position = position,
                    centerX = rect.centerX,
                    centerY = rect.centerY,
                    width = rect.width,
                    height = rect.height,
                    offsetX = offsets.offsetX(position),
                    offsetY = offsets.offsetY(position),
                )
            },
            left = geometry.left,
            top = geometry.top,
            right = geometry.right,
            bottom = geometry.bottom,
            spacing = config.fieldSpacing,
            power = fieldPower,
        )

    /** 有样本的键的个数。样本是衰减后的量，只要大于零就说明这颗键按过。 */
    private fun countKeysWithData(): Int {
        var count = 0
        for (position in 0 until slots) if (data[TapOffsetData.samplesIndex(position)] > 0.0) count++
        return count
    }

    private companion object {
        /** 还没有装过任何数据时的槽位数：二十六键，也是没有根时的约定。 */
        const val INITIAL_SLOTS = 26
    }
}
