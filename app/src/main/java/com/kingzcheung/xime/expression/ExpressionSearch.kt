package com.kingzcheung.xime.expression

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.kingzcheung.xime.clipboard.AndroidPinyinFull
import com.kingzcheung.xime.clipboard.AndroidPinyinInitials
import com.kingzcheung.xime.util.FileLogger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * 表情面板的搜索：三份表（两张标签表加一份标签全拼表）在打开面板时后台读进来，
 * 查询在界面线程上跑，不加锁。
 *
 * 解析、建表、匹配、排序都在 [ExpressionIndex] 里，这个类只管加载、发布和释放。
 * 汉字取首字母、取整段拼音由构造时传进来的 [initialOf] 与 [fullPinyinOf] 提供：界面层传
 * `AndroidPinyinInitials::initialOf` 与 `AndroidPinyinFull::fullOf`，单测给假实现，
 * 那样不碰 android.icu，表就能在纯 JVM 上建起来。全拼优先用随包的标签全拼表（[LABEL_PINYIN_ASSET]，
 * 按词标音，多音字认得对），表里没有的标签才回到逐字的 [fullPinyinOf]。
 *
 * @param schedule 延迟释放的调度。默认是一条守候线程，单测可以换成手动触发的假调度。
 */
class ExpressionSearch(
    private val initialOf: (Char) -> Char?,
    private val fullPinyinOf: (Char) -> String?,
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit = ::scheduleOnDaemonThread,
) {
    /** 表发布之后就不再改动：查询读到的永远是一份自洽的快照。 */
    @Volatile private var table: ExpressionTable? = null

    /** 防止重复启动读表线程。 */
    private val loading = AtomicBoolean(false)

    /**
     * 表的身份：释放、排队释放、每次真的开始读表都加一。读表线程回来时对不上，说明这期间
     * 有人要求过释放，结果直接丢掉，免得 release 之后表又冒出来。
     */
    private val epoch = AtomicLong(0)

    private val revisionState = mutableIntStateOf(0)

    /** 表每读进来一次递增。界面拿它当 remember 的键，读完把当前输入重查一遍。 */
    val revision: Int get() = revisionState.intValue

    /** 表在不在。界面靠 [revision] 等读完，这里给日志和单测看。 */
    internal val isLoaded: Boolean get() = table != null

    /** 查一遍，返回全部结果；表还没读进来或者已经释放时返回空表。 */
    fun search(query: String): List<ExpressionResult> {
        val loaded = table ?: return emptyList()
        return ExpressionIndex.search(loaded, query)
    }

    /** 后台读三份 assets 并建表；重复调用幂等，加载中不会重复启动。 */
    fun load(context: Context) {
        val app = context.applicationContext
        loadTable { readAssets(app) }
    }

    /** 后台读表：[read] 在后台线程执行，读完发布并递增 [revision]。单测可传自建的表。 */
    internal fun loadTable(read: () -> ExpressionTable) {
        if (table != null) {
            // 表还在，这次调用说明还有人要用：撤销排队中的释放。
            epoch.incrementAndGet()
            return
        }
        if (!loading.compareAndSet(false, true)) return
        val token = epoch.incrementAndGet()
        thread(name = "expression-search", isDaemon = true) {
            try {
                val built = read()
                if (epoch.get() == token) {
                    table = built
                    revisionState.intValue++
                }
            } catch (error: Exception) {
                // 读失败就当没读过：loading 在 finally 里放开，下次打开面板会重读，不留「空表已加载」的假象。
                FileLogger.w(TAG, "表情搜索表加载失败：${error.message}")
            } finally {
                loading.set(false)
            }
        }
    }

    /** 立刻丢掉表，任意线程可调；之后再查返回空表。 */
    fun release() {
        epoch.incrementAndGet()
        table = null
    }

    /** 过一会儿再释放：面板关了先留着，这段时间里又 [load] 就取消这次释放。 */
    fun scheduleRelease(delayMs: Long) {
        val token = epoch.incrementAndGet()
        schedule(delayMs) {
            if (epoch.get() == token) table = null
        }
    }

    /** 读 assets 这一处是唯一要 Context 的地方，建表逻辑不依赖它。 */
    private fun readAssets(context: Context): ExpressionTable {
        val emoji = readLines(context, EMOJI_ASSET)
        val kaomoji = readLines(context, KAOMOJI_ASSET)
        // 标签全拼表跟两份标签表同一个线程、同一个时机读：建表时就只要它，不能分两次加载。
        // 它读不到（旧包、打包漏了）就当没有：全拼退回逐字，不能让整个索引跟着一起没。
        val labelPinyin = runCatching {
            ExpressionIndex.parseLabelPinyin(readLines(context, LABEL_PINYIN_ASSET).asSequence())
        }.getOrElse { error ->
            FileLogger.w(TAG, "标签全拼表读不到，全拼退回逐字：${error.message}")
            emptyMap()
        }
        return ExpressionIndex.build(
            emoji.asSequence(), kaomoji.asSequence(), initialOf, fullPinyinOf, labelPinyin,
        )
    }

    private fun readLines(context: Context, asset: String): List<String> =
        context.assets.open(asset).bufferedReader(Charsets.UTF_8).useLines { it.toList() }

    companion object {
        /**
         * 键盘进程里就这一个：面板关掉以后表还要留着，等延迟到点才释放。
         * 跟着界面的重组一起重建，就谈不上「先留着、过一会再丢」了。
         */
        val shared: ExpressionSearch by lazy {
            ExpressionSearch(AndroidPinyinInitials::initialOf, AndroidPinyinFull::fullOf)
        }

        private const val TAG = "ExpressionSearch"
        private const val EMOJI_ASSET = "expression/emoji_labels.tsv"
        private const val KAOMOJI_ASSET = "expression/kaomoji_labels.tsv"

        /** 标签 → 全拼，由 tools/expression_labels/build_label_pinyin.py 生成。 */
        private const val LABEL_PINYIN_ASSET = "expression/label_pinyin.tsv"
    }
}

/** 默认的延迟释放：一条守候线程，到点执行，进程退出时不挡路。 */
private fun scheduleOnDaemonThread(delayMs: Long, action: () -> Unit) {
    thread(name = "expression-release", isDaemon = true) {
        try {
            Thread.sleep(delayMs)
            action()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
