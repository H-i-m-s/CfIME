package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.speech.SpeechModelCatalog
import com.kingzcheung.xime.speech.SpeechPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 4 批第 16、17、18 条在设置页上的入口与文案：
 * - 「锁屏与长时间后保持连续语音」「整句定稿」各有一条搜索入口；
 * - FireRedASR2 回到「语音包」搜索词，语音页列得出来、有名字、体积说明和下载说明。
 */
class SpeechBatch4SettingsTest {
    @Test
    fun `unlimited pill resume toggle is searchable`() {
        val entry = SettingsSearchIndex.single { it.title == "锁屏与长时间后保持连续语音" }
        assertEquals(SettingsRoutes.SpeechToText, entry.target)
        assertEquals("语音输入", entry.section)
        assertEquals("锁屏与长时间后保持连续语音", searchSettings("锁屏 连续语音").first().title)
    }

    @Test
    fun `whole sentence toggle is searchable`() {
        val entry = SettingsSearchIndex.single { it.title == "整句定稿" }
        assertEquals(SettingsRoutes.SpeechToText, entry.target)
        assertEquals("中文语音", entry.section)
        assertEquals("整句定稿", searchSettings("整句定稿").first().title)
    }

    @Test
    fun `fireRedASR2 keywords lead to voice packs`() {
        val entry = SettingsSearchIndex.single { it.title == "语音包" }
        for (word in listOf("FireRedASR2", "FireRed", "方言", "四川话")) {
            assertTrue(word, word in entry.keywords)
        }
        assertTrue(searchSettings("FireRedASR2").any { it.title == "语音包" })
    }

    @Test
    fun `fireRedASR2 is listed named described and downloadable in speech settings`() {
        val id = SpeechModelCatalog.FIRERED_ASR2
        assertTrue(id in speechPacks(InputLanguage.CHINESE))
        assertTrue(id in speechPacks(InputLanguage.ENGLISH))
        assertTrue(id !in speechPacks(InputLanguage.JAPANESE))
        assertEquals("方言增强", speechPackName(id))
        assertTrue(speechModelFacts(id).endsWith("740 MB"))
        // 内置模型清单里有它，语音页的下载按钮（ModelManager.getModel）才能取到并开始下载。
        assertTrue(SpeechModelCatalog.models.any { it.id == id })
        // 选中它、还没下载：现在怎么认的说明写清是 FireRedASR2 方言识别。
        val summary = speechPlanSummary(InputLanguage.CHINESE,
            SpeechPlan(draft = null, steps = listOf(SpeechPlan.Step("firered", fuse = false)), expectedCer = Double.NaN),
            ready = setOf(id))
        assertTrue(summary, summary.contains("FireRedASR2"))
        assertTrue(summary, summary.contains("方言"))
    }
}
