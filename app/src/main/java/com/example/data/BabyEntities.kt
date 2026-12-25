package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversation_messages")
data class ConversationMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val role: String, // "user", "assistant", "system"
    val text: String,
    val languageTag: String = "EN", // "TA", "EN", "TANGLISH", "MIXED"
    val actionSummary: String? = null,
    val verificationStatus: String? = null, // "VERIFIED", "REJECTED", "PIN_FALLBACK", "OFFLINE", "PENDING"
    val executionMode: String = "ONLINE", // "ONLINE", "OFFLINE"
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_entries")
data class MemoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String, // "preference", "contact_alias", "habit", "note"
    val content: String,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_samples")
data class VoiceSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val phrase: String,
    val encryptedFeatureBlob: String, // AES-256-GCM encrypted embedding vector (Base64 iv:ciphertext)
    val pitchMeanHz: Float,
    val energyMean: Float,
    val zeroCrossingMean: Float,
    val spectralCentroidMean: Float,
    val spectralFlatnessMean: Float,
    val durationMs: Long,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val commandText: String,
    val actionType: String,
    val target: String,
    val status: String, // "SUCCESS", "FAILED", "DENIED", "CANCELLED", "NEEDS_PERMISSION"
    val detail: String,
    val timestamp: Long = System.currentTimeMillis()
)
