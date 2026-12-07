package com.aztlan.antigravity.data.brain

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Bundled brain extraction (EthelRedAi v40): the app SHIPS both ELM
 * brain models inside its assets (the Function Gemma dispatcher
 * .litertlm and the Gemma 3 270M IT talker .task — pinned in
 * BundledBrainModel), and this extractor copies them into her brain
 * folder (filesDir/brain/) on first run, so the brain engines can
 * open them by path.
 *
 * Ported from Tepeu 3D v12.6 (BundledModelExtractor + the asset
 * registry in BrainModelAssets), where the same flow is
 * field-proven on Mar's phone. No download, no API key, no network
 * — the models travel inside the app itself.
 *
 * Rules (from Tepeu, unchanged; the decisions themselves live in
 * BundledBrainModel.Spec.decide):
 *   - only the PINNED files extract, and only into her brain
 *     folder;
 *   - an already-present file of the exact size is left alone —
 *     its size IS its identity (the pinned SHA-256 of the shipped
 *     bytes is in BundledBrainModel and in the package's
 *     verification sheet);
 *   - a wrong-size leftover (an interrupted earlier copy) is
 *     DELETED now and re-copied on the NEXT launch — a truncated
 *     copy is never loaded and never loops inside a single launch
 *     (BundledBrainModel.Decision.DELETE_PARTIAL's own contract);
 *   - the copy streams to "<name>.extracting" first, is flushed to
 *     disk, and is renamed into place only when its length matches
 *     the pinned size — discovery never matches the .extracting
 *     suffix, so a half-copied brain is never "found";
 *   - everything here runs on a background thread and never throws
 *     into a caller: a failed extraction leaves the brain
 *     unavailable, and "brain status" says so in words
 *     (BrainStatusReport's extraction-pending line).
 */
object BundledBrainExtractor {

    /** The assets path of a bundled model: "brain/<file name>". */
    fun assetPath(spec: BundledBrainModel.Spec): String = spec.assetPath

    /**
     * True when this build carries the bundled models in its assets.
     * The v40 build does — the flag exists so the status report can
     * distinguish "extraction still pending" from "no model at all"
     * without hard-coding the answer in two places.
     */
    fun bundledShipsWithApp(): Boolean = true

    /** Runs the extraction on a background thread. Safe to call on every launch. */
    fun ensureExtractedAsync(context: Context, root: File?) {
        val appContext = context.applicationContext ?: return
        val targetRoot = root ?: return
        Thread {
            try {
                ensureExtracted(appContext, targetRoot)
            } catch (ignored: Throwable) {
                // Never throw into a caller: a failed extraction
                // leaves the brain unavailable, and status says why.
            }
        }.start()
    }

    /**
     * Extracts every bundled model that needs it. Returns her brain
     * folder (root/brain), or null when [root] is null. Idempotent.
     */
    fun ensureExtracted(context: Context, root: File?): File? {
        if (root == null) return null
        for (spec in BundledBrainModel.specs()) {
            extractOne(context, root, spec)
        }
        return BrainModelDiscovery.brainDir(root)
    }

    /** Extracts one bundled model under [root] if it needs it. */
    private fun extractOne(context: Context, root: File, spec: BundledBrainModel.Spec) {
        val dest = spec.targetFile(root) ?: return
        when (spec.decide(dest)) {
            BundledBrainModel.Decision.ALREADY_PRESENT -> return
            BundledBrainModel.Decision.DELETE_PARTIAL -> {
                // Wrong-size leftover: delete it now; the copy is
                // retried on the next launch (the Decision's contract).
                try {
                    dest.delete()
                } catch (ignored: Throwable) {
                }
                return
            }
            BundledBrainModel.Decision.EXTRACT -> Unit
        }
        val tmp = spec.extractingFile(root) ?: return
        try {
            val dir = dest.parentFile
            if (dir != null && !dir.exists()) dir.mkdirs()
            context.assets.open(spec.assetPath).use { input ->
                FileOutputStream(tmp).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                    try {
                        out.fd.sync()
                    } catch (ignored: Throwable) {
                    }
                }
            }
            // Only a whole copy takes the model's name.
            if (!spec.verifyExtracted(tmp)) {
                tmp.delete()
                return
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.delete()
            }
        } catch (ignored: Throwable) {
            // The .extracting file stays for the next launch's
            // retry (or is replaced then); the brain reports
            // unavailable meanwhile.
        }
    }
}
