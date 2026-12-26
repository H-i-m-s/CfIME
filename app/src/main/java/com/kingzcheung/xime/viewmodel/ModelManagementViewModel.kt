package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.model.DownloadMirrors
import com.kingzcheung.xime.model.DownloadRegion
import com.kingzcheung.xime.model.ModelAutoUpdater
import com.kingzcheung.xime.model.ModelCategory
import com.kingzcheung.xime.model.ModelImporter
import com.kingzcheung.xime.model.ModelDownloadState
import com.kingzcheung.xime.model.ModelInfo
import com.kingzcheung.xime.model.ModelManager
import com.kingzcheung.xime.model.ModelVersion
import com.kingzcheung.xime.model.SentenceModelGuarantee
import com.kingzcheung.xime.model.findModelFile
import com.kingzcheung.xime.model.storedVersionDir
import com.kingzcheung.xime.settings.MarketVersionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ModelItemState(
    val model: ModelInfo,
    val isDownloaded: Boolean = false,
    val diskSize: Long = 0,
    val downloadState: ModelDownloadState = ModelDownloadState.Idle,
    /** 本地已下载的模型版本（无则未下载或版本未知） */
    val installedVersion: String? = null,
    /** 输入法目录里和这个候选模型同名、认不出版本的文件（挡着下载的这一版装不上）。 */
    val unknownFiles: List<String> = emptyList(),
    /** 整句档（[CandidateModelCatalog.NGRAM_TIERS]）：这一档当前正在生效（[ModelManager.isNgramActive]）。 */
    val ngramActive: Boolean = false,
    /** 整句档：物理仓库 models/<id>/ 里已下载完整版本号（[ModelManager.storedModelVersion]）；没下或非整句为 null。 */
    val storedVersion: String? = null,
    /** 整句档：现在删这一档会不会被[ModelManager]的保底挡住（[SentenceModelGuarantee.blocksDelete]，IO 线程预计算）；非整句恒 false。 */
    val ngramDeleteBlocked: Boolean = false,
    /** 整句档：本档仓库里所有已完整下载的版本号（含并存的并列子版本，[ModelManager.storedVersions]）；非整句恒空。 */
    val storedVersions: List<String> = emptyList(),
    /** 整句档：当前正在生效的具体版本号（[ModelManager.activeNgramVersion]）；未生效或非整句为 null。 */
    val activeVersion: String? = null,
) {
    /**
     * 是否已有更新：已下载，装着的那版比索引默认版本旧（与自动更新同一套判断，见 [ModelAutoUpdater.isNewer]）；
     * 认不出的版本与并列可选的版本（[ModelVersion.parallel]）不算有更新。
     */
    val hasUpdate: Boolean
        get() {
            if (!isDownloaded || installedVersion == null) return false
            val installed = model.versions.firstOrNull { it.version == installedVersion } ?: return false
            val latest = model.resolvedVersion() ?: return false
            return ModelAutoUpdater.isNewer(model, latest, installed)
        }
}

data class ModelManagementUiState(
    val models: List<ModelItemState> = emptyList(),
    val isLoading: Boolean = true,
    val toastMessage: String? = null,
    /** 当前选中的模型 id → 版本字符串（空表示默认版本） */
    val selectedVersions: Map<String, String> = emptyMap(),
    /** 分类过滤：null 表示全部 */
    val selectedCategory: ModelCategory? = null,
    /** 正在从本机导入模型文件。 */
    val isImporting: Boolean = false,
    /** 点了获取，但目录里有认不出版本的同名文件：等用户确认替换。 */
    val pendingReplace: PendingReplace? = null,
    /** 模型下载线路偏好。 */
    val downloadRegion: DownloadRegion = DownloadRegion.AUTO,
    /** 自动模式下的判断结果：是否按中国大陆线路下载。 */
    val detectedChina: Boolean = false,
) {
    /** 商店里按分类过滤后的模型列表；已全部退役的条目不再提供下载（已下载的仍在模型管理里可删）。 */
    val filteredModels: List<ModelItemState>
        get() = models.filter { it.model.downloadableVersions.isNotEmpty() &&
            (selectedCategory == null || it.model.category == selectedCategory) }
}

/** 获取 [modelId] 前要替换的认不出版本的文件 [files]；[version] 为空时装默认版本。 */
data class PendingReplace(val modelId: String, val modelName: String, val files: List<String>, val version: ModelVersion?)

class ModelManagementViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext

    private val _uiState = MutableStateFlow(ModelManagementUiState(
        downloadRegion = DownloadMirrors.region(context),
        detectedChina = DownloadMirrors.detectChina(context),
    ))
    val uiState: StateFlow<ModelManagementUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            ModelManager.modelsFlow.drop(1).collectLatest { loadModels() }
        }
        viewModelScope.launch {
            var completed = emptySet<String>()
            ModelManager.downloadStates.collectLatest { states ->
                _uiState.update { current ->
                    current.copy(models = current.models.map { item ->
                        val state = states[item.model.id]
                        if (state == null) item else item.copy(downloadState =
                            if (state is ModelDownloadState.Complete) ModelDownloadState.Idle else state)
                    })
                }
                val nowCompleted = states.filterValues { it is ModelDownloadState.Complete }.keys
                if ((nowCompleted - completed).isNotEmpty()) loadModels()
                completed = nowCompleted
            }
        }
        viewModelScope.launch {
            loadModels()
            refreshFromRemote()
        }
        viewModelScope.launch {
            // 后台自动更新、启动时应用等不经过本页下载状态的变化也发这个信号；首次订阅的当前值跳过（已有初始 loadModels）。
            ModelManager.installedRevision.drop(1).collectLatest { loadModels() }
        }
    }

    /** 一个模型此刻在手机上的本地状态；整句档按仓库与生效档算，其他模型照旧。 */
    private data class LocalStatus(
        val downloaded: Boolean,
        val diskSize: Long,
        val installedVersion: String?,
        val ngramActive: Boolean = false,
        val storedVersion: String? = null,
        val ngramDeleteBlocked: Boolean = false,
        val storedVersions: List<String> = emptyList(),
        val activeVersion: String? = null,
    )

    private suspend fun localStatus(model: ModelInfo, recordedVersion: String?): LocalStatus {
        if (model.id in CandidateModelCatalog.NGRAM_TIERS) {
            return withContext(Dispatchers.IO) {
                val list = ModelManager.storedVersions(context, model)
                val activeNow = ModelManager.isNgramActive(context, model.id)
                val activeVer = if (activeNow) ModelManager.activeNgramVersion(context, model.id)?.version else null
                val stored = ModelManager.storedModelVersion(context, model)
                val blocked = SentenceModelGuarantee.blocksDelete(context, model.id)
                // 选中/默认版本优先落在当前生效的那一版；生效版本认不出来时回退到仓库默认版本。
                val activeVersion = activeVer ?: stored?.version?.takeIf { activeNow }
                val installedVersion = activeVer ?: stored?.version
                // 占用按当前生效（或仓库默认）那一版算，并存共享硬链接的另一版不重复计体积。
                val shown = list.firstOrNull { it.version == (activeVer ?: stored?.version) }
                val dir = shown?.let { storedVersionDir(context, model, it) }
                val size = when {
                    shown != null && dir != null -> shown.files.sumOf { info -> findModelFile(dir, shown, info.name).length() }
                    // 完整版安装包自带、只在 rime/ 生效的档没有仓库目录，回退到运行位置的占用。
                    activeNow || list.isNotEmpty() -> ModelManager.getModelSizeOnDisk(context, model.id)
                    else -> 0L
                }
                LocalStatus(
                    downloaded = list.isNotEmpty() || activeVersion != null,
                    diskSize = size,
                    installedVersion = installedVersion,
                    ngramActive = activeNow,
                    storedVersion = stored?.version,
                    ngramDeleteBlocked = blocked,
                    storedVersions = list.map { it.version },
                    activeVersion = activeVersion,
                )
            }
        }
        val downloaded = withContext(Dispatchers.IO) { ModelManager.isModelDownloaded(context, model) }
        val size = if (downloaded) withContext(Dispatchers.IO) { ModelManager.getModelSizeOnDisk(context, model.id) } else 0L
        val installed = if (downloaded) withContext(Dispatchers.IO) {
            ModelManager.installedVersionOf(context, model)?.version
        } ?: recordedVersion else null
        return LocalStatus(downloaded, size, installed)
    }

    private suspend fun loadModels() {
        // 安装包里本来就有的拍照识别引擎、日语词库和引擎（带模型的安装包）不列出来。
        val packaged = withContext(Dispatchers.IO) { com.kingzcheung.xime.model.packagedPacks(context) }
        val allModels = ModelManager.getAllModels().filterNot { it.id in packaged }
        val versions = withContext(Dispatchers.IO) {
            MarketVersionStore.getAllModelVersions(context)
        }
        val items = allModels.map { model ->
            val status = localStatus(model, versions[model.id])
            ModelItemState(
                model = model,
                isDownloaded = status.downloaded,
                diskSize = status.diskSize,
                unknownFiles = if (status.downloaded) emptyList() else withContext(Dispatchers.IO) {
                    ModelManager.unknownRuntimeFiles(context, model)
                },
                installedVersion = status.installedVersion,
                downloadState = ModelManager.downloadStates.value[model.id]
                    ?.takeUnless { it is ModelDownloadState.Complete } ?: ModelDownloadState.Idle,
                ngramActive = status.ngramActive,
                storedVersion = status.storedVersion,
                ngramDeleteBlocked = status.ngramDeleteBlocked,
                storedVersions = status.storedVersions,
                activeVersion = status.activeVersion,
            )
        }
        _uiState.update { it.copy(models = items, isLoading = false) }
    }

    private suspend fun refreshFromRemote() {
        _uiState.update { it.copy(isLoading = true) }
        ModelManager.loadFromRemote(context)
        loadModels()
    }

    fun refresh() {
        // 连点防抖：刷新进行中忽略后续点击（重复拉取网络 index 徒增开销）
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            refreshFromRemote()
        }
    }

    /** 仅重新检查本地下载状态（不重新拉取远程 index），用于从本地管理页返回后同步。 */
    fun refreshDownloadedState() {
        viewModelScope.launch { loadModels() }
    }

    fun selectVersion(modelId: String, version: String) {
        _uiState.update {
            it.copy(selectedVersions = it.selectedVersions + (modelId to version))
        }
    }

    fun selectCategory(category: ModelCategory?) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    /** 切换到一个已下载的整句子版本（同档并列子版本之间也一样）：本地发布运行文件立即生效，不下载、不删另一版。 */
    fun activateNgramVersion(modelId: String, version: String) {
        if (modelId !in CandidateModelCatalog.NGRAM_TIERS) return
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                val activated = ModelManager.activateNgramVersion(context, modelId, version)
                if (activated) {
                    // 与手动装这一版记法一致：特意选旧的非并列版就固定不被自动换掉；并列版本本就不参与自动更新。
                    ModelManager.getModel(modelId)?.let { model ->
                        ModelAutoUpdater.onUserInstalled(context, model, model.versions.firstOrNull { it.version == version })
                    }
                }
                activated
            }
            if (success) {
                selectVersion(modelId, version)
                loadModels()
                _uiState.update { s -> s.copy(toastMessage = "已切换，立即生效") }
            } else {
                loadModels()
                _uiState.update { s -> s.copy(toastMessage = "切换失败，模型文件未改动") }
            }
        }
    }

    /** 删除整句档已下载的某个子版本（正在生效的版本底层会拒绝）；成功后若下拉正选着它则回落到默认版本。 */
    fun deleteNgramVersion(modelId: String, version: String) {
        if (modelId !in CandidateModelCatalog.NGRAM_TIERS) return
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) { ModelManager.deleteNgramVersion(context, modelId, version) }
            if (success) {
                loadModels()
                _uiState.update { s ->
                    val selected = if (s.selectedVersions[modelId] == version) s.selectedVersions - modelId
                        else s.selectedVersions
                    s.copy(selectedVersions = selected, toastMessage = "已删除该版本")
                }
            } else {
                loadModels()
                _uiState.update { s -> s.copy(toastMessage = "删除失败") }
            }
        }
    }

    /** 轻提示一句（如详情页点到还没下载的版本卡），不改选中与高亮。 */
    fun notifyMessage(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    /**
     * [replaceUnknown]：用户在提示框里确认替换认不出版本的同名文件。没确认过、目录里又有这样的文件时，
     * 先弹提示（[pendingReplace]），不直接下载：以前下载完装不上，按钮又回到「获取」，用户看不出原因。
     */
    fun downloadModel(modelId: String, version: ModelVersion? = null, replaceUnknown: Boolean = false) {
        val index = _uiState.value.models.indexOfFirst { it.model.id == modelId }
        if (index < 0) return
        val unknown = _uiState.value.models[index].unknownFiles
        if (!replaceUnknown && unknown.isNotEmpty()) {
            _uiState.update { it.copy(pendingReplace = PendingReplace(modelId,
                it.models[index].model.name, unknown, version)) }
            return
        }

        val model = _uiState.value.models[index].model
        val target = version
            ?: _uiState.value.selectedVersions[modelId]?.let { versionStr ->
                model.versions.firstOrNull { it.version == versionStr }
            }
            ?: model.resolvedVersion()

        viewModelScope.launch {
            updateModelState(index) {
                it.copy(downloadState = ModelDownloadState.Downloading(0f, 0, -1, target?.version))
            }

            var downloadError: String? = null
            ModelManager.downloadModel(context, model, { state ->
                when (state) {
                    is ModelDownloadState.Downloading -> {
                        updateModelState(index) { it.copy(downloadState = state) }
                    }
                    is ModelDownloadState.Error -> {
                        downloadError = state.message
                        updateModelState(index) { it.copy(downloadState = state) }
                    }
                    else -> {}
                }
            }, target, replaceUnknown = replaceUnknown)

            if (downloadError != null) {
                // 失败原因留在按钮和详情页上，再弹一句：以前这里改回空闲，按钮回到「获取」，看不出发生了什么。
                val unknownNow = withContext(Dispatchers.IO) {
                    ModelManager.unknownRuntimeFiles(context, _uiState.value.models[index].model)
                }
                updateModelState(index) { it.copy(unknownFiles = unknownNow) }
                _uiState.update { s -> s.copy(toastMessage = downloadError) }
            } else if (modelId in CandidateModelCatalog.NGRAM_TIERS) {
                // 整句档：仓库里有完整下载就算已下载（运行位置可能是别的档），生效状态一并读出来。
                val status = localStatus(_uiState.value.models[index].model, recordedVersion = null)
                updateModelState(index) {
                    it.copy(
                        isDownloaded = status.downloaded,
                        diskSize = status.diskSize,
                        installedVersion = status.installedVersion,
                        ngramActive = status.ngramActive,
                        storedVersion = status.storedVersion,
                        ngramDeleteBlocked = status.ngramDeleteBlocked,
                        storedVersions = status.storedVersions,
                        activeVersion = status.activeVersion,
                        downloadState = ModelDownloadState.Idle,
                        unknownFiles = if (status.downloaded) emptyList() else it.unknownFiles,
                    )
                }
                if (status.downloaded) {
                    // 特意装了旧版本就固定在这一版，不被自动更新换掉；装最新版时解除。
                    withContext(Dispatchers.IO) {
                        val model = _uiState.value.models[index].model
                        ModelAutoUpdater.onUserInstalled(context, model,
                            model.versions.firstOrNull { it.version == status.installedVersion })
                    }
                    // 整句档装好后键盘马上换上（RimeEngine.reloadT9ModelIfChanged）。
                    _uiState.update { s -> s.copy(toastMessage = if (status.ngramActive) "已安装，已生效" else "已安装") }
                }
            } else {
                val downloaded = withContext(Dispatchers.IO) {
                    ModelManager.isModelDownloaded(context, modelId)
                }
                val size = if (downloaded) {
                    withContext(Dispatchers.IO) {
                        ModelManager.getModelSizeOnDisk(context, modelId)
                    }
                } else 0L
                // 版本由 ModelManager 与最终安装一起记录，UI 不在删除后补写旧下载版本。
                val actualVersion = if (downloaded) withContext(Dispatchers.IO) {
                    MarketVersionStore.getModelVersion(context, modelId)
                } else null
                updateModelState(index) {
                    it.copy(
                        isDownloaded = downloaded,
                        diskSize = size,
                        installedVersion = actualVersion,
                        downloadState = ModelDownloadState.Idle,
                        unknownFiles = if (downloaded) emptyList() else it.unknownFiles,
                    )
                }
                if (downloaded) {
                    // 特意装了旧版本就固定在这一版，不被自动更新换掉；装最新版时解除。
                    withContext(Dispatchers.IO) {
                        val model = _uiState.value.models[index].model
                        ModelAutoUpdater.onUserInstalled(context, model,
                            model.versions.firstOrNull { it.version == actualVersion })
                    }
                    val message = if (ModelManager.getModel(modelId)?.category == ModelCategory.CANDIDATE)
                        "已安装，重新启动输入法后生效" else "模型下载完成"
                    _uiState.update { s -> s.copy(toastMessage = message) }
                }
            }
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                ModelManager.deleteModel(context, modelId)
            }
            if (success) {
                withContext(Dispatchers.IO) {
                    MarketVersionStore.removeModelVersion(context, modelId)
                    ModelAutoUpdater.onUserDeleted(context, modelId)
                }
                // 删掉一档可能改变其他整句档的生效与占用：整表重读，不只改这一条。
                loadModels()
                _uiState.update { s ->
                    s.copy(selectedVersions = s.selectedVersions - modelId, toastMessage = "模型已删除")
                }
            } else {
                // 以前删不掉时什么都不提示，看起来像按钮没反应。
                _uiState.update { s -> s.copy(toastMessage = "删除失败") }
            }
        }
    }

    /** 提示框里点了「替换」：下载并换掉认不出版本的同名文件。 */
    fun confirmReplace() {
        val pending = _uiState.value.pendingReplace ?: return
        _uiState.update { it.copy(pendingReplace = null) }
        downloadModel(pending.modelId, pending.version, replaceUnknown = true)
    }

    fun dismissReplace() {
        _uiState.update { it.copy(pendingReplace = null) }
    }

    /** 模型管理里删掉认不出版本的同名文件（用户已确认）。 */
    fun deleteUnknownFiles(modelId: String) {
        val model = ModelManager.getModel(modelId) ?: return
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) { ModelManager.deleteUnknownRuntimeFiles(context, model) }
            loadModels()
            _uiState.update { s -> s.copy(toastMessage = if (success) "已删除" else "删除失败") }
        }
    }

    fun setDownloadRegion(region: DownloadRegion) {
        DownloadMirrors.setRegion(context, region)
        _uiState.update { it.copy(downloadRegion = region) }
    }

    /** 从选中的文件、整合包或文件夹导入；按哈希自动认出属于哪个模型。 */
    fun importDocuments(uris: List<Uri>) = runImport { ModelImporter.importDocuments(context, uris) }

    fun importTree(treeUri: Uri) = runImport { ModelImporter.importTree(context, treeUri) }

    private fun runImport(block: suspend () -> ModelImporter.Report) {
        if (_uiState.value.isImporting) return
        _uiState.update { it.copy(isImporting = true) }
        viewModelScope.launch {
            val message = try { block().message() } catch (e: Exception) { "导入失败：${e.message}" }
            loadModels()
            _uiState.update { it.copy(isImporting = false, toastMessage = message) }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun updateModelState(index: Int, transform: (ModelItemState) -> ModelItemState) {
        _uiState.update { state ->
            val updated = state.models.toMutableList()
            updated[index] = transform(updated[index])
            state.copy(models = updated)
        }
    }
}
