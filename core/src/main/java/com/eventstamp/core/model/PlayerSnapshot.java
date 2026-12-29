package com.eventstamp.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class PlayerSnapshot {
    private final String uuid;
    private final String name;
    private final String team;

    public PlayerSnapshot(String uuid, String name, String team) {
        this.uuid = uuid;
        this.name = name;
        this.team = team;
    }

    public String getUuid() { return uuid; }
    public String getName() { return name; }
    public String getTeam() { return team; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("uuid", uuid);
        m.put("name", name);
        m.put("team", team);
        return m;
    }
}
