package com.kingzcheung.xime.tapmodel

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.perf.TapFieldProbe
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 落点学习接到输入法上的那一份：一个 [TapOffsetModel]、一条后台线，以及「现在这套键盘」是哪一套。
 *
 * [TapOffsetModel] 自己不带线程、不碰文件；读盘写盘在 [TapOffsetStore]。这里把三件事串起来：
 * 键盘量出指纹与几何就叫 [use] 换一套数据，按键上判定读 [fix]，出字后记落点写 [record]，键盘收起时 [save]。
 *
 * 判定读的是 [TapOffsetModel.fieldSnapshot]——场与偏移成对的那一份，按场判定（[correctTapByField]）
 * 自己会看开关、看腹地、看布局版本与几何签名，没有几何、版本或签名不符时返回「不改判」，这一层不再重判一遍。
 *
 * 结算必须边打边做：缓冲只有几百条，只在键盘收起时结算会把一两秒之前的样本丢掉一大半。所以 [record]
 * 记完顺手比一下积压量，过了阈值就让后台线跑一次 [TapOffsetModel.flush]。
 *
 * 负反馈（删掉重打）：只记正样本时，判错会自我强化——f 被判成 g，那一下的落点就记进 g 名下，g 的地盘
 * 下次更大。能把这种错误拉回来的只有用户自己的动作：删掉、重打成另一颗。所以最近几次出字留着短历史，
 * 删除键删掉的正好是最新那一条、而紧接着打的是键盘上相邻的另一颗时，就把原来那一下的落点换算到新键上
 * 记成它的样本（[TapOffsetModel.recordNegative]）。判据与换算都在 [positionsAdjacent]、[offsetInKey]。
 *
 * 线程分工：
 * - [use]、[fix]、[record]、[noteDeleted] 在组合与按键线程上（主线程）；短历史与「待对上」只在这些地方
 *   读写，所以不加锁；删除发生在输入线程，[noteDeleted] 把它转回主线程再碰历史（见那里的注释）；
 * - 结算、读盘、存盘、清空全在唯一一条后台线上，`flush` 因此永远只有一个调用者（模型要求单消费者）；
 * - 判定侧只读一份不可变快照，它整体替换，读到的要么是旧的、要么是新的。
 *
 * 「这套键盘才是这套数据」靠两个 @Volatile 字段对上：主线程把要用的指纹写进 [requested]，后台线装完写进
 * 模型自己的 `fingerprint`；两者不等就一律不判（换键盘、还没装好、开关刚关掉都走这条路），宁可少判一次，
 * 也不拿上一套键盘的偏移去改这套键盘的字。
 *
 * 第二个「对不上」是布局版本与几何签名：[layoutVersion] 与 [layoutGeometrySignature] 是这套键盘此刻的
 * 几何版本与签名（主线程随几何写进来，两处取自同一份几何），场里带的是它算出来时用那套几何的版本与签名
 * （后台线光栅化时从几何原样带进快照）。几何一变、场还没按新几何重算的那一小段，两者不等，判定自己就不改；
 * 即使版本号因漏换、被绕过而相同，签名也能拦住拿旧几何的场去判新键位。
 *
 * 面板（设置里的「查看学习情况」）看的是 [panel]：模型刚发布的场快照（偏移、场、每颗键的样本数、几个计数、
 * 幂次）。结算、装载、清除、改幂次之后各自在后台线上换一份新的；面板不需要锁，也不去碰只在结算线程上
 * 读的 `samples(position)`。
 *
 * 面板开着期间这份统计不从内存里放掉：这一页的滑条按内存里那份统计重算场，放掉之后再拖就只有一片零。
 * 面板进出时调 [enterPanel]、[exitPanel]，[releaseMemory] 会先看这一页在不在（见那里的注释）。
 *
 * 键按位置号（见 [TapOffsetData]）说话，字母只在一头一尾：带字进来时要靠 [letterPositions] 把「删掉的是哪个
 * 字母」换算成位置，改判出去时再由按键侧那张键表查这个位置印的是什么。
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

    /** 面板滑条最后给的幂次（见 [setFieldPower]）：已经有任务在跑时不再排新的。 */
    @Volatile
    private var pendingPower = 0f

    private val powerPending = AtomicBoolean(false)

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

    /**
     * 与 [layoutVersion] 同一次写入的几何签名（见 [TapFieldGeometry.geometrySignature]），没有几何时是空串
     * （几何只要有键，签名就不会是空串，所以空串就是「没有几何」）。判定把它和 [layoutVersion] 一起交给
     * [correctTapByField] 比，两处都从同一份 geometry 取，版本属于哪份几何、签名就属于哪份。
     */
    @Volatile
    private var layoutGeometrySignature: String = ""

    /**
     * 这套键盘有几个位置（26 / 14 / 17，见 tapFieldSlots）。主线程在 [use] 里随指纹一起写进来，
     * 后台线装载时用它；[warmUp] 与 [reset] 也要它。
     */
    @Volatile
    private var layoutSlots = model.slots

    /**
     * 键表上的「字母 → 位置号」：删除键报上来的是字母，而短历史只认位置，换算在 [noteDeleted] 里做。
     * 随键表一起在 [use] 里换；不参与时留着上一套的也无害——[requested] 为 null 时那条路根本不走。
     */
    @Volatile
    private var letterPositions: Map<Char, Int> = emptyMap()

    /** 上一次结算时 [TapOffsetModel.written] 走到了哪儿：和它比，才知道缓冲里积了多少条。 */
    @Volatile
    private var settled = 0L

    /** 已经打过日志的丢弃条数，只在 [io] 上读写。 */
    private var loggedDrops = 0L

    /**
     * 上次用过的那套键盘（[use] 拿到的最后一个非空指纹）。[releaseMemory] 不消它，开关关掉也不消：
     * 设置里的面板往往在键盘收起很久之后、或者开关已经关着的时候才打开，得靠它把「上次那套」从盘上读出来看。
     */
    @Volatile
    private var lastFingerprint: String? = null

    /** 面板订阅的那一份：模型刚发布的场快照（偏移、场、每颗键的样本数、几个计数、幂次都在里面）。 */
    private val panelState = mutableStateOf(model.fieldSnapshot)

    /** 面板读的那一份，见 [TapFieldSnapshot]。只在 [publish] 里整体替换。 */
    val panel: State<TapFieldSnapshot> get() = panelState

    /**
     * 现在开着几个面板实例（正常是 0 或 1）。开着的时候统计不从内存里放掉：面板还在按内存这一份重算场，
     * 放掉之后再拖滑条，发布出去的就是一份全零的快照（见 [releaseMemory]）。
     *
     * 用计数而不是一个布尔：这一页挂在设置页的导航图里，切进切出带过渡时，新进来的那一刻退出的那一页可能
     * 还没摘掉，两个实例短暂叠在一起。布尔会被后到的 onDispose 清掉，把刚堵上的窟窿重新捅开；计数要等最后
     * 一个实例走了才算不可见。进出由面板的 DisposableEffect(Unit) 成对调用，不会落单。
     */
    private val panelOpen = AtomicInteger(0)

    /**
     * 面板开着期间有过一次释放请求被挡下（见 [releaseMemory]），[exitPanel] 据它补放一次。
     * 没有它就只能在离开面板时无条件释放——那会把键盘正开着时用的那份也放掉，用户马上要接着打字。
     *
     * 只在主线程读写（面板进出、服务放内存都在主线程上），加 @Volatile 是给读它那一侧一个明确的可见性约定。
     */
    @Volatile
    private var releaseDeferred = false

    /**
     * 短历史留几条。它只回答「删除键删掉的是不是刚才那一下」：一次删除只能对上最新那一条，再早的要么在
     * [REJECT_WINDOW_MS] 之外，要么已经被后面的点按压过去了。
     */
    private const val HISTORY = 8

    /**
     * 删掉之后多久之内重打才算「删掉重打」：与滑行那套的否定窗口是同一个数（`PersonalGlideCalibration`
     * 里的 REJECT_WINDOW_MS，也是 20 秒）。再久就不像是「这一下按歪了」。
     */
    private const val REJECT_WINDOW_MS = 20_000L

    // 最近几次真出字的点按：位置号、落点在键内的比例（左上角为 0）。整数下标循环，不分配对象。
    // 存位置号而不是存字母：字母只是这颗键此刻印的东西，换一种排列就变，而位置不变。
    // 只在主线程读写，所以不加锁。
    private val historyPosition = IntArray(HISTORY)
    private val historyX = FloatArray(HISTORY)
    private val historyY = FloatArray(HISTORY)
    private var historyHead = 0
    private var historySize = 0

    // 待对上的那一条：删掉的是哪个位置、它当时的落点（键内比例）、什么时候删的。只在主线程读写。
    private var deletedPending = false
    private var deletedPosition = 0
    private var deletedX = 0f
    private var deletedY = 0f
    private var deletedAt = 0L

    /** 删除处理在输入线程上，短历史只在主线程读写，判断要转回主线程（见 [noteDeleted]）。 */
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 判定侧看到的那一份：只有「要用的」和「装着的」是同一套时才给，否则 null（不改判）。
     * 先比 [requested]：这套键盘不参与时连模型都不碰，判定就在这一个字段上返回。
     */
    private val judging: TapFieldSnapshot?
        get() = if (requested == null) null
        else model.fingerprint?.takeIf { it == requested }?.let { model.fieldSnapshot }

    /**
     * 告诉这一层「这套键盘是哪一套」：[fingerprint] 是根标识拼出来的指纹（null = 不参与），[slots] 是这套键盘有几个
     * 位置（26 / 14 / 17，存盘按它认节），[geometry] 是刚量出来的字母几何（null = 量不出来，这一版先不送），
     * [letterPositions] 是键表上的「代表字母 → 位置号」（删除键报上来的是字母，得靠它换回来）。
     * 整套键盘没变、几何也没变时一次就返回。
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
    fun use(
        dir: File,
        fingerprint: String?,
        slots: Int,
        geometry: TapFieldGeometry?,
        letterPositions: Map<Char, Int>,
    ) {
        // 这套键盘从头到尾不参与（开关关着、不是这三类形态）：一次都不碰，连目录都不记。
        if (fingerprint == null && requested == null) return
        if (fingerprint != null) lastFingerprint = fingerprint
        this.dir = dir
        this.letterPositions = letterPositions
        layoutSlots = slots
        val version = geometry?.layoutVersion ?: TapFieldSnapshot.NO_LAYOUT
        val geometrySignature = geometry?.geometrySignature ?: ""
        val switched = fingerprint != requested
        if (!switched && version == layoutVersion) return
        // 换了一套键盘：短历史与「待对上」属于上一套，一起清掉——否则「删掉重打」会拿上一套的落点给这一套记样本。
        if (switched) clearHistory()
        // 判定立刻按新布局那一版走：场还没按这版重算之前两边版本与签名对不上，判定自己就不改。
        layoutVersion = version
        layoutGeometrySignature = geometrySignature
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
                    model.load(TapOffsetData.empty(model.slots, null))
                } else {
                    // 先送几何、再装载：装载会把场按这份统计算一遍，算出来就该是按这套几何的。
                    geometry?.takeIf { it.layoutVersion == layoutVersion }?.let { model.setGeometry(it) }
                    TapOffsetStore.load(dir, fingerprint, slots, model)
                }
                settled = model.written
                publish()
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
    fun fix(position: Int, x: Float, y: Float, rects: Map<Int, LetterKeyRect>): Int? {
        // 这套键盘不参与时就在这一行返回：不读场快照、不读盘。
        if (requested == null) return null
        val judged = judging ?: return null
        // 探针只包住真正判的那一下（见 TapFieldProbe）：上面两条早返回不是一次判定，不该计数。
        val started = TapFieldProbe.judgeStart()
        val target = correctTapByField(
            key = position,
            x = x,
            y = y,
            rects = rects,
            field = judged.field,
            layoutVersion = layoutVersion,
            geometrySignature = layoutGeometrySignature,
            band = judged.offsets.band,
            margin = judged.offsets.margin,
            enabled = true,
        )
        TapFieldProbe.judgeEnd(started)
        return target
    }

    /**
     * 记一次真正出字的按键。[position] 是实际送出的那个位置，[pressed] 是手指真正按住的那颗键（没改判时两者相同）；
     * [x]、[y] 是落点在 [pressed] 那颗键里的比例（左上角为 0）。
     *
     * 模型要的是相对键心的归一化偏移，横向除以键宽、纵向除以键高之后减 0.5 就是——比例本身已经按下除以过了。
     * 正样本照旧按 [pressed] 的键心记（改判过就是「这一下其实想按 [position]」，落点相对按下那颗的键心）；
     * 这是已知的自我强化简化，记在按键侧那个手势包装的 commit 注释里。
     *
     * 短历史里那一条却要换算到 [position] 的键上（见 [rememberTap]）：删掉重打时要靠它还原出键盘上的位置，
     * 位置只对一种键心成立。两者不同才换算，一次改判一次，平常不取几何。
     *
     * 这套键盘的数据还没装好（刚弹出、刚转屏）时先不记：现在模型里装的还是上一套，记进去就会被随后的装载
     * 一并丢掉，记了也等于没记。
     *
     * [geometry] 只在真有「删掉重打待对上」、或者这一次是改判过的时候才会被调；平时一次也不取几何，
     * 热路径不多一次分配。
     */
    fun record(position: Int, pressed: Int, x: Float, y: Float, geometry: () -> Map<Int, LetterKeyRect>) {
        if (judging == null) return
        resolveDeleted(position, geometry)
        model.record(position, x - 0.5f, y - 0.5f)
        rememberTap(position, pressed, x, y, geometry)
        if (model.written - settled < flushThreshold) return
        if (flushPending.compareAndSet(false, true)) io.execute { settle() }
    }

    /**
     * 删除键删掉了编码里的一个字母 [letter]（说不准删的是哪个时传 null）。删掉的正好是最近一条出字记录那颗键时，
     * 把它记成「待对上」，等下一次出字来对（见 [resolveDeleted]）。
     *
     * 删除报上来的是字母，而短历史只认位置：这里先按键表换成位置号，换不到（这个字母不是任何一颗键的代表）
     * 就当不是我们记的。删除跑在输入线程上，而短历史只在主线程读写，所以这里转到主线程再判：直接读历史就是
     * 数据竞争。转一次不会把顺序弄反：删除与之后那一下点按之间隔着用户的手。
     */
    fun noteDeleted(letter: Char?) {
        // 这套键盘不参与时连主线程都不打扰：开关关着、不接的形态时一次都不碰。
        if (requested == null) return
        val deleted = letter?.lowercaseChar() ?: return
        val position = letterPositions[deleted] ?: return
        mainHandler.post { armDeleted(position) }
    }

    /** 删掉的确实是最新那条记录：把它记成待对上。早于最新那条的删不掉（用户删的是右端）。 */
    private fun armDeleted(position: Int) {
        if (historySize == 0) return
        val newest = if (historyHead == 0) HISTORY - 1 else historyHead - 1
        if (historyPosition[newest] != position) return
        deletedPending = true
        deletedPosition = position
        deletedX = historyX[newest]
        deletedY = historyY[newest]
        deletedAt = SystemClock.uptimeMillis()
    }

    /**
     * 这一次出字就是「删掉之后的那一下」：三条都满足才算，然后把原来那一次的落点记成新位置的样本。
     *
     * 1. 删掉到现在不超过 [REJECT_WINDOW_MS]（再久就不是「这一下按歪了」）；
     * 2. 位置换了（重打同一颗键说明原来那次不是按歪，而是别的原因）；
     * 3. 两颗键在键盘上相邻（隔着一颗键、隔一排的，多半是改主意或拼错词，不说明刚才按歪了）。
     *
     * 待对上只留一次：这次没对上也不留给再下一次。几何里缺这两颗键（量不全、或者分体键盘那种没有位置
     * 数据的镜像键）时什么都不记——没有位置就没有换算。
     */
    private fun resolveDeleted(position: Int, geometry: () -> Map<Int, LetterKeyRect>) {
        if (!deletedPending) return
        val from = deletedPosition
        val x = deletedX
        val y = deletedY
        val age = SystemClock.uptimeMillis() - deletedAt
        deletedPending = false
        if (age > REJECT_WINDOW_MS || from == position) return
        val rects = geometry()
        if (!positionsAdjacent(from, position, rects)) return
        val origin = rects[from] ?: return
        val target = rects[position] ?: return
        // 落点从原来那颗键换算到新键上：直接复用原偏移会把方向弄反，见 [offsetInKey]。
        val offset = offsetInKey(origin, target, x, y) ?: return
        model.recordNegative(position, offset.x, offset.y)
    }

    /**
     * 把这一下出字记进短历史（环形覆盖最早的一条）。存位置号与键内比例，等着将来被删掉时拿去换算。
     *
     * 改判过的那一下（[pressed] 与 [position] 不是同一颗）要先把比例换算到 [position] 的键上：历史里这条是按
     * [position] 记的，将来删掉重打时要靠它还原绝对位置；用按下那颗键的比例去乘 [position] 这颗键的宽高，还原出来的
     * 位置会差一整颗键，算出来的偏移方向都可能反过来。
     */
    private fun rememberTap(
        position: Int,
        pressed: Int,
        x: Float,
        y: Float,
        geometry: () -> Map<Int, LetterKeyRect>,
    ) {
        var fx = x
        var fy = y
        if (position != pressed) {
            val rects = geometry()
            val from = rects[pressed]
            val to = rects[position]
            val offset = if (from != null && to != null) offsetInKey(from, to, x, y) else null
            // 量不出来就先按原样记：这一条将来也对不上（[resolveDeleted] 取不到矩形就不产生样本）。
            if (offset != null) {
                fx = offset.x + 0.5f
                fy = offset.y + 0.5f
            }
        }
        historyPosition[historyHead] = position
        historyX[historyHead] = fx
        historyY[historyHead] = fy
        historyHead = if (historyHead + 1 == HISTORY) 0 else historyHead + 1
        if (historySize < HISTORY) historySize++
    }

    /** 换了一套键盘、或者统计被放掉时清空短历史：「刚才那几下」跟着这套数据走，换了就不是同一批了。 */
    private fun clearHistory() {
        historyHead = 0
        historySize = 0
        deletedPending = false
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
     *
     * 短历史跟着一起放掉：统计都没了，留着它也没有地方落笔（下次弹出到数据装回来之前，记下的样本会被装载丢掉）。
     * 只在主线程上调（见类注释）。
     *
     * 面板开着时（[panelOpen] > 0）先不放：这一页的滑条正按内存里那份统计重算场，放掉之后再拖一下，
     * 发布给它的就是一份全零的快照——样本数、每颗键的小数字全成零，而盘上那份一直都在。这时只记下
     * [releaseDeferred]，等人离开面板时由 [exitPanel] 补放。
     */
    fun releaseMemory() {
        if (requested == null && model.fingerprint == null) return
        if (panelOpen.get() > 0) {
            releaseDeferred = true
            return
        }
        dropMemory()
    }

    /**
     * 真正把统计从内存里放掉：清短历史、让后台线把模型换成空的一份、[settled] 对齐。
     * [releaseMemory] 与 [exitPanel] 都走这里，两处不各写一份，免得一边放干净、一边留下半份。
     */
    private fun dropMemory() {
        clearHistory()
        io.execute {
            model.load(TapOffsetData.empty(model.slots, null))
            settled = model.written
        }
    }

    /**
     * 面板打开时调（设置里的「按键落点校准」页）。把这一页记成开着，让 [releaseMemory] 不再把统计从内存里放掉。
     * 与 [exitPanel] 必须成对：面板的 `DisposableEffect(Unit)` 一进一出各调一次，计数才对得上。
     */
    fun enterPanel() {
        panelOpen.incrementAndGet()
    }

    /**
     * 面板离开时调，与 [enterPanel] 成对。
     *
     * 等最后一个面板实例走了才收尾：期间若有被挡下的释放请求（键盘收起后统计本该放掉，只因面板开着而留着），
     * 这里补放一次，把这段白占的内存还回去。没有请求就什么都不做——面板关掉时键盘可能正开着、用户马上要接着
     * 打字，那时候放掉只会让下一次弹出多走一趟读盘。
     */
    fun exitPanel() {
        val remaining = panelOpen.updateAndGet { if (it > 0) it - 1 else 0 }
        if (remaining > 0) return
        if (!releaseDeferred) return
        releaseDeferred = false
        dropMemory()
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
            TapOffsetStore.load(dir, fingerprint, layoutSlots, model)
            settled = model.written
            publish()
        }
    }

    /**
     * 面板打开时调：把要展示的那一套读回内存，再发布一份。
     *
     * 看哪一套：[requested]（现在键盘上那套）→ [fingerprint]（面板自己按当前方案算出来的那一套）→
     * [lastFingerprint]（上次用过的那套）。后两个是为「开关关着」「还没弹过键盘」准备的：这时候
     * [requested] 是 null，但盘上那节数据还在，面板应该看得到它而不是一片零。
     *
     * 只读不改：[requested] 一律不动，判定与记录都不受影响（开关关着时它们本来就不跑）。
     */
    fun showPanel(dir: File, fingerprint: String?) {
        this.dir = dir
        val target = requested ?: fingerprint ?: lastFingerprint
        if (target == null || model.fingerprint == target) {
            publish()
            return
        }
        io.execute {
            // 排队期间换了一套：那一边的装载比这次新，让它赢。
            if ((requested ?: fingerprint ?: lastFingerprint) != target) return@execute
            TapOffsetStore.loadForDisplay(dir, target, model)
            publish()
        }
    }

    /**
     * 改场里的幂次（面板上那条「柔和度」滑条换算过来），立刻按当前统计重算场并发布一份给面板。面板上的滑条调它，
     * 键盘刚接上时也用偏好里那一份调一下（模型活在进程内存里，重启后默认回到配置值）。
     *
     * 已经是这个幂次就不重建场（见 [applyPower]）：键盘刚接上时会把偏好里那一份告诉模型一次，
     * 大多数时候它与模型上的值一样，那一下不该白重算一遍。
     *
     * 拖滑条时一秒能来几十个值：排队只排一个，任务里每次都只认最后一个（见 [applyPower]），免得重算排一长队、
     * 图比手指慢半秒。重算在后台线上做，和结算、存盘串着。
     */
    fun setFieldPower(power: Float) {
        // 无条件记下：即使最后又拖回原值，排队的那一次也会以这里为准，不会把场改成中间那个值。
        pendingPower = power
        if (!powerPending.compareAndSet(false, true)) return
        io.execute { applyPower() }
    }

    /** 后台线：把滑条最后给的那个幂次装上，重算一次场再发布；拖动期间可能连着跑几轮。 */
    private fun applyPower() {
        while (true) {
            val target = pendingPower
            if (model.fieldSnapshot.fieldPower != target) model.setFieldPower(target)
            publish()
            // 先放掉「排队中」再复查：这中间来的新值若排在队里（它 CAS 成功），这里就接不上、直接退出；
            // 若它 CAS 撞上了仍为 true 而没排上，就得由这里接下来，否则滑条最后那一下会被漏掉。
            powerPending.set(false)
            if (pendingPower == target || !powerPending.compareAndSet(false, true)) return
        }
    }

    /**
     * 清掉学到的落点（面板底部那个按钮）。
     *
     * 删文件、删上一版没写完的临时文件与认不出的 .bad 备份，统计、每颗键的样本数、负样本次数、丢弃条数
     * 一并归零；清完把当前这套键盘挂回去——重置之后接着学这套，不是停用它。
     * 全在后台线上，和结算、存盘串着。
     */
    fun reset() {
        val dir = dir ?: return
        // 清完之后要给谁挂着：开关关着时按「上次那套」挂，面板才看得到这套键盘的零。
        val fingerprint = requested ?: lastFingerprint
        io.execute {
            TapOffsetStore.reset(dir, model)
            // store 那一步把指纹也清了，这里把当前这套接回去。
            model.load(TapOffsetData.empty(model.slots, fingerprint))
            settled = model.written
            publish()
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
        // 没有积压就不记一笔：收起键盘、换键盘时也会走到这里，那时候 model.flush() 自己就立刻返回，
        // 记成一次「结算」会把几十纳秒的空转混进平均里，把那个数拉成假的。
        val hasSamples = end != settled
        settled = end
        if (hasSamples) {
            // 探针包住算那一段（见 TapFieldProbe）：摊场就在 model.flush() 里；换面板快照、记日志都不算进去。
            val started = TapFieldProbe.settleStart()
            model.flush()
            TapFieldProbe.settleEnd(started)
        }
        // 偏移、场、样本数、负样本次数都跟着这一轮结算变了：顺手换一份给面板。
        publish()
        logDrops()
    }

    /** 面板订阅的那一份换成「现在」：模型刚发布的那份场快照。谁都可以调，只是换一个不可变引用。 */
    private fun publish() {
        panelState.value = model.fieldSnapshot
    }

    /**
     * 缓冲满了丢掉的样本数：进了日志，也上了面板顶部那一行。
     * 丢掉说明结算没跟上，调 [TapOffsetConfig.bufferCapacity] 之前先看这条。
     *
     * 丢弃数是「这一份数据期间」的（见 [TapOffsetModel.load]）：换数据、清除之后它从零起，
     * 这里的基准跟着退回去，否则新的一轮再也不报。
     */
    private fun logDrops() {
        val drops = model.dropped
        if (drops < loggedDrops) loggedDrops = 0L
        if (drops <= loggedDrops) return
        Log.i(TAG, "落点样本缓冲满，丢了 ${drops - loggedDrops} 条（累计 $drops 条）")
        loggedDrops = drops
    }
}
