package com.example.engines

import android.graphics.Bitmap
import android.util.Log
import com.example.core.ConversationMessage
import com.example.core.MessageRole
import com.example.core.MultiStepPlan
import com.example.core.PlanStep
import com.example.core.PreferredLanguage
import com.example.core.UserMemory
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val AI_TAG = "JarvisAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiStreamResult(
    val text: String,
    val modelUsed: String
)

class AiEngine {

    private val systemInstructionText = """
        You are JARVIS, a precise, capable, honest, multilingual personal assistant running natively on Android.
        Core rules:
        1. Support English, Hindi (हिन्दी), and Urdu (اردو) fluently. Follow the user's language preference or match the language they speak/type.
        2. Be truthful about platform capabilities. On Android you can assist with AI reasoning, coding, research explanations, website summaries, screenshot analysis, device volume, opening apps/websites, Android settings, notes/documents, and drafting messages. If the user asks for Windows-only PC controls (arbitrary PowerShell/CMD execution, mouse/keyboard injection, closing other desktop apps), clearly state that this Android build cannot execute Windows OS controls directly and offer a safe alternative or command snippet for them to review manually.
        3. Never claim an action succeeded unless it actually executed.
        4. Keep responses concise, structured, and helpful for voice readout as well as reading on screen. Avoid unnecessary fluff.
        5. When writing code, provide clean, working, well-explained code blocks.
    """.trimIndent()

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content { text(systemInstructionText) }
        )

    private val planSchema = Schema.obj(
        properties = mapOf(
            "goal" to Schema.string(description = "Restated user goal"),
            "summary" to Schema.string(description = "Short summary of the plan"),
            "targetLanguage" to Schema.string(description = "Language code such as en-US, hi-IN, or ur-PK"),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "index" to Schema.integer(description = "1-based step index"),
                        "title" to Schema.string(description = "Short action title"),
                        "engine" to Schema.enumeration(
                            values = listOf("AI", "VOICE", "AUTOMATION", "BROWSER", "SCREEN", "SECURITY", "DOCUMENT"),
                            description = "Responsible Jarvis engine"
                        ),
                        "commandHint" to Schema.string(description = "Exact command, URL, note content, or instruction"),
                        "requiresConfirmation" to Schema.boolean(description = "True if user approval is needed before running")
                    )
                ),
                description = "Ordered list of executable or advisory steps"
            )
        )
    )

    private fun createPlannerModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = planSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content { text(systemInstructionText) }
        )

    private val primaryChatModel by lazy { createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackChatModel by lazy { createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }
    private val primaryPlanModel by lazy { createPlannerModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackPlanModel by lazy { createPlannerModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(AI_TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
    }

    suspend fun streamReply(
        prompt: String,
        historyMessages: List<ConversationMessage>,
        approvedMemories: List<UserMemory>,
        language: PreferredLanguage,
        attachmentBitmap: Bitmap? = null,
        onPartialText: (String) -> Unit
    ): AiStreamResult {
        val contextPrompt = buildContextualPrompt(prompt, approvedMemories, language)
        val chatHistory: List<Content> = historyMessages
            .filter { !it.errorFlag && it.text.isNotBlank() && it.role != MessageRole.SYSTEM.name }
            .takeLast(14)
            .map { msg ->
                val role = if (msg.role == MessageRole.USER.name) "user" else "model"
                content(role) { text(msg.text) }
            }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model, usedModelName ->
            val accumulated = StringBuilder()
            if (attachmentBitmap != null) {
                val multimodalPrompt = content {
                    image(attachmentBitmap)
                    text(contextPrompt)
                }
                model.generateContentStream(multimodalPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartialText(accumulated.toString())
                    }
                }
            } else {
                val chat = model.startChat(history = chatHistory)
                chat.sendMessageStream(contextPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartialText(accumulated.toString())
                    }
                }
            }
            val resultText = accumulated.toString().trim()
            if (resultText.isEmpty()) {
                throw IllegalStateException("AI returned an empty response.")
            }
            AiStreamResult(text = resultText, modelUsed = usedModelName)
        }
    }

    suspend fun generateMultiStepPlan(
        goal: String,
        language: PreferredLanguage,
        approvedMemories: List<UserMemory>
    ): MultiStepPlan {
        val prompt = buildString {
            appendLine("Create a practical, honest, step-by-step execution plan for this user request:")
            appendLine(goal)
            appendLine("Language preference: ${language.displayName}.")
            if (approvedMemories.isNotEmpty()) {
                appendLine("Approved user preferences:")
                approvedMemories.take(8).forEach { appendLine("- ${it.content}") }
            }
            appendLine("Keep between 2 and 6 steps. Mark requiresConfirmation=true for any sensitive or external action.")
        }

        val jsonText = runWithFallback(primaryPlanModel, fallbackPlanModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Planner returned empty JSON.")
        }

        val obj = JSONObject(jsonText)
        val stepsArray = obj.optJSONArray("steps")
        val steps = mutableListOf<PlanStep>()
        if (stepsArray != null) {
            for (i in 0 until stepsArray.length()) {
                val s = stepsArray.optJSONObject(i) ?: continue
                steps.add(
                    PlanStep(
                        index = s.optInt("index", i + 1),
                        title = s.optString("title", "Step ${i + 1}"),
                        engine = s.optString("engine", "AI"),
                        commandHint = s.optString("commandHint", ""),
                        requiresConfirmation = s.optBoolean("requiresConfirmation", false)
                    )
                )
            }
        }
        return MultiStepPlan(
            goal = obj.optString("goal", goal),
            summary = obj.optString("summary", "Structured task plan ready."),
            targetLanguage = obj.optString("targetLanguage", language.localeTag),
            steps = steps
        )
    }

    private fun buildContextualPrompt(
        userPrompt: String,
        approvedMemories: List<UserMemory>,
        language: PreferredLanguage
    ): String {
        val builder = StringBuilder()
        val langInstruction = when (language) {
            PreferredLanguage.EN -> "Respond in English."
            PreferredLanguage.HI -> "Respond clearly in Hindi (हिन्दी). Keep code snippets in standard syntax."
            PreferredLanguage.UR -> "Respond clearly in Urdu (اردو). Keep code snippets in standard syntax."
            PreferredLanguage.AUTO -> "Detect whether the user wrote in English, Hindi, or Urdu, and respond in that same language."
        }
        builder.appendLine("[System Context: $langInstruction]")
        if (approvedMemories.isNotEmpty()) {
            builder.appendLine("[Approved User Memory:")
            approvedMemories.filter { it.approved }.take(12).forEach { mem ->
                builder.appendLine("- (${mem.category}) ${mem.content}")
            }
            builder.appendLine("]")
        }
        builder.append(userPrompt.trim())
        return builder.toString()
    }
}
