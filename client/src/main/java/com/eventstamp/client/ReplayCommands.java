package com.eventstamp.client;

import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.replay.ReplayTool;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Work on a finished recording, never the active recorder or the original archive. */
final class ReplayCommands {
    private static final String USAGE = "/localstamps compare|replay [file.mcpr] [--offset +/-ms] [--from stamps.json]";
    private static final Logger LOG = Logger.getLogger("EventStamp");
    private final Path recordings, exports;
    private final Executor onClient;
    private final AtomicBoolean busy = new AtomicBoolean();

    ReplayCommands(Path gameDir, Executor onClient) {
        recordings = gameDir.resolve("replay_recordings");
        exports = gameDir.resolve("eventstamp/exports");
        this.onClient = onClient;
    }

    int run(String[] args, EventStampCore core, Consumer<String> reply) {
        if (!busy.compareAndSet(false, true)) {
            reply.accept("A replay job is already running.");
            return 0;
        }
        String session = core.getActiveSessionId();
        Thread worker = new Thread(() -> {
            String result;
            try {
                result = process(args, core, session);
            } catch (IOException | RuntimeException error) {
                LOG.log(Level.WARNING, "Could not process replay", error);
                result = "Replay failed. " + (error.getMessage() == null ? USAGE : error.getMessage());
            } finally {
                busy.set(false);
            }
            String message = result;
            onClient.execute(() -> reply.accept(message));
        }, "EventStamp replay");
        worker.setDaemon(true);
        worker.start();
        reply.accept("Reading replay in the background. Keep Minecraft open until it finishes.");
        return 1;
    }

    private String process(String[] args, EventStampCore core, String session) throws IOException {
        int next = 1;
        while (next < args.length && !args[next].startsWith("--")) next++;
        String name = String.join(" ", Arrays.copyOfRange(args, 1, next));
        int shift = 0;
        String from = null;
        while (next < args.length) {
            String flag = args[next++];
            if (next == args.length) throw new IOException(USAGE);
            String value = args[next++];
            if ("--offset".equals(flag)) {
                try { shift = Integer.parseInt(value); }
                catch (NumberFormatException e) { throw new IOException("Offset must be signed milliseconds, e.g. --offset -1500."); }
            } else if ("--from".equals(flag)) {
                int begin = next - 1;
                while (next < args.length && !args[next].startsWith("--")) next++;
                from = String.join(" ", Arrays.copyOfRange(args, begin, next));
            } else throw new IOException(USAGE);
        }
        Path file = pickReplay(name);
        // A comparison must never trigger the normal storage repair/rewrite path.
        List<EventRecord> events = from == null
                ? core.getStorage().getPage(session, event -> true, 0, Integer.MAX_VALUE)
                : ReplayTool.readExport(fileIn(exports, from));
        return ReplayTool.process(file, events, shift, "compare".equalsIgnoreCase(args[0]), exports);
    }

    private Path pickReplay(String name) throws IOException {
        if (!Files.isDirectory(recordings)) throw new IOException("Put a finished .mcpr in replay_recordings/.");
        if (!name.isEmpty()) {
            if (!name.toLowerCase(Locale.ROOT).endsWith(".mcpr")) name += ".mcpr";
            return fileIn(recordings, name);
        }
        Path latest = null;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(recordings)) {
            for (Path file : files) {
                String filename = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!filename.endsWith(".mcpr") || filename.matches(".* - eventstamp( \\(\\d+\\))?\\.mcpr")
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                if (latest == null || Files.getLastModifiedTime(file).compareTo(Files.getLastModifiedTime(latest)) > 0) {
                    latest = file;
                }
            }
        }
        if (latest == null) throw new IOException("No finished recording in replay_recordings/.");
        return latest;
    }

    private static Path fileIn(Path dir, String name) throws IOException {
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains(":")) {
            throw new IOException("Use a filename without a path.");
        }
        Path file = dir.resolve(name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("File not found in " + dir.getFileName() + "/.");
        return file;
    }
}
