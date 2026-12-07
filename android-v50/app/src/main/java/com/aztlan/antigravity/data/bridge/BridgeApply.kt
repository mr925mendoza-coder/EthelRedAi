package com.aztlan.antigravity.data.bridge

import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.wifiuav.WifiUavSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * EthelRedAi 0.1.34 — the ONE door every bridge action walks through.
 *
 * Whether a packet arrived from the other phone (server), or the brain
 * on THIS phone decided it (ladder at home), it lands here and goes to
 * the connected lane's agent door — the same floors, the same pilot
 * override, no second path. FlightBridgeServer used to carry its own
 * copy of this; now both callers share this one.
 *
 * The vocabulary is the FULL manual set (BridgeProtocol.COMMANDS): the
 * command phone can do everything the manual controller on this phone
 * can do — arm, takeoff, land, return, hover, emergency, calibrate —
 * plus the manual lane's mode switches (speed, headless) via [mode].
 * Per-lane meanings mirror GeminiIntentParser.executeConfirmedAction,
 * the local confirmed-action path, so the bridge and the local panel
 * can never disagree about what a word does on a given lane.
 */
object BridgeApply {

    private val cmdScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun sticks(lr: Int, fb: Int, ud: Int, yaw: Int) {
        when {
            // Every lane takes bridge sticks through its AGENT door: they
            // expire in 800 ms and the pilot's fresh sticks refuse them.
            // (Tello gained its agent door with this pass — it used to
            // take plain setSticks here, which never expired and could
            // fight the pilot's thumbs.)
            DroneHub.tello.state.value.connected -> DroneHub.tello.setSticksAgent(lr, fb, ud, yaw)
            DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.setSticksAgent(lr, fb, ud, yaw)
            DroneHub.ky.state.value.connected -> DroneHub.ky.setSticksAgent(lr, fb, ud, yaw)
        }
    }

    fun hover() = sticks(0, 0, 0, 0)

    fun command(cmd: String) {
        when (cmd) {
            "takeoff" -> cmdScope.launch {
                when {
                    DroneHub.tello.state.value.connected -> DroneHub.tello.takeoff()
                    DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.takeoff()
                    DroneHub.ky.state.value.connected -> DroneHub.ky.takeoff()
                }
            }
            "arm" -> cmdScope.launch {
                when {
                    DroneHub.tello.state.value.connected -> DroneHub.tello.arm()
                    // WifiUav.arm() self-guards (refuses while flying / landing /
                    // emergency lockout), same as the local ARM button's path.
                    DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.arm()
                    // KY has no separate arm step: TAKEOFF carries it (the local
                    // confirmed-action path answers the same way). Nothing to send.
                    DroneHub.ky.state.value.connected -> Unit
                }
            }
            "land" -> cmdScope.launch {
                when {
                    DroneHub.tello.state.value.connected -> DroneHub.tello.land()
                    DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.land()
                    DroneHub.ky.state.value.connected -> DroneHub.ky.land()
                }
            }
            "rtl" -> cmdScope.launch {
                // Return = come home and land. Only the MAVLink lane has a
                // true RTL; on the app's three lanes the local confirmed
                // action path lands her (Tello has no RTL SDK command; on
                // the LH-X the land bit is a toggle, so it is sent ONLY
                // while she is marked flying — never as a blind toggle).
                when {
                    DroneHub.tello.state.value.connected -> DroneHub.tello.land()
                    DroneHub.wifiUav.state.value.connected ->
                        if (DroneHub.wifiUav.state.value.flying) DroneHub.wifiUav.land()
                    DroneHub.ky.state.value.connected -> DroneHub.ky.land()
                }
            }
            "hover" -> hover()
            "emergency" -> {
                when {
                    DroneHub.tello.state.value.connected -> DroneHub.tello.emergency()
                    DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.emergency()
                    DroneHub.ky.state.value.connected -> DroneHub.ky.emergency()
                }
            }
            "calibrate" -> {
                when {
                    DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.calibrate()
                    DroneHub.ky.state.value.connected -> DroneHub.ky.calibrateGyro()
                    // Tello has no gyro-calibrate command; the local panel's
                    // calibrate for Tello is a words-only answer too.
                    else -> Unit
                }
            }
        }
    }

    /** The manual lane's mode switches, carried over the bridge: {"mode":"speed","v":"fast"}. */
    fun mode(name: String, value: String) {
        when (name) {
            "speed" -> when {
                DroneHub.tello.state.value.connected ->
                    DroneHub.tello.setFastSpeed(value == "fast")
                DroneHub.wifiUav.state.value.connected ->
                    DroneHub.wifiUav.setSpeed(
                        when (value) {
                            "fast" -> WifiUavSpeed.HIGH
                            "mid" -> WifiUavSpeed.MEDIUM
                            else -> WifiUavSpeed.LOW
                        }
                    )
                // KY has no speed mode on its local panel either.
                else -> Unit
            }
            "headless" -> {
                val on = value == "on"
                when {
                    DroneHub.ky.state.value.connected ->
                        if (DroneHub.ky.state.value.headless != on) DroneHub.ky.toggleHeadless()
                    DroneHub.wifiUav.state.value.connected ->
                        if (DroneHub.wifiUav.isHeadless() != on) DroneHub.wifiUav.toggleHeadless()
                    // Tello has no headless mode.
                    else -> Unit
                }
            }
        }
    }
}
