package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.BabyViewModel
import com.example.ui.components.GlassCard
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusVerified
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MemoryScreen(
    viewModel: BabyViewModel,
    modifier: Modifier = Modifier
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val logs by viewModel.actionLogs.collectAsStateWithLifecycle()
    var newMemoryText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Column {
                Text("Private Memory & Logs", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Stored strictly on-device in Room. You control what BABY remembers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        item(key = "memory_toggle_add") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Memory, contentDescription = null, tint = CyanGlow, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Long-Term Memory", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    Switch(
                        checked = prefs.longTermMemoryEnabled,
                        onCheckedChange = { viewModel.updateMemoryEnabled(it) },
                        modifier = Modifier.testTag("long_term_memory_switch")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newMemoryText,
                        onValueChange = { newMemoryText = it },
                        placeholder = { Text("e.g., Amma is my favorite contact") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_memory_input")
                    )
                    Button(
                        onClick = {
                            if (newMemoryText.isNotBlank()) {
                                viewModel.addMemory("preference", newMemoryText)
                                newMemoryText = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = DeepNavyBg
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("add_memory_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Save memory")
                    }
                }
            }
        }

        if (memories.isEmpty()) {
            item(key = "memories_empty") {
                GlassCard {
                    Text(
                        "No private memories yet. Add preferences or let BABY remember helpful facts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            }
        } else {
            items(memories, key = { "mem_${it.id}" }) { entry ->
                GlassCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.category.uppercase(), style = MaterialTheme.typography.labelSmall, color = CyanGlow)
                            Text(entry.content, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                        }
                        Switch(
                            checked = entry.isEnabled,
                            onCheckedChange = { viewModel.toggleMemory(entry) }
                        )
                        IconButton(onClick = { viewModel.deleteMemory(entry.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete memory", tint = StatusError)
                        }
                    }
                }
            }
        }

        item(key = "logs_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verified Action Log (${logs.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                TextButton(
                    onClick = {
                        viewModel.clearActionLogs()
                        viewModel.clearConversationHistory()
                    },
                    modifier = Modifier.testTag("clear_logs_button")
                ) {
                    Text("Clear All", color = StatusError)
                }
            }
        }

        if (logs.isEmpty()) {
            item(key = "logs_empty") {
                GlassCard {
                    Text(
                        "Executed phone actions and their verification outcomes appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            }
        } else {
            items(logs.take(30), key = { "log_${it.id}" }) { log ->
                GlassCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(log.actionType, style = MaterialTheme.typography.labelSmall, color = CyanGlow)
                        Text(
                            text = log.status,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (log.status) {
                                "SUCCESS" -> StatusVerified
                                "FAILED", "DENIED" -> StatusError
                                else -> StatusWarning
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("\"${log.commandText}\"", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Text(log.detail, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        }
    }
}
