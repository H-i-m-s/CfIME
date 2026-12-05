package com.kingzcheung.xime.clipboard

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 常用语存储：与剪贴板历史隔离，自己管 prefs 与图片目录。
 * 每个用例起一个新的存储实例，读的是本用例自己的 prefs 与 files 目录。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ClipboardFavoriteStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var store: ClipboardFavoriteStore

    private fun prefs() = context.getSharedPreferences("clipboard_favorites", Context.MODE_PRIVATE)
    private fun texts() = store.items.value.map { (it as ClipboardCard.Text).item.text }

    @Before fun setUp() {
        prefs().edit().clear().commit()
        File(context.filesDir, "clipboard_favorites").deleteRecursively()
        File(context.filesDir, "clipboard_images").deleteRecursively()
        store = ClipboardFavoriteStore(context)
    }

    /** 同文去重并移到最前：不产生第二条，id 也不变（是挪位置，不是重开一条）。 */
    @Test fun theSameTextIsMovedToTheFrontInsteadOfAddedTwice() {
        store.addText("地址")
        val firstId = (store.items.value.single() as ClipboardCard.Text).item.id
        store.addText("邮箱")
        store.addText("地址")

        assertEquals(listOf("地址", "邮箱"), texts())
        val moved = store.items.value.first() as ClipboardCard.Text
        assertEquals("同一条挪到最前", firstId, moved.item.id)
        assertTrue("文本 id 为负数", moved.item.id < 0L)
        assertTrue("另一条的 id 也是负数", (store.items.value[1] as ClipboardCard.Text).item.id < 0L)
    }

    /** 改文本撞上另一条已收藏内容：合并成一条，被合并那条的固定状态留给合并后的。 */
    @Test fun editingIntoAnotherEntryKeepsItsPin() {
        store.addText("甲")
        store.addText("乙")
        val entries = store.items.value.filterIsInstance<ClipboardCard.Text>()
        val editing = entries.single { it.item.text == "甲" }
        val duplicate = entries.single { it.item.text == "乙" }
        store.setPinnedKeys(setOf(duplicate.key))

        assertTrue(store.updateText(editing.item.id, "乙"))

        assertEquals(listOf("乙"), texts())
        assertEquals("只剩编辑的那一条", "text:${editing.item.id}", store.items.value.single().key)
        assertEquals("固定跟着合并后的那一条", setOf("text:${editing.item.id}"), store.pinnedKeys.value)
    }

    /** 移除图片只删自己目录下的文件；历史目录里的原文件不动。 */
    @Test fun removingAnImageDeletesOnlyItsOwnCopy() {
        val historyDir = File(context.filesDir, "clipboard_images").apply { mkdirs() }
        val historyFile = File(historyDir, "hist.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        store.addImage(
            ClipboardImage(uri = Uri.fromFile(historyFile).toString(), mimeType = "image/jpeg", timestamp = 1L)
        )

        val card = store.items.value.single() as ClipboardCard.Image
        val favoriteFile = File(Uri.parse(card.item.uri).path!!)
        assertEquals("复制进常用语自己的目录", "clipboard_favorites", favoriteFile.parentFile?.name)
        assertTrue("图片已复制过去", favoriteFile.isFile)
        assertTrue("历史的原文件还在", historyFile.isFile)

        store.removeCards(listOf(card))

        assertTrue(store.items.value.isEmpty())
        assertFalse("自己目录里的副本删掉了", favoriteFile.exists())
        assertTrue("历史的原文件没动", historyFile.isFile)
    }

    /** 固定集合写入时与有效键取交集，删掉的条目固定自动消失。 */
    @Test fun pinsAreHeldToTheKeysThatStillExist() {
        store.addText("一")
        store.addText("二")
        val keys = store.items.value.map { it.key }.toSet()

        store.setPinnedKeys(keys + "text:-999")
        assertEquals("不存在的键留不下来", keys, store.pinnedKeys.value)

        val removed = store.items.value.first()
        store.removeCards(listOf(removed))
        assertEquals("删掉的条目固定跟着消失", keys - removed.key, store.pinnedKeys.value)
    }

    /** 排序只调整参与键的相对槽位，没参与的条目保持原位。 */
    @Test fun reorderingOnlyMovesTheKeysItWasGiven() {
        listOf("a", "b", "c", "d").forEach { store.addText(it) }
        assertEquals(listOf("d", "c", "b", "a"), texts())
        val keys = store.items.value.map { it.key }

        store.reorder(listOf(keys[2], keys[0]))

        assertEquals("b 与 d 互换，c、a 不动", listOf("b", "c", "d", "a"), texts())
    }

    /** 坏的 JSON 不抛异常，当作空列表；之后还能正常使用。 */
    @Test fun badStoredJsonLoadsAsEmpty() {
        prefs().edit().putString("items_json", "{这不是 JSON").putStringSet("pinned_keys", setOf("text:-1")).commit()

        val reopened = ClipboardFavoriteStore(context)

        assertTrue(reopened.items.value.isEmpty())
        assertTrue(reopened.pinnedKeys.value.isEmpty())
        assertTrue(reopened.addText("新的"))
        assertEquals(listOf("新的"), reopened.items.value.map { (it as ClipboardCard.Text).item.text })
    }
}
