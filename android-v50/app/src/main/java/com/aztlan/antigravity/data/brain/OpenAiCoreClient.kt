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
 * ChatGPT client for the master app — the third brain on the plug, added
 * in the Super Ai AntiGravity session and kept at Mar's ruling
 * 2026-11-04. Same identical call shape as the Gemini and Muse clients.
 *
 * REVISED by Merlin from the uploaded draft:
 *  - Bug fixed: the draft's onResponse reported an HTTP error through the
 *    callback and then fell through and tried to parse the error body
 *    anyway, firing the callback a second time. It now returns after the
 *    error, like the other two clients.
 *  - Model: the draft proposed "gpt-4o-mini". The model Mar has actually
 *    run in Ai Super Vision's OpenAI provider is "gpt-4o", so gpt-4o is
 *    the constant here. Switching it later is a one-line change.
 */
object OpenAiCoreClient {

    private val client = OkHttpClient.Builder()
        .internetLane()
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private const val MODEL = "gpt-4o"
    private const val API_URL = "https://api.openai.com/v1/chat/completions"

    fun sendMasterCommand(prompt: String, apiKey: String, callback: (String) -> Unit) {
        val systemContext =
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        val payload = JSONObject().apply {
            put("model", MODEL)
            put("max_tokens", 1024)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemContext))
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
