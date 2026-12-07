package com.aztlan.antigravity.data.tello

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pilot Seat link to a DJI Tello over its own Wi-Fi hotspot, using the Tello SDK 2.0
 * plain-text UDP protocol.
 *
 * - Commands go to 192.168.10.1:8889; replies return on the same socket.
 * - The Tello streams its state to UDP 8890 (battery, height, attitude, speeds).
 * - While connected, an rc packet carrying the four stick channels is sent every
 *   50 ms so the drone always hears a live pilot (Tello hovers if packets stop,
 *   and auto-lands after ~15 s without commands).
 *
 * The phone must be joined to the Tello's Wi-Fi network (TELLO-xxxxxx) before
 * [connect] can succeed; joining is a system Wi-Fi step the pilot does in Settings.
 */
data class TelloState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val armed: Boolean = false,
    val flying: Boolean = false,
    val batteryPercent: Int = -1,
    val heightCm: Int = 0,
    val tofCm: Int = 0,
    val pitch: Int = 0,
    val roll: Int = 0,
    val yaw: Int = 0,
    val speedX: Int = 0,
    val speedY: Int = 0,
    val speedZ: Int = 0,
    val flightTimeSec: Int = 0,
    val tempHighC: Int = 0,
    /** v1.4.18: official-app style speed mode. false = SLOW (default, like the Tello app), true = FAST. Reset on every connect. */
    val fastSpeed: Boolean = false,
    val videoStreaming: Boolean = false,
    val telemetryHealthy: Boolean = false,
    val telemetryAgeMs: Long = Long.MAX_VALUE,
    val lastReply: String = "",
    val statusMessage: String = "Not connected. Join the Tello Wi-Fi, then tap CONNECT."
) {
    /**
     * v1.4.17: the app's `flying` flag is only a guess (set when takeoff is answered "ok"). The Tello reports its own
     * height, so a drone that is clearly in the air counts as airborne even if the flag is wrong (takeoff reply
     * timed out, app restarted mid-flight, hand launch).
     */
    val inAir: Boolean get() = flying || (telemetryHealthy && heightCm >= 40)

    /** v1.4.18: low-battery text for the screens (manual says a slow red light = low, fast red = critical). */
    val batteryWarning: String? get() = when {
        batteryPercent < 0 -> null
        batteryPercent <= 10 -> "BATTERY CRITICAL $batteryPercent%: land now"
        batteryPercent <= 20 -> "Battery low $batteryPercent%: land soon"
        else -> null
    }
}

class TelloPilotManager(context: Context? = null) {

    companion object {
        const val TELLO_IP = "192.168.10.1"
        const val COMMAND_PORT = 8889
        const val STATE_PORT = 8890
        const val VIDEO_PORT = 11111
        const val RC_PERIOD_MS = 50L
        /** v1.4.18 limits. Takeoff floor matches the mission floor; 50 % is the manual's minimum for flips / intelligent modes. */
        const val MIN_TAKEOFF_BATTERY = 30
        const val MIN_MANEUVER_BATTERY = 50
        const val MIN_FLIP_HEIGHT_CM = 100
        const val MIN_SPIN_HEIGHT_CM = 50
        /** v1.4.21 signature-move height floors (start height, cm). */
        const val MIN_UPANDAWAY_HEIGHT_CM = 100
        const val MIN_CIRCLE_HEIGHT_CM = 100
        const val MIN_BOUNCE_HEIGHT_CM = 100
        /**
         * v1.4.21: the AXIS TEST flight confirms which way this airframe actually moves on each SDK
         * axis (SDK 1.3 prints the ranges but no axis diagram). Set the three signs from what the
         * pilot saw, then flip AXES_CONFIRMED to true. The unlock is a code change on purpose:
         * the moves stay refused until the directions are proven on the real drone.
         * Pilot-relative axes: x = forward, y = left, z = up. A sign of -1 flips that axis on the wire.
         */
        const val AXIS_X_SIGN = 1
        const val AXIS_Y_SIGN = 1
        const val AXIS_Z_SIGN = 1
        const val AXES_CONFIRMED = false
        /** The app lands by itself once at or below this battery % while airborne. Set to -1 to turn it off. */
        const val AUTO_LAND_BATTERY_PERCENT = 10
        /** SLOW mode scales manual sticks to this fraction (manual: slow 10.8 km/h, 9 deg tilt; fast 28.8 km/h, 25 deg). */
        const val SLOW_SCALE = 0.40f
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var commandSocket: DatagramSocket? = null
    private var stateSocket: DatagramSocket? = null
    private var videoSocket: DatagramSocket? = null
    private var telloAddress: InetAddress? = null
    private val running = AtomicBoolean(false)
    private var rcJob: Job? = null
    private var videoJob: Job? = null
    private var videoCodec: MediaCodec? = null
    @Volatile private var lastTelemetryAt = 0L
    @Volatile private var boundNetwork: Network? = null
    @Volatile private var gamepadActive = false
    @Volatile private var rcPaused = false
    @Volatile private var flyingSince = 0L
    @Volatile private var lowBatLandSent = false
    private val replies = Channel<String>(Channel.UNLIMITED)
    private val connectionGuard = Any()
    private val commandMutex = Mutex()

    val telloSps = byteArrayOf(0, 0, 0, 1, 103, 66, 0, 42, -107, -88, 30, 0, -119, -7, 102, -32, 32, 32, 32, 64)
    val telloPps = byteArrayOf(0, 0, 0, 1, 104, -50, 60, -128)

    /** v1.4.19: the video recorder listens here. Called with each complete Annex-B video frame (buffer, length). Null = nobody listening. */
    @Volatile var frameTap: ((ByteArray, Int) -> Unit)? = null
    /** v1.4.19: called when the video stream is torn down, so a running recording can be finished cleanly. */
    @Volatile var onVideoStopped: (() -> Unit)? = null

    // Stick channels in Tello rc order, each -100..100:
    // a = left/right (roll), b = forward/back (pitch), c = up/down (throttle), d = yaw.
    @Volatile var rcLeftRight = 0
    @Volatile var rcForwardBack = 0
    @Volatile var rcUpDown = 0
    @Volatile var rcYaw = 0

    private val _state = MutableStateFlow(TelloState())
    val state: StateFlow<TelloState> = _state.asStateFlow()

    // Bridge agent door (2026-12-04): the same discipline the WifiUav and
    // KY lanes already keep — see setSticksAgent. Before this pass the
    // bridge wrote Tello sticks through plain setSticks: they never
    // expired, so a dead command phone left its last stick streaming to
    // the drone, and the pilot's own grab could not refuse them.
    @Volatile private var lastManualMs = 0L
    @Volatile private var agentSticksLive = false
    @Volatile private var agentStickDeadlineMs = 0L

    fun setSticks(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        // Any plain write (FollowMe, TwinPilot, missions, hover/land
        // zeroing) supersedes the bridge's expiring write.
        agentSticksLive = false
        rcLeftRight = leftRight.coerceIn(-100, 100)
        rcForwardBack = forwardBack.coerceIn(-100, 100)
        rcUpDown = upDown.coerceIn(-100, 100)
        rcYaw = yaw.coerceIn(-100, 100)
    }

    /**
     * Agent sticks (the two-phone bridge) EXPIRE — the mirror of
     * WifiUavPilotManager.setSticksAgent / KyUfoPilotManager.setSticksAgent.
     * The bridge refreshes at 10 Hz; if the command phone dies, the rc
     * loop neutrals these sticks after ControlWatchdog.AGENT_STICK_TTL_MS
     * instead of streaming the last command forever. And MANUAL sits
     * under the agent: while the pilot's own sticks are fresh, agent
     * writes are refused at this door (FailsafeLadder.pilotHasSticks).
     */
    fun setSticksAgent(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        val now = System.currentTimeMillis()
        if (lastManualMs > 0L &&
            com.aztlan.antigravity.data.nav.FailsafeLadder.pilotHasSticks(now - lastManualMs)) return
        rcLeftRight = leftRight.coerceIn(-100, 100)
        rcForwardBack = forwardBack.coerceIn(-100, 100)
        rcUpDown = upDown.coerceIn(-100, 100)
        rcYaw = yaw.coerceIn(-100, 100)
        agentStickDeadlineMs = now +
            com.aztlan.antigravity.data.nav.ControlWatchdog.AGENT_STICK_TTL_MS
        agentSticksLive = true
    }

    /**
     * v1.4.18: sticks from a HUMAN (touch sticks, gamepad). Scaled by the SLOW / FAST speed mode like the official Tello app.
     * The AI agent and missions keep using [setSticks] directly, so their speeds are unchanged.
     */
    fun setManualSticks(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        // The pilot's grab is stamped here so the agent door can refuse
        // bridge writes while his sticks are fresh (the ladder's rule).
        lastManualMs = System.currentTimeMillis()
        // v1.4.21: EVERY human stick source (touch sticks, gamepad, Pilot screen) ends a running signature move.
        if (moveRunning && (leftRight != 0 || forwardBack != 0 || upDown != 0 || yaw != 0)) abortMove()
        val k = if (_state.value.fastSpeed) 1f else SLOW_SCALE
        setSticks(
            (leftRight * k).roundToInt(), (forwardBack * k).roundToInt(),
            (upDown * k).roundToInt(), (yaw * k).roundToInt()
        )
    }

    private fun deadzone(v: Int): Int = if (abs(v) < 8) 0 else v

    fun setGamepadSticks(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        gamepadActive = true
        setManualSticks(deadzone(leftRight), deadzone(forwardBack), deadzone(upDown), deadzone(yaw))
    }

    fun setFastSpeed(on: Boolean) {
        _state.update { it.copy(
            fastSpeed = on,
            statusMessage = if (on) "FAST speed: full stick range (about 28.8 km/h max)." else "SLOW speed: gentle sticks (about 10.8 km/h max)."
        ) }
    }

    fun clearGamepadSticks() {
        gamepadActive = false
        setSticks(0, 0, 0, 0)
    }

    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        synchronized(connectionGuard) {
            if (_state.value.connected) return@withContext true
            if (_state.value.connecting) return@withContext false
            _state.value = _state.value.copy(
                connected = false,
                connecting = true,
                statusMessage = "Connecting to the Tello Wi‑Fi network…"
            )
        }
        closeSockets()
        try {
            val wifiNetwork = findWifiNetwork()
                ?: throw IllegalStateException("No Wi‑Fi network is available. Join TELLO-xxxxxx in Android Wi‑Fi settings first.")
            val address = InetAddress.getByName(TELLO_IP)
            telloAddress = address
            val command = DatagramSocket(null)
            val state = DatagramSocket(null)
            command.reuseAddress = true
            state.reuseAddress = true
            // The Tello SDK examples bind the local command receiver to 8889.
            // Some firmware will not answer reliably when the phone uses an
            // arbitrary ephemeral source port.
            command.bind(java.net.InetSocketAddress(COMMAND_PORT))
            state.bind(java.net.InetSocketAddress(STATE_PORT))
            // Tello has no internet route. Bind each socket to the Wi‑Fi
            // network explicitly so Android does not send packets over LTE,
            // another saved Wi‑Fi, or a VPN default route.
            wifiNetwork.bindSocket(command)
            wifiNetwork.bindSocket(state)
            commandSocket = command
            stateSocket = state
            boundNetwork = wifiNetwork
            running.set(true)
            startReplyListener()
            startStateListener()
            _state.value = _state.value.copy(statusMessage = "Wi‑Fi bound. Asking $TELLO_IP for SDK mode…")
            val reply = sendAwait("command", timeoutMs = 4000)
            val ok = reply != null && reply.contains("ok", ignoreCase = true)
            if (ok) {
                lastTelemetryAt = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    connected = true,
                    connecting = false,
                    armed = false,
                    telemetryHealthy = false,
                    statusMessage = "Tello connected. Ready to fly."
                )
                startRcLoop()
                sendAwait("battery?", timeoutMs = 2000)
            } else {
                _state.value = _state.value.copy(
                    connecting = false,
                    statusMessage = "Tello did not answer (got: ${reply ?: "timeout"}). " +
                        "Current Wi‑Fi was bound, but the phone must be on TELLO-xxxxxx, not home Wi‑Fi."
                )
                closeSockets()
            }
            ok
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                connecting = false,
                statusMessage = "Tello connection failed: ${e.message ?: e.javaClass.simpleName}"
            )
            closeSockets()
            false
        }
    }

    private fun findWifiNetwork(): Network? {
        val cm = connectivityManager
            ?: throw IllegalStateException("Android connectivity service is unavailable")
        val candidates = buildList {
            cm.activeNetwork?.let(::add)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                cm.allNetworks.forEach { if (!contains(it)) add(it) }
            }
        }
        val telloNetwork = candidates.firstOrNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@firstOrNull false
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return@firstOrNull false
            val properties = cm.getLinkProperties(network) ?: return@firstOrNull false
            properties.linkAddresses.any { link ->
                link.address.hostAddress?.startsWith("192.168.10.") == true
            }
        }
        if (telloNetwork != null) return telloNetwork
        // Some Android builds do not expose the Wi-Fi link address through
        // LinkProperties immediately after joining the Tello hotspot. Prefer
        // the active Wi-Fi network as a fallback and let the real SDK
        // handshake decide whether 192.168.10.1 is reachable.
        val activeWifi = candidates.firstOrNull { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (activeWifi != null) return activeWifi
        throw IllegalStateException(
            "No Wi-Fi network is available. Join TELLO-xxxxxx in Android Wi-Fi settings, then tap CONNECT."
        )
    }

    suspend fun takeoff(): Boolean {
        val s0 = _state.value
        if (!s0.connected) {
            _state.update { it.copy(statusMessage = "Connect the Tello first.") }
            return false
        }
        if (s0.inAir) {
            _state.update { it.copy(statusMessage = "Already flying. Takeoff not sent.") }
            return false
        }
        // v1.4.18: same battery floor the missions use. An unknown level is refused too (no telemetry yet).
        val bat = s0.batteryPercent
        if (bat !in 0..100) {
            _state.update { it.copy(statusMessage = "Battery level unknown. Wait a moment for telemetry, then take off.") }
            return false
        }
        if (bat < MIN_TAKEOFF_BATTERY) {
            _state.update { it.copy(statusMessage = "Takeoff refused: battery is $bat%, the floor is $MIN_TAKEOFF_BATTERY%. Charge it.") }
            return false
        }
        // v1.4.18: arming is part of takeoff, so every caller (manual, agent, gamepad, missions) gets it.
        if (!s0.armed && !arm()) return false
        setSticks(0, 0, 0, 0)
        _state.update { it.copy(statusMessage = "Takeoff sent. Waiting for the Tello…") }
        val reply = sendAwait("takeoff", timeoutMs = 8000)
        var ok = reply != null && reply.contains("ok", ignoreCase = true)
        if (!ok && reply == null) {
            // No reply is not proof of failure: the Tello can take longer than the timeout. Its own height decides.
            val seen = withTimeoutOrNull(4000L) {
                while (!_state.value.inAir) delay(200L)
                true
            }
            ok = seen == true
        }
        if (ok) { flyingSince = System.currentTimeMillis(); lowBatLandSent = false }
        _state.update { cur ->
            when {
                ok -> cur.copy(flying = true, statusMessage = "Airborne. Sticks are live.")
                reply == null -> cur.copy(statusMessage = "Takeoff sent but the Tello never answered and height did not rise. Watch the drone.")
                else -> cur.copy(statusMessage = "Takeoff refused by the Tello (reply: $reply).")
            }
        }
        return ok
    }

    suspend fun arm(): Boolean {
        if (!_state.value.connected) return false
        val reply = sendAwait("command", timeoutMs = 4000)
        val ok = reply != null && reply.contains("ok", ignoreCase = true)
        _state.value = _state.value.copy(
            armed = ok,
            statusMessage = if (ok) "Tello armed. Takeoff is enabled." else "Arm failed (reply: ${reply ?: "timeout"})."
        )
        return ok
    }

    suspend fun land(): Boolean {
        com.aztlan.antigravity.data.follow.FollowMe.stop("LAND")
        moveAbortRequested = true // v1.4.21: ends a running signature move; its reply is never read as a step ok
        if (!_state.value.connected) return false
        // v1.4.17: LAND goes out IMMEDIATELY. It no longer waits in line behind a pending takeoff/arm reply
        // (sendAwait holds a lock for up to 8 s). Sent twice, 150 ms apart, because this is UDP and can drop.
        setSticks(0, 0, 0, 0)
        sendNow("land")
        delay(150)
        sendNow("land")
        _state.value = _state.value.copy(flying = false, statusMessage = "LAND sent. Watch the drone.")
        return true
    }

    /** HOVER: zero the sticks and tell the Tello to stop and hold position. Safe any time. */
    fun hover() {
        com.aztlan.antigravity.data.follow.FollowMe.stop("HOVER")
        moveAbortRequested = true // v1.4.21: ends a running signature move; its reply is never read as a step ok
        setSticks(0, 0, 0, 0)
        scope.launch { sendNow("stop") }
        _state.update { it.copy(statusMessage = "HOVER sent: holding position.") }
    }

    /** Why a flip / spin must NOT start right now, or null when it may. */
    private fun maneuverRefusal(s: TelloState, minHeightCm: Int): String? = when {
        !s.connected -> "Connect the Tello first."
        !s.telemetryHealthy -> "Telemetry is stale. Wait for the link to recover."
        !s.inAir -> "Fly first: this only works in the air."
        s.batteryPercent !in 0..100 -> "Battery level unknown. Wait for telemetry."
        s.batteryPercent < MIN_MANEUVER_BATTERY -> "Needs at least $MIN_MANEUVER_BATTERY% battery (now ${s.batteryPercent}%)."
        s.heightCm < minHeightCm -> "Fly above ${minHeightCm / 100.0} m first (now ${s.heightCm} cm)."
        else -> null
    }

    /**
     * Runs one blocking SDK maneuver (flip, spin). The 50 ms stick stream is paused while it runs, because the Tello is
     * following the maneuver; it always resumes, even if this is cancelled. LAND and EMERGENCY never wait for it.
     */
    private suspend fun runManeuver(command: String, timeoutMs: Long): String? {
        rcPaused = true
        val reply = try {
            sendAwait(command, timeoutMs)
        } finally {
            rcPaused = moveRunning // v1.4.21: a chained move keeps the stick stream paused between its steps
        }
        return reply
    }

    /** dir: "l", "r", "f" or "b". Manual: keep 2 m free all around and 3 m above. */
    suspend fun flip(dir: String): Boolean {
        if (dir != "l" && dir != "r" && dir != "f" && dir != "b") return false
        val why = maneuverRefusal(_state.value, MIN_FLIP_HEIGHT_CM)
        if (why != null) {
            _state.update { it.copy(statusMessage = "Flip refused: $why") }
            return false
        }
        setSticks(0, 0, 0, 0)
        _state.update { it.copy(statusMessage = "Flip $dir sent. Keep clear.") }
        val reply = runManeuver("flip $dir", 8000L)
        val ok = reply != null && reply.contains("ok", ignoreCase = true)
        _state.update { it.copy(statusMessage = if (ok) "Flip done." else "Flip not confirmed (reply: ${reply ?: "none"}). Watch the drone.") }
        return ok
    }

    /** One full turn on the spot (like the app's 360 shot, without the recording). Needs 0.5 m of free space all around. */
    suspend fun spin360(): Boolean {
        val why = maneuverRefusal(_state.value, MIN_SPIN_HEIGHT_CM)
        if (why != null) {
            _state.update { it.copy(statusMessage = "360 refused: $why") }
            return false
        }
        setSticks(0, 0, 0, 0)
        _state.update { it.copy(statusMessage = "360 turn sent.") }
        val reply = runManeuver("cw 360", 15000L)
        val ok = reply != null && reply.contains("ok", ignoreCase = true)
        _state.update { it.copy(statusMessage = if (ok) "360 done." else "360 not confirmed (reply: ${reply ?: "none"}). Watch the drone.") }
        return ok
    }

    // ------------------------------------------------------------------
    // v1.4.21: signature moves (Up & Away, Circle, Bounce) rebuilt from SDK go / curve.
    // These are this app's own maneuvers, not DJI's: no SDK guide (checked 1.3 / 2.0 / 3.0)
    // has a bounce, circle or up&away command. They run on the same maneuver rail as
    // flip / spin360 (maneuverRefusal + runManeuver), plus clash guards and a real abort.

    @Volatile private var moveRunning = false
    @Volatile private var moveAbortRequested = false

    /** True while a signature move (or the AXIS TEST) is running. Follow Me and missions refuse to start meanwhile. */
    fun isMoveRunning(): Boolean = moveRunning

    /**
     * Pilot abort for a running move: sets the flag the move checks between steps and sends `stop`
     * right away (sendNow does not wait for the maneuver's reply slot). The `ok` that `stop` earns is
     * swallowed by the step that was waiting: it sees the abort flag and reports the move as aborted,
     * never as done. Safe to call when no move is running.
     */
    fun abortMove() {
        if (!moveRunning || moveAbortRequested) return
        moveAbortRequested = true
        scope.launch { sendNow("stop") }
    }

    /** Pilot-relative (forward, left, up) -> wire `go`. The axis signs live in the companion and are set from the AXIS TEST flight. */
    private fun wireGo(xFwd: Int, yLeft: Int, zUp: Int, speed: Int): String =
        "go ${AXIS_X_SIGN * xFwd} ${AXIS_Y_SIGN * yLeft} ${AXIS_Z_SIGN * zUp} $speed"

    /** Pilot-relative (forward, left, up) -> wire `curve` through a mid point to an end point, both relative to the drone now. */
    private fun wireCurve(x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int, speed: Int): String =
        "curve ${AXIS_X_SIGN * x1} ${AXIS_Y_SIGN * y1} ${AXIS_Z_SIGN * z1} ${AXIS_X_SIGN * x2} ${AXIS_Y_SIGN * y2} ${AXIS_Z_SIGN * z2} $speed"

    /** Why a signature move must NOT start right now, or null when it may. */
    private fun moveRefusal(minHeightCm: Int): String? = when {
        !AXES_CONFIRMED -> "Axes are not confirmed yet. Fly the AXIS TEST, note the directions, then set AXES_CONFIRMED = true in TelloPilotManager."
        moveRunning -> "A signature move is already running."
        com.aztlan.antigravity.data.follow.FollowMe.isActive() -> "Follow Me is on. Stop it first."
        com.aztlan.antigravity.data.mission.MissionExecutor.isRunning() -> "An agent mission is running. ABORT it first."
        else -> maneuverRefusal(_state.value, minHeightCm)
    }

    /** Between chained steps the world must still be safe: link healthy, airborne, battery at the maneuver floor. */
    private fun moveStillSafe(minBattery: Int = MIN_MANEUVER_BATTERY): Boolean {
        val s = _state.value
        return s.connected && s.telemetryHealthy && s.inAir && s.batteryPercent >= minBattery && !lowBatLandSent && !moveAbortRequested
    }

    /**
     * Runs one move step through the maneuver rail. Returns null when the step was confirmed ok and the
     * move may continue; otherwise a short reason the move ended (abort, rejection, bad or missing reply).
     */
    private suspend fun moveStep(command: String, timeoutMs: Long): String? {
        if (moveAbortRequested) return "aborted by the pilot"
        val reply = runManeuver(command, timeoutMs)
        if (reply == null && !moveAbortRequested) sendNow("stop") // unknown state after a silent timeout: hover
        return when {
            moveAbortRequested -> "aborted by the pilot"
            reply == null -> "no reply from the drone"
            reply.contains("false", ignoreCase = true) -> "the drone rejected the arc (curve radius rule)"
            !reply.contains("ok", ignoreCase = true) -> "reply: $reply"
            else -> null
        }
    }

    private fun moveStatus(text: String) = _state.update { it.copy(statusMessage = text) }

    /**
     * v1.4.21 AXIS TEST: three small `go` steps (forward, left, up, 50 cm each) so the pilot can watch
     * which way the airframe actually moves on each SDK axis. The drone ends displaced (50 cm forward,
     * left and up of where it started); the pilot flies or lands it back. This is also the first proof
     * that this standard Tello accepts `go` at all: an error reply here settles that before any move is tried.
     * Not gated on AXES_CONFIRMED: it IS the confirmation.
     */
    suspend fun axisTest(): Boolean {
        val why = when {
            moveRunning -> "A signature move is already running."
            com.aztlan.antigravity.data.follow.FollowMe.isActive() -> "Follow Me is on. Stop it first."
            com.aztlan.antigravity.data.mission.MissionExecutor.isRunning() -> "An agent mission is running. ABORT it first."
            else -> maneuverRefusal(_state.value, MIN_SPIN_HEIGHT_CM)
        }
        if (why != null) { moveStatus("AXIS TEST refused: $why"); return false }
        moveRunning = true
        moveAbortRequested = false
        rcPaused = true
        try {
            setSticks(0, 0, 0, 0)
            val steps = listOf(
                Triple("forward", wireGo(50, 0, 0, 30), "1/3 FORWARD 50 cm"),
                Triple("left", wireGo(0, 50, 0, 30), "2/3 LEFT 50 cm"),
                Triple("up", wireGo(0, 0, 50, 30), "3/3 UP 50 cm")
            )
            for ((name, command, label) in steps) {
                moveStatus("AXIS TEST $label sent ($command). Watch which way she moves.")
                val end = moveStep(command, 10_000L)
                if (end != null) {
                    moveStatus("AXIS TEST stopped at $name: $end. Note what she did, then land.")
                    return false
                }
                delay(1_500L)
            }
            moveStatus("AXIS TEST done. Note the three directions, land, and set the AXIS signs + AXES_CONFIRMED in TelloPilotManager.")
            return true
        } finally {
            moveRunning = false
            rcPaused = false
            moveAbortRequested = false
        }
    }

    /**
     * v1.4.21 Up & Away (own rebuild): one `go` - back 3 m and up 1.5 m at 50 cm/s.
     * Space: 4 m clear behind, 3 m above, 1 m each side. A single command cannot be recalled;
     * while it runs the pilot's outs are a stick push (abortMove sends stop), HOVER, LAND and EMERGENCY.
     */
    suspend fun upAndAway(): Boolean {
        val why = moveRefusal(MIN_UPANDAWAY_HEIGHT_CM)
        if (why != null) { moveStatus("Up & Away refused: $why"); return false }
        moveRunning = true
        moveAbortRequested = false
        rcPaused = true
        try {
            setSticks(0, 0, 0, 0)
            moveStatus("Up & Away sent: back 3 m, up 1.5 m. Keep the space behind her clear.")
            val end = moveStep(wireGo(-300, 0, 150, 50), 20_000L)
            moveStatus(
                when {
                    moveAbortRequested -> "Up & Away aborted by the pilot."
                    end == null -> "Up & Away done."
                    else -> "Up & Away not confirmed ($end). Watch the drone."
                }
            )
            return end == null
        } finally {
            moveRunning = false
            rcPaused = false
            moveAbortRequested = false
        }
    }

    /**
     * v1.4.21 Circle (own rebuild): one orbit of the point 2.5 m ahead of the nose, flown as FOUR
     * quarter arcs of `curve` (radius 2.5 m, 30 cm/s, about 13 s each). One half circle would run
     * about 26 s - past the 15 s no-command failsafe the SDK promises - so the orbit is chained in
     * quarters and the world is re-checked between them. Coordinates are relative to the drone at
     * the start of each quarter (forward, left). The nose does NOT track the centre during curve:
     * the SDK gives no yaw channel inside a maneuver, so v1 flies the path only.
     * Space: 5.5 m clear ahead of the start point, 3 m to each side, 3 m above.
     */
    suspend fun circle(): Boolean {
        val why = moveRefusal(MIN_CIRCLE_HEIGHT_CM)
        if (why != null) { moveStatus("Circle refused: $why"); return false }
        moveRunning = true
        moveAbortRequested = false
        rcPaused = true
        try {
            setSticks(0, 0, 0, 0)
            moveStatus("Circle sent: one orbit around the point 2.5 m ahead. Her nose will not track the centre (v1 flies the path).")
            // (midFwd, midLeft, endFwd, endLeft) per quarter, cm, relative to the drone at that quarter's start.
            val quarters = listOf(
                intArrayOf(73, 177, 250, 250),
                intArrayOf(177, -73, 250, -250),
                intArrayOf(-73, -177, -250, -250),
                intArrayOf(-177, 73, -250, 250)
            )
            for ((i, q) in quarters.withIndex()) {
                if (i > 0 && !moveStillSafe()) {
                    moveStatus("Circle stopped after ${i * 90} degrees: link or battery no longer safe. She is hovering; fly or land her.")
                    return false
                }
                val end = moveStep(wireCurve(q[0], q[1], 0, q[2], q[3], 0, 30), 20_000L)
                if (end != null) {
                    moveStatus(
                        if (moveAbortRequested) "Circle aborted by the pilot."
                        else "Circle stopped after ${i * 90} degrees: $end. She is hovering; fly or land her."
                    )
                    return false
                }
            }
            moveStatus("Circle done.")
            return true
        } finally {
            moveRunning = false
            rcPaused = false
            moveAbortRequested = false
        }
    }

    /**
     * v1.4.21 Bounce (own rebuild): three hops in place, up 80 cm and back down at 40 cm/s,
     * re-checking the world between cycles. Runs between about 1 m and 1.8 m.
     * Space: 1 m clear all around, 2.5 m above, flat ground below.
     */
    suspend fun bounce(): Boolean {
        val why = moveRefusal(MIN_BOUNCE_HEIGHT_CM)
        if (why != null) { moveStatus("Bounce refused: $why"); return false }
        moveRunning = true
        moveAbortRequested = false
        rcPaused = true
        try {
            setSticks(0, 0, 0, 0)
            moveStatus("Bounce sent: three hops in place.")
            for (cycle in 1..3) {
                if (cycle > 1 && !moveStillSafe()) {
                    moveStatus("Bounce stopped after ${cycle - 1} hops: link or battery no longer safe. She is hovering; fly or land her.")
                    return false
                }
                for (dz in intArrayOf(80, -80)) {
                    val end = moveStep(wireGo(0, 0, dz, 40), 10_000L)
                    if (end != null) {
                        moveStatus(
                            if (moveAbortRequested) "Bounce aborted by the pilot."
                            else "Bounce stopped: $end. She is hovering; fly or land her."
                        )
                        return false
                    }
                }
            }
            moveStatus("Bounce done.")
            return true
        } finally {
            moveRunning = false
            rcPaused = false
            moveAbortRequested = false
        }
    }

    /**
     * v1.4.22: flies a compiled map route (RouteDisc) as a chain of `go` steps at ROUTE_GO_SPEED_CMS.
     * [goStepsCm] holds (forward, left) centimetre pairs already split and quantised by the route
     * compiler in data/routes/RouteDisc.kt; the route closes back at home by construction.
     * Same rail, gates and abort as the signature moves: AXES_CONFIRMED is required, because an
     * unconfirmed axis would fly the whole route in wrong directions.
     * Review fixes: the route must fit the battery BEFORE it starts (a route is minutes long, not seconds), and the
     * between-steps battery floor is the route reserve (25%), not the 50% flip floor, so a healthy route is never
     * stopped halfway out at 49%.
     */
    suspend fun flyRoute(goStepsCm: List<IntArray>): Boolean {
        val why = moveRefusal(MIN_CIRCLE_HEIGHT_CM)
        if (why != null) { moveStatus("Route refused: $why"); return false }
        if (goStepsCm.isEmpty()) { moveStatus("Route refused: the route compiled to no steps."); return false }
        val speed = com.aztlan.antigravity.data.routes.ROUTE_GO_SPEED_CMS
        val reserve = com.aztlan.antigravity.data.routes.ROUTE_RESERVE_BATTERY_PCT
        val need = com.aztlan.antigravity.data.routes.telloRouteSeconds(goStepsCm)
        val have = com.aztlan.antigravity.data.routes.telloRouteBudgetSeconds(_state.value.batteryPercent)
        if (need > have) {
            moveStatus(
                "Route refused: it needs about ${need.toInt()} s of flight; battery ${_state.value.batteryPercent}% allows about " +
                    "${have.toInt()} s (keeping a $reserve% reserve). Draw a shorter route or fit a fresh battery."
            )
            return false
        }
        moveRunning = true
        moveAbortRequested = false
        rcPaused = true
        try {
            setSticks(0, 0, 0, 0)
            moveStatus("Route sent: ${goStepsCm.size} go steps at $speed cm/s, closing back at home. Her position is an estimate from the plan - watch her, not the map.")
            for ((i, s) in goStepsCm.withIndex()) {
                if (i > 0 && !moveStillSafe(reserve)) {
                    moveStatus("Route stopped at step ${i + 1}/${goStepsCm.size}: link lost or battery under $reserve%. She is hovering; fly or land her.")
                    return false
                }
                val end = moveStep(wireGo(s[0], s[1], 0, speed), 20_000L)
                if (end != null) {
                    moveStatus(
                        if (moveAbortRequested) "Route aborted by the pilot at step ${i + 1}/${goStepsCm.size}."
                        else "Route stopped at step ${i + 1}/${goStepsCm.size}: $end. She is hovering; fly or land her."
                    )
                    return false
                }
            }
            moveStatus("Route done. She should be back over home; land her.")
            return true
        } finally {
            moveRunning = false
            rcPaused = false
            moveAbortRequested = false
        }
    }

    /**
     * EMERGENCY LAND (v42 — Mar's law): the fastest SAFE controlled
     * descent — the SDK land command; motors stop only after
     * touchdown. In v39–v41 this button sent the SDK "emergency"
     * motor cut and the drone fell. The true kill survives ONLY as
     * motorKill(), reached through Mar's explicit emergency words
     * at the intent door.
     */
    fun emergency() {
        com.aztlan.antigravity.data.follow.FollowMe.stop("EMERGENCY LAND")
        moveAbortRequested = true // ends a running signature move; its reply is never read as a step ok
        setSticks(0, 0, 0, 0)
        if (!_state.value.inAir) {
            _state.value = _state.value.copy(
                statusMessage = "Already on the ground — emergency land not sent."
            )
            return
        }
        scope.launch {
            land()
            _state.value = _state.value.copy(
                statusMessage = "Emergency landing sent: fastest safe descent — motors stop only after touchdown."
            )
        }
    }

    /** Cut motors immediately. Mar's explicit emergency words only (intent door) — never a button. */
    fun motorKill() {
        com.aztlan.antigravity.data.follow.FollowMe.stop("EMERGENCY")
        moveAbortRequested = true // v1.4.21: ends a running signature move; its reply is never read as a step ok
        setSticks(0, 0, 0, 0)
        val socket = commandSocket ?: return
        val address = telloAddress ?: return
        scope.launch {
            try {
                val data = "emergency".toByteArray(Charsets.UTF_8)
                socket.send(DatagramPacket(data, data.size, address, COMMAND_PORT))
            } catch (_: Exception) {
            }
            _state.value = _state.value.copy(flying = false, statusMessage = "EMERGENCY stop sent — motors cut.")
        }
    }

    fun disconnect() {
        com.aztlan.antigravity.data.follow.FollowMe.stop("disconnect")
        moveAbortRequested = true // v1.4.21: ends a running signature move; its reply is never read as a step ok
        // Activity teardown can close the socket before an asynchronous emergency
        // coroutine gets scheduled. Send synchronously before shutdown so the
        // safety command is handed to the OS/network stack first.
        // v1.4.17: leaving or disconnecting while in the air now sends LAND, not EMERGENCY. Emergency cuts the
        // motors and the drone falls. Only the EMERGENCY button does that.
        if (_state.value.inAir) sendLandNow()
        running.set(false)
        rcPaused = false
        lowBatLandSent = false
        rcJob?.cancel()
        closeSockets()
        _state.value = TelloState(statusMessage = "Disconnected.")
    }

    private fun sendLandNow() {
        val socket = commandSocket ?: return
        val address = telloAddress ?: return
        val sender = Thread {
            try {
                val data = "land".toByteArray(Charsets.UTF_8)
                socket.send(DatagramPacket(data, data.size, address, COMMAND_PORT))
            } catch (_: Exception) {
            }
        }
        sender.start()
        try { sender.join(500) } catch (_: InterruptedException) {}
    }

    private suspend fun sendNow(command: String) {
        val socket = commandSocket ?: return
        val address = telloAddress ?: return
        val data = command.toByteArray(Charsets.UTF_8)
        withContext(Dispatchers.IO) {
            try { socket.send(DatagramPacket(data, data.size, address, COMMAND_PORT)) } catch (_: Exception) {}
        }
    }

    private fun sendEmergencyNow() {
        val socket = commandSocket ?: return
        val address = telloAddress ?: return
        // disconnect() is called from the main thread (DISCONNECT button, onDestroy),
        // where socket sends throw NetworkOnMainThreadException. Send on a short-lived
        // thread and wait briefly so the packet is out before the sockets close.
        val sender = Thread {
            try {
                val data = "emergency".toByteArray(Charsets.UTF_8)
                socket.send(DatagramPacket(data, data.size, address, COMMAND_PORT))
            } catch (_: Exception) {
                // Teardown must continue even if the network is already unavailable.
            }
        }
        sender.start()
        try { sender.join(500) } catch (_: InterruptedException) {}
    }

    private fun closeSockets() {
        running.set(false)
        rcJob?.cancel()
        stopVideo()
        try { commandSocket?.close() } catch (_: Exception) {}
        try { stateSocket?.close() } catch (_: Exception) {}
        commandSocket = null
        stateSocket = null
        boundNetwork = null
        }

    /** Start the Tello H.264 stream on a supplied SurfaceView surface. */
    suspend fun startVideo(surface: Surface): Boolean = withContext(Dispatchers.IO) {
        if (!_state.value.connected) return@withContext false
        stopVideo()
        try {
            val network = boundNetwork ?: throw IllegalStateException("Tello Wi‑Fi network is not bound")
            val socket = DatagramSocket(null)
            socket.reuseAddress = true
            socket.bind(java.net.InetSocketAddress(VIDEO_PORT))
            network.bindSocket(socket)

            val codec = MediaCodec.createDecoderByType("video/avc")
            val format = MediaFormat.createVideoFormat("video/avc", 960, 720).apply {
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1024 * 1024)
                setInteger(MediaFormat.KEY_MAX_WIDTH, 1920)
                setInteger(MediaFormat.KEY_MAX_HEIGHT, 1080)
                setByteBuffer("csd-0", ByteBuffer.wrap(telloSps))
                setByteBuffer("csd-1", ByteBuffer.wrap(telloPps))
            }
            codec.configure(format, surface, null, 0)
            codec.start()
            videoSocket = socket
            videoCodec = codec
            _state.value = _state.value.copy(statusMessage = "Tello connected. Starting video…")
            val reply = sendAwait("streamon", timeoutMs = 4000)
            if (reply == null || !reply.contains("ok", ignoreCase = true)) {
                stopVideo()
                _state.value = _state.value.copy(statusMessage = "Tello video did not start (reply: ${reply ?: "timeout"}).")
                return@withContext false
            }
            _state.value = _state.value.copy(videoStreaming = true, statusMessage = "Tello command, telemetry, and video live.")
            startVideoDecoderLoop(socket, codec)
            true
        } catch (e: Exception) {
            stopVideo()
            _state.value = _state.value.copy(statusMessage = "Tello video failed: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    @Synchronized
    fun stopVideo() {
        // v1.4.19: tell a running recording first, so its file is finished cleanly.
        try { onVideoStopped?.invoke() } catch (_: Exception) {}
        videoJob?.cancel()
        videoJob = null
        try { videoSocket?.close() } catch (_: Exception) {}
        videoSocket = null
        try { videoCodec?.stop() } catch (_: Exception) {}
        try { videoCodec?.release() } catch (_: Exception) {}
        videoCodec = null
        if (_state.value.videoStreaming) _state.value = _state.value.copy(videoStreaming = false)
    }

    private fun startVideoDecoderLoop(socket: DatagramSocket, codec: MediaCodec) {
        videoJob?.cancel()
        videoJob = scope.launch {
            val packetBuffer = ByteArray(2048)
            val frameBuffer = ByteArray(65536)
            var frameLength = 0
            val info = MediaCodec.BufferInfo()
            while (isActive && running.get() && !socket.isClosed) {
                try {
                    val packet = DatagramPacket(packetBuffer, packetBuffer.size)
                    socket.receive(packet)
                    if (frameLength + packet.length > frameBuffer.size) frameLength = 0
                    System.arraycopy(packet.data, packet.offset, frameBuffer, frameLength, packet.length)
                    frameLength += packet.length
                    // Tello packetizes an Annex-B frame across UDP packets;
                    // a short packet terminates the frame (as in TelloNO).
                    if (packet.length < 1460 && frameLength > 0) {
                        try { frameTap?.invoke(frameBuffer, frameLength) } catch (_: Exception) { /* a recorder problem must never stop the live view */ }
                        val inputIndex = codec.dequeueInputBuffer(10_000)
                        if (inputIndex >= 0) {
                            val input = codec.getInputBuffer(inputIndex) ?: continue
                            input.clear()
                            input.put(frameBuffer, 0, frameLength)
                            codec.queueInputBuffer(inputIndex, 0, frameLength, System.nanoTime() / 1000L, 0)
                        }
                        frameLength = 0
                    }
                    var outputIndex = codec.dequeueOutputBuffer(info, 0)
                    while (outputIndex >= 0) {
                        codec.releaseOutputBuffer(outputIndex, true)
                        outputIndex = codec.dequeueOutputBuffer(info, 0)
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private suspend fun sendAwait(command: String, timeoutMs: Long): String? = commandMutex.withLock {
        val socket = commandSocket ?: return@withLock null
        val address = telloAddress ?: return@withLock null
        // Drain any stale replies so the next one belongs to this command.
        while (replies.tryReceive().isSuccess) { /* discard */ }
        val data = command.toByteArray(Charsets.UTF_8)
        // Callers run on the main thread (button taps); Android forbids socket I/O there.
        withContext(Dispatchers.IO) { socket.send(DatagramPacket(data, data.size, address, COMMAND_PORT)) }
        withTimeoutOrNull(timeoutMs) { replies.receive() }
    }

    private fun startReplyListener() {
        val socket = commandSocket ?: return
        scope.launch {
            val buffer = ByteArray(1024)
            while (isActive && running.get() && !socket.isClosed) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    if (text.isNotEmpty()) {
                        _state.update { it.copy(lastReply = text) }
                        // A bare number is the answer to a "battery?" style query.
                        text.toIntOrNull()?.let { value ->
                            if (value in 0..100) _state.update { it.copy(batteryPercent = value) }
                        }
                        replies.trySend(text)
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun startStateListener() {
        val socket = stateSocket ?: return
        scope.launch {
            val buffer = ByteArray(1024)
            while (isActive && running.get() && !socket.isClosed) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        lastTelemetryAt = System.currentTimeMillis()
                        parseState(text)
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun parseState(text: String) {
        // Format: pitch:0;roll:0;yaw:0;vgx:0;vgy:0;vgz:0;templ:80;temph:82;tof:10;h:0;bat:87;baro:0.00;time:0;agx:0.00;agy:0.00;agz:0.00;
        val fields = HashMap<String, String>()
        for (part in text.split(';')) {
            val kv = part.split(':', limit = 2)
            if (kv.size == 2) fields[kv[0].trim()] = kv[1].trim()
        }
        if (fields.isEmpty()) return
        _state.update { current -> current.copy(
            telemetryHealthy = true,
            telemetryAgeMs = 0L,
            batteryPercent = fields["bat"]?.toIntOrNull() ?: current.batteryPercent,
            heightCm = fields["h"]?.toIntOrNull() ?: current.heightCm,
            tofCm = fields["tof"]?.toIntOrNull() ?: current.tofCm,
            pitch = fields["pitch"]?.toIntOrNull() ?: current.pitch,
            roll = fields["roll"]?.toIntOrNull() ?: current.roll,
            yaw = fields["yaw"]?.toIntOrNull() ?: current.yaw,
            speedX = fields["vgx"]?.toIntOrNull() ?: current.speedX,
            speedY = fields["vgy"]?.toIntOrNull() ?: current.speedY,
            speedZ = fields["vgz"]?.toIntOrNull() ?: current.speedZ,
            flightTimeSec = fields["time"]?.toIntOrNull() ?: current.flightTimeSec,
            tempHighC = fields["temph"]?.toIntOrNull() ?: current.tempHighC
        ) }
    }

    /** v1.4.18: touchdown detection and low-battery auto-land, checked every stick tick. */
    private suspend fun housekeeping() {
        val cur = _state.value
        // The app's flying flag is only a guess. If the Tello has sat at ~0 cm for 6 s it has landed (by itself, by failsafe, by hand).
        if (cur.flying && cur.telemetryHealthy && cur.heightCm <= 10 &&
            System.currentTimeMillis() - flyingSince > 6000L
        ) {
            _state.update { it.copy(flying = false, statusMessage = "Touchdown detected. Ready.") }
            lowBatLandSent = false
            return
        }
        if (AUTO_LAND_BATTERY_PERCENT >= 0 && cur.inAir && cur.telemetryHealthy &&
            cur.batteryPercent in 0..AUTO_LAND_BATTERY_PERCENT && !lowBatLandSent
        ) {
            lowBatLandSent = true
            setSticks(0, 0, 0, 0)
            _state.update { it.copy(statusMessage = "BATTERY CRITICAL ${cur.batteryPercent}%: landing automatically.") }
            sendNow("land")
            delay(150)
            sendNow("land")
        }
    }

    private fun startRcLoop() {
        val socket = commandSocket ?: return
        val address = telloAddress ?: return
        rcJob?.cancel()
        rcJob = scope.launch {
            while (isActive && running.get() && !socket.isClosed) {
                // v1.4.18: a flip / 360 is running; do not talk over it.
                if (rcPaused) { delay(RC_PERIOD_MS); continue }
                try {
                    val age = if (lastTelemetryAt == 0L) Long.MAX_VALUE else System.currentTimeMillis() - lastTelemetryAt
                    val telemetryFresh = age <= 3000L
                    if (!telemetryFresh && _state.value.connected) {
                        _state.value = _state.value.copy(
                            telemetryHealthy = false,
                            telemetryAgeMs = age,
                            statusMessage = "Telemetry stale; sticks neutralized. Check the Tello Wi‑Fi link."
                        )
                    } else if (telemetryFresh && !_state.value.telemetryHealthy) {
                        _state.value = _state.value.copy(
                            telemetryHealthy = true,
                            telemetryAgeMs = age,
                            statusMessage = "Tello telemetry restored. Sticks are live."
                        )
                    } else if (_state.value.connected) {
                        _state.value = _state.value.copy(telemetryAgeMs = age)
                    }
                    housekeeping()
                    // Never continue sending commanded motion on a stale link.
                    // Bridge agent sticks also die on their own deadline: a
                    // command phone that went silent must not leave its last
                    // stick streaming (the streaming lanes' watchdog shape).
                    val agentExpired = agentSticksLive &&
                        System.currentTimeMillis() > agentStickDeadlineMs
                    val live = telemetryFresh && !agentExpired
                    val leftRight = if (live) rcLeftRight else 0
                    val forwardBack = if (live) rcForwardBack else 0
                    val upDown = if (live) rcUpDown else 0
                    val yaw = if (live) rcYaw else 0
                    val text = "rc $leftRight $forwardBack $upDown $yaw"
                    val data = text.toByteArray(Charsets.UTF_8)
                    socket.send(DatagramPacket(data, data.size, address, COMMAND_PORT))
                } catch (_: Exception) {
                    break
                }
                delay(RC_PERIOD_MS)
            }
        }
    }
}
