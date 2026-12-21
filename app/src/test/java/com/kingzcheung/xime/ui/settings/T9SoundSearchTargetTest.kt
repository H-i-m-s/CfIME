package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.CustomKeySoundManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * 第 5 批第 21 条：从设置搜索进九键「单键音效」，设置项的 keyId 等于按下数字键时播放查找用的键（裸数字）。
 */
class T9SoundSearchTargetTest {
    @Test
    fun searchFromSideRailSelectsBareDigitSoundKey() {
        val (fn, styleId) = t9SoundSearchTarget(KeyFunctionTarget.SIDE_T9.name, null, "2")
        assertEquals(KeyFunctionTarget.T9_GRID.name, fn)
        assertEquals("2", styleId)
        // 设置项键名与 T9KeyboardLayout 按下数字键传给 onKeyPressDown 的键一致，归一后命中 custom_key:2。
        assertEquals(CustomKeySoundManager.normalizeSoundKeyId("2"), CustomKeySoundManager.normalizeSoundKeyId(styleId))
    }

    @Test
    fun searchKeepsAnAlreadySelectedKey() {
        assertEquals(KeyFunctionTarget.SYMBOL.name to "symbol",
            t9SoundSearchTarget(KeyFunctionTarget.SYMBOL.name, "symbol", "2"))
        assertEquals(KeyFunctionTarget.T9_GRID.name to "5",
            t9SoundSearchTarget(KeyFunctionTarget.T9_GRID.name, "5", "2"))
        assertEquals(KeyFunctionTarget.T9_GRID.name to null,
            t9SoundSearchTarget(KeyFunctionTarget.T9_GRID.name, null, "2"))
    }

    @Test
    fun t9StudioNoLongerStoresPrefixedKeyIds() {
        val src = File("src/main/java/com/kingzcheung/xime/ui/settings/KeyboardWorkspaceTabs.kt").readText()
        assertFalse("九键单键音效不应再用 t9_ 前缀的伪 keyId", src.contains("\"t9_$"))
    }
}
