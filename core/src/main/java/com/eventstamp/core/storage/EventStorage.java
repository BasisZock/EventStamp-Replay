package com.eventstamp.core.storage;

import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EventRecord;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

/** One writer per data directory. All reads and writes share the same lock. */
public class EventStorage {
    private static final Pattern UUID_PATTERN = Pattern.compile(
        "(?i)[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private final Path eventsDir;
    private final Path sessionsFile;
    private List<Session> sessions = new ArrayList<>();

    public static final class Session {
        public final String id;
        public final long startedMs;
        public final Long stoppedMs;

        private Session(String id, long startedMs, Long stoppedMs) {
            requireSessionId(id);
            this.id = id;
            this.startedMs = startedMs;
            this.stoppedMs = stoppedMs;
        }

        private Map<String, Object> metadata() {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("id", id);
            values.put("started_ms", startedMs);
            values.put("stopped_ms", stoppedMs);
            return values;
        }
    }

    public EventStorage(Path baseDir) {
        this.eventsDir = baseDir.resolve("events");
        this.sessionsFile = baseDir.resolve("sessions.json");
        try {
            Files.createDirectories(eventsDir);
            if (!Files.notExists(sessionsFile)) {
                for (Object value : SimpleJson.parseArray(new String(Files.readAllBytes(sessionsFile), UTF_8))) {
                    Map<?, ?> entry = (Map<?, ?>) value;
                    Number stop = (Number) entry.get("stopped_ms");
                    sessions.add(new Session((String) entry.get("id"), ((Number) entry.get("started_ms")).longValue(),
                        stop == null ? null : stop.longValue()));
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot load EventStamp data in " + baseDir, e);
        }
    }

    public synchronized Session resumeSession() {
        return sessions.isEmpty() ? startSession() : sessions.get(sessions.size() - 1);
    }

    public synchronized Session startSession() { return changeSession(true); }
    public synchronized Session stopSession() { return changeSession(false); }

    private Session changeSession(boolean start) {
        List<Session> next = new ArrayList<>(sessions);
        long now = System.currentTimeMillis();
        if (!next.isEmpty()) {
            int last = next.size() - 1;
            Session previous = next.get(last);
            if (previous.stoppedMs == null) {
                next.set(last, new Session(previous.id, previous.startedMs, now));
            } else if (!start) {
                return previous;
            }
        } else if (!start) {
            throw new IllegalStateException("No session to stop");
        }
        if (start) next.add(new Session(UUID.randomUUID().toString(), now, null));
        List<Map<String, Object>> manifest = new ArrayList<>();
        for (Session session : next) manifest.add(session.metadata());
        replace(sessionsFile, writer -> writer.write(SimpleJson.stringify(manifest)));
        sessions = next;
        return next.get(next.size() - 1);
    }

    /** Includes empty local sessions and older or forwarded JSONL files without a manifest. */
    public synchronized List<String> getSessionIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (Session session : sessions) ids.add(session.id);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(eventsDir, "*.jsonl")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                String id = name.substring(0, name.length() - ".jsonl".length());
                if (UUID_PATTERN.matcher(id).matches() && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    ids.add(id);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list EventStamp sessions", e);
        }
        return new ArrayList<>(ids);
    }

    private static void requireSessionId(String id) {
        if (id == null || !UUID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Expected a session UUID");
        }
    }

    private Path eventFile(String id) {
        requireSessionId(id);
        Path file = eventsDir.resolve(id + ".jsonl");
        if (Files.isSymbolicLink(file)) throw new IllegalArgumentException("Unsafe session file");
        return file;
    }

    public synchronized void saveEvent(EventRecord record) {
        Path file = eventFile(record.getSessionId());
        byte[] line = (record.toJson() + "\n").getBytes(UTF_8);
        try (RandomAccessFile out = new RandomAccessFile(file.toFile(), "rw")) {
            // A crash can leave a partial line. Keep it separate from the next successful stamp.
            if (out.length() > 0) {
                out.seek(out.length() - 1);
                if (out.read() != '\n') out.write('\n');
            }
            out.write(line);
            out.getFD().sync();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save stamp " + record.getId(), e);
        }
    }

    public List<EventRecord> getEventsForSession(String sessionId) {
        return read(sessionId, event -> true, 0, Integer.MAX_VALUE, true);
    }

    /** Read only matching rows up to the requested page. Partial reads never rewrite files. */
    public List<EventRecord> getPage(String sessionId, Predicate<EventRecord> filter, int offset, int limit) {
        if (offset < 0 || limit < 1) throw new IllegalArgumentException("Invalid pagination");
        return read(sessionId, filter, offset, limit, false);
    }

    private synchronized List<EventRecord> read(String sessionId, Predicate<EventRecord> filter,
                                               int offset, int limit, boolean repair) {
        Path file = eventFile(sessionId);
        List<EventRecord> events = new ArrayList<>();
        if (Files.notExists(file)) return events;
        List<String> corrupt = new ArrayList<>();
        try (BufferedReader input = new BufferedReader(new InputStreamReader(Files.newInputStream(file), UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                EventRecord event;
                try {
                    event = EventRecord.fromMap(SimpleJson.parseObject(line));
                    if (!sessionId.equalsIgnoreCase(event.getSessionId())) throw new IllegalArgumentException("Wrong session");
                } catch (IllegalArgumentException ex) {
                    if (repair) corrupt.add(line);
                    continue;
                }
                if (!filter.test(event)) continue;
                if (offset > 0) {
                    offset--;
                    continue;
                }
                events.add(event);
                if (events.size() == limit) break;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        if (!corrupt.isEmpty()) {
            Path recovery = eventsDir.resolve(sessionId + ".recovery.log");
            try {
                Files.write(recovery, corrupt, UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND,
                    StandardOpenOption.SYNC, LinkOption.NOFOLLOW_LINKS);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot preserve damaged stamps in " + recovery, e);
            }
            rewrite(file, events);
        }
        return events;
    }

    public boolean undoLastEvent(String sessionId, String playerUuid) {
        return undoLastRecord(sessionId, playerUuid) != null;
    }

    public EventRecord undoLastRecord(String sessionId, String playerUuid) {
        return removeLast(sessionId, event -> playerUuid == null ||
            (event.getPlayer() != null && playerUuid.equals(event.getPlayer().getUuid())));
    }

    public boolean removeEvent(String sessionId, String eventId) {
        return removeLast(sessionId, event -> event.getId().equals(eventId)) != null;
    }

    private synchronized EventRecord removeLast(String sessionId, Predicate<EventRecord> matches) {
        List<EventRecord> events = getEventsForSession(sessionId);
        for (int i = events.size() - 1; i >= 0; i--) {
            if (matches.test(events.get(i))) {
                EventRecord removed = events.remove(i);
                rewrite(eventFile(sessionId), events);
                return removed;
            }
        }
        return null;
    }

    private static void rewrite(Path file, List<EventRecord> events) {
        replace(file, writer -> {
            for (EventRecord event : events) {
                writer.write(event.toJson());
                writer.write('\n');
            }
        });
    }

    private interface Content {
        void write(Writer writer) throws IOException;
    }

    private static void replace(Path file, Content content) {
        try {
            Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
            try {
                try (FileOutputStream stream = new FileOutputStream(temp.toFile());
                     Writer writer = new BufferedWriter(new OutputStreamWriter(stream, UTF_8))) {
                    content.write(writer);
                    writer.flush();
                    stream.getFD().sync();
                }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot replace " + file, e);
        }
    }
}
