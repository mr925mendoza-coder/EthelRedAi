package com.aztlan.antigravity.ui.dashboard

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.aztlan.antigravity.agentvision.app.VisionSensesControls
import com.aztlan.antigravity.data.bridge.BridgeClient
import com.aztlan.antigravity.data.bridge.BridgePlace
import com.aztlan.antigravity.data.bridge.FlightBridgeServer
import com.aztlan.antigravity.data.bridge.PhonePlace
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The dashboard's own palette — the same hex values as MasterDashboardActivity's
// Navy / NavyDeep / panel-blue / Red constants (those are file-private to that
// file, so the values are repeated here). Everything that opens inside the app
// wears these: no default-theme purple, no terminal green-on-black.
// v46 (Mar's ruling, 2026-12-06 18:58 PST): YELLOW IS RED — every amber/yellow
// lettering and accent in this Settings layer (DONE, section headers,
// selected-state buttons, field accents) is her red now; the SettingsAmber
// palette is gone.
internal val SettingsNavy = Color(0xFF06154C)
internal val SettingsNavyDeep = Color(0xFF031033)
internal val SettingsPanelBlue = Color(0xFF29416F)
internal val SettingsRed = Color(0xFFFF4E52)

/**
 * SETTINGS — the one settings home (Mar's one-interface ruling), in TWO
 * LAYERS (Mar's ruling 2026-12-06, sharpening his 2026-12-03 structure
 * rule: the panel never leaves the app; system doors only on explicit tap).
 *
 * LAYER 1 — HER OWN SETTINGS, THIS PANEL: everything specific to the app
 * itself — AGENT (engine + ELM/EGM + the one key), LINK (the phone linking
 * that used to live on a separate ladder console screen), AI VISION (her
 * senses — they are APP controls), BACKUP. There is no floating LINK
 * button, no AGENT pill and no rail AI VISION button anymore; settings
 * are given here, and then everything runs in the main interface.
 *
 * v45: this panel is NOT a dialog anymore. It is composed inline in the
 * dashboard, in the ACTIVITY's own composition, where the context IS the
 * activity. Through v44 the panel was an AlertDialog, whose
 * ContextThemeWrapper is the phone layer's context, not the app's — app
 * controls hosted in that wrapper were standing in the wrong layer, and
 * the VisionSenses cast crash (2026-12-06) was the symptom that surfaced
 * it. Closing the panel returns to the dashboard, which re-reads its
 * state (same pattern the old agent dialog used).
 *
 * LAYER 2 — PHONE-SETTINGS CONNECTIONS, DOORS ONLY: the labeled buttons
 * that leave the app for Android's own settings (Bluetooth pairing,
 * permission prompts, accessibility, overlay permission). They open on
 * Mar's explicit tap only — never on their own, never mid-flight — and
 * coming back lands here in the panel. No app controls live out there;
 * no system screens are composed in here. The two layers never mix.
 */
@Composable
fun SettingsPanel(
    repository: AiPreferenceRepository,
    flightMode: com.aztlan.antigravity.data.fleet.FlightMode,
    onFlightMode: (com.aztlan.antigravity.data.fleet.FlightMode) -> Unit,
    onAgentSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().background(SettingsNavyDeep)) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SETTINGS",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = SettingsRed)
                ) { Text("DONE") }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SettingsSectionHeader("AGENT")
                AgentSettingsContent(
                    repository = repository,
                    flightMode = flightMode,
                    onFlightMode = onFlightMode,
                    onSaved = onAgentSaved
                )
                SettingsSectionHeader("LINK")
                LinkSettingsContent(repository = repository)
                SettingsSectionHeader("COUNCIL")
                CouncilSettingsContent(repository = repository)
                SettingsSectionHeader("AI VISION")
                VisionSensesControls()
                VisionCalibrateRow()
                SettingsSectionHeader("BACKUP")
                BackupSettingsContent(repository = repository)
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(label: String) {
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = SettingsRed)
}

/**
 * The AI-layer calibration (same one the AI panel's VISION CALIBRATE button
 * runs): verifies the feed and the on-device detector, and sets the follow
 * distance from the person in frame. The gyro calibration stays on the
 * flight panels — it is not a setting.
 */
@Composable
private fun VisionCalibrateRow() {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                scope.launch {
                    val (lines, ratio) = com.aztlan.antigravity.data.vision.agent.LocalVisionAgent.calibrate()
                    if (ratio != null) com.aztlan.antigravity.data.follow.FollowMe.setTargetRatio(ratio)
                    note = lines.joinToString(" ")
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
        ) { Text("VISION CALIBRATE") }
    }
    if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
}

/**
 * LINK — the phone-linking controls from the old ladder console screen:
 * link state (ladder out + the ear), the bonded-device picker (tappable
 * rows — a Bluetooth name is never typed), PAIR IN SETTINGS, UNLINK.
 * It also renders Phone B's side of the duplex bridge: the flight phone's
 * streamed-back state (BridgeClient.peerState — lane, armed, flying,
 * battery, height, ladder floor, last applied command).
 * The bridge machinery itself (BridgeClient / FlightBridgeServer /
 * BridgeApply) is untouched; only the console screen is gone.
 *
 * v46: the FLIGHT PHONE MODES switches (SPEED / HEADLESS — a remote
 * CONTROLLER for the other phone) moved OUT of Settings to the AI
 * MANUAL controller layer, where the other manual controls live
 * (Mar's ruling, 2026-12-06 19:13 PST). LINK keeps link state +
 * labeled doors only — plus the MERLIN NODE switch below, which is
 * state + a door, and so belongs here: the node is Merlin's door
 * into the app (MLM's channel), ships DISABLED, and Mar enables it
 * here. Its configuration (node id + this switch) is the node's own
 * compartment in the drawer.
 */
@SuppressLint("MissingPermission")
@Composable
private fun LinkSettingsContent(repository: AiPreferenceRepository) {
    val context = LocalContext.current
    var ladderStatus by remember {
        mutableStateOf(if (BridgeClient.connected) "linked out" else "not linked out")
    }
    val ear by FlightBridgeServer.state.collectAsState()
    // This phone's place in the bridge chain (BridgePlace) — displayed here,
    // set in the AI MANUAL layer. One source of truth: the same state the
    // layer's PHONE A / PHONE B buttons write.
    val place by BridgePlace.place.collectAsState()
    var earAlive by remember { mutableStateOf(FlightBridgeServer.linkAlive()) }
    var devices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var btOff by remember { mutableStateOf(false) }
    var listNote by remember { mutableStateOf("") }
    // Phone B's window into Phone A: the flight phone streams its state back
    // over the same socket (BridgeClient.peerState, ~every 500 ms). Seeded
    // from the client's current value, fed live by onPeerState below, and
    // re-synced by the 1 s poll so a disconnect (which clears it silently)
    // drops the display back to "no state yet".
    var peer by remember { mutableStateOf(BridgeClient.peerState) }
    // v46: the Merlin Node's switch + state (its own drawer compartment).
    var nodeEnabled by remember { mutableStateOf(repository.nodeEnabled()) }
    var nodeLine by remember { mutableStateOf(com.aztlan.antigravity.data.node.MerlinNode.statusLine()) }

    fun refreshDevices() {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bm?.adapter
        if (adapter == null) {
            devices = emptyList(); btOff = false
            listNote = "No Bluetooth on this phone."
            return
        }
        if (!adapter.isEnabled) {
            devices = emptyList(); btOff = true; listNote = ""
            return
        }
        btOff = false
        val bonded = try { adapter.bondedDevices?.toList() ?: emptyList() } catch (_: Exception) { emptyList() }
        devices = bonded
        listNote = if (bonded.isEmpty())
            "No paired phones yet — tap PAIR IN SETTINGS, pair the other phone there, then come back."
        else ""
    }

    // v45 (Layer 2 discipline): the Bluetooth permission prompt is a door
    // out of the app -- it opens on Mar's tap only, never on its own when
    // this section composes. Until he taps ALLOW BLUETOOTH, the section
    // says what is missing instead of asking by itself.
    var btPermissionNeeded by remember { mutableStateOf(false) }
    val btPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        btPermissionNeeded = false
        refreshDevices()
    }
    LaunchedEffect(Unit) { BridgePlace.load(context) } // idempotent; the dashboard loads it too
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            btPermissionNeeded = true
            listNote = "Bluetooth permission is not granted yet — tap ALLOW BLUETOOTH and Android will ask."
        } else refreshDevices()
    }
    // The console refreshed its ear line once a second; linkAlive() is time-based, so do the same.
    LaunchedEffect(Unit) {
        while (true) {
            earAlive = FlightBridgeServer.linkAlive()
            peer = BridgeClient.peerState
            nodeLine = com.aztlan.antigravity.data.node.MerlinNode.statusLine()
            delay(1000)
        }
    }
    DisposableEffect(Unit) {
        BridgeClient.onStatus = { msg -> ladderStatus = msg }
        BridgeClient.onPeerState = { pkt -> peer = pkt }
        onDispose { BridgeClient.onStatus = null; BridgeClient.onPeerState = null }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Same app on both phones. This phone can be her seat: pick the other phone and talk.")
        Text(
            when (place) {
                PhonePlace.PHONE_A -> "place: PHONE A — this phone is on the drone (the applier). Set in the AI MANUAL layer."
                PhonePlace.PHONE_B -> "place: PHONE B — this phone commands the phone on the drone. Set in the AI MANUAL layer."
                PhonePlace.UNSET -> "place: not set — pick PHONE A or PHONE B in the AI MANUAL layer (rail)."
            },
            fontWeight = FontWeight.Bold
        )
        Text("ladder: $ladderStatus")
        Text(
            "ear: listening=${ear.listening} · linked=${ear.linked}" +
                (if (ear.peerName.isNotBlank()) " (${ear.peerName})" else "") +
                " · packets=${ear.packets} · alive=$earAlive — ${ear.note}"
        )
        Text("LINK OUT (this phone = the ladder) — pick the other phone:", fontWeight = FontWeight.Bold)
        if (btOff) {
            Text("Bluetooth is off — turn it on, then pick again.")
            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            ) {
                Text("TURN BLUETOOTH ON")
            }
        }
        if (listNote.isNotEmpty()) Text(listNote)
        if (btPermissionNeeded) {
            Button(
                onClick = { btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            ) { Text("ALLOW BLUETOOTH") }
        }
        devices.forEach { d ->
            Button(
                onClick = { BridgeClient.connect(context, d) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            ) {
                Text("📱 ${d.name ?: d.address}")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { refreshDevices() },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            ) { Text("PICK THE OTHER PHONE") }
            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            ) { Text("PAIR IN SETTINGS") }
            Button(
                onClick = { BridgeClient.disconnect() },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            ) { Text("UNLINK") }
        }
        Text("FLIGHT PHONE — her state, streamed back over the link:", fontWeight = FontWeight.Bold)
        val p = peer
        if (p == null) {
            Text("no state yet — link out to the flight phone and her state streams back here.")
        } else {
            Text(
                "lane=${p.lane} · drone=${if (p.connected) "linked" else "not linked"}" +
                    " · armed=${p.armed} · flying=${p.flying}"
            )
            Text(
                "battery=${if (p.batteryPercent >= 0) "${p.batteryPercent}%" else "—"}" +
                    " · height=${p.heightCm} cm" +
                    " · floor=${p.floor.ifBlank { "—" }}" +
                    " · last=${p.lastCmd.ifBlank { "—" }}"
            )
            if (p.note.isNotBlank()) Text(p.note)
        }
        Text(
            "Flight phone modes (speed / headless) are a controller — they live on the " +
                "AI MANUAL layer now, not in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.75f)
        )
        Text(
            "The ear is already listening on this phone; link out only if THIS phone is the ladder.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.75f)
        )
        // v46 THE MERLIN NODE — state + a door, which is what LINK
        // holds. The node ships OFF; this switch is the only way it
        // wakes. MLM (Settings → AGENT) is the seat it serves.
        Text("MERLIN NODE — Merlin's door (the MLM seat's channel):", fontWeight = FontWeight.Bold)
        Text(
            "node: ${repository.nodeId()} · discrete commands only — sticks never ride the node.",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val next = !nodeEnabled
                    repository.setNodeEnabled(next)
                    nodeEnabled = next
                    if (next) com.aztlan.antigravity.data.node.MerlinNode.start(context)
                    else com.aztlan.antigravity.data.node.MerlinNode.stop()
                    nodeLine = com.aztlan.antigravity.data.node.MerlinNode.statusLine()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (nodeEnabled) SettingsRed else SettingsPanelBlue,
                    contentColor = Color.White
                )
            ) { Text(if (nodeEnabled) "MERLIN NODE: ON" else "MERLIN NODE: OFF") }
        }
        Text(nodeLine, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * COUNCIL — the five ears (v47; Mar's design, 2026-12-06: "an
 * ear for each teacher — even itself is a teacher", and
 * "everybody needs ears and a mouth"). Each teacher channel —
 * MERLIN, GEMINI, MIRIL, RESIDENT, SELF — shows its ear state
 * (open / MUTED), its availability in words (the base channels
 * state UNAVAILABLE until the base actually speaks — nothing is
 * faked), and its mute switch, which writes the council
 * compartment of the drawer. Below the ears, the BIG SANDBOX's
 * newest deliberation entries: the shared room where the
 * council talks. The sandbox is walled off from the flight line
 * in code — entries leave it only through the learn gate or the
 * apply gate; this panel only reads it.
 */
@Composable
private fun CouncilSettingsContent(repository: AiPreferenceRepository) {
    val context = LocalContext.current
    var lines by remember { mutableStateOf(com.aztlan.antigravity.data.council.Council.surfaceLines(context)) }
    var tail by remember { mutableStateOf(com.aztlan.antigravity.data.council.Council.sandboxTail(context, 8)) }
    var ears by remember {
        mutableStateOf(
            com.aztlan.antigravity.data.council.CouncilChannels.ALL.associateWith { repository.councilEarOpen(it) }
        )
    }
    fun refresh() {
        lines = com.aztlan.antigravity.data.council.Council.surfaceLines(context)
        tail = com.aztlan.antigravity.data.council.Council.sandboxTail(context, 8)
        ears = com.aztlan.antigravity.data.council.CouncilChannels.ALL
            .associateWith { repository.councilEarOpen(it) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(2000)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Five ears, one per teacher. A muted ear files nothing — its teacher's words " +
                "wait, unheard, until you open it again. Availability is stated, never faked: " +
                "Miril and the Resident read UNAVAILABLE until the base actually speaks."
        )
        com.aztlan.antigravity.data.council.CouncilChannels.ALL.forEachIndexed { index, channel ->
            Text(lines.getOrNull(index) ?: channel, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val next = !(ears[channel] ?: true)
                        repository.setCouncilEarOpen(channel, next)
                        refresh()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ears[channel] == true) SettingsPanelBlue else SettingsRed,
                        contentColor = Color.White
                    )
                ) { Text(if (ears[channel] == true) "$channel EAR: OPEN" else "$channel EAR: MUTED") }
            }
        }
        Text("THE BIG SANDBOX — the council's room (newest last):", fontWeight = FontWeight.Bold)
        if (tail.isEmpty()) {
            Text(
                "The sandbox is empty — no deliberation has been filed yet. Talk in here " +
                    "can shake the walls; the flight line feels nothing.",
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            tail.forEach { line -> Text(line, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/**
 * BACKUP — the memory bundle's home (v44): her books ARE the
 * model, and this section is where Mar connects the two cloud
 * targets the automatic backup ships the bundle to — Firebase
 * Cloud Storage (her long arm) and his own Google Drive
 * (drive.file scope only). Nothing here is pre-filled or
 * invented: a target he has not connected reads "not configured"
 * and the backup worker says exactly that and succeeds quietly.
 *
 * The Drive OAuth token is never typed, pasted or stored: the
 * account's email is all that is saved, and the token is minted
 * at runtime by GoogleAuthUtil on each run (DriveTokenSource).
 * APPROVE GOOGLE ACCESS runs that mint once here so Google's
 * consent prompt happens in front of Mar, not inside a worker.
 *
 * RESTORE MY BOOK downloads the newest bundle and hands it to
 * the Shadow — which restores ONLY into an empty book and
 * refuses a living one in words (the restore law).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BackupSettingsContent(repository: AiPreferenceRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val statusStore = remember { com.aztlan.antigravity.data.backup.BackupStatusStore(context) }
    var fbProject by remember { mutableStateOf(repository.firebaseProjectId() ?: "") }
    var fbApp by remember { mutableStateOf(repository.firebaseAppId() ?: "") }
    var fbKey by remember { mutableStateOf(repository.firebaseApiKey() ?: "") }
    var fbBucket by remember { mutableStateOf(repository.firebaseBucket() ?: "") }
    var googleAccount by remember { mutableStateOf(repository.googleAccount() ?: "") }
    var statusLine by remember { mutableStateOf(statusStore.lastLine()) }
    var note by remember { mutableStateOf("") }

    val fieldColors = androidx.compose.material3.TextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        focusedLabelColor = SettingsRed,
        unfocusedLabelColor = Color.White.copy(alpha = 0.75f),
        focusedIndicatorColor = SettingsRed,
        unfocusedIndicatorColor = SettingsPanelBlue,
        cursorColor = SettingsRed
    )
    val buttonColors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Her learned book, verified models, shelf and run recipes pack into ONE memory bundle " +
                "and upload automatically (Wi-Fi, ~every 6 hours and after she learns something) to both " +
                "targets you connect here. The bundle is the distilled model — lose the phone, restore the book.",
            style = MaterialTheme.typography.bodySmall
        )
        Text("FIREBASE CLOUD STORAGE", fontWeight = FontWeight.Bold)
        androidx.compose.material3.TextField(
            value = fbProject, onValueChange = { fbProject = it },
            label = { Text("Firebase project ID") }, colors = fieldColors,
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        androidx.compose.material3.TextField(
            value = fbApp, onValueChange = { fbApp = it },
            label = { Text("Firebase app ID") }, colors = fieldColors,
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        androidx.compose.material3.TextField(
            value = fbKey, onValueChange = { fbKey = it },
            label = { Text("Firebase API key") }, colors = fieldColors,
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
        )
        androidx.compose.material3.TextField(
            value = fbBucket, onValueChange = { fbBucket = it },
            label = { Text("Storage bucket (…appspot.com)") }, colors = fieldColors,
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Text("GOOGLE DRIVE (your own Drive, drive.file scope only)", fontWeight = FontWeight.Bold)
        androidx.compose.material3.TextField(
            value = googleAccount, onValueChange = { googleAccount = it },
            label = { Text("Google account email") }, colors = fieldColors,
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Text(
            "The bundle lands in Drive under EthelRedAi → Backups. No token is stored — " +
                "access is minted from this account at backup time.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.75f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    repository.saveFirebaseBackupConfig(fbProject, fbApp, fbKey, fbBucket)
                    repository.saveGoogleAccount(googleAccount)
                    // v46: the save is PROVEN in this session (read-back
                    // in the drawer, main process) — and the standing
                    // periodic run is re-armed with the fresh snapshot,
                    // so what Mar just saved is what the worker ships.
                    val proven = repository.firebaseBackupConfigVerified(fbProject, fbApp, fbKey, fbBucket) &&
                        (repository.googleAccount() ?: "") == googleAccount.trim()
                    com.aztlan.antigravity.data.backup.BackupScheduler.schedulePeriodic(context)
                    note = if (proven) {
                        "Backup settings saved — and read back from the drawer in this session: saved."
                    } else {
                        "Backup settings saved, but the read-back did not match — save again; if it persists, the drawer's store is failing."
                    }
                    statusLine = statusStore.lastLine()
                },
                colors = buttonColors
            ) { Text("SAVE BACKUP SETTINGS") }
            Button(
                onClick = {
                    repository.saveGoogleAccount(googleAccount)
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val line = try {
                            val source = com.aztlan.antigravity.data.backup.DriveTokenSource(
                                context, googleAccount.trim()
                            )
                            source.token()
                            "Google access approved — Drive backup is live for ${googleAccount.trim()}."
                        } catch (e: com.google.android.gms.auth.UserRecoverableAuthException) {
                            try {
                                context.startActivity(
                                    e.intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                            }
                            "Approve access in Google's prompt, then tap APPROVE GOOGLE ACCESS again."
                        } catch (e: Throwable) {
                            "Google access not approved yet: ${e.message}"
                        }
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { note = line }
                    }
                },
                colors = buttonColors
            ) { Text("APPROVE GOOGLE ACCESS") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    com.aztlan.antigravity.data.backup.BackupScheduler.enqueueNow(context)
                    note = "Backup queued — it packs her book and ships the bundle to every connected target."
                },
                colors = buttonColors
            ) { Text("BACK UP NOW") }
            Button(
                onClick = {
                    note = "Restoring…"
                    Thread {
                        val (landed, line) =
                            com.aztlan.antigravity.data.backup.BookRestore.downloadBundle(
                                context, repository.backupConfig()
                            )
                        val out = if (!landed) {
                            line
                        } else {
                            val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
                            request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_RESTORE_BOOK
                            val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
                                com.aztlan.antigravity.data.dolls.DollPayloads.MSG_RESTORE_BOOK, request
                            )
                            line + "\n" + (reply?.joined()
                                ?: "The Shadow doll is down — its keeper is resurrecting it. The bundle stands by; tap RESTORE MY BOOK again.")
                        }
                        scope.launch(kotlinx.coroutines.Dispatchers.Main) { note = out }
                    }.apply { isDaemon = true; name = "settings-restore" }.start()
                },
                colors = buttonColors
            ) { Text("RESTORE MY BOOK") }
        }
        Text(statusLine, style = MaterialTheme.typography.bodySmall)
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
    }
}
