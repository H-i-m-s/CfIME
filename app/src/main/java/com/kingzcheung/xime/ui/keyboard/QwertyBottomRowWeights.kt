package com.kingzcheung.xime.ui.keyboard

internal data class QwertyBottomRowWeights(
    val mode: Float, val punctuation: Float, val space: Float, val language: Float, val enter: Float,
    /** 底排画几个模式键：标准档 !@# 与 123 各一个，紧凑档只剩一个 123。 */
    val modeCount: Int = 2,
) {
    val total: Float get() = mode * modeCount + punctuation + space + language + enter
    companion object {
        // 总权重10：逗号、地球各占1个字母键；符号/数字入口各加宽20%。
        val Standard = QwertyBottomRowWeights(1.2f, 1f, 3.9f, 1f, 1.7f)
        // 紧凑一行（「底部留白快捷按钮 › 紧凑一行」）：!@# 并入 123、不画语言切换键；
        // 123 与回车等宽（1.8），空格延长并在两侧保持对称居中，总重仍是 10。
        val Compact = QwertyBottomRowWeights(1.8f, 1f, 5.4f, 0f, 1.8f, modeCount = 1)
        val Legacy = QwertyBottomRowWeights(0.7f, 0.6f, 3f, 0.8f, 1.2f)
    }
}
