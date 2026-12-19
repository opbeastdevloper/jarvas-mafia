package com.example.engines

import com.example.core.JarvisEngine
import com.example.core.PendingActionRequest
import java.util.UUID

sealed interface CommandClassification {
    data class SafeVolume(val targetPercent: Int?, val raise: Boolean?) : CommandClassification
    data class OpenSetting(val target: String) : CommandClassification
    data class OpenUrl(val url: String) : CommandClassification
    data class SummarizeUrl(val url: String) : CommandClassification
    data class OpenApp(val appName: String) : CommandClassification
    data class RequiresConfirmation(val request: PendingActionRequest) : CommandClassification
    data class UnsupportedPlatformAction(val reason: String) : CommandClassification
    data object GeneralAiQuery : CommandClassification
}

class SecurityEngine {

    private val urlRegex = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)
    private val domainRegex = Regex("\\b([a-zA-Z0-9-]+\\.(com|org|net|io|dev|ai|edu|gov|in|pk|co\\.uk)([^\\s]*)?)\\b", RegexOption.IGNORE_CASE)
    private val percentRegex = Regex("(\\d{1,3})\\s*%?")

    fun classifyInput(rawInput: String, requireConfirmCommands: Boolean): CommandClassification {
        val text = rawInput.trim()
        val lower = text.lowercase()

        // Explicit terminal / PC-only destructive or unsupported actions
        if (lower.startsWith("rm ") || lower.contains("format c:") || lower.contains("powershell") ||
            lower.contains("cmd.exe") || lower.contains("run command") || lower.contains("terminal command") ||
            lower.contains("click mouse") || lower.contains("type on keyboard") || lower.contains("close windows app")
        ) {
            return CommandClassification.UnsupportedPlatformAction(
                "For security and Android sandbox limits, Jarvis cannot execute arbitrary shell/terminal commands or inject Windows mouse/keyboard actions. I can explain the command or help you write a safe script instead."
            )
        }

        // Sending messages / emails always requires explicit confirmation
        if (lower.startsWith("send email") || lower.startsWith("email ") || lower.startsWith("send message")) {
            return CommandClassification.RequiresConfirmation(
                PendingActionRequest(
                    id = UUID.randomUUID().toString(),
                    title = "Draft & Open External Message",
                    description = "Jarvis will open your Android email/share app with this draft so you can review and send it manually. Nothing is sent automatically.",
                    engine = JarvisEngine.SECURITY,
                    actionType = "SEND_MESSAGE_DRAFT",
                    payload = text,
                    riskLabel = "External Communication",
                    confirmLabel = "Open Composer"
                )
            )
        }

        // Deleting files / notes / history always requires confirmation
        if (lower.startsWith("delete ") || lower.startsWith("remove ") || lower.contains("clear chat")) {
            return CommandClassification.RequiresConfirmation(
                PendingActionRequest(
                    id = UUID.randomUUID().toString(),
                    title = "Confirm Deletion Request",
                    description = "Deleting data cannot be undone. Confirm in the Memory, Documents, or Settings panel before removing any record.",
                    engine = JarvisEngine.SECURITY,
                    actionType = "DELETE_CONFIRM_NOTICE",
                    payload = text,
                    riskLabel = "Destructive Action",
                    confirmLabel = "Acknowledge"
                )
            )
        }

        // Summarize URL
        if ((lower.contains("summarize") || lower.contains("summary") || lower.contains("read website")) &&
            (urlRegex.containsMatchIn(text) || domainRegex.containsMatchIn(text))
        ) {
            val found = urlRegex.find(text)?.value ?: domainRegex.find(text)?.value ?: ""
            return CommandClassification.SummarizeUrl(found)
        }

        // Open website
        if (lower.startsWith("open website ") || lower.startsWith("launch website ") || lower.startsWith("go to ")) {
            val found = urlRegex.find(text)?.value
                ?: domainRegex.find(text)?.value
                ?: text.substringAfter(" ").trim()
            if (requireConfirmCommands) {
                return CommandClassification.RequiresConfirmation(
                    PendingActionRequest(
                        id = UUID.randomUUID().toString(),
                        title = "Open External Website",
                        description = "Allow Jarvis to open $found in your browser?",
                        engine = JarvisEngine.BROWSER,
                        actionType = "LAUNCH_URL",
                        payload = found,
                        riskLabel = "External Browser",
                        confirmLabel = "Open Site"
                    )
                )
            }
            return CommandClassification.OpenUrl(found)
        }

        // System volume controls (safe)
        if (lower.contains("volume")) {
            if (lower.contains("mute") || lower.contains("silent") || lower.contains("zero")) {
                return CommandClassification.SafeVolume(targetPercent = 0, raise = null)
            }
            if (lower.contains("max") || lower.contains("full")) {
                return CommandClassification.SafeVolume(targetPercent = 100, raise = null)
            }
            val pctMatch = percentRegex.find(lower)?.groupValues?.get(1)?.toIntOrNull()
            if (pctMatch != null && pctMatch in 0..100 && (lower.contains("set") || lower.contains("to ") || lower.contains("%"))) {
                return CommandClassification.SafeVolume(targetPercent = pctMatch, raise = null)
            }
            if (lower.contains("up") || lower.contains("increase") || lower.contains("raise") || lower.contains("louder")) {
                return CommandClassification.SafeVolume(targetPercent = null, raise = true)
            }
            if (lower.contains("down") || lower.contains("decrease") || lower.contains("lower") || lower.contains("quieter")) {
                return CommandClassification.SafeVolume(targetPercent = null, raise = false)
            }
        }

        // Open Android settings
        if (lower.startsWith("open ") && lower.contains("setting")) {
            val target = when {
                "wifi" in lower || "wi-fi" in lower -> "wifi"
                "bluetooth" in lower -> "bluetooth"
                "display" in lower || "brightness" in lower -> "display"
                "sound" in lower || "audio" in lower -> "sound"
                "battery" in lower -> "battery"
                "app" in lower -> "apps"
                else -> "system"
            }
            return CommandClassification.OpenSetting(target)
        }

        // Open installed app
        if (lower.startsWith("open ") || lower.startsWith("launch ")) {
            val appName = text.replaceFirst(Regex("^(open|launch)\\s+", RegexOption.IGNORE_CASE), "").trim()
            if (appName.isNotEmpty() && !appName.contains(".com") && appName.length <= 40) {
                if (requireConfirmCommands) {
                    return CommandClassification.RequiresConfirmation(
                        PendingActionRequest(
                            id = UUID.randomUUID().toString(),
                            title = "Launch Installed App",
                            description = "Allow Jarvis to search for and launch \"$appName\" on this device?",
                            engine = JarvisEngine.AUTOMATION,
                            actionType = "OPEN_APP",
                            payload = appName,
                            riskLabel = "Device Action",
                            confirmLabel = "Launch App"
                        )
                    )
                }
                return CommandClassification.OpenApp(appName)
            }
        }

        return CommandClassification.GeneralAiQuery
    }

    fun requestDeleteConfirmation(title: String, description: String, actionType: String, payload: String): PendingActionRequest {
        return PendingActionRequest(
            id = UUID.randomUUID().toString(),
            title = title,
            description = description,
            engine = JarvisEngine.SECURITY,
            actionType = actionType,
            payload = payload,
            riskLabel = "Permanent Deletion",
            confirmLabel = "Delete"
        )
    }
}
