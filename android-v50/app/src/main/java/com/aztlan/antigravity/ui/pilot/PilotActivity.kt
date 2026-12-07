package com.aztlan.antigravity.ui.pilot

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.aztlan.antigravity.data.kyufo.KyUfoPilotManager
import com.aztlan.antigravity.data.tello.TelloPilotManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val Navy = Color(0xFF06154C)
private val NavyDeep = Color(0xFF031033)
private val Cyan = Color(0xFFFF3B30)
private val Green = Color(0xFF28E85C)
private val Amber = Color(0xFFFFB83D)
private val Red = Color(0xFFFF4E52)

/**
 * The Pilot Seat: a virtual-controller screen that manually flies a DJI Tello
 * through [TelloPilotManager]. Two on-screen sticks (left = throttle/yaw,
 * right = pitch/roll), TAKE OFF / LAND / EMERGENCY, and live battery + height
 * from the Tello's own state stream.
 */
class PilotActivity : ComponentActivity() {

    private lateinit var pilot: TelloPilotManager
    private lateinit var kyPilot: KyUfoPilotManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        pilot = com.aztlan.antigravity.data.DroneHub.tello
        kyPilot = com.aztlan.antigravity.data.DroneHub.ky
        setContent { PilotScreen(pilot, kyPilot, activity = this) }
    }

    override fun onDestroy() {
        // The links are shared with the AI agent, so leaving the seat keeps them up, but never
        // leave stale stick input on a drone that stays connected.
        com.aztlan.antigravity.data.DroneHub.neutralizeSticks()
        super.onDestroy()
    }
}

@Composable
private fun PilotScreen(pilot: TelloPilotManager, kyPilot: KyUfoPilotManager, activity: ComponentActivity) {
    val telloState by pilot.state.collectAsState()
    val kyState by kyPilot.state.collectAsState()
    val hubKind by com.aztlan.antigravity.data.DroneHub.activeKind.collectAsState()
    val useKy = hubKind == com.aztlan.antigravity.data.DroneHub.Kind.KY
    val autoMode by com.aztlan.antigravity.data.DroneHub.autoMode.collectAsState()
    var videoKey by remember { mutableStateOf(0) }
    // Fleet 0.1.15: our-side PHOTO / REC on the pilot seat too (owner's order: every
    // controller, both lanes, saved straight to the gallery). Message shows under the status.
    var camMsg by remember { mutableStateOf("") }
    val camRec by com.aztlan.antigravity.data.camera.DroneCamera.rec.collectAsState()
    var videoTcp by remember { mutableStateOf(true) }
    // Unified view so the existing layout works for either aircraft.
    val connected = if (useKy) kyState.connected else telloState.connected
    val flying = if (useKy) kyState.flying else telloState.inAir
    val statusText = if (useKy) kyState.statusMessage else telloState.statusMessage
    val state = telloState

    var leftStick by remember { mutableStateOf(Offset.Zero) }
    var rightStick by remember { mutableStateOf(Offset.Zero) }

    fun pushSticks() {
        val lr = axis(rightStick.x); val fb = axis(-rightStick.y)
        val ud = axis(-leftStick.y); val yw = axis(leftStick.x)
        if (useKy) kyPilot.setSticks(lr, fb, ud, yw) else pilot.setManualSticks(lr, fb, ud, yw)
    }

    Box(Modifier.fillMaxSize().background(NavyDeep)) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            // Top status bar
            Row(
                Modifier.fillMaxWidth().background(Navy.copy(alpha = 0.62f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text(if (useKy) "✈ PILOT SEAT · KY UFO" else "✈ PILOT SEAT · TELLO", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (connected) "LINK: LIVE" else "LINK: DOWN",
                    color = if (connected) Green else Amber,
                    fontSize = 16.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    "BAT: ${if (state.batteryPercent >= 0) "${state.batteryPercent}%" else "—"}",
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    "HEIGHT: ${"%.1f".format(state.heightCm / 100f)} m",
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        com.aztlan.antigravity.data.DroneHub.select(
                            if (useKy) com.aztlan.antigravity.data.DroneHub.Kind.TELLO
                            else com.aztlan.antigravity.data.DroneHub.Kind.KY
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Amber),
                    shape = RoundedCornerShape(30.dp)
                ) { Text(if (useKy) "KY UFO" else "TELLO", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { com.aztlan.antigravity.data.DroneHub.setAuto(!autoMode) },
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = if (autoMode) Green else Color.Gray),
                    shape = RoundedCornerShape(30.dp)
                ) { Text(if (autoMode) "AUTO ON" else "AUTO OFF", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { activity.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                    shape = RoundedCornerShape(30.dp)
                ) { Text("WI-FI", fontWeight = FontWeight.Bold) }
                com.aztlan.antigravity.ui.components.CaptureButton(onMsg = { camMsg = it }, size = 48.dp)
                Button(
                    onClick = { camMsg = com.aztlan.antigravity.data.camera.DroneCamera.takePhoto(activity) },
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                    shape = RoundedCornerShape(30.dp)
                ) { Text("PHOTO", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { camMsg = com.aztlan.antigravity.data.camera.DroneCamera.toggleVideo(activity) },
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = if (camRec.recording) Amber else Cyan),
                    shape = RoundedCornerShape(30.dp)
                ) { Text(if (camRec.recording) "■ STOP" else "● REC", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        if (connected) { if (useKy) kyPilot.disconnect() else pilot.disconnect() }
                        else activity.lifecycleScope.launch { if (useKy) kyPilot.connect() else pilot.connect() }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (connected) Amber else Cyan,
                        contentColor = Navy
                    ),
                    shape = RoundedCornerShape(30.dp)
                ) { Text(if (connected) "DISCONNECT" else "CONNECT", fontWeight = FontWeight.ExtraBold) }
            }

            if (camMsg.isNotEmpty()) Text(camMsg, color = Amber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                statusText,
                color = Color(0xFFFF4E52), fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp)
            )
            Text(
                "MANUAL FLIGHT CONTROLS",
                color = Cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 5.dp, start = 4.dp)
            )

            // Sticks + flight buttons
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    VirtualJoystick { x, y ->
                        leftStick = Offset(x, y)
                        pushSticks()
                    }
                    Text(
                        "LEFT STICK\nUP/DOWN · YAW",
                        color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
                    )
                }

                Column(
                    Modifier.weight(1f).padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { if (useKy) kyPilot.takeoff() else activity.lifecycleScope.launch { pilot.takeoff() } },
                        enabled = connected && !flying,
                        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Navy),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.width(230.dp).height(64.dp)
                    ) { Text("↗ TAKE OFF", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold) }
                    Button(
                        onClick = { if (useKy) kyPilot.land() else activity.lifecycleScope.launch { pilot.land() } },
                        enabled = connected && (flying || !useKy),
                        colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.width(230.dp).height(64.dp)
                    ) { Text("⌄ LAND", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold) }
                    Button(
                        onClick = { if (useKy) kyPilot.emergency() else pilot.emergency() },
                        enabled = connected,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5A0E12), contentColor = Red),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.width(230.dp).height(52.dp)
                    ) { Text("■ EMERGENCY STOP", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
                    if (useKy && connected) {
                        com.aztlan.antigravity.ui.pilot.KyUfoVideo(
                            url = KyUfoPilotManager.rtspUrl(), reloadKey = videoKey,
                            network = kyPilot.wifiNetwork, tcp = videoTcp,
                            modifier = Modifier.width(230.dp).height(130.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = {
                                kyPilot.switchCamera(if (kyState.camera == 1) 2 else 1)
                                videoKey++
                            }, colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                                shape = RoundedCornerShape(12.dp)) { Text("CAM ${kyState.camera}", fontSize = 12.sp) }
                            Button(onClick = { videoTcp = !videoTcp; videoKey++ },
                                colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                                shape = RoundedCornerShape(12.dp)) { Text(if (videoTcp) "RTP·TCP" else "RTP·UDP", fontSize = 12.sp) }
                            Button(onClick = { kyPilot.calibrateGyro() },
                                colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Amber),
                                shape = RoundedCornerShape(12.dp)) { Text("CAL", fontSize = 12.sp) }
                        }
                        Text(
                            "${kyState.variant.name}${if (kyState.variantDetected) " (auto)" else " (default)"} · rx ${kyState.rxPackets}" +
                                if (kyState.resolutionId >= 0) " · id ${kyState.resolutionId}" else "",
                            color = Color(0xFF9BB2C8), fontSize = 12.sp
                        )
                    }
                    if (!useKy && state.lastReply.isNotEmpty()) {
                        Text("Tello: ${state.lastReply}", color = Color(0xFF9BB2C8), fontSize = 12.sp)
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    VirtualJoystick { x, y ->
                        rightStick = Offset(x, y)
                        pushSticks()
                    }
                    Text(
                        "RIGHT STICK\nFORWARD/BACK · LEFT/RIGHT",
                        color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
}

/** Convert a normalized stick axis (-1..1) to a Tello channel (-100..100) with a small deadzone. */
private fun axis(value: Float): Int {
    val dead = 0.08f
    val v = value.coerceIn(-1f, 1f)
    if (kotlin.math.abs(v) < dead) return 0
    return (v * 100).roundToInt().coerceIn(-100, 100)
}

/**
 * A spring-return virtual joystick. Reports normalized x/y in -1..1 while
 * dragged (up is negative y, matching screen coordinates); releasing it
 * snaps back to center and reports 0,0 — the drone hovers.
 */
@Composable
private fun VirtualJoystick(onChange: (x: Float, y: Float) -> Unit) {
    val sizeDp = 218.dp
    val knobDp = 84.dp
    val density = LocalDensity.current
    val radiusPx = with(density) { (sizeDp / 2 - knobDp / 2).toPx() }
    var knob by remember { mutableStateOf(Offset.Zero) }

    Box(
        Modifier.size(sizeDp)
            .background(Navy.copy(alpha = 0.55f), CircleShape)
            .border(2.dp, Cyan, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        knob = Offset.Zero
                        onChange(0f, 0f)
                    },
                    onDragCancel = {
                        knob = Offset.Zero
                        onChange(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val next = knob + dragAmount
                        val len = sqrt(next.x * next.x + next.y * next.y)
                        knob = if (len > radiusPx && len > 0f) next * (radiusPx / len) else next
                        onChange(knob.x / radiusPx, knob.y / radiusPx)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Crosshair
        Box(Modifier.width(2.dp).height(sizeDp - 26.dp).background(Cyan.copy(alpha = 0.25f)))
        Box(Modifier.height(2.dp).width(sizeDp - 26.dp).background(Cyan.copy(alpha = 0.25f)))
        Box(
            Modifier.offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                .size(knobDp)
                .background(Cyan.copy(alpha = 0.85f), CircleShape)
                .border(2.dp, NavyDeep, CircleShape)
        )
    }
}
