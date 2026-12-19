package com.example.engines

import com.example.core.ConversationMessage
import com.example.core.DocumentType
import com.example.core.JarvisEngine
import com.example.core.MemoryCategory
import com.example.core.MemorySource
import com.example.core.MessageRole
import com.example.core.OperationType
import com.example.core.PreferredLanguage
import com.example.core.TaskExecution
import com.example.core.TaskStatus
import com.example.core.ThemeMode
import com.example.core.UserMemory
import com.example.core.UserProfile
import com.example.core.WorkspaceDocument
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MemoryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Jarvis memory.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeProfile(userId: String): Flow<UserProfile?> =
        userDoc(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeMessages(userId: String): Flow<List<ConversationMessage>> =
        userDoc(userId).collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(120)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(ConversationMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeMemories(userId: String): Flow<List<UserMemory>> =
        userDoc(userId).collection("memories")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(UserMemory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeTasks(userId: String): Flow<List<TaskExecution>> =
        userDoc(userId).collection("tasks")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(TaskExecution::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeDocuments(userId: String): Flow<List<WorkspaceDocument>> =
        userDoc(userId).collection("documents")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(WorkspaceDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    suspend fun ensureProfileExists(displayName: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid"
        return try {
            val snapshot = userDoc(uid).get().await()
            if (!snapshot.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.take(100).ifBlank { "Commander" },
                    "preferredLanguage" to PreferredLanguage.AUTO.name,
                    "themeMode" to ThemeMode.DARK.name,
                    "voiceEnabled" to true,
                    "wakeWordEnabled" to false,
                    "autoSpeakReplies" to true,
                    "speechRate" to 1.0,
                    "requireConfirmCommands" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDoc(uid).set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(updates: Map<String, Any>): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val allowed = setOf(
            "displayName",
            "preferredLanguage",
            "themeMode",
            "voiceEnabled",
            "wakeWordEnabled",
            "autoSpeakReplies",
            "speechRate",
            "requireConfirmCommands"
        )
        val sanitized = updates.filterKeys { it in allowed }.toMutableMap()
        sanitized["updatedAt"] = FieldValue.serverTimestamp()
        val path = "users/$uid"
        return try {
            userDoc(uid).update(sanitized).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        role: MessageRole,
        text: String,
        languageCode: String,
        hasAttachment: Boolean = false,
        attachmentLabel: String? = null,
        modelUsed: String? = null,
        errorFlag: Boolean = false
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = userDoc(uid).collection("messages").document()
        val cleanText = text.trim().take(16000)
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        val payload = buildMap<String, Any> {
            put("userId", uid)
            put("role", role.name)
            put("text", cleanText)
            put("languageCode", languageCode.take(10).ifBlank { "en-US" })
            put("hasAttachment", hasAttachment)
            if (!attachmentLabel.isNullOrBlank()) put("attachmentLabel", attachmentLabel.take(120))
            if (!modelUsed.isNullOrBlank()) put("modelUsed", modelUsed.take(80))
            put("errorFlag", errorFlag)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }
        return try {
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun clearAllMessages(): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/messages"
        return try {
            val snap = userDoc(uid).collection("messages").get().await()
            val batch = db.batch()
            snap.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addMemory(
        category: MemoryCategory,
        content: String,
        approved: Boolean,
        source: MemorySource = MemorySource.USER
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val clean = content.trim().take(1000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Memory content cannot be empty."))
        val docRef = userDoc(uid).collection("memories").document()
        val payload = mapOf(
            "userId" to uid,
            "category" to category.name,
            "content" to clean,
            "approved" to approved,
            "source" to source.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setMemoryApproved(memoryId: String, approved: Boolean): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = userDoc(uid).collection("memories").document(memoryId)
        return try {
            docRef.update(mapOf("approved" to approved, "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = userDoc(uid).collection("memories").document(memoryId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun logTask(
        title: String,
        engine: JarvisEngine,
        actionType: String,
        details: String,
        status: TaskStatus,
        permissionRequired: Boolean,
        errorMessage: String? = null
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = userDoc(uid).collection("tasks").document()
        val payload = buildMap<String, Any> {
            put("userId", uid)
            put("title", title.trim().take(200).ifBlank { "Task" })
            put("engine", engine.name)
            put("actionType", actionType.trim().take(80).ifBlank { "ACTION" })
            put("details", details.take(4000))
            put("status", status.name)
            put("permissionRequired", permissionRequired)
            if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage.take(1000))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }
        return try {
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskStatus(
        taskId: String,
        status: TaskStatus,
        details: String? = null,
        errorMessage: String? = null
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = userDoc(uid).collection("tasks").document(taskId)
        val payload = buildMap<String, Any> {
            put("status", status.name)
            if (details != null) put("details", details.take(4000))
            if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage.take(1000))
            put("updatedAt", FieldValue.serverTimestamp())
        }
        return try {
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveDocument(
        title: String,
        folder: String,
        content: String,
        docType: DocumentType,
        existingId: String? = null
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTitle = title.trim().take(200)
        val cleanFolder = folder.trim().take(80).ifBlank { "General" }
        val cleanContent = content.take(20000)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Document title is required."))
        return try {
            if (existingId.isNullOrBlank()) {
                val docRef = userDoc(uid).collection("documents").document()
                val payload = mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "folder" to cleanFolder,
                    "content" to cleanContent,
                    "docType" to docType.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = userDoc(uid).collection("documents").document(existingId)
                val payload = mapOf(
                    "title" to cleanTitle,
                    "folder" to cleanFolder,
                    "content" to cleanContent,
                    "docType" to docType.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
                Result.success(existingId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/documents")
            Result.failure(e)
        }
    }

    suspend fun deleteDocument(docId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = userDoc(uid).collection("documents").document(docId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }
}
