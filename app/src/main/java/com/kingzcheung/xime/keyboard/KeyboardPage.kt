package com.kingzcheung.xime.keyboard

const val HANDWRITING_SCHEMA_ID = "handwriting"

sealed interface KeyboardPage {
    data class Main(val type: MainType) : KeyboardPage
    data class Panel(val type: PanelType, val returnTo: MainType) : KeyboardPage
    data class Overlay(
        val route: OverlayRoute,
        val backStack: List<OverlayRoute>,
        val behind: KeyboardPage,
        // Symbols return to text even if another tool is opened before the overlay closes.
        // Keep that destination separate from the surface drawn beneath the reveal.
        val returnToTextOnClose: Boolean = false,
    ) : KeyboardPage {
        val isLeaf: Boolean get() = backStack.isEmpty()
    }
}

/** A late engine preparation updates the backing keyboard, not a tool opened in this editor. */
internal fun KeyboardPage.afterEditorPreparation(preparedPage: KeyboardPage): KeyboardPage =
    if (this is KeyboardPage.Overlay) copy(behind = preparedPage) else preparedPage

enum class MainType {
    FULL,
    HANDWRITING,
    STROKE,
    VOICE,
}

enum class PanelType {
    NUMBER,
    COMMON_SYMBOL,
}

sealed interface OverlayRoute {
    data object Menu : OverlayRoute
    data object Ocr : OverlayRoute
    data object SchemaList : OverlayRoute
    data class Clipboard(val tab: Int = 0, val phrases: Boolean = false) : OverlayRoute
    data object ToolbarCustomize : OverlayRoute
    data class SplitWords(val text: String) : OverlayRoute
    data class ClipboardTranslate(val text: String) : OverlayRoute
    data object Symbol : OverlayRoute
    data object Emoji : OverlayRoute
    data object Edit : OverlayRoute
    data object ToolPanel : OverlayRoute
    /** 本地皮肤保存位快速切换面板（工具栏 / 菜单的「皮肤」按钮打开）。 */
    data object SkinPicker : OverlayRoute
}

/** 手势配置 `switch_route: <value>` 到覆盖面板路由：26/14 键与九键/笔画共用一份映射。 */
fun switchRouteOverlay(value: String): OverlayRoute? = when (value) {
    "emoji" -> OverlayRoute.Emoji
    "symbol" -> OverlayRoute.Symbol
    "clipboard" -> OverlayRoute.Clipboard(0)
    else -> null
}
