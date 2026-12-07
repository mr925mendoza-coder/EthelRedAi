package com.aztlan.antigravity.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aztlan.antigravity.data.follow.FollowMe
import com.aztlan.antigravity.data.follow.FollowPhase
import com.aztlan.antigravity.data.follow.FollowState

/**
 * v1.4.20: drawn on top of the camera picture while Follow Me is on.
 *  - PICK: a tap anywhere on the picture locks onto the person there.
 *  - TRACKING / SEARCHING: the box shows where the app thinks the person is (green = seen, orange = lost).
 * [fitAspect] is the picture's width / height when it is shown letterboxed (LH-X77PRO), or null when it is stretched to the
 * whole view (Tello), so a tap maps to the right spot in the picture.
 */
@Composable
fun FollowOverlay(fs: FollowState, fitAspect: Float?) {
    if (fs.phase == FollowPhase.IDLE) return
    var size by remember { mutableStateOf(IntSize.Zero) }

    // Where the picture really sits inside this view: left, top, width, height.
    fun rect(): FloatArray {
        val vw = size.width.toFloat()
        val vh = size.height.toFloat()
        if (fitAspect == null || vw <= 0f || vh <= 0f) return floatArrayOf(0f, 0f, vw, vh)
        return if (vw / vh > fitAspect) {
            val dw = vh * fitAspect
            floatArrayOf((vw - dw) / 2f, 0f, dw, vh)
        } else {
            val dh = vw / fitAspect
            floatArrayOf(0f, (vh - dh) / 2f, vw, dh)
        }
    }

    val picking = fs.phase == FollowPhase.PICK
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .then(
                if (picking) Modifier.pointerInput(fitAspect, size) {
                    detectTapGestures { tap ->
                        val r = rect()
                        if (r[2] > 0f && r[3] > 0f) {
                            val nx = (tap.x - r[0]) / r[2]
                            val ny = (tap.y - r[1]) / r[3]
                            if (nx in 0f..1f && ny in 0f..1f) FollowMe.lock(nx, ny)
                        }
                    }
                } else Modifier
            )
    ) {
        if (!picking) {
            val seen = fs.phase == FollowPhase.TRACKING
            Canvas(Modifier.fillMaxSize()) {
                val r = rect()
                val w = fs.w * r[2]
                val h = fs.h * r[3]
                val left = r[0] + fs.cx * r[2] - w / 2f
                val top = r[1] + fs.cy * r[3] - h / 2f
                drawRect(
                    color = if (seen) Color(0xFF28E85C) else Color(0xFFFFB83D),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    style = Stroke(width = 4f)
                )
            }
        }
        Text(
            text = if (picking) "FOLLOW ME: TAP THE PERSON TO FOLLOW"
            else if (fs.phase == FollowPhase.TRACKING) "FOLLOWING · tap FOLLOW or touch a stick to stop"
            else "LOST YOU · HOVERING",
            color = if (fs.phase == FollowPhase.SEARCHING) Color(0xFFFFB83D) else Color(0xFF28E85C),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp)
        )
    }
}
