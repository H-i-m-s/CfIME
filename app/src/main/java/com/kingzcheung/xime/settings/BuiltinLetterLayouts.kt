package com.kingzcheung.xime.settings

/** Colemak on a phone: the 10/10/7 letter rows; ,./ stay on the control row like Cyletix10. */
internal object ColemakLayout {
    const val ID = "pinyin_colemak"
    val rows = listOf("qwfpgjluy;", "arstdhneio", "zxcvbkm").map { it.map(Char::toString) }
    val preset = CustomKeyboardLayout(ID, "Colemak", rows)
}

/** Typewise's honeycomb: four staggered rows; Shift and delete flank the third row. */
internal object TypewiseLayout {
    const val ID = "pinyin_typewise"
    val rows = LetterFrameTemplate.HONEYCOMB.defaultLetterRows
    val preset = CustomKeyboardLayout(ID, "Typewise", rows, redMoved = false)
}

/**
 * Built-in letter arrangements. Each one is a pinyin schema generated from rime_ice at build time
 * (build-logic/tasks-chinese.gradle.kts) and, through [LetterLayouts], also an arrangement for
 * English and Japanese romaji. Adding one here adds it to all three languages.
 */
internal object BuiltinLetterLayouts {
    val all: List<CustomKeyboardLayout> = listOf(QwjrtkLayout.preset, Cyletix10Layout.preset, ColemakLayout.preset,
        TypewiseLayout.preset)
    val ids: Set<String> = all.mapTo(linkedSetOf()) { it.id }
    /**
     * 可查找的预设：内置排列加上还没公开的模板预设（ClearFlow）。[find] 先认这一组，落点校准与来源名称
     * 才查得到 ClearFlow；公开可选清单 [all] 与 [ids] 暂不包含它，直到它的渲染与编辑器做完。
     */
    val templatePresets: List<CustomKeyboardLayout> = all + ClearFlowLayout.preset
    /**
     * 布局校验认的预设 id：包含还没公开进 [all] 的模板预设（ClearFlow），
     * 否则预设自己调 [CustomKeyboardLayout.valid] 会因 id 不在列表里而不通过。
     */
    val validIds: Set<String> = templatePresets.mapTo(linkedSetOf()) { it.id }
    fun find(id: String): CustomKeyboardLayout? = templatePresets.firstOrNull { it.id == id }
}
