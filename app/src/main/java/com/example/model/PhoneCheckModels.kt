package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeAmberRed
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.GaugeTeal
import java.time.LocalDate

enum class CheckRoute(val label: String) {
    QUICK("Quick check"),
    FULL("Full check"),
}

enum class ManualTestId(
    val stepNumber: Int,
    val title: String,
    val introSentence: String,
    val durationSeconds: Int,
) {
    SCREEN(
        stepNumber = 1,
        title = "Screen",
        introSentence = "Touch every box on the screen with your finger. Boxes turn green.",
        durationSeconds = 30,
    ),
    BUTTONS(
        stepNumber = 2,
        title = "Buttons",
        introSentence = "Press the power button once. The screen goes dark. Press it again to wake the phone.",
        durationSeconds = 45,
    ),
    SPEAKER(
        stepNumber = 3,
        title = "Speaker",
        introSentence = "Count how many beeps play from your main speaker.",
        durationSeconds = 30,
    ),
    EARPIECE(
        stepNumber = 4,
        title = "Earpiece",
        introSentence = "Hold the top of your phone to your ear.",
        durationSeconds = 30,
    ),
    VIBRATION(
        stepNumber = 5,
        title = "Vibration",
        introSentence = "Hold your phone and count how many times it buzzes.",
        durationSeconds = 30,
    ),
    MICROPHONE(
        stepNumber = 6,
        title = "Microphone",
        introSentence = "Say hello loudly for 3 seconds.",
        durationSeconds = 30,
    ),
    CHARGING(
        stepNumber = 7,
        title = "Charging",
        introSentence = "Plug in your charger now.",
        durationSeconds = 30,
    ),
    CAMERA_AND_TORCH(
        stepNumber = 8,
        title = "Camera and torch",
        introSentence = "We will show your rear and front cameras, then turn on your torch light.",
        durationSeconds = 30,
    );

    companion object {
        const val TOTAL_FULL_CHECK_TESTS = 8
    }
}

enum class PartCheckStatus(val label: String) {
    PASSED("Working"),
    FAILED("Not working"),
    NOT_CHECKED("Not checked"),
}

data class HardwarePartsReport(
    val touchScreen: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val powerButton: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val charging: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val microphone: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val speaker: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val earpiece: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val camera: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val volumeUpButton: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val volumeDownButton: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val torch: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val vibration: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
) {
    fun hasAnyCheckedPart(): Boolean = listOf(
        touchScreen,
        powerButton,
        charging,
        microphone,
        speaker,
        earpiece,
        camera,
        volumeUpButton,
        volumeDownButton,
        torch,
        vibration,
    ).any { it != PartCheckStatus.NOT_CHECKED }
}

data class PermissionGrants(
    val usageAccessGranted: Boolean = false,
    val microphoneGranted: Boolean = false,
    val cameraGranted: Boolean = false,
    val usageAccessSkipped: Boolean = false,
    val microphoneSkipped: Boolean = false,
    val cameraSkipped: Boolean = false,
)

data class QuestionAnswers(
    val batteryLifeAnswer: String? = null,
    val hangFrequencyAnswer: String? = null,
    val unexpectedShutdownAnswer: String? = null,
    val heatAnswer: String? = null,
) {
    fun answerAt(index: Int): String? = when (index) {
        0 -> batteryLifeAnswer
        1 -> hangFrequencyAnswer
        2 -> unexpectedShutdownAnswer
        3 -> heatAnswer
        else -> null
    }

    fun withAnswer(index: Int, answer: String): QuestionAnswers = when (index) {
        0 -> copy(batteryLifeAnswer = answer)
        1 -> copy(hangFrequencyAnswer = answer)
        2 -> copy(unexpectedShutdownAnswer = answer)
        3 -> copy(heatAnswer = answer)
        else -> this
    }
}

enum class ScoreBand(
    val label: String,
    val color: Color,
    val verdictHeading: String,
    val verdictBody: String,
) {
    IN_GREAT_SHAPE(
        label = "In great shape",
        color = GaugeTeal,
        verdictHeading = "Your phone is doing great",
        verdictBody = "It runs well and has plenty of life left.",
    ),
    STILL_GOOD(
        label = "Still good",
        color = GaugeTeal,
        verdictHeading = "Your phone is still doing well",
        verdictBody = "No need to rush. Keep an eye on it.",
    ),
    GETTING_TIRED(
        label = "Getting tired",
        color = GaugeAmber,
        verdictHeading = "Start planning for a new phone",
        verdictBody = "Your phone has slowed down. It still works, but plan to change it within the next 6 months.",
    ),
    STRUGGLING(
        label = "Struggling",
        color = GaugeAmberRed,
        verdictHeading = "It is time to change your phone",
        verdictBody = "Your phone is struggling to keep up. Change it in the next few weeks if you can.",
    ),
    FINISHED(
        label = "Finished",
        color = GaugeRed,
        verdictHeading = "Your phone has done its work",
        verdictBody = "It is struggling badly. Changing it now will make your days easier.",
    ),
}

enum class UserType(val label: String) {
    LIGHT("Light user"),
    REGULAR("Regular user"),
    HEAVY("Heavy user"),
    POWER("Power user"),
}

enum class PhoneTier(val label: String) {
    BUDGET("Budget"),
    MIDRANGE("Midrange"),
    FLAGSHIP("Flagship"),
}

enum class CheckStage {
    SPEED,
    BATTERY,
    SPACE,
    UPDATES,
}

enum class StageStatus {
    WAITING,
    IN_PROGRESS,
    DONE,
}

data class PartOutcome(
    val score: Int?,
    val available: Boolean,
    val summary: String,
)

data class PhoneIssue(
    val severity: Int,
    val message: String,
)

data class ManualTestAttemptLog(
    val testName: String,
    val playedCount: Int,
    val chosenCount: Int?,
)

data class RawCheckReadings(
    val route: CheckRoute = CheckRoute.QUICK,
    val checkDate: LocalDate = LocalDate.now(),
    val mathsMedianMs: Long? = null,
    val sortMedianMs: Long? = null,
    val memoryAllocMedianMs: Long? = null,
    val storageBlocksMs: Long? = null,
    val storageBlockCount: Int = 2000,
    val totalFrames: Int = 0,
    val slowFramesOver24Ms: Int = 0,
    val slowest1PctAvgMs: Double? = null,
    val smoothnessDurationMs: Long = 0L,
    val totalMemoryBytes: Long? = null,
    val availableMemoryBytes: Long? = null,
    val lowMemoryFlag: Boolean = false,
    val totalStorageBytes: Long? = null,
    val availableStorageBytes: Long? = null,
    val androidVersionName: String = "",
    val sdkInt: Int = 0,
    val securityPatchIso: String? = null,
    val batteryLevelPct: Int? = null,
    val batteryTempC: Double? = null,
    val batteryHealthCode: Int? = null,
    val batteryCycleCount: Int? = null,
    val userType: UserType = UserType.REGULAR,
    val usedUsageData: Boolean = false,
    val permissionGrants: PermissionGrants = PermissionGrants(),
    val questionAnswers: QuestionAnswers? = null,
    val partsReport: HardwarePartsReport = HardwarePartsReport(),
    val rearCameraStatus: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val frontCameraStatus: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val chargerTypeLabel: String? = null,
    val chargingSpeedLabel: String? = null,
    val loosePortDetected: Boolean = false,
    val manualAttemptLogs: List<ManualTestAttemptLog> = emptyList(),
)

data class PhoneCheckResult(
    val totalScore: Int,
    val band: ScoreBand,
    val adviceBand: ScoreBand = band,
    val userType: UserType,
    val recommendedTier: PhoneTier,
    val keepCurrentPhone: Boolean,
    val keepSummary: String?,
    val speedOutcome: PartOutcome,
    val smoothnessOutcome: PartOutcome = PartOutcome(null, false, "Could not check"),
    val storageSpeedOutcome: PartOutcome = PartOutcome(null, false, "Could not check"),
    val batteryOutcome: PartOutcome,
    val spaceOutcome: PartOutcome,
    val updatesOutcome: PartOutcome,
    val memoryOutcome: PartOutcome,
    val experienceOutcome: PartOutcome = PartOutcome(null, false, "Could not check"),
    val partsOutcome: PartOutcome = PartOutcome(null, false, "Not checked"),
    val usedUsageData: Boolean,
    val route: CheckRoute = CheckRoute.QUICK,
    val questionAnswers: QuestionAnswers? = null,
    val permissionGrants: PermissionGrants = PermissionGrants(),
    val issues: List<PhoneIssue> = emptyList(),
    val appliedHardRules: List<String> = emptyList(),
    val rawReadings: RawCheckReadings = RawCheckReadings(route = route),
)

fun bandForScore(score: Int): ScoreBand = when {
    score >= 85 -> ScoreBand.IN_GREAT_SHAPE
    score >= 70 -> ScoreBand.STILL_GOOD
    score >= 50 -> ScoreBand.GETTING_TIRED
    score >= 30 -> ScoreBand.STRUGGLING
    else -> ScoreBand.FINISHED
}

fun recommendationFor(score: Int, userType: UserType): Triple<PhoneTier, Boolean, String?> {
    val tier = when (userType) {
        UserType.LIGHT -> PhoneTier.BUDGET
        UserType.REGULAR -> if (score < 50) PhoneTier.MIDRANGE else PhoneTier.BUDGET
        UserType.HEAVY -> PhoneTier.MIDRANGE
        UserType.POWER -> PhoneTier.FLAGSHIP
    }
    val keep = score >= 70
    val keepNote = when {
        score >= 85 -> "About 2 more years"
        score >= 70 -> "About 12 more months"
        else -> null
    }
    return Triple(tier, keep, keepNote)
}

fun speedRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 72 -> "Fast"
        outcome.score >= 45 -> "Slow at times"
        else -> "Slow"
    }
}

fun smoothnessRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 75 -> "Fast"
        outcome.score >= 45 -> "Slow at times"
        else -> "Slow"
    }
}

fun batteryRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 75 -> "Strong"
        outcome.score >= 45 -> "Holding up"
        else -> "Weak"
    }
}

fun spaceRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 70 -> "Plenty left"
        outcome.score >= 35 -> "Getting full"
        else -> "Almost full"
    }
}

fun memoryRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 70 -> "Plenty"
        outcome.score >= 40 -> "Getting tight"
        else -> "Very tight"
    }
}

fun updatesRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 75 -> "Up to date"
        outcome.score >= 42 -> "Ending soon"
        else -> "No longer updated"
    }
}

fun experienceRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 75 -> "Doing well"
        outcome.score >= 45 -> "Mixed"
        else -> "Struggling"
    }
}

data class FullCheckPartRow(
    val name: String,
    val status: PartCheckStatus,
    val detail: String? = null,
)

fun buildFullCheckPartRows(report: HardwarePartsReport): List<FullCheckPartRow> =
    buildFullCheckPartRows(
        RawCheckReadings(
            route = CheckRoute.FULL,
            partsReport = report,
        ),
    )

fun buildFullCheckPartRows(readings: RawCheckReadings): List<FullCheckPartRow> {
    val report = readings.partsReport
    val buttonStatuses = listOf(report.powerButton, report.volumeUpButton, report.volumeDownButton)
    val buttonsStatus = when {
        buttonStatuses.any { it == PartCheckStatus.FAILED } -> PartCheckStatus.FAILED
        buttonStatuses.all { it == PartCheckStatus.PASSED } -> PartCheckStatus.PASSED
        buttonStatuses.any { it == PartCheckStatus.PASSED } -> PartCheckStatus.PASSED
        else -> PartCheckStatus.NOT_CHECKED
    }
    val buttonFailureDetail = buildList {
        if (report.volumeUpButton == PartCheckStatus.FAILED) add("Volume up not responding")
        if (report.volumeDownButton == PartCheckStatus.FAILED) add("Volume down not responding")
        if (report.powerButton == PartCheckStatus.FAILED) add("Power button not responding")
    }.takeIf { it.isNotEmpty() }?.joinToString(", ")

    val cameraAndTorchStatus = when {
        report.camera == PartCheckStatus.FAILED || report.torch == PartCheckStatus.FAILED -> PartCheckStatus.FAILED
        report.camera == PartCheckStatus.PASSED || report.torch == PartCheckStatus.PASSED -> PartCheckStatus.PASSED
        else -> PartCheckStatus.NOT_CHECKED
    }
    val cameraTorchDetail = buildList {
        if (readings.rearCameraStatus == PartCheckStatus.FAILED) add("Rear camera not clear")
        if (readings.frontCameraStatus == PartCheckStatus.FAILED) add("Front camera not clear")
        if (report.camera == PartCheckStatus.FAILED &&
            readings.rearCameraStatus != PartCheckStatus.FAILED &&
            readings.frontCameraStatus != PartCheckStatus.FAILED
        ) {
            add("Camera not clear")
        }
        if (report.torch == PartCheckStatus.FAILED) add("Torch did not turn on")
    }.takeIf { it.isNotEmpty() }?.joinToString(", ")

    val chargingDetail = if (report.charging == PartCheckStatus.FAILED) {
        if (readings.loosePortDetected) {
            "Charging kept cutting out"
        } else {
            "Charger not detected"
        }
    } else {
        null
    }

    return listOf(
        FullCheckPartRow(
            name = "Screen",
            status = report.touchScreen,
            detail = if (report.touchScreen == PartCheckStatus.FAILED) "Part of the screen not responding" else null,
        ),
        FullCheckPartRow(
            name = "Buttons",
            status = buttonsStatus,
            detail = buttonFailureDetail,
        ),
        FullCheckPartRow(
            name = "Speaker",
            status = report.speaker,
            detail = if (report.speaker == PartCheckStatus.FAILED) "Speaker weak or not responding" else null,
        ),
        FullCheckPartRow(
            name = "Earpiece",
            status = report.earpiece,
            detail = if (report.earpiece == PartCheckStatus.FAILED) "Earpiece weak or not responding" else null,
        ),
        FullCheckPartRow(
            name = "Vibration",
            status = report.vibration,
            detail = if (report.vibration == PartCheckStatus.FAILED) "Vibration not responding" else null,
        ),
        FullCheckPartRow(
            name = "Microphone",
            status = report.microphone,
            detail = if (report.microphone == PartCheckStatus.FAILED) "Microphone could not pick up voice" else null,
        ),
        FullCheckPartRow(
            name = "Charging",
            status = report.charging,
            detail = chargingDetail,
        ),
        FullCheckPartRow(
            name = "Camera and torch",
            status = cameraAndTorchStatus,
            detail = cameraTorchDetail,
        ),
    )
}

fun tierExplanationText(userType: UserType, tier: PhoneTier): String {
    return when (userType) {
        UserType.LIGHT ->
            "As a light user, you mostly use calls, messages, and simple browsing. A budget phone handles that easily."
        UserType.REGULAR ->
            if (tier == PhoneTier.MIDRANGE) {
                "As a regular user whose phone has worn down, a midrange phone will feel smoother and last you longer."
            } else {
                "As a regular user, you use everyday apps and messaging steadily. A budget phone gives you everything you need."
            }
        UserType.HEAVY ->
            "As a heavy user, you use games and many apps every day. A budget phone will struggle, and a flagship is more than you need."
        UserType.POWER ->
            "As a power user, you push your phone hard with demanding apps, games, and video every day. A flagship is built to keep up."
    }
}
