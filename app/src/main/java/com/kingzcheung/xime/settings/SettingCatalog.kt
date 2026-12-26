package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.settings.core.DefaultRule
import com.kingzcheung.xime.settings.core.SettingCodecs
import com.kingzcheung.xime.settings.core.SettingSpec
import com.kingzcheung.xime.settings.core.SettingStore

/**
 * 主设置布尔开关的唯一默认值声明表。
 *
 * [booleanSpecs] 是这些开关的默认值、旧键回退（[SettingSpec.legacyValue]）、设备推荐（[SettingSpec.recommendationValue]）
 * 与默认回退（[SettingSpec.defaultRule]）的唯一声明处：[SettingsPreferences] 的读取函数只在这里查表解析，
 * 不再各自写死默认字面量。求值顺序由 [SettingStore.resolve] 决定：用户存储键 → 旧键回退 → 设备推荐 →
 * 固定默认 / 默认规则。
 *
 * 以后若要改某个开关「全新安装」的默认值，把该行的固定默认换成
 * [DefaultRule.byFirstInstallVersion]（首装版本号阈值区分新旧默认，已存值仍优先），而不是在读取处加分支。
 * 当前各行一律是固定默认，没有按安装版本分流。
 */
object SettingCatalog {
    /** 全部已登记的布尔设置项。键互不重复（见 [byKey] 的初始化校验）。 */
    val booleanSpecs: List<SettingSpec<Boolean>> = listOf(
        booleanSpec(SettingsPreferences.KEY_PAIRED_SYMBOLS, SettingsPreferences.DEFAULT_PAIRED_SYMBOLS),
        booleanSpec(SettingsPreferences.KEY_DIGIT_SMART_PUNCTUATION, SettingsPreferences.DEFAULT_DIGIT_SMART_PUNCTUATION),
        booleanSpec(SettingsPreferences.KEY_SYMBOL_RETURN_AFTER_PICK, SettingsPreferences.DEFAULT_SYMBOL_RETURN_AFTER_PICK),
        booleanSpec(SettingsPreferences.KEY_EMOJI_RETURN_AFTER_PICK, SettingsPreferences.DEFAULT_EMOJI_RETURN_AFTER_PICK),
        booleanSpec(SettingsPreferences.KEY_ENTER_SENDS, SettingsPreferences.DEFAULT_ENTER_SENDS),
        booleanSpec(SettingsPreferences.KEY_PUNCTUATION_COMMITS_CANDIDATE, SettingsPreferences.DEFAULT_PUNCTUATION_COMMITS_CANDIDATE),
        booleanSpec(SettingsPreferences.KEY_KEYBOARD_PAGE_MEMORY, SettingsPreferences.DEFAULT_KEYBOARD_PAGE_MEMORY),
        booleanSpec(SettingsPreferences.KEY_ROUNDED_KEYBOARD_BOTTOM, SettingsPreferences.DEFAULT_ROUNDED_KEYBOARD_BOTTOM),
        booleanSpec(SettingsPreferences.KEY_ROUNDED_KEYBOARD_TOP, SettingsPreferences.DEFAULT_ROUNDED_KEYBOARD_TOP),
        booleanSpec(SettingsPreferences.KEY_GLASS_SOFT_TOP_EDGE, SettingsPreferences.DEFAULT_GLASS_SOFT_TOP_EDGE),
        booleanSpec(SettingsPreferences.KEY_GLASS_LIQUID, SettingsPreferences.DEFAULT_GLASS_LIQUID),
        booleanSpec(SettingsPreferences.KEY_SPLIT_KEYBOARD, SettingsPreferences.DEFAULT_SPLIT_KEYBOARD_ENABLED),
        booleanSpec(SettingsPreferences.KEY_SPLIT_RIGHT_G, SettingsPreferences.DEFAULT_SPLIT_RIGHT_G_ENABLED),
        booleanSpec(SettingsPreferences.KEY_FILL_KEYBOARD_BLANK, SettingsPreferences.DEFAULT_KEYBOARD_BLANK_FILLED),
        booleanSpec(SettingsPreferences.KEY_WIDE_KEYS, SettingsPreferences.DEFAULT_WIDE_KEYS_ENABLED),
        booleanSpec(SettingsPreferences.KEY_EVEN_MERGED_KEYS, SettingsPreferences.DEFAULT_EVEN_MERGED_KEYS_ENABLED),
        booleanSpec(SettingsPreferences.KEY_PREEDIT_TONES, SettingsPreferences.DEFAULT_PREEDIT_TONES),
        booleanSpec(SettingsPreferences.KEY_PREEDIT_LINE_CORRECTED, SettingsPreferences.DEFAULT_PREEDIT_LINE_CORRECTED),
        booleanSpec(SettingsPreferences.KEY_SHOW_PREEDIT_PREVIEW, SettingsPreferences.DEFAULT_SHOW_PREEDIT_PREVIEW),
        booleanSpec(SettingsPreferences.KEY_WIDE_CANDIDATE_SPACING, SettingsPreferences.DEFAULT_WIDE_CANDIDATE_SPACING),
        booleanSpec(SettingsPreferences.KEY_SHOW_LEARNED_MARK, SettingsPreferences.DEFAULT_SHOW_LEARNED_MARK),
        booleanSpec(SettingsPreferences.KEY_SWIPE_UP_HINTS_ENABLED, SettingsPreferences.DEFAULT_SWIPE_UP_HINTS_ENABLED),
        booleanSpec(SettingsPreferences.KEY_SWIPE_DOWN_HINTS_ENABLED, SettingsPreferences.DEFAULT_SWIPE_DOWN_HINTS_ENABLED),
        booleanSpec(SettingsPreferences.KEY_SHOW_PRESS_BUBBLE, SettingsPreferences.DEFAULT_SHOW_PRESS_BUBBLE),
        booleanSpec(SettingsPreferences.KEY_SENTENCE_DRAG_EDIT, SettingsPreferences.DEFAULT_SENTENCE_DRAG_EDIT),
        booleanSpec(SettingsPreferences.KEY_CANDIDATE_SWIPE_EXPAND, SettingsPreferences.DEFAULT_CANDIDATE_SWIPE_EXPAND),
        // 联想模式：用户键没存过时先看设备首启推荐键（[DeviceRecommendations]，与用户键分开存），推荐键也没有时回退代码默认。
        SettingSpec(
            key = SettingsPreferences.KEY_ASSOCIATION_SINGLE_MODE,
            codec = SettingCodecs.boolean,
            defaultRule = DefaultRule.Fixed(SettingsPreferences.DEFAULT_ASSOCIATION_SINGLE_MODE),
            recommendationValue = { prefs, _ ->
                val recommendedKey = DeviceRecommendations.key(SettingsPreferences.KEY_ASSOCIATION_SINGLE_MODE)
                if (prefs.contains(recommendedKey)) {
                    prefs.getBoolean(recommendedKey, SettingsPreferences.DEFAULT_ASSOCIATION_SINGLE_MODE)
                } else {
                    null
                }
            },
        ),
    )

    private val byKey: Map<String, SettingSpec<Boolean>> = booleanSpecs.associateBy { it.key }.also { map ->
        require(map.size == booleanSpecs.size) {
            val duplicated = booleanSpecs.groupBy { it.key }.filterValues { it.size > 1 }.keys
            "布尔设置键重复声明：$duplicated"
        }
    }

    /** 按声明表解析该键的生效值（纯读取，绝不写盘）：用户存储键 → 设备推荐 → 代码默认。 */
    fun resolveBoolean(key: String, context: Context): Boolean = storeFor(context).resolve(specFor(key)).value

    /** 该键当前是否有用户显式覆盖（供界面判断「恢复默认」按钮是否可用）。 */
    fun isExplicit(context: Context, key: String): Boolean = storeFor(context).isExplicit(specFor(key))

    /** 恢复默认：删除用户存储键与显式记录，绝不把默认值写回存储。 */
    fun reset(context: Context, key: String) {
        storeFor(context).reset(specFor(key))
    }

    /**
     * 每次解析临时建一个轻量存储：框架对同一 SharedPreferences 文件有实例缓存，锁按元数据文件实例共享；
     * 不缓存值文件实例，避免把锁屏未解锁阶段的空偏好留到解锁之后。
     */
    private fun storeFor(context: Context): SettingStore =
        SettingStore(context, SettingsPreferences.getPrefsPublic(context), SettingStore.metaPrefsFor(context))

    private fun specFor(key: String): SettingSpec<Boolean> =
        byKey[key] ?: throw IllegalArgumentException("设置键未在 SettingCatalog 声明：$key")

    private fun booleanSpec(key: String, default: Boolean): SettingSpec<Boolean> =
        SettingSpec(key = key, codec = SettingCodecs.boolean, defaultRule = DefaultRule.Fixed(default))
}
