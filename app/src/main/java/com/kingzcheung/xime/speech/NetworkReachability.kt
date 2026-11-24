package com.kingzcheung.xime.speech

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * 当前有没有能上网的连接。
 *
 * 只看系统上报的网络能力，不发探测请求：断网、飞行模式、只连着没有外网的热点，
 * 这几种情况下「优先使用在线语音」不该再去撞一次连接超时，直接走本地模型。
 * 判断不出来（系统服务异常）时按有网处理，交给在线后端自己报错，不能因为这里读不到
 * 状态就把在线识别整体关掉。
 */
internal object NetworkReachability {

    fun isOnline(context: Context): Boolean {
        return try {
            // 服务读不到（理论上只有测试环境或系统异常）算「判断不出来」，按有网处理，
            // 否则所有拿不到 ConnectivityManager 的场景都会被当成断网。
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }
}
