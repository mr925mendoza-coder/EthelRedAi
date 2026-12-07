package com.aztlan.antigravity.data.mission

import com.aztlan.antigravity.data.brain.BrainGeneration
import com.aztlan.antigravity.data.dolls.DollPayloads
import com.aztlan.antigravity.data.dolls.Dolls
import com.aztlan.antigravity.data.vision.VisionFrameSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64

/**
 * The LOOK step: ONE small camera still to Gemini 3.5 Flash Lite, using the same VisionFrameSource and
 * the same 40-per-session cap as the dashboard's "what do you see". A still is a description, not
 * obstacle avoidance, and the mission never treats it as proof that a path is clear.
 *
 * v44 THE WORK VAN: the Gemini call runs inside the :brain doll
 * (the EGM vision pass), escorted like every other Gemini call —
 * in v43 this object called GeminiCoreClient directly from the
 * main process, with the key in hand. v46: the key is read HERE,
 * in the main process (the drawer's one owner), and rides the
 * request to the doll; the budget and the still still live
 * here. The reply is the stated answer or the stated fall,
 * trimmed exactly as before.
 */
object MissionLook {
    suspend fun lookOnce(): String {
        val vs = VisionFrameSource
        if (vs.budgetLeft() <= 0) return "Vision limit for this session reached."
        // latestJpeg() reads a TextureView, which is main-thread only.
        val jpeg = withContext(Dispatchers.Main) { vs.latestJpeg() } ?: return "No camera picture available."
        vs.noteCall()
        return withContext(Dispatchers.IO) {
            val request = DollPayloads.ElmRequest()
            request.phase = BrainGeneration.PHASE_EGM_VISION
            request.command =
                "Describe anything that could be a hazard or a target in this drone camera still. Say what you cannot see."
            request.talkPrompt = "the drone's camera"
            request.imageBase64 = Base64.getEncoder().encodeToString(jpeg)
            // v46: the drawer's key rides the request — read here
            // in the main process (the drawer's one owner) through
            // the keeper's application context.
            request.geminiKey = Dolls.appContextOrNull()?.let { ctx ->
                try {
                    com.aztlan.antigravity.data.security.AiPreferenceRepository(ctx)
                        .getActiveApiKey()
                } catch (_: Throwable) {
                    null
                }
            } ?: ""
            val reply = try {
                Dolls.awaitBrainGeneration(request)
            } catch (_: Throwable) {
                null
            }
            val raw = reply?.let { BrainGeneration.fromPayload(it) }
            when {
                raw == null -> "The brain doll is down — no look this time."
                raw.guardDisabled -> "Her brains are off after a brain death — no look this time."
                !raw.talkerText.isNullOrBlank() -> raw.talkerText.take(300)
                else -> "EGM is unavailable: " + (raw.unavailableReason ?: "Gemini did not answer")
            }
        }
    }
}
