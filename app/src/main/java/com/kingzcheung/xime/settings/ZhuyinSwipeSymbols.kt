package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.keyboard.GestureAction

/**
 * 注音（大千 41 键）角标与上下滑符号自定义覆盖。
 *
 * - 每个键位使用 `up.<注音键>` / `down.<注音键>` 存放在公共偏好中（自动纳入全量备份恢复）；
 * - 未覆盖的键沿用 `xime.yaml` 的 `keyboard.zhuyin.keys` 预设（如 ㄅ～ㄦ 上滑 1–0、-）；
 * - 覆盖为空字符串时显式清空该方向角标（`GestureAction.NONE`），不再回落到默认符号。
 */
internal object ZhuyinSwipeSymbols {
    internal const val PREFIX = "zhuyin_symbols_"

    /** 11/10/10/10 交错排列与 10 列对齐排列共用的 41 颗注音键。 */
    val rows: List<List<String>> = listOf(
        listOf("ㄅ", "ㄉ", "ˇ", "ˋ", "ㄓ", "ˊ", "˙", "ㄚ", "ㄞ", "ㄢ", "ㄦ"),
        listOf("ㄆ", "ㄊ", "ㄍ", "ㄐ", "ㄔ", "ㄗ", "ㄧ", "ㄛ", "ㄟ", "ㄣ"),
        listOf("ㄇ", "ㄋ", "ㄎ", "ㄑ", "ㄕ", "ㄘ", "ㄨ", "ㄜ", "ㄠ", "ㄤ"),
        listOf("ㄈ", "ㄌ", "ㄏ", "ㄒ", "ㄖ", "ㄙ", "ㄩ", "ㄝ", "ㄡ", "ㄥ"),
    )

    val keys: List<String> = rows.flatten()

    internal val slotIds: List<String> = listOf("up", "down").flatMap { dir -> keys.map { "$dir.$it" } }

    fun load(context: Context): Map<String, String> {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        return buildMap {
            for (id in slotIds) {
                if (prefs.contains(PREFIX + id)) {
                    put(id, prefs.getString(PREFIX + id, "").orEmpty())
                }
            }
        }
    }

    /** 保存覆盖表并刷新 KeysConfigHelper 配置；传空 Map 表示恢复全部注音默认角标。 */
    fun save(context: Context, values: Map<String, String>) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val edit = prefs.edit()
        prefs.all.orEmpty().keys.filter { it.startsWith(PREFIX) }.forEach { edit.remove(it) }
        for (id in slotIds) {
            values[id]?.let { edit.putString(PREFIX + id, it) }
        }
        check(edit.commit()) { "无法保存注音角标符号设置" }
        KeysConfigHelper.loadConfig(context)
    }

    /** 将用户覆盖合并到单颗注音键的手势配置上。 */
    fun apply(
        key: String,
        configured: KeyGestureConfig?,
        overrides: Map<String, String>,
    ): KeyGestureConfig? {
        if (key !in keys) return configured
        val hasUp = overrides.containsKey("up.$key")
        val hasDown = overrides.containsKey("down.$key")
        if (!hasUp && !hasDown) return configured
        val nextUp = if (hasUp) gestureForOverride(overrides["up.$key"].orEmpty()) else configured?.swipeUp
        val nextDown = if (hasDown) gestureForOverride(overrides["down.$key"].orEmpty()) else configured?.swipeDown
        return (configured ?: KeyGestureConfig()).copy(
            swipeUp = nextUp,
            swipeDown = nextDown,
        )
    }

    private fun gestureForOverride(raw: String): GestureDef {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) {
            GestureDef(action = GestureAction.NONE)
        } else {
            GestureDef(label = trimmed, value = trimmed, action = GestureAction.COMMIT, display = DisplayMode.BOTH)
        }
    }
}
