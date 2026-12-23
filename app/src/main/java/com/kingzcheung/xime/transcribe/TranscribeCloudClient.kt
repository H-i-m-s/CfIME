package com.kingzcheung.xime.transcribe

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.kingzcheung.xime.service.ITranscribeCloudBridge
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * `:asr` 转写进程这一侧的云端转写客户端：绑定主进程的 [TranscribeCloudBridgeService]，
 * 把一段 WAV 交给它按当前在线语音识别。
 *
 * 同一个实例供一个任务串行调用；服务进程断开时重新绑定并重试一次，任何失败都落成 [Result.failure]，不抛到调用方。
 */
class TranscribeCloudClient(context: Context) {

    companion object {
        private const val TAG = "TranscribeCloudClient"
        private const val CONNECT_TIMEOUT_MS = 5_000L
        private const val REASON_NOT_CONNECTED = "云端转写服务没起来"
        private const val REASON_UNKNOWN = "云端转写失败"
    }

    private val context = context.applicationContext
    private val lock = Any()

    @Volatile
    private var service: ITranscribeCloudBridge? = null

    @Volatile
    private var connection: Binding? = null

    private inner class Binding : ServiceConnection {
        val ready = CountDownLatch(1)

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (connection !== this) return
            service = ITranscribeCloudBridge.Stub.asInterface(binder)
            ready.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (connection === this) service = null
        }

        override fun onBindingDied(name: ComponentName) {
            if (connection === this) service = null
            ready.countDown()
        }

        override fun onNullBinding(name: ComponentName) {
            if (connection === this) service = null
            ready.countDown()
        }
    }

    suspend fun transcribe(providerId: String, wavFile: File, chunk: AudioChunk): Result<String> = withContext(Dispatchers.IO) {
        val path = wavFile.absolutePath
        val first = ensureBound() ?: return@withContext Result.failure(IllegalStateException(REASON_NOT_CONNECTED))
        try {
            Result.success(first.transcribeSegment(providerId, path, chunk.startSample, chunk.endSample).trim())
        } catch (e: DeadObjectException) {
            // 主进程那边断了：重新绑定再试一次。
            FileLogger.w(TAG, "cloud bridge died, rebinding: ${e.message}")
            invalidate()
            val rebound = ensureBound() ?: return@withContext Result.failure(IllegalStateException(REASON_NOT_CONNECTED))
            try {
                Result.success(rebound.transcribeSegment(providerId, path, chunk.startSample, chunk.endSample).trim())
            } catch (e: Exception) {
                asFailure(e)
            }
        } catch (e: RemoteException) {
            invalidate()
            asFailure(e)
        } catch (e: Exception) {
            asFailure(e)
        }
    }

    /** 解绑服务。 */
    fun close() = invalidate()

    private fun ensureBound(): ITranscribeCloudBridge? {
        service?.let { return it }
        val binding = synchronized(lock) {
            service?.let { return it }
            connection?.let { stale ->
                connection = null
                runCatching { context.unbindService(stale) }
            }
            val fresh = Binding()
            connection = fresh
            val bound = runCatching {
                context.bindService(
                    Intent(context, TranscribeCloudBridgeService::class.java),
                    fresh,
                    Context.BIND_AUTO_CREATE,
                )
            }.getOrDefault(false)
            if (bound) fresh else {
                connection = null
                null
            }
        } ?: return null
        val connected = try {
            binding.ready.await(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!connected) {
            invalidate()
            return null
        }
        return service
    }

    private fun invalidate() {
        val old: Binding?
        synchronized(lock) {
            old = connection
            connection = null
            service = null
        }
        if (old != null) runCatching { context.unbindService(old) }
    }

    private fun asFailure(e: Throwable): Result<String> = Result.failure(
        if (e is IllegalStateException && !e.message.isNullOrBlank()) e
        else IllegalStateException(e.message?.takeIf { it.isNotBlank() } ?: REASON_UNKNOWN, e),
    )
}
