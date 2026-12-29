package com.eventstamp.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class PositionSnapshot {
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private final boolean hasRotation;

    public PositionSnapshot(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = Float.NaN;
        this.pitch = Float.NaN;
        this.hasRotation = false;
    }

    public PositionSnapshot(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.hasRotation = true;
    }

    public double getX() { return x; }
    public double getY() { return y; }
    public double getZ() { return z; }
    public boolean hasRotation() { return hasRotation; }
    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("x", x);
        m.put("y", y);
        m.put("z", z);
        if (hasRotation) {
            m.put("yaw", yaw);
            m.put("pitch", pitch);
        }
        return m;
    }
}
