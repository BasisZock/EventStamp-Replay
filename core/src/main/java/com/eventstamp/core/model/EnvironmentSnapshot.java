package com.eventstamp.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class EnvironmentSnapshot {
    private final String eventstampVersion;
    private final String minecraftVersion;
    private final String platform;

    public EnvironmentSnapshot(String eventstampVersion, String minecraftVersion, String platform) {
        this.eventstampVersion = eventstampVersion;
        this.minecraftVersion = minecraftVersion;
        this.platform = platform;
    }

    public String getEventstampVersion() { return eventstampVersion; }
    public String getMinecraftVersion() { return minecraftVersion; }
    public String getPlatform() { return platform; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("eventstamp_version", eventstampVersion);
        m.put("minecraft_version", minecraftVersion);
        m.put("platform", platform);
        return m;
    }
}
