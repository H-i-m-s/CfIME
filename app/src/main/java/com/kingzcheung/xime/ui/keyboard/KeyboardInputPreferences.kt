package com.kingzcheung.xime.ui.keyboard

import kotlin.math.roundToInt
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.kingzcheung.xime.handwriting.StrokeStyle
import com.kingzcheung.xime.settings.DeviceRecommendations
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.FrostedGlassPreferences
import com.kingzcheung.xime.settings.SchemaInfo
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.KeyEffectPreferences

private const val DEFAULT_KEY_TEXT_SCALE = 1.2f

internal fun normalizeHandwritingPause(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 0.5f).coerceIn(0.1f, 2.5f) * 10).roundToInt() / 10f

/** 手写笔迹的粗细倍率：0.6–2.0，每档 0.1，读不到或读坏了按 1（原来的粗细）。 */
internal fun normalizeHandwritingInkWidth(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 1f).coerceIn(0.6f, 2.0f) * 10).roundToInt() / 10f

internal fun normalizeCursorHoldSeconds(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 0.2f).coerceIn(0.1f, 1f) * 10).roundToInt() / 10f

/** 移光标时从中间滑到边缘走几行：0.5–3 行，每档 0.25 行，默认 1 行。 */
internal fun normalizeCursorSwipeLines(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 1f).coerceIn(0.5f, 3f) * 4).roundToInt() / 4f

/** 长按语言键打开语言列表的等待时间：0.05–1 秒，每档 0.05 秒，默认 0.15 秒。 */
internal fun normalizeLanguageMenuHoldSeconds(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 0.15f).coerceIn(0.05f, 1f) * 20).roundToInt() / 20f

/**
 * 26 键符号键点按的时限：0.1–2 秒，每档 0.1 秒，默认 1 秒；不拖动且在时限内松手才打开符号。
 * 最短原来 0.3 秒，#362 要两手同时按 !@# 和字母当 Ctrl 组合键，放到 0.1 秒；默认不变。
 */
internal fun normalizeSymbolKeyHoldSeconds(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 1f).coerceIn(0.1f, 2f) * 10).roundToInt() / 10f

/**
 * 「长按输入」角标时按住多久输入：0.1–1 秒，每档 0.05 秒，默认 0.5 秒（用户 11-15 定；原来 0.3 秒，11-08 起可调）。
 * 26/14/17/18 键、九键（含拂动时的数字）、笔画和自定义布局共用这一个时长。
 */
internal fun normalizeSymbolLongPressSeconds(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 0.5f).coerceIn(0.1f, 1f) * 20).roundToInt() / 20f

/** 字母键（26/14/17/18 键、自定义）按住弹出长按列表（大小写、声调、邻键字母）的时长，原来定死在手势里。 */
internal const val LETTER_BUBBLE_LONG_PRESS_MS = 400L

/** 九键（含拂动时）长按出数字的时长，原来定死在键上。 */
internal const val T9_DIGIT_LONG_PRESS_MS = 300L

/** 「长按时长」滑条换算后最短多少（滑条最短 0.1 秒时字母列表算出来 80 毫秒，太快容易误弹）。 */
internal const val MIN_SCALED_LONG_PRESS_MS = 150L

/** 九键「下一项」拖到候选算拖动选词的距离：键盘区宽或高的 20%–80%，每档 10%，默认 50%（用户 10-25 定的一半）。 */
/** 角标不透明度：10%~100%，按 5% 一档；读坏了当 100%（原样）。 */
internal fun normalizeCornerHintOpacity(value: Float): Float =
    if (!value.isFinite()) 1f else (kotlin.math.round(value.coerceIn(0.1f, 1f) * 20f) / 20f)

/** 删除键上下滑清空、撤回的距离：原来 80dp 的 70%–120%，每档 10%，默认 100%（11-05 别人提的需求，范围只够微调）。 */
internal fun normalizeClearSwipePercent(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 100f).coerceIn(70f, 120f) / 10f).roundToInt() * 10f

/** 删除键上下滑要滑过的距离（dp）；100% 就是原来所有按键共用的 80dp。 */
internal const val CLEAR_SWIPE_BASE_DP = 80f

/**
 * 删除键上滑、下滑各上屏什么：主键盘删除键写死上滑清空、下滑撤回，再按 [deleteSwipeReversed]
 * 决定要不要对调；[deleteSwipeReversed] 的真义就是「上滑清空」，所以它为真时上滑一定清空。
 * 表情面板那个删除键也走这里，两处只有一个真相，不会再写反。
 */
internal fun deleteSwipeKey(deleteSwipeReversed: Boolean, up: Boolean): String =
    if (up == deleteSwipeReversed) "clear_all" else "undo_clear"

/** 删除键上的角标文字：主键盘和表情面板写同一个，不随上下对调换字（角标不动）。 */
internal const val DELETE_CLEAR_HINT = "清空"

internal fun normalizeCandidateDragPercent(value: Float): Float =
    ((value.takeIf { it.isFinite() } ?: 50f).coerceIn(20f, 80f) / 10f).roundToInt() * 10f

/** 手写公式上屏时两边加的 LaTeX 标记。 */
enum class FormulaDelimiter(val label: String, val open: String, val close: String) {
    NONE("不加", "", ""), DOLLAR("\$…\$", "\$", "\$"), DISPLAY("\\[ … \\]", "\\[", "\\]");
    fun wrap(latex: String): String = open + latex + close
}

enum class SpaceHoldAction(val label: String) {
    /** VOICE_TOGGLE 行为是按住说话、松手结束（10-30 起）；名字「语音开关」不改。 */
    CURSOR("移动光标"), REPEAT("连续空格"), VOICE_TOGGLE("语音开关")
}

enum class CursorGestureMode(val label: String) {
    SPACE("长按空格"), KEYBOARD("键盘滑动"), NONE("关闭")
}

/** 底部留白两侧按钮边距的取值范围与默认值（dp）：4–96 逐 1dp 可调，默认就是原来写死的 15。 */
internal const val BOTTOM_LIFT_SIDE_PADDING_MIN = 4
internal const val BOTTOM_LIFT_SIDE_PADDING_MAX = 96
internal const val DEFAULT_BOTTOM_LIFT_SIDE_PADDING = 15

/** 读出来的两侧边距：在 4–96 之内照用，越界（手改、旧版本写坏）按默认 15。 */
internal fun normalizeBottomLiftSidePadding(value: Int): Int =
    if (value in BOTTOM_LIFT_SIDE_PADDING_MIN..BOTTOM_LIFT_SIDE_PADDING_MAX) value else DEFAULT_BOTTOM_LIFT_SIDE_PADDING

/**
 * 固定键盘底部留白左右两个快捷按钮各自能做的事。id 存进偏好，改名不影响已选的项。
 * 顺序只决定设置页气泡里怎么排：存的是 id，调换顺序不会让老用户的选择变成另一项。
 */
enum class BottomLiftAction(val id: String, val label: String) {
    LANGUAGE("language", "语言切换"),
    IME_SWITCH("ime_switch", "切换输入法"),
    CLIPBOARD("clipboard", "剪贴板"),
    FAVORITES("favorites", "常用语"),
    VOICE("voice", "语音"),
    EMOJI("emoji", "表情"),
    HIDE_KEYBOARD("hide_keyboard", "收起键盘");

    companion object {
        /** 认不出（旧版本写的名字、手改的偏好）就回到调用方给的默认项。 */
        fun fromId(id: String?, default: BottomLiftAction): BottomLiftAction =
            entries.firstOrNull { it.id == id || it.name == id } ?: default
    }
}


/** 输入手势：空格与光标的移动、角标符号与长按的触发方式与时序、各键的滑动距离。 */
data class InputGesturePrefs(
    val spaceHold: SpaceHoldAction = SpaceHoldAction.CURSOR,
    val cursorGesture: CursorGestureMode = if (spaceHold == SpaceHoldAction.CURSOR) CursorGestureMode.SPACE else CursorGestureMode.NONE,
    val cursorStepDp: Float = 10f,
    /** 移光标时从中间滑到屏幕边缘走几行，按输入框一行能放几个字换算每字距离。 */
    val cursorSwipeLines: Float = 1f,
    val cursorHoldSeconds: Float = 0.2f,
    /** 移动光标时每走一字轻震一下；原来一直有，默认开保持手感（2026-10-22 起可关）。 */
    val cursorStepHaptic: Boolean = KeyboardInputPreferences.DEFAULT_CURSOR_STEP_HAPTIC,
    /** 移动光标时每走一字播放按键音；新加，默认关。 */
    val cursorStepSound: Boolean = KeyboardInputPreferences.DEFAULT_CURSOR_STEP_SOUND,
    /**
     * 存着的那份里只用来换算旧版本（[migrateCornerModes]）；键盘上用的那份由 [forSlideKeyboard] 按这个键盘的 [CornerMode] 写好
     * （「滑动＋长按」= LONG_PRESS）。要改角标方式走 [withCornerMode]，不要直接 copy 这一项。
     */
    val symbolInputMode: SymbolInputMode = SymbolInputMode.SWIPE_UP,
    /** 「长按输入」角标的触发时长，见 [normalizeSymbolLongPressSeconds]；只在角标为长按输入（含被 26 键滑行锁成长按）时起作用。 */
    val symbolLongPressSeconds: Float = 0.5f,
    /**
     * 「长按时长」滑条拖过以后（12-07，他的目的：长按快慢一处调好）：字母键长按列表、九键数字也跟着这根滑条按比例变，
     * 见 [scaledLongPressMs]。没拖过时它们照旧 0.4 / 0.3 秒，升级不改手感。
     */
    val longPressScalesAll: Boolean = KeyboardInputPreferences.DEFAULT_LONG_PRESS_SCALES_ALL,
    /** 按住符号键当 Ctrl；不拖动且在这个时限内松手才打开符号面板，超过时限松手什么都不做；默认 1 秒（2026-10-24 用户要求）。 */
    val symbolKeyHoldSeconds: Float = 1f,
    /** 长按语言键弹出列表，与空格长按分开设置；默认 0.15 秒（2026-10-13 用户要求）。 */
    val languageMenuHoldSeconds: Float = 0.15f,
    /** 长按语言键弹出系统的输入法选择框，不弹语言列表（GitHub #60 #68，别人的需求，默认关）。 */
    val languageKeyImePicker: Boolean = KeyboardInputPreferences.DEFAULT_LANGUAGE_KEY_IME_PICKER,
    /** 九键从「下一项」拖出超过键盘区宽或高的这个百分比才算拖动选词，没拖这么远仍是键自己的左右滑；默认 50（用户 10-31 要求可调）。 */
    val candidateDragPercent: Float = 50f,
    val fourteenLetterSwipe: Boolean = KeyboardInputPreferences.DEFAULT_FOURTEEN_LETTER_SWIPE,
    val fourteenLetterSwipeDp: Float = 24f,
    /** 上下滑输入符号要滑多远（#426，dp）；新加，默认 50 和原来写死的一样。 */
    val symbolSwipeDp: Float = DEFAULT_SYMBOL_SWIPE_DP,
    val reverseSymbolSwipe: Boolean = KeyboardInputPreferences.DEFAULT_REVERSE_SYMBOL_SWIPE,
    /**
     * 选完符号自动返回（默认关）：在符号页点一个符号就回打字键盘；关着留在符号页接着点。
     * 只读：由 [SettingsPreferences] 保存（设置页和符号页的锁定键写它），[save] 不写；放在这里是为了
     * 正在显示的符号页从键盘偏好这份快照读它，设置页或锁定键改了立即跟上。
     */
    val symbolReturnAfterPick: Boolean = SettingsPreferences.DEFAULT_SYMBOL_RETURN_AFTER_PICK,
    /** 按住空格说话时上滑取消：手指往上滑出空格约一个键高再松手，这次说的话不上屏（默认关，别人提的需求，11-02）。 */
    val voiceSwipeCancel: Boolean = KeyboardInputPreferences.DEFAULT_VOICE_SWIPE_CANCEL,
    /**
     * 九键空格上滑输入 0（11-22 别人提、他要进 1.15.105，默认关）。开了以后九键右边那个键一直是「→ 下一项」，
     * 没有候选时点它光标右移、左滑左移；和「上滑取消」互锁，见 [InputGestureLocks]。见 [T9_SPACE_UP_ZERO_KEY]。
     */
    val t9SpaceSwipeUpZero: Boolean = KeyboardInputPreferences.DEFAULT_T9_SPACE_UP_ZERO,
    /**
     * 空格键起笔笔画筛选：打完拼音出着候选时，在空格键上滑一下画一笔，把重码字筛掉。默认关，因为它把
     * 「按住空格就拖」变成了「先按住到长按触发才拖得动」，会改掉现有手感，让用户自己选。这一项只管开关，
     * 键盘上的手势另行接入。见 [SPACE_STROKE_FILTER_KEY]。
     */
    val spaceStrokeFilter: Boolean = KeyboardInputPreferences.DEFAULT_SPACE_STROKE_FILTER,
    /**
     * 点一下 Shift 就锁定大写（默认关，用户 11-23 转群友要的）：开着时点一下一直大写，再点一下回小写。
     * 关着照旧：点一下只大写下一个字母，连点两下才锁定。按住、拖到字母上、打拼音时的分词都不变。
     */
    val shiftTapLocks: Boolean = KeyboardInputPreferences.DEFAULT_SHIFT_TAP_LOCKS,
    /** 逗号键分词（默认关）：空格旁的标点键左下角放 '，打拼音时它和字母键角标里的 ' 都是分词，见 [syllableSplitActive]。 */
    val syllableSplitKey: Boolean = KeyboardInputPreferences.DEFAULT_SYLLABLE_SPLIT_KEY,
    /** Shift 键分词（默认关）：打拼音时点 Shift 插入 '，键面写「分词」；没在打拼音时照旧大小写。 */
    val shiftSyllableSplit: Boolean = KeyboardInputPreferences.DEFAULT_SHIFT_SYLLABLE_SPLIT,
    /** 日语 26 键长音 ー 放在哪：默认 L 键就是长音；可改成 L 右侧单独键或代替 Shift，见 [JapaneseLongVowelKey]。 */
    val japaneseLongVowelKey: JapaneseLongVowelKey = JapaneseLongVowelKey.L_KEY,
    val kanaDirectionHints: Boolean = KeyboardInputPreferences.DEFAULT_KANA_DIRECTION_HINTS,
    /**
     * 拂动时在按键上方显示四向圆盘并在键上显示方向箭头（日语假名、九键拂动、14 键字母对）；关闭时与 26 键一样在键内渐变提示。
     * 默认开（2026-10-16 用户要求恢复日语拂动浮窗；10.11 曾改为默认关）。
     */
    val flickDirectionDisc: Boolean = KeyboardInputPreferences.DEFAULT_FLICK_DIRECTION_DISC,
    /** 九键拂动选字母（左上右下），数字改为长按。 */
    val t9FlickLetters: Boolean = KeyboardInputPreferences.DEFAULT_T9_FLICK_LETTERS,
    /** 键盘滑动五选一（12-08）：只留着读旧备份；12-13 起键上滑动按键盘选，见 [keySlides]。 */
    val keySlideMode: KeySlideMode? = null,
    /**
     * 键上滑动每类键盘各选一种（12-13，见 [KeySlides]）。滑行、拂动、左右选字母、笔画辅助、键盘手写、
     * 键盘滑动光标这几个旧开关是它的「任一键盘开着」的写出形式；键盘上用的是 [forSlideKeyboard] 换算出的那一份。
     */
    val keySlides: KeySlides = KeySlides(),
    /** 只在键盘上用的换算结果里为真（[forSlideKeyboard]）：存盘时不拿它的滑动开关，免得把别的键盘的选择改掉。 */
    val slideView: Boolean = false,
    /** 键盘滑动 › 笔画辅助（12-08，默认关）：打拼音时在键盘上划横竖撇点折实时筛候选字（和角标一起开时长按另给上下两格）。 */
    val strokeAssistSlide: Boolean = KeyboardInputPreferences.DEFAULT_STROKE_ASSIST_SLIDE,
    /**
     * 角标方式和键盘上换算出的几项收成一个参数（[CornerSettings]，12-18）：每个键盘的角标方式（[CornerModes]）
     * 和只在键盘上用的换算结果都在这里，不另占分组字段。
     */
    val cornerSettings: CornerSettings = CornerSettings(),
    /** 固定键盘底部留白（调节键盘里往上拖出的那一条）上左右滑动移动光标；默认关（用户 10-31 要求新增）。 */
    val bottomLiftCursor: Boolean = KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_CURSOR,
    /** 底部留白上按住 1 秒进入选字；关掉只留横滑移光标。默认开。 */
    val bottomLiftCursorLongPressSelect: Boolean = KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT,
    /** 固定键盘按键区左右两边不触发系统边缘手势（返回、侧边栏），默认关（11-20 荣耀用户：边缘手势吞掉贴边按键）。 */
    val edgeGestureExclusion: Boolean = KeyboardInputPreferences.DEFAULT_EDGE_GESTURE_EXCLUSION,
)

/** 删除键：清空范围、连删快慢、上下滑清空撤回与左右滑删字。 */
data class DeleteKeyPrefs(
    /** 删除键左右滑动删字：左滑删光标前、右滑删光标后，滑得越远删得越多，默认开（11-01 用户要求可关）。 */
    val swipeDistanceDelete: Boolean = KeyboardInputPreferences.DEFAULT_SWIPE_DISTANCE_DELETE,
    /** 按住删除键连删的快慢，振动间隔跟着换档；默认「标准」即原来的手感（11-03 别人提的需求）。 */
    val deleteRepeatSpeed: com.kingzcheung.xime.keyboard.DeleteRepeatSpeed = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.DEFAULT,
    /** 删除键反向：上滑清空、下滑撤回，默认关（下滑清空、上滑撤回）。12-18 起只看它，不再跟角标方向合起来算（旧值换算见 migrateCornerModes）。 */
    val reverseDeleteSwipe: Boolean = KeyboardInputPreferences.DEFAULT_REVERSE_DELETE_SWIPE,
    /** 删除键上下滑清空、撤回要滑多远，按原来距离的百分比，见 [normalizeClearSwipePercent]；默认 100% 不变（11-05 别人提的需求）。 */
    val clearSwipePercent: Float = 100f,
    /** 打字中（有拼音、候选或联想）清空时连同整个输入框一起清，默认关只清拼音（10-31 别人提的需求）。 */
    val clearAllWhileComposing: Boolean = KeyboardInputPreferences.DEFAULT_CLEAR_ALL_WHILE_COMPOSING,
    /** 删除键清空只清光标前（和选中）的字，光标后的留着，默认关（10-31 用户要求）。 */
    val clearBeforeCursorOnly: Boolean = KeyboardInputPreferences.DEFAULT_CLEAR_BEFORE_CURSOR_ONLY,
)

/** 外观与角标：键面字号、角标不透明度、按键特效、玻璃背景、候选栏与拼音的显示样式。 */
data class AppearancePrefs(
    val keyTextScale: Float = DEFAULT_KEY_TEXT_SCALE,
    /** Emoji 面板、插件表情和表情搜索结果的缩放倍率（0.75–2.2，默认 1 原样）；只改字号，网格行列与行高不变。 */
    val emojiSizeScale: Float = KeyboardInputPreferences.DEFAULT_EMOJI_SIZE_SCALE,
    /**
     * 角标不透明度（主题与外观 › 角标与气泡），乘在角标原来的淡化上：1 = 原样（不开玻璃时按主字的 50%~70%，开玻璃时不淡化），
     * 调低更淡。开不开玻璃都起作用（GitHub #7 #60）。
     */
    val cornerHintOpacity: Float = 1f,
    /**
     * 功能键不显示提示字：删除键不写上滑的「清空」，重输键不写「重输」，按住空格移光标时不写「移动光标」；只改显示，滑动照旧（GitHub #11 #60，默认关）。
     * 空格上的布局名不归它管，归 [spaceNameFade]（12-17：两个开关同管一处时，这个开着那个就怎么拨都没反应）。
     */
    val hideFunctionKeyHints: Boolean = KeyboardInputPreferences.DEFAULT_HIDE_FUNCTION_KEY_HINTS,
    /**
     * 空格上的布局名（「中文26键」等）换布局后淡出（他 12-13，群友嫌这几个字多余）：换布局时写 1 秒多再淡成空格图标，
     * 平时空格只留图标。所有布局都走同一个空格键（SpaceKeyButton），功能登记在 LayoutFeature.SPACE_NAME_FADE。
     * 默认开；关掉就和以前一样一直写布局名，不管「功能键不显示提示字」开没开。
     */
    val spaceNameFade: Boolean = KeyboardInputPreferences.DEFAULT_SPACE_NAME_FADE,
    /** 字母键帽一律显示大写（只改显示，输入照旧跟 Shift）；默认关，保持小写。 */
    val uppercaseKeyLabels: Boolean = KeyboardInputPreferences.DEFAULT_UPPERCASE_KEY_LABELS,
    /** 像搜狗：中文时字母键显示大写，英文时照 Shift 显示（平时小写），只改显示（默认关）。 */
    val chineseUppercaseKeyLabels: Boolean = KeyboardInputPreferences.DEFAULT_CHINESE_UPPERCASE_KEY_LABELS,
    /** 候选出现动效（默认关），见 [KeyEffectPreferences.candidateMotionEnabled]。 */
    val candidateMotionEnabled: Boolean = KeyEffectPreferences.DEFAULT_CANDIDATE_MOTION,
    // 历史遗留：与 SettingsPreferences.DEFAULT_SHOW_PRESS_BUBBLE（true）不一致；按规格保持原值，不改线上行为。
    val showPressBubble: Boolean = false,
    val showPreeditPreview: Boolean = SettingsPreferences.DEFAULT_SHOW_PREEDIT_PREVIEW,
    /** 盲打：只隐藏打字键的键面，原有大小写、角标和手势设置仍保留。 */
    val blindTyping: Boolean = KeyboardInputPreferences.DEFAULT_BLIND_TYPING,
    val keyGlowEnabled: Boolean = KeyEffectPreferences.DEFAULT_GLOW,
    val keyAnimationEnabled: Boolean = KeyEffectPreferences.DEFAULT_ANIMATION,
    /** 按键按下高亮（灯效总开关）。 */
    val keyHighlightEnabled: Boolean = KeyEffectPreferences.DEFAULT_HIGHLIGHT,
    /** 键缝动效（默认关）；各项细调见 [com.kingzcheung.xime.settings.KeyGapLightConfig]。 */
    val gapLight: com.kingzcheung.xime.settings.KeyGapLightConfig = com.kingzcheung.xime.settings.KeyGapLightConfig(),
    val frostedGlass: FrostedGlassConfig = FrostedGlassConfig(),
    /**
     * 上下滑（和「长按输入」的长按）输入角标符号；默认开，和以前一样（用户 11-14：要能真的关掉）。
     * 和「上方/下方角标提示」各管各的：提示只管键上画不画。关掉时直接上屏的角标都不出，
     * 用户给字母设的上下滑动作（撤销、复制这类）不算角标，照旧。
     */
    val cornerSymbolInput: Boolean = KeyboardInputPreferences.DEFAULT_CORNER_SYMBOL_INPUT,
    /** 长按弹出字母气泡（26/14 键大小写和带音调字母、九键本键字母）；默认关，免得打断上下拖动输入角标。 */
    val letterLongPressMenu: Boolean = KeyboardInputPreferences.DEFAULT_LETTER_LONG_PRESS_MENU,
    /**
     * 上方、下方角标提示（主题与外观 › 角标与气泡）。只读：由 SettingsPreferences 自己保存，[save] 不写；
     * 放在这里是为了设置互锁（InputGestureLocks：和双拼键位提示占同一块键面）。
     */
    val swipeUpHints: Boolean = SettingsPreferences.DEFAULT_SWIPE_UP_HINTS_ENABLED,
    val swipeDownHints: Boolean = SettingsPreferences.DEFAULT_SWIPE_DOWN_HINTS_ENABLED,
    /** 隐藏角标时同步关闭对应方向的滑动触发（默认关）：关着时隐藏角标仍可盲滑或长按输入；开着时哪一侧角标不显示，该侧滑动就停用。 */
    val hideCornerDisablesSwipe: Boolean = KeyboardInputPreferences.DEFAULT_HIDE_CORNER_DISABLES_SWIPE,
    /** 全局开关：开启后按键角标与数字行绑定的快捷功能以图标显示，关闭则显示文字（启动应用始终显示应用图标）。 */
    val shortcutActionShowIcons: Boolean = KeyboardInputPreferences.DEFAULT_SHORTCUT_ACTION_SHOW_ICONS,
    val inputTextLocation: String = SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
    /** 「显示在候选栏」时拼音的位置，见 [SettingsPreferences.preeditStyle]。 */
    val preeditStyle: String = SettingsPreferences.PREEDIT_STYLE_BUBBLE,
    /** 拼音靠左、居中还是靠右，四种样式都用，见 [SettingsPreferences.preeditAlign]。 */
    val preeditAlign: String = SettingsPreferences.PREEDIT_ALIGN_LEFT,
    /** 拼音气泡和拼音编辑条底色的不透明度，见 [SettingsPreferences.preeditBubbleOpacity]。 */
    val preeditBubbleOpacity: Float = SettingsPreferences.DEFAULT_PREEDIT_BUBBLE_OPACITY,
    /** 拼音按首选的读音标调，见 [SettingsPreferences.preeditTones]。 */
    val preeditTones: Boolean = SettingsPreferences.DEFAULT_PREEDIT_TONES,
    /** 候选滑到头回弹展开（默认关）：关着时展开页里左右划不收回，同 1.15.101，见 [SettingsPreferences.isCandidateSwipeExpand]。 */
    val candidateSwipeExpand: Boolean = SettingsPreferences.DEFAULT_CANDIDATE_SWIPE_EXPAND,
    /** 首选上拖选改局部（默认开，只对 5 个字以上的首选），见 [SettingsPreferences.isSentenceDragEdit]。 */
    val sentenceDragEdit: Boolean = SettingsPreferences.DEFAULT_SENTENCE_DRAG_EDIT,
)

/** 布局与键位：分体、宽键、数字行、错位、标点与左右滑绑定、底部留白快捷按钮。 */
data class LayoutPrefs(
    val fixedSymbols: String = "",
    /** 各固定栏按位置保存的符号（每行一个位置）；未设置的沿用旧的共用列表。 */
    val sideSymbols: Map<String, String> = emptyMap(),
    val chineseLetterSwipes: Map<String, String> = emptyMap(),
    /** 非 26 键布局（14 键、自定义布局、导入/方案自带 section 如乱序17键）各自独立的字母上下滑快捷动作。 */
    val scopedChineseLetterSwipes: Map<String, Map<String, String>> = emptyMap(),
    val englishLetterSwipes: Map<String, String> = emptyMap(),
    /** 九键数字键下方角标那一滑的动作（#297），见 [com.kingzcheung.xime.settings.LetterSwipeBindings.T9]。默认空。 */
    val t9Swipes: Map<String, String> = emptyMap(),
    val splitKeyboardEnabled: Boolean = SettingsPreferences.DEFAULT_SPLIT_KEYBOARD_ENABLED,
    /** 分体 26 键右半中排再放一个 G（默认关）。 */
    val splitRightG: Boolean = SettingsPreferences.DEFAULT_SPLIT_RIGHT_G_ENABLED,
    /** 中缝和两侧留空用键盘底色填满（默认镂空）。 */
    val fillBlankAreas: Boolean = SettingsPreferences.DEFAULT_KEYBOARD_BLANK_FILLED,
    /** 加宽按键：两侧留白和横向键缝变小，键帽更宽（默认关，见 [KeyVisualPolicy.widened]）。 */
    val wideKeys: Boolean = SettingsPreferences.DEFAULT_WIDE_KEYS_ENABLED,
    /** 合并键均匀排布：14 键和自建合并键布局里合并键只比单字母键宽三分之一（默认关，见 [letterKeySpan]）。 */
    val evenMergedKeys: Boolean = SettingsPreferences.DEFAULT_EVEN_MERGED_KEYS_ENABLED,
    /** 注音键盘对齐排列（默认关 = 大千交错排法，见 [com.kingzcheung.xime.service.ZhuyinKeys.ALIGNED_LAYOUT_KEY]）。 */
    val zhuyinAligned: Boolean = KeyboardInputPreferences.DEFAULT_ZHUYIN_ALIGNED,
    /** 数字行：26 键、14 键字母上方加一排数字（默认关，键和顺序见 [numberRowKeys]）。 */
    val numberRow: Boolean = SettingsPreferences.DEFAULT_NUMBER_ROW_ENABLED,
    /** 数字行和字母一样高（#444，默认关，见 [numberRowHeightWeight]）。 */
    val numberRowFullHeight: Boolean = SettingsPreferences.DEFAULT_NUMBER_ROW_FULL_HEIGHT,
    /** 数字行每个槽位的绑定：点按/长按动作、角标、显示开关；由 [com.kingzcheung.xime.settings.NumberRowBindings] 维护。 */
    val numberRowSlotConfigs: List<com.kingzcheung.xime.settings.NumberRowSlotConfig> = emptyList(),
    /** 数字键盘 7 8 9 在上（默认 1 2 3 在上），见 [numberPadRows]、[SettingsPreferences.isNumberPadTop789]。 */
    val numberPadTop789: Boolean = SettingsPreferences.DEFAULT_NUMBER_PAD_TOP_789,
    /** 分体中缝比例（竖屏/横屏），null 为自动。 */
    val splitGapPortrait: Float? = null,
    val splitGapLandscape: Float? = null,
    /** 分体外侧边离键盘边多远（dp，竖屏/横屏），null 为自动（平常贴边，折叠屏居中在折痕两边），见 [SplitPlacement]。 */
    val splitOuterPortrait: Float? = null,
    val splitOuterLandscape: Float? = null,
    /** 26 键三行错位；自定义时取 [qwertyStaggerCustom]（0 手机常见，负数向右更多，1 实体键盘）。 */
    val qwertyStagger: QwertyStaggerMode = QwertyStaggerMode.AUTO,
    val qwertyStaggerCustom: Float = 0.5f,
    /** 26 键中排 L 右侧显示独立分号键（第一排与第二排均为 10 键，自动锁定对齐排列）。 */
    val qwertySemicolonKey: Boolean = KeyboardInputPreferences.DEFAULT_QWERTY_SEMICOLON_KEY,
    /**
     * 英文键盘长按字母弹出哪些分类（他 12-14，[com.kingzcheung.xime.settings.EnglishLongPress]）。
     * 默认只有西欧字母，和原来的表一样；设置在「按键与手势 › 英文长按弹出」。
     */
    val englishLongPress: Set<com.kingzcheung.xime.settings.EnglishLongPressGroup> = com.kingzcheung.xime.settings.EnglishLongPress.DEFAULT,
    /** 空格左侧逗号键、右侧句号键。 */
    val qwertyCommaKey: Boolean = KeyboardInputPreferences.DEFAULT_QWERTY_COMMA_KEY,
    val qwertyPeriodKey: Boolean = KeyboardInputPreferences.DEFAULT_QWERTY_PERIOD_KEY,
    /** 空格两侧标点键、数字键盘点键的角标固定上滑/长按（11-09 起默认开：键在屏幕底边，往下滑不出去）。 */
    val bottomPunctuationSwipeUp: Boolean = KeyboardInputPreferences.DEFAULT_BOTTOM_PUNCTUATION_SWIPE_UP,
    /** 底排 123 在左、!@# 在右（#499，默认关），见 [com.kingzcheung.xime.keyboard.modeSlotOrder]。 */
    val swapModeKeys: Boolean = KeyboardInputPreferences.DEFAULT_SWAP_MODE_KEYS,
    /**
     * 九键去掉 0 键、回车加高占两格（11-15 很多人要，默认关，原来的排法不变）。开了以后「下一项」键没了：
     * 下一项/上一项、长按换中英、拖到候选上屏英文都不能用；数字 0 改成在回车上滑（数字键盘照旧有 0）。见 [T9_MERGE_ZERO_ENTER_KEY]。
     */
    val t9MergeZeroIntoEnter: Boolean = KeyboardInputPreferences.DEFAULT_T9_MERGE_ZERO_INTO_ENTER,
    /** 笔画键盘同款：去掉 0 键、回车加高占两格，0 改成在回车上滑（用户 11-17 转来，默认关）。见 [STROKE_MERGE_ZERO_ENTER_KEY]。 */
    val strokeMergeZeroIntoEnter: Boolean = KeyboardInputPreferences.DEFAULT_STROKE_MERGE_ZERO_INTO_ENTER,
    /** 底部留白够高时在左右两侧显示快捷按钮；默认开。 */
    val bottomLiftActions: Boolean = KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_ACTIONS,
    /** 左侧按钮做什么，默认语言切换。 */
    val bottomLiftLeftAction: BottomLiftAction = BottomLiftAction.LANGUAGE,
    /** 右侧按钮做什么，默认剪贴板。 */
    val bottomLiftRightAction: BottomLiftAction = BottomLiftAction.CLIPBOARD,
    /** 底部留白按钮离键盘两侧的边距（dp），4–96，默认 15；见 [normalizeBottomLiftSidePadding]。 */
    val bottomLiftSidePadding: Int = DEFAULT_BOTTOM_LIFT_SIDE_PADDING,
    /**
     * 底部留白快捷按钮的子开关：底排放成紧凑一行（!@# 并入 123 并保留拖动当 Ctrl、
     * 不画键盘的语言切换键、空格居中加长）；默认关。快捷按钮关着时不起作用，见 [compactBottomRow]。
     */
    val bottomLiftCompactBottomRow: Boolean = KeyboardInputPreferences.DEFAULT_BOTTOM_LIFT_COMPACT_BOTTOM_ROW,
) {
    /** 读取指定布局作用域的中文字母上下滑快捷动作：26 键（scope=null）读全局表，其他布局读各自作用域，互不串键。 */
    fun chineseSwipesFor(scope: String?): Map<String, String> {
        val clean = scope?.trim()?.takeIf { it.isNotEmpty() } ?: return chineseLetterSwipes
        return scopedChineseLetterSwipes[clean].orEmpty()
    }
}

/** 手写：笔迹样式、粗细、颜色、边写边认、五笔提示与公式上屏标记。 */
data class HandwritingPrefs(
    val handwritingPauseSeconds: Float = 0.5f,
    /** 手写边写边识别：每写完一笔就在后台先认，停顿一到直接出候选（默认关，见 HandwritingInputSession）。 */
    val handwritingRecognizeWhileWriting: Boolean = KeyboardInputPreferences.DEFAULT_HANDWRITING_RECOGNIZE_WHILE_WRITING,
    /** 拔出 S Pen、用笔点输入框自动进手写板，插回笔、用手指点输入框回到原来的键盘（12-13，默认开），见 service/StylusInput。 */
    val penAutoHandwriting: Boolean = KeyboardInputPreferences.DEFAULT_PEN_AUTO_HANDWRITING,
    /** 输入框上直接用笔写（系统手写接口，Android 14 起；12-13，默认开），见 service/StylusInput。 */
    val stylusFieldHandwriting: Boolean = KeyboardInputPreferences.DEFAULT_STYLUS_FIELD_HANDWRITING,
    /** 键盘上用笔写字 + 键盘防手掌误触（12-13，默认开），见 [penKeyboardInk]。 */
    val penKeyboardInk: Boolean = KeyboardInputPreferences.DEFAULT_PEN_KEYBOARD_INK,
    /** 手写笔迹随时间变淡（默认关）：停笔后所有笔迹一起变淡，落笔时冻结，见 HandwritingKeyboardLayout。 */
    val handwritingInkFade: Boolean = KeyboardInputPreferences.DEFAULT_HANDWRITING_INK_FADE,
    /** 手写笔迹的样式：钢笔（默认，与原来一致）或毛笔，见 [com.kingzcheung.xime.handwriting.StrokeStyle]。 */
    val handwritingInkStyle: StrokeStyle = StrokeStyle.PEN,
    /** 手写笔迹的颜色（ARGB，存成 Long）；null 表示跟随键盘主题的墨色。 */
    val handwritingInkColor: Long? = null,
    /** 手写笔迹的粗细倍率 0.6–2.0，1 就是原来的粗细。 */
    val handwritingInkWidth: Float = 1f,
    val handwritingWubiHints: Boolean = SettingsPreferences.DEFAULT_HANDWRITING_WUBI_HINTS,
    /** 手写公式上屏时两边的标记，默认 $…$。 */
    val formulaDelimiter: FormulaDelimiter = FormulaDelimiter.DOLLAR,
    /**
     * 键盘手写（默认关）：整个字母键盘都能写字，字母键照旧点按。
     * 只在 26 键及其变体且语言是中文、英文时启用，
     * 14 键、九键、注音、日语假名不出；和滑行输入互斥（见 KeyboardLayout）。
     */
    val keyboardHandwriting: Boolean = KeyboardInputPreferences.DEFAULT_KEYBOARD_HANDWRITING,
    /**
     * 快速上下滑动出角标（默认开）：开着 = 键盘手写不占字母键上下滑、快速上下滑照出角标（本地原有手感）；
     * 关掉 = 上游规则，手写占用上下滑、角标临时仅长按。
     */
    val keyboardHandwritingQuickCorner: Boolean = KeyboardInputPreferences.DEFAULT_KEYBOARD_HANDWRITING_QUICK_CORNER,
    /**
     * 笔画输入（默认关）：有候选时在按键区的字母键上画一笔，按这一笔的起笔笔形（横竖撇点折）把重码筛掉，
     * 画几笔筛几笔。它和键盘手写抢同一片按键区，偏好层互斥；和滑行不互斥（见 [withStrokeInput]）。
     */
    val strokeInput: Boolean = KeyboardInputPreferences.DEFAULT_STROKE_INPUT,
)

/** 滑行：英文、中文、九键滑行与实时预览、本地自学习、整句重排。 */
data class GlidePrefs(
    /** 英文 26 键滑行输入；整键盘滑动移动光标时让位。 */
    val glideTyping: Boolean = KeyboardInputPreferences.DEFAULT_GLIDE_TYPING,
    /** 中文全拼、双拼 26 键滑行输入，与英文分开、默认关（用户 10-31：开着英文滑行的老用户不能被带着开）。 */
    val chineseGlideTyping: Boolean = KeyboardInputPreferences.DEFAULT_CHINESE_GLIDE_TYPING,
    val t9GlideTyping: Boolean = KeyboardInputPreferences.DEFAULT_T9_GLIDE_TYPING,
    /** 滑行时在输入框实时显示识别结果；滑动中反复识别，多占 CPU，默认关。 */
    val glidePreview: Boolean = KeyboardInputPreferences.DEFAULT_GLIDE_PREVIEW,
    /**
     * 中文滑行的本地自学习（指腹偏移、个人热词、改选备选的误认纠正、轨迹样本调参）。
     * 只写本机文件，不上传；隐私模式与密码框里由服务层另行停学。默认开。
     */
    val personalChineseGlideLearning: Boolean = KeyboardInputPreferences.DEFAULT_PERSONAL_CHINESE_GLIDE_LEARNING,
    /**
     * 中文 26 键全拼、双拼滑行的整句重排：抬手后把前几名几何候选各送进隔离预演引擎换成真实汉字句子，
     * 用词模型和词组凝聚度合成分，选语义最通顺的那条编码当首选。默认开；关掉完全回到只按几何排序，
     * 一次预览都不多跑。见 [com.kingzcheung.xime.glide.ChineseSentenceGlideScorer]。
     */
    val chineseGlideSentenceRerank: Boolean = KeyboardInputPreferences.DEFAULT_CHINESE_GLIDE_SENTENCE_RERANK,
    /** Delete the last syllable of an uncommitted Chinese glide as one unit. */
    val deleteChineseGlideCharacter: Boolean = KeyboardInputPreferences.DEFAULT_DELETE_CHINESE_GLIDE_CHARACTER,
    /** 导入的自定义编码方案滑行用的编码（方案编号 → 全拼或双拼方案编号，#303），没选的不滑行。 */
    val externalGlideEncodings: Map<String, String> = emptyMap(),
)

/** 语言输出与纠错：繁简与生僻字、表情和符号候选、英文自动空格与拼写纠错、双拼键位提示与辅助码。 */
data class LanguageOutputPrefs(
    /** 中文全拼 26 键中英混输（nihaohello → 你好hello），默认关；见 app/data/cyime_mixed_input.lua。 */
    val mixedInput: Boolean = KeyboardInputPreferences.DEFAULT_MIXED_INPUT,
    /** 中文全拼 26 键、双拼和九键补出中文生僻字（瀺 chan），默认关；见 app/data/cyime_rare_chars.lua。 */
    val rareCharacters: Boolean = KeyboardInputPreferences.DEFAULT_RARE_CHARACTERS,
    /**
     * 日文汉字（沢 ze、榎本武扬）、韩文汉字（乫 jia）、粤语字（佢 qu），11-20 从生僻字里分出来，各自默认关；同一个 lua。
     * 没存过时跟「生僻字」原来的值（[splitFromRare]），开过生僻字的人更新后照样打得出。
     */
    val japaneseKanji: Boolean = KeyboardInputPreferences.DEFAULT_JAPANESE_KANJI,
    val koreanHanja: Boolean = KeyboardInputPreferences.DEFAULT_KOREAN_HANJA,
    val cantoneseCharacters: Boolean = KeyboardInputPreferences.DEFAULT_CANTONESE_CHARACTERS,
    /**
     * 中文候选和上屏用台湾正体（台灣、計畫），默认关；Rime 选项 traditionalization，转换表见 assets/rime_chinese/opencc。
     * 注音也跟这一个开关（11-09 合并了原来单独的「注音输出简体」）：关时注音方案开 zhuyin_simplified 转简体。
     */
    val traditionalOutput: Boolean = KeyboardInputPreferences.DEFAULT_TRADITIONAL_OUTPUT,
    /** 打出“时间、日期、星期”时紧跟着给当前时间和日期（15:35、2026-10-31），默认关（更新不改原有习惯，要用在 语言与方案 › 中文输出 打开）；Rime 滤镜 cyime_datetime（librime-t9 datetime_filter.h）。 */
    val datetimeCandidates: Boolean = KeyboardInputPreferences.DEFAULT_DATETIME_CANDIDATES,
    /** 英文选词后自动加空格（别人请求，默认关）；见 service/EnglishAutoSpace.kt。 */
    val englishAutoSpace: Boolean = KeyboardInputPreferences.DEFAULT_ENGLISH_AUTO_SPACE,
    /** 英文键盘打 , . ? ! : ; 后自动补一个空格（别人请求，默认关）；见 service/EnglishAutoSpace.kt。 */
    val englishPunctuationSpace: Boolean = KeyboardInputPreferences.DEFAULT_ENGLISH_PUNCTUATION_SPACE,
    /** 打 @ 时候选栏给常用邮箱后缀（qq.com、gmail.com），默认开（用户 11-03 要求）：@ 前不用先打邮箱名，
     * 后缀只能点选，接着打的字母照常进拼音和英文（用户 11-28）；见 service/EmailSuffixes.kt。 */
    val emailSuffixes: Boolean = KeyboardInputPreferences.DEFAULT_EMAIL_SUFFIXES,
    /** 网址、邮箱框一进去就是英文（默认开，原有行为）；关掉后沿用当前语言，密码框照旧锁英文。见 service/EditorSessionInputPolicy.kt。 */
    val addressFieldsEnglish: Boolean = KeyboardInputPreferences.DEFAULT_ADDRESS_FIELDS_ENGLISH,
    /** 中文候选里给对应表情（开心 😄），默认开（用户 12-04「表情联想问的人太多了」）；
     *  Rime 选项 emoji，表情表 opencc/emoji.json（雾凇）。整个候选最多一个表情、最早排第三，肤色长按选（用户 12-07，
     *  引擎 librime_jni/emoji_limit.h，长按卡片 KeyboardView emojiTones）。 */
    val candidateEmoji: Boolean = KeyboardInputPreferences.DEFAULT_CANDIDATE_EMOJI,
    /** 打符号名出符号（加号 +、摄氏度 ℃、度 °、平方 ²、西塔 θ），默认开（B 站 11-18：用户以为这些打不出来）；
     *  Rime 选项 cyime_symbol_names，符号表 assets/rime_chinese/opencc/cyime_symbols.txt。只在候选整词等于符号名时追加，不挪原词。 */
    val symbolNames: Boolean = KeyboardInputPreferences.DEFAULT_SYMBOL_NAMES,
    /** 化学式（硫酸亚铁 FeSO₄、高锰酸钾 KMnO₄、氢氧化钙 Ca(OH)₂），默认关；
     *  Rime 选项 cyime_chemical_formulas，映射表 assets/rime_chinese/opencc/cyime_chemistry.txt。只在候选整词等于物质名时追加，不挪原词。 */
    val chemicalFormulas: Boolean = KeyboardInputPreferences.DEFAULT_CHEMICAL_FORMULAS,
    /** 打希腊字母名出希腊字母（xita θ、pi π、alpha α），别人请求，默认关；Rime 选项 cyime_greek_letters，见 app/data/cyime_greek_letters.lua。 */
    val greekLetters: Boolean = KeyboardInputPreferences.DEFAULT_GREEK_LETTERS,
    val cylmLongAlternative: Boolean = KeyboardInputPreferences.DEFAULT_CYLM_LONG_ALTERNATIVE,
    val englishSentenceCaps: Boolean = KeyboardInputPreferences.DEFAULT_ENGLISH_SENTENCE_CAPS,
    /** 英文直接输入打的不是词时给只差一处的常用词（teh → the、fime → fine）和拆开的连写词（thankyou → thank you），默认开；见 association/TypoCorrection.kt。 */
    val englishTypoCorrection: Boolean = KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_DEFAULT,
    /** 英文直接输入单独打的 i 给 I：候选第一个是 I，按空格时改成 I，默认关。 */
    val englishCapitalI: Boolean = KeyboardInputPreferences.DEFAULT_ENGLISH_CAPITAL_I,
    /**
     * 九键打字时纠错（11-30 他要做成开关、标出慢多少，默认关）：不等停顿，打字途中就查按到上下左右的键、多按一下，
     * 每个词最多纠一处、纠出的词至少两个字，见 [T9_TYPING_CORRECTION_KEY]。
     */
    val t9TypingCorrection: Boolean = KeyboardInputPreferences.DEFAULT_T9_TYPING_CORRECTION,
    val neighborCorrection: Boolean = KeyboardInputPreferences.DEFAULT_NEIGHBOR_CORRECTION,
    /** 双拼 26 键邻键纠错，默认关；方案补丁见 SpellingPatches。 */
    val doublePinyinCorrection: Boolean = KeyboardInputPreferences.DEFAULT_DOUBLE_PINYIN_CORRECTION,
    /** 双拼 26 键每个键上写出翘舌声母和韵母（双拼键位提示），默认关；见 DoublePinyinKeyHints。 */
    val doublePinyinKeyHints: Boolean = KeyboardInputPreferences.DEFAULT_DOUBLE_PINYIN_KEY_HINTS,
    /** 双拼键位提示和上下角标一起显示（声母、上角标在上，韵母、下角标在下），默认关；开着时两者不再互锁。 */
    val doublePinyinKeyHintsWithCorners: Boolean = KeyboardInputPreferences.DEFAULT_DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS,
    /**
     * 微软双拼的 ing 放在 Shift 键上（和多数手机输入法一样），默认关：第二排不补分号键、L 在最右边，
     * 打了声母等韵母时左下角的 Shift 键变成 ing；见 KeysConfigHelper.setSemicolonOnShift、[SemicolonShiftKey]。
     */
    val doublePinyinSemicolonOnShift: Boolean = KeyboardInputPreferences.DEFAULT_DOUBLE_PINYIN_SEMICOLON_ON_SHIFT,
    /**
     * 双拼辅助码开着（双拼方案 › 辅助码，默认关）。只读：由 SpellingPatches 自己保存（选的是哪张码表），[save] 不写；
     * 放在这里是为了设置互锁（InputGestureLocks：打字时和「Shift 键分词」都要占 Shift 键）。
     */
    val doublePinyinAuxCode: Boolean = KeyboardInputPreferences.DEFAULT_DOUBLE_PINYIN_AUX_CODE,
    /** 统一辅助码总开关（语言与方案 › 辅助码，默认关）：打拼音时补声调、笔画或选了形码表时为真。 */
    val auxCodeEnabled: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_ENABLED,
    /** 笔画筛选开关（语言与方案 › 辅助码 › 笔画辅助，默认关）：只读。 */
    val auxCodeStroke: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_STROKE,
    /** 声调筛选开关（语言与方案 › 辅助码 › 声调辅助，默认关）：只读。 */
    val auxCodeTone: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_TONE,
    /** 数字键直接打声调开关（语言与方案 › 辅助码 › 声调辅助，默认关）：只读。 */
    val auxCodeToneDigits: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_TONE_DIGITS,
    /** 双拼直接辅助开关（语言与方案 › 辅助码 › 字形辅助，默认关）：只读。 */
    val auxCodeDirect: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_DIRECT,
    /** 全拼直接辅助开关（语言与方案 › 辅助码 › 字形辅助，默认关，12-13）：只读。 */
    val auxCodeFullPinyinDirect: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_FULL_PINYIN_DIRECT,
    /** 分号键引导辅助码开关（语言与方案 › 辅助码 › 引导入口，默认关）：只读。 */
    val auxCodeSemicolon: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_SEMICOLON,
    /** 大写字母输入形码开关（语言与方案 › 辅助码 › 字形辅助，默认关）：只读。 */
    val auxCodeUppercase: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_UPPERCASE,
    /** 候选栏显式显示「辅」键开关（语言与方案 › 辅助码 › 引导入口，默认关）：只读。 */
    val auxCodeShowChip: Boolean = KeyboardInputPreferences.DEFAULT_AUX_CODE_SHOW_CHIP,
    /** 日语假名输入直出（默认关）：只读，由 [SettingsPreferences] 保存；假名键盘和手写五十音面板读这份快照，设置页改了立即跟上。 */
    val japaneseDirectKana: Boolean = SettingsPreferences.DEFAULT_JAPANESE_DIRECT_KANA,
    /** 假名输入直出时默认输出片假名（默认关）：只读，同上。 */
    val japaneseDirectKanaKatakana: Boolean = SettingsPreferences.DEFAULT_JAPANESE_DIRECT_KANA_KATAKANA,
    /** 扩充候选表情（默认开）：收录新表情、国旗和更多口语叫法，本地记住常用表情，见 librime_jni/emoji_limit.h、emoji_pref.h；
     *  关闭时走 Rime 运行时选项 `_cyime_emoji_expanded_off`，simplifier 回到上游 cyime_emoji.txt 与旧位置规则。 */
    val candidateEmojiExpanded: Boolean = KeyboardInputPreferences.DEFAULT_CANDIDATE_EMOJI_EXPANDED,
)

/**
 * 键盘偏好的一份快照。设置项按用途收进七个分组对象，这里只持有这七个组；
 * 每个分组字段在下面都有一个同名只读属性转发过去，读的地方与拆分前完全一样。
 *
 * 分组是为了把编译器为这个类生成的「带默认值复制」方法拆小：字段每多一个，那个方法的寄存器就多一个，
 * 到 245 个就编不过（dex 的寄存器号只有八位）。分组之后主类的复制方法只有七个参数，各组的复制方法在
 * 十个到三十个参数之间。
 */
data class KeyboardInputPreferences(
    val gesture: InputGesturePrefs = InputGesturePrefs(),
    val deleteKey: DeleteKeyPrefs = DeleteKeyPrefs(),
    val appearance: AppearancePrefs = AppearancePrefs(),
    val layout: LayoutPrefs = LayoutPrefs(),
    val handwriting: HandwritingPrefs = HandwritingPrefs(),
    val glide: GlidePrefs = GlidePrefs(),
    val language: LanguageOutputPrefs = LanguageOutputPrefs(),
    /** 各键按住 Ctrl 时触发的快捷动作显式绑定（键名见 [com.kingzcheung.xime.keyboard.CtrlShortcuts]）。 */
    val ctrlBindings: Map<String, String> = emptyMap(),
    /** 旧版九键数字键 1-9 的自定义 Ctrl 映射覆盖（兼容读取，显式 [ctrlBindings] 优先）。 */
    val t9CtrlShortcuts: Map<Char, Char> = emptyMap(),
) {
    val spaceHold: SpaceHoldAction get() = gesture.spaceHold
    val cursorStepDp: Float get() = gesture.cursorStepDp
    val keyTextScale: Float get() = appearance.keyTextScale
    val emojiSizeScale: Float get() = appearance.emojiSizeScale
    val cornerHintOpacity: Float get() = appearance.cornerHintOpacity
    val hideFunctionKeyHints: Boolean get() = appearance.hideFunctionKeyHints
    val uppercaseKeyLabels: Boolean get() = appearance.uppercaseKeyLabels
    val chineseUppercaseKeyLabels: Boolean get() = appearance.chineseUppercaseKeyLabels
    val fixedSymbols: String get() = layout.fixedSymbols
    val keyGlowEnabled: Boolean get() = appearance.keyGlowEnabled
    val keyAnimationEnabled: Boolean get() = appearance.keyAnimationEnabled
    val gapLight: com.kingzcheung.xime.settings.KeyGapLightConfig get() = appearance.gapLight
    val handwritingPauseSeconds: Float get() = handwriting.handwritingPauseSeconds
    val handwritingRecognizeWhileWriting: Boolean get() = handwriting.handwritingRecognizeWhileWriting
    val handwritingInkFade: Boolean get() = handwriting.handwritingInkFade
    val handwritingInkStyle: StrokeStyle get() = handwriting.handwritingInkStyle
    val handwritingInkColor: Long? get() = handwriting.handwritingInkColor
    val handwritingInkWidth: Float get() = handwriting.handwritingInkWidth
    val showPressBubble: Boolean get() = appearance.showPressBubble
    val showPreeditPreview: Boolean get() = appearance.showPreeditPreview
    val candidateSwipeExpand: Boolean get() = appearance.candidateSwipeExpand
    val sentenceDragEdit: Boolean get() = appearance.sentenceDragEdit
    val inputTextLocation: String get() = appearance.inputTextLocation
    val preeditStyle: String get() = appearance.preeditStyle
    val preeditAlign: String get() = appearance.preeditAlign
    val preeditBubbleOpacity: Float get() = appearance.preeditBubbleOpacity
    val preeditTones: Boolean get() = appearance.preeditTones
    val chineseLetterSwipes: Map<String, String> get() = layout.chineseLetterSwipes
    val scopedChineseLetterSwipes: Map<String, Map<String, String>> get() = layout.scopedChineseLetterSwipes
    val englishLetterSwipes: Map<String, String> get() = layout.englishLetterSwipes
    val t9Swipes: Map<String, String> get() = layout.t9Swipes
    /** 读取指定布局作用域的中文字母上下滑快捷动作：26 键（scope=null）读全局表，其他布局读各自作用域，互不串键。 */
    fun chineseSwipesFor(scope: String?): Map<String, String> = layout.chineseSwipesFor(scope)
    val splitKeyboardEnabled: Boolean get() = layout.splitKeyboardEnabled
    val splitRightG: Boolean get() = layout.splitRightG
    val fillBlankAreas: Boolean get() = layout.fillBlankAreas
    val wideKeys: Boolean get() = layout.wideKeys
    val evenMergedKeys: Boolean get() = layout.evenMergedKeys
    val numberRow: Boolean get() = layout.numberRow
    val numberRowFullHeight: Boolean get() = layout.numberRowFullHeight
    val numberRowSlotConfigs: List<com.kingzcheung.xime.settings.NumberRowSlotConfig> get() = layout.numberRowSlotConfigs
    val numberPadTop789: Boolean get() = layout.numberPadTop789
    val splitGapPortrait: Float? get() = layout.splitGapPortrait
    val splitGapLandscape: Float? get() = layout.splitGapLandscape
    val qwertyStagger: QwertyStaggerMode get() = layout.qwertyStagger
    val qwertyStaggerCustom: Float get() = layout.qwertyStaggerCustom
    val qwertyCommaKey: Boolean get() = layout.qwertyCommaKey
    val qwertyPeriodKey: Boolean get() = layout.qwertyPeriodKey
    val bottomPunctuationSwipeUp: Boolean get() = layout.bottomPunctuationSwipeUp
    val swapModeKeys: Boolean get() = layout.swapModeKeys
    val handwritingWubiHints: Boolean get() = handwriting.handwritingWubiHints
    val englishSentenceCaps: Boolean get() = language.englishSentenceCaps
    val syllableSplitKey: Boolean get() = gesture.syllableSplitKey
    val shiftSyllableSplit: Boolean get() = gesture.shiftSyllableSplit
    val shiftTapLocks: Boolean get() = gesture.shiftTapLocks
    val japaneseLongVowelKey: JapaneseLongVowelKey get() = gesture.japaneseLongVowelKey
    val sideSymbols: Map<String, String> get() = layout.sideSymbols
    val cursorGesture: CursorGestureMode get() = gesture.cursorGesture
    val neighborCorrection: Boolean get() = language.neighborCorrection
    val doublePinyinCorrection: Boolean get() = language.doublePinyinCorrection
    val doublePinyinKeyHints: Boolean get() = language.doublePinyinKeyHints
    val doublePinyinKeyHintsWithCorners: Boolean get() = language.doublePinyinKeyHintsWithCorners
    val swipeUpHints: Boolean get() = appearance.swipeUpHints
    val swipeDownHints: Boolean get() = appearance.swipeDownHints
    val hideCornerDisablesSwipe: Boolean get() = appearance.hideCornerDisablesSwipe
    val shortcutActionShowIcons: Boolean get() = appearance.shortcutActionShowIcons
    val doublePinyinSemicolonOnShift: Boolean get() = language.doublePinyinSemicolonOnShift
    val doublePinyinAuxCode: Boolean get() = language.doublePinyinAuxCode
    val mixedInput: Boolean get() = language.mixedInput
    val rareCharacters: Boolean get() = language.rareCharacters
    val japaneseKanji: Boolean get() = language.japaneseKanji
    val koreanHanja: Boolean get() = language.koreanHanja
    val cantoneseCharacters: Boolean get() = language.cantoneseCharacters
    val traditionalOutput: Boolean get() = language.traditionalOutput
    val japaneseDirectKana: Boolean get() = language.japaneseDirectKana
    val japaneseDirectKanaKatakana: Boolean get() = language.japaneseDirectKanaKatakana
    val datetimeCandidates: Boolean get() = language.datetimeCandidates
    val englishAutoSpace: Boolean get() = language.englishAutoSpace
    val englishPunctuationSpace: Boolean get() = language.englishPunctuationSpace
    val emailSuffixes: Boolean get() = language.emailSuffixes
    val addressFieldsEnglish: Boolean get() = language.addressFieldsEnglish
    val candidateEmoji: Boolean get() = language.candidateEmoji
    val candidateEmojiExpanded: Boolean get() = language.candidateEmojiExpanded
    val symbolNames: Boolean get() = language.symbolNames
    val chemicalFormulas: Boolean get() = language.chemicalFormulas
    val greekLetters: Boolean get() = language.greekLetters
    val cylmLongAlternative: Boolean get() = language.cylmLongAlternative
    val frostedGlass: FrostedGlassConfig get() = appearance.frostedGlass
    val symbolInputMode: SymbolInputMode get() = gesture.symbolInputMode
    val symbolLongPressSeconds: Float get() = gesture.symbolLongPressSeconds
    val symbolReturnAfterPick: Boolean get() = gesture.symbolReturnAfterPick
    val reverseSymbolSwipe: Boolean get() = gesture.reverseSymbolSwipe
    val clearAllWhileComposing: Boolean get() = deleteKey.clearAllWhileComposing
    val clearBeforeCursorOnly: Boolean get() = deleteKey.clearBeforeCursorOnly
    val swipeDistanceDelete: Boolean get() = deleteKey.swipeDistanceDelete
    val deleteRepeatSpeed: com.kingzcheung.xime.keyboard.DeleteRepeatSpeed get() = deleteKey.deleteRepeatSpeed
    val reverseDeleteSwipe: Boolean get() = deleteKey.reverseDeleteSwipe
    val clearSwipePercent: Float get() = deleteKey.clearSwipePercent
    val cursorHoldSeconds: Float get() = gesture.cursorHoldSeconds
    val cursorStepHaptic: Boolean get() = gesture.cursorStepHaptic
    val cursorStepSound: Boolean get() = gesture.cursorStepSound
    val fourteenLetterSwipe: Boolean get() = gesture.fourteenLetterSwipe
    val fourteenLetterSwipeDp: Float get() = gesture.fourteenLetterSwipeDp
    val symbolSwipeDp: Float get() = gesture.symbolSwipeDp
    val kanaDirectionHints: Boolean get() = gesture.kanaDirectionHints
    val flickDirectionDisc: Boolean get() = gesture.flickDirectionDisc
    val glideTyping: Boolean get() = glide.glideTyping
    val keyboardHandwriting: Boolean get() = handwriting.keyboardHandwriting
    val keyboardHandwritingQuickCorner: Boolean get() = handwriting.keyboardHandwritingQuickCorner
    val strokeInput: Boolean get() = handwriting.strokeInput
    val chineseGlideTyping: Boolean get() = glide.chineseGlideTyping
    val personalChineseGlideLearning: Boolean get() = glide.personalChineseGlideLearning
    val chineseGlideSentenceRerank: Boolean get() = glide.chineseGlideSentenceRerank
    val deleteChineseGlideCharacter: Boolean get() = glide.deleteChineseGlideCharacter
    val externalGlideEncodings: Map<String, String> get() = glide.externalGlideEncodings
    val glidePreview: Boolean get() = glide.glidePreview
    val letterLongPressMenu: Boolean get() = appearance.letterLongPressMenu
    val cornerSymbolInput: Boolean get() = appearance.cornerSymbolInput
    val t9FlickLetters: Boolean get() = gesture.t9FlickLetters
    val t9GlideTyping: Boolean get() = glide.t9GlideTyping
    val t9MergeZeroIntoEnter: Boolean get() = layout.t9MergeZeroIntoEnter
    val strokeMergeZeroIntoEnter: Boolean get() = layout.strokeMergeZeroIntoEnter
    val t9SpaceSwipeUpZero: Boolean get() = gesture.t9SpaceSwipeUpZero
    val spaceStrokeFilter: Boolean get() = gesture.spaceStrokeFilter
    val languageMenuHoldSeconds: Float get() = gesture.languageMenuHoldSeconds
    val languageKeyImePicker: Boolean get() = gesture.languageKeyImePicker
    val symbolKeyHoldSeconds: Float get() = gesture.symbolKeyHoldSeconds
    val candidateDragPercent: Float get() = gesture.candidateDragPercent
    val formulaDelimiter: FormulaDelimiter get() = handwriting.formulaDelimiter
    val cursorSwipeLines: Float get() = gesture.cursorSwipeLines
    val bottomLiftCursor: Boolean get() = gesture.bottomLiftCursor
    val bottomLiftCursorLongPressSelect: Boolean get() = gesture.bottomLiftCursorLongPressSelect
    val bottomLiftActions: Boolean get() = layout.bottomLiftActions
    val bottomLiftLeftAction: BottomLiftAction get() = layout.bottomLiftLeftAction
    val bottomLiftRightAction: BottomLiftAction get() = layout.bottomLiftRightAction
    val bottomLiftSidePadding: Int get() = layout.bottomLiftSidePadding
    val bottomLiftCompactBottomRow: Boolean get() = layout.bottomLiftCompactBottomRow
    val voiceSwipeCancel: Boolean get() = gesture.voiceSwipeCancel
    val edgeGestureExclusion: Boolean get() = gesture.edgeGestureExclusion
    val blindTyping: Boolean get() = appearance.blindTyping
    val keyHighlightEnabled: Boolean get() = appearance.keyHighlightEnabled
    val t9TypingCorrection: Boolean get() = language.t9TypingCorrection
    val auxCodeEnabled: Boolean get() = language.auxCodeEnabled
    val englishTypoCorrection: Boolean get() = language.englishTypoCorrection
    val englishCapitalI: Boolean get() = language.englishCapitalI
    val spaceNameFade: Boolean get() = appearance.spaceNameFade
    val candidateMotionEnabled: Boolean get() = appearance.candidateMotionEnabled
    val penAutoHandwriting: Boolean get() = handwriting.penAutoHandwriting
    val stylusFieldHandwriting: Boolean get() = handwriting.stylusFieldHandwriting
    val penKeyboardInk: Boolean get() = handwriting.penKeyboardInk
    val zhuyinAligned: Boolean get() = layout.zhuyinAligned
    val splitOuterPortrait: Float? get() = layout.splitOuterPortrait
    val splitOuterLandscape: Float? get() = layout.splitOuterLandscape
    val qwertySemicolonKey: Boolean get() = layout.qwertySemicolonKey
    val englishLongPress: Set<com.kingzcheung.xime.settings.EnglishLongPressGroup> get() = layout.englishLongPress
    val keySlideMode: KeySlideMode? get() = gesture.keySlideMode
    val keySlides: KeySlides get() = gesture.keySlides
    val slideView: Boolean get() = gesture.slideView
    val strokeAssistSlide: Boolean get() = gesture.strokeAssistSlide
    val longPressScalesAll: Boolean get() = gesture.longPressScalesAll
    val cornerSettings: CornerSettings get() = gesture.cornerSettings
    val auxCodeStroke: Boolean get() = language.auxCodeStroke
    val auxCodeTone: Boolean get() = language.auxCodeTone
    val auxCodeToneDigits: Boolean get() = language.auxCodeToneDigits
    val auxCodeDirect: Boolean get() = language.auxCodeDirect
    val auxCodeFullPinyinDirect: Boolean get() = language.auxCodeFullPinyinDirect
    val auxCodeSemicolon: Boolean get() = language.auxCodeSemicolon
    val auxCodeUppercase: Boolean get() = language.auxCodeUppercase
    val auxCodeShowChip: Boolean get() = language.auxCodeShowChip

    internal val showCodeInCandidateBar: Boolean get() = showPreeditPreview &&
        com.kingzcheung.xime.service.TerminalEditor.inputTextLocation { inputTextLocation } == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR
    /** 拼音贴在键盘边框上（圆角小签、贴边方块、顶上一行三种），不是浮着的气泡。 */
    internal val preeditOnTopLine: Boolean get() = showCodeInCandidateBar && preeditStyle != SettingsPreferences.PREEDIT_STYLE_BUBBLE
    /** 删除键实际是否「上滑清空、下滑撤回」：12-18 起只看「删除键单独反向」，不再跟角标方向合起来算。 */
    val deleteSwipeReversed: Boolean get() = reverseDeleteSwipe
    /** 每个键盘的角标方式（[CornerSettings.modes]）。 */
    val cornerModes: CornerModes get() = cornerSettings.modes
    val longOnlyBubble: Boolean get() = cornerSettings.longOnlyBubble
    val otherPagesCorners: Boolean get() = cornerSettings.otherPagesCorners
    val cornersOnLongPress: Boolean get() = cornerSettings.cornersOnLongPress
    val vacantSlideTaps: Boolean get() = cornerSettings.vacantSlideTaps
    val slideStored: StoredCornerFields? get() = cornerSettings.slideStored
    /**
     * 底排是否真的排成紧凑一行：它是「底部留白快捷按钮」下的子开关，母开关关着时子开关存着也不生效
     * （与 [bottomLiftCompactBottomRow] 的关系同快捷按钮自己那几项）。
     */
    val compactBottomRow: Boolean get() = bottomLiftActions && bottomLiftCompactBottomRow
    /** 删除键上滑、下滑各自上屏什么（"clear_all" / "undo_clear"），见 [deleteSwipeKey]。 */
    val deleteSwipeUpKey: String get() = deleteSwipeKey(deleteSwipeReversed, up = true)
    val deleteSwipeDownKey: String get() = deleteSwipeKey(deleteSwipeReversed, up = false)
    /** 删除键上下滑清空、撤回的触发距离（dp）。 */
    val clearSwipeDistanceDp: Float get() = CLEAR_SWIPE_BASE_DP * normalizeClearSwipePercent(clearSwipePercent) / 100f
    val effectiveSpaceHold: SpaceHoldAction get() = when (cursorGesture) {
        CursorGestureMode.SPACE -> SpaceHoldAction.CURSOR
        // 各键盘「键上滑动」开「移动光标」（cursorGesture=KEYBOARD）与「长按空格」互不排斥，直接照 spaceHold 执行。
        CursorGestureMode.KEYBOARD -> spaceHold
        CursorGestureMode.NONE -> spaceHold.takeUnless { it == SpaceHoldAction.CURSOR } ?: SpaceHoldAction.REPEAT
    }
    /** 长按空格不再移动光标时，滑动移动光标改成哪种：键盘滑动；滑行输入锁着键盘滑动就关掉。 */
    val cursorGestureAfterLeavingSpace: CursorGestureMode get() =
        // 12-13 起「整个键盘滑动移光标」是各键盘「键上滑动」里的一项（[KeySlide.CURSOR]），不再跟着长按空格自动打开。
        if (cursorGesture == CursorGestureMode.KEYBOARD) CursorGestureMode.KEYBOARD else CursorGestureMode.NONE
    /** 设置页选长按空格连续空格/语音：长按空格正在移动光标时一并把移动光标改成 [cursorGestureAfterLeavingSpace]，选了立刻生效。 */
    fun withSpaceHold(action: SpaceHoldAction): KeyboardInputPreferences = copy(
        gesture = gesture.copy(spaceHold = action,
            cursorGesture = if (cursorGesture == CursorGestureMode.SPACE) cursorGestureAfterLeavingSpace else cursorGesture))

    /**
     * 键盘手写和滑行抢的是同一片字母区轨迹，同时开着实际只有一个能用（键盘上还留着最后一道 `!keyboardHandwritingOn`
     * 判据）；偏好层从而互斥（用户 11-28）：打开一个就关掉另一个，关掉哪个都不影响另一个。
     * 笔画输入和滑行**不**互斥（用户 12-22）：笔画输入只在有候选时接管那一笔，没候选时那一笔归滑行，
     * 两个一起开就是「无候选滑行出词、有候选画一笔筛重码字」，所以开任何一个都不动另一个。
     * 改这几个开关一律走下面五个函数：设置页（手写页、输入体验 › 笔画输入、键盘布局 › 滑行输入）、工具栏与菜单的开关、
     * 引导页、滑行练习页都是它们的调用方。这五个函数当场用 [KeySlides.reconcile] 把键上滑动集合 [keySlides] 改成同一结果，
     * 再用 [withLegacyFromSlides] 写齐旧开关（以集合的 [KeySlides.legacy] 为底，从键盘视图那份窄开关上改也对），
     * 不再靠 [save] 兜底；save 里那道 reconcile 仍留着，收旧版本、备份恢复写进来的旧开关。
     * 笔画辅助（键上滑动里的 [KeySlide.STROKE]，打开拼音时划横竖撇点折筛候选）是另一项，这五个函数不碰它。
     */
    fun withKeyboardHandwriting(on: Boolean): KeyboardInputPreferences {
        val before = keySlides.legacy()
        val after = if (on) before.copy(handwriting = true, chineseGlide = false, englishGlide = false)
            else before.copy(handwriting = false)
        return copy(
            gesture = gesture.copy(keySlides = KeySlides.reconcile(keySlides, after, true)),
            handwriting = if (on) handwriting.copy(strokeInput = false) else handwriting,
        ).withLegacyFromSlides()
    }

    /**
     * 笔画输入：打开时只关掉键盘手写（两者真抢同一片字母区），三个滑行照旧留着——笔画输入只在有候选时接管，
     * 没候选时那一笔归滑行（用户 12-22）。关掉时不动它们。
     */
    fun withStrokeInput(on: Boolean): KeyboardInputPreferences {
        val before = keySlides.legacy()
        val after = if (on) before.copy(handwriting = false) else before
        return copy(
            gesture = gesture.copy(keySlides = KeySlides.reconcile(keySlides, after, true)),
            handwriting = handwriting.copy(strokeInput = on),
        ).withLegacyFromSlides()
    }

    /** 英文 26 键滑行；打开时关掉键盘手写（真抢同一笔），笔画输入照旧留着（见 [withStrokeInput]），关掉时不动它们。 */
    fun withGlideTyping(on: Boolean): KeyboardInputPreferences {
        val before = keySlides.legacy()
        val after = if (on) before.copy(englishGlide = true, handwriting = false)
            else before.copy(englishGlide = false)
        return copy(
            gesture = gesture.copy(keySlides = KeySlides.reconcile(keySlides, after, true)),
        ).withLegacyFromSlides()
    }

    /** 中文全拼、双拼 26 键滑行；同英文，打开时关掉键盘手写，笔画输入照旧留着（见 [withStrokeInput]）。 */
    fun withChineseGlideTyping(on: Boolean): KeyboardInputPreferences {
        val before = keySlides.legacy()
        val after = if (on) before.copy(chineseGlide = true, handwriting = false)
            else before.copy(chineseGlide = false)
        return copy(
            gesture = gesture.copy(keySlides = KeySlides.reconcile(keySlides, after, true)),
        ).withLegacyFromSlides()
    }

    /**
     * 九键滑行：键盘手写在九键上不生效，两者不抢同一笔；笔画输入在九键上只在有候选时接管那一笔，
     * 没候选时那一笔归滑行，所以两者不互斥（见 [withStrokeInput]）。
     */
    fun withT9GlideTyping(on: Boolean): KeyboardInputPreferences {
        val before = keySlides.legacy()
        val after = if (on) before.copy(t9Glide = true)
            else before.copy(t9Glide = false)
        return copy(
            gesture = gesture.copy(keySlides = KeySlides.reconcile(keySlides, after, true)),
        ).withLegacyFromSlides()
    }

    /** 空格的所有长按行为（移动光标、连续空格、语音）共用“空格长按触发”时长，默认 0.2 秒。 */
    val spaceHoldDelayMs: Long get() = (normalizeCursorHoldSeconds(cursorHoldSeconds) * 1000).roundToInt().toLong()
    val symbolKeyHoldMs: Long get() = (normalizeSymbolKeyHoldSeconds(symbolKeyHoldSeconds) * 1000).roundToInt().toLong()
    val symbolLongPressMs: Long get() = (normalizeSymbolLongPressSeconds(symbolLongPressSeconds) * 1000).roundToInt().toLong()
    /**
     * 原来定死的长按时长（字母键长按列表 [LETTER_BUBBLE_LONG_PRESS_MS]、九键数字 [T9_DIGIT_LONG_PRESS_MS]）按「长按时长」滑条换算：
     * 滑条在默认 0.5 秒时原样，拖到 0.25 秒时都减半；滑条没拖过（[longPressScalesAll] 关）时一律原样。
     * 删除键连删、空格长按、候选和工具栏长按不走这里（各有自己的设置或跟系统）。
     */
    fun scaledLongPressMs(baseMs: Long): Long = if (!longPressScalesAll) baseMs
        else (baseMs * symbolLongPressMs / DEFAULT_SYMBOL_LONG_PRESS_MS).coerceAtLeast(MIN_SCALED_LONG_PRESS_MS)
    /**
     * 滑行在按住多久后不再接管：长按到点弹出菜单或输入角标后，再左右拖动是选菜单格，不能又被当成滑行划出一串键。
     * 取 [GlideTracker.HOLD_MS]、角标长按时长与气泡长按时长里最短的那个。
     */
    val glideHoldMs: Long get() {
        val cornerOnHold = symbolInputMode == SymbolInputMode.LONG_PRESS ||
            glideTyping || chineseGlideTyping || t9GlideTyping
        val bubble = scaledLongPressMs(LETTER_BUBBLE_LONG_PRESS_MS)
        return if (cornerOnHold) minOf(com.kingzcheung.xime.glide.GlideTracker.HOLD_MS, symbolLongPressMs, bubble)
        else minOf(com.kingzcheung.xime.glide.GlideTracker.HOLD_MS, bubble)
    }

    /** 当前兼容推导的滑动分类（仅保留供旧按键备份导入兼容）。 */
    val activeKeySlideMode: KeySlideMode get() = KeySlideMode.resolved(this)
    // 键上滑动按键盘选（[keySlides]）：键盘上读的是 [forSlideKeyboard] 换算出的那一份，那里只会开一组不冲突的，
    // 所以下面这些不再互相让：开着就是在起作用。能同时开的几样按方向、按打没打拼音分开（见 [SlideKeyboard.compatible]）：
    // 打拼音时笔画在外层 Initial 先接手（keyboardStrokeAssistGesture），角标上滑、光标横扫这一笔让给它。
    // 设置页读存着的那份时，意思是「至少一类键盘选了它」。
    // 键盘上用的那份里，这个键盘没勾角标时要么 cornersOnLongPress（长按弹两格），要么三选一是「长按」（symbolInputMode=LONG_PRESS，
    // 长按出上角标、下滑出下角标，forSlideKeyboard）；存着的那份里 LONG_PRESS 时四个键盘都不勾角标（12-18）。
    val cornerSwipeActive: Boolean get() =
        cornerSymbolInput && symbolInputMode != SymbolInputMode.LONG_PRESS && !cornersOnLongPress
    val t9FlickLettersActive: Boolean get() = t9FlickLetters && !t9GlideTyping
    val fourteenLetterSwipeActive: Boolean get() = fourteenLetterSwipe
    val englishGlideActive: Boolean get() = glideTyping
    val chineseGlideActive: Boolean get() = chineseGlideTyping
    val t9GlideActive: Boolean get() = t9GlideTyping
    val strokeAssistSlideActive: Boolean get() = strokeAssistSlide
    companion object {
        /** 中英混输开关；输入法每次按字母键读它（ImeKeyRouter），改了下一键就生效。 */
        const val MIXED_INPUT_KEY = "mixed_input"
        /** 「长按时长」滑条拖过（[longPressScalesAll]）。 */
        const val LONG_PRESS_SCALES_ALL_KEY = "long_press_scales_all"
        /** 点一下 Shift 就锁定大写（[shiftTapLocks]），默认关。 */
        const val SHIFT_TAP_LOCKS_KEY = "shift_tap_locks"
        /** 生僻字开关；同繁体输出，输入法按字母、数字键前读它（ImeKeyRouter）。 */
        const val RARE_CHARACTERS_KEY = "rare_characters"
        /** 日文汉字、韩文汉字、粤语字开关；同生僻字，按键前读。 */
        const val JAPANESE_KANJI_KEY = "japanese_kanji"
        const val KOREAN_HANJA_KEY = "korean_hanja"
        const val CANTONESE_CHARACTERS_KEY = "cantonese_characters"

        /**
         * 11-20 前这些字都在「生僻字」里：新开关没存过时取生僻字的值，开过生僻字的人更新后不少字；没开过的照样是关。
         */
        fun splitFromRare(prefs: SharedPreferences, key: String): Boolean =
            prefs.getBoolean(key, prefs.getBoolean(RARE_CHARACTERS_KEY, DEFAULT_RARE_CHARACTERS))
        /** 繁体输出开关；同中英混输，输入法按键前读它（ImeKeyRouter）。 */
        const val TRADITIONAL_OUTPUT_KEY = "traditional_output"
        /** 旧的「注音输出简体」，已并入 [TRADITIONAL_OUTPUT_KEY]；不再读，[save] 顺手删掉。 */
        const val LEGACY_ZHUYIN_SIMPLIFIED_KEY = "zhuyin_simplified"
        /** 打字中清空整个输入框；输入法在清空时读它（ImeKeyRouter）。 */
        const val CLEAR_ALL_WHILE_COMPOSING_KEY = "clear_all_while_composing"
        /** 只清空光标前的内容；输入法在清空时读它（ImeKeyRouter）。 */
        const val CLEAR_BEFORE_CURSOR_ONLY_KEY = "clear_before_cursor_only"
        /** 删除键左右滑动删除；键盘界面读它决定删除键接不接横滑删字（KeyboardView）。 */
        const val SWIPE_DISTANCE_DELETE_KEY = "swipe_distance_delete"
        /** 删除键单独反向、清空滑动距离；键盘界面读（KeyButton）。 */
        const val REVERSE_DELETE_SWIPE_KEY = "reverse_delete_swipe"
        const val CLEAR_SWIPE_PERCENT_KEY = "clear_swipe_percent"
        /** 字母键帽显示大写。 */
        const val UPPERCASE_KEY_LABELS_KEY = "uppercase_key_labels"
        const val CHINESE_UPPERCASE_KEY_LABELS_KEY = "chinese_uppercase_key_labels"
        /** 时间日期候选开关；同中英混输，输入法按键前读它（ImeKeyRouter），关掉时设 Rime 选项 _cyime_datetime_off。 */
        const val DATETIME_CANDIDATES_KEY = "datetime_candidates"
        /** 中文滑行输入；新键，旧版本没写过，读不到就是关。 */
        const val CHINESE_GLIDE_KEY = "glide_typing_chinese"
        const val DELETE_CHINESE_GLIDE_CHARACTER_KEY = "delete_chinese_glide_word"
        /** 滑行实时预览；新键，读不到就是关。 */
        const val GLIDE_PREVIEW_KEY = "glide_preview"
        /** 键盘手写（整个字母键盘都能写字）；新键，读不到就是关。 */
        const val KEYBOARD_HANDWRITING_KEY = "keyboard_handwriting"
        /** 快速上下滑动出角标（见 [keyboardHandwritingQuickCorner]）；新键，读不到就是开（老用户升级后恢复本地原有手感）。 */
        const val KEYBOARD_HANDWRITING_QUICK_CORNER_KEY = "keyboard_handwriting_quick_corner"
        /** 笔画输入（有候选时在按键区画一笔按笔画筛），见 [strokeInput]。新键，读不到就是关。 */
        const val STROKE_INPUT_KEY = "keyboard_stroke_input"
        const val PERSONAL_CHINESE_GLIDE_LEARNING_KEY = "personal_chinese_glide_learning"
        /** 滑行整句重排（中文 26 键全拼、双拼）；新键，读不到就是开。 */
        const val CHINESE_GLIDE_SENTENCE_RERANK_KEY = "chinese_glide_sentence_rerank"
        /** 新键（11-14），没存过就是开：老用户升级后行为不变。 */
        const val CORNER_SYMBOL_INPUT_KEY = "corner_symbol_input"
        /** 「隐藏角标时同步关闭对应滑动触发」（[hideCornerDisablesSwipe]）。新键，读不到就是关。 */
        const val HIDE_CORNER_DISABLES_SWIPE_KEY = "hide_corner_disables_swipe"
        /** 「快捷功能显示为图标」（[shortcutActionShowIcons]）。新键，读不到就是关。 */
        const val SHORTCUT_ACTION_SHOW_ICONS_KEY = "shortcut_action_show_icons"
        /** [otherPagesCorners]（12-18 起，换算前的值在 [CORNER_SYMBOL_INPUT_KEY]）。 */
        const val OTHER_PAGES_CORNERS_KEY = "other_pages_corners"
        /** [longOnlyBubble]。 */
        const val LONG_ONLY_BUBBLE_KEY = "corner_long_only_bubble"
        /** 键盘滑动五选一模式，见 [KeySlideMode]。 */
        const val KEY_SLIDE_MODE_KEY = "key_slide_mode"
        /** 键盘滑动 › 笔画辅助，见 [strokeAssistSlide]。 */
        const val STROKE_ASSIST_SLIDE_KEY = "stroke_assist_slide"
        /** 双拼键位提示开关；设置在「双拼方案」页。 */
        const val DOUBLE_PINYIN_KEY_HINTS_KEY = "double_pinyin_key_hints"
        /** 双拼键位提示和角标一起显示；设置在「双拼方案」页。新键，读不到就是关。 */
        const val DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS_KEY = "double_pinyin_key_hints_with_corners"
        /** ing 放在 Shift 键上开关；设置在「双拼方案」页的微软双拼一栏。新键，读不到就是关。 */
        const val DOUBLE_PINYIN_SEMICOLON_ON_SHIFT_KEY = "double_pinyin_semicolon_on_shift"
        /** 日语长音键位置（JapaneseLongVowelKey 的名字）；输入法每键前读它写进引擎选项 `_cyime_l_letter`。 */
        const val JAPANESE_LONG_VOWEL_KEY = "japanese_long_vowel_key"
        /** 英文选词后自动加空格开关；输入法选词时读它，改了下一次选词就生效。 */
        const val ENGLISH_AUTO_SPACE_KEY = "english_auto_space"
        /** 英文标点后自动加空格开关；输入法打标点时读它，改了下一个标点就生效。新键，读不到就是关。 */
        const val ENGLISH_PUNCTUATION_SPACE_KEY = "english_punctuation_space"
        /** 英文拼错时给正确的词；补全时读它，改了下一个字母就生效。读不到就是开（12-14 起，见 [ENGLISH_TYPO_CORRECTION_DEFAULT]）。 */
        const val ENGLISH_TYPO_CORRECTION_KEY = "english_typo_correction"
        /**
         * 「拼错时给正确的词」默认开（12-14）：改正词只放进候选栏原词后面、点了才换，空格和上屏都不变，
         * 和 Gboard 一样打 fime 就看得到 fine。所有读这个开关的地方都用这个默认值。
         */
        const val ENGLISH_TYPO_CORRECTION_DEFAULT = true

        /**
         * 「拼错时给正确的词」现在开没开。没拨过时默认开，但旧版「智能联想」总开关关着的用户照旧是关的
         * （用户 11-23：关了智能联想，英文什么候选都不给；同英文下一词 EnglishNextWords.isEnabled）。
         */
        fun englishTypoCorrectionOn(prefs: SharedPreferences): Boolean =
            if (prefs.contains(ENGLISH_TYPO_CORRECTION_KEY)) prefs.getBoolean(ENGLISH_TYPO_CORRECTION_KEY, ENGLISH_TYPO_CORRECTION_DEFAULT)
            else ENGLISH_TYPO_CORRECTION_DEFAULT && prefs.getBoolean(com.kingzcheung.xime.settings.SettingsPreferences.KEY_SMART_PREDICTION_ENABLED, SettingsPreferences.DEFAULT_SMART_PREDICTION_ENABLED)
        /** 英文单独的 i 改成 I；补全和按空格时读它。新键，读不到就是关。 */
        const val ENGLISH_CAPITAL_I_KEY = "english_capital_i"
        /**
         * 打 @ 时给邮箱后缀开关；输入法打 @ 和后面的字时读它。读不到就是开。
         * 1.15.50/51 默认关，存这一页任何开关都会把旧键 email_suffix_candidates 一起写成关；换新键，旧值不再算数。
         */
        const val EMAIL_SUFFIXES_KEY = "email_suffix_candidates_on"
        /** 网址、邮箱框自动切英文开关；输入法进输入框时读它。新键，读不到就是开。 */
        const val ADDRESS_FIELDS_ENGLISH_KEY = "address_fields_english"
        /** 上下滑输入符号的触发距离（#426）。 */
        const val SYMBOL_SWIPE_DP_KEY = "symbol_swipe_dp"
        /** 预输入开关（[isSpeculationEnabled]）。不参与键盘重绘，读写都在按下那一刻现取，因此不进数据类：
         * 这个数据类每多一个字段，批量复制方法的寄存器就多一个，已到 239，没有余量。 */
        const val SPECULATION_ENABLED_KEY = "key_speculation_enabled"
        const val DEFAULT_SPECULATION_ENABLED = true
        /** 预输入是否启用：设置页与输入法共用这一个取值，默认值只写在这里。 */
        fun isSpeculationEnabled(context: Context): Boolean =
            SettingsPreferences.getPrefsPublic(context).getBoolean(SPECULATION_ENABLED_KEY, DEFAULT_SPECULATION_ENABLED)
        /** 改预输入开关；输入法每次按下时现读，所以按完下一键就生效。 */
        fun setSpeculationEnabled(context: Context, enabled: Boolean) {
            SettingsPreferences.getPrefsPublic(context).edit().putBoolean(SPECULATION_ENABLED_KEY, enabled).apply()
        }
        /**
         * 候选里显示表情开关；同繁体输出，输入法按键前读它（ImeKeyRouter）。
         * 12-04 默认由关改开：旧键 candidate_emoji 存这一页任何开关时都被 save() 顺手写成关（原来默认关），
         * 只改默认值老用户还是关着；同 email_suffixes 换新键，旧值不再算数。
         */
        const val CANDIDATE_EMOJI_KEY = "candidate_emoji_v2"
        /** 扩充候选表情子开关（默认开）：运行时选项 `_cyime_emoji_expanded_off`，不写 user.yaml。 */
        const val CANDIDATE_EMOJI_EXPANDED_KEY = "candidate_emoji_expanded"
        const val SWAP_MODE_KEYS_KEY = "swap_mode_keys"
        /** 打符号名出符号开关；同表情，输入法按键前读它（ImeKeyRouter），写 Rime 选项 cyime_symbol_names。
         *  默认由关改开（11-18）只改读不到时的默认：存过的值（包括 save() 顺手写下的旧默认 false）一律照旧，不把关掉的翻回开。 */
        const val SYMBOL_NAMES_KEY = "symbol_name_candidates"
        /** 化学式开关；同符号名，写 Rime 选项 cyime_chemical_formulas。新键，读不到就是关。 */
        const val CHEMICAL_FORMULAS_KEY = "chemical_formula_candidates"
        /** 打希腊字母名出希腊字母开关；同符号名，写 Rime 选项 cyime_greek_letters。新键，读不到就是关。 */
        const val GREEK_LETTERS_KEY = "greek_letter_candidates"
        const val CYLM_LONG_ALTERNATIVE_KEY = "cylm_long_alternative"
        /** 底部留白滑动移动光标，见 [bottomLiftCursor]。 */
        const val BOTTOM_LIFT_CURSOR_KEY = "bottom_lift_cursor"
        /** 底部留白按住 1 秒进入选字，见 [bottomLiftCursorLongPressSelect]。新键，读不到就是开。 */
        const val BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT_KEY = "bottom_lift_cursor_long_press_select"
        /** 底部留白左右快捷按钮开关，见 [bottomLiftActions]。 */
        const val BOTTOM_LIFT_ACTIONS_KEY = "bottom_lift_actions"
        /** 底部留白左侧按钮功能，存 [BottomLiftAction.id]，见 [bottomLiftLeftAction]。 */
        const val BOTTOM_LIFT_LEFT_ACTION_KEY = "bottom_lift_left_action"
        /** 底部留白右侧按钮功能，存 [BottomLiftAction.id]，见 [bottomLiftRightAction]。 */
        const val BOTTOM_LIFT_RIGHT_ACTION_KEY = "bottom_lift_right_action"
        /** 底部留白按钮离键盘两侧的边距（Int，dp），见 [bottomLiftSidePadding]、[normalizeBottomLiftSidePadding]。 */
        const val BOTTOM_LIFT_SIDE_PADDING_KEY = "bottom_lift_side_padding"
        /** 底部留白快捷按钮的子开关「紧凑一行」，见 [bottomLiftCompactBottomRow]、[compactBottomRow]。 */
        const val BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY = "bottom_lift_compact_bottom_row"
        /** 快捷按钮从关到开一次就加一；键盘进主键盘时比它大过记下的代数才提醒一次。 */
        const val BOTTOM_LIFT_ACTIONS_ENABLE_GEN_KEY = "bottom_lift_actions_enable_gen"
        /** 左右槽位换了功能就各自加一，理由同上。 */
        const val BOTTOM_LIFT_LEFT_HINT_GEN_KEY = "bottom_lift_left_hint_gen"
        const val BOTTOM_LIFT_RIGHT_HINT_GEN_KEY = "bottom_lift_right_hint_gen"
        /** 工具栏剪贴板图标的一次性长按提示看过没有；全局只提一次，读过就记下。 */
        const val CLIPBOARD_FAVORITES_HINT_SEEN_KEY = "clipboard_favorites_hint_seen"
        /** 按住说话上滑取消，见 [voiceSwipeCancel]。 */
        const val VOICE_SWIPE_CANCEL_KEY = "voice_swipe_cancel"
        /** 按键区挡住屏幕边缘手势，见 [edgeGestureExclusion]。新键（11-20），读不到就是关。 */
        const val EDGE_GESTURE_EXCLUSION_KEY = "keyboard_edge_gesture_exclusion"
        const val HANDWRITING_RECOGNIZE_EARLY_KEY = "handwriting_recognize_while_writing"
        const val HANDWRITING_INK_FADE_KEY = "handwriting_ink_fade"
        /** 笔迹样式，存枚举名（[StrokeStyle]）。新键，读不到或不认识的都按钢笔。 */
        const val HANDWRITING_INK_STYLE_KEY = "handwriting_ink_style"
        /** 笔迹颜色（ARGB 存成 Long）；没有这个键就是「跟随键盘主题」。 */
        const val HANDWRITING_INK_COLOR_KEY = "handwriting_ink_color"
        /** 笔迹粗细倍率，见 [normalizeHandwritingInkWidth]。新键，读不到就是 1。 */
        const val HANDWRITING_INK_WIDTH_KEY = "handwriting_ink_width"
        /** 用笔（12-13）：新键，读不到就是开。 */
        const val PEN_AUTO_HANDWRITING_KEY = "pen_auto_handwriting"
        const val STYLUS_FIELD_HANDWRITING_KEY = "stylus_field_handwriting"
        const val PEN_KEYBOARD_INK_KEY = "pen_keyboard_ink"
        const val LANGUAGE_KEY_IME_PICKER_KEY = "language_key_ime_picker"
        /** 九键去掉 0 键合并大回车，见 [t9MergeZeroIntoEnter]。新键（11-15），读不到就是关。 */
        const val T9_MERGE_ZERO_ENTER_KEY = "t9_merge_zero_enter"
        /** 笔画键盘去掉 0 键合并大回车，见 [strokeMergeZeroIntoEnter]。新键（11-17），读不到就是关。 */
        const val STROKE_MERGE_ZERO_ENTER_KEY = "stroke_merge_zero_enter"
        /** 九键空格上滑输入 0，见 [t9SpaceSwipeUpZero]。新键（11-22），读不到就是关。 */
        const val T9_SPACE_UP_ZERO_KEY = "t9_space_up_zero"
        /** 空格键起笔笔画筛选，见 [spaceStrokeFilter]。新键（11-30），读不到就是关。 */
        const val SPACE_STROKE_FILTER_KEY = "space_stroke_filter"

        /** 正在显示的键盘监听这些键，改了就重新读取；[save] 写入的每个键都必须在内，否则设置页的改动要等输入法重启才生效。 */
        /** 角标不透明度；新键，读不到就是 1（原样）。 */
        const val CORNER_HINT_OPACITY_KEY = "corner_hint_opacity"
        /** Emoji 显示大小（倍率）；新键，读不到就是 1（原样）。 */
        const val EMOJI_SIZE_SCALE_KEY = "emoji_size_scale"
        const val DEFAULT_EMOJI_SIZE_SCALE = 1.0f
        const val MIN_EMOJI_SIZE_SCALE = 0.75f
        const val MAX_EMOJI_SIZE_SCALE = 2.2f
        fun normalizeEmojiSizeScale(value: Float): Float =
            value.takeIf { it.isFinite() }?.coerceIn(MIN_EMOJI_SIZE_SCALE, MAX_EMOJI_SIZE_SCALE) ?: DEFAULT_EMOJI_SIZE_SCALE
        const val HIDE_FUNCTION_KEY_HINTS_KEY = "hide_function_key_hints"
        /** 盲打，见 [blindTyping]。新键，读不到就是关。 */
        const val BLIND_TYPING_KEY = "blind_typing"
        /** 九键打字时纠错，见 [t9TypingCorrection]。新键（11-30），读不到就是关；也是性能表里的 id。 */
        const val T9_TYPING_CORRECTION_KEY = "t9_typing_correction"
        /** 空格上的布局名换布局后淡出，见 [spaceNameFade]。新键（12-13），读不到就是开。 */
        const val SPACE_NAME_FADE_KEY = "space_name_fade"
        /** 26 键分号键开关，见 [qwertySemicolonKey]。新键，读不到就是关。 */
        const val QWERTY_SEMICOLON_KEY = "qwerty_semicolon_key"

        // ── 布尔默认值唯一出处：读取回退、数据类初始值、跨端同步与引擎推送共用。──
        // 改默认值只改这里；新加的设置项也把默认写在这一块。
        const val DEFAULT_SYLLABLE_SPLIT_KEY = false
        const val DEFAULT_SHIFT_SYLLABLE_SPLIT = false
        const val DEFAULT_SHIFT_TAP_LOCKS = false
        const val DEFAULT_LANGUAGE_KEY_IME_PICKER = false
        const val DEFAULT_CURSOR_STEP_HAPTIC = true
        const val DEFAULT_CURSOR_STEP_SOUND = false
        const val DEFAULT_LONG_PRESS_SCALES_ALL = false
        const val DEFAULT_FOURTEEN_LETTER_SWIPE = true
        const val DEFAULT_REVERSE_SYMBOL_SWIPE = false
        /** 角标滑动方向（上滑出上角标还是下角标）；用户键，与设备推荐键 device_recommended_reverse_symbol_swipe 分开。 */
        const val REVERSE_SYMBOL_SWIPE_KEY = "reverse_symbol_swipe"
        const val DEFAULT_KANA_DIRECTION_HINTS = false
        const val DEFAULT_FLICK_DIRECTION_DISC = true
        const val DEFAULT_T9_FLICK_LETTERS = false
        const val DEFAULT_T9_SPACE_UP_ZERO = false
        const val DEFAULT_SPACE_STROKE_FILTER = false
        const val DEFAULT_STROKE_ASSIST_SLIDE = false
        const val DEFAULT_BOTTOM_LIFT_CURSOR = false
        const val DEFAULT_BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT = true
        const val DEFAULT_VOICE_SWIPE_CANCEL = false
        const val DEFAULT_EDGE_GESTURE_EXCLUSION = false
        const val DEFAULT_SWIPE_DISTANCE_DELETE = true
        const val DEFAULT_REVERSE_DELETE_SWIPE = false
        const val DEFAULT_CLEAR_ALL_WHILE_COMPOSING = false
        const val DEFAULT_CLEAR_BEFORE_CURSOR_ONLY = false
        const val DEFAULT_HIDE_FUNCTION_KEY_HINTS = false
        const val DEFAULT_SPACE_NAME_FADE = true
        const val DEFAULT_UPPERCASE_KEY_LABELS = false
        const val DEFAULT_CHINESE_UPPERCASE_KEY_LABELS = false
        const val DEFAULT_BLIND_TYPING = false
        const val DEFAULT_CORNER_SYMBOL_INPUT = true
        const val DEFAULT_LETTER_LONG_PRESS_MENU = false
        const val DEFAULT_OTHER_PAGES_CORNERS = true
        const val DEFAULT_LONG_ONLY_BUBBLE = false
        const val DEFAULT_HIDE_CORNER_DISABLES_SWIPE = false
        const val DEFAULT_SHORTCUT_ACTION_SHOW_ICONS = false
        const val DEFAULT_ZHUYIN_ALIGNED = false
        const val DEFAULT_QWERTY_SEMICOLON_KEY = false
        const val DEFAULT_QWERTY_COMMA_KEY = true
        const val DEFAULT_QWERTY_PERIOD_KEY = true
        const val DEFAULT_BOTTOM_PUNCTUATION_SWIPE_UP = true
        const val DEFAULT_SWAP_MODE_KEYS = false
        const val DEFAULT_T9_MERGE_ZERO_INTO_ENTER = false
        const val DEFAULT_STROKE_MERGE_ZERO_INTO_ENTER = false
        const val DEFAULT_BOTTOM_LIFT_ACTIONS = true
        const val DEFAULT_BOTTOM_LIFT_COMPACT_BOTTOM_ROW = false
        const val DEFAULT_HANDWRITING_RECOGNIZE_WHILE_WRITING = false
        const val DEFAULT_PEN_AUTO_HANDWRITING = true
        const val DEFAULT_STYLUS_FIELD_HANDWRITING = true
        const val DEFAULT_PEN_KEYBOARD_INK = true
        const val DEFAULT_HANDWRITING_INK_FADE = false
        const val DEFAULT_KEYBOARD_HANDWRITING = false
        const val DEFAULT_KEYBOARD_HANDWRITING_QUICK_CORNER = true
        const val DEFAULT_STROKE_INPUT = false
        const val DEFAULT_GLIDE_TYPING = false
        const val DEFAULT_CHINESE_GLIDE_TYPING = false
        const val DEFAULT_T9_GLIDE_TYPING = false
        const val DEFAULT_GLIDE_PREVIEW = false
        const val DEFAULT_PERSONAL_CHINESE_GLIDE_LEARNING = true
        const val DEFAULT_CHINESE_GLIDE_SENTENCE_RERANK = true
        const val DEFAULT_DELETE_CHINESE_GLIDE_CHARACTER = false
        const val DEFAULT_MIXED_INPUT = false
        const val DEFAULT_RARE_CHARACTERS = false
        const val DEFAULT_JAPANESE_KANJI = false
        const val DEFAULT_KOREAN_HANJA = false
        const val DEFAULT_CANTONESE_CHARACTERS = false
        const val DEFAULT_TRADITIONAL_OUTPUT = false
        const val DEFAULT_DATETIME_CANDIDATES = false
        const val DEFAULT_ENGLISH_AUTO_SPACE = false
        const val DEFAULT_ENGLISH_PUNCTUATION_SPACE = false
        const val DEFAULT_EMAIL_SUFFIXES = true
        const val DEFAULT_ADDRESS_FIELDS_ENGLISH = true
        const val DEFAULT_CANDIDATE_EMOJI = true
        const val DEFAULT_SYMBOL_NAMES = true
        const val DEFAULT_CHEMICAL_FORMULAS = false
        const val DEFAULT_GREEK_LETTERS = false
        const val DEFAULT_CYLM_LONG_ALTERNATIVE = false
        const val DEFAULT_ENGLISH_SENTENCE_CAPS = false
        const val DEFAULT_ENGLISH_CAPITAL_I = false
        const val DEFAULT_T9_TYPING_CORRECTION = false
        const val DEFAULT_NEIGHBOR_CORRECTION = true
        const val NEIGHBOR_CORRECTION_KEY = "neighbor_correction"
        const val DEFAULT_DOUBLE_PINYIN_CORRECTION = false
        const val DEFAULT_DOUBLE_PINYIN_KEY_HINTS = false
        const val DEFAULT_DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS = false
        const val DEFAULT_DOUBLE_PINYIN_SEMICOLON_ON_SHIFT = false
        const val DEFAULT_DOUBLE_PINYIN_AUX_CODE = false
        const val DEFAULT_AUX_CODE_ENABLED = false
        const val DEFAULT_AUX_CODE_STROKE = false
        const val DEFAULT_AUX_CODE_TONE = false
        const val DEFAULT_AUX_CODE_TONE_DIGITS = false
        const val DEFAULT_AUX_CODE_DIRECT = false
        const val DEFAULT_AUX_CODE_FULL_PINYIN_DIRECT = false
        const val DEFAULT_AUX_CODE_SEMICOLON = false
        const val DEFAULT_AUX_CODE_UPPERCASE = false
        const val DEFAULT_AUX_CODE_SHOW_CHIP = false
        const val DEFAULT_CANDIDATE_EMOJI_EXPANDED = true
        internal val watchedKeys: Set<String> by lazy {
            setOf(CORNER_SYMBOL_INPUT_KEY, HIDE_CORNER_DISABLES_SWIPE_KEY, SHORTCUT_ACTION_SHOW_ICONS_KEY, KeyEffectPreferences.HIGHLIGHT, KeyEffectPreferences.GLOW, KeyEffectPreferences.ANIMATION, KeyEffectPreferences.CANDIDATE_MOTION, SettingsPreferences.KEY_SHOW_PRESS_BUBBLE,
                SettingsPreferences.KEY_SHOW_PREEDIT_PREVIEW, SettingsPreferences.KEY_CANDIDATE_SWIPE_EXPAND, SettingsPreferences.KEY_SENTENCE_DRAG_EDIT, SettingsPreferences.KEY_INLINE_PREEDIT_PREVIEW, SettingsPreferences.KEY_PREEDIT_STYLE, SettingsPreferences.KEY_PREEDIT_ALIGN, SettingsPreferences.KEY_INPUT_TEXT_LOCATION,
                SettingsPreferences.KEY_PREEDIT_BUBBLE_OPACITY, SettingsPreferences.KEY_PREEDIT_TONES,
                com.kingzcheung.xime.settings.LetterSwipeBindings.CHINESE, com.kingzcheung.xime.settings.LetterSwipeBindings.CHINESE_SCOPED, com.kingzcheung.xime.settings.LetterSwipeBindings.ENGLISH,
                com.kingzcheung.xime.settings.LetterSwipeBindings.T9,
                SettingsPreferences.KEY_SPLIT_KEYBOARD, SettingsPreferences.KEY_SPLIT_RIGHT_G, SettingsPreferences.KEY_FILL_KEYBOARD_BLANK, SettingsPreferences.KEY_WIDE_KEYS, SettingsPreferences.KEY_EVEN_MERGED_KEYS, com.kingzcheung.xime.service.ZhuyinKeys.ALIGNED_LAYOUT_KEY, SettingsPreferences.KEY_NUMBER_ROW, SettingsPreferences.KEY_NUMBER_ROW_FULL_HEIGHT, SettingsPreferences.KEY_NUMBER_PAD_TOP_789, SettingsPreferences.KEY_SPLIT_GAP_PORTRAIT, SettingsPreferences.KEY_SPLIT_GAP_LANDSCAPE, SettingsPreferences.KEY_SPLIT_OUTER_PORTRAIT, SettingsPreferences.KEY_SPLIT_OUTER_LANDSCAPE, CHINESE_GLIDE_KEY, KEYBOARD_HANDWRITING_KEY, KEYBOARD_HANDWRITING_QUICK_CORNER_KEY, STROKE_INPUT_KEY, PERSONAL_CHINESE_GLIDE_LEARNING_KEY, CHINESE_GLIDE_SENTENCE_RERANK_KEY, KEY_SLIDE_MODE_KEY, STROKE_ASSIST_SLIDE_KEY, *SlideKeyboard.entries.map { it.prefKey }.toTypedArray(), KeySlides.SETS_KEY,
                *SlideKeyboard.entries.map { CornerModes.prefKey(it) }.toTypedArray(), CornerModes.MIGRATED_KEY, OTHER_PAGES_CORNERS_KEY, LONG_ONLY_BUBBLE_KEY, DELETE_CHINESE_GLIDE_CHARACTER_KEY, com.kingzcheung.xime.glide.ExternalGlideEncodings.KEY, GLIDE_PREVIEW_KEY, ENGLISH_AUTO_SPACE_KEY, ENGLISH_PUNCTUATION_SPACE_KEY, ENGLISH_TYPO_CORRECTION_KEY, ENGLISH_CAPITAL_I_KEY, EMAIL_SUFFIXES_KEY, ADDRESS_FIELDS_ENGLISH_KEY, SYMBOL_NAMES_KEY, CHEMICAL_FORMULAS_KEY, GREEK_LETTERS_KEY, CYLM_LONG_ALTERNATIVE_KEY,
                "space_hold_action", "cursor_gesture_mode", "cursor_hold_seconds", "neighbor_correction", com.kingzcheung.xime.settings.TapFieldCalibrationPreferences.KEY, T9_TYPING_CORRECTION_KEY, com.kingzcheung.xime.settings.SpellingPatches.DOUBLE_PINYIN_CORRECTION_KEY, MIXED_INPUT_KEY, RARE_CHARACTERS_KEY, TRADITIONAL_OUTPUT_KEY, CANDIDATE_EMOJI_KEY, CANDIDATE_EMOJI_EXPANDED_KEY, DATETIME_CANDIDATES_KEY, "symbol_input_mode", "symbol_long_press_seconds", "symbol_long_press_seconds_v2", LONG_PRESS_SCALES_ALL_KEY, "cursor_step_dp", "cursor_swipe_lines", "cursor_step_haptic", "cursor_step_sound", "key_text_scale", EMOJI_SIZE_SCALE_KEY, CORNER_HINT_OPACITY_KEY, HIDE_FUNCTION_KEY_HINTS_KEY, SPACE_NAME_FADE_KEY, BLIND_TYPING_KEY, UPPERCASE_KEY_LABELS_KEY, CHINESE_UPPERCASE_KEY_LABELS_KEY, "fixed_symbols",
                JAPANESE_KANJI_KEY, KOREAN_HANJA_KEY, CANTONESE_CHARACTERS_KEY,
                SettingsPreferences.KEY_JAPANESE_DIRECT_KANA, SettingsPreferences.KEY_JAPANESE_DIRECT_KANA_KATAKANA,
                SettingsPreferences.KEY_SYMBOL_RETURN_AFTER_PICK,
                "fourteen_letter_swipe", "fourteen_letter_swipe_dp", SYMBOL_SWIPE_DP_KEY, REVERSE_SYMBOL_SWIPE_KEY, CLEAR_ALL_WHILE_COMPOSING_KEY, CLEAR_BEFORE_CURSOR_ONLY_KEY, SWIPE_DISTANCE_DELETE_KEY, com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.KEY, REVERSE_DELETE_SWIPE_KEY, CLEAR_SWIPE_PERCENT_KEY, JAPANESE_LONG_VOWEL_KEY, "syllable_split_key", "shift_syllable_split", SHIFT_TAP_LOCKS_KEY, "kana_direction_hints", "flick_direction_disc", "flick_direction_disc_v2",
                "glide_typing", "glide_typing_v2", "letter_long_press_menu", "t9_flick_letters", "t9_glide_typing", "language_key_hold_seconds", "language_key_hold_seconds_v2", LANGUAGE_KEY_IME_PICKER_KEY, "symbol_key_hold_seconds", "t9_candidate_drag_percent", T9_MERGE_ZERO_ENTER_KEY, STROKE_MERGE_ZERO_ENTER_KEY, T9_SPACE_UP_ZERO_KEY, SPACE_STROKE_FILTER_KEY,
                SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, "qwerty_stagger_mode", "qwerty_stagger_custom", QWERTY_SEMICOLON_KEY, com.kingzcheung.xime.settings.EnglishLongPress.PREF_KEY, "qwerty_comma_key", "qwerty_period_key", "qwerty_period_key_v2", "bottom_punctuation_swipe_up_v3", SWAP_MODE_KEYS_KEY, com.kingzcheung.xime.service.ENGLISH_SENTENCE_CAPS,
                DOUBLE_PINYIN_KEY_HINTS_KEY, DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS_KEY, DOUBLE_PINYIN_SEMICOLON_ON_SHIFT_KEY,
                com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_KEY,
                com.kingzcheung.xime.service.AuxCodeController.ENABLED_KEY,
                com.kingzcheung.xime.service.AuxCodeController.STROKE_KEY,
                com.kingzcheung.xime.service.AuxCodeController.TONE_KEY,
                com.kingzcheung.xime.service.AuxCodeController.TONE_DIGITS_KEY,
                com.kingzcheung.xime.service.AuxCodeController.AUTO_KEY,
                com.kingzcheung.xime.service.AuxCodeController.FULL_PINYIN_AUTO_KEY,
                com.kingzcheung.xime.service.AuxCodeController.SEMICOLON_KEY,
                com.kingzcheung.xime.service.AuxCodeController.UPPERCASE_KEY,
                com.kingzcheung.xime.service.AuxCodeController.CHIP_KEY,
                SettingsPreferences.KEY_SWIPE_UP_HINTS_ENABLED, SettingsPreferences.KEY_SWIPE_DOWN_HINTS_ENABLED,
                *SideSymbolTarget.entries.map { it.prefKey }.toTypedArray(),
                com.kingzcheung.xime.settings.NumberRowBindings.PREF_KEY,
                BOTTOM_LIFT_CURSOR_KEY, BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT_KEY, BOTTOM_LIFT_ACTIONS_KEY,
                BOTTOM_LIFT_LEFT_ACTION_KEY, BOTTOM_LIFT_RIGHT_ACTION_KEY,
                BOTTOM_LIFT_SIDE_PADDING_KEY, BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY,
                VOICE_SWIPE_CANCEL_KEY, EDGE_GESTURE_EXCLUSION_KEY, HANDWRITING_RECOGNIZE_EARLY_KEY,
                PEN_AUTO_HANDWRITING_KEY, STYLUS_FIELD_HANDWRITING_KEY, PEN_KEYBOARD_INK_KEY,
                HANDWRITING_INK_FADE_KEY, HANDWRITING_INK_STYLE_KEY, HANDWRITING_INK_COLOR_KEY, HANDWRITING_INK_WIDTH_KEY,
                "handwriting_pause_seconds", "handwriting_pause_seconds_v2", "handwriting_formula_delimiter",
                com.kingzcheung.xime.keyboard.CtrlShortcuts.CUSTOM_BINDINGS_PREF_KEY,
                com.kingzcheung.xime.keyboard.CtrlShortcuts.T9_OVERRIDES_PREF_KEY,
                // [read] 按主题调玻璃按键的可读性（legibleForTheme）：换主题后要重读，不然玻璃键面还按旧主题算（12-13 设置生效排查）。
                "keyboard_theme") + FrostedGlassPreferences.keys +
                com.kingzcheung.xime.settings.KeyGapLightPreferences.keys
        }

        fun read(context: Context, isDark: Boolean = FrostedGlassPreferences.isDark(context)): KeyboardInputPreferences {
            val prefs = SettingsPreferences.getPrefsPublic(context)
            val legacyPause = prefs.getFloat("handwriting_pause_seconds", 0.5f)
            // 本轮将旧的一秒默认值迁移为半秒；其他已设时长保留。
            val pause = prefs.getFloat("handwriting_pause_seconds_v2", if (legacyPause == 1f) 0.5f else legacyPause)
            // 语言键旧默认 0.1 秒迁移为 0.15 秒；其他已设时长保留。
            val legacyLanguageHold = prefs.getFloat("language_key_hold_seconds", 0.15f)
            val languageHold = prefs.getFloat("language_key_hold_seconds_v2", if (legacyLanguageHold == 0.1f) 0.15f else legacyLanguageHold)
            val hold = SpaceHoldAction.entries.firstOrNull { it.name == prefs.getString("space_hold_action", "CURSOR") }
                ?: SpaceHoldAction.CURSOR
            val numberRow = SettingsPreferences.isNumberRowEnabled(context)
            // 数字行或上下角标提示的开关一变，26 键的角标换成那一套（见 CornerVariant）；键盘随后按新设置重画。
            com.kingzcheung.xime.settings.KeysConfigHelper.refreshCornerVariant(context)
            return readFlags(context, prefs, isDark, pause, languageHold, hold, numberRow).withStoredKeySlides(prefs)
                .withStoredCornerModes(prefs)
                .copy(reverseSymbolSwipe = readReverseSymbolSwipe(context, prefs))
        }

        /**
         * 键上滑动按键盘的选择（[KeySlides]）：只存 key_slide_* 一份。没存过（1.16.11 及以前升上来）按旧开关换算；
         * 存过但没有 [KeySlides.SETS_KEY] 的是 1.16.12 的单选，按 [KeySlides.upgradeSingle] 换一次（12-17）；
         * 存储里如果还有旧开关（恢复的旧备份、旧版本写的——save() 只删不写），按「新打开的说了算」并进来一次。
         */
        private fun KeyboardInputPreferences.withStoredKeySlides(prefs: android.content.SharedPreferences): KeyboardInputPreferences {
            val flags = legacySlideFlags
            val sets = prefs.getBoolean(KeySlides.SETS_KEY, false)
            // 旧的总开关关着：升级时不补角标（12-18 起换算成四个键盘「输入角标」都关，见 migrateCornerModes）。
            val cornerOn = cornerSymbolInput
            val stored = SlideKeyboard.entries.associateWith { kb ->
                val raw = prefs.getString(kb.prefKey, null)
                if (sets) decodeSlideSet(raw)
                else KeySlide.fromName(raw)?.let { KeySlides.upgradeSingle(kb, it, cornerOn) } ?: decodeSlideSet(raw)
            }
            val slides = if (stored.values.all { it == null }) KeySlides.migrate(flags, cornerOn) else {
                val migrated = KeySlides.migrate(flags, cornerOn)
                val base = SlideKeyboard.entries.fold(migrated) { acc, kb -> stored[kb]?.let { acc.set(kb, it) } ?: acc }
                KeySlides.reconcile(base, storedLegacyFlags(prefs, base.legacy()), cornerOn)
            }
            return copy(keySlides = slides).withLegacyFromSlides()
        }

        /**
         * 每个键盘的角标方式（12-18）：存过（[CornerModes.MIGRATED_KEY]）就照存的读；没存过是旧版本，按 [migrateCornerModes] 换算一次，
         * 下次存盘写上记号以后不再换算。
         */
        private fun KeyboardInputPreferences.withStoredCornerModes(prefs: android.content.SharedPreferences): KeyboardInputPreferences {
            if (!prefs.getBoolean(CornerModes.MIGRATED_KEY, false))
                return migrateCornerModes(setsStored = prefs.getBoolean(KeySlides.SETS_KEY, false))
            val modes = SlideKeyboard.entries.fold(CornerModes()) { acc, kb ->
                CornerMode.fromName(prefs.getString(CornerModes.prefKey(kb), null))?.let { acc.set(kb, it) } ?: acc
            }
            return copy(cornerSettings = cornerSettings.copy(modes = modes, otherPagesCorners = prefs.getBoolean(OTHER_PAGES_CORNERS_KEY, DEFAULT_OTHER_PAGES_CORNERS),
                longOnlyBubble = prefs.getBoolean(LONG_ONLY_BUBBLE_KEY, DEFAULT_LONG_ONLY_BUBBLE)), cornerSymbolInput = true)
        }

        /**
         * 角标滑动方向：用户存过就照存的；没存过时读启动迁移固定的设备推荐值（device_recommended_reverse_symbol_swipe），
         * 推荐值也没有时按当前安装状态现算默认。整个读取纯读、不写盘，不把临时默认冻结进存储。
         */
        private fun readReverseSymbolSwipe(context: Context, prefs: android.content.SharedPreferences): Boolean {
            if (prefs.contains(REVERSE_SYMBOL_SWIPE_KEY)) return prefs.getBoolean(REVERSE_SYMBOL_SWIPE_KEY, DEFAULT_REVERSE_SYMBOL_SWIPE)
            return DeviceRecommendations.booleanDefault(prefs, REVERSE_SYMBOL_SWIPE_KEY,
                freshInstallReverseSymbolSwipeDefault(context, prefs))
        }

        /**
         * 既没存过用户选择也没固定过推荐值时，按安装状态算的默认：新装（安装后从未更新）且没动过角标相关开关时
         * 默认同向（上滑出上角标，他 12-18），升级上来的照原来的默认反向。
         * 纯读、不落盘；启动迁移 v3 把它算出的值固定进 device_recommended_reverse_symbol_swipe，
         * 从此包更新后 lastUpdateTime 变化不再影响结果。
         */
        internal fun freshInstallReverseSymbolSwipeDefault(context: Context, prefs: android.content.SharedPreferences): Boolean =
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                info.firstInstallTime == info.lastUpdateTime
            }.getOrDefault(false) && !prefs.contains(KeySlides.SETS_KEY) && !prefs.contains(CORNER_SYMBOL_INPUT_KEY)

        /** 旧开关（只删不写的那几个）。 */
        internal val LEGACY_SLIDE_KEYS = listOf("glide_typing_v2", "glide_typing", CHINESE_GLIDE_KEY, "t9_glide_typing",
            "t9_flick_letters", "fourteen_letter_swipe", STROKE_ASSIST_SLIDE_KEY, KEYBOARD_HANDWRITING_KEY, KEY_SLIDE_MODE_KEY)

        /**
         * 存储里还留着的旧开关：有的按它，没有的按 [written]（现在的选择写出来的样子），不拿默认值冒充「改过」。
         * 整个键盘移光标记在 cursor_gesture_mode=KEYBOARD：save() 不再写 KEYBOARD，所以读到它、或者旧开关还在
         * （同一批外来的设置）时才按它算，否则按 [written]。
         */
        internal fun storedLegacyFlags(prefs: android.content.SharedPreferences, written: LegacySlideFlags): LegacySlideFlags {
            fun flag(key: String, now: Boolean) = if (prefs.contains(key)) prefs.getBoolean(key, now) else now
            val outside = LEGACY_SLIDE_KEYS.any { prefs.contains(it) }
            val cursorMode = prefs.getString("cursor_gesture_mode", null)
            return LegacySlideFlags(
                englishGlide = flag("glide_typing_v2", written.englishGlide),
                chineseGlide = flag(CHINESE_GLIDE_KEY, written.chineseGlide),
                t9Glide = flag("t9_glide_typing", written.t9Glide),
                t9Flick = flag("t9_flick_letters", written.t9Flick),
                mergedLetters = flag("fourteen_letter_swipe", written.mergedLetters),
                stroke = flag(STROKE_ASSIST_SLIDE_KEY, written.stroke),
                handwriting = flag(KEYBOARD_HANDWRITING_KEY, written.handwriting),
                cursor = when {
                    cursorMode == CursorGestureMode.KEYBOARD.name -> true
                    outside && cursorMode != null -> false
                    else -> written.cursor
                },
            )
        }

        private fun readFlags(context: Context, prefs: android.content.SharedPreferences, isDark: Boolean, pause: Float,
                              languageHold: Float, hold: SpaceHoldAction, numberRow: Boolean): KeyboardInputPreferences {
            return KeyboardInputPreferences(
                gesture = InputGesturePrefs(
                    syllableSplitKey = prefs.getBoolean("syllable_split_key", DEFAULT_SYLLABLE_SPLIT_KEY),
                    shiftSyllableSplit = prefs.getBoolean("shift_syllable_split", DEFAULT_SHIFT_SYLLABLE_SPLIT),
                    shiftTapLocks = prefs.getBoolean(SHIFT_TAP_LOCKS_KEY, DEFAULT_SHIFT_TAP_LOCKS),
                    japaneseLongVowelKey = JapaneseLongVowelKey.fromName(prefs.getString(JAPANESE_LONG_VOWEL_KEY, null)),
                    spaceHold = hold,
                    cursorGesture = CursorGestureMode.entries.firstOrNull { it.name == prefs.getString("cursor_gesture_mode", null) }
                        ?: if (hold == SpaceHoldAction.CURSOR) CursorGestureMode.SPACE else CursorGestureMode.NONE,
                    cursorStepDp = prefs.getFloat("cursor_step_dp", 10f).takeIf { it.isFinite() }?.coerceIn(6f, 24f) ?: 10f,
                    cursorSwipeLines = normalizeCursorSwipeLines(prefs.getFloat("cursor_swipe_lines", 1f)),
                    cursorHoldSeconds = normalizeCursorHoldSeconds(prefs.getFloat("cursor_hold_seconds", 0.2f)),
                    cursorStepHaptic = prefs.getBoolean("cursor_step_haptic", DEFAULT_CURSOR_STEP_HAPTIC),
                    cursorStepSound = prefs.getBoolean("cursor_step_sound", DEFAULT_CURSOR_STEP_SOUND),
                    bottomLiftCursor = prefs.getBoolean(BOTTOM_LIFT_CURSOR_KEY, DEFAULT_BOTTOM_LIFT_CURSOR),
                    bottomLiftCursorLongPressSelect = prefs.getBoolean(BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT_KEY, DEFAULT_BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT),
                    voiceSwipeCancel = prefs.getBoolean(VOICE_SWIPE_CANCEL_KEY, DEFAULT_VOICE_SWIPE_CANCEL),
                    edgeGestureExclusion = prefs.getBoolean(EDGE_GESTURE_EXCLUSION_KEY, DEFAULT_EDGE_GESTURE_EXCLUSION),
                    languageMenuHoldSeconds = normalizeLanguageMenuHoldSeconds(languageHold),
                    languageKeyImePicker = prefs.getBoolean(LANGUAGE_KEY_IME_PICKER_KEY, DEFAULT_LANGUAGE_KEY_IME_PICKER),
                    symbolKeyHoldSeconds = normalizeSymbolKeyHoldSeconds(prefs.getFloat("symbol_key_hold_seconds", 1f)),
                    candidateDragPercent = normalizeCandidateDragPercent(prefs.getFloat("t9_candidate_drag_percent", 50f)),
                    fourteenLetterSwipe = prefs.getBoolean("fourteen_letter_swipe", DEFAULT_FOURTEEN_LETTER_SWIPE),
                    fourteenLetterSwipeDp = normalizeLetterSwipeDistance(prefs.getFloat("fourteen_letter_swipe_dp", 24f)),
                    symbolSwipeDp = normalizeSymbolSwipeDistance(prefs.getFloat(SYMBOL_SWIPE_DP_KEY, DEFAULT_SYMBOL_SWIPE_DP)),
                    symbolInputMode = SymbolInputMode.entries.firstOrNull {
                        it.name == prefs.getString("symbol_input_mode", null)
                    } ?: SymbolInputMode.SWIPE_UP,
                    symbolLongPressSeconds = // 旧默认 0.3 秒迁移为 0.5 秒（用户 11-15）；自己调过的时长保留。
                        normalizeSymbolLongPressSeconds(prefs.getFloat("symbol_long_press_seconds_v2",
                            prefs.getFloat("symbol_long_press_seconds", 0.3f).let { if (it == 0.3f) 0.5f else it })),
                    reverseSymbolSwipe = prefs.getBoolean(REVERSE_SYMBOL_SWIPE_KEY, DEFAULT_REVERSE_SYMBOL_SWIPE),
                    symbolReturnAfterPick = prefs.getBoolean(SettingsPreferences.KEY_SYMBOL_RETURN_AFTER_PICK, SettingsPreferences.DEFAULT_SYMBOL_RETURN_AFTER_PICK),
                    kanaDirectionHints = prefs.getBoolean("kana_direction_hints", DEFAULT_KANA_DIRECTION_HINTS),
                    // 10.11 的默认关已写进旧键；v2 一次性恢复为开，之后用户手动关闭的保留。
                    flickDirectionDisc = prefs.getBoolean("flick_direction_disc_v2", DEFAULT_FLICK_DIRECTION_DISC),
                    t9FlickLetters = prefs.getBoolean("t9_flick_letters", DEFAULT_T9_FLICK_LETTERS),
                    t9SpaceSwipeUpZero = prefs.getBoolean(T9_SPACE_UP_ZERO_KEY, DEFAULT_T9_SPACE_UP_ZERO),
                    spaceStrokeFilter = prefs.getBoolean(SPACE_STROKE_FILTER_KEY, DEFAULT_SPACE_STROKE_FILTER),
                    longPressScalesAll = prefs.getBoolean(LONG_PRESS_SCALES_ALL_KEY, DEFAULT_LONG_PRESS_SCALES_ALL),
                    keySlideMode = null,
                    strokeAssistSlide = prefs.getBoolean(STROKE_ASSIST_SLIDE_KEY, DEFAULT_STROKE_ASSIST_SLIDE),
                ),
                deleteKey = DeleteKeyPrefs(
                    clearAllWhileComposing = prefs.getBoolean(CLEAR_ALL_WHILE_COMPOSING_KEY, DEFAULT_CLEAR_ALL_WHILE_COMPOSING),
                    clearBeforeCursorOnly = prefs.getBoolean(CLEAR_BEFORE_CURSOR_ONLY_KEY, DEFAULT_CLEAR_BEFORE_CURSOR_ONLY),
                    swipeDistanceDelete = prefs.getBoolean(SWIPE_DISTANCE_DELETE_KEY, DEFAULT_SWIPE_DISTANCE_DELETE),
                    deleteRepeatSpeed = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.fromName(
                        prefs.getString(com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.KEY, null)),
                    reverseDeleteSwipe = prefs.getBoolean(REVERSE_DELETE_SWIPE_KEY, DEFAULT_REVERSE_DELETE_SWIPE),
                    clearSwipePercent = normalizeClearSwipePercent(prefs.getFloat(CLEAR_SWIPE_PERCENT_KEY, 100f)),
                ),
                appearance = AppearancePrefs(
                    keyGlowEnabled = KeyEffectPreferences.glowEnabled(prefs),
                    keyAnimationEnabled = KeyEffectPreferences.animationEnabled(prefs),
                    candidateMotionEnabled = KeyEffectPreferences.candidateMotionEnabled(prefs),
                    gapLight = com.kingzcheung.xime.settings.KeyGapLightPreferences.read(prefs),
                    // 过透时自动加深到在白底和黑底上都看得清键面文字。
                    frostedGlass = FrostedGlassPreferences.read(context, isDark)
                        .legibleForTheme(SettingsPreferences.getKeyboardTheme(context), isDark),
                    showPressBubble = SettingsPreferences.shouldShowPressBubble(context),
                    showPreeditPreview = SettingsPreferences.showPreeditPreview(context),
                    candidateSwipeExpand = SettingsPreferences.isCandidateSwipeExpand(context),
                    sentenceDragEdit = SettingsPreferences.isSentenceDragEdit(context),
                    inputTextLocation = SettingsPreferences.getInputTextLocation(context),
                    preeditStyle = SettingsPreferences.preeditStyle(context),
                    preeditAlign = SettingsPreferences.preeditAlign(context),
                    preeditBubbleOpacity = SettingsPreferences.preeditBubbleOpacity(context),
                    preeditTones = SettingsPreferences.preeditTones(context),
                    swipeUpHints = SettingsPreferences.isSwipeUpHintsEnabled(context),
                    swipeDownHints = SettingsPreferences.isSwipeDownHintsEnabled(context),
                    hideCornerDisablesSwipe = prefs.getBoolean(HIDE_CORNER_DISABLES_SWIPE_KEY, DEFAULT_HIDE_CORNER_DISABLES_SWIPE),
                    shortcutActionShowIcons = prefs.getBoolean(SHORTCUT_ACTION_SHOW_ICONS_KEY, DEFAULT_SHORTCUT_ACTION_SHOW_ICONS),
                    blindTyping = prefs.getBoolean(BLIND_TYPING_KEY, DEFAULT_BLIND_TYPING),
                    keyHighlightEnabled = com.kingzcheung.xime.settings.KeyEffectPreferences.highlightEnabled(prefs),
                    letterLongPressMenu = prefs.getBoolean("letter_long_press_menu", DEFAULT_LETTER_LONG_PRESS_MENU),
                    cornerSymbolInput = prefs.getBoolean(CORNER_SYMBOL_INPUT_KEY, DEFAULT_CORNER_SYMBOL_INPUT) ||
                        KeySlideMode.fromName(prefs.getString(KEY_SLIDE_MODE_KEY, null)).let { it != null && it != KeySlideMode.NONE },
                    keyTextScale = prefs.getFloat("key_text_scale", DEFAULT_KEY_TEXT_SCALE)
                        .takeIf { it.isFinite() }?.coerceIn(0.8f, 1.6f) ?: DEFAULT_KEY_TEXT_SCALE,
                    emojiSizeScale = normalizeEmojiSizeScale(prefs.getFloat(EMOJI_SIZE_SCALE_KEY, DEFAULT_EMOJI_SIZE_SCALE)),
                    cornerHintOpacity = normalizeCornerHintOpacity(prefs.getFloat(CORNER_HINT_OPACITY_KEY, 1f)),
                    hideFunctionKeyHints = prefs.getBoolean(HIDE_FUNCTION_KEY_HINTS_KEY, DEFAULT_HIDE_FUNCTION_KEY_HINTS),
                    spaceNameFade = prefs.getBoolean(SPACE_NAME_FADE_KEY, DEFAULT_SPACE_NAME_FADE),
                    uppercaseKeyLabels = prefs.getBoolean(UPPERCASE_KEY_LABELS_KEY, DEFAULT_UPPERCASE_KEY_LABELS),
                    chineseUppercaseKeyLabels = prefs.getBoolean(CHINESE_UPPERCASE_KEY_LABELS_KEY, DEFAULT_CHINESE_UPPERCASE_KEY_LABELS),
                ),
                layout = LayoutPrefs(
                    chineseLetterSwipes = com.kingzcheung.xime.settings.LetterSwipeBindings.load(context, false),
                    scopedChineseLetterSwipes = com.kingzcheung.xime.settings.LetterSwipeBindings.loadAllScopedChinese(context),
                    englishLetterSwipes = com.kingzcheung.xime.settings.LetterSwipeBindings.load(context, true),
                    t9Swipes = com.kingzcheung.xime.settings.LetterSwipeBindings.loadT9(context),
                    splitKeyboardEnabled = SettingsPreferences.isSplitKeyboardEnabled(context),
                    splitRightG = SettingsPreferences.isSplitRightGEnabled(context),
                    fillBlankAreas = SettingsPreferences.isKeyboardBlankFilled(context),
                    wideKeys = SettingsPreferences.isWideKeysEnabled(context),
                    evenMergedKeys = SettingsPreferences.isEvenMergedKeysEnabled(context),
                    zhuyinAligned = prefs.getBoolean(com.kingzcheung.xime.service.ZhuyinKeys.ALIGNED_LAYOUT_KEY, DEFAULT_ZHUYIN_ALIGNED),
                    numberRow = numberRow,
                    numberRowFullHeight = SettingsPreferences.isNumberRowFullHeight(context),
                    numberRowSlotConfigs = com.kingzcheung.xime.settings.NumberRowBindings.loadSlotConfigs(context),
                    numberPadTop789 = SettingsPreferences.isNumberPadTop789(context),
                    splitGapPortrait = SettingsPreferences.getSplitGapFraction(context, false),
                    splitGapLandscape = SettingsPreferences.getSplitGapFraction(context, true),
                    splitOuterPortrait = SettingsPreferences.getSplitOuterDp(context, false),
                    splitOuterLandscape = SettingsPreferences.getSplitOuterDp(context, true),
                    qwertyStagger = QwertyStaggerMode.entries.firstOrNull { it.name == prefs.getString("qwerty_stagger_mode", null) }
                        ?: QwertyStaggerMode.AUTO,
                    qwertyStaggerCustom = prefs.getFloat("qwerty_stagger_custom", 0.5f).takeIf { it.isFinite() }?.coerceIn(QWERTY_STAGGER_MIN, QWERTY_STAGGER_MAX) ?: 0.5f,
                    qwertySemicolonKey = prefs.getBoolean(QWERTY_SEMICOLON_KEY, DEFAULT_QWERTY_SEMICOLON_KEY),
                    englishLongPress = com.kingzcheung.xime.settings.EnglishLongPress.decode(
                        prefs.getString(com.kingzcheung.xime.settings.EnglishLongPress.PREF_KEY, null)),
                    // 11-09 起默认开。旧键 v2 会被 save() 连同其他设置写成旧默认 false，分不出是不是用户自己关的，只认新键。
                    bottomPunctuationSwipeUp = prefs.getBoolean("bottom_punctuation_swipe_up_v3", DEFAULT_BOTTOM_PUNCTUATION_SWIPE_UP),
                    swapModeKeys = prefs.getBoolean(SWAP_MODE_KEYS_KEY, DEFAULT_SWAP_MODE_KEYS),
                    qwertyCommaKey = prefs.getBoolean("qwerty_comma_key", DEFAULT_QWERTY_COMMA_KEY),
                    // 句号键 10-19 起默认开。旧键会被 save() 连同其他设置一起写成旧默认 false，
                    // 分不出是不是用户自己关的，所以只认新键；没有新键就是默认开。
                    qwertyPeriodKey = prefs.getBoolean("qwerty_period_key_v2", DEFAULT_QWERTY_PERIOD_KEY),
                    sideSymbols = SideSymbolTarget.entries.mapNotNull { target ->
                        prefs.getString(target.prefKey, null)?.let { target.key to it }
                    }.toMap(),
                    bottomLiftActions = prefs.getBoolean(BOTTOM_LIFT_ACTIONS_KEY, DEFAULT_BOTTOM_LIFT_ACTIONS),
                    bottomLiftLeftAction = BottomLiftAction.fromId(
                        prefs.getString(BOTTOM_LIFT_LEFT_ACTION_KEY, null), BottomLiftAction.LANGUAGE),
                    bottomLiftRightAction = BottomLiftAction.fromId(
                        prefs.getString(BOTTOM_LIFT_RIGHT_ACTION_KEY, null), BottomLiftAction.CLIPBOARD),
                    bottomLiftSidePadding = normalizeBottomLiftSidePadding(
                        prefs.getInt(BOTTOM_LIFT_SIDE_PADDING_KEY, DEFAULT_BOTTOM_LIFT_SIDE_PADDING)),
                    bottomLiftCompactBottomRow = prefs.getBoolean(BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY, DEFAULT_BOTTOM_LIFT_COMPACT_BOTTOM_ROW),
                    t9MergeZeroIntoEnter = prefs.getBoolean(T9_MERGE_ZERO_ENTER_KEY, DEFAULT_T9_MERGE_ZERO_INTO_ENTER),
                    strokeMergeZeroIntoEnter = prefs.getBoolean(STROKE_MERGE_ZERO_ENTER_KEY, DEFAULT_STROKE_MERGE_ZERO_INTO_ENTER),
                    fixedSymbols = prefs.getString("fixed_symbols", "").orEmpty(),
                ),
                handwriting = HandwritingPrefs(
                    handwritingWubiHints = prefs.getBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, SettingsPreferences.DEFAULT_HANDWRITING_WUBI_HINTS),
                    keyboardHandwriting = prefs.getBoolean(KEYBOARD_HANDWRITING_KEY, DEFAULT_KEYBOARD_HANDWRITING),
                    keyboardHandwritingQuickCorner = prefs.getBoolean(KEYBOARD_HANDWRITING_QUICK_CORNER_KEY, DEFAULT_KEYBOARD_HANDWRITING_QUICK_CORNER),
                    strokeInput = prefs.getBoolean(STROKE_INPUT_KEY, DEFAULT_STROKE_INPUT),
                    handwritingPauseSeconds = normalizeHandwritingPause(pause),
                    handwritingRecognizeWhileWriting = prefs.getBoolean(HANDWRITING_RECOGNIZE_EARLY_KEY, DEFAULT_HANDWRITING_RECOGNIZE_WHILE_WRITING),
                    penAutoHandwriting = prefs.getBoolean(PEN_AUTO_HANDWRITING_KEY, DEFAULT_PEN_AUTO_HANDWRITING),
                    stylusFieldHandwriting = prefs.getBoolean(STYLUS_FIELD_HANDWRITING_KEY, DEFAULT_STYLUS_FIELD_HANDWRITING),
                    penKeyboardInk = prefs.getBoolean(PEN_KEYBOARD_INK_KEY, DEFAULT_PEN_KEYBOARD_INK),
                    handwritingInkFade = prefs.getBoolean(HANDWRITING_INK_FADE_KEY, DEFAULT_HANDWRITING_INK_FADE),
                    // 枚举名不认识（改过名的旧版本、手改的偏好）就回到钢笔，与没存过一样。
                    handwritingInkStyle = StrokeStyle.entries.firstOrNull { it.name == prefs.getString(HANDWRITING_INK_STYLE_KEY, null) }
                        ?: StrokeStyle.PEN,
                    // 没有这个键就是「跟随键盘主题」；不写默认值，写过的才读出来。
                    handwritingInkColor = if (prefs.contains(HANDWRITING_INK_COLOR_KEY)) prefs.getLong(HANDWRITING_INK_COLOR_KEY, 0L) else null,
                    handwritingInkWidth = normalizeHandwritingInkWidth(prefs.getFloat(HANDWRITING_INK_WIDTH_KEY, 1f)),
                    formulaDelimiter = FormulaDelimiter.entries.firstOrNull { it.name == prefs.getString("handwriting_formula_delimiter", null) }
                        ?: FormulaDelimiter.DOLLAR,
                ),
                glide = GlidePrefs(
                    // 滑行输入 10-19 起默认关。旧键会被 save() 连同其他设置一起写成旧默认 true，
                    // 分不出是不是用户自己开的，所以只认新键；没有新键就是默认关。
                    glideTyping = prefs.getBoolean("glide_typing_v2", DEFAULT_GLIDE_TYPING),
                    personalChineseGlideLearning = prefs.getBoolean(PERSONAL_CHINESE_GLIDE_LEARNING_KEY, DEFAULT_PERSONAL_CHINESE_GLIDE_LEARNING),
                    chineseGlideSentenceRerank = prefs.getBoolean(CHINESE_GLIDE_SENTENCE_RERANK_KEY, DEFAULT_CHINESE_GLIDE_SENTENCE_RERANK),
                    chineseGlideTyping = prefs.getBoolean(CHINESE_GLIDE_KEY, DEFAULT_CHINESE_GLIDE_TYPING),
                    deleteChineseGlideCharacter = prefs.getBoolean(DELETE_CHINESE_GLIDE_CHARACTER_KEY, DEFAULT_DELETE_CHINESE_GLIDE_CHARACTER),
                    externalGlideEncodings = com.kingzcheung.xime.glide.ExternalGlideEncodings.parse(
                        prefs.getString(com.kingzcheung.xime.glide.ExternalGlideEncodings.KEY, null)),
                    glidePreview = prefs.getBoolean(GLIDE_PREVIEW_KEY, DEFAULT_GLIDE_PREVIEW),
                    t9GlideTyping = prefs.getBoolean("t9_glide_typing", DEFAULT_T9_GLIDE_TYPING),
                ),
                language = LanguageOutputPrefs(
                    englishSentenceCaps = prefs.getBoolean(com.kingzcheung.xime.service.ENGLISH_SENTENCE_CAPS, DEFAULT_ENGLISH_SENTENCE_CAPS),
                    neighborCorrection = prefs.getBoolean(NEIGHBOR_CORRECTION_KEY, DEFAULT_NEIGHBOR_CORRECTION),
                    doublePinyinCorrection = prefs.getBoolean(com.kingzcheung.xime.settings.SpellingPatches.DOUBLE_PINYIN_CORRECTION_KEY, DEFAULT_DOUBLE_PINYIN_CORRECTION),
                    doublePinyinKeyHints = prefs.getBoolean(DOUBLE_PINYIN_KEY_HINTS_KEY, DEFAULT_DOUBLE_PINYIN_KEY_HINTS),
                    doublePinyinKeyHintsWithCorners = prefs.getBoolean(DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS_KEY, DEFAULT_DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS),
                    doublePinyinSemicolonOnShift = prefs.getBoolean(DOUBLE_PINYIN_SEMICOLON_ON_SHIFT_KEY, DEFAULT_DOUBLE_PINYIN_SEMICOLON_ON_SHIFT),
                    doublePinyinAuxCode = com.kingzcheung.xime.settings.SpellingPatches.AuxCode.of(
                        prefs.getString(com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_KEY, null)) != null,
                    mixedInput = prefs.getBoolean(MIXED_INPUT_KEY, DEFAULT_MIXED_INPUT),
                    rareCharacters = prefs.getBoolean(RARE_CHARACTERS_KEY, DEFAULT_RARE_CHARACTERS),
                    japaneseKanji = splitFromRare(prefs, JAPANESE_KANJI_KEY),
                    koreanHanja = splitFromRare(prefs, KOREAN_HANJA_KEY),
                    cantoneseCharacters = splitFromRare(prefs, CANTONESE_CHARACTERS_KEY),
                    traditionalOutput = prefs.getBoolean(TRADITIONAL_OUTPUT_KEY, DEFAULT_TRADITIONAL_OUTPUT),
                    japaneseDirectKana = prefs.getBoolean(SettingsPreferences.KEY_JAPANESE_DIRECT_KANA, SettingsPreferences.DEFAULT_JAPANESE_DIRECT_KANA),
                    japaneseDirectKanaKatakana = prefs.getBoolean(SettingsPreferences.KEY_JAPANESE_DIRECT_KANA_KATAKANA, SettingsPreferences.DEFAULT_JAPANESE_DIRECT_KANA_KATAKANA),
                    datetimeCandidates = prefs.getBoolean(DATETIME_CANDIDATES_KEY, DEFAULT_DATETIME_CANDIDATES),
                    englishAutoSpace = prefs.getBoolean(ENGLISH_AUTO_SPACE_KEY, DEFAULT_ENGLISH_AUTO_SPACE),
                    englishPunctuationSpace = prefs.getBoolean(ENGLISH_PUNCTUATION_SPACE_KEY, DEFAULT_ENGLISH_PUNCTUATION_SPACE),
                    t9TypingCorrection = prefs.getBoolean(T9_TYPING_CORRECTION_KEY, DEFAULT_T9_TYPING_CORRECTION),
                    auxCodeEnabled = com.kingzcheung.xime.service.AuxCodeController.enabled(prefs),
                    auxCodeStroke = com.kingzcheung.xime.service.AuxCodeController.strokeEnabled(prefs),
                    auxCodeTone = com.kingzcheung.xime.service.AuxCodeController.toneEnabled(prefs),
                    auxCodeToneDigits = prefs.getBoolean(com.kingzcheung.xime.service.AuxCodeController.TONE_DIGITS_KEY, DEFAULT_AUX_CODE_TONE_DIGITS),
                    auxCodeDirect = com.kingzcheung.xime.service.AuxCodeController.directEnabled(prefs),
                    auxCodeFullPinyinDirect = prefs.getBoolean(com.kingzcheung.xime.service.AuxCodeController.FULL_PINYIN_AUTO_KEY, DEFAULT_AUX_CODE_FULL_PINYIN_DIRECT),
                    auxCodeSemicolon = com.kingzcheung.xime.service.AuxCodeController.semicolonEnabled(prefs),
                    auxCodeUppercase = prefs.getBoolean(com.kingzcheung.xime.service.AuxCodeController.UPPERCASE_KEY, DEFAULT_AUX_CODE_UPPERCASE),
                    auxCodeShowChip = prefs.getBoolean(com.kingzcheung.xime.service.AuxCodeController.CHIP_KEY, DEFAULT_AUX_CODE_SHOW_CHIP),
                    englishTypoCorrection = englishTypoCorrectionOn(prefs),
                    englishCapitalI = prefs.getBoolean(ENGLISH_CAPITAL_I_KEY, DEFAULT_ENGLISH_CAPITAL_I),
                    emailSuffixes = prefs.getBoolean(EMAIL_SUFFIXES_KEY, DEFAULT_EMAIL_SUFFIXES),
                    addressFieldsEnglish = prefs.getBoolean(ADDRESS_FIELDS_ENGLISH_KEY, DEFAULT_ADDRESS_FIELDS_ENGLISH),
                    candidateEmoji = prefs.getBoolean(CANDIDATE_EMOJI_KEY, DEFAULT_CANDIDATE_EMOJI),
                    candidateEmojiExpanded = prefs.getBoolean(CANDIDATE_EMOJI_EXPANDED_KEY, DEFAULT_CANDIDATE_EMOJI_EXPANDED),
                    symbolNames = prefs.getBoolean(SYMBOL_NAMES_KEY, DEFAULT_SYMBOL_NAMES),
                    chemicalFormulas = prefs.getBoolean(CHEMICAL_FORMULAS_KEY, DEFAULT_CHEMICAL_FORMULAS),
                    greekLetters = prefs.getBoolean(GREEK_LETTERS_KEY, DEFAULT_GREEK_LETTERS),
                    cylmLongAlternative = prefs.getBoolean(CYLM_LONG_ALTERNATIVE_KEY, DEFAULT_CYLM_LONG_ALTERNATIVE),
                ),
                ctrlBindings = com.kingzcheung.xime.keyboard.CtrlShortcuts.parseBindings(
                    prefs.getString(com.kingzcheung.xime.keyboard.CtrlShortcuts.CUSTOM_BINDINGS_PREF_KEY, null)),
                t9CtrlShortcuts = com.kingzcheung.xime.keyboard.CtrlShortcuts.parseT9Overrides(
                    prefs.getString(com.kingzcheung.xime.keyboard.CtrlShortcuts.T9_OVERRIDES_PREF_KEY, null)),
            )
        }
    }

    fun save(context: Context) {
        val settled = settledForSave()
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val baseline = read(context)
        val targetEntries = entriesOf(settled)
        val baselineEntries = entriesOf(baseline)
        val slideKeys = SlideKeyboard.entries.map { it.prefKey }
        val cornerKeys = SlideKeyboard.entries.map { CornerModes.prefKey(it) } +
            listOf(OTHER_PAGES_CORNERS_KEY, LONG_ONLY_BUBBLE_KEY)
        val legacySlidesPresent = LEGACY_SLIDE_KEYS.any { prefs.contains(it) }
        val storedSlideKeysPresent = slideKeys.any { prefs.contains(it) }
        val slideSetsStored = prefs.contains(KeySlides.SETS_KEY)
        val slideSetsFlag = prefs.getBoolean(KeySlides.SETS_KEY, false)
        val editor = prefs.edit()

        // 普通独立键：只写真正不同的项。没存过的键保持没存（以后改默认值才有效），
        // 已存且与目标读值一致的不重写；已存但原值不规范（读时被纠正过）时按目标写回。
        val keys = LinkedHashSet<String>(targetEntries.size + baselineEntries.size)
        keys.addAll(targetEntries.keys)
        keys.addAll(baselineEntries.keys)
        for (key in keys) {
            if (key in slideKeys || key in cornerKeys) continue
            val target = targetEntries[key] ?: continue
            val changed = target != baselineEntries[key]
            if (target === RemovedEntry) {
                if (prefs.contains(key)) editor.remove(key)
                continue
            }
            if (prefs.contains(key)) {
                if (!prefs.storedValueMatches(key, target)) putSaveEntry(editor, key, target)
            } else if (changed) {
                putSaveEntry(editor, key, target)
            }
        }

        // 键上滑动整组写：写了新滑动值就必须同时标记多选存法、清掉旧开关，否则下次读取会互相换算。
        val slideGroupChanged = settled.keySlides != baseline.keySlides ||
            slideKeys.any { targetEntries[it] != baselineEntries[it] } ||
            slideKeys.any { prefs.contains(it) && prefs.getString(it, null) != targetEntries[it] } ||
            legacySlidesPresent ||
            (storedSlideKeysPresent && !slideSetsFlag)
        if (slideGroupChanged) {
            for (key in slideKeys) {
                val value = targetEntries[key] as? String ?: continue
                editor.putString(key, value)
            }
            // 旧全量保存写 SETS_KEY 时必同时写方向键；新装默认公式会因 SETS_KEY 存在而翻转，
            // 所以块组落盘时必须一并固定方向值，保证保存前后方向不变。
            editor.putBoolean(REVERSE_SYMBOL_SWIPE_KEY, settled.reverseSymbolSwipe)
            editor.putBoolean(KeySlides.SETS_KEY, true)
            LEGACY_SLIDE_KEYS.forEach { editor.remove(it) }
        }

        // 角标方式整组写：存了旧结构（滑动已在上面的块组）或迁移输入变化而尚未打迁移标记时，一并把方式和标记固化。
        val hadSlideStorage = legacySlidesPresent || storedSlideKeysPresent || slideSetsStored
        val migrationInputsChanged = settled.symbolInputMode != baseline.symbolInputMode ||
            settled.letterLongPressMenu != baseline.letterLongPressMenu ||
            settled.cornerSymbolInput != baseline.cornerSymbolInput ||
            settled.otherPagesCorners != baseline.otherPagesCorners ||
            settled.longOnlyBubble != baseline.longOnlyBubble ||
            settled.reverseSymbolSwipe != baseline.reverseSymbolSwipe ||
            settled.reverseDeleteSwipe != baseline.reverseDeleteSwipe ||
            settled.keySlides != baseline.keySlides
        val pendingCornerMigration = !prefs.getBoolean(CornerModes.MIGRATED_KEY, false) &&
            (hadSlideStorage || migrationInputsChanged)
        val cornerGroupChanged = settled.cornerSettings.modes != baseline.cornerSettings.modes ||
            cornerKeys.any { targetEntries[it] != baselineEntries[it] } ||
            cornerKeys.any { prefs.contains(it) && !prefs.storedValueMatches(it, targetEntries[it]) } ||
            pendingCornerMigration
        if (cornerGroupChanged) {
            for (key in cornerKeys) {
                val value = targetEntries[key]
                when (value) {
                    null, RemovedEntry -> if (prefs.contains(key)) editor.remove(key)
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                }
            }
            editor.putBoolean(CornerModes.MIGRATED_KEY, true)
        }

        // 两个纯废弃键每次安全清理（删除废弃键不会冻结默认值）。
        if (prefs.contains(LEGACY_ZHUYIN_SIMPLIFIED_KEY)) editor.remove(LEGACY_ZHUYIN_SIMPLIFIED_KEY)
        if (prefs.contains("handwriting_external_engine")) editor.remove("handwriting_external_engine")
        editor.apply()
    }

    /** 结构迁移落盘点：把当前快照连同两套迁移标记完整写一遍。只给迁移场景（按键配置备份导出等）用。 */
    internal fun saveAllForMigration(context: Context) {
        val settled = settledForSave()
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val entries = entriesOf(settled)
        val editor = prefs.edit()
        for ((key, value) in entries) {
            if (value === RemovedEntry) editor.remove(key) else putSaveEntry(editor, key, value)
        }
        editor.putBoolean(KeySlides.SETS_KEY, true)
        editor.putBoolean(CornerModes.MIGRATED_KEY, true)
        LEGACY_SLIDE_KEYS.forEach { editor.remove(it) }
        editor.remove(LEGACY_ZHUYIN_SIMPLIFIED_KEY)
        editor.remove("handwriting_external_engine")
        editor.apply()
    }

    /** 存盘前的目标快照：键盘视图那份恢复成存着的角标字段，旧滑动开关按「新打开的说了算」结算进 [keySlides]。 */
    private fun settledForSave(): KeyboardInputPreferences {
        // 键盘上用的换算结果（[forSlideKeyboard]）只代表当前那一个键盘：滑动开关不拿它的，按存着的选择写。
        // 设置页、新手页、工具栏只改了旧开关的：按「新打开的说了算」换算进 [keySlides]，旧开关再按选择写齐。
        val stored = slideStored
        val base = if (slideView) copy(
            gesture = gesture.copy(
                slideView = false,
                cornerSettings = cornerSettings.copy(cornersOnLongPress = false, vacantSlideTaps = false, slideStored = null),
                symbolInputMode = stored?.symbolInputMode ?: symbolInputMode,
            ),
            appearance = appearance.copy(
                cornerSymbolInput = stored?.cornerSymbolInput ?: cornerSymbolInput,
                letterLongPressMenu = stored?.letterLongPressMenu ?: letterLongPressMenu,
            ),
        ).withLegacyFromSlides() else this
        return base.copy(gesture = base.gesture.copy(keySlides = KeySlides.reconcile(base.keySlides, base.legacySlideFlags, true)))
            .withLegacyFromSlides()
    }

    private fun entriesOf(preferences: KeyboardInputPreferences): LinkedHashMap<String, Any> {
        val collector = SaveEntryCollector()
        collectSaveEntries(preferences, collector)
        return collector.entries
    }

    /** 把一份快照序列化成旧版全量 save() 会写下的全部键值（不含迁移标记与废弃键清理）。 */
    private fun collectSaveEntries(preferences: KeyboardInputPreferences, c: SaveEntryCollector) = with(preferences) {
        SlideKeyboard.entries.forEach { c.putString(it.prefKey, keySlides[it].encode()) }
        c.putString("space_hold_action", spaceHold.name)
        // 「移动光标」是哪个键盘的键上滑动记在 key_slide_*；这里只存长按空格那一层（SPACE / NONE）
        c.putString("cursor_gesture_mode", (if (cursorGesture == CursorGestureMode.KEYBOARD)
            (if (spaceHold == SpaceHoldAction.CURSOR) CursorGestureMode.SPACE else CursorGestureMode.NONE) else cursorGesture).name)
        c.putFloat("cursor_hold_seconds", normalizeCursorHoldSeconds(cursorHoldSeconds))
        c.putFloat("language_key_hold_seconds_v2", normalizeLanguageMenuHoldSeconds(languageMenuHoldSeconds))
        c.putFloat("language_key_hold_seconds", normalizeLanguageMenuHoldSeconds(languageMenuHoldSeconds))
        c.putBoolean(LANGUAGE_KEY_IME_PICKER_KEY, languageKeyImePicker)
        c.putFloat("symbol_key_hold_seconds", normalizeSymbolKeyHoldSeconds(symbolKeyHoldSeconds))
        c.putFloat("t9_candidate_drag_percent", normalizeCandidateDragPercent(candidateDragPercent))
        c.putBoolean(NEIGHBOR_CORRECTION_KEY, neighborCorrection)
        c.putBoolean(com.kingzcheung.xime.service.ZhuyinKeys.ALIGNED_LAYOUT_KEY, zhuyinAligned)
        c.putBoolean(com.kingzcheung.xime.settings.SpellingPatches.DOUBLE_PINYIN_CORRECTION_KEY, doublePinyinCorrection)
        c.putBoolean(DOUBLE_PINYIN_KEY_HINTS_KEY, doublePinyinKeyHints)
        c.putBoolean(DOUBLE_PINYIN_KEY_HINTS_WITH_CORNERS_KEY, doublePinyinKeyHintsWithCorners)
        c.putBoolean(DOUBLE_PINYIN_SEMICOLON_ON_SHIFT_KEY, doublePinyinSemicolonOnShift)
        c.putBoolean(MIXED_INPUT_KEY, mixedInput)
        c.putBoolean(RARE_CHARACTERS_KEY, rareCharacters)
        c.putBoolean(JAPANESE_KANJI_KEY, japaneseKanji)
        c.putBoolean(KOREAN_HANJA_KEY, koreanHanja)
        c.putBoolean(CANTONESE_CHARACTERS_KEY, cantoneseCharacters)
        c.putBoolean(TRADITIONAL_OUTPUT_KEY, traditionalOutput)
        c.putBoolean(DATETIME_CANDIDATES_KEY, datetimeCandidates)
        c.putBoolean(ENGLISH_AUTO_SPACE_KEY, englishAutoSpace)
        c.putBoolean(ENGLISH_PUNCTUATION_SPACE_KEY, englishPunctuationSpace)
        c.putBoolean(T9_TYPING_CORRECTION_KEY, t9TypingCorrection)
        c.putBoolean(ENGLISH_TYPO_CORRECTION_KEY, englishTypoCorrection)
        c.putBoolean(ENGLISH_CAPITAL_I_KEY, englishCapitalI)
        c.putBoolean(BLIND_TYPING_KEY, blindTyping)
        c.putBoolean(EMAIL_SUFFIXES_KEY, emailSuffixes)
        c.putBoolean(ADDRESS_FIELDS_ENGLISH_KEY, addressFieldsEnglish)
        c.putBoolean(CANDIDATE_EMOJI_KEY, candidateEmoji)
        c.putBoolean(CANDIDATE_EMOJI_EXPANDED_KEY, candidateEmojiExpanded)
        c.putBoolean(SYMBOL_NAMES_KEY, symbolNames)
        c.putBoolean(CHEMICAL_FORMULAS_KEY, chemicalFormulas)
        c.putBoolean(GREEK_LETTERS_KEY, greekLetters)
        c.putBoolean(CYLM_LONG_ALTERNATIVE_KEY, cylmLongAlternative)
        c.putFloat("fourteen_letter_swipe_dp", normalizeLetterSwipeDistance(fourteenLetterSwipeDp))
        c.putFloat(SYMBOL_SWIPE_DP_KEY, normalizeSymbolSwipeDistance(symbolSwipeDp))
        c.putString("symbol_input_mode", symbolInputMode.name)
        c.putFloat("symbol_long_press_seconds_v2", normalizeSymbolLongPressSeconds(symbolLongPressSeconds))
        c.putBoolean(LONG_PRESS_SCALES_ALL_KEY, longPressScalesAll)
        c.putBoolean(REVERSE_SYMBOL_SWIPE_KEY, reverseSymbolSwipe)
        c.putBoolean(CLEAR_ALL_WHILE_COMPOSING_KEY, clearAllWhileComposing)
        c.putBoolean(CLEAR_BEFORE_CURSOR_ONLY_KEY, clearBeforeCursorOnly)
        c.putBoolean(SWIPE_DISTANCE_DELETE_KEY, swipeDistanceDelete)
        c.putString(com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.KEY, deleteRepeatSpeed.name)
        c.putBoolean(REVERSE_DELETE_SWIPE_KEY, reverseDeleteSwipe)
        c.putFloat(CLEAR_SWIPE_PERCENT_KEY, normalizeClearSwipePercent(clearSwipePercent))
        c.putBoolean("kana_direction_hints", kanaDirectionHints)
        c.putBoolean("flick_direction_disc_v2", flickDirectionDisc)
        c.putBoolean("flick_direction_disc", flickDirectionDisc)
        c.putBoolean("letter_long_press_menu", letterLongPressMenu)
        c.putBoolean(CORNER_SYMBOL_INPUT_KEY, true)
        c.putBoolean(OTHER_PAGES_CORNERS_KEY, otherPagesCorners)
        c.putBoolean(LONG_ONLY_BUBBLE_KEY, longOnlyBubble)
        SlideKeyboard.entries.forEach { c.putString(CornerModes.prefKey(it), cornerModes[it].name) }
        c.putBoolean(PERSONAL_CHINESE_GLIDE_LEARNING_KEY, personalChineseGlideLearning)
        c.putBoolean(CHINESE_GLIDE_SENTENCE_RERANK_KEY, chineseGlideSentenceRerank)
        c.putBoolean(DELETE_CHINESE_GLIDE_CHARACTER_KEY, deleteChineseGlideCharacter)
        c.putString(com.kingzcheung.xime.glide.ExternalGlideEncodings.KEY,
            com.kingzcheung.xime.glide.ExternalGlideEncodings.format(externalGlideEncodings))
        c.putBoolean(GLIDE_PREVIEW_KEY, glidePreview)
        c.putBoolean(T9_MERGE_ZERO_ENTER_KEY, t9MergeZeroIntoEnter)
        c.putBoolean(STROKE_MERGE_ZERO_ENTER_KEY, strokeMergeZeroIntoEnter)
        c.putBoolean(T9_SPACE_UP_ZERO_KEY, t9SpaceSwipeUpZero)
        c.putBoolean(SPACE_STROKE_FILTER_KEY, spaceStrokeFilter)
        c.putFloat("cursor_step_dp", cursorStepDp.coerceIn(6f, 24f))
        c.putFloat("cursor_swipe_lines", normalizeCursorSwipeLines(cursorSwipeLines))
        c.putBoolean("cursor_step_haptic", cursorStepHaptic)
        c.putBoolean("cursor_step_sound", cursorStepSound)
        c.putBoolean(BOTTOM_LIFT_CURSOR_KEY, bottomLiftCursor)
        c.putBoolean(BOTTOM_LIFT_CURSOR_LONG_PRESS_SELECT_KEY, bottomLiftCursorLongPressSelect)
        c.putBoolean(BOTTOM_LIFT_ACTIONS_KEY, bottomLiftActions)
        c.putString(BOTTOM_LIFT_LEFT_ACTION_KEY, bottomLiftLeftAction.id)
        c.putString(BOTTOM_LIFT_RIGHT_ACTION_KEY, bottomLiftRightAction.id)
        c.putInt(BOTTOM_LIFT_SIDE_PADDING_KEY, normalizeBottomLiftSidePadding(bottomLiftSidePadding))
        c.putBoolean(BOTTOM_LIFT_COMPACT_BOTTOM_ROW_KEY, bottomLiftCompactBottomRow)
        c.putBoolean(VOICE_SWIPE_CANCEL_KEY, voiceSwipeCancel)
        c.putBoolean(EDGE_GESTURE_EXCLUSION_KEY, edgeGestureExclusion)
        c.putFloat("key_text_scale", keyTextScale.coerceIn(0.8f, 1.6f))
        c.putFloat(EMOJI_SIZE_SCALE_KEY, normalizeEmojiSizeScale(emojiSizeScale))
        c.putFloat(CORNER_HINT_OPACITY_KEY, normalizeCornerHintOpacity(cornerHintOpacity))
        c.putBoolean(HIDE_FUNCTION_KEY_HINTS_KEY, hideFunctionKeyHints)
        c.putBoolean(HIDE_CORNER_DISABLES_SWIPE_KEY, hideCornerDisablesSwipe)
        c.putBoolean(SHORTCUT_ACTION_SHOW_ICONS_KEY, shortcutActionShowIcons)
        c.putBoolean(SPACE_NAME_FADE_KEY, spaceNameFade)
        c.putBoolean(UPPERCASE_KEY_LABELS_KEY, uppercaseKeyLabels)
        c.putBoolean(CHINESE_UPPERCASE_KEY_LABELS_KEY, chineseUppercaseKeyLabels)
        c.putFloat("handwriting_pause_seconds_v2", normalizeHandwritingPause(handwritingPauseSeconds))
        c.putFloat("handwriting_pause_seconds", normalizeHandwritingPause(handwritingPauseSeconds))
        c.putBoolean(HANDWRITING_RECOGNIZE_EARLY_KEY, handwritingRecognizeWhileWriting)
        c.putBoolean(PEN_AUTO_HANDWRITING_KEY, penAutoHandwriting)
        c.putBoolean(STYLUS_FIELD_HANDWRITING_KEY, stylusFieldHandwriting)
        c.putBoolean(PEN_KEYBOARD_INK_KEY, penKeyboardInk)
        c.putBoolean(STROKE_INPUT_KEY, strokeInput)
        c.putBoolean(KEYBOARD_HANDWRITING_QUICK_CORNER_KEY, keyboardHandwritingQuickCorner)
        c.putBoolean(HANDWRITING_INK_FADE_KEY, handwritingInkFade)
        c.putString(HANDWRITING_INK_STYLE_KEY, handwritingInkStyle.name)
        c.putFloat(HANDWRITING_INK_WIDTH_KEY, normalizeHandwritingInkWidth(handwritingInkWidth))
        c.putString("handwriting_formula_delimiter", formulaDelimiter.name)
        c.putString("fixed_symbols", fixedSymbols)
        c.putString("qwerty_stagger_mode", qwertyStagger.name)
        c.putFloat("qwerty_stagger_custom", qwertyStaggerCustom.coerceIn(QWERTY_STAGGER_MIN, QWERTY_STAGGER_MAX))
        c.putBoolean(QWERTY_SEMICOLON_KEY, qwertySemicolonKey)
        c.putString(com.kingzcheung.xime.settings.EnglishLongPress.PREF_KEY,
            com.kingzcheung.xime.settings.EnglishLongPress.encode(englishLongPress))
        c.putBoolean("bottom_punctuation_swipe_up_v3", bottomPunctuationSwipeUp)
        c.putBoolean(SWAP_MODE_KEYS_KEY, swapModeKeys)
        c.putBoolean(com.kingzcheung.xime.service.ENGLISH_SENTENCE_CAPS, englishSentenceCaps)
        c.putBoolean("qwerty_comma_key", qwertyCommaKey)
        c.putBoolean("qwerty_period_key_v2", qwertyPeriodKey)
        c.putBoolean("syllable_split_key", syllableSplitKey)
        c.putBoolean("shift_syllable_split", shiftSyllableSplit)
        c.putBoolean(SHIFT_TAP_LOCKS_KEY, shiftTapLocks)
        c.putString(JAPANESE_LONG_VOWEL_KEY, japaneseLongVowelKey.name)
        c.putString(com.kingzcheung.xime.keyboard.CtrlShortcuts.CUSTOM_BINDINGS_PREF_KEY,
            com.kingzcheung.xime.keyboard.CtrlShortcuts.encodeBindings(ctrlBindings))
        c.putString(com.kingzcheung.xime.keyboard.CtrlShortcuts.T9_OVERRIDES_PREF_KEY,
            com.kingzcheung.xime.keyboard.CtrlShortcuts.encodeT9Overrides(t9CtrlShortcuts))
        c.putBoolean("qwerty_period_key", qwertyPeriodKey)
        // 跟随主题（null）存成没有这个键，读回来还是 null。
        val inkColor = handwritingInkColor
        if (inkColor == null) c.remove(HANDWRITING_INK_COLOR_KEY) else c.putLong(HANDWRITING_INK_COLOR_KEY, inkColor)
        // 数字行槽位配置：没有自定义时不留键，重置清键后不会被下次保存写回旧内容。
        if (numberRowSlotConfigs.isEmpty()) c.remove(com.kingzcheung.xime.settings.NumberRowBindings.PREF_KEY)
        else c.putString(com.kingzcheung.xime.settings.NumberRowBindings.PREF_KEY,
            com.kingzcheung.xime.settings.NumberRowBindings.encodeConfigs(numberRowSlotConfigs))
    }

    /** 某个固定栏的自定义内容；该栏未单独设置时沿用旧的共用列表，都没有则为 null（用默认）。 */
    fun symbolsFor(target: SideSymbolTarget): List<String>? =
        SideSymbolTarget.parse(sideSymbols[target.key]) ?: symbols()?.takeIf { target.usesLegacyList }

    /** 数字行上的键，从左到右；没在「按键符号 → 数字行」里改过就是 1-0。 */
    fun numberRowKeys(): List<String> = SideSymbolTarget.NUMBER_ROW.resolve(symbolsFor(SideSymbolTarget.NUMBER_ROW))

    fun symbols(): List<String>? = fixedSymbols.lines().map { it.trim() }
        .filter { it.isNotEmpty() }.distinct().takeIf { it.isNotEmpty() }
}

/** 收集器里表示「这个键要删掉」的哨兵，区分于键不在 map 里。 */
private object RemovedEntry

/** 与 SharedPreferences.Editor 同名方法的写入收集器：供差值比较和全量迁移写盘共用。 */
private class SaveEntryCollector {
    val entries = LinkedHashMap<String, Any>()
    fun putBoolean(key: String, value: Boolean) { entries[key] = value }
    fun putString(key: String, value: String) { entries[key] = value }
    fun putInt(key: String, value: Int) { entries[key] = value }
    fun putFloat(key: String, value: Float) { entries[key] = value }
    fun putLong(key: String, value: Long) { entries[key] = value }
    fun remove(key: String) { entries[key] = RemovedEntry }
}

private fun putSaveEntry(editor: SharedPreferences.Editor, key: String, value: Any) {
    when (value) {
        is Boolean -> editor.putBoolean(key, value)
        is String -> editor.putString(key, value)
        is Int -> editor.putInt(key, value)
        is Float -> editor.putFloat(key, value)
        is Long -> editor.putLong(key, value)
        else -> error("不支持的偏好值类型：$key=${value::class}")
    }
}

/** 存储里已存在该键时，原值（不做读时规范化）是否已与目标值相同。 */
private fun SharedPreferences.storedValueMatches(key: String, expected: Any?): Boolean = runCatching {
    when (expected) {
        is Boolean -> getBoolean(key, !expected) == expected
        is String -> getString(key, null) == expected
        is Int -> {
            val probe = if (expected == Int.MAX_VALUE) Int.MIN_VALUE else expected + 1
            getInt(key, probe) == expected
        }
        is Long -> {
            val probe = if (expected == Long.MAX_VALUE) Long.MIN_VALUE else expected + 1L
            getLong(key, probe) == expected
        }
        is Float -> getFloat(key, Float.NaN) == expected
        else -> false
    }
}.getOrDefault(false)

/**
 * 兼容上游单项复制的写法：主类已按用途拆成七个分组（见 [KeyboardInputPreferences]），
 * 分组内用分组自己的 copy；这里把上游各处按单个设置项 copy 的调用转发到所在分组。
 */
@Suppress("EXTENSION_SHADOWED_BY_MEMBER")
fun KeyboardInputPreferences.copy(
    keySlides: KeySlides = this.keySlides,
    cornerSymbolInput: Boolean = this.cornerSymbolInput,
    cornerSettings: CornerSettings = this.cornerSettings,
    reverseDeleteSwipe: Boolean = this.reverseDeleteSwipe,
    spaceHold: SpaceHoldAction = this.spaceHold,
    glideTyping: Boolean = this.glideTyping,
    chineseGlideTyping: Boolean = this.chineseGlideTyping,
    t9GlideTyping: Boolean = this.t9GlideTyping,
    t9FlickLetters: Boolean = this.t9FlickLetters,
    fourteenLetterSwipe: Boolean = this.fourteenLetterSwipe,
    strokeAssistSlide: Boolean = this.strokeAssistSlide,
    keyboardHandwriting: Boolean = this.keyboardHandwriting,
    keyboardHandwritingQuickCorner: Boolean = this.keyboardHandwritingQuickCorner,
    cursorGesture: CursorGestureMode = this.cursorGesture,
    keySlideMode: KeySlideMode? = this.keySlideMode,
    symbolInputMode: SymbolInputMode = this.symbolInputMode,
    letterLongPressMenu: Boolean = this.letterLongPressMenu,
    reverseSymbolSwipe: Boolean = this.reverseSymbolSwipe,
    symbolLongPressSeconds: Float = this.symbolLongPressSeconds,
    longPressScalesAll: Boolean = this.longPressScalesAll,
    symbolSwipeDp: Float = this.symbolSwipeDp,
    fourteenLetterSwipeDp: Float = this.fourteenLetterSwipeDp,
    slideView: Boolean = this.slideView,
    keyTextScale: Float = this.keyTextScale,
    spaceNameFade: Boolean = this.spaceNameFade,
    englishLongPress: Set<com.kingzcheung.xime.settings.EnglishLongPressGroup> = this.englishLongPress,
    clearBeforeCursorOnly: Boolean = this.clearBeforeCursorOnly,
    doublePinyinKeyHints: Boolean = this.doublePinyinKeyHints,
): KeyboardInputPreferences = copy(
    gesture = gesture.copy(
        keySlides = keySlides,
        cornerSettings = cornerSettings,
        spaceHold = spaceHold,
        t9FlickLetters = t9FlickLetters,
        fourteenLetterSwipe = fourteenLetterSwipe,
        strokeAssistSlide = strokeAssistSlide,
        cursorGesture = cursorGesture,
        keySlideMode = keySlideMode,
        symbolInputMode = symbolInputMode,
        reverseSymbolSwipe = reverseSymbolSwipe,
        symbolLongPressSeconds = symbolLongPressSeconds,
        longPressScalesAll = longPressScalesAll,
        symbolSwipeDp = symbolSwipeDp,
        fourteenLetterSwipeDp = fourteenLetterSwipeDp,
        slideView = slideView,
    ),
    deleteKey = deleteKey.copy(
        reverseDeleteSwipe = reverseDeleteSwipe,
        clearBeforeCursorOnly = clearBeforeCursorOnly,
    ),
    appearance = appearance.copy(
        cornerSymbolInput = cornerSymbolInput,
        letterLongPressMenu = letterLongPressMenu,
        keyTextScale = keyTextScale,
        spaceNameFade = spaceNameFade,
    ),
    layout = layout.copy(
        englishLongPress = englishLongPress,
    ),
    handwriting = handwriting.copy(
        keyboardHandwriting = keyboardHandwriting,
        keyboardHandwritingQuickCorner = keyboardHandwritingQuickCorner,
    ),
    glide = glide.copy(
        glideTyping = glideTyping,
        chineseGlideTyping = chineseGlideTyping,
        t9GlideTyping = t9GlideTyping,
    ),
    language = language.copy(
        doublePinyinKeyHints = doublePinyinKeyHints,
    ),
)

data class KeyboardInputActions(
    val englishLetters: Boolean = false,
    val onLetterSwipeAction: ((String) -> Unit)? = null,
    val onCursorMove: ((Int) -> Unit)? = null,
    val onCursorMoveVertical: ((Int) -> Unit)? = null,
    val onCursorModeChange: ((Boolean) -> Unit)? = null,
    val onVoiceModeChange: ((Boolean) -> Unit)? = null,
    val onVoiceToggle: (() -> Unit)? = null,
    /** 按住空格说话松手：还在听写就结束并上屏，没开起来就什么都不做（不能像 [onVoiceToggle] 那样反过来开麦）。 */
    val onVoiceHoldEnd: (() -> Unit)? = null,
    /** 按住空格说话上滑后松手：停麦，这次说的字全部撤掉，什么都不上屏。 */
    val onVoiceHoldCancel: (() -> Unit)? = null,
    val isSttEnabled: Boolean = false,
    val schemas: List<SchemaInfo> = emptyList(),
    val currentInputModeId: String = "",
    val fieldNativeModeId: String? = null,
    val onSwitchSchema: ((String) -> Unit)? = null,
    val onCommitText: ((String) -> Unit)? = null,
    /** 按一下键的反馈（音效 + 触感，尊重设置）：键盘自己的动作（如长按气泡打开编辑）要像按键一样响一下时用。 */
    val onKeyFeedbackEffect: ((String) -> Unit)? = null,
    val isVoiceMode: Boolean = false,
    val voiceSticky: Boolean = false,
    val onCommitExactText: ((String) -> Unit)? = null,
    /** 数字行绑定的工具栏 / 插件功能（按 [com.kingzcheung.xime.keyboard.ToolbarButton.id]）；走当前键盘的工具栏动作。 */
    val onToolbarAction: ((String) -> Unit)? = null,
    /** 数字行绑定的「启动应用」。 */
    val onLaunchApp: ((String, String) -> Unit)? = null,
)

val LocalKeyboardInputPreferences = staticCompositionLocalOf { KeyboardInputPreferences() }
/** Transient resize material draft; never writes user settings until the resize is confirmed. */
internal val LocalFrostedGlassPreview = compositionLocalOf<com.kingzcheung.xime.settings.FrostedGlassProfiles?> { null }
val LocalKeyboardInputActions = staticCompositionLocalOf { KeyboardInputActions() }

@Composable
fun rememberKeyboardInputPreferences(isDark: Boolean? = null): KeyboardInputPreferences {
    val context = LocalContext.current
    val systemAppearance = LocalConfiguration.current.uiMode
    fun readSettings() = KeyboardInputPreferences.read(context, isDark ?: FrostedGlassPreferences.isDark(context))
    var settings by remember(context, isDark, systemAppearance) { mutableStateOf(readSettings()) }
    DisposableEffect(context, isDark, systemAppearance) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val relevantKeys = KeyboardInputPreferences.watchedKeys
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in relevantKeys) settings = readSettings()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val preview = LocalFrostedGlassPreview.current
    return if (preview != null) {
        val dark = isDark ?: FrostedGlassPreferences.isDark(context)
        settings.copy(appearance = settings.appearance.copy(frostedGlass = preview.forAppearance(dark)
            .legibleForTheme(SettingsPreferences.getKeyboardTheme(context), dark)))
    } else settings
}
