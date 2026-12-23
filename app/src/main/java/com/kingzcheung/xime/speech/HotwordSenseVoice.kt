package com.kingzcheung.xime.speech

import android.content.Context
import java.io.Closeable
import java.io.File

/**
 * 录音转文字用的 SenseVoice 解码：用 onnxruntime 直接跑同一个 `model.int8.onnx`（[SenseVoiceCtc]），
 * 有词表（[VoiceWords.forFiles]：用户词 + 已启用的细胞词库）时用 [CtcHotwordSearch] 给热词加分、否则走贪心，
 * 转写要处理中英日粤韩音频，与原来 sherpa SenseVoice 的 `language = "auto"` 一致让模型自己认语种（听写那边仍固定中文）。
 * 输出按 [cleanSenseVoiceText] 清洗。做法与键盘听写 [SherpaSpeechEngine.refineAgainst] 一致。
 */
internal class HotwordSenseVoice(private val context: Context, modelDir: File) : Closeable {
    private val ctcLazy = lazy { SenseVoiceCtc(modelDir, language = "auto") }
    private val ctc get() = ctcLazy.value
    private var search: CtcHotwordSearch? = null
    private var searchWords: List<VoiceWords.Word>? = null

    fun decode(samples: FloatArray): String {
        if (samples.isEmpty()) return ""
        val padded = if (samples.size < 4_000) samples.copyOf(4_000) else samples
        val sv = ctc
        val r = sv.run(padded)
        val words = VoiceWords.forFiles(context.filesDir)
        val ids = if (words.isEmpty()) greedy(r.frames) else {
            val s = search?.takeIf { searchWords === words } ?: CtcHotwordSearch(words.mapNotNull { w ->
                sv.encode(w.text)?.let { it to if (w.user) VoiceWords.SV_USER_LAMBDA else VoiceWords.SV_CELL_LAMBDA }
            }).also { search = it; searchWords = words }
            s.search(r.frames, SenseVoiceCtc.BLANK)
        }
        return cleanSenseVoiceText(sv.text(ids), r.lang, keepMarks = true).trim()
    }

    private fun greedy(frames: List<CtcHotwordSearch.Frame>): IntArray {
        val ids = ArrayList<Int>(); var prev = -1
        for (f in frames) { val id = f.ids[0]; if (id != prev && id != SenseVoiceCtc.BLANK) ids.add(id); prev = id }
        return ids.toIntArray()
    }

    override fun close() { if (ctcLazy.isInitialized()) ctc.close() }
}
