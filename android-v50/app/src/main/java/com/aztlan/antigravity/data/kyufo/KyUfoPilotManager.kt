package com.aztlan.antigravity.data.kyufo

import android.content.Context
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pilot Seat link to a CooingDV-family Wi-Fi toy drone (KY UFO, RC UFO, FLOW-UFO, E88/E99 clones).
 *
 * Protocol ported from two reverse-engineering projects:
 *  - turbodrone (cooingdv_rc_protocol_adapter.py): decompiled-app packet layouts, TC/GL variants.
 *  - pyDroneWire (drone_controller.py): pcap-derived 21-byte packet, camera switch 0x06 n.
 *
 * Transport: UDP to 192.168.1.1:7099, heartbeat {01 01} at 1 Hz, control packet at 20 Hz.
 * Video:     RTSP rtsp://192.168.1.1:7070/webcam (see [rtspUrl]).
 *
 * UNTESTED ON HARDWARE. Always run props-off first.
 */
data class KyUfoState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val flying: Boolean = false,
    val variant: KyUfoVariant = KyUfoVariant.TC,
    val variantDetected: Boolean = false,
    val headless: Boolean = false,
    val camera: Int = 1,
    val rxPackets: Long = 0,
    val lastRxHex: String = "",
    val resolutionId: Int = -1,
    /** Fleet 0.1.30 watchdog: stalls the dead man's switch has caught this session. */
    val watchdogEvents: Int = 0,
    /** Fleet 0.1.31: who is flying her right now, per FailsafeLadder. */
    val failsafeFloor: String = "GROUND",
    val statusMessage: String = "Not connected. Join the drone Wi-Fi (e.g. KY-UFO-xxxx / FLOW-UFO-xxxx), then tap CONNECT."
)

/** TC = short 9-byte packet. GL = extended 21-byte packet (FLOW-UFO style). */
enum class KyUfoVariant { TC, GL }

class KyUfoPilotManager(context: Context? = null) {

    companion object {
        const val DRONE_IP = "192.168.1.1"
        const val CONTROL_PORT = 7099
        const val RTSP_PORT = 7070
        const val RTSP_PATH = "/webcam"
        const val CONTROL_PERIOD_MS = 50L
        const val HEARTBEAT_PERIOD_MS = 1000L

        // Stick range from decompiled FlyController (turbodrone): center 128, safe 50..200.
        const val STICK_MIN = 50
        const val STICK_CENTER = 128
        const val STICK_MAX = 200

        // How many consecutive 20 Hz packets carry a one-shot flag (UDP is lossy).
        const val ONE_SHOT_REPEAT = 3
        const val STOP_REPEAT = 10

        // TC flag byte
        private const val TC_TAKEOFF = 0x01
        private const val TC_LAND = 0x02
        private const val TC_STOP = 0x04
        private const val TC_FLIP = 0x08
        private const val TC_HEADLESS = 0x10
        private const val TC_CALIBRATE = 0x80

        // GL flag bytes
        private const val GL1_ONE_KEY = 0x01
        private const val GL1_STOP = 0x02
        private const val GL1_CALIBRATE = 0x04
        private const val GL1_FLIP = 0x08
        private const val GL2_HEADLESS = 0x01

        private val GL_RESOLUTION_IDS: Set<Int> = (90..101).toSet() + setOf(82, 85, 103, 105)
        private val KNOWN_RESOLUTION_IDS: Set<Int> = setOf(
            3, 5, 9, 11, 12, 19, 20, 21, 23, 24, 26, 27, 29, 30, 31,
            41, 43, 44, 45, 51, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72,
            80, 81, 82, 83, 84, 85, 86, 87, 90, 91, 92, 93, 94, 95, 96,
            97, 98, 99, 100, 101, 103, 105
        ) + GL_RESOLUTION_IDS

        fun rtspUrl(): String = "rtsp://$DRONE_IP:$RTSP_PORT$RTSP_PATH"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var socket: DatagramSocket? = null
    private var address: InetAddress? = null
    private val running = AtomicBoolean(false)
    private var controlJob: Job? = null
    private var heartbeatJob: Job? = null
    private var rxJob: Job? = null
    /** The drone Wi-Fi network the control socket is pinned to (also used to pin RTSP video). */
    @Volatile var wifiNetwork: Network? = null
        private set
    @Volatile private var variantOverride: KyUfoVariant? = null
    @Volatile private var headless = false

    // Sticks in -100..100
    @Volatile private var rcRoll = 0
    @Volatile private var rcPitch = 0
    @Volatile private var rcThrottle = 0
    @Volatile private var rcYaw = 0

    private val takeoffLeft = AtomicInteger(0)
    private val landLeft = AtomicInteger(0)
    private val stopLeft = AtomicInteger(0)
    private val flipLeft = AtomicInteger(0)
    private val calibrateLeft = AtomicInteger(0)

    private val _state = MutableStateFlow(KyUfoState())
    val state: StateFlow<KyUfoState> = _state.asStateFlow()

    /** Force TC or GL packet layout. Pass null to auto-detect from drone telemetry. */
    fun setVariantOverride(v: KyUfoVariant?) {
        variantOverride = v
        _state.value = _state.value.copy(variant = v ?: _state.value.variant)
    }

    fun setSticks(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        stickDeadline = Long.MAX_VALUE
        lastManualMs = System.currentTimeMillis()
        rcRoll = leftRight.coerceIn(-100, 100)
        rcPitch = forwardBack.coerceIn(-100, 100)
        rcThrottle = upDown.coerceIn(-100, 100)
        rcYaw = yaw.coerceIn(-100, 100)
        com.aztlan.antigravity.data.nav.DroneTwin.noteSticks(rcRoll, rcPitch, rcThrottle, rcYaw, false)
    }

    /** Fleet 0.1.30: agent sticks (TwinPilot) expire — see WifiUavPilotManager.setSticksAgent. */
    fun setSticksAgent(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int) {
        // Fleet 0.1.31: the pilot's grab wins — agent writes refused while his sticks are fresh.
        val now = System.currentTimeMillis()
        if (lastManualMs > 0L &&
            com.aztlan.antigravity.data.nav.FailsafeLadder.pilotHasSticks(now - lastManualMs)) return
        lastAgentMs = now
        setSticks(leftRight, forwardBack, upDown, yaw)
        stickDeadline = System.currentTimeMillis() +
            com.aztlan.antigravity.data.nav.ControlWatchdog.AGENT_STICK_TTL_MS
        // setSticks() just stamped this as a manual write; the agent stamp is the true one.
        lastManualMs = 0L
    }

    // ---- Fleet 0.1.30 control watchdog (dead man's switch) ----
    @Volatile private var stickDeadline = Long.MAX_VALUE
    @Volatile private var lastControlSentMs = 0L
    @Volatile private var watchdogHolding = false
    @Volatile private var lastManualMs = 0L
    @Volatile private var lastAgentMs = 0L
    @Volatile private var landingUntilMs = 0L
    @Volatile private var controlSocket: DatagramSocket? = null
    @Volatile private var controlAddress: InetAddress? = null
    private var controlWatchdogThread: Thread? = null
    private var watchdogEventCount = 0

    suspend fun connect(): Boolean = kotlinx.coroutines.withContext(Dispatchers.IO) { connectInternal() }

    private suspend fun connectInternal(): Boolean {
        if (_state.value.connected) return true
        if (_state.value.connecting) return false
        _state.value = _state.value.copy(connecting = true, statusMessage = "Binding to the drone Wi-Fi…")
        return try {
            val wifi = findWifiNetwork()
            val addr = InetAddress.getByName(DRONE_IP)
            val s = DatagramSocket(null)
            s.reuseAddress = true
            s.bind(java.net.InetSocketAddress(0))
            wifi.bindSocket(s) // keep packets off LTE / home Wi-Fi
            s.soTimeout = 250
            socket = s
            address = addr
            wifiNetwork = wifi
            running.set(true)
            startReceiver(s)
            startHeartbeat(s, addr)
            startControlLoop(s, addr)
            _state.value = _state.value.copy(
                connected = true, connecting = false,
                statusMessage = "Link open to $DRONE_IP:$CONTROL_PORT. Waiting for telemetry to pick TC/GL…"
            )
            true
        } catch (e: Exception) {
            closeSocket()
            _state.value = _state.value.copy(
                connecting = false, connected = false,
                statusMessage = "KY UFO connect failed: ${e.message ?: e.javaClass.simpleName}"
            )
            false
        }
    }

    fun reportNoAnswer() {
        _state.value = _state.value.copy(
            statusMessage = "Wi-Fi on 192.168.1.x didn't answer like a KY UFO drone (home router?). Not connected."
        )
    }

    fun takeoff() {
        if (!_state.value.connected) return
        takeoffLeft.set(ONE_SHOT_REPEAT); _state.value = _state.value.copy(flying = true)
    }
    fun land() {
        // v42 fix: land() was unguarded — on the GL variant, whose
        // takeoff/land share ONE one-key bit, a land call while not
        // flying sent the bit the drone reads as a takeoff step.
        // Not flying → nothing is sent, stated in the state.
        if (!_state.value.connected) return
        if (!_state.value.flying) {
            _state.value = _state.value.copy(
                statusMessage = "Not flying — LAND not sent (on the one-key variant that bit would take off)."
            )
            return
        }
        landLeft.set(ONE_SHOT_REPEAT); landingUntilMs = System.currentTimeMillis() + 3_000L; _state.value = _state.value.copy(flying = false)
    }
    fun flip() { flipLeft.set(ONE_SHOT_REPEAT) }
    fun calibrateGyro() { calibrateLeft.set(ONE_SHOT_REPEAT) }

    /**
     * EMERGENCY LAND (v42 — Mar's law): the fastest SAFE descent —
     * the lane's land path, motors running until touchdown. In
     * v39–v41 this was an immediate motor cutoff. The true kill
     * survives ONLY as motorKill(), reached through Mar's explicit
     * emergency words at the intent door.
     */
    fun emergency() {
        if (!_state.value.flying) {
            _state.value = _state.value.copy(
                statusMessage = "Already on the ground — emergency land not sent."
            )
            return
        }
        land()
        _state.value = _state.value.copy(
            statusMessage = "Emergency landing sent: fastest safe descent — motors stop only after touchdown."
        )
    }

    /** The true motor kill: immediate cutoff; the drone WILL fall. Mar's explicit emergency words only (intent door). */
    fun motorKill() {
        setSticks(0, 0, -100, 0)
        stopLeft.set(STOP_REPEAT)
        _state.value = _state.value.copy(flying = false)
    }

    fun toggleHeadless() {
        headless = !headless
        _state.value = _state.value.copy(headless = headless)
    }

    /** Front = 1, bottom = 2 (dual-camera models). Restart the RTSP player after calling. */
    fun switchCamera(n: Int) {
        val s = socket ?: return
        val a = address ?: return
        scope.launch {
            try { s.send(DatagramPacket(byteArrayOf(0x06, n.toByte()), 2, a, CONTROL_PORT)) } catch (_: Exception) {}
        }
        _state.value = _state.value.copy(camera = n)
    }

    /**
     * v1.4.19 BENCH ONLY, UNVERIFIED. The LH-X77PRO manual gives camera angle only as remote keys 4 and 5. This sends the same
     * 2-byte form as [switchCamera] (06 01 / 06 02) in case the drone treats it as camera up / down. It may do nothing,
     * or restart the video. Used only when the pilot switches the TILT BENCH toggle on.
     */
    fun cameraProbe(up: Boolean) {
        val s = socket ?: return
        val a = address ?: return
        scope.launch {
            try { s.send(DatagramPacket(byteArrayOf(0x06, (if (up) 1 else 2).toByte()), 2, a, CONTROL_PORT)) } catch (_: Exception) {}
        }
    }

    fun disconnect() {
        if (running.get()) {
            val s = socket
            val a = address
            if (s != null && a != null) {
                try {
                    setSticks(0, 0, -100, 0)
                    // Leaving control mode (turbodrone STOP_COMMAND).
                    s.send(DatagramPacket(byteArrayOf(0x08, 0x01), 2, a, CONTROL_PORT))
                } catch (_: Exception) {}
            }
        }
        closeSocket()
        _state.value = KyUfoState(variant = _state.value.variant, variantDetected = _state.value.variantDetected)
    }

    // ------------------------------------------------------------------ //

    private fun activeVariant(): KyUfoVariant =
        variantOverride ?: if (_state.value.variantDetected) _state.value.variant else KyUfoVariant.TC

    private fun axisByte(percent: Int): Int {
        // -100..100 → 50..200 around 128
        val v = if (percent >= 0) STICK_CENTER + percent * (STICK_MAX - STICK_CENTER) / 100
        else STICK_CENTER + percent * (STICK_CENTER - STICK_MIN) / 100
        return v.coerceIn(STICK_MIN, STICK_MAX)
    }

    private fun take(c: AtomicInteger): Boolean {
        while (true) {
            val n = c.get()
            if (n <= 0) return false
            if (c.compareAndSet(n, n - 1)) return true
        }
    }

    private fun xor(vararg b: Int): Int { var c = 0; for (x in b) c = c xor x; return c and 0xFF }

    private fun buildPacket(): ByteArray {
        // Fleet 0.1.30/0.1.31: expired sticks neutral the axes; while the
        // watchdog holds the stream, only live-deadline sticks may ride it.
        val held = System.currentTimeMillis() < stickDeadline &&
            (!watchdogHolding || stickDeadline != Long.MAX_VALUE)
        val roll = axisByte(if (held) rcRoll else 0)
        val pitch = axisByte(if (held) rcPitch else 0)
        val throttle = axisByte(if (held) rcThrottle else 0)
        val yaw = axisByte(if (held) rcYaw else 0)
        val takeoff = take(takeoffLeft)
        val land = take(landLeft)
        val stop = take(stopLeft)
        val flip = take(flipLeft)
        val cal = take(calibrateLeft)

        return if (activeVariant() == KyUfoVariant.GL) {
            var f1 = 0
            var f2 = 0
            if (takeoff || land) f1 = f1 or GL1_ONE_KEY
            if (stop) f1 = f1 or GL1_STOP
            if (cal) f1 = f1 or GL1_CALIBRATE
            if (flip) f1 = f1 or GL1_FLIP
            if (headless) f2 = f2 or GL2_HEADLESS
            val p = ByteArray(21)
            p[0] = 0x03; p[1] = 0x66; p[2] = 0x14
            p[3] = roll.toByte(); p[4] = pitch.toByte(); p[5] = throttle.toByte(); p[6] = yaw.toByte()
            p[7] = f1.toByte(); p[8] = f2.toByte()
            p[19] = xor(roll, pitch, throttle, yaw, f1, f2).toByte()
            p[20] = 0x99.toByte()
            p
        } else {
            var f = 0
            if (takeoff) f = f or TC_TAKEOFF
            if (land) f = f or TC_LAND
            if (stop) f = f or TC_STOP
            if (flip) f = f or TC_FLIP
            if (headless) f = f or TC_HEADLESS
            if (cal) f = f or TC_CALIBRATE
            byteArrayOf(
                0x03, 0x66, roll.toByte(), pitch.toByte(), throttle.toByte(), yaw.toByte(),
                f.toByte(), xor(roll, pitch, throttle, yaw, f).toByte(), 0x99.toByte()
            )
        }
    }

    private fun startControlLoop(s: DatagramSocket, a: InetAddress) {
        controlSocket = s; controlAddress = a
        controlJob?.cancel()
        controlJob = scope.launch {
            while (isActive && running.get() && !s.isClosed) {
                try {
                    val p = buildPacket()
                    s.send(DatagramPacket(p, p.size, a, CONTROL_PORT))
                    lastControlSentMs = System.currentTimeMillis()
                } catch (_: Exception) { break }
                delay(CONTROL_PERIOD_MS)
            }
        }
        startControlWatchdog()
    }

    /**
     * Fleet 0.1.30: the dead man's switch, KY lane. Same doctrine as the
     * WifiUav lane: a plain thread watches the control loop's last send;
     * silence while flying means the watchdog streams neutral packets
     * itself, and a long silence means it lands her on the lane's own
     * one-shot land path and keeps streaming until she is down.
     */
    private fun startControlWatchdog() {
        if (controlWatchdogThread?.isAlive == true) return
        val brain = com.aztlan.antigravity.data.nav.ControlWatchdog()
        controlWatchdogThread = Thread {
            var landCalled = false
            var landStreamUntil = 0L
            while (running.get()) {
                try { Thread.sleep(100) } catch (_: InterruptedException) { break }
                val now = System.currentTimeMillis()
                val st = _state.value
                val s = controlSocket; val a = controlAddress
                if (s == null || a == null || s.isClosed) continue
                // Fleet 0.1.31: publish the floor — who is flying her right now.
                val floorName = com.aztlan.antigravity.data.nav.FailsafeLadder.floor(
                    flying = st.flying,
                    landing = now < landingUntilMs,
                    watchdogHolding = watchdogHolding,
                    manualAgeMs = if (lastManualMs == 0L) Long.MAX_VALUE else now - lastManualMs,
                    agentAgeMs = if (lastAgentMs == 0L) Long.MAX_VALUE else now - lastAgentMs
                ).name
                if (floorName != st.failsafeFloor) {
                    _state.value = _state.value.copy(failsafeFloor = floorName)
                }
                if (!st.flying) {
                    if (landCalled && now < landStreamUntil) {
                        try { val p = buildPacket(); s.send(DatagramPacket(p, p.size, a, CONTROL_PORT)) } catch (_: Exception) {}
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
                                watchdogEvents = watchdogEventCount,
                                statusMessage = "WATCHDOG: the control loop stalled — I am holding her in a hover myself."
                            )
                        }
                        try { val p = buildPacket(); s.send(DatagramPacket(p, p.size, a, CONTROL_PORT)) } catch (_: Exception) {}
                        try { Thread.sleep(30) } catch (_: InterruptedException) { break }
                    }
                    com.aztlan.antigravity.data.nav.ControlWatchdog.Action.LAND -> {
                        if (!landCalled) {
                            landCalled = true
                            watchdogHolding = true
                            landStreamUntil = now + 3_000L
                            _state.value = _state.value.copy(
                                watchdogEvents = watchdogEventCount,
                                statusMessage = "WATCHDOG: control loop still stalled — landing her myself."
                            )
                            land()
                        }
                        try { val p = buildPacket(); s.send(DatagramPacket(p, p.size, a, CONTROL_PORT)) } catch (_: Exception) {}
                        try { Thread.sleep(30) } catch (_: InterruptedException) { break }
                    }
                    com.aztlan.antigravity.data.nav.ControlWatchdog.Action.NONE -> {
                        if (watchdogHolding) {
                            watchdogHolding = false
                            _state.value = _state.value.copy(
                                statusMessage = "Control loop recovered — the watchdog held her and is standing down."
                            )
                        }
                    }
                }
            }
        }.apply { isDaemon = true; name = "ky-ufo-control-watchdog" }
        controlWatchdogThread?.start()
    }

    private fun startHeartbeat(s: DatagramSocket, a: InetAddress) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            val hb = byteArrayOf(0x01, 0x01)
            while (isActive && running.get() && !s.isClosed) {
                try { s.send(DatagramPacket(hb, hb.size, a, CONTROL_PORT)) } catch (_: Exception) { break }
                delay(HEARTBEAT_PERIOD_MS)
            }
        }
    }

    private fun startReceiver(s: DatagramSocket) {
        rxJob?.cancel()
        rxJob = scope.launch {
            val buf = ByteArray(256)
            while (isActive && running.get() && !s.isClosed) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    s.receive(pkt)
                    if (pkt.length > 0) onRx(buf.copyOf(pkt.length))
                } catch (_: java.net.SocketTimeoutException) {
                } catch (_: Exception) { break }
            }
        }
    }

    private fun onRx(p: ByteArray) {
        val first = p[0].toInt() and 0xFF
        var cur = _state.value.copy(
            rxPackets = _state.value.rxPackets + 1,
            lastRxHex = p.joinToString(" ") { "%02x".format(it) }
        )
        if (first in KNOWN_RESOLUTION_IDS) {
            val detected = if (first in GL_RESOLUTION_IDS) KyUfoVariant.GL else KyUfoVariant.TC
            cur = cur.copy(resolutionId = first)
            if (variantOverride == null && (!cur.variantDetected || cur.variant != detected)) {
                cur = cur.copy(
                    variant = detected, variantDetected = true,
                    statusMessage = "Detected ${detected.name} variant (resolution id $first). Ready."
                )
            }
        }
        _state.value = cur
    }

    private fun closeSocket() {
        running.set(false)
        controlJob?.cancel(); heartbeatJob?.cancel(); rxJob?.cancel()
        controlJob = null; heartbeatJob = null; rxJob = null
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        address = null
        wifiNetwork = null
    }

    private fun findWifiNetwork(): Network {
        val cm = connectivityManager ?: throw IllegalStateException("Android connectivity service is unavailable")
        val all = buildList {
            cm.activeNetwork?.let(::add)
            cm.allNetworks.forEach { if (!contains(it)) add(it) }
        }
        val wifi = all.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        return wifi.firstOrNull { n ->
            cm.getLinkProperties(n)?.linkAddresses?.any { it.address.hostAddress?.startsWith("192.168.1.") == true } == true
        } ?: wifi.firstOrNull()
        ?: throw IllegalStateException("No Wi-Fi network. Join the drone's Wi-Fi in Android settings first.")
    }
}
