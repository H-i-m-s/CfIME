package com.kingzcheung.xime.tapmodel

import android.util.Log
import com.kingzcheung.xime.keyboard.LetterKeyRect
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 落点学习接到输入法上的那一份：一个 [TapOffsetModel]、一条后台线，以及「现在这套键盘」是哪一套。
 *
 * [TapOffsetModel] 自己不带线程、不碰文件；读盘写盘在 [TapOffsetStore]。这里把三件事串起来：
 * 键盘量出指纹与几何就叫 [use] 换一套数据，按键上判定读 [fix]，出字后记落点写 [record]，键盘收起时 [save]。
 *
 * 判定读的是 [TapOffsetModel.fieldSnapshot]——场与偏移成对的那一份，按场判定（[correctTapByField]）
 * 自己会看开关、看腹地、看布局版本，没有几何、版本不符时返回「不改判」，这一层不再重判一遍。
 *
 * 结算必须边打边做：缓冲只有几百条，只在键盘收起时结算会把一两秒之前的样本丢掉一大半。所以 [record]
 * 记完顺手比一下积压量，过了阈值就让后台线跑一次 [TapOffsetModel.flush]。
 *
 * 线程分工：
 * - [use]、[fix]、[record] 在组合与按键线程上（主线程）；
 * - 结算、读盘、存盘、清空全在唯一一条后台线上，`flush` 因此永远只有一个调用者（模型要求单消费者）；
 * - 判定侧只读一份不可变快照，它整体替换，读到的要么是旧的、要么是新的。
 *
 * 「这套键盘才是这套数据」靠两个 @Volatile 字段对上：主线程把要用的指纹写进 [requested]，后台线装完写进
 * 模型自己的 `fingerprint`；两者不等就一律不判（换键盘、还没装好、开关刚关掉都走这条路），宁可少判一次，
 * 也不拿上一套键盘的偏移去改这套键盘的字。
 *
 * 第二个「对不上」是布局版本：[layoutVersion] 是这套键盘此刻的几何版本（主线程随几何写进来），场里带的是
 * 它算出来时用那套几何的版本（后台线光栅化时从几何原样带进快照）。几何一变、场还没按新几何重算的那一小段，
 * 两者不等，判定自己就不改。
 */
internal object TapOffsetLearning {
    private const val TAG = "CYTAP"

    private val io by lazy { Executors.newSingleThreadExecutor { Thread(it, "tap-offset").apply { isDaemon = true } } }
    private val model = TapOffsetModel()

    /**
     * 积压多少条就结算一次。取缓冲容量的一半：结算排上队、正在跑的这会儿又攒下的那些还在缓冲里，
     * 不至于在下一次结算开跑之前就写满（写满的样本是直接丢掉的）。
     */
    private val flushThreshold = (model.config.bufferCapacity / 2).toLong()

    /** 已经排上一个结算任务：避免同一批积压排上好几个，结算本身在 [io] 上串着，不会并发。 */
    private val flushPending = AtomicBoolean(false)

    /** 应用私有目录；[use] 记下。这套键盘不参与时一直是 null，存盘、读盘都直接返回。 */
    @Volatile
    private var dir: File? = null

    /** 布局要的是哪一套键盘（见 [tapLayoutFingerprint]）；null = 这套键盘不参与。主线程写，判定与后台线读。 */
    @Volatile
    private var requested: String? = null

    /**
     * 这套键盘此刻的几何版本，没有几何时是 [TapFieldSnapshot.NO_LAYOUT]。主线程随几何写进来，
     * 判定把它交给 [correctTapByField] 与场里那一版比；后台线在装载、重算时读它，用来自查这份几何是否已经过时。
     */
    @Volatile
    private var layoutVersion = TapFieldSnapshot.NO_LAYOUT

    /** 上一次结算时 [TapOffsetModel.written] 走到了哪儿：和它比，才知道缓冲里积了多少条。 */
    @Volatile
    private var settled = 0L

    /** 已经打过日志的丢弃条数，只在 [io] 上读写。 */
    private var loggedDrops = 0L

    /**
     * 判定侧看到的那一份：只有「要用的」和「装着的」是同一套时才给，否则 null（不改判）。
     * 先比 [requested]：这套键盘不参与时连模型都不碰，判定就在这一个字段上返回。
     */
    private val judging: TapFieldSnapshot?
        get() = if (requested == null) null
        else model.fingerprint?.takeIf { it == requested }?.let { model.fieldSnapshot }

    /**
     * 告诉这一层「这套键盘是哪一套」：[fingerprint] 是根标识拼出来的指纹（null = 不参与），[geometry] 是刚
     * 量出来的字母几何（null = 量不出来，这一版先不送）。整套键盘没变、几何也没变时一次就返回。
     *
     * 换一套键盘（转屏、切方案、改布局、开关动了）先把旧的结算、存下来：积压的样本属于上一套键盘，
     * 直接读新的会把它们扔掉。这些都在后台线上做，主线程只写指纹与版本，不等读盘。
     *
     * 指纹没变、几何变了（同一套布局下调了行高、挪了按键）只重算场：不读盘、不换数据，但场必须按新几何
     * 重算一遍，否则判定拿旧几何算出来的场去挪落点。
     *
     * 指纹为 null 时一律不读盘：那套键盘不参与，没有哪一节数据是给它读的。收摊时该存的那份走 [save]，
     * 存的是上一套键盘自己的那一节。
     */
    fun use(dir: File, fingerprint: String?, geometry: TapFieldGeometry?) {
        // 这套键盘从头到尾不参与（开关关着、不是 26 键全拼）：一次都不碰，连目录都不记。
        if (fingerprint == null && requested == null) return
        this.dir = dir
        val version = geometry?.layoutVersion ?: TapFieldSnapshot.NO_LAYOUT
        val switched = fingerprint != requested
        if (!switched && version == layoutVersion) return
        // 判定立刻按新布局那一版走：场还没按这版重算之前两边版本对不上，判定自己就不改。
        layoutVersion = version
        requested = fingerprint
        if (switched) {
            io.execute {
                // 排队期间又换了（连按两下转屏）：这一份已经过时，交给后面那个任务去做。
                if (requested != fingerprint) return@execute
                // 先把旧的那套结算、写盘：积压的样本与已经累计的统计都属于它，换掉之前不写就是丢掉。
                // 开关被关掉也走这一行，写的是上一套键盘自己的那一节（它带着自己的指纹）。
                saveNow(dir)
                if (fingerprint == null) {
                    // 指纹为空这一路不读盘：没有哪一节数据是给「不参与」的键盘读的，直接清空内存。
                    model.load(TapOffsetData.empty(null))
                } else {
                    // 先送几何、再装载：装载会把场按这份统计算一遍，算出来就该是按这套几何的。
                    geometry?.takeIf { it.layoutVersion == layoutVersion }?.let { model.setGeometry(it) }
                    TapOffsetStore.load(dir, fingerprint, model)
                }
                settled = model.written
            }
        } else if (geometry != null) {
            // 捕获这一版的几何活体（局部 val）：后面的任务比的是它的版本，不是参数本身可能更新到的那份。
            val measured = geometry
            io.execute {
                // 排队期间换了键盘或又量了一版：这一份也过时了，由后面的任务接手。
                if (requested != fingerprint || measured.layoutVersion != layoutVersion) return@execute
                model.setGeometry(measured)
                model.rebuildField()
            }
        }
    }

    /**
     * 按下时判一次要不要改判，见 [correctTapByField]。走到这里说明这套键盘的校准是活的（开关开着、指纹与装着
     * 的数据对得上），所以开关位传 true；没数据、开关关着时 [judging] 是 null，这里直接返回。
     */
    fun fix(key: Char, x: Float, y: Float, rects: Map<Char, LetterKeyRect>): Char? {
        // 这套键盘不参与时就在这一行返回：不读场快照、不读盘。
        if (requested == null) return null
        val judged = judging ?: return null
        return correctTapByField(
            key = key,
            x = x,
            y = y,
            rects = rects,
            field = judged.field,
            layoutVersion = layoutVersion,
            band = judged.offsets.band,
            margin = judged.offsets.margin,
            enabled = true,
        )
    }

    /**
     * 记一次真正出字的按键：落点是键内比例 [x]、[y]（左上角为 0），模型要的是相对键中心的归一化偏移，
     * 横向除以键宽、纵向除以键高之后减 0.5 就是——比例本身已经按下除以过了。只写缓冲、不写盘、不阻塞；
     * 攒够 [flushThreshold] 条就让后台线结算一批。
     *
     * 这套键盘的数据还没装好（刚弹出、刚转屏）时先不记：现在模型里装的还是上一套，记进去就会被随后的装载
     * 一并丢掉，记了也等于没记。
     */
    fun record(letter: Char, x: Float, y: Float) {
        if (judging == null) return
        model.record(letter, x - 0.5f, y - 0.5f)
        if (model.written - settled < flushThreshold) return
        if (flushPending.compareAndSet(false, true)) io.execute { settle() }
    }

    /** 键盘收起：把还在缓冲里的样本结算掉再写盘。这套键盘没参与过（[dir] 为 null）时什么都不做。 */
    fun save() {
        val dir = dir ?: return
        io.execute { saveNow(dir) }
    }

    /**
     * 键盘收起一段时间仍没弹出：把这一份统计从内存里放掉（和联想、滑行校准一样按「用键盘时载入」管）。
     * 存盘在收起那一刻就做了（见 [save]），这里只清内存；[requested] 留着——它记的是「这套键盘是哪一套」，
     * 下次弹出来还要按它把那套数据读回来（见 [warmUp]）。
     */
    fun releaseMemory() {
        if (requested == null && model.fingerprint == null) return
        io.execute {
            model.load(TapOffsetData.empty(null))
            settled = model.written
        }
    }

    /**
     * 键盘又弹出来了：把 [use] 要过的那套数据重新读回内存。收起一段时间之后统计已经放掉了（见 [releaseMemory]），
     * 而布局只在指纹变化时才调 [use]，同一套键盘再弹出来不会重跑那一步，所以由服务在弹出时叫一声。
     *
     * 还没装上时读一次；已经装着的直接就返回（收起后很快又弹出就是这个情形）。
     */
    fun warmUp() {
        val dir = dir ?: return
        val fingerprint = requested ?: return
        if (model.fingerprint == fingerprint) return
        io.execute {
            if (requested != fingerprint || model.fingerprint == fingerprint) return@execute
            TapOffsetStore.load(dir, fingerprint, model)
            settled = model.written
        }
    }

    /** 后台线：结算积压的样本。单消费者，见类注释。 */
    private fun settle() {
        try {
            flushSettled()
        } finally {
            flushPending.set(false)
        }
    }

    /** 后台线：结算 + 写盘。换键盘前和键盘收起时都用它。 */
    private fun saveNow(dir: File) {
        flushSettled()
        TapOffsetStore.save(dir, model)
    }

    /**
     * 结算缓冲里积着的那一批。先读 [TapOffsetModel.written] 走到哪儿再结算：结算期间又记进来的那些
     * 不算已结算，留着下一次再结，不会少算。
     */
    private fun flushSettled() {
        val end = model.written
        model.flush()
        settled = end
        logDrops()
    }

    /**
     * 缓冲满了丢掉的样本数：只进日志，界面上没有地方显示（查看面板留给后面那一单）。
     * 丢掉说明结算没跟上，调 [TapOffsetConfig.bufferCapacity] 之前先看这条。
     */
    private fun logDrops() {
        val drops = model.dropped
        if (drops <= loggedDrops) return
        Log.i(TAG, "落点样本缓冲满，丢了 ${drops - loggedDrops} 条（累计 $drops 条）")
        loggedDrops = drops
    }
}
