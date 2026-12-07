package com.aztlan.antigravity.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OpticalVisionOverlay(
    modifier: Modifier = Modifier,
    targetLocked: Boolean = true,
    pitchAngle: Float = 0f,
    rollAngle: Float = 0f
) {
    Box(modifier = modifier.fillMaxSize()) {
        // --- Custom HUD Canvas Drawing ---
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            // 1. Draw Center Crosshair Reticle
            val crosshairSize = 40f
            drawLine(
                color = Color(0xFFFF3B30),
                start = Offset(centerX - crosshairSize, centerY),
                end = Offset(centerX + crosshairSize, centerY),
                strokeWidth = 2f
            )
            drawLine(
                color = Color(0xFFFF3B30),
                start = Offset(centerX, centerY - crosshairSize),
                end = Offset(centerX, centerY + crosshairSize),
                strokeWidth = 2f
            )
            // 2. Draw Target Lock Box if active
            if (targetLocked) {
                val boxSize = 120f
                drawRect(
                    color = Color(0xFFFF4E52),
                    topLeft = Offset(centerX - boxSize / 2f, centerY - boxSize / 2f),
                    size = Size(boxSize, boxSize),
                    style = Stroke(width = 3f)
                )
            }
        }
        // --- HUD Overlay Text Labels ---
        Text(
            text = if (targetLocked) "TARGET LOCKED [AiSuperVision]" else "SCANNING...",
            color = if (targetLocked) Color(0xFFFF4E52) else Color(0xFFFF3B30),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        )
    }
}
