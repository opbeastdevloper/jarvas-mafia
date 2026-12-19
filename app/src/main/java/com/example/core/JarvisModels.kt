package com.example.core

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PreferredLanguage(val code: String, val displayName: String, val localeTag: String) {
    AUTO("AUTO", "Auto (EN/HI/UR)", "en-US"),
    EN("EN", "English", "en-US"),
    HI("HI", "हिन्दी (Hindi)", "hi-IN"),
    UR("UR", "اردو (Urdu)", "ur-PK");

    companion object {
        fun fromRaw(raw: String?): PreferredLanguage =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

enum class ThemeMode(val label: String) {
    DARK("Dark Hologram"),
    LIGHT("Clean Daylight"),
    SYSTEM("System Default");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    FACT("Personal Fact"),
    WORKFLOW("Workflow"),
    LANGUAGE("Language");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory =
            entries.firstOrNull { it.name == raw } ?: PREFERENCE
    }
}

enum class MemorySource {
    USER,
    ASSISTANT_SUGGESTED;

    companion object {
        fun fromRaw(raw: String?): MemorySource =
            entries.firstOrNull { it.name == raw } ?: USER
    }
}

enum class JarvisEngine(val label: String) {
    AI("AI Engine"),
    VOICE("Voice Engine"),
    AUTOMATION("Device Automation"),
    BROWSER("Browser Engine"),
    SCREEN("Screen Understanding"),
    SECURITY("Security Engine"),
    DOCUMENT("Document Manager");

    companion object {
        fun fromRaw(raw: String?): JarvisEngine =
            entries.firstOrNull { it.name == raw } ?: AI
    }
}

enum class TaskStatus(val label: String) {
    PENDING("Pending Approval"),
    APPROVED("Approved"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Stopped"),
    DENIED("Denied");

    companion object {
        fun fromRaw(raw: String?): TaskStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class DocumentType(val label: String) {
    NOTE("Note"),
    CODE("Code"),
    SUMMARY("Summary"),
    PLAN("Task Plan");

    companion object {
        fun fromRaw(raw: String?): DocumentType =
            entries.firstOrNull { it.name == raw } ?: NOTE
    }
}

enum class CoreVisualState(val statusLabel: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    WAKE_STANDBY("WAKE WORD READY"),
    THINKING("REASONING"),
    SPEAKING("SPEAKING"),
    STOPPED("STOPPED"),
    ERROR("ATTENTION")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val preferredLanguage: String = PreferredLanguage.AUTO.name,
    val themeMode: String = ThemeMode.DARK.name,
    val voiceEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val autoSpeakReplies: Boolean = true,
    val speechRate: Double = 1.0,
    val requireConfirmCommands: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConversationMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.USER.name,
    val text: String = "",
    val languageCode: String = "en-US",
    val hasAttachment: Boolean = false,
    val attachmentLabel: String = "",
    val modelUsed: String = "",
    val errorFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = MemoryCategory.PREFERENCE.name,
    val content: String = "",
    val approved: Boolean = true,
    val source: String = MemorySource.USER.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TaskExecution(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val engine: String = JarvisEngine.AI.name,
    val actionType: String = "GENERAL",
    val details: String = "",
    val status: String = TaskStatus.PENDING.name,
    val permissionRequired: Boolean = false,
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkspaceDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val folder: String = "General",
    val content: String = "",
    val docType: String = DocumentType.NOTE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PendingActionRequest(
    val id: String,
    val title: String,
    val description: String,
    val engine: JarvisEngine,
    val actionType: String,
    val payload: String,
    val riskLabel: String,
    val confirmLabel: String = "Approve & Run",
    val existingTaskId: String? = null
)

data class MultiStepPlan(
    val goal: String,
    val steps: List<PlanStep>,
    val summary: String,
    val targetLanguage: String
)

data class PlanStep(
    val index: Int,
    val title: String,
    val engine: String,
    val commandHint: String,
    val requiresConfirmation: Boolean
)
