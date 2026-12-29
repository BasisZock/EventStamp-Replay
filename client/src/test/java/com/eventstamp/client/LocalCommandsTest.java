package com.eventstamp.client;

import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

public class LocalCommandsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final String user = UUID.randomUUID().toString();
    private final List<String> messages = new ArrayList<>();

    private Path data() { return folder.getRoot().toPath().resolve("eventstamp"); }

    private CommandDispatcher<String> dispatcher() {
        CommandDispatcher<String> commands = new CommandDispatcher<>();
        commands.register(LiteralArgumentBuilder.<String>literal("stamp").executes(context -> 0));
        new LocalCommands(folder.getRoot().toPath()).register(commands,
            id -> new EventRecord.Builder().player(new PlayerSnapshot(id, "Alex", null)),
            (id, message) -> messages.add(message));
        return commands;
    }

    @Test public void serverDenialCannotCreateLocalRecords() throws Exception {
        CommandDispatcher<String> commands = dispatcher();
        assertEquals(0, commands.execute("stamp", user));
        assertTrue(messages.isEmpty());
        assertFalse(Files.exists(data()));
        assertEquals(1, commands.execute("localstamp HIGHLIGHT First diamond 💎", user));
        assertEquals(1, dispatcher().execute("localstamps list 1", user));
        assertTrue(messages.get(1).contains("[HIGHLIGHT] First diamond 💎"));
        EventRecord event = new EventStampCore(data()).getActiveSessionEvents().get(0);
        assertEquals("CLIENT", event.getAuthority());
        assertEquals(user, event.getPlayer().getUuid());
    }

    @Test public void coordinatesCategoryAndUndoSurviveReload() throws Exception {
        Files.createDirectories(data());
        Files.write(data().resolve("categories.txt"), Collections.singletonList("treasure"), UTF_8);
        CommandDispatcher<String> commands = dispatcher();
        assertEquals(1, commands.execute("localstamp treasure Chest", user));
        assertEquals(1, commands.execute("localstamp at -10.5 68 123 Cave", user));
        assertEquals(0, commands.execute("localstamp at NaN 12 13", user));
        assertEquals(0, commands.execute("localstamps undo", UUID.randomUUID().toString()));
        List<EventRecord> events = new EventStampCore(data()).getActiveSessionEvents();
        assertEquals(2, events.size());
        assertEquals("TREASURE", events.get(0).getCategory());
        assertEquals(-10.5, events.get(1).getPosition().getX(), 0.0);
        assertFalse(events.get(1).getPosition().hasRotation());
        assertEquals(1, dispatcher().execute("localstamps undo", user));
        assertEquals(1, new EventStampCore(data()).getActiveSessionEvents().size());
    }

    @Test public void exportStoppedSessionThenStartNewOne() throws Exception {
        CommandDispatcher<String> commands = dispatcher();
        assertEquals(1, commands.execute("localstamp", user));
        assertEquals(1, commands.execute("localstamps session stop", user));
        assertEquals(0, commands.execute("localstamp", user));
        assertEquals(0, commands.execute("localstamps export ../oops", user));
        assertEquals(1, commands.execute("localstamps export json", user));
        try (Stream<Path> files = Files.list(data().resolve("exports"))) {
            assertEquals(new EventStampCore(data()).exportSession("json"),
                new String(Files.readAllBytes(files.findFirst().get()), UTF_8));
        }
        assertEquals(1, commands.execute("localstamps session start", user));
        assertTrue(new EventStampCore(data()).getActiveSessionEvents().isEmpty());
        assertEquals(0, commands.execute("localstamps list 200", user));
    }
}
