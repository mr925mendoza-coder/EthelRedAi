package com.aztlan.antigravity.agentvision.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one ear's restart decision (v46): the dashboard's single
 * SpeechRecognizer restarts only while the senses' gate is open,
 * she is not speaking, the ear is not paused for her speech, it
 * is not already listening, and the error streak has not put it
 * to rest. (The structural half of the pin — exactly one
 * createSpeechRecognizer in the tree — is stated in the v46
 * sheet and verified by grep at seal time.)
 */
class SingleEarTest {

    @Test fun restartsWhenTheGateIsOpenAndAllIsQuiet() {
        assertTrue(
            SingleEar.shouldRestart(
                continuousOpen = true, paused = false, listening = false,
                speaking = false, consecutiveErrors = 0
            )
        )
    }

    @Test fun neverRestartsWhenTheGateIsClosed() {
        assertFalse(
            SingleEar.shouldRestart(
                continuousOpen = false, paused = false, listening = false,
                speaking = false, consecutiveErrors = 0
            )
        )
    }

    @Test fun waitsWhileSheSpeaksOrTheEarIsPaused() {
        assertFalse(
            SingleEar.shouldRestart(true, paused = false, listening = false,
                speaking = true, consecutiveErrors = 0)
        )
        assertFalse(
            SingleEar.shouldRestart(true, paused = true, listening = false,
                speaking = false, consecutiveErrors = 0)
        )
    }

    @Test fun doesNotDoubleStartOrSpinOnErrors() {
        assertFalse(
            SingleEar.shouldRestart(true, paused = false, listening = true,
                speaking = false, consecutiveErrors = 0)
        )
        assertFalse(
            SingleEar.shouldRestart(true, paused = false, listening = false,
                speaking = false, consecutiveErrors = SingleEar.ERROR_REST_THRESHOLD)
        )
        assertTrue(
            SingleEar.shouldRestart(true, paused = false, listening = false,
                speaking = false, consecutiveErrors = SingleEar.ERROR_REST_THRESHOLD - 1)
        )
    }
}
