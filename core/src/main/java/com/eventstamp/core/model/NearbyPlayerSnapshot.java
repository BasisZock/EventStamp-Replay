package com.eventstamp.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class NearbyPlayerSnapshot {
    private final String uuid;
    private final String name;
    private final double distance;

    public NearbyPlayerSnapshot(String uuid, String name, double distance) {
        this.uuid = uuid;
        this.name = name;
        this.distance = distance;
    }

    public String getUuid() { return uuid; }
    public String getName() { return name; }
    public double getDistance() { return distance; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("uuid", uuid);
        m.put("name", name);
        m.put("distance", distance);
        return m;
    }
}
