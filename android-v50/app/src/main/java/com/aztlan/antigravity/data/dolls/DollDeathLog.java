package com.aztlan.antigravity.data.dolls;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The dolls' death book (EthelRedAi v41): every agent-process death
 * and resurrection, written down in the open — the same discipline
 * as her crash black box and Tepeu's dead-man switch, one level up.
 *
 * The main process watches the :brain and :shadow binders. When one
 * dies, the death is appended here (agent_deaths.log in her files
 * dir, readable from every process — same sandbox) and the watchdog
 * restarts the dead doll. The restart DECISION is pure logic in
 * this file (JVM-tested): a doll that keeps dying is not restarted
 * forever — after {@link #MAX_DEATHS_IN_WINDOW} deaths inside
 * {@link #WINDOW_MS} the watchdog stops, states it, and the feature
 * degrades in words (the v40 in-process fallbacks and the
 * deterministic door keep working; nothing fails silently).
 *
 * What Android does and does not guarantee, stated plainly:
 * a bound service's process death IS delivered (binder death /
 * onServiceDisconnected) — that part is reliable. Nothing
 * guarantees the restarted process will stay up; that is what the
 * backoff + give-up rule here is for.
 *
 * Pure Java: JVM-unit-testable.
 */
public final class DollDeathLog {

    private DollDeathLog() { }

    public static final String FILE_NAME = "agent_deaths.log";

    /** Deaths tolerated inside the window before auto-restart gives up. */
    public static final int MAX_DEATHS_IN_WINDOW = 5;
    /** The give-up window: 10 minutes. */
    public static final long WINDOW_MS = 10L * 60L * 1000L;
    /** First restart delay; doubles per recent death, capped. */
    public static final long BASE_DELAY_MS = 1_000L;
    public static final long MAX_DELAY_MS = 30_000L;

    /** One recorded event: a death or a restart. */
    public static final class Event {
        public final long atMs;
        public final String agent;
        public final String kind; // "death" or "restart"
        public final String detail;

        public Event(long atMs, String agent, String kind, String detail) {
            this.atMs = atMs;
            this.agent = agent == null ? "" : agent;
            this.kind = kind == null ? "" : kind;
            this.detail = detail == null ? "" : detail;
        }

        public String format() {
            return atMs + "|" + clean(agent) + "|" + clean(kind) + "|" + clean(detail);
        }

        public static Event parse(String line) {
            if (line == null) return null;
            String[] parts = line.split("\\|", 4);
            if (parts.length < 3) return null;
            long at;
            try {
                at = Long.parseLong(parts[0].trim());
            } catch (NumberFormatException bad) {
                return null;
            }
            return new Event(at, parts[1], parts[2], parts.length > 3 ? parts[3] : "");
        }

        private static String clean(String text) {
            return text.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
        }
    }

    /** The watchdog's decision after a death. */
    public static final class RestartDecision {
        public final boolean shouldRestart;
        public final long delayMs;
        /** Deaths by this agent inside the window, including this one. */
        public final int recentDeaths;
        /** Why not, when shouldRestart is false ("" otherwise). */
        public final String giveUpReason;

        RestartDecision(boolean shouldRestart, long delayMs, int recentDeaths, String giveUpReason) {
            this.shouldRestart = shouldRestart;
            this.delayMs = delayMs;
            this.recentDeaths = recentDeaths;
            this.giveUpReason = giveUpReason == null ? "" : giveUpReason;
        }
    }

    /**
     * The pure decision: given the full event history and the agent
     * that just died, restart or give up — and after what delay.
     */
    public static RestartDecision decide(List<Event> history, String agent, long nowMs) {
        int recent = 0;
        if (history != null) {
            for (Event event : history) {
                if (event == null) continue;
                if (!"death".equals(event.kind)) continue;
                if (!event.agent.equals(agent)) continue;
                if (nowMs - event.atMs <= WINDOW_MS && event.atMs <= nowMs) recent++;
            }
        }
        if (recent > MAX_DEATHS_IN_WINDOW) {
            return new RestartDecision(false, 0L, recent,
                    "the " + agent + " doll died " + recent + " times in "
                            + (WINDOW_MS / 60000L) + " minutes — auto-restart stopped; "
                            + "it stays down until the app restarts");
        }
        long delay = BASE_DELAY_MS;
        for (int i = 1; i < recent; i++) {
            delay = Math.min(MAX_DELAY_MS, delay * 2L);
        }
        return new RestartDecision(true, delay, recent, "");
    }

    // --- the file ---------------------------------------------------------

    public static File logFile(File filesDir) {
        return filesDir == null ? null : new File(filesDir, FILE_NAME);
    }

    /** Reads every parseable event; a missing/corrupt file is an empty history, never a throw. */
    public static List<Event> read(File file) {
        List<Event> events = new ArrayList<>();
        if (file == null || !file.isFile()) return events;
        try {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                Event event = Event.parse(line);
                if (event != null) events.add(event);
            }
        } catch (Throwable ignored) {
            // The death book must never take the watcher down with it.
        }
        return events;
    }

    /** Appends one event; returns false (never throws) when the write failed. */
    public static boolean append(File file, Event event) {
        if (file == null || event == null) return false;
        try {
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            String line = event.format() + "\n";
            Files.write(file.toPath(), line.getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Records a death and returns the restart decision in one step —
     * the watchdog's whole bookkeeping, so the Android side stays a
     * thin shell over tested logic.
     */
    public static RestartDecision recordDeath(File file, String agent, String detail, long nowMs) {
        append(file, new Event(nowMs, agent, "death", detail));
        return decide(read(file), agent, nowMs);
    }

    /** Records a successful resurrection. */
    public static void recordRestart(File file, String agent, long nowMs) {
        append(file, new Event(nowMs, agent, "restart", "doll bound again"));
    }

    /** The newest death line for an agent, in words — for status reports. */
    public static String lastDeathLine(List<Event> history, String agent) {
        if (history == null) return "";
        for (int i = history.size() - 1; i >= 0; i--) {
            Event event = history.get(i);
            if (event != null && "death".equals(event.kind) && event.agent.equals(agent)) {
                return "last " + agent + " death: " + event.detail;
            }
        }
        return "";
    }
}
