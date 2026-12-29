package com.eventstamp.core;

import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerStateSnapshot;
import com.eventstamp.core.model.PositionSnapshot;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import static org.junit.Assert.*;

public class EventCodecTest {
    @Test
    public void readsContractFixtureAndHistoricalPaperRecords() throws Exception {
        Path root = Files.isDirectory(Paths.get("contracts")) ? Paths.get("") : Paths.get("..");
        for (String file : Arrays.asList("contracts/fixtures/sample_event.json",
                "contracts/fixtures/legacy-paper-1.8.8.json",
                "contracts/fixtures/legacy-paper-1.21.4.json")) {
            Map<String, Object> input = SimpleJson.parseObject(new String(Files.readAllBytes(root.resolve(file)), StandardCharsets.UTF_8));
            EventRecord event = EventRecord.fromMap(input);
            assertEquals(input, event.toMap());
            assertEquals(input, SimpleJson.parseObject(event.toJson()));
        }
    }

    @Test
    public void preservesNestedExtensionsAndOptionalFieldsWithoutInventingValues() {
        Map<String, Object> input = new EventRecord.Builder()
                .category("MyClip").description("⛏\tÉté\n日本 🎬").gameTicks(Long.MAX_VALUE).build().toMap();
        input.put("schema_version", SimpleJson.parse("1.0"));
        input.remove("monotonic_time_ms");
        input.put("position", SimpleJson.parseObject("{\"x\":12.5,\"extra\":\"partial\"}"));
        input.put("player_state", null);
        input.put("extension", SimpleJson.parseArray("[9223372036854775808,0.12345678901234567890123,null]"));
        input.put("nearby_players", SimpleJson.parseArray("[{\"uuid\":\"p\",\"name\":\"P\",\"distance\":1,\"future\":true}]"));
        EventRecord event = EventRecord.fromMap(input);
        assertEquals(input, event.toMap());
        assertEquals("MyClip", event.getCategory());
        assertEquals(Long.MAX_VALUE, event.getGameTicks());
        assertNull(event.getPosition());
        assertNull(event.getPlayerState());
        assertEquals(input.get("description"), event.getDescription());
        input.clear();
        assertTrue(event.toMap().containsKey("extension"));
    }

    @Test
    public void snapshotsAreStableAndManualCoordinatesOmitAngles() {
        List<String> tags = new ArrayList<>(Arrays.asList("a"));
        EventRecord event = new EventRecord.Builder().tags(tags).monotonicTimeMs(0)
                .playerState(new PlayerStateSnapshot(20, 19, tags))
                .position(new PositionSnapshot(12, 34, 56)).build();
        tags.clear();
        assertEquals(Collections.singletonList("a"), event.getTags());
        assertEquals(Collections.singletonList("a"), event.getPlayerState().getActiveEffects());
        EventRecord read = EventRecord.fromMap(SimpleJson.parseObject(event.toJson()));
        assertEquals(0, read.getMonotonicTimeMs());
        assertFalse(read.getPosition().hasRotation());
        assertFalse(read.toJson().contains("yaw"));
        assertEquals(12, read.getPosition().getX(), 0);
    }

    @Test
    public void rejectsInvalidAndFutureRecords() {
        Map<String, Object> input = new EventRecord.Builder().build().toMap();
        for (String field : Arrays.asList("schema_version", "id", "session_id", "player", "provenance",
                "environment", "description", "tags", "game_ticks", "authority", "timestamp_utc", "category")) {
            Map<String, Object> copy = new LinkedHashMap<>(input);
            copy.remove(field);
            assertThrows(field, IllegalArgumentException.class, () -> EventRecord.fromMap(copy));
        }
        rejectField("id", "1-1-1-1-1");
        rejectField("session_id", "../outside");
        rejectField("authority", "OTHER");
        rejectField("tags", Collections.singletonList(7));
        rejectField("timestamp_utc", "bad");
        rejectField("game_ticks", -1);
        rejectField("game_ticks", SimpleJson.parse("1.5"));
        rejectField("recording_time_ms", 0.9);
        rejectField("position", SimpleJson.parseObject("{\"yaw\":1e300}"));
        input.put("schema_version", 2);
        assertThrows(UnsupportedOperationException.class, () -> EventRecord.fromMap(input));
    }

    private void rejectField(String key, Object value) {
        Map<String, Object> input = new EventRecord.Builder().build().toMap();
        input.put(key, value);
        assertThrows(key, IllegalArgumentException.class, () -> EventRecord.fromMap(input));
    }

    @Test
    public void rejectsIncompleteOrAmbiguousJson() {
        for (String bad : Arrays.asList("", " ", "{", "[", "[1,", "{\"x\":", "{\"x\":true,",
                "{\"x\":1,\"x\":2}", "[1,]", "null false", "true!", "01", ".5", "1.", "1e", "1e+",
                "\"\\x\"", "\"\\u+abc\"", "\"\\u1\"", "\"\n\"", String.join("", Collections.nCopies(1000, "[")))) {
            assertThrows(bad, IllegalArgumentException.class, () -> SimpleJson.parse(bad));
        }
        assertThrows(IllegalArgumentException.class, () -> SimpleJson.stringify(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> SimpleJson.stringify(Float.POSITIVE_INFINITY));
    }
}
