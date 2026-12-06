package com.kingzcheung.xime.service

import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.DoublePinyinScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 没填编码的短语编译结果的缓存（见 [PhraseCache]）：全拼/字面一份、双拼方案一份，交替调用互不冲掉，
 * 只有自己那份的文件或方案变了才重编。不碰 Android。
 */
class PhraseCacheTest {
    private val table = HanziPinyin.parse(sequenceOf("洪\thóng", "金\tjīn", "宝\tbǎo"))

    private val stamp = PhraseCache.Stamp("phrases.txt", 1L, 10L)

    @Test
    fun plainAndDoubleDoNotEvictEachOther() {
        val cache = PhraseCache()
        val plainMode = PhraseCache.Mode(double = false)
        val doubleMode = PhraseCache.Mode(double = true, scheme = "flypy#7")
        val plain = PhraseReadings.compile(listOf("洪金宝"), table, null)
        val double = PhraseReadings.compile(listOf("洪金宝"), table, DoublePinyinScheme.FLYPY)

        cache.put(stamp, plainMode, plain)
        // 中文双拼那条换上双拼那份：全拼那份还在，数字、英文那条回来不用重编。
        cache.put(stamp, doubleMode, double)
        assertSame(plain, cache.get(stamp, plainMode))
        assertSame(double, cache.get(stamp, doubleMode))
        // 再交替一次，还是各自那一份，没有重建。
        cache.put(stamp, plainMode, plain)
        assertSame(double, cache.get(stamp, doubleMode))
    }

    @Test
    fun onlyTwoSlotsAndChangedStampOrSchemeMisses() {
        val cache = PhraseCache()
        val first = PhraseCache.Mode(double = true, scheme = "flypy#1")
        val second = PhraseCache.Mode(double = true, scheme = "zrm#2")

        // 空结果也是编好了，算命中，别每键重编。
        cache.put(stamp, first, emptyList())
        assertNotNull(cache.get(stamp, first))
        assertEquals(emptyList<String>(), cache.get(stamp, first))

        // 换双拼方案：双拼那格换掉，旧方案的不再命中（上限就是两份，不做方案的小缓存之外的第三份）。
        cache.put(stamp, second, emptyList())
        assertNull(cache.get(stamp, first))
        assertNotNull(cache.get(stamp, second))

        // 文件变了（戳变了）才算没过。
        assertNull(cache.get(stamp.copy(modified = 2L), second))
    }
}
