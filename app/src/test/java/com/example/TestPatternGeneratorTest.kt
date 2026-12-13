package com.example

import com.example.diagnostic.CountAnswerResolution
import com.example.diagnostic.TestPatternGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TestPatternGeneratorTest {

    @Test
    fun `beep pcm generator produces exact N beeps with silent start gaps fades and rising pitch`() {
        for (n in 1..6) {
            val audio = TestPatternGenerator.generateBeepPcm(n)
            assertEquals(n, audio.beepCount)
            assertEquals(n, audio.verifiedBeepCount)
            assertEquals(n, TestPatternGenerator.countNonSilentBeepSegments(audio.pcmSamples, audio.sampleRateHz))

            val expectedDurationMs = 400L + n * 350L + (n - 1) * 450L + 300L
            assertEquals(expectedDurationMs, audio.totalDurationMs)

            // Verify 400 ms silence at the start
            val startSilenceSamples = (audio.sampleRateHz * 400) / 1000
            for (i in 0 until startSilenceSamples) {
                assertEquals("Sample $i in leading silence must be 0", 0, audio.pcmSamples[i].toInt())
            }

            // Verify 300 ms silence at the end
            val endSilenceSamples = (audio.sampleRateHz * 300) / 1000
            val tailStart = audio.pcmSamples.size - endSilenceSamples
            for (i in tailStart until audio.pcmSamples.size) {
                assertEquals("Sample $i in trailing silence must be 0", 0, audio.pcmSamples[i].toInt())
            }

            // Verify rising pitch starting at 600 Hz and increasing by 150 Hz per beep
            assertEquals(n, audio.frequenciesHz.size)
            assertEquals(600.0, audio.frequenciesHz.first(), 0.01)
            for (idx in 1 until audio.frequenciesHz.size) {
                assertEquals(150.0, audio.frequenciesHz[idx] - audio.frequenciesHz[idx - 1], 0.01)
            }
        }
    }

    @Test
    fun `beep fades start and end smoothly near zero`() {
        val audio = TestPatternGenerator.generateBeepPcm(2)
        val startOffset = (audio.sampleRateHz * 400) / 1000
        val beepSamples = (audio.sampleRateHz * 350) / 1000

        // First sample of first beep should be 0 (fade-in start) and mid-beep should have strong signal
        assertEquals(0, audio.pcmSamples[startOffset].toInt())
        val midBeepPeak = (startOffset + beepSamples / 4 until startOffset + (3 * beepSamples) / 4)
            .maxOf { abs(audio.pcmSamples[it].toInt()) }
        assertTrue("Expected strong audio signal in middle of beep, peak was $midBeepPeak", midBeepPeak > 10_000)

        // Last sample of first beep should be near zero (fade-out)
        val lastBeepSample = abs(audio.pcmSamples[startOffset + beepSamples - 1].toInt())
        assertTrue("Expected fade-out tail near 0, got $lastBeepSample", lastBeepSample < 200)
    }

    @Test
    fun `vibration generator produces exact N pulses with 400ms wait 350ms buzzes and 600ms rests`() {
        for (n in 1..6) {
            val pattern = TestPatternGenerator.generateVibrationWaveform(n)
            assertEquals(n, pattern.buzzCount)
            assertEquals(n, pattern.verifiedBuzzCount)
            assertEquals(n, TestPatternGenerator.countActiveVibrationPulses(pattern.timingsMs, pattern.amplitudes))

            assertEquals(400L, pattern.timingsMs[0])
            assertEquals(0, pattern.amplitudes[0])

            for (b in 0 until n) {
                val buzzIdx = 1 + b * 2
                assertEquals(350L, pattern.timingsMs[buzzIdx])
                assertEquals(255, pattern.amplitudes[buzzIdx])
                if (b < n - 1) {
                    val gapIdx = buzzIdx + 1
                    assertEquals(600L, pattern.timingsMs[gapIdx])
                    assertEquals(0, pattern.amplitudes[gapIdx])
                }
            }

            val expectedTotal = 400L + n * 350L + (n - 1) * 600L
            assertEquals(expectedTotal, pattern.totalDurationMs)
        }
    }

    @Test
    fun `answer evaluation gives second chance on first mismatch and rejects stale rounds`() {
        assertEquals(
            CountAnswerResolution.IGNORE_STALE,
            TestPatternGenerator.evaluateAnswer(
                submittedRoundId = 1,
                activeRoundId = 2,
                chosenNumber = 4,
                targetCount = 4,
                wrongAnswersSoFar = 0,
            ),
        )

        assertEquals(
            CountAnswerResolution.PASS,
            TestPatternGenerator.evaluateAnswer(
                submittedRoundId = 2,
                activeRoundId = 2,
                chosenNumber = 4,
                targetCount = 4,
                wrongAnswersSoFar = 0,
            ),
        )

        assertEquals(
            CountAnswerResolution.RETRY_WITH_NEW_COUNT,
            TestPatternGenerator.evaluateAnswer(
                submittedRoundId = 2,
                activeRoundId = 2,
                chosenNumber = 3,
                targetCount = 4,
                wrongAnswersSoFar = 0,
            ),
        )

        assertEquals(
            CountAnswerResolution.FAIL,
            TestPatternGenerator.evaluateAnswer(
                submittedRoundId = 3,
                activeRoundId = 3,
                chosenNumber = 2,
                targetCount = 5,
                wrongAnswersSoFar = 1,
            ),
        )

        assertEquals(
            CountAnswerResolution.FAIL,
            TestPatternGenerator.evaluateAnswer(
                submittedRoundId = 2,
                activeRoundId = 2,
                chosenNumber = null,
                targetCount = 4,
                wrongAnswersSoFar = 0,
            ),
        )
    }

    @Test
    fun `pickCount excludes previous count when choosing second chance sequence`() {
        repeat(30) {
            val next = TestPatternGenerator.pickCount(minInclusive = 2, maxInclusive = 5, exclude = 4)
            assertNotEquals(4, next)
            assertTrue(next in 2..5)
        }
        repeat(30) {
            val nextVib = TestPatternGenerator.pickCount(minInclusive = 2, maxInclusive = 4, exclude = 3)
            assertNotEquals(3, nextVib)
            assertTrue(nextVib in 2..4)
        }
    }
}
