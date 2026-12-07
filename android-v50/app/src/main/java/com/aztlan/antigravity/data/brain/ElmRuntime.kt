package com.aztlan.antigravity.data.brain

import android.app.Application
import android.content.Context
import java.io.File

/**
 * The ELM runtime hook (EthelRedAi v40): everything the brain
 * stack needs at process start, in one place, called once from
 * EthelRedApplication.onCreate (right after CrashCatcher.install —
 * her Java-crash black box keeps its job untouched; this is the
 * native-brain half of the same containment).
 *
 * What init does, in order:
 *   1. ATTACH the dead-man switch (BrainGuard) to her files dir
 *      and run the launch check: if the previous process died
 *      mid-generation, the local brains start this launch DISABLED
 *      and the reason is kept for the launch note (step 3) and for
 *      "brain status".
 *   2. KICK OFF first-run extraction of the two bundled models
 *      into her brain folder (background thread; no key, no
 *      network; retried on later launches if interrupted).
 *   3. KEEP a one-shot launch note when the guard latched, for the
 *      dashboard to surface in her chat log on first composition —
 *      the pilot hears about a disabled brain in words, never by
 *      silence.
 */
object ElmRuntime {

    @Volatile
    private var launchNote: String? = null

    /**
     * Process-start wiring. Call once, from Application.onCreate —
     * which runs in EVERY process, so v41 branches on the doll:
     *   - :brain — the brains live here now: attach the guard and
     *     run first-run extraction (this doll owns the models).
     *   - main — attach the guard and run the launch check (the
     *     launch note + "brain status" are composed here), but do
     *     NOT extract: the :brain doll owns extraction, and two
     *     processes extracting into the same folder would race.
     *   - :shadow — the Shadow's body has its own runtime
     *     (ShadowTepeu); the brain stack does nothing here.
     */
    fun init(app: Application) {
        val filesDir: File = app.filesDir
        when (com.aztlan.antigravity.data.dolls.DollProcess.role(app)) {
            com.aztlan.antigravity.data.dolls.DollProcess.BRAIN -> {
                BrainGuard.attach(filesDir)
                BundledBrainExtractor.ensureExtractedAsync(app, filesDir)
            }
            com.aztlan.antigravity.data.dolls.DollProcess.SHADOW -> {
                // Nothing: the shadow doll's own body warms itself.
            }
            else -> {
                BrainGuard.attach(filesDir)
                val marker = BrainGuard.checkLaunch(filesDir, System.currentTimeMillis())
                if (BrainGuard.disabledFor(marker)) {
                    launchNote = BrainGuard.disabledReason()
                }
            }
        }
    }

    /** Her brain workspace root (models live under <root>/brain/). */
    fun rootFor(context: Context): File = context.filesDir

    /**
     * The one-shot launch note (the crash-guard's reason), or null.
     * Consumed on read: the dashboard shows it once.
     */
    fun consumeLaunchNote(): String? {
        val note = launchNote
        launchNote = null
        return note
    }
}
