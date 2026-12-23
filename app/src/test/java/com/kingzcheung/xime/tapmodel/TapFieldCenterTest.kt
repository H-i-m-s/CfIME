package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 每颗键的判定区域中心：在这套几何上按采样间距铺点，逐点走与打字同一套判定，归到每颗键的点求平均，
 * 再相对键的几何中心换算成比例位移。
 *
 * 键位是一张规整的 5 × 3 格：键 100 × 100、横竖都贴边，键盘区就是整块外框（0, 0, 500, 300）。
 * 键大小一致、排得齐，纯几何的判定区域正好就是各自的格子，期望值能手算出来。
 */
class TapFieldCenterTest {

    private val rects: Map<Int, LetterKeyRect> = grid()

    private val geometry = TapFieldGeometry(
        layoutVersion = LAYOUT_VERSION,
        keys = rects,
        left = 0f,
        top = 0f,
        right = 500f,
        bottom = 300f,
    )

    /** 5 列 3 行、键 100 × 100，位置号按行优先从 0 排到 14。 */
    private fun grid(): Map<Int, LetterKeyRect> {
        val keys = LinkedHashMap<Int, LetterKeyRect>()
        for (row in 0 until 3) {
            for (column in 0 until 5) {
                keys[row * 5 + column] = LetterKeyRect(column * KEY_WIDTH, row * KEY_HEIGHT, KEY_WIDTH, KEY_HEIGHT)
            }
        }
        return keys
    }

    /** 全区与每颗键都给同一个比例偏移（以键宽、键高为 1）：光栅化出来的场处处是这个位移。 */
    private fun uniformOffsets(dx: Float, dy: Float): TapOffsetSnapshot {
        val offsets = FloatArray(TapOffsetSnapshot.sizeOf(rects.size))
        offsets[TapOffsetSnapshot.GLOBAL_X] = dx
        offsets[TapOffsetSnapshot.GLOBAL_Y] = dy
        for (position in rects.keys) {
            val index = TapOffsetSnapshot.indexOf(position)
            offsets[index] = dx
            offsets[index + 1] = dy
        }
        return TapOffsetSnapshot(offsets, BAND, MARGIN)
    }

    /** 与模型同一套口径的光栅化：格距 4、幂次 8，键的位置号直接取 0..14。 */
    private fun fieldFor(offsets: TapOffsetSnapshot): TapField = rasterizeTapField(
        layoutVersion = LAYOUT_VERSION,
        geometrySignature = geometry.geometrySignature,
        keys = rects.map { (position, rect) ->
            TapFieldKey(
                position = position,
                centerX = rect.x + rect.width / 2f,
                centerY = rect.y + rect.height / 2f,
                width = rect.width,
                height = rect.height,
                offsetX = offsets.offsetX(position),
                offsetY = offsets.offsetY(position),
            )
        },
        left = geometry.left,
        top = geometry.top,
        right = geometry.right,
        bottom = geometry.bottom,
        spacing = 4f,
        power = 8f,
    )

    /** 按模型发布时的样子拼一份快照：几何、场、版本一起给。 */
    private fun snapshot(field: TapField?, offsets: TapOffsetSnapshot): TapFieldSnapshot = TapFieldSnapshot(
        offsets = offsets,
        field = field,
        geometry = geometry,
        layoutVersion = if (field == null) TapFieldSnapshot.NO_LAYOUT else LAYOUT_VERSION,
        fieldScaleX = 0f,
        globalSamples = 0L,
        keysWithData = 0,
        keySamples = FloatArray(rects.size),
        drops = 0L,
        negatives = 0L,
        totalTaps = 0L,
        fieldPower = 8f,
    )

    /**
     * 所有键偏移一致偏右偏下：场里处处是「落点比键心偏右下 20 dp」的修正量，判定把落点减掉它、
     * 等于往左上挪 20 dp，于是每颗键的区域整体往右下让出同样的量，只有贴到键盘区外框的那几条边没法再让出去。
     *
     * 中间那颗（位置 7，四周都是邻键）能手算：判定两侧各要让出领先量的一半（领先量 0.1 个键宽、
     * 键宽 100，边界两边各 5 dp），区域平移的是 20 − 5 = 15 dp，也就是 0.15 个键宽。贴边的键一头被
     * 外框切掉，挪得少些，但横纵两个方向都还是正的。
     */
    @Test
    fun uniformRightDownOffsetsMoveEveryCenterRightAndDown() {
        val offsets = uniformOffsets(0.2f, 0.2f)
        val centers = tapFieldCenterOffsets(snapshot(fieldFor(offsets), offsets))

        assertEquals(rects.keys, centers.keys)
        for ((position, center) in centers) {
            assertTrue("位置 $position 的横向位移 ${center.dx}", center.dx > 0.01f)
            assertTrue("位置 $position 的纵向位移 ${center.dy}", center.dy > 0.01f)
        }
        val middle = centers.getValue(7)
        assertEquals(0.15f, middle.dx, 0.03f)
        assertEquals(0.15f, middle.dy, 0.03f)
    }

    /**
     * 场为空：判定处处不改，一个点分给谁只看几何。规整铺满的格子纯几何判定区域就是各自的格子，
     * 中心应当落在键的几何中心上。这里故意把偏移也给成偏右偏下这份非零值——判定既然不看场，
     * 中心就不该被这份偏移带着走。
     */
    @Test
    fun emptyFieldLeavesCentersAtGeometricCenter() {
        val offsets = uniformOffsets(0.2f, 0.2f)
        val centers = tapFieldCenterOffsets(snapshot(field = null, offsets = offsets))

        assertEquals(rects.keys, centers.keys)
        for ((position, center) in centers) {
            assertEquals("位置 $position 的横向位移 ${center.dx}", 0f, center.dx, 0.02f)
            assertEquals("位置 $position 的纵向位移 ${center.dy}", 0f, center.dy, 0.02f)
        }
    }

    private companion object {
        const val KEY_WIDTH = 100f
        const val KEY_HEIGHT = 100f

        /** 与判定侧默认值同量级：腹地 0.3、领先量 0.1，都以键宽为 1。 */
        const val BAND = 0.3f
        const val MARGIN = 0.1f

        const val LAYOUT_VERSION = 7
    }
}
