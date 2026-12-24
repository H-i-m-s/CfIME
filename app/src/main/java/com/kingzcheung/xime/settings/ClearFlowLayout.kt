package com.kingzcheung.xime.settings

/**
 * ClearFlow 五排滑行字母布局：中央 4-6-6-6-4 五排字母，左右各一列功能侧栏，四角固定 `! ? , .` 四个锚点。
 *
 * 布局由作者声明为公有领域（public domain），源自 CHI 2015 关于手势输入清晰度的优化研究，后被 Gboard 等
 * 键盘采用。作为内置预设与其他内置排列一样在构建期从雾凇拼音生成独立方案，经 [LetterLayouts] 同时供英文、
 * 日语罗马字与双拼、码表逐字母方案选用；内置角标与长按项跟字母走，落点校准使用独立的第四根 `kb/clearflow`。
 */
internal object ClearFlowLayout {
    const val ID = "pinyin_clearflow"
    val preset = CustomKeyboardLayout(
        ID, "ClearFlow", LetterFrameTemplate.CLEARFLOW_GRID.defaultLetterRows,
        redMoved = false, frameId = LetterFrameTemplate.CLEARFLOW_GRID.storageId,
    )
}
