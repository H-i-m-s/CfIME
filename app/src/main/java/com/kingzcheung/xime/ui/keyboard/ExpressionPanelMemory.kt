package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.kingzcheung.xime.expression.ExpressionKind

/** 内置两页的页签标识：与插件能力声明里 panel 的取值同一套，插件不能占用（见 PluginEmojiTab）。 */
internal const val EXPRESSION_TAB_EMOJI = "emoji"
internal const val EXPRESSION_TAB_KAOMOJI = "kaomoji"

/**
 * 页签标识 → 搜索里照哪一类收窄：内置两页才有类型；插件页签返回 null，
 * 表示搜索不按类型收窄、照全部列出。
 */
internal fun expressionKindOfTab(tabId: String): ExpressionKind? = when (tabId) {
    EXPRESSION_TAB_EMOJI -> ExpressionKind.Emoji
    EXPRESSION_TAB_KAOMOJI -> ExpressionKind.Kaomoji
    else -> null
}

/**
 * 表情面板的状态：停在哪个页签、内置两页各自停在第几个分类、每页滚到哪儿，插件页签另存一份。
 *
 * 面板是覆盖页，进搜索时整个离开界面（搜索区画在键盘主体上方，见 ExpressionSearchArea），
 * remember 里的东西跟着没了；所以放到面板外面存着：由 KeyboardViewModel 持有，和这次输入会话同一条命，
 * 收起键盘（finishInputView）、换输入框时一并复位，下次弹出还是干净的面板。
 *
 * 只记「位置」，不记点了什么、搜索了什么：搜索自己那一份状态在搜索区里，关掉即丢。
 */
class ExpressionPanelMemory {
    /**
     * 复位次数。面板把它当 remember 的键：收起键盘或换了输入框之后，就算面板还没离开界面，
     * 下一次组合也重新读一遍（重新读到的是复位后的默认值）。
     */
    var revision by mutableIntStateOf(0)
        private set

    /**
     * 面板上现在是一级页签的哪一个：内置表情页的标识打底，插件页签直接记它的标识。
     * 记住的页签可能因为插件卸载而不在了，面板读的时候自己退回内置表情页。
     */
    var tabId = EXPRESSION_TAB_EMOJI

    /** 表情页停在哪个分类。-1 表示这一份还没记过，面板按自己的规矩（有最近使用就停在那里）开。
     *  分类数可能因为插件增减而变化，用的时候按当前页数夹一次。颜文字页停在哪儿存在偏好里（见
     *  [com.kingzcheung.xime.data.ExpressionPanelMemory.setKaomojiPage]），那次一页的名字随分类增减变了也认得。 */
    var emojiPage = -1

    private val emojiScroll = HashMap<Int, Pair<Int, Int>>()
    private val kaomojiScroll = HashMap<Int, Pair<Int, Int>>()

    /** 插件页签：标识 → 停在哪个分类。和内置两页分开存，插件卸了也只是多一条没人读的记录。 */
    private val pluginPages = HashMap<String, Int>()

    /** 插件页签：标识 → （分类 → 第一个可见项的序号与它已经滚过去的那一截）。 */
    private val pluginScroll = HashMap<String, HashMap<Int, Pair<Int, Int>>>()

    /** 表情页第 [page] 个分类滚到哪儿（第一个可见项的序号与它已经滚过去的那一截）。 */
    fun emojiScrollAt(page: Int): Pair<Int, Int>? = emojiScroll[page]
    fun rememberEmojiScroll(page: Int, firstVisibleIndex: Int, offset: Int) {
        emojiScroll[page] = firstVisibleIndex to offset
    }

    /** 颜文字页同上。 */
    fun kaomojiScrollAt(page: Int): Pair<Int, Int>? = kaomojiScroll[page]
    fun rememberKaomojiScroll(page: Int, firstVisibleIndex: Int, offset: Int) {
        kaomojiScroll[page] = firstVisibleIndex to offset
    }

    /** 插件页签 [tabId] 停在哪个分类；-1 表示没记过，面板从第一个分类开。 */
    fun pluginPageAt(tabId: String): Int = pluginPages[tabId] ?: -1
    fun rememberPluginPage(tabId: String, page: Int) {
        pluginPages[tabId] = page
    }

    /** 插件页签 [tabId] 的第 [page] 个分类滚到哪儿。 */
    fun pluginScrollAt(tabId: String, page: Int): Pair<Int, Int>? = pluginScroll[tabId]?.get(page)
    fun rememberPluginScroll(tabId: String, page: Int, firstVisibleIndex: Int, offset: Int) {
        val pages = pluginScroll.getOrPut(tabId) { HashMap() }
        pages[page] = firstVisibleIndex to offset
    }

    /** 收回到打开面板时的样子：内置表情页签、最近使用或第一个内置分类、各页从顶部开始。 */
    fun reset() {
        tabId = EXPRESSION_TAB_EMOJI
        emojiPage = -1
        emojiScroll.clear()
        kaomojiScroll.clear()
        pluginPages.clear()
        pluginScroll.clear()
        revision++
    }
}
