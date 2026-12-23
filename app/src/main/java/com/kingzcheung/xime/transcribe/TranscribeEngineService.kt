package com.kingzcheung.xime.transcribe

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Binder
import com.kingzcheung.xime.platform.AndroidPlatform
import android.os.IBinder
import android.os.PowerManager
import android.app.Service
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.speech.AsrModelManager
import com.kingzcheung.xime.speech.RefineWindows
import com.kingzcheung.xime.speech.ResolvedSpeechRoute
import com.kingzcheung.xime.speech.SecondPassGate
import com.kingzcheung.xime.speech.SherpaLibrary
import com.kingzcheung.xime.speech.SherpaQwen3Recognizer
import com.kingzcheung.xime.speech.SpeechPlanner
import com.kingzcheung.xime.speech.SpeechRoute
import com.kingzcheung.xime.speech.SpeechRouteResolver
import com.kingzcheung.xime.speech.SpeechScenario
import com.kingzcheung.xime.speech.ThirdPassGate
import com.kingzcheung.xime.speech.TranscribeArbiter
import com.kingzcheung.xime.speech.cleanSenseVoiceText
import com.kingzcheung.xime.util.FileLogger
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt

/**
 * 运行在 `:asr` 独立模型进程内的录音转文字服务：
 * - 文件导入：`MediaCodec` 16 kHz 流式解码分块 → 第一遍 `SenseVoice` 秒级出全文初稿（随即卸载）→ 第二遍 `Qwen3-ASR 0.6B` 逐段深度精修；
 * - 边录边转写：第一阶段 `Paraformer` 实时流式预览 → 第二阶段停顿处 `SenseVoice` 语句重认 → 停止录音后第三阶段 `Qwen3-ASR 0.6B` 深度精修；
 * - 优先级让路：检测到键盘语音听写忙碌（[TranscribeArbiter.keyboardBusy]）时，深度精修在当前分块边界立即卸载权重让路，空闲后自动续跑。
 *
 * 长会议（几十分钟以上）要求：
 * - 有任务时以前台服务运行（录音带麦克风类型），并持有部分唤醒锁：锁屏、切到别的应用后录音不被系统静音，精修不停；
 * - 麦克风也在本进程（前台服务所在进程）里采集，界面进程被回收不影响录音；
 * - 每个任务有自己的取消标记，新任务开始前先等旧任务退出，绝不让两个大模型同时在内存里；
 * - 被打断（进程被杀、被新任务抢先）的任务留在磁盘上，空闲时自动从已有进度续跑。
 */
class TranscribeEngineService : Service() {

    companion object {
        private const val TAG = "TranscribeEngine"

        const val ACTION_IMPORT_FILE = "com.kingzcheung.xime.transcribe.IMPORT_FILE"
        const val ACTION_START_RECORDING = "com.kingzcheung.xime.transcribe.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.kingzcheung.xime.transcribe.STOP_RECORDING"
        const val ACTION_CANCEL_TASK = "com.kingzcheung.xime.transcribe.CANCEL_TASK"
        const val ACTION_RESUME = "com.kingzcheung.xime.transcribe.RESUME"

        private const val CHANNEL = "transcribe"
        private const val NOTIFICATION_ID = 0x7c1b
        /** 唤醒锁兜底时长：一场会议加精修足够；到点自动放掉，不让一次卡死耗光电。 */
        private const val WAKE_LOCK_MS = 6 * 60 * 60_000L
        /** 同一服务生命周期里同一任务最多续跑几次，防止反复失败的任务死循环。 */
        private const val MAX_RESUMES_PER_TASK = 3
        /** 录音停下以后精修用 4 线程：电脑上实测比 3 线程快约 16%。 */
        private const val QWEN_THREADS = 4
        /** 调度表说这一段的语言不用千问：初稿就是结果。 */
        private const val PLAN_KEEPS_DRAFT = "plan_keeps_draft"
        /** 录音中精修只用 3 线程，给流式识别和初稿留出核心。 */
        private const val LIVE_QWEN_THREADS = 3
        private const val LIVE_REFINE_MIN_RAM = 6L * 1024 * 1024 * 1024
        private const val LIVE_MIN_WINDOW_MS = 12_000L
        private const val LIVE_MAX_WAIT_MS = 20_000L

        /** 任务记录里的识别路线：本地；云端（主进程桥接服务）。旧任务的空串按本地处理。 */
        private const val ROUTE_LOCAL = "local"
        private const val ROUTE_ONLINE = "online"
        /** 云端每段最多尝试 3 次（首次 + 2 次重试），重试前分别等 1 秒、3 秒。 */
        private const val CLOUD_MAX_ATTEMPTS = 3
        private val CLOUD_RETRY_DELAYS_MS = longArrayOf(1_000L, 3_000L)
        /** 云端路线的现场录音被进程打断后尚不支持续跑：续跑遇到就明确失败，不偷偷走本地或上传。 */
        private const val LIVE_ONLINE_INTERRUPTED = "云端现场录音被系统打断，暂不能自动续跑，请重新开始录音"

        private val UNFINISHED_PHASES = setOf(
            TaskPhase.RECORDING,
            TaskPhase.DECODING,
            TaskPhase.DRAFTING,
            TaskPhase.REFINING,
            TaskPhase.PAUSED_BY_KEYBOARD,
        )

        internal fun isUnfinished(task: TranscribeTask): Boolean = task.phase in UNFINISHED_PHASES

        /** 界面打开时调用：磁盘上有没跑完的任务（比如进程被杀）就让服务接着跑；服务正忙时什么也不做。 */
        fun resumePending(context: Context) {
            if (TranscribeStore.listTasks(context).none(::isUnfinished)) return
            startEngine(context, Intent(context, TranscribeEngineService::class.java).setAction(ACTION_RESUME), foreground = true)
        }

        private fun startEngine(context: Context, intent: Intent, foreground: Boolean) {
            try {
                if (foreground) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
            } catch (e: Exception) {
                // 应用不在前台时系统不让开前台服务：退回普通启动，任务照常进行（只是没有锁屏保活）。
                FileLogger.w(TAG, "start engine (fg=$foreground) failed: ${e.message}")
                runCatching { context.startService(intent) }
            }
        }

        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SOURCE_URI = "source_uri"

        fun startFileImport(context: Context, uri: Uri, displayName: String): String {
            val id = newTaskId()
            val title = displayName.substringBeforeLast('.').ifBlank { "音视频转写 ${timestampTitle()}" }
            val resolved = resolveTranscribeRoute(context)
            val route = resolved.route
            if (route == null) {
                // 当前选的路线不可用：不启动引擎，只留一条失败记录说明原因。
                TranscribeStore.saveTask(
                    context,
                    TranscribeTask(
                        id = id,
                        title = title,
                        sourceKind = "file",
                        createdAt = System.currentTimeMillis(),
                        phase = TaskPhase.FAILED,
                        errorMessage = resolved.unavailableReason,
                    ),
                )
                return id
            }
            val online = route as? SpeechRoute.Online
            TranscribeStore.saveTask(
                context,
                TranscribeTask(
                    id = id,
                    title = title,
                    sourceKind = "file",
                    createdAt = System.currentTimeMillis(),
                    phase = TaskPhase.DECODING,
                    routeKind = if (online != null) ROUTE_ONLINE else ROUTE_LOCAL,
                    providerId = online?.providerId.orEmpty(),
                    providerLabel = online?.label.orEmpty(),
                    allowLocalFallback = online != null && resolved.allowLocalFallback,
                    cloudRefine = online != null && SettingsPreferences.isTranscribeCloudRefine(context),
                ),
            )
            val intent = Intent(context, TranscribeEngineService::class.java).apply {
                action = ACTION_IMPORT_FILE
                putExtra(EXTRA_TASK_ID, id)
                putExtra(EXTRA_TITLE, title)
                if (uri.scheme == "content") {
                    data = uri
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    putExtra(EXTRA_SOURCE_URI, uri.toString())
                }
            }
            startEngine(context, intent, foreground = true)
            return id
        }

        fun startLiveRecording(context: Context): String {
            val id = newTaskId()
            val title = "现场录音 ${timestampTitle()}"
            val wavFile = TranscribeStore.audioFile(context, id)
            val resolved = resolveTranscribeRoute(context)
            val route = resolved.route
            if (route == null) {
                TranscribeStore.saveTask(
                    context,
                    TranscribeTask(
                        id = id,
                        title = title,
                        sourceKind = "record",
                        createdAt = System.currentTimeMillis(),
                        phase = TaskPhase.FAILED,
                        errorMessage = resolved.unavailableReason,
                    ),
                )
                return id
            }
            val online = route as? SpeechRoute.Online
            TranscribeStore.saveTask(
                context,
                TranscribeTask(
                    id = id,
                    title = title,
                    sourceKind = "record",
                    createdAt = System.currentTimeMillis(),
                    phase = TaskPhase.RECORDING,
                    audioFileName = wavFile.name,
                    routeKind = if (online != null) ROUTE_ONLINE else ROUTE_LOCAL,
                    providerId = online?.providerId.orEmpty(),
                    providerLabel = online?.label.orEmpty(),
                    allowLocalFallback = online != null && resolved.allowLocalFallback,
                    cloudRefine = online != null && SettingsPreferences.isTranscribeCloudRefine(context),
                ),
            )
            // 麦克风在服务里打开：服务先以「麦克风」类型进前台，锁屏和切走后系统也不会把录音静音。
            val intent = Intent(context, TranscribeEngineService::class.java).apply {
                action = ACTION_START_RECORDING
                putExtra(EXTRA_TASK_ID, id)
                putExtra(EXTRA_TITLE, title)
            }
            startEngine(context, intent, foreground = true)
            return id
        }

        fun stopLiveRecording(context: Context, taskId: String) {
            val intent = Intent(context, TranscribeEngineService::class.java).apply {
                action = ACTION_STOP_RECORDING
                putExtra(EXTRA_TASK_ID, taskId)
            }
            startEngine(context, intent, foreground = false)
        }

        fun cancelTask(context: Context, taskId: String) {
            val intent = Intent(context, TranscribeEngineService::class.java).apply {
                action = ACTION_CANCEL_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            startEngine(context, intent, foreground = false)
        }

        private fun newTaskId(): String =
            SimpleDateFormat("yyyyMMdd_HHmmss_", Locale.ROOT).format(Date()) +
                UUID.randomUUID().toString().substring(0, 6)

        private fun timestampTitle(): String =
            SimpleDateFormat("MM-dd HH:mm", Locale.ROOT).format(Date())
    }

    /** 一个任务自己的停止/取消标记：新任务不会把旧任务的标记清掉（以前共用一对标记，被抢先的旧任务会接着跑）。 */
    private class JobControl(val taskId: String, val recording: Boolean) {
        val cancel = AtomicBoolean(false)
        val stopRecording = AtomicBoolean(false)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var currentJob: Job? = null
    @Volatile private var active: JobControl? = null
    private val cancelledIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val resumeCounts = HashMap<String, Int>()
    private var wakeLock: PowerManager.WakeLock? = null
    private var notificationTicker: Job? = null

    private val localBinder = Binder()

    override fun onCreate() {
        super.onCreate()
        // 和语音识别同一个进程（:asr）：轻量版的语音引擎是下载的，sherpa 的类加载库前要知道去哪找（speech/SherpaLibrary.kt）。
        SherpaLibrary.attach(this)
    }

    override fun onBind(intent: Intent?): IBinder = localBinder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_IMPORT_FILE -> {
                goForeground(recording = active?.recording == true)
                val uri = intent.data
                    ?: intent.getStringExtra(EXTRA_SOURCE_URI)?.let(Uri::parse)
                    ?: return idleIfNothing()
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return idleIfNothing()
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "音视频转写"
                if (active?.recording == true) {
                    markFailed(taskId, "正在录音，录完再导入文件")
                    return START_NOT_STICKY
                }
                enqueueJob(taskId, recording = false) { ctl -> runFileImport(ctl, title, uri) }
            }
            ACTION_START_RECORDING -> {
                goForeground(recording = true)
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return idleIfNothing()
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "现场录音"
                if (active?.recording == true) {
                    markFailed(taskId, "已经在录音了")
                    return START_NOT_STICKY
                }
                if (!TranscribeMicRecorder.start(this, taskId)) {
                    markFailed(taskId, "麦克风初始化失败，请检查录音权限")
                    return idleIfNothing()
                }
                enqueueJob(taskId, recording = true) { ctl -> runLiveRecording(ctl, title) }
            }
            ACTION_STOP_RECORDING -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                TranscribeMicRecorder.stop(taskId)
                val ctl = active
                if (ctl != null && (taskId == null || taskId == ctl.taskId)) {
                    ctl.stopRecording.set(true)
                } else if (ctl == null) {
                    // 录音中途进程被杀过：磁盘上还是「正在录音」，点停止时直接收尾并精修已录下的部分。
                    goForeground(recording = false)
                    onIdle()
                }
            }
            ACTION_CANCEL_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                if (taskId != null) cancelledIds += taskId
                TranscribeMicRecorder.stop(taskId)
                val ctl = active
                if (ctl != null && (taskId == null || taskId == ctl.taskId)) {
                    ctl.cancel.set(true)
                    ctl.stopRecording.set(true)
                    currentJob?.cancel()
                } else if (ctl == null) {
                    onIdle()
                }
            }
            ACTION_RESUME -> {
                goForeground(recording = active?.recording == true)
                if (active == null) onIdle()
            }
        }
        return START_NOT_STICKY
    }

    private fun idleIfNothing(): Int {
        if (active == null) onIdle()
        return START_NOT_STICKY
    }

    private fun markFailed(taskId: String, message: String) {
        val existing = TranscribeStore.loadTask(this, taskId) ?: return
        TranscribeStore.saveTask(
            this,
            existing.copy(updatedAt = System.currentTimeMillis(), phase = TaskPhase.FAILED, errorMessage = message),
        )
    }

    private fun enqueueJob(taskId: String, recording: Boolean, block: suspend (JobControl) -> Unit) {
        // 抢先旧任务：只设旧任务自己的标记，再等它真正退出（正在跑的一段原生识别最多十几秒）才加载新模型。
        // 被抢先的任务进度已在磁盘上，空闲后由 onIdle 续跑。
        active?.let { it.cancel.set(true); it.stopRecording.set(true) }
        val previous = currentJob
        val ctl = JobControl(taskId, recording)
        active = ctl
        currentJob = scope.launch {
            previous?.cancelAndJoin()
            try {
                block(ctl)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                FileLogger.e(TAG, "task $taskId failed", e)
                markFailed(taskId, e.message ?: "转写失败")
            } finally {
                if (active === ctl) {
                    active = null
                    withContext(NonCancellable + Dispatchers.Main) { onIdle() }
                }
            }
        }
    }

    /** 没有任务在跑时：有被打断的任务就续跑，否则退出前台、放掉唤醒锁并停掉服务。 */
    private fun onIdle() {
        if (active != null) return
        val next = TranscribeStore.listTasks(this)
            .filter { isUnfinished(it) && it.id !in cancelledIds && (resumeCounts[it.id] ?: 0) < MAX_RESUMES_PER_TASK }
            .minByOrNull { it.createdAt }
        if (next != null) {
            resumeCounts[next.id] = (resumeCounts[next.id] ?: 0) + 1
            FileLogger.w(TAG, "resume unfinished task ${next.id} from ${next.phase}")
            goForeground(recording = false)
            enqueueJob(next.id, recording = false) { ctl -> resumeTask(ctl, next) }
            return
        }
        notificationTicker?.cancel()
        notificationTicker = null
        releaseWakeLock()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    // ── 前台服务、通知与唤醒锁 ──

    private fun goForeground(recording: Boolean) {
        val notification = buildNotification(active?.taskId?.let { TranscribeStore.loadTask(this, it) })
        val dataSync = if (AndroidPlatform.foregroundServiceType) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        val microphone = if (AndroidPlatform.foregroundServiceMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val started = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, if (recording) microphone or dataSync else dataSync)
        }.recoverCatching {
            // 没有录音权限或系统不让以麦克风类型进前台时，至少保住数据处理类型。
            FileLogger.w(TAG, "foreground (recording=$recording) refused: ${it.message}")
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, dataSync)
        }
        started.onFailure { FileLogger.w(TAG, "foreground refused: ${it.message}") }
        acquireWakeLock()
        if (notificationTicker?.isActive != true) {
            notificationTicker = scope.launch {
                val manager = getSystemService(NotificationManager::class.java)
                while (isActive) {
                    delay(2_000L)
                    val task = active?.taskId?.let { TranscribeStore.loadTask(this@TranscribeEngineService, it) }
                    runCatching { manager?.notify(NOTIFICATION_ID, buildNotification(task)) }
                }
            }
        }
    }

    private fun buildNotification(task: TranscribeTask?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager?.getNotificationChannel(CHANNEL) == null) { // minSdk 28 已有通知渠道
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL, "录音转文字", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "录音和转写进行中时显示，完成后自动消失"
                    setShowBadge(false)
                },
            )
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, TranscribeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                task?.let { putExtra(TranscribeActivity.EXTRA_TASK_ID, it.id) }
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val (title, text) = notificationText(task)
        val total = task?.totalSegments ?: 0
        val done = when (task?.phase) {
            TaskPhase.REFINING, TaskPhase.PAUSED_BY_KEYBOARD -> task.refinedCount
            TaskPhase.DRAFTING -> task.completedDrafts
            else -> 0
        }
        val showProgress = total > 0 && (task?.phase == TaskPhase.REFINING || task?.phase == TaskPhase.DRAFTING)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(com.kingzcheung.xime.R.drawable.ic_caption_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
            .apply { if (showProgress) setProgress(total, done.coerceIn(0, total), false) }
            .build()
    }

    private fun notificationText(task: TranscribeTask?): Pair<String, String> {
        if (task == null) return "录音转文字" to "准备中"
        val minutes = task.durationMs / 60_000L
        val seconds = (task.durationMs / 1_000L) % 60L
        val length = String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
        return when (task.phase) {
            TaskPhase.RECORDING -> "正在录音 $length" to "已转写 ${task.completedDrafts} 段，锁屏也会继续录"
            TaskPhase.DECODING -> "正在读取音频" to task.title
            TaskPhase.DRAFTING -> "正在生成初稿" to "${task.completedDrafts}/${task.totalSegments} 段 · ${task.title}"
            TaskPhase.REFINING -> "正在深度精修" to "${task.refinedCount}/${task.totalSegments} 段 · ${task.title}"
            TaskPhase.PAUSED_BY_KEYBOARD -> "精修暂停" to "键盘语音输入优先，用完自动继续"
            else -> "录音转文字" to task.title
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = runCatching {
            (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CyIME:transcribe")
                .apply { setReferenceCounted(false); acquire(WAKE_LOCK_MS) }
        }.onFailure { FileLogger.w(TAG, "no wake lock: ${it.message}") }.getOrNull()
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    /** Android 15 起数据处理类前台服务每天有时长上限；到点先停下当前任务（进度在磁盘上，下次打开续跑）。 */
    override fun onTimeout(startId: Int, fgsType: Int) {
        FileLogger.w(TAG, "foreground time limit reached (type=$fgsType)")
        active?.let { it.cancel.set(true); it.stopRecording.set(true) }
        TranscribeMicRecorder.stop(null)
        currentJob?.cancel()
        active = null
        notificationTicker?.cancel()
        releaseWakeLock()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    // ── 续跑被打断的任务 ──

    private suspend fun resumeTask(ctl: JobControl, task: TranscribeTask) {
        val wavFile = TranscribeStore.audioFile(this, task.id)
        if (task.phase == TaskPhase.DECODING || !wavFile.isFile) {
            markFailed(task.id, "读取音频时被打断，请重新导入这个文件")
            return
        }
        if (task.routeKind == ROUTE_ONLINE && task.phase == TaskPhase.RECORDING) {
            markFailed(task.id, LIVE_ONLINE_INTERRUPTED)
            return
        }
        val totalSamples = ((wavFile.length() - 44L) / 2L).coerceAtLeast(0L)
        val kept = task.segments.filter { it.stage != SegmentStage.STREAMING && it.endMs > it.startMs }
        val chunks = ArrayList<AudioChunk>()
        val segments = ArrayList<TranscribeSegment>()
        when {
            task.phase == TaskPhase.DRAFTING -> {
                // 文件导入在出初稿时被打断：同一份 WAV 重新切块（切法确定，块号与之前一致），缺的初稿补上。
                chunks += segmentWav(wavFile, 0L, totalSamples, firstIndex = 0)
                segments += kept.filter { s -> chunks.any { it.index == s.index } }
            }
            task.phase == TaskPhase.RECORDING -> {
                // 录音中途进程被杀：保留已出的段，把最后一段之后录下的音频切块补初稿。
                kept.forEach { chunks += AudioChunk(it.index, it.startMs * 16L, it.endMs * 16L) }
                segments += kept
                val tailStart = (kept.maxOfOrNull { it.endMs } ?: 0L) * 16L
                chunks += segmentWav(wavFile, tailStart, totalSamples, firstIndex = (kept.maxOfOrNull { it.index } ?: -1) + 1)
            }
            else -> {
                kept.forEach { chunks += AudioChunk(it.index, it.startMs * 16L, it.endMs * 16L) }
                segments += kept
            }
        }
        if (chunks.isEmpty()) {
            TranscribeStore.loadTask(this, task.id)?.let {
                TranscribeStore.saveTask(this, it.copy(phase = TaskPhase.COMPLETED, updatedAt = System.currentTimeMillis()))
            }
            return
        }
        val missing = chunks.filter { c -> segments.none { it.index == c.index } }
        if (task.routeKind == ROUTE_ONLINE) {
            resumeCloudTask(ctl, task, wavFile, chunks, segments, missing, totalSamples)
            return
        }
        val manager = AsrModelManager(this)
        val started = (TranscribeStore.loadTask(this, task.id) ?: return).copy(
            durationMs = totalSamples * 1_000L / TranscribeStore.SAMPLE_RATE,
            phase = if (missing.isEmpty()) TaskPhase.REFINING else TaskPhase.DRAFTING,
            totalSegments = chunks.size,
            segments = segments.sortedBy { it.index },
            updatedAt = System.currentTimeMillis(),
        )
        TranscribeStore.saveTask(this, started)
        if (missing.isNotEmpty()) {
            val senseDir = manager.senseVoiceDir()
            val sense = senseDir?.let(::createSenseVoice)
            try {
                for (chunk in missing) {
                    if (ctl.cancel.get()) return
                    val text = sense?.let { decodeSenseVoice(it, TranscribeStore.readWavSlice(wavFile, chunk.startSample, chunk.endSample)) }.orEmpty()
                    segments += TranscribeSegment(
                        index = chunk.index,
                        startMs = chunk.startMs,
                        endMs = chunk.endMs,
                        text = text,
                        draftText = text,
                        stage = SegmentStage.DRAFT,
                        modelBadge = if (sense != null) "SenseVoice" else "等待精修",
                    )
                    val latest = TranscribeStore.loadTask(this, task.id) ?: return
                    TranscribeStore.saveTask(
                        this,
                        latest.copy(
                            completedDrafts = segments.size,
                            segments = segments.sortedBy { it.index },
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            } finally {
                runCatching { sense?.release() }
            }
        }
        val qwenDir = manager.qwen3Dir()
        if (qwenDir != null && !ctl.cancel.get()) {
            refineTaskWithQwen3(ctl, wavFile, chunks.sortedBy { it.index }, qwenDir)
        } else if (!ctl.cancel.get()) {
            TranscribeStore.loadTask(this, task.id)?.let {
                TranscribeStore.saveTask(this, it.copy(phase = TaskPhase.COMPLETED, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    /**
     * 云端路线的续跑：切法与文件导入一致，缺的段仍走云端（重试、落盘、回退、失败规则同文件导入），
     * 不调用 SenseVoice 补缺；全部补齐后标完成。
     */
    private suspend fun resumeCloudTask(
        ctl: JobControl,
        task: TranscribeTask,
        wavFile: File,
        chunks: List<AudioChunk>,
        segments: List<TranscribeSegment>,
        missing: List<AudioChunk>,
        totalSamples: Long,
    ) {
        val current = TranscribeStore.loadTask(this, task.id) ?: task
        val started = current.copy(
            durationMs = totalSamples * 1_000L / TranscribeStore.SAMPLE_RATE,
            phase = TaskPhase.DRAFTING,
            totalSegments = chunks.size,
            completedDrafts = segments.size,
            segments = segments.sortedBy { it.index },
            updatedAt = System.currentTimeMillis(),
        )
        TranscribeStore.saveTask(this, started)
        if (missing.isEmpty()) {
            if (refineCloudDraftsIfEnabled(ctl, started, wavFile)) return
            TranscribeStore.saveTask(
                this,
                started.copy(phase = TaskPhase.COMPLETED, updatedAt = System.currentTimeMillis()),
            )
            return
        }
        transcribeCloudChunks(ctl, started, wavFile, pending = missing.sortedBy { it.index }, done = segments.sortedBy { it.index })
    }

    /** 把已识别出的段落按各自时间区间还原成送 Qwen 精修的音频块，按段号升序。 */
    private fun segmentChunks(segments: List<TranscribeSegment>): List<AudioChunk> =
        segments.sortedBy { it.index }.map { AudioChunk(it.index, it.startMs * 16L, it.endMs * 16L) }

    /**
     * 云端初稿全部落盘后的可选收尾：任务开了「云端初稿再用本机精修」、本机有 Qwen3-ASR、未被取消且有段时，
     * 把全部段交给 Qwen 精修一遍（内部自己置 REFINING 再置 COMPLETED）并返回 true；否则返回 false，由调用方保持纯云端完成。
     */
    private suspend fun refineCloudDraftsIfEnabled(ctl: JobControl, task: TranscribeTask, wavFile: File): Boolean {
        if (!task.cloudRefine || ctl.cancel.get()) return false
        val qwenDir = AsrModelManager(this).qwen3Dir() ?: return false
        val chunks = segmentChunks(task.segments)
        if (chunks.isEmpty()) return false
        refineTaskWithQwen3(ctl, wavFile, chunks, qwenDir, totalSegmentCount = chunks.size)
        return true
    }

    /** 把 WAV 的 `[from, to)` 按与文件导入相同的停顿规则切块；块号从 [firstIndex] 起连续编号。 */
    private fun segmentWav(wavFile: File, from: Long, to: Long, firstIndex: Int): List<AudioChunk> {
        if (to - from < TranscribeStore.SAMPLE_RATE / 2) return emptyList()
        val segmenter = AudioFileDecoder.StreamingChunkSegmenter()
        var pos = from
        while (pos < to) {
            val end = minOf(to, pos + TranscribeStore.SAMPLE_RATE * 10L)
            segmenter.accept(TranscribeStore.readWavSlice(wavFile, pos, end))
            pos = end
        }
        return segmenter.finish(to - from).map {
            AudioChunk(firstIndex + it.index, from + it.startSample, from + it.endSample)
        }
    }

    private suspend fun runFileImport(ctl: JobControl, title: String, uri: Uri) {
        val recorded = TranscribeStore.loadTask(this, ctl.taskId)
        if (recorded?.routeKind == ROUTE_ONLINE) {
            runCloudFileImport(ctl, title, uri, recorded)
            return
        }
        runLocalFileImport(ctl, title, uri)
    }

    /** 本地路线的文件导入（`routeKind` 为 "local" 或旧任务空串）：先要本地模型，SenseVoice 出初稿、有 Qwen3 就精修。 */
    private suspend fun runLocalFileImport(ctl: JobControl, title: String, uri: Uri) {
        val taskId = ctl.taskId
        val manager = AsrModelManager(this)
        val senseDir = manager.senseVoiceDir()
        val qwenDir = manager.qwen3Dir()
        require(senseDir != null || qwenDir != null) {
            "请先在「语音转文本」中下载 SenseVoice 或 Qwen3-ASR 0.6B 模型"
        }

        val wavFile = TranscribeStore.audioFile(this, taskId)
        val decoded = AudioFileDecoder.decodeToWavAndChunk(
            context = this,
            uri = uri,
            targetWav = wavFile,
            isCancelled = { ctl.cancel.get() },
        )
        if (ctl.cancel.get()) return
        if (decoded.chunks.isEmpty() || decoded.totalSamples <= 0L) {
            completeWithoutVoice(taskId, title, wavFile, decoded.durationMs)
            return
        }

        val base = (TranscribeStore.loadTask(this, taskId) ?: TranscribeTask(
            id = taskId,
            title = title,
            sourceKind = "file",
            createdAt = System.currentTimeMillis(),
        )).copy(durationMs = decoded.durationMs)
        draftAndRefineLocal(ctl, base, wavFile, existing = emptyList(), chunks = decoded.chunks, senseDir = senseDir)
    }

    /** 云端路线的文件导入：不需要本地模型，逐段交给主进程的桥接服务识别。 */
    private suspend fun runCloudFileImport(ctl: JobControl, title: String, uri: Uri, task: TranscribeTask) {
        val taskId = ctl.taskId
        val wavFile = TranscribeStore.audioFile(this, taskId)
        val decoded = AudioFileDecoder.decodeToWavAndChunk(
            context = this,
            uri = uri,
            targetWav = wavFile,
            isCancelled = { ctl.cancel.get() },
        )
        if (ctl.cancel.get()) return
        if (decoded.chunks.isEmpty() || decoded.totalSamples <= 0L) {
            completeWithoutVoice(taskId, title, wavFile, decoded.durationMs)
            return
        }
        val started = task.copy(
            durationMs = decoded.durationMs,
            phase = TaskPhase.DRAFTING,
            totalSegments = decoded.chunks.size,
            completedDrafts = 0,
            audioFileName = wavFile.name,
            segments = emptyList(),
            updatedAt = System.currentTimeMillis(),
        )
        TranscribeStore.saveTask(this, started)
        transcribeCloudChunks(ctl, started, wavFile, pending = decoded.chunks, done = emptyList())
    }

    /** 音轨里没有有效人声：任务以「未在音轨中检测到有效人声」收尾，路线字段照原任务保留。 */
    private fun completeWithoutVoice(taskId: String, title: String, wavFile: File, durationMs: Long) {
        val prev = TranscribeStore.loadTask(this, taskId)
        val done = (prev ?: TranscribeTask(
            id = taskId,
            title = title,
            sourceKind = "file",
            createdAt = System.currentTimeMillis(),
        )).copy(
            durationMs = durationMs,
            phase = TaskPhase.COMPLETED,
            audioFileName = wavFile.name,
            errorMessage = "未在音轨中检测到有效人声",
        )
        TranscribeStore.saveTask(this, done)
    }

    /**
     * 本地流程：从 [existing]（已有段）之后给 [chunks] 出初稿（有 SenseVoice 就逐段识别，没有就先占位），
     * 再在下载了 Qwen3-ASR 0.6B 时逐段深度精修，否则直接标完成。
     */
    private suspend fun draftAndRefineLocal(
        ctl: JobControl,
        base: TranscribeTask,
        wavFile: File,
        existing: List<TranscribeSegment>,
        chunks: List<AudioChunk>,
        senseDir: File?,
    ) {
        val taskId = ctl.taskId
        val totalSegments = existing.size + chunks.size
        val segments = ArrayList<TranscribeSegment>(totalSegments).apply { addAll(existing) }
        var task = base.copy(
            phase = if (senseDir != null) TaskPhase.DRAFTING else TaskPhase.REFINING,
            totalSegments = totalSegments,
            audioFileName = wavFile.name,
            updatedAt = System.currentTimeMillis(),
        )
        TranscribeStore.saveTask(this, task)

        // 第一遍：SenseVoice 快速生成完整初稿（RTF ~0.04），跑完立刻释放，不与 Qwen3-ASR 同时占内存
        if (senseDir != null) {
            val senseRecognizer = createSenseVoice(senseDir)
            try {
                for (chunk in chunks) {
                    if (ctl.cancel.get()) return
                    val pcm = TranscribeStore.readWavSlice(wavFile, chunk.startSample, chunk.endSample)
                    val text = decodeSenseVoice(senseRecognizer, pcm)
                    segments += TranscribeSegment(
                        index = chunk.index,
                        startMs = chunk.startMs,
                        endMs = chunk.endMs,
                        text = text,
                        draftText = text,
                        stage = SegmentStage.DRAFT,
                        modelBadge = "SenseVoice",
                    )
                    task = TranscribeStore.saveTaskPreservingEdits(
                        this,
                        task.copy(
                            completedDrafts = segments.size,
                            segments = segments.toList(),
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            } finally {
                runCatching { senseRecognizer.release() }
            }
        } else {
            chunks.forEach { chunk ->
                segments += TranscribeSegment(
                    index = chunk.index,
                    startMs = chunk.startMs,
                    endMs = chunk.endMs,
                    text = "",
                    draftText = "",
                    stage = SegmentStage.DRAFT,
                    modelBadge = "等待精修",
                )
            }
            // 没有 SenseVoice 时也要先把占位段落盘，否则精修找不到段、整篇结果是空的。
            task = TranscribeStore.saveTaskPreservingEdits(
                this,
                task.copy(segments = segments.toList(), updatedAt = System.currentTimeMillis()),
            )
        }

        // 第二遍：Qwen3-ASR 0.6B INT8 逐块深度精修（若已下载）
        val latestQwenDir = AsrModelManager(this).qwen3Dir()
        if (latestQwenDir != null && !ctl.cancel.get()) {
            refineTaskWithQwen3(ctl, wavFile, chunks, latestQwenDir, totalSegmentCount = totalSegments)
        } else {
            if (ctl.cancel.get()) return
            val latest = TranscribeStore.loadTask(this, taskId) ?: return
            TranscribeStore.saveTask(
                this,
                latest.copy(
                    phase = TaskPhase.COMPLETED,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    /**
     * 云端路线逐段识别 [pending]：每段最多 3 次尝试（间隔 1 秒、3 秒），每次成功就落盘；
     * 取消时立即返回（进度已落盘，任务停在 DRAFTING 可续跑）；3 次都失败时走回退或标 FAILED；
     * 全部补齐后标完成；任务要求且有本机 Qwen3-ASR 时先对全部段做一遍本地精修。
     */
    private suspend fun transcribeCloudChunks(
        ctl: JobControl,
        task: TranscribeTask,
        wavFile: File,
        pending: List<AudioChunk>,
        done: List<TranscribeSegment>,
    ) {
        val taskId = task.id
        val segments = ArrayList<TranscribeSegment>(done.size + pending.size).apply { addAll(done) }
        val client = TranscribeCloudClient(this)
        try {
            for ((at, chunk) in pending.withIndex()) {
                if (ctl.cancel.get()) return
                var recognized: String? = null
                var lastError: String? = null
                for (attempt in 0 until CLOUD_MAX_ATTEMPTS) {
                    if (ctl.cancel.get()) return
                    val result = client.transcribe(task.providerId, wavFile, chunk)
                    if (ctl.cancel.get()) return
                    val text = result.getOrNull()
                    if (text != null) {
                        recognized = text
                        break
                    }
                    lastError = result.exceptionOrNull()?.message
                    if (attempt < CLOUD_MAX_ATTEMPTS - 1) {
                        delay(CLOUD_RETRY_DELAYS_MS[attempt])
                        if (ctl.cancel.get()) return
                    }
                }
                if (recognized == null) {
                    fallBackOrFail(ctl, task, wavFile, pending.drop(at), lastError)
                    return
                }
                segments += TranscribeSegment(
                    index = chunk.index,
                    startMs = chunk.startMs,
                    endMs = chunk.endMs,
                    text = recognized,
                    draftText = recognized,
                    stage = SegmentStage.DRAFT,
                    modelBadge = task.providerLabel,
                )
                val latest = TranscribeStore.loadTask(this, taskId) ?: return
                TranscribeStore.saveTaskPreservingEdits(
                    this,
                    latest.copy(
                        completedDrafts = segments.size,
                        segments = segments.toList(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        } finally {
            client.close()
        }
        if (ctl.cancel.get()) return
        val latest = TranscribeStore.loadTask(this, taskId) ?: return
        if (refineCloudDraftsIfEnabled(ctl, latest, wavFile)) return
        TranscribeStore.saveTask(
            this,
            latest.copy(phase = TaskPhase.COMPLETED, updatedAt = System.currentTimeMillis()),
        )
    }

    /**
     * 云端这段 3 次都没成：允许回退且本地有文件导入可用的模型时，从当前段起改走本地把剩余段跑完；
     * 否则标 FAILED 并保留已识别出的段。
     */
    private suspend fun fallBackOrFail(
        ctl: JobControl,
        task: TranscribeTask,
        wavFile: File,
        remaining: List<AudioChunk>,
        reason: String?,
    ) {
        val manager = AsrModelManager(this)
        val senseDir = manager.senseVoiceDir()
        val qwenDir = manager.qwen3Dir()
        val latest = TranscribeStore.loadTask(this, task.id) ?: task
        if (task.allowLocalFallback && (senseDir != null || qwenDir != null)) {
            val switched = latest.copy(
                routeKind = ROUTE_LOCAL,
                fallbackFrom = task.providerLabel,
                providerId = "",
                providerLabel = "",
                allowLocalFallback = false,
                errorMessage = null,
                updatedAt = System.currentTimeMillis(),
            )
            TranscribeStore.saveTask(this, switched)
            draftAndRefineLocal(ctl, switched, wavFile, existing = latest.segments, chunks = remaining, senseDir = senseDir)
            return
        }
        TranscribeStore.saveTask(
            this,
            latest.copy(
                phase = TaskPhase.FAILED,
                errorMessage = "「${task.providerLabel}」云端识别失败：${reason?.takeIf { it.isNotBlank() } ?: "未知原因"}",
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun runLiveRecording(ctl: JobControl, title: String) {
        val taskId = ctl.taskId
        if (TranscribeStore.loadTask(this, taskId)?.routeKind == ROUTE_ONLINE) {
            runCloudLiveRecording(ctl, title)
            return
        }
        val manager = AsrModelManager(this)
        val paraDir = manager.paraformerDir()
        val senseDir = manager.senseVoiceDir()
        val qwenDir = manager.qwen3Dir()
        require(paraDir != null || senseDir != null || qwenDir != null) {
            "请先下载本地语音模型（Paraformer / SenseVoice / Qwen3-ASR）"
        }

        val wavFile = TranscribeStore.audioFile(this, taskId)
        var waitTicks = 0
        while (!wavFile.isFile && !ctl.stopRecording.get() && !ctl.cancel.get() && waitTicks < 50) {
            delay(40L)
            waitTicks++
        }
        require(wavFile.isFile) { "录音文件未创建，请检查麦克风权限" }

        val online = paraDir?.let(::createParaformer)
        val sense = senseDir?.let(::createSenseVoice)
        val secondGate = SecondPassGate.forContext(this)
        val recordedChunks = ArrayList<AudioChunk>()
        val committedSegments = ArrayList<TranscribeSegment>()
        var totalReadSamples = 0L
        val recordedSamples = AtomicLong(0L)
        // 内存够的设备上，边录边精修已出初稿的段：会议结束时只剩最后一小截要等。
        // 没有预览/初稿模型时（只装了 Qwen3）录下来的是空文本占位段，交给停止后的串行精修，不启边录边精修。
        val liveRefiner = if (qwenDir != null && (paraDir != null || senseDir != null) && liveRefineAllowed()) {
            LiveRefiner(qwenDir, wavFile, committedSegments, recordedSamples)
        } else null

        try {
            RandomAccessFile(wavFile, "r").use { raf ->
                var fileByteOffset = 44L // 跳过 44 字节 WAV 文件头
                var onlineStream = online?.createStream()
                val utteranceSamples = FloatBufferList()
                var utteranceStartSample = 0L
                var silenceFrames = 0
                var speechSeenInUtterance = false
                var lastPartialSaveAt = 0L
                val byteBuf = ByteArray(3200) // 100 ms = 1600 samples * 2 bytes

                fun commitCurrentUtterance(endSample: Long) {
                    val rawSamples = utteranceSamples.toFloatArray()
                    val curStream = onlineStream
                    val streamingText = if (online != null && curStream != null) {
                        runCatching {
                            curStream.setOption("is_final", "1")
                            curStream.inputFinished()
                            while (online.isReady(curStream)) online.decode(curStream)
                            online.getResult(curStream).text.trim()
                        }.getOrDefault("")
                    } else ""
                    runCatching { curStream?.release() }
                    onlineStream = online?.createStream()

                    val stage2Text = if (sense != null && rawSamples.size >= 2_400) {
                        val sv = decodeSenseVoice(sense, rawSamples)
                        if (streamingText.isNotBlank() && sv.isNotBlank()) {
                            secondGate.merge(streamingText, sv)
                        } else sv.ifBlank { streamingText }
                    } else streamingText

                    // 只有 Qwen3 时录下来的是空文本占位段，交给停止后的串行精修；其它组合空白不建段。
                    val placeholderOnly = stage2Text.isBlank() && online == null && sense == null && qwenDir != null
                    if (stage2Text.isNotBlank() || placeholderOnly) synchronized(committedSegments) {
                        val idx = committedSegments.size
                        val text = if (stage2Text.isNotBlank()) stage2Text else ""
                        recordedChunks += AudioChunk(idx, utteranceStartSample, endSample)
                        committedSegments += TranscribeSegment(
                            index = idx,
                            startMs = utteranceStartSample * 1_000L / TranscribeStore.SAMPLE_RATE,
                            endMs = endSample * 1_000L / TranscribeStore.SAMPLE_RATE,
                            text = text,
                            draftText = text,
                            stage = SegmentStage.DRAFT,
                            modelBadge = when {
                                text.isEmpty() -> "等待精修"
                                sense != null -> "SenseVoice"
                                else -> "Paraformer"
                            },
                        )
                    }
                    utteranceSamples.clear()
                    utteranceStartSample = endSample
                    silenceFrames = 0
                    speechSeenInUtterance = false
                }

                while (!ctl.cancel.get() && currentCoroutineContext().isActive) {
                    val availBytes = (raf.length() - fileByteOffset).toInt()
                    val evenBytes = (availBytes.coerceAtMost(byteBuf.size) / 2) * 2
                    if (evenBytes <= 0) {
                        if (ctl.stopRecording.get()) break
                        delay(45L)
                        continue
                    }
                    raf.seek(fileByteOffset)
                    val readBytes = raf.read(byteBuf, 0, evenBytes)
                    if (readBytes <= 1) {
                        if (ctl.stopRecording.get()) break
                        delay(45L)
                        continue
                    }
                    val actualEven = (readBytes / 2) * 2
                    fileByteOffset += actualEven
                    val sampleCount = actualEven / 2
                    totalReadSamples += sampleCount
                    recordedSamples.set(totalReadSamples)
                    val bb = ByteBuffer.wrap(byteBuf, 0, actualEven).order(ByteOrder.LITTLE_ENDIAN)
                    val floats = FloatArray(sampleCount) { bb.short / 32768f }
                    utteranceSamples.add(floats)

                    var sumSq = 0.0
                    for (v in floats) sumSq += v * v
                    val rms = sqrt(sumSq / sampleCount).toFloat()
                    if (rms > 0.010f) {
                        speechSeenInUtterance = true
                        silenceFrames = 0
                    } else if (speechSeenInUtterance) {
                        silenceFrames++
                    }

                    var livePreview = ""
                    val activeStream = onlineStream
                    if (online != null && activeStream != null) {
                        activeStream.acceptWaveform(floats, TranscribeStore.SAMPLE_RATE)
                        while (online.isReady(activeStream)) online.decode(activeStream)
                        livePreview = online.getResult(activeStream).text.trim()
                    }

                    val now = System.currentTimeMillis()
                    val uttLen = totalReadSamples - utteranceStartSample
                    val shouldFinalizeUtterance =
                        (speechSeenInUtterance && silenceFrames >= 8 && uttLen >= TranscribeStore.SAMPLE_RATE * 2L) ||
                            uttLen >= TranscribeStore.SAMPLE_RATE * 18L

                    if (shouldFinalizeUtterance) {
                        commitCurrentUtterance(totalReadSamples)
                        saveLiveSnapshot(taskId, title, wavFile.name, totalReadSamples, committedSegments, null)
                        lastPartialSaveAt = now
                    } else if (now - lastPartialSaveAt >= 260L) {
                        val previewSeg = if (livePreview.isNotBlank()) {
                            TranscribeSegment(
                                index = committedSegments.size,
                                startMs = utteranceStartSample * 1_000L / TranscribeStore.SAMPLE_RATE,
                                endMs = totalReadSamples * 1_000L / TranscribeStore.SAMPLE_RATE,
                                text = livePreview,
                                draftText = livePreview,
                                stage = SegmentStage.STREAMING,
                                modelBadge = "Paraformer",
                            )
                        } else null
                        saveLiveSnapshot(taskId, title, wavFile.name, totalReadSamples, committedSegments, previewSeg)
                        lastPartialSaveAt = now
                    }
                }

                if (ctl.cancel.get()) return
                if ((speechSeenInUtterance || utteranceSamples.size >= 4_000) && utteranceSamples.size > 1_600) {
                    commitCurrentUtterance(totalReadSamples)
                }
                runCatching { onlineStream?.release() }
                // 录音中正在精修的那个窗口跑完、结果写进段落，再落盘；剩下的交给下面的第三阶段。
                liveRefiner?.finish()
                saveLiveSnapshot(
                    taskId = taskId,
                    title = title,
                    audioFileName = wavFile.name,
                    totalSamples = totalReadSamples,
                    committed = committedSegments,
                    preview = null,
                    phase = if (manager.qwen3Dir() != null && recordedChunks.isNotEmpty()) TaskPhase.REFINING else TaskPhase.COMPLETED,
                )
            }
        } finally {
            liveRefiner?.abort()
            runCatching { online?.release() }
            runCatching { sense?.release() }
        }

        // 第三阶段：录音停止并释放流式/初稿模型后，用 Qwen3-ASR 0.6B 串行深度精修各段
        val latestQwenDir = manager.qwen3Dir()
        if (latestQwenDir != null && recordedChunks.isNotEmpty() && !ctl.cancel.get()) {
            refineTaskWithQwen3(ctl, wavFile, recordedChunks, latestQwenDir)
        }
    }

    /**
     * 云端路线的现场录音：边录边按停顿分段，每段先落一个空文本占位段并落盘，再交给后台协程经主进程桥接服务
     * 按段串行识别，不加载任何本地模型。识别成功就回填文本；某段 3 次都失败就中止后续识别（队列里剩下的保持占位），
     * 录音本身继续。停止录音后按是否残留空文本占位段收尾：全部识别完则标完成；残留时只有 `allowLocalFallback`
     * 为真且本地有可用模型才回退本地补齐，否则标失败并保留已识别出的段。
     */
    private suspend fun runCloudLiveRecording(ctl: JobControl, title: String) {
        val taskId = ctl.taskId
        val task = TranscribeStore.loadTask(this, taskId) ?: return
        val wavFile = TranscribeStore.audioFile(this, taskId)
        var waitTicks = 0
        while (!wavFile.isFile && !ctl.stopRecording.get() && !ctl.cancel.get() && waitTicks < 50) {
            delay(40L)
            waitTicks++
        }
        require(wavFile.isFile) { "录音文件未创建，请检查麦克风权限" }

        val recordedChunks = ArrayList<AudioChunk>()
        val committedSegments = ArrayList<TranscribeSegment>()
        val pendingChunks = Channel<AudioChunk>(Channel.UNLIMITED)
        val cloudAborted = AtomicBoolean(false)
        val cloudFailure = AtomicReference<String?>(null)
        var totalReadSamples = 0L

        fun recognizedCount(): Int = synchronized(committedSegments) {
            committedSegments.count { it.text.isNotBlank() }
        }

        fun saveSnapshot() {
            saveLiveSnapshot(
                taskId = taskId,
                title = title,
                audioFileName = wavFile.name,
                totalSamples = totalReadSamples,
                committed = committedSegments,
                preview = null,
                completedDraftCount = recognizedCount(),
            )
        }

        coroutineScope {
            val recognizer = launch {
                val client = TranscribeCloudClient(this@TranscribeEngineService)
                try {
                    for (chunk in pendingChunks) {
                        if (cloudAborted.get() || ctl.cancel.get()) break
                        var recognized: String? = null
                        var lastError: String? = null
                        for (attempt in 0 until CLOUD_MAX_ATTEMPTS) {
                            if (ctl.cancel.get()) return@launch
                            val result = client.transcribe(task.providerId, wavFile, chunk)
                            if (ctl.cancel.get()) return@launch
                            val text = result.getOrNull()
                            if (text != null) {
                                recognized = text
                                break
                            }
                            lastError = result.exceptionOrNull()?.message
                            if (attempt < CLOUD_MAX_ATTEMPTS - 1 &&
                                waitCloudRetry(ctl, CLOUD_RETRY_DELAYS_MS[attempt])
                            ) {
                                return@launch
                            }
                        }
                        if (recognized == null) {
                            cloudFailure.set(lastError)
                            cloudAborted.set(true)
                            break
                        }
                        synchronized(committedSegments) {
                            val at = committedSegments.indexOfFirst { it.index == chunk.index }
                            if (at >= 0 && committedSegments[at].stage != SegmentStage.EDITED) {
                                committedSegments[at] = TranscribeSegment(
                                    index = chunk.index,
                                    startMs = chunk.startMs,
                                    endMs = chunk.endMs,
                                    text = recognized,
                                    draftText = recognized,
                                    stage = SegmentStage.DRAFT,
                                    modelBadge = task.providerLabel,
                                )
                            }
                        }
                    }
                } finally {
                    client.close()
                }
            }

            try {
                RandomAccessFile(wavFile, "r").use { raf ->
                    var fileByteOffset = 44L // 跳过 44 字节 WAV 文件头
                    val utteranceSamples = FloatBufferList()
                    var utteranceStartSample = 0L
                    var silenceFrames = 0
                    var speechSeenInUtterance = false
                    var lastPartialSaveAt = 0L
                    val byteBuf = ByteArray(3200) // 100 ms = 1600 samples * 2 bytes

                    fun commitUtterance(endSample: Long) {
                        val chunk = synchronized(committedSegments) {
                            val idx = committedSegments.size
                            val audio = AudioChunk(idx, utteranceStartSample, endSample)
                            recordedChunks += audio
                            committedSegments += TranscribeSegment(
                                index = idx,
                                startMs = utteranceStartSample * 1_000L / TranscribeStore.SAMPLE_RATE,
                                endMs = endSample * 1_000L / TranscribeStore.SAMPLE_RATE,
                                text = "",
                                draftText = "",
                                stage = SegmentStage.DRAFT,
                                modelBadge = task.providerLabel,
                            )
                            audio
                        }
                        saveSnapshot()
                        pendingChunks.trySend(chunk)
                    }

                    while (!ctl.cancel.get() && currentCoroutineContext().isActive) {
                        val availBytes = (raf.length() - fileByteOffset).toInt()
                        val evenBytes = (availBytes.coerceAtMost(byteBuf.size) / 2) * 2
                        if (evenBytes <= 0) {
                            if (ctl.stopRecording.get()) break
                            delay(45L)
                            continue
                        }
                        raf.seek(fileByteOffset)
                        val readBytes = raf.read(byteBuf, 0, evenBytes)
                        if (readBytes <= 1) {
                            if (ctl.stopRecording.get()) break
                            delay(45L)
                            continue
                        }
                        val actualEven = (readBytes / 2) * 2
                        fileByteOffset += actualEven
                        val sampleCount = actualEven / 2
                        totalReadSamples += sampleCount
                        val bb = ByteBuffer.wrap(byteBuf, 0, actualEven).order(ByteOrder.LITTLE_ENDIAN)
                        val floats = FloatArray(sampleCount) { bb.short / 32768f }
                        utteranceSamples.add(floats)

                        var sumSq = 0.0
                        for (v in floats) sumSq += v * v
                        val rms = sqrt(sumSq / sampleCount).toFloat()
                        if (rms > 0.010f) {
                            speechSeenInUtterance = true
                            silenceFrames = 0
                        } else if (speechSeenInUtterance) {
                            silenceFrames++
                        }

                        val now = System.currentTimeMillis()
                        val uttLen = totalReadSamples - utteranceStartSample
                        val shouldFinalizeUtterance =
                            (speechSeenInUtterance && silenceFrames >= 8 && uttLen >= TranscribeStore.SAMPLE_RATE * 2L) ||
                                uttLen >= TranscribeStore.SAMPLE_RATE * 18L

                        if (shouldFinalizeUtterance) {
                            commitUtterance(totalReadSamples)
                            lastPartialSaveAt = now
                        } else if (now - lastPartialSaveAt >= 260L) {
                            saveSnapshot()
                            lastPartialSaveAt = now
                        }
                    }

                    if (!ctl.cancel.get() &&
                        (speechSeenInUtterance || utteranceSamples.size >= 4_000) && utteranceSamples.size > 1_600
                    ) {
                        commitUtterance(totalReadSamples)
                    }
                }
            } finally {
                pendingChunks.close()
            }

            if (ctl.cancel.get()) return@coroutineScope
            // 等后台把已提交的段识别完（期间取消标记由识别循环逐段检查）
            recognizer.join()
            if (ctl.cancel.get()) return@coroutineScope

            // 识别结果回填在内存里，先落盘再看磁盘上的最新任务
            saveSnapshot()
            val latest = TranscribeStore.loadTask(this@TranscribeEngineService, taskId) ?: return@coroutineScope
            val placeholders = latest.segments.filter { it.text.isBlank() }
            if (placeholders.isEmpty()) {
                if (refineCloudDraftsIfEnabled(ctl, latest, wavFile)) return@coroutineScope
                TranscribeStore.saveTask(
                    this@TranscribeEngineService,
                    latest.copy(
                        phase = TaskPhase.COMPLETED,
                        completedDrafts = latest.segments.size,
                        totalSegments = latest.segments.size,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                return@coroutineScope
            }

            val manager = AsrModelManager(this@TranscribeEngineService)
            val senseDir = manager.senseVoiceDir()
            val qwenDir = manager.qwen3Dir()
            if (task.allowLocalFallback && (senseDir != null || qwenDir != null)) {
                val switched = latest.copy(
                    routeKind = ROUTE_LOCAL,
                    fallbackFrom = task.providerLabel,
                    providerId = "",
                    providerLabel = "",
                    allowLocalFallback = false,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis(),
                )
                TranscribeStore.saveTask(this@TranscribeEngineService, switched)
                val chunks = placeholders.sortedBy { it.index }.map {
                    AudioChunk(it.index, it.startMs * 16L, it.endMs * 16L)
                }
                draftAndRefineLocal(
                    ctl,
                    switched,
                    wavFile,
                    existing = latest.segments.filter { it.text.isNotBlank() },
                    chunks = chunks,
                    senseDir = senseDir,
                )
                return@coroutineScope
            }
            val reason = cloudFailure.get()?.takeIf { it.isNotBlank() } ?: "未知原因"
            TranscribeStore.saveTask(
                this@TranscribeEngineService,
                latest.copy(
                    phase = TaskPhase.FAILED,
                    errorMessage = "「${task.providerLabel}」云端识别失败：$reason",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    /** 云端重试前等待 [ms]，期间每 50 ms 看一眼取消标记；返回 true 表示已取消。 */
    private suspend fun waitCloudRetry(ctl: JobControl, ms: Long): Boolean {
        var remaining = ms
        while (remaining > 0L) {
            if (ctl.cancel.get()) return true
            val step = minOf(remaining, 50L)
            delay(step)
            remaining -= step
        }
        return ctl.cancel.get()
    }

    private fun saveLiveSnapshot(
        taskId: String,
        title: String,
        audioFileName: String,
        totalSamples: Long,
        committed: List<TranscribeSegment>,
        preview: TranscribeSegment?,
        phase: TaskPhase = TaskPhase.RECORDING,
        /** 已出初稿的段数；不传时按 [committed] 的段数（本地流程），云端传已识别出文字的段数。 */
        completedDraftCount: Int? = null,
    ) {
        val prev = TranscribeStore.loadTask(this, taskId)
        val committedNow = synchronized(committed) { committed.toList() }
        val mergedSegments = buildList {
            committedNow.forEach { seg ->
                val edited = prev?.segments?.firstOrNull { it.index == seg.index && it.stage == SegmentStage.EDITED }
                add(edited ?: seg)
            }
            if (preview != null) add(preview)
        }
        TranscribeStore.saveTaskPreservingEdits(
            this,
            TranscribeTask(
                id = taskId,
                title = prev?.title ?: title,
                sourceKind = "record",
                createdAt = prev?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                durationMs = totalSamples * 1_000L / TranscribeStore.SAMPLE_RATE,
                phase = phase,
                completedDrafts = completedDraftCount ?: committedNow.size,
                refinedCount = committedNow.count { it.stage == SegmentStage.REFINED },
                totalSegments = mergedSegments.size,
                audioFileName = audioFileName,
                segments = mergedSegments,
                routeKind = prev?.routeKind.orEmpty(),
                providerId = prev?.providerId.orEmpty(),
                providerLabel = prev?.providerLabel.orEmpty(),
                allowLocalFallback = prev?.allowLocalFallback ?: false,
                fallbackFrom = prev?.fallbackFrom.orEmpty(),
                cloudRefine = prev?.cloudRefine ?: false,
            ),
        )
    }

    /** 边录边精修只在内存够的设备上开：录音时流式、初稿和 Qwen 三个模型同时在内存里（Qwen 约 1 GB）。 */
    private fun liveRefineAllowed(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        if (am.isLowRamDevice) return false
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return info.totalMem >= LIVE_REFINE_MIN_RAM
    }

    /** 机身已经很热（SEVERE 及以上）时暂停精修，凉下来再继续，录音本身不受影响。 */
    private fun tooHotForRefine(): Boolean {
        if (!AndroidPlatform.thermalStatus) return false
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }

    /**
     * 录音进行中，在后台把已出初稿（SenseVoice）的段按窗口送 Qwen 精修，结果直接改写 [segments] 里的段，
     * 由录音循环随下一次快照落盘。积压不到 12 秒、且最早那段刚录完不久时先等一等，凑够上下文再送。
     */
    private inner class LiveRefiner(
        private val qwenDir: File,
        private val wavFile: File,
        private val segments: ArrayList<TranscribeSegment>,
        private val recordedSamples: AtomicLong,
    ) {
        private val finishing = AtomicBoolean(false)
        private val job: Job = scope.launch { run() }

        private suspend fun run() {
            val gate = ThirdPassGate.forContext(this@TranscribeEngineService)
            val hotwords = SherpaQwen3Recognizer.defaultHotwords(this@TranscribeEngineService)
            var qwen: SherpaQwen3Recognizer? = null
            try {
                while (currentCoroutineContext().isActive && !finishing.get()) {
                    if (TranscribeArbiter.keyboardBusy.value || tooHotForRefine()) {
                        qwen?.close()
                        qwen = null
                        delay(2_000L)
                        continue
                    }
                    val window = pickWindow()
                    if (window.isEmpty()) {
                        delay(500L)
                        continue
                    }
                    val q = qwen ?: SherpaQwen3Recognizer(qwenDir, hotwords = hotwords, numThreads = LIVE_QWEN_THREADS)
                        .also { qwen = it }
                    val rate = TranscribeStore.SAMPLE_RATE.toLong()
                    val chunks = window.map { AudioChunk(it.index, it.startMs * rate / 1_000L, it.endMs * rate / 1_000L) }
                    val decisions = refineWindow(q, gate, wavFile, chunks, window.map { it.text })
                    synchronized(segments) {
                        window.forEachIndexed { k, seg ->
                            val at = segments.indexOfFirst { it.index == seg.index }
                            if (at >= 0 && segments[at].stage == SegmentStage.DRAFT) segments[at] = applyDecision(segments[at], decisions[k])
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                FileLogger.e("TranscribeEngine", "录音中精修失败，留给录音结束后再精修", e)
            } finally {
                runCatching { qwen?.close() }
            }
        }

        private fun pickWindow(): List<TranscribeSegment> {
            val pending = synchronized(segments) {
                segments.dropWhile { it.stage != SegmentStage.DRAFT }.takeWhile { it.stage == SegmentStage.DRAFT }
            }
            if (pending.isEmpty()) return emptyList()
            val window = RefineWindows.group(pending, { it.endMs - it.startMs }).first()
            val windowMs = window.sumOf { it.endMs - it.startMs }
            val nowMs = recordedSamples.get() * 1_000L / TranscribeStore.SAMPLE_RATE
            val waitedMs = nowMs - window.first().endMs
            return if (windowMs >= LIVE_MIN_WINDOW_MS || window.size < pending.size || waitedMs >= LIVE_MAX_WAIT_MS) window else emptyList()
        }

        /** 录音停了：手上这个窗口跑完、写回再返回，不再接新的（剩下的交给录音结束后的精修）。 */
        suspend fun finish() {
            finishing.set(true)
            job.join()
        }

        suspend fun abort() {
            finishing.set(true)
            job.cancelAndJoin()
        }
    }

    private suspend fun refineTaskWithQwen3(
        ctl: JobControl,
        wavFile: File,
        chunks: List<AudioChunk>,
        qwenDir: File,
        /** 任务的总段数：云端中途回退时只精修剩下的段，总段数仍是整篇的。 */
        totalSegmentCount: Int = chunks.size,
    ) {
        val gate = ThirdPassGate.forContext(this)
        val hotwords = SherpaQwen3Recognizer.defaultHotwords(this)
        val taskId = ctl.taskId
        var qwen: SherpaQwen3Recognizer? = null
        var refinedDone = 0

        try {
            val initial = TranscribeStore.loadTask(this, taskId) ?: return
            TranscribeStore.saveTask(
                this,
                initial.copy(
                    phase = TaskPhase.REFINING,
                    totalSegments = totalSegmentCount,
                    updatedAt = System.currentTimeMillis(),
                ),
            )

            var pos = 0
            while (pos < chunks.size) {
                if (ctl.cancel.get()) return

                // 若键盘听写正忙，立即释放 838 MB 的 Qwen3-ASR 权重并挂起等待
                if (TranscribeArbiter.keyboardBusy.value) {
                    qwen?.close()
                    qwen = null
                    TranscribeStore.loadTask(this, taskId)?.let { cur ->
                        TranscribeStore.saveTask(
                            this,
                            cur.copy(phase = TaskPhase.PAUSED_BY_KEYBOARD, updatedAt = System.currentTimeMillis()),
                        )
                    }
                    TranscribeArbiter.awaitKeyboardIdle()
                    if (ctl.cancel.get()) return
                    TranscribeStore.loadTask(this, taskId)?.let { cur ->
                        TranscribeStore.saveTask(
                            this,
                            cur.copy(phase = TaskPhase.REFINING, updatedAt = System.currentTimeMillis()),
                        )
                    }
                }

                val currentTask = TranscribeStore.loadTask(this, taskId) ?: return
                val byIndex = currentTask.segments.associateBy { it.index }
                // 用户改过的段不动；续跑时（或录音中已经精修过的）段也不重跑。
                fun done(c: AudioChunk) = byIndex[c.index]?.stage.let { it == SegmentStage.EDITED || it == SegmentStage.REFINED }
                while (pos < chunks.size && done(chunks[pos])) {
                    refinedDone++
                    pos++
                }
                if (pos >= chunks.size) break
                // 相邻几段未精修的合成一个不超过 20 秒的窗口，一次送 Qwen。
                val window = ArrayList<AudioChunk>()
                var windowMs = 0L
                while (pos < chunks.size && !done(chunks[pos])) {
                    val c = chunks[pos]
                    val d = c.endMs - c.startMs
                    if (window.isNotEmpty() && windowMs + d > RefineWindows.MAX_WINDOW_MS) break
                    window += c
                    windowMs += d
                    pos++
                }

                val activeQwen = qwen ?: SherpaQwen3Recognizer(qwenDir, hotwords = hotwords, numThreads = QWEN_THREADS)
                    .also { qwen = it }
                val decisions = refineWindow(activeQwen, gate, wavFile, window, window.map { byIndex[it.index]?.text.orEmpty() })
                refinedDone += window.size

                // 重新读取最新磁盘状态，绝不覆盖精修期间用户刚刚手改过的段落
                val latestTask = TranscribeStore.loadTask(this, taskId) ?: return
                val updatedSegments = latestTask.segments.map { seg ->
                    val k = window.indexOfFirst { it.index == seg.index }
                    if (k >= 0 && seg.stage != SegmentStage.EDITED) applyDecision(seg, decisions[k]) else seg
                }
                TranscribeStore.saveTask(
                    this,
                    latestTask.copy(
                        phase = TaskPhase.REFINING,
                        refinedCount = refinedDone,
                        totalSegments = totalSegmentCount,
                        segments = updatedSegments,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }

            val doneTask = TranscribeStore.loadTask(this, taskId) ?: return
            TranscribeStore.saveTask(
                this,
                doneTask.copy(
                    phase = TaskPhase.COMPLETED,
                    refinedCount = refinedDone,
                    totalSegments = totalSegmentCount,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        } finally {
            runCatching { qwen?.close() }
        }
    }

    /**
     * 一个窗口（相邻几段）送 Qwen 一次，结果按各段初稿切回去，各段分别过把关器。
     * 某段被把关器拒收时，它两边的段也退回初稿：切分只靠对齐，拒收段的字可能被划到了邻段，避免同一句话出现两遍。
     */
    private fun refineWindow(
        qwen: SherpaQwen3Recognizer,
        gate: ThirdPassGate,
        wavFile: File,
        window: List<AudioChunk>,
        drafts: List<String>,
    ): List<ThirdPassGate.Decision> {
        // 这一窗说的语言（按整窗的字看）查调度表：表里没选千问（日语实测千问比 SenseVoice 差、还会编词；没测过的语言）
        // 就留初稿，不送千问（speech-arch-1214）。
        val language = SpeechPlanner.spoken("auto", SpeechPlanner.languageOf(drafts))
        if (!AsrModelManager(this).refinesWith("qwen3", SpeechScenario.FILE, language))
            return drafts.map { ThirdPassGate.Decision(it.trim(), upgraded = false, rejectReason = PLAN_KEEPS_DRAFT) }
        val gap = FloatArray((TranscribeStore.SAMPLE_RATE * RefineWindows.GAP_MS / 1_000L).toInt())
        val parts = window.map { TranscribeStore.readWavSlice(wavFile, it.startSample, it.endSample) }
        val pcm = if (parts.size == 1) parts[0] else {
            val out = FloatArray(parts.sumOf { it.size } + gap.size * (parts.size - 1))
            var at = 0
            parts.forEachIndexed { i, p ->
                if (i > 0) at += gap.size
                p.copyInto(out, at)
                at += p.size
            }
            out
        }
        val raw = qwen.decode(pcm) // decode 已截掉结束符并清理
        val pieces = RefineWindows.splitByDrafts(drafts, raw)
        val decisions = drafts.indices.map { gate.refine(drafts[it], pieces[it]) }.toMutableList()
        val rejected = decisions.indices.filter { i ->
            decisions[i].rejectReason == "empty" || decisions[i].rejectReason == "repetition" || decisions[i].rejectReason == "truncated"
        }
        if (decisions.size > 1) {
            for (i in rejected) {
                for (j in listOf(i - 1, i + 1)) {
                    if (j in decisions.indices && decisions[j].upgraded) {
                        decisions[j] = ThirdPassGate.Decision(drafts[j].trim(), upgraded = false, rejectReason = "neighbor_rejected")
                    }
                }
            }
        }
        return decisions
    }

    private fun applyDecision(seg: TranscribeSegment, decision: ThirdPassGate.Decision): TranscribeSegment =
        seg.copy(
            text = decision.text,
            stage = SegmentStage.REFINED,
            modelBadge = when {
                decision.upgraded -> "Qwen3-ASR 0.6B"
                decision.rejectReason == PLAN_KEEPS_DRAFT -> seg.modelBadge
                else -> "SenseVoice+Qwen3校验"
            },
        )

    private fun createSenseVoice(dir: File): OfflineRecognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(
                    model = File(dir, "model.int8.onnx").absolutePath,
                    language = "auto",
                    useInverseTextNormalization = true,
                ),
                tokens = File(dir, "tokens.txt").absolutePath,
                numThreads = 2,
            ),
        ),
    )

    private fun decodeSenseVoice(recognizer: OfflineRecognizer, samples: FloatArray): String {
        if (samples.isEmpty()) return ""
        val padded = if (samples.size < 4_000) samples.copyOf(4_000) else samples
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(padded, TranscribeStore.SAMPLE_RATE)
            recognizer.decode(stream)
            val r = recognizer.getResult(stream)
            cleanSenseVoiceText(r.text, r.lang, keepMarks = true).trim()
        } finally {
            stream.release()
        }
    }

    private fun createParaformer(dir: File): OnlineRecognizer = OnlineRecognizer(
        config = OnlineRecognizerConfig(
            modelConfig = OnlineModelConfig(
                paraformer = OnlineParaformerModelConfig(
                    encoder = File(dir, "encoder.int8.onnx").absolutePath,
                    decoder = File(dir, "decoder.int8.onnx").absolutePath,
                ),
                tokens = File(dir, "tokens.txt").absolutePath,
                numThreads = 1,
            ),
            enableEndpoint = false,
        ),
    )

    private class FloatBufferList {
        private var buf = FloatArray(TranscribeStore.SAMPLE_RATE * 4)
        var size = 0
            private set

        fun add(chunk: FloatArray) {
            if (size + chunk.size > buf.size) {
                var nextCap = buf.size * 2
                while (nextCap < size + chunk.size) nextCap *= 2
                buf = buf.copyOf(nextCap)
            }
            System.arraycopy(chunk, 0, buf, size, chunk.size)
            size += chunk.size
        }

        fun toFloatArray(): FloatArray = buf.copyOf(size)

        fun clear() {
            size = 0
        }
    }

    override fun onDestroy() {
        active?.let { it.cancel.set(true); it.stopRecording.set(true) }
        TranscribeMicRecorder.stop(null)
        notificationTicker?.cancel()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * 开工前在主进程按当前设置解析录音转文字的识别路线，写进任务记录；
 * `:asr` 进程里的引擎只读任务记录里的路线，不自己读识别方式偏好。
 */
internal fun resolveTranscribeRoute(context: Context): ResolvedSpeechRoute =
    SpeechRouteResolver.resolveTranscribe(
        context,
        SettingsPreferences.getTranscribeRouteMode(context),
        SettingsPreferences.getTranscribeCloudProviderId(context),
    )
