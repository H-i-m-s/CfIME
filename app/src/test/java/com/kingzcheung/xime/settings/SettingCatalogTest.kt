package com.kingzcheung.xime.settings

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.core.SettingOrigin
import com.kingzcheung.xime.settings.core.SettingSpec
import com.kingzcheung.xime.settings.core.SettingStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 第 4 单：统一默认值声明表 [SettingCatalog] 与主设置读取的对接。
 * 预期默认值、键名与 getter 名都在这里独立写一份，不从被验证的实现反推。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingCatalogTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var valuePrefs: SharedPreferences
    private lateinit var metaPrefs: SharedPreferences

    /** 全部已登记开关的预期默认值（独立列出键名与布尔值，不从实现反推）。 */
    private val expectedDefaults: Map<String, Boolean> = linkedMapOf<String, Boolean>(
        "paired_symbols" to false,
        "digit_smart_punctuation" to true,
        "symbol_return_after_pick" to false,
        "emoji_return_after_pick" to false,
        "enter_sends" to false,
        "punctuation_commits_candidate" to false,
        "keyboard_page_memory" to false,
        "rounded_keyboard_bottom" to false,
        "rounded_keyboard_top" to true,
        "glass_soft_top_edge" to false,
        "glass_liquid" to false,
        "split_keyboard_enabled" to false,
        "split_keyboard_right_g" to false,
        "fill_keyboard_blank" to false,
        "wide_keys" to false,
        "even_merged_keys" to false,
        "preedit_tones" to false,
        "preedit_line_corrected" to true,
        "show_preedit_preview" to true,
        "wide_candidate_spacing" to false,
        "show_learned_mark" to true,
        "swipe_up_hints_enabled" to true,
        "swipe_down_hints_enabled" to true,
        "show_press_bubble_v2" to true,
        "sentence_drag_edit" to true,
        "candidate_swipe_expand" to false,
        "association_single_mode" to true,
        "sms_code_enabled" to false,
        "sms_code_sync_enabled" to false,
        "auto_number_keyboard_for_number_fields" to true,
        "t9_split_numbers_right" to false,
        "incognito_skip_confirm" to false,
        "lock_word_order" to false,
        "clipboard_sensitive_capture" to false,
        "show_correction_marks" to false,
        "radical_reading" to true,
        "show_candidate_cancel_button" to true,
        "candidate_close_clears_candidates" to false,
        "association_cancel_cross" to false,
        "emphasize_selected_candidate" to true,
        "haptic_on_keyup" to false,
        "personal_association_learning" to true,
        "cyime_candidate_left_context" to true,
        "cyime_candidate_selection_bias" to true,
        "stt_enabled" to true,
        "transcribe_cloud_refine" to false,
        "stt_online_correction" to false,
        "stt_auto_punctuation" to false,
        "stt_punctuation_comma" to true,
        "stt_punctuation_period" to true,
        "stt_punctuation_question" to true,
        "stt_punctuation_trailing" to true,
        "stt_pause_space" to true,
        "stt_arabic_numbers" to false,
        "stt_corrections" to false,
        "stt_bluetooth_mic" to false,
        "stt_pill_resume" to false,
        "stt_pill_resume_unlimited" to false,
        "stt_remote_typing" to false,
        "edge_to_edge_keyboard" to true,
        "inline_quick_action_editing" to true,
        "floating_geometry_locked" to false,
        "clipboard_sync_enabled" to false,
        "clipboard_sync_keep_pulling" to false,
        "japanese_hw_visual_assist" to true,
        "japanese_hw_keep_ink" to false,
        "japanese_hw_readings" to true,
        "japanese_candidate_readings" to true,
        "punctuation_full_width" to true,
    )

    /** 键 → [SettingsPreferences] 里对应的现有 getter（键名与 getter 名独立列出，防止漏接或换名）。 */
    private val getters: Map<String, (Context) -> Boolean> = linkedMapOf<String, (Context) -> Boolean>(
        "paired_symbols" to { c: Context -> SettingsPreferences.isPairedSymbolsEnabled(c) },
        "digit_smart_punctuation" to { c: Context -> SettingsPreferences.isDigitSmartPunctuationEnabled(c) },
        "symbol_return_after_pick" to { c: Context -> SettingsPreferences.isSymbolReturnAfterPickEnabled(c) },
        "emoji_return_after_pick" to { c: Context -> SettingsPreferences.isEmojiReturnAfterPickEnabled(c) },
        "enter_sends" to { c: Context -> SettingsPreferences.isEnterSendsEnabled(c) },
        "punctuation_commits_candidate" to { c: Context -> SettingsPreferences.isPunctuationCommitsCandidateEnabled(c) },
        "keyboard_page_memory" to { c: Context -> SettingsPreferences.isKeyboardPageMemoryEnabled(c) },
        "rounded_keyboard_bottom" to { c: Context -> SettingsPreferences.roundedKeyboardBottom(c) },
        "rounded_keyboard_top" to { c: Context -> SettingsPreferences.roundedKeyboardTop(c) },
        "glass_soft_top_edge" to { c: Context -> SettingsPreferences.glassSoftTopEdge(c) },
        "glass_liquid" to { c: Context -> SettingsPreferences.glassLiquid(c) },
        "split_keyboard_enabled" to { c: Context -> SettingsPreferences.isSplitKeyboardEnabled(c) },
        "split_keyboard_right_g" to { c: Context -> SettingsPreferences.isSplitRightGEnabled(c) },
        "fill_keyboard_blank" to { c: Context -> SettingsPreferences.isKeyboardBlankFilled(c) },
        "wide_keys" to { c: Context -> SettingsPreferences.isWideKeysEnabled(c) },
        "even_merged_keys" to { c: Context -> SettingsPreferences.isEvenMergedKeysEnabled(c) },
        "preedit_tones" to { c: Context -> SettingsPreferences.preeditTones(c) },
        "preedit_line_corrected" to { c: Context -> SettingsPreferences.preeditLineCorrected(c) },
        "show_preedit_preview" to { c: Context -> SettingsPreferences.showPreeditPreview(c) },
        "wide_candidate_spacing" to { c: Context -> SettingsPreferences.isWideCandidateSpacing(c) },
        "show_learned_mark" to { c: Context -> SettingsPreferences.showLearnedMark(c) },
        "swipe_up_hints_enabled" to { c: Context -> SettingsPreferences.isSwipeUpHintsEnabled(c) },
        "swipe_down_hints_enabled" to { c: Context -> SettingsPreferences.isSwipeDownHintsEnabled(c) },
        "show_press_bubble_v2" to { c: Context -> SettingsPreferences.shouldShowPressBubble(c) },
        "sentence_drag_edit" to { c: Context -> SettingsPreferences.isSentenceDragEdit(c) },
        "candidate_swipe_expand" to { c: Context -> SettingsPreferences.isCandidateSwipeExpand(c) },
        "association_single_mode" to { c: Context -> SettingsPreferences.isSingleAssociationMode(c) },
        "sms_code_enabled" to { c: Context -> SettingsPreferences.isSmsCodeEnabled(c) },
        "sms_code_sync_enabled" to { c: Context -> SettingsPreferences.isSmsCodeSyncEnabled(c) },
        "auto_number_keyboard_for_number_fields" to { c: Context -> SettingsPreferences.isAutoNumberKeyboardEnabled(c) },
        "t9_split_numbers_right" to { c: Context -> SettingsPreferences.isT9SplitNumbersRight(c) },
        "incognito_skip_confirm" to { c: Context -> SettingsPreferences.shouldSkipIncognitoConfirm(c) },
        "lock_word_order" to { c: Context -> SettingsPreferences.isLockWordOrder(c) },
        "clipboard_sensitive_capture" to { c: Context -> SettingsPreferences.isClipboardSensitiveCaptureEnabled(c) },
        "show_correction_marks" to { c: Context -> SettingsPreferences.showCorrectionMarks(c) },
        "radical_reading" to { c: Context -> SettingsPreferences.radicalReading(c) },
        "show_candidate_cancel_button" to { c: Context -> SettingsPreferences.shouldShowCandidateCancelButton(c) },
        "candidate_close_clears_candidates" to { c: Context -> SettingsPreferences.isClassicCloseClearsCandidates(c) },
        "association_cancel_cross" to { c: Context -> SettingsPreferences.isAssociationCancelCross(c) },
        "emphasize_selected_candidate" to { c: Context -> SettingsPreferences.emphasizeSelectedCandidate(c) },
        "haptic_on_keyup" to { c: Context -> SettingsPreferences.isHapticOnKeyUp(c) },
        "personal_association_learning" to { c: Context -> SettingsPreferences.isPersonalAssociationLearningEnabled(c) },
        "cyime_candidate_left_context" to { c: Context -> SettingsPreferences.isCandidateLeftContextEnabled(c) },
        "cyime_candidate_selection_bias" to { c: Context -> SettingsPreferences.isCandidateSelectionBiasEnabled(c) },
        "stt_enabled" to { c: Context -> SettingsPreferences.isSttEnabled(c) },
        "transcribe_cloud_refine" to { c: Context -> SettingsPreferences.isTranscribeCloudRefine(c) },
        "stt_online_correction" to { c: Context -> SettingsPreferences.isSttOnlineCorrection(c) },
        "stt_auto_punctuation" to { c: Context -> SettingsPreferences.isSttAutoPunctuation(c) },
        "stt_punctuation_comma" to { c: Context -> SettingsPreferences.isSttPunctuationComma(c) },
        "stt_punctuation_period" to { c: Context -> SettingsPreferences.isSttPunctuationPeriod(c) },
        "stt_punctuation_question" to { c: Context -> SettingsPreferences.isSttPunctuationQuestion(c) },
        "stt_punctuation_trailing" to { c: Context -> SettingsPreferences.isSttPunctuationTrailing(c) },
        "stt_pause_space" to { c: Context -> SettingsPreferences.isSttPauseSpace(c) },
        "stt_arabic_numbers" to { c: Context -> SettingsPreferences.isSttArabicNumbers(c) },
        "stt_corrections" to { c: Context -> SettingsPreferences.isSttCorrections(c) },
        "stt_bluetooth_mic" to { c: Context -> SettingsPreferences.isSttBluetoothMic(c) },
        "stt_pill_resume" to { c: Context -> SettingsPreferences.isSttPillResume(c) },
        "stt_pill_resume_unlimited" to { c: Context -> SettingsPreferences.isSttPillResumeUnlimited(c) },
        "stt_remote_typing" to { c: Context -> SettingsPreferences.isSttRemoteTyping(c) },
        "edge_to_edge_keyboard" to { c: Context -> SettingsPreferences.edgeToEdgeKeyboard(c) },
        "inline_quick_action_editing" to { c: Context -> SettingsPreferences.inlineQuickActionEditing(c) },
        "floating_geometry_locked" to { c: Context -> SettingsPreferences.floatingGeometryLocked(c) },
        "clipboard_sync_enabled" to { c: Context -> SettingsPreferences.isClipboardSyncEnabled(c) },
        "clipboard_sync_keep_pulling" to { c: Context -> SettingsPreferences.isClipboardSyncKeepPulling(c) },
        "japanese_hw_visual_assist" to { c: Context -> SettingsPreferences.isJapaneseHandwritingVisualAssistEnabled(c) },
        "japanese_hw_keep_ink" to { c: Context -> SettingsPreferences.isJapaneseHandwritingKeepInkEnabled(c) },
        "japanese_hw_readings" to { c: Context -> SettingsPreferences.isJapaneseHandwritingReadingsEnabled(c) },
        "japanese_candidate_readings" to { c: Context -> SettingsPreferences.isJapaneseCandidateReadingsEnabled(c) },
        "punctuation_full_width" to { c: Context -> SettingsPreferences.punctuationFullWidth(c) },
    )

    @Before fun setUp() {
        valuePrefs = app.getSharedPreferences(SettingStore.VALUE_PREFS_NAME, Context.MODE_PRIVATE)
        metaPrefs = app.getSharedPreferences(SettingStore.META_PREFS_NAME, Context.MODE_PRIVATE)
        valuePrefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
    }

    @After fun tearDown() {
        // 同进程其他 Robolectric 测试共用主设置文件：清掉本类写入的值与显式记录。
        valuePrefs.edit().clear().commit()
        metaPrefs.edit().clear().commit()
    }

    private fun specOf(key: String): SettingSpec<Boolean> = SettingCatalog.booleanSpecs.first { it.key == key }

    @Test fun catalogKeysAreUniqueAndDefaultsResolveWithoutWriting() {
        val specs = SettingCatalog.booleanSpecs
        assertTrue("声明表少于预期 ${expectedDefaults.size} 项：${specs.size}", specs.size >= expectedDefaults.size)
        assertEquals(specs.size, specs.map { it.key }.distinct().size)
        assertEquals(expectedDefaults.keys, specs.map { it.key }.toSet())

        val beforeValues = HashMap(valuePrefs.all)
        val beforeMeta = HashMap(metaPrefs.all)
        val store = SettingStore.create(app)
        for (spec in specs) {
            val resolved = store.resolve(spec)
            assertEquals("默认值不符：${spec.key}", expectedDefaults.getValue(spec.key), resolved.value)
            assertEquals("干净存储下来源应为固定默认：${spec.key}", SettingOrigin.FACTORY_DEFAULT, resolved.origin)
        }
        assertEquals(beforeValues, valuePrefs.all)
        assertEquals(beforeMeta, metaPrefs.all)
        assertTrue(valuePrefs.all.isEmpty())
        assertTrue(metaPrefs.all.isEmpty())
    }

    @Test fun runtimeGettersReturnCatalogDefaultsAndUserValues() {
        assertEquals(expectedDefaults.keys, getters.keys)
        for ((key, getter) in getters) {
            assertEquals("干净存储下应返回默认值：$key", expectedDefaults.getValue(key), getter(app))
        }
        // 底层直接写值（旧版/备份恢复的写入通道）仍然优先被读到
        for ((key, getter) in getters) {
            val stored = !expectedDefaults.getValue(key)
            valuePrefs.edit().putBoolean(key, stored).commit()
            assertEquals("已存的值应优先：$key", stored, getter(app))
            valuePrefs.edit().remove(key).commit()
        }
        assertTrue(valuePrefs.all.isEmpty())
        assertTrue(metaPrefs.all.isEmpty())
    }

    @Test fun explicitSetTracksUserOverrideAndResetReturnsToDefaultWithoutWritingDefault() {
        val store = SettingStore.create(app)
        for (key in listOf("rounded_keyboard_top", "enter_sends")) {
            val spec = specOf(key)
            val default = expectedDefaults.getValue(key)
            val getter = getters.getValue(key)

            store.setByUser(spec, !default)
            assertTrue(SettingCatalog.isExplicit(app, key))
            val resolved = store.resolve(spec)
            assertEquals(!default, resolved.value)
            assertEquals(SettingOrigin.EXPLICIT_USER, resolved.origin)
            assertEquals(!default, getter(app))

            SettingCatalog.reset(app, key)
            assertFalse("恢复默认不应把默认值写回存储：$key", valuePrefs.contains(key))
            assertFalse(SettingCatalog.isExplicit(app, key))
            assertEquals(default, getter(app))
            val afterReset = store.resolve(spec)
            assertEquals(default, afterReset.value)
            assertEquals(SettingOrigin.FACTORY_DEFAULT, afterReset.origin)
        }

        // 全表跑一轮 setByUser → reset：值文件不留任何键，显式集合清空
        for (spec in SettingCatalog.booleanSpecs) store.setByUser(spec, true)
        assertEquals(SettingCatalog.booleanSpecs.map { it.key }.toSet(), valuePrefs.all.keys)
        for (spec in SettingCatalog.booleanSpecs) store.reset(spec)
        assertTrue(valuePrefs.all.isEmpty())
        assertEquals(emptySet<String>(), metaPrefs.getStringSet("explicit_user_keys", emptySet()))
    }

    @Test fun associationSingleModePrefersUserThenRecommendationThenCodeDefault() {
        val key = SettingsPreferences.KEY_ASSOCIATION_SINGLE_MODE
        val recommendedKey = DeviceRecommendations.key(key)
        val spec = specOf(key)
        val store = SettingStore.create(app)

        // 干净存储：代码默认 true，不漏标推荐
        assertTrue(SettingsPreferences.isSingleAssociationMode(app))
        val codeDefault = store.resolve(spec)
        assertEquals(true, codeDefault.value)
        assertEquals(SettingOrigin.FACTORY_DEFAULT, codeDefault.origin)

        // 只写推荐键：读出推荐值，用户键仍不存在，来源 RECOMMENDATION
        valuePrefs.edit().putBoolean(recommendedKey, false).commit()
        assertFalse(SettingsPreferences.isSingleAssociationMode(app))
        assertFalse(valuePrefs.contains(key))
        val recommended = store.resolve(spec)
        assertEquals(false, recommended.value)
        assertEquals(SettingOrigin.RECOMMENDATION, recommended.origin)

        // 用户显式选择后写用户键：用户值优先于推荐值
        SettingsPreferences.setAssociationSingleMode(app, true)
        assertTrue(valuePrefs.contains(key))
        assertEquals(false, valuePrefs.getBoolean(recommendedKey, true))
        assertTrue(SettingsPreferences.isSingleAssociationMode(app))
        assertEquals(true, store.resolve(spec).value)
    }
}
