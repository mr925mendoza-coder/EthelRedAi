package com.aztlan.antigravity.data.shadow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deterministic "shadow build …" door (v42): the build
 * command names a deterministic act, so it must parse identically
 * in both brain modes and never depend on a brain choosing to
 * propose it. Non-door words return null and fall through to the
 * rest of the dashboard's doors unchanged.
 */
class ShadowBuildDoorTest {

    @Test fun plainBuildParses() {
        val p = ShadowBuildDoor.parse("shadow build sphere")!!
        assertEquals("sphere", p.name)
        assertNull(p.heightMm)
    }

    @Test fun multiWordShapeParses() {
        val p = ShadowBuildDoor.parse("shadow build rocket ship")!!
        assertEquals("rocket ship", p.name)
    }

    @Test fun trailingHeightParses() {
        val p = ShadowBuildDoor.parse("shadow build sphere 120")!!
        assertEquals("sphere", p.name)
        assertEquals(120f, p.heightMm!!, 0.001f)
        val p2 = ShadowBuildDoor.parse("shadow build cube 40mm")!!
        assertEquals("cube", p2.name)
        assertEquals(40f, p2.heightMm!!, 0.001f)
    }

    @Test fun caseAndPunctuationTolerated() {
        val p = ShadowBuildDoor.parse("Shadow build Pyramid!")!!
        assertEquals("pyramid", p.name)
    }

    @Test fun bareBuildIsNotTheDoor() {
        assertNull(ShadowBuildDoor.parse("shadow build"))
        assertNull(ShadowBuildDoor.parse("shadow build "))
    }

    @Test fun otherWordsAreNotTheDoor() {
        assertNull(ShadowBuildDoor.parse("build a sphere"))
        assertNull(ShadowBuildDoor.parse("shadow status"))
        assertNull(ShadowBuildDoor.parse("check the bubbles"))
        assertNull(ShadowBuildDoor.parse(null))
    }

    @Test fun argsJsonCarriesNameAndOptionalHeight() {
        val withH = ShadowBuildDoor.argsJson(ShadowBuildDoor.parse("shadow build sphere 120")!!)
        assertTrue(withH.contains("\"name\":\"sphere\""))
        assertTrue(withH.contains("\"height_mm\":120"))
        val noH = ShadowBuildDoor.argsJson(ShadowBuildDoor.parse("shadow build sphere")!!)
        assertTrue(noH.contains("\"name\":\"sphere\""))
        assertTrue(!noH.contains("height_mm"))
    }
}
