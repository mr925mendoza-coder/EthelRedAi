package com.aztlan.antigravity

import android.app.Application
import android.content.Context
import org.maplibre.android.MapLibre
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * CrashCatcher — the app's own black box.
 *
 * Installed by [EthelRedApplication] before anything else runs. When the app
 * dies on an uncaught exception, the full stack trace is written to
 * last_crash.txt in the app's external files dir. On the next launch the
 * dashboard checks for that file and shows the trace on screen instead of
 * the GCS, so the failure can be read and shared instead of guessed at.
 */
class EthelRedApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // v41: Application.onCreate runs in EVERY process of the
        // app — the main (flight) process and each doll. The black
        // box installs everywhere (a doll's Java crash is a death
        // the keeper should be able to read about); the rest of the
        // wiring is per-doll, so a doll never spins up the flight
        // stack (MapLibre, network lanes, the drone hub) inside
        // itself.
        CrashCatcher.install(this)
        when (com.aztlan.antigravity.data.dolls.DollProcess.role(this)) {
            com.aztlan.antigravity.data.dolls.DollProcess.BRAIN -> {
                // The brain doll: the guard + model extraction
                // (ElmRuntime branches internally too).
                com.aztlan.antigravity.data.brain.ElmRuntime.init(this)
            }
            com.aztlan.antigravity.data.dolls.DollProcess.SHADOW -> {
                // The shadow doll: its body (ShadowTepeu) warms
                // itself when the service first binds. Nothing else.
            }
            else -> {
                // MapView throws MapLibreConfigurationException unless the SDK is
                // initialized before the view is constructed. Do this at process
                // startup so every screen is safe, including the SuperMap module.
                if (!MapLibre.hasInstance()) MapLibre.getInstance(this)
                // Cellular lane for AI / search / routing / map tiles; drone sockets stay on drone Wi-Fi.
                com.aztlan.antigravity.data.net.NetworkLanes.init(this)
                org.maplibre.android.module.http.HttpRequestUtil.setOkHttpClient(
                    com.aztlan.antigravity.data.net.NetworkLanes.newInternetClient()
                )
                // v40: the ELM brain stack's process-start wiring — the
                // dead-man switch's launch check (extraction moved to
                // the :brain doll in v41). The Java-crash black box
                // above keeps its job.
                com.aztlan.antigravity.data.brain.ElmRuntime.init(this)
                com.aztlan.antigravity.data.DroneHub.init(this)
                // v41: the dolls' keeper — binds the :brain and
                // :shadow dolls, watches their binders, and
                // resurrects them when they die.
                com.aztlan.antigravity.data.dolls.Dolls.start(this)
                // v44: the escort reporter captures the app
                // context here (main process) so the Ai Super
                // Vision Gemini provider can report its runs to
                // the one escort gateway in the brain doll.
                com.aztlan.antigravity.data.dolls.EscortReporter.attach(this)
                // v46: the Merlin Node's poll loop starts with the
                // main process. It ships DISABLED (the drawer's
                // node compartment) and idles until Mar enables it
                // in Settings → LINK — starting it here only arms
                // the loop, never the channel.
                com.aztlan.antigravity.data.node.MerlinNode.start(this)
                // v47: the council's base ears (MIRIL / RESIDENT)
                // poll their Firebase inbox beside the node. They
                // state UNAVAILABLE until the base actually speaks
                // — starting the loop invents nothing.
                com.aztlan.antigravity.data.council.CouncilBaseLink.start(this)
            }
        }
    }
}

object CrashCatcher {

    private const val FILE_NAME = "last_crash.txt"

    private fun crashFile(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, FILE_NAME)
    }

    fun install(context: Context) {
        val file = crashFile(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                file.writeText(
                    "ETHELREDAI crash — ${Date()}\nThread: ${thread.name}\n\n$sw"
                )
            } catch (_: Throwable) {
                // If we cannot even write the box, never block the crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The last recorded crash trace, or null if the box is empty. */
    fun read(context: Context): String? {
        val file = crashFile(context)
        if (!file.exists()) return null
        return try {
            file.readText().takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            crashFile(context).delete()
        } catch (_: Throwable) {
        }
    }
}
