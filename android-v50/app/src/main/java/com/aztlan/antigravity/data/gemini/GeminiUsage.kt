package com.aztlan.antigravity.data.gemini

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** What this app session has spent on Gemini, straight from the usageMetadata each reply carries. In memory only. */
object GeminiUsage {
    data class Totals(val calls: Int = 0, val promptTokens: Long = 0, val outputTokens: Long = 0) {
        val total: Long get() = promptTokens + outputTokens
        fun line(): String = "Gemini this session: $calls calls, ${total} tokens ($promptTokens in, $outputTokens out)"
    }

    private val _state = MutableStateFlow(Totals())
    val state: StateFlow<Totals> = _state.asStateFlow()

    fun note(response: JSONObject) {
        val u = response.optJSONObject("usageMetadata")
        val p = u?.optLong("promptTokenCount", 0L) ?: 0L
        val o = u?.optLong("candidatesTokenCount", 0L) ?: 0L
        val t = _state.value
        _state.value = Totals(t.calls + 1, t.promptTokens + p, t.outputTokens + o)
    }

    fun reset() { _state.value = Totals() }
}
