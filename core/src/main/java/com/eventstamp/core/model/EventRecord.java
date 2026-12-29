package com.eventstamp.core.model;

import com.eventstamp.core.json.SimpleJson;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.*;

public class EventRecord {
    private final String id;
    private final String sessionId;
    private final String category;
    private final String description;
    private final List<String> tags;
    private final String timestampUtc;
    private final long gameTicks;
    private final long monotonicTimeMs;
    private final Long recordingTimeMs;
    private final Long replayStartedMs;
    private final String authority;
    private final PlayerSnapshot player;
    private final PositionSnapshot position;
    private final PlayerStateSnapshot playerState;
    private final List<NearbyPlayerSnapshot> nearbyPlayers;
    private final ProvenanceSnapshot provenance;
    private final EnvironmentSnapshot environment;
    private final String json;

    private EventRecord(Map<String, Object> m) {
        long version = integer(m, "schema_version");
        if (version != 1) throw new UnsupportedOperationException("Unsupported EventStamp schema version " + version);
        id = uuid(m, "id");
        sessionId = uuid(m, "session_id");
        category = text(m, "category");
        description = text(m, "description");
        tags = strings(m, "tags");
        timestampUtc = text(m, "timestamp_utc");
        try {
            Instant.parse(timestampUtc);
        } catch (DateTimeParseException e) {
            throw invalid("timestamp_utc");
        }
        gameTicks = integer(m, "game_ticks");
        if (gameTicks < 0) throw invalid("game_ticks");
        monotonicTimeMs = m.containsKey("monotonic_time_ms") ? integer(m, "monotonic_time_ms") : 0;
        if (monotonicTimeMs < 0) throw invalid("monotonic_time_ms");
        recordingTimeMs = m.get("recording_time_ms") == null ? null : integer(m, "recording_time_ms");
        replayStartedMs = m.get("replay_started_ms") == null ? null : integer(m, "replay_started_ms");
        if (replayStartedMs != null && (replayStartedMs <= 0 || recordingTimeMs == null
                || recordingTimeMs < 0 || recordingTimeMs > Integer.MAX_VALUE)) throw invalid("replay_started_ms");
        authority = text(m, "authority");
        if (!"SERVER".equals(authority) && !"CLIENT".equals(authority) && !"PROXY".equals(authority)) {
            throw invalid("authority");
        }

        Map<String, Object> p = object(m.get("player"), "player");
        player = new PlayerSnapshot(text(p, "uuid"), text(p, "name"), optionalText(p, "team"));
        Map<String, Object> source = object(m.get("provenance"), "provenance");
        provenance = new ProvenanceSnapshot(optionalText(source, "server_name"), text(source, "world_name"),
                text(source, "dimension"));
        Map<String, Object> env = object(m.get("environment"), "environment");
        environment = new EnvironmentSnapshot(text(env, "eventstamp_version"), text(env, "minecraft_version"),
                text(env, "platform"));

        position = readPosition(m.get("position"));
        playerState = readPlayerState(m.get("player_state"));
        List<NearbyPlayerSnapshot> nearby = new ArrayList<>();
        if (m.containsKey("nearby_players")) {
            for (Object item : list(m, "nearby_players")) {
                Map<String, Object> n = object(item, "nearby_players");
                nearby.add(new NearbyPlayerSnapshot(text(n, "uuid"), text(n, "name"), number(n, "distance")));
            }
        }
        nearbyPlayers = Collections.unmodifiableList(nearby);

        // Keep the entire wire record, including optional and nested extension fields, through undo and export.
        json = SimpleJson.stringify(m);
    }

    public int getSchemaVersion() { return 1; }
    public String getId() { return id; }
    public String getSessionId() { return sessionId; }
    public String getCategory() { return category; }
    public String getDescription() { return description; }
    public List<String> getTags() { return tags; }
    public String getTimestampUtc() { return timestampUtc; }
    public long getGameTicks() { return gameTicks; }
    public long getMonotonicTimeMs() { return monotonicTimeMs; }
    public Long getRecordingTimeMs() { return recordingTimeMs; }
    /** Only present when the client sampled the clock of an active ReplayMod recording. */
    public Long getReplayStartedMs() { return replayStartedMs; }
    public String getAuthority() { return authority; }
    public PlayerSnapshot getPlayer() { return player; }
    public PositionSnapshot getPosition() { return position; }
    public PlayerStateSnapshot getPlayerState() { return playerState; }
    public List<NearbyPlayerSnapshot> getNearbyPlayers() { return nearbyPlayers; }
    public ProvenanceSnapshot getProvenance() { return provenance; }
    public EnvironmentSnapshot getEnvironment() { return environment; }

    public Map<String, Object> toMap() { return SimpleJson.parseObject(json); }
    public String toJson() { return json; }

    public static EventRecord fromMap(Map<String, Object> m) {
        return new EventRecord(m);
    }

    private static PositionSnapshot readPosition(Object value) {
        if (value == null) return null;
        Map<String, Object> pos = object(value, "position");
        Double x = pos.containsKey("x") ? number(pos, "x") : null;
        Double y = pos.containsKey("y") ? number(pos, "y") : null;
        Double z = pos.containsKey("z") ? number(pos, "z") : null;
        Float yaw = pos.containsKey("yaw") ? angle(pos, "yaw") : null;
        Float pitch = pos.containsKey("pitch") ? angle(pos, "pitch") : null;
        if (x == null || y == null || z == null) return null;
        return yaw == null || pitch == null ? new PositionSnapshot(x, y, z) : new PositionSnapshot(x, y, z, yaw, pitch);
    }

    private static PlayerStateSnapshot readPlayerState(Object value) {
        if (value == null) return null;
        Map<String, Object> state = object(value, "player_state");
        Double health = state.containsKey("health") ? number(state, "health") : null;
        Long hunger = state.containsKey("hunger") ? integer(state, "hunger") : null;
        List<String> effects = state.containsKey("active_effects") ? strings(state, "active_effects") : null;
        if (health == null || hunger == null) return null;
        if (hunger < Integer.MIN_VALUE || hunger > Integer.MAX_VALUE) throw invalid("hunger");
        return new PlayerStateSnapshot(health, hunger.intValue(), effects);
    }

    private static IllegalArgumentException invalid(String key) {
        return new IllegalArgumentException("Invalid or missing event field " + key);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value, String key) {
        if (!(value instanceof Map)) throw invalid(key);
        return (Map<String, Object>) value;
    }

    private static List<?> list(Map<String, Object> m, String key) {
        if (!(m.get(key) instanceof List)) throw invalid(key);
        return (List<?>) m.get(key);
    }

    private static List<String> strings(Map<String, Object> m, String key) {
        List<String> values = new ArrayList<>();
        for (Object value : list(m, key)) {
            if (!(value instanceof String)) throw invalid(key);
            values.add((String) value);
        }
        return Collections.unmodifiableList(values);
    }

    private static String text(Map<String, Object> m, String key) {
        if (!(m.get(key) instanceof String)) throw invalid(key);
        return (String) m.get(key);
    }

    private static String optionalText(Map<String, Object> m, String key) {
        return m.get(key) == null ? null : text(m, key);
    }

    private static String uuid(Map<String, Object> m, String key) {
        String value = text(m, key);
        if (!UUID.fromString(value).toString().equalsIgnoreCase(value)) throw invalid(key);
        return value;
    }

    private static long integer(Map<String, Object> m, String key) {
        Object value = m.get(key);
        if (value instanceof Integer || value instanceof Long) return ((Number) value).longValue();
        if (value instanceof BigDecimal) {
            try {
                return ((BigDecimal) value).longValueExact();
            } catch (ArithmeticException e) {
                throw invalid(key);
            }
        }
        throw invalid(key);
    }

    private static double number(Map<String, Object> m, String key) {
        Object value = m.get(key);
        if (!(value instanceof Number) || !Double.isFinite(((Number) value).doubleValue())) throw invalid(key);
        return ((Number) value).doubleValue();
    }

    private static float angle(Map<String, Object> m, String key) {
        float value = (float) number(m, key);
        if (!Float.isFinite(value)) throw invalid(key);
        return value;
    }

    public static class Builder {
        private final Map<String, Object> fields = new LinkedHashMap<>();

        public Builder() {
            fields.put("schema_version", 1);
            category("CUSTOM");
            description("");
            tags(Collections.emptyList());
            gameTicks(0);
            monotonicTimeMs(0);
            recordingTimeMs(null);
            authority("SERVER");
            player(new PlayerSnapshot("", "unknown", null));
            nearbyPlayers(Collections.emptyList());
            provenance(new ProvenanceSnapshot(null, "unknown", "unknown"));
            environment(new EnvironmentSnapshot("1.0.0", "unknown", "unknown"));
        }

        public Builder id(String id) { fields.put("id", id); return this; }
        public Builder sessionId(String id) { fields.put("session_id", id); return this; }
        public Builder category(String category) { fields.put("category", category); return this; }
        public Builder description(String description) { fields.put("description", description); return this; }
        public Builder tags(List<String> tags) { fields.put("tags", tags); return this; }
        public Builder timestampUtc(String timestamp) { fields.put("timestamp_utc", timestamp); return this; }
        public Builder gameTicks(long ticks) { fields.put("game_ticks", ticks); return this; }
        public Builder monotonicTimeMs(long time) { fields.put("monotonic_time_ms", time); return this; }
        public Builder recordingTimeMs(Long time) { fields.put("recording_time_ms", time); return this; }
        public Builder replayClock(long startedMs, int timeMs) {
            fields.put("replay_started_ms", startedMs);
            return recordingTimeMs((long) timeMs);
        }
        public Builder sessionElapsed(long elapsed) {
            monotonicTimeMs(elapsed);
            if (!fields.containsKey("replay_started_ms")) recordingTimeMs(elapsed);
            return this;
        }
        public Builder authority(String authority) { fields.put("authority", authority); return this; }
        public Builder player(PlayerSnapshot player) { fields.put("player", player.toMap()); return this; }
        public Builder position(PositionSnapshot pos) { fields.put("position", pos == null ? null : pos.toMap()); return this; }
        public Builder playerState(PlayerStateSnapshot state) { fields.put("player_state", state == null ? null : state.toMap()); return this; }
        public Builder provenance(ProvenanceSnapshot source) { fields.put("provenance", source.toMap()); return this; }
        public Builder environment(EnvironmentSnapshot env) { fields.put("environment", env.toMap()); return this; }

        public Builder nearbyPlayers(List<NearbyPlayerSnapshot> nearby) {
            List<Map<String, Object>> players = new ArrayList<>();
            for (NearbyPlayerSnapshot p : nearby) players.add(p.toMap());
            fields.put("nearby_players", players);
            return this;
        }

        public EventRecord build() {
            Map<String, Object> record = new LinkedHashMap<>(fields);
            record.computeIfAbsent("id", key -> UUID.randomUUID().toString());
            record.computeIfAbsent("session_id", key -> UUID.randomUUID().toString());
            record.computeIfAbsent("timestamp_utc", key -> Instant.now().toString());
            return new EventRecord(record);
        }
    }
}
