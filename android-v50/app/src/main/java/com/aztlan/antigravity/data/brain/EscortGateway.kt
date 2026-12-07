package com.aztlan.antigravity.data.brain

import android.content.Context
import android.util.Log
import com.aztlan.antigravity.data.dolls.RecipeDollClient
import com.aztlan.antigravity.data.shadow.RunRecipes
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * THE ESCORT GATEWAY (EthelRedAi v44 — Mar's work van).
 *
 * Mar's design: "In every place in the app where there is a
 * Gemini call, we put that little apprentice clone of the local
 * LM that goes everywhere with the Gemini API key so it learns
 * how to do the run." This object is that clone's seat — the ONE
 * gateway every Gemini generation in the app passes through:
 *
 *   - EGM dispatch + talk passes — BrainGeneration.generateEgm
 *   - Teach lookups — BrainGeneration.generateTeachLookup
 *   - the vision "look" (dashboard + mission) — the EGM vision phase
 *   - the dashboard screen-note fallback — the EGM talk phase
 *   - the bridge brain wire (GeminiBrain.ask) — the bridge-ask phase
 *   - the Ai Super Vision Gemini provider — escorted by report:
 *     its session/Interactions-API semantics stay its own, but
 *     every run it makes is REPORTED here (BrainService's
 *     MSG_ESCORT_RECORD) and recorded by this same gateway.
 *
 * All of those live in, or report into, the :brain doll, where
 * both brains' generation already lives (v42). On each call the
 * gateway builds ONE compact run recipe (RunRecipes.draft — the
 * redaction law and the trims live there, in the one place every
 * recipe passes through) and hands it to the Shadow's recipe
 * book through RecipeDollClient.
 *
 * THE ESCORT LAW: recording NEVER blocks, alters, delays or can
 * crash the call it rides on. The hand-off runs on this object's
 * own single thread, after the generation has already returned;
 * every failure is swallowed to the log. A recipe that cannot be
 * delivered is dropped, stated in the log — the run itself is
 * already home.
 */
object EscortGateway {

    private const val TAG = "EscortGateway"

    /** Intent tags — the recipe book's vocabulary (FLAT_FILE_SCHEMA.md §5). */
    const val INTENT_EGM_DISPATCH = "egm_dispatch"
    const val INTENT_EGM_TALK = "egm_talk"
    const val INTENT_TEACH_LOOKUP = "teach_lookup"
    const val INTENT_VISION_LOOK = "vision_look"
    const val INTENT_BRIDGE_ASK = "bridge_ask"
    const val INTENT_SUPERVIZ = "superviz_turn"
    const val INTENT_MAP_ASK = "map_ask"

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "escort-gateway").apply { isDaemon = true }
    }

    /**
     * Records one finished Gemini run. Call AFTER the generation
     * returns, with its outcome in hand. Never throws, never
     * blocks the caller beyond building the recipe draft.
     */
    fun recordRun(
        context: Context,
        intent: String,
        rawInputs: String,
        steps: List<String>,
        answered: Boolean,
        reason: String?,
        pointer: String?
    ) {
        try {
            val recipe = RunRecipes.draft(
                System.currentTimeMillis(), intent, rawInputs,
                steps, answered, reason ?: "", pointer ?: "", "gemini"
            )
            dispatch(context, recipe.toJson().toString())
        } catch (error: Throwable) {
            Log.i(TAG, "escort: recipe draft failed (${error.message}) — the run stands")
        }
    }

    /**
     * Records a run REPORTED from the main process (the Ai Super
     * Vision provider's turns, BrainService MSG_ESCORT_RECORD).
     * The draft is rebuilt here through RunRecipes.draft, so a
     * reported recipe passes the same redaction law as a native
     * one — the reporter cannot smuggle an unscrubbed payload
     * into the book. Never throws.
     */
    fun recordReported(context: Context, draftJson: String) {
        try {
            val json = JSONObject(draftJson)
            val steps = mutableListOf<String>()
            val array = json.optJSONArray("steps")
            if (array != null) {
                for (i in 0 until array.length()) steps.add(array.optString(i, ""))
            }
            val recipe = RunRecipes.draft(
                System.currentTimeMillis(),
                json.optString("intent", INTENT_SUPERVIZ),
                json.optString("inputs", ""),
                steps,
                json.optBoolean("answered", false),
                json.optString("reason", ""),
                json.optString("pointer", ""),
                "gemini"
            )
            dispatch(context, recipe.toJson().toString())
        } catch (error: Throwable) {
            Log.i(TAG, "escort: reported recipe unreadable (${error.message}) — dropped")
        }
    }

    private fun dispatch(context: Context, recipeJson: String) {
        val appContext = context.applicationContext ?: context
        // v47 THE MUTE LAW, the work van's side: the van's recipes
        // are filings on the GEMINI ear (Teach's road). While that
        // ear is muted in Settings → COUNCIL, the van files
        // nothing — the run itself stands, exactly as a failed
        // delivery leaves it standing; only the filing pauses.
        try {
            val repo = com.aztlan.antigravity.data.security.AiPreferenceRepository(appContext)
            if (!repo.councilEarOpen(com.aztlan.antigravity.data.council.CouncilChannels.GEMINI)) {
                Log.i(TAG, "escort: the GEMINI ear is muted — the recipe was not filed (the run stands)")
                return
            }
        } catch (error: Throwable) {
            Log.i(TAG, "escort: the council state could not be read (${error.message}) — the recipe files as before")
        }
        executor.execute {
            val delivered = RecipeDollClient.recordRecipe(appContext, recipeJson)
            if (!delivered) {
                Log.i(TAG, "escort: the recipe could not reach the Shadow's book — dropped, the run stands")
            }
        }
    }
}
