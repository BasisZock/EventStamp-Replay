package com.eventstamp.bukkit.listeners;

import com.eventstamp.bukkit.EventStampBukkitPlugin;
import com.eventstamp.bukkit.StampCapture;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.Arrays;
import java.util.List;

public final class BukkitEventListener implements Listener {
    private static final List<String> BOSSES = Arrays.asList("ENDER_DRAGON", "WITHER", "ELDER_GUARDIAN", "WARDEN");
    private final EventStampBukkitPlugin plugin;

    public BukkitEventListener(EventStampBukkitPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!plugin.getConfig().getBoolean("auto-stamps.player-death", true)) return;
        Player player = event.getEntity();
        String message = event.getDeathMessage();
        record(player, "DEATH", message == null ? player.getName() + " died" : message);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null || killer.equals(event.getEntity())) return;
        String type = event.getEntityType().name();
        boolean boss = BOSSES.contains(type);
        if (!plugin.getConfig().getBoolean(boss ? "auto-stamps.boss-kills" : "auto-stamps.kills", boss)) return;
        record(killer, boss ? "BOSS" : "KILL", killer.getName() + " defeated " + type);
    }

    private void record(Player player, String category, String description) {
        if (!plugin.getCore().isSessionActive() || !plugin.allowed(player, "eventstamp.create")) return;
        StampCapture.save(plugin, player, category, description, "automatic", null);
    }
}
