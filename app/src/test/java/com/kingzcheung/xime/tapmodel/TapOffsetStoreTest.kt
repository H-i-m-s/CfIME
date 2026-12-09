package com.kingzcheung.xime.tapmodel

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 落盘与读回：目录当普通 File 传进去，不碰 Android 的 Context。
 * 每个用例一个临时目录，用例结束连同里面的文件一起删掉。
 */
class TapOffsetStoreTest {
    private lateinit var dir: File

    private val portrait = "tap1|zh/pinyin/qwerty|2.31|42"
    private val landscape = "tap1|zh/pinyin/qwerty|1.10|42"

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("tap_offset_store_").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val file: File get() = File(dir, TapOffsetStore.FILE_NAME)
    private val tmp: File get() = File(dir, "${TapOffsetStore.FILE_NAME}.tmp")

    /** 装好指纹、又按了 [taps] 次的模型：对着同一个指纹重复调用会接着它自己那节攒。 */
    private fun learned(
        fingerprint: String,
        taps: Int = 300,
        letter: Char = 's',
        dx: Float = -0.2f,
    ): TapOffsetModel = TapOffsetModel().also {
        TapOffsetStore.load(dir, fingerprint, it)
        it.press(letter, taps, dx)
    }

    private fun loaded(fingerprint: String?): TapOffsetModel =
        TapOffsetModel().also { TapOffsetStore.load(dir, fingerprint, it) }

    /** 把文件拆成「指纹 → 那一节的原文」，用来核对没被写的那几节有没有动过。 */
    private fun sections(): Map<String, String> {
        val sections = LinkedHashMap<String, String>()
        var name: String? = null
        var body = StringBuilder()
        fun flush() {
            val key = name ?: return
            sections[key] = body.toString().trimEnd('\n')
            body = StringBuilder()
        }
        file.forEachLine { line ->
            when {
                line.startsWith("fingerprint\t") -> {
                    flush()
                    name = line.substringAfter('\t')
                    body.append(line).append('\n')
                }

                line.isBlank() || line.startsWith("#") -> Unit
                name != null -> body.append(line).append('\n')
            }
        }
        flush()
        return sections
    }

    /** 改动文件里的最后一节；每一节都是「fingerprint 行起、global 行止」，最后一节就是最后一个指纹之后的所有行。 */
    private fun rewriteLastSection(change: (MutableList<String>) -> Unit) {
        val lines = file.readLines().toMutableList()
        val start = lines.indexOfLast { it.startsWith("fingerprint\t") }
        change(lines.subList(start, lines.size))
        file.writeText(lines.joinToString("\n") + "\n")
    }

    /** 81 个数写进文件再读回来，逐位相等：双精度的最短文本表示能原样还原。 */
    @Test
    fun roundTripKeepsEveryNumberExact() {
        val source = learned(portrait)
        val expected = source.export()
        assertTrue(TapOffsetStore.save(dir, source))

        val actual = loaded(portrait).export()
        assertEquals(expected.fingerprint, actual.fingerprint)
        assertEquals(expected.stats.size, actual.stats.size)
        for (i in expected.stats.indices) {
            assertEquals("第 $i 个数", expected.stats[i], actual.stats[i], 0.0)
        }
        assertTrue(expected.stats.any { it != 0.0 })
    }

    /** 读回来的那份数据算出来的偏移，与写出它的模型一模一样。 */
    @Test
    fun snapshotAfterLoadMatchesTheSavedOne() {
        val source = learned(portrait)
        assertTrue(TapOffsetStore.save(dir, source))
        val target = loaded(portrait)
        for (letter in 'a'..'z') {
            assertEquals(source.snapshot.offsetX(letter), target.snapshot.offsetX(letter), 0f)
            assertEquals(source.snapshot.offsetY(letter), target.snapshot.offsetY(letter), 0f)
        }
        assertEquals(source.snapshot.keyboardX, target.snapshot.keyboardX, 0f)
        assertEquals(source.snapshot.keyboardY, target.snapshot.keyboardY, 0f)
        assertEquals(source.snapshot.band, target.snapshot.band, 0f)
        assertEquals(source.snapshot.margin, target.snapshot.margin, 0f)
    }

    /** 两套键盘的数据在同一份文件里各占一节，都能读回来，互不影响。 */
    @Test
    fun twoKeyboardsLiveInOneFile() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        assertTrue(TapOffsetStore.save(dir, learned(landscape, taps = 120, letter = 'd', dx = 0.15f)))
        assertEquals(setOf(portrait, landscape), sections().keys)
        assertEquals(2, sections().size)

        val a = loaded(portrait)
        assertTrue(a.samples('s') > 100.0)
        assertEquals(0.0, a.samples('d'), 0.0)
        val b = loaded(landscape)
        assertTrue(b.samples('d') > 50.0)
        assertEquals(0.0, b.samples('s'), 0.0)
    }

    /** 存另一套键盘时只换自己那一节：原有一节逐字不变。 */
    @Test
    fun savingOneSectionLeavesTheOthersByteForByte() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        val portraitSection = sections().getValue(portrait)

        assertTrue(TapOffsetStore.save(dir, learned(landscape, letter = 'd', dx = 0.15f)))
        assertEquals(portraitSection, sections().getValue(portrait))

        val landscapeSection = sections().getValue(landscape)
        assertTrue(TapOffsetStore.save(dir, learned(landscape, taps = 40, letter = 'f', dx = 0.1f)))
        assertEquals(portraitSection, sections().getValue(portrait))
        assertFalse(landscapeSection == sections().getValue(landscape))
    }

    /** 指纹对不上：一个数都不装，任何一节都不动，换回那套键盘还能读回来。 */
    @Test
    fun anotherFingerprintLoadsNothingAndTouchesNothing() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        val before = file.readText()

        val other = loaded(landscape)
        assertEquals(0.0, other.samples('s'), 0.0)
        assertEquals(0f, other.snapshot.offsetX('s'), 0f)
        assertEquals(landscape, other.fingerprint)
        assertEquals(before, file.readText())

        assertTrue(loaded(portrait).samples('s') > 100.0)
    }

    /** 指纹为 null（量不出几何时）按不加载处理，模型也不认领任何数据。 */
    @Test
    fun aNullFingerprintLoadsNothing() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        val model = loaded(null)
        assertEquals(0.0, model.samples('s'), 0.0)
        assertNull(model.fingerprint)
    }

    /** 一节坏了只丢那一节，别的节照常加载。 */
    @Test
    fun oneBrokenSectionDoesNotTakeTheOthersDown() {
        val breaks = listOf<Pair<String, (MutableList<String>) -> Unit>>(
            "没有 global 收尾" to { block -> block.removeAll { it.startsWith("global\t") } },
            "缺一行键" to { block -> block.removeAll { it.startsWith("key\tk\t") } },
            "键重复" to { block -> block.add(block.indexOfFirst { it.startsWith("key\tk\t") }, "key\tk\t1.0\t0.0\t0.0") },
            "版本不认识" to { block ->
                for (i in block.indices) if (block[i] == "version\t2") block[i] = "version\t7"
            },
            "多一个字段" to { block ->
                for (i in block.indices) if (block[i].startsWith("key\tk\t")) block[i] = block[i] + "\t0.0"
            },
            "数字不是数" to { block ->
                for (i in block.indices) if (block[i].startsWith("key\tk\t")) block[i] = "key\tk\tNaN\t0.0\t0.0"
            },
        )
        for ((name, change) in breaks) {
            file.delete()
            assertTrue(name, TapOffsetStore.save(dir, learned(portrait)))
            assertTrue(name, TapOffsetStore.save(dir, learned(landscape, letter = 'd', dx = 0.15f)))
            rewriteLastSection(change)
            assertTrue(name, loaded(portrait).samples('s') > 100.0)
            assertEquals(name, 0.0, loaded(landscape).samples('d'), 0.0)
        }
    }

    /** 头部不是我们的版本：当作没有数据，文件一个字也不动（读不懂的东西不能覆盖）。 */
    @Test
    fun aFileWithAnotherHeaderLoadsAsEmptyAndIsNotRewritten() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        val good = file.readText()
        val cases = listOf(
            "未知头部" to good.replaceFirst("# personal_tap_offsets v2", "# personal_tap_offsets v9"),
            "没有头部" to good.lines().drop(1).joinToString("\n"),
        )
        for ((name, text) in cases) {
            file.writeText(text)
            assertEquals(name, 0.0, loaded(portrait).samples('s'), 0.0)
            assertFalse(name, TapOffsetStore.save(dir, learned(portrait, taps = 30, letter = 'f', dx = 0.1f)))
            assertEquals(name, text, file.readText())
        }
    }

    /** 头部还在、里面的节被截断：当作没有数据，下一次写盘把它自己修好。 */
    @Test
    fun aTruncatedFileLoadsAsEmptyAndIsRepairedByTheNextSave() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        val good = file.readText()
        file.writeText(good.substring(0, good.length / 2))
        assertEquals(0.0, loaded(portrait).samples('s'), 0.0)

        assertTrue(TapOffsetStore.save(dir, learned(landscape, letter = 'd', dx = 0.15f)))
        assertEquals(setOf(landscape), sections().keys)
    }

    /** 空文件不算别人的格式：下次写盘直接覆盖。 */
    @Test
    fun anEmptyFileIsJustEmpty() {
        file.writeText("")
        assertEquals(0.0, loaded(portrait).samples('s'), 0.0)
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        assertEquals(setOf(portrait), sections().keys)
    }

    /** 超过 8 节时丢样本最少的那一套，其余都在；被丢的不是正在写的这套。 */
    @Test
    fun theThinnestSectionGoesWhenThereAreTooMany() {
        val others = (1..8).map { "tap1|zh/pinyin/qwerty|1.$it|40" }
        for ((i, fingerprint) in others.withIndex()) {
            assertTrue(TapOffsetStore.save(dir, learned(fingerprint, taps = 20 * (i + 1))))
        }
        assertEquals(8, sections().size)

        val biggest = "tap1|zh/pinyin/qwerty|3.00|40"
        assertTrue(TapOffsetStore.save(dir, learned(biggest, taps = 400)))
        assertEquals(8, sections().size)
        assertFalse(others.first() in sections().keys)
        assertTrue(biggest in sections().keys)
        assertEquals(0.0, loaded(others.first()).samples('s'), 0.0)
        assertTrue(loaded(others[1]).samples('s') > 5.0)
    }

    /** 样本最少的就是正在写的这套：这一轮不淘汰，宁可暂时多留一节。 */
    @Test
    fun theSectionBeingWrittenIsNeverDropped() {
        val others = (1..8).map { "tap1|zh/pinyin/qwerty|2.$it|40" }
        for (fingerprint in others) {
            assertTrue(TapOffsetStore.save(dir, learned(fingerprint, taps = 300)))
        }
        val thin = "tap1|zh/pinyin/qwerty|9.00|40"
        assertTrue(TapOffsetStore.save(dir, learned(thin, taps = 1)))
        assertEquals(9, sections().size)
        assertTrue(thin in sections().keys)
    }

    /** 临时文件写不进去：旧文件原样，失败靠返回值说话，不抛异常。 */
    @Test
    fun aFailedWriteKeepsTheOldFile() {
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        val before = file.readText()
        // 临时文件的位置被一个空目录占住：写不进去，清理时连这个目录一起删掉
        assertTrue(tmp.mkdirs())
        assertFalse(TapOffsetStore.save(dir, learned(portrait, taps = 400)))
        assertEquals(before, file.readText())
        assertFalse(tmp.exists())
    }

    /** 换不过去（目标是个非空目录）：旧目标是别人留下的东西，不动；临时文件删掉，不抛异常。 */
    @Test
    fun aFailedReplaceLeavesNoTempFile() {
        assertTrue(file.mkdirs())
        val placeholder = File(file, "占位")
        placeholder.writeText("x")
        assertFalse(TapOffsetStore.save(dir, learned(portrait)))
        assertFalse(tmp.exists())
        assertTrue(file.isDirectory)
        assertEquals("x", placeholder.readText())

        // 清掉占位的目录后照常能写
        file.deleteRecursively()
        assertTrue(TapOffsetStore.save(dir, learned(portrait)))
        assertTrue(file.isFile)
        assertEquals(setOf(portrait), sections().keys)
    }

    /** 没有数据就不创建文件；reset 之后文件没了、内存也回到刚装的状态。 */
    @Test
    fun emptyDataWritesNothingAndResetClearsBothSides() {
        assertFalse(TapOffsetStore.save(dir, TapOffsetModel()))
        assertFalse(file.exists())

        val model = learned(portrait)
        assertTrue(TapOffsetStore.save(dir, model))
        assertTrue(file.exists())

        TapOffsetStore.reset(dir, model)
        assertFalse(file.exists())
        assertFalse(tmp.exists())
        assertEquals(0.0, model.samples('s'), 0.0)
        assertEquals(0f, model.snapshot.offsetX('s'), 0f)
        assertEquals(0f, model.snapshot.keyboardX, 0f)
        assertNull(model.fingerprint)
        // 清干净以后不会再写出一份空文件
        assertFalse(TapOffsetStore.save(dir, model))
        assertFalse(file.exists())
    }

    /** 装载立刻换快照：先前学到的偏移马上消失，判定侧下一次读到的就是新数据。 */
    @Test
    fun loadingReplacesTheSnapshotImmediately() {
        val model = learned(portrait, taps = 400)
        assertTrue(kotlin.math.abs(model.snapshot.offsetX('a')) > 0.1f)

        model.load(TapOffsetData.empty(portrait))
        assertEquals(0f, model.snapshot.offsetX('a'), 0f)
        assertEquals(0f, model.snapshot.keyboardX, 0f)
        assertEquals(0.0, model.samples('a'), 0.0)
    }

    /** 装载把还没结算的样本一起丢掉：它们属于上一份数据，不能算到新数据头上。 */
    @Test
    fun loadingDropsPendingSamples() {
        val model = TapOffsetModel()
        TapOffsetStore.load(dir, portrait, model)
        model.record('a', 0.2f, 0f)
        model.load(TapOffsetData.empty(portrait))
        model.flush()
        assertEquals(0.0, model.samples('a'), 0.0)
        assertEquals(0f, model.snapshot.offsetX('a'), 0f)
    }
}
