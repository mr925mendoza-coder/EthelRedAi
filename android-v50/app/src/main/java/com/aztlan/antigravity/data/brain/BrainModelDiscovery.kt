package com.aztlan.antigravity.data.brain

import java.io.File
import java.util.Locale

/**
 * Finds the on-device brains' model files — ported from Tepeu 3D
 * v12.7–v12.9 (BrainModelDiscovery), where the same two models are
 * field-proven on Mar's phone.
 *
 * The scan looks in <root>/brain/ (the app files dir's brain
 * folder), where BundledBrainExtractor streams the two bundled
 * models on first run. A model Mar drops in himself is also found:
 *   - the DISPATCHER is the best .litertlm (Function Gemma class,
 *     function calling — runs on LiteRT-LM);
 *   - the TALKER is the best .task (Gemma class, open conversation
 *     — runs on MediaPipe).
 * Inside one format class, a functiongemma/mobileactions name wins,
 * then the canonical model.<ext>, then the first file in name
 * order. A found file with a bundled name at the bundled size is
 * marked bundled, so brain status can name its source honestly.
 *
 * Pure Kotlin (java.io only): JVM-unit-testable with temp dirs.
 */
object BrainModelDiscovery {

    const val BRAIN_DIR_NAME = "brain"
    const val EXT_TASK = ".task"
    const val EXT_LITERTLM = ".litertlm"

    /** One discovered model file and what is known about it. */
    class Found(
        val file: File,
        /** True when this file is the model bundled inside the app, extracted on first run. */
        val bundled: Boolean
    ) {
        val fileName: String = file.name
        val sizeBytes: Long = file.length()

        /** ".task" or ".litertlm" (lowercase, with the dot). */
        val extension: String =
            if (fileName.lowercase(Locale.US).endsWith(EXT_LITERTLM)) EXT_LITERTLM else EXT_TASK

        /** The engine that runs this file's format: "LiteRT-LM" or "MediaPipe". */
        fun engineLabel(): String = if (extension == EXT_LITERTLM) "LiteRT-LM" else "MediaPipe"

        /** The brain label status reports print, e.g. "Local LLM (gemma3-270m-it-q8.task)". */
        fun displayLabel(): String = "Local LLM ($fileName)"

        /** "gemma3-270m-it-q8.task — 304 MB". */
        fun describe(): String = "$fileName — ${sizeText(sizeBytes)}"
    }

    fun brainDir(root: File?): File? = root?.let { File(it, BRAIN_DIR_NAME) }

    /**
     * Both brains at once: the DISPATCHER (the best .litertlm) and
     * the TALKER (the best .task), each resolved independently.
     * Mar's ruling: both model forms live together inside ELM; each
     * runs according to the job.
     */
    class Discovery(val dispatcher: Found?, val talker: Found?) {
        fun hasAny(): Boolean = dispatcher != null || talker != null
    }

    /** Resolves both roles from the brain-folder scan. Cheap stats only. */
    fun discoverAll(root: File?): Discovery {
        val dir = brainDir(root) ?: return Discovery(null, null)
        val files = dir.listFiles() ?: return Discovery(null, null)
        val tasks = mutableListOf<File>()
        val litertlms = mutableListOf<File>()
        for (file in files) {
            if (!file.isFile || file.length() == 0L) continue
            val lower = file.name.lowercase(Locale.US)
            if (lower.endsWith(EXT_TASK)) tasks.add(file)
            else if (lower.endsWith(EXT_LITERTLM)) litertlms.add(file)
        }
        val dispatcherPick = pickPreferred(litertlms)
        val talkerPick = pickPreferred(tasks)
        return Discovery(
            dispatcherPick?.let { Found(it, BundledBrainModel.isBundledFile(it)) },
            talkerPick?.let { Found(it, BundledBrainModel.isBundledFile(it)) }
        )
    }

    /**
     * The preference order inside one format class: a
     * functiongemma/mobileactions name first, then the canonical
     * model.<ext>, then the first file in name order.
     */
    private fun pickPreferred(candidates: List<File>): File? {
        if (candidates.isEmpty()) return null
        val sorted = candidates.sortedWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
        for (file in sorted) {
            val lower = file.name.lowercase(Locale.US)
            if (lower.contains("functiongemma") || lower.contains("mobileactions")) return file
        }
        for (file in sorted) {
            val lower = file.name.lowercase(Locale.US)
            if (lower == "model$EXT_TASK" || lower == "model$EXT_LITERTLM") return file
        }
        return sorted[0]
    }

    /** Human size: "289 MB", "1.5 GB", "512 KB", "900 B". */
    fun sizeText(bytes: Long): String {
        if (bytes >= 1_000_000_000L) {
            val gb = bytes / 1_000_000_000.0
            var text = String.format(Locale.US, "%.1f", gb)
            if (text.endsWith(".0")) text = text.substring(0, text.length - 2)
            return "$text GB"
        }
        if (bytes >= 1_000_000L) return "${Math.round(bytes / 1_000_000.0)} MB"
        if (bytes >= 1_000L) return "${Math.round(bytes / 1_000.0)} KB"
        return "$bytes B"
    }
}
