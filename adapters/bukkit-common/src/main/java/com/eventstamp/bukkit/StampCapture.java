package com.eventstamp.bukkit;

import com.eventstamp.core.model.*;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Team;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Take one snapshot on the server thread for both manual and automatic stamps. */
public final class StampCapture {
    public static final String CONSOLE_ID = UUID.nameUUIDFromBytes("CONSOLE".getBytes(StandardCharsets.UTF_8)).toString();

    private StampCapture() {}

    public static String team(Player player) {
        // getEntryTeam was introduced partway through Minecraft 1.8.
        Team team = player.getServer().getScoreboardManager().getMainScoreboard().getPlayerTeam(player);
        return team == null ? null : team.getName();
    }

    public static EventRecord save(EventStampBukkitPlugin plugin, Player player, String category,
                                   String description, String source, PositionSnapshot manual) {
        FileConfiguration config = plugin.getConfig();
        String server = config.getString("server-name", "").trim();
        if (server.isEmpty()) server = plugin.getServer().getName();
        EventRecord.Builder stamp = new EventRecord.Builder()
            .category(category).description(description).tags(Collections.singletonList(source))
            .authority("SERVER")
            .environment(new EnvironmentSnapshot(plugin.getDescription().getVersion(),
                plugin.getServer().getBukkitVersion(), plugin.getServer().getName()));

        if (player == null) {
            stamp.player(new PlayerSnapshot(CONSOLE_ID, "Console", null))
                .provenance(new ProvenanceSnapshot(server, "unknown", "server"));
        } else {
            Location location = player.getLocation();
            World world = location.getWorld();
            stamp.player(new PlayerSnapshot(player.getUniqueId().toString(), player.getName(), team(player)))
                .provenance(new ProvenanceSnapshot(server, world.getName(), world.getEnvironment().name().toLowerCase(Locale.ROOT)))
                .gameTicks(Math.max(0, world.getFullTime()));
            if (manual == null && config.getBoolean("capture.position", true)) {
                stamp.position(new PositionSnapshot(location.getX(), location.getY(), location.getZ(),
                    location.getYaw(), location.getPitch()));
            }
            if (config.getBoolean("capture.player-state", true)) {
                List<String> effects = new ArrayList<>();
                for (PotionEffect effect : player.getActivePotionEffects()) {
                    effects.add(effect.getType().getName() + " lvl " + (effect.getAmplifier() + 1));
                }
                stamp.playerState(new PlayerStateSnapshot(player.getHealth(), player.getFoodLevel(), effects));
            }
            int radius = Math.min(config.getInt("capture.nearby-radius", 20), 64);
            int limit = Math.min(config.getInt("capture.nearby-limit", 8), 32);
            if (radius > 0 && limit > 0) {
                List<NearbyPlayerSnapshot> nearby = new ArrayList<>();
                for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
                    if (!(entity instanceof Player) || !player.canSee((Player) entity)) continue;
                    double distance = location.distance(entity.getLocation());
                    if (distance > radius) continue;
                    nearby.add(new NearbyPlayerSnapshot(entity.getUniqueId().toString(), entity.getName(), distance));
                    if (nearby.size() >= limit) break;
                }
                stamp.nearbyPlayers(nearby);
            }
        }
        if (manual != null) stamp.position(manual);
        EventRecord saved = plugin.getCore().createStamp(stamp);
        plugin.notifyProxy(saved, false);
        return saved;
    }
}
