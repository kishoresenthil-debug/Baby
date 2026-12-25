package com.example.control

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import kotlinx.coroutines.CompletableDeferred

/**
 * Short-lived foreground service with type mediaProjection required by Android 14+
 * before calling MediaProjectionManager.getMediaProjection().
 * Captures exactly one approved frame and immediately stops itself.
 */
class ScreenCaptureService : Service() {
    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val CHANNEL_ID = "baby_screen_capture_channel"
        private const val NOTIFICATION_ID = 4110
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "result_data"

        @Volatile
        private var pendingResult: CompletableDeferred<Bitmap?>? = null

        fun startOneShotCapture(
            context: Context,
            resultCode: Int,
            data: Intent
        ): CompletableDeferred<Bitmap?> {
            pendingResult?.cancel()
            val deferred = CompletableDeferred<Bitmap?>()
            pendingResult = deferred
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
            return deferred
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var completed = false
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var mediaProjection: MediaProjection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        completed = false
        val notification = buildNotification()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enter mediaProjection foreground state", e)
            finishWith(null)
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_DATA)
        }

        if (data == null) {
            Log.w(TAG, "Missing MediaProjection consent Intent data")
            finishWith(null)
            return START_NOT_STICKY
        }

        captureSingleFrameInsideForegroundService(resultCode, data)
        return START_NOT_STICKY
    }

    private fun captureSingleFrameInsideForegroundService(resultCode: Int, data: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (manager == null) {
            finishWith(null)
            return
        }

        val projection = try {
            manager.getMediaProjection(resultCode, data)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to obtain MediaProjection inside foreground service", e)
            finishWith(null)
            return
        }

        if (projection == null) {
            finishWith(null)
            return
        }
        mediaProjection = projection

        val dm: DisplayManager? = getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display?.getRealMetrics(metrics)
        val width = (metrics.widthPixels / 2).coerceIn(360, 720)
        val height = (metrics.heightPixels / 2).coerceIn(640, 1280)
        val density = metrics.densityDpi.coerceAtLeast(160)

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                if (!completed) {
                    finishWith(null)
                }
            }
        }, mainHandler)

        reader.setOnImageAvailableListener({ r ->
            if (completed) return@setOnImageAvailableListener
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val bitmap = try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val padded = Bitmap.createBitmap(
                    width + rowPadding / pixelStride,
                    height,
                    Bitmap.Config.ARGB_8888
                )
                padded.copyPixelsFromBuffer(buffer)
                Bitmap.createBitmap(padded, 0, 0, width, height)
            } catch (e: Exception) {
                Log.e(TAG, "Failed converting captured frame", e)
                null
            } finally {
                image.close()
            }
            finishWith(bitmap)
        }, mainHandler)

        try {
            virtualDisplay = projection.createVirtualDisplay(
                "BABY_ScreenCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed creating VirtualDisplay", e)
            finishWith(null)
            return
        }

        mainHandler.postDelayed({
            if (!completed) {
                Log.w(TAG, "One-shot screen capture timed out")
                finishWith(null)
            }
        }, 4000L)
    }

    private fun finishWith(bitmap: Bitmap?) {
        if (completed) return
        completed = true
        cleanupProjection()
        pendingResult?.complete(bitmap)
        pendingResult = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanupProjection() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Exception) {}
        imageReader = null
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null
    }

    override fun onDestroy() {
        cleanupProjection()
        if (!completed) {
            pendingResult?.complete(null)
            pendingResult = null
        }
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_screen_capture),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_screen_capture_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notif_screen_capture_title))
            .setContentText(getString(R.string.notif_screen_capture_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
}
