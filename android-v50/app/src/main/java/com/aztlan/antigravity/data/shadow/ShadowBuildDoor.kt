package com.aztlan.antigravity.data.shadow

import org.json.JSONObject

/**
 * The deterministic "shadow build …" door (EthelRedAi v42).
 *
 * v41's gap, found by the parity audit: the Shadow's words that
 * were truly deterministic doors in the dashboard were exact
 * matches only ("check the bubbles", "save to library", "shadow
 * self check", "doll status") — "shadow build sphere" was NOT one
 * of them. It reached the Shadow only when the ELM dispatcher's
 * brain chose to emit shadow_build_shape, which meant the build
 * command depended on a brain — and in EGM mode (whose turn had
 * no shelf at all) it could never fire. A command that names a
 * deterministic act must not depend on any brain, in either mode.
 *
 * v42 makes it a door: this parser turns the pilot's words into
 * the shadow_build_shape proposal the dashboard hands the
 * :shadow doll through the SAME channel a brain proposal uses
 * (MSG_SHADOW_TOOL → ShadowToolGate → ShadowTepeu) — the gate
 * still disposes; the door only names the act in words, exactly
 * like her other deterministic doors name theirs.
 *
 * Grammar: "shadow build <name>" with an optional trailing
 * height — "shadow build sphere", "shadow build rocket ship",
 * "shadow build sphere 120" / "… 120mm" (millimetres; the
 * Shadow's own default of 40 applies when none is given).
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object ShadowBuildDoor {

    /** One parsed build request: the shape name, and the height when the pilot named one. */
    class Parsed(val name: String, val heightMm: Float?)

    private const val PREFIX = "shadow build "

    private val HEIGHT_TAIL = Regex("""^(.*?)\s+(\d+(?:\.\d+)?)\s*(mm)?$""")

    /**
     * Parses dashboard words (any case; trailing punctuation
     * tolerated) into a build request, or null when the words are
     * not this door's — including a bare "shadow build" with no
     * shape named.
     */
    fun parse(words: String?): Parsed? {
        val text = words?.trim()?.lowercase()?.trimEnd('.', '!', '?') ?: return null
        if (!text.startsWith(PREFIX)) return null
        var rest = text.substring(PREFIX.length).trim()
        if (rest.isEmpty()) return null
        var height: Float? = null
        val tail = HEIGHT_TAIL.find(rest)
        if (tail != null) {
            val parsedHeight = tail.groupValues[2].toFloatOrNull()
            val namePart = tail.groupValues[1].trim()
            if (parsedHeight != null && parsedHeight > 0f && namePart.isNotEmpty()) {
                height = parsedHeight
                rest = namePart
            }
        }
        if (rest.isEmpty()) return null
        return Parsed(rest, height)
    }

    /** The proposal's arguments as the Shadow channel carries them (JSON object string). */
    fun argsJson(parsed: Parsed): String {
        val json = JSONObject()
        json.put("name", parsed.name)
        parsed.heightMm?.let { json.put("height_mm", it.toDouble()) }
        return json.toString()
    }
}
