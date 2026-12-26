package com.kingzcheung.xime.keyboard

import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * 按住 26 键的符号键或九键/假名的数字键当 Ctrl 用（用户 10-24）：
 * 字母键、空格、删除、回车、九键数字键都可以按统一绑定表触发快捷动作（默认发 Ctrl+字母/切中英文/Ctrl+回车/Ctrl+删除）。
 * 没列出的字母照样能发，只是键面不写用途。
 */
object CtrlShortcuts {
    /** 键面写的用途，两个字以内，手机上的窄键也放得下。 */
    private val labels = mapOf(
        'a' to "全选", 'c' to "复制", 'v' to "粘贴", 'x' to "剪切", 'z' to "撤销", 'y' to "重做",
        's' to "保存", 'f' to "查找", 'w' to "关闭", 't' to "新页", 'n' to "新建", 'o' to "打开",
        'r' to "刷新", 'p' to "打印", 'b' to "加粗", 'i' to "斜体",
    )

    fun label(letter: Char): String? = labels[letter.lowercaseChar()]

    /** SharedPreferences 键名：保存所有按键的统一 Ctrl 快捷动作覆盖（每行 "keyId\taction"）。 */
    const val CUSTOM_BINDINGS_PREF_KEY = "ctrl_key_bindings"
    /** 显式禁用某键的 Ctrl 触发。 */
    const val ACTION_NONE = "none"
    /** 切换中英文（默认绑定给 Ctrl + 空格）。 */
    const val ACTION_TOGGLE_ASCII = "toggle_ascii"

    /** 设置页「Ctrl 触发」可选的常用内置快捷动作列表（A/C/X/V/Z/Y 直接用 ctrl: 编码避免重复选项）。 */
    val quickActions: List<Pair<String, String>> = listOf(
        ACTION_TOGGLE_ASCII to "切换中英文",
        "ctrl:a" to "全选",
        "ctrl:c" to "复制",
        "ctrl:x" to "剪切",
        "ctrl:v" to "粘贴",
        "ctrl:z" to "撤销",
        "ctrl:y" to "重做",
        "clipboard" to "剪贴板历史",
        "home" to "段首",
        "end" to "段尾",
        ENTER_COMMAND to "发送",
        BACKSPACE_COMMAND to "按词删除",
        "hide_keyboard" to "收起键盘",
        "expand_candidates" to "展开候选",
        "radical_lookup" to "拆字",
    )

    /** 除常用 6 键（A/C/X/V/Z/Y）外的其余 20 个标准 Ctrl+字母，按常用优先排列。 */
    val extraLetterActions: List<Pair<Char, String?>> = listOf(
        'f' to "查找", 's' to "保存", 'w' to "关闭", 'r' to "刷新",
        't' to "新页", 'n' to "新建", 'o' to "打开", 'p' to "打印",
        'b' to "加粗", 'i' to "斜体",
        'd' to null, 'e' to null, 'g' to null, 'h' to null, 'j' to null,
        'k' to null, 'l' to null, 'm' to null, 'q' to null, 'u' to null,
    )

    /** 将旧版编辑面板动作名归一化为对应标准 Ctrl 编码，确保芯片高亮唯一不重复。 */
    fun canonicalBinding(binding: String): String = when (binding) {
        "select_all" -> "ctrl:a"
        "copy" -> "ctrl:c"
        "cut" -> "ctrl:x"
        "paste" -> "ctrl:v"
        "undo" -> "ctrl:z"
        "redo" -> "ctrl:y"
        else -> binding
    }

    /** SharedPreferences 键名：旧版九键 1-9 的自定义 Ctrl 映射覆盖（向后兼容读取）。 */
    const val T9_OVERRIDES_PREF_KEY = "t9_ctrl_shortcuts"

    val t9Digits: List<Char> = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9')

    /**
     * 九键按住 !@# 当 Ctrl（用户 11-03）：数字键按这张表发 Ctrl+字母，键面写这个字母的用途。
     * 1 关闭 2 刷新 3 重做 / 4 全选 5 剪切 6 查找 / 7 撤销 8 复制 9 粘贴；0 键不算。
     * 用户 11-14：剪切挪到 5（复制 8 正上方、挨着全选 4），6 改成查找；手机上很少用保存。
     */
    val defaultT9Letters: Map<Char, Char> = mapOf(
        '1' to 'w', '2' to 'r', '3' to 'y',
        '4' to 'a', '5' to 'x', '6' to 'f',
        '7' to 'z', '8' to 'c', '9' to 'v',
    )

    fun t9Letter(digit: Char): Char? = defaultT9Letters[digit]

    fun resolveT9Letter(digit: Char, overrides: Map<Char, Char>): Char? {
        if (digit !in defaultT9Letters) return null
        val custom = overrides[digit]?.lowercaseChar()?.takeIf { it in 'a'..'z' }
        return custom ?: defaultT9Letters[digit]
    }

    fun parseT9Overrides(raw: String?): Map<Char, Char> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<Char, Char>()
        raw.split(',').forEach { entry ->
            val parts = entry.trim().split('=')
            if (parts.size == 2) {
                val d = parts[0].trim().singleOrNull()
                val l = parts[1].trim().singleOrNull()?.lowercaseChar()
                if (d != null && d in defaultT9Letters && l != null && l in 'a'..'z' && defaultT9Letters[d] != l) {
                    result[d] = l
                }
            }
        }
        return result
    }

    fun encodeT9Overrides(overrides: Map<Char, Char>): String =
        t9Digits.mapNotNull { d ->
            val l = overrides[d]?.lowercaseChar()?.takeIf { it in 'a'..'z' && defaultT9Letters[d] != it }
            l?.let { "$d=$it" }
        }.joinToString(",")

    /**
     * 全选、复制、剪切、粘贴、重做不发裸字母按键，走编辑面板同一条输入框动作：
     * - A/C/X/V 走 performContextMenuAction + 兜底，避开部分机型微信对裸 Ctrl+A 异常；
     * - Y（重做）在 Android 原生输入框认 Ctrl+Shift+Z 而非 Ctrl+Y，统一走 redo（Ctrl+Shift+Z）。
     */
    fun editingAction(letter: Char): String? = when (letter.lowercaseChar()) {
        'a' -> "select_all"
        'c' -> "copy"
        'x' -> "cut"
        'v' -> "paste"
        'y' -> "redo"
        else -> null
    }

    /** 和实体键盘一样：Ctrl 按下、字母按下抬起都带 Ctrl、Ctrl 抬起；由应用自己处理（复制、关标签页等）。 */
    fun keyEvents(letter: Char, now: Long): List<KeyEvent> {
        val lower = letter.lowercaseChar()
        require(lower in 'a'..'z')
        val code = KeyEvent.KEYCODE_A + (lower - 'a')
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        fun event(action: Int, keyCode: Int, metaState: Int) =
            KeyEvent(now, now, action, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
        return listOf(
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, meta),
            event(KeyEvent.ACTION_DOWN, code, meta),
            event(KeyEvent.ACTION_UP, code, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, 0),
        )
    }

    /**
     * Ctrl+回车的按键：输入框没有「发送」动作时交给应用自己发送（见 EnterKeyAction）。
     * 只给回车用；上面 Ctrl+A/C/X/V 走编辑面板、其他字母发按键的规则不变。
     */
    fun enterKeyEvents(now: Long): List<KeyEvent> {
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        fun event(action: Int, keyCode: Int, metaState: Int) =
            KeyEvent(now, now, action, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
        return listOf(
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, meta),
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, 0),
        )
    }

    /**
     * Ctrl+删除：按住 !@# 点删除键（用户 11-13：按住时就是真正的 Ctrl）。应用自己处理，系统输入框是删到上一个词的开头，
     * 和实体键盘一样；不认 Ctrl 的应用当普通删除。
     */
    fun backspaceKeyEvents(now: Long): List<KeyEvent> {
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        fun event(action: Int, keyCode: Int, metaState: Int) =
            KeyEvent(now, now, action, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
        return listOf(
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, meta),
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, 0),
        )
    }

    /** 终端里的 Shift+回车：Shift 按下、回车按下抬起都带 Shift、Shift 抬起，由终端自己处理。 */
    fun shiftEnterKeyEvents(now: Long): List<KeyEvent> {
        val meta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        fun event(action: Int, keyCode: Int, metaState: Int) =
            KeyEvent(now, now, action, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
        return listOf(
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, meta),
            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, meta),
            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0),
        )
    }

    /** 按住符号键点回车、拖到回车上松手：Ctrl+回车，发送（用户 11-03）。 */
    const val ENTER = '\n'
    const val ENTER_COMMAND = "ctrl:enter"
    /** 按住符号键点删除键：Ctrl+删除（用户 11-13）。 */
    const val BACKSPACE = '\b'
    const val BACKSPACE_COMMAND = "ctrl:backspace"
    /** 按住符号/数字键当 Ctrl 触发空格：默认切换中英文。 */
    const val SPACE = ' '
    const val SPACE_COMMAND = "ctrl:space"
    /** 按住 Shift 点回车、从 Shift 拖到回车上松手：Shift+回车，换行（用户 11-04）。 */
    const val SHIFT_ENTER_COMMAND = "shift:enter"

    /**
     * 键盘层按住 Ctrl 时自己的按键发来的目标字符 → 绑定表键名：
     * 空格/回车/删除、九键和假名的数字 '1'..'9'（`t9_<digit>`）、其余按小写字母。
     * 布局分派与键面解析共用这一处，九键数字键和假名数字键都按 `t9_<digit>` 查绑定。
     */
    fun keyIdFor(targetChar: Char): String = when (targetChar) {
        SPACE -> "space"
        ENTER -> "enter"
        BACKSPACE -> "delete"
        in '1'..'9' -> "t9_$targetChar"
        else -> targetChar.lowercaseChar().toString()
    }

    /**
     * 某按键默认的 Ctrl 触发动作：空格切中英文、回车 Ctrl+回车、删除 Ctrl+删除、
     * 九键数字按 [defaultT9Letters] 换成 Ctrl+字母、26 个字母都默认 Ctrl+该字母；其余不触发。
     */
    fun defaultBindingFor(keyId: String): String = when {
        keyId == "space" -> ACTION_TOGGLE_ASCII
        keyId == "enter" -> ENTER_COMMAND
        keyId == "delete" -> BACKSPACE_COMMAND
        keyId.startsWith("t9_") && keyId.length == 4 -> {
            val letter = defaultT9Letters[keyId[3]] ?: 'a'
            "ctrl:$letter"
        }
        keyId.length == 1 && keyId[0].lowercaseChar() in 'a'..'z' -> "ctrl:${keyId[0].lowercaseChar()}"
        else -> ACTION_NONE
    }

    /** 解析某按键最终生效的 Ctrl 绑定（优先统一绑定表，其次兼容旧版九键覆盖，最后回退默认）。 */
    fun resolveBinding(
        keyId: String,
        bindings: Map<String, String>,
        legacyT9Overrides: Map<Char, Char> = emptyMap(),
    ): String {
        val explicit = bindings[keyId]?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        if (keyId.startsWith("t9_") && keyId.length == 4) {
            legacyT9Overrides[keyId[3]]?.lowercaseChar()?.takeIf { it in 'a'..'z' }?.let { return "ctrl:$it" }
        }
        return defaultBindingFor(keyId)
    }

    /** 键面亮起 Ctrl 提示时显示的短文字（最多 2-3 字）；null 表示不展示用途文字。 */
    fun faceLabel(binding: String): String? = when {
        binding == ACTION_NONE || binding.isEmpty() -> null
        binding == ACTION_TOGGLE_ASCII -> "中/英"
        binding == ENTER_COMMAND -> "发送"
        binding == BACKSPACE_COMMAND -> "删词"
        binding == "select_all" -> "全选"
        binding == "copy" -> "复制"
        binding == "cut" -> "剪切"
        binding == "paste" -> "粘贴"
        binding == "undo" -> "撤销"
        binding == "clipboard" -> "剪贴板"
        binding == "home" -> "段首"
        binding == "end" -> "段尾"
        binding == "hide_keyboard" -> "收起"
        binding == "expand_candidates" -> "展开"
        binding == "radical_lookup" -> "拆字"
        binding.startsWith("text:") -> binding.removePrefix("text:").trim().take(2).takeIf { it.isNotEmpty() }
        else -> letterOf(binding)?.let(::label)
    }

    /** 设置页展示用的可读名称。 */
    fun bindingLabel(binding: String): String = when {
        binding == ACTION_NONE || binding.isEmpty() -> "不触发"
        binding == ACTION_TOGGLE_ASCII -> "切换中英文"
        binding == ENTER_COMMAND -> "发送 (Ctrl+回车)"
        binding == BACKSPACE_COMMAND -> "按词删除 (Ctrl+删除)"
        binding == "select_all" -> "全选"
        binding == "copy" -> "复制"
        binding == "cut" -> "剪切"
        binding == "paste" -> "粘贴"
        binding == "undo" -> "撤销"
        binding == "clipboard" -> "剪贴板历史"
        binding == "home" -> "段首"
        binding == "end" -> "段尾"
        binding == "hide_keyboard" -> "收起键盘"
        binding == "expand_candidates" -> "展开候选"
        binding == "radical_lookup" -> "拆字"
        binding.startsWith("text:") -> "文字「${binding.removePrefix("text:")}」"
        else -> letterOf(binding)?.let { ch ->
            val desc = label(ch)
            if (desc != null) "Ctrl+${ch.uppercaseChar()} ($desc)" else "Ctrl+${ch.uppercaseChar()}"
        } ?: binding
    }

    fun parseBindings(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val tab = line.indexOf('\t')
            if (tab > 0 && tab < line.length - 1) {
                val k = line.substring(0, tab).trim()
                val v = line.substring(tab + 1)
                if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
            }
        }
        return out
    }

    fun encodeBindings(bindings: Map<String, String>): String =
        bindings.entries
            .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() && '\t' !in k && '\n' !in k && '\n' !in v }
            .sortedBy { it.key }
            .joinToString("\n") { (k, v) -> "$k\t$v" }

    /** 键盘层经 [GestureAction.COMMAND] 传给服务的命令名。 */
    fun command(letter: Char): String = when (letter) {
        ENTER -> ENTER_COMMAND
        BACKSPACE -> BACKSPACE_COMMAND
        SPACE -> SPACE_COMMAND
        else -> "ctrl:${letter.lowercaseChar()}"
    }
    fun letterOf(command: String): Char? =
        command.removePrefix("ctrl:").takeIf { command.startsWith("ctrl:") && it.length == 1 && it[0] in 'a'..'z' }?.get(0)
}
