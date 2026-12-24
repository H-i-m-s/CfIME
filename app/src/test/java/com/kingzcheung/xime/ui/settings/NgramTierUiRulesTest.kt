package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.viewmodel.ModelItemState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 整句档在模型列表、详情页删改入口的纯规则：默认选中版本与删除确认框说明。 */
class NgramTierUiRulesTest {
    private fun tier() = CandidateModelCatalog.models.first { it.id == CandidateModelCatalog.NGRAM }

    /** 整句档默认选中的是仓库里实际下载的那一版，不是列表第一个；没下载时才是列表第一个。 */
    @Test fun shownVersionPrefersTheStoredTierVersion() {
        val model = tier()
        val versions = model.downloadableVersions
        val stored = versions.last()
        assertNotEquals("列表应有多档可下载", versions.first().version, stored.version)
        val downloaded = ModelItemState(model = model, isDownloaded = true,
            installedVersion = stored.version, storedVersion = stored.version)
        assertEquals(stored.version, shownModelVersion(downloaded))
        val notDownloaded = ModelItemState(model = model)
        assertEquals(versions.first().version, shownModelVersion(notDownloaded))
    }

    /** 删除整句档的确认框多一句说明：只删这一档仓库文件，正在使用的那一档不提供删除；其他模型不多说。 */
    @Test fun deleteNoteOnlyForSentenceTiers() {
        for (id in CandidateModelCatalog.NGRAM_TIERS) {
            val note = ngramDeleteNote(id)
            assertTrue(id, note != null && "正在使用" in note && "只删除这一档" in note)
        }
        assertNull(ngramDeleteNote(CandidateModelCatalog.GRAMMAR))
        assertNull(ngramDeleteNote("ochwpro"))
    }
}
