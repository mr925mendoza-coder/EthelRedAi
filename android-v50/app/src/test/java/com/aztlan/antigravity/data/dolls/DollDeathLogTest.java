package com.aztlan.antigravity.data.dolls;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The death book: resurrection bookkeeping must be a decision, not
 * a hope — first death restarts fast, repeated deaths back off,
 * and a doll that keeps dying inside the window is left down with
 * the reason stated.
 */
public class DollDeathLogTest {

    private static DollDeathLog.Event death(String agent, long atMs) {
        return new DollDeathLog.Event(atMs, agent, "death", "binder disconnected");
    }

    @Test
    public void firstDeathRestartsAtBaseDelay() {
        List<DollDeathLog.Event> history = new ArrayList<>();
        history.add(death("brain", 1_000_000L));
        DollDeathLog.RestartDecision decision =
                DollDeathLog.decide(history, "brain", 1_000_000L);
        assertTrue(decision.shouldRestart);
        assertEquals(DollDeathLog.BASE_DELAY_MS, decision.delayMs);
        assertEquals(1, decision.recentDeaths);
    }

    @Test
    public void repeatedDeathsBackOffExponentially() {
        List<DollDeathLog.Event> history = new ArrayList<>();
        long now = 1_000_000L;
        history.add(death("shadow", now - 3000));
        history.add(death("shadow", now - 2000));
        history.add(death("shadow", now - 1000));
        history.add(death("shadow", now));
        DollDeathLog.RestartDecision decision = DollDeathLog.decide(history, "shadow", now);
        assertTrue(decision.shouldRestart);
        assertEquals(4, decision.recentDeaths);
        assertEquals(DollDeathLog.BASE_DELAY_MS * 8, decision.delayMs);
    }

    @Test
    public void tooManyDeathsInWindowGivesUpWithReason() {
        List<DollDeathLog.Event> history = new ArrayList<>();
        long now = 1_000_000L;
        for (int i = 0; i < DollDeathLog.MAX_DEATHS_IN_WINDOW + 1; i++) {
            history.add(death("brain", now - i * 1000L));
        }
        DollDeathLog.RestartDecision decision = DollDeathLog.decide(history, "brain", now);
        assertFalse(decision.shouldRestart);
        assertFalse(decision.giveUpReason.isEmpty());
    }

    @Test
    public void oldDeathsFallOutOfTheWindow() {
        List<DollDeathLog.Event> history = new ArrayList<>();
        long now = 100_000_000L;
        for (int i = 0; i < DollDeathLog.MAX_DEATHS_IN_WINDOW + 3; i++) {
            history.add(death("brain", now - DollDeathLog.WINDOW_MS - 1000L - i));
        }
        history.add(death("brain", now));
        DollDeathLog.RestartDecision decision = DollDeathLog.decide(history, "brain", now);
        assertTrue(decision.shouldRestart);
        assertEquals(1, decision.recentDeaths);
    }

    @Test
    public void otherAgentsDeathsDoNotCount() {
        List<DollDeathLog.Event> history = new ArrayList<>();
        long now = 1_000_000L;
        for (int i = 0; i < DollDeathLog.MAX_DEATHS_IN_WINDOW + 2; i++) {
            history.add(death("shadow", now - i));
        }
        history.add(death("brain", now));
        DollDeathLog.RestartDecision decision = DollDeathLog.decide(history, "brain", now);
        assertTrue(decision.shouldRestart);
        assertEquals(1, decision.recentDeaths);
    }

    @Test
    public void recordDeathAppendsAndReadsBack() throws Exception {
        File dir = Files.createTempDirectory("doll-deaths").toFile();
        File file = DollDeathLog.logFile(dir);
        DollDeathLog.RestartDecision decision =
                DollDeathLog.recordDeath(file, "brain", "native crash", 5_000L);
        assertTrue(decision.shouldRestart);
        DollDeathLog.recordRestart(file, "brain", 6_500L);
        List<DollDeathLog.Event> history = DollDeathLog.read(file);
        assertEquals(2, history.size());
        assertEquals("death", history.get(0).kind);
        assertEquals("native crash", history.get(0).detail);
        assertEquals("restart", history.get(1).kind);
        String line = DollDeathLog.lastDeathLine(history, "brain");
        assertTrue(line.contains("native crash"));
        assertEquals("", DollDeathLog.lastDeathLine(history, "shadow"));
    }

    @Test
    public void eventFormatSurvivesPipesInDetail() {
        DollDeathLog.Event event = new DollDeathLog.Event(
                42L, "brain", "death", "died | badly\ntwice");
        DollDeathLog.Event parsed = DollDeathLog.Event.parse(event.format());
        assertEquals(42L, parsed.atMs);
        assertEquals("brain", parsed.agent);
        assertFalse(parsed.detail.contains("|"));
        assertFalse(parsed.detail.contains("\n"));
    }
}
