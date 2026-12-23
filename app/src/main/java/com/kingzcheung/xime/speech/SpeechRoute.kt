package com.kingzcheung.xime.speech

import android.content.Context
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.settings.SettingsPreferences

/** 一次语音识别实际走的路线。 */
sealed interface SpeechRoute {
    data object Local : SpeechRoute
    data class Online(val providerId: String, val label: String, val builtIn: Boolean) : SpeechRoute
}

/** 录音转文字的识别方式偏好。 */
enum class TranscribeRouteMode(val id: String) {
    FOLLOW("follow"),
    LOCAL("local"),
    CLOUD("cloud");

    companion object {
        fun fromId(id: String?): TranscribeRouteMode = entries.firstOrNull { it.id == id } ?: FOLLOW
    }
}

/** 一个可选的在线语音提供者：内置在线语音或已启用的语音插件。 */
data class OnlineProvider(
    val id: String,
    val label: String,
    val builtIn: Boolean,
    val enabled: Boolean,
    val configured: Boolean,
)

data class ResolvedSpeechRoute(
    /** null 表示当前选中的路线不可用。 */
    val route: SpeechRoute?,
    /** 在线失败/断网时是否允许改走本机模型。 */
    val allowLocalFallback: Boolean,
    /** route == null 时给用户看的原因，route 非空时为 null。 */
    val unavailableReason: String? = null,
)

/**
 * 键盘听写与录音转文字共用的识别路线判定层。
 * 在线提供者顺序固定为内置在线语音在前、已启用语音插件在后。
 */
object SpeechRouteResolver {

    private const val BUILTIN_FALLBACK_LABEL = "内置在线语音"
    private const val CUSTOM_ENDPOINT_LABEL = "自定义接口"
    private const val REASON_UNCONFIGURED_BUILTIN = "还没配置在线语音，请到「在线语音」填写接口地址和 API 密钥"
    private const val REASON_UNCONFIGURED_PLUGIN = "所选语音插件未配置，请先完成插件设置"
    private const val REASON_NO_TARGET = "在线语音还没选好，请先选择内置在线语音或启用语音插件"
    private const val REASON_NO_NETWORK = "当前没有网络，连上网络后再试"

    private data class EnabledPlugin(
        val id: String,
        val label: String,
        val configured: Boolean,
    )

    private fun builtInLabel(context: Context): String = runCatching {
        val baseUrl = OnlineSpeechApi.config(context).baseUrl
        OnlineSpeechApi.presets.firstOrNull { it.url == baseUrl }?.name ?: CUSTOM_ENDPOINT_LABEL
    }.getOrDefault(BUILTIN_FALLBACK_LABEL)

    private fun enabledPlugins(context: Context): List<EnabledPlugin> = runCatching {
        val names = runCatching {
            ExtensionManager.getAllInstalledPlugins().associate { it.id to it.name }
        }.getOrElse { emptyMap() }
        ExtensionManager.getEnabledAsrPlugins(context).map { (id, plugin) ->
            EnabledPlugin(
                id = id,
                label = names[id] ?: id,
                configured = runCatching { plugin.isConfigured() }.getOrDefault(false),
            )
        }
    }.getOrElse { emptyList() }

    private fun selectedEnabledPlugin(context: Context, plugins: List<EnabledPlugin>): EnabledPlugin? {
        val selectedId = SettingsPreferences.getSttOnlinePluginId(context)
        return plugins.firstOrNull { it.id == selectedId } ?: plugins.firstOrNull()
    }

    /** 内置在线语音 + 已启用语音插件。插件系统未初始化时仍返回内置项。 */
    fun onlineProviders(context: Context): List<OnlineProvider> = runCatching {
        val builtIn = OnlineProvider(
            id = OnlineSpeechApi.BUILTIN_ID,
            label = builtInLabel(context),
            builtIn = true,
            enabled = true,
            configured = runCatching { OnlineSpeechApi.isConfigured(context) }.getOrDefault(false),
        )
        val plugins = enabledPlugins(context).map {
            OnlineProvider(
                id = it.id,
                label = it.label,
                builtIn = false,
                enabled = true,
                configured = it.configured,
            )
        }
        listOf(builtIn) + plugins
    }.getOrDefault(emptyList())

    /**
     * 键盘听写路线：用户选本地或断网走本地；否则在线优先，内置在线语音已选中且已配置先用它，
     * 否则用选中的已启用语音插件（没有就取第一个），一个都没有回到本地。
     */
    fun resolveDictation(
        context: Context,
        networkAvailable: Boolean = NetworkReachability.isOnline(context),
    ): ResolvedSpeechRoute {
        if (SettingsPreferences.isSttUseLocal(context)) {
            return ResolvedSpeechRoute(route = SpeechRoute.Local, allowLocalFallback = false)
        }
        if (!networkAvailable) {
            return ResolvedSpeechRoute(route = SpeechRoute.Local, allowLocalFallback = false)
        }
        if (OnlineSpeechApi.isSelected(context) && OnlineSpeechApi.isConfigured(context)) {
            return ResolvedSpeechRoute(
                route = SpeechRoute.Online(OnlineSpeechApi.BUILTIN_ID, builtInLabel(context), builtIn = true),
                allowLocalFallback = true,
            )
        }
        val plugin = selectedEnabledPlugin(context, enabledPlugins(context))
            ?: return ResolvedSpeechRoute(route = SpeechRoute.Local, allowLocalFallback = false)
        return ResolvedSpeechRoute(
            route = SpeechRoute.Online(plugin.id, plugin.label, builtIn = false),
            allowLocalFallback = true,
        )
    }

    /**
     * 录音转文字路线：
     * - [TranscribeRouteMode.FOLLOW] 完全跟随键盘听写；
     * - [TranscribeRouteMode.LOCAL] 只用本机模型，不回退；
     * - [TranscribeRouteMode.CLOUD] 只用云端，明确选云端时失败也不偷偷改用本机。
     */
    fun resolveTranscribe(
        context: Context,
        mode: TranscribeRouteMode,
        cloudProviderId: String,
        networkAvailable: Boolean = NetworkReachability.isOnline(context),
    ): ResolvedSpeechRoute = when (mode) {
        TranscribeRouteMode.FOLLOW -> resolveDictation(context, networkAvailable)
        TranscribeRouteMode.LOCAL -> ResolvedSpeechRoute(route = SpeechRoute.Local, allowLocalFallback = false)
        TranscribeRouteMode.CLOUD -> resolveCloud(context, cloudProviderId, networkAvailable)
    }

    private fun resolveCloud(
        context: Context,
        cloudProviderId: String,
        networkAvailable: Boolean,
    ): ResolvedSpeechRoute {
        val targetId = cloudProviderId.takeIf { it.isNotBlank() } ?: inheritedCloudProviderId(context)
        val target = onlineProviders(context).firstOrNull { it.id == targetId }
        if (target == null || !target.enabled) {
            return ResolvedSpeechRoute(route = null, allowLocalFallback = false, unavailableReason = REASON_NO_TARGET)
        }
        if (!target.configured) {
            return ResolvedSpeechRoute(
                route = null,
                allowLocalFallback = false,
                unavailableReason = if (target.builtIn) REASON_UNCONFIGURED_BUILTIN else REASON_UNCONFIGURED_PLUGIN,
            )
        }
        if (!networkAvailable) {
            return ResolvedSpeechRoute(route = null, allowLocalFallback = false, unavailableReason = REASON_NO_NETWORK)
        }
        return ResolvedSpeechRoute(
            route = SpeechRoute.Online(target.id, target.label, target.builtIn),
            allowLocalFallback = false,
        )
    }

    /** 未指定云端供应商时继承键盘听写当前选中的在线供应商。 */
    private fun inheritedCloudProviderId(context: Context): String? {
        if (OnlineSpeechApi.isSelected(context)) return OnlineSpeechApi.BUILTIN_ID
        val plugins = enabledPlugins(context)
        val selectedId = SettingsPreferences.getSttOnlinePluginId(context)
        return (plugins.firstOrNull { it.id == selectedId } ?: plugins.firstOrNull())?.id
    }
}
