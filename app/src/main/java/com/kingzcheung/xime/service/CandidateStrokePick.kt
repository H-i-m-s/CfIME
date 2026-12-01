package com.kingzcheung.xime.service

/**
 * 收起态候选栏按笔画筛出来的那一项（引擎原索引），只对算出它的那一版候选作数。
 * 候选和联想各记一个，共用同一个版本号：九键没在组字时栏里只剩联想，空格上滑拿去画笔画，
 * 筛出来的那个词就是用户眼里的第一个。
 *
 * 键盘层写，空格提交首选（[spaceCandidateIndex]）和联想提交读。写入和读取中间隔着一个异步的按键队列，
 * 中间用户可能又打了一个字母，候选已经整批换过：这时旧索引指着的完全是另一个字，
 * 提交下去就是把用户没画的字打上去。所以结论必须带着那次计算的引擎版本一起存，
 * 读的时候和手上的候选对不上就当作没有结论，退回原来的第 0 个。
 * 联想也用同一套版本校验：按空格提交联想时同样可能已经换过一组。
 * 宁可退回首选，也不能提交错字。
 */
internal object CandidateStrokePick {

    private class Pick(val candidate: Int?, val association: Int?, val revision: Long)

    // 键盘层在组合副作用里写，按键队列在另一条线程上读：整存整取，读到的一定是完整的一份。
    @Volatile private var pick: Pick? = null

    /**
     * 写入筛出来的候选和联想首选；两个都是 null 表示没在筛，结论一起作废。
     * 只筛出其中一边时另一边传 null，读那一边自然拿不到。
     */
    fun publish(candidateIndex: Int?, associationIndex: Int?, revision: Long) {
        pick = if (candidateIndex == null && associationIndex == null) null
            else Pick(candidateIndex, associationIndex, revision)
    }

    fun clear() {
        pick = null
    }

    /** 结论是对这一版候选算出来的、那一位也还在候选里，才把它交出去。 */
    fun engineIndexOfFirst(state: CandidateState): Int? {
        val current = pick ?: return null
        if (current.revision != state.engineRevision) return null
        return current.candidate?.takeIf { it in state.candidates.indices }
    }

    /** 联想那一位：版本校验和候选共用一份，索引越界同样当作没有结论。 */
    fun associationIndexOfFirst(state: CandidateState): Int? {
        val current = pick ?: return null
        if (current.revision != state.engineRevision) return null
        return current.association?.takeIf { it in state.associationCandidates.indices }
    }
}
