package com.kingzcheung.xime.speech

import android.content.Context
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.AsrPlugin
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 「优先使用在线语音」时用哪一路：默认是内置在线语音（[OnlineSpeechApi]，语音页直接填接口）；
 * 自己装了其他语音插件并选中它时走插件。这里只回答：认哪些语言、是不是整段上传。
 */
object OnlineSpeechPlugin {
    /**
     * 用户选中的那一个语音插件（「语音后端」里挑的）；选的是内置在线语音、没选过或选的那个被停用了就是 null。
     * 以前没选时会退到第一个启用的插件，等于用户没选也能被另一个插件接管；11-23 改成只认选中的那一个。
     */
    fun selected(context: Context): Pair<String, AsrPlugin>? {
        val id = SettingsPreferences.getSttOnlinePluginId(context)
        if (id.isBlank() || id == OnlineSpeechApi.BUILTIN_ID) return null
        return ExtensionManager.getEnabledAsrPlugins(context).firstOrNull { it.first == id }
    }

    /** 能不能识别这种语言：中文都能；内置在线语音交给接口自己认；插件要声明 `languages: any`。 */
    fun supports(context: Context, language: InputLanguage): Boolean =
        language == InputLanguage.CHINESE || OnlineSpeechApi.isSelected(context) ||
            selected(context)?.second?.getCapabilities()?.anyLanguage == true

    /** 录完整段上传（收尾要等接口返回）：内置在线语音都是；插件看能力声明。 */
    fun isBatch(context: Context): Boolean = OnlineSpeechApi.isSelected(context) ||
        selected(context)?.second?.getCapabilities()?.isBatch == true
}
