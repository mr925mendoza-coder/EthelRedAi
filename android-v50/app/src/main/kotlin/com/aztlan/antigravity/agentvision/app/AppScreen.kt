package com.aztlan.antigravity.agentvision.app

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aztlan.antigravity.data.brain.EthelRedBus

/**
 * Ai Super Vision = EthelRed's EYES and EARS, not a second agent.
 * One brain (Gemini 3.5 Flash Lite, the one key saved under AGENT on the dashboard) answers on the dashboard.
 * These switches only decide what she can see (phone camera, screen) and hear (continuous voice).
 * The same senses switches also live in SETTINGS → AI VISION on the dashboard (VisionSensesControls).
 */
@Composable
fun AppScreen() {
    val ctx = LocalContext.current
    val chat by AgentRuntime.chat.collectAsState()
    val herLine by EthelRedBus.lastLine.collectAsState()

    var input by remember { mutableStateOf("") }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (spoken.isNotBlank()) AgentRuntime.sendUserText(spoken)
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("EthelRed · eyes and ears", style = MaterialTheme.typography.headlineSmall)
        Text(
            "One agent: Gemini 3.5 Flash Lite, using the one key saved under AGENT on the dashboard. " +
                "Switch an eye on here, then ask her on the dashboard (\"what do you see on my phone camera?\", \"read my screen\").",
            style = MaterialTheme.typography.bodyMedium,
        )

        VisionSensesControls()

        Text("EthelRed", style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 190.dp).verticalScroll(rememberScrollState()).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(herLine.ifBlank { "Her answers show here and are spoken from the dashboard." }, style = MaterialTheme.typography.bodyMedium)
                chat.lastOrNull { it.role == "system" || it.role == "error" }?.let {
                    Text(it.text, style = MaterialTheme.typography.bodySmall, color = if (it.role == "error") Color(0xFFFF4E52) else Color.Unspecified)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                label = { Text("Ask EthelRed") },
            )
            TextButton(onClick = {
                try {
                    speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to EthelRed"))
                } catch (_: Exception) {
                    AgentRuntime.reportStatus("Android speech recognition is unavailable. Type a message instead.")
                }
            }) { Text("Talk") }
            Button(onClick = {
                if (input.isNotBlank()) {
                    AgentRuntime.sendUserText(input.trim())
                    input = ""
                }
            }) { Text("Send") }
        }
        val used by com.aztlan.antigravity.data.gemini.GeminiUsage.state.collectAsState()
        Text(used.line(), style = MaterialTheme.typography.labelMedium)
        Text("Pictures stay on this phone. Only when you ask her to look is one small still sent, with the same Gemini key.", style = MaterialTheme.typography.bodySmall)
        Button(
            onClick = { AgentRuntime.stopAll(ctx) },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3121B)),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("STOP ALL EYES AND EARS") }
        Spacer(Modifier.height(24.dp))
    }
}
