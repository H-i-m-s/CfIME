package com.kingzcheung.xime.settings

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CellDictionaryNamingTest {
    @get:Rule val temp = TemporaryFolder()
    private fun store() = CellDictionaryStore(temp.newFolder())

    @Test fun `display names drop control characters, trim and cap at 100 characters`() {
        assertEquals("外科词库", CellDictionaryStore.cleanDisplayName("  外科\n词库\t "))
        assertEquals("abc", CellDictionaryStore.cleanDisplayName("a\u0000b\u0007c"))
        assertEquals("本地词库", CellDictionaryStore.cleanDisplayName("\r\n本地词库\u0001"))
        assertEquals("", CellDictionaryStore.cleanDisplayName(" \t\n "))
        assertEquals("", CellDictionaryStore.cleanDisplayName(null))
        assertEquals(100, CellDictionaryStore.cleanDisplayName("字".repeat(150)).length)
    }

    @Test fun `default names come from file names without paths and extensions`() {
        assertEquals("外科", CellDictionaryStore.defaultNameFromFileName("外科.dict.yaml"))
        assertEquals("医学", CellDictionaryStore.defaultNameFromFileName("医学.scel"))
        assertEquals("a.b", CellDictionaryStore.defaultNameFromFileName("a.b.txt"))
        assertEquals("医学", CellDictionaryStore.defaultNameFromFileName("/storage/emulated/0/Download/医学.scel"))
        assertEquals("外科", CellDictionaryStore.defaultNameFromFileName("C:\\词库\\外科.dict.yaml"))
        assertEquals(".hidden", CellDictionaryStore.defaultNameFromFileName(".hidden"))
        assertEquals("外科", CellDictionaryStore.defaultNameFromFileName("  外\n科.scel "))
        assertEquals("本地词库", CellDictionaryStore.defaultNameFromFileName("   "))
        assertEquals("本地词库", CellDictionaryStore.defaultNameFromFileName(""))
    }

    @Test fun `folder import accepts known dictionary suffixes and rejects scheme yaml`() {
        for (name in listOf("词库.scel", "医学.TXT", "外科.dict.yaml", "词库.DICT.YAML",
            "cell.json", "打包.zip", "微软.dctx")) {
            assertTrue(name, CellDictionaryStore.isLikelyDictionaryFileName(name))
        }
        for (name in listOf("default.custom.yaml", "rime_ice.yaml", "图片.png", "说明.pdf", ".DS_Store", "词库")) {
            assertFalse(name, CellDictionaryStore.isLikelyDictionaryFileName(name))
        }
    }

    @Test fun `plain text import takes the given name and a repeat import only updates that name`() {
        val store = store()
        val bytes = "你好\tni hao\n世界\tshi jie\n".toByteArray()
        val first = store.installFile(bytes.inputStream(), customName = " 外\n科 ")
        assertEquals("外科", first.name)
        assertEquals(2, first.count)
        val again = store.installFile(bytes.inputStream(), customName = "新医学")
        assertEquals(first.id, again.id)
        assertEquals("新医学", again.name)
        assertEquals(listOf(again), store.read().installed)
        assertEquals("新医学", CellDictionaryStore(store.directory).read().installed.single().name)
        assertTrue(directoryHasNoTemp(store.directory))
    }

    @Test fun `plain text import without a name keeps the default local name`() {
        val store = store()
        val entry = store.installFile("你好\tni hao\n".byteInputStream())
        assertEquals("本地词库", entry.name)
        assertEquals(1, entry.count)
    }

    @Test fun `scel install with a name renames on repeat instead of duplicating`() {
        val store = store()
        val first = store.install(scelFixture(), customName = "搜狗词库")
        assertEquals("搜狗词库", first.name)
        store.select(first.id, true)
        val renamed = store.install(scelFixture(), customName = "改名后")
        assertEquals(first.id, renamed.id)
        assertEquals("改名后", renamed.name)
        assertEquals(listOf(renamed), store.read().installed)
        assertEquals(setOf(first.id), store.read().selected)
        assertTrue(store.dictionaryFile(first.id).isFile)
    }

    @Test fun `rename changes only the display name and keeps selection and applied state`() {
        val store = store()
        val entry = store.installFile("你好\tni hao\n世界\tshi jie\n".byteInputStream(), customName = "旧名")
        store.select(entry.id, true)
        store.markApplied(setOf(entry.id))
        val before = store.read()
        assertFalse(before.pending)
        val dictionary = store.dictionaryFile(entry.id).readBytes()
        val files = store.directory.listFiles().orEmpty().map { it.name }.sorted()

        val renamed = store.rename(entry.id, "新名字\n测试")
        assertEquals("新名字测试", renamed.name)
        val after = store.read()
        assertEquals(listOf(renamed), after.installed)
        assertEquals(before.selected, after.selected)
        assertEquals(before.applied, after.applied)
        assertEquals(before.reimportPending, after.reimportPending)
        assertFalse(after.pending)
        assertArrayEquals(dictionary, store.dictionaryFile(entry.id).readBytes())
        assertEquals(files, store.directory.listFiles().orEmpty().map { it.name }.sorted())

        val reopened = CellDictionaryStore(store.directory)
        assertEquals("新名字测试", reopened.read().installed.single().name)
        assertTrue(entry.id in reopened.read().selected)
        assertFalse(reopened.read().pending)
        assertTrue(directoryHasNoTemp(store.directory))

        assertThrows(IllegalArgumentException::class.java) { store.rename(entry.id, " \n\t ") }
        assertThrows(IllegalArgumentException::class.java) { store.rename("local_000000000000000000000000", "随便") }
        assertEquals(listOf(renamed), store.read().installed)
    }

    @Test fun `a plain file without usable lines fails and leaves installed dictionaries intact`() {
        val store = store()
        val existing = store.installFile("你好\tni hao\n".byteInputStream(), customName = "已有")
        val error = assertThrows(IllegalArgumentException::class.java) {
            store.installFile("12345\n\n".byteInputStream(), customName = "空词库")
        }
        assertTrue(error.message.orEmpty().contains("没有读到"))
        assertEquals(listOf(existing), store.read().installed)
        assertTrue(store.dictionaryFile(existing.id).isFile)
        assertEquals(listOf("cell_${existing.id}.dict.yaml"),
            store.directory.listFiles().orEmpty().map { it.name }.filter { it.startsWith("cell_") })
        assertTrue(directoryHasNoTemp(store.directory))
    }

    private fun directoryHasNoTemp(directory: File) =
        directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") || it.name.startsWith(".import-") }
}
