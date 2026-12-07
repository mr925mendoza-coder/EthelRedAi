package com.aztlan.antigravity.data.follow

import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.drone.DroneFamily
import kotlin.math.roundToInt

/**
 * v1.4.20: how Follow Me behaves on EACH drone, in one place. FollowMe.kt (the control loop) reads the numbers, and the
 * AI agent's cards and Follow Me briefings are generated from the SAME numbers, so what the agent tells the pilot can
 * never drift away from what the code does.
 *
 * Sources: Ryze "Tello User Manual v1.4" (2018.09) and the LH-X77PRO instruction manual + KY UFO app sheet.
 * What each manual means for following:
 *
 *  TELLO   - Vision Positioning System (camera + infrared under the nose) holds position over a textured surface from
 *            0.3 m to 30 m (best under 6 m), so with centred sticks it stays put and only TURNS. Over plain, shiny, wet,
 *            dark, moving or repeating ground, in dim light, or when flying fast below 0.5 m it drops to Attitude mode
 *            (nose light blinks yellow slowly): no position hold, it drifts. No obstacle sensors. Reports battery, height,
 *            flight time. The AI path ([TelloPilotManager.setSticks]) is NOT scaled by the SLOW/FAST mode, so a stick
 *            value is the value the drone gets.
 *  LH-X77PRO  - barometer height hold only: "does not have a fixed point effect", it drifts slightly while hovering. A radar
 *            pod makes it hover and stop moving toward a wall or obstacle in front/back/left/right (weak in sunlight, over
 *            glass or mirrors, and black objects); the app cannot read or set that mode, only show a flag. It reports no
 *            battery or height. Unstable below about 30 cm (ground effect). Camera tilt is remote keys 4 and 5 only; the app
 *            sheet has no tilt control. The app scales every stick by the speed tier (LOW 0.30, MEDIUM 0.60, HIGH 1.00).
 */
data class FollowProfile(
    val family: DroneFamily,
    val label: String,
    /** Strongest turn the loop may ask for, as the stick percent the DRONE should effectively get (after any speed-tier scaling). */
    val maxYaw: Float,
    /** Experimental distance keeping only: strongest forward / backward push, same units. */
    val maxFwd: Float,
    val maxBack: Float,
    /** Turn command per unit of left/right error (error = 0..0.5 of picture width). */
    val yawGain: Float,
    /** No turning while the person is within this fraction of picture width from the centre. */
    val yawDeadband: Float,
    /** Follow Me refuses to start below this battery %, and ends below [stopBatteryPct]. -1 = the drone reports no battery. */
    val startMinBatteryPct: Int,
    val stopBatteryPct: Int,
    /** True when the drone's driver multiplies sticks by a speed tier, so the loop divides it back out. */
    val compensatesSpeedTier: Boolean,
    val holdsPosition: Boolean,
    val hasObstacleSensing: Boolean
)

object FollowProfiles {

    val TELLO = FollowProfile(
        family = DroneFamily.TELLO, label = "DJI Tello",
        maxYaw = 28f, maxFwd = 20f, maxBack = 10f, yawGain = 80f, yawDeadband = 0.06f,
        startMinBatteryPct = 30, stopBatteryPct = 20,
        compensatesSpeedTier = false, holdsPosition = true, hasObstacleSensing = false
    )

    val LHX70 = FollowProfile(
        family = DroneFamily.LHX70, label = "LH-X77PRO",
        maxYaw = 25f, maxFwd = 18f, maxBack = 10f, yawGain = 80f, yawDeadband = 0.06f,
        startMinBatteryPct = -1, stopBatteryPct = -1,
        compensatesSpeedTier = true, holdsPosition = false, hasObstacleSensing = true
    )

    fun of(f: DroneFamily): FollowProfile? = when (f) {
        DroneFamily.TELLO -> TELLO
        DroneFamily.LHX70 -> LHX70
        DroneFamily.NONE -> null
    }

    /** True when the LH-X77PRO is connected through the FLOW-WIFI door (the only door that gives the app a readable picture). */
    private fun lhx70VideoDoor(): Boolean = DroneHub.wifiUav.state.value.connected

    /** The reply the pilot gets (and hears) when Follow Me is armed. Drone-specific. */
    fun briefing(f: DroneFamily): String = when (f) {
        DroneFamily.TELLO ->
            "FOLLOW ME armed on the Tello. Tap the person on the camera picture. The Tello holds its own position with its " +
                "downward sensors, so it should stay put and only turn to keep you centred. If its nose light goes slow yellow " +
                "(Attitude mode: plain, shiny, dark or moving ground) it cannot hold position: land. It has no obstacle sensors: " +
                "propeller guards on, open space, stay clear of other people, and be ready to take the sticks."
        DroneFamily.LHX70 -> {
            val tier = DroneHub.wifiUav.state.value.speed.name
            "FOLLOW ME armed on the LH-X77PRO. Tap the person on the camera picture. This drone holds height only, not position, " +
                "so it will drift while it turns. Its radar can stop it near walls, but it is weak in sunlight and over glass or black " +
                "objects, so do not rely on it. The app cannot tilt its camera: set the angle with the remote's camera keys 4 and 5 so " +
                "the person is in the picture. Speed tier is $tier; the app evens that out for turning. Open space, and be ready to take the sticks."
        }
        DroneFamily.NONE -> "Follow Me: no drone is connected."
    }

    /** What the AI agent knows about Follow Me while this drone is connected. Sent with every command inside the drone card. */
    fun agentCard(f: DroneFamily): String {
        val p = of(f) ?: return ""
        val common =
            "FOLLOW ME (${p.label}): the pilot takes off, taps FOLLOW (or says follow me), then taps the person on the camera picture " +
                "(green box = tracked, orange = lost). It follows by VIDEO only, with a small tracker on the phone (no AI call per frame): " +
                "it only TURNS to keep the person centred, up to ${p.maxYaw.roundToInt()}% stick; it never climbs, descends or slides sideways and never uses GPS. " +
                "Forward/back distance keeping is experimental and OFF unless the pilot says 'follow distance on' " +
                "(then at most ${p.maxFwd.roundToInt()}% forward and ${p.maxBack.roundToInt()}% back; say 'follow distance off' to end it). " +
                "It ends and the drone hovers when the pilot touches a stick, taps FOLLOW again, says 'stop following', presses LAND, HOVER, EMERGENCY or DISCONNECT, " +
                "a mission starts, the drone link or picture goes stale, the person is lost for ${FollowMe.LOST_HOVER_MS / 1000} s, or ${FollowMe.MAX_SECONDS / 60} minutes pass. " +
                "You cannot start or stop Follow Me: the app does that from the pilot's own words and tap. Only report what FOLLOW STATE says, and never claim it is following unless it says TRACKING. "
        return common + when (f) {
            DroneFamily.TELLO ->
                "TELLO SPECIFICS: it holds its own position with its vision positioning (nose light green, blinking twice), so it stays put while turning; " +
                    "in Attitude mode (nose light slow yellow) it drifts, so tell the pilot to land. It has NO obstacle sensors. " +
                    "Follow Me starts only airborne, with the Tello picture live and battery at least ${p.startMinBatteryPct}%, and ends under ${p.stopBatteryPct}%. " +
                    "The app also lands at 10% or less. Its speed mode (SLOW/FAST) does not change Follow Me."
            DroneFamily.LHX70 ->
                if (lhx70VideoDoor())
                    "LH-X77PRO SPECIFICS: it holds height with a barometer only and has NO position hold, so it drifts while turning and the person can slide out of the picture. " +
                        "Its radar may stop it near obstacles in front, back, left or right, but it is weak in sunlight and over glass or black objects, and the app cannot read it: do not promise it will avoid anything. " +
                        "It reports no battery or height, so never quote them and tell the pilot to watch the drone and land early. " +
                        "The app cannot tilt its camera (remote keys 4 and 5 only), so the pilot sets the angle first. " +
                        "The app scales sticks by the speed tier (LOW 30%, MEDIUM 60%, HIGH 100%); Follow Me evens that out, so turning is the same on any tier. " +
                        "Follow Me needs the FLOW-WIFI connection, which is the one that is live now."
                else
                    "LH-X77PRO SPECIFICS: Follow Me is NOT available on this connection. This is the KY connection, whose video is a player view the app cannot read. " +
                        "Tell the pilot to reconnect through the FLOW-WIFI door (Flow-xxxxx) to use Follow Me."
            DroneFamily.NONE -> ""
        }
    }

    /** Extra detail, added only when the pilot's words mention following, so the normal prompt stays short. */
    fun detail(f: DroneFamily): String {
        val p = of(f) ?: return ""
        val why = "WHY IT MAY STOP OR MISS: the tracker matches the colours and shape of the tapped person, so it can swap to someone in similar clothes, " +
            "and it loses people in shadow, backlight or when they leave the picture. Orange box = lost; it hovers and gives up after ${FollowMe.LOST_HOVER_MS / 1000} s. "
        val test = when (f) {
            DroneFamily.TELLO ->
                "TEST ORDER: props off with the video up (FOLLOW must refuse on the ground), then a tethered low hover with guards on, walking slowly left and right so the nose turns after the person."
            DroneFamily.LHX70 ->
                "TEST ORDER: props off first, then a tethered low hover in open space; expect drift because there is no position hold; calibrate the gyro on a level surface first and trim if it spins or slides with no stick input."
            DroneFamily.NONE -> ""
        }
        return "FOLLOW ME DETAIL: $why$test Turn strength ${p.maxYaw.roundToInt()}%, dead zone ${(p.yawDeadband * 100).roundToInt()}% of the picture width. "
    }
}
