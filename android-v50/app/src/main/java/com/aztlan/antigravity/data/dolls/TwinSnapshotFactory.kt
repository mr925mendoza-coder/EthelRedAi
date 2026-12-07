package com.aztlan.antigravity.data.dolls

import com.aztlan.antigravity.data.drone.ActiveDrone
import com.aztlan.antigravity.data.nav.DroneTwin
import com.aztlan.antigravity.data.routes.RouteDiscProfiles
import com.aztlan.antigravity.data.terrain.DemGrid

/**
 * The snapshot composer (EthelRedAi v41, main process): everything
 * the Shadow's environment builder may know, taken from the twin's
 * own published state at the moment of asking — the pin, its ±σ,
 * the phone's position (the pin's start), the planned circle the
 * twin already warns against, and the learned wind.
 *
 * The twin itself does NOT move into the shadow doll: its tick is
 * fed synchronously by telemetry and the dashboard at ~4 Hz, and
 * IPC latency has no place inside that loop. What crosses is a
 * snapshot; what comes back is advisory geometry in the twin's own
 * warning language. Stated in the v41 sheet, not hidden.
 *
 * Terrain: the twin holds no height grid today (her DEM lives in
 * the route terrain stack), so [withTerrain] is the explicit door
 * for a caller that has one — a DemGrid is flattened into the
 * payload's plain arrays. With no grid, the Shadow states the
 * absence honestly ("bubbles and string only").
 */
object TwinSnapshotFactory {

    /** The twin's current snapshot (no terrain). */
    fun current(): DollPayloads.TwinSnapshot = compose(null, emptyList())

    /** The twin's current snapshot with a terrain grid + obstacles riding along. */
    fun withTerrain(
        grid: DemGrid,
        obstacles: List<DollPayloads.Obstacle>
    ): DollPayloads.TwinSnapshot = compose(grid, obstacles)

    private fun compose(
        grid: DemGrid?,
        obstacles: List<DollPayloads.Obstacle>
    ): DollPayloads.TwinSnapshot {
        val state = DroneTwin.state.value
        val pin = DroneTwin.pinFix()
        val snapshot = DollPayloads.TwinSnapshot()
        snapshot.active = state.active
        snapshot.pinLat = state.lat
        snapshot.pinLon = state.lon
        snapshot.sigmaM = state.sigmaM
        snapshot.headingDeg = state.headingDeg
        snapshot.phoneLat = pin?.startLat ?: state.lat
        snapshot.phoneLon = pin?.startLon ?: state.lon
        snapshot.fenceRadiusM =
            RouteDiscProfiles.of(ActiveDrone.family())?.signalRadiusM ?: 0.0
        snapshot.windSpeedMps = state.windSpeedMps
        snapshot.windFromDeg = state.windFromDeg
        snapshot.distFromStartM = state.distFromStartM
        snapshot.breach = state.breach
        snapshot.updatedAtMs = System.currentTimeMillis()
        if (grid != null) {
            val heights = DoubleArray(grid.rows * grid.cols)
            for (row in 0 until grid.rows) {
                for (col in 0 until grid.cols) {
                    heights[row * grid.cols + col] = grid.elevationAt(row, col)
                }
            }
            val payload = DollPayloads.HeightGrid()
            payload.rows = grid.rows
            payload.cols = grid.cols
            payload.cellSizeM = grid.cellSizeMeters
            payload.heights = heights
            snapshot.grid = payload
            snapshot.obstacles.addAll(obstacles)
        }
        return snapshot
    }
}
