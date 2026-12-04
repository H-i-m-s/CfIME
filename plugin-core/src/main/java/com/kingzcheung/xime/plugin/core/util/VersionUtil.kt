package com.kingzcheung.xime.plugin.core.util

import android.content.Context

/**
 * 简单的版本号比较与插件兼容性判定。
 *
 * 版本号形如 "2.6.0-beta3"、"1.15.109.1"，比较时忽略预发布/构建后缀，仅取数字段逐位比较。
 * 段数不定长：有几段纯数字段就比几段，两个版本号段数不同时，短的一方缺位按 0 补齐再比。
 */
object VersionUtil {

    /** 读取宿主 app 的 versionName。 */
    fun getHostVersionName(context: Context): String? {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (e: Exception) {
            null
        }
    }

    /** 判断宿主版本 [hostVersion] 是否落在插件声明的 [min]/[max] 范围内。min/max 为 null 表示不限。 */
    fun isHostSupported(hostVersion: String, min: String?, max: String?): Boolean {
        if (min.isNullOrBlank() && max.isNullOrBlank()) return true
        val host = parse(hostVersion) ?: return true
        if (!min.isNullOrBlank()) {
            val m = parse(min) ?: return true
            if (compare(host, m) < 0) return false
        }
        if (!max.isNullOrBlank()) {
            val m = parse(max) ?: return true
            if (compare(host, m) > 0) return false
        }
        return true
    }

    /** 比较两个版本号：a < b 返回负数，a > b 返回正数，相等返回 0。任一侧解析不出版本号时视为相等。 */
    fun compare(a: String, b: String): Int {
        val pa = parse(a) ?: return 0
        val pb = parse(b) ?: return 0
        return compare(pa, pb)
    }

    private fun parse(v: String): List<Int>? {
        val digits = v.split(Regex("[.\\-+]"))
            .filter { it.isNotEmpty() && it.all(Char::isDigit) }
        if (digits.isEmpty()) return null
        return digits.map { it.toIntOrNull() ?: 0 }
    }

    /** 逐位比较，按两者中较长的段数迭代，缺位取 0。 */
    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }
}
