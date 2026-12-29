package com.eventstamp.core.replay;

import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EventRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Also usable after disconnecting, with no Minecraft classes or running server. */
public final class ReplayTool {
    private ReplayTool() {}

    public static void main(String[] args) {
        if (args.length < 3 || args.length > 4 || !("compare".equals(args[0]) || "replay".equals(args[0]))) {
            System.err.println("java -jar eventstamp.jar <compare|replay> <file.mcpr> <stamps.json|session.jsonl> [offset-ms]");
            System.exit(2);
            return;
        }
        try {
            int shift = args.length == 4 ? Integer.parseInt(args[3]) : 0;
            System.out.println(process(Paths.get(args[1]).toAbsolutePath(), readExport(Paths.get(args[2])),
                    shift, "compare".equals(args[0]), null));
        } catch (IOException | RuntimeException error) {
            System.err.println("EventStamp could not process the replay. " + error.getMessage());
            System.exit(1);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<EventRecord> readExport(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Choose a stamp export or journal.");
        if (Files.size(file) > 32L * 1024 * 1024) throw new IOException("Export exceeds 32 MiB. Use a smaller session.");
        List<EventRecord> records = new ArrayList<>();
        try {
            if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jsonl")) {
                try (BufferedReader in = Files.newBufferedReader(file, UTF_8)) {
                    String line;
                    while ((line = in.readLine()) != null) {
                        if (!line.trim().isEmpty()) records.add(EventRecord.fromMap(SimpleJson.parseObject(line)));
                    }
                }
            } else {
                for (Object value : SimpleJson.parseArray(new String(Files.readAllBytes(file), UTF_8))) {
                    if (!(value instanceof Map)) throw new IllegalArgumentException();
                    records.add(EventRecord.fromMap((Map<String, Object>) value));
                }
            }
        } catch (IllegalArgumentException | UnsupportedOperationException error) {
            throw new IOException("Expected an EventStamp JSON export or .jsonl journal.", error);
        }
        return records;
    }

    /** In-game comparisons go to a file. The command line prints them to stdout. */
    public static String process(Path file, List<EventRecord> events, int shift, boolean compare, Path exports)
            throws IOException {
        if (events.isEmpty()) throw new IOException("No stamps to match.");
        try (ReplayArchive replay = new ReplayArchive(file)) {
            ReplayTimeline timeline = new ReplayTimeline(replay, events, shift);
            if (compare) {
                String report = file.getFileName() + "  |  duration " + ReplayTimeline.clock(replay.durationMs())
                        + "  |  offset " + shift + " ms\n" + timeline.report();
                if (exports == null) return report;
                Path out = Files.createTempFile(Files.createDirectories(exports), "compare-", ".txt");
                Files.write(out, report.getBytes(UTF_8));
                return file.getFileName() + " – " + timeline.summary() + " See eventstamp/exports/" + out.getFileName();
            }
            if (timeline.added() == 0) return file.getFileName() + " – " + timeline.summary() + " No copy needed.";
            Path out = replay.writeCopy(timeline.mergedMarkers());
            return timeline.summary() + " Open " + (exports == null ? out : out.getFileName()) + " in Replay Viewer.";
        }
    }
}
