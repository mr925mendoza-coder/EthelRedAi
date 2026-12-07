package com.aztlan.antigravity.data.drone

import com.aztlan.antigravity.data.DroneHub

/**
 * One place that says WHICH drone is live and what the app (and the AI agent) should know about it.
 * Everything drone-specific in the dashboard (manual controller title and buttons, the AI prompt, connect hints)
 * reads from here, so connecting a different drone changes all of them together.
 *
 * LH-X77PRO = the KY UFO / FLOW family. Both of its doors (192.168.169.x WiFi-UAV lane, 192.168.1.x KY lane)
 * map to the same family, because it is one drone with one set of controls.
 */
enum class DroneFamily { NONE, TELLO, LHX70 }

object ActiveDrone {

    /** Read at call time from the live link states, so each AI command and each recomposition sees the current drone. */
    fun family(): DroneFamily = when {
        DroneHub.tello.state.value.connected -> DroneFamily.TELLO
        DroneHub.wifiUav.state.value.connected || DroneHub.ky.state.value.connected -> DroneFamily.LHX70
        else -> DroneFamily.NONE
    }

    fun label(f: DroneFamily): String = when (f) {
        DroneFamily.TELLO -> "DJI TELLO"
        DroneFamily.LHX70 -> "LH-X77PRO"
        DroneFamily.NONE -> "NO DRONE"
    }

    /** Where the pilot should connect, for messages. */
    fun connectHint(f: DroneFamily): String = when (f) {
        DroneFamily.TELLO -> "tap CONNECT on the Tello Wi-Fi"
        DroneFamily.LHX70 -> "tap CONNECT on the LH-X77PRO Wi-Fi (Flow-xxxxx)"
        DroneFamily.NONE -> "join the drone's own Wi-Fi, then tap CONNECT"
    }

    /** Rules about how flight actions work for this drone. Replaces the old Tello-only wording. */
    fun flightRules(f: DroneFamily): String = when (f) {
        DroneFamily.TELLO ->
            "On the ground, takeoff and missions wait for the pilot to tap CONFIRM, and the app arms the Tello automatically. " +
                "Takeoff is refused under 30% battery. " +
                "Once the Tello is airborne, land and flight commands run immediately with no CONFIRM; 'hover' or 'hold position' stops and holds, and " +
                "'take a photo' saves a still from the live view and 'start recording' / 'stop recording' control a video file, all immediately (camera actions never move the drone). Flips and the 360 turn are only the manual controller's buttons: " +
                "you cannot start them. " +
                "The Tello has no return-to-home command: return means land. Never say you took off or landed unless the app reports it."
        DroneFamily.LHX70 ->
            "On the ground, takeoff and missions wait for the pilot to tap CONFIRM, and the app then unlocks (arms) the drone and takes off by itself. " +
                "Once the drone is airborne, land and flight commands run immediately with no CONFIRM. There is no return-to-home command."
        DroneFamily.NONE ->
            "Flight actions are queued by the app and sent only after the pilot taps CONFIRM, and only once a drone is connected."
    }

    /**
     * Short knowledge card the AI agent receives while this drone is connected. Facts here come from the LH-X77PRO
     * manual and the app's own behavior. Keep it short: it is sent with every command.
     */
    fun card(f: DroneFamily): String = baseCard(f) +
        // v1.4.20: Follow Me facts for THIS drone, generated from the same numbers the control loop uses (FollowProfile.kt).
        (if (f == DroneFamily.NONE) "" else " " + com.aztlan.antigravity.data.follow.FollowProfiles.agentCard(f)) +
        // v1.4.22: Route Disc facts for THIS drone, generated from the same numbers the route screen uses (RouteDisc.kt).
        (if (f == DroneFamily.NONE) "" else " " + com.aztlan.antigravity.data.routes.RouteDiscProfiles.agentCard(f))

    private fun baseCard(f: DroneFamily): String = when (f) {
        DroneFamily.TELLO ->
            com.aztlan.antigravity.data.tello.TelloKnowledge.CARD
        DroneFamily.LHX70 ->
            "DRONE: LH-X77PRO, a KY UFO / FLOW family quad with an obstacle-avoidance radar pod on top. " +
                "OPEN LOOP: it reports no battery, no height and no acknowledgements, so never state them as facts; " +
                "say 'estimated' and tell the pilot to watch the drone. " +
                "Controls: left stick = throttle and yaw, right stick = forward/back and side roll. " +
                "Unlock (ARM) starts the motors, then the same key lifts off and later lands; a long press is emergency stop and the drone drops. " +
                "Takeoff rises to about 1 m and holds height with a barometer only: there is NO position hold, so a slow " +
                "drift while hovering is normal. It is unstable below about 30 cm because of its own prop wash. " +
                "It powers on in LOW speed (30%); the app has LOW 30%, MEDIUM 60%, HIGH 100%. " +
                "Before the first flight put it on a level surface and run CALIBRATE (gyro); calibrate again after a crash " +
                "or if it flies crooked or a motor is not turning. If it drifts or spins with no stick input the pilot " +
                "trims it with the pitch/roll trim buttons. Flips, one-key return and headless are keys on the " +
                "physical remote only; the app does not send them, so do not offer them. Camera angle (up/down) is the remote's keys 4 and 5 and the app can tilt it too: " +
                "the pilot says 'tilt up' or 'tilt down', the app runs it at once and reports it, and you may only claim a tilt the app reported. Photo and video recording work from the app."
        DroneFamily.NONE -> "DRONE: none connected."
    }

    /**
     * Extra manual detail for what the pilot just asked, or an empty string. Appended to the AI prompt.
     * Tello topics come from the Tello manual pack; v1.4.20 adds a Follow Me detail paragraph (either drone) when the words mention following.
     */
    fun extra(f: DroneFamily, question: String): String {
        var out = ""
        if (f == DroneFamily.TELLO) {
            val t = com.aztlan.antigravity.data.tello.TelloKnowledge.lookup(question)
            if (t != null) out += "MANUAL FACTS FOR THIS QUESTION: $t "
        }
        if (f != DroneFamily.NONE && Regex("""\b(follow|following|tracking|track me)\b""").containsMatchIn(question.lowercase())) {
            out += com.aztlan.antigravity.data.follow.FollowProfiles.detail(f)
        }
        return out
    }

    /** The vehicle-state sentence for the AI prompt, built from live state. */
    /**
     * Fleet 0.1.21: gyro calibration for the CALIBRATE button on the AI controller.
     * LH-X77PRO (either door): the drone's own gyro-correction command (manual 5.2) —
     * level, on the ground; the drone answers with a fast flash, then solid.
     * Tello: DJI built it with NO IMU calibration command (its own knowledge card says
     * so) — the button answers that honestly instead of pretending.
     */
    fun calibrateGyro(): String = when (family()) {
        DroneFamily.LHX70 ->
            if (com.aztlan.antigravity.data.DroneHub.wifiUav.calibrate())
                "Calibrating the gyro. Keep the drone level and on the ground. Light: fast flash, then solid."
            else "Calibration refused: the LH-X77PRO must be connected, on the ground, and not landing."
        DroneFamily.TELLO ->
            "The Tello has no IMU calibration command — DJI left it out. Land it, power-cycle it on a level surface, and it self-levels at boot."
        DroneFamily.NONE -> "No drone is connected. Connect first, then calibrate."
    }

    fun vehicleLine(): String {
        val f = family()
        val tello = DroneHub.tello.state.value
        val ky = DroneHub.ky.state.value
        val wu = DroneHub.wifiUav.state.value
        val line = when (f) {
            DroneFamily.TELLO ->
                "Tello link LIVE, armed=${tello.armed}, airborne=${tello.inAir}, battery=${tello.batteryPercent}%, height=${tello.heightCm}cm, " +
                    "flight time=${tello.flightTimeSec}s, temperature=${tello.tempHighC}C, speed mode=${if (tello.fastSpeed) "FAST" else "SLOW"}" +
                    (tello.batteryWarning?.let { ", WARNING: $it" } ?: "")
            DroneFamily.LHX70 ->
                if (wu.connected)
                    "LH-X77PRO link LIVE (WiFi UAV door), flying(app flag)=${wu.flying}, speed=${wu.speed.name}, " +
                        "trim pitch=${wu.trimPitch} roll=${wu.trimRoll}, video ${wu.frameWidth}x${wu.frameHeight}"
                else
                    "LH-X77PRO link LIVE (KY door, ${ky.variant.name} packets), flying(app flag)=${ky.flying}"
            DroneFamily.NONE -> "NO VEHICLE LINK (no drone is connected)"
        }
        // v1.4.20: live Follow Me state, so the agent reports facts ("TRACKING", "LOST", "last ended: ...") and never guesses.
        return if (f == DroneFamily.NONE) line else line + ". " + com.aztlan.antigravity.data.follow.FollowMe.statusLine()
    }
}
