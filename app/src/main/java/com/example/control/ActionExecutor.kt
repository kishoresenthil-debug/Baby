package com.example.control

import android.app.NotificationManager
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import com.example.ai.ActionType
import com.example.ai.PlannedAction
import com.example.data.ActionLogRepository
import com.example.data.MemoryRepository

data class SingleActionOutcome(
    val action: PlannedAction,
    val status: String, // "SUCCESS", "FAILED", "NEEDS_PERMISSION"
    val detail: String,
    val readOutput: String? = null
)

class ActionExecutor(
    private val context: Context,
    private val actionLogRepository: ActionLogRepository,
    private val memoryRepository: MemoryRepository
) {
    private val appPackageAliases = mapOf(
        "youtube" to "com.google.android.youtube",
        "chrome" to "com.android.chrome",
        "whatsapp" to "com.whatsapp",
        "settings" to "com.android.settings",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "spotify" to "com.spotify.music",
        "gmail" to "com.google.android.gm",
        "instagram" to "com.instagram.android",
        "telegram" to "org.telegram.messenger",
        "calculator" to "com.google.android.calculator",
        "clock" to "com.google.android.deskclock",
        "camera" to "com.android.camera2"
    )

    suspend fun executePlan(
        commandText: String,
        actions: List<PlannedAction>
    ): List<SingleActionOutcome> {
        val outcomes = mutableListOf<SingleActionOutcome>()
        for (action in actions) {
            val outcome = executeSingle(action)
            outcomes.add(outcome)
            actionLogRepository.log(
                commandText = commandText,
                actionType = action.type.name,
                target = action.target.ifBlank { action.value },
                status = outcome.status,
                detail = outcome.detail
            )
        }
        return outcomes
    }

    private suspend fun executeSingle(action: PlannedAction): SingleActionOutcome {
        return try {
            when (action.type) {
                ActionType.NONE, ActionType.EMERGENCY_STOP ->
                    SingleActionOutcome(action, "SUCCESS", "Stopped active tasks.")

                ActionType.OPEN_APP -> launchApp(action)

                ActionType.NAV_HOME -> requireAccessibility(action) { it.performHome() to "Navigated to Home screen." }
                ActionType.NAV_BACK -> requireAccessibility(action) { it.performBack() to "Navigated Back." }
                ActionType.NAV_RECENTS -> requireAccessibility(action) { it.performRecents() to "Opened Recent apps." }
                ActionType.OPEN_NOTIFICATIONS -> requireAccessibility(action) { it.performNotifications() to "Opened Notification shade." }
                ActionType.OPEN_QUICK_SETTINGS -> requireAccessibility(action) { it.performQuickSettings() to "Opened Quick Settings." }
                ActionType.SCROLL_DOWN -> requireAccessibility(action) { it.performScroll(forward = true) to "Scrolled down." }
                ActionType.SCROLL_UP -> requireAccessibility(action) { it.performScroll(forward = false) to "Scrolled up." }
                ActionType.CLICK_TEXT -> requireAccessibility(action) {
                    val ok = it.clickNodeMatching(action.target)
                    ok to if (ok) "Tapped '${action.target}'." else "Could not find clickable '${action.target}' on screen."
                }
                ActionType.TYPE_TEXT -> requireAccessibility(action) {
                    val ok = it.typeTextIntoFocusedOrEditable(action.value)
                    ok to if (ok) "Typed text into active input field." else "No active editable text field found."
                }
                ActionType.COPY_TEXT -> requireAccessibility(action) {
                    val ok = it.copyFocusedText(context)
                    ok to if (ok) "Copied focused text to clipboard." else "No text available to copy."
                }
                ActionType.PASTE_TEXT -> requireAccessibility(action) {
                    val ok = it.pasteClipboard()
                    ok to if (ok) "Pasted clipboard content." else "No editable field focused for paste."
                }

                ActionType.VOLUME_UP -> adjustVolume(action, AudioManager.ADJUST_RAISE)
                ActionType.VOLUME_DOWN -> adjustVolume(action, AudioManager.ADJUST_LOWER)
                ActionType.VOLUME_MUTE -> adjustVolume(action, AudioManager.ADJUST_MUTE)
                ActionType.RINGER_SILENT -> setRingerMode(action, AudioManager.RINGER_MODE_SILENT)
                ActionType.RINGER_VIBRATE -> setRingerMode(action, AudioManager.RINGER_MODE_VIBRATE)
                ActionType.RINGER_NORMAL -> setRingerMode(action, AudioManager.RINGER_MODE_NORMAL)

                ActionType.BRIGHTNESS_UP -> adjustBrightness(action, delta = +45)
                ActionType.BRIGHTNESS_DOWN -> adjustBrightness(action, delta = -45)

                ActionType.OPEN_SETTINGS -> openSettingsSection(action)
                ActionType.SEARCH_WEB -> searchWeb(action)
                ActionType.SEARCH_YOUTUBE -> searchYouTube(action)

                ActionType.READ_SCREEN -> readScreen(action)
                ActionType.READ_NOTIFICATIONS -> readNotifications(action)

                ActionType.SAVE_MEMORY -> {
                    val note = action.value.ifBlank { action.target }.trim()
                    if (note.isNotBlank()) {
                        memoryRepository.add("preference", note)
                        SingleActionOutcome(action, "SUCCESS", "Saved to private local memory.")
                    } else {
                        SingleActionOutcome(action, "FAILED", "Nothing to save.")
                    }
                }

                ActionType.SEND_MESSAGE -> prepareMessageDraft(action)
                ActionType.MAKE_CALL -> initiateDialer(action)
                ActionType.DELETE_ITEM, ActionType.PAYMENT -> SingleActionOutcome(
                    action,
                    "NEEDS_PERMISSION",
                    "Android blocks silent deletion or payments for safety. Please complete this directly inside the app."
                )
            }
        } catch (e: SecurityException) {
            SingleActionOutcome(action, "NEEDS_PERMISSION", "Permission required: ${e.localizedMessage}")
        } catch (e: Exception) {
            SingleActionOutcome(action, "FAILED", e.localizedMessage ?: "Action failed.")
        }
    }

    private fun launchApp(action: PlannedAction): SingleActionOutcome {
        val name = action.target.trim()
        val key = name.lowercase()
        val pm = context.packageManager

        if (key == "settings") return openSettingsSection(action.copy(target = "main"))
        if (key == "camera") {
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return SingleActionOutcome(action, "SUCCESS", "Opened Camera.")
        }

        val knownPkg = appPackageAliases[key]
        if (knownPkg != null) {
            val launch = pm.getLaunchIntentForPackage(knownPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return SingleActionOutcome(action, "SUCCESS", "Launched $name.")
            }
        }

        // Dynamic lookup among launcher apps
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = pm.queryIntentActivities(mainIntent, 0)
        val matched = installed.firstOrNull { info ->
            info.loadLabel(pm).toString().lowercase().contains(key)
        }
        if (matched != null) {
            val pkg = matched.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return SingleActionOutcome(action, "SUCCESS", "Launched ${matched.loadLabel(pm)}.")
            }
        }

        return SingleActionOutcome(action, "FAILED", "App '$name' is not installed or hidden on this device.")
    }

    private fun requireAccessibility(
        action: PlannedAction,
        block: (BabyAccessibilityService) -> Pair<Boolean, String>
    ): SingleActionOutcome {
        val svc = BabyAccessibilityService.get()
            ?: return SingleActionOutcome(
                action,
                "NEEDS_PERMISSION",
                "Enable BABY Phone Control in Android Accessibility Settings to perform this action."
            )
        val (ok, detail) = block(svc)
        return SingleActionOutcome(action, if (ok) "SUCCESS" else "FAILED", detail)
    }

    private fun adjustVolume(action: PlannedAction, direction: Int): SingleActionOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val before = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val after = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return SingleActionOutcome(
            action,
            "SUCCESS",
            "Media volume changed ($before -> $after)."
        )
    }

    private fun setRingerMode(action: PlannedAction, mode: Int): SingleActionOutcome {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mode == AudioManager.RINGER_MODE_SILENT && !nm.isNotificationPolicyAccessGranted) {
            return SingleActionOutcome(
                action,
                "NEEDS_PERMISSION",
                "Grant Do Not Disturb access in Permissions to switch phone to silent mode."
            )
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.ringerMode = mode
        val verified = am.ringerMode == mode
        val label = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Normal"
        }
        return SingleActionOutcome(
            action,
            if (verified) "SUCCESS" else "FAILED",
            if (verified) "Ringer mode verified: $label." else "System declined ringer mode change."
        )
    }

    private fun adjustBrightness(action: PlannedAction, delta: Int): SingleActionOutcome {
        if (!Settings.System.canWrite(context)) {
            return SingleActionOutcome(
                action,
                "NEEDS_PERMISSION",
                "Allow 'Modify system settings' in Permissions to adjust screen brightness."
            )
        }
        val resolver = context.contentResolver
        Settings.System.putInt(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        val current = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val next = (current + delta).coerceIn(10, 255)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, next)
        val verified = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, current)
        val pct = (verified * 100) / 255
        return SingleActionOutcome(action, "SUCCESS", "Brightness verified at $pct%.")
    }

    private fun openSettingsSection(action: PlannedAction): SingleActionOutcome {
        val intentAction = when (action.target.lowercase()) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        context.startActivity(Intent(intentAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return SingleActionOutcome(action, "SUCCESS", "Opened ${action.target.ifBlank { "Settings" }}.")
    }

    private fun searchWeb(action: PlannedAction): SingleActionOutcome {
        val q = action.value.ifBlank { action.target }.trim()
        val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, q)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return SingleActionOutcome(action, "SUCCESS", "Opened web search for '$q'.")
    }

    private fun searchYouTube(action: PlannedAction): SingleActionOutcome {
        val q = action.value.ifBlank { action.target }.trim()
        val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return SingleActionOutcome(action, "SUCCESS", "Opened YouTube search for '$q'.")
    }

    private fun readScreen(action: PlannedAction): SingleActionOutcome {
        val svc = BabyAccessibilityService.get()
            ?: return SingleActionOutcome(
                action,
                "NEEDS_PERMISSION",
                "Enable BABY Phone Control in Accessibility Settings to read what's on screen."
            )
        val snap = svc.captureScreenSnapshot()
            ?: return SingleActionOutcome(action, "FAILED", "Could not read the active screen window.")
        val summary = snap.toCompactPromptText(maxItems = 30)
        return SingleActionOutcome(
            action,
            "SUCCESS",
            "Captured ${snap.nodes.size} UI elements from ${snap.packageName}.",
            readOutput = summary
        )
    }

    private fun readNotifications(action: PlannedAction): SingleActionOutcome {
        if (!PermissionChecker.isNotificationListenerEnabled(context)) {
            return SingleActionOutcome(
                action,
                "NEEDS_PERMISSION",
                "Enable BABY Notification Reader in Permissions to inspect notifications."
            )
        }
        val items = BabyNotificationListenerService.getActiveSummaries(limit = 6)
        val text = if (items.isEmpty()) {
            "No active notifications right now."
        } else {
            items.joinToString("\n") { "• ${it.title}: ${it.text}" }
        }
        return SingleActionOutcome(action, "SUCCESS", "Read ${items.size} notifications.", readOutput = text)
    }

    private fun prepareMessageDraft(action: PlannedAction): SingleActionOutcome {
        val message = action.value.trim()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, "Send message to ${action.target}")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return SingleActionOutcome(
            action,
            "SUCCESS",
            "Opened message composer with your confirmed draft. Tap Send in the app."
        )
    }

    private fun initiateDialer(action: PlannedAction): SingleActionOutcome {
        val rawTarget = action.target.filter { it.isDigit() || it == '+' }
        val intent = if (rawTarget.isNotBlank()) {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$rawTarget"))
        } else {
            Intent(Intent.ACTION_DIAL)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return SingleActionOutcome(
            action,
            "SUCCESS",
            "Opened Phone dialer with your confirmed request. Tap Call to place the call."
        )
    }
}
