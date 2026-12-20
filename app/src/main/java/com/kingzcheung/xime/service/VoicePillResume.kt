package com.kingzcheung.xime.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 开车连续语音（用户 2026-10-31 设计，设置里默认关）：语音听写时点收起变成悬浮条，
 * 之后发出消息（输入框被清空）或离开输入框，听写照常停下、释放麦克风；
 * 回到同一个应用的输入框、键盘弹出来时，直接是悬浮条并自动接着听。
 *
 * 设了「不限时长」（[SettingsPreferences.isSttPillResumeUnlimited]）时改为一直保持：不限 10 分钟、不限同一个应用，
 * 熄屏也不清，待续听状态写进设置，进程被杀重建后仍接着听，直到用户手动停麦。
 *
 * 安全边界：
 * - 只在输入法窗口显示、并且有输入框焦点时开麦；没有焦点时一定不录。
 * - 只续用户自己收起的悬浮条；App 收起键盘自动出的悬浮条、手动点麦克风停下、展开键盘、返回键都不续。
 * - 只续同一个应用，[VOICE_PILL_RESUME_WINDOW_MS] 内有效；熄屏、密码框、通话中都不续。
 * - 没有麦克风权限时不自动弹授权页。
 */
internal class VoicePillResume(
    private val context: Context,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val unlimitedProvider: () -> Boolean = {
        SettingsPreferences.isSttEnabled(context) && SettingsPreferences.isSttPillResume(context) &&
            SettingsPreferences.isSttPillResumeUnlimited(context)
    },
) {
    private var mark: VoicePillResumeMark? = null
    private var screenOffReceiver: BroadcastReceiver? = null

    init {
        // 开启“锁屏与长时间后保持连续语音”且上次未手动停麦：即使系统长时间息屏杀后台重建进程，解锁后仍自动续听。
        if (unlimitedProvider() && SettingsPreferences.isSttPillResumePersistedArmed(context)) {
            mark = VoicePillResumeMark(ANY_PACKAGE_MARK, nowMs())
        }
    }

    val armed: Boolean get() = mark != null

    /** 记下：连续语音听写被发送、切窗、收起或锁屏打断了。 */
    fun arm(packageName: String?) {
        val unlimited = unlimitedProvider()
        val targetPkg = packageName?.takeIf { it.isNotEmpty() } ?: if (unlimited) ANY_PACKAGE_MARK else null
        if (targetPkg.isNullOrEmpty()) { disarm(clearPersistent = true); return }
        mark = VoicePillResumeMark(targetPkg, nowMs())
        if (unlimited) {
            SettingsPreferences.setSttPillResumePersistedArmed(context, true)
        }
        if (screenOffReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (!unlimitedProvider()) disarm(clearPersistent = false)
                }
            }
            screenOffReceiver = receiver
            runCatching {
                ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
                    ContextCompat.RECEIVER_NOT_EXPORTED)
            }.onFailure { screenOffReceiver = null }
        }
    }

    /**
     * 消费或取消续听记号。
     * - 自动续听成功接上时传 [clearPersistent] = false（保持磁盘上的待续听状态，防进程中途被杀丢失）；
     * - 用户主动停麦/关开关时传 [clearPersistent] = true，彻底清除持久标记。
     */
    fun disarm(clearPersistent: Boolean = true) {
        mark = null
        if (clearPersistent) {
            SettingsPreferences.setSttPillResumePersistedArmed(context, false)
        }
        screenOffReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        screenOffReceiver = null
    }

    fun appliesTo(packageName: String?): Boolean {
        val unlimited = unlimitedProvider()
        if (mark == null && unlimited && SettingsPreferences.isSttPillResumePersistedArmed(context)) {
            mark = VoicePillResumeMark(ANY_PACKAGE_MARK, nowMs())
        }
        return voicePillResumeApplies(mark, packageName, nowMs(), unlimited = unlimited)
    }

    companion object {
        private const val ANY_PACKAGE_MARK = "*"
    }
}
