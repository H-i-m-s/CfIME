package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.data.EmojiCategory
import com.kingzcheung.xime.data.PluginEmojiTab
import kotlinx.coroutines.launch

/**
 * 插件声明的一级页签的内容：上面是它自己的分类条（只有一个分类时不画），下面每页画一个分类的条目。
 *
 * 画法照表情页里插件分类原来那一段：列数与行高由分类自己声明，没声明就按图片/文字的默认规则；
 * 点击也是同一套（图片走上屏、纯文字上屏、没有图片回调时复制到剪贴板并提示）。
 * 右下角浮键压住的底部留出 [floatingBand]；插件格子高矮由插件定，不做让位重排。
 */
@Composable
internal fun PluginEmojiTabPanel(
    tab: PluginEmojiTab,
    textColor: Color,
    accentColor: Color,
    backgroundColor: Color,
    /** 右下角两个浮键压住的高度：末尾留出这么高，最后一排不会藏在键下面。 */
    floatingBand: Dp,
    /** 停在第几个分类、每页滚到哪儿：面板为搜索让位时会整块离开界面，这份记忆存在面板外面。 */
    memory: ExpressionPanelMemory,
    onEmojiSelect: (String) -> Unit,
    onImageEmojiSelect: ((String) -> Unit)?,
    onHapticFeedback: (() -> Unit)?,
) {
    val context = LocalContext.current
    val clipboardManager = remember { ClipboardManager.getInstance(context) }
    val categories = tab.categories
    val scope = rememberCoroutineScope()
    // 停在哪个分类：从记忆里接上（分类可能因插件更新而变少，按现在的页数夹一次）。
    val restoredPage = memory.pluginPageAt(tab.id).takeIf { it in categories.indices }
    val pager = rememberPagerState(initialPage = restoredPage ?: 0,
        pageCount = { categories.size.coerceAtLeast(1) })
    // 停在哪一页随时记回去：进搜索时面板要离开界面，回来还停在原来那个分类。
    LaunchedEffect(pager, tab.id) {
        snapshotFlow { pager.settledPage }.collect { memory.rememberPluginPage(tab.id, it) }
    }
    Column(Modifier.fillMaxSize()) {
        // 分类只有一个（或没有）时不画分类条，内容直接铺满。
        if (categories.size > 1) {
            ExpressionPanelBar {
                LazyRow(Modifier.weight(1f).testTag("plugin-tab-categories"),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    itemsIndexed(categories) { index, category ->
                        ExpressionCategoryTab(category.name, pager.currentPage == index,
                            textColor, accentColor, Modifier.testTag("plugin-tab-category:$index")) {
                            onHapticFeedback?.invoke()
                            scope.launch { pager.animateScrollToPage(index) }
                        }
                    }
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("plugin-tab-pages")) { page ->
            val category = categories.getOrNull(page)
            if (category == null) {
                PanelEmptyHint("暂无表情记录", textColor, Modifier.fillMaxSize())
            } else {
                PluginCategoryPage(tab.id, page, category, textColor, backgroundColor, floatingBand,
                    memory, context, clipboardManager, onEmojiSelect, onImageEmojiSelect)
            }
        }
    }
}

/** 插件分类的一页：条目按分类自己声明的列数与行高铺开，点击行为与表情页里的插件分类一致。 */
@Composable
private fun PluginCategoryPage(
    tabId: String,
    page: Int,
    category: EmojiCategory,
    textColor: Color,
    backgroundColor: Color,
    floatingBand: Dp,
    memory: ExpressionPanelMemory,
    context: Context,
    clipboardManager: ClipboardManager,
    onEmojiSelect: (String) -> Unit,
    onImageEmojiSelect: ((String) -> Unit)?,
) {
    val items = category.emojiItems.orEmpty()
    if (items.isEmpty()) {
        PanelEmptyHint("暂无表情记录", textColor, Modifier.fillMaxSize())
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        val hasImages = items.any { it.imageUrl != null }
        // 列数、行高：插件声明了就用它的，没声明按图片/文字的默认规则（和表情页里那段同一个口径）。
        val columns = if (category.layoutColumns > 0) category.layoutColumns
            else if (hasImages) (maxWidth.value / 64f).toInt().coerceAtLeast(1)
            else emojiGridGeometry(maxWidth.value, maxHeight.value).columns
        val itemHeight = if (category.layoutItemHeightDp > 0) category.layoutItemHeightDp
            else if (hasImages) 60 else 40
        val rows = remember(items, columns) { items.chunked(columns) }
        // 这一页滚到哪儿：从记忆里接上，离开组合时记回去（面板让位给搜索时整块都会离开）。
        val rememberedScroll = memory.pluginScrollAt(tabId, page)
        val listState = rememberLazyListState(
            rememberedScroll?.first ?: 0, rememberedScroll?.second ?: 0)
        DisposableEffect(listState) {
            onDispose {
                memory.rememberPluginScroll(tabId, page, listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset)
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState,
            // 右下角两个浮键压住的底部：末尾留出这么高，最后一排不会藏在键下面。
            contentPadding = PaddingValues(bottom = floatingBand),
            verticalArrangement = Arrangement.spacedBy(if (hasImages) 6.dp else 2.dp)) {
            items(rows, key = { it.firstOrNull()?.id ?: it.hashCode() }) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { item ->
                        PluginEmojiButton(item, onClick = {
                            val imageUrl = item.imageUrl
                            when {
                                imageUrl != null && onImageEmojiSelect != null -> onImageEmojiSelect(imageUrl)
                                imageUrl != null -> {
                                    val success = clipboardManager.copyImageToSystemClipboard(imageUrl, item.text)
                                    Toast.makeText(context,
                                        if (success) "已复制表情，可粘贴发送" else "复制失败",
                                        Toast.LENGTH_SHORT).show()
                                }
                                else -> onEmojiSelect(item.insertText ?: item.text)
                            }
                        }, defaultHeightDp = itemHeight, backgroundColor = backgroundColor,
                            textColor = textColor, modifier = Modifier.weight(1f))
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
