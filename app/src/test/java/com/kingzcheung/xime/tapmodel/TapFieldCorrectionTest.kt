package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 键 36 × 44，横竖都贴边。挑这组数是为了能手算：键距就是键宽，半颗键是 18 dp，
 * 场挪 8 dp 落在哪儿、离谁近，一眼就能看出来。
 */
private const val KEY_WIDTH = 36f
private const val KEY_HEIGHT = 44f

/** 与判定侧默认值同一量级：腹地 0.3、领先量 0.1，都以键宽为 1。 */
private const val BAND = 0.3f
private const val MARGIN = 0.1f

/** 版本号取一个不是 0 的数，好让「版本不符」验得出差别。 */
private const val LAYOUT_VERSION = 7

class TapFieldCorrectionTest {

    private val positions = tapFieldPositions(
        listOf("abcdefghij", "klmnopqrst", "uvwxyz").map { row -> row.map { it.toString() } },
    )
    private val rects = threeRows()

    /** 这张测试几何（[rects]）的签名：光栅化的场与判定默认传的是同一份，保持既有断言语义。 */
    private val geometrySignature = tapFieldGeometrySignature(rects)

    /** 这颗字母在这套排法里的位置号：判定与几何都按号说话，写字母只是为了看得懂。 */
    private fun p(letter: Char): Int = positions.getValue(letter)

    /**
     * 一张处处相同的场：所有键学到同一个横向位移（dp），光栅化时每格都是各键位移的加权平均，
     * 全一样时平均值就等于那个位移本身，所以场里处处是 [shiftX]。
     * 这样期望值不依赖光栅化的细节，改判成不成只看判定那几步。
     */
    private fun uniformField(
        shiftX: Float,
        shiftY: Float = 0f,
        layoutVersion: Int = LAYOUT_VERSION,
        geometrySignature: String = this.geometrySignature,
    ): TapField = rasterizeTapField(
        layoutVersion = layoutVersion,
        geometrySignature = geometrySignature,
        keys = rects.map { (position, rect) ->
            TapFieldKey(
                position = position,
                centerX = rect.x + rect.width / 2f,
                centerY = rect.y + rect.height / 2f,
                width = rect.width,
                height = rect.height,
                // 光栅化收的是比例形式（以键宽、键高为 1），这里把 dp 换算回去。
                offsetX = shiftX / KEY_WIDTH,
                offsetY = shiftY / KEY_HEIGHT,
            )
        },
        left = 0f,
        top = 0f,
        right = 10f * KEY_WIDTH,
        bottom = 3f * KEY_HEIGHT,
        spacing = 8f,
        power = 3f,
    )

    /** [position] 是按下的那颗键的位置号；返回值是应当改判成的位置号，null 表示不改。 */
    private fun decide(
        position: Int,
        x: Float,
        y: Float,
        field: TapField?,
        layoutVersion: Int = LAYOUT_VERSION,
        band: Float = BAND,
        margin: Float = MARGIN,
        enabled: Boolean = true,
        rects: Map<Int, LetterKeyRect> = this.rects,
        geometrySignature: String = this.geometrySignature,
    ): Int? = correctTapByField(position, x, y, rects, field, layoutVersion, geometrySignature, band, margin, enabled)

    /**
     * 规整的三排：26 颗键同宽同高、横竖都贴边，排法与 26 键拼音一致（10 / 9 / 7），按位置号作键。
     * 间距为零、宽高统一是刻意的：期望值能手算出来。
     */
    private fun threeRows(): Map<Int, LetterKeyRect> {
        val letters = LinkedHashMap<Char, LetterKeyRect>()
        fun place(row: String, index: Int) {
            row.forEachIndexed { column, letter ->
                letters[letter] = LetterKeyRect(column * KEY_WIDTH, index * KEY_HEIGHT, KEY_WIDTH, KEY_HEIGHT)
            }
        }
        place("abcdefghij", 0)
        place("klmnopqrst", 1)
        place("uvwxyz", 2)
        return letters.mapKeys { positions.getValue(it.key) }
    }

    /**
     * 场里全零：还没学到任何东西，判定与纯几何一致。落点落在哪颗键上就还是哪颗，
     * 连最靠边的那几处（0.05、0.95）也不翻——不然冷启动时的第一次按键就会莫名其妙变成别的字母。
     */
    @Test
    fun zeroFieldNeverChanges() {
        val grid = uniformField(shiftX = 0f)
        assertNull(decide(p('b'), 0.05f, 0.5f, grid))
        assertNull(decide(p('b'), 0.95f, 0.5f, grid))
        assertNull(decide(p('g'), 0.95f, 0.5f, grid))
        assertNull(decide(p('s'), 0.95f, 0.5f, grid))
        assertNull(decide(p('k'), 0.05f, 0.5f, grid))
        assertNull(decide(p('b'), 0.5f, 0.05f, grid))
        assertNull(decide(p('b'), 0.5f, 0.95f, grid))
    }

    /**
     * 场说这一带的落点整体比键心偏左 8 dp：手上习惯落在键心左边，那么按在 b 右边缘的这一下
     * 就比习惯位置偏出了近半颗键，更像是奔右边那颗去的。落点 70.2 dp 减掉 -8 得 78.2，
     * 离 c 的键心 90 只有 11.8（0.33 个键宽），离 b 的键心 54 有 24.2（0.67 个键宽）。
     */
    @Test
    fun fieldLeaningLeftFlipsToTheRightNeighbor() {
        assertEquals(p('c'), decide(p('b'), 0.95f, 0.5f, uniformField(shiftX = -8f)))
    }

    /** 与上一条对称：场整体偏右 8 dp，按在 b 左边缘的这一下是奔左边那颗去的。 */
    @Test
    fun fieldLeaningRightFlipsToTheLeftNeighbor() {
        assertEquals(p('a'), decide(p('b'), 0.05f, 0.5f, uniformField(shiftX = 8f)))
    }

    /**
     * 同一张偏移很大的场，落在键心附近就不该动：两轴都还在 0.3 的腹地里，
     * 手指没有往邻键去的意思，这一点不能靠挪坐标来猜。
     */
    @Test
    fun bellyNearTheCenterNeverChanges() {
        val leaningLeft = uniformField(shiftX = -8f)
        assertNull(decide(p('b'), 0.45f, 0.5f, leaningLeft))
        assertNull(decide(p('b'), 0.25f, 0.25f, leaningLeft))
        val leaningUp = uniformField(shiftX = 0f, shiftY = -8f)
        assertNull(decide(p('b'), 0.5f, 0.45f, leaningUp))
    }

    /** 没有场就没有可挪的量：退回纯几何，而纯几何不偏不倚就是不改判。 */
    @Test
    fun noFieldNeverChanges() {
        assertNull(decide(p('b'), 0.95f, 0.5f, field = null))
    }

    /** 版本对不上说明这张场是按另一套键位量出来的，坐标已经不是同一颗键，不能用。 */
    @Test
    fun staleFieldNeverChanges() {
        // 先确认同一张场在版本对得上时确实会改判，上面那次空结果才是版本拦下的，不是别的条件。
        assertEquals(p('c'), decide(p('b'), 0.95f, 0.5f, uniformField(shiftX = -8f, layoutVersion = LAYOUT_VERSION)))
        assertNull(decide(p('b'), 0.95f, 0.5f, uniformField(shiftX = -8f, layoutVersion = LAYOUT_VERSION + 1)))
    }

    /**
     * 领先量按同一把尺子算：落点在被挪到两键中点右侧一点处时，c 只近了 0.03 个键宽，
     * 不到 0.1 的领先量，不改；挪得更多时差出 0.42，改。
     */
    @Test
    fun advantageBelowMarginKeepsTheKey() {
        // 落点 35.64 dp（0.99 个键宽），减掉 -0.9 得 72.54：离 b 的键心 18.54（0.52）、离 c 的键心 17.46（0.48）。
        assertNull(decide(p('b'), 0.99f, 0.5f, uniformField(shiftX = -0.9f)))
        // 同样的落点减掉 -8 得 79.64：离 b 25.64（0.71）、离 c 10.36（0.29），差出 0.42。
        assertEquals(p('c'), decide(p('b'), 0.99f, 0.5f, uniformField(shiftX = -8f)))
    }

    /** 几何里取不到这颗键、几何量不全、几何是空的，都算不出落点的绝对坐标，一概不改。 */
    @Test
    fun nonLetterOrMissingGeometryNeverChanges() {
        val grid = uniformField(shiftX = -8f)
        // 不在几何里的号：标点、功能键没有位置，也不该被改判。
        assertNull(decide(99, 0.95f, 0.5f, grid))
        assertNull(decide(p('b'), 0.95f, 0.5f, grid, rects = rects - p('b')))
        assertNull(decide(p('b'), 0.95f, 0.5f, grid, rects = emptyMap()))
        assertNull(
            decide(p('b'), 0.95f, 0.5f, grid, rects = rects + (p('b') to LetterKeyRect(36f, 0f, 0f, KEY_HEIGHT))),
        )
        // 比例本身不是有限数（量测没量出来）时，往后每一步都会算出 NaN，也得挡在这里。
        assertNull(decide(p('b'), Float.NaN, 0.5f, grid))
    }
}
