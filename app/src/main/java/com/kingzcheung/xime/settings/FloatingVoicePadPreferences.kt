package com.kingzcheung.xime.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** 悬浮语音小键盘的两种形态。 */
enum class FloatingVoicePadStyle(val id: String, val label: String, val description: String) {
    BAR("bar", "悬浮语音条", "包含删除键、按住说话大键、发送键与常用语，上手零门槛"),
    ORB("orb", "单钮语音球", "极简一颗圆钮加底部小把手，支持按住说话与四向自定义滑动"),
    ;

    companion object {
        fun fromId(id: String?): FloatingVoicePadStyle =
            entries.firstOrNull { it.id == id } ?: BAR
    }
}

/** 单钮语音球的四个滑动方向。 */
enum class FloatingVoiceOrbDirection(val id: String, val label: String) {
    LEFT("left", "左滑"),
    UP("up", "上滑"),
    DOWN("down", "下滑"),
    RIGHT("right", "右滑"),
    ;

    companion object {
        fun fromId(id: String?): FloatingVoiceOrbDirection? =
            entries.firstOrNull { it.id == id }
    }
}

/** 单钮语音球四向滑动可绑定的动作。 */
enum class FloatingVoiceOrbAction(
    val id: String,
    val label: String,
    val shortLabel: String,
    /** 单钮球四边微型提示字（单字），为空表示不显示。 */
    val microHint: String,
) {
    NONE("none", "关闭", "", ""),
    DELETE("delete", "删除（支持滑动连删）", "删除", "删"),
    CLEAR_ALL("clear_all", "清空输入", "清空", "清"),
    UNDO_CLEAR("undo_clear", "撤回", "撤回", "撤"),
    SEND("send", "发送", "发送", "发"),
    ENTER("enter", "回车", "回车", "回"),
    NEWLINE("newline", "换行", "换行", "换"),
    SPACE("space", "空格", "空格", "空"),
    CUSTOM_TEXT("custom_text", "自定义输入", "自定义", "字"),
    EXPAND_BAR("expand_bar", "展开语音条", "展开", "展"),
    SWITCH_KEYBOARD("switch_keyboard", "切回完整键盘", "键盘", "键"),
    PHRASES("phrases", "常用语", "常用语", "语"),
    LOCK_TOUCH("lock_touch", "防误触锁定 / 解除", "锁定", "锁"),
    LOCK_VOICE("lock_voice", "连续语音锁定 / 解除", "锁麦", "麦"),
    HIDE_KEYBOARD("hide_keyboard", "收起键盘", "收起", "收"),
    ;

    companion object {
        fun fromId(id: String?, fallback: FloatingVoiceOrbAction): FloatingVoiceOrbAction =
            entries.firstOrNull { it.id == id } ?: fallback
    }
}

/** 语音条右侧发送/换行键的触发方式。 */
enum class FloatingVoiceBarEnterTrigger(val id: String, val label: String) {
    TAP("tap", "点按"),
    SWIPE_UP("up", "上滑"),
    SWIPE_DOWN("down", "下滑"),
    ;
}

/** 语音条右侧发送/换行键可绑定的动作。 */
enum class FloatingVoiceBarEnterAction(
    val id: String,
    val label: String,
    val shortLabel: String,
    val microHint: String,
) {
    NONE("none", "关闭", "", ""),
    ENTER("enter", "回车", "回车", "回"),
    FORCE_SEND("force_send", "发送", "发送", "发"),
    NEWLINE("newline", "换行", "换行", "换"),
    SPACE("space", "空格", "空格", "空"),
    CLEAR_ALL("clear_all", "清空输入", "清空", "清"),
    UNDO_CLEAR("undo_clear", "撤回", "撤回", "撤"),
    LOCK_VOICE("lock_voice", "连续语音锁定 / 解除", "锁麦", "麦"),
    CUSTOM_TEXT("custom_text", "自定义输入", "自定义", "字"),
    ;

    companion object {
        val TAP_OPTIONS: List<FloatingVoiceBarEnterAction> = listOf(ENTER, FORCE_SEND, NEWLINE, SPACE, CLEAR_ALL, UNDO_CLEAR, LOCK_VOICE, CUSTOM_TEXT)
        val SWIPE_OPTIONS: List<FloatingVoiceBarEnterAction> = listOf(NONE, ENTER, FORCE_SEND, NEWLINE, SPACE, CLEAR_ALL, UNDO_CLEAR, LOCK_VOICE, CUSTOM_TEXT)

        fun fromId(id: String?, fallback: FloatingVoiceBarEnterAction): FloatingVoiceBarEnterAction = when (id) {
            "send" -> ENTER // 兼容旧版「发送 / 回车」：原逻辑即普通回车，不破坏老配置
            else -> entries.firstOrNull { it.id == id } ?: fallback
        }
    }
}

/** 悬浮语音小键盘在屏幕内的比例坐标（0..1），横竖屏独立保存，与普通悬浮键盘完全隔离。 */
data class FloatingVoicePadPosition(
    val xFraction: Float,
    val yFraction: Float,
)

/** 悬浮语音窗单个槽位（语音条卡片背景 / 删除键 / 语音键 / 发送键）的独立皮肤配置；留空项自动继承主键盘皮肤。 */
data class VoicePadSlotSkin(
    val bgArgb: Int? = null,
    val fgArgb: Int? = null,
    val imageFile: String? = null,
    val imageCrop: StudioImageCropTransform? = null,
    val imageAlpha: Float = 1f,
) {
    val isEmpty: Boolean
        get() = bgArgb == null && fgArgb == null && imageFile.isNullOrBlank()
}

private const val DEFAULT_FV_RELEASE_AUTO_SEND = false
private const val DEFAULT_FV_HOLD_SWIPE_SEND_CANCEL = false
private const val DEFAULT_FV_HOLD_SWIPE_REVERSE = false
private const val DEFAULT_FV_ORB_HIDE_OUTLINE = false
private const val DEFAULT_FV_ORB_IDLE_DIM = false
private const val DEFAULT_FV_SWIPE_LEFT_ENABLED = true
private const val DEFAULT_FV_SWIPE_UP_ENABLED = true
private const val DEFAULT_FV_SWIPE_DOWN_ENABLED = true
private const val DEFAULT_FV_SWIPE_RIGHT_ENABLED = true

data class FloatingVoicePadConfig(
    val style: FloatingVoicePadStyle = FloatingVoicePadStyle.BAR,
    val releaseAutoSend: Boolean = DEFAULT_FV_RELEASE_AUTO_SEND,
    /** 按住说话时上滑发送、下滑取消（与 [releaseAutoSend] 互斥）。 */
    val holdSwipeSendCancel: Boolean = DEFAULT_FV_HOLD_SWIPE_SEND_CANCEL,
    /** 反转长按上下滑方向：关闭为上滑发送/下滑取消，开启为下滑发送/上滑取消。 */
    val holdSwipeReverse: Boolean = DEFAULT_FV_HOLD_SWIPE_REVERSE,
    /** 语音悬浮窗透明度（语音条与单钮球统一继承，0.35..1.0）。 */
    val opacity: Float = DEFAULT_OPACITY,
    /** 语音条卡片宽度（dp）。 */
    val barWidthDp: Float = DEFAULT_BAR_WIDTH_DP,
    /** 语音条卡片高度（dp）。 */
    val barHeightDp: Float = DEFAULT_BAR_HEIGHT_DP,
    /** 单钮语音球直径（dp）。 */
    val orbSizeDp: Float = DEFAULT_ORB_SIZE_DP,
    /** 悬浮窗快捷弹窗上次停留标签：0=剪贴板，1=常用语。 */
    val lastPopupTab: Int = 0,
    /** 语音条整体卡片与顶栏独立皮肤（空字段自动继承主键盘皮肤）。 */
    val barCardSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    /** 语音条删除键独立皮肤。 */
    val barDeleteSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    /** 语音条语音键独立皮肤。 */
    val barMicSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    /** 语音条发送键独立皮肤。 */
    val barSendSkin: VoicePadSlotSkin = VoicePadSlotSkin(),
    /** 语音条外框独立圆角（dp，null 为默认 15dp）。 */
    val barCornerRadiusDp: Float? = null,
    /** 语音条三颗按钮独立圆角（dp，null 自动跟随全局按键圆角）。 */
    val barKeyCornerRadiusDp: Float? = null,
    /** 单钮语音球自定义贴图/动图文件名（存储在 StudioSkinImageManager 目录）。 */
    val orbSkinImageFile: String? = null,
    val orbSkinImageCrop: StudioImageCropTransform? = null,
    val orbSkinImageAlpha: Float = 1f,
    /** 单钮语音球自定义背景色与前景图标/角标色（ARGB）。 */
    val orbSkinBgArgb: Int? = null,
    val orbSkinFgArgb: Int? = null,
    /** 单钮语音球不显示外圈轮廓描边。 */
    val orbHideOutline: Boolean = DEFAULT_FV_ORB_HIDE_OUTLINE,
    /** 单钮语音球闲置隐藏把手时同步自动半透明（降至 20%），触碰立即恢复。 */
    val orbIdleDim: Boolean = DEFAULT_FV_ORB_IDLE_DIM,
    val swipeLeftEnabled: Boolean = DEFAULT_FV_SWIPE_LEFT_ENABLED,
    val swipeLeftAction: FloatingVoiceOrbAction = FloatingVoiceOrbAction.DELETE,
    val swipeLeftCustomText: String = "",
    val swipeUpEnabled: Boolean = DEFAULT_FV_SWIPE_UP_ENABLED,
    val swipeUpAction: FloatingVoiceOrbAction = FloatingVoiceOrbAction.CLEAR_ALL,
    val swipeUpCustomText: String = "",
    val swipeDownEnabled: Boolean = DEFAULT_FV_SWIPE_DOWN_ENABLED,
    val swipeDownAction: FloatingVoiceOrbAction = FloatingVoiceOrbAction.LOCK_TOUCH,
    val swipeDownCustomText: String = "",
    val swipeRightEnabled: Boolean = DEFAULT_FV_SWIPE_RIGHT_ENABLED,
    val swipeRightAction: FloatingVoiceOrbAction = FloatingVoiceOrbAction.EXPAND_BAR,
    val swipeRightCustomText: String = "",
    /** 语音条右侧发送/换行键的点按与上下滑自定义动作与文本。 */
    val barEnterTapAction: FloatingVoiceBarEnterAction = FloatingVoiceBarEnterAction.ENTER,
    val barEnterTapCustomText: String = "",
    val barEnterUpAction: FloatingVoiceBarEnterAction = FloatingVoiceBarEnterAction.NONE,
    val barEnterUpCustomText: String = "",
    val barEnterDownAction: FloatingVoiceBarEnterAction = FloatingVoiceBarEnterAction.NONE,
    val barEnterDownCustomText: String = "",
) {
    companion object {
        const val MIN_OPACITY = 0.35f
        const val MAX_OPACITY = 1.0f
        const val DEFAULT_OPACITY = 0.94f
        const val ORB_IDLE_DIM_OPACITY = 0.20f

        const val MIN_BAR_WIDTH_DP = 220f
        const val MAX_BAR_WIDTH_DP = 360f
        const val DEFAULT_BAR_WIDTH_DP = 248f

        const val MIN_BAR_HEIGHT_DP = 96f
        const val MAX_BAR_HEIGHT_DP = 158f
        const val DEFAULT_BAR_HEIGHT_DP = 104f

        const val MIN_ORB_SIZE_DP = 48f
        const val MAX_ORB_SIZE_DP = 192f
        const val DEFAULT_ORB_SIZE_DP = 64f

        /** 格式化自定义输入文本提示：保留纯空白（如空格），避免被 trim 误判为未设内容。 */
        fun formatCustomTextPreview(raw: String, maxChars: Int = 8, emptyFallback: String = "未设内容"): String = when {
            raw.isEmpty() -> emptyFallback
            raw.isBlank() -> if (raw.length == 1) "空格" else "空格×${raw.length}"
            else -> raw.trim().take(maxChars)
        }

        fun formatCustomTextMicroHint(raw: String, maxChars: Int = 2, emptyFallback: String = "字"): String = when {
            raw.isEmpty() -> emptyFallback
            raw.isBlank() -> "空"
            else -> raw.trim().take(maxChars)
        }
    }

    val hasCustomOrbSkin: Boolean
        get() = !orbSkinImageFile.isNullOrBlank() || orbSkinBgArgb != null || orbSkinFgArgb != null

    val hasCustomBarSkin: Boolean
        get() = !barCardSkin.isEmpty || !barDeleteSkin.isEmpty || !barMicSkin.isEmpty ||
            !barSendSkin.isEmpty || barCornerRadiusDp != null || barKeyCornerRadiusDp != null

    fun referencedSkinFiles(): Set<String> = linkedSetOf<String>().apply {
        orbSkinImageFile?.takeIf { it.isNotBlank() }?.let(::add)
        barCardSkin.imageFile?.takeIf { it.isNotBlank() }?.let(::add)
        barDeleteSkin.imageFile?.takeIf { it.isNotBlank() }?.let(::add)
        barMicSkin.imageFile?.takeIf { it.isNotBlank() }?.let(::add)
        barSendSkin.imageFile?.takeIf { it.isNotBlank() }?.let(::add)
    }

    fun clearBarSkin(): FloatingVoicePadConfig = copy(
        barCardSkin = VoicePadSlotSkin(),
        barDeleteSkin = VoicePadSlotSkin(),
        barMicSkin = VoicePadSlotSkin(),
        barSendSkin = VoicePadSlotSkin(),
        barCornerRadiusDp = null,
        barKeyCornerRadiusDp = null,
    )

    /** 开启「松手自动发送」时自动关闭互斥的「长按上下滑发送/取消」，返回更新后的配置与互斥提醒文案。 */
    fun withReleaseAutoSend(enabled: Boolean): Pair<FloatingVoicePadConfig, String?> {
        if (enabled && holdSwipeSendCancel) {
            return copy(releaseAutoSend = true, holdSwipeSendCancel = false) to
                "已自动关闭「长按上下滑发送 / 取消」（两者互斥）"
        }
        return copy(releaseAutoSend = enabled) to null
    }

    /** 开启「长按上下滑发送/取消」时自动关闭互斥的「松手自动发送」，返回更新后的配置与互斥提醒文案。 */
    fun withHoldSwipeSendCancel(enabled: Boolean): Pair<FloatingVoicePadConfig, String?> {
        if (enabled && releaseAutoSend) {
            return copy(holdSwipeSendCancel = true, releaseAutoSend = false) to
                "已自动关闭「按住说话松手自动发送」（两者互斥）"
        }
        return copy(holdSwipeSendCancel = enabled) to null
    }

    fun isEnabled(direction: FloatingVoiceOrbDirection): Boolean = when (direction) {
        FloatingVoiceOrbDirection.LEFT -> swipeLeftEnabled
        FloatingVoiceOrbDirection.UP -> swipeUpEnabled
        FloatingVoiceOrbDirection.DOWN -> swipeDownEnabled
        FloatingVoiceOrbDirection.RIGHT -> swipeRightEnabled
    }

    fun rawAction(direction: FloatingVoiceOrbDirection): FloatingVoiceOrbAction = when (direction) {
        FloatingVoiceOrbDirection.LEFT -> swipeLeftAction
        FloatingVoiceOrbDirection.UP -> swipeUpAction
        FloatingVoiceOrbDirection.DOWN -> swipeDownAction
        FloatingVoiceOrbDirection.RIGHT -> swipeRightAction
    }

    fun effectiveAction(direction: FloatingVoiceOrbDirection): FloatingVoiceOrbAction =
        if (isEnabled(direction)) rawAction(direction) else FloatingVoiceOrbAction.NONE

    fun withDirectionEnabled(direction: FloatingVoiceOrbDirection, enabled: Boolean): FloatingVoicePadConfig = when (direction) {
        FloatingVoiceOrbDirection.LEFT -> copy(swipeLeftEnabled = enabled)
        FloatingVoiceOrbDirection.UP -> copy(swipeUpEnabled = enabled)
        FloatingVoiceOrbDirection.DOWN -> copy(swipeDownEnabled = enabled)
        FloatingVoiceOrbDirection.RIGHT -> copy(swipeRightEnabled = enabled)
    }

    fun withDirectionAction(direction: FloatingVoiceOrbDirection, action: FloatingVoiceOrbAction): FloatingVoicePadConfig = when (direction) {
        FloatingVoiceOrbDirection.LEFT -> copy(swipeLeftAction = action, swipeLeftEnabled = action != FloatingVoiceOrbAction.NONE)
        FloatingVoiceOrbDirection.UP -> copy(swipeUpAction = action, swipeUpEnabled = action != FloatingVoiceOrbAction.NONE)
        FloatingVoiceOrbDirection.DOWN -> copy(swipeDownAction = action, swipeDownEnabled = action != FloatingVoiceOrbAction.NONE)
        FloatingVoiceOrbDirection.RIGHT -> copy(swipeRightAction = action, swipeRightEnabled = action != FloatingVoiceOrbAction.NONE)
    }

    fun customText(direction: FloatingVoiceOrbDirection): String = when (direction) {
        FloatingVoiceOrbDirection.LEFT -> swipeLeftCustomText
        FloatingVoiceOrbDirection.UP -> swipeUpCustomText
        FloatingVoiceOrbDirection.DOWN -> swipeDownCustomText
        FloatingVoiceOrbDirection.RIGHT -> swipeRightCustomText
    }

    fun withDirectionCustomText(direction: FloatingVoiceOrbDirection, text: String): FloatingVoicePadConfig = when (direction) {
        FloatingVoiceOrbDirection.LEFT -> copy(swipeLeftCustomText = text)
        FloatingVoiceOrbDirection.UP -> copy(swipeUpCustomText = text)
        FloatingVoiceOrbDirection.DOWN -> copy(swipeDownCustomText = text)
        FloatingVoiceOrbDirection.RIGHT -> copy(swipeRightCustomText = text)
    }

    fun barEnterAction(trigger: FloatingVoiceBarEnterTrigger): FloatingVoiceBarEnterAction = when (trigger) {
        FloatingVoiceBarEnterTrigger.TAP -> barEnterTapAction
        FloatingVoiceBarEnterTrigger.SWIPE_UP -> barEnterUpAction
        FloatingVoiceBarEnterTrigger.SWIPE_DOWN -> barEnterDownAction
    }

    fun barEnterCustomText(trigger: FloatingVoiceBarEnterTrigger): String = when (trigger) {
        FloatingVoiceBarEnterTrigger.TAP -> barEnterTapCustomText
        FloatingVoiceBarEnterTrigger.SWIPE_UP -> barEnterUpCustomText
        FloatingVoiceBarEnterTrigger.SWIPE_DOWN -> barEnterDownCustomText
    }

    fun withBarEnterAction(trigger: FloatingVoiceBarEnterTrigger, action: FloatingVoiceBarEnterAction): FloatingVoicePadConfig = when (trigger) {
        FloatingVoiceBarEnterTrigger.TAP -> copy(barEnterTapAction = if (action == FloatingVoiceBarEnterAction.NONE) FloatingVoiceBarEnterAction.ENTER else action)
        FloatingVoiceBarEnterTrigger.SWIPE_UP -> copy(barEnterUpAction = action)
        FloatingVoiceBarEnterTrigger.SWIPE_DOWN -> copy(barEnterDownAction = action)
    }

    fun withBarEnterCustomText(trigger: FloatingVoiceBarEnterTrigger, text: String): FloatingVoicePadConfig = when (trigger) {
        FloatingVoiceBarEnterTrigger.TAP -> copy(barEnterTapCustomText = text)
        FloatingVoiceBarEnterTrigger.SWIPE_UP -> copy(barEnterUpCustomText = text)
        FloatingVoiceBarEnterTrigger.SWIPE_DOWN -> copy(barEnterDownCustomText = text)
    }

    fun resetBarEnterDefaults(): FloatingVoicePadConfig = copy(
        barEnterTapAction = FloatingVoiceBarEnterAction.ENTER,
        barEnterTapCustomText = "",
        barEnterUpAction = FloatingVoiceBarEnterAction.NONE,
        barEnterUpCustomText = "",
        barEnterDownAction = FloatingVoiceBarEnterAction.NONE,
        barEnterDownCustomText = "",
    )

    /** 找出绑定了「防误触锁定 / 解除」的方向集合；供锁定状态下放行解锁手势。 */
    fun lockTouchDirections(): Set<FloatingVoiceOrbDirection> =
        FloatingVoiceOrbDirection.entries.filterTo(linkedSetOf()) {
            effectiveAction(it) == FloatingVoiceOrbAction.LOCK_TOUCH
        }

    fun resetDefaultSwipes(): FloatingVoicePadConfig = copy(
        swipeLeftEnabled = true,
        swipeLeftAction = FloatingVoiceOrbAction.DELETE,
        swipeUpEnabled = true,
        swipeUpAction = FloatingVoiceOrbAction.CLEAR_ALL,
        swipeDownEnabled = true,
        swipeDownAction = FloatingVoiceOrbAction.LOCK_TOUCH,
        swipeRightEnabled = true,
        swipeRightAction = FloatingVoiceOrbAction.EXPAND_BAR,
    )

    fun resetSize(): FloatingVoicePadConfig = copy(
        barWidthDp = DEFAULT_BAR_WIDTH_DP,
        barHeightDp = DEFAULT_BAR_HEIGHT_DP,
        orbSizeDp = DEFAULT_ORB_SIZE_DP,
    )

    fun clearOrbSkin(): FloatingVoicePadConfig = copy(
        orbSkinImageFile = null,
        orbSkinImageCrop = null,
        orbSkinImageAlpha = 1f,
        orbSkinBgArgb = null,
        orbSkinFgArgb = null,
    )
}

object FloatingVoicePadPreferences {
    private const val KEY_STYLE = "floating_voice_pad_style"
    /** 旧版横屏单独存的形态（只在面板横屏里切过才会写入）：现在横竖屏与设置页统一用 [KEY_STYLE]，保存时顺手清掉遗留值。 */
    private const val LEGACY_KEY_STYLE_LANDSCAPE = "floating_voice_pad_style_landscape"
    private const val KEY_ACTIVE_PORTRAIT = "floating_voice_pad_active_portrait"
    private const val KEY_ACTIVE_LANDSCAPE = "floating_voice_pad_active_landscape"
    private const val KEY_RELEASE_AUTO_SEND = "floating_voice_pad_release_auto_send"
    private const val KEY_HOLD_SWIPE_SEND_CANCEL = "floating_voice_pad_hold_swipe_send_cancel"
    private const val KEY_HOLD_SWIPE_REVERSE = "floating_voice_pad_hold_swipe_reverse"
    private const val KEY_OPACITY = "floating_voice_pad_opacity"
    private const val KEY_BAR_WIDTH_DP = "floating_voice_pad_bar_width_dp"
    private const val KEY_BAR_HEIGHT_DP = "floating_voice_pad_bar_height_dp"
    private const val KEY_ORB_SIZE_DP = "floating_voice_pad_orb_size_dp"
    private const val KEY_LAST_POPUP_TAB = "floating_voice_pad_last_popup_tab"
    private const val KEY_ORB_SKIN_IMAGE = "floating_voice_orb_skin_image"
    private const val KEY_ORB_SKIN_CROP = "floating_voice_orb_skin_crop"
    private const val KEY_ORB_SKIN_IMAGE_ALPHA = "floating_voice_orb_skin_image_alpha"
    private const val KEY_ORB_SKIN_BG_ARGB = "floating_voice_orb_skin_bg_argb"
    private const val KEY_ORB_SKIN_FG_ARGB = "floating_voice_orb_skin_fg_argb"
    private const val KEY_ORB_HIDE_OUTLINE = "floating_voice_orb_hide_outline"
    private const val KEY_ORB_IDLE_DIM = "floating_voice_orb_idle_dim"
    private const val KEY_BAR_CORNER_DP = "floating_voice_bar_corner_dp"
    private const val KEY_BAR_KEY_CORNER_DP = "floating_voice_bar_key_corner_dp"
    private const val PREFIX_BAR_CARD = "floating_voice_bar_card"
    private const val PREFIX_BAR_DELETE = "floating_voice_bar_del"
    private const val PREFIX_BAR_MIC = "floating_voice_bar_mic"
    private const val PREFIX_BAR_SEND = "floating_voice_bar_send"

    private const val KEY_SWIPE_LEFT_ENABLED = "floating_voice_orb_swipe_left_enabled"
    private const val KEY_SWIPE_LEFT_ACTION = "floating_voice_orb_swipe_left_action"
    private const val KEY_SWIPE_LEFT_CUSTOM_TEXT = "floating_voice_orb_swipe_left_custom_text"
    private const val KEY_SWIPE_UP_ENABLED = "floating_voice_orb_swipe_up_enabled"
    private const val KEY_SWIPE_UP_ACTION = "floating_voice_orb_swipe_up_action"
    private const val KEY_SWIPE_UP_CUSTOM_TEXT = "floating_voice_orb_swipe_up_custom_text"
    private const val KEY_SWIPE_DOWN_ENABLED = "floating_voice_orb_swipe_down_enabled"
    private const val KEY_SWIPE_DOWN_ACTION = "floating_voice_orb_swipe_down_action"
    private const val KEY_SWIPE_DOWN_CUSTOM_TEXT = "floating_voice_orb_swipe_down_custom_text"
    private const val KEY_SWIPE_RIGHT_ENABLED = "floating_voice_orb_swipe_right_enabled"
    private const val KEY_SWIPE_RIGHT_ACTION = "floating_voice_orb_swipe_right_action"
    private const val KEY_SWIPE_RIGHT_CUSTOM_TEXT = "floating_voice_orb_swipe_right_custom_text"

    private const val KEY_BAR_ENTER_TAP_ACTION = "floating_voice_bar_enter_tap_action"
    private const val KEY_BAR_ENTER_TAP_CUSTOM_TEXT = "floating_voice_bar_enter_tap_custom_text"
    private const val KEY_BAR_ENTER_UP_ACTION = "floating_voice_bar_enter_up_action"
    private const val KEY_BAR_ENTER_UP_CUSTOM_TEXT = "floating_voice_bar_enter_up_custom_text"
    private const val KEY_BAR_ENTER_DOWN_ACTION = "floating_voice_bar_enter_down_action"
    private const val KEY_BAR_ENTER_DOWN_CUSTOM_TEXT = "floating_voice_bar_enter_down_custom_text"

    private const val KEY_POS_X_PORTRAIT = "floating_voice_pad_x_portrait"
    private const val KEY_POS_Y_PORTRAIT = "floating_voice_pad_y_portrait"
    private const val KEY_POS_X_LANDSCAPE = "floating_voice_pad_x_landscape"
    private const val KEY_POS_Y_LANDSCAPE = "floating_voice_pad_y_landscape"

    /** 指向本机 studio_skins/ 贴图文件的配置键：恢复整机备份若未勾选「外观媒体」，保留目标机原贴图引用。 */
    internal val SKIN_IMAGE_REF_KEYS: Set<String> = setOf(
        KEY_ORB_SKIN_IMAGE,
        KEY_ORB_SKIN_CROP,
        KEY_ORB_SKIN_IMAGE_ALPHA,
        "${PREFIX_BAR_CARD}_img", "${PREFIX_BAR_CARD}_crop", "${PREFIX_BAR_CARD}_alpha",
        "${PREFIX_BAR_DELETE}_img", "${PREFIX_BAR_DELETE}_crop", "${PREFIX_BAR_DELETE}_alpha",
        "${PREFIX_BAR_MIC}_img", "${PREFIX_BAR_MIC}_crop", "${PREFIX_BAR_MIC}_alpha",
        "${PREFIX_BAR_SEND}_img", "${PREFIX_BAR_SEND}_crop", "${PREFIX_BAR_SEND}_alpha",
    )

    /** Compose 可观察版本号：任一配置写入后自增，键盘内与设置页即时同步。 */
    var revision by mutableIntStateOf(0)
        private set

    internal fun notifyChanged() {
        revision++
    }

    /** 整机备份恢复直接改写了设置文件（没走 [save]）：让键盘和设置页重新读到恢复后的配置。 */
    fun notifyRestored() {
        notifyChanged()
    }

    fun defaultPosition(isLandscape: Boolean): FloatingVoicePadPosition =
        if (isLandscape) FloatingVoicePadPosition(xFraction = 0.86f, yFraction = 0.78f)
        else FloatingVoicePadPosition(xFraction = 0.50f, yFraction = 0.86f)

    private fun parseCrop(raw: String?): StudioImageCropTransform? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(',')
        if (parts.size != 3) return null
        val s = parts[0].toFloatOrNull() ?: return null
        val x = parts[1].toFloatOrNull() ?: return null
        val y = parts[2].toFloatOrNull() ?: return null
        return StudioImageCropTransform(s, x, y).normalized()
    }

    private fun formatCrop(crop: StudioImageCropTransform?): String? =
        crop?.normalized()?.let { "${it.scale},${it.panX},${it.panY}" }

    private fun readSlotSkin(prefs: android.content.SharedPreferences, prefix: String): VoicePadSlotSkin {
        val bgKey = "${prefix}_bg"
        val fgKey = "${prefix}_fg"
        val imgFile = prefs.getString("${prefix}_img", null)?.takeIf { it.isNotBlank() }
        return VoicePadSlotSkin(
            bgArgb = if (prefs.contains(bgKey)) prefs.getInt(bgKey, 0) else null,
            fgArgb = if (prefs.contains(fgKey)) prefs.getInt(fgKey, 0) else null,
            imageFile = imgFile,
            imageCrop = if (imgFile != null) parseCrop(prefs.getString("${prefix}_crop", null)) else null,
            imageAlpha = prefs.getFloat("${prefix}_alpha", 1f).coerceIn(0.1f, 1f),
        )
    }

    private fun writeSlotSkin(editor: android.content.SharedPreferences.Editor, prefix: String, skin: VoicePadSlotSkin) {
        if (skin.bgArgb == null) editor.remove("${prefix}_bg") else editor.putInt("${prefix}_bg", skin.bgArgb)
        if (skin.fgArgb == null) editor.remove("${prefix}_fg") else editor.putInt("${prefix}_fg", skin.fgArgb)
        if (skin.imageFile.isNullOrBlank()) {
            editor.remove("${prefix}_img").remove("${prefix}_crop")
        } else {
            editor.putString("${prefix}_img", skin.imageFile)
            val cropStr = formatCrop(skin.imageCrop)
            if (cropStr == null) editor.remove("${prefix}_crop") else editor.putString("${prefix}_crop", cropStr)
        }
        editor.putFloat("${prefix}_alpha", skin.imageAlpha.coerceIn(0.1f, 1f))
    }

    fun read(context: Context): FloatingVoicePadConfig {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val rawHoldSwipe = prefs.getBoolean(KEY_HOLD_SWIPE_SEND_CANCEL, DEFAULT_FV_HOLD_SWIPE_SEND_CANCEL)
        val rawAutoSend = if (rawHoldSwipe) false else prefs.getBoolean(KEY_RELEASE_AUTO_SEND, DEFAULT_FV_RELEASE_AUTO_SEND)
        return FloatingVoicePadConfig(
            style = FloatingVoicePadStyle.fromId(prefs.getString(KEY_STYLE, null)),
            releaseAutoSend = rawAutoSend,
            holdSwipeSendCancel = rawHoldSwipe,
            holdSwipeReverse = prefs.getBoolean(KEY_HOLD_SWIPE_REVERSE, DEFAULT_FV_HOLD_SWIPE_REVERSE),
            opacity = prefs.getFloat(KEY_OPACITY, FloatingVoicePadConfig.DEFAULT_OPACITY)
                .coerceIn(FloatingVoicePadConfig.MIN_OPACITY, FloatingVoicePadConfig.MAX_OPACITY),
            barWidthDp = prefs.getFloat(KEY_BAR_WIDTH_DP, FloatingVoicePadConfig.DEFAULT_BAR_WIDTH_DP)
                .coerceIn(FloatingVoicePadConfig.MIN_BAR_WIDTH_DP, FloatingVoicePadConfig.MAX_BAR_WIDTH_DP),
            barHeightDp = prefs.getFloat(KEY_BAR_HEIGHT_DP, FloatingVoicePadConfig.DEFAULT_BAR_HEIGHT_DP)
                .coerceIn(FloatingVoicePadConfig.MIN_BAR_HEIGHT_DP, FloatingVoicePadConfig.MAX_BAR_HEIGHT_DP),
            orbSizeDp = prefs.getFloat(KEY_ORB_SIZE_DP, FloatingVoicePadConfig.DEFAULT_ORB_SIZE_DP)
                .coerceIn(FloatingVoicePadConfig.MIN_ORB_SIZE_DP, FloatingVoicePadConfig.MAX_ORB_SIZE_DP),
            lastPopupTab = prefs.getInt(KEY_LAST_POPUP_TAB, 0).coerceIn(0, 1),
            barCardSkin = readSlotSkin(prefs, PREFIX_BAR_CARD),
            barDeleteSkin = readSlotSkin(prefs, PREFIX_BAR_DELETE),
            barMicSkin = readSlotSkin(prefs, PREFIX_BAR_MIC),
            barSendSkin = readSlotSkin(prefs, PREFIX_BAR_SEND),
            barCornerRadiusDp = if (prefs.contains(KEY_BAR_CORNER_DP)) {
                prefs.getFloat(KEY_BAR_CORNER_DP, 15f).coerceIn(0f, 28f)
            } else null,
            barKeyCornerRadiusDp = if (prefs.contains(KEY_BAR_KEY_CORNER_DP)) {
                prefs.getFloat(KEY_BAR_KEY_CORNER_DP, 10f).coerceIn(0f, 24f)
            } else null,
            orbSkinImageFile = prefs.getString(KEY_ORB_SKIN_IMAGE, null)?.takeIf { it.isNotBlank() },
            orbSkinImageCrop = parseCrop(prefs.getString(KEY_ORB_SKIN_CROP, null)),
            orbSkinImageAlpha = prefs.getFloat(KEY_ORB_SKIN_IMAGE_ALPHA, 1f).coerceIn(0.1f, 1f),
            orbSkinBgArgb = if (prefs.contains(KEY_ORB_SKIN_BG_ARGB)) prefs.getInt(KEY_ORB_SKIN_BG_ARGB, 0) else null,
            orbSkinFgArgb = if (prefs.contains(KEY_ORB_SKIN_FG_ARGB)) prefs.getInt(KEY_ORB_SKIN_FG_ARGB, 0) else null,
            orbHideOutline = prefs.getBoolean(KEY_ORB_HIDE_OUTLINE, DEFAULT_FV_ORB_HIDE_OUTLINE),
            orbIdleDim = prefs.getBoolean(KEY_ORB_IDLE_DIM, DEFAULT_FV_ORB_IDLE_DIM),
            swipeLeftEnabled = prefs.getBoolean(KEY_SWIPE_LEFT_ENABLED, DEFAULT_FV_SWIPE_LEFT_ENABLED),
            swipeLeftAction = FloatingVoiceOrbAction.fromId(
                prefs.getString(KEY_SWIPE_LEFT_ACTION, null),
                FloatingVoiceOrbAction.DELETE,
            ),
            swipeLeftCustomText = prefs.getString(KEY_SWIPE_LEFT_CUSTOM_TEXT, "").orEmpty(),
            swipeUpEnabled = prefs.getBoolean(KEY_SWIPE_UP_ENABLED, DEFAULT_FV_SWIPE_UP_ENABLED),
            swipeUpAction = FloatingVoiceOrbAction.fromId(
                prefs.getString(KEY_SWIPE_UP_ACTION, null),
                FloatingVoiceOrbAction.CLEAR_ALL,
            ),
            swipeUpCustomText = prefs.getString(KEY_SWIPE_UP_CUSTOM_TEXT, "").orEmpty(),
            swipeDownEnabled = prefs.getBoolean(KEY_SWIPE_DOWN_ENABLED, DEFAULT_FV_SWIPE_DOWN_ENABLED),
            swipeDownAction = FloatingVoiceOrbAction.fromId(
                prefs.getString(KEY_SWIPE_DOWN_ACTION, null),
                FloatingVoiceOrbAction.LOCK_TOUCH,
            ),
            swipeDownCustomText = prefs.getString(KEY_SWIPE_DOWN_CUSTOM_TEXT, "").orEmpty(),
            swipeRightEnabled = prefs.getBoolean(KEY_SWIPE_RIGHT_ENABLED, DEFAULT_FV_SWIPE_RIGHT_ENABLED),
            swipeRightAction = FloatingVoiceOrbAction.fromId(
                prefs.getString(KEY_SWIPE_RIGHT_ACTION, null),
                FloatingVoiceOrbAction.EXPAND_BAR,
            ),
            swipeRightCustomText = prefs.getString(KEY_SWIPE_RIGHT_CUSTOM_TEXT, "").orEmpty(),
            barEnterTapAction = FloatingVoiceBarEnterAction.fromId(
                prefs.getString(KEY_BAR_ENTER_TAP_ACTION, null),
                FloatingVoiceBarEnterAction.ENTER,
            ).let { if (it == FloatingVoiceBarEnterAction.NONE) FloatingVoiceBarEnterAction.ENTER else it },
            barEnterTapCustomText = prefs.getString(KEY_BAR_ENTER_TAP_CUSTOM_TEXT, "").orEmpty(),
            barEnterUpAction = FloatingVoiceBarEnterAction.fromId(
                prefs.getString(KEY_BAR_ENTER_UP_ACTION, null),
                FloatingVoiceBarEnterAction.NONE,
            ),
            barEnterUpCustomText = prefs.getString(KEY_BAR_ENTER_UP_CUSTOM_TEXT, "").orEmpty(),
            barEnterDownAction = FloatingVoiceBarEnterAction.fromId(
                prefs.getString(KEY_BAR_ENTER_DOWN_ACTION, null),
                FloatingVoiceBarEnterAction.NONE,
            ),
            barEnterDownCustomText = prefs.getString(KEY_BAR_ENTER_DOWN_CUSTOM_TEXT, "").orEmpty(),
        )
    }

    fun save(context: Context, config: FloatingVoicePadConfig) {
        buildSaveEditor(context, config).apply()
        revision++
    }

    /** 同步落盘写入（供皮肤配置包事务导入与回滚使用）。 */
    fun saveSync(context: Context, config: FloatingVoicePadConfig): Boolean {
        val ok = buildSaveEditor(context, config).commit()
        if (ok) revision++
        return ok
    }

    private fun buildSaveEditor(context: Context, config: FloatingVoicePadConfig): android.content.SharedPreferences.Editor {
        val cleanHoldSwipe = config.holdSwipeSendCancel
        val cleanAutoSend = if (cleanHoldSwipe) false else config.releaseAutoSend
        val editor = SettingsPreferences.getPrefsPublic(context).edit()
            .putString(KEY_STYLE, config.style.id)
            .remove(LEGACY_KEY_STYLE_LANDSCAPE)
            .putBoolean(KEY_RELEASE_AUTO_SEND, cleanAutoSend)
            .putBoolean(KEY_HOLD_SWIPE_SEND_CANCEL, cleanHoldSwipe)
            .putBoolean(KEY_HOLD_SWIPE_REVERSE, config.holdSwipeReverse)
            .putFloat(KEY_OPACITY, config.opacity.coerceIn(FloatingVoicePadConfig.MIN_OPACITY, FloatingVoicePadConfig.MAX_OPACITY))
            .putFloat(KEY_BAR_WIDTH_DP, config.barWidthDp.coerceIn(FloatingVoicePadConfig.MIN_BAR_WIDTH_DP, FloatingVoicePadConfig.MAX_BAR_WIDTH_DP))
            .putFloat(KEY_BAR_HEIGHT_DP, config.barHeightDp.coerceIn(FloatingVoicePadConfig.MIN_BAR_HEIGHT_DP, FloatingVoicePadConfig.MAX_BAR_HEIGHT_DP))
            .putFloat(KEY_ORB_SIZE_DP, config.orbSizeDp.coerceIn(FloatingVoicePadConfig.MIN_ORB_SIZE_DP, FloatingVoicePadConfig.MAX_ORB_SIZE_DP))
            .putInt(KEY_LAST_POPUP_TAB, config.lastPopupTab.coerceIn(0, 1))
            .putFloat(KEY_ORB_SKIN_IMAGE_ALPHA, config.orbSkinImageAlpha.coerceIn(0.1f, 1f))
            .putBoolean(KEY_ORB_HIDE_OUTLINE, config.orbHideOutline)
            .putBoolean(KEY_ORB_IDLE_DIM, config.orbIdleDim)
            .putBoolean(KEY_SWIPE_LEFT_ENABLED, config.swipeLeftEnabled)
            .putString(KEY_SWIPE_LEFT_ACTION, config.swipeLeftAction.id)
            .putString(KEY_SWIPE_LEFT_CUSTOM_TEXT, config.swipeLeftCustomText)
            .putBoolean(KEY_SWIPE_UP_ENABLED, config.swipeUpEnabled)
            .putString(KEY_SWIPE_UP_ACTION, config.swipeUpAction.id)
            .putString(KEY_SWIPE_UP_CUSTOM_TEXT, config.swipeUpCustomText)
            .putBoolean(KEY_SWIPE_DOWN_ENABLED, config.swipeDownEnabled)
            .putString(KEY_SWIPE_DOWN_ACTION, config.swipeDownAction.id)
            .putString(KEY_SWIPE_DOWN_CUSTOM_TEXT, config.swipeDownCustomText)
            .putBoolean(KEY_SWIPE_RIGHT_ENABLED, config.swipeRightEnabled)
            .putString(KEY_SWIPE_RIGHT_ACTION, config.swipeRightAction.id)
            .putString(KEY_SWIPE_RIGHT_CUSTOM_TEXT, config.swipeRightCustomText)
            .putString(KEY_BAR_ENTER_TAP_ACTION, config.barEnterTapAction.id)
            .putString(KEY_BAR_ENTER_TAP_CUSTOM_TEXT, config.barEnterTapCustomText)
            .putString(KEY_BAR_ENTER_UP_ACTION, config.barEnterUpAction.id)
            .putString(KEY_BAR_ENTER_UP_CUSTOM_TEXT, config.barEnterUpCustomText)
            .putString(KEY_BAR_ENTER_DOWN_ACTION, config.barEnterDownAction.id)
            .putString(KEY_BAR_ENTER_DOWN_CUSTOM_TEXT, config.barEnterDownCustomText)
        if (config.orbSkinImageFile.isNullOrBlank()) {
            editor.remove(KEY_ORB_SKIN_IMAGE).remove(KEY_ORB_SKIN_CROP)
        } else {
            editor.putString(KEY_ORB_SKIN_IMAGE, config.orbSkinImageFile)
            val cropStr = formatCrop(config.orbSkinImageCrop)
            if (cropStr == null) editor.remove(KEY_ORB_SKIN_CROP) else editor.putString(KEY_ORB_SKIN_CROP, cropStr)
        }
        writeSlotSkin(editor, PREFIX_BAR_CARD, config.barCardSkin)
        writeSlotSkin(editor, PREFIX_BAR_DELETE, config.barDeleteSkin)
        writeSlotSkin(editor, PREFIX_BAR_MIC, config.barMicSkin)
        writeSlotSkin(editor, PREFIX_BAR_SEND, config.barSendSkin)
        if (config.barCornerRadiusDp == null) editor.remove(KEY_BAR_CORNER_DP)
        else editor.putFloat(KEY_BAR_CORNER_DP, config.barCornerRadiusDp.coerceIn(0f, 28f))
        if (config.barKeyCornerRadiusDp == null) editor.remove(KEY_BAR_KEY_CORNER_DP)
        else editor.putFloat(KEY_BAR_KEY_CORNER_DP, config.barKeyCornerRadiusDp.coerceIn(0f, 24f))
        if (config.orbSkinBgArgb == null) editor.remove(KEY_ORB_SKIN_BG_ARGB) else editor.putInt(KEY_ORB_SKIN_BG_ARGB, config.orbSkinBgArgb)
        if (config.orbSkinFgArgb == null) editor.remove(KEY_ORB_SKIN_FG_ARGB) else editor.putInt(KEY_ORB_SKIN_FG_ARGB, config.orbSkinFgArgb)
        return editor
    }

    fun update(context: Context, transform: FloatingVoicePadConfig.() -> FloatingVoicePadConfig): FloatingVoicePadConfig {
        val next = read(context).transform()
        save(context, next)
        return next
    }

    /** 横竖屏独立记忆是否处于悬浮语音小键盘，防止竖屏和横屏互相串台。 */
    fun isActive(context: Context, isLandscape: Boolean): Boolean {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val key = if (isLandscape) KEY_ACTIVE_LANDSCAPE else KEY_ACTIVE_PORTRAIT
        return prefs.getBoolean(key, false)
    }

    fun setActive(context: Context, isLandscape: Boolean, active: Boolean) {
        val key = if (isLandscape) KEY_ACTIVE_LANDSCAPE else KEY_ACTIVE_PORTRAIT
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(key, active)
            .apply()
        revision++
    }

    /** 悬浮语音形态（语音条 / 单钮语音球）：横竖屏与设置页共用 [KEY_STYLE] 一个键，面板里横屏切过也体现在设置页。 */
    fun getStyle(context: Context): FloatingVoicePadStyle =
        FloatingVoicePadStyle.fromId(SettingsPreferences.getPrefsPublic(context).getString(KEY_STYLE, null))

    fun setStyle(context: Context, style: FloatingVoicePadStyle) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString(KEY_STYLE, style.id)
            .remove(LEGACY_KEY_STYLE_LANDSCAPE)
            .apply()
        revision++
    }

    fun getPosition(context: Context, isLandscape: Boolean): FloatingVoicePadPosition {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val def = defaultPosition(isLandscape)
        val xKey = if (isLandscape) KEY_POS_X_LANDSCAPE else KEY_POS_X_PORTRAIT
        val yKey = if (isLandscape) KEY_POS_Y_LANDSCAPE else KEY_POS_Y_PORTRAIT
        val x = if (prefs.contains(xKey)) prefs.getFloat(xKey, def.xFraction).coerceIn(0f, 1f) else def.xFraction
        val y = if (prefs.contains(yKey)) prefs.getFloat(yKey, def.yFraction).coerceIn(0f, 1f) else def.yFraction
        return FloatingVoicePadPosition(x, y)
    }

    fun setPosition(context: Context, isLandscape: Boolean, position: FloatingVoicePadPosition) {
        val xKey = if (isLandscape) KEY_POS_X_LANDSCAPE else KEY_POS_X_PORTRAIT
        val yKey = if (isLandscape) KEY_POS_Y_LANDSCAPE else KEY_POS_Y_PORTRAIT
        SettingsPreferences.getPrefsPublic(context).edit()
            .putFloat(xKey, position.xFraction.coerceIn(0f, 1f))
            .putFloat(yKey, position.yFraction.coerceIn(0f, 1f))
            .apply()
        revision++
    }
}
