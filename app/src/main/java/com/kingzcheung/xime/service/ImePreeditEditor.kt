package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.PinyinEditBuffer
import com.kingzcheung.xime.rime.codeLetterCount
import com.kingzcheung.xime.rime.codeLettersBefore
import com.kingzcheung.xime.rime.editOffset
import com.kingzcheung.xime.rime.manualBreaksIn
import com.kingzcheung.xime.rime.PinyinEditSession
import com.kingzcheung.xime.rime.PinyinEditDisplay
import com.kingzcheung.xime.rime.PreeditEditorText
import com.kingzcheung.xime.rime.shiftedUserBoundaries
import com.kingzcheung.xime.rime.userBoundaryCode
import com.kingzcheung.xime.rime.userBoundaryShiftPoint
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** No InputConnection writes: only the unconfirmed Rime code can be edited. */
internal class ImePreeditEditor(private val service: XimeInputMethodService) {
    private val multiTap = com.kingzcheung.xime.rime.PinyinMultiTap()
    private var liveOwner: PinyinEditSession? = null
    private var liveSession: PinyinEditSession? = null

    private fun enqueue(schema: String, block: suspend () -> Unit) {
        val t9Queue = if (isT9Schema(schema)) service.keyboardCallbacks?.onT9RunLiteralInput else null
        if (t9Queue != null) t9Queue(block) else service.keyRouter.postRimeJob { block() }
    }

    /** 26 键字母双拼且开着「显示全拼」：编码中间显示带自动空格和手动分词号的双拼键串。 */
    private fun showsDoublePinyinKeys(schemaId: String, t9: Boolean): Boolean {
        if (t9) return false
        val profile = com.kingzcheung.xime.settings.InputProfiles.describe(schemaId)
        return profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN &&
            com.kingzcheung.xime.settings.LayoutTraits.of(profile.layout).oneKeyPerLetter &&
            com.kingzcheung.xime.settings.CustomKeyboardLayouts.forSchema(schemaId)?.mergedGroups.isNullOrEmpty() &&
            !service.rimeEngine.doublePinyinKeysPreedit
    }

    fun open(initialLetters: Int? = null, reply: (PinyinEditSession?) -> Unit) {
        val state = service.uiState.value
        if (state.isAsciiMode || !PinyinEditBuffer.supports(state.currentSchemaId)) { reply(null); return }
        enqueue(state.currentSchemaId) {
            // Drain a preceding nine-key UI snapshot before reading its protected partial segments.
            withContext(Dispatchers.Main) { Unit }
            if (service.uiState.value.inputSessionId != state.inputSessionId ||
                service.uiState.value.currentSchemaId != state.currentSchemaId) return@enqueue
            val engine = service.rimeEngine
            val snapshot = engine.readPinyinEditSnapshot()
            val input = snapshot.getOrNull(0).orEmpty()
            val confirmed = snapshot.getOrNull(2)?.toIntOrNull()?.coerceIn(0, input.length) ?: 0
            val t9 = isT9Schema(state.currentSchemaId)
            val rawText = if (t9) t9EditReading(state.currentSchemaId, input, snapshot.getOrNull(4).orEmpty()) else input.drop(confirmed)
            val semicolon = !t9 && PinyinEditBuffer.keepsSemicolon(state.currentSchemaId)
            // 笔画编码里的通配符 * 是编码，留着（打开编辑条不能把它删掉）。
            val wildcard = !t9 && PinyinEditBuffer.isStrokeCode(state.currentSchemaId)
            val normalized = PinyinEditBuffer.normalized(rawText, PinyinEditBuffer.keepsCase(state.currentSchemaId), semicolon, wildcard)
            val unsupportedCode = rawText.any { it !in 'a'..'z' && it !in 'A'..'Z' && it != '\'' && !it.isWhitespace() && it != 'ü' &&
                !(semicolon && it == ';') && !(wildcard && it == '*') }
            val prefix = if (t9) service.t9PartialSegments.joinToString("") { it.text }
                else snapshot.getOrNull(3).orEmpty()
            val shownReading = snapshot.getOrNull(4).orEmpty().removePrefix(prefix).trim()
            val display = PinyinEditDisplay(normalized, if (t9) t9EditReading(state.currentSchemaId, input, shownReading) else shownReading, t9, includeAutomaticBoundaries = false, isMerged14 = com.kingzcheung.xime.settings.InputProfiles.describe(state.currentSchemaId).layout == com.kingzcheung.xime.settings.InputLayout.MERGED14, groups = com.kingzcheung.xime.settings.CustomKeyboardLayouts.forSchema(state.currentSchemaId)?.rows?.flatten() ?: if (com.kingzcheung.xime.settings.InputProfiles.describe(state.currentSchemaId).layout == com.kingzcheung.xime.settings.InputLayout.MERGED14) com.kingzcheung.xime.rime.merged14Groups else emptyList())
            val text = display.text
            // 编辑缓冲只放按键和手动分词号；自动分割只在编辑条上画成空格，退格删不到（12-06 用户定的规则）。
            // Merely opening/moving does not rewrite Rime or lock a nine-key translation; a real edit does.
            val breaks = editBreaks(state.currentSchemaId, t9, input, text, shownReading)
            val baseSession = if (input.isEmpty() || text.isEmpty() || unsupportedCode) null
            else PinyinEditSession(state.inputSessionId, state.currentSchemaId, input,
                if (t9) "" else input.take(confirmed), prefix, text,
                if (t9) com.kingzcheung.xime.rime.offsetAfterCodeKeys(text, com.kingzcheung.xime.rime.codeKeysBefore(input, snapshot.getOrNull(1)?.toIntOrNull() ?: input.length)) else display.displayOffset(((snapshot.getOrNull(1)?.toIntOrNull() ?: input.length) - confirmed).coerceIn(0, normalized.length)), t9, if (t9) engine.t9GetRemainingDigits() else "", service.uiState.value.t9RightCandidateSelectedCount,
                userBoundaries = if (t9 || PinyinEditBuffer.isStrokeCode(state.currentSchemaId)) emptyList() else manualBreaksIn(text),
                automaticBreaks = breaks)
            // 点拼音打开编辑时，在同一次 Rime 队列任务里直接落到目标光标，避免先用旧光标画一帧再跳到新位置。
            var session = baseSession
            var movedResult: com.kingzcheung.xime.rime.RimeProcessResult? = null
            if (baseSession != null && initialLetters != null) {
                val shownCode = service.candidateState.value.shownPreedit(service.uiState.value.inputProfile)
                val targetCaret = baseSession.editOffset(
                    shownCode,
                    com.kingzcheung.xime.rime.offsetAfterPreeditLetters(shownCode, initialLetters),
                )?.let { snapDoublePinyin(baseSession, it.coerceIn(0, baseSession.text.length), 0) }
                if (targetCaret != null && targetCaret != baseSession.caret) {
                    val result = engine.editPinyinAndReadState {
                        if (baseSession.isT9) {
                            engine.placeT9CodeCaret(
                                com.kingzcheung.xime.rime.codeKeysBefore(baseSession.text, targetCaret),
                                baseSession.expectedInput,
                                baseSession.schemaId,
                            ) { service.uiState.value.inputSessionId == state.inputSessionId }
                        } else {
                            val engineCaret = PinyinEditDisplay(
                                baseSession.expectedInput.drop(baseSession.protectedInput.length),
                                baseSession.text,
                                isMerged14 = com.kingzcheung.xime.settings.InputProfiles.describe(baseSession.schemaId).layout ==
                                    com.kingzcheung.xime.settings.InputLayout.MERGED14,
                                groups = com.kingzcheung.xime.settings.CustomKeyboardLayouts.forSchema(baseSession.schemaId)
                                    ?.rows?.flatten() ?: if (com.kingzcheung.xime.settings.InputProfiles.describe(baseSession.schemaId).layout ==
                                    com.kingzcheung.xime.settings.InputLayout.MERGED14) com.kingzcheung.xime.rime.merged14Groups else emptyList(),
                            ).rawOffset(targetCaret)
                            val placedCaret = if (engineCaret == 0) baseSession.expectedInput.length - baseSession.protectedInput.length else engineCaret
                            engine.applyPinyinEdit(
                                baseSession.expectedInput,
                                baseSession.expectedInput,
                                baseSession.protectedInput.length + placedCaret,
                                baseSession.protectedInput.length,
                                baseSession.protectedText,
                                baseSession.schemaId,
                                visibleReading = if (showsDoublePinyinKeys(baseSession.schemaId, baseSession.isT9))
                                    PreeditEditorText(baseSession.text, baseSession.automaticBreaks).text
                                else baseSession.text,
                            ) { service.uiState.value.inputSessionId == state.inputSessionId }
                        }
                    }
                    if (result != null) {
                        movedResult = result
                        session = baseSession.copy(
                            expectedInput = result.inputText,
                            caret = targetCaret,
                            t9RemainingDigits = if (baseSession.isT9) engine.t9GetRemainingDigits() else "",
                        )
                    }
                }
            }
            withContext(Dispatchers.Main) {
                if (service.uiState.value.inputSessionId == state.inputSessionId &&
                    service.uiState.value.currentSchemaId == state.currentSchemaId) {
                    if (unsupportedCode) android.widget.Toast.makeText(service, "请先选择左侧拼音，再编辑编码", android.widget.Toast.LENGTH_SHORT).show()
                    multiTap.reset()
                    liveOwner = session
                    liveSession = session
                    // 编辑框自己打的断点：inline 光标帧（服务层）重建时要一起带上。
                    service.preeditUserBoundaries = session?.userBoundaries.orEmpty()
                    if (movedResult != null && session != null) {
                        if (session.isT9) service.keyboardCallbacks?.onT9RefreshAfterPreeditEdit?.invoke()
                        service.sessionController.updateUIWithResult(movedResult, updateInputBoxComposition = false)
                        service.showInlineEditCaret(session)
                    }
                    reply(session)
                }
            }
        }
    }

    /** Reuse the real keyboard. All edits share its FIFO and update composition immediately. */
    fun edit(owner: PinyinEditSession, key: String?, selection: Int?, replacement: String?, reply: (PinyinEditSession?) -> Unit) {
        val eventTime = android.os.SystemClock.uptimeMillis()
        enqueue(owner.schemaId) {
            val session = liveSession
            if (liveOwner !== owner || !owner.isActive() || session == null || !isOwnerCurrent(session)) {
                withContext(Dispatchers.Main) { reply(null) }; return@enqueue
            }
            var text = session.text
            var caret = (selection ?: session.caret).coerceIn(0, text.length)
            if (selection != null && key == null && replacement == null) caret = snapDoublePinyin(session, caret, 0)
            // 笔画编码里的 ' 就是编码（分词号，一个分词号一个未知字），不当分隔符用，也不记断点。
            val stroke = PinyinEditBuffer.isStrokeCode(session.schemaId)
            // 用户自己打的断点（字母序号）：打开时来自原始输入里已有的手动分词号，加上编辑中用户插入的。
            var boundaries = if (session.isT9 || stroke) emptyList() else session.userBoundaries
            // 14 键：与编辑缓冲逐字对齐的按键（合并键大写），删改时跟着改，送进引擎的是它而不是显示的读音。
            val merged14 = !session.isT9 && com.kingzcheung.xime.settings.InputProfiles.describe(session.schemaId).layout ==
                com.kingzcheung.xime.settings.InputLayout.MERGED14
            val groups = com.kingzcheung.xime.settings.CustomKeyboardLayouts.forSchema(session.schemaId)?.rows?.flatten()
                ?: if (merged14) com.kingzcheung.xime.rime.merged14Groups else emptyList()
            var keys = if (merged14) com.kingzcheung.xime.rime.merged14KeysOf(text,
                session.expectedInput.drop(session.protectedInput.length)) ?: text else null
            // 编码中间点了 14 键的合并键（qw）：插在光标处，仍是合并键，不关掉编辑。
            val mergedTap = merged14 && key != null && com.kingzcheung.xime.rime.MergedLetterInput.isGroup(key, true)
            val letters = when {
                com.kingzcheung.xime.settings.InputProfiles.describe(session.schemaId).layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 && key?.length == 1 ->
                    com.kingzcheung.xime.rime.merged14Groups.firstOrNull { it.first().toString() == key }
                else -> null
            }
            // A nine-key digit typed at the code caret is the same ambiguous key as one typed
            // at the end: rebuild the editable code as plain keys, never a fixed letter.
            // Backspace likewise removes the key before the caret, as it does at the end.
            val t9Key = session.isT9 && replacement == null && selection == null &&
                (key?.length == 1 && key[0] in '2'..'9' || key == "delete" && text.take(caret).any { it != '\'' })
            if (letters == null || replacement != null || selection != null) multiTap.reset()
            if (t9Key) {
                val keys = text.filter { it != '\'' }.map(::t9Digit).joinToString("")
                val before = text.take(caret).count { it != '\'' }
                if (key == "delete") {
                    text = keys.removeRange(before - 1, before)
                    caret = before - 1
                } else {
                    text = keys.take(before) + key + keys.drop(before)
                    caret = before + 1
                }
            } else if (letters != null && replacement == null && selection == null) {
                val edited = multiTap.press(text, caret, letters, eventTime)
                // 多打一个字母：序号在插入点之后的断点跟着后移（替换掉原有字母时不动）。
                if (!session.isT9 && !stroke && edited.first.length > text.length)
                    boundaries = shiftedUserBoundaries(boundaries, userBoundaryShiftPoint(text, caret), 1,
                        codeLetterCount(edited.first))
                keys = keys?.let { it.take(edited.second - 1) + edited.first[edited.second - 1] + it.drop(caret) }
                text = edited.first; caret = edited.second
            } else if (replacement != null) {
                text = if (session.isT9) PinyinEditBuffer.normalizedT9(replacement)
                    else PinyinEditBuffer.normalized(replacement, PinyinEditBuffer.keepsCase(session.schemaId),
                        PinyinEditBuffer.keepsSemicolon(session.schemaId), PinyinEditBuffer.isStrokeCode(session.schemaId))
                keys = keys?.let { text }
                caret = text.length
                // 整串换掉，字母序列全变了，旧的断点没有意义；换进来的文本里的手动分词号重新记成断点。
                boundaries = if (session.isT9 || stroke) emptyList() else manualBreaksIn(text)
            } else if (key?.startsWith("preedit_cursor:") == true) {
                val movement = key.substringAfter(":")
                caret = when (movement) {
                    "start" -> 0
                    "end" -> text.length
                    // 点气泡、小签、整行打开编辑时点在第几个字母后面（11-23 用户反馈：原来总在最后）：
                    // 按屏上显示的拼音对到编辑缓冲里，对不上（纠错读音、别的方案）就留在原处。
                    else -> if (movement.startsWith("letters:")) {
                        val code = service.candidateState.value.shownPreedit(service.uiState.value.inputProfile)
                        movement.removePrefix("letters:").toIntOrNull()
                            ?.let { session.editOffset(code, com.kingzcheung.xime.rime.offsetAfterPreeditLetters(code, it)) }
                            ?.let { snapDoublePinyin(session, it.coerceIn(0, text.length), 0) } ?: caret
                    } else if (movement.startsWith("inline:")) {
                        val code = service.inlinePinyinText()
                            ?: service.candidateState.value.shownPreedit(service.uiState.value.inputProfile)
                        movement.removePrefix("inline:").toIntOrNull()?.let { session.editOffset(code, it) }
                            ?.let { snapDoublePinyin(session, it, 0) } ?: caret
                    } else (movement.toIntOrNull() ?: 0).let { step ->
                        snapDoublePinyin(session, (caret + step).coerceIn(0, text.length), step.coerceIn(-1, 1))
                    }
                }
            } else if (key == "delete") {
                if (caret > 0) {
                    val removed = text[caret - 1]
                    text = text.removeRange(caret - 1, caret); keys = keys?.removeRange(caret - 1, caret); caret--
                    if (!session.isT9 && !stroke) boundaries =
                        if (removed == '\'') {
                            // 删的是分隔符：编辑缓冲里的 ' 都是手动分词，直接从断点集合里去掉。
                            boundaries - codeLettersBefore(text, caret)
                        } else {
                            // 删的是字母：序号在它之后的断点跟着前移。
                            shiftedUserBoundaries(boundaries, codeLettersBefore(text, caret) + 1, -1, codeLetterCount(text))
                        }
                } else if (if (session.isT9) session.protectedText.isEmpty() else session.protectedInput.isEmpty()) {
                    // 光标在编码最前面：编码里没有可删的，删输入框里编码前面的字，编码留着接着打
                    // （11-09 平板：原来删除键在这里没反应）。九键一样（#615：九键双拼删到编码最前面后删除键没反应）；
                    // 前面有已选好的字（protectedText）时不删，免得删掉还没上屏的字以外的东西。
                    withContext(Dispatchers.Main) {
                        if (owner.isActive() && isOwnerCurrent(session)) service.deleteBeforeComposition()
                        reply(session)
                    }
                    return@enqueue
                }
            } else if (key != null) {
                // 英文单词方案的编码分大小写：Shift 打的大写字母原样插进去。
                val insertion = if (session.isT9 && key == "1") "'"
                    else if (mergedTap) com.kingzcheung.xime.rime.merged14TapDisplay(key)
                    else if (PinyinEditBuffer.keepsCase(session.schemaId)) key else key.lowercase()
                val pressed = if (mergedTap) com.kingzcheung.xime.rime.merged14TapKey(key) else insertion
                if (!session.isT9 && !stroke) boundaries = if (insertion == "'")
                    // 用户插入的断点：第几个字母之后（此时 text 还是插入前的）。
                    (boundaries + codeLettersBefore(text, caret)).distinct().sorted()
                else shiftedUserBoundaries(boundaries, userBoundaryShiftPoint(text, caret), 1,
                    codeLetterCount(text) + 1)
                keys = keys?.let { it.take(caret) + pressed + it.drop(caret) }
                text = text.take(caret) + insertion + text.drop(caret)
                caret += insertion.length
            }
            // 笔画编码的分词号连打、打在开头都算一个字（11-18），不合并、不去掉。
            if (text != session.text && !PinyinEditBuffer.isStrokeCode(session.schemaId)) {
                val merged = PinyinEditBuffer.mergeSeparators(text, caret)
                keys = keys?.let { PinyinEditBuffer.mergeSeparators(it, caret).first }
                text = merged.first
                caret = merged.second
                // 删光前面的音节后，开头剩下的分隔符没用：留着显示成「‘hao」（11-09 平板）。
                // 编码分大小写的方案（英文单词）里开头的撇号可能是单词本身的，不去掉。
                if (!PinyinEditBuffer.keepsCase(session.schemaId)) {
                    val trimmed = PinyinEditBuffer.dropLeadingSeparators(text, caret)
                    keys = keys?.let { PinyinEditBuffer.dropLeadingSeparators(it, caret).first }
                    // 开头的分隔符没了，开头的断点（0）也就没有对应的分隔符了。
                    if (trimmed.first != text) boundaries = boundaries.filter { it != 0 }
                    text = trimmed.first
                    caret = trimmed.second
                }
            }
            val engine = service.rimeEngine
            // 文本没变但用户断点变了也算改了：断点变了送进引擎的编码串就不一样（sih'a 里插入 ' 不改变文本）。
            val changed = text != session.text || boundaries != session.userBoundaries
            // 光标前面有几个字母：编码串和重建后的光标都按这个序号换算。
            val caretLetters = codeLettersBefore(text, caret)
            // 送进引擎的编码串：字母序列 + 用户断点。文本里的 ' 都是手动分词，也都记在 boundaries 里，
            // 由 userBoundaryCode 按集合统一重建，免得和文本里的 ' 重复叠加（siha → sih'a → si'h'a）。
            // 笔画编码的 ' 就是编码（分词号），原样留着。
            val engineCode = if (!changed) null else (com.kingzcheung.xime.settings.CustomKeyboardLayouts.find(session.schemaId)?.encode(text)
                ?: keys?.takeIf { it.length == text.length } ?: text).let { if (stroke) it else userBoundaryCode(it, boundaries) }
            val result = engine.editPinyinAndReadState {
                // Candidates follow the caret. Merely moving it must not lock an ambiguous
                // nine-key reading, so only the engine caret moves; an edit rebuilds the keys first.
                if (session.isT9) (!changed || engine.applyT9PinyinEdit(session.expectedInput, text,
                    session.t9RemainingDigits, session.schemaId) { owner.isActive() && isOwnerCurrent(session) }) &&
                    engine.placeT9CodeCaret(com.kingzcheung.xime.rime.codeKeysBefore(text, caret),
                        if (changed) null else session.expectedInput, session.schemaId) { owner.isActive() && isOwnerCurrent(session) }
                else {
                    val engineText = engineCode?.let { session.protectedInput + it } ?: session.expectedInput
                    val engineCaret = if (engineCode != null) {
                        if (stroke) caret else com.kingzcheung.xime.rime.offsetAfterCodeKeys(engineCode, caretLetters)
                    } else PinyinEditDisplay(session.expectedInput.drop(session.protectedInput.length), session.text,
                        isMerged14 = merged14, groups = groups).rawOffset(caret)
                    // 光标在编码最前面时，候选按整段编码给：Rime 的光标放在 0 时前面没有编码，
                    // 候选是空的，空格选不了字（11-09 平板）。显示的光标仍在最前面。
                    val placedCaret = if (engineCaret == 0) engineText.length - session.protectedInput.length else engineCaret
                    engine.applyPinyinEdit(session.expectedInput, engineText,
                        session.protectedInput.length + placedCaret, session.protectedInput.length,
                        session.protectedText, session.schemaId,
                        // 光标后那段的读音带的是「字母 + 用户断点」这一版，
                        // 旧的自动分隔不能借 restorePreeditTailSeparators 再贴回光标后面。
                        visibleReading = if (engineCode != null && !stroke) userBoundaryCode(text, boundaries) else text) {
                        owner.isActive() && isOwnerCurrent(session)
                    }
                }
            }
            if (result == null) { withContext(Dispatchers.Main) { reply(null) }; return@enqueue }
            if (t9Key) {
                // Show the engine's reading of the plain keys, caret right after the new key.
                val display = PinyinEditDisplay(text, t9EditReading(session.schemaId, text,
                    result.preeditText.removePrefix(session.protectedText).trim()), true, includeAutomaticBoundaries = false)
                caret = display.displayOffset(caret)
                text = display.text
            } else if (engineCode != null && !session.isT9 && !stroke) {
                // 引擎按用户的断点整串重算，返回的编码和读音可能和编辑缓冲里的不一样：
                // 用引擎返回的读音重建编辑文本（引擎这次的切分 + 用户的断点），光标按字母序号映射回来。
                // 不重建的话编辑框会和引擎对不上。
                val suffix = PinyinEditBuffer.normalized(result.inputText.drop(session.protectedInput.length),
                    PinyinEditBuffer.keepsCase(session.schemaId), PinyinEditBuffer.keepsSemicolon(session.schemaId))
                val display = PinyinEditDisplay(suffix, result.preeditText.removePrefix(session.protectedText).trim(),
                    includeAutomaticBoundaries = false, isMerged14 = merged14, groups = groups)
                text = display.text
                caret = display.displayOffset(com.kingzcheung.xime.rime.offsetAfterCodeKeys(suffix, caretLetters))
            }
            // 改了编码就按引擎新的读音重找自动分割；只挪光标时分割不变。九键引擎给的是整段读音；
            // 字母键盘光标后的键 Rime 原样回显，那一段沿用改之前的分界（mergeEditBreaks）。
            // 字母键盘按 Rime 自己的读音找：14 键光标在编码中间时显示用的读音是编辑缓冲本身，
            // 没有分割（12-07 平板 f6：zhedu| ma，前面的空格没了）。26 键两者本来一样。
            val breakReading = if (session.isT9) result.preeditText.removePrefix(session.protectedText).trim()
                else engine.rawPinyinEditReading()
            val breaks = if (!changed) session.automaticBreaks else editBreaks(session.schemaId, session.isT9,
                result.inputText, text, breakReading).let { fresh ->
                if (session.isT9 || caret >= text.length) fresh
                else com.kingzcheung.xime.rime.mergeEditBreaks(fresh, session.automaticBreaks, session.text, session.caret, text, caret)
            }
            val shownResult = if (showsDoublePinyinKeys(session.schemaId, session.isT9))
                engine.updatePinyinEditDisplayReading(result, PreeditEditorText(text, breaks).text) else result
            val next = session.copy(expectedInput = shownResult.inputText, text = text, caret = caret,
                userBoundaries = boundaries,
                t9RemainingDigits = if (session.isT9) engine.t9GetRemainingDigits() else "", automaticBreaks = breaks)
            liveSession = next
            service.preeditUserBoundaries = next.userBoundaries
            withContext(Dispatchers.Main) {
                if (!owner.isActive() || !isOwnerCurrent(session)) return@withContext
                if (session.isT9) service.keyboardCallbacks?.onT9RefreshAfterPreeditEdit?.invoke()
                // A caret-only move leaves the host's text and composing span intact.
                service.sessionController.updateUIWithResult(shownResult, updateInputBoxComposition = changed)
                // A host drag has already placed the cursor. Replaying queued positions here
                // would pull the handle backwards while the user is still dragging it.
                if (key?.startsWith("preedit_cursor:inline:") != true) service.showInlineEditCaret(next)
                reply(next)
            }
        }
    }

    /**
     * 双拼只挪光标时落到音节分界（[com.kingzcheung.xime.rime.snapDoublePinyinCaret]）。读音取引擎当前的，
     * 去掉已经选好的字。别的方案原样返回。
     */
    private fun snapDoublePinyin(session: PinyinEditSession, caret: Int, direction: Int): Int {
        if (session.isT9) return if (com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(session.schemaId))
            com.kingzcheung.xime.rime.snapT9DoublePinyinCaret(session.text, caret, direction, session.automaticBreaks) else caret
        if (com.kingzcheung.xime.settings.InputProfiles.describe(session.schemaId).scheme !=
            com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) return caret
        val snapshot = service.rimeEngine.readPinyinEditSnapshot()
        val reading = snapshot.getOrNull(4).orEmpty().removePrefix(snapshot.getOrNull(3).orEmpty())
            .removePrefix(session.protectedText).trim()
        return com.kingzcheung.xime.rime.snapDoublePinyinCaret(session.text, reading,
            com.kingzcheung.xime.settings.DoublePinyinSchemes.find(session.schemaId), caret, direction)
    }

    private fun t9Digit(c: Char): Char = com.kingzcheung.xime.rime.t9KeyOf(c)

    /**
     * 编辑条里九键编码的显示：九键全拼就是引擎的读音（一个字母一个键）；九键双拼的读音是全拼、一个字两个键，
     * 换成双拼键字母（#615），换不出来时显示按过的数字，保证一个字符对一个键。读音里有已选的汉字时原样。
     */
    private fun t9EditReading(schemaId: String, keys: String, reading: String): String {
        if (!com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(schemaId)) return reading
        com.kingzcheung.xime.rime.t9DoublePinyinKeys(keys, reading,
            com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId))?.let { return it }
        val digits = keys.filter { it != '\'' && !it.isWhitespace() }
        return if (digits.isNotEmpty() && digits.all { it in '2'..'9' } && reading.all { it.code < 128 }) digits else reading
    }

    /**
     * 编辑条上要画成空格的自动分割（第几个键后面），见 [PinyinEditSession.automaticBreaks]。[keys] 是引擎的原始输入，
     * [text] 是编辑缓冲，[reading] 是去掉已选字后的引擎读音。读音和按键对不上（纠错读音、双拼显示全拼等）时不画。
     */
    private fun editBreaks(schemaId: String, t9: Boolean, keys: String, text: String, reading: String): List<Int> {
        if (reading.isEmpty() || reading.any { it.code > 0x7f && it != 'ü' && it != 'Ü' } ||
            PinyinEditBuffer.isStrokeCode(schemaId)) return emptyList()
        if (t9 && com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(schemaId)) {
            val codes = com.kingzcheung.xime.rime.t9DoublePinyinKeys(keys, reading,
                com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId)) ?: return emptyList()
            if (codes.count { it != '\'' } != text.count { it != '\'' }) return emptyList()
            return com.kingzcheung.xime.rime.t9DoublePinyinEditBreaks(codes, reading)
        }
        val profile = com.kingzcheung.xime.settings.InputProfiles.describe(schemaId)
        val groups = com.kingzcheung.xime.settings.CustomKeyboardLayouts.forSchema(schemaId)?.rows?.flatten()
            ?: if (profile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14) com.kingzcheung.xime.rime.merged14Groups else emptyList()
        fun plain(c: Char) = if (c == 'ü' || c == 'Ü') 'v' else c.lowercaseChar()
        if (!t9 && profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN && groups.isEmpty()) {
            val scheme = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId)
            val keyReading = scheme?.let { com.kingzcheung.xime.rime.doublePinyinKeyReading(text, reading, it) }
            if (keyReading != null) return com.kingzcheung.xime.rime.automaticEditBreaks(text, keyReading) {
                a, b -> plain(a) == plain(b)
            }
        }
        return com.kingzcheung.xime.rime.automaticEditBreaks(text, reading) { a, b ->
            when {
                t9 -> com.kingzcheung.xime.rime.t9KeyOf(plain(a)) == com.kingzcheung.xime.rime.t9KeyOf(plain(b))
                groups.isNotEmpty() -> com.kingzcheung.xime.rime.groupRepresentative(plain(a), groups) ==
                    com.kingzcheung.xime.rime.groupRepresentative(plain(b), groups)
                else -> plain(a) == plain(b)
            }
        }
    }

    private fun isOwnerCurrent(session: PinyinEditSession): Boolean = service.uiState.value.let {
        it.inputSessionId == session.inputSessionId && it.currentSchemaId == session.schemaId && !it.isAsciiMode &&
            (!session.isT9 || (it.t9RightCandidateSelectedCount == session.t9SelectionCount &&
                service.t9PartialSegments.joinToString("") { part -> part.text } == session.protectedText))
    }

}
