package com.kingzcheung.xime.service

import android.view.inputmethod.InputConnection
import android.view.inputmethod.ExtractedTextRequest

/** 工具栏语音实时上屏；只修订仍在光标前、内容完全匹配的本句尾部。 */
internal class StreamingVoiceText {
    private var previousResult = ""
    private var visibleTail = ""
    private var retainedDroppedPrefix = ""
    private var frozenPrefix = ""
    private var ownedCursor: Int? = null
    private var caretDetached = false

    /** 最近一次写完后光标该在的位置；没写过、读不到或用户动过光标时为 null。 */
    val writeEnd: Int? get() = ownedCursor

    /** 本句听写中用户是否已主动将光标移离写入终点。 */
    val isCaretDetached: Boolean get() = caretDetached

    /** 当前已确认写入输入框且受本段所有权保护的尾文。 */
    val confirmedTail: String get() = visibleTail

    /** 包含被引擎回吐丢弃但仍保留在输入框内的前句前缀的完整已确认听写段（供安全撤销核对）。 */
    val totalConfirmedText: String get() = retainedDroppedPrefix + visibleTail

    fun reset() {
        previousResult = ""
        visibleTail = ""
        retainedDroppedPrefix = ""
        frozenPrefix = ""
        ownedCursor = null
        caretDetached = false
    }

    /** 写入的框换了：已显示的字留在原来的框，之后只把新识别出的增量写进新框。 */
    fun detach() {
        frozenPrefix = previousResult
        visibleTail = ""
        retainedDroppedPrefix = ""
        ownedCursor = null
        caretDetached = false
    }

    /** 听写期间用户通过键盘主动提交文字后冻结当前已识别前缀，后续识别仅追加在其后，不再回删刚提交的词。 */
    fun freezeCurrent() {
        frozenPrefix = previousResult
        visibleTail = ""
        retainedDroppedPrefix = ""
        ownedCursor = null
        caretDetached = false
    }

    /** 预判本次更新相对冻结前缀实际要写入的新片段（供首字智能标点回改判断，不修改状态）。 */
    fun previewIncomingSegment(text: String): String {
        if (caretDetached) return ""
        val next = when {
            frozenPrefix.isEmpty() -> text
            text.startsWith(frozenPrefix) -> text.removePrefix(frozenPrefix)
            else -> {
                val alignedCut = alignRevisedPrefixCut(frozenPrefix, text)
                if (alignedCut in 1 until text.length) text.substring(alignedCut) else ""
            }
        }
        return if (visibleTail.isEmpty()) next
        else if (next.startsWith(visibleTail)) next.removePrefix(visibleTail)
        else next
    }

    fun update(ic: InputConnection, text: String): VoiceWriteOutcome {
        val liveIc = (ic as? TrackedInputConnection)?.base ?: ic
        val extracted = liveIc.getExtractedText(ExtractedTextRequest(), 0)
        val cursor = extracted?.takeIf { it.startOffset >= 0 && it.selectionEnd >= 0 }
            ?.let { it.startOffset + it.selectionEnd }
        val selection = liveIc.getSelectedText(0)
        val hasExtractedSelection = extracted != null &&
            extracted.selectionStart >= 0 &&
            extracted.selectionEnd >= 0 &&
            extracted.selectionStart != extracted.selectionEnd
        if (!selection.isNullOrEmpty() || hasExtractedSelection) {
            // 用户主动选区期间不能用识别结果覆盖选中文字（即使 getSelectedText 返回 null 亦以 ExtractedText 选区为准）。
            frozenPrefix = text
            ownedCursor = null
            retainedDroppedPrefix = ""
            visibleTail = ""
            previousResult = text
            return VoiceWriteOutcome.SKIPPED
        }
        if (caretDetached) {
            // 本句听写已因用户主动移走光标而脱离，不再把当前半句残尾塞进新光标处；
            // 下一句开始（reset 后）才会从新光标位完整起写。
            frozenPrefix = text
            previousResult = text
            ownedCursor = null
            retainedDroppedPrefix = ""
            visibleTail = ""
            return VoiceWriteOutcome.SKIPPED
        }
        var ownershipLost = false
        if (visibleTail.isNotEmpty()) {
            // 直读真实宿主连接核验尾文，绕过本地 EditorTextMemory 缓存；
            // 用户在整句未出完时主动移走光标：前半句保留原地，立刻脱离本句残尾，不再把半句话插进新光标处。
            val tailMatches = liveIc.getTextBeforeCursor(visibleTail.length, 0)?.toString() == visibleTail
            val cursorMoved = ownedCursor != null && cursor != null && cursor != ownedCursor
            if (cursorMoved) {
                caretDetached = true
                frozenPrefix = text
                previousResult = text
                ownedCursor = null
                retainedDroppedPrefix = ""
                visibleTail = ""
                return VoiceWriteOutcome.SKIPPED
            }
            if (!tailMatches) {
                ownershipLost = true
                frozenPrefix = previousResult
                ownedCursor = null
                retainedDroppedPrefix = ""
                visibleTail = ""
            }
        }
        val next = when {
            frozenPrefix.isEmpty() -> text
            text.startsWith(frozenPrefix) -> text.removePrefix(frozenPrefix)
            else -> {
                // 二遍精修修订了 frozenPrefix 中的个别字/标点，且新文本更长：按前缀长度切出真正新增的尾部，不吞掉新说的话。
                val alignedCut = alignRevisedPrefixCut(frozenPrefix, text)
                if (alignedCut in 1 until text.length) {
                    frozenPrefix = text.substring(0, alignedCut)
                    text.substring(alignedCut)
                } else {
                    frozenPrefix = text
                    previousResult = text
                    retainedDroppedPrefix = ""
                    visibleTail = ""
                    ownedCursor = null
                    return VoiceWriteOutcome.SKIPPED
                }
            }
        }
        val outcome = if (next != visibleTail) {
            // 停顿后多句合并再被引擎/定稿回吐为仅剩后句时，检测被丢弃的前句前缀并保留在输入框里，绝不误删前句。
            val droppedPrefixEnd = findDroppedLeadingPrefixEnd(visibleTail, next)
            if (droppedPrefixEnd > 0) {
                val droppedPrefix = visibleTail.substring(0, droppedPrefixEnd)
                val keptTail = visibleTail.substring(droppedPrefixEnd)
                val cleanNext = if (visibleTail[droppedPrefixEnd - 1] in LEADING_PUNCT) {
                    next.trimStart(*LEADING_PUNCT)
                } else {
                    next
                }
                val editOutcome = applyIncrementalEdit(ic, cursor, keptTail, cleanNext)
                if (editOutcome != VoiceWriteOutcome.REJECTED) {
                    retainedDroppedPrefix += droppedPrefix
                }
                editOutcome
            } else {
                applyIncrementalEdit(ic, cursor, visibleTail, next)
            }
        } else if (ownershipLost) {
            // 宿主已改写或移走光标导致所有权丢失且无新文本可写：返回 SKIPPED 撤销旧回执，防止误发非语音正文。
            VoiceWriteOutcome.SKIPPED
        } else {
            VoiceWriteOutcome.NONE
        }
        if (outcome != VoiceWriteOutcome.REJECTED) {
            previousResult = text
        }
        return outcome
    }

    private fun applyIncrementalEdit(ic: InputConnection, cursor: Int?, oldTail: String, newTail: String): VoiceWriteOutcome {
        if (newTail != oldTail) {
            val common = commonPrefixLen(oldTail, newTail)
            val deleteLen = oldTail.length - common
            val added = newTail.substring(common)
            var deleteOk = true
            var commitOk = true
            ic.beginBatchEdit()
            try {
                ic.finishComposingText()
                if (deleteLen > 0) deleteOk = ic.deleteSurroundingText(deleteLen, 0)
                if (deleteOk && added.isNotEmpty()) commitOk = ic.commitText(added, 1)
            } finally { ic.endBatchEdit() }
            if (!deleteOk) {
                // 删除失败：旧尾文仍在输入框内，不推进 visibleTail / ownedCursor。
                return VoiceWriteOutcome.REJECTED
            }
            if (!commitOk) {
                // 删除成功但新尾文拒写：仅将已确认尾文收束到实际保留的公共前缀。
                visibleTail = oldTail.substring(0, common)
                ownedCursor = cursor?.let { it - deleteLen }
                return VoiceWriteOutcome.REJECTED
            }
            ownedCursor = cursor?.let { it + newTail.length - oldTail.length }
            visibleTail = newTail
            return if (newTail.isNotBlank()) VoiceWriteOutcome.LOCAL_ACCEPTED else VoiceWriteOutcome.NONE
        } else {
            ownedCursor = cursor
            visibleTail = newTail
            return VoiceWriteOutcome.NONE
        }
    }

    companion object {
        private val LEADING_PUNCT = charArrayOf(' ', '\t', '，', '。', '、', '；', '：', '？', '！', ',', '.', ';', ':', '?', '!')

        private fun commonPrefixLen(a: String, b: String): Int {
            val limit = minOf(a.length, b.length)
            var i = 0
            while (i < limit && a[i] == b[i]) i++
            return i
        }

        private fun isSpokenUnit(c: Char): Boolean = c.isLetterOrDigit()

        /**
         * 当 ASR 二遍精修微调了已冻结前缀（[frozen]）里的个别字或标点，同时尾部又新增了新话时，
         * 在 [text] 中定位修订后前缀的结束下标，让新增尾部照常增量上屏而不是整包丢弃。
         */
        internal fun alignRevisedPrefixCut(frozen: String, text: String): Int {
            if (frozen.length < 2 || text.length <= frozen.length) return 0
            val probeLen = minOf(frozen.length, text.length)
            val frozenUnits = frozen.filter(::isSpokenUnit)
            val textHeadUnits = text.substring(0, probeLen).filter(::isSpokenUnit)
            if (frozenUnits.isEmpty() || textHeadUnits.isEmpty()) return 0
            var shared = 0
            val textCharCounts = HashMap<Char, Int>()
            for (c in textHeadUnits) textCharCounts[c] = (textCharCounts[c] ?: 0) + 1
            for (c in frozenUnits) {
                val left = textCharCounts[c] ?: 0
                if (left > 0) {
                    shared++
                    textCharCounts[c] = left - 1
                }
            }
            // 至少一半有效字仍与旧前缀一致，才认为是旧前缀微调 + 尾部新增。
            if (shared * 2 < frozenUnits.length) return 0
            var cut = probeLen
            while (cut < text.length && text[cut] in LEADING_PUNCT) cut++
            return if (cut < text.length) cut else 0
        }

        /**
         * 判断 [next] 是否丢失了 [visibleTail] 开头已识别的前句、只保留了后半句（如 "第一句，第二句" -> "第二句" 或 "第二句吧"）。
         * 若命中，返回应保留在输入框中的前句结尾下标（> 0）；普通纠错/增补返回 0。
         */
        internal fun findDroppedLeadingPrefixEnd(visibleTail: String, next: String): Int {
            if (visibleTail.length < 4 || next.length < 2) return 0
            // 开头已有公共有效字时属于正常修订，不视作丢前句。
            val headCommon = commonPrefixLen(visibleTail, next)
            if (visibleTail.substring(0, headCommon).count(::isSpokenUnit) >= 2) return 0

            val nextLeading = next.trimStart(' ', '\t', '，', '。', '、', '；', '：', '？', '！', ',', '.', ';', ':', '?', '!')
            if (nextLeading.length < 2) return 0

            var bestIdx = 0
            var bestMatchUnits = 0
            var prefixSpokenUnits = 0
            for (i in 0 until visibleTail.length) {
                if (i >= 2 && prefixSpokenUnits >= 2) {
                    val suffix = visibleTail.substring(i)
                    val suffixSpokenTotal = suffix.count(::isSpokenUnit)
                    if (suffixSpokenTotal >= 2) {
                        val common = commonPrefixLen(suffix, nextLeading)
                        val matchUnits = suffix.substring(0, common).count(::isSpokenUnit)
                        val strongMatch = matchUnits >= 3 || (matchUnits >= 2 && matchUnits * 2 >= suffixSpokenTotal)
                        if (strongMatch && matchUnits > bestMatchUnits) {
                            bestMatchUnits = matchUnits
                            bestIdx = i
                        }
                    }
                }
                if (isSpokenUnit(visibleTail[i])) prefixSpokenUnits++
            }
            return bestIdx
        }
    }
}
