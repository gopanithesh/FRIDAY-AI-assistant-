package com.personal.assistant.action.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AppLauncherManager"

interface AppLauncherManager {
    fun resolveApp(appNameOrPackage: String): Result<String>
    fun launchApp(appNameOrPackage: String): Result<String>
}

/**
 * AppLauncherManager handles deterministic discovery and instant launching of installed Android applications.
 */
@Singleton
class AppLauncherManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AppLauncherManager {

    private val commonPackageMap = mapOf(
        "youtube" to "com.google.android.youtube",
        "whatsapp" to "com.whatsapp",
        "chrome" to "com.android.chrome",
        "google chrome" to "com.android.chrome",
        "settings" to "com.android.settings",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "gmail" to "com.google.android.gm",
        "email" to "com.google.android.gm",
        "spotify" to "com.spotify.music",
        "clock" to "com.google.android.deskclock",
        "alarm" to "com.google.android.deskclock",
        "calculator" to "com.google.android.calculator",
        "camera" to "com.google.android.GoogleCamera",
        "play store" to "com.android.vending",
        "google play" to "com.android.vending"
    )

    private fun cleanAppName(raw: String): String {
        return raw.trim()
            .replace(Regex("^(?i)(?:open|launch|start|open\\s+app|launch\\s+app)\\s+"), "")
            .trim()
    }

    private fun matchesAppLabel(label: String, query: String): Boolean {
        val l = label.lowercase(Locale.getDefault())
        val q = query.lowercase(Locale.getDefault())
        if (l == q) return true
        if (l.startsWith(q)) return true
        if (q.length >= 3 && l.contains(q)) return true
        return false
    }

    override fun resolveApp(appNameOrPackage: String): Result<String> {
        val cleanName = cleanAppName(appNameOrPackage)
        val query = cleanName.lowercase(Locale.getDefault())
        if (query.isBlank()) {
            return Result.failure(IllegalArgumentException("App name cannot be empty."))
        }

        val pm = context.packageManager

        // 1. Check known package mapping
        val mappedPackage = commonPackageMap[query]
        if (mappedPackage != null) {
            val directIntent = pm.getLaunchIntentForPackage(mappedPackage)
            if (directIntent != null) {
                return Result.success(cleanName.replaceFirstChar { it.uppercase() })
            }
        }

        // 2. Direct package check
        val packageIntent = pm.getLaunchIntentForPackage(cleanName)
        if (packageIntent != null) {
            return Result.success(cleanName)
        }

        // 3. Search launcher activities by app label
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos: List<ResolveInfo> = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (e: Exception) {
            emptyList()
        }

        for (info in resolveInfos) {
            val label = info.loadLabel(pm).toString()
            if (matchesAppLabel(label, query)) {
                return Result.success(label)
            }
        }

        return Result.failure(IllegalStateException("App '$cleanName' was not found or is not installed on this device."))
    }

    override fun launchApp(appNameOrPackage: String): Result<String> {
        val cleanName = cleanAppName(appNameOrPackage)
        val query = cleanName.lowercase(Locale.getDefault())
        val pm = context.packageManager
        Log.d(TAG, "[APP_LAUNCH_DEBUG] NATIVE API CALLED: launchApp('$cleanName')")

        // 1. Check known packages
        val targetPackage = commonPackageMap[query]
        var launchIntent = if (targetPackage != null) pm.getLaunchIntentForPackage(targetPackage) else null
        var resolvedLabel = cleanName.replaceFirstChar { it.uppercase() }

        // 2. Direct package name
        if (launchIntent == null) {
            launchIntent = pm.getLaunchIntentForPackage(cleanName)
        }

        // 3. Search installed apps by label
        if (launchIntent == null) {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = try {
                pm.queryIntentActivities(mainIntent, 0)
            } catch (_: Exception) {
                emptyList()
            }

            for (info in resolveInfos) {
                val label = info.loadLabel(pm).toString()
                if (matchesAppLabel(label, query)) {
                    val pkg = info.activityInfo.packageName
                    launchIntent = pm.getLaunchIntentForPackage(pkg)
                    resolvedLabel = label
                    if (launchIntent != null) break
                }
            }
        }

        if (launchIntent == null) {
            Log.e(TAG, "[APP_LAUNCH_DEBUG] NATIVE RESULT: Failed to find launch intent for '$cleanName'")
            return Result.failure(IllegalStateException("Cannot open '$cleanName': Application is not installed on this device."))
        }

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            Log.d(TAG, "[APP_LAUNCH_DEBUG] NATIVE RESULT: Successfully launched $resolvedLabel")
            Result.success("Opening $resolvedLabel...")
        } catch (e: Exception) {
            Log.e(TAG, "[APP_LAUNCH_DEBUG] NATIVE RESULT: Exception launching application '$resolvedLabel'", e)
            Result.failure(e)
        }
    }
}
