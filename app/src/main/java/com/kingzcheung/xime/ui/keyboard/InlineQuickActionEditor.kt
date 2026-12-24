package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kingzcheung.xime.keyboard.QuickActionLayout
import com.kingzcheung.xime.keyboard.ToolbarAction
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal val LocalInlineQuickActionEditor = staticCompositionLocalOf<InlineQuickActionEditor?> { null }

internal class InlineQuickActionEditor(private val motionScope: CoroutineScope? = null) {
    var active by mutableStateOf(false)
        private set
    var toolbar by mutableStateOf<List<String>>(emptyList())
        private set
    var menu by mutableStateOf<List<String>>(emptyList())
        private set
    var unused by mutableStateOf<List<String>>(emptyList())
        private set
    var dragging by mutableStateOf<String?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var dragBounds by mutableStateOf(Rect.Zero)
        private set
    var saveBounds by mutableStateOf(Rect.Zero)
    var editBounds by mutableStateOf(Rect.Zero)
    var dragFromToolbar by mutableStateOf(false)
        private set
    private var grabOffset = Offset.Zero
    private var original = QuickActionLayout(emptyList(), emptyList())
    private var hidden = emptySet<String>()
    private var dragStartToolbar = emptyList<String>()
    private var dragStartMenu = emptyList<String>()
    private var lastHover: String? = null
    private var toolbarSize = androidx.compose.ui.geometry.Size.Zero
    private var menuSize = androidx.compose.ui.geometry.Size.Zero
    private val bounds = mutableMapOf<String, Rect>()
    private val coordinates = mutableMapOf<String, LayoutCoordinates>()
    private val owners = mutableMapOf<String, Any>()
    private val motions = mutableMapOf<String, QuickActionMotion>()
    private var orderRevision = 0
    var rootCoordinates: LayoutCoordinates? = null
    var toolbarArea = Rect.Zero
    var menuArea = Rect.Zero
    /** 长按成功抓起按钮时的振动（菜单里直接编辑，长按档；宿主没接长按档时绑为轻击档）。 */
    var onDragStartHaptic: (() -> Unit)? = null
    /** 拖动中在工具栏图标形态与菜单卡片形态之间切换时回调（经滞回防抖后仅真实切换触发一次）。 */
    var onMorphHaptic: (() -> Unit)? = null

    fun start(saved: QuickActionLayout, visibleToolbar: List<String>, visibleMenu: List<String>,
        available: List<String> = emptyList()) {
        original = saved
        toolbar = visibleToolbar
        menu = visibleMenu
        unused = available.distinct().filter { it !in saved.toolbar && it !in saved.menu }
        hidden = (saved.toolbar + saved.menu).toSet() - (toolbar + menu).toSet()
        bounds.clear()
        coordinates.clear()
        owners.clear()
        saveBounds = Rect.Zero
        motions.values.forEach { it.job?.cancel() }
        motions.clear()
        orderRevision = 0
        toolbarSize = androidx.compose.ui.geometry.Size.Zero
        menuSize = androidx.compose.ui.geometry.Size.Zero
        active = true
    }

    /** Hidden entries remain in the editor and rejoin the end of the visible menu. */
    fun toggleVisibility(id: String) {
        if (!active || dragging != null) return
        // 「设置」不能撤掉，否则进不了设置页（他 11-14 定的，和「排列」面板一致）。
        if (id == QuickActionLayout.PINNED && id !in unused) return
        when (id) {
            in menu -> { menu = menu - id; unused = unused + id }
            in unused -> { unused = unused - id; menu = menu + id }
        }
    }

    fun finish(): QuickActionLayout {
        val result = QuickActionLayout.restoreHidden(QuickActionLayout(toolbar, menu), original, hidden)
        cancel()
        return result
    }

    fun cancel() {
        active = false; dragging = null; bounds.clear(); coordinates.clear(); owners.clear()
        motions.values.forEach { it.job?.cancel() }; motions.clear()
    }
    fun register(id: String, rect: Rect) {
        bounds[id] = rect
        if (rect.width > 0f && rect.height > 0f) {
            if (id in toolbar) {
                val minValid = if (toolbarArea.height > 0f) toolbarArea.height * 0.4f else 0f
                if (rect.width >= minValid && rect.height >= minValid) toolbarSize = rect.size
            } else if (id in menu) {
                menuSize = rect.size
            }
        }
    }
    fun registerMenuSize(rect: Rect) { if (rect.width > 0 && rect.height > 0) menuSize = rect.size }
    fun register(id: String, layout: LayoutCoordinates, owner: Any) {
        val rect = layout.boundsInRoot()
        bounds[id] = rect
        // 使用未裁剪的 layout.size 记录槽位尺寸，防止横滑/重排边缘的 0 宽或极窄裁剪矩形污染 toolbarSize 导致悬浮图标消失。
        val measuredW = layout.size.width.toFloat()
        val measuredH = layout.size.height.toFloat()
        if (measuredW > 0f && measuredH > 0f) {
            val measured = androidx.compose.ui.geometry.Size(measuredW, measuredH)
            if (id in toolbar) {
                val minValid = if (toolbarArea.height > 0f) toolbarArea.height * 0.4f else 0f
                if (measuredW >= minValid && measuredH >= minValid) toolbarSize = measured
            } else if (id in menu) {
                menuSize = measured
            }
        }
        coordinates[id] = layout; owners[id] = owner
        val root = rootCoordinates?.takeIf { it.isAttached } ?: return
        val target = root.localPositionOf(layout, Offset.Zero)
        val motion = motionFor(id)
        val previous = motion.position
        if (previous != null && previous != target && motion.revision != orderRevision &&
            dragging != null && id != dragging && motionScope != null) {
            val from = previous + motion.offset - target
            // 同步写入起始偏移，避免 Animatable.snapTo 等待 MutatorMutex 在快速来回拖动时闪出一帧原位残影。
            motion.job?.cancel()
            motion.offset = from
            motion.job = motionScope.launch {
                val startNanos = withFrameNanos { it }
                val durationNanos = 180_000_000L
                while (true) {
                    val now = withFrameNanos { it }
                    val t = ((now - startNanos).toFloat() / durationNanos).coerceIn(0f, 1f)
                    val eased = FastOutSlowInEasing.transform(t)
                    motion.offset = from * (1f - eased)
                    if (t >= 1f) break
                }
            }
        } else if (previous == target && motion.job?.isActive == true) {
            motion.job?.cancel()
            motion.offset = Offset.Zero
        }
        motion.position = target
        motion.revision = orderRevision
    }
    fun unregister(id: String, owner: Any) {
        if (owners[id] === owner) { bounds.remove(id); coordinates.remove(id); owners.remove(id) }
    }
    fun begin(point: Offset) {
        pointer = point
        val entry = bounds.entries.firstOrNull { it.value.contains(point) }
        dragging = entry?.key
        if (entry != null) {
            dragFromToolbar = entry.key in toolbar
            dragStartToolbar = toolbar
            dragStartMenu = menu
            lastHover = null
            val root = rootCoordinates?.takeIf { it.isAttached }
            val item = coordinates[entry.key]?.takeIf { it.isAttached }
            dragBounds = if (root != null && item != null) root.localBoundingBoxOf(item, clipBounds = false) else entry.value
            grabOffset = toLocal(point) - dragBounds.topLeft
            if (dragFromToolbar) {
                val fallbackSide = toolbarArea.height.takeIf { it > 0f } ?: 36f
                val side = minOf(dragBounds.width, dragBounds.height).takeIf { it > 0f } ?: fallbackSide
                val safeW = dragBounds.width.coerceAtLeast(1f)
                val safeH = dragBounds.height.coerceAtLeast(1f)
                grabOffset = Offset(
                    (grabOffset.x * side / safeW).coerceIn(0f, side),
                    (grabOffset.y * side / safeH).coerceIn(0f, side),
                )
                dragBounds = Rect(Offset.Zero, androidx.compose.ui.geometry.Size(side, side))
            }
            onDragStartHaptic?.invoke()
        }
    }
    fun move(point: Offset) { pointer = point; reorderAt(point) }
    fun refreshHover() { reorderAt(pointer) }
    fun toRoot(point: Offset): Offset = rootCoordinates?.takeIf { it.isAttached }?.localToRoot(point) ?: point
    fun toLocal(point: Offset): Offset = rootCoordinates?.takeIf { it.isAttached }?.let {
        it.localPositionOf(it.findRootCoordinates(), point)
    } ?: point
    fun dragTopLeft(): Offset = toLocal(pointer) - grabOffset
    fun motionFor(id: String): QuickActionMotion = motions.getOrPut(id) { QuickActionMotion() }
    fun cancelDrag() {
        if (dragging != null) { toolbar = dragStartToolbar; menu = dragStartMenu }
        dragging = null
        lastHover = null
    }
    fun drop(point: Offset) {
        if (point != pointer) move(point)
        val onItem = bounds.values.any { it.inflate(minOf(it.width, it.height) * .3f).contains(point) }
        if (!onItem && !toolbarArea.contains(point) && !menuArea.contains(point)) { cancelDrag(); return }
        dragging = null
        lastHover = null
    }
    private fun reorderAt(point: Offset) {
        val source = dragging ?: return
        val hasToolbarArea = toolbarArea.width > 0f && toolbarArea.height > 0f
        val hasMenuArea = menuArea.width > 0f && menuArea.height > 0f
        val insideAnyArea = (hasToolbarArea && toolbarArea.contains(point)) || (hasMenuArea && menuArea.contains(point))

        // 先按工具栏与卡片区的垂直分界线 + 滞回死区决定当前应属形态，避免边界处膨胀盒重叠与布局重排造成连续快速形态震荡。
        val inToolbar = if (hasToolbarArea && hasMenuArea) {
            val seamY = (toolbarArea.bottom + menuArea.top) / 2f
            val hysteresis = (toolbarArea.height * 0.25f).coerceIn(12f, 36f)
            when {
                dragFromToolbar -> point.y <= seamY + hysteresis
                else -> point.y < seamY - hysteresis
            }
        } else if (hasToolbarArea) {
            toolbarArea.contains(point)
        } else if (hasMenuArea) {
            menuArea.contains(point)
        } else {
            val anyTarget = bounds.entries.firstOrNull { it.value.contains(point) }?.key
            if (anyTarget != null) anyTarget in toolbar else dragFromToolbar
        }

        // 只在当前所属分区内匹配目标槽位，防止跨区膨胀盒在接缝处互抢命中。
        val sectionIds = if (inToolbar) toolbar else menu
        val sectionEntries = bounds.entries.filter { (id, rect) ->
            id in sectionIds && rect.width > 0f && rect.height > 0f
        }
        val target = sectionEntries.firstOrNull { it.value.contains(point) }?.key
            ?: sectionEntries.filter { (_, rect) -> rect.inflate(minOf(rect.width, rect.height) * .3f).contains(point) }
                .minByOrNull { (_, rect) -> (rect.center - point).getDistanceSquared() }?.key

        if (target != null || insideAnyArea) {
            if (dragFromToolbar != inToolbar) {
                val size = if (inToolbar) {
                    val fallbackSide = toolbarArea.height.takeIf { it > 0f } ?: 36f
                    val raw = toolbarSize.takeIf { it.width > 0f && it.height > 0f }
                        ?: androidx.compose.ui.geometry.Size(fallbackSide, fallbackSide)
                    val side = minOf(raw.width, raw.height).takeIf { it > 0f } ?: fallbackSide
                    androidx.compose.ui.geometry.Size(side, side)
                } else {
                    val fallbackW = (menuArea.width / 4f).takeIf { it > 0f } ?: 64f
                    val fallbackH = (menuArea.height / 2f).takeIf { it > 0f } ?: 44f
                    menuSize.takeIf { it.width > 0f && it.height > 0f }
                        ?: androidx.compose.ui.geometry.Size(fallbackW, fallbackH)
                }
                if (size.width > 0f && size.height > 0f) {
                    dragBounds = Rect(Offset.Zero, size)
                    grabOffset = Offset(size.width / 2f, size.height / 2f)
                }
                dragFromToolbar = inToolbar
                onMorphHaptic?.invoke()
            }
            if (target == source && (source in toolbar) == inToolbar) { lastHover = null; return }
            // 工具栏内横向换序：按排序后的槽位中心 X 直接算目标下标，避免快速来回拖动命中尚未重排的旧 bounds[id] 造成原位残影闪动。
            if (inToolbar && source in toolbar) {
                val centers = toolbar.mapNotNull { bounds[it]?.takeIf { r -> r.width > 0f }?.center?.x }.sorted()
                if (centers.size == toolbar.size) {
                    val from = toolbar.indexOf(source)
                    val to = centers.indices.minByOrNull { kotlin.math.abs(centers[it] - point.x) } ?: from
                    if (from >= 0 && to >= 0 && from != to) {
                        val bar = toolbar.toMutableList().apply { add(to, removeAt(from)) }
                        if (toolbar != bar) {
                            orderRevision++
                            toolbar = bar
                        }
                    }
                    lastHover = null
                    return
                }
            }
            // A blank area can accept an item from the other section, but hovering over
            // whitespace in its current section must not repeatedly jump it to the end.
            if (target == null && (source in toolbar) == inToolbar) { lastHover = null; return }
            val hover = target ?: if (inToolbar) "#toolbar" else "#menu"
            if (hover == lastHover) return
            lastHover = hover
            val oldDestination = if (inToolbar) toolbar else menu
            val targetIndex = target?.let { oldDestination.indexOf(it) }?.takeIf { it >= 0 }
            val bar = toolbar.toMutableList().apply { remove(source) }
            val cards = menu.toMutableList().apply { remove(source) }
            val destination = if (inToolbar) bar else cards
            destination.add((targetIndex ?: destination.size).coerceAtMost(destination.size), source)
            if (toolbar != bar || menu != cards) {
                orderRevision++
                toolbar = bar
                menu = cards
            }
        } else lastHover = null
    }
}

internal class QuickActionMotion {
    var offset by mutableStateOf(Offset.Zero)
    var position: Offset? = null
    var revision = 0
    var job: Job? = null
}

@Composable
internal fun Modifier.inlineQuickActionTarget(id: String): Modifier {
    val editor = LocalInlineQuickActionEditor.current ?: return this
    if (!editor.active) return this
    val owner = remember(editor, id) { Any() }
    DisposableEffect(editor, id, owner) { onDispose { editor.unregister(id, owner) } }
    return onGloballyPositioned { editor.register(id, it, owner) }
}

/** Animate the visible content only; the measured slot remains the drag target. */
@Composable
internal fun Modifier.inlineQuickActionMotion(id: String): Modifier {
    val editor = LocalInlineQuickActionEditor.current ?: return this
    if (!editor.active) return this
    val motion = remember(editor, id) { editor.motionFor(id) }
    return graphicsLayer {
        translationX = motion.offset.x
        translationY = motion.offset.y
    }
}

@Composable
internal fun Modifier.inlineQuickActionGestures(
    editor: InlineQuickActionEditor,
    onHapticFeedback: (() -> Unit)?,
    onLongPressHaptic: (() -> Unit)? = null,
): Modifier {
    SideEffect {
        // 抓起走长按档（与 CJ 的 LONG_PRESS 对齐）、形态翻转走轻击档，都经过键盘统一的触觉入口（KeyboardView 的触觉回调 → 服务层 FeedbackManager）：
        // 它按用户的「声音振动」/触觉反馈模式决定振不振，各厂商机型也走同一套通道。
        // 宿主没接长按档（预览、旧调用点）时抓起退回轻击档。
        editor.onDragStartHaptic = { (onLongPressHaptic ?: onHapticFeedback)?.invoke() }
        editor.onMorphHaptic = { onHapticFeedback?.invoke() }
    }
    return onGloballyPositioned { editor.rootCoordinates = it }
        .pointerInput(editor.active) {
            if (editor.active) {
                var point = Offset.Zero
                detectDragGesturesAfterLongPress(
                    onDragStart = { point = editor.toRoot(it); editor.begin(point) },
                    onDrag = { change, _ -> point = editor.toRoot(change.position); editor.move(point); change.consume() },
                    onDragEnd = { editor.drop(point) },
                    onDragCancel = { editor.cancelDrag() },
                )
            }
        }
}

@Composable
private fun BoxScope.QuickActionHintPill(
    text: String,
    anchorBounds: Rect,
    tag: String,
    editor: InlineQuickActionEditor,
    textColor: Color,
) {
    val density = LocalDensity.current
    val anchor = editor.toLocal(anchorBounds.bottomRight)
    val rootWidth = editor.rootCoordinates?.size?.width ?: 0
    Text(text, color = if (textColor.luminance() > .5f) Color.Black else Color.White,
        fontSize = 12.sp, modifier = Modifier
            .align(AbsoluteAlignment.TopRight)
            .absoluteOffset { IntOffset((anchor.x - rootWidth).roundToInt().coerceAtMost(-4),
                (anchor.y + with(density) { 4.dp.toPx() }).roundToInt()) }
            .zIndex(20f).shadow(4.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp)).background(textColor.copy(alpha = .95f))
            .padding(horizontal = 10.dp, vertical = 5.dp).testTag(tag))
}

/** A single overlay follows the pointer across the toolbar, pager and their clipping boundaries. */
@Composable
internal fun BoxScope.InlineQuickActionOverlay(
    editor: InlineQuickActionEditor,
    actions: List<ToolbarAction>,
    showSaveHint: Boolean,
    keyColor: Color,
    textColor: Color,
    accentColor: Color,
    showEditHint: Boolean = false,
) {
    val density = LocalDensity.current
    val hint = when {
        editor.active && showSaveHint && editor.dragging == null -> {
            val anchor = editor.saveBounds.takeUnless { it == Rect.Zero } ?: editor.editBounds
            if (anchor != Rect.Zero) Triple("点此保存", anchor, "quick-actions-save-hint") else null
        }
        !editor.active && showEditHint && editor.editBounds != Rect.Zero ->
            Triple("点此编辑", editor.editBounds, "quick-actions-edit-hint")
        else -> null
    }
    if (hint != null) {
        QuickActionHintPill(hint.first, hint.second, hint.third, editor, textColor)
    }
    val id = editor.dragging ?: return
    val action = actions.firstOrNull { it.item.id == id } ?: return
    val bounds = editor.dragBounds
    if (bounds.width <= 0f || bounds.height <= 0f) return
    val width = with(density) { bounds.width.toDp() }
    val height = with(density) { bounds.height.toDp() }
    Box(Modifier.offset {
        val position = editor.dragTopLeft()
        IntOffset(position.x.roundToInt(), position.y.roundToInt())
    }.size(width, height).zIndex(21f)
        .shadow(6.dp, RoundedCornerShape(12.dp))
        .clearAndSetSemantics { testTag = "quick-action-drag-preview" }, contentAlignment = Alignment.Center) {
        // 空位在菜单里平时是空格子（MenuItemButton 不画），拿起来时照工具栏那样画虚线框。
        if (editor.dragFromToolbar || action.item is ToolbarButtonItem.Blank) {
            // 和「排列」面板一样：拿起来的是按钮本身，圆角卡片加阴影，不画椭圆、圆圈描边（他 11-14 要求）。
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(keyColor),
                contentAlignment = Alignment.Center) {
                ToolbarButtonIcon(action.item, tint = if (action.active) accentColor else textColor,
                    modifier = Modifier.size(22.dp), active = action.active)
            }
        } else {
            val toggle = (action.item as? ToolbarButtonItem.Builtin)?.button in ToolbarButton.TOGGLES
            CompositionLocalProvider(LocalInlineQuickActionEditor provides null) {
                MenuItemButton(MenuItem(label = if (action.enabled) action.item.stateLabel(action.active) else action.item.label,
                    action = {}, toolbarItem = action.item, selected = if (toggle) action.enabled && action.active else null,
                    enabled = action.enabled),
                    keyColor, textColor, Modifier.fillMaxSize())
            }
        }
    }
}
