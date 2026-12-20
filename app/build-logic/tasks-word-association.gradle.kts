import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// What follows a whole word (2026-11-16), for the association bar. The corpus table
// (assets/association/lccc-base-v1.bin) keys on the last one or two characters, so after a longer word the
// suggestions followed its last character only (厄尔尼诺 gave 曼 and 斯 of 诺曼, 诺斯, never 现象). The dictionary
// already knows what follows such a word: a longer entry that begins with it (厄尔尼诺现象). For every entry
// D = P + X with P itself an entry of two to four characters and X of one to six, a row P -> X is written with
// D's weight as its count and P's own weight plus the weights of all entries beginning with P as the total: the
// same count/total = P(continuation | context) scale as the corpus table. Two-character words the corpus table
// has a row for are left to it. Read by WordContinuationTable.kt.
// Size: rows below wordAssociationMinWeight are dropped, at most wordAssociationTop a word. At 100 and 4 the
// pinned dictionaries give about 116,000 words, 212,000 rows, 1.9 MB compressed (50: 170,000 words, 3.0 MB).
val wordAssociationRoot = layout.buildDirectory.dir("generated/word-association-assets/association")
val wordAssociationMinWeight = 100
val wordAssociationTop = 4

val prepareWordAssociations by tasks.registering {
    group = "build setup"
    description = "Write what follows whole words (association bar) from the bundled Chinese dictionaries"
    dependsOn("prepareChineseDictionaries")
    val dictionaries = layout.buildDirectory.dir("generated/chinese-assets/rime_ice/cn_dicts")
    val baseTable = file("src/main/assets/association/lccc-base-v1.bin")
    inputs.dir(dictionaries)
    inputs.file(baseTable)
    inputs.property("wordContinuations", 2)
    inputs.property("minWeight", wordAssociationMinWeight)
    inputs.property("top", wordAssociationTop)
    outputs.dir(wordAssociationRoot)
    val outputRoot = wordAssociationRoot.get().asFile
    val minWeight = wordAssociationMinWeight
    val top = wordAssociationTop
    val dictionariesDir = dictionaries.get().asFile
    doLast {
        fun han(text: String) = text.isNotEmpty() && text.all { it in '一'..'鿿' }
        val weights = HashMap<String, Int>(1 shl 21)
        for (name in listOf("base", "ext", "tencent", "others")) {
            var body = false
            File(dictionariesDir, "$name.dict.yaml").forEachLine { line ->
                if (!body) { body = line.trim() == "..."; return@forEachLine }
                if (line.startsWith("#") || line.isBlank()) return@forEachLine
                val fields = line.split('\t')
                if (!han(fields[0])) return@forEachLine
                // Columns: text, code, weight (base, ext); text, weight (tencent); text and maybe a code (others).
                val last = fields.last()
                val weight = if (fields.size > 1 && last.length in 1..9 && last.all { it in '0'..'9' }) last.toInt() else 0
                if (weight > (weights[fields[0]] ?: -1)) weights[fields[0]] = weight
            }
        }
        val known = HashSet<String>()
        GZIPInputStream(baseTable.inputStream()).bufferedReader().useLines { lines ->
            lines.filterNot { it.startsWith("#") || it.isBlank() }.forEach { known.add(it.substringBefore('\t')) }
        }
        val rows = HashMap<String, MutableList<Pair<Int, String>>>()
        val totals = HashMap<String, Long>()
        for ((word, weight) in weights) {
            val length = word.length
            if (length < 3) continue
            for (size in 2..minOf(4, length - 1)) {
                if (length - size > 6) continue
                val head = word.substring(0, size)
                if (head !in weights || (size == 2 && head in known)) continue
                totals[head] = (totals[head] ?: 0L) + weight
                if (weight >= minWeight) rows.getOrPut(head) { mutableListOf() }.add(weight to word.substring(size))
            }
        }
        // 同一批数据写两份：.gz 是退路和 Python 评估的数据源，.bin 是运行时直接读的那一份。
        val heads = rows.keys.sorted()
        val bestRows = ArrayList<List<Pair<Int, String>>>(heads.size)
        val totalsByHead = LongArray(heads.size)
        var candidates = 0
        for ((index, head) in heads.withIndex()) {
            val best = rows.getValue(head).sortedWith(compareBy<Pair<Int, String>>({ -it.first }, { it.second }))
                .take(top)
            bestRows.add(best)
            totalsByHead[index] = weights.getValue(head) + totals.getValue(head)
            candidates += best.size
        }

        val contextBuilder = StringBuilder()
        val continuationBuilder = StringBuilder()
        val text = StringBuilder("# cyime-dict-word-continuations-v1\n")
        val contextStart = IntArray(heads.size + 1)
        val rowStart = IntArray(heads.size + 1)
        val textStart = IntArray(candidates + 1)
        val scores = FloatArray(candidates)
        var candidate = 0
        for ((index, head) in heads.withIndex()) {
            val total = totalsByHead[index]
            contextStart[index] = contextBuilder.length
            rowStart[index] = candidate
            contextBuilder.append(head)
            for ((weight, rest) in bestRows[index]) {
                text.append(head).append('\t').append(rest).append('\t').append(weight).append('\t').append(total).append('\n')
                textStart[candidate] = continuationBuilder.length
                continuationBuilder.append(rest)
                scores[candidate] = weight.toFloat() / total
                candidate++
            }
        }
        contextStart[heads.size] = contextBuilder.length
        rowStart[heads.size] = candidates
        textStart[candidates] = continuationBuilder.length
        // A changed dictionary layout (weights no longer read) would leave this nearly empty or several times larger.
        check(rows.size in 50_000..250_000 && candidates <= 500_000) { "Word continuations: ${rows.size} words, $candidates rows" }
        check(text.contains("\n厄尔尼诺\t现象\t")) { "Word continuations: 厄尔尼诺 -> 现象 is missing" }
        val output = File(outputRoot.apply { mkdirs() }, "dict-words-v1.gz")
        GZIPOutputStream(output.outputStream()).use { it.write(text.toString().toByteArray(Charsets.UTF_8)) }

        // 一个词可以从不打头成词，也不当谁的接续。词表本身就是上面那张表的输入，另存一份两字词名录
        // （LearningLexicon.DICTIONARY），切词和词内拆分只看它，不去猜接续片段是不是词。
        // 首个字相对「一」的偏移进高位，打包后的键在带符号 Int 序里仍然为正。
        val entries = weights.asSequence().filter { (word, weight) ->
            word.length == 2 && weight >= minWeight
        }.map { (word, _) -> ((word[0] - '一') shl 16) or word[1].code }.sorted().toList()
        check(entries.isNotEmpty() && entries.size < 1_000_000)
        val lexicon = File(output.parentFile, "han-words-2-v1.bin")
        DataOutputStream(lexicon.outputStream().buffered()).use { data ->
            data.writeInt(entries.size)
            entries.forEach { data.writeInt(it) }
        }

        // 运行时直接读的二进制（WordContinuationTable.readBinary）：小端，七项头 + 四组数组 + 两段 UTF-8。
        // 数组里存的是「字符」下标，不是字节下标，与文本路径解出来的 CharArray 一一对应。
        val contextUtf8 = contextBuilder.toString().toByteArray(Charsets.UTF_8)
        val textUtf8 = continuationBuilder.toString().toByteArray(Charsets.UTF_8)
        val headerBytes = 4 * 7
        val bodyBytes = 4 * (heads.size + 1) * 2 + 4 * (candidates + 1) + 4 * candidates + contextUtf8.size + textUtf8.size
        val buffer = java.nio.ByteBuffer.allocate(headerBytes + bodyBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (letter in "CYWC") buffer.put(letter.code.toByte())
        buffer.putInt(1)
        buffer.putInt(heads.size)
        buffer.putInt(candidates)
        buffer.putInt(contextUtf8.size)
        buffer.putInt(textUtf8.size)
        contextStart.forEach { buffer.putInt(it) }
        rowStart.forEach { buffer.putInt(it) }
        textStart.forEach { buffer.putInt(it) }
        scores.forEach { buffer.putFloat(it) }
        buffer.put(contextUtf8)
        buffer.put(textUtf8)
        val binary = File(outputRoot, "dict-words-v1.bin")
        binary.writeBytes(buffer.array())

        // 自检：按运行时的方式读回头部，数量对不上就让构建失败，不把坏文件发出去。
        val readBack = java.nio.ByteBuffer.wrap(binary.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { readBack.get(it) }
        check(String(magic, Charsets.US_ASCII) == "CYWC" && readBack.int == 1) { "Word continuations binary: header is wrong" }
        val readContexts = readBack.int
        val readCandidates = readBack.int
        val readContextBytes = readBack.int
        val readTextBytes = readBack.int
        check(readContexts == heads.size && readCandidates == candidates) {
            "Word continuations binary: $readContexts contexts / $readCandidates rows, expected ${heads.size} / $candidates"
        }
        check(readContextBytes == contextUtf8.size && readTextBytes == textUtf8.size && binary.length() == headerBytes.toLong() + bodyBytes) {
            "Word continuations binary: payload is $readContextBytes + $readTextBytes bytes, expected ${contextUtf8.size} + ${textUtf8.size}"
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareWordAssociations) }
