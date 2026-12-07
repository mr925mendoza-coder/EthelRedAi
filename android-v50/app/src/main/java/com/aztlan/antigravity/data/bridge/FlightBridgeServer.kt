package com.aztlan.antigravity.data.bridge

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.aztlan.antigravity.data.DroneHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

/**
 * Phone A's ear AND mouth for Phone B (Mar's topology, 2026-12-04).
 *
 * A plain accept/read THREAD (not a coroutine on a shared dispatcher —
 * same doctrine as the watchdog: the listener must not be starvable by
 * the load it exists to survive). Started once from DroneHub.init.
 *
 * The link is FULL DUPLEX on the one socket:
 *  - DOWN (B -> A): sticks, the full manual command set and the mode
 *    switches. Everything enters through BridgeApply — the one door —
 *    and from there through the lanes' agent doors, so bridge sticks
 *    expire in 800 ms and the pilot's fresh sticks refuse them.
 *  - UP (A -> B): a state packet every BridgeProtocol.STATE_PERIOD_MS
 *    (lane, armed, flying, battery, height, ladder floor, last applied
 *    command, the lane's own status words) so the command phone never
 *    flies blind. A second plain thread writes it; a dead socket ends
 *    both threads.
 *
 * If Phone B dies, its sticks expire and the floors catch her. The
 * server only reports the link; it does not rescue — the ladder is
 * the rescue.
 */
object FlightBridgeServer {

    data class BridgeState(
        val listening: Boolean = false,
        val linked: Boolean = false,
        val peerName: String = "",
        val packets: Long = 0,
        val lastCmd: String = "",
        val note: String = "bridge off"
    )

    private val _state = MutableStateFlow(BridgeState())
    val state: StateFlow<BridgeState> = _state.asStateFlow()

    @Volatile private var started = false
    @Volatile private var lastPacketMs = 0L

    fun start(app: Application) {
        if (started) return
        started = true
        Thread { runServer(app) }.apply { isDaemon = true; name = "flight-bridge-server" }.start()
    }

    @SuppressLint("MissingPermission")
    private fun runServer(app: Application) {
        val bm = app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bm?.adapter
        if (adapter == null) {
            _state.value = BridgeState(note = "no Bluetooth on this phone — bridge off")
            return
        }
        while (started) {
            var server: BluetoothServerSocket? = null
            try {
                server = adapter.listenUsingRfcommWithServiceRecord(
                    BridgeProtocol.SERVICE_NAME,
                    UUID.fromString(BridgeProtocol.SERVICE_UUID)
                )
                _state.value = _state.value.copy(listening = true, note = "bridge listening for the command phone")
                val client: BluetoothSocket = server.accept()
                handleClient(client)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    linked = false,
                    note = "bridge: ${e.message?.take(60) ?: "link error"} — listening again"
                )
            } finally {
                try { server?.close() } catch (_: Exception) {}
            }
        }
    }

    private fun handleClient(client: BluetoothSocket) {
        val peer = try { client.remoteDevice?.name ?: "command phone" } catch (_: Exception) { "command phone" }
        lastPacketMs = System.currentTimeMillis()
        _state.value = _state.value.copy(
            linked = true, peerName = peer,
            note = "command phone linked: $peer"
        )
        // UP direction: stream this phone's state back to the command
        // phone on the same socket while the read loop runs below.
        val stateThread = Thread {
            try {
                val out = client.outputStream
                while (!Thread.currentThread().isInterrupted) {
                    val line = BridgeProtocol.buildStateLine(snapshotState())
                    synchronized(out) {
                        out.write((line + "\n").toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    Thread.sleep(BridgeProtocol.STATE_PERIOD_MS)
                }
            } catch (_: Exception) {
                // Socket died or we were interrupted on teardown: the
                // read loop's finally closes the socket and reports.
            }
        }.apply { isDaemon = true; name = "flight-bridge-state" }
        stateThread.start()
        try {
            val reader = BufferedReader(InputStreamReader(client.inputStream, Charsets.UTF_8))
            while (true) {
                val line = reader.readLine() ?: break
                lastPacketMs = System.currentTimeMillis()
                val pkt = parse(line) ?: continue
                _state.value = _state.value.copy(
                    packets = _state.value.packets + 1,
                    lastCmd = pkt.cmd ?: _state.value.lastCmd
                )
                apply(pkt)
            }
        } catch (_: Exception) {
            // Severed mid-flight: nothing to do — the ladder catches her.
        } finally {
            try { client.close() } catch (_: Exception) {}
            stateThread.interrupt()
            _state.value = _state.value.copy(
                linked = false,
                note = "command phone gone — flying on the ladder (manual + watchdog)"
            )
        }
    }

    /**
     * This phone's truth, for the command phone's screen: the connected
     * lane's own state, verbatim where the lane publishes it. Defensive:
     * if the hub is somehow not up yet, the packet says "none" instead
     * of the state thread dying.
     */
    private fun snapshotState(): BridgeProtocol.StatePacket {
        val last = _state.value.lastCmd
        return try {
            val t = DroneHub.tello.state.value
            val w = DroneHub.wifiUav.state.value
            val k = DroneHub.ky.state.value
            when {
                t.connected -> BridgeProtocol.StatePacket(
                    lane = "tello", connected = true,
                    armed = t.armed, flying = t.inAir,
                    batteryPercent = t.batteryPercent, heightCm = t.heightCm,
                    lastCmd = last, note = t.statusMessage
                )
                w.connected -> BridgeProtocol.StatePacket(
                    lane = "wifiuav", connected = true,
                    armed = w.armed, flying = w.flying,
                    floor = w.failsafeFloor,
                    lastCmd = last, note = w.statusMessage
                )
                k.connected -> BridgeProtocol.StatePacket(
                    lane = "ky", connected = true,
                    armed = k.flying, flying = k.flying,
                    floor = k.failsafeFloor,
                    lastCmd = last, note = k.statusMessage
                )
                else -> BridgeProtocol.StatePacket(
                    lane = "none", connected = false,
                    lastCmd = last, note = _state.value.note
                )
            }
        } catch (_: Exception) {
            BridgeProtocol.StatePacket(lane = "none", connected = false, lastCmd = last)
        }
    }

    /** Liveness by timestamp, checked by callers/UI — never by trusting the socket. */
    fun linkAlive(): Boolean = BridgeProtocol.linkAlive(lastPacketMs, System.currentTimeMillis())

    private fun parse(line: String): BridgeProtocol.Packet? {
        val j = try { JSONObject(line) } catch (_: Exception) { return null }
        val cmd = if (j.has("cmd")) j.optString("cmd") else null
        val mode = if (j.has("mode")) j.optString("mode") else null
        val hb = j.has("hb")
        val hasSticks = j.has("lr") || j.has("fb") || j.has("ud") || j.has("yaw")
        if (!hasSticks && cmd == null && mode == null && !hb) return null
        return BridgeProtocol.Packet(
            lr = if (hasSticks) BridgeProtocol.clampStick(j.optInt("lr", 0)) else null,
            fb = if (hasSticks) BridgeProtocol.clampStick(j.optInt("fb", 0)) else null,
            ud = if (hasSticks) BridgeProtocol.clampStick(j.optInt("ud", 0)) else null,
            yaw = if (hasSticks) BridgeProtocol.clampStick(j.optInt("yaw", 0)) else null,
            cmd = cmd,
            mode = mode,
            modeValue = if (j.has("v")) j.optString("v") else null,
            heartbeat = hb
        )
    }

    private fun apply(p: BridgeProtocol.Packet) {
        // v42 WIRING FIX (the gate at the apply step): the ear
        // listens on every phone always — packets are counted and
        // state streams back regardless — but APPLYING is gated:
        // only a phone set to PHONE A with a commander linked
        // applies. In v39–v41 BridgePlace.canApply existed and was
        // wired nowhere, so a phone set to PHONE B (or UNSET)
        // applied whatever arrived — PHONE B applying is exactly
        // what the law forbids. The refusal is stated in the server
        // note (which streams back to the commander), never silent.
        if (!BridgeGate.mayApply(BridgePlace.place.value, _state.value.linked)) {
            val note = BridgeGate.refusalNote(BridgePlace.place.value)
            if (_state.value.note != note) {
                _state.value = _state.value.copy(note = note)
            }
            return
        }
        // The dispatch lives in BridgeApply — the server and this
        // phone's own brain walk through the same one door. A word
        // outside the protocol vocabulary is never applied.
        if (p.lr != null) BridgeApply.sticks(p.lr, p.fb ?: 0, p.ud ?: 0, p.yaw ?: 0)
        if (p.cmd != null && p.cmd in BridgeProtocol.COMMANDS) BridgeApply.command(p.cmd)
        if (p.mode != null && p.mode in BridgeProtocol.MODES) BridgeApply.mode(p.mode, p.modeValue ?: "")
    }
}
