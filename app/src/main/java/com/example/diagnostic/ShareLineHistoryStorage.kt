package com.example.diagnostic

import android.content.Context
import com.example.model.ScoreBand
import com.example.model.ShareCardCopy
import com.example.model.ShareCardCopyPool

class ShareLineHistoryStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun pickAndRecord(band: ScoreBand, currentCopy: ShareCardCopy? = null): ShareCardCopy {
        val recent = getRecentKeys().toMutableList()
        val picked = ShareCardCopyPool.pickRandomFor(
            band = band,
            recentKeys = recent,
            currentCopy = currentCopy,
        )
        recent.removeAll { it == picked.storageKey }
        recent.add(picked.storageKey)
        while (recent.size > MAX_RECENT_PAIRS) {
            recent.removeAt(0)
        }
        saveRecentKeys(recent)
        return picked
    }

    fun getRecentKeys(): List<String> {
        val raw = prefs.getString(KEY_RECENT_LINES, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(SEPARATOR).filter { it.isNotBlank() }
    }

    private fun saveRecentKeys(keys: List<String>) {
        prefs.edit()
            .putString(KEY_RECENT_LINES, keys.joinToString(SEPARATOR))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "phone_check_share_line_history"
        const val KEY_RECENT_LINES = "recent_pairs"
        const val SEPARATOR = "\u001E"
        const val MAX_RECENT_PAIRS = 12
    }
}
