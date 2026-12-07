package com.aztlan.antigravity.data.brain

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import com.aztlan.antigravity.data.net.NetworkLanes
import com.aztlan.antigravity.data.net.NetworkLanes.internetLane
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Muse client for the master app — the second brain on the plug, added at
 * Mar's ruling 2026-11-04 (brains for now: Gemini 3.5 Flash Lite + Muse,
 * the two he holds API keys for).
 *
 * Same shape as GeminiCoreClient on purpose: one object, one
 * callback-based call, async OkHttp `enqueue` (never a blocking call on
 * the main thread). The dashboard and the intent bridge cannot tell which
 * brain answered — that is the plug.
 *
 * Endpoint and model are NOT guesses: they are lifted from the Muse
 * provider Mar already runs in Ai Super Vision
 * (com.agentvision.providers.MuseProvider, v2-Bubble voice-mode source):
 * Meta Model API, https://api.meta.ai/v1/chat/completions,
 * model "muse-spark-1.3", Bearer key in the Authorization header.
 */
object MuseCoreClient {

    private val client = OkHttpClient.Builder()
        .internetLane()
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private const val MODEL = "muse-spark-1.3"
    private const val API_URL = "https://api.meta.ai/v1/chat/completions"

    fun sendMasterCommand(prompt: String, apiKey: String, callback: (String) -> Unit) {
        val systemContext =
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        val payload = JSONObject().apply {
            put("model", MODEL)
            put("max_tokens", 1024)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "developer").put("content", systemContext))
                put(JSONObject().put("role", "user").put("content", prompt))
            })
        }
        val request = Request.Builder()
            .url(API_URL)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback("Error: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        val detail = it.body?.string()?.take(500).orEmpty()
                        callback("AI error ${it.code}: ${detail.ifBlank { it.message }}")
                        return
                    }
                    try {
                        val body = it.body?.string() ?: ""
                        val text = JSONObject(body)
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        callback(text)
                    } catch (e: Exception) {
                        callback("Error: ${e.message}")
                    }
                }
            }
        })
    }
}
