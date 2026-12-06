package com.kingzcheung.xime.speech

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * 当前有没有能上网的连接。
 *
 * 只看系统上报的网络能力，不发探测请求。要同时满足两项才算有网：
 * - `INTERNET`：这张网声称自己能上网。连着一个没有上游的 Wi-Fi（热点没拨号、酒店认证页没登录）
 *   同样满足它，光看这一项会把「已联网但打不通」当成有网，于是每次说话都先去撞一遍在线插件。
 * - `VALIDATED`：系统已经实际验证过这张网能到达公网，上面那种情况就不会满足。
 *
 * 三种情形：
 * - 断网、飞行模式：没有活动网络，按没网处理，直接走本地模型。
 * - 连着但没有外网：有活动网络但没通过验证，同样按没网处理，不去撞在线连接超时。
 * - 刚联网、系统还没来得及验证：这一瞬间会被当成没网，走一次本地模型；验证通过后下次说话
 *   会按配置指纹重建在线后端，不会一直停在本地。
 *
 * 判断不出来（系统服务异常、读不到 ConnectivityManager）时按有网处理：不能因为这里读不到
 * 状态就把在线识别整体关掉，交给在线后端自己报错。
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
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }
}
