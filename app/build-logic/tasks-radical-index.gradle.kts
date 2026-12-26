import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

// 拆字索引 radical_index.bin：把雾凇的拆字码表（radical_pinyin.dict.yaml，一行「字 / 部件码 / 权重」）
// 在构建期转成一份紧凑二进制，跟着 assets 打到包里（assets/radical_index.bin）。运行时由 Kotlin 直接在
// 字节上按键二分查找，不必再借 Rime 的词典去查 part 码表。
//
// 文件布局（整数一律小端序）。表里的所有偏移都是「相对文件起点的绝对字节偏移」，不是相对 StringPool 的
// 偏移；读表时直接按偏移 seek 即可，poolOffset 只用于换算 pool 范围做校验。
//
//   Header 40 字节
//     0     magic             4 字节 ASCII "RDLK"
//     4     version           u16 = 2
//     6     flags             u16 = 0
//     8     entryCount        u32 条目总数（等于码表里解析出的有效数据行数）
//     12    keyCount          u32 键总数（部件码去掉单引号后去重的数量）
//     16    poolOffset        u32 StringPool 起点，恒为 40
//     20    poolSize          u32 StringPool 字节数
//     24    keyTableOffset    u32 KeyTable 起点 = poolOffset + poolSize
//     28    entryTableOffset  u32 EntryTable 起点 = keyTableOffset + 12 * keyCount
//     32    reserved          u32 = 0
//     36    padding           4 字节对齐填充，写 0（40 字节头的第 36–39 字节没有字段）
//
//   StringPool：UTF-8 连续存放，无分隔、无结尾符。所有键、所有字和所有带点部件码都放在这里，各自只存一份，
//               同一字符串出现多次（同一个字拆出多条部件码、多个键共用一个字、带点部件码与键相同）共享同一段偏移。
//               Header 的 poolOffset/poolSize 圈出它的范围，池内偏移只在生成时用，写进表里的是绝对偏移。
//
//   KeyTable：keyCount 条，每条 12 字节，按键的 UTF-8 字节序升序排列（前缀查询依赖这个顺序）
//     keyOffset   u32  绝对文件偏移（= poolOffset + 池内偏移）
//     keyLength   u16  键的 UTF-8 字节数
//     entryStart  u32  该键第一条在 EntryTable 中的下标
//     entryCount  u16  该键的条目数，一定大于 0
//
//   EntryTable：entryCount 条，每条 16 字节，按 KeyTable 里 entryStart 的顺序连续存放，
//               即同一个键的条目在表里是紧挨着的一段；每条记录的起始偏移是 entryTableOffset + 16 * 下标：
//     textOffset  u32  绝对文件偏移（= poolOffset + 池内偏移），记录 +0
//     textLength  u16  字的 UTF-8 字节数，记录 +4
//     codeLength  u16  带点部件码（如 bai'shao）的 UTF-8 字节数，记录 +6
//     weight      u32  原表权重，记录 +8
//     codeOffset  u32  带点部件码的绝对文件偏移（= poolOffset + 池内偏移），记录 +12
//
//   v2 相对 v1 只加了带点部件码：显示编码要按首选条目在词典里的真实部件边界补分隔符，
//   需要条目自己带着原表的 bai'shao；v1 的 reserved 位省掉了，所以每条从 12 字节涨到 16 字节。
//
// 排序规则：键按 UTF-8 字节序升序；同一个键下先按权重降序，权重相同按字频降序（字频表里没有的按 0），
// 仍然相同则保持原文件里的出现顺序。
// 码表不在 assets 里（不随包发）：tasks-chinese.gradle.kts 解压时把 radical_pinyin.dict.yaml 分流到 build/generated/radical-source，
// 只当这个任务的输入；Rime 方案里的拆字配置已摘掉，运行期只读 app 侧的 radical_index.bin。
val radicalDictionaryFile = layout.buildDirectory.file("generated/radical-source/radical_pinyin.dict.yaml")
val radicalFrequencyFile = file("src/main/assets/handwriting/hanzi_frequency.tsv")
val radicalIndexBin = layout.buildDirectory.file("generated/chinese-assets/radical_index.bin")

val prepareRadicalIndex by tasks.registering {
    group = "build setup"
    description = "转换成拆字索引 radical_index.bin（字到部件码的紧凑二进制表，随 assets 打包）"
    dependsOn("prepareChineseDictionaries")
    inputs.file(radicalDictionaryFile)
    inputs.file(radicalFrequencyFile)
    // 生成规则改了就加一，让缓存失效。
    inputs.property("radicalIndexSchema", 2)
    outputs.file(radicalIndexBin)
    val dictionaryFile = radicalDictionaryFile.get().asFile
    val frequencyFile = radicalFrequencyFile
    val outputFile = radicalIndexBin.get().asFile
    doLast {
        /** 两个 UTF-8 字节串的无符号逐字节比较；键表排序和自检用的是同一套规则。 */
        fun compareStringBytes(x: ByteArray, y: ByteArray): Int {
            val shared = minOf(x.size, y.size)
            var i = 0
            while (i < shared) {
                val diff = (x[i].toInt() and 0xFF) - (y[i].toInt() and 0xFF)
                if (diff != 0) return diff
                i++
            }
            return x.size - y.size
        }

        /**
         * 码表里的一行：字、去掉单引号的查询键、原样的带点部件码（bai'shao）、权重，
         * 以及它在原文件里的行序（用于稳定排序的最后一个依据）。
         */
        class RadicalRow(val text: String, val key: String, val dottedCode: String, val weight: Int, val order: Int)

        val dictionary = dictionaryFile
        check(dictionary.isFile) {
            "拆字码表缺失：${dictionary.path}，应由 prepareChineseDictionaries 下载解压生成"
        }

        // 字频只在同键同权重时决定先后，查不到的字按 0。
        val frequency = HashMap<String, Int>(1 shl 15)
        check(frequencyFile.isFile) { "字频表缺失：${frequencyFile.path}" }
        frequencyFile.forEachLine { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0) return@forEachLine
            val count = line.substring(tab + 1).trim().toIntOrNull() ?: return@forEachLine
            frequency[line.substring(0, tab)] = count
        }
        check(frequency.size > 10_000) { "字频表看起来被截断了：${frequency.size} 行" }

        // 只认「含制表符且不以 # 开头」的行：空行、注释行、YAML 头（--- / name: / ... 这些没有制表符）
        // 一概跳过；列数不足三列、或者权重不是整数的行同样跳过（三列都要能解析才算有效数据）。
        val rows = ArrayList<RadicalRow>(140_000)
        var order = 0
        dictionary.forEachLine { line ->
            if (line.isBlank() || line.startsWith("#")) return@forEachLine
            if (line.indexOf('\t') < 0) return@forEachLine
            val fields = line.split('\t')
            if (fields.size < 3) return@forEachLine
            val text = fields[0].trim()
            // 带点部件码是原表第二列原样（bai'shao），运行时按它补显示编码的分隔符。
            val dottedCode = fields[1].trim()
            // 键是部件码去掉所有单引号：bai'shao -> baishao，查询仍按连写串索引。
            val key = dottedCode.replace("'", "")
            val weight = fields[2].trim().toIntOrNull() ?: return@forEachLine
            if (text.isEmpty() || key.isEmpty()) return@forEachLine
            rows += RadicalRow(text, key, dottedCode, weight, order++)
        }
        // 码表换版或格式变化会先在这里炸掉，而不是静默生成一份空索引。
        check(rows.size > 100_000) { "拆字码表解析结果太少：${rows.size} 行，格式可能变了" }

        // 同一个键下的多条记录合并成一段（重复键不会出现两段）。
        val byKey = LinkedHashMap<String, MutableList<RadicalRow>>()
        for (row in rows) byKey.getOrPut(row.key) { mutableListOf() }.add(row)
        check(byKey.size > 10_000) { "拆字码表的键太少：${byKey.size} 个" }

        // 每个字符串的 UTF-8 字节只算一次，排序、写池、自检都用这一份。
        val encoded = HashMap<String, ByteArray>()
        fun bytesOf(text: String): ByteArray = encoded.getOrPut(text) { text.toByteArray(Charsets.UTF_8) }

        // 键按 UTF-8 字节序（无符号逐字节比较）升序。键只含 ASCII 小写字母，与字符串自然顺序一致，
        // 但仍按字节比较，将来码表里出现别的字符也不会错位。
        val keys = byKey.keys.sortedWith { a, b -> compareStringBytes(bytesOf(a), bytesOf(b)) }

        // 条目表：按键的顺序逐段铺开，段内先权重降序、再字频降序、最后按原文件行序（稳定）。
        val entries = ArrayList<RadicalRow>(rows.size)
        val entryStarts = IntArray(keys.size)
        val entryCounts = IntArray(keys.size)
        keys.forEachIndexed { index, key ->
            val sorted = byKey.getValue(key).sortedWith(
                compareByDescending<RadicalRow> { it.weight }
                    .thenByDescending { frequency[it.text] ?: 0 }
                    .thenBy { it.order })
            entryStarts[index] = entries.size
            entryCounts[index] = sorted.size
            entries += sorted
        }

        // 字符串池：键、字和带点部件码共用一份，同一个字符串只写一次，偏移相对池起点记下来，写表时再加上 poolOffset。
        val pool = ByteArrayOutputStream(1 shl 21)
        val poolOffsets = HashMap<String, Int>()
        fun poolOffsetOf(text: String): Int = poolOffsets.getOrPut(text) {
            val at = pool.size()
            pool.write(bytesOf(text))
            at
        }
        for (key in keys) poolOffsetOf(key)
        for (entry in entries) poolOffsetOf(entry.text)
        // 带点部件码也进池：同一个键下通常只有一个写法，但跨条目复用和键本身重合的情况都有，照样去重。
        for (entry in entries) poolOffsetOf(entry.dottedCode)

        val poolBytes = pool.toByteArray()
        val poolOffset = 40
        val keyTableOffset = poolOffset + poolBytes.size
        val entryTableOffset = keyTableOffset + 12 * keys.size
        val fileSize = entryTableOffset + 16 * entries.size
        val buffer = ByteBuffer.allocate(fileSize).order(ByteOrder.LITTLE_ENDIAN)

        buffer.put(0, 'R'.code.toByte())
        buffer.put(1, 'D'.code.toByte())
        buffer.put(2, 'L'.code.toByte())
        buffer.put(3, 'K'.code.toByte())
        buffer.putShort(4, 2.toShort())                          // version
        buffer.putShort(6, 0.toShort())                          // flags
        buffer.putInt(8, entries.size)                           // entryCount
        buffer.putInt(12, keys.size)                             // keyCount
        buffer.putInt(16, poolOffset)                            // poolOffset
        buffer.putInt(20, poolBytes.size)                        // poolSize
        buffer.putInt(24, keyTableOffset)                        // keyTableOffset
        buffer.putInt(28, entryTableOffset)                      // entryTableOffset
        buffer.putInt(32, 0)                                     // reserved
        buffer.putInt(36, 0)                                     // padding 到 40 字节

        buffer.position(poolOffset)
        buffer.put(poolBytes)

        buffer.position(keyTableOffset)
        keys.forEachIndexed { index, key ->
            // 四条加起来正好 12 字节，顺序写下即可。
            buffer.putInt(poolOffset + poolOffsets.getValue(key))
            buffer.putShort(bytesOf(key).size.toShort())
            buffer.putInt(entryStarts[index])
            buffer.putShort(entryCounts[index].toShort())
        }

        // 条目表每条 16 字节：textOffset、textLength、codeLength、weight（对齐到 +8）、codeOffset。
        entries.forEachIndexed { index, entry ->
            val at = entryTableOffset + 16 * index
            buffer.putInt(at, poolOffset + poolOffsets.getValue(entry.text))
            buffer.putShort(at + 4, bytesOf(entry.text).size.toShort())
            buffer.putShort(at + 6, bytesOf(entry.dottedCode).size.toShort())
            buffer.putInt(at + 8, entry.weight)
            buffer.putInt(at + 12, poolOffset + poolOffsets.getValue(entry.dottedCode))
        }

        // 自检。
        // 1) 条目总数就是解析出的有效数据行数（合并键不丢行、不去重），条目表刚好写到文件末尾。
        check(entries.size == rows.size && entryTableOffset + 16 * entries.size == fileSize) {
            "条目数对不上：写入了 ${entries.size} 条，解析出 ${rows.size} 行"
        }
        // 2) 每个键都有条目；entryStart 首尾相接，整张条目表被键覆盖满。
        var covered = 0
        keys.forEachIndexed { index, key ->
            check(entryCounts[index] > 0) { "键 $key 没有条目" }
            check(entryStarts[index] == covered) { "键 $key 的 entryStart 不连续" }
            covered += entryCounts[index]
        }
        check(covered == entries.size) { "条目表没有正好覆盖：$covered / ${entries.size}" }
        // 3) 键表严格升序，相邻两条不能同值。
        for (index in 1 until keys.size) {
            val previous = keys[index - 1]
            val current = keys[index]
            check(compareStringBytes(bytesOf(previous), bytesOf(current)) < 0) {
                "键表没有严格升序：$previous 之后是 $current"
            }
        }
        // 4) 所有偏移都落在 StringPool 范围内，长度也放得进 u16。
        fun checkInPool(name: String, text: String) {
            val at = poolOffsets.getValue(text)
            val length = bytesOf(text).size
            check(length <= 0xFFFF) { "$name 太长：$length 字节" }
            check(at >= 0 && at + length <= poolBytes.size) { "$name 的偏移越界：$at + $length" }
        }
        for (key in keys) checkInPool("键 $key", key)
        for (entry in entries) {
            checkInPool("字 ${entry.text}", entry.text)
            checkInPool("字 ${entry.text} 的部件码 ${entry.dottedCode}", entry.dottedCode)
        }

        outputFile.parentFile.mkdirs()
        outputFile.writeBytes(buffer.array())
    }
}

// 与其它生成任务一致：assets 打包之前先有这份索引。
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareRadicalIndex) }
