package com.kingzcheung.xime.model

import android.content.Context
import android.content.SharedPreferences
import com.kingzcheung.xime.settings.MarketVersionStore
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * 整句模型几档共用一套运行文件（rime/t9_ngram.lm + t9_rerank.vocab + t9_rerank.onnx），同一时间只有一档生效：
 * 换档只发布新档的运行文件，其他档留在仓库 models/<id>/ 的下载不删；正在生效的档和轻量版最后一档不给删；
 * 删未生效档只清仓库目录，不碰 rime/；未启用档的自动更新只换仓库、不切生效档。
 */
class NgramMultiTierSwitchTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var root: File
    private lateinit var context: Context

    private val sharedVocab = "shared vocab"

    private class Stores(private val root: File) {
        private val preferences = mutableMapOf<String, SharedPreferences>()
        fun context(): Context = mock<Context>().also { context ->
            whenever(context.filesDir).thenReturn(root)
            whenever(context.applicationContext).thenReturn(context)
            whenever(context.getSharedPreferences(any(), any())).thenAnswer { call ->
                preferences.getOrPut(call.getArgument(0)) {
                    val values = mutableMapOf<String, Any>()
                    mock<SharedPreferences>().also { prefs ->
                        whenever(prefs.getString(any(), anyOrNull())).thenAnswer { values[it.getArgument<String>(0)] ?: it.getArgument<String?>(1) }
                        whenever(prefs.getBoolean(any(), any())).thenAnswer { values[it.getArgument<String>(0)] ?: it.getArgument<Boolean>(1) }
                        whenever(prefs.edit()).thenAnswer {
                            val pending = mutableMapOf<String, Any?>()
                            val editor = mock<SharedPreferences.Editor>()
                            fun change(call: org.mockito.invocation.InvocationOnMock): SharedPreferences.Editor {
                                pending[call.getArgument(0)] = call.getArgument(1)
                                return editor
                            }
                            whenever(editor.putString(any(), anyOrNull())).thenAnswer(::change)
                            whenever(editor.putBoolean(any(), any())).thenAnswer(::change)
                            whenever(editor.remove(any())).thenAnswer { pending[it.getArgument(0)] = null; editor }
                            fun save() { pending.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value } }
                            whenever(editor.commit()).thenAnswer { save(); true }
                            doAnswer { save(); null }.whenever(editor).apply()
                            editor
                        }
                    }
                }
            }
        }
    }

    @Before fun setUp() {
        root = temporary.newFolder()
        context = Stores(root).context()
    }

    /** 注入的临时模型目录只在本用例有效：用内置已有的版本写一份目录，让模型清单回到内置状态。 */
    @After fun restoreCatalog() {
        val known = BuiltinModelCatalog.models.first { it.id == "ochwpro" }.versions.first()
        File(root, "remote_models_index.yaml").writeText(
            """
            models:
              - id: ochwpro
                name: 手写模型
                category: handwriting
                versions:
                  - version: ${known.version}
                    files:
                      - name: ochwpro.onnx
                        url: "https://example.com/ochwpro.onnx"
                        sha256: "${hash("placeholder")}"
                        sizeBytes: 1
            """.trimIndent()
        )
        ModelManager.loadCachedRemote(context)
        // 版本号与内置一致才会被 merge 过滤掉，清单回到内置状态，不污染同进程的其他测试。
        assertEquals(
            BuiltinModelCatalog.models.map { it.id to it.versions.map { version -> version.version } },
            ModelManager.getAllModels().map { it.id to it.versions.map { version -> version.version } },
        )
    }

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    /** 仓库里的文件大小与哈希都是真实内置档造不出来的：用一份临时版本代替，字段与下载校验要求一致。 */
    private fun fixtureVersion(lm: String, onnx: String) = ModelVersion(FIXTURE, files = listOf(
        ModelFile("t9_ngram.lm", "https://example.com/t9_ngram.lm", hash(lm), lm.length.toLong()),
        ModelFile("t9_rerank.vocab", "https://example.com/t9_rerank.vocab", hash(sharedVocab), sharedVocab.length.toLong()),
        ModelFile("t9_rerank.onnx", "https://example.com/t9_rerank.onnx", hash(onnx), onnx.length.toLong()),
    ))

    private fun fixtureModel(id: String, lm: String, onnx: String) =
        ModelInfo(id, id, "", ModelCategory.CANDIDATE, versions = listOf(fixtureVersion(lm, onnx)))

    /** 把一档的文件放进它的仓库目录 models/<id>/。 */
    private fun storeFiles(id: String, lm: String, onnx: String) {
        val dir = ModelStorage.getModelDir(context, id).apply { mkdirs() }
        File(dir, "t9_ngram.lm").writeText(lm)
        File(dir, "t9_rerank.vocab").writeText(sharedVocab)
        File(dir, "t9_rerank.onnx").writeText(onnx)
    }

    private fun runtime(name: String) = File(File(context.filesDir, "rime"), name)

    /** 写一份临时网上目录并加载，让模型清单里的整句各档认出 [FIXTURE] 版本。 */
    private fun injectCatalog(vararg entries: String) {
        File(root, "remote_models_index.yaml").writeText("models:\n" + entries.joinToString("\n") { entry ->
            entry.trimIndent().lineSequence().joinToString("\n") { "  $it" }
        })
        ModelManager.loadCachedRemote(context)
    }

    private fun indexEntry(id: String, lm: String, onnx: String) = """
        - id: $id
          name: $id
          category: candidate
          versions:
            - version: $FIXTURE
              files:
                - name: t9_ngram.lm
                  url: "https://example.com/$id.lm"
                  sha256: "${hash(lm)}"
                  sizeBytes: ${lm.length}
                - name: t9_rerank.vocab
                  url: "https://example.com/$id.vocab"
                  sha256: "${hash(sharedVocab)}"
                  sizeBytes: ${sharedVocab.length}
                - name: t9_rerank.onnx
                  url: "https://example.com/$id.onnx"
                  sha256: "${hash(onnx)}"
                  sizeBytes: ${onnx.length}
    """.trimIndent()

    @Test fun switchingTiersKeepsTheOtherDownloadInItsRepository() {
        injectCatalog(
            indexEntry(CandidateModelCatalog.NGRAM, "full model", "full onnx"),
            indexEntry(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx"),
        )
        val full = fixtureModel(CandidateModelCatalog.NGRAM, "full model", "full onnx")
        val small = fixtureModel(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx")
        storeFiles(full.id, "full model", "full onnx")
        storeFiles(small.id, "small model", "small onnx")

        CandidateModelAssets.installDownloaded(context, full, full.versions.single(), replaceUnknown = true)
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM))
        assertFalse(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM_SMALL))

        CandidateModelAssets.installDownloaded(context, small, small.versions.single(), replaceUnknown = true)
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM_SMALL))
        assertFalse(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM))

        // 换档只发布运行文件：旧档在仓库里的文件一份不少，切回来还认得
        val fullDir = ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM)
        assertEquals("full model", File(fullDir, "t9_ngram.lm").readText())
        assertEquals(sharedVocab, File(fullDir, "t9_rerank.vocab").readText())
        assertEquals("full onnx", File(fullDir, "t9_rerank.onnx").readText())
        assertEquals(full.versions.single(), ModelManager.storedModelVersion(context, full))
        assertEquals("small model", runtime("t9_ngram.lm").readText())
        assertEquals("small onnx", runtime("t9_rerank.onnx").readText())
    }

    @Test fun storedVersionCountsADisabledTierWhileInstalledVersionDoesNot() {
        val full = fixtureModel(CandidateModelCatalog.NGRAM, "full model", "full onnx")
        storeFiles(full.id, "full model", "full onnx")
        CandidateModelAssets.setDisabled(context, full.id, true)

        assertEquals(full.versions.single(), ModelManager.storedModelVersion(context, full))
        assertNull(ModelManager.installedVersionOf(context, full))
        assertFalse(ModelManager.isModelDownloaded(context, full))
        assertFalse(ModelManager.isNgramActive(context, full.id))
    }

    @Test fun storedVersionOfOtherModelsStillFollowsTheInstalledRule() {
        val other = fixtureModel("candidate-other-${System.nanoTime()}", "other model", "other onnx")
        storeFiles(other.id, "other model", "other onnx")
        // 非整句模型仍按原规则：运行目录里没有就是没装（仓库里有也算没装）
        assertNull(ModelManager.storedModelVersion(context, other))
    }

    @Test fun sentenceTierDeleteRules() {
        // 正在使用的那一档任何版本下都不给删
        assertTrue(SentenceModelGuarantee.blocksDelete(keepsTier = true, active = true, otherStored = true))
        assertTrue(SentenceModelGuarantee.blocksDelete(keepsTier = false, active = true, otherStored = false))
        // 轻量版只剩这一档时不给删（即使它没在生效）
        assertTrue(SentenceModelGuarantee.blocksDelete(keepsTier = true, active = false, otherStored = false))
        // 未生效、还有别的档留在仓库里：可以删
        assertFalse(SentenceModelGuarantee.blocksDelete(keepsTier = true, active = false, otherStored = true))
        // 完整版只剩未生效的一档：可以删
        assertFalse(SentenceModelGuarantee.blocksDelete(keepsTier = false, active = false, otherStored = false))
    }

    @Test fun activeTierIsBlockedAndCanBeDeletedOnceAnotherTierTakesOver() {
        injectCatalog(
            indexEntry(CandidateModelCatalog.NGRAM, "full model", "full onnx"),
            indexEntry(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx"),
        )
        val full = fixtureModel(CandidateModelCatalog.NGRAM, "full model", "full onnx")
        val small = fixtureModel(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx")
        storeFiles(full.id, "full model", "full onnx")
        storeFiles(small.id, "small model", "small onnx")

        CandidateModelAssets.installDownloaded(context, full, full.versions.single(), replaceUnknown = true)
        assertTrue(SentenceModelGuarantee.blocksDelete(context, CandidateModelCatalog.NGRAM))
        assertFalse(ModelManager.deleteModel(context, ModelManager.getModel(CandidateModelCatalog.NGRAM)!!))
        assertTrue(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM).exists())

        CandidateModelAssets.installDownloaded(context, small, small.versions.single(), replaceUnknown = true)
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM_SMALL))
        assertFalse(SentenceModelGuarantee.blocksDelete(context, CandidateModelCatalog.NGRAM))
        assertTrue(ModelManager.deleteModel(context, ModelManager.getModel(CandidateModelCatalog.NGRAM)!!))

        // 未生效档删掉后，rime/ 下正在生效档的 lm 与共享的 vocab/onnx 都还在
        assertFalse(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM).exists())
        assertEquals("small model", runtime("t9_ngram.lm").readText())
        assertEquals(sharedVocab, runtime("t9_rerank.vocab").readText())
        assertEquals("small onnx", runtime("t9_rerank.onnx").readText())
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM_SMALL))
        assertNull(MarketVersionStore.getModelVersion(context, CandidateModelCatalog.NGRAM))
        // 正在生效的最后一档删不掉
        assertFalse(ModelManager.deleteModel(context, ModelManager.getModel(CandidateModelCatalog.NGRAM_SMALL)!!))
        assertTrue(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM_SMALL).exists())
    }

    @Test fun installingOneTierDisablesEveryOtherTierLeftEnabled() {
        injectCatalog(
            indexEntry(CandidateModelCatalog.NGRAM, "full model", "full onnx"),
            indexEntry(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx"),
        )
        val full = fixtureModel(CandidateModelCatalog.NGRAM, "full model", "full onnx")
        storeFiles(full.id, "full model", "full onnx")
        storeFiles(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx")
        // 脏状态：别的档还留着 disabled=false（共享的 vocab/onnx 内容相同，不会经过 owner 识别）。
        CandidateModelAssets.setDisabled(context, CandidateModelCatalog.NGRAM_SMALL, false)
        CandidateModelAssets.setDisabled(context, CandidateModelCatalog.NGRAM_LITE, false)

        CandidateModelAssets.installDownloaded(context, full, full.versions.single(), replaceUnknown = true)

        assertFalse(CandidateModelAssets.isDisabled(context, CandidateModelCatalog.NGRAM))
        assertTrue(CandidateModelAssets.isDisabled(context, CandidateModelCatalog.NGRAM_SMALL))
        assertTrue(CandidateModelAssets.isDisabled(context, CandidateModelCatalog.NGRAM_LITE))
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM))
        assertFalse(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM_SMALL))
    }

    @Test fun aTierShippedOnlyInRuntimeCountsAsActiveAndCannotBeDeleted() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, "full model", "full onnx"))
        // 完整版安装包自带档：三份文件在 rime/ 里是普通文件（不是仓库硬链接），models/<id>/ 没有目录
        val runtime = File(context.filesDir, "rime").apply { mkdirs() }
        File(runtime, "t9_ngram.lm").writeText("full model")
        File(runtime, "t9_rerank.vocab").writeText(sharedVocab)
        File(runtime, "t9_rerank.onnx").writeText("full onnx")
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM))
        assertNull(ModelManager.storedModelVersion(context, ModelManager.getModel(CandidateModelCatalog.NGRAM)!!))
        assertTrue(SentenceModelGuarantee.blocksDelete(context, CandidateModelCatalog.NGRAM))
        assertFalse(ModelManager.deleteModel(context, ModelManager.getModel(CandidateModelCatalog.NGRAM)!!))
        assertEquals("full model", File(runtime, "t9_ngram.lm").readText())
        assertFalse(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM).exists())
    }

    @Test fun deletingATierWithoutAStoredDownloadIsNotReportedAsDeleted() {
        assertFalse(ModelManager.deleteModel(context, ModelManager.getModel(CandidateModelCatalog.NGRAM_SMALL)!!))
        assertFalse(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM_SMALL).exists())
        assertFalse(CandidateModelAssets.isDisabled(context, CandidateModelCatalog.NGRAM_SMALL))
    }

    @Test fun liteEditionKeepsTheOnlyStoredTierEvenWhenItIsNotActive() {
        assumeTrue("仅轻量版（单测默认配置不带内置模型）", SentenceModelGuarantee.required())
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM_LITE, "lite model", "lite onnx"))
        storeFiles(CandidateModelCatalog.NGRAM_LITE, "lite model", "lite onnx")
        // rime/ 里是用户自己的同名文件（不是仓库那份的硬链接）：这一档没在生效
        File(File(context.filesDir, "rime").apply { mkdirs() }, "t9_ngram.lm").writeText("my own model")
        assertFalse(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM_LITE))
        assertTrue(SentenceModelGuarantee.blocksDelete(context, CandidateModelCatalog.NGRAM_LITE))
        assertFalse(ModelManager.deleteModel(context, ModelManager.getModel(CandidateModelCatalog.NGRAM_LITE)!!))
        assertTrue(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM_LITE).exists())
        assertEquals("my own model", runtime("t9_ngram.lm").readText())
    }

    @Test fun aTierStoredInTheRepositoryCountsAsPresentBeforeItIsPublished() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM_LITE, "lite model", "lite onnx"))
        storeFiles(CandidateModelCatalog.NGRAM_LITE, "lite model", "lite onnx")
        assertFalse(runtime("t9_ngram.lm").isFile)
        assertTrue(SentenceModelGuarantee.hasTier(context))
        assertFalse(CandidateModelAssets.isDisabled(context, CandidateModelCatalog.NGRAM_LITE))
        assertTrue(ModelManager.storedModelVersion(context, ModelManager.getModel(CandidateModelCatalog.NGRAM_LITE)!!) != null)
    }

    /** 未启用档的更新（activate=false）：只确认仓库文件、写版本记录，正在生效档的运行文件与生效状态都不变。 */
    @Test fun updatingAnInactiveTierOnlyRecordsTheVersionAndLeavesRuntimeAlone() = runBlocking {
        injectCatalog(
            indexEntry(CandidateModelCatalog.NGRAM, "full model", "full onnx"),
            indexEntry(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx"),
        )
        val full = fixtureModel(CandidateModelCatalog.NGRAM, "full model", "full onnx")
        val small = fixtureModel(CandidateModelCatalog.NGRAM_SMALL, "small model", "small onnx")
        storeFiles(full.id, "full model", "full onnx")
        storeFiles(small.id, "small model", "small onnx")
        CandidateModelAssets.installDownloaded(context, full, full.versions.single(), replaceUnknown = true)
        CandidateModelAssets.setDisabled(context, CandidateModelCatalog.NGRAM_SMALL, true)

        val states = mutableListOf<ModelDownloadState>()
        ModelManager.downloadModel(context, small, states::add, activate = false)

        assertEquals(ModelDownloadState.Complete, states.last())
        assertEquals(FIXTURE, MarketVersionStore.getModelVersion(context, CandidateModelCatalog.NGRAM_SMALL))
        assertEquals("small model", File(ModelStorage.getModelDir(context, CandidateModelCatalog.NGRAM_SMALL), "t9_ngram.lm").readText())
        // 运行位置与正在生效的档都没动
        assertEquals("full model", runtime("t9_ngram.lm").readText())
        assertEquals(sharedVocab, runtime("t9_rerank.vocab").readText())
        assertEquals("full onnx", runtime("t9_rerank.onnx").readText())
        assertTrue(ModelManager.isNgramActive(context, CandidateModelCatalog.NGRAM))
        assertTrue(CandidateModelAssets.isDisabled(context, CandidateModelCatalog.NGRAM_SMALL))
    }

    private companion object {
        const val FIXTURE = "fixture"
    }
}
