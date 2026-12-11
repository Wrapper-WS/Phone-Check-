package com.example.diagnostic

import com.example.model.CheckRoute
import com.example.model.HardwarePartsReport
import com.example.model.PartCheckStatus
import com.example.model.PartOutcome
import com.example.model.PhoneCheckResult
import com.example.model.PhoneIssue
import com.example.model.QuestionAnswers
import com.example.model.RawCheckReadings
import com.example.model.ScoreBand
import com.example.model.bandForScore
import com.example.model.recommendationFor
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

data class SmoothnessStats(
    val totalFrames: Int,
    val slowFramesOver24Ms: Int,
    val slowest1PctAvgMs: Double?,
    val score: Int?,
)

data class UpdatesEvaluation(
    val outcome: PartOutcome,
    val releaseYear: Int,
    val androidAgeYears: Int,
    val patchAgeMonths: Long?,
)

object ScoringCalculator {

    // Speed reference anchors (in ms) calibrated to 2026 phones:
    // Flagship 2026 = 95, Midrange 2026 = 70, 2x Midrange < 35 (34), 2019 Budget = 25
    const val MATHS_FLAGSHIP_MS = 18.0
    const val MATHS_MIDRANGE_MS = 36.0
    const val MATHS_2019_BUDGET_MS = 115.0

    const val SORT_FLAGSHIP_MS = 14.0
    const val SORT_MIDRANGE_MS = 26.0
    const val SORT_2019_BUDGET_MS = 85.0

    const val MEM_ALLOC_FLAGSHIP_MS = 8.0
    const val MEM_ALLOC_MIDRANGE_MS = 16.0
    const val MEM_ALLOC_2019_BUDGET_MS = 55.0

    const val STORAGE_IO_FLAGSHIP_MS = 45.0
    const val STORAGE_IO_MIDRANGE_MS = 120.0
    const val STORAGE_IO_2019_BUDGET_MS = 450.0

    fun scoreCalibratedTiming(
        actualMs: Double,
        flagshipMs: Double,
        midrangeMs: Double,
        budget2019Ms: Double,
    ): Double {
        if (actualMs <= flagshipMs) {
            val ratio = (actualMs / flagshipMs).coerceIn(0.0, 1.0)
            return (100.0 - ratio * 5.0).coerceIn(95.0, 100.0)
        }
        if (actualMs <= midrangeMs) {
            val ratio = (actualMs - flagshipMs) / (midrangeMs - flagshipMs)
            return (95.0 - ratio * 25.0).coerceIn(70.0, 95.0)
        }
        val doubleMidrangeMs = midrangeMs * 2.0
        if (actualMs <= doubleMidrangeMs) {
            val ratio = (actualMs - midrangeMs) / (doubleMidrangeMs - midrangeMs)
            return (70.0 - ratio * 36.0).coerceIn(34.0, 70.0)
        }
        val effectiveBudgetMs = maxOf(budget2019Ms, doubleMidrangeMs + 1.0)
        if (actualMs <= effectiveBudgetMs) {
            val ratio = (actualMs - doubleMidrangeMs) / (effectiveBudgetMs - doubleMidrangeMs)
            return (34.0 - ratio * 9.0).coerceIn(25.0, 34.0)
        }
        val tailRatio = ((actualMs - effectiveBudgetMs) / effectiveBudgetMs).coerceIn(0.0, 1.0)
        return (25.0 - tailRatio * 20.0).coerceIn(5.0, 25.0)
    }

    fun scoreSpeedFromMedians(
        mathsMs: Long?,
        sortMs: Long?,
        memoryAllocMs: Long?,
    ): PartOutcome {
        val parts = mutableListOf<Pair<Double, Double>>()
        if (mathsMs != null && mathsMs >= 0L) {
            parts.add(
                0.35 to scoreCalibratedTiming(
                    actualMs = mathsMs.toDouble(),
                    flagshipMs = MATHS_FLAGSHIP_MS,
                    midrangeMs = MATHS_MIDRANGE_MS,
                    budget2019Ms = MATHS_2019_BUDGET_MS,
                ),
            )
        }
        if (sortMs != null && sortMs >= 0L) {
            parts.add(
                0.35 to scoreCalibratedTiming(
                    actualMs = sortMs.toDouble(),
                    flagshipMs = SORT_FLAGSHIP_MS,
                    midrangeMs = SORT_MIDRANGE_MS,
                    budget2019Ms = SORT_2019_BUDGET_MS,
                ),
            )
        }
        if (memoryAllocMs != null && memoryAllocMs >= 0L) {
            parts.add(
                0.30 to scoreCalibratedTiming(
                    actualMs = memoryAllocMs.toDouble(),
                    flagshipMs = MEM_ALLOC_FLAGSHIP_MS,
                    midrangeMs = MEM_ALLOC_MIDRANGE_MS,
                    budget2019Ms = MEM_ALLOC_2019_BUDGET_MS,
                ),
            )
        }
        if (parts.isEmpty()) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }
        val totalWeight = parts.sumOf { it.first }
        val score = (parts.sumOf { it.first * it.second } / totalWeight).roundToInt().coerceIn(0, 100)
        val summary = when {
            score >= 72 -> "Apps open quickly and respond without delay"
            score >= 45 -> "Handles everyday apps, with pauses under load"
            else -> "Slow to open apps and finish tasks"
        }
        return PartOutcome(score = score, available = true, summary = summary)
    }

    fun scoreStorageSpeed(storageBlocksMs: Long?): PartOutcome {
        if (storageBlocksMs == null || storageBlocksMs < 0L) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }
        val score = scoreCalibratedTiming(
            actualMs = storageBlocksMs.toDouble(),
            flagshipMs = STORAGE_IO_FLAGSHIP_MS,
            midrangeMs = STORAGE_IO_MIDRANGE_MS,
            budget2019Ms = STORAGE_IO_2019_BUDGET_MS,
        ).roundToInt().coerceIn(0, 100)
        val summary = when {
            score >= 70 -> "Reads and saves files quickly"
            score >= 40 -> "Average file read and save speed"
            else -> "Slow at reading and saving small files"
        }
        return PartOutcome(score = score, available = true, summary = summary)
    }

    fun computeSmoothnessStats(frameDeltasMs: List<Double>): SmoothnessStats {
        if (frameDeltasMs.size < 20) {
            return SmoothnessStats(
                totalFrames = frameDeltasMs.size,
                slowFramesOver24Ms = frameDeltasMs.count { it > 24.0 },
                slowest1PctAvgMs = null,
                score = null,
            )
        }
        val total = frameDeltasMs.size
        val slowCount = frameDeltasMs.count { it > 24.0 }
        val slowShare = slowCount.toDouble() / total.toDouble()
        val sortedDesc = frameDeltasMs.sortedDescending()
        val topCount = maxOf(1, ceil(total * 0.01).toInt())
        val slowest1PctAvg = sortedDesc.take(topCount).average()

        val score = scoreSmoothnessFromMetrics(
            totalFrames = total,
            slowFramesOver24Ms = slowCount,
            slowest1PctAvgMs = slowest1PctAvg,
        )
        return SmoothnessStats(
            totalFrames = total,
            slowFramesOver24Ms = slowCount,
            slowest1PctAvgMs = slowest1PctAvg,
            score = score,
        )
    }

    fun scoreSmoothnessFromMetrics(
        totalFrames: Int,
        slowFramesOver24Ms: Int,
        slowest1PctAvgMs: Double?,
    ): Int? {
        if (totalFrames < 20 || slowest1PctAvgMs == null) return null
        val slowShare = (slowFramesOver24Ms.toDouble() / totalFrames.toDouble()).coerceIn(0.0, 1.0)
        val sharePenalty = slowShare * 135.0
        val tailPenalty = ((slowest1PctAvgMs - 20.0).coerceAtLeast(0.0) * 0.65).coerceAtMost(45.0)
        return (100.0 - sharePenalty - tailPenalty).roundToInt().coerceIn(5, 100)
    }

    fun scoreMemory(totalBytes: Long?, availableBytes: Long?): PartOutcome {
        if (totalBytes == null || totalBytes <= 0L || availableBytes == null || availableBytes < 0L) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }
        val totalGb = totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val baseScore = when {
            totalGb <= 2.2 -> 10
            totalGb <= 3.2 -> 25
            totalGb <= 4.5 -> 40
            totalGb <= 6.5 -> 60
            totalGb <= 9.5 -> 75
            else -> 95
        }
        val freeFraction = availableBytes.toDouble() / totalBytes.toDouble()
        val adjusted = if (freeFraction < 0.15) {
            (baseScore - 15).coerceAtLeast(0)
        } else {
            baseScore
        }
        val summary = when {
            adjusted >= 70 -> "Plenty of room to switch between apps"
            adjusted >= 40 -> "Handles a few everyday apps at once"
            else -> "Tight memory may cause apps to reload"
        }
        return PartOutcome(score = adjusted, available = true, summary = summary)
    }

    fun scoreSpace(totalBytes: Long?, availableBytes: Long?): PartOutcome {
        if (totalBytes == null || totalBytes <= 0L || availableBytes == null || availableBytes < 0L) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }
        val freePercent = (availableBytes.toDouble() / totalBytes.toDouble()) * 100.0
        val score = when {
            freePercent < 10.0 -> 5
            freePercent < 20.0 -> 25
            freePercent < 30.0 -> 50
            freePercent < 45.0 -> 75
            else -> 95
        }
        val summary = when {
            score >= 75 -> "Plenty of free space left"
            score >= 50 -> "Enough free space for everyday use"
            else -> "Running low on space left"
        }
        return PartOutcome(score = score, available = true, summary = summary)
    }

    fun scoreBattery(q1Answer: String?, cycleCount: Int?): PartOutcome {
        val q1Score = when (q1Answer) {
            "Less than 5 hours" -> 10
            "5 to 8 hours" -> 40
            "8 to 12 hours" -> 70
            "More than 12 hours" -> 95
            else -> null
        }

        val cycleScore = if (cycleCount != null && cycleCount >= 0) {
            when {
                cycleCount > 800 -> 20
                cycleCount >= 500 -> 45
                cycleCount >= 300 -> 70
                else -> 95
            }
        } else {
            null
        }

        val finalScore = when {
            q1Score != null && cycleScore != null -> ((q1Score + cycleScore) / 2.0).roundToInt()
            q1Score != null -> q1Score
            cycleScore != null -> cycleScore
            else -> return PartOutcome(score = null, available = false, summary = "Could not check")
        }.coerceIn(0, 100)

        val summary = when {
            finalScore >= 75 -> "Battery holds a strong charge"
            finalScore >= 45 -> "Battery shows everyday wear"
            else -> "Battery drains quickly"
        }
        return PartOutcome(score = finalScore, available = true, summary = summary)
    }

    fun androidReleaseYear(sdkInt: Int): Int = when {
        sdkInt <= 27 -> 2017 // Android 8 / 8.1
        sdkInt == 28 -> 2018 // Android 9
        sdkInt == 29 -> 2019 // Android 10
        sdkInt == 30 -> 2020 // Android 11
        sdkInt == 31 -> 2021 // Android 12
        sdkInt == 32 -> 2022 // Android 12L
        sdkInt == 33 -> 2022 // Android 13
        sdkInt == 34 -> 2023 // Android 14
        sdkInt == 35 -> 2024 // Android 15
        sdkInt == 36 -> 2025 // Android 16
        else -> 2025 + (sdkInt - 36)
    }

    fun evaluateUpdates(
        sdkInt: Int,
        securityPatchIso: String?,
        currentDate: LocalDate,
    ): UpdatesEvaluation {
        val releaseYear = androidReleaseYear(sdkInt)
        val androidAgeYears = (currentDate.year - releaseYear).coerceAtLeast(0)
        val androidAgeScore = when {
            androidAgeYears <= 1 -> 100
            androidAgeYears == 2 -> 85
            androidAgeYears == 3 -> 65
            androidAgeYears == 4 -> 45
            androidAgeYears == 5 -> 25
            else -> 5
        }

        val patchDate = runCatching {
            securityPatchIso?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) }
        }.getOrNull()

        val patchAgeMonths = patchDate?.let {
            ChronoUnit.MONTHS.between(it, currentDate).coerceAtLeast(0L)
        }

        val patchAgeScore = patchAgeMonths?.let { months ->
            when {
                months <= 6L -> 100
                months <= 12L -> 70
                months <= 24L -> 35
                else -> 5
            }
        }

        val combined = if (patchAgeScore != null) {
            (androidAgeScore * 0.60 + patchAgeScore * 0.40).roundToInt().coerceIn(0, 100)
        } else {
            androidAgeScore
        }

        val summary = when {
            combined >= 75 -> "Your phone still receives recent updates"
            combined >= 42 -> "Updates are slowing down"
            else -> "Your phone no longer gets safety updates"
        }

        return UpdatesEvaluation(
            outcome = PartOutcome(score = combined, available = true, summary = summary),
            releaseYear = releaseYear,
            androidAgeYears = androidAgeYears,
            patchAgeMonths = patchAgeMonths,
        )
    }

    fun scoreExperience(answers: QuestionAnswers?): PartOutcome {
        if (answers == null) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }
        val q2 = when (answers.hangFrequencyAnswer) {
            "Never" -> 100.0
            "Sometimes" -> 60.0
            "Often" -> 25.0
            "All the time" -> 5.0
            else -> null
        }
        val q3 = when (answers.unexpectedShutdownAnswer) {
            "Never" -> 100.0
            "Once or twice" -> 45.0
            "Often" -> 5.0
            else -> null
        }
        val q4 = when (answers.heatAnswer) {
            "Rarely" -> 100.0
            "Sometimes" -> 60.0
            "Often" -> 25.0
            else -> null
        }

        val entries = buildList {
            if (q2 != null) add(0.45 to q2)
            if (q3 != null) add(0.40 to q3)
            if (q4 != null) add(0.15 to q4)
        }
        if (entries.isEmpty()) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }
        val totalWeight = entries.sumOf { it.first }
        val score = (entries.sumOf { it.first * it.second } / totalWeight).roundToInt().coerceIn(0, 100)
        val summary = when {
            score >= 75 -> "Runs smoothly day to day"
            score >= 45 -> "Shows occasional slowdowns"
            else -> "Frequent lags or shutdowns reported"
        }
        return PartOutcome(score = score, available = true, summary = summary)
    }

    fun scoreParts(report: HardwarePartsReport): PartOutcome {
        if (!report.hasAnyCheckedPart()) {
            return PartOutcome(score = null, available = false, summary = "Not checked")
        }
        var score = 100
        if (report.touchScreen == PartCheckStatus.FAILED) score -= 40
        if (report.powerButton == PartCheckStatus.FAILED) score -= 25
        if (report.charging == PartCheckStatus.FAILED) score -= 25
        if (report.microphone == PartCheckStatus.FAILED) score -= 15
        if (report.speaker == PartCheckStatus.FAILED) score -= 15
        if (report.earpiece == PartCheckStatus.FAILED) score -= 10
        if (report.camera == PartCheckStatus.FAILED) score -= 10
        if (report.volumeUpButton == PartCheckStatus.FAILED) score -= 8
        if (report.volumeDownButton == PartCheckStatus.FAILED) score -= 8
        if (report.torch == PartCheckStatus.FAILED) score -= 4
        if (report.vibration == PartCheckStatus.FAILED) score -= 3

        val finalScore = score.coerceIn(0, 100)
        val summary = when {
            finalScore == 100 -> "Every tested part worked properly"
            finalScore >= 70 -> "Most parts worked, with minor faults"
            else -> "Important phone parts did not pass"
        }
        return PartOutcome(score = finalScore, available = true, summary = summary)
    }

    fun computeResult(readings: RawCheckReadings): PhoneCheckResult {
        val speedOutcome = scoreSpeedFromMedians(
            mathsMs = readings.mathsMedianMs,
            sortMs = readings.sortMedianMs,
            memoryAllocMs = readings.memoryAllocMedianMs,
        )
        val smoothnessScore = scoreSmoothnessFromMetrics(
            totalFrames = readings.totalFrames,
            slowFramesOver24Ms = readings.slowFramesOver24Ms,
            slowest1PctAvgMs = readings.slowest1PctAvgMs,
        )
        val smoothnessOutcome = if (smoothnessScore != null) {
            val summary = when {
                smoothnessScore >= 75 -> "Animations look steady and smooth"
                smoothnessScore >= 45 -> "Noticeable frame drops during movement"
                else -> "Frequent stutters during movement"
            }
            PartOutcome(score = smoothnessScore, available = true, summary = summary)
        } else {
            PartOutcome(score = null, available = false, summary = "Could not check")
        }

        val storageSpeedOutcome = scoreStorageSpeed(readings.storageBlocksMs)
        val memoryOutcome = scoreMemory(readings.totalMemoryBytes, readings.availableMemoryBytes)
        val spaceOutcome = scoreSpace(readings.totalStorageBytes, readings.availableStorageBytes)
        val batteryOutcome = scoreBattery(
            q1Answer = readings.questionAnswers?.batteryLifeAnswer,
            cycleCount = readings.batteryCycleCount,
        )
        val updatesEval = evaluateUpdates(
            sdkInt = readings.sdkInt,
            securityPatchIso = readings.securityPatchIso,
            currentDate = readings.checkDate,
        )
        val updatesOutcome = updatesEval.outcome
        val experienceOutcome = scoreExperience(readings.questionAnswers)
        val partsOutcome = if (readings.route == CheckRoute.FULL) {
            scoreParts(readings.partsReport)
        } else {
            PartOutcome(score = null, available = false, summary = "Not checked")
        }

        // Exact weights:
        // Full check: Speed 12, Smoothness 8, Updates 20, Battery 20, Space 8, Memory 4, Storage speed 3, Experience 10, Parts 15
        // Quick check: omit Parts and scale remaining available weights to 100
        val weightedItems = buildList {
            add(12.0 to speedOutcome)
            add(8.0 to smoothnessOutcome)
            add(20.0 to updatesOutcome)
            add(20.0 to batteryOutcome)
            add(8.0 to spaceOutcome)
            add(4.0 to memoryOutcome)
            add(3.0 to storageSpeedOutcome)
            add(10.0 to experienceOutcome)
            if (readings.route == CheckRoute.FULL) {
                add(15.0 to partsOutcome)
            }
        }

        var weightedSum = 0.0
        var activeWeight = 0.0
        for ((weight, outcome) in weightedItems) {
            if (outcome.available && outcome.score != null) {
                weightedSum += outcome.score * weight
                activeWeight += weight
            }
        }

        val rawWeightedScore = if (activeWeight > 0.0) {
            (weightedSum / activeWeight).roundToInt().coerceIn(0, 100)
        } else {
            50
        }

        // Apply Hard Rules after weighted score
        var finalScore = rawWeightedScore
        val appliedHardRules = mutableListOf<String>()

        if (updatesEval.androidAgeYears >= 7) {
            finalScore = minOf(finalScore, 39)
            appliedHardRules.add("Android 7+ years old (max 39)")
        } else if (updatesEval.androidAgeYears >= 5) {
            finalScore = minOf(finalScore, 49)
            appliedHardRules.add("Android 5+ years old (max 49)")
        }

        if (updatesEval.patchAgeMonths != null && updatesEval.patchAgeMonths > 24L) {
            finalScore = minOf(finalScore, 54)
            appliedHardRules.add("Safety patch older than 24 months (max 54)")
        }

        if (readings.route == CheckRoute.FULL) {
            if (readings.partsReport.touchScreen == PartCheckStatus.FAILED) {
                finalScore = minOf(finalScore, 29)
                appliedHardRules.add("Touch screen failed (max 29)")
            }
            if (readings.partsReport.powerButton == PartCheckStatus.FAILED) {
                finalScore = minOf(finalScore, 39)
                appliedHardRules.add("Power button failed (max 39)")
            }
            if (readings.partsReport.charging == PartCheckStatus.FAILED) {
                finalScore = minOf(finalScore, 39)
                appliedHardRules.add("Charging failed (max 39)")
            }
        }

        if (readings.questionAnswers?.unexpectedShutdownAnswer == "Often") {
            finalScore = minOf(finalScore, 44)
            appliedHardRules.add("Frequent unexpected shutdowns (max 44)")
        }

        finalScore = finalScore.coerceIn(0, 100)
        val band = bandForScore(finalScore)

        val disallowKeep = updatesEval.androidAgeYears >= 5 || appliedHardRules.isNotEmpty()
        val adviceBand = if (disallowKeep) {
            if (finalScore < 30) ScoreBand.FINISHED else ScoreBand.STRUGGLING
        } else {
            band
        }

        val (tier, baseKeep, baseKeepSummary) = recommendationFor(finalScore, readings.userType)
        val keepCurrent = if (disallowKeep) false else baseKeep
        val keepSummary = if (disallowKeep) null else baseKeepSummary

        val issues = buildIssuesList(
            readings = readings,
            speedOutcome = speedOutcome,
            smoothnessOutcome = smoothnessOutcome,
            batteryOutcome = batteryOutcome,
            spaceOutcome = spaceOutcome,
            memoryOutcome = memoryOutcome,
            updatesEval = updatesEval,
        )

        return PhoneCheckResult(
            totalScore = finalScore,
            band = band,
            adviceBand = adviceBand,
            userType = readings.userType,
            recommendedTier = tier,
            keepCurrentPhone = keepCurrent,
            keepSummary = keepSummary,
            speedOutcome = speedOutcome,
            smoothnessOutcome = smoothnessOutcome,
            storageSpeedOutcome = storageSpeedOutcome,
            batteryOutcome = batteryOutcome,
            spaceOutcome = spaceOutcome,
            updatesOutcome = updatesOutcome,
            memoryOutcome = memoryOutcome,
            experienceOutcome = experienceOutcome,
            partsOutcome = partsOutcome,
            usedUsageData = readings.usedUsageData,
            route = readings.route,
            questionAnswers = readings.questionAnswers,
            permissionGrants = readings.permissionGrants,
            issues = issues,
            appliedHardRules = appliedHardRules,
            rawReadings = readings,
        )
    }

    fun buildIssuesList(
        readings: RawCheckReadings,
        speedOutcome: PartOutcome,
        smoothnessOutcome: PartOutcome,
        batteryOutcome: PartOutcome,
        spaceOutcome: PartOutcome,
        memoryOutcome: PartOutcome,
        updatesEval: UpdatesEvaluation,
    ): List<PhoneIssue> {
        val found = mutableListOf<PhoneIssue>()
        val parts = readings.partsReport
        val answers = readings.questionAnswers

        if (readings.route == CheckRoute.FULL) {
            if (parts.touchScreen == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(100, "Part of your screen does not respond."))
            }
            if (parts.powerButton == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(95, "The power button does not work."))
            }
            if (parts.charging == PartCheckStatus.FAILED) {
                val msg = if (readings.loosePortDetected) {
                    "Your charging port feels loose."
                } else {
                    "Your phone has a charging problem."
                }
                found.add(PhoneIssue(94, msg))
            }
        }

        if (answers?.unexpectedShutdownAnswer == "Often") {
            found.add(PhoneIssue(90, "Your phone switches off or restarts on its own."))
        } else if (answers?.unexpectedShutdownAnswer == "Once or twice") {
            found.add(PhoneIssue(55, "Your phone has switched off by itself."))
        }

        if (updatesEval.androidAgeYears >= 5 ||
            (updatesEval.patchAgeMonths != null && updatesEval.patchAgeMonths > 24L) ||
            (updatesEval.outcome.score != null && updatesEval.outcome.score < 35)
        ) {
            found.add(PhoneIssue(85, "Your phone no longer gets safety updates."))
        } else if (updatesEval.androidAgeYears == 4 ||
            (updatesEval.patchAgeMonths != null && updatesEval.patchAgeMonths > 12L)
        ) {
            found.add(PhoneIssue(35, "Safety updates are falling behind."))
        }

        if (answers?.batteryLifeAnswer == "Less than 5 hours") {
            found.add(PhoneIssue(80, "Your battery lasts less than 5 hours."))
        } else if (batteryOutcome.score != null && batteryOutcome.score < 45) {
            found.add(PhoneIssue(48, "Your battery drains faster than it should."))
        }

        val freeSpacePct = if (readings.totalStorageBytes != null && readings.totalStorageBytes > 0L && readings.availableStorageBytes != null) {
            (readings.availableStorageBytes.toDouble() / readings.totalStorageBytes.toDouble()) * 100.0
        } else {
            null
        }
        if (freeSpacePct != null && freeSpacePct < 10.0) {
            found.add(PhoneIssue(75, "Your phone is almost out of space."))
        } else if (freeSpacePct != null && freeSpacePct < 20.0) {
            found.add(PhoneIssue(50, "Your phone is running low on space."))
        } else if (spaceOutcome.score != null && spaceOutcome.score <= 25) {
            found.add(PhoneIssue(50, "Your phone is running low on space."))
        }

        if (answers?.hangFrequencyAnswer == "Often" ||
            answers?.hangFrequencyAnswer == "All the time" ||
            (speedOutcome.score != null && speedOutcome.score < 35)
        ) {
            found.add(PhoneIssue(70, "Your phone slows down and hangs often."))
        }

        if (readings.route == CheckRoute.FULL) {
            if (parts.microphone == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(65, "The microphone does not work."))
            }
            if (parts.speaker == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(64, "The main speaker does not work."))
            }
            if (parts.earpiece == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(62, "The call speaker does not work."))
            }
            if (parts.camera == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(60, "The camera did not work properly."))
            }
            if (parts.volumeUpButton == PartCheckStatus.FAILED || parts.volumeDownButton == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(28, "A volume button does not work."))
            }
            if (parts.torch == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(24, "The torch does not work."))
            }
            if (parts.vibration == PartCheckStatus.FAILED) {
                found.add(PhoneIssue(20, "Vibration does not work."))
            }
        }

        if (memoryOutcome.score != null && memoryOutcome.score <= 25) {
            found.add(PhoneIssue(42, "Memory is tight when switching between apps."))
        }

        if (smoothnessOutcome.score != null && smoothnessOutcome.score < 45) {
            found.add(PhoneIssue(40, "Scrolling and movement stutter on screen."))
        }

        if (answers?.heatAnswer == "Often") {
            found.add(PhoneIssue(38, "Your phone gets very hot often."))
        }

        return found.sortedByDescending { it.severity }
    }

    fun normalizeChargingMilliamps(rawCurrent: Int?): Int? {
        if (rawCurrent == null || rawCurrent == Int.MIN_VALUE || rawCurrent == 0) return null
        val absVal = kotlin.math.abs(rawCurrent.toLong())
        val ma = if (absVal >= 25_000L) {
            (absVal / 1000L).toInt()
        } else {
            absVal.toInt()
        }
        if (ma < 30 || ma > 25_000) return null
        return ma
    }

    fun classifyChargingSpeed(milliamps: Int?): String {
        if (milliamps == null) return "Could not tell"
        return when {
            milliamps >= 1400 -> "Fast"
            milliamps >= 600 -> "Normal"
            else -> "Slow"
        }
    }
}
