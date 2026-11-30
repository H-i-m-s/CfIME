package com.kingzcheung.xime.stats

/** 统计页看的是哪一部分：全部、只算打字、只算语音。纯 Kotlin，电脑上能直接测。 */
enum class TypingStatsMode(val label: String) {
    ALL("全部"), TYPING("打字"), VOICE("语音");

    fun next(): TypingStatsMode = entries[(ordinal + 1) % entries.size]
}
