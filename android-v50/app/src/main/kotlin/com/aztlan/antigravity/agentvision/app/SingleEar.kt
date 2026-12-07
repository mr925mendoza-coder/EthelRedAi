package com.aztlan.antigravity.agentvision.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * THE ONE EAR (EthelRedAi v46 — Mar's field finding, 2026-12-06):
 * through v45 the app owned TWO SpeechRecognizers —
 * MasterDashboardActivity's (the dashboard mic + hands-free loop)
 * and VoiceListeningService's (the senses' continuous-voice
 * toggle). Android grants the recognizer to ONE client; the loser
 * gets ERROR_CLIENT (code 5) — the exact "speech recognition
 * failed (code 5)" line in Mar's 2026-12-06 19:02 field film.
 *
 * From v46 there is exactly ONE recognizer in the app, owned by
 * the dashboard. This object is the GATE the senses' toggle now
 * flips instead of building a rival recognizer:
 *   - [gateOpen] — continuous listening is requested (the
 *     VoiceListeningService's start/stop, which now only keeps
 *     the foreground notification and this gate);
 *   - [pausedForSpeech] — Ethel is speaking (AgentRuntime's TTS
 *     pause/resume), so the ear waits rather than hearing her.
 * The dashboard's recognizer observes the gate and keeps the ear
 * open while it is open — the same restart discipline its
 * hands-free AI loop already used, now driven by [shouldRestart].
 *
 * The decision is pure so the bench can pin it.
 */
object SingleEar {

    private val _gateOpen = MutableStateFlow(false)
    /** Continuous listening requested by the senses' voice toggle. */
    val gateOpen: StateFlow<Boolean> = _gateOpen.asStateFlow()

    private val _pausedForSpeech = MutableStateFlow(false)
    /** True while Ethel herself is speaking — the ear waits. */
    val pausedForSpeech: StateFlow<Boolean> = _pausedForSpeech.asStateFlow()

    fun setGateOpen(open: Boolean) {
        _gateOpen.value = open
        if (!open) _pausedForSpeech.value = false
    }

    fun setPausedForSpeech(paused: Boolean) {
        _pausedForSpeech.value = paused
    }

    /** After this many consecutive mic errors the ear rests until something changes. */
    const val ERROR_REST_THRESHOLD = 3

    /**
     * Should the single owner (re)start listening right now?
     * Only when the gate is open, she is not speaking, the ear is
     * not paused for her speech, it is not already listening, and
     * the error streak has not put it to rest.
     */
    fun shouldRestart(
        continuousOpen: Boolean,
        paused: Boolean,
        listening: Boolean,
        speaking: Boolean,
        consecutiveErrors: Int
    ): Boolean =
        continuousOpen && !paused && !listening && !speaking &&
            consecutiveErrors < ERROR_REST_THRESHOLD
}
