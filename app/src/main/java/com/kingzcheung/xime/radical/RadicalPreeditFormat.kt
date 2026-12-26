package com.kingzcheung.xime.radical

/**
 * 拆字模式编码栏的纯展示逻辑：怎么把用户输入的那串字母按词典里首选条目的部件边界补上撇号，
 * 以及用户显式打了撇号后怎么把分段吻合的候选排到前面。
 *
 * 单独拆出来的原因：这两条规则都不碰 Android 与界面状态，放在这里可以由 JVM 单测直接核对，
 * 不用起服务、也不用真机。
 */

/**
 * 排序用的一条最小条目：候选字 + 它在拆字词典里的带点部件码（如 bai'shao）。
 * 不直接用 [RadicalIndex.Entry]，保持这个文件完全不依赖 Android。
 */
internal data class RadicalCodedText(val text: String, val dottedCode: String)

/**
 * 显示用编码：用户没自己打撇号时，按首选条目的带点部件码补上部件之间的撇号。
 *
 * 规则：
 * - [rawInput] 为空返回空串。
 * - [rawInput] 里已经有用户自己打的撇号：原样返回，不改用户划的边界。
 * - [topDottedCode] 为空，或它的连写串（去掉撇号）不是以 [rawInput] 开头（比如当前是更长的模糊匹配、
 *   或者前缀查询没命中原条目）：原样返回，不硬插位置不对的撇号。
 * - 否则按 [topDottedCode] 里撇号的位置把 [rawInput] 对应片段拼出来，只插落在已输入字母之间（两侧都有字母）
 *   的撇号：输入到一半（baish）时显示 bai'sh，只打了一个字母（b）时不带撇号，边界恰好落在末尾也不留悬空撇号。
 */
internal fun formatRadicalPreedit(rawInput: String, topDottedCode: String?): String {
    if (rawInput.isEmpty()) return ""
    // 用户手打的撇号永远优先：已经划好的边界原样显示。
    if (rawInput.contains('\'')) return rawInput
    val dotted = topDottedCode.orEmpty()
    if (dotted.isEmpty() || !dotted.contains('\'')) return rawInput
    if (!dotted.replace("'", "").startsWith(rawInput, ignoreCase = true)) return rawInput
    val out = StringBuilder(rawInput.length + 4)
    var letters = 0
    for (c in dotted) {
        if (c == '\'') {
            // 只在已输入字母中间插撇号：开头没有前一个字母、末尾没有后一个字母都不插。
            if (letters > 0 && letters < rawInput.length) out.append('\'')
        } else {
            if (letters >= rawInput.length) break
            out.append(rawInput[letters])
            letters++
        }
    }
    // 正常不会走到这里（上面已核对连写串以 rawInput 开头），留作兜底不截断用户输入。
    while (letters < rawInput.length) {
        out.append(rawInput[letters])
        letters++
    }
    return out.toString()
}

/**
 * 用户显式打了撇号时，把带点码与用户分段边界吻合的条目稳定地排到前面，其余条目保持原相对顺序。
 * 判定口径：[dottedCode] 以 [rawCode] 为前缀（含整串相等）——用户按词典里的真实边界打到了某个部件中间，
 * 例如 rawCode = bai's、dottedCode = bai'shao。没有撇号时顺序完全不动。
 *
 * 只排序、不过滤：同连写键下的其它条目都留着，调用方照旧去重、过字形过滤。
 * 双拼拆字的双拼带点码走同一条规则（见 RadicalDoublePinyinIndex.kt），所以按 [dottedCode] 取码抽成通用的一份。
 */
internal fun <T> rankByDottedPrefix(hits: List<T>, rawCode: String, dottedCode: (T) -> String): List<T> {
    if (!rawCode.contains('\'')) return hits
    val matched = ArrayList<T>(hits.size)
    val rest = ArrayList<T>(hits.size)
    for (hit in hits) {
        if (boundaryMatches(rawCode, dottedCode(hit))) matched += hit else rest += hit
    }
    if (matched.isEmpty()) return hits
    matched += rest
    return matched
}

internal fun rankRadicalEntries(hits: List<RadicalCodedText>, rawCode: String): List<RadicalCodedText> =
    rankByDottedPrefix(hits, rawCode) { it.dottedCode }

private fun boundaryMatches(rawCode: String, dottedCode: String): Boolean =
    dottedCode.isNotEmpty() && dottedCode.startsWith(rawCode, ignoreCase = true)
