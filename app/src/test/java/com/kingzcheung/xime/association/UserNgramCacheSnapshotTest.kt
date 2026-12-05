package com.kingzcheung.xime.association

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer

/** 学习数据的二进制快照：能对上就用它，任何一处不对都退回 JSON，并且按 JSON 重建。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UserNgramCacheSnapshotTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val json get() = File(app.filesDir, "user_ngram_cache.json")
    private val snapshot get() = File(app.filesDir, UserNgramCache.SNAPSHOT_FILE_NAME)

    @Before fun clean() {
        json.delete()
        snapshot.delete()
        File(app.filesDir, "learning-profiles").deleteRecursively()
        File(app.filesDir, "user_learning_before_import.json").delete()
    }

    /** 一份各字段都有内容的样本：两个二元组、一个三元组、三条最近输入、两条联想、一个方案名。 */
    private fun sample() = PersonalLearningData(
        bigrams = listOf(
            LearnedSequence(listOf("你", "好"), 3),
            LearnedSequence(listOf("天", "气"), 1),
        ),
        trigrams = listOf(LearnedSequence(listOf("你", "好", "吗"), 2)),
        recentInputs = listOf("你", "好", "吗"),
        profileName = "我的方案",
        continuations = listOf(
            PersonalContinuation("你好", "吗", 4),
            PersonalContinuation("今天", "天气", 2),
        ),
    )

    /** 像一次正常保存那样把样本写进学习文件（JSON + 语料文件 + 快照）。 */
    private fun save(data: PersonalLearningData) {
        val cache = UserNgramCache(app)
        runBlocking {
            cache.initialize()
            cache.importData(data)
        }
    }

    private fun read(): PersonalLearningData {
        val cache = UserNgramCache(app)
        runBlocking { cache.initialize() }
        return cache.snapshot()
    }

    /** 快照开头记下的 JSON 修改时间和长度。 */
    private fun header(): Pair<Long, Long> =
        DataInputStream(BufferedInputStream(snapshot.inputStream())).use { input ->
            input.readInt()
            input.readInt()
            input.readLong() to input.readLong()
        }

    private fun version(): Int = DataInputStream(snapshot.inputStream()).use { input ->
        input.readInt()
        input.readInt()
    }

    @Test fun snapshotRoundTripKeepsEveryField() {
        val expected = sample()
        save(expected)
        assertTrue("保存后应当有快照", snapshot.isFile)

        val restored = read()

        assertEquals(2, restored.bigrams.size)
        assertEquals(1, restored.trigrams.size)
        assertEquals(3, restored.recentInputs.size)
        assertEquals(2, restored.continuations.size)
        assertEquals(expected, restored)
    }

    @Test fun truncatedSnapshotFallsBackToTheLearningFile() {
        val expected = sample()
        save(expected)
        val whole = snapshot.readBytes()
        snapshot.writeBytes(whole.copyOf(whole.size / 2))
        assertEquals((whole.size / 2).toLong(), snapshot.length())

        assertEquals(expected, read())

        // 回退那一次按 JSON 把快照重建了。
        assertEquals(whole.size.toLong(), snapshot.length())
    }

    @Test fun unknownSnapshotVersionFallsBackToTheLearningFile() {
        val expected = sample()
        save(expected)
        val bytes = snapshot.readBytes()
        ByteBuffer.wrap(bytes).putInt(4, UserNgramCache.SNAPSHOT_VERSION + 1)
        snapshot.writeBytes(bytes)

        assertEquals(expected, read())

        // 重建出来的快照又写回了当前版本。
        assertEquals(UserNgramCache.SNAPSHOT_VERSION, version())
        assertEquals(bytes.size.toLong(), snapshot.length())
    }

    @Test fun staleSnapshotFallsBackToTheLearningFile() {
        val expected = sample()
        save(expected)
        val (recorded, _) = header()
        val touched = recorded - 5_000L
        assertTrue(json.setLastModified(touched))

        assertEquals(expected, read())

        // 重建的快照记下的是学习文件现在的修改时间。
        assertEquals(json.lastModified(), header().first)
    }

    @Test fun deletedSnapshotIsRebuiltFromTheLearningFile() {
        val expected = sample()
        save(expected)
        assertTrue(snapshot.delete())

        assertEquals(expected, read())
        assertTrue("删掉的快照应当重建", snapshot.isFile)
    }

    @Test fun firstReadWithoutAnySnapshotIsFineAndCreatesOne() {
        val expected = sample()
        json.writeText(expected.encode())
        assertFalse(snapshot.exists())

        assertEquals(expected, read())
        assertTrue("第一次读完应当生成快照", snapshot.isFile)
        assertEquals(expected, read())
    }
}
