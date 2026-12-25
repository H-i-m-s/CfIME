package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.content.SharedPreferences
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.CtrlShortcuts
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.FrostedGlassPreferences
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.KeyEffectPreferences
import com.kingzcheung.xime.settings.KeyFaceLight
import com.kingzcheung.xime.settings.NumberRowBindings
import com.kingzcheung.xime.settings.NumberRowSlotConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class KeyboardInputPreferencesTest {
    @Test fun `kana hints persist independently of symbol direction and cursor gestures`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.kanaDirectionHints)
        for (enabled in listOf(true, false)) {
            before.copy(gesture = before.gesture.copy(kanaDirectionHints = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.kanaDirectionHints)
            assertEquals(before, after.copy(gesture = after.gesture.copy(kanaDirectionHints = false)))
        }
    }

    @Test fun `choosing voice for long-press space works even while space moves the cursor`() {
        val cursorOnSpace = KeyboardInputPreferences(gesture = InputGesturePrefs(cursorGesture = CursorGestureMode.SPACE))
        assertEquals(SpaceHoldAction.CURSOR, cursorOnSpace.effectiveSpaceHold)
        val voice = cursorOnSpace.withSpaceHold(SpaceHoldAction.VOICE_TOGGLE)
        assertEquals(SpaceHoldAction.VOICE_TOGGLE, voice.effectiveSpaceHold)
        // 12-13：不再顺带打开整个键盘移光标（那是各键盘「键上滑动」的一项，会占掉所有键盘的滑动）；空格横滑照样移光标。
        assertEquals(CursorGestureMode.NONE, voice.cursorGesture)
        val glide = cursorOnSpace.copy(glide = cursorOnSpace.glide.copy(glideTyping = true)).withSpaceHold(SpaceHoldAction.REPEAT)
        assertEquals(SpaceHoldAction.REPEAT, glide.effectiveSpaceHold)
        assertEquals(CursorGestureMode.NONE, glide.cursorGesture)
        assertEquals(true, glide.glideTyping)
        // 没占着空格时只换空格功能，移动光标方式原样不动。
        for (mode in listOf(CursorGestureMode.KEYBOARD, CursorGestureMode.NONE)) {
            val other = KeyboardInputPreferences(gesture = InputGesturePrefs(spaceHold = SpaceHoldAction.REPEAT, cursorGesture = mode))
                .withSpaceHold(SpaceHoldAction.VOICE_TOGGLE)
            assertEquals(mode, other.cursorGesture)
            assertEquals(SpaceHoldAction.VOICE_TOGGLE, other.effectiveSpaceHold)
        }
    }

    @Test fun `uppercase key labels default off and persist without touching other settings`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.uppercaseKeyLabels)
        assertTrue(KeyboardInputPreferences.UPPERCASE_KEY_LABELS_KEY in KeyboardInputPreferences.watchedKeys)
        for (enabled in listOf(true, false)) {
            before.copy(appearance = before.appearance.copy(uppercaseKeyLabels = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.uppercaseKeyLabels)
            assertEquals(before, after.copy(appearance = after.appearance.copy(uppercaseKeyLabels = false)))
        }
    }

    @Test fun `chinese uppercase key labels default off and persist without touching other settings`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.chineseUppercaseKeyLabels)
        assertTrue(KeyboardInputPreferences.CHINESE_UPPERCASE_KEY_LABELS_KEY in KeyboardInputPreferences.watchedKeys)
        for (enabled in listOf(true, false)) {
            before.copy(appearance = before.appearance.copy(chineseUppercaseKeyLabels = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.chineseUppercaseKeyLabels)
            assertEquals(before, after.copy(appearance = after.appearance.copy(chineseUppercaseKeyLabels = false)))
        }
    }

    @Test fun `symbol direction defaults to pulling into key and persists either habit`() {
        assertEquals(false, KeyboardInputPreferences.read(context).reverseSymbolSwipe)
        for (reversed in listOf(true, false)) {
            val before = KeyboardInputPreferences.read(context)
            before.copy(gesture = before.gesture.copy(reverseSymbolSwipe = reversed)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(reversed, after.reverseSymbolSwipe)
            assertEquals(before, after.copy(gesture = after.gesture.copy(reverseSymbolSwipe = before.reverseSymbolSwipe)))
        }
    }
    @Test fun `fourteen swipe preferences reload without changing shared cursor or symbol settings`() {
        val previous = KeyboardInputPreferences.read(context)
        assertEquals(true, previous.fourteenLetterSwipe)
        assertEquals(24f, previous.fourteenLetterSwipeDp, 0f)
        previous.copy(gesture = previous.gesture.copy(fourteenLetterSwipe = false, fourteenLetterSwipeDp = 51f)).save(context)
        val restored = KeyboardInputPreferences.read(context)
        assertEquals(false, restored.fourteenLetterSwipe)
        assertEquals(52f, restored.fourteenLetterSwipeDp, 0f)
        assertEquals(previous.cursorGesture, restored.cursorGesture)
        assertEquals(previous.symbolInputMode, restored.symbolInputMode)
        assertEquals(previous.neighborCorrection, restored.neighborCorrection)
    }

    @Test fun `glide typing is off by default and the old saved default does not turn it on`() {
        assertEquals(false, KeyboardInputPreferences.read(context).glideTyping)
        // 旧版 save() 会把旧默认 true 连同其他设置一起写进 glide_typing：不能因此打开。
        values["glide_typing"] = true
        assertEquals(false, KeyboardInputPreferences.read(context).glideTyping)
        // 用户在新版自己打开后保持打开。
        KeyboardInputPreferences.read(context).let { next -> next.copy(glide = next.glide.copy(glideTyping = true)) }.save(context)
        assertEquals(true, KeyboardInputPreferences.read(context).glideTyping)
    }

    @Test fun `chinese glide has its own switch and an english glide user does not get it`() {
        // 用户 10-31：老版本开着英文滑行，升级后中文 26 键不能跟着滑行。
        values["glide_typing_v2"] = true
        values["glide_typing"] = true
        val upgraded = KeyboardInputPreferences.read(context)
        assertEquals(true, upgraded.glideTyping)
        assertEquals(false, upgraded.chineseGlideTyping)
        // 滑行实时预览（11-02 别的用户提的）同样默认关。
        assertEquals(false, upgraded.glidePreview)
        upgraded.save(context)
        assertEquals(false, KeyboardInputPreferences.read(context).chineseGlideTyping)
        // 自己打开中文滑行后保持打开，英文滑行原样不动。
        KeyboardInputPreferences.read(context).let { next -> next.copy(glide = next.glide.copy(chineseGlideTyping = true)) }.save(context)
        val chinese = KeyboardInputPreferences.read(context)
        assertEquals(true, chinese.chineseGlideTyping)
        assertEquals(true, chinese.glideTyping)
        // 中文滑行只是中文字母键盘「键上手势」开了滑行（输入角标留着，角标选滑动类时与滑行共存）；英文键盘照旧（英文滑行），
        // 合并键、九键不受影响，没有锁。
        assertEquals(setOf(KeySlide.CORNER, KeySlide.GLIDE), chinese.keySlides.chineseLetters)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.GLIDE), chinese.keySlides.otherLetters)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.KEY_LETTERS), chinese.keySlides.merged)
        assertEquals(setOf(KeySlide.CORNER), chinese.keySlides.t9)
        // 存着的角标方式不改；26 键滑行和滑动类角标共存，照存的「滑动输入」出，九键照旧。
        assertEquals(CornerModes.all(CornerMode.SWIPE), chinese.cornerModes)
        assertEquals(CornerMode.SWIPE, chinese.effectiveCornerMode(SlideKeyboard.CHINESE_LETTERS))
        assertEquals(CornerMode.SWIPE, chinese.effectiveCornerMode(SlideKeyboard.T9))
    }

    @Test fun `comma and period keys are both on by default and the old saved period default does not turn it off`() {
        val fresh = KeyboardInputPreferences.read(context)
        assertEquals(true, fresh.qwertyCommaKey)
        assertEquals(true, fresh.qwertyPeriodKey)
        // 旧版 save() 会把旧默认 false 连同其他设置一起写进 qwerty_period_key：不能因此关掉。
        values["qwerty_period_key"] = false
        assertEquals(true, KeyboardInputPreferences.read(context).qwertyPeriodKey)
        // 用户在新版自己关掉后保持关。
        KeyboardInputPreferences.read(context).let { next -> next.copy(layout = next.layout.copy(qwertyPeriodKey = false)) }.save(context)
        assertEquals(false, KeyboardInputPreferences.read(context).qwertyPeriodKey)
    }

    @Test fun `corner hint opacity defaults to today's look, persists and is bounded`() {
        assertEquals(1f, KeyboardInputPreferences().cornerHintOpacity, 0f)
        assertEquals(1f, KeyboardInputPreferences.read(context).cornerHintOpacity, 0f)
        KeyboardInputPreferences.read(context).let { next -> next.copy(appearance = next.appearance.copy(cornerHintOpacity = 0.35f)) }.save(context)
        assertEquals(0.35f, KeyboardInputPreferences.read(context).cornerHintOpacity, 0.001f)
        assertEquals(0.1f, normalizeCornerHintOpacity(0f), 0f)
        assertEquals(1f, normalizeCornerHintOpacity(3f), 0f)
        assertEquals(1f, normalizeCornerHintOpacity(Float.NaN), 0f)
        assertTrue(KeyboardInputPreferences.CORNER_HINT_OPACITY_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `space layout name fades by default and can be turned back to always shown`() {
        // 他 12-13：群友嫌空格上「中文26键」多余，默认换布局时写一下再淡掉；关掉回到一直显示。
        assertTrue(KeyboardInputPreferences().spaceNameFade)
        assertTrue(KeyboardInputPreferences.read(context).spaceNameFade)
        KeyboardInputPreferences.read(context).copy(spaceNameFade = false).save(context)
        assertEquals(false, KeyboardInputPreferences.read(context).spaceNameFade)
        assertTrue(KeyboardInputPreferences.SPACE_NAME_FADE_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `time and date candidates are off by default and stay on once turned on`() {
        // 更新不改原有习惯（用户 10-31）：新功能默认关，在 语言与方案 › 中文输出 打开。
        assertEquals(false, KeyboardInputPreferences().datetimeCandidates)
        assertEquals(false, KeyboardInputPreferences.read(context).datetimeCandidates)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(datetimeCandidates = false)) }.save(context)
        // 没有差值就不落盘：未触碰的默认值不能被冻结成存储值。
        assertFalse(values.containsKey(KeyboardInputPreferences.DATETIME_CANDIDATES_KEY))
        assertEquals(false, KeyboardInputPreferences.read(context).datetimeCandidates)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(datetimeCandidates = true)) }.save(context)
        assertEquals(true, KeyboardInputPreferences.read(context).datetimeCandidates)
    }

    @Test fun `symbol name candidates are on by default and persist`() {
        // 11-18 起默认开（B 站反馈以为 ℃ ° ² 打不出来）；只改读不到时的默认，存过的值照旧。
        assertEquals(true, KeyboardInputPreferences().symbolNames)
        assertEquals(true, KeyboardInputPreferences.read(context).symbolNames)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(symbolNames = false)) }.save(context)
        assertEquals(false, values[KeyboardInputPreferences.SYMBOL_NAMES_KEY])
        assertEquals(false, KeyboardInputPreferences.read(context).symbolNames)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(symbolNames = true)) }.save(context)
        assertEquals(true, KeyboardInputPreferences.read(context).symbolNames)
    }

    @Test fun `an existing stored off for symbol names is not flipped on by the new default`() {
        // 升级：旧版存下的 false（自己关的或 save() 顺手写的旧默认）都保持关。
        values[KeyboardInputPreferences.SYMBOL_NAMES_KEY] = false
        assertEquals(false, KeyboardInputPreferences.read(context).symbolNames)
    }

    @Test fun `greek letter candidates are off by default and persist`() {
        // 别人请求的功能默认关，不改原有习惯；在 语言与方案 › 中文输出 打开。
        assertEquals(false, KeyboardInputPreferences().greekLetters)
        assertEquals(false, KeyboardInputPreferences.read(context).greekLetters)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(greekLetters = true)) }.save(context)
        assertEquals(true, values[KeyboardInputPreferences.GREEK_LETTERS_KEY])
        assertEquals(true, KeyboardInputPreferences.read(context).greekLetters)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(greekLetters = false)) }.save(context)
        assertEquals(false, KeyboardInputPreferences.read(context).greekLetters)
    }

    @Test fun `chemical formula candidates are off by default and persist`() {
        assertEquals(false, KeyboardInputPreferences().chemicalFormulas)
        assertEquals(false, KeyboardInputPreferences.read(context).chemicalFormulas)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(chemicalFormulas = true)) }.save(context)
        assertEquals(true, values[KeyboardInputPreferences.CHEMICAL_FORMULAS_KEY])
        assertEquals(true, KeyboardInputPreferences.read(context).chemicalFormulas)
        KeyboardInputPreferences.read(context).let { next -> next.copy(language = next.language.copy(chemicalFormulas = false)) }.save(context)
        assertEquals(false, KeyboardInputPreferences.read(context).chemicalFormulas)
        assertTrue(KeyboardInputPreferences.CHEMICAL_FORMULAS_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `bottom lift cursor is off by default and persists without touching the cursor gesture choice`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.bottomLiftCursor)
        for (enabled in listOf(true, false)) {
            before.copy(gesture = before.gesture.copy(bottomLiftCursor = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.bottomLiftCursor)
            assertEquals(before, after.copy(gesture = after.gesture.copy(bottomLiftCursor = false)))
        }
        assertTrue(KeyboardInputPreferences.BOTTOM_LIFT_CURSOR_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `edge gesture exclusion is off by default and persists on its own`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.edgeGestureExclusion)
        for (enabled in listOf(true, false)) {
            before.copy(gesture = before.gesture.copy(edgeGestureExclusion = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.edgeGestureExclusion)
            assertEquals(before, after.copy(gesture = after.gesture.copy(edgeGestureExclusion = false)))
        }
        assertTrue(KeyboardInputPreferences.EDGE_GESTURE_EXCLUSION_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `quick corner switch for keyboard handwriting defaults on and persists`() {
        // 默认开：老用户升级后手写不占上下滑；关掉才恢复上游规则。
        assertEquals(true, KeyboardInputPreferences().keyboardHandwritingQuickCorner)
        assertEquals(true, KeyboardInputPreferences.read(context).keyboardHandwritingQuickCorner)
        val before = KeyboardInputPreferences.read(context)
        before.copy(handwriting = before.handwriting.copy(keyboardHandwritingQuickCorner = false)).save(context)
        assertEquals(false, KeyboardInputPreferences.read(context).keyboardHandwritingQuickCorner)
        assertTrue(KeyboardInputPreferences.KEYBOARD_HANDWRITING_QUICK_CORNER_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `delete repeat speed defaults to the old feel and persists every step`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.STANDARD, before.deleteRepeatSpeed)
        for (speed in com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries) {
            before.copy(deleteKey = before.deleteKey.copy(deleteRepeatSpeed = speed)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(speed, after.deleteRepeatSpeed)
            assertEquals(before, after.copy(deleteKey = after.deleteKey.copy(deleteRepeatSpeed = before.deleteRepeatSpeed)))
        }
        assertTrue(com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `delete swipe reverse and clear distance default to the old behaviour and persist`() {
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.reverseDeleteSwipe)
        assertEquals(100f, before.clearSwipePercent, 0.001f)
        assertEquals(80f, before.clearSwipeDistanceDp, 0.001f)
        assertEquals(false, before.deleteSwipeReversed)
        before.copy(deleteKey = before.deleteKey.copy(reverseDeleteSwipe = true, clearSwipePercent = 70f)).save(context)
        val after = KeyboardInputPreferences.read(context)
        assertEquals(true, after.reverseDeleteSwipe)
        assertEquals(56f, after.clearSwipeDistanceDp, 0.001f)
        assertEquals(before, after.copy(deleteKey = after.deleteKey.copy(reverseDeleteSwipe = false, clearSwipePercent = 100f)))
        // 12-18 起删除键只看「删除键单独反向」，和角标滑动方向无关。
        assertEquals(true, KeyboardInputPreferences(deleteKey = DeleteKeyPrefs(reverseDeleteSwipe = true)).deleteSwipeReversed)
        assertEquals(true, KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = true), deleteKey = DeleteKeyPrefs(reverseDeleteSwipe = true)).deleteSwipeReversed)
        assertEquals(false, KeyboardInputPreferences(gesture = InputGesturePrefs(reverseSymbolSwipe = true)).deleteSwipeReversed)
        assertTrue(KeyboardInputPreferences.REVERSE_DELETE_SWIPE_KEY in KeyboardInputPreferences.watchedKeys)
        assertTrue(KeyboardInputPreferences.CLEAR_SWIPE_PERCENT_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun `clear distance stays inside the narrow fine-tune range`() {
        assertEquals(70f, normalizeClearSwipePercent(10f), 0.001f)
        assertEquals(120f, normalizeClearSwipePercent(500f), 0.001f)
        assertEquals(90f, normalizeClearSwipePercent(88f), 0.001f)
        assertEquals(100f, normalizeClearSwipePercent(Float.NaN), 0.001f)
    }

    @Test fun `every saved setting refreshes the keyboard already on screen`() {
        // 设置页关掉滑行输入或九键拂动后，正在显示的键盘必须立即改用新值，不能等输入法重启。
        KeyboardInputPreferences().let { next -> next.copy(gesture = next.gesture.copy(t9FlickLetters = true), glide = next.glide.copy(glideTyping = false)) }.save(context)
        val unwatched = values.keys - KeyboardInputPreferences.watchedKeys
        assertTrue("save() 写入但键盘不监听：$unwatched", unwatched.isEmpty())
        assertTrue(SlideKeyboard.entries.all { it.prefKey in values })
    }

    /**
     * 12-18 他：1.16.12、1.16.13 选过「关」的人长按要照旧弹角标。存着的「关」读进来是输入角标开 +「仅长按」：
     * 滑动不出角标（滑出键松手按那个键）、长按弹两格；单选存法和多选存法都一样，存回去再读不变。
     */
    @Test fun `stored off keyboards keep their feel after upgrade`() {
        for (sets in listOf(false, true)) {
            listOf(CornerModes.MIGRATED_KEY, KeySlides.SETS_KEY).forEach { values.remove(it) }
            SlideKeyboard.entries.forEach { values.remove(CornerModes.prefKey(it)); values[it.prefKey] = KeySlide.OFF.name }
            if (sets) values[KeySlides.SETS_KEY] = true
            val read = KeyboardInputPreferences.read(context)
            assertEquals("$sets", KeySlides(setOf(KeySlide.CORNER), setOf(KeySlide.CORNER), setOf(KeySlide.CORNER), setOf(KeySlide.CORNER)),
                read.keySlides)
            assertEquals("$sets", CornerModes.all(CornerMode.LONG_ONLY), read.cornerModes)
            for (kb in SlideKeyboard.entries) {
                assertTrue("$sets $kb 长按弹两格", read.forSlideKeyboard(kb).cornersOnLongPress)
                assertFalse("$sets $kb 滑动不出角标", read.forSlideKeyboard(kb).cornerSwipeActive)
            }
            read.save(context)
            assertEquals("$sets", "CORNER", values[SlideKeyboard.T9.prefKey])
            assertEquals("$sets", CornerMode.LONG_ONLY.name, values[CornerModes.prefKey(SlideKeyboard.T9)])
            assertEquals("$sets", read, KeyboardInputPreferences.read(context))
        }
    }

    /**
     * 旧版本存的「长按」（symbol_input_mode=LONG_PRESS）：勾着角标、开着滑行的键盘都是「滑动＋长按」；
     * 1.16.13 内部版把四个键盘的角标都去掉存过（多选存法、长按、一个都没勾）：也换回输入角标开 +「滑动＋长按」。
     */
    @Test fun `stored long press corners become swipe plus long press on every keyboard`() {
        values["symbol_input_mode"] = SymbolInputMode.LONG_PRESS.name
        values[KeySlides.SETS_KEY] = true
        values[SlideKeyboard.CHINESE_LETTERS.prefKey] = "CORNER+CURSOR"
        values[SlideKeyboard.MERGED.prefKey] = "CORNER+KEY_LETTERS"
        values[SlideKeyboard.T9.prefKey] = "CORNER"
        values[SlideKeyboard.OTHER_LETTERS.prefKey] = "GLIDE"
        val read = KeyboardInputPreferences.read(context)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.CURSOR), read.keySlides.chineseLetters)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.KEY_LETTERS), read.keySlides.merged)
        assertEquals(setOf(KeySlide.CORNER), read.keySlides.t9)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.GLIDE), read.keySlides.otherLetters)
        assertEquals(CornerModes.all(CornerMode.SWIPE_LONG), read.cornerModes)
        for (kb in listOf(SlideKeyboard.CHINESE_LETTERS, SlideKeyboard.MERGED, SlideKeyboard.T9)) {
            assertFalse("$kb", read.forSlideKeyboard(kb).cornersOnLongPress)
            assertEquals("$kb", SymbolInputMode.LONG_PRESS, read.forSlideKeyboard(kb).symbolInputMode)
        }
        assertEquals(CornerMode.LONG_ONLY, read.effectiveCornerMode(SlideKeyboard.OTHER_LETTERS))
        read.save(context)
        assertEquals("CORNER+CURSOR", values[SlideKeyboard.CHINESE_LETTERS.prefKey])
        assertEquals(read, KeyboardInputPreferences.read(context))
        // 1.16.13 去掉角标的存法。
        values.remove(CornerModes.MIGRATED_KEY)
        SlideKeyboard.entries.forEach { values.remove(CornerModes.prefKey(it)) }
        values[SlideKeyboard.CHINESE_LETTERS.prefKey] = "CURSOR"
        values[SlideKeyboard.MERGED.prefKey] = "KEY_LETTERS"
        values[SlideKeyboard.T9.prefKey] = "OFF"
        values[SlideKeyboard.OTHER_LETTERS.prefKey] = "GLIDE"
        val stripped = KeyboardInputPreferences.read(context)
        assertTrue(SlideKeyboard.entries.all { KeySlide.CORNER in stripped.keySlides[it] })
        assertEquals(CornerModes.all(CornerMode.SWIPE_LONG), stripped.cornerModes)
        // 1.16.12 的单选存法（没有 key_slide_sets）加长按：光标、笔画升级时补回角标，方式「滑动＋长按」。
        values.remove(KeySlides.SETS_KEY)
        values.remove(CornerModes.MIGRATED_KEY)
        SlideKeyboard.entries.forEach { values.remove(CornerModes.prefKey(it)) }
        values[SlideKeyboard.CHINESE_LETTERS.prefKey] = KeySlide.STROKE.name
        values[SlideKeyboard.T9.prefKey] = KeySlide.CORNER.name
        val single = KeyboardInputPreferences.read(context)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.STROKE), single.keySlides.chineseLetters)
        assertEquals(setOf(KeySlide.CORNER), single.keySlides.t9)
        assertEquals(CornerMode.SWIPE_LONG, single.cornerModes.chineseLetters)
    }

    /** 12-14 查重复：键上滑动只存 key_slide_* 一份，旧开关 save() 只删不写；旧备份里的旧开关读一次就并进来。 */
    @Test fun `key slides are stored once and old switches are folded in then removed`() {
        values["glide_typing_v2"] = true
        values["glide_typing"] = true
        values["t9_flick_letters"] = false
        val upgraded = KeyboardInputPreferences.read(context)
        assertEquals(true, upgraded.glideTyping)
        upgraded.save(context)
        assertTrue(KeyboardInputPreferences.LEGACY_SLIDE_KEYS.none { it in values })
        assertEquals("CORNER+GLIDE", values[SlideKeyboard.OTHER_LETTERS.prefKey])
        assertEquals(upgraded.keySlides, KeyboardInputPreferences.read(context).keySlides)
        // 「移动光标」记在 key_slide_*，cursor_gesture_mode 只存长按空格那一层
        val cursor = upgraded.toggleKeySlide(SlideKeyboard.OTHER_LETTERS, KeySlide.CURSOR, true)
        cursor.save(context)
        assertTrue(values["cursor_gesture_mode"] != CursorGestureMode.KEYBOARD.name)
        assertEquals(setOf(KeySlide.CORNER, KeySlide.CURSOR), KeyboardInputPreferences.read(context).keySlides[SlideKeyboard.OTHER_LETTERS])
        // 恢复一份旧备份：只带旧开关，按旧开关算（滑行和光标冲突，光标关掉；输入角标留着）
        values["glide_typing_v2"] = true
        assertEquals(setOf(KeySlide.CORNER, KeySlide.GLIDE), KeyboardInputPreferences.read(context).keySlides[SlideKeyboard.OTHER_LETTERS])
    }

    /** 12-19 合入上游后，面板开关要读存着的设置再改：键盘视图那份存盘会把刚改的开关按 key_slide_* 还原。 */
    @Test fun `toolbar handwriting switch replaces stored chinese glide`() {
        KeyboardInputPreferences.read(context).toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true).save(context)
        assertTrue(KeyboardInputPreferences.read(context).chineseGlideTyping)
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(context, chinese = true)
        val after = KeyboardInputPreferences.read(context)
        assertEquals(true, after.keyboardHandwriting)
        assertEquals(false, after.chineseGlideTyping)
        assertTrue(KeySlide.HANDWRITING in after.keySlides.chineseLetters)
        assertFalse(KeySlide.GLIDE in after.keySlides.chineseLetters)
        val view = after.forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).copy(slideView = true)
        assertTrue(ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(view))
        assertFalse(ToolbarButton.GLIDE.gestureOn(view, chinese = true))
    }

    @Test fun `toolbar glide switch replaces stored keyboard handwriting`() {
        KeyboardInputPreferences.read(context).toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true).save(context)
        ToolbarButton.KEYBOARD_HANDWRITING.flipGesture(context, chinese = true)
        ToolbarButton.GLIDE.flipGesture(context, chinese = true)
        val after = KeyboardInputPreferences.read(context)
        assertTrue(after.chineseGlideTyping)
        assertTrue(KeySlide.GLIDE in after.keySlides.chineseLetters)
        assertFalse(KeySlide.HANDWRITING in after.keySlides.chineseLetters)
        val view = after.forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).copy(slideView = true)
        assertTrue(ToolbarButton.GLIDE.gestureOn(view, chinese = true))
        assertFalse(ToolbarButton.KEYBOARD_HANDWRITING.gestureOn(view))
    }

    /** 工具栏的笔画输入开关：打开后键盘手写让位，滑行留着（笔画输入只在有候选时接管那一笔，用户 12-22）。 */
    @Test fun `toolbar stroke switch persists and turns off handwriting but keeps glide`() {
        KeyboardInputPreferences.read(context).toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true).save(context)
        ToolbarButton.STROKE_INPUT.flipGesture(context, chinese = true)
        val on = KeyboardInputPreferences.read(context)
        assertTrue(on.strokeInput)
        assertFalse(on.keyboardHandwriting)
        assertFalse(KeySlide.HANDWRITING in on.keySlides.chineseLetters)
        // 滑行不再被笔画输入顶掉：没候选时那一笔归滑行。
        assertTrue(on.chineseGlideTyping)
        assertTrue(KeySlide.GLIDE in on.keySlides.chineseLetters)
        val view = on.forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).copy(slideView = true)
        assertTrue(ToolbarButton.STROKE_INPUT.gestureOn(view))
        assertTrue(ToolbarButton.GLIDE.gestureOn(view, chinese = true))
        ToolbarButton.STROKE_INPUT.flipGesture(context, chinese = true)
        assertFalse(KeyboardInputPreferences.read(context).strokeInput)
        // 关掉笔画输入不动滑行。
        assertTrue(KeyboardInputPreferences.read(context).chineseGlideTyping)
    }

    /** 设置页的笔画输入开关与工具栏同规则：只与键盘手写互斥，滑行照旧留着。 */
    @Test fun `settings screen stroke input and handwriting switches persist and exclude each other`() {
        KeyboardInputPreferences.read(context).toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true).save(context)
        KeyboardInputPreferences.read(context).withStrokeInput(true).save(context)
        val stroke = KeyboardInputPreferences.read(context)
        assertTrue(stroke.strokeInput)
        // 笔画输入和滑行不互斥：两个可以同时开着。
        assertTrue(stroke.chineseGlideTyping)
        assertTrue(KeySlide.GLIDE in stroke.keySlides.chineseLetters)
        // 键盘手写和笔画输入是真抢同一片按键区，仍然互斥。
        KeyboardInputPreferences.read(context).withKeyboardHandwriting(true).save(context)
        val handwriting = KeyboardInputPreferences.read(context)
        assertTrue(handwriting.keyboardHandwriting)
        assertFalse(handwriting.strokeInput)
        assertTrue(KeySlide.HANDWRITING in handwriting.keySlides.chineseLetters)
    }

    /** 键盘视图副本上改手写，当场就把 keySlides 结算好，存盘不再被旧集合冲掉。 */
    @Test fun `keyboard view handwriting change updates key slides before save`() {
        KeyboardInputPreferences.read(context).toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true).save(context)
        val view = KeyboardInputPreferences.read(context)
            .forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).copy(slideView = true)
        val updated = view.withKeyboardHandwriting(true)
        assertTrue(updated.keyboardHandwriting)
        assertTrue(KeySlide.HANDWRITING in updated.keySlides.chineseLetters)
        assertFalse(KeySlide.GLIDE in updated.keySlides.chineseLetters)
        assertEquals(updated.keySlides.legacy(), updated.legacySlideFlags)
        updated.save(context)
        val saved = KeyboardInputPreferences.read(context)
        assertTrue(saved.keyboardHandwriting)
        assertFalse(saved.chineseGlideTyping)
        assertTrue(KeySlide.HANDWRITING in saved.keySlides.chineseLetters)
        assertFalse(KeySlide.GLIDE in saved.keySlides.chineseLetters)
        assertEquals(saved.keySlides.legacy(), saved.legacySlideFlags)

        // 笔画辅助（键上滑动里的 STROKE）是另一项，开手写不碰它；同时开着英文滑行也一样。
        KeyboardInputPreferences.read(context).withKeyboardHandwriting(false).save(context)
        KeyboardInputPreferences.read(context)
            .toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.STROKE, true)
            .toggleKeySlide(SlideKeyboard.OTHER_LETTERS, KeySlide.GLIDE, true)
            .save(context)
        val strokeView = KeyboardInputPreferences.read(context)
            .forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).copy(slideView = true)
        val withStrokeKept = strokeView.withKeyboardHandwriting(true)
        assertTrue(KeySlide.STROKE in withStrokeKept.keySlides.chineseLetters)
        assertTrue(withStrokeKept.strokeAssistSlide)
        assertTrue(withStrokeKept.keyboardHandwriting)
        withStrokeKept.save(context)
        val afterStroke = KeyboardInputPreferences.read(context)
        assertTrue(KeySlide.STROKE in afterStroke.keySlides.chineseLetters)
        assertTrue(afterStroke.strokeAssistSlide)
        assertTrue(afterStroke.keyboardHandwriting)
        assertFalse(afterStroke.glideTyping)
        assertEquals(afterStroke.keySlides.legacy(), afterStroke.legacySlideFlags)
    }

    /** 从英文滑行视图上开笔画输入：手写关掉、strokeInput 存得住；三个滑行和笔画辅助不误伤。 */
    @Test fun `keyboard view stroke change updates key slides before save`() {
        // 三个滑行先都开着，才能验证笔画输入不再把它们顶掉（用户 12-22）。
        KeyboardInputPreferences.read(context)
            .toggleKeySlide(SlideKeyboard.OTHER_LETTERS, KeySlide.GLIDE, true)
            .toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.GLIDE, true)
            .toggleKeySlide(SlideKeyboard.T9, KeySlide.GLIDE, true).save(context)
        assertTrue(KeyboardInputPreferences.read(context).glideTyping)
        val view = KeyboardInputPreferences.read(context)
            .forSlideKeyboard(SlideKeyboard.OTHER_LETTERS).copy(slideView = true)
        val updated = view.withStrokeInput(true)
        assertTrue(updated.strokeInput)
        assertEquals(updated.keySlides.legacy(), updated.legacySlideFlags)
        updated.save(context)
        val saved = KeyboardInputPreferences.read(context)
        assertTrue(saved.strokeInput)
        assertFalse(saved.keyboardHandwriting)
        // 滑行不再被笔画输入顶掉（用户 12-22）。
        assertTrue(saved.glideTyping)
        assertTrue(saved.chineseGlideTyping)
        assertTrue(saved.t9GlideTyping)
        assertTrue(KeySlide.GLIDE in saved.keySlides.otherLetters)
        assertFalse(KeySlide.HANDWRITING in saved.keySlides.chineseLetters)
        assertEquals(saved.keySlides.legacy(), saved.legacySlideFlags)

        // 开着笔画辅助时再从中文 26 键视图上开笔画输入，STROKE 仍在集合里，不被误清。
        KeyboardInputPreferences.read(context).toggleKeySlide(SlideKeyboard.CHINESE_LETTERS, KeySlide.STROKE, true).save(context)
        val strokeView = KeyboardInputPreferences.read(context)
            .forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS).copy(slideView = true)
        val updatedStroke = strokeView.withStrokeInput(true)
        assertTrue(KeySlide.STROKE in updatedStroke.keySlides.chineseLetters)
        assertTrue(updatedStroke.strokeAssistSlide)
        assertEquals(updatedStroke.keySlides.legacy(), updatedStroke.legacySlideFlags)
        updatedStroke.save(context)
        val afterStroke = KeyboardInputPreferences.read(context)
        assertTrue(afterStroke.strokeInput)
        assertTrue(KeySlide.STROKE in afterStroke.keySlides.chineseLetters)
        assertTrue(afterStroke.strokeAssistSlide)
        assertFalse(KeySlide.HANDWRITING in afterStroke.keySlides.chineseLetters)
        assertEquals(afterStroke.keySlides.legacy(), afterStroke.legacySlideFlags)
    }

    private val context = mock<Context>()
    private val prefs = mock<SharedPreferences>()
    private val editor = mock<SharedPreferences.Editor>()
    private val values = mutableMapOf<String, Any>()

    @Before
    fun setUp() {
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(prefs.contains(any())).thenAnswer { values.containsKey(it.getArgument<String>(0)) }
        whenever(prefs.getInt(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Int ?: it.getArgument<Int>(1)
        }
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer {
            values[it.getArgument<String>(0)] as? String ?: it.getArgument<String?>(1)
        }
        whenever(prefs.getBoolean(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Boolean ?: it.getArgument<Boolean>(1)
        }
        whenever(prefs.getFloat(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Float ?: it.getArgument<Float>(1)
        }
        whenever(editor.putString(any(), anyOrNull())).thenAnswer {
            val value = it.getArgument<String?>(1)
            if (value != null) values[it.getArgument(0)] = value
            editor
        }
        whenever(editor.putBoolean(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Boolean>(1)
            editor
        }
        whenever(editor.putFloat(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Float>(1)
            editor
        }
        whenever(editor.putInt(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Int>(1)
            editor
        }
        whenever(editor.remove(any())).thenAnswer {
            values.remove(it.getArgument<String>(0))
            editor
        }
    }

    @Test
    fun `existing installs default to cursor hold and usable sensitivity`() {
        val settings = KeyboardInputPreferences.read(context)
        assertEquals(SpaceHoldAction.CURSOR, settings.spaceHold)
        assertEquals(0.2f, settings.cursorHoldSeconds, 0f)
        assertEquals(200L, settings.spaceHoldDelayMs)
        assertEquals(10f, settings.cursorStepDp, 0f)
        assertEquals(1.2f, settings.keyTextScale, 0f)
        assertEquals(1.2f, KeyboardInputPreferences().keyTextScale, 0f)
        values["key_text_scale"] = 1.15f
        assertEquals(1.15f, KeyboardInputPreferences.read(context).keyTextScale, 0f)
        assertEquals(0.5f, settings.handwritingPauseSeconds, 0f)
        assertNull(settings.symbols())
    }

    @Test fun `visual effects are opt in and explicit choices are respected`() {
        assertEquals(false, KeyboardInputPreferences.read(context).keyGlowEnabled)
        // 按键浮标默认开（用户 11-09），关掉的照样关。
        assertEquals(true, KeyboardInputPreferences.read(context).showPressBubble)
        values["key_glow_enabled"] = true
        values[SettingsPreferences.KEY_SHOW_PRESS_BUBBLE] = false
        assertEquals(true, KeyboardInputPreferences.read(context).keyGlowEnabled)
        assertEquals(false, KeyboardInputPreferences.read(context).showPressBubble)
    }

    @Test fun `frosted glass is opt in and survives unrelated input preference saves`() {
        assertEquals(FrostedGlassConfig(), KeyboardInputPreferences.read(context).frostedGlass)
        val effect = FrostedGlassConfig(true, 18f, 0.7f, 0.3f)
        FrostedGlassPreferences.save(context, effect)
        // 保存的是用户值；键盘实际使用的值只会为可读性加深，不会更透。
        fun assertKept() {
            assertEquals(effect, FrostedGlassPreferences.read(context))
            val shown = KeyboardInputPreferences.read(context).frostedGlass
            assertEquals(effect.blurRadiusDp, shown.blurRadiusDp, 0f)
            assertTrue(shown.enabled && shown.backgroundOpacity >= effect.backgroundOpacity &&
                shown.keyOpacity >= effect.keyOpacity)
        }
        assertKept()
        KeyboardInputPreferences(gesture = InputGesturePrefs(spaceHold = SpaceHoldAction.REPEAT)).save(context)
        assertKept()
        assertEquals(false, KeyboardInputPreferences.read(context).keyGlowEnabled)
    }

    @Test fun `rendered appearance chooses its own glass controls despite saved display mode`() {
        values["dark_mode"] = 0
        // 浅色、深色各存各的：后存的浅色不改深色。
        val dark = FrostedGlassConfig(true, 15f, 0.84f, 0.24f)
        val light = FrostedGlassConfig(true, 11f, 0.30f, 0.84f)
        FrostedGlassPreferences.save(context, dark, true)
        FrostedGlassPreferences.save(context, light, false)
        // 白色玻璃显示时底色补到 WHITE_GLASS_PANEL_OPACITY（保存的值不变）。
        val shownLight = light.copy(backgroundOpacity = WHITE_GLASS_PANEL_OPACITY)
        assertEquals(dark, KeyboardInputPreferences.read(context, true).frostedGlass)
        assertEquals(shownLight, KeyboardInputPreferences.read(context, false).frostedGlass)
        values["dark_mode"] = 1
        assertEquals(shownLight, KeyboardInputPreferences.read(context, false).frostedGlass)
        assertEquals(dark, KeyboardInputPreferences.read(context).frostedGlass)
    }

    @Test
    fun `saved input preferences can be read without restarting the app`() {
        val changed = KeyboardInputPreferences(gesture = InputGesturePrefs(spaceHold = SpaceHoldAction.REPEAT, cursorStepDp = 6f), appearance = AppearancePrefs(keyTextScale = 1.4f, showPressBubble = true), layout = LayoutPrefs(fixedSymbols = "…\n→")) // 按键浮标是单独的设置，默认开
        changed.save(context)
        assertEquals(changed, KeyboardInputPreferences.read(context))
        changed.copy(gesture = changed.gesture.copy(spaceHold = SpaceHoldAction.CURSOR, cursorStepDp = 24f)).save(context)
        assertEquals(SpaceHoldAction.CURSOR, KeyboardInputPreferences.read(context).spaceHold)
        assertEquals(24f, KeyboardInputPreferences.read(context).cursorStepDp, 0f)
    }

    @Test fun `cursor hold delay persists tenths normalizes invalid values and leaves other actions unchanged`() {
        for (tenth in 1..10) {
            val seconds = tenth / 10f
            KeyboardInputPreferences(gesture = InputGesturePrefs(cursorHoldSeconds = seconds)).save(context)
            val restored = KeyboardInputPreferences.read(context)
            assertEquals(seconds, restored.cursorHoldSeconds, 0f)
            assertEquals(tenth * 100L, restored.spaceHoldDelayMs)
            for (action in listOf(SpaceHoldAction.REPEAT, SpaceHoldAction.VOICE_TOGGLE)) {
                assertEquals("every space hold action uses the space hold delay", tenth * 100L,
                    restored.copy(gesture = restored.gesture.copy(spaceHold = action, cursorGesture = CursorGestureMode.NONE)).spaceHoldDelayMs)
                assertEquals("Space cursor override uses its configured delay", tenth * 100L,
                    restored.copy(gesture = restored.gesture.copy(spaceHold = action, cursorGesture = CursorGestureMode.SPACE)).spaceHoldDelayMs)
            }
        }
        val invalid = listOf(
            Float.NaN to 0.2f,
            Float.POSITIVE_INFINITY to 0.2f,
            Float.NEGATIVE_INFINITY to 0.2f,
            -1f to 0.1f,
            9f to 1f,
            0.26f to 0.3f,
        )
        for ((stored, expected) in invalid) {
            values["cursor_hold_seconds"] = stored
            assertEquals("Read normalizes $stored", expected, KeyboardInputPreferences.read(context).cursorHoldSeconds, 0f)
            KeyboardInputPreferences(gesture = InputGesturePrefs(cursorHoldSeconds = stored)).save(context)
            assertEquals("Save normalizes $stored", expected, values["cursor_hold_seconds"] as Float, 0f)
            assertEquals(expected, KeyboardInputPreferences.read(context).cursorHoldSeconds, 0f)
        }
    }

    @Test
    fun `legacy voice hold migrates to cursor`() {
        values["space_hold_action"] = "VOICE"
        assertEquals(SpaceHoldAction.CURSOR, KeyboardInputPreferences.read(context).spaceHold)
    }

    @Test fun `symbol input keeps swipe default and persists an explicit hold choice`() {
        assertEquals(SymbolInputMode.SWIPE_UP, KeyboardInputPreferences.read(context).symbolInputMode)
        val hold = KeyboardInputPreferences(gesture = InputGesturePrefs(symbolInputMode = SymbolInputMode.LONG_PRESS, spaceHold = SpaceHoldAction.VOICE_TOGGLE, cursorGesture = CursorGestureMode.KEYBOARD), appearance = AppearancePrefs(showPressBubble = true))
        hold.save(context)
        // 键盘面板滑动光标（cursorGesture=KEYBOARD）= 四类键盘都加上「移动光标」，输入角标留着；存了读回就是那样。
        val back = KeyboardInputPreferences.read(context)
        assertTrue(SlideKeyboard.entries.all { back.keySlides[it] == setOf(KeySlide.CORNER, KeySlide.CURSOR) })
        assertEquals(SymbolInputMode.LONG_PRESS, back.symbolInputMode)
        assertEquals(hold.copy(keySlides = back.keySlides, fourteenLetterSwipe = false), back)
        hold.copy(symbolInputMode = SymbolInputMode.SWIPE_UP).save(context)
        assertEquals(SymbolInputMode.SWIPE_UP, KeyboardInputPreferences.read(context).symbolInputMode)
        values["symbol_input_mode"] = "unknown-future-mode"
        assertEquals(SymbolInputMode.SWIPE_UP, KeyboardInputPreferences.read(context).symbolInputMode)
        assertEquals(SpaceHoldAction.VOICE_TOGGLE, KeyboardInputPreferences.read(context).effectiveSpaceHold)
    }

    @Test fun `explicit new voice toggle survives save while cursor override preserves it`() {
        val voice = KeyboardInputPreferences(gesture = InputGesturePrefs(spaceHold = SpaceHoldAction.VOICE_TOGGLE, cursorGesture = CursorGestureMode.KEYBOARD))
        voice.save(context)
        assertEquals(SpaceHoldAction.VOICE_TOGGLE, KeyboardInputPreferences.read(context).effectiveSpaceHold)
        voice.copy(gesture = voice.gesture.copy(cursorGesture = CursorGestureMode.SPACE)).save(context)
        assertEquals(SpaceHoldAction.CURSOR, KeyboardInputPreferences.read(context).effectiveSpaceHold)
        assertEquals(SpaceHoldAction.VOICE_TOGGLE, KeyboardInputPreferences.read(context).spaceHold)
    }

    @Test
    fun `unknown modes and invalid numeric settings recover to usable defaults`() {
        values["space_hold_action"] = "REMOVED_MODE"
        values["cursor_step_dp"] = Float.NaN
        values["key_text_scale"] = Float.POSITIVE_INFINITY
        val settings = KeyboardInputPreferences.read(context)
        assertEquals(SpaceHoldAction.CURSOR, settings.spaceHold)
        assertEquals(10f, settings.cursorStepDp, 0f)
        assertEquals(1.2f, settings.keyTextScale, 0f)
    }

    @Test
    fun `fixed symbols preserve phrases and emoji while removing blank duplicate lines`() {
        val settings = KeyboardInputPreferences(layout = LayoutPrefs(fixedSymbols = " … \n\n👨‍👩‍👧‍👦\n自定义短语\n…\n"))
        assertEquals(listOf("…", "👨‍👩‍👧‍👦", "自定义短语"), settings.symbols())
        assertNull(settings.copy(layout = settings.layout.copy(fixedSymbols = " \n \n")).symbols())
    }
    @Test fun `handwriting pause persists and rejects invalid intervals`() {
        KeyboardInputPreferences(handwriting = HandwritingPrefs(handwritingPauseSeconds = 1.8f)).save(context)
        assertEquals(1.8f, KeyboardInputPreferences.read(context).handwritingPauseSeconds, 0f)
        for ((stored, expected) in listOf(Float.NaN to 0.5f, -1f to 0.1f, 9f to 2.5f)) {
            values["handwriting_pause_seconds_v2"] = stored
            assertEquals(expected, KeyboardInputPreferences.read(context).handwritingPauseSeconds, 0f)
        }
    }

    @Test fun `legacy one second default migrates but new explicit one second persists`() {
        values["handwriting_pause_seconds"] = 1f
        assertEquals(0.5f, KeyboardInputPreferences.read(context).handwritingPauseSeconds, 0f)
        KeyboardInputPreferences(handwriting = HandwritingPrefs(handwritingPauseSeconds = 1f)).save(context)
        assertEquals(1f, KeyboardInputPreferences.read(context).handwritingPauseSeconds, 0f)
    }
    @Test fun `handwriting delay saves tenths with a half second default`() {
        for (tenth in 1..25) {
            val value = tenth / 10f
            KeyboardInputPreferences(handwriting = HandwritingPrefs(handwritingPauseSeconds = value)).save(context)
            assertEquals(value, KeyboardInputPreferences.read(context).handwritingPauseSeconds, 0f)
        }
        KeyboardInputPreferences(handwriting = HandwritingPrefs(handwritingPauseSeconds = 0.56f)).save(context)
        assertEquals(0.6f, KeyboardInputPreferences.read(context).handwritingPauseSeconds, 0f)
    }

    @Test fun `split keyboard is opt in and persists independently of input settings`() {
        assertEquals(false, KeyboardInputPreferences.read(context).splitKeyboardEnabled)
        SettingsPreferences.setSplitKeyboardEnabled(context, true)
        assertEquals(true, KeyboardInputPreferences.read(context).splitKeyboardEnabled)
        KeyboardInputPreferences().save(context)
        assertEquals(true, SettingsPreferences.isSplitKeyboardEnabled(context))
        SettingsPreferences.setSplitKeyboardEnabled(context, false)
        assertEquals(false, KeyboardInputPreferences.read(context).splitKeyboardEnabled)
    }

    /** 「数字位置」：新键读不到就是 1 2 3 在上（和以前一样），选了 7 8 9 在上要能读回来，正在显示的键盘要听这个键。 */
    @Test fun `number pad order defaults to 123 on top and persists independently`() {
        assertEquals(false, KeyboardInputPreferences.read(context).numberPadTop789)
        assertTrue(SettingsPreferences.KEY_NUMBER_PAD_TOP_789 in KeyboardInputPreferences.watchedKeys)
        SettingsPreferences.setNumberPadTop789(context, true)
        assertEquals(true, KeyboardInputPreferences.read(context).numberPadTop789)
        KeyboardInputPreferences().save(context)
        assertEquals(true, SettingsPreferences.isNumberPadTop789(context))
        SettingsPreferences.setNumberPadTop789(context, false)
        assertEquals(false, KeyboardInputPreferences.read(context).numberPadTop789)
    }

    /** 手机与直板平板竖屏分体均不分开，但存着的「分体键盘」不改；转到横屏再分开。 */
    @Test fun `split keyboard shows only on wide screens and keeps the stored choice`() {
        SettingsPreferences.setSplitKeyboardEnabled(context, true)
        assertEquals(false, SettingsPreferences.isSplitKeyboardShown(context, 393, 853, 393))
        assertEquals(false, SettingsPreferences.isSplitKeyboardShown(context, 934, 1493, 934))
        assertEquals(true, SettingsPreferences.isSplitKeyboardEnabled(context))
        assertEquals(true, KeyboardInputPreferences.read(context).splitKeyboardEnabled)
        assertEquals(true, SettingsPreferences.isSplitKeyboardShown(context, 853, 393, 393))
        assertEquals(true, SettingsPreferences.isSplitKeyboardShown(context, 1493, 934, 934))
        SettingsPreferences.setSplitKeyboardEnabled(context, false)
        assertEquals(false, SettingsPreferences.isSplitKeyboardShown(context, 393, 853, 393))
        assertEquals(false, SettingsPreferences.isSplitKeyboardShown(context, 853, 393, 393))
        assertEquals(false, SettingsPreferences.isSplitKeyboardShown(context, 1493, 934, 934))
    }

    @Test fun `switching key lighting preserves legacy bounce and manual overrides`() {
        for (glow in listOf(false, true)) for (animation in listOf(null, false, true)) {
            for (mode in KeyFaceLight.entries) {
                values.clear()
                values[KeyEffectPreferences.GLOW] = glow
                if (animation != null) values[KeyEffectPreferences.ANIMATION] = animation
                KeyEffectPreferences.setFaceLight(prefs, mode)
                val input = KeyboardInputPreferences.read(context)
                assertEquals(animation ?: glow, input.keyAnimationEnabled)
                assertEquals(mode != KeyFaceLight.OFF, input.keyHighlightEnabled)
                assertEquals(mode == KeyFaceLight.GLOW, input.keyGlowEnabled)
                assertEquals(mode, KeyFaceLight.from(input.keyHighlightEnabled, input.keyGlowEnabled))
            }
        }
    }

    @Test fun `legacy combined preference preserves both effects until edited independently`() {
        for (old in listOf(false, true)) {
            values.clear()
            values[KeyEffectPreferences.GLOW] = old
            assertEquals(old, KeyboardInputPreferences.read(context).keyAnimationEnabled)
            KeyEffectPreferences.setGlowEnabled(prefs, !old)
            assertEquals(old, KeyboardInputPreferences.read(context).keyAnimationEnabled)
            assertEquals(!old, KeyboardInputPreferences.read(context).keyGlowEnabled)
            KeyEffectPreferences.setGlowEnabled(prefs, old)
            assertEquals(old, KeyboardInputPreferences.read(context).keyAnimationEnabled)
        }
    }

    @Test fun `all four combinations persist without one switch changing the other`() {
        for (glow in listOf(false, true)) for (animation in listOf(false, true)) {
            values.clear()
            KeyEffectPreferences.setAnimationEnabled(prefs, animation)
            KeyEffectPreferences.setGlowEnabled(prefs, glow)
            val effects = KeyboardInputPreferences.read(context)
            assertEquals(glow, effects.keyGlowEnabled)
            assertEquals(animation, effects.keyAnimationEnabled)
            KeyboardInputPreferences().save(context)
            assertEquals(glow, KeyboardInputPreferences.read(context).keyGlowEnabled)
            assertEquals(animation, KeyboardInputPreferences.read(context).keyAnimationEnabled)
            KeyEffectPreferences.setAnimationEnabled(prefs, !animation)
            assertEquals(glow, KeyboardInputPreferences.read(context).keyGlowEnabled)
        }
        values.clear()
        KeyEffectPreferences.setGlowEnabled(prefs, true)
        assertEquals(false, KeyboardInputPreferences.read(context).keyAnimationEnabled)
    }

    @Test fun `language key and space have separate hold delays with their own defaults`() {
        val defaults = KeyboardInputPreferences()
        assertEquals(0.15f, defaults.languageMenuHoldSeconds, 0f)
        assertEquals(200L, defaults.spaceHoldDelayMs)
        KeyboardInputPreferences(gesture = InputGesturePrefs(languageMenuHoldSeconds = 0.35f, cursorHoldSeconds = 0.6f)).save(context)
        val restored = KeyboardInputPreferences.read(context)
        assertEquals(0.35f, restored.languageMenuHoldSeconds, 0f)
        assertEquals(600L, restored.spaceHoldDelayMs)
    }

    @Test fun `stored old language hold default migrates to new default but custom values stay`() {
        values["language_key_hold_seconds"] = 0.1f
        assertEquals(0.15f, KeyboardInputPreferences.read(context).languageMenuHoldSeconds, 0f)
        values["language_key_hold_seconds"] = 0.35f
        assertEquals(0.35f, KeyboardInputPreferences.read(context).languageMenuHoldSeconds, 0f)
        KeyboardInputPreferences(gesture = InputGesturePrefs(languageMenuHoldSeconds = 0.1f)).save(context)
        assertEquals(0.1f, KeyboardInputPreferences.read(context).languageMenuHoldSeconds, 0f)
    }

    @Test fun `corner long press delay defaults to 0_5 s, persists, is bounded and caps glide takeover`() {
        // 用户 11-08：关闭角标滑动后长按时间要能调。用户 11-15：默认改成 0.5 秒（原来 0.3 秒）。
        assertEquals(0.5f, KeyboardInputPreferences().symbolLongPressSeconds, 0f)
        assertEquals(500L, KeyboardInputPreferences.read(context).symbolLongPressMs)
        KeyboardInputPreferences(gesture = InputGesturePrefs(symbolInputMode = SymbolInputMode.LONG_PRESS, symbolLongPressSeconds = 0.55f)).save(context)
        val restored = KeyboardInputPreferences.read(context)
        assertEquals(0.55f, restored.symbolLongPressSeconds, 0.001f)
        assertEquals(550L, restored.symbolLongPressMs)
        assertTrue("symbol_long_press_seconds_v2" in KeyboardInputPreferences.watchedKeys)
        assertEquals(0.1f, normalizeSymbolLongPressSeconds(0f), 0f)
        assertEquals(1f, normalizeSymbolLongPressSeconds(5f), 0f)
        assertEquals(0.5f, normalizeSymbolLongPressSeconds(Float.NaN), 0f)
        assertEquals(0.25f, normalizeSymbolLongPressSeconds(0.26f), 0.001f)
        // 滑行接管的按住上限：滑动输入不变；长按输入时不晚于角标输入的那一刻。
        assertEquals(300L, KeyboardInputPreferences(gesture = InputGesturePrefs(symbolLongPressSeconds = 0.15f)).glideHoldMs)
        assertEquals(150L, KeyboardInputPreferences(gesture = InputGesturePrefs(symbolInputMode = SymbolInputMode.LONG_PRESS, symbolLongPressSeconds = 0.15f)).glideHoldMs)
        assertEquals(300L, KeyboardInputPreferences(gesture = InputGesturePrefs(symbolInputMode = SymbolInputMode.LONG_PRESS, symbolLongPressSeconds = 0.8f)).glideHoldMs)
        // 开着 26 键滑行时也一样：滑行按住上限取滑行原上限 300 和角标长按时长的较短者（角标选长按类时滑行接管上下滑）。
        assertEquals(150L, KeyboardInputPreferences(gesture = InputGesturePrefs(symbolLongPressSeconds = 0.15f), glide = GlidePrefs(glideTyping = true)).glideHoldMs)
    }

    @Test fun `japanese direct kana and symbol return switches reach the keyboard snapshot and are watched`() {
        // 假名直出两开关和「选完符号自动返回」由设置页/符号页写盘，键盘读这份快照：改完偏好监听器重读，键盘和符号页立即跟上。
        val defaults = KeyboardInputPreferences()
        assertEquals(false, defaults.japaneseDirectKana)
        assertEquals(false, defaults.japaneseDirectKanaKatakana)
        assertEquals(false, defaults.symbolReturnAfterPick)
        for (key in listOf(SettingsPreferences.KEY_JAPANESE_DIRECT_KANA,
            SettingsPreferences.KEY_JAPANESE_DIRECT_KANA_KATAKANA, SettingsPreferences.KEY_SYMBOL_RETURN_AFTER_PICK)) {
            assertTrue("$key 不在 watchedKeys 里", key in KeyboardInputPreferences.watchedKeys)
        }
        for (on in listOf(true, false)) {
            values[SettingsPreferences.KEY_JAPANESE_DIRECT_KANA] = on
            values[SettingsPreferences.KEY_JAPANESE_DIRECT_KANA_KATAKANA] = !on
            values[SettingsPreferences.KEY_SYMBOL_RETURN_AFTER_PICK] = on
            val read = KeyboardInputPreferences.read(context)
            assertEquals(on, read.japaneseDirectKana)
            assertEquals(!on, read.japaneseDirectKanaKatakana)
            assertEquals(on, read.symbolReturnAfterPick)
            // 快照里的份是只读的：save() 不写也不删这三个键，不会把设置页/符号页的值盖掉。
            read.save(context)
            assertEquals(on, values[SettingsPreferences.KEY_JAPANESE_DIRECT_KANA])
            assertEquals(!on, values[SettingsPreferences.KEY_JAPANESE_DIRECT_KANA_KATAKANA])
            assertEquals(on, values[SettingsPreferences.KEY_SYMBOL_RETURN_AFTER_PICK])
        }
    }

    @Test fun `hide corner disables swipe defaults off, persists and is watched`() {
        // 新开关默认关：隐藏角标时还是能盲滑输入；开着才把不显示角标那一侧的滑动停掉。
        assertEquals(false, KeyboardInputPreferences().hideCornerDisablesSwipe)
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.hideCornerDisablesSwipe)
        assertTrue(KeyboardInputPreferences.HIDE_CORNER_DISABLES_SWIPE_KEY in KeyboardInputPreferences.watchedKeys)
        for (enabled in listOf(true, false)) {
            before.copy(appearance = before.appearance.copy(hideCornerDisablesSwipe = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.hideCornerDisablesSwipe)
            assertEquals(before, after.copy(appearance = after.appearance.copy(hideCornerDisablesSwipe = false)))
        }
    }

    @Test fun `shortcut action icons default off, persist and are watched`() {
        // 新开关默认关：角标还是写文字；开着才把绑定的内置快捷动作画成图标。
        assertEquals(false, KeyboardInputPreferences().shortcutActionShowIcons)
        val before = KeyboardInputPreferences.read(context)
        assertEquals(false, before.shortcutActionShowIcons)
        assertTrue(KeyboardInputPreferences.SHORTCUT_ACTION_SHOW_ICONS_KEY in KeyboardInputPreferences.watchedKeys)
        for (enabled in listOf(true, false)) {
            before.copy(appearance = before.appearance.copy(shortcutActionShowIcons = enabled)).save(context)
            val after = KeyboardInputPreferences.read(context)
            assertEquals(enabled, after.shortcutActionShowIcons)
            assertEquals(before, after.copy(appearance = after.appearance.copy(shortcutActionShowIcons = false)))
        }
    }

    @Test fun `number row slot configs load save clear and are watched`() {
        assertEquals(emptyList<NumberRowSlotConfig>(), KeyboardInputPreferences().numberRowSlotConfigs)
        assertEquals(emptyList<NumberRowSlotConfig>(), KeyboardInputPreferences.read(context).numberRowSlotConfigs)
        assertTrue(NumberRowBindings.PREF_KEY in KeyboardInputPreferences.watchedKeys)

        val configs = listOf(
            NumberRowSlotConfig(tapAction = "text:，", upSymbol = "", showCornerHints = true),
            NumberRowSlotConfig(tapAction = "key:undo", longPressAction = "toolbar:schema", downSymbol = "↑"),
        )
        val before = KeyboardInputPreferences.read(context)
        before.copy(layout = before.layout.copy(numberRowSlotConfigs = configs)).save(context)
        assertEquals(NumberRowBindings.encodeConfigs(configs), values[NumberRowBindings.PREF_KEY])
        assertEquals(configs, KeyboardInputPreferences.read(context).numberRowSlotConfigs)

        KeyboardInputPreferences.read(context).let { next ->
            next.copy(layout = next.layout.copy(numberRowSlotConfigs = emptyList())).save(context)
        }
        assertFalse(values.containsKey(NumberRowBindings.PREF_KEY))
        assertEquals(emptyList<NumberRowSlotConfig>(), KeyboardInputPreferences.read(context).numberRowSlotConfigs)

        values[NumberRowBindings.PREF_KEY] = "not-json"
        assertEquals(emptyList<NumberRowSlotConfig>(), KeyboardInputPreferences.read(context).numberRowSlotConfigs)
    }

    @Test fun `ctrl bindings and legacy t9 overrides persist and are watched`() {
        assertEquals(emptyMap<String, String>(), KeyboardInputPreferences().ctrlBindings)
        assertEquals(emptyMap<Char, Char>(), KeyboardInputPreferences().t9CtrlShortcuts)
        assertTrue(CtrlShortcuts.CUSTOM_BINDINGS_PREF_KEY in KeyboardInputPreferences.watchedKeys)
        assertTrue(CtrlShortcuts.T9_OVERRIDES_PREF_KEY in KeyboardInputPreferences.watchedKeys)
        val bindings = mapOf("space" to "text:你好", "a" to "none", "t9_1" to "ctrl:v")
        val overrides = mapOf('2' to 'p')
        KeyboardInputPreferences.read(context).copy(
            ctrlBindings = bindings,
            t9CtrlShortcuts = overrides,
        ).save(context)
        val after = KeyboardInputPreferences.read(context)
        assertEquals(bindings, after.ctrlBindings)
        assertEquals(overrides, after.t9CtrlShortcuts)
        assertEquals("a\tnone\nspace\ttext:你好\nt9_1\tctrl:v", values[CtrlShortcuts.CUSTOM_BINDINGS_PREF_KEY])
        assertEquals("2=p", values[CtrlShortcuts.T9_OVERRIDES_PREF_KEY])
    }

    @Test fun `emoji display size defaults to original, persists and is bounded`() {
        assertEquals(1f, KeyboardInputPreferences().emojiSizeScale, 0f)
        assertEquals(1f, KeyboardInputPreferences.read(context).emojiSizeScale, 0f)
        assertTrue(KeyboardInputPreferences.EMOJI_SIZE_SCALE_KEY in KeyboardInputPreferences.watchedKeys)
        KeyboardInputPreferences.read(context).let { next ->
            next.copy(appearance = next.appearance.copy(emojiSizeScale = 1.45f)).save(context)
        }
        assertEquals(1.45f, KeyboardInputPreferences.read(context).emojiSizeScale, 0f)
        assertEquals(0.75f, KeyboardInputPreferences.normalizeEmojiSizeScale(0f), 0f)
        assertEquals(2.2f, KeyboardInputPreferences.normalizeEmojiSizeScale(9f), 0f)
        assertEquals(1f, KeyboardInputPreferences.normalizeEmojiSizeScale(Float.NaN), 0f)
    }
}
