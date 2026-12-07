package com.aztlan.antigravity.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aztlan.antigravity.data.camera.DroneCamera
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fleet 0.1.18: THE capture button, on every controller (manual and AI), both lanes.
 *   TAP            = take a picture (our side, from the incoming feed, saved to the gallery)
 *   PRESS AND HOLD = record while held; letting go stops and saves the clip
 * If a recording is already running (voice command, REC chip), a tap stops it.
 * Camera actions never move the drone, so they run at once with no CONFIRM.
 */
object CaptureHold {
    const val HOLD_MS = 450L

    // Game-controller path (R1): same tap / hold rule, driven by key down / key up. MAIN thread only.
    private val handler = Handler(Looper.getMainLooper())
    private var padRunnable: Runnable? = null
    private var padStartedRec = false

    fun padDown(context: Context, onMsg: (String) -> Unit) {
        if (padRunnable != null) return // key repeat
        padStartedRec = false
        val r = Runnable { padStartedRec = true; onMsg(DroneCamera.startVideo(context)) }
        padRunnable = r
        handler.postDelayed(r, HOLD_MS)
    }

    fun padUp(context: Context, onMsg: (String) -> Unit) {
        val r = padRunnable ?: return
        padRunnable = null
        handler.removeCallbacks(r)
        if (padStartedRec) {
            padStartedRec = false
            if (DroneCamera.isRecording()) onMsg(DroneCamera.stopVideo("button released"))
        } else if (DroneCamera.isRecording()) {
            onMsg(DroneCamera.stopVideo("button tapped"))
        } else {
            onMsg(DroneCamera.takePhoto(context))
        }
    }
}

@Composable
fun CaptureButton(onMsg: (String) -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val context = LocalContext.current
    val rec by DroneCamera.rec.collectAsState()
    val msg by rememberUpdatedState(onMsg)
    val ring = Color(0xFFFF3B30)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (rec.recording) Color(0xFFFF4E52) else Color(0xFF06154C))
            .border(3.dp, if (rec.recording) Color.White else ring, CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val wasRecording = DroneCamera.isRecording()
                    val released = withTimeoutOrNull(CaptureHold.HOLD_MS) { tryAwaitRelease() }
                    when {
                        released == true ->
                            msg(if (wasRecording) DroneCamera.stopVideo("button tapped") else DroneCamera.takePhoto(context))
                        released == false -> {} // gesture was cancelled
                        wasRecording -> tryAwaitRelease() // held while already recording: nothing new to start
                        else -> {
                            msg(DroneCamera.startVideo(context))
                            val started = DroneCamera.isRecording()
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (started && DroneCamera.isRecording()) msg(DroneCamera.stopVideo("button released"))
                            }
                        }
                    }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Text(if (rec.recording) "■" else "●", color = if (rec.recording) Color.White else ring, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.ExtraBold)
    }
}
