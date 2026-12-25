package com.example.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class AcousticProfile(
    val embedding: FloatArray,
    val pitchMeanHz: Float,
    val energyMean: Float,
    val zeroCrossingMean: Float,
    val spectralCentroidMean: Float,
    val spectralFlatnessMean: Float,
    val voicedFrameCount: Int,
    val totalFrameCount: Int,
    val clippingRatio: Float,
    val durationMs: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AcousticProfile) return false
        return embedding.contentEquals(other.embedding) && durationMs == other.durationMs
    }

    override fun hashCode(): Int = embedding.contentHashCode() * 31 + durationMs.hashCode()
}

/**
 * Real on-device acoustic feature extractor computing MFCC + pitch + spectral
 * characteristics from 16kHz 16-bit mono PCM audio without external cloud calls.
 *
 * NOTE: Lightweight MFCC + pitch cosine matching is practical for personal device
 * verification with low power cost, but is NOT 100% biometric-grade. Pair with
 * confidence thresholds, anti-spoofing heuristics, and PIN fallback.
 */
object AudioFeatureExtractor {
    const val SAMPLE_RATE = 16000
    private const val FRAME_SIZE = 512
    private const val HOP_SIZE = 256
    private const val NUM_MEL_FILTERS = 26
    private const val NUM_MFCC = 13

    private val hammingWindow = FloatArray(FRAME_SIZE) { n ->
        (0.54 - 0.46 * cos(2.0 * PI * n / (FRAME_SIZE - 1))).toFloat()
    }

    private val melFilterBank: Array<FloatArray> by lazy { buildMelFilterBank() }

    private fun hzToMel(hz: Double): Double = 2595.0 * kotlin.math.log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    private fun buildMelFilterBank(): Array<FloatArray> {
        val lowMel = hzToMel(60.0)
        val highMel = hzToMel((SAMPLE_RATE / 2).toDouble())
        val melPoints = DoubleArray(NUM_MEL_FILTERS + 2) { i ->
            lowMel + (highMel - lowMel) * i / (NUM_MEL_FILTERS + 1)
        }
        val bins = IntArray(NUM_MEL_FILTERS + 2) { i ->
            val hz = melToHz(melPoints[i])
            ((FRAME_SIZE + 1) * hz / SAMPLE_RATE).toInt().coerceIn(0, FRAME_SIZE / 2)
        }

        return Array(NUM_MEL_FILTERS) { m ->
            val filter = FloatArray(FRAME_SIZE / 2 + 1)
            val left = bins[m]
            val center = bins[m + 1]
            val right = bins[m + 2]
            if (center > left) {
                for (k in left until center) {
                    filter[k] = (k - left).toFloat() / (center - left).toFloat()
                }
            }
            if (right > center) {
                for (k in center..right) {
                    filter[k] = (right - k).toFloat() / (right - center).toFloat()
                }
            }
            filter
        }
    }

    fun extract(pcmSamples: ShortArray): AcousticProfile? {
        if (pcmSamples.size < FRAME_SIZE * 4) return null

        val durationMs = (pcmSamples.size * 1000L) / SAMPLE_RATE
        var clippedCount = 0
        val floats = FloatArray(pcmSamples.size) { i ->
            val s = pcmSamples[i]
            if (abs(s.toInt()) >= 32600) clippedCount++
            s / 32768f
        }
        val clippingRatio = clippedCount.toFloat() / pcmSamples.size.toFloat()

        // Pre-emphasis filter to boost vocal formants
        val emphasized = FloatArray(floats.size)
        emphasized[0] = floats[0]
        for (i in 1 until floats.size) {
            emphasized[i] = floats[i] - 0.97f * floats[i - 1]
        }

        val frameEnergies = mutableListOf<Float>()
        val framesStart = mutableListOf<Int>()
        var pos = 0
        while (pos + FRAME_SIZE <= emphasized.size) {
            var sumSq = 0f
            for (i in 0 until FRAME_SIZE) {
                val v = floats[pos + i]
                sumSq += v * v
            }
            frameEnergies.add(sqrt(sumSq / FRAME_SIZE))
            framesStart.add(pos)
            pos += HOP_SIZE
        }
        if (frameEnergies.isEmpty()) return null

        val maxEnergy = frameEnergies.maxOrNull() ?: 0f
        if (maxEnergy < 0.015f) return null // Too quiet / silence

        val energyThreshold = maxOf(0.012f, maxEnergy * 0.18f)

        val mfccFrames = mutableListOf<FloatArray>()
        val pitchValues = mutableListOf<Float>()
        val zcrValues = mutableListOf<Float>()
        val centroidValues = mutableListOf<Float>()
        val flatnessValues = mutableListOf<Float>()
        val energyValues = mutableListOf<Float>()

        val real = DoubleArray(FRAME_SIZE)
        val imag = DoubleArray(FRAME_SIZE)
        val power = DoubleArray(FRAME_SIZE / 2 + 1)

        for (idx in framesStart.indices) {
            val energy = frameEnergies[idx]
            if (energy < energyThreshold) continue

            val start = framesStart[idx]
            energyValues.add(energy)

            // Zero-crossing rate
            var crossings = 0
            for (i in 1 until FRAME_SIZE) {
                val prev = floats[start + i - 1]
                val curr = floats[start + i]
                if ((prev >= 0f && curr < 0f) || (prev < 0f && curr >= 0f)) crossings++
            }
            zcrValues.add(crossings.toFloat() / FRAME_SIZE)

            // Window & FFT
            for (i in 0 until FRAME_SIZE) {
                real[i] = (emphasized[start + i] * hammingWindow[i]).toDouble()
                imag[i] = 0.0
            }
            fft(real, imag)

            var weightedFreqSum = 0.0
            var magSum = 1e-12
            var logPowerSum = 0.0
            var linearPowerSum = 1e-12
            for (k in 0..FRAME_SIZE / 2) {
                val p = real[k] * real[k] + imag[k] * imag[k]
                power[k] = p
                val mag = sqrt(p)
                val freq = k.toDouble() * SAMPLE_RATE / FRAME_SIZE
                weightedFreqSum += freq * mag
                magSum += mag
                logPowerSum += ln(p + 1e-10)
                linearPowerSum += p + 1e-10
            }
            centroidValues.add((weightedFreqSum / magSum).toFloat())
            val geoMean = exp(logPowerSum / (FRAME_SIZE / 2 + 1))
            val arithMean = linearPowerSum / (FRAME_SIZE / 2 + 1)
            flatnessValues.add((geoMean / arithMean).toFloat().coerceIn(0f, 1f))

            // Mel filterbank energies -> log -> DCT-II -> MFCC
            val logMel = DoubleArray(NUM_MEL_FILTERS)
            for (m in 0 until NUM_MEL_FILTERS) {
                val filter = melFilterBank[m]
                var acc = 1e-10
                for (k in filter.indices) {
                    if (filter[k] > 0f) acc += filter[k] * power[k]
                }
                logMel[m] = ln(acc)
            }
            val mfcc = FloatArray(NUM_MFCC)
            for (c in 0 until NUM_MFCC) {
                var sum = 0.0
                for (m in 0 until NUM_MEL_FILTERS) {
                    sum += logMel[m] * cos(PI * c * (m + 0.5) / NUM_MEL_FILTERS)
                }
                mfcc[c] = sum.toFloat()
            }
            mfccFrames.add(mfcc)

            // Pitch estimation via autocorrelation (65Hz .. 400Hz)
            val pitch = estimatePitchHz(floats, start)
            if (pitch in 65f..400f) pitchValues.add(pitch)
        }

        if (mfccFrames.size < 6) return null

        val mfccMean = FloatArray(NUM_MFCC)
        val mfccStd = FloatArray(NUM_MFCC)
        for (frame in mfccFrames) {
            for (c in 0 until NUM_MFCC) mfccMean[c] += frame[c]
        }
        for (c in 0 until NUM_MFCC) mfccMean[c] /= mfccFrames.size
        for (frame in mfccFrames) {
            for (c in 0 until NUM_MFCC) {
                val diff = frame[c] - mfccMean[c]
                mfccStd[c] += diff * diff
            }
        }
        for (c in 0 until NUM_MFCC) mfccStd[c] = sqrt(mfccStd[c] / mfccFrames.size)

        val pitchMean = if (pitchValues.isNotEmpty()) pitchValues.average().toFloat() else 0f
        val pitchStd = if (pitchValues.size > 1) {
            sqrt(pitchValues.sumOf { ((it - pitchMean) * (it - pitchMean)).toDouble() } / pitchValues.size).toFloat()
        } else 0f
        val energyMean = energyValues.average().toFloat()
        val zcrMean = zcrValues.average().toFloat()
        val centroidMean = centroidValues.average().toFloat()
        val flatnessMean = flatnessValues.average().toFloat()

        // Build 31-dim normalized embedding vector (excluding raw c0 energy offset in weighting)
        val rawVec = FloatArray(NUM_MFCC * 2 + 5)
        for (c in 0 until NUM_MFCC) {
            rawVec[c] = if (c == 0) mfccMean[c] * 0.15f else mfccMean[c]
            rawVec[NUM_MFCC + c] = mfccStd[c] * 0.65f
        }
        rawVec[NUM_MFCC * 2] = (pitchMean / 100f) * 1.3f
        rawVec[NUM_MFCC * 2 + 1] = (pitchStd / 100f) * 0.6f
        rawVec[NUM_MFCC * 2 + 2] = (centroidMean / 1500f) * 0.9f
        rawVec[NUM_MFCC * 2 + 3] = zcrMean * 6.0f
        rawVec[NUM_MFCC * 2 + 4] = flatnessMean * 2.0f

        val normalized = l2Normalize(rawVec)
        return AcousticProfile(
            embedding = normalized,
            pitchMeanHz = pitchMean,
            energyMean = energyMean,
            zeroCrossingMean = zcrMean,
            spectralCentroidMean = centroidMean,
            spectralFlatnessMean = flatnessMean,
            voicedFrameCount = mfccFrames.size,
            totalFrameCount = frameEnergies.size,
            clippingRatio = clippingRatio,
            durationMs = durationMs
        )
    }

    private fun estimatePitchHz(samples: FloatArray, start: Int): Float {
        val minLag = SAMPLE_RATE / 400 // 40
        val maxLag = SAMPLE_RATE / 65  // 246
        if (start + FRAME_SIZE > samples.size || maxLag >= FRAME_SIZE / 2) return 0f

        var bestLag = 0
        var bestCorr = 0f
        var energy0 = 0f
        for (i in 0 until FRAME_SIZE - maxLag) {
            val v = samples[start + i]
            energy0 += v * v
        }
        if (energy0 < 1e-4f) return 0f

        for (lag in minLag..maxLag) {
            var corr = 0f
            for (i in 0 until FRAME_SIZE - maxLag) {
                corr += samples[start + i] * samples[start + i + lag]
            }
            val norm = corr / energy0
            if (norm > bestCorr) {
                bestCorr = norm
                bestLag = lag
            }
        }
        return if (bestCorr > 0.38f && bestLag > 0) SAMPLE_RATE.toFloat() / bestLag else 0f
    }

    fun l2Normalize(v: FloatArray): FloatArray {
        var sumSq = 0.0
        for (x in v) sumSq += x * x
        val norm = sqrt(sumSq).toFloat().coerceAtLeast(1e-6f)
        return FloatArray(v.size) { v[it] / norm }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = (sqrt(normA) * sqrt(normB)).coerceAtLeast(1e-9)
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    fun computeCentroid(vectors: List<FloatArray>): FloatArray {
        if (vectors.isEmpty()) return FloatArray(0)
        val dim = vectors.first().size
        val sum = FloatArray(dim)
        for (vec in vectors) {
            if (vec.size == dim) {
                for (i in 0 until dim) sum[i] += vec[i]
            }
        }
        return l2Normalize(sum)
    }

    /**
     * In-place iterative radix-2 Cooley-Tukey FFT. Length must be a power of 2.
     */
    private fun fft(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wLenR = cos(angle)
            val wLenI = sin(angle)
            var i = 0
            while (i < n) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until len / 2) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + len / 2] * wR - imag[i + k + len / 2] * wI
                    val vI = real[i + k + len / 2] * wI + imag[i + k + len / 2] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + len / 2] = uR - vR
                    imag[i + k + len / 2] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
