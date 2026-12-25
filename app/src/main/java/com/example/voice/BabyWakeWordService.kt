package com.example.voice

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

object WakeWordEventBus {
    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _ambientLevel = MutableStateFlow(0f)
    val ambientLevel: StateFlow<Float> = _ambientLevel.asStateFlow()

    private val _vadTriggers = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val vadTriggers: SharedFlow<Long> = _vadTriggers.asSharedFlow()

    private val _stopSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val stopSignals: SharedFlow<Unit> = _stopSignals.asSharedFlow()

    internal fun setServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    internal fun setAmbientLevel(level: Float) {
        _ambientLevel.value = level
    }

    internal fun emitVadTrigger() {
        _vadTriggers.tryEmit(System.currentTimeMillis())
    }

    fun emitStopSignal() {
        _stopSignals.tryEmit(Unit)
    }
}

/**
 * Android-compliant low-power foreground service for background acoustic standby.
 *
 * IMPORTANT ARCHITECTURE TRANSPARENCY:
 * - Zero cloud/Gemini audio streaming occurs during standby.
 * - Uses a lightweight AudioRecord RMS energy/VAD gate on a background thread.
 * - Full speech recognition & speaker verification are triggered ONLY after speech
 *   energy exceeds the adaptive noise floor (cooldown gated), respecting battery
 *   and Android foreground microphone indicators.
 * - A custom trained neural wake-word model (.tflite / Porcupine) is NOT bundled;
 *   this service combines low-power VAD gating with on-device phrase confirmation.
 */
class BabyWakeWordService : Service() {
    companion object {
        private const val TAG = "BabyWakeWordService"
        private const val CHANNEL_ID = "baby_wake_word_channel"
        private const val NOTIFICATION_ID = 4109
        const val ACTION_START = "com.example.action.START_WAKE_WORD"
        const val ACTION_STOP = "com.example.action.STOP_WAKE_WORD"

        fun start(context: Context) {
            val intent = Intent(context, BabyWakeWordService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BabyWakeWordService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            WakeWordEventBus.emitStopSignal()
            stopSelf()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Log.w(TAG, "Cannot start wake-word service without RECORD_AUDIO permission")
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        WakeWordEventBus.setServiceRunning(true)
        startLowPowerVadLoop()
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startLowPowerVadLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            val sampleRate = AudioFeatureExtractor.SAMPLE_RATE
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            } catch (e: Exception) {
                Log.e(TAG, "Unable to open AudioRecord for standby VAD", e)
                stopSelf()
                return@launch
            }

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                stopSelf()
                return@launch
            }

            val buffer = ShortArray(minBuf / 2)
            var noiseFloor = 0.02f
            var consecutiveHits = 0
            var lastTriggerAt = 0L

            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val v = buffer[i] / 32768.0
                            sumSq += v * v
                        }
                        val rms = sqrt(sumSq / read).toFloat()
                        WakeWordEventBus.setAmbientLevel((rms * 4.5f).coerceIn(0f, 1f))

                        // Adaptive noise floor tracking during quiet windows
                        if (rms < noiseFloor * 1.4f) {
                            noiseFloor = (noiseFloor * 0.96f + rms * 0.04f).coerceIn(0.01f, 0.12f)
                        }

                        val threshold = maxOf(0.085f, noiseFloor * 3.1f)
                        val now = System.currentTimeMillis()
                        if (rms > threshold) {
                            consecutiveHits++
                            if (consecutiveHits >= 3 && now - lastTriggerAt > 4500L) {
                                lastTriggerAt = now
                                consecutiveHits = 0
                                Log.d(TAG, "Low-power VAD speech burst detected (rms=$rms)")
                                WakeWordEventBus.emitVadTrigger()
                            }
                        } else {
                            consecutiveHits = (consecutiveHits - 1).coerceAtLeast(0)
                        }
                    }
                    // Duty-cycled sleep for low CPU and battery draw
                    delay(80L)
                }
            } catch (e: Exception) {
                Log.e(TAG, "VAD monitor stopped with error", e)
            } finally {
                WakeWordEventBus.setAmbientLevel(0f)
                try {
                    recorder.stop()
                } catch (_: Exception) {}
                recorder.release()
            }
        }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        WakeWordEventBus.setServiceRunning(false)
        WakeWordEventBus.setAmbientLevel(0f)
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_wake_word),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_wake_word_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BabyWakeWordService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notif_wake_word_title))
            .setContentText(getString(R.string.notif_wake_word_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.notif_action_stop),
                stopIntent
            )
            .build()
    }
}
