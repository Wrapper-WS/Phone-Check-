package com.example.diagnostic

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

data class GeneratedBeepAudio(
    val sampleRateHz: Int,
    val beepCount: Int,
    val frequenciesHz: List<Double>,
    val pcmSamples: ShortArray,
    val totalDurationMs: Long,
    val verifiedBeepCount: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GeneratedBeepAudio) return false
        return sampleRateHz == other.sampleRateHz &&
            beepCount == other.beepCount &&
            frequenciesHz == other.frequenciesHz &&
            pcmSamples.contentEquals(other.pcmSamples) &&
            totalDurationMs == other.totalDurationMs &&
            verifiedBeepCount == other.verifiedBeepCount
    }

    override fun hashCode(): Int {
        var result = sampleRateHz
        result = 31 * result + beepCount
        result = 31 * result + frequenciesHz.hashCode()
        result = 31 * result + pcmSamples.contentHashCode()
        result = 31 * result + totalDurationMs.hashCode()
        result = 31 * result + verifiedBeepCount
        return result
    }
}

data class GeneratedVibrationPattern(
    val buzzCount: Int,
    val timingsMs: LongArray,
    val amplitudes: IntArray,
    val totalDurationMs: Long,
    val verifiedBuzzCount: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GeneratedVibrationPattern) return false
        return buzzCount == other.buzzCount &&
            timingsMs.contentEquals(other.timingsMs) &&
            amplitudes.contentEquals(other.amplitudes) &&
            totalDurationMs == other.totalDurationMs &&
            verifiedBuzzCount == other.verifiedBuzzCount
    }

    override fun hashCode(): Int {
        var result = buzzCount
        result = 31 * result + timingsMs.contentHashCode()
        result = 31 * result + amplitudes.contentHashCode()
        result = 31 * result + totalDurationMs.hashCode()
        result = 31 * result + verifiedBuzzCount
        return result
    }
}

data class CountChallenge(
    val roundId: Int,
    val targetCount: Int,
)

enum class CountAnswerResolution {
    IGNORE_STALE,
    PASS,
    RETRY_WITH_NEW_COUNT,
    FAIL,
}

object TestPatternGenerator {
    const val SAMPLE_RATE_HZ = 44100
    const val BEEP_START_SILENCE_MS = 400
    const val BEEP_DURATION_MS = 350
    const val BEEP_GAP_MS = 450
    const val BEEP_END_SILENCE_MS = 300
    const val BEEP_FADE_MS = 5
    const val BEEP_BASE_FREQ_HZ = 600.0
    const val BEEP_FREQ_STEP_HZ = 150.0

    const val VIBRATION_START_WAIT_MS = 400L
    const val VIBRATION_BUZZ_MS = 350L
    const val VIBRATION_GAP_MS = 600L
    const val VIBRATION_MAX_AMPLITUDE = 255

    fun pickCount(minInclusive: Int, maxInclusive: Int, exclude: Int? = null): Int {
        val candidates = (minInclusive..maxInclusive).filter { it != exclude }
        val pool = if (candidates.isNotEmpty()) candidates else (minInclusive..maxInclusive).toList()
        return pool[Random.nextInt(pool.size)]
    }

    fun evaluateAnswer(
        submittedRoundId: Int,
        activeRoundId: Int,
        chosenNumber: Int?,
        targetCount: Int,
        wrongAnswersSoFar: Int,
    ): CountAnswerResolution {
        if (submittedRoundId != activeRoundId) {
            return CountAnswerResolution.IGNORE_STALE
        }
        if (chosenNumber == null) {
            return CountAnswerResolution.FAIL
        }
        if (chosenNumber == targetCount) {
            return CountAnswerResolution.PASS
        }
        return if (wrongAnswersSoFar >= 1) {
            CountAnswerResolution.FAIL
        } else {
            CountAnswerResolution.RETRY_WITH_NEW_COUNT
        }
    }

    fun generateBeepPcm(
        beepCount: Int,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
    ): GeneratedBeepAudio {
        require(beepCount in 1..6) { "beepCount must be between 1 and 6, was $beepCount" }

        val startSilenceSamples = (sampleRateHz * BEEP_START_SILENCE_MS) / 1000
        val beepSamples = (sampleRateHz * BEEP_DURATION_MS) / 1000
        val gapSamples = (sampleRateHz * BEEP_GAP_MS) / 1000
        val endSilenceSamples = (sampleRateHz * BEEP_END_SILENCE_MS) / 1000
        val fadeSamples = ((sampleRateHz * BEEP_FADE_MS) / 1000).coerceAtLeast(1)

        val totalSamples = startSilenceSamples +
            beepCount * beepSamples +
            (beepCount - 1) * gapSamples +
            endSilenceSamples

        val pcm = ShortArray(totalSamples)
        val amplitude = 0.65 * Short.MAX_VALUE
        val frequencies = List(beepCount) { index ->
            BEEP_BASE_FREQ_HZ + index * BEEP_FREQ_STEP_HZ
        }

        var offset = startSilenceSamples
        for (b in 0 until beepCount) {
            val freq = frequencies[b]
            for (i in 0 until beepSamples) {
                val env = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples.toDouble()
                    i >= beepSamples - fadeSamples -> (beepSamples - 1 - i).toDouble() / fadeSamples.toDouble()
                    else -> 1.0
                }.coerceIn(0.0, 1.0)
                val sample = sin(2.0 * PI * freq * i / sampleRateHz) * amplitude * env
                pcm[offset + i] = sample
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            offset += beepSamples
            if (b < beepCount - 1) {
                offset += gapSamples
            }
        }

        val verifiedCount = countNonSilentBeepSegments(
            pcm = pcm,
            sampleRateHz = sampleRateHz,
        )
        require(verifiedCount == beepCount) {
            "Beep generation self-check failed: expected $beepCount beeps but counted $verifiedCount"
        }

        val totalDurationMs = BEEP_START_SILENCE_MS.toLong() +
            beepCount.toLong() * BEEP_DURATION_MS.toLong() +
            (beepCount - 1).toLong() * BEEP_GAP_MS.toLong() +
            BEEP_END_SILENCE_MS.toLong()

        return GeneratedBeepAudio(
            sampleRateHz = sampleRateHz,
            beepCount = beepCount,
            frequenciesHz = frequencies,
            pcmSamples = pcm,
            totalDurationMs = totalDurationMs,
            verifiedBeepCount = verifiedCount,
        )
    }

    fun countNonSilentBeepSegments(
        pcm: ShortArray,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
        windowMs: Int = 20,
    ): Int {
        val windowSize = ((sampleRateHz * windowMs) / 1000).coerceAtLeast(1)
        var segments = 0
        var inSegment = false
        var pos = 0
        while (pos < pcm.size) {
            val end = (pos + windowSize).coerceAtMost(pcm.size)
            var peak = 0
            for (i in pos until end) {
                val magnitude = abs(pcm[i].toInt())
                if (magnitude > peak) peak = magnitude
            }
            val active = peak > 500
            if (active && !inSegment) {
                segments += 1
                inSegment = true
            } else if (!active && inSegment) {
                inSegment = false
            }
            pos = end
        }
        return segments
    }

    fun generateVibrationWaveform(buzzCount: Int): GeneratedVibrationPattern {
        require(buzzCount in 1..6) { "buzzCount must be between 1 and 6, was $buzzCount" }

        val timings = ArrayList<Long>(buzzCount * 2)
        val amplitudes = ArrayList<Int>(buzzCount * 2)

        timings.add(VIBRATION_START_WAIT_MS)
        amplitudes.add(0)

        for (i in 0 until buzzCount) {
            timings.add(VIBRATION_BUZZ_MS)
            amplitudes.add(VIBRATION_MAX_AMPLITUDE)
            if (i < buzzCount - 1) {
                timings.add(VIBRATION_GAP_MS)
                amplitudes.add(0)
            }
        }

        val timingsArray = timings.toLongArray()
        val amplitudesArray = amplitudes.toIntArray()
        val verifiedCount = countActiveVibrationPulses(timingsArray, amplitudesArray)
        require(verifiedCount == buzzCount) {
            "Vibration pattern self-check failed: expected $buzzCount buzzes but counted $verifiedCount"
        }

        val totalMs = timingsArray.sum()
        return GeneratedVibrationPattern(
            buzzCount = buzzCount,
            timingsMs = timingsArray,
            amplitudes = amplitudesArray,
            totalDurationMs = totalMs,
            verifiedBuzzCount = verifiedCount,
        )
    }

    fun countActiveVibrationPulses(
        timingsMs: LongArray,
        amplitudes: IntArray,
    ): Int {
        require(timingsMs.size == amplitudes.size) {
            "Timings (${timingsMs.size}) and amplitudes (${amplitudes.size}) must match"
        }
        var count = 0
        for (i in timingsMs.indices) {
            if (timingsMs[i] > 0L && amplitudes[i] > 0) {
                count += 1
            }
        }
        return count
    }
}
