package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.model.ModelCategory
import com.kingzcheung.xime.model.ModelInfo
import com.kingzcheung.xime.model.ModelVersion
import com.kingzcheung.xime.viewmodel.ModelItemState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 整句档在模型列表、详情页删改入口的纯规则：卡片三态、默认选中版本与删除确认框说明。 */
class NgramTierUiRulesTest {
    private fun tier() = CandidateModelCatalog.models.first { it.id == CandidateModelCatalog.NGRAM }

    private fun modelWithVersions(vararg versions: String) = ModelInfo(
        id = CandidateModelCatalog.NGRAM,
        name = "整句模型",
        description = "",
        category = ModelCategory.CANDIDATE,
        versions = versions.map { ModelVersion(version = it) },
    )

    /** 详情页版本卡三态：只有正在生效的那一张高亮带勾，并存的另一版已下载但不高亮不带勾。 */
    @Test fun onlyActiveVersionCardIsHighlightedWhileOtherStoredVersionsAreDownloaded() {
        val model = modelWithVersions("a", "b", "c")
        val item = ModelItemState(model = model, isDownloaded = true, ngramActive = true,
            storedVersion = "a", storedVersions = listOf("a", "b"), activeVersion = "a")
        assertEquals(NgramVersionCardState.ACTIVE, ngramVersionCardState(item, "a"))
        assertEquals(NgramVersionCardState.DOWNLOADED, ngramVersionCardState(item, "b"))
        assertEquals(NgramVersionCardState.NOT_DOWNLOADED, ngramVersionCardState(item, "c"))

        // 切到 b 后两版状态互换：a 变成已下载不高亮，b 才是使用中
        val switched = item.copy(activeVersion = "b", storedVersion = "b")
        assertEquals(NgramVersionCardState.DOWNLOADED, ngramVersionCardState(switched, "a"))
        assertEquals(NgramVersionCardState.ACTIVE, ngramVersionCardState(switched, "b"))
        assertEquals(NgramVersionCardState.NOT_DOWNLOADED, ngramVersionCardState(switched, "c"))

        // 这一档没在生效时，已下载的两版都只是 DOWNLOADED，没有高亮卡
        val inactive = item.copy(ngramActive = false, activeVersion = null)
        assertEquals(NgramVersionCardState.DOWNLOADED, ngramVersionCardState(inactive, "a"))
        assertEquals(NgramVersionCardState.DOWNLOADED, ngramVersionCardState(inactive, "b"))
    }

    /** 并存两版时删掉未生效的那版不受整档轻量保底误伤；只剩一版且被整档保底拦时才不给删。 */
    @Test fun deletingOneOfTwoStoredVersionsIsNotBlockedByTierGuarantee() {
        val model = modelWithVersions("r7pro", "r6pro")
        // 轻量版下整档 blocksDelete 为 true（只看其他档位），但本档还有生效版 r7pro 留在仓库
        val both = ModelItemState(model = model, isDownloaded = true, ngramActive = true,
            ngramDeleteBlocked = true, storedVersion = "r7pro", storedVersions = listOf("r7pro", "r6pro"),
            activeVersion = "r7pro")
        assertTrue(!ngramVersionDeleteBlocked(both, "r6pro"))
        // 切到 r6pro 后删 r7pro 同理可删
        val flipped = both.copy(storedVersion = "r6pro", activeVersion = "r6pro")
        assertTrue(!ngramVersionDeleteBlocked(flipped, "r7pro"))

        // 本档未生效且只剩一版：整档保底拦截时才显示须留一档；完整版（不拦截）仍可删
        val lastOnly = both.copy(ngramActive = false, activeVersion = null, storedVersions = listOf("r6pro"))
        assertTrue(ngramVersionDeleteBlocked(lastOnly, "r6pro"))
        assertTrue(!ngramVersionDeleteBlocked(lastOnly.copy(ngramDeleteBlocked = false), "r6pro"))
    }

    /** 识别不出具体生效版本时回退到仓库默认版本；只在 rime/ 生效的内置档（仓库为空）也判为使用中。 */
    @Test fun activeVersionFallsBackToStoredVersionWhenUnidentified() {
        val model = modelWithVersions("a", "b")
        val item = ModelItemState(model = model, isDownloaded = true, ngramActive = true,
            storedVersion = "a", storedVersions = listOf("a"), activeVersion = null)
        assertEquals(NgramVersionCardState.ACTIVE, ngramVersionCardState(item, "a"))

        val builtin = ModelItemState(model = model, isDownloaded = true, ngramActive = true,
            storedVersion = null, storedVersions = emptyList(), activeVersion = "a")
        assertEquals(NgramVersionCardState.ACTIVE, ngramVersionCardState(builtin, "a"))
        assertEquals(NgramVersionCardState.NOT_DOWNLOADED, ngramVersionCardState(builtin, "b"))
    }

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

    /** 并存多版时默认选中跟随正在生效的那一版（installedVersion 优先于仓库默认与列表第一个）。 */
    @Test fun shownVersionPrefersTheActiveVersionAmongStoredOnes() {
        val model = tier()
        val versions = model.downloadableVersions
        val active = versions.last()
        val item = ModelItemState(model = model, isDownloaded = true, ngramActive = true,
            installedVersion = active.version, storedVersion = versions.first().version,
            storedVersions = versions.map { it.version }, activeVersion = active.version)
        assertEquals(active.version, shownModelVersion(item))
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

    /** 详情页删某个子版本的确认框：说清楚只删这一版，其他已下载版本与正在使用的版本不动。 */
    @Test fun versionDeleteBodySaysOnlyThatOneVersionIsRemoved() {
        val body = ngramVersionDeleteBody("v10d-r6pro")
        assertTrue(body, "v10d-r6pro" in body)
        assertTrue(body, "只删除这一版" in body)
        assertTrue(body, "其他已下载版本" in body)
        assertTrue(body, "正在使用" in body)
    }
}
