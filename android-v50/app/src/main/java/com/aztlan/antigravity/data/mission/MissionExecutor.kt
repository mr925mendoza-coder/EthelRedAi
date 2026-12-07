package com.aztlan.antigravity.data.mission

import com.aztlan.antigravity.data.DroneHub
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class MissionState { IDLE, RUNNING, COMPLETE, ABORTED, FAILED }

data class MissionProgress(
    val state: MissionState = MissionState.IDLE,
    val missionName: String = "",
    val stepIndex: Int = -1,
    val stepCount: Int = 0,
    val message: String = ""
)

/** One drone as the executor sees it. Wraps the EXISTING managers in DroneHub; changes none of them. */
private interface MissionLink {
    val profile: DroneProfile
    fun connected(): Boolean
    /** False when the link looks dead or stale. */
    fun healthy(): Boolean
    fun flying(): Boolean
    /** Null when this drone type does not report it. */
    fun batteryPercent(): Int?
    fun heightM(): Double?
    fun sticks(lr: Int, fb: Int, ud: Int, yaw: Int)
    suspend fun takeoff(): Boolean
    suspend fun land(): Boolean
}

private class TelloLink : MissionLink {
    private val t get() = DroneHub.tello
    override val profile = DroneProfile.TELLO
    override fun connected() = t.state.value.connected
    override fun healthy() = t.state.value.connected && t.state.value.telemetryHealthy
    override fun flying() = t.state.value.inAir
    override fun batteryPercent(): Int? = t.state.value.batteryPercent.takeIf { it in 0..100 }
    override fun heightM(): Double = t.state.value.heightCm / 100.0
    override fun sticks(lr: Int, fb: Int, ud: Int, yaw: Int) = t.setSticks(lr, fb, ud, yaw)
    // Same sequence the AI panel already uses: arm if needed, then take off.
    override suspend fun takeoff(): Boolean = (t.state.value.armed || t.arm()) && t.takeoff()
    override suspend fun land(): Boolean = t.land()
}

private class KyLink : MissionLink {
    private val k get() = DroneHub.ky
    override val profile = DroneProfile.KY
    override fun connected() = k.state.value.connected
    override fun healthy() = k.state.value.connected
    override fun flying() = k.state.value.flying
    override fun batteryPercent(): Int? = null
    override fun heightM(): Double? = null
    override fun sticks(lr: Int, fb: Int, ud: Int, yaw: Int) = k.setSticks(lr, fb, ud, yaw)
    override suspend fun takeoff(): Boolean { k.takeoff(); return true }   // no acknowledgement on this drone
    override suspend fun land(): Boolean { k.land(); return true }
}

private class WifiUavLink : MissionLink {
    private val w get() = DroneHub.wifiUav
    override val profile = DroneProfile.WIFI_UAV
    override fun connected() = w.state.value.connected
    override fun healthy() = w.state.value.connected
    override fun flying() = w.state.value.flying
    override fun batteryPercent(): Int? = null
    override fun heightM(): Double? = null
    override fun sticks(lr: Int, fb: Int, ud: Int, yaw: Int) = w.setSticks(lr, fb, ud, yaw)
    // One pilot CONFIRM covers unlock + takeoff. Takeoff and land are ONE toggle bit: only send it the right way.
    override suspend fun takeoff(): Boolean { if (w.state.value.flying) return false; return w.armAndTakeoff() }
    override suspend fun land(): Boolean { if (!w.state.value.flying) return true; w.land(); return true }
}

/**
 * Flies a pilot-confirmed [MissionPlan] by driving the EXISTING stick / takeoff / land API of whichever
 * drone DroneHub says is live. It replaces nothing: manual sticks, the Pilot Seat, AI CONFIRM and
 * EMERGENCY all keep working, and EMERGENCY always wins.
 *
 * Safety behavior:
 *  - Re-checks the live drone before every step and every 100 ms while a step runs.
 *  - Any breach (link lost, stale telemetry, battery under the floor, altitude over the limit,
 *    pilot ABORT) zeroes the sticks and lands.
 *  - Cancelling the job (ABORT, or the screen closing) always zeroes the sticks and lands.
 *  - Open-loop drones (KY, LH-X) cannot report battery or height: their limits are estimates.
 *
 * NOT COMPILED OR FLOWN in the authoring sandbox. Test props-off first, then tethered, then outdoors.
 */
object MissionExecutor {
    private const val TICK_MS = 100L
    private const val TAKEOFF_TIMEOUT_MS = 12_000L
    private const val LAND_TIMEOUT_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var job: Job? = null

    private val _progress = MutableStateFlow(MissionProgress())
    val progress: StateFlow<MissionProgress> = _progress.asStateFlow()

    fun isRunning(): Boolean = job?.isActive == true

    private fun resolveLink(): MissionLink? = when {
        DroneHub.tello.state.value.connected -> TelloLink()
        DroneHub.ky.state.value.connected -> KyLink()
        DroneHub.wifiUav.state.value.connected -> WifiUavLink()
        else -> null
    }

    /** Profile of the drone that is connected right now, or null if none. */
    fun liveProfile(): DroneProfile? = resolveLink()?.profile

    /** True when the connected drone is airborne (the app's own flying flag for open-loop drones). */
    fun liveFlying(): Boolean = resolveLink()?.flying() == true

    /**
     * Starts the mission. Returns an error message if it will not start, or null when it is running.
     * [look] is called on LOOK steps and should return a short description (or an error message).
     */
    fun start(plan: MissionPlan, look: (suspend () -> String)? = null): String? {
        if (isRunning()) return "A mission is already running. ABORT it first."
        if (DroneHub.tello.isMoveRunning()) return "A signature move is running on the Tello. Wait for it to finish."
        val link = resolveLink() ?: return "No vehicle link. Connect the drone first."
        if (link.profile.label != plan.profile.label) {
            return "The connected drone is ${link.profile.label} but this mission was planned for ${plan.profile.label}. Send it again."
        }
        if (link.profile.hasBattery) {
            val b = link.batteryPercent() ?: return "Battery level unknown. Wait for telemetry, then confirm again."
            if (b < plan.minBatteryPercent + 5) return "Battery is $b%; this mission needs at least ${plan.minBatteryPercent + 5}% to start."
            if (!link.healthy()) return "Telemetry is not healthy yet. Wait for the link to settle."
        }
        pendingReason = "Pilot abort"
        landOnCancel = true
        _progress.value = MissionProgress(MissionState.RUNNING, plan.name, 0, plan.steps.size, "Starting")
        job = scope.launch { run(link, plan, look) }
        return null
    }

    /** Pilot ABORT: stops the mission, zeroes the sticks and lands. Safe to call any time. */
    fun abort(reason: String = "Pilot abort") {
        pendingReason = reason
        landOnCancel = true
        job?.cancel()
    }

    /**
     * Pilot TAKEOVER: the agent lets go. Sticks are zeroed and the mission stops, but the drone is NOT told to land,
     * so the pilot can fly it by hand right away. Used when switching to MANUAL, touching the on-screen stick, and
     * before EMERGENCY (so the agent cannot send a land toggle after the pilot cut the drone).
     */
    fun release(reason: String = "Pilot took control") {
        pendingReason = reason
        landOnCancel = false
        job?.cancel()
    }
    @Volatile private var pendingReason = "Pilot abort"
    @Volatile private var landOnCancel = true

    private fun publish(state: MissionState, plan: MissionPlan, index: Int, message: String) {
        _progress.value = MissionProgress(state, plan.name, index, plan.steps.size, message)
    }

    /** Returns a reason string if the mission must stop now, else null. */
    private fun breach(link: MissionLink, plan: MissionPlan, airborne: Boolean): String? {
        if (!link.connected()) return "Link lost"
        if (!link.healthy()) return "Telemetry stale"
        // The pilot landed or cut the drone by hand (LAND / EMERGENCY): stop sending it commands.
        if (airborne && !link.flying()) return "Drone is no longer flying (landed by the pilot?)"
        link.batteryPercent()?.let { if (it < plan.minBatteryPercent) return "Battery $it% is under the ${plan.minBatteryPercent}% floor" }
        link.heightM()?.let { if (it > plan.maxAltitudeM + 0.5) return "Altitude %.1f m is over the %.1f m limit".format(it, plan.maxAltitudeM) }
        return null
    }

    /** Holds for [seconds], re-sending the given sticks every tick. Returns a breach reason or null. */
    private suspend fun hold(link: MissionLink, plan: MissionPlan, airborne: Boolean, seconds: Double, lr: Int, fb: Int, ud: Int): String? {
        val end = System.currentTimeMillis() + (seconds * 1000).toLong()
        while (System.currentTimeMillis() < end) {
            breach(link, plan, airborne)?.let { return it }
            link.sticks(lr, fb, ud, 0)
            delay(TICK_MS)
        }
        link.sticks(0, 0, 0, 0)
        return null
    }

    private suspend fun stopAndLand(link: MissionLink) {
        link.sticks(0, 0, 0, 0)
        if (link.connected()) {
            withTimeoutOrNull(LAND_TIMEOUT_MS) { link.land() }
        }
    }

    private suspend fun run(link: MissionLink, plan: MissionPlan, look: (suspend () -> String)?) {
        var airborne = false
        try {
            for ((i, step) in plan.steps.withIndex()) {
                publish(MissionState.RUNNING, plan, i, "Step ${i + 1}/${plan.steps.size}: ${step.describe()}")
                breach(link, plan, airborne)?.let { why ->
                    if (airborne) stopAndLand(link)
                    publish(MissionState.ABORTED, plan, i, "Aborted: $why. " + if (airborne) "Landing." else "Nothing was flown.")
                    return
                }
                var why: String? = null
                when (step.action) {
                    MissionAction.TAKEOFF -> {
                        val ok = withTimeoutOrNull(TAKEOFF_TIMEOUT_MS) { link.takeoff() } ?: false
                        if (!ok) {
                            publish(MissionState.FAILED, plan, i, "Takeoff was not accepted. Nothing was flown.")
                            return
                        }
                        airborne = true
                        why = hold(link, plan, airborne, step.seconds, 0, 0, 0)
                    }
                    MissionAction.MOVE -> {
                        val p = link.profile.stickPercent
                        val (lr, fb, ud) = when (step.direction) {
                            MissionDirection.FORWARD -> Triple(0, p, 0)
                            MissionDirection.BACK -> Triple(0, -p, 0)
                            MissionDirection.LEFT -> Triple(-p, 0, 0)
                            MissionDirection.RIGHT -> Triple(p, 0, 0)
                            MissionDirection.UP -> Triple(0, 0, p)
                            MissionDirection.DOWN -> Triple(0, 0, -p)
                            null -> Triple(0, 0, 0)
                        }
                        why = hold(link, plan, airborne, step.seconds, lr, fb, ud)
                        if (why == null) why = hold(link, plan, airborne, 0.6, 0, 0, 0) // let it settle before the next step
                    }
                    MissionAction.HOVER -> why = hold(link, plan, airborne, step.seconds, 0, 0, 0)
                    MissionAction.LOOK -> {
                        why = hold(link, plan, airborne, 1.0, 0, 0, 0)
                        if (why == null && look != null) {
                            val seen = withTimeoutOrNull(15_000L) { look() } ?: "Look timed out."
                            publish(MissionState.RUNNING, plan, i, "Saw: $seen")
                            // Keep hovering while the answer is read; a still image is NOT obstacle avoidance.
                            why = hold(link, plan, airborne, 1.0, 0, 0, 0)
                        }
                    }
                    MissionAction.LAND -> {
                        link.sticks(0, 0, 0, 0)
                        withTimeoutOrNull(LAND_TIMEOUT_MS) { link.land() }
                        delay((step.seconds * 1000).toLong().coerceAtMost(8_000L))
                        airborne = false
                    }
                }
                if (why != null) {
                    stopAndLand(link)
                    publish(MissionState.ABORTED, plan, i, "Aborted: $why. Landing.")
                    return
                }
            }
            publish(MissionState.COMPLETE, plan, plan.steps.size, "Mission complete.")
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                val landNow = landOnCancel && (airborne || link.flying())
                if (landNow) stopAndLand(link) else link.sticks(0, 0, 0, 0)
                publish(MissionState.ABORTED, plan, -1, "$pendingReason. Sticks zeroed" + if (landNow) ", landing." else if (airborne) ". Pilot has control (not landing)." else ".")
            }
            throw e
        } catch (t: Throwable) {
            withContext(NonCancellable) {
                if (airborne) stopAndLand(link) else link.sticks(0, 0, 0, 0)
                publish(MissionState.FAILED, plan, -1, "Mission error: ${t.message}. " + if (airborne) "Landing." else "")
            }
        } finally {
            link.sticks(0, 0, 0, 0)
        }
    }
}
