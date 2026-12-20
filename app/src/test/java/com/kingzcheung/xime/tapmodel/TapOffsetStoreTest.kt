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
 *
 * 指纹只由格式版本和根标识拼成（见 [TapLayoutFingerprint]），这里用字面量写死，
 * 顺便把文件里该长什么样一起固定下来。文件里记的是位置号，不是字母。
 */
class TapOffsetStoreTest {
    private lateinit var dir: File

    private val header = "# personal_tap_offsets v6"

    /** 二十六键那套根。 */
    private val qwerty = "tap3|kb/26"

    /** 十四键那套根。 */
    private val fourteen = "tap3|kb/14"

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

    /** 头部认不出的文件改名后落在这里。 */
    private val bad: File get() = File(dir, "${TapOffsetStore.FILE_NAME}.bad")

    /** 这套指纹有几个位置：读盘要的槽位数与那一节写的一致。 */
    private fun slotsOf(fingerprint: String?): Int = if (fingerprint == fourteen) 14 else 26

    /** 装好指纹、又按了 [taps] 次的模型：对着同一个指纹重复调用会接着它自己那节攒。 */
    private fun learned(
        fingerprint: String,
        taps: Int = 300,
        letter: Char = 's',
        dx: Float = -0.2f,
    ): TapOffsetModel = TapOffsetModel().also {
        TapOffsetStore.load(dir, fingerprint, slotsOf(fingerprint), it)
        it.press(letter, taps, dx)
    }

    /** 26 个位置各按 1..26 次、横纵偏移各不相同：每一颗、两个和都留下非零的数。 */
    private fun learnedEveryPosition(fingerprint: String): TapOffsetModel = TapOffsetModel().also {
        TapOffsetStore.load(dir, fingerprint, slotsOf(fingerprint), it)
        for (position in 0 until 26) {
            val n = position + 1
            it.recordEvery(position, count = n, dx = 0.01f * n, dy = -0.01f * n)
        }
    }

    private fun loaded(fingerprint: String?): TapOffsetModel =
        TapOffsetModel().also { TapOffsetStore.load(dir, fingerprint, slotsOf(fingerprint), it) }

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

    /** 81 个数（全区三份 + 26 个位置各三份）写进文件再读回来，逐位相等：双精度的最短表示能原样还原。 */
    @Test
    fun roundTripKeepsEveryNumberExact() {
        val source = learnedEveryPosition(qwerty)
        val expected = source.export()
        assertTrue(TapOffsetStore.save(dir, source))

        val actual = loaded(qwerty).export()
        assertEquals(expected.slots, actual.slots)
        assertEquals(expected.fingerprint, actual.fingerprint)
        assertEquals(expected.stats.size, actual.stats.size)
        for (i in expected.stats.indices) {
            assertEquals("第 $i 个数", expected.stats[i], actual.stats[i], 0.0)
        }
        // 81 个数全非零，说明每一个位置、两个和都真的过了一遍文件，不是靠零对零蒙过去的。
        assertTrue(expected.stats.all { it != 0.0 })
    }

    /** 读回来的那份数据算出来的偏移，与写出它的模型一模一样。 */
    @Test
    fun snapshotAfterLoadMatchesTheSavedOne() {
        val source = learned(qwerty)
        assertTrue(TapOffsetStore.save(dir, source))
        val target = loaded(qwerty)
        for (position in 0 until 26) {
            assertEquals(source.snapshot.offsetX(position), target.snapshot.offsetX(position), 0f)
            assertEquals(source.snapshot.offsetY(position), target.snapshot.offsetY(position), 0f)
        }
        assertEquals(source.snapshot.keyboardX, target.snapshot.keyboardX, 0f)
        assertEquals(source.snapshot.keyboardY, target.snapshot.keyboardY, 0f)
        assertEquals(source.snapshot.band, target.snapshot.band, 0f)
        assertEquals(source.snapshot.margin, target.snapshot.margin, 0f)
    }

    /** 两套根的数据在同一份文件里各占一节，都能读回来，互不影响。槽位数（26 与 14）各按各的。 */
    @Test
    fun twoRootsLiveInOneFile() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        assertTrue(TapOffsetStore.save(dir, learned(fourteen, taps = 120, letter = 'd', dx = 0.15f)))
        assertEquals(setOf(qwerty, fourteen), sections().keys)
        assertEquals(2, sections().size)

        val a = loaded(qwerty)
        assertTrue(a.samples(pos('s')) > 100.0)
        assertEquals(0.0, a.samples(pos('d')), 0.0)
        val b = loaded(fourteen)
        assertTrue(b.samples(pos('d')) > 50.0)
        assertEquals(0.0, b.samples(pos('s')), 0.0)
    }

    /** 存另一套根时只换自己那一节：原有一节逐字不变。 */
    @Test
    fun savingOneSectionLeavesTheOthersByteForByte() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val qwertySection = sections().getValue(qwerty)

        assertTrue(TapOffsetStore.save(dir, learned(fourteen, letter = 'd', dx = 0.15f)))
        assertEquals(qwertySection, sections().getValue(qwerty))

        val fourteenSection = sections().getValue(fourteen)
        assertTrue(TapOffsetStore.save(dir, learned(fourteen, taps = 40, letter = 'f', dx = 0.1f)))
        assertEquals(qwertySection, sections().getValue(qwerty))
        assertFalse(fourteenSection == sections().getValue(fourteen))
    }

    /** 指纹对不上：一个数都不装，任何一节都不动，换回那套根还能读回来。 */
    @Test
    fun anotherFingerprintLoadsNothingAndTouchesNothing() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val before = file.readText()

        val other = loaded(fourteen)
        assertEquals(0.0, other.samples(pos('s')), 0.0)
        assertEquals(0f, other.snapshot.offsetX(pos('s')), 0f)
        assertEquals(fourteen, other.fingerprint)
        assertEquals(before, file.readText())

        assertTrue(loaded(qwerty).samples(pos('s')) > 100.0)
    }

    /** 指纹为 null（这套键盘不参与）按不加载处理，模型也不认领任何数据。 */
    @Test
    fun aNullFingerprintLoadsNothing() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val model = loaded(null)
        assertEquals(0.0, model.samples(pos('s')), 0.0)
        assertNull(model.fingerprint)
    }

    /** 槽位数对不上（那一节写着别的位置数）就当没这一节：读进来只会张冠李戴。 */
    @Test
    fun aSectionWithAnotherSlotCountIsNotLoaded() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        // 拿十四键的槽位数去读那节二十六键的数据：位置对不上，一个数都不装，文件也不动。
        val before = file.readText()
        val wrong = TapOffsetModel().also { TapOffsetStore.load(dir, qwerty, 14, it) }
        assertEquals(0.0, wrong.samples(pos('s')), 0.0)
        assertEquals(before, file.readText())
    }

    /** 一节坏了只丢那一节，别的节照常加载。 */
    @Test
    fun oneBrokenSectionDoesNotTakeTheOthersDown() {
        // 破坏以这一节里真实存在的行为准，不能拿二十六键的位置号去指十四键那节：那里没有那个号，
        // 一改就成空操作，节完好无损，「只丢这一节」就变成了什么都没丢。
        val breaks = listOf<Pair<String, (MutableList<String>) -> Unit>>(
            "没有 global 收尾" to { block -> block.removeAll { it.startsWith("global\t") } },
            "缺一行键" to { block ->
                val last = block.indexOfLast { it.startsWith("key\t") }
                if (last >= 0) block.removeAt(last)
            },
            "键重复" to { block ->
                val first = block.indexOfFirst { it.startsWith("key\t") }
                if (first >= 0) block.add(first, block[first])
            },
            "位置乱序" to { block ->
                val first = block.indexOfFirst { it.startsWith("key\t") }
                if (first >= 0) block[first] = block[first].replaceFirst(Regex("key\t\\d+"), "key\t99")
            },
            "版本不认识" to { block ->
                for (i in block.indices) if (block[i] == "version\t${TapOffsetStore.VERSION}") block[i] = "version\t7"
            },
            "多一个字段" to { block ->
                val first = block.indexOfFirst { it.startsWith("key\t") }
                if (first >= 0) block[first] = block[first] + "\t0.0"
            },
            "数字不是数" to { block ->
                val first = block.indexOfFirst { it.startsWith("key\t") }
                if (first >= 0) {
                    val parts = block[first].split('\t').toMutableList()
                    if (parts.size >= 3) parts[2] = "NaN"
                    block[first] = parts.joinToString("\t")
                }
            },
            "缺 negatives 行" to { block -> block.removeAll { it.startsWith("negatives\t") } },
            "negatives 重复" to { block ->
                val at = block.indexOfFirst { it.startsWith("negatives\t") }
                if (at >= 0) block.add(at, block[at])
            },
            "negatives 是负数" to { block ->
                val at = block.indexOfFirst { it.startsWith("negatives\t") }
                if (at >= 0) block[at] = "negatives\t-1"
            },
            "缺 total 行" to { block -> block.removeAll { it.startsWith("total\t") } },
            "total 重复" to { block ->
                val at = block.indexOfFirst { it.startsWith("total\t") }
                if (at >= 0) block.add(at, block[at])
            },
            "total 是负数" to { block ->
                val at = block.indexOfFirst { it.startsWith("total\t") }
                if (at >= 0) block[at] = "total\t-1"
            },
            "total 多一个字段" to { block ->
                val at = block.indexOfFirst { it.startsWith("total\t") }
                if (at >= 0) block[at] = block[at] + "\t0"
            },
        )
        for ((name, change) in breaks) {
            file.delete()
            bad.deleteRecursively()
            assertTrue(name, TapOffsetStore.save(dir, learned(qwerty)))
            assertTrue(name, TapOffsetStore.save(dir, learned(fourteen, letter = 'd', dx = 0.15f)))
            rewriteLastSection(change)
            assertTrue(name, loaded(qwerty).samples(pos('s')) > 100.0)
            assertEquals(name, 0.0, loaded(fourteen).samples(pos('d')), 0.0)
            // 头部没坏，就不是「认不出的文件」，不该留档
            assertFalse(name, bad.exists())
        }
    }

    /**
     * 头部认不出来（第三版及更早、以后的版本、根本不是我们写的）：不崩溃，一个数都不装，
     * 文件改名成带 `.bad` 的原名备份，名字腾出来之后能正常写一份新的。
     *
     * 第三版及更早没有 negatives、total 那两行可补、格式也对不上，旧文件走的就是这一条路：认不出就直接留档，
     * 不迁移。第四、第五版仍是认得的，另有兼容（见 [aVersionFiveFileLoadsWithZeroTotal]
     * 与 [aVersionFourFileLoadsWithZeroCounts]）。
     */
    @Test
    fun aFileWithAnotherHeaderIsQuarantinedAndThenReplaced() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val good = file.readText()
        val cases = listOf(
            "更旧的版本" to good.replaceFirst(header, "# personal_tap_offsets v3"),
            "以后的版本" to good.replaceFirst(header, "# personal_tap_offsets v9"),
            "不是我们写的" to good.lines().drop(1).joinToString("\n"),
        )
        for ((name, text) in cases) {
            file.delete()
            file.writeText(text)

            assertEquals(name, 0.0, loaded(qwerty).samples(pos('s')), 0.0)
            assertFalse(name, file.exists())
            assertEquals(name, text, bad.readText())

            assertTrue(name, TapOffsetStore.save(dir, learned(fourteen, letter = 'd', dx = 0.15f)))
            assertEquals(name, setOf(fourteen), sections().keys)
            assertTrue(name, loaded(fourteen).samples(pos('d')) > 50.0)
        }
    }

    /**
     * 改名失败（`.bad` 被一个非空目录占着，文件系统不允许把文件改名到非空目录上）：
     * 旧文件原样留着，既不读它也不覆盖它，存盘返回 false。用不着不可写的目录就能演出来。
     */
    @Test
    fun aFailedQuarantineKeepsTheOldFileUntouched() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val text = file.readText().replaceFirst(header, "# personal_tap_offsets v3")
        file.writeText(text)
        assertTrue(bad.mkdirs())
        val placeholder = File(bad, "占位")
        placeholder.writeText("x")

        assertEquals(0.0, loaded(qwerty).samples(pos('s')), 0.0)
        assertFalse(TapOffsetStore.save(dir, learned(fourteen, letter = 'd', dx = 0.15f)))
        assertEquals(text, file.readText())
        assertEquals("x", placeholder.readText())
        assertFalse(tmp.exists())
    }

    /** 头部还在、里面的节被截断：当作没有数据（不是认不出的文件，不留档），下一次写盘把它自己修好。 */
    @Test
    fun aTruncatedFileLoadsAsEmptyAndIsRepairedByTheNextSave() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val good = file.readText()
        file.writeText(good.substring(0, good.length / 2))
        assertEquals(0.0, loaded(qwerty).samples(pos('s')), 0.0)
        assertFalse(bad.exists())

        assertTrue(TapOffsetStore.save(dir, learned(fourteen, letter = 'd', dx = 0.15f)))
        assertEquals(setOf(fourteen), sections().keys)
    }

    /** 空文件不算别人的格式：下次写盘直接覆盖。 */
    @Test
    fun anEmptyFileIsJustEmpty() {
        file.writeText("")
        assertEquals(0.0, loaded(qwerty).samples(pos('s')), 0.0)
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        assertEquals(setOf(qwerty), sections().keys)
        assertFalse(bad.exists())
    }

    /** 超过 8 节时丢样本最少的那一套，其余都在；被丢的不是正在写的这套。 */
    @Test
    fun theThinnestSectionGoesWhenThereAreTooMany() {
        val others = (1..8).map { "tap3|kb/26/root$it" }
        for ((i, fingerprint) in others.withIndex()) {
            assertTrue(TapOffsetStore.save(dir, learned(fingerprint, taps = 20 * (i + 1))))
        }
        assertEquals(8, sections().size)

        val biggest = "tap3|kb/26/big"
        assertTrue(TapOffsetStore.save(dir, learned(biggest, taps = 400)))
        assertEquals(8, sections().size)
        assertFalse(others.first() in sections().keys)
        assertTrue(biggest in sections().keys)
        assertEquals(0.0, loaded(others.first()).samples(pos('s')), 0.0)
        assertTrue(loaded(others[1]).samples(pos('s')) > 5.0)
    }

    /** 样本最少的就是正在写的这套：这一轮不淘汰，宁可暂时多留一节。 */
    @Test
    fun theSectionBeingWrittenIsNeverDropped() {
        val others = (1..8).map { "tap3|kb/26/root$it" }
        for (fingerprint in others) {
            assertTrue(TapOffsetStore.save(dir, learned(fingerprint, taps = 300)))
        }
        val thin = "tap3|kb/26/thin"
        assertTrue(TapOffsetStore.save(dir, learned(thin, taps = 1)))
        assertEquals(9, sections().size)
        assertTrue(thin in sections().keys)
    }

    /** 临时文件写不进去：旧文件原样，失败靠返回值说话，不抛异常。 */
    @Test
    fun aFailedWriteKeepsTheOldFile() {
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        val before = file.readText()
        // 临时文件的位置被一个空目录占住：写不进去，清理时连这个目录一起删掉
        assertTrue(tmp.mkdirs())
        assertFalse(TapOffsetStore.save(dir, learned(qwerty, taps = 400)))
        assertEquals(before, file.readText())
        assertFalse(tmp.exists())
    }

    /** 换不过去（目标是个非空目录）：旧目标是别人留下的东西，不动；临时文件删掉，不抛异常。 */
    @Test
    fun aFailedReplaceLeavesNoTempFile() {
        assertTrue(file.mkdirs())
        val placeholder = File(file, "占位")
        placeholder.writeText("x")
        assertFalse(TapOffsetStore.save(dir, learned(qwerty)))
        assertFalse(tmp.exists())
        assertTrue(file.isDirectory)
        assertEquals("x", placeholder.readText())

        // 清掉占位的目录后照常能写
        file.deleteRecursively()
        assertTrue(TapOffsetStore.save(dir, learned(qwerty)))
        assertTrue(file.isFile)
        assertEquals(setOf(qwerty), sections().keys)
    }

    /** 没有数据就不创建文件；reset 之后文件、临时文件、认不出留下的备份都没了，内存也回到刚装的状态。 */
    @Test
    fun emptyDataWritesNothingAndResetClearsBothSides() {
        assertFalse(TapOffsetStore.save(dir, TapOffsetModel()))
        assertFalse(file.exists())

        val model = learned(qwerty)
        assertTrue(TapOffsetStore.save(dir, model))
        assertTrue(file.exists())
        assertTrue(tmp.mkdirs())
        bad.writeText("认不出的旧文件")

        TapOffsetStore.reset(dir, model)
        assertFalse(file.exists())
        assertFalse(tmp.exists())
        assertFalse(bad.exists())
        assertEquals(0.0, model.samples(pos('s')), 0.0)
        assertEquals(0f, model.snapshot.offsetX(pos('s')), 0f)
        assertEquals(0f, model.snapshot.keyboardX, 0f)
        assertNull(model.fingerprint)
        // 清干净以后不会再写出一份空文件
        assertFalse(TapOffsetStore.save(dir, model))
        assertFalse(file.exists())
    }

    /** 装载立刻换快照：先前学到的偏移马上消失，判定侧下一次读到的就是新数据。 */
    @Test
    fun loadingReplacesTheSnapshotImmediately() {
        val model = learned(qwerty, taps = 400)
        assertTrue(kotlin.math.abs(model.snapshot.offsetX(pos('a'))) > 0.1f)

        model.load(TapOffsetData.empty(26, qwerty))
        assertEquals(0f, model.snapshot.offsetX(pos('a')), 0f)
        assertEquals(0f, model.snapshot.keyboardX, 0f)
        assertEquals(0.0, model.samples(pos('a')), 0.0)
    }

    /** 装载把还没结算的样本一起丢掉：它们属于上一份数据，不能算到新数据头上。 */
    @Test
    fun loadingDropsPendingSamples() {
        val model = TapOffsetModel()
        TapOffsetStore.load(dir, qwerty, 26, model)
        model.record(pos('a'), 0.2f, 0f)
        model.load(TapOffsetData.empty(26, qwerty))
        model.flush()
        assertEquals(0.0, model.samples(pos('a')), 0.0)
        assertEquals(0f, model.snapshot.offsetX(pos('a')), 0f)
    }

    /**
     * 纠正次数跟着数据落盘：写进去再读回来原样恢复，装载不再把它清零。
     * 键盘收收放放（存盘、放掉内存、再读回来）就是这一条路。
     */
    @Test
    fun negativesSurviveTheRoundTrip() {
        val model = learned(qwerty)
        repeat(3) { model.recordNegative(pos('g'), -0.4f, 0.2f) }
        model.flush()
        assertEquals(3L, model.negatives)
        assertTrue(TapOffsetStore.save(dir, model))
        // 这两行写着这两个数，都在 global 之前。
        assertTrue("negatives\t3" in sections().getValue(qwerty))

        val reloaded = loaded(qwerty)
        assertEquals(3L, reloaded.negatives)
        assertEquals(3L, reloaded.fieldSnapshot.negatives)
        assertTrue(reloaded.samples(pos('s')) > 100.0)
    }

    /**
     * 累计落点数跟着数据落盘：只增不减、不衰减，写进去再读回来一位不差，装载不把它清零。
     * 负样本走的是同一个入口，所以 300 次按下去加 3 次纠正就是 303。
     */
    @Test
    fun totalTapsSurvivesTheRoundTrip() {
        val model = learned(qwerty, taps = 300)
        repeat(3) { model.recordNegative(pos('g'), -0.4f, 0.2f) }
        model.flush()
        assertEquals(303L, model.totalTaps)
        assertTrue(TapOffsetStore.save(dir, model))
        val section = sections().getValue(qwerty).lines()
        // 两行计数挨着排在 global 之前：那一行必须是这一节的最后一行。
        assertEquals("global", section.last().substringBefore('\t'))
        assertEquals(listOf("negatives\t3", "total\t303"), section.dropLast(1).takeLast(2))

        val reloaded = loaded(qwerty)
        assertEquals(303L, reloaded.totalTaps)
        assertEquals(303L, reloaded.fieldSnapshot.totalTaps)
        assertTrue(reloaded.samples(pos('s')) > 100.0)
    }

    /**
     * 手写的第五版文件（有 negatives、没有 total）：整节读得进来、统计与纠正次数不丢，累计按 0 补；
     * 写盘时升到第六版：那一节按第六版重写（补上 total 行），不会落成「第六版文件里缺一行的节」。
     */
    @Test
    fun aVersionFiveFileLoadsWithZeroTotal() {
        file.writeText(
            listOf(
                "# personal_tap_offsets v5",
                "fingerprint\t$qwerty",
                "version\t5",
                "key\t0\t10\t-2.5\t1.25",
                "key\t1\t4\t0.5\t-0.75",
                "negatives\t3",
                "global\t14\t-2.0\t0.5",
            ).joinToString("\n", postfix = "\n"),
        )
        val model = TapOffsetModel().also { TapOffsetStore.load(dir, qwerty, 2, it) }
        assertEquals(2, model.slots)
        assertEquals(10.0, model.samples(0), 0.0)
        assertEquals(4.0, model.samples(1), 0.0)
        assertEquals(3L, model.negatives)
        assertEquals(0L, model.totalTaps)
        assertEquals(0L, model.fieldSnapshot.totalTaps)

        assertTrue(TapOffsetStore.save(dir, model))
        assertEquals(header, file.readLines().first())
        assertEquals(
            listOf(
                "fingerprint\t$qwerty",
                "version\t6",
                "key\t0\t10.0\t-2.5\t1.25",
                "key\t1\t4.0\t0.5\t-0.75",
                "negatives\t3",
                "total\t0",
                "global\t14.0\t-2.0\t0.5",
            ).joinToString("\n"),
            sections().getValue(qwerty),
        )
        val again = TapOffsetModel().also { TapOffsetStore.load(dir, qwerty, 2, it) }
        assertEquals(10.0, again.samples(0), 0.0)
        assertEquals(3L, again.negatives)
        assertEquals(0L, again.totalTaps)
    }

    /**
     * 手写的第四版文件（negatives 与 total 两行都没有）：整节读得进来、统计不丢，两个计数都按 0 补；
     * 它认的是六、五、四三个版本，所以头部与节内那两行都得对得上。写盘时一律升到第六版。
     */
    @Test
    fun aVersionFourFileLoadsWithZeroCounts() {
        file.writeText(
            listOf(
                "# personal_tap_offsets v4",
                "fingerprint\t$qwerty",
                "version\t4",
                "key\t0\t10\t-2.5\t1.25",
                "key\t1\t4\t0.5\t-0.75",
                "global\t14\t-2.0\t0.5",
            ).joinToString("\n", postfix = "\n"),
        )
        val model = TapOffsetModel().also { TapOffsetStore.load(dir, qwerty, 2, it) }
        assertEquals(2, model.slots)
        assertEquals(10.0, model.samples(0), 0.0)
        assertEquals(4.0, model.samples(1), 0.0)
        assertEquals(0L, model.negatives)
        assertEquals(0L, model.totalTaps)

        // 写盘时一律升到第六版：头部与那一节都重新写，再读回来一模一样。
        assertTrue(TapOffsetStore.save(dir, model))
        assertEquals(header, file.readLines().first())
        assertEquals(
            listOf(
                "fingerprint\t$qwerty",
                "version\t6",
                "key\t0\t10.0\t-2.5\t1.25",
                "key\t1\t4.0\t0.5\t-0.75",
                "negatives\t0",
                "total\t0",
                "global\t14.0\t-2.0\t0.5",
            ).joinToString("\n"),
            sections().getValue(qwerty),
        )
        val again = TapOffsetModel().also { TapOffsetStore.load(dir, qwerty, 2, it) }
        assertEquals(10.0, again.samples(0), 0.0)
        assertEquals(0L, again.negatives)
        assertEquals(0L, again.totalTaps)
    }
}
