package com.kingzcheung.xime.speech

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「语音后端」选哪一路就走哪一路（11-23 用户要能选语音插件）：
 * 选中的那一路用不了就退回本地模型，不悄悄换成另一个插件。
 */
class SpeechBackendChoiceTest {
    private val builtin = OnlineSpeechApi.BUILTIN_ID
    private val doubao = "com.kingzcheung.xime.plugin.doubao_asr"

    @Test fun selectedPluginIsUsed() {
        assertEquals(SpeechBackend.PLUGIN,
            resolveSpeechBackend(useLocal = false, selectedId = doubao, builtinConfigured = false, enabledPluginIds = listOf(doubao)))
    }

    @Test fun builtinOnlineNeedsTheKey() {
        assertEquals(SpeechBackend.BUILTIN_ONLINE,
            resolveSpeechBackend(useLocal = false, selectedId = builtin, builtinConfigured = true, enabledPluginIds = emptyList()))
        assertEquals(SpeechBackend.LOCAL,
            resolveSpeechBackend(useLocal = false, selectedId = builtin, builtinConfigured = false, enabledPluginIds = listOf(doubao)))
    }

    @Test fun disabledPluginFallsBackToLocalInsteadOfAnotherPlugin() {
        assertEquals(SpeechBackend.LOCAL,
            resolveSpeechBackend(useLocal = false, selectedId = doubao, builtinConfigured = false, enabledPluginIds = listOf("other")))
    }

    @Test fun localWinsEvenWithAPluginSelected() {
        assertEquals(SpeechBackend.LOCAL,
            resolveSpeechBackend(useLocal = true, selectedId = doubao, builtinConfigured = true, enabledPluginIds = listOf(doubao)))
    }

    @Test fun nothingSelectedIsLocal() {
        assertEquals(SpeechBackend.LOCAL,
            resolveSpeechBackend(useLocal = false, selectedId = "", builtinConfigured = true, enabledPluginIds = listOf(doubao)))
    }
}
