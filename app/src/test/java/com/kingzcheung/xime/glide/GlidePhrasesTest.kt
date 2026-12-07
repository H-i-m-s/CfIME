package com.kingzcheung.xime.glide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GlidePhrasesTest {
    private val phrases = File("src/main/assets/glide_phrases.bin").inputStream().use { GlidePhrases.read(it) }

    @Test fun ambiguousTurnCanRecoverAPhraseMissingFromAllOriginalCandidates() {
        // 按截图错码合成并简化的轨迹，非用户触点。H 后在 U/I/O 附近折返。
        val height = 600f / 2.2f / 3
        val centers = buildMap {
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { row, letters ->
                val inset = listOf(.5f, 1f, 2f)[row]
                letters.forEachIndexed { i, c -> put(c, (i + inset) * 60f to (row + .5f) * height) }
            }
        }
        val keyboard = GlideKeyboard(60f, centers)
        val entries = File("src/main/assets/glide_pinyin.txt").readLines().map { it.split(' ') }
        val words = pinyinCodes(entries, null)
        val syllables = glideSyllables(entries, null)
        val xs = floatArrayOf(491f, 88f, 752f, 301f, 773f, 234f, 191f, 600f, 651f, 777f, 363f, 656f, 765f)
        val ys = floatArrayOf(541f, 481f, 841f, 884f, 132f, 262f, 917f, 527f, 156f, 314f, 988f, 491f, 151f)
        for (i in xs.indices) { xs[i] = xs[i] * 600 / 1000; ys[i] = ys[i] * 3 * height / 1000 }
        val original = GlideDecoder(keyboard, words, syllables = syllables).decode(xs, ys)
        // 夹具前提：这一笔认成词表外的一字之差长码，短语表里有可修的长码。
        // 前提不成立是夹具与新内核的识别结果脱节，要重定轨迹，不是短语那一段的实现问题。
        assertTrue("这一笔在新内核下没有任何候选，夹具要重定", original.isNotEmpty())
        val misread = original.first()
        assertFalse("首选是词表词，短语本就不该介入，夹具要重定", misread.listed)
        assertTrue(misread.word.length in GlidePhrases.LENGTHS)
        val nearby = phrases.matches(misread.word)
        assertTrue(nearby.isNotEmpty())

        val decoder = GlideDecoder(keyboard, words, syllables = syllables, phrases = { phrases })
        val now = decoder.decode(xs, ys)
        // 短语顶到首位（原码不在表里就插进去，已在表里就移上来），其余候选顺序原样。
        assertTrue(now.first().word in nearby)
        assertNotEquals(misread.word, now.first().word)
        assertEquals(original.filterNot { it.word == now.first().word }.take(now.size - 1), now.drop(1))
        // 预览走 limit = 1，出的编码必须与抬手一致（代价不在预览里比）。
        assertEquals(now.first().word, decoder.decode(xs, ys, limit = 1).single().word)
        assertEquals(chineseGlideAlternatives(original), chineseGlideAlternatives(now))
    }

    @Test fun phraseLookupProtectsExistingPhrasesAndDoesNotAddOrDropWholeSyllables() {
        assertTrue("ganxiezhichi" in phrases.matches("ganxiezhuochi"))
        assertTrue("zuoyexiewanle" in phrases.matches("zuoyexiwanle"))
        assertTrue("kuaididaolema" in phrases.matches("kuaidizailema"))
        assertTrue(phrases.matches("ganxiezhichi").isEmpty())
        assertFalse("ganxiezhichi" in phrases.matches("ganxiezhichini"))
        assertFalse("dagongderen" in phrases.matches("dagongren"))
        assertTrue(phrases.matches("zhichi").isEmpty())
        assertTrue(GlidePhrases.EMPTY.matches("ganxiezhuochi").isEmpty())
    }
}
