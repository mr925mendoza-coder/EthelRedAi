package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v44 THE WORK VAN — the gateway inventory, pinned.
 *
 * Two layers:
 *  1. The doll-side Gemini passes behave (fake transport): the
 *     vision look, the bridge ask and the map ask answer when
 *     Gemini answers and fall in words when it does not — the
 *     same never-throw discipline as the v42 EGM passes.
 *  2. The AUDIT, as a source scan (the ProcessMapTest pattern):
 *     every Gemini call site in the tree must show its gateway
 *     routing. If a future build adds a direct Gemini call, this
 *     test fails on the bench instead of the van silently
 *     losing a seat. When the tree is not reachable from the
 *     bench's working directory, layer 2 returns early (layer 1
 *     still stands).
 *
 * The audited inventory (v44):
 *   - EGM dispatch/talk — BrainGeneration.generateEgm (in-doll)
 *   - Teach lookup — BrainGeneration.generateTeachLookup (in-doll)
 *   - vision look (dashboard) — PHASE_EGM_VISION via Dolls
 *   - mission look — MissionLook → PHASE_EGM_VISION
 *   - screen-note fallback — BrainPlug → PHASE_EGM_TALK
 *   - bridge brain wire — GeminiBrain.ask → PHASE_BRIDGE_ASK
 *   - SuperMap assistant — SuperMapAiClient → PHASE_MAP_ASK
 *   - Ai Super Vision provider — GeminiProvider → EscortReporter
 *     (reported to the gateway; its Interactions session is its own)
 */
class EscortGatewayInventoryTest {

    private fun okTransport(body: String) = GeminiGeneration.Transport { _, _, _, _ ->
        GeminiGeneration.HttpResult(200, body)
    }

    private val okBody =
        """{"candidates":[{"content":{"parts":[{"text":"a clear field, no hazards"}]}}]}"""

    @Test
    fun visionPassAnswersAndFallsInWords() {
        val answered = GeminiGeneration.generateVision(
            okTransport(okBody), "key", "what do you see",
            byteArrayOf(1, 2, 3), "the drone's camera"
        )
        assertEquals("a clear field, no hazards", answered.talkerText)

        val noKey = GeminiGeneration.generateVision(
            okTransport(okBody), "", "what do you see",
            byteArrayOf(1, 2, 3), "the drone's camera"
        )
        assertNotNull(noKey.unavailableReason)

        val noPicture = GeminiGeneration.generateVision(
            okTransport(okBody), "key", "what do you see",
            ByteArray(0), "the drone's camera"
        )
        assertNotNull(noPicture.unavailableReason)

        val httpFall = GeminiGeneration.generateVision(
            GeminiGeneration.Transport { _, _, _, _ -> GeminiGeneration.HttpResult(503, "{}") },
            "key", "what do you see", byteArrayOf(1, 2, 3), "the drone's camera"
        )
        assertTrue(httpFall.unavailableReason!!.contains("503"))
    }

    @Test
    fun bridgeAskCarriesTheActContractShape() {
        val body = GeminiGeneration.buildBridgeRequestBody("take off")
        assertTrue(body.contains("system_instruction"))
        assertTrue(body.contains("ACT:"))
        val answered = GeminiGeneration.generateBridgeAsk(
            okTransport(okBody), "key", "take off"
        )
        assertEquals("a clear field, no hazards", answered.talkerText)
        val fell = GeminiGeneration.generateBridgeAsk(
            GeminiGeneration.Transport { _, _, _, _ ->
                throw java.io.IOException("no route")
            }, "key", "take off"
        )
        assertNotNull(fell.unavailableReason)
    }

    @Test
    fun mapAskKeepsItsGenerationConfig() {
        val body = GeminiGeneration.buildMapRequestBody("where am I")
        assertTrue(body.contains("SuperMap"))
        assertTrue(body.contains("maxOutputTokens"))
        val answered = GeminiGeneration.generateMapAsk(okTransport(okBody), "key", "where am I")
        assertEquals("a clear field, no hazards", answered.talkerText)
    }

    @Test
    fun everyAuditedCallSiteRoutesThroughTheGateway() {
        val root = locateSourceRoot() ?: return
        fun read(relative: String): String {
            val file = File(root, relative)
            assertTrue("audited file missing: $relative", file.isFile)
            return file.readText()
        }

        val brainGeneration = read(
            "app/src/main/java/com/aztlan/antigravity/data/brain/BrainGeneration.kt"
        )
        // In-doll passes record through the gateway.
        assertTrue(brainGeneration.contains("EscortGateway.recordRun"))
        assertTrue(brainGeneration.contains("PHASE_EGM_VISION"))
        assertTrue(brainGeneration.contains("PHASE_BRIDGE_ASK"))
        assertTrue(brainGeneration.contains("PHASE_MAP_ASK"))

        val dashboard = read(
            "app/src/main/java/com/aztlan/antigravity/ui/dashboard/MasterDashboardActivity.kt"
        )
        assertTrue("dashboard look must ride the vision phase",
            dashboard.contains("PHASE_EGM_VISION"))
        assertFalse("dashboard must not call GeminiCoreClient directly anymore",
            dashboard.contains("GeminiCoreClient.sendMasterCommandWithImage"))
        assertTrue("the recipe door must exist",
            dashboard.contains("MSG_RECIPES"))

        val missionLook = read(
            "app/src/main/java/com/aztlan/antigravity/data/mission/MissionLook.kt"
        )
        assertTrue(missionLook.contains("PHASE_EGM_VISION"))
        assertFalse(missionLook.contains("GeminiCoreClient.sendMasterCommandWithImage"))

        val brainPlug = read(
            "app/src/main/java/com/aztlan/antigravity/data/brain/BrainPlug.kt"
        )
        assertTrue(brainPlug.contains("PHASE_EGM_TALK"))
        assertFalse(brainPlug.contains("GeminiCoreClient.sendMasterCommand("))

        val geminiBrain = read(
            "app/src/main/java/com/aztlan/antigravity/data/bridge/GeminiBrain.kt"
        )
        assertTrue(geminiBrain.contains("PHASE_BRIDGE_ASK"))
        assertFalse("the bridge wire must not open its own connection anymore",
            geminiBrain.contains("HttpURLConnection"))

        val superMap = read(
            "app/src/main/java/com/aztlan/antigravity/ui/map/SuperMapScreen.kt"
        )
        assertTrue(superMap.contains("PHASE_MAP_ASK"))
        assertFalse("the map assistant must not call the API directly anymore",
            superMap.contains("generativelanguage.googleapis.com"))

        val provider = read(
            "app/src/main/kotlin/com/aztlan/antigravity/agentvision/providers/GeminiProvider.kt"
        )
        assertTrue("the SuperViz provider must report to the gateway",
            provider.contains("EscortReporter.report"))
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
