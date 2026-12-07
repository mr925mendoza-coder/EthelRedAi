package com.aztlan.antigravity.ui.components

data class TelemetryState(
    val flightMode: String = "P-GPS",
    val satelliteCount: Int = 18,
    val batteryPercent: Int = 92,
    val signalStrengthPercent: Int = 85,
    val altitudeMeters: Float = 45.2f,
    val distanceMeters: Float = 120.5f,
    val horizontalSpeedMs: Float = 5.8f,
    val verticalSpeedMs: Float = 0.2f
)

enum class AiBrainStatus(val label: String) {
    READY("Ready"), THINKING("Thinking..."),
    VALIDATING("Validating Safety"), WARNING("Warning")
}
