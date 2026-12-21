package com.kingzcheung.xime.settings

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.widget.Toast
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.numberRowShiftSymbol
import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.util.Locale

/**
 * 数字行单键的点按 / 长按动作模型（角标仅支持符号，不走此处动作分发）。
 */
sealed interface NumberRowAction {
    data object None : NumberRowAction
    data class Text(val text: String) : NumberRowAction
    data class KeyAction(val actionId: String) : NumberRowAction
    data class ToolbarAction(val buttonId: String, val fallbackLabel: String = "") : NumberRowAction
    data class LaunchApp(val packageName: String, val appLabel: String = "") : NumberRowAction
}

/**
 * 数字行单个槽位的配置：
 * - [tapAction] / [longPressAction] 支持文本、普通按键自定义功能、所有工具栏（含插件）功能、启动自定义应用。
 * - [upSymbol] / [downSymbol] 仅支持符号输入，与点按数字完全解耦；null 时按该键的 [numberRowShiftSymbol] 取默认，
 *   显式空串表示关闭该方向的角标输入。
 * - [showCornerHints] 控制该键键面上是否绘制上下角标，默认关闭。
 */
data class NumberRowSlotConfig(
    val tapAction: String? = null,
    val tapLabel: String? = null,
    val longPressAction: String? = null,
    val upSymbol: String? = null,
    val downSymbol: String? = null,
    val showCornerHints: Boolean = false,
)

data class LaunchableAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

object NumberRowBindings {
    const val PREF_KEY = "number_row_key_configs_v1"

    private val NEW_SLOT_CANDIDATES = listOf("-", "+", "=", "/", "*", ".", ",", "@", "#", "$", "%", "&")

    private const val PREFIX_TEXT = "text:"
    private const val PREFIX_KEY = "key:"
    private const val PREFIX_TOOLBAR = "toolbar:"
    private const val PREFIX_APP = "app:"

    fun encodeAction(action: NumberRowAction): String? = when (action) {
        NumberRowAction.None -> null
        is NumberRowAction.Text -> action.text.takeIf { it.isNotEmpty() }?.let { "$PREFIX_TEXT$it" }
        is NumberRowAction.KeyAction -> action.actionId.trim().takeIf { it.isNotEmpty() }?.let { "$PREFIX_KEY$it" }
        is NumberRowAction.ToolbarAction -> {
            val id = action.buttonId.trim()
            if (id.isEmpty()) null
            else if (action.fallbackLabel.isNotBlank()) "$PREFIX_TOOLBAR$id|${action.fallbackLabel.trim()}"
            else "$PREFIX_TOOLBAR$id"
        }
        is NumberRowAction.LaunchApp -> {
            val pkg = action.packageName.trim()
            if (pkg.isEmpty()) null
            else if (action.appLabel.isNotBlank()) "$PREFIX_APP$pkg|${action.appLabel.trim()}"
            else "$PREFIX_APP$pkg"
        }
    }

    fun parseAction(raw: String?): NumberRowAction {
        val value = raw?.takeIf { it.isNotEmpty() } ?: return NumberRowAction.None
        return when {
            value.startsWith(PREFIX_TEXT) -> {
                val text = value.removePrefix(PREFIX_TEXT)
                if (text.isEmpty()) NumberRowAction.None else NumberRowAction.Text(text)
            }
            value.startsWith(PREFIX_KEY) -> {
                val id = value.removePrefix(PREFIX_KEY).trim()
                if (id.isEmpty()) NumberRowAction.None else NumberRowAction.KeyAction(id)
            }
            value.startsWith(PREFIX_TOOLBAR) -> {
                val payload = value.removePrefix(PREFIX_TOOLBAR)
                val sep = payload.indexOf('|')
                val id = (if (sep >= 0) payload.substring(0, sep) else payload).trim()
                val label = if (sep >= 0) payload.substring(sep + 1).trim() else ""
                if (id.isEmpty()) NumberRowAction.None else NumberRowAction.ToolbarAction(id, label)
            }
            value.startsWith(PREFIX_APP) -> {
                val payload = value.removePrefix(PREFIX_APP)
                val sep = payload.indexOf('|')
                val pkg = (if (sep >= 0) payload.substring(0, sep) else payload).trim()
                val label = if (sep >= 0) payload.substring(sep + 1).trim() else ""
                if (pkg.isEmpty()) NumberRowAction.None else NumberRowAction.LaunchApp(pkg, label)
            }
            else -> NumberRowAction.Text(value)
        }
    }

    fun resolvedTapAction(slotText: String, config: NumberRowSlotConfig): NumberRowAction {
        val parsed = parseAction(config.tapAction)
        return if (parsed == NumberRowAction.None) NumberRowAction.Text(slotText) else parsed
    }

    fun resolvedLongPressAction(config: NumberRowSlotConfig): NumberRowAction =
        parseAction(config.longPressAction)

    /**
     * 上角标：没单独配置时跟数字键走（1→!、0→)），不是数字的格子默认没有符号。
     */
    fun resolvedUpSymbol(key: String, config: NumberRowSlotConfig): String =
        config.upSymbol ?: numberRowShiftSymbol(key).orEmpty()

    /**
     * 下角标：Cf 默认上和下输入同一个 Shift 符号；显式空串表示关闭该方向。
     */
    fun resolvedDownSymbol(key: String, config: NumberRowSlotConfig): String =
        config.downSymbol ?: numberRowShiftSymbol(key).orEmpty()

    fun actionSummaryLabel(action: NumberRowAction, fallbackText: String = ""): String = when (action) {
        NumberRowAction.None -> fallbackText
        is NumberRowAction.Text -> action.text.ifEmpty { fallbackText }
        is NumberRowAction.KeyAction -> LetterSwipeBindings.label(action.actionId) ?: action.actionId
        is NumberRowAction.ToolbarAction ->
            ToolbarButton.fromId(action.buttonId)?.label
                ?: action.fallbackLabel.ifBlank { action.buttonId }
        is NumberRowAction.LaunchApp ->
            action.appLabel.ifBlank { action.packageName.substringAfterLast('.').ifBlank { action.packageName } }
    }

    fun compactKeycapLabel(action: NumberRowAction, slotText: String, customLabel: String? = null): String {
        val explicit = customLabel?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        return when (action) {
            NumberRowAction.None -> slotText
            is NumberRowAction.Text -> action.text.ifEmpty { slotText }
            is NumberRowAction.KeyAction -> actionSummaryLabel(action, slotText)
            is NumberRowAction.ToolbarAction -> compactToolbarLabel(action.buttonId, actionSummaryLabel(action, slotText))
            is NumberRowAction.LaunchApp -> {
                val raw = actionSummaryLabel(action, slotText)
                if (raw.length <= 3) raw else raw.take(2)
            }
        }
    }

    fun resolvedTapDisplayLabel(slotText: String, config: NumberRowSlotConfig): String =
        compactKeycapLabel(resolvedTapAction(slotText, config), slotText, config.tapLabel)

    private fun compactToolbarLabel(buttonId: String, fullLabel: String): String = when (buttonId) {
        ToolbarButton.SCHEMA.id -> "方式"
        "language" -> "中英"
        ToolbarButton.FLOAT.id -> "调节"
        ToolbarButton.VOICE_PAD.id -> "浮音"
        ToolbarButton.RADICAL_LOOKUP.id -> "拼字"
        ToolbarButton.SOUND.id -> "声振"
        ToolbarButton.DAY_NIGHT.id, "dark_mode" -> "明暗"
        ToolbarButton.FULL_SHAPE.id -> "全半"
        ToolbarButton.GLIDE.id -> "滑行"
        ToolbarButton.T9_FLICK.id -> "拂动"
        ToolbarButton.FOURTEEN_SWIPE.id -> "滑选"
        ToolbarButton.FLICK_DISC.id -> "圆盘"
        else -> if (fullLabel.length <= 3) fullLabel else fullLabel.take(2)
    }

    fun encodeConfigs(configs: List<NumberRowSlotConfig>): String {
        val array = JSONArray()
        configs.forEach { cfg ->
            val obj = JSONObject()
            cfg.tapAction?.let { obj.put("tap", it) }
            cfg.tapLabel?.takeIf { it.isNotBlank() }?.let { obj.put("tapLabel", it) }
            cfg.longPressAction?.let { obj.put("lp", it) }
            if (cfg.upSymbol != null) obj.put("up", cfg.upSymbol)
            if (cfg.downSymbol != null) obj.put("down", cfg.downSymbol)
            if (cfg.showCornerHints) obj.put("showCorners", true)
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeConfigs(raw: String?): List<NumberRowSlotConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val obj = array.optJSONObject(index) ?: return@List NumberRowSlotConfig()
                NumberRowSlotConfig(
                    tapAction = if (obj.has("tap") && !obj.isNull("tap")) obj.optString("tap").takeIf { it.isNotEmpty() } else null,
                    tapLabel = if (obj.has("tapLabel") && !obj.isNull("tapLabel")) obj.optString("tapLabel").takeIf { it.isNotBlank() } else null,
                    longPressAction = if (obj.has("lp") && !obj.isNull("lp")) obj.optString("lp").takeIf { it.isNotEmpty() } else null,
                    upSymbol = if (obj.has("up") && !obj.isNull("up")) obj.optString("up") else null,
                    downSymbol = if (obj.has("down") && !obj.isNull("down")) obj.optString("down") else null,
                    showCornerHints = obj.optBoolean("showCorners", false),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun alignConfigs(slotCount: Int, configs: List<NumberRowSlotConfig>): List<NumberRowSlotConfig> =
        List(slotCount.coerceAtLeast(0)) { index -> configs.getOrNull(index) ?: NumberRowSlotConfig() }

    /**
     * 调整槽位顺序或删减前，把此刻按默认推导出的上下符号写进配置，避免之后键序/键字变化让已设角标串位。
     * 已是显式值的槽位（包括显式空串）原样保留。
     */
    fun materializeUpSymbols(keys: List<String>, configs: List<NumberRowSlotConfig>): MutableList<NumberRowSlotConfig> =
        MutableList(keys.size) { index ->
            val current = configs.getOrNull(index) ?: NumberRowSlotConfig()
            val key = keys.getOrNull(index).orEmpty()
            if (current.upSymbol == null || current.downSymbol == null) {
                current.copy(
                    upSymbol = current.upSymbol ?: resolvedUpSymbol(key, current),
                    downSymbol = current.downSymbol ?: resolvedDownSymbol(key, current),
                )
            } else current
        }

    fun loadSlotConfigs(context: Context): List<NumberRowSlotConfig> {
        val raw = SettingsPreferences.getPrefsPublic(context).getString(PREF_KEY, null)
        return decodeConfigs(raw)
    }

    private fun sanitizedKeys(keys: List<String>): List<String> =
        keys.map { SideSymbolTarget.cellText(it) }.filter { it.isNotEmpty() }
            .ifEmpty { SideSymbolTarget.NUMBER_ROW.defaults() }

    fun loadSlots(context: Context): Pair<List<String>, List<NumberRowSlotConfig>> {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val keys = SideSymbolTarget.NUMBER_ROW.resolve(
            SideSymbolTarget.parse(prefs.getString(SideSymbolTarget.NUMBER_ROW.prefKey, null)),
        )
        val configs = alignConfigs(keys.size, decodeConfigs(prefs.getString(PREF_KEY, null)))
        return keys to configs
    }

    fun saveSlots(context: Context, keys: List<String>, configs: List<NumberRowSlotConfig>) {
        val sanitizedKeys = sanitizedKeys(keys)
        val aligned = alignConfigs(sanitizedKeys.size, configs)
        val encodedKeys = sanitizedKeys.joinToString("\n")
        val encodedConfigs = encodeConfigs(aligned)
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString(SideSymbolTarget.NUMBER_ROW.prefKey, encodedKeys)
            .putString(PREF_KEY, encodedConfigs)
            .apply()
    }

    /** 末尾加一个槽位；[slotText] 为 null 时挑一个还没用过的候选符号。 */
    fun addSlot(context: Context, slotText: String? = null): Int {
        val (keys, configs) = loadSlots(context)
        val newKeys = keys.toMutableList()
        val newConfigs = materializeUpSymbols(keys, configs)
        val nextText = slotText?.let { SideSymbolTarget.cellText(it) }?.takeIf { it.isNotEmpty() }
            ?: NEW_SLOT_CANDIDATES.firstOrNull { it !in keys }
            ?: (keys.size + 1).toString()
        newKeys.add(nextText)
        newConfigs.add(NumberRowSlotConfig())
        saveSlots(context, newKeys, newConfigs)
        return newKeys.lastIndex
    }

    fun moveSlot(context: Context, from: Int, to: Int): Int {
        val (keys, configs) = loadSlots(context)
        if (from !in keys.indices || to !in keys.indices || from == to) return from.coerceIn(0, (keys.size - 1).coerceAtLeast(0))
        val newKeys = keys.toMutableList()
        val newConfigs = materializeUpSymbols(keys, configs)
        val movedKey = newKeys.removeAt(from)
        val movedCfg = newConfigs.removeAt(from)
        newKeys.add(to, movedKey)
        newConfigs.add(to, movedCfg)
        saveSlots(context, newKeys, newConfigs)
        return to
    }

    fun deleteSlot(context: Context, index: Int): Int {
        val (keys, configs) = loadSlots(context)
        if (keys.size <= 1 || index !in keys.indices) return index.coerceIn(0, (keys.size - 1).coerceAtLeast(0))
        val newKeys = keys.toMutableList()
        val newConfigs = materializeUpSymbols(keys, configs)
        newKeys.removeAt(index)
        newConfigs.removeAt(index)
        saveSlots(context, newKeys, newConfigs)
        return index.coerceAtMost(newKeys.lastIndex)
    }

    fun updateSlot(
        context: Context,
        index: Int,
        newSlotText: String? = null,
        transform: (NumberRowSlotConfig) -> NumberRowSlotConfig,
    ) {
        val (keys, configs) = loadSlots(context)
        if (index !in keys.indices) return
        val newKeys = keys.toMutableList()
        val newConfigs = configs.toMutableList()
        if (newSlotText != null && newSlotText.isNotEmpty()) {
            newKeys[index] = SideSymbolTarget.cellText(newSlotText)
        }
        newConfigs[index] = transform(newConfigs[index])
        saveSlots(context, newKeys, newConfigs)
    }

    fun resetAll(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .remove(SideSymbolTarget.NUMBER_ROW.prefKey)
            .remove(PREF_KEY)
            .apply()
    }

    fun loadInstalledLaunchableApps(context: Context): List<LaunchableAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val seen = LinkedHashSet<String>()
        val result = ArrayList<LaunchableAppInfo>(activities.size)
        for (resolve in activities) {
            val pkg = resolve.activityInfo?.packageName?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(pkg)) continue
            val label = runCatching { resolve.loadLabel(pm)?.toString().orEmpty().trim() }.getOrDefault("")
                .ifBlank { pkg.substringAfterLast('.') }
            val icon = runCatching { resolve.loadIcon(pm) }.getOrNull()
            result.add(LaunchableAppInfo(pkg, label, icon))
        }
        val collator = Collator.getInstance(Locale.CHINA)
        result.sortWith(compareBy(collator) { it.label })
        return result
    }

    fun launchCustomApp(context: Context, packageName: String, fallbackLabel: String = ""): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return false
        val pm = context.packageManager
        val intent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        if (intent == null) {
            val name = fallbackLabel.ifBlank { pkg }
            Toast.makeText(context, "未找到应用「$name」，可能已卸载", Toast.LENGTH_SHORT).show()
            return false
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            val name = fallbackLabel.ifBlank { pkg }
            Toast.makeText(context, "无法启动应用「$name」", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
