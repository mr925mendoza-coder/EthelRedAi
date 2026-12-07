package com.aztlan.antigravity.data.bridge

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID

/**
 * EthelRedAi 0.1.34 — the OUTBOUND half of the bridge (ported from Bee),
 * full duplex since the 2026-12-04 topology pass.
 *
 * The server (FlightBridgeServer) is the flight phone's ear + mouth.
 * This client is the command phone's mouth + ear: when THIS phone plays
 * the command seat, it connects out to the flight phone and streams
 * sticks + the full manual command set + mode switches, AND it reads
 * the flight phone's state stream back off the same socket ([peerState])
 * so the commander sees battery, armed, airborne, the ladder floor and
 * the flight phone's own status words. Same app on both phones; either
 * end can talk, either end can listen.
 *
 * The stick stream (10 Hz) IS the heartbeat — while it flows, the far
 * phone's agent door stays fed; if this phone dies, the stream stops,
 * the far sticks expire in 800 ms, and the far floors catch the drone.
 *
 * Plain threads again: the sender must not be starvable.
 */
@SuppressLint("MissingPermission")
object BridgeClient {

    @Volatile var onStatus: ((String) -> Unit)? = null

    /** The flight phone's latest state packet (null while unlinked). */
    @Volatile var peerState: BridgeProtocol.StatePacket? = null
        private set

    @Volatile var onPeerState: ((BridgeProtocol.StatePacket) -> Unit)? = null

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var running = false

    @Volatile private var lr = 0
    @Volatile private var fb = 0
    @Volatile private var ud = 0
    @Volatile private var yaw = 0

    val connected: Boolean get() = socket?.isConnected == true && out != null

    private fun status(msg: String) { onStatus?.invoke(msg) }

    fun setSticks(l: Int, f: Int, u: Int, y: Int) {
        lr = BridgeProtocol.clampStick(l); fb = BridgeProtocol.clampStick(f)
        ud = BridgeProtocol.clampStick(u); yaw = BridgeProtocol.clampStick(y)
    }

    /** One timed stick pulse, then back to hover. Runs off the caller's thread. */
    fun pulse(l: Int, f: Int, u: Int, y: Int, ms: Long) {
        Thread {
            setSticks(l, f, u, y)
            try { Thread.sleep(ms.coerceIn(100, 3000)) } catch (_: InterruptedException) {}
            setSticks(0, 0, 0, 0)
        }.apply { isDaemon = true; name = "bridge-pulse" }.start()
    }

    fun connect(context: Context, device: BluetoothDevice) {
        disconnect(quiet = true)
        status("connecting to ${device.name ?: device.address}…")
        Thread {
            try {
                val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter: BluetoothAdapter? = bm?.adapter
                adapter?.cancelDiscovery()
                val s = device.createRfcommSocketToServiceRecord(UUID.fromString(BridgeProtocol.SERVICE_UUID))
                s.connect()
                socket = s
                out = s.outputStream
                running = true
                status("linked to ${device.name ?: "flight phone"} — this phone is the command seat now")
                Thread { readerLoop(s) }.apply { isDaemon = true; name = "bridge-client-reader" }.start()
                senderLoop()
            } catch (e: Exception) {
                status("connect failed: ${e.message?.take(70)}")
                disconnect(quiet = true)
            }
        }.apply { isDaemon = true; name = "bridge-client-connect" }.start()
    }

    private fun senderLoop() {
        var hbCounter = 0
        while (running && connected) {
            try {
                // v42 WIRING FIX (the command side gated on the wire):
                // only the commander seat (PHONE B, linked out) puts
                // real axes on the stream. Any other place streams
                // NEUTRAL — the stream is also the heartbeat, so it
                // never stops while linked (a pause, not a death),
                // but a phone that is not the commander never
                // commands. In v39–v41 the last-set axes streamed
                // from any place.
                val axes = BridgeGate.streamAxes(BridgePlace.place.value, connected, lr, fb, ud, yaw)
                writeLine(JSONObject().apply {
                    put("lr", axes[0]); put("fb", axes[1]); put("ud", axes[2]); put("yaw", axes[3])
                }.toString())
                if (++hbCounter >= 10) { hbCounter = 0; writeLine("{\"hb\":1}") }
                Thread.sleep(100)
            } catch (e: Exception) {
                status("link lost: ${e.message?.take(60)} — the far floors have her")
                break
            }
        }
        running = false
    }

    /** The UP direction: the flight phone's state stream, parsed into [peerState]. */
    private fun readerLoop(s: BluetoothSocket) {
        try {
            val reader = BufferedReader(InputStreamReader(s.inputStream, Charsets.UTF_8))
            while (true) {
                val line = reader.readLine() ?: break
                val pkt = parseState(line) ?: continue
                peerState = pkt
                onPeerState?.invoke(pkt)
            }
        } catch (_: Exception) {
            // Link gone: the sender loop reports it; peerState is
            // cleared by disconnect().
        }
    }

    private fun parseState(line: String): BridgeProtocol.StatePacket? {
        val j = try { JSONObject(line) } catch (_: Exception) { return null }
        if (!j.has("st")) return null
        return BridgeProtocol.StatePacket(
            lane = j.optString("lane", "none"),
            connected = j.optInt("conn", 0) == 1,
            armed = j.optInt("arm", 0) == 1,
            flying = j.optInt("fly", 0) == 1,
            batteryPercent = j.optInt("bat", -1),
            heightCm = j.optInt("hcm", 0),
            floor = j.optString("floor", ""),
            lastCmd = j.optString("last", ""),
            note = j.optString("note", "")
        )
    }

    fun sendCommand(cmd: String): Boolean {
        if (cmd !in BridgeProtocol.COMMANDS) return false
        if (!connected) return false
        // v42: the wire gate — commands leave only from the
        // commander seat (PHONE B). Callers already surface a false
        // as "not sent" in words.
        if (!BridgeGate.mayCommand(BridgePlace.place.value, connected)) return false
        return try { writeLine(JSONObject().put("cmd", cmd).toString()); true }
        catch (_: Exception) { false }
    }

    /** A manual-lane mode switch for the flight phone: {"mode":"speed","v":"fast"}. */
    fun sendMode(name: String, value: String): Boolean {
        if (name !in BridgeProtocol.MODES) return false
        if (!connected) return false
        if (!BridgeGate.mayCommand(BridgePlace.place.value, connected)) return false
        return try {
            writeLine(JSONObject().put("mode", name).put("v", value).toString()); true
        } catch (_: Exception) { false }
    }

    @Synchronized
    private fun writeLine(line: String) {
        val o = out ?: throw IllegalStateException("not linked")
        o.write((line + "\n").toByteArray(Charsets.UTF_8))
        o.flush()
    }

    fun disconnect(quiet: Boolean = false) {
        running = false
        peerState = null
        try { out?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        out = null; socket = null
        if (!quiet) status("unlinked — the far phone flies on its floors")
    }
}
