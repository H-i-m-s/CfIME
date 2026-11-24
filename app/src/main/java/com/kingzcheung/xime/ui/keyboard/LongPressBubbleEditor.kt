package com.kingzcheung.xime.ui.keyboard

import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.kingzcheung.xime.service.LongPressBubbleEditTextHolder
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LongPressBubbleSymbols
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 长按气泡最右那格「编辑」打开的面板：改这一键长按气泡里的候选，一行一个上屏文本。
 *
 * 面板是键盘窗口里的 Compose Popup（同 [PreeditEditorPanel] 的做法，不用系统 Dialog）：
 * 一层不吃触摸的半透明遮罩（键盘照样看得见、按得到），上面是面板本身。
 * 面板开着时键盘的按键打到面板的输入框（见 ImeKeyRouter 与 [LongPressBubbleEditTextHolder]），
 * 候选不进 Rime，回车换行、退格删除，都是纯文本。
 *
 * 默认：短按恢复这一键（删掉覆盖，回到 xime.yaml 的值）；长按恢复所有键。都要二次确认，不做撤销。
 * 同步：短按把这一键的候选写到另一种语言（中文 ↔ 英文的 qwerty / qwerty_en）；长按把所有键同步过去。
 * 还原修改：丢掉没保存的改动，回到打开面板时的样子。保存：写入并关闭。
 */

/** 要编辑哪一键的哪一套（中文 / 英文）。 */
internal data class LongPressBubbleEditRequest(val key: String, val english: Boolean)

/**
 * 面板当前开着的是哪一键。放在键盘这一层，键盘根上画面板（[LongPressBubbleEditor]），
 * 按键手势松手时只调 [open]。
 */
internal object LongPressBubbleEditorHost {
    var request by mutableStateOf<LongPressBubbleEditRequest?>(null)
        private set

    fun open(key: String, english: Boolean) {
        request = LongPressBubbleEditRequest(key, english)
    }

    fun close() {
        request = null
    }
}

/**
 * 字母键（含合并键 we）上「编辑」那格：只给 26 键字母键，14 键、九键、日语假名圆盘没有。
 * 气泡只有「长按气泡」模式才有候选，按键那边（[KeyButton]）也只在有候选时才加这一格。
 */
@Composable
internal fun rememberLongPressEditAction(key: String, english: Boolean): (() -> Unit)? {
    if (LocalFourteenKeyLayout.current) return null
    if (key.isEmpty() || !key.all { it in 'a'..'z' }) return null
    return remember(key, english) { { LongPressBubbleEditorHost.open(key, english) } }
}

/** 一次待确认的操作（同一个浮层里的确认条，不用第二个窗口）。 */
private class PendingConfirm(val prompt: String, val run: () -> Unit)

@Composable
internal fun LongPressBubbleEditor() {
    // 键盘窗口关了就把面板收了，下次打开不会凭空又浮出来。
    DisposableEffect(Unit) { onDispose { LongPressBubbleEditorHost.close() } }
    val request = LongPressBubbleEditorHost.request ?: return
    val card = keyboardCardColors()
    EditorScrim(card.scrim)
    // 面板浮在键盘上方：底边贴在键盘顶边，放不下就贴屏幕顶。
    val density = LocalDensity.current
    val gap = with(density) { 8.dp.roundToPx() }
    val position = remember(gap) { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
            layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset(
            (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            (anchorBounds.top - popupContentSize.height - gap)
                .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
        )
    } }
    Popup(popupPositionProvider = position,
        properties = PopupProperties(focusable = true, dismissOnBackPress = false, dismissOnClickOutside = false)) {
        // 返回键：不保存直接关掉（改过的都没了，和「还原修改」同一个目的）。
        if (androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current != null)
            androidx.activity.compose.BackHandler { LongPressBubbleEditorHost.close() }
        EditorCard(request, card)
    }
}

/** 不吃触摸的遮罩：按键还要打得进来（面板开着时按键打到面板的输入框）。 */
@Composable
private fun EditorScrim(color: Color) {
    val position = remember { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
            layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset(0, 0)
    } }
    Popup(popupPositionProvider = position, properties = DisplayOnlyPopupProperties) {
        Box(Modifier.fillMaxSize().background(color))
    }
}

@Composable
private fun EditorCard(request: LongPressBubbleEditRequest, card: KeyboardCardColors) {
    val context = LocalContext.current
    val english = request.english
    val key = request.key
    val fieldRef = remember(request) { arrayOfNulls<EditText>(1) }
    val initialTexts = remember(request) { KeysConfigHelper.longPressBubbleTexts(key, english) }
    val initialActions = remember(request) { KeysConfigHelper.longPressBubbleActionItems(key, english) }
    // 「还原修改」回到打开面板时的样子。
    var baseline by remember(request) { mutableStateOf(initialTexts) }
    var actions by remember(request) { mutableStateOf(initialActions) }
    var count by remember(request) { mutableIntStateOf(initialTexts.size) }
    var confirm by remember(request) { mutableStateOf<PendingConfirm?>(null) }
    var message by remember(request) { mutableStateOf("") }
    var busy by remember(request) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun lines(): List<String> =
        LongPressBubbleSymbols.clean(fieldRef[0]?.text?.toString().orEmpty().split('\n'))

    fun show(values: List<String>) {
        val field = fieldRef[0] ?: return
        field.setText(values.joinToString("\n"))
        field.setSelection(field.text.length)
        count = values.size
    }

    fun reloadField() {
        val values = KeysConfigHelper.longPressBubbleTexts(key, english)
        baseline = values
        actions = KeysConfigHelper.longPressBubbleActionItems(key, english)
        show(values)
    }

    // 写盘、重新读配置（要解析 xime.yaml）不放在主线程上，和「按键符号」设置页一样。
    fun defaults(everyKey: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                if (everyKey) KeysConfigHelper.resetAllLongPressBubbleTexts(context, english)
                else KeysConfigHelper.resetLongPressBubbleTexts(context, key, english)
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
                if (everyKey) KeysConfigHelper.syncAllLongPressBubbleTexts(context, english, key, values)
                else KeysConfigHelper.saveLongPressBubbleTextsTo(context, key, english, values)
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
                KeysConfigHelper.saveLongPressBubbleTexts(context, key, english, values, actions)
            } }.onSuccess { LongPressBubbleEditorHost.close() }
                .onFailure { message = "保存失败：${it.message}" }
            busy = false
        }
    }

    DisposableEffect(request) {
        onDispose {
            if (LongPressBubbleEditTextHolder.editText === fieldRef[0]) LongPressBubbleEditTextHolder.editText = null
        }
    }

    BoxWithConstraints {
        val panelWidth = (maxWidth - 24.dp).coerceAtMost(400.dp).coerceAtLeast(220.dp)
        // 横屏、悬浮键盘时键盘上方没那么多地方：面板不超出可用高度，多出来的部分滑动看。
        Column(
            Modifier.width(panelWidth).heightIn(max = (maxHeight - 16.dp).coerceAtLeast(200.dp))
                .clip(RoundedCornerShape(16.dp)).background(card.card)
                .verticalScroll(rememberScrollState())
                .padding(14.dp).testTag("long-press-bubble-editor"),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("长按气泡符号", color = card.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("每行一个候选，可添加、删除或修改", color = card.text.copy(alpha = .6f), fontSize = 12.sp)
                }
                Text("键 $key${if (english) " · 英文" else " · 中文"}", color = card.text.copy(alpha = .6f),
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
                    EditText(ctx).apply {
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
                        addTextChangedListener(object : TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                            override fun afterTextChanged(s: Editable?) {
                                count = LongPressBubbleSymbols.clean(s?.toString().orEmpty().split('\n')).size
                            }
                        })
                        fieldRef[0] = this
                        LongPressBubbleEditTextHolder.editText = this
                    }
                },
                update = { edit ->
                    edit.setTextColor(card.text.toArgb())
                    edit.setHintTextColor(card.text.copy(alpha = .4f).toArgb())
                },
                modifier = Modifier.fillMaxWidth().height(132.dp).testTag("long-press-bubble-field"),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (count > LongPressBubbleSymbols.MAX_ITEMS) "共 $count 项，超过 ${LongPressBubbleSymbols.MAX_ITEMS} 项"
                    else "共 $count 项",
                    color = card.text.copy(alpha = if (count > LongPressBubbleSymbols.MAX_ITEMS) .85f else .5f),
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
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorButton("默认", "default", card, filled = false, modifier = Modifier.weight(1f),
                    onClick = { confirm = PendingConfirm("恢复这一键的默认候选？") { defaults(everyKey = false) } },
                    onLongClick = { confirm = PendingConfirm("恢复所有键的默认候选？") { defaults(everyKey = true) } })
                EditorButton("同步", "sync", card, filled = false, modifier = Modifier.weight(1f),
                    onClick = {
                        confirm = PendingConfirm("把这一键的候选同步到${if (english) "中文" else "英文"}？") {
                            sync(everyKey = false)
                        }
                    },
                    onLongClick = {
                        confirm = PendingConfirm("把所有键同步到${if (english) "中文" else "英文"}？") { sync(everyKey = true) }
                    })
                EditorButton("还原修改", "revert", card, filled = false, modifier = Modifier.weight(1f), onClick = {
                    actions = initialActions
                    confirm = null
                    message = ""
                    show(baseline)
                })
                EditorButton("保存", "save", card, filled = true, modifier = Modifier.weight(1f), onClick = { save() })
            }
            Text("长按「默认」恢复所有键；长按「同步」把所有键同步过去",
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
