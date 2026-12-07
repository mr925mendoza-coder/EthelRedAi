package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/**
 * The bundled-model pins: the two ELM brains ship inside the app,
 * identified by name + exact size + SHA-256 (the hashes are the
 * verified bytes of the field-proven Tepeu v12.13 models; the
 * package's verification sheet re-checks them inside the sealed
 * zip). The 270M class is the ceiling for Mar's A14 — the 1B
 * crashed his phone; both pins here are the 270M-class files.
 */
class BundledBrainModelTest {

    /** A sparse file of exactly [size] bytes (no real blocks written). */
    private fun sparse(file: File, size: Long) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { it.setLength(size) }
    }

    @Test fun twoSpecsDispatcherFirst() {
        val specs = BundledBrainModel.specs()
        assertEquals(2, specs.size)
        assertEquals(BundledBrainModel.ROLE_DISPATCHER, specs[0].role)
        assertEquals(BundledBrainModel.ROLE_TALKER, specs[1].role)
    }

    @Test fun dispatcherPinIsTheFieldProvenFile() {
        val spec = BundledBrainModel.specForRole(BundledBrainModel.ROLE_DISPATCHER)!!
        assertEquals("mobile_actions_q8_ekv1024.litertlm", spec.assetName)
        assertEquals(288_964_608L, spec.expectedSizeBytes)
        assertEquals(
            "33e295cbd996b419bb1de8f3f85c5b6b01ee058a2c89bdb2173cf3e6ff4ce9d0",
            spec.expectedSha256
        )
        assertEquals("brain/mobile_actions_q8_ekv1024.litertlm", spec.assetPath)
    }

    @Test fun talkerPinIsThe270mFile_neverThe1b() {
        val spec = BundledBrainModel.specForRole(BundledBrainModel.ROLE_TALKER)!!
        assertEquals("gemma3-270m-it-q8.task", spec.assetName)
        assertEquals(303_950_933L, spec.expectedSizeBytes)
        assertEquals(
            "0f7147f1c22eaf758b819bbf7841793e4c90096c9352cde7fbe5c631f2265ef5",
            spec.expectedSha256
        )
    }

    @Test fun decideCoversExtractPresentPartial() {
        val root = Files.createTempDirectory("bundled-test").toFile()
        val spec = BundledBrainModel.specForRole(BundledBrainModel.ROLE_TALKER)!!
        val target = spec.targetFile(root)!!
        assertEquals(BundledBrainModel.Decision.EXTRACT, spec.decide(target))
        assertEquals(BundledBrainModel.Decision.EXTRACT, spec.decide(null))
        sparse(target, spec.expectedSizeBytes)
        assertEquals(BundledBrainModel.Decision.ALREADY_PRESENT, spec.decide(target))
        assertTrue(spec.verifyExtracted(target))
        assertTrue(spec.isBundledFile(target))
        sparse(target, 123L)
        assertEquals(BundledBrainModel.Decision.DELETE_PARTIAL, spec.decide(target))
        assertFalse(spec.isBundledFile(target))
    }

    @Test fun targetAndExtractingFilesLiveInTheBrainFolder() {
        val root = Files.createTempDirectory("bundled-test2").toFile()
        val spec = BundledBrainModel.specForRole(BundledBrainModel.ROLE_DISPATCHER)!!
        val target = spec.targetFile(root)!!
        assertEquals(File(root, "brain"), target.parentFile)
        val tmp = spec.extractingFile(root)!!
        assertTrue(tmp.name.endsWith(BundledBrainModel.EXTRACTING_SUFFIX))
        assertEquals(target.parentFile, tmp.parentFile)
    }

    @Test fun discoveryFindsBothBundledModels() {
        val root = Files.createTempDirectory("bundled-test3").toFile()
        for (spec in BundledBrainModel.specs()) {
            sparse(spec.targetFile(root)!!, spec.expectedSizeBytes)
        }
        val found = BrainModelDiscovery.discoverAll(root)
        assertNotNull(found.dispatcher)
        assertNotNull(found.talker)
        assertTrue(found.dispatcher!!.bundled)
        assertTrue(found.talker!!.bundled)
        assertEquals("LiteRT-LM", found.dispatcher!!.engineLabel())
        assertEquals("MediaPipe", found.talker!!.engineLabel())
    }

    @Test fun discoveryOnEmptyRootFindsNothing() {
        val root = Files.createTempDirectory("bundled-test4").toFile()
        val found = BrainModelDiscovery.discoverAll(root)
        assertNull(found.dispatcher)
        assertNull(found.talker)
        assertFalse(found.hasAny())
        assertNull(BrainModelDiscovery.discoverAll(null).dispatcher)
    }
}
