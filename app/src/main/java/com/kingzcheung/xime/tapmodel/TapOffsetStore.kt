package com.kingzcheung.xime.tapmodel

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 落点统计的落盘。文件是 [FILE_NAME]，和联想、滑行的学习数据一样平铺在应用私有目录根部，
 * 不分功能建子目录；备份时按「个人数据」一档走。
 *
 * 一个文件里放几套键盘的数据，每套一节：
 * ```
 * # personal_tap_offsets v2
 * fingerprint	tap1|zh/pinyin/qwerty|2.31|42
 * version	2
 * key	a	125.5	-3.25	1.125
 * …26 个字母各一行…
 * global	1840.75	-40.5	13.875
 * fingerprint	tap1|zh/pinyin/qwerty|1.10|42
 * version	2
 * key	a	40.0	-1.0	0.5
 * …26 行…
 * global	600.0	-9.0	3.0
 * ```
 * 每节以 `fingerprint` 行开头、以该节自己的 `global` 行结束；节与节之间的顺序没有意义。
 * 键层每行是「哪颗键、样本数、横向和、纵向和」，全区一行同样三个量。数值用双精度的最短表示写，
 * 读回来一位不差。
 *
 * 分节是为了几套键盘各记各的：竖屏、横屏、悬浮各是一套指纹，换过去再换回来时自己的数据还在。
 *
 * 校验分两层：头部那行注释认不出来（格式大改、或这文件根本不是我们写的）就整份不用；
 * 某一节内部不合格（版本不认识、缺行、重复行、多个字段、数字不是有限值、没以 global 收尾）
 * 只丢那一节，别的节照常加载——一套键盘的坏数据不该把其他几套一起毁掉。
 *
 * 写先落同目录的 `.tmp`，再用 [Files.move] 原子换过去：目标要么还是旧的、要么已经是完整的新文件。
 * 存与读都在后台线程做，方法自己同步，调用方不加锁。
 */
object TapOffsetStore {
    const val FILE_NAME = "personal_tap_offsets.tsv"

    /** 文件格式版本。字段的含义变了就加一；节内的这一行不认识只丢那一节。 */
    const val VERSION = 2

    /** 一个文件里最多留几套键盘。再多就是别的形态来抢位置了，按样本数留着有用的。 */
    private const val MAX_SECTIONS = 8

    private const val HEADER = "# personal_tap_offsets v$VERSION"
    private const val VERSION_TAG = "version"
    private const val FINGERPRINT_TAG = "fingerprint"
    private const val KEY_TAG = "key"
    private const val GLOBAL_TAG = "global"
    private const val FINGERPRINT_LINE_PREFIX = "$FINGERPRINT_TAG\t"

    /**
     * 把 [model] 当前的统计写进它自己那一节：指纹相同的那节整节换掉，没有就追加在最后。
     * 别的节从文件里原样抄回来，不重算也不重排。没有数据、也还没有指纹时不写，免得留下一份空文件。
     *
     * 文件在、头部却不是我们的版本（多半是以后的新格式）时不覆盖，返回 false：读不懂的东西不能毁掉。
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
        val section = StoredSection(fingerprint, current, renderSection(fingerprint, current.stats))
        val index = sections.indexOfFirst { it.fingerprint == fingerprint }
        if (index >= 0) sections[index] = section else sections.add(section)
        trimSections(sections, fingerprint)
        return writeAtomic(file, format(sections))
    }

    /**
     * 只装 [fingerprint] 那一节：[fingerprint] 为 null、文件里没有这一节、或这一节坏了，都当作没有数据，
     * 文件一动也不动。
     */
    @Synchronized
    fun load(dir: File, fingerprint: String?, model: TapOffsetModel) {
        val stored = read(File(dir, FILE_NAME))
        val section = if (fingerprint == null) null else stored?.sections?.firstOrNull { it.fingerprint == fingerprint }
        model.load(section?.data ?: TapOffsetData.empty(fingerprint))
    }

    /**
     * 删掉文件（连同上次没写完的临时文件），把模型清成刚装的状态：统计归零、没结算的样本丢掉、
     * 快照换成全零、指纹置空。给模型不留尾巴，免得下一次写盘把旧数据又写回去。
     */
    @Synchronized
    fun reset(dir: File, model: TapOffsetModel) {
        File(dir, FILE_NAME).delete()
        File(dir, "$FILE_NAME.tmp").delete()
        model.load(TapOffsetData.empty(null))
    }

    /** 读到的文件。[recognized] 为假表示头部不是我们的版本；[sections] 里只有通过校验的那些节。 */
    private class Stored(val recognized: Boolean, val sections: List<StoredSection>)

    /** 一节：指纹、统计、以及这一节在文件里的原文（没被改写的节原样写回）。 */
    private class StoredSection(val fingerprint: String, val data: TapOffsetData, val lines: List<String>)

    private fun read(file: File): Stored? {
        if (!file.isFile) return null
        val lines = runCatching { file.readLines() }.getOrNull() ?: return Stored(false, emptyList())
        // 空文件不是「别人的格式」：当成还没有数据，下次写盘直接覆盖。
        if (lines.all { it.isBlank() }) return Stored(true, emptyList())
        if (lines.first().trim() != HEADER) return Stored(false, emptyList())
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

    /** 一整节逐行检查；任何一处不合格都给 null，不留下半节数据。 */
    private fun parseSection(block: List<String>): StoredSection? {
        if (block.isEmpty()) return null
        val head = block.first().split('\t')
        if (head.size != 2 || head[0] != FINGERPRINT_TAG || head[1].isEmpty()) return null
        val fingerprint = head[1]
        var version: Int? = null
        var global = false
        val stats = DoubleArray(TapOffsetData.SIZE)
        val keys = BooleanArray(TapOffsetData.LETTERS)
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
                    val letter = parts[1]
                    if (letter.length != 1) return null
                    val k = letter[0] - 'a'
                    if (k !in 0 until TapOffsetData.LETTERS || keys[k]) return null
                    stats[TapOffsetData.KEY_SAMPLES + k] = sampleCountOrNull(parts[2]) ?: return null
                    stats[TapOffsetData.KEY_SUMS_X + k] = sumOrNull(parts[3]) ?: return null
                    stats[TapOffsetData.KEY_SUMS_Y + k] = sumOrNull(parts[4]) ?: return null
                    keys[k] = true
                }

                GLOBAL_TAG -> {
                    if (parts.size != 4) return null
                    stats[TapOffsetData.GLOBAL_SAMPLES] = sampleCountOrNull(parts[1]) ?: return null
                    stats[TapOffsetData.GLOBAL_SUMS_X] = sumOrNull(parts[2]) ?: return null
                    stats[TapOffsetData.GLOBAL_SUMS_Y] = sumOrNull(parts[3]) ?: return null
                    global = true
                }

                else -> return null
            }
        }
        if (version != VERSION || !global || keys.any { !it }) return null
        return StoredSection(fingerprint, TapOffsetData.of(fingerprint, stats), ArrayList(block))
    }

    /**
     * 节多了就丢样本最少的那一套（同分丢文件里靠前、也就是更早写进去的那套）。
     *
     * 最少的那套要是这次正在写的那套，说明调用顺序不对（应当先读再写，那样它就成了样本最多的一份）：
     * 这时候不丢，宁可暂时多留一节，也不能把刚攒下的数据删掉。下一次别的键盘来写时就会淘汰掉它。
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

    private fun renderSection(fingerprint: String, stats: DoubleArray): List<String> {
        val lines = ArrayList<String>(TapOffsetData.LETTERS + 3)
        lines.add("$FINGERPRINT_LINE_PREFIX$fingerprint")
        lines.add("$VERSION_TAG\t$VERSION")
        for (k in 0 until TapOffsetData.LETTERS) {
            lines.add(
                "$KEY_TAG\t${'a' + k}" +
                    "\t${stats[TapOffsetData.KEY_SAMPLES + k]}" +
                    "\t${stats[TapOffsetData.KEY_SUMS_X + k]}" +
                    "\t${stats[TapOffsetData.KEY_SUMS_Y + k]}",
            )
        }
        lines.add(
            "$GLOBAL_TAG\t${stats[TapOffsetData.GLOBAL_SAMPLES]}" +
                "\t${stats[TapOffsetData.GLOBAL_SUMS_X]}\t${stats[TapOffsetData.GLOBAL_SUMS_Y]}",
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
