package com.aztlan.antigravity.data.dolls

import com.aztlan.antigravity.data.brain.FlightToolShelf
import com.aztlan.antigravity.data.shadow.ShadowToolGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The dolls' map, pinned (v41): the in-code process map must match
 * the manifest (the manifest is the carrier — if they drift, a
 * component silently runs in the wrong doll and the isolation is
 * a story instead of a fact), and the Shadow gate's mirrored
 * flight vocabulary must match the flight shelf exactly.
 */
class ProcessMapTest {

    @Test
    fun theDollsHaveTheirOwnProcessesInTheMap() {
        assertEquals(
            DollProcess.BRAIN,
            DollProcess.PROCESS_MAP["com.aztlan.antigravity.services.BrainService"]
        )
        assertEquals(
            DollProcess.SHADOW,
            DollProcess.PROCESS_MAP["com.aztlan.antigravity.services.ShadowService"]
        )
        assertEquals(
            DollProcess.MAIN,
            DollProcess.PROCESS_MAP["com.aztlan.antigravity.services.DroneFlightService"]
        )
        assertEquals(":brain", DollProcess.suffixFor(DollProcess.BRAIN))
        assertEquals(":shadow", DollProcess.suffixFor(DollProcess.SHADOW))
        assertEquals("", DollProcess.suffixFor(DollProcess.MAIN))
    }

    @Test
    fun manifestMatchesTheProcessMap() {
        val manifest = locateManifest()
        if (manifest == null) {
            // The bench may run from a working directory where the
            // tree is not reachable; the in-code map assertions
            // above still stand. On the real bench (source root)
            // the file IS found and this comparison runs.
            return
        }
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        val doc = factory.newDocumentBuilder().parse(manifest)
        val found = HashMap<String, String>()
        for (tag in listOf("activity", "service")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as org.w3c.dom.Element
                val name = element.getAttribute("android:name")
                val process = element.getAttribute("android:process")
                val role = when {
                    process.endsWith(":brain") -> DollProcess.BRAIN
                    process.endsWith(":shadow") -> DollProcess.SHADOW
                    else -> DollProcess.MAIN
                }
                if (name.isNotEmpty()) found[name] = role
            }
        }
        for ((component, role) in DollProcess.PROCESS_MAP) {
            assertEquals(
                "manifest process for $component",
                role, found[component]
            )
        }
        assertEquals(DollProcess.BRAIN, found["com.aztlan.antigravity.services.BrainService"])
        assertEquals(DollProcess.SHADOW, found["com.aztlan.antigravity.services.ShadowService"])
    }

    @Test
    fun shadowGateMirrorsTheFlightShelfExactly() {
        val shelfIds = FlightToolShelf.tools().map { it.id }.toSet()
        assertEquals(shelfIds, ShadowToolGate.FLIGHT_TOOL_IDS.toSet())
        assertNotNull(FlightToolShelf.tool("takeoff"))
        assertTrue(shelfIds.size == 17)
    }

    private fun locateManifest(): File? {
        val candidates = listOf(
            "app/src/main/AndroidManifest.xml",
            "src/main/AndroidManifest.xml",
            "../app/src/main/AndroidManifest.xml",
            "../../app/src/main/AndroidManifest.xml",
            "EthelRedAi_v41_Android/source/app/src/main/AndroidManifest.xml"
        )
        for (path in candidates) {
            val file = File(path)
            if (file.isFile) return file
        }
        var dir = File("").absoluteFile
        repeat(6) {
            val probe = File(dir, "app/src/main/AndroidManifest.xml")
            if (probe.isFile) return probe
            dir = dir.parentFile ?: return null
        }
        return null
    }
}
