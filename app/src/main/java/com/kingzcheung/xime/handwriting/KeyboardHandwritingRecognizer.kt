package com.kingzcheung.xime.handwriting

import android.content.Context
import com.kingzcheung.xime.settings.CharacterSwitchLists
import com.kingzcheung.xime.settings.InputLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 键盘手写的识别入口：把一组笔迹交给内置模型，按停顿与并排位置切字后返回各段候选。
 *
 * 识别体与手写页"内置模型、非公式、非模板"那条分支一致
 * （ui/keyboard/HandwritingKeyboardLayout.kt 里的 `else` 分支），本类只把它抽出来供键盘手写调用。
 * 不含公式（FormulaRecognizer）、假名模板（HandwritingTemplates）、英文整词（EnglishWordRecognizer）
 * 与英文分词补空格（EnglishWordSpacing）。
 *
 * [language] 是实际用于识别的语言（调用方已按手写能力映射过的那个），本类不再做映射。
 */
internal class KeyboardHandwritingRecognizer(
    private val context: Context,
    private val language: InputLanguage,
) {
    /** 识别只能一个一个来：切分依赖模型输出的比较，并发跑会白占 CPU。 */
    private val recognitionMutex = Mutex()

    /**
     * @param strokes 笔画序列（时间序，不可变快照）。
     * @param pauseMs 停顿分割阈值；<=0 时按 1ms 处理，避免除零。
     * @return 按时间序的最优切分；空笔迹返回空列表。
     */
    suspend fun recognize(
        strokes: List<List<StrokePoint>>,
        pauseMs: Long,
    ): List<OverlappedHandwritingRecognizer.Segment> {
        if (strokes.isEmpty()) return emptyList()
        val pause = pauseMs.coerceAtLeast(1L)
        // 每次创建新窗口：取消的本地推理不会污染下一字缓存。
        val gaps = HandwritingStrokeFx.windowGaps(strokes).map { it * OverlappedHandwritingRecognizer.GAP_SPLIT_MS / pause }
        return recognitionMutex.withLock {
            withContext(Dispatchers.Default) {
                // 英文（内置模型里的字母）也按并排书写切分；中文保持叠写习惯
                val points = strokes.map { stroke -> stroke.map { it.x to it.y } }
                (if (language == InputLanguage.CHINESE) OverlappedHandwritingRecognizer()
                else OverlappedHandwritingRecognizer(maxSegments = SIDE_BY_SIDE_MAX_CHARS, sideBySide = true,
                    maxStrokesPerSegment = if (language == InputLanguage.ENGLISH) 4
                        else OverlappedHandwritingRecognizer.DEFAULT_MAX_STROKES_PER_SEGMENT,
                    lettersApart = language == InputLanguage.ENGLISH,
                    letterCost = OverlappedHandwritingRecognizer.MODEL_LETTER_COST)).recognize(
                    points, gaps,
                    // 作废的识别在下一段推理前就停，不会跑完整个切分再放锁
                    predictFn = { seg, topK ->
                        ensureActive()
                        val candidates = HandwritingEngine.predict(seg, topK, language)
                        // 中文：日文汉字、韩文汉字、粤语字按各自的开关（默认关时不出）
                        if (language == InputLanguage.CHINESE)
                            CharacterSwitchLists.withoutHidden(context, candidates) { it.char }
                        else candidates
                    },
                ).segments
            }
        }
    }

    private companion object {
        /** 并排书写（日语、英文）一次最多切出的字数，与 HandwritingKeyboardLayout.kt 的
         *  SIDE_BY_SIDE_MAX_CHARS 同值（该常量在那边是文件私有，这里另立一份）。 */
        const val SIDE_BY_SIDE_MAX_CHARS = 12
    }
}
