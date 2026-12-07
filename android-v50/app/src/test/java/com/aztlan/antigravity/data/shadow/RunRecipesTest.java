package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/**
 * JVM tests for v44's run-recipes book (RunRecipes): write/read
 * round trip, dedup by intent+inputs hash, falls recorded AS
 * falls with their reason, the lookup ("how did Teach do this"),
 * the trims — and the REDACTION LAW: fixture secrets (a Google
 * API key, a Bearer token, a key= query value, a labelled
 * password) must NEVER land in the book, in any field.
 */
public class RunRecipesTest {

    private File workspace() throws Exception {
        return Files.createTempDirectory("recipes").toFile();
    }

    private String bookText(File root) throws Exception {
        File file = RunRecipes.storeFile(root);
        if (!file.isFile()) return "";
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void writeReadRoundTrip() throws Exception {
        File root = workspace();
        RunRecipes.Recipe recipe = RunRecipes.draft(
                1000L, "teach_lookup", "kelpie",
                Arrays.asList("gateway:escort", "gemini:teach-lookup", "gate:learn"),
                true, "", "learned:kelpie", "gemini");
        assertTrue(RunRecipes.append(root, recipe));
        List<RunRecipes.Recipe> all = RunRecipes.readAll(root);
        assertEquals(1, all.size());
        assertEquals("teach_lookup", all.get(0).intent);
        assertEquals("kelpie", all.get(0).inputs);
        assertEquals(RunRecipes.OUTCOME_ANSWERED, all.get(0).outcome);
        assertEquals("learned:kelpie", all.get(0).pointer);
        assertEquals(3, all.get(0).steps.size());
        assertFalse(all.get(0).hash.isEmpty());
    }

    @Test
    public void duplicatesAreNotWrittenTwice() throws Exception {
        File root = workspace();
        RunRecipes.Recipe first = RunRecipes.draft(
                1000L, "egm_talk", "what is the weather", Arrays.asList("gateway:escort"),
                true, "", "", "gemini");
        RunRecipes.Recipe sameRun = RunRecipes.draft(
                2000L, "egm_talk", "what is the weather", Arrays.asList("gateway:escort"),
                true, "", "", "gemini");
        assertTrue(RunRecipes.append(root, first));
        assertFalse("same intent+inputs must dedup", RunRecipes.append(root, sameRun));
        assertEquals(1, RunRecipes.readAll(root).size());
        // Different inputs = a different run.
        RunRecipes.Recipe other = RunRecipes.draft(
                3000L, "egm_talk", "what is the battery", Arrays.asList("gateway:escort"),
                true, "", "", "gemini");
        assertTrue(RunRecipes.append(root, other));
        assertEquals(2, RunRecipes.readAll(root).size());
    }

    @Test
    public void fallsAreRecordedAsFallsWithTheReason() throws Exception {
        File root = workspace();
        RunRecipes.Recipe fall = RunRecipes.draft(
                1000L, "vision_look", "look at the field",
                Arrays.asList("gateway:escort", "gemini:vision-look"),
                false, "couldn't reach Gemini (timeout)", "", "gemini");
        assertTrue(RunRecipes.append(root, fall));
        RunRecipes.Recipe read = RunRecipes.readAll(root).get(0);
        assertEquals(RunRecipes.OUTCOME_FELL, read.outcome);
        assertTrue(read.reason.contains("couldn't reach Gemini"));
        assertTrue(RunRecipes.describe(read).contains("It fell"));
    }

    @Test
    public void secretsNeverLandInTheBook() throws Exception {
        File root = workspace();
        String poisoned = "define kelpie with key AIzaSyFixtureKey1234567890abcdef " +
                "and Bearer ya29.fixture-token-123 and ?key=AIzaSyOtherKey987654321 " +
                "and api_key: hunter2fixture and password=fixturepass";
        RunRecipes.Recipe recipe = RunRecipes.draft(
                1000L, "teach_lookup", poisoned,
                Arrays.asList("call https://x.test/?key=AIzaSyStepKey123456789"),
                false, "failed with token: fixture-token-999", "", "gemini");
        assertTrue(RunRecipes.append(root, recipe));
        String book = bookText(root);
        assertFalse(book.contains("AIzaSyFixtureKey"));
        assertFalse(book.contains("ya29.fixture-token"));
        assertFalse(book.contains("AIzaSyOtherKey"));
        assertFalse(book.contains("hunter2fixture"));
        assertFalse(book.contains("fixturepass"));
        assertFalse(book.contains("AIzaSyStepKey"));
        assertFalse(book.contains("fixture-token-999"));
        assertTrue(book.contains("[redacted"));
    }

    @Test
    public void inputsAreTrimmedToTheCap() {
        StringBuilder longInput = new StringBuilder();
        for (int i = 0; i < 60; i++) longInput.append("word ");
        RunRecipes.Recipe recipe = RunRecipes.draft(
                1L, "egm_dispatch", longInput.toString(),
                Arrays.asList("a step that is also quite long and keeps going "
                        + "well beyond the step cap for sure yes indeed"),
                true, "", "", "gemini");
        assertTrue(recipe.inputs.length() <= RunRecipes.MAX_INPUT_CHARS);
        assertTrue(recipe.steps.get(0).length() <= RunRecipes.MAX_STEP_CHARS);
    }

    @Test
    public void lookupFindsByIntentInputsAndPointer() throws Exception {
        File root = workspace();
        RunRecipes.append(root, RunRecipes.draft(1L, "teach_lookup", "kelpie",
                Arrays.asList("s"), true, "", "learned:kelpie", "gemini"));
        RunRecipes.append(root, RunRecipes.draft(2L, "vision_look", "the north field",
                Arrays.asList("s"), true, "", "", "gemini"));
        assertEquals(1, RunRecipes.lookup(root, "kelpie", 3).size());
        assertEquals(1, RunRecipes.lookup(root, "vision", 3).size());
        assertEquals(2, RunRecipes.lookup(root, "", 3).size());
        assertTrue(RunRecipes.lookup(root, "nonexistent", 3).isEmpty());
        // Newest first.
        assertEquals("vision_look", RunRecipes.lookup(root, "", 3).get(0).intent);
    }
}
