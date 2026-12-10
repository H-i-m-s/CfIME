package com.kingzcheung.xime.perf

/**
 * 不带诊断探针的包里编进来的 [KeyboardHandwritingTrace]。
 *
 * 与 `src/probe` 里那一份对外成员一一对应（名字、参数、返回类型都相同），函数体全部为空，
 * [ENABLED] 是编译期常量 false。调用点因此一个都不用改：`if (KeyboardHandwritingTrace.ENABLED)`
 * 之类的分支是常量假，R8 会把整段连同这些空函数一起去掉，这个类本身不进正式包的字节码。
 */
@Suppress("UNUSED_PARAMETER")
internal object KeyboardHandwritingTrace {
    /** 探针开关：这一份实现恒为 false。 */
    const val ENABLED = false

    const val TAG = "CyIMEHandwrite"

    fun composition(composing: Boolean, codeLength: Int, preeditLength: Int) = Unit

    fun phase(phase: String, source: String, strokes: Int, pending: Int) = Unit

    fun sessionBegin(strokes: Int) = Unit

    fun sessionEnd(reason: String, strokes: Int) = Unit

    fun judgeDown(decision: String, region: String, inSession: Boolean) = Unit

    fun judgeClaim(where: String) = Unit

    fun judgeUp(claim: Boolean, candidateOnUp: Boolean, toKeys: Boolean) = Unit

    fun suppressOpen(windowMs: Long, state: String) = Unit

    fun suppressHit(remainingMs: Long) = Unit

    fun recognition(preview: Boolean, segments: Int, composing: Boolean, codeLength: Int) = Unit

    fun queue(source: String, preview: Int, confirmed: Int, pending: Int, codeLength: Int, preeditLength: Int) = Unit

    fun barDispatch(
        branch: String,
        candidates: Int,
        engineCandidates: Int,
        associations: Int,
        showHandwriting: Boolean,
        handwritingSource: Boolean,
    ) = Unit

    fun key(
        category: String,
        isDelete: Boolean,
        isBackspace: Boolean,
        handwriting: Boolean,
        pending: Int,
        confirmed: Int,
        drawn: Int,
        swallowed: Boolean,
    ) = Unit

    fun clear(reason: String, candidates: Int) = Unit

    fun engineDispatch() = Unit

    fun candidateToUi() = Unit
}
