package com.aztlan.antigravity.ui.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aztlan.antigravity.data.brain.Brain
import com.aztlan.antigravity.data.brain.BrainPlug
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.aztlan.antigravity.ui.SupportedAiEngine

/**
 * The AGENT settings: engine selection + the one Gemini key.
 *
 * This used to be its own dialog (opened from the rail
 * SETTINGS button and the top-right AGENT pill). Mar's one-interface ruling:
 * settings live in SETTINGS, so the same content — same repository, same
 * save behavior — is now the AGENT section of the dashboard SettingsPanel.
 * The Save button below runs exactly what the old dialog's Save ran.
 *
 * v40 adds the ELM / EGM brain toggle + brain status to this same
 * section (Mar's naming, 2026-12-06): ELM = EthelRedAi Local Model,
 * EGM = EthelRedAi Gemini Model. No new screens — the toggle lives
 * here, in her one settings home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentSettingsContent(
    repository: AiPreferenceRepository,
    flightMode: com.aztlan.antigravity.data.fleet.FlightMode = com.aztlan.antigravity.data.fleet.FlightMode.SOLO,
    onFlightMode: (com.aztlan.antigravity.data.fleet.FlightMode) -> Unit = {},
    onSaved: () -> Unit = {}
) {
    var engine by remember { mutableStateOf(repository.getSelectedEngine()) }
    // v46 THE KEY FIELD HAZARD (Mar's field report, 2026-12-06
    // 18:56 PST): the field NEVER pre-loads the stored key. Through
    // v45 it opened holding the live key as editable text — one
    // stray tap could delete or corrupt it. From v46 the field
    // starts EMPTY, always; the saved state is shown as WORDS
    // below it, and Save clears the field.
    var keyText by remember { mutableStateOf("") }
    var keySaved by remember { mutableStateOf(repository.getActiveApiKey() != null) }
    var keyNote by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    // Dashboard palette on the panel's navy: white words, red focus, panel-blue rest.
    val fieldColors = TextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        focusedLabelColor = SettingsRed,
        unfocusedLabelColor = Color.White.copy(alpha = 0.75f),
        focusedIndicatorColor = SettingsRed,
        unfocusedIndicatorColor = SettingsPanelBlue,
        cursorColor = SettingsRed,
        focusedPlaceholderColor = Color.White.copy(alpha = 0.5f),
        unfocusedPlaceholderColor = Color.White.copy(alpha = 0.5f),
        focusedTrailingIconColor = Color.White,
        unfocusedTrailingIconColor = Color.White.copy(alpha = 0.75f)
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Fleet 0.1.19: flight mode. Takes effect at once (no Save needed).
        // Dashboard palette (SettingsPanel.kt): the selected mode wears the
        // dashboard's amber-with-navy, the other its panel blue with white.
        Text("Flight mode")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val solo = flightMode == com.aztlan.antigravity.data.fleet.FlightMode.SOLO
            val selectedColors = ButtonDefaults.buttonColors(containerColor = SettingsRed, contentColor = SettingsNavy)
            val idleColors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            if (solo) Button(onClick = {}, colors = selectedColors) { Text("SOLO PILOT") }
            else Button(onClick = { onFlightMode(com.aztlan.antigravity.data.fleet.FlightMode.SOLO) }, colors = idleColors) { Text("SOLO PILOT") }
            if (!solo) Button(onClick = {}, colors = selectedColors) { Text("FLEET") }
            else Button(onClick = { onFlightMode(com.aztlan.antigravity.data.fleet.FlightMode.FLEET) }, colors = idleColors) { Text("FLEET") }
        }
        Text(
            if (flightMode == com.aztlan.antigravity.data.fleet.FlightMode.SOLO)
                "One drone, on whichever lane is connected (Wi-Fi UAV, KY or Tello)."
            else "Four node tabs and the orchestrator. Only node 1 has a radio today.",
            color = Color.White.copy(alpha = 0.75f)
        )
        // The brain toggle — THREE seats from v46 (Mar's MLM order,
        // 2026-12-06 20:15 PST): ELM / EGM / MLM, one selector, one
        // discipline. Takes effect at once (no Save needed) — same
        // pattern as flight mode above. ELM = EthelRedAi Local
        // Model: her two bundled local brains (Function Gemma
        // dispatcher + Gemma 3 270M talker), no key, no network.
        // EGM = EthelRedAi Gemini Model: Gemini 3.5 Flash Lite (the
        // key below is EGM's). MLM = Merlin, through the Merlin
        // Node: selecting it puts Merlin in the agent seat, and his
        // commands arrive over the node and pass the same gates.
        // The law: the button Mar presses IS the brain — ELM never
        // uses Gemini, an unreachable EGM answers with an explicit
        // UNAVAILABLE statement, and MLM never falls back to either
        // brain: node off or unconnected is stated, never swapped.
        var brainMode by remember { mutableStateOf(repository.getBrainMode()) }
        Text("Brain")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val brainSelectedColors = ButtonDefaults.buttonColors(containerColor = SettingsRed, contentColor = SettingsNavy)
            val brainIdleColors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
            com.aztlan.antigravity.data.brain.ElmRouter.AGENT_SEATS.forEach { seat ->
                if (brainMode == seat) Button(onClick = {}, colors = brainSelectedColors) { Text(seat.name) }
                else Button(
                    onClick = { brainMode = seat; repository.setBrainMode(seat) },
                    colors = brainIdleColors
                ) { Text(seat.name) }
            }
        }
        Text(
            when (brainMode) {
                com.aztlan.antigravity.data.brain.ElmMode.ELM ->
                    "ELM — EthelRedAi Local Model: her two bundled brains answer and dispatch on this phone. No key, no network. Gemini is never used in ELM."
                com.aztlan.antigravity.data.brain.ElmMode.EGM ->
                    "EGM — EthelRedAi Gemini Model: Gemini 3.5 Flash Lite answers (the key below is EGM's). If Gemini is unreachable, Ethel says UNAVAILABLE — she never silently swaps in a local brain."
                com.aztlan.antigravity.data.brain.ElmMode.MLM -> {
                    val nodeOn = repository.nodeEnabled()
                    val nodeLive = nodeOn && com.aztlan.antigravity.data.node.MerlinNode.connected()
                    when {
                        nodeLive -> "MLM — Merlin holds the agent seat through the Merlin Node (live). His commands arrive over the node and pass the same gates as any brain's."
                        nodeOn -> "MLM — Merlin's seat, but the Merlin Node is not connected yet (it is fed by the Firebase card in BACKUP and needs a network). MLM states its unavailability — ELM/EGM are never substituted."
                        else -> "MLM — Merlin's seat, but the Merlin Node is OFF. Turn it on with the MERLIN NODE switch in Settings → LINK. Until then MLM states its unavailability — ELM/EGM are never substituted."
                    }
                }
            },
            color = Color.White.copy(alpha = 0.75f)
        )
        // Her brain status, in words: the mode, both bundled models,
        // the crash guard, and EGM reachability (BrainStatusReport).
        val brainContext = androidx.compose.ui.platform.LocalContext.current
        var brainStatusTick by remember { mutableStateOf(0) }
        val brainStatusText = remember(brainMode, brainStatusTick) {
            com.aztlan.antigravity.data.brain.BrainRoute.brainStatus(brainContext)
        }
        Text(brainStatusText, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
        Button(
            onClick = { brainStatusTick++ },
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
        ) { Text("Refresh brain status") }
        ExposedDropdownMenuBox(expanded = menuOpen, onExpandedChange = { menuOpen = it }) {
            OutlinedTextField(
                value = engine.label, onValueChange = {}, readOnly = true,
                label = { Text("AI Engine") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuOpen) },
                colors = fieldColors,
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                SupportedAiEngine.values().forEach { candidate ->
                    DropdownMenuItem(
                        text = { Text(candidate.label, color = SettingsNavy) },
                        onClick = { engine = candidate; menuOpen = false }
                    )
                }
            }
        }
        OutlinedTextField(
            value = keyText, onValueChange = { keyText = it },
            label = { Text("Gemini API key (the one key for everything)") },
            placeholder = { Text(if (keySaved) "Key saved — paste only to replace" else "Paste your Gemini key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )
        // The saved state as WORDS — never as the key itself in an
        // editable field (the v46 hazard fix, above).
        Text(
            if (keySaved) "Key saved — paste only to replace. The field never holds the saved key."
            else "No key saved yet — EGM and Teach need one; ELM does not.",
            style = MaterialTheme.typography.bodySmall
        )
        if (keyNote.isNotEmpty()) Text(keyNote, style = MaterialTheme.typography.bodySmall)
        val used by com.aztlan.antigravity.data.gemini.GeminiUsage.state.collectAsState()
        Text(used.line(), style = MaterialTheme.typography.bodySmall)
        Button(
            onClick = {
                repository.saveSelectedEngine(engine)
                if (keyText.isNotBlank()) {
                    // v46: save, PROVE the read-back in this same
                    // session, then clear the field — the end of
                    // the force-stop workaround and of the exposed
                    // key sitting in the field.
                    val proven = repository.saveApiKeyVerified(engine, keyText)
                    keySaved = repository.getActiveApiKey() != null
                    keyNote = if (proven) {
                        "Key saved — read back from the drawer and proven in this session. EGM can use it now, no restart."
                    } else {
                        "The key did not read back after saving — save again; if it persists, the drawer's store is failing."
                    }
                    keyText = ""
                } else {
                    keyNote = if (keySaved) "Key unchanged — the field was empty, so the saved key stands."
                        else "Nothing saved — the field was empty and no key is saved yet."
                }
                BrainPlug.active = Brain.GEMINI
                onSaved()
            },
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPanelBlue, contentColor = Color.White)
        ) { Text("Save") }
    }
}
