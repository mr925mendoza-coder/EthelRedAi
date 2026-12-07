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

/** Meta Model API (Muse Spark) Chat Completions adapter. Credentials and frames stay in memory. */
class MuseProvider(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val client: OkHttpClient = OkHttpClient.Builder().readTimeout(90, TimeUnit.SECONDS).build(),
) : AgentProvider {

    companion object {
        const val DEFAULT_MODEL = "muse-spark-1.3"
        private const val BASE_URL = "https://api.meta.ai/v1"
        private const val URL = "$BASE_URL/chat/completions"
        private const val MODELS_URL = "$BASE_URL/models"
        private const val FRESH_MS = 5_000L
        private const val MAX_HISTORY = 20
        private val TOOLS = JSONArray().put(
            JSONObject().put("type", "function").put(
                "function",
                JSONObject().put("name", "device_action")
                    .put("description", "Request a supported device action; the user must approve it.")
                    .put("parameters", JSONObject().put("type", "object").put(
                        "properties",
                        JSONObject()
                            .put("type", JSONObject().put("type", "string").put("enum", JSONArray(ActionType.values().map { it.name })))
                            .put("text", JSONObject().put("type", "string"))
                            .put("x", JSONObject().put("type", "integer"))
                            .put("y", JSONObject().put("type", "integer")),
                    ).put("required", JSONArray().put("type"))),
            ),
        )
    }

    override val name = "Muse"
    private val out = MutableSharedFlow<AgentResponse>(extraBufferCapacity = 16)
    private val history = mutableListOf<Pair<String, String>>()
    private val pendingContext = StringBuilder()
    @Volatile private var camera: VisionFrame? = null
    @Volatile private var screen: VisionFrame? = null

    override suspend fun connect() = verifyModelAccess(
        client, "Meta Model API", MODELS_URL, apiKey,
        listOf("Authorization" to "Bearer $apiKey"), model,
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
        val content = JSONArray()
        for ((label, frame) in listOf("camera" to camera, "screen" to screen)) {
            if (frame != null && now - frame.timestamp <= FRESH_MS) {
                content.put(JSONObject().put("type", "text").put("text", imagePromptText(frame, label)))
                content.put(JSONObject().put("type", "image_url").put(
                    "image_url",
                    JSONObject().put("url", "data:image/jpeg;base64," + Base64.encodeToString(frame.jpeg, Base64.NO_WRAP)),
                ))
            }
        }
        val context = synchronized(pendingContext) { pendingContext.toString().also { pendingContext.setLength(0) } }
        val userText = buildTurnText(text, context)
        content.put(JSONObject().put("type", "text").put("text", userText))
        val messages = JSONArray().put(JSONObject().put("role", "developer").put("content", AgentInstructions.system))
        history.forEach { (role, message) -> messages.put(JSONObject().put("role", role).put("content", message)) }
        messages.put(JSONObject().put("role", "user").put("content", content))
        val body = JSONObject().put("model", model).put("max_tokens", 1024)
            .put("tools", TOOLS).put("messages", messages)
        val (code, raw) = withContext(Dispatchers.IO) { post(body) }
        if (code !in 200..299) {
            val detail = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrDefault(raw.take(300))
            out.emit(AgentResponse.Error("Muse API error $code: $detail"))
            return
        }
        val message = JSONObject(raw).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val reply = StringBuilder()
        if (message != null) {
            message.optString("content").takeIf { it.isNotBlank() && it != "null" }?.let { reply.append(it) }
            val calls = message.optJSONArray("tool_calls") ?: JSONArray()
            for (i in 0 until calls.length()) {
                val fn = calls.optJSONObject(i)?.optJSONObject("function") ?: continue
                if (fn.optString("name") != "device_action") continue
                val args = runCatching { JSONObject(fn.optString("arguments")) }.getOrDefault(JSONObject())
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
        if (reply.isNotBlank()) out.emit(AgentResponse.Text(reply.toString().trim()))
        history += "user" to userText
        history += "assistant" to reply.toString().ifBlank { "(no text)" }
        while (history.size > MAX_HISTORY) history.removeAt(0)
    }

    private fun post(body: JSONObject): Pair<Int, String> {
        val request = Request.Builder().url(URL).header("Authorization", "Bearer $apiKey")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { return it.code to (it.body?.string().orEmpty()) }
    }
}
