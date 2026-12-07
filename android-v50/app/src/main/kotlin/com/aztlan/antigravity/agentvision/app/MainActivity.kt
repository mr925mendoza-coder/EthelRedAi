package com.aztlan.antigravity.agentvision.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

// The app palette — the same hex values as the dashboard's Navy / NavyDeep /
// panel-blue / Amber / Green / Red constants. Every interface that opens in
// the app wears these; the default Material dark scheme (purple) never did.
private val AgentVisionScheme = ColorScheme(
    primary = Color(0xFF29416F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF29416F),
    onPrimaryContainer = Color.White,
    inversePrimary = Color(0xFFFFB83D),
    secondary = Color(0xFFFFB83D),
    onSecondary = Color(0xFF031033),
    secondaryContainer = Color(0xFF29416F),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF28E85C),
    onTertiary = Color(0xFF031033),
    tertiaryContainer = Color(0xFF29416F),
    onTertiaryContainer = Color.White,
    background = Color(0xFF031033),
    onBackground = Color.White,
    surface = Color(0xFF06154C),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF29416F),
    onSurfaceVariant = Color.White,
    surfaceTint = Color(0xFF29416F),
    inverseSurface = Color.White,
    inverseOnSurface = Color(0xFF031033),
    error = Color(0xFFFF4E52),
    onError = Color.White,
    errorContainer = Color(0xFF5A0E12),
    onErrorContainer = Color(0xFFFF4E52),
    outline = Color(0xFF29416F),
    outlineVariant = Color(0xFF06154C),
    scrim = Color.Black,
)

/** EthelRed's eyes and ears (camera, screen, voice). Not a second agent: she answers on the dashboard. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app's own navy scheme: the window is dark navy, and the default
        // Material schemes drew purple chrome / near-black text on it.
        setContent { MaterialTheme(colorScheme = AgentVisionScheme) { Surface(Modifier.fillMaxSize()) { AppScreen() } } }
    }
}
