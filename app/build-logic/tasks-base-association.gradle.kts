import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// The bundled association table (BaseAssociationModel): 390k text lines that the runtime used to split into
// strings, group into a HashMap of candidate lists, sort every row by score and copy the texts into one packed
// CharArray. All of that depends only on the two files below, so it is done once here and written as one
// already-sorted binary: lccc-base-v1.compact, gzipped (about 4 MB inside, smaller than the text it replaces),
// read by BaseAssociationModel.readAssets. The text path stays: it is the fallback and this task's reference.
// The generation below must stay semantically identical to BaseAssociationModel.build — same validation, same
// String order of contexts, same stable descending sort inside a row, same mask remapping, same next-word share.
val baseAssociationRoot = layout.buildDirectory.dir("generated/base-association-assets/association")
val baseAssociationTable = file("src/main/assets/association/lccc-base-v1.bin")
val baseAssociationCompletions = file("src/main/assets/association/lccc-base-v1.completions.gz")

val prepareBaseAssociation by tasks.registering {
    group = "build setup"
    description = "Pre-sort the bundled association table into the binary BaseAssociationModel reads"
    inputs.file(baseAssociationTable)
    inputs.file(baseAssociationCompletions)
    inputs.property("baseAssociation", 1)
    outputs.dir(baseAssociationRoot)
    val outputRoot = baseAssociationRoot.get().asFile
    val tableFile = baseAssociationTable
    val completionsFile = baseAssociationCompletions
    doLast {
        val maxPerContext = 16
        val maxContexts = 60_000

        val rows = HashMap<String, MutableList<Pair<String, Float>>>(1 shl 17)
        GZIPInputStream(tableFile.inputStream()).bufferedReader().useLines { lines ->
            lines.filterNot { it.startsWith("#") || it.isBlank() }.forEach { line ->
                val fields = line.split('\t')
                check(fields.size == 4) { "Association table: this line is not four columns: $line" }
                val count = fields[2].toInt()
                val total = fields[3].toInt()
                check(fields[0].length in 1..4 && fields[1].length in 1..6 && count > 0 && total >= count) {
                    "Association table: this line is out of range: $line"
                }
                val list = rows.getOrPut(fields[0]) { mutableListOf() }
                check(list.size < maxPerContext && rows.size <= maxContexts) {
                    "Association table: more than $maxPerContext rows for ${fields[0]}"
                }
                list.add(fields[1] to count.toFloat() / total)
            }
        }

        val masks = HashMap<String, Int>()
        GZIPInputStream(completionsFile.inputStream()).bufferedReader().useLines { lines ->
            val iterator = lines.iterator()
            check(iterator.hasNext() && iterator.next().startsWith("# cyime-base-word-completions-v1")) {
                "Association completions: header is wrong"
            }
            iterator.forEach { line ->
                if (line.isNotBlank()) {
                    val fields = line.split('\t')
                    check(fields.size == 2) { "Association completions: this line is not two columns: $line" }
                    masks[fields[0]] = fields[1].toInt(16)
                }
            }
        }

        val contexts = rows.keys.sorted()
        val candidates = contexts.sumOf { rows.getValue(it).size }
        val contextPool = StringBuilder()
        val textPool = StringBuilder()
        val contextStart = IntArray(contexts.size + 1)
        val rowStart = IntArray(contexts.size + 1)
        val rowMask = IntArray(contexts.size)
        val rowNextWordShare = FloatArray(contexts.size)
        val textStart = IntArray(candidates + 1)
        val scores = FloatArray(candidates)
        var next = 0
        for ((row, context) in contexts.withIndex()) {
            val list = rows.getValue(context)
            val fileMask = masks[context] ?: 0
            check(fileMask ushr list.size == 0) { "Association completions: mask wider than the row of $context" }
            // Stable sort, same order as the runtime; marks follow their rows from file order to score order.
            val order = list.indices.sortedByDescending { list[it].second }
            var mask = 0
            order.forEachIndexed { rank, fileIndex -> if (fileMask and (1 shl fileIndex) != 0) mask = mask or (1 shl rank) }
            contextStart[row] = contextPool.length
            rowStart[row] = next
            rowMask[row] = mask
            contextPool.append(context)
            var total = 0.0
            var nextWord = 0.0
            order.forEachIndexed { rank, fileIndex ->
                val (text, score) = list[fileIndex]
                textStart[next] = textPool.length
                textPool.append(text)
                scores[next] = score
                next++
                total += score.toDouble()
                if (mask and (1 shl rank) == 0) nextWord += score.toDouble()
            }
            rowNextWordShare[row] = if (total <= 0.0) 1f else (nextWord / total).toFloat()
        }
        contextStart[contexts.size] = contextPool.length
        rowStart[contexts.size] = candidates
        textStart[candidates] = textPool.length

        val contextChars = contextPool.length
        val textChars = textPool.length
        val headerBytes = 4 + 5 * 4
        val bodyBytes = 4 * (contexts.size + 1) * 2 + 4 * contexts.size * 2 + 4 * (candidates + 1) + 4 * candidates +
            2 * contextChars + 2 * textChars
        val buffer = ByteBuffer.allocate(headerBytes + bodyBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (letter in "CYBA") buffer.put(letter.code.toByte())
        buffer.putInt(1)
        buffer.putInt(contexts.size)
        buffer.putInt(candidates)
        buffer.putInt(contextChars)
        buffer.putInt(textChars)
        contextStart.forEach { buffer.putInt(it) }
        rowStart.forEach { buffer.putInt(it) }
        rowMask.forEach { buffer.putInt(it) }
        rowNextWordShare.forEach { buffer.putFloat(it) }
        textStart.forEach { buffer.putInt(it) }
        scores.forEach { buffer.putFloat(it) }
        for (index in 0 until contextChars) buffer.putChar(contextPool[index])
        for (index in 0 until textChars) buffer.putChar(textPool[index])

        val output = File(outputRoot.apply { mkdirs() }, "lccc-base-v1.compact")
        GZIPOutputStream(output.outputStream()).use { it.write(buffer.array()) }

        // Read it back the way the runtime does and compare item by item with what the text path gives.
        // A wrong file must not leave the build alive: the runtime would silently show other candidates.
        val raw = GZIPInputStream(output.inputStream()).use { it.readBytes() }
        check(raw.size == headerBytes + bodyBytes) { "Association compact: ${raw.size} bytes, expected ${headerBytes + bodyBytes}" }
        val reader = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { reader.get(it) }
        check(String(magic, Charsets.US_ASCII) == "CYBA" && reader.int == 1) { "Association compact: header is wrong" }
        val readContexts = reader.int
        val readCandidates = reader.int
        val readContextChars = reader.int
        val readTextChars = reader.int
        check(readContexts == contexts.size && readCandidates == candidates &&
            readContextChars == contextChars && readTextChars == textChars) {
            "Association compact: $readContexts contexts / $readCandidates rows / $readContextChars+$readTextChars chars, " +
                "expected ${contexts.size} / $candidates / $contextChars+$textChars"
        }
        for (row in 0..readContexts) check(reader.int == contextStart[row]) { "Association compact: contextStart differs at $row" }
        for (row in 0..readContexts) check(reader.int == rowStart[row]) { "Association compact: rowStart differs at $row" }
        check((0 until readContexts).all { reader.int == rowMask[it] }) { "Association compact: rowMask differs" }
        check((0 until readContexts).all { reader.float == rowNextWordShare[it] }) { "Association compact: rowNextWordShare differs" }
        for (index in 0..readCandidates) check(reader.int == textStart[index]) { "Association compact: textStart differs at $index" }
        check((0 until readCandidates).all { reader.float == scores[it] }) { "Association compact: scores differ" }
        val contextPoolBack = CharArray(readContextChars) { reader.char }
        val textPoolBack = CharArray(readTextChars) { reader.char }
        check(contextPoolBack.contentEquals(contextPool.toString().toCharArray())) { "Association compact: context pool differs" }
        check(textPoolBack.contentEquals(textPool.toString().toCharArray())) { "Association compact: text pool differs" }
        check(!reader.hasRemaining()) { "Association compact: ${reader.remaining()} bytes left over" }
        val rebuilt = Array(readContexts) { String(contextPoolBack, contextStart[it], contextStart[it + 1] - contextStart[it]) }
        check(rebuilt.contentEquals(contexts.toTypedArray())) { "Association compact: contexts rebuilt from the pool differ" }
        check(output.length() > 0) { "Association compact: file is empty" }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareBaseAssociation) }
