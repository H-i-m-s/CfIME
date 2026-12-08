package com.kingzcheung.xime.association

/**
 * 一次上屏牵动的学习动作，与学习表各接口的参数一一对应。
 *
 * 上屏的那一刻还不能确定这段文字会被留下：用户可能紧接着就把它删掉或改掉，那样这次学到的搭配
 * 就是错的，留着会让联想在别处冒出自己刚打错的词。所以上屏时只把动作排进 [PendingLearning]，
 * 等文字被确认留下才真正执行。
 */
internal sealed interface LearningCall {

    /** 对应 [UserNgramCache.recordInput]。 */
    data class Input(
        val text: String,
        val preceding: String = "",
        val previousCommit: String = "",
        val withinCommit: List<Pair<String, String>> = emptyList(),
        val wordContext: String = "",
    ) : LearningCall

    /** 对应 [UserNgramCache.recordBoundary]。 */
    data class Boundary(
        val prefix: String,
        val committed: String,
    ) : LearningCall

    /** 对应 [PersonalAssociationBooster.recordContinuation]；存储目录不算学习内容，落地时由调用方提供。 */
    data class Continuation(
        val contextText: String,
        val committedWord: String,
        val weight: Float = 1.0f,
    ) : LearningCall

    /** 展示了联想却选了别的，对应 [PersonalAssociationBooster.onShownAndCommittedOther]。 */
    data class Ignored(
        val shownContext: String,
        val shownWords: List<String>,
        val actualCommittedWord: String,
    ) : LearningCall

    /** 从联想里点选，对应 [PersonalAssociationBooster.recordSelection]。 */
    data class Picked(
        val sessionId: Long,
        val contextText: String,
        val pickedWord: String,
        val shownWords: List<String>,
    ) : LearningCall
}

/**
 * 上屏学习的两段式里"挂起"的那一段：按上屏先后排队，确认文字留下才落地，被改掉就整条丢弃。
 *
 * 判断某一条有没有被改掉靠的是位置而不是文字本身：上屏时记下这段文字在快照里占哪一段，核对时把
 * 现在的文字和快照做一次首尾对齐，中间露出来的那截就是这一轮被删掉或被替换的内容，区间碰到它的
 * 条目一并丢弃。同一段文字连打两次时只有位置分得清丢的是哪一条——纯按文字找，两条都能找到，
 * 早先那条会被误判成还在。
 *
 * 只在本机的键盘主线程上使用，不加锁；调用方拿到的都是快照列表，队列里的内容不会被外部改动。
 */
internal class PendingLearning {

    /** 一次上屏挂起的一条记录。[text] 是这次上屏落在输入框里的文字。 */
    data class Entry(val text: String, val calls: List<LearningCall>)

    /** 区间是队列内部状态：这条的文字在快照里占 [start, end)，[start] 为 [INVALID] 表示定位不到。 */
    private class Slot(val entry: Entry, var start: Int, var end: Int)

    private val slots = ArrayList<Slot>()

    /** 最近一次上屏之后光标前的文字，只留末尾 [SNAPSHOT_LIMIT] 个字符。 */
    private var snapshot = ""

    /** [snapshot] 的首字符在它所属那段完整文字里的位置：快照没被裁剪过时是 0，裁剪过就是裁掉的长度。 */
    private var origin = 0

    val size: Int get() = slots.size

    /**
     * 入队。[snapshotAfter] 是这次上屏之后光标前的文字，用来定位这段文字落在快照的哪一段。
     *
     * [snapshotAfter] 为 null 表示调用方没有读回真实文字（上屏那一下不读输入框，见 PredictionManager）：
     * 上屏的文字一定落在光标处，于是把它接在内部快照末尾，用追加后的快照定位。这是安全的：宿主报的是旧文字、
     * 或光标其实在别处时位置会算错，错了也只是把一条本该丢的学习留下，不会把没删掉的学习丢掉。
     *
     * 同一次上屏会挂起几条（本词、跨边界字对、接续），它们对的是同一段文字：文字与刚入队那条相同就并到它上面，
     * 不再往快照末尾追加一遍。每条都追加会把同一段文字在快照里算成好几份，之后所有条目的位置一起错位。
     * 代价是连打两次完全相同的字也会被并成一条：两次上屏本来占快照里两段，并起来只剩一段，之后删掉其中一份时
     * 分不出丢的是哪次，这一份学习会留下。方向是多留，不是学错。
     *
     * 定位不到（这段上屏没有文字、或文字长到被裁出窗口）时区间无效，这条不参与后续判定，
     * 一律保留：没有证据就不能当作学错了。
     *
     * 返回因超出容量需要立刻落地的条目，按从旧到新排列。
     */
    fun enqueue(entry: Entry, snapshotAfter: CharSequence?): List<Entry> {
        if (snapshotAfter == null) {
            val last = slots.lastOrNull()
            if (last != null && last.entry.text == entry.text) {
                slots[slots.size - 1] =
                    Slot(last.entry.copy(calls = last.entry.calls + entry.calls), last.start, last.end)
                return landOverflow()
            }
            if (entry.text.isEmpty()) {
                slots.add(Slot(entry, INVALID, INVALID))
                return landOverflow()
            }
        }
        val after = snapshotAfter?.toString() ?: (snapshot + entry.text)
        val windowLeft = windowLeftOf(after.length)
        // 旧区间以旧快照首字符为原点，新坐标以窗口左边界为原点，两者差多少就平移多少。
        moveSlots(origin - windowLeft)
        val at = when {
            entry.text.isEmpty() -> INVALID
            snapshotAfter == null -> snapshot.length
            else -> after.lastIndexOf(entry.text)
        }
        val start = if (at < 0) INVALID else at - windowLeft
        slots.add(Slot(entry, start, if (start < 0) INVALID else start + entry.text.length))
        snapshot = after.takeLast(SNAPSHOT_LIMIT)
        origin = windowLeft
        return landOverflow()
    }

    /**
     * 拿光标前现在的文字核对：被删掉或被改掉的条目移出队列并返回，按从旧到新排列。
     *
     * 先把快照与现在的文字首尾对齐，相同的前缀和后缀各自留着，夹在中间的那截就是这一轮被替换掉的内容。
     * 交换掉的和补进来的长度都算得出来，没被碰到的条目就能平移到新位置；碰到替换段的条目——哪怕只
     * 碰到一半，词被改掉半个也算改掉——一律判定为学错了。
     *
     * [before] 取不到时无从核对，宁可留着等下一次；光标前的文字确认全没了（整框清空、滑删到底）走
     * [discardAll]，那条路上读回空串是证据而不是缺失。
     */
    fun discardMissing(before: CharSequence?): List<Entry> {
        if (before.isNullOrEmpty()) return emptyList()
        val current = before.toString()
        val prefix = commonPrefix(snapshot, current)
        val suffix = commonSuffix(snapshot, current, prefix)
        val replacedFrom = origin + prefix
        val replacedTo = origin + snapshot.length - suffix
        val replacedLength = replacedTo - replacedFrom
        val insertedLength = current.length - prefix - suffix
        val windowLeft = windowLeftOf(current.length)
        val dropped = ArrayList<Entry>()
        val kept = ArrayList<Slot>(slots.size)
        for (slot in slots) {
            if (slot.start >= 0) {
                val from = origin + slot.start
                val to = from + slot.entry.text.length
                if (replacedLength > 0 && from < replacedTo && to > replacedFrom) {
                    dropped.add(slot.entry)
                    continue
                }
                val moved = if (from >= replacedTo) from - replacedLength + insertedLength else from
                val start = moved - windowLeft
                if (start < 0) {
                    slot.start = INVALID
                    slot.end = INVALID
                } else {
                    slot.start = start
                    slot.end = start + slot.entry.text.length
                }
            }
            kept.add(slot)
        }
        slots.clear()
        slots.addAll(kept)
        snapshot = current.takeLast(SNAPSHOT_LIMIT)
        origin = windowLeft
        return dropped
    }

    /** 全部取出落地，用于键盘收起、换输入框这类"这里到此为止"的时机，按从旧到新排列。 */
    fun drain(): List<Entry> = takeAll()

    /**
     * 整框清空、滑删到光标前不剩字：这批挂起的一条都不该再落进学习表，直接丢掉。
     * 与 [drain] 一样清空队列并交出条目，区别只在调用方的意图：这里的返回值不会被落地。
     */
    fun discardAll(): List<Entry> = takeAll()

    /** 关闭联想、进入无痕：挂起的这些一条都不该再落进学习表。 */
    fun clear() {
        forgetText()
    }

    private fun takeAll(): List<Entry> {
        val all = slots.map { it.entry }
        forgetText()
        return all
    }

    /**
     * 这一段文字到此为止：队列空了，快照也不再代表下一个位置的光标前文字。留着它会让下一条上屏按旧位置
     * 追加（见 [enqueue]），把新位置的文字算到老地方去。
     */
    private fun forgetText() {
        slots.clear()
        snapshot = ""
        origin = 0
    }

    private fun windowLeftOf(textLength: Int): Int = maxOf(0, textLength - SNAPSHOT_LIMIT)

    /** 快照窗口向左挪动后，已经把这段文字挪出窗口的条目失去判定依据，回到无效。 */
    private fun moveSlots(delta: Int) {
        if (delta == 0) return
        for (slot in slots) {
            if (slot.start < 0) continue
            val start = slot.start + delta
            if (start < 0) {
                slot.start = INVALID
                slot.end = INVALID
            } else {
                slot.start = start
                slot.end += delta
            }
        }
    }

    private fun landOverflow(): List<Entry> {
        val overflow = slots.size - MAX_ENTRIES
        if (overflow <= 0) return emptyList()
        val landed = slots.subList(0, overflow).map { it.entry }
        slots.subList(0, overflow).clear()
        return landed
    }

    private fun commonPrefix(left: String, right: String): Int {
        val limit = minOf(left.length, right.length)
        var length = 0
        while (length < limit && left[length] == right[length]) length++
        return length
    }

    /** 公共后缀不能与前缀重叠：两端各自剩下的部分才是这一轮被替换的那一截。 */
    private fun commonSuffix(left: String, right: String, prefix: Int): Int {
        val limit = minOf(left.length - prefix, right.length - prefix)
        var length = 0
        while (length < limit && left[left.length - 1 - length] == right[right.length - 1 - length]) length++
        return length
    }

    private companion object {
        /** 定位不到的区间：没有位置就判不出真假，一律保留。 */
        const val INVALID = -1

        /**
         * 12 条足够覆盖刚打完的一句话：一句话也就是十来次上屏，更早的早过了用户会回头去改的距离。
         * 每条只挂几个字段，队列内存可以忽略，不按条数之外的维度清理。
         */
        const val MAX_ENTRIES = 12

        /**
         * 快照只留末尾 512 个字符：12 条上屏加起来远到不了这个长度，留足余量后条目不会被裁出窗口，
         * 而长文输入时也不必跟着输入框里的整段文字一起变长。
         */
        const val SNAPSHOT_LIMIT = 512
    }
}
