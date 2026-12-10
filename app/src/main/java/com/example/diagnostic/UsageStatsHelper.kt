package com.example.diagnostic

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.example.model.UserType
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max

data class UsageAnalysis(
    val userType: UserType,
    val usedUsageData: Boolean,
    val avgDailyMinutes: Int = 0,
    val avgAppsPerDay: Int = 0,
)

object UsageStatsHelper {

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    fun buildUsageAccessSettingsIntent(context: Context): Intent {
        val targeted = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        return if (targeted.resolveActivity(context.packageManager) != null) {
            targeted
        } else {
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
    }

    fun analyzeLast14Days(context: Context): UsageAnalysis {
        if (!hasUsageAccess(context)) {
            return UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)
        }

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)

        val endTime = System.currentTimeMillis()
        val startTime = endTime - 14L * 24L * 60L * 60L * 1000L

        val stats: List<UsageStats> = try {
            usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                startTime,
                endTime,
            ).orEmpty()
        } catch (_: SecurityException) {
            return UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)
        }

        if (stats.isEmpty()) {
            return UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)
        }

        val pm = context.packageManager
        val zone = ZoneId.systemDefault()
        val activeDays = mutableSetOf<String>()
        val dailyApps = mutableMapOf<String, MutableSet<String>>()

        var totalForegroundMs = 0L
        var heavyMediaMs = 0L
        var messagingAndCallMs = 0L

        for (entry in stats) {
            val fgMs = entry.totalTimeInForeground
            if (fgMs < 15_000L) continue

            val pkg = entry.packageName
            if (isSystemNoisePackage(pkg)) continue

            val dayKey = Instant.ofEpochMilli(entry.firstTimeStamp)
                .atZone(zone)
                .toLocalDate()
                .toString()

            activeDays.add(dayKey)
            totalForegroundMs += fgMs

            if (fgMs >= 60_000L) {
                dailyApps.getOrPut(dayKey) { mutableSetOf() }.add(pkg)
            }

            when (classifyPackage(pm, pkg)) {
                AppBucket.HEAVY_MEDIA -> heavyMediaMs += fgMs
                AppBucket.COMMUNICATION -> messagingAndCallMs += fgMs
                AppBucket.OTHER -> Unit
            }
        }

        // Require at least 5 minutes of tracked foreground time to treat as meaningful data
        if (totalForegroundMs < 5 * 60_000L || activeDays.isEmpty()) {
            return UsageAnalysis(userType = UserType.REGULAR, usedUsageData = false)
        }

        val dayCount = max(1, activeDays.size)
        val avgDailyMs = totalForegroundMs.toDouble() / dayCount.toDouble()
        val avgDailyHours = avgDailyMs / 3_600_000.0
        val avgDailyMinutes = (avgDailyMs / 60_000.0).toInt()
        val avgAppsPerDay = dailyApps.values.sumOf { it.size }.toDouble() / dayCount.toDouble()

        val mediaVsCommDenominator = max(1L, heavyMediaMs + messagingAndCallMs)
        val heavyMediaShare = heavyMediaMs.toDouble() / totalForegroundMs.toDouble()
        val mediaDominanceOverComm = heavyMediaMs.toDouble() / mediaVsCommDenominator.toDouble()

        val userType = when {
            avgDailyHours >= 5.5 ||
                (avgDailyHours >= 4.0 && heavyMediaShare >= 0.35) ||
                (avgAppsPerDay >= 14.0 && mediaDominanceOverComm >= 0.55) -> UserType.POWER

            avgDailyHours >= 3.5 ||
                (avgDailyHours >= 2.25 && heavyMediaShare >= 0.25) ||
                avgAppsPerDay >= 10.0 -> UserType.HEAVY

            avgDailyHours < 1.5 &&
                avgAppsPerDay <= 5.5 &&
                heavyMediaShare < 0.20 -> UserType.LIGHT

            else -> UserType.REGULAR
        }

        return UsageAnalysis(
            userType = userType,
            usedUsageData = true,
            avgDailyMinutes = avgDailyMinutes,
            avgAppsPerDay = avgAppsPerDay.toInt(),
        )
    }

    private enum class AppBucket {
        HEAVY_MEDIA,
        COMMUNICATION,
        OTHER,
    }

    private fun isSystemNoisePackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.systemui" ||
            lower == "android" ||
            lower.contains("launcher") ||
            lower.contains("permissioncontroller") ||
            lower.contains("packageinstaller")
    }

    private fun classifyPackage(pm: PackageManager, pkg: String): AppBucket {
        val lower = pkg.lowercase()

        // First check Android's official application category (API 26+)
        val appCategory = runCatching {
            pm.getApplicationInfo(pkg, 0).category
        }.getOrNull()

        when (appCategory) {
            ApplicationInfo.CATEGORY_GAME,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_IMAGE -> return AppBucket.HEAVY_MEDIA
            ApplicationInfo.CATEGORY_SOCIAL -> {
                if (lower.contains("tiktok") || lower.contains("instagram") || lower.contains("snapchat")) {
                    return AppBucket.HEAVY_MEDIA
                }
            }
        }

        if (
            lower.contains("game") ||
            lower.contains("youtube") ||
            lower.contains("netflix") ||
            lower.contains("twitch") ||
            lower.contains("tiktok") ||
            lower.contains("camera") ||
            lower.contains("photo") ||
            lower.contains("video") ||
            lower.contains("editor") ||
            lower.contains("capcut") ||
            lower.contains("lightroom") ||
            lower.contains("premiere") ||
            lower.contains("snapseed") ||
            lower.contains("pubg") ||
            lower.contains("roblox") ||
            lower.contains("genshin")
        ) {
            return AppBucket.HEAVY_MEDIA
        }

        if (
            lower.contains("whatsapp") ||
            lower.contains("telegram") ||
            lower.contains("messaging") ||
            lower.contains("mms") ||
            lower.contains("sms") ||
            lower.contains("messenger") ||
            lower.contains("signal") ||
            lower.contains("viber") ||
            lower.contains("dialer") ||
            lower.contains("telecom") ||
            lower.contains("phone") ||
            lower.contains("contacts")
        ) {
            return AppBucket.COMMUNICATION
        }

        return AppBucket.OTHER
    }
}
