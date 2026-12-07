package com.aztlan.antigravity.data.vision.agent

import android.content.Context
import com.aztlan.antigravity.data.vision.VisionFrameSource
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fleet 0.1.24 — REDEYE LOCAL VISION AGENT (Pilot Intelligence, phase 1).
 *
 * The small, local vision-and-control agent from the architect's brief: it
 * does NOT think in paragraphs. It recognises a PERSON on-device, tracks
 * them, and reports where they are (left / right / near / far). No Gemini
 * calls, no cloud, no internet, no recording — frames are processed in
 * memory and dropped.
 *
 * Pipeline: VisionFrameSource.liveFrame() (the active pilot's drone camera,
 * the same door photo/record/AI-look use) -> EfficientDet-Lite0 INT8 via
 * MediaPipe Tasks Vision (assets/person_detector.tflite, Apache-2.0 model
 * card) at ~5 Hz, frames downscaled to <=480 px wide -> ByteTracker
 * (ByteTrack two-stage association + OC-SORT observation re-anchoring,
 * Kotlin implementation in ByteTracker.kt) -> the followed track.
 *
 * The followed track is the track nearest frame centre (the pilot's
 * subject); [followedSteering] expresses it in the same units FollowMe's
 * loop already flies: centre error -1..1 and person height ratio.
 *
 * If the detector cannot start (model/runtime missing), [detectorReady] is
 * false and FollowMe falls back to its existing tracker — the agent never
 * takes the eye away, it only upgrades it when it is truly running.
 */
object LocalVisionAgent {

    private const val MODEL_ASSET = "person_detector.tflite"
    private const val LOOP_MS = 200L              // ~5 Hz detection, per the brief's A14 budget
    private const val MAX_FRAME_W = 480           // downscale before inference (A14 thermal/CPU budget)

    data class AgentState(
        val running: Boolean = false,
        val detectorReady: Boolean = false,
        val trackId: Int = -1,
        val score: Float = 0f,
        val people: Int = 0,
        val frameW: Int = 0,
        val frameH: Int = 0,
        val lastFrameAt: Long = 0L,
        /** Fleet 0.1.30 load-shed: rounds skipped because inference overran — the eye slowing down on purpose so it cannot starve the sticks. */
        val shedRounds: Int = 0,
        val note: String = ""
    )

    private val _state = MutableStateFlow(AgentState())
    val state: StateFlow<AgentState> = _state

    @Volatile private var appContext: Context? = null
    private var detector: ObjectDetector? = null
    private var job: Job? = null
    @Volatile private var followed: PersonTrack? = null
    @Volatile private var followedBox: PersonBox? = null
    /** Fleet 0.1.30: inference rounds shed under load (see the start loop). */
    @Volatile private var shedCount = 0

    /** Call once with any context (the dashboard does, beside PilotEyes.start). Safe to call again. */
    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun ensureDetector(): Boolean {
        if (detector != null) return true
        val ctx = appContext ?: return false
        return try {
            val base = BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build()
            val opts = ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setMaxResults(8)
                .setScoreThreshold(0.15f)          // low on purpose: the tracker sorts high/low (ByteTrack stages)
                .setCategoryAllowlist(listOf("person"))
                .build()
            detector = ObjectDetector.createFromOptions(ctx, opts)
            true
        } catch (e: Exception) {
            _state.value = _state.value.copy(note = "detector failed to start: ${e.message?.take(60)}")
            false
        }
    }

    /** Start the session (FollowMe.begin calls this). Idempotent. */
    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        ByteTracker.reset()
        GeoTemporalLog.reset()
        // Fleet 0.1.26 THE STRING: reset the tether and start the phone
        // end — the phone camera watches the DRONE while this agent
        // watches the pilot through the drone's camera. Machine-only
        // feed; never displayed (the pilot's screen shows the drone's
        // eye). If the AgentVision phone capture is off, the phone end
        // simply never holds and the string runs drone-end only,
        // exactly as 0.1.24 did.
        VisualTether.reset()
        PhoneEye.start(scope)
        followed = null; followedBox = null
        job = scope.launch(Dispatchers.Default) {
            val ready = ensureDetector()
            _state.value = AgentState(running = true, detectorReady = ready,
                note = if (ready) "local detector live (EfficientDet-Lite0, on-device)" else "detector unavailable — follow uses the built-in tracker")
            if (!ready) return@launch
            while (isActive) {
                val t0 = System.currentTimeMillis()
                try { step() } catch (e: Exception) { _state.value = _state.value.copy(note = "vision step: ${e.message?.take(60)}") }
                val stepMs = System.currentTimeMillis() - t0
                // Fleet 0.1.30 LOAD-SHED: when one inference round overruns
                // by more than a full period, the phone is telling us it is
                // saturated (the 2026-12-02 overload fall). Skip the next
                // round entirely — a vision agent at 2.5 Hz that leaves
                // the CPU breathing beats one at 5 Hz that starves the
                // control stream. The watchdog covers the stream either
                // way; this keeps the watchdog bored.
                if (stepMs > LOOP_MS * 2) {
                    shedCount++
                    delay(LOOP_MS)
                }
                val dt = LOOP_MS - stepMs
                if (dt > 0) delay(dt)
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
        followed = null; followedBox = null
        // Fleet 0.1.26: the string ends with the session.
        PhoneEye.stop()
        VisualTether.noteDroneEnd(null)
        _state.value = _state.value.copy(running = false, trackId = -1, people = 0)
    }

    private suspend fun step() {
        val det = detector ?: return
        val jpeg = VisionFrameSource.liveFrame() ?: run {
            // no fresh frame: age the tracks so a frozen eye loses the lock honestly
            val tracks = ByteTracker.update(emptyList())
            publish(tracks, _state.value.frameW, _state.value.frameH, frameFresh = false)
            return
        }
        val bmp = jpeg
        val scaled = if (bmp.width > MAX_FRAME_W) {
            val r = MAX_FRAME_W.toFloat() / bmp.width
            android.graphics.Bitmap.createScaledBitmap(bmp, MAX_FRAME_W, (bmp.height * r).toInt().coerceAtLeast(1), true)
        } else bmp
        val result = withContext(Dispatchers.Default) { det.detect(BitmapImageBuilder(scaled).build()) }
        val fw = scaled.width; val fh = scaled.height
        if (scaled !== bmp) scaled.recycle()
        val boxes = result.detections().map { d ->
            val bb = d.boundingBox()
            PersonBox(
                cx = (bb.left + bb.right) / 2f, cy = (bb.top + bb.bottom) / 2f,
                w = bb.right - bb.left, h = bb.bottom - bb.top,
                score = d.categories().firstOrNull()?.score() ?: 0f
            )
        }
        val tracks = ByteTracker.update(boxes)
        publish(tracks, fw, fh, frameFresh = true)
    }

    private fun publish(tracks: List<PersonTrack>, fw: Int, fh: Int, frameFresh: Boolean) {
        if (fw <= 0 || fh <= 0) return
        // 0.1.25: every published round feeds the geotemporal log — the
        // timestamped position series per track, queryable as a trail.
        if (frameFresh) GeoTemporalLog.recordTracks(tracks, fw, fh, System.currentTimeMillis())
        // Followed = the established track nearest frame centre (the pilot's subject).
        val candidates = tracks.filter { it.hits >= 2 || it.id == followed?.id }
        val best = candidates.minByOrNull { t ->
            val b = t.currentBox()
            kotlin.math.abs(b.cx - fw / 2f) / fw + kotlin.math.abs(b.cy - fh / 2f) / fh
        }
        followed = best
        followedBox = best?.currentBox()
        _state.value = _state.value.copy(
            trackId = best?.id ?: -1,
            score = best?.score ?: 0f,
            people = tracks.size,
            frameW = fw, frameH = fh,
            shedRounds = shedCount,
            lastFrameAt = if (frameFresh) System.currentTimeMillis() else _state.value.lastFrameAt
        )
    }

    /** The followed person as FollowMe steering: (centre error -1..1, height ratio 0..1) or null when no lock. */
    fun followedSteering(): Pair<Float, Float>? {
        val b = followedBox ?: return null
        val st = _state.value
        if (st.frameW <= 0 || st.frameH <= 0) return null
        if (System.currentTimeMillis() - st.lastFrameAt > 1500) return null   // stale eye = no lock
        val centreErr = ((b.cx - st.frameW / 2f) / (st.frameW / 2f)).coerceIn(-1f, 1f)
        val ratio = (b.h / st.frameH).coerceIn(0f, 1f)
        return centreErr to ratio
    }

    fun hasLock(): Boolean = followedSteering() != null

    /**
     * Fleet 0.1.26 THE STRING, drone end: every call publishes this
     * agent's sighting of the pilot into the VisualTether (or clears it
     * when the lock is gone), so the two ends can cross-check. Pure
     * bookkeeping — steering is untouched.
     */
    fun noteTetherDroneEnd() {
        val s = followedSteering()
        VisualTether.noteDroneEnd(
            if (s == null) null else VisualTether.Sighting(s.first, s.second, System.currentTimeMillis())
        )
    }

    /** 0.1.26: the tether's state line, for FollowMe's event log. */
    fun tetherLine(): String = VisualTether.describe()

    /** 0.1.26: yaw hint for re-acquiring the pilot from the phone end's sighting, or null. */
    fun tetherReacquireYaw(): Float? = VisualTether.reacquireYawHint()

    /** 0.1.25: the followed track's geotemporal trail (timestamped fixes, oldest first). */
    fun followedTrail(): List<GeoTemporalLog.Fix> {
        val id = _state.value.trackId
        return if (id < 0) emptyList() else GeoTemporalLog.trail(id)
    }

    /** 0.1.25: the session's geotemporal log as JSONL, for the mission record. */
    fun trailJson(trackId: Int? = null): String = GeoTemporalLog.toJsonLines(trackId)

    /**
     * VISION CALIBRATE (the architect's §4 — a different function from gyro
     * calibration): verify the feed is readable and fresh, verify the
     * detector runs, report frame geometry, and — when a person is in frame —
     * capture their height ratio as the desired following distance.
     * Returns human-readable report lines; the ratio (when captured) is the
     * caller's to hand to FollowMe.setTargetRatio().
     */
    suspend fun calibrate(): Pair<List<String>, Float?> {
        val lines = mutableListOf<String>()
        val ready = ensureDetector()
        lines.add(if (ready) "VISION CAL: detector OK (EfficientDet-Lite0, on-device, no cloud)." else "VISION CAL: detector FAILED to start — check the model asset.")
        val jpeg = VisionFrameSource.liveFrame()
        if (jpeg == null) {
            lines.add("VISION CAL: NO live frame — connect a drone and open its camera first.")
            return lines to null
        }
        val bmp = jpeg
        lines.add("VISION CAL: feed readable, ${bmp.width}x${bmp.height}. Tracking centre = frame centre; deadband from the follow profile.")
        if (!ready) return lines to null
        // one live detection round through the running session state
        val st = _state.value
        val ratio = followedSteering()?.second
        if (ratio != null) {
            lines.add("VISION CAL: person locked (track ${st.trackId}, confidence ${(st.score * 100).toInt()}%). Desired following distance SET from their size right now — stand where you want to be held, and this is the hold.")
        } else {
            lines.add("VISION CAL: no person locked right now — distance hold keeps the profile default. Stand in frame and recalibrate to set your distance.")
        }
        return lines to ratio
    }
}
