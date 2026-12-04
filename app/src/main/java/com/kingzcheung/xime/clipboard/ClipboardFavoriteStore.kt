package com.kingzcheung.xime.clipboard

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * 常用语（剪贴板收藏夹）的独立存储。
 *
 * 与剪贴板历史（Room）和最近图片完全隔离：
 * - 自己的 SharedPreferences 文件、自己的图片目录，不进历史列表，也不受历史清理与容量限制影响；
 * - 固定状态单独保存，不读历史那边的固定集合。
 *
 * 文本条目的 id 一律为负数，避开历史记录的 id 空间；加载时遇到非法 id 会重新分配。
 * 本单只做数据层，面板与按键的接线在后续单里完成。
 */
internal class ClipboardFavoriteStore(private val context: Context) {
    /** 从记录卡（或记录菜单）打开的待处理表单：新增，或编辑某条文本；两者都带「保存后回到常用语」。 */
    sealed interface PendingForm {
        val returnToFavorites: Boolean

        data class Add(override val returnToFavorites: Boolean) : PendingForm
        data class EditText(val id: Long, override val returnToFavorites: Boolean) : PendingForm
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val nextId = AtomicLong(1L)
    private val _items = MutableStateFlow<List<ClipboardCard>>(emptyList())
    val items: StateFlow<List<ClipboardCard>> = _items.asStateFlow()

    private val _pinnedKeys = MutableStateFlow<Set<String>>(emptySet())
    val pinnedKeys: StateFlow<Set<String>> = _pinnedKeys.asStateFlow()

    @Volatile
    private var pendingForm: PendingForm? = null

    @Volatile
    private var pendingReturnToFavorites: Boolean = false

    @Volatile
    private var searchInFavorites: Boolean = false

    /** 按正文缓存拼音首字母与九键码检索键；随正文更新/删除自动失效，避免每次搜索重算。 */
    private val searchKeyCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    init {
        load()
    }

    fun isFavorited(card: ClipboardCard): Boolean = synchronized(lock) {
        when (card) {
            is ClipboardCard.Text -> _items.value.any { it is ClipboardCard.Text && it.item.text == card.item.text }
            is ClipboardCard.Image -> _items.value.any { it is ClipboardCard.Image && sameFavoriteImage(it.item, card.item) }
        }
    }

    /** 从一张记录卡加入；敏感内容（密码等）不进常用语。 */
    fun addCard(card: ClipboardCard): Boolean = when (card) {
        is ClipboardCard.Text -> if (card.item.sensitive) false else addText(card.item.text, card.item.code)
        is ClipboardCard.Image -> addImage(card.item)
    }

    /** 加入一条文本；同样的正文已在里面时移到最前并刷新时间，不产生第二条。 */
    fun addText(text: String, code: String = ""): Boolean {
        if (text.isBlank()) return false
        val trimmedCode = code.trim()
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val existingIndex = current.indexOfFirst { it is ClipboardCard.Text && it.item.text == text }
            if (existingIndex >= 0) {
                val old = current[existingIndex] as ClipboardCard.Text
                val updated = ClipboardCard.Text(
                    old.item.copy(
                        code = trimmedCode.ifEmpty { old.item.code },
                        isPinned = false,
                        timestamp = now,
                        sensitive = false,
                    )
                )
                current.removeAt(existingIndex)
                current.add(0, updated)
            } else {
                val id = allocateIdLocked()
                current.add(
                    0,
                    ClipboardCard.Text(
                        ClipboardItem(
                            id = id,
                            text = text,
                            code = trimmedCode,
                            isPinned = false,
                            timestamp = now,
                            sensitive = false,
                        )
                    )
                )
            }
            saveLocked(current)
        }
        return true
    }

    /** 按 id 改文本与编码；改成与另一条已存在的内容相同时合并成一条，被合并那条的固定状态留给合并后的。 */
    fun updateText(id: Long, newText: String, newCode: String? = null): Boolean {
        if (newText.isBlank()) return false
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val index = current.indexOfFirst { it is ClipboardCard.Text && it.item.id == id }
            if (index < 0) return false
            val old = current[index] as ClipboardCard.Text
            val updated = ClipboardCard.Text(
                old.item.copy(
                    text = newText,
                    code = newCode?.trim() ?: old.item.code,
                    isPinned = false,
                    timestamp = now,
                    sensitive = false,
                )
            )
            current[index] = updated
            // 若编辑成另一条已收藏文本，合并保留一条（被合并记录如已固定，保留固定）。
            val duplicatePinned = current.withIndex().any { (i, entry) ->
                i != index && entry is ClipboardCard.Text && entry.item.text == newText && entry.key in _pinnedKeys.value
            }
            val deduplicated = current.filterIndexed { i, entry ->
                i == index || entry !is ClipboardCard.Text || entry.item.text != newText
            }
            if (duplicatePinned) {
                savePinnedLocked(_pinnedKeys.value + updated.key)
            }
            saveLocked(deduplicated)
        }
        return true
    }

    /** 加入一张图片；自己名下的先复制进常用语目录（同名同源就复用），再按 uri、sha256、source 判重。 */
    fun addImage(image: ClipboardImage): Boolean {
        val now = System.currentTimeMillis()
        val storedUri = copyLocalImageIfOwned(image.uri) ?: image.uri
        val favoriteImage = image.copy(uri = storedUri, timestamp = now)
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val existingIndex = current.indexOfFirst {
                it is ClipboardCard.Image && sameFavoriteImage(it.item, favoriteImage)
            }
            val existingKey = if (existingIndex >= 0) current[existingIndex].key else null
            val wasPinned = existingKey != null && existingKey in _pinnedKeys.value
            val card = ClipboardCard.Image(favoriteImage)
            if (existingIndex >= 0) {
                current.removeAt(existingIndex)
            }
            current.add(0, card)
            if (wasPinned && existingKey != card.key) {
                savePinnedLocked(_pinnedKeys.value - existingKey + card.key)
            }
            saveLocked(current)
        }
        return true
    }

    /** 固定集合单独存；写入时和当前有效键取交集，删掉的条目的固定自动消失。 */
    fun setPinnedKeys(updated: Set<String>) {
        synchronized(lock) {
            val validKeys = _items.value.mapTo(mutableSetOf()) { it.key }
            savePinnedLocked(updated.intersect(validKeys))
        }
    }

    /** 按用户拖动结果持久化显示顺序；仅调整传入集合的相对槽位，未参与排序的条目保持原位。 */
    fun reorder(orderedKeys: List<String>) {
        if (orderedKeys.size < 2) return
        synchronized(lock) {
            val current = _items.value
            val byKey = current.associateBy { it.key }
            val orderedPresent = orderedKeys.distinct().mapNotNull { byKey[it] }
            if (orderedPresent.size < 2) return
            val movedKeys = orderedPresent.mapTo(hashSetOf()) { it.key }
            val iterator = orderedPresent.iterator()
            val updated = current.map { card -> if (card.key in movedKeys) iterator.next() else card }
            if (updated != current) {
                saveLocked(updated)
            }
        }
    }

    /** 按内容移除一条；移除图片时只删自己目录下的文件。 */
    fun removeMatching(card: ClipboardCard) {
        synchronized(lock) {
            val current = _items.value
            val remaining = current.filterNot {
                when {
                    card is ClipboardCard.Text && it is ClipboardCard.Text -> it.item.text == card.item.text
                    card is ClipboardCard.Image && it is ClipboardCard.Image -> sameFavoriteImage(it.item, card.item)
                    else -> false
                }
            }
            if (remaining.size != current.size) {
                current.filter { it !in remaining }.filterIsInstance<ClipboardCard.Image>().forEach {
                    deleteOwnedFavoriteFile(it.item.uri)
                }
                saveLocked(remaining)
            }
        }
    }

    /** 按一批键移除多条；移除图片时只删自己目录下的文件，历史那边的图片文件不动。 */
    fun removeCards(cards: List<ClipboardCard>) {
        if (cards.isEmpty()) return
        val keys = cards.mapTo(mutableSetOf()) { it.key }
        synchronized(lock) {
            val current = _items.value
            val remaining = current.filterNot { it.key in keys }
            if (remaining.size != current.size) {
                current.filter { it.key in keys }.filterIsInstance<ClipboardCard.Image>().forEach {
                    deleteOwnedFavoriteFile(it.item.uri)
                }
                saveLocked(remaining)
            }
        }
    }

    // ---- 待处理表单与搜索范围：本单只存，不接界面 ----

    fun beginAdd(returnToFavorites: Boolean) {
        pendingForm = PendingForm.Add(returnToFavorites)
        pendingReturnToFavorites = returnToFavorites
    }

    fun beginEditText(id: Long, returnToFavorites: Boolean) {
        pendingForm = PendingForm.EditText(id, returnToFavorites)
        pendingReturnToFavorites = returnToFavorites
    }

    fun setReturnToFavorites(returnToFavorites: Boolean) {
        pendingReturnToFavorites = returnToFavorites
    }

    fun setSearchInFavorites(active: Boolean) {
        searchInFavorites = active
    }

    fun isSearchInFavorites(): Boolean = searchInFavorites

    fun peekPendingForm(): PendingForm? = pendingForm

    fun consumePendingForm(): PendingForm? = pendingForm.also { pendingForm = null }

    fun clearPendingForm() {
        pendingForm = null
    }

    fun consumeReturnToFavorites(): Boolean = pendingReturnToFavorites.also { pendingReturnToFavorites = false }

    // ---- 搜索 ----

    private fun cachedSearchKey(text: String): Pair<String, String> =
        searchKeyCache.computeIfAbsent(text) {
            val key = ClipboardSearch.key(text, AndroidPinyinInitials::initialOf)
            key to ClipboardSearch.t9Digits(key)
        }

    private fun pruneSearchKeyCache(list: List<ClipboardCard>) {
        val activeTexts = mutableSetOf<String>()
        list.forEach { if (it is ClipboardCard.Text) activeTexts += it.item.text }
        searchKeyCache.keys.retainAll(activeTexts)
    }

    /** 按与主力剪贴板一致的口径搜索常用语内容（原文、拼音首字母、九键数字、编码或图片标签）。 */
    fun search(query: ClipboardLiveQuery): List<ClipboardCard> {
        val current = _items.value
        if (query.isBlank) return current
        val textPart = query.text.trim()
        val composingPart = ClipboardSearch.composingInitials(query.composing, AndroidPinyinInitials::initialOf)
        val combinedKey = (ClipboardSearch.key(query.text, AndroidPinyinInitials::initialOf)
            .takeIf { it != ClipboardSearch.EMPTY_KEY }.orEmpty() + composingPart).trim()
        val display = query.display
        val t9Key = if (query.t9) ClipboardSearch.t9Digits(combinedKey) else ""
        return current.filter { card ->
            when (card) {
                is ClipboardCard.Text -> {
                    val text = card.item.text
                    if (display.isNotEmpty() && (text.contains(display, ignoreCase = true) ||
                            card.item.code.contains(display, ignoreCase = true))) return@filter true
                    if (textPart.isNotEmpty() && text.contains(textPart, ignoreCase = true)) return@filter true
                    val (recordKey, recordT9) = cachedSearchKey(text)
                    (combinedKey.isNotEmpty() && recordKey.contains(combinedKey, ignoreCase = true)) ||
                        (t9Key.isNotEmpty() && recordT9.contains(t9Key))
                }
                is ClipboardCard.Image -> display.isNotEmpty() && card.item.label.contains(display, ignoreCase = true)
            }
        }
    }

    // ---- 内部：id、图片文件、加载与保存 ----

    private fun allocateIdLocked(): Long {
        var candidate = -nextId.getAndIncrement()
        val used = mutableSetOf<Long>()
        _items.value.forEach { if (it is ClipboardCard.Text) used += it.item.id }
        while (candidate in used || candidate >= 0L) {
            candidate = -nextId.getAndIncrement()
        }
        return candidate
    }

    /** 图片判重的三个口径：同一个 uri、同一个内容哈希、同一个来源。 */
    private fun sameFavoriteImage(a: ClipboardImage, b: ClipboardImage): Boolean {
        if (a.uri == b.uri) return true
        if (!a.sha256.isNullOrBlank() && a.sha256 == b.sha256) return true
        if (!a.source.isNullOrBlank() && (a.source == b.source || a.source == b.uri)) return true
        if (!b.source.isNullOrBlank() && b.source == a.uri) return true
        return false
    }

    /** 复制自己名下的图片进常用语目录；不是自己的（别的应用的 uri）原样返回 null。 */
    private fun copyLocalImageIfOwned(uriString: String): String? {
        val dir = File(context.filesDir, FAVORITE_IMAGES_DIR).apply { mkdirs() }
        val ownProviderPrefix = "content://${context.packageName}.fileprovider/clipboard_images/"
        val legacyProviderPrefix = "content://${context.packageName}.fileprovider/files/clipboard_images/"
        val sourceFile = when {
            uriString.startsWith("file://") ->
                runCatching { File(android.net.Uri.parse(uriString).path ?: return null) }.getOrNull()
            uriString.startsWith(ownProviderPrefix) || uriString.startsWith(legacyProviderPrefix) -> {
                val name = android.net.Uri.parse(uriString).lastPathSegment ?: return null
                File(File(context.filesDir, "clipboard_images"), name).takeIf { it.isFile }
                    ?: File(File(context.cacheDir, "clipboard_images"), name)
            }
            else -> null
        }
        if (sourceFile != null) {
            if (!sourceFile.isFile || sourceFile.length() <= 0L) return null
            // 同名同源就复用：已经在常用语目录里的不再复制一份。
            if (sourceFile.parentFile?.canonicalPath == dir.canonicalPath) return uriString
            val ext = sourceFile.extension.takeIf { it.isNotBlank() }?.let { ".$it" } ?: ".jpg"
            val dest = File(dir, "fav_${System.currentTimeMillis()}_${sourceFile.name.hashCode().toUInt()}$ext")
            return runCatching {
                sourceFile.copyTo(dest, overwrite = true)
                android.net.Uri.fromFile(dest).toString()
            }.getOrNull()
        }
        if (uriString.startsWith("content://")) {
            val parsed = runCatching { android.net.Uri.parse(uriString) }.getOrNull() ?: return null
            val mime = runCatching { context.contentResolver.getType(parsed) }.getOrNull()
            val ext = when (mime) {
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                "image/gif" -> ".gif"
                "image/heic" -> ".heic"
                "image/avif" -> ".avif"
                else -> ".jpg"
            }
            val dest = File(dir, "fav_${System.currentTimeMillis()}_${uriString.hashCode().toUInt()}$ext")
            return runCatching {
                val copied = context.contentResolver.openInputStream(parsed)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: 0L
                if (copied > 0L) android.net.Uri.fromFile(dest).toString()
                else {
                    dest.delete()
                    null
                }
            }.onFailure { dest.delete() }.getOrNull()
        }
        return null
    }

    private fun isLocalImageMissing(uriString: String): Boolean {
        val parsed = runCatching { android.net.Uri.parse(uriString) }.getOrNull() ?: return true
        val ownProviderPrefix = "content://${context.packageName}.fileprovider/clipboard_images/"
        val legacyProviderPrefix = "content://${context.packageName}.fileprovider/files/clipboard_images/"
        return when {
            uriString.startsWith("file://") -> {
                val file = parsed.path?.let(::File) ?: return true
                !file.isFile || file.length() <= 0L
            }
            uriString.startsWith(ownProviderPrefix) || uriString.startsWith(legacyProviderPrefix) -> {
                val name = parsed.lastPathSegment ?: return true
                val primary = File(File(context.filesDir, "clipboard_images"), name)
                val legacy = File(File(context.cacheDir, "clipboard_images"), name)
                !(primary.isFile && primary.length() > 0L) && !(legacy.isFile && legacy.length() > 0L)
            }
            else -> false
        }
    }

    /** 图片解码失败时核实文件是否真的没了：真没了就从列表移除，别留一张空白卡。 */
    fun pruneUnavailable(uriString: String) {
        if (uriString.isBlank()) return
        val missing = isLocalImageMissing(uriString) || (uriString.startsWith("content://") && runCatching {
            val parsed = android.net.Uri.parse(uriString)
            context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { it.length == 0L } ?: true
        }.getOrDefault(true))
        if (!missing) return
        synchronized(lock) {
            val current = _items.value
            val remaining = current.filterNot { it is ClipboardCard.Image && it.item.uri == uriString }
            if (remaining.size != current.size) {
                saveLocked(remaining)
            }
        }
    }

    /** 从备份恢复后重新加载。 */
    fun reload() {
        synchronized(lock) {
            load()
        }
    }

    /** 只删自己目录下的图片文件；历史目录里的原文件不动。 */
    private fun deleteOwnedFavoriteFile(uriString: String) {
        if (!uriString.startsWith("file://")) return
        val file = runCatching { File(android.net.Uri.parse(uriString).path ?: return) }.getOrNull() ?: return
        val dir = File(context.filesDir, FAVORITE_IMAGES_DIR)
        if (runCatching { file.parentFile?.canonicalPath == dir.canonicalPath }.getOrDefault(false)) {
            runCatching { file.delete() }
        }
    }

    private fun load() {
        val raw = prefs.getString(KEY_ITEMS, null)
        val parsed = if (raw.isNullOrEmpty()) emptyList() else runCatching {
            val array = JSONArray(raw)
            buildList {
                // 文本 id 必须是负数且互不相同；备份里带回来的正数、0 或重号都重新分配。
                val usedIds = mutableSetOf<Long>()
                var spareId = -1L
                fun freshId(): Long {
                    while (spareId in usedIds) spareId -= 1L
                    return spareId
                }
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val type = obj.optString("type")
                    val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                    when (type) {
                        TYPE_TEXT -> {
                            val rawId = obj.optLong("id", 0L)
                            val id = if (rawId < 0L && rawId !in usedIds) rawId else freshId()
                            usedIds += id
                            val text = obj.optString("text", "")
                            if (text.isNotEmpty()) {
                                add(
                                    ClipboardCard.Text(
                                        ClipboardItem(
                                            id = id,
                                            text = text,
                                            code = obj.optString("code", ""),
                                            isPinned = false,
                                            timestamp = timestamp,
                                            sensitive = false,
                                        )
                                    )
                                )
                            }
                        }
                        TYPE_IMAGE -> {
                            val rawUri = obj.optString("uri", "")
                            val uri = normalizeRestoredImageUri(rawUri)
                            if (uri.isNotEmpty() && !isLocalImageMissing(uri)) {
                                add(
                                    ClipboardCard.Image(
                                        ClipboardImage(
                                            uri = uri,
                                            mimeType = obj.optString("mimeType", "image/*"),
                                            timestamp = timestamp,
                                            label = obj.optString("label", "图片"),
                                            source = obj.optString("source", "").takeIf { it.isNotEmpty() },
                                            sha256 = obj.optString("sha256", "").takeIf { it.isNotEmpty() },
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
                nextId.set(usedIds.minOrNull()?.let { -it + 1L } ?: 1L)
            }
        }.getOrDefault(emptyList())
        _items.value = parsed
        pruneSearchKeyCache(parsed)
        val validKeys = parsed.mapTo(mutableSetOf()) { it.key }
        _pinnedKeys.value = prefs.getStringSet(KEY_PINNED, emptySet()).orEmpty().intersect(validKeys)
    }

    /** 备份里带回来的 path 可能指向别处的同名文件；还在自己目录里就换成本机路径。 */
    private fun normalizeRestoredImageUri(rawUri: String): String {
        if (!rawUri.startsWith("file://")) return rawUri
        val path = runCatching { android.net.Uri.parse(rawUri).path }.getOrNull() ?: return rawUri
        val marker = "/$FAVORITE_IMAGES_DIR/"
        val idx = path.lastIndexOf(marker)
        if (idx < 0) return rawUri
        val name = path.substring(idx + marker.length)
        if (name.isEmpty() || name.contains('/') || name.contains('\\')) return rawUri
        val local = File(File(context.filesDir, FAVORITE_IMAGES_DIR), name)
        return if (local.isFile) android.net.Uri.fromFile(local).toString() else rawUri
    }

    private fun savePinnedLocked(pinned: Set<String>) {
        _pinnedKeys.value = pinned
        prefs.edit().putStringSet(KEY_PINNED, pinned).apply()
    }

    private fun saveLocked(list: List<ClipboardCard>) {
        _items.value = list
        pruneSearchKeyCache(list)
        val validKeys = list.mapTo(mutableSetOf()) { it.key }
        val filteredPins = _pinnedKeys.value.intersect(validKeys)
        val array = JSONArray()
        list.forEach { card ->
            val obj = JSONObject()
            when (card) {
                is ClipboardCard.Text -> {
                    obj.put("type", TYPE_TEXT)
                    obj.put("id", card.item.id)
                    obj.put("text", card.item.text)
                    obj.put("code", card.item.code)
                    obj.put("timestamp", card.item.timestamp)
                }
                is ClipboardCard.Image -> {
                    obj.put("type", TYPE_IMAGE)
                    obj.put("uri", card.item.uri)
                    obj.put("mimeType", card.item.mimeType)
                    obj.put("timestamp", card.item.timestamp)
                    obj.put("label", card.item.label)
                    card.item.source?.let { obj.put("source", it) }
                    card.item.sha256?.let { obj.put("sha256", it) }
                }
            }
            array.put(obj)
        }
        val editor = prefs.edit().putString(KEY_ITEMS, array.toString())
        if (filteredPins != _pinnedKeys.value) {
            _pinnedKeys.value = filteredPins
            editor.putStringSet(KEY_PINNED, filteredPins)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "clipboard_favorites"
        private const val KEY_ITEMS = "items_json"
        private const val KEY_PINNED = "pinned_keys"
        private const val TYPE_TEXT = "text"
        private const val TYPE_IMAGE = "image"

        /** 常用语自己的图片目录（files/clipboard_favorites），与历史的 clipboard_images 分开。 */
        private const val FAVORITE_IMAGES_DIR = "clipboard_favorites"

        @Volatile
        private var instance: ClipboardFavoriteStore? = null

        fun getInstance(context: Context): ClipboardFavoriteStore =
            instance ?: synchronized(this) {
                instance ?: ClipboardFavoriteStore(context.applicationContext).also { instance = it }
            }
    }
}
