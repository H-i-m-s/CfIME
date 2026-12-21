package com.kingzcheung.xime.keyboard

/**
 * 能单独调高度的面板：手写、语音、数字页这些铺满键区的页面。
 * 高度按「相对主体键盘高度的百分比」记，100 就是和主体键盘一样高，115 是比主体高 15%。
 * 枚举名写成小写下划线，之后按名字存进设置；[label] 是设置页上的名字，[effect] 是那一条下面的一句话。
 * 主体键盘自己（含笔画输入）不在里面，它们的高度由拖动决定。
 */
enum class KeyboardPanel(
    val label: String,
    val effect: String,
    val defaultPercent: Int = 100,
    val minPercent: Int = 100,
    val maxPercent: Int = 160,
    val stepPercent: Int = 5,
) {
    handwriting("手写", "写字的地方变大", defaultPercent = 115, maxPercent = 200),
    voice("语音", "波形区变大"),
    number_page("数字页", "按键变大"),
    common_symbol_page("常用符号页", "按键变大"),
    menu("菜单", "格子变大"),
    emoji("表情", "每屏多一行左右", maxPercent = 150),
    symbol("符号", "格子变大，超过大约 288dp 后留白"),
    edit("编辑方向键", "格子变大"),
    schema_list("输入方式列表", "条目变大"),
    clipboard("剪贴板", "打开时能看到更多条"),
    ocr("拍照识别", "取景框变大"),
    toolbar_arrange("工具栏排列", "内容区变大"),
    split_words("拆词", "内容区变大"),
    plugin_panel("插件面板", "内容区变大");

    /** 滑条的两头。 */
    val percentRange: IntRange get() = minPercent..maxPercent

    /** 存进设置又被改坏的值，读出来先按滑条范围夹一次。 */
    fun clampPercent(percent: Int): Int = percent.coerceIn(minPercent, maxPercent)
}

/**
 * 键盘停在哪一页就调哪个面板的高度。主键盘自身和笔画输入画在主体键区上，没有独立高度，返回 null。
 * 覆盖层盖在别的页面之上，按最上面那一层算。
 */
fun KeyboardPage.panelForHeight(): KeyboardPanel? = when (this) {
    is KeyboardPage.Main -> when (type) {
        MainType.FULL, MainType.STROKE -> null
        MainType.HANDWRITING -> KeyboardPanel.handwriting
        MainType.VOICE -> KeyboardPanel.voice
    }
    is KeyboardPage.Panel -> when (type) {
        PanelType.NUMBER -> KeyboardPanel.number_page
        PanelType.COMMON_SYMBOL -> KeyboardPanel.common_symbol_page
    }
    is KeyboardPage.Overlay -> when (route) {
        OverlayRoute.Menu -> KeyboardPanel.menu
        OverlayRoute.Emoji -> KeyboardPanel.emoji
        OverlayRoute.Symbol -> KeyboardPanel.symbol
        OverlayRoute.Edit -> KeyboardPanel.edit
        OverlayRoute.SchemaList -> KeyboardPanel.schema_list
        OverlayRoute.Ocr -> KeyboardPanel.ocr
        OverlayRoute.ToolbarCustomize -> KeyboardPanel.toolbar_arrange
        OverlayRoute.ToolPanel -> KeyboardPanel.plugin_panel
        // 皮肤选择是铺满键区的格子面板，高度跟「菜单」同一档（格子变大）。
        OverlayRoute.SkinPicker -> KeyboardPanel.menu
        is OverlayRoute.Clipboard -> KeyboardPanel.clipboard
        is OverlayRoute.ClipboardTranslate -> KeyboardPanel.plugin_panel
        is OverlayRoute.SplitWords -> KeyboardPanel.split_words
    }
}
