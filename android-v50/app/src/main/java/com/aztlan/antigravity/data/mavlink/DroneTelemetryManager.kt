package com.aztlan.antigravity.data.mavlink

import android.content.Context
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import io.dronefleet.mavlink.MavlinkConnection
import io.dronefleet.mavlink.common.Attitude
import io.dronefleet.mavlink.common.CommandLong
import io.dronefleet.mavlink.common.GlobalPositionInt
import io.dronefleet.mavlink.common.GpsRawInt
import io.dronefleet.mavlink.common.MavCmd
import io.dronefleet.mavlink.common.MavFrame
import io.dronefleet.mavlink.common.MissionClearAll
import io.dronefleet.mavlink.common.MissionCount
import io.dronefleet.mavlink.common.MissionItemInt
import io.dronefleet.mavlink.common.MissionRequestInt
import io.dronefleet.mavlink.minimal.Heartbeat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.math.hypot

/** Live vehicle state — field-for-field the Read Me's DroneState. */
data class DroneState(
    val isConnected: Boolean = false,
    val altitudeMeters: Float = 0f,
    val groundSpeedMps: Float = 0f,
    val headingDegrees: Int = 0,
    val flightMode: String = "DISCONNECTED",
    val gpsSatellites: Int = 0,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val pitch: Float = 0f,
    val roll: Float = 0f,
    val yaw: Float = 0f
)

/** One mission waypoint — the Read Me's WaypointTarget. */
data class WaypointTarget(
    val latitude: Double,
    val longitude: Double,
    val altitude: Float
)

/**
 * USB telemetry bridge: SiK-style radio (usb-serial-for-android) carrying
 * MAVLink (dronefleet parser), state exposed as a StateFlow.
 *
 * The Read Me referenced this class from the dashboard, the foreground
 * service, and the intent parser, but its own snippets contradict each
 * other and two of them do not compile. This is the one body that matches
 * every call the Read Me makes. Fixes, verified against the real
 * dronefleet 1.1.11 and usb-serial-for-android 3.7.0 artifacts:
 *
 *  FIX 1 (would not compile): takeoff passed `param7 = altitude` into a
 *  sendCommand that declared only param1/param2. sendCommand now carries
 *  all seven MAVLink params — takeoff altitude genuinely lives in param7.
 *
 *  FIX 2 (would not compile): the Read Me called
 *  `UsbSerialProider.getDefaultProvider()` — a class that does not exist.
 *  The real entry point is UsbSerialProber.getDefaultProber().
 *
 *  FIX 3 (would not compile): the Read Me resolved command ids through
 *  `io.dronefleet.mavlink.util.enums.MavCmd.getEntry(...)` — no such class
 *  or method exists in dronefleet. Commands are the MavCmd enum constants
 *  themselves, used directly below.
 *
 *  FIX 4 (protocol): the Read Me's mission upload blasted every
 *  MISSION_ITEM_INT immediately after MISSION_COUNT. ArduPilot/PX4 do not
 *  accept items that way — the vehicle requests each seq and the GCS
 *  answers. Upload below sends MISSION_COUNT, then answers each
 *  MISSION_REQUEST with exactly the item asked for.
 */
class DroneTelemetryManager(private val context: Context) {

    private val _droneState = MutableStateFlow(DroneState())
    val droneState: StateFlow<DroneState> = _droneState.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var parserJob: Job? = null
    private var readJob: Job? = null
    private var usbPort: UsbSerialPort? = null
    @Volatile private var mavConnection: MavlinkConnection? = null
    @Volatile private var pendingMission: List<WaypointTarget>? = null

    /** Connects to a physical USB telemetry radio (SiK / FTDI / CP210x). */
    suspend fun connectUsbRadio(baudRate: Int = 57600): Boolean = withContext(Dispatchers.IO) {
        // Fleet audit fix: a second USB attach (hub with several dongles) must not reopen the port and close the live link.
        if (usbPort != null) return@withContext true
        val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager)
        if (drivers.isEmpty()) return@withContext false
        val driver = drivers[0]
        val connection = manager.openDevice(driver.device) ?: return@withContext false
        val port = driver.ports[0]
        try {
            port.open(connection)
            port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            usbPort = port
            startMavlinkBridge(port)
            true
        } catch (e: Exception) {
            try { port.close() } catch (_: Exception) {}
            false
        }
    }

    fun disconnect() {
        parserJob?.cancel()
        readJob?.cancel()
        mavConnection = null
        pendingMission = null
        try { usbPort?.close() } catch (_: Exception) {}
        usbPort = null
        _droneState.update { DroneState() }
    }

    /** Call when the owning activity/service is destroyed for good. */
    fun shutdown() {
        disconnect()
        scope.cancel()
    }

    /** Byte bridge: serial reads -> pipe -> MAVLink parser; parser writes -> serial. */
    private fun startMavlinkBridge(port: UsbSerialPort) {
        val pipeOut = PipedOutputStream()
        val pipeIn = PipedInputStream(pipeOut, 8192)
        val serialOut = object : OutputStream() {
            override fun write(b: Int) = port.write(byteArrayOf(b.toByte()), 1000)
            override fun write(b: ByteArray, off: Int, len: Int) =
                port.write(b.copyOfRange(off, off + len), 1000)
        }
        mavConnection = MavlinkConnection.create(pipeIn, serialOut)

        readJob = scope.launch {
            val buffer = ByteArray(1024)
            while (isActive) {
                try {
                    val n = port.read(buffer, 200)
                    if (n > 0) pipeOut.write(buffer, 0, n)
                } catch (e: Exception) {
                    break
                }
            }
        }
        startMavlinkParser()
    }

    private fun startMavlinkParser() {
        val connection = mavConnection ?: return
        parserJob = scope.launch {
            while (isActive) {
                try {
                    val message = connection.next() ?: continue
                    when (val payload = message.payload) {
                        is Heartbeat -> _droneState.update {
                            it.copy(
                                isConnected = true,
                                flightMode = copterModeName(payload.customMode())
                            )
                        }
                        is GlobalPositionInt -> _droneState.update {
                            it.copy(
                                altitudeMeters = payload.relativeAlt() / 1000f,
                                groundSpeedMps =
                                    hypot(payload.vx() / 100.0, payload.vy() / 100.0).toFloat(),
                                headingDegrees = payload.hdg() / 100,
                                latitude = payload.lat() / 1e7,
                                longitude = payload.lon() / 1e7
                            )
                        }
                        is GpsRawInt -> _droneState.update {
                            it.copy(gpsSatellites = payload.satellitesVisible())
                        }
                        is Attitude -> _droneState.update {
                            it.copy(
                                pitch = payload.pitch(),
                                roll = payload.roll(),
                                yaw = payload.yaw()
                            )
                        }
                        is MissionRequestInt -> pendingMission?.let { mission ->
                            val seq = payload.seq()
                            if (seq in mission.indices) sendMissionItem(mission, seq)
                        }
                    }
                } catch (e: IOException) {
                    break
                } catch (e: Exception) {
                    // A garbled frame must never kill the telemetry loop.
                }
            }
        }
    }

    /** ArduCopter custom_mode values -> names the dashboard can show. */
    private fun copterModeName(customMode: Long): String = when (customMode) {
        0L -> "STABILIZE"
        1L -> "ACRO"
        2L -> "ALT_HOLD"
        3L -> "AUTO"
        4L -> "GUIDED"
        5L -> "LOITER"
        6L -> "RTL"
        7L -> "CIRCLE"
        9L -> "LAND"
        11L -> "DRIFT"
        13L -> "SPORT"
        14L -> "FLIP"
        15L -> "AUTOTUNE"
        16L -> "POSHOLD"
        17L -> "BRAKE"
        else -> "MODE_$customMode"
    }

    /** Sends a MAVLink COMMAND_LONG with all seven parameter slots. */
    suspend fun sendCommand(
        command: MavCmd,
        param1: Float = 0f,
        param2: Float = 0f,
        param3: Float = 0f,
        param4: Float = 0f,
        param5: Float = 0f,
        param6: Float = 0f,
        param7: Float = 0f
    ) = withContext(Dispatchers.IO) {
        val connection = mavConnection ?: return@withContext
        try {
            val cmdMessage = CommandLong.builder()
                .targetSystem(1)
                .targetComponent(1)
                .command(command)
                .confirmation(0)
                .param1(param1)
                .param2(param2)
                .param3(param3)
                .param4(param4)
                .param5(param5)
                .param6(param6)
                .param7(param7)
                .build()
            connection.send1(255, 0, cmdMessage)
        } catch (e: Exception) {
            // Link down: the command does not go out. State stays truth.
        }
    }

    /** MAV_CMD_NAV_TAKEOFF (22). Altitude rides in param7 — MAVLink spec. */
    suspend fun triggerTakeoff(altitude: Float = 10f) {
        sendCommand(MavCmd.MAV_CMD_NAV_TAKEOFF, param7 = altitude)
    }

    /** MAV_CMD_NAV_RETURN_TO_LAUNCH (20). */
    suspend fun triggerRtl() {
        sendCommand(MavCmd.MAV_CMD_NAV_RETURN_TO_LAUNCH)
    }

    /** MAV_CMD_NAV_LAND (21). */
    suspend fun triggerLand() {
        sendCommand(MavCmd.MAV_CMD_NAV_LAND)
    }

    /**
     * Uploads a waypoint mission the way the flight controller actually
     * accepts it: clear, count, then one MISSION_ITEM_INT per
     * MISSION_REQUEST (the parser above answers the requests).
     */
    suspend fun uploadWaypointMission(waypoints: List<WaypointTarget>) =
        withContext(Dispatchers.IO) {
            val connection = mavConnection ?: return@withContext
            if (waypoints.isEmpty()) return@withContext
            try {
                pendingMission = waypoints
                connection.send1(255, 0, MissionClearAll.builder()
                    .targetSystem(1).targetComponent(1).build())
                connection.send1(255, 0, MissionCount.builder()
                    .targetSystem(1).targetComponent(1).count(waypoints.size).build())
            } catch (e: Exception) {
                pendingMission = null
            }
        }

    private fun sendMissionItem(mission: List<WaypointTarget>, seq: Int) {
        val connection = mavConnection ?: return
        val wp = mission[seq]
        scope.launch {
            try {
                val itemMsg = MissionItemInt.builder()
                    .targetSystem(1)
                    .targetComponent(1)
                    .seq(seq)
                    .frame(MavFrame.MAV_FRAME_GLOBAL_RELATIVE_ALT_INT)
                    .command(MavCmd.MAV_CMD_NAV_WAYPOINT)
                    .current(if (seq == 0) 1 else 0)
                    .autocontinue(1)
                    .param1(0f).param2(0f).param3(0f).param4(Float.NaN)
                    .x((wp.latitude * 1e7).toInt())
                    .y((wp.longitude * 1e7).toInt())
                    .z(wp.altitude)
                    .build()
                connection.send1(255, 0, itemMsg)
            } catch (_: Exception) {}
        }
    }
}
