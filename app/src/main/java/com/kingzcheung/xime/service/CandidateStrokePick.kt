package com.kingzcheung.xime.service

/**
 * 收起态候选栏按笔画筛出来的那一项（引擎原索引），只对算出它的那一版候选作数。
 *
 * 键盘层写，空格提交首选（[spaceCandidateIndex]）读。写入和读取中间隔着一个异步的按键队列，
 * 中间用户可能又打了一个字母，候选已经整批换过：这时旧索引指着的完全是另一个字，
 * 提交下去就是把用户没画的字打上去。所以结论必须带着那次计算的引擎版本一起存，
 * 读的时候和手上的候选对不上就当作没有结论，退回原来的第 0 个。
 * 宁可退回首选，也不能提交错字。
 */
internal object CandidateStrokePick {

    private class Pick(val index: Int, val revision: Long)

    // 键盘层在组合副作用里写，按键队列在另一条线程上读：整存整取，读到的一定是完整的一份。
    @Volatile private var pick: Pick? = null

    /** 写入筛出来的首选；[index] 为 null 表示没在筛，结论一起作废。 */
    fun publish(index: Int?, revision: Long) {
        pick = index?.let { Pick(it, revision) }
    }

    fun clear() {
        pick = null
    }

    /** 结论是对这一版候选算出来的、那一位也还在候选里，才把它交出去。 */
    fun engineIndexOfFirst(state: CandidateState): Int? {
        val current = pick ?: return null
        if (current.revision != state.engineRevision) return null
        return current.index.takeIf { it in state.candidates.indices }
    }
}
