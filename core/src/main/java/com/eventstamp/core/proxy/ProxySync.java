package com.eventstamp.core.proxy;

import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.storage.EventStorage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Best-effort mirror. Only the originating backend can create or undo a stamp. */
public final class ProxySync {
    public static final String CHANNEL = "eventstamp:main";
    public static final String LEGACY_CHANNEL = "EventStamp";
    public static final String VIEW = "eventstamp.proxy.view";
    public static final String EXPORT = "eventstamp.proxy.export";
    private static final String STAMP = "STAMP_NOTIFY";
    private static final String UNDO = "STAMP_UNDO";
    private static final int MAX_BYTES = 32000;

    private final EventStorage storage;
    private final Path undoDir;
    private final Path exports;

    private static final class SessionIndex {
        final String backend;
        final Set<String> ids = new HashSet<>();

        SessionIndex(String backend) {
            this.backend = backend;
        }
    }

    // Keep only recent indexes in memory. Loading the whole file per notification is quadratic.
    private final Map<String, SessionIndex> known = new LinkedHashMap<String, SessionIndex>(16, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, SessionIndex> eldest) {
            return size() > 32;
        }
    };

    public ProxySync(Path pluginDir) {
        storage = new EventStorage(pluginDir.resolve("data"));
        undoDir = pluginDir.resolve("data/undone");
        exports = pluginDir.resolve("exports");
    }

    public static byte[] stamp(EventRecord record) {
        return encode(STAMP, record);
    }

    public static byte[] undo(EventRecord record) {
        return encode(UNDO, record);
    }

    private static byte[] encode(String action, EventRecord record) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF(action);
            out.writeUTF(record.toJson());
        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to encode proxy notification", e);
        }
        if (bytes.size() > MAX_BYTES) throw new IllegalArgumentException("Proxy notification too large");
        return bytes.toByteArray();
    }

    /** The caller must pass the backend name from the proxy connection, never from a client. */
    @SuppressWarnings("unchecked")
    public synchronized void receive(String backend, byte[] payload) throws IOException {
        if (payload.length > MAX_BYTES || backend == null || backend.isEmpty()) {
            throw new IllegalArgumentException("Invalid notification size or source");
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        String action = in.readUTF();
        if (!STAMP.equals(action) && !UNDO.equals(action)) throw new IllegalArgumentException("Unknown action");
        Map<String, Object> map = SimpleJson.parseObject(in.readUTF());
        if (in.available() != 0 || !"SERVER".equals(map.get("authority")) || !(map.get("provenance") instanceof Map)) {
            throw new IllegalArgumentException("Expected one server record");
        }
        ((Map<String, Object>) map.get("provenance")).put("server_name", backend);
        EventRecord record = EventRecord.fromMap(map);
        String session = record.getSessionId();
        String id = record.getId();
        // A differently cased UUID would share the same journal on Windows but use a different index.
        if (!session.equals(session.toLowerCase(Locale.ROOT)) || !id.equals(id.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Expected lowercase UUIDs");
        }
        SessionIndex index = known.computeIfAbsent(session, ignored -> {
            SessionIndex loaded = new SessionIndex(backend);
            for (EventRecord existing : storage.getEventsForSession(session)) {
                if (!backend.equals(existing.getProvenance().getServerName())) {
                    throw new IllegalArgumentException("Session belongs to a different backend");
                }
                loaded.ids.add(existing.getId());
            }
            return loaded;
        });
        if (!backend.equals(index.backend)) throw new IllegalArgumentException("Session belongs to a different backend");

        // A delayed or retried notification must not restore a removed event, even after restart.
        String key = backend + "/" + session + "/" + id;
        Path removed = undoDir.resolve(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString());
        if (UNDO.equals(action)) {
            Files.createDirectories(undoDir);
            Files.write(removed, new byte[0]);
            if (index.ids.contains(id)) storage.removeEvent(session, id);
            index.ids.remove(id);
        } else if (!index.ids.contains(id) && !Files.exists(removed)) {
            storage.saveEvent(record);
            index.ids.add(id);
        }
    }

    /** The caller requires the network-wide VIEW permission before scheduling this command. */
    public synchronized List<String> command(String[] args, boolean mayExport) throws IOException {
        boolean export = args.length > 0 && "export".equalsIgnoreCase(args[0]);
        if (args.length > 2 || (args.length > 0 && !export && !"list".equalsIgnoreCase(args[0]))) {
            return Collections.singletonList("Usage: /proxystamps [list|export] [server]");
        }
        if (export && !mayExport) return Collections.singletonList("Missing permission " + EXPORT);
        List<EventRecord> events = new ArrayList<>();
        for (String session : storage.getSessionIds()) {
            for (EventRecord event : storage.getEventsForSession(session)) {
                if (args.length < 2 || args[1].equalsIgnoreCase(event.getProvenance().getServerName())) {
                    events.add(event);
                }
            }
        }
        if (events.isEmpty()) return Collections.singletonList("No matching stamps received by this proxy.");
        events.sort(Comparator.comparing(event -> Instant.parse(event.getTimestampUtc())));
        if (export) {
            Files.createDirectories(exports);
            Path file = exports.resolve("network-" + UUID.randomUUID() + ".json");
            Files.write(file, ExportEngine.toJson(events).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
            return Collections.singletonList("Exported " + events.size() + " mirrored stamps to exports/" + file.getFileName());
        }
        List<String> lines = new ArrayList<>();
        for (EventRecord event : events.subList(Math.max(0, events.size() - 5), events.size())) {
            String text = event.getTimestampUtc() + " [" + event.getProvenance().getServerName() + "] "
                + event.getPlayer().getName() + " [" + event.getCategory() + "] " + event.getDescription();
            lines.add(text.substring(0, Math.min(256, text.length())).replaceAll("[\\p{Cntrl}\\u00a7]", " "));
        }
        return lines;
    }
}
