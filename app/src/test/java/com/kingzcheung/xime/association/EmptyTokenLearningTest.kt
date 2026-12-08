package com.kingzcheung.xime.association

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * 空字条目：切分留下的边界记号（空串）以前被当成词写进学习文件，读取端一律要求每段一到两个字，
 * 于是一条空字就让整份学习数据读不出来，联想从此不可用。现在写入端不收，读回来时坏一条只丢一条。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EmptyTokenLearningTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val json get() = File(app.filesDir, "user_ngram_cache.json")
    private val snapshot get() = File(app.filesDir, UserNgramCache.SNAPSHOT_FILE_NAME)

    @Before fun clean() {
        json.delete()
        snapshot.delete()
        File(app.filesDir, "learning-profiles").deleteRecursively()
    }

    private fun row(tokens: List<String>, count: Int) =
        JSONObject().put("tokens", JSONArray(tokens)).put("count", count)

    /** 一份像坏掉的本机学习文件：好坏条目混在一起，坏的是三段里带了空字的那几条。 */
    private fun mixedFile(): Pair<String, PersonalLearningData> {
        val text = JSONObject()
            .put("format", "cyime-personal-learning").put("version", 1)
            .put("bigrams", JSONArray().apply {
                put(row(listOf("你", "好"), 3))
                put(row(listOf("", "吗"), 2))
                put(row(listOf("天", "气"), 1))
            })
            .put("trigrams", JSONArray().apply {
                put(row(listOf("你", "好", "吗"), 2))
                put(row(listOf("吗", "开", ""), 1))
                put(row(listOf("", "吗", "开"), 4))
            })
            .put("recentInputs", JSONArray().apply { put("好"); put(""); put("吗") })
            .put("profile", JSONObject().put("name", "").put("entries", JSONArray()))
            .put("phrases", JSONArray())
            .toString()
        val expected = PersonalLearningData(
            bigrams = listOf(LearnedSequence(listOf("你", "好"), 3), LearnedSequence(listOf("天", "气"), 1)),
            trigrams = listOf(LearnedSequence(listOf("你", "好", "吗"), 2)),
            recentInputs = listOf("好", "吗"),
        )
        return text to expected
    }

    private fun sample() = PersonalLearningData(
        bigrams = listOf(LearnedSequence(listOf("你", "好"), 3), LearnedSequence(listOf("天", "气"), 1)),
        trigrams = listOf(LearnedSequence(listOf("你", "好", "吗"), 2)),
        recentInputs = listOf("你", "好", "吗"),
        profileName = "我的方案",
        continuations = listOf(PersonalContinuation("你好", "吗", 4), PersonalContinuation("今天", "天气", 2)),
    )

    private fun read(): PersonalLearningData {
        val cache = UserNgramCache(app)
        runBlocking { cache.initialize() }
        return cache.snapshot()
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (condition()) return true; Thread.sleep(20) }
        return condition()
    }

    /** 按 [UserNgramCache] 记录的格式整份写出快照；[emptyToken] 时第一条二元组的第一个词是空串。 */
    private fun snapshotBytes(data: PersonalLearningData, emptyToken: Boolean): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(0x43594E47)  // 快照标识 "CYNG"
            out.writeInt(UserNgramCache.SNAPSHOT_VERSION)
            out.writeLong(json.lastModified())
            out.writeLong(json.length())
            out.writeInt(data.bigrams.size)
            out.writeInt(data.trigrams.size)
            out.writeInt(data.recentInputs.size)
            out.writeUTF(data.profileName)
            out.writeInt(data.continuations.size)
            out.writeBoolean(false)  // 没有单独的语料文件
            data.bigrams.forEachIndexed { rowIndex, learned ->
                learned.tokens.forEachIndexed { tokenIndex, token ->
                    out.writeUTF(if (emptyToken && rowIndex == 0 && tokenIndex == 0) "" else token)
                }
                out.writeInt(learned.count)
            }
            data.trigrams.forEach { learned ->
                learned.tokens.forEach { out.writeUTF(it) }
                out.writeInt(learned.count)
            }
            data.recentInputs.forEach { out.writeUTF(it) }
            data.continuations.forEach { out.writeUTF(it.context); out.writeUTF(it.text); out.writeInt(it.count) }
            out.writeInt(data.phrases.size)
            data.phrases.forEach { out.writeUTF(it.context); out.writeUTF(it.text); out.writeInt(it.count) }
            out.flush()
        }
        return bytes.toByteArray()
    }

    /** a. 本机学习文件里带空字：读入成功，只丢坏的那几条，其余条目与次数原样。 */
    @Test fun localFileDropsOnlyTheRowsWithEmptyTokens() {
        val (text, expected) = mixedFile()

        // 导入那套严格读取照旧整份拒绝，容错只给本机自己的文件。
        assertThrows(IllegalArgumentException::class.java) { PersonalLearningData.decode(text) }

        assertEquals(expected, PersonalLearningData.decode(text, storedLocally = true))
        val (read, skipped) = PersonalLearningData.decodeStored(text)
        assertEquals(expected, read)
        assertEquals("一条二元组、两条三元组、一条最近输入", 4, skipped)

        // 整条读取链路上也不再失败：联想索引照常建起来，坏条丢掉后照旧可用。
        json.writeText(text)
        val cache = UserNgramCache(app)
        runBlocking { cache.initialize() }
        assertEquals(expected, cache.snapshot())
    }

    /** b. 快照里带空字：快照是缓存，整份作废，改读学习文件并按它重建一份干净的快照。 */
    @Test fun snapshotWithAnEmptyTokenFallsBackAndIsRebuilt() {
        val expected = sample()
        json.writeText(expected.encode())
        val clean = snapshotBytes(expected, emptyToken = false)
        snapshot.writeBytes(snapshotBytes(expected, emptyToken = true))

        assertEquals(expected, read())

        assertArrayEquals("重建出来的应当就是干净的那份快照", clean, snapshot.readBytes())
    }

    /** c. 上文倒数第二个字是符号、这次上屏第二个字是符号：落在符号上的组合丢掉，干净的照记。 */
    @Test fun boundaryLearningNeverWritesAnEmptyToken() {
        val cache = UserNgramCache(app).apply { saveDelayMs = 600_000L }
        runBlocking { cache.initialize() }
        cache.recordBoundary(prefix = "你好@吗", committed = "开会")
        cache.recordBoundary(prefix = "你好", committed = "开@")

        val learned = cache.snapshot()
        val tokens = learned.bigrams.map { it.tokens } + learned.trigrams.map { it.tokens }
        assertTrue("不该有空串段：$tokens", tokens.all { row -> row.all { it.length in 1..2 } })
        assertEquals(listOf(LearnedSequence(listOf("吗", "开"), 1), LearnedSequence(listOf("好", "开"), 1)),
            learned.bigrams)
        assertEquals(listOf(LearnedSequence(listOf("吗", "开", "会"), 1), LearnedSequence(listOf("你", "好", "开"), 1)),
            learned.trigrams)

        // 写出去的整份文件也干净：导入那套严格校验能读回来，快照也重建得出来。
        cache.flush()
        assertTrue(waitFor(3_000) { json.isFile })
        assertEquals(learned, PersonalLearningData.decode(json.readText()))
        assertTrue("应当顺手重建了干净的快照", snapshot.isFile)
        assertFalse("快照里不该留下空字", snapshot.readBytes().isEmpty())
        assertEquals(learned, read())
    }
}
