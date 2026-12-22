package com.kingzcheung.xime.ui.settings

/**
 * 「搜索条目的落点在页面上对得上吗」的源码静态分析器（第二单门禁）。
 *
 * 落点类型合法（[SettingsPlaceTest]）不等于落点正确：索引写「主键盘按键区 › 外观 › 字体显示」，
 * 可那一项其实只在别的页上渲染时，类型校验照样通过。本分析器不编译、不跑界面，
 * 只读 ui/settings 下的 Kotlin 源码，算出每个 [SettingsPlace] 的页面分支实际能渲染出哪些定位名，
 * 再交给 [audit] 与索引里的落点互相对照（见 SettingsPlaceGateTest）。
 *
 * 定位名从哪来（规则都以「代码里真的会注册成搜索锚点」为准，显示用文案不算）：
 * 1. 可注册锚点的组件：`settingsSearchAnchor(key)` 直调，以及把它当作参数的组件——
 *    StudioPanelCard（title + searchKeys）、StudioSwitchRow / StudioSliderRow（title + searchAliases）、
 *    StudioJumpLinkRow / KeyEditorJumpRow、SettingsSection / SettingsItem / SettingsToggleItem /
 *    SettingsChoiceRow（searchKey，默认取 title）。规则不写死清单，而是在源码上迭代推导：
 *    函数体里把某个参数原样交给已知锚点组件（含 `(listOf(标题) + 别名列表).fold(…) { …, key -> acc.settingsSearchAnchor(key) }`
 *    写法、参数默认值取另一个参数），该函数就也是锚点组件；调它时那个参数上的字符串字面量
 *    （含 `if (…) "甲" else "乙"` 与同函数内 `val` 字面量）算定位名。
 * 2. 归属：从 SpatialZoneSettingsScreen 里 `when (zone)` 的真实分支出发，落到四个分区内容体，
 *    再按主标签（`when (tabKey)` 或 `if (tabKey == "…") … else …`）与三组子标签（`when (subTabKey)` /
 *    `when (activeSub)`）的字符串分支切开；每个分支从它直接调用的函数出发做调用可达（传递闭包）。
 *    主标签 keys 的 `zhuyin` 只走路由、界面不画芯片，且「注音」芯片锚点与「注音键盘对齐排列」都在 zhuyin 分支之外，
 *    所以 keys 与 keys:zhuyin 用同一份 keys 标签整块的可达集合。
 * 3. 放弃判定的边界（宁可不归，也不误归）：
 *    - 函数名在 ui/settings 里重名（如 SettingsChoiceChip 两个重载）时不跟进去，记进 [Result.ambiguousCallees]；
 *    - 在别的目录定义（keyboard 包、框架组件）或库函数的被调名不跟进去，首字母大写的记进 [Result.unknownCallees]；
 *    - 标题是拼接/循环产品（如 `chipAnchor`、来自数据的 title）的注册不产出名字；
 *    - 被多个子标签共用的组件，在每个可达的落点都算可达，门禁按「声明落点也在可达集合里」判，不要求唯一。
 * 4. 参数敏感的一种特例：`InputExperienceSettings(parts = …)` 用 `if (InputExperiencePart.X in parts) { … }` 分块，
 *    同一次调用只渲染传入的那几块。不看出参的话，按键与手势标签会「看见」只有「键盘上显示的字」才有的「按键字号」。
 *    这里在调用点解析 `setOf(…)` 字面量，只把命中的分块算进来；传的是别的变量、解析不出时按「全算」处理（偏保守）。
 */
internal object SettingsPlaceScanner {
    /** 分析结果。[reach] 含全部锚点组件；[rowReach] 只含设置行类组件（不含面板/分组/跳转行），供反向补漏用。 */
    data class Result(
        val reach: Map<SettingsPlace, Set<String>>,
        val rowReach: Map<SettingsPlace, Set<String>>,
        val unknownCallees: Set<String>,
        val ambiguousCallees: Set<String>,
        val notes: List<String>,
    )

    /** 索引对照结果：[violations] 是能明确算出只在别的落点可达的条目；[unplacedNames] 是在分区页里找不到归属的名字。 */
    data class Audit(val violations: List<PlaceViolation>, val unplacedNames: Set<String>)

    data class PlaceViolation(val title: String, val declared: SettingsPlace, val name: String, val actualPlaces: Set<SettingsPlace>)

    /** 索引里 place != null 的条目与其声明落点的可达集合对照。 */
    fun audit(entries: List<SettingsSearchEntry>, reach: Map<SettingsPlace, Set<String>>): Audit {
        val violations = mutableListOf<PlaceViolation>()
        val unplaced = mutableSetOf<String>()
        for (entry in entries) {
            val place = entry.place ?: continue
            val names = listOfNotNull(entry.anchor, entry.section).distinct()
            if (names.isEmpty()) continue
            val mine = reach[place].orEmpty()
            for (name in names) {
                if (name in mine) continue
                val holders = reach.filterValues { name in it }.keys.toSet()
                if (holders.isEmpty()) unplaced += name
                else violations += PlaceViolation(entry.title, place, name, holders)
            }
        }
        return Audit(violations, unplaced)
    }

    /** 人可读的落点写法：`分区/主标签` 或 `分区/主标签/子标签`。 */
    fun placeLabel(place: SettingsPlace): String =
        listOfNotNull(place.zone.key, place.primary, place.sub).joinToString("/")

    // ------------------------------------------------------------------ 源码读入与词法

    /** 搜索框架本身不是设置页：定义 settingsSearchAnchor 与索引，不当页面参与可达分析。 */
    private val EXCLUDED_FILES = setOf("SettingsSearch.kt", "SettingsSearchExempt.kt")

    private const val KIND_ONE = "one"
    private const val KIND_LIST = "list"

    fun scan(files: Map<String, String>): Result {
        val src = files.filterKeys { it !in EXCLUDED_FILES }
        val all = src.flatMap { (f, s) -> functions(f, s) }
        val byName = all.groupBy { it.name }
        val unique = byName.filterValues { it.size == 1 }.mapValues { it.value.single() }
        val ambiguous = byName.filterValues { it.size > 1 }.keys

        val registrars = deriveRegistrars(unique)
        val report = Report()
        val reach = mutableMapOf<SettingsPlace, Set<String>>()
        val rowReach = mutableMapOf<SettingsPlace, Set<String>>()
        val notes = mutableListOf<String>()
        val screen = src["SpatialZoneSettingsScreen.kt"]
        if (screen == null) {
            notes += "缺 SpatialZoneSettingsScreen.kt，无法归属分区页内容"
            return Result(reach, rowReach, report.unknownCallees, report.ambiguousCallees, notes)
        }
        val model = DispatchModel(screen, unique, ambiguous, report)
        if (!model.parse()) {
            notes += "分区屏里找不到含 PreeditZoneBody 的 when (zone) 分支，归属结果为空"
            return Result(reach, rowReach, report.unknownCallees, report.ambiguousCallees, notes)
        }
        val rowSkip = setOf("StudioPanelCard", "StudioSwitchRow", "StudioSliderRow", "SettingsSection", "StudioJumpLinkRow", "KeyEditorJumpRow")
        val rowRegistrars = registrars.filterKeys { it !in rowSkip }
        for (place in model.allPlaces()) {
            reach[place] = model.reachOne(place, registrars)
            rowReach[place] = model.reachOne(place, rowRegistrars)
        }
        notes += model.notes
        return Result(reach, rowReach, report.unknownCallees, report.ambiguousCallees, notes)
    }

    private class Report {
        val unknownCallees = mutableSetOf<String>()
        val ambiguousCallees = mutableSetOf<String>()
    }

    private class Fn(val file: String, val name: String, val params: List<String>, val defaults: Map<String, String>, val start: Int, val body: String)
    private class ArgCall(val start: Int, val named: Map<String, String>, val positional: List<String>)
    private class Spec(val kind: String, val param: String)
    private class Registrar(val params: List<String>, val defaults: Map<String, String>, val specs: MutableList<Spec>)

    private val FUN = Regex("""\bfun\s+(?:[\w.<>]+\.)?(\w+)\s*\(""")
    private val PARAM = Regex("""^(?:vararg\s+)?(\w+)\s*:""")
    private val ANNOTATION = Regex("""@\w+(\([^)]*\))?\s*""")
    private val BODY = Regex("""\s*(:\s*[^{=]+)?\s*([{=])""")
    private val NEXT_DECL = Regex("""\n\s*(?:@|internal |private |fun |val |class |object )""")
    private val DECL_BEFORE = Regex("""fun\s+(?:[\w.<>]+\.)?${'$'}""")
    /** 命名参数 `名 = 表达式`。手写扫描，不用带 .* 的正则：表达式是长 lambda 时正则递归会爆栈。 */
    private fun namedArg(a: String): Pair<String, String>? {
        if (a.isEmpty() || !(a[0].isLetter() || a[0] == '_')) return null
        var j = 1
        while (j < a.length && (a[j].isLetterOrDigit() || a[j] == '_')) j++
        val name = a.substring(0, j)
        while (j < a.length && a[j].isWhitespace()) j++
        if (j >= a.length || a[j] != '=' || a.getOrNull(j + 1) == '=') return null
        return name to a.substring(j + 1).trim()
    }
    private val IDENT = Regex("""^[A-Za-z_]\w*${'$'}""")

    private fun functions(file: String, s: String): List<Fn> {
        val out = mutableListOf<Fn>()
        for (m in FUN.findAll(s)) {
            if (inCommentOrString(s, m.range.first)) continue
            val open = m.range.last
            val close = findClose(s, open)
            if (close < 0) continue
            val params = mutableListOf<String>()
            val defaults = mutableMapOf<String, String>()
            for (a in splitArgs(s.substring(open + 1, close))) {
                val a2 = ANNOTATION.replace(a, "").trim()
                val pm = PARAM.find(a2) ?: continue
                val pname = pm.groupValues[1]
                params += pname
                val dv = defaultExpr(a2.substringAfter(':', ""))
                if (dv != null) defaults[pname] = dv.trim()
            }
            val head = BODY.find(s, close + 1)?.takeIf { it.range.first == close + 1 } ?: continue
            val text = if (head.groupValues[2] == "{") {
                val b = head.range.last
                val e = findClose(s, b)
                s.substring(b, if (e < 0) s.length else e + 1)
            } else {
                val b = head.range.last + 1
                val e = NEXT_DECL.find(s, b)?.range?.first ?: s.length
                s.substring(b, minOf(e + 1, s.length))
            }
            out += Fn(file, m.groupValues[1], params, defaults, head.range.last + if (head.groupValues[2] == "{") 0 else 1, text)
        }
        return out
    }

    /** 参数声明里 `:` 之后的那段，有顶层 `=`（不是 ==、!=、<=、>=、->）时取等号右边。 */
    private fun defaultExpr(rest: String): String? {
        var depth = 0
        var j = 0
        while (j < rest.length) {
            val c = rest[j]
            when (c) {
                '"' -> { j = skipString(rest, j); continue }
                '(' , '[' , '{' -> depth++
                ')' , ']' , '}' -> depth--
                '=' -> if (depth == 0) {
                    val next = rest.getOrNull(j + 1)
                    val prev = rest.getOrNull(j - 1)
                    if (next != '=' && prev != null && prev !in "=!<>-+") return rest.substring(j + 1)
                }
            }
            j++
        }
        return null
    }

    private fun skipString(s: String, at: Int): Int {
        if (s.startsWith("\"\"\"", at)) {
            val end = s.indexOf("\"\"\"", at + 3)
            return if (end < 0) s.length else end + 3
        }
        var j = at + 1
        while (j < s.length && s[j] != '"') {
            when {
                s[j] == '\\' -> j += 2
                s.startsWith("\${", j) -> j = findClose(s, j + 1).let { if (it < 0) s.length else it + 1 }
                else -> j++
            }
        }
        return j + 1
    }

    private fun skipChar(s: String, at: Int): Int {
        var j = at + 1
        while (j < s.length && s[j] != '\'') j += if (s[j] == '\\') 2 else 1
        return j + 1
    }

    private fun findClose(s: String, open: Int): Int {
        var depth = 0
        var j = open
        while (j < s.length) {
            val c = s[j]
            when {
                c == '"' -> { j = skipString(s, j); continue }
                c == '\'' -> { j = skipChar(s, j); continue }
                s.startsWith("//", j) -> { j = s.indexOf('\n', j).let { if (it < 0) s.length else it }; continue }
                s.startsWith("/*", j) -> { j = s.indexOf("*/", j).let { if (it < 0) s.length else it + 2 }; continue }
                c == '(' || c == '[' || c == '{' -> depth++
                c == ')' || c == ']' || c == '}' -> { depth--; if (depth == 0) return j }
            }
            j++
        }
        return -1
    }

    private fun splitArgs(a: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        var j = 0
        while (j < a.length) {
            val c = a[j]
            when {
                c == '"' -> { val e = skipString(a, j).coerceAtMost(a.length); cur.append(a, j, e); j = e; continue }
                c == '\'' -> { val e = skipChar(a, j).coerceAtMost(a.length); cur.append(a, j, e); j = e; continue }
                a.startsWith("//", j) -> { j = a.indexOf('\n', j).let { if (it < 0) a.length else it }; continue }
                a.startsWith("/*", j) -> { j = a.indexOf("*/", j).let { if (it < 0) a.length else it + 2 }; continue }
                c == '(' || c == '[' || c == '{' -> depth++
                c == ')' || c == ']' || c == '}' -> depth--
            }
            if (c == ',' && depth == 0) { out += cur.toString().trim(); cur.clear() } else cur.append(c)
            j++
        }
        if (cur.isNotBlank()) out += cur.toString().trim()
        return out
    }

    /** 粗看位置是否在注释或字符串里：只看这一行，同 SettingsRowScanner。 */
    private fun inCommentOrString(s: String, at: Int): Boolean {
        val lineStart = s.lastIndexOf('\n', at - 1) + 1
        val before = s.substring(lineStart, at)
        val trimmed = before.trimStart()
        if (trimmed.startsWith("*") || trimmed.startsWith("/*")) return true
        var quotes = 0
        var i = 0
        while (i < before.length) {
            if (before[i] == '\\') { i += 2; continue }
            if (before[i] == '"') quotes++
            if (quotes % 2 == 0 && before.startsWith("//", i)) return true
            i++
        }
        return quotes % 2 == 1
    }

    private fun calls(s: String, name: String, member: Boolean = false): List<ArgCall> {
        val pattern = if (member) Regex("\\." + Regex.escape(name) + "\\s*\\(")
        else Regex("(?<![A-Za-z0-9_.])" + Regex.escape(name) + "\\s*\\(")
        val out = mutableListOf<ArgCall>()
        for (m in pattern.findAll(s)) {
            if (inCommentOrString(s, m.range.first)) continue
            if (DECL_BEFORE.containsMatchIn(s.substring(maxOf(0, m.range.first - 40), m.range.first))) continue
            val open = m.range.last
            val close = findClose(s, open)
            if (close < 0) continue
            val named = mutableMapOf<String, String>()
            val positional = mutableListOf<String>()
            for (a in splitArgs(s.substring(open + 1, close))) {
                val nm = namedArg(a)
                if (nm != null) named[nm.first] = nm.second else positional += a
            }
            out += ArgCall(m.range.first, named, positional)
        }
        return out
    }

    // ------------------------------------------------------------------ 字面量

    private val LITERAL = Regex("""^"((?:[^"\\${'$'}]|\\.)*)"${'$'}""")
    private val IF_LITERALS = Regex("""^if\s*\(.*\)\s*"((?:[^"\\${'$'}]|\\.)*)"\s*else\s*"((?:[^"\\${'$'}]|\\.)*)"${'$'}""", RegexOption.DOT_MATCHES_ALL)

    private fun unescape(s: String): String = s.replace("\\\"", "\"").replace("\\\\", "\\")

    /** 写死的字：一个字符串，或 `if (…) "甲" else "乙"`；拼出来的（含 `$` 模板）返回 null。 */
    private fun literalSingle(expr: String): List<String>? {
        val e = expr.trim()
        // 带重复组的正则遇到很长的表达式会递归爆栈；标题/分组名不可能这么长。
        if (e.length > 400) return null
        LITERAL.matchEntire(e)?.let { return listOf(unescape(it.groupValues[1])) }
        IF_LITERALS.matchEntire(e)?.let { return listOf(unescape(it.groupValues[1]), unescape(it.groupValues[2])) }
        return null
    }

    private val LIST_OF = Regex("""listOf\s*\((.*)\)""", RegexOption.DOT_MATCHES_ALL)
    private val EMPTY_LIST = Regex("""emptyList\s*\(\s*\)""")

    /** `listOf("甲", "乙")` 或 `emptyList()`；其中有非字面量元素返回 null。 */
    private fun literalList(expr: String): List<String>? {
        val e = expr.trim()
        if (EMPTY_LIST.matchEntire(e) != null) return emptyList()
        if (e.length > 2000) return null
        val m = LIST_OF.matchEntire(e) ?: return null
        val out = mutableListOf<String>()
        for (a in splitArgs(m.groupValues[1])) {
            val ls = literalSingle(a) ?: return null
            out += ls
        }
        return out
    }

    /** 同一段文本里前面 `val 名字 = …` 的右边（如 `val title = if (dark) "深色遮罩" else "浅色遮罩"`）。 */
    private fun localValue(localText: String, at: Int, name: String): String? {
        val prefix = localText.substring(0, at.coerceIn(0, localText.length))
        val rx = Regex("""\bval\s+${Regex.escape(name)}\s*=\s*([^\n]+)""")
        return rx.findAll(prefix).lastOrNull()?.groupValues?.get(1)?.trim()
    }

    // ------------------------------------------------------------------ 锚点组件推导（不动点）

    private val LIST_PLUS = Regex("""listOf\(\s*(\w+)\s*\)\s*\+\s*(\w+)""")

    /**
     * 从 `settingsSearchAnchor` 出发迭代推导所有锚点组件：谁的参数原样流进已知锚点组件的锚点参数，
     * 谁就是锚点组件。只跟唯一命名的函数（重名的放弃，宁可不认）。
     */
    private fun deriveRegistrars(unique: Map<String, Fn>): Map<String, Registrar> {
        val registrars = mutableMapOf(
            "settingsSearchAnchor" to Registrar(listOf("key"), emptyMap(), mutableListOf(Spec(KIND_ONE, "key")))
        )
        var changed = true
        var rounds = 0
        while (changed && rounds < 8) {
            changed = false
            rounds++
            for ((name, fn) in unique) {
                val text = fn.body
                // 标题 + 别名列表一起注册：`(listOf(title) + searchKeys).fold(…) { acc, key -> acc.settingsSearchAnchor(key) }`
                if (".settingsSearchAnchor(" in text) {
                    val lm = LIST_PLUS.find(text)
                    if (lm != null && lm.groupValues[1] in fn.params && lm.groupValues[2] in fn.params && name !in registrars) {
                        val reg = Registrar(fn.params, fn.defaults, mutableListOf())
                        reg.specs += Spec(KIND_ONE, lm.groupValues[1])
                        reg.specs += Spec(KIND_LIST, lm.groupValues[2])
                        registrars[name] = reg
                        changed = true
                    }
                }
                for ((rname, reg) in registrars.toList()) {
                    if (rname == name) continue
                    for (c in calls(text, rname, member = rname == "settingsSearchAnchor")) {
                        for (sp in reg.specs.toList()) {
                            val expr = resolveValue(reg, c, sp.param)?.trim() ?: continue
                            if (!IDENT.matches(expr) || expr !in fn.params) continue
                            val own = registrars.getOrPut(name) { Registrar(fn.params, fn.defaults, mutableListOf()) }
                            if (own.specs.none { it.kind == sp.kind && it.param == expr }) {
                                own.specs += Spec(sp.kind, expr)
                                changed = true
                            }
                        }
                    }
                }
            }
        }
        return registrars
    }

    /** 调用点上某个参数实际拿到的表达式：显式实参优先，没传就看默认值（默认值是另一个参数名时沿过去）。 */
    private fun resolveValue(reg: Registrar, call: ArgCall, pname: String, seen: Set<String> = emptySet()): String? {
        if (pname in seen) return null
        call.named[pname]?.let { return it }
        val idx = reg.params.indexOf(pname)
        if (idx >= 0 && idx < call.positional.size) return call.positional[idx]
        val d = reg.defaults[pname] ?: return null
        if (IDENT.matches(d) && d in reg.params) return resolveValue(reg, call, d, seen + pname)
        return d
    }

    // ------------------------------------------------------------------ 调用可达（含 parts 分块）

    private class Guard(val part: String, val param: String, val start: Int, val end: Int)

    private val IF_OPEN = Regex("""\bif\s*\(""")
    private val GUARD_COND = Regex("""InputExperiencePart\.(\w+)\s+in\s+(\w+)""")

    private fun guardSpans(text: String): List<Guard> {
        val out = mutableListOf<Guard>()
        for (m in IF_OPEN.findAll(text)) {
            if (inCommentOrString(text, m.range.first)) continue
            val open = m.range.last
            val close = findClose(text, open)
            if (close < 0) continue
            val gm = GUARD_COND.find(text.substring(open + 1, close)) ?: continue
            var k = close + 1
            while (k < text.length && text[k].isWhitespace()) k++
            if (k >= text.length || text[k] != '{') continue
            val e = findClose(text, k).let { if (it < 0) text.length - 1 else it }
            out += Guard(gm.groupValues[1], gm.groupValues[2], k, e + 1)
        }
        return out
    }

    private fun masked(text: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return text
        val chars = text.toCharArray()
        for (r in ranges) for (i in r.first..minOf(r.last, chars.size - 1)) if (chars[i] != '\n') chars[i] = ' '
        return String(chars)
    }

    private fun guardedParams(fn: Fn): Set<String> =
        guardSpans(fn.body).mapNotNull { if (it.param in fn.params) it.param else null }.toSet()

    /** 这个函数在给定 parts 绑定下真正会渲染的文本：没传入的分块整块抹掉。绑定为 null（不知道传了什么）时全算。 */
    private fun effective(fn: Fn, bindings: Map<String, Set<String>?>): String {
        val hide = mutableListOf<IntRange>()
        for (g in guardSpans(fn.body)) {
            if (g.param !in fn.params) continue
            val bd = bindings[g.param]
            if (bd != null && g.part !in bd) hide += g.start..(g.end - 1)
        }
        return masked(fn.body, hide)
    }

    private val SET_OF = Regex("""setOf\s*\((.*)\)""", RegexOption.DOT_MATCHES_ALL)
    private val PART_NAME = Regex("""InputExperiencePart\.(\w+)""")

    /** 调用点传给 parts 的集合：`setOf(A, B)` 解析成集合；是调用方自己的同绑定参数就沿过去；其余无法判定返回 null。 */
    private fun evalParts(expr: String?, caller: Fn?, bindings: Map<String, Set<String>?>): Set<String>? {
        if (expr == null) return null
        val e = expr.trim()
        SET_OF.matchEntire(e)?.let { m ->
            val parts = mutableSetOf<String>()
            for (a in splitArgs(m.groupValues[1])) {
                val pm = PART_NAME.find(a) ?: return null
                parts += pm.groupValues[1]
            }
            return parts
        }
        if (caller != null && IDENT.matches(e) && bindings.containsKey(e)) return bindings[e]
        return null
    }

    private val IDENT_CALL = Regex("""(?<![A-Za-z0-9_.])([A-Za-z_]\w*)\s*\(""")
    private val KEYWORDS = setOf("if", "when", "for", "while", "return", "catch", "fun", "try", "else", "in", "is", "as", "do", "by", "throw", "super", "this", "synchronized", "with")

    private fun calleeCalls(text: String): List<Pair<String, ArgCall>> {
        val out = mutableListOf<Pair<String, ArgCall>>()
        for (m in IDENT_CALL.findAll(text)) {
            val name = m.groupValues[1]
            if (name in KEYWORDS) continue
            if (inCommentOrString(text, m.range.first)) continue
            if (DECL_BEFORE.containsMatchIn(text.substring(maxOf(0, m.range.first - 40), m.range.first))) continue
            val open = m.range.last
            val close = findClose(text, open)
            if (close < 0) continue
            val named = mutableMapOf<String, String>()
            val positional = mutableListOf<String>()
            for (a in splitArgs(text.substring(open + 1, close))) {
                val nm = namedArg(a)
                if (nm != null) named[nm.first] = nm.second else positional += a
            }
            out += name to ArgCall(m.range.first, named, positional)
        }
        return out
    }

    /** 给一段文本里所有已知锚点组件的调用的锚点参数取值，得到写死的定位名。 */
    private fun literalAnchorsIn(text: String, registrars: Map<String, Registrar>, localText: String?): Set<String> {
        val out = mutableSetOf<String>()
        for ((rname, reg) in registrars) {
            if (rname == "settingsSearchAnchor") {
                if (".settingsSearchAnchor" !in text) continue
            } else if (rname !in text) continue
            for (c in calls(text, rname, member = rname == "settingsSearchAnchor")) {
                for (sp in reg.specs) {
                    var expr = resolveValue(reg, c, sp.param)?.trim() ?: continue
                    if (IDENT.matches(expr)) {
                        if (localText == null) continue
                        expr = localValue(localText, c.start, expr) ?: continue
                    }
                    if (sp.kind == KIND_ONE) literalSingle(expr)?.let { out += it }
                    else literalList(expr)?.let { out += it }
                }
            }
        }
        return out
    }

    private class Closurer(
        private val unique: Map<String, Fn>,
        private val ambiguous: Set<String>,
        private val report: Report,
    ) {
        private class Node(val fn: Fn, val bindings: Map<String, Set<String>?>)

        private fun enqueue(name: String, call: ArgCall, caller: Fn?, bindings: Map<String, Set<String>?>, work: ArrayDeque<Node>) {
            val g = unique[name]
            if (g != null) {
                val gp = guardedParams(g)
                val nb: Map<String, Set<String>?> = if (gp.isEmpty()) emptyMap() else {
                    val m = mutableMapOf<String, Set<String>?>()
                    val greg = Registrar(g.params, g.defaults, mutableListOf())
                    for (p in gp) m[p] = evalParts(resolveValue(greg, call, p), caller, bindings)
                    m
                }
                work.addLast(Node(g, nb))
            } else if (name in ambiguous) {
                report.ambiguousCallees += name
            } else if (name.isNotEmpty() && name[0].isUpperCase()) {
                report.unknownCallees += name
            }
        }

        private fun nodeKey(n: Node): String =
            n.fn.file + "#" + n.fn.start + "|" + n.bindings.entries.sortedBy { it.key }
                .joinToString(",") { it.key + "=" + (it.value?.sorted()?.joinToString("+") ?: "?") }

        /** 从若干段分支文本出发，收集它们直接注册的定位名 + 所调函数（传递闭包）能注册的定位名。 */
        fun collect(startTexts: List<String>, registrars: Map<String, Registrar>): Set<String> {
            val names = mutableSetOf<String>()
            val seen = mutableSetOf<String>()
            val work = ArrayDeque<Node>()
            for (t in startTexts) {
                names += literalAnchorsIn(t, registrars, null)
                for ((cname, c) in calleeCalls(t)) enqueue(cname, c, null, emptyMap(), work)
            }
            while (work.isNotEmpty()) {
                val n = work.removeLast()
                val key = nodeKey(n)
                if (!seen.add(key)) continue
                val eff = effective(n.fn, n.bindings)
                names += literalAnchorsIn(eff, registrars, eff)
                for ((cname, c) in calleeCalls(eff)) enqueue(cname, c, n.fn, n.bindings, work)
            }
            return names
        }
    }

    // ------------------------------------------------------------------ 分派分支解析

    private class Dispatch(
        val kind: String,                 // when | if
        val cond: String,                 // 分派变量
        val label: String?,               // if 分派的显式分支值
        val branches: List<Pair<String, String>>,  // when 的 (标签, 分支体)，标签为字符串值、else 或 SettingsZone 名
        val b1: String?,                  // if 分派真分支体
        val b2: String?,                  // if 分派 else 分支体
        val start: Int,
        val end: Int,                     // 整个分派语句的起止（抹除时用）
    )

    private val LABEL_ELSE = Regex("""else\s*->""")
    private val LABEL_STR = Regex("""\"((?:[^\"\\${'$'}]|\\.)*)\"\s*->""")
    private val LABEL_ZONE = Regex("""SettingsZone\.(\w+)\s*->""")

    private fun anchored(reg: Regex, s: String, pos: Int): MatchResult? {
        val m = reg.find(s, pos) ?: return null
        return if (m.range.first == pos) m else null
    }

    private fun labelAt(block: String, pos: Int): Pair<String, Int>? {
        anchored(LABEL_ELSE, block, pos)?.let { return "else" to it.range.last + 1 }
        anchored(LABEL_STR, block, pos)?.let { return it.groupValues[1] to it.range.last + 1 }
        anchored(LABEL_ZONE, block, pos)?.let { return it.groupValues[1] to it.range.last + 1 }
        return null
    }

    /** 把 `when` 的大括号内文按顶层的「标签 ->」切成 (标签, 分支体)。 */
    private fun scanBranches(block: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var i = 0
        var depth = 0
        var curLabel: String? = null
        var curStart = 0
        while (i < block.length) {
            val c = block[i]
            if (depth == 0) {
                val lab = labelAt(block, i)
                if (lab != null && (i == 0 || block[i - 1] in "\n\r\t ,{")) {
                    if (curLabel != null) out += curLabel to block.substring(curStart, i).trim()
                    curLabel = lab.first
                    curStart = lab.second
                    i = lab.second
                    continue
                }
            }
            when (c) {
                '"' -> { i = skipString(block, i); continue }
                '\'' -> { i = skipChar(block, i); continue }
                '(' , '[' , '{' -> depth++
                ')' , ']' , '}' -> depth--
            }
            if (block.startsWith("//", i)) {
                val e = block.indexOf('\n', i)
                i = if (e < 0) block.length else e
                continue
            }
            if (block.startsWith("/*", i)) {
                val e = block.indexOf("*/", i)
                i = if (e < 0) block.length else e + 2
                continue
            }
            i++
        }
        if (curLabel != null) out += curLabel to block.substring(curStart).trim()
        return out
    }

    private fun keywordAt(s: String, i: Int, kw: String): Boolean {
        if (!s.startsWith(kw, i)) return false
        if (i > 0 && (s[i - 1].isLetterOrDigit() || s[i - 1] == '_')) return false
        val j = i + kw.length
        if (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_')) return false
        return true
    }

    private fun skipWs(s: String, from: Int): Int {
        var k = from
        while (k < s.length && s[k].isWhitespace()) k++
        return k
    }

    private val IF_EQ_LITERAL = Regex("(\\w+)\\s*==\\s*\"([^\"]+)\"")

    /** 区域文本顶层（括号深度 0）的第一条分派语句。 */
    private fun findTopDispatch(text: String): Dispatch? {
        val n = text.length
        var i = if (text.startsWith("{")) 1 else 0
        var depth = 0
        while (i < n) {
            val c = text[i]
            when {
                c == '"' -> { i = skipString(text, i); continue }
                c == '\'' -> { i = skipChar(text, i); continue }
                text.startsWith("//", i) -> { val e = text.indexOf('\n', i); i = if (e < 0) n else e; continue }
                text.startsWith("/*", i) -> { val e = text.indexOf("*/", i); i = if (e < 0) n else e + 2; continue }
            }
            if (depth == 0) {
                if (keywordAt(text, i, "when")) {
                    val j = skipWs(text, i + 4)
                    if (j < n && text[j] == '(') {
                        val close = findClose(text, j)
                        if (close > 0) {
                            val cond = text.substring(j + 1, close).trim()
                            val k = skipWs(text, close + 1)
                            if (k < n && text[k] == '{') {
                                val end = findClose(text, k)
                                if (end > 0) {
                                    return Dispatch("when", cond, null, scanBranches(text.substring(k + 1, end)), null, null, i, end + 1)
                                }
                            }
                        }
                    }
                }
                if (keywordAt(text, i, "if")) {
                    val j = skipWs(text, i + 2)
                    if (j < n && text[j] == '(') {
                        val close = findClose(text, j)
                        if (close > 0) {
                            val cond = text.substring(j + 1, close).trim()
                            val m = IF_EQ_LITERAL.matchEntire(cond)
                            if (m != null) {
                                val k = skipWs(text, close + 1)
                                if (k < n && text[k] == '{') {
                                    val end = findClose(text, k)
                                    if (end > 0) {
                                        val b1 = text.substring(k + 1, end)
                                        var b2: String? = null
                                        var spanEnd = end + 1
                                        if (text.startsWith("else", skipWs(text, end + 1))) {
                                            val r2 = skipWs(text, skipWs(text, end + 1) + 4)
                                            if (r2 < n && text[r2] == '{') {
                                                val e2 = findClose(text, r2)
                                                if (e2 > 0) {
                                                    b2 = text.substring(r2 + 1, e2)
                                                    spanEnd = e2 + 1
                                                }
                                            }
                                        }
                                        return Dispatch("if", m.groupValues[1], m.groupValues[2], emptyList(), b1, b2, i, spanEnd)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            when (c) {
                '(' , '[' , '{' -> depth++
                ')' , ']' , '}' -> depth--
            }
            i++
        }
        return null
    }

    /** 分派与可达模型：从分区屏的 zone 分派一路切到子标签，按落点给出可达集合。 */
    private class DispatchModel(
        private val screen: String,
        private val unique: Map<String, Fn>,
        ambiguous: Set<String>,
        private val report: Report,
    ) {
        val notes = mutableListOf<String>()
        private var primary = mutableMapOf<Pair<String, String>, String>()                    // (zone, primary) -> 分支文本
        private val subTexts = mutableMapOf<Triple<String, String, String?>, String>()       // (zone, primary, sub|null) -> 区域文本
        private val closure = Closurer(unique, ambiguous, report)

        /** 与 settingsZone 结构一致的全部合法落点（主标签 + 各子键，含只走路由的子键）。 */
        fun allPlaces(): List<SettingsPlace> = SettingsZone.entries.flatMap { zone ->
            SettingsZoneStructure.tabs(zone).flatMap { tab ->
                listOf(SettingsPlace(zone, tab.key)) + tab.subKeys.map { SettingsPlace(zone, tab.key, it) }
            }
        }

        /** 解析分区屏分派；找不到关键的 when (zone) 或 PREEDIT 内容体时返回 false。 */
        fun parse(): Boolean {
            // 1) 分区屏里真正那一处 `when (zone)`：PREEDIT 分支调 PreeditZoneBody
            var zoneBranches: List<Pair<String, String>>? = null
            for (m in Regex("""when\s*\(\s*zone\s*\)\s*\{""").findAll(screen)) {
                if (inCommentOrString(screen, m.range.first)) continue
                val open = m.range.last
                val end = findClose(screen, open)
                if (end < 0) continue
                val br = scanBranches(screen.substring(open + 1, end))
                if (br.any { it.first == "PREEDIT" && "PreeditZoneBody" in it.second }) { zoneBranches = br; break }
            }
            val zb = zoneBranches ?: return false
            val entries = mutableMapOf<SettingsZone, Fn>()
            for ((label, text) in zb) {
                val zone = SettingsZone.entries.firstOrNull { it.name == label } ?: continue
                val callees = calleeCalls(text).mapNotNull { unique[it.first] }.distinctBy { it.file to it.start }
                if (callees.isNotEmpty()) entries[zone] = callees.first()
            }
            // 2) 每个分区的主标签分支
            for (zone in SettingsZone.entries) {
                val entry = entries[zone]
                if (entry == null) {
                    notes += "分区 ${zone.key} 没有找到内容体函数"
                    continue
                }
                val text = entry.body
                val tabs = SettingsZoneStructure.tabs(zone).map { it.key }
                val d = findTopDispatch(text)
                val branchMap: Map<String, String> = if (d == null || d.cond == "zone") tabs.associateWith { text }
                else if (d.kind == "when") assignBranches(
                    tabs,
                    d.branches.filter { it.first != "else" && it.first in tabs }.associate { it.first to it.second },
                    d.branches.firstOrNull { it.first == "else" }?.second,
                )
                else assignBranches(tabs, mapOf((d.label ?: "") to (d.b1 ?: "")), d.b2)
                for ((tab, t) in branchMap) primary[zone.key to tab] = t
            }
            // 3) 三组带子标签的主标签：再切一层
            for (zone in SettingsZone.entries) {
                for (tab in SettingsZoneStructure.tabs(zone)) {
                    val text = primary[zone.key to tab.key] ?: continue
                    val subTabs = SettingsZoneStructure.subTabs(zone, tab.key).map { it.key }
                    if (subTabs.isEmpty()) {
                        for (sub in tab.subKeys) subTexts[Triple(zone.key, tab.key, sub)] = text
                        subTexts[Triple(zone.key, tab.key, null)] = text
                        continue
                    }
                    val split = splitSubBranches(text, subTabs)
                    if (split == null) {
                        notes += "${placeLabel(SettingsPlace(zone, tab.key))} 找不到子标签分派（when subTabKey / when activeSub），整块按同一集合处理"
                        for (sub in tab.subKeys) subTexts[Triple(zone.key, tab.key, sub)] = text
                        subTexts[Triple(zone.key, tab.key, null)] = text
                        continue
                    }
                    for (sub in tab.subKeys) subTexts[Triple(zone.key, tab.key, sub)] = split[sub] ?: text
                    subTexts[Triple(zone.key, tab.key, null)] = text
                }
            }
            return true
        }

        private fun assignBranches(keys: List<String>, explicit: Map<String, String>, elseBody: String?): Map<String, String> {
            val out = linkedMapOf<String, String>()
            for (k in keys) out[k] = explicit[k] ?: elseBody ?: ""
            return out
        }

        /** 一个带子标签的主标签里找出第二层分派（可能在下一级内容体函数里），返回子标签 key -> 区域文本。 */
        private fun splitSubBranches(pregion: String, subTabs: List<String>): Map<String, String>? {
            val direct = findTopDispatch(pregion)
            val d: Dispatch
            val prefix: String
            if (direct != null && direct.cond != "tabKey" && direct.cond != "zone") {
                d = direct
                prefix = masked(pregion, listOf(direct.start..(direct.end - 1)))
            } else {
                // 分支体只是一句对内容体函数的调用（KeyboardFunctionTabBody / SoundHapticVisualTabBody）：进去找它顶层分派
                var found: Dispatch? = null
                var pfx = ""
                val callees = calleeCalls(pregion).mapNotNull { unique[it.first] }.distinctBy { it.file to it.start }
                for (f in callees) {
                    val dd = findTopDispatch(f.body)
                    if (dd != null) {
                        found = dd
                        pfx = masked(f.body, listOf(dd.start..(dd.end - 1)))
                        break
                    }
                }
                if (found == null) return null
                d = found
                prefix = pfx
            }
            val explicit = mutableMapOf<String, String>()
            var elseBody: String? = null
            if (d.kind == "when") {
                for ((label, t) in d.branches) {
                    if (label == "else") elseBody = t
                    else if (label in subTabs) explicit[label] = t
                }
            } else {
                val l = d.label
                if (l != null && l in subTabs) explicit[l] = d.b1.orEmpty()
                elseBody = d.b2
            }
            val out = mutableMapOf<String, String>()
            for ((k, t) in assignBranches(subTabs, explicit, elseBody)) out[k] = prefix + "\n" + t
            return out
        }

        /** 按落点取区域文本：子标签页取该子标签分支；无子标签主标签取整块；只走路由的子键取整块。 */
        private fun regionTexts(place: SettingsPlace): List<String> {
            val zk = place.zone.key
            val subTabs = SettingsZoneStructure.subTabs(place.zone, place.primary).map { it.key }
            val sub = place.sub
            return when {
                subTabs.isEmpty() || sub == null -> listOf(subTexts[Triple(zk, place.primary, null)].orEmpty())
                subTabs.any { it == sub } -> listOf(subTexts[Triple(zk, place.primary, sub)].orEmpty())
                else -> listOf(subTexts[Triple(zk, place.primary, null)].orEmpty())
            }
        }

        fun reachOne(place: SettingsPlace, regs: Map<String, Registrar>): Set<String> =
            closure.collect(regionTexts(place), regs)
    }
}
