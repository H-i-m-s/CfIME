package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Rect
import com.kingzcheung.xime.tapmodel.tapFieldPositions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 落点校准的键表：一颗键一项。
 *
 * 合并键（十四键、十七键）在判定与场里只算一颗键——代表字母是组里第一个，第二个字母根本不进这张表，
 * 不是被掐掉的，是本来就没放进来。每颗键还带着它点按送出的字串（十四键的合并键送整组，其余送代表字母）。
 * 行用的是 xime.yaml 里三套键盘的排法。
 */
class TapFieldKeysTest {

    private val rows26 = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { row -> row.map { it.toString() } }

    private val rows14 = listOf(
        listOf("qw", "er", "ty", "ui", "op"),
        listOf("as", "df", "gh", "jk", "l"),
        listOf("zx", "cv", "bn", "m"),
    )

    private val rows17 = listOf(
        listOf("q", "we", "rt", "yu", "i", "op"),
        listOf("a", "sd", "fg", "h", "jk", "l"),
        listOf("z", "xc", "v", "bn", "m"),
    )

    /** 按行把每颗键摆上去：合并键两倍宽，键 ID 就是它那组字母（与键盘配置里一样）。 */
    private fun geometryOf(rows: List<List<String>>, sendGroup: Boolean = false): LetterGeometry {
        // 位置号由来源那套的标准排布给（见 tapFieldPositions）：没有号就不进落点表。这套测试里来源与当前相同。
        val geometry = LetterGeometry(
            publish = {},
            mergedKeysSendGroup = sendGroup,
            tapPositions = tapFieldPositions(rows),
        )
        rows.forEachIndexed { row, ids ->
            var x = 0f
            for (id in ids) {
                val width = if (id.length > 1) 200f else 100f
                geometry.place(id, Rect(x, row * 100f, x + width, row * 100f + 100f), id)
                x += width
            }
        }
        return geometry
    }

    /** 十四键那套排法里这颗字母的位置号。 */
    private fun p14(letter: Char): Int = tapFieldPositions(rows14).getValue(letter)

    @Test
    fun oneItemPerKey() {
        assertEquals(14, geometryOf(rows14, sendGroup = true).tapFieldKeys().size)
        assertEquals(17, geometryOf(rows17).tapFieldKeys().size)
        assertEquals(26, geometryOf(rows26).tapFieldKeys().size)
    }

    @Test
    fun aMergedKeyCarriesOnlyItsFirstLetter() {
        val keys = geometryOf(rows14, sendGroup = true).tapFieldKeys()
        assertEquals(
            setOf('q', 'e', 't', 'u', 'o', 'a', 'd', 'g', 'j', 'l', 'z', 'c', 'b', 'm'),
            keys.map { it.letter }.toSet(),
        )
        assertTrue("第二个字母不该出现在键表里", keys.none { it.letter == 'w' || it.letter == 'p' })
    }

    @Test
    fun sendFollowsTheKey() {
        // 十四键：合并键点按送整组，单字母键送它自己。
        val merged = geometryOf(rows14, sendGroup = true).tapFieldKeys()
        assertEquals("qw", merged.first { it.letter == 'q' }.send)
        assertEquals("l", merged.first { it.letter == 'l' }.send)
        // 十七键（以及其他合并键布局）：点按只送代表字母；合并键在图上仍是两倍宽。
        val single = geometryOf(rows17).tapFieldKeys()
        assertEquals("w", single.first { it.letter == 'w' }.send)
        assertEquals(200f, single.first { it.letter == 'w' }.rect.width, 0f)
    }

    @Test
    fun rectsAreTheKeysInDp() {
        val rects = tapFieldRectsOf(geometryOf(rows14, sendGroup = true).tapFieldKeys(), pixelsPerDp = 2f)
        assertEquals(14, rects.size)
        // 像素换成 dp：200 × 100 的合并键，密度 2 就是 100 × 50。
        assertEquals(100f, rects.getValue(p14('q')).width, 0f)
        assertEquals(50f, rects.getValue(p14('q')).height, 0f)
        assertEquals(400f, rects.getValue(p14('l')).x, 0f)
    }

    @Test
    fun unmeasurableRectsAreSkipped() {
        val geometry = LetterGeometry(publish = {}, tapPositions = tapFieldPositions(listOf(listOf("a"), listOf("b"))))
        geometry.place("a", Rect(0f, 0f, 0f, 0f), "a")
        geometry.place("b", Rect(0f, 0f, 100f, 100f), "b")
        assertEquals(setOf(1), tapFieldRectsOf(geometry.tapFieldKeys(), pixelsPerDp = 1f).keys)
    }

    /**
     * 几何里没有这颗键（分体键盘右半区那几颗镜像键就把几何置空了）：按下时整笔不接，返回 null，
     * 既不判也不记，交回普通点按。这一条要拦的是「静默失效」——看着在跑、实际一下都没判。
     */
    @Test
    fun aKeyMissingFromTheTableIsNotEngaged() {
        val calibration = LetterTapCalibration(
            letter = 'q',
            uppercase = false,
            geometry = { geometryOf(rows14, sendGroup = true).tapFieldKeys().filter { it.letter != 'q' } },
            pixelsPerDp = 1f,
            ctrlHeld = { false },
            tap = {},
            deliver = {},
        )
        assertNull(calibration.press(x = 0.9f, y = 0.5f))
    }
}
