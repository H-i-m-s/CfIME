package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.CellDictionaryManager
import com.kingzcheung.xime.settings.CellDictionaryOffer
import com.kingzcheung.xime.settings.CellDictionaryState
import com.kingzcheung.xime.settings.CellDictionaryStore
import com.kingzcheung.xime.settings.CellWordAutoUpdate
import com.kingzcheung.xime.settings.DictionaryExport
import com.kingzcheung.xime.settings.DictionaryExportSources
import com.kingzcheung.xime.settings.InstalledCellDictionary
import com.kingzcheung.xime.settings.PinyinAnnotation
import com.kingzcheung.xime.settings.SchemaManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class CellDictionaryUiState(
    val dictionaries: CellDictionaryState = CellDictionaryState(),
    val busy: Boolean = true,
    val message: String? = null,
    val error: Boolean = false,
    val autoUpdate: Boolean = true,
)

class CellDictionaryViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val store = CellDictionaryManager.store(context)
    private val state = MutableStateFlow(CellDictionaryUiState())
    val uiState = state.asStateFlow()

    init {
        state.update { it.copy(autoUpdate = CellWordAutoUpdate.isEnabled(context)) }
        work("读取词库…", initially = true) { null }
    }

    fun setAutoUpdate(enabled: Boolean) {
        if (enabled && !CellDictionaryManager.canDownload(context)) {
            state.update { it.copy(autoUpdate = false, message = CellDictionaryManager.NETWORK_UNAVAILABLE, error = true) }
            return
        }
        CellWordAutoUpdate.setEnabled(context, enabled)
        state.update { it.copy(autoUpdate = enabled) }
    }

    /** 开关的保存排队写，下载、导入、应用等等它们写完再读，读到的一定是最后拨的样子。 */
    private val writes = Mutex()

    private fun work(message: String, initially: Boolean = false, action: suspend () -> String?) {
        if (state.value.busy && !initially) return
        state.update { it.copy(busy = true, message = message, error = false) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { writes.withLock { action() to store.read() } }
                state.update { it.copy(dictionaries = result.second, message = result.first, error = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.update { it.copy(message = error.message ?: "操作失败，请重试", error = true) }
            } finally { state.update { it.copy(busy = false) } }
        }
    }

    fun download(offer: CellDictionaryOffer) = work("正在下载 ${offer.name}…") {
        val installed = store.install(CellDictionaryManager.download(context, offer), offer)
        store.select(installed.id, true)
        "已下载，点「应用更改」后生效"
    }

    fun import(uri: Uri) = importFiles(listOf(uri))

    /**
     * 多选或单文件导入。只选了一个文件且给了 [singleCustomName] 时用它作名字，
     * 否则一律按各自的文件名命名；单个文件失败不影响其余文件。
     */
    fun importFiles(uris: List<Uri>, singleCustomName: String? = null) = work("正在导入词库…") {
        importPending(uris.map { PendingImport(it, fileNameOf(it)) }, singleCustomName)
    }

    /** 文件夹导入：子文件夹里也找，只收认得的词库后缀。 */
    fun importTree(treeUri: Uri) = work("正在导入词库…") {
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val files = collectTreeFiles(treeUri)
        if (files.isEmpty()) return@work "所选文件夹里没有找到支持的词库文件（支持 .scel、.txt、.dict.yaml、.json、.zip、.dctx）"
        importPending(files, singleCustomName = null)
    }

    private data class PendingImport(val uri: Uri, val fileName: String)

    private fun importPending(items: List<PendingImport>, singleCustomName: String?): String {
        if (items.isEmpty()) return "没有选择要导入的文件"
        // 没写拼音的词按这台手机上的内置词库注音（1.16）；还没部署过词库时照旧跳过。
        val annotator = PinyinAnnotation.fromRimeDir(SchemaManager.getRimeDir(context))
        val customName = CellDictionaryStore.cleanDisplayName(singleCustomName)
            .takeIf { items.size == 1 && it.isNotEmpty() }
        val imported = ArrayList<InstalledCellDictionary>()
        val failed = ArrayList<Pair<String, String>>()
        items.forEachIndexed { index, item ->
            val name = customName ?: CellDictionaryStore.defaultNameFromFileName(item.fileName)
            state.update { it.copy(message = "正在导入第 ${index + 1} / ${items.size} 个：$name") }
            runCatching {
                val entry = requireNotNull(context.contentResolver.openInputStream(item.uri)) { "无法打开文件" }
                    .use { store.installFile(it, annotator, customName = name) }
                store.select(entry.id, true)
                entry
            }.onSuccess { imported += it }.onFailure { error ->
                if (error is CancellationException) throw error
                failed += item.fileName to (error.message?.takeIf { it.isNotBlank() } ?: "导入失败")
            }
        }
        if (items.size == 1 && imported.size == 1) {
            val entry = imported.single()
            val skipped = buildString {
                if (entry.annotated > 0) append("，其中 ${entry.annotated} 个没写拼音，按内置词库注上")
                if (entry.known > 0) append("，${entry.known} 个单字内置词库里已有")
                if (entry.skipped > 0) append("，跳过 ${entry.skipped} 行（读不出拼音）")
            }
            val total = entry.count + entry.english + entry.stroke
            // 笔画词库的词（「词 笔画编码」）只给笔画输入用，拼音打不出来，说清楚（11-19）。
            return if (entry.stroke > 0) "已导入「${entry.name}」$total 个词$skipped，其中 ${entry.stroke} 个笔画编码的词只给笔画输入用，点「应用更改」后生效"
            else "已导入「${entry.name}」$total 个词$skipped，点「应用更改」后生效"
        }
        if (imported.isEmpty()) throw IllegalArgumentException("词库未能导入：${failureSummary(failed)}")
        return buildString {
            append("已导入 ${imported.size} 个词库")
            if (failed.isNotEmpty()) append("，${failed.size} 个未能导入：${failureSummary(failed)}")
            append("，点「应用更改」后生效")
        }
    }

    private fun failureSummary(failed: List<Pair<String, String>>): String =
        failed.take(3).joinToString("；") { (name, reason) -> "$name（$reason）" } +
            if (failed.size > 3) " 等" else ""

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun fileNameOf(uri: Uri): String =
        (queryDisplayName(uri) ?: uri.lastPathSegment)?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.takeIf { it.isNotBlank() } ?: "本地词库"

    private fun collectTreeFiles(treeUri: Uri): List<PendingImport> {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        val found = ArrayList<PendingImport>()
        collectTree(treeUri, DocumentsContract.getDocumentId(root), 0, found)
        return found
    }

    private fun collectTree(treeUri: Uri, documentId: String, depth: Int, found: MutableList<PendingImport>) {
        if (depth > MAX_TREE_DEPTH) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val cursor = runCatching {
            context.contentResolver.query(children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ), null, null, null)
        }.getOrNull() ?: return
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) collectTree(treeUri, id, depth + 1, found)
                else if (CellDictionaryStore.isLikelyDictionaryFileName(name))
                    found += PendingImport(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name)
            }
        }
    }

    /** 改名只动显示名，不用重新部署；界面直接按新名字显示。 */
    fun rename(id: String, newName: String) = work("正在重命名…") {
        val entry = store.rename(id, newName)
        "已重命名为「${entry.name}」，无需重新应用即可显示"
    }

    /** 导出词库：[source] 为 null 时是当前方案学到的词，否则是这个导入的词库；写进用户选好的 [uri]。 */
    fun export(uri: Uri, source: String?, format: DictionaryExport.Format) = work("正在导出词库…") {
        val (name, words) = if (source == null) "我学到的词" to DictionaryExportSources.userWords(context)
        else (store.read().installed.firstOrNull { it.id == source }?.name ?: "导入的词库") to
            DictionaryExportSources.packWords(store, source)
        require(words.isNotEmpty()) { "没有可导出的词" }
        val result = DictionaryExport.write(format, name, words)
        require(result.written > 0) {
            if (words.any { it.code.isBlank() } && !DictionaryExport.keepsEnglish(format))
                "没有能导出的词：英文词请导出成「文本」或「Rime 词典」"
            else "没有能导出的词：只导出两个字以上、带拼音的词"
        }
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "无法写入文件" }.use { it.write(result.bytes) }
        val skipped = if (result.skipped > 0) "，跳过 ${result.skipped} 条（单字、整句或拼音对不上）" else ""
        "已导出 ${result.written} 个词$skipped"
    }

    /**
     * 拨开关只记下选择：页面立刻按新选择显示，后台写入，不进忙碌状态、不出「保存…」提示。
     * 以前每拨一下都插一行进度条和提示再删掉、英文候选开关下多一行「正在处理词库」，整页跟着上下跳。
     */
    private fun saveChoice(change: (CellDictionaryState) -> CellDictionaryState, write: () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(dictionaries = change(it.dictionaries)) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { writes.withLock { write() } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val actual = runCatching { withContext(Dispatchers.IO) { store.read() } }.getOrNull()
                state.update { it.copy(dictionaries = actual ?: it.dictionaries,
                    message = error.message ?: "保存失败，请重试", error = true) }
            }
        }
    }

    fun select(id: String, selected: Boolean) = saveChoice(
        { it.copy(selected = if (selected) it.selected + id else it.selected - id) }) { store.select(id, selected) }

    fun selectEnglish(selected: Boolean) = saveChoice({ it.copy(selectedEnglish = selected) }) {
        store.selectEnglish(selected)
    }

    fun checkWordUpdates() = work("正在检查词库更新…") {
        if (CellDictionaryManager.checkWordUpdates(context)) "词库更新已下载，点「应用更改」后生效"
        else if (store.read().pending) "没有更新的词表，已有更改尚未应用"
        else "词库已是最新"
    }

    fun remove(id: String) = work("删除词库…") {
        store.remove(id)
        "已删除"
    }

    fun apply() = work("正在应用词库，输入法会短暂暂停…") {
        RimeConfigHelper.applyCellDictionaries(context)
        "词库更改已生效"
    }

    private companion object {
        /** 子文件夹递归得有个上限，防止异常循环。 */
        const val MAX_TREE_DEPTH = 16
    }
}
