package com.eventstamp.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PlayerStateSnapshot {
    private final double health;
    private final int hunger;
    private final List<String> activeEffects;

    public PlayerStateSnapshot(double health, int hunger, List<String> activeEffects) {
        this.health = health;
        this.hunger = hunger;
        this.activeEffects = activeEffects == null ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(activeEffects));
    }

    public double getHealth() { return health; }
    public int getHunger() { return hunger; }
    public List<String> getActiveEffects() { return activeEffects; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("health", health);
        m.put("hunger", hunger);
        m.put("active_effects", activeEffects);
        return m;
    }
}
