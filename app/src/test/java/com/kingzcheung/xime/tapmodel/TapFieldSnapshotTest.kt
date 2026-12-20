package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 结算之后发布的场快照：偏移与场成对换、几何没给就退回纯几何、换数据与换几何都跟着重算。
 *
 * 键位用 [Keyboards.qwerty]（键 100 × 100，上排起于 x=0），键盘区取整块布局的外框
 * （0, 0, 1000, 360），格距与幂次用配置的默认值（4 dp、8 次）。
 */
class TapFieldSnapshotTest {

    private val rects = Keyboards.qwertyPositions()

    /** 一套几何：键盘区取整块布局的外框，版本号由用例给。 */
    private fun geometry(layoutVersion: Int = LAYOUT_VERSION): TapFieldGeometry = TapFieldGeometry(
        layoutVersion = layoutVersion,
        keys = rects,
        left = 0f,
        top = 0f,
        right = 1000f,
        bottom = 360f,
    )

    /** 包含点 (x, y) 的那一格。判定查表也是先定位最近的格，再在四格之间插值。 */
    private fun TapField.cellAt(x: Float, y: Float): Pair<Int, Int> {
        val column = ((x - left) / spacing).toInt().coerceIn(0, columns - 1)
        val row = ((y - top) / spacing).toInt().coerceIn(0, rows - 1)
        return column to row
    }

    /**
     * 这颗键典型落点（键心加上它自己的位移）那一格上的修正量，横向与纵向。
     *
     * 场对「典型落点」是精确插值的（那里这颗键的权重压过其余所有键），所以取到的一对值应当就是
     * 这颗键自己的位移换算成 dp；格中心与落点相差不到半格，误差在千分之一以内。
     */
    private fun TapField.correctionAt(letter: Char, offsets: TapOffsetSnapshot): Pair<Float, Float> {
        val position = pos(letter)
        val rect = rects.getValue(position)
        val x = rect.x + rect.width / 2f + offsets.offsetX(position) * rect.width
        val y = rect.y + rect.height / 2f + offsets.offsetY(position) * rect.height
        val (column, row) = cellAt(x, y)
        return correctionX(column, row) to correctionY(column, row)
    }

    /** 没给几何：只学偏移，场为空、版本是「没有」，偏移照常有值。 */
    @Test
    fun noGeometryMeansNoField() {
        val model = TapOffsetModel().press('f', 200, -0.2f)
        val published = model.fieldSnapshot
        assertNull(published.field)
        assertEquals(TapFieldSnapshot.NO_LAYOUT, published.layoutVersion)
        assertSame(model.snapshot, published.offsets)
        assertTrue(published.offsets.offsetX(pos('f')) < -0.15f)
        assertEquals(1, published.keysWithData)
    }

    /**
     * 给了几何：同一颗键喂一批同方向（偏左、偏下）的记录，结算后场在这颗键的典型落点上取到的
     * 修正量应当是同一方向，量级等于这颗键学到的偏移乘键宽（横）、乘键高（纵）。
     */
    @Test
    fun fieldFollowsTheKeyOffset() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }.press('f', 300, -0.2f, 0.15f)
        val published = model.fieldSnapshot
        val field = requireNotNull(published.field)
        val rect = rects.getValue(pos('f'))

        val shiftX = published.offsets.offsetX(pos('f')) * rect.width
        val shiftY = published.offsets.offsetY(pos('f')) * rect.height
        // 偏移已经被收缩压到 -0.2 附近，换算成 dp 就是近二十个数：方向对了、量级没差一个数量级才算数。
        assertTrue("横向位移 $shiftX", shiftX < -15f)
        assertTrue("纵向位移 $shiftY", shiftY > 10f)

        val (correctionX, correctionY) = field.correctionAt('f', published.offsets)
        assertEquals(shiftX, correctionX, 1f)
        assertEquals(shiftY, correctionY, 1f)
    }

    /**
     * 合并键（十四键、十七键）比普通键宽好几倍：偏移是比例，换成长度要乘那颗键自己的宽，
     * 所以同一个比例在宽键上就是更大的位移，场里也按那个量出修正量（上限同样按宽算）。
     */
    @Test
    fun aWideMergedKeyMovesProportionallyMore() {
        // 一块自编的两颗键键位：位置 0 是两百宽的大键（合并键那种），位置 1 是普通键。
        val keys = LinkedHashMap<Int, LetterKeyRect>()
        keys[0] = LetterKeyRect(0f, 0f, 200f, 100f)
        keys[1] = LetterKeyRect(200f, 0f, 100f, 100f)
        val model = TapOffsetModel()
            .apply { setGeometry(TapFieldGeometry(LAYOUT_VERSION, keys, 0f, 0f, 300f, 100f)) }
            .press('q', 200, -0.2f)
        val published = model.fieldSnapshot
        val field = requireNotNull(published.field)

        // q 在 26 键那套键位上是位置 0，正好对上这块键位的宽键。
        assertEquals(0, pos('q'))
        val wide = keys.getValue(0)
        val shiftX = published.offsets.offsetX(0) * wide.width
        // 两百宽的键，同一个比例就是两倍的长度：差不多四十个数，而不是二十。
        assertTrue("两百宽的键应当挪出二十往上：$shiftX", shiftX < -20f)

        val x = wide.x + wide.width / 2f + published.offsets.offsetX(0) * wide.width
        val y = wide.y + wide.height / 2f
        val (column, row) = field.cellAt(x, y)
        assertEquals(shiftX, field.correctionX(column, row), 1f)
    }

    /**
     * 结算两次：第二批把第一批的偏移拉反，第二次发布的场必须按新统计算。
     * 拿第一次的场去挪第二批落点，就会朝反方向改判。
     */
    @Test
    fun secondFlushPublishesANewField() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }.press('f', 300, -0.2f)
        val first = model.fieldSnapshot
        val firstValue = requireNotNull(first.field).correctionAt('f', first.offsets).first
        assertTrue("第一次应当是负的：$firstValue", firstValue < -10f)

        model.press('f', 900, 0.2f)
        val second = model.fieldSnapshot
        val secondValue = requireNotNull(second.field).correctionAt('f', second.offsets).first
        assertNotSame(first.field, second.field)
        assertTrue("第二批之后应当是正的：$secondValue", secondValue > 5f)
    }

    /** 布局版本跟着几何走：换一套几何再结算，场快照里的版本换成新的。 */
    @Test
    fun layoutVersionFollowsGeometry() {
        val model = TapOffsetModel().apply { setGeometry(geometry(layoutVersion = 7)) }.press('f', 200, -0.2f)
        assertEquals(7, model.fieldSnapshot.layoutVersion)
        assertEquals(7, requireNotNull(model.fieldSnapshot.field).layoutVersion)

        model.setGeometry(geometry(layoutVersion = 8))
        model.press('f', 200, -0.2f)
        assertEquals(8, model.fieldSnapshot.layoutVersion)
        assertEquals(8, requireNotNull(model.fieldSnapshot.field).layoutVersion)
    }

    /**
     * 装载之后场跟着重建：模型 B 手里是偏右的数据，装载进偏左的数据之后，不等结算，场就该是反的。
     * 不重算的话，判定还在按上一份数据挪落点，换键盘、读盘之后一直错到下次结算。
     */
    @Test
    fun loadRebuildsTheField() {
        val source = TapOffsetModel().press('f', 300, -0.2f)
        val target = TapOffsetModel().apply { setGeometry(geometry()) }.press('f', 300, 0.2f)
        val before = requireNotNull(target.fieldSnapshot.field).correctionAt('f', target.fieldSnapshot.offsets).first
        assertTrue("装载之前应当是正的：$before", before > 10f)

        target.load(source.export())
        val published = target.fieldSnapshot
        val field = requireNotNull(published.field)
        val shiftX = published.offsets.offsetX(pos('f')) * rects.getValue(pos('f')).width
        assertTrue("装载之后应当是负的：$shiftX", shiftX < -15f)
        assertEquals(shiftX, field.correctionAt('f', published.offsets).first, 1f)
    }

    /**
     * 丢弃计数：缓冲塞满之后继续记，不结算，条数记在模型的丢弃上；结算发布的快照带上同一个数。
     * 累计落点数只增不减：被丢弃的那一段也算攒过，所以是容量加44，而不是写进去的那一些。
     */
    @Test
    fun fieldSnapshotCarriesTheDropCount() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }
        repeat(model.config.bufferCapacity + 44) { model.record(pos('f'), -0.2f, 0f) }
        assertEquals(44L, model.dropped)
        assertEquals((model.config.bufferCapacity + 44).toLong(), model.totalTaps)

        model.flush()
        assertEquals(model.dropped, model.fieldSnapshot.drops)
        assertEquals(44L, model.fieldSnapshot.drops)
        assertEquals(model.totalTaps, model.fieldSnapshot.totalTaps)
    }

    /**
     * 有数据的键数只算按过的那几颗；全区有效样本数取整之后等于各键样本之和——
     * 两者出自同一份统计，对得上才说明快照抄的是这份，而不是上一份。
     */
    @Test
    fun keysWithDataCountsOnlyTouchedKeys() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }
            .press('q', 50, -0.2f)
            .press('a', 50, -0.2f)
            .press('z', 50, -0.2f)
        val published = model.fieldSnapshot
        assertEquals(3, published.keysWithData)
        val total = model.samples(pos('q')) + model.samples(pos('a')) + model.samples(pos('z'))
        assertEquals(total, published.globalSamples.toDouble(), 0.5)
    }

    /**
     * 负样本（删掉重打对上过的）走的是同一条路：进同一份统计、同一条衰减与收缩，不另开一份；计数只加一，
     * 快照里带的是同一个数。一次记录的偏移被收缩压得很小，所以连记二十次看方向。
     */
    @Test
    fun negativeSamplesTravelTheSamePathAndAreCounted() {
        val model = TapOffsetModel()
        repeat(20) { model.recordNegative(pos('g'), -0.6f, 0f) }
        assertEquals(20L, model.negatives)
        assertEquals(20L, model.totalTaps)

        model.flush()
        assertTrue(model.snapshot.offsetX(pos('g')) < -0.2f)
        assertEquals(20L, model.fieldSnapshot.negatives)
        assertEquals(20L, model.fieldSnapshot.totalTaps)
        assertEquals(model.dropped, model.fieldSnapshot.drops)
    }

    /** 装载换的是整份数据：纠正次数与累计落点数都跟着那份数据走（空数据就是 0），不再由装载清零。 */
    @Test
    fun loadingTakesTheNegativeCountFromTheLoadedData() {
        val model = TapOffsetModel()
        model.recordNegative(pos('g'), -0.6f, 0f)
        assertEquals(1L, model.negatives)
        assertEquals(1L, model.totalTaps)

        model.load(TapOffsetData.empty(26, "tap3|kb/26"))
        assertEquals(0L, model.negatives)
        assertEquals(0L, model.fieldSnapshot.negatives)
        assertEquals(0L, model.totalTaps)
        assertEquals(0L, model.fieldSnapshot.totalTaps)

        val saved = TapOffsetData.of(26, "tap3|kb/26", DoubleArray(TapOffsetData.sizeOf(26)), negatives = 7L, totalTaps = 40L)
        model.load(saved)
        assertEquals(7L, model.negatives)
        assertEquals(7L, model.fieldSnapshot.negatives)
        assertEquals(40L, model.totalTaps)
        assertEquals(40L, model.fieldSnapshot.totalTaps)
    }

    /**
     * 每颗键的样本数：长度是这套键盘的位置数（二十六键就是 26），按过的键有自己的数，没按过的是 0；
     * 与偏移、场在同一份快照里换。
     */
    @Test
    fun fieldSnapshotCarriesPerKeySamples() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }
            .press('f', 3, -0.2f)
            .press('g', 5, 0.1f)
        val published = model.fieldSnapshot
        assertEquals(26, published.slots)
        assertEquals(26, published.keySamples.size)
        assertEquals(3f, published.samples(pos('f')), 0.1f)
        assertEquals(5f, published.samples(pos('g')), 0.1f)
        assertEquals(0f, published.samples(pos('a')), 0f)
        assertEquals(published.samples(pos('f')), model.samples(pos('f')).toFloat(), 0.01f)
    }

    /**
     * 面板底色的满色量：偏移上限是「占键宽的比例」，换成 dp 得乘键宽（各键取平均）。
     * 键 100 宽、上限四分之一，满色就是 25 dp；没给几何就没有场，也就没有满色量。
     */
    @Test
    fun fieldScaleIsTheOffsetLimitInDp() {
        assertEquals(0f, TapOffsetModel().fieldSnapshot.fieldScaleX, 0f)
        val model = TapOffsetModel().apply { setGeometry(geometry()) }.press('f', 60, -0.1f)
        assertEquals(25f, model.fieldSnapshot.fieldScaleX, 0.01f)
    }

    /**
     * 改幂次：场按新幂次重算换上去，偏移与每颗键的样本一个都不动；快照里的幂次跟着换。
     * 幂次只决定场怎么摊（见 TapOffsetConfig.fieldPower），不碰统计。
     */
    @Test
    fun fieldPowerRebuildsTheFieldOnly() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }
            .press('f', 200, -0.2f)
            .press('g', 200, 0.2f)
        val soft = model.fieldSnapshot
        // 两颗键之间的过渡：两颗键的位移相反，这一点上的修正量随幂次变。
        val x = rects.getValue(pos('f')).centerX +
            0.45f * (rects.getValue(pos('g')).centerX - rects.getValue(pos('f')).centerX)
        val y = rects.getValue(pos('f')).centerY
        val softField = requireNotNull(soft.field)
        val (softColumn, softRow) = softField.cellAt(x, y)
        val softValue = softField.correctionX(softColumn, softRow)

        model.setFieldPower(20f)
        val sharp = model.fieldSnapshot
        assertEquals(20f, sharp.fieldPower, 0f)
        assertNotSame(soft.field, sharp.field)
        assertEquals(soft.offsets.offsetX(pos('f')), sharp.offsets.offsetX(pos('f')), 0f)
        assertEquals(soft.samples(pos('f')), sharp.samples(pos('f')), 0f)

        val sharpField = requireNotNull(sharp.field)
        val (sharpColumn, sharpRow) = sharpField.cellAt(x, y)
        val sharpValue = sharpField.correctionX(sharpColumn, sharpRow)
        assertTrue("软的 $softValue，硬的 $sharpValue", kotlin.math.abs(sharpValue - softValue) > 0.5f)
    }

    /**
     * 清除（删文件、清统计、挂回当前这套）之后，面板上那五个数与每颗键的样本全回到零。
     * 这里验到模型这一层：装载一份空数据就是清除的那一半动作（见 TapOffsetLearning.reset）。
     */
    @Test
    fun clearingTheDataZeroesEverythingThePanelShows() {
        val model = TapOffsetModel().apply { setGeometry(geometry()) }
        model.press('f', 100, -0.2f)
        model.recordNegative(pos('g'), -0.5f, 0f)
        model.flush()
        // 不结算、一直记：缓冲满了就开始丢，好让丢弃条数不为 0。
        repeat(model.config.bufferCapacity + 1) { model.record(pos('a'), 0f, 0f) }
        assertTrue(model.dropped > 0)
        assertTrue(model.negatives > 0)
        assertTrue(model.totalTaps > 0)

        model.load(TapOffsetData.empty(26, "tap3|kb/26"))
        val cleared = model.fieldSnapshot
        assertEquals(0L, cleared.globalSamples)
        assertEquals(0, cleared.keysWithData)
        assertEquals(0L, cleared.negatives)
        assertEquals(0L, cleared.totalTaps)
        assertEquals(0L, cleared.drops)
        assertEquals(0L, model.totalTaps)
        assertEquals(0L, model.dropped)
        assertEquals(0f, cleared.samples(pos('f')), 0f)
        assertEquals(0f, cleared.offsets.offsetX(pos('f')), 0f)
    }

    private companion object {
        /** 版本号取一个不是 0 的数，好让「版本不符」验得出差别。 */
        const val LAYOUT_VERSION = 11
    }
}
