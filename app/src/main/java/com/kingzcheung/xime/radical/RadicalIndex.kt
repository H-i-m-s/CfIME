package com.kingzcheung.xime.radical

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.kingzcheung.xime.util.FileLogger
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * 拆字索引的只读查询端。
 *
 * 数据是构建期生成的 assets/radical_index.bin（由 prepareRadicalIndex 从拆字码表转出，格式见
 * app/build-logic/tasks-radical-index.gradle.kts）。这份文件在 APK 里不压缩存放（noCompress），
 * 所以拿 AssetManager.openFd 给出的那段区间直接映射进内存：不复制、不解压、不把整张表解析成对象，
 * 每次查询都在字节上二分，只把命中的那几条字解成字符串。
 *
 * 表的结构：40 字节头 + StringPool（键、字和带点部件码共用的 UTF-8 拼接串，无分隔）+ KeyTable（每条 12 字节，
 * 按 UTF-8 字节序升序）+ EntryTable（每条 16 字节，同一个键的条目连续成段，段内已按权重、字频排好）。
 * 键的比较按 UTF-8 无符号逐字节做，和构建端的排序规则一致，不先把键解码成 String 再比。
 *
 * 这一单只负责查询：加载、释放、完整码查询、前缀查询、空闲释放。候选展示、按键接管、读音都不在这里，
 * 也不读任何设置。
 *
 * 查询可能在后台线程调用：映射的建立与撤销都在 [lock] 上串行，撤销不会踩到正在读的映射。
 */
object RadicalIndex {
    private const val TAG = "RadicalIndex"
    private const val ASSET = "radical_index.bin"

    private const val HEADER_BYTES = 40
    private const val VERSION = 2
    private const val KEY_RECORD_BYTES = 12
    private const val ENTRY_RECORD_BYTES = 16

    /** 前缀查询最多看这么多个键：一两个字母的前缀（比如 a）底下挂着大半张表，不设上限会扫穿。 */
    private const val PREFIX_MAX_KEYS = 400

    /** 闲置多久撤掉映射。写死在这里，不进设置页、用户不可见，也没有开关。 */
    private const val IDLE_RELEASE_MS = 60_000L

    private val MAGIC = byteArrayOf('R'.code.toByte(), 'D'.code.toByte(), 'L'.code.toByte(), 'K'.code.toByte())

    /**
     * 一条候选：字、码表里的权重（越大越靠前；段内顺序已经按它排好，这里原样带着），
     * 以及原表里的带点部件码（如 bai'shao，显示编码按它补分隔符；旧构造处可以不带）。
     */
    data class Entry(val text: String, val weight: Int, val dottedCode: String = "")

    /** 映射进来的一份索引。头字段在建立时读好，之后只读，不再从字节里重复解析。 */
    private class Index(
        val buffer: MappedByteBuffer,
        val entryCount: Int,
        val keyCount: Int,
        val keyTableOffset: Int,
        val entryTableOffset: Int,
        val poolStart: Int,
        val poolEnd: Int,
    )

    /** 映射、撤销、查询都在这把锁上串行。查询很短（纯内存 + 二分），换来撤销不会踩到正在读的映射。 */
    private val lock = Any()

    @Volatile
    private var index: Index? = null

    /** 第一次加载时记下的 Application：查询没有 Context 参数，释放之后靠它重新加载。 */
    @Volatile
    private var appContext: Context? = null

    /** 最后一次查询或加载的时刻（开机以来的毫秒，含休眠），空闲释放按它算。 */
    @Volatile
    private var lastAccessAt = 0L

    /** 加载失败的日志只写一条，免得每次按键重试都把日志刷满。 */
    @Volatile
    private var failureLogged = false

    private val handler by lazy { Handler(Looper.getMainLooper()) }

    /** 空闲到点就撤映射；还没到点（这中间又来查询了）就按剩余时间再排一次。 */
    private val idleCheck: Runnable = Runnable {
        val idle = SystemClock.elapsedRealtime() - lastAccessAt
        if (idle >= IDLE_RELEASE_MS) {
            FileLogger.w(TAG, "拆字索引空闲 ${idle / 1000} 秒，撤掉映射")
            release()
        } else {
            handler.postDelayed(idleCheck, IDLE_RELEASE_MS - idle)
        }
    }

    /** 映射还在不在。释放之后为 false，下次查询会自己再加载回来。 */
    val isLoaded: Boolean get() = index != null

    /** 条目总数，自检和日志用；没加载时为 0。 */
    val entryCount: Int get() = index?.entryCount ?: 0

    /** 键总数，自检和日志用；没加载时为 0。 */
    val keyCount: Int get() = index?.keyCount ?: 0

    /**
     * 第一次调用时把索引映射进来，之后直接返回 true。magic 或 version 对不上、文件不存在、
     * 长度不够、表越界，一律返回 false 并记日志，不抛异常。
     */
    fun ensureLoaded(context: Context): Boolean {
        // 只留 Application：免得把界面挂在这条常驻的引用上。
        val app = context.applicationContext
        appContext = app
        synchronized(lock) {
            if (index != null) {
                touch()
                return true
            }
            return loadLocked(app)
        }
    }

    /**
     * 撤掉映射并清空状态。Android 上 MappedByteBuffer 没有公开的解除方法，靠反射调 cleaner；
     * 反射被隐藏 API 拦下时降级为丢掉引用，等 GC 回收，不抛异常。两条路都写日志。
     */
    fun release() {
        val current: Index?
        synchronized(lock) {
            current = index
            index = null
            handler.removeCallbacks(idleCheck)
        }
        if (current != null) unmap(current.buffer)
    }

    /**
     * 查一个完整码，返回该键下的全部条目（段内顺序原样保留，即权重降序）。
     * [code] 是去掉单引号的纯字母串（构建端就是这么合并键的），不做任何换算。
     */
    fun lookup(code: String): List<Entry> {
        if (code.isEmpty()) return emptyList()
        val needle = code.toByteArray(Charsets.UTF_8)
        synchronized(lock) {
            val loaded = acquire() ?: return emptyList()
            val position = lowerBound(loaded, needle)
            if (position < 0 || position >= loaded.keyCount) return emptyList()
            val slot = keySlot(loaded, position) ?: return emptyList()
            if (compareKey(loaded, slot, needle) != 0) return emptyList()
            val result = ArrayList<Entry>(slot.entryCount)
            readEntries(loaded, slot.entryStart, slot.entryCount, result, Int.MAX_VALUE)
            return result
        }
    }

    /**
     * 查所有以 [prefix] 开头的键，按键的升序、段内顺序返回，最多 [maxEntries] 条。
     *
     * 先二分找第一个不小于前缀的键，再顺序往后扫到键不再以该前缀开头为止；扫描最多看
     * [PREFIX_MAX_KEYS] 个键、收集到 [maxEntries] 条就停，避免短前缀把整张表走一遍。
     */
    fun lookupPrefix(prefix: String, maxEntries: Int): List<Entry> {
        if (prefix.isEmpty() || maxEntries <= 0) return emptyList()
        val needle = prefix.toByteArray(Charsets.UTF_8)
        synchronized(lock) {
            val loaded = acquire() ?: return emptyList()
            val from = lowerBound(loaded, needle)
            if (from < 0) return emptyList()
            val result = ArrayList<Entry>(minOf(maxEntries, 32))
            var position = from
            var scanned = 0
            while (position < loaded.keyCount && scanned < PREFIX_MAX_KEYS && result.size < maxEntries) {
                val slot = keySlot(loaded, position) ?: break
                if (!startsWith(loaded, slot, needle)) break
                readEntries(loaded, slot.entryStart, slot.entryCount, result, maxEntries)
                scanned++
                position++
            }
            return result
        }
    }

    /**
     * 把整张表的条目按 EntryTable 的顺序读成一份列表（同键内保持权重排好的顺序）。
     * 只有双拼拆字要另建一份内存里的双拼索引时才用（一次性读全表）；平时按键查询仍走按字节二分，
     * 不经过这里。没加载或映射丢了返回空列表。
     */
    fun snapshotEntries(): List<Entry> {
        synchronized(lock) {
            val loaded = acquire() ?: return emptyList()
            val result = ArrayList<Entry>(loaded.entryCount)
            readEntries(loaded, 0, loaded.entryCount, result, Int.MAX_VALUE)
            return result
        }
    }

    /**
     * 距最后访问满 [IDLE_RELEASE_MS] 就把映射撤掉。查询和加载都会自己调它，外部也可以主动排一次。
     * 延迟任务跑在主线程的 Handler 上，真正撤映射只是一次反射调用，不占多少时间。
     */
    fun scheduleReleaseIfIdle() {
        if (index == null) return
        handler.removeCallbacks(idleCheck)
        handler.postDelayed(idleCheck, IDLE_RELEASE_MS)
    }

    /** 记一次访问并重排空闲释放：每来一次查询，释放时间就往后推满 60 秒。 */
    private fun touch() {
        lastAccessAt = SystemClock.elapsedRealtime()
        scheduleReleaseIfIdle()
    }

    /** 拿到当前映射：没有就先用记下的 Application 重新加载。查询一律从它进。 */
    private fun acquire(): Index? {
        index?.let {
            touch()
            return it
        }
        val context = appContext ?: return null
        return if (loadLocked(context)) index else null
    }

    /** 映射 + 校验 + 发布，调用方必须持有 [lock]。 */
    private fun loadLocked(context: Context): Boolean {
        val mapped = map(context) ?: return false
        // 头不对就先把刚建好的映射撤掉，不留一份没人引用的映射等 GC。
        val loaded = parse(mapped) ?: run {
            unmap(mapped)
            return false
        }
        index = loaded
        // 换了一份能用的映射，之前的失败记录作废，下次真出问题还能再记一条。
        failureLogged = false
        touch()
        FileLogger.w(
            TAG,
            "拆字索引就绪：${loaded.entryCount} 条 / ${loaded.keyCount} 个键，${mapped.capacity() / 1024} KB",
        )
        return true
    }

    /** 把安装包里那段不压缩的内容只读映射进来；失败（缺文件、被压缩、长度不合理）返回 null。 */
    private fun map(context: Context): MappedByteBuffer? = try {
        context.assets.openFd(ASSET).use { asset ->
            val length = asset.declaredLength
            if (length <= 0L || length > Int.MAX_VALUE) throw IOException("长度不合理：$length 字节")
            // startOffset/declaredLength 原样交给 map：从 0 映射会把整个 APK 拉进来。
            // 映射建立后与 fd 无关，fd 归 AssetFileDescriptor 关；这里传进去的 FileInputStream 不持有 fd 所有权。
            FileInputStream(asset.fileDescriptor).channel
                .map(FileChannel.MapMode.READ_ONLY, asset.startOffset, length)
        }
    } catch (error: Exception) {
        logFailure("拆字索引映射失败：${error.message}")
        null
    }

    /** 读头并校验；magic、版本、池和两张表的范围有一处不对就整份作废（返回 null）。 */
    private fun parse(buffer: MappedByteBuffer): Index? {
        val size = buffer.capacity()
        if (size < HEADER_BYTES) {
            logFailure("拆字索引只有 $size 字节，不到 $HEADER_BYTES 字节的头")
            return null
        }
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        for (i in MAGIC.indices) {
            if (buffer.get(i) != MAGIC[i]) {
                logFailure("拆字索引 magic 不是 RDLK")
                return null
            }
        }
        val version = u16(buffer, 4)
        if (version != VERSION) {
            logFailure("拆字索引版本 $version 不支持，只认 $VERSION")
            return null
        }
        val entryCount = u32(buffer, 8)
        val keyCount = u32(buffer, 12)
        val poolStart = u32(buffer, 16)
        val poolSize = u32(buffer, 20)
        val keyTableOffset = u32(buffer, 24)
        val entryTableOffset = u32(buffer, 28)
        val poolEnd = poolStart + poolSize
        val keyTableEnd = keyTableOffset + KEY_RECORD_BYTES.toLong() * keyCount
        val entryTableEnd = entryTableOffset + ENTRY_RECORD_BYTES.toLong() * entryCount
        // 边界一律按 Long 算：表里的偏移是 u32，读成 Int 会变成负数，直接比大小会漏掉。
        if (poolStart < HEADER_BYTES || poolEnd > size) {
            logFailure("字符串池越界：$poolStart + $poolSize / $size")
            return null
        }
        if (keyTableOffset < HEADER_BYTES || keyTableEnd > size) {
            logFailure("键表越界：$keyTableOffset + ${KEY_RECORD_BYTES * keyCount} / $size")
            return null
        }
        if (entryTableOffset < HEADER_BYTES || entryTableEnd > size) {
            logFailure("条目表越界：$entryTableOffset + ${ENTRY_RECORD_BYTES * entryCount} / $size")
            return null
        }
        if (keyCount > Int.MAX_VALUE || entryCount > Int.MAX_VALUE) {
            logFailure("拆字索引的条数超出 Int 范围：$entryCount 条 / $keyCount 键")
            return null
        }
        return Index(
            buffer = buffer,
            entryCount = entryCount.toInt(),
            keyCount = keyCount.toInt(),
            keyTableOffset = keyTableOffset.toInt(),
            entryTableOffset = entryTableOffset.toInt(),
            poolStart = poolStart.toInt(),
            poolEnd = poolEnd.toInt(),
        )
    }

    /** 键表里一条记录的解出来的字段。 */
    private class KeySlot(val offset: Int, val length: Int, val entryStart: Int, val entryCount: Int)

    /**
     * 读第 [slot] 个键；记录或它指向的字符串落在池外就返回 null（调用方当作查不到，不崩）。
     * 表整体的范围在 [parse] 里已经校验过，这里只防单条记录被写坏。
     */
    private fun keySlot(loaded: Index, slot: Int): KeySlot? {
        val record = loaded.keyTableOffset + slot * KEY_RECORD_BYTES
        if (record < 0 || record + KEY_RECORD_BYTES > loaded.buffer.capacity()) {
            FileLogger.w(TAG, "键表第 $slot 条越界")
            return null
        }
        val offset = u32(loaded.buffer, record)
        val length = u16(loaded.buffer, record + 4)
        val entryStart = u32(loaded.buffer, record + 6)
        val count = u16(loaded.buffer, record + 10)
        if (!withinPool(loaded, offset, length)) {
            FileLogger.w(TAG, "键表第 $slot 条的键指向池外：$offset + $length")
            return null
        }
        if (entryStart + count > loaded.entryCount) {
            FileLogger.w(TAG, "键表第 $slot 条的条目范围越界：$entryStart + $count / ${loaded.entryCount}")
            return null
        }
        return KeySlot(offset.toInt(), length, entryStart.toInt(), count)
    }

    /** 键和 needle 按 UTF-8 无符号逐字节比较：needle 在前返回负、相同返回 0、needle 在后返回正。 */
    private fun compareKey(loaded: Index, slot: KeySlot, needle: ByteArray): Int {
        val shared = minOf(needle.size, slot.length)
        val buffer = loaded.buffer
        var i = 0
        while (i < shared) {
            val diff = (needle[i].toInt() and 0xFF) - (buffer.get(slot.offset + i).toInt() and 0xFF)
            if (diff != 0) return diff
            i++
        }
        return needle.size - slot.length
    }

    /** 键是否以 [prefix] 开头（逐字节比，不比解码后的字符串）。 */
    private fun startsWith(loaded: Index, slot: KeySlot, prefix: ByteArray): Boolean {
        if (slot.length < prefix.size) return false
        val buffer = loaded.buffer
        for (i in prefix.indices) {
            if ((buffer.get(slot.offset + i).toInt() and 0xFF) != (prefix[i].toInt() and 0xFF)) return false
        }
        return true
    }

    /** 第一个不小于 [needle] 的键下标；整张表都比它小则返回 keyCount；键表有坏记录返回 -1。 */
    private fun lowerBound(loaded: Index, needle: ByteArray): Int {
        var low = 0
        var high = loaded.keyCount - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val slot = keySlot(loaded, middle) ?: return -1
            // compareKey 返回 needle - key：大于 0 说明这个键还比 needle 小，向右收；否则它在候选里。
            if (compareKey(loaded, slot, needle) > 0) low = middle + 1 else high = middle - 1
        }
        return low
    }

    /** 把 [start] 起的 [count] 条按表内顺序读进 [into]，最多读到 [limit] 条；单条越界就到此为止。 */
    private fun readEntries(loaded: Index, start: Int, count: Int, into: MutableList<Entry>, limit: Int) {
        val buffer = loaded.buffer
        var i = 0
        while (i < count && into.size < limit) {
            val record = loaded.entryTableOffset + (start + i) * ENTRY_RECORD_BYTES
            if (record < 0 || record + ENTRY_RECORD_BYTES > buffer.capacity()) {
                FileLogger.w(TAG, "条目表第 ${start + i} 条越界，结果截断")
                return
            }
            val offset = u32(buffer, record)
            val length = u16(buffer, record + 4)
            val codeLength = u16(buffer, record + 6)
            val weight = buffer.getInt(record + 8)
            val codeOffset = u32(buffer, record + 12)
            val text = textAt(loaded, offset, length)
            if (text == null) {
                FileLogger.w(TAG, "条目表第 ${start + i} 条的字指向池外：$offset + $length")
                return
            }
            val dottedCode = if (codeLength == 0) "" else textAt(loaded, codeOffset, codeLength)
            if (dottedCode == null) {
                // 单条的部件码坏了只跳过这一条，不让整批候选消失也不崩。
                FileLogger.w(TAG, "条目表第 ${start + i} 条的部件码指向池外：$codeOffset + $codeLength")
                i++
                continue
            }
            into += Entry(text, weight, dottedCode)
            i++
        }
    }

    /** 按池内偏移和字节长度解一个 UTF-8 串；越界返回 null（不读越界，也不解半截）。 */
    private fun textAt(loaded: Index, offset: Long, length: Int): String? {
        if (!withinPool(loaded, offset, length)) return null
        val bytes = ByteArray(length)
        val buffer = loaded.buffer
        var i = 0
        while (i < length) {
            bytes[i] = buffer.get(offset.toInt() + i)
            i++
        }
        return String(bytes, Charsets.UTF_8)
    }

    /** 一段字节是否完整落在 StringPool 里。 */
    private fun withinPool(loaded: Index, offset: Long, length: Int): Boolean =
        length >= 0 && offset >= loaded.poolStart && offset + length <= loaded.poolEnd

    private fun u16(buffer: ByteBuffer, at: Int): Int = buffer.getShort(at).toInt() and 0xFFFF

    private fun u32(buffer: ByteBuffer, at: Int): Long = buffer.getInt(at).toLong() and 0xFFFFFFFFL

    /**
     * 解除映射。Android 的 MappedByteBuffer 没有公开的 unmap，走它实现类上的 cleaner() 拿到
     * sun.misc.Cleaner，再调它的 clean()；隐藏 API 被拦或者方法不在时，降级为丢掉引用等 GC。
     */
    private fun unmap(buffer: MappedByteBuffer) {
        try {
            val cleanerOf = buffer.javaClass.getMethod("cleaner")
            cleanerOf.isAccessible = true
            val cleaner = cleanerOf.invoke(buffer)
            if (cleaner == null) {
                FileLogger.w(TAG, "映射没有 cleaner 可用，降级为丢弃引用，等 GC 回收")
                return
            }
            val clean = cleaner.javaClass.getMethod("clean")
            clean.isAccessible = true
            clean.invoke(cleaner)
            FileLogger.w(TAG, "拆字索引映射已解除")
        } catch (error: Throwable) {
            // 隐藏 API 被拦、方法不在、清道夫已经跑过，全算降级：丢掉引用，剩下的交给 GC。
            FileLogger.w(TAG, "解除拆字索引映射失败，降级为丢弃引用，等 GC 回收：${error.message}")
        }
    }

    /** 失败日志只写第一条，之后的失败静默（重试很便宜，刷屏没意义）。 */
    private fun logFailure(message: String) {
        if (failureLogged) return
        failureLogged = true
        FileLogger.w(TAG, message)
    }
}
