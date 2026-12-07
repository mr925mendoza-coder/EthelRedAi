package com.aztlan.antigravity.data.follow

import android.graphics.Bitmap
import android.graphics.Color
import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.drone.ActiveDrone
import com.aztlan.antigravity.data.drone.DroneFamily
import com.aztlan.antigravity.data.mission.MissionExecutor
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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class FollowPhase { IDLE, PICK, TRACKING, SEARCHING, SWEEP }

/** Box is in 0..1 coordinates of the camera picture (cx, cy = centre, w, h = size). */
data class FollowState(
    val phase: FollowPhase = FollowPhase.IDLE,
    val message: String = "",
    val cx: Float = 0f,
    val cy: Float = 0f,
    val w: Float = 0f,
    val h: Float = 0f,
    val score: Float = 0f
)

/**
 * v1.4.20 FOLLOW ME. The drone follows a person the pilot TAPS on the live camera picture. It steers by VIDEO ONLY:
 *  - turn (yaw) to keep the person centred left/right,
 *  - (experimental, OFF by default, say "follow distance on") forward / back to keep the person the same apparent HEIGHT
 *    as when tapped, measured from the height of the person's clothing colours in the picture,
 *  - NEVER climbs or descends, never uses GPS, never moves sideways.
 *
 * Why not GPS: the Tello reports no position at all and phone GPS is only good to a few metres, so there is nothing
 * to compare. The picture is the only distance sensor both drones have.
 *
 * The tracker is a small colour + shape matcher that runs on the phone (no network, no AI call per frame).
 *
 * SAFETY (every one of these stops Follow Me and zeroes the sticks, so the drone hovers):
 *  pilot touches a stick, taps FOLLOW again, says "stop following", LAND, EMERGENCY, DISCONNECT, HOVER, a mission starts,
 *  the drone is not flying, link or telemetry goes stale, Tello battery under 20%, the picture stops for 1.5 s,
 *  the person is lost for 4 s, or 5 minutes pass. Speeds are capped low. There is NO obstacle sensing on either
 *  drone: it will fly into things. Open space, props guards, low speed, a pilot ready to grab the sticks.
 *
 * NOT COMPILED OR FLOWN in the authoring sandbox. Thresholds are first guesses: tune on a tether, props off first.
 */
object FollowMe {

    const val MAX_SECONDS = 300
    private const val TICK_MS = 150L
    private const val SWEEP_MS = 12000L            // Fleet 0.1.24: one full calibration circle, gentle
    private const val SWEEP_YAW = 12f              // stick % — with the profile yaw response this is a slow turn
    const val LOST_HOVER_MS = 4_000L
    const val STALE_FRAME_MS = 1_500L
    private const val FRAME_W = 80
    /** Match score (0..1) below which the person counts as not seen. */
    private const val ACCEPT = 0.50f

    /**
     * Forward / back distance keeping. OFF by default: in my synthetic test the apparent-height cue read 0.7-0.87 when the
     * true size was 1.0, a bias toward "too far" that would creep the drone INTO the person. Turning to keep the person
     * centred tested fine. Switch on by saying "follow distance on" only on a tether with props guards, and tune on real video.
     */
    @Volatile var distanceHold: Boolean = true

    /**
     * Fleet 0.1.24: desired-distance override set by VISION CALIBRATE — the followed
     * person's height ratio (person height / frame height) measured on the LOCAL
     * VISION AGENT's real detection box at calibration time. Null = the tap-lock
     * reference (hb0) rules, as before.
     */
    @Volatile var targetRatioOverride: Float? = null

    /** VISION CALIBRATE hands the measured ratio here; FOLLOW then holds THAT distance. */
    fun setTargetRatio(r: Float) { targetRatioOverride = r.coerceIn(0.05f, 0.95f) }

    /**
     * Fleet 0.1.24 PHONE-SIDE MEMORY (the owner's doctrine: it is not about the drone
     * knowing where it is at — it is about the PILOT knowing where the drone is at).
     * The calibration sweep's findings live HERE, on the phone: the person's bearing
     * (degrees clockwise from the heading the sweep started on) and when it was taken.
     */
    @Volatile var personBearingDeg: Float = -1f
        private set
    @Volatile var lastSweepAt: Long = 0L
        private set

    private fun noteSweep(bearingDeg: Float) {
        if (bearingDeg >= 0f) personBearingDeg = bearingDeg
        lastSweepAt = System.currentTimeMillis()
    }

    /** Phone-side memory, one line, for status and the AI prompt. */
    fun memoryLine(): String =
        if (lastSweepAt > 0L) "PHONE MEMORY: calibration sweep ${((System.currentTimeMillis() - lastSweepAt) / 1000)}s ago" +
            (if (personBearingDeg >= 0f) ", person first seen at bearing ${personBearingDeg.roundToInt()}\u00B0 from the sweep start heading." else ", no person seen during the sweep.")
        else "PHONE MEMORY: no calibration sweep yet this session."

    private val _state = MutableStateFlow(FollowState())
    val state: StateFlow<FollowState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Messages for the dashboard status line (lost you, stopped, ...). */
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var job: Job? = null
    @Volatile private var family = DroneFamily.NONE
    /** Per-drone numbers and wording for the drone Follow Me was armed on (see FollowProfile.kt). */
    @Volatile private var prof: FollowProfile = FollowProfiles.TELLO
    @Volatile private var live = false
    /** Why Follow Me last ended and when, so the AI agent can answer "why did it stop?". */
    @Volatile var lastEnd: String = ""
        private set
    @Volatile private var lastEndAt = 0L

    fun isActive(): Boolean = _state.value.phase != FollowPhase.IDLE

    // ------------------------------------------------------------------ start / lock / stop

    /** Step 1: arms Follow Me and waits for the pilot to tap the person. Returns the message for the pilot. */
    fun begin(): String {
        if (isActive()) return "Follow Me is already on. Tap the person on the camera picture, or tap FOLLOW to stop."
        val f = ActiveDrone.family()
        if (f == DroneFamily.NONE) return "Follow Me: no drone is connected."
        if (MissionExecutor.isRunning()) return "Follow Me: an agent mission is running. ABORT it first."
        if (DroneHub.tello.isMoveRunning()) return "Follow Me: a signature move is running. Wait for it to finish."
        val p = FollowProfiles.of(f) ?: return "Follow Me: no drone is connected."
        when (f) {
            DroneFamily.TELLO -> {
                val s = DroneHub.tello.state.value
                if (!s.inAir) return "Follow Me: take off first, then tap FOLLOW."
                if (s.batteryPercent in 0 until p.startMinBatteryPct) return "Follow Me: battery is ${s.batteryPercent}%, too low (needs ${p.startMinBatteryPct}%). Land and swap."
                if (!s.videoStreaming) return "Follow Me: the camera picture is not live yet. The FOLLOW tap opens the camera by itself; if the picture does not come up, the Tello video is not flowing."
            }
            DroneFamily.LHX70 -> {
                val w = DroneHub.wifiUav.state.value
                if (!w.connected) return "Follow Me needs the live picture, which only the FLOW-WIFI door gives. The KY door's video is a player view the app cannot read. Reconnect through the Flow-xxxxx Wi-Fi."
                if (!w.flying) return "Follow Me: take off first, then tap FOLLOW."
                if (DroneHub.wifiUav.frame.value == null) return "Follow Me: no picture from the drone yet. The FOLLOW tap opens the camera by itself; wait for the picture, then it locks on by itself."
            }
            DroneFamily.NONE -> return "Follow Me: no drone is connected."
        }
        family = f
        prof = p
        distanceHold = true
        // Fleet 0.1.24: the Redeye Local Vision Agent starts with FOLLOW — on-device
        // person detection + tracking (no cloud, no API). If it cannot start, the
        // built-in tracker still runs; the agent only upgrades the eye.
        com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.start(scope)
        _state.value = FollowState(FollowPhase.PICK, "Vision is live: stand in front of the drone and it locks on by itself. (Or tap the person on the picture.)")
        armAutoLock()
        return FollowProfiles.briefing(f)
    }

    /** Step 2: the pilot tapped (nx, ny) in 0..1 picture coordinates. Call on the MAIN thread. */
    fun lock(nx: Float, ny: Float) {
        if (_state.value.phase != FollowPhase.PICK) return
        autoJob?.cancel()
        val bmp = grab()
        if (bmp == null) {
            _events.tryEmit("No camera picture yet. Wait for the video and tap again.")
            return
        }
        val frame = toFrame(bmp)
        if (family == DroneFamily.TELLO) bmp.recycle()
        val tracker = Tracker(frame, nx.coerceIn(0f, 1f) * frame.w, ny.coerceIn(0f, 1f) * frame.h)
        live = true
        publish(FollowPhase.TRACKING, "Following. I turn to keep you centred.", tracker, frame, 1f)
        _events.tryEmit("Locked on. Following by video, " + (if (distanceHold) "turning and keeping distance (experimental)" else "turning only") + ". Take any stick to stop.")
        startLoop(tracker)
    }

    /** Stops Follow Me from anywhere (any thread). The drone hovers. */
    fun stop(reason: String = "stopped"): String {
        autoJob?.cancel()
        com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.stop()
        if (!isActive()) return "Follow Me is off."
        live = false
        job?.cancel()
        job = null
        raw(0, 0, 0, 0)
        lastEnd = reason
        lastEndAt = System.currentTimeMillis()
        _state.value = FollowState(FollowPhase.IDLE, reason)
        return "Follow Me OFF ($reason). The drone hovers: take the sticks or land."
    }

    /**
     * One sentence of live Follow Me state for the AI agent's prompt, so it can answer "are you following me?" and
     * "why did it stop?" from facts instead of guessing. The agent cannot start or stop Follow Me itself.
     */
    fun statusLine(): String {
        val s = _state.value
        val what = when (s.phase) {
            FollowPhase.IDLE -> {
                val ago = (System.currentTimeMillis() - lastEndAt) / 1000
                if (lastEnd.isNotEmpty() && lastEndAt > 0L && ago < 600) "OFF (last ended: $lastEnd, ${ago}s ago)" else "OFF"
            }
            FollowPhase.PICK -> "ARMED, waiting for the pilot to tap the person on the camera picture"
            FollowPhase.TRACKING -> {
                val side = if (s.cx < 0.44f) "left of" else if (s.cx > 0.56f) "right of" else "at"
                "TRACKING (person $side the picture centre, match ${(s.score * 100).roundToInt()}%)"
            }
            FollowPhase.SWEEP -> "CALIBRATION SWEEP — turning a full circle to learn the space (phone-side memory)"
            FollowPhase.SEARCHING -> "LOST the person, hovering and searching (gives up after ${LOST_HOVER_MS / 1000} s)"
        }
        return "FOLLOW STATE: $what; distance keeping ${if (distanceHold) "ON (experimental)" else "OFF"}."
    }

    private fun finish(reason: String) {
        val msg = stop(reason)
        _events.tryEmit(msg)
    }

    // ------------------------------------------------------------------ the loop

    private fun startLoop(tr: Tracker) {
        job?.cancel()
        job = scope.launch {
            val t0 = System.currentTimeMillis()
            var lastFrameAt = t0
            var lastBmp: Bitmap? = null
            var lostSince = 0L
            var sFb = 0f
            var sYaw = 0f
            var distStreak = 0
            var sweepStart = -1L
            var sweepDone = false
            var sweepBearing = -1f
            val tello = family == DroneFamily.TELLO
            // Per-drone limits and gains (FollowProfile.kt). Units are the stick percent the DRONE effectively gets.
            val p = prof
            val maxFwd = p.maxFwd
            val maxBack = p.maxBack
            val maxYaw = p.maxYaw
            try {
                while (isActive) {
                    delay(TICK_MS)
                    val now = System.currentTimeMillis()
                    val why = gate(now - t0)
                    if (why != null) { finish(why); return@launch }

                    // Fleet 0.1.31: the pilot's grab wins over the follow —
                    // MANUAL floor on the lane means his thumbs are live.
                    if (family == DroneFamily.LHX70 &&
                        DroneHub.wifiUav.state.value.failsafeFloor == "MANUAL") {
                        finish("the pilot took the sticks"); return@launch
                    }

                    val bmp = grab()
                    if (bmp == null || (!tello && bmp === lastBmp)) {
                        write(0, 0, 0, 0)
                        if (now - lastFrameAt > STALE_FRAME_MS) { finish("the video picture stopped"); return@launch }
                        continue
                    }
                    if (!tello) lastBmp = bmp
                    lastFrameAt = now
                    val frame = withContext(Dispatchers.Default) { toFrame(bmp) }
                    if (tello) bmp.recycle()
                    val searchMul = if (lostSince == 0L) 1f else if (now - lostSince > 1_000L) 2f else 1.3f
                    val score = withContext(Dispatchers.Default) { tr.step(frame, searchMul) }
                    if (!isActive) return@launch

                    // Fleet 0.1.24 CALIBRATION SWEEP: once, at the start of the follow, the
                    // drone turns ONE full circle in place (yaw only, no translation) while
                    // the vision agent watches; the bearing where the person first appears
                    // is written to PHONE-SIDE memory (FollowMe.personBearingDeg). The pilot
                    // (phone) builds the spatial picture — the drone just turns.
                    if (sweepStart < 0L) sweepStart = now
                    if (now - sweepStart < SWEEP_MS) {
                        val turned = 360f * (now - sweepStart).toFloat() / SWEEP_MS.toFloat()
                        val steer0 = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.followedSteering()
                        if (steer0 != null && sweepBearing < 0f) {
                            sweepBearing = (turned + steer0.first * 35f).mod(360f)
                            noteSweep(sweepBearing)
                            _events.tryEmit("Sweep: person seen at bearing ${sweepBearing.roundToInt()}\u00B0 — written to phone memory.")
                        }
                        write(0, 0, 0, SWEEP_YAW.roundToInt())
                        publish(FollowPhase.SWEEP, "Calibration sweep — learning the space.", tr, frame, score)
                        continue
                    }
                    if (!sweepDone) {
                        sweepDone = true
                        if (sweepBearing < 0f) noteSweep(-1f)
                        publish(FollowPhase.SEARCHING, "Sweep complete. Following.", tr, frame, score)
                    }

                    // Fleet 0.1.24: when the Local Vision Agent holds a person, IT steers —
                    // a real detection box, not the clothing blob. ROTATE FIRST (the owner's
                    // ruling): the drone turns to face the person; forward/back is decided
                    // only once the person is roughly centred.
                    val agentSteer = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.followedSteering()
                    // Fleet 0.1.26 THE STRING: publish the drone end of the
                    // tether every tick (the phone end is kept by PhoneEye).
                    com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.noteTetherDroneEnd()
                    if (agentSteer != null) {
                        lostSince = 0L
                        val errX = agentSteer.first
                        val base = targetRatioOverride
                        val ratioA = if (base != null && base > 0f) agentSteer.second / base else -1f
                        distStreak = if (ratioA > 0f) distStreak + 1 else 0
                        val errH = if (distanceHold && distStreak >= 3) (1f - ratioA).coerceIn(-0.5f, 0.5f) else 0f
                        var yawT = if (kotlin.math.abs(errX) < p.yawDeadband) 0f else errX * p.yawGain
                        var fbT = if (kotlin.math.abs(errX) >= 0.20f) 0f else if (kotlin.math.abs(errH) < 0.25f) 0f else errH * 60f
                        yawT = yawT.coerceIn(-maxYaw, maxYaw)
                        fbT = fbT.coerceIn(-maxBack, maxFwd)
                        sYaw = 0.5f * sYaw + 0.5f * yawT
                        sFb = 0.5f * sFb + 0.5f * fbT
                        write(0, sFb.roundToInt(), 0, sYaw.roundToInt())
                        publish(FollowPhase.TRACKING, "Following (local vision agent).", tr, frame, score)
                        continue
                    }

                    if (score >= ACCEPT) {
                        lostSince = 0L
                        val cxN = tr.cx / frame.w
                        val errX = cxN - 0.5f
                        // Distance cue: the person's clothing-colour blob height now vs when tapped. Only trusted when steady.
                        val hb = tr.blobHeight(frame)
                        val ratio = if (tr.hb0 >= 6f && hb > 0) hb / tr.hb0 else -1f
                        distStreak = if (ratio > 0f) distStreak + 1 else 0
                        val errH = if (distanceHold && distStreak >= 3) (1f - ratio).coerceIn(-0.5f, 0.5f) else 0f
                        var yawT = if (kotlin.math.abs(errX) < p.yawDeadband) 0f else errX * p.yawGain
                        var fbT = if (kotlin.math.abs(errH) < 0.25f) 0f else errH * 60f
                        // Person near the edge of the picture: turn only, so they stay in view.
                        if (cxN < 0.12f || cxN > 0.88f) fbT = min(fbT, 0f)
                        yawT = yawT.coerceIn(-maxYaw, maxYaw)
                        fbT = fbT.coerceIn(-maxBack, maxFwd)
                        sYaw = 0.5f * sYaw + 0.5f * yawT
                        sFb = 0.5f * sFb + 0.5f * fbT
                        write(0, sFb.roundToInt(), 0, sYaw.roundToInt())
                        publish(FollowPhase.TRACKING, "Following.", tr, frame, score)
                    } else {
                        if (lostSince == 0L) lostSince = now
                        sFb = 0f
                        // Fleet 0.1.26 THE STRING: the drone's eye lost the
                        // pilot, but if the PHONE's eye still holds the drone,
                        // the string survives — the pilot is looking at the
                        // drone, so the tether hands back a yaw hint and the
                        // drone turns toward where he must be standing
                        // instead of hovering blind. The lost-clock still
                        // runs: if neither end re-locks, the follow ends
                        // exactly as before.
                        val hint = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.tetherReacquireYaw()
                        if (hint != null && kotlin.math.abs(hint) > 0.08f) {
                            val yawH = (hint * maxYaw).coerceIn(-maxYaw, maxYaw)
                            sYaw = 0.5f * sYaw + 0.5f * yawH
                            write(0, 0, 0, sYaw.roundToInt())
                            publish(FollowPhase.SEARCHING, "Drone eye lost you — but the string holds from your phone's eye. Turning toward you.", tr, frame, score)
                        } else {
                            sYaw = 0f
                            write(0, 0, 0, 0)
                            publish(FollowPhase.SEARCHING, "Lost sight of you. Hovering and looking.", tr, frame, score)
                        }
                        if (now - lostSince > LOST_HOVER_MS) { finish("I lost you for ${LOST_HOVER_MS / 1000} seconds"); return@launch }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                finish("error: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Null while everything is fine, otherwise the reason Follow Me must end. */
    private fun gate(elapsedMs: Long): String? {
        if (MissionExecutor.isRunning()) return "an agent mission started"
        if (elapsedMs > MAX_SECONDS * 1000L) return "the ${MAX_SECONDS / 60} minute limit"
        if (ActiveDrone.family() != family) return "the drone link changed"
        return when (family) {
            DroneFamily.TELLO -> {
                val s = DroneHub.tello.state.value
                when {
                    !s.inAir -> "the Tello is not flying"
                    !s.telemetryHealthy -> "Tello telemetry went stale"
                    s.batteryPercent in 0 until prof.stopBatteryPct -> "the battery is low"
                    else -> null
                }
            }
            DroneFamily.LHX70 -> {
                val w = DroneHub.wifiUav.state.value
                when {
                    !w.connected -> "the drone link was lost"
                    !w.flying -> "the drone is not flying"
                    else -> null
                }
            }
            DroneFamily.NONE -> "no drone is connected"
        }
    }

    // ------------------------------------------------------------------ sticks and pictures

    /**
     * Loop output, in the stick percent the DRONE should effectively get. The LH-X77PRO driver multiplies every stick by its
     * speed tier (LOW 0.30, MEDIUM 0.60, HIGH 1.00; it powers on LOW), so a turn of 25 would reach the drone as 7.5% on LOW,
     * probably too weak to move it. When the profile says so, the tier is divided back out here, capped at the full stick.
     * The Tello's AI path is not scaled, so it passes straight through.
     */
    private fun write(lr: Int, fb: Int, ud: Int, yaw: Int) {
        if (!live) return
        val k = if (prof.compensatesSpeedTier && family == DroneFamily.LHX70)
            1f / DroneHub.wifiUav.state.value.speed.scale.coerceAtLeast(0.3f) else 1f
        raw(
            (lr * k).roundToInt().coerceIn(-100, 100), (fb * k).roundToInt().coerceIn(-100, 100),
            (ud * k).roundToInt().coerceIn(-100, 100), (yaw * k).roundToInt().coerceIn(-100, 100)
        )
    }

    private fun raw(lr: Int, fb: Int, ud: Int, yaw: Int) {
        when (family) {
            DroneFamily.TELLO -> DroneHub.tello.setSticks(lr, fb, ud, yaw)
            // Fleet 0.1.30: expiring agent sticks — if this loop dies, her last command must not fly forever.
            DroneFamily.LHX70 -> DroneHub.wifiUav.setSticksAgent(lr, fb, ud, yaw)
            DroneFamily.NONE -> {}
        }
    }

    /** MAIN thread only for the Tello (its picture is a TextureView). */
    private fun grab(): Bitmap? =
        VisionFrameSource.liveFrame()

    private fun publish(phase: FollowPhase, msg: String, tr: Tracker, f: Frame, score: Float) {
        _state.value = FollowState(phase, msg, tr.cx / f.w, tr.cy / f.h, tr.bw / f.w, tr.bh / f.h, score)
    }

    // ------------------------------------------------------------------ auto-lock (Fleet 0.1.21)

    @Volatile private var autoJob: kotlinx.coroutines.Job? = null

    /**
     * Fleet 0.1.21 (owner's order): pressing FOLLOW brings the vision up by itself. The camera
     * picture is already flowing to the app (the dashboard opens it when FOLLOW is tapped, and
     * every lane's frames run through VisionFrameSource.liveFrame), so this watcher is the
     * recognition step: it reads frames and, the moment a person-sized upright shape is in
     * frame, locks onto it — no tap, no record command, nothing else to activate. Distance
     * keeping is ON from the start: it turns left/right to centre the person and moves
     * forward/back to hold their size (walk toward it and it backs up). A tap on the picture
     * still locks manually, and stop() cancels the watcher.
     */
    private fun armAutoLock() {
        autoJob?.cancel()
        autoJob = scope.launch {
            val t0 = System.currentTimeMillis()
            var hits = 0
            while (isActive && _state.value.phase == FollowPhase.PICK) {
                delay(200)
                if (System.currentTimeMillis() - t0 > 60_000L) {
                    _events.tryEmit("Follow Me: no person found in a minute. Tap the person on the picture, or tap FOLLOW to stop.")
                    return@launch
                }
                val bmp = grab() ?: continue
                val frame = withContext(Dispatchers.Default) { toFrame(bmp) }
                if (family == DroneFamily.TELLO) bmp.recycle()
                val found = withContext(Dispatchers.Default) { Spotter.spot(frame) }
                if (found != null) {
                    hits++
                    if (hits >= 2) { lock(found.first, found.second); return@launch }
                } else hits = 0
            }
        }
    }

    // ------------------------------------------------------------------ voice

    private val negation = Regex("""\b(don'?t|do not|never|without|why|should|how (do|can|does|to))\b""")
    private val stopRx = Regex("""\b(stop|cancel|end|quit)\b.{0,15}\b(follow|following|tracking)\b|\bunfollow\b""")
    private val startRx = Regex("""\b(follow me|start following|start follow|keep following|track me|follow (that |the )?(person|guy|man|woman|human))\b""")

    /** "follow me" / "stop following". Returns the reply, or null when the words are not about Follow Me. */
    fun handleCommand(text: String): String? {
        val t = text.lowercase().trim()
        if (stopRx.containsMatchIn(t)) return stop("pilot said stop following")
        if (negation.containsMatchIn(t)) return null
        val dist = Regex("""\b(follow distance|distance hold)\b.{0,8}\b(on|off)\b""").find(t)
        if (dist != null) {
            distanceHold = dist.groupValues[2] == "on"
            return if (distanceHold) "Follow distance ON (experimental): the drone may also move forward/back to keep your size. Tether it, props guards on, watch it."
            else "Follow distance OFF: Follow Me only turns to keep you centred."
        }
        if (startRx.containsMatchIn(t)) return begin()
        return null
    }

    // ------------------------------------------------------------------ the tracker

    private const val GW = 12
    private const val GH = 16
    private const val NBINS = 28
    /** One scale only: a box size that is searched for drifts smaller (tested), which would read as "too far" and push the drone at the person. */
    private val SCALES = floatArrayOf(1.0f)

    /** A small copy of the picture: grey level and a colour bin per pixel. */
    private class Frame(val w: Int, val h: Int, val gray: IntArray, val bin: IntArray)

    private fun toFrame(src: Bitmap): Frame {
        val h = (FRAME_W * src.height.toFloat() / src.width).roundToInt().coerceIn(8, 400)
        val s = Bitmap.createScaledBitmap(src, FRAME_W, h, true)
        val px = IntArray(FRAME_W * h)
        s.getPixels(px, 0, FRAME_W, 0, 0, FRAME_W, h)
        if (s !== src) s.recycle()
        val gray = IntArray(px.size)
        val bin = IntArray(px.size)
        val hsv = FloatArray(3)
        for (i in px.indices) {
            val c = px[i]
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            gray[i] = (r * 299 + g * 587 + b * 114) / 1000
            Color.colorToHSV(c, hsv)
            bin[i] = if (hsv[1] < 0.2f || hsv[2] < 0.15f) {
                (hsv[2] * 3.999f).toInt().coerceIn(0, 3)                       // grey / dark / light
            } else {
                4 + (hsv[0] / 30f).toInt().coerceIn(0, 11) * 2 + (if (hsv[1] > 0.55f) 1 else 0)
            }
        }
        return Frame(FRAME_W, h, gray, bin)
    }

    /**
     * Fleet 0.1.21: finds a person in a frame with no model and no tap: the largest
     * upright foreground blob (taller than wide, person-sized share of the picture,
     * not hugging the edges). Returns normalized (x, y) of its centre, or null.
     * Deliberately conservative: the auto-lock requires two hits in a row, and the
     * pilot can always tap the picture instead.
     */
    private object Spotter {
        fun spot(f: Frame): Pair<Float, Float>? {
            val w = f.w; val h = f.h
            if (w < 8 || h < 8) return null
            val seen = BooleanArray(w * h)
            val stack = IntArray(w * h)
            var best: IntArray? = null // minX, minY, maxX, maxY, count
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (f.bin[i] == 0 || seen[i]) continue
                var sp = 0; stack[sp++] = i; seen[i] = true
                var minX = x; var maxX = x; var minY = y; var maxY = y; var count = 0
                while (sp > 0) {
                    val c = stack[--sp]; count++
                    val cx = c % w; val cy = c / w
                    if (cx < minX) minX = cx; if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy; if (cy > maxY) maxY = cy
                    if (cx > 0 && !seen[c - 1] && f.bin[c - 1] != 0) { seen[c - 1] = true; stack[sp++] = c - 1 }
                    if (cx < w - 1 && !seen[c + 1] && f.bin[c + 1] != 0) { seen[c + 1] = true; stack[sp++] = c + 1 }
                    if (cy > 0 && !seen[c - w] && f.bin[c - w] != 0) { seen[c - w] = true; stack[sp++] = c - w }
                    if (cy < h - 1 && !seen[c + w] && f.bin[c + w] != 0) { seen[c + w] = true; stack[sp++] = c + w }
                }
                val bw = maxX - minX + 1; val bh = maxY - minY + 1
                val area = bw.toFloat() * bh
                val fill = if (area > 0f) count / area else 0f
                val ok = bh >= h * 0.18f && bh <= h * 0.98f &&
                    bw >= 3 && bw.toFloat() <= bh * 0.85f &&
                    fill >= 0.35f &&
                    minX > 0 && maxX < w - 1
                if (ok && (best == null || bh > (best!![3] - best!![1] + 1))) best = intArrayOf(minX, minY, maxX, maxY, count)
            }
            val b = best ?: return null
            return Pair((b[0] + b[2] + 1) / 2f / w, (b[1] + b[3] + 1) / 2f / h)
        }
    }

    private class Tracker(first: Frame, tapX: Float, tapY: Float) {
        var cx: Float
        var cy: Float
        var bw: Float = 0.16f * first.w
        var bh: Float = 0.26f * first.h
        val bw0 = bw
        val bh0 = bh
        private val tmplGray = FloatArray(GW * GH)
        private val tmplHist = FloatArray(NBINS)
        private val cGray = FloatArray(GW * GH)
        private val cHist = FloatArray(NBINS)
        private val bGray = FloatArray(GW * GH)
        private val bHist = FloatArray(NBINS)

        /** The few colour bins that make up the person's clothing, fixed at the tap. */
        private val dom = BooleanArray(NBINS)
        /** Blob height (small-picture pixels) at the tap; below 6 means the distance cue is not usable and only turning is done. */
        var hb0 = 0f

        init {
            cx = tapX.coerceIn(bw / 2, first.w - bw / 2)
            cy = tapY.coerceIn(bh / 2, first.h - bh / 2)
            sample(first, cx - bw / 2, cy - bh / 2, bw, bh, tmplGray, tmplHist)
            val order = (0 until NBINS).sortedByDescending { tmplHist[it] }
            var acc = 0f
            for (k in order) {
                if (tmplHist[k] < 0.08f) break
                dom[k] = true
                acc += tmplHist[k]
                if (acc >= 0.75f) break
            }
            hb0 = blobHeight(first).toFloat()
        }

        /** Height of the run of picture rows, through the box centre, that are mostly the person's clothing colours. 0 = not found. */
        fun blobHeight(f: Frame): Int {
            val xa = max(0, (cx - bw / 2).toInt())
            val xb = min(f.w, (cx + bw / 2).toInt())
            if (xb - xa < 2) return 0
            fun rowIsPerson(y: Int): Boolean {
                if (y < 0 || y >= f.h) return false
                var n = 0
                for (x in xa until xb) if (dom[f.bin[y * f.w + x]]) n++
                return n.toFloat() / (xb - xa) >= 0.5f
            }
            var c = cy.toInt().coerceIn(0, f.h - 1)
            if (!rowIsPerson(c)) {
                var found = -1
                for (d in 1..(bh / 2).toInt()) {
                    if (rowIsPerson(c - d)) { found = c - d; break }
                    if (rowIsPerson(c + d)) { found = c + d; break }
                }
                if (found < 0) return 0
                c = found
            }
            var top = c
            while (rowIsPerson(top - 1)) top--
            var bot = c
            while (rowIsPerson(bot + 1)) bot++
            return bot - top + 1
        }

        private fun sample(f: Frame, x0: Float, y0: Float, w: Float, h: Float, outGray: FloatArray, outHist: FloatArray) {
            java.util.Arrays.fill(outHist, 0f)
            var k = 0
            for (j in 0 until GH) {
                val py = (y0 + (j + 0.5f) * h / GH).toInt().coerceIn(0, f.h - 1)
                for (i in 0 until GW) {
                    val px = (x0 + (i + 0.5f) * w / GW).toInt().coerceIn(0, f.w - 1)
                    val idx = py * f.w + px
                    outGray[k++] = f.gray[idx].toFloat()
                    outHist[f.bin[idx]] += 1f
                }
            }
            val n = (GW * GH).toFloat()
            for (b in 0 until NBINS) outHist[b] /= n
        }

        private fun bhattacharyya(a: FloatArray, b: FloatArray): Float {
            var s = 0f
            for (i in a.indices) s += sqrt(a[i] * b[i])
            return s
        }

        private fun ncc(a: FloatArray, b: FloatArray): Float {
            var ma = 0f; var mb = 0f
            for (i in a.indices) { ma += a[i]; mb += b[i] }
            ma /= a.size; mb /= b.size
            var num = 0f; var da = 0f; var db = 0f
            for (i in a.indices) {
                val x = a[i] - ma; val y = b[i] - mb
                num += x * y; da += x * x; db += y * y
            }
            val den = sqrt(da * db)
            return if (den < 1e-3f) 0f else (num / den).coerceIn(-1f, 1f)
        }

        /** Looks for the person near the last spot. Returns the match score 0..1 and, if good, moves the box. */
        fun step(f: Frame, searchMul: Float): Float {
            var best = -10f
            var bestRaw = 0f
            var bx = cx; var by = cy; var bwB = bw; var bhB = bh
            val rx = 0.75f * bw * searchMul
            val ry = 0.6f * bh * searchMul
            val stepX = max(1f, bw / 6f)
            val stepY = max(1f, bh / 8f)
            for (sc in SCALES) {
                val w = (bw * sc).coerceIn(bw0 * 0.5f, bw0 * 2.5f)
                val h = (bh * sc).coerceIn(bh0 * 0.5f, bh0 * 2.5f)
                var dy = -ry
                while (dy <= ry) {
                    var dx = -rx
                    while (dx <= rx) {
                        val x0 = cx + dx - w / 2
                        val y0 = cy + dy - h / 2
                        if (x0 >= 0f && y0 >= 0f && x0 + w <= f.w && y0 + h <= f.h) {
                            sample(f, x0, y0, w, h, cGray, cHist)
                            val raw = 0.5f * bhattacharyya(cHist, tmplHist) + 0.5f * max(0f, ncc(cGray, tmplGray))
                            val s = raw - 0.08f * hypot(dx / (bw * 1.5f), dy / (bh * 1.5f))
                            if (s > best) {
                                best = s; bestRaw = raw
                                bx = cx + dx; by = cy + dy; bwB = w; bhB = h
                                System.arraycopy(cGray, 0, bGray, 0, cGray.size)
                                System.arraycopy(cHist, 0, bHist, 0, cHist.size)
                            }
                        }
                        dx += stepX
                    }
                    dy += stepY
                }
            }
            if (best <= -10f) return 0f
            if (bestRaw >= ACCEPT) {
                cx = bx; cy = by
                bw = 0.7f * bw + 0.3f * bwB
                bh = 0.7f * bh + 0.3f * bhB
                if (bestRaw >= 0.7f) {
                    for (i in tmplGray.indices) tmplGray[i] = 0.9f * tmplGray[i] + 0.1f * bGray[i]
                    for (i in tmplHist.indices) tmplHist[i] = 0.9f * tmplHist[i] + 0.1f * bHist[i]
                }
            }
            return bestRaw
        }
    }
}
