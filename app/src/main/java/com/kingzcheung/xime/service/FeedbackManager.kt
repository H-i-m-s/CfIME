package com.kingzcheung.xime.service

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import com.kingzcheung.xime.platform.AndroidPlatform
import com.kingzcheung.xime.platform.DeviceVendor
import com.kingzcheung.xime.platform.HapticChannel
import com.kingzcheung.xime.platform.HapticProfile
import com.kingzcheung.xime.platform.HapticTune
import com.kingzcheung.xime.platform.VendorHapticHandle
import com.kingzcheung.xime.platform.VendorHaptics

enum class HapticMode(val value: String) {
    FollowingSystem("following_system"),
    Enabled("enabled"),
    Disabled("disabled");

    companion object {
        fun fromValue(value: String): HapticMode =
            entries.find { it.value == value } ?: FollowingSystem
    }
}

class FeedbackManager(private val context: Context) {

    @Volatile
    private var soundPool: SoundPool? = null

    /**
     * 按键音在自己的线程上放。#529（华为 CDY-AN00，Android 10）日志里主线程卡在 SoundPool.play 上 1 秒，
     * 紧跟着的两次点候选被丢掉；音频服务忙时 play 会同步等，不能让它挡住打字。用到才建线程。
     */
    @Volatile
    private var soundHandler: android.os.Handler? = null

    private fun soundHandler(): android.os.Handler = soundHandler ?: synchronized(this) {
        soundHandler ?: android.os.Handler(
            android.os.HandlerThread("key-sound", android.os.Process.THREAD_PRIORITY_AUDIO).apply { start() }.looper
        ).also { soundHandler = it }
    }
    private val soundIds = mutableMapOf<String, Int>()
    private val loadedCustomFileSoundIds = mutableMapOf<String, Int>()

    private val vibrator: Vibrator by lazy {
        if (AndroidPlatform.vibratorManager) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    private var hasAmplitudeControl = false

    /**
     * 按键触感走哪条通道。只在 [initialize] 里判定一次，之后每按一下只读这个字段：
     * tune 为 null 就是本机没有厂商通道，整条按键路径与改动前完全一致。
     */
    @Volatile
    private var hapticProfile: HapticProfile = HapticProfile(HapticChannel.SYSTEM, null)

    /**
     * 厂商通道下发振动用的线程。
     *
     * 跨进程发振动是同步的：主线程把请求发给触感服务后要等它返回，系统忙时这一等能到几十毫秒，
     * 而它正好踩在按键链路最前端（真机堆栈：触感服务调用占了三三十七毫秒，整笔按键因此推到一百毫秒）。
     * 不依赖 View 的厂商通道改在这里发，主线程发完就回。
     * 单线程：连删是连续多下，顺序得稳；并发发出去会让节奏乱掉。
     */
    private val hapticExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "key-haptic").apply { isDaemon = true }
    }

    /** 厂商通道的档位（1..tune 的档数）。小米是连续强度，不看这两个值，靠 pressAmplitude。 */
    private var pressLevel: Int = 2
    private var longPressLevel: Int = 2

    /** 懒加载：第一次真要发振动才构造（构造可能 bind 触感服务，不能拖慢键盘首次弹出）。 */
    @Volatile
    private var vendorHandleCache: VendorHapticHandle? = null

    /** 句柄只建一次：建不出来就整轮走原链路，别让每一下按键都重跑一遍反射和构造。 */
    private var vendorHandleTried = false

    private val vendor = AndroidPlatform.vendor

    private val samsungTuned = isSamsungTuned(vendor)

    private val bypassSystemKeyHaptic = bypassesSystemKeyHaptic(vendor)

    private val bypassPrimitives = bypassesHapticPrimitives(vendor)

    private val feedbackScope = CoroutineScope(Dispatchers.Default)

    private var soundEnabled = true
    private var soundVolume = 50
    private var hapticMode = HapticMode.FollowingSystem
    private var hapticOnKeyUp = false
    private var pressDuration = 0L
    private var longPressDuration = 0L
    private var pressAmplitude = 0
    private var longPressAmplitude = 0
    private var cursorStepHaptic = true
    private var cursorStepSound = false
    private var deleteRepeatSpeed = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.DEFAULT

    companion object {
        /** 设置页「按键音色」写入的偏好键。 */
        const val KEY_SOUND_STYLE = "key_sound_style"

        /**
         * 按键音色：default（原有）、mahjong（显示名「Rain75 紫薇轴」，用户实录）或 custom（用户自定义导入音频）。
         * 只影响普通键、空格、回车、删除。未选音色时软键盘和实体键盘都用 Rain75；
         * 「经典音色」只作用于屏幕键盘（见 docs/usage.md「可给屏幕键盘选择经典音色」），实体键盘始终用 Rain75，
         * 只有「自定义音效」对两种键盘都生效。
         */
        fun resolveKeySoundStyle(stored: String?, hardware: Boolean): String = when {
            stored == com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM ->
                com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM
            hardware || stored == null || stored == "mahjong" -> "mahjong"
            else -> "default"
        }

        /**
         * 根据全局音色 [style] 与按键标识选择最终要播放的 SoundPool 音频 ID：
         * - 内置音色（Rain75 紫薇轴 / 经典音色）：纯粹播放内置音色，不被自定义方案包中的单键音效拦截；
         * - 自定义音效（STYLE_CUSTOM）：优先单键独立音效 custom_key:<normKey>，其次功能角色单键音效
         *   custom_key:<keyType>（使剪贴板上屏的 "enter" 与实体键回车/空格/删除自动同步工作室单键音效），
         *   符号类按键（`sym_*`、`comma`、`period`、`at`、`stroke_star`）没单独设音效时再回退到 `symbol` 角色音
         *   （符号页「符号格」整体与 `!@#` 符号键共用这一条），
         *   再回退旧槽位 custom:<keyType> -> 全局默认 custom:standard -> 内置兜底。
         */
        internal fun selectSoundId(
            soundIds: Map<String, Int>,
            style: String,
            keyType: String,
            normKey: String?,
        ): Int? {
            if (style != com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM) {
                return soundIds["$style:$keyType"] ?: soundIds[keyType] ?: soundIds["standard"]
            }
            val perKeySoundId = normKey?.takeIf { it.isNotEmpty() }?.let { k ->
                soundIds["custom_key:$k"]
                    ?: if (k.length == 1 && k[0] in '0'..'9') soundIds["custom_key:numrow_$k"] else null
                    ?: if (com.kingzcheung.xime.settings.CustomKeySoundManager.isSymbolSoundKey(k)) soundIds["custom_key:symbol"] else null
            }
            val roleKeySoundId = if (keyType == "enter" || keyType == "space" || keyType == "delete") {
                soundIds["custom_key:$keyType"]
            } else null
            return perKeySoundId
                ?: roleKeySoundId
                ?: soundIds["custom:$keyType"]
                ?: soundIds["custom:standard"]
                ?: soundIds["mahjong:$keyType"]
                ?: soundIds[keyType]
                ?: soundIds["standard"]
        }

        /** 不支持点击触感的普通马达上，按键震动时长：短于约 30 ms 时转子马达基本震不起来。 */
        fun plainMotorDurationMs(longPress: Boolean, light: Boolean): Long = when {
            longPress -> 70L
            light -> 30L
            else -> 45L
        }

        /**
         * 能调振幅、却不报告点击原语和预设效果的马达（多是线性马达，如部分小米机型）：45 ms 长脉冲在线性马达上
         * 会持续共振成「嗡」，只给十几毫秒，打出来是「哒」。
         */
        fun linearMotorDurationMs(longPress: Boolean, light: Boolean): Long = when {
            longPress -> 30L
            light -> 10L
            else -> 15L
        }

        /** 拿不到点击触感时自己发的脉冲长度：三星沿用实测的转子马达时长，其他机型能调振幅时按线性马达给短脉冲。 */
        fun fallbackPulseMs(samsungTuned: Boolean, hasAmplitudeControl: Boolean, longPress: Boolean, light: Boolean): Long =
            if (samsungTuned || !hasAmplitudeControl) plainMotorDurationMs(longPress, light)
            else linearMotorDurationMs(longPress, light)

        /** 日志里的 tune 形态：连续 / 几档 / 无可调。用户抱着日志来问时，一眼看出这台机器走没走厂商通道。 */
        fun tuneLabel(tune: HapticTune?): String = when (tune) {
            null -> "none"
            is HapticTune.Stepped -> "stepped(${tune.levels})"
            HapticTune.Continuous -> "continuous"
        }

        /**
         * 这一下该不该交给厂商通道。tune 为 null 就是本机没有这条通道；
         * 抬手和光标步进 / 手写擦除（light）不接管——它们本来就是更轻的触感，交给系统原语（TICK）更合语义。
         */
        fun vendorTakesOver(tune: HapticTune?, keyUp: Boolean, light: Boolean): Boolean =
            tune != null && !keyUp && !light

        /**
         * 这一步实际要给马达通电多少毫秒。厂商通道接管时一律 0：波形自己决定长短，
         * 再叠上用户设的毫秒数就是让线性马达持续通电，听感成了一个「嗡」——用户报的就是这个问题。
         * 跟随系统时也不带毫秒数（那里的值是「启用」模式才生效的残留）。
         */
        fun effectiveDuration(
            custom: Boolean, vendorTakesOver: Boolean, useLong: Boolean, press: Long, longPress: Long
        ): Long = when {
            !custom -> 0L
            vendorTakesOver -> 0L
            useLong -> longPress
            else -> press
        }

        /** 按键触感按三星实测调过（原语 click/tick、转子马达 45 ms）；其他厂商默认交给系统按键触感。 */
        fun isSamsungTuned(vendor: DeviceVendor): Boolean = vendor == DeviceVendor.SAMSUNG

        /**
         * 不交给系统按键触感（KEYBOARD_TAP）的机型：三星按实测自己震；华为（鸿蒙 4.x）有用户反馈 10-30 改走系统触感后
         * 打字不震（未真机确认），退回改动前的自己震（原语 / 预设 / 短脉冲）；荣耀（MagicOS，和华为同一套系统底子）
         * 11-11 有用户反馈 Magic7 Pro 没有震动（未真机确认），同样自己震；vivo / iQOO（OriginOS，12-10 用户反馈
         * iQOO Neo9S Pro+ 启用及调强度无振动，未真机确认）同样不走系统触感。
         */
        fun bypassesSystemKeyHaptic(vendor: DeviceVendor): Boolean =
            isSamsungTuned(vendor) || vendor == DeviceVendor.HUAWEI || vendor == DeviceVendor.HONOR ||
                vendor == DeviceVendor.VIVO

        /**
         * vivo / iQOO（OriginOS）跳过 PRIMITIVE_CLICK/TICK 组合原语与 EFFECT_CLICK/TICK 预设，统一走 createOneShot 短脉冲
         * （线性马达默认 15 ms / 轻 10 ms / 长按 30 ms；自定义档位同时带时长和振幅）。
         * OriginOS 下原语组合没有框架自动回退，部分机型会静默无振动（12-10 iQOO Neo9S Pro+ 反馈，未真机确认）。
         */
        fun bypassesHapticPrimitives(vendor: DeviceVendor): Boolean = vendor == DeviceVendor.VIVO

        /**
         * 非三星机型在没自定义时长、振幅时直接用系统按键触感（View.performHapticFeedback）：
         * 小米澎湃OS、Pixel 等由系统映射到厂商调校的短促点击，和自带输入法、微信输入法同一条路。
         * 「启用」模式下本机支持原语时仍按原语（设置页的振幅滑条要起作用），系统触感关着时也不走这条（系统会不震）。
         */
        fun prefersSystemHaptic(
            bypassSystem: Boolean, custom: Boolean, duration: Long, amplitude: Int,
            primitivesSupported: Boolean, systemHapticEnabled: Boolean
        ): Boolean = !bypassSystem && duration == 0L && amplitude == 0 && systemHapticEnabled &&
            (!custom || !primitivesSupported)

        /**
         * 触摸反馈用途的值（18）。API 33 才有 VibrationAttributes.USAGE_TOUCH 这个名字，这里写数值：
         * minSdk 28 上引用名字会触发 NewApi，而可用性已经由 [AndroidPlatform.touchVibrationUsage] 把关。
         */
        const val HAPTIC_USAGE_TOUCH = 0x12

        /**
         * 「物理模拟」用途的值。同上，API 33 才有这个名字（[VibrationAttributes.USAGE_PHYSICAL_EMULATION]）。
         */
        const val HAPTIC_USAGE_PHYSICAL_EMULATION = 0x22

        /**
         * 这一步该给振动标哪种用途，`-1` 表示不标（交给系统默认）。一条振动只能有一个控制源。
         *
         * 「跟随系统」标触摸反馈：用户就是想让系统的强度滑杆管这一下。
         * 「启用」改用物理模拟：同样是反馈类，不会被当成媒体振动而静音（魅族 21 上有人因为不标而不震），
         * 但它不吃触摸强度那根滑杆。两边都生效叠在一起，设置里调一半到手只剩三成，那是双重衰减。
         * 系统触感关着时不标，保留「启用」强制震的能力；三星按实测调过，不改。
         * vivo / iQOO（OriginOS）「启用」也不标，避免按系统开关或白名单拦截；「跟随系统」照旧标触摸反馈。
         */
        fun hapticUsageFor(
            mode: HapticMode,
            samsungTuned: Boolean,
            systemHapticEnabled: Boolean,
            vendor: DeviceVendor = DeviceVendor.OTHER,
        ): Int = when {
            mode == HapticMode.FollowingSystem -> HAPTIC_USAGE_TOUCH
            mode == HapticMode.Enabled && !samsungTuned && vendor != DeviceVendor.VIVO && systemHapticEnabled ->
                HAPTIC_USAGE_PHYSICAL_EMULATION
            else -> -1
        }

        /**
         * 「启用」模式的振动标成触摸反馈（USAGE_TOUCH）。不标时系统按「未知用途」处理，原生 Android 把它归到
         * 媒体振动的强度；媒体振动关着或很弱的机型就一下都不震（用户反馈 11-16：魅族 21，Flyme 12.6，
         * 「启用」并调振幅 80 后完全不震，「跟随系统」能震。原因未真机确认）。
         * vivo / iQOO 在「启用」模式不标 USAGE_TOUCH，避免 OriginOS 按系统开关或白名单拦截；「跟随系统」仍经
         * vibrateTouch 标 USAGE_TOUCH。系统触感关着时触摸反馈会被系统拦掉，这时照旧不标，「启用」仍能强制震。
         * 三星按实测调过，不改。
         */
        fun enabledUsesTouchUsage(
            enabled: Boolean,
            samsungTuned: Boolean,
            systemHapticEnabled: Boolean,
            vendor: DeviceVendor = DeviceVendor.OTHER,
        ): Boolean = enabled && !samsungTuned && vendor != DeviceVendor.VIVO && systemHapticEnabled

        /** 声音线程卡住后才轮到的按键音不再补放：迟到一大截的一串声音比没有更乱。 */
        const val STALE_SOUND_MS = 150L

        fun soundIsStale(postedAt: Long, now: Long): Boolean = now - postedAt > STALE_SOUND_MS

        /** 删除音连发时只保留最新一层；其他按键音照常可以重叠。 */
        fun chokesPrevious(keyType: String): Boolean = keyType == "delete"

        /** 按住删除键时每 30 ms 连删一下（「长按删除速度」标准档）；离上一下这么近的只能是连删，手指连点到不了。 */
        const val DELETE_REPEAT_GAP_MS = 80L

        /**
         * 连删时振动的最小间隔（用户转述 10-31：打字震得弱、长按删除震得很强）。原来每删一下都震，30 ms 一下的
         * 短震首尾相接成一长串，比单击强得多；现在每一下和打字一样强，中间留出停顿，一秒约八下。
         */
        const val DELETE_REPEAT_HAPTIC_MS = 100L

        fun isDeleteRepeat(nowUptime: Long, lastPressUptime: Long, gapMs: Long = DELETE_REPEAT_GAP_MS): Boolean =
            lastPressUptime > 0L && nowUptime - lastPressUptime < gapMs

        fun deleteRepeatHapticDue(nowUptime: Long, lastHapticUptime: Long, gapMs: Long = DELETE_REPEAT_HAPTIC_MS): Boolean =
            nowUptime - lastHapticUptime >= gapMs

        /**
         * 连删振动间隔跟着「长按删除速度」换档。「启用」里把「长按振动时长」调长了（连删用它），间隔至少比一下振动
         * 长 20 ms，免得一下没振完下一下又来，连成一长串嗡；没调（0）时就是档位本身的间隔。
         */
        fun deleteRepeatHapticGapMs(speed: com.kingzcheung.xime.keyboard.DeleteRepeatSpeed, customLongPressMs: Long): Long =
            if (customLongPressMs > 0L) maxOf(speed.hapticGapMs, customLongPressMs + 20L) else speed.hapticGapMs

        /** 设置页「录屏时包含按键音」写入的偏好键，默认关。 */
        const val KEY_SOUND_CAPTURABLE = "key_sound_capturable"
        const val DEFAULT_SOUND_CAPTURABLE = false

        fun soundCapturable(context: android.content.Context): Boolean =
            SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_SOUND_CAPTURABLE, DEFAULT_SOUND_CAPTURABLE)

        const val KEY_CURSOR_STEP_HAPTIC = "cursor_step_haptic"
        const val DEFAULT_CURSOR_STEP_HAPTIC = true
        const val KEY_CURSOR_STEP_SOUND = "cursor_step_sound"
        const val DEFAULT_CURSOR_STEP_SOUND = false

        /** 系统只允许录屏抓取媒体/游戏类声音；默认仍按系统提示音播放（录不到、跟系统音量）。 */
        fun soundUsage(capturable: Boolean): Int =
            if (capturable) AudioAttributes.USAGE_GAME else AudioAttributes.USAGE_ASSISTANCE_SONIFICATION

        /** 统一构造按键音 AudioAttributes：关闭录屏包含按键音时显式声明 ALLOW_CAPTURE_BY_NONE，阻止支持标准协议的系统录屏抓取。 */
        fun buildSoundAudioAttributes(capturable: Boolean): AudioAttributes {
            val builder = AudioAttributes.Builder()
                .setUsage(soundUsage(capturable))
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            if (AndroidPlatform.allowedCapturePolicy) {
                builder.setAllowedCapturePolicy(
                    if (capturable) AudioAttributes.ALLOW_CAPTURE_BY_ALL else AudioAttributes.ALLOW_CAPTURE_BY_NONE
                )
            }
            return builder.build()
        }

        /** 游戏类声音不会被系统静音，静音/振动模式下由我们自己不出声，保持与提示音一致。 */
        fun mutedByRinger(capturable: Boolean, ringerMode: Int): Boolean =
            capturable && ringerMode != AudioManager.RINGER_MODE_NORMAL

        /**
         * 勿扰模式会静音系统提示音，却放过游戏类声音；可录屏时也由我们自己按勿扰不出声：
         * 只有「全部允许」，或优先模式里放行了系统声音，才出声。
         */
        fun mutedByDnd(capturable: Boolean, interruptionFilter: Int, systemSoundsAllowed: Boolean): Boolean =
            capturable && when (interruptionFilter) {
                android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY -> !systemSoundsAllowed
                android.app.NotificationManager.INTERRUPTION_FILTER_NONE,
                android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
                else -> false
            }

        /** 可录屏的声音此刻该不该静音：静音 / 振动模式和勿扰都看；不可录屏时交给系统。 */
        fun mutedForCapture(context: Context, capturable: Boolean): Boolean {
            if (!capturable) return false
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (mutedByRinger(true, audio.ringerMode)) return true
            val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val filter = notifications.currentInterruptionFilter
            val systemAllowed = filter == android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY && runCatching {
                notifications.notificationPolicy.priorityCategories and
                    android.app.NotificationManager.Policy.PRIORITY_CATEGORY_SYSTEM != 0
            }.getOrDefault(false)
            return mutedByDnd(true, filter, systemAllowed)
        }
    }

    private var keySoundStyle: String? = null
    private var soundCapturable = false

    private fun readKeySoundStyle(): String? =
        SettingsPreferences.getPrefsPublic(context).getString(KEY_SOUND_STYLE, null)

    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun initialize() {
        hasAmplitudeControl = vibrator.hasAmplitudeControl()
        if (AndroidPlatform.hapticQuery) {
            android.util.Log.i(
                "FeedbackManager",
                "haptics click=${vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)} " +
                    "tick=${vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)} " +
                    "effectTick=${vibrator.areAllEffectsSupported(VibrationEffect.EFFECT_TICK)} amp=$hasAmplitudeControl"
            )
        }
        // 触感通道在这里定一次。tune 决定按键走不走厂商波形（小米连续强度，OPPO/魅族/华为/锤子按档），
        // 为 null 就是继续走 AOSP 公共路径。带 context 探测：OPPO 只验类会谎报可用，拿不到系统服务时应该落回系统通道。
        hapticProfile = VendorHaptics.profile(AndroidPlatform.vendor, context)
        pressLevel = SettingsPreferences.getVibrationPressLevel(context)
        longPressLevel = SettingsPreferences.getVibrationLongPressLevel(context)
        android.util.Log.i(
            "FeedbackManager",
            "haptics channel=${hapticProfile.channel} tune=${tuneLabel(hapticProfile.tune)} " +
                "level=$pressLevel/$longPressLevel"
        )
        soundCapturable = SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_SOUND_CAPTURABLE, DEFAULT_SOUND_CAPTURABLE)
        initSoundPool(loadCustomAsync = true)
        loadSettings()
        com.kingzcheung.xime.util.FileLogger.i("FeedbackManager") {
            val click = if (AndroidPlatform.hapticQuery) vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK) else null
            val tick = if (AndroidPlatform.hapticQuery) vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) else null
            val effectTick = if (AndroidPlatform.hapticQuery) vibrator.areAllEffectsSupported(VibrationEffect.EFFECT_TICK) else null
            "vendor=${vendor.name.lowercase()} hasVibrator=${vibrator.hasVibrator()} amp=$hasAmplitudeControl " +
                "click=$click tick=$tick effectTick=$effectTick bypassSystem=$bypassSystemKeyHaptic " +
                "bypassPrimitives=$bypassPrimitives mode=${hapticMode.value} sysHaptic=${systemHapticEnabled()}"
        }
        registerPrefsListener()
    }

    fun release() {
        prefsListener?.let {
            SettingsPreferences.getPrefsPublic(context).unregisterOnSharedPreferenceChangeListener(it)
        }
        val handler = soundHandler
        if (handler == null) {
            soundPool?.release()
            soundPool = null
        } else {
            handler.post { soundPool?.release(); soundPool = null }
            handler.looper.quitSafely()
        }
        vendorHandleCache?.release()
        vendorHandleCache = null
        vendorHandleTried = false
        feedbackScope.cancel()
    }

    private fun initSoundPool(loadCustomAsync: Boolean = false) {
        val attrs = buildSoundAudioAttributes(soundCapturable)
        val pool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()
        soundPool = pool

        soundIds["standard"] = pool.load(context, R.raw.kb_key_standard, 1)
        soundIds["delete"] = pool.load(context, R.raw.kb_key_delete, 1)
        soundIds["space"] = pool.load(context, R.raw.kb_key_space, 1)
        soundIds["enter"] = pool.load(context, R.raw.kb_key_enter, 1)
        // Rain75 音色预加载（每个仅十几 KB），切换和实体键盘首键都不用等解码。
        soundIds["mahjong:standard"] = pool.load(context, R.raw.kb_rec_normal, 1)
        soundIds["mahjong:delete"] = pool.load(context, R.raw.kb_rec_backspace, 1)
        soundIds["mahjong:space"] = pool.load(context, R.raw.kb_rec_space, 1)
        soundIds["mahjong:enter"] = pool.load(context, R.raw.kb_rec_enter, 1)
        soundIds["voice_start"] = pool.load(context, R.raw.kb_voice_start, 1)
        soundIds["voice_end"] = pool.load(context, R.raw.kb_voice_end, 1)
        soundIds["handwriting_erase"] = pool.load(context, R.raw.kb_handwriting_erase, 1)
        if (loadCustomAsync) {
            soundHandler().post {
                if (soundPool === pool) loadCustomSoundsLocked(pool)
            }
        } else {
            loadCustomSoundsLocked(pool)
        }
    }

    /** 加载用户自定义按键音效（通用槽位 + 全按键独立音效），同文件去重仅解码一次，只在声音线程调用。 */
    private fun loadCustomSoundsLocked(pool: SoundPool) {
        val customKeys = soundIds.keys.filter { it.startsWith("custom:") || it.startsWith("custom_key:") }.toList()
        customKeys.forEach { soundIds.remove(it) }
        loadedCustomFileSoundIds.values.distinct().forEach { id ->
            runCatching { pool.unload(id) }
        }
        loadedCustomFileSoundIds.clear()

        fun loadFileDedup(file: java.io.File): Int {
            val path = file.absolutePath
            loadedCustomFileSoundIds[path]?.let { return it }
            val loaded = runCatching { pool.load(path, 1) }.getOrDefault(0)
            if (loaded > 0) loadedCustomFileSoundIds[path] = loaded
            return loaded
        }

        val snapshot = com.kingzcheung.xime.settings.CustomKeySoundManager.resolveActivePackAudioSnapshot(context)
        for ((slot, file) in snapshot.slots) {
            val id = loadFileDedup(file)
            if (id > 0) soundIds["custom:${slot.key}"] = id
        }
        for ((normKey, file) in snapshot.keySounds) {
            val id = loadFileDedup(file)
            if (id > 0) soundIds["custom_key:$normKey"] = id
        }
    }

    private fun loadSettings() {
        soundEnabled = SettingsPreferences.isSoundEnabled(context)
        soundVolume = SettingsPreferences.getSoundVolume(context)
        keySoundStyle = readKeySoundStyle()
        hapticMode = HapticMode.fromValue(SettingsPreferences.getHapticMode(context))
        hapticOnKeyUp = SettingsPreferences.isHapticOnKeyUp(context)
        pressDuration = SettingsPreferences.getVibrationPressDuration(context).toLong()
        longPressDuration = SettingsPreferences.getVibrationLongPressDuration(context).toLong()
        pressAmplitude = SettingsPreferences.getVibrationPressAmplitude(context)
        longPressAmplitude = SettingsPreferences.getVibrationLongPressAmplitude(context)
        readCursorStepSettings()
        readDeleteRepeatSpeed()
    }

    private fun readDeleteRepeatSpeed() {
        deleteRepeatSpeed = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.fromName(
            SettingsPreferences.getPrefsPublic(context).getString(com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.KEY, null))
    }

    /** 「移动光标时振动 / 播放按键音」两个开关，键名与 KeyboardInputPreferences 一致。 */
    private fun readCursorStepSettings() {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        cursorStepHaptic = prefs.getBoolean(KEY_CURSOR_STEP_HAPTIC, DEFAULT_CURSOR_STEP_HAPTIC)
        cursorStepSound = prefs.getBoolean(KEY_CURSOR_STEP_SOUND, DEFAULT_CURSOR_STEP_SOUND)
    }

    private fun registerPrefsListener() {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "sound_enabled" -> soundEnabled = SettingsPreferences.isSoundEnabled(context)
                "sound_volume" -> soundVolume = SettingsPreferences.getSoundVolume(context)
                KEY_SOUND_STYLE -> keySoundStyle = readKeySoundStyle()
                com.kingzcheung.xime.settings.CustomKeySoundManager.KEY_CUSTOM_SOUND_REVISION -> {
                    soundHandler().post {
                        soundPool?.let { pool -> loadCustomSoundsLocked(pool) }
                    }
                }
                KEY_SOUND_CAPTURABLE -> {
                    val capturable = SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_SOUND_CAPTURABLE, DEFAULT_SOUND_CAPTURABLE)
                    if (capturable != soundCapturable) {
                        // 音频用途在 SoundPool 建立时固定，切换时重建（十几个小文件，重新加载很快）。
                        // 在声音线程上换，免得正在放的那一下用到已释放的 SoundPool。
                        soundCapturable = capturable
                        soundHandler().post {
                            soundPool?.release()
                            soundIds.clear()
                            loadedCustomFileSoundIds.clear()
                            initSoundPool()
                        }
                    }
                }
                "haptic_mode" -> hapticMode = HapticMode.fromValue(SettingsPreferences.getHapticMode(context))
                KEY_CURSOR_STEP_HAPTIC, KEY_CURSOR_STEP_SOUND -> readCursorStepSettings()
                com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.KEY -> readDeleteRepeatSpeed()
                "haptic_on_keyup" -> hapticOnKeyUp = SettingsPreferences.isHapticOnKeyUp(context)
                "vibration_press_duration" -> pressDuration = SettingsPreferences.getVibrationPressDuration(context).toLong()
                "vibration_long_press_duration" -> longPressDuration = SettingsPreferences.getVibrationLongPressDuration(context).toLong()
                "vibration_press_amplitude" -> pressAmplitude = SettingsPreferences.getVibrationPressAmplitude(context)
                "vibration_long_press_amplitude" -> longPressAmplitude = SettingsPreferences.getVibrationLongPressAmplitude(context)
                "vibration_press_level" -> pressLevel = SettingsPreferences.getVibrationPressLevel(context)
                "vibration_long_press_level" -> longPressLevel = SettingsPreferences.getVibrationLongPressLevel(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    fun playKeySound(keyType: String = "standard", hardware: Boolean = false, keyId: String? = null) {
        if (!soundEnabled) return
        if (soundPool == null) return
        val style = resolveKeySoundStyle(keySoundStyle, hardware)
        val volume = soundVolume / 100f
        val capturable = soundCapturable
        val postedAt = android.os.SystemClock.uptimeMillis()
        // 查勿扰 / 静音模式也是跨进程调用，一起放到声音线程。
        soundHandler().post {
            if (soundIsStale(postedAt, android.os.SystemClock.uptimeMillis())) return@post
            if (capturable && runCatching { mutedForCapture(context, true) }.getOrDefault(false)) return@post
            val pool = soundPool ?: return@post
            val normKey = keyId?.takeIf { it.isNotBlank() }?.let {
                com.kingzcheung.xime.settings.CustomKeySoundManager.normalizeSoundKeyId(it)
            }
            val soundId = selectSoundId(soundIds, style, keyType, normKey) ?: return@post
            // 长按删除每 30 ms 连发一次：新的一下切断上一下删除音，避免多层叠成刺耳的嗡声。
            if (chokesPrevious(keyType)) lastDeleteStream.takeIf { it != 0 }?.let { pool.stop(it) }
            val stream = pool.play(soundId, volume, volume, 1, 0, 1.0f)
            if (chokesPrevious(keyType)) lastDeleteStream = stream
        }
    }

    /** 只在声音线程上读写。 */
    private var lastDeleteStream = 0

    /** When a physical key last went down (uptime ms), sounding or not. */
    @Volatile var lastHardwareKeyUptime = 0L
        private set

    /**
     * 剪贴板上屏的那一下：回车音加按键振动，同主键盘的回车（以前只响不震）。
     * 实体键盘刚选中的跳过：那一下键自己已经出过声，实体键也不振动。
     * 没有 [view]（屏幕上没有可归的视图）时只出声。
     * （上游 1.16.8 把这条注释译成了英文，意思一样，这里按仓库习惯留中文。）
     */
    fun clipboardCommitFeedback(view: View?, nowUptime: Long = android.os.SystemClock.uptimeMillis()) {
        if (!clipboardCommitNeedsSound(nowUptime, lastHardwareKeyUptime)) return
        playKeySound("enter")
        if (view != null) hapticFeedback(view, type = KeyFeedbackType.ENTER)
    }

    /** 外接实体键盘按下时调用；只出声，不振动。 */
    fun playHardwareKeySound(event: android.view.KeyEvent) {
        lastHardwareKeyUptime = event.eventTime
        val sound = HardwareKeySound.soundFor(event.keyCode, event.repeatCount,
            event.isCtrlPressed, event.isAltPressed, event.isMetaPressed) ?: return
        playKeySound(sound, hardware = true)
    }

    /**
     * [deleteRepeat]：按住删除键连删的一下。「启用」里调过「长按振动时长/振幅」时用那两项，没调（都为 0）时和按键振动一样。
     */
    fun hapticFeedback(view: View, longPress: Boolean = false, keyUp: Boolean = false, type: KeyFeedbackType = KeyFeedbackType.CHARACTER,
        deleteRepeat: Boolean = false) {
        com.kingzcheung.xime.perf.PerfProbe.mark(com.kingzcheung.xime.perf.PerfProbe.HAPTIC)
        // 未开启松手反馈时，不必读取系统触觉设置。
        if (keyUp && !hapticOnKeyUp) return
        if (hapticMode == HapticMode.Disabled) return
        val systemEnabled = systemHapticEnabled()
        if (hapticMode == HapticMode.FollowingSystem && !systemEnabled) return

        // 自定义时长、振幅只在「启用」模式下显示，跟随系统时不使用残留值。
        val custom = hapticMode == HapticMode.Enabled
        val useLong = longPress || (deleteRepeat && (longPressDuration != 0L || longPressAmplitude != 0))
        val amplitude = if (!custom) 0 else if (useLong) longPressAmplitude else pressAmplitude
        val hfc: Int = if (longPress) {
            HapticFeedbackConstants.LONG_PRESS
        } else if (keyUp) {
            HapticFeedbackConstants.KEYBOARD_RELEASE
        } else if (type == KeyFeedbackType.CURSOR_STEP || type == KeyFeedbackType.HANDWRITING_ERASE) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }

        val light = keyUp || hfc == HapticFeedbackConstants.TEXT_HANDLE_MOVE

        // 该不该交给厂商通道，要在算 duration 之前定：它接管时 duration 必须是 0（见 effectiveDuration）。
        val takeover = vendorTakesOver(hapticProfile.tune, keyUp, light)
        val duration = effectiveDuration(custom, takeover, useLong, pressDuration, longPressDuration)

        // 厂商通道接管按下、长按、连删这一整类键盘点击：走厂商为键盘调过的波形，与讯飞在小米机型上的做法相同。
        // 抬手和光标步进（light）留在原链路：它们本来就是更轻的触感，交给系统原语（TICK）比被键盘点击波形盖掉更合语义。
        if (takeover) {
            val handle = ensureVendorHandle()
            if (handle != null) {
                // 档位和时长取的不是同一个条件：连删属于长按行为，用户调了长按档就该吃长按档；
                // 而 useLong 只表示「用户明确调过长按时长或振幅」，没调过时连删的时长仍跟按下一致。
                val level = if (longPress || deleteRepeat) longPressLevel else pressLevel
                // 只有小米把 intensity 当连续强度用，其余四家忽略它（各自的 handle 只认 level）。
                if (handle.requiresMainThread) {
                    // 魅族那条走 View 的私有触感，只能在主线程发。
                    if (handle.play(view, level, amplitude)) return
                } else {
                    // 厂商波形下发是同步的跨进程调用：主线程发出去要等触感服务返回，系统忙时这一等到几十毫秒。
                    // 交给自备线程发，主线程立刻回来。万一后台那次没发出去，在同一线程兜底震一下，
                    // 不把这一下的反馈整个丢掉。
                    hapticExecutor.execute {
                        val sent = runCatching { handle.play(null, level, amplitude) }.getOrDefault(false)
                        if (!sent) runCatching {
                            vibratePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, amplitude)
                        }
                    }
                    return
                }
                // 这一下没发出去（ROM 改了类或签名、魅族没有可用的 View）就当次降级到原链路；
                // 不清 vendorHandleCache，免得一次偶发失败把整条通道永久废掉。
            }
        }
        // 部分机型（如红魔 / 努比亚、部分澎湃 / ColorOS 机型，#1151）对系统 KEYBOARD_RELEASE 返回 true 却不触发马达，
        // 导致「按键抬起振动」开启无效；抬起反馈改由下方原语 TICK / 预设 TICK / 短脉冲直接驱动，无马达时再兜底系统触感。
        if (!keyUp && prefersSystemHaptic(bypassSystemKeyHaptic, custom, duration, amplitude, primitivesSupported, systemEnabled)) {
            if (view.performHapticFeedback(hfc, systemHapticFlags())) return
            // 系统没接（返回 false：厂商没映射这种触感、视图已脱离窗口等）时往下自己震，不让这一下没反馈。
        }
        // 线性马达优先：按下和长按是满强度 click，抬起/光标是稍轻的 tick；
        // 时长由马达决定，振幅设置只调强弱。三星上系统默认时不再交给 KEYBOARD_TAP（偏重）。
        val primitive = if (light) VibrationEffect.Composition.PRIMITIVE_TICK else VibrationEffect.Composition.PRIMITIVE_CLICK
        val defaultScale = if (light) 0.8f else 1f
        // 有线性马达的 click／tick 原语时一律交给原语：时长由马达决定，自定义的毫秒数只在没有原语、也没被厂商通道接走时才用
        // （上游 1.16.8 那边缺一种原语时会把自定义时长也塞给可用的原语，两套口径，按我们的）。
        if (vibratePrimitive(primitive, amplitude, defaultScale)) return
        if (duration == 0L && amplitude == 0 && vibratePredefined(if (light) VibrationEffect.EFFECT_TICK else VibrationEffect.EFFECT_CLICK)) return
        // 普通转子马达（如 Tab S8）：系统 KEYBOARD_TAP 只给 20 ms，马达还没转起来就停了，几乎感觉不到；
        // 改用与三星系统界面相同量级的短震（按键 45 ms、光标/抬起 30 ms、长按 70 ms）。
        // 其他厂商能调振幅的马达（自定义了振幅，或系统触感关着时的「启用」）只给十几毫秒，避免线性马达嗡嗡响。
        if (duration == 0L && (AndroidPlatform.hapticQuery || bypassPrimitives) && vibrator.hasVibrator()) {
            val amp = if (hasAmplitudeControl && amplitude != 0) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
            vibrateTouch(VibrationEffect.createOneShot(fallbackPulseMs(samsungTuned, hasAmplitudeControl, longPress, light), amp))
            return
        }
        if (duration != 0L) {
            // 自定义时长只在「启用」里有；和上面一样经 vibrateTouch 标用途（三星照旧不标）。
            vibrateTouch(VibrationEffect.createOneShot(duration,
                if (hasAmplitudeControl && amplitude != 0) amplitude else VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            view.performHapticFeedback(hfc, systemHapticFlags())
        }
    }

    /**
     * 取厂商通道句柄，第一次真要用时才建。建不出来返回 null，调用方当次降级。
     * 用 [vendorHandleTried] 标记试过：建不出来就整轮不再重试，每下按键都重跑一遍反射和构造没有意义。
     */
    private fun ensureVendorHandle(): VendorHapticHandle? {
        vendorHandleCache?.let { return it }
        return synchronized(this) {
            vendorHandleCache ?: if (vendorHandleTried) null else {
                vendorHandleTried = true
                VendorHaptics.create(hapticProfile, context)?.also { vendorHandleCache = it }
            }
        }
    }

    private fun systemHapticEnabled(): Boolean = try {
        Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
    } catch (_: Exception) {
        true
    }

    private fun systemHapticFlags(): Int {
        var flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        if (hapticMode == HapticMode.Enabled) {
            @Suppress("DEPRECATION")
            flags = flags or HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        }
        return flags
    }

    private val primitivesSupported: Boolean by lazy {
        !bypassPrimitives && AndroidPlatform.hapticQuery &&
            vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK)
    }

    /** 移动光标每走一字：按两个开关分别轻震、出声，仍受全局振动模式和按键音开关约束。 */
    fun cursorStepFeedback(view: View) {
        if (cursorStepSound) playKeySound(KeyFeedbackType.CURSOR_STEP.sound)
        if (cursorStepHaptic) hapticFeedback(view, type = KeyFeedbackType.CURSOR_STEP)
    }

    fun performKeyPressEffect(keyType: String = "toolbar", view: View) {
        val type = KeyFeedbackType.fromKey(keyType)
        playKeySound(type.sound, keyId = keyType)
        hapticFeedback(view, type = type)
    }

    private var lastDeletePressUptime = 0L
    private var lastDeleteHapticUptime = 0L

    fun performKeyPressDownEffect(key: String, view: View, nowUptime: Long = android.os.SystemClock.uptimeMillis(),
        /** 删除键专用：光标处确实没东西可删。惰性求值，只在判定为连删时才调，免得每一下按键都去问输入框。 */
        deleteTargetEmpty: () -> Boolean = { false }) {
        val type = KeyFeedbackType.fromKey(key)
        if (type != KeyFeedbackType.DELETE) {
            playKeySound(type.sound, keyId = key)
            hapticFeedback(view, type = type)
            return
        }
        // 连删：声音和振动都跟着连删走；单点删除照常每下都给。
        val speed = deleteRepeatSpeed
        val repeat = isDeleteRepeat(nowUptime, lastDeletePressUptime, speed.repeatGapMs)
        lastDeletePressUptime = nowUptime
        // 前面没东西可删时，连删的重复不再给反馈：按住空输入框一直震，会让人以为还有隐藏字符没删干净。
        // 首次按下（不是连删）照旧反馈，那是「这个键我按到了」的回执。
        if (repeat && deleteTargetEmpty()) return
        playKeySound(type.sound, keyId = key)
        val customLong = if (hapticMode == HapticMode.Enabled) longPressDuration else 0L
        if (repeat && !deleteRepeatHapticDue(nowUptime, lastDeleteHapticUptime, deleteRepeatHapticGapMs(speed, customLong))) return
        lastDeleteHapticUptime = nowUptime
        hapticFeedback(view, type = type, deleteRepeat = repeat)
    }


    /** 设备支持组合原语（线性马达）时按原语震动；振幅 0 用 [defaultScale]。不支持或厂商跳过时返回 false 交给脉冲路径。 */
    private fun vibratePrimitive(primitive: Int, amplitude: Int, defaultScale: Float = 1f): Boolean {
        if (bypassPrimitives || !AndroidPlatform.hapticQuery) return false
        if (!vibrator.areAllPrimitivesSupported(primitive)) return false
        val scale = if (amplitude != 0) (amplitude / 255f).coerceIn(0.05f, 1f) else defaultScale
        vibrateTouch(VibrationEffect.startComposition().addPrimitive(primitive, scale).compose())
        return true
    }

    /** 不支持原语但马达确认支持预设效果（tick/click）时使用；状态未知或厂商跳过时不用。 */
    private fun vibratePredefined(effect: Int): Boolean {
        if (bypassPrimitives || !AndroidPlatform.hapticQuery) return false
        if (vibrator.areAllEffectsSupported(effect) != Vibrator.VIBRATION_EFFECT_SUPPORT_YES) return false
        vibrateTouch(VibrationEffect.createPredefined(effect))
        return true
    }

    /**
     * 给这次振动标用途。跟随系统标触摸反馈，跟随系统那根强度滑杆；「启用」标物理模拟，
     * 用户在自己设置里调的强度不再被系统缩一次；vivo / iQOO 上「启用」不标，同 [enabledUsesTouchUsage]。
     * 不标用途时交给系统默认处理。
     */
    private fun vibrateTouch(effect: VibrationEffect) {
        val usage = hapticUsageFor(hapticMode, samsungTuned, systemHapticEnabled(), vendor)
        if (usage >= 0 && AndroidPlatform.touchVibrationUsage) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(usage))
        } else {
            vibrator.vibrate(effect)
        }
    }

    fun performVibration() {
        if (hapticMode == HapticMode.Disabled) return
        if (!vibrator.hasVibrator()) return
        val custom = hapticMode == HapticMode.Enabled
        val pressAmp = if (custom) pressAmplitude else 0
        // 厂商通道可用时先走它。这条路径没有 View：魅族句柄靠 View 发，会返回 false，
        // 自然落回下面的原链路，是预期行为，不特判。
        if (hapticProfile.tune != null) {
            val handle = ensureVendorHandle()
            if (handle != null && handle.play(null, pressLevel, pressAmp)) return
        }
        if (vibratePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, pressAmp)) return
        if (!samsungTuned && pressAmp == 0 && !(custom && pressDuration != 0L) &&
            vibratePredefined(VibrationEffect.EFFECT_CLICK)) return
        val duration = if (custom && pressDuration != 0L) pressDuration
            else fallbackPulseMs(samsungTuned, hasAmplitudeControl, longPress = false, light = false)
        val amplitude = if (hasAmplitudeControl && pressAmp != 0) pressAmp else VibrationEffect.DEFAULT_AMPLITUDE
        vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
    }
}

/** A clipboard record chosen within this long after a physical key press was chosen by that key. */
internal const val HARDWARE_PICK_WINDOW_MS = 400L

internal fun clipboardCommitNeedsSound(nowUptime: Long, lastHardwareKeyUptime: Long): Boolean =
    lastHardwareKeyUptime <= 0L || nowUptime - lastHardwareKeyUptime > HARDWARE_PICK_WINDOW_MS
