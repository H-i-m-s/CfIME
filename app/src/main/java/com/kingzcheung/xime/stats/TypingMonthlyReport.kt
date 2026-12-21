package com.kingzcheung.xime.stats

import com.kingzcheung.xime.stats.TypingStatsData.Day
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/**
 * 纯本地打字月报汇总模型：由按日计数与轻量按月分桶聚合，不含任何用户输入文字。
 */
data class TypingMonthlyReport(
    val year: Int,
    val month: Int,
    val isCurrentMonth: Boolean,
    val totalChars: Long,
    val activeDays: Int,
    val daysInPeriod: Int,
    val avgCharsPerActiveDay: Long,
    val longestStreakInMonth: Int,
    val bestDayOfMonth: Int?,
    val bestDayChars: Long,
    val avgSpeed: Long?,
    val firstPickRate: Double?,
    val deleteRate: Double?,
    val keysPerChar: Double?,
    val activeMs: Long,
    val corrections: Long,
    val assocChars: Long,
    val pastedChars: Long,
    val totalKeys: Long,
    val dailyChars: List<Long>,
    /** 周一(0)..周日(6) 累计字数。 */
    val weekdayChars: List<Long>,
    val busiestWeekdayIndex: Int?,
    val prevMonthChars: Long?,
    /** 第二层：当月 24 小时时段字数（老月份无分桶时为空列表）。 */
    val hourlyChars: List<Long> = emptyList(),
    val peakHour: Int? = null,
    val chronotypeLabel: String? = null,
    /** 第二层：当月输入方式占比（按字数降序，无分桶时为空）。 */
    val sourceBreakdown: List<Pair<TypingStatsData.Source, Long>> = emptyList(),
    /** 第二层：当月 4 类纠错次数分布（无分桶时为空）。 */
    val fixBreakdown: List<Pair<TypingStatsData.Fix, Long>> = emptyList(),
    /** 第二层：当月最常按错的键对 (按成 typed, 想按 intended, 次数)，Top 3。 */
    val topWrongPairs: List<Triple<Char, Char, Long>> = emptyList(),
) {
    val yearMonthCode: Int get() = year * 100 + month

    val headline: String
        get() = if (isCurrentMonth) "${year} 年 ${month} 月打字月报（截至今天）" else "${year} 年 ${month} 月打字月报"

    val shortHeadline: String
        get() = if (isCurrentMonth) "${year} 年 ${month} 月 本月至今" else "${year} 年 ${month} 月"

    /** 省力账单估算：一次纠错约省 4 下回删重打，联想/粘贴每字约省 2 下按键。 */
    val savedKeystrokesEstimate: Long
        get() = corrections * 4L + assocChars * 2L + pastedChars * 2L

    val hasLayer2Details: Boolean
        get() = hourlyChars.isNotEmpty() || sourceBreakdown.isNotEmpty() || fixBreakdown.isNotEmpty() || topWrongPairs.isNotEmpty()
}

/** 月度组合人设与一句点评（纯本地计数推算）。 */
data class MonthlyPersona(
    val badge: String,
    val tagline: String,
)

internal object TypingMonthlyReportCalculator {
    const val BANNER_MIN_CHARS = 500L

    private val WEEKDAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun weekdayName(index: Int): String = WEEKDAY_NAMES.getOrElse(index) { "" }

    fun build(
        stats: TypingStatsData,
        year: Int,
        month: Int,
        todayEpochDay: Int,
    ): TypingMonthlyReport {
        val today = LocalDate.ofEpochDay(todayEpochDay.toLong())
        val ym = YearMonth.of(year, month)
        val isCurrent = today.year == year && today.monthValue == month
        val monthLength = ym.lengthOfMonth()
        val daysInPeriod = if (isCurrent) today.dayOfMonth.coerceIn(1, monthLength) else monthLength

        var totalChars = 0L
        var activeDays = 0
        var curStreak = 0
        var longestStreak = 0
        var bestDayOfMonth: Int? = null
        var bestDayChars = 0L
        // 输入时长沿用 TypingStatsData.typingMs() 的口径：旧算法记下的时间加上新算法记下的时间；
        // 速度只用 1.16 起的连续打字时间与字数（TypingStatsData.overallSpeed() 的口径）。
        var legacyMs = 0L
        var typeMs = 0L
        var typeChars = 0L
        var picks = 0L
        var firstPicks = 0L
        var keys = 0L
        var deletes = 0L
        var keyChars = 0L
        var corrections = 0L
        var assocChars = 0L
        var pastedChars = 0L
        val dailyChars = ArrayList<Long>(monthLength)
        val weekdayTotals = LongArray(7)

        val firstDate = ym.atDay(1)
        val firstEpochDay = firstDate.toEpochDay().toInt()
        for (dayOfMonth in 1..monthLength) {
            val epochDay = firstEpochDay + (dayOfMonth - 1)
            val d = if (!isCurrent || dayOfMonth <= daysInPeriod) stats.days[epochDay] else null
            val chars = d?.get(Day.CHARS) ?: 0L
            dailyChars.add(chars)
            if (d == null) {
                curStreak = 0
                continue
            }
            totalChars += chars
            if (chars > 0L) {
                activeDays++
                curStreak++
                if (curStreak > longestStreak) longestStreak = curStreak
                if (chars > bestDayChars) {
                    bestDayChars = chars
                    bestDayOfMonth = dayOfMonth
                }
                val dowIndex = LocalDate.ofEpochDay(epochDay.toLong()).dayOfWeek.value - 1
                weekdayTotals[dowIndex] += chars
            } else {
                curStreak = 0
            }
            legacyMs += d[Day.ACTIVE_MS]
            typeMs += d[Day.TYPE_MS]
            typeChars += d[Day.TYPE_CHARS]
            picks += d[Day.PICKS]
            firstPicks += d[Day.FIRST_PICKS]
            keys += d[Day.KEYS]
            deletes += d[Day.DELETES]
            keyChars += d[Day.KEY_CHARS]
            corrections += d[Day.CORRECTIONS]
            assocChars += d[Day.ASSOC_CHARS]
            pastedChars += d[Day.PASTED]
        }

        val busiestWeekdayIndex = weekdayTotals.indices
            .filter { weekdayTotals[it] > 0L }
            .maxByOrNull { weekdayTotals[it] }

        val keysPerChar = if (keyChars >= 50L) {
            (keys - deletes).coerceAtLeast(0L) / keyChars.toDouble()
        } else null

        val prevYm = ym.minusMonths(1)
        val prevChars = sumMonthChars(stats, prevYm).takeIf { it > 0L }

        // 第二层：按月扩展分桶（历史老月份无分桶时自然留空）
        val ymCode = year * 100 + month
        val bucket = stats.months[ymCode]?.takeIf { it.hasAnyData() }
        val hourlyList = bucket?.hours?.takeIf { it.any { v -> v > 0L } }?.toList().orEmpty()
        val peakHour = if (hourlyList.isNotEmpty()) hourlyList.indices.maxByOrNull { hourlyList[it] } else null
        val chronotype = if (hourlyList.isNotEmpty()) classifyChronotype(hourlyList) else null
        val sourceList = bucket?.let { b ->
            TypingStatsData.Source.entries
                .map { it to b.sources[it.ordinal] }
                .filter { it.second > 0L }
                .sortedByDescending { it.second }
        }.orEmpty()
        val fixList = bucket?.let { b ->
            TypingStatsData.Fix.entries
                .map { it to b.fixes[it.ordinal] }
                .filter { it.second > 0L }
                .sortedByDescending { it.second }
        }.orEmpty()
        val wrongPairs = bucket?.topWrongPairs(3).orEmpty()

        return TypingMonthlyReport(
            year = year,
            month = month,
            isCurrentMonth = isCurrent,
            totalChars = totalChars,
            activeDays = activeDays,
            daysInPeriod = daysInPeriod,
            avgCharsPerActiveDay = if (activeDays > 0) totalChars / activeDays else 0L,
            longestStreakInMonth = longestStreak,
            bestDayOfMonth = bestDayOfMonth,
            bestDayChars = bestDayChars,
            avgSpeed = TypingStatsData.speedOf(typeChars, typeMs),
            firstPickRate = TypingStatsData.ratio(firstPicks, picks, 20),
            deleteRate = TypingStatsData.ratio(deletes, keys, 100),
            keysPerChar = keysPerChar,
            activeMs = legacyMs + typeMs,
            corrections = corrections,
            assocChars = assocChars,
            pastedChars = pastedChars,
            totalKeys = keys,
            dailyChars = dailyChars,
            weekdayChars = weekdayTotals.toList(),
            busiestWeekdayIndex = busiestWeekdayIndex,
            prevMonthChars = prevChars,
            hourlyChars = hourlyList,
            peakHour = peakHour,
            chronotypeLabel = chronotype,
            sourceBreakdown = sourceList,
            fixBreakdown = fixList,
            topWrongPairs = wrongPairs,
        )
    }

    /** 按时间倒序列出可查看的月份：包含有记录的历史月份与当前月（保底至少返回当前月）。 */
    fun availableMonths(
        stats: TypingStatsData,
        todayEpochDay: Int,
    ): List<Pair<Int, Int>> {
        val today = LocalDate.ofEpochDay(todayEpochDay.toLong())
        val currentYm = YearMonth.of(today.year, today.monthValue)
        val months = LinkedHashSet<YearMonth>()
        months.add(currentYm)
        stats.days.forEach { (epochDay, counts) ->
            if (counts[Day.CHARS] > 0L && epochDay <= todayEpochDay) {
                val date = LocalDate.ofEpochDay(epochDay.toLong())
                val ym = YearMonth.of(date.year, date.monthValue)
                if (!ym.isAfter(currentYm)) months.add(ym)
            }
        }
        return months.sortedDescending().map { it.year to it.monthValue }
    }

    /**
     * 每月 1 号起首次进入设置时判断是否自动弹出上月完整月报：
     * 仅看刚刚结束的上一个自然月，且打字量 ≥ [minChars]，且该月尚未自动弹过。
     */
    fun autoPopupCandidate(
        stats: TypingStatsData,
        todayEpochDay: Int,
        lastAutoShownYearMonthCode: Int,
        minChars: Long = BANNER_MIN_CHARS,
    ): TypingMonthlyReport? {
        val today = LocalDate.ofEpochDay(todayEpochDay.toLong())
        val prevYm = YearMonth.of(today.year, today.monthValue).minusMonths(1)
        val code = prevYm.year * 100 + prevYm.monthValue
        if (lastAutoShownYearMonthCode >= code) return null
        val report = build(stats, prevYm.year, prevYm.monthValue, todayEpochDay)
        return report.takeIf { it.totalChars >= minChars }
    }

    fun monthlyPersona(report: TypingMonthlyReport): MonthlyPersona {
        val totalSourceChars = report.sourceBreakdown.sumOf { it.second }
        val voiceChars = report.sourceBreakdown.firstOrNull { it.first == TypingStatsData.Source.VOICE }?.second ?: 0L
        val voiceRatio = if (totalSourceChars > 0L) voiceChars.toDouble() / totalSourceChars.toDouble() else 0.0
        return when {
            report.totalChars <= 0L ->
                MonthlyPersona("蓄力起步", "这一个月还没怎么聊，键盘随时等你开打")
            report.chronotypeLabel == "深夜话痨" && report.totalChars >= 5_000L ->
                MonthlyPersona("午夜键盘诗人", "别人睡了，你的表达欲才刚上班")
            (report.avgSpeed ?: 0L) >= 75L && report.corrections >= 60L ->
                MonthlyPersona("手速快过大脑", "手指先冲出去，纠错在后面一路兜底")
            (report.avgSpeed ?: 0L) >= 75L ->
                MonthlyPersona("疾风快手", "字随心动，打起字来自带加速包")
            (report.firstPickRate ?: 0.0) >= 0.88 && (report.deleteRate ?: 1.0) <= 0.08 && report.totalKeys >= 500L ->
                MonthlyPersona("一击必中狙击手", "几乎不回头改字，你和词库很有默契")
            voiceRatio >= 0.25 && voiceChars >= 800L ->
                MonthlyPersona("能说绝不手打", "动口不动手，把输入效率拉满")
            report.totalChars >= 50_000L ->
                MonthlyPersona("高产码字机", "这输出量，屏幕都快跟不上你的思绪了")
            report.longestStreakInMonth >= 20 ->
                MonthlyPersona("全勤键盘劳模", "几乎每天都来报到，手感稳得不行")
            (report.firstPickRate ?: 0.0) >= 0.85 ->
                MonthlyPersona("精准一选王", "第一候选几乎百发百中")
            report.corrections >= 150L ->
                MonthlyPersona("纠错护航党", "手滑不怕，每次都被悄悄拽了回来")
            report.totalChars >= 15_000L ->
                MonthlyPersona("主力输出手", "无论聊天还是干活，键盘都在稳稳出力")
            else ->
                MonthlyPersona("稳健表达者", "字句不慌不忙，刚刚好的节奏")
        }
    }

    fun monthlyBadge(report: TypingMonthlyReport): String = monthlyPersona(report).badge

    fun fingerDistanceValue(totalKeys: Long): String {
        if (totalKeys <= 0L) return "—"
        val meters = totalKeys * 0.015
        return when {
            meters >= 1000.0 -> "约 ${"%.1f".format(meters / 1000.0)} 公里"
            meters >= 1.0 -> "约 ${meters.roundToInt()} 米"
            else -> "不到 1 米"
        }
    }

    fun fingerDistanceCaption(totalKeys: Long): String {
        if (totalKeys <= 0L) return "按每次按键 1.5 cm 估算"
        val meters = totalKeys * 0.015
        return when {
            meters >= 400.0 -> "差不多绕标准操场 ${"%.1f".format(meters / 400.0)} 圈"
            meters >= 50.0 -> "相当于走了 ${meters.roundToInt()} 米指尖路程"
            else -> "按每次按键 1.5 cm 估算"
        }
    }

    fun peakDayStory(report: TypingMonthlyReport): String? {
        val bestDay = report.bestDayOfMonth ?: return null
        if (report.bestDayChars <= 0L || report.totalChars <= 0L) return null
        val pct = (report.bestDayChars * 100.0 / report.totalChars.toDouble()).roundToInt().coerceIn(1, 100)
        return "${report.month} 月 $bestDay 日最能聊，一天打出 ${formatCount(report.bestDayChars)} 字（占全月 $pct%）"
    }

    fun weekdayContrastSentence(report: TypingMonthlyReport): String? {
        if (report.weekdayChars.size < 7) return null
        val weekdaySum = report.weekdayChars.take(5).sum()
        val weekendSum = report.weekdayChars.drop(5).sum()
        if (weekdaySum + weekendSum < 300L) return null
        val wdAvg = weekdaySum / 5.0
        val weAvg = weekendSum / 2.0
        return when {
            weAvg <= 1.0 && wdAvg > 0.0 -> "几乎全是工作日输出，键盘妥妥是你的打工搭子"
            wdAvg <= 1.0 && weAvg > 0.0 -> "周末才是你的聊天主场，平时深藏不露"
            wdAvg / weAvg >= 1.35 -> "工作日日均输出是周末的 ${"%.1f".format(wdAvg / weAvg)} 倍，妥妥的打工搭子"
            weAvg / wdAvg >= 1.35 -> "周末日均话量反超工作日 ${"%.1f".format(weAvg / wdAvg)} 倍，假期才是主场"
            else -> "工作日和周末输出差不多，节奏很稳"
        }
    }

    fun momStorySentence(current: Long, previous: Long?): String? {
        if (previous == null || previous < 100L || current <= 0L) return null
        val diff = current - previous
        return when {
            diff >= 300L -> "比上月多聊了 ${formatCount(diff)} 字，输出火力拉满"
            diff <= -300L -> "比上月少了 ${formatCount(-diff)} 字，大概都在专心忙正事"
            else -> "输出量和上个月基本持平，相当稳健"
        }
    }

    fun topWrongPairStory(report: TypingMonthlyReport): String? {
        val top = report.topWrongPairs.firstOrNull() ?: return null
        val (typed, intended, count) = top
        if (count <= 0L) return null
        return if (typed == intended) {
            "本月最爱手滑多按一下「${typed.uppercaseChar()}」键（$count 次），好在每次都被悄悄吞掉了"
        } else {
            "本月头号冤家键：「${intended.uppercaseChar()}」和「${typed.uppercaseChar()}」，把 ${intended.uppercaseChar()} 按成 ${typed.uppercaseChar()} 足足 $count 次，好在每次都被悄悄拽回来了"
        }
    }

    fun classifyChronotype(hours: List<Long>): String {
        val total = hours.sum().coerceAtLeast(1L)
        val lateNight = (hours.getOrElse(23) { 0L } + hours.getOrElse(0) { 0L } + hours.getOrElse(1) { 0L } + hours.getOrElse(2) { 0L })
        val morning = (6..9).sumOf { hours.getOrElse(it) { 0L } }
        val noon = (12..14).sumOf { hours.getOrElse(it) { 0L } }
        val evening = (19..22).sumOf { hours.getOrElse(it) { 0L } }
        return when {
            lateNight * 100 / total >= 20 -> "深夜话痨"
            morning * 100 / total >= 25 -> "晨间高效党"
            noon * 100 / total >= 25 -> "午休冲浪手"
            evening * 100 / total >= 35 -> "夜间畅聊派"
            else -> "全天均衡型"
        }
    }

    fun formatDuration(ms: Long): String {
        val totalMinutes = ms / 60_000L
        if (totalMinutes <= 0L) return "不到 1 分钟"
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours == 0L -> "${mins} 分钟"
            mins == 0L -> "${hours} 小时"
            else -> "${hours} 小时 ${mins} 分"
        }
    }

    fun formatCount(value: Long): String = "%,d".format(value)

    fun momDeltaLabel(current: Long, previous: Long?): String? {
        if (previous == null || previous < 100L || current <= 0L) return null
        val pct = ((current - previous).toDouble() / previous.toDouble() * 100.0).roundToInt()
        return when {
            pct > 0 -> "较上月 +$pct%"
            pct < 0 -> "较上月 $pct%"
            else -> "与上月持平"
        }
    }

    fun equivalentSentence(chars: Long): String = when {
        chars <= 0L -> "本月还没有打字记录，用 CfIME 打几个字就会开始统计"
        chars < 800L -> "热身起步中，已经留下 $chars 字的足迹"
        chars < 5_000L -> "约等于写完 ${"%.1f".format(chars / 800.0)} 篇标准作文"
        chars < 30_000L -> "约等于写完 ${"%.1f".format(chars / 2_000.0)} 篇深度长文"
        chars < 100_000L -> "约等于写完 ${"%.1f".format(chars / 10_000.0)} 篇中篇小说"
        else -> "约等于写完 ${"%.1f".format(chars / 80_000.0)} 本长篇小说"
    }

    private fun sumMonthChars(stats: TypingStatsData, ym: YearMonth): Long {
        val start = ym.atDay(1).toEpochDay().toInt()
        var sum = 0L
        for (i in 0 until ym.lengthOfMonth()) {
            sum += stats.days[start + i]?.get(Day.CHARS) ?: 0L
        }
        return sum
    }
}
