package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ConversationMessageEntity
import com.example.ui.AssistantState
import com.example.ui.BabyViewModel
import com.example.ui.components.BabyOrb
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceVariant
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusVerified
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    viewModel: BabyViewModel,
    onOpenEnrollment: () -> Unit,
    onOpenScreenInspect: () -> Unit,
    onRequestMicPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val state by viewModel.assistantState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val pipelineStep by viewModel.pipelineStep.collectAsStateWithLifecycle()
    val errorMsg by viewModel.errorMessage.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val voiceSamples by viewModel.voiceSamples.collectAsStateWithLifecycle()
    val ownerVerified by viewModel.ownerVerifiedForSession.collectAsStateWithLifecycle()
    val wakeRunning by viewModel.isWakeServiceRunning.collectAsStateWithLifecycle()
    val pendingConfirm by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val sttRms by viewModel.sttRmsLevel.collectAsStateWithLifecycle()
    val ambientVad by viewModel.ambientVadLevel.collectAsStateWithLifecycle()
    val enrollAmp by viewModel.micEnrollmentAmplitude.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()

    var textInput by remember { mutableStateOf("") }
    var showPinDialog by remember { mutableStateOf(false) }
    var pinEntry by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val orbAmplitude = maxOf(sttRms, enrollAmp, if (wakeRunning) ambientVad * 0.45f else 0f)

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            containerColor = GlassSurface,
            title = { Text("Owner PIN Fallback", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter your fallback PIN to unlock this session when voice verification is noisy.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = pinEntry,
                        onValueChange = { if (it.length <= 8) pinEntry = it.filter(Char::isDigit) },
                        label = { Text("PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_fallback_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.unlockWithPin(pinEntry)) {
                            pinEntry = ""
                            showPinDialog = false
                        }
                    },
                    modifier = Modifier.testTag("pin_fallback_confirm_button")
                ) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(ElectricBlue, NeonViolet))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = "BABY logo",
                        tint = DeepNavyBg,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "BABY",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "Personal AI • தமிழ் / EN / Tanglish",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanGlow
                    )
                }
            }

            // Master background standby toggle
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (wakeRunning) "Standby ON" else "Standby",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (wakeRunning) StatusVerified else TextMuted
                )
                Spacer(modifier = Modifier.width(6.dp))
                Switch(
                    checked = prefs.backgroundListeningEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !permissions.microphoneGranted) {
                            onRequestMicPermission()
                        } else {
                            viewModel.toggleBackgroundListening(enabled)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = DeepNavyBg,
                        checkedTrackColor = StatusVerified,
                        uncheckedTrackColor = GlassSurfaceVariant
                    ),
                    modifier = Modifier.testTag("background_listening_switch")
                )
            }
        }

        // Status Pills row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isEnrolled = voiceSamples.isNotEmpty()
            StatusPill(
                label = when {
                    ownerVerified -> "Owner Verified"
                    isEnrolled -> "Voice Locked"
                    else -> "Enroll Voice"
                },
                accentColor = when {
                    ownerVerified -> StatusVerified
                    isEnrolled -> ElectricBlue
                    else -> StatusWarning
                },
                icon = when {
                    ownerVerified -> Icons.Filled.VerifiedUser
                    isEnrolled -> Icons.Filled.Lock
                    else -> Icons.Outlined.RecordVoiceOver
                },
                onClick = {
                    if (!isEnrolled) onOpenEnrollment()
                    else if (ownerVerified) viewModel.lockOwnerSession()
                    else if (!prefs.pinHash.isNullOrBlank()) showPinDialog = true
                    else onOpenEnrollment()
                }
            )
            val online = !prefs.offlineModeOnly && viewModel.isNetworkAvailable()
            StatusPill(
                label = if (online) "Gemini Online" else "Offline Mode",
                accentColor = if (online) CyanGlow else StatusWarning,
                icon = if (online) Icons.Filled.Shield else Icons.Filled.CloudOff
            )
            StatusPill(
                label = if (permissions.accessibilityEnabled) "Control Ready" else "Accessibility Off",
                accentColor = if (permissions.accessibilityEnabled) StatusVerified else TextMuted,
                icon = if (permissions.accessibilityEnabled) Icons.Filled.CheckCircle else Icons.Outlined.LockOpen
            )
        }

        // Scrollable conversation + Orb area
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Hero Orb item at top
            item(key = "orb_hero") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BabyOrb(
                        state = state,
                        amplitude = orbAmplitude,
                        onClick = {
                            if (!permissions.microphoneGranted) {
                                onRequestMicPermission()
                            } else {
                                viewModel.onOrbTapped()
                            }
                        },
                        size = if (messages.isEmpty()) 210.dp else 148.dp,
                        modifier = Modifier.testTag("baby_voice_orb")
                    )

                    Text(
                        text = when (state) {
                            AssistantState.STANDBY -> "Tap orb or say \"${prefs.wakePhrases.firstOrNull() ?: "Hey Baby"}\""
                            AssistantState.LISTENING -> "Listening..."
                            AssistantState.VERIFYING -> "Verifying your voiceprint..."
                            AssistantState.THINKING -> "Thinking in Tamil / English / Tanglish..."
                            AssistantState.SPEAKING -> "Speaking..."
                            AssistantState.AWAITING_CONFIRM -> "Confirmation required"
                            AssistantState.ERROR -> "Attention needed"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = when (state) {
                            AssistantState.LISTENING -> CyanGlow
                            AssistantState.THINKING -> NeonViolet
                            AssistantState.SPEAKING -> StatusVerified
                            AssistantState.ERROR -> StatusError
                            AssistantState.AWAITING_CONFIRM, AssistantState.VERIFYING -> StatusWarning
                            else -> TextPrimary
                        }
                    )

                    if (!pipelineStep.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = pipelineStep.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanGlow.copy(alpha = 0.85f)
                        )
                    }

                    val liveSub = if (state == AssistantState.LISTENING && partialTranscript.isNotBlank()) {
                        "\"$partialTranscript\""
                    } else {
                        statusBanner
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = liveSub,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Emergency Stop button when active
                    AnimatedVisibility(
                        visible = state == AssistantState.LISTENING ||
                            state == AssistantState.THINKING ||
                            state == AssistantState.SPEAKING ||
                            state == AssistantState.VERIFYING
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.emergencyStop() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusError,
                                contentColor = DeepNavyBg
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("emergency_stop_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Baby Stop")
                        }
                    }

                    // Transparent error card
                    if (!errorMsg.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        GlassCard(
                            borderColor = StatusError.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = "Error",
                                    tint = StatusError,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = errorMsg.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary
                                    )
                                    if (!prefs.pinHash.isNullOrBlank() && !ownerVerified) {
                                        TextButton(
                                            onClick = { showPinDialog = true },
                                            modifier = Modifier.testTag("unlock_pin_button")
                                        ) {
                                            Text("Unlock with fallback PIN", color = CyanGlow)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Sensitive action confirmation card
                    pendingConfirm?.let { pending ->
                        Spacer(modifier = Modifier.height(10.dp))
                        GlassCard(
                            borderColor = StatusWarning,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Sensitive Action Confirmation",
                                style = MaterialTheme.typography.labelLarge,
                                color = StatusWarning
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = pending.plan.confirmationPrompt ?: pending.plan.replyText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.cancelPendingAction() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("cancel_sensitive_action_button")
                                ) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = { viewModel.confirmPendingAction() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = StatusWarning,
                                        contentColor = DeepNavyBg
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("confirm_sensitive_action_button")
                                ) {
                                    Text("Confirm")
                                }
                            }
                        }
                    }
                }
            }

            // Empty state suggestions when no messages yet
            if (messages.isEmpty()) {
                item(key = "quick_starters") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Try natural commands in any language",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanGlow
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val starters = listOf(
                            "Enakku YouTube open pannu",
                            "எனக்கு Settings ஓப்பன் பண்ணு",
                            "Phone ah silent la podu",
                            "Screen la enna irukku?",
                            "Brightness increase pannu"
                        )
                        starters.forEach { sample ->
                            Surface(
                                color = GlassSurfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .border(1.dp, GlassBorder.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .clickable { viewModel.submitTextCommand(sample) }
                            ) {
                                Text(
                                    text = "\"$sample\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Conversation messages
            items(messages, key = { it.id }) { msg ->
                ConversationBubble(
                    message = msg,
                    onReplayTts = {
                        if (isSpeaking) viewModel.stopSpeaking() else viewModel.speakReply(msg.text)
                    }
                )
            }
        }

        // Bottom composer bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onOpenScreenInspect,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(GlassSurfaceVariant)
                    .border(1.dp, GlassBorder, CircleShape)
                    .testTag("screen_inspect_shortcut")
            ) {
                Icon(
                    imageVector = Icons.Filled.Visibility,
                    contentDescription = "Inspect current screen",
                    tint = CyanGlow,
                    modifier = Modifier.size(20.dp)
                )
            }

            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                placeholder = {
                    Text(
                        "Type Tamil, English, or Tanglish...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = GlassSurface,
                    unfocusedContainerColor = GlassSurface,
                    focusedBorderColor = ElectricBlue,
                    unfocusedBorderColor = GlassBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (textInput.isNotBlank()) {
                            viewModel.submitTextCommand(textInput)
                            textInput = ""
                        }
                    }
                ),
                trailingIcon = {
                    if (textInput.isNotBlank()) {
                        IconButton(
                            onClick = {
                                viewModel.submitTextCommand(textInput)
                                textInput = ""
                            },
                            modifier = Modifier.testTag("send_command_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send command",
                                tint = ElectricBlue
                            )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("command_text_input")
            )

            IconButton(
                onClick = {
                    if (!permissions.microphoneGranted) onRequestMicPermission()
                    else viewModel.onOrbTapped()
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (state == AssistantState.LISTENING) listOf(StatusError, NeonViolet)
                            else listOf(ElectricBlue, NeonViolet)
                        )
                    )
                    .testTag("mic_control_button")
            ) {
                Icon(
                    imageVector = if (state == AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (state == AssistantState.LISTENING) "Stop listening" else "Start listening",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun ConversationBubble(
    message: ConversationMessageEntity,
    onReplayTts: () -> Unit
) {
    val isUser = message.role == "user"
    val isSystem = message.role == "system"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = when {
            isUser -> Alignment.End
            isSystem -> Alignment.CenterHorizontally
            else -> Alignment.Start
        }
    ) {
        val borderColor = when {
            isUser -> ElectricBlue.copy(alpha = 0.55f)
            isSystem -> StatusError.copy(alpha = 0.65f)
            else -> NeonViolet.copy(alpha = 0.50f)
        }
        val bgColor = when {
            isUser -> ElectricBlue.copy(alpha = 0.14f)
            isSystem -> StatusError.copy(alpha = 0.14f)
            else -> GlassSurface.copy(alpha = 0.92f)
        }

        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .background(bgColor)
                .border(
                    width = 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = message.languageTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanGlow
                )
                Text(
                    text = "• ${message.executionMode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.executionMode == "OFFLINE") StatusWarning else TextMuted
                )
                if (!message.verificationStatus.isNullOrBlank()) {
                    Text(
                        text = "• ${message.verificationStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = when (message.verificationStatus) {
                            "VERIFIED" -> StatusVerified
                            "REJECTED" -> StatusError
                            else -> TextSecondary
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            if (!message.actionSummary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = message.actionSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusVerified
                )
            }
            if (!isUser && !isSystem) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onReplayTts) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = "Speak reply",
                            tint = CyanGlow,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
