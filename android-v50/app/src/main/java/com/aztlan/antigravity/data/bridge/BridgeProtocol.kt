package com.aztlan.antigravity.data.bridge

/**
 * The TWO-PHONE BRIDGE protocol (Mar's topology, 2026-12-04 — supersedes
 * the 0.1.32 split-brain framing; same app on both phones now):
 *
 *   Phone A = the FLIGHT phone. It is connected to the drone over Wi-Fi,
 *   it keeps its cellular link up at the same time (split radios), and it
 *   sends AND receives Bluetooth. Its bridge server is the ear + mouth:
 *   it applies what Phone B sends through BridgeApply (the one door) and
 *   it streams its own state back down the same socket.
 *
 *   Phone B = the COMMAND phone. It is NOT connected to the drone. It
 *   links to Phone A phone-to-phone over Bluetooth and its Ethel can
 *   COMPLETELY control the manual controller inside Phone A: the full
 *   manual command set (sticks, arm, takeoff, land, return, hover,
 *   emergency, calibrate, speed/headless modes) crosses the bridge and
 *   is applied on A through the manual lane's own doors, with the
 *   ladder's manual-over-agent priority preserved — A's pilot grabbing
 *   A's sticks refuses bridge writes exactly like any agent write.
 *
 * The link is Bluetooth RFCOMM because Phone A's Wi-Fi radio is spoken
 * for by the drone. Wire format: newline-delimited JSON, tiny packets,
 * FULL DUPLEX on one socket:
 *
 *   B -> A sticks:    {"lr":0,"fb":20,"ud":0,"yaw":0}        (10 Hz stream)
 *   B -> A command:   {"cmd":"takeoff"}   (see [COMMANDS])
 *   B -> A mode:      {"mode":"speed","v":"fast"}            (see [MODES])
 *   B -> A heartbeat: {"hb":1}            (every 200 ms of silence)
 *   A -> B state:     {"st":1,...}        (see [StatePacket], ~2 Hz)
 *
 * Discipline (the ladder, 0.1.31, is the receiving dock):
 *  - Bridge sticks enter through the lanes' agent door (setSticksAgent):
 *    they EXPIRE in 800 ms, so a dead Phone B cannot fly her on its last
 *    command, and the pilot's own fresh sticks REFUSE bridge writes at
 *    the lane door.
 *  - Link death needs no action on A: expiry + the watchdog floors are
 *    already the catch. The state flow only REPORTS the link honestly.
 *  - RFCOMM sockets have no read timeout, so liveness is decided by
 *    timestamps (see [linkAlive]) checked by the server thread — never
 *    by trusting the socket.
 *
 * The UUID and service name are duplicated in the client by design
 * (one protocol, both ends in this codebase); change them together or
 * not at all.
 */
object BridgeProtocol {

    const val SERVICE_NAME = "EthelRedStickBridge"
    const val SERVICE_UUID = "7d4f2a10-9c3b-4e8a-b5d1-2f6a8c0e5d42"

    /** Phone B heartbeats at this cadence. */
    const val HEARTBEAT_MS = 200L
    /** No packet of any kind for this long = the link is dead, whatever the socket says. */
    const val LINK_DEAD_MS = 700L
    /** Phone A streams its state back to Phone B at this cadence. */
    const val STATE_PERIOD_MS = 500L

    /**
     * The full manual command vocabulary that crosses the bridge — every
     * flight command the manual controller on Phone A accepts locally.
     * BridgeApply dispatches each one; a word that is not in this set is
     * not a bridge command and is never applied.
     */
    val COMMANDS: Set<String> = setOf(
        "takeoff", "land", "rtl", "arm", "hover", "emergency", "calibrate"
    )

    /**
     * The app's FlightAction set (data/gemini/GeminiIntentParser.kt),
     * keyed by enum name, mapped to its bridge word. The manual lane
     * accepts exactly these actions locally, so the bridge must carry
     * every one of them — BridgeProtocolTest pins this map against the
     * real enum so the two can never drift apart silently again.
     */
    val FLIGHT_ACTION_WORDS: Map<String, String> = mapOf(
        "TAKEOFF" to "takeoff",
        "RTL" to "rtl",
        "LAND" to "land",
        "ARM" to "arm",
        "EMERGENCY" to "emergency"
    )

    /** Mode switches the manual lane exposes (speed tier, headless) also cross the bridge. */
    val MODES: Set<String> = setOf("speed", "headless")

    fun linkAlive(lastPacketMs: Long, nowMs: Long): Boolean =
        lastPacketMs > 0L && nowMs - lastPacketMs <= LINK_DEAD_MS

    fun clampStick(v: Int): Int = v.coerceIn(-100, 100)

    /** One parsed line from Phone B. Sticks are null unless the line carried them. */
    data class Packet(
        val lr: Int? = null, val fb: Int? = null, val ud: Int? = null, val yaw: Int? = null,
        val cmd: String? = null,
        val mode: String? = null, val modeValue: String? = null,
        val heartbeat: Boolean = false
    )

    /**
     * One state snapshot from Phone A, streamed back to Phone B so the
     * command phone never flies blind: which lane, whether she is armed
     * and airborne, battery, height, who is flying her (the ladder
     * floor), the last command A applied, and the lane's own words.
     * batteryPercent is -1 when the lane does not report one.
     */
    data class StatePacket(
        val lane: String = "none",
        val connected: Boolean = false,
        val armed: Boolean = false,
        val flying: Boolean = false,
        val batteryPercent: Int = -1,
        val heightCm: Int = 0,
        val floor: String = "",
        val lastCmd: String = "",
        val note: String = ""
    )

    /** Pure: render a [StatePacket] as one wire line (no trailing newline). */
    fun buildStateLine(s: StatePacket): String {
        fun esc(v: String): String = v
            .replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", " ").replace("\r", " ")
        return buildString {
            append("{\"st\":1")
            append(",\"lane\":\"").append(esc(s.lane)).append("\"")
            append(",\"conn\":").append(if (s.connected) 1 else 0)
            append(",\"arm\":").append(if (s.armed) 1 else 0)
            append(",\"fly\":").append(if (s.flying) 1 else 0)
            append(",\"bat\":").append(s.batteryPercent)
            append(",\"hcm\":").append(s.heightCm)
            append(",\"floor\":\"").append(esc(s.floor)).append("\"")
            append(",\"last\":\"").append(esc(s.lastCmd)).append("\"")
            append(",\"note\":\"").append(esc(s.note)).append("\"")
            append("}")
        }
    }
}
