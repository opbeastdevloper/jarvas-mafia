package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ConversationMessage
import com.example.core.CoreVisualState
import com.example.core.DocumentType
import com.example.core.JarvisEngine
import com.example.core.MemoryCategory
import com.example.core.MemorySource
import com.example.core.MessageRole
import com.example.core.MultiStepPlan
import com.example.core.PendingActionRequest
import com.example.core.PreferredLanguage
import com.example.core.TaskExecution
import com.example.core.TaskStatus
import com.example.core.ThemeMode
import com.example.core.UiState
import com.example.core.UserMemory
import com.example.core.UserProfile
import com.example.core.WorkspaceDocument
import com.example.engines.AiEngine
import com.example.engines.BrowserEngine
import com.example.engines.CommandClassification
import com.example.engines.DeviceAutomationEngine
import com.example.engines.MemoryRepository
import com.example.engines.ScreenUnderstandingEngine
import com.example.engines.SecurityEngine
import com.example.engines.VoiceEngine
import com.example.engines.VoiceStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val VM_TAG = "JarvisViewModel"

data class JarvisBanner(
    val message: String,
    val isError: Boolean = false
)

class JarvisViewModel(
    appContext: Context,
    private val currentUserId: String,
    private val displayName: String,
    private val memoryRepository: MemoryRepository,
    private val aiEngine: AiEngine = AiEngine(),
    private val securityEngine: SecurityEngine = SecurityEngine()
) : ViewModel() {

    private val automationEngine = DeviceAutomationEngine(appContext)
    private val browserEngine = BrowserEngine(appContext)
    private val screenEngine = ScreenUnderstandingEngine(appContext)
    private val voiceEngine = VoiceEngine(appContext) { transcript, fromWakeWord ->
        handleRecognizedVoiceCommand(transcript, fromWakeWord)
    }

    private var activeAiJob: Job? = null

    val voiceStatus: StateFlow<VoiceStatus> = voiceEngine.status

    val profileState: StateFlow<UiState<UserProfile?>> = memoryRepository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { profile ->
            profile?.let {
                voiceEngine.updateVoicePreferences(
                    PreferredLanguage.fromRaw(it.preferredLanguage),
                    it.speechRate
                )
            }
            UiState.Success(profile)
        }
        .catch { error -> emit(handleStreamError("profile", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val messagesState: StateFlow<UiState<List<ConversationMessage>>> = memoryRepository.observeMessages(currentUserId)
        .map<List<ConversationMessage>, UiState<List<ConversationMessage>>> { UiState.Success(it) }
        .catch { error -> emit(handleStreamError("messages", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val memoriesState: StateFlow<UiState<List<UserMemory>>> = memoryRepository.observeMemories(currentUserId)
        .map<List<UserMemory>, UiState<List<UserMemory>>> { UiState.Success(it) }
        .catch { error -> emit(handleStreamError("memories", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val tasksState: StateFlow<UiState<List<TaskExecution>>> = memoryRepository.observeTasks(currentUserId)
        .map<List<TaskExecution>, UiState<List<TaskExecution>>> { UiState.Success(it) }
        .catch { error -> emit(handleStreamError("tasks", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val documentsState: StateFlow<UiState<List<WorkspaceDocument>>> = memoryRepository.observeDocuments(currentUserId)
        .map<List<WorkspaceDocument>, UiState<List<WorkspaceDocument>>> { UiState.Success(it) }
        .catch { error -> emit(handleStreamError("documents", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _lastAssistantReply = MutableStateFlow("")
    val lastAssistantReply: StateFlow<String> = _lastAssistantReply.asStateFlow()

    private val _volumePercent = MutableStateFlow(automationEngine.getVolumePercent())
    val volumePercent: StateFlow<Int> = _volumePercent.asStateFlow()

    private val _pendingAction = MutableStateFlow<PendingActionRequest?>(null)
    val pendingAction: StateFlow<PendingActionRequest?> = _pendingAction.asStateFlow()

    private val _banner = MutableStateFlow<JarvisBanner?>(null)
    val banner: StateFlow<JarvisBanner?> = _banner.asStateFlow()

    private val _emergencyStopped = MutableStateFlow(false)
    val emergencyStopped: StateFlow<Boolean> = _emergencyStopped.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    private val _attachedLabel = MutableStateFlow<String?>(null)
    val attachedLabel: StateFlow<String?> = _attachedLabel.asStateFlow()

    private val _activePlan = MutableStateFlow<MultiStepPlan?>(null)
    val activePlan: StateFlow<MultiStepPlan?> = _activePlan.asStateFlow()

    init {
        viewModelScope.launch {
            memoryRepository.ensureProfileExists(displayName)
                .onFailure { e -> showBanner("Could not sync profile: ${e.localizedMessage}", isError = true) }
        }
    }

    private fun <T> handleStreamError(name: String, error: Throwable): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(VM_TAG, "Error observing $name", root)
        return UiState.Error(root.localizedMessage ?: "Failed to load $name.")
    }

    fun currentProfile(): UserProfile =
        (profileState.value as? UiState.Success)?.data ?: UserProfile(userId = currentUserId, displayName = displayName)

    fun currentCoreVisualState(): CoreVisualState {
        val vs = voiceStatus.value
        return when {
            _emergencyStopped.value -> CoreVisualState.STOPPED
            _isThinking.value -> CoreVisualState.THINKING
            vs.isSpeaking -> CoreVisualState.SPEAKING
            vs.isListening && !vs.isWakeWordListening -> CoreVisualState.LISTENING
            vs.isWakeWordListening -> CoreVisualState.WAKE_STANDBY
            vs.lastError != null -> CoreVisualState.ERROR
            else -> CoreVisualState.IDLE
        }
    }

    fun showBanner(message: String, isError: Boolean = false) {
        _banner.value = JarvisBanner(message = message, isError = isError)
    }

    fun dismissBanner() {
        _banner.value = null
        voiceEngine.clearError()
    }

    fun startVoiceCommand() {
        _emergencyStopped.value = false
        voiceEngine.startSingleCommandListening()
    }

    fun stopVoiceOrSpeech() {
        voiceEngine.stopSpeaking()
        voiceEngine.stopListening()
    }

    fun toggleWakeWord(enabled: Boolean) {
        updatePreference(mapOf("wakeWordEnabled" to enabled))
        voiceEngine.setWakeWordMonitoring(enabled)
        if (enabled) {
            showBanner("Wake word active while app is open: say \"Hey Jarvis\".")
        } else {
            showBanner("Wake word standby paused.")
        }
    }

    fun updatePreference(updates: Map<String, Any>) {
        viewModelScope.launch {
            memoryRepository.updateProfilePreferences(updates)
                .onFailure { e -> showBanner("Failed to save setting: ${e.localizedMessage}", isError = true) }
        }
    }

    fun refreshVolume() {
        _volumePercent.value = automationEngine.getVolumePercent()
    }

    fun setVolume(percent: Int) {
        val result = automationEngine.setVolumePercent(percent)
        _volumePercent.value = automationEngine.getVolumePercent()
        showBanner(result.message, isError = !result.success)
        viewModelScope.launch {
            memoryRepository.logTask(
                title = "Set volume to $percent%",
                engine = JarvisEngine.AUTOMATION,
                actionType = "VOLUME_SET",
                details = result.message,
                status = if (result.success) TaskStatus.COMPLETED else TaskStatus.FAILED,
                permissionRequired = false,
                errorMessage = if (!result.success) result.message else null
            )
        }
    }

    fun attachScreenshotUri(uri: Uri) {
        viewModelScope.launch {
            screenEngine.decodeFromUri(uri)
                .onSuccess { decoded ->
                    _attachedBitmap.value = decoded.bitmap
                    _attachedLabel.value = decoded.label
                    showBanner("Attached ${decoded.label} for AI analysis.")
                }
                .onFailure { e ->
                    showBanner("Could not read screenshot: ${e.localizedMessage}", isError = true)
                }
        }
    }

    fun clearAttachment() {
        _attachedBitmap.value = null
        _attachedLabel.value = null
    }

    private fun handleRecognizedVoiceCommand(transcript: String, fromWakeWord: Boolean) {
        if (fromWakeWord) {
            showBanner("Heard wake word: \"$transcript\"")
        }
        submitPrompt(transcript)
    }

    fun submitPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        val bitmap = _attachedBitmap.value
        val attachmentLabel = _attachedLabel.value
        if (prompt.isEmpty() && bitmap == null) return

        val effectivePrompt = if (prompt.isEmpty() && bitmap != null) {
            "Analyze this screenshot clearly. Explain what is visible, highlight any errors or issues, and suggest helpful next steps."
        } else {
            prompt
        }

        _emergencyStopped.value = false
        voiceEngine.stopSpeaking()

        // If user attached a screenshot, always route to multimodal AI Engine
        if (bitmap != null) {
            clearAttachment()
            runAiConversation(effectivePrompt, bitmap, attachmentLabel)
            return
        }

        val profile = currentProfile()
        when (val classification = securityEngine.classifyInput(effectivePrompt, profile.requireConfirmCommands)) {
            is CommandClassification.SafeVolume -> {
                val res = if (classification.targetPercent != null) {
                    automationEngine.setVolumePercent(classification.targetPercent)
                } else {
                    automationEngine.adjustVolume(raise = classification.raise == true)
                }
                _volumePercent.value = automationEngine.getVolumePercent()
                recordDirectOutcome(effectivePrompt, res.message, JarvisEngine.AUTOMATION, "VOLUME", res.success)
            }

            is CommandClassification.OpenSetting -> {
                val res = automationEngine.openAndroidSetting(classification.target)
                recordDirectOutcome(effectivePrompt, res.message, JarvisEngine.AUTOMATION, "OPEN_SETTINGS", res.success)
            }

            is CommandClassification.OpenUrl -> {
                val res = browserEngine.launchUrl(classification.url)
                recordDirectOutcome(effectivePrompt, res.message, JarvisEngine.BROWSER, "LAUNCH_URL", res.success)
            }

            is CommandClassification.OpenApp -> {
                val res = automationEngine.openAppByQuery(classification.appName)
                recordDirectOutcome(effectivePrompt, res.message, JarvisEngine.AUTOMATION, "OPEN_APP", res.success)
            }

            is CommandClassification.SummarizeUrl -> {
                runWebsiteSummary(effectivePrompt, classification.url)
            }

            is CommandClassification.UnsupportedPlatformAction -> {
                recordDirectOutcome(
                    userPrompt = effectivePrompt,
                    assistantReply = classification.reason,
                    engine = JarvisEngine.SECURITY,
                    actionType = "BLOCKED_OR_UNSUPPORTED",
                    succeeded = false
                )
            }

            is CommandClassification.RequiresConfirmation -> {
                val req = classification.request
                viewModelScope.launch {
                    val taskId = memoryRepository.logTask(
                        title = req.title,
                        engine = req.engine,
                        actionType = req.actionType,
                        details = req.payload,
                        status = TaskStatus.PENDING,
                        permissionRequired = true
                    ).getOrNull()
                    _pendingAction.value = req.copy(existingTaskId = taskId)
                }
            }

            CommandClassification.GeneralAiQuery -> {
                runAiConversation(effectivePrompt, null, null)
            }
        }
    }

    private fun recordDirectOutcome(
        userPrompt: String,
        assistantReply: String,
        engine: JarvisEngine,
        actionType: String,
        succeeded: Boolean
    ) {
        val profile = currentProfile()
        val lang = PreferredLanguage.fromRaw(profile.preferredLanguage)
        _lastAssistantReply.value = assistantReply
        viewModelScope.launch {
            memoryRepository.addMessage(MessageRole.USER, userPrompt, lang.localeTag)
            memoryRepository.addMessage(
                role = MessageRole.ASSISTANT,
                text = assistantReply,
                languageCode = lang.localeTag,
                modelUsed = engine.label,
                errorFlag = !succeeded
            )
            memoryRepository.logTask(
                title = userPrompt.take(80),
                engine = engine,
                actionType = actionType,
                details = assistantReply,
                status = if (succeeded) TaskStatus.COMPLETED else TaskStatus.FAILED,
                permissionRequired = false,
                errorMessage = if (!succeeded) assistantReply else null
            )
            if (profile.autoSpeakReplies) {
                voiceEngine.speak(assistantReply, lang)
            }
        }
        showBanner(assistantReply, isError = !succeeded)
    }

    private fun runWebsiteSummary(originalPrompt: String, url: String) {
        val profile = currentProfile()
        val lang = PreferredLanguage.fromRaw(profile.preferredLanguage)
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _isThinking.value = true
            _streamingReply.value = ""
            memoryRepository.addMessage(MessageRole.USER, originalPrompt, lang.localeTag)
            val fetch = browserEngine.fetchReadablePageText(url)
            if (!fetch.success) {
                val err = fetch.error ?: "Failed to read $url."
                _isThinking.value = false
                _lastAssistantReply.value = err
                memoryRepository.addMessage(MessageRole.ASSISTANT, err, lang.localeTag, modelUsed = "Browser Engine", errorFlag = true)
                memoryRepository.logTask(
                    title = "Summarize $url",
                    engine = JarvisEngine.BROWSER,
                    actionType = "SUMMARIZE_URL",
                    details = err,
                    status = TaskStatus.FAILED,
                    permissionRequired = false,
                    errorMessage = err
                )
                showBanner(err, isError = true)
                return@launch
            }
            val summaryPrompt = "Summarize the key points from this webpage (${fetch.url}) clearly and concisely:\n\n${fetch.content}"
            executeAiStreaming(summaryPrompt, null, "Web: ${fetch.url}", JarvisEngine.BROWSER)
        }
    }

    private fun runAiConversation(prompt: String, attachmentBitmap: Bitmap?, attachmentLabel: String?) {
        val profile = currentProfile()
        val lang = PreferredLanguage.fromRaw(profile.preferredLanguage)
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            memoryRepository.addMessage(
                role = MessageRole.USER,
                text = prompt,
                languageCode = lang.localeTag,
                hasAttachment = attachmentBitmap != null,
                attachmentLabel = attachmentLabel
            )
            executeAiStreaming(
                prompt = prompt,
                attachmentBitmap = attachmentBitmap,
                attachmentLabel = attachmentLabel,
                engine = if (attachmentBitmap != null) JarvisEngine.SCREEN else JarvisEngine.AI
            )
        }
    }

    private suspend fun executeAiStreaming(
        prompt: String,
        attachmentBitmap: Bitmap?,
        attachmentLabel: String?,
        engine: JarvisEngine
    ) {
        val profile = currentProfile()
        val lang = PreferredLanguage.fromRaw(profile.preferredLanguage)
        val history = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val memories = (memoriesState.value as? UiState.Success)?.data.orEmpty().filter { it.approved }

        _isThinking.value = true
        _streamingReply.value = ""
        try {
            val result = aiEngine.streamReply(
                prompt = prompt,
                historyMessages = history,
                approvedMemories = memories,
                language = lang,
                attachmentBitmap = attachmentBitmap,
                onPartialText = { partial ->
                    _streamingReply.value = partial
                }
            )
            _lastAssistantReply.value = result.text
            _streamingReply.value = ""
            _isThinking.value = false

            memoryRepository.addMessage(
                role = MessageRole.ASSISTANT,
                text = result.text,
                languageCode = lang.localeTag,
                hasAttachment = false,
                attachmentLabel = attachmentLabel,
                modelUsed = result.modelUsed,
                errorFlag = false
            )
            memoryRepository.logTask(
                title = prompt.take(80),
                engine = engine,
                actionType = if (attachmentBitmap != null) "ANALYZE_SCREENSHOT" else "AI_QUERY",
                details = "Completed via ${result.modelUsed} (${result.text.length} chars)",
                status = TaskStatus.COMPLETED,
                permissionRequired = false
            )
            if (profile.autoSpeakReplies) {
                voiceEngine.speak(result.text, lang)
            }
        } catch (e: TimeoutCancellationException) {
            val msg = "AI request timed out. Please try again."
            _isThinking.value = false
            _streamingReply.value = ""
            _lastAssistantReply.value = msg
            memoryRepository.addMessage(MessageRole.ASSISTANT, msg, lang.localeTag, errorFlag = true)
            memoryRepository.logTask(prompt.take(80), engine, "AI_QUERY", msg, TaskStatus.FAILED, false, msg)
            showBanner(msg, isError = true)
        } catch (e: CancellationException) {
            _isThinking.value = false
            _streamingReply.value = ""
            throw e
        } catch (e: Exception) {
            Log.e(VM_TAG, "AI inference error", e)
            val msg = e.localizedMessage ?: "AI request failed. Check network or Firebase setup."
            _isThinking.value = false
            _streamingReply.value = ""
            _lastAssistantReply.value = msg
            memoryRepository.addMessage(MessageRole.ASSISTANT, msg, lang.localeTag, errorFlag = true)
            memoryRepository.logTask(prompt.take(80), engine, "AI_QUERY", msg, TaskStatus.FAILED, false, msg)
            showBanner(msg, isError = true)
        }
    }

    fun generateTaskPlan(goal: String) {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) return
        val profile = currentProfile()
        val lang = PreferredLanguage.fromRaw(profile.preferredLanguage)
        val memories = (memoriesState.value as? UiState.Success)?.data.orEmpty().filter { it.approved }
        _emergencyStopped.value = false
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _isThinking.value = true
            try {
                val plan = aiEngine.generateMultiStepPlan(cleanGoal, lang, memories)
                _activePlan.value = plan
                _isThinking.value = false
                memoryRepository.logTask(
                    title = "Plan: ${plan.goal.take(60)}",
                    engine = JarvisEngine.AI,
                    actionType = "MULTI_STEP_PLAN",
                    details = "${plan.steps.size} steps generated.",
                    status = TaskStatus.COMPLETED,
                    permissionRequired = false
                )
                showBanner("Generated ${plan.steps.size}-step plan.")
            } catch (e: TimeoutCancellationException) {
                _isThinking.value = false
                showBanner("Task planner timed out. Please retry.", isError = true)
            } catch (e: CancellationException) {
                _isThinking.value = false
                throw e
            } catch (e: Exception) {
                _isThinking.value = false
                showBanner(e.localizedMessage ?: "Could not generate plan.", isError = true)
            }
        }
    }

    fun savePlanAsDocument(plan: MultiStepPlan) {
        val body = buildString {
            appendLine("# ${plan.goal}")
            appendLine()
            appendLine(plan.summary)
            appendLine()
            plan.steps.forEach { s ->
                val flag = if (s.requiresConfirmation) " [Approval Required]" else ""
                appendLine("${s.index}. [${s.engine}] ${s.title}$flag")
                if (s.commandHint.isNotBlank()) appendLine("   -> ${s.commandHint}")
            }
        }
        saveDocument(plan.goal.take(80), "Plans", body, DocumentType.PLAN)
        _activePlan.value = null
    }

    fun dismissPlan() {
        _activePlan.value = null
    }

    fun approvePendingAction() {
        val req = _pendingAction.value ?: return
        _pendingAction.value = null
        viewModelScope.launch {
            when (req.actionType) {
                "LAUNCH_URL" -> {
                    val res = browserEngine.launchUrl(req.payload)
                    finalizeTask(req.existingTaskId, res.message, res.success)
                    showBanner(res.message, isError = !res.success)
                }
                "OPEN_APP" -> {
                    val res = automationEngine.openAppByQuery(req.payload)
                    finalizeTask(req.existingTaskId, res.message, res.success)
                    showBanner(res.message, isError = !res.success)
                }
                "SEND_MESSAGE_DRAFT" -> {
                    val res = automationEngine.shareText("Message from Jarvis AI", req.payload)
                    finalizeTask(req.existingTaskId, res.message, res.success)
                    showBanner(res.message, isError = !res.success)
                }
                "DELETE_MEMORY" -> {
                    val res = memoryRepository.deleteMemory(req.payload)
                    val ok = res.isSuccess
                    finalizeTask(req.existingTaskId, if (ok) "Memory deleted." else (res.exceptionOrNull()?.localizedMessage ?: "Delete failed"), ok)
                    showBanner(if (ok) "Memory removed." else "Failed to delete memory.", isError = !ok)
                }
                "DELETE_DOCUMENT" -> {
                    val res = memoryRepository.deleteDocument(req.payload)
                    val ok = res.isSuccess
                    finalizeTask(req.existingTaskId, if (ok) "Document deleted." else (res.exceptionOrNull()?.localizedMessage ?: "Delete failed"), ok)
                    showBanner(if (ok) "Document removed." else "Failed to delete document.", isError = !ok)
                }
                "CLEAR_CHAT" -> {
                    val res = memoryRepository.clearAllMessages()
                    val ok = res.isSuccess
                    finalizeTask(req.existingTaskId, if (ok) "Conversation history cleared." else "Failed to clear chat.", ok)
                    showBanner(if (ok) "Chat history cleared." else "Could not clear chat.", isError = !ok)
                }
                else -> {
                    finalizeTask(req.existingTaskId, "Action acknowledged. Review manually in target panel.", true)
                }
            }
        }
    }

    fun denyPendingAction() {
        val req = _pendingAction.value ?: return
        _pendingAction.value = null
        viewModelScope.launch {
            if (!req.existingTaskId.isNullOrBlank()) {
                memoryRepository.updateTaskStatus(req.existingTaskId, TaskStatus.DENIED, "Denied by user.")
            } else {
                memoryRepository.logTask(req.title, req.engine, req.actionType, req.payload, TaskStatus.DENIED, true)
            }
        }
        showBanner("Action cancelled by security check.")
    }

    private suspend fun finalizeTask(taskId: String?, details: String, succeeded: Boolean) {
        if (taskId.isNullOrBlank()) return
        memoryRepository.updateTaskStatus(
            taskId = taskId,
            status = if (succeeded) TaskStatus.COMPLETED else TaskStatus.FAILED,
            details = details,
            errorMessage = if (!succeeded) details else null
        )
    }

    fun addMemory(category: MemoryCategory, content: String, approved: Boolean = true) {
        viewModelScope.launch {
            memoryRepository.addMemory(category, content, approved, MemorySource.USER)
                .onSuccess { showBanner("Memory saved.") }
                .onFailure { e -> showBanner("Failed to save memory: ${e.localizedMessage}", isError = true) }
        }
    }

    fun toggleMemoryApproval(memory: UserMemory, approved: Boolean) {
        viewModelScope.launch {
            memoryRepository.setMemoryApproved(memory.id, approved)
                .onFailure { e -> showBanner("Could not update memory: ${e.localizedMessage}", isError = true) }
        }
    }

    fun requestDeleteMemory(memory: UserMemory) {
        _pendingAction.value = securityEngine.requestDeleteConfirmation(
            title = "Delete Long-Term Memory?",
            description = "Remove this memory permanently: \"${memory.content.take(90)}\"",
            actionType = "DELETE_MEMORY",
            payload = memory.id
        )
    }

    fun saveDocument(title: String, folder: String, content: String, docType: DocumentType, existingId: String? = null) {
        viewModelScope.launch {
            memoryRepository.saveDocument(title, folder, content, docType, existingId)
                .onSuccess {
                    showBanner("Document \"$title\" saved.")
                    memoryRepository.logTask("Saved document: $title", JarvisEngine.DOCUMENT, "SAVE_DOCUMENT", "Folder: $folder", TaskStatus.COMPLETED, false)
                }
                .onFailure { e -> showBanner("Failed to save document: ${e.localizedMessage}", isError = true) }
        }
    }

    fun requestDeleteDocument(doc: WorkspaceDocument) {
        _pendingAction.value = securityEngine.requestDeleteConfirmation(
            title = "Delete Document?",
            description = "Permanently delete \"${doc.title}\" from folder ${doc.folder}?",
            actionType = "DELETE_DOCUMENT",
            payload = doc.id
        )
    }

    fun requestClearChat() {
        _pendingAction.value = securityEngine.requestDeleteConfirmation(
            title = "Clear Conversation History?",
            description = "This permanently removes all saved chat messages from your account.",
            actionType = "CLEAR_CHAT",
            payload = UUID.randomUUID().toString()
        )
    }

    fun launchEmailDraft() {
        _pendingAction.value = PendingActionRequest(
            id = UUID.randomUUID().toString(),
            title = "Open Email Composer",
            description = "Jarvis will launch your device email app. You control what is sent.",
            engine = JarvisEngine.AUTOMATION,
            actionType = "SEND_MESSAGE_DRAFT",
            payload = _lastAssistantReply.value.ifBlank { "Draft prepared via Jarvis AI." },
            riskLabel = "External Communication",
            confirmLabel = "Open Sheet"
        )
    }

    fun openSystemSetting(target: String) {
        val res = automationEngine.openAndroidSetting(target)
        showBanner(res.message, isError = !res.success)
        viewModelScope.launch {
            memoryRepository.logTask(
                "Open $target settings",
                JarvisEngine.AUTOMATION,
                "OPEN_SETTINGS",
                res.message,
                if (res.success) TaskStatus.COMPLETED else TaskStatus.FAILED,
                false,
                if (!res.success) res.message else null
            )
        }
    }

    fun emergencyStop() {
        activeAiJob?.cancel()
        activeAiJob = null
        voiceEngine.emergencyStop()
        _isThinking.value = false
        _streamingReply.value = ""
        _pendingAction.value = null
        _emergencyStopped.value = true
        showBanner("EMERGENCY STOP: Voice, AI stream, and pending actions halted.", isError = true)
        viewModelScope.launch {
            memoryRepository.logTask(
                title = "Emergency Stop Activated",
                engine = JarvisEngine.SECURITY,
                actionType = "EMERGENCY_STOP",
                details = "All active Jarvis voice/AI operations halted immediately by user.",
                status = TaskStatus.CANCELLED,
                permissionRequired = false
            )
        }
    }

    fun resetFromEmergencyStop() {
        _emergencyStopped.value = false
        dismissBanner()
    }

    fun prepareSignOut() {
        activeAiJob?.cancel()
        voiceEngine.emergencyStop()
    }

    override fun onCleared() {
        super.onCleared()
        activeAiJob?.cancel()
        voiceEngine.release()
    }
}
