package com.aztlan.antigravity.command.core;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** In-memory event history (spec section 20). Never log secrets or key material. */
public final class EventLog {

    public static final class Event {
        public final long timestampMillis;
        public final String type;
        public final String unitId;
        public final String detail;

        public Event(long ts, String type, String unitId, String detail) {
            this.timestampMillis = ts;
            this.type = type;
            this.unitId = unitId;
            this.detail = detail;
        }

        @Override public String toString() {
            SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            return fmt.format(new Date(timestampMillis)) + "Z " + type
                    + (unitId != null ? " " + unitId : "")
                    + (detail != null && !detail.isEmpty() ? " — " + detail : "");
        }
    }

    private final List<Event> events = new ArrayList<>();
    private final com.aztlan.antigravity.command.data.Repositories.EventRepository repository;

    public EventLog() { this(null); }

    /** With a repository, history is loaded at startup and every event persists. */
    public EventLog(com.aztlan.antigravity.command.data.Repositories.EventRepository repository) {
        this.repository = repository;
        if (repository != null) events.addAll(repository.loadAll());
    }

    public synchronized void add(long ts, String type, String unitId, String detail) {
        Event e = new Event(ts, type, unitId, detail);
        events.add(e);
        if (repository != null) repository.append(e);
    }

    public synchronized List<Event> all() {
        return new ArrayList<>(events);
    }

    public synchronized String renderLast(int max) {
        StringBuilder sb = new StringBuilder();
        int from = Math.max(0, events.size() - max);
        for (int i = events.size() - 1; i >= from; i--) {
            sb.append(events.get(i).toString()).append('\n');
        }
        return sb.toString();
    }

    public synchronized int size() { return events.size(); }
}
