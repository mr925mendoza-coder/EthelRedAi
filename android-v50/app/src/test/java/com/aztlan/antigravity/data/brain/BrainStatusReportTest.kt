package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/**
 * The "brain status" wording: ELM/EGM names everywhere Mar reads,
 * both models named, extraction-pending stated, EGM reachability
 * stated from booleans only (a key value is never an input).
 */
class BrainStatusReportTest {

    private fun found(spec: BundledBrainModel.Spec, root: File): BrainModelDiscovery.Found {
        val target = spec.targetFile(root)!!
        target.parentFile?.mkdirs()
        RandomAccessFile(target, "rw").use { it.setLength(spec.expectedSizeBytes) }
        return BrainModelDiscovery.Found(target, bundled = true)
    }

    private fun compose(
        mode: ElmMode = ElmMode.ELM,
        dispatcher: BrainModelDiscovery.Found? = null,
        talker: BrainModelDiscovery.Found? = null,
        keySet: Boolean = false,
        online: Boolean = false,
        egmReason: String? = "no Gemini key saved",
        guardLine: String? = null
    ): String = BrainStatusReport.compose(
        mode = mode,
        dispatcher = dispatcher,
        talker = talker,
        dispatcherLoadError = null,
        talkerLoadError = null,
        dispatcherConfig = "engine-default sampler, max tokens 1024, CPU backend",
        bundledShipWithApp = true,
        wouldAnswerLabel = null,
        geminiModelName = "gemini-3.5-flash-lite",
        keySet = keySet,
        online = online,
        egmReason = egmReason,
        guardLine = guardLine,
        lastCrashLine = null
    )

    @Test fun elmReportNamesBothModelsAndTheLaw() {
        val root = Files.createTempDirectory("status-test").toFile()
        val report = compose(
            dispatcher = found(BundledBrainModel.specForRole(BundledBrainModel.ROLE_DISPATCHER)!!, root),
            talker = found(BundledBrainModel.specForRole(BundledBrainModel.ROLE_TALKER)!!, root)
        )
        assertTrue(report.contains("Mode: ELM"))
        assertTrue(report.contains("mobile_actions_q8_ekv1024.litertlm"))
        assertTrue(report.contains("gemma3-270m-it-q8.task"))
        assertTrue(report.contains("ELM never uses Gemini"))
        assertTrue(report.contains("gemini-3.5-flash-lite"))
        // Ethel's own names only — Tepeu's TLM/TGM never appear.
        assertFalse(report.contains("TLM"))
        assertFalse(report.contains("TGM"))
    }

    @Test fun missingModelsStateExtractionPending() {
        val report = compose()
        assertTrue(report.contains("not been copied"))
        assertTrue(report.contains("needs no key and no connection"))
    }

    @Test fun egmReportStatesUnavailabilityPlainly() {
        val report = compose(mode = ElmMode.EGM, keySet = false, online = true)
        assertTrue(report.contains("Mode: EGM"))
        assertTrue(report.contains("key saved: no"))
        assertTrue(report.contains("Not reachable right now: no Gemini key saved"))
    }

    @Test fun guardAndCrashLinesAppearWhenPresent() {
        val report = compose(
            guardLine = "OFF — the dead-man switch caught a crash"
        )
        assertTrue(report.contains("Brain guard (dead-man switch): OFF"))
    }
}
