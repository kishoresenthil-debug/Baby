package com.example

import android.content.Context
import com.example.ai.GeminiBrain
import com.example.control.ActionExecutor
import com.example.control.ScreenCaptureManager
import com.example.data.ActionLogRepository
import com.example.data.BabyDatabase
import com.example.data.ConversationRepository
import com.example.data.MemoryRepository
import com.example.data.PreferencesStore
import com.example.data.VoiceProfileRepository
import com.example.voice.SpeakerVerificationEngine
import com.example.voice.SpeechVoiceEngine

class BabyAppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = BabyDatabase.getInstance(appContext)

    val preferencesStore = PreferencesStore(appContext)
    val conversationRepository = ConversationRepository(database.conversationDao())
    val memoryRepository = MemoryRepository(database.memoryDao())
    val voiceProfileRepository = VoiceProfileRepository(database.voiceSampleDao())
    val actionLogRepository = ActionLogRepository(database.actionLogDao())

    val speakerVerificationEngine = SpeakerVerificationEngine(appContext, voiceProfileRepository)
    val speechVoiceEngine = SpeechVoiceEngine(appContext)
    val geminiBrain = GeminiBrain()
    val actionExecutor = ActionExecutor(appContext, actionLogRepository, memoryRepository)
    val screenCaptureManager = ScreenCaptureManager(appContext)
}
