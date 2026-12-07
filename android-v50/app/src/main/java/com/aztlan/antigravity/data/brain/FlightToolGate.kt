package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.bridge.BridgeProtocol
import java.util.Locale

/**
 * The gate (EthelRedAi v40): where a dispatcher brain's PROPOSAL
 * becomes — or refuses to become — an action.
 *
 * HARD RULE (her architecture's own law): the brain PROPOSES, the
 * existing gate DISPOSES. This object is the decision half of that
 * rule, and it is deliberately pure: it validates a parsed function
 * call against HER EXISTING vocabularies and returns a decision.
 * It executes nothing. The execution half (FlightToolExec) runs a
 * Run decision through the same executor the Gemini brain's
 * actions already use — GeminiBrain.execute, which crosses
 * Bluetooth when this phone is linked out and otherwise enters
 * BridgeApply, the ONE apply door, with every existing protection
 * untouched (the ear listens on every phone, the gate sits at the
 * apply step, only a phone set to A applies, sticks expire in
 * 800 ms, the pilot's fresh sticks refuse agent writes, the floors
 * hold). There is NO path from this file, or from any brain, to a
 * drone lane that does not pass through that door.
 *
 * What the gate enforces, beyond the shelf's own shape:
 *   - a command decision's word must be in BridgeProtocol.COMMANDS
 *     — the gate can only ever propose what BridgeApply already
 *     accepts;
 *   - a mode decision's name must be in BridgeProtocol.MODES, and
 *     its value must be one the manual lane itself uses;
 *   - stick axes are clamped to -100..100 (BridgeProtocol's own
 *     clamp) and a pulse's duration to 3000 ms (the brain wire's
 *     own cap); an all-zero pulse is refused as no movement at all;
 *   - EMERGENCY carries her deterministic door's discipline: the
 *     brain may propose it only when the PILOT's own words were an
 *     explicit emergency ask (the same patterns parseUserCommand
 *     fires on) — a model that decides on its own to cut the
 *     motors is refused, in words.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object FlightToolGate {

    /** What a validated call may become. */
    sealed class Decision {
        /** Run a bridge command word through the apply door. */
        data class RunCommand(val word: String) : Decision()

        /** Run a stick pulse through the apply door. */
        data class RunPulse(
            val lr: Int, val fb: Int, val ud: Int, val yaw: Int, val ms: Long
        ) : Decision()

        /** Run a manual-lane mode switch through the apply door. */
        data class RunMode(val name: String, val value: String) : Decision()

        /** Nothing runs; [reason] is stated to the pilot, never silent. */
        data class Refuse(val reason: String) : Decision()
    }

    /**
     * The execution fields of a Run decision, in exactly the shape
     * the existing brain-action executor consumes (GeminiBrain.Parsed
     * for commands and pulses; BridgeApply.mode / BridgeClient
     * .sendMode for modes). Pure data, so the wiring from decision
     * to executor is testable without Android.
     */
    data class ParsedFields(
        val cmd: String? = null,
        val lr: Int = 0, val fb: Int = 0, val ud: Int = 0, val yaw: Int = 0,
        val ms: Long = 0,
        val modeName: String? = null, val modeValue: String? = null
    )

    /** Maps a Run decision onto the executor's fields; null for a refusal. */
    fun toParsedFields(decision: Decision): ParsedFields? = when (decision) {
        is Decision.RunCommand -> ParsedFields(cmd = decision.word)
        is Decision.RunPulse -> ParsedFields(
            lr = decision.lr, fb = decision.fb, ud = decision.ud,
            yaw = decision.yaw, ms = decision.ms
        )
        is Decision.RunMode -> ParsedFields(modeName = decision.name, modeValue = decision.value)
        is Decision.Refuse -> null
    }

    /**
     * The pilot-words patterns that make an emergency proposal
     * legitimate — GeminiIntentParser.parseUserCommand's EMERGENCY
     * discipline, held tighter for a brain proposal: the word alone
     * as the whole utterance, or an explicit stop/kill/cut phrase.
     * A bare mid-sentence mention ("this is an emergency landing
     * drill") is not an ask, and does not fire.
     */
    private val EXPLICIT_EMERGENCY = Regex(
        """^\W*emergency\W*$|\bemergency stop\b|\bkill (it|the )?(motors|props|propellers|engines)?\b|\bcut (the )?(motors|power|props)\b"""
    )

    /** True when the pilot's own words explicitly asked for an emergency stop. */
    fun pilotAskedEmergency(pilotText: String?): Boolean =
        pilotText != null && EXPLICIT_EMERGENCY.containsMatchIn(pilotText.lowercase(Locale.US))

    /**
     * Decides what a parsed call may become. [pilotText] is the
     * pilot's original utterance (the emergency discipline reads
     * it; nothing else does).
     */
    fun decide(call: FunctionCallBridge.Call?, pilotText: String?): Decision {
        if (call == null || call.toolId == null) {
            val name = call?.rawName ?: "(none)"
            return Decision.Refuse("the local brain asked for a tool I don't have: $name")
        }
        val tool = FlightToolShelf.tool(call.toolId)
            ?: return Decision.Refuse("the local brain asked for a tool I don't have: ${call.rawName}")
        return when (tool.kind) {
            FlightToolShelf.Kind.COMMAND -> decideCommand(tool, pilotText)
            FlightToolShelf.Kind.DIRECTION -> {
                val p = tool.pulse
                    ?: return Decision.Refuse("the ${tool.id} tool has no pulse defined — not sent")
                Decision.RunPulse(p.lr, p.fb, p.ud, p.yaw, p.ms)
            }
            FlightToolShelf.Kind.PULSE -> decidePulse(call)
            FlightToolShelf.Kind.MODE -> decideMode(tool, call)
        }
    }

    private fun decideCommand(tool: FlightToolShelf.Tool, pilotText: String?): Decision {
        val word = tool.commandWord
            ?: return Decision.Refuse("the ${tool.id} tool names no bridge command — not sent")
        // The gate can only ever propose what BridgeApply already accepts.
        if (word !in BridgeProtocol.COMMANDS) {
            return Decision.Refuse("'$word' is not a bridge command — not sent")
        }
        if (word == "emergency" && !pilotAskedEmergency(pilotText)) {
            return Decision.Refuse(
                "the local brain proposed EMERGENCY, but you didn't explicitly ask for an " +
                    "emergency stop — not sent. Say 'emergency' if you mean it."
            )
        }
        return Decision.RunCommand(word)
    }

    private fun decidePulse(call: FunctionCallBridge.Call): Decision {
        fun axis(key: String): Int =
            BridgeProtocol.clampStick(call.arg(key)?.toIntOrNull() ?: 0)
        val lr = axis("lr")
        val fb = axis("fb")
        val ud = axis("ud")
        val yaw = axis("yaw")
        if (lr == 0 && fb == 0 && ud == 0 && yaw == 0) {
            return Decision.Refuse(
                "the local brain called move_sticks with every stick at zero — nothing to send"
            )
        }
        val rawMs = call.arg("ms")?.toLongOrNull() ?: 0L
        val ms = if (rawMs > 0) rawMs.coerceAtMost(3000L) else 1500L
        return Decision.RunPulse(lr, fb, ud, yaw, ms)
    }

    private fun decideMode(tool: FlightToolShelf.Tool, call: FunctionCallBridge.Call): Decision {
        val name = tool.modeName
            ?: return Decision.Refuse("the ${tool.id} tool names no bridge mode — not sent")
        if (name !in BridgeProtocol.MODES) {
            return Decision.Refuse("'$name' is not a bridge mode — not sent")
        }
        val raw = call.arg("value", "mode", "v")?.lowercase(Locale.US)
            ?: return Decision.Refuse(
                "the local brain called ${tool.id} without a value, so I didn't run it"
            )
        val value = when (name) {
            "speed" -> when (raw) {
                "slow", "low" -> "slow"
                "mid", "medium" -> "mid"
                "fast", "high" -> "fast"
                else -> return Decision.Refuse(
                    "the local brain asked for speed '$raw' — the lane takes slow, mid, or fast; not sent"
                )
            }
            "headless" -> when (raw) {
                "on", "true" -> "on"
                "off", "false" -> "off"
                else -> return Decision.Refuse(
                    "the local brain asked for headless '$raw' — the lane takes on or off; not sent"
                )
            }
            else -> raw
        }
        return Decision.RunMode(name, value)
    }
}
