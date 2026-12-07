package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.gemini.GeminiUsage
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Gemini generation pass (EthelRedAi v42): EGM's half of the
 * :brain doll. In v41 EGM generation ran in the MAIN process
 * (BrainPlug → GeminiCoreClient, OkHttp defaults — no stated
 * timeouts, no dead-man layer, error strings delivered as if they
 * were answers). v42 gives the Gemini setup the doll treatment
 * too: this generation runs ONLY inside the :brain process
 * (BrainGeneration.generateEgm is its production caller), so a
 * Gemini-path hang or death dies in the doll — the keeper logs it,
 * resurrects the doll, and the pilot hears a stated fall.
 *
 * GENERATION ONLY, exactly like the ELM half: what returns is raw
 * text (the dispatcher's raw output, or the talker's prose).
 * Parsing, routing, gating and execution stay in the main process.
 *
 * NEVER THROWS. Every failure — no key, network error, HTTP error,
 * malformed body, empty reply — comes back as a stated
 * [Result.unavailableReason], which the main process delivers as
 * the explicit EGM UNAVAILABLE statement (ElmRouter). A Gemini
 * failure is never dressed up as an answer, and a local brain is
 * never substituted for it (the buttons law).
 *
 * Timeouts are stated, not inherited: [CONNECT_TIMEOUT_MS] to
 * connect, [READ_TIMEOUT_MS] to read — Flash Lite answers in
 * seconds; a call that cannot finish inside these bounds is a
 * stated fall, not a hang. (The keeper's 300 s request backstop in
 * Dolls still stands behind the whole doll call.)
 *
 * The transport is injected so the bench can drive every failure
 * mode without a network; production uses [HttpTransport].
 */
object GeminiGeneration {

    const val MODEL = "gemini-3.5-flash-lite"
    const val API_URL =
        "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"

    /** Stated bounds for one Gemini call (v42). */
    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 45_000

    /** One HTTP exchange's outcome: a status code and the raw body. */
    class HttpResult(val statusCode: Int, val body: String)

    /** The wire, injectable for the bench. Implementations may throw IOException on network failure. */
    fun interface Transport {
        @Throws(IOException::class)
        fun post(url: String, jsonBody: String, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResult
    }

    /** Production transport: HttpURLConnection with the stated timeouts. */
    object HttpTransport : Transport {
        override fun post(
            url: String, jsonBody: String, connectTimeoutMs: Int, readTimeoutMs: Int
        ): HttpResult {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.connectTimeout = connectTimeoutMs
                conn.readTimeout = readTimeoutMs
                conn.doOutput = true
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.readBytes()?.toString(Charsets.UTF_8) ?: ""
                return HttpResult(code, body)
            } finally {
                conn.disconnect()
            }
        }
    }

    /** One EGM pass's raw output — the same shape as the ELM half's, plus the unavailable reason. */
    class Result(
        val dispatcherRaw: String = "",
        val talkerText: String? = null,
        val dispatcherProse: String = "",
        /** Why Gemini could not answer this pass, in words — null when it answered. */
        val unavailableReason: String? = null
    )

    /** A parsed response body: the prose text, or why there is none. */
    class Parsed(val text: String?, val failureReason: String?)

    /**
     * The request body: GeminiCoreClient's payload shape (v39's,
     * unchanged) — the same system line, the prompt as the user
     * part. For the dispatch pass the prompt is BrainPrompts'
     * dispatcher prompt; for the talk pass it is the dashboard's
     * composed master prompt.
     */
    fun buildRequestBody(prompt: String): String {
        val systemContext =
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        return JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", "$systemContext\n\nUser: $prompt"))
                    })
                })
            })
        }.toString()
    }

    /**
     * Reads a Gemini response body into its text. Pure and
     * never-throwing: malformed JSON, a missing candidates array,
     * an empty parts list and blank text are each a stated failure,
     * never an exception and never an empty "answer".
     */
    fun parseResponseBody(body: String): Parsed {
        val root = try {
            JSONObject(body)
        } catch (error: Exception) {
            return Parsed(null, "Gemini's reply could not be read (malformed response)")
        }
        runCatching { GeminiUsage.note(root) }
        val text = try {
            val candidates = root.optJSONArray("candidates")
                ?: return Parsed(null, "Gemini answered with no candidates")
            if (candidates.length() == 0) {
                return Parsed(null, "Gemini answered with no candidates")
            }
            val parts = candidates.getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val out = StringBuilder()
            for (i in 0 until parts.length()) {
                out.append(parts.getJSONObject(i).optString("text"))
            }
            out.toString().trim()
        } catch (error: Exception) {
            return Parsed(null, "Gemini's reply could not be read (${error.message ?: "bad shape"})")
        }
        if (text.isBlank()) return Parsed(null, "Gemini answered with an empty reply")
        return Parsed(text, null)
    }

    /** The Teach lookup prompt (v43): a dictionary gloss, nothing else. */
    fun lookupPrompt(word: String): String =
        "You are Teach, the dictionary lookup for a small local agent who " +
            "keeps a learned book. Define the word or thing '" + word.trim() +
            "' in one or two plain sentences, suitable as a dictionary gloss. " +
            "Answer with the definition only — no preamble, no lists."

    /**
     * ONE Teach lookup call (v43, the apprenticeship): Gemini looks
     * a word up for the local agent. Same containment as every EGM
     * call — the stated timeouts, never throws, every failure a
     * stated [Result.unavailableReason]. The text returns as
     * [Result.talkerText]; shelving it (through the learn gate, in
     * the :shadow doll) is the caller's job, never this one's.
     */
    fun generateLookup(transport: Transport, apiKey: String?, word: String): Result {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return Result(unavailableReason = "no Gemini key saved")
        val http = try {
            transport.post(
                "$API_URL?key=$key", buildRequestBody(lookupPrompt(word)),
                CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS
            )
        } catch (error: IOException) {
            return Result(
                unavailableReason = "couldn't reach Gemini (${error.message?.take(70) ?: "network error"})"
            )
        } catch (error: Throwable) {
            return Result(
                unavailableReason = "the Gemini call failed (${error.message ?: error.toString()})"
            )
        }
        if (http.statusCode !in 200..299) {
            return Result(unavailableReason = "Gemini answered HTTP ${http.statusCode}")
        }
        val parsed = parseResponseBody(http.body)
        val text = parsed.text
            ?: return Result(unavailableReason = parsed.failureReason ?: "Gemini answered with an empty reply")
        return Result(talkerText = text)
    }

    /**
     * One EGM generation pass. Blocking; call on the doll's
     * handler thread. [phase] is BrainGeneration.PHASE_EGM_DISPATCH
     * or PHASE_EGM_TALK; any other value is treated as dispatch.
     * NEVER throws.
     */
    fun generate(
        transport: Transport,
        apiKey: String?,
        phase: String,
        command: String,
        talkPrompt: String
    ): Result {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return Result(unavailableReason = "no Gemini key saved")
        val isTalk = phase == BrainGeneration.PHASE_EGM_TALK
        val prompt = if (isTalk) talkPrompt else BrainPrompts.dispatcherPrompt(command)
        val http = try {
            transport.post("$API_URL?key=$key", buildRequestBody(prompt), CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS)
        } catch (error: IOException) {
            return Result(
                unavailableReason = "couldn't reach Gemini (${error.message?.take(70) ?: "network error"})"
            )
        } catch (error: Throwable) {
            return Result(
                unavailableReason = "the Gemini call failed (${error.message ?: error.toString()})"
            )
        }
        if (http.statusCode !in 200..299) {
            return Result(unavailableReason = "Gemini answered HTTP ${http.statusCode}")
        }
        val parsed = parseResponseBody(http.body)
        val text = parsed.text
            ?: return Result(unavailableReason = parsed.failureReason ?: "Gemini answered with an empty reply")
        return if (isTalk) {
            Result(talkerText = text)
        } else {
            val calls = FunctionCallBridge.parse(text)
            Result(
                dispatcherRaw = text,
                dispatcherProse = if (calls.isEmpty()) text.trim() else ""
            )
        }
    }

    // --- v44: the vision look + the bridge ask, in the doll -------------

    /**
     * The vision request body (v44): GeminiCoreClient's image
     * payload shape (v39's, unchanged) — the prompt text plus one
     * inline JPEG — built here so the look's Gemini call happens
     * inside the escort gateway like every other Gemini call.
     */
    fun buildVisionRequestBody(prompt: String, jpeg: ByteArray, eye: String, detailed: Boolean = false): String {
        // GeminiCoreClient's two system lines, verbatim: the plain
        // look, and the READ variant when the pilot wants the
        // picture read aloud.
        val systemContext = if (detailed)
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. The image is the latest still from $eye. " +
                "The pilot wants you to READ it. Read the text in the image faithfully, completely and in reading order, " +
                "as plain spoken prose with no markdown, skipping buttons, menus, status bars and ads. If part is cut off, say so at the end."
        else
            "SYSTEM: You are EthelRed, the onboard AI agent of ETHELREDAI. The image is the latest still " +
                "from $eye. Describe only what is visible; if unsure, say so. Keep it to one or two short sentences."
        // java.util.Base64 (API 26+, her minSdk) — the same bytes
        // android.util.Base64.NO_WRAP would produce, and readable
        // by the JVM bench.
        val encoded = java.util.Base64.getEncoder().encodeToString(jpeg)
        return JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", "$systemContext\n\nUser: $prompt"))
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", encoded)
                            })
                        })
                    })
                })
            })
        }.toString()
    }

    /**
     * ONE vision look (v44): a single still to Gemini, inside the
     * doll, under the same stated timeouts and never-throw
     * discipline as every EGM call. The main process keeps the
     * vision budget and the eye choice; this is generation only.
     */
    fun generateVision(
        transport: Transport, apiKey: String?, prompt: String,
        jpeg: ByteArray, eye: String, detailed: Boolean = false
    ): Result {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return Result(unavailableReason = "no Gemini key saved")
        if (jpeg.isEmpty()) return Result(unavailableReason = "no picture to look at")
        val http = try {
            transport.post(
                "$API_URL?key=$key", buildVisionRequestBody(prompt, jpeg, eye, detailed),
                CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS
            )
        } catch (error: IOException) {
            return Result(
                unavailableReason = "couldn't reach Gemini (${error.message?.take(70) ?: "network error"})"
            )
        } catch (error: Throwable) {
            return Result(
                unavailableReason = "the Gemini call failed (${error.message ?: error.toString()})"
            )
        }
        if (http.statusCode !in 200..299) {
            return Result(unavailableReason = "Gemini answered HTTP ${http.statusCode}")
        }
        val parsed = parseResponseBody(http.body)
        val text = parsed.text
            ?: return Result(unavailableReason = parsed.failureReason ?: "Gemini answered with an empty reply")
        return Result(talkerText = text)
    }

    /** The bridge brain wire's system line (GeminiBrain's contract, v39's wording). */
    const val BRIDGE_SYSTEM =
        "You are Ethel Red, speaking through the ladder seat of the EthelRedAi app.\n" +
            "The commander talks to you; the same app on the flight phone flies the drone; your flight actions reach it by Bluetooth (or the local agent door if you are on the flight phone) and pass through safety floors there — the pilot's own sticks always override you, and if the ladder phone dies the drone is caught safely.\n" +
            "Answer with ONE short spoken sentence, warm and direct, in character as Ethel.\n" +
            "If the commander asked you to DO a flight action, append exactly one final line in this exact form and nothing after it:\n" +
            "ACT:{\"cmd\":\"takeoff\"} — allowed cmd values: takeoff, land, rtl, arm, hover, calibrate, emergency (rtl = return home and land; the full manual set, same words the bridge carries)\n" +
            "or for a movement: ACT:{\"lr\":0,\"fb\":30,\"ud\":0,\"yaw\":0,\"ms\":1500} — sticks are -100..100 (lr left/right, fb forward/back, ud up/down, yaw turn), ms is how long, max 3000.\n" +
            "Use emergency ONLY if the commander explicitly says emergency or kill it. If you are unsure what he wants, do not emit an ACT line — ask."

    /** The bridge ask's request body: GeminiBrain.ask's payload shape (system_instruction + user part). */
    fun buildBridgeRequestBody(userText: String): String {
        return JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", BRIDGE_SYSTEM))
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", userText))
                    })
                })
            })
        }.toString()
    }

    /** The SuperMap assistant's system line (SuperMapScreen's, v39's wording). */
    const val MAP_SYSTEM =
        "You are SuperMap, a calm tow-truck navigation assistant. Answer only about the current route, map, GPS position, safety, and driving directions. Never invent a turn or claim GPS certainty. Keep replies under 40 words and suitable for Android text-to-speech."

    /** The map ask's request body: SuperMapAiClient's payload shape (system + generationConfig). */
    fun buildMapRequestBody(prompt: String): String {
        return JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", MAP_SYSTEM))
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", prompt))
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.35)
                put("maxOutputTokens", 1200)
            })
        }.toString()
    }

    /**
     * ONE map ask (v44): the SuperMap navigation assistant's
     * Gemini call, inside the doll and escorted, with its own
     * system line and generation config preserved.
     */
    fun generateMapAsk(transport: Transport, apiKey: String?, prompt: String): Result {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return Result(unavailableReason = "AI offline: add a Gemini key in Settings")
        val http = try {
            transport.post(
                "$API_URL?key=$key", buildMapRequestBody(prompt),
                CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS
            )
        } catch (error: IOException) {
            return Result(
                unavailableReason = "couldn't reach Gemini (${error.message?.take(70) ?: "network error"})"
            )
        } catch (error: Throwable) {
            return Result(
                unavailableReason = "the Gemini call failed (${error.message ?: error.toString()})"
            )
        }
        if (http.statusCode !in 200..299) {
            return Result(unavailableReason = "Gemini HTTP ${http.statusCode}")
        }
        val parsed = parseResponseBody(http.body)
        val text = parsed.text
            ?: return Result(unavailableReason = parsed.failureReason ?: "Gemini returned no text")
        return Result(talkerText = text)
    }

    /**
     * ONE bridge ask (v44): the ladder seat's Gemini call, moved
     * into the doll so it too rides the escort gateway. The raw
     * reply (with its ACT line, when she sends one) returns as
     * talkerText; GeminiBrain.parseReply in the main process
     * still reads the contract, and GeminiBrain.execute still
     * disposes it through the bridge gates — generation moved,
     * disposal did not.
     */
    fun generateBridgeAsk(transport: Transport, apiKey: String?, userText: String): Result {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return Result(unavailableReason = "no Gemini key saved")
        val http = try {
            transport.post(
                "$API_URL?key=$key", buildBridgeRequestBody(userText),
                CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS
            )
        } catch (error: IOException) {
            return Result(
                unavailableReason = "couldn't reach the brain (${error.message?.take(70) ?: "network error"})"
            )
        } catch (error: Throwable) {
            return Result(
                unavailableReason = "the Gemini call failed (${error.message ?: error.toString()})"
            )
        }
        if (http.statusCode !in 200..299) {
            return Result(unavailableReason = "the brain answered HTTP ${http.statusCode} — check the key and the signal")
        }
        val parsed = parseResponseBody(http.body)
        val text = parsed.text
            ?: return Result(unavailableReason = parsed.failureReason ?: "Gemini answered with an empty reply")
        return Result(talkerText = text)
    }
}
