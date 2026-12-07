package com.aztlan.antigravity.data.gemini

import com.aztlan.antigravity.data.mavlink.DroneTelemetryManager
import com.aztlan.antigravity.data.tello.TelloPilotManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class FlightAction {
    TAKEOFF,
    RTL,
    LAND,
    /** Fleet 0.1.20: unlock the motors without lifting off (Tello command mode / LH-X unlock). */
    ARM,
    /** Fleet audit: the AI can hit the red button herself (same path as EMERGENCY on screen). */
    EMERGENCY
}

/**
 * Intent bridge — the Read Me's design, kept faithful: scan the model's
 * reply text for flight keywords and fire the matching MAVLink command.
 *
 * Behavior note the commander should know cold: this is a plain keyword
 * match on raw reply text. If a reply merely *mentions* "land" (even in a
 * sentence like "do not land yet"), the LAND command fires. That is how
 * the Read Me wrote it — this file does not soften the design, it makes
 * it compile and run: the Read Me's version called suspend functions
 * (triggerTakeoff & friends) from inside a click listener chain; here
 * everything runs inside the provided [coroutineScope], as its own
 * signature intended.
 */
object GeminiIntentParser {

    private val negation = Regex("""\b(don't|dont|do not|never|cannot|can't|cant|unable|won't|not|no)\b""")

    /**
     * Flight intent from what the PILOT said. This is the source of truth for AI flight actions: the
     * model's reply is prose and can say "I can't take off" even though the app can, so it must not
     * decide whether a command exists. Negated commands ("don't land") are ignored.
     */
    fun parseUserCommand(text: String): FlightAction? {
        val t = text.lowercase()
        if (negation.containsMatchIn(t)) return null
        return when {
            // Bare "emergency" only counts when it is the whole utterance: the word alone in a sentence must not cut the motors in the air.
            Regex("""\b(emergency stop|kill (the )?(motors|props|propellers|engines)|cut (the )?(motors|power|props))\b|^\W*emergency\W*$""").containsMatchIn(t) -> FlightAction.EMERGENCY
            Regex("""\b(take ?off|launch|lift ?off|get airborne|fly up)\b""").containsMatchIn(t) -> FlightAction.TAKEOFF
            Regex("""\b(rtl|return to (launch|home)|come (back|home)|go home)\b""").containsMatchIn(t) -> FlightAction.RTL
            Regex("""\b(land|touch ?down)\b""").containsMatchIn(t) -> FlightAction.LAND
            Regex("""\b(arm|unlock)( (the )?(drone|motors|props|propellers))?\b""").containsMatchIn(t) -> FlightAction.ARM
            else -> null
        }
    }

    /** Fallback: scan the model's reply. Refusals and negations never count as a proposal. */
    fun parseAction(response: String): FlightAction? {
        val lowerText = response.lowercase()
        if (negation.containsMatchIn(lowerText)) return null
        return when {
            lowerText.contains("takeoff") || lowerText.contains("take off") -> FlightAction.TAKEOFF
            lowerText.contains("return to launch") || lowerText.contains("rtl") || lowerText.contains("come home") -> FlightAction.RTL
            lowerText.contains("land") -> FlightAction.LAND
            else -> null
        }
    }

    /** Returns a human-readable result so the dashboard shows what really happened. */
    suspend fun executeConfirmedAction(
        action: FlightAction,
        telemetryManager: DroneTelemetryManager,
        telloPilot: TelloPilotManager? = null,
        kyPilot: com.aztlan.antigravity.data.kyufo.KyUfoPilotManager? = null,
        wifiUavPilot: com.aztlan.antigravity.data.wifiuav.WifiUavPilotManager? = null
    ): String {
        // The AI panel is shared by both vehicle links. When the pilot has
        // explicitly connected the Tello from CONTROLLER, send confirmed AI
        // actions through that same Tello link instead of silently sending
        // them to the separate MAVLink/USB radio path.
        if (telloPilot?.state?.value?.connected == true) {
            val ok = when (action) {
                FlightAction.TAKEOFF -> {
                    val armed = telloPilot.state.value.armed || telloPilot.arm()
                    armed && telloPilot.takeoff()
                }
                FlightAction.LAND, FlightAction.RTL -> telloPilot.land()
                FlightAction.ARM -> telloPilot.state.value.armed || telloPilot.arm()
                // v42: the intent door is Mar's explicit emergency words — the true motor kill lives here, and ONLY here.
                FlightAction.EMERGENCY -> { telloPilot.motorKill(); true }
            }
            return if (ok) "Tello ${action.name.lowercase()} accepted."
            else "Tello refused ${action.name.lowercase()}: ${telloPilot.state.value.statusMessage}"
        }
        if (kyPilot?.state?.value?.connected == true) {
            if (action == FlightAction.ARM) return "KY UFO has no separate arm step. TAKEOFF sends the takeoff command; watch the drone."
            when (action) {
                FlightAction.TAKEOFF -> kyPilot.takeoff()
                FlightAction.LAND, FlightAction.RTL -> kyPilot.land()
                FlightAction.ARM -> {}
                FlightAction.EMERGENCY -> kyPilot.motorKill()
            }
            return "KY UFO ${action.name.lowercase()} sent (no acknowledgement from this drone type; watch it)."
        }
        if (wifiUavPilot?.state?.value?.connected == true) {
            // FLOW / LH-X (WiFi UAV): takeoff and land are ONE toggle bit on the drone, so send it
            // only when the app's flying flag says the toggle will go the requested way.
            val flying = wifiUavPilot.state.value.flying
            return when (action) {
                FlightAction.TAKEOFF ->
                    if (flying) "LH-X is already flying; takeoff not sent."
                    else if (wifiUavPilot.armAndTakeoff()) "LH-X armed and taking off (no acknowledgement from this drone type; watch it)."
                    else "LH-X takeoff was not accepted. Nothing was sent."
                FlightAction.ARM ->
                    if (wifiUavPilot.state.value.armed) "LH-X is already armed (motors idle). Press TAKEOFF when ready."
                    else if (flying) "LH-X is already flying; arm not sent."
                    else if (wifiUavPilot.arm()) "LH-X unlock sent. Motors idle until TAKEOFF (no acknowledgement from this drone type; watch it)."
                    else "LH-X arm was not accepted (landing or emergency lockout). Wait a moment and try again."
                FlightAction.EMERGENCY -> { wifiUavPilot.motorKill(); "LH-X EMERGENCY stop sent." }
                FlightAction.LAND, FlightAction.RTL ->
                    if (!flying) "LH-X not marked flying; land not sent (the bit would toggle a takeoff). Use MANUAL LAND/EMERGENCY if needed."
                    else { wifiUavPilot.land(); "LH-X land sent (no acknowledgement from this drone type; watch it)." }
            }
        }
        if (!telemetryManager.droneState.value.isConnected) {
            return "No vehicle link. Open MANUAL and tap CONNECT on the Tello Wi-Fi first."
        }
        if (action == FlightAction.ARM) return "MAVLink: there is no separate arm command in this app; TAKEOFF sends the takeoff command."
        if (action == FlightAction.EMERGENCY) return "MAVLink: this app has no motor-kill command for that link. Use LAND or RTL."
        when (action) {
            FlightAction.TAKEOFF -> telemetryManager.triggerTakeoff(altitude = 15f)
            FlightAction.RTL -> telemetryManager.triggerRtl()
            FlightAction.LAND -> telemetryManager.triggerLand()
            FlightAction.ARM -> {}
            FlightAction.EMERGENCY -> {}
        }
        return "MAVLink ${action.name.lowercase()} sent."
    }

    fun parseAndExecuteIntent(
        geminiResponse: String,
        telemetryManager: DroneTelemetryManager,
        coroutineScope: CoroutineScope,
        onActionTriggered: (String) -> Unit
    ) {
        // Deliberately do not execute model text. The dashboard uses this
        // compatibility hook to show a proposal; hardware execution requires
        // the pilot's separate confirmation action.
        parseAction(geminiResponse)?.let { action ->
            onActionTriggered("AI proposed ${action.name.replace('_', ' ')}. Pilot confirmation required.")
        }
    }
}
