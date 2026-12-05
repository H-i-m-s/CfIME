package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 没填编码的短语那份旁挂文件：写进去再读回来一致，文件不存在当空表（见 [NoCodePhraseStore]）。 */
class NoCodePhraseStoreTest {
    @Test
    fun fileNameIsPickedUpByTheBackupRule() {
        // 备份按 custom_phrase 开头、.txt 结尾带上个人文件（BackupManager）。
        assertTrue(NoCodePhraseStore.FILE_NAME.startsWith("custom_phrase"))
        assertTrue(NoCodePhraseStore.FILE_NAME.endsWith(".txt"))
    }

    @Test
    fun writesAndReadsBackTheSamePhrases() {
        val file = File.createTempFile("custom_phrase_nocode", ".txt")
        try {
            val phrases = listOf("洪金宝", "重庆", PhraseLineBreaks.stored("发票抬头\n开票信息"))
            NoCodePhraseStore.write(file, phrases)
            assertEquals(phrases, NoCodePhraseStore.read(file))
            // 多行短语存成一行（U+2028），文件里不会把一条拆成两半。
            assertEquals(3, file.readText(Charsets.UTF_8).trim().lines().size)
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingFileReadsAsEmpty() {
        val file = File.createTempFile("custom_phrase_nocode_missing", ".txt")
        file.delete()
        assertEquals(emptyList<String>(), NoCodePhraseStore.read(file))
    }

    @Test
    fun blankAndCommentLinesAreNotPhrases() {
        val file = File.createTempFile("custom_phrase_nocode_junk", ".txt")
        try {
            file.writeText("\n洪金宝\n\n# 注释\n重庆\n\n", Charsets.UTF_8)
            assertEquals(listOf("洪金宝", "重庆"), NoCodePhraseStore.read(file))
        } finally {
            file.delete()
        }
    }
}
