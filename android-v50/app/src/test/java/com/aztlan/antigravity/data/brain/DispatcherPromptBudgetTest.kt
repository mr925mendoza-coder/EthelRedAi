package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The dispatcher purse pin (v46): the missing bench pin from the
 * v45 field failure. v45's dispatcher prompt stuffed both NATIVE
 * JSON declaration shelves into every call — ≈6,300 chars,
 * ≈1,600–2,100 estimated tokens into the bundled model's
 * 1,024-token purse — so every ELM dispatch died inside the
 * engine ("Input token ids are too long"). The bench pinned the
 * shelf's CONTENTS; nothing pinned the prompt's SIZE. These tests
 * pin the size, the budget check, and the model's declared purse.
 */
class DispatcherPromptBudgetTest {

    @Test fun theDispatcherPromptFitsTheDispatchCap() {
        val prompt = BrainPrompts.dispatcherPrompt("take off")
        val estimated = PromptBudget.estimateTokens(prompt)
        assertTrue(
            "dispatcher prompt must estimate ≤ ${PromptBudget.DISPATCH_CAP_TOKENS} tokens " +
                "against the bundled 1024 budget; was $estimated (${prompt.length} chars)",
            estimated <= PromptBudget.DISPATCH_CAP_TOKENS
        )
        assertTrue(
            PromptBudget.check(prompt) is PromptBudget.Verdict.Fits
        )
    }

    @Test fun theDispatcherPromptWithAContractStillFits() {
        val emptyBook = java.nio.file.Files.createTempDirectory("v46-contract").toFile()
        val contract = com.aztlan.antigravity.data.shadow.FlightContract.assemble(
            emptyBook, "tello",
            com.aztlan.antigravity.data.shadow.FlightContract.telemetryLine(
                "tello", true, false, 87, -1, "PHONE_A", "ELM"
            ),
            "take off", 4, 700
        )
        val prompt = BrainPrompts.dispatcherPrompt("take off", contract)
        val estimated = PromptBudget.estimateTokens(prompt)
        assertTrue(
            "dispatcher prompt + contract must estimate ≤ ${PromptBudget.DISPATCH_CAP_TOKENS}; was $estimated",
            estimated <= PromptBudget.DISPATCH_CAP_TOKENS
        )
    }

    @Test fun theNativeShelvesWouldNotFitWhichIsWhyTheyNoLongerRide() {
        // The v45 shape, measured: both native declaration prompts
        // together blow the cap on their own. This is the failure
        // mode the compact shelves replaced — pinned so a future
        // build cannot quietly re-stuff them.
        val native = FlightToolShelf.buildNativeDeclarationPrompt() +
            com.aztlan.antigravity.data.shadow.ShadowToolShelf.buildNativeDeclarationPrompt()
        assertTrue(
            PromptBudget.check(native) is PromptBudget.Verdict.Over
        )
    }

    @Test fun anOverBudgetPromptIsRefusedInWords() {
        val huge = "x".repeat(PromptBudget.DISPATCH_CAP_TOKENS * PromptBudget.CHARS_PER_TOKEN + 300)
        val verdict = PromptBudget.check(huge)
        assertTrue(verdict is PromptBudget.Verdict.Over)
        val statement = PromptBudget.overBudgetStatement(verdict as PromptBudget.Verdict.Over)
        assertTrue(statement.contains("too big for the local brain's purse"))
        assertTrue(statement.contains("refused the call"))
    }

    @Test fun theCapScalesWithTheDeclaredPurse() {
        assertEquals(800, PromptBudget.capFor(1024))
        assertEquals(4096 - PromptBudget.REPLY_RESERVE_TOKENS, PromptBudget.capFor(4096))
        assertEquals(1, PromptBudget.capFor(10))
    }

    @Test fun theEstimatorRoundsUp() {
        assertEquals(0, PromptBudget.estimateTokens(""))
        assertEquals(1, PromptBudget.estimateTokens("ab"))
        assertEquals(1, PromptBudget.estimateTokens("abc"))
        assertEquals(2, PromptBudget.estimateTokens("abcd"))
    }

    @Test fun theModelBudgetIsReadFromTheFileName() {
        // The rule is pinned here, in PromptBudget — LiteRtLmBrain
        // .tokenBudgetFor delegates to it (LiteRtLmBrain's class is
        // JDK 21 bytecode and cannot load on this bench's JDK 17
        // test JVM; the delegation is one line, read in the tree).
        assertEquals(1024, PromptBudget.budgetDeclaredBy("mobile_actions_q8_ekv1024.litertlm"))
        assertEquals(4096, PromptBudget.budgetDeclaredBy("mobile_actions_q8_ekv4096.litertlm"))
        assertEquals(1024, PromptBudget.budgetDeclaredBy("some_model.litertlm"))
        assertEquals(1024, PromptBudget.budgetDeclaredBy(null))
        assertEquals(1024, PromptBudget.budgetDeclaredBy(""))
    }
}
