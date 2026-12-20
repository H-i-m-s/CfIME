package com.kingzcheung.xime.plugin.core.lua

import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.TwoArgFunction
import java.util.zip.GZIPInputStream

/**
 * 宿主内置只读拆字词典模块（`require("chaizi_data")`）：
 * - 字表：kfcd/chaizi（CC BY 3.0）+ BabelStone IDS 补全，共 27,818 字（8105 通用规范汉字除 12 个独体部件字外全覆盖，含 暃=日 非）。
 * - 读音与排序：`cyime_standard_chars.tsv`（8105 规范汉字优先排前）+ 常用偏旁读音与同形映射（水↔氵、人↔亻、手↔扌 等）。
 * 纯内存只读索引，供面板候选（`tool.panel_candidates: true`）或被动面板插件在 15 ms 热路径预算内查询。
 */
internal object BuiltinChaiziModule {
    private const val DIR = "/com/kingzcheung/xime/plugin/core/builtin/"

    data class Hit(val char: String, val partsDisplay: String)
    data class CharInfo(val parts: List<String>, val pinyin: String, val standard: Boolean)

    private class Index(
        val charCount: Int,
        val byKey: Map<String, List<String>>,
        val infoByChar: Map<String, CharInfo>,
        val charsBySyllable: Map<String, List<String>>,
        val validSyllables: Set<String>,
        val syllablesByT9: Map<String, List<String>>,
    )

    private fun toT9Digits(py: String): String {
        val sb = StringBuilder(py.length)
        for (c in py) {
            val d = when (c) {
                in "abc" -> '2'
                in "def" -> '3'
                in "ghi" -> '4'
                in "jkl" -> '5'
                in "mno" -> '6'
                in "pqrs" -> '7'
                in "tuv" -> '8'
                in "wxyz" -> '9'
                else -> return ""
            }
            sb.append(d)
        }
        return sb.toString()
    }

    /** 偏旁与正字双向归一：输入「水每」或「氵每」都能命中「海」。 */
    private val RADICAL_CANON: Map<String, String> = buildMap {
        val groups = listOf(
            listOf("氵", "水", "氺"),
            listOf("亻", "人", "入"),
            listOf("扌", "手", "龵"),
            listOf("忄", "心", "㣺"),
            listOf("讠", "言", "訁"),
            listOf("钅", "金", "釒"),
            listOf("饣", "食", "飠"),
            listOf("衤", "衣"),
            listOf("礻", "示"),
            listOf("灬", "火"),
            listOf("艹", "草", "艸"),
            listOf("⺮", "竹"),
            listOf("⻊", "足"),
            listOf("纟", "丝", "糸", "糹"),
            listOf("刂", "刀", "⺈"),
            listOf("阝", "耳", "阜", "邑"),
            listOf("犭", "犬"),
            listOf("牜", "牛", "⺧"),
            listOf("疒", "病"),
            listOf("辶", "辵", "走"),
            listOf("彳", "行"),
            listOf("彡", "三"),
            listOf("宀", "宝"),
            listOf("冖", "秃"),
            listOf("冫", "冰", "两点水"),
            listOf("罒", "网", "四"),
            listOf("王", "玉", "玊"),
            listOf("月", "肉"),
            listOf("攵", "文", "攴"),
            listOf("阝", "卩"),
        )
        for (g in groups) {
            val canon = g.first()
            for (item in g) if (!containsKey(item)) put(item, canon)
        }
    }

    // 偏旁读音表写成紧凑文本按行解析：近两百条 mapOf 直接铺在对象初始化里，
    // R8 之后的 <clinit> 会超出 dex 单方法 255 个寄存器的上限（实测 270）。
    private val EXTRA_RADICAL_READINGS: Map<String, List<String>> = run {
        val raw = """
            氵 shui san dian
            亻 ren dan
            扌 shou ti
            忄 xin shu
            讠 yan
            钅 jin
            饣 shi
            衤 yi
            礻 shi
            灬 huo dian si
            艹 cao
            ⺮ zhu
            ⻊ zu
            纟 si mi
            刂 dao li
            阝 er fu yi
            犭 quan fan
            牜 niu
            疒 bing
            辶 zou chuo zhi
            彳 chi shuang
            彡 shan san
            宀 bao mian
            冖 mi tu
            冫 bing liang
            凵 kan qian kuang
            匚 fang kuang
            厂 chang han
            广 guang
            罒 si wang
            攵 wen pu fan
            卩 jie dan
            厶 si
            勹 bao
            匕 bi
            十 shi
            卜 bu
            又 you
            口 kou
            囗 wei kou
            土 tu
            士 shi
            夂 zhi
            夕 xi
            大 da
            女 nv nu
            子 zi
            寸 cun
            小 xiao
            尸 shi
            山 shan
            工 gong
            己 ji
            巾 jin
            干 gan
            幺 yao
            廾 gong nong
            弋 yi
            弓 gong
            彐 ji shan
            戈 ge
            户 hu
            支 zhi
            斤 jin
            方 fang
            无 wu
            日 ri
            曰 yue ri
            月 yue
            木 mu
            欠 qian
            止 zhi
            歹 dai
            殳 shu
            毋 wu mu
            比 bi
            毛 mao
            氏 shi
            气 qi
            水 shui
            火 huo
            爪 zhao zhua
            父 fu
            片 pian
            牙 ya
            牛 niu
            犬 quan
            王 wang yu
            玉 yu
            瓜 gua
            瓦 wa
            甘 gan
            生 sheng
            用 yong
            田 tian
            疋 pi
            白 bai
            皮 pi
            皿 min
            目 mu
            矛 mao
            矢 shi
            石 shi
            示 shi
            禾 he
            穴 xue
            立 li
            竹 zhu
            米 mi
            糸 mi si
            缶 fou
            羊 yang
            羽 yu
            老 lao
            而 er
            耒 lei
            耳 er
            聿 yu
            肉 rou
            臣 chen
            自 zi
            至 zhi
            臼 jiu
            舌 she
            舟 zhou
            艮 gen
            色 se
            虍 hu
            虫 chong
            血 xue
            行 xing hang
            衣 yi
            西 xi
            见 jian
            角 jiao
            言 yan
            谷 gu
            豆 dou
            豕 shi
            贝 bei
            赤 chi
            走 zou
            足 zu
            身 shen
            车 che
            辛 xin
            辰 chen
            酉 you
            里 li
            金 jin
            长 chang zhang
            门 men
            隹 zhui
            雨 yu
            青 qing
            非 fei
            面 mian
            革 ge
            韦 wei
            音 yin
            页 ye
            风 feng
            飞 fei
            食 shi
            首 shou
            香 xiang
            马 ma
            骨 gu
            高 gao
            鬼 gui
            鱼 yu
            鸟 niao
            鹿 lu
            麦 mai
            麻 ma
            黄 huang
            黑 hei
            鼎 ding
            鼠 shu
            鼻 bi
            齐 qi
            齿 chi
            龙 long
            龟 gui
            一 yi heng
            丨 gun shu
            丿 pie
            丶 zhu dian
            乙 yi zhe
            乚 yin gou zhe
            亅 jue gou
        """.trimIndent()
        raw.lineSequence().associate { line ->
            val parts = line.split(' ')
            parts[0] to parts.drop(1)
        }
    }

    private fun codePoints(s: String): List<String> {
        val out = ArrayList<String>(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val len = Character.charCount(cp)
            val sub = s.substring(i, i + len)
            if (!sub[0].isWhitespace()) out.add(sub)
            i += len
        }
        return out
    }

    private fun canonKey(parts: List<String>): String =
        parts.joinToString("") { RADICAL_CANON[it] ?: it }

    private fun readGzipResource(name: String): String {
        val stream = BuiltinChaiziModule::class.java.getResourceAsStream(DIR + name)
            ?: return ""
        return GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private val index: Index by lazy {
        val standardText = readGzipResource("common8105.tsv.gz")
        val pinyinByChar = HashMap<String, MutableList<String>>(8500)
        val standardSet = HashSet<String>(8500)
        for (line in standardText.lineSequence()) {
            if (line.isEmpty() || line.startsWith("#")) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val ch = line.substring(0, tab).trim()
            val pyRaw = line.substring(tab + 1).trim()
            if (ch.isEmpty() || pyRaw.isEmpty()) continue
            standardSet.add(ch)
            val list = pinyinByChar.getOrPut(ch) { ArrayList(2) }
            for (py in pyRaw.split(',', ' ', '/')) {
                val p = py.trim().lowercase().replace("ü", "v")
                if (p.isNotEmpty()) {
                    if (p !in list) list.add(p)
                    val u = p.replace("v", "u")
                    if (u !in list) list.add(u)
                }
            }
        }
        for ((rad, pys) in EXTRA_RADICAL_READINGS) {
            val list = pinyinByChar.getOrPut(rad) { ArrayList(3) }
            for (p in pys) if (p !in list) list.add(p)
        }

        val chaiziText = readGzipResource("chaizi_data.tsv.gz")
        val rawMap = HashMap<String, MutableList<String>>(48000)
        val infoMap = HashMap<String, CharInfo>(30000)
        val usedComponents = HashSet<String>(4096)

        for (line in chaiziText.lineSequence()) {
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("--")) continue
            val cols = line.split('\t')
            if (cols.size < 2) continue
            val ch = cols[0].trim()
            if (ch.isEmpty() || ch.codePointAt(0) < 0x3400) continue
            val decompStrings = ArrayList<String>(cols.size - 1)
            for (idx in 1 until cols.size) {
                val rawParts = cols[idx].trim()
                if (rawParts.isEmpty()) continue
                decompStrings.add(rawParts)
                val parts = codePoints(rawParts)
                if (parts.size < 2) continue
                usedComponents.addAll(parts)
                val exactKey = parts.joinToString("")
                rawMap.getOrPut(exactKey) { ArrayList(2) }.let { if (ch !in it) it.add(ch) }
                val cKey = "C:" + canonKey(parts)
                rawMap.getOrPut(cKey) { ArrayList(2) }.let { if (ch !in it) it.add(ch) }
            }
            if (decompStrings.isNotEmpty() && !infoMap.containsKey(ch)) {
                val py = pinyinByChar[ch]?.joinToString(", ") ?: ""
                infoMap[ch] = CharInfo(decompStrings, py, ch in standardSet)
            }
        }

        fun tier(c: String): Int {
            if (c in standardSet) return 0
            val cp = c.codePointAt(0)
            return if (cp in 0x4E00..0x9FFF) 1 else 2
        }
        val comparator = Comparator<String> { a, b ->
            val ta = tier(a)
            val tb = tier(b)
            if (ta != tb) return@Comparator ta - tb
            a.compareTo(b)
        }
        val sortedByKey = HashMap<String, List<String>>(rawMap.size)
        for ((k, v) in rawMap) {
            sortedByKey[k] = v.sortedWith(comparator)
        }

        val bySyl = HashMap<String, MutableList<String>>(512)
        val validSyls = HashSet<String>(512)
        for (comp in usedComponents) {
            val pys = HashSet<String>(4)
            pinyinByChar[comp]?.let { pys.addAll(it) }
            RADICAL_CANON[comp]?.let { canon -> pinyinByChar[canon]?.let { pys.addAll(it) } }
            for (py in pys) {
                validSyls.add(py)
                val list = bySyl.getOrPut(py) { ArrayList(8) }
                if (comp !in list) list.add(comp)
            }
        }
        for (list in bySyl.values) {
            list.sortWith(comparator)
        }
        val byT9 = HashMap<String, MutableList<String>>(256)
        for (syl in validSyls) {
            val digits = toT9Digits(syl)
            if (digits.isNotEmpty()) byT9.getOrPut(digits) { ArrayList(4) }.add(syl)
        }

        Index(infoMap.size, sortedByKey, infoMap, bySyl, validSyls, byT9)
    }

    /** 按部件汉字串查合成字（如 `"日非"` → `["暃"]`，`"氵每"` 或 `"水每"` → `["海", ...]`）。 */
    fun queryParts(partsText: String, limit: Int = 20): List<Hit> {
        val parts = codePoints(partsText)
        if (parts.size < 2) return emptyList()
        val idx = index
        val exactKey = parts.joinToString("")
        val cKey = "C:" + canonKey(parts)
        val seen = LinkedHashSet<String>()
        idx.byKey[exactKey]?.let { seen.addAll(it) }
        idx.byKey[cKey]?.let { seen.addAll(it) }
        if (seen.isEmpty()) return emptyList()
        val label = parts.joinToString("+")
        return seen.take(limit).map { ch ->
            val actualParts = idx.infoByChar[ch]?.parts?.firstOrNull()?.split(' ')?.filter { it.isNotEmpty() }?.joinToString("+") ?: label
            Hit(ch, actualParts)
        }
    }

    /** 把无空格或带空格/隔音符的拼音串切成最多 5 个合法部件音节组合（优先长音节）。 */
    internal fun segmentSyllables(raw: String): List<List<String>> {
        val cleaned = raw.trim().lowercase().replace("'", " ").replace("ü", "v")
        if (cleaned.isEmpty()) return emptyList()
        val valid = index.validSyllables
        if (' ' in cleaned) {
            val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
            return if (tokens.size >= 2 && tokens.all { it in valid }) listOf(tokens) else emptyList()
        }
        if (!cleaned.all { it in 'a'..'z' } || cleaned.length > 24) return emptyList()
        val results = ArrayList<List<String>>(4)
        fun dfs(pos: Int, acc: MutableList<String>) {
            if (results.size >= 4) return
            if (pos == cleaned.length) {
                if (acc.size >= 2) results.add(acc.toList())
                return
            }
            if (acc.size >= 5) return
            val maxLen = minOf(6, cleaned.length - pos)
            for (len in maxLen downTo 1) {
                val sub = cleaned.substring(pos, pos + len)
                if (sub in valid) {
                    acc.add(sub)
                    dfs(pos + len, acc)
                    acc.removeAt(acc.lastIndex)
                }
            }
        }
        dfs(0, ArrayList(4))
        return results
    }

    /** 按拼音（如 `"ri fei"`、`"rifei"`、`"shui mei"` 或九键数字串 `"74334"`）查合成字，8105 规范字与基本区排前。 */
    fun queryPinyin(pinyinText: String, limit: Int = 20): List<Hit> {
        val idx = index
        val trimmed = pinyinText.trim()
        if (trimmed.length in 2..16 && trimmed.all { it in '2'..'9' }) {
            return queryT9Digits(trimmed, limit)
        }
        val segs = segmentSyllables(pinyinText)
        if (segs.isEmpty()) return emptyList()
        return searchCanonBuckets(segs.map { syls ->
            syls.map { idx.charsBySyllable[it] ?: emptyList() }
        }, limit)
    }

    private fun queryT9Digits(digits: String, limit: Int): List<Hit> {
        val idx = index
        val t9Segs = ArrayList<List<String>>(4)
        fun dfs(pos: Int, acc: MutableList<String>) {
            if (t9Segs.size >= 4) return
            if (pos == digits.length) {
                if (acc.size in 2..4) t9Segs.add(acc.toList())
                return
            }
            if (acc.size >= 4) return
            val maxLen = minOf(6, digits.length - pos)
            for (len in maxLen downTo 1) {
                val sub = digits.substring(pos, pos + len)
                if (idx.syllablesByT9.containsKey(sub)) {
                    acc.add(sub)
                    dfs(pos + len, acc)
                    acc.removeAt(acc.lastIndex)
                }
            }
        }
        dfs(0, ArrayList(4))
        if (t9Segs.isEmpty()) return emptyList()
        val bucketGroups = t9Segs.map { seg ->
            seg.map { d ->
                val combined = ArrayList<String>(16)
                for (syl in idx.syllablesByT9[d].orEmpty()) {
                    idx.charsBySyllable[syl]?.let { combined.addAll(it) }
                }
                combined
            }
        }
        return searchCanonBuckets(bucketGroups, limit)
    }

    private fun searchCanonBuckets(groups: List<List<List<String>>>, limit: Int): List<Hit> {
        val idx = index
        val out = LinkedHashMap<String, Hit>()
        for (compLists in groups) {
            if (compLists.isEmpty() || compLists.any { it.isEmpty() }) continue
            // 收集各位置部件的规范代表（避免同偏旁重复笛卡尔积爆炸）
            val canonLists = compLists.map { list ->
                val seenCanon = LinkedHashSet<String>()
                for (c in list) {
                    seenCanon.add(RADICAL_CANON[c] ?: c)
                    if (seenCanon.size >= 48) break
                }
                seenCanon.toList()
            }
            fun search(depth: Int, keyAcc: StringBuilder) {
                if (out.size >= limit * 2) return
                if (depth == canonLists.size) {
                    val hits = idx.byKey["C:$keyAcc"] ?: return
                    for (ch in hits) {
                        if (!out.containsKey(ch)) {
                            val comment = idx.infoByChar[ch]?.parts?.firstOrNull()?.split(' ')?.filter { it.isNotEmpty() }?.joinToString("+") ?: ""
                            out[ch] = Hit(ch, comment)
                        }
                    }
                    return
                }
                val prevLen = keyAcc.length
                for (canon in canonLists[depth]) {
                    keyAcc.append(canon)
                    search(depth + 1, keyAcc)
                    keyAcc.setLength(prevLen)
                    if (out.size >= limit * 2) return
                }
            }
            search(0, StringBuilder())
        }
        val std = idx.infoByChar
        fun hitTier(h: Hit): Int {
            if (std[h.char]?.standard == true) return 0
            val cp = h.char.codePointAt(0)
            return if (cp in 0x4E00..0x9FFF) 1 else 2
        }
        return out.values.sortedWith(Comparator { a, b ->
            hitTier(a) - hitTier(b)
        }).take(limit)
    }

    fun charInfo(ch: String): CharInfo? = index.infoByChar[ch.trim()]

    fun createLuaTable(): LuaTable {
        val t = LuaTable()
        t.set("count", LuaValue.valueOf(index.charCount))
        t.set("byParts", object : TwoArgFunction() {
            override fun call(arg1: LuaValue, arg2: LuaValue): LuaValue {
                val q = if (arg1.isstring()) arg1.tojstring() else ""
                val lim = (if (arg2.isint()) arg2.toint() else 20).coerceIn(1, 50)
                val arr = LuaTable()
                queryParts(q, lim).forEachIndexed { i, hit ->
                    val item = LuaTable()
                    item.set("text", LuaValue.valueOf(hit.char))
                    item.set("comment", LuaValue.valueOf(hit.partsDisplay))
                    arr.set(i + 1, item)
                }
                return arr
            }
        })
        t.set("byPinyin", object : TwoArgFunction() {
            override fun call(arg1: LuaValue, arg2: LuaValue): LuaValue {
                val q = if (arg1.isstring()) arg1.tojstring() else ""
                val lim = (if (arg2.isint()) arg2.toint() else 20).coerceIn(1, 50)
                val arr = LuaTable()
                queryPinyin(q, lim).forEachIndexed { i, hit ->
                    val item = LuaTable()
                    item.set("text", LuaValue.valueOf(hit.char))
                    item.set("comment", LuaValue.valueOf(hit.partsDisplay))
                    arr.set(i + 1, item)
                }
                return arr
            }
        })
        t.set("info", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val q = if (arg.isstring()) arg.tojstring() else ""
                val info = charInfo(q) ?: return LuaValue.NIL
                val res = LuaTable()
                val partsArr = LuaTable()
                info.parts.forEachIndexed { i, p -> partsArr.set(i + 1, LuaValue.valueOf(p)) }
                res.set("parts", partsArr)
                res.set("pinyin", LuaValue.valueOf(info.pinyin))
                res.set("standard", LuaValue.valueOf(info.standard))
                return res
            }
        })
        return t
    }
}
