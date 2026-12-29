package com.eventstamp.core.replay;

import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PositionSnapshot;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** Match stamps to one recording, independently of the EventStamp session's start time. */
public final class ReplayTimeline {
    private final List<Object> merged = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private final NavigableMap<Integer, Set<String>> original = new TreeMap<>();
    private int added, existing, skipped, estimated;

    public ReplayTimeline(ReplayArchive replay, List<EventRecord> events, int shiftMs) throws IOException {
        Set<String> seen = new HashSet<>();
        for (Object raw : replay.markers()) {
            int time = readTime(raw);
            Map<?, ?> value = (Map<?, ?>) ((Map<?, ?>) raw).get("value");
            if (!(value.get("position") instanceof Map)) throw new IOException("Invalid replay marker.");
            Map<?, ?> position = (Map<?, ?>) value.get("position");
            for (String key : Arrays.asList("x", "y", "z", "yaw", "pitch", "roll")) {
                Object field = position.get(key);
                if (!(field instanceof Number) || !Double.isFinite(((Number) field).doubleValue())) {
                    throw new IOException("Invalid marker position in markers.json.");
                }
            }
            String name = Objects.toString(value.get("name"), "");
            original.computeIfAbsent(time, k -> new LinkedHashSet<>()).add(name);
            seen.add(time + ":" + name);
            merged.add(raw); // Retain camera data and any fields added by other tools.
        }

        for (EventRecord event : events) {
            String name = label(event);
            Long start = event.getReplayStartedMs();
            if (start != null && start != replay.startMs()) {
                skipped++;
                rows.add("Other recording  " + event.getTimestampUtc() + "  " + name);
                continue;
            }
            // Older sessions and server exports store a session offset, not the replay clock.
            long base = start != null ? event.getRecordingTimeMs()
                    : Math.subtractExact(Instant.parse(event.getTimestampUtc()).toEpochMilli(), replay.startMs());
            long time = Math.addExact(base, shiftMs);
            String status;
            if (time < 0 || time > replay.durationMs()) {
                skipped++;
                status = "outside replay";
            } else if (seen.contains(time + ":" + name)) {
                existing++;
                status = "already marked";
            } else if (event.getPosition() == null) {
                skipped++;
                status = "no position";
            } else {
                seen.add(time + ":" + name);
                merged.add(marker(event, (int) time));
                added++;
                status = "new";
            }
            if (start == null && time >= 0 && time <= replay.durationMs()) estimated++;
            Long session = start == null ? event.getRecordingTimeMs() : Long.valueOf(event.getMonotonicTimeMs());
            rows.add(clock(time) + "  " + name + "  (" + status + ", " + (start == null ? "UTC estimate" : "recorder")
                    + ")" + (session == null ? "" : "  |  session " + clock(session))
                    + "  |  " + event.getTimestampUtc() + nearest(time));
        }
        merged.sort(Comparator.comparingInt(m -> ((Number) ((Map<?, ?>) m).get("realTimestamp")).intValue()));
    }

    private static int readTime(Object raw) throws IOException {
        if (raw instanceof Map) {
            Map<?, ?> entry = (Map<?, ?>) raw;
            Object time = entry.get("realTimestamp");
            if (time instanceof Number && entry.get("value") instanceof Map) {
                try {
                    return new BigDecimal(time.toString()).intValueExact();
                } catch (ArithmeticException invalid) {
                    throw new IOException("Invalid replay marker time.", invalid);
                }
            }
        }
        throw new IOException("Invalid markers.json in replay.");
    }

    private String nearest(long time) {
        if (original.isEmpty() || time < 0 || time > Integer.MAX_VALUE) return "";
        Integer left = original.floorKey((int) time), right = original.ceilingKey((int) time);
        int at = right == null || (left != null && time - left <= right - time) ? left : right;
        long delta = time - at;
        String names = String.join(" / ", original.get(at)).replaceAll("[\\p{Cntrl}]+", " ").trim();
        return "  |  nearest " + clock(at) + " " + (names.isEmpty() ? "(unnamed)" : names)
                + "  (" + (delta >= 0 ? "+" : "") + delta + " ms)";
    }

    public static String clock(long millis) {
        long seconds = Math.abs(millis / 1000);
        return String.format(Locale.ROOT, "%s%02d:%02d:%02d.%03d", millis < 0 ? "-" : "",
                seconds / 3600, seconds / 60 % 60, seconds % 60, Math.abs(millis % 1000));
    }

    public static String displayTime(EventRecord event) {
        if (event.getRecordingTimeMs() == null) return event.getTimestampUtc();
        return clock(event.getRecordingTimeMs()) + (event.getReplayStartedMs() == null ? " session" : " replay");
    }

    public static String label(EventRecord event) {
        // The prefix also prevents user text from becoming a ReplayMod editor control marker.
        return ("[" + event.getCategory() + "] " + event.getDescription())
                .replaceAll("[\\p{Cntrl}\\u0085\\u2028\\u2029]+", " ").trim();
    }

    /** ReplayStudio's markers.json schema. A manually specified point has no camera rotation. */
    public static Map<String, Object> marker(EventRecord event, int millis) {
        PositionSnapshot pos = Objects.requireNonNull(event.getPosition());
        Map<String, Object> position = pos.toMap();
        position.putIfAbsent("yaw", 0);
        position.putIfAbsent("pitch", 0);
        position.put("roll", 0);
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("name", label(event));
        value.put("position", position);
        Map<String, Object> marker = new LinkedHashMap<>();
        marker.put("realTimestamp", millis);
        marker.put("value", value);
        return marker;
    }

    public int added() { return added; }
    public List<Object> mergedMarkers() { return Collections.unmodifiableList(merged); }
    public String summary() {
        return added + " new, " + existing + " already marked, " + skipped + " skipped"
                + (estimated == 0 ? "." : ". " + estimated + " timed from UTC. Check pauses.");
    }
    public String report() {
        StringBuilder text = new StringBuilder(summary()).append("\n\nEventStamp times on the replay timeline\n");
        for (String row : rows) text.append(row).append('\n');
        text.append("\nOriginal ReplayMod markers\n");
        original.forEach((time, names) -> names.forEach(name ->
                text.append(clock(time)).append("  ").append(name.isEmpty() ? "(unnamed)" : name).append('\n')));
        return text.toString();
    }
}
