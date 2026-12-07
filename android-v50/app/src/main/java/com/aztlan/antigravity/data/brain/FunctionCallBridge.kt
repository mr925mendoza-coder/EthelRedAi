package com.aztlan.antigravity.data.brain

import java.util.Locale
import java.util.regex.Pattern

/**
 * The function-call parser — ported from Tepeu 3D v12.7
 * (FunctionCallBridge), where it bridges the same bundled Function
 * Gemma's output to Tepeu's tools. Here it reads the dispatcher
 * brain's output for calls onto Ethel's flight tool shelf
 * (FlightToolShelf).
 *
 * [parse] tolerantly reads the model's output for function calls —
 * the FunctionGemma block format
 * <start_function_call>call:NAME{...}<end_function_call>
 * (args as key:<|"|>value<|"|>, key:"value" or key:123) AND a plain
 * JSON form {"name":..., "arguments":{...}}. Output with no
 * recognizable call is not an error: it is a plain answer, and the
 * caller delivers it as one.
 *
 * A parsed call is only a PROPOSAL. Nothing in this file executes
 * anything: FlightToolGate decides what a call may become, and the
 * only road from a decision to the drone is her existing apply path
 * (BridgeApply / the Light). A call naming a tool she does not have
 * resolves to a null toolId and is REFUSED in words by the gate —
 * never guessed at.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object FunctionCallBridge {

    /** At most this many brain-emitted calls run per answer. */
    const val MAX_CALLS_EXECUTED = 3

    /** One parsed function call. */
    class Call(
        /** The name exactly as the model emitted it. */
        val rawName: String,
        /** Arguments in emission order; values are raw strings. */
        val args: Map<String, String>,
        /** Resolved FlightToolShelf tool id, or null when she has no such tool. */
        val toolId: String?
    ) {
        /** First non-empty argument among the given keys, or null. */
        fun arg(vararg keys: String): String? {
            for (key in keys) {
                val value = args[key]
                if (!value.isNullOrBlank()) return value.trim()
            }
            return null
        }
    }

    // --- the parser ----------------------------------------------------

    private val GEMMA_BLOCK: Pattern =
        Pattern.compile("<start_function_call>(.*?)<end_function_call>", Pattern.DOTALL)
    private val GEMMA_OPEN: Pattern = Pattern.compile("<start_function_call>")
    private val GEMMA_CALL: Pattern =
        Pattern.compile("call\\s*:\\s*([A-Za-z0-9_\\-\\.]+)\\s*\\{(.*)\\}\\s*$", Pattern.DOTALL)
    private val GEMMA_ARG: Pattern = Pattern.compile(
        "([A-Za-z0-9_\\-]+)\\s*:\\s*(?:<\\|\"\\|>(.*?)<\\|\"\\|>|\"([^\"]*)\"|([^,}\\s][^,}]*))",
        Pattern.DOTALL
    )
    private val JSON_NAME: Pattern = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"")
    private val JSON_ARGS_OPEN: Pattern = Pattern.compile("\"arguments\"\\s*:\\s*\\{")
    private val JSON_ARG: Pattern = Pattern.compile(
        "\"([^\"]+)\"\\s*:\\s*(?:\"((?:[^\"\\\\]|\\\\.)*)\"|(-?[0-9]+(?:\\.[0-9]+)?)|(true|false|null))"
    )

    /**
     * Extracts every recognizable function call from model output,
     * in order. Returns an empty list when the output carries no
     * call — the caller treats that as a plain answer. Tolerant by
     * design: an unterminated Gemma block still parses, and stray
     * prose around the calls is ignored.
     */
    fun parse(output: String?): List<Call> {
        val calls = mutableListOf<Call>()
        if (output.isNullOrBlank()) return calls
        // FunctionGemma blocks (terminated ones first).
        val blocks = GEMMA_BLOCK.matcher(output)
        while (blocks.find()) {
            parseGemmaBody(blocks.group(1))?.let { calls.add(it) }
        }
        if (calls.isEmpty()) {
            // Tolerate a final unterminated block.
            val open = GEMMA_OPEN.matcher(output)
            if (open.find()) {
                parseGemmaBody(output.substring(open.end()))?.let { calls.add(it) }
            }
        }
        // Plain JSON form, anywhere in the output.
        val names = JSON_NAME.matcher(output)
        while (names.find()) {
            val name = names.group(1) ?: continue
            val args = LinkedHashMap<String, String>()
            val argsOpen = JSON_ARGS_OPEN.matcher(output)
            argsOpen.region(names.end(), output.length)
            if (argsOpen.find()) {
                val body = braceBody(output, argsOpen.end() - 1)
                if (body != null) parseJsonArgs(body, args)
            }
            calls.add(makeCall(name, args))
        }
        return calls
    }

    private fun parseGemmaBody(body: String?): Call? {
        if (body == null) return null
        val call = GEMMA_CALL.matcher(body.trim())
        if (!call.find()) return null
        val args = LinkedHashMap<String, String>()
        val argMatcher = GEMMA_ARG.matcher(call.group(2) ?: "")
        while (argMatcher.find()) {
            val value = argMatcher.group(2) ?: argMatcher.group(3)
                ?: argMatcher.group(4)?.trim() ?: ""
            args[argMatcher.group(1) ?: ""] = value
        }
        return makeCall(call.group(1) ?: "", args)
    }

    private fun parseJsonArgs(body: String, args: MutableMap<String, String>) {
        val matcher = JSON_ARG.matcher(body)
        while (matcher.find()) {
            val value = matcher.group(2) ?: matcher.group(3) ?: matcher.group(4) ?: ""
            args[matcher.group(1) ?: ""] = value
        }
    }

    /** The text inside the brace at [openBrace], honoring nesting and quotes. */
    private fun braceBody(text: String, openBrace: Int): String? {
        var depth = 0
        var inString = false
        var escaped = false
        var i = openBrace
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inString = false
                i++
                continue
            }
            if (c == '"') inString = true
            else if (c == '{') depth++
            else if (c == '}') {
                depth--
                if (depth == 0) return text.substring(openBrace + 1, i)
            }
            i++
        }
        return null
    }

    private fun makeCall(rawName: String, args: Map<String, String>): Call =
        Call(rawName, args, resolveToolId(rawName))

    // --- name resolution -------------------------------------------------

    /** Normalized comparison form: lowercase, non-alphanumerics become "_". */
    fun normalizeName(name: String?): String {
        if (name == null) return ""
        val lower = name.lowercase(Locale.US)
        val out = StringBuilder()
        var lastWasSeparator = true // trims leading separators
        for (c in lower) {
            if ((c in 'a'..'z') || (c in '0'..'9')) {
                out.append(c)
                lastWasSeparator = false
            } else if (!lastWasSeparator) {
                out.append('_')
                lastWasSeparator = true
            }
        }
        if (out.isNotEmpty() && out[out.length - 1] == '_') out.deleteCharAt(out.length - 1)
        return out.toString()
    }

    /** The FlightToolShelf id a model-emitted name refers to, or null. */
    fun resolveToolId(rawName: String?): String? {
        val normalized = normalizeName(rawName)
        if (normalized.isEmpty()) return null
        for (tool in FlightToolShelf.tools()) {
            if (normalizeName(tool.id) == normalized ||
                normalizeName(tool.functionName) == normalized
            ) return tool.id
        }
        return FlightToolShelf.aliasToolId(normalized)
    }

    /** The snake_case function name for a tool id: "set-speed" -> "set_speed". */
    fun functionName(toolId: String?): String = toolId?.replace('-', '_') ?: ""

    /** Minimal JSON string escaping for declaration text. */
    fun escapeJson(text: String?): String {
        if (text == null) return ""
        val out = StringBuilder()
        for (c in text) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c.code < 0x20) out.append(String.format("\\u%04x", c.code)) else out.append(c)
            }
        }
        return out.toString()
    }

    /**
     * One tool result in the model's NATIVE function-response shape
     * (the exact rendering in the bundled model's own embedded chat
     * template): <start_function_response>response:NAME{...}
     * <end_function_response>, with the result text riding as
     * result:<|"|>...<|"|>. The result text is sanitized for the
     * token format: flattened to one line and capped — a tool result
     * is a fact, not a place for prose.
     */
    fun buildFunctionResponse(call: Call?, resultText: String?): String {
        val name = when {
            call == null -> "unknown"
            call.toolId != null -> functionName(call.toolId)
            else -> normalizeName(call.rawName)
        }
        return "<start_function_response>response:" + name +
            "{result:<|\"|>" + sanitizeResultText(resultText) + "<|\"|>}" +
            "<end_function_response>"
    }

    /** Flattens a tool result for the response payload (see above). */
    fun sanitizeResultText(text: String?): String {
        if (text == null) return ""
        var flat = text.replace("<|\"|>", "\"")
            .replace('{', '(').replace('}', ')')
            .replace('\n', ' ').replace('\r', ' ')
            .trim()
        if (flat.length > 300) flat = flat.substring(0, 300).trim() + "…"
        return flat
    }
}
