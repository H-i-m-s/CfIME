package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 中英文 26 键角标同步：
 * - 英文可跟随中文角标（自动转半角），只改变读取口径，不改写英文自己的数据；
 * - 切换开关后配置重载、手势缓存更新，不读旧值；
 * - 一键同步按当前 variant 写入英文角标、滑动动作与底排标点，其他 variant 与日语作用域不动。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnglishFollowChineseCornersTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        KeysConfigHelper.cornerVariant = CornerVariant.BOTH
        KeysConfigHelper.cornerFullWidth = true
        KeysConfigHelper.loadConfig(app)
    }

    @Test
    fun `half width table follows cj mapping and keeps unmapped characters`() {
        val pairs = listOf(
            "，" to ",", "。" to ".", "！" to "!", "？" to "?", "：" to ":", "；" to ";",
            "（" to "(", "）" to ")", "【" to "[", "〔" to "[", "】" to "]", "〕" to "]",
            "《" to "<", "〈" to "<", "》" to ">", "〉" to ">", "、" to "/", "～" to "~",
            "｀" to "`", "｜" to "|", "“" to "\"", "”" to "\"", "‘" to "'", "’" to "'",
            "＆" to "&", "￥" to "$", "「" to "{", "」" to "}", "‐" to "-", "－" to "-",
            "—" to "—", "×" to "×", "＋" to "＋", "a" to "a", "" to "",
        )
        for ((from, to) in pairs) assertEquals(from, to, QwertySwipeSymbols.toEnglishHalfWidth(from))
    }

    @Test
    fun `english follows chinese corners only while switch is on and keeps own overrides`() {
        assertFalse(QwertySwipeSymbols.isEnglishFollowChinese(app))
        // 英文自己的覆盖：开着跟随时不参与读取，但开关本身不改写也不回滚它。
        QwertySwipeSymbols.save(app, english = true, values = mapOf("up.e" to "★"), variant = CornerVariant.BOTH)
        KeysConfigHelper.cornerVariant = CornerVariant.BOTH
        assertEquals("★", KeysConfigHelper.getKeyGesture("e", true)!!.swipeUp!!.value)

        // 中文覆盖 + 中文预设，作为英文跟随时的唯一来源。
        QwertySwipeSymbols.save(app, english = false,
            values = mapOf("up.e" to "（", "down.e" to "…", "up.r" to "＋"), variant = CornerVariant.BOTH)
        KeysConfigHelper.cornerVariant = CornerVariant.BOTH
        val before = KeysConfigHelper.configVersion.value
        QwertySwipeSymbols.setEnglishFollowChinese(app, true)
        assertTrue("切换开关后配置应重载，键盘与预览即时刷新", KeysConfigHelper.configVersion.value != before)
        assertTrue(QwertySwipeSymbols.isEnglishFollowChinese(app))
        KeysConfigHelper.cornerVariant = CornerVariant.BOTH

        val followedUp = KeysConfigHelper.getKeyGesture("e", true)!!.swipeUp!!
        assertEquals("(", followedUp.value)
        assertEquals("(", followedUp.label)
        assertEquals("…", KeysConfigHelper.getKeyGesture("e", true)!!.swipeDown!!.value)
        // 没有半角对应项的字符按 Cj 规则原样保留。
        assertEquals("＋", KeysConfigHelper.getKeyGesture("r", true)!!.swipeUp!!.value)
        // 中文自己的显示与读取不受影响。
        assertEquals("（", KeysConfigHelper.getKeyGesture("e", false)!!.swipeUp!!.value)
        // 设置页预览与键盘读取同一口径。
        assertEquals(
            KeysConfigHelper.qwertySymbolEditorValues(app, english = false, variant = CornerVariant.BOTH)
                .mapValues { (_, v) -> QwertySwipeSymbols.toEnglishHalfWidth(v) },
            KeysConfigHelper.qwertySymbolEditorValues(app, english = true, variant = CornerVariant.BOTH),
        )

        // 关掉跟随：英文恢复自己的覆盖，未被开关改写或回滚。
        QwertySwipeSymbols.setEnglishFollowChinese(app, false)
        assertFalse(QwertySwipeSymbols.isEnglishFollowChinese(app))
        KeysConfigHelper.cornerVariant = CornerVariant.BOTH
        assertEquals("★", KeysConfigHelper.getKeyGesture("e", true)!!.swipeUp!!.value)
        assertEquals(mapOf("up.e" to "★"), QwertySwipeSymbols.load(app, true, CornerVariant.BOTH))
    }

    @Test
    fun `sync copies corners swipes and bottom punctuation to english current variant only`() {
        QwertySwipeSymbols.save(app, english = false,
            values = mapOf("up.e" to "（", "down.e" to "…"), variant = CornerVariant.BOTH)
        QwertySwipeSymbols.save(app, english = true,
            values = mapOf("up.q" to "★"), variant = CornerVariant.BOTH)
        QwertySwipeSymbols.save(app, english = true,
            values = mapOf("up.q" to "☆"), variant = CornerVariant.UP)
        val zhSwipes = mapOf("a.up" to "copy", "z.left" to "undo")
        LetterSwipeBindings.save(app, english = false, bindings = zhSwipes)
        LetterSwipeBindings.save(app, english = false, bindings = mapOf("a.up" to "paste"), scope = "custom")
        LetterSwipeBindings.save(app, english = true, bindings = mapOf("b.right" to "cut"))
        QwertySwipeSymbols.saveBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH,
            mapOf("tap.comma" to "、", "up.period" to "；", "down.comma" to ""))
        QwertySwipeSymbols.saveBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.EN,
            mapOf("tap.period" to ";"))
        QwertySwipeSymbols.saveBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.JA,
            mapOf("tap.comma" to "．"))

        QwertySwipeSymbols.syncChineseToEnglish(app, CornerVariant.BOTH, convertToHalfWidth = true)

        val zhValues = KeysConfigHelper.qwertySymbolEditorValues(app, english = false, variant = CornerVariant.BOTH)
        val expectedEn = zhValues.mapValues { (_, v) -> QwertySwipeSymbols.toEnglishHalfWidth(v) }
        val enBoth = QwertySwipeSymbols.load(app, true, CornerVariant.BOTH)
        assertEquals(expectedEn, enBoth)
        assertEquals("(", enBoth["up.e"])
        assertEquals("…", enBoth["down.e"])
        // 中文预设也按半角写入：Z 上方 ！ -> !，M 上方 、 -> /。
        assertEquals("!", enBoth["up.z"])
        assertEquals("/", enBoth["up.m"])
        // 其他 variant 不动。
        assertEquals(mapOf("up.q" to "☆"), QwertySwipeSymbols.load(app, true, CornerVariant.UP))
        // 中文自己不动。
        assertEquals(mapOf("up.e" to "（", "down.e" to "…"), QwertySwipeSymbols.load(app, false, CornerVariant.BOTH))

        // 滑动动作：全局中文写入英文；CHINESE_SCOPED 不触碰。
        assertEquals(zhSwipes, LetterSwipeBindings.load(app, true))
        assertEquals(zhSwipes, LetterSwipeBindings.load(app, false))
        assertEquals(mapOf("custom" to mapOf("a.up" to "paste")), LetterSwipeBindings.loadAllScopedChinese(app))
        // 底排标点：中文覆盖非空才换算写入英文；日语不动。
        assertEquals(
            mapOf("tap.comma" to "/", "up.period" to ";", "down.comma" to ""),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.EN),
        )
        assertEquals(
            mapOf("tap.comma" to "、", "up.period" to "；", "down.comma" to ""),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH),
        )
        assertEquals(
            mapOf("tap.comma" to "．"),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.JA),
        )

        // 关掉跟随不会把同步写入英文的数据回滚。
        QwertySwipeSymbols.setEnglishFollowChinese(app, true)
        QwertySwipeSymbols.setEnglishFollowChinese(app, false)
        assertEquals("(", QwertySwipeSymbols.load(app, true, CornerVariant.BOTH)["up.e"])
    }

    @Test
    fun `sync without half width copies chinese as-is and empty chinese bottom keeps english bottom`() {
        QwertySwipeSymbols.save(app, english = false,
            values = mapOf("up.e" to "（", "down.e" to "…"), variant = CornerVariant.BOTH)
        QwertySwipeSymbols.saveBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.EN,
            mapOf("tap.period" to ";", "up.comma" to "："))
        assertTrue(QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.ZH).isEmpty())

        QwertySwipeSymbols.syncChineseToEnglish(app, CornerVariant.BOTH, convertToHalfWidth = false)

        val en = QwertySwipeSymbols.load(app, true, CornerVariant.BOTH)
        assertEquals("（", en["up.e"])
        assertEquals("…", en["down.e"])
        assertEquals("！", en["up.z"])
        assertEquals(
            mapOf("tap.period" to ";", "up.comma" to "："),
            QwertySwipeSymbols.loadBottomPunctuation(app, QwertySwipeSymbols.BottomPunctuationScope.EN),
        )
    }

    @Test
    fun `key settings backup includes english follow chinese switch`() {
        assertEquals("b", KeySettingsBackup.typeOf(QwertySwipeSymbols.ENGLISH_FOLLOW_ZH_KEY))
        assertTrue(KeySettingsBackup.owns(QwertySwipeSymbols.ENGLISH_FOLLOW_ZH_KEY))
        QwertySwipeSymbols.setEnglishFollowChinese(app, true)
        val exported = KeySettingsBackup.encode(app)
        QwertySwipeSymbols.setEnglishFollowChinese(app, false)
        KeySettingsBackup.apply(app, KeySettingsBackup.decode(exported))
        assertTrue(QwertySwipeSymbols.isEnglishFollowChinese(app))
    }
}
