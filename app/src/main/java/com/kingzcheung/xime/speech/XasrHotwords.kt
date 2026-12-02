package com.kingzcheung.xime.speech

import java.io.File
import java.util.Locale

/**
 * 离线 X-ASR（sherpa-onnx Transducer）小词表热词编译工具：
 *
 * - 读取模型自带的 `tokens.txt`，逐词校验并切分为模型词表中真实存在的 token 序列（空格分隔），
 *   无需 `bpe.vocab`，也不会产生 OOV 崩溃或告警。
 * - 只保留 2..12 个 token 的短专名，默认最多 16 条，配合 `modified_beam_search`（beam=4、weight=1.0）
 *   在松手后的二遍定稿阶段提升个人专名与术语命中率，不影响边说边出字的首遍速度。
 */
internal object XasrHotwords {
    internal const val MAX_HOTWORDS = 16
    internal const val MIN_TOKENS = 2
    internal const val MAX_TOKENS = 12
    internal const val DEFAULT_BEAM_SIZE = 4
    internal const val DEFAULT_HOTWORDS_SCORE = 1.0f
    private const val SENTENCEPIECE_SPACE = "\u2581"

    fun parseTokens(tokensFile: File): Set<String> {
        if (!tokensFile.isFile) return emptySet()
        val out = HashSet<String>(8192)
        runCatching {
            tokensFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (raw in lines) {
                    val line = raw.trimEnd('\r', '\n')
                    if (line.isEmpty()) continue
                    val sep = line.lastIndexOf(' ')
                    val tok = if (sep > 0) line.substring(0, sep) else line
                    if (tok.isNotEmpty()) out.add(tok)
                }
            }
        }
        return out
    }

    /**
     * 将单个词按 [tokens] 切分为空格分隔的合法 token 行；任一部分无法被模型词表表示时返回 null。
     */
    fun formatHotword(word: String, tokens: Set<String>): String? {
        val trimmed = word.trim()
        if (trimmed.isEmpty() || tokens.isEmpty()) return null
        val out = ArrayList<String>(8)
        var i = 0
        while (i < trimmed.length) {
            val ch = trimmed[i]
            when {
                ch.isWhitespace() -> i++
                isHan(ch) -> {
                    val s = ch.toString()
                    if (s !in tokens) return null
                    out.add(s)
                    i++
                }
                isAsciiAlnum(ch) -> {
                    val start = i
                    while (i < trimmed.length && isAsciiAlnum(trimmed[i])) i++
                    val run = trimmed.substring(start, i)
                    val pieces = segmentAsciiRun(run, tokens) ?: return null
                    out.addAll(pieces)
                }
                else -> return null
            }
        }
        if (out.size !in MIN_TOKENS..MAX_TOKENS) return null
        return out.joinToString(" ")
    }

    private fun segmentAsciiRun(run: String, tokens: Set<String>): List<String>? {
        // 兼容不同导出模型的大小写规范（全大写、原样、全小写）。
        val variants = linkedSetOf(run.uppercase(Locale.US), run, run.lowercase(Locale.US))
        for (variant in variants) {
            val matched = greedyMatchAscii(variant, tokens)
            if (matched != null) return matched
        }
        return null
    }

    private fun greedyMatchAscii(text: String, tokens: Set<String>): List<String>? {
        val out = ArrayList<String>(text.length)
        var pos = 0
        while (pos < text.length) {
            var found: String? = null
            var foundEnd = pos
            val maxEnd = minOf(text.length, pos + 16)
            for (end in maxEnd downTo pos + 1) {
                val sub = text.substring(pos, end)
                if (pos == 0) {
                    val withSp = SENTENCEPIECE_SPACE + sub
                    if (withSp in tokens) {
                        found = withSp
                        foundEnd = end
                        break
                    }
                }
                if (sub in tokens) {
                    found = sub
                    foundEnd = end
                    break
                }
            }
            if (found == null) return null
            out.add(found)
            pos = foundEnd
        }
        return out
    }

    /**
     * 按 [tokensFile] 编译最多 [maxHotwords] 条有效热词并原子写入 `<cacheDir>/xasr_hotwords.txt`。
     * 无有效热词时返回 null（调用方保持 greedy_search，零额外开销）。
     */
    fun buildHotwordsFile(
        cacheDir: File,
        tokensFile: File,
        candidates: List<String>,
        maxHotwords: Int = MAX_HOTWORDS,
    ): File? {
        if (candidates.isEmpty() || !tokensFile.isFile) return null
        val tokens = parseTokens(tokensFile)
        if (tokens.isEmpty()) return null
        val lines = ArrayList<String>(minOf(maxHotwords, candidates.size))
        val seen = HashSet<String>()
        for (word in candidates) {
            if (lines.size >= maxHotwords) break
            val formatted = formatHotword(word, tokens) ?: continue
            if (seen.add(formatted)) lines.add(formatted)
        }
        val target = File(cacheDir, "xasr_hotwords.txt")
        if (lines.isEmpty()) {
            runCatching { target.delete() }
            return null
        }
        return runCatching {
            cacheDir.mkdirs()
            val tmp = File(cacheDir, "xasr_hotwords.txt.tmp")
            tmp.writeText(lines.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
            target.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    private fun isHan(ch: Char): Boolean = ch in '\u3400'..'\u4DBF' || ch in '\u4E00'..'\u9FFF'
    private fun isAsciiAlnum(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'
}
