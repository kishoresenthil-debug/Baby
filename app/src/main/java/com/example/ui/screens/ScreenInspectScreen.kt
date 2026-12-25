package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.control.PermissionChecker
import com.example.ui.BabyViewModel
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.StatusVerified
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ScreenInspectScreen(
    viewModel: BabyViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accessibilityConnected by viewModel.accessibilityConnected.collectAsStateWithLifecycle()
    val snapshot by viewModel.lastScreenSnapshot.collectAsStateWithLifecycle()
    val analysis by viewModel.screenAnalysisResult.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzingScreen.collectAsStateWithLifecycle()

    var question by remember { mutableStateOf("Screen la enna irukku? Explain briefly.") }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.analyzeMediaProjectionResult(result.resultCode, data, question)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Column {
                Text("Screen Understanding", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Uses Accessibility nodes and explicit user-approved MediaProjection capture only. Never captures secretly.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        item(key = "status_card") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = if (accessibilityConnected) "Accessibility Connected" else "Accessibility Off",
                        accentColor = if (accessibilityConnected) StatusVerified else StatusWarning
                    )
                    if (!accessibilityConnected) {
                        OutlinedButton(
                            onClick = { PermissionChecker.openAccessibilitySettings(context) },
                            modifier = Modifier.testTag("enable_accessibility_button")
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enable")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.refreshScreenSnapshot() },
                            modifier = Modifier.testTag("refresh_screen_nodes_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Read UI")
                        }
                    }
                }
            }
        }

        item(key = "prompt_card") {
            GlassCard {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Ask about this screen") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("screen_question_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.analyzeCurrentScreen(question) },
                        enabled = !isAnalyzing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = DeepNavyBg
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("analyze_accessibility_button")
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Analyze Nodes")
                    }
                    Button(
                        onClick = {
                            viewModel.createScreenCaptureIntent()?.let { intent ->
                                mediaProjectionLauncher.launch(intent)
                            }
                        },
                        enabled = !isAnalyzing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonViolet,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("capture_screen_once_button")
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Capture Once")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                val quickQuestions = listOf(
                    "Screen la enna irukku?",
                    "Indha page explain pannu",
                    "Where is the settings button?",
                    "Read this text aloud"
                )
                quickQuestions.forEach { q ->
                    OutlinedButton(
                        onClick = {
                            question = q
                            viewModel.analyzeCurrentScreen(q)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        Text(q, color = CyanGlow)
                    }
                }
            }
        }

        if (isAnalyzing) {
            item(key = "loading") {
                GlassCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = CyanGlow, modifier = Modifier.size(22.dp))
                        Text("Analyzing screen with Gemini...", color = TextPrimary)
                    }
                }
            }
        }

        if (!analysis.isNullOrBlank()) {
            item(key = "analysis_result") {
                GlassCard(borderColor = CyanGlow.copy(alpha = 0.65f)) {
                    Text("BABY Explanation", style = MaterialTheme.typography.labelLarge, color = CyanGlow)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(analysis.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                }
            }
        }

        snapshot?.let { snap ->
            item(key = "nodes_header") {
                Text(
                    text = "Visible Nodes • ${snap.packageName} (${snap.nodes.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
            }
            items(snap.nodes.take(25)) { node ->
                GlassCard(contentPadding = 10.dp) {
                    Text(
                        text = node.label.ifBlank { "(${node.className})" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = buildString {
                            append(node.className)
                            if (node.isClickable) append(" • clickable")
                            if (node.isEditable) append(" • input")
                            if (node.isScrollable) append(" • scrollable")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }
}
