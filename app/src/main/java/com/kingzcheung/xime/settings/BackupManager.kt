package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.net.Uri
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.service.SentenceEditPairLearning
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 本地备份与恢复：备份包只写到用户用系统文件选择器选定的位置，不经过插件或服务器。
 *
 * 备份包格式（v2，兼容 v1：`_xime_backup/` 前缀外的条目一律视为 rime 目录相对路径）：
 * - `_xime_backup/manifest.json`                    格式版本、应用版本、是否含个人数据
 * - `_xime_backup/settings.json`                    设置项（kime_settings，类型保留，剔除设备状态键）
 * - `_xime_backup/prefs/<name>.json`                其他设置文件（[SETTINGS_PREFS]）
 * - `_xime_backup/files/<path>`                     filesDir 下的设置/学习文件（[isFilesEntry]）
 * - `_xime_backup/cells/<name>`                     导入、下载的分类词库（[isCellEntry]），不论是否勾选个人数据
 * - `_xime_backup/clipboard.json`                   剪贴板文字记录（[ClipboardExport] 的 JSON，见 [clipboardBackupItems]），
 *   恢复时合并进剪贴板，已有的不重复；旧版恢复不认识这个条目，会跳过
 * - `_xime_backup/typing_stats.txt`                打字统计（只有数字，[TYPING_STATS_ENTRY]），总会带；恢复时合并进现在的统计，
 *   同一份备份恢复几次不会重复加（[com.kingzcheung.xime.stats.TypingStats.restoreBackup]）；旧版恢复会跳过
 * - 包根的 rime 文件：`*.custom.yaml`、自定义布局方案、themes/ 背景图；
 *   勾选个人数据时另含 userdb（自造词与调频）、自定义短语与个人词库
 * - v1 的插件条目（plugin_configs/、plugins.xml、plugins/）仍可恢复，本地备份不再生成
 * - 以后的版本换了前缀和几个名字（[NewerBackupNames]）：读备份包的地方都先经过 [incomingEntry]，那样的备份包这一版也恢复得了
 *
 * 恢复走 [BackupRestoreTransaction]：先完整校验再落盘，失败回滚。
 */
object BackupManager {

    private const val TAG = "BackupManager"

    /** 备份包内元数据条目前缀（保留字，rime 目录不应有同名顶层文件）。 */
    const val META_PREFIX = "_xime_backup/"

    /** 备份包里的条目名：以后的版本用新前缀（[NewerBackupNames.META_PREFIX]）写的元数据条目当成 [META_PREFIX] 的，别的原样。读备份包的地方都先经过它。 */
    internal fun incomingEntry(name: String): String =
        if (name.startsWith(NewerBackupNames.META_PREFIX)) META_PREFIX + name.removePrefix(NewerBackupNames.META_PREFIX) else name

    const val FORMAT_VERSION = 2

    /** 设置项 SharedPreferences 文件名（SettingsPreferences.PREFS_NAME，此处避免依赖私有常量）。 */
    internal const val PREFS_NAME_SETTINGS = "kime_settings"

    /** 除 kime_settings 外随备份保存的设置文件（字幕显示、手写公式模式、模型下载源、常用语）。 */
    internal val SETTINGS_PREFS = listOf("caption_mode", "handwriting", "model_download_source", "clipboard_favorites")

    /**
     * 只带其中几个键的设置文件：clipboard_board / clipboard_images 里还存着固定条目、历史、缓存等本机数据，
     * 备份只带剪贴板面板的用户开关与显示设置（不包含 pins、分组、隐藏图片、历史等）。
     * card_max_lines 只为旧备份里的「1 行」恢复成列表（12-07 起行数、图片高度、张数都不再是设置）。
     */
    internal val PARTIAL_PREFS = mapOf(
        "clipboard_board" to setOf(
            "card_max_lines", "card_text_percent", "list_layout", "image_cache_mb",
            // 显示 / 粘贴面板的用户开关（ClipboardBoardDisplay / ClipboardPanelSettingsScreen / ClipboardBarSuggestion）。
            "list_preview_lines", "show_in_candidate_bar", "keep_bar_on_delete",
            "close_after_paste", "paste_to_top", "snippet_chips",
            // 剪贴板面板拉高后停留的高度占比（用户拖出来的面板大小）。
            "panel_pull_share",
        ),
        // 剪贴板面板「最近图片」选择（不显示 / 截图 / 截图和照片）的开关；同文件的隐藏图片与历史属内容数据不备份。
        "clipboard_images" to setOf("recent_photos", "recent_photos_all"),
    )

    /** 只留 [keys] 里的键（[prefsToJson] 格式）。 */
    internal fun keepKeys(json: String, keys: Set<String>): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList().filter { it !in keys }.forEach { root.remove(it) }
        return root.toString()
    }

    /** 描述本机部署/安装状态或指向未备份插件的键：导出不写，导入不覆盖（另含 `device_` 前缀的本机硬件判定和 [BOTTOM_CALIBRATION_KEYS]）。 */
    internal val DEVICE_STATE_KEYS = setOf(
        "deployment_done", "builtin_schemas_merged", "deployment_hash", "rime_assets_version",
        "setup_completed", "installed_market_ids", "stt_online_plugin_id",
        "clipboard_sync_enabled", "clipboard_sync_plugin_id", "backup_plugin_id"
    )

    private const val MAX_ARCHIVE_BYTES = 256L * 1024 * 1024

    /** 随备份往返回收的 filesDir 子目录：视觉工坊的皮肤图片（studio_skins）、自定义字体（studio_fonts）、本地皮肤保存位（studio_saved_skins）与自定义按键音效方案包（custom_key_sounds）均在此列。 */
    private val BACKUP_SUBDIRS = setOf(
        "learning-profiles", "handwriting_templates", "handwriting_training",
        "custom_key_sounds", "studio_skins", "studio_fonts", "studio_saved_skins",
    )

    private val HANDWRITING_FILES = setOf(
        "handwriting_templates/latin.json", "handwriting_templates/kana_och.json", "handwriting_training/samples.jsonl")

    /**
     * 可以从学习文件重建、不必进备份的 filesDir 文件：学习数据的二进制快照。
     * 它是 user_ngram_cache.json 的缓存，丢了下次读 JSON 就重建，带进备份只是多一份旧数据。
     */
    private val REBUILDABLE_FILES = setOf(com.kingzcheung.xime.association.UserNgramCache.SNAPSHOT_FILE_NAME)

    /** filesDir 根下的本机学习数据：滑行校准（落点偏移、词组、混淆对、样本、调优参数）、联想加成降权屏蔽三张表与点按落点偏移，只在勾选个人数据时备份。 */
    private val PERSONAL_LEARNING_FILES = setOf(
        "personal_assoc_boosts.tsv", "personal_assoc_penalties.tsv", "personal_assoc_blocks.tsv",
        "personal_glide_offsets.tsv", "personal_glide_phrases.tsv", "personal_glide_confusions.tsv",
        "personal_glide_samples.tsv", "personal_glide_params.properties",
        "personal_glide_params_dp.properties", "personal_glide_params_pinyin.properties",
        com.kingzcheung.xime.tapmodel.TapOffsetStore.FILE_NAME)

    /** filesDir 下允许经 `_xime_backup/files/` 往返的文件。 */
    internal fun isFilesEntry(relative: String, personal: Boolean): Boolean = when {
        relative in REBUILDABLE_FILES -> false
        relative == "custom-keyboard-layouts.json" -> true
        relative == DoublePinyinSchemes.FILE -> true
        relative.startsWith("studio_skins/") && relative.count { it == '/' } == 1 -> true
        relative.startsWith("studio_fonts/") && relative.count { it == '/' } == 1 -> true
        // 本地皮肤保存位：slot_<id>.zip 与同名 .meta.json（只收目录下一层）
        relative.startsWith("studio_saved_skins/") && relative.count { it == '/' } == 1 -> true
        // 自定义按键音效方案包：custom_key_sounds/packs/<id>/<file>
        relative.startsWith("custom_key_sounds/packs/") && relative.count { it == '/' } == 3 -> true
        relative == "user_ngram_cache.json" -> personal
        relative.startsWith("learning-profiles/") && relative.endsWith(".json") &&
            relative.count { it == '/' } == 1 -> personal
        // 手写：边写边学的模板和训练页录的样本
        relative in HANDWRITING_FILES -> personal
        // 滑行与联想在本机学到的偏移、搭配、混淆对、样本与调优参数，以及点按落点偏移
        relative in PERSONAL_LEARNING_FILES -> personal
        else -> false
    }

    /** 剪贴板记录在备份包里的条目。 */
    internal const val CLIPBOARD_ENTRY = META_PREFIX + "clipboard.json"

    /**
     * 备份带哪些剪贴板记录（用户 11-11 转述「备份不包括剪贴板」）：固定的和分组里的总是带；普通历史只在打开
     * 「包含剪贴板历史」时带。记下的密码（敏感）一律不带；图片不带（存在缓存目录，系统随时可能清）。
     */
    internal fun clipboardBackupItems(items: List<com.kingzcheung.xime.clipboard.ClipboardItem>, includeHistory: Boolean,
        inGroup: (com.kingzcheung.xime.clipboard.ClipboardItem) -> Boolean): List<com.kingzcheung.xime.clipboard.ClipboardItem> =
        com.kingzcheung.xime.clipboard.ClipboardExport.order(
            items.filter { !it.sensitive && (includeHistory || it.isPinned || inGroup(it)) }, includePinned = true)

    /** 本机要备份的剪贴板记录，写成 JSON；没有可带的或读不到时为 null（不影响其余备份）。 */
    private fun clipboardBackupJson(context: Context, includeHistory: Boolean): String? = runCatching {
        val groups = com.kingzcheung.xime.clipboard.ClipboardGroupStore.getInstance(context).state.value
        val all = kotlinx.coroutines.runBlocking {
            com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context).exportItems()
        }
        val items = clipboardBackupItems(all, includeHistory) { groups.groupOf("text:${it.id}") != null }
        if (items.isEmpty()) return@runCatching null
        java.io.StringWriter().also { out ->
            com.kingzcheung.xime.clipboard.ClipboardExport.write(items,
                com.kingzcheung.xime.clipboard.ClipboardExportFormat.JSON, out, System.currentTimeMillis()) { item ->
                groups.groupOf("text:${item.id}")?.name
            }
        }.toString()
    }.onFailure { Log.w(TAG, "clipboard backup skipped", it) }.getOrNull()

    /** 备份包里的剪贴板记录；没有（旧备份）或太大时为 null。 */
    internal fun clipboardEntry(bytes: ByteArray): String? =
        metaTextEntry(bytes, CLIPBOARD_ENTRY, com.kingzcheung.xime.clipboard.ClipboardImport.MAX_FILE_BYTES.toLong())

    /**
     * 打字统计在备份包里的条目（用户 12-13 转述：1.16.10 回退要卸载重装，统计全没了，备份里也没有）。
     * 只有计数，没有打过的文字，所以不看「包含词库和学习记录」，总会带。不放进 `files/`：旧版恢复见到不认识的 `files/` 条目会整包报错，
     * 放在元数据根下旧版会跳过。恢复不走文件覆盖：统计在输入法进程内存里，盖了文件也会被下一次写盘盖回去，改由 [importBackup] 合并。
     */
    internal const val TYPING_STATS_ENTRY = META_PREFIX + "typing_stats.txt"

    /** 备份包里的打字统计文本；旧备份没有、或大得不像统计时为 null。 */
    internal fun typingStatsEntry(bytes: ByteArray): String? = metaTextEntry(bytes, TYPING_STATS_ENTRY, MAX_TYPING_STATS_BYTES)

    /** 打字统计文件正常几十 KB（按天明细最多 400 天），超过这个就不认。 */
    private const val MAX_TYPING_STATS_BYTES = 4L * 1024 * 1024

    /** 本机打字统计写成备份条目；没有统计或读不到时为 null（不影响其余备份）。 */
    private fun typingStatsBackupText(context: Context): String? = runCatching {
        com.kingzcheung.xime.stats.TypingStats.backupText(context)
    }.onFailure { Log.w(TAG, "typing stats backup skipped", it) }.getOrNull()

    private fun metaTextEntry(bytes: ByteArray, entryName: String, maxBytes: Long): String? =
        ZipInputStream(bytes.inputStream()).use { input ->
            generateSequence { input.nextEntry }.firstOrNull { incomingEntry(it.name) == entryName } ?: return null
            val out = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                out.write(chunk, 0, read)
                if (out.size() > maxBytes) return null
            }
            out.toString(Charsets.UTF_8.name())
        }

    /** 分类词库目录（[CellDictionaryManager.store]）。 */
    internal const val CELLS_DIR = "cell-dictionaries"

    /**
     * 导入、下载的分类词库：词库文件、英文词表、启用状态和词条更新。随 APK 的内置词库不带，装好会自己补上。
     * 放在 `_xime_backup/cells/` 下：旧版恢复不认识这个目录会跳过，新备份在旧版上其余内容照样能恢复。
     */
    internal fun isCellEntry(name: String): Boolean =
        !name.contains('/') && !name.contains('\\') && !name.startsWith("cell_builtin_") && (name == "state.json" ||
            (name.startsWith("cell_") && (name.endsWith(".dict.yaml") || name.endsWith(".en.txt"))) ||
            (name.startsWith("word-updates-") && name.endsWith(".json")))

    /** rime 目录中属于设置（总是导出）的文件。 */
    internal fun isRimeSettingsFile(relative: String): Boolean =
        (!relative.contains('/') && relative.endsWith(".custom.yaml")) ||
            (!relative.contains('/') && relative.startsWith("custom_pinyin_") && relative.endsWith(".schema.yaml")) ||
            relative.startsWith("themes/")

    /** rime 目录中属于个人词库与学习数据的文件。 */
    internal fun isRimePersonalFile(relative: String): Boolean {
        val first = relative.substringBefore('/')
        // leveldb 的锁和运行日志不是数据，恢复时覆盖反而有害
        if (first.endsWith(".userdb")) return relative.substringAfterLast('/') !in setOf("LOCK", "LOG", "LOG.old")
        // 日语 azooKey 的学习记录（词典本身随 APK，不备份）
        if (relative.startsWith("azookey/memory/")) return true
        if (relative.contains('/')) return false
        return relative.endsWith(".userdb.txt") ||
            (relative.startsWith("custom_phrase") && relative.endsWith(".txt")) ||
            relative == EnglishWordMemory.FILE_NAME || relative == EnglishWordMemory.DEMOTED_FILE_NAME ||
            relative == EnglishWordMemory.TYPED_FILE_NAME ||
            // 删掉的现算整句（同一串编码不再首选，SentenceBlockList）
            relative == SentenceBlockList.FILE_NAME ||
            // 设置页「删掉的候选」：旧版本长按删掉、现在还屏蔽着的候选（九键、26 键各一份）
            relative == "t9-suppressed-v1.txt" || relative == "cyime-hidden-candidates.txt" ||
            // 句内改字搭配表：改字后记下的上下文搭配，本轮新增
            relative == SentenceEditPairLearning.FILE_NAME ||
            // 候选固定：长按固定 / 短语固定落到的位置表
            relative == "cyime_pins.txt" ||
            // 本机学习到的语言模型增量层，删了回到随安装包带的那层
            relative == "cylm_learned.tsv" ||
            // 补充词库生成的 user_cyime_cells_* 由补充词库设置重建，不算个人词库
            (relative.startsWith("user_") && !relative.startsWith("user_cyime_cells_") && relative.endsWith(".dict.yaml"))
    }

    /** 列出本地备份要写入的文件：条目名 → 源文件（纯 JVM，便于单测）。 */
    internal fun localBackupFiles(filesDir: File, includePersonal: Boolean): List<Pair<String, File>> {
        val result = mutableListOf<Pair<String, File>>()
        val rimeDir = File(filesDir, "rime")
        rimeDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = file.relativeTo(rimeDir).path.replace('\\', '/')
            if (isRimeSettingsFile(relative) || (includePersonal && isRimePersonalFile(relative))) {
                result += relative to file
            }
        }
        filesDir.walkTopDown()
            .onEnter { dir ->
                dir == filesDir ||
                    (dir.parentFile == filesDir && dir.name in BACKUP_SUBDIRS) ||
                    (dir.parentFile?.name == "custom_key_sounds" && dir.name == "packs") ||
                    (dir.parentFile?.name == "packs" && dir.parentFile?.parentFile?.name == "custom_key_sounds")
            }
            .filter { it.isFile }
            .forEach { file ->
                val relative = file.relativeTo(filesDir).path.replace('\\', '/')
                if (isFilesEntry(relative, includePersonal)) result += (META_PREFIX + "files/" + relative) to file
            }
        File(filesDir, CELLS_DIR).listFiles().orEmpty()
            .filter { it.isFile && isCellEntry(it.name) }
            .forEach { result += (META_PREFIX + "cells/" + it.name) to it }
        return result.sortedBy { it.first }
    }

    /**
     * 底部位置、留白、调低和键盘量到的底部诊断是按这台机器的导航方式和屏幕定的：
     * 带到别的机器上就是错的（12-13 群友：手机导出的设置导进 OPPO 平板，没调过却带着手机的「留白 11 dp」，
     * 横屏键盘底下时有时无一条白线）。导出不写，导入不覆盖，换机器后按新机器自动判断。
     * 横竖屏分开记的值带 `@portrait`/`@landscape` 后缀，一起算。
     */
    private val BOTTOM_CALIBRATION_KEYS = setOf(
        SettingsPreferences.KEY_KEYBOARD_BOTTOM_PADDING_DP,
        SettingsPreferences.KEY_KEYBOARD_BOTTOM_LOWERING_DP,
        SettingsPreferences.KEY_KEYBOARD_BOTTOM_EDGE_LOWERING_DP,
        SettingsPreferences.KEY_KEYBOARD_BOTTOM_LOWERING_LIMIT_DP,
        SettingsPreferences.KEY_KEYBOARD_BOTTOM_DIAGNOSTIC,
        SettingsPreferences.KEY_KEYBOARD_BOTTOM_POSITION,
        SettingsPreferences.KEY_EDGE_TO_EDGE_KEYBOARD,
    )

    internal fun isBottomCalibrationKey(key: String): Boolean =
        key.substringBefore('@') in BOTTOM_CALIBRATION_KEYS

    internal fun stripDeviceState(json: String): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList()
            .filter { it in DEVICE_STATE_KEYS || it.startsWith("device_") || isBottomCalibrationKey(it) }
            .forEach { root.remove(it) }
        return root.toString()
    }

    /** 关闭「包含词库和学习记录」导出时，一并剔除存在主设置里的外语/直上屏选词学习键。 */
    internal fun stripPersonalLearningPrefs(json: String): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList()
            .filter(com.kingzcheung.xime.association.DirectWordLearning::isLearningPrefKey)
            .forEach { root.remove(it) }
        return root.toString()
    }

    /**
     * 写本地备份包到 [output]，返回写入的文件数（不含设置 JSON）。[clipboard]：剪贴板记录 JSON，null 不写；
     * [typingStats]：打字统计文本（[TYPING_STATS_ENTRY]），null 不写。
     */
    fun writeLocalBackup(context: Context, output: OutputStream, includePersonal: Boolean, clipboard: String? = null,
        typingStats: String? = null): Int {
        val settingsPrefs = context.getSharedPreferences(PREFS_NAME_SETTINGS, Context.MODE_PRIVATE)
        if (!KeySettingsBackup.canonical(prefsToJson(settingsPrefs))) {
            runCatching {
                KeysConfigHelper.loadConfig(context)
                LetterSwipeBindings.load(context, false)
            }
        }
        val strippedSettings = stripDeviceState(prefsToJson(settingsPrefs))
        val settings = if (includePersonal) strippedSettings else stripPersonalLearningPrefs(strippedSettings)
        val keySnapshot = KeySettingsBackup.canSnapshotInArchive(settings)
        // 导出前触发一次自定义音效方案读取，保证套用当前方案的音频与索引一致。
        runCatching { CustomKeySoundManager.listPacks(context) }
        val files = localBackupFiles(context.filesDir, includePersonal)
        ZipOutputStream(output).use { zos ->
            fun put(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name)); zos.write(bytes); zos.closeEntry()
            }
            val manifest = org.json.JSONObject()
                .put("app", "CfIME")
                .put("format", FORMAT_VERSION)
                .put("versionName", BuildConfig.VERSION_NAME)
                .put("versionCode", BuildConfig.VERSION_CODE)
                .put("createdAt", System.currentTimeMillis())
                .put("personalData", includePersonal)
            if (keySnapshot) manifest.put("keySettingsSnapshot", KeySettingsBackup.SNAPSHOT_VERSION)
            put(META_PREFIX + "manifest.json", manifest.toString(2).toByteArray(Charsets.UTF_8))
            put(META_PREFIX + "settings.json", settings.toByteArray(Charsets.UTF_8))
            SETTINGS_PREFS.forEach { name ->
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                if (prefs.all.isNotEmpty()) put(META_PREFIX + "prefs/$name.json", prefsToJson(prefs).toByteArray(Charsets.UTF_8))
            }
            PARTIAL_PREFS.forEach { (name, keys) ->
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                if (prefs.all.keys.any { it in keys })
                    put(META_PREFIX + "prefs/$name.json", keepKeys(prefsToJson(prefs), keys).toByteArray(Charsets.UTF_8))
            }
            clipboard?.let { put(CLIPBOARD_ENTRY, it.toByteArray(Charsets.UTF_8)) }
            typingStats?.let { put(TYPING_STATS_ENTRY, it.toByteArray(Charsets.UTF_8)) }
            files.forEach { (name, file) ->
                zos.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        Log.i(TAG, "Local backup written: files=${files.size} personal=$includePersonal")
        return files.size
    }

    /** 导出到用户选择的文档 Uri。 */
    fun exportTo(context: Context, uri: Uri, includePersonal: Boolean, includeClipboardHistory: Boolean = false): Result<Int> = runCatching {
        val clipboard = clipboardBackupJson(context, includeClipboardHistory)
        val typingStats = typingStatsBackupText(context)
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("无法写入所选位置")
        output.use { writeLocalBackup(context, it, includePersonal, clipboard, typingStats) }
    }.onFailure { Log.e(TAG, "exportTo failed", it) }

    /** 备份包字节，内容和「导出备份」一样（WebDAV 上传用）。 */
    fun archiveBytes(context: Context, includePersonal: Boolean, includeClipboardHistory: Boolean): ByteArray {
        val clipboard = clipboardBackupJson(context, includeClipboardHistory)
        val typingStats = typingStatsBackupText(context)
        return java.io.ByteArrayOutputStream().also { writeLocalBackup(context, it, includePersonal, clipboard, typingStats) }.toByteArray()
    }

    /** 从别处（WebDAV）下载的备份包：太大或不是 CyIME 备份时拒绝，和 [readBackup] 同一条规矩。 */
    fun checkDownloadedBackup(bytes: ByteArray): ByteArray {
        require(bytes.size <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
        require(isCyimeBackup(bytes)) { unrecognizedBackupMessage(bytes, downloaded = true) }
        return bytes
    }

    /** 读取用户选择的备份包；不是 CyIME 备份时拒绝，避免把任意 zip 解进 rime 目录。 */
    fun readBackup(context: Context, uri: Uri): Result<ByteArray> = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                total += read
                require(total <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: error("无法读取所选文件")
        require(isCyimeBackup(bytes)) { unrecognizedBackupMessage(bytes) }
        bytes
    }

    internal fun isKeySettingsBackupJson(bytes: ByteArray): Boolean =
        detectJsonBackupKind(bytes) == KeySettingsBackup.FORMAT

    internal fun isPortableBackupJson(bytes: ByteArray): Boolean =
        detectJsonBackupKind(bytes) == PORTABLE_JSON_KIND

    /** 「跨端备份（JSON）」的类型名（[detectJsonBackupKind]）。 */
    internal const val PORTABLE_JSON_KIND = "cyime-portable"

    /**
     * 用户在「从备份恢复」里选的文件是不是那两种 JSON 备份（[KeySettingsBackup.FORMAT] / [PORTABLE_JSON_KIND]）；手机 ZIP 备份或认不出时 null。
     * 12-13 P0 排查：1.16.11 只读一次 read()、只认 64 KB 以内的 JSON，大一点的按键备份、跨端备份不会自动分流，
     * read() 一次读不满时小文件也认不出。这里循环读满：开头是 ZIP（PK）立刻停；不是 `{` 开头的也立刻停；
     * 是 JSON 就读到 [PortableBackup.MAX_BYTES] 为止（各自的读取再按各自上限校验）。
     */
    internal fun probeJsonBackupKind(input: java.io.InputStream): String? {
        val head = readUpTo(input, 4)
        if (head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) return null
        val first = head.firstOrNull { it != ' '.code.toByte() && it != '\n'.code.toByte() && it != '\r'.code.toByte() &&
            it != '\t'.code.toByte() && it != 0xEF.toByte() && it != 0xBB.toByte() && it != 0xBF.toByte() }
        if (first != null && first != '{'.code.toByte()) return null
        val all = head + readUpTo(input, PortableBackup.MAX_BYTES - head.size + 1)
        if (all.size > PortableBackup.MAX_BYTES) return null
        return detectJsonBackupKind(all)
    }

    /** 读到 [limit] 字节或读完为止；read() 一次不保证读满，要循环。 */
    internal fun readUpTo(input: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (out.size() < limit) {
            val read = input.read(chunk, 0, minOf(chunk.size, limit - out.size()))
            if (read < 0) break
            out.write(chunk, 0, read)
        }
        return out.toByteArray()
    }

    private fun detectJsonBackupKind(bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > PortableBackup.MAX_BYTES) return null
        val firstNonWs = bytes.firstOrNull { it != ' '.code.toByte() && it != '\n'.code.toByte() &&
            it != '\r'.code.toByte() && it != '\t'.code.toByte() && it != 0xEF.toByte() &&
            it != 0xBB.toByte() && it != 0xBF.toByte() } ?: return null
        if (firstNonWs != '{'.code.toByte()) return null
        return runCatching {
            val root = org.json.JSONObject(bytes.toString(Charsets.UTF_8))
            when {
                root.optString("format") == KeySettingsBackup.FORMAT -> KeySettingsBackup.FORMAT
                root.has("schema") && root.has("phrases") -> PORTABLE_JSON_KIND
                else -> null
            }
        }.getOrNull()
    }

    internal fun unrecognizedBackupMessage(bytes: ByteArray, downloaded: Boolean = false): String = when (detectJsonBackupKind(bytes)) {
        KeySettingsBackup.FORMAT ->
            "所选文件是「自定义按键备份」（.cyime-keys.json），请使用下方「自定义按键备份 → 导入按键」恢复"
        PORTABLE_JSON_KIND ->
            "所选文件是「跨端备份（JSON）」，请使用下方「跨端备份（JSON） → 导入 JSON」恢复"
        else -> if (downloaded) "此文件不是有效的 CyIME 备份" else "所选文件不是 CfIME 备份"
    }

    internal fun isCyimeBackup(bytes: ByteArray): Boolean = runCatching {
        ZipInputStream(bytes.inputStream()).use { input ->
            generateSequence { input.nextEntry }.any { incomingEntry(it.name) == META_PREFIX + "settings.json" }
        }
    }.getOrDefault(false)

    /**
     * 恢复后重新部署 Rime 并刷新自定义布局缓存，使设置立即生效。
     * 12-13 P0 排查：以前文件写进去以后布局或方案加载失败，只报「已写入，但…失败」，坏设置留在机器上，键盘可能就此起不来。
     * 现在写进去之前的文件和设置留一份（[BackupRestoreTransaction.Receipt]），加载或部署失败就整份退回去再部署一次，
     * 报「恢复失败，已退回恢复前的设置」。全部成功才算恢复完成。
     */
    suspend fun importBackup(context: Context, bytes: ByteArray): Result<Unit> {
        val receipt = restoreArchiveKeepingUndo(context, bytes).getOrElse { return Result.failure(it) }
        val reloadFailure = runCatching { reloadAfterRestore(context) }.exceptionOrNull()
        val deployed = reloadFailure == null &&
            runCatching { com.kingzcheung.xime.rime.RimeConfigHelper.redeploy(context) }.getOrDefault(false)
        if (reloadFailure == null && deployed) {
            receipt.discard()
            mergeClipboardAfterRestore(context, bytes)
            return Result.success(Unit)
        }
        val why = reloadFailure?.let { "布局或按键配置加载失败：${it.message ?: it.javaClass.simpleName}" } ?: "输入方案重新部署失败"
        Log.w(TAG, "restore rolled back: $why", reloadFailure)
        val undone = com.kingzcheung.xime.rime.RimeEngine.getInstance().restoreUserData { receipt.rollback() }
        val rollbackReloadOk = runCatching { reloadAfterRestore(context) }
            .onFailure { Log.w(TAG, "reload after rollback failed", it) }
            .isSuccess
        val rollbackDeployed = rollbackReloadOk &&
            runCatching { com.kingzcheung.xime.rime.RimeConfigHelper.redeploy(context) }
                .onFailure { Log.w(TAG, "redeploy after rollback failed", it) }
                .getOrDefault(false)
        return Result.failure(Exception(rollbackFailureMessage(why, undone, rollbackDeployed)))
    }

    internal fun rollbackFailureMessage(why: String, undone: Result<Unit>, rollbackDeployed: Boolean): String = when {
        undone.isFailure -> "恢复失败（$why），退回恢复前的设置也没成功：${undone.exceptionOrNull()?.message ?: "未知错误"}"
        rollbackDeployed -> "恢复失败（$why），已退回恢复前的设置，键盘照旧可用"
        else -> "恢复失败（$why），已退回恢复前的设置，但输入方案重新部署未完成，请重启输入法或手动重新部署"
    }

    internal fun reloadAfterRestore(context: Context) {
        com.kingzcheung.xime.association.DirectWordLearning.clearCache()
        // 悬浮语音小键盘的配置靠内存版本号刷新：备份里可能换了形态、皮肤，先通知键盘与设置页重读。
        FloatingVoicePadPreferences.notifyRestored()
        CustomKeyboardLayouts.load(context)
        // 自定义双拼只备份键位表，方案文件按它重新生成。
        DoublePinyinSchemes.install(context, SchemaManager.getRimeDir(context))
        KeysConfigHelper.loadConfig(context)
        // 视觉工坊：皮肤图片内存缓存清空（磁盘已由备份覆盖），自定义字体按恢复后的皮肤配置重新解析。
        runCatching { StudioSkinImageManager.clearMemoryCache() }
            .onFailure { Log.w(TAG, "clear studio skin image cache failed", it) }
        // 备份可能换掉了 studio_saved_skins/ 下的槽位文件，丢掉槽位摘要缓存（皮肤选择面板首帧读它）。
        runCatching { StudioSkinPackageManager.invalidateSavedSlotsCache() }
            .onFailure { Log.w(TAG, "invalidate saved skin slots cache failed", it) }
        runCatching {
            val typo = KeyCustomStyleStore.load(context).activeTypography()
            com.kingzcheung.xime.ui.keyboard.AppFonts.setStudioFontOverride(
                keyFontFile = typo.resolvedKeyFont(),
                candidateFontFile = typo.resolvedCandidateFont(),
                commentFontFile = typo.resolvedCommentFont(),
                keyLabelFontFile = typo.resolvedKeyLabelFont(),
                forceReload = true,
            )
        }.onFailure { Log.w(TAG, "reload studio fonts failed", it) }
        runCatching { CustomKeySoundManager.bumpRevision(context) }
            .onFailure { Log.w(TAG, "bump custom key sound revision failed", it) }
    }

    /** 剪贴板记录、打字统计合并进来，已有的不重复；这一步失败不算恢复失败。只在恢复成功后做（合并的记录退不回去）。 */
    private suspend fun mergeClipboardAfterRestore(context: Context, bytes: ByteArray) {
        runCatching {
            clipboardEntry(bytes)?.let { json ->
                com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context)
                    .importItems(com.kingzcheung.xime.clipboard.ClipboardImport.parse(json))
            }
        }.onFailure { Log.w(TAG, "restore clipboard failed", it) }
        // 常用语从磁盘重新加载：单例里还是恢复前的内存数据，不重读的话面板里看到的还是旧内容。
        runCatching { com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(context).reload() }
            .onFailure { Log.w(TAG, "reload clipboard favorites failed", it) }
        // 打字统计合并进现在的（不覆盖，重装后新打的不丢）；这一步失败也不算恢复失败。
        runCatching {
            typingStatsEntry(bytes)?.let { com.kingzcheung.xime.stats.TypingStats.restoreBackup(context, it) }
        }.onFailure { Log.w(TAG, "restore typing stats failed", it) }
    }

    internal fun preferenceStore(context: Context): BackupPreferenceStore = object : BackupPreferenceStore {
        override fun validate(json: ByteArray) { parsePrefs(json) }
        override fun snapshot(name: String) = prefsToJson(context.getSharedPreferences(name, Context.MODE_PRIVATE)).toByteArray()
        override fun restore(name: String, json: ByteArray, replace: Boolean, replaceKeyPrefs: Boolean) {
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            // 回滚快照（replace）原样写回；备份内容不覆盖本机部署状态
            val data = when {
                replace -> json
                name == PREFS_NAME_SETTINGS -> stripDeviceState(json.toString(Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
                // 只认允许的键，备份包写不进固定条目
                name in PARTIAL_PREFS -> keepKeys(json.toString(Charsets.UTF_8), PARTIAL_PREFS.getValue(name)).toByteArray(Charsets.UTF_8)
                else -> json
            }
            val removeKeys = if (replaceKeyPrefs && name == PREFS_NAME_SETTINGS && !replace) {
                KeySettingsBackup.replacedKeys(prefs.all.keys, parsePrefs(data).keys)
            } else {
                emptySet()
            }
            restorePrefsJson(prefs, data, replace, removeKeys)
            if (name == PREFS_NAME_SETTINGS) {
                com.kingzcheung.xime.association.DirectWordLearning.clearCache()
            }
        }
    }

    /** 和 [restoreArchive] 一样写进去，但留着写之前的文件和设置，调用方确认能用了再 [BackupRestoreTransaction.Receipt.discard]。 */
    internal fun restoreArchiveKeepingUndo(context: Context, bytes: ByteArray): Result<BackupRestoreTransaction.Receipt> {
        val filesDir = context.filesDir
        val store = preferenceStore(context)
        var receipt: BackupRestoreTransaction.Receipt? = null
        return com.kingzcheung.xime.rime.RimeEngine.getInstance().restoreUserData {
            BackupRestoreTransaction.begin(filesDir, store, bytes).map { receipt = it }
        }.map { receipt ?: error("恢复没有留下回退记录") }
            .onFailure { e -> Log.e(TAG, "restoreArchiveKeepingUndo failed", e) }
    }

    /** 校验 zip 条目路径并解压覆盖（rime 文件 + META 元数据路由），Android 入口。 */
    fun restoreArchive(context: Context, bytes: ByteArray): Result<Unit> {
        val filesDir = context.filesDir
        val store = preferenceStore(context)
        return com.kingzcheung.xime.rime.RimeEngine.getInstance().restoreUserData {
            BackupRestoreTransaction.restore(filesDir, store, bytes)
        }.onSuccess {
            Log.i(TAG, "Restore done -> ${filesDir.path}")
        }.onFailure { e ->
            Log.e(TAG, "restoreArchive failed", e)
        }
    }

    // ---- prefs 备份/恢复（JSON，类型保留：b/i/l/f/s/ss） ----

    /** 序列化 prefs 全部键值（插件配置值为密文字符串，原样存取，不在备份链路解密）。 */
    fun prefsToJson(prefs: SharedPreferences): String {
        val root = org.json.JSONObject()
        for ((key, value) in prefs.all) {
            val entry = org.json.JSONObject()
            when (value) {
                is Boolean -> entry.put("t", "b").put("v", value)
                is Int -> entry.put("t", "i").put("v", value)
                is Long -> entry.put("t", "l").put("v", value)
                is Float -> entry.put("t", "f").put("v", value.toDouble())
                is String -> entry.put("t", "s").put("v", value)
                is Set<*> -> entry.put("t", "ss").put("v", org.json.JSONArray(value))
                else -> continue
            }
            root.put(key, entry)
        }
        return root.toString()
    }

    /** 按 [prefsToJson] 的类型标注恢复 prefs（合并写，不删除备份中不存在的新增键）。 */
    internal fun parsePrefs(json: ByteArray): Map<String, Any> {
        val root = org.json.JSONObject(json.toString(Charsets.UTF_8))
        return root.keys().asSequence().associateWith { key ->
            val entry = root.getJSONObject(key)
            when (entry.getString("t")) {
                "b" -> entry.getBoolean("v")
                "i" -> entry.getInt("v")
                "l" -> entry.getLong("v")
                "f" -> entry.getDouble("v").toFloat()
                "s" -> entry.getString("v")
                "ss" -> entry.getJSONArray("v").let { arr ->
                    (0 until arr.length()).mapTo(mutableSetOf()) { arr.getString(it) }
                }
                else -> error("不支持的设置类型: $key")
            }
        }
    }

    fun restorePrefsJson(
        prefs: SharedPreferences,
        json: ByteArray,
        replace: Boolean = false,
        removeKeys: Set<String> = emptySet(),
    ) {
        val values = parsePrefs(json)
        val editor = prefs.edit()
        if (replace) editor.clear()
        removeKeys.forEach { editor.remove(it) }
        values.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        check(editor.commit()) { "写入设置失败" }
    }

    /** 文件管理导出的设置条目；插件配置可能含密码，插件及其注册表一律不打包。 */
    internal fun collectMetaEntries(context: Context): List<Pair<String, ByteArray>> {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        val settingsPrefs = context.getSharedPreferences(PREFS_NAME_SETTINGS, Context.MODE_PRIVATE)
        entries += (META_PREFIX + "settings.json") to
            stripDeviceState(prefsToJson(settingsPrefs)).toByteArray(Charsets.UTF_8)
        return entries
    }
}
