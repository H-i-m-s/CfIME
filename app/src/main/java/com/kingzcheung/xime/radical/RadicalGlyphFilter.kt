package com.kingzcheung.xime.radical

import android.graphics.Paint
import com.kingzcheung.xime.util.FileLogger
import java.util.concurrent.ConcurrentHashMap

/**
 * 判断一个字当前设备画不画得出来，并据此过滤拆字候选。
 *
 * 为什么要过滤：拆字码表收的是整张字形表，里面大量是扩展 B 区往上的生僻字（𠀀、𪚥 这一类）。
 * 手机系统字体只带常用区和少量扩展 A，这些字在候选栏里画出来就是一个空白格（用户遇到过打 liujin，
 * 第一格是空白）。候选全由 App 侧索引给出（[RadicalLookupController.query]），只有这里能一次判完，
 * 引擎那条路既不该管、也拿不到这些字。所以判断放在这一层，界面只管画留下的那些。
 *
 * 判断靠 [Paint.hasGlyph]：问系统当前字体有没有这个字的字形，有就是画得出来。
 * 注意汉字过了基本区（U+FFFF 以上）都是代理对，一个字在字符串里占两个 char，
 * 只把第一个 char 递进去问，系统看到的是一半的代理对，一定判成没有字形，扩展区的字会被整片误杀。
 * 所以这里按码点切，把每个码点对应的那段子串整段递进去（基本区就是那一个字，扩展区是代理对的两个 char）。
 *
 * 结果按字缓存：[hasGlyph] 要走系统字体集合的查询，第一次调还会顺带把字体回退加载起来，
 * 比一次普通的字符串比较贵得多；而拆字的候选里同一个字会在不同编码下反复出现（打一个字要好几次前缀查询），
 * 缓存之后一个字一辈子只问系统一次。缓存只增不减，用 [CACHE_LIMIT] 封顶，超了就不再记新的。
 *
 * 判断不了时一律当作"画得出来"：Paint 建不出来（极少数 ROM）或者查询抛异常，宁可留着让界面画一个空白，
 * 也不要因为判断不了把整张表的字都删掉。这里的失败只记一条日志，不刷屏。
 */
internal object RadicalGlyphFilter {
    private const val TAG = "RadicalGlyphFilter"

    /**
     * 缓存最多记这么多个字。拆字码表几万条，全记下来也不过几 MB，但用户一辈子也遇不到这么多字，
     * 封顶只是防止长时间使用后无谓地涨；到顶之后新字照样每次现问，只是不记（老字仍然走缓存）。
     */
    private const val CACHE_LIMIT = 4096

    /** 字 → 画不画得出来。多线程查同一个字时只问一次系统，先放进去的那次为准。 */
    private val cache = ConcurrentHashMap<String, Boolean>()

    /** [Paint] 只在类内部用，并且所有调用都在这把锁上串行：同一个 Paint 并发查询会踩到系统字体的内部状态。 */
    private val paintLock = Any()

    /** 懒建：拆字模式没进过就不付这个代价。建失败后不再重试，见 [paintUnavailable]。 */
    private var paint: Paint? = null

    /** Paint 建不出来（或者第一次查询就抛了异常）时置上，之后一律按"画得出来"处理，也不重复记日志。 */
    private var paintUnavailable = false

    /**
     * [texts] 里只留当前设备画得出来的字，顺序原样保留。
     *
     * 全都被滤掉时返回空列表，由调用方决定怎么办（拆字那边会退回未过滤的原表，见 [RadicalLookupController.query]）：
     * 这一层只负责判断，不替界面拿主意。
     */
    fun filter(texts: List<String>): List<String> {
        if (texts.isEmpty()) return texts
        val kept = ArrayList<String>(texts.size)
        for (text in texts) {
            if (canDisplay(text)) kept += text
        }
        // 一个都没删就交回原表，省掉一次复制（大多数编码底下都是常用字，这确实是常态）。
        return if (kept.size == texts.size) texts else kept
    }

    /** 这一个字当前设备画不画得出来。 */
    fun canDisplay(text: String): Boolean {
        // 空串没有字可画，也不该出现在码表里（真出现就按不可显示滤掉）。
        if (text.isEmpty()) return false
        // 先查缓存、不进锁：热点字（常用部件拼出来的常用字）每次都会被问到，没必要为它排队。
        cache[text]?.let { return it }
        val displayable = synchronized(paintLock) { hasGlyphLocked(text) }
        remember(text, displayable)
        return displayable
    }

    /** 问系统字体有没有这些字形；调用方必须持有 [paintLock]。 */
    private fun hasGlyphLocked(text: String): Boolean {
        val paint = paint ?: if (paintUnavailable) null else createPaintLocked()
        // 判断不了：当作能画（理由见类注释），别把候选清空。
        if (paint == null) return true
        return try {
            var index = 0
            while (index < text.length) {
                val codePoint = text.codePointAt(index)
                val next = index + Character.charCount(codePoint)
                // 整段子串递进去：基本区就是这一个字符，扩展区是代理对的两个 char，不能只取首 char。
                if (!paint.hasGlyph(text.substring(index, next))) return false
                index = next
            }
            true
        } catch (error: Throwable) {
            // 查询本身出错（个别 ROM 的字体实现会抛）：这一轮按能画处理，同时把 Paint 作废，
            // 免得每次按键都在同一个异常上弹一次。
            markUnavailable("拆字字形查询失败：${error.message}")
            true
        }
    }

    /** 建 Paint；建不出来就记一条日志并把 [paintUnavailable] 置上。调用方必须持有 [paintLock]。 */
    private fun createPaintLocked(): Paint? {
        val created = try {
            Paint()
        } catch (error: Throwable) {
            markUnavailable("拆字字形过滤不可用，Paint 建不出来：${error.message}")
            return null
        }
        paint = created
        return created
    }

    private fun markUnavailable(message: String) {
        if (paintUnavailable) return
        paintUnavailable = true
        paint = null
        FileLogger.w(TAG, message)
    }

    /** 记一条结果，到 [CACHE_LIMIT] 就不再收新字（已有的照旧覆盖）。 */
    private fun remember(text: String, displayable: Boolean) {
        if (cache.size >= CACHE_LIMIT && !cache.containsKey(text)) return
        cache[text] = displayable
    }
}
