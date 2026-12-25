package com.kingzcheung.xime.service

import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.rime.resolveRimeCandidateIndex
import com.kingzcheung.xime.delivery.DeliveryOutcome
import com.kingzcheung.xime.delivery.ImageDelivery
import com.kingzcheung.xime.clipboard.ClipboardImage
import android.widget.Toast
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import android.view.KeyEvent
import android.view.inputmethod.InputContentInfo
import android.provider.MediaStore
import android.content.ContentValues
import android.os.Environment
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kingzcheung.xime.platform.AndroidPlatform

/**
 * 文本上屏与剪贴板提交。
 *
 * 承载 commitImage（图片上屏）、剪贴板候选提交（selectClipboardItem/commitClipboardText/
 * deleteClipboardChars）与语音撤销/搜索动作（performUndo/performSearch）。
 * 共享状态通过 service 引用访问。
 */
internal class ImeTextCommit(private val service: XimeInputMethodService) {
    internal suspend fun pasteClipboardImage(image: com.kingzcheung.xime.clipboard.ClipboardImage): Boolean? {
        val connection = service.currentInputConnection ?: return null
        val editor = service.currentInputEditorInfo ?: return null
        val session = service.uiState.value.inputSessionId
        if (service.uiState.value.inputTarget.isInternal) return null
        service.dismissPredictionsForPaste()
        val cached = service.clipboardManager.images.prepare(image)
        if (service.uiState.value.inputSessionId != session || service.currentInputConnection !== connection) return null
        val uri = Uri.parse(cached.uri)
        val content = InputContentInfo(uri, android.content.ClipDescription("图片", arrayOf(cached.mimeType)), null)
        // 四档固定顺序交给编排：先让输入框收下，其次交给外部应用的转发页，再次写剪贴板并替用户粘一下。
        // 走到最后一档说明都失败了，那时图片已经在系统剪贴板里，只需让面板把失败提示亮出来。
        val result = ImageDelivery(ImeImageDeliveryPorts(service, cached)).deliver(content, editor.packageName)
        FileLogger.d(XimeInputMethodService.TAG, "剪贴板图片投递：${result.channel} → ${result.outcome}")
        val outcome = result.outcome
        return when (outcome) {
            DeliveryOutcome.Delivered -> {
                service.clipboardManager.images.dismissPreview(image.uri)
                service.clipboardManager.images.dismissPreview(cached.uri)
                true
            }
            is DeliveryOutcome.HandedOff -> {
                service.clipboardManager.images.dismissPreview(image.uri)
                service.clipboardManager.images.dismissPreview(cached.uri)
                Toast.makeText(service, "在 ${outcome.target.displayName} 里选择好友发送", Toast.LENGTH_SHORT).show()
                true
            }
            DeliveryOutcome.Copied -> {
                service.clipboardManager.images.reportPasteFailure(cached, editor.packageName)
                false
            }
        }
    }
    internal fun performUndo() {
        service.voiceRecognitionHandler.undoLastDictation()
    }
    
    internal fun performSearch() {
        service.currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        service.currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }

    internal fun commitImage(imagePath: String, mimeType: String = "image/jpeg"): Boolean {
        return try {
            val imageFile = File(imagePath)
            if (!imageFile.exists()) {
                FileLogger.e(XimeInputMethodService.TAG, "Image file not found: $imagePath")
                return false
            }

            // 按扩展名修正真实 MIME 类型（PNG/GIF/WebP 表情不应声明为 image/jpeg）
            val actualMimeType = when (imageFile.extension.lowercase()) {
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "jpg", "jpeg" -> "image/jpeg"
                else -> mimeType
            }

            val cacheDir = File(service.cacheDir, "emoji_cache")
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            
            val cacheFile = File(cacheDir, imageFile.name)
            FileInputStream(imageFile).use { input ->
                cacheFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            
            val uri = getContentUriForImage(cacheFile, actualMimeType) ?: return false
            
            val inputContentInfo = InputContentInfo(
                uri,
                android.content.ClipDescription("emoji_image", arrayOf(actualMimeType)),
                null
            )
            // 表情图片与剪贴板贴图走同一套四档编排：宿主没声明支持图片格式也不提前放弃，
            // 它可能照样接收，那一档交给提交本身去试；不成再往转发、剪贴板走。
            val emoji = ClipboardImage(
                uri = uri.toString(),
                mimeType = actualMimeType,
                timestamp = System.currentTimeMillis(),
                label = "表情",
            )
            val emojiOutcome = ImageDelivery(ImeImageDeliveryPorts(service, emoji))
                .deliver(inputContentInfo, service.currentInputEditorInfo?.packageName).outcome
            FileLogger.d(XimeInputMethodService.TAG, "表情图片投递：$emojiOutcome")
            return when (emojiOutcome) {
                DeliveryOutcome.Delivered, is DeliveryOutcome.HandedOff -> true
                DeliveryOutcome.Copied -> false
            }
            
        } catch (e: Exception) {
            FileLogger.e(XimeInputMethodService.TAG, "Failed to commit image", e)
            false
        }
    }

    /** [source] 是这一项来自的剪贴板原文（候选栏的干净链接、BV 号来自带链接的那条）；默认就是 [text]。 */
    internal fun selectClipboardItem(text: String, source: String = text) {
        if (service.candidateState.value.isComposing) {
            service.keyRouter.postRimeJob {
                service.keyRouter.endQueuedComposition()
                withContext(Dispatchers.Main) {
                    service.updateUI()
                }
            }
        }
        // 标记为已消费：候选栏/剪贴板点选上屏后不再重复出现在候选栏
        service.clipboardManager.markConsumed(source)
        if (com.kingzcheung.xime.ui.menubar.clipboardMovesPastedToTop(service)) service.clipboardManager.moveToTop(source)
        if (com.kingzcheung.xime.clipboard.clipboardPasteMode(source, service.clipboardManager.quickSendItems.value,
                service.clipboardManager.clipboardItems.value) ==
            com.kingzcheung.xime.clipboard.ClipboardPasteMode.PRIVATE) {
            // 固定内容多是账号、密码等个人信息，记下的密码更是；分组里的和固定的一样是收藏（用户 12-01：不让别的东西读到）：
            // 照常上屏，但不发给插件提交事件，也不进联想上下文和学习。
            service.dismissPredictionsForPaste()
            service.commitTextSilently(text, isPaste = true, isSensitive = true)
            return
        }
        // 保留带 is_paste 的提交事件，不触发打字联想或学习。
        service.commitPastedText(text)
        // 已通过 InputConnection 完成粘贴，不再回写系统剪贴板触发一次新的复制通知。
    }

    internal fun commitClipboardText(text: String) {
        service.commitPastedText(text)
    }

    /**
     * 键盘滑动数字/符号和选字直接上屏，必须与普通按键走同一队列。
     * 直接借用粘贴会只替换宿主 composing 区，却留下 Rime 编码；下一键会把旧字母再写回来。
     * 先结束当前候选，再提交字面内容；手势预览不走此入口。
     */
    internal fun isFullWidthPunctuation(): Boolean {
        // 全角/半角只作用于中文与日文：英文（ASCII）模式和西班牙、德、法、俄、韩语始终输出半角标点。
        // 日文的英数模式除外：全角英数、全角空格是日文输入的常用写法，跟随用户的选择。
        if (service.uiState.value.isAsciiMode && !isJapaneseProfile()) return false
        // 英文单词方案（cyime_english）不是 ascii 模式，也是英文，同样只出半角（11-12 反馈：英文键盘被自动转成全角）。
        if (service.uiState.value.inputProfile.language.typesLettersDirectly) return false
        return punctuationWidthChoice()
    }

    /**
     * 用户的全角/半角选择本身，与当前是否在英文态无关；菜单与键面角标都按它显示。没选过就是全角（中文默认）。
     * 以前没选过时读引擎的 ascii_punct，但英文态下它是开的：在英文态刷新过菜单开关，切回中文后空格旁的逗号句号
     * 就一直是半角，菜单也显示半角（#460，三个人报）。
     */
    internal fun punctuationWidthChoice(): Boolean =
        com.kingzcheung.xime.settings.SettingsPreferences.punctuationFullWidth(service, true)

    internal fun isJapaneseProfile(): Boolean =
        service.uiState.value.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.JAPANESE

    /** [hardware] 实体键盘符号保持完整的全角/半角转换；屏幕中文键盘的符号原样上屏。 */
    internal fun keyboardLiteral(text: String, numberPanel: Boolean = false, preserveWidth: Boolean = false,
        hardware: Boolean = false): String {
        if (service.keyRouter.usesDirectFieldInput) return service.editorInputPolicy.field.typedLiteral(text)
        val state = service.uiState.value
        val chineseKeyboard = !hardware && !state.isAsciiMode &&
            state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE
        return keyboardLiteralWidth(text, isFullWidthPunctuation(),
            state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.JAPANESE,
            numberPanel, preserveWidth, chineseKeyboard)
    }

    internal fun commitLiteralText(text: String, preserveWidth: Boolean = false, hardware: Boolean = false) {
        // 长按气泡符号的编辑面板：登记了面板目标的命令只写回发起时那个字段，目标变了就丢弃，不写新字段也不落宿主。
        val commandOwner = InputCommandOwner.current.get()
        val ownerTarget = commandOwner?.panelTarget
        if (ownerTarget != null) {
            if (LongPressBubbleEditTextHolder.isCurrent(ownerTarget)) ownerTarget.field?.insertAtCursor(text)
            return
        }
        // 同步回调（没有命令归属）面板开着时进面板输入框，不落到应用里。
        val panel = LongPressBubbleEditTextHolder.panelTarget()
        if (panel?.field != null) {
            if (commandOwner == null) panel.field.insertAtCursor(text)
            return
        }
        val submit = literalSubmission(text, preserveWidth, hardware) ?: return
        val t9Queue = if (isT9Schema(service.uiState.value.currentSchemaId) && !service.uiState.value.isAsciiMode) {
            service.keyboardCallbacks?.onT9RunLiteralInput
        } else null
        if (t9Queue != null) t9Queue(submit) else service.keyRouter.postRimeJob { submit() }
    }

    /**
     * 上屏一个标点的那一步（含成对符号、英文自动空格、先把打着的字母原样上屏）；[commitLiteralText] 把它排进按键队列。
     * 已经在按键队列里的命令直接调用它，保持和后面按键的先后（微软双拼没在打字时点的分号键）。
     */
    internal fun literalSubmission(text: String, preserveWidth: Boolean = false, hardware: Boolean = false): (suspend () -> Unit)? {
        if (text.isEmpty()) return null
        val literal = keyboardLiteral(text, preserveWidth = preserveWidth, hardware = hardware)
        // 成对符号只管屏幕键盘；实体键盘的符号多数由引擎处理，只配一部分反而不一致。
        // 终端不认光标回退：补上的结尾会留在光标前面。
        // 不认光标位置的编辑框（#489 NotallyX、#436 浏览器）也补结尾，上屏后等它处理完再把光标挪回中间。
        // 符号面板的成对键（「（）」）不看开关，整对上屏、光标放中间；终端里光标退不回去，就整对照原样上屏。
        val wholePair = if (hardware) null else PairedSymbols.wholePairCaret(literal)
        val (paired, caret) = if (wholePair != null) {
            literal to (if (service.isTerminalEditor()) CommitCaret.NONE else wholePair)
        } else if (!hardware && !service.isTerminalEditor() &&
            com.kingzcheung.xime.settings.SettingsPreferences.isPairedSymbolsEnabled(service))
            PairedSymbols.commitFor(literal) else literal to CommitCaret.NONE
        service.voiceRecognitionHandler.abandonPendingOnManualInput()
        val owner = service.uiState.value.inputSessionId
        // 发起时面板开着：字面结果只写回发起时的那个字段；字段切走/面板关了就直接丢弃，绝不落到宿主。
        val panelTarget = InputCommandOwner.current.get()?.panelTarget?.takeIf { it.field != null }
        // 「标点上屏首选」（默认关）只管屏幕键盘上的断句标点；实体键盘的逗号句号另有翻页规则，不变。
        // 笔画键盘打着笔画时点符号（主键区的 ，。、左栏）一律先上屏高亮的候选（平常是首选，「下一项」换过就是标亮的那个）：
        // 编码是 h s p n z，原样上屏没有用（11-18 贡献者）。
        val strokeKeyboard = !hardware && service.uiState.value.let {
            !it.isAsciiMode && it.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.STROKE }
        // 数字行、角标、长按打的数字（11-21 他报：想点候选误触了数字行，上屏成了 pinyinzimu1）：打着中文时先上屏高亮的候选再接数字
        // （拼音字母 + 1），不再把字母原样上屏；打「di2」得到「第2」。实体键盘的数字照旧按序号选词，标点照旧先上屏字母。
        // 屏幕上正按笔画筛着（结论对得上这一版候选，见 [CandidateStrokePick]）：点符号、数字同样先上屏筛出来的那个首选再接符号，
        // 那串笔画编码原样上屏没有用（与笔画键盘同一条理由）。没画笔画时结论是空的，这一条不改变任何既有行为。
        val strokeFiltering = !hardware && service.candidateState.value.let {
            CandidateStrokePick.engineIndexOfFirst(it) != null || CandidateStrokePick.associationIndexOfFirst(it) != null
        }
        val candidateFirst = !hardware && (strokeKeyboard || isComposingDigit(literal) || strokeFiltering || isSentencePunctuation(literal) &&
            com.kingzcheung.xime.settings.SettingsPreferences.isPunctuationCommitsCandidateEnabled(service))
        val submit: suspend () -> Unit = literal@ {
            if (owner != service.uiState.value.inputSessionId) return@literal
            if (panelTarget != null) {
                withContext(Dispatchers.Main) {
                    if (LongPressBubbleEditTextHolder.isCurrent(panelTarget)) {
                        panelTarget.field?.insertAtCursor(text)
                    }
                }
                return@literal
            }
            // 发起时面板没开、执行时面板已开：目标已变，丢弃，不写新字段也不落宿主。
            if (LongPressBubbleEditTextHolder.editText != null) return@literal
            if (service.keyRouter.usesDirectFieldInput) {
                // 角标、长按打的数字在手机号、数字、邮箱框里同样给短语。
                if (hardware) service.keyRouter.commitDirectFieldLiteral(literal) else service.keyRouter.commitDirectFieldTyped(literal)
                return@literal
            }
            // 候选栏上是邮箱后缀（刚打了 @）：接着打的点、数字是后缀的一部分。中文键盘的句号按半角 . 上屏，不补空格。
            val emailDomain = !hardware && EmailSuffixes.isSuggestionList(service.candidateState.value.associationCandidates)
            val output = if (emailDomain && literal in EmailSuffixes.DOTS) "." else paired
            // 角标、符号面板打的标点同样跟英文选词后自动补的空格换位置（默认关）。
            if (service.keyRouter.englishAutoSpace.isArmed && service.keyRouter.consumeEnglishAutoSpace(literal)) return@literal
            // 角标、长按、标点键打的撇号：正在打英文（西、德、法、意、马来）词时接进这个词（what's、l'eau），补全接着出；
            // 马来语的连字符同样接进词里（kanak-kanak）；打单词时按的数字只接着「英文出短语」里某条编码时接（dz1），
            // 别的数字接不上，照旧往下走。
            if (!hardware && !emailDomain && (literal == WORD_APOSTROPHE || literal == WORD_HYPHEN || isComposingDigit(literal)) &&
                service.keyRouter.commitWordContinuation(literal)) return@literal
            // 英文标点后自动加空格（默认关）：只管屏幕键盘，成对符号不在其中。
            if (!hardware && !emailDomain && paired == literal && service.keyRouter.commitEnglishPunctuationSpace(literal)) return@literal
            val engine = service.rimeEngine
            if (isT9Schema(service.uiState.value.currentSchemaId)) {
                // 前驱九键已结束，但它的候选刷新在 Main 队列；先让这一帧同步落地。
                // onT9RefreshComposition 不再二次 post，屏上候选与本队列的引擎输入因此同源。
                withContext(Dispatchers.Main) { Unit }
            }
            // 只打了大写字母（N、AGENTS）时点数字行，连同大写原样上屏（N1），同实体键盘 #528，不先上屏首选英文词。
            // 只在 26 键全拼和双拼：14 键的合并键在引擎里是大写代表字母（di 送进去是 DU），不能当成打了大写。
            // 接着打「我的短语」里带数字的编码（打了 dz、有 dz1 这条短语）：数字进编码，不先上屏候选（用户 11-24：数字短语打不出）。
            if (!hardware && isComposingDigit(literal) && service.keyRouter.typePhraseCodeDigit(literal)) return@literal
            val capitalsDigit = isComposingDigit(literal) &&
                screenDigitKeepsCapitals(service.uiState.value.inputProfile, engine.getInput())
            if (candidateFirst && !capitalsDigit && !emailDomain && owner == service.uiState.value.inputSessionId &&
                commitCandidateAndPunctuation(paired, caret)) {
                // 打着 Abc 点数字行：首选上屏接数字，这串字母加数字记进英文记忆（下面直接上屏数字的路同样记）。
                if (!hardware && isComposingDigit(literal)) service.keyRouter.rememberEnglishDigits()
                return@literal
            }
            if (owner != service.uiState.value.inputSessionId) return@literal
            // 数字后面点全角标点「。」「，」「：」（日语含「、」）：开着开关时先上半角（3.14、1,000、12:30），
            // 逗号、冒号接着打非数字再转全角，句号保持半角、再点一次才变「。」；
            // 关着开关时原样上屏全角，同时记下一次退格可转半角（见 DigitSeparatorGuess）。
            val digitSpec = if (!hardware && !emailDomain && paired == literal &&
                engine.getInput().isEmpty() && service.t9PartialSegments.isEmpty())
                DigitSeparatorGuess.specFor(literal, isJapaneseProfile())?.takeIf { digitSeparatorContextAllowed() } else null
            val digitEditor = if (digitSpec != null) withContext(Dispatchers.Main) {
                service.currentInputConnection?.takeIf { ic ->
                    DigitSeparatorGuess.digitBefore(runCatching { ic.getTextBeforeCursor(1, 0) }.getOrNull())
                }
            } else null
            val smartHalf = if (digitEditor != null && com.kingzcheung.xime.settings.SettingsPreferences.isDigitSmartPunctuationEnabled(service))
                digitSpec else null
            val directCaret = if (digitEditor != null && smartHalf == null) withContext(Dispatchers.Main) {
                DigitSeparatorGuess.collapsedCaret(digitEditor)
            } else null
            // 智能标点（[SmartPunctuation]，默认关）：光标前一个字是数字或英文字母时这个标点转半角，接着打汉字再改回全角。
            // 它只管这一笔按全角还是半角写：成对符号算好的成对文本与光标回退照旧传下去（见 [commitCompositionAndLiteral]）。
            // 光标前是数字、键又是「。」「，」「、」时上面那条先认得它，这里让位，同一个标点因此只过一道手。
            val smartPunctuation = digitEditor == null && !hardware && !emailDomain && smartPunctuationApplies(literal)
            val committed = commitCompositionAndLiteral(
                smartHalf?.half?.toString() ?: output,
                asTyped = true,
                caret = caret,
                smartPunctuation = smartPunctuation)
            if (committed && digitEditor != null && digitSpec != null) withContext(Dispatchers.Main) {
                if (service.currentInputConnection !== digitEditor || service.uiState.value.inputSessionId != owner) return@withContext
                if (smartHalf != null) service.digitSeparatorGuess.arm(digitSpec.half, digitSpec.full)
                else service.digitSeparatorGuess.armDirectFullWidth(digitEditor, directCaret, digitSpec.full, digitSpec.half, android.os.SystemClock.uptimeMillis())
            }
            // 打 @（中文符号面板是全角 ＠）时给邮箱后缀（默认开），给着后缀时接着打的点、数字重新筛；
            // 邮箱框走上面的直接上屏，在那里给。
            if (committed && (literal == "@" || literal == "＠" ||
                    emailDomain && output.all { it == '.' || it == '-' || it in '0'..'9' }))
                service.keyRouter.offerEmailSuffixesAfterAt()
            // 数字行、角标打的数字：对得上「我的短语」编码的短语放到候选栏（默认开）。
            if (committed && !hardware && literal.lastOrNull()?.let { it in '0'..'9' || it in '０'..'９' } == true) {
                service.keyRouter.rememberEnglishDigits()
                service.keyRouter.offerDigitPhrases()
            }
        }
        return submit
    }

    /** 当前输入上下文是否适用数字后全角标点规则（中文、日语及其他非直接出字母的全角标点语言，且在普通应用输入框里）。 */
    internal fun digitSeparatorContextAllowed(): Boolean {
        val ui = service.uiState.value
        return !ui.isAsciiMode && !ui.inputProfile.language.typesLettersDirectly &&
            !ui.inputTarget.isInternal && !service.keyRouter.usesDirectFieldInput && !service.isTerminalEditor()
    }

    /** 数字后的句号、逗号、冒号先半角：句号保持半角，逗号、冒号看下一个字再定（[DigitSeparatorGuess]）。 */
    internal fun digitSeparatorAllowed(): Boolean =
        digitSeparatorContextAllowed() &&
            com.kingzcheung.xime.settings.SettingsPreferences.isDigitSmartPunctuationEnabled(service)

    /**
     * 这个刚点的标点要不要按智能标点定宽（[SmartPunctuation]，默认关）：开关开着、在中文键盘和普通应用的输入框里
     * （英文态、日语、终端、数字/邮箱这类直接上屏的框不算，同数字后标点那套），且这个字确实是标点。
     */
    private fun smartPunctuationApplies(literal: String): Boolean =
        SmartPunctuation.isEnabled(service) &&
            service.uiState.value.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
            digitSeparatorContextAllowed() && SmartPunctuation.toHalfWidth(literal) != literal

    /** 屏幕键盘打出的一个数字（半角或全角），见 [literalSubmission] 里的 candidateFirst。 */
    private fun isComposingDigit(literal: String): Boolean =
        literal.length == 1 && (literal[0] in '0'..'9' || literal[0] in '０'..'９')

    /** One editor transaction for prefix + literal, reused when leaving a typing panel.
     * [asTyped]: symbols, panels and the language key keep the letters, not the first candidate.
     * [smartPunctuation]: [literal] 是中文键盘上刚点的标点（已带上成对符号的结果与 [caret]），按光标前一个字定宽（见 [SmartPunctuation]）；
     * 转半角只改文字，成对与光标回退不变，[caret] 里要跳过的结尾文字一并转半角。 */
    internal suspend fun commitCompositionAndLiteral(literal: String = "", asTyped: Boolean = false,
        caret: CommitCaret = CommitCaret.NONE, smartPunctuation: Boolean = false): Boolean {
        InputCommandOwner.requireOwner().validate()
        if (service.keyRouter.usesDirectFieldInput) return service.keyRouter.commitDirectFieldLiteral(literal)
        if (service.keyRouter.hasPendingCandidateCommit) return false
        val engine = service.rimeEngine
        val state = service.uiState.value
        val candidates = service.candidateState.value
        val input = engine.getInput()
        val t9 = isT9Schema(engine.getCurrentSchema())
        val partial = if (t9) service.t9PartialSegments.joinToString("") { it.text } else ""
        val action = candidates.candidateActions.firstOrNull()
        val prefix = compositionCommitPrefix(asTyped, input, candidates.rawCommitPreedit(state.inputProfile, input), t9,
            usesMergedLetterKeys(state.inputProfile.layout), partial,
            englishDelivered = candidates.pendingEnglishText.isNotEmpty(),
            japanesePreview = service.japaneseInputController.conversionPreview()) {
            if (action?.isPluginCandidate == true && !t9) action.commitText
            else engine.conversionPreview().ifEmpty { input }
        }
        // 智能标点：光标前一个字是数字或英文字母时，这个标点按半角写，同时记下待回改——
        // 下一个上屏的内容以汉字开头时改回全角。前一个字这一笔自己写着（打着的拼音、九键部分上屏的字）就看它的末字，
        // 否则看输入框光标前那一个字。前一个字不是英数字时原样采用传入的标点与 [caret]。
        // 转半角不改变成对与否：只把已经算好的 [literal] 转半角，[caret] 的回退数不变（成对符号都转成单字），
        // 要跳过的结尾文字也转半角，不再按半角重新配对（那样会丢掉整对键与光标回退）。
        var outputLiteral = literal
        var outputCaret = caret
        var revertPunctuation: SmartPunctuation.PendingRevert? = null
        if (smartPunctuation) {
            val half = SmartPunctuation.toHalfWidth(literal)
            val preceding = prefix.lastOrNull() ?: withContext(Dispatchers.Main) {
                runCatching { service.currentInputConnection?.getTextBeforeCursor(1, 0)?.lastOrNull() }.getOrNull()
            }
            if (half != literal && SmartPunctuation.isDigitOrEnglish(preceding)) {
                outputLiteral = half
                outputCaret = caret.overtype?.let { caret.copy(overtype = SmartPunctuation.toHalfWidth(it)) } ?: caret
                // 只有没被成对符号处理（没补结尾、没跳过已有结尾）且转成了半角的这一笔才记待回改（如「，」→ ","、
                // 「…」→ "..."）：补了结尾或要跳过已有结尾时下一个字落在光标之外，改不回来。
                if (caret == CommitCaret.NONE && PairedSymbols.wholePairCaret(literal) == null)
                    revertPunctuation = SmartPunctuation.PendingRevert(outputLiteral, literal)
            }
        }
        val text = prefix + outputLiteral
        if (text.isEmpty()) return true
        // 首选是通讯录的人名/号码（不学习）：带着它上屏的这一段同样不学习。
        val private = !asTyped && input.isNotEmpty() && action?.isPrivate == true
        // Rejection retains the complete text and the original command owner for retry/cancel.
        val result = service.keyRouter.commitPreparedText(text, t9, outputCaret, isPrivate = private)
        withContext(Dispatchers.Main) {
            InputCommandOwner.requireOwner().validate()
            if (result.accepted) {
                service.updateUI()
                service.maybeCollapseCandidatePage()
            }
        }
        // 这个标点真的上屏了才记：被拒的那次不能留个改不回来的半角符号等着。
        if (result.accepted && revertPunctuation != null) service.pendingSmartPunctuation = revertPunctuation
        return result.accepted
    }

    /**
     * 「标点上屏首选」：中文打字中点断句标点，先像空格那样上屏高亮的候选（平常就是首选；九键「下一项」换过高亮时是高亮那个），
     * 候选只用掉一部分编码时，剩下的按首选接上，最后接标点。没在打中文时返回 false，照旧走先上屏字母的路。
     */
    private suspend fun commitCandidateAndPunctuation(literal: String, caret: CommitCaret): Boolean {
        val state = service.uiState.value
        if (state.isAsciiMode || state.inputProfile.language != com.kingzcheung.xime.settings.InputLanguage.CHINESE ||
            state.inputProfile.mode != com.kingzcheung.xime.settings.InputMode.KEYBOARD) return false
        val snapshot = service.candidateState.value
        if (!snapshot.isComposing || snapshot.pendingEnglishText.isNotEmpty() || snapshot.isShowingRecentClipboard) return false
        val index = snapshot.spaceCandidateIndex(state.inputProfile)
        // 选词和标点必须在同一个编辑器事务里连着做完。原来两段各切一次主线程，中间会回到按键线程，
        // 宿主趁那个空当处理了第一次插入、自己挪好光标，第二次插入再按它当时的位置落下去，
        // 快速连打时文字对但光标停在标点前面（12-01 用户报）。
        // 现在整段放在主线程，并且两次提交共用一个 batch edit：对宿主是一次事务，光标只在结束时更新一次。
        withContext(Dispatchers.Main) {
            val connection = service.currentInputConnection
            connection?.beginBatchEdit()
            try {
                if (index in snapshot.candidates.indices) {
                    service.keyRouter.selectCandidateAsync(index, snapshot = snapshot)
                }
                // 首选先上了屏，光标前就是刚上屏的那个字：智能标点在这里同样按它定宽（英文词后面点标点也转半角）。
                commitCompositionAndLiteral(literal, asTyped = false, caret = caret,
                    smartPunctuation = smartPunctuationApplies(literal))
            } finally {
                connection?.endBatchEdit()
            }
        }
        return true
    }

    internal fun deleteClipboardChars(count: Int) {
        service.currentInputConnection?.deleteSurroundingText(count, 0)
    }

    /**
     * 生成图片 content URI。
     *
     * 优先使用 FileProvider；Android 12+ 部分厂商 ROM 上
     * FileProvider.getUriForFile 内部 resolveContentProvider 以 USER_ALL(-10000)
     * 校验跨用户权限时抛 "Invalid userId -10000"，此时降级为 MediaStore
     * 插入图片获取系统 content URI（API 29+ 免权限）。
     */
    private fun getContentUriForImage(imageFile: File, mimeType: String): Uri? {
        try {
            return FileProvider.getUriForFile(
                service,
                "${service.packageName}.fileprovider",
                imageFile
            )
        } catch (e: IllegalArgumentException) {
            FileLogger.w(XimeInputMethodService.TAG, "FileProvider unavailable, falling back to MediaStore", e)
        } catch (e: Exception) {
            FileLogger.w(XimeInputMethodService.TAG, "FileProvider getUriForFile failed, falling back to MediaStore", e)
        }

        return insertImageToMediaStore(imageFile, mimeType)
    }

    /** 把图片插入 MediaStore（Pictures/CfIME），返回系统 content URI。 */
    private fun insertImageToMediaStore(imageFile: File, mimeType: String): Uri? {
        if (!AndroidPlatform.mediaStoreDownloads) {
            FileLogger.e(XimeInputMethodService.TAG, "MediaStore fallback requires API 29+, image commit failed")
            return null
        }
        return try {
            val resolver = service.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, imageFile.name)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CfIME")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(imageFile).use { input -> input.copyTo(output) }
                } ?: return null
                if (AndroidPlatform.mediaStoreDownloads) {
                    val update = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, update, null, null)
                }
                uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } catch (e: Exception) {
            FileLogger.e(XimeInputMethodService.TAG, "MediaStore insert failed", e)
            null
        }
    }
}
