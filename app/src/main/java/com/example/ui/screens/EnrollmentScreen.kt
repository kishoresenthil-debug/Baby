package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.BabyViewModel
import com.example.ui.components.GlassCard
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurfaceVariant
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusVerified
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.SpeakerVerificationEngine

@Composable
fun EnrollmentScreen(
    viewModel: BabyViewModel,
    isOnboarding: Boolean,
    onRequestMicPermission: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val samples by viewModel.voiceSamples.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecordingSample.collectAsStateWithLifecycle()
    val amplitude by viewModel.micEnrollmentAmplitude.collectAsStateWithLifecycle()
    val statusMsg by viewModel.enrollmentStatus.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()

    var ownerName by remember(prefs.ownerName) { mutableStateOf(prefs.ownerName) }
    var pinInput by remember { mutableStateOf("") }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_voice_enrollment_hero_1798157323492)
    } else null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
            ) {
                AsyncImage(
                    model = R.drawable.img_voice_enrollment_hero_1798157323492,
                    contentDescription = "BABY Voice Enrollment Artwork",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(DeepNavyBg.copy(alpha = 0.68f))
                        .padding(14.dp)
                ) {
                    Text(
                        text = if (isOnboarding) "Welcome to BABY" else "Voice Identity Profile",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Enroll your voice on-device. Encrypted with Android Keystore AES-256.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanGlow
                    )
                }
            }
        }

        item(key = "security_note") {
            GlassCard(borderColor = NeonViolet.copy(alpha = 0.6f)) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = NeonViolet,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Separate Wake Word & Speaker Verification",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Saying \"Hey Baby\" never proves identity by itself. After activation, BABY verifies your on-device MFCC + pitch profile against encrypted samples with anti-spoofing checks and a fallback PIN. Acoustic verification is practical for privacy, not 100% biometric certainty.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        item(key = "owner_pin") {
            GlassCard {
                Text("Owner Identity & Fallback PIN", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Your Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("owner_name_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 8) pinInput = it.filter(Char::isDigit) },
                    label = { Text("Fallback PIN (4–8 digits)") },
                    supportingText = {
                        Text(
                            if (prefs.pinHash != null) "PIN configured (leave blank to keep current)"
                            else "Stored as salted SHA-256 hash on device"
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("enrollment_pin_input")
                )
            }
        }

        item(key = "progress_meter") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Voice Samples: ${samples.size} / 5",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (samples.size >= 3) StatusVerified else ElectricBlue
                    )
                    if (samples.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { viewModel.clearVoiceProfile() },
                            modifier = Modifier.testTag("delete_voice_profile_button")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset", color = StatusError)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (samples.size / 5f).coerceIn(0f, 1f) },
                    color = if (samples.size >= 3) StatusVerified else CyanGlow,
                    trackColor = GlassSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                if (isRecording) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Live Mic Input Level", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { amplitude },
                        color = StatusWarning,
                        trackColor = GlassSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                    )
                }
                if (!statusMsg.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = statusMsg.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanGlow
                    )
                }
            }
        }

        itemsIndexed(SpeakerVerificationEngine.ENROLLMENT_PROMPTS) { idx, prompt ->
            val recorded = samples.getOrNull(idx)
            GlassCard(
                borderColor = if (recorded != null) StatusVerified.copy(alpha = 0.65f) else GlassBorder
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sample ${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (recorded != null) StatusVerified else TextMuted
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "\"$prompt\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                        if (recorded != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Encrypted • Pitch ${recorded.pitchMeanHz.toInt()} Hz • ${(recorded.durationMs / 1000f)}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusVerified
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    if (recorded != null) {
                        IconButton(onClick = { viewModel.deleteVoiceSample(recorded.id) }) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Recorded sample ${idx + 1}, tap to remove",
                                tint = StatusVerified
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                if (!permissions.microphoneGranted) {
                                    onRequestMicPermission()
                                } else {
                                    viewModel.recordEnrollmentSample(idx)
                                }
                            },
                            enabled = !isRecording,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricBlue,
                                contentColor = DeepNavyBg
                            ),
                            modifier = Modifier.testTag("record_sample_${idx}_button")
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Record")
                        }
                    }
                }
            }
        }

        item(key = "finish_cta") {
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = {
                    viewModel.completeOnboarding(ownerName, pinInput.takeIf { it.length >= 4 })
                    onFinish()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (samples.size >= 3) StatusVerified else ElectricBlue,
                    contentColor = DeepNavyBg
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("finish_enrollment_button")
            ) {
                Text(
                    text = when {
                        isOnboarding && samples.size >= 3 -> "Finish Setup & Meet BABY"
                        isOnboarding -> "Continue to BABY (Enroll Later)"
                        else -> "Save Voice Profile"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
