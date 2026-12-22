package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 落点门禁（第二单）：分区条目写明的落点，得和页面上真实所在的标签页对得上。
 *
 * [SettingsPlaceTest] 只保证落点类型合法（分区、主标签、子标签都在声明里），落点写错页照样通过。
 * 这里按页面源码算「每个落点能渲染出哪些定位名」（[SettingsPlaceScanner]），再看索引：
 * - 正向：每条分区条目的锚点（及分组）必须在其声明落点的可达集合里；能算出它只在别的落点可达就失败，
 *   并报出条目名、声明落点、名字与实际可达落点。
 * - 反向：分区页上的设置行定位名，必须被某条分区条目的标题/定位名/分组覆盖（动态、旧页面与故意不搜的走下面例外表）。
 * - 无法判定的名字（跨目录、旧页面、动态拼接）不进失败判定，但列出来并设数量上限：
 *   解析器整体失灵时，「认不出所以不报错」会先被自检和上限拦住。
 *
 * 不改索引、不改页面：源码实际归属与索引不一致时，只把事实报给主代理，由主代理裁决。
 */
class SettingsPlaceGateTest {
    private val files by lazy {
        val dir = File("src/main/java/com/kingzcheung/xime/ui/settings")
        dir.listFiles { f -> f.extension == "kt" }!!.associate { it.name to it.readText() }
    }
    private val result by lazy { SettingsPlaceScanner.scan(files) }
    private val zoneEntries by lazy { SettingsSearchIndex.filter { it.place != null } }
    private val rowKeys by lazy { SettingsRowScanner.scan(files).mapNotNull { it.key }.toSet() }

    private fun place(zone: SettingsZone, primary: String, sub: String? = null) = SettingsPlace(zone, primary, sub)
    private fun label(p: SettingsPlace) = SettingsPlaceScanner.placeLabel(p)
    private fun holders(name: String): Set<SettingsPlace> = result.reach.filterValues { name in it }.keys.toSet()

    /** 去掉了「主标签级并集」这类汇总落点（有子标签却没写子标签的落点），只留页面上真实的一页。 */
    private fun leafHolders(name: String): Set<SettingsPlace> =
        holders(name).filterNot { it.sub == null && SettingsZoneStructure.subTabs(it.zone, it.primary).isNotEmpty() }.toSet()

    // ------------------------------------------------------------------ 自检：解析器认出了页面

    @Test fun scannerSeesEveryValidPlaceAndTheKeyNames() {
        val expected = SettingsZone.entries.flatMap { z ->
            SettingsZoneStructure.tabs(z).flatMap { t ->
                listOf(place(z, t.key)) + t.subKeys.map { place(z, t.key, it) }
            }
        }.toSet()
        assertEquals("结构声明的每个合法落点都要算到", expected, result.reach.keys)
        assertTrue("分派解析出现异常（子标签切不开等）：${result.notes}", result.notes.isEmpty())
        for ((p, names) in result.reach) assertTrue("${label(p)} 一个定位名都没认出来，解析器可能失灵", names.isNotEmpty())

        // 上一单修正过的名字：落到页面上真实所在的那一页，且只在该页可达。「按键字号」另有一份在
        // InputExperienceSettings 的「键盘上显示的字」分块里，靠 parts 分块过滤，不该算到按键与手势头上。
        assertEquals(setOf(place(SettingsZone.KEYBOARD, "skin", "font")), leafHolders("按键字号"))
        assertEquals(setOf(place(SettingsZone.PREEDIT, "function")), leafHolders("显示纠错标记"))
        assertEquals(setOf(place(SettingsZone.KEYBOARD, "function", "glide")), leafHolders("中文 26 键滑行输入"))
        // 注意：「双拼编码显示全拼」除了预编辑 › 功能，还在 主键盘 › 功能 › 26 键与双拼 里渲染
        // （SpatialZoneSettingsScreen.kt 的 26 键与双拼专属功能块调 DoublePinyinRawPreeditToggle，
        //   与 PreeditZoneBody 的功能分支调的是同一个组件），所以它不是唯一落点。详情见汇报「待裁决」。
        assertEquals(
            setOf(place(SettingsZone.PREEDIT, "function"), place(SettingsZone.KEYBOARD, "function", "qwerty")),
            leafHolders("双拼编码显示全拼"),
        )
        assertTrue("「单键音效」应在 主键盘 › 布局 可达", place(SettingsZone.KEYBOARD, "keys") in holders("单键音效"))
        assertTrue("「每页候选词数」应在 候选 › 候选显示 可达", place(SettingsZone.CANDIDATE, "display") in holders("每页候选词数"))
        // 遮罩两条的锚点标题是函数里的 `if (dark) "深色遮罩" else "浅色遮罩"` 局部 val，解析器要认得出。
        assertTrue("「浅色遮罩」应在 外观 › 贴图配置 可达", place(SettingsZone.KEYBOARD, "skin", "image") in holders("浅色遮罩"))
        assertTrue("「深色遮罩」应在 外观 › 贴图配置 可达", place(SettingsZone.KEYBOARD, "skin", "image") in holders("深色遮罩"))
    }

    @Test fun unresolvedAndAmbiguousCalleesAreListedNotSwallowed() {
        // 解析器放弃判定的范围要留清单，别默默放过：跨目录/库函数名首字母大写的记在 unknownCallees，
        // 重名函数（跟进去会认错）记在 ambiguousCallees。数量上限防止解析器退化后「什么都没认出来」。
        assertTrue("被调名清单太少，可能没跟进源码：${result.unknownCallees.size}", result.unknownCallees.size > 20)
        assertTrue("被调名清单（无法判定的名字都列在这里，供人工核对）：\n" + result.unknownCallees.sorted().joinToString("\n"),
            result.unknownCallees.size <= 250)
        assertTrue("重名函数清单（跟进去会认错，所以放弃）：${result.ambiguousCallees}",
            "SettingsChoiceChip" in result.ambiguousCallees && result.ambiguousCallees.size <= 40)
    }

    // ------------------------------------------------------------------ 正向：索引声明的落点要对得上页面

    @Test fun everyZoneEntryCanReachItsDeclaredPlace() {
        assertTrue("分区块的条目太少：${zoneEntries.size}", zoneEntries.size > 150)
        val audit = SettingsPlaceScanner.audit(zoneEntries, result.reach)
        val report = audit.violations.joinToString("\n") {
            "「${it.title}」声明在 ${label(it.declared)}，但「${it.name}」只在 ${it.actualPlaces.map(::label).sorted()} 可达"
        }
        assertTrue("这些分区条目的锚点/分组只在别的落点可达，声明落点与页面实际对不上：\n$report", audit.violations.isEmpty())
        // 无法判定的名字（跨目录、只在旧页面组件里、动态拼接）不进失败判定，但列出来并设上限。
        assertTrue("分区条目里有名字在分区页里找不到归属（跨目录/旧页面/动态），请核对清单：\n" +
            audit.unplacedNames.sorted().joinToString("\n"), audit.unplacedNames.size <= 3)
    }

    @Test fun gateRejectsEntriesDeclaredAtAWrongPlace() {
        // 不是永远通过的橡皮图章：把一条真实条目改到错的落点，对照函数必须判失败并指出实际位置。
        val entry = SettingsSearchIndex.single { it.title == "按键字号" }
        val wrongPlace = place(SettingsZone.KEYBOARD, "function", "glide")
        val wrong = entry.copy(place = wrongPlace)
        val audit = SettingsPlaceScanner.audit(listOf(wrong), result.reach)
        assertEquals("改错落点后应恰好报一条违例：${audit.violations}", 1, audit.violations.size)
        val v = audit.violations.single()
        assertEquals("按键字号", v.title)
        assertEquals(wrongPlace, v.declared)
        assertEquals("按键字号", v.name)
        assertFalse("声明落点不在实际可达落点里", wrongPlace in v.actualPlaces)
        assertTrue("实际可达落点应指出 外观 › 字体显示：${v.actualPlaces.map(::label)}",
            place(SettingsZone.KEYBOARD, "skin", "font") in v.actualPlaces)

        // 原条目在正确落点下不报违例，且不被归进「找不到归属」。
        val ok = SettingsPlaceScanner.audit(listOf(entry), result.reach)
        assertTrue("正确落点不该报违例：${ok.violations}", ok.violations.isEmpty())
        assertTrue(ok.unplacedNames.isEmpty())

        // 分组（section）写错页也要报出来：预编辑 › 功能 的「拼音纠错与双拼编码」挪去 外观 › 字体显示。
        val textEntry = SettingsSearchIndex.single { it.title == "显示纠错标记" }
        val wrongSection = textEntry.copy(place = place(SettingsZone.KEYBOARD, "skin", "font"))
        val audit2 = SettingsPlaceScanner.audit(listOf(wrongSection), result.reach)
        assertTrue("锚点与分组都在错的落点，应判失败", audit2.violations.isNotEmpty())
        assertTrue(audit2.violations.any { it.name == "显示纠错标记" && place(SettingsZone.PREEDIT, "function") in it.actualPlaces })
        assertTrue(audit2.violations.any { it.name == "拼音纠错与双拼编码" && place(SettingsZone.PREEDIT, "function") in it.actualPlaces })
    }

    // ------------------------------------------------------------------ 反向补漏：页面上的行要被分区条目覆盖

    @Test fun everyZoneRowAnchorIsCoveredByZoneEntry() {
        val zoneNames = zoneEntries.flatMap { listOfNotNull(it.title, it.anchor, it.section) }.toSet()
        val reachableRows = result.rowReach.values.flatten().toSet().intersect(rowKeys)
        assertTrue("可用于反查的行定位名太少，解析器可能失灵：${reachableRows.size}", reachableRows.size > 50)

        val missing = mutableListOf<String>()
        for ((p, names) in result.rowReach) {
            for (name in names) {
                if (name !in rowKeys) continue
                if (name in zoneNames || name in SettingsSearchExempt.rows || name in PENDING_VERIFY_ROW_ANCHORS) continue
                missing += "${label(p)} 上的设置行「$name」没有任何分区条目（title/anchor/section）覆盖"
            }
        }
        assertTrue("这些分区页上的设置行能被渲染出来，却没有分区条目指向它们：\n" +
            missing.distinct().joinToString("\n"), missing.isEmpty())

        // 例外表只放「索引里确实还没有分区条目」的行，条目被补上或行被删掉后这里要跟着删，防止表腐烂。
        val stale = PENDING_VERIFY_ROW_ANCHORS.keys.filter { it !in reachableRows || it in zoneNames || it in SettingsSearchExempt.rows }
        assertTrue("待核实例外表里这些已经不需要了，删掉：$stale", stale.isEmpty())
    }

    /**
     * 反向补漏的「待核实」例外表（不是不该搜，而是索引里目前只有指向旧页面的条目，没有任何分区条目覆盖它们）。
     * 这是全量跑下来发现的事实冲突：分区屏上确实渲染了这些设置行，但搜它们去的是旧页面。
     * 按工单要求不自行改索引，列在这里并写明理由，交主代理裁决；补上分区条目后删掉对应条目。
     */
    private val PENDING_VERIFY_ROW_ANCHORS: Map<String, String> = mapOf(
        "九键滑动动作" to "索引只有旧页面条目：九键与 14 键页的「九键滑动动作与左栏符号」「九键滑动动作」（SettingsSearch.kt），" +
            "分区屏 主键盘 › 布局 的九键页签上同名锚点在 KeyboardWorkspaceTabs 的 T9StudioTab 里（settingsSearchAnchor(\"九键滑动动作\")）。",
        "去掉 0 键，回车加高" to "索引只有旧页面 九键与 14 键 页的「去掉 0 键，回车加高」条目；" +
            "分区屏 主键盘 › 布局 的九键页签上同名锚点在 KeyboardWorkspaceTabs 的 T9StudioTab 里。",
        "拂动时显示方向圆盘" to "索引只有旧页面 九键与 14 键 页的「拂动时显示方向圆盘」条目；" +
            "分区屏 主键盘 › 布局 的九键页签上同名锚点在 KeyboardWorkspaceTabs 的 T9StudioTab 里。",
        "拂动选字母" to "索引只有旧页面 九键与 14 键 页的「拂动选字母」条目；" +
            "分区屏 主键盘 › 布局 的九键页签上同名锚点在 KeyboardWorkspaceTabs 的 T9StudioTab 里。",
        "笔画编码显示成 一丨丿丶乛" to "索引只有旧页面 九键与 14 键 页的「笔画编码显示成 一丨丿丶乛」条目；" +
            "分区屏 主键盘 › 布局 的笔画键盘页签上同名锚点在 KeyboardWorkspaceTabs 的 StrokeKeyboardStudioSection 里。",
        "连续联想" to "索引只有旧页面 智能 › 智能联想 页的「联想方式」条目（anchor = 连续联想）；" +
            "分区屏 候选栏与工具栏 › 联想与纠错 上同名锚点在 SpatialZoneSettingsScreen 的候选智选分支里，分区条目只补了「单次联想」。",
    )
}
