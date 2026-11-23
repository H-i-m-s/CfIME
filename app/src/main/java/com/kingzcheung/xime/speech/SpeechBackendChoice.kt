package com.kingzcheung.xime.speech

/**
 * 语音页「语音后端」实际走哪一路（11-23 用户要能选语音插件）。
 *
 * 以前只有「本地模型」和「内置在线语音」两条路：设置里存的插件 id 除了内置那一份，只有插件页写过，
 * 没有地方让用户挑别的语音插件，于是装好的插件永远排在本地模型后面。
 */
enum class SpeechBackend { LOCAL, BUILTIN_ONLINE, PLUGIN }

/**
 * 现在说话会走哪一路：和 `stt_use_local`、`stt_online_plugin_id` 两个设置以及插件是否启用对上口径。
 *
 * 选中的那一路用不了（内置在线语音没填密钥、选的插件被停用）就用本地模型，不悄悄换成另一个插件：
 * 界面右边显示的、录音时建的后端、键盘上那句「语音提供者」都走这一个判断，三处不会各说各的。
 */
fun resolveSpeechBackend(
    useLocal: Boolean,
    selectedId: String,
    builtinConfigured: Boolean,
    enabledPluginIds: Collection<String>,
): SpeechBackend = when {
    useLocal || selectedId.isBlank() -> SpeechBackend.LOCAL
    selectedId == OnlineSpeechApi.BUILTIN_ID -> if (builtinConfigured) SpeechBackend.BUILTIN_ONLINE else SpeechBackend.LOCAL
    selectedId in enabledPluginIds -> SpeechBackend.PLUGIN
    else -> SpeechBackend.LOCAL
}
