package com.kingzcheung.xime.model

import android.content.Context
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import com.kingzcheung.xime.settings.MarketVersionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException

object ModelManager {

    private const val TAG = "ModelManager"
    private val downloads = ModelDownloadQueue(kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO))
    private val _installedRevision = MutableStateFlow(0L)
    val installedRevision: StateFlow<Long> = _installedRevision
    fun notifyInstalledModelsChanged() { _installedRevision.update { it + 1 } }

    internal suspend fun installBundled(context: Context, entry: org.json.JSONObject) {
        val id = entry.getString("id")
        val model = requireNotNull(getModel(id))
        val target = model.versions.first { it.version == entry.getString("version") }
        val guard = installGuards.getOrPut(id) { ModelInstallGuard() }
        val generation = guard.currentGeneration()
        downloadLocks.getOrPut(id) { Mutex() }.withLock {
            // 已装着同一版或更新的版本就不动；装着旧版时换成安装包里的新版（自动更新从安装包取回也走这里）。
            ModelStorage.migrateLegacyForModel(context, id)
            val installed = installedVersionOf(context, model)
            if (installed != null && !ModelAutoUpdater.isNewer(model, target, installed)) return@withLock
            val root = ModelStorage.getModelsRoot(context).apply { mkdirs() }
            val staging = File(root, ".bundle-$id-${java.util.UUID.randomUUID()}").apply { mkdirs() }
            _downloadStates.update { it + (id to ModelDownloadState.Downloading(0f, 0, -1, target.version)) }
            try {
                val files = entry.getJSONArray("files")
                check((0 until files.length()).map { files.getJSONObject(it).getString("name") }.toSet() == target.files.map { it.name }.toSet())
                for (i in 0 until files.length()) {
                    val info = files.getJSONObject(i)
                    val name = info.getString("name")
                    val file = modelDownloadFile(staging, name)
                    file.parentFile?.mkdirs()
                    context.assets.open("bundled-models/$id/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
                    check(file.length() == info.getLong("size")) { "内置模型文件不完整：$name" }
                    verifyModelDigest(file, info.getString("sha256"))
                }
                validateDownloadedModel(staging, target)
                check(guard.install(generation, staging, ModelStorage.getModelDir(context, id)) {
                    MarketVersionStore.setModelVersion(context, id, target.version)
                }) { "内置模型安装已取消：$id" }
                _downloadStates.update { it + (id to ModelDownloadState.Complete) }
                notifyInstalledModelsChanged()
            } catch (error: Exception) {
                _downloadStates.update { it + (id to ModelDownloadState.Error(error.message ?: "内置模型准备失败", target.version)) }
                throw error
            } finally { if (staging.exists()) staging.deleteRecursively() }
        }
    }

    /**
     * 安装用户从本机提供的模型文件：[fill] 把文件放进暂存目录，之后与网络下载走同一套
     * 校验（文件清单、大小、sha256）和替换流程，校验不过不会覆盖已安装的模型。
     */
    internal suspend fun installLocal(context: Context, model: ModelInfo, version: ModelVersion,
        replaceUnknown: Boolean = false, fill: (File) -> Unit) {
        val guard = installGuards.getOrPut(model.id) { ModelInstallGuard() }
        val generation = guard.currentGeneration()
        downloadLocks.getOrPut(model.id) { Mutex() }.withLock {
            val root = ModelStorage.getModelsRoot(context).apply { mkdirs() }
            val staging = File(root, ".import-${model.id}-${java.util.UUID.randomUUID()}").apply { mkdirs() }
            try {
                fill(staging)
                validateDownloadedModel(staging, version)
                val destination = modelVersionDir(context, model, version.version)
                check(guard.install(generation, staging, destination) {
                    // 整句档先把仓库整理好（去重硬链接），再发布到 rime/，让运行文件直接链到去重后的 inode。
                    if (model.id in CandidateModelCatalog.NGRAM_TIERS) dedupeStoredVersionFiles(context, model)
                    if (model.category == ModelCategory.CANDIDATE)
                        CandidateModelAssets.installDownloaded(context, model, version, replaceUnknown,
                            sourceDir = destination.takeIf { model.id in CandidateModelCatalog.NGRAM_TIERS })
                    MarketVersionStore.setModelVersion(context, model.id, version.version)
                }) { "模型导入已取消：${model.id}" }
                if (model.id in CandidateModelCatalog.NGRAM_TIERS) pruneSupersededNgramVersions(context, model, version)
                _downloadStates.update { it + (model.id to ModelDownloadState.Complete) }
                notifyInstalledModelsChanged()
            } finally { if (staging.exists()) staging.deleteRecursively() }
        }
    }

    fun isModelReady(context: Context, id: String): Boolean {
        ModelStorage.migrateLegacyForModel(context, id)
        return isModelDownloaded(context, id)
    }

    private var initialized = false
    private val _modelsFlow = kotlinx.coroutines.flow.MutableStateFlow<List<ModelInfo>>(BuiltinModelCatalog.models)
    private val downloadLocks = ConcurrentHashMap<String, Mutex>()
    private val installGuards = ConcurrentHashMap<String, ModelInstallGuard>()
    private val _downloadStates = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = _downloadStates

    /** 随应用发布、离线可用的模型清单。 */
    val modelsFlow: kotlinx.coroutines.flow.StateFlow<List<ModelInfo>> = _modelsFlow

    fun initialize() {
        if (initialized) return
        initialized = true
        FileLogger.i(TAG, "ModelManager initialized")
    }

    /** 不可变快照，避免下载页刷新期间修改正在遍历的清单。 */
    private fun allModels(): List<ModelInfo> = _modelsFlow.value

    fun getAllModels(): List<ModelInfo> = allModels()

    fun getModel(id: String): ModelInfo? = allModels().find { it.id == id }

    fun getModelsByCategory(category: ModelCategory): List<ModelInfo> =
        allModels().filter { it.category == category }

    /** 启动时用本机存的网上模型目录（[RemoteModelVersions]）补上内置模型的新版本；没有时只用内置版本。 */
    fun loadCachedRemote(context: Context) {
        val remote = RemoteModelVersions.cached(context)
        if (remote.isNotEmpty()) _modelsFlow.value = RemoteModelVersions.merge(BuiltinModelCatalog.models, remote)
    }

    /** 联网读网上模型目录，内置模型有新版本时列出来；读不到时保持原样，内置版本始终离线可用。 */
    suspend fun loadFromRemote(context: Context) {
        val remote = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { RemoteModelVersions.refresh(context.applicationContext ?: context) }.getOrNull()
        } ?: return
        _modelsFlow.value = RemoteModelVersions.merge(BuiltinModelCatalog.models, remote)
    }


    fun isModelDownloaded(context: Context, id: String): Boolean {
        val model = getModel(id) ?: return false
        return isModelDownloaded(context, model)
    }

    fun isModelDownloaded(context: Context, model: ModelInfo): Boolean {
        // 检测前先尝试迁移旧路径模型到统一目录，保证已下载的旧版可用
        ModelStorage.migrateLegacyForModel(context, model.id)
        val dir = getModelStorageDir(context, model) ?: return false
        if (!dir.exists()) return false

        return installedModelVersion(dir, model, MarketVersionStore.getModelVersion(context, model.id)) != null
    }

    /** 实际装着的版本（按文件内容认，老版本留下的文件也能认出），未安装为 null。 */
    fun installedVersionOf(context: Context, model: ModelInfo): ModelVersion? {
        val dir = getModelStorageDir(context, model)?.takeIf { it.exists() } ?: return null
        return installedModelVersion(dir, model, MarketVersionStore.getModelVersion(context, model.id))
    }

    /**
     * 仓库 models/<id>/ 里实际下载完整的版本，不看 disabled 与运行目录：整句模型的几档共用一套运行文件，
     * 未生效档在仓库里照样是下载好的，只是没发布到 rime/（[installedVersionOf] 会把它们当成未安装）。
     * 其他模型仍按 [installedVersionOf]。
     */
    fun storedVersions(context: Context, model: ModelInfo): List<ModelVersion> {
        if (model.id !in CandidateModelCatalog.NGRAM_TIERS) {
            return installedVersionOf(context, model)?.let { listOf(it) } ?: emptyList()
        }
        // 整句档同一档可并存多个并列子版本（如完整档的 dr5pro / r6pro），每个落在自己目录里。
        return model.versions.filter { storedVersionDir(context, model, it) != null }
    }

    /**
     * 这一档当前选中的仓库版本：整句档按 [storedVersions] 取，优先 MarketVersionStore 记录的那一版
     * （必须确实存在），记录对应不上取第一份；非整句仍按 [installedVersionOf]。
     */
    fun storedModelVersion(context: Context, model: ModelInfo): ModelVersion? {
        if (model.id !in CandidateModelCatalog.NGRAM_TIERS) return installedVersionOf(context, model)
        val stored = storedVersions(context, model)
        if (stored.isEmpty()) return null
        val recorded = MarketVersionStore.getModelVersion(context, model.id)
        return stored.firstOrNull { it.version == recorded } ?: stored.first()
    }

    /**
     * 整句模型某一档正在生效的具体子版本；非整句档、未生效或运行文件认不出版本时为 null。
     * 同步函数，要读盘，调用方放到 IO 线程。
     */
    fun activeNgramVersion(context: Context, modelId: String): ModelVersion? {
        if (modelId !in CandidateModelCatalog.NGRAM_TIERS) return null
        val model = getModel(modelId) ?: return null
        if (!isNgramActive(context, modelId)) return null
        val runtime = File(context.filesDir, "rime")
        return installedModelVersion(runtime, model, MarketVersionStore.getModelVersion(context, modelId))
    }

    /**
     * 整句模型某一档当前是否正在生效：没被停用，且 rime/ 里的运行文件（三档 t9_ngram.lm 大小互不相同）
     * 认得出属于这一档。兼容仓库根目录、versions/<ver>/ 子目录、以及安装包自带的运行副本。
     * 同步函数，要读盘，调用方放到 IO 线程。
     */
    fun isNgramActive(context: Context, id: String): Boolean {
        if (id !in CandidateModelCatalog.NGRAM_TIERS) return false
        if (CandidateModelAssets.isDisabled(context, id)) return false
        val model = getModel(id) ?: return false
        val runtime = File(context.filesDir, "rime")
        return installedModelVersion(runtime, model, MarketVersionStore.getModelVersion(context, id)) != null
    }

    /**
     * 把已下载到仓库的一档整句模型切为当前生效档：只发布运行文件到 rime/（并停用被它换下的那档），
     * 其他档、同档的其他子版本的仓库下载都不动。切换不成（如 rime/ 有用户未确认的同名文件）返回 false，不动任何记录。
     */
    suspend fun activateNgramTier(context: Context, id: String): Boolean {
        if (id !in CandidateModelCatalog.NGRAM_TIERS) return false
        val model = getModel(id) ?: return false
        val stored = storedModelVersion(context, model) ?: return false
        return activateNgramVersion(context, id, stored.version)
    }

    /**
     * 把已下载到仓库的某个整句子版本（同档的并列子版本之间也一样）切为当前生效：不重新下载，
     * 也不删同档其他子版本的仓库目录。没下载过直接返回 false，不联网。
     */
    suspend fun activateNgramVersion(context: Context, modelId: String, version: String): Boolean {
        if (modelId !in CandidateModelCatalog.NGRAM_TIERS) return false
        val model = getModel(modelId) ?: return false
        val target = model.versions.firstOrNull { it.version == version } ?: return false
        val source = storedVersionDir(context, model, target) ?: return false
        val guard = installGuards.getOrPut(modelId) { ModelInstallGuard() }
        val generation = guard.currentGeneration()
        return downloadLocks.getOrPut(modelId) { Mutex() }.withLock {
            try {
                val activated = guard.applyExisting(generation) {
                    CandidateModelAssets.installDownloaded(context, model, target, sourceDir = source)
                    MarketVersionStore.setModelVersion(context, modelId, target.version)
                }
                if (!activated) return@withLock false
                // 运行文件变了，让键盘立即热加载新模型。
                RimeEngine.getInstance().reloadT9ModelIfChanged()
                notifyInstalledModelsChanged()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                FileLogger.w(TAG, "整句模型 $modelId 切换到 ${target.version} 失败：${error.message}")
                false
            }
        }
    }

    /** rime/ 里和候选模型 [model] 同名、认不出版本的文件名（见 [CandidateModelAssets.unknownRuntimeFiles]）；其他模型为空。 */
    fun unknownRuntimeFiles(context: Context, model: ModelInfo): List<String> =
        if (model.category == ModelCategory.CANDIDATE) CandidateModelAssets.unknownRuntimeFiles(context, model) else emptyList()

    /** 用户在模型管理里确认删除认不出版本的同名文件；和安装互斥，CyIME 认得的文件不动。 */
    fun deleteUnknownRuntimeFiles(context: Context, model: ModelInfo): Boolean {
        if (model.category != ModelCategory.CANDIDATE) return false
        val guard = installGuards.getOrPut(model.id) { ModelInstallGuard() }
        val success = synchronized(guard) { CandidateModelAssets.removeUnknownRuntimeFiles(context, model) }
        if (success) notifyInstalledModelsChanged()
        return success
    }

    fun getModelStorageDir(context: Context, model: ModelInfo): File? {
        // A downloaded candidate cache is not installed until Rime can actually read it.
        if (model.category == ModelCategory.CANDIDATE) return CandidateModelAssets.existingDirectory(context, model)
        return ModelStorage.getModelDir(context, model.id)
    }

    fun getModelStorageDir(context: Context, id: String): File? {
        val model = getModel(id) ?: return null
        return getModelStorageDir(context, model)
    }

    fun getModelSizeOnDisk(context: Context, id: String): Long {
        val model = getModel(id) ?: return 0
        val dir = getModelStorageDir(context, model) ?: return 0
        if (!dir.exists()) return 0

        val version = installedModelVersion(dir, model, MarketVersionStore.getModelVersion(context, model.id)) ?: return 0
        return version.files.sumOf { fileInfo ->
            val file = findModelFile(dir, version, fileInfo.name)
            if (file.exists()) file.length() else 0
        }
    }

    fun getDownloadedModels(context: Context): List<ModelInfo> {
        return allModels().filter { isModelDownloaded(context, it) }
    }

    suspend fun downloadModel(
        context: Context,
        id: String,
        onProgress: (ModelDownloadState) -> Unit
    ) {
        val model = getModel(id)
        if (model == null) {
            onProgress(ModelDownloadState.Error("未知模型: $id"))
            return
        }
        downloadModel(context, model, onProgress)
    }

    fun downloadModelInBackground(context: Context, model: ModelInfo,
        onProgress: (ModelDownloadState) -> Unit = {}, version: ModelVersion? = null,
        onlyIfDefaultPending: Boolean = false,
        /** 用户在模型页确认替换认不出版本的同名文件（[unknownRuntimeFiles]）；只有模型页传 true。 */
        replaceUnknown: Boolean = false,
        /** false：新版只落到仓库 models/<id>/ 并更新版本记录，不发布到 rime/、不切换正在生效的整句档（仅用于未启用整句档的后台更新）。 */
        activate: Boolean = true): kotlinx.coroutines.Deferred<Unit> {
        val app = context.applicationContext
        // activate 也进合并键：同版本「只更新仓库」与「下好即生效」不能合成同一个请求。
        val key = "${model.id}:${(version ?: model.resolvedVersion())?.version.orEmpty()}" +
            (if (replaceUnknown) ":replace" else "") + (if (activate) "" else ":store")
        return downloads.start(key) {
            // activate=false 只更新仓库：从安装包取回必然经 installLocal → installDownloaded 发布到 rime/，
            // 所以未启用的整句档跳过安装包，直接走只落仓库的下载路径。
            val fromPackage = (activate || model.id !in CandidateModelCatalog.NGRAM_TIERS) &&
                installFromPackage(app, model, onProgress, version, onlyIfDefaultPending, replaceUnknown)
            if (!fromPackage)
                performDownload(app, model, onProgress, version, onlyIfDefaultPending, replaceUnknown, activate)
        }
    }

    /**
     * 完整版安装包里带着这个模型（设置向导或用户删掉了手机上的那份）：直接从安装包取回，不联网。
     * 包里没有、或取回失败时返回 false，照常下载。
     */
    private suspend fun installFromPackage(context: Context, model: ModelInfo, onProgress: (ModelDownloadState) -> Unit,
        version: ModelVersion?, onlyIfDefaultPending: Boolean, replaceUnknown: Boolean): Boolean {
        val target = version ?: model.resolvedVersion() ?: return false
        val source = BundledModelInstaller.packagedSource(context, model, target, replaceUnknown) ?: return false
        if (onlyIfDefaultPending && !DefaultModelInstaller.isPendingDefault(context, model.id)) {
            onProgress(ModelDownloadState.Idle)
            return true
        }
        return try {
            onProgress(ModelDownloadState.Downloading(0f, 0, -1, target.version))
            source()
            _downloadStates.update { it + (model.id to ModelDownloadState.Complete) }
            onProgress(ModelDownloadState.Complete)
            true
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (error: Exception) {
            FileLogger.w(TAG, "从安装包取回 ${model.id} 失败，改为下载：${error.message}")
            false
        }
    }

    suspend fun downloadModel(context: Context, model: ModelInfo,
        onProgress: (ModelDownloadState) -> Unit, version: ModelVersion? = null,
        onlyIfDefaultPending: Boolean = false, replaceUnknown: Boolean = false,
        activate: Boolean = true) {
        downloadModelInBackground(context, model, onProgress, version, onlyIfDefaultPending, replaceUnknown, activate).await()
    }

    private suspend fun performDownload(
        context: Context,
        model: ModelInfo,
        onProgress: (ModelDownloadState) -> Unit,
        version: ModelVersion?,
        onlyIfDefaultPending: Boolean,
        replaceUnknown: Boolean = false,
        activate: Boolean = true,
    ) {
        val guard = installGuards.getOrPut(model.id) { ModelInstallGuard() }
        val generation = guard.currentGeneration()
        val completionBeforeRequest = guard.completionRevision
        // 自动准备与市场点击同一模型时串行；仅合并排队期间已完成的同版本下载。
        downloadLocks.getOrPut(model.id) { Mutex() }.withLock {
            if (onlyIfDefaultPending && !DefaultModelInstaller.isPendingDefault(context, model.id)) {
                onProgress(ModelDownloadState.Idle)
                return@withLock
            }
            val target = version ?: model.resolvedVersion()
            val installed = MarketVersionStore.getModelVersion(context, model.id)
            if (guard.completionRevision != completionBeforeRequest && target != null &&
                installed == target.version && cachedVersionDir(context, model, target) != null &&
                (model.category != ModelCategory.CANDIDATE || isModelDownloaded(context, model))) {
                _downloadStates.update { it + (model.id to ModelDownloadState.Complete) }
                onProgress(ModelDownloadState.Complete)
                return@withLock
            }
            val targetVersion = target?.version
            val starting = ModelDownloadState.Downloading(0f, 0, -1, targetVersion)
            _downloadStates.update { it + (model.id to starting) }
            onProgress(starting)
            try {
                val cached = target?.let { cachedVersionDir(context, model, it) }
                if (model.category == ModelCategory.CANDIDATE && target != null && cached != null &&
                    runCatching { validateDownloadedModel(cached, target) }.isSuccess) {
                    // A previous runtime conflict must not force another large network download.
                    val applied = guard.applyExisting(generation,
                        isStillRequested = { !onlyIfDefaultPending || DefaultModelInstaller.isPendingDefault(context, model.id) }) {
                        // activate=false：仓库文件刚确认完整，只补版本记录，不碰 rime/。
                        if (activate) CandidateModelAssets.installDownloaded(context, model, target, replaceUnknown,
                            sourceDir = cached.takeIf { model.id in CandidateModelCatalog.NGRAM_TIERS })
                        MarketVersionStore.setModelVersion(context, model.id, target.version)
                    }
                    val state = if (applied) ModelDownloadState.Complete else ModelDownloadState.Idle
                    _downloadStates.update { it + (model.id to state) }
                    if (applied) {
                        if (activate) reloadNgramModel(model)
                        notifyInstalledModelsChanged()
                    }
                    onProgress(state)
                    return@withLock
                }
                ModelDownloader.downloadModel(context, model, { rawState ->
                    val state = rawState.withVersion(targetVersion)
                    _downloadStates.update { it + (model.id to state) }
                    if (state is ModelDownloadState.Complete) {
                        // 轻量版下好语音、声纹模型时，语音引擎还没有就一起下。
                        com.kingzcheung.xime.speech.SpeechEnginePack.afterInstall(context, model)
                        // 日语词库下好马上解开、引擎设为只读，不等下次 Rime 准备。
                        com.kingzcheung.xime.settings.JapanesePack.afterInstall(context, model.id)
                        // 轻量版下好汉字手写模型时，生僻字模板一起下。
                        com.kingzcheung.xime.handwriting.HandwritingRarePack.afterInstall(context, model)
                        notifyInstalledModelsChanged()
                    }
                    onProgress(state)
                }, version, install = { staging, destination ->
                    // 整句档的子版本落到 models/<id>/versions/<ver>/，忽略下载器给的根目录 destination。
                    val targetDir = if (target != null) modelVersionDir(context, model, target.version) else destination
                    val installedNow = guard.install(generation, staging, targetDir,
                        isStillRequested = { !onlyIfDefaultPending || DefaultModelInstaller.isPendingDefault(context, model.id) }) {
                        // 整句档：先把同档仓库整理好（同名同内容文件去重成硬链接），再发布到 rime/，
                        // 这样 rime/ 的硬链接直接落在去重后的 inode 上；并列子版本目录互不删除。
                        if (model.id in CandidateModelCatalog.NGRAM_TIERS && target != null) {
                            dedupeStoredVersionFiles(context, model)
                        }
                        // activate=false：guard.install 已把新版放进仓库目录，只写版本记录，不发布到 rime/。
                        if (activate && model.category == ModelCategory.CANDIDATE && target != null) {
                            CandidateModelAssets.installDownloaded(context, model, target, replaceUnknown,
                                sourceDir = targetDir.takeIf { model.id in CandidateModelCatalog.NGRAM_TIERS })
                        }
                        if (target != null) MarketVersionStore.setModelVersion(context, model.id, target.version)
                    }
                    if (installedNow && model.id in CandidateModelCatalog.NGRAM_TIERS && target != null) {
                        // 普通版本线升级才清掉旧的非并列版本；parallel 子版本一律保留。
                        pruneSupersededNgramVersions(context, model, target)
                    }
                    // 整句档发布到 rime/ 后立即让键盘热加载新文件；activate=false 只换了仓库，运行位置没变，不重载。
                    if (installedNow && activate) reloadNgramModel(model)
                    installedNow
                })
            } catch (cancelled: CancellationException) {
                _downloadStates.update { states ->
                    if (states[model.id] is ModelDownloadState.Downloading)
                        states + (model.id to ModelDownloadState.Idle) else states
                }
                throw cancelled
            } catch (error: Exception) {
                val state = ModelDownloadState.Error(modelFailureText(error), targetVersion)
                _downloadStates.update { it + (model.id to state) }
                onProgress(state)
            }
        }
    }

    /** 整句模型换档后让键盘立即热加载新文件；其他模型不动。 */
    private fun reloadNgramModel(model: ModelInfo) {
        if (model.id in CandidateModelCatalog.NGRAM_TIERS) RimeEngine.getInstance().reloadT9ModelIfChanged()
    }

    /** 只删 models/ 里的下载副本，不碰 rime/ 里正在用的同名文件；用于已停用模型的残余清理。 */
    internal fun deleteStoredDownload(context: Context, model: ModelInfo): Boolean {
        val guard = installGuards.getOrPut(model.id) { ModelInstallGuard() }
        return guard.delete {
            val dir = ModelStorage.getModelDir(context, model.id)
            val success = !dir.exists() || dir.deleteRecursively()
            if (success) {
                MarketVersionStore.removeModelVersion(context, model.id)
                notifyInstalledModelsChanged()
                _downloadStates.update { it + (model.id to ModelDownloadState.Idle) }
            }
            success
        }
    }

    fun deleteModel(context: Context, id: String): Boolean {
        val model = getModel(id) ?: return false
        return deleteModel(context, model)
    }

    fun deleteModel(context: Context, model: ModelInfo): Boolean {
        // 正在使用的整句档、以及轻量版最后一档整句模型不删（12-14 他）：哪条路来删都在这里挡住，要换先切到别的档。
        if (SentenceModelGuarantee.blocksDelete(context, model.id)) {
            FileLogger.i(TAG, "${model.id} 是正在使用或最后一档整句模型，不删；要换请先切到别的档")
            return false
        }
        val guard = installGuards.getOrPut(model.id) { ModelInstallGuard() }
        if (model.id in CandidateModelCatalog.NGRAM_TIERS) return deleteStoredNgramTier(context, model, guard)
        return guard.delete {
            if (model.category == ModelCategory.CANDIDATE && !CandidateModelAssets.removeRuntimeCopy(context, model)) return@delete false
            val dir = if (model.category == ModelCategory.CANDIDATE) ModelStorage.getModelDir(context, model.id)
                else getModelStorageDir(context, model) ?: return@delete false
            val version = installedModelVersion(dir, model, MarketVersionStore.getModelVersion(context, model.id))
                ?: model.resolvedVersion()
            var success = true
            for (fileInfo in version?.files.orEmpty()) {
                val file = findModelFile(dir, version!!, fileInfo.name)
                if (file.exists() && !file.delete()) success = false
            }
            if (success) {
                if (model.category == ModelCategory.ASR) com.kingzcheung.xime.speech.OptimizedEncoder.forget(context, model.id)
                MarketVersionStore.removeModelVersion(context, model.id)
                DefaultModelInstaller.markHandled(context, model.id)
                notifyInstalledModelsChanged()
                _downloadStates.update { it + (model.id to ModelDownloadState.Idle) }
            }
            success
        }
    }

    /**
     * 删一整句档（生效档已被 [SentenceModelGuarantee.blocksDelete] 挡住，到这儿的都是未生效档）：
     * 只删它自己的仓库目录 models/<id>/，绝不碰 rime/——那里同一套 t9_rerank.vocab、t9_rerank.onnx 正被
     * 当前生效档用着，删同名文件会误伤它。仓库里没有这一档的完整下载（如只在 rime/ 的内置副本）时
     * 直接返回 false，不谎报删除成功。
     */
    private fun deleteStoredNgramTier(context: Context, model: ModelInfo, guard: ModelInstallGuard): Boolean {
        val dir = ModelStorage.getModelDir(context, model.id)
        // 新版布局把子版本放在 models/<id>/versions/<ver>/，根目录可以没有文件，不能只看根目录。
        if (storedVersions(context, model).isEmpty() && !isNgramActive(context, model.id)) return false
        return guard.delete {
            CandidateModelAssets.setDisabled(context, model.id, true)
            val success = !dir.exists() || dir.deleteRecursively()
            if (success) {
                MarketVersionStore.removeModelVersion(context, model.id)
                DefaultModelInstaller.markHandled(context, model.id)
                notifyInstalledModelsChanged()
                _downloadStates.update { it + (model.id to ModelDownloadState.Idle) }
            }
            success
        }
    }

    /**
     * 删整句档已下载的某个子版本：正在生效的版本不能删；轻量版只剩这一档整句模型时也不能删到空。
     * 只删该版本的 models/<id>/versions/<ver>/ 目录与老根目录里属于它的文件（与 rime/ 同一 inode 的跳过），
     * 不删 models/<id>/ 或 versions/ 本身，同档其他子版本、其他档与 rime/ 运行文件都不动。
     */
    fun deleteNgramVersion(context: Context, modelId: String, version: String): Boolean {
        if (modelId !in CandidateModelCatalog.NGRAM_TIERS) return false
        val model = getModel(modelId) ?: return false
        val target = model.versions.firstOrNull { it.version == version } ?: return false
        if (activeNgramVersion(context, modelId)?.version == version) return false
        val source = storedVersionDir(context, model, target) ?: return false
        val remaining = storedVersions(context, model).filter { it.version != version }
        // 删的是这一档仓库里最后一份：按整档保底规则挡住轻量版最后一档；未生效且不影响当前生效档才允许删空。
        if (remaining.isEmpty() && SentenceModelGuarantee.blocksDelete(context, modelId)) return false
        val guard = installGuards.getOrPut(modelId) { ModelInstallGuard() }
        return guard.delete {
            var success = true
            val root = ModelStorage.getModelDir(context, modelId)
            val dir = File(root, "versions/$version")
            val hadVersionDir = dir.isDirectory
            if (hadVersionDir && !dir.deleteRecursively()) success = false
            // 老布局：这份下载直接放在 models/<id>/ 根目录，只删它文件清单里的文件，根目录本身保留；
            // 如果根目录同时还留着已迁到子目录的同一版本的旧副本，一并清掉。
            val rootIsThisVersion = hasDownloadedModelFiles(root, target) &&
                installedModelVersion(root, model, version)?.version == version
            if (source == root || (rootIsThisVersion && hadVersionDir)) {
                val runtime = File(context.filesDir, "rime")
                for (info in target.files) {
                    val file = findModelFile(root, target, info.name).takeIf { it.isFile } ?: continue
                    val runtimeFile = File(runtime, info.name)
                    if (runtimeFile.isFile && isSameStoredFile(file, runtimeFile)) continue
                    if (!file.delete()) success = false
                }
            }
            if (success) {
                if (remaining.isEmpty()) MarketVersionStore.removeModelVersion(context, modelId)
                else if (MarketVersionStore.getModelVersion(context, modelId) == version)
                    MarketVersionStore.setModelVersion(context, modelId, remaining.first().version)
                notifyInstalledModelsChanged()
            }
            success
        }
    }
}

private const val STORAGE_TAG = "ModelManager"

/**
 * 整句档某个子版本落在仓库里的目录：先看新布局 models/<id>/versions/<ver>/，
 * 再看老用户升级前直接放在 models/<id>/ 根目录的那一份；都没有返回 null。
 * 下载/发布时已验过 sha256，这里靠文件清单与目录里的文件认出是哪一版，不重算哈希。
 */
internal fun storedVersionDir(context: Context, model: ModelInfo, version: ModelVersion): File? {
    val root = ModelStorage.getModelDir(context, model.id)
    val versioned = File(root, "versions/${version.version}")
    if (hasDownloadedModelFiles(versioned, version) &&
        installedModelVersion(versioned, model, version.version)?.version == version.version) return versioned
    if (hasDownloadedModelFiles(root, version) &&
        installedModelVersion(root, model, version.version)?.version == version.version) return root
    return null
}

/** 整句档子版本写入仓库的目标目录：models/<id>/versions/<ver>/；其他模型仍是 models/<id>/ 根目录。 */
private fun modelVersionDir(context: Context, model: ModelInfo, version: String): File {
    val root = ModelStorage.getModelDir(context, model.id)
    return if (model.id in CandidateModelCatalog.NGRAM_TIERS) File(root, "versions/$version") else root
}

/** 仓库里已有完整文件的那个版本所在目录：整句档支持 versions/<ver>/ 与老根目录，其他模型只看根目录。 */
private fun cachedVersionDir(context: Context, model: ModelInfo, version: ModelVersion): File? =
    if (model.id in CandidateModelCatalog.NGRAM_TIERS) storedVersionDir(context, model, version)
    else ModelStorage.getModelDir(context, model.id).takeIf { hasDownloadedModelFiles(it, version) }

private fun isSameStoredFile(first: File, second: File): Boolean =
    runCatching { Files.isSameFile(first.toPath(), second.toPath()) }.getOrDefault(false)

/** 用「同目录临时硬链接 + 原子替换」把 [target] 换成指向 [source] 的硬链接：内容相同、磁盘只占一份 inode。 */
private fun linkFileTo(target: File, source: File): Boolean {
    val temporary = File(target.parentFile, ".${target.name}.${java.util.UUID.randomUUID()}.dedupe")
    return try {
        Files.createLink(temporary.toPath(), source.toPath())
        try {
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        true
    } catch (_: Exception) {
        false
    } finally { temporary.delete() }
}

/**
 * 整句档同一档里多个已下载子版本共用的文件（典型是并列子版本共用的 190 MB t9_ngram.lm 与 t9_rerank.vocab）
 * 只留一份磁盘数据：同名且 sha256 相同的文件，保留先找到的那份，其余换成指向它的硬链接。
 * 各子版本目录仍各自完整可用；不同内容的同名文件（如各自一份 t9_rerank.onnx）保持各自 inode。
 */
internal fun dedupeStoredVersionFiles(context: Context, model: ModelInfo) {
    val dirs = model.versions.mapNotNull { version -> storedVersionDir(context, model, version)?.let { version to it } }
    if (dirs.size < 2) return
    val keepers = mutableMapOf<String, File>()
    for ((version, dir) in dirs) {
        for (info in version.files) {
            if (info.sha256.isBlank()) continue
            val key = "${info.name}|${info.sha256.lowercase()}"
            val file = findModelFile(dir, version, info.name).takeIf { it.isFile } ?: continue
            val keeper = keepers.getOrPut(key) { file }
            if (keeper === file || isSameStoredFile(keeper, file)) continue
            if (!linkFileTo(file, keeper)) FileLogger.w(STORAGE_TAG, "整句模型共享文件去重失败：${file.path}")
        }
    }
}

/**
 * 普通版本线（非并列）下载/更新成功后清理旧版本：只删 models/<id>/versions/<oldVer>/ 与老根目录里属于
 * 旧非并列版本（以及已迁到子目录的同一版本留在根目录的旧副本）的文件。
 * parallel == true 的并列子版本一律不删，同档并存、切换不重下；与 rime/ 同一 inode 的根目录文件也跳过不删。
 */
internal fun pruneSupersededNgramVersions(context: Context, model: ModelInfo, target: ModelVersion) {
    if (model.id !in CandidateModelCatalog.NGRAM_TIERS || target.parallel) return
    val root = ModelStorage.getModelDir(context, model.id)
    val versionsDir = File(root, "versions")
    val runtime = File(context.filesDir, "rime")
    for (version in model.versions) {
        val dir = File(versionsDir, version.version)
        val superseded = version.version != target.version && !version.parallel
        if (superseded && dir.isDirectory && !dir.deleteRecursively()) {
            FileLogger.w(STORAGE_TAG, "清理旧整句版本 ${version.version} 失败")
        }
        val rootHoldsVersion = hasDownloadedModelFiles(root, version) &&
            installedModelVersion(root, model, version.version)?.version == version.version
        val migratedRoot = version.version == target.version && dir.isDirectory
        if (!rootHoldsVersion || !(superseded || migratedRoot)) continue
        for (info in version.files) {
            val file = findModelFile(root, version, info.name).takeIf { it.isFile } ?: continue
            val runtimeFile = File(runtime, info.name)
            if (runtimeFile.isFile && isSameStoredFile(file, runtimeFile)) continue
            if (!file.delete()) FileLogger.w(STORAGE_TAG, "清理旧整句文件 ${info.name} 失败")
        }
    }
}
