package com.example.control

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScreenNodeSummary(
    val text: String,
    val contentDescription: String,
    val className: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean
) {
    val label: String
        get() = text.ifBlank { contentDescription }.trim()
}

data class ScreenSnapshot(
    val packageName: String,
    val nodes: List<ScreenNodeSummary>,
    val capturedAt: Long = System.currentTimeMillis()
) {
    fun toCompactPromptText(maxItems: Int = 60): String = buildString {
        appendLine("Foreground app: $packageName")
        nodes.filter { it.label.isNotBlank() || it.isEditable }
            .take(maxItems)
            .forEachIndexed { idx, node ->
                val flags = buildList {
                    if (node.isClickable) add("clickable")
                    if (node.isEditable) add("input")
                    if (node.isScrollable) add("scrollable")
                }.joinToString(",")
                val suffix = if (flags.isNotEmpty()) " [$flags]" else ""
                appendLine("${idx + 1}. ${node.label.ifBlank { "(empty input)" }}$suffix")
            }
    }
}

class BabyAccessibilityService : AccessibilityService() {
    companion object {
        private const val TAG = "BabyAccessibility"
        private var instance: BabyAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        fun get(): BabyAccessibilityService? = instance
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.d(TAG, "BABY AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            _activePackage.value = pkg
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "BABY AccessibilityService interrupted")
    }

    override fun onDestroy() {
        instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun performNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun performQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun performScroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val scrollable = findNode(root) { it.isScrollable }
        val result = scrollable?.performAction(action) ?: false
        return result
    }

    fun clickNodeMatching(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return false
        val matches = root.findAccessibilityNodeInfosByText(query)
        val candidate = matches?.firstOrNull { node ->
            node.isClickable || node.parent?.isClickable == true
        } ?: findNode(root) { node ->
            val label = (node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()).lowercase()
            label.contains(needle) && (node.isClickable || node.parent?.isClickable == true)
        } ?: return false

        return if (candidate.isClickable) {
            candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } else {
            candidate.parent?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        }
    }

    fun typeTextIntoFocusedOrEditable(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findNode(root) { it.isEditable }
            ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun pasteClipboard(): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findNode(root) { it.isEditable }
            ?: return false
        return target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    fun copyFocusedText(context: Context): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val copied = target.performAction(AccessibilityNodeInfo.ACTION_COPY)
        if (!copied) {
            val txt = target.text?.toString()
            if (!txt.isNullOrBlank()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("BABY", txt))
                return true
            }
        }
        return copied
    }

    fun captureScreenSnapshot(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty().ifBlank { _activePackage.value }
        val results = mutableListOf<ScreenNodeSummary>()
        traverse(root, results, depth = 0)
        return ScreenSnapshot(packageName = pkg, nodes = results)
    }

    private fun traverse(
        node: AccessibilityNodeInfo?,
        out: MutableList<ScreenNodeSummary>,
        depth: Int
    ) {
        if (node == null || depth > 24 || out.size >= 140) return
        val txt = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (txt.isNotBlank() || desc.isNotBlank() || node.isEditable || node.isClickable) {
            out.add(
                ScreenNodeSummary(
                    text = txt,
                    contentDescription = desc,
                    className = node.className?.toString()?.substringAfterLast('.') ?: "View",
                    isClickable = node.isClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable
                )
            )
        }
        for (i in 0 until node.childCount) {
            traverse(node.getChild(i), out, depth + 1)
        }
    }

    private fun findNode(
        node: AccessibilityNodeInfo?,
        depth: Int = 0,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (node == null || depth > 24) return null
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val found = findNode(node.getChild(i), depth + 1, predicate)
            if (found != null) return found
        }
        return null
    }
}
