package com.aztlan.antigravity.data.brain

import java.io.File
import java.util.Locale

/**
 * The bundled brains (EthelRedAi v40): the SAME two models Tepeu 3D
 * carries, shipped INSIDE Ethel's app as assets, so she wakes up
 * with a real local agent already in her body. No API key, no
 * download, no cellular data, no connectivity of any kind.
 *
 *   - DISPATCHER: Google's MobileActions-270M — a fine-tuned
 *     Function Gemma 270M (.litertlm, LiteRT-LM engine). It turns
 *     words into function calls; in Ethel its function shelf is her
 *     flight vocabulary (see FlightToolShelf).
 *   - TALKER: Google's Gemma 3 270M IT (q8 .task, MediaPipe). It
 *     takes the Talker's open-conversation chair in ELM mode.
 *
 * Both are the 270M class Mar field-tested on his own phone
 * (2026-12-05): slow, trips a little, does NOT crash the phone.
 * 270M IS THE CEILING for his Samsung A14 — the Gemma 3 1B crashed
 * it (his field verdict, 2026-12-05 21:11 PST); never bundle a
 * 1B-class model here.
 *
 * Identity is pinned by exact size + SHA-256 below (the same values
 * verified in Tepeu's v12.10–v12.13 packages; the dispatcher's hash
 * matches Google's repo-recorded LFS hash). This class holds the
 * pure decisions (which file, whether it is the bundled one,
 * whether extraction is needed); the streamed asset copy itself
 * lives in BundledBrainExtractor (Android glue).
 *
 * Pure Kotlin (java.io only): JVM-unit-testable with temp dirs.
 */
object BundledBrainModel {

    /** Asset dir inside the APK: assets/brain/<name>. */
    const val ASSET_DIR = "brain"

    // --- the dispatcher ------------------------------------------------

    const val ASSET_NAME = "mobile_actions_q8_ekv1024.litertlm"
    const val ASSET_PATH = "$ASSET_DIR/$ASSET_NAME"

    /** Exact byte size of the verified dispatcher model file. */
    const val EXPECTED_SIZE_BYTES = 288_964_608L

    /** SHA-256 of the verified dispatcher file (matches the repo LFS hash). */
    const val EXPECTED_SHA256 =
        "33e295cbd996b419bb1de8f3f85c5b6b01ee058a2c89bdb2173cf3e6ff4ce9d0"

    /** Temp suffix used while streaming the asset out — discovery
     *  never matches it, so a half-copied brain is never "found". */
    const val EXTRACTING_SUFFIX = ".extracting"

    // --- the talker ------------------------------------------------------

    const val TALKER_ASSET_NAME = "gemma3-270m-it-q8.task"
    const val TALKER_ASSET_PATH = "$ASSET_DIR/$TALKER_ASSET_NAME"

    /** Exact byte size of the verified talker model file. */
    const val TALKER_EXPECTED_SIZE_BYTES = 303_950_933L

    /** SHA-256 of the verified talker file (three independent
     *  mirrors agree on size + full hash; bundle internals verified:
     *  TF_LITE_PREFILL_DECODE + TOKENIZER_MODEL + METADATA). */
    const val TALKER_EXPECTED_SHA256 =
        "0f7147f1c22eaf758b819bbf7841793e4c90096c9352cde7fbe5c631f2265ef5"

    /** Role of the dispatcher model inside ELM (function calling). */
    const val ROLE_DISPATCHER = "dispatcher"

    /** Role of the talker model inside ELM (open conversation). */
    const val ROLE_TALKER = "talker"

    /** One bundled model: its asset, its pinned identity, its role. */
    class Spec(
        val assetName: String,
        val expectedSizeBytes: Long,
        val expectedSha256: String,
        /** ROLE_DISPATCHER or ROLE_TALKER. */
        val role: String,
        /** Human line: "MobileActions-270M (Function Gemma), ...". */
        val describeLine: String
    ) {
        val assetPath: String = "$ASSET_DIR/$assetName"

        /** Where this model lives once extracted: <root>/brain/<name>. */
        fun targetFile(root: File?): File? {
            val dir = BrainModelDiscovery.brainDir(root) ?: return null
            return File(dir, assetName)
        }

        /** The temp file this asset streams into before its rename. */
        fun extractingFile(root: File?): File? {
            val target = targetFile(root) ?: return null
            return File(target.parentFile, assetName + EXTRACTING_SUFFIX)
        }

        /** True when this file is this bundled model: name + size. */
        fun isBundledFile(file: File?): Boolean =
            file != null && file.isFile &&
                assetName == file.name && file.length() == expectedSizeBytes

        /** True when a completed extraction is in place (size check). */
        fun verifyExtracted(target: File?): Boolean =
            target != null && target.isFile && target.length() == expectedSizeBytes

        /** The first-run decision for this model at [target]. */
        fun decide(target: File?): Decision {
            if (target == null || !target.isFile) return Decision.EXTRACT
            return if (target.length() == expectedSizeBytes)
                Decision.ALREADY_PRESENT else Decision.DELETE_PARTIAL
        }
    }

    private val SPECS: List<Spec> = listOf(
        Spec(
            ASSET_NAME, EXPECTED_SIZE_BYTES, EXPECTED_SHA256, ROLE_DISPATCHER,
            "MobileActions-270M (Function Gemma), bundled in the app — " +
                BrainModelDiscovery.sizeText(EXPECTED_SIZE_BYTES)
        ),
        Spec(
            TALKER_ASSET_NAME, TALKER_EXPECTED_SIZE_BYTES, TALKER_EXPECTED_SHA256,
            ROLE_TALKER,
            "Gemma 3 270M IT (the talker), bundled in the app — " +
                BrainModelDiscovery.sizeText(TALKER_EXPECTED_SIZE_BYTES)
        )
    )

    /** Both bundled models, dispatcher first. */
    fun specs(): List<Spec> = SPECS

    /** The bundled spec for a role, or null. */
    fun specForRole(role: String): Spec? = SPECS.firstOrNull { it.role == role }

    /** The bundled spec this file is (name + size), or null. */
    fun specFor(file: File?): Spec? = SPECS.firstOrNull { it.isBundledFile(file) }

    /** What first-run seeding should do about a bundled model. */
    enum class Decision {
        /** The extracted file is present at the exact known size. */
        ALREADY_PRESENT,

        /** No file at the target: stream the asset out now. */
        EXTRACT,

        /**
         * A file is there but its size is wrong — a partial or
         * corrupt extraction. Delete it now; the extraction itself
         * is retried on the NEXT launch (stated in brain status), so
         * a truncated copy is never loaded and never loops inside a
         * single launch.
         */
        DELETE_PARTIAL
    }

    /** Where the bundled dispatcher lives once extracted: <root>/brain/<name>. */
    fun targetFile(root: File?): File? = specForRole(ROLE_DISPATCHER)?.targetFile(root)

    /** True when this file is one of the bundled models: a bundled name at that model's bundled size. */
    fun isBundledFile(file: File?): Boolean = specFor(file) != null

    /** True when a completed dispatcher extraction is in place and verified by size. */
    fun verifyExtracted(target: File?): Boolean =
        target != null && target.isFile && target.length() == EXPECTED_SIZE_BYTES

    /** The first-run decision for the bundled dispatcher model at [target]. */
    fun decide(target: File?): Decision {
        if (target == null || !target.isFile) return Decision.EXTRACT
        return if (target.length() == EXPECTED_SIZE_BYTES)
            Decision.ALREADY_PRESENT else Decision.DELETE_PARTIAL
    }

    /** True for the bundled dispatcher's own file name, any size. */
    fun hasBundledName(file: File?): Boolean = file != null && ASSET_NAME == file.name

    /** Lowercase extension check used by format routing. */
    fun isLitertLm(file: File?): Boolean =
        file?.name?.lowercase(Locale.US)?.endsWith(BrainModelDiscovery.EXT_LITERTLM) == true
}
