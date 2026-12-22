package com.kingzcheung.xime.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.BackgroundMotionPreferences
import com.kingzcheung.xime.settings.FrostedGlassPreferences
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.theme.CustomImageTheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 搜索落点的行为门禁（第三单）：索引里每条带落点的分区条目，按真实点开流程（先登记请求、再创建目标分区页），
 * 页面要真的把请求认领掉（请求清空、目标锚点或分组出现在页面上）。
 *
 * 与静态门禁的分工：SettingsPlaceGateTest 按源码分支算「这个名字在该落点可达」，
 * 这里真在 Robolectric 里组合 SpatialZoneSettingsScreen 并推进主时钟，验证运行期（LaunchedEffect 切标签、
 * 请求到期、锚点 register/claim）实际跑得通。
 *
 * 夹具（@Before，所有测试统一）把「依赖开关/已存值才出现」的条目前提打开，见 [fixtures]；打开不了的
 * （依赖硬件通道、互斥的另一种用户状态）写进 [STATE_EXCEPTIONS] 并写上理由与上限；
 * 读源码确认请求在声明落点认领不到的结构性缺口写进 [STRUCTURAL_GAPS]，不改生产代码或索引去掩盖。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "zh-rCN-w411dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsZoneSearchJumpTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    companion object {
        /** 点开结果后推进的主时钟：跨过 360ms 等待（SEARCH_SETTLE_MS）+ 一帧认领 + 切标签/展开折叠组的重组，远小于 8s 过期。 */
        private const val SETTLE_MS = 1_000L

        private const val MAX_STATE_EXCEPTIONS = 10
        private const val MAX_STRUCTURAL_GAPS = 5

        /**
         * 依赖用户状态/机型硬件、在统一夹具下无法同时满足（或根本满足不了）的条目：title → 理由。
         * 数量上限 [MAX_STATE_EXCEPTIONS]；表里的条目必须仍在索引的分区条目里（[exceptionTablesStayHonest]）。
         */
        private val STATE_EXCEPTIONS: Map<String, String> = mapOf(
            "拼音显示改正后的读音" to
                "只在编码样式不是「气泡」（line/block/strip）时渲染；夹具保持默认气泡样式以覆盖「拼音气泡不透明度」，两种状态互斥",
            "× 连候选一起关" to
                "只在候选栏右端键选「经典」（CandidateRightKey.CLOSE）时渲染；夹具保持默认展开态以覆盖「显示 ‹ 取消键」「关联想用 ⊗」，两种状态互斥",
            "按键振动档位" to
                "只在厂商触感通道给出 Stepped(levels>=2) 的机型上渲染；测试 JVM 探测不到厂商通道（hapticTune=null），与机型绑定",
            "长按振动档位" to
                "只在厂商触感通道给出 Stepped(levels>=2) 的机型上渲染；测试 JVM 探测不到厂商通道（hapticTune=null），与机型绑定",
            "按键振动振幅" to
                "只在厂商触感通道为 Continuous（如 MIUI 通道探测可用）的机型上渲染；测试 JVM 探测不到厂商通道",
            "长按振动振幅" to
                "只在厂商触感通道为 Continuous（如 MIUI 通道探测可用）的机型上渲染；测试 JVM 探测不到厂商通道",
            "左右滑动选字母" to
                "锚点只在 14 键 / 自定义布局页签的「左右滑动选字母」行；夹具当前方案是 26 键形态，只在当前方案为 14 键或自定义布局时出现",
            "笔画去掉 0 键，回车加高" to
                "锚点只在笔画键盘页签；夹具当前方案不是笔画键盘，只在当前方案为笔画键盘时出现",
            "注音键盘对齐排列" to
                "夹具未启用注音方案：索引锚点「注音键盘对齐排列」只在 SchemaManager 启用 cyime_zhuyin 后的「数字键盘」卡里注册；" +
                    "同一页签上开关芯片的锚点实际注册为「注音角标符号」",
        )

        /**
         * 读源码确认「搜索请求在声明落点认领不到」的结构性缺口（不是环境依赖）：title → 理由。
         * 这些条目的锚点只注册在按键预览里点中对应功能键后才显示的面板里，而 keys 页签的搜索请求处理没有按这些标题选中该键，
         * 默认停在字母 A 的面板上；不改生产代码修不了，交主代理裁决。数量上限 [MAX_STRUCTURAL_GAPS]。
         */
        private val STRUCTURAL_GAPS: Map<String, String> = mapOf(
            "空格键长按与手势行为" to
                "锚点只在 SpaceKeyPanel（按键预览点中空格键才显示）里注册；QwertyStudioTab 对搜索请求不选空格键，默认停在字母 A 面板",
            "删除键其他行为" to
                "锚点只在 DeleteKeyPanel（点中删除键才显示）里注册；搜索请求不选删除键",
            "Shift 锁定与分词行为" to
                "锚点只在 ShiftKeyPanel（点中 Shift 键才显示）里注册；搜索请求不选 Shift 键",
            "长按语言键行为与触发时长" to
                "锚点只在 LanguageKeyPanel（点中语言键才显示）里注册；搜索请求不选语言键",
            "回车键发送与换行行为" to
                "锚点只在 EnterKeyPanel（点中回车键才显示）里注册；搜索请求不选回车键",
        )
    }

    @Before fun fixtures() {
        resetSearchRequest()
        KeyboardThemes.initFromConfig(context)
        // 编码显示：默认显示在候选栏、开编码预览、样式保持默认气泡（拼音位置/靠哪边/声调/气泡不透明度都在这一态下渲染）。
        SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
        SettingsPreferences.setShowPreeditPreview(context, true)
        SettingsPreferences.setPreeditStyle(context, SettingsPreferences.PREEDIT_STYLE_BUBBLE)
        // 候选栏：打开左右滑展开候选，使「左右滑展开距离」渲染；默认右端键仍是 EXPAND，使「显示 ‹ 取消键」「关联想用 ⊗」渲染。
        SettingsPreferences.setCandidateSwipeExpand(context, true)
        // 按键音打开：音量大小 / 按键音色 / 录屏时包含按键音 及「移动光标时播放按键音」都在这一态下渲染。
        SettingsPreferences.setSoundEnabled(context, true)
        // 触感选「自定义启用」：按键抬起振动在非 disabled 时渲染，振动滑条在 enabled 时渲染。
        SettingsPreferences.setHapticMode(context, "enabled")
        // 数字行打开：LayoutAndSymbolsExtras 的「数字行和字母一样高」才渲染。
        SettingsPreferences.setNumberRowEnabled(context, true)
        // 智能联想打开：「单次联想」芯片才渲染。
        SettingsPreferences.setSmartPredictionEnabled(context, true)
        // 玻璃 + 液态玻璃打开：「液态玻璃强度」才渲染。
        FrostedGlassPreferences.saveProfiles(context, FrostedGlassPreferences.readProfiles(context).withEnabled(true))
        SettingsPreferences.setGlassLiquid(context, true)
        // 长按空格选「语音开关」且键上滑动 = 键盘滑动：渲染「上滑取消」与光标灵敏度/振动/按键音行。
        updateInputPreferences(context) { prefs ->
            prefs.copy(gesture = prefs.gesture.copy(
                spaceHold = SpaceHoldAction.VOICE_TOGGLE,
                cursorGesture = CursorGestureMode.KEYBOARD,
            ))
        }
        // 自定义样式写入彩色字体配色模式开关：「彩色字体配色模式」才渲染。
        KeyCustomStyleStore.save(
            context,
            KeyCustomStyleStore.load(context).withTypography { it.copy(overrideColorFont = true) },
        )
        // 底部诊断行非空：「底部诊断」才渲染。
        SettingsPreferences.setKeyboardBottomDiagnostic(context, "底部诊断（测试夹具）")
        SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_KEY, true).apply()
        prepareCustomImageBackground()
    }

    @After fun clearFixtures() {
        resetSearchRequest()
        File(SchemaManager.getRimeDir(context), "themes").listFiles()
            ?.filter { it.name.startsWith("custom-keyboard-bg-") }?.forEach { it.delete() }
        SettingsPreferences.getPrefsPublic(context).edit().clear().commit()
        KeyboardThemes.initFromConfig(context)
    }

    /** 背景图片与动态背景夹具：「用自己的图片」「深色专用背景图」「浅/深色遮罩」「动态背景」「动态效果」在贴图配置页渲染。 */
    private fun prepareCustomImageBackground() {
        val themesDir = File(SchemaManager.getRimeDir(context), "themes").apply { mkdirs() }
        val bitmap = Bitmap.createBitmap(64, 40, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(0xFF3B4C9B.toInt())
        File(themesDir, "custom-keyboard-bg-1.jpg").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        bitmap.recycle()
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString("custom_theme_image_src", "themes/custom-keyboard-bg-1.jpg")
            .putString("custom_theme_image_base", "soft_blue")
            .commit()
        BackgroundMotionPreferences.setEnabled(context, true)
        KeyboardThemes.reload(context)
        SettingsPreferences.setKeyboardTheme(context, CustomImageTheme.ID)
    }

    private fun resetSearchRequest() {
        // keys 为空的索引条目会把请求置空，借此在两个测试/两条条目之间清掉残留请求。
        SettingsSearchFocus.open(SettingsSearchEntry("", "", "", anchor = null))
        assertTrue(SettingsSearchFocus.request == null)
    }

    private fun zoneEntries(zone: SettingsZone): List<SettingsSearchEntry> =
        SettingsSearchIndex.filter { entry ->
            val place = entry.place
            place != null && place.zone == zone &&
                (entry.anchor != null || entry.section != null) &&
                entry.title !in STATE_EXCEPTIONS && entry.title !in STRUCTURAL_GAPS
        }

    private fun entriesForPrimary(zone: SettingsZone, primary: String): List<SettingsSearchEntry> =
        zoneEntries(zone).filter { it.place?.primary == primary }

    private fun hasAnchorTag(key: String): Boolean =
        rule.onAllNodesWithTag("settings-search-anchor:$key", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    /** 返回页面上实际存在的认领锚点 key（先找条目自己的 anchor，再找退路 section）；都不在返回 null。 */
    private fun presentClaimKey(entry: SettingsSearchEntry): String? {
        val anchor = entry.anchor
        if (anchor != null && hasAnchorTag(anchor)) return anchor
        val section = entry.section
        if (section != null && hasAnchorTag(section)) return section
        return null
    }

    private fun verifyEntries(label: String, tested: List<SettingsSearchEntry>) {
        assertTrue("$label 没有可验证的分区条目（索引/筛选条件变了？）", tested.isNotEmpty())
        val shown = mutableIntStateOf(-1)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val index = shown.intValue
            if (index >= 0) {
                val place = tested[index].place!!
                // 每条一个独立 key：重建整棵页面，避免上一条的切标签/展开/高亮状态串到这一条。
                key(index) {
                    XimeTheme(darkTheme = false, themeId = "soft_blue") {
                        SpatialZoneSettingsScreen(
                            zone = place.zone,
                            initialTabKey = if (place.sub == null) place.primary else "${place.primary}:${place.sub}",
                            onBack = {},
                            onThemeChanged = {},
                            onNavigate = {},
                        )
                    }
                }
            }
        }
        val failures = mutableListOf<String>()
        for ((index, entry) in tested.withIndex()) {
            var opened = false
            rule.runOnIdle {
                SettingsSearchFocus.open(entry)
                opened = SettingsSearchFocus.request != null
                shown.intValue = index
            }
            assertTrue("「${entry.title}」open 后应当登记了请求", opened)
            rule.mainClock.advanceTimeBy(SETTLE_MS)
            rule.waitForIdle()
            val claimed = SettingsSearchFocus.request == null
            val presentKey = presentClaimKey(entry)
            if (!claimed || presentKey == null) {
                val place = entry.place!!
                val placeLabel = listOfNotNull(place.zone.key, place.primary, place.sub).joinToString("/")
                failures += "「${entry.title}」落点 $placeLabel（anchor=${entry.anchor}, section=${entry.section}）：" +
                    "请求${if (claimed) "已清" else "未清（没人认领）"}，" +
                    if (presentKey != null) "锚点 settings-search-anchor:$presentKey 存在"
                    else "anchor/section 的锚点都不在页面上"
            }
        }
        assertTrue(
            "$label：这些分区条目按索引落点打开后没有被目标页认领（请求未清或目标锚点不在页面上）：\n" +
                failures.joinToString("\n"),
            failures.isEmpty(),
        )
    }

    // ------------------------------------------------------------------ 各分区/主标签的分组行为门禁

    @Test fun preeditEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("编码显示区", zoneEntries(SettingsZone.PREEDIT))

    @Test fun candidateEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("候选栏与工具栏", zoneEntries(SettingsZone.CANDIDATE))

    @Test fun keyboardKeysEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("主键盘按键区 › 布局", entriesForPrimary(SettingsZone.KEYBOARD, "keys"))

    @Test fun keyboardSkinEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("主键盘按键区 › 外观", entriesForPrimary(SettingsZone.KEYBOARD, "skin"))

    @Test fun keyboardFunctionEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("主键盘按键区 › 功能", entriesForPrimary(SettingsZone.KEYBOARD, "function"))

    @Test fun keyboardSoundEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("主键盘按键区 › 音震光效", entriesForPrimary(SettingsZone.KEYBOARD, "sound"))

    @Test fun bottomLiftEntriesAreClaimedAtDeclaredPlace() =
        verifyEntries("底部留白与快捷栏", zoneEntries(SettingsZone.BOTTOM_LIFT))

    // ------------------------------------------------------------------ 例外表防腐

    @Test fun exceptionTablesStayHonest() {
        val zoneEntries = SettingsSearchIndex.filter { entry ->
            entry.place != null && (entry.anchor != null || entry.section != null)
        }
        for ((tableName, table) in listOf("STATE_EXCEPTIONS" to STATE_EXCEPTIONS, "STRUCTURAL_GAPS" to STRUCTURAL_GAPS)) {
            val stale = table.keys.filter { title -> zoneEntries.none { it.title == title } }
            assertTrue("$tableName 里这些条目已不在索引的分区条目里（改名/删除/补了落点），删掉对应行：$stale", stale.isEmpty())
        }
        assertTrue(
            "依赖状态/机型的例外过多（${STATE_EXCEPTIONS.size} > $MAX_STATE_EXCEPTIONS）：${STATE_EXCEPTIONS.keys}",
            STATE_EXCEPTIONS.size <= MAX_STATE_EXCEPTIONS,
        )
        assertTrue(
            "结构性缺口清单超出上限（${STRUCTURAL_GAPS.size} > $MAX_STRUCTURAL_GAPS）：${STRUCTURAL_GAPS.keys}",
            STRUCTURAL_GAPS.size <= MAX_STRUCTURAL_GAPS,
        )
        assertTrue(
            "两张表不应重叠：${STATE_EXCEPTIONS.keys intersect STRUCTURAL_GAPS.keys}",
            (STATE_EXCEPTIONS.keys intersect STRUCTURAL_GAPS.keys).isEmpty(),
        )
        // 防索引被大改后门禁悄悄空转：条目总数与每个分区覆盖数量不能塌。
        assertTrue("带落点的分区条目总数异常：${zoneEntries.size}", zoneEntries.size >= 160)
        for (zone in SettingsZone.entries) {
            val count = zoneEntries.count { it.place?.zone == zone }
            assertTrue("${zone.name} 带落点的条目数异常：$count", count > 0)
        }
        assertTrue("布局页签应有足够多的可测条目", entriesForPrimary(SettingsZone.KEYBOARD, "keys").size >= 30)
        assertTrue("主键盘按键区外观页签应有足够多的可测条目", entriesForPrimary(SettingsZone.KEYBOARD, "skin").size >= 25)
        assertTrue("主键盘按键区功能页签应有足够多的可测条目", entriesForPrimary(SettingsZone.KEYBOARD, "function").size >= 30)
        assertTrue("主键盘按键区音震光效页签应有足够多的可测条目", entriesForPrimary(SettingsZone.KEYBOARD, "sound").size >= 10)
    }
}
