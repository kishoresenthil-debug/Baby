package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.SecureVoiceCipher
import com.example.data.VoiceProfileRepository
import com.example.data.VoiceSampleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

data class VerificationResult(
    val isVerified: Boolean,
    val confidence: Float, // 0..1 calibrated score
    val rawCosine: Float,
    val pitchDeltaHz: Float,
    val spoofWarning: String?,
    val reason: String
)

class SpeakerVerificationEngine(
    private val context: Context,
    private val repository: VoiceProfileRepository
) {
    companion object {
        private const val TAG = "SpeakerVerification"
        val ENROLLMENT_PROMPTS = listOf(
            "Hey Baby, I am your owner. Always listen to my voice.",
            "Okay Baby, enakku YouTube open pannu.",
            "Hey Baby, screen la enna irukku nu sollu.",
            "Hey Babes, settings ku po and brightness increase pannu.",
            "Baby, என்னுடைய குரலை மட்டும் புரிந்துகொள்."
        )
    }

    private val _liveAmplitude = MutableStateFlow(0f)
    val liveAmplitude: StateFlow<Float> = _liveAmplitude.asStateFlow()

    private val _isRecordingSample = MutableStateFlow(false)
    val isRecordingSample: StateFlow<Boolean> = _isRecordingSample.asStateFlow()

    @Volatile
    private var stopCaptureFlag = false

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun stopCapture() {
        stopCaptureFlag = true
    }

    @SuppressLint("MissingPermission")
    suspend fun recordAudioSamples(durationMs: Long): ShortArray? = withContext(Dispatchers.IO) {
        if (!hasMicPermission()) {
            Log.w(TAG, "RECORD_AUDIO permission missing")
            return@withContext null
        }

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
            Log.e(TAG, "Failed to create AudioRecord", e)
            return@withContext null
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext null
        }

        val targetSamples = ((sampleRate * durationMs) / 1000L).toInt()
        val output = ShortArray(targetSamples)
        val chunk = ShortArray(minBuf / 2)
        var collected = 0
        stopCaptureFlag = false
        _isRecordingSample.value = true

        try {
            recorder.startRecording()
            while (collected < targetSamples && !stopCaptureFlag) {
                val read = recorder.read(chunk, 0, minOf(chunk.size, targetSamples - collected))
                if (read > 0) {
                    System.arraycopy(chunk, 0, output, collected, read)
                    collected += read
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = chunk[i] / 32768.0
                        sumSq += v * v
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    _liveAmplitude.value = (rms * 5.0f).coerceIn(0f, 1f)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error capturing audio", e)
            return@withContext null
        } finally {
            _liveAmplitude.value = 0f
            _isRecordingSample.value = false
            try {
                recorder.stop()
            } catch (_: Exception) {}
            recorder.release()
        }

        return@withContext if (collected >= AudioFeatureExtractor.SAMPLE_RATE / 2) {
            output.copyOf(collected)
        } else {
            null
        }
    }

    suspend fun enrollSampleFromPcm(phrase: String, pcm: ShortArray): Result<VoiceSampleEntity> =
        withContext(Dispatchers.IO) {
            val profile = AudioFeatureExtractor.extract(pcm)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Voice was too quiet or short. Speak clearly for 2–4 seconds.")
                )

            if (profile.voicedFrameCount < 10) {
                return@withContext Result.failure(
                    IllegalArgumentException("Not enough clear speech detected. Move closer to the mic.")
                )
            }

            if (profile.clippingRatio > 0.08f) {
                return@withContext Result.failure(
                    IllegalArgumentException("Audio clipped (too loud). Hold the phone slightly farther away.")
                )
            }

            return@withContext try {
                val encrypted = SecureVoiceCipher.encryptFloatVector(profile.embedding)
                val entity = VoiceSampleEntity(
                    phrase = phrase,
                    encryptedFeatureBlob = encrypted,
                    pitchMeanHz = profile.pitchMeanHz,
                    energyMean = profile.energyMean,
                    zeroCrossingMean = profile.zeroCrossingMean,
                    spectralCentroidMean = profile.spectralCentroidMean,
                    spectralFlatnessMean = profile.spectralFlatnessMean,
                    durationMs = profile.durationMs
                )
                val id = repository.add(entity)
                Result.success(entity.copy(id = id))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to store encrypted voice sample", e)
                Result.failure(e)
            }
        }

    suspend fun verifySpeaker(
        pcm: ShortArray,
        threshold: Float,
        antiSpoofingEnabled: Boolean
    ): VerificationResult = withContext(Dispatchers.IO) {
        val enrolledSamples = repository.getAll()
        if (enrolledSamples.isEmpty()) {
            return@withContext VerificationResult(
                isVerified = false,
                confidence = 0f,
                rawCosine = 0f,
                pitchDeltaHz = 0f,
                spoofWarning = null,
                reason = "No voice profile enrolled yet. Complete Voice Enrollment first."
            )
        }

        val candidate = AudioFeatureExtractor.extract(pcm)
            ?: return@withContext VerificationResult(
                isVerified = false,
                confidence = 0f,
                rawCosine = 0f,
                pitchDeltaHz = 0f,
                spoofWarning = null,
                reason = "Could not extract clear speech features. Try speaking louder."
            )

        var spoofWarning: String? = null
        if (antiSpoofingEnabled) {
            when {
                candidate.clippingRatio > 0.12f ->
                    spoofWarning = "Heavy distortion/clipping detected (possible speaker playback)."
                candidate.spectralFlatnessMean > 0.42f ->
                    spoofWarning = "Unusually flat acoustic spectrum (possible recorded replay or noise)."
                candidate.voicedFrameCount < 8 ->
                    spoofWarning = "Utterance too brief for reliable liveness check."
            }
        }

        val vectors = enrolledSamples.mapNotNull { sample ->
            try {
                SecureVoiceCipher.decryptFloatVector(sample.encryptedFeatureBlob)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to decrypt voice sample ${sample.id}", e)
                null
            }
        }

        if (vectors.isEmpty()) {
            return@withContext VerificationResult(
                isVerified = false,
                confidence = 0f,
                rawCosine = 0f,
                pitchDeltaHz = 0f,
                spoofWarning = spoofWarning,
                reason = "Stored voice profile could not be decrypted. Please re-enroll."
            )
        }

        val centroid = AudioFeatureExtractor.computeCentroid(vectors)
        val centroidSim = AudioFeatureExtractor.cosineSimilarity(candidate.embedding, centroid)
        val bestSampleSim = vectors.maxOf { AudioFeatureExtractor.cosineSimilarity(candidate.embedding, it) }
        val blendedCosine = (centroidSim * 0.65f + bestSampleSim * 0.35f).coerceIn(0f, 1f)

        val enrolledPitches = enrolledSamples.map { it.pitchMeanHz }.filter { it > 0f }
        val avgOwnerPitch = if (enrolledPitches.isNotEmpty()) enrolledPitches.average().toFloat() else 0f
        val pitchDelta = if (avgOwnerPitch > 0f && candidate.pitchMeanHz > 0f) {
            abs(candidate.pitchMeanHz - avgOwnerPitch)
        } else 0f

        // Penalize large pitch mismatch (e.g., different speaker gender/age range)
        val pitchPenalty = when {
            avgOwnerPitch <= 0f || candidate.pitchMeanHz <= 0f -> 0f
            pitchDelta <= 35f -> 0f
            pitchDelta <= 65f -> (pitchDelta - 35f) / 300f
            else -> 0.16f
        }

        val spoofPenalty = if (spoofWarning != null && antiSpoofingEnabled) 0.15f else 0f
        val calibrated = (blendedCosine - pitchPenalty - spoofPenalty).coerceIn(0f, 1f)
        val verified = calibrated >= threshold && (spoofWarning == null || !antiSpoofingEnabled)

        val reason = when {
            verified -> "Owner voice matched (${(calibrated * 100).toInt()}% confidence)."
            spoofWarning != null && antiSpoofingEnabled -> "Anti-spoof check flagged: $spoofWarning"
            else -> "Speaker rejected (${(calibrated * 100).toInt()}% vs ${(threshold * 100).toInt()}% threshold). Use PIN fallback if this is you."
        }

        VerificationResult(
            isVerified = verified,
            confidence = calibrated,
            rawCosine = blendedCosine,
            pitchDeltaHz = pitchDelta,
            spoofWarning = spoofWarning,
            reason = reason
        )
    }

    suspend fun clearAllSamples() = repository.clearAll()
}
