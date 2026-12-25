package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.babyDataStore: DataStore<Preferences> by preferencesDataStore(name = "baby_prefs")

data class BabyPreferences(
    val onboardingCompleted: Boolean = false,
    val ownerName: String = "Owner",
    val pinHash: String? = null,
    val wakePhrases: List<String> = DEFAULT_WAKE_PHRASES,
    val backgroundListeningEnabled: Boolean = false,
    val listeningTimeoutSeconds: Int = 12,
    val speakerThreshold: Float = 0.72f,
    val antiSpoofingEnabled: Boolean = true,
    val enforceSpeakerVerification: Boolean = true,
    val offlineModeOnly: Boolean = false,
    val ttsSpeed: Float = 1.0f,
    val ttsLanguageMode: String = "AUTO", // AUTO, TA, EN_IN, EN_US
    val longTermMemoryEnabled: Boolean = true,
    val requireConfirmSensitiveActions: Boolean = true
) {
    companion object {
        val DEFAULT_WAKE_PHRASES = listOf(
            "Hey Baby",
            "Okay Baby",
            "Hey Babes",
            "Baby",
            "Hey Baby Baby"
        )
    }
}

class PreferencesStore(private val context: Context) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val WAKE_PHRASES = stringPreferencesKey("wake_phrases_csv")
        val BG_LISTENING = booleanPreferencesKey("bg_listening")
        val LISTEN_TIMEOUT = intPreferencesKey("listen_timeout_sec")
        val SPEAKER_THRESHOLD = floatPreferencesKey("speaker_threshold")
        val ANTI_SPOOFING = booleanPreferencesKey("anti_spoofing")
        val ENFORCE_VERIFICATION = booleanPreferencesKey("enforce_verification")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val TTS_LANG_MODE = stringPreferencesKey("tts_lang_mode")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive")
    }

    val preferencesFlow: Flow<BabyPreferences> = context.babyDataStore.data.map { prefs ->
        val rawPhrases = prefs[Keys.WAKE_PHRASES]
        val parsedPhrases = rawPhrases
            ?.split("||")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: BabyPreferences.DEFAULT_WAKE_PHRASES

        BabyPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            ownerName = prefs[Keys.OWNER_NAME] ?: "Owner",
            pinHash = prefs[Keys.PIN_HASH],
            wakePhrases = parsedPhrases,
            backgroundListeningEnabled = prefs[Keys.BG_LISTENING] ?: false,
            listeningTimeoutSeconds = (prefs[Keys.LISTEN_TIMEOUT] ?: 12).coerceIn(5, 45),
            speakerThreshold = (prefs[Keys.SPEAKER_THRESHOLD] ?: 0.72f).coerceIn(0.50f, 0.92f),
            antiSpoofingEnabled = prefs[Keys.ANTI_SPOOFING] ?: true,
            enforceSpeakerVerification = prefs[Keys.ENFORCE_VERIFICATION] ?: true,
            offlineModeOnly = prefs[Keys.OFFLINE_ONLY] ?: false,
            ttsSpeed = (prefs[Keys.TTS_SPEED] ?: 1.0f).coerceIn(0.6f, 1.8f),
            ttsLanguageMode = prefs[Keys.TTS_LANG_MODE] ?: "AUTO",
            longTermMemoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
            requireConfirmSensitiveActions = prefs[Keys.CONFIRM_SENSITIVE] ?: true
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.babyDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setOwnerName(name: String) {
        context.babyDataStore.edit { it[Keys.OWNER_NAME] = name.trim().ifBlank { "Owner" } }
    }

    suspend fun setFallbackPin(pin: String) {
        val hash = SecureVoiceCipher.createSaltedPinHash(pin)
        context.babyDataStore.edit { it[Keys.PIN_HASH] = hash }
    }

    suspend fun clearFallbackPin() {
        context.babyDataStore.edit { it.remove(Keys.PIN_HASH) }
    }

    suspend fun setWakePhrases(phrases: List<String>) {
        val cleaned = phrases.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        context.babyDataStore.edit {
            it[Keys.WAKE_PHRASES] = cleaned.joinToString("||")
        }
    }

    suspend fun setBackgroundListeningEnabled(enabled: Boolean) {
        context.babyDataStore.edit { it[Keys.BG_LISTENING] = enabled }
    }

    suspend fun setListeningTimeoutSeconds(seconds: Int) {
        context.babyDataStore.edit { it[Keys.LISTEN_TIMEOUT] = seconds.coerceIn(5, 45) }
    }

    suspend fun setSpeakerThreshold(threshold: Float) {
        context.babyDataStore.edit { it[Keys.SPEAKER_THRESHOLD] = threshold.coerceIn(0.50f, 0.92f) }
    }

    suspend fun setAntiSpoofingEnabled(enabled: Boolean) {
        context.babyDataStore.edit { it[Keys.ANTI_SPOOFING] = enabled }
    }

    suspend fun setEnforceSpeakerVerification(enabled: Boolean) {
        context.babyDataStore.edit { it[Keys.ENFORCE_VERIFICATION] = enabled }
    }

    suspend fun setOfflineModeOnly(enabled: Boolean) {
        context.babyDataStore.edit { it[Keys.OFFLINE_ONLY] = enabled }
    }

    suspend fun setTtsSpeed(speed: Float) {
        context.babyDataStore.edit { it[Keys.TTS_SPEED] = speed.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setTtsLanguageMode(mode: String) {
        context.babyDataStore.edit { it[Keys.TTS_LANG_MODE] = mode }
    }

    suspend fun setLongTermMemoryEnabled(enabled: Boolean) {
        context.babyDataStore.edit { it[Keys.MEMORY_ENABLED] = enabled }
    }

    suspend fun setRequireConfirmSensitiveActions(enabled: Boolean) {
        context.babyDataStore.edit { it[Keys.CONFIRM_SENSITIVE] = enabled }
    }
}
