package com.kingzcheung.xime.tapmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** 版本号与几何签名在光栅化里只是过一道手：它们不参与计算，填个常数就行。 */
private const val LAYOUT_VERSION = 1
private const val GEOMETRY_SIGNATURE = "test-geometry"

class TapFieldRasterTest {

    /** 离落点最近的那一格：判定查表也是这么定位的。落点取 (x, y)，格中心在格中央。 */
    private fun TapField.cellAt(x: Float, y: Float): Pair<Int, Int> {
        val column = ((x - left) / spacing).toInt().coerceIn(0, columns - 1)
        val row = ((y - top) / spacing).toInt().coerceIn(0, rows - 1)
        return column to row
    }

    /**
     * 一块 3 × 8 的键位，宽有两档（30 与 100）、高有两档（40 与 100），偏移两轴各自左右、上下交替。
     * 宽窄高低不一又不规则，插值出来的量在各处大小不同，才验得动「每格都不超过最近那颗键的四分之一」；
     * 全都一样大、偏移又全都同向的键位，这条上界处处松得很，验了也说明不了什么。
     */
    private fun board(): List<TapFieldKey> {
        val keys = mutableListOf<TapFieldKey>()
        for (row in 0 until 3) {
            for (column in 0 until 8) {
                val index = row * 8 + column
                keys += TapFieldKey(
                    // 位置号在这一组里就是第几颗：光栅化只拿它做确定性排序，不参与计算。
                    position = index,
                    centerX = column * 100f + 50f,
                    centerY = row * 100f + 50f,
                    width = if (index % 3 == 0) 30f else 100f,
                    height = if (index % 5 == 0) 40f else 100f,
                    offsetX = if (index % 2 == 0) 0.2f else -0.2f,
                    offsetY = if (index % 4 < 2) 0.15f else -0.15f,
                )
            }
        }
        return keys
    }

    /** 离 (x, y) 最近的键，按键中心算；距离一样时取位置号小的那颗，和光栅化取胜规则一致。 */
    private fun nearestKey(keys: List<TapFieldKey>, x: Float, y: Float): TapFieldKey =
        keys.sortedBy { it.position }.minByOrNull { hypot(it.centerX - x, it.centerY - y) }!!

    /**
     * 单颗键宽 36、高 44，偏移 (0.1, -0.05)：换算出来是 3.6 dp 与 -2.2 dp，
     * 典型落点处应当正好取到这两个数（精确插值）。
     */
    @Test
    fun singleKeyLandingTakesItsOwnShift() {
        val key = TapFieldKey(
            position = 0,
            centerX = 100f,
            centerY = 100f,
            width = 36f,
            height = 44f,
            offsetX = 0.1f,
            offsetY = -0.05f,
        )
        val field = rasterizeTapField(
            layoutVersion = LAYOUT_VERSION,
            geometrySignature = GEOMETRY_SIGNATURE,
            keys = listOf(key),
            left = 90f,
            top = 86f,
            right = 122f,
            bottom = 110f,
            spacing = 4f,
            power = 3f,
        )
        // 典型落点 = 键中心 + 位移 = (103.6, 97.8)，取包含它的那一格。
        val (column, row) = field.cellAt(103.6f, 97.8f)
        assertEquals(3.6f, field.correctionX(column, row), 0.01f)
        assertEquals(-2.2f, field.correctionY(column, row), 0.01f)
    }

    /** 两颗并排的键一颗偏右、一颗偏左：两键中心连线的中点，横向修正量落在两者换算后的值之间。 */
    @Test
    fun betweenOpposingKeysShiftStaysBetweenThem() {
        val keys = listOf(
            TapFieldKey(0, 50f, 50f, 100f, 100f, 0.2f, 0f),
            TapFieldKey(1, 150f, 50f, 100f, 100f, -0.2f, 0f),
        )
        // 只留一格，格中心正好落在两键中心连线的中点 (100, 50)。
        val field = rasterizeTapField(
            layoutVersion = LAYOUT_VERSION,
            geometrySignature = GEOMETRY_SIGNATURE,
            keys = keys,
            left = 90f,
            top = 40f,
            right = 110f,
            bottom = 60f,
            spacing = 20f,
            power = 3f,
        )
        val shift = 0.2f * 100f
        val middle = field.correctionX(0, 0)
        assertTrue("中点的横向修正量 $middle 应在 ±$shift 之间", middle >= -shift && middle <= shift)
    }

    /** 任取若干格（这里取全部）：横向不超过最近键键宽的四分之一，纵向不超过键高的四分之一。 */
    @Test
    fun noCellExceedsAQuarterOfItsNearestKey() {
        val keys = board()
        val field = rasterizeTapField(LAYOUT_VERSION, GEOMETRY_SIGNATURE, keys, 0f, 0f, 800f, 300f, 8f, 3f)
        for (row in 0 until field.rows) {
            for (column in 0 until field.columns) {
                val x = field.left + (column + 0.5f) * field.spacing
                val y = field.top + (row + 0.5f) * field.spacing
                val nearest = nearestKey(keys, x, y)
                val dx = field.correctionX(column, row)
                val dy = field.correctionY(column, row)
                assertTrue(
                    "($column, $row) 横向 $dx 超过键宽 ${nearest.width} 的四分之一",
                    abs(dx) <= 0.25f * nearest.width + 1e-3f,
                )
                assertTrue(
                    "($column, $row) 纵向 $dy 超过键高 ${nearest.height} 的四分之一",
                    abs(dy) <= 0.25f * nearest.height + 1e-3f,
                )
            }
        }
    }

    /** 没有键就没有可学的偏移：整张表全零，不是 NaN，也不是一片随机数。 */
    @Test
    fun emptyKeyListGivesAZeroField() {
        val field = rasterizeTapField(LAYOUT_VERSION, GEOMETRY_SIGNATURE, emptyList(), 0f, 0f, 40f, 24f, 8f, 2f)
        assertTrue(field.columns > 0 && field.rows > 0)
        for (row in 0 until field.rows) {
            for (column in 0 until field.columns) {
                assertEquals(0f, field.correctionX(column, row), 0f)
                assertEquals(0f, field.correctionY(column, row), 0f)
            }
        }
    }

    /** 每格两轴都必须是有限数：NaN 或无穷会一路渗到判定，让整条改判链失去结果。 */
    @Test
    fun everyCellIsFinite() {
        val field = rasterizeTapField(LAYOUT_VERSION, GEOMETRY_SIGNATURE, board(), 0f, 0f, 800f, 300f, 8f, 3f)
        for (row in 0 until field.rows) {
            for (column in 0 until field.columns) {
                assertTrue("($column, $row) 横向非有限", field.correctionX(column, row).isFinite())
                assertTrue("($column, $row) 纵向非有限", field.correctionY(column, row).isFinite())
            }
        }
    }

    /**
     * 两颗键的典型落点完全重合：权重里的距离会是 0，求幂再取倒数是无穷大。
     * 函数不能崩，也不能把这一片算成 NaN。
     */
    @Test
    fun coincidentLandingsStayFinite() {
        // a 偏右 0.2、b 偏左 0.2，两者键宽都是 100：典型落点都落在 (120, 100)。
        val keys = listOf(
            TapFieldKey(0, 100f, 100f, 100f, 100f, 0.2f, 0f),
            TapFieldKey(1, 140f, 100f, 100f, 100f, -0.2f, 0f),
        )
        val field = rasterizeTapField(LAYOUT_VERSION, GEOMETRY_SIGNATURE, keys, 116f, 96f, 140f, 120f, 8f, 3f)
        for (row in 0 until field.rows) {
            for (column in 0 until field.columns) {
                assertTrue("($column, $row) 横向非有限", field.correctionX(column, row).isFinite())
                assertTrue("($column, $row) 纵向非有限", field.correctionY(column, row).isFinite())
            }
        }
    }
}
