package com.eventstamp.core.export;

import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PositionSnapshot;
import com.eventstamp.core.replay.ReplayTimeline;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

public final class ExportEngine {
    public static final List<String> FORMATS = Collections.unmodifiableList(Arrays.asList(
            "json", "csv", "tsv", "youtube", "markers", "replaymod", "flashback"));

    private ExportEngine() {}

    private static String checkedFormat(String format) {
        String name = format == null ? "" : format.toLowerCase(Locale.ROOT);
        if (!FORMATS.contains(name)) throw new IllegalArgumentException("Unknown export format");
        return name;
    }

    public static String extension(String format) {
        switch (checkedFormat(format)) {
            case "csv": return "csv";
            case "tsv": return "tsv";
            case "youtube": return "txt";
            default: return "json";
        }
    }

    public static String export(List<EventRecord> events, String format, long sessionStartMs) {
        switch (checkedFormat(format)) {
            case "csv": return toCsv(events);
            case "tsv": return toTsv(events);
            case "youtube": return toYouTubeChapters(events, sessionStartMs);
            case "json": return toJson(events);
            case "replaymod": return toReplayModMarkers(events, sessionStartMs);
            default: return toTimelineMarkers(events, sessionStartMs);
        }
    }

    public static String toJson(List<EventRecord> events) {
        return events.stream().map(EventRecord::toJson).collect(Collectors.joining(",", "[", "]"));
    }

    public static String toCsv(List<EventRecord> events) { return table(events, ','); }
    public static String toTsv(List<EventRecord> events) { return table(events, '\t'); }

    private static String table(List<EventRecord> events, char delimiter) {
        StringBuilder out = new StringBuilder("id,timestamp_utc,recording_time_ms,timecode,clock,game_ticks,category,description,player_name,world,x,y,z\n"
                .replace(',', delimiter));
        for (EventRecord event : events) {
            PositionSnapshot pos = event.getPosition();
            Long at = event.getRecordingTimeMs();
            out.append(event.getId()).append(delimiter)
                    .append(cell(event.getTimestampUtc(), delimiter)).append(delimiter)
                    .append(at == null ? "" : at.toString()).append(delimiter)
                    .append(at == null ? "" : cell(ReplayTimeline.clock(at), delimiter)).append(delimiter)
                    .append(at == null ? "" : event.getReplayStartedMs() == null ? "session" : "replay").append(delimiter)
                    .append(event.getGameTicks()).append(delimiter)
                    .append(cell(event.getCategory(), delimiter)).append(delimiter)
                    .append(cell(event.getDescription(), delimiter)).append(delimiter)
                    .append(cell(event.getPlayer().getName(), delimiter)).append(delimiter)
                    .append(cell(event.getProvenance().getWorldName(), delimiter)).append(delimiter)
                    .append(pos == null ? "" : pos.getX()).append(delimiter)
                    .append(pos == null ? "" : pos.getY()).append(delimiter)
                    .append(pos == null ? "" : pos.getZ()).append('\n');
        }
        return out.toString();
    }

    private static String cell(String text, char delimiter) {
        // Quoting alone does not stop spreadsheet software from evaluating formulas.
        int i = 0;
        while (i < text.length() && (Character.isSpaceChar(text.charAt(i))
                || Character.isISOControl(text.charAt(i)) || text.charAt(i) == '\ufeff')) i++;
        if (i < text.length() && "=+-@＝＋－＠".indexOf(text.charAt(i)) >= 0) text = "'" + text;
        if (text.indexOf(delimiter) >= 0 || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    private static long offset(EventRecord event, long sessionStartMs) {
        Long time = event.getRecordingTimeMs();
        return Math.max(0, time != null ? time : Instant.parse(event.getTimestampUtc()).toEpochMilli() - sessionStartMs);
    }

    private static List<EventRecord> timeline(List<EventRecord> events, long sessionStartMs) {
        List<EventRecord> ordered = new ArrayList<>(events);
        ordered.sort(Comparator.comparingLong(event -> offset(event, sessionStartMs)));
        return ordered;
    }

    private static String title(EventRecord event, String separator) {
        String text = event.getCategory();
        if (!event.getDescription().isEmpty()) text += separator + event.getDescription();
        return text.replaceAll("[\\p{Cntrl}\\u0085\\u2028\\u2029]+", " ").trim();
    }

    /** Draft chapters. Merge titles within ten seconds instead of dropping stamps or shifting later chapters. */
    public static String toYouTubeChapters(List<EventRecord> events, long sessionStartMs) {
        if (events.isEmpty()) return "";
        StringBuilder out = new StringBuilder("00:00 ");
        long chapter = 0;
        boolean first = true;
        for (EventRecord event : timeline(events, sessionStartMs)) {
            long seconds = offset(event, sessionStartMs) / 1000;
            if (seconds - chapter >= 10) {
                if (first) out.append("Start");
                chapter = seconds;
                out.append('\n');
                if (seconds >= 3600) out.append(String.format(Locale.ROOT, "%02d:", seconds / 3600));
                out.append(String.format(Locale.ROOT, "%02d:%02d ", seconds / 60 % 60, seconds % 60));
            } else if (!first) {
                out.append(" / ");
            }
            out.append(title(event, ": "));
            first = false;
        }
        return out.append('\n').toString();
    }

    /** Generic timeline JSON, independent of ReplayMod's camera marker format. */
    private static String toTimelineMarkers(List<EventRecord> events, long sessionStartMs) {
        List<Map<String, Object>> markers = new ArrayList<>();
        for (EventRecord event : timeline(events, sessionStartMs)) {
            Map<String, Object> marker = new LinkedHashMap<>();
            marker.put("time", offset(event, sessionStartMs));
            marker.put("name", title(event, " - "));
            markers.add(marker);
        }
        return SimpleJson.stringify(markers);
    }

    /** A raw markers.json array for a recording whose zero matches the supplied clock. */
    public static String toReplayModMarkers(List<EventRecord> events, long sessionStartMs) {
        List<Map<String, Object>> markers = new ArrayList<>();
        for (EventRecord event : timeline(events, sessionStartMs)) {
            long time = event.getRecordingTimeMs() != null ? event.getRecordingTimeMs()
                    : Instant.parse(event.getTimestampUtc()).toEpochMilli() - sessionStartMs;
            if (event.getPosition() != null && time >= 0 && time <= Integer.MAX_VALUE) {
                markers.add(ReplayTimeline.marker(event, (int) time));
            }
        }
        return SimpleJson.stringify(markers);
    }
}
