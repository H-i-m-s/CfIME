package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.text.Spanned
import android.text.style.UnderlineSpan
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.EditText
import kotlin.math.abs

/**
 * 编辑面板里的输入框（真机 11-24：符号多了上下滑断断续续）。
 *
 * 原生 View 不在 Compose 的嵌套滚动体系里：手指按在框上拖，事件被它自己吃掉，它把 132dp 窗口里的字滚到底就停，
 * 外层的 [androidx.compose.foundation.verticalScroll] 一步没走，于是要反复重新起手。
 * 现在纵向滚动只有外层一份：
 * - 框的高度跟着内容走（Compose 那边只给最小高度），自己没有滚动范围；
 * - 滚动条、过度滚动都关掉；
 * - 手指纵向移动超过触摸阈值以后，MOVE 一律交给父级 Compose（返回 false，不消费），跟手和惯性都在外层；
 *   这一下也不再移动光标（先给 super 一个 CANCEL，把「点按放光标」收干净）。
 * 点按（DOWN/UP 没超过阈值）照旧交给 EditText 放光标。
 * 让路有两条例外：当前有选区（长按选中、正要拖选中手柄），或者这一下已经按过系统的长按判定时长，
 * 这一下完全归编辑框自己，不再交给外层滚动、也不给自身 CANCEL（否则长按选中的字还没看清就被拉走）。
 *
 * 另外，承载它的浮层刻意不抢焦点（11-24 真机：抢了焦点输入法窗口收不到按键，键盘卡住），这个框自己也就没有窗口焦点，
 * 长按的选中高亮和系统那条浮动菜单都不出来。这里照 AOSP ExtractEditText 的办法装作一直有焦点（见下面三个覆写）。
 *
 * 不用 Compose 的 BasicTextField：那个在输入法自己的窗口里会请求输入会话，有把系统输入法唤起来、
 * 或者和当前输入法打架的风险，现在这个 EditText + `showSoftInputOnFocus = false` 是刻意选的。
 */
internal class BubbleEditorField @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : EditText(context, attrs) {

    /** 光标或选区变了（点按放光标、程序化插入、删字）：面板据此把光标滚回可视区。 */
    var onCaretChanged: (() -> Unit)? = null

    /** 这一下按到了这个框（面板里有两个框时，按键接着往这个框里打）。 */
    var onPressed: (() -> Unit)? = null

    /**
     * 面板里可能有不止一个输入框（九键的底部一行和自定义区域）：只有当前正在编辑的那个框装作有焦点。
     * 否则两个框都报告自己有焦点，光标会同时出现并一起闪烁；单输入框面板保持默认 true。
     */
    var panelFocused: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            isCursorVisible = value
            refreshDrawableState()
            invalidate()
        }

    /** 标出正在组字、还没选进框里的拼音；松手或选词时整段换掉，不会被当成正文保存。 */
    private class ComposingPreeditSpan : UnderlineSpan()

    private var composingSpan: ComposingPreeditSpan? = null

    /** 正在改临时拼音时，TextWatcher 不要把它当成用户输入同步到面板状态里。 */
    var isUpdatingComposingPreview: Boolean = false
        private set

    val hasComposingPreview: Boolean
        get() {
            val editable = text ?: return false
            val span = composingSpan ?: return false
            return editable.getSpanStart(span) >= 0 && editable.getSpanEnd(span) >= editable.getSpanStart(span)
        }

    /** 框里的正文，不含光标处临时显示的组字拼音。 */
    fun userText(): String {
        val editable = text ?: return ""
        val span = composingSpan ?: return editable.toString()
        val start = editable.getSpanStart(span)
        val end = editable.getSpanEnd(span)
        if (start < 0 || end < start || end > editable.length) return editable.toString()
        return editable.subSequence(0, start).toString() + editable.subSequence(end, editable.length).toString()
    }

    /**
     * 把正在组字的拼音显示在光标处：第一次插入时替换选区，之后原地更新同一段。
     * 传空串等于清掉临时拼音。整段用下划线标出来，和已经落在框里的正文区分开。
     */
    fun showComposingPreview(value: String) {
        val editable = text ?: return
        if (value.isEmpty()) {
            clearComposingPreview()
            return
        }
        val existing = composingSpan
        val oldStart = existing?.let { editable.getSpanStart(it) } ?: -1
        val oldEnd = existing?.let { editable.getSpanEnd(it) } ?: -1
        val hasExisting = existing != null && oldStart >= 0 && oldEnd >= oldStart && oldEnd <= editable.length
        if (hasExisting && editable.subSequence(oldStart, oldEnd).toString() == value) return
        val currentStart = selectionStart
        val currentEnd = selectionEnd
        val rangeStart = minOf(currentStart, currentEnd).let { if (it < 0) editable.length else it.coerceAtMost(editable.length) }
        val rangeEnd = maxOf(currentStart, currentEnd).coerceIn(rangeStart, editable.length)
        val start = if (hasExisting) oldStart else rangeStart
        val end = if (hasExisting) oldEnd else rangeEnd
        isUpdatingComposingPreview = true
        try {
            if (existing != null) editable.removeSpan(existing)
            composingSpan = null
            editable.replace(start, end, value)
            val span = ComposingPreeditSpan()
            editable.setSpan(span, start, start + value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            composingSpan = span
            try { setSelection(start + value.length) } catch (_: Exception) {}
        } finally {
            isUpdatingComposingPreview = false
        }
    }

    /** 清掉光标处还没选词的临时拼音；有的话返回 true。 */
    fun clearComposingPreview(): Boolean {
        val editable = text ?: return false
        val span = composingSpan ?: return false
        val start = editable.getSpanStart(span)
        val end = editable.getSpanEnd(span)
        composingSpan = null
        if (start < 0 || end < start || end > editable.length) return false
        isUpdatingComposingPreview = true
        try {
            editable.removeSpan(span)
            editable.replace(start, end, "")
            try { setSelection(start.coerceIn(0, editable.length)) } catch (_: Exception) {}
        } finally {
            isUpdatingComposingPreview = false
        }
        return true
    }

    /** 选词或回车落下文字：用结果整段换掉临时拼音；光标落在结果末尾（可回退 [caretBack] 个字）。 */
    fun replaceComposingPreviewWith(value: CharSequence, caretBack: Int = 0): Boolean {
        val editable = text ?: return false
        val span = composingSpan ?: return false
        val start = editable.getSpanStart(span)
        val end = editable.getSpanEnd(span)
        composingSpan = null
        if (start < 0 || end < start || end > editable.length) return false
        editable.removeSpan(span)
        editable.replace(start, end, value)
        val back = caretBack.coerceIn(0, value.length)
        try { setSelection((start + value.length - back).coerceIn(start, start + value.length)) } catch (_: Exception) {}
        return true
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    /** 系统的长按判定时长，不写死数字：按下后超过这么久，这一下就算长按，编辑框要自己拿住。 */
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout()

    private var downX = 0f
    private var downY = 0f

    /** 这一下已经判成纵向拖动、交给外层滚了：之后的 MOVE/UP 都不再自己处理，也不动光标。 */
    private var yieldedToParent = false

    /** 上一次告诉父级别拦的结果，只在变的时候真去改一次（MOVE 每个都要问，不能每条都发一遍）。 */
    private var disallowedIntercept = false

    init {
        // 自己不滚：滚动只有外层那一份，这里再留滚动条就成两套了。
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        // 高度跟着内容走；最小高度由面板给（空的时候仍占原来那么大一块）。
        maxLines = Int.MAX_VALUE
    }

    // 装作有焦点，平台才会画光标、画选中高亮、弹系统那条浮动菜单（复制/剪切/粘贴/全选）。
    // 写法照 AOSP 的 ExtractEditText：输入法自己的窗口没有窗口焦点，全屏提取编辑区也是靠这一手让编辑框「以为」自己有焦点。
    // 注意刻意不重写 isInputMethodTarget()：那是给输入法自己的全屏提取编辑框用的，让系统把这个框当成输入目标，副作用不明。

    /** 当前激活的输入框装作这个框所在窗口一直有焦点，选中高亮和光标才会画出来。 */
    override fun hasWindowFocus(): Boolean = isEnabled && panelFocused

    /** 同上。 */
    override fun isFocused(): Boolean = isEnabled && panelFocused

    /** 同上。 */
    override fun hasFocus(): Boolean = isEnabled && panelFocused

    /**
     * 这一下该归编辑框自己：当前有选区（重新选词、拖选中手柄），或者按下后已经过了系统的长按判定时长。
     * 时间用事件自带的 eventTime - downTime 量，和系统判长按同一个时钟。
     * 选区判定用父类自带的：子类再定义同名函数会遮蔽掉它，编译期就要报错。
     */
    private fun ownsGesture(event: MotionEvent): Boolean =
        hasSelection() || event.eventTime - event.downTime >= longPressTimeout

    private fun disallowParentIntercept(disallow: Boolean) {
        if (disallowedIntercept == disallow) return
        disallowedIntercept = disallow
        parent?.requestDisallowInterceptTouchEvent(disallow)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                yieldedToParent = false
                onPressed?.invoke()
                // 不拦外层：需要时让 Compose 的滚动把这一根手指拿走。
                disallowedIntercept = false
                parent?.requestDisallowInterceptTouchEvent(false)
                // 按下时已经有选区：这一下是冲着选中的字来的（重新选、拖手柄），从按下就不让外层抢。
                if (hasSelection()) disallowParentIntercept(true)
            }
            MotionEvent.ACTION_MOVE -> {
                // 有选区、或者已经按过系统长按时长：这一下完全归编辑框自己，
                // 既不交给外层滚动，也不给自身 CANCEL（一 CANCEL，长按选中的字和之后拖手柄都断了）。
                val own = !yieldedToParent && ownsGesture(event)
                disallowParentIntercept(own)
                if (!yieldedToParent && !own) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        yieldedToParent = true
                        // 「点按放光标」这一下到此为止：给 super 一个 CANCEL，松手时别再按新位置挪光标
                        // （否则滚完手指一抬，光标跳过去、面板又被拉回来）。
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        super.onTouchEvent(cancel)
                        cancel.recycle()
                    }
                }
                if (yieldedToParent) return false
                super.onTouchEvent(event)
                // 归编辑框自己时要吃掉这一下：不消费，外层 Compose 的滚动又会把这段位移当成自己的拖动。
                // 还没判成滚动时照旧让 EditText 记着这次按下（按压反馈）但不消费——
                // 一消费，外层的滚动就收不到这段位移，起手那几个像素被吞掉。
                return own
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (yieldedToParent) return false
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // 打开面板那段 setText 发生在挂上窗口之前（factory 里），不该把面板滚到底，所以只在挂上之后报。
        if (isAttachedToWindow) notifyAfterLayout()
    }

    /** 等这一次布局算完（pre-draw 在 measure/layout 之后）再报，否则读到的是旧的行位置。 */
    private fun notifyAfterLayout() {
        val observer = viewTreeObserver
        if (!observer.isAlive) return
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                onCaretChanged?.invoke()
                return true
            }
        })
    }
}
