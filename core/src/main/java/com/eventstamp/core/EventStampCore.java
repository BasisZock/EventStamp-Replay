package com.eventstamp.core;

import com.eventstamp.core.api.EventStampApiServer;
import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.permissions.PermissionEngine;
import com.eventstamp.core.storage.EventStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class EventStampCore {
    private final EventStorage storage;
    private final PermissionEngine permissions;
    private EventStorage.Session session;
    private long resumedNanos;
    private long elapsedAtResumeMs;
    private EventStampApiServer apiServer;

    public EventStampCore(Path dataDirectory) {
        this.storage = new EventStorage(dataDirectory);
        this.permissions = new PermissionEngine();
        this.session = storage.resumeSession();
        if (isSessionActive()) {
            // Count downtime across restarts, but never move behind the last recorded offset.
            resumedNanos = System.nanoTime();
            elapsedAtResumeMs = Math.max(0, System.currentTimeMillis() - session.startedMs);
            for (EventRecord event : getActiveSessionEvents()) {
                if (event.getRecordingTimeMs() != null) {
                    long prior = event.getReplayStartedMs() == null
                            ? event.getRecordingTimeMs() : event.getMonotonicTimeMs();
                    elapsedAtResumeMs = Math.max(elapsedAtResumeMs, prior);
                }
            }
        }
    }

    public EventStorage getStorage() { return storage; }
    public PermissionEngine getPermissions() { return permissions; }
    /** A stopped session stays selected so it can still be inspected and exported. */
    public synchronized String getActiveSessionId() { return session.id; }
    public synchronized long getSessionStartTimeMs() { return session.startedMs; }
    public synchronized boolean isSessionActive() { return session.stoppedMs == null; }

    public synchronized void startNewSession() {
        session = storage.startSession();
        resumedNanos = System.nanoTime();
        elapsedAtResumeMs = 0;
    }

    public synchronized void stopSession() {
        session = storage.stopSession();
    }

    public synchronized EventRecord createStamp(EventRecord.Builder builder) {
        if (builder == null) throw new IllegalArgumentException("Builder cannot be null");
        if (!isSessionActive()) throw new IllegalStateException("Session stopped. Start a new session to record stamps.");
        long elapsed = elapsedAtResumeMs + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - resumedNanos);
        EventRecord record = builder.sessionId(session.id).sessionElapsed(elapsed).build();
        storage.saveEvent(record);
        return record;
    }

    public boolean undoLastStamp(String playerUuid) {
        return undoLastRecord(playerUuid) != null;
    }

    public synchronized EventRecord undoLastRecord(String playerUuid) {
        return storage.undoLastRecord(session.id, playerUuid);
    }

    public synchronized List<EventRecord> getActiveSessionEvents() {
        return storage.getEventsForSession(session.id);
    }

    public synchronized String exportSession(String format) {
        return ExportEngine.export(getActiveSessionEvents(), format, session.startedMs);
    }

    public synchronized void enableApiServer(int port, String token) throws IOException {
        if (apiServer != null) {
            apiServer.stop();
        }
        apiServer = new EventStampApiServer(storage, port, token);
        apiServer.start();
    }

    public synchronized void disableApiServer() {
        if (apiServer != null) {
            apiServer.stop();
            apiServer = null;
        }
    }
}
