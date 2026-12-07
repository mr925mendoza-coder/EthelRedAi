package com.aztlan.antigravity.data.camera

import android.content.Context
import android.graphics.Bitmap
import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.drone.ActiveDrone
import com.aztlan.antigravity.data.drone.DroneFamily
import com.aztlan.antigravity.data.vision.VisionFrameSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the pilot or the AI agent can ask the camera to do. None of these move the drone. */
enum class CameraIntent { PHOTO, REC_START, REC_STOP, TILT_UP, TILT_DOWN }

/**
 * v1.4.19 "cameraman" layer: ONE place for photo, video and camera angle, used by the manual controller buttons,
 * the AI agent panel buttons and the AI agent's own words, for both drones.
 *
 *  - Tello: photo (a still from the live view) and video (the drone's own H.264 stream saved as MP4). The Tello camera is fixed.
 *  - LH-X77PRO (WiFi UAV door): photo and video from the live Wi-Fi picture. Camera angle: the manual lists it ONLY as remote
 *    keys 4 and 5. v1.4.26: over Wi-Fi it is the command byte's top two bits (0x80 up, 0x40 down), from turbodrone's tested adapter. NOT yet bench-verified on this airframe.
 *  - LH-X77PRO on the KY door (Fleet 0.1.16): the player draws into our own TextureView, so photo, recording and the AI look work there too (video view must be on screen).
 *
 * Camera actions are safe (they never touch the sticks, takeoff or land), so they run at once with no CONFIRM.
 * UNTESTED ON HARDWARE.
 */
object DroneCamera {

    const val MAX_RECORD_SECONDS = 600

    data class RecState(
        val recording: Boolean = false,
        val seconds: Int = 0,
        val source: String = "",
        val where: String = ""
    )

    private val _rec = MutableStateFlow(RecState())
    val rec: StateFlow<RecState> = _rec.asStateFlow()

    /** Messages the dashboard shows in its status line (recording saved, recording ended by itself ...). No replay. */
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    /** BENCH switch for the unverified LH-X77PRO tilt probe (KY door only). Off every time the app starts. */
    private val _tiltBench = MutableStateFlow(false)
    val tiltBench: StateFlow<Boolean> = _tiltBench.asStateFlow()
    fun setTiltBench(on: Boolean) { _tiltBench.value = on }

    /** Net tilt presses sent since the app started (up = +1, down = -1). The drone gives no tilt feedback: this is an ESTIMATE. */
    @Volatile var tiltEstimate: Int = 0
        private set

    @Volatile private var lastSaved: String = ""

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var h264: H264Mp4Recorder? = null
    private var bmpRec: BitmapMp4Recorder? = null
    private var frameJob: Job? = null
    private var timerJob: Job? = null

    // ------------------------------------------------------------------ photo

    /** Saves one still. Call on the MAIN thread (the Tello picture lives in a TextureView). */
    fun takePhoto(context: Context): String {
        val app = context.applicationContext
        val msg = when (ActiveDrone.family()) {
            DroneFamily.TELLO -> {
                val bmp: Bitmap? = VisionFrameSource.telloGrab?.invoke()
                if (bmp == null) "No camera picture yet. Open the CAMERA view and wait for the Tello video."
                else CameraMedia.savePhoto(app, bmp)
            }
            DroneFamily.LHX70 -> {
                val bmp: Bitmap? = VisionFrameSource.liveFrame()
                if (bmp == null) "No LH-X77PRO picture yet. Wait for the drone's video (on the KY lane the video view must be on screen)."
                else CameraMedia.savePhoto(app, bmp)
            }
            DroneFamily.NONE -> "No drone is connected. Open MANUAL and tap CONNECT first."
        }
        if (msg.startsWith("Photo saved")) lastSaved = msg.removePrefix("Photo saved: ").removePrefix("Photo saved in the app's Pictures folder: ")
        return msg
    }

    // ------------------------------------------------------------------ video

    fun isRecording(): Boolean = _rec.value.recording

    fun toggleVideo(context: Context): String =
        if (_rec.value.recording) stopVideo("pilot") else startVideo(context)

    /** Starts a recording. Call on the MAIN thread. Returns the message for the pilot. */
    fun startVideo(context: Context): String {
        val app = context.applicationContext
        return synchronized(lock) {
            if (_rec.value.recording) {
                "Already recording (${_rec.value.seconds} s). Stop it first to save the file."
            } else {
                when (ActiveDrone.family()) {
                    DroneFamily.TELLO -> startTello(app)
                    DroneFamily.LHX70 -> startLhx(app)
                    DroneFamily.NONE -> "No drone is connected. Open MANUAL and tap CONNECT first."
                }
            }
        }
    }

    private fun startTello(app: Context): String {
        val pilot = DroneHub.tello
        if (!pilot.state.value.videoStreaming)
            return "Video is not streaming yet. Open the CAMERA view and wait for the Tello picture, then start recording."
        val target = CameraMedia.openVideo(app) ?: return "Recording not started: ${CameraMedia.lastError}."
        val rec = H264Mp4Recorder(target, pilot.telloSps, pilot.telloPps, 960, 720)
        h264 = rec
        pilot.frameTap = { buf, len -> rec.onFrame(buf, len) }
        // If the Tello picture is closed (CAMERA view left), the file is finished cleanly instead of being cut off.
        pilot.onVideoStopped = { stopVideo("camera view closed") }
        begin("Tello", target.where)
        return "RECORDING started: Tello video, no sound. Say or tap stop to save it to ${target.where}."
    }

    private fun startLhx(app: Context): String {
        val wu = DroneHub.wifiUav
        val viaWifi = wu.state.value.connected
        val first = VisionFrameSource.liveFrame()
            ?: return "No LH-X77PRO picture yet. Wait for the drone's video, then start recording (on the KY lane the video view must be on screen)."
        val target = CameraMedia.openVideo(app) ?: return "Recording not started: ${CameraMedia.lastError}."
        val rec = BitmapMp4Recorder(target, first.width, first.height)
        val err = rec.start()
        if (err != null) {
            target.finish(false)
            return "Recording not started: $err."
        }
        bmpRec = rec
        frameJob = scope.launch {
            if (viaWifi) {
                wu.frame.collect { b -> if (b != null) rec.addFrame(b) }
            } else {
                // KY lane: the picture lives in a TextureView, so sample it (~15 fps) on the main thread.
                while (isActive) {
                    val b = withContext(Dispatchers.Main) { VisionFrameSource.liveFrame() }
                    if (b != null) rec.addFrame(b)
                    delay(66L)
                }
            }
        }
        begin("LH-X77PRO", target.where)
        return "RECORDING started: LH-X77PRO video, no sound. Say or tap stop to save it to ${target.where}."
    }

    private fun begin(source: String, where: String) {
        _rec.value = RecState(true, 0, source, where)
        timerJob?.cancel()
        timerJob = scope.launch {
            var secs = 0
            while (isActive) {
                delay(1000L)
                secs++
                val st = _rec.value
                if (!st.recording) return@launch
                _rec.value = st.copy(seconds = secs)
                val linkLost = when (st.source) {
                    "Tello" -> !DroneHub.tello.state.value.connected
                    else -> !DroneHub.wifiUav.state.value.connected && !DroneHub.ky.state.value.connected
                }
                if (linkLost) { stopVideo("drone link lost"); return@launch }
                if (secs >= MAX_RECORD_SECONDS) { stopVideo("${MAX_RECORD_SECONDS / 60} minute limit"); return@launch }
            }
        }
    }

    /** Stops and saves the recording. The file is finished in the background; the result arrives on [events]. */
    fun stopVideo(reason: String): String {
        val taken: Triple<RecState, H264Mp4Recorder?, BitmapMp4Recorder?>? = synchronized(lock) {
            val cur = _rec.value
            if (!cur.recording) {
                null
            } else {
                val t = Triple(cur, h264, bmpRec)
                h264 = null
                bmpRec = null
                _rec.value = RecState()
                t
            }
        }
        if (taken == null) return "Not recording."
        val st = taken.first
        val h = taken.second
        val b = taken.third
        DroneHub.tello.frameTap = null
        DroneHub.tello.onVideoStopped = null
        frameJob?.cancel(); frameJob = null
        timerJob?.cancel(); timerJob = null
        scope.launch {
            val ok = try { h?.stop() ?: b?.stop() ?: false } catch (_: Exception) { false }
            val msg = if (ok) {
                lastSaved = st.where
                "RECORDING saved ($reason, ${st.seconds} s): ${st.where}"
            } else {
                "Recording stopped ($reason) but nothing was captured, so no file was kept."
            }
            _events.tryEmit(msg)
        }
        return "Stopping the recording ($reason)… the saved file will be ${st.where}."
    }

    // ------------------------------------------------------------------ camera angle (LH-X77PRO)

    /**
     * LH-X77PRO camera angle. The manual gives this ONLY as remote keys 4 (down) and 5 (up). No Wi-Fi command is verified,
     * so by default this just says so. With the BENCH switch on and the KY door linked, it sends an UNVERIFIED probe.
     */
    fun tilt(up: Boolean): String {
        return when (ActiveDrone.family()) {
            DroneFamily.TELLO -> "The Tello's camera is fixed to the drone, so it cannot tilt. To see lower, fly the drone differently."
            DroneFamily.NONE -> "No drone is connected. Open MANUAL and tap CONNECT first."
            DroneFamily.LHX70 -> {
                if (DroneHub.wifiUav.state.value.connected) {
                    // v1.4.26: Wi-Fi UAV lane, the real command (turbodrone cmd-byte bits 6-7). No bench switch needed, works on the ground.
                    val bits = DroneHub.wifiUav.tiltPulse(up)
                    tiltEstimate += if (up) 1 else -1
                    "TILT ${if (up) "UP" else "DOWN"} sent (cmd bits 0x%02X). If the camera went the other way, say so (the two values swap in one place).".format(bits)
                } else if (_tiltBench.value && DroneHub.ky.state.value.connected) {
                    // Fleet 0.1.22: the old "probe" sent 06 01 / 06 02 — the Nov 27 evidence sheet
                    // established that command is the front/bottom LENS SWITCH, not tilt. It no
                    // longer rides under a tilt label; the bench switch now says what it does.
                    DroneHub.ky.cameraProbe(up)
                    "LENS SWITCH sent (06 ${if (up) "01" else "02"}): that is the front/bottom camera switch, NOT tilt. The KY protocol has no tilt command in any decompile we hold — tilt lives on the Wi-Fi UAV lane."
                } else {
                    "The LH-X77PRO camera tilts over the Wi-Fi UAV link. Connect on that lane first (MANUAL, CONNECT). On the KY lane there is no verified tilt command: use remote keys 4 (down) and 5 (up)."
                }
            }
        }
    }

    /** One-line camera state for the buttons and the AI prompt. */
    fun statusLine(): String {
        val st = _rec.value
        val rec = if (st.recording) "RECORDING ${st.seconds} s" else "not recording"
        val last = if (lastSaved.isNotEmpty()) ", last saved: $lastSaved" else ""
        return "$rec$last"
    }

    // ------------------------------------------------------------------ the AI agent's cameraman layer

    /**
     * Sent with every AI command while a drone is linked. Short on purpose.
     * The agent is the pilot AND the cameraman; it may only claim what the app reports.
     */
    fun promptCard(f: DroneFamily): String {
        if (f == DroneFamily.NONE) return ""
        val common = "ROLE: you are the pilot AND the cameraman. Safety first. Once the drone is stable, think like a cameraman: " +
            "tell the pilot about framing, height and distance, move slowly and smoothly for video, hold still for photos. " +
            "You control the camera directly: 'take a photo', 'start recording' and 'stop recording' run at once with no CONFIRM " +
            "(the app answers them before you do, so never say a photo or video happened unless the app reported it). " +
            "Video is saved without sound. To judge a shot you can look once through the camera when the pilot asks " +
            "(for example 'what do you see' or 'how is the framing'). "
        val specific = when (f) {
            DroneFamily.TELLO ->
                "TELLO CAMERA: fixed forward, no tilt. A photo is a still of the live view; video is the Tello's own stream saved as MP4, " +
                    "and recording needs the CAMERA view on screen. "
            DroneFamily.LHX70 ->
                "LH-X77PRO CAMERA: photo and video come from the live Wi-Fi picture (lower quality than the remote's own camera). " +
                    "The camera tilts up and down. 'tilt up' / 'tilt down' run at once over the Wi-Fi UAV link with no CONFIRM; " +
                    "never say the camera moved unless the app reported the tilt was sent. "
            else -> ""
        }
        return common + specific + "CAMERA STATE: " + statusLine() + ". "
    }

    private val negation = Regex("""\b(don'?t|do not|never|without|why|should|how (do|can|does|to))\b""")
    private val photoRx = Regex(
        """\b(take|snap|capture|grab|shoot|get|save) (me )?(a |an |another |one |the |some )?(photo|photos|picture|pictures|pic|pics|snapshot|snapshots|still|shot)\b|\b(photo|picture) (please|now)\b"""
    )
    private val stopRx = Regex(
        """\b(stop|end|finish|cut)\b.{0,20}\b(recording|record|video|filming|footage|camera|rolling)\b|\bthat'?s a wrap\b|^cut\W*\z"""
    )
    private val startRx = Regex(
        """\b(start|begin|roll|resume)\b.{0,20}\b(recording|record|video|filming|footage|camera)\b|\brecord\b.{0,20}\b(video|clip|this|it|footage|now|me)\b|\bfilm (this|it|me)\b|\bhit record\b|^record\W*\z"""
    )
    private val tiltDownRx = Regex(
        """\b(tilt|angle|aim|point)\b.{0,25}\b(down|downward|downwards|lower)\b|\b(camera|cam|lens|gimbal)\b.{0,25}\b(down|downward|downwards|lower)\b|\blower (the )?(camera|cam|lens)\b"""
    )
    private val tiltUpRx = Regex(
        """\b(tilt|angle|aim|point)\b.{0,25}\b(up|upward|upwards|higher)\b|\b(camera|cam|lens|gimbal)\b.{0,25}\b(up|upward|upwards|higher)\b|\braise (the )?(camera|cam|lens)\b"""
    )

    /** What camera action the pilot's words ask for, or null. Negated or "how do I ..." wording is NOT an action. */
    fun parse(text: String): CameraIntent? {
        val t = text.lowercase().trim()
        if (t.isEmpty() || negation.containsMatchIn(t)) return null
        if (stopRx.containsMatchIn(t)) return CameraIntent.REC_STOP
        if (startRx.containsMatchIn(t)) return CameraIntent.REC_START
        if (photoRx.containsMatchIn(t)) return CameraIntent.PHOTO
        val down = tiltDownRx.containsMatchIn(t)
        val up = tiltUpRx.containsMatchIn(t)
        if (down && !up) return CameraIntent.TILT_DOWN
        if (up && !down) return CameraIntent.TILT_UP
        return null
    }

    fun run(intent: CameraIntent, context: Context): String = when (intent) {
        CameraIntent.PHOTO -> takePhoto(context)
        CameraIntent.REC_START -> startVideo(context)
        CameraIntent.REC_STOP -> stopVideo("pilot")
        CameraIntent.TILT_UP -> tilt(true)
        CameraIntent.TILT_DOWN -> tilt(false)
    }

    /** The agent's words in, the camera action out. Returns the reply, or null when the words are not a camera action. MAIN thread. */
    fun handleCommand(text: String, context: Context): String? {
        val intent = parse(text) ?: return null
        return run(intent, context)
    }
}
