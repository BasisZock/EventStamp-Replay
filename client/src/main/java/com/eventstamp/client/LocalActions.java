package com.eventstamp.client;

import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PositionSnapshot;
import com.eventstamp.core.replay.ReplayTimeline;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Shared by the Brigadier and pre-Brigadier clients. No network or chat interception. */
public final class LocalActions {
    private static final String DEFAULT_CATEGORIES = "KILL DEATH BUILD DISCOVERY PVP BOSS FUNNY HIGHLIGHT CUSTOM";
    private static final String HELP = "/localstamps compare|replay [file.mcpr] [--offset ms] [--from stamps.json] | list [1-50] | undo | export [format] | session [info|start|stop]";
    private final Path directory;
    private final ReplayCommands replays;
    private EventStampCore core;
    private Set<String> categories;

    public LocalActions(Path gameDir) {
        this(gameDir, Runnable::run);
    }

    public LocalActions(Path gameDir, Executor onClient) {
        directory = gameDir.resolve("eventstamp");
        replays = new ReplayCommands(gameDir, onClient);
    }

    private void open() throws IOException {
        if (core != null) return;
        Files.createDirectories(directory);
        Path file = directory.resolve("categories.txt");
        if (Files.notExists(file)) Files.write(file, Arrays.asList(DEFAULT_CATEGORIES.split(" ")), StandardCharsets.UTF_8);
        categories = new LinkedHashSet<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String id = line.trim().toUpperCase(Locale.ROOT);
            if (!id.isEmpty() && !id.startsWith("#")) categories.add(id);
        }
        core = new EventStampCore(directory);
    }

    public int execute(String command, String[] args, Supplier<EventRecord.Builder> capture, Consumer<String> send) {
        Consumer<String> reply = message -> send.accept("[EventStamp local] " + message);
        try {
            open();
            if ("localstamp".equals(command)) return stamp(args, capture, reply);
            String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
            if ("replay".equals(action) || "compare".equals(action)) {
                return replays.run(args, core, reply);
            } else if ("list".equals(action) && args.length <= 2) {
                int count = args.length == 2 ? Integer.parseInt(args[1]) : 10;
                if (count < 1 || count > 50) return error(reply, HELP);
                List<EventRecord> events = core.getActiveSessionEvents();
                if (events.isEmpty()) reply.accept("No stamps yet. Try /localstamp HIGHLIGHT First diamond");
                for (int i = Math.max(0, events.size() - count); i < events.size(); i++) {
                    EventRecord event = events.get(i);
                    reply.accept(ReplayTimeline.displayTime(event) + " " + ReplayTimeline.label(event));
                }
            } else if ("undo".equals(action) && args.length == 1) {
                String uuid = capture.get().build().getPlayer().getUuid();
                EventRecord removed = uuid.isEmpty() ? null : core.undoLastRecord(uuid);
                if (removed == null) return error(reply, "No stamps of yours to undo.");
                reply.accept(removed.getReplayStartedMs() == null ? "Removed your last stamp."
                        : "Removed your local stamp. Remove any live marker in Replay Viewer separately.");
            } else if ("export".equals(action) && args.length <= 2) {
                String format = args.length == 2 ? args[1].toLowerCase(Locale.ROOT) : "json";
                if (!ExportEngine.FORMATS.contains(format)) return error(reply, "Formats: " + String.join(", ", ExportEngine.FORMATS));
                String data = core.exportSession(format);
                Path dir = Files.createDirectories(directory.resolve("exports"));
                Path file = Files.createTempFile(dir, core.getActiveSessionId().substring(0, 8) + "-" + format + "-",
                    "." + ExportEngine.extension(format));
                Files.write(file, data.getBytes(StandardCharsets.UTF_8));
                reply.accept("Saved eventstamp/exports/" + file.getFileName());
            } else if ("session".equals(action) && args.length <= 2) {
                String sub = args.length == 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
                if ("start".equals(sub)) core.startNewSession();
                else if ("stop".equals(sub)) core.stopSession();
                else if (!"info".equals(sub)) return error(reply, HELP);
                reply.accept(core.getActiveSessionId() + (core.isSessionActive() ? " (active)" : " (stopped)"));
            } else {
                return error(reply, HELP);
            }
            return 1;
        } catch (NumberFormatException badNumber) {
            return error(reply, "Use a count from 1 to 50 or three numeric coordinates.");
        } catch (IOException | RuntimeException failure) {
            Logger.getLogger("EventStamp").log(Level.WARNING, "Could not complete local command", failure);
            return error(reply, "Could not complete command. Check the game log.");
        }
    }

    private int stamp(String[] args, Supplier<EventRecord.Builder> capture, Consumer<String> reply) {
        if (!core.isSessionActive()) return error(reply, "Recording stopped. Use /localstamps session start.");
        EventRecord.Builder builder = capture.get().authority("CLIENT");
        String first = args.length == 0 ? "" : args[0].toUpperCase(Locale.ROOT);
        int start = 0;
        if ("AT".equals(first)) {
            if (args.length < 4) return error(reply, "/localstamp at <x> <y> <z> [description]");
            double x = Double.parseDouble(args[1]), y = Double.parseDouble(args[2]), z = Double.parseDouble(args[3]);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return error(reply, "Invalid coordinates.");
            builder.position(new PositionSnapshot(x, y, z)).tags(Collections.singletonList("manual_coordinates"));
            start = 4;
        } else if (categories.contains(first)) {
            builder.category(first);
            start = 1;
        }
        String text = String.join(" ", Arrays.copyOfRange(args, start, args.length));
        LiveReplay live = LiveReplay.sample(builder);
        EventRecord saved = core.createStamp(builder.description(text));
        String feedback = "Saved " + ReplayTimeline.label(saved) + " (" + saved.getId().substring(0, 8)
                + ") at " + ReplayTimeline.displayTime(saved);
        if (live != null) feedback += live.mark(saved) ? " · Marker queued." : " · Use /localstamps replay after recording.";
        reply.accept(feedback);
        return 1;
    }

    private static int error(Consumer<String> send, String message) {
        send.accept(message);
        return 0;
    }
}
