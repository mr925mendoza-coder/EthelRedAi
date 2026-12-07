package com.aztlan.antigravity.command.data;

import com.aztlan.antigravity.command.core.LocationReport;
import com.aztlan.antigravity.command.core.EventLog;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository layer with REAL persistence (V1.2 fix).
 *
 * The AI Studio Phase 1 draft shipped only in-memory repositories while
 * claiming persistence. These implementations are file-backed using pure
 * java.nio (no third-party dependencies), so they run identically in JVM
 * tests and on Android (pass the app files directory as the base path).
 * Interfaces stay small so a Room/SQLite implementation can replace the
 * file format later without touching callers.
 *
 * Line format: fields separated by '|', each field percent-escaped
 * (% -> %25, | -> %7C, newline -> %0A) so arbitrary detail text is safe.
 * Secrets and key material are NEVER written to these files.
 */
public final class Repositories {

    private Repositories() {}

    // ---------- Events ----------

    public interface EventRepository {
        void append(EventLog.Event event);
        List<EventLog.Event> loadAll();
    }

    public static final class InMemoryEventRepository implements EventRepository {
        private final List<EventLog.Event> events = new ArrayList<>();
        @Override public synchronized void append(EventLog.Event e) { events.add(e); }
        @Override public synchronized List<EventLog.Event> loadAll() { return new ArrayList<>(events); }
    }

    /** Persistent: one escaped line per event, appended to events.log. */
    public static final class FileEventRepository implements EventRepository {
        private final Path file;

        public FileEventRepository(Path directory) {
            try {
                Files.createDirectories(directory);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            this.file = directory.resolve("events.log");
        }

        @Override public synchronized void append(EventLog.Event e) {
            String line = e.timestampMillis + "|" + esc(e.type) + "|"
                    + esc(e.unitId == null ? "" : e.unitId) + "|" + esc(e.detail == null ? "" : e.detail);
            try {
                Files.write(file, (line + "\n").getBytes(StandardCharsets.UTF_8),
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }

        @Override public synchronized List<EventLog.Event> loadAll() {
            List<EventLog.Event> out = new ArrayList<>();
            if (!Files.exists(file)) return out;
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    String[] p = line.split("\\|", -1);
                    if (p.length != 4) continue; // skip corrupt lines, never crash on them
                    out.add(new EventLog.Event(Long.parseLong(p[0]), unesc(p[1]),
                            p[2].isEmpty() ? null : unesc(p[2]), unesc(p[3])));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return out;
        }
    }

    // ---------- Last-known locations ----------

    public interface LocationRepository {
        void save(String unitId, LocationReport report);
        LocationReport load(String unitId);
        Map<String, LocationReport> loadAll();
    }

    /** Persistent: one line per unit, rewritten on save (last-known only). */
    public static final class FileLocationRepository implements LocationRepository {
        private final Path file;
        private final Map<String, LocationReport> cache = new LinkedHashMap<>();

        public FileLocationRepository(Path directory) {
            try {
                Files.createDirectories(directory);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            this.file = directory.resolve("last_locations.log");
            cache.putAll(readFromDisk());
        }

        @Override public synchronized void save(String unitId, LocationReport report) {
            cache.put(unitId, report);
            writeToDisk();
        }

        @Override public synchronized LocationReport load(String unitId) { return cache.get(unitId); }

        @Override public synchronized Map<String, LocationReport> loadAll() {
            return new LinkedHashMap<>(cache);
        }

        private Map<String, LocationReport> readFromDisk() {
            Map<String, LocationReport> out = new LinkedHashMap<>();
            if (!Files.exists(file)) return out;
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    String[] p = line.split("\\|", -1);
                    if (p.length != 6) continue;
                    out.put(unesc(p[0]), new LocationReport(
                            Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                            Long.parseLong(p[3]), unesc(p[4]), Float.parseFloat(p[5])));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return out;
        }

        private void writeToDisk() {
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, LocationReport> e : cache.entrySet()) {
                LocationReport r = e.getValue();
                lines.add(esc(e.getKey()) + "|" + r.latitude + "|" + r.longitude + "|"
                        + r.timestampMillis + "|" + esc(r.source) + "|" + r.accuracyMeters);
            }
            try {
                Files.write(file, lines, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
    }

    // ---------- escaping ----------

    static String esc(String s) {
        return s.replace("%", "%25").replace("|", "%7C").replace("\n", "%0A").replace("\r", "%0D");
    }

    static String unesc(String s) {
        return s.replace("%0D", "\r").replace("%0A", "\n").replace("%7C", "|").replace("%25", "%");
    }
}
