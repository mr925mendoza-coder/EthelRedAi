package com.aztlan.antigravity.data.brain

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File

/**
 * The MediaPipe brain (EthelRedAi v40): a .task model — above all
 * the BUNDLED Gemma 3 270M IT talker — running entirely on the
 * phone through Google's MediaPipe LLM Inference API
 * (com.google.mediapipe:tasks-genai, the SAME artifact and version
 * Ethel already carries for vision, 0.10.14). This is ELM's
 * TALKER: it takes the Talker's open-conversation chair (Gemini's
 * former plug-in job) in ELM mode. Shadow-truth answers still come
 * from the deterministic Talker first — this brain is reached only
 * for open conversation, exactly like BrainPlug's Gemini path is.
 *
 * Ported from Tepeu 3D v12.x (OnDeviceLlmBrain), where the same
 * wrapper is field-proven on Mar's phone. Its shape comes from
 * Google's own LLM Inference samples (the official
 * mediapipe-samples "llm_inference" Android sample and the
 * developer guide):
 *   LlmInferenceOptions.builder().setModelPath(path)
 *       .setMaxTokens(1024).build() ->
 *   LlmInference.createFromOptions(context, options) ->
 *   llmInference.generateResponse(prompt) (synchronous).
 *
 * THE 270M CEILING (Mar's field verdict, 2026-12-05): the Gemma 3
 * 1B .task talker CRASHED Mar's phone; the 270M IT talker (~290 MB)
 * is the class that does not. Never bundle a 1B-class model here.
 *
 * CRASH CONTAINMENT (Tepeu v12.13, ported whole): every generation
 * is wrapped in BrainGuard — unavailable while the dead-man switch
 * is latched, beginAttempt before the native call, endAttempt when
 * the attempt ends with the process alive. The first generation
 * creates the inference session (model load), also inside the
 * guard. A native death leaves the marker at "attempting" and the
 * next launch turns this brain OFF instead of walking into the
 * same crash again.
 *
 * The inference session is created once and kept — model load is
 * the expensive part. A load failure is recorded (companion) so
 * "brain status" can quote it verbatim.
 *
 * v46 HARDENING (brain-death isolation): session creation gets ONE
 * clean retry with fresh options before the brain marks itself
 * failed — a transient native hiccup on first create no longer
 * retires the talker for the whole session. NOTE, stated plainly:
 * the pinned tasks-genai 0.10.14 artifact exposes NO backend /
 * delegate selector on LlmInferenceOptions (verified with javap
 * against the real classes.jar — there is no setPreferredBackend
 * and no Backend enum), so there is no GPU→CPU switch to add here;
 * the retry is the hardening the real artifact supports. The v45
 * field crash's black-box trace is still owed; this change does
 * NOT claim that crash is fixed.
 */
class MediaPipeTalkerBrain(context: Context?, private val modelFile: File?) : ElmBrain {

    private val appContext: Context? = context?.applicationContext

    private var inference: LlmInference? = null

    @Volatile
    private var initFailed: Boolean = false

    /** The dead-man switch tag for this brain's attempts. */
    private fun guardTag(): String =
        "MediaPipe (" + (modelFile?.name ?: "no model file") + ")"

    override fun id(): String = ElmRouter.PROVIDER_TALKER

    override fun label(): String = labelFor(modelFile)

    override fun isAvailable(): Boolean =
        // Cheap stat only — the model itself loads lazily on first
        // use, so asking this never blocks on a 300 MB load. The
        // dead-man switch also gates here.
        appContext != null && modelFile != null &&
            modelFile.isFile && modelFile.length() > 0 && !initFailed &&
            !BrainGuard.isDisabled()

    /** The inference session, created once (model load is the expensive part). */
    @Synchronized
    private fun ensureInference(): LlmInference {
        var current = inference
        if (current == null) {
            current = createSessionOnce()
            inference = current
        }
        return current
    }

    /**
     * One session creation, with ONE clean retry on failure (v46 —
     * see the class doc). A second failure propagates to
     * generate()'s catch, which records it and marks the brain
     * failed exactly as before.
     */
    private fun createSessionOnce(): LlmInference {
        fun buildOptions() = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile!!.absolutePath)
            .setMaxTokens(MAX_TOKENS)
            .build()
        val ctx = appContext ?: throw IllegalStateException("no application context")
        return try {
            LlmInference.createFromOptions(ctx, buildOptions())
        } catch (first: Throwable) {
            // Fresh options, fresh attempt — then let a real failure speak.
            LlmInference.createFromOptions(ctx, buildOptions())
        }
    }

    @Synchronized
    override fun generate(prompt: String): String {
        if (!isAvailable()) return ""
        // Dead-man switch (see the class doc).
        if (!BrainGuard.beginAttempt(guardTag())) return ""
        try {
            val text = ensureInference().generateResponse(prompt)
            BrainGuard.endAttempt(guardTag())
            return text?.trim() ?: ""
        } catch (error: Throwable) {
            BrainGuard.endAttempt(guardTag())
            // A model that fails to load or run must not take the job
            // down with it: mark unavailable and let the caller fall
            // through. The error itself is kept — "brain status"
            // quotes it verbatim.
            initFailed = true
            lastLoadError = error.message ?: error.toString()
            lastLoadErrorPath = modelFile?.absolutePath
            try {
                inference?.close()
            } catch (ignored: Throwable) {
            }
            inference = null
            if (error is Exception) throw error
            throw Exception(error.toString())
        }
    }

    companion object {
        /** Sizing from Google's samples and Tepeu's field proof. */
        const val MAX_TOKENS = 1024

        /** Last load/run failure, recorded for "brain status". */
        @Volatile
        private var lastLoadError: String? = null

        @Volatile
        private var lastLoadErrorPath: String? = null

        /** The recorded load error for this exact file, or null when none. */
        fun lastLoadErrorFor(file: File?): String? {
            if (file == null || lastLoadErrorPath == null) return null
            return if (file.absolutePath == lastLoadErrorPath) lastLoadError else null
        }

        /** The report label for a model file: "On-device LLM (<file name>)". */
        fun labelFor(file: File?): String =
            if (file == null) "ELM talker (on-device LLM)"
            else "On-device LLM (" + file.name + ")"
    }
}
