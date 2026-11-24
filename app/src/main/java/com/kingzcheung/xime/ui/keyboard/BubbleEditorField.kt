package com.kingzcheung.xime.ui.keyboard

import android.content.Context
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

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    /** 这一下已经判成纵向拖动、交给外层滚了：之后的 MOVE/UP 都不再自己处理，也不动光标。 */
    private var yieldedToParent = false

    init {
        // 自己不滚：滚动只有外层那一份，这里再留滚动条就成两套了。
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        // 高度跟着内容走；最小高度由面板给（空的时候仍占原来那么大一块）。
        maxLines = Int.MAX_VALUE
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                yieldedToParent = false
                onPressed?.invoke()
                // 不拦外层：需要时让 Compose 的滚动把这一根手指拿走。
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!yieldedToParent) {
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
                // 还没判成滚动：照旧让 EditText 记着这次按下（按压反馈），但不消费——
                // 一消费，外层 Compose 的滚动就收不到这段位移，起手那几个像素被吞掉。
                super.onTouchEvent(event)
                return false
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
