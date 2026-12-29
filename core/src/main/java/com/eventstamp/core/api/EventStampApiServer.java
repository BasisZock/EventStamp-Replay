package com.eventstamp.core.api;

import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.storage.EventStorage;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Optional read-only loopback endpoint. The administrator token grants access to all sessions. */
public final class EventStampApiServer {
    private static final String SESSIONS = "/api/v1/sessions";
    private static final String EVENTS = "/api/v1/events";
    private final EventStorage storage;
    private final int port;
    private final byte[] token;
    private HttpServer server;

    public EventStampApiServer(EventStorage storage, int port, String authToken) {
        if (authToken == null || !authToken.matches("[!-~]+")) {
            throw new IllegalArgumentException("Set a nonempty API token using printable ASCII without spaces");
        }
        this.storage = storage;
        this.port = port;
        this.token = authToken.getBytes(UTF_8);
    }

    public synchronized void start() throws IOException {
        if (server != null) return;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    synchronized InetSocketAddress address() { return server.getAddress(); }

    private void handle(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        String path = exchange.getRequestURI().getRawPath();
        if (auth == null || !auth.regionMatches(true, 0, "Bearer ", 0, 7) ||
                !MessageDigest.isEqual(token, auth.substring(7).getBytes(UTF_8))) {
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
            send(exchange, 401, "{\"error\":\"Unauthorized\"}");
        } else if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            send(exchange, 405, "{\"error\":\"GET required\"}");
        } else if (!SESSIONS.equals(path) && !EVENTS.equals(path)) {
            send(exchange, 404, "{\"error\":\"Unknown endpoint\"}");
        } else {
            try {
                send(exchange, 200, query(path, exchange.getRequestURI().getRawQuery()));
            } catch (IllegalArgumentException ex) {
                send(exchange, 400, "{\"error\":\"Invalid query parameters\"}");
            } catch (UncheckedIOException | UnsupportedOperationException ex) {
                send(exchange, 500, "{\"error\":\"Cannot read session data\"}");
            }
        }
    }

    private String query(String path, String raw) throws IOException {
        Map<String, String> params = new HashMap<>();
        if (raw != null && !raw.isEmpty()) {
            for (String pair : raw.split("&", -1)) {
                int split = pair.indexOf('=');
                if (split <= 0 || split == pair.length() - 1) throw new IllegalArgumentException();
                String key = pair.substring(0, split);
                String value = URLDecoder.decode(pair.substring(split + 1), "UTF-8");
                if (params.put(key, value) != null) throw new IllegalArgumentException();
            }
        }

        int offset = Integer.parseInt(params.getOrDefault("offset", "0"));
        int limit = Integer.parseInt(params.getOrDefault("limit", "100"));
        if (offset < 0 || limit < 1 || limit > 500) throw new IllegalArgumentException();
        params.remove("offset");
        params.remove("limit");
        if (SESSIONS.equals(path)) {
            if (!params.isEmpty()) throw new IllegalArgumentException();
            return SimpleJson.stringify(storage.getSessionIds().stream()
                .skip(offset).limit(limit).collect(Collectors.toList()));
        }

        String session = params.remove("session");
        String category = params.remove("category");
        String player = params.remove("player");
        if (session == null || !params.isEmpty()) throw new IllegalArgumentException();
        return ExportEngine.toJson(storage.getPage(session, event ->
            (category == null || category.equalsIgnoreCase(event.getCategory())) &&
            (player == null || player.equalsIgnoreCase(event.getPlayer().getUuid()) ||
                player.equalsIgnoreCase(event.getPlayer().getName())), offset, limit));
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, "HEAD".equals(exchange.getRequestMethod()) ? -1 : bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            if (!"HEAD".equals(exchange.getRequestMethod())) output.write(bytes);
        }
    }
}
