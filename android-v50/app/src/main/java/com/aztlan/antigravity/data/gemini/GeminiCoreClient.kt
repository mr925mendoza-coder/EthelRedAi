package com.aztlan.antigravity.data.gemini

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import com.aztlan.antigravity.data.net.NetworkLanes
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Single Gemini client for the master app. Same shape as the Read Me —
 * one object, one callback-based call — with its two killers fixed:
 *
 *  FIX 1 (would not compile): the Read Me used JSONArray without importing
 *  org.json.JSONArray -> "unresolved reference: JSONArray".
 *
 *  FIX 2 (would crash on first use): the Read Me ran a blocking
 *  `execute()` inside this function, and the dashboard calls it from the
 *  send button's click handler — the Android main thread. Android kills
 *  that with NetworkOnMainThreadException. The call now goes out with
 *  OkHttp's async `enqueue`; the callback fires on a background thread
 *  when the answer lands.
 */
object GeminiCoreClient {

    private val client = NetworkLanes.newInternetClient()

    // Google's model identifier is "flash-lite", not "flash-light".
    // The old spelling caused Google's generateContent endpoint to return 404.
    private const val MODEL = "gemini-3.5-flash-lite"
    private const val API_URL =
        "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"

    fun sendMasterCommand(prompt: String, apiKey: String, callback: (String) -> Unit) {
        val systemContext =
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        val payload = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", "$systemContext\n\nUser: $prompt"))
                    })
                })
            })
        }
        val request = Request.Builder()
            .url("$API_URL?key=$apiKey")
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
                        callback("Gemini error ${it.code}: ${detail.ifBlank { it.message }}")
                        return
                    }
                    try {
                        val body = it.body?.string() ?: ""
                        runCatching { GeminiUsage.note(JSONObject(body)) }
                        val text = JSONObject(body)
                            .getJSONArray("candidates")
                            .getJSONObject(0)
                            .getJSONObject("content")
                            .getJSONArray("parts")
                            .getJSONObject(0)
                            .getString("text")
                        callback(text)
                    } catch (e: Exception) {
                        callback("Error: ${e.message}")
                    }
                }
            }
        })
    }

    /**
     * Same Gemini 3.5 Flash Lite model, same key, with one small JPEG still attached. Used by the
     * SuperViz-style "look" feature. Never switches model: image cost is kept down by the caller
     * (small stills, only on request, per-session cap) and not by changing models.
     */
    fun sendMasterCommandWithImage(prompt: String, jpeg: ByteArray, apiKey: String, callback: (String) -> Unit) =
        sendMasterCommandWithImage(prompt, jpeg, apiKey, "the drone's camera", callback)

    /**
     * Fleet 0.1.14: same model, same key, but the still can come from any of the pilot's
     * eyes — the drone camera, the phone's own camera, or the phone's screen — and the
     * model is told which eye it is looking through.
     */
    fun sendMasterCommandWithImage(prompt: String, jpeg: ByteArray, apiKey: String, eye: String, callback: (String) -> Unit, detailed: Boolean = false) {
        val systemContext = if (detailed)
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. The image is the latest still from $eye. " +
                "The pilot wants you to READ it. Read the text in the image faithfully, completely and in reading order, " +
                "as plain spoken prose with no markdown, skipping buttons, menus, status bars and ads. If part is cut off, say so at the end."
        else
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. The image is the latest still " +
                "from $eye. Describe only what is visible; if unsure, say so. Keep it to one or two short sentences."
        val payload = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", "$systemContext\n\nUser: $prompt"))
                        put(JSONObject().put("inline_data", JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))))
                    })
                })
            })
        }
        val request = Request.Builder()
            .url("$API_URL?key=$apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { callback("Error: ${e.message}") }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        val detail = it.body?.string()?.take(500).orEmpty()
                        callback("Gemini error ${it.code}: ${detail.ifBlank { it.message }}")
                        return
                    }
                    try {
                        val body = it.body?.string() ?: ""
                        runCatching { GeminiUsage.note(JSONObject(body)) }
                        callback(JSONObject(body).getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text"))
                    } catch (e: Exception) { callback("Error: ${e.message}") }
                }
            }
        })
    }
}
