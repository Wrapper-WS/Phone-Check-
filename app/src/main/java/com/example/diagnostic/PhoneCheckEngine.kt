package com.example.diagnostic

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.view.Choreographer
import com.example.model.CheckRoute
import com.example.model.CheckStage
import com.example.model.HardwarePartsReport
import com.example.model.ManualTestAttemptLog
import com.example.model.PartCheckStatus
import com.example.model.PermissionGrants
import com.example.model.PhoneCheckResult
import com.example.model.QuestionAnswers
import com.example.model.RawCheckReadings
import com.example.model.StageStatus
import com.example.model.UserType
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
import java.io.RandomAccessFile
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class CheckProgressUpdate(
    val stages: Map<CheckStage, StageStatus>,
)

private data class SpeedRawMeasurements(
    val mathsMedianMs: Long?,
    val sortMedianMs: Long?,
    val memoryAllocMedianMs: Long?,
    val storageBlocksMs: Long?,
    val smoothnessStats: SmoothnessStats,
    val smoothnessDurationMs: Long,
)

private data class BatteryHardwareReading(
    val levelPct: Int?,
    val tempC: Double?,
    val healthCode: Int?,
    val cycleCount: Int?,
)

private data class MemoryHardwareReading(
    val totalBytes: Long?,
    val availableBytes: Long?,
    val lowMemory: Boolean,
)

private data class StorageHardwareReading(
    val totalBytes: Long?,
    val availableBytes: Long?,
)

class PhoneCheckEngine(
    private val context: Context,
) {
    suspend fun runFullCheck(
        route: CheckRoute,
        allowUsageStats: Boolean,
        permissionGrants: PermissionGrants,
        questionAnswers: QuestionAnswers?,
        partsReport: HardwarePartsReport = HardwarePartsReport(),
        rearCameraStatus: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
        frontCameraStatus: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
        chargerTypeLabel: String? = null,
        chargingSpeedLabel: String? = null,
        loosePortDetected: Boolean = false,
        manualAttemptLogs: List<ManualTestAttemptLog> = emptyList(),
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
            // 1. Speed + Small random storage + 4s heavy animation smoothness (capped at 14s)
            val speedMeasurements = withTimeoutOrNull(14_000L) {
                measureSpeedStorageAndSmoothness()
            } ?: SpeedRawMeasurements(
                mathsMedianMs = null,
                sortMedianMs = null,
                memoryAllocMedianMs = null,
                storageBlocksMs = null,
                smoothnessStats = SmoothnessStats(0, 0, null, null),
                smoothnessDurationMs = 0L,
            )
            stageMap[CheckStage.SPEED] = StageStatus.DONE
            stageMap[CheckStage.BATTERY] = StageStatus.IN_PROGRESS
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            // 2. Battery hardware reading
            val batteryReading = runCatching { readBatteryHardware() }
                .getOrElse { BatteryHardwareReading(null, null, null, null) }
            ensureElapsedAtLeast(checkStartTime, 5800L)
            stageMap[CheckStage.BATTERY] = StageStatus.DONE
            stageMap[CheckStage.SPACE] = StageStatus.IN_PROGRESS
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            // 3. Space & Memory hardware readings
            val storageReading = runCatching { readStorageHardware() }
                .getOrElse { StorageHardwareReading(null, null) }
            val memoryReading = runCatching { readMemoryHardware() }
                .getOrElse { MemoryHardwareReading(null, null, false) }
            ensureElapsedAtLeast(checkStartTime, 6900L)
            stageMap[CheckStage.SPACE] = StageStatus.DONE
            stageMap[CheckStage.UPDATES] = StageStatus.IN_PROGRESS
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            // 4. Updates & Usage analysis
            val usageAnalysis = if (allowUsageStats) {
                runCatching { UsageStatsHelper.analyzeLast14Days(context) }
                    .getOrElse { UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false) }
            } else {
                UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)
            }

            // Guarantee thorough visible pacing (>= 7.8s total, well below 30s)
            ensureElapsedAtLeast(checkStartTime, 7800L)
            stageMap[CheckStage.UPDATES] = StageStatus.DONE
            onStageUpdate(CheckProgressUpdate(stageMap.toMap()))

            val readings = RawCheckReadings(
                route = route,
                checkDate = LocalDate.now(),
                mathsMedianMs = speedMeasurements.mathsMedianMs,
                sortMedianMs = speedMeasurements.sortMedianMs,
                memoryAllocMedianMs = speedMeasurements.memoryAllocMedianMs,
                storageBlocksMs = speedMeasurements.storageBlocksMs,
                storageBlockCount = SMALL_BLOCK_COUNT,
                totalFrames = speedMeasurements.smoothnessStats.totalFrames,
                slowFramesOver24Ms = speedMeasurements.smoothnessStats.slowFramesOver24Ms,
                slowest1PctAvgMs = speedMeasurements.smoothnessStats.slowest1PctAvgMs,
                smoothnessDurationMs = speedMeasurements.smoothnessDurationMs,
                totalMemoryBytes = memoryReading.totalBytes,
                availableMemoryBytes = memoryReading.availableBytes,
                lowMemoryFlag = memoryReading.lowMemory,
                totalStorageBytes = storageReading.totalBytes,
                availableStorageBytes = storageReading.availableBytes,
                androidVersionName = Build.VERSION.RELEASE ?: "",
                sdkInt = Build.VERSION.SDK_INT,
                securityPatchIso = Build.VERSION.SECURITY_PATCH,
                batteryLevelPct = batteryReading.levelPct,
                batteryTempC = batteryReading.tempC,
                batteryHealthCode = batteryReading.healthCode,
                batteryCycleCount = batteryReading.cycleCount,
                userType = usageAnalysis.userType,
                usedUsageData = usageAnalysis.usedUsageData,
                permissionGrants = permissionGrants,
                questionAnswers = questionAnswers,
                partsReport = partsReport,
                rearCameraStatus = rearCameraStatus,
                frontCameraStatus = frontCameraStatus,
                chargerTypeLabel = chargerTypeLabel,
                chargingSpeedLabel = chargingSpeedLabel,
                loosePortDetected = loosePortDetected,
                manualAttemptLogs = manualAttemptLogs,
            )

            ScoringCalculator.computeResult(readings)
        } finally {
            withContext(NonCancellable) {
                cleanupStaleTempFiles()
            }
        }
    }

    fun collectDeviceSnapshot(
        route: CheckRoute = CheckRoute.QUICK,
        permissionGrants: PermissionGrants = PermissionGrants(),
        questionAnswers: QuestionAnswers? = null,
    ): RawCheckReadings {
        val battery = runCatching { readBatteryHardware() }
            .getOrElse { BatteryHardwareReading(null, null, null, null) }
        val storage = runCatching { readStorageHardware() }
            .getOrElse { StorageHardwareReading(null, null) }
        val memory = runCatching { readMemoryHardware() }
            .getOrElse { MemoryHardwareReading(null, null, false) }

        return RawCheckReadings(
            route = route,
            checkDate = LocalDate.now(),
            totalMemoryBytes = memory.totalBytes,
            availableMemoryBytes = memory.availableBytes,
            lowMemoryFlag = memory.lowMemory,
            totalStorageBytes = storage.totalBytes,
            availableStorageBytes = storage.availableBytes,
            androidVersionName = Build.VERSION.RELEASE ?: "",
            sdkInt = Build.VERSION.SDK_INT,
            securityPatchIso = Build.VERSION.SECURITY_PATCH,
            batteryLevelPct = battery.levelPct,
            batteryTempC = battery.tempC,
            batteryHealthCode = battery.healthCode,
            batteryCycleCount = battery.cycleCount,
            permissionGrants = permissionGrants,
            questionAnswers = questionAnswers,
        )
    }

    private suspend fun ensureElapsedAtLeast(startTimeMs: Long, targetElapsedMs: Long) {
        val elapsed = SystemClock.elapsedRealtime() - startTimeMs
        val remaining = targetElapsedMs - elapsed
        if (remaining > 0L) {
            delay(remaining)
        }
    }

    private suspend fun measureSpeedStorageAndSmoothness(): SpeedRawMeasurements {
        // 1. Maths loop (3 runs, median)
        val mathsMedianMs = runCatching {
            medianOf3 {
                val start = System.nanoTime()
                var acc = 0.0
                for (i in 1..1_200_000) {
                    val x = (i % 1000) * 0.001
                    acc += sin(x) * cos(x) + sqrt(x + 1.0)
                }
                if (acc.isNaN()) 0L else (System.nanoTime() - start) / 1_000_000L
            }
        }.getOrNull()

        // 2. Sorting test (250,000 items, 3 runs, median)
        val sortMedianMs = runCatching {
            val baseRandom = IntArray(250_000)
            val rng = Random(42)
            for (i in baseRandom.indices) {
                baseRandom[i] = rng.nextInt()
            }
            medianOf3 {
                val copy = baseRandom.copyOf()
                val start = System.nanoTime()
                copy.sort()
                val elapsed = (System.nanoTime() - start) / 1_000_000L
                if (copy[0] == Int.MIN_VALUE) elapsed else elapsed
            }
        }.getOrNull()

        // 3. Memory allocation test (24 MB touched, 3 runs, median)
        val memoryAllocMedianMs = runCatching {
            medianOf3 {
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
        }.getOrNull()

        // 4. Small random 4 KB writes and reads (2000 blocks in a temp file, deleted afterwards), capped at 6s
        val storageBlocksMs = withTimeoutOrNull(6_000L) {
            withContext(Dispatchers.IO) {
                runSmallRandomBlocksStorageTest()
            }
        }

        // 5. Smoothness during 4-second heavy animation via Choreographer, capped at 5s
        val smoothnessCapture = withTimeoutOrNull(5_000L) {
            measureFrameSmoothness4Seconds()
        } ?: Pair(SmoothnessStats(0, 0, null, null), 0L)

        return SpeedRawMeasurements(
            mathsMedianMs = mathsMedianMs,
            sortMedianMs = sortMedianMs,
            memoryAllocMedianMs = memoryAllocMedianMs,
            storageBlocksMs = storageBlocksMs,
            smoothnessStats = smoothnessCapture.first,
            smoothnessDurationMs = smoothnessCapture.second,
        )
    }

    private suspend fun runSmallRandomBlocksStorageTest(): Long? {
        val cacheDir = context.cacheDir
        val usableMb = cacheDir.usableSpace / (1024L * 1024L)
        // Require at least 32 MB free headroom before creating the ~8 MB temp file
        if (usableMb < 32L) {
            return null
        }

        val blockSize = SMALL_BLOCK_BYTES
        val blockCount = SMALL_BLOCK_COUNT
        val writeBlock = ByteArray(blockSize) { idx -> ((idx * 31) and 0x7F).toByte() }
        val readBlock = ByteArray(blockSize)

        val writeOrder = (0 until blockCount).shuffled(Random(2026))
        val readOrder = (0 until blockCount).shuffled(Random(2027))

        val tempFile = File(cacheDir, "$TEMP_PREFIX${System.nanoTime()}.tmp")
        return try {
            val startNs = System.nanoTime()
            RandomAccessFile(tempFile, "rw").use { raf ->
                raf.setLength(blockCount.toLong() * blockSize.toLong())

                // 2000 random 4 KB writes with periodic syncs
                for ((step, blockIdx) in writeOrder.withIndex()) {
                    if ((step and 0x1F) == 0) {
                        currentCoroutineContext().ensureActive()
                    }
                    raf.seek(blockIdx.toLong() * blockSize.toLong())
                    raf.write(writeBlock)
                    if (step > 0 && step % 250 == 0) {
                        raf.fd.sync()
                    }
                }
                raf.fd.sync()

                // 2000 random 4 KB reads
                for ((step, blockIdx) in readOrder.withIndex()) {
                    if ((step and 0x1F) == 0) {
                        currentCoroutineContext().ensureActive()
                    }
                    raf.seek(blockIdx.toLong() * blockSize.toLong())
                    raf.readFully(readBlock)
                }
            }
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun cleanupStaleTempFiles() {
        runCatching {
            context.cacheDir
                ?.listFiles { file -> file.name.startsWith(TEMP_PREFIX) }
                ?.forEach { it.delete() }
        }
    }

    private suspend fun measureFrameSmoothness4Seconds(): Pair<SmoothnessStats, Long> =
        withContext(Dispatchers.Main) {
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
                        if (totalElapsedMs >= SMOOTHNESS_DURATION_MS) {
                            finished = true
                            val stats = ScoringCalculator.computeSmoothnessStats(frameDeltasMs)
                            if (continuation.isActive) {
                                continuation.resume(stats to totalElapsedMs.toLong())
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

    private fun readBatteryHardware(): BatteryHardwareReading {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return BatteryHardwareReading(null, null, null, null)

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val levelPct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else null

        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = if (tempTenths != Int.MIN_VALUE && tempTenths > -200 && tempTenths < 1200) {
            tempTenths / 10.0
        } else {
            null
        }

        val healthRaw = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
        val healthCode = if (healthRaw >= 0) healthRaw else null

        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val rawCycles = intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
            if (rawCycles >= 0) rawCycles else null
        } else {
            null
        }

        return BatteryHardwareReading(
            levelPct = levelPct,
            tempC = tempC,
            healthCode = healthCode,
            cycleCount = cycleCount,
        )
    }

    private fun readStorageHardware(): StorageHardwareReading {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes
        val available = stat.availableBytes
        if (total <= 0L || available < 0L) {
            return StorageHardwareReading(null, null)
        }
        return StorageHardwareReading(totalBytes = total, availableBytes = available)
    }

    private fun readMemoryHardware(): MemoryHardwareReading {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return MemoryHardwareReading(null, null, false)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        if (info.totalMem <= 0L) {
            return MemoryHardwareReading(null, null, info.lowMemory)
        }
        return MemoryHardwareReading(
            totalBytes = info.totalMem,
            availableBytes = info.availMem,
            lowMemory = info.lowMemory,
        )
    }

    private inline fun medianOf3(block: () -> Long): Long {
        val runs = longArrayOf(block(), block(), block())
        runs.sort()
        return runs[1]
    }

    private companion object {
        const val TEMP_PREFIX = "phone_check_blocks_"
        const val SMALL_BLOCK_BYTES = 4096
        const val SMALL_BLOCK_COUNT = 2000
        const val SMOOTHNESS_DURATION_MS = 4000.0
    }
}
