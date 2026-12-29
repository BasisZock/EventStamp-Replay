package com.eventstamp.client;

import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.replay.ReplayTimeline;

import java.lang.reflect.Field;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Optional ReplayMod bridge. Only called synchronously on the client thread. */
final class LiveReplay {
    private final Object listener;
    private final int time;

    private LiveReplay(Object listener, int time) {
        this.listener = listener;
        this.time = time;
    }

    static LiveReplay sample(EventRecord.Builder builder) {
        try {
            Class<?> type = Class.forName("com.replaymod.recording.ReplayModRecording", false,
                    LiveReplay.class.getClassLoader());
            Object mod = type.getField("instance").get(null);
            if (mod == null) return null;
            Object connection = type.getMethod("getConnectionEventHandler").invoke(mod);
            if (connection == null) return null;
            Object listener = connection.getClass().getMethod("getPacketListener").invoke(connection);
            if (listener == null) return null;

            // ReplayMod subtracts integrated-server pauses from its packet clock. Its startTime
            // is the date stored in metaData.json and identifies the replay after it closes.
            long ms = ((Number) listener.getClass().getMethod("getCurrentDuration").invoke(listener)).longValue();
            Field start = listener.getClass().getDeclaredField("startTime");
            start.setAccessible(true);
            long date = start.getLong(listener);
            if (date <= 0 || ms < 0 || ms > Integer.MAX_VALUE) return null;
            builder.replayClock(date, (int) ms);
            return new LiveReplay(listener, (int) ms);
        } catch (ClassNotFoundException absent) {
            return null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            Logger.getLogger("EventStamp").log(Level.FINE, "Replay clock unavailable", incompatible);
            return null;
        }
    }

    // Queue only after the journal write succeeds. A failed bridge leaves an importable stamp.
    boolean mark(EventRecord event) {
        try {
            listener.getClass().getMethod("addMarker", String.class, int.class)
                    .invoke(listener, ReplayTimeline.label(event), time);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            Logger.getLogger("EventStamp").log(Level.FINE, "Could not queue live replay marker", incompatible);
            return false;
        }
    }
}
