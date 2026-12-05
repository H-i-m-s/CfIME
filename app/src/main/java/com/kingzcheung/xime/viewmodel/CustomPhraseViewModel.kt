package com.kingzcheung.xime.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.NoCodePhraseStore
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.PhraseLineBreaks
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.RimeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class CustomPhraseUiState(
    /** 编码短语在前、没填编码的在后（后者的 code 是空串，见 [codedCount]）。 */
    val entries: List<DictEntry> = emptyList(),
    /** 前几条是编码短语；这之后的是没填编码的（旁挂文件）。 */
    val codedCount: Int = 0,
    val filteredEntries: List<DictEntry> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val showAddDialog: Boolean = false,
    val showEditDialog: Boolean = false,
    val editIndex: Int = -1,
    val editWord: String = "",
    val editCode: String = "",
    val editWeight: String = "",
    /** 编辑框里的「固定在第几位」，空＝不固定。 */
    val editPlace: String = "",
    /** 固定的词（长按候选固定的、短语填了第几位的），按编码排。 */
    val pins: List<PinnedWord> = emptyList(),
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
                it.copy(
                    entries = entries,
                    codedCount = coded.size,
                    filteredEntries = filterEntries(entries, ""),
                    searchQuery = "",
                    isLoading = false
                )
            }
            loadPins()
        }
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

    /** 这条短语现在固定在第几位（按原编码查）；没固定是 null。 */
    private fun placeOf(entry: DictEntry): Int? =
        _uiState.value.pins.firstOrNull { it.word == entry.word && it.code == pinKey(entry.code) }?.place?.takeIf { it > 0 }

    /**
     * 短语的「固定在第几位」：旧的那条（改了或删了）在各键盘编码下的固定先取消，新的有位置就按各键盘编码固定。
     * 没有填过位置的短语不碰引擎。
     */
    private suspend fun applyPlace(old: DictEntry?, new: DictEntry?, place: Int?) {
        val oldPinned = old != null && placeOf(old) != null
        if (!oldPinned && (new == null || place == null)) return
        withContext(Dispatchers.IO) {
            try {
                if (!RimeConfigHelper.prepareEngine(context)) return@withContext
                val engine = RimeEngine.getInstance()
                if (old != null && oldPinned)
                    PersonalDictManager.phraseTypedCodes(context, old.code).forEach { engine.unpinCode(it, old.word) }
                if (new != null && place != null)
                    PersonalDictManager.phraseTypedCodes(context, new.code).forEach { engine.pinCode(it, new.word, place) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }
        loadPins()
    }

    /** 固定的词那一组里点「取消」。 */
    fun unpin(pin: PinnedWord) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    if (RimeConfigHelper.prepareEngine(context)) RimeEngine.getInstance().unpinCode(pin.code, pin.word)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            loadPins()
        }
    }

    /** 编码留空就是不填编码的短语：只有内容，靠读音进候选，写进旁挂文件（[NoCodePhraseStore]），不进 Rime 的短语表。 */
    fun addEntry(word: String, code: String, weight: Int? = null, place: Int? = null) {
        val trimmedWord = word.trim()
        if (trimmedWord.isEmpty()) return
        val trimmedCode = code.trim()
        if (trimmedCode.isEmpty()) {
            addNoCodeEntry(trimmedWord)
            return
        }
        viewModelScope.launch {
            val state = _uiState.value
            val coded = state.entries.take(state.codedCount)
            val entry = DictEntry(PhraseLineBreaks.stored(trimmedWord), trimmedCode, weight)
            withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, coded + entry) }
            val updated = coded + entry + state.entries.drop(state.codedCount)
            _uiState.update {
                it.copy(entries = updated, codedCount = state.codedCount + 1,
                    filteredEntries = filterEntries(updated, it.searchQuery))
            }
            withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            applyPlace(null, entry, place)
        }
    }

    /** 没填编码的只存内容，权重和「固定在第几位」对它不生效，不写进去。 */
    private fun addNoCodeEntry(word: String) {
        viewModelScope.launch {
            val state = _uiState.value
            val coded = state.entries.take(state.codedCount)
            val noCode = state.entries.drop(state.codedCount) + DictEntry(PhraseLineBreaks.stored(word), "")
            withContext(Dispatchers.IO) { NoCodePhraseStore.save(context, noCode.map { it.word }) }
            val updated = coded + noCode
            _uiState.update {
                it.copy(entries = updated, filteredEntries = filterEntries(updated, it.searchQuery))
            }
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
                    val updated = coded + it.entries.drop(it.codedCount)
                    it.copy(entries = updated, codedCount = coded.size,
                        filteredEntries = filterEntries(updated, it.searchQuery))
                }
                withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            }
            _uiState.update {
                it.copy(importMessage = com.kingzcheung.xime.settings.PhraseImport.message(
                    added.size, result.entries.size - added.size, result.skipped))
            }
        }
    }

    fun updateEntry(index: Int, word: String, code: String, weight: Int? = null, place: Int? = null) {
        val trimmedWord = word.trim()
        if (trimmedWord.isEmpty()) return
        val trimmedCode = code.trim()
        viewModelScope.launch {
            val state = _uiState.value
            if (index < 0 || index >= state.entries.size) return@launch
            // 没填编码的只改内容：编码、权重、第几位都不写。
            if (index >= state.codedCount) {
                val coded = state.entries.take(state.codedCount)
                val noCode = state.entries.drop(state.codedCount).toMutableList()
                noCode[index - state.codedCount] = DictEntry(PhraseLineBreaks.stored(trimmedWord), "")
                withContext(Dispatchers.IO) { NoCodePhraseStore.save(context, noCode.map { it.word }) }
                val updated = coded + noCode
                _uiState.update {
                    it.copy(entries = updated, filteredEntries = filterEntries(updated, it.searchQuery))
                }
                return@launch
            }
            if (trimmedCode.isEmpty()) return@launch
            val coded = state.entries.take(state.codedCount).toMutableList()
            val old = coded[index]
            val entry = DictEntry(PhraseLineBreaks.stored(trimmedWord), trimmedCode, weight)
            coded[index] = entry
            withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, coded) }
            val updated = coded + state.entries.drop(state.codedCount)
            _uiState.update {
                it.copy(entries = updated, filteredEntries = filterEntries(updated, it.searchQuery))
            }
            withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            applyPlace(old, entry, place)
        }
    }

    fun deleteEntry(index: Int) {
        viewModelScope.launch {
            val state = _uiState.value
            if (index < 0 || index >= state.entries.size) return@launch
            if (index >= state.codedCount) {
                val coded = state.entries.take(state.codedCount)
                val noCode = state.entries.drop(state.codedCount).toMutableList()
                noCode.removeAt(index - state.codedCount)
                withContext(Dispatchers.IO) { NoCodePhraseStore.save(context, noCode.map { it.word }) }
                val updated = coded + noCode
                _uiState.update {
                    it.copy(entries = updated, filteredEntries = filterEntries(updated, it.searchQuery))
                }
                return@launch
            }
            val coded = state.entries.take(state.codedCount).toMutableList()
            val old = coded.removeAt(index)
            withContext(Dispatchers.IO) { PersonalDictManager.saveCustomPhrases(context, schemaId, coded) }
            val updated = coded + state.entries.drop(state.codedCount)
            _uiState.update {
                it.copy(entries = updated, codedCount = coded.size, filteredEntries = filterEntries(updated, it.searchQuery))
            }
            withContext(Dispatchers.IO) { PersonalDictManager.applyCustomPhrases(context, schemaId) }
            applyPlace(old, null, null)
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                filteredEntries = filterEntries(it.entries, query)
            )
        }
    }

    fun clearSearch() {
        setSearchQuery("")
    }

    fun showAddDialog() {
        _uiState.update { it.copy(showAddDialog = true, editWord = "", editCode = "", editWeight = "", editPlace = "", editIndex = -1) }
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

    fun setEditing(index: Int, entry: DictEntry) {
        _uiState.update { it.copy(
            editIndex = index,
            // 编辑框里是真的换行，存的时候再换成 U+2028。
            editWord = PhraseLineBreaks.typed(entry.word),
            editCode = entry.code,
            editWeight = entry.weight?.toString() ?: "",
            editPlace = placeOf(entry)?.toString() ?: ""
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

    private fun filterEntries(entries: List<DictEntry>, query: String): List<DictEntry> {
        if (query.isEmpty()) return entries
        val lowerQuery = query.lowercase(Locale.ROOT)
        return entries.filter {
            it.word.contains(query) ||
                it.code.contains(query, ignoreCase = true) ||
                it.code.lowercase(Locale.ROOT).contains(lowerQuery)
        }
    }
}
