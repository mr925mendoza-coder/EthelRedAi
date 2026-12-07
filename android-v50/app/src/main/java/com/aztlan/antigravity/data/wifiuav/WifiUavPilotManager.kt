package com.aztlan.antigravity.data.wifiuav

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Link to a "WiFi UAV" family toy drone: the FLOW-WIFI_xxxxxx / LH-X series that fly with the
 * "WiFi UAV" app. Phone gets 192.168.169.x, the drone is 192.168.169.1, UDP port 8800.
 *
 * Ported from turbodrone (backend/protocols/wifi_uav_*.py, backend/utils/wifi_uav_*.py), using
 * its default "fld_compat" path: one UDP socket for both control and video, the drone sends
 * JPEG fragments back from UDP source port 1234 to our ephemeral port.
 *
 * Transport summary:
 *  - START_STREAM  ef 00 04 00, repeated until the first fragment arrives.
 *  - Frame requests (native ACK shaped, ef 02 ...) sent after every completed frame.
 *  - Control packet (124 bytes, ef 02 7c 00 ...) at ~50 Hz with the 66 14 ... command embedded.
 *  - Video: 0x93 0x01 fragments, 56-byte header, JPEG payload without headers (rebuilt locally).
 *
 * UNTESTED ON HARDWARE. Stick directions and the takeoff/land bit follow turbodrone's K417/D16
 * testing; the LH-X77PRO itself is not on its list. Always run props-off first.
 */
data class WifiUavState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val flying: Boolean = false,
    val rxPackets: Long = 0,
    val rxFrames: Long = 0,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val speed: WifiUavSpeed = WifiUavSpeed.LOW,
    val trimPitch: Int = 0,
    val trimRoll: Int = 0,
    val avoidance: Boolean = true,
    val calibrating: Boolean = false,
    val armed: Boolean = false,
    val testFlow88: Boolean = false,
    val testSwapRollYaw: Boolean = false,
    val testCalibStickPattern: Boolean = false,
    /** Fleet 0.1.30 watchdog: how many times the dead man's switch has caught a stalled control loop, and whether it is holding her right now. */
    val watchdogEvents: Int = 0,
    val watchdogHover: Boolean = false,
    /** Fleet 0.1.31: who is flying her right now, per FailsafeLadder (GROUND/STREAM/AGENT/MANUAL/WATCHDOG/LANDING). */
    val failsafeFloor: String = "GROUND",
    val statusMessage: String = "Not connected. Join the drone Wi-Fi (FLOW-WIFI_xxxxx), then tap CONNECT."
)

/** Client-side stick scaling around center (the drone has no speed command). Powers on LOW, like the factory app. */
enum class WifiUavSpeed(val scale: Float) { LOW(0.30f), MEDIUM(0.60f), HIGH(1.00f) }

class WifiUavPilotManager(app: Context) {

    companion object {
        const val DRONE_IP = "192.168.169.1"
        const val DRONE_PORT = 8800
        const val SUBNET_PREFIX = "192.168.169."

        // FLOW-WIFI behavior (v1.4.7 + FLOW-WIFI patch). Timings follow maritaca-e88-controller's FLOW-WIFI driver.
        private const val CONTROL_PERIOD_MS = 40L          // 25 Hz while flying (was 50 Hz)
        private const val IDLE_HEARTBEAT_MS = 2000L        // grounded: slow heartbeat, throttle at MIN
        private const val KEEPALIVE_PORT = 7099            // "01 01" once a second, like the vendor apps
        private const val KEEPALIVE_PERIOD_MS = 1000L
        private const val TAKEOFF_CMD_HOLD_MS = 1000L      // one-key takeoff bit held a full second (was 4 frames)
        private const val TAKEOFF_LOCKOUT_MS = 500L        // sticks forced neutral right after takeoff
        private const val LAND_CMD_HOLD_MS = 1000L
        private const val UNLOCK_SETTLE_MS = 1000L
        private const val TOGGLE_DEBOUNCE_MS = 500L       // only if the pilot taps faster than any real press; not a tuning value
        private const val LAND_TOTAL_MS = 10_000L          // v1.4.25: was 2000. After this the app sends throttle MIN (idle). At 2 s the drone was still descending, so MIN cut the motors midair and it dropped. 10 s of neutral sticks lets the drone land itself first.
        private const val EMERGENCY_HOLD_MS = 1000L
        private const val AXIS_NEUTRAL = 128
        private const val AXIS_MIN = 0
        /** Default packet form. false = the 124-byte layout (carries this app's video requests). The 88-byte form is a bench TEST toggle only. */
        private const val USE_FLOW88_PACKET = false

        // Factory stick shaping (roll / pitch / yaw): deadzone -> expo -> speed scale -> clamp -> trim.
        private const val STICK_DEADZONE = 0.12f
        private const val STICK_EXPO = 0.40f
        private const val BAND_MIN = 63                    // WiFi-UAV captures sit ~63..191 around 128
        private const val BAND_MAX = 191
        private const val YAW_DEAD_LO = 104                // decompiled FlyController: yaw bytes 104..152 collapse to 128
        private const val YAW_DEAD_HI = 152
        const val TRIM_MAX = 10                            // v1.4.24: was 31. At LOW speed a full stick is only ~19 counts, so a big trim beat the stick (ran away, would not come back)
        private const val CALIBRATE_HOLD_MS = 1000L
        private const val TILT_HOLD_MS = 600L          // Fleet 0.1.22: one tilt tap holds the bits this long (a visible camera step)
        private const val PREFS = "wifiuav_lane"
        // Mode byte (inner command byte 7), per turbodrone's WiFi-UAV decompile: 0x01 headless, 0x02 high/low =
        // throttle-centered (baro hold) mode. 0x02 must stay set, or throttle stops being a centered climb rate.
        private const val MODE_REST = 0x02
        private const val MODE_HEADLESS = 0x03
        private const val ONE_SHOT_REPEAT = 4

        private const val FLAG_TAKEOFF_OR_LAND = 0x01
        private const val FLAG_STOP = 0x02
        private const val FLAG_CALIBRATION = 0x04
        private const val TILT_UP_STATE = 2      // v1.4.26: cmd bits 10 = 0x80, UP per turbodrone's test. Swap with DOWN if the bench shows it reversed.
        private const val TILT_DOWN_STATE = 1    // cmd bits 01 = 0x40

        private const val SLOT_EMPTY = 0
        private const val SLOT_RECEIVING = 1
        private const val SLOT_COMPLETE = 2
        private const val SLOT_DELIVERED = 3
        private const val SLOT_DROPPED = 4

        private const val FRAME_TIMEOUT_MS = 80L
        private const val MAX_RETRIES = 3
        private const val LINK_STALL_MS = 4000L
        private const val FIRST_ANSWER_TIMEOUT_MS = 6000L

        private val START_STREAM = byteArrayOf(0xEF.toByte(), 0x00, 0x04, 0x00)

        // 66 14 <yaw/roll/...> neutral extended command, embedded in frame requests.
        private val NEUTRAL_EXTENDED_COMMAND = byteArrayOf(
            0x66, 0x14, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x00, 0x02,
            0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0x02, 0x99.toByte()
        )
        private val DEFAULT_QUALITY = byteArrayOf(0x32, 0x4b, 0x14, 0x2d, 0x00)

        // Static pieces of the 124-byte control packet, 1:1 from turbodrone packet dumps.
        private val CTRL_HEADER = byteArrayOf(
            0xEF.toByte(), 0x02, 0x7c, 0x00, 0x02, 0x02, 0x00, 0x01, 0x02, 0x00, 0x00, 0x00
        )
        private val CTRL_COUNTER1_SUFFIX = byteArrayOf(0x00, 0x00, 0x14, 0x00, 0x66, 0x14)
        private val CTRL_CHECKSUM_SUFFIX = ByteArray(51).also {
            it[0] = 0x99.toByte()
            it[45] = 0x32; it[46] = 0x4b; it[47] = 0x14; it[48] = 0x2d // then 00 00
        }
        private val CTRL_COUNTER2_SUFFIX = byteArrayOf(
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00,
            0x00, 0x00, 0x14, 0x00, 0x00, 0x00,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()
        )
        private val CTRL_COUNTER3_SUFFIX = byteArrayOf(
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x03, 0x00, 0x00, 0x00, 0x10, 0x00,
            0x00, 0x00
        )

        private val LUMA_QT = intArrayOf(
            16, 11, 10, 16, 24, 40, 51, 61,
            12, 12, 14, 19, 26, 58, 60, 55,
            14, 13, 16, 24, 40, 57, 69, 56,
            14, 17, 22, 29, 51, 87, 80, 62,
            18, 22, 37, 56, 68, 109, 103, 77,
            24, 35, 55, 64, 81, 104, 113, 92,
            49, 64, 78, 87, 103, 121, 120, 101,
            72, 92, 95, 98, 112, 100, 103, 99
        )
        private val CHROMA_QT = intArrayOf(
            17, 18, 24, 47, 99, 99, 99, 99,
            18, 21, 26, 66, 99, 99, 99, 99,
            24, 26, 56, 99, 99, 99, 99, 99,
            47, 66, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99
        )
    }

    private val connectivityManager =
        app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(WifiUavState())
    val state: StateFlow<WifiUavState> = _state.asStateFlow()
    private val _frame = MutableStateFlow<Bitmap?>(null)
    val frame: StateFlow<Bitmap?> = _frame.asStateFlow()

    @Volatile private var socket: DatagramSocket? = null
    private var address: InetAddress? = null
    private val running = AtomicBoolean(false)
    private val connecting = AtomicBoolean(false)
    private var rxJob: Job? = null
    private var controlJob: Job? = null
    private var watchdogJob: Job? = null

    // Sticks in -100..100
    @Volatile private var rcRoll = 0
    @Volatile private var rcPitch = 0
    @Volatile private var rcThrottle = 0
    @Volatile private var rcYaw = 0
    @Volatile private var headless = false
    @Volatile private var speed = WifiUavSpeed.LOW
    @Volatile private var trimPitch = 0
    @Volatile private var trimRoll = 0
    @Volatile private var avoidanceOn = true
    @Volatile private var calibrateUntil = 0L
    // Bench test toggles (reset to the safe defaults on every launch).
    @Volatile private var testFlow88 = USE_FLOW88_PACKET
    @Volatile private var testSwapRollYaw = false
    @Volatile private var testCalibStickPattern = false
    private val prefs: SharedPreferences? = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Time-based one-shot windows (epoch ms).
    @Volatile private var takeoffLockoutUntil = 0L
    @Volatile private var landUntil = 0L
    @Volatile private var emergencyUntil = 0L

    private var ctr1 = 0x0000
    private var ctr2 = 0x0001
    private var ctr3 = 0x0002

    // Video assembly state (touched only by rx thread + watchdog, guarded by videoLock)
    private val videoLock = Any()
    private val ack = AckState()
    @Volatile private var currentFid = 1L
    @Volatile private var lastReqAt = 0L
    @Volatile private var lastRxAt = 0L
    @Volatile private var streamStarted = false
    @Volatile private var retryCount = 0
    private val jpegHeaderCache = HashMap<Long, ByteArray>()

    // ------------------------------------------------------------------ //
    // Public API
    // ------------------------------------------------------------------ //

    /**
     * v1.4.24 readout for the manual screen: what the app is asking for and the exact bytes going out right now.
     * [stick percent R, P, T, Y, then byte R, P, T, Y, then trim pitch, trim roll]. Read-only; touches nothing.
     */
    fun liveReadout(): IntArray {
        val c = liveControls()
        return intArrayOf(rcRoll, rcPitch, rcThrottle, rcYaw, c[0], c[1], c[2], c[3], trimPitch, trimRoll)
    }

    /** Sticks in -100..100. Release = 0 on every axis. */
    // v1.4.25 dead-man's switch: sticks from the manual screen only count for 500 ms after the last refresh.
    // If the UI loses the stick (finger lifted while the view moved, panel hidden), the drone gets neutral by itself.
    @Volatile private var stickDeadline = Long.MAX_VALUE

    /** Manual screen only: same as setSticks, but the values expire unless the screen keeps refreshing them. */
    fun setSticksHeld(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        setSticks(leftRight, forwardBack, upDown, yaw)
        stickDeadline = System.currentTimeMillis() + 500L
        lastManualMs = System.currentTimeMillis()
        com.aztlan.antigravity.data.nav.DroneTwin.noteSticks(rcRoll, rcPitch, rcThrottle, rcYaw, true)
    }

    fun setSticks(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        stickDeadline = Long.MAX_VALUE // agent missions etc. do not expire
        rcRoll = leftRight.coerceIn(-100, 100)
        rcPitch = forwardBack.coerceIn(-100, 100)
        rcThrottle = upDown.coerceIn(-100, 100)
        rcYaw = yaw.coerceIn(-100, 100)
        com.aztlan.antigravity.data.nav.DroneTwin.noteSticks(rcRoll, rcPitch, rcThrottle, rcYaw, false)
    }

    /**
     * Fleet 0.1.30: agent sticks (FollowMe, TwinPilot) EXPIRE. The loops
     * that write them refresh at 150–200 ms; if one of them dies, its last
     * command must not fly the drone forever — after the TTL the stream
     * neutrals itself (the existing stickDeadline machinery in
     * liveControls) and she hovers on the spot.
     */
    fun setSticksAgent(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        // Fleet 0.1.31: MANUAL sits under the agent and a grab always wins —
        // while the pilot's own sticks are fresh, agent writes are refused
        // at the door (the agents see the MANUAL floor and yield out loud).
        val now = System.currentTimeMillis()
        if (lastManualMs > 0L &&
            com.aztlan.antigravity.data.nav.FailsafeLadder.pilotHasSticks(now - lastManualMs)) return
        lastAgentMs = now
        setSticks(leftRight, forwardBack, upDown, yaw)
        stickDeadline = System.currentTimeMillis() +
            com.aztlan.antigravity.data.nav.ControlWatchdog.AGENT_STICK_TTL_MS
    }

    // ---- Fleet 0.1.30 control watchdog (dead man's switch) ----
    @Volatile private var lastControlSentMs = 0L
    @Volatile private var watchdogHolding = false
    @Volatile private var lastManualMs = 0L
    @Volatile private var lastAgentMs = 0L
    private var controlWatchdogThread: Thread? = null
    private var watchdogEventCount = 0

    /**
     * ONE-KEY BIT = ONE SINGLE-PACKET PULSE (turbodrone WifiUavRcModel: the takeoff/land flag is a one-shot that is
     * cleared right after one control packet is built; the stock app samples a button state every ~50 ms).
     * The drone steps through: unlock (ARM) -> lift off (TAKEOFF) -> land (LAND), one pulse each (manual key 8).
     * Holding the bit for a second sends many pulses and a LONG press is emergency stop, which is what killed ARM.
     */
    private val togglePulses = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var lastToggleAt = 0L
    /** v42: when the last toggle pulse actually went on the wire (emission-side spacing). */
    @Volatile private var lastPulseSentAt = 0L

    // CAMERA TILT. Source: turbodrone wifi_uav_rc_protocol_adapter (the decompile this lane was ported from):
    // the command byte (inner byte 6) carries camera tilt in its TOP TWO BITS: state 1 = 0x40, state 2 = 0x80, 0 = neutral.
    // Turbodrone's own test has state 2 = UP, state 1 = DOWN. Not gated on flying: the factory remote tilts on the ground.
    // If this airframe answers reversed, swap the two constants.
    //
    // Fleet 0.1.22 REWORK (owner's bench verdict on the old design: "it doesn't do that either"):
    // the v1.4.26 design put the tilt bits in EXACTLY ONE packet (take() consumed the pulse) inside a
    // stream that only runs at full rate while armed/flying — on the ground the pulse could wait up to
    // the 2 s idle heartbeat, and one 40 ms packet is shorter than the step this camera motor takes
    // per key press on the factory remote. Now tilt is a HELD state with a floor: tiltHold() sets the
    // state and every packet carries it for at least TILT_HOLD_MS (and the stream runs at full rate
    // while a tilt is live); tiltRelease() clears it when a stick centres. One tap = one visible step.
    private val tiltPulses = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var tiltState = 0
    @Volatile private var tiltHoldUntil = 0L

    /** Hold the tilt in [up] direction: every control packet carries the bits for at least TILT_HOLD_MS. Returns the bits, or 0 if not linked. */
    fun tiltHold(up: Boolean): Int {
        if (!_state.value.connected) return 0
        val st = if (up) TILT_UP_STATE else TILT_DOWN_STATE
        tiltState = st
        tiltHoldUntil = System.currentTimeMillis() + TILT_HOLD_MS
        return (st and 0x03) shl 6
    }

    /** One tap of TILT / the CAM TILT stick: a held step, long enough for the camera motor to move. */
    fun tiltPulse(up: Boolean): Int = tiltHold(up)

    /** The CAM TILT stick centred: stop holding the tilt state. */
    fun tiltRelease() { tiltHoldUntil = 0L; tiltState = 0 }

    /**
     * Queue exactly one pulse (v42 fix). The pulse is counted NOW,
     * synchronously — v39–v41 deferred the count through a
     * fire-and-forget coroutine while the caller flipped the
     * armed/flying flags immediately, so a deferred pulse lost to
     * a cancel or a socket close left the flags one step ahead of
     * the drone (the rotated buttons Mar reported). The minimum
     * spacing between pulses is enforced where the truth lives —
     * at emission, in innerCommand: a queued pulse waits in the
     * counter until TOGGLE_DEBOUNCE_MS has passed since the last
     * pulse actually SENT, and is never dropped.
     */
    private fun queueToggle() {
        togglePulses.incrementAndGet()
    }

    /** TAKEOFF = pulse #2. Needs ARM (pulse #1) first, otherwise this pulse would only be the unlock. */
    fun takeoff(): Boolean {
        val now = System.currentTimeMillis()
        val st = _state.value
        if (!st.connected) return false
        // v42: the step is decided by WifiUavStep — a pulse goes out
        // only when takeoff is truly the next step.
        val d = WifiUavStep.decide(st.armed, st.flying, WifiUavStep.Action.TAKEOFF)
        if (!d.sendPulse) {
            _state.value = st.copy(statusMessage = d.note)
            return false
        }
        landUntil = 0L; emergencyUntil = 0L
        queueToggle()
        takeoffLockoutUntil = now + TAKEOFF_LOCKOUT_MS
        _state.value = st.copy(flying = d.flying, armed = d.armed)
        return true
    }
    /**
     * AI path: ARM (pulse #1), let the props come up, then TAKEOFF (pulse #2). The pilot's one CONFIRM covers both.
     * UNLOCK_SETTLE_MS is about a human tap interval; it is the one number here that is not from a source.
     */
    suspend fun armAndTakeoff(): Boolean {
        if (!_state.value.connected || _state.value.flying) return false
        if (!_state.value.armed) {
            if (!arm()) return false
            delay(UNLOCK_SETTLE_MS)
            if (!_state.value.armed || !_state.value.connected) return false   // EMERGENCY / disconnect during the wait
        }
        return takeoff()
    }

    /** LAND = pulse #3. Same bit as takeoff; sticks neutral while the drone lands itself. */
    fun land() {
        val st = _state.value
        // v42 fix: land() ran UNGUARDED in v39–v41 — no connected
        // check, no flying check — so any land call while grounded
        // or merely armed (bridge word, watchdog, stale UI state)
        // queued the pulse the drone reads as a TAKEOFF. The step
        // is now decided by WifiUavStep: not flying → no pulse,
        // refused in words.
        val d = WifiUavStep.decide(st.armed, st.flying, WifiUavStep.Action.LAND)
        if (!st.connected || !d.sendPulse) {
            if (st.connected) _state.value = st.copy(statusMessage = d.note)
            return
        }
        com.aztlan.antigravity.data.follow.FollowMe.stop("LAND")
        val now = System.currentTimeMillis()
        takeoffLockoutUntil = 0L
        queueToggle()
        landUntil = now + LAND_TOTAL_MS
        _state.value = st.copy(
            flying = d.flying, armed = d.armed,
            statusMessage = "Landing: the drone lands itself. Sticks held neutral for ${LAND_TOTAL_MS / 1000} s. " +
                "EMERGENCY LAND brings her down fast — motors stop only after touchdown."
        )
    }
    /**
     * Gyro correction (manual 5.2): drone level and on the ground. Holds the calibrate command 1 s.
     * Acceptance is the drone light: fast flash, then solid. Refused while flying or landing.
     */
    fun calibrate(): Boolean {
        val now = System.currentTimeMillis()
        if (!_state.value.connected || _state.value.flying || now < landUntil || now < emergencyUntil) return false
        calibrateUntil = now + CALIBRATE_HOLD_MS
        _state.value = _state.value.copy(calibrating = true, statusMessage = "Calibrating gyro. Keep the drone level. Light: fast flash, then solid.")
        scope.launch { delay(CALIBRATE_HOLD_MS + 100); _state.value = _state.value.copy(calibrating = false) }
        return true
    }
    /**
     * ARM = UNLOCK = pulse #1 (manual 5.3: props spin together; 5.4: the same key then lifts off, then lands).
     * Sticks stay neutral/centered afterwards; the app keeps streaming controls so the drone stays unlocked.
     */
    fun arm(): Boolean {
        val now = System.currentTimeMillis()
        val st = _state.value
        if (!st.connected || now < landUntil || now < emergencyUntil) return false
        // v42: the step is decided by WifiUavStep (already armed or
        // flying → no pulse, stated in words).
        val d = WifiUavStep.decide(st.armed, st.flying, WifiUavStep.Action.ARM)
        if (!d.sendPulse) {
            _state.value = st.copy(statusMessage = d.note)
            return false
        }
        queueToggle()
        _state.value = st.copy(armed = d.armed, statusMessage = "Unlock sent. Motors idle until TAKEOFF. EMERGENCY LAND brings her down — motors stop only on the ground.")
        return true
    }
    fun calibrateGyro() { calibrate() }
    fun toggleHeadless() { headless = !headless }
    /** Bridge mode door: BridgeApply sets headless by value, so it needs to read the current state. */
    fun isHeadless(): Boolean = headless

    fun setSpeed(tier: WifiUavSpeed) { speed = tier; _state.value = _state.value.copy(speed = tier) }

    /** Trim counts, +-[TRIM_MAX], summed into the axis byte after shaping. Saved on the phone. */
    fun setTrims(pitch: Int, roll: Int) {
        trimPitch = pitch.coerceIn(-TRIM_MAX, TRIM_MAX)
        trimRoll = roll.coerceIn(-TRIM_MAX, TRIM_MAX)
        _state.value = _state.value.copy(trimPitch = trimPitch, trimRoll = trimRoll)
    }
    fun nudgeTrim(dPitch: Int, dRoll: Int) = setTrims(trimPitch + dPitch, trimRoll + dRoll)

    /** Obstacle avoidance <-> height-setting mode (manual key 9). UI state only: no wire bit is known for it. */
    fun toggleAvoidance() {
        avoidanceOn = !avoidanceOn
        _state.value = _state.value.copy(avoidance = avoidanceOn)
    }

    fun setTestFlow88(on: Boolean) { testFlow88 = on; _state.value = _state.value.copy(testFlow88 = on) }
    fun setTestSwapRollYaw(on: Boolean) { testSwapRollYaw = on; _state.value = _state.value.copy(testSwapRollYaw = on) }
    fun setTestCalibStickPattern(on: Boolean) { testCalibStickPattern = on; _state.value = _state.value.copy(testCalibStickPattern = on) }

    /**
     * EMERGENCY LAND (v42 — Mar's law): the fastest SAFE controlled
     * descent. Flying → the landing step (one pulse, sticks neutral
     * for the landing window); the motors keep running until she
     * is on the ground. On the ground → NO pulse at all: on this
     * one-key drone a pulse now would lift her. In v39–v41 this
     * button held the STOP bit — a motor kill in the air, the drone
     * fell — which is why Mar's "EMERGENCY LAND" dropped her.
     * The true in-air kill survives ONLY as motorKill(), reached
     * through Mar's explicit emergency words at the intent door.
     */
    fun emergency() {
        val st = _state.value
        val d = WifiUavStep.decide(st.armed, st.flying, WifiUavStep.Action.EMERGENCY_LAND)
        if (!st.connected || !d.sendPulse) {
            if (st.connected) _state.value = st.copy(statusMessage = d.note)
            return
        }
        com.aztlan.antigravity.data.follow.FollowMe.stop("EMERGENCY LAND")
        setSticks(0, 0, 0, 0)
        val now = System.currentTimeMillis()
        takeoffLockoutUntil = 0L
        queueToggle()
        landUntil = now + LAND_TOTAL_MS
        _state.value = st.copy(
            flying = d.flying, armed = d.armed,
            statusMessage = "Emergency landing: fastest safe descent, sticks held neutral for ${LAND_TOTAL_MS / 1000} s. Motors stop only after touchdown."
        )
    }

    /**
     * The true motor kill: holds the STOP bit; the drone WILL fall.
     * NOT wired to any button (v42) — the only caller is
     * GeminiIntentParser's EMERGENCY action, Mar's own explicit
     * emergency words through the confirmed-action door.
     */
    fun motorKill() {
        com.aztlan.antigravity.data.follow.FollowMe.stop("EMERGENCY")
        setSticks(0, 0, 0, 0)
        togglePulses.set(0); takeoffLockoutUntil = 0L; landUntil = 0L
        emergencyUntil = System.currentTimeMillis() + EMERGENCY_HOLD_MS
        _state.value = _state.value.copy(flying = false, armed = false)
    }

    fun findWifiNetwork(): Network? {
        val cm = connectivityManager ?: return null
        val all = buildList {
            cm.activeNetwork?.let(::add)
            cm.allNetworks.forEach { if (!contains(it)) add(it) }
        }
        return all.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                cm.getLinkProperties(n)?.linkAddresses?.any {
                    it.address.hostAddress?.startsWith(SUBNET_PREFIX) == true
                } == true
        }
    }

    /** Opens the link and waits for the drone to answer with video. True only if it answered. */
    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        if (running.get()) return@withContext _state.value.connected
        if (!connecting.compareAndSet(false, true)) return@withContext false
        try {
            _state.value = _state.value.copy(connecting = true, statusMessage = "Binding to the drone Wi-Fi…")
            val wifi = findWifiNetwork()
            if (wifi == null) {
                _state.value = _state.value.copy(
                    connecting = false,
                    statusMessage = "No Wi-Fi with a 192.168.169.x address. Join FLOW-WIFI_xxxxx in Android settings first."
                )
                return@withContext false
            }
            val addr = InetAddress.getByName(DRONE_IP)
            val s = DatagramSocket(null)
            s.reuseAddress = true
            s.bind(java.net.InetSocketAddress(0))
            wifi.bindSocket(s)
            s.soTimeout = 250
            socket = s
            address = addr
            resetVideoState()
            // Factory power-on state: LOW speed, avoidance ON, saved trims restored.
            speed = WifiUavSpeed.LOW
            avoidanceOn = true
            // v1.4.24: trim always starts at ZERO and is no longer restored. A saved trim made a released stick keep moving the drone.
            trimPitch = 0
            trimRoll = 0
            try { prefs?.edit()?.remove("trimPitch")?.remove("trimRoll")?.apply() } catch (_: Exception) {}
            _state.value = _state.value.copy(
                speed = speed, avoidance = true, trimPitch = trimPitch, trimRoll = trimRoll, calibrating = false, armed = false
            )
            running.set(true)
            startReceiver(s)
            // Kick off the stream only after the receiver is draining the socket.
            sendRaw(START_STREAM)
            synchronized(videoLock) { sendFrameRequest(0) }
            startWarmupAndWatchdog()
            startControlLoop()
            _state.value = _state.value.copy(statusMessage = "Link open to $DRONE_IP:$DRONE_PORT. Waiting for the drone to answer…")

            val deadline = System.currentTimeMillis() + FIRST_ANSWER_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline && _state.value.rxPackets == 0L) delay(100)
            if (_state.value.rxPackets == 0L) {
                closeSocket()
                _state.value = WifiUavState(
                    statusMessage = "Joined 192.168.169.x but the drone sent nothing back. Close other drone apps " +
                        "(it accepts one phone at a time), power-cycle the drone, rejoin its Wi-Fi, tap CONNECT."
                )
                return@withContext false
            }
            _state.value = _state.value.copy(
                connected = true, connecting = false,
                statusMessage = "WiFi UAV drone connected (LOW speed). Calibrate on a level surface before takeoff."
            )
            true
        } catch (e: Exception) {
            closeSocket()
            _state.value = WifiUavState(statusMessage = "WiFi UAV connect failed: ${e.message ?: e.javaClass.simpleName}")
            false
        } finally {
            connecting.set(false)
        }
    }

    fun disconnect() {
        com.aztlan.antigravity.data.follow.FollowMe.stop("disconnect")
        closeSocket()
        _frame.value = null
        _state.value = WifiUavState()
    }

    // ------------------------------------------------------------------ //
    // Control
    // ------------------------------------------------------------------ //

    private fun startControlLoop() {
        controlJob?.cancel()
        controlJob = scope.launch {
            var lastSent = 0L
            var lastKeep = 0L
            while (isActive && running.get()) {
                val now = System.currentTimeMillis()
                // Keepalive on 7099 ("01 01", 1 Hz), same as the vendor apps.
                if (now - lastKeep >= KEEPALIVE_PERIOD_MS) {
                    lastKeep = now
                    sendRaw(byteArrayOf(0x01, 0x01), KEEPALIVE_PORT)
                }
                val active = _state.value.flying || _state.value.armed || now < landUntil || now < emergencyUntil || now < calibrateUntil || togglePulses.get() > 0 || tiltPulses.get() > 0 || now < tiltHoldUntil
                if (active || now - lastSent >= IDLE_HEARTBEAT_MS) {
                    lastSent = now
                    try { sendRaw(buildControlPacket()); lastControlSentMs = System.currentTimeMillis() } catch (_: Exception) {}
                }
                delay(CONTROL_PERIOD_MS)
            }
        }
        startControlWatchdog()
    }

    /**
     * Fleet 0.1.30: the dead man's switch. A PLAIN THREAD, not a coroutine —
     * a stalled dispatcher must not be able to stall the watcher. While she
     * is flying it checks the control loop's last successful send:
     * HOVER_AFTER_MS of silence -> it sends neutral packets itself (she
     * hovers instead of falling); LAND_AFTER_MS -> it runs the lane's own
     * land() and keeps the stream alive until she is down. Recovery stands
     * it down, out loud, in the state.
     */
    private fun startControlWatchdog() {
        if (controlWatchdogThread?.isAlive == true) return
        val brain = com.aztlan.antigravity.data.nav.ControlWatchdog()
        controlWatchdogThread = Thread {
            var landCalled = false
            while (running.get()) {
                try { Thread.sleep(100) } catch (_: InterruptedException) { break }
                val now = System.currentTimeMillis()
                val st = _state.value
                // Fleet 0.1.31: publish the floor — who is flying her right now.
                val floorName = com.aztlan.antigravity.data.nav.FailsafeLadder.floor(
                    flying = st.flying,
                    landing = now < landUntil,
                    watchdogHolding = watchdogHolding,
                    manualAgeMs = if (lastManualMs == 0L) Long.MAX_VALUE else now - lastManualMs,
                    agentAgeMs = if (lastAgentMs == 0L) Long.MAX_VALUE else now - lastAgentMs
                ).name
                if (floorName != st.failsafeFloor) {
                    _state.value = _state.value.copy(failsafeFloor = floorName)
                }
                if (!st.flying) {
                    // A watchdog landing still needs the stream until landUntil passes.
                    if (landCalled && now < landUntil) {
                        try { sendRaw(buildControlPacket()) } catch (_: Exception) {}
                        try { Thread.sleep(30) } catch (_: InterruptedException) { break }
                    } else {
                        if (watchdogHolding) watchdogHolding = false
                        landCalled = false
                    }
                    continue
                }
                val gap = if (lastControlSentMs == 0L) 0L else now - lastControlSentMs
                when (brain.decide(st.flying, gap)) {
                    com.aztlan.antigravity.data.nav.ControlWatchdog.Action.HOVER -> {
                        if (!watchdogHolding) {
                            watchdogHolding = true
                            watchdogEventCount++
                            _state.value = _state.value.copy(
                                watchdogEvents = watchdogEventCount, watchdogHover = true,
                                statusMessage = "WATCHDOG: the control loop stalled — I am holding her in a hover myself."
                            )
                        }
                        try { sendRaw(buildControlPacket()) } catch (_: Exception) {}
                        try { Thread.sleep(30) } catch (_: InterruptedException) { break }
                    }
                    com.aztlan.antigravity.data.nav.ControlWatchdog.Action.LAND -> {
                        if (!landCalled) {
                            landCalled = true
                            watchdogHolding = true
                            _state.value = _state.value.copy(
                                watchdogEvents = watchdogEventCount, watchdogHover = true,
                                statusMessage = "WATCHDOG: control loop still stalled — landing her myself."
                            )
                            land()
                        }
                        try { sendRaw(buildControlPacket()) } catch (_: Exception) {}
                        try { Thread.sleep(30) } catch (_: InterruptedException) { break }
                    }
                    com.aztlan.antigravity.data.nav.ControlWatchdog.Action.NONE -> {
                        if (watchdogHolding) {
                            watchdogHolding = false
                            _state.value = _state.value.copy(
                                watchdogHover = false,
                                statusMessage = "Control loop recovered — the watchdog held her and is standing down."
                            )
                        }
                    }
                }
            }
        }.apply { isDaemon = true; name = "wifi-uav-control-watchdog" }
        controlWatchdogThread?.start()
    }

    /** Deadzone (0.12, rescaled) then expo (0.40) on a -100..100 stick. Returns -1..1. */
    private fun shapeUnit(percent: Int): Float {
        val x = (percent / 100f).coerceIn(-1f, 1f)
        val a = kotlin.math.abs(x)
        if (a < STICK_DEADZONE) return 0f
        val d = (a - STICK_DEADZONE) / (1f - STICK_DEADZONE)
        val e = (1f - STICK_EXPO) * d + STICK_EXPO * d * d * d
        return if (x < 0f) -e else e
    }

    /** -1..1 -> byte inside the factory band 63..191 around 128. Never the rails. */
    private fun bandByte(u: Float): Int {
        val v = if (u >= 0f) 128f + u * (BAND_MAX - 128) else 128f + u * (128 - BAND_MIN)
        return Math.round(v).coerceIn(BAND_MIN, BAND_MAX)
    }

    /** Roll / pitch: deadzone -> expo -> speed scale -> clamp -> trim -> re-clamp. */
    private fun shapedAxis(percent: Int, trim: Int): Int =
        (bandByte(shapeUnit(percent) * speed.scale) + trim).coerceIn(BAND_MIN, BAND_MAX)

    /**
     * Yaw: same pipeline without trim, plus the decompiled yaw deadband (104..152 -> 128). The deadband is judged
     * on the un-scaled stick; judged after the LOW 0.30 scale it would swallow ALL yaw (max byte 147).
     */
    private fun shapedYaw(percent: Int): Int {
        val u = shapeUnit(percent)
        if (bandByte(u) in YAW_DEAD_LO..YAW_DEAD_HI) return AXIS_NEUTRAL
        return bandByte(u * speed.scale)
    }

    /**
     * Throttle is a climb/descend RATE around 128 (baro hold). Deadzone only: no band clamp, no speed scale, no expo.
     * Centering the stick snaps straight back to 128 (hover); a displaced value is never held.
     */
    private fun throttleByte(percent: Int): Int {
        val x = (percent / 100f).coerceIn(-1f, 1f)
        val a = kotlin.math.abs(x)
        if (a < STICK_DEADZONE) return AXIS_NEUTRAL
        val d = (a - STICK_DEADZONE) / (1f - STICK_DEADZONE)
        val v = if (x >= 0f) 128f + d * 127f else 128f - d * 128f
        return Math.round(v).coerceIn(0, 255)
    }

    private fun take(c: AtomicInteger): Boolean {
        while (true) {
            val n = c.get()
            if (n <= 0) return false
            if (c.compareAndSet(n, n - 1)) return true
        }
    }

    /**
     * What the drone should be told RIGHT NOW: [roll, pitch, throttle, yaw, command]. One source of truth for the
     * control packets AND the commands embedded in the video frame requests.
     *  - calibrating (grounded): command bit 0x04, or the factory stick pattern (both sticks lower-right) on the test toggle
     *  - grounded: sticks neutral, throttle at MIN (0x80 on the ground re-arms altitude hold)
     *  - takeoff: toggle bit held 1 s, sticks neutral for the first 0.5 s
     *  - landing / emergency: sticks neutral, toggle (or stop) bit held 1 s
     */
    private fun liveControls(): IntArray {
        val now = System.currentTimeMillis()
        if (now < emergencyUntil) return intArrayOf(AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, FLAG_STOP)
        if (now < landUntil) {
            return intArrayOf(AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, 0)
        }
        // Fleet 0.1.31: while the watchdog holds the stream, the ONLY sticks
        // it may forward are ones with a live deadline (the pilot's held
        // sticks, or an agent's until they expire). A never-expiring write
        // is treated as stale and neutrals — see startControlWatchdog.
        if (!_state.value.flying) {
            if (now < calibrateUntil) {
                return if (testCalibStickPattern)
                    // Left stick lower-right (throttle MIN, yaw MAX) + right stick lower-right (pitch MIN, roll MAX).
                    intArrayOf(BAND_MAX, BAND_MIN, AXIS_MIN, BAND_MAX, 0)
                else intArrayOf(AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_MIN, AXIS_NEUTRAL, FLAG_CALIBRATION)
            }
            // Unlocked and waiting for TAKEOFF: keep throttle CENTERED. Throttle at MIN re-locks the motors (idle died).
            if (_state.value.armed) return intArrayOf(AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, 0)
            return intArrayOf(AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_MIN, AXIS_NEUTRAL, 0)
        }
        if (now < takeoffLockoutUntil) return intArrayOf(AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, AXIS_NEUTRAL, 0)
        val held = now < stickDeadline && (!watchdogHolding || stickDeadline != Long.MAX_VALUE)
        return intArrayOf(
            shapedAxis(if (held) rcRoll else 0, trimRoll), shapedAxis(if (held) rcPitch else 0, trimPitch),
            throttleByte(if (held) rcThrottle else 0), shapedYaw(if (held) rcYaw else 0), 0
        )
    }

    /** Inner command byte 7. No obstacle-avoidance bit exists in this protocol's decompile, so avoidance is UI-only. */
    private fun modeByte(): Int = if (headless) MODE_HEADLESS else MODE_REST

    /** The 20-byte inner command: 66 14 R P T Y cmd flag 00*10 xor 99. */
    private fun innerCommand(consumePulse: Boolean = false): ByteArray {
        val c = liveControls()
        // The one-key bit rides in exactly ONE control packet (turbodrone one-shot). Never in video ACK/request packets.
        // v42: emission-side spacing — the bit is taken from the queue only when
        // TOGGLE_DEBOUNCE_MS has passed since the last pulse actually sent;
        // otherwise it stays queued for a later packet. Never dropped.
        val pulseDue = System.currentTimeMillis() - lastPulseSentAt >= TOGGLE_DEBOUNCE_MS
        val pulseSent = consumePulse && pulseDue && take(togglePulses)
        if (pulseSent) lastPulseSentAt = System.currentTimeMillis()
        val extraCmd = (if (pulseSent) FLAG_TAKEOFF_OR_LAND else 0) or
            (if (System.currentTimeMillis() < tiltHoldUntil) ((tiltState and 0x03) shl 6) else if (consumePulse && take(tiltPulses)) ((tiltState and 0x03) shl 6) else 0) // camera tilt: held state first (0.1.22), legacy pulse as fallback
        val b = ByteArray(20)
        b[0] = 0x66; b[1] = 0x14
        // Axis order: roll-first (default). Test toggle swaps roll <-> yaw (first and last axis byte).
        if (testSwapRollYaw) {
            b[2] = c[3].toByte(); b[3] = c[1].toByte(); b[4] = c[2].toByte(); b[5] = c[0].toByte()
        } else {
            b[2] = c[0].toByte(); b[3] = c[1].toByte(); b[4] = c[2].toByte(); b[5] = c[3].toByte()
        }
        b[6] = ((c[4] or extraCmd) and 0xFF).toByte()
        b[7] = modeByte().toByte()
        var x = 0
        for (i in 2..7) x = x xor (b[i].toInt() and 0xFF)
        b[18] = x.toByte()
        b[19] = 0x99.toByte()
        return b
    }

    private fun buildControlPacket(): ByteArray {
        val inner = innerCommand(consumePulse = true)
        return if (testFlow88) buildFlow88(inner) else build124(inner)
    }

    /** The 124-byte layout this app already used (turbodrone wifi_uav dump). Inner block now comes from liveControls(). */
    private fun build124(inner: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(124)
        out.write(CTRL_HEADER)
        out.write(le16(ctr1)); out.write(CTRL_COUNTER1_SUFFIX)            // ends with 66 14
        out.write(inner, 2, 16)                                          // R P T Y cmd flag + 10 zeros
        out.write(inner[18].toInt() and 0xFF)                            // checksum
        out.write(CTRL_CHECKSUM_SUFFIX)
        out.write(le16(ctr2)); out.write(CTRL_COUNTER2_SUFFIX)
        out.write(le16(ctr3)); out.write(CTRL_COUNTER3_SUFFIX)
        ctr1 = (ctr1 + 1) and 0xFFFF
        ctr2 = (ctr2 + 1) and 0xFFFF
        ctr3 = (ctr3 + 1) and 0xFFFF
        return out.toByteArray()
    }

    /** 88-byte FLOW-WIFI layout (maritaca-e88-controller): 18-byte header, inner block at 18, 50 zero bytes. UNPROVEN on the LH-X77PRO. */
    private fun buildFlow88(inner: ByteArray): ByteArray {
        val pkt = ByteArray(88)
        pkt[0] = 0xEF.toByte(); pkt[1] = 0x02; pkt[2] = 0x58; pkt[3] = 0x00
        pkt[4] = 0x02; pkt[5] = 0x02; pkt[6] = 0x00; pkt[7] = 0x01
        pkt[12] = (ctr1 and 0xFF).toByte(); pkt[13] = ((ctr1 shr 8) and 0xFF).toByte()
        pkt[16] = 0x14; pkt[17] = 0x00
        System.arraycopy(inner, 0, pkt, 18, 20)
        ctr1 = (ctr1 + 1) and 0xFFFF
        return pkt
    }

    private fun le16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())

    // ------------------------------------------------------------------ //
    // Video receive
    // ------------------------------------------------------------------ //

    private fun resetVideoState() {
        synchronized(videoLock) {
            ack.reset()
            currentFid = 1L
            lastReqAt = System.currentTimeMillis()
            lastRxAt = lastReqAt
            streamStarted = false
            retryCount = 0
        }
    }

    private fun startReceiver(s: DatagramSocket) {
        rxJob?.cancel()
        rxJob = scope.launch {
            val buf = ByteArray(4096)
            val pkt = DatagramPacket(buf, buf.size)
            while (isActive && running.get()) {
                try {
                    pkt.length = buf.size
                    s.receive(pkt)
                    val data = buf.copyOf(pkt.length)
                    _state.value = _state.value.copy(rxPackets = _state.value.rxPackets + 1)
                    handlePayload(data)
                } catch (_: SocketTimeoutException) {
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    private class Fragment(
        val frameId: Long, val fragId: Int, val total: Int, val bodyLen: Int,
        val quality: Int, val width: Int, val height: Int, val payload: ByteArray
    )

    private fun u32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun u16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun parseFragment(p: ByteArray): Fragment? {
        if (p.size < 56 || (p[0].toInt() and 0xFF) != 0x93 || p[1].toInt() != 0x01) return null
        val declared = u16(p, 2)
        if (declared == p.size) {
            val frameId = u32(p, 8) or (u32(p, 12) shl 32)
            val frag = u32(p, 32).toInt()
            val total = u32(p, 36).toInt()
            if (total > 0 && frag in 0 until total) {
                return Fragment(
                    frameId, frag, total, u32(p, 40).toInt(), p[48].toInt() and 0xFF,
                    u16(p, 44), u16(p, 46), p.copyOfRange(56, p.size)
                )
            }
        }
        // Legacy fallback: 16-bit counters, total only known on the tail fragment.
        val frameId = u16(p, 16).toLong()
        val frag = u16(p, 32)
        val total = if ((p[2].toInt() and 0xFF) != 0x38) frag + 1 else 0
        return Fragment(frameId, frag, total, 0, 0, 0, 0, p.copyOfRange(56, p.size))
    }

    private fun handlePayload(p: ByteArray) {
        val f = parseFragment(p) ?: return
        var completed: AckSlot? = null
        synchronized(videoLock) {
            streamStarted = true
            lastRxAt = System.currentTimeMillis()
            retryCount = 0
            if (f.frameId != currentFid) currentFid = f.frameId // resync if the drone skipped ahead
            completed = ack.ingest(f.frameId, f.fragId, f.total, f.payload, f.bodyLen, f.quality)
        }
        val slot = completed ?: return
        val w = if (f.width in 16..4096) f.width else 640
        val h = if (f.height in 16..4096) f.height else 360
        val body = slot.orderedPayload()
        val header = jpegHeader(w, h)
        val jpeg = ByteArray(header.size + body.size + 2)
        System.arraycopy(header, 0, jpeg, 0, header.size)
        System.arraycopy(body, 0, jpeg, header.size, body.size)
        jpeg[jpeg.size - 2] = 0xFF.toByte(); jpeg[jpeg.size - 1] = 0xD9.toByte()
        synchronized(videoLock) {
            ack.markDelivered(f.frameId)
            sendFrameRequest(f.frameId)
            currentFid = f.frameId + 1
            lastRxAt = System.currentTimeMillis()
            lastReqAt = lastRxAt
        }
        val bmp = try { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) } catch (_: Exception) { null }
        val frames = _state.value.rxFrames + 1
        if (bmp != null) {
            _frame.value = bmp
            _state.value = _state.value.copy(
                rxFrames = frames, frameWidth = w, frameHeight = h,
                statusMessage = if (_state.value.connected) "WiFi UAV link LIVE · ${w}x$h" else _state.value.statusMessage
            )
        } else {
            _state.value = _state.value.copy(
                rxFrames = frames,
                statusMessage = "Frames arriving but Android could not decode them (JPEG without Huffman tables?)."
            )
        }
    }

    private fun jpegHeader(w: Int, h: Int): ByteArray {
        val key = (w.toLong() shl 16) or h.toLong()
        return jpegHeaderCache.getOrPut(key) {
            val o = java.io.ByteArrayOutputStream()
            o.write(0xFF); o.write(0xD8)
            fun dqt(id: Int, t: IntArray) {
                o.write(0xFF); o.write(0xDB); o.write(0x00); o.write(0x43); o.write(id)
                for (v in t) o.write(v)
            }
            dqt(0, LUMA_QT); dqt(1, CHROMA_QT)
            // SOF0, 3 components, 4:4:4
            o.write(0xFF); o.write(0xC0); o.write(0x00); o.write(0x11); o.write(0x08)
            o.write(h shr 8); o.write(h and 0xFF); o.write(w shr 8); o.write(w and 0xFF)
            o.write(0x03)
            o.write(0x01); o.write(0x11); o.write(0x00)
            o.write(0x02); o.write(0x11); o.write(0x01)
            o.write(0x03); o.write(0x11); o.write(0x01)
            // SOS
            o.write(0xFF); o.write(0xDA); o.write(0x00); o.write(0x0C); o.write(0x03)
            o.write(0x01); o.write(0x00); o.write(0x02); o.write(0x11); o.write(0x03); o.write(0x11)
            o.write(0x00); o.write(0x3F); o.write(0x00)
            o.toByteArray()
        }
    }

    // ------------------------------------------------------------------ //
    // Frame requests, warmup and watchdog
    // ------------------------------------------------------------------ //

    private fun sendRaw(data: ByteArray, port: Int = DRONE_PORT) {
        val s = socket ?: return
        val a = address ?: return
        try { s.send(DatagramPacket(data, data.size, a, port)) } catch (_: Exception) {}
    }

    /** Caller holds videoLock where ack state is read. */
    private fun sendFrameRequest(frameId: Long) {
        val seq = frameId and 0xFFFFFFFFL
        sendRaw(buildNativeAckPacket(seq, emptyList()))
        sendRaw(buildNativeAckPacket(seq, ack.buildAckSlots(frameId)))
        lastReqAt = System.currentTimeMillis()
    }

    private fun startWarmupAndWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var lastWarm = 0L
            while (isActive && running.get()) {
                delay(50)
                val now = System.currentTimeMillis()
                synchronized(videoLock) {
                    if (streamStarted && now - lastRxAt >= LINK_STALL_MS) {
                        // Video stalled: report, keep the sockets for a quick retry by the user.
                        _state.value = _state.value.copy(
                            statusMessage = "WiFi UAV video stalled. Tap DISCONNECT, then CONNECT."
                        )
                        lastRxAt = now
                    }
                    if (_state.value.rxFrames == 0L && now - lastWarm >= 200) {
                        lastWarm = now
                        sendRaw(START_STREAM)
                        sendFrameRequest(maxOf(0L, currentFid - 1))
                    }
                    if (now - lastReqAt >= FRAME_TIMEOUT_MS) {
                        if (retryCount < MAX_RETRIES) {
                            sendFrameRequest(maxOf(0L, currentFid - 1))
                            retryCount++
                        } else {
                            ack.markDropped(currentFid)
                            retryCount = 0
                            currentFid++
                            sendFrameRequest(maxOf(0L, currentFid - 1))
                        }
                    }
                }
            }
        }
    }

    private fun closeSocket() {
        running.set(false)
        controlJob?.cancel(); controlJob = null
        rxJob?.cancel(); rxJob = null
        watchdogJob?.cancel(); watchdogJob = null
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        address = null
        rcRoll = 0; rcPitch = 0; rcThrottle = 0; rcYaw = 0
        togglePulses.set(0); lastToggleAt = 0L; lastPulseSentAt = 0L; takeoffLockoutUntil = 0L; landUntil = 0L; emergencyUntil = 0L
        calibrateUntil = 0L
    }

    // ------------------------------------------------------------------ //
    // Packet builders (turbodrone wifi_uav_packets.py)
    // ------------------------------------------------------------------ //

    private fun buildAckBitmap(total: Int, received: Set<Int>): ByteArray {
        if (total <= 0) return ByteArray(0)
        val words = IntArray((total + 31) / 32)
        for (id in received) if (id in 0 until total) words[id / 32] = words[id / 32] or (1 shl (id and 31))
        val out = ByteArray(words.size * 4)
        for (i in words.indices) {
            out[i * 4] = (words[i] and 0xFF).toByte()
            out[i * 4 + 1] = ((words[i] shr 8) and 0xFF).toByte()
            out[i * 4 + 2] = ((words[i] shr 16) and 0xFF).toByte()
            out[i * 4 + 3] = ((words[i] shr 24) and 0xFF).toByte()
        }
        return out
    }

    private fun buildAckSlotBytes(seq: Long, status: Int, bitmap: ByteArray = ByteArray(0)): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        for (i in 0 until 8) o.write(((seq shr (8 * i)) and 0xFF).toInt())
        for (i in 0 until 4) o.write((status shr (8 * i)) and 0xFF)
        val len = 16 + bitmap.size
        for (i in 0 until 4) o.write((len shr (8 * i)) and 0xFF)
        o.write(bitmap)
        return o.toByteArray()
    }

    private fun buildNativeAckPacket(commandSeq: Long, slots: List<ByteArray>): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        o.write(byteArrayOf(0xEF.toByte(), 0x02, 0x00, 0x00))
        o.write(byteArrayOf(0x02, 0x02, 0x00, 0x01))
        o.write(slots.size and 0xFF)
        o.write(byteArrayOf(0, 0, 0))
        for (i in 0 until 4) o.write(((commandSeq shr (8 * i)) and 0xFF).toInt())
        val cmd = innerCommand()
        o.write(cmd.size and 0xFF); o.write((cmd.size shr 8) and 0xFF)
        val padded = ByteArray(64); System.arraycopy(cmd, 0, padded, 0, cmd.size)
        o.write(padded)
        o.write(DEFAULT_QUALITY)
        o.write(0x00)
        for (s in slots) o.write(s)
        val bytes = o.toByteArray()
        bytes[2] = (bytes.size and 0xFF).toByte()
        bytes[3] = ((bytes.size shr 8) and 0xFF).toByte()
        return bytes
    }

    // ------------------------------------------------------------------ //
    // Four-slot frame / ACK tracker (turbodrone wifi_uav_ack_state.py)
    // ------------------------------------------------------------------ //

    private inner class AckSlot {
        var seq = 0L
        var status = SLOT_EMPTY
        var total = 0
        var bodyLen = 0
        var quality = 0
        val fragments = HashMap<Int, ByteArray>()
        val received = HashSet<Int>()

        fun reset(seq: Long, total: Int, bodyLen: Int, quality: Int) {
            this.seq = seq; status = SLOT_RECEIVING
            this.total = total; this.bodyLen = bodyLen; this.quality = quality
            fragments.clear(); received.clear()
        }

        fun clear() {
            seq = 0; status = SLOT_EMPTY; total = 0; bodyLen = 0; quality = 0
            fragments.clear(); received.clear()
        }

        fun ingest(fragId: Int, total: Int, payload: ByteArray, bodyLen: Int, quality: Int) {
            if (status == SLOT_COMPLETE || status == SLOT_DELIVERED) return
            if (status == SLOT_EMPTY || status == SLOT_DROPPED) {
                this.total = total; this.bodyLen = bodyLen; this.quality = quality
                status = SLOT_RECEIVING
            } else if (total > 0) {
                this.total = total; this.bodyLen = bodyLen; this.quality = quality
            }
            fragments[fragId] = payload
            received.add(fragId)
            if (isComplete()) status = SLOT_COMPLETE
        }

        fun isComplete() = total > 0 && received.size == total && (0 until total).all { fragments.containsKey(it) }

        fun orderedPayload(): ByteArray {
            val o = java.io.ByteArrayOutputStream()
            for (i in 0 until total) fragments[i]?.let { o.write(it) }
            return o.toByteArray()
        }

        fun ackStatus() = when (status) {
            SLOT_RECEIVING -> 0
            SLOT_COMPLETE, SLOT_DELIVERED -> 1
            SLOT_DROPPED -> 2
            else -> 3
        }

        fun ackBitmap(): ByteArray =
            if (status != SLOT_RECEIVING || total <= 0) ByteArray(0) else buildAckBitmap(total, received)

        fun ackSlot(): ByteArray = buildAckSlotBytes(seq, ackStatus(), ackBitmap())
    }

    private inner class AckState {
        private val slots = Array(4) { AckSlot() }
        private var maxRecvSeq = 0L
        private val delivered = ArrayDeque<Long>()

        fun reset() {
            slots.forEach { it.clear() }
            maxRecvSeq = 0; delivered.clear()
        }

        private fun slotFor(seq: Long) = slots[((seq + 3) % 4).toInt()]

        fun ingest(seq: Long, fragId: Int, total: Int, payload: ByteArray, bodyLen: Int, quality: Int): AckSlot? {
            if (delivered.contains(seq)) return null
            val slot = slotFor(seq)
            if (slot.seq != seq) slot.reset(seq, total, bodyLen, quality)
            if (total > 0 && fragId >= total) return null
            maxRecvSeq = maxOf(maxRecvSeq, seq)
            slot.ingest(fragId, total, payload, bodyLen, quality)
            return if (slot.isComplete()) slot else null
        }

        fun markDelivered(seq: Long) {
            slots.firstOrNull { it.seq == seq }?.status = SLOT_DELIVERED
            if (!delivered.contains(seq)) {
                delivered.addLast(seq)
                while (delivered.size > 32) delivered.removeFirst()
            }
        }

        fun markDropped(seq: Long) {
            slots.firstOrNull { it.seq == seq }?.status = SLOT_DROPPED
        }

        fun buildAckSlots(requestSeq: Long): List<ByteArray> {
            val out = ArrayList<ByteArray>()
            for (slot in slots) {
                if (slot.status == SLOT_EMPTY || slot.seq == 0L) continue
                if (maxRecvSeq != 0L && maxRecvSeq - slot.seq >= 5) continue
                out.add(slot.ackSlot())
            }
            if (out.isNotEmpty()) return out
            return listOf(
                buildAckSlotBytes(requestSeq, 1, byteArrayOf(-1, -1, -1, -1)),
                buildAckSlotBytes(requestSeq, 3)
            )
        }
    }
}
