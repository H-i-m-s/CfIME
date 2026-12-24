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
 * Built-in letter arrangements: QWJRTK, Cyletix10, Colemak, Typewise and ClearFlow. Each one is a pinyin
 * schema generated from rime_ice at build time (build-logic/tasks-chinese.gradle.kts) and, through
 * [LetterLayouts], also an arrangement for English, Japanese romaji and Chinese double pinyin and code
 * tables (五笔 and imported tables). Adding one here adds it to all of them. ClearFlow's five-row
 * template keeps its swipe hints with their letters and its tap calibration on its own `kb/clearflow` root.
 */
internal object BuiltinLetterLayouts {
    val all: List<CustomKeyboardLayout> = listOf(QwjrtkLayout.preset, Cyletix10Layout.preset, ColemakLayout.preset,
        TypewiseLayout.preset, ClearFlowLayout.preset)
    val ids: Set<String> = all.mapTo(linkedSetOf()) { it.id }
    fun find(id: String): CustomKeyboardLayout? = all.firstOrNull { it.id == id }
}
