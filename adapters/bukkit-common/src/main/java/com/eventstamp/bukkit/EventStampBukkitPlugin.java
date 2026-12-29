package com.eventstamp.bukkit;

import com.eventstamp.bukkit.commands.StampCommand;
import com.eventstamp.bukkit.listeners.BukkitEventListener;
import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.permissions.PermissionDecision;
import com.eventstamp.core.permissions.PermissionEngine;
import com.eventstamp.core.proxy.ProxySync;
import org.bstats.bukkit.Metrics;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class EventStampBukkitPlugin extends JavaPlugin {
    private EventStampCore core;
    private Metrics metrics;
    private String channel;
    private final List<String> categories = new ArrayList<>();

    public EventStampCore getCore() { return core; }
    public List<String> getCategories() { return categories; }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        core = new EventStampCore(getDataFolder().toPath().resolve("data"));
        for (String value : getConfig().getStringList("categories")) {
            String id = value.trim().toUpperCase(Locale.ROOT);
            if (!id.isEmpty() && !categories.contains(id)) categories.add(id);
        }
        if (!categories.contains("CUSTOM")) categories.add("CUSTOM");
        setupPermissions();
        StampCommand commands = new StampCommand(this);
        for (String name : getDescription().getCommands().keySet()) {
            getCommand(name).setExecutor(commands);
            getCommand(name).setTabCompleter(commands);
        }
        getServer().getPluginManager().registerEvents(new BukkitEventListener(this), this);

        if (getConfig().getBoolean("proxy.enabled", false)) {
            channel = getServer().getBukkitVersion().matches("1\\.(8|9|10|11|12)\\b.*")
                ? ProxySync.LEGACY_CHANNEL : ProxySync.CHANNEL;
            getServer().getMessenger().registerOutgoingPluginChannel(this, channel);
        }
        if (getConfig().getBoolean("api.enabled", false)) {
            int port = getConfig().getInt("api.port", 8088);
            try {
                core.enableApiServer(port, getConfig().getString("api.token", ""));
                getLogger().info("JSON API running on port " + port);
            } catch (Exception e) {
                getLogger().warning("JSON API disabled. " + e.getMessage());
            }
        }
        if (getConfig().getBoolean("bstats", true)) {
            try {
                metrics = new Metrics(this, 36303);
            } catch (RuntimeException | LinkageError error) {
                getLogger().warning("bStats disabled. " + error.getMessage());
            }
        }
        getLogger().info("EventStamp 1.0 successfully enabled on " + getServer().getName() + " " + getServer().getVersion());
    }

    @Override
    public void onDisable() {
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
        if (core != null) core.disableApiServer();
        categories.clear();
        channel = null;
    }

    private void setupPermissions() {
        PermissionEngine permissions = core.getPermissions();
        ConfigurationSection roles = getConfig().getConfigurationSection("roles");
        if (roles != null) {
            for (String name : roles.getKeys(false)) permissions.configureRole(name, roles.getStringList(name));
        }
        ConfigurationSection assignments = getConfig().getConfigurationSection("player-roles");
        if (assignments != null) {
            for (String id : assignments.getKeys(false)) {
                permissions.assignPlayerRole(UUID.fromString(id), assignments.getString(id));
            }
        }

        if (getServer().getPluginManager().isPluginEnabled("LuckPerms")) {
            try {
                permissions.setLuckPermsProvider(LuckPermsHook.connect());
            } catch (RuntimeException | LinkageError e) {
                getLogger().severe("LuckPerms failed to initialize. Denying player actions. " + e);
                permissions.setLuckPermsProvider((id, node) -> PermissionDecision.DENY);
            }
        }
    }

    // Isolate references to the optional API so older servers can load without it.
    private static final class LuckPermsHook {
        static PermissionEngine.LuckPermsProvider connect() {
            net.luckperms.api.LuckPerms lp = net.luckperms.api.LuckPermsProvider.get();
            return (id, node) -> {
                net.luckperms.api.model.user.User user = lp.getUserManager().getUser(id);
                if (user == null) return PermissionDecision.DENY;
                switch (user.getCachedData().getPermissionData().checkPermission(node)) {
                    case TRUE: return PermissionDecision.ALLOW;
                    case FALSE: return PermissionDecision.DENY;
                    default: return PermissionDecision.UNSET;
                }
            };
        }
    }

    public boolean allowed(CommandSender sender, String node) {
        if (!(sender instanceof Player)) {
            return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
        }
        try {
            return core.getPermissions().hasPermission(((Player) sender).getUniqueId(), node,
                () -> sender.hasPermission(node));
        } catch (RuntimeException | LinkageError e) {
            getLogger().warning("Permission check failed for " + node + ". Access denied. " + e);
            return false;
        }
    }

    public void notifyProxy(EventRecord event, boolean undo) {
        if (channel == null) return;
        try {
            for (Player carrier : getServer().getOnlinePlayers()) {
                if (carrier.getListeningPluginChannels().contains(channel)) {
                    carrier.sendPluginMessage(this, channel, undo ? ProxySync.undo(event) : ProxySync.stamp(event));
                    return;
                }
            }
            getLogger().warning("No proxy connection for event " + event.getId());
        } catch (RuntimeException e) {
            getLogger().warning("Local change saved. Proxy update failed. " + e.getMessage());
        }
    }
}
