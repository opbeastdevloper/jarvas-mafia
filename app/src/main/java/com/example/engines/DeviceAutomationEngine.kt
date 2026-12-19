package com.example.engines

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import java.util.Locale

data class AutomationResult(
    val success: Boolean,
    val message: String,
    val engine: String = "AUTOMATION"
)

class DeviceAutomationEngine(private val context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun getVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((current * 100f) / max).toInt().coerceIn(0, 100)
    }

    fun setVolumePercent(percent: Int): AutomationResult {
        return try {
            val clamped = percent.coerceIn(0, 100)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((clamped / 100f) * max).toInt().coerceIn(0, max)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val actual = getVolumePercent()
            AutomationResult(true, "Media volume set to $actual%.")
        } catch (e: SecurityException) {
            AutomationResult(false, "Cannot adjust volume due to Do Not Disturb or system restriction: ${e.message}")
        } catch (e: Exception) {
            AutomationResult(false, "Volume control failed: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun adjustVolume(raise: Boolean): AutomationResult {
        return try {
            val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            AutomationResult(true, "Media volume adjusted to ${getVolumePercent()}%.")
        } catch (e: Exception) {
            AutomationResult(false, "Failed to adjust volume: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun openAndroidSetting(target: String): AutomationResult {
        val action = when (target.lowercase(Locale.ROOT)) {
            "wifi", "wi-fi", "internet" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness", "screen" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "apps", "applications" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launchActivityIntent(Intent(action), "Opened Android $target settings.")
    }

    fun openAppByQuery(query: String): AutomationResult {
        val normalized = query.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) {
            return AutomationResult(false, "Please specify an app name to launch.")
        }
        return try {
            val pm = appContext.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            val candidates = pm.queryIntentActivities(mainIntent, 0)
            val match = candidates.firstOrNull { resolveInfo ->
                val label = resolveInfo.loadLabel(pm).toString().lowercase(Locale.ROOT)
                val pkg = resolveInfo.activityInfo.packageName.lowercase(Locale.ROOT)
                label == normalized || label.contains(normalized) || pkg.contains(normalized)
            }
            if (match == null) {
                return AutomationResult(false, "Could not find an installed app matching \"$query\" on this Android device.")
            }
            val launchIntent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
                ?: return AutomationResult(false, "Found \"$query\" but it does not expose a launchable activity.")
            launchActivityIntent(launchIntent, "Launched ${match.loadLabel(pm)}.")
        } catch (e: Exception) {
            AutomationResult(false, "Failed to launch \"$query\": ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun composeEmail(recipient: String, subject: String, body: String): AutomationResult {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(recipient.trim())}")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launchActivityIntent(intent, "Opened email composer for review. No message was auto-sent.")
    }

    fun shareText(subject: String, body: String): AutomationResult {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(shareIntent, "Share via")
        return launchActivityIntent(chooser, "Opened share sheet. Choose an app to send.")
    }

    private fun launchActivityIntent(intent: Intent, successMessage: String): AutomationResult {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AutomationResult(true, successMessage)
        } catch (e: Exception) {
            AutomationResult(false, "Android could not complete this action: ${e.localizedMessage ?: "No handler app found."}")
        }
    }
}
