package com.aztlan.antigravity.ui.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v45 — THE SETTINGS CRASH FAMILY, PINNED SHUT.
 *
 * Mar's field report (2026-12-06 16:39 PST): on the v44 build, opening
 * Settings crashed her — ClassCastException, ContextThemeWrapper cannot
 * be cast to LifecycleOwner, VisionSenses.kt:57, inside the Settings
 * AlertDialog. Two rulings came out of it, and this test pins both:
 *
 *  1. NO CONTEXT CASTS. No main source may cast a context or a
 *     composition value to LifecycleOwner / ComponentActivity /
 *     AppCompatActivity / FragmentActivity (checked or safe cast).
 *     Owners come from LocalLifecycleOwner; a screen that truly needs
 *     its Activity receives it as a parameter. (The v44 audit found
 *     exactly four sites; all four are fixed in v45.)
 *
 *  2. THE TWO LAYERS (Mar's ruling, sharpening his 2026-12-03 rule).
 *     Layer 1 — her own settings — is the SettingsPanel, composed in
 *     the ACTIVITY's composition: it must NOT be an AlertDialog (the
 *     dialog's ContextThemeWrapper was the wrong layer's context), and
 *     it must still carry ALL her own sections in one home — AGENT,
 *     LINK, AI VISION (the senses are app controls), BACKUP. Layer 2
 *     is doors only (Android's own settings, on explicit tap) and is
 *     not composed anywhere in the panel.
 *
 * Source scans follow the EscortGatewayInventoryTest pattern: comments
 * are stripped before the forbidden-pattern scans so prose can discuss
 * the history; when the tree is not reachable from the working
 * directory, the scans return early.
 */
class SettingsLayerAndCastAuditTest {

    private val castFamily = Regex(
        """\bas\?\s+(LifecycleOwner|ComponentActivity|AppCompatActivity|FragmentActivity)\b""" +
            """|\bas\s+(LifecycleOwner|ComponentActivity|AppCompatActivity|FragmentActivity)\b"""
    )

    private fun stripComments(text: String): String {
        val noBlocks = text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlocks.lines().joinToString("\n") { line ->
            val cut = line.indexOf("//")
            if (cut >= 0) line.substring(0, cut) else line
        }
    }

    @Test
    fun noContextCastsAnywhereInMainSources() {
        val root = locateSourceRoot() ?: return
        val mainDir = File(root, "app/src/main")
        val offenders = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .forEach { file ->
                val code = stripComments(file.readText())
                castFamily.findAll(code).forEach { match ->
                    offenders += "${file.relativeTo(mainDir).path}: '${match.value}'"
                }
            }
        assertEquals(
            "context-cast family found in main sources (v45 pin): $offenders",
            emptyList<String>(), offenders
        )
    }

    @Test
    fun visionSensesTakesItsOwnerFromTheComposition() {
        val root = locateSourceRoot() ?: return
        val senses = File(
            root,
            "app/src/main/kotlin/com/aztlan/antigravity/agentvision/app/VisionSenses.kt"
        )
        assertTrue("VisionSenses.kt missing", senses.isFile)
        assertTrue(
            "VisionSenses must read LocalLifecycleOwner.current (Fix 1)",
            senses.readText().contains("LocalLifecycleOwner.current")
        )
        assertTrue(
            "the owner local must be the one this tree's Compose UI " +
                "carries (androidx.compose.ui.platform) — the " +
                "androidx.lifecycle.compose local does not exist in " +
                "the pinned lifecycle-runtime-compose 2.7.0",
            senses.readText().contains(
                "import androidx.compose.ui.platform.LocalLifecycleOwner"
            )
        )
    }

    @Test
    fun settingsPanelIsLayerOneInTheActivityComposition() {
        val root = locateSourceRoot() ?: return
        val panel = File(
            root,
            "app/src/main/java/com/aztlan/antigravity/ui/dashboard/SettingsPanel.kt"
        )
        assertTrue("SettingsPanel.kt missing", panel.isFile)
        val code = stripComments(panel.readText())
        assertFalse(
            "Layer 1 must not be an AlertDialog — the panel is hosted in " +
                "the activity's own composition (Mar's two-layer ruling)",
            code.contains("AlertDialog")
        )
        // All of her own sections still live in the one home.
        assertTrue(code.contains("AgentSettingsContent("))
        // v46: LINK takes the repository now (the Merlin Node switch
        // reads/writes its drawer compartment from this section).
        assertTrue(code.contains("LinkSettingsContent("))
        assertTrue(code.contains("VisionSensesControls()"))
        assertTrue(code.contains("VisionCalibrateRow()"))
        assertTrue(code.contains("BackupSettingsContent("))
        // The close behavior the dialog used to provide is the panel's own.
        assertTrue(code.contains("BackHandler"))
    }

    private fun locateSourceRoot(): File? {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(8) {
            val current = dir ?: return null
            if (File(current, "app/src/main/AndroidManifest.xml").isFile) return current
            if (File(current, "source/app/src/main/AndroidManifest.xml").isFile) {
                return File(current, "source")
            }
            dir = current.parentFile
        }
        return null
    }
}
