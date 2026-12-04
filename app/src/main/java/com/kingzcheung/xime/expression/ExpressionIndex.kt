package com.kingzcheung.xime.expression

import com.kingzcheung.xime.clipboard.ClipboardSearch

/** 表情面板里搜出来的一条：上屏哪一串、属于哪类、命中的是哪条标签、靠哪一档命中。 */
data class ExpressionResult(
    val text: String,
    val kind: ExpressionKind,
    val label: String,
    val tier: ExpressionTier,
)

/** 条目从哪张表来。表情表在前、颜文字表在后，两条表里的顺序也照源文件来。 */
enum class ExpressionKind { Emoji, Kaomoji }

/** 命中的松紧，[rank] 越小越紧，结果按它从前到后排。 */
enum class ExpressionTier(val rank: Int) {
    /** 某条标签和输入完全一样。 */
    Exact(1),

    /** 某条标签以输入开头。 */
    Prefix(2),

    /** 某条标签里含输入。 */
    Contains(3),

    /** 某条标签的首字母串里含输入；只在输入全是字母数字时启用。 */
    Initials(4),

    /** 某条标签的全拼串以输入开头；只在输入全是 ASCII 字母且至少两个字母时启用，是最后一档。 */
    FullPinyin(5),
}

/** 表里的一项：一条待上屏的字符，带它的标签、建表时算好的标签首字母串与全拼串。 */
internal class ExpressionEntry(
    val text: String,
    val kind: ExpressionKind,
    /** 标签，按文件里的顺序，已去首尾空白、丢掉空串。 */
    val labels: List<String>,
    /** 与 [labels] 一一对应的首字母串，建表时算一次，查询不再现算。 */
    val initials: List<String>,
    /** 与 [labels] 一一对应的全拼串，比首字母串长两三倍，同样建表时算一次。 */
    val fullPinyin: List<String>,
    /** 在源文件里的原始出现顺序，表情表在前；排序的最后一档。 */
    val order: Int,
)

/** 建好的一整张表：发布之后不再改动，查询只读。 */
internal class ExpressionTable(val entries: List<ExpressionEntry>)

/**
 * 解析、建表、匹配、排序：全是纯 JVM 逻辑，不碰 android.*，单测直接跑。
 *
 * 汉字取首字母、取整段拼音是唯一的平台依赖，分别由 [initialOf] 与 [fullPinyinOf] 传进来
 * （生产用 Android 的 ICU，单测给假实现）；取不到时按空格记，和剪贴板搜索的规则一致。
 *
 * 全拼还有一份更好的来源：[parseLabelPinyin] 读进来的「标签 → 全拼」表（随包的
 * expression/label_pinyin.tsv，按词标音，多音字认得对）。表里有这条标签就直接用它，
 * 没有才回到逐字的 [fullPinyinOf]：逐字不知道词的边界，「银行」的「行」只能拿到最常见那个读音。
 */
internal object ExpressionIndex {

    /** 输入归一化：去首尾空白、转小写、连续空白压成一个空格。 */
    fun normalize(raw: String): String = buildString {
        for (c in raw.trim()) {
            when {
                c.isWhitespace() -> if (isNotEmpty() && last() != ' ') append(' ')
                else -> append(c.lowercaseChar())
            }
        }
    }

    /**
     * 标签的全拼串，逐字算：和 [ClipboardSearch.key] 同一条规则，只是汉字取整段拼音而不是只取首字母。
     *
     * [parseLines] 只在「标签 → 全拼」表里没有这条标签时才走到这里，是兜底那一层。
     *
     * 汉字换成 [fullPinyinOf] 给的拼音（原样拼上，音节之间不加分隔），ASCII 字母与数字原样小写，
     * 其余字符记空格，连续空格压成一个、去首尾；取不到拼音的汉字也记空格。
     *
     * 规则和剪贴板那份一样，但没法直接复用：那边按字符只取一个字母，这里一个字要落一整段拼音，
     * 另外那边只取前 [ClipboardSearch.KEY_SOURCE_CHARS] 个字符、空结果填占位串，标签用不上这两条。
     */
    fun fullPinyinKey(text: String, fullPinyinOf: (Char) -> String?): String {
        val out = StringBuilder(text.length * 3)
        for (c in text) {
            when {
                c in 'a'..'z' || c in '0'..'9' -> out.append(c)
                c in 'A'..'Z' -> out.append(c.lowercaseChar())
                isHan(c) -> out.append(
                    fullPinyinOf(c)?.lowercase()?.filter { it in 'a'..'z' }?.takeIf { it.isNotEmpty() } ?: " ",
                )
                else -> out.append(' ')
            }
        }
        return out.toString().replace(Regex(" +"), " ").trim()
    }

    /** 汉字范围与 [ClipboardSearch] 里那份一致：CJK 基本区加两个扩展区。 */
    private fun isHan(c: Char) = c in '一'..'鿿' || c in '㐀'..'䶿' || c in '豈'..'﫿'

    /**
     * 「标签 → 全拼」表：一行一条，制表符分隔，左边标签、右边连写的全拼。
     * 左边或右边为空的行跳过；重复的标签后出现的覆盖先出现的（产物理应没有重复）。
     * 只保存条目里用得上的那两列，别的一概不管。
     */
    fun parseLabelPinyin(lines: Sequence<String>): Map<String, String> {
        val map = HashMap<String, String>()
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val label = line.substring(0, tab).trim()
            val pinyin = line.substring(tab + 1).trim()
            if (label.isEmpty() || pinyin.isEmpty()) continue
            map[label] = pinyin
        }
        return map
    }

    /**
     * 一份 TSV 解析成条目：一行一项，制表符分隔，第一列是上屏字符，后面全是标签。
     * 第一列为空的行（空行、只剩标签的行）跳过；标签去首尾空白，空串丢掉。
     * [firstOrder] 是这份文件里第一项的顺序号，颜文字表接在表情表后面。
     * [labelPinyin] 是「标签 → 全拼」表：标签在里面就照它填，不在才逐字算。
     */
    fun parseLines(
        lines: Sequence<String>,
        kind: ExpressionKind,
        firstOrder: Int,
        initialOf: (Char) -> Char?,
        fullPinyinOf: (Char) -> String?,
        labelPinyin: Map<String, String> = emptyMap(),
    ): List<ExpressionEntry> {
        val entries = ArrayList<ExpressionEntry>()
        var order = firstOrder
        for (line in lines) {
            val cells = line.split('\t')
            val text = cells[0]
            if (text.isBlank()) continue
            val labels = ArrayList<String>(cells.size - 1)
            val initials = ArrayList<String>(cells.size - 1)
            val fullPinyin = ArrayList<String>(cells.size - 1)
            for (i in 1 until cells.size) {
                val label = cells[i].trim()
                if (label.isEmpty()) continue
                labels += label
                // 和 ClipboardSearch.key 同一条规则，直接复用，免得两边哪天分叉。
                initials += ClipboardSearch.key(label, initialOf)
                // 表里有这条标签就按词的读音来（多音字认得对），没有才逐字兜底。
                fullPinyin += labelPinyin[label] ?: fullPinyinKey(label, fullPinyinOf)
            }
            entries += ExpressionEntry(text, kind, labels, initials, fullPinyin, order++)
        }
        return entries
    }

    /**
     * 两份表合成一张：先表情、后颜文字，顺序号接着往下排。
     * [labelPinyin] 是 [parseLabelPinyin] 读出来的「标签 → 全拼」，两张表共用一份。
     */
    fun build(
        emoji: Sequence<String>,
        kaomoji: Sequence<String>,
        initialOf: (Char) -> Char?,
        fullPinyinOf: (Char) -> String?,
        labelPinyin: Map<String, String> = emptyMap(),
    ): ExpressionTable {
        val entries = ArrayList<ExpressionEntry>()
        entries += parseLines(emoji, ExpressionKind.Emoji, 0, initialOf, fullPinyinOf, labelPinyin)
        entries += parseLines(
            kaomoji, ExpressionKind.Kaomoji, entries.size, initialOf, fullPinyinOf, labelPinyin,
        )
        return ExpressionTable(entries)
    }

    /**
     * 五档匹配，由紧到松：原文相等、原文开头、原文包含、首字母、全拼。一个条目被多条标签命中
     * 只留一条，取最好的档位、同档里最短的标签。
     * 排序依次按档位、命中标签的长度、源文件里的先后。返回完整列表，不分页。
     */
    fun search(table: ExpressionTable, rawQuery: String): List<ExpressionResult> {
        val query = normalize(rawQuery)
        if (query.isEmpty()) return emptyList()
        // 单个字母：标签都是汉字，字母永远不会是标签的开头，所以这时只看标签的拼音首字母串，
        // 且要「以它开头」而不是「含它」——打 k 出拼音以 k 开头的，打 x 出 x 开头的，不把含 k 的全捞上来。
        val singleLetter = query.length == 1 && query[0] in 'a'..'z'
        val initialsQuery = query.takeIf { q -> q.all { it in 'a'..'z' || it in '0'..'9' } }
        // 全拼档要至少两个字母才放开：一个字母能开头的拼音太多，会捞出几千条（何况单个字母的
        // 全拼命中与首字母开头命中是同一批）。数字不参与，只认 ASCII 字母。
        val fullPinyinQuery = query.takeIf { q -> q.length >= 2 && q.all { it in 'a'..'z' } }

        val hits = ArrayList<Hit>()
        for (entry in table.entries) {
            var best: Hit? = null
            for (i in entry.labels.indices) {
                val label = entry.labels[i]
                val initials = entry.initials[i]
                val fullPinyin = entry.fullPinyin[i]
                // 首字母串怎么算命中：打一个字母时只认「以它开头」，多打几个才允许「含它」。
                val initialsHit = initialsQuery != null &&
                    (if (singleLetter) initials.startsWith(initialsQuery) else initials.contains(initialsQuery))
                // 全拼只认「以它开头」：拼音整个拼起来以后，含它太宽，会进来一堆不相干的。
                val fullPinyinHit = fullPinyinQuery != null && fullPinyin.startsWith(fullPinyinQuery)
                val matched = when {
                    label == query -> ExpressionTier.Exact
                    label.startsWith(query) -> ExpressionTier.Prefix
                    !singleLetter && label.contains(query) -> ExpressionTier.Contains
                    initialsHit -> ExpressionTier.Initials
                    fullPinyinHit -> ExpressionTier.FullPinyin
                    else -> null
                } ?: continue
                val current = best
                // 档位优先；同一档取最短的那条标签，同档同长保留先出现的那条
                if (current == null || matched.rank < current.tier.rank ||
                    (matched.rank == current.tier.rank && label.length < current.label.length)
                ) {
                    best = Hit(entry, label, matched)
                }
            }
            best?.let { hits += it }
        }

        return hits
            .sortedWith(compareBy({ it.tier.rank }, { it.label.length }, { it.entry.order }))
            .map { ExpressionResult(it.entry.text, it.entry.kind, it.label, it.tier) }
    }

    /** 一条候选命中：条目、命中的标签、档位。 */
    private class Hit(val entry: ExpressionEntry, val label: String, val tier: ExpressionTier)
}
