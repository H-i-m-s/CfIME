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
 * 「我的短语」里没填编码的那些，靠读音进候选（比对见 [PhraseReadings]）。
 *
 * 只做 26 键的全拼和双拼：九键、14 键、合并键布局这一单不做（打的不是字母），注音、五笔这些也不碰。
 * 双拼方案照个人词库那边已有的取法（[DoublePinyinSchemes.find]）；取不到方案（Rime 自带、我们没建键位表的双拼）
 * 就不给，不拿全拼码去比双拼的输入。
 *
 * 性能：词表按文件戳缓存，每个字的候选码在文件变化或换方案时一次算好；读音表只读一次、常驻；
 * 按键时不再碰读音表，也不建任何映射表。
 */
internal object NoCodePhrases {
    private const val TAG = "NoCodePhrases"

    private data class Stamp(val path: String, val modified: Long, val length: Long)

    /** 编译时用的是哪套码：全拼，或者某个双拼方案（方案改了 hashCode 会变）。 */
    private data class Mode(val double: Boolean, val scheme: String)

    private class Built(
        val stamp: Stamp,
        val mode: Mode,
        val phrases: List<PhraseReadings.Phrase>,
    )

    @Volatile private var words: Pair<Stamp, List<String>>? = null
    @Volatile private var built: Built? = null

    /** 读音表常驻；[HanziPinyin] 自己已经读进来时直接共用它的那一份。 */
    @Volatile private var table: HanziPinyin.Table? = null

    private val building = AtomicBoolean(false)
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
        val file = NoCodePhraseStore.file(context)
        val stamp = Stamp(file.path, file.lastModified(), file.length())
        val mode = Mode(scheme != null, scheme?.let { "${it.id}#${it.hashCode()}" }.orEmpty())
        built?.takeIf { it.stamp == stamp && it.mode == mode }?.let {
            return PhraseReadings.matching(typed, threshold, it.phrases, taken, limit)
        }
        val resident = HanziPinyin.loadedTable() ?: table
        if (resident == null) {
            buildInBackground(context, file, stamp, mode, scheme)
            return emptyList()
        }
        table = resident
        // 文件变了才走到这里：几百条的编译在毫秒量级，一次性算好存起来，之后每键只查这个列表。
        val phrases = PhraseReadings.compile(wordsOf(file, stamp), resident, scheme)
        built = Built(stamp, mode, phrases)
        return PhraseReadings.matching(typed, threshold, phrases, taken, limit)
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

    private fun wordsOf(file: File, stamp: Stamp): List<String> =
        words?.takeIf { it.first == stamp }?.second ?: NoCodePhraseStore.read(file).also { words = stamp to it }

    private fun buildInBackground(
        context: Context,
        file: File,
        stamp: Stamp,
        mode: Mode,
        scheme: DoublePinyinScheme?,
    ) {
        if (!building.compareAndSet(false, true)) return
        val app = context.applicationContext
        thread(name = "no-code-phrases", isDaemon = true) {
            try {
                val list = NoCodePhraseStore.read(file)
                words = stamp to list
                if (list.isEmpty()) {
                    built = Built(stamp, mode, emptyList())
                    return@thread
                }
                val resident = HanziPinyin.loadedTable() ?: HanziPinyin.readTable(app)
                table = resident
                built = Built(stamp, mode, PhraseReadings.compile(list, resident, scheme))
            } catch (error: Exception) {
                // 读失败先记成空表，别每键都去开一次文件；换个文件（戳变了）再试。
                built = Built(stamp, mode, emptyList())
                FileLogger.w(TAG, "无编码短语读音表读取失败：${error.message}")
            } finally {
                building.set(false)
            }
        }
    }
}
