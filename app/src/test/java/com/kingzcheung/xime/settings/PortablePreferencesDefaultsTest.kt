package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 跨端同步导出的布尔默认值必须与键盘读取、设置 getter 用的是同一套常量。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PortablePreferencesDefaultsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun clean() {
        app.getSharedPreferences("kime_settings", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("cfime_settings_core_meta", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun exportedBooleanDefaultsMatchKeyboardAndSettingsDefaults() {
        val kip = KeyboardInputPreferences.read(app)
        val exported = PortablePreferences.export(app)

        // 中文标点未显式选择时不导出（跟随当前语言），不把默认值冻成全局覆盖。
        assertFalse("ChinesePunctuation" in exported)

        assertEquals(kip.traditionalOutput, exported.flag("TraditionalOutput"))
        assertEquals(SettingsPreferences.isPairedSymbolsEnabled(app), exported.flag("PairedSymbols"))
        assertEquals(kip.addressFieldsEnglish, exported.flag("AddressEnglish"))
        assertEquals(kip.symbolNames, exported.flag("SymbolNames"))
        assertEquals(kip.candidateEmoji, exported.flag("CandidateEmoji"))
        assertEquals(kip.candidateEmojiExpanded, exported.flag("CandidateEmojiExpanded"))
        assertEquals(kip.greekLetters, exported.flag("GreekLetters"))
        assertEquals(kip.datetimeCandidates, exported.flag("DatetimeCandidates"))
        assertEquals(SettingsPreferences.isSpaceCommitAssociationEnabled(app), exported.flag("SpaceCommitPrediction"))
        assertEquals(SettingsPreferences.isDeleteSkipsAssociation(app), exported.flag("DeleteSkipsPrediction"))
        assertEquals(SettingsPreferences.isDeleteRecovery(app), exported.flag("DeletionHomophones"))
        assertEquals(SettingsPreferences.isUnlearnRejectedCommit(app), exported.flag("UnlearnRejected"))
        assertEquals(SettingsPreferences.isSoundEnabled(app), exported.flag("KeySound"))
        assertEquals(kip.preeditTones, exported.flag("PreeditTones"))
        assertEquals(SettingsPreferences.preeditLineCorrected(app), exported.flag("CorrectedSpelling"))
        assertEquals(SettingsPreferences.isWideCandidateSpacing(app), exported.flag("WideCandidateSpacing"))
        assertEquals(SettingsPreferences.showLearnedMark(app), exported.flag("LearnedMarks"))
        assertEquals(kip.swipeUpHints, exported.flag("SwipeUpHints"))
        assertEquals(kip.swipeDownHints, exported.flag("SwipeDownHints"))
        assertEquals(SettingsPreferences.shouldShowPressBubble(app), exported.flag("KeyPopup"))

        // 导出的值也等于 KeyboardInputPreferences() 的数据类默认（同一常量出处；showPressBubble 历史不一致除外）。
        val defaults = KeyboardInputPreferences()
        assertEquals(defaults.traditionalOutput, exported.flag("TraditionalOutput"))
        assertEquals(defaults.addressFieldsEnglish, exported.flag("AddressEnglish"))
        assertEquals(defaults.symbolNames, exported.flag("SymbolNames"))
        assertEquals(defaults.candidateEmoji, exported.flag("CandidateEmoji"))
        assertEquals(defaults.candidateEmojiExpanded, exported.flag("CandidateEmojiExpanded"))
        assertEquals(defaults.greekLetters, exported.flag("GreekLetters"))
        assertEquals(defaults.datetimeCandidates, exported.flag("DatetimeCandidates"))
        assertEquals(defaults.preeditTones, exported.flag("PreeditTones"))
        assertEquals(defaults.swipeUpHints, exported.flag("SwipeUpHints"))
        assertEquals(defaults.swipeDownHints, exported.flag("SwipeDownHints"))
    }

    private fun JsonObject.flag(name: String): Boolean = getValue(name).jsonPrimitive.boolean
}
