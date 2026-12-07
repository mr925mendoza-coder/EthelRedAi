package com.aztlan.antigravity.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.NetworkWifi
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aztlan.antigravity.ui.SupportedAiEngine

/** Top Telemetry Status Bar: flight mode, system stats, AI engine selector. */
@Composable
fun TopTelemetryBar(
    telemetry: TelemetryState,
    activeEngine: SupportedAiEngine,
    aiStatus: AiBrainStatus,
    onOpenAgentSelector: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(8.dp),
        color = Color.Black.copy(alpha = 0.75f),
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Flight Mode & Core Telemetry Badges
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgeBox(
                    text = telemetry.flightMode,
                    containerColor = Color(0xFF29416F)
                )
                TelemetryBadge(icon = Icons.Default.Satellite, text = "${telemetry.satelliteCount}")
                TelemetryBadge(icon = Icons.Default.NetworkWifi, text = "${telemetry.signalStrengthPercent}%")
                TelemetryBadge(icon = Icons.Default.BatteryChargingFull, text = "${telemetry.batteryPercent}%")
            }
            // Right: AI Agent Selector Trigger & Status Indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = aiStatus.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (aiStatus) {
                        AiBrainStatus.READY -> Color(0xFF28E85C)
                        AiBrainStatus.THINKING, AiBrainStatus.VALIDATING -> Color(0xFFFFB83D)
                        AiBrainStatus.WARNING -> Color(0xFFFF4E52)
                    }
                )
                OutlinedButton(
                    onClick = onOpenAgentSelector,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = "AI: ${activeEngine.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/** Bottom Metrics Bar: dynamic flight telemetry values (Altitude, Distance, Speed). */
@Composable
fun BottomMetricsBar(
    telemetry: TelemetryState,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        color = Color.Black.copy(alpha = 0.8f),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricItem(label = "ALTITUDE", value = String.format("%.1fm", telemetry.altitudeMeters))
            MetricDivider()
            MetricItem(label = "DISTANCE", value = String.format("%.1fm", telemetry.distanceMeters))
            MetricDivider()
            MetricItem(label = "H. SPEED", value = String.format("%.1fm/s", telemetry.horizontalSpeedMs))
            MetricDivider()
            MetricItem(label = "V. SPEED", value = String.format("%.1fm/s", telemetry.verticalSpeedMs))
        }
    }
}

// --- Helper components ---

@Composable
fun TelemetryBadge(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(text = text, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun BadgeBox(text: String, containerColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = Color.Gray, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun MetricDivider() {
    Box(modifier = Modifier.height(24.dp).width(1.dp).background(Color.DarkGray))
}
