package com.aztlan.antigravity.data.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The place contract for the third controller layer (AI MANUAL, Mar
 * 2026-12-04): a phone must know which end of the chain it sits on
 * before anything flies from that layer.
 *
 *  - Only PHONE B commands, and only while actually linked out.
 *  - Only PHONE A applies, and only while a commander is linked in.
 *  - UNSET does neither — the layer asks for a place first.
 *  - A saved preference parses back to the same place; anything
 *    unknown falls back to UNSET (ask again, never guess a seat).
 */
class BridgePlaceTest {

    @Test fun defaultPlaceIsUnset() {
        // No load()/set() has run in this JVM: the holder starts UNSET,
        // so a fresh install asks for a place before anything flies.
        assertEquals(PhonePlace.UNSET, BridgePlace.place.value)
    }

    @Test fun onlyCommanderCommandsAndOnlyWhileLinked() {
        assertTrue(BridgePlace.canCommand(PhonePlace.PHONE_B, linkedOut = true))
        assertFalse(BridgePlace.canCommand(PhonePlace.PHONE_B, linkedOut = false))
        assertFalse(BridgePlace.canCommand(PhonePlace.PHONE_A, linkedOut = true))
        assertFalse(BridgePlace.canCommand(PhonePlace.UNSET, linkedOut = true))
    }

    @Test fun onlyApplierAppliesAndOnlyWhileCommanderLinked() {
        assertTrue(BridgePlace.canApply(PhonePlace.PHONE_A, commanderLinked = true))
        assertFalse(BridgePlace.canApply(PhonePlace.PHONE_A, commanderLinked = false))
        assertFalse(BridgePlace.canApply(PhonePlace.PHONE_B, commanderLinked = true))
        assertFalse(BridgePlace.canApply(PhonePlace.UNSET, commanderLinked = true))
    }

    @Test fun commanderAndApplierAreTheTwoEnds() {
        assertTrue(BridgePlace.isCommander(PhonePlace.PHONE_B))
        assertFalse(BridgePlace.isCommander(PhonePlace.PHONE_A))
        assertTrue(BridgePlace.isApplier(PhonePlace.PHONE_A))
        assertFalse(BridgePlace.isApplier(PhonePlace.PHONE_B))
        assertFalse(BridgePlace.isCommander(PhonePlace.UNSET))
        assertFalse(BridgePlace.isApplier(PhonePlace.UNSET))
    }

    @Test fun savedPlaceParsesBack() {
        for (p in PhonePlace.values()) {
            assertEquals(p, BridgePlace.parse(p.name))
        }
        assertEquals(PhonePlace.UNSET, BridgePlace.parse(null))
        assertEquals(PhonePlace.UNSET, BridgePlace.parse(""))
        assertEquals(PhonePlace.UNSET, BridgePlace.parse("PHONE_C")) // a future seat is not guessed
    }

    @Test fun chainLineNamesTheWholeChain() {
        // B's chain must read in order: this phone, then the flight
        // phone, then the drone — that ordering is the layer's whole point.
        val b = BridgePlace.chainLine(PhonePlace.PHONE_B).substringAfter("Chain: ")
        assertTrue(b.indexOf("THIS PHONE") in 0 until b.indexOf("flight phone"))
        assertTrue(b.indexOf("flight phone") in 0 until b.indexOf("drone"))
        // A's chain puts this phone between the command phone and the drone.
        val a = BridgePlace.chainLine(PhonePlace.PHONE_A).substringAfter("Chain: ")
        assertTrue(a.indexOf("command phone") in 0 until a.indexOf("THIS PHONE"))
        assertTrue(a.indexOf("THIS PHONE") in 0 until a.indexOf("drone"))
        // Unset asks, in so many words.
        assertTrue(BridgePlace.chainLine(PhonePlace.UNSET).contains("NO PLACE SET"))
    }
}
