package com.eventstamp.bukkit.commands;

import com.eventstamp.bukkit.EventStampBukkitPlugin;
import com.eventstamp.bukkit.StampCapture;
import com.eventstamp.core.EventStampCore;
import com.eventstamp.core.export.ExportEngine;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.eventstamp.core.model.PositionSnapshot;
import com.eventstamp.core.replay.ReplayTimeline;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Level;

public final class StampCommand implements TabExecutor {
    private static final List<String> ACTIONS = Arrays.asList("list", "undo", "export", "session", "config");
    private static final List<String> TRIGGERS = Arrays.asList("player-death", "boss-kills", "kills");
    private static final List<String> SCOPES = Arrays.asList("own", "team", "all");
    private static final List<String> SESSIONS = Arrays.asList("info", "list", "start", "stop");
    private final EventStampBukkitPlugin plugin;
    private final EventStampCore core;

    public StampCommand(EventStampBukkitPlugin plugin) {
        this.plugin = plugin;
        this.core = plugin.getCore();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = command.getName().toLowerCase(Locale.ROOT);
        if ("stamps".equals(action)) {
            action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
            if (ACTIONS.contains(action) && args.length > 0) args = Arrays.copyOfRange(args, 1, args.length);
            else action = "list";  // /stamps [count] or /stamps --last N
        }
        try {
            switch (action) {
                case "stamp": return stamp(sender, args);
                case "list": return list(sender, args);
                case "undo": case "stampundo": return undo(sender, args);
                case "export": case "stampexport": return export(sender, args);
                case "session": return session(sender, args);
                case "config": return config(sender, args);
                default: return false;
            }
        } catch (IllegalArgumentException badInput) {
            return false;
        } catch (IOException | RuntimeException failure) {
            plugin.getLogger().log(Level.WARNING, "Could not complete " + action, failure);
            sender.sendMessage(ChatColor.RED + "[EventStamp] Operation failed. Check the server log.");
            return true;
        }
    }

    private boolean denied(CommandSender sender, String node) {
        if (plugin.allowed(sender, "eventstamp." + node)) return false;
        sender.sendMessage(ChatColor.RED + "[EventStamp] You need eventstamp." + node);
        return true;
    }

    private boolean stamp(CommandSender sender, String[] args) {
        if (denied(sender, "create")) return true;
        if (!core.isSessionActive()) {
            sender.sendMessage(ChatColor.YELLOW + "[EventStamp] Recording is stopped. An admin can use /stamps session start.");
            return true;
        }
        String category = "CUSTOM";
        int start = 0;
        PositionSnapshot manual = null;
        if (args.length > 0 && "at".equalsIgnoreCase(args[0])) {
            if (args.length < 4) return false;
            double x = Double.parseDouble(args[1]), y = Double.parseDouble(args[2]), z = Double.parseDouble(args[3]);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return false;
            manual = new PositionSnapshot(x, y, z);
            start = 4;
        } else if (args.length > 0 && plugin.getCategories().contains(args[0].toUpperCase(Locale.ROOT))) {
            category = args[0].toUpperCase(Locale.ROOT);
            start = 1;
        }
        String description = String.join(" ", Arrays.copyOfRange(args, start, args.length));
        Player player = sender instanceof Player ? (Player) sender : null;
        EventRecord saved = StampCapture.save(plugin, player, category, description,
            manual == null ? "manual" : "manual_coordinates", manual);
        sender.sendMessage(ChatColor.GREEN + "[EventStamp] [" + saved.getCategory() + "] " +
            (description.isEmpty() ? "Timestamp recorded" : description) + " (" + saved.getId().substring(0, 8)
                + ") at " + ReplayTimeline.displayTime(saved));
        return true;
    }

    private String owner(CommandSender sender) {
        return sender instanceof Player ? ((Player) sender).getUniqueId().toString() : StampCapture.CONSOLE_ID;
    }

    // A user filter can only narrow the set permitted by the server.
    private String scope(CommandSender sender) {
        if (plugin.allowed(sender, "eventstamp.view.all")) return "all";
        return plugin.allowed(sender, "eventstamp.view.team") ? "team" : "own";
    }

    private List<EventRecord> visible(CommandSender sender, String sessionId, String scope) {
        List<EventRecord> events = new ArrayList<>(core.getStorage().getEventsForSession(sessionId));
        if ("all".equals(scope)) return events;
        String id = owner(sender);
        String team = "team".equals(scope) && sender instanceof Player ? StampCapture.team((Player) sender) : null;
        events.removeIf(event -> {
            PlayerSnapshot player = event.getPlayer();
            return player == null || (!id.equals(player.getUuid()) && (team == null || !team.equals(player.getTeam())));
        });
        return events;
    }

    private boolean list(CommandSender sender, String[] args) {
        if (denied(sender, "view.own")) return true;
        int limit = 10;
        String session = core.getActiveSessionId(), category = null, name = null;
        if (args.length == 1) limit = Integer.parseInt(args[0]);
        else for (int i = 0; i < args.length; i += 2) {
            if (i + 1 == args.length) return false;
            String value = args[i + 1];
            switch (args[i]) {
                case "--last": limit = Integer.parseInt(value); break;
                case "--category": category = value; break;
                case "--player": name = value; break;
                case "--session": session = UUID.fromString(value).toString(); break;
                default: return false;
            }
        }
        if (limit < 1 || limit > 50) return false;
        List<EventRecord> events = visible(sender, session, scope(sender));
        final String wantedCategory = category, wantedName = name;
        events.removeIf(event -> (wantedCategory != null && !wantedCategory.equalsIgnoreCase(event.getCategory()))
            || (wantedName != null && (event.getPlayer() == null || !wantedName.equalsIgnoreCase(event.getPlayer().getName()))));
        sender.sendMessage(ChatColor.AQUA + "=== EventStamps (" + Math.min(limit, events.size()) + " of " + events.size() + ") ===");
        for (int i = Math.max(0, events.size() - limit); i < events.size(); i++) {
            EventRecord event = events.get(i);
            String author = event.getPlayer() == null ? "Server" : event.getPlayer().getName();
            sender.sendMessage(ChatColor.GRAY + ReplayTimeline.displayTime(event) + " " + ChatColor.GOLD + "[" + event.getCategory()
                + "] " + ChatColor.WHITE + event.getDescription() + ChatColor.GRAY + " (" + author + ")");
        }
        return true;
    }

    private boolean undo(CommandSender sender, String[] args) {
        if (args.length != 0) return false;
        if (denied(sender, "undo.own")) return true;
        EventRecord removed = core.undoLastRecord(owner(sender));
        if (removed != null) plugin.notifyProxy(removed, true);
        sender.sendMessage(removed == null ? "No timestamps to undo." : "Removed your last timestamp.");
        return true;
    }

    private boolean export(CommandSender sender, String[] args) throws IOException {
        if (denied(sender, "export") || denied(sender, "view.own")) return true;
        String format = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "json";
        String scope = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : scope(sender);
        if (args.length > 2 || !ExportEngine.FORMATS.contains(format) || !SCOPES.contains(scope)) return false;
        if (denied(sender, "view." + scope)) return true;

        String session = core.getActiveSessionId();
        List<EventRecord> events = visible(sender, session, scope);
        String content = ExportEngine.export(events, format, core.getSessionStartTimeMs());
        Path dir = Files.createDirectories(plugin.getDataFolder().toPath().resolve("exports"));
        Path file = Files.createTempFile(dir, "session-" + session.substring(0, 8) + "-" + scope + "-",
            "." + ExportEngine.extension(format));
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
        sender.sendMessage(ChatColor.GREEN + "[EventStamp] Exported session to: exports/" + file.getFileName());
        return true;
    }

    private boolean session(CommandSender sender, String[] args) {
        String action = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        if (args.length > 1 || !SESSIONS.contains(action)) return false;
        if (denied(sender, "info".equals(action) ? "view.own" : "admin")) return true;
        if ("list".equals(action)) {
            List<String> ids = core.getStorage().getSessionIds();
            sender.sendMessage("Sessions (" + ids.size() + ")");
            for (String id : ids.subList(Math.max(0, ids.size() - 10), ids.size())) sender.sendMessage(id);
            return true;
        }
        if ("start".equals(action)) core.startNewSession();
        if ("stop".equals(action)) core.stopSession();
        sender.sendMessage("Session " + core.getActiveSessionId() + (core.isSessionActive() ? " (active)" : " (stopped)"));
        return true;
    }

    private boolean config(CommandSender sender, String[] args) {
        if (denied(sender, "admin")) return true;
        if (args.length != 0) {
            if (args.length != 2 || !TRIGGERS.contains(args[0]) || !Arrays.asList("on", "off").contains(args[1])) return false;
            plugin.getConfig().set("auto-stamps." + args[0], "on".equals(args[1]));
            plugin.saveConfig();
        }
        sender.sendMessage("Categories " + String.join(", ", plugin.getCategories()));
        for (String key : TRIGGERS) sender.sendMessage(key + " = " + plugin.getConfig().getBoolean("auto-stamps." + key));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 0) return Collections.emptyList();
        List<String> options = Collections.emptyList();
        if (args.length == 1) {
            if ("stamp".equals(command.getName())) {
                options = new ArrayList<>(plugin.getCategories());
                options.add("at");
            } else if ("stamps".equals(command.getName())) options = ACTIONS;
            else if ("stampexport".equals(command.getName())) options = ExportEngine.FORMATS;
        } else if ("stamps".equals(command.getName())) {
            switch (args[0]) {
                case "session": options = SESSIONS; break;
                case "config": options = args.length == 2 ? TRIGGERS : Arrays.asList("on", "off"); break;
                case "export": options = args.length == 2 ? ExportEngine.FORMATS : SCOPES; break;
                case "list": options = Arrays.asList("--last", "--player", "--category", "--session"); break;
            }
        }
        List<String> result = new ArrayList<>();
        for (String value : options) {
            if (value.toLowerCase(Locale.ROOT).startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))) result.add(value);
        }
        return result;
    }
}
