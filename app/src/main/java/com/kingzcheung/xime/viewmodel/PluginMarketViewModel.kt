package com.kingzcheung.xime.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.settings.MarketCatalogSnapshot
import com.kingzcheung.xime.settings.MarketPluginItem
import com.kingzcheung.xime.settings.MergedPlugin
import com.kingzcheung.xime.settings.PluginSourceEntry
import com.kingzcheung.xime.settings.PluginSources
import com.kingzcheung.xime.settings.PluginVersion
import com.kingzcheung.xime.settings.PluginsDirectIndex
import com.kingzcheung.xime.settings.SourceCatalogResult
import com.kingzcheung.xime.settings.XimeIndexParser
import com.kingzcheung.xime.settings.XimeIndexSource
import com.kingzcheung.xime.settings.buildMarketCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 一个源在列表里的样子：这一源的条目 + 这一源本次拉取的结果。
 *
 * 界面上目前是一张拍平的列表，但按源展示需要的东西都在这里：标识、名字、是否官方、条目、
 * 以及「这一源几条 / 为什么没取到」。
 */
data class PluginMarketSourceGroup(
    val sourceId: String,
    val sourceName: String,
    val official: Boolean,
    val plugins: List<MarketPluginItem> = emptyList(),
    /**
     * 这一源本次拉取失败的原因；null 表示成功。
     * 官方源失败时 [plugins] 仍可能是随包的那几条——随包插件是官方自己的东西，不联网也该看得到。
     */
    val failureReason: String? = null,
) {
    /** 这一源实际列出的条目数（合并之后仍归它名下的那些）。 */
    val count: Int get() = plugins.size
}

/**
 * 插件市场界面状态。
 *
 * [plugins] 与 [source] 是界面一直在用的两个字段：列表拍平成一份、来源给一句概括描述，
 * 所以按源改造之后界面一行都不用动。分组放在 [groups] 里，需要按源分块展示时直接读它。
 */
data class PluginMarketState(
    val plugins: List<MarketPluginItem> = emptyList(),
    val source: String = "",
    val refreshing: Boolean = false,
    val installing: String? = null,
    val message: String? = null,
    val groups: List<PluginMarketSourceGroup> = emptyList(),
)

class PluginMarketViewModel(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext
    private val state = MutableStateFlow(PluginMarketState())
    val uiState = state.asStateFlow()

    /** 本次刷新用的源。安装时要知道条目出自哪个源，这一步需要它的名字与官方性。 */
    private var sources: List<PluginSourceEntry> = emptyList()
    private var sourcesById: Map<String, PluginSourceEntry> = emptyMap()

    /** 合并后的条目按标识索引：安装时从这里查「这一条是哪个源的」。 */
    private var entriesById: Map<String, MergedPlugin> = emptyMap()

    /**
     * 上次刷新用的那一份源列表的指纹。
     *
     * 订阅列表可能在别的页面被改过，而条目本身没有变化的通知渠道；
     * 记一份指纹，回到市场页时对一下就知道要不要重拉。null = 还没刷过。
     */
    private var sourceFingerprint: String? = null

    init { refresh() }

    fun refresh() {
        if (state.value.refreshing) return
        state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            try {
                val configured = withContext(Dispatchers.IO) { PluginSources.configuredSources(context) }
                sources = configured
                sourcesById = configured.associateBy { it.id }
                sourceFingerprint = fingerprint(configured)
                val bundled = withContext(Dispatchers.IO) {
                    runCatching { XimeIndexSource.bundledPlugins(context) }.getOrNull()
                }
                // 先把随包那部分显示出来：安装包里带着的插件不联网也该看得到（与改造前一致）。
                if (state.value.plugins.isEmpty()) showBundledOnly(bundled)
                val results = XimeIndexSource.sourceCatalogs(context, configured)
                showCatalog(buildMarketCatalog(results, bundled))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(message = e.message ?: "目录拉取失败") }
            } finally {
                state.update { it.copy(refreshing = false) }
            }
        }
    }

    /**
     * 订阅列表变了才重拉。
     *
     * 从插件源页回来时调：源被删掉后，内存里还留着它上一次的条目，点「获取」会拿一个已经不存在的源去安装。
     * 指纹没变就什么都不做，所以平常来回切页不会多打一轮网络。
     */
    fun refreshIfSourcesChanged() {
        viewModelScope.launch {
            // 读订阅列表要碰 SharedPreferences 与全局配置，放到 IO 上；这一步不联网。
            val current = withContext(Dispatchers.IO) { PluginSources.configuredSources(context) }
            if (fingerprint(current) == sourceFingerprint) return@launch
            refresh()
        }
    }

    /**
     * 源列表的指纹：标识、名称、地址三项按源拼成一段，再排序后合并。
     *
     * 排序是为了不看顺序：源只是展示顺序不同时不该当作改过。名称参与是因为改名也算改动，
     * 市场里的分组标题跟着名字走。
     */
    private fun fingerprint(list: List<PluginSourceEntry>): String =
        list.map { "${it.id}\u0001${it.name}\u0001${it.baseUrls.joinToString(",")}" }
            .sorted()
            .joinToString("\u0002")

    /** 开场的随包目录：只算官方源的那几条，第三方源等各自的网络结果。 */
    private fun showBundledOnly(bundled: PluginsDirectIndex?) {
        val official = sources.firstOrNull { it.official } ?: return
        if (bundled == null) return
        showCatalog(buildMarketCatalog(listOf(SourceCatalogResult(official.id, official.name, true)), bundled))
    }

    /**
     * 把合并结果摊成状态：分组按源的顺序排，[PluginMarketState.plugins] 是各组的平铺。
     *
     * 同一标识只落在一个分组里（官方胜出，见合并规则），所以按标识查条目是唯一的。
     */
    private fun showCatalog(snapshot: MarketCatalogSnapshot) {
        val installed = installedVersions()
        val entries = snapshot.entries
        entriesById = entries.associateBy { it.plugin.id }
        val groups = snapshot.sources.map { result ->
            PluginMarketSourceGroup(
                sourceId = result.sourceId,
                sourceName = result.sourceName,
                official = result.official,
                plugins = entries.filter { it.sourceId == result.sourceId }
                    .map { XimeIndexParser.toPluginItem(it.plugin, BuildConfig.VERSION_NAME, installed) },
                failureReason = result.failureReason,
            )
        }
        state.update {
            it.copy(
                plugins = groups.flatMap { group -> group.plugins },
                source = sourceLabel(groups),
                groups = groups,
            )
        }
    }

    /** 「目录来源 · 」后面那句：每个源带条目数，一条都没取到的标「不可用」。 */
    private fun sourceLabel(groups: List<PluginMarketSourceGroup>): String =
        groups.joinToString(" · ") { group ->
            if (group.plugins.isEmpty() && group.failureReason != null) "${group.sourceName}(不可用)"
            else "${group.sourceName} ${group.plugins.size}"
        }

    private fun installedVersions() = PluginManager.getAllInstallPlugins().associate { it.id to it.versionName }

    fun refreshInstalled() {
        val installed = installedVersions()
        state.update { current ->
            if (current.groups.isEmpty()) return@update current
            val groups = current.groups.map { group ->
                group.copy(plugins = group.plugins.map { item ->
                    item.copy(
                        installed = item.plugin.id in installed,
                        installedVersion = installed[item.plugin.id],
                    )
                })
            }
            current.copy(plugins = groups.flatMap { it.plugins }, groups = groups)
        }
    }

    fun install(item: MarketPluginItem, version: PluginVersion) {
        if (state.value.installing != null || !item.compatible) return
        // 这一条属于哪个源，从合并结果里查，不由界面传进来：界面因此不必认识源这个概念。
        // 归属校验在安装入口里做（标识、版本、源的官方性都要对得上）。
        val entry = entriesById[item.plugin.id]
        val source = entry?.let { sourcesById[it.sourceId] }
        if (entry == null || source == null) {
            state.update { it.copy(message = "目录里找不到这个插件，请下拉刷新后再试") }
            return
        }
        state.update { it.copy(installing = item.plugin.id) }
        viewModelScope.launch {
            try {
                XimeIndexSource.installMarketPlugin(context, source, entry, version)
                refreshInstalled()
                val where = if (item.plugin.pluginType == "tool") "，在键盘菜单里" else ""
                state.update { it.copy(message = "「${item.plugin.name}」已装好$where") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(message = e.message ?: "安装失败") }
            } finally {
                state.update { it.copy(installing = null) }
            }
        }
    }

    fun clearMessage() = state.update { it.copy(message = null) }
}
