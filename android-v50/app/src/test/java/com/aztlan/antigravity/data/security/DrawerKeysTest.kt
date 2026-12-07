package com.aztlan.antigravity.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The drawer's compartments (v46): four distinct card
 * compartments, and every key the drawer holds lives under
 * exactly one of them — or is the agent brain-mode switch, which
 * is a switch on the drawer's front, not a card. Saving one card
 * can never touch another because the namespaces cannot overlap.
 */
class DrawerKeysTest {

    @Test fun theFourCompartmentsAreDistinct() {
        assertEquals(4, DrawerKeys.COMPARTMENTS.size)
        assertEquals(4, DrawerKeys.COMPARTMENTS.toSet().size)
        // No compartment is a prefix of another (no namespace can
        // swallow a sibling's keys).
        for (a in DrawerKeys.COMPARTMENTS) {
            for (b in DrawerKeys.COMPARTMENTS) {
                if (a != b) assertFalse("$a must not prefix $b", b.startsWith(a))
            }
        }
    }

    @Test fun everyKeyLivesInOneCompartmentOrIsTheBrainSwitch() {
        for (key in DrawerKeys.ALL_KEYS) {
            val inCompartment = DrawerKeys.inCompartment(key)
            val isSwitch = key == DrawerKeys.BRAIN_MODE
            assertTrue(
                "$key must live in a compartment or be the brain-mode switch",
                inCompartment || isSwitch
            )
            assertFalse("$key cannot be both", inCompartment && isSwitch)
        }
    }

    @Test fun eachCardLeadsBackToItsOwnThing() {
        assertTrue(DrawerKeys.GEMINI_API_KEY.startsWith(DrawerKeys.COMPARTMENT_GEMINI))
        assertTrue(DrawerKeys.FIREBASE_PROJECT_ID.startsWith(DrawerKeys.COMPARTMENT_FIREBASE))
        assertTrue(DrawerKeys.FIREBASE_API_KEY.startsWith(DrawerKeys.COMPARTMENT_FIREBASE))
        assertTrue(DrawerKeys.DRIVE_GOOGLE_ACCOUNT.startsWith(DrawerKeys.COMPARTMENT_DRIVE))
        assertTrue(DrawerKeys.NODE_ID.startsWith(DrawerKeys.COMPARTMENT_MERLIN_NODE))
        assertTrue(DrawerKeys.NODE_ENABLED.startsWith(DrawerKeys.COMPARTMENT_MERLIN_NODE))
    }
}
