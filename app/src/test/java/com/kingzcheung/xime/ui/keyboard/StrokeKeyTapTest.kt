package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.service.FeedbackManager
import com.kingzcheung.xime.settings.CustomKeySoundManager
import com.kingzcheung.xime.settings.GestureDef
import com.kingzcheung.xime.settings.KeysConfigHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 笔画主键区的点按可以在 keys.<id>.tap 里改（用户 11-17 转来的贡献者建议）：
 * 默认排法不变（* 在 6、分词在 7）；键面字和送出值成对改，角标数字和上滑按位置不动。
 */
class StrokeKeyTapTest {
    private fun def(id: String) = strokeMainKeys.single { it.id == id }

    @Test fun `default layout is the usual stroke keyboard`() {
        assertEquals(listOf("一", "丨", "丿", "丶", "乛", "*", "分词", "，", "。"), strokeMainKeys.map { it.id })
        assertEquals((1..9).map(Int::toString), strokeMainKeys.map { it.swipeDigit })
        assertEquals(listOf("h", "s", "p", "n", "z", "*", "word_separator", "，", "。"), strokeMainKeys.map { it.commit })
        for (key in strokeMainKeys) assertEquals(StrokeTap(key.id, GestureAction.COMMIT, key.commit), strokeTapFor(key, null))
    }

    @Test fun `swapping star and separator only swaps the face and the tap`() {
        val yaml = """
            keyboard:
              stroke:
                keys:
                  "*": { tap: { label: "分词", value: "word_separator" } }
                  "分词": { tap: { label: "*", value: "*" } }
        """.trimIndent()
        val keys = KeysConfigHelper.parseKeyboardYamlSection(yaml, "stroke")!!
        assertEquals(StrokeTap("分词", GestureAction.COMMIT, "word_separator"), strokeTapFor(def("*"), keys.getValue("*").tap))
        assertEquals(StrokeTap("*", GestureAction.COMMIT, "*"), strokeTapFor(def("分词"), keys.getValue("分词").tap))
        // 只写了 tap：上滑没配，键盘按位置回退到 6、7（swipesFor 的回退），位置的数字不跟着换。
        assertNull(keys.getValue("*").swipeUp)
        assertEquals("6", def("*").swipeDigit)
        assertEquals("7", def("分词").swipeDigit)
    }

    @Test fun `value without label shows the matching default face`() {
        assertEquals("分词", strokeTapFor(def("*"), GestureDef(value = "word_separator")).label)
        assertEquals("一", strokeTapFor(def("乛"), GestureDef(value = "h")).label)
        assertEquals("@", strokeTapFor(def("。"), GestureDef(value = "@")).label)
        // 只写 label：送出 label。
        assertEquals(StrokeTap("？", GestureAction.COMMIT, "？"), strokeTapFor(def("。"), GestureDef(label = "？")))
        // 空的 tap 等于没配。
        assertEquals(StrokeTap("。", GestureAction.COMMIT, "。"), strokeTapFor(def("。"), GestureDef()))
    }

    @Test fun `tap can be an action`() {
        val tap = strokeTapFor(def("，"), GestureDef(label = "粘贴", action = GestureAction.PASTE, value = ""))
        assertEquals("粘贴", tap.label)
        assertEquals(GestureAction.PASTE, tap.action)
    }

    @Test fun `stroke keys report the key ids the sound panel stores`() {
        // 单键音效面板里笔画页的 keyId（KeyboardWorkspaceTabs.StrokeKeyboardStudioSection 的 strokeGrid）。
        val strokeKeyIds = mapOf(
            "h" to "stroke_h", "s" to "stroke_s", "p" to "stroke_p", "n" to "stroke_n", "z" to "stroke_z",
            "*" to "stroke_star", "word_separator" to "stroke_split",
        )
        // 送进引擎的笔画/分词值按下时就报面板那个 keyId，归一之后两边相等（以前报 h/s/p/n/z/word_separator，面板存的却是 stroke_*）。
        for ((value, keyId) in strokeKeyIds) {
            assertEquals(keyId, strokeSoundKeyId(value))
            assertEquals(keyId, CustomKeySoundManager.normalizeSoundKeyId(strokeSoundKeyId(value)))
            assertEquals(keyId, CustomKeySoundManager.normalizeSoundKeyId(keyId))
        }
        // 标点不改名，保持原来的 comma / period；归一不会把 stroke_* 改写掉。
        val punctuationKeyIds = mapOf("，" to "comma", "。" to "period")
        for ((value, keyId) in punctuationKeyIds) {
            assertEquals(value, strokeSoundKeyId(value))
            assertEquals(keyId, CustomKeySoundManager.normalizeSoundKeyId(strokeSoundKeyId(value)))
            assertEquals(keyId, CustomKeySoundManager.normalizeSoundKeyId(keyId))
        }
        // 别的自定义值（标点、数字、字母）原样报，交给音效侧归一。
        assertEquals("？", strokeSoundKeyId("？"))
        assertEquals("sym_ff1f", CustomKeySoundManager.normalizeSoundKeyId(strokeSoundKeyId("？")))
        assertEquals("0", strokeSoundKeyId("0"))
        // 面板存的 stroke_h / stroke_split 设了音效，按下对应笔画键就命中；标点未单独设时回退符号角色音。
        val ids = mapOf(
            "custom:standard" to 21,
            "custom_key:stroke_h" to 51,
            "custom_key:stroke_split" to 52,
            "custom_key:symbol" to 53,
        )
        fun played(value: String) = CustomKeySoundManager.normalizeSoundKeyId(strokeSoundKeyId(value))
        assertEquals(51, FeedbackManager.selectSoundId(ids, "custom", "standard", played("h")))
        assertEquals(52, FeedbackManager.selectSoundId(ids, "custom", "standard", played("word_separator")))
        assertEquals(21, FeedbackManager.selectSoundId(ids, "custom", "standard", played("s")))
        assertEquals(53, FeedbackManager.selectSoundId(ids, "custom", "standard", played("，")))
    }
}
