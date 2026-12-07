package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.bridge.BridgeProtocol

/**
 * The dispatcher's tool shelf (EthelRedAi v40): Ethel's EXISTING
 * spoken-command repertoire, exposed as function-calling tools for
 * the bundled Function Gemma dispatcher brain — in the same native
 * declaration style as Tepeu's FunctionCallBridge (the
 * <start_function_declaration> JSON blocks the model's own chat
 * template uses).
 *
 * The shelf is built FROM her existing vocabulary, never beside it:
 *   - the seven bridge commands (BridgeProtocol.COMMANDS — the full
 *     manual set BridgeApply dispatches: takeoff, land, rtl, arm,
 *     hover, emergency, calibrate);
 *   - the movement pulses her offline word parser already flies
 *     (BridgeWords: forward / back / left / right / up / down /
 *     turn, with the SAME stick vectors and durations), plus one
 *     generic move_sticks pulse;
 *   - the two manual-lane mode switches (BridgeProtocol.MODES:
 *     speed, headless).
 *
 * Every command reachable by voice today is reachable as a tool —
 * FlightToolShelfCoverageTest pins the shelf against
 * BridgeProtocol's sets and the BridgeWords vectors so the two can
 * never drift apart silently.
 *
 * HARD RULE (her architecture's own law): the brain PROPOSES, the
 * existing gate DISPOSES. A tool on this shelf is a declaration,
 * not a door: FlightToolGate turns a call into a validated decision
 * and FlightToolExec runs it through the same executor the Gemini
 * brain's actions already use (GeminiBrain.execute → BridgeClient
 * when linked out, BridgeApply — the one apply door — when not).
 * No tool here touches a drone lane directly.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object FlightToolShelf {

    /** A stick pulse: axes -100..100, duration in ms (the gate clamps). */
    data class Pulse(val lr: Int, val fb: Int, val ud: Int, val yaw: Int, val ms: Long)

    enum class Kind { COMMAND, DIRECTION, PULSE, MODE }

    class Tool(
        /** Snake-case id; also the function name the model emits. */
        val id: String,
        val capability: String,
        val kind: Kind,
        /** For COMMAND tools: the BridgeProtocol.COMMANDS word. */
        val commandWord: String? = null,
        /** For DIRECTION tools: the fixed pulse (BridgeWords' own vectors). */
        val pulse: Pulse? = null,
        /** For MODE tools: the BridgeProtocol.MODES name. */
        val modeName: String? = null
    ) {
        val functionName: String get() = id
    }

    private fun command(word: String, capability: String): Tool =
        Tool(word, capability, Kind.COMMAND, commandWord = word)

    private fun direction(id: String, capability: String, pulse: Pulse): Tool =
        Tool(id, capability, Kind.DIRECTION, pulse = pulse)

    private val TOOLS: List<Tool> = listOf(
        // The full manual command set (BridgeProtocol.COMMANDS).
        command("takeoff", "Take off: unlock the motors and lift off."),
        command("land", "Land the drone where it is."),
        command("rtl", "Return to launch: come home and land."),
        command("arm", "Arm (unlock) the motors without lifting off."),
        command("hover", "Hover: stop and hold position (zero sticks)."),
        command("emergency", "Emergency stop: cut the motors NOW. Only when the pilot explicitly asks for an emergency stop."),
        command("calibrate", "Calibrate the gyros (ground only; the lane refuses in the air)."),
        // The movement pulses BridgeWords already flies, same vectors.
        direction("fly_forward", "Fly forward for a moment.", Pulse(0, 30, 0, 0, 1500)),
        direction("fly_back", "Fly backward for a moment.", Pulse(0, -30, 0, 0, 1500)),
        direction("fly_left", "Fly left for a moment.", Pulse(-30, 0, 0, 0, 1500)),
        direction("fly_right", "Fly right for a moment.", Pulse(30, 0, 0, 0, 1500)),
        direction("fly_up", "Climb for a moment.", Pulse(0, 0, 30, 0, 1500)),
        direction("fly_down", "Descend for a moment.", Pulse(0, 0, -30, 0, 1500)),
        direction("turn", "Turn (yaw) for a moment.", Pulse(0, 0, 0, 40, 1200)),
        // One generic pulse for movements the named directions don't fit.
        Tool(
            "move_sticks",
            "Move with raw sticks for a short time: lr (left/right), fb (forward/back), " +
                "ud (up/down), yaw (turn), each -100..100, and ms (how long, max 3000).",
            Kind.PULSE
        ),
        // The manual lane's mode switches (BridgeProtocol.MODES).
        Tool(
            "set_speed", "Set the speed tier: value is slow, mid, or fast.",
            Kind.MODE, modeName = "speed"
        ),
        Tool(
            "set_headless", "Set headless mode: value is on or off.",
            Kind.MODE, modeName = "headless"
        )
    )

    /** The whole shelf, in declaration order. */
    fun tools(): List<Tool> = TOOLS

    fun tool(id: String?): Tool? = TOOLS.firstOrNull { it.id == id }

    /** Every bridge command word the shelf covers (the coverage contract). */
    fun commandWordsCovered(): Set<String> =
        TOOLS.mapNotNull { it.commandWord }.toSet()

    /** Every bridge mode name the shelf covers. */
    fun modeNamesCovered(): Set<String> =
        TOOLS.mapNotNull { it.modeName }.toSet()

    // --- name aliases ----------------------------------------------------

    /**
     * Natural aliases a function-calling model plausibly emits,
     * normalized (see FunctionCallBridge.normalizeName) → tool id.
     */
    private val ALIASES: Map<String, String> = mapOf(
        "take_off" to "takeoff", "launch" to "takeoff", "lift_off" to "takeoff",
        "return_to_launch" to "rtl", "return_home" to "rtl", "come_home" to "rtl",
        "return" to "rtl", "go_home" to "rtl",
        "touch_down" to "land",
        "unlock" to "arm", "unlock_motors" to "arm",
        "hold_position" to "hover", "hold" to "hover", "stop" to "hover", "stay" to "hover",
        "emergency_stop" to "emergency", "kill_motors" to "emergency", "kill_it" to "emergency",
        "calibrate_gyro" to "calibrate", "calibrate_gyros" to "calibrate",
        "calibrate_the_gyros" to "calibrate",
        "forward" to "fly_forward", "move_forward" to "fly_forward", "go_forward" to "fly_forward",
        "backward" to "fly_back", "backwards" to "fly_back", "back" to "fly_back",
        "move_back" to "fly_back", "go_back" to "fly_back",
        "move_left" to "fly_left", "go_left" to "fly_left", "left" to "fly_left",
        "move_right" to "fly_right", "go_right" to "fly_right", "right" to "fly_right",
        "climb" to "fly_up", "ascend" to "fly_up", "go_up" to "fly_up", "up" to "fly_up",
        "descend" to "fly_down", "go_down" to "fly_down", "down" to "fly_down",
        "rotate" to "turn", "spin" to "turn", "yaw" to "turn",
        "turn_left" to "turn", "turn_right" to "turn",
        "sticks" to "move_sticks", "pulse" to "move_sticks", "move" to "move_sticks",
        "speed" to "set_speed", "headless" to "set_headless",
        "set_headless_mode" to "set_headless"
    )

    /** The tool id a normalized alias names, or null. */
    fun aliasToolId(normalizedName: String): String? = ALIASES[normalizedName]

    // --- the prompt side ---------------------------------------------------

    /**
     * Her tools as NATIVE Function Gemma declarations — the exact
     * token format the bundled MobileActions-270M model's own chat
     * template uses (ported from Tepeu's
     * FunctionCallBridge.buildNativeDeclarationPrompt): each tool
     * declaration is a JSON object {"name":..., "description":...,
     * "parameters":{"type":"OBJECT","properties":{...},
     * "required":[...]}} wrapped in <start_function_declaration> …
     * <end_function_declaration>, and calls come back as
     * <start_function_call>call:NAME{key:<|"|>value<|"|>}<end_function_call>
     * — which FunctionCallBridge.parse already reads.
     *
     * Used when the answering brain is the LiteRT-LM Function Gemma.
     */
    fun buildNativeDeclarationPrompt(): String {
        val out = StringBuilder()
        out.append("--- Your functions ---\n")
        for (tool in TOOLS) {
            out.append("<start_function_declaration>\n")
            out.append(declarationJson(tool)).append('\n')
            out.append("<end_function_declaration>\n")
        }
        out.append("To make something happen, emit a function call in exactly this form:\n")
        out.append("<start_function_call>call:takeoff{}<end_function_call>\n")
        out.append("String argument values are wrapped like this: {value:<|\"|>fast<|\"|>}\n")
        out.append("Use ONLY the function names declared above. ")
        out.append("If no action is needed, answer in plain words and emit no call block.")
        return out.toString()
    }

    /**
     * The same shelf in the plain text form (the format Tepeu's
     * MediaPipe path uses): snake_case name + one-line capability +
     * argument hints, compact enough for a 270M model's context.
     */
    fun buildFunctionPrompt(): String {
        val out = StringBuilder()
        out.append("--- Your functions ---\n")
        out.append("To make something happen, emit a function call in exactly this form:\n")
        out.append("<start_function_call>call:takeoff{}<end_function_call>\n")
        out.append("Available functions (use ONLY these names):\n")
        for (tool in TOOLS) {
            out.append("- ").append(tool.functionName)
                .append(argHint(tool))
                .append(" — ").append(tool.capability).append('\n')
        }
        out.append("If no action is needed, answer in plain words and emit no call block.")
        return out.toString()
    }

    private fun argHint(tool: Tool): String = when (tool.id) {
        "move_sticks" -> "{lr,fb,ud,yaw,ms}"
        "set_speed", "set_headless" -> "{value}"
        else -> "{}"
    }

    /**
     * The shelf as a bare CALL LIST (v46): one line per tool —
     * name + argument shape, no capability prose. This is the
     * form BrainPrompts' dispatcher prompt carries: the local
     * dispatcher is a button-presser, not a conversationalist
     * (Mar: "we're just trying to get him to fly a plane"), and
     * the full prose form above — let alone the native JSON
     * declarations — does not fit its 1,024-token purse beside
     * the flight contract (measured on the bench:
     * DispatcherPromptBudgetTest). The names are the vocabulary;
     * the gate, not the prose, keeps the calls honest.
     */
    fun buildCallListPrompt(): String {
        val out = StringBuilder()
        out.append("--- Your functions ---\n")
        out.append("To act, emit exactly: <start_function_call>call:NAME{args}<end_function_call>\n")
        out.append("Available (use ONLY these names):\n")
        for (tool in TOOLS) {
            out.append("- ").append(tool.functionName)
                .append(argHint(tool)).append('\n')
        }
        out.append("No action needed: answer in plain words, emit no call block.")
        return out.toString()
    }

    /** One tool's FunctionGemma declaration JSON. */
    fun declarationJson(tool: Tool): String {
        val out = StringBuilder()
        out.append("{\"name\":\"").append(tool.functionName).append("\",")
        out.append("\"description\":\"").append(FunctionCallBridge.escapeJson(tool.capability)).append("\",")
        out.append("\"parameters\":{\"type\":\"OBJECT\",\"properties\":{")
        var required: String? = null
        when (tool.id) {
            "move_sticks" -> {
                out.append(intProperty("lr", "Left/right stick, -100..100.")).append(',')
                out.append(intProperty("fb", "Forward/back stick, -100..100.")).append(',')
                out.append(intProperty("ud", "Up/down stick, -100..100.")).append(',')
                out.append(intProperty("yaw", "Turn (yaw) stick, -100..100.")).append(',')
                out.append(intProperty("ms", "How long, in milliseconds (max 3000)."))
            }
            "set_speed" -> {
                out.append(stringProperty("value", "The speed tier: slow, mid, or fast."))
                required = "\"value\""
            }
            "set_headless" -> {
                out.append(stringProperty("value", "Headless mode: on or off."))
                required = "\"value\""
            }
            else -> Unit
        }
        out.append('}')
        if (required != null) out.append(",\"required\":[").append(required).append(']')
        out.append("}}")
        return out.toString()
    }

    private fun stringProperty(name: String, description: String): String =
        "\"" + name + "\":{\"type\":\"STRING\",\"description\":\"" +
            FunctionCallBridge.escapeJson(description) + "\"}"

    private fun intProperty(name: String, description: String): String =
        "\"" + name + "\":{\"type\":\"INTEGER\",\"description\":\"" +
            FunctionCallBridge.escapeJson(description) + "\"}"
}
