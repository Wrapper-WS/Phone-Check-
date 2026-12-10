package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeAmberRed
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.GaugeTeal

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

data class PhoneCheckResult(
    val totalScore: Int,
    val band: ScoreBand,
    val userType: UserType,
    val recommendedTier: PhoneTier,
    val keepCurrentPhone: Boolean,
    val keepSummary: String?,
    val speedOutcome: PartOutcome,
    val batteryOutcome: PartOutcome,
    val spaceOutcome: PartOutcome,
    val updatesOutcome: PartOutcome,
    val memoryOutcome: PartOutcome,
    val usedUsageData: Boolean,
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

fun batteryRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 75 -> "Strong"
        outcome.score >= 50 -> "Holding up"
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

fun updatesRatingWord(outcome: PartOutcome): String {
    if (!outcome.available || outcome.score == null) return "Could not check"
    return when {
        outcome.score >= 75 -> "Up to date"
        outcome.score >= 42 -> "Ending soon"
        else -> "No longer updated"
    }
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
