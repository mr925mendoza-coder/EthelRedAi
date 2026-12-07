package com.aztlan.antigravity.data.brain

import com.aztlan.ethelredai.fleet.BuildConfig
import com.aztlan.antigravity.data.dolls.DollPayloads
import com.aztlan.antigravity.data.dolls.Dolls

/** The app's single supported AI brain. */
enum class Brain { GEMINI }

/**
 * Routes every text request to Gemini 3.5 Flash Lite.
 *
 * v44 THE WORK VAN: the call itself now runs inside the :brain
 * doll (the EGM talk pass), so the screen-note fallback rides
 * the escort gateway like every other Gemini call — in v43 this
 * plug called GeminiCoreClient directly in the main process.
 * The callback contract is unchanged (it fires on a background
 * thread; callers already deliver on the UI thread themselves),
 * and the no-key line is still answered here, in the same words.
 * GeminiCoreClient remains in the tree for reference; no
 * production path calls it anymore.
 */
object BrainPlug {
    @Volatile
    var active: Brain = Brain.GEMINI

    @Volatile
    var activeApiKey: (() -> String?)? = null

    fun configure(apiKeyProvider: () -> String?) {
        activeApiKey = apiKeyProvider
    }

    fun sendMasterCommand(prompt: String, callback: (String) -> Unit) {
        val key = (activeApiKey?.invoke() ?: BuildConfig.GEMINI_API_KEY).trim()
        if (key.isEmpty()) {
            callback("I can still fly and talk locally, but the smart-answer step goes through Gemini and no key is saved yet. Open SETTINGS → AGENT and paste your Gemini 3.5 Flash Lite key, then ask again.")
            return
        }
        Thread {
            val request = DollPayloads.ElmRequest()
            request.phase = BrainGeneration.PHASE_EGM_TALK
            request.command = ""
            request.talkPrompt = prompt
            // v46: the key this plug already holds (read from the
            // drawer in main by the configured provider) rides the
            // request — the doll never opens the drawer.
            request.geminiKey = key
            val reply = try {
                Dolls.awaitBrainGeneration(request)
            } catch (_: Throwable) {
                null
            }
            val raw = reply?.let { BrainGeneration.fromPayload(it) }
            callback(
                when {
                    raw == null ->
                        "The brain doll is down — its keeper is resurrecting it. Ask again in a moment."
                    raw.guardDisabled ->
                        "Her brains are off after a brain death — say 'reset brain' to re-enable them."
                    !raw.talkerText.isNullOrBlank() -> raw.talkerText
                    else ->
                        "EGM is unavailable: " + (raw.unavailableReason ?: "Gemini did not answer")
                }
            )
        }.apply { isDaemon = true; name = "brainplug-egm-talk" }.start()
    }
}
