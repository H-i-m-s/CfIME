package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.kingzcheung.xime.data.PluginEmojiTab
import com.kingzcheung.xime.expression.ExpressionKind
import com.kingzcheung.xime.plugin.core.api.PluginIcon
import com.kingzcheung.xime.service.ToolPanelEditTextHolder

// 面板控件的尺寸不在这里写：一级行、二级行、分类项、字号、短横线、图标都在 PanelControlMetrics.kt 那一处定，
// 表情面板和剪贴板面板读同一份，用到的地方换成 dp / sp。

/** 搜索态里那句提示、「最近」为空时那句提示用的都是主题字色的一半，这里说的是同一个色。 */
private fun quietColor(textColor: Color): Color = textColor.copy(alpha = .5f)

/** 表情、颜文字页右下角的两个浮键：删除在上、回车在下，叠成网格最右一列里的两格。 */
internal val ExpressionFloatingKeyGap = 2.dp

/** 一列表情格的宽高：宽是一格的宽，高是网格的行高，键间距就是网格的行间距。 */
internal data class ExpressionFloatingMetrics(
    val keyWidth: Dp,
    val keyHeight: Dp,
    val gap: Dp = ExpressionFloatingKeyGap,
) {
    /** 两个键连同中间的空隙压住网格底部的高度（正好两排）：网格末尾照着它让位，列表末尾留出这么高。 */
    val band: Dp get() = keyHeight * 2 + gap

    /** 图标跟着格子放大（约格高的 44%），小面板也不至于小到看不清。 */
    val iconSize: Dp get() = (keyHeight.value * 0.44f).coerceIn(18f, 30f).dp
}

/**
 * 按网格区域（去掉左右内边距后的宽高，也就是表情页拿到的尺寸）算一格的宽高：
 * 列数、行高取 [emojiGridGeometry]，列宽是网格宽减去列间空隙再平分。浮键按当前面板尺寸算一次，切页不变。
 */
internal fun expressionFloatingMetrics(gridWidthDp: Float, gridHeightDp: Float): ExpressionFloatingMetrics {
    val grid = emojiGridGeometry(gridWidthDp, gridHeightDp)
    val columns = grid.columns.coerceAtLeast(1)
    val width = gridWidthDp.coerceAtLeast(1f)
    val cellWidth = ((width - ExpressionFloatingKeyGap.value * (columns - 1)) / columns).coerceAtLeast(1f)
    return ExpressionFloatingMetrics(cellWidth.dp, grid.rowHeightDp.dp)
}

/** 浮键删除键要的回调：上屏动作走按键路由，音效和振动只在按下、抬起时给一次。 */
internal class ExpressionDeleteActions(
    val onKey: (String) -> Unit,
    val onPressDown: (() -> Unit)? = null,
    val onRelease: (() -> Unit)? = null,
)

/** 搜索条的提示语：没打字时在输入框里淡色显示。 */
internal const val EXPRESSION_SEARCH_HINT = "搜索 Emoji、颜文字、表情包"

/**
 * 一级行里的一项：内置两页带类型（搜索态靠它判断收窄到哪一类），插件页签带图标。
 * [tag] 是给仪器测试找节点用的固定标签，内置两页跟以前一模一样。
 */
internal data class ExpressionModeEntry(
    val id: String,
    val label: String,
    val tag: String,
    val kind: ExpressionKind? = null,
    val icon: PluginIcon? = null,
)

/** 一级行的页签：内置两页在前，插件声明的页签按它们的顺序接在后面；没插件时就是原来那两个。 */
internal fun expressionModeEntries(pluginTabs: List<PluginEmojiTab>): List<ExpressionModeEntry> =
    listOf(
        ExpressionModeEntry(EXPRESSION_TAB_EMOJI, "Emoji", "expression-emoji", kind = ExpressionKind.Emoji),
        ExpressionModeEntry(EXPRESSION_TAB_KAOMOJI, "颜文字", "expression-kaomoji", kind = ExpressionKind.Kaomoji),
    ) + pluginTabs.map { tab ->
        ExpressionModeEntry(tab.id, tab.name, "expression-plugin-tab:${tab.id}", icon = tab.icon)
    }

/**
 * 顶部第一行：一级页签（内置的表情、颜文字，后面接插件声明的页签）单独排一行，各页共用，只画一次。
 * 页签占左边那段可横向滚动的区域，右端固定一个放大镜；页签再多也只挤自己的滚动区，不会把放大镜压变形。
 *
 * 搜索态里内置两个页签是「收窄到哪一类」（[chosenKind]）：都不选就是全部，所以两个都不亮。
 */
@Composable
internal fun ExpressionModeBar(
    entries: List<ExpressionModeEntry>,
    /** 不在搜索态时选中的页签标识；搜索态按 [chosenKind] 亮，这个值不用。 */
    selectedTabId: String?,
    searchOpen: Boolean,
    /** 搜索态里收窄到的类型；null = 都没选。不在搜索态时不用。 */
    chosenKind: ExpressionKind?,
    textColor: Color,
    accentColor: Color,
    onSelect: (ExpressionModeEntry) -> Unit,
    onSearchToggle: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = PANEL_TOP_ROW_HEIGHT_DP.dp)
        .padding(horizontal = 4.dp).testTag("expression-modes"),
        verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            items(entries, key = { it.id }) { entry ->
                val chosen = if (searchOpen) entry.kind != null && entry.kind == chosenKind
                    else entry.id == selectedTabId
                ExpressionModeTab(entry.label, chosen, textColor, accentColor,
                    Modifier.testTag(entry.tag), icon = entry.icon) { onSelect(entry) }
            }
        }
        // 放大镜：点一下进搜索态，搜索态里再点一下退回。圆角、按下反馈都和一级页签一致。
        Box(Modifier.width(PANEL_TOUCH_TARGET_DP.dp).height(PANEL_TOP_ROW_HEIGHT_DP.dp).testTag("expression-search")
            .clip(RoundedCornerShape(8.dp))
            .semantics { contentDescription = if (searchOpen) "退出搜索" else "搜索表情" }
            .clickable(role = Role.Button, onClick = onSearchToggle),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Search, null, Modifier.size(PANEL_ICON_DP.dp), tint = textColor.copy(alpha = .6f))
        }
    }
}

/**
 * 搜索态的搜索条：贴在主键盘正上方一行，左端是搜索框（没字时一行淡色提示），右端关闭。
 *
 * 搜索框就是键盘自己的输入框：主键盘打的字经 [ToolPanelEditTextHolder] 打进来，不上屏到背后的应用
 * （输入目标见 InputTarget.EmojiSearch）。做法照工具面板那个输入框：同一个持有者、同一个焦点回调、
 * 同样单行不换行；没字时提示就用原生 hint。
 */
@Composable
internal fun ExpressionSearchBar(
    textColor: Color,
    onTextChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    // 输入框只建一次，回调后来换了也照着最新的走。
    val change = rememberUpdatedState(onTextChange)
    val focus = rememberUpdatedState(onFocusChange)
    Row(Modifier.fillMaxWidth().height(EXPRESSION_SEARCH_BAR_HEIGHT.dp).testTag("expression-search-bar")
        .padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AndroidView(
            factory = { context -> expressionSearchField(context, textColor,
                onFocusChange = { focus.value(it) }, onTextChange = { change.value(it) }) },
            update = { field ->
                // 焦点跑去了别处（点了结果格、点了应用输入框）：拿回来，接着打的字还进这里。
                if (!field.hasFocus()) field.post { field.requestFocus() }
            },
            onRelease = { field ->
                // 这一行拆掉时把自己的输入框从按键路由上摘下来；输入框已经换成别人的就别动。
                if (ToolPanelEditTextHolder.editText === field) ToolPanelEditTextHolder.editText = null
            },
            modifier = Modifier.weight(1f).height(EXPRESSION_SEARCH_BAR_HEIGHT.dp),
        )
        // 关闭：和一级页签、放大镜同一份圆角与按下反馈。
        Box(Modifier.width(PANEL_TOUCH_TARGET_DP.dp).height(PANEL_TOP_ROW_HEIGHT_DP.dp).testTag("expression-search-close")
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, "关闭搜索", Modifier.size(PANEL_ICON_DP.dp),
                tint = textColor.copy(alpha = .6f))
        }
    }
}

/** 搜索条的输入框：无底、单行、没字时显示淡色提示。 */
private fun expressionSearchField(
    context: Context,
    textColor: Color,
    onFocusChange: (Boolean) -> Unit,
    onTextChange: (String) -> Unit,
): EditText = DragScrollEditText(context).apply {
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
    setTextColor(textColor.toArgb())
    setHintTextColor(quietColor(textColor).toArgb())
    hint = EXPRESSION_SEARCH_HINT
    textSize = 14f
    // 搜索框只有一行：换行不由这个框接（按键路由那边也把控制字符挡了）。
    isSingleLine = true
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
    setPadding(0, 0, 0, 0)
    // 不要编辑器动作：这一行的回车由按键路由自己处理（有拼音时把首字母落进来）。
    imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION
    onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus -> onFocusChange(hasFocus) }
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) { onTextChange(s?.toString().orEmpty()) }
    })
    ToolPanelEditTextHolder.editText = this
    // 进搜索就等在这儿：立刻拿到焦点，键盘打的第一个字就进框。
    post { requestFocus() }
}

/**
 * 表情、颜文字共用的分类栏，放在面板上面，右侧功能键不参与分类滚动。
 * 规矩（他 12-13）：从上面工具栏打开的面板（剪贴板、表情/颜文字）分类和操作栏在上面；
 * 从下面键打开的面板（符号、数字）栏在下面。
 *
 * 顶部第二行：当前模式的分类条，由各页面自己画。模式页签不在这里，也没有中间那条竖线。
 */
@Composable
internal fun ExpressionPanelBar(categories: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = PANEL_CATEGORY_ROW_HEIGHT_DP.dp).testTag("expression-controls")
        .padding(horizontal = 4.dp, vertical = PANEL_CATEGORY_ROW_PADDING_DP.dp),
        verticalAlignment = Alignment.CenterVertically) {
        categories()
    }
}

/**
 * 表情、颜文字页右下角的浮键：删除在上、回车在下，贴网格区域的右下角，各占一格表情的地方。
 * 删除键跟主键盘那个删除键同源：点按、按住连删、左右拖滑删、上下滑清空/撤回都用同一套手势和同一份设置，
 * 上下滑绑哪个动作也读同一份判定（[deleteSwipeKey]），角标文字、隐藏开关、角标不透明度照主键盘。
 * 回车键跟主键盘那个回车同源：[enterKeyText] 就是主键盘键面上的那份文字（发送、搜索、完成……），
 * 点一下按输入框动作走，「回车发送」开着、键面写着发送时就发送；那时长按才换行（[enterLongPress] 为空时长按不算点一下）。
 */
@Composable
internal fun ExpressionFloatingKeys(
    textColor: Color,
    metrics: ExpressionFloatingMetrics,
    delete: ExpressionDeleteActions,
    /** 回车键的键面文字与无障碍描述，跟主键盘回车取自同一处。 */
    enterKeyText: String,
    onEnter: () -> Unit,
    modifier: Modifier = Modifier,
    /** 回车键按下、抬起的音效与振动，同主键盘回车（动作名 "enter"）。 */
    enterPressDown: (() -> Unit)? = null,
    enterRelease: (() -> Unit)? = null,
    /** 回车键长按做的事（键面写发送时换行）；为空时长按不做事。 */
    enterLongPress: (() -> Unit)? = null,
) {
    Column(modifier.width(metrics.keyWidth), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        ExpressionDeleteKey(metrics, textColor, delete)
        ExpressionEnterKey(metrics, textColor, enterKeyText, onEnter, enterPressDown, enterRelease, enterLongPress)
    }
}

/** 删除键：手势、参数、上滑下滑的动作、角标都沿用主键盘删除键，不自己定一套。 */
@Composable
private fun ExpressionDeleteKey(
    metrics: ExpressionFloatingMetrics,
    textColor: Color,
    delete: ExpressionDeleteActions,
) {
    val preferences = LocalKeyboardInputPreferences.current
    val startDeleteDrag = LocalDeleteDrag.current
    var pressed by remember { mutableStateOf(false) }
    // 上滑下滑的预览位置跟着手指走（从起手那一侧往键中央移），在主键盘上就是这个动效。
    var preview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    // 手势协程活过重组，每次按下时读最新的那套动作（设置改了也跟着变）。
    val actions by rememberUpdatedState(RepeatingKeyActions(
        onTap = { delete.onKey("delete") },
        onPress = { pressed = true; delete.onPressDown?.invoke() },
        onRelease = { pressed = false; delete.onRelease?.invoke() },
        onPreview = { state -> preview = state.keyFlick },
        // 按住不放：按「长按删除速度」连删。
        onRepeat = { delete.onKey("delete") },
        // 上下滑清空、撤回：和主键盘删除键同一个判定，不再自己推方向。
        onUp = { delete.onKey(preferences.deleteSwipeUpKey) },
        onDown = { delete.onKey(preferences.deleteSwipeDownKey) },
        upLabel = "上滑" + deleteSwipeActionName(preferences.deleteSwipeUpKey),
        downLabel = "下滑" + deleteSwipeActionName(preferences.deleteSwipeDownKey),
        startDeleteDrag = startDeleteDrag,
        repeatIntervalMs = preferences.deleteRepeatSpeed.intervalMs,
        actionDistanceDp = preferences.clearSwipeDistanceDp,
    ))
    ExpressionFloatingKey(metrics, Icons.AutoMirrored.Filled.Backspace, "删除", "expression-delete", textColor,
        pressed = pressed,
        onClick = { delete.onKey("delete") },
        hint = DELETE_CLEAR_HINT,
        preview = preview,
        modifier = Modifier.pointerInput(Unit) { detectRepeatingKeyGestures { actions } })
}

/** 角标、预览上写的动作名：清空、撤回。 */
private fun deleteSwipeActionName(key: String): String = if (key == "clear_all") "清空" else "撤回"

/**
 * 回车键：键面文字、按下反馈、长按换行都由调用方按主键盘回车那套给过来，这里只管画和收手势。
 * 按下时底色变深（跟主键盘一样手指按着就是按下的样子），音效与振动也只在按下、抬起各给一次。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ExpressionEnterKey(
    metrics: ExpressionFloatingMetrics,
    textColor: Color,
    enterKeyText: String,
    onEnter: () -> Unit,
    onPressDown: (() -> Unit)?,
    onRelease: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
) {
    // 按下、抬起靠这个交互源报上来：按着是按下，抬起或取消都算松开。
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressDown by rememberUpdatedState(onPressDown)
    val release by rememberUpdatedState(onRelease)
    LaunchedEffect(interaction) {
        interaction.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> pressDown?.invoke()
                is PressInteraction.Release, is PressInteraction.Cancel -> release?.invoke()
            }
        }
    }
    ExpressionFloatingKey(metrics, Icons.AutoMirrored.Filled.KeyboardReturn, enterKeyText, "expression-enter", textColor,
        pressed = pressed, onClick = onEnter,
        hint = enterKeyText,
        modifier = Modifier.combinedClickable(interactionSource = interaction, indication = LocalIndication.current,
            role = Role.Button, onLongClick = onLongPress, onClick = onEnter))
}

@Composable
private fun ExpressionFloatingKey(
    metrics: ExpressionFloatingMetrics,
    icon: ImageVector,
    description: String,
    tag: String,
    tint: Color,
    pressed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 角标文字（删除键的「清空」）：贴在键的顶部中间，颜色、隐藏开关都跟主键盘功能键一致。 */
    hint: String? = null,
    /** 上下滑的预览：跟着手指从起手一侧往键中央移、由小变大，图标同步淡出。 */
    preview: KeyFlickPreview? = null,
) {
    val colors = keyboardCardColors()
    val preferences = LocalKeyboardInputPreferences.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(10.dp)
    val widthDp = metrics.keyWidth.value
    val heightDp = metrics.keyHeight.value
    // 角标、预览的字号跟主键盘功能键同一套算法，只是键更小，结果也更小。
    val hintSizeSp = 10f * adaptiveHintScale(keyContentScale(widthDp, heightDp))
    val progress = preview?.progress ?: 0f
    Box(Modifier.size(metrics.keyWidth, metrics.keyHeight).testTag(tag)
        .shadow(2.dp, shape).clip(shape)
        .background(if (pressed) colors.card.copy(alpha = .82f) else colors.card)
        // 压在表情格上：加一圈细边，深浅主题下都看得出这是一块按键。
        .border(1.dp, tint.copy(alpha = .18f), shape)
        .then(modifier)
        .semantics {
            role = Role.Button
            contentDescription = description
            onClick(label = description) { onClick(); true }
        },
        contentAlignment = Alignment.Center) {
        // 和主键盘一样：滑到能触发的距离时，图标淡出，预览字移到键中间。
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - progress }, contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(metrics.iconSize), tint = tint)
            // 键小，角标放顶部中间、跟图标上下错开，不跟中间的图标抢位置。滑动预览已经写同一字时不再重画。
            if (hint != null && preview?.text != hint && !preferences.hideFunctionKeyHints) {
                Text(hint,
                    color = keyHintColor(tint, preferences.frostedGlass, .5f, preferences.cornerHintOpacity),
                    fontSize = hintSizeSp.sp,
                    lineHeight = (hintSizeSp * 1.2f).sp,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 1.dp)
                        .testTag("$tag-hint"))
            }
        }
        preview?.let {
            KeyFlickLabel(it, tint, widthDp, heightDp, hintSizeSp,
                keyLabelSizeSp(it.text, KeyboardKeyMetrics.LabelSize.value, widthDp, heightDp, density.fontScale))
        }
    }
}

/** 一级页签：还是原来的胶囊底，选中半透明强调色，未选中透明。插件页签多了个图标，内置两页跟以前一样。 */
@Composable
internal fun ExpressionModeTab(label: String, chosen: Boolean, textColor: Color, accentColor: Color,
    modifier: Modifier = Modifier, description: String = label, icon: PluginIcon? = null, onClick: () -> Unit) {
    Box(modifier.heightIn(min = PANEL_CAPSULE_MIN_HEIGHT_DP.dp).widthIn(min = 28.dp).clip(RoundedCornerShape(8.dp))
        .background(if (chosen) accentColor.copy(alpha = .22f) else Color.Transparent)
        .semantics { selected = chosen; contentDescription = description }
        .clickable(role = Role.Tab, onClick = onClick)
        .padding(horizontal = PANEL_LABEL_HORIZONTAL_PADDING_DP.dp, vertical = PANEL_CATEGORY_ROW_PADDING_DP.dp),
        contentAlignment = Alignment.Center) {
        if (icon == null) {
            Text(label, color = textColor, fontSize = PANEL_LABEL_SIZE_SP.sp,
                lineHeight = PANEL_LABEL_LINE_HEIGHT_SP.sp, maxLines = 1)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ExpressionModeTabIcon(icon, textColor)
                Text(label, color = textColor, fontSize = PANEL_LABEL_SIZE_SP.sp,
                    lineHeight = PANEL_LABEL_LINE_HEIGHT_SP.sp, maxLines = 1)
            }
        }
    }
}

/** 插件页签的图标：有图片资源就用图片，没有就用插件给的文字图标；两者都没有就不画。 */
@Composable
private fun ExpressionModeTabIcon(icon: PluginIcon, textColor: Color) {
    val asset = icon.assetName
    val glyph = icon.text
    when {
        asset != null -> AsyncImage(asset, null, Modifier.size(PANEL_TOOL_ICON_DP.dp),
            contentScale = ContentScale.Fit)
        glyph != null -> Text(glyph, color = textColor, fontSize = PANEL_LABEL_SIZE_SP.sp,
            lineHeight = PANEL_LABEL_LINE_HEIGHT_SP.sp, maxLines = 1)
    }
}

/**
 * 二级分类：选中时文字用强调色，文字下面一条跟文字等宽的短横线；未选中只有文字。
 * 外层按文字宽度收紧，横线铺满就是文字的宽度，选中与否都不跳位。
 */
@Composable
internal fun ExpressionCategoryTab(label: String, chosen: Boolean, textColor: Color, accentColor: Color,
    modifier: Modifier = Modifier, description: String = label, onClick: () -> Unit) {
    Column(modifier.heightIn(min = PANEL_CATEGORY_ITEM_HEIGHT_DP.dp).width(IntrinsicSize.Max)
        .semantics { selected = chosen; contentDescription = description }
        .clickable(role = Role.Tab, onClick = onClick)
        .padding(horizontal = PANEL_LABEL_HORIZONTAL_PADDING_DP.dp, vertical = PANEL_CATEGORY_ROW_PADDING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text(label, color = if (chosen) accentColor else textColor,
            fontSize = PANEL_LABEL_SIZE_SP.sp, lineHeight = PANEL_LABEL_LINE_HEIGHT_SP.sp, maxLines = 1)
        // 外层已经按文字宽度收紧，横线铺满就是跟文字一样长；上边距就是跟文字的距离（跟字号等比）。
        Box(Modifier.padding(top = PANEL_UNDERLINE_GAP_DP.dp).fillMaxWidth()
            .height(PANEL_UNDERLINE_THICKNESS_DP.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(if (chosen) accentColor else Color.Transparent))
    }
}

/** 表情、颜文字、符号面板“最近”为空时同一句式、同一颜色（主题字色的一半）。 */
@Composable
internal fun PanelEmptyHint(text: String, textColor: Color, modifier: Modifier = Modifier) {
    Box(modifier.testTag("panel-empty-hint"), contentAlignment = Alignment.Center) {
        Text(text, color = textColor.copy(alpha = .5f), fontSize = 14.sp)
    }
}
