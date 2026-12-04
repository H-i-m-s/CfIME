package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.data.RecentUsageStore
import com.kingzcheung.xime.expression.ExpressionKind
import com.kingzcheung.xime.expression.ExpressionSearch

/**
 * 表情搜索区：键盘主体上方独立的一块，和剪贴板搜索同一个位置、同一套出现方式。
 *
 * 从下往上依次是搜索框、一级行（表情 / 颜文字，收窄用）、二级行（分类），最上面是结果区；
 * 再往下就是键盘自己的候选栏、工具栏和主键盘，它们整块留在下面，打字时候选栏照样看得见。
 *
 * 搜索框（输入那一行）在 ExpressionPanelBar 里，一级行、二级行也在那儿；查什么、怎么筛在
 * ExpressionSearchPanel 里。这一层只管把三块摞起来、定高度、管进出。
 */
@Composable
internal fun ExpressionSearchArea(
    /** 整块高度（dp）：结果区加一级二级两行加搜索框，由服务层按 ExpressionSearchHeight 算好。 */
    heightDp: Int,
    /** 屏矮：二级行收起，只留一级行和搜索框（高度里已经算过了）。 */
    compact: Boolean,
    /** 一级还没选时，二级行列哪一类的分类：进来前面板停在哪一页就列哪一页。
     *  插件页签传 null：不按类型收窄，也不列某一类的分类（搜索结果照全部列出）。 */
    pageKind: ExpressionKind?,
    textColor: Color,
    accentColor: Color,
    /** 正在拼的拼音（回显串）：在结果区里读，按一下键只重组结果区。 */
    composing: () -> String,
    /** 点过的颜文字还记着这串：删除时整串一起删（和面板里点一样）。 */
    pickedKaomoji: ArrayDeque<String>,
    /** 点了一条结果：字进应用（这时键盘的输入框指着搜索框，得走服务层那条专路）。 */
    onPick: (String) -> Unit,
    onHapticFeedback: (() -> Unit)?,
    onFocusChange: (Boolean) -> Unit,
    /** 关闭、或再点一次放大镜：收起搜索区，表情面板回到进来前的样子。 */
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    // 搜索索引就在这一块里用：在的时候一直在，关掉一分钟后再丢掉。面板进来时已经预读过，这里通常立刻能用。
    DisposableEffect(Unit) {
        ExpressionSearch.shared.load(context)
        onDispose { ExpressionSearch.shared.scheduleRelease(EXPRESSION_SEARCH_RELEASE_MS) }
    }
    // 搜什么、收窄到哪一类：进搜索新建一份，退出即丢（搜索框的文字、一级二级的收窄都跟着清掉）。
    val query = remember { ExpressionSearchQuery() }
    // 一级行搜索态只有内置两页：插件页签不进搜索。
    val modeEntries = remember { expressionModeEntries(emptyList()) }
    // 字符 → 内置分类的反查表：进搜索建一次，不跟着每次查询重建。
    val categoryOf = remember { expressionCategoryTable() }
    // 键盘为搜索区长高的这一截是一次到位的（和剪贴板搜索一样，见服务层那段注释）：
    // 结果区自己滑上来，只动这一层，运行当中不量也不重组别的东西。
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, keyboardPanelMotion(true)) }
    Box(Modifier.fillMaxWidth().height(heightDp.dp).clipToBounds().testTag("expression-search-area")) {
        Column(Modifier.fillMaxSize().graphicsLayer {
            translationY = (1f - reveal.value) * size.height
            alpha = reveal.value
        }) {
            ExpressionSearchResults(
                query = query,
                composing = composing,
                categoryOf = categoryOf,
                textColor = textColor,
                onPick = { result ->
                    // 只有点到的这一条记进最近使用（和面板里直接点一样），搜到多少都不写回去。
                    RecentUsageStore.record(context,
                        if (result.kind == ExpressionKind.Emoji) RecentUsageStore.KEY_RECENT_EMOJIS
                        else RecentUsageStore.KEY_RECENT_KAOMOJI, result.text)
                    // 颜文字还记下刚上屏的这一串：删除时整串一起删。
                    if (result.kind == ExpressionKind.Kaomoji) {
                        if (pickedKaomoji.size >= 32) pickedKaomoji.removeFirst()
                        pickedKaomoji.addLast(result.text)
                    }
                    onPick(result.text)
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            // 一级行：搜索态里内置两个页签是「收窄到哪一类」，都不选就是全部；右端放大镜退出搜索。
            ExpressionModeBar(
                entries = modeEntries,
                selectedTabId = null,
                searchOpen = true,
                chosenKind = query.kind,
                textColor = textColor,
                accentColor = accentColor,
                onSelect = { entry ->
                    val kind = entry.kind
                    if (kind != null) {
                        onHapticFeedback?.invoke()
                        query.toggleKind(kind)
                    }
                },
                onSearchToggle = { onHapticFeedback?.invoke(); onClose() },
            )
            // 二级行：在一级那一类里再收窄到某个分类。屏矮时这一行收起，分类靠一级行选。
            if (!compact) ExpressionSearchCategoryBar(
                query = query,
                pageKind = pageKind,
                textColor = textColor,
                accentColor = accentColor,
                onPick = { onHapticFeedback?.invoke() },
            )
            // 搜索框贴在搜索区最下面，也就是键盘候选栏的上沿：上面是结果区，再上面是二级、一级。
            ExpressionSearchBar(
                textColor = textColor,
                onTextChange = { query.typed = it },
                onFocusChange = onFocusChange,
                onClose = { onHapticFeedback?.invoke(); onClose() },
            )
        }
    }
}
