package com.kingzcheung.xime.speech

import com.kingzcheung.xime.settings.InputLanguage

/**
 * 在线语音或插件语音失败后，这段录音交给本地模型的三种结局：
 * - [Recognized]：本地认出了文字，可以上屏；
 * - [SilentEmpty]：这段录音里没有人声（误触秒松、纯静音），也未认出文字，静默结束，不报错；
 * - [Unavailable]：确实说了话（或本地模型不可用）却没拿到文字，要把失败告诉用户。
 */
internal sealed interface LocalFallbackResult {
    data class Recognized(val text: String) : LocalFallbackResult
    data object SilentEmpty : LocalFallbackResult
    data object Unavailable : LocalFallbackResult
}

/**
 * 把一段 16 kHz 16-bit 单声道 PCM 交给本地离线模型补识别，按原始字节块分片送出（默认 100 ms 一块），
 * 不转成 List<Byte> 再切。结果分三态，由调用方决定上屏、静默结束还是报错。
 */
internal fun runLocalSpeechFallback(
    pcm: ByteArray,
    language: InputLanguage,
    localFallback: () -> AsrBackend?,
    chunkBytes: Int = BoundedFallbackPcmBuffer.FALLBACK_CHUNK_BYTES,
): LocalFallbackResult {
    if (pcm.isEmpty()) return LocalFallbackResult.SilentEmpty
    val meaningfulSpeech = hasMeaningfulSpeechAudio(pcm)
    val local = runCatching { localFallback() }.getOrNull() ?: return LocalFallbackResult.Unavailable
    return try {
        val recognized = StringBuilder()
        local.setCallbacks(onResult = { recognized.append(it) }, onPartialResult = null,
            onStateChange = {}, onError = {})
        if (!local.initialize(language) || !local.start(language)) return LocalFallbackResult.Unavailable
        feedPcmInChunks(pcm, chunkBytes) { local.processAudioChunk(it) }
        local.stop()
        val text = recognized.toString().trim()
        when {
            text.isNotEmpty() -> LocalFallbackResult.Recognized(text)
            meaningfulSpeech -> LocalFallbackResult.Unavailable
            else -> LocalFallbackResult.SilentEmpty
        }
    } catch (_: Exception) {
        if (meaningfulSpeech) LocalFallbackResult.Unavailable else LocalFallbackResult.SilentEmpty
    } finally {
        runCatching { local.release() }
    }
}

/**
 * 判断 16 kHz 16-bit 单声道 PCM 录音是否包含有效人声能量（而不是瞬时误触秒松或纯静音）：
 * 不足 280 ms 一律算没有；峰值和均方根都要过门槛，才算真的说了话。
 */
internal fun hasMeaningfulSpeechAudio(
    pcm: ByteArray,
    minBytes: Int = 16_000 * 2 * 280 / 1000,
    minPeakAmplitude: Int = 500,
    minRmsAmplitude: Double = 140.0,
): Boolean {
    if (pcm.size < minBytes) return false
    val sampleCount = pcm.size / 2
    if (sampleCount <= 0) return false
    var peak = 0
    var sumSquares = 0.0
    var i = 0
    while (i + 1 < pcm.size) {
        val lo = pcm[i].toInt() and 0xFF
        val hi = pcm[i + 1].toInt()
        val sample = (hi shl 8) or lo
        val abs = kotlin.math.abs(sample)
        if (abs > peak) peak = abs
        sumSquares += sample.toDouble() * sample.toDouble()
        i += 2
    }
    val rms = kotlin.math.sqrt(sumSquares / sampleCount)
    return peak >= minPeakAmplitude && rms >= minRmsAmplitude
}
