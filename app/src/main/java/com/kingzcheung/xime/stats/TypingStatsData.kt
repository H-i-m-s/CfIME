package com.kingzcheung.xime.stats

import com.kingzcheung.xime.rime.CorrectionMark
import com.kingzcheung.xime.rime.CorrectionMarks
import java.time.LocalDate
import java.time.YearMonth

/**
 * 打字统计的数据：只有计数，没有打过的任何文字。纯 Kotlin，不碰 Android，电脑上能直接测。
 *
 * 每天一组计数（[Day] 的下标），另有一份累计（不随按天明细裁剪而丢失），
 * 以及时段、输入方式、纠错类型和「想按 x 按成 y」的字母对计数。
 * 语音另有按天的字数和时长、按小时的语音字数、按来源的累计；老的统计文件没有这些列，按 0 读。
 * 月报第二层画像另存按月分桶（[months]）：小时字数、来源字数、纠错类型次数与字母键对。
 */
class TypingStatsData {
    /** 一组计数的下标。新增只能往后加，旧文件少的列按 0 读。 */
    object Day {
        /** 打出来的字（不含空白、不含粘贴）。 */
        const val CHARS = 0
        /** 粘贴上屏的字，另算，不进打字量。 */
        const val PASTED = 1
        /** 屏幕键盘按键次数（含删除键）。 */
        const val KEYS = 2
        /** 删除键按下次数。 */
        const val DELETES = 3
        /** 点选候选次数。 */
        const val PICKS = 4
        /** 其中选第一个候选的次数。 */
        const val FIRST_PICKS = 5
        /** 选联想词上屏的字。 */
        const val ASSOC_CHARS = 6
        /** 选了输入法纠正过拼写的候选的次数。 */
        const val CORRECTIONS = 7
        /** 旧算法（1.16 以前）的打字时间：只看两次上屏的间隔，速度偏高（11-27），不再记、不再拿来算速度，只进「输入时长」。 */
        const val ACTIVE_MS = 8
        /** 旧算法的字数，同 [ACTIVE_MS]，不再记。 */
        const val ACTIVE_CHARS = 9
        /** 用屏幕键盘打出的字（不含语音、手写、实体键盘），算码长用。 */
        const val KEY_CHARS = 10
        /** 当天语音上屏的字（已含在 CHARS 里，单独记一份好分视图）。 */
        const val VOICE_CHARS = 11
        /** 当天语音的说话时长（毫秒），和 VOICE_CHARS 一起算语速。 */
        const val VOICE_MS = 12
        /** 打字时间（1.16 起，见 [TypingSpeedClock]）：按键、点候选、上屏之间不超过 5 秒的时间。 */
        const val TYPE_MS = 13
        /** 这段时间里打出来、算进速度的字（不含语音、粘贴、联想、表情、短语）。 */
        const val TYPE_CHARS = 14
        /** 整段上屏（1.16 起，见 [TypingSpeedClock.isBulk]）：按键少、一下出一大段的，不进字数，单独记。 */
        const val BULK = 15
        const val SIZE = 16
    }

    /** 输入方式，顺序就是存储顺序，只能往后加。 */
    enum class Source(val label: String) {
        T9("九键"), PINYIN("全拼"), DOUBLE_PINYIN("双拼"), ENGLISH("英文"),
        VOICE("语音"), HANDWRITING("手写"), OTHER("其他");
    }

    /**
     * 每种「语言 · 方案 · 布局」各自的累计计数下标（不分天）。新增只能往后加，旧文件少的列按 0 读。
     * 用来比较不同布局的速度和使用量，见 [ComboStats]。
     */
    object Combo {
        const val CHARS = 0
        const val ACTIVE_MS = 1
        const val ACTIVE_CHARS = 2
        /** 屏幕键盘按键（含删除键），记在这些键之后上屏的那种输入方式上。 */
        const val KEYS = 3
        const val DELETES = 4
        const val KEY_CHARS = 5
        const val PICKS = 6
        const val FIRST_PICKS = 7
        /** 用过的天数，和最后用的那天（日序号），一起算天数。 */
        const val DAYS = 8
        const val LAST_DAY = 9
        /** 同 [Day.TYPE_MS]、[Day.TYPE_CHARS]；旧的 [ACTIVE_MS]、[ACTIVE_CHARS] 不再记、不再算速度。 */
        const val TYPE_MS = 10
        const val TYPE_CHARS = 11
        const val SIZE = 12
    }

    /** 一种「语言 · 方案 · 布局」的累计；[label] 是最近一次记录时的名字，只来自内置名称，不含用户输入。 */
    class ComboStats(val id: String, var label: String, val counts: LongArray = LongArray(Combo.SIZE)) {
        val chars: Long get() = counts[Combo.CHARS]
        val days: Long get() = counts[Combo.DAYS]
        fun speed(): Long? = speedOf(counts[Combo.TYPE_CHARS], counts[Combo.TYPE_MS])
        fun keysPerChar(): Double? {
            val c = counts[Combo.KEY_CHARS]
            if (c < 50) return null
            return (counts[Combo.KEYS] - counts[Combo.DELETES]).coerceAtLeast(0) / c.toDouble()
        }
        fun firstPickRate(): Double? = ratio(counts[Combo.FIRST_PICKS], counts[Combo.PICKS], 20)
        fun deleteRate(): Double? = ratio(counts[Combo.DELETES], counts[Combo.KEYS], 100)
        fun copy() = ComboStats(id, label, counts.copyOf())
    }

    /** 一种语音来源的累计；[label] 是最近一次记录时的显示名，plugin 来源的名字来自插件，只用于显示和存盘。 */
    class VoiceRouteStats(
        val id: String,
        var label: String,
        var chars: Long = 0,
        var ms: Long = 0,
        var days: Long = 0,
        var lastDay: Int = Int.MIN_VALUE,
    ) {
        fun copy() = VoiceRouteStats(id, label, chars, ms, days, lastDay)
    }

    /** 纠错类型，和 CorrectionMark 对应。 */
    enum class Fix(val label: String) { REPLACE("错键"), MISSING("漏键"), EXTRA("多键"), SWAP("颠倒") }

    /** 单月扩展分桶（按 YYYYMM 存）：用于月报里的作息画像、输入方式占比与易错键榜单，纯计数不含文字。 */
    class MonthBucket(
        val hours: LongArray = LongArray(24),
        val sources: LongArray = LongArray(Source.entries.size),
        val fixes: LongArray = LongArray(Fix.entries.size),
        val wrongPairs: LongArray = LongArray(26 * 26),
    ) {
        fun hasAnyData(): Boolean = hours.any { it > 0L } || sources.any { it > 0L } || fixes.any { it > 0L }

        fun copy(): MonthBucket = MonthBucket(
            hours = hours.copyOf(),
            sources = sources.copyOf(),
            fixes = fixes.copyOf(),
            wrongPairs = wrongPairs.copyOf(),
        )

        fun topWrongPairs(limit: Int): List<Triple<Char, Char, Long>> = wrongPairs.indices
            .filter { wrongPairs[it] > 0 }
            .sortedByDescending { wrongPairs[it] }
            .take(limit)
            .map { Triple('a' + it / 26, 'a' + it % 26, wrongPairs[it]) }
    }

    val days = HashMap<Int, LongArray>()
    /** 按 YYYYMM 索引的月度扩展分桶，只保留最近 [KEEP_MONTHS] 个月。 */
    val months = HashMap<Int, MonthBucket>()
    val total = LongArray(Day.SIZE)
    val hours = LongArray(24)
    val sources = LongArray(Source.entries.size)
    val fixes = LongArray(Fix.entries.size)
    /** [typed * 26 + intended]：想按 intended，按成了 typed。 */
    val wrongPairs = LongArray(26 * 26)
    /** 最快纪录，字/分钟（1.16 起的算法，存在 best2 一行）。 */
    var bestSpeed = 0L
    /** 1.16 以前算的最快纪录（偏高），只为原样存回文件，不显示。 */
    var legacyBestSpeed = 0L
    /** 最多的一天：字数和那天的日序号。 */
    var bestDayChars = 0L
    var bestDay = 0
    /** 键是 [TypingStatsCombo.id]（和 [ComboStats.id] 相同），按第一次出现的顺序。 */
    val combos = LinkedHashMap<String, ComboStats>()
    /** 24 个时段里语音上屏的字，和 [hours] 里那一段是同一批字。 */
    val voiceHours = LongArray(24)
    /** 键是 [VoiceStatsRoute.id]，按第一次出现的顺序。 */
    val voiceRoutes = LinkedHashMap<String, VoiceRouteStats>()

    /**
     * 这份统计的来历：第一次写盘时随机生成，之后不变；卸载重装后是新的一份。
     * 从备份恢复时用它分清「备份就是这份统计早先的样子」（取大，不重复加）和「备份是另一份」（加进来），见 [mergeBackup]。
     */
    var lineage = ""
    /** 已经加进来过的别的统计的 [lineage]：同一份备份恢复两次不会加两遍。 */
    val mergedLineages = LinkedHashSet<String>()

    private var cachedYmDay = Int.MIN_VALUE
    private var cachedYmCode = 0

    fun day(index: Int): LongArray = days.getOrPut(index) { LongArray(Day.SIZE) }

    fun monthBucket(yearMonthCode: Int): MonthBucket = months.getOrPut(yearMonthCode) { MonthBucket() }

    private fun yearMonthOfDay(dayIndex: Int): Int {
        if (dayIndex == cachedYmDay) return cachedYmCode
        val d = LocalDate.ofEpochDay(dayIndex.toLong())
        val code = d.year * 100 + d.monthValue
        cachedYmDay = dayIndex
        cachedYmCode = code
        return code
    }

    fun recordMonthCommit(dayIndex: Int, hour: Int, source: Source, chars: Long) {
        if (chars <= 0L) return
        val bucket = monthBucket(yearMonthOfDay(dayIndex))
        if (hour in bucket.hours.indices) bucket.hours[hour] += chars
        bucket.sources[source.ordinal] += chars
    }

    fun add(dayIndex: Int, field: Int, amount: Long) {
        if (amount == 0L) return
        val d = day(dayIndex)
        d[field] += amount
        total[field] += amount
        if (field == Day.CHARS && d[field] > bestDayChars) { bestDayChars = d[field]; bestDay = dayIndex }
    }

    /**
     * 点选了第 [index] 个候选。[correction] 是候选的纠错标记（见 CorrectionMarks，没纠错为空）：
     * 记纠错类型和「想按哪个键按成了哪个键」，不记候选本身。
     */
    fun recordPick(dayIndex: Int, index: Int, correction: String) {
        add(dayIndex, Day.PICKS, 1)
        if (index == 0) add(dayIndex, Day.FIRST_PICKS, 1)
        if (correction.isEmpty()) return
        val marks = runCatching { CorrectionMarks.parse(correction) }.getOrDefault(emptyList())
        if (marks.none { it !is CorrectionMark.Keep && it !is CorrectionMark.Gap }) return
        add(dayIndex, Day.CORRECTIONS, 1)
        val mb = monthBucket(yearMonthOfDay(dayIndex))
        for (mark in marks) when (mark) {
            is CorrectionMark.Replace -> {
                fixes[Fix.REPLACE.ordinal]++
                mb.fixes[Fix.REPLACE.ordinal]++
                val typed = letter(mark.typed); val intended = letter(mark.correct)
                if (typed >= 0 && intended >= 0) {
                    wrongPairs[typed * 26 + intended]++
                    mb.wrongPairs[typed * 26 + intended]++
                }
            }
            is CorrectionMark.Missing -> {
                fixes[Fix.MISSING.ordinal]++
                mb.fixes[Fix.MISSING.ordinal]++
            }
            is CorrectionMark.Extra -> {
                fixes[Fix.EXTRA.ordinal]++
                mb.fixes[Fix.EXTRA.ordinal]++
                // 多打的键也算按错；没有「想按的键」，记成它自己，热力图只看按错的那个键。
                val typed = letter(mark.letter)
                if (typed >= 0) {
                    wrongPairs[typed * 26 + typed]++
                    mb.wrongPairs[typed * 26 + typed]++
                }
            }
            is CorrectionMark.Swap -> {
                fixes[Fix.SWAP.ordinal]++
                mb.fixes[Fix.SWAP.ordinal]++
            }
            else -> Unit
        }
    }

    /** 取（没有就建）一种输入方式的累计；种类到上限后不再新建，返回 null。 */
    fun combo(id: String, label: String): ComboStats? {
        combos[id]?.let { if (it.label != label) it.label = label; return it }
        if (combos.size >= MAX_COMBOS) return null
        return ComboStats(id, label).also { combos[id] = it }
    }

    /** 记一笔「今天用了这种输入方式」：同一天只算一次。 */
    fun markComboDay(stats: ComboStats, dayIndex: Int) {
        if (stats.counts[Combo.DAYS] > 0 && stats.counts[Combo.LAST_DAY] == dayIndex.toLong()) return
        stats.counts[Combo.DAYS]++
        stats.counts[Combo.LAST_DAY] = dayIndex.toLong()
    }

    /** 打过字的输入方式，字多的在前。 */
    fun comboList(): List<ComboStats> = combos.values.filter { it.chars > 0 }.sortedByDescending { it.chars }

    /**
     * 记一笔语音：当天/累计的语音字数与时长、时段、来源。
     * 语音字数同时也进 Day.CHARS（由调用方 onCommit 记），这里只记语音专属的那几列。
     */
    fun addVoice(dayIndex: Int, hour: Int, chars: Long, route: VoiceStatsRoute, ms: Long) {
        if (chars == 0L && ms == 0L) return
        val h = hour.coerceIn(0, 23)
        add(dayIndex, Day.VOICE_CHARS, chars)
        add(dayIndex, Day.VOICE_MS, ms)
        if (chars > 0) voiceHours[h] += chars
        val r = voiceRoute(route.id, route.label) ?: return
        r.chars += chars
        r.ms += ms
        if (chars > 0) markVoiceRouteDay(r, dayIndex)
    }

    /** 取（没有就建）一种语音来源；种类到上限后不再新建，返回 null。 */
    private fun voiceRoute(id: String, label: String): VoiceRouteStats? {
        voiceRoutes[id]?.let { if (it.label != label) it.label = label; return it }
        if (voiceRoutes.size >= MAX_VOICE_ROUTES) return null
        return VoiceRouteStats(id, label).also { voiceRoutes[id] = it }
    }

    /** 记一笔「今天用了这种语音来源」：同一天只算一次。 */
    private fun markVoiceRouteDay(stats: VoiceRouteStats, dayIndex: Int) {
        if (stats.days > 0 && stats.lastDay == dayIndex) return
        stats.days++
        stats.lastDay = dayIndex
    }

    private fun letter(c: Char): Int = (c.lowercaseChar() - 'a').takeIf { it in 0..25 } ?: -1

    fun isEmpty(): Boolean = total.all { it == 0L }

    /** 把 [other] 的计数加进来（读盘得到的旧数据 + 读盘前已经记下的新计数）。 */
    fun plus(other: TypingStatsData): TypingStatsData {
        val out = copy()
        other.days.forEach { (k, v) -> val d = out.day(k); for (i in v.indices) d[i] += v[i] }
        other.months.forEach { (ym, mb) ->
            val target = out.monthBucket(ym)
            for (i in mb.hours.indices) target.hours[i] += mb.hours[i]
            for (i in mb.sources.indices) target.sources[i] += mb.sources[i]
            for (i in mb.fixes.indices) target.fixes[i] += mb.fixes[i]
            for (i in mb.wrongPairs.indices) target.wrongPairs[i] += mb.wrongPairs[i]
        }
        for (i in total.indices) out.total[i] += other.total[i]
        for (i in hours.indices) out.hours[i] += other.hours[i]
        for (i in sources.indices) out.sources[i] += other.sources[i]
        for (i in fixes.indices) out.fixes[i] += other.fixes[i]
        for (i in wrongPairs.indices) out.wrongPairs[i] += other.wrongPairs[i]
        for (i in voiceHours.indices) out.voiceHours[i] += other.voiceHours[i]
        other.combos.forEach { (id, b) ->
            val a = out.combos[id]
            if (a == null) { out.combos[id] = b.copy(); return@forEach }
            val sameDay = a.days > 0 && b.days > 0 && a.counts[Combo.LAST_DAY] == b.counts[Combo.LAST_DAY]
            for (i in 0 until Combo.SIZE) when (i) {
                Combo.DAYS -> a.counts[i] += b.counts[i] - (if (sameDay) 1 else 0)
                Combo.LAST_DAY -> a.counts[i] = maxOf(a.counts[i], b.counts[i])
                else -> a.counts[i] += b.counts[i]
            }
            a.label = b.label
        }
        other.voiceRoutes.forEach { (id, b) ->
            val a = out.voiceRoutes[id]
            if (a == null) { out.voiceRoutes[id] = b.copy(); return@forEach }
            val sameDay = a.days > 0 && b.days > 0 && a.lastDay == b.lastDay
            a.chars += b.chars
            a.ms += b.ms
            a.days += b.days - (if (sameDay) 1 else 0)
            a.lastDay = maxOf(a.lastDay, b.lastDay)
            a.label = b.label
        }
        out.bestSpeed = maxOf(bestSpeed, other.bestSpeed)
        out.legacyBestSpeed = maxOf(legacyBestSpeed, other.legacyBestSpeed)
        out.recomputeBestDay()
        if (other.bestDayChars > out.bestDayChars) { out.bestDayChars = other.bestDayChars; out.bestDay = other.bestDay }
        return out
    }

    fun copy(): TypingStatsData {
        val out = TypingStatsData()
        days.forEach { (k, v) -> out.days[k] = v.copyOf() }
        months.forEach { (ym, mb) -> out.months[ym] = mb.copy() }
        total.copyInto(out.total); hours.copyInto(out.hours); sources.copyInto(out.sources)
        fixes.copyInto(out.fixes); wrongPairs.copyInto(out.wrongPairs); voiceHours.copyInto(out.voiceHours)
        out.bestSpeed = bestSpeed; out.legacyBestSpeed = legacyBestSpeed; out.bestDayChars = bestDayChars; out.bestDay = bestDay
        combos.forEach { (id, c) -> out.combos[id] = c.copy() }
        voiceRoutes.forEach { (id, r) -> out.voiceRoutes[id] = r.copy() }
        out.lineage = lineage
        out.mergedLineages += mergedLineages
        return out
    }

    /** 从备份恢复时怎么合的，见 [mergeBackup]。 */
    enum class BackupMerge { EMPTY, ADDED, SAME, ALREADY }

    /**
     * 把备份里的统计合进这份（用户 12-13 转述：版本回退要卸载重装，统计全没了）。统计只增不减，这样合：
     * - 备份是空的：不动（[BackupMerge.EMPTY]）。
     * - 备份就是这份统计早先的样子（同一个 [lineage]），或备份里已经合过这份：每一项取大，不重复加（[BackupMerge.SAME]）。
     * - 这份已经合过那份备份（[mergedLineages] 里有它）：不动，同一份备份恢复几次都一样（[BackupMerge.ALREADY]）。
     * - 别的情况（卸载重装后新记的 + 旧备份）：两份相加，记下合过它（[BackupMerge.ADDED]）。
     * 这份还没有 [lineage] 时调用方先给一个。
     */
    fun mergeBackup(backup: TypingStatsData): Pair<TypingStatsData, BackupMerge> {
        if (backup.isEmpty() && backup.combos.isEmpty()) return copy() to BackupMerge.EMPTY
        val id = backup.lineage.ifEmpty { "h" + Integer.toHexString(backup.encode().hashCode()) }
        return when {
            id == lineage || lineage in backup.mergedLineages -> maxWith(backup) to BackupMerge.SAME
            id in mergedLineages -> copy() to BackupMerge.ALREADY
            else -> plus(backup).also {
                it.lineage = lineage
                it.mergedLineages.clear()
                it.mergedLineages += mergedLineages
                it.mergedLineages += id
                it.mergedLineages += backup.mergedLineages
            } to BackupMerge.ADDED
        }
    }

    /** 每一项取两份里大的那个（同一份统计的新旧两个样子合起来，结果就是新的那个）。 */
    fun maxWith(other: TypingStatsData): TypingStatsData {
        val out = copy()
        fun max(a: LongArray, b: LongArray) { for (i in a.indices) if (i < b.size && b[i] > a[i]) a[i] = b[i] }
        other.days.forEach { (k, v) -> max(out.day(k), v) }
        other.months.forEach { (ym, mb) ->
            val target = out.monthBucket(ym)
            max(target.hours, mb.hours)
            max(target.sources, mb.sources)
            max(target.fixes, mb.fixes)
            max(target.wrongPairs, mb.wrongPairs)
        }
        max(out.total, other.total); max(out.hours, other.hours); max(out.sources, other.sources)
        max(out.fixes, other.fixes); max(out.wrongPairs, other.wrongPairs); max(out.voiceHours, other.voiceHours)
        other.combos.forEach { (id, b) ->
            val a = out.combos[id]
            if (a == null) { if (out.combos.size < MAX_COMBOS) out.combos[id] = b.copy(); return@forEach }
            max(a.counts, b.counts)
        }
        other.voiceRoutes.forEach { (id, b) ->
            val a = out.voiceRoutes[id]
            if (a == null) {
                if (out.voiceRoutes.size < MAX_VOICE_ROUTES) out.voiceRoutes[id] = b.copy()
                return@forEach
            }
            a.chars = maxOf(a.chars, b.chars)
            a.ms = maxOf(a.ms, b.ms)
            a.days = maxOf(a.days, b.days)
            a.lastDay = maxOf(a.lastDay, b.lastDay)
        }
        out.bestSpeed = maxOf(bestSpeed, other.bestSpeed)
        out.legacyBestSpeed = maxOf(legacyBestSpeed, other.legacyBestSpeed)
        if (other.bestDayChars > out.bestDayChars) { out.bestDayChars = other.bestDayChars; out.bestDay = other.bestDay }
        out.recomputeBestDay()
        out.mergedLineages += other.mergedLineages
        if (other.lineage.isNotEmpty()) out.mergedLineages += other.lineage
        out.mergedLineages.remove(out.lineage)
        return out
    }

    private fun recomputeBestDay() {
        days.forEach { (k, v) -> if (v[Day.CHARS] > bestDayChars) { bestDayChars = v[Day.CHARS]; bestDay = k } }
    }

    /** 按天明细只留最近 [KEEP_DAYS] 天、按月扩展只留最近 [KEEP_MONTHS] 个月；累计、纪录不受影响。 */
    fun prune(today: Int) {
        days.keys.removeAll { it <= today - KEEP_DAYS || it > today + 1 }
        val todayDate = LocalDate.ofEpochDay(today.toLong())
        val minYm = YearMonth.of(todayDate.year, todayDate.monthValue).minusMonths(KEEP_MONTHS.toLong())
        val maxYm = YearMonth.of(todayDate.year, todayDate.monthValue).plusMonths(1)
        val minCode = minYm.year * 100 + minYm.monthValue
        val maxCode = maxYm.year * 100 + maxYm.monthValue
        months.keys.removeAll { it < minCode || it > maxCode }
    }

    // ---------- 给页面用的结果 ----------

    fun chars(dayIndex: Int): Long = days[dayIndex]?.get(Day.CHARS) ?: 0L

    /** 连续打字天数：今天或昨天还在打才算连着；今天还没打不算断。 */
    fun streak(today: Int): Int {
        var d = if (chars(today) > 0) today else today - 1
        var n = 0
        while (chars(d) > 0) { n++; d-- }
        return n
    }

    /** 某一天按视图算的字：打字视图扣掉语音，语音视图只取语音。 */
    fun chars(dayIndex: Int, mode: TypingStatsMode): Long {
        val d = days[dayIndex] ?: return 0L
        return when (mode) {
            TypingStatsMode.ALL -> d[Day.CHARS]
            TypingStatsMode.TYPING -> (d[Day.CHARS] - d[Day.VOICE_CHARS]).coerceAtLeast(0)
            TypingStatsMode.VOICE -> d[Day.VOICE_CHARS]
        }
    }

    /**
     * 累计字数的视图。语音视图取 [Source.VOICE] 的总和，而不是 [Day.VOICE_CHARS]：
     * 这一版之前的语音只记在输入方式里，没有单独那一列，这样老数据也算得进去。
     */
    fun cumulativeChars(mode: TypingStatsMode): Long = when (mode) {
        TypingStatsMode.ALL -> total[Day.CHARS]
        TypingStatsMode.TYPING -> total[Day.CHARS] - total[Day.VOICE_CHARS]
        TypingStatsMode.VOICE -> sources[Source.VOICE.ordinal]
    }

    /** 按视图的 24 时段字数（和字段 [hours] 区分：[hours] 是全部）。打字视图扣掉语音的时段，负值归 0。 */
    fun hoursFor(mode: TypingStatsMode): LongArray = when (mode) {
        TypingStatsMode.ALL -> hours.copyOf()
        TypingStatsMode.TYPING -> LongArray(24) { (hours[it] - voiceHours[it]).coerceAtLeast(0) }
        TypingStatsMode.VOICE -> voiceHours.copyOf()
    }

    /** 按视图的单日最高字数（和字段 [bestDay]、[bestDayChars] 区分，那两个只算全部）。明细只留最近 [KEEP_DAYS] 天，更早的已经裁掉了。 */
    fun bestDayCharsFor(mode: TypingStatsMode): Long = days.keys.maxOfOrNull { chars(it, mode) } ?: 0L

    /** 连续记录天数，规则同 [streak]：今天还没记不算断。 */
    fun streak(mode: TypingStatsMode, today: Int): Int {
        var d = if (chars(today, mode) > 0) today else today - 1
        var n = 0
        while (chars(d, mode) > 0) { n++; d-- }
        return n
    }

    /** 语音平均语速（字/分钟）。用 [Day.VOICE_CHARS] 和 [Day.VOICE_MS]，历史语音没有时长，不参与。 */
    fun voiceSpeed(): Long? = voiceSpeedOf(total[Day.VOICE_CHARS], total[Day.VOICE_MS])

    /** 某天的语音语速（字/分钟）。 */
    fun voiceSpeed(dayIndex: Int): Long? {
        val d = days[dayIndex] ?: return null
        return voiceSpeedOf(d[Day.VOICE_CHARS], d[Day.VOICE_MS])
    }

    /** 累计说话时长（毫秒）。 */
    fun voiceMs(): Long = total[Day.VOICE_MS]

    /** 某天的说话时长（毫秒）。 */
    fun voiceMs(dayIndex: Int): Long = days[dayIndex]?.get(Day.VOICE_MS) ?: 0L

    /** 语音字占全部上屏字的比例；字太少时没有意义，返回 null。 */
    fun voiceShare(): Double? = ratio(sources[Source.VOICE.ordinal], total[Day.CHARS], 20)

    /** 语音来源，字多的在前。 */
    fun voiceRouteList(): List<VoiceRouteStats> =
        voiceRoutes.values.filter { it.chars > 0 }.sortedByDescending { it.chars }

    /** 某天的平均速度（字/分钟）；连续打字不到半分钟时没有意义，返回 null。 */
    fun speed(dayIndex: Int): Long? {
        val d = days[dayIndex] ?: return null
        return speedOf(d[Day.TYPE_CHARS], d[Day.TYPE_MS])
    }

    fun overallSpeed(): Long? = speedOf(total[Day.TYPE_CHARS], total[Day.TYPE_MS])

    /** 累计输入时长：旧算法记下的加上新算法记下的。 */
    fun typingMs(): Long = total[Day.ACTIVE_MS] + total[Day.TYPE_MS]

    /** 平均码长：一个字按几下键（不算删除键）。字太少时返回 null。 */
    fun keysPerChar(): Double? {
        val chars = total[Day.KEY_CHARS]
        if (chars < 50) return null
        return (total[Day.KEYS] - total[Day.DELETES]).coerceAtLeast(0) / chars.toDouble()
    }

    fun firstPickRate(): Double? = ratio(total[Day.FIRST_PICKS], total[Day.PICKS], 20)

    /** 某天的首选率；当天点选不到 20 次或没有记录时返回 null。 */
    fun firstPickRate(dayIndex: Int): Double? {
        val d = days[dayIndex] ?: return null
        return ratio(d[Day.FIRST_PICKS], d[Day.PICKS], 20)
    }

    fun deleteRate(): Double? = ratio(total[Day.DELETES], total[Day.KEYS], 100)

    /** 每个字母被按错（打错或多打）的次数。 */
    fun wrongKeyCounts(): LongArray {
        val out = LongArray(26)
        for (typed in 0 until 26) for (intended in 0 until 26) out[typed] += wrongPairs[typed * 26 + intended]
        return out
    }

    /** 最常见的「想按 intended 按成 typed」：(typed, intended, 次数)，按次数从多到少。 */
    fun topWrongPairs(limit: Int): List<Triple<Char, Char, Long>> = wrongPairs.indices
        .filter { wrongPairs[it] > 0 }
        .sortedByDescending { wrongPairs[it] }
        .take(limit)
        .map { Triple('a' + it / 26, 'a' + it % 26, wrongPairs[it]) }

    // ---------- 存取 ----------

    /** 一行一项的纯文本：`键=数,数,…`。没有文字内容，只有数字。 */
    fun encode(): String = buildString {
        append("v=1\n")
        append("total=").append(total.joinToString(",")).append('\n')
        append("hours=").append(hours.joinToString(",")).append('\n')
        append("sources=").append(sources.joinToString(",")).append('\n')
        append("fixes=").append(fixes.joinToString(",")).append('\n')
        append("pairs=").append(wrongPairs.indices.filter { wrongPairs[it] > 0 }
            .joinToString(",") { "$it:${wrongPairs[it]}" }).append('\n')
        // best= 是老算法算的最快纪录，格式不变；1.16 起新算法的最快单独存 best2=，两者互不覆盖。
        append("best=").append(legacyBestSpeed).append(',').append(bestDayChars).append(',').append(bestDay).append('\n')
        append("best2=").append(bestSpeed).append('\n')
        append("vh=").append(voiceHours.joinToString(",")).append('\n')
        // r/<id>=字数,时长,天数,最后一天;名字。id 只有字母数字和 /_.-。
        voiceRoutes.forEach { (id, r) ->
            append("r/").append(id).append('=').append(r.chars).append(',').append(r.ms).append(',')
                .append(r.days).append(',').append(r.lastDay).append(';')
                .append(r.label.replace('\n', ' ').replace('\r', ' ')).append('\n')
        }
        if (lineage.isNotEmpty()) append("id=").append(lineage).append('\n')
        if (mergedLineages.isNotEmpty()) append("merged=").append(mergedLineages.joinToString(",")).append('\n')
        // c/<id>=计数;名字。id 只有字母数字和 /_.-，名字是内置名称。
        combos.forEach { (id, c) ->
            append("c/").append(id).append('=').append(c.counts.joinToString(",")).append(';')
                .append(c.label.replace('\n', ' ').replace('\r', ' ')).append('\n')
        }
        days.keys.sorted().forEach { k -> append('d').append(k).append('=').append(days.getValue(k).joinToString(",")).append('\n') }
        months.keys.sorted().forEach { ym ->
            val mb = months.getValue(ym)
            if (mb.hours.any { it > 0L }) append("mh").append(ym).append('=').append(mb.hours.joinToString(",")).append('\n')
            if (mb.sources.any { it > 0L }) append("ms").append(ym).append('=').append(mb.sources.joinToString(",")).append('\n')
            if (mb.fixes.any { it > 0L }) append("mf").append(ym).append('=').append(mb.fixes.joinToString(",")).append('\n')
            val pairs = mb.wrongPairs.indices.filter { mb.wrongPairs[it] > 0 }.joinToString(",") { "$it:${mb.wrongPairs[it]}" }
            if (pairs.isNotEmpty()) append("mp").append(ym).append('=').append(pairs).append('\n')
        }
    }

    companion object {
        const val KEEP_DAYS = 400
        const val KEEP_MONTHS = 14
        /** 输入方式种类的上限，防止异常情况下文件无限变大。 */
        const val MAX_COMBOS = 64
        /** 语音来源种类的上限，防止异常情况下文件无限变大。 */
        const val MAX_VOICE_ROUTES = 16

        fun speedOf(chars: Long, ms: Long): Long? = if (ms < 30_000 || chars <= 0) null else chars * 60_000 / ms

        /** 语音速度（字/分钟）。一句语音就能出数，门槛比 [speedOf] 低；太短或字太少时返回 null。 */
        fun voiceSpeedOf(chars: Long, ms: Long): Long? = if (ms < 5_000L || chars < 10L) null else chars * 60_000 / ms

        internal fun ratio(part: Long, whole: Long, minWhole: Long): Double? =
            if (whole < minWhole) null else part.toDouble() / whole

        /** 读不懂的行跳过；整份坏了就当没有统计，不影响打字。 */
        fun decode(text: String): TypingStatsData {
            val out = TypingStatsData()
            for (line in text.lineSequence()) {
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                val key = line.substring(0, eq)
                val value = line.substring(eq + 1)
                runCatching {
                    when {
                        key == "total" -> fill(out.total, value)
                        key == "hours" -> fill(out.hours, value)
                        key == "sources" -> fill(out.sources, value)
                        key == "fixes" -> fill(out.fixes, value)
                        key == "pairs" -> value.split(',').filter { it.isNotEmpty() }.forEach {
                            val (i, n) = it.split(':')
                            val index = i.toInt()
                            if (index in out.wrongPairs.indices) out.wrongPairs[index] = n.toLong()
                        }
                        key == "best" -> value.split(',').let {
                            out.legacyBestSpeed = it.getOrNull(0)?.toLongOrNull() ?: 0
                            out.bestDayChars = it.getOrNull(1)?.toLongOrNull() ?: 0
                            out.bestDay = it.getOrNull(2)?.toIntOrNull() ?: 0
                        }
                        key == "vh" -> fill(out.voiceHours, value)
                        key == "best2" -> out.bestSpeed = value.trim().toLongOrNull() ?: 0
                        key == "id" -> out.lineage = value.trim().takeIf(::isLineage).orEmpty()
                        key == "merged" -> value.split(',').map { it.trim() }.filter(::isLineage)
                            .take(MAX_MERGED).forEach { out.mergedLineages += it }
                        key.startsWith("c/") -> {
                            val id = key.substring(2)
                            val semi = value.indexOf(';')
                            val numbers = if (semi < 0) value else value.substring(0, semi)
                            val label = if (semi < 0) id else value.substring(semi + 1)
                            if (id.isNotEmpty() && out.combos.size < MAX_COMBOS) {
                                val c = ComboStats(id, label)
                                fill(c.counts, numbers)
                                out.combos[id] = c
                            }
                        }
                        key.startsWith("r/") -> {
                            val id = key.substring(2)
                            val semi = value.indexOf(';')
                            val numbers = if (semi < 0) value else value.substring(0, semi)
                            val label = if (semi < 0) id else value.substring(semi + 1)
                            if (id.isNotEmpty() && out.voiceRoutes.size < MAX_VOICE_ROUTES) {
                                val parts = numbers.split(',')
                                out.voiceRoutes[id] = VoiceRouteStats(
                                    id, label,
                                    parts.getOrNull(0)?.toLongOrNull() ?: 0L,
                                    parts.getOrNull(1)?.toLongOrNull() ?: 0L,
                                    parts.getOrNull(2)?.toLongOrNull() ?: 0L,
                                    parts.getOrNull(3)?.toIntOrNull() ?: Int.MIN_VALUE,
                                )
                            }
                        }
                        key.startsWith("mh") -> fill(out.monthBucket(key.substring(2).toInt()).hours, value)
                        key.startsWith("ms") -> fill(out.monthBucket(key.substring(2).toInt()).sources, value)
                        key.startsWith("mf") -> fill(out.monthBucket(key.substring(2).toInt()).fixes, value)
                        key.startsWith("mp") -> {
                            val mb = out.monthBucket(key.substring(2).toInt())
                            value.split(',').filter { it.isNotEmpty() }.forEach {
                                val (i, n) = it.split(':')
                                val index = i.toInt()
                                if (index in mb.wrongPairs.indices) mb.wrongPairs[index] = n.toLong()
                            }
                        }
                        key.startsWith("d") -> fill(out.day(key.substring(1).toInt()), value)
                    }
                }
            }
            return out
        }

        /** 合过的统计最多记这么多份（防止文件异常变大）。 */
        const val MAX_MERGED = 256

        /** [lineage] 只用字母数字和 -，长度有限。 */
        fun isLineage(s: String): Boolean = s.length in 1..64 && s.all { it.isLetterOrDigit() && it.code < 128 || it == '-' }

        private fun fill(target: LongArray, value: String) {
            value.split(',').forEachIndexed { i, s -> if (i < target.size) target[i] = s.toLongOrNull() ?: 0 }
        }
    }
}
