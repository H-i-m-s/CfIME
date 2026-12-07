package com.kingzcheung.xime.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.NoCodePhraseStore
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.PhraseGroup
import com.kingzcheung.xime.settings.PhraseGroups
import com.kingzcheung.xime.settings.PhraseLineBreaks
import com.kingzcheung.xime.settings.PhraseSave
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.RimeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CustomPhraseUiState(
    /** 短语表的行在前、没填编码的在后（后者的 code 是空串，见 [codedCount]）。 */
    val entries: List<DictEntry> = emptyList(),
    /** 前几条是短语表的行；这之后的是没填编码的（旁挂文件）。 */
    val codedCount: Int = 0,
    /** 列表里的组：内容相同的行合成一组，编辑、删除都按组来（见 [PhraseGroups.group]）。 */
    val groups: List<PhraseGroup> = emptyList(),
    val filteredGroups: List<PhraseGroup> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val showAddDialog: Boolean = false,
    val showEditDialog: Boolean = false,
    /** 正在编辑的那一组占的行（在 [entries] 里的位置）；空＝没在编辑。 */
    val editRows: List<Int> = emptyList(),
    /** 正在编辑的这组有没有编码：没有的话权重和固定位不显示（它的编码是按读音算的）。 */
    val editCoded: Boolean = false,
    val editWord: String = "",
    val editCode: String = "",
    val editWeight: String = "",
    /** 编辑框里的「固定在第几位」，空＝不固定。 */
    val editPlace: String = "",
    /** 固定的词（长按候选固定的、短语填了第几位的），按编码排。 */
    val pins: List<PinnedWord> = emptyList(),
    /** 点了取消、还没写进引擎的固定：列表里先当它没了，3 秒内点撤回就整笔不算（见 [stageUnpin]）。 */
    val pendingUnpins: List<PinnedWord> = emptyList(),
    /** 从文件导入短语以后的结果（#298）；没导入过是 null。 */
    val importMessage: String? = null,
)

/** 一条固定：编码（九键是数字）、词、第几位（0 排第一）。 */
data class PinnedWord(val code: String, val word: String, val place: Int)

/** 「固定在第几位」能填的范围，和引擎（candidate_pins.h kMaxPlace）一致。 */
internal const val MAX_PHRASE_PLACE = 27

/** 编辑框里的位置：1…[MAX_PHRASE_PLACE] 才算，其它（空、0、太大、不是数字）都是不固定。 */
internal fun phrasePlace(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..MAX_PHRASE_PLACE }

class CustomPhraseViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private var schemaId: String? = null

    private val _uiState = MutableStateFlow(CustomPhraseUiState())
    val uiState: StateFlow<CustomPhraseUiState> = _uiState.asStateFlow()

    fun setSchema(id: String?) {
        if (schemaId == id) return
        schemaId = id
        loadEntries()
    }

    /** The phrases every keyboard shares (custom_phrase.txt); saving applies them to all enabled schemas. */
    fun loadShared() {
        schemaId = null
        loadEntries()
    }

    private fun loadEntries() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val (coded, noCode) = withContext(Dispatchers.IO) {
                PersonalDictManager.loadCustomPhrases(context, schemaId) to NoCodePhraseStore.load(context)
            }
            val entries = coded + noCode.map { DictEntry(it, "") }
            _uiState.update {
                it.copy(isLoading = false, searchQuery = "").withEntries(entries, coded.size)
            }
            loadPins()
        }
    }

    /** 换了一份列表：重新分组，搜索框里的字照旧。 */
    private fun CustomPhraseUiState.withEntries(entries: List<DictEntry>, codedCount: Int): CustomPhraseUiState {
        val groups = PhraseGroups.group(entries, codedCount)
        return copy(entries = entries, codedCount = codedCount, groups = groups,
            filteredGroups = PhraseGroups.search(groups, searchQuery))
    }

    /** 固定的词从引擎读（cyime_pins.txt 由引擎管，长按固定和这里改的是同一份）。读不到就空着。 */
    private suspend fun loadPins() {
        val pins = withContext(Dispatchers.IO) {
            try {
                if (!RimeConfigHelper.prepareEngine(context)) return@withContext null
                RimeEngine.getInstance().listPins().map { PinnedWord(it.code, it.text, it.place) }
                    .sortedWith(compareBy({ it.code }, { it.place }))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
        } ?: return
        _uiState.update { it.copy(pins = pins) }
    }

    private fun pinKey(code: String) = code.trim().filterNot { it == ' ' || it == '\'' }

    /** 这一组的编码里有没有固定过（按编码查固定的词）；没固定过是 false。 */
    private fun isPinned(word: String?, codes: List<String>): Boolean {
        if (word == null) return false
        val pins = _uiState.value.pins
        return codes.any { code -> pins.any { it.word == word && it.code == pinKey(code) } }
    }

    /** 这条短语现在固定在第几位（按第一个编码查）；没固定是 null。 */
    private fun placeOf(word: String, code: String?): Int? {
        if (code == null) return null
        val key = pinKey(code)
        return _uiState.value.pins.firstOrNull { it.word == word && it.code == key }?.place?.takeIf { it > 0 }
    }

    /**
     * 这一组的「固定在第几位」：旧的（改了或删了）在各键盘编码下的固定先取消，新的有位置就按每个编码固定。
     * 没有填过位置的短语不碰引擎。
     */
    private suspend fun applyPlace(
        oldWord: String?,
        oldCodes: List<String>,
        newWord: String?,
        newCodes: List<String>,
        place: Int?,
    ) {
        val oldPinned = isPinned(oldWord, oldCodes)
        val pinning = newWord != null && place != null && newCodes.isNotEmpty()
        if (!oldPinned && !pinning) return
        withContext(Dispatchers.IO) {
            try {
                if (!RimeConfigHelper.prepareEngine(context)) return@withContext
                val engine = RimeEngine.getInstance()
                if (oldWord != null && oldPinned)
                    oldCodes.forEach { code ->
                        PersonalDictManager.phraseTypedCodes(context, code).forEach { engine.unpinCode(it, oldWord) }
                    }
                if (newWord != null && place != null)
                    newCodes.forEach { code ->
                        PersonalDictManager.phraseTypedCodes(context, code).forEach { engine.pinCode(it, newWord, place) }
                    }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }
        loadPins()
    }

    /**
     * 取消固定的第一步：这一笔先放进「待生效」，界面立刻当它已经没了，引擎文件一个字节都不动；
     * 3 秒内点撤回就整个作废。上一笔还没到期就又取消了一笔的话，上一笔立刻落地，提示条换成新的。
     */
    fun stageUnpin(pins: List<PinnedWord>) {
        if (pins.isEmpty()) return
        commitUnpin()
        _uiState.update { it.copy(pendingUnpins = pins) }
    }

    /** 点撤回：这一笔整个不算，行回到原位。 */
    fun undoUnpin() {
        if (_uiState.value.pendingUnpins.isEmpty()) return
        _uiState.update { it.copy(pendingUnpins = emptyList()) }
    }

    /** 待生效的取消现在写进引擎（3 秒到期、离开页面、又取消了一笔），然后按引擎重读一遍固定列表。 */
    fun commitUnpin() {
        val pending = _uiState.value.pendingUnpins
        if (pending.isEmpty()) return
        val gone = pending.toSet()
        // 先从列表里去掉：引擎写完再读回来之前，那几行不再闪一下。
        _uiState.update { it.copy(pendingUnpins = emptyList(), pins = it.pins.filterNot { pin -> pin in gone }) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    if (RimeConfigHelper.prepareEngine(context)) {
                        val engine = RimeEngine.getInstance()
                        pending.forEach { engine.unpinCode(it.code, it.word) }
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            loadPins()
        }
    }

    /**
     * 把算好的结果写回两个文件：短语表变了才重写、才重新部署（和以前改编码之后一样），旁挂文件变了才重写。
     * 返回 [word] 这一组保存后的样子（删光了就是 null）。
     */
    private suspend fun applySave(state: CustomPhraseUiState, save: PhraseSave, word: String): PhraseGroup? {
        val oldCoded = state.entries.take(state.codedCount)
        val oldNoCode = state.entries.drop(state.codedCount).map { it.word }
        val tableChanged = save.coded != oldCoded
        val fileChanged = save.noCode != oldNoCode
        if (tableChanged || fileChanged) {
            withContext(Dispatchers.IO) {
                if (tableChanged) PersonalDictManager.saveCustomPhrases(context, schemaId, save.coded)
                if (fileChanged) NoCodePhraseStore.save(context, save.noCode)
            }
            val entries = save.coded + save.noCode.map { DictEntry(it, "") }
            _uiState.update { it.withEntries(entries, save.coded.size) }
        }
        if (tableChanged) withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
        return _uiState.value.groups.firstOrNull { it.word == word }
    }

    /**
     * 加一条短语。编码框里可以用斜杠分隔写多个编码，它们都进短语表，共用一个内容。
     * 编码留空就是不填编码的短语：只有内容，靠读音进候选，写进旁挂文件（[NoCodePhraseStore]）。
     * 内容已经有的，新编码并进那一组，原来的编码不丢。
     */
    fun addEntry(word: String, code: String, weight: Int? = null, place: Int? = null) {
        val trimmedWord = word.trim()
        if (trimmedWord.isEmpty()) return
        val stored = PhraseLineBreaks.stored(trimmedWord)
        val codes = PhraseGroups.splitCodes(code)
        viewModelScope.launch {
            val state = _uiState.value
            val before = state.groups.firstOrNull { it.word == stored }
            val save = PhraseGroups.add(state.entries, state.codedCount, stored, codes, weight)
            val after = applySave(state, save, stored) ?: return@launch
            applyPlace(before?.word, before?.codes.orEmpty(), after.word, after.codes, place)
        }
    }

    /** 从文件批量导入短语（#298），格式见 [com.kingzcheung.xime.settings.PhraseImport]。已有的不重复加。 */
    fun importPhrases(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()?.let(com.kingzcheung.xime.settings.PhraseImport::parse)
            }
            if (result == null) {
                _uiState.update { it.copy(importMessage = "无法打开文件") }
                return@launch
            }
            val state = _uiState.value
            val current = state.entries.take(state.codedCount)
            val added = com.kingzcheung.xime.settings.PhraseImport.merge(current, result.entries)
            if (added.isNotEmpty()) {
                val coded = current + added
                withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, coded) }
                _uiState.update {
                    it.withEntries(coded + it.entries.drop(it.codedCount), coded.size)
                }
                withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            }
            _uiState.update {
                it.copy(importMessage = com.kingzcheung.xime.settings.PhraseImport.message(
                    added.size, result.entries.size - added.size, result.skipped))
            }
        }
    }

    /** 导出我的短语：和导入同一种格式（[com.kingzcheung.xime.settings.PhraseImport.export]），再导入能原样还原。 */
    fun exportPhrases(uri: android.net.Uri) {
        viewModelScope.launch {
            val entries = _uiState.value.entries
            val ok = withContext(Dispatchers.IO) {
                val text = com.kingzcheung.xime.settings.PhraseImport.export(entries) { entry ->
                    placeOf(entry.word, entry.code)
                }
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")
                        ?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            _uiState.update {
                it.copy(importMessage = if (ok) "已导出 ${entries.size} 条短语" else "无法写入文件")
            }
        }
    }

    /**
     * 编辑这一组：编码以框里填的为准（覆盖，不是并集）。框里清空就变成无编码短语，搬进旁挂文件；
     * 原来无编码的填上编码就搬进短语表。权重按一个值写到这一组的每一行，固定位写到每个编码上。
     */
    fun updateGroup(rows: List<Int>, word: String, code: String, weight: Int? = null, place: Int? = null) {
        val trimmedWord = word.trim()
        if (trimmedWord.isEmpty()) return
        val stored = PhraseLineBreaks.stored(trimmedWord)
        val codes = PhraseGroups.splitCodes(code)
        viewModelScope.launch {
            val state = _uiState.value
            val old = state.groups.firstOrNull { it.rows == rows } ?: return@launch
            val save = PhraseGroups.rewrite(state.entries, state.codedCount, old.rows, stored, codes, weight)
            val after = applySave(state, save, stored) ?: return@launch
            applyPlace(old.word, old.codes, after.word, after.codes, place)
        }
    }

    /** 删除整组：短语表和旁挂文件里属于这一组的行都删掉。 */
    fun deleteGroup(rows: List<Int>) {
        viewModelScope.launch {
            val state = _uiState.value
            val old = state.groups.firstOrNull { it.rows == rows } ?: return@launch
            applySave(state, PhraseGroups.remove(state.entries, state.codedCount, old.rows), old.word)
            applyPlace(old.word, old.codes, null, emptyList(), null)
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update {
            it.copy(searchQuery = query, filteredGroups = PhraseGroups.search(it.groups, query))
        }
    }

    fun clearSearch() {
        setSearchQuery("")
    }

    fun showAddDialog() {
        _uiState.update { it.copy(showAddDialog = true, editWord = "", editCode = "", editWeight = "", editPlace = "",
            editRows = emptyList(), editCoded = true) }
    }

    fun hideAddDialog() {
        _uiState.update { it.copy(showAddDialog = false) }
    }

    fun showEditDialog() {
        _uiState.update { it.copy(showEditDialog = true) }
    }

    fun hideEditDialog() {
        _uiState.update { it.copy(showEditDialog = false) }
    }

    /** 编辑框里放这一组的全部编码（斜杠并排）和第一个编码的权重、固定位。 */
    fun setEditing(group: PhraseGroup) {
        _uiState.update { it.copy(
            editRows = group.rows,
            editCoded = group.coded,
            // 编辑框里是真的换行，存的时候再换成 U+2028。
            editWord = PhraseLineBreaks.typed(group.word),
            editCode = group.codeText,
            editWeight = group.weight?.toString() ?: "",
            editPlace = placeOf(group.word, group.codes.firstOrNull())?.toString() ?: ""
        ) }
    }

    fun setEditWord(word: String) {
        _uiState.update { it.copy(editWord = word) }
    }

    fun setEditCode(code: String) {
        _uiState.update { it.copy(editCode = code) }
    }

    fun setEditWeight(weight: String) {
        _uiState.update { it.copy(editWeight = weight) }
    }

    fun setEditPlace(place: String) {
        _uiState.update { it.copy(editPlace = place.filter(Char::isDigit).take(2)) }
    }
}
