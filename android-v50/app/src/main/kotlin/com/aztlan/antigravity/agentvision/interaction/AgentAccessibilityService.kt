package com.aztlan.antigravity.agentvision.interaction

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aztlan.antigravity.agentvision.app.AgentRuntime
import com.aztlan.antigravity.agentvision.core.CaptureBus

/** Original implementation (no code taken from GPL projects). Off until enabled by the user in system settings. */
class AgentAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: AgentAccessibilityService? = null
    }

    private var lastContextSentAt = 0L

    override fun onServiceConnected() {
        instance = this
        CaptureBus.interactionConnected.value = true
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        CaptureBus.interactionConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!AgentRuntime.interactionEnabled.value) return
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event?.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastContextSentAt < 1500L) return
        lastContextSentAt = now
        val packageName = event.packageName?.toString().orEmpty()
        // Our own dashboard is not "what is going on" on the phone; keep the last real app's context instead.
        if (packageName == applicationContext.packageName) return
        // Password values are filtered by readScreen; sending UI text requires explicit
        // Accessibility and "Let agent act" authorization from the user.
        val visibleNodes = readScreen(max = 80).take(6000)
        AgentRuntime.sendAccessibilityContext("Visible UI changed in $packageName:\n$visibleNodes")
    }
    override fun onInterrupt() {}

    /** Compact list of visible, labelled or actionable nodes. Password fields are never read. */
    fun readScreen(max: Int = 150): String {
        val root = rootInActiveWindow ?: return "(no active window)"
        val sb = StringBuilder()
        var n = 0
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (n >= max || depth > 40) return
            if (node.isVisibleToUser) {
                val label = if (node.isPassword) "(password field)" else
                    (node.text ?: node.contentDescription)?.toString()?.replace('\n', ' ')?.take(80).orEmpty()
                if (label.isNotEmpty() || node.isClickable || node.isEditable) {
                    val r = Rect().also { node.getBoundsInScreen(it) }
                    val kind = if (node.isClickable) "click" else if (node.isEditable) "edit" else "text"
                    sb.append(n).append(" | ").append(label).append(" | ").append(kind)
                        .append(" | ").append(r.centerX()).append(',').append(r.centerY()).append('\n')
                    n++
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        return sb.toString().ifEmpty { "(empty)" }
    }

    fun tap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 80)).build()
        return dispatchGesture(g, null, null)
    }

    fun clickText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var node: AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByText(text).firstOrNull()
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    fun typeText(text: String): Boolean {
        val node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun back(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
}
