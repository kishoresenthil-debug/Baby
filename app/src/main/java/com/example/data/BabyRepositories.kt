package com.example.data

import kotlinx.coroutines.flow.Flow

class ConversationRepository(private val dao: ConversationDao) {
    val messages: Flow<List<ConversationMessageEntity>> = dao.observeAll()

    suspend fun getRecentContext(sessionId: String, limit: Int = 12): List<ConversationMessageEntity> =
        dao.getRecentForSession(sessionId, limit).reversed()

    suspend fun addMessage(message: ConversationMessageEntity): Long = dao.insert(message)

    suspend fun clearAll() = dao.clearAll()
}

class MemoryRepository(private val dao: MemoryDao) {
    val entries: Flow<List<MemoryEntryEntity>> = dao.observeAll()

    suspend fun getEnabledMemories(): List<MemoryEntryEntity> = dao.getEnabledMemories()

    suspend fun add(category: String, content: String): Long =
        dao.insert(MemoryEntryEntity(category = category, content = content.trim()))

    suspend fun toggle(entry: MemoryEntryEntity) =
        dao.update(entry.copy(isEnabled = !entry.isEnabled))

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}

class VoiceProfileRepository(private val dao: VoiceSampleDao) {
    val samples: Flow<List<VoiceSampleEntity>> = dao.observeAll()

    suspend fun getAll(): List<VoiceSampleEntity> = dao.getAll()

    suspend fun add(sample: VoiceSampleEntity): Long = dao.insert(sample)

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}

class ActionLogRepository(private val dao: ActionLogDao) {
    val logs: Flow<List<ActionLogEntity>> = dao.observeRecent()

    suspend fun log(
        commandText: String,
        actionType: String,
        target: String,
        status: String,
        detail: String
    ) {
        dao.insert(
            ActionLogEntity(
                commandText = commandText,
                actionType = actionType,
                target = target,
                status = status,
                detail = detail
            )
        )
    }

    suspend fun clearAll() = dao.clearAll()
}
