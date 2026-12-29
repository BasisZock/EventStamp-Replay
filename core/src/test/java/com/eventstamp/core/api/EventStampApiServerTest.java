package com.eventstamp.core.api;

import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.json.SimpleJson;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

public class EventStampApiServerTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private EventStampCore core;
    private EventStampApiServer api;

    @Before public void start() throws Exception {
        core = new EventStampCore(temp.getRoot().toPath());
        api = new EventStampApiServer(core.getStorage(), 0, "test-secret");
        api.start();
    }

    @After public void stop() { api.stop(); }

    private String request(String path, String method, String auth, int status) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + api.address().getPort() + "/api/v1/" + path);
        HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
        try {
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestMethod(method);
            if (auth != null) conn.setRequestProperty("Authorization", auth);
            assertEquals(path, status, conn.getResponseCode());
            assertEquals("no-store", conn.getHeaderField("Cache-Control"));
            if (status != 200) return null;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream(), UTF_8))) {
                return in.readLine();
            }
        } finally {
            conn.disconnect();
        }
    }

    private String get(String path) throws Exception {
        return request(path, "GET", "Bearer test-secret", 200);
    }

    @Test public void restrictsAccessToAuthenticatedGet() throws Exception {
        assertTrue(api.address().getAddress().isLoopbackAddress());
        for (String token : Arrays.asList(null, "", "   ", "a b")) {
            assertThrows(IllegalArgumentException.class, () -> new EventStampApiServer(core.getStorage(), 0, token));
        }
        request("sessions", "GET", null, 401);
        request("events", "GET", "Bearer wrong", 401);
        request("sessions", "GET", "test-secret", 401);
        request("sessions", "POST", "Bearer test-secret", 405);
        request("events/other", "GET", "Bearer test-secret", 404);
    }

    @Test public void rejectsMalformedOrUnboundedQueries() throws Exception {
        for (String path : Arrays.asList("events", "events?session=..%2Fsecret", "sessions?offset=-1",
                "sessions?limit=501", "sessions?limit=0", "sessions?limit=4&limit=2", "sessions?bad=1")) {
            request(path, "GET", "Bearer test-secret", 400);
        }
    }

    @Test public void filtersBeforePaginationAndReflectsUndo() throws Exception {
        String session = core.getActiveSessionId();
        PlayerSnapshot player = new PlayerSnapshot(UUID.randomUUID().toString(), "Alex", null);
        EventRecord.Builder stamp = new EventRecord.Builder().player(player).category("Boss & Build");
        core.createStamp(new EventRecord.Builder());
        EventRecord first = core.createStamp(stamp);
        EventRecord second = core.createStamp(stamp);
        String query = "events?session=" + session + "&category=boss+%26+build&player=";
        assertEquals("[" + second.toJson() + "]", get(query + "alex&offset=1&limit=1"));
        assertTrue(core.undoLastStamp(player.getUuid()));
        assertEquals("[" + first.toJson() + "]", get(query + player.getUuid()));
        assertEquals("[]", get(query + "unknown"));
        core.startNewSession();
        assertEquals(Arrays.asList(session, core.getActiveSessionId()), SimpleJson.parseArray(get("sessions")));
        assertEquals(Collections.singletonList(core.getActiveSessionId()),
            SimpleJson.parseArray(get("sessions?offset=1&limit=1")));
    }
}
