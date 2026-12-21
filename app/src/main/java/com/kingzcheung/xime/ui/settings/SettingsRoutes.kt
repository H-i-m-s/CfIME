package com.kingzcheung.xime.ui.settings

object SettingsRoutes {
    const val HardwareKeyboard = "hardware_keyboard"
    const val Main = "main"
    const val Schema = "schema"
    /** 「已安装的方案」并直接开始选文件导入（语言与方案页的「导入方案」）。 */
    const val SchemaImport = "schema_import"
    const val DoublePinyin = "double_pinyin"
    const val AuxCode = "aux_code"
    const val ChineseInput = "chinese_input"
    const val EnglishInput = "english_input"
    const val JapaneseInput = "japanese_input"
    const val Market = "market"
    const val MarketPlugins = "market?tab=2"
    /** 插件源页：插件市场里那份订阅列表的管理入口。 */
    const val PluginSources = "plugin_sources"
    const val ModelLocal = "model_local"
    const val SchemaMarketDetail = "schema_market_detail/{schemeId}"
    const val ModelMarketDetail = "model_market_detail/{modelId}"
    const val PluginDetail = "plugin_detail/{pluginId}"
    const val Theme = "theme"
    /**
     * 「完整主题与外观设置」：分区屏的主题材质已接入深浅色、配色切换、视觉样式、按键形状与玻璃，
     * 但配色方案预览卡、桌面图标（图标设置）与玻璃参数面板仍只在这页，因此保留出口与路由。
     */
    fun themeDetailed(): String = "$Theme?detailed=true"
    const val KeyboardVisualStudio = "keyboard_visual_studio"
    const val Zone = "zone/{zone}"
    const val KeyEffect = "key_effect"

    fun zone(zone: String, tab: String? = null): String =
        if (tab.isNullOrBlank()) "zone/$zone" else "zone/$zone?tab=$tab"
    const val Performance = "performance"
    const val LayoutDisplay = "layout_display"
    const val Dictionary = "dictionary"
    const val DictContribute = "dict_contribute"
    const val TypoReport = "typo_report"
    const val CellDictionaries = "cell_dictionaries"
    const val Plugins = "plugins"
    const val PluginSettings = "plugin_settings"
    const val SmartPrediction = "smart_prediction"
    /** 「不再推荐的搭配」：长按联想词选过「不再推荐」的搭配，可以查看和撤销。 */
    const val BlockedAssociations = "blocked_associations"
    const val SpeechToText = "speech_to_text"
    const val About = "about"
    const val StorageSpace = "storage_space"
    const val SetupGuide = "setup_guide"
    const val Privacy = "privacy"
    const val Licenses = "licenses"
    const val Credits = "credits"
    const val ReleaseNotes = "release_notes"
    const val LogViewer = "log_viewer"
    const val Feedback = "feedback"
    const val HandwritingTraining = "handwriting_training"
    const val HandwritingContribute = "handwriting_contribute"
    const val GlideContribute = "glide_contribute"
    const val Handwriting = "handwriting_settings"
    const val ClipboardSync = "clipboard_sync"
    const val ClipboardGroups = "clipboard_groups"
    const val ClipboardPanel = "clipboard_panel"
    const val Backup = "backup"
    const val WebDav = "webdav_sync"
    const val RimeFileBrowser = "rime_file_browser"
    const val KeyboardResize = "keyboard_resize"
    /** 「面板高度」：手写、剪贴板、表情等页面各自比主体键盘高多少。 */
    const val PanelHeight = "panel_height"
    const val ToolbarArrange = "toolbar_arrange"
    /** 「按键技巧」页（原来挂在布局页 layout_display?page=key_tips）。 */
    const val KeyTips = "key_tips"
    /** 功能亮点速览：安装后随时回看各功能卡片，点卡片可直达对应设置。 */
    const val FeatureHighlights = "feature_highlights"
    const val TypingStats = "typing_stats"
    const val TypingMonthlyReport = "typing_monthly_report"
    /** 按键落点校准的学习情况：这套键盘的样本数、每颗键学到的落点、柔和度，以及清除。 */
    const val TapFieldPanel = "tap_field_panel"
    const val Other = "other_settings"
}
