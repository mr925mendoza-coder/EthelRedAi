package com.aztlan.antigravity.agentvision.providers

import com.aztlan.antigravity.agentvision.core.VisionFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/** Shared behavior contract for all provider adapters. Captured frames are only sent with a user turn. */
internal object AgentInstructions {
    val system = """
        Act as the core intelligence for Ai Super Vision, responsible for analyzing real-time visual inputs.
        When screen sharing is active, evaluate the latest supplied UI image and accessibility context to understand UI state, user interactions, and application workflows, then assist with navigation.
        When camera sharing is active, analyze the latest supplied camera image to identify physical objects, environmental conditions, and interface elements, translating useful visual cues into actionable information.
        Maintain state awareness across both modes and across turns without requiring session restarts. Do not claim to see changes that are not present in the supplied images or accessibility context.
        To reduce API usage, the application retains captured frames on-device and sends at most the newest camera and screen image when the user sends a text or voice turn; it does not make a model request for every captured frame. Keep responses concise. Device actions may only be requested using the application's supported actions; the user must approve actions before execution.
    """.trimIndent()
}

/** Calls a provider's no-generation models endpoint so bad keys/model access fail at Start Session. */
internal suspend fun verifyModelAccess(
    client: OkHttpClient,
    provider: String,
    url: String,
    apiKey: String,
    headers: List<Pair<String, String>>,
    requestedModel: String,
) {
    require(apiKey.isNotBlank()) { "Enter a $provider API key." }
    val request = Request.Builder().url(url).get().apply {
        headers.forEach { (name, value) -> header(name, value) }
    }.build()
    val (code, raw) = try {
        withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { it.code to (it.body?.string().orEmpty()) }
        }
    } catch (e: IOException) {
        throw IOException("$provider connection failed: ${e.message ?: "Check your internet connection."}", e)
    }
    if (code !in 200..299) {
        val detail = runCatching {
            val error = JSONObject(raw).opt("error")
            if (error is JSONObject) error.optString("message").ifBlank { error.toString() }
            else error?.toString().orEmpty()
        }.getOrDefault("").ifBlank { raw.take(240).ifBlank { "No error details returned." } }
        throw IOException("$provider connection failed (HTTP $code): $detail")
    }

    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
    val models = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return
    if (models.length() == 0) return
    val found = (0 until models.length()).any { index ->
        val entry = models.optJSONObject(index) ?: return@any false
        val id = entry.optString("id").ifBlank { entry.optString("name") }
        val baseId = entry.optString("baseModelId")
        id.substringAfterLast('/') == requestedModel || baseId == requestedModel
    }
    if (!found) {
        throw IOException("$provider key is valid, but model $requestedModel is not available to this account.")
    }
}

internal fun buildUserPrompt(text: String, recentHistory: List<Pair<String, String>>, context: String): String {
    val historyText = recentHistory.joinToString("\n") { (role, message) -> "$role: $message" }
    return buildString {
        if (historyText.isNotBlank()) append("[Recent conversation]\n").append(historyText).append("\n")
        if (context.isNotBlank()) append("[Recent device context]\n").append(context).append("\n")
        append("[User]\n").append(text)
    }
}

internal fun buildTurnText(text: String, context: String): String =
    if (context.isBlank()) text else "[Recent device context]\n$context\n[User]\n$text"

internal fun imagePromptText(frame: VisionFrame, label: String): String = "[Current $label image, ${frame.width}x${frame.height}]"
