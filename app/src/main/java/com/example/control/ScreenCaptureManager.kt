package com.example.control

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager

/**
 * Handles explicit, user-approved one-shot screen capture via MediaProjection.
 * Runs inside [ScreenCaptureService] with foregroundServiceType="mediaProjection"
 * to satisfy Android 14+ (API 34+) security requirements.
 */
class ScreenCaptureManager(private val context: Context) {
    private val projectionManager: MediaProjectionManager? =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager

    fun createCaptureConsentIntent(): Intent? = projectionManager?.createScreenCaptureIntent()

    suspend fun captureSingleFrame(resultCode: Int, data: Intent): Bitmap? {
        return try {
            val deferred = ScreenCaptureService.startOneShotCapture(context, resultCode, data)
            deferred.await()
        } catch (_: Exception) {
            null
        }
    }
}
