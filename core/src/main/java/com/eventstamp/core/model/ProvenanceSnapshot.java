package com.eventstamp.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class ProvenanceSnapshot {
    private final String serverName;
    private final String worldName;
    private final String dimension;

    public ProvenanceSnapshot(String serverName, String worldName, String dimension) {
        this.serverName = serverName;
        this.worldName = worldName;
        this.dimension = dimension;
    }

    public String getServerName() { return serverName; }
    public String getWorldName() { return worldName; }
    public String getDimension() { return dimension; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("server_name", serverName);
        m.put("world_name", worldName);
        m.put("dimension", dimension);
        return m;
    }
}
