package com.example.ai

enum class DetectedLanguage(val badge: String) {
    TAMIL("TA"),
    ENGLISH("EN"),
    TANGLISH("TANGLISH"),
    MIXED("MIXED");

    companion object {
        fun fromRaw(raw: String?): DetectedLanguage = when (raw?.trim()?.uppercase()) {
            "TAMIL", "TA" -> TAMIL
            "TANGLISH" -> TANGLISH
            "MIXED", "TA-EN" -> MIXED
            else -> ENGLISH
        }
    }
}

enum class ActionType {
    NONE,
    OPEN_APP,
    NAV_HOME,
    NAV_BACK,
    NAV_RECENTS,
    OPEN_NOTIFICATIONS,
    OPEN_QUICK_SETTINGS,
    SCROLL_DOWN,
    SCROLL_UP,
    CLICK_TEXT,
    TYPE_TEXT,
    COPY_TEXT,
    PASTE_TEXT,
    VOLUME_UP,
    VOLUME_DOWN,
    VOLUME_MUTE,
    RINGER_SILENT,
    RINGER_VIBRATE,
    RINGER_NORMAL,
    BRIGHTNESS_UP,
    BRIGHTNESS_DOWN,
    OPEN_SETTINGS,
    SEARCH_WEB,
    SEARCH_YOUTUBE,
    READ_SCREEN,
    READ_NOTIFICATIONS,
    SEND_MESSAGE,
    MAKE_CALL,
    DELETE_ITEM,
    PAYMENT,
    SAVE_MEMORY,
    EMERGENCY_STOP;

    val isSensitive: Boolean
        get() = this == SEND_MESSAGE || this == MAKE_CALL || this == DELETE_ITEM || this == PAYMENT

    companion object {
        fun fromRaw(raw: String?): ActionType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

data class PlannedAction(
    val type: ActionType,
    val target: String = "",
    val value: String = "",
    val description: String = ""
)

data class AssistantPlan(
    val detectedLanguage: DetectedLanguage,
    val correctedInput: String,
    val replyText: String,
    val actions: List<PlannedAction>,
    val requiresConfirmation: Boolean,
    val confirmationPrompt: String? = null,
    val suggestedMemory: String? = null,
    val executionMode: String = "ONLINE" // "ONLINE" or "OFFLINE"
)
