package com.aztlan.antigravity.data.flight

/** A route proposal that can be reviewed before any takeoff or mission upload. */
data class FlightPlanDraft(
    val name: String = "Untitled route",
    val waypoints: List<FlightWaypoint> = emptyList(),
    val maxAltitudeMeters: Float = 15f,
    val requestedBy: String = "pilot"
)

data class FlightWaypoint(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Float
)

data class FlightPlanValidation(
    val valid: Boolean,
    val issues: List<String>
)

object FlightPlanValidator {
    fun validate(plan: FlightPlanDraft): FlightPlanValidation {
        val issues = buildList {
            if (plan.waypoints.isEmpty()) add("Add at least one waypoint.")
            if (plan.maxAltitudeMeters <= 0f || plan.maxAltitudeMeters > 120f) {
                add("Maximum altitude must be between 0 and 120 meters.")
            }
            plan.waypoints.forEachIndexed { index, waypoint ->
                if (waypoint.latitude !in -90.0..90.0) add("Waypoint ${index + 1} has an invalid latitude.")
                if (waypoint.longitude !in -180.0..180.0) add("Waypoint ${index + 1} has an invalid longitude.")
                if (waypoint.altitudeMeters <= 0f || waypoint.altitudeMeters > plan.maxAltitudeMeters) {
                    add("Waypoint ${index + 1} exceeds the planned altitude limit.")
                }
            }
        }
        return FlightPlanValidation(issues.isEmpty(), issues)
    }
}
