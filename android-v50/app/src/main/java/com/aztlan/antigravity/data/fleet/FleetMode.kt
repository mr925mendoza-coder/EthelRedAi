package com.aztlan.antigravity.data.fleet

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** SOLO = one pilot, one drone on whichever lane is connected. FLEET = four node tabs + orchestrator. */
enum class FlightMode { SOLO, FLEET }

/**
 * Fleet 0.1.19: the SOLO PILOT / FLEET switch. Remembered across launches. Defaults to SOLO, because
 * only one radio exists today. Switching never lands or commands a drone: going to SOLO only makes any
 * hand-flown node other than node 1 safe (sticks to zero), through FleetNodes.releaseManual.
 */
object FleetMode {
    private const val PREFS = "ethelredai_fleet_mode"
    private const val KEY = "mode"

    private val _mode = MutableStateFlow(FlightMode.SOLO)
    val mode: StateFlow<FlightMode> = _mode.asStateFlow()

    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        _mode.value = FlightMode.values().firstOrNull { it.name == saved } ?: FlightMode.SOLO
    }

    fun set(context: Context, m: FlightMode) {
        loaded = true
        _mode.value = m
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, m.name).apply()
    }

    /** One line for the AI prompt, so the agent knows which mode the pilot chose. */
    fun promptLine(): String = when (_mode.value) {
        FlightMode.SOLO -> "FLIGHT MODE: SOLO PILOT. You fly the one connected drone. "
        FlightMode.FLEET -> "FLIGHT MODE: FLEET orchestrator. Only node 1 has a real radio today; never claim to command nodes 2 to 4. "
    }
}
