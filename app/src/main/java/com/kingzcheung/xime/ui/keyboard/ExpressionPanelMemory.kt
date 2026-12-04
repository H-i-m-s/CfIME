package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 表情面板的状态：一级是表情还是颜文字、两页各自停在第几个分类、每页滚到哪儿。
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

    /** 面板上现在是一级页签的哪一页：false = 表情，true = 颜文字。 */
    var faces = false

    /** 两页各自停在哪个分类。-1 表示这一份还没记过，面板按自己的规矩（有最近使用就停在那里）开。
     *  分类数可能因为插件增减而变化，用的时候按当前页数夹一次。 */
    var emojiPage = -1
    var kaomojiPage = -1

    private val emojiScroll = HashMap<Int, Pair<Int, Int>>()
    private val kaomojiScroll = HashMap<Int, Pair<Int, Int>>()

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

    /** 收回到打开面板时的样子：表情页签、最近使用或第一个内置分类、各页从顶部开始。 */
    fun reset() {
        faces = false
        emojiPage = -1
        kaomojiPage = -1
        emojiScroll.clear()
        kaomojiScroll.clear()
        revision++
    }
}
