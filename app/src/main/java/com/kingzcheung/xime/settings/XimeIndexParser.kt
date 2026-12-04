package com.kingzcheung.xime.settings

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration

/**
 * 纯函数层：YAML 文本 → 模型；repo 相对路径解析；版本选择；appVersion 兼容性判定。
 * 不碰网络/Android，便于 100% 单测。
 */
object XimeIndexParser {

    private val yaml = Yaml(configuration = YamlConfiguration(strictMode = false))

    fun parseIndex(text: String): MarketIndex =
        yaml.decodeFromString(MarketIndex.serializer(), text)

    fun parseSubIndex(text: String): SchemesSubIndex =
        yaml.decodeFromString(SchemesSubIndex.serializer(), text)

    /** 解析扁平索引（rimes/index.yaml），其中 schemas 直接内联 MarketScheme 列表。 */
    fun parseDirectIndex(text: String): SchemasDirectIndex =
        yaml.decodeFromString(SchemasDirectIndex.serializer(), text)

    /** 解析插件扁平索引（plugins/index.yaml）。 */
    fun parsePluginsDirectIndex(text: String): PluginsDirectIndex =
        yaml.decodeFromString(PluginsDirectIndex.serializer(), text)

    fun parseScheme(text: String): MarketScheme =
        yaml.decodeFromString(MarketScheme.serializer(), migrateDownloadUrl(text))

    /**
     * 兼容旧格式 `downloadUrl: "..."` → 新格式 `downloadUrl:\n  - url: "..."`。
     * kaml 不支持在序列化器中做类型自适应，所以在文本层预处理。
     */
    private fun migrateDownloadUrl(yaml: String): String {
        return yaml.replace(Regex("""^(\s*)downloadUrl:\s+"([^"]*)"\s*$""", RegexOption.MULTILINE)) { match ->
            val indent = match.groupValues[1]
            val url = match.groupValues[2]
            "${indent}downloadUrl:\n${indent}  - url: \"$url\""
        }
    }

    /** 以 repo 相对路径为中心解析引用（去 ./、相对当前文件目录、折叠 ..、绝对 / 视为根）。 */
    fun resolveRepoPath(currentPath: String, ref: String): String {
        val r = ref.trim()
        val joined = when {
            r.startsWith("/") -> r.removePrefix("/")
            else -> {
                val base = currentPath.substringBeforeLast('/', "")
                if (base.isEmpty()) r else "$base/$r"
            }
        }
        val segs = ArrayDeque<String>()
        for (seg in joined.split('/')) {
            when (seg) {
                "", "." -> {}
                ".." -> if (segs.isNotEmpty()) segs.removeLast()
                else -> segs.addLast(seg)
            }
        }
        return segs.joinToString("/")
    }

    /**
     * appVersion 兼容性：空约束→true；非 `>=` 操作符→fail-open true；
     * 其余交给 [com.kingzcheung.xime.plugin.core.util.VersionUtil.compare] 判定，宿主版本不低于约束版本即兼容。
     * 与插件 manifest 的 minHostVersion 走同一套比较，段数不限（如 1.15.109 与 1.15.109.1 不相等）。
     * 比较器解析不出版本号时返回相等，此处因此放行（nightly-日期-commit、master 等非语义化版本号）。
     */
    fun isCompatible(appVersion: String, constraint: String): Boolean {
        val c = constraint.trim()
        if (c.isEmpty()) return true
        if (!c.startsWith(">=")) return true // 不支持的操作符 → fail-open
        val min = c.removePrefix(">=").trim()
        return com.kingzcheung.xime.plugin.core.util.VersionUtil.compare(appVersion.trim(), min) >= 0
    }

    /** 供"需 App ≥ x.y.z"文案。 */
    fun minAppVersionLabel(constraint: String): String {
        val c = constraint.trim()
        return when {
            c.startsWith(">=") -> c.removePrefix(">=").trim()
            c.startsWith(">") -> c.removePrefix(">").trim()
            else -> c
        }
    }

    fun toItem(
        scheme: MarketScheme,
        appVersion: String,
        installedVersion: String? = null,
    ): MarketSchemeItem =
        MarketSchemeItem(
            scheme = scheme,
            compatible = isCompatible(appVersion, scheme.appVersion),
            minAppVersion = minAppVersionLabel(scheme.appVersion),
            installedVersion = installedVersion,
        )

    /** 插件条目：兼容性判定与方案一致（appVersion 约束）。[installedVersions] 为本地已安装版本表（id → versionName）。 */
    fun toPluginItem(
        plugin: MarketPlugin,
        appVersion: String,
        installedVersions: Map<String, String>,
    ): MarketPluginItem {
        val installedVersion = installedVersions[plugin.id]
        return MarketPluginItem(
            plugin = plugin,
            compatible = isCompatible(appVersion, plugin.appVersion),
            minAppVersion = minAppVersionLabel(plugin.appVersion),
            installed = installedVersion != null,
            installedVersion = installedVersion,
        )
    }
}
