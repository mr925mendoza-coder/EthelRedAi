package com.aztlan.antigravity.data.council

import com.aztlan.antigravity.data.security.DrawerKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The council compartment (v47): its own prefix in the same
 * drawer, distinct from all four v46 card compartments (no
 * prefix relation in either direction — no namespace can
 * swallow a sibling's keys), one key per ear, and keyFor maps
 * exactly the five channels. DrawerKeys' own pinned lists are
 * untouched by this compartment (see CouncilDrawerKeys' doc).
 */
class CouncilDrawerKeysTest {

    @Test fun theCouncilCompartmentIsDistinctFromEveryCard() {
        assertEquals(5, CouncilDrawerKeys.ALL_KEYS.size)
        assertEquals(5, CouncilDrawerKeys.ALL_KEYS.toSet().size)
        for (key in CouncilDrawerKeys.ALL_KEYS) {
            assertTrue(key.startsWith(CouncilDrawerKeys.COMPARTMENT_COUNCIL))
        }
        for (card in DrawerKeys.COMPARTMENTS) {
            assertFalse(
                "$card must not prefix the council compartment",
                CouncilDrawerKeys.COMPARTMENT_COUNCIL.startsWith(card)
            )
            assertFalse(
                "the council compartment must not prefix $card",
                card.startsWith(CouncilDrawerKeys.COMPARTMENT_COUNCIL)
            )
        }
        // And the v46 pin stands exactly as shipped.
        assertEquals(4, DrawerKeys.COMPARTMENTS.size)
    }

    @Test fun keyForMapsExactlyTheFiveEars() {
        for (channel in CouncilChannels.ALL) {
            val key = CouncilDrawerKeys.keyFor(channel)
            assertTrue("$channel must have a drawer key", key.isNotEmpty())
            assertTrue(CouncilDrawerKeys.ALL_KEYS.contains(key))
        }
        assertEquals("", CouncilDrawerKeys.keyFor("NOPE"))
        assertEquals("", CouncilDrawerKeys.keyFor(""))
    }
}
