package com.eventstamp.core;

import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.*;
import org.junit.Test;

import java.util.*;

import static org.junit.Assert.*;

public class ExportEngineTest {
    private EventRecord mark(long ms, String text) {
        return new EventRecord.Builder().category("BUILD").description(text).recordingTimeMs(ms).build();
    }

    @Test
    public void formatsHaveSafeExtensionsAndNeverSilentlyFallBack() {
        for (String invalid : Arrays.asList(null, "", "xml", "../json", "csv/../file", "csv.exe")) {
            assertThrows(IllegalArgumentException.class, () -> ExportEngine.extension(invalid));
            assertThrows(IllegalArgumentException.class, () -> ExportEngine.export(Collections.emptyList(), invalid, 0));
        }
        assertEquals("csv", ExportEngine.extension("CSV"));
        assertEquals("tsv", ExportEngine.extension("tsv"));
        assertEquals("txt", ExportEngine.extension("youtube"));
        assertEquals("json", ExportEngine.extension("markers"));
        assertEquals("[]", ExportEngine.export(Collections.emptyList(), "JSON", 0));
        assertEquals("", ExportEngine.export(Collections.emptyList(), "youtube", 0));
    }

    @Test
    public void protectsSpreadsheetTextWithoutChangingNumericCoordinatesOrJson() {
        EventRecord event = new EventRecord.Builder()
                .category("-build").description("  =1+1").player(new PlayerSnapshot("", "@name", null))
                .provenance(new ProvenanceSnapshot(null, "+world", "unknown"))
                .position(new PositionSnapshot(-10, 0, 3)).build();
        List<EventRecord> events = Collections.singletonList(event);
        for (String format : Arrays.asList("csv", "tsv")) {
            String table = ExportEngine.export(events, format, 0);
            String delimiter = "csv".equals(format) ? "," : "\t";
            assertTrue(table.endsWith(String.join(delimiter, "'-build", "'  =1+1", "'@name", "'+world", "-10.0", "0.0", "3.0") + "\n"));
        }
        assertEquals(Collections.singletonList(event.toMap()), SimpleJson.parseArray(ExportEngine.toJson(events)));
    }

    @Test
    public void quotesDelimitersLineBreaksAndQuotes() {
        List<EventRecord> events = Collections.singletonList(mark(0, "Café,\t\"夜\"\n🎬"));
        assertTrue(ExportEngine.toCsv(events).contains(",\"Café,\t\"\"夜\"\"\n🎬\","));
        assertTrue(ExportEngine.toTsv(events).contains("\t\"Café,\t\"\"夜\"\"\n🎬\"\t"));
    }

    @Test
    public void chapterDraftUsesRecordingOffsetsAndGroupsCloseEventsInOrder() {
        List<EventRecord> events = Arrays.asList(mark(3_661_000, "Finish"), mark(12_000, "Bridge"),
                mark(-5, "Start"), mark(9_000, "Stone\nwall"), mark(21_999, "Gate"));
        String chapters = ExportEngine.export(events, "youtube", 0);
        assertEquals("00:00 BUILD: Start / BUILD: Stone wall\n00:12 BUILD: Bridge / BUILD: Gate\n"
                + "01:01:01 BUILD: Finish\n", chapters);
        assertEquals("Finish", events.get(0).getDescription());
    }

    @Test
    public void fallbackUsesUtcAndMarkersRetainMillisecondPositions() {
        EventRecord event = new EventRecord.Builder().category("PVP").description("Duel")
                .timestampUtc("1970-01-01T00:01:05.321Z").build();
        List<EventRecord> events = Collections.singletonList(event);
        assertEquals("00:00 Start\n01:00 PVP: Duel\n", ExportEngine.toYouTubeChapters(events, 5_000));
        for (String format : Arrays.asList("markers", "flashback")) {
            assertEquals("[{\"time\":60321,\"name\":\"PVP - Duel\"}]", ExportEngine.export(events, format, 5_000));
        }
        assertEquals("[]", ExportEngine.export(events, "replaymod", 5_000)); // No camera position.
    }

    @Test
    public void nativeMarkersUseTheRecordedTimeAndCamera() {
        EventRecord event = new EventRecord.Builder().category("BUILD").description("Bridge")
                .replayClock(100000L, 12345).sessionElapsed(27000)
                .position(new PositionSnapshot(2, 70, -5, 90, 15)).build();
        String raw = ExportEngine.export(Collections.singletonList(event), "replaymod", 0);
        Map<?, ?> marker = (Map<?, ?>) SimpleJson.parseArray(raw).get(0);
        assertEquals(12345, marker.get("realTimestamp"));
        Map<?, ?> value = (Map<?, ?>) marker.get("value");
        assertEquals("[BUILD] Bridge", value.get("name"));
        Map<?, ?> pos = (Map<?, ?>) value.get("position");
        assertEquals(90, ((Number) pos.get("yaw")).intValue());
        assertEquals(0, pos.get("roll"));
        assertEquals(27000L, event.getMonotonicTimeMs());
        assertTrue(ExportEngine.toCsv(Collections.singletonList(event)).contains(",12345,00:00:12.345,replay,"));
    }
}
