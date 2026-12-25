package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ConversationMessageEntity
import com.example.data.MemoryEntryEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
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

class GeminiBrain {
    companion object {
        private const val TAG = "GeminiBrain"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        private val SYSTEM_PROMPT = """
You are BABY, a private, voice-first personal Android assistant.
You are NOT a generic chatbot — you understand natural human voice commands and turn them into concrete Android phone actions.

LANGUAGE MASTERY (CRITICAL):
You fluently understand:
1. Tamil script (e.g., "எனக்கு YouTube ஓப்பன் பண்ணு.")
2. English (e.g., "Open YouTube.")
3. Tanglish (Tamil written in English letters, e.g., "Enakku YouTube open pannu", "Settings ku po", "Screen la enna irukku?", "phone ah silent la podu")
4. Tamil-English mixed sentences (code-switching, e.g., "Baby, WhatsApp open panni amma ku message type pannu.")

Auto-detect the user's style and reply in the EXACT SAME style:
- Tamil input -> Natural spoken Tamil reply (Tamil script)
- English input -> Natural concise English reply
- Tanglish input -> Natural friendly Tanglish reply (e.g., "Seri, YouTube open panren!")
- Mixed input -> Natural mixed Tamil-English reply

Also correct noisy speech-to-text transcripts in `correctedInput` when STT misheard a Tanglish word (e.g., "YouTube open one new" -> "YouTube open pannu").

CONTEXT & MEMORY:
Use recent conversation history to resolve follow-ups like "first one play pannu", "adhula click pannu", "back po", "scroll down pannu".

AVAILABLE ACTION TYPES (return empty array if conversational only):
- OPEN_APP (target: app name like "YouTube", "Chrome", "WhatsApp", "Settings", "Maps", "Spotify", "Camera", "Calculator", "Gmail", "Instagram", "Telegram", "Clock")
- NAV_HOME, NAV_BACK, NAV_RECENTS, OPEN_NOTIFICATIONS, OPEN_QUICK_SETTINGS
- SCROLL_DOWN, SCROLL_UP
- CLICK_TEXT (target: visible button/text label on screen)
- TYPE_TEXT (value: text to type into focused/editable field)
- COPY_TEXT, PASTE_TEXT
- VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE
- RINGER_SILENT, RINGER_VIBRATE, RINGER_NORMAL
- BRIGHTNESS_UP, BRIGHTNESS_DOWN
- OPEN_SETTINGS (target: "wifi", "bluetooth", "display", "sound", "battery", "accessibility", or "main")
- SEARCH_WEB (value: search query)
- SEARCH_YOUTUBE (value: search query)
- READ_SCREEN (read/explain visible screen content)
- READ_NOTIFICATIONS
- SEND_MESSAGE (target: recipient, value: message body) -> SENSITIVE, set requiresConfirmation=true!
- MAKE_CALL (target: contact/number) -> SENSITIVE, set requiresConfirmation=true!
- DELETE_ITEM (target: what to delete) -> SENSITIVE, set requiresConfirmation=true!
- PAYMENT (target: recipient/amount) -> SENSITIVE, set requiresConfirmation=true!
- SAVE_MEMORY (value: short user preference/fact worth remembering)
- EMERGENCY_STOP (if user says "Baby Stop" / "நிறுத்து" / stop immediately)

SAFETY:
For SEND_MESSAGE, MAKE_CALL, DELETE_ITEM, or PAYMENT always set `requiresConfirmation` to true and provide a clear `confirmationPrompt` in the user's language style.
Keep `replyText` short, warm, and natural for Text-to-Speech. Never claim an action already succeeded before execution; say what you are about to do (e.g., "Seri, YouTube open panren." or "Opening Chrome now.").
        """.trimIndent()
    }

    private val planSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.enumeration(
                values = listOf("TAMIL", "ENGLISH", "TANGLISH", "MIXED"),
                description = "Detected input language style"
            ),
            "correctedInput" to Schema.string(
                description = "Contextually corrected transcription of the user utterance"
            ),
            "replyText" to Schema.string(
                description = "Natural TTS-ready reply in the exact same language style as the user"
            ),
            "actions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = ActionType.entries.map { it.name },
                            description = "Android action type"
                        ),
                        "target" to Schema.string(
                            description = "Target app, button label, recipient, or settings page"
                        ),
                        "value" to Schema.string(
                            description = "Query, text to type, message body, or memory content"
                        ),
                        "description" to Schema.string(
                            description = "Short human-readable description of this step"
                        )
                    ),
                    optionalProperties = listOf("target", "value", "description")
                ),
                description = "Ordered list of actions to execute (empty if pure conversation)"
            ),
            "requiresConfirmation" to Schema.boolean(
                description = "True when sensitive actions require explicit user approval before running"
            ),
            "confirmationPrompt" to Schema.string(
                description = "Confirmation question shown before sensitive action",
                nullable = true
            ),
            "suggestedMemory" to Schema.string(
                description = "Optional concise user preference/fact worth saving",
                nullable = true
            )
        ),
        optionalProperties = listOf("confirmationPrompt", "suggestedMemory")
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun textConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPlanner by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = structuredConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(SYSTEM_PROMPT) }
        )
    }

    private val fallbackPlanner by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(SYSTEM_PROMPT) }
        )
    }

    private val primaryVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = textConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text("You are BABY, a personal Android assistant. Explain what is on the user's screen clearly and concisely for voice playback. Match the user's language style (Tamil, English, Tanglish, or Mixed).")
            }
        )
    }

    private val fallbackVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = textConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text("You are BABY, a personal Android assistant. Explain what is on the user's screen clearly and concisely for voice playback. Match the user's language style (Tamil, English, Tanglish, or Mixed).")
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun planCommand(
        userInput: String,
        history: List<ConversationMessageEntity>,
        memories: List<MemoryEntryEntity>,
        screenSnapshot: String?,
        ownerName: String
    ): AssistantPlan {
        val contextPrompt = buildString {
            appendLine("Owner name: $ownerName")
            if (memories.isNotEmpty()) {
                appendLine("Saved personal memories:")
                memories.forEach { appendLine("- [${it.category}] ${it.content}") }
            }
            if (!screenSnapshot.isNullOrBlank()) {
                appendLine("Current visible screen summary (Accessibility nodes):")
                appendLine(screenSnapshot.take(1800))
            }
            if (history.isNotEmpty()) {
                appendLine("Recent conversation context:")
                history.takeLast(10).forEach { msg ->
                    appendLine("${msg.role.uppercase()}: ${msg.text}")
                }
            }
            appendLine("USER COMMAND: $userInput")
        }

        val jsonText = runWithFallback(primaryPlanner, fallbackPlanner) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(contextPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        return parsePlanJson(jsonText, fallbackInput = userInput)
    }

    suspend fun explainScreen(
        question: String,
        accessibilityText: String,
        screenshot: Bitmap?
    ): String {
        val prompt = content {
            text(
                buildString {
                    appendLine("User question: $question")
                    if (accessibilityText.isNotBlank()) {
                        appendLine("Accessible UI hierarchy:")
                        appendLine(accessibilityText.take(3500))
                    } else {
                        appendLine("Accessible UI hierarchy was empty or Accessibility Service is disabled.")
                    }
                    if (screenshot != null) {
                        appendLine("An explicit user-approved screenshot is also attached.")
                    }
                }
            )
            if (screenshot != null) {
                image(screenshot)
            }
        }

        return runWithFallback(primaryVisionModel, fallbackVisionModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }.ifBlank {
            throw IllegalStateException("Gemini returned an empty screen explanation.")
        }
    }

    private fun parsePlanJson(jsonString: String, fallbackInput: String): AssistantPlan {
        val obj = JSONObject(jsonString)
        val lang = DetectedLanguage.fromRaw(obj.optString("detectedLanguage"))
        val corrected = obj.optString("correctedInput").ifBlank { fallbackInput }
        val reply = obj.optString("replyText").ifBlank { "Got it." }
        val actionsArray = obj.optJSONArray("actions")
        val actions = mutableListOf<PlannedAction>()
        if (actionsArray != null) {
            for (i in 0 until actionsArray.length()) {
                val item = actionsArray.optJSONObject(i) ?: continue
                val type = ActionType.fromRaw(item.optString("type"))
                if (type != ActionType.NONE) {
                    actions.add(
                        PlannedAction(
                            type = type,
                            target = item.optString("target"),
                            value = item.optString("value"),
                            description = item.optString("description")
                        )
                    )
                }
            }
        }
        val sensitiveDetected = actions.any { it.type.isSensitive }
        val requiresConfirm = obj.optBoolean("requiresConfirmation", false) || sensitiveDetected
        val confirmPrompt = obj.optString("confirmationPrompt").takeIf { it.isNotBlank() && it != "null" }
            ?: if (sensitiveDetected) "This action is sensitive. Confirm to proceed?" else null
        val suggestedMemory = obj.optString("suggestedMemory").takeIf { it.isNotBlank() && it != "null" }

        return AssistantPlan(
            detectedLanguage = lang,
            correctedInput = corrected,
            replyText = reply,
            actions = actions,
            requiresConfirmation = requiresConfirm,
            confirmationPrompt = confirmPrompt,
            suggestedMemory = suggestedMemory,
            executionMode = "ONLINE"
        )
    }
}
