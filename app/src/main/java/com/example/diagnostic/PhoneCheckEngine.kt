package com.example.diagnostic

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.view.Choreographer
import android.view.Display
import com.example.model.CheckStage
import com.example.model.PartOutcome
import com.example.model.PhoneCheckResult
import com.example.model.StageStatus
import com.example.model.UserType
import com.example.model.bandForScore
import com.example.model.recommendationFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class CheckProgressUpdate(
    val stages: Map<CheckStage, StageStatus>,
)

class PhoneCheckEngine(
    private val context: Context,
) {
    suspend fun runFullCheck(
        allowUsageStats: Boolean,
        onStageUpdate: (CheckProgressUpdate) -> Unit,
    ): PhoneCheckResult = withContext(Dispatchers.Default) {
        cleanupStaleTempFiles()
        val checkStartTime = SystemClock.elapsedRealtime()
        val stageMap = linkedMapOf(
            CheckStage.SPEED to StageStatus.IN_PROGRESS,
            CheckStage.BATTERY to StageStatus.WAITING,
            CheckStage.SPACE to StageStatus.WAITING,
            CheckStage.UPDATES to StageStatus.WAITING,
        )
        onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

        try {
            // 1. Speed (weight 40) - capped at 12s so total always stays well below 30s
            val speedOutcome = withTimeoutOrNull(12_000L) {
                runSpeedChecks()
            } ?: PartOutcome(score = null, available = false, summary = "Could not check")
            ensureElapsedAtLeast(checkStartTime, 2600L)
            stageMap[CheckStage.SPEED] = StageStatus.DONE
            stageMap[CheckStage.BATTERY] = StageStatus.IN_PROGRESS
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            // 2. Battery (weight 20)
            val batteryOutcome = runCatching { runBatteryCheck() }
                .getOrElse { PartOutcome(score = null, available = false, summary = "Could not check") }
            ensureElapsedAtLeast(checkStartTime, 4300L)
            stageMap[CheckStage.BATTERY] = StageStatus.DONE
            stageMap[CheckStage.SPACE] = StageStatus.IN_PROGRESS
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            // 3. Space (weight 15)
            val spaceOutcome = runCatching { runSpaceCheck() }
                .getOrElse { PartOutcome(score = null, available = false, summary = "Could not check") }
            ensureElapsedAtLeast(checkStartTime, 5800L)
            stageMap[CheckStage.SPACE] = StageStatus.DONE
            stageMap[CheckStage.UPDATES] = StageStatus.IN_PROGRESS
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            // 4. Updates (weight 15) + Memory (weight 10) + Usage analysis
            val updatesOutcome = runCatching { runUpdatesCheck() }
                .getOrElse { PartOutcome(score = null, available = false, summary = "Could not check") }
            val memoryOutcome = runCatching { runMemoryCheck() }
                .getOrElse { PartOutcome(score = null, available = false, summary = "Could not check") }

            val usageAnalysis = if (allowUsageStats) {
                runCatching { UsageStatsHelper.analyzeLast14Days(context) }
                    .getOrElse { UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false) }
            } else {
                UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)
            }

            // Guarantee at least 6 seconds (target ~7.6s-15s, always < 30s)
            ensureElapsedAtLeast(checkStartTime, 7600L)
            stageMap[CheckStage.UPDATES] = StageStatus.DONE
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            val totalScore = combineWeightedScore(
                speed = speedOutcome,
                battery = batteryOutcome,
                space = spaceOutcome,
                updates = updatesOutcome,
                memory = memoryOutcome,
            )

            val band = bandForScore(totalScore)
            val (tier, keepCurrent, keepSummary) = recommendationFor(totalScore, usageAnalysis.userType)

            PhoneCheckResult(
                totalScore = totalScore,
                band = band,
                userType = usageAnalysis.userType,
                recommendedTier = tier,
                keepCurrentPhone = keepCurrent,
                keepSummary = keepSummary,
                speedOutcome = speedOutcome,
                batteryOutcome = batteryOutcome,
                spaceOutcome = spaceOutcome,
                updatesOutcome = updatesOutcome,
                memoryOutcome = memoryOutcome,
                usedUsageData = usageAnalysis.usedUsageData,
            )
        } finally {
            withContext(NonCancellable) {
                cleanupStaleTempFiles()
            }
        }
    }

    private suspend fun ensureElapsedAtLeast(startTimeMs: Long, targetElapsedMs: Long) {
        val elapsed = SystemClock.elapsedRealtime() - startTimeMs
        val remaining = targetElapsedMs - elapsed
        if (remaining > 0L) {
            delay(remaining)
        }
    }

    private suspend fun runSpeedChecks(): PartOutcome {
        val subScores = mutableListOf<Pair<Double, Double>>()

        // 1. Maths loop (3 runs, median)
        runCatching {
            val mathMs = medianOf3 {
                val start = System.nanoTime()
                var acc = 0.0
                for (i in 1..1_200_000) {
                    val x = (i % 1000) * 0.001
                    acc += sin(x) * cos(x) + sqrt(x + 1.0)
                }
                if (acc.isNaN()) 0L else (System.nanoTime() - start) / 1_000_000L
            }
            scoreTiming(mathMs.toDouble(), bestMs = 45.0, poorMs = 350.0)
        }.onSuccess { subScores.add(0.20 to it) }

        // 2. Sorting test on a large list (250,000 items, 3 runs, median)
        runCatching {
            val baseRandom = IntArray(250_000)
            val rng = Random(42)
            for (i in baseRandom.indices) {
                baseRandom[i] = rng.nextInt()
            }
            val sortMs = medianOf3 {
                val copy = baseRandom.copyOf()
                val start = System.nanoTime()
                copy.sort()
                val elapsed = (System.nanoTime() - start) / 1_000_000L
                if (copy[0] == Int.MIN_VALUE) elapsed else elapsed
            }
            scoreTiming(sortMs.toDouble(), bestMs = 35.0, poorMs = 320.0)
        }.onSuccess { subScores.add(0.20 to it) }

        // 3. Memory allocation test (24 MB touched, 3 runs, median)
        runCatching {
            val allocMs = medianOf3 {
                val start = System.nanoTime()
                val blocks = ArrayList<ByteArray>(24)
                var checkSum = 0
                for (b in 0 until 24) {
                    val block = ByteArray(1024 * 1024)
                    var idx = 0
                    while (idx < block.size) {
                        block[idx] = (b and 0x7F).toByte()
                        idx += 4096
                    }
                    checkSum += block[0].toInt()
                    blocks.add(block)
                }
                blocks.clear()
                val elapsed = (System.nanoTime() - start) / 1_000_000L
                if (checkSum < 0) elapsed else elapsed
            }
            scoreTiming(allocMs.toDouble(), bestMs = 20.0, poorMs = 220.0)
        }.onSuccess { subScores.add(0.15 to it) }

        // 4. Storage 50 MB write + read + delete test (3 runs, median), capped at 6s
        val storageIoScore = withTimeoutOrNull(6_000L) {
            withContext(Dispatchers.IO) {
                runStorage50MbTest()
            }
        }
        if (storageIoScore != null) {
            subScores.add(0.25 to storageIoScore)
        }

        // 5. Smoothness test: 1-second frame pacing test, capped at 2s
        val smoothnessScore = withTimeoutOrNull(2_000L) {
            measureFrameSmoothness()
        }
        if (smoothnessScore != null) {
            subScores.add(0.20 to smoothnessScore)
        }

        if (subScores.isEmpty()) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }

        val totalWeight = subScores.sumOf { it.first }
        val combined = (subScores.sumOf { it.first * it.second } / totalWeight)
            .roundToInt()
            .coerceIn(0, 100)

        val summary = when {
            combined >= 80 -> "Apps open quickly and scrolling feels smooth"
            combined >= 55 -> "Handles everyday tasks well, with slight pauses under load"
            else -> "Feels sluggish when opening apps or saving files"
        }

        return PartOutcome(
            score = combined,
            available = true,
            summary = summary,
        )
    }

    private suspend fun runStorage50MbTest(): Double? {
        val cacheDir = context.cacheDir
        val usableMb = cacheDir.usableSpace / (1024L * 1024L)
        // Require at least 150 MB free headroom before creating a 50 MB temp file
        if (usableMb < 150L) {
            return null
        }

        val targetBytes = 50 * 1024 * 1024
        val buffer = ByteArray(1024 * 1024) { idx -> (idx and 0x5A).toByte() }
        val readBuffer = ByteArray(1024 * 1024)

        val timings = mutableListOf<Long>()
        for (attempt in 0 until 3) {
            currentCoroutineContext().ensureActive()
            val tempFile = File(cacheDir, "$TEMP_PREFIX${System.nanoTime()}.tmp")
            val start = System.nanoTime()
            try {
                FileOutputStream(tempFile).use { fos ->
                    var written = 0
                    while (written < targetBytes) {
                        currentCoroutineContext().ensureActive()
                        fos.write(buffer)
                        written += buffer.size
                    }
                    fos.fd.sync()
                }
                FileInputStream(tempFile).use { fis ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = fis.read(readBuffer)
                        if (count <= 0) break
                    }
                }
                timings.add((System.nanoTime() - start) / 1_000_000L)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Skip failed run
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
        }

        if (timings.isEmpty()) return null
        timings.sort()
        val medianMs = timings[timings.size / 2]
        return scoreTiming(medianMs.toDouble(), bestMs = 350.0, poorMs = 3200.0)
    }

    private fun cleanupStaleTempFiles() {
        runCatching {
            context.cacheDir
                ?.listFiles { file -> file.name.startsWith(TEMP_PREFIX) }
                ?.forEach { it.delete() }
        }
    }

    private suspend fun measureFrameSmoothness(): Double? = withContext(Dispatchers.Main) {
        val expectedFrameMs = runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val refreshRate = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f
            if (refreshRate > 20f) 1000.0 / refreshRate.toDouble() else 16.67
        }.getOrDefault(16.67)

        suspendCancellableCoroutine { continuation ->
            val choreographer = Choreographer.getInstance()
            val frameDeltasMs = mutableListOf<Double>()
            var startNs = -1L
            var prevNs = -1L
            var finished = false

            val callback = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (finished || !continuation.isActive) return
                    if (startNs < 0L) {
                        startNs = frameTimeNanos
                        prevNs = frameTimeNanos
                        choreographer.postFrameCallback(this)
                        return
                    }

                    val deltaMs = (frameTimeNanos - prevNs) / 1_000_000.0
                    prevNs = frameTimeNanos
                    if (deltaMs > 0.0) {
                        frameDeltasMs.add(deltaMs)
                    }

                    val totalElapsedMs = (frameTimeNanos - startNs) / 1_000_000.0
                    if (totalElapsedMs >= 1000.0) {
                        finished = true
                        val score = computeSmoothnessScore(frameDeltasMs, expectedFrameMs)
                        if (continuation.isActive) {
                            continuation.resume(score)
                        }
                    } else {
                        choreographer.postFrameCallback(this)
                    }
                }
            }

            choreographer.postFrameCallback(callback)
            continuation.invokeOnCancellation {
                finished = true
                choreographer.removeFrameCallback(callback)
            }
        }
    }

    private fun computeSmoothnessScore(deltasMs: List<Double>, expectedFrameMs: Double): Double? {
        if (deltasMs.size < 8) return null
        val jankThreshold = expectedFrameMs * 1.65
        val steadyFrames = deltasMs.count { it <= jankThreshold }
        val steadyRatio = steadyFrames.toDouble() / deltasMs.size.toDouble()
        val avgExcessMs = deltasMs.map { maxOf(0.0, it - expectedFrameMs) }.average()

        val ratioScore = (steadyRatio * 100.0).coerceIn(0.0, 100.0)
        val jitterPenalty = (avgExcessMs * 2.5).coerceIn(0.0, 35.0)
        return (ratioScore - jitterPenalty).coerceIn(15.0, 100.0)
    }

    private fun runBatteryCheck(): PartOutcome {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        if (intent == null) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
        } else {
            -1
        }

        val hasLevel = level >= 0 && scale > 0
        val hasTemp = tempTenths != Int.MIN_VALUE && tempTenths > -200 && tempTenths < 1200
        val hasHealth = health != BatteryManager.BATTERY_HEALTH_UNKNOWN
        val hasCycleCount = cycleCount >= 0

        if (!hasLevel && !hasTemp && !hasHealth && !hasCycleCount) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }

        var weightedSum = 0.0
        var weightTotal = 0.0

        if (hasCycleCount) {
            val cycleScore = when {
                cycleCount <= 150 -> 100.0
                cycleCount <= 350 -> 85.0
                cycleCount <= 550 -> 68.0
                cycleCount <= 800 -> 45.0
                else -> 22.0
            }
            weightedSum += cycleScore * 0.50
            weightTotal += 0.50
        }

        if (hasHealth) {
            val healthScore = when (health) {
                BatteryManager.BATTERY_HEALTH_GOOD -> 95.0
                BatteryManager.BATTERY_HEALTH_COLD,
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> 55.0
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> 35.0
                BatteryManager.BATTERY_HEALTH_DEAD,
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> 15.0
                else -> 75.0
            }
            val w = if (hasCycleCount) 0.20 else 0.45
            weightedSum += healthScore * w
            weightTotal += w
        }

        if (hasTemp) {
            val tempC = tempTenths / 10.0
            val tempScore = when {
                tempC in 15.0..35.0 -> 100.0
                tempC in 35.0..40.0 -> 80.0
                tempC in 40.0..44.0 -> 55.0
                tempC > 44.0 -> 25.0
                tempC in 5.0..15.0 -> 75.0
                else -> 50.0
            }
            val w = if (hasCycleCount) 0.20 else 0.35
            weightedSum += tempScore * w
            weightTotal += w
        }

        if (hasLevel) {
            val pct = (level * 100.0) / scale.toDouble()
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val bmCapacity = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val consistent = bmCapacity !in 0..100 || kotlin.math.abs(pct - bmCapacity) <= 8.0
            val levelScore = when {
                !consistent -> 60.0
                pct >= 20.0 -> 92.0
                else -> 75.0
            }
            val w = if (hasCycleCount) 0.10 else 0.20
            weightedSum += levelScore * w
            weightTotal += w
        }

        if (weightTotal <= 0.0) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }

        val finalBatteryScore = (weightedSum / weightTotal).roundToInt().coerceIn(0, 100)
        val summary = when {
            finalBatteryScore >= 80 -> "Battery is healthy and running cool"
            finalBatteryScore >= 55 -> "Battery shows normal everyday wear"
            else -> "Battery is showing clear signs of age or heat"
        }

        return PartOutcome(
            score = finalBatteryScore,
            available = true,
            summary = summary,
        )
    }

    private fun runSpaceCheck(): PartOutcome {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes
        val available = stat.availableBytes
        if (total <= 0L || available < 0L) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }

        val freePercent = (available.toDouble() / total.toDouble()) * 100.0
        val score = when {
            freePercent >= 40.0 -> 100
            freePercent >= 10.0 -> {
                val ratio = (freePercent - 10.0) / 30.0
                (25.0 + ratio * 75.0).roundToInt()
            }
            else -> {
                val ratio = (freePercent / 10.0).coerceIn(0.0, 1.0)
                (ratio * 25.0).roundToInt()
            }
        }.coerceIn(0, 100)

        val summary = when {
            freePercent >= 40.0 -> "Plenty of free space left"
            freePercent >= 15.0 -> "Enough free space for everyday use"
            else -> "Running low on space left"
        }

        return PartOutcome(
            score = score,
            available = true,
            summary = summary,
        )
    }

    private fun runUpdatesCheck(): PartOutcome {
        val currentAndroidMajor = androidMajorFromSdk(Build.VERSION.SDK_INT)
        val newestKnownMajor = maxOf(16, currentAndroidMajor)
        val releasesBehind = (newestKnownMajor - currentAndroidMajor).coerceAtLeast(0)

        val versionScore = when {
            releasesBehind == 0 -> 100.0
            releasesBehind == 1 -> 90.0
            releasesBehind == 2 -> 78.0
            releasesBehind == 3 -> 64.0
            releasesBehind == 4 -> 48.0
            releasesBehind == 5 -> 26.0
            else -> 12.0
        }

        val patchDate = runCatching {
            LocalDate.parse(Build.VERSION.SECURITY_PATCH)
        }.getOrNull()

        val patchScore = if (patchDate != null) {
            val monthsOld = ChronoUnit.MONTHS.between(patchDate, LocalDate.now()).coerceAtLeast(0L)
            when {
                monthsOld <= 2L -> 100.0
                monthsOld <= 5L -> 85.0
                monthsOld <= 9L -> 65.0
                monthsOld <= 12L -> 48.0
                monthsOld <= 18L -> 25.0
                monthsOld <= 24L -> 15.0
                else -> 8.0
            }
        } else {
            null
        }

        val combined = if (patchScore != null) {
            (versionScore * 0.50 + patchScore * 0.50).roundToInt().coerceIn(0, 100)
        } else {
            versionScore.roundToInt().coerceIn(0, 100)
        }

        val summary = when {
            combined >= 80 -> "Your software and updates are recent"
            combined >= 50 -> "Updates are getting a little behind"
            else -> "Your phone has not had recent updates"
        }

        return PartOutcome(
            score = combined,
            available = true,
            summary = summary,
        )
    }

    private fun runMemoryCheck(): PartOutcome {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return PartOutcome(score = null, available = false, summary = "Could not check")

        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        if (info.totalMem <= 0L) {
            return PartOutcome(score = null, available = false, summary = "Could not check")
        }

        val totalGb = info.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val totalScore = when {
            totalGb >= 7.5 -> 100.0
            totalGb >= 5.5 -> 86.0
            totalGb >= 3.5 -> 68.0
            totalGb >= 2.5 -> 45.0
            else -> 22.0
        }

        val freeFraction = info.availMem.toDouble() / info.totalMem.toDouble()
        val freeScore = when {
            info.lowMemory -> 20.0
            freeFraction >= 0.35 -> 100.0
            freeFraction >= 0.20 -> 78.0
            freeFraction >= 0.12 -> 52.0
            else -> 25.0
        }

        val combined = (totalScore * 0.60 + freeScore * 0.40).roundToInt().coerceIn(0, 100)
        val summary = when {
            combined >= 75 -> "Plenty of breathing room to switch between apps"
            combined >= 50 -> "Handles a few apps open at once"
            else -> "May reload apps often when switching"
        }

        return PartOutcome(
            score = combined,
            available = true,
            summary = summary,
        )
    }

    private fun combineWeightedScore(
        speed: PartOutcome,
        battery: PartOutcome,
        space: PartOutcome,
        updates: PartOutcome,
        memory: PartOutcome,
    ): Int {
        val entries = listOf(
            40.0 to speed,
            20.0 to battery,
            15.0 to space,
            15.0 to updates,
            10.0 to memory,
        )
        var weightedSum = 0.0
        var activeWeight = 0.0
        for ((weight, outcome) in entries) {
            if (outcome.available && outcome.score != null) {
                weightedSum += outcome.score * weight
                activeWeight += weight
            }
        }
        if (activeWeight <= 0.0) return 50
        return (weightedSum / activeWeight).roundToInt().coerceIn(0, 100)
    }

    private inline fun medianOf3(block: () -> Long): Long {
        val runs = longArrayOf(block(), block(), block())
        runs.sort()
        return runs[1]
    }

    private fun scoreTiming(actualMs: Double, bestMs: Double, poorMs: Double): Double {
        if (actualMs <= bestMs) return 100.0
        if (actualMs >= poorMs) return 15.0
        val ratio = (actualMs - bestMs) / (poorMs - bestMs)
        return (100.0 - ratio * 85.0).coerceIn(15.0, 100.0)
    }

    private fun androidMajorFromSdk(sdk: Int): Int = when {
        sdk >= 36 -> 16
        sdk == 35 -> 15
        sdk == 34 -> 14
        sdk == 33 -> 13
        sdk == 31 || sdk == 32 -> 12
        sdk == 30 -> 11
        sdk == 29 -> 10
        sdk == 28 -> 9
        else -> 8
    }

    private companion object {
        const val TEMP_PREFIX = "phone_check_speed_"
    }
}
