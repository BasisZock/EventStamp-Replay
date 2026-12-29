package com.eventstamp.core;

import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.eventstamp.core.storage.EventStorage;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.APPEND;
import static org.junit.Assert.*;

public class StorageTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private Path data() { return temp.getRoot().toPath(); }

    private Path events(String session) {
        return data().resolve("events").resolve(session + ".jsonl");
    }

    private EventRecord.Builder stamp(String player) {
        return new EventRecord.Builder()
            .description("A highlight ✨")
            .player(new PlayerSnapshot(player, "Alex", null));
    }

    @Test public void resumeStopAndRotate() {
        String player = UUID.randomUUID().toString();
        EventStampCore core = new EventStampCore(data());
        EventRecord first = core.createStamp(stamp(player));
        assertEquals(first.getRecordingTimeMs().longValue(), first.getMonotonicTimeMs());

        EventStampCore resumed = new EventStampCore(data());
        EventRecord second = resumed.createStamp(stamp(player));
        assertEquals(first.getSessionId(), second.getSessionId());
        assertTrue(second.getRecordingTimeMs() >= first.getRecordingTimeMs());
        assertEquals(core.getSessionStartTimeMs(), resumed.getSessionStartTimeMs());
        assertEquals(2, resumed.getActiveSessionEvents().size());
        resumed.stopSession();

        EventStampCore stopped = new EventStampCore(data());
        assertFalse(stopped.isSessionActive());
        assertEquals(first.getSessionId(), stopped.getActiveSessionId());
        assertThrows(IllegalStateException.class, () -> stopped.createStamp(stamp(player)));
        assertTrue(stopped.exportSession("json").contains(second.getId()));
        stopped.startNewSession();
        assertTrue(stopped.isSessionActive());
        assertNotEquals(first.getSessionId(), stopped.getActiveSessionId());
        assertTrue(stopped.getActiveSessionEvents().isEmpty());
        assertEquals(Arrays.asList(first.getSessionId(), stopped.getActiveSessionId()),
            new EventStampCore(data()).getStorage().getSessionIds());
    }

    @Test public void undoAndRemoveByIdPersistAcrossRestarts() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        EventStampCore core = new EventStampCore(data());
        EventRecord first = core.createStamp(stamp(alice));
        EventRecord second = core.createStamp(stamp(bob));
        core.getActiveSessionEvents().clear();
        assertEquals(first.getId(), core.undoLastRecord(alice).getId());
        assertFalse(core.undoLastStamp(alice));
        EventStorage storage = new EventStorage(data());
        assertEquals(second.getId(), storage.getEventsForSession(first.getSessionId()).get(0).getId());
        assertTrue(storage.removeEvent(first.getSessionId(), second.getId()));
        assertFalse(storage.removeEvent(first.getSessionId(), second.getId()));
        assertTrue(new EventStampCore(data()).getActiveSessionEvents().isEmpty());
    }

    @Test public void truncatedTailCannotSwallowNextAppend() throws Exception {
        EventStorage storage = new EventStorage(data());
        EventRecord first = new EventRecord.Builder().build();
        String session = first.getSessionId();
        storage.saveEvent(first);
        Files.write(events(session), "{\"id\":".getBytes(UTF_8), APPEND);
        EventStorage reopened = new EventStorage(data());
        reopened.saveEvent(new EventRecord.Builder().sessionId(session).build());
        assertEquals(2, reopened.getEventsForSession(session).size());
        assertEquals(2, Files.readAllLines(events(session)).size());
        assertEquals(Collections.singletonList("{\"id\":"),
            Files.readAllLines(data().resolve("events/" + session + ".recovery.log")));
        assertEquals(Collections.singletonList(session), new EventStorage(data()).getSessionIds());
    }

    @Test public void uuidLetterCaseDoesNotTriggerRecovery() throws Exception {
        EventStorage storage = new EventStorage(data());
        String session = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
        EventRecord event = new EventRecord.Builder().sessionId(session.toUpperCase(java.util.Locale.ROOT)).build();
        Files.write(events(session), Collections.singletonList(event.toJson()), UTF_8);
        assertEquals(event.getId(), storage.getEventsForSession(session).get(0).getId());
        assertFalse(Files.exists(data().resolve("events/" + session + ".recovery.log")));
    }

    @Test public void failedSessionChangeDoesNotLoseActiveSession() throws Exception {
        EventStampCore core = new EventStampCore(data());
        String id = core.getActiveSessionId();
        Path manifest = data().resolve("sessions.json");
        Files.delete(manifest);
        Files.createDirectory(manifest);
        assertThrows(UncheckedIOException.class, core::startNewSession);
        assertEquals(id, core.getActiveSessionId());
        assertTrue(core.isSessionActive());
    }

    @Test public void unknownSchemaIsNeverRewritten() throws Exception {
        EventStorage storage = new EventStorage(data());
        EventRecord event = new EventRecord.Builder().build();
        String session = event.getSessionId();
        storage.saveEvent(event);
        byte[] future = event.toJson().replace("\"schema_version\":1", "\"schema_version\":2").getBytes(UTF_8);
        Files.write(events(session), future, APPEND);
        byte[] original = Files.readAllBytes(events(session));
        assertThrows(UnsupportedOperationException.class, () -> storage.undoLastEvent(session, null));
        assertArrayEquals(original, Files.readAllBytes(events(session)));
    }

    @Test public void rejectsUnsafeNamesAndFailedWrites() throws Exception {
        EventStampCore core = new EventStampCore(data());
        for (String id : Arrays.asList("../sessions", "1-1-1-1-1", "C:\\bad", null)) {
            assertThrows(IllegalArgumentException.class, () -> core.getStorage().getEventsForSession(id));
        }
        Files.createDirectory(events(core.getActiveSessionId()));
        assertThrows(UncheckedIOException.class, () -> core.createStamp(new EventRecord.Builder()));
        Files.delete(events(core.getActiveSessionId()));
        assertTrue(core.getActiveSessionEvents().isEmpty());
    }

    @Test public void concurrentStampsAreCompleteAndOrdered() throws Exception {
        EventStampCore core = new EventStampCore(data());
        ExecutorService workers = Executors.newFixedThreadPool(3);
        List<Future<EventRecord>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 12; i++) {
                results.add(workers.submit(() -> core.createStamp(new EventRecord.Builder())));
            }
            for (Future<EventRecord> result : results) result.get();
        } finally {
            workers.shutdownNow();
        }
        List<EventRecord> records = new EventStampCore(data()).getActiveSessionEvents();
        assertEquals(12, records.size());
        for (int i = 1; i < records.size(); i++) {
            assertTrue(records.get(i).getMonotonicTimeMs() >= records.get(i - 1).getMonotonicTimeMs());
        }
    }
}
