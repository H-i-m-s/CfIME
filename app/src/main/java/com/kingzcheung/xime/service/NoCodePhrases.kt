package com.kingzcheung.xime.service

import android.content.Context
import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.DoublePinyinSchemes
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputMode
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.settings.NoCodePhraseStore
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * 没填编码的短语编译好之后的两份缓存：全拼/字面那套一份，某个双拼方案一份。
 *
 * 每份各带自己的文件戳和方案标记：中文那条按当前方案取一份，数字、英文那两条一律取全拼那份。
 * 两条路交替调用时互不冲掉，只有自己那份的文件或方案变了才重编。上限就是两份：换双拼方案时换掉双拼那格，全拼那格不动。
 */
internal class PhraseCache {
    data class Stamp(val path: String, val modified: Long, val length: Long)

    /** 用哪套码：[double] 表示双拼，[scheme] 是方案标记（方案认不出来时是空串）。 */
    data class Mode(val double: Boolean, val scheme: String = "")

    private class Built(val stamp: Stamp, val mode: Mode, val phrases: List<PhraseReadings.Phrase>)

    @Volatile private var plain: Built? = null

    @Volatile private var doubled: Built? = null

    /** 这一份已经按 [stamp]、[mode] 编好了就是它；没有、或者文件方案已经变了是 null（要重编）。 */
    fun get(stamp: Stamp, mode: Mode): List<PhraseReadings.Phrase>? =
        (if (mode.double) doubled else plain)?.takeIf { it.stamp == stamp && it.mode == mode }?.phrases

    fun put(stamp: Stamp, mode: Mode, phrases: List<PhraseReadings.Phrase>) {
        if (mode.double) doubled = Built(stamp, mode, phrases) else plain = Built(stamp, mode, phrases)
    }
}

/**
 * 「我的短语」里没填编码的那些，靠读音进候选（比对见 [PhraseReadings]）。
 *
 * 三条路都从这里取：中文拼音那条按 26 键的全拼和双拼比（[matching]）；数字键盘、英文键盘那两条
 * 不看语言和布局，一律按全拼/字面那套比（[matchingLiteral]），打的不是双拼码。
 * 九键、14 键、合并键布局中文那条不做（打的不是字母），注音、五笔这些也不碰。
 * 双拼方案照个人词库那边已有的取法（[DoublePinyinSchemes.find]）；取不到方案（Rime 自带、我们没建键位表的双拼）
 * 就不给，不拿全拼码去比双拼的输入。
 *
 * 性能：词表按文件戳缓存，每个字的候选码在文件变化或换方案时一次算好，编好的按「用不用双拼方案」两份缓存（[PhraseCache]）；
 * 读音表只读一次、常驻。按键时不再碰读音表，也不建任何映射表。
 */
internal object NoCodePhrases {
    private const val TAG = "NoCodePhrases"

    @Volatile private var words: Pair<PhraseCache.Stamp, List<String>>? = null

    private val cache = PhraseCache()

    /** 读音表常驻；[HanziPinyin] 自己已经读进来时直接共用它的那一份。 */
    @Volatile private var table: HanziPinyin.Table? = null

    /** 两份各有一个：一份在后台编的时候不挡另一份，两份互不干扰。 */
    private val plainBuilding = AtomicBoolean(false)
    private val doubleBuilding = AtomicBoolean(false)
    private val warmed = AtomicBoolean(false)
    @Volatile private var probedSchema: String? = null

    /**
     * 键盘起来时在后台把读音表读进来（只有真有没编码的短语时才读），第一次按键就不用等；
     * 没有这份文件时只多读一个小文件。
     */
    fun warm(context: Context) {
        if (!warmed.compareAndSet(false, true)) return
        val app = context.applicationContext
        thread(name = "no-code-phrases-warm", isDaemon = true) {
            runCatching { NoCodePhraseStore.read(NoCodePhraseStore.file(app)) }
                .getOrNull()?.takeIf { it.isNotEmpty() } ?: return@thread
            HanziPinyin.load(app)
        }
    }

    /**
     * 输入 [typed]（已归一成小写字母）该插进来的没编码短语，最多 [limit] 条。
     * 只看中文键盘、26 键；[taken] 是引擎候选和编码短语里已经有的内容。
     */
    fun matching(
        context: Context,
        schemaId: String?,
        profile: InputProfile,
        typed: String,
        threshold: Int,
        taken: Set<String>,
        limit: Int = ChinesePhrases.LIMIT,
    ): List<String> {
        if (limit <= 0 || typed.isEmpty()) return emptyList()
        if (profile.language != InputLanguage.CHINESE || profile.mode != InputMode.KEYBOARD) return emptyList()
        // 九键、14 键、17/18 键和自带键位的合并布局打的不是拼音字母，这一单不做。
        if (profile.layout.kind != LayoutKind.ALPHABETIC) return emptyList()
        val scheme = when (profile.scheme) {
            InputScheme.PINYIN -> null
            InputScheme.DOUBLE_PINYIN -> doublePinyin(context, schemaId) ?: return emptyList()
            else -> return emptyList()
        }
        val phrases = compiled(context, scheme) ?: return emptyList()
        return PhraseReadings.matching(typed, threshold, phrases, taken, limit)
    }

    /**
     * 不看语言和布局的那一路：数字键盘给的数字串（已换成半角）、英文键盘给的字母串（已转小写），
     * 都拿短语每个字的候选码去消耗 [typed]。这两种形态打的都不是双拼码，一律用全拼/字面那套编译结果
     * （[compiled] 传空的方案），和用户当前是不是双拼无关。
     * 门槛由调用方按「数字」「英文」那两档给（[com.kingzcheung.xime.settings.PhraseMatchPreferences]）。
     */
    fun matchingLiteral(
        context: Context,
        typed: String,
        threshold: Int,
        taken: Set<String>,
        limit: Int = PhraseReadings.LIMIT,
    ): List<String> {
        if (limit <= 0 || typed.isEmpty()) return emptyList()
        val phrases = compiled(context, null) ?: return emptyList()
        return PhraseReadings.matching(typed, threshold, phrases, taken, limit)
    }

    /**
     * 按方案取这一份编译好的短语：[scheme] 为空是全拼/字面那套。编好的按「用不用双拼方案」两份缓存，
     * 所以中文双拼和数字、英文交替按键也不会互相冲掉。读音表还没读进来时返回 null（顺手在后台编一份）。
     */
    private fun compiled(context: Context, scheme: DoublePinyinScheme?): List<PhraseReadings.Phrase>? {
        val file = NoCodePhraseStore.file(context)
        val stamp = PhraseCache.Stamp(file.path, file.lastModified(), file.length())
        val mode = PhraseCache.Mode(scheme != null, scheme?.let { "${it.id}#${it.hashCode()}" }.orEmpty())
        cache.get(stamp, mode)?.let { return it }
        val resident = HanziPinyin.loadedTable() ?: table
        if (resident == null) {
            buildInBackground(context, file, stamp, mode, scheme)
            return null
        }
        table = resident
        // 文件或方案变了才走到这里：几百条的编译在毫秒量级，一次性算好存起来，之后每键只查这个列表。
        val phrases = PhraseReadings.compile(wordsOf(file, stamp), resident, scheme)
        cache.put(stamp, mode, phrases)
        return phrases
    }

    /** 当前方案的双拼键位；不是双拼方案、或者我们没建这套键位表时为空（调用方据此不给）。 */
    private fun doublePinyin(context: Context, schemaId: String?): DoublePinyinScheme? {
        val id = schemaId?.takeIf { it.isNotEmpty() } ?: return null
        DoublePinyinSchemes.find(id)?.let { return it }
        // 自建方案要先读一次键位表才查得到；每个方案只试一次，别每键读文件。
        if (probedSchema == id) return null
        probedSchema = id
        if (!DoublePinyinSchemes.isGenerated(id)) return null
        DoublePinyinSchemes.load(context)
        return DoublePinyinSchemes.find(id)
    }

    private fun wordsOf(file: File, stamp: PhraseCache.Stamp): List<String> =
        words?.takeIf { it.first == stamp }?.second ?: NoCodePhraseStore.read(file).also { words = stamp to it }

    private fun buildInBackground(
        context: Context,
        file: File,
        stamp: PhraseCache.Stamp,
        mode: PhraseCache.Mode,
        scheme: DoublePinyinScheme?,
    ) {
        val building = if (mode.double) doubleBuilding else plainBuilding
        if (!building.compareAndSet(false, true)) return
        val app = context.applicationContext
        thread(name = "no-code-phrases", isDaemon = true) {
            try {
                val list = NoCodePhraseStore.read(file)
                words = stamp to list
                if (list.isEmpty()) {
                    cache.put(stamp, mode, emptyList())
                    return@thread
                }
                val resident = HanziPinyin.loadedTable() ?: HanziPinyin.readTable(app)
                table = resident
                cache.put(stamp, mode, PhraseReadings.compile(list, resident, scheme))
            } catch (error: Exception) {
                // 读失败先记成空表，别每键都去开一次文件；换个文件（戳变了）再试。
                cache.put(stamp, mode, emptyList())
                FileLogger.w(TAG, "无编码短语读音表读取失败：${error.message}")
            } finally {
                building.set(false)
            }
        }
    }
}
