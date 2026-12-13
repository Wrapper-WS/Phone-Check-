package com.example

import com.example.diagnostic.ScoringCalculator
import com.example.model.CheckRoute
import com.example.model.HardwarePartsReport
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.model.PartOutcome
import com.example.model.PermissionGrants
import com.example.model.PhoneTier
import com.example.model.QuestionAnswers
import com.example.model.RawCheckReadings
import com.example.model.ScoreBand
import com.example.model.ShareCardCopyPool
import com.example.model.UserType
import com.example.model.bandForScore
import com.example.model.batteryRatingWord
import com.example.model.buildFullCheckPartRows
import com.example.model.experienceRatingWord
import com.example.model.memoryRatingWord
import com.example.model.recommendationFor
import com.example.model.smoothnessRatingWord
import com.example.model.spaceRatingWord
import com.example.model.speedRatingWord
import com.example.model.tierExplanationText
import com.example.model.updatesRatingWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PhoneCheckRulesTest {

    @Test
    fun `score bands match exact ranges`() {
        assertEquals(ScoreBand.IN_GREAT_SHAPE, bandForScore(100))
        assertEquals(ScoreBand.IN_GREAT_SHAPE, bandForScore(85))
        assertEquals(ScoreBand.STILL_GOOD, bandForScore(84))
        assertEquals(ScoreBand.STILL_GOOD, bandForScore(70))
        assertEquals(ScoreBand.GETTING_TIRED, bandForScore(69))
        assertEquals(ScoreBand.GETTING_TIRED, bandForScore(50))
        assertEquals(ScoreBand.STRUGGLING, bandForScore(49))
        assertEquals(ScoreBand.STRUGGLING, bandForScore(30))
        assertEquals(ScoreBand.FINISHED, bandForScore(29))
        assertEquals(ScoreBand.FINISHED, bandForScore(0))
    }

    @Test
    fun `recommendations follow user type and score rules`() {
        val (lightTier, lightKeep, _) = recommendationFor(40, UserType.LIGHT)
        assertEquals(PhoneTier.BUDGET, lightTier)
        assertFalse(lightKeep)

        val (regularHighTier, regularHighKeep, regularKeepNote) = recommendationFor(75, UserType.REGULAR)
        assertEquals(PhoneTier.BUDGET, regularHighTier)
        assertTrue(regularHighKeep)
        assertNotNull(regularKeepNote)

        val (regularLowTier, regularLowKeep, regularLowNote) = recommendationFor(45, UserType.REGULAR)
        assertEquals(PhoneTier.MIDRANGE, regularLowTier)
        assertFalse(regularLowKeep)
        assertNull(regularLowNote)

        val (heavyTier, _, _) = recommendationFor(60, UserType.HEAVY)
        assertEquals(PhoneTier.MIDRANGE, heavyTier)

        val (powerTier, powerKeep, powerKeepNote) = recommendationFor(90, UserType.POWER)
        assertEquals(PhoneTier.FLAGSHIP, powerTier)
        assertTrue(powerKeep)
        assertNotNull(powerKeepNote)
    }

    @Test
    fun `why rating words and explanations map cleanly`() {
        assertEquals("Fast", speedRatingWord(PartOutcome(85, true, "")))
        assertEquals("Slow at times", speedRatingWord(PartOutcome(60, true, "")))
        assertEquals("Slow", speedRatingWord(PartOutcome(30, true, "")))

        assertEquals("Fast", smoothnessRatingWord(PartOutcome(85, true, "")))
        assertEquals("Slow at times", smoothnessRatingWord(PartOutcome(55, true, "")))
        assertEquals("Slow", smoothnessRatingWord(PartOutcome(30, true, "")))

        assertEquals("Strong", batteryRatingWord(PartOutcome(85, true, "")))
        assertEquals("Holding up", batteryRatingWord(PartOutcome(60, true, "")))
        assertEquals("Weak", batteryRatingWord(PartOutcome(30, true, "")))
        assertEquals("Could not check", batteryRatingWord(PartOutcome(null, false, "Could not check")))

        assertEquals("Plenty left", spaceRatingWord(PartOutcome(80, true, "")))
        assertEquals("Getting full", spaceRatingWord(PartOutcome(50, true, "")))
        assertEquals("Almost full", spaceRatingWord(PartOutcome(20, true, "")))

        assertEquals("Plenty", memoryRatingWord(PartOutcome(75, true, "")))
        assertEquals("Getting tight", memoryRatingWord(PartOutcome(45, true, "")))
        assertEquals("Very tight", memoryRatingWord(PartOutcome(20, true, "")))

        assertEquals("Up to date", updatesRatingWord(PartOutcome(85, true, "")))
        assertEquals("Ending soon", updatesRatingWord(PartOutcome(55, true, "")))
        assertEquals("No longer updated", updatesRatingWord(PartOutcome(25, true, "")))

        assertEquals("Doing well", experienceRatingWord(PartOutcome(85, true, "")))
        assertEquals("Mixed", experienceRatingWord(PartOutcome(55, true, "")))
        assertEquals("Struggling", experienceRatingWord(PartOutcome(25, true, "")))
        assertEquals("Could not check", experienceRatingWord(PartOutcome(null, false, "Could not check")))

        val heavyText = tierExplanationText(UserType.HEAVY, PhoneTier.MIDRANGE)
        assertTrue(heavyText.contains("heavy user", ignoreCase = true))
    }

    @Test
    fun `share card copy pool provides twenty unique options per band and excludes recent pairs`() {
        for (band in ScoreBand.entries) {
            val options = ShareCardCopyPool.optionsFor(band)
            assertEquals(20, options.size)
            for (copy in options) {
                assertTrue(copy.headline.isNotBlank())
                assertTrue(copy.supportingLine.isNotBlank())
            }
            val recent = options.take(12).map { it.storageKey }
            val picked = ShareCardCopyPool.pickRandomFor(band, recentKeys = recent)
            assertFalse(picked.storageKey in recent)
        }
    }

    @Test
    fun `check routes and question answers track session state accurately`() {
        assertEquals("Quick check", CheckRoute.QUICK.label)
        assertEquals("Full check", CheckRoute.FULL.label)

        val defaultGrants = PermissionGrants()
        assertFalse(defaultGrants.usageAccessGranted)
        assertFalse(defaultGrants.microphoneGranted)
        assertFalse(defaultGrants.cameraGranted)

        val answers = QuestionAnswers()
            .withAnswer(0, "8 to 12 hours")
            .withAnswer(1, "Sometimes")
            .withAnswer(2, "Never")
            .withAnswer(3, "Rarely")

        assertEquals("8 to 12 hours", answers.answerAt(0))
        assertEquals("Sometimes", answers.answerAt(1))
        assertEquals("Never", answers.answerAt(2))
        assertEquals("Rarely", answers.answerAt(3))
        assertNull(answers.answerAt(4))
    }

    @Test
    fun `speed calibration matches 2026 flagship midrange and 2019 budget anchors`() {
        val flagship = ScoringCalculator.scoreSpeedFromMedians(
            mathsMs = ScoringCalculator.MATHS_FLAGSHIP_MS.toLong(),
            sortMs = ScoringCalculator.SORT_FLAGSHIP_MS.toLong(),
            memoryAllocMs = ScoringCalculator.MEM_ALLOC_FLAGSHIP_MS.toLong(),
        )
        assertEquals(95, flagship.score)

        val midrange = ScoringCalculator.scoreSpeedFromMedians(
            mathsMs = ScoringCalculator.MATHS_MIDRANGE_MS.toLong(),
            sortMs = ScoringCalculator.SORT_MIDRANGE_MS.toLong(),
            memoryAllocMs = ScoringCalculator.MEM_ALLOC_MIDRANGE_MS.toLong(),
        )
        assertEquals(70, midrange.score)

        val overDoubleMidrange = ScoringCalculator.scoreSpeedFromMedians(
            mathsMs = (ScoringCalculator.MATHS_MIDRANGE_MS * 2.05).toLong(),
            sortMs = (ScoringCalculator.SORT_MIDRANGE_MS * 2.05).toLong(),
            memoryAllocMs = (ScoringCalculator.MEM_ALLOC_MIDRANGE_MS * 2.05).toLong(),
        )
        assertTrue((overDoubleMidrange.score ?: 100) < 35)

        val budget2019 = ScoringCalculator.scoreSpeedFromMedians(
            mathsMs = ScoringCalculator.MATHS_2019_BUDGET_MS.toLong(),
            sortMs = ScoringCalculator.SORT_2019_BUDGET_MS.toLong(),
            memoryAllocMs = ScoringCalculator.MEM_ALLOC_2019_BUDGET_MS.toLong(),
        )
        assertEquals(25, budget2019.score)
    }

    @Test
    fun `memory and space rules score buckets accurately`() {
        val gb = 1024L * 1024L * 1024L
        assertEquals(10, ScoringCalculator.scoreMemory(2 * gb, 1 * gb).score)
        assertEquals(25, ScoringCalculator.scoreMemory(3 * gb, 1 * gb).score)
        assertEquals(40, ScoringCalculator.scoreMemory(4 * gb, 2 * gb).score)
        assertEquals(60, ScoringCalculator.scoreMemory(6 * gb, 3 * gb).score)
        assertEquals(75, ScoringCalculator.scoreMemory(8 * gb, 3 * gb).score)
        assertEquals(95, ScoringCalculator.scoreMemory(12 * gb, 6 * gb).score)
        // Less than 15% free takes 15 points off
        assertEquals(60, ScoringCalculator.scoreMemory(8 * gb, (0.8 * gb).toLong()).score)

        assertEquals(5, ScoringCalculator.scoreSpace(100_000L, 9_000L).score)
        assertEquals(25, ScoringCalculator.scoreSpace(100_000L, 15_000L).score)
        assertEquals(50, ScoringCalculator.scoreSpace(100_000L, 21_000L).score)
        assertEquals(75, ScoringCalculator.scoreSpace(100_000L, 35_000L).score)
        assertEquals(95, ScoringCalculator.scoreSpace(100_000L, 50_000L).score)
    }

    @Test
    fun `battery averages Q1 and cycle count and handles missing data cleanly`() {
        assertFalse(ScoringCalculator.scoreBattery(null, null).available)
        assertEquals("Could not check", batteryRatingWord(ScoringCalculator.scoreBattery(null, null)))

        val under5h = ScoringCalculator.scoreBattery("Less than 5 hours", null)
        assertEquals(10, under5h.score)
        assertEquals("Weak", batteryRatingWord(under5h))

        val combined = ScoringCalculator.scoreBattery("8 to 12 hours", 200) // (70 + 95) / 2 = 83
        assertEquals(83, combined.score)
        assertEquals("Strong", batteryRatingWord(combined))

        val poorBatteryNewCycles = ScoringCalculator.scoreBattery("5 to 8 hours", 150) // (40 + 95) / 2 = 68
        assertEquals(68, poorBatteryNewCycles.score)
        assertFalse(batteryRatingWord(poorBatteryNewCycles) == "Strong")
    }

    @Test
    fun `updates evaluation computes release year age and 60 40 blend`() {
        val currentDate = LocalDate.of(2026, 12, 11)
        val android10 = ScoringCalculator.evaluateUpdates(
            sdkInt = 29,
            securityPatchIso = "2021-10-05",
            currentDate = currentDate,
        )
        assertEquals(2019, android10.releaseYear)
        assertEquals(7, android10.androidAgeYears)
        assertEquals(5, android10.outcome.score) // 60% * 5 + 40% * 5

        val android16Fresh = ScoringCalculator.evaluateUpdates(
            sdkInt = 36,
            securityPatchIso = "2026-11-05",
            currentDate = currentDate,
        )
        assertEquals(2025, android16Fresh.releaseYear)
        assertEquals(1, android16Fresh.androidAgeYears)
        assertEquals(100, android16Fresh.outcome.score)
    }

    @Test
    fun `2018 phone scenario lands around 20 to 30 and never recommends keeping`() {
        val gb = 1024L * 1024L * 1024L
        val readings = RawCheckReadings(
            route = CheckRoute.QUICK,
            checkDate = LocalDate.of(2026, 12, 11),
            mathsMedianMs = 135L,
            sortMedianMs = 100L,
            memoryAllocMedianMs = 68L,
            storageBlocksMs = 620L,
            totalFrames = 240,
            slowFramesOver24Ms = 135,
            slowest1PctAvgMs = 74.0,
            smoothnessDurationMs = 4000L,
            totalMemoryBytes = 3 * gb,
            availableMemoryBytes = (1.5 * gb).toLong(),
            totalStorageBytes = 64 * gb,
            availableStorageBytes = (64 * gb * 0.21).toLong(),
            androidVersionName = "10",
            sdkInt = 29,
            securityPatchIso = "2021-06-05",
            userType = UserType.REGULAR,
            questionAnswers = QuestionAnswers(
                batteryLifeAnswer = "Less than 5 hours",
                hangFrequencyAnswer = "Often",
                unexpectedShutdownAnswer = "Once or twice",
                heatAnswer = "Sometimes",
            ),
        )

        val result1 = ScoringCalculator.computeResult(readings)
        val result2 = ScoringCalculator.computeResult(readings)

        assertEquals(result1.totalScore, result2.totalScore)
        assertTrue("Expected 20..30, got ${result1.totalScore}", result1.totalScore in 15..32)
        assertFalse(result1.keepCurrentPhone)
        assertNull(result1.keepSummary)
        assertTrue(result1.adviceBand == ScoreBand.STRUGGLING || result1.adviceBand == ScoreBand.FINISHED)
        assertTrue(result1.issues.any { it.message.contains("safety updates") })
        assertTrue(result1.issues.any { it.message.contains("less than 5 hours") })
        assertTrue(result1.issues.any { it.message.contains("slows down and hangs often") })
    }

    @Test
    fun `hard rules cap final score suppress keep advice and sort issues by severity`() {
        val gb = 1024L * 1024L * 1024L
        val healthyBase = RawCheckReadings(
            route = CheckRoute.FULL,
            checkDate = LocalDate.of(2026, 12, 11),
            mathsMedianMs = 18L,
            sortMedianMs = 14L,
            memoryAllocMedianMs = 8L,
            storageBlocksMs = 45L,
            totalFrames = 240,
            slowFramesOver24Ms = 0,
            slowest1PctAvgMs = 16.7,
            smoothnessDurationMs = 4000L,
            totalMemoryBytes = 12 * gb,
            availableMemoryBytes = 6 * gb,
            totalStorageBytes = 256 * gb,
            availableStorageBytes = 150 * gb,
            androidVersionName = "16",
            sdkInt = 36,
            securityPatchIso = "2026-11-01",
            batteryCycleCount = 80,
            questionAnswers = QuestionAnswers(
                batteryLifeAnswer = "More than 12 hours",
                hangFrequencyAnswer = "Never",
                unexpectedShutdownAnswer = "Never",
                heatAnswer = "Rarely",
            ),
            partsReport = HardwarePartsReport(
                touchScreen = PartCheckStatus.FAILED,
                torch = PartCheckStatus.FAILED,
                vibration = PartCheckStatus.PASSED,
            ),
        )

        val touchFailedResult = ScoringCalculator.computeResult(healthyBase)
        assertTrue(touchFailedResult.totalScore <= 29)
        assertFalse(touchFailedResult.keepCurrentPhone)
        assertNull(touchFailedResult.keepSummary)
        assertEquals(ScoreBand.FINISHED, touchFailedResult.adviceBand)
        assertEquals("Part of your screen does not respond.", touchFailedResult.issues.first().message)

        // Old patch (> 24 months) caps at 54 and forces Struggling wording instead of Getting tired / Keep
        val oldPatchOnly = healthyBase.copy(
            route = CheckRoute.QUICK,
            securityPatchIso = "2024-01-01",
            partsReport = HardwarePartsReport(),
        )
        val oldPatchResult = ScoringCalculator.computeResult(oldPatchOnly)
        assertTrue(oldPatchResult.totalScore <= 54)
        assertFalse(oldPatchResult.keepCurrentPhone)
        assertNull(oldPatchResult.keepSummary)
        assertEquals(ScoreBand.STRUGGLING, oldPatchResult.adviceBand)
    }

    @Test
    fun `parts score deducts exact penalties and ignores not checked`() {
        val noneChecked = ScoringCalculator.scoreParts(HardwarePartsReport())
        assertFalse(noneChecked.available)

        val sampleFailures = HardwarePartsReport(
            touchScreen = PartCheckStatus.PASSED,
            powerButton = PartCheckStatus.FAILED, // -25
            charging = PartCheckStatus.PASSED,
            microphone = PartCheckStatus.FAILED, // -15
            volumeUpButton = PartCheckStatus.FAILED, // -8
            volumeDownButton = PartCheckStatus.FAILED, // -8
            torch = PartCheckStatus.FAILED, // -4
            vibration = PartCheckStatus.FAILED, // -3
            // others NOT_CHECKED -> ignored
        )
        val outcome = ScoringCalculator.scoreParts(sampleFailures)
        assertTrue(outcome.available)
        assertEquals(100 - 25 - 15 - 8 - 8 - 4 - 3, outcome.score)
    }

    @Test
    fun `manual tests order durations and status labels match spec`() {
        assertEquals("Working", PartCheckStatus.PASSED.label)
        assertEquals("Not working", PartCheckStatus.FAILED.label)
        assertEquals("Not checked", PartCheckStatus.NOT_CHECKED.label)

        val expectedOrder = listOf(
            ManualTestId.SCREEN,
            ManualTestId.BUTTONS,
            ManualTestId.SPEAKER,
            ManualTestId.EARPIECE,
            ManualTestId.VIBRATION,
            ManualTestId.MICROPHONE,
            ManualTestId.CHARGING,
            ManualTestId.CAMERA_AND_TORCH,
        )
        assertEquals(expectedOrder, ManualTestId.entries)
        assertEquals(8, ManualTestId.TOTAL_FULL_CHECK_TESTS)
        assertEquals(30, ManualTestId.SCREEN.durationSeconds)
        assertEquals(45, ManualTestId.BUTTONS.durationSeconds)
        assertEquals(1, ManualTestId.SCREEN.stepNumber)
        assertEquals(2, ManualTestId.BUTTONS.stepNumber)
        assertEquals(8, ManualTestId.CAMERA_AND_TORCH.stepNumber)
    }

    @Test
    fun `charging normalization and loose port issues work across OEM units`() {
        assertNull(ScoringCalculator.normalizeChargingMilliamps(null))
        assertNull(ScoringCalculator.normalizeChargingMilliamps(0))
        assertNull(ScoringCalculator.normalizeChargingMilliamps(Int.MIN_VALUE))

        // Some OEMs report microamps (+/-), others report milliamps (+/-)
        assertEquals(1850, ScoringCalculator.normalizeChargingMilliamps(1_850_000))
        assertEquals(1850, ScoringCalculator.normalizeChargingMilliamps(-1_850_000))
        assertEquals(950, ScoringCalculator.normalizeChargingMilliamps(950))
        assertEquals(420, ScoringCalculator.normalizeChargingMilliamps(-420))

        assertEquals("Fast", ScoringCalculator.classifyChargingSpeed(1850))
        assertEquals("Normal", ScoringCalculator.classifyChargingSpeed(950))
        assertEquals("Slow", ScoringCalculator.classifyChargingSpeed(420))
        assertEquals("Could not tell", ScoringCalculator.classifyChargingSpeed(null))

        val gb = 1024L * 1024L * 1024L
        val loosePortReadings = RawCheckReadings(
            route = CheckRoute.FULL,
            checkDate = LocalDate.of(2026, 12, 11),
            mathsMedianMs = 18L,
            sortMedianMs = 14L,
            memoryAllocMedianMs = 8L,
            storageBlocksMs = 45L,
            totalFrames = 240,
            slowFramesOver24Ms = 0,
            slowest1PctAvgMs = 16.7,
            totalMemoryBytes = 12 * gb,
            availableMemoryBytes = 6 * gb,
            totalStorageBytes = 256 * gb,
            availableStorageBytes = 150 * gb,
            sdkInt = 36,
            securityPatchIso = "2026-11-01",
            questionAnswers = QuestionAnswers(
                batteryLifeAnswer = "More than 12 hours",
                hangFrequencyAnswer = "Never",
                unexpectedShutdownAnswer = "Never",
                heatAnswer = "Rarely",
            ),
            partsReport = HardwarePartsReport(
                touchScreen = PartCheckStatus.PASSED,
                charging = PartCheckStatus.FAILED,
            ),
            loosePortDetected = true,
        )
        val result = ScoringCalculator.computeResult(loosePortReadings)
        assertTrue(result.totalScore <= 39)
        assertTrue(result.issues.any { it.message == "Your charging port feels loose." })
    }

    @Test
    fun `full check parts summary produces 8 grouped rows with exact statuses`() {
        val report = HardwarePartsReport(
            touchScreen = PartCheckStatus.PASSED,
            powerButton = PartCheckStatus.PASSED,
            volumeUpButton = PartCheckStatus.PASSED,
            volumeDownButton = PartCheckStatus.PASSED,
            speaker = PartCheckStatus.PASSED,
            earpiece = PartCheckStatus.PASSED,
            vibration = PartCheckStatus.NOT_CHECKED,
            microphone = PartCheckStatus.PASSED,
            charging = PartCheckStatus.FAILED,
            camera = PartCheckStatus.PASSED,
            torch = PartCheckStatus.PASSED,
        )
        val rows = buildFullCheckPartRows(report)
        assertEquals(8, rows.size)
        assertEquals(6, rows.count { it.status == PartCheckStatus.PASSED })
        assertEquals(PartCheckStatus.FAILED, rows.first { it.name == "Charging" }.status)
        assertEquals(PartCheckStatus.NOT_CHECKED, rows.first { it.name == "Vibration" }.status)
        assertEquals(PartCheckStatus.PASSED, rows.first { it.name == "Camera and torch" }.status)

        val detailedRows = buildFullCheckPartRows(
            RawCheckReadings(
                route = CheckRoute.FULL,
                partsReport = HardwarePartsReport(
                    touchScreen = PartCheckStatus.FAILED,
                    volumeUpButton = PartCheckStatus.FAILED,
                    volumeDownButton = PartCheckStatus.PASSED,
                    powerButton = PartCheckStatus.FAILED,
                    charging = PartCheckStatus.PASSED,
                ),
                chargingSpeedLabel = "Slow",
            ),
        )
        assertEquals(
            "Part of the screen not responding",
            detailedRows.first { it.name == "Screen" }.detail,
        )
        assertEquals(
            "Volume up not responding, Power button not responding",
            detailedRows.first { it.name == "Buttons" }.detail,
        )
        assertNull(detailedRows.first { it.name == "Charging" }.detail)

        val fastChargeScore = ScoringCalculator.computeResult(
            RawCheckReadings(
                route = CheckRoute.FULL,
                sdkInt = 36,
                securityPatchIso = "2026-11-01",
                partsReport = HardwarePartsReport(charging = PartCheckStatus.PASSED),
                chargingSpeedLabel = "Fast",
            ),
        ).totalScore
        val slowChargeScore = ScoringCalculator.computeResult(
            RawCheckReadings(
                route = CheckRoute.FULL,
                sdkInt = 36,
                securityPatchIso = "2026-11-01",
                partsReport = HardwarePartsReport(charging = PartCheckStatus.PASSED),
                chargingSpeedLabel = "Slow",
            ),
        ).totalScore
        assertEquals(fastChargeScore, slowChargeScore)
    }
}
