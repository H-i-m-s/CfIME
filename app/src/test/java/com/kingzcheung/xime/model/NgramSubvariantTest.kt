package com.kingzcheung.xime.model

import android.content.Context
import android.content.SharedPreferences
import com.kingzcheung.xime.settings.MarketVersionStore
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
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
 * 同一档整句模型的并列子版本（如完整档的 dr5pro / r6pro，parallel = true）：
 * 各子版本分别落到 models/<id>/versions/<ver>/，下载后并存、切换不重下也不删另一方；
 * 共用的大文件（t9_ngram.lm、t9_rerank.vocab）去重成硬链接只占一份；
 * 只有普通版本线（parallel = false）升级换新时才清理旧版本；删某个子版本只删它自己的目录。
 */
class NgramSubvariantTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var root: File
    private lateinit var context: Context

    private val sharedVocab = "shared vocab"

    private data class Sub(val version: String, val lm: String, val onnx: String, val parallel: Boolean = false)

    private val parallelA = Sub("v-par-a", "shared lm", "onnxA1", parallel = true)
    private val parallelB = Sub("v-par-b", "shared lm", "onnxBB2", parallel = true)
    private val oldPlain = Sub("v-plain-old", "old lm", "old onnx")
    private val plain = Sub("v-plain-new", "new lm", "new onnx")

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
        assertEquals(
            BuiltinModelCatalog.models.map { it.id to it.versions.map { version -> version.version } },
            ModelManager.getAllModels().map { it.id to it.versions.map { version -> version.version } },
        )
    }

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun versionPath(id: String, version: String) = File(ModelStorage.getModelDir(context, id), "versions/$version")

    private fun writeVersion(dir: File, sub: Sub) {
        dir.mkdirs()
        File(dir, "t9_ngram.lm").writeText(sub.lm)
        File(dir, "t9_rerank.vocab").writeText(sharedVocab)
        File(dir, "t9_rerank.onnx").writeText(sub.onnx)
    }

    private fun runtime(name: String) = File(File(context.filesDir, "rime"), name)

    private fun injectCatalog(vararg entries: String) {
        File(root, "remote_models_index.yaml").writeText("models:\n" + entries.joinToString("\n") { entry ->
            entry.trimIndent().lineSequence().joinToString("\n") { "  $it" }
        })
        ModelManager.loadCachedRemote(context)
    }

    private fun indexEntry(id: String, subs: List<Sub>): String = buildString {
        appendLine("- id: $id")
        appendLine("  name: $id")
        appendLine("  category: candidate")
        appendLine("  versions:")
        for (sub in subs) {
            appendLine("    - version: ${sub.version}")
            if (sub.parallel) appendLine("      parallel: true")
            appendLine("      files:")
            appendLine("        - name: t9_ngram.lm")
            appendLine("          url: \"https://example.com/$id/${sub.version}.lm\"")
            appendLine("          sha256: \"${hash(sub.lm)}\"")
            appendLine("          sizeBytes: ${sub.lm.length}")
            appendLine("        - name: t9_rerank.vocab")
            appendLine("          url: \"https://example.com/$id/${sub.version}.vocab\"")
            appendLine("          sha256: \"${hash(sharedVocab)}\"")
            appendLine("          sizeBytes: ${sharedVocab.length}")
            appendLine("        - name: t9_rerank.onnx")
            appendLine("          url: \"https://example.com/$id/${sub.version}.onnx\"")
            appendLine("          sha256: \"${hash(sub.onnx)}\"")
            appendLine("          sizeBytes: ${sub.onnx.length}")
        }
    }.trimEnd()

    @Test fun parallelVersionsBothStoredAndSwitchingBetweenThemKeepsBoth() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, listOf(parallelA, parallelB)))
        val model = ModelManager.getModel(CandidateModelCatalog.NGRAM)!!
        val versionA = model.versions.first { it.version == parallelA.version }
        val versionB = model.versions.first { it.version == parallelB.version }
        // 网上目录里的 parallel 标记解析保留下来
        assertTrue(versionA.parallel)
        assertTrue(versionB.parallel)
        val dirA = versionPath(model.id, versionA.version).also { writeVersion(it, parallelA) }
        val dirB = versionPath(model.id, versionB.version).also { writeVersion(it, parallelB) }

        // 两版同时认作已下载
        assertEquals(listOf(versionA.version, versionB.version), ModelManager.storedVersions(context, model).map { it.version })
        assertEquals(dirA, storedVersionDir(context, model, versionA))
        assertEquals(dirB, storedVersionDir(context, model, versionB))

        // 切到 A：发布 A 子目录，记录 A
        MarketVersionStore.setModelVersion(context, model.id, versionA.version)
        CandidateModelAssets.installDownloaded(context, model, versionA, replaceUnknown = true, sourceDir = dirA)
        assertTrue(ModelManager.isNgramActive(context, model.id))
        assertEquals(versionA, ModelManager.activeNgramVersion(context, model.id))
        assertEquals(versionA, ModelManager.storedModelVersion(context, model))
        assertEquals(parallelA.lm, runtime("t9_ngram.lm").readText())
        assertEquals(parallelA.onnx, runtime("t9_rerank.onnx").readText())

        // 切到 B：只发布 B 的运行文件，A 的子版本目录原样保留
        MarketVersionStore.setModelVersion(context, model.id, versionB.version)
        CandidateModelAssets.installDownloaded(context, model, versionB, replaceUnknown = true, sourceDir = dirB)
        assertEquals(versionB, ModelManager.activeNgramVersion(context, model.id))
        assertEquals(versionB, ModelManager.storedModelVersion(context, model))
        assertEquals(listOf(versionA.version, versionB.version), ModelManager.storedVersions(context, model).map { it.version })
        assertEquals(parallelA.lm, runtime("t9_ngram.lm").readText())
        assertEquals(parallelB.onnx, runtime("t9_rerank.onnx").readText())
        assertEquals(parallelA.onnx, File(dirA, "t9_rerank.onnx").readText())

        // 切回 A：不用重新下载，两版目录都还在
        MarketVersionStore.setModelVersion(context, model.id, versionA.version)
        CandidateModelAssets.installDownloaded(context, model, versionA, replaceUnknown = true, sourceDir = dirA)
        assertEquals(versionA, ModelManager.activeNgramVersion(context, model.id))
        assertEquals(parallelA.onnx, runtime("t9_rerank.onnx").readText())
        assertEquals(parallelB.onnx, File(dirB, "t9_rerank.onnx").readText())
        assertTrue(dirA.isDirectory && dirB.isDirectory)
    }

    @Test fun dedupingSharedFilesLinksIdenticalFilesAndKeepsDifferentOnes() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, listOf(parallelA, parallelB)))
        val model = ModelManager.getModel(CandidateModelCatalog.NGRAM)!!
        val dirA = versionPath(model.id, parallelA.version).also { writeVersion(it, parallelA) }
        val dirB = versionPath(model.id, parallelB.version).also { writeVersion(it, parallelB) }

        dedupeStoredVersionFiles(context, model)

        val lmA = File(dirA, "t9_ngram.lm")
        val lmB = File(dirB, "t9_ngram.lm")
        val vocabA = File(dirA, "t9_rerank.vocab")
        val vocabB = File(dirB, "t9_rerank.vocab")
        val onnxA = File(dirA, "t9_rerank.onnx")
        val onnxB = File(dirB, "t9_rerank.onnx")
        // 内容相同的两版文件都还在，内容不变，并且指向同一 inode（空间只占一份）
        assertEquals(parallelA.lm, lmB.readText())
        assertEquals(sharedVocab, vocabB.readText())
        assertTrue(Files.isSameFile(lmA.toPath(), lmB.toPath()))
        assertTrue(Files.isSameFile(vocabA.toPath(), vocabB.toPath()))
        // 内容不同的 onnx 不互相链接，各自内容完好
        assertEquals(parallelA.onnx, onnxA.readText())
        assertEquals(parallelB.onnx, onnxB.readText())
        assertFalse(Files.isSameFile(onnxA.toPath(), onnxB.toPath()))
    }

    @Test fun newNonParallelVersionPrunesOldNonParallelAndKeepsParallelOnes() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, listOf(parallelA, parallelB, oldPlain, plain)))
        val model = ModelManager.getModel(CandidateModelCatalog.NGRAM)!!
        writeVersion(versionPath(model.id, parallelA.version), parallelA)
        writeVersion(versionPath(model.id, parallelB.version), parallelB)
        writeVersion(versionPath(model.id, oldPlain.version), oldPlain)
        writeVersion(versionPath(model.id, plain.version), plain)
        val target = model.versions.first { it.version == plain.version }
        assertFalse(target.parallel)

        // 并列子版本作目标不清理任何东西
        pruneSupersededNgramVersions(context, model, model.versions.first { it.version == parallelB.version })
        assertTrue(versionPath(model.id, oldPlain.version).isDirectory)

        // 普通版本线换新：旧的非并列版本目录被删，并列子版本一个不少
        pruneSupersededNgramVersions(context, model, target)
        assertFalse(versionPath(model.id, oldPlain.version).exists())
        assertTrue(versionPath(model.id, parallelA.version).isDirectory)
        assertTrue(versionPath(model.id, parallelB.version).isDirectory)
        assertTrue(versionPath(model.id, plain.version).isDirectory)
    }

    @Test fun deletingOneParallelVersionKeepsTheOtherAndTheDirectorySkeleton() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, listOf(parallelA, parallelB)))
        val model = ModelManager.getModel(CandidateModelCatalog.NGRAM)!!
        val versionA = model.versions.first { it.version == parallelA.version }
        val versionB = model.versions.first { it.version == parallelB.version }
        val dirA = versionPath(model.id, versionA.version).also { writeVersion(it, parallelA) }
        val dirB = versionPath(model.id, versionB.version).also { writeVersion(it, parallelB) }
        // A 生效
        MarketVersionStore.setModelVersion(context, model.id, versionA.version)
        CandidateModelAssets.installDownloaded(context, model, versionA, replaceUnknown = true, sourceDir = dirA)
        assertEquals(versionA, ModelManager.activeNgramVersion(context, model.id))

        // 正在生效的版本不给删
        assertFalse(ModelManager.deleteNgramVersion(context, model.id, versionA.version))
        assertTrue(dirA.isDirectory)

        // 未生效的并列子版本可以删：只删它自己的子目录
        assertTrue(ModelManager.deleteNgramVersion(context, model.id, versionB.version))
        assertFalse(dirB.exists())
        assertTrue(dirA.isDirectory)
        assertTrue(File(ModelStorage.getModelDir(context, model.id), "versions").isDirectory)
        assertEquals(listOf(versionA.version), ModelManager.storedVersions(context, model).map { it.version })
        // rime/ 里正在生效的 A 三份文件完好
        assertEquals(parallelA.lm, runtime("t9_ngram.lm").readText())
        assertEquals(sharedVocab, runtime("t9_rerank.vocab").readText())
        assertEquals(parallelA.onnx, runtime("t9_rerank.onnx").readText())
        assertEquals(versionA.version, MarketVersionStore.getModelVersion(context, model.id))
    }

    @Test fun deletingTheRecordedInactiveVersionMovesTheRecordAndLiteKeepsItsLastTier() {
        assumeTrue("仅轻量版（单测默认配置不带内置模型）", SentenceModelGuarantee.required())
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, listOf(parallelA, parallelB)))
        val model = ModelManager.getModel(CandidateModelCatalog.NGRAM)!!
        val versionA = model.versions.first { it.version == parallelA.version }
        val versionB = model.versions.first { it.version == parallelB.version }
        val dirA = versionPath(model.id, versionA.version).also { writeVersion(it, parallelA) }
        val dirB = versionPath(model.id, versionB.version).also { writeVersion(it, parallelB) }
        // 记录指向未生效的 B（rime/ 里没有整句模型运行文件）
        MarketVersionStore.setModelVersion(context, model.id, versionB.version)
        assertNull(ModelManager.activeNgramVersion(context, model.id))

        assertTrue(ModelManager.deleteNgramVersion(context, model.id, versionB.version))
        assertFalse(dirB.exists())
        assertTrue(dirA.isDirectory)
        assertEquals(versionA.version, MarketVersionStore.getModelVersion(context, model.id))

        // 轻量版只剩这一档：删到最后一个版本被整档保底规则挡住
        assertTrue(SentenceModelGuarantee.blocksDelete(context, model.id))
        assertFalse(ModelManager.deleteNgramVersion(context, model.id, versionA.version))
        assertTrue(dirA.isDirectory)
        assertTrue(File(ModelStorage.getModelDir(context, model.id), "versions").isDirectory)
    }

    @Test fun legacyRootDownloadCoexistsWithVersionedDownload() {
        injectCatalog(indexEntry(CandidateModelCatalog.NGRAM, listOf(parallelA, parallelB)))
        val model = ModelManager.getModel(CandidateModelCatalog.NGRAM)!!
        val versionA = model.versions.first { it.version == parallelA.version }
        val versionB = model.versions.first { it.version == parallelB.version }
        // 老用户：A 直接放在仓库根目录；新下载的 B 落在 versions/<ver>/
        val rootDir = ModelStorage.getModelDir(context, model.id).also { writeVersion(it, parallelA) }
        val dirB = versionPath(model.id, versionB.version).also { writeVersion(it, parallelB) }

        assertEquals(rootDir, storedVersionDir(context, model, versionA))
        assertEquals(dirB, storedVersionDir(context, model, versionB))
        assertEquals(listOf(versionA.version, versionB.version), ModelManager.storedVersions(context, model).map { it.version })

        // 共用的 lm/vocab 去重：B 目录链到根目录老那份，onnx 各自保留
        dedupeStoredVersionFiles(context, model)
        assertTrue(Files.isSameFile(File(rootDir, "t9_ngram.lm").toPath(), File(dirB, "t9_ngram.lm").toPath()))
        assertFalse(Files.isSameFile(File(rootDir, "t9_rerank.onnx").toPath(), File(dirB, "t9_rerank.onnx").toPath()))

        // B 生效后删老根目录里的 A：只删 A 独有文件，共享 inode 的文件与目录骨架都不动
        MarketVersionStore.setModelVersion(context, model.id, versionB.version)
        CandidateModelAssets.installDownloaded(context, model, versionB, replaceUnknown = true, sourceDir = dirB)
        assertEquals(versionB, ModelManager.activeNgramVersion(context, model.id))
        assertTrue(ModelManager.deleteNgramVersion(context, model.id, versionA.version))
        assertTrue(rootDir.isDirectory)
        assertTrue(File(rootDir, "versions").isDirectory)
        assertTrue(dirB.isDirectory)
        assertFalse(File(rootDir, "t9_rerank.onnx").exists())
        assertEquals(listOf(versionB.version), ModelManager.storedVersions(context, model).map { it.version })
        assertEquals(parallelB.onnx, runtime("t9_rerank.onnx").readText())
    }
}
