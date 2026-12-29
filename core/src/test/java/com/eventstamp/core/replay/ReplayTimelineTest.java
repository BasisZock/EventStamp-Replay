package com.eventstamp.core.replay;

import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PositionSnapshot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

public class ReplayTimelineTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final long START = 1_700_000_000_000L;

    private Path recording() throws IOException {
        Path file = folder.newFile("Match.mcpr").toPath();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            entry(zip, "metaData.json", "{\"date\":" + START + ",\"duration\":5000}");
            entry(zip, "recording.tmcpr", "packets");
            entry(zip, "recording.tmcpr.crc32", "1234");
            entry(zip, "resourcepacks/index.json", "{}");
            entry(zip, "markers.json", "[{\"realTimestamp\":1000,\"value\":{\"name\":\"[BUILD] Tower\","
                    + "\"position\":{\"x\":4,\"y\":64,\"z\":6,\"yaw\":90,\"pitch\":0,\"roll\":5}},\"extra\":true}]");
        }
        return file;
    }

    private static void entry(ZipOutputStream zip, String name, String data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data.getBytes(UTF_8));
        zip.closeEntry();
    }

    private static EventRecord.Builder stamp(long wallOffset, String note) {
        return new EventRecord.Builder().category("BUILD").description(note)
                .timestampUtc(Instant.ofEpochMilli(START + wallOffset).toString())
                .position(new PositionSnapshot(4, 64, 6, 90, -15));
    }

    private static int time(Object marker) {
        return ((Number) ((Map<?, ?>) marker).get("realTimestamp")).intValue();
    }

    @Test public void alignsOldStampsToRecordingDateAndSkipsDuplicatesAndOutliers() throws IOException {
        try (ReplayArchive replay = new ReplayArchive(recording())) {
            List<EventRecord> events = Arrays.asList(
                    stamp(2250, "Roof").recordingTimeMs(98_000L).build(),
                    stamp(1250, "Tower").build(),
                    stamp(2250, "Roof").build(),
                    stamp(249, "Before").build(),
                    stamp(5251, "After").build(),
                    stamp(3200, "Console").position(null).build(),
                    stamp(3200, "Other").replayClock(START + 1, 3200).build());
            ReplayTimeline timeline = new ReplayTimeline(replay, events, -250);
            assertEquals(1, timeline.added());
            assertEquals(2, timeline.mergedMarkers().size());
            assertEquals(replay.markers().get(0), timeline.mergedMarkers().get(0));
            assertEquals(2000, time(timeline.mergedMarkers().get(1)));
            assertTrue(timeline.report().contains("00:00:02.000"));
            assertTrue(timeline.report().contains("+1000 ms"));
            assertEquals(1, replay.markers().size());
        }
    }

    @Test public void pausedReplayUsesPacketClockAndCopiesPreserveOriginalAndEarlierExports() throws IOException {
        Path source = recording();
        byte[] before = Files.readAllBytes(source);
        EventRecord event = stamp(32_000, "Gate").replayClock(START, 750).sessionElapsed(40_000).build();
        List<EventRecord> events = Collections.singletonList(event);
        Path first, second;
        try (ReplayArchive replay = new ReplayArchive(source)) {
            ReplayTimeline timeline = new ReplayTimeline(replay, events, 0);
            assertEquals(1, timeline.added());
            assertEquals(750, time(timeline.mergedMarkers().get(0)));
            first = replay.writeCopy(timeline.mergedMarkers());
            second = replay.writeCopy(replay.markers());
        }
        assertNotEquals(first, second);
        assertArrayEquals(before, Files.readAllBytes(source));
        try (ReplayArchive original = new ReplayArchive(source);
             ReplayArchive copy = new ReplayArchive(first);
             ReplayArchive other = new ReplayArchive(second)) {
            assertEquals(2, copy.markers().size());
            assertEquals(750, time(copy.markers().get(0)));
            assertEquals(original.markers().get(0), copy.markers().get(1));
            assertEquals(original.markers(), other.markers());
            assertEquals(0, new ReplayTimeline(copy, events, 0).added());
        }
        try (ZipFile zip = new ZipFile(first.toFile())) {
            assertEquals("packets", read(zip, "recording.tmcpr"));
            assertEquals("1234", read(zip, "recording.tmcpr.crc32"));
            assertEquals("{}", read(zip, "resourcepacks/index.json"));
        }
    }

    private static String read(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        byte[] bytes = new byte[(int) entry.getSize()];
        try (DataInputStream in = new DataInputStream(zip.getInputStream(entry))) {
            in.readFully(bytes);
        }
        return new String(bytes, UTF_8);
    }
}
