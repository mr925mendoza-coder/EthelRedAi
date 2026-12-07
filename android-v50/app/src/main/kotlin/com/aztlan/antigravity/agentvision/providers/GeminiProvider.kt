package com.aztlan.antigravity.agentvision.providers

import android.util.Base64
import com.aztlan.antigravity.agentvision.core.ActionType
import com.aztlan.antigravity.agentvision.core.AgentAction
import com.aztlan.antigravity.agentvision.core.AgentProvider
import com.aztlan.antigravity.agentvision.core.AgentResponse
import com.aztlan.antigravity.agentvision.core.VisionFrame
import com.aztlan.antigravity.agentvision.core.VisionSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Google Gemini Interactions API adapter for text and latest camera/screen images. */
class GeminiProvider(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val client: OkHttpClient = OkHttpClient.Builder().readTimeout(90, TimeUnit.SECONDS).build(),
) : AgentProvider {
    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        private const val URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
        private const val MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val FRESH_MS = 5_000L
        private const val MAX_HISTORY = 20

        private val TOOLS = JSONArray().put(
            JSONObject().put("type", "function").put("name", "device_action")
                .put("description", "Request a supported Android device action. The user must approve before it runs.")
                .put("parameters", JSONObject().put("type", "object").put(
                    "properties",
                    JSONObject()
                        .put("type", JSONObject().put("type", "string").put("enum", JSONArray(ActionType.values().map { it.name })))
                        .put("text", JSONObject().put("type", "string"))
                        .put("x", JSONObject().put("type", "integer"))
                        .put("y", JSONObject().put("type", "integer")),
                ).put("required", JSONArray().put("type"))),
        )
    }

    override val name = "Gemini"
    private val out = MutableSharedFlow<AgentResponse>(extraBufferCapacity = 16)
    private val history = mutableListOf<Pair<String, String>>()
    private val pendingContext = StringBuilder()
    @Volatile private var camera: VisionFrame? = null
    @Volatile private var screen: VisionFrame? = null

    override suspend fun connect() = verifyModelAccess(
        client, name, MODELS_URL, apiKey,
        listOf("x-goog-api-key" to apiKey), model,
    )

    override suspend fun disconnect() {}

    override suspend fun sendFrame(frame: VisionFrame) {
        if (frame.source == VisionSource.CAMERA) camera = frame else screen = frame
    }

    override suspend fun sendContext(text: String) {
        synchronized(pendingContext) { pendingContext.setLength(0); pendingContext.append(text.take(2000)) }
    }

    override fun responses(): Flow<AgentResponse> = out

    override suspend fun sendText(text: String) {
        val now = System.currentTimeMillis()
        val input = JSONArray()
        for ((label, frame) in listOf("camera" to camera, "screen" to screen)) {
            if (frame != null && now - frame.timestamp <= FRESH_MS) {
                input.put(JSONObject().put("type", "text").put("text", imagePromptText(frame, label)))
                input.put(JSONObject().put("type", "image")
                    .put("data", Base64.encodeToString(frame.jpeg, Base64.NO_WRAP))
                    .put("mime_type", "image/jpeg"))
            }
        }
        val context = synchronized(pendingContext) { pendingContext.toString().also { pendingContext.setLength(0) } }
        val userText = buildUserPrompt(text, history, context)
        input.put(JSONObject().put("type", "text").put("text", userText))
        val body = JSONObject()
            .put("model", model)
            .put("system_instruction", AgentInstructions.system)
            .put("input", input)
            .put("tools", TOOLS)
            .put("store", false)

        val request = Request.Builder().url(URL).header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        val (code, raw) = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { it.code to (it.body?.string().orEmpty()) }
        }
        if (code !in 200..299) {
            val detail = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrDefault(raw.take(300))
            out.emit(AgentResponse.Error("Gemini API error $code: $detail"))
            escort(text, answered = false, reason = "Gemini API error $code: $detail")
            return
        }
        val response = JSONObject(raw)
        val steps = response.optJSONArray("steps") ?: JSONArray()
        val reply = StringBuilder()
        for (i in 0 until steps.length()) {
            val step = steps.optJSONObject(i) ?: continue
            when (step.optString("type")) {
                "model_output" -> {
                    val blocks = step.optJSONArray("content") ?: JSONArray()
                    for (j in 0 until blocks.length()) {
                        val block = blocks.optJSONObject(j) ?: continue
                        if (block.optString("type") == "text") reply.append(block.optString("text"))
                    }
                }
                "function_call" -> {
                    if (step.optString("name") != "device_action") continue
                    val args = step.optJSONObject("arguments") ?: runCatching { JSONObject(step.optString("arguments")) }.getOrDefault(JSONObject())
                    val type = runCatching { ActionType.valueOf(args.optString("type")) }.getOrNull() ?: continue
                    out.emit(AgentResponse.ActionRequest(AgentAction(
                        type,
                        args.optString("text").ifEmpty { null },
                        if (args.has("x")) args.optInt("x") else null,
                        if (args.has("y")) args.optInt("y") else null,
                    )))
                    reply.append("(requested: ${type.name})")
                }
            }
        }
        if (reply.isBlank()) response.optString("output_text").takeIf { it.isNotBlank() }?.let { reply.append(it) }
        if (reply.isNotBlank()) out.emit(AgentResponse.Text(reply.toString().trim()))
        history += "user" to userText
        history += "assistant" to reply.toString().ifBlank { "(no text)" }
        while (history.size > MAX_HISTORY) history.removeAt(0)
        escort(text, answered = true, reason = "")
    }

    /**
     * v44 THE WORK VAN: this provider's transport stays its own
     * (the Interactions-API session — history, frames, device
     * actions — is a different shape from the doll's generation
     * passes), but Mar's law covers every Gemini call: each run
     * is REPORTED to the one escort gateway in the :brain doll
     * (EscortReporter → MSG_ESCORT_RECORD), which records the
     * run recipe through the same redaction law as every native
     * pass. Reporting is fire-and-forget and can never disturb
     * the session.
     */
    private fun escort(text: String, answered: Boolean, reason: String) {
        try {
            val draft = JSONObject()
                .put("intent", "superviz_turn")
                .put("inputs", text)
                .put(
                    "steps", JSONArray()
                        .put("gateway:escort-report")
                        .put("gemini:interactions-api")
                        .put("session:superviz")
                )
                .put("answered", answered)
                .put("reason", reason)
                .put("pointer", "")
            com.aztlan.antigravity.data.dolls.EscortReporter.report(draft.toString())
        } catch (_: Throwable) {
            // The escort never disturbs the run it rides on.
        }
    }
}
