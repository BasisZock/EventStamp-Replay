package com.eventstamp.core.proxy;

import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EnvironmentSnapshot;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.eventstamp.core.model.ProvenanceSnapshot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.EOFException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

public class ProxySyncTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private EventRecord.Builder stamp(String text) {
        return new EventRecord.Builder()
            .authority("SERVER").category("BUILD").description(text).gameTicks(25)
            .environment(new EnvironmentSnapshot("1.0.0", "1.8.8", "Bukkit"))
            .provenance(new ProvenanceSnapshot("forged", "world", "normal"))
            .player(new PlayerSnapshot(UUID.randomUUID().toString(), "Alex", null));
    }

    @Test
    public void originIsTrustedAndDuplicatesAndLateRetriesAreIgnored() throws Exception {
        Path dir = folder.getRoot().toPath();
        ProxySync sync = new ProxySync(dir);
        EventRecord first = stamp("First").build();
        EventRecord second = stamp("Next").sessionId(first.getSessionId()).build();
        byte[] notification = ProxySync.stamp(first);
        sync.receive("hub", notification);
        sync.receive("hub", notification);
        sync.receive("hub", ProxySync.stamp(second));
        ProxySync restart = new ProxySync(dir);
        restart.receive("hub", notification);
        List<String> rows = restart.command(new String[0], false);
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).contains("[hub]"));
        assertFalse(rows.get(0).contains("forged"));
        assertThrows(IllegalArgumentException.class, () -> restart.receive("other", ProxySync.undo(first)));
        restart.receive("hub", ProxySync.undo(first));
        ProxySync again = new ProxySync(dir);
        again.receive("hub", notification);
        assertEquals(1, again.command(new String[0], false).size());
        assertTrue(again.command(new String[0], false).get(0).contains("Next"));
    }

    @Test
    public void listAndExportAggregateByBackendAcrossSessions() throws Exception {
        Path dir = folder.getRoot().toPath();
        ProxySync sync = new ProxySync(dir);
        sync.receive("hub", ProxySync.stamp(stamp("Newer").timestampUtc("2024-01-01T10:00:00.001Z").build()));
        sync.receive("dungeon", ProxySync.stamp(stamp("Older").timestampUtc("2024-01-01T10:00:00Z").build()));
        assertTrue(sync.command(new String[0], false).get(0).contains("[dungeon]"));
        assertEquals(1, sync.command(new String[]{"list", "hub"}, false).size());
        String[] args = {"export"};
        assertTrue(sync.command(args, false).get(0).contains(ProxySync.EXPORT));
        assertFalse(Files.exists(dir.resolve("exports")));
        String message = sync.command(args, true).get(0);
        Path file = dir.resolve(message.substring(message.indexOf("exports/")));
        String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertEquals(2, SimpleJson.parseArray(json).size());
        assertTrue(json.contains("dungeon"));
        assertFalse(json.contains("forged"));
    }

    @Test
    public void malformedUnauthorizedOrOversizedNotificationsAreRejected() throws Exception {
        ProxySync sync = new ProxySync(folder.getRoot().toPath());
        byte[] valid = ProxySync.stamp(stamp("ok").build());
        assertThrows(EOFException.class, () -> sync.receive("hub", Arrays.copyOf(valid, 8)));
        assertThrows(IllegalArgumentException.class, () -> sync.receive("hub", Arrays.copyOf(valid, valid.length + 1)));
        assertThrows(IllegalArgumentException.class, () -> sync.receive("hub", new byte[32001]));
        assertThrows(IllegalArgumentException.class, () -> sync.receive("hub", ProxySync.stamp(stamp("fake").authority("CLIENT").build())));
        assertThrows(IllegalArgumentException.class, () -> sync.receive("hub", ProxySync.stamp(stamp("fake").sessionId("../escape").build())));
        assertThrows(IllegalArgumentException.class, () -> sync.receive("hub",
            ProxySync.stamp(stamp("fake").sessionId("ABCD1234-1234-1234-1234-123456789012").build())));
        assertThrows(IllegalArgumentException.class, () -> ProxySync.stamp(stamp(new String(new char[32001])).build()));
        assertTrue(sync.command(new String[0], false).get(0).startsWith("No matching"));
    }
}
