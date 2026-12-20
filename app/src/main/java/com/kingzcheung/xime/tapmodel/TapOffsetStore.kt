package com.kingzcheung.xime.tapmodel

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 落点统计的落盘。文件是 [FILE_NAME]，和联想、滑行的学习数据一样平铺在应用私有目录根部，
 * 不分功能建子目录；备份时按「个人数据」一档走。
 *
 * 一个文件里放几套根布局的数据，每套一节：
 * ```
 * # personal_tap_offsets v6
 * fingerprint	tap3|kb/26
 * version	6
 * key	0	125.5	-3.25	1.125
 * …每个位置各一行，位置号从 0 排到底…
 * negatives	3
 * total	1824
 * global	1840.75	-40.5	13.875
 * fingerprint	tap3|kb/14
 * version	6
 * key	0	40.0	-1.0	0.5
 * …14 行…
 * negatives	0
 * total	603
 * global	600.0	-9.0	3.0
 * ```
 * 每节以 `fingerprint` 行开头、以该节自己的 `global` 行结束；节与节之间的顺序没有意义。
 * 键层每行是「位置号、样本数、横向和、纵向和」，全区一行同样三个量；`negatives` 一行是这个数被改对过多少次
 * （负样本，见 [TapOffsetData.negatives]），`total` 一行是这套键盘一共攒下过多少下落点（见 [TapOffsetData.totalTaps]）。
 * 数值用双精度的最短表示写，读回来一位不差。位置号是这颗键的第一个字母在来源那套标准排布里是第几颗
 * （见 [TapOffsetData]），不是字母：换一种字母排列还是同一颗键、同一行；
 * 一节里有几个位置行，这一节的槽位数就是几。
 *
 * 第六版比第五版多那行 `total`：累计落点数以前只能算出来了才看得出，现在跟着这一节走。它写在 `negatives`
 * 后面、`global` 之前——解析要求 `global` 是这一节的最后一行（那行是节的边界，不是随便一条数据）。
 * 第五版没有这一行：那种节读进来时累计按 0 补，统计与 `negatives` 照常装。第四版更旧，`negatives` 与 `total`
 * 两行都没有，两样都按 0 补。这两种旧节在解析时就按当前格式重写一份，写盘时连同头部一起升成第六版，
 * 不会落成「第六版文件里缺一行的节」；已经是第六版的那一节原样抄回，不重写。
 * 版本号不是六、五、四中之一的节一律丢掉；更旧的版本不走迁移。
 *
 * 分节是为了几套根各记各的：二十六键、十四键、十七键各一套（根标识只看键盘形态，见 tapFieldFingerprint），
 * 换过去再换回来时自己的数据还在。指纹里没有语言、方案与尺寸（见 [tapLayoutFingerprint]），所以同一个形态
 * 换语言、换方案、调键盘高度、转屏、悬浮都是同一节。
 *
 * 校验分两层：头部那行注释认不出来（更旧的版本、或这文件根本不是我们写的）就整份不用，并改名成
 * `personal_tap_offsets.tsv.bad` 留档——留在原地用户看不见，也永远修不好，还会把新数据挡在门外；
 * 某一节内部不合格（版本不认识、缺行、重复行、多个字段、数字不是有限值、没以 global 收尾）
 * 只丢那一节，别的节照常加载——一套根的坏数据不该把其他几套一起毁掉。
 *
 * 写先落同目录的 `.tmp`，再用 [Files.move] 原子换过去：目标要么还是旧的、要么已经是完整的新文件。
 * 存与读都在后台线程做，方法自己同步，调用方不加锁。
 */
object TapOffsetStore {
    const val FILE_NAME = "personal_tap_offsets.tsv"

    /** 文件格式版本。字段的含义变了就加一；节内的这一行不认识只丢那一节。 */
    const val VERSION = 6

    /** 上一版：节里有 `negatives` 行，还没有 `total` 行。读进来累计按 0 补，写盘时升到 [VERSION]。 */
    private const val VERSION_WITHOUT_TOTAL = 5

    /** 再上一版：`negatives` 与 `total` 两行都没有。读进来两样都按 0 补，写盘时升到 [VERSION]。 */
    private const val VERSION_WITHOUT_NEGATIVES = 4

    /** 一个文件里最多留几套根。再多就是别的语言、方案来抢位置了，按样本数留着有用的。 */
    private const val MAX_SECTIONS = 8

    /** 认不出的整份文件改名留档时加这个后缀，见 [quarantine]。 */
    private const val BAD_SUFFIX = ".bad"

    private const val HEADER = "# personal_tap_offsets v$VERSION"

    /**
     * 认得的头部：当前版本，以及上两版的（第五版缺 `total` 行、第四版缺 `negatives` 与 `total` 两行，
     * 读进来补 0 就能用）。别的都不认：[read] 整份改名留档，不迁移。
     */
    private val ACCEPTED_HEADERS = setOf(
        HEADER,
        "# personal_tap_offsets v$VERSION_WITHOUT_TOTAL",
        "# personal_tap_offsets v$VERSION_WITHOUT_NEGATIVES",
    )

    /**
     * 认得的节内版本：[VERSION] 的 `negatives` 与 `total` 两行都必须有；
     * 第五版缺 `total`、第四版两行都缺，缺的那行按 0 补。
     */
    private val ACCEPTED_VERSIONS = setOf(VERSION, VERSION_WITHOUT_TOTAL, VERSION_WITHOUT_NEGATIVES)

    private const val VERSION_TAG = "version"
    private const val FINGERPRINT_TAG = "fingerprint"
    private const val KEY_TAG = "key"
    private const val NEGATIVES_TAG = "negatives"
    private const val TOTAL_TAG = "total"
    private const val GLOBAL_TAG = "global"
    private const val FINGERPRINT_LINE_PREFIX = "$FINGERPRINT_TAG\t"

    /**
     * 把 [model] 当前的统计写进它自己那一节：指纹相同的那节整节换掉，没有就追加在最后。
     * 别的节从文件里原样抄回来，不重算也不重排（第五、第四版读进来的那一节早已按第六版重写，
     * 见 [parseSection]），但写出的头部一律是当前版本。没有数据、也还没有指纹时不写，免得留下一份空文件。
     *
     * 头部认不出来的旧文件会先被 [read] 改名留档，留档之后按没有数据处理，写成一份新的；
     * 留档失败（那个名字动不了）就不覆盖，返回 false：读不懂的东西不能毁掉。
     */
    @Synchronized
    fun save(dir: File, model: TapOffsetModel): Boolean {
        val current = model.export()
        val fingerprint = current.fingerprint ?: return false
        if (current.stats.all { it == 0.0 }) return false
        val file = File(dir, FILE_NAME)
        val stored = read(file)
        if (stored != null && !stored.recognized) return false
        val sections = ArrayList(stored?.sections.orEmpty())
        val section = StoredSection(fingerprint, current, renderSection(fingerprint, current))
        val index = sections.indexOfFirst { it.fingerprint == fingerprint }
        if (index >= 0) sections[index] = section else sections.add(section)
        trimSections(sections, fingerprint)
        return writeAtomic(file, format(sections))
    }

    /**
     * 只装 [fingerprint] 那一节：[fingerprint] 为 null、文件里没有这一节、这一节的槽位数与这套键盘对不上、
     * 或这一节坏了，都当作没有数据，文件一动也不动。头部认不出的整份文件是例外：[read] 会先把它改名留档。
     *
     * 槽位数由调用方告诉（这套键盘有几个位置，见 tapFieldSlots）：文件里的那一节写着别的位置数，
     * 说明它属于另一套键位，读进来只会张冠李戴。
     */
    @Synchronized
    fun load(dir: File, fingerprint: String?, slots: Int, model: TapOffsetModel) {
        val stored = read(File(dir, FILE_NAME))
        val section = if (fingerprint == null) null else stored?.sections
            ?.firstOrNull { it.fingerprint == fingerprint && it.data.slots == slots }
        model.load(section?.data ?: TapOffsetData.empty(slots, fingerprint))
    }

    /**
     * 面板看历史数据：只按 [fingerprint] 找那一节，槽位数以那一节写的为准，不拿当前键盘去卡它。
     *
     * 和 [load] 分两个入口，因为要求相反：键盘上要的是「这一节真的是我这张键盘的」，对不上就不能读（否则
     * 张冠李戴）；面板要的是「把上次那份拿出来看看」，它可能是在另一张键盘上、甚至另一类布局（二十六键、
     * 十四键、十七键）上攒的，槽位数不一样也得看得见——抽屉里有多少东西，就以抽屉里写的为准。
     *
     * 找不到时给这套键盘的空数据（[TapOffsetData.empty]）：指纹留着，免得下一次落盘把那一节写成别人名下的。
     */
    @Synchronized
    fun loadForDisplay(dir: File, fingerprint: String?, model: TapOffsetModel) {
        val stored = read(File(dir, FILE_NAME))
        val section = if (fingerprint == null) null else stored?.sections?.firstOrNull { it.fingerprint == fingerprint }
        model.load(section?.data ?: TapOffsetData.empty(model.slots, fingerprint))
    }

    /**
     * 删掉文件（连同上次没写完的临时文件、认不出时留下的 `.bad` 备份），把模型清成刚装的状态：
     * 统计归零、没结算的样本丢掉、快照换成全零、指纹置空。给模型不留尾巴，免得下一次写盘把旧数据又写回去。
     */
    @Synchronized
    fun reset(dir: File, model: TapOffsetModel) {
        File(dir, FILE_NAME).delete()
        File(dir, "$FILE_NAME.tmp").delete()
        File(dir, "$FILE_NAME$BAD_SUFFIX").delete()
        model.load(TapOffsetData.empty(model.slots, null))
    }

    /** 读到的文件。[recognized] 为假表示没读成（文件读不了、或认不出的文件留档失败）；[sections] 里只有通过校验的那些节。 */
    private class Stored(val recognized: Boolean, val sections: List<StoredSection>)

    /** 一节：指纹、统计、以及这一节在文件里的原文（没被改写的节原样写回）。 */
    private class StoredSection(val fingerprint: String, val data: TapOffsetData, val lines: List<String>)

    private fun read(file: File): Stored? {
        if (!file.isFile) return null
        val lines = runCatching { file.readLines() }.getOrNull() ?: return Stored(false, emptyList())
        // 空文件不是「别人的格式」：当成还没有数据，下次写盘直接覆盖。
        if (lines.all { it.isBlank() }) return Stored(true, emptyList())
        if (lines.first().trim() !in ACCEPTED_HEADERS) return quarantine(file)
        val sections = ArrayList<StoredSection>()
        var block = ArrayList<String>()
        for (line in lines.drop(1)) {
            if (line.isBlank() || line.startsWith('#')) continue
            if (line.startsWith(FINGERPRINT_LINE_PREFIX)) {
                // 上一节到此为止：它必须有 global 收尾，否则 parseSection 会给 null，只丢这一节。
                parseSection(block)?.let(sections::add)
                block = ArrayList()
            }
            block.add(line)
        }
        parseSection(block)?.let(sections::add)
        return Stored(true, sections)
    }

    /**
     * 头部对不上时先把文件改名留档，再当作没有数据：返回 null，调用方据此写一份新的。
     * 改名失败就保持现状、返回「没读成」，这次既不读它也不覆盖它——读不懂的东西不能毁掉，
     * 但那个名字还被人占着，把判断权交给调用方的返回值比冒险覆盖要安全。
     */
    private fun quarantine(file: File): Stored? = if (backup(file)) null else Stored(false, emptyList())

    /**
     * 改名成 `.bad` 备份。同名旧备份直接换掉：里面同样是一份读不出来的东西，留最新那份就够；
     * 换不掉的话第二次遇到认不出的文件就没法留档，那份文件会一直挡在写盘前面。
     */
    private fun backup(file: File): Boolean = runCatching {
        Files.move(
            file.toPath(),
            file.resolveSibling(file.name + BAD_SUFFIX).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
    }.isSuccess

    /** 一整节逐行检查；任何一处不合格都给 null，不留下半节数据。 */
    private fun parseSection(block: List<String>): StoredSection? {
        if (block.isEmpty()) return null
        val head = block.first().split('\t')
        if (head.size != 2 || head[0] != FINGERPRINT_TAG || head[1].isEmpty()) return null
        val fingerprint = head[1]
        var version: Int? = null
        var negatives: Long? = null
        var totalTaps: Long? = null
        var global = false
        // 位置行先按顺序收着：一行三份，收到第几行，这一行的位置号就该是几。
        val rows = ArrayList<DoubleArray>()
        var globalRow: DoubleArray? = null
        for (i in 1 until block.size) {
            if (global) return null // global 必须是这一节的最后一行
            val parts = block[i].split('\t')
            when (parts[0]) {
                VERSION_TAG -> {
                    if (parts.size != 2 || version != null) return null
                    version = parts[1].toIntOrNull() ?: return null
                }

                KEY_TAG -> {
                    if (parts.size != 5) return null
                    val position = parts[1].toIntOrNull() ?: return null
                    // 位置号必须从 0 起一行接一行：缺一行、重复、乱序、超出范围都是坏数据。
                    if (position != rows.size) return null
                    val samples = sampleCountOrNull(parts[2]) ?: return null
                    val sumsX = sumOrNull(parts[3]) ?: return null
                    val sumsY = sumOrNull(parts[4]) ?: return null
                    rows.add(doubleArrayOf(samples, sumsX, sumsY))
                }

                NEGATIVES_TAG -> {
                    // 只允许一行，且必须是非负整数：重复或多一个字段都是坏数据，与别的行一样严。
                    if (parts.size != 2 || negatives != null) return null
                    negatives = parts[1].toLongOrNull()?.takeIf { it >= 0L } ?: return null
                }

                TOTAL_TAG -> {
                    // 同上：只有一行、只有两个字段、必须是非负整数。
                    if (parts.size != 2 || totalTaps != null) return null
                    totalTaps = parts[1].toLongOrNull()?.takeIf { it >= 0L } ?: return null
                }

                GLOBAL_TAG -> {
                    if (parts.size != 4) return null
                    val samples = sampleCountOrNull(parts[1]) ?: return null
                    val sumsX = sumOrNull(parts[2]) ?: return null
                    val sumsY = sumOrNull(parts[3]) ?: return null
                    globalRow = doubleArrayOf(samples, sumsX, sumsY)
                    global = true
                }

                else -> return null
            }
        }
        val known = version ?: return null
        if (known !in ACCEPTED_VERSIONS || globalRow == null || rows.isEmpty()) return null
        // 第六版两行都必须有；第五版缺 total、第四版两行都缺，缺的按 0 补（那时候那些数本来也没存）。
        if (known == VERSION && (negatives == null || totalTaps == null)) return null
        val slots = rows.size
        val stats = DoubleArray(TapOffsetData.sizeOf(slots))
        stats[TapOffsetData.GLOBAL_SAMPLES] = globalRow[0]
        stats[TapOffsetData.GLOBAL_SUMS_X] = globalRow[1]
        stats[TapOffsetData.GLOBAL_SUMS_Y] = globalRow[2]
        for (position in 0 until slots) {
            stats[TapOffsetData.samplesIndex(position)] = rows[position][0]
            stats[TapOffsetData.sumsXIndex(position)] = rows[position][1]
            stats[TapOffsetData.sumsYIndex(position)] = rows[position][2]
        }
        val data = TapOffsetData.of(slots, fingerprint, stats, negatives ?: 0L, totalTaps ?: 0L)
        // 第五、第四版那一节原样写回去就成了「第六版文件里缺一行的节」，读时会整节丢掉：
        // 读进来时按当前格式重写一份，下次落盘就跟别的节一样了。第六版那节仍然原样抄回。
        val lines = if (known == VERSION) ArrayList(block) else renderSection(fingerprint, data)
        return StoredSection(fingerprint, data, lines)
    }

    /**
     * 节多了就丢样本最少的那一套（同分丢文件里靠前、也就是更早写进去的那套）。
     *
     * 最少的那套要是这次正在写的那套，说明调用顺序不对（应当先读再写，那样它就成了样本最多的一份）：
     * 这时候不丢，宁可暂时多留一节，也不能把刚攒下的数据删掉。下一次别的根来写时就会淘汰掉它。
     */
    private fun trimSections(sections: MutableList<StoredSection>, current: String) {
        while (sections.size > MAX_SECTIONS) {
            var victim = -1
            var fewest = Double.MAX_VALUE
            for (i in sections.indices) {
                val samples = sections[i].data.stats[TapOffsetData.GLOBAL_SAMPLES]
                if (samples < fewest) {
                    fewest = samples
                    victim = i
                }
            }
            if (victim < 0 || sections[victim].fingerprint == current) return
            sections.removeAt(victim)
        }
    }

    private fun format(sections: List<StoredSection>): String = buildString {
        append(HEADER).append('\n')
        for (section in sections) for (line in section.lines) append(line).append('\n')
    }

    private fun renderSection(fingerprint: String, stats: TapOffsetData): List<String> {
        val lines = ArrayList<String>(stats.slots + 5)
        lines.add("$FINGERPRINT_LINE_PREFIX$fingerprint")
        lines.add("$VERSION_TAG\t$VERSION")
        for (position in 0 until stats.slots) {
            lines.add(
                "$KEY_TAG\t$position" +
                    "\t${stats.stats[TapOffsetData.samplesIndex(position)]}" +
                    "\t${stats.stats[TapOffsetData.sumsXIndex(position)]}" +
                    "\t${stats.stats[TapOffsetData.sumsYIndex(position)]}",
            )
        }
        // 两行计数都写在 global 之前：global 必须是这一节的最后一行，那个约束别动。
        lines.add("$NEGATIVES_TAG\t${stats.negatives}")
        lines.add("$TOTAL_TAG\t${stats.totalTaps}")
        lines.add(
            "$GLOBAL_TAG\t${stats.stats[TapOffsetData.GLOBAL_SAMPLES]}" +
                "\t${stats.stats[TapOffsetData.GLOBAL_SUMS_X]}\t${stats.stats[TapOffsetData.GLOBAL_SUMS_Y]}",
        )
        return lines
    }

    /** 样本数：衰减只会让它是非负的有限数，别的都是文件出了问题。 */
    private fun sampleCountOrNull(text: String): Double? = text.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }

    /** 横向和、纵向和：偏移可正可负，不是有限数就当文件坏了。 */
    private fun sumOrNull(text: String): Double? = text.toDoubleOrNull()?.takeIf { it.isFinite() }

    /**
     * 写临时文件，再用 [Files.move] 连目标一起换掉。同分区上 REPLACE_EXISTING 是一次改名：
     * 目标要么还是旧的、要么已经是新的，中间没有「两个都不在」的窗口（先删再改名就有。
     * 删完改名失败，新旧两头都空）。
     *
     * 失败时旧文件原样留着，临时文件删掉，返回 false——存盘出岔子不该把调用方打断。
     */
    private fun writeAtomic(file: File, text: String): Boolean {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        return runCatching {
            file.parentFile?.mkdirs()
            tmp.writeText(text)
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.onFailure { tmp.delete() }.isSuccess
    }
}
