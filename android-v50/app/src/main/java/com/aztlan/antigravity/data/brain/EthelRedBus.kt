package com.aztlan.antigravity.data.brain

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ONE EthelRed. The dashboard owns the only brain (Gemini 3.5 Flash Lite, the one key saved under AGENT).
 * Everything else (the Ai Super Vision screen, the floating bubble, continuous voice) is her eyes and ears:
 * it hands what the pilot said to this bus, and the dashboard answers and speaks. No second agent, no second key.
 */
object EthelRedBus {
    /** Words for EthelRed, from anywhere in the app. The dashboard collects these and runs them like typed commands. */
    val inbox = MutableSharedFlow<String>(extraBufferCapacity = 16)

    private val _lastLine = MutableStateFlow("")
    /** Her newest status/reply line, mirrored from the dashboard so the Vision screen can show it. */
    val lastLine: StateFlow<String> = _lastLine.asStateFlow()

    fun publishLine(text: String) { _lastLine.value = text }

    // Read-only screen context (accessibility text of whatever app is on screen). Context for her answers; it never taps or types.
    @Volatile private var screenText: String = ""
    @Volatile private var screenAt: Long = 0L

    fun noteScreen(text: String) { screenText = text; screenAt = System.currentTimeMillis() }

    /** What was on the phone screen in the last two minutes, or null. Never older than that: stale context is worse than none. */
    fun screenContext(maxAgeMs: Long = 120_000L): String? =
        if (screenText.isNotBlank() && System.currentTimeMillis() - screenAt <= maxAgeMs) screenText else null

    /** False when the dashboard is not running (nobody is listening), so the caller can say so. */
    fun say(text: String): Boolean {
        if (inbox.subscriptionCount.value <= 0) return false
        return inbox.tryEmit(text)
    }
}
