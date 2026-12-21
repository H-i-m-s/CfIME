package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 第 5 批第 20 条：符号键盘单键音效整链——设置页 keyId 归一 → 存储键 → 按下播放查找。
 * 常见标点（? ！ ， 。）导入不再被拒，存下来的键名与按下该符号时归一化后的键一致。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KeySoundSymbolImportTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val wav = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.ISO_8859_1)

    @Before
    fun clean() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        CustomKeySoundManager.clearAll(app)
    }

    @Test
    fun punctuationAndSymbolCellImportStorePlayableKeys() {
        for ((raw, expected) in listOf("?" to "sym_3f", "！" to "sym_ff01", "，" to "comma", "。" to "period", "_symbol_cell" to "symbol")) {
            CustomKeySoundManager.importKeySoundBytes(app, raw, "q.wav", wav)
            val sounds = CustomKeySoundManager.listKeySounds(app)
            assertTrue("$raw → $expected：${sounds.keys}", expected in sounds.keys)
            assertNotNull("$raw 按下时应查得到音频", CustomKeySoundManager.resolveKeySoundFile(app, raw))
        }
        // 符号格整体存的 symbol 音效：按符号格（_symbol_cell）和按 !@# 符号键查到同一份。
        assertEquals("symbol", CustomKeySoundManager.normalizeSoundKeyId("_symbol_cell"))
        assertNotNull(CustomKeySoundManager.resolveKeySoundFile(app, "!@#"))
        // 清掉符号格音效后 symbol 键不再有音频，其它符号键的音效不受影响。
        CustomKeySoundManager.clearKeySound(app, "_symbol_cell")
        assertNull(CustomKeySoundManager.resolveKeySoundFile(app, "symbol"))
        assertNotNull(CustomKeySoundManager.resolveKeySoundFile(app, "?"))
    }

    @Test
    fun legacySymbolCellKeyIsReadAsSymbolRole() {
        // 旧版本把符号格音效存在 `_symbol_cell` 下：读出来按规范键 `symbol` 返回，面板与播放都查得到。
        CustomKeySoundManager.importKeySoundBytes(app, "_symbol_cell", "q.wav", wav)
        val prefs = SettingsPreferences.getPrefsPublic(app)
        val key = "custom_key_sound_packs_v2"
        val root = JSONObject(prefs.getString(key, null)!!)
        val pack = root.getJSONArray("packs").getJSONObject(0)
        val keySounds = pack.getJSONObject("keySounds")
        pack.put("keySounds", JSONObject().apply {
            put("_symbol_cell", keySounds.getJSONObject("symbol"))
        })
        prefs.edit().putString(key, root.toString()).commit()

        assertEquals(setOf("symbol"), CustomKeySoundManager.listKeySounds(app).keys)
        assertNotNull(CustomKeySoundManager.resolveKeySoundFile(app, "_symbol_cell"))
        assertTrue("symbol" in CustomKeySoundManager.resolveActivePackAudioSnapshot(app).keySounds.keys)

        // 清除时旧写法的键名也一并删掉，不会清了还在响。
        CustomKeySoundManager.clearKeySound(app, "symbol")
        assertNull(CustomKeySoundManager.resolveKeySoundFile(app, "symbol"))
        assertTrue(CustomKeySoundManager.listKeySounds(app).isEmpty())
    }
}
