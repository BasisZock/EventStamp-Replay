package com.eventstamp.core.replay;

import com.eventstamp.core.json.SimpleJson;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Reads the timeline of a finished replay without loading its packet stream into memory. */
public final class ReplayArchive implements Closeable {
    private static final String MARKERS = "markers.json";
    private static final int MARKER_LIMIT = 16 * 1024 * 1024;
    private final Path source;
    private final ZipFile zip;
    private final long start;
    private final int duration;
    private final List<Object> markers;

    public ReplayArchive(Path source) throws IOException {
        this.source = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(this.source, LinkOption.NOFOLLOW_LINKS)
                || !this.source.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mcpr")) {
            throw new IOException("Choose a finished .mcpr recording.");
        }
        zip = new ZipFile(this.source.toFile());
        try {
            Set<String> names = new HashSet<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!names.add(name) || name.isEmpty() || name.startsWith("/") || name.contains("\\")
                        || name.indexOf('\0') >= 0 || name.matches("^[a-zA-Z]:.*")
                        || Arrays.asList(name.split("/")).contains("..")
                        || entry.getSize() < 0 || entry.getCrc() < 0) {
                    throw new IOException("Invalid or duplicate replay entry.");
                }
            }
            if (!names.contains("recording.tmcpr") || !names.contains("metaData.json")) {
                throw new IOException("Replay is missing packet data or metadata.");
            }
            Map<String, Object> meta = SimpleJson.parseObject(readJson("metaData.json", 4 * 1024 * 1024));
            start = milliseconds(meta.get("date"));
            long length = milliseconds(meta.get("duration"));
            if (length > Integer.MAX_VALUE) throw new IOException("Replay duration exceeds the marker time range.");
            duration = (int) length;
            markers = names.contains(MARKERS) ? SimpleJson.parseArray(readJson(MARKERS, MARKER_LIMIT))
                    : new ArrayList<>();
        } catch (IOException | RuntimeException failure) {
            zip.close();
            if (failure instanceof IOException) throw (IOException) failure;
            throw new IOException("Malformed replay metadata or markers.", failure);
        }
    }

    public long startMs() { return start; }
    public int durationMs() { return duration; }
    public List<Object> markers() { return markers; }

    private static long milliseconds(Object value) throws IOException {
        if (value instanceof Integer || value instanceof Long) {
            long ms = ((Number) value).longValue();
            if (ms >= 0) return ms;
        }
        throw new IOException("Replay date and duration must be non-negative integer milliseconds.");
    }

    private String readJson(String name, int limit) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry.getSize() > limit) throw new IOException("Replay " + name + " is too large.");
        ByteArrayOutputStream data = new ByteArrayOutputStream((int) entry.getSize());
        transfer(entry, data, new byte[8192]);
        return UTF_8.newDecoder().decode(ByteBuffer.wrap(data.toByteArray())).toString();
    }

    // ZipFile streams do not verify CRCs. Also enforce the declared size while inflating JSON.
    private void transfer(ZipEntry entry, OutputStream out, byte[] buffer) throws IOException {
        CRC32 crc = new CRC32();
        long remaining = entry.getSize();
        try (InputStream in = zip.getInputStream(entry)) {
            int n;
            while ((n = in.read(buffer)) != -1) {
                if ((remaining -= n) < 0) throw new IOException("Replay entry exceeds its declared size.");
                crc.update(buffer, 0, n);
                out.write(buffer, 0, n);
            }
        }
        if (remaining != 0 || crc.getValue() != entry.getCrc()) throw new IOException("Corrupt replay entry.");
    }

    /** Publish the new recording only after every entry and the ZIP directory have been written. */
    public Path writeCopy(List<?> mergedMarkers) throws IOException {
        byte[] json = SimpleJson.stringify(Objects.requireNonNull(mergedMarkers)).getBytes(UTF_8);
        if (json.length > MARKER_LIMIT) throw new IOException("Merged replay markers are too large.");
        Path temp = Files.createTempFile(source.getParent(), ".eventstamp-", ".tmp");
        try {
            try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(
                    Files.newOutputStream(temp, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)))) {
                out.setLevel(Deflater.BEST_SPEED);
                out.setComment(zip.getComment());
                byte[] buffer = new byte[64 * 1024];
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry original = entries.nextElement();
                    if (MARKERS.equals(original.getName())) continue;
                    // Copy data and ordinary attributes only, never platform-specific link metadata.
                    ZipEntry copy = new ZipEntry(original.getName());
                    copy.setTime(original.getTime());
                    copy.setComment(original.getComment());
                    copy.setMethod(original.getMethod());
                    if (copy.getMethod() == ZipEntry.STORED) {
                        copy.setSize(original.getSize());
                        copy.setCrc(original.getCrc());
                    }
                    out.putNextEntry(copy);
                    transfer(original, out, buffer);
                    out.closeEntry();
                }
                out.putNextEntry(new ZipEntry(MARKERS));
                out.write(json);
                out.closeEntry();
            }
            return publish(temp, source);
        } catch (IOException | RuntimeException | Error failure) {
            try { Files.deleteIfExists(temp); }
            catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    private static synchronized Path publish(Path temp, Path source) throws IOException {
        String file = source.getFileName().toString();
        String base = file.substring(0, file.length() - ".mcpr".length()) + " - EventStamp";
        for (int i = 1; ; i++) {
            String suffix = i == 1 ? "" : " (" + i + ")";
            try {
                return Files.move(temp, source.resolveSibling(base + suffix + ".mcpr"));
            } catch (FileAlreadyExistsException taken) {
                // Keep all earlier exports as well as the original.
            }
        }
    }

    @Override public void close() throws IOException { zip.close(); }
}
