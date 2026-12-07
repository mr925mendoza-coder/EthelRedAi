package com.aztlan.antigravity.data

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.aztlan.antigravity.data.kyufo.KyUfoPilotManager
import com.aztlan.antigravity.data.tello.TelloPilotManager
import com.aztlan.antigravity.data.wifiuav.WifiUavPilotManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One shared set of drone links for the whole app. The dashboard (AI agent), the Pilot Seat
 * (manual sticks) and the auto-connector all use these same two managers, so whatever you
 * connected is what the AI agent flies, and vice versa.
 *
 * Auto-connect: when the phone joins a drone's Wi-Fi, the matching drone is selected and
 * connected, no matter which screen is open.
 *   192.168.10.x -> Tello      192.168.1.x -> KY UFO / CooingDV (verified by telemetry)
 *   192.168.169.x -> FLOW / LH-X "WiFi UAV" family (verified by the drone answering)
 */
object DroneHub {
    enum class Kind { TELLO, KY, WIFI_UAV }

    lateinit var tello: TelloPilotManager
        private set
    lateinit var ky: KyUfoPilotManager
        private set
    /** FLOW-WIFI_xxxxx / LH-X "WiFi UAV" family: phone gets 192.168.169.x. */
    lateinit var wifiUav: WifiUavPilotManager
        private set

    private val _activeKind = MutableStateFlow(Kind.TELLO)
    val activeKind: StateFlow<Kind> = _activeKind.asStateFlow()
    private val _autoMode = MutableStateFlow(true)
    val autoMode: StateFlow<Boolean> = _autoMode.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var cm: ConnectivityManager? = null
    private var started = false
    private var lastKey = ""

    fun init(app: Application) {
        if (started) return
        started = true
        tello = TelloPilotManager(app)
        ky = KyUfoPilotManager(app)
        wifiUav = WifiUavPilotManager(app)
        val c = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm = c
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { check() }
            override fun onLinkPropertiesChanged(network: Network, lp: android.net.LinkProperties) { check() }
            override fun onLost(network: Network) { check() }
        }
        try {
            c.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), cb
            )
        } catch (_: Exception) {}
        // Fleet 0.1.32: the two-phone bridge — Phone B (the brain) talks to
        // this flight phone over Bluetooth RFCOMM; everything it sends
        // enters through the ladder's agent door (see FlightBridgeServer).
        com.aztlan.antigravity.data.bridge.FlightBridgeServer.start(app)
    }

    fun setAuto(on: Boolean) {
        _autoMode.value = on
        lastKey = ""
        if (on) check()
    }

    /** Manual drone selection from the Pilot Seat. Drops any live link first. */
    fun select(kind: Kind) {
        disconnectAll()
        _activeKind.value = kind
    }

    fun anyConnected(): Boolean =
        tello.state.value.connected || ky.state.value.connected || wifiUav.state.value.connected

    fun disconnectAll() {
        tello.disconnect()
        ky.disconnect()
        wifiUav.disconnect()
    }

    /** Zero the sticks on both links (used when a control screen goes away). */
    fun neutralizeSticks() {
        tello.setSticks(0, 0, 0, 0)
        ky.setSticks(0, 0, 0, 0)
        wifiUav.setSticks(0, 0, 0, 0)
    }

    /** Status line for the dashboard's manual CONNECT (which drone was tried, or what Wi-Fi the phone is on). */
    private val _manualStatus = MutableStateFlow("")
    val manualStatus: StateFlow<String> = _manualStatus.asStateFlow()

    /** IPv4 addresses the phone currently holds on Wi-Fi networks (for diagnostics). */
    fun wifiAddresses(): List<String> {
        val c = cm ?: return emptyList()
        val out = mutableListOf<String>()
        for (n in c.allNetworks) {
            val caps = c.getNetworkCapabilities(n) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            c.getLinkProperties(n)?.linkAddresses?.forEach { la ->
                val a = la.address
                if (a is java.net.Inet4Address) a.hostAddress?.let(out::add)
            }
        }
        return out
    }

    /**
     * Manual CONNECT from the dashboard: connects whichever drone matches the Wi-Fi the phone is on.
     * 192.168.10.x -> Tello, 192.168.1.x -> KY UFO / LH-X77PRO. Anything else is reported, not guessed.
     */
    suspend fun connectManual() {
        if (anyConnected()) return
        when (detect()) {
            "KY" -> {
                _activeKind.value = Kind.KY
                _manualStatus.value = "KY UFO / LH-X77PRO Wi-Fi detected. Connecting…"
                val opened = withContext(Dispatchers.IO) { ky.connect() }
                if (opened) {
                    delay(4000)
                    if (ky.state.value.rxPackets == 0L) {
                        ky.disconnect()
                        _manualStatus.value = "Joined 192.168.1.x but the drone sent no telemetry. " +
                            "Close other drone apps, power-cycle the drone, rejoin its Wi-Fi, tap CONNECT."
                    } else {
                        _manualStatus.value = ""
                    }
                } else {
                    _manualStatus.value = ky.state.value.statusMessage
                }
            }
            "WIFIUAV" -> {
                _activeKind.value = Kind.WIFI_UAV
                _manualStatus.value = "FLOW / LH-X (WiFi UAV) Wi-Fi detected. Connecting…"
                val ok = wifiUav.connect()
                _manualStatus.value = if (ok) "" else wifiUav.state.value.statusMessage
            }
            "TELLO" -> {
                _activeKind.value = Kind.TELLO
                _manualStatus.value = ""
                tello.connect()
            }
            else -> {
                val ips = wifiAddresses()
                _manualStatus.value = if (ips.isEmpty())
                    "Phone is not on any Wi-Fi. Join the drone's Wi-Fi in Android settings, then tap CONNECT."
                else
                    "Phone Wi-Fi address is ${ips.joinToString()}. Tello uses 192.168.10.x, KY UFO uses 192.168.1.x and FLOW / LH-X uses " +
                        "192.168.169.x, so this network is none of them. Join the drone's own Wi-Fi."
            }
        }
    }

    private fun detect(): String? {
        val c = cm ?: return null
        for (n in c.allNetworks) {
            val caps = c.getNetworkCapabilities(n) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            val addrs = c.getLinkProperties(n)?.linkAddresses?.mapNotNull { it.address.hostAddress } ?: continue
            if (addrs.any { it.startsWith("192.168.10.") }) return "TELLO"
            if (addrs.any { it.startsWith("192.168.169.") }) return "WIFIUAV"
            if (addrs.any { it.startsWith("192.168.1.") }) return "KY"
        }
        return null
    }

    private fun check() {
        if (!_autoMode.value) return
        val kind = detect() ?: run { lastKey = ""; return }
        if (kind == lastKey) return
        lastKey = kind
        scope.launch {
            if (anyConnected()) disconnectAll()
            if (kind == "WIFIUAV") {
                _activeKind.value = Kind.WIFI_UAV
                wifiUav.connect()
            } else if (kind == "KY") {
                _activeKind.value = Kind.KY
                if (withContext(Dispatchers.IO) { ky.connect() }) {
                    // 192.168.1.x is also a common home-router subnet: keep the link only if the
                    // drone actually answers with telemetry.
                    delay(4000)
                    if (ky.state.value.rxPackets == 0L) {
                        ky.disconnect()
                        ky.reportNoAnswer()
                    }
                }
            } else {
                _activeKind.value = Kind.TELLO
                tello.connect()
            }
        }
    }
}
