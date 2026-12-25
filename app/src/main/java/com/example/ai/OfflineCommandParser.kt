package com.example.ai

/**
 * Deterministic local parser for basic Android control commands in Tamil, English,
 * and Tanglish when offline mode is enabled or the network is unavailable.
 */
object OfflineCommandParser {
    private val TAMIL_REGEX = Regex("[\\u0B80-\\u0BFF]")
    private val TANGLISH_HINTS = listOf(
        "pannu", "podu", "po", "sollu", "enna", "irukku", "enakku", "indha",
        "konjam", "seri", "ippo", "kudu", "eduthu", "niruthu", "va", "open pannu"
    )

    fun detectLanguage(input: String): DetectedLanguage {
        val hasTamil = TAMIL_REGEX.containsMatchIn(input)
        val hasLatin = input.any { it in 'a'..'z' || it in 'A'..'Z' }
        val lower = input.lowercase()
        val hasTanglish = TANGLISH_HINTS.any { it in lower }
        return when {
            hasTamil && hasLatin -> DetectedLanguage.MIXED
            hasTamil -> DetectedLanguage.TAMIL
            hasTanglish -> DetectedLanguage.TANGLISH
            else -> DetectedLanguage.ENGLISH
        }
    }

    fun isEmergencyStop(input: String): Boolean {
        val lower = input.lowercase().trim()
        return lower == "baby stop" ||
            lower == "stop baby" ||
            lower.contains("baby stop") ||
            lower.contains("நிறுத்து") ||
            lower == "stop" ||
            lower == "niruthu"
    }

    fun parse(input: String): AssistantPlan {
        val lower = input.lowercase().trim()
        val lang = detectLanguage(input)

        if (isEmergencyStop(input)) {
            return AssistantPlan(
                detectedLanguage = lang,
                correctedInput = input,
                replyText = localized(lang, "சரி, நிறுத்திட்டேன்.", "Okay, stopped everything.", "Seri, ellam stop pannitten."),
                actions = listOf(PlannedAction(ActionType.EMERGENCY_STOP, description = "Emergency stop")),
                requiresConfirmation = false,
                executionMode = "OFFLINE"
            )
        }

        // Silent / vibrate / sound mode
        if (lower.contains("silent") || lower.contains("சைலன்ட்") || lower.contains("mute")) {
            return single(lang, input, ActionType.RINGER_SILENT, "", "",
                localized(lang, "போனை சைலன்ட் மோடில் போடுறேன்.", "Putting your phone in silent mode.", "Seri, phone ah silent la poduren."))
        }
        if (lower.contains("vibrate") || lower.contains("வைப்ரேட்")) {
            return single(lang, input, ActionType.RINGER_VIBRATE, "", "",
                localized(lang, "வைப்ரேட் மோட் ஆன் பண்றேன்.", "Switching to vibrate mode.", "Seri, vibrate mode la poduren."))
        }
        if (lower.contains("volume up") || lower.contains("sound increase") || lower.contains("volume jasthi") || lower.contains("வால்யூம் அதிக")) {
            return single(lang, input, ActionType.VOLUME_UP, "", "",
                localized(lang, "வால்யூம் கூட்டுறேன்.", "Increasing volume.", "Volume increase panren."))
        }
        if (lower.contains("volume down") || lower.contains("sound decrease") || lower.contains("volume kammi") || lower.contains("வால்யூம் குறை")) {
            return single(lang, input, ActionType.VOLUME_DOWN, "", "",
                localized(lang, "வால்யூம் குறைக்கிறேன்.", "Lowering volume.", "Volume decrease panren."))
        }

        // Brightness
        if (lower.contains("brightness") && (lower.contains("up") || lower.contains("increase") || lower.contains("high") || lower.contains("jasthi") || lower.contains("அதிக"))) {
            return single(lang, input, ActionType.BRIGHTNESS_UP, "", "",
                localized(lang, "பிரைட்னஸ் கூட்டுறேன்.", "Increasing brightness.", "Brightness increase panren."))
        }
        if (lower.contains("brightness") && (lower.contains("down") || lower.contains("decrease") || lower.contains("low") || lower.contains("kammi") || lower.contains("குறை"))) {
            return single(lang, input, ActionType.BRIGHTNESS_DOWN, "", "",
                localized(lang, "பிரைட்னஸ் குறைக்கிறேன்.", "Lowering brightness.", "Brightness decrease panren."))
        }

        // Navigation & scrolling
        if (lower.contains("scroll down") || lower.contains("keela scroll") || lower.contains("கீழே")) {
            return single(lang, input, ActionType.SCROLL_DOWN, "", "",
                localized(lang, "கீழே ஸ்க்ரோல் பண்றேன்.", "Scrolling down.", "Keela scroll panren."))
        }
        if (lower.contains("scroll up") || lower.contains("mela scroll") || lower.contains("மேலே")) {
            return single(lang, input, ActionType.SCROLL_UP, "", "",
                localized(lang, "மேலே ஸ்க்ரோல் பண்றேன்.", "Scrolling up.", "Mela scroll panren."))
        }
        if (lower.contains("go home") || lower.contains("home screen") || lower == "home" || lower.contains("ஹோம்")) {
            return single(lang, input, ActionType.NAV_HOME, "", "",
                localized(lang, "ஹோம் ஸ்க்ரீனுக்குப் போறேன்.", "Going to home screen.", "Home screen ku poren."))
        }
        if (lower.contains("go back") || lower == "back" || lower.contains("pinnaadi") || lower.contains("பின்னாடி")) {
            return single(lang, input, ActionType.NAV_BACK, "", "",
                localized(lang, "பின்னாடி போறேன்.", "Going back.", "Back poren."))
        }

        // Screen reading
        if (lower.contains("screen la enna") || lower.contains("what is on") || lower.contains("read screen") || lower.contains("திரையில்")) {
            return single(lang, input, ActionType.READ_SCREEN, "", "",
                localized(lang, "ஸ்க்ரீனில் உள்ளதைப் படிக்கிறேன்.", "Reading what's on your screen.", "Screen la enna irukku nu paakuren."))
        }

        // Settings shortcuts
        if (lower.contains("settings") || lower.contains("செட்டிங்ஸ்")) {
            val section = when {
                lower.contains("wifi") || lower.contains("wi-fi") -> "wifi"
                lower.contains("bluetooth") -> "bluetooth"
                lower.contains("display") -> "display"
                lower.contains("battery") -> "battery"
                lower.contains("sound") -> "sound"
                lower.contains("accessibility") -> "accessibility"
                else -> "main"
            }
            return single(lang, input, ActionType.OPEN_SETTINGS, section, "",
                localized(lang, "செட்டிங்ஸ் ஓப்பன் பண்றேன்.", "Opening Settings.", "Seri, Settings open panren."))
        }

        // App launching
        val appTargets = listOf(
            "youtube" to "YouTube",
            "யூடியூப்" to "YouTube",
            "chrome" to "Chrome",
            "க்ரோம்" to "Chrome",
            "whatsapp" to "WhatsApp",
            "வாட்ஸ்அப்" to "WhatsApp",
            "maps" to "Maps",
            "spotify" to "Spotify",
            "gmail" to "Gmail",
            "instagram" to "Instagram",
            "telegram" to "Telegram",
            "camera" to "Camera",
            "calculator" to "Calculator",
            "clock" to "Clock"
        )
        for ((keyword, appName) in appTargets) {
            if (lower.contains(keyword)) {
                return single(lang, input, ActionType.OPEN_APP, appName, "",
                    localized(lang, "$appName ஓப்பன் பண்றேன்.", "Opening $appName.", "Seri, $appName open panren."))
            }
        }

        return AssistantPlan(
            detectedLanguage = lang,
            correctedInput = input,
            replyText = localized(
                lang,
                "நான் இப்போது ஆஃப்லைன் மோடில் இருக்கிறேன். ஆப் ஓப்பன், வால்யூம், சைலன்ட், பிரைட்னஸ், ஸ்க்ரோல் போன்ற அடிப்படை கட்டளைகள் வேலை செய்யும்.",
                "I'm in Offline Mode right now. Basic commands like open app, volume, silent, brightness, scroll, home, and back work locally.",
                "Naan ippo offline mode la irukken. Open app, volume, silent, brightness, scroll, home, back ellam local ah work aagum. Complex queries ku online venum."
            ),
            actions = emptyList(),
            requiresConfirmation = false,
            executionMode = "OFFLINE"
        )
    }

    private fun single(
        lang: DetectedLanguage,
        input: String,
        type: ActionType,
        target: String,
        value: String,
        reply: String
    ) = AssistantPlan(
        detectedLanguage = lang,
        correctedInput = input,
        replyText = reply,
        actions = listOf(PlannedAction(type = type, target = target, value = value, description = "${type.name} $target".trim())),
        requiresConfirmation = type.isSensitive,
        executionMode = "OFFLINE"
    )

    private fun localized(lang: DetectedLanguage, tamil: String, english: String, tanglish: String): String =
        when (lang) {
            DetectedLanguage.TAMIL -> tamil
            DetectedLanguage.TANGLISH, DetectedLanguage.MIXED -> tanglish
            DetectedLanguage.ENGLISH -> english
        }
}
