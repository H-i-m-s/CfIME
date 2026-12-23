package com.kingzcheung.xime.service

import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.exp
import kotlin.math.ln

/**
 * 局部改字双侧上下文回选学习（延后至最终上屏落盘）：
 *
 * 1. 改字阶段（[onSentenceEditApplied]）只在内存中记录待提交编辑，不立即落盘，也不立即写入联想反馈。
 *    若同一输入会话内对同一跨度连续改字（如 A -> B -> C），归并为净变更 A -> C；
 *    若最终改回原词（如 有 -> 又 -> 有），则抵消清零，净反馈为 0。
 * 2. 取消组合、清空或切换输入会话时调用 [discardSession] / [discardAll]，不留下任何学习残留。
 * 3. 仅在非无痕、非隐私场景下真正上屏且上屏文本包含对应上下文与改后词时（[onCommitted]），
 *    才触发延后的联想反馈并原子落盘到 `<rimeUserDir>/cyime_context_pairs.tsv`，供 C++ 重排层消费。
 * 4. 选择证据（`full:sel` / `dp:sel`）有两个来源：候选栏点了非首选词，或在中文联想里点了联想词。
 *    两者都只在内存里等（[Store.recordSelection]），随这次上屏由 [Store.takeConfirmedSelections] 确认落盘；
 *    上屏没被接受时由调用方按会话撤回（[Store.discardPendingSelections]）。
 */
internal object SentenceEditPairLearning {

    internal const val FILE_NAME = "cyime_context_pairs.tsv"
    internal const val HALF_LIFE_DAYS = 45.0
    internal const val HALF_LIFE_MS = HALF_LIFE_DAYS * 86_400_000.0
    internal const val MAX_CONTEXT_CHARS = 3
    internal const val MAX_WORD_CHARS = 4
    /** 选择证据只认 2 到 4 个汉字的词：单字候选不算“打词”，整句候选不是词（见 [Store.recordSelection]）。 */
    internal const val MIN_SELECTION_WORD_CHARS = 2
    internal const val MAX_ENTRIES = 2000
    internal const val BIAS_CAP_BOTH = 2.0
    internal const val BIAS_CAP_SINGLE = 0.6

    internal const val SCHEMA_FULL = "full"
    internal const val SCHEMA_DP = "dp"
    /** 选择证据的组名后缀（`full:sel` / `dp:sel`）：引擎只认 `full` / `dp`，新数据先写入不参与打分。 */
    internal const val SELECTION_GROUP_SUFFIX = ":sel"

    internal data class AssociationFeedbackPayload(
        val leftCommittedCtx: String,
        val sentenceBefore: String,
        val start: Int,
        val end: Int,
        val originalWord: String,
        val chosenWord: String,
        val sentenceAfter: String,
    )

    internal data class PendingEdit(
        val schemaGroup: String,
        val start: Int,
        val originalWord: String,
        val currentWord: String,
        val leftCtx: String,
        val rightCtx: String,
        val sentenceBeforeInitial: String,
        val currentSentence: String,
        val leftCommittedCtx: String,
    )

    /**
     * 一条待确认的选择证据：用户在候选栏没选首选词而选了这个词，或在中文联想里点了这个词；
     * 上文是上屏前光标前的字。只在内存里等，确认上屏时才与改字一起写入同一个文件（见 [Store.takeConfirmedSelections]）。
     */
    internal data class PendingSelection(
        val schemaGroup: String,
        val leftCtx: String,
        val firstWord: String,
        val chosenWord: String,
    ) {
        /**
         * 当成一条改字记录累加：两边只是同一个（上文，首选词，选中词）的分数，累积规则（衰减、选中一侧加一、
         * 同一会话只计一个会话数）完全用改字那条路。偏移与句子字段累加时不会读到，填占位值。
         */
        fun asPendingEdit(): PendingEdit = PendingEdit(
            schemaGroup = schemaGroup,
            start = 0,
            originalWord = firstWord,
            currentWord = chosenWord,
            leftCtx = leftCtx,
            rightCtx = "",
            sentenceBeforeInitial = "",
            currentSentence = "",
            leftCommittedCtx = "",
        )
    }

    internal data class PairRecord(
        val schemaGroup: String,
        val leftCtx: String,
        val rightCtx: String,
        val wordA: String,
        val wordB: String,
        val scoreA: Double,
        val scoreB: Double,
        val sessionsA: Int,
        val sessionsB: Int,
        val lastSessionA: Long,
        val lastSessionB: Long,
        val updatedAtMs: Long,
    )

    internal data class PairBiasResult(
        val bias: Double,
        val chosenScore: Double,
        val otherScore: Double,
        val chosenSessions: Int,
        val bothSidesMatched: Boolean,
    )

    internal fun schemaGroupFor(schemaId: String, glideLearningKey: String): String =
        if (glideLearningKey != "pinyin" || schemaId.contains("double_pinyin", ignoreCase = true)) {
            SCHEMA_DP
        } else {
            SCHEMA_FULL
        }

    /** 选择证据的组名：现有组名加后缀，与改字数据（`full` / `dp`）分开。 */
    internal fun selectionGroupFor(schemaGroup: String): String = schemaGroup + SELECTION_GROUP_SUFFIX

    internal class Store {
        private val lock = Any()
        private val pendingBySession = LinkedHashMap<Long, MutableList<PendingEdit>>()
        private val pendingSelectionsBySession = LinkedHashMap<Long, MutableList<PendingSelection>>()

        /**
         * 记一条选择证据（候选栏点了第 2 位及以后，或在中文联想里点了联想词）：只进内存，不碰磁盘。
         * 是否可记由调用方把关（候选位置、中文、2 到 4 个汉字、非无痕/内部输入框/密码框）；这里只挡会写出无用行的基本情形。
         */
        fun recordSelection(
            sessionId: Long,
            schemaGroup: String,
            leftCtx: String,
            firstWord: String,
            chosenWord: String,
        ) {
            if (leftCtx.isEmpty() || firstWord.isEmpty() || chosenWord.isEmpty()) return
            if (firstWord == chosenWord) return
            synchronized(lock) {
                if (pendingSelectionsBySession.size > 16 && !pendingSelectionsBySession.containsKey(sessionId)) {
                    val oldest = pendingSelectionsBySession.keys.firstOrNull()
                    if (oldest != null) pendingSelectionsBySession.remove(oldest)
                }
                pendingSelectionsBySession.getOrPut(sessionId) { mutableListOf() }
                    .add(PendingSelection(schemaGroup, leftCtx, firstWord, chosenWord))
            }
        }

        fun onSentenceEditApplied(
            sessionId: Long,
            schemaGroup: String,
            leftCommittedCtx: String,
            sentenceBefore: String,
            start: Int,
            end: Int,
            originalWord: String,
            chosenWord: String,
            sentenceAfter: String,
        ) {
            if (start < 0 || end <= start || end > sentenceBefore.length) return
            synchronized(lock) {
                // 只保留最近几个会话，避免异常中断未清理时内存累积。
                if (pendingBySession.size > 16 && !pendingBySession.containsKey(sessionId)) {
                    val oldest = pendingBySession.keys.firstOrNull()
                    if (oldest != null) pendingBySession.remove(oldest)
                }
                val list = pendingBySession.getOrPut(sessionId) { mutableListOf() }
                val deltaLen = chosenWord.length - (end - start)

                // 检查是否修改了已有的待提交跨度（例如 有 -> 又 -> 有，或 A -> B -> C）。
                val existingIdx = list.indexOfFirst {
                    it.currentSentence == sentenceBefore &&
                        it.start == start &&
                        it.start + it.currentWord.length == end
                }
                if (existingIdx >= 0) {
                    val prev = list[existingIdx]
                    if (chosenWord == prev.originalWord) {
                        // 净改回原词：抵消本条编辑，并同步更新同句其他待提交项的当前句文本与偏移。
                        list.removeAt(existingIdx)
                        updatePeerOffsetsAndContexts(list, start, end, deltaLen, sentenceAfter)
                        if (list.isEmpty()) pendingBySession.remove(sessionId)
                        return
                    }
                    val leftCtx = trailingHan(sentenceAfter.substring(0, start), MAX_CONTEXT_CHARS)
                    val rightCtx = leadingHan(sentenceAfter.substring(start + chosenWord.length), MAX_CONTEXT_CHARS)
                    list[existingIdx] = prev.copy(
                        currentWord = chosenWord,
                        leftCtx = leftCtx,
                        rightCtx = rightCtx,
                        currentSentence = sentenceAfter,
                    )
                    updatePeerOffsetsAndContexts(list, start, end, deltaLen, sentenceAfter, skipIdx = existingIdx)
                    return
                }

                // 如果不是基于同句连续编辑（例如用户重新打了另一句），清空旧的未提交项。
                if (list.isNotEmpty() && list.last().currentSentence != sentenceBefore) {
                    list.clear()
                }
                if (chosenWord == originalWord) return

                // 若与已有跨度部分重叠，丢弃被覆盖的旧跨度以避免上下文错位。
                list.removeAll { it.start < end && (it.start + it.currentWord.length) > start }
                updatePeerOffsetsAndContexts(list, start, end, deltaLen, sentenceAfter)

                val leftCtx = trailingHan(sentenceAfter.substring(0, start), MAX_CONTEXT_CHARS)
                val rightCtx = leadingHan(sentenceAfter.substring(start + chosenWord.length), MAX_CONTEXT_CHARS)
                list.add(
                    PendingEdit(
                        schemaGroup = schemaGroup,
                        start = start,
                        originalWord = originalWord,
                        currentWord = chosenWord,
                        leftCtx = leftCtx,
                        rightCtx = rightCtx,
                        sentenceBeforeInitial = sentenceBefore,
                        currentSentence = sentenceAfter,
                        leftCommittedCtx = leftCommittedCtx,
                    )
                )
            }
        }

        private fun updatePeerOffsetsAndContexts(
            list: MutableList<PendingEdit>,
            editStart: Int,
            editEnd: Int,
            deltaLen: Int,
            sentenceAfter: String,
            skipIdx: Int = -1,
        ) {
            for (i in list.indices) {
                if (i == skipIdx) continue
                val item = list[i]
                val newStart = if (item.start >= editEnd) item.start + deltaLen else item.start
                if (newStart < 0 || newStart + item.currentWord.length > sentenceAfter.length) continue
                val newLeft = trailingHan(sentenceAfter.substring(0, newStart), MAX_CONTEXT_CHARS)
                val newRight = leadingHan(sentenceAfter.substring(newStart + item.currentWord.length), MAX_CONTEXT_CHARS)
                list[i] = item.copy(
                    start = newStart,
                    leftCtx = newLeft,
                    rightCtx = newRight,
                    currentSentence = sentenceAfter,
                )
            }
        }

        fun discardSession(sessionId: Long) {
            synchronized(lock) {
                pendingBySession.remove(sessionId)
                pendingSelectionsBySession.remove(sessionId)
            }
        }

        /**
         * 撤掉该会话还没确认的选择证据（例如点了联想词但宿主没收下这次上屏，避免被下一次提交误认）；
         * 同会话的改字待确认项和其他会话都不动。
         */
        fun discardPendingSelections(sessionId: Long) {
            synchronized(lock) {
                pendingSelectionsBySession.remove(sessionId)
            }
        }

        fun discardAll() {
            synchronized(lock) {
                pendingBySession.clear()
                pendingSelectionsBySession.clear()
            }
        }

        fun pendingCount(sessionId: Long): Int = synchronized(lock) {
            pendingBySession[sessionId]?.size ?: 0
        }

        /**
         * 同步原子取出并筛选出与本次上屏文本匹配的待落盘编辑项（在提交线程调用，避免与后续清理竞态）。
         */
        fun takeConfirmedEdits(
            sessionId: Long,
            committedText: String,
            incognito: Boolean,
        ): List<PendingEdit> {
            val edits: List<PendingEdit> = synchronized(lock) {
                pendingBySession.remove(sessionId)?.toList() ?: emptyList()
            }
            if (edits.isEmpty() || incognito || committedText.isEmpty()) return emptyList()
            val confirmed = ArrayList<PendingEdit>(edits.size)
            for (edit in edits) {
                if (edit.currentWord == edit.originalWord) continue
                val needle = edit.leftCtx + edit.currentWord + edit.rightCtx
                if (needle.isEmpty() || !committedText.contains(needle)) continue
                confirmed.add(edit)
            }
            return confirmed
        }

        /**
         * 将 [takeConfirmedEdits] 取出的确认项写入联想反馈与 `cyime_context_pairs.tsv`（可在 IO 线程执行）。
         */
        fun persistConfirmedEdits(
            rimeUserDir: File,
            sessionId: Long,
            confirmed: List<PendingEdit>,
            nowMs: Long = System.currentTimeMillis(),
            onAssociationFeedback: ((AssociationFeedbackPayload) -> Unit)? = null,
        ): Int {
            if (confirmed.isEmpty()) return 0
            for (edit in confirmed) {
                onAssociationFeedback?.invoke(
                    AssociationFeedbackPayload(
                        leftCommittedCtx = edit.leftCommittedCtx,
                        sentenceBefore = edit.sentenceBeforeInitial,
                        start = edit.start,
                        end = edit.start + edit.originalWord.length,
                        originalWord = edit.originalWord,
                        chosenWord = edit.currentWord,
                        sentenceAfter = edit.currentSentence,
                    )
                )
            }
            val persistable = confirmed.filter { isPersistablePair(it) }
            if (persistable.isEmpty()) return 0
            val file = File(rimeUserDir, FILE_NAME)
            synchronized(lock) {
                val records = loadRecordsLocked(file)
                for (edit in persistable) {
                    applyConfirmedEditLocked(records, edit, sessionId, nowMs)
                }
                pruneRecordsLocked(records, nowMs)
                saveRecordsLocked(file, records)
            }
            return persistable.size
        }

        /**
         * 仅在真正上屏且确认上屏文本包含改后上下文时才落盘并回调延后的联想反馈。
         * 返回本次真正确认落盘的改字条数。
         */
        fun onCommitted(
            rimeUserDir: File,
            sessionId: Long,
            committedText: String,
            incognito: Boolean,
            nowMs: Long = System.currentTimeMillis(),
            onAssociationFeedback: ((AssociationFeedbackPayload) -> Unit)? = null,
        ): Int {
            val confirmed = takeConfirmedEdits(sessionId, committedText, incognito)
            return persistConfirmedEdits(rimeUserDir, sessionId, confirmed, nowMs, onAssociationFeedback)
        }

        /**
         * 同步取出并筛选出这次上屏确认了的选择证据（与 [takeConfirmedEdits] 同时机、同语义）：无论能不能确认，
         * 待确认的都已从内存取走，旧项不会被下一次上屏误认。确认标准是上屏文本里确实有这个选中的词。
         */
        fun takeConfirmedSelections(
            sessionId: Long,
            committedText: String,
            incognito: Boolean,
        ): List<PendingSelection> {
            val selections: List<PendingSelection> = synchronized(lock) {
                pendingSelectionsBySession.remove(sessionId)?.toList() ?: emptyList()
            }
            if (selections.isEmpty() || incognito || committedText.isEmpty()) return emptyList()
            return selections.filter { committedText.contains(it.chosenWord) }
        }

        /**
         * 把 [takeConfirmedSelections] 取出的确认项写入 `cyime_context_pairs.tsv`（可在 IO 线程执行）：
         * 读、累加、剪枝、原子落盘都与改字那条同一份实现，只是组名带 `:sel` 后缀，引擎不读。
         */
        fun persistConfirmedSelections(
            rimeUserDir: File,
            sessionId: Long,
            confirmed: List<PendingSelection>,
            nowMs: Long = System.currentTimeMillis(),
        ): Int {
            if (confirmed.isEmpty()) return 0
            val persistable = confirmed.filter { isPersistablePair(it.asPendingEdit()) }
            if (persistable.isEmpty()) return 0
            val file = File(rimeUserDir, FILE_NAME)
            synchronized(lock) {
                val records = loadRecordsLocked(file)
                for (selection in persistable) {
                    applyConfirmedEditLocked(records, selection.asPendingEdit(), sessionId, nowMs)
                }
                pruneRecordsLocked(records, nowMs)
                saveRecordsLocked(file, records)
            }
            return persistable.size
        }

        fun loadRecords(rimeUserDir: File): List<PairRecord> = synchronized(lock) {
            loadRecordsLocked(File(rimeUserDir, FILE_NAME)).values.toList()
        }

        private data class PairKey(
            val schemaGroup: String,
            val leftCtx: String,
            val rightCtx: String,
            val wordA: String,
            val wordB: String,
        )

        private fun isPersistablePair(edit: PendingEdit): Boolean {
            if (edit.leftCtx.isEmpty() && edit.rightCtx.isEmpty()) return false
            if (edit.originalWord.isEmpty() || edit.currentWord.isEmpty()) return false
            if (edit.originalWord == edit.currentWord) return false
            val origHan = countHanIfPureHan(edit.originalWord)
            val currHan = countHanIfPureHan(edit.currentWord)
            if (origHan !in 1..MAX_WORD_CHARS || currHan !in 1..MAX_WORD_CHARS) return false
            return true
        }

        private fun applyConfirmedEditLocked(
            records: LinkedHashMap<PairKey, PairRecord>,
            edit: PendingEdit,
            sessionId: Long,
            nowMs: Long,
        ) {
            val orig = edit.originalWord
            val chosen = edit.currentWord
            val chosenIsA = compareUtf8(chosen, orig) < 0
            val wordA = if (chosenIsA) chosen else orig
            val wordB = if (chosenIsA) orig else chosen
            val key = PairKey(edit.schemaGroup, edit.leftCtx, edit.rightCtx, wordA, wordB)

            val prev = records[key]
            val decayedA: Double
            val decayedB: Double
            var sessionsA: Int
            var sessionsB: Int
            var lastSessionA: Long
            var lastSessionB: Long
            if (prev != null) {
                val decay = decayFactor(nowMs - prev.updatedAtMs)
                decayedA = prev.scoreA * decay
                decayedB = prev.scoreB * decay
                sessionsA = prev.sessionsA
                sessionsB = prev.sessionsB
                lastSessionA = prev.lastSessionA
                lastSessionB = prev.lastSessionB
            } else {
                decayedA = 0.0
                decayedB = 0.0
                sessionsA = 0
                sessionsB = 0
                lastSessionA = Long.MIN_VALUE
                lastSessionB = Long.MIN_VALUE
            }

            val nextScoreA: Double
            val nextScoreB: Double
            if (chosenIsA) {
                nextScoreA = decayedA + 1.0
                nextScoreB = decayedB
                if (lastSessionA != sessionId) {
                    sessionsA += 1
                    lastSessionA = sessionId
                }
            } else {
                nextScoreA = decayedA
                nextScoreB = decayedB + 1.0
                if (lastSessionB != sessionId) {
                    sessionsB += 1
                    lastSessionB = sessionId
                }
            }

            records[key] = PairRecord(
                schemaGroup = edit.schemaGroup,
                leftCtx = edit.leftCtx,
                rightCtx = edit.rightCtx,
                wordA = wordA,
                wordB = wordB,
                scoreA = nextScoreA,
                scoreB = nextScoreB,
                sessionsA = sessionsA,
                sessionsB = sessionsB,
                lastSessionA = lastSessionA,
                lastSessionB = lastSessionB,
                updatedAtMs = nowMs,
            )
        }

        private fun pruneRecordsLocked(records: LinkedHashMap<PairKey, PairRecord>, nowMs: Long) {
            if (records.size <= MAX_ENTRIES) return
            val sorted = records.entries.sortedBy { (_, rec) ->
                val d = decayFactor(nowMs - rec.updatedAtMs)
                (rec.scoreA + rec.scoreB) * d
            }
            val drop = records.size - MAX_ENTRIES
            for (i in 0 until drop) {
                records.remove(sorted[i].key)
            }
        }

        @Synchronized
        fun forgetWord(rimeUserDir: File, word: String): Boolean {
            val target = word.trim()
            if (target.isEmpty()) return false
            val file = File(rimeUserDir, FILE_NAME)
            if (!file.isFile) return false
            val records = loadRecordsLocked(file)
            val before = records.size
            val iter = records.entries.iterator()
            while (iter.hasNext()) {
                val rec = iter.next().value
                if (rec.wordA == target || rec.wordB == target) {
                    iter.remove()
                }
            }
            if (records.size == before) return false
            saveRecordsLocked(file, records)
            return true
        }

        private fun loadRecordsLocked(file: File): LinkedHashMap<PairKey, PairRecord> {
            val out = LinkedHashMap<PairKey, PairRecord>()
            if (!file.isFile) return out
            runCatching {
                file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                    for (raw in lines) {
                        val line = raw.trimEnd('\r', '\n')
                        if (line.isEmpty() || line.startsWith("#")) continue
                        val parts = line.split('\t')
                        if (parts.size < 10) continue
                        val schemaGroup = parts[0]
                        val leftCtx = parts[1]
                        val rightCtx = parts[2]
                        val wordA = parts[3]
                        val wordB = parts[4]
                        val scoreA = parts[5].toDoubleOrNull() ?: continue
                        val scoreB = parts[6].toDoubleOrNull() ?: continue
                        val sessionsA = parts[7].toIntOrNull() ?: continue
                        val sessionsB = parts[8].toIntOrNull() ?: continue
                        val updatedAtMs = parts[9].toLongOrNull() ?: continue
                        val lastSessionA = parts.getOrNull(10)?.toLongOrNull() ?: Long.MIN_VALUE
                        val lastSessionB = parts.getOrNull(11)?.toLongOrNull() ?: Long.MIN_VALUE
                        if (wordA.isEmpty() || wordB.isEmpty() || wordA == wordB) continue
                        val key = PairKey(schemaGroup, leftCtx, rightCtx, wordA, wordB)
                        out[key] = PairRecord(
                            schemaGroup = schemaGroup,
                            leftCtx = leftCtx,
                            rightCtx = rightCtx,
                            wordA = wordA,
                            wordB = wordB,
                            scoreA = scoreA,
                            scoreB = scoreB,
                            sessionsA = sessionsA,
                            sessionsB = sessionsB,
                            lastSessionA = lastSessionA,
                            lastSessionB = lastSessionB,
                            updatedAtMs = updatedAtMs,
                        )
                    }
                }
            }
            return out
        }

        private fun saveRecordsLocked(file: File, records: LinkedHashMap<PairKey, PairRecord>) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                    writer.write("#v1\tschema\tleft\tright\tword_a\tword_b\tscore_a\tscore_b\tsess_a\tsess_b\tupdated_ms\tlast_sess_a\tlast_sess_b\n")
                    for (rec in records.values) {
                        writer.write(
                            buildString {
                                append(rec.schemaGroup).append('\t')
                                append(rec.leftCtx).append('\t')
                                append(rec.rightCtx).append('\t')
                                append(rec.wordA).append('\t')
                                append(rec.wordB).append('\t')
                                append("%.6f".format(java.util.Locale.US, rec.scoreA)).append('\t')
                                append("%.6f".format(java.util.Locale.US, rec.scoreB)).append('\t')
                                append(rec.sessionsA).append('\t')
                                append(rec.sessionsB).append('\t')
                                append(rec.updatedAtMs).append('\t')
                                append(rec.lastSessionA).append('\t')
                                append(rec.lastSessionB).append('\n')
                            }
                        )
                    }
                }
                try {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: Exception) {
                    try {
                        java.nio.file.Files.move(
                            tmp.toPath(),
                            file.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        )
                    } catch (_: Exception) {
                        tmp.delete()
                    }
                }
            }
        }
    }

    private val defaultStore = Store()

    fun onSentenceEditApplied(
        sessionId: Long,
        schemaGroup: String,
        leftCommittedCtx: String,
        sentenceBefore: String,
        start: Int,
        end: Int,
        originalWord: String,
        chosenWord: String,
        sentenceAfter: String,
    ) = defaultStore.onSentenceEditApplied(
        sessionId = sessionId,
        schemaGroup = schemaGroup,
        leftCommittedCtx = leftCommittedCtx,
        sentenceBefore = sentenceBefore,
        start = start,
        end = end,
        originalWord = originalWord,
        chosenWord = chosenWord,
        sentenceAfter = sentenceAfter,
    )

    fun discardSession(sessionId: Long) = defaultStore.discardSession(sessionId)

    fun discardAll() = defaultStore.discardAll()

    /** 撤掉刚记下、还没确认的选择证据（候选栏点选与中文联想点选共用）；改字待确认项不动。 */
    fun discardPendingSelections(sessionId: Long) = defaultStore.discardPendingSelections(sessionId)

    /**
     * 记一条待确认的选择证据：候选栏选了非首选词，或中文联想里点了联想词，都走这里；
     * 只进内存，随这次上屏的确认一起落盘。
     */
    fun recordSelection(
        sessionId: Long,
        schemaGroup: String,
        leftCtx: String,
        firstWord: String,
        chosenWord: String,
    ) = defaultStore.recordSelection(sessionId, schemaGroup, leftCtx, firstWord, chosenWord)

    fun takeConfirmedSelections(
        sessionId: Long,
        committedText: String,
        incognito: Boolean,
    ): List<PendingSelection> = defaultStore.takeConfirmedSelections(sessionId, committedText, incognito)

    fun persistConfirmedSelections(
        rimeUserDir: File,
        sessionId: Long,
        confirmed: List<PendingSelection>,
        nowMs: Long = System.currentTimeMillis(),
    ): Int = defaultStore.persistConfirmedSelections(rimeUserDir, sessionId, confirmed, nowMs)

    fun forgetWord(rimeUserDir: File, word: String): Boolean =
        defaultStore.forgetWord(rimeUserDir, word)

    /**
     * 文件里选择证据（`:sel` 组）的行数，供设置页显示「已学搭配」：只数字段，不建记录。文件不存在或读不了返回 null。
     * 可能正在被原子替换，读到旧文件或新文件都是完整的一份。放 IO 线程调。
     */
    fun selectionRowCount(rimeUserDir: File): Int? {
        val file = File(rimeUserDir, FILE_NAME)
        if (!file.isFile) return null
        return runCatching {
            file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                var count = 0
                for (raw in lines) {
                    val line = raw.trimEnd('\r', '\n')
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val at = line.indexOf('\t')
                    // 第一列是组名：`:sel` 结尾的是选择证据，改字行是 full / dp。
                    if (at > 0 && line.substring(0, at).endsWith(SELECTION_GROUP_SUFFIX)) count++
                }
                count
            }
        }.getOrNull()
    }

    fun takeConfirmedEdits(
        sessionId: Long,
        committedText: String,
        incognito: Boolean,
    ): List<PendingEdit> = defaultStore.takeConfirmedEdits(sessionId, committedText, incognito)

    fun persistConfirmedEdits(
        rimeUserDir: File,
        sessionId: Long,
        confirmed: List<PendingEdit>,
        nowMs: Long = System.currentTimeMillis(),
        onAssociationFeedback: ((AssociationFeedbackPayload) -> Unit)? = null,
    ): Int = defaultStore.persistConfirmedEdits(
        rimeUserDir = rimeUserDir,
        sessionId = sessionId,
        confirmed = confirmed,
        nowMs = nowMs,
        onAssociationFeedback = onAssociationFeedback,
    )

    fun onCommitted(
        rimeUserDir: File,
        sessionId: Long,
        committedText: String,
        incognito: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        onAssociationFeedback: ((AssociationFeedbackPayload) -> Unit)? = null,
    ): Int = defaultStore.onCommitted(
        rimeUserDir = rimeUserDir,
        sessionId = sessionId,
        committedText = committedText,
        incognito = incognito,
        nowMs = nowMs,
        onAssociationFeedback = onAssociationFeedback,
    )

    /**
     * 与 C++ `PersonalContextPairStore::LookupPairBias` 同构的查询评估函数（便于单测直接验证规则）：
     * - 两侧上下文均非空且同时匹配：全量偏置 `clip(ln((1 + n_chosen)/(1 + n_other)), -2.0, +2.0)`，优先于单侧。
     * - 仅当记录本身另一侧为空时才允许单侧命中，且偏置封顶 `±0.6`；
     *   记录中非空的右侧上下文（例如 `我们|{在,再}|试试`）绝不会命中不同右侧上下文（例如 `我们在这里`）。
     */
    internal fun evaluatePairBias(
        records: List<PairRecord>,
        schemaGroup: String,
        queryLeft: String,
        queryRight: String,
        candidateWord: String,
        baselineWord: String,
        nowMs: Long,
    ): PairBiasResult {
        if (candidateWord == baselineWord || candidateWord.isEmpty() || baselineWord.isEmpty()) {
            return PairBiasResult(0.0, 0.0, 0.0, 0, false)
        }
        val candIsA = compareUtf8(candidateWord, baselineWord) < 0
        val wordA = if (candIsA) candidateWord else baselineWord
        val wordB = if (candIsA) baselineWord else candidateWord

        var bestBoth: PairBiasResult? = null
        var bestBothCtxLen = -1
        var bestSingle: PairBiasResult? = null
        var bestSingleCtxLen = -1

        for (rec in records) {
            if (rec.schemaGroup != schemaGroup || rec.wordA != wordA || rec.wordB != wordB) continue
            val hasLeft = rec.leftCtx.isNotEmpty()
            val hasRight = rec.rightCtx.isNotEmpty()
            if (!hasLeft && !hasRight) continue

            val leftOk = if (hasLeft) queryLeft.endsWith(rec.leftCtx) else true
            val rightOk = if (hasRight) queryRight.startsWith(rec.rightCtx) else true
            // 严格守卫：只要记录存了左或右上下文，该侧就必须匹配！
            if (!leftOk || !rightOk) continue

            val decay = decayFactor(nowMs - rec.updatedAtMs)
            val nA = rec.scoreA * decay
            val nB = rec.scoreB * decay
            val nCand = if (candIsA) nA else nB
            val nBase = if (candIsA) nB else nA
            val sessCand = if (candIsA) rec.sessionsA else rec.sessionsB
            val rawBias = ln((1.0 + nCand) / (1.0 + nBase))
            val ctxLen = rec.leftCtx.length + rec.rightCtx.length

            if (hasLeft && hasRight) {
                val capped = rawBias.coerceIn(-BIAS_CAP_BOTH, BIAS_CAP_BOTH)
                if (ctxLen > bestBothCtxLen) {
                    bestBothCtxLen = ctxLen
                    bestBoth = PairBiasResult(capped, nCand, nBase, sessCand, bothSidesMatched = true)
                }
            } else {
                val capped = rawBias.coerceIn(-BIAS_CAP_SINGLE, BIAS_CAP_SINGLE)
                if (ctxLen > bestSingleCtxLen) {
                    bestSingleCtxLen = ctxLen
                    bestSingle = PairBiasResult(capped, nCand, nBase, sessCand, bothSidesMatched = false)
                }
            }
        }
        return bestBoth ?: bestSingle ?: PairBiasResult(0.0, 0.0, 0.0, 0, false)
    }

    internal fun decayFactor(ageMs: Long): Double {
        if (ageMs <= 0L) return 1.0
        return exp(-ln(2.0) * (ageMs.toDouble() / HALF_LIFE_MS))
    }

    internal fun isHanChar(ch: Char): Boolean {
        val cp = ch.code
        return (cp in 0x4E00..0x9FFF) || (cp in 0x3400..0x4DBF)
    }

    internal fun countHanIfPureHan(text: String): Int {
        if (text.isEmpty()) return 0
        for (ch in text) {
            if (!isHanChar(ch)) return 0
        }
        return text.length
    }

    internal fun trailingHan(text: String, maxChars: Int): String {
        if (text.isEmpty() || maxChars <= 0) return ""
        var i = text.length
        var count = 0
        while (i > 0 && count < maxChars && isHanChar(text[i - 1])) {
            i--
            count++
        }
        return text.substring(i)
    }

    internal fun leadingHan(text: String, maxChars: Int): String {
        if (text.isEmpty() || maxChars <= 0) return ""
        var i = 0
        while (i < text.length && i < maxChars && isHanChar(text[i])) {
            i++
        }
        return text.substring(0, i)
    }

    internal fun compareUtf8(a: String, b: String): Int {
        val ba = a.toByteArray(StandardCharsets.UTF_8)
        val bb = b.toByteArray(StandardCharsets.UTF_8)
        val n = minOf(ba.size, bb.size)
        for (i in 0 until n) {
            val ua = ba[i].toInt() and 0xFF
            val ub = bb[i].toInt() and 0xFF
            if (ua != ub) return ua - ub
        }
        return ba.size - bb.size
    }
}
