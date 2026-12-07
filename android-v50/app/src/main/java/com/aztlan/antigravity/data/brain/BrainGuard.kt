package com.aztlan.antigravity.data.brain

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.Locale

/**
 * The dead-man switch for native brain crashes — ported whole from
 * Tepeu 3D v12.13, where it was written for Mar's field report of
 * 2026-12-06 (renders dying mid-job on the compiled v12.12: she
 * says she'll render, the logo spins, then the app crashes — a
 * local LLM engine dying in JNI native code is NOT a Java
 * exception, so no try/catch can catch it and no honest failure
 * message ever appears).
 *
 * Java code cannot catch a native crash — but it can DETECT one on
 * the next launch and refuse to walk into it again. That is this
 * class:
 *
 *   - Before ANY local (ELM) generation, [beginAttempt] persists a
 *     marker — brain_attempt.json in the app files dir — saying
 *     {state:"attempting", brain:<tag>, since:<ms>}.
 *   - When a generation ENDS with the process still alive (success
 *     OR a Java-catchable failure), [endAttempt] rewrites the
 *     marker {state:"ok"}. The only way the marker can still say
 *     "attempting" at the next launch is that the process DIED
 *     mid-generation.
 *   - At app start, [checkLaunch] applies the launch transition:
 *     "attempting" → "crashed", persisted. The on-device brains
 *     are then DISABLED for generation (their isAvailable()
 *     consults [isDisabled]) until Mar says "reset brain" (the
 *     dashboard's command door calls [resetBrain]). While disabled,
 *     she keeps flying and talking through the deterministic local
 *     flows; EGM (Gemini) is unaffected — it is not a local LLM.
 *
 * The marker format and transitions are pure Kotlin and
 * JVM-unit-tested; the file IO is best-effort and never throws — a
 * guard that can crash the app it protects is no guard at all.
 *
 * Her Java-crash half is already covered by the app's own black box
 * (com.aztlan.antigravity.CrashCatcher, last_crash.txt, shown on
 * the next launch). This switch covers the half a Java handler can
 * never see: the native death.
 */
object BrainGuard {

    const val MARKER_FILE_NAME = "brain_attempt.json"

    /** The marker states. CRASHED is only ever set by the launch transition. */
    enum class State { NONE, ATTEMPTING, OK, CRASHED }

    /** One marker read: the state, which brain was attempting, and when (ms epoch; 0 when unknown). */
    data class Marker(val state: State, val brain: String, val sinceMs: Long) {
        companion object {
            fun none(): Marker = Marker(State.NONE, "", 0L)
        }
    }

    // --- pure format -------------------------------------------------

    /** The marker file's text. Hand-rolled JSON, one line. */
    fun formatMarker(state: State, brain: String?, sinceMs: Long): String =
        "{\"state\":\"" + state.name.lowercase(Locale.US) +
            "\",\"brain\":\"" + escapeJson(brain ?: "") +
            "\",\"since\":" + sinceMs + "}"

    /**
     * Parses marker text tolerantly: null, empty, or garbage yields
     * the NONE marker (a corrupt marker must read as "no attempt
     * recorded", never as a crash and never as an exception).
     */
    fun parseMarker(text: String?): Marker {
        if (text == null) return Marker.none()
        val stateWord = extractJsonString(text, "state")
        var state = State.NONE
        if (stateWord != null) {
            state = try {
                State.valueOf(stateWord.trim().uppercase(Locale.US))
            } catch (ignored: IllegalArgumentException) {
                State.NONE
            }
        }
        val brain = extractJsonString(text, "brain")
        val since = extractJsonLong(text, "since")
        return Marker(state, brain ?: "", since)
    }

    /**
     * The launch transition, pure: a marker still saying ATTEMPTING
     * when the app starts means the previous process died
     * mid-generation → CRASHED. Every other state passes through
     * unchanged (CRASHED stays CRASHED until explicitly reset).
     */
    fun launchTransition(state: State): State =
        if (state == State.ATTEMPTING) State.CRASHED else state

    /** True when this marker disables the on-device brains. */
    fun disabledFor(marker: Marker?): Boolean =
        marker != null && marker.state == State.CRASHED

    /**
     * The stated reason the local brains are off — the sentence her
     * replies carry while the guard is latched, worded so Mar knows
     * the remedy.
     */
    fun disabledReason(): String =
        "My local ELM brain crashed last time I woke it, so it's off — " +
            "I can still fly and talk locally; say 'reset brain' to try it again."

    /** The one-line guard state brain status prints. */
    fun statusLine(marker: Marker?): String {
        val m = marker ?: Marker.none()
        return when (m.state) {
            State.CRASHED ->
                "OFF — the dead-man switch caught a crash: an ELM brain " +
                    "was mid-wake when the app last died" +
                    (if (m.brain.isEmpty()) "" else " (brain: ${m.brain})") +
                    ", so the on-device brains stay disabled until Mar says " +
                    "'reset brain'. The deterministic local flows and all " +
                    "flight doors still run; EGM (Gemini) is unaffected."
            State.ATTEMPTING ->
                "an attempt is recorded as in progress (brain: " +
                    (if (m.brain.isEmpty()) "unknown" else m.brain) +
                    ") — if the app dies now, the next launch reads that " +
                    "as a brain crash and turns the ELM brains off."
            State.OK ->
                "on — the last ELM brain attempt finished with the app " +
                    "alive" +
                    (if (m.brain.isEmpty()) "" else " (brain: ${m.brain})") +
                    "; the dead-man switch is armed for the next wake."
            State.NONE ->
                "on — no ELM brain attempt recorded yet; the dead-man " +
                    "switch (brain_attempt.json) is armed for the first wake."
        }
    }

    // --- file IO (best-effort, never throws) -------------------------

    fun markerFile(root: File?): File? = root?.let { File(it, MARKER_FILE_NAME) }

    fun readMarker(root: File?): Marker {
        val file = markerFile(root) ?: return Marker.none()
        if (!file.isFile) return Marker.none()
        return try {
            parseMarker(readFully(file))
        } catch (ignored: Throwable) {
            Marker.none()
        }
    }

    fun writeMarker(root: File?, state: State, brain: String?, nowMs: Long) {
        val file = markerFile(root) ?: return
        try {
            val parent = file.parentFile
            if (parent != null && !parent.isDirectory) parent.mkdirs()
            OutputStreamWriter(FileOutputStream(file), Charsets.UTF_8).use { writer ->
                writer.write(formatMarker(state, brain, nowMs))
            }
        } catch (ignored: Throwable) {
            // Best-effort: a failed marker write weakens the switch,
            // it must never break the job it protects.
        }
    }

    /**
     * The launch check the app runs before any brain use: reads the
     * marker, applies the launch transition, persists it when it
     * changed, latches the runtime disabled flag, and returns the
     * resulting marker for status/log lines.
     */
    fun checkLaunch(root: File?, nowMs: Long): Marker {
        val before = readMarker(root)
        val after = launchTransition(before.state)
        var result = before
        if (after != before.state) {
            result = Marker(after, before.brain, before.sinceMs)
            writeMarker(root, result.state, result.brain, result.sinceMs)
        }
        latchDisabled(disabledFor(result))
        return result
    }

    // --- the runtime latch the brains consult ------------------------
    //
    // The marker FILE is the record; this latch is the fast read.
    // ElmRuntime attaches the root and runs checkLaunch at app start
    // before any brain use; begin/end/reset keep both the file and
    // the latch current.

    @Volatile
    private var attachedRoot: File? = null

    @Volatile
    private var disabled: Boolean = false

    /** The app hands the guard her files root, once. */
    fun attach(root: File?) {
        attachedRoot = root
    }

    fun isDisabled(): Boolean = disabled

    private fun latchDisabled(value: Boolean) {
        disabled = value
    }

    /**
     * Called by the brain wrappers immediately before ANY native
     * generation. Returns false when the guard is latched off — the
     * caller must not generate. Otherwise persists ATTEMPTING
     * (best-effort) and returns true.
     */
    fun beginAttempt(brainTag: String): Boolean {
        if (disabled) return false
        attachedRoot?.let { writeMarker(it, State.ATTEMPTING, brainTag, System.currentTimeMillis()) }
        return true
    }

    /**
     * Called by the brain wrappers when a generation ENDS with the
     * process alive — success or a Java-catchable failure alike:
     * the attempt is over and the app demonstrably did not die, so
     * the marker goes back to OK.
     */
    fun endAttempt(brainTag: String) {
        attachedRoot?.let { writeMarker(it, State.OK, brainTag, System.currentTimeMillis()) }
    }

    /**
     * Mar's "reset brain": clears the marker to OK and unlatches
     * the guard. Returns the marker as it read BEFORE the reset, so
     * the reply can say what was cleared.
     */
    fun resetBrain(root: File?, nowMs: Long): Marker {
        val before = readMarker(root)
        writeMarker(root, State.OK, "reset by Mar's command", nowMs)
        latchDisabled(false)
        return before
    }

    // --- tiny JSON helpers (tolerant, no dependencies) ---------------

    private fun escapeJson(value: String): String = value
        .replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", " ").replace("\r", " ").replace("\t", " ")

    private fun extractJsonString(text: String, key: String): String? {
        val at = text.indexOf("\"$key\"")
        if (at < 0) return null
        val colon = text.indexOf(':', at)
        if (colon < 0) return null
        val open = text.indexOf('"', colon)
        if (open < 0) return null
        val out = StringBuilder()
        var i = open + 1
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                out.append(text[++i])
            } else if (c == '"') {
                return out.toString()
            } else {
                out.append(c)
            }
            i++
        }
        return null
    }

    private fun extractJsonLong(text: String, key: String): Long {
        val at = text.indexOf("\"$key\"")
        if (at < 0) return 0L
        val colon = text.indexOf(':', at)
        if (colon < 0) return 0L
        var i = colon + 1
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        val start = i
        if (i < text.length && text[i] == '-') i++
        while (i < text.length && text[i].isDigit()) i++
        if (i == start) return 0L
        return try {
            text.substring(start, i).toLong()
        } catch (ignored: NumberFormatException) {
            0L
        }
    }

    private fun readFully(file: File): String {
        val out = StringBuilder()
        InputStreamReader(FileInputStream(file), Charsets.UTF_8).use { reader ->
            val buffer = CharArray(1024)
            while (true) {
                val read = reader.read(buffer)
                if (read == -1) break
                out.append(buffer, 0, read)
            }
        }
        return out.toString()
    }
}
