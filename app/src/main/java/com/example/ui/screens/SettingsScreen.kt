package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.control.PermissionChecker
import com.example.ui.BabyViewModel
import com.example.ui.components.GlassCard
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusVerified
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: BabyViewModel,
    onOpenEnrollment: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val onDeviceStt by viewModel.onDeviceSttAvailable.collectAsStateWithLifecycle()
    val tamilTts by viewModel.tamilTtsAvailable.collectAsStateWithLifecycle()
    val voiceSamples by viewModel.voiceSamples.collectAsStateWithLifecycle()

    var newPhrase by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Column {
                Text("Control & Security Settings", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "Manage wake phrases, voice identity, TTS, offline mode, and Android permissions.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // Wake Phrases
        item(key = "wake_phrases") {
            GlassCard {
                Text("Accepted Wake Phrases", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Low-power foreground standby uses adaptive VAD energy gating with on-device phrase confirmation (no Gemini audio streaming during standby). Note: A custom neural .tflite wake-word binary is not bundled in this build.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    prefs.wakePhrases.forEach { phrase ->
                        InputChip(
                            selected = true,
                            onClick = {
                                if (prefs.wakePhrases.size > 1) {
                                    viewModel.updateWakePhrases(prefs.wakePhrases - phrase)
                                }
                            },
                            label = { Text(phrase) },
                            trailingIcon = {
                                if (prefs.wakePhrases.size > 1) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove $phrase", modifier = Modifier.size(16.dp))
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newPhrase,
                        onValueChange = { newPhrase = it },
                        placeholder = { Text("Add wake phrase") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_wake_phrase_input")
                    )
                    Button(
                        onClick = {
                            if (newPhrase.isNotBlank()) {
                                viewModel.updateWakePhrases(prefs.wakePhrases + newPhrase.trim())
                                newPhrase = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = DeepNavyBg),
                        modifier = Modifier.testTag("add_wake_phrase_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add wake phrase")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Active Listening Timeout: ${prefs.listeningTimeoutSeconds}s",
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanGlow
                )
                Slider(
                    value = prefs.listeningTimeoutSeconds.toFloat(),
                    onValueChange = { viewModel.updateListeningTimeout(it.toInt()) },
                    valueRange = 5f..30f
                )
            }
        }

        // Speaker Verification & Security
        item(key = "speaker_security") {
            GlassCard(borderColor = NeonViolet.copy(alpha = 0.55f)) {
                Text("Personal Voice Verification", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                ToggleRow(
                    label = "Enforce Speaker Verification",
                    subtitle = "Require voiceprint match before accepting voice commands",
                    checked = prefs.enforceSpeakerVerification,
                    onCheckedChange = { viewModel.updateEnforceVerification(it) }
                )
                ToggleRow(
                    label = "Anti-Spoofing Heuristics",
                    subtitle = "Flag clipping & flat speaker-replay signatures",
                    checked = prefs.antiSpoofingEnabled,
                    onCheckedChange = { viewModel.updateAntiSpoofing(it) }
                )
                ToggleRow(
                    label = "Confirm Sensitive Actions",
                    subtitle = "Ask before messages, calls, deletes, or payments",
                    checked = prefs.requireConfirmSensitiveActions,
                    onCheckedChange = { viewModel.updateConfirmSensitive(it) }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Match Threshold: ${(prefs.speakerThreshold * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanGlow
                )
                Slider(
                    value = prefs.speakerThreshold,
                    onValueChange = { viewModel.updateSpeakerThreshold(it) },
                    valueRange = 0.55f..0.90f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenEnrollment,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = TextPrimary),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manage_voice_profile_button")
                    ) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retrain (${voiceSamples.size})")
                    }
                    OutlinedButton(
                        onClick = { viewModel.clearVoiceProfile() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Delete Profile", color = StatusError)
                    }
                }
            }
        }

        // Speech & Offline Mode
        item(key = "speech_offline") {
            GlassCard {
                Text("Voice, Language & Offline Mode", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                ToggleRow(
                    label = "Offline-Only Mode",
                    subtitle = "Disable Gemini cloud calls; use local device commands",
                    checked = prefs.offlineModeOnly,
                    onCheckedChange = { viewModel.updateOfflineMode(it) }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text("TTS Language Mode", style = MaterialTheme.typography.labelLarge, color = CyanGlow)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("AUTO" to "Auto Detect", "TA" to "Tamil (ta-IN)", "EN_IN" to "English (IN)", "EN_US" to "English (US)").forEach { (code, label) ->
                        FilterChip(
                            selected = prefs.ttsLanguageMode == code,
                            onClick = { viewModel.updateTtsLanguageMode(code) },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Speaking Speed: ${String.format("%.1f", prefs.ttsSpeed)}x",
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanGlow
                )
                Slider(
                    value = prefs.ttsSpeed,
                    onValueChange = { viewModel.updateTtsSpeed(it) },
                    valueRange = 0.6f..1.6f
                )
                Text(
                    text = "Device Capabilities • On-device STT: ${if (onDeviceStt) "Available" else "Limited"} • Tamil TTS: ${if (tamilTts) "Installed" else "Install in System TTS"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }

        // Permissions Hub
        item(key = "permissions_hub") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Android Permissions Hub", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    OutlinedButton(onClick = { viewModel.refreshPermissions() }) {
                        Text("Refresh")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRow("Microphone", permissions.microphoneGranted, "Voice input & enrollment", onRequestMicPermission)
                PermissionRow("Notifications", permissions.notificationsGranted, "Foreground standby indicator", onRequestNotifPermission)
                PermissionRow("Accessibility Service", permissions.accessibilityEnabled, "Tap, scroll, type & read screen") {
                    PermissionChecker.openAccessibilitySettings(context)
                }
                PermissionRow("Modify System Settings", permissions.writeSettingsGranted, "Brightness adjustment") {
                    PermissionChecker.openWriteSettings(context)
                }
                PermissionRow("Do Not Disturb Access", permissions.dndPolicyGranted, "Silent mode switching") {
                    PermissionChecker.openDndPolicySettings(context)
                }
                PermissionRow("Notification Listener", permissions.notificationListenerGranted, "Read notifications on request") {
                    PermissionChecker.openNotificationListenerSettings(context)
                }
                PermissionRow("Battery Unrestricted", permissions.batteryUnrestricted, "Reliable low-power standby") {
                    PermissionChecker.openBatteryOptimizationSettings(context)
                }
            }
        }

        // APK build guide
        item(key = "apk_guide") {
            GlassCard {
                Text("APK Build & Install Guide", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Debug APK:\n./gradlew :app:assembleDebug\nOutput: app/build/outputs/apk/debug/app-debug.apk\n\nRelease APK:\nConfigure signing keystore env vars (KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD) and run:\n./gradlew :app:assembleRelease\nOutput: app/build/outputs/apk/release/app-release.apk",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    subtitle: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = if (granted) "Granted" else "Not granted",
                tint = if (granted) StatusVerified else StatusWarning,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
        if (!granted) {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Grant", color = ElectricBlue)
            }
        } else {
            Text("Ready", style = MaterialTheme.typography.labelSmall, color = StatusVerified)
        }
    }
}
