package com.aztlan.antigravity.agentvision.app

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.aztlan.antigravity.agentvision.camera.CameraCapture
import com.aztlan.antigravity.agentvision.core.AgentAction
import com.aztlan.antigravity.agentvision.core.AgentEvent
import com.aztlan.antigravity.agentvision.core.AgentProvider
import com.aztlan.antigravity.agentvision.core.AgentResponse
import com.aztlan.antigravity.agentvision.core.AgentSession
import com.aztlan.antigravity.agentvision.core.CaptureBus
import com.aztlan.antigravity.agentvision.core.PolicyDecision
import com.aztlan.antigravity.agentvision.core.UserConsentPolicy
import com.aztlan.antigravity.agentvision.interaction.InteractionExecutor
import com.aztlan.antigravity.agentvision.screen.ScreenCaptureService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ChatLine(val role: String, val text: String)
data class PendingApproval(val action: AgentAction, val result: CompletableDeferred<Boolean>)

/** Glue: owns the session, wires capture streams in, routes agent action requests through policy. */
object AgentRuntime {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var session: AgentSession? = null
    private val jobs = mutableListOf<Job>()
    private var camera: CameraCapture? = null
    private var textToSpeech: TextToSpeech? = null
    private var appContext: Context? = null

    val chat = MutableStateFlow<List<ChatLine>>(emptyList())
    val sessionState = MutableStateFlow(AgentSession.State.IDLE)
    val interactionEnabled = MutableStateFlow(false)
    /** "Let her tap and type": EthelRed may press buttons on the phone when you say "tap <button>", "go back", "type ...". Off by default. */
    val actionsEnabled = MutableStateFlow(false)
    val pendingApproval = MutableStateFlow<PendingApproval?>(null)
    val voiceRepliesEnabled = MutableStateFlow(true)
    val continuousVoiceEnabled = MutableStateFlow(false)

    private val policy = UserConsentPolicy(
        isEnabled = { interactionEnabled.value },
        approve = { askApproval(it) },
    )

    private fun log(role: String, text: String) {
        chat.value = (chat.value + ChatLine(role, text)).takeLast(200)
    }

    fun reportStatus(text: String) = log("system", text)

    fun startSession(provider: AgentProvider) {
        stopSession()
        val s = AgentSession(provider, scope)
        session = s
        jobs += scope.launch(start = CoroutineStart.UNDISPATCHED) { s.responses.collect { onResponse(it) } }
        jobs += scope.launch(start = CoroutineStart.UNDISPATCHED) { s.state.collect { sessionState.value = it } }
        jobs += scope.launch(start = CoroutineStart.UNDISPATCHED) { CaptureBus.frames.collect { s.send(AgentEvent.Frame(it)) } }
        s.start()
        log("system", "Session started with ${provider.name}")
    }

    fun stopSession() {
        session?.stop()
        session = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        sessionState.value = AgentSession.State.IDLE
    }

    private val oneWordCommands = setOf("stop", "land", "takeoff", "emergency", "cancel", "hover", "back", "home", "calibrate", "arm", "abort", "wait", "launch")
    private var lastVoiceText = ""
    private var lastVoiceAt = 0L

    /** Continuous voice: a mic hears noise and half sentences, and every call costs credits. One word only counts if it is a command; repeats within 2.5 s are dropped. */
    fun sendVoiceText(text: String) {
        val t = text.trim()
        val low = t.lowercase().trim { !it.isLetter() }
        val words = t.split(Regex("\\s+")).count { it.isNotBlank() }
        if (words < 2 && low !in oneWordCommands) return
        val now = System.currentTimeMillis()
        if (low == lastVoiceText && now - lastVoiceAt < 2500L) return
        lastVoiceText = low; lastVoiceAt = now
        sendUserText(t)
    }

    /** Everything the pilot says (typed, Talk, continuous voice, bubble) goes to the ONE EthelRed on the dashboard. */
    fun sendUserText(text: String) {
        log("you", text)
        if (!com.aztlan.antigravity.data.brain.EthelRedBus.say(text)) {
            log("system", "EthelRed is not running. Open ETHELREDAI (the dashboard) first.")
        }
    }

    /** Screen text goes to EthelRed as read-only context (see EthelRedBus.screenContext). No second agent, no actions. */
    fun sendAccessibilityContext(text: String) {
        com.aztlan.antigravity.data.brain.EthelRedBus.noteScreen(text)
    }

    private fun onResponse(r: AgentResponse) {
        when (r) {
            is AgentResponse.Text -> {
                log("agent", r.text)
                if (voiceRepliesEnabled.value) speakReply(r.text)
            }
            is AgentResponse.Error -> log("error", r.message)
            is AgentResponse.ActionRequest -> handleAction(r.action)
        }
    }

    fun initializeSpeech(ctx: Context) {
        if (textToSpeech != null) return
        appContext = ctx.applicationContext
        textToSpeech = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) textToSpeech?.language = java.util.Locale.getDefault()
            else log("system", "Android voice output is unavailable on this device.")
        }
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                appContext?.let { VoiceListeningService.resumeAfterSpeech(it) }
            }
            override fun onError(utteranceId: String?) {
                appContext?.let { VoiceListeningService.resumeAfterSpeech(it) }
            }
        })
    }

    private fun speakReply(text: String) {
        scope.launch(Dispatchers.Main) {
            appContext?.let { VoiceListeningService.pauseForSpeech(it) }
            textToSpeech?.speak(text.take(2500), TextToSpeech.QUEUE_FLUSH, null, "agent-reply-${System.currentTimeMillis()}")
        }
    }

    fun shutdownSpeech() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        appContext = null
    }

    fun startContinuousVoice(ctx: Context) {
        // No second voice: EthelRed answers and speaks on the dashboard; the mic pauses while she talks.
        VoiceListeningService.start(ctx.applicationContext)
    }

    fun stopContinuousVoice(ctx: Context) {
        VoiceListeningService.stop(ctx.applicationContext)
    }

    private fun handleAction(a: AgentAction) {
        scope.launch {
            log("agent", "wants to ${a.describe()}")
            val result = when (val d = policy.evaluate(a)) {
                is PolicyDecision.Allow -> withContext(Dispatchers.Main) { InteractionExecutor.execute(a) }
                is PolicyDecision.Deny -> "Denied: ${d.reason}"
            }
            log("system", result.take(500))
            session?.send(AgentEvent.Context("Result of ${a.type}: $result"))
        }
    }

    private suspend fun askApproval(a: AgentAction): Boolean {
        val d = CompletableDeferred<Boolean>()
        pendingApproval.value = PendingApproval(a, d)
        return try {
            withTimeoutOrNull(30_000) { d.await() } ?: false
        } finally {
            pendingApproval.value = null
        }
    }

    fun startCamera(ctx: Context, owner: LifecycleOwner, previewView: PreviewView? = null) {
        camera?.stop()
        camera = CameraCapture(ctx.applicationContext).also {
            it.start(owner, previewView) { t -> log("error", "Camera: ${t.message}") }
        }
    }

    fun stopCamera() {
        camera?.stop()
        camera = null
    }

    fun startScreen(ctx: Context, resultCode: Int, data: Intent) = ScreenCaptureService.start(ctx, resultCode, data)
    fun stopScreen(ctx: Context) = ScreenCaptureService.stop(ctx)

    /** The emergency stop: session, camera, screen sharing and interaction, all at once. */
    fun stopAll(ctx: Context) {
        stopSession()
        stopCamera()
        stopScreen(ctx)
        stopContinuousVoice(ctx)
        interactionEnabled.value = false
        actionsEnabled.value = false
        log("system", "Everything stopped.")
    }
}
