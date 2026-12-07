package com.aztlan.antigravity.data.vision.agent

import kotlin.math.abs

/**
 * Fleet 0.1.26 — THE STRING (the owner's design, stated 2026-11-30):
 *
 * The drone has a camera and follows the pilot. The PHONE has a camera
 * too, and when the pilot looks back at the drone, the phone watches the
 * drone. Two cameras watching each other across the same gap make TWO
 * points — and two points make a LINE: a tether, a string, a physical
 * string besides the radio links the system already has.
 *
 * His display rule, in the same breath: the pilot does NOT need to see
 * what the phone sees — only the computer does. The pilot's screen shows
 * what the DRONE sees. The phone feed is a machine-only eye.
 *
 * WHAT THIS FILE IS: the pure geometry of the string. It takes the two
 * ends' sightings —
 *   drone end:  the person in the drone's frame (centre error, size)
 *   phone end:  the drone in the phone's frame (centre error, size)
 * and keeps the tether state:
 *   BOTH      both eyes hold their target — the full string, and the
 *             two ends CROSS-CHECK: facing each other, the person's
 *             offset in the drone frame and the drone's offset in the
 *             phone frame must be opposed (he is left-of-frame to the
 *             drone exactly when the drone is right-of-frame to him).
 *             Agreement = the string is true. Disagreement = one eye
 *             is lying (wrong blob, glare) and the string says so.
 *   DRONE_END the drone holds the pilot, the phone eye is closed
 *             (phone pocketed / not looking back) — the 0.1.24 state.
 *   PHONE_END the drone lost the pilot but the PHONE still holds the
 *             drone — the string survives on one eye: the pilot's side
 *             still knows where the drone sits, and FollowMe gets a
 *             re-acquire bearing instead of a blind hover-and-give-up.
 *   LOST      neither eye holds anything. The honest end of the string.
 *
 * The re-acquire bearing: when only the phone end holds, the drone must
 * turn to face the pilot. The pilot is looking AT the drone (that's how
 * the phone sees it), so the pilot stands somewhere along the phone's
 * line of sight — the drone turns by the phone-end centre error's
 * COMPLEMENT: yaw toward the side that recentres the pilot once his
 * camera finds him again. Expressed as a yaw hint in the same -1..1
 * units FollowMe already flies. It is a hint for the SEARCH, not a
 * steering lock — stated plainly so nobody flies it as more than it is.
 *
 * No pixels, no Android, no identity. Geometry only, unit-testable.
 */
object VisualTether {

    enum class End { BOTH, DRONE_END, PHONE_END, LOST }

    /** One eye's sighting: centre error -1..1 (left..right), size ratio 0..1, when it was seen. */
    data class Sighting(val errX: Float, val sizeRatio: Float, val atMs: Long)

    data class State(
        val end: End = End.LOST,
        val crossCheckOk: Boolean = false,
        val phoneErrX: Float = 0f,
        val phoneSize: Float = 0f,
        val droneErrX: Float = 0f,
        val droneSize: Float = 0f,
        val updatedAt: Long = 0L
    )

    /** A sighting older than this is no sighting at all — the eye blinked too long ago. */
    private const val FRESH_MS = 1500L
    /** The two ends agree when their offsets oppose within this slack (frame geometry is rough). */
    private const val OPPOSE_SLACK = 0.45f

    @Volatile private var droneEnd: Sighting? = null
    @Volatile private var phoneEnd: Sighting? = null
    @Volatile private var current: State = State()

    val state: State get() = current

    fun reset() {
        droneEnd = null; phoneEnd = null; current = State()
    }

    /** The drone eye saw the pilot (or lost him: pass null). */
    @Synchronized
    fun noteDroneEnd(s: Sighting?) { droneEnd = s; recompute(s?.atMs ?: System.currentTimeMillis()) }

    /** The phone eye saw the drone (or lost it: pass null). */
    @Synchronized
    fun notePhoneEnd(s: Sighting?) { phoneEnd = s; recompute(s?.atMs ?: System.currentTimeMillis()) }

    /**
     * Fleet 0.1.28 wiring: the phone end's RAW sighting (centre error, size,
     * its own timestamp), if it is still fresh. The shadow twin's look-back
     * correction (DroneTwin) reads this — the tether state above stays the
     * two-ends geometry for FollowMe, this is the single-end measurement.
     */
    fun phoneSighting(): Sighting? {
        val p = phoneEnd ?: return null
        return if (System.currentTimeMillis() - p.atMs <= FRESH_MS) p else null
    }

    private fun recompute(now: Long) {
        val d = droneEnd?.takeIf { now - it.atMs <= FRESH_MS }
        val p = phoneEnd?.takeIf { now - it.atMs <= FRESH_MS }
        val end = when {
            d != null && p != null -> End.BOTH
            d != null -> End.DRONE_END
            p != null -> End.PHONE_END
            else -> End.LOST
        }
        // Facing each other, the offsets oppose: his left is the drone's
        // right. Sum near zero = agreement.
        val agree = if (d != null && p != null) abs(d.errX + p.errX) <= OPPOSE_SLACK else false
        current = State(
            end = end,
            crossCheckOk = agree,
            phoneErrX = p?.errX ?: 0f, phoneSize = p?.sizeRatio ?: 0f,
            droneErrX = d?.errX ?: 0f, droneSize = d?.sizeRatio ?: 0f,
            updatedAt = now
        )
    }

    /**
     * FollowMe's re-acquire hint for the PHONE_END state: yaw -1..1
     * toward where the pilot must be, derived from the phone end's
     * sighting. Null in every other state (BOTH and DRONE_END steer from
     * the drone eye as before; LOST has nothing honest to offer).
     */
    fun reacquireYawHint(): Float? {
        val st = current
        if (st.end != End.PHONE_END) return null
        if (System.currentTimeMillis() - st.updatedAt > FRESH_MS) return null
        // The pilot looks at the drone; the drone sits at phoneErrX in
        // HIS frame, so from the drone the pilot sits opposed — turn
        // that way to bring him back into the drone's own frame.
        return (-st.phoneErrX).coerceIn(-1f, 1f)
    }

    /** One human line for the event log / pilot display. */
    fun describe(): String = when (current.end) {
        End.BOTH -> if (current.crossCheckOk) "String: both ends holding, cross-check agrees."
                    else "String: both ends holding, cross-check DISAGREES — one eye may be on the wrong thing."
        End.DRONE_END -> "String: drone end only (phone eye closed)."
        End.PHONE_END -> "String: PHONE end only — your camera still holds the drone; it knows where you stand."
        End.LOST -> "String: neither end holding."
    }
}
