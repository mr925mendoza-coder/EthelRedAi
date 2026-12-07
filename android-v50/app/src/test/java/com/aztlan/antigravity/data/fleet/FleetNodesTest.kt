package com.aztlan.antigravity.data.fleet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FleetNodesTest {
    private val safed = mutableListOf<Int>()
    private fun fleet(radios: Int) = FleetNodes(radios) { safed += it }

    @Test fun slotsWithoutRadioStayNoRadioAndRefuseManual() {
        val f = fleet(1)
        assertEquals(NodeLink.NO_RADIO, f.nodes.value[1].link)
        f.setLink(1, NodeLink.LIVE)
        assertEquals(NodeLink.NO_RADIO, f.nodes.value[1].link)
        assertTrue(f.requestManual(1) is HandoffResult.Refused)
        assertNull(f.manualSlot)
    }

    @Test fun manualOnlyOnLiveNode() {
        val f = fleet(2)
        assertTrue(f.requestManual(0) is HandoffResult.Refused)
        f.setLink(0, NodeLink.LIVE)
        assertEquals(HandoffResult.Granted(0, null), f.requestManual(0))
        assertEquals(0, f.manualSlot)
    }

    @Test fun handoffMakesPreviousNodeSafeFirst() {
        val f = fleet(2)
        f.setLink(0, NodeLink.LIVE); f.setLink(1, NodeLink.LIVE)
        f.requestManual(0)
        assertEquals(HandoffResult.Granted(1, 0), f.requestManual(1))
        assertEquals(listOf(0), safed)
        assertEquals(NodeControl.AI, f.nodes.value[0].control)
        assertEquals(NodeControl.MANUAL, f.nodes.value[1].control)
    }

    @Test fun linkLossDropsManualAndReconnectDoesNotResumeIt() {
        val f = fleet(1)
        f.setLink(0, NodeLink.LIVE); f.requestManual(0)
        f.setLink(0, NodeLink.LOST)
        assertEquals(listOf(0), safed)
        assertNull(f.manualSlot)
        f.setLink(0, NodeLink.LIVE)
        assertNull(f.manualSlot)
        assertEquals(NodeControl.AI, f.nodes.value[0].control)
    }

    @Test fun releaseMakesSafeOnlyWhenManual() {
        val f = fleet(1)
        f.setLink(0, NodeLink.LIVE)
        f.releaseManual(0)
        assertTrue(safed.isEmpty())
        f.requestManual(0); f.releaseManual(0)
        assertEquals(listOf(0), safed)
    }
}
