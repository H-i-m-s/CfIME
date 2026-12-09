package com.kingzcheung.xime.association

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class UserNgramCache(context: Context) {
    private val cacheFile = File(context.filesDir, "user_ngram_cache.json")

    /** 这份缓存是否就落在 [context] 的学习目录上：换了目录（测试、双开）不能把新位置写回旧文件。 */
    internal fun belongsTo(context: Context): Boolean = cacheFile.parentFile == context.filesDir
    /** [cacheFile] 的二进制快照，只是缓存，可随时删除。 */
    private val snapshotFile = File(context.filesDir, SNAPSHOT_FILE_NAME)
    private val bigramTrie = NgramTrie()
    private val trigramTrie = NgramTrie()
    private val recentInputs = mutableListOf<String>()
    private var profileName = ""
    private var continuations = emptyList<PersonalContinuation>()
    private var profileIndex = PersonalContinuationIndex(emptyList())
    /** 打字学到的词组接续：上一次上屏的词 → 紧接着上屏的词（「明天」后面接「开会」），联想里整词给出。 */
    private val phrases = TypedPhraseTable()
    private val stateLock = Any()
    private val fileMutex = Mutex()
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingSave: Job? = null
    /** Learned since the last save started; guarded by [stateLock]. */
    private var dirty = false
    internal var saveDelayMs = SAVE_DELAY_MS
    private var loaded = false
    private var storedProfileRows: List<PersonalContinuation>? = null
    private var storedProfileReference: String? = null

    suspend fun initialize(): Boolean = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            if (!loaded) {
                if (cacheFile.exists()) {
                    // 这一块被算进了「联想数据」，但里面其实是两件事：把数据弄到手（读快照或解 JSON）、
                    // 再把它建成索引。到底是哪一段花的时间，之前只有总数，没有拆分。
                    val openAt = android.os.SystemClock.elapsedRealtime()
                    // 快照只是缓存：能对上就用它跳过解析；任何一处对不上都改读 JSON，并按 JSON 重建快照。
                    val cached = readSnapshot()
                    if (cached != null) {
                        val data = cached.data.boundedForStorage()
                        replaceInMemory(data)
                        val reference = cached.profileReference
                        // 语料文件被单独删掉时不认这条引用：下次保存会按内存里的条目把语料重新写回去。
                        if (reference != null && profileFile(reference).isFile) synchronized(stateLock) {
                            storedProfileRows = continuations
                            storedProfileReference = reference
                        }
                        reportLoad(openAt, fromSnapshot = true, bigrams = data.bigrams.size, trigrams = data.trigrams.size)
                    } else {
                        val root = org.json.JSONObject(AtomicFile(cacheFile).readFully().toString(Charsets.UTF_8))
                        val reference = if (root.has("profileReference")) root.getString("profileReference") else null
                        if (reference != null) {
                            require(reference.matches(Regex("[a-f0-9]{64}"))) { "无效的个人方案引用" }
                            root.put("profile", org.json.JSONObject(profileFile(reference).readText()))
                        }
                        // 本机文件按存储上限读入：长期使用超过条目或次数上限时裁剪后继续学习，不再读取失败而冻结。
                        // 单条不合规（例如旧版本把空字写进了文件）只丢这一条，整份学习数据不再跟着作废。
                        val (data, skipped) = PersonalLearningData.decodeStored(root.toString())
                        if (skipped > 0) Log.w("UserNgramCache", "学习文件有 $skipped 条不合规的条目已丢弃，下次保存写回干净的文件")
                        replaceInMemory(data)
                        // 个人语料已在不可变文件里：记下它，之后的保存只写小的观察文件，
                        // 不再把几万条语料整份重新编码、算哈希（旧版内嵌格式仍在首次保存时迁移）。
                        if (reference != null) synchronized(stateLock) {
                            storedProfileRows = continuations
                            storedProfileReference = reference
                        }
                        // JSON 是真相源：读成功就顺手把快照补上或重写。写快照失败只记日志，不影响这次读取。
                        runCatching { writeSnapshot(data, reference) }
                            .onFailure { Log.w("UserNgramCache", "学习快照写入失败，下次仍读学习文件", it) }
                        reportLoad(openAt, fromSnapshot = false, bigrams = data.bigrams.size, trigrams = data.trigrams.size)
                    }
                }
                loaded = true
            }
            true
        }
    }

    /**
     * 学一次上屏。[preceding] 是这次上屏前紧挨着的上文（输入框里的，可空），[previousCommit] 是上一次上屏的词，
     * 只在它正好紧挨着这次上屏时才传（中间没挪光标、没删、没换输入框）。
     *
     * 以前每次上屏只拿这一段自己切字学：一个词一个词上屏打的句子，词和词之间的接续（「天→开」）从来没记过，
     * 联想也就学不到「明天」后面常接「开会」（群友 12-02「我都是词组和词组打的句子，记不住词组的组合」）。
     * 现在上文最后两个字和这次上屏连起来学，只记落在这次上屏里的组合，上文自己的组合在它上屏时已经记过。
     *
     * [withinCommit] 是这次上屏内部切出来的词对（「明天开会」→ 明天/开会），[wordContext] 是核对过的词组上文
     * （上上个词接上一个词，如「明天开会」），两者都由调用方用成词判定算好再传进来，默认都不记。
     *
     * [wholeWordAllowed] 是「这次上屏的整段能不能当一个词记」：词表可用时只认词表认得的整段，不可用时调用方传真、
     * 不额外限制。它只管 [previousCommit] 与 [wordContext] 这两条整段记录，[withinCommit] 与字级接续不受影响。
     */
    fun recordInput(text: String, preceding: String = "", previousCommit: String = "",
                    withinCommit: List<Pair<String, String>> = emptyList(), wordContext: String = "",
                    wholeWordAllowed: Boolean = true) {
        val tokens = segments(text)
        if (tokens.none(String::isNotEmpty)) return
        // 先截最后两个字再切：这两个字里本身就带边界，切出来的空段留着当边界用。
        val lead = segments(preceding.takeLast(2))
        val all = lead + tokens
        synchronized(stateLock) {
            tokens.filterTo(recentInputs, String::isNotEmpty)
            if (recentInputs.size > 100) recentInputs.subList(0, recentInputs.size - 100).clear()
            // 逐位置看，不整体滑窗：未收录字符是边界，「智能@联想」里 @ 那一段是空的，
            // 符号前后的「能」「联」不能被拼成二元组、再被拼进「能@联」三元组推出整词。
            // 落在空段上的组合由 [insertSequence] 丢掉，这里只管把所有位置都过一遍。
            for (i in maxOf(lead.size, 1) until all.size) {
                insertSequence(bigramTrie, listOf(all[i - 1], all[i]))
                if (i >= 2) insertSequence(trigramTrie, listOf(all[i - 2], all[i - 1], all[i]))
            }
            // 整段确实是词才记：一次上屏的是一整句时，记成「前一词 → 整段」等于给联想挖了个坑。
            if (wholeWordAllowed && TypedPhraseTable.learns(previousCommit, text)) phrases.record(previousCommit, text)
            // 词组上文与这次上屏都成词才记：接续表里不会混进「明天开」这种半截词组。
            if (wholeWordAllowed && wordContext.isNotEmpty() && TypedPhraseTable.learns(wordContext, text)) {
                phrases.record(wordContext, text)
            }
            withinCommit.forEach { (left, right) -> phrases.record(left, right) }
            dirty = true
            // 每次保存都要把全部学习条目（上限 10 万＋10 万条）重新编码、整份写盘，原来每次上屏停顿 0.5 秒就写一次，
            // 打字时 CPU 和存储一直在忙。打字中最多每 [saveDelayMs] 写一次，键盘收起时 [flush] 立刻写。
            if (pendingSave?.isActive != true) scheduleSave(saveDelayMs)
        }
    }

    /** 仅记录前文与本次上屏之间的跨边界 2/3-gram，避免对本次词内部字对重复计数。 */
    fun recordBoundary(prefix: String, committed: String) {
        // 和上屏学习同一条规则：边界字符两侧的字不算紧挨着。上下文以 @ 或表情开头、结尾、中间带符号时，
        // 落在符号那一格上的组合由 [insertSequence] 丢掉，剩下够干净的照记。
        val left = segments(prefix).takeLast(2)
        val right = segments(committed).take(2)
        if (left.isEmpty() || right.isEmpty()) return
        synchronized(stateLock) {
            var learned = insertSequence(bigramTrie, listOf(left.last(), right.first()))
            if (left.size >= 2) {
                learned = insertSequence(trigramTrie, listOf(left[left.size - 2], left.last(), right.first())) || learned
            }
            if (right.size >= 2) {
                learned = insertSequence(trigramTrie, listOf(left.last(), right[0], right[1])) || learned
            }
            if (!learned) return@synchronized
            dirty = true
            if (pendingSave?.isActive != true) scheduleSave(saveDelayMs)
        }
    }

    /** Keyboard hidden: write what was learned since the last save now instead of waiting. */
    fun flush() = synchronized(stateLock) {
        if (!dirty) return@synchronized
        pendingSave?.cancel()
        scheduleSave(0L)
    }

    /** Callers hold [stateLock]; the job is assigned before it can run, so [save] sees itself as the pending one. */
    private fun scheduleSave(delayMs: Long) {
        val job = saveScope.launch(start = CoroutineStart.LAZY) {
            if (delayMs > 0) delay(delayMs)
            try { save() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { Log.e("UserNgramCache", "Automatic learning save failed", error) }
        }
        pendingSave = job
        job.start()
    }

    /** 能单独成段的字符：字母数字与常用标点；其余（@、表情等）是段与段之间的边界。 */
    private fun isTokenChar(c: Char): Boolean = c.isLetterOrDigit() || c in "，。！？、；：\"' \n\t"

    /** 逐字切分并保留边界：边界字符占一个空串位置，学习时据此跳过跨符号的组合。 */
    private fun segments(text: String): List<String> = text.map { if (isTokenChar(it)) it.toString() else "" }

    /**
     * 一条学习组合能不能收：每段都得是词，一个字到两个字（与读取端 [PersonalLearningData.decode] 的词长要求同一条线）。
     * 空串是切分留下的边界记号，不是词；写进 trie 会让保存出来的文件被读取端整份拒收，联想从此再也读不出来。
     */
    private fun isLearnedSequence(tokens: List<String>): Boolean = tokens.isNotEmpty() && tokens.all { it.length in 1..2 }

    /**
     * 组合进入内存索引的唯一入口：二元组、三元组、从文件读回建索引、导入，全部走这里。
     * 不合格的组合整条丢掉，内存里也不留，所以保存时写出去的文件天然干净。返回是否真的记下了。
     * [NgramTrie] 只管结构，不懂词是什么，校验放在这一层。
     */
    private fun insertSequence(trie: NgramTrie, tokens: List<String>, count: Int = 1): Boolean {
        if (!isLearnedSequence(tokens)) return false
        trie.insert(tokens, count)
        return true
    }

    /** 读进来的数据同样只留合格组合：索引里没有的条目也不写回文件，内存与落盘保持一致。 */
    private fun PersonalLearningData.withoutInvalidSequences(): PersonalLearningData {
        val cleanBigrams = bigrams.filter { isLearnedSequence(it.tokens) }
        val cleanTrigrams = trigrams.filter { isLearnedSequence(it.tokens) }
        return if (cleanBigrams.size == bigrams.size && cleanTrigrams.size == trigrams.size) this
        else copy(bigrams = cleanBigrams, trigrams = cleanTrigrams)
    }

    /** 取词：边界字符直接丢掉，空串不参与查表。 */
    private fun tokenize(text: String): List<String> = segments(text).filter(String::isNotEmpty)

    fun getUserCandidates(context: String, topK: Int = 5): List<Pair<String, Float>> = synchronized(stateLock) {
        val tokens = tokenize(context)
        if (tokens.isEmpty()) return@synchronized emptyList()
        val results = predictLearnedContinuation(bigramTrie, trigramTrie, tokens)
        results.sortedByDescending { it.second }.take(topK)
    }

    fun profileCandidates(context: String): List<AssociationCandidate> = synchronized(stateLock) { profileIndex.predict(context) }

    /** 打字学到的、上文最后一个词后面接过的词（各自占比）和这个词后面一共接过几次，见 [TypedPhraseTable.predict]。 */
    fun phraseCandidates(context: String, topK: Int = 10): TypedPhraseTable.Prediction =
        synchronized(stateLock) { phrases.predict(context, topK) }

    /** 旧版整句只学到字时，上文后用 [first] 起头、最可能接哪个字；见 [NgramTrie.likelySecond]。 */
    internal fun likelySecond(context: String, first: String): Pair<String, Float>? =
        synchronized(stateLock) { trigramTrie.likelySecond(context, first) }

    /** Observations behind [getUserCandidates] for this context: the trigram node when it has any, else the bigram node. */
    fun observationCount(context: String): Long = synchronized(stateLock) {
        val tokens = tokenize(context)
        if (tokens.isEmpty()) return@synchronized 0L
        val longer = if (tokens.size >= 2) trigramTrie.observations(tokens.takeLast(2)) else 0L
        if (longer > 0) longer else bigramTrie.observations(tokens.takeLast(1))
    }
    fun snapshot(): PersonalLearningData = synchronized(stateLock) {
        PersonalLearningData(bigramTrie.getAllEntries().map { LearnedSequence(it.first, it.second) },
            trigramTrie.getAllEntries().map { LearnedSequence(it.first, it.second) }, recentInputs.toList(), profileName, continuations,
            phrases.entries())
    }
    private fun replaceInMemory(data: PersonalLearningData) = synchronized(stateLock) {
        val startAt = android.os.SystemClock.elapsedRealtime()
        bigramTrie.clear(); trigramTrie.clear()
        data.bigrams.forEach { insertSequence(bigramTrie, it.tokens, it.count) }
        data.trigrams.forEach { insertSequence(trigramTrie, it.tokens, it.count) }
        recentInputs.clear(); recentInputs.addAll(data.recentInputs)
        profileName = data.profileName
        continuations = data.continuations
        profileIndex = PersonalContinuationIndex(continuations)
        phrases.replaceWith(data.phrases)
        if (com.kingzcheung.xime.perf.PerfProbe.ENABLED) {
            Log.i("CYPERF", "学习数据建索引 ${android.os.SystemClock.elapsedRealtime() - startAt}ms，条目 ${data.bigrams.size}+${data.trigrams.size}")
        }
    }

    /** 从进 [initialize] 到索引建好，整段用时（含读数据与建索引）。 */
    private fun reportLoad(openAt: Long, fromSnapshot: Boolean, bigrams: Int, trigrams: Int) {
        if (!com.kingzcheung.xime.perf.PerfProbe.ENABLED) return
        val source = if (fromSnapshot) "快照" else "JSON"
        Log.i("CYPERF", "学习数据整段 ${android.os.SystemClock.elapsedRealtime() - openAt}ms（来源：$source，条目 $bigrams+$trigrams）")
    }
    private fun write(data: PersonalLearningData) {
        // Large imported corpora are immutable blobs. Ordinary typing rewrites only
        // the small observation file, not the entire corpus after every pause.
        if (storedProfileRows !== data.continuations) {
            storedProfileReference = if (data.continuations.isEmpty()) null else {
                val profile = org.json.JSONObject(data.encode()).getJSONObject("profile").toString().toByteArray(Charsets.UTF_8)
                val hash = java.security.MessageDigest.getInstance("SHA-256").digest(profile).joinToString("") { "%02x".format(it) }
                val file = profileFile(hash)
                if (!file.exists()) {
                    check(file.parentFile!!.mkdirs() || file.parentFile!!.isDirectory)
                    writeAtomically(file, profile)
                }
                hash
            }
            storedProfileRows = data.continuations
        }
        // 引用直接写进同一次编码，不再把几 MB 的文本解析回 JSONObject 再输出一遍。
        val text = data.copy(profileName = "", continuations = emptyList()).encode(storedProfileReference)
        // 旧快照先丢掉：它记的修改时间和长度属于马上要被换掉的那份 JSON，留着它只有在
        // 「JSON 已落盘、快照还没写」那一瞬间进程被杀时才可能被当成有效（同一秒内的两次写入长度也可能相同）。
        if (snapshotFile.exists() && !snapshotFile.delete()) Log.w("UserNgramCache", "旧学习快照没能删掉")
        writeAtomically(cacheFile, text.toByteArray(Charsets.UTF_8))
        removeUnreferencedProfiles(storedProfileReference)
        // 快照必须落在 JSON 之后：它记的是这份 JSON 的修改时间和长度。写快照失败只记日志，JSON 才是真相源。
        // 快照要等价于「重新读这份 JSON」的结果：JSON 里的方案名恒为空，名字在语料文件里。
        runCatching {
            writeSnapshot(if (storedProfileReference != null) data else data.copy(profileName = ""), storedProfileReference)
        }.onFailure { Log.w("UserNgramCache", "学习快照写入失败", it) }
    }

    private fun profileFile(reference: String) = File(cacheFile.parentFile, "learning-profiles/$reference.json")

    /**
     * 写完换成正式文件。不用 [AtomicFile]：它的 finishWrite 在改名失败时只写一行日志就返回，
     * 磁盘满、目录被占时调用方会以为已经存好了，下一轮又把内存当成已落盘。这里让失败直接抛出去。
     */
    private fun writeAtomically(target: File, bytes: ByteArray) {
        val pending = File.createTempFile("ngram-", ".tmp", target.parentFile)
        try {
            pending.outputStream().use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            java.nio.file.Files.move(pending.toPath(), target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    // ---- 学习数据二进制快照 ----

    /*
     * 快照只是缓存，JSON 永远是真相源：随时可以删，删了下次读 JSON 再重建，最多慢一次。
     *
     * 格式（大端，DataOutputStream）：
     *   int    标识 0x43594E47（"CYNG"）
     *   int    版本 [SNAPSHOT_VERSION]
     *   long   JSON 的修改时间（毫秒）
     *   long   JSON 的长度（字节）
     *   int    二元组条数 / int 三元组条数 / int 最近输入条数
     *   UTF    方案名
     *   int    联想条目数
     *   bool   有无方案引用（语料文件名，64 位十六进制）；有则再跟一个 UTF
     *   逐条内容：二元组两个词、三元组三个词、最近输入一个词、联想条目（前文、后文）；每条末尾一个 int 次数
     *   int    整词接续条数
     *   逐条整词接续：前文、后文；每条末尾一个 int 次数
     *
     * 版本 2 起带上整词接续表（「明天」→「开会」）；版本 1 的快照没有这一段，读到版本不符就改读 JSON。
     *
     * 读时逐项核对：标识、版本、JSON 的修改时间与长度、各段条数、词长、次数，以及文件是否正好读完。
     * 任何一处不对都当没有快照，改读 JSON。快照是缓存、JSON 才是真相源，单条坏了就丢掉整份缓存重建，
     * 逐条挑着用反而会把一份不完整的索引当成真的。
     */

    private class Snapshot(val data: PersonalLearningData, val profileReference: String?)

    private fun readSnapshot(): Snapshot? {
        if (!snapshotFile.isFile) return null
        // 没有 JSON 就没有真相源可比对，快照也没意义。
        val modified = cacheFile.lastModified()
        val length = cacheFile.length()
        if (modified <= 0L || length <= 0L) return null
        return runCatching {
            java.io.DataInputStream(java.io.BufferedInputStream(snapshotFile.inputStream(), 1 shl 16)).use { input ->
                require(input.readInt() == SNAPSHOT_MAGIC) { "快照标识不符" }
                require(input.readInt() == SNAPSHOT_VERSION) { "快照版本不符" }
                require(input.readLong() == modified) { "快照对应的学习文件修改时间不符" }
                require(input.readLong() == length) { "快照对应的学习文件长度不符" }
                val bigramCount = input.readInt()
                val trigramCount = input.readInt()
                val recentCount = input.readInt()
                val profileName = input.readUTF()
                val continuationCount = input.readInt()
                val reference = if (input.readBoolean()) input.readUTF() else null
                require(bigramCount in 0..PersonalLearningData.MAX_SEQUENCES &&
                    trigramCount in 0..PersonalLearningData.MAX_SEQUENCES &&
                    recentCount in 0..PersonalLearningData.MAX_SEQUENCES &&
                    continuationCount in 0..PersonalLearningData.MAX_PROFILE_ENTRIES) { "快照条数异常" }
                require(profileName.length <= 100) { "快照方案名异常" }
                require(reference == null || reference.matches(Regex("[a-f0-9]{64}"))) { "快照方案引用异常" }
                fun word(min: Int, max: Int) = input.readUTF().also { require(it.length in min..max) { "快照词长异常" } }
                fun times() = input.readInt().also { require(it >= 1) { "快照次数异常" } }
                fun sequences(size: Int, rows: Int) = List(rows) { LearnedSequence(List(size) { word(1, 2) }, times()) }
                val bigrams = sequences(2, bigramCount)
                val trigrams = sequences(3, trigramCount)
                val recent = List(recentCount) { word(1, 2) }
                val continuations = List(continuationCount) { PersonalContinuation(word(1, 8), word(1, 24), times()) }
                val phraseCount = input.readInt()
                require(phraseCount in 0..PersonalLearningData.PHRASES_HIGH_WATER) { "快照整词接续条数异常" }
                val phrases = List(phraseCount) { PersonalContinuation(word(1, 8), word(2, 8), times()) }
                require(input.read() == -1) { "快照结尾有多余内容" }
                Snapshot(PersonalLearningData(bigrams, trigrams, recent, profileName, continuations, phrases), reference)
            }
        }.onFailure { Log.w("UserNgramCache", "学习快照不可用，改读学习文件", it) }.getOrNull()
    }

    private fun writeSnapshot(data: PersonalLearningData, profileReference: String?) {
        check(cacheFile.isFile) { "学习文件不存在，不能写快照" }
        val modified = cacheFile.lastModified()
        val length = cacheFile.length()
        // 先删掉旧快照：原子性落地的方式是新建再改名，目标文件已存在时就只剩覆盖，
        // 而在文件系统不认覆盖改名的地方会安静地失败（旧快照留着，新数据没写进去）。
        // 快照是缓存，先删只会让进程在中途被杀时少一份缓存，下次读 JSON 重建。
        if (snapshotFile.exists() && !snapshotFile.delete()) Log.w("UserNgramCache", "旧学习快照没能删掉")
        val atomic = AtomicFile(snapshotFile)
        val stream = atomic.startWrite()
        try {
            val out = java.io.DataOutputStream(java.io.BufferedOutputStream(stream, 1 shl 16))
            out.writeInt(SNAPSHOT_MAGIC)
            out.writeInt(SNAPSHOT_VERSION)
            out.writeLong(modified)
            out.writeLong(length)
            out.writeInt(data.bigrams.size)
            out.writeInt(data.trigrams.size)
            out.writeInt(data.recentInputs.size)
            out.writeUTF(data.profileName)
            out.writeInt(data.continuations.size)
            out.writeBoolean(profileReference != null)
            if (profileReference != null) out.writeUTF(profileReference)
            data.bigrams.forEach { row -> row.tokens.forEach { out.writeUTF(it) }; out.writeInt(row.count) }
            data.trigrams.forEach { row -> row.tokens.forEach { out.writeUTF(it) }; out.writeInt(row.count) }
            data.recentInputs.forEach { out.writeUTF(it) }
            data.continuations.forEach { row -> out.writeUTF(row.context); out.writeUTF(row.text); out.writeInt(row.count) }
            out.writeInt(data.phrases.size)
            data.phrases.forEach { row -> out.writeUTF(row.context); out.writeUTF(row.text); out.writeInt(row.count) }
            out.flush()
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
    }

    /** 换方案后旧语料文件不再被引用（导入前快照自带完整语料），观察文件写成功后再删。 */
    private fun removeUnreferencedProfiles(current: String?) {
        File(cacheFile.parentFile, "learning-profiles").listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") && it.name != "$current.json" }
            ?.forEach { if (!it.delete()) Log.w("UserNgramCache", "Unable to remove old learning profile ${it.name}") }
    }
    suspend fun save() = save(PersonalLearningData::boundedForStorage)

    internal suspend fun save(bound: (PersonalLearningData) -> PersonalLearningData) {
        val caller = currentCoroutineContext()[Job]
        synchronized(stateLock) {
            if (pendingSave !== caller) pendingSave?.cancel()
            pendingSave = null
        }
        withContext(Dispatchers.IO) { fileMutex.withLock {
            check(loaded) { "学习数据尚未成功读取，不能覆盖保存" }
            val data = synchronized(stateLock) { dirty = false; snapshot() }
            try {
                val bounded = bound(data)
                // 裁剪期间仍能打字。只在内存未变时换回快照，新输入或清空操作已安排自己的保存。
                if (bounded !== data) synchronized(stateLock) {
                    if (!dirty) replaceInMemory(bounded)
                }
                write(bounded)
            } catch (error: Throwable) {
                synchronized(stateLock) { dirty = true }
                throw error
            }
        } }
    }
    /** [merge] 为 true 时按 [PersonalLearningData.mergedWith] 新增，否则整份替换。 */
    suspend fun importData(data: PersonalLearningData, merge: Boolean = false) = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            // Keep an exact recoverable pre-import snapshot. Validation happens before this method.
            val before = snapshot()
            File(cacheFile.parentFile, "user_learning_before_import.json").writeText(before.encode())
            val result = (if (merge) before.mergedWith(data) else data).withoutInvalidSequences()
            write(result)
            replaceInMemory(result)
        }
    }
    fun clear() { clearAndSave() }

    internal fun clearAndSave(): Job = synchronized(stateLock) {
        replaceInMemory(PersonalLearningData())
        dirty = true
        pendingSave?.cancel()
        saveScope.launch { save() }.also { pendingSave = it }
    }
    fun getCacheSize(): Int = synchronized(stateLock) { bigramTrie.size() + trigramTrie.size() }

    companion object {
        /** Longest a typed observation waits for its save while the keyboard stays open. */
        const val SAVE_DELAY_MS = 30_000L
        /** 学习数据快照的文件名：可以从 JSON 重建，不进备份。 */
        internal const val SNAPSHOT_FILE_NAME = "user_ngram_cache.bin"
        /** 快照格式版本：格式或字段变了就 +1，旧快照随之作废并按 JSON 重建。 */
        internal const val SNAPSHOT_VERSION = 2
        private const val SNAPSHOT_MAGIC = 0x43594E47
    }
}
