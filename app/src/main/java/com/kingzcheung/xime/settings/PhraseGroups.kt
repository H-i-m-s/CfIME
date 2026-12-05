package com.kingzcheung.xime.settings

/**
 * 「我的短语」列表里的一组：内容相同的行合成一组。
 *
 * 短语表一行一个「内容 + 编码」，同内容多行是合法的，引擎本来就分别认（一行一个编码）；
 * 列表、编辑、删除都按组来。聚合之后组的序号对不上 [DictEntry] 列表的行号，
 * 所以组自己带着它的行在列表里的位置（[rows]），操作按这些位置走。
 */
data class PhraseGroup(
    val word: String,
    /** 组里的编码，按短语表里的先后；无编码短语是空的。 */
    val codes: List<String>,
    /** 组里的行，升序：小于 codedCount 的是短语表里的行，之后是旁挂文件里的。 */
    val rows: List<Int>,
    /** 编辑框里显示的权重：组里第一条编码行的。 */
    val weight: Int? = null,
) {
    /** 有编码：列表里排在无编码短语前面，编辑时能填权重和固定位。 */
    val coded: Boolean get() = codes.isNotEmpty()

    /** 列表、编辑框里并排显示的编码。 */
    val codeText: String get() = codes.joinToString(PhraseGroups.CODE_SEPARATOR.toString())
}

/** 保存的结果：短语表的行（一行一个编码），旁挂文件里的内容（没填编码的短语）。 */
data class PhraseSave(val coded: List<DictEntry>, val noCode: List<String>)

/**
 * 「我的短语」的分组与保存：拆编码框里的一串、把整份列表按内容合成组、算出保存后两个文件各是什么。
 * 纯函数，不碰文件，可以单独测。
 */
object PhraseGroups {
    /** 编码框里分隔多个编码的斜杠；全角 [`FULL_WIDTH_SEPARATOR`] 也认。 */
    const val CODE_SEPARATOR = '/'
    private const val FULL_WIDTH_SEPARATOR = '／'

    /** 编码框里的一串拆成编码：半角或全角斜杠分隔，去掉首尾空格，空的丢掉，重复的只留一次（保持先后）。 */
    fun splitCodes(text: String): List<String> =
        text.split(CODE_SEPARATOR, FULL_WIDTH_SEPARATOR)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /**
     * 按内容分组：内容相同的行合成一组，组里编码按 [entries] 的先后排。
     * 编码短语在前、无编码的在后；组的先后按组里第一行出现的位置。
     */
    fun group(entries: List<DictEntry>, codedCount: Int): List<PhraseGroup> {
        val byWord = LinkedHashMap<String, MutableList<Int>>()
        entries.forEachIndexed { index, entry -> byWord.getOrPut(entry.word) { mutableListOf() } += index }
        val groups = byWord.map { (word, rows) ->
            val codedRows = rows.filter { it < codedCount }
            PhraseGroup(
                word = word,
                codes = codedRows.map { entries[it].code.trim() }.filter { it.isNotEmpty() }.distinct(),
                rows = rows,
                weight = codedRows.firstOrNull()?.let { entries[it].weight },
            )
        }
        return groups.filter { it.coded } + groups.filterNot { it.coded }
    }

    /** 搜索：内容或组里任一编码命中就算命中。 */
    fun search(groups: List<PhraseGroup>, query: String): List<PhraseGroup> {
        if (query.isEmpty()) return groups
        return groups.filter { group ->
            group.word.contains(query) || group.codes.any { it.contains(query, ignoreCase = true) }
        }
    }

    /**
     * 新增：内容和已有某组相同时并进那一组，原来的编码不丢（并集）；没有这一组就新建。
     * 同内容原来是没填编码的，填了编码就搬进短语表，旁挂文件里那条去掉。
     * 编码留空时，同内容已经有了就不再加一行（并集里没有可加的编码），也不把已有编码的组改成无编码。
     */
    fun add(entries: List<DictEntry>, codedCount: Int, word: String, codes: List<String>, weight: Int?): PhraseSave {
        val (coded, noCode) = split(entries, codedCount)
        if (codes.isEmpty()) {
            if (coded.none { it.word == word } && word !in noCode) noCode += word
            return PhraseSave(coded, noCode)
        }
        noCode.removeAll { it == word }
        val rows = coded.withIndex().filter { it.value.word == word }.map { it.index }
        val known = rows.mapTo(mutableSetOf<String>()) { coded[it].code.trim() }
        val fresh = codes.filter { known.add(it) }
        // 新编码接在这一组最后一行后面，组里编码的先后就是原来几个、新加的几（按框里的顺序）。
        coded.addAll(if (rows.isEmpty()) coded.size else rows.last() + 1, fresh.map { DictEntry(word, it, weight) })
        // 一条短语填一次权重，写到这一组的每一行上；没填就不动原来的。
        if (weight != null) {
            for (i in coded.indices) if (coded[i].word == word) coded[i] = coded[i].copy(weight = weight)
        }
        return PhraseSave(coded, noCode)
    }

    /**
     * 编辑：这一组以框里填的为准（覆盖，不是并集）。框里有编码就按这些编码重写这一组的行；
     * 框里空了就把这一组搬进旁挂文件（无编码短语），短语表里这一组的行删掉。
     * 原来没编码的填上编码，就从旁挂文件搬进短语表，同样的路反过来走。
     */
    fun rewrite(
        entries: List<DictEntry>,
        codedCount: Int,
        rows: List<Int>,
        word: String,
        codes: List<String>,
        weight: Int?,
    ): PhraseSave {
        val (coded, noCode) = split(entries, codedCount)
        val oldCoded = rows.filter { it in 0 until codedCount }.sorted()
        val oldNoCode = rows.filter { it >= codedCount }.map { it - codedCount }.sorted()
        // 先删行号大的，前面那些行的位置才不受影响。
        oldCoded.asReversed().forEach { coded.removeAt(it) }
        oldNoCode.asReversed().forEach { noCode.removeAt(it) }
        if (codes.isEmpty()) {
            noCode.add(oldNoCode.firstOrNull() ?: noCode.size, word)
            return PhraseSave(coded, noCode)
        }
        val at = oldCoded.firstOrNull() ?: coded.size
        coded.addAll(at, codes.map { DictEntry(word, it, weight) })
        return PhraseSave(coded, noCode)
    }

    /** 删除整组：短语表和旁挂文件里属于这一组的行都删掉。 */
    fun remove(entries: List<DictEntry>, codedCount: Int, rows: List<Int>): PhraseSave {
        val (coded, noCode) = split(entries, codedCount)
        rows.filter { it in 0 until codedCount }.sortedDescending().forEach { coded.removeAt(it) }
        rows.filter { it >= codedCount }.map { it - codedCount }.sortedDescending().forEach { noCode.removeAt(it) }
        return PhraseSave(coded, noCode)
    }

    /** 整份列表分成两半：前 [codedCount] 行是短语表，之后是旁挂文件的内容。 */
    private fun split(entries: List<DictEntry>, codedCount: Int): Pair<MutableList<DictEntry>, MutableList<String>> {
        val coded = entries.take(codedCount).toMutableList()
        val noCode = entries.drop(codedCount).mapTo(mutableListOf<String>()) { it.word }
        return coded to noCode
    }
}
