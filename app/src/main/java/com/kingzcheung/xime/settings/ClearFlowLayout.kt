package com.kingzcheung.xime.settings

/**
 * ClearFlow 五排字母布局：4-6-6-6-4 的中央 6 列，左右各 1 列功能栏，四角固定 `! ? , .` 四个锚点。
 *
 * 目前只是可查找的模板预设（[BuiltinLetterLayouts.templatePresets]）：键盘渲染与编辑器在后续单完成前，
 * 不放进公开可选清单 [BuiltinLetterLayouts.all]，免得用户提前选到还画不出来的布局。
 */
internal object ClearFlowLayout {
    const val ID = "pinyin_clearflow"
    val preset = CustomKeyboardLayout(
        ID, "ClearFlow", LetterFrameTemplate.CLEARFLOW_GRID.defaultLetterRows,
        redMoved = false, frameId = LetterFrameTemplate.CLEARFLOW_GRID.storageId,
    )
}
