package com.kingzcheung.xime.ui.keyboard

import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.kingzcheung.xime.platform.AndroidPlatform
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.LongPressBubbleEditTextHolder
import com.kingzcheung.xime.service.shownPreedit
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LongPressBubbleScope
import com.kingzcheung.xime.settings.LongPressBubbleSymbols
import com.kingzcheung.xime.settings.T9LongPressBubble
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 长按气泡最右那格「编辑」打开的面板：改这一键长按气泡里的候选，一行一个上屏文本。
 *
 * 打开方式：字母键长按出气泡后，手指从按下点往上走够触发距离（至少三个气泡高，网格行数多时更远，
 * 见 [KeyboardKeyMetrics.longPressEditThresholdPx] 和 [KeyGestureActions.onLongPressEdit]）。
 *
 * 面板是键盘窗口里的一个 Compose Popup（同 [PreeditEditorPanel] 的做法，不用系统 Dialog）：
 * 没有遮罩，也不抢焦点（`focusable = false`）——键盘不会被压暗，输入法窗口的焦点还在，
 * 按键照旧走 ImeKeyRouter：面板的输入框在 [LongPressBubbleEditTextHolder] 里，键盘把输入目标切到它上面，
 * 中文经 Rime 组字、选候选后写进框，英文和符号直接插入，不靠 EditText 有焦点。
 *
 * 纵向滚动只有外层 [androidx.compose.foundation.verticalScroll] 一份：输入框（[BubbleEditorField]）跟着内容长高，
 * 自己不滚也不吃纵向拖动；光标被滚出可视区时由 [revealCaret] 带回来。
 *
 * 默认：短按恢复这一键（删掉覆盖，回到 xime.yaml 的值）；长按恢复所有键。都要二次确认，不做撤销。
 * 同步：短按把这一键的候选写到同一布局的另一种语言槽位（中文 ↔ 英文）；长按把所有键同步过去。
 * 作用域在打开面板时固定（[LongPressBubbleEditRequest.scope]），之后的异步读写都不再猜当前键盘。
 * 还原修改：丢掉没保存的改动，回到打开面板时的样子。保存：写入并关闭。
 * 返回键 / ×：× 直接关（不写盘）；返回在没改过时直接关，改过时先问「保存 / 不保存 / 继续编辑」。
 */

/** 底排逗号键长按候选在 [LongPressBubbleScope.Layout] 作用域里的保留键名。 */
internal const val BOTTOM_COMMA_BUBBLE_KEY = "bottom.comma"

/** 底排句号键长按候选在 [LongPressBubbleScope.Layout] 作用域里的保留键名。 */
internal const val BOTTOM_PERIOD_BUBBLE_KEY = "bottom.period"

/** 底排标点键（按底排标点的 [punctId]）对应的保留键名。 */
internal fun bottomPunctuationBubbleKey(punctId: String): String =
    if (punctId == "period") BOTTOM_PERIOD_BUBBLE_KEY else BOTTOM_COMMA_BUBBLE_KEY

/**
 * 数字键 0–9 长按候选的共享作用域：主键盘数字行、`123` 数字键盘页、`!@#` 常用符号页三处任意语言状态共用这一份覆盖。
 * 固定中文槽位只是占着 [LongPressBubbleScope.Layout] 的形式，读取与保存都只认这一个作用域，不随键盘语言切换。
 */
internal val DIGIT_BUBBLE_SCOPE = LongPressBubbleScope.Layout("shared_digits", false)

/** 数字键 0–9 在 [DIGIT_BUBBLE_SCOPE] 里的保留键名。 */
internal fun digitBubbleKey(digit: String): String = "digit.$digit"

/** 数字键编辑浮窗右上角的作用域后缀（替代中英文槽位后缀）。 */
internal const val SHARED_DIGIT_SCOPE_TAG = " · 通用"

/** 数字键 0–9 的长按候选解析：未覆盖沿用 [menu] 的默认顺序与上标锚点，非空覆盖按保存顺序，空列表不再弹气泡。 */
internal fun resolveDigitLongPress(
    menu: ResolvedLongPressMenu?,
    savedOverride: List<String>?,
): BottomPunctuationLongPress = resolveBottomPunctuationLongPress(
    defaultItems = menu?.items,
    defaultCenterItems = menu?.centerItems.orEmpty(),
    defaultFixedOrder = true,
    savedOverride = savedOverride,
)

/** 底排标点键（按底排标点的 [punctId]）在编辑面板右上角的友好称呼。 */
internal fun bottomPunctuationTitle(punctId: String): String =
    if (punctId == "period") "句号键" else "逗号键"

/** 要编辑哪一键的哪一套；[scope] 在打开面板时固定（九键是 [LongPressBubbleScope.T9]，字母布局是布局+中英文槽位），之后不再跟着当前键盘变。 */
internal data class LongPressBubbleEditRequest(
    val key: String,
    val scope: LongPressBubbleScope,
    /** 九键：要编辑的数字键（"2".."9"）和它的内置字母；null = 非九键字母布局那一套。 */
    val t9Digit: String? = null,
    val t9BuiltinLetters: List<String> = emptyList(),
    /** 九键 + 拂动 + 圆盘关着时不显示字母区（字母走四向拂动，气泡里只放自定义字符）。 */
    val t9HideLetters: Boolean = false,
    /**
     * 默认候选来自外部列表（底排逗号、句号键的快捷标点条），不是 xime.yaml 的手势表：
     * 非 null 时无覆盖显示它，恢复默认也回到它。null = 原来的字母键/九键模式。
     */
    val defaultTexts: List<String>? = null,
    /** 面板右上角显示的键名（如「逗号键」）；null 时照旧显示内部键名。 */
    val titleKeyLabel: String? = null,
    /** 面板右上角的作用域后缀（数字键的「 · 通用」）；null 时按作用域的语言槽位显示「 · 中文」/「 · 英文」。 */
    val scopeTagLabel: String? = null,
)

/**
 * 面板当前开着的是哪一键。放在键盘这一层，键盘根上画面板（[LongPressBubbleEditor]），
 * 按键手势松手时只调 [open]。
 */
internal object LongPressBubbleEditorHost {
    var request by mutableStateOf<LongPressBubbleEditRequest?>(null)
        private set

    /** 面板自己挂上来的「要关掉」：脏了就先问，干净就直接关（返回键、系统收起都走它）。 */
    internal var closeRequest: (() -> Unit)? = null

    fun open(
        key: String,
        scope: LongPressBubbleScope.Layout,
        defaultTexts: List<String>? = null,
        titleKeyLabel: String? = null,
        scopeTagLabel: String? = null,
    ) {
        request = LongPressBubbleEditRequest(
            key = key,
            scope = scope,
            defaultTexts = defaultTexts,
            titleKeyLabel = titleKeyLabel,
            scopeTagLabel = scopeTagLabel,
        )
    }

    /** 九键：编辑这个数字键长按气泡里的内容（自定义字符 + 字母）。[hideLetters] = 拂动开着，字母区不显示。 */
    fun openT9(digit: String, builtinLetters: List<String>, hideLetters: Boolean = false) {
        request = LongPressBubbleEditRequest(key = digit, scope = LongPressBubbleScope.T9, t9Digit = digit,
            t9BuiltinLetters = builtinLetters, t9HideLetters = hideLetters)
    }

    /** 直接关（不写盘）。 */
    fun close() {
        request = null
    }

    /** 面板开着时叫它：改过先确认，没改过直接关；面板没开就什么都不做。 */
    fun requestClose() {
        if (request == null) return
        val pending = closeRequest
        if (pending != null) pending() else close()
    }
}

/**
 * 长按气泡最右那格「编辑」那个动作：26 键、14 键、自定义合并键布局的字母键都用当前键盘对应的布局+中英文作用域，
 * 传入的是原合并键（14 键 qw、自建 we，拆开时的单字母已由调用方映射回原键）；
 * 九键（[t9] = true）是数字键 "2".."9"，只存一套。
 * 气泡只有「长按气泡」模式才有候选，按键那边（[KeyButton]）也只在有候选时才接。
 */
@Composable
internal fun rememberLongPressEditAction(key: String, english: Boolean, t9: Boolean = false,
    builtinLetters: List<String> = emptyList(), t9HideLetters: Boolean = false): (() -> Unit)? {
    val actions = LocalKeyboardInputActions.current
    if (t9) {
        // 九键：只有 "2".."9" 有长按气泡（1 键是分词、0 键是下一步）。
        if (key.length != 1 || key[0] !in '2'..'9') return null
        return remember(key, builtinLetters, t9HideLetters, actions) {
            {
                actions.onKeyFeedbackEffect?.invoke(key)
                LongPressBubbleEditorHost.openT9(key, builtinLetters, t9HideLetters)
            }
        }
    }
    if (key.isEmpty() || !key.all { it in 'a'..'z' }) return null
    val scope = KeysConfigHelper.currentLongPressScope(english)
    return remember(key, english, actions, scope) {
        {
            // 和按一下这个键一样响一下（音效、触感都在 FeedbackManager 里，尊重用户设置）。
            actions.onKeyFeedbackEffect?.invoke(key)
            LongPressBubbleEditorHost.open(key, scope)
        }
    }
}

/**
 * 默认候选来自键盘现算列表（底排逗号、句号键的快捷标点条，或数字键的上标+分数表，见 [rememberDigitLongPressEditAction]）
 * 的键的长按气泡编辑动作，不是 YAML 手势表。默认 [scope] 是当前键盘的中/英文作用域，数字键等可显式传共享作用域；
 * 保留键名不在字母键白名单里，单独走这个入口；[enabled] 为假（例如用户把候选清空）时返回 null。
 */
@Composable
internal fun rememberBottomPunctuationEditAction(
    key: String,
    english: Boolean,
    defaultTexts: List<String>,
    titleKeyLabel: String,
    enabled: Boolean,
    scope: LongPressBubbleScope.Layout = KeysConfigHelper.currentLongPressScope(english),
    scopeTagLabel: String? = null,
): (() -> Unit)? {
    val actions = LocalKeyboardInputActions.current
    return remember(key, english, scope, defaultTexts, titleKeyLabel, actions, enabled, scopeTagLabel) {
        if (!enabled) null else {
            val open: () -> Unit = {
                actions.onKeyFeedbackEffect?.invoke(key)
                LongPressBubbleEditorHost.open(
                    key = key,
                    scope = scope,
                    defaultTexts = defaultTexts,
                    titleKeyLabel = titleKeyLabel,
                    scopeTagLabel = scopeTagLabel,
                )
            }
            open
        }
    }
}

/** 数字键 0–9 长按气泡的编辑动作：三处数字键共用 [DIGIT_BUBBLE_SCOPE]，浮窗标题显示「数字 N 键 · 通用」。 */
@Composable
internal fun rememberDigitLongPressEditAction(
    digit: String,
    defaultTexts: List<String>,
    enabled: Boolean,
): (() -> Unit)? = rememberBottomPunctuationEditAction(
    key = digitBubbleKey(digit),
    english = false,
    defaultTexts = defaultTexts,
    titleKeyLabel = "数字 $digit 键",
    enabled = enabled,
    scope = DIGIT_BUBBLE_SCOPE,
    scopeTagLabel = SHARED_DIGIT_SCOPE_TAG,
)

/** 字母行一键的长按气泡最终内容：见 [resolveRowLongPressWithEdit]。 */
internal data class RowLongPressWithEdit(
    /** 气泡里的候选；null 或空列表都不出气泡。 */
    val items: List<String>?,
    /** 排在手指下的项。 */
    val centerItems: List<String>,
    /** 气泡出来后往上推打开的编辑；null = 这一键没有编辑。 */
    val editAction: (() -> Unit)?,
)

/**
 * 字母行（标准、紧凑、带侧栏外框）一键的长按气泡解析：
 * - 纯字母键（[key] 全是小写 a–z，允许 14 键这类两字母合并键）照旧：原样用调用方算好的列表与原有的 YAML 编辑入口。
 * - 其余键（中排 `;`、`'`、注音 `ㄅ` 这类配了 YAML 长按气泡的非字母键）接入 [LongPressBubbleScope.Layout] 覆盖：
 *   未覆盖沿用当前手势表的列表与手下项；保存过的非空列表按保存顺序出气泡（手下项优先用原锚点，不在其中就取首项）；
 *   清空的列表不出气泡。上推编辑与键盘读的是同一份覆盖，默认文本取未叠加覆盖的基础手势表。
 */
@Composable
internal fun resolveRowLongPressWithEdit(
    key: String,
    english: Boolean,
    currentLabels: List<String>?,
    currentCenterItems: List<String>,
): RowLongPressWithEdit {
    // 覆盖保存/恢复后 configVersion 递增，下面按它重算；在分支外无条件观察，保证调用顺序稳定。
    val cfgVer by KeysConfigHelper.configVersion.collectAsState()
    val editScope = KeysConfigHelper.currentLongPressScope(english)
    if (key.isNotEmpty() && key.all { it in 'a'..'z' }) {
        return RowLongPressWithEdit(
            items = currentLabels,
            centerItems = currentCenterItems,
            editAction = rememberLongPressEditAction(key, english),
        )
    }
    val resolved = remember(cfgVer, editScope, key, english, currentLabels, currentCenterItems) {
        val override = KeysConfigHelper.longPressBubbleOverride(editScope, key)
        val items = override ?: currentLabels
        val centerItems = when {
            override == null -> currentCenterItems
            override.isEmpty() -> emptyList()
            else -> {
                val anchor = currentCenterItems.firstOrNull()
                listOf(if (anchor != null && anchor in override) anchor else override.first())
            }
        }
        // 浮窗的默认文本取 YAML 基础表（不含覆盖）；基础表没有时退回当前列表，保证首次打开不空白。
        val baseDefaults = KeysConfigHelper.baseLongPressBubbleTexts(key, english).ifEmpty { currentLabels.orEmpty() }
        RowLongPressBase(items, centerItems, baseDefaults)
    }
    return RowLongPressWithEdit(
        items = resolved.items,
        centerItems = resolved.centerItems,
        editAction = rememberBottomPunctuationEditAction(
            key = key,
            english = english,
            defaultTexts = resolved.defaultTexts,
            // 换行这类控制字符进不了气泡的存储键（正常布局不会有），顺手不给编辑入口。
            enabled = !resolved.items.isNullOrEmpty() && key.none { it == '\n' || it == '\r' },
            titleKeyLabel = "键 $key",
            scope = editScope,
        ),
    )
}

/** [resolveRowLongPressWithEdit] 非字母分支的缓存结果。 */
private data class RowLongPressBase(
    val items: List<String>?,
    val centerItems: List<String>,
    val defaultTexts: List<String>,
)

/** 一次待确认的操作（同一个浮层里的确认条，不用第二个窗口）。 */
private class PendingConfirm(val prompt: String, val run: () -> Unit)

@Composable
internal fun LongPressBubbleEditor(candidateState: State<CandidateState>, profile: InputProfile) {
    // 键盘窗口关了就把面板收了，下次打开不会凭空又浮出来。
    DisposableEffect(Unit) { onDispose { LongPressBubbleEditorHost.close() } }
    val request = LongPressBubbleEditorHost.request ?: return
    val card = keyboardCardColors()
    // 正在组字的拼音只临时画在当前编辑框光标处；选词或取消后随状态一起收掉，不算正文。
    val composingPreview = candidateState.value.let { state ->
        if (state.isComposing || state.inputText.isNotEmpty()) state.shownPreedit(profile).ifEmpty { state.inputText } else ""
    }
    SideEffect {
        (LongPressBubbleEditTextHolder.editText as? BubbleEditorField)?.showComposingPreview(composingPreview)
    }
    // 面板浮在键盘上方：底边贴在键盘顶边。
    val density = LocalDensity.current
    val gap = with(density) { 8.dp.roundToPx() }
    val view = LocalView.current
    // 卡片高度上限：屏幕上真的看得见的「键盘上方」那块。输入框跟着内容长高，没这个上限的话，
    // 22 项候选就能把卡片撑到满屏、把键盘顶出屏幕（真机 11-24）。
    // 输入法窗口只有键盘那么高：它的顶边在屏幕上到哪儿，上面就只剩多少地方。
    val keyboardOnScreen = remember(view) { IntArray(2) }
    view.getLocationOnScreen(keyboardOnScreen)
    val screenHeightPx = view.resources.displayMetrics.heightPixels
    val topSafePx = topSafeInsetPx(view) + gap
    // 再和屏幕高的 0.6 取小，避免小屏或横屏时还是一大块；上下两边各留一个 gap。
    val minPanelPx = with(density) { 160.dp.roundToPx() }
    val heightCap = with(density) {
        val usable = (keyboardOnScreen[1] - topSafePx - gap).coerceAtLeast(0)
        // 位置还没算出来（视图尚未布局）时别把卡片做成 0 高，退回最小高度至少点得着。
        val capPx = if (usable <= 0) minPanelPx
            else minOf(usable, maxOf((screenHeightPx * 0.6f).toInt(), minPanelPx))
        capPx.toDp()
    }
    val position = remember(gap) { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
            layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset(
            (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            // 只往上夹到屏幕顶，绝不往下压：卡片太高时宁可贴着屏幕顶，也不能盖住键盘。
            // 高度已经被 [heightCap] 限住，正常情况下算出来本来就 ≥ 0。
            (anchorBounds.top - popupContentSize.height - gap).coerceAtLeast(0),
        )
    } }
    // 返回键第一层：API 33+ 在输入法窗口自己的 decorView 上注册（API 33 以下没有这套机制，靠服务侧 onKeyDown 兜底）。
    DisposableEffect(request) {
        val callback = if (AndroidPlatform.imeBackCallback)
            view.rootView.registerImeBackCallback { LongPressBubbleEditorHost.requestClose() } else null
        onDispose {
            if (callback != null)
                view.rootView.unregisterImeBackCallback(callback)
        }
    }
    Popup(popupPositionProvider = position,
        // 不抢焦点：抢了输入法窗口就收不到按键，键盘会卡住（真机 11-24）。没遮罩，键盘保持原样。
        properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
        // 第三层（View 体系的 BackHandler）：有就挂上，不靠它。
        if (androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current != null)
            androidx.activity.compose.BackHandler { LongPressBubbleEditorHost.requestClose() }
        if (request.t9Digit != null) T9EditorCard(request, card, heightCap)
        else EditorCard(request, card, heightCap)
    }
}

/**
 * 顶部安全区（状态栏、挖孔）的高度，px。
 * 输入法窗口本身不含状态栏，边衬区经常报 0，那就退回系统资源里的状态栏高度（再不行按 24dp 算）。
 */
private fun topSafeInsetPx(view: View): Int {
    val insets = androidx.core.view.ViewCompat.getRootWindowInsets(view)
    val reported = insets?.getInsets(
        androidx.core.view.WindowInsetsCompat.Type.statusBars() or
            androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.top ?: 0
    if (reported > 0) return reported
    val id = view.resources.getIdentifier("status_bar_height", "dimen", "android")
    val fromResource = if (id > 0) runCatching { view.resources.getDimensionPixelSize(id) }.getOrDefault(0) else 0
    return if (fromResource > 0) fromResource else (view.resources.displayMetrics.density * 24f).toInt()
}

/** 输入法窗口上的返回回调（API 33+）；窗口还没挂上或不支持时返回 null。 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun View.registerImeBackCallback(onBack: () -> Unit): OnBackInvokedCallback? = runCatching {
    val callback = OnBackInvokedCallback { onBack() }
    findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
    callback
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun View.unregisterImeBackCallback(callback: OnBackInvokedCallback) {
    runCatching { findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(callback) }
}

@Composable
private fun EditorCard(request: LongPressBubbleEditRequest, card: KeyboardCardColors, heightCap: Dp) {
    val context = LocalContext.current
    val bubbleScope = request.scope as? LongPressBubbleScope.Layout ?: return
    val english = bubbleScope.english
    val key = request.key
    val fieldRef = remember(request) { arrayOfNulls<BubbleEditorField>(1) }
    // 当前该展示的候选：底排标点键先看有没有原始覆盖（含空列表），没有才用请求里的默认候选条；
    // 其余键照旧读手势表（基础 YAML + 覆盖）。首次打开和恢复默认后的重载共用这一份口径。
    fun currentTexts(): List<String> {
        val defaults = request.defaultTexts
        if (defaults == null) return KeysConfigHelper.longPressBubbleTexts(bubbleScope, key)
        return KeysConfigHelper.longPressBubbleOverride(bubbleScope, key) ?: defaults
    }
    val initialTexts = remember(request) { currentTexts() }
    val initialActions = remember(request) { KeysConfigHelper.longPressBubbleActionItems(bubbleScope, key) }
    // 打开面板时（或上一次恢复默认/同步之后）的样子：「有没有改过」拿它比。
    var baseline by remember(request) { mutableStateOf(initialTexts.joinToString("\n")) }
    // 输入框里的原文；EditText 自己不是 Compose 状态，改动由 TextWatcher 抄进来。
    var text by remember(request) { mutableStateOf(baseline) }
    var actions by remember(request) { mutableStateOf(initialActions) }
    var count by remember(request) { mutableIntStateOf(initialTexts.size) }
    var confirm by remember(request) { mutableStateOf<PendingConfirm?>(null) }
    var closePrompt by remember(request) { mutableStateOf(false) }
    var message by remember(request) { mutableStateOf("") }
    var busy by remember(request) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // 纵向滚动只有外层一份（[BubbleEditorField] 自己不再滚）：滚动条状态提出来，光标看不见时由它去滚。
    val scrollState = rememberScrollState()
    // 可视区和输入框在窗口里的位置：随滚动变，用数组存，不进状态（否则每帧重组）。
    val viewportTop = remember(request) { floatArrayOf(0f) }
    val viewportBottom = remember(request) { floatArrayOf(0f) }
    val fieldTop = remember(request) { floatArrayOf(0f) }
    // 打开面板时那段 setText 也会报一次光标变化（光标在末尾）：那一下不滚，面板从顶上开始看。
    val skipInitialCaretReport = remember(request) { booleanArrayOf(true) }
    // 改过没有：输入框里的字变了，或者动作项的删除变了。
    val dirty = text != baseline || actions != initialActions

    fun lines(): List<String> =
        LongPressBubbleSymbols.clean(fieldRef[0]?.userText().orEmpty().split('\n'))

    fun show(joined: String) {
        val field = fieldRef[0] ?: return
        field.clearComposingPreview()
        field.setText(joined)
        field.setSelection(field.text.length)
        text = joined
        count = LongPressBubbleSymbols.clean(joined.split('\n')).size
    }

    fun reloadField() {
        val values = currentTexts()
        baseline = values.joinToString("\n")
        actions = KeysConfigHelper.longPressBubbleActionItems(bubbleScope, key)
        show(baseline)
    }

    /**
     * 把光标带进可视区：插入、删字、点按定位之后调。
     * 只在光标真的出界时滚（滚到能看见那一行就停），本来就在可视区里一动不动——
     * 否则每敲一个字都把面板弹到底，用户想往上翻查就翻不了。
     */
    fun revealCaret() {
        val field = fieldRef[0] ?: return
        val layout = field.layout ?: return
        if (scrollState.isScrollInProgress) return
        // 只吞「刚打开、还没动过」的那一下：字没改、也还没滚过，那只能是打开时的 setText；
        // 用户真的插字/删字（字变了）或已经在翻看的，照常把光标带回来。
        if (skipInitialCaretReport[0]) {
            if (scrollState.value == 0 && text == baseline) return
            skipInitialCaretReport[0] = false
        }
        val offset = field.selectionEnd.coerceIn(0, field.text.length)
        val line = layout.getLineForOffset(offset)
        // 行位置是相对文字的（不算内边距）；输入框自己不再滚，scrollY 正常是 0，减一下只是防以后又给它范围。
        val textTop = fieldTop[0] + field.extendedPaddingTop - field.scrollY
        val caretTop = textTop + layout.getLineTop(line)
        val caretBottom = textTop + layout.getLineBottom(line)
        val margin = with(density) { 6.dp.toPx() }
        val visibleTop = viewportTop[0] + margin
        val visibleBottom = viewportBottom[0] - margin
        val delta = when {
            caretTop < visibleTop -> caretTop - visibleTop
            caretBottom > visibleBottom -> caretBottom - visibleBottom
            else -> 0f
        }
        if (delta != 0f) scope.launch { scrollState.scrollTo((scrollState.value + delta).roundToInt()) }
    }

    /** 返回键 / 系统要收起面板：没改过直接关，改过先问。 */
    fun requestClose() {
        if (busy) return
        if (dirty) closePrompt = true else LongPressBubbleEditorHost.close()
    }

    // 写盘、重新读配置（要解析 xime.yaml）不放在主线程上，和「按键符号」设置页一样。
    fun defaults(everyKey: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                if (everyKey) KeysConfigHelper.resetAllLongPressBubbleTexts(context, bubbleScope)
                else KeysConfigHelper.resetLongPressBubbleTexts(context, bubbleScope, key)
            } }.onSuccess {
                reloadField()
                message = if (everyKey) "已恢复所有键的默认候选" else "已恢复这一键的默认候选"
            }.onFailure { message = "恢复失败：${it.message}" }
            busy = false
        }
    }

    fun sync(everyKey: Boolean) {
        if (busy) return
        val values = lines()
        val target = if (english) "中文" else "英文"
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                if (everyKey) KeysConfigHelper.syncAllLongPressBubbleTexts(context, bubbleScope, key, values)
                else KeysConfigHelper.saveLongPressBubbleTextsTo(context, bubbleScope, key, values)
            } }.onSuccess { message = if (everyKey) "已把所有键同步到$target" else "已把这一键同步到$target" }
                .onFailure { message = "同步失败：${it.message}" }
            busy = false
        }
    }

    fun save() {
        if (busy) return
        val values = lines()
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                KeysConfigHelper.saveLongPressBubbleTexts(context, bubbleScope, key, values, actions)
            } }.onSuccess { LongPressBubbleEditorHost.close() }
                .onFailure { message = "保存失败：${it.message}" }
            busy = false
        }
    }

    // 服务层随时可能叫关（返回键、收起键盘）：每次重组把最新的闭包放进去，注册只注册一个桥。
    val closeRef = remember(request) { arrayOfNulls<() -> Unit>(1) }
    closeRef[0] = { requestClose() }

    DisposableEffect(request) {
        // 服务层（onKeyDown、收起输入法）用这个 lambda 让面板自己决定关不关；每帧刷新到最新的闭包。
        val bridge: () -> Unit = { closeRef[0]?.invoke() }
        LongPressBubbleEditorHost.closeRequest = bridge
        onDispose {
            if (LongPressBubbleEditorHost.closeRequest === bridge) LongPressBubbleEditorHost.closeRequest = null
            if (LongPressBubbleEditTextHolder.editText === fieldRef[0]) LongPressBubbleEditTextHolder.editText = null
        }
    }

    BoxWithConstraints {
        val panelWidth = (maxWidth - 24.dp).coerceAtMost(400.dp).coerceAtLeast(220.dp)
        // 卡片高度上限：键盘上方那块（heightCap）；heightCap 再兜一层 Popup 窗口自己的约束。
        // 内容超出就在卡片里滚（外层这一份 verticalScroll），底边始终贴着键盘上方。
        Column(
            Modifier.width(panelWidth)
                .heightIn(max = minOf(heightCap, (maxHeight - 16.dp).coerceAtLeast(120.dp)))
                // 可视区在窗口里的上下边：判断光标有没有被滚出面板（用数组存，滚动时不重组）。
                .onGloballyPositioned { coordinates ->
                    val top = coordinates.positionInRoot().y
                    viewportTop[0] = top
                    viewportBottom[0] = top + coordinates.size.height
                }
                .clip(RoundedCornerShape(16.dp)).background(card.card)
                // 纵向滚动只此一份：输入框自己不再滚（[BubbleEditorField]）。
                .verticalScroll(scrollState)
                .padding(14.dp).testTag("long-press-bubble-editor"),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("长按气泡符号", color = card.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("每行一个候选，可添加、删除或修改", color = card.text.copy(alpha = .6f), fontSize = 12.sp)
                }
                Text("${request.titleKeyLabel ?: "键 $key"}${request.scopeTagLabel ?: if (english) " · 英文" else " · 中文"}",
                    color = card.text.copy(alpha = .6f),
                    fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                // 不写盘、不确认，直接关掉（没保存的改动本来就不生效，和「还原修改」同一个结果）。
                Box(Modifier.padding(start = 4.dp).size(28.dp).clip(RoundedCornerShape(14.dp))
                    .clickable { LongPressBubbleEditorHost.close() }
                    .testTag("long-press-bubble-close"), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, "关闭", tint = card.text.copy(alpha = .6f),
                        modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            AndroidView(
                factory = { ctx ->
                    val density = ctx.resources.displayMetrics.density
                    fun px(dp: Int) = (dp * density).toInt()
                    BubbleEditorField(ctx).apply {
                        val edit = this
                        setText(initialTexts.joinToString("\n"))
                        setSelection(text.length)
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        isSingleLine = false
                        gravity = Gravity.TOP or Gravity.START
                        // 输入法是他自己：按键由 ImeKeyRouter 打进这个框，不弹系统键盘。
                        showSoftInputOnFocus = false
                        includeFontPadding = false
                        textSize = 16f
                        setPadding(px(10), px(8), px(10), px(8))
                        setTextColor(card.text.toArgb())
                        setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                        hint = "u\nU\nū…"
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        // 高度跟着内容走；空的时候仍占原来那么大（点击也能落到框里）。
                        minimumHeight = px(132)
                        addTextChangedListener(object : TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                            override fun afterTextChanged(s: Editable?) {
                                if (edit.isUpdatingComposingPreview) return
                                text = edit.userText()
                                count = LongPressBubbleSymbols.clean(text.split('\n')).size
                            }
                        })
                        fieldRef[0] = this
                        LongPressBubbleEditTextHolder.editText = this
                    }
                },
                update = { edit ->
                    edit.setTextColor(card.text.toArgb())
                    edit.setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                    // 光标变了（程序化插入、点按定位）就把光标带回可视区。
                    edit.onCaretChanged = { revealCaret() }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 132.dp)
                    .onGloballyPositioned { fieldTop[0] = it.positionInRoot().y }
                    .testTag("long-press-bubble-field"),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    // 项数不再截断：多了就分成多行显示（见 KeyboardKeyMetrics.longPressGridShape）。
                    "共 $count 项，项数多时会分成多行显示",
                    color = card.text.copy(alpha = .5f),
                    fontSize = 11.sp, modifier = Modifier.weight(1f),
                )
                if (message.isNotEmpty()) Text(message, color = card.text.copy(alpha = .7f), fontSize = 11.sp)
            }
            // 只读的动作项（复制、光标这类，action 不是 commit）：可删不可改，保存时按原顺序写回。
            actions.forEachIndexed { index, def ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${KeysConfigHelper.actionId(def)} · ${def.action?.value ?: "不动作"}",
                        color = card.text.copy(alpha = .5f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp))
                        .combinedClickable(onClick = {
                            actions = actions.filterIndexed { i, _ -> i != index }
                        }, onLongClick = {})
                        .testTag("long-press-bubble-action-$index"),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, "删掉这一项", tint = card.text.copy(alpha = .5f),
                            modifier = Modifier.size(14.dp))
                    }
                }
            }
            confirm?.let { pending ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(pending.prompt, color = card.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    EditorButton("取消", "cancel", card, filled = false, width = 56.dp, onClick = { confirm = null })
                    EditorButton("确定", "confirm", card, filled = true, width = 56.dp,
                        modifier = Modifier.padding(start = 8.dp), onClick = {
                            confirm = null
                            pending.run()
                        })
                }
            }
            // 改过再按返回：先问（同一浮层，不另开窗口）。
            if (closePrompt) {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("有未保存的修改", color = card.text, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditorButton("继续编辑", "keep-editing", card, filled = false, modifier = Modifier.weight(1f),
                            onClick = { closePrompt = false })
                        EditorButton("不保存", "discard", card, filled = false, modifier = Modifier.weight(1f),
                            onClick = { LongPressBubbleEditorHost.close() })
                        EditorButton("保存", "save-and-close", card, filled = true, modifier = Modifier.weight(1f),
                            onClick = { save() })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorButton("默认", "default", card, filled = false, modifier = Modifier.weight(1f),
                    onClick = { confirm = PendingConfirm("恢复这一键的默认候选？") { defaults(everyKey = false) } },
                    onLongClick = { confirm = PendingConfirm("恢复所有键的默认候选？") { defaults(everyKey = true) } })
                // 数字共享作用域不分中英文（同九键面板）：藏掉同步按钮，免得写进没人读的反向槽位。
                if (bubbleScope != DIGIT_BUBBLE_SCOPE) {
                    EditorButton("同步", "sync", card, filled = false, modifier = Modifier.weight(1f),
                        onClick = {
                            confirm = PendingConfirm("把这一键的候选同步到${if (english) "中文" else "英文"}？") {
                                sync(everyKey = false)
                            }
                        },
                        onLongClick = {
                            confirm = PendingConfirm("把所有键同步到${if (english) "中文" else "英文"}？") { sync(everyKey = true) }
                        })
                }
                EditorButton("还原修改", "revert", card, filled = false, modifier = Modifier.weight(1f), onClick = {
                    actions = initialActions
                    confirm = null
                    message = ""
                    show(baseline)
                })
                EditorButton("保存", "save", card, filled = true, modifier = Modifier.weight(1f), onClick = { save() })
            }
            Text(if (bubbleScope != DIGIT_BUBBLE_SCOPE) "长按「默认」恢复所有键；长按「同步」把所有键同步过去"
                else "长按「默认」恢复所有数字键的默认候选",
                color = card.text.copy(alpha = .45f), fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/**
 * 九键数字键的长按气泡编辑面板：上面几行自定义字符（直接上屏）+ 最下面一行本键字母（进拼音）。
 *
 * 和 [EditorCard] 同一套做法：Popup 里不压暗、不抢焦点，纵向滚动只有外层一份（[BubbleEditorField]），
 * 卡片高度上限 [heightCap]、返回三层拦截、× 关闭、脏状态确认都沿用；区别是两个输入框
 * （按键打进最后点过的那个，默认「自定义字符」）和没有「同步」（只有一套存储，不分中英文）。
 */
@Composable
private fun T9EditorCard(request: LongPressBubbleEditRequest, card: KeyboardCardColors, heightCap: Dp) {
    if (request.scope != LongPressBubbleScope.T9) return
    val digit = request.t9Digit ?: return
    // 拂动开着、圆盘关着时不显示字母区（见 [LongPressBubbleEditRequest.t9HideLetters]）。
    val hideLetters = request.t9HideLetters
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val lettersRef = remember(request) { arrayOfNulls<BubbleEditorField>(1) }
    val extrasRef = remember(request) { arrayOfNulls<BubbleEditorField>(1) }
    // 没覆盖过底部一行就用布局内置的（单个字母归一成大写），自定义是存过的那份。
    val builtinItems = remember(request) { T9LongPressBubble.cleanBottomItems(request.t9BuiltinLetters) }
    val existingBottomOverride = remember(request) { T9LongPressBubble.bottomItems(context, digit) }
    val initialBottom = remember(request) {
        T9LongPressBubble.resolvedBottomItems(existingBottomOverride, builtinItems).joinToString("\n")
    }
    val initialExtras = remember(request) {
        T9LongPressBubble.extras(context, digit)?.joinToString("\n") ?: ""
    }
    var baselineBottom by remember(request) { mutableStateOf(initialBottom) }
    var baselineExtras by remember(request) { mutableStateOf(initialExtras) }
    var bottomText by remember(request) { mutableStateOf(initialBottom) }
    var extrasText by remember(request) { mutableStateOf(initialExtras) }
    var message by remember(request) { mutableStateOf("") }
    var busy by remember(request) { mutableStateOf(false) }
    var confirm by remember(request) { mutableStateOf<PendingConfirm?>(null) }
    var closePrompt by remember(request) { mutableStateOf(false) }
    // 按键打进哪个框：0 = 底部一行，1 = 自定义区域（默认）。点一下那个框就切过去，框上加一圈浅边框看得出来。
    var activeField by remember(request) { mutableIntStateOf(1) }
    val dirty = bottomText != baselineBottom || extrasText != baselineExtras
    val bottomCount = T9LongPressBubble.cleanBottomItems(bottomText.split('\n')).size
    val extras = T9LongPressBubble.cleanExtras(extrasText.split('\n'))

    // 可视区和两个框在窗口里的位置：随滚动变，用数组存，不进状态。
    val viewportTop = remember(request) { floatArrayOf(0f) }
    val viewportBottom = remember(request) { floatArrayOf(0f) }
    val lettersTop = remember(request) { floatArrayOf(0f) }
    val extrasTop = remember(request) { floatArrayOf(0f) }
    val skipFirstCaret = remember(request) { booleanArrayOf(true) }

    fun revealCaret(field: BubbleEditorField?, top: FloatArray) {
        val layout = field?.layout ?: return
        if (scrollState.isScrollInProgress) return
        if (skipFirstCaret[0]) {
            skipFirstCaret[0] = false
            return
        }
        val offset = field.selectionEnd.coerceIn(0, field.text.length)
        val line = layout.getLineForOffset(offset)
        val textTop = top[0] + field.extendedPaddingTop - field.scrollY
        val caretTop = textTop + layout.getLineTop(line)
        val caretBottom = textTop + layout.getLineBottom(line)
        val margin = with(density) { 6.dp.toPx() }
        val visibleTop = viewportTop[0] + margin
        val visibleBottom = viewportBottom[0] - margin
        val delta = when {
            caretTop < visibleTop -> caretTop - visibleTop
            caretBottom > visibleBottom -> caretBottom - visibleBottom
            else -> 0f
        }
        if (delta != 0f) scope.launch { scrollState.scrollTo((scrollState.value + delta).roundToInt()) }
    }

    fun applyTexts(joinedBottom: String, joinedExtras: String, newBaseline: Boolean = false) {
        lettersRef[0]?.let {
            it.clearComposingPreview()
            it.setText(joinedBottom)
            it.setSelection(it.text.length)
        }
        extrasRef[0]?.let {
            it.clearComposingPreview()
            it.setText(joinedExtras)
            it.setSelection(it.text.length)
        }
        bottomText = joinedBottom
        extrasText = joinedExtras
        if (newBaseline) {
            baselineBottom = joinedBottom
            baselineExtras = joinedExtras
        }
    }

    fun save() {
        if (busy) return
        val values = T9LongPressBubble.cleanExtras(extrasText.split('\n'))
        busy = true
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    // 底部区域隐藏（拂动开着）时不动原覆盖：没覆盖过仍是未覆盖，显式空列表也保持空。
                    val bottom = T9LongPressBubble.bottomItemsForSave(
                        hideBottom = hideLetters,
                        existingOverride = T9LongPressBubble.bottomItems(context, digit),
                        edited = bottomText.split('\n'),
                    )
                    T9LongPressBubble.save(context, digit, bottom, values)
                }
            }.onSuccess { LongPressBubbleEditorHost.close() }
                .onFailure { message = "保存失败：${it.message}" }
            busy = false
        }
    }

    fun defaults() {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { T9LongPressBubble.remove(context, digit) } }
                .onSuccess {
                    applyTexts(builtinItems.joinToString("\n"), "", newBaseline = true)
                    message = "已恢复这一键的默认"
                }
                .onFailure { message = "恢复失败：${it.message}" }
            busy = false
        }
    }

    // 服务层随时可能叫关（返回键、收起键盘）：脏了先问，干净直接关。
    val closeRef = remember(request) { arrayOfNulls<() -> Unit>(1) }
    closeRef[0] = { if (!busy) (if (dirty) closePrompt = true else LongPressBubbleEditorHost.close()) }
    DisposableEffect(request) {
        val bridge: () -> Unit = { closeRef[0]?.invoke() }
        LongPressBubbleEditorHost.closeRequest = bridge
        onDispose {
            if (LongPressBubbleEditorHost.closeRequest === bridge) LongPressBubbleEditorHost.closeRequest = null
            if (LongPressBubbleEditTextHolder.editText === lettersRef[0] ||
                LongPressBubbleEditTextHolder.editText === extrasRef[0]) LongPressBubbleEditTextHolder.editText = null
        }
    }

    BoxWithConstraints {
        val panelWidth = (maxWidth - 24.dp).coerceAtMost(400.dp).coerceAtLeast(220.dp)
        Column(
            Modifier.width(panelWidth)
                .heightIn(max = minOf(heightCap, (maxHeight - 16.dp).coerceAtLeast(120.dp)))
                .onGloballyPositioned { coordinates ->
                    val top = coordinates.positionInRoot().y
                    viewportTop[0] = top
                    viewportBottom[0] = top + coordinates.size.height
                }
                .clip(RoundedCornerShape(16.dp)).background(card.card)
                .verticalScroll(scrollState)
                .padding(14.dp).testTag("long-press-bubble-t9-editor"),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("九键长按气泡", color = card.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("单个字母进拼音，其他内容直接上屏", color = card.text.copy(alpha = .6f), fontSize = 12.sp)
                }
                Text("键 $digit", color = card.text.copy(alpha = .6f), fontSize = 12.sp,
                    modifier = Modifier.padding(start = 8.dp))
                Box(Modifier.padding(start = 4.dp).size(28.dp).clip(RoundedCornerShape(14.dp))
                    .clickable { LongPressBubbleEditorHost.close() }
                    .testTag("long-press-bubble-t9-close"), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, "关闭", tint = card.text.copy(alpha = .6f),
                        modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            if (hideLetters) {
                // 拂动开着、圆盘关着：字母走四向拂动，气泡里只放自定义字符，字母区不显示。
                Text("拂动开着时字母走四向拂动，气泡里只放自定义区域",
                    color = card.text.copy(alpha = .55f), fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 6.dp))
            } else {
                Text("底部一行（单个字母进拼音，其他直接上屏）", color = card.text.copy(alpha = .7f), fontSize = 12.sp)
                AndroidView(
                    factory = { ctx ->
                        val d = ctx.resources.displayMetrics.density
                        fun px(dp: Int) = (dp * d).toInt()
                        BubbleEditorField(ctx).apply {
                            val edit = this
                            panelFocused = activeField == 0
                            setText(initialBottom)
                            setSelection(text.length)
                            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                            isSingleLine = false
                            gravity = Gravity.TOP or Gravity.START
                            showSoftInputOnFocus = false
                            includeFontPadding = false
                            textSize = 16f
                            setPadding(px(10), px(8), px(10), px(8))
                            setTextColor(card.text.toArgb())
                            setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                            hint = builtinItems.joinToString("\n").ifEmpty { "a\nb\nc…" }
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            minimumHeight = px(64)
                            onPressed = {
                                activeField = 0
                                lettersRef[0]?.panelFocused = true
                                extrasRef[0]?.panelFocused = false
                                LongPressBubbleEditTextHolder.editText = this
                            }
                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                                override fun afterTextChanged(s: Editable?) {
                                    if (edit.isUpdatingComposingPreview) return
                                    bottomText = edit.userText()
                                }
                            })
                            lettersRef[0] = this
                        }
                    },
                    update = { edit ->
                        edit.setTextColor(card.text.toArgb())
                        edit.setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                        edit.panelFocused = activeField == 0
                        edit.onCaretChanged = { revealCaret(lettersRef[0], lettersTop) }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 64.dp)
                        .then(if (activeField == 0) Modifier.border(1.dp, card.text.copy(alpha = .35f),
                            RoundedCornerShape(8.dp)) else Modifier)
                        .onGloballyPositioned { lettersTop[0] = it.positionInRoot().y }
                        .testTag("long-press-bubble-t9-letters"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("自定义区域（单个字母进拼音，其他直接上屏）", color = card.text.copy(alpha = .7f), fontSize = 12.sp)
            AndroidView(
                factory = { ctx ->
                    val d = ctx.resources.displayMetrics.density
                    fun px(dp: Int) = (dp * d).toInt()
                    BubbleEditorField(ctx).apply {
                        val edit = this
                        panelFocused = activeField == 1
                        setText(initialExtras)
                        setSelection(text.length)
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        isSingleLine = false
                        gravity = Gravity.TOP or Gravity.START
                        showSoftInputOnFocus = false
                        includeFontPadding = false
                        textSize = 16f
                        setPadding(px(10), px(8), px(10), px(8))
                        setTextColor(card.text.toArgb())
                        setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                        hint = "①\n②\n…"
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        minimumHeight = px(132)
                        onPressed = {
                            activeField = 1
                            extrasRef[0]?.panelFocused = true
                            lettersRef[0]?.panelFocused = false
                            LongPressBubbleEditTextHolder.editText = this
                        }
                        addTextChangedListener(object : TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                            override fun afterTextChanged(s: Editable?) {
                                if (edit.isUpdatingComposingPreview) return
                                extrasText = edit.userText()
                            }
                        })
                        extrasRef[0] = this
                        // 默认按键打进自定义字符这一框（面板里最主要的那块）。
                        LongPressBubbleEditTextHolder.editText = this
                    }
                },
                update = { edit ->
                    edit.setTextColor(card.text.toArgb())
                    edit.setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                    edit.panelFocused = activeField == 1
                    edit.onCaretChanged = { revealCaret(extrasRef[0], extrasTop) }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 132.dp)
                    .then(if (activeField == 1) Modifier.border(1.dp, card.text.copy(alpha = .35f),
                        RoundedCornerShape(8.dp)) else Modifier)
                    .onGloballyPositioned { extrasTop[0] = it.positionInRoot().y }
                    .testTag("long-press-bubble-t9-extras"),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("底部 $bottomCount 项 · 自定义 ${extras.size}/${T9LongPressBubble.MAX_EXTRAS} 项",
                    color = card.text.copy(alpha = .5f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                if (message.isNotEmpty()) Text(message, color = card.text.copy(alpha = .7f), fontSize = 11.sp)
            }
            if (extras.size > T9LongPressBubble.MAX_EXTRAS ||
                extrasText.split('\n').count { it.trim().isNotEmpty() } > T9LongPressBubble.MAX_EXTRAS) {
                Text("自定义最多 ${T9LongPressBubble.MAX_EXTRAS} 项，多出来的不会保存",
                    color = card.text.copy(alpha = .6f), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
            }
            confirm?.let { pending ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(pending.prompt, color = card.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    EditorButton("取消", "t9-cancel", card, filled = false, width = 56.dp, onClick = { confirm = null })
                    EditorButton("确定", "t9-confirm", card, filled = true, width = 56.dp,
                        modifier = Modifier.padding(start = 8.dp), onClick = {
                            confirm = null
                            pending.run()
                        })
                }
            }
            if (closePrompt) {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("有未保存的修改", color = card.text, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditorButton("继续编辑", "t9-keep-editing", card, filled = false, modifier = Modifier.weight(1f),
                            onClick = { closePrompt = false })
                        EditorButton("不保存", "t9-discard", card, filled = false, modifier = Modifier.weight(1f),
                            onClick = { LongPressBubbleEditorHost.close() })
                        EditorButton("保存", "t9-save-and-close", card, filled = true, modifier = Modifier.weight(1f),
                            onClick = { save() })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorButton("默认", "t9-default", card, filled = false, modifier = Modifier.weight(1f),
                    onClick = { confirm = PendingConfirm("底部一行回到布局内置、自定义区域清空？") { defaults() } })
                EditorButton("还原修改", "t9-revert", card, filled = false, modifier = Modifier.weight(1f), onClick = {
                    confirm = null
                    message = ""
                    applyTexts(baselineBottom, baselineExtras)
                })
                EditorButton("保存", "t9-save", card, filled = true, modifier = Modifier.weight(1f), onClick = { save() })
            }
            Text("每行一个，底部一行始终居中放在气泡最下面；单个字母进拼音，其他直接上屏",
                color = card.text.copy(alpha = .45f), fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorButton(text: String, tag: String, card: KeyboardCardColors, filled: Boolean,
    modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp? = null,
    onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val background = if (filled) MaterialTheme.colorScheme.primary.copy(alpha = .9f) else card.text.copy(alpha = .10f)
    val foreground = if (filled) MaterialTheme.colorScheme.onPrimary else card.text
    Box(modifier.then(if (width != null) Modifier.width(width) else Modifier).height(36.dp)
        .clip(RoundedCornerShape(10.dp)).background(background)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .testTag("long-press-bubble-$tag"),
        contentAlignment = Alignment.Center) {
        Text(text, color = foreground, fontSize = 13.sp, maxLines = 1)
    }
}
