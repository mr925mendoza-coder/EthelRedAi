package com.aztlan.antigravity.agentvision.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.aztlan.antigravity.agentvision.core.CaptureBus

/**
 * Her senses: the vision / hearing switches (phone camera eye, screen eye,
 * screen text, tap-and-type, continuous voice, floating bubble) plus the
 * camera preview. One implementation, two homes: the Ai Super Vision screen
 * (AppScreen) and SETTINGS → AI VISION on the dashboard. The switches only
 * decide what she can see and hear; the one EthelRed on the dashboard answers.
 */
@Composable
fun VisionSensesControls() {
    val ctx = LocalContext.current
    // v45: the owner comes from the composition, never from a cast of the
    // context. This composable's second home is SETTINGS -> AI VISION, an
    // AlertDialog -- there LocalContext is the dialog's ContextThemeWrapper,
    // which is NOT a LifecycleOwner, and the old cast of ctx to
    // LifecycleOwner crashed the whole Settings panel the moment it
    // composed (Mar's phone,
    // 2026-12-06 16:39 PST). LocalLifecycleOwner resolves the hosting
    // activity's owner in both homes (AppScreen and the Settings panel,
    // which v45 hosts in the Activity's own composition -- see
    // SettingsPanel). The androidx.compose.ui.platform local is the one
    // this tree's Compose UI carries; the androidx.lifecycle.compose
    // local does not exist in the pinned lifecycle-runtime-compose
    // 2.7.0 (verified against the real AAR).
    val owner = LocalLifecycleOwner.current
    val camOn by CaptureBus.cameraActive.collectAsState()
    val scrOn by CaptureBus.screenActive.collectAsState()
    val bubbleOn by CaptureBus.bubbleActive.collectAsState()
    val a11yOn by CaptureBus.interactionConnected.collectAsState()
    val readOn by AgentRuntime.interactionEnabled.collectAsState()
    val actOn by AgentRuntime.actionsEnabled.collectAsState()
    val continuousVoiceOn by AgentRuntime.continuousVoiceEnabled.collectAsState()

    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var awaitOverlayPermission by remember { mutableStateOf(false) }
    var awaitAccessibilityEnable by remember { mutableStateOf(false) }
    val currentAwaitOverlayPermission by rememberUpdatedState(awaitOverlayPermission)

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) AgentRuntime.startCamera(ctx, owner, previewView)
        else AgentRuntime.reportStatus("Camera permission was denied.")
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) AgentRuntime.startContinuousVoice(ctx)
        else AgentRuntime.reportStatus("Microphone permission was denied; continuous voice stays off.")
    }
    val projectionConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val consentData = result.data
        if (result.resultCode == Activity.RESULT_OK && consentData != null) {
            AgentRuntime.startScreen(ctx, result.resultCode, consentData)
        } else AgentRuntime.reportStatus("Screen sharing was not started. Approve Android's screen-capture prompt to share the display.")
    }

    LaunchedEffect(a11yOn, awaitAccessibilityEnable) {
        if (awaitAccessibilityEnable && a11yOn) {
            AgentRuntime.interactionEnabled.value = true
            awaitAccessibilityEnable = false
            AgentRuntime.reportStatus("Screen reading is on. EthelRed gets the text on your screen as context. She does not tap or type.")
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && currentAwaitOverlayPermission) {
                awaitOverlayPermission = false
                if (Settings.canDrawOverlays(ctx)) FloatingBubbleService.start(ctx)
                else AgentRuntime.reportStatus("Overlay permission was not granted; the floating bubble remains off.")
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Status("Phone camera", camOn, Modifier.weight(1f))
        Status("Screen picture", scrOn, Modifier.weight(1f))
        Status("Screen text", readOn && a11yOn, Modifier.weight(1f))
    }

    // The dashboard's palette (navy card, white words) — these controls wear the
    // app's colors in both their homes, never the old vision purple.
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF06154C), contentColor = Color.White)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Her senses", style = MaterialTheme.typography.titleMedium)
            ToggleRow("Phone camera eye", camOn) { enabled ->
                if (!enabled) AgentRuntime.stopCamera()
                else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    AgentRuntime.startCamera(ctx, owner, previewView)
                } else cameraPermission.launch(Manifest.permission.CAMERA)
            }
            ToggleRow("Screen eye (share the display)", scrOn) { enabled ->
                if (!enabled) AgentRuntime.stopScreen(ctx)
                else {
                    val manager = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    projectionConsent.launch(manager.createScreenCaptureIntent())
                }
            }
            ToggleRow("Read screen text (context only, never taps)", readOn && a11yOn) { enabled ->
                if (!enabled) {
                    awaitAccessibilityEnable = false
                    AgentRuntime.interactionEnabled.value = false
                } else if (a11yOn) {
                    AgentRuntime.interactionEnabled.value = true
                } else {
                    awaitAccessibilityEnable = true
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            ToggleRow("Let her tap and type (say \"tap Play\", \"go back\", \"type hello\")", actOn && a11yOn) { enabled ->
                if (!enabled) AgentRuntime.actionsEnabled.value = false
                else if (a11yOn) { AgentRuntime.interactionEnabled.value = true; AgentRuntime.actionsEnabled.value = true }
                else {
                    awaitAccessibilityEnable = true
                    AgentRuntime.actionsEnabled.value = true
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            ToggleRow("Continuous voice input (microphone)", continuousVoiceOn) { enabled ->
                if (!enabled) AgentRuntime.stopContinuousVoice(ctx)
                else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    AgentRuntime.startContinuousVoice(ctx)
                } else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            }
            ToggleRow("Floating eye bubble", bubbleOn) { enabled ->
                if (!enabled) {
                    awaitOverlayPermission = false
                    FloatingBubbleService.stop(ctx)
                } else if (Settings.canDrawOverlays(ctx)) FloatingBubbleService.start(ctx)
                else {
                    awaitOverlayPermission = true
                    ctx.startActivity(Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:${ctx.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            Text(
                if (continuousVoiceOn) "Listening with a visible microphone notification. It pauses while she speaks."
                else "Voice and typed words both go to the same EthelRed.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    Text(if (camOn) "Camera preview" else "Camera preview appears when the phone camera eye is on.", style = MaterialTheme.typography.labelMedium)
    AndroidView(
        factory = { viewContext -> PreviewView(viewContext).also { previewView = it } },
        modifier = Modifier.fillMaxWidth().height(if (camOn) 170.dp else 1.dp).alpha(if (camOn) 1f else 0f),
    )
}

@Composable
private fun Status(label: String, on: Boolean, modifier: Modifier = Modifier) {
    Text(
        "● $label ${if (on) "ON" else "OFF"}",
        modifier = modifier,
        maxLines = 1,
        color = if (on) Color(0xFF28E85C) else Color.Gray,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF28E85C),
                checkedBorderColor = Color(0xFF28E85C),
                uncheckedThumbColor = Color(0xFFB0BEC5),
                uncheckedTrackColor = Color(0xFF29416F),
                uncheckedBorderColor = Color(0xFF29416F)
            )
        )
    }
}
