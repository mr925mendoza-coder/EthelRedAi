package com.aztlan.antigravity.data.dolls

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build

/**
 * The dolls' addresses (EthelRedAi v41): which process a component
 * lives in — the Russian-nesting-doll map. The phone is the outer
 * doll (the OS sandbox every app already gets); the app is the
 * next doll; inside it, each native-crash-risk agent gets its own
 * little doll (an Android process of its own), so a death stays
 * inside the doll it happened in and the flight process never
 * feels it.
 *
 * The AndroidManifest is the carrier of this map (android:process
 * on each service); [PROCESS_MAP] is its in-code mirror, pinned
 * against the manifest by a bench test so the two cannot drift.
 *
 *   main   — flight-critical only: UI, the Light/apply path (the
 *            one dispatch door), the bridge endpoint, FollowMe,
 *            the twin's live state, and the vision crew (see the
 *            v41 sheet for why vision stays in main in this build).
 *   brain  — BOTH brains' generation (v42): the ELM local brains
 *            (LiteRT-LM dispatcher + MediaPipe talker) AND EGM's
 *            Gemini generation. The mode picks the generator inside
 *            the doll; parsing, routing, gating and execution stay
 *            in main for both. A native crash, a network hang, or a
 *            malformed reply dies in the doll, never in flight.
 *   shadow — the Shadow's Tepeu body: the geometry engine, the
 *            library stack, the environment builder.
 */
object DollProcess {

    const val MAIN = "main"
    const val BRAIN = "brain"
    const val SHADOW = "shadow"

    /** Android process suffix for a role ("" for main). */
    fun suffixFor(role: String): String = when (role) {
        BRAIN -> ":brain"
        SHADOW -> ":shadow"
        else -> ""
    }

    /** This process's role: MAIN, BRAIN or SHADOW. */
    fun role(context: Context): String {
        val raw = rawName(context)
        return when {
            raw.endsWith(suffixFor(BRAIN)) -> BRAIN
            raw.endsWith(suffixFor(SHADOW)) -> SHADOW
            else -> MAIN
        }
    }

    /** The full process name ("com.…v41", "com.…v41:brain", …). */
    fun rawName(context: Context): String {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return Application.getProcessName()
            } catch (_: Throwable) {
                // Fall through to the ActivityManager read.
            }
        }
        return try {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val pid = android.os.Process.myPid()
            manager?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
                ?: context.packageName
        } catch (_: Throwable) {
            context.packageName
        }
    }

    /**
     * The process map: component class name → the process role it
     * runs in. Mirrors the manifest exactly (the bench test reads
     * the manifest and compares).
     */
    val PROCESS_MAP: Map<String, String> = linkedMapOf(
        "com.aztlan.antigravity.ui.dashboard.MasterDashboardActivity" to MAIN,
        "com.aztlan.antigravity.ui.pilot.PilotActivity" to MAIN,
        "com.aztlan.antigravity.services.DroneFlightService" to MAIN,
        "com.aztlan.antigravity.services.BrainService" to BRAIN,
        "com.aztlan.antigravity.services.ShadowService" to SHADOW,
        // The vision crew (Ai Super Vision) stays in main in v41 —
        // its sightings feed the twin tick and FollowMe
        // synchronously, and CameraX binds to the dashboard's
        // lifecycle. Stated in the v41 sheet, not hidden.
        "com.aztlan.antigravity.agentvision.app.MainActivity" to MAIN,
        "com.aztlan.antigravity.agentvision.app.FloatingBubbleService" to MAIN,
        "com.aztlan.antigravity.agentvision.app.VoiceListeningService" to MAIN,
        "com.aztlan.antigravity.agentvision.screen.ScreenCaptureService" to MAIN,
        "com.aztlan.antigravity.agentvision.interaction.AgentAccessibilityService" to MAIN
    )
}
