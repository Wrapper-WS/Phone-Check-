package com.example.diagnostic

import android.content.Context
import com.example.model.PhoneCheckResult
import java.time.LocalDate

data class SavedCheckRecord(
    val score: Int,
    val dateIso: String,
    val bandLabel: String,
    val userTypeLabel: String,
    val recommendedTierLabel: String,
)

class ResultStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveResult(result: PhoneCheckResult, date: LocalDate = LocalDate.now()): SavedCheckRecord {
        val record = SavedCheckRecord(
            score = result.totalScore,
            dateIso = date.toString(),
            bandLabel = result.band.label,
            userTypeLabel = result.userType.label,
            recommendedTierLabel = result.recommendedTier.label,
        )
        prefs.edit()
            .putInt(KEY_LAST_SCORE, record.score)
            .putString(KEY_LAST_DATE, record.dateIso)
            .putString(KEY_LAST_BAND, record.bandLabel)
            .putString(KEY_LAST_USER_TYPE, record.userTypeLabel)
            .putString(KEY_LAST_TIER, record.recommendedTierLabel)
            .apply()
        return record
    }

    fun getLastSavedResult(): SavedCheckRecord? {
        if (!prefs.contains(KEY_LAST_SCORE)) return null
        val score = prefs.getInt(KEY_LAST_SCORE, -1)
        val date = prefs.getString(KEY_LAST_DATE, null) ?: return null
        if (score < 0) return null
        return SavedCheckRecord(
            score = score,
            dateIso = date,
            bandLabel = prefs.getString(KEY_LAST_BAND, "") ?: "",
            userTypeLabel = prefs.getString(KEY_LAST_USER_TYPE, "") ?: "",
            recommendedTierLabel = prefs.getString(KEY_LAST_TIER, "") ?: "",
        )
    }

    private companion object {
        const val PREFS_NAME = "phone_check_saved_results"
        const val KEY_LAST_SCORE = "last_score"
        const val KEY_LAST_DATE = "last_date"
        const val KEY_LAST_BAND = "last_band"
        const val KEY_LAST_USER_TYPE = "last_user_type"
        const val KEY_LAST_TIER = "last_tier"
    }
}
