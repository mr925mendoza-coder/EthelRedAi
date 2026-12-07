package com.aztlan.antigravity.data.bridge

/**
 * EthelRedAi 0.1.34 — the built-in word parser (ported from Bee's
 * BridgeBrain; routes through GeminiBrain.execute so the words fly
 * the same road the brain does — over Bluetooth when linked out, the
 * local agent door when not).
 *
 * This is the OFFLINE fallback: no key, no internet, still a ladder.
 * It understands a handful of flight phrases and nothing else. It
 * refuses what it doesn't understand instead of guessing.
 */
object BridgeWords {

    fun hear(text: String): String {
        val t = text.lowercase()
        fun act(cmd: String) = GeminiBrain.execute(GeminiBrain.Parsed(say = "", cmd = cmd))
        fun pulse(lr: Int, fb: Int, ud: Int, yaw: Int, ms: Long = 1500) =
            GeminiBrain.execute(GeminiBrain.Parsed(say = "", lr = lr, fb = fb, ud = ud, yaw = yaw, ms = ms))
        return when {
            "emergency" in t || "kill it" in t -> act("emergency")
            // Return BEFORE takeoff/back: "return to launch" contains
            // "launch", and "come back" contains "back" (a stick pulse).
            "return" in t || "come home" in t || "come back" in t || "rtl" in t -> act("rtl")
            // Word boundaries on purpose: "arm" must not fire inside
            // "alarm" / "warm" / "farm".
            Regex("""\b(arm|unlock)\b""").containsMatchIn(t) -> act("arm")
            "take off" in t || "takeoff" in t || "launch" in t -> act("takeoff")
            "land" in t -> act("land")
            "hover" in t || "hold" in t || "stop" in t || "stay" in t -> act("hover")
            "calibrat" in t -> act("calibrate")
            "forward" in t -> pulse(0, 30, 0, 0)
            "back" in t -> pulse(0, -30, 0, 0)
            "left" in t -> pulse(-30, 0, 0, 0)
            "right" in t -> pulse(30, 0, 0, 0)
            " up" in t || t.startsWith("up") || "climb" in t -> pulse(0, 0, 30, 0)
            "down" in t || "descend" in t -> pulse(0, 0, -30, 0)
            "turn" in t || "spin" in t || "rotate" in t -> pulse(0, 0, 0, 40, 1200)
            "follow" in t ->
                "follow me lives on the flight phone's eyes, not on the ladder — say it there"
            else -> "I heard you, but I only fly plain words: arm, take off, land, return, hover, forward, back, left, right, up, down, turn, calibrate, emergency"
        }
    }
}
