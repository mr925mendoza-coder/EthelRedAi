package com.aztlan.antigravity.ui.dashboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Toast
import android.view.Surface
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.aztlan.antigravity.data.brain.BrainPlug
import com.aztlan.antigravity.data.bridge.BridgeClient
import com.aztlan.antigravity.data.bridge.BridgePlace
import com.aztlan.antigravity.data.bridge.FlightBridgeServer
import com.aztlan.antigravity.data.bridge.PhonePlace
import com.aztlan.antigravity.data.bridge.StickPad
import com.aztlan.antigravity.data.camera.DroneCamera
import com.aztlan.antigravity.data.drone.DroneFamily
import com.aztlan.antigravity.data.brain.Brain
import com.aztlan.antigravity.data.gemini.GeminiIntentParser
import com.aztlan.antigravity.data.gemini.FlightAction
import com.aztlan.antigravity.data.mavlink.DroneTelemetryManager
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.aztlan.antigravity.data.tello.TelloPilotManager
import com.aztlan.antigravity.data.tello.TelloState
import com.aztlan.antigravity.ui.SupportedAiEngine
import androidx.compose.ui.viewinterop.AndroidView
import com.aztlan.antigravity.ui.map.SuperMapScreen
import com.aztlan.antigravity.ui.map.SuperMapViewRegistry
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val Navy = Color(0xFF06154C)
private val NavyDeep = Color(0xFF031033)
private val Cyan = Color(0xFFFF3B30)
private val Green = Color(0xFF28E85C)
private val Amber = Color(0xFFFFB83D)
private val Red = Color(0xFFFF4E52)

class MasterDashboardActivity : ComponentActivity() {
    private lateinit var telemetryManager: DroneTelemetryManager
    private lateinit var telloPilot: TelloPilotManager
    private var permissionRequestStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lastCrash = com.aztlan.antigravity.CrashCatcher.read(this)
        if (lastCrash != null) {
            setContent {
                CrashReportScreen(crashText = lastCrash, onRetry = {
                    com.aztlan.antigravity.CrashCatcher.clear(this)
                    recreate()
                })
            }
            return
        }
        telemetryManager = DroneTelemetryManager(this)
        telloPilot = com.aztlan.antigravity.data.DroneHub.tello
        // One-interface ruling: no floating LINK button anymore. Phone linking
        // lives in SETTINGS → LINK on the dashboard (SettingsPanel).
        setContent { EthelRedGcsScreen(telemetryManager, telloPilot, this@MasterDashboardActivity) }
        window.decorView.post { intent?.let { checkUsbIntent(it) } }
    }

    override fun onPostResume() {
        super.onPostResume()
        // Do not launch a system permission dialog while the activity is still
        // constructing Compose/MapLibre. This also keeps the crash-report
        // screen from requesting permissions when its managers are absent.
        if (!permissionRequestStarted && ::telemetryManager.isInitialized && !isFinishing && !isDestroyed) {
            permissionRequestStarted = true
            window.decorView.post { requestRuntimePermissions() }
        }
    }

    private fun requestRuntimePermissions() {
        val wanted = arrayOf(
            Manifest.permission.RECORD_AUDIO
        ).toMutableList().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) requestPermissions(wanted.toTypedArray(), 42)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkUsbIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        SuperMapViewRegistry.current?.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        SuperMapViewRegistry.current?.onLowMemory()
    }

    override fun onDestroy() {
        // A mission must never keep flying with nobody looking at the screen.
        com.aztlan.antigravity.data.mission.MissionExecutor.abort("Screen closed")
        com.aztlan.antigravity.data.DroneHub.disconnectAll()
        if (::telemetryManager.isInitialized) telemetryManager.shutdown()
        super.onDestroy()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val isGamepad = event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
            event.isFromSource(InputDevice.SOURCE_GAMEPAD)
        if (isGamepad && event.action == MotionEvent.ACTION_MOVE && ::telloPilot.isInitialized &&
            com.aztlan.antigravity.data.fleet.GamepadGate.sticksAllowed(com.aztlan.antigravity.data.fleet.FleetHub.manualSlot())) {
            // Pilot takeover: a clear stick push cancels any running mission.
            if (listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
                    .any { kotlin.math.abs(event.getAxisValue(it)) > 0.4f }) {
                // v1.4.18: same as the on-screen sticks: the agent lets go and the pilot flies, it does NOT land the drone.
                com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot took the sticks")
            }
            val leftYaw = (event.getAxisValue(MotionEvent.AXIS_X) * 100f).roundToInt()
            val leftThrottle = (-event.getAxisValue(MotionEvent.AXIS_Y) * 100f).roundToInt()
            val rightRoll = (event.getAxisValue(MotionEvent.AXIS_Z) * 100f).roundToInt()
            val rightPitch = (-event.getAxisValue(MotionEvent.AXIS_RZ) * 100f).roundToInt()
            // Fleet audit fix: the pad now flies whichever lane is live (WiFi UAV / KY UFO / Tello), like the on-screen sticks.
            gamepadDispatch(rightRoll, rightPitch, leftThrottle, leftYaw)
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    // ---- Fleet audit fix: gamepad is lane-aware (it used to drive the Tello manager only) ----
    private val gpSticks = IntArray(4)
    private var gpRefresh: kotlinx.coroutines.Job? = null

    private fun gpDead(v: Int): Int = if (kotlin.math.abs(v) < 8) 0 else v

    private fun gpApply() {
        val hub = com.aztlan.antigravity.data.DroneHub
        val lr = gpSticks[0]; val fb = gpSticks[1]; val ud = gpSticks[2]; val yw = gpSticks[3]
        when {
            hub.wifiUav.state.value.connected -> hub.wifiUav.setSticksHeld(lr, fb, ud, yw)
            hub.ky.state.value.connected -> hub.ky.setSticks(lr, fb, ud, yw)
            else -> telloPilot.setGamepadSticks(lr, fb, ud, yw)
        }
    }

    private fun gamepadDispatch(lr: Int, fb: Int, ud: Int, yw: Int) {
        gpSticks[0] = gpDead(lr); gpSticks[1] = gpDead(fb); gpSticks[2] = gpDead(ud); gpSticks[3] = gpDead(yw)
        gpApply()
        val active = gpSticks.any { it != 0 }
        // The WiFi UAV lane expires held sticks after 500 ms, and a pad only reports changes: keep refreshing a held stick.
        if (active && gpRefresh?.isActive != true) {
            gpRefresh = lifecycleScope.launch {
                while (true) {
                    delay(100)
                    if (gpSticks.any { it != 0 } &&
                        com.aztlan.antigravity.data.fleet.GamepadGate.sticksAllowed(com.aztlan.antigravity.data.fleet.FleetHub.manualSlot())) gpApply()
                    else break
                }
            }
        }
    }

    // Fleet 0.1.18: R1 on a game controller is the capture button too (tap = photo, hold = record).
    // Camera-only, never moves the drone, so it bypasses the flight-button gate and never aborts a mission.
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_R1 &&
            (event.isFromSource(InputDevice.SOURCE_GAMEPAD) || event.isFromSource(InputDevice.SOURCE_JOYSTICK))) {
            com.aztlan.antigravity.ui.components.CaptureHold.padUp(this) { m -> padCaptureMsg(m) }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun padCaptureMsg(m: String) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show() }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_R1 &&
            (event.isFromSource(InputDevice.SOURCE_GAMEPAD) || event.isFromSource(InputDevice.SOURCE_JOYSTICK))) {
            com.aztlan.antigravity.ui.components.CaptureHold.padDown(this) { m -> padCaptureMsg(m) }
            return true
        }
        if (!::telloPilot.isInitialized) return super.onKeyDown(keyCode, event)
        if (event.isFromSource(InputDevice.SOURCE_GAMEPAD) || event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            // Fleet 0.1.11: buttons act only while node 1 is in manual (emergency always works).
            if (!com.aztlan.antigravity.data.fleet.GamepadGate.keyAllowed(
                    keyCode == KeyEvent.KEYCODE_BUTTON_SELECT, com.aztlan.antigravity.data.fleet.FleetHub.manualSlot())) {
                return super.onKeyDown(keyCode, event)
            }
            com.aztlan.antigravity.data.mission.MissionExecutor.abort("Pilot pressed a controller button")
            val hub = com.aztlan.antigravity.data.DroneHub
            val wuLive = hub.wifiUav.state.value.connected
            val kyLive = hub.ky.state.value.connected
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_START -> { if (wuLive) hub.wifiUav.arm() else if (!kyLive) lifecycleScope.launch { telloPilot.arm() } }
                KeyEvent.KEYCODE_BUTTON_L2 -> { if (wuLive) hub.wifiUav.takeoff() else if (kyLive) hub.ky.takeoff() else lifecycleScope.launch { telloPilot.takeoff() } }
                KeyEvent.KEYCODE_BUTTON_L1 -> { if (wuLive) hub.wifiUav.land() else if (kyLive) hub.ky.land() else lifecycleScope.launch { telloPilot.land() } }
                KeyEvent.KEYCODE_BUTTON_SELECT -> { if (wuLive) hub.wifiUav.emergency() else if (kyLive) hub.ky.emergency() else telloPilot.emergency() }
                KeyEvent.KEYCODE_BUTTON_Y -> {
                    if (wuLive) hub.wifiUav.setSticks(0, 0, 0, 0)
                    else if (kyLive) hub.ky.setSticks(0, 0, 0, 0)
                    else telloPilot.hover()
                }
                else -> return super.onKeyDown(keyCode, event)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun checkUsbIntent(intent: Intent) {
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED == intent.action) {
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device != null) {
                val wifiReport = com.aztlan.antigravity.data.usbwifi.UsbWifiCompatibility.identify(device)
                if (wifiReport != null) {
                    Toast.makeText(this@MasterDashboardActivity, wifiReport.summary(), Toast.LENGTH_LONG).show()
                }
                // Fleet audit fix: the four Wi-Fi dongles are not MAVLink radios; never try to open them as serial telemetry.
                if (wifiReport == null) lifecycleScope.launch {
                    if (telemetryManager.connectUsbRadio()) Toast.makeText(
                        this@MasterDashboardActivity, "Telemetry link connected", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
}

@Composable
fun EthelRedGcsScreen(telemetryManager: DroneTelemetryManager, pilot: TelloPilotManager, activity: ComponentActivity) {
    // v45: the hosting activity hands ITSELF down as a parameter (see the
    // setContent call in onCreate) -- this screen genuinely needs the
    // ComponentActivity (runOnUiThread, ManualControlOverlay's parameter),
    // but it no longer fishes it out of LocalContext with a cast. Same
    // family as the VisionSenses Settings crash: context casts are crashes
    // waiting for a second home.
    val context = LocalContext.current
    val droneState by telemetryManager.droneState.collectAsState()
    var chatLog by remember { mutableStateOf("EthelRed online. Awaiting mission command.") }
    var command by remember { mutableStateOf("") }
    var speakEnabled by remember { mutableStateOf(true) }
    // Fleet 0.1.20: hands-free voice in AI mode. The mic listens on its own and pauses while she talks.
    var handsFree by remember { mutableStateOf(true) }
    var micErrors by remember { mutableStateOf(0) }
    var ttsSpeaking by remember { mutableStateOf(false) }
    // v1.4.20: Follow Me is real now. Its state lives in FollowMe; the rail button reads it.
    val followState by com.aztlan.antigravity.data.follow.FollowMe.state.collectAsState()
    val followEnabled = followState.phase != com.aztlan.antigravity.data.follow.FollowPhase.IDLE
    LaunchedEffect(Unit) { com.aztlan.antigravity.data.follow.FollowMe.events.collect { chatLog = "Follow Me: $it" } }
    // v40: the brain mode readout + the crash guard's launch note, once.
    LaunchedEffect(Unit) {
        val mode = com.aztlan.antigravity.data.brain.BrainRoute.currentMode(context)
        chatLog += if (mode == com.aztlan.antigravity.data.brain.ElmMode.EGM)
            "\nBrain: EGM — Gemini 3.5 Flash Lite (switch in SETTINGS → AGENT)."
        else
            "\nBrain: ELM — my local brains on this phone (switch in SETTINGS → AGENT)."
        com.aztlan.antigravity.data.brain.ElmRuntime.consumeLaunchNote()?.let { note ->
            chatLog += "\nEthelRed: $note"
        }
    }
    var showSettings by remember { mutableStateOf(false) }
    // Fleet 0.1.14: keep the phone-camera / screen eyes flowing into the look path.
    LaunchedEffect(Unit) { com.aztlan.antigravity.data.vision.PilotEyes.start(activity.lifecycleScope) }
    // Fleet 0.1.24: the Local Vision Agent needs an app context for its on-device detector.
    LaunchedEffect(Unit) { com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.attach(activity) }
    var showLayers by remember { mutableStateOf(false) }
    var cameraMain by remember { mutableStateOf(true) }
    // v1.4.22: ROUTE DISC replaces the map branch while it is open.
    var routeDiscOpen by remember { mutableStateOf(false) }
    // v1.4.25: the AI / MANUAL panel is its own layer over CAMERA or MAP. This only folds it away (LAND + EMERGENCY stay).
    var controlsHidden by remember { mutableStateOf(false) }
    // v1.4.25: ROUTES is the planner: no controller panel over it (only the small LAND / EMERGENCY strip). MAP gets the panel.
    val routesScreen = !cameraMain && routeDiscOpen
    val panelHidden = controlsHidden || routesScreen
    // v1.4.22: where the top bar ends, so the map's own panels start below it instead of underneath it.
    var hudTopPx by remember { mutableStateOf(0f) }
    val hudDensity = LocalDensity.current
    var controlMode by remember { mutableStateOf("AI") }
    var pendingAiAction by remember { mutableStateOf<com.aztlan.antigravity.data.gemini.FlightAction?>(null) }
    // Her own takeoff/arm runs after a short spoken countdown that any STOP / button press cancels.
    var aiCountdown by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingMission by remember { mutableStateOf<com.aztlan.antigravity.data.mission.MissionPlan?>(null) }
    val missionProgress by com.aztlan.antigravity.data.mission.MissionExecutor.progress.collectAsState()
    LaunchedEffect(missionProgress) {
        if (missionProgress.state != com.aztlan.antigravity.data.mission.MissionState.IDLE) {
            chatLog = "MISSION: ${missionProgress.message}"
        }
    }
    // v1.4.19: camera results that arrive later (recording saved, recording ended by itself) show in the status line.
    LaunchedEffect(Unit) { DroneCamera.events.collect { chatLog = it } }
    val camRecNow by DroneCamera.rec.collectAsState()
    val camBenchNow by DroneCamera.tiltBench.collectAsState()
    val pilotState by pilot.state.collectAsState()
    val kyNow by com.aztlan.antigravity.data.DroneHub.ky.state.collectAsState()
    val wuNow by com.aztlan.antigravity.data.DroneHub.wifiUav.state.collectAsState()
    val airborneNow = pilotState.inAir || kyNow.flying || wuNow.flying
    val linkNow = pilotState.connected || kyNow.connected || wuNow.connected
    // Fleet 0.1.10: four node slots. Only slot 1 has a real radio today (the phone's Wi-Fi link to the connected drone).
    val fleetNodes = remember {
        com.aztlan.antigravity.data.fleet.FleetNodes(radios = 1) { slot ->
            // makeSafe: stop being flown by hand = sticks to zero (not a landing). Never under a running agent mission.
            if (slot == 0 && !com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                pilot.setSticks(0, 0, 0, 0)
                com.aztlan.antigravity.data.DroneHub.ky.setSticks(0, 0, 0, 0)
                com.aztlan.antigravity.data.DroneHub.wifiUav.setSticks(0, 0, 0, 0)
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(fleetNodes) {
        com.aztlan.antigravity.data.fleet.FleetHub.nodes = fleetNodes
        onDispose { if (com.aztlan.antigravity.data.fleet.FleetHub.nodes === fleetNodes) com.aztlan.antigravity.data.fleet.FleetHub.nodes = null }
    }
    val fleetNodeList by fleetNodes.nodes.collectAsState()
    // Fleet 0.1.19: SOLO PILOT / FLEET switch (remembered). Solo hides the node tabs; the one drone flies on whichever lane is connected.
    LaunchedEffect(Unit) { com.aztlan.antigravity.data.fleet.FleetMode.load(context) }
    // Third controller layer: this phone's place in the bridge chain (PHONE A / PHONE B), remembered.
    LaunchedEffect(Unit) { com.aztlan.antigravity.data.bridge.BridgePlace.load(context) }
    // v42 WIRING FIX (mode landing after link — Mar's law, missing
    // in v39–v41): when the two phones link, the phone WITH the API
    // key lands in AI CONTROL and the phone WITHOUT it lands in
    // manual CONTROLLER. The landing happens ONCE, on the link's
    // rising edge (either direction: linked out as commander, or a
    // commander linked to this phone's ear); after it lands, the
    // pilot's own mode switches stand until the next link. AI
    // MANUAL is never a landing target — it is entered by its rail
    // button, where the PHONE A / PHONE B place is set.
    LaunchedEffect(Unit) {
        var wasLinked = false
        while (true) {
            val linkedNow = com.aztlan.antigravity.data.bridge.BridgeClient.connected ||
                com.aztlan.antigravity.data.bridge.FlightBridgeServer.state.value.linked
            if (com.aztlan.antigravity.data.bridge.ModeLanding.shouldLand(wasLinked, linkedNow)) {
                val hasKey = !com.aztlan.antigravity.data.security.AiPreferenceRepository(context)
                    .getActiveApiKey().isNullOrBlank()
                com.aztlan.antigravity.data.bridge.ModeLanding.landingMode(linkedNow, hasKey)?.let { landed ->
                    controlMode = landed
                    // v43: the handoff moves WITH the landing (the
                    // gamepad gate reads FleetNodes, not the mode
                    // word) — a MANUAL landing grants the manual
                    // handoff, an AI landing releases it. Without
                    // this, a phone whose drone link was already
                    // LIVE when the phones linked showed MANUAL
                    // with a dead gamepad, and a key phone kept a
                    // stale live pad under AI CONTROL.
                    when (com.aztlan.antigravity.data.bridge.ModeLanding.handoffFor(landed)) {
                        com.aztlan.antigravity.data.bridge.ModeLanding.Handoff.GRANT_MANUAL ->
                            fleetNodes.requestManual(0)
                        com.aztlan.antigravity.data.bridge.ModeLanding.Handoff.RELEASE_MANUAL ->
                            fleetNodes.releaseManual(0)
                        else -> Unit
                    }
                }
            }
            wasLinked = linkedNow
            delay(500)
        }
    }
    val flightMode by com.aztlan.antigravity.data.fleet.FleetMode.mode.collectAsState()
    val setFlightMode: (com.aztlan.antigravity.data.fleet.FlightMode) -> Unit = { m ->
        com.aztlan.antigravity.data.fleet.FleetMode.set(context, m)
        if (m == com.aztlan.antigravity.data.fleet.FlightMode.SOLO) {
            for (s in 1 until com.aztlan.antigravity.data.fleet.FleetNodes.SLOTS) fleetNodes.releaseManual(s)
            chatLog = "SOLO PILOT: one drone, on whichever lane is connected."
        } else {
            chatLog = "FLEET: four node tabs. Only node 1 has a radio today; the others say NO RADIO."
        }
    }
    LaunchedEffect(linkNow) {
        val prev = fleetNodes.nodes.value[0].link
        fleetNodes.setLink(
            0,
            if (linkNow) com.aztlan.antigravity.data.fleet.NodeLink.LIVE
            else if (prev == com.aztlan.antigravity.data.fleet.NodeLink.LIVE) com.aztlan.antigravity.data.fleet.NodeLink.LOST
            else com.aztlan.antigravity.data.fleet.NodeLink.DISCONNECTED
        )
        // Fleet audit fix: the pilot tapped CONTROLLER before the drone was connected, so the handoff was refused (node not LIVE)
        // and the physical pad stayed blocked even after CONNECT. First connection while MANUAL is showing grants it.
        // A link that dropped and came back (prev == LOST) is NOT resumed by itself: the pilot selects the node again.
        if (linkNow && prev == com.aztlan.antigravity.data.fleet.NodeLink.DISCONNECTED && controlMode == "MANUAL") {
            fleetNodes.requestManual(0)
        }
    }
    val preferences = remember { AiPreferenceRepository(context) }
    var selectedEngine by remember { mutableStateOf(preferences.getSelectedEngine()) }
    LaunchedEffect(selectedEngine) {
        BrainPlug.active = Brain.GEMINI
        BrainPlug.configure { preferences.getApiKey(selectedEngine) }
    }
    val tts = remember {
        var engine: TextToSpeech? = null
        val resumeMicWhenQuiet = {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (engine?.isSpeaking != true) com.aztlan.antigravity.agentvision.app.VoiceListeningService.resumeAfterSpeech(context)
            }, 700)
        }
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.US
                engine?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        com.aztlan.antigravity.agentvision.app.VoiceListeningService.pauseForSpeech(context)
                        activity.runOnUiThread { ttsSpeaking = true }
                    }
                    override fun onDone(utteranceId: String?) {
                        resumeMicWhenQuiet()
                        activity.runOnUiThread { ttsSpeaking = false }
                    }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        resumeMicWhenQuiet()
                        if (!interrupted) activity.runOnUiThread { ttsSpeaking = false }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        resumeMicWhenQuiet()
                        activity.runOnUiThread { ttsSpeaking = false }
                    }
                })
            }
        }
        engine
    }
    DisposableEffect(Unit) { onDispose { tts.stop(); tts.shutdown() } }
    // Fleet 0.1.20: speak a short result (arm / takeoff outcome) in AI mode.
    fun say(text: String) { if (speakEnabled) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ethelred-act") }
    // Reading a page aloud: the engine refuses very long text, so speak it in sentence-sized chunks, queued in order.
    fun speakLong(text: String) {
        if (!speakEnabled) return
        var rest = text.trim()
        var n = 0
        while (rest.isNotEmpty()) {
            val cut = if (rest.length <= 3000) rest.length else rest.lastIndexOf(". ", 3000).let { if (it < 500) 3000 else it + 1 }
            val piece = rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
            if (piece.isNotEmpty()) tts.speak(piece, if (n == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "ethelred-reply-${n++}")
        }
    }
    // v1.4.16: every button press writes exactly what was sent, with a time, so a surprise can be traced.
    fun sent(label: String) {
        aiCountdown?.cancel(); aiCountdown = null
        chatLog = "SENT " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " · " + label
    }
    fun sendCommand(text: String) {
        if (text.isBlank()) return
        chatLog = "You: $text"
        command = ""
        if (aiCountdown?.isActive == true &&
            Regex("""\b(stop|cancel|wait|abort|no|hold on|don'?t|negative)\b""").containsMatchIn(text.lowercase())) {
            aiCountdown?.cancel(); aiCountdown = null
            chatLog = "EthelRed: Cancelled. Nothing was sent."
            say("Cancelled.")
            return
        }
        // Mission proposals (from the AI Corp flight department) never go to the chat model.
        if (com.aztlan.antigravity.data.mission.MissionParser.looksLikeMission(text)) {
            if (com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                chatLog = "A mission is running. Tap ABORT MISSION before sending another."
                return
            }
            val profile = com.aztlan.antigravity.data.mission.MissionExecutor.liveProfile()
            if (profile == null) {
                chatLog = "Mission not queued: no vehicle link. Open MANUAL and tap CONNECT first."
                return
            }
            when (val r = com.aztlan.antigravity.data.mission.MissionParser.parse(text, profile)) {
                is com.aztlan.antigravity.data.mission.MissionParseResult.Accepted -> {
                    pendingAiAction = null
                    if (com.aztlan.antigravity.data.mission.MissionExecutor.liveFlying()) {
                        // Already airborne: the AI flies it now. No permission lag in the air. ABORT / LAND / EMERGENCY stay live.
                        pendingMission = null
                        val key = preferences.getApiKey(SupportedAiEngine.GEMINI_FLASH_LITE)
                            ?: com.aztlan.ethelredai.fleet.BuildConfig.GEMINI_API_KEY
                        val err = com.aztlan.antigravity.data.mission.MissionExecutor.start(r.plan) {
                            com.aztlan.antigravity.data.mission.MissionLook.lookOnce()
                        }
                        chatLog = if (err == null) "MISSION started (airborne, no confirm needed). ABORT stops it." else "Mission not started: $err"
                    } else {
                        pendingMission = r.plan
                        chatLog = "MISSION queued. Review it, then tap CONFIRM (it will unlock and take off)."
                    }
                }
                is com.aztlan.antigravity.data.mission.MissionParseResult.Rejected -> {
                    pendingMission = null
                    chatLog = "Mission rejected: " + r.reasons.joinToString(" ")
                }
            }
            return
        }
        // v40: brain housekeeping words — deterministic, answered locally
        // in BOTH modes, never routed to a brain. "brain status" reports
        // the ELM/EGM state (BrainStatusReport); "reset brain" re-enables
        // the local brains after a crash-guard latch (BrainGuard).
        val brainWord = text.trim().lowercase().trimEnd('.', '!', '?')
        if (brainWord == "brain status" || brainWord == "brain state") {
            val status = com.aztlan.antigravity.data.brain.BrainRoute.brainStatus(context)
            chatLog = "EthelRed: $status"
            say(
                "Brain status. " + if (com.aztlan.antigravity.data.brain.BrainRoute.currentMode(context) ==
                    com.aztlan.antigravity.data.brain.ElmMode.EGM
                ) "EGM selected." else "ELM selected."
            )
            return
        }
        if (brainWord == "reset brain") {
            val reply = com.aztlan.antigravity.data.brain.BrainRoute.resetBrain(context)
            chatLog = "EthelRed: $reply"
            say(reply)
            return
        }
        // v41: the Shadow's words — deterministic, answered by the
        // shadow doll (her Tepeu body in its own process), never by
        // a brain. The calls block on the doll's reply, so they run
        // off this thread; the answer lands in the chat log when it
        // comes back, the same way a brain reply does.
        if (brainWord == "shadow status" || brainWord == "doll status" || brainWord == "dolls") {
            val dollsLine = com.aztlan.antigravity.data.dolls.Dolls.statusLine(context)
            chatLog = "EthelRed: $dollsLine Asking the Shadow for her library…"
            Thread {
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SHADOW_STATUS
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SHADOW_STATUS, request
                )
                chatLog = "EthelRed: " + (reply?.joined()
                    ?: "The Shadow doll is down — its keeper is resurrecting it. $dollsLine")
            }.start()
            return
        }
        if (brainWord == "environment" || brainWord == "shadow environment" ||
            brainWord == "build environment" || brainWord == "check the bubbles" ||
            brainWord == "bubbles"
        ) {
            chatLog = "EthelRed: Asking the Shadow to build her environment from the twin…"
            Thread {
                val snapshot = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                snapshot.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_TWIN_SNAPSHOT
                snapshot.snapshot = com.aztlan.antigravity.data.dolls.TwinSnapshotFactory.current()
                com.aztlan.antigravity.data.dolls.Dolls.sendShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_TWIN_SNAPSHOT, snapshot
                )
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_ENV_REPORT
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_ENV_REPORT, request
                )
                val text = reply?.joined()
                    ?: "The Shadow doll is down — its keeper is resurrecting it. The twin's own warnings still stand."
                chatLog = "EthelRed: $text"
                say(text.lineSequence().firstOrNull() ?: text)
            }.start()
            return
        }
        if (brainWord == "save to library") {
            // Mar's greenlight press, in her voice-first interface:
            // the Shadow's curation decides whether the last
            // greenlit build earns the library, and says why.
            chatLog = "EthelRed: Offering the last build to the Shadow's library…"
            Thread {
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SAVE_LIBRARY
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SAVE_LIBRARY, request
                )
                val text = reply?.joined()
                    ?: "The Shadow doll is down — its keeper is resurrecting it. Nothing was offered."
                chatLog = "EthelRed: $text"
                say(text.lineSequence().firstOrNull() ?: text)
            }.start()
            return
        }
        // v44 THE WORK VAN: "how did teach do this" — the local
        // side reads the recipe book (the deterministic door; the
        // recipes also stand in the Shadow's own words). An
        // optional topic after the phrase narrows the lookup.
        if (brainWord == "how did teach do this" || brainWord.startsWith("how did teach do ")) {
            val query = brainWord.removePrefix("how did teach do this")
                .removePrefix("how did teach do").trim()
            chatLog = "EthelRed: Asking the Shadow for the van's logbook…"
            Thread {
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_RECIPES
                request.word = query
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_RECIPES, request
                )
                val text = reply?.joined()
                    ?: "The Shadow doll is down — its keeper is resurrecting it. The logbook waits with her."
                chatLog = "EthelRed: $text"
                say(text.lineSequence().firstOrNull() ?: text)
            }.start()
            return
        }
        if (brainWord == "shadow self check" || brainWord == "shadow check") {
            chatLog = "EthelRed: The Shadow is checking her own books…"
            Thread {
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SELF_CHECK
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SELF_CHECK, request
                )
                chatLog = "EthelRed: " + (reply?.joined()
                    ?: "The Shadow doll is down — its keeper is resurrecting it.")
            }.start()
            return
        }
        // v42: "shadow build <shape>" is a deterministic door too —
        // in v41 it fired only when the ELM dispatcher chose to
        // propose it (and never in EGM). The door names the act;
        // the Shadow's own gate still disposes it, through the same
        // MSG_SHADOW_TOOL channel a brain proposal uses.
        val shadowBuild = com.aztlan.antigravity.data.shadow.ShadowBuildDoor.parse(brainWord)
        if (shadowBuild != null) {
            chatLog = "EthelRed: Asking the Shadow to build a ${shadowBuild.name}…"
            Thread {
                val snapshot = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                snapshot.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_TWIN_SNAPSHOT
                snapshot.snapshot = com.aztlan.antigravity.data.dolls.TwinSnapshotFactory.current()
                com.aztlan.antigravity.data.dolls.Dolls.sendShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_TWIN_SNAPSHOT, snapshot
                )
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SHADOW_TOOL
                request.toolName = "shadow_build_shape"
                request.argsJson = com.aztlan.antigravity.data.shadow.ShadowBuildDoor.argsJson(shadowBuild)
                request.pilotText = text
                // v43: the deterministic door names the act, but the
                // build still settles by the provenance law — the
                // toggle's current brain is recorded as its
                // generator (the door fires inside that brain's
                // mode, in either mode, exactly as a proposal would).
                request.brainMode = com.aztlan.antigravity.data.brain.BrainRoute
                    .currentMode(context).name
                // v46: the drawer's key rides along (main owns the
                // drawer) so a Teach lookup off the back of this
                // build carries it — the Shadow keeps no copy.
                request.geminiKey = preferences.getActiveApiKey() ?: ""
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                    com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SHADOW_TOOL, request
                )
                val replyText = reply?.joined()
                    ?: "The Shadow doll is down — its keeper is resurrecting it. Nothing was built."
                chatLog = "EthelRed: $replyText"
                say(replyText.lineSequence().firstOrNull() ?: replyText)
            }.start()
            return
        }
        val ky = com.aztlan.antigravity.data.DroneHub.ky.state.value
        val wu = com.aztlan.antigravity.data.DroneHub.wifiUav.state.value
        val ps = pilot.state.value
        val mavUp = telemetryManager.droneState.value.isConnected
        val linkUp = ps.connected || ky.connected || wu.connected || mavUp
        val vehicle = if (!ps.connected && !ky.connected && !wu.connected && mavUp)
            "MAVLink link LIVE, altitude ${droneState.altitudeMeters}m, mode ${droneState.flightMode}"
        else com.aztlan.antigravity.data.drone.ActiveDrone.vehicleLine()
        // The pilot's own words decide flight actions; the model's prose never does.
        val intent = GeminiIntentParser.parseUserCommand(text)
        // Airborne: LAND / RTL go out immediately, no CONFIRM. Negated or hedged wording ("don't land", "wait") is NOT treated
        // as a command; it falls back to the normal queued CONFIRM.
        val airborne = ps.inAir || ky.flying || wu.flying
        val hedged = Regex("""\b(don'?t|do not|never|not|no|cancel|abort|wait|without|why|should|can you)\b""").containsMatchIn(text.lowercase())
        // v1.4.18 (Tello): "hover" / "hold position" stops and holds right now; "take a photo" saves a still. Both are safe, so no CONFIRM.
        if (ps.connected && ps.inAir && !hedged &&
            Regex("""\b(hover|hold position|stay put|freeze)\b""").containsMatchIn(text.lowercase())) {
            pendingAiAction = null
            if (com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot said hover")
                com.aztlan.antigravity.data.nav.TwinPilot.release("Pilot said hover")
            }
            pilot.hover()
            chatLog = "HOVER sent: the Tello stops and holds position."
            return
        }
        // v1.4.20: "follow me" / "stop following". Starting only ARMS it: the pilot still taps the person on the picture.
        val followReply = com.aztlan.antigravity.data.follow.FollowMe.handleCommand(text)
        if (followReply != null) {
            if (com.aztlan.antigravity.data.follow.FollowMe.isActive()) cameraMain = true
            chatLog = "EthelRed: $followReply"
            if (speakEnabled) tts.speak(followReply, TextToSpeech.QUEUE_FLUSH, null, "ethelred-follow")
            return
        }
        // v1.4.19: camera actions (photo, start/stop recording, camera angle) run at once for either drone. They never move the drone.
        val camReply = DroneCamera.handleCommand(text, context)
        if (camReply != null) {
            chatLog = "EthelRed: $camReply"
            if (speakEnabled) tts.speak(camReply, TextToSpeech.QUEUE_FLUSH, null, "ethelred-cam")
            return
        }
        // "Set the start here" / "reset the pin": restart the dead-reckoned pin at the phone's GPS.
        if (!hedged && Regex("""\b(set|mark|reset|restart) (the |my )?(start|pin|twin)( here| point)?\b""").containsMatchIn(text.lowercase())) {
            val r = com.aztlan.antigravity.data.nav.DroneTwin.restart()
            chatLog = "EthelRed: $r"
            say(r)
            return
        }
        // Fleet 0.1.28 wiring: "hold the pin" / "return on the pin" / "calibrate the twin at N metres":
        // fly FROM the shadow twin. TwinPilot's own gates decide — a refusal comes back as words.
        val pinReply = com.aztlan.antigravity.data.nav.TwinPilot.handleCommand(text)
        if (pinReply != null) {
            chatLog = "EthelRed: $pinReply"
            say(pinReply)
            return
        }
        // CALIBRATE: she presses it herself. "vision / camera / tracking" = the AI-layer calibration; otherwise the gyro (never in the air).
        if (!hedged && Regex("""\b(re-?calibrate|calibrate)\b""").containsMatchIn(text.lowercase())) {
            val visionCal = Regex("""\b(vision|camera|feed|eyes?|tracking|follow)\b""").containsMatchIn(text.lowercase())
            if (visionCal) {
                activity.lifecycleScope.launch {
                    val (lines, ratio) = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.calibrate()
                    if (ratio != null) com.aztlan.antigravity.data.follow.FollowMe.setTargetRatio(ratio)
                    chatLog = "EthelRed: " + lines.joinToString(" ")
                    say(lines.lastOrNull() ?: "")
                }
            } else if (airborne) {
                chatLog = "EthelRed: I will not calibrate the gyro in the air. Land first."
                say("I will not calibrate the gyro in the air. Land first.")
            } else {
                val r = com.aztlan.antigravity.data.drone.ActiveDrone.calibrateGyro()
                chatLog = "EthelRed: $r"
                say(r)
            }
            return
        }
        // EMERGENCY: she hits the red button herself, at once (same path as the on-screen button: the agent lets go first).
        if (intent == FlightAction.EMERGENCY && linkUp && !hedged) {
            pendingAiAction = null
            aiCountdown?.cancel(); aiCountdown = null
            com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot said EMERGENCY")
            com.aztlan.antigravity.data.nav.TwinPilot.release("Pilot said EMERGENCY")
            activity.lifecycleScope.launch {
                val result = GeminiIntentParser.executeConfirmedAction(FlightAction.EMERGENCY, telemetryManager, pilot,
                    com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                chatLog = "EMERGENCY (by EthelRed): $result"
                say("Emergency stop.")
            }
            return
        }
        // ARM / TAKEOFF: she presses it herself after a short countdown (1 s arm, 3 s takeoff). Any STOP or button press cancels it.
        // Hedged wording ("can you take off?", "don't") is not a command and still falls back to the queued CONFIRM below.
        if ((intent == FlightAction.TAKEOFF || intent == FlightAction.ARM) && linkUp && !hedged) {
            pendingAiAction = null
            aiCountdown?.cancel()
            val act: FlightAction = intent ?: return
            val secs = if (act == FlightAction.TAKEOFF) 3 else 1
            aiCountdown = activity.lifecycleScope.launch {
                say(if (act == FlightAction.TAKEOFF) "Taking off in three." else "Arming in one.")
                for (n in secs downTo 1) {
                    chatLog = "EthelRed: ${act.name} in $n… say STOP, or tap LAND / EMERGENCY, to cancel."
                    kotlinx.coroutines.delay(1000)
                }
                val result = GeminiIntentParser.executeConfirmedAction(act, telemetryManager, pilot,
                    com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                chatLog = "EthelRed: ${act.name}: $result"
                say(result)
                aiCountdown = null
            }
            return
        }
        // Hands on the phone itself (needs the "Let her tap and type" switch in SETTINGS → AI VISION). Flight words never reach here.
        if (intent == null && !hedged && com.aztlan.antigravity.agentvision.app.AgentRuntime.actionsEnabled.value) {
            val t = text.trim()
            val low = t.lowercase()
            val svc = com.aztlan.antigravity.agentvision.interaction.AgentAccessibilityService.instance
            val reply: String? = when {
                Regex("""^(go )?back$|^press back$""").matches(low) -> if (svc?.back() == true) "Back." else "I could not press back."
                Regex("""^(go )?home$|^go to (the )?home screen$""").matches(low) -> if (svc?.home() == true) "Home." else "I could not go home."
                Regex("""^(tap|click|press|touch) (on )?(the )?.+""").matches(low) -> {
                    val label = t.replace(Regex("""^(tap|click|press|touch) (on )?(the )?""", RegexOption.IGNORE_CASE), "").trim()
                    if (svc?.clickText(label) == true) "Tapped $label." else "I could not find a button called $label on the screen."
                }
                Regex("""^type .+""").matches(low) -> {
                    val body = t.substring(5).trim()
                    if (svc?.typeText(body) == true) "Typed it." else "There is no text box in focus to type into."
                }
                else -> null
            }
            if (reply != null) {
                chatLog = "EthelRed: ${if (svc == null) "Screen control is not connected. Turn it on in Android Accessibility settings." else reply}"
                say(reply)
                return
            }
        }
        if (intent != null && linkUp && airborne && !hedged && (intent == FlightAction.LAND || intent == FlightAction.RTL)) {
            pendingAiAction = null
            activity.lifecycleScope.launch {
                val result = GeminiIntentParser.executeConfirmedAction(intent, telemetryManager, pilot,
                    com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                chatLog = "${intent.name.replace('_', ' ')} (no confirm in the air): $result"
            }
            return
        }
        pendingAiAction = if (linkUp) intent else null
        val intentNote = when {
            intent == null -> ""
            !linkUp -> "\n⚠ ${intent.name} not queued: no vehicle link. Open MANUAL, ${com.aztlan.antigravity.data.drone.ActiveDrone.connectHint(com.aztlan.antigravity.data.drone.DroneFamily.NONE)}."
            else -> "\n⚠ ${intent.name.replace('_', ' ')} queued. Tap CONFIRM to send."
        }
        val family = com.aztlan.antigravity.data.drone.ActiveDrone.family()
        // Read-only screen context (accessibility text), only when the pilot asks about the screen.
        val screenNote = if (com.aztlan.antigravity.data.vision.VisionFrameSource.wantsScreen(text))
            com.aztlan.antigravity.data.brain.EthelRedBus.screenContext()?.let { "Text currently on the pilot's phone screen (read-only context):\n${it.take(3000)}\n" } ?: ""
        else ""
        val prompt = "You are EthelRed, the onboard AI agent of ETHELREDAI. Vehicle state: $vehicle. " +
            com.aztlan.antigravity.data.drone.ActiveDrone.card(family) + " " +
            "Rules: " + com.aztlan.antigravity.data.drone.ActiveDrone.flightRules(family) + " " +
            com.aztlan.antigravity.data.drone.ActiveDrone.extra(family, text) +
            DroneCamera.promptCard(family) +
            com.aztlan.antigravity.data.fleet.FleetMode.promptLine() +
            "Never claim you are locked out or unable to take off. If the vehicle link is down, tell the pilot to open MANUAL and " +
            com.aztlan.antigravity.data.drone.ActiveDrone.connectHint(family) + ". " +
            screenNote + (if (com.aztlan.antigravity.data.vision.VisionFrameSource.wantsRead(text))
                "The pilot wants you to READ what is on the picture or screen out loud: read it completely and faithfully, in order, with no markdown. Pilot command: $text"
            else "Reply in one or two short sentences. Pilot command: $text")
        if (intentNote.isNotEmpty()) chatLog = "You: $text$intentNote"
        val deliver = { response: String ->
            activity.runOnUiThread {
                chatLog = "EthelRed: $response$intentNote"
                speakLong(response)
            }
        }
        // SuperViz-style look: only when the pilot asks, one small still, Gemini 3.5 Flash Lite only.
        val visionKey = preferences.getApiKey(SupportedAiEngine.GEMINI_FLASH_LITE)
            ?: com.aztlan.ethelredai.fleet.BuildConfig.GEMINI_API_KEY.trim()
        if (com.aztlan.antigravity.data.vision.VisionFrameSource.wantsVision(text) || com.aztlan.antigravity.data.vision.VisionFrameSource.wantsScreen(text)) {
            val vs = com.aztlan.antigravity.data.vision.VisionFrameSource
            // Fleet 0.1.14: pick the eye the pilot means — phone camera, screen, or the active pilot's drone camera.
            val eye = when {
                vs.wantsScreen(text) -> "screen"
                vs.wantsPhone(text) -> "phone"
                else -> "drone"
            }
            val jpeg = if (vs.budgetLeft() > 0) when (eye) {
                "screen" -> vs.latestScreenJpeg(vs.wantsRead(text))
                "phone" -> vs.latestPhoneJpeg()
                else -> vs.latestJpeg()
            } else null
            when {
                visionKey.isBlank() ->
                    chatLog = "EthelRed: I can still fly and talk locally, but looking goes through Gemini and no key is saved yet. Open SETTINGS → AGENT and paste your Gemini 3.5 Flash Lite key, then ask again.$intentNote"
                !vs.wantsPhone(text) && !vs.wantsScreen(text) && (!linkUp || (!ps.connected && !wu.connected)) ->
                    chatLog = "EthelRed: I can look through the Tello or LH-X camera once it is connected.$intentNote"
                vs.budgetLeft() <= 0 ->
                    chatLog = "EthelRed: Vision limit for this session reached (${vs.MAX_CALLS_PER_SESSION} looks).$intentNote"
                jpeg == null -> when (eye) {
                    "screen" -> if (screenNote.isNotBlank()) BrainPlug.sendMasterCommand(prompt, deliver)
                        else chatLog = "EthelRed: My screen eye is off. Open SETTINGS → AI VISION and start the screen share or the screen text, then ask again.$intentNote"
                    "phone" -> chatLog = "EthelRed: My phone camera eye is off. Open SETTINGS → AI VISION and start the camera, then ask again.$intentNote"
                    else -> chatLog = "EthelRed: No camera picture yet. Switch to the camera view and wait for video.$intentNote"
                }
                else -> {
                    vs.noteCall()
                    chatLog = "You: $text\n(looking… ${vs.callsUsed}/${vs.MAX_CALLS_PER_SESSION})"
                    val eyeName = when (eye) {
                        "screen" -> "the phone's screen"
                        "phone" -> "the phone's own camera"
                        else -> "the drone's camera"
                    }
                    // v44 THE WORK VAN: the look's Gemini call runs
                    // inside the :brain doll (the EGM vision pass),
                    // escorted like every other Gemini call — in v43
                    // this line called GeminiCoreClient directly.
                    // The budget, the eye choice and the key check
                    // above are unchanged and still live here.
                    val wantsRead = vs.wantsRead(text)
                    Thread {
                        val request = com.aztlan.antigravity.data.dolls.DollPayloads.ElmRequest()
                        request.phase = com.aztlan.antigravity.data.brain.BrainGeneration.PHASE_EGM_VISION
                        request.command = prompt
                        request.talkPrompt = eyeName
                        request.imageBase64 = java.util.Base64.getEncoder().encodeToString(jpeg)
                        request.visionDetailed = wantsRead
                        // v46: the drawer's key rides the request
                        // (main owns the drawer; the doll never
                        // opens it).
                        request.geminiKey = preferences.getActiveApiKey() ?: ""
                        val reply = try {
                            com.aztlan.antigravity.data.dolls.Dolls.awaitBrainGeneration(request)
                        } catch (_: Throwable) {
                            null
                        }
                        val raw = reply?.let {
                            com.aztlan.antigravity.data.brain.BrainGeneration.fromPayload(it)
                        }
                        deliver(
                            when {
                                raw == null ->
                                    "The brain doll is down — its keeper is resurrecting it. Ask me to look again in a moment."
                                raw.guardDisabled ->
                                    "Her brains are off after a brain death — say 'reset brain' to re-enable them."
                                !raw.talkerText.isNullOrBlank() -> raw.talkerText
                                else ->
                                    "EGM is unavailable: " + (raw.unavailableReason ?: "Gemini did not answer")
                            }
                        )
                    }.apply { isDaemon = true; name = "dashboard-vision-look" }.start()
                }
            }
            return
        }
        // v40: the ELM/EGM route. EGM reaches BrainPlug exactly as
        // before (after an explicit reachability check — unreachable
        // is a stated UNAVAILABLE, never a silent local swap); ELM
        // runs the local turn: dispatcher → tool gate → the one apply
        // door, talker for open conversation. See data/brain/BrainRoute.
        com.aztlan.antigravity.data.brain.BrainRoute.sendMasterCommand(context, text, prompt, deliver)
    }

    var listening by remember { mutableStateOf(false) }
    val latestSendCommand = rememberUpdatedState(::sendCommand)
    // One EthelRed: words from the Vision screen, the bubble and continuous voice run through this same brain.
    LaunchedEffect(Unit) {
        com.aztlan.antigravity.data.brain.EthelRedBus.inbox.collect { latestSendCommand.value(it) }
    }
    LaunchedEffect(chatLog) { com.aztlan.antigravity.data.brain.EthelRedBus.publishLine(chatLog) }
    // The shadow-twin pin: dead reckoning ticks here about four times a second.
    LaunchedEffect(Unit) {
        com.aztlan.antigravity.data.nav.DroneTwin.attach(context.applicationContext)
        while (true) {
            com.aztlan.antigravity.data.nav.DroneTwin.tick()
            kotlinx.coroutines.delay(250)
        }
    }
    // It only WARNS when the pin plus its doubt leaves the planned circle; it never flies the drone.
    LaunchedEffect(Unit) {
        var wasOut = false
        com.aztlan.antigravity.data.nav.DroneTwin.state.collect { s ->
            if (s.breach && !wasOut) {
                chatLog = "EthelRed: Careful. My best guess puts the drone near the edge of your planned circle (pin plus ${s.sigmaM.toInt()} m of doubt). Bring it back or tell me to land."
                say("Careful. The drone may be near the edge of the planned circle.")
            }
            wasOut = s.breach
        }
    }
    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() { listening = true }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                // Fleet 0.1.20: in hands-free AI mode silence is normal; just listen again without nagging.
                val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (silence && controlMode == "AI" && handsFree) return
                if (!silence && error != SpeechRecognizer.ERROR_RECOGNIZER_BUSY) micErrors++
                // v1.4.26: was silent. Show why (the drone Wi-Fi has no internet, which often breaks online recognition).
                chatLog = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Mic: I did not hear anything. Tap the mic and speak."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Mic: speech recognition needs internet and the phone has none right now (drone Wi-Fi?). Type the command instead."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic: microphone permission is off for this app."
                    else -> "Mic: speech recognition failed (code $error). Type the command instead."
                }
                if (micErrors >= 3 && handsFree) chatLog = "Hands-free mic paused after repeated errors. Tap the mic to turn it back on. ($chatLog)"
            }
            override fun onResults(results: Bundle?) {
                listening = false
                micErrors = 0
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.let(latestSendCommand.value)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
    }

    // Fleet 0.1.20: starts the recognizer; [quiet] keeps the status line as it is (hands-free restarts).
    fun startListeningNow(quiet: Boolean) {
        if (speechRecognizer == null || listening) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        speechRecognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        })
        listening = true
        if (!quiet) chatLog = "Listening…"
    }

    fun startOrStopListening() {
        if (speechRecognizer == null) {
            chatLog = "Speech recognition is not available on this phone."
            return
        }
        if (listening) {
            speechRecognizer.stopListening()
            listening = false
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            speechRecognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
            listening = true
            chatLog = "Listening…"
        } else {
            chatLog = "Microphone permission is required."
        }
    }

    // Fleet 0.1.20: AI mode is hands-free. She listens by herself, answers out loud, and stops listening
    // while she talks so she does not hear herself. The mic button mutes / unmutes this; the speaker button mutes her voice.
    LaunchedEffect(controlMode) { if (controlMode == "AI") speakEnabled = true }
    LaunchedEffect(ttsSpeaking) { if (ttsSpeaking && listening) { speechRecognizer?.cancel(); listening = false } }
    // Safety net: if a speech-finished callback is ever lost, do not leave the mic paused forever.
    LaunchedEffect(ttsSpeaking) { if (ttsSpeaking) { delay(30000); ttsSpeaking = false } }
    LaunchedEffect(controlMode, handsFree, listening, ttsSpeaking, micErrors, showSettings) {
        if (controlMode != "AI" || !handsFree || listening || ttsSpeaking || showSettings || micErrors >= 3) return@LaunchedEffect
        delay(700)
        if (!listening && !ttsSpeaking) startListeningNow(quiet = true)
    }

    // v46 THE ONE EAR: this dashboard's recognizer is the app's
    // ONLY SpeechRecognizer. The senses' continuous-voice toggle
    // no longer builds a rival recognizer in VoiceListeningService
    // (the two-owner fight was Mar's field-film ERROR_CLIENT code
    // 5); the service flips the SingleEar gate, and this effect
    // keeps the one ear open while the gate is open — paused while
    // she speaks, rested after repeated errors (SingleEar's pure
    // decision, pinned on the bench).
    val earGateOpen by com.aztlan.antigravity.agentvision.app.SingleEar.gateOpen.collectAsState()
    val earPaused by com.aztlan.antigravity.agentvision.app.SingleEar.pausedForSpeech.collectAsState()
    LaunchedEffect(earGateOpen, earPaused, listening, ttsSpeaking, micErrors, showSettings) {
        if (showSettings) return@LaunchedEffect
        if (!com.aztlan.antigravity.agentvision.app.SingleEar.shouldRestart(
                earGateOpen, earPaused, listening, ttsSpeaking, micErrors
            )
        ) return@LaunchedEffect
        delay(450)
        if (com.aztlan.antigravity.agentvision.app.SingleEar.shouldRestart(
                earGateOpen, earPaused, listening, ttsSpeaking, micErrors
            )
        ) startListeningNow(quiet = true)
    }

    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        // Exactly one background overview is active at a time. The side rail
        // switches this between the live camera and the map.
        if (cameraMain) {
            val wuCam by com.aztlan.antigravity.data.DroneHub.wifiUav.state.collectAsState()
            val wuBitmap by com.aztlan.antigravity.data.DroneHub.wifiUav.frame.collectAsState()
            if (wuCam.connected) {
                Box(Modifier.fillMaxSize()) {
                    wuBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "LH-X77PRO camera",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Text("LH-X77PRO CAMERA · LIVE", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(18.dp))
                    if (wuBitmap == null) {
                        Text("Waiting for the drone's video…", color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
                    }
                }
            } else if (kyNow.connected) {
                // Fleet 0.1.16: KY lane feed on the dashboard, readable from our side (photo / REC / AI look).
                val kyPilotMgr = com.aztlan.antigravity.data.DroneHub.ky
                Box(Modifier.fillMaxSize()) {
                    com.aztlan.antigravity.ui.pilot.KyUfoVideo(
                        url = com.aztlan.antigravity.data.kyufo.KyUfoPilotManager.rtspUrl(), reloadKey = 0,
                        network = kyPilotMgr.wifiNetwork, tcp = true, modifier = Modifier.fillMaxSize()
                    )
                    Text("LH-X77PRO CAMERA · KY LANE · LIVE", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(18.dp))
                }
            } else {
                CameraFeed(Modifier.fillMaxSize(), title = "TELLO CAMERA · LIVE", pilot = pilot, connected = pilotState.connected)
            }
            // v1.4.20: Follow Me tap-to-lock layer and tracking box (draws nothing while Follow Me is off).
            FollowOverlay(followState, if (wuCam.connected) wuBitmap?.let { it.width.toFloat() / it.height.toFloat() } else null)
        } else {
            // The complete SuperTowCenter map module owns this screen:
            // address search, GPS permission/location, OSRM routing, route
            // rendering, turn guidance, rerouting, TTS, and SuperMap AI.
            // v1.4.22: ROUTES opens this same map already in FLIGHT PLAN mode (disc, pins, address search);
            // key() rebuilds the screen when the pilot switches between MAP and ROUTES.
            androidx.compose.runtime.key(routeDiscOpen) {
                SuperMapScreen(
                    onClose = { cameraMain = true; routeDiscOpen = false },
                    startInPlanMode = routeDiscOpen,
                    plainMap = !routeDiscOpen, // MAP = plain map at my location; ROUTES = full planner
                    topInset = with(hudDensity) { hudTopPx.toDp() },
                    startInset = 120.dp // the 104 dp side rail + its 8 dp margin + a little air
                )
            }
        }

        // Compact status and side controls sit above the selected background.
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.onGloballyPositioned { hudTopPx = it.boundsInRoot().bottom }) {
                TopTelemetryBar(
                    mode = droneState.flightMode,
                    satellites = droneState.gpsSatellites,
                    connected = droneState.isConnected,
                    battery = if (pilotState.connected && pilotState.batteryPercent >= 0) "${pilotState.batteryPercent}%" else "—"
                )
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                LeftToolRail(
                    follow = followEnabled,
                    onFollow = {
                        // v1.4.20: first tap arms it (then tap the person on the picture), second tap stops it.
                        if (com.aztlan.antigravity.data.follow.FollowMe.isActive()) chatLog = com.aztlan.antigravity.data.follow.FollowMe.stop("pilot tapped FOLLOW")
                        else { cameraMain = true; chatLog = com.aztlan.antigravity.data.follow.FollowMe.begin() }
                    },
                    onCamera = { cameraMain = true; controlsHidden = false },
                    onMap = { cameraMain = false; routeDiscOpen = false; controlsHidden = false },
                    onRouteDisc = { cameraMain = false; routeDiscOpen = true },
                    onController = {
                        // v1.4.16: going to MANUAL takes the controls back. The agent lets go (sticks zeroed, NOT landing).
                        if (com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                            com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot switched to MANUAL")
                        }
                        controlMode = "MANUAL"
                        fleetNodes.requestManual(0)
                        controlsHidden = false // v1.4.25: the panel shows over whichever screen (camera or map) is behind it
                        // Do not silently start a second connection here. The
                        // manual controller's CONNECT button is the single
                        // explicit owner of the Tello Wi-Fi handshake.
                    },
                    onAiControl = { controlMode = "AI"; fleetNodes.releaseManual(0); controlsHidden = false },
                    onAiManual = {
                        // The third controller layer: Ethel orchestrating through the bridge. Same family as
                        // AI CONTROL — the agent side holds the node; the place buttons inside the layer
                        // say which end of the chain this phone is.
                        controlMode = "AI_MANUAL"; fleetNodes.releaseManual(0); controlsHidden = false
                    },
                    onLayers = { showLayers = true },
                    onSettings = { showSettings = true } // the one settings home: AGENT + LINK + AI VISION (SettingsPanel)
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (panelHidden) {
                        // v1.4.22: on the MAP / ROUTES screen the big flight controls would sit on top of the map's own
                        // panels. Only the two safety buttons stay, small, bottom right. CAMERA brings the full controls back.
                        if (linkNow) {
                            MapSafetyStrip(
                                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 96.dp),
                                onLand = {
                                    if (com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                                        com.aztlan.antigravity.data.mission.MissionExecutor.abort("Pilot pressed LAND")
                                        sent("LAND: mission aborted, landing")
                                    } else {
                                        sent("LAND")
                                        activity.lifecycleScope.launch {
                                            if (pilotState.connected) pilot.land()
                                            else if (com.aztlan.antigravity.data.DroneHub.ky.state.value.connected || com.aztlan.antigravity.data.DroneHub.wifiUav.state.value.connected)
                                                chatLog = "LAND: " + GeminiIntentParser.executeConfirmedAction(
                                                    FlightAction.LAND, telemetryManager, null, com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                                            else telemetryManager.triggerLand()
                                        }
                                    }
                                },
                                onEmergency = {
                                    com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot pressed EMERGENCY")
                                    if (com.aztlan.antigravity.data.DroneHub.wifiUav.state.value.connected) com.aztlan.antigravity.data.DroneHub.wifiUav.emergency()
                                    else if (com.aztlan.antigravity.data.DroneHub.ky.state.value.connected) com.aztlan.antigravity.data.DroneHub.ky.emergency()
                                    else pilot.emergency()
                                    sent("EMERGENCY STOP")
                                }
                            )
                        }
                        // v1.4.25: one tap brings the same AI / MANUAL panel back over the map.
                        if (!routesScreen) Button(
                            onClick = { controlsHidden = false },
                            modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 96.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Navy)
                        ) { Text(when (controlMode) { "AI" -> "SHOW AI CONTROLS"; "AI_MANUAL" -> "SHOW AI MANUAL"; else -> "SHOW MANUAL CONTROLS" }, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    } else if (controlMode == "AI") {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.86f).padding(bottom = 12.dp)) {
                            BottomFlightPanel(
                                altitude = if (pilotState.connected) pilotState.heightCm / 100f else droneState.altitudeMeters,
                                distance = 0f,
                                speed = droneState.groundSpeedMps,
                                batteryText = if (pilotState.connected && pilotState.batteryPercent >= 0) "${pilotState.batteryPercent}%" else null,
                                warning = if (pilotState.connected) pilotState.batteryWarning else null,
                                command = command,
                                onCommandChange = { command = it },
                                onSend = { sendCommand(command) },
                                onMic = {
                                    if (handsFree && micErrors < 3) {
                                        handsFree = false; speechRecognizer?.cancel(); listening = false
                                        chatLog = "Hands-free mic OFF. Tap the mic to turn it back on."
                                    } else {
                                        handsFree = true; micErrors = 0
                                        chatLog = "Hands-free mic ON: just talk."
                                    }
                                },
                                micOn = handsFree && micErrors < 3,
                                speakEnabled = speakEnabled,
                                onSpeak = { speakEnabled = !speakEnabled },
                                armed = pilotState.armed || wuNow.armed || (kyNow.connected && !pilotState.connected && !wuNow.connected),
                                onArm = {
                                    if (airborneNow) { sent("ARM ignored: already flying"); return@BottomFlightPanel }
                                    sent("ARM")
                                    activity.lifecycleScope.launch {
                                        val r = GeminiIntentParser.executeConfirmedAction(FlightAction.ARM, telemetryManager, pilot,
                                            com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                                        chatLog = "ARM: $r"
                                        say(r)
                                    }
                                },
                                airborne = airborneNow,
                                linkUp = linkNow,
                                cameraFamily = com.aztlan.antigravity.data.drone.ActiveDrone.family(),
                                camRec = camRecNow,
                                tiltBench = camBenchNow,
                                onPhoto = { chatLog = DroneCamera.takePhoto(context) },
                                onRec = { chatLog = DroneCamera.toggleVideo(context) },
                                onTilt = { up -> chatLog = DroneCamera.tilt(up) },
                                onBench = { on -> DroneCamera.setTiltBench(on) },
                                onCaptureMsg = { chatLog = it },
                                onCalibrate = { chatLog = com.aztlan.antigravity.data.drone.ActiveDrone.calibrateGyro() },
                                onVisionCalibrate = {
                                    activity.lifecycleScope.launch {
                                        val (lines, ratio) = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.calibrate()
                                        if (ratio != null) com.aztlan.antigravity.data.follow.FollowMe.setTargetRatio(ratio)
                                        chatLog = lines.joinToString(" ")
                                        say(lines.lastOrNull() ?: "")
                                    }
                                },
                                onTakeoff = {
                                    if (airborneNow) { sent("TAKEOFF ignored: already flying"); return@BottomFlightPanel }
                                    sent("TAKEOFF (held)")
                                    activity.lifecycleScope.launch {
                                        if (pilotState.connected) {
                                            // v1.4.18: takeoff arms by itself and checks battery; show what the Tello said.
                                            val ok = pilot.takeoff()
                                            chatLog = if (ok) "TAKEOFF: Tello airborne." else "TAKEOFF: " + pilot.state.value.statusMessage
                                            say(chatLog)
                                        } else if (com.aztlan.antigravity.data.DroneHub.ky.state.value.connected || com.aztlan.antigravity.data.DroneHub.wifiUav.state.value.connected) {
                                            chatLog = "TAKEOFF: " + GeminiIntentParser.executeConfirmedAction(
                                                FlightAction.TAKEOFF, telemetryManager, null, com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                                            say(chatLog)
                                        } else {
                                            telemetryManager.triggerTakeoff(15f)
                                        }
                                    }
                                },
                                onRtl = {
                                    if (com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                                        com.aztlan.antigravity.data.mission.MissionExecutor.abort("Pilot pressed RTL")
                                        sent("RTL: mission aborted, landing")
                                        return@BottomFlightPanel
                                    }
                                    sent("RTL")
                                    activity.lifecycleScope.launch {
                                        if (pilotState.connected) {
                                            // Tello has no RTL SDK command; landing is
                                            // the safe equivalent for this shared panel.
                                            pilot.land()
                                        } else if (com.aztlan.antigravity.data.DroneHub.ky.state.value.connected || com.aztlan.antigravity.data.DroneHub.wifiUav.state.value.connected) {
                                            chatLog = "RTL: " + GeminiIntentParser.executeConfirmedAction(
                                                FlightAction.RTL, telemetryManager, null, com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                                        } else {
                                            telemetryManager.triggerRtl()
                                        }
                                    }
                                },
                                onEmergency = {
                                    // Agent lets go FIRST so it cannot send a land toggle after the cut, then same path as the manual EMERGENCY.
                                    com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot pressed EMERGENCY")
                                    if (com.aztlan.antigravity.data.DroneHub.wifiUav.state.value.connected) com.aztlan.antigravity.data.DroneHub.wifiUav.emergency()
                                    else if (com.aztlan.antigravity.data.DroneHub.ky.state.value.connected) com.aztlan.antigravity.data.DroneHub.ky.emergency()
                                    else pilot.emergency()
                                    sent("EMERGENCY STOP")
                                },
                                onLand = {
                                    if (com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                                        com.aztlan.antigravity.data.mission.MissionExecutor.abort("Pilot pressed LAND")
                                        sent("LAND: mission aborted, landing")
                                        return@BottomFlightPanel
                                    }
                                    sent("LAND")
                                    activity.lifecycleScope.launch {
                                        if (pilotState.connected) pilot.land()
                                        else if (com.aztlan.antigravity.data.DroneHub.ky.state.value.connected || com.aztlan.antigravity.data.DroneHub.wifiUav.state.value.connected)
                                            chatLog = "LAND: " + GeminiIntentParser.executeConfirmedAction(
                                                FlightAction.LAND, telemetryManager, null, com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                                        else telemetryManager.triggerLand()
                                    }
                                },
                                chatLog = chatLog,
                                missionText = pendingMission?.summary()
                                    ?: if (missionProgress.state == com.aztlan.antigravity.data.mission.MissionState.RUNNING) missionProgress.message else null,
                                missionRunning = missionProgress.state == com.aztlan.antigravity.data.mission.MissionState.RUNNING,
                                onConfirmMission = {
                                    val plan = pendingMission ?: return@BottomFlightPanel
                                    pendingMission = null
                                    val key = preferences.getApiKey(SupportedAiEngine.GEMINI_FLASH_LITE)
                                        ?: com.aztlan.ethelredai.fleet.BuildConfig.GEMINI_API_KEY
                                    val err = com.aztlan.antigravity.data.mission.MissionExecutor.start(plan) {
                                        com.aztlan.antigravity.data.mission.MissionLook.lookOnce()
                                    }
                                    if (err != null) chatLog = "Mission not started: $err"
                                },
                                onRejectMission = {
                                    pendingMission = null
                                    chatLog = "Mission rejected by pilot."
                                },
                                onAbortMission = { com.aztlan.antigravity.data.mission.MissionExecutor.abort("Pilot abort") },
                                pendingAction = pendingAiAction,
                                onConfirmAction = {
                                    val action = pendingAiAction ?: return@BottomFlightPanel
                                    pendingAiAction = null
                                    activity.lifecycleScope.launch {
                                        val result = GeminiIntentParser.executeConfirmedAction(action, telemetryManager, pilot, com.aztlan.antigravity.data.DroneHub.ky, com.aztlan.antigravity.data.DroneHub.wifiUav)
                                        chatLog = "${action.name.replace('_', ' ')}: $result"
                                        say(result)
                                    }
                                },
                                onRejectAction = {
                                    pendingAiAction = null
                                    chatLog = "AI flight proposal rejected by pilot."
                                }
                            )
                        }
                    } else if (controlMode == "AI_MANUAL") {
                        AiManualControlPanel(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                            onCommand = { words -> sendCommand(words) }
                        )
                    } else {
                        ManualControlOverlay(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                            pilot = pilot,
                            state = pilotState,
                            activity = activity
                        )
                    }
                    if (!panelHidden) {
                        TextButton(
                            onClick = { controlsHidden = true },
                            modifier = Modifier.align(Alignment.TopEnd)
                        ) { Text("HIDE CONTROLS", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            Column {
            FlightModeBar(flightMode, com.aztlan.antigravity.data.drone.ActiveDrone.label(com.aztlan.antigravity.data.drone.ActiveDrone.family()), setFlightMode)
            if (flightMode == com.aztlan.antigravity.data.fleet.FlightMode.FLEET)
            FleetTabStrip(fleetNodeList) { slot ->
                when (val r = fleetNodes.requestManual(slot)) {
                    is com.aztlan.antigravity.data.fleet.HandoffResult.Granted -> {
                        controlMode = "MANUAL"; controlsHidden = false
                        chatLog = "NODE ${slot + 1}: manual control." + (r.released?.let { " NODE ${it + 1} made safe." } ?: "")
                    }
                    is com.aztlan.antigravity.data.fleet.HandoffResult.Refused -> chatLog = r.reason
                }
                Unit
            }
            }
        }
        if (showLayers) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showLayers = false },
                title = { Text("MAP LAYERS") },
                text = {
                    Column {
                        com.aztlan.antigravity.ui.map.MapLayerChoice.styles.forEachIndexed { i, (label, _) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { com.aztlan.antigravity.ui.map.MapLayerChoice.selected = i },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.RadioButton(
                                    selected = com.aztlan.antigravity.ui.map.MapLayerChoice.selected == i,
                                    onClick = { com.aztlan.antigravity.ui.map.MapLayerChoice.selected = i }
                                )
                                Text(label)
                            }
                        }
                        if (com.aztlan.antigravity.ui.map.MapLayerChoice.selected == com.aztlan.antigravity.ui.map.MapLayerStyles.THREE_D_INDEX) {
                            Text("LIGHTING", modifier = Modifier.padding(top = 10.dp))
                            androidx.compose.material3.Slider(
                                value = com.aztlan.antigravity.ui.map.MapLayerChoice.lighting,
                                onValueChange = { com.aztlan.antigravity.ui.map.MapLayerChoice.lighting = it },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showLayers = false }) { Text("DONE") } }
            )
        }
        if (showSettings) {
            SettingsPanel(
                repository = preferences,
                flightMode = flightMode,
                onFlightMode = setFlightMode,
                onAgentSaved = { selectedEngine = preferences.getSelectedEngine() },
                onDismiss = { showSettings = false; selectedEngine = preferences.getSelectedEngine() }
            )
        }
    }
}

@Composable
private fun SplitPane(
    modifier: Modifier,
    title: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .border(2.dp, Cyan, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        content()
        Text(
            title,
            color = Cyan,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun TopTelemetryBar(mode: String, satellites: Int, connected: Boolean, battery: String) {
    Row(
        Modifier.fillMaxWidth().padding(8.dp).background(Navy.copy(alpha = 0.24f), RoundedCornerShape(14.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Text("✈  FLIGHT MODE: ${if (mode == "DISCONNECTED") "AUTO" else mode}", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("GPS: ${if (satellites == 0) "—" else satellites} SV", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text("▮▮▮  LINK: ${if (connected) "LIVE" else "READY"}", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(battery, color = Cyan, fontSize = 19.sp, fontWeight = FontWeight.Bold) // real Tello battery, or — when no battery is reported
    }
}

/** v1.4.22: the only flight controls shown over the map: LAND and EMERGENCY (same actions as the full panel). */
@Composable
private fun MapSafetyStrip(modifier: Modifier, onLand: () -> Unit, onEmergency: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onLand,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB300), contentColor = Color(0xFF17232D))
        ) { Text("LAND", fontWeight = FontWeight.ExtraBold) }
        Button(
            onClick = onEmergency,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB71C1C), contentColor = Color.White)
        ) { Text("EMERGENCY", fontWeight = FontWeight.ExtraBold) }
    }
}

/** Fleet 0.1.19: the two mode buttons. SOLO PILOT = one drone, any lane. FLEET = four nodes + orchestrator. */
@Composable
private fun FlightModeBar(
    mode: com.aztlan.antigravity.data.fleet.FlightMode,
    laneLabel: String,
    onSet: (com.aztlan.antigravity.data.fleet.FlightMode) -> Unit
) {
    val solo = mode == com.aztlan.antigravity.data.fleet.FlightMode.SOLO
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = { onSet(com.aztlan.antigravity.data.fleet.FlightMode.SOLO) },
            colors = ButtonDefaults.buttonColors(containerColor = if (solo) Cyan else Navy, contentColor = if (solo) Navy else Cyan),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 2.dp)
        ) { Text("SOLO PILOT", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        Button(
            onClick = { onSet(com.aztlan.antigravity.data.fleet.FlightMode.FLEET) },
            colors = ButtonDefaults.buttonColors(containerColor = if (!solo) Cyan else Navy, contentColor = if (!solo) Navy else Cyan),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 2.dp)
        ) { Text("FLEET", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        Text(if (solo) "SOLO · $laneLabel" else "FLEET · orchestrator", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

/** Fleet 0.1.10: four node tabs. Each shows its real state; a slot with no radio says so and cannot take manual control. */
@Composable
private fun FleetTabStrip(nodes: List<com.aztlan.antigravity.data.fleet.FleetNode>, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            .background(Navy.copy(alpha = 0.30f), RoundedCornerShape(14.dp)),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        nodes.forEach { n ->
            val manual = n.control == com.aztlan.antigravity.data.fleet.NodeControl.MANUAL
            val label = when {
                n.link == com.aztlan.antigravity.data.fleet.NodeLink.NO_RADIO -> "NO RADIO"
                manual -> "MANUAL"
                n.link == com.aztlan.antigravity.data.fleet.NodeLink.LIVE -> "AI · LIVE"
                n.link == com.aztlan.antigravity.data.fleet.NodeLink.LOST -> "LINK LOST"
                else -> "OFFLINE"
            }
            TextButton(onClick = { onSelect(n.slot) }, modifier = Modifier.weight(1f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NODE ${n.slot + 1}", color = if (manual) Color.White else Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(label, color = if (manual) Color.White else Cyan.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LeftToolRail(
    follow: Boolean,
    onFollow: () -> Unit,
    onCamera: () -> Unit,
    onMap: () -> Unit,
    onRouteDisc: () -> Unit,
    onController: () -> Unit,
    onAiControl: () -> Unit,
    onAiManual: () -> Unit,
    onLayers: () -> Unit,
    onSettings: () -> Unit
) {
    Column(
        Modifier.padding(start = 8.dp, top = 10.dp).width(104.dp).fillMaxHeight().background(Navy.copy(alpha = 0.20f), RoundedCornerShape(18.dp)).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), // v1.4.25: scrolls, so every button is reachable in landscape
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RailButton(Icons.Default.CameraAlt, "CAMERA", onCamera)
        RailButton(Icons.Default.Map, "MAP", onMap)
        RailButton(Icons.Default.Timeline, "ROUTES", onRouteDisc)
        RailButton(Icons.Default.Navigation, "CONTROLLER", onController)
        RailButton(Icons.Default.Mic, "AI CONTROL", onAiControl)
        RailButton(Icons.Default.PhoneAndroid, "AI MANUAL", onAiManual)
        RailButton(Icons.Default.GpsFixed, if (follow) "FOLLOW" else "FOLLOW ME", onFollow)
        RailButton(Icons.Default.Layers, "LAYERS", onLayers)
        RailButton(Icons.Default.Settings, "SETTINGS", onSettings)
    }
}

@Composable
private fun RailButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.width(100.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = Cyan, modifier = Modifier.size(29.dp))
            Text(label, color = Cyan, fontSize = 10.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ManualControlOverlay(
    modifier: Modifier,
    pilot: TelloPilotManager,
    state: TelloState,
    activity: ComponentActivity
) {
    var leftStick by remember { mutableStateOf(Offset.Zero) }
    var rightStick by remember { mutableStateOf(Offset.Zero) }
    var mode1 by remember { mutableStateOf(false) }
    val ky by com.aztlan.antigravity.data.DroneHub.ky.state.collectAsState()
    val manualMsg by com.aztlan.antigravity.data.DroneHub.manualStatus.collectAsState()
    val wu by com.aztlan.antigravity.data.DroneHub.wifiUav.state.collectAsState()
    val kyLive = ky.connected
    val wuLive = wu.connected
    val camRec by DroneCamera.rec.collectAsState()
    val camBench by DroneCamera.tiltBench.collectAsState()
    var camNote by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { DroneCamera.events.collect { camNote = it } }
    val linkLive = state.connected || kyLive || wuLive
    val linkBusy = state.connecting || ky.connecting || wu.connecting
    // v1.4.24: live readout of what the app sends (LH-X70 Pro, WiFi UAV lane). Polled; read-only.
    var readout by remember { mutableStateOf(IntArray(10)) }
    LaunchedEffect(wuLive) {
        while (wuLive) {
            readout = com.aztlan.antigravity.data.DroneHub.wifiUav.liveReadout()
            kotlinx.coroutines.delay(100)
        }
    }

    fun pushSticks() {
        // v1.4.18: Mode 1 (Tello only, like the official app): left stick = forward/back + turn, right stick = altitude + left/right.
        val m1 = mode1 && !kyLive && !wuLive
        val lr = dashboardAxis(rightStick.x)
        val fb = dashboardAxis(if (m1) -leftStick.y else -rightStick.y)
        val ud = dashboardAxis(if (m1) -rightStick.y else -leftStick.y)
        val yw = dashboardAxis(leftStick.x)
        // v1.4.25: a zero push (stick release, or this panel leaving the screen) must not overwrite a running agent mission.
        if (lr == 0 && fb == 0 && ud == 0 && yw == 0 && com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) return
        if (wuLive) com.aztlan.antigravity.data.DroneHub.wifiUav.setSticksHeld(lr, fb, ud, yw)
        else if (kyLive) com.aztlan.antigravity.data.DroneHub.ky.setSticks(lr, fb, ud, yw)
        else pilot.setManualSticks(lr, fb, ud, yw)
        // v1.4.20: a real stick push also ends Follow Me (the drone hovers, the pilot flies).
        if ((lr != 0 || fb != 0 || ud != 0 || yw != 0) && com.aztlan.antigravity.data.follow.FollowMe.isActive()) com.aztlan.antigravity.data.follow.FollowMe.stop("pilot took the sticks")
        // v1.4.16: a real stick push takes the controls from a running agent mission (no landing; the pilot flies).
        if ((lr != 0 || fb != 0 || ud != 0 || yw != 0) && com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
            com.aztlan.antigravity.data.mission.MissionExecutor.release("Pilot took the sticks")
        }
        // v1.4.21: a real stick push aborts a running signature move (sends stop; the pilot flies). No-op when no move is running.
        if (lr != 0 || fb != 0 || ud != 0 || yw != 0) pilot.abortMove()
    }

    DisposableEffect(Unit) {
        onDispose {
            // v1.4.25: do not zero the sticks under a running agent mission (AI CONTROL switch).
            if (!com.aztlan.antigravity.data.mission.MissionExecutor.isRunning()) {
                pilot.setSticks(0, 0, 0, 0)
                com.aztlan.antigravity.data.DroneHub.ky.setSticks(0, 0, 0, 0)
                com.aztlan.antigravity.data.DroneHub.wifiUav.setSticks(0, 0, 0, 0)
            }
        }
    }
    Row(
        modifier
            .fillMaxWidth() // v1.4.25: the middle column takes what is left; the two sticks keep their size and can never be pushed off screen
            .background(Navy.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
            .border(1.dp, Cyan.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DashboardJoystick(connected = linkLive) { x, y ->
                leftStick = Offset(x, y)
                pushSticks()
            }
            Text(if (mode1 && state.connected && !kyLive && !wuLive) "FORWARD / YAW" else "THROTTLE / YAW", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            modifier = Modifier.weight(1f).heightIn(max = 230.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                when {
                    state.connected -> "MANUAL CONTROLLER · DJI TELLO"
                    wuLive || kyLive -> "MANUAL CONTROLLER · LH-X77PRO"
                    else -> "MANUAL CONTROLLER"
                },
                color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold
            )
            Text(
                when {
                    state.connected -> "TELLO LINK LIVE · BAT ${state.batteryPercent.takeIf { it >= 0 } ?: "—"}% · ${state.heightCm} cm · " +
                        "${if (state.fastSpeed) "FAST" else "SLOW"} · ${state.flightTimeSec}s"
                    wuLive -> "FLOW / LH-X77PRO (WiFi UAV) LINK LIVE · ${wu.statusMessage}"
                    kyLive -> "KY UFO LINK LIVE · ${ky.variant.name} · ${ky.statusMessage}"
                    manualMsg.isNotEmpty() -> manualMsg
                    else -> state.statusMessage
                },
                color = Color.White,
                fontSize = 11.sp
            )
            if (wuLive) {
                // v1.4.24: bytes are 0..255 with 128 = centered. If a stick is released and its byte is not 128, the app is at fault (check TRIM).
                Text(
                    "SENT %  R ${readout[0]}  P ${readout[1]}  T ${readout[2]}  Y ${readout[3]}   |   BYTES (128 = center)  R ${readout[4]}  P ${readout[5]}  T ${readout[6]}  Y ${readout[7]}   |   TRIM P ${readout[8]} R ${readout[9]}",
                    color = Amber, fontSize = 9.sp, maxLines = 3
                )
            }
            if (state.connected && !kyLive && !wuLive) {
                // v1.4.18: the Tello's own answer (takeoff refused, flip refused, touchdown ...) used to be invisible here.
                val warn = state.batteryWarning
                Text(
                    if (warn != null) warn + " · " + state.statusMessage else state.statusMessage,
                    color = if (warn != null) Amber else Color(0xFFFF4E52), fontSize = 10.sp, maxLines = 2
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = {
                        if (linkLive) com.aztlan.antigravity.data.DroneHub.disconnectAll()
                        else activity.lifecycleScope.launch { com.aztlan.antigravity.data.DroneHub.connectManual() }
                    },
                    enabled = !linkBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            linkLive -> Amber
                            linkBusy -> Color.Gray
                            else -> Cyan
                        },
                        contentColor = Navy
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) { Text(when {
                    linkLive -> "DISCONNECT"
                    linkBusy -> "CONNECTING…"
                    else -> "CONNECT"
                }, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                if (wuLive) Button(
                    onClick = { com.aztlan.antigravity.data.DroneHub.wifiUav.arm() },
                    enabled = !wu.armed && !wu.flying && !wu.calibrating,
                    colors = ButtonDefaults.buttonColors(containerColor = if (wu.armed) Color.Gray else Amber, contentColor = Navy),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) { Text(if (wu.armed) "ARMED" else "ARM", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                if (!kyLive && !wuLive) Button(
                    onClick = { activity.lifecycleScope.launch { pilot.arm() } },
                    enabled = state.connected && !state.armed,
                    colors = ButtonDefaults.buttonColors(containerColor = if (state.armed || kyLive || wuLive) Color.Gray else Cyan, contentColor = Navy),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) { Text(if (state.armed || kyLive || wuLive) "ARMED" else "ARM", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        if (wuLive) com.aztlan.antigravity.data.DroneHub.wifiUav.takeoff()
                        else if (kyLive) com.aztlan.antigravity.data.DroneHub.ky.takeoff()
                        else activity.lifecycleScope.launch { pilot.takeoff() }
                    },
                    enabled = (state.connected && !kyLive && !wuLive && !state.inAir) || (kyLive && !ky.flying) || (wuLive && wu.armed && !wu.flying),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Navy),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) { Text("TAKEOFF", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        if (wuLive) com.aztlan.antigravity.data.DroneHub.wifiUav.land()
                        else if (kyLive) com.aztlan.antigravity.data.DroneHub.ky.land()
                        else activity.lifecycleScope.launch { pilot.land() }
                    },
                    // v1.4.18: Tello LAND is always available while linked (the app's flying flag can be wrong).
                    enabled = (state.connected && !kyLive && !wuLive) || (kyLive && ky.flying) || (wuLive && wu.flying),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) { Text("LAND", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        if (wuLive) com.aztlan.antigravity.data.DroneHub.wifiUav.emergency()
                        else if (kyLive) com.aztlan.antigravity.data.DroneHub.ky.emergency()
                        else pilot.emergency()
                    },
                    enabled = linkLive,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5A0E12), contentColor = Red),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) { Text("EMERGENCY", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
            if (wuLive) WifiUavLaneControls(wu)
            if (state.connected && !kyLive && !wuLive) TelloLaneControls(pilot, state, mode1, { mode1 = !mode1 }, activity)
            // v1.4.19: photo, video and (LH-X77PRO) camera angle.
            if (linkLive) {
                CameraStrip(
                    com.aztlan.antigravity.data.drone.ActiveDrone.family(), camRec, camBench,
                    onPhoto = { camNote = DroneCamera.takePhoto(activity) },
                    onRec = { camNote = DroneCamera.toggleVideo(activity) },
                    onTilt = { up -> camNote = DroneCamera.tilt(up) },
                    onBench = { on -> DroneCamera.setTiltBench(on) },
                    modifier = Modifier,
                    onMsg = { camNote = it },
                    showTiltButtons = !(wuLive || kyLive) // the tilt STICK is the only camera-angle control on the manual screen
                )
                if (camNote.isNotEmpty()) Text(camNote, color = Color.White, fontSize = 10.sp, maxLines = 2)
            }
            Text("Release either stick to return that axis to neutral.", color = Color(0xFFFF4E52), fontSize = 10.sp)
        }
        if (wuLive || kyLive) {
            // v1.4.24: the missing camera-tilt control for the LH-X70 Pro. Push up = tilt up, push down = tilt down, release = stop.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CameraTiltStick(connected = linkLive) { up -> camNote = DroneCamera.tilt(up) }
                Text("CAM TILT", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DashboardJoystick(connected = linkLive) { x, y ->
                rightStick = Offset(x, y)
                pushSticks()
            }
            Text(if (mode1 && state.connected && !kyLive && !wuLive) "THROTTLE / ROLL" else "FORWARD / ROLL", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The THIRD controller layer (Mar, 2026-12-04): AI MANUAL — Ethel orchestrating
 * THROUGH the bridge: this phone → the other phone → the drone. It is wired like
 * the other two controllers: on Phone A, what arrives enters through BridgeApply
 * (the one door) into the lanes' agent doors — sticks expire in 800 ms, the
 * ladder floors govern, and this phone's own CONTROLLER takes her back by hand
 * at any time (the pilot's fresh sticks refuse bridge writes at the lane door).
 * On Phone B, the sticks leave through BridgeClient's 10 Hz stream, which IS
 * the heartbeat: if this phone dies, the stream stops and the far floors catch
 * her. The PHONE A / PHONE B buttons set this phone's place in the chain
 * (BridgePlace, remembered across launches); pairing itself lives in
 * SETTINGS → LINK. Unset, the layer asks for a place before anything flies.
 */
@Composable
private fun AiManualControlPanel(
    modifier: Modifier,
    onCommand: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val place by BridgePlace.place.collectAsState()
    val ear by FlightBridgeServer.state.collectAsState()
    var earAlive by remember { mutableStateOf(FlightBridgeServer.linkAlive()) }
    var linkedOut by remember { mutableStateOf(BridgeClient.connected) }
    var peer by remember { mutableStateOf(BridgeClient.peerState) }
    var cmdNote by remember { mutableStateOf("") }
    var modeNote by remember { mutableStateOf("") }
    // Outbound stick axes for the commander pads: 0 lr, 1 fb, 2 ud, 3 yaw.
    val axes = remember { IntArray(4) }
    fun pushAxes() { BridgeClient.setSticks(axes[0], axes[1], axes[2], axes[3]) }

    // BridgeClient's link/peer state are plain vars, not flows — poll them,
    // the same re-sync the LINK settings use for peerState and linkAlive.
    LaunchedEffect(Unit) {
        while (true) {
            earAlive = FlightBridgeServer.linkAlive()
            linkedOut = BridgeClient.connected
            peer = BridgeClient.peerState
            delay(500)
        }
    }
    // The client streams whatever was last set for as long as it stays linked:
    // leaving the layer zeroes the outbound sticks.
    DisposableEffect(Unit) {
        onDispose { BridgeClient.setSticks(0, 0, 0, 0) }
    }
    // Giving up the commander seat zeroes them too.
    LaunchedEffect(place) {
        if (place != PhonePlace.PHONE_B) {
            axes.fill(0)
            BridgeClient.setSticks(0, 0, 0, 0)
        }
    }

    val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)

    @Composable
    fun placeButton(label: String, target: PhonePlace) {
        val selected = place == target
        Button(
            onClick = { BridgePlace.set(context, target); cmdNote = "" },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (selected) Cyan else Navy,
                contentColor = if (selected) Navy else Cyan
            ),
            contentPadding = pad
        ) { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }

    @Composable
    fun cmdButton(label: String, word: String, container: Color, content: Color, enabled: Boolean) {
        Button(
            onClick = {
                cmdNote = if (BridgeClient.sendCommand(word)) "$label sent"
                    else "$label not sent — not linked out"
            },
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
            contentPadding = pad
        ) { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(Navy.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
            .border(1.dp, Cyan.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("AI MANUAL CONTROLLER", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(BridgePlace.chainLine(place), color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center)
        // v43 MODE-REACHABILITY FIX: until now the dashboard's only
        // command entry (the BottomFlightPanel's box, onSend →
        // sendCommand) was composed ONLY in the AI CONTROL branch —
        // in AI MANUAL there was no way to type or send a word at
        // all, so every Shadow word, the brain route and the
        // environment builder were unreachable in this mode even
        // though nothing in the route itself gates on the mode.
        // This row is the same door, not a new one: the words go to
        // the dashboard's sendCommand unchanged — the same
        // deterministic doors, the same propose→gate→apply
        // discipline. AI MANUAL's definition is untouched.
        var words by remember { mutableStateOf("") }
        OutlinedTextField(
            value = words,
            onValueChange = { words = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = {
                Text(
                    "Type a command — 'shadow build sphere', 'build environment', 'what is a kite'…",
                    color = Color(0xFFFF9B9B), fontSize = 11.sp
                )
            },
            trailingIcon = {
                TextButton(onClick = {
                    val said = words.trim()
                    if (said.isNotEmpty()) {
                        onCommand(said)
                        words = ""
                    }
                }) { Text("SEND", color = Cyan, fontWeight = FontWeight.Bold) }
            }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            placeButton("PHONE A", PhonePlace.PHONE_A)
            placeButton("PHONE B", PhonePlace.PHONE_B)
        }
        when (place) {
            PhonePlace.UNSET -> Text(
                "A = this phone is connected to the drone: she applies what the other phone sends. " +
                    "B = this phone is connected to the phone on the drone: she drives its manual controller from here. " +
                    "Pairing itself lives in SETTINGS → LINK.",
                color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center
            )
            PhonePlace.PHONE_A -> {
                Text(
                    "ear: listening=${ear.listening} · commander linked=${ear.linked}" +
                        (if (ear.peerName.isNotBlank()) " (${ear.peerName})" else "") +
                        " · packets=${ear.packets} · alive=$earAlive",
                    color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center
                )
                Text(
                    "last applied=${ear.lastCmd.ifBlank { "—" }} — ${ear.note}",
                    color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center
                )
                Text(
                    "What arrives enters through BridgeApply — the one door — into the lanes' agent doors: sticks expire in 800 ms, the floors govern, and this phone's own CONTROLLER takes her back by hand at any time.",
                    color = Amber, fontSize = 10.sp, textAlign = TextAlign.Center
                )
            }
            PhonePlace.PHONE_B -> {
                Text(
                    if (linkedOut) "linked out to the flight phone — her state streams back below."
                    else "not linked out — pair and link in SETTINGS → LINK, then fly her manual controller from here.",
                    color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center
                )
                val p = peer
                if (p == null) {
                    Text("flight phone: no state yet.", color = Color.White, fontSize = 11.sp)
                } else {
                    Text(
                        "flight phone: lane=${p.lane} · drone=${if (p.connected) "linked" else "not linked"} · armed=${p.armed} · flying=${p.flying}",
                        color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center
                    )
                    Text(
                        "battery=${if (p.batteryPercent >= 0) "${p.batteryPercent}%" else "—"} · height=${p.heightCm} cm · floor=${p.floor.ifBlank { "—" }} · last=${p.lastCmd.ifBlank { "—" }}",
                        color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center
                    )
                    if (p.note.isNotBlank()) Text(p.note, color = Color.White, fontSize = 10.sp, textAlign = TextAlign.Center)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AndroidView(
                            factory = { ctx ->
                                StickPad(ctx).apply {
                                    onStick = { x, y -> axes[3] = x; axes[2] = y; pushAxes() }
                                }
                            },
                            modifier = Modifier.size(140.dp)
                        )
                        Text("THROTTLE / YAW", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AndroidView(
                            factory = { ctx ->
                                StickPad(ctx).apply {
                                    onStick = { x, y -> axes[0] = x; axes[1] = y; pushAxes() }
                                }
                            },
                            modifier = Modifier.size(140.dp)
                        )
                        Text("FORWARD / ROLL", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                val canDrive = BridgePlace.canCommand(place, linkedOut)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cmdButton("ARM", "arm", Cyan, Navy, canDrive)
                    cmdButton("TAKEOFF", "takeoff", Green, Navy, canDrive)
                    cmdButton("LAND", "land", Red, Color.White, canDrive)
                    cmdButton("RTL", "rtl", Cyan, Navy, canDrive)
                    cmdButton("HOVER", "hover", Cyan, Navy, canDrive)
                    cmdButton("CALIBRATE", "calibrate", Cyan, Navy, canDrive)
                    cmdButton("EMERGENCY", "emergency", Color(0xFF5A0E12), Red, canDrive)
                }
                if (cmdNote.isNotEmpty()) Text(cmdNote, color = Color.White, fontSize = 10.sp)
                // v46: FLIGHT PHONE MODES live HERE now — they are a
                // remote controller for the flight phone's manual
                // lane, so they sit with the other manual controls
                // (moved out of Settings → LINK, Mar's ruling
                // 2026-12-06 19:13 PST; Settings keeps state + doors).
                // Same sends as before: BridgeClient.sendMode, gated
                // by the link like every outbound command.
                Text("FLIGHT PHONE MODES — set on her manual lane, over the link:", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { modeNote = if (BridgeClient.sendMode("speed", "slow")) "speed: slow sent" else "speed not sent — not linked out" },
                        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                        contentPadding = pad
                    ) { Text("SPEED SLOW", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { modeNote = if (BridgeClient.sendMode("speed", "mid")) "speed: mid sent" else "speed not sent — not linked out" },
                        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                        contentPadding = pad
                    ) { Text("SPEED MID", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { modeNote = if (BridgeClient.sendMode("speed", "fast")) "speed: fast sent" else "speed not sent — not linked out" },
                        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                        contentPadding = pad
                    ) { Text("SPEED FAST", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { modeNote = if (BridgeClient.sendMode("headless", "on")) "headless: on sent" else "headless not sent — not linked out" },
                        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                        contentPadding = pad
                    ) { Text("HEADLESS ON", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { modeNote = if (BridgeClient.sendMode("headless", "off")) "headless: off sent" else "headless not sent — not linked out" },
                        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan),
                        contentPadding = pad
                    ) { Text("HEADLESS OFF", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
                if (modeNote.isNotEmpty()) Text(modeNote, color = Color.White, fontSize = 10.sp)
                Text("Release either stick to return that axis to neutral.", color = Color(0xFFFF4E52), fontSize = 10.sp)
            }
        }
    }
}

/** LH-X77PRO / FLOW-WIFI lane extras: calibrate, speed tier, trims, avoidance mode, and props-off bench toggles. */
@Composable
private fun WifiUavLaneControls(wu: com.aztlan.antigravity.data.wifiuav.WifiUavState) {
    val lane = com.aztlan.antigravity.data.DroneHub.wifiUav
    val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
    @Composable
    fun chip(label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
        Button(
            onClick = onClick, enabled = enabled, contentPadding = pad,
            colors = ButtonDefaults.buttonColors(containerColor = if (on) Cyan else Navy, contentColor = if (on) Navy else Cyan)
        ) { Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            chip(if (wu.calibrating) "CALIBRATING…" else "CALIBRATE", on = wu.calibrating, enabled = !wu.flying && !wu.calibrating) { lane.calibrate() }
            com.aztlan.antigravity.data.wifiuav.WifiUavSpeed.values().forEach { t ->
                chip(t.name, on = wu.speed == t) { lane.setSpeed(t) }
            }
            chip(if (wu.avoidance) "AVOID ON (UI)" else "HEIGHT SET (UI)", on = wu.avoidance) { lane.toggleAvoidance() }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("PITCH TRIM ${wu.trimPitch}", color = Color.White, fontSize = 10.sp)
            chip("-") { lane.nudgeTrim(-1, 0) }
            chip("+") { lane.nudgeTrim(1, 0) }
            Text("ROLL TRIM ${wu.trimRoll}", color = Color.White, fontSize = 10.sp)
            chip("-") { lane.nudgeTrim(0, -1) }
            chip("+") { lane.nudgeTrim(0, 1) }
            chip("0") { lane.setTrims(0, 0) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("BENCH", color = Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            chip(if (wu.testFlow88) "PKT 88" else "PKT 124", on = wu.testFlow88) { lane.setTestFlow88(!wu.testFlow88) }
            chip(if (wu.testSwapRollYaw) "YAW-FIRST" else "ROLL-FIRST", on = wu.testSwapRollYaw) { lane.setTestSwapRollYaw(!wu.testSwapRollYaw) }
            chip(if (wu.testCalibStickPattern) "CAL: STICKS" else "CAL: FLAG", on = wu.testCalibStickPattern) { lane.setTestCalibStickPattern(!wu.testCalibStickPattern) }
        }
    }
}

/** v1.4.18: what the official Tello controller has beyond the sticks: speed mode, stick mode, hover, photo, flips, 360.
 * v1.4.21: plus the AXIS TEST and the three signature moves (Up & Away, Circle, Bounce) behind their own READY lock. */
@Composable
private fun TelloLaneControls(
    pilot: TelloPilotManager,
    st: TelloState,
    mode1: Boolean,
    onToggleMode: () -> Unit,
    activity: ComponentActivity
) {
    val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
    var flipReady by remember { mutableStateOf(false) }
    var movesReady by remember { mutableStateOf(false) }
    var confirmFast by remember { mutableStateOf(false) }
    // Flips are locked again whenever the drone is on the ground, so they can never be armed from the last flight.
    LaunchedEffect(st.inAir) { if (!st.inAir) { flipReady = false; movesReady = false } }
    @Composable
    fun chip(label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
        Button(
            onClick = onClick, enabled = enabled, contentPadding = pad,
            colors = ButtonDefaults.buttonColors(containerColor = if (on) Cyan else Navy, contentColor = if (on) Navy else Cyan)
        ) { Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            chip(if (st.fastSpeed) "SPEED: FAST" else "SPEED: SLOW", on = st.fastSpeed) {
                if (st.fastSpeed) pilot.setFastSpeed(false) else confirmFast = true
            }
            chip(if (mode1) "STICKS: MODE 1" else "STICKS: MODE 2", on = mode1) { onToggleMode() }
            chip("HOVER", enabled = st.inAir) { pilot.hover() }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            chip(if (flipReady) "FLIPS: READY" else "FLIPS: LOCKED", on = flipReady, enabled = st.inAir) { flipReady = !flipReady }
            chip("FLIP L", enabled = st.inAir && flipReady) { flipReady = false; activity.lifecycleScope.launch { pilot.flip("l") } }
            chip("FLIP R", enabled = st.inAir && flipReady) { flipReady = false; activity.lifecycleScope.launch { pilot.flip("r") } }
            chip("FLIP F", enabled = st.inAir && flipReady) { flipReady = false; activity.lifecycleScope.launch { pilot.flip("f") } }
            chip("FLIP B", enabled = st.inAir && flipReady) { flipReady = false; activity.lifecycleScope.launch { pilot.flip("b") } }
            chip("360°", enabled = st.inAir && flipReady) { flipReady = false; activity.lifecycleScope.launch { pilot.spin360() } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            chip(if (movesReady) "MOVES: READY" else "MOVES: LOCKED", on = movesReady, enabled = st.inAir) { movesReady = !movesReady }
            chip("AXIS TEST", enabled = st.inAir && movesReady) { movesReady = false; activity.lifecycleScope.launch { pilot.axisTest() } }
            chip("UP & AWAY", enabled = st.inAir && movesReady) { movesReady = false; activity.lifecycleScope.launch { pilot.upAndAway() } }
            chip("CIRCLE", enabled = st.inAir && movesReady) { movesReady = false; activity.lifecycleScope.launch { pilot.circle() } }
            chip("BOUNCE", enabled = st.inAir && movesReady) { movesReady = false; activity.lifecycleScope.launch { pilot.bounce() } }
        }
    }
    if (confirmFast) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmFast = false },
            confirmButton = {
                TextButton(onClick = { confirmFast = false; pilot.setFastSpeed(true) }) { Text("I UNDERSTAND · FAST", color = Amber, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmFast = false }) { Text("STAY SLOW", color = Cyan, fontWeight = FontWeight.Bold) }
            },
            title = { Text("Switch to FAST speed?") },
            text = {
                Text(
                    "FAST tilts the Tello up to 25° and it flies up to about 28.8 km/h, much harder than SLOW. " +
                        "Keep it away from people and obstacles, push the sticks gently, and keep LAND and EMERGENCY ready."
                )
            }
        )
    }
}

/**
 * v1.4.19: photo, video and (LH-X77PRO) camera angle buttons. Used by the manual controller AND the AI agent panel,
 * so both show the same camera controls for both drones.
 */
@Composable
private fun CameraStrip(
    family: DroneFamily,
    rec: DroneCamera.RecState,
    tiltBench: Boolean,
    onPhoto: () -> Unit,
    onRec: () -> Unit,
    onTilt: (Boolean) -> Unit,
    onBench: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showTiltButtons: Boolean = true,
    onMsg: (String) -> Unit = {}
) {
    val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
    val live = family != DroneFamily.NONE
    @Composable
    fun chip(label: String, on: Boolean = false, enabled: Boolean = true, hot: Boolean = false, onClick: () -> Unit) {
        Button(
            onClick = onClick, enabled = enabled, contentPadding = pad,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (hot) Red else if (on) Cyan else Navy,
                contentColor = if (hot) Color.White else if (on) Navy else Cyan
            )
        ) { Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("CAMERA", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        // Fleet 0.1.18: tap = photo, press and hold = record until released (on every controller).
        com.aztlan.antigravity.ui.components.CaptureButton(onMsg = onMsg, size = 44.dp)
        Text("TAP·PHOTO\nHOLD·REC", color = Color.White, fontSize = 8.sp, lineHeight = 9.sp)
        chip("PHOTO", enabled = live) { onPhoto() }
        chip(
            if (rec.recording) "■ STOP %d:%02d".format(rec.seconds / 60, rec.seconds % 60) else "● REC",
            hot = rec.recording, enabled = live
        ) { onRec() }
        if (family == DroneFamily.LHX70) {
            if (showTiltButtons) {
                chip("TILT ▲") { onTilt(true) }
                chip("TILT ▼") { onTilt(false) }
            }
            // v1.4.26: the bench switch only matters on the KY lane now. The Wi-Fi UAV lane tilts with the real command.
            val wuUp by com.aztlan.antigravity.data.DroneHub.wifiUav.state.collectAsState()
            if (!wuUp.connected) chip(if (tiltBench) "TILT BENCH: ON" else "TILT BENCH: OFF", on = tiltBench) { onBench(!tiltBench) }
        }
    }
}

/**
 * v1.4.24: a small vertical camera-tilt stick for the LH-X70 Pro. It never touches the flight sticks.
 * Held past 35% it fires one tilt step every 400 ms (up or down); released it snaps to center and stops.
 * Which command a step sends is decided in DroneCamera.tilt (see its note: no verified Wi-Fi command yet).
 */
@Composable
private fun CameraTiltStick(connected: Boolean, onTilt: (Boolean) -> Unit) {
    val trackH = 142.dp
    val knobDp = 44.dp
    val density = LocalDensity.current
    val travelPx = with(density) { (trackH / 2 - knobDp / 2).toPx() }
    var knobY by remember { mutableStateOf(0f) }
    var dir by remember { mutableStateOf(0) } // -1 down, 0 none, +1 up
    val onTiltNow by rememberUpdatedState(onTilt)
    LaunchedEffect(dir) {
        while (dir != 0) {
            onTiltNow(dir > 0)
            kotlinx.coroutines.delay(400)
        }
    }
    DisposableEffect(Unit) { onDispose { dir = 0 } }
    Box(
        Modifier
            .width(52.dp)
            .height(trackH)
            .background(Navy.copy(alpha = if (connected) 0.62f else 0.32f), RoundedCornerShape(26.dp))
            .border(2.dp, if (connected) Cyan else Color.Gray, RoundedCornerShape(26.dp))
            .pointerInput(connected) {
                if (!connected) return@pointerInput
                detectDragGestures(
                    onDragEnd = { knobY = 0f; dir = 0 },
                    onDragCancel = { knobY = 0f; dir = 0 },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        knobY = (knobY + dragAmount.y).coerceIn(-travelPx, travelPx)
                        val u = -knobY / travelPx // screen up = tilt up
                        dir = if (u > 0.35f) 1 else if (u < -0.35f) -1 else 0
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text("▲", color = Cyan.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
        Text("▼", color = Cyan.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, knobY.roundToInt()) }
                .size(knobDp)
                .background(if (connected) Cyan else Color.Gray, CircleShape)
        )
    }
}

private fun dashboardAxis(value: Float): Int {
    val v = value.coerceIn(-1f, 1f)
    if (kotlin.math.abs(v) < 0.08f) return 0
    return (v * 100).roundToInt().coerceIn(-100, 100)
}

@Composable
private fun DashboardJoystick(connected: Boolean, onChange: (Float, Float) -> Unit) {
    val sizeDp = 142.dp
    val knobDp = 56.dp
    val density = LocalDensity.current
    val radiusPx = with(density) { (sizeDp / 2 - knobDp / 2).toPx() }
    var knob by remember { mutableStateOf(Offset.Zero) }
    val onChangeNow by rememberUpdatedState(onChange) // v1.4.24: pointerInput(Unit) kept the FIRST callback forever
    DisposableEffect(Unit) { onDispose { onChangeNow(0f, 0f) } } // leaving the screen mid-drag must not latch the stick
    var held by remember { mutableStateOf(false) }
    // v1.4.25: while the finger is down, keep re-sending the stick every 100 ms (the drone side drops it after 500 ms of silence).
    LaunchedEffect(held) {
        while (held) {
            onChangeNow(knob.x / radiusPx, knob.y / radiusPx)
            kotlinx.coroutines.delay(100)
        }
    }
    Box(
        Modifier
            .size(sizeDp)
            .background(Navy.copy(alpha = if (connected) 0.62f else 0.32f), CircleShape)
            .border(2.dp, if (connected) Cyan else Color.Gray, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        held = false
                        knob = Offset.Zero
                        onChangeNow(0f, 0f)
                    },
                    onDragCancel = {
                        held = false
                        knob = Offset.Zero
                        onChangeNow(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        held = true
                        val next = knob + dragAmount
                        val len = sqrt(next.x * next.x + next.y * next.y)
                        knob = if (len > radiusPx && len > 0f) next * (radiusPx / len) else next
                        onChangeNow(knob.x / radiusPx, knob.y / radiusPx)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(2.dp).height(sizeDp - 20.dp).background(Cyan.copy(alpha = 0.24f)))
        Box(Modifier.height(2.dp).width(sizeDp - 20.dp).background(Cyan.copy(alpha = 0.24f)))
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                .size(knobDp)
                .background(Cyan.copy(alpha = if (connected) 0.88f else 0.35f), CircleShape)
                .border(2.dp, NavyDeep, CircleShape)
        )
    }
}

@Composable
private fun CameraFeed(modifier: Modifier, title: String, pilot: TelloPilotManager, connected: Boolean) {
    val context = LocalContext.current
    val video = remember { TelloVideoTextureView(context, pilot) }
    DisposableEffect(video) {
        com.aztlan.antigravity.data.vision.VisionFrameSource.telloGrab = { if (video.isAvailable) video.bitmap else null }
        onDispose {
            com.aztlan.antigravity.data.vision.VisionFrameSource.telloGrab = null
            video.release()
        }
    }
    LaunchedEffect(connected) { video.setConnected(connected) }
    Box(modifier) {
        AndroidView({ video }, Modifier.fillMaxSize(), update = { it.setConnected(connected) })
        Text(title, color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(18.dp))
        if (!connected) {
            Text("Connect the Tello to show its camera stream", color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** Texture-backed Tello UDP H.264 view. It never opens the phone camera and does not block overlay taps. */
private class TelloVideoTextureView(
    context: android.content.Context,
    private val pilot: TelloPilotManager
) : TextureView(context), TextureView.SurfaceTextureListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var connected = false
    private var videoSurface: Surface? = null
    private var started = false

    init { surfaceTextureListener = this }

    fun setConnected(value: Boolean) {
        connected = value
        if (!value) {
            started = false
            pilot.stopVideo()
        } else {
            startIfReady()
        }
    }

    private fun startIfReady() {
        val currentSurface = videoSurface ?: return
        if (!connected || started || !currentSurface.isValid) return
        started = true
        scope.launch {
            if (!pilot.startVideo(currentSurface)) started = false
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        videoSurface = Surface(surface)
        startIfReady()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        videoSurface?.release()
        videoSurface = null
        started = false
        pilot.stopVideo()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}

    fun release() {
        pilot.stopVideo()
        videoSurface?.release()
        videoSurface = null
        scope.cancel()
        surfaceTextureListener = null
    }
}

@Composable
private fun BottomFlightPanel(
    altitude: Float, distance: Float, speed: Float, command: String, onCommandChange: (String) -> Unit, onSend: () -> Unit,
    onMic: () -> Unit, speakEnabled: Boolean, onSpeak: () -> Unit, onTakeoff: () -> Unit, onRtl: () -> Unit, onLand: () -> Unit, onEmergency: () -> Unit,
    airborne: Boolean, linkUp: Boolean, chatLog: String,
    pendingAction: com.aztlan.antigravity.data.gemini.FlightAction?, onConfirmAction: () -> Unit, onRejectAction: () -> Unit,
    missionText: String? = null, missionRunning: Boolean = false,
    onConfirmMission: () -> Unit = {}, onRejectMission: () -> Unit = {}, onAbortMission: () -> Unit = {},
    batteryText: String? = null, warning: String? = null,
    cameraFamily: DroneFamily = DroneFamily.NONE, camRec: DroneCamera.RecState = DroneCamera.RecState(), tiltBench: Boolean = false,
    onPhoto: () -> Unit = {}, onRec: () -> Unit = {}, onTilt: (Boolean) -> Unit = {}, onBench: (Boolean) -> Unit = {},
    onCaptureMsg: (String) -> Unit = {},
    onCalibrate: () -> Unit = {},
    onVisionCalibrate: () -> Unit = {},
    armed: Boolean = false, onArm: () -> Unit = {}, micOn: Boolean = true
) {
    Column(Modifier.fillMaxWidth().background(Navy.copy(alpha = 0.30f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp)) { // v1.4.26: scrolls instead of losing the mic row
        // v1.4.16: readouts share the width (weight), so nothing can be squeezed out of the row.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("ALTITUDE", "%.1f m".format(altitude), Modifier.weight(1f))
            Metric("DISTANCE", "%.2f km".format(distance / 1000f), Modifier.weight(1f))
            Metric("SPEED", "%.1f m/s".format(speed), Modifier.weight(1f))
            if (batteryText != null) Metric("BATTERY", batteryText, Modifier.weight(1f))
        }
        if (warning != null) {
            Text(warning, color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        // SAFETY STRIP: always on its own full-width row, equal-height big buttons, never hidden.
        // LAND and EMERGENCY are ALWAYS enabled (the app's "flying" flag is a guess on the LH-X77PRO). TAKEOFF must be HELD.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SafetyButton("⌄ LAND", Red, Color.White, Modifier.weight(1.2f), onLand)
            SafetyButton("■ EMERGENCY", Color(0xFFB3121B), Color.White, Modifier.weight(1.5f), onEmergency)
            SafetyButton("↩ RTL", Amber, Navy, Modifier.weight(1f), onRtl)
            // Fleet 0.1.20: ARM is its own tap button. Once armed, TAKEOFF is a plain tap; not armed yet, it still
            // works by holding (the hold arms and takes off in one go, as before).
            Button(
                onClick = onArm, enabled = linkUp && !airborne && !armed,
                modifier = Modifier.weight(1.2f).heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Navy, disabledContainerColor = Color(0xFF29416F), disabledContentColor = if (armed) Green else Color.Gray),
                shape = RoundedCornerShape(14.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) { Text(if (armed) "ARMED ✓" else "⚡ ARM", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, softWrap = false) }
            if (armed && !airborne) {
                Button(
                    onClick = onTakeoff, enabled = linkUp,
                    modifier = Modifier.weight(1.7f).heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Navy),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) { Text("▸ TAKEOFF", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, softWrap = false) }
            } else {
                HoldButton(
                    label = if (airborne) "FLYING" else "HOLD 1.5s ▸ TAKEOFF",
                    holdMs = 1500L, enabled = linkUp && !airborne,
                    container = Green, content = Navy, modifier = Modifier.weight(1.7f), onHeld = onTakeoff
                )
            }
        }
        // v1.4.19: the cameraman strip. Same photo / video / angle controls as the manual controller, for either drone.
        if (linkUp) CameraStrip(cameraFamily, camRec, tiltBench, onPhoto, onRec, onTilt, onBench, Modifier.fillMaxWidth().padding(top = 6.dp), onMsg = onCaptureMsg)
        // Fleet 0.1.24: VISION CALIBRATE — the AI-layer calibration from the architect's
        // directive (a different function from CALIBRATE GYRO): verifies the feed and the
        // on-device detector, and sets the follow distance from the person in frame.
        if (linkUp) {
            val scope = rememberCoroutineScope()
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("AI VISION", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Button(
                    onClick = onCalibrate,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Amber)
                ) { Text("CALIBRATE GYRO", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        scope.launch {
                            val (lines, ratio) = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.calibrate()
                            if (ratio != null) com.aztlan.antigravity.data.follow.FollowMe.setTargetRatio(ratio)
                            onCaptureMsg(lines.joinToString(" "))
                        }
                    },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Cyan)
                ) { Text("VISION CALIBRATE", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onMic, modifier = Modifier.size(58.dp), colors = ButtonDefaults.buttonColors(containerColor = if (micOn) Cyan else Color(0xFF29416F), contentColor = Navy), shape = RoundedCornerShape(50)) { Icon(Icons.Default.Mic, "Microphone (hands-free)") }
            OutlinedTextField(value = command, onValueChange = onCommandChange, modifier = Modifier.weight(1f), singleLine = true, placeholder = { Text("Type command, e.g. Hold at waypoint 3", color = Color(0xFFFF9B9B)) }, trailingIcon = { TextButton(onClick = onSend) { Text("SEND", color = Cyan, fontWeight = FontWeight.Bold) } })
            Button(onClick = onSpeak, modifier = Modifier.size(58.dp), colors = ButtonDefaults.buttonColors(containerColor = if (speakEnabled) Cyan else Color(0xFF29416F), contentColor = Navy), shape = RoundedCornerShape(50)) { Icon(Icons.Default.VolumeUp, "Speak") }
        }
        Text(chatLog, color = Color(0xFFFF4E52), fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(start = 68.dp, top = 3.dp))
        if (missionText != null) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).background(Navy.copy(alpha = 0.55f), RoundedCornerShape(10.dp)).padding(10.dp)) {
                Text(missionText, color = Color.White, fontSize = 11.sp, maxLines = 9)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (missionRunning) {
                        Button(onClick = onAbortMission, colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) { Text("ABORT MISSION", fontWeight = FontWeight.Bold) }
                    } else {
                        Text("PILOT CONFIRM MISSION", color = Amber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = onRejectMission, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF29416F), contentColor = Color.White)) { Text("REJECT") }
                        Button(onClick = onConfirmMission, colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Navy)) { Text("CONFIRM") }
                    }
                }
            }
        }
        if (pendingAction != null) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PILOT CONFIRM: ${pendingAction.name.replace('_', ' ')}", color = Amber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.width(10.dp))
                Button(onClick = onRejectAction, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF29416F), contentColor = Color.White)) { Text("REJECT") }
                Button(onClick = onConfirmAction, colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Navy)) { Text("CONFIRM") }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier.width(150.dp)) {
    Column(modifier) {
        Text(label, color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Black-box screen: shown on the launch AFTER a crash, displaying the exact
 * stack trace CrashCatcher recorded, so the failure can be read and shared
 * instead of guessed at. "Clear & retry" wipes the box and tries the
 * dashboard again.
 */
@androidx.compose.runtime.Composable
private fun CrashReportScreen(crashText: String, onRetry: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF031033)) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text(
                "LAST CRASH — BLACK BOX",
                color = Color(0xFFFF4E52),
                fontSize = 18.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Screenshot this screen and send it to Merlin — it says exactly what broke.",
                color = Color(0xFFFF3B30),
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
            ) {
                Text(
                    crashText,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onRetry) { Text("CLEAR & RETRY") }
        }
    }
}


/** Big, fixed-height, full-label button for the safety strip. Text never wraps, padding is tiny so it cannot be crushed. */
@Composable
private fun SafetyButton(label: String, container: Color, content: Color, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        shape = RoundedCornerShape(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp)
    ) { Text(label, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, softWrap = false) }
}

/**
 * Press-and-HOLD button: it only fires after [holdMs] of continuous pressing, with a fill bar showing progress.
 * Letting go early (or sliding off) cancels. A stray tap can never trigger it.
 */
@Composable
private fun HoldButton(
    label: String, holdMs: Long, enabled: Boolean,
    container: Color, content: Color, modifier: Modifier, onHeld: () -> Unit
) {
    var progress by remember { mutableStateOf(0f) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onHeld)
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (enabled) container.copy(alpha = 0.30f) else Color(0xFF29416F).copy(alpha = 0.45f))
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        val start = System.currentTimeMillis()
                        while (true) {
                            val p = ((System.currentTimeMillis() - start).toFloat() / holdMs).coerceAtMost(1f)
                            progress = p
                            if (p >= 1f) { latest(); break }
                            delay(30)
                        }
                    }
                    tryAwaitRelease()
                    job.cancel()
                    progress = 0f
                })
            },
        contentAlignment = Alignment.Center
    ) {
        if (enabled) Box(Modifier.align(Alignment.CenterStart).fillMaxWidth(progress).height(52.dp).background(container)) // v1.4.26: was fillMaxHeight(), which stretched TAKEOFF to the whole screen when a drone was linked and pushed the mic / text box / speak row off screen
        Text(
            label, color = if (enabled) (if (progress > 0.5f) content else Color.White) else Color.Gray,
            fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, softWrap = false,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}
