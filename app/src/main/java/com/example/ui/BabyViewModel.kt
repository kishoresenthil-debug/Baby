package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BabyAppContainer
import com.example.ai.AssistantPlan
import com.example.ai.OfflineCommandParser
import com.example.control.BabyAccessibilityService
import com.example.control.PermissionChecker
import com.example.control.PermissionStatusSnapshot
import com.example.control.ScreenSnapshot
import com.example.data.ActionLogEntity
import com.example.data.BabyPreferences
import com.example.data.ConversationMessageEntity
import com.example.data.MemoryEntryEntity
import com.example.data.SecureVoiceCipher
import com.example.data.VoiceSampleEntity
import com.example.voice.BabyWakeWordService
import com.example.voice.SpeakerVerificationEngine
import com.example.voice.VerificationResult
import com.example.voice.WakeWordEventBus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class AssistantState {
    STANDBY,
    LISTENING,
    VERIFYING,
    THINKING,
    SPEAKING,
    AWAITING_CONFIRM,
    ERROR
}

data class PendingConfirmation(
    val commandText: String,
    val plan: AssistantPlan
)

class BabyViewModel(
    private val appContext: Context,
    private val container: BabyAppContainer
) : ViewModel() {
    companion object {
        private const val TAG = "BabyViewModel"
    }

    private val sessionId = UUID.randomUUID().toString()
    private var activeCommandJob: Job? = null

    val preferences: StateFlow<BabyPreferences> = container.preferencesStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, BabyPreferences())

    val messages: StateFlow<List<ConversationMessageEntity>> = container.conversationRepository.messages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntryEntity>> = container.memoryRepository.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceSamples: StateFlow<List<VoiceSampleEntity>> = container.voiceProfileRepository.samples
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val actionLogs: StateFlow<List<ActionLogEntity>> = container.actionLogRepository.logs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isWakeServiceRunning: StateFlow<Boolean> = WakeWordEventBus.serviceRunning
    val ambientVadLevel: StateFlow<Float> = WakeWordEventBus.ambientLevel
    val micEnrollmentAmplitude: StateFlow<Float> = container.speakerVerificationEngine.liveAmplitude
    val isRecordingSample: StateFlow<Boolean> = container.speakerVerificationEngine.isRecordingSample
    val isListening: StateFlow<Boolean> = container.speechVoiceEngine.isListening
    val isSpeaking: StateFlow<Boolean> = container.speechVoiceEngine.isSpeaking
    val sttRmsLevel: StateFlow<Float> = container.speechVoiceEngine.rmsLevel
    val partialTranscript: StateFlow<String> = container.speechVoiceEngine.partialText
    val onDeviceSttAvailable: StateFlow<Boolean> = container.speechVoiceEngine.onDeviceSttAvailable
    val tamilTtsAvailable: StateFlow<Boolean> = container.speechVoiceEngine.tamilTtsAvailable
    val accessibilityConnected: StateFlow<Boolean> = BabyAccessibilityService.isConnected

    private val _assistantState = MutableStateFlow(AssistantState.STANDBY)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _statusBanner = MutableStateFlow("Ready — say \"Hey Baby\" or tap the orb.")
    val statusBanner: StateFlow<String> = _statusBanner.asStateFlow()

    private val _pipelineStep = MutableStateFlow<String?>(null)
    val pipelineStep: StateFlow<String?> = _pipelineStep.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _lastVerification = MutableStateFlow<VerificationResult?>(null)
    val lastVerification: StateFlow<VerificationResult?> = _lastVerification.asStateFlow()

    private val _ownerVerifiedForSession = MutableStateFlow(false)
    val ownerVerifiedForSession: StateFlow<Boolean> = _ownerVerifiedForSession.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _enrollmentStatus = MutableStateFlow<String?>(null)
    val enrollmentStatus: StateFlow<String?> = _enrollmentStatus.asStateFlow()

    private val _lastScreenSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
    val lastScreenSnapshot: StateFlow<ScreenSnapshot?> = _lastScreenSnapshot.asStateFlow()

    private val _screenAnalysisResult = MutableStateFlow<String?>(null)
    val screenAnalysisResult: StateFlow<String?> = _screenAnalysisResult.asStateFlow()

    private val _isAnalyzingScreen = MutableStateFlow(false)
    val isAnalyzingScreen: StateFlow<Boolean> = _isAnalyzingScreen.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionChecker.snapshot(appContext))
    val permissions: StateFlow<PermissionStatusSnapshot> = _permissions.asStateFlow()

    init {
        viewModelScope.launch {
            WakeWordEventBus.stopSignals.collect {
                emergencyStop()
            }
        }
        viewModelScope.launch {
            WakeWordEventBus.vadTriggers.collect {
                if (_assistantState.value == AssistantState.STANDBY && preferences.value.backgroundListeningEnabled) {
                    _statusBanner.value = "Speech detected — checking wake phrase..."
                    startWakePhraseCheck()
                }
            }
        }
        viewModelScope.launch {
            isSpeaking.collect { speaking ->
                if (!speaking && _assistantState.value == AssistantState.SPEAKING) {
                    _assistantState.value = AssistantState.STANDBY
                    _pipelineStep.value = null
                }
            }
        }
    }

    fun refreshPermissions() {
        _permissions.value = PermissionChecker.snapshot(appContext)
    }

    fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun emergencyStop() {
        activeCommandJob?.cancel()
        activeCommandJob = null
        container.speechVoiceEngine.stopListening()
        container.speechVoiceEngine.stopSpeaking()
        container.speakerVerificationEngine.stopCapture()
        _pendingConfirmation.value = null
        _assistantState.value = AssistantState.STANDBY
        _pipelineStep.value = null
        _errorMessage.value = null
        _statusBanner.value = "Emergency stop triggered. Standing by."
    }

    private fun startWakePhraseCheck() {
        val prefs = preferences.value
        val wakePhrases = prefs.wakePhrases.map { it.lowercase() }
        container.speechVoiceEngine.startListening(
            preferOffline = true,
            languageTag = "en-IN",
            timeoutSeconds = 6,
            onResult = { heard ->
                val lower = heard.lowercase()
                val matchedPhrase = wakePhrases.firstOrNull { lower.contains(it) }
                if (matchedPhrase != null) {
                    _statusBanner.value = "Wake phrase \"$matchedPhrase\" detected!"
                    val afterWake = lower.substringAfter(matchedPhrase).trim()
                    if (afterWake.length > 3) {
                        verifyAndProcessVoiceCommand(afterWake)
                    } else {
                        speakReply("Yes, I'm listening!")
                        startActiveVoiceListening(requireSpeakerVerification = prefs.enforceSpeakerVerification)
                    }
                } else {
                    _statusBanner.value = "Standby — ignored non-wake speech."
                }
            },
            onError = {
                _statusBanner.value = "Standby — listening on-device for wake phrase."
            }
        )
    }

    fun onOrbTapped() {
        when (_assistantState.value) {
            AssistantState.SPEAKING, AssistantState.THINKING -> emergencyStop()
            AssistantState.LISTENING -> container.speechVoiceEngine.stopListening()
            else -> startActiveVoiceListening(requireSpeakerVerification = preferences.value.enforceSpeakerVerification)
        }
    }

    fun startActiveVoiceListening(requireSpeakerVerification: Boolean = true) {
        refreshPermissions()
        if (!_permissions.value.microphoneGranted) {
            _assistantState.value = AssistantState.ERROR
            _errorMessage.value = "Microphone permission is required for voice commands."
            _statusBanner.value = "Grant Microphone permission to speak."
            return
        }

        _errorMessage.value = null
        val prefs = preferences.value
        val needVerification = requireSpeakerVerification &&
            voiceSamples.value.isNotEmpty() &&
            !_ownerVerifiedForSession.value

        if (needVerification) {
            viewModelScope.launch {
                _assistantState.value = AssistantState.VERIFYING
                _pipelineStep.value = "Step 1/5 • Verifying speaker identity"
                _statusBanner.value = "Speak briefly so BABY can verify it's you..."
                val pcm = container.speakerVerificationEngine.recordAudioSamples(durationMs = 2600L)
                if (pcm == null) {
                    _assistantState.value = AssistantState.ERROR
                    _errorMessage.value = "Could not capture audio for speaker verification."
                    return@launch
                }
                val result = container.speakerVerificationEngine.verifySpeaker(
                    pcm = pcm,
                    threshold = prefs.speakerThreshold,
                    antiSpoofingEnabled = prefs.antiSpoofingEnabled
                )
                _lastVerification.value = result
                if (!result.isVerified) {
                    _assistantState.value = AssistantState.ERROR
                    _pipelineStep.value = "Rejected • Unverified speaker"
                    _errorMessage.value = result.reason
                    _statusBanner.value = "Voice not matched. Use PIN fallback if this is you."
                    container.conversationRepository.addMessage(
                        ConversationMessageEntity(
                            sessionId = sessionId,
                            role = "system",
                            text = "Speaker rejected (${(result.confidence * 100).toInt()}%). ${result.reason}",
                            languageTag = "EN",
                            verificationStatus = "REJECTED",
                            executionMode = "OFFLINE"
                        )
                    )
                    return@launch
                }
                _ownerVerifiedForSession.value = true
                _statusBanner.value = "Owner verified (${(result.confidence * 100).toInt()}%)! Listening..."
                beginSpeechRecognition()
            }
        } else {
            beginSpeechRecognition()
        }
    }

    private fun beginSpeechRecognition() {
        val prefs = preferences.value
        val langTag = when (prefs.ttsLanguageMode) {
            "TA" -> "ta-IN"
            "EN_US" -> "en-US"
            else -> "en-IN"
        }
        _assistantState.value = AssistantState.LISTENING
        _pipelineStep.value = "Step 2/5 • Listening (${langTag})"
        _statusBanner.value = "Listening... say \"Baby Stop\" anytime to cancel."

        container.speechVoiceEngine.startListening(
            preferOffline = prefs.offlineModeOnly || !isNetworkAvailable(),
            languageTag = langTag,
            timeoutSeconds = prefs.listeningTimeoutSeconds,
            onResult = { transcript ->
                if (OfflineCommandParser.isEmergencyStop(transcript)) {
                    emergencyStop()
                } else {
                    processUserCommand(
                        rawInput = transcript,
                        verificationTag = if (_ownerVerifiedForSession.value) "VERIFIED" else "UNENROLLED"
                    )
                }
            },
            onError = { err ->
                _assistantState.value = AssistantState.STANDBY
                _pipelineStep.value = null
                _statusBanner.value = err
            }
        )
    }

    private fun verifyAndProcessVoiceCommand(command: String) {
        if (OfflineCommandParser.isEmergencyStop(command)) {
            emergencyStop()
            return
        }
        processUserCommand(
            rawInput = command,
            verificationTag = if (_ownerVerifiedForSession.value) "VERIFIED" else "WAKE_PHRASE"
        )
    }

    fun unlockWithPin(pin: String): Boolean {
        val hash = preferences.value.pinHash ?: return false
        val ok = SecureVoiceCipher.verifyPin(pin, hash)
        if (ok) {
            _ownerVerifiedForSession.value = true
            _errorMessage.value = null
            _assistantState.value = AssistantState.STANDBY
            _statusBanner.value = "Unlocked with fallback PIN."
        } else {
            _errorMessage.value = "Incorrect PIN."
        }
        return ok
    }

    fun lockOwnerSession() {
        _ownerVerifiedForSession.value = false
        _statusBanner.value = "Session locked. Next voice command will verify speaker identity."
    }

    fun submitTextCommand(input: String) {
        val cleaned = input.trim()
        if (cleaned.isEmpty()) return
        if (OfflineCommandParser.isEmergencyStop(cleaned)) {
            emergencyStop()
            return
        }
        processUserCommand(
            rawInput = cleaned,
            verificationTag = if (_ownerVerifiedForSession.value) "VERIFIED" else "TEXT"
        )
    }

    private fun processUserCommand(rawInput: String, verificationTag: String) {
        activeCommandJob?.cancel()
        activeCommandJob = viewModelScope.launch {
            _errorMessage.value = null
            _assistantState.value = AssistantState.THINKING
            _pipelineStep.value = "Step 3/5 • Understanding Tamil / English / Tanglish"

            val prefs = preferences.value
            val useOnline = !prefs.offlineModeOnly && isNetworkAvailable()

            try {
                val screenSnapshot = BabyAccessibilityService.get()?.captureScreenSnapshot()
                if (screenSnapshot != null) _lastScreenSnapshot.value = screenSnapshot

                val history = container.conversationRepository.getRecentContext(sessionId, limit = 10)
                val enabledMemories = if (prefs.longTermMemoryEnabled) {
                    container.memoryRepository.getEnabledMemories()
                } else emptyList()

                val plan = if (useOnline) {
                    container.geminiBrain.planCommand(
                        userInput = rawInput,
                        history = history,
                        memories = enabledMemories,
                        screenSnapshot = screenSnapshot?.toCompactPromptText(35),
                        ownerName = prefs.ownerName
                    )
                } else {
                    OfflineCommandParser.parse(rawInput)
                }

                // Store user message with corrected transcription if improved
                container.conversationRepository.addMessage(
                    ConversationMessageEntity(
                        sessionId = sessionId,
                        role = "user",
                        text = plan.correctedInput,
                        languageTag = plan.detectedLanguage.badge,
                        verificationStatus = verificationTag,
                        executionMode = plan.executionMode
                    )
                )

                // Save suggested memory if enabled
                if (prefs.longTermMemoryEnabled && !plan.suggestedMemory.isNullOrBlank()) {
                    container.memoryRepository.add("habit", plan.suggestedMemory)
                }

                // Check if sensitive action confirmation is required
                if (prefs.requireConfirmSensitiveActions && plan.requiresConfirmation) {
                    _pendingConfirmation.value = PendingConfirmation(rawInput, plan)
                    _assistantState.value = AssistantState.AWAITING_CONFIRM
                    _pipelineStep.value = "Step 4/5 • Awaiting your confirmation"
                    val prompt = plan.confirmationPrompt ?: plan.replyText
                    _statusBanner.value = prompt
                    speakReply(prompt)
                    return@launch
                }

                executeConfirmedPlan(rawInput, plan)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini command planning timed out", e)
                _assistantState.value = AssistantState.ERROR
                _pipelineStep.value = null
                _errorMessage.value = "Gemini timed out. Try again or enable Offline Mode for basic commands."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process command", e)
                _assistantState.value = AssistantState.ERROR
                _pipelineStep.value = null
                _errorMessage.value = e.localizedMessage ?: "AI processing failed."
                _statusBanner.value = "Request failed — check error details."
            }
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        viewModelScope.launch {
            executeConfirmedPlan(pending.commandText, pending.plan)
        }
    }

    fun cancelPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        viewModelScope.launch {
            container.conversationRepository.addMessage(
                ConversationMessageEntity(
                    sessionId = sessionId,
                    role = "assistant",
                    text = "Cancelled — I did not run that sensitive action.",
                    languageTag = pending.plan.detectedLanguage.badge,
                    actionSummary = "CANCELLED",
                    executionMode = pending.plan.executionMode
                )
            )
            container.actionLogRepository.log(
                commandText = pending.commandText,
                actionType = pending.plan.actions.joinToString(",") { it.type.name },
                target = pending.plan.actions.firstOrNull()?.target.orEmpty(),
                status = "CANCELLED",
                detail = "User cancelled sensitive action confirmation."
            )
            _assistantState.value = AssistantState.STANDBY
            _pipelineStep.value = null
            _statusBanner.value = "Cancelled."
        }
    }

    private suspend fun executeConfirmedPlan(rawInput: String, plan: AssistantPlan) {
        _pipelineStep.value = "Step 4/5 • Executing & verifying actions"
        val outcomes = if (plan.actions.isNotEmpty()) {
            container.actionExecutor.executePlan(rawInput, plan.actions)
        } else emptyList()

        val summary = outcomes.takeIf { it.isNotEmpty() }?.joinToString(" • ") {
            "${it.status}: ${it.detail}"
        }

        // If READ_SCREEN returned raw text and online, enrich explanation via Gemini
        val readScreenOutput = outcomes.firstNotNullOfOrNull { it.readOutput }
        val finalReply = if (readScreenOutput != null && !preferences.value.offlineModeOnly && isNetworkAvailable()) {
            try {
                container.geminiBrain.explainScreen(
                    question = rawInput,
                    accessibilityText = readScreenOutput,
                    screenshot = null
                )
            } catch (_: Exception) {
                "${plan.replyText}\n\n$readScreenOutput"
            }
        } else if (readScreenOutput != null) {
            "${plan.replyText}\n\n$readScreenOutput"
        } else if (outcomes.any { it.status != "SUCCESS" }) {
            val issues = outcomes.filter { it.status != "SUCCESS" }.joinToString(" ") { it.detail }
            "${plan.replyText} ($issues)"
        } else {
            plan.replyText
        }

        _pipelineStep.value = "Step 5/5 • Verified & speaking"
        container.conversationRepository.addMessage(
            ConversationMessageEntity(
                sessionId = sessionId,
                role = "assistant",
                text = finalReply,
                languageTag = plan.detectedLanguage.badge,
                actionSummary = summary,
                verificationStatus = if (outcomes.all { it.status == "SUCCESS" }) "VERIFIED" else "PARTIAL",
                executionMode = plan.executionMode
            )
        )

        _statusBanner.value = finalReply.take(120)
        speakReply(finalReply)
    }

    fun speakReply(text: String) {
        val prefs = preferences.value
        _assistantState.value = AssistantState.SPEAKING
        container.speechVoiceEngine.speak(
            text = text,
            speed = prefs.ttsSpeed,
            languageMode = prefs.ttsLanguageMode
        )
    }

    fun stopSpeaking() {
        container.speechVoiceEngine.stopSpeaking()
        if (_assistantState.value == AssistantState.SPEAKING) {
            _assistantState.value = AssistantState.STANDBY
        }
    }

    // --- Voice Enrollment ---
    fun recordEnrollmentSample(promptIndex: Int) {
        refreshPermissions()
        if (!_permissions.value.microphoneGranted) {
            _enrollmentStatus.value = "Microphone permission is required to enroll your voice."
            return
        }
        val phrase = SpeakerVerificationEngine.ENROLLMENT_PROMPTS.getOrElse(promptIndex) {
            SpeakerVerificationEngine.ENROLLMENT_PROMPTS.first()
        }
        viewModelScope.launch {
            _enrollmentStatus.value = "Recording sample ${promptIndex + 1}... speak clearly now."
            val pcm = container.speakerVerificationEngine.recordAudioSamples(durationMs = 3400L)
            if (pcm == null) {
                _enrollmentStatus.value = "Capture cancelled or microphone unavailable."
                return@launch
            }
            val result = container.speakerVerificationEngine.enrollSampleFromPcm(phrase, pcm)
            result.onSuccess { sample ->
                _enrollmentStatus.value = "Saved encrypted sample #${sample.id} (Pitch: ${sample.pitchMeanHz.toInt()} Hz)."
            }.onFailure { err ->
                _enrollmentStatus.value = err.localizedMessage ?: "Failed to enroll voice sample."
            }
        }
    }

    fun deleteVoiceSample(id: Long) {
        viewModelScope.launch {
            container.voiceProfileRepository.deleteById(id)
        }
    }

    fun clearVoiceProfile() {
        viewModelScope.launch {
            container.speakerVerificationEngine.clearAllSamples()
            _ownerVerifiedForSession.value = false
            _enrollmentStatus.value = "Voice profile deleted from device."
        }
    }

    fun completeOnboarding(ownerName: String, fallbackPin: String?) {
        viewModelScope.launch {
            container.preferencesStore.setOwnerName(ownerName)
            if (!fallbackPin.isNullOrBlank() && fallbackPin.length >= 4) {
                container.preferencesStore.setFallbackPin(fallbackPin)
            }
            container.preferencesStore.setOnboardingCompleted(true)
        }
    }

    // --- Screen Understanding ---
    fun refreshScreenSnapshot() {
        val snap = BabyAccessibilityService.get()?.captureScreenSnapshot()
        _lastScreenSnapshot.value = snap
        if (snap == null) {
            _screenAnalysisResult.value = "Accessibility Service is not enabled or no active window is readable."
        }
    }

    fun analyzeCurrentScreen(question: String, screenshot: Bitmap? = null) {
        viewModelScope.launch {
            _isAnalyzingScreen.value = true
            _screenAnalysisResult.value = null
            try {
                val snap = BabyAccessibilityService.get()?.captureScreenSnapshot()
                _lastScreenSnapshot.value = snap
                val accessibleText = snap?.toCompactPromptText(maxItems = 50).orEmpty()

                if (preferences.value.offlineModeOnly || !isNetworkAvailable()) {
                    _screenAnalysisResult.value = if (accessibleText.isNotBlank()) {
                        "Offline screen read:\n\n$accessibleText"
                    } else {
                        "Offline mode: Enable BABY Phone Control (Accessibility) to inspect visible text locally."
                    }
                } else {
                    val reply = container.geminiBrain.explainScreen(
                        question = question,
                        accessibilityText = accessibleText,
                        screenshot = screenshot
                    )
                    _screenAnalysisResult.value = reply
                    speakReply(reply)
                }
            } catch (e: TimeoutCancellationException) {
                _screenAnalysisResult.value = "Screen analysis timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _screenAnalysisResult.value = "Screen analysis failed: ${e.localizedMessage}"
            } finally {
                _isAnalyzingScreen.value = false
            }
        }
    }

    fun analyzeMediaProjectionResult(resultCode: Int, data: Intent, question: String) {
        viewModelScope.launch {
            _isAnalyzingScreen.value = true
            val bitmap = container.screenCaptureManager.captureSingleFrame(resultCode, data)
            if (bitmap == null) {
                _isAnalyzingScreen.value = false
                _screenAnalysisResult.value = "Screen capture was denied or failed."
                return@launch
            }
            analyzeCurrentScreen(question, bitmap)
        }
    }

    fun createScreenCaptureIntent(): Intent? = container.screenCaptureManager.createCaptureConsentIntent()

    // --- Memory & Logs ---
    fun addMemory(category: String, content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            container.memoryRepository.add(category, content)
        }
    }

    fun toggleMemory(entry: MemoryEntryEntity) {
        viewModelScope.launch { container.memoryRepository.toggle(entry) }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { container.memoryRepository.deleteById(id) }
    }

    fun clearConversationHistory() {
        viewModelScope.launch { container.conversationRepository.clearAll() }
    }

    fun clearActionLogs() {
        viewModelScope.launch { container.actionLogRepository.clearAll() }
    }

    // --- Settings ---
    fun toggleBackgroundListening(enabled: Boolean) {
        refreshPermissions()
        if (enabled && !_permissions.value.microphoneGranted) {
            _errorMessage.value = "Grant Microphone permission before enabling background standby."
            return
        }
        viewModelScope.launch {
            container.preferencesStore.setBackgroundListeningEnabled(enabled)
            if (enabled) {
                BabyWakeWordService.start(appContext)
            } else {
                BabyWakeWordService.stop(appContext)
            }
        }
    }

    fun updateWakePhrases(phrases: List<String>) {
        viewModelScope.launch { container.preferencesStore.setWakePhrases(phrases) }
    }

    fun updateSpeakerThreshold(threshold: Float) {
        viewModelScope.launch { container.preferencesStore.setSpeakerThreshold(threshold) }
    }

    fun updateAntiSpoofing(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setAntiSpoofingEnabled(enabled) }
    }

    fun updateEnforceVerification(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setEnforceSpeakerVerification(enabled) }
    }

    fun updateOfflineMode(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setOfflineModeOnly(enabled) }
    }

    fun updateTtsSpeed(speed: Float) {
        viewModelScope.launch { container.preferencesStore.setTtsSpeed(speed) }
    }

    fun updateTtsLanguageMode(mode: String) {
        viewModelScope.launch { container.preferencesStore.setTtsLanguageMode(mode) }
    }

    fun updateListeningTimeout(seconds: Int) {
        viewModelScope.launch { container.preferencesStore.setListeningTimeoutSeconds(seconds) }
    }

    fun updateMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setLongTermMemoryEnabled(enabled) }
    }

    fun updateConfirmSensitive(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setRequireConfirmSensitiveActions(enabled) }
    }

    fun updateFallbackPin(pin: String) {
        if (pin.length < 4) return
        viewModelScope.launch { container.preferencesStore.setFallbackPin(pin) }
    }

    fun updateOwnerName(name: String) {
        viewModelScope.launch { container.preferencesStore.setOwnerName(name) }
    }

    override fun onCleared() {
        activeCommandJob?.cancel()
        container.speechVoiceEngine.release()
        super.onCleared()
    }

    class Factory(
        private val context: Context,
        private val container: BabyAppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BabyViewModel(context.applicationContext, container) as T
        }
    }
}
