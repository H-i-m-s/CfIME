package com.kingzcheung.xime.service;

interface ITranscribeCloudBridge {
    /**
     * 用指定在线语音提供者识别 WAV 的一段。
     * providerId: 内置在线语音用 OnlineSpeechApi.BUILTIN_ID；语音插件用插件 id
     * wavPath: 16 kHz 单声道 16-bit WAV 绝对路径
     * startSample / endSample: 采样区间 [start, end)
     * 返回去首尾空白的识别文字；失败抛 IllegalStateException，message 给用户看。
     */
    String transcribeSegment(String providerId, String wavPath, long startSample, long endSample);
}
