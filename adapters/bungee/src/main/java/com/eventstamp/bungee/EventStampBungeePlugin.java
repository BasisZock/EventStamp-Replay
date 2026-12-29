package com.eventstamp.bungee;

import com.eventstamp.core.proxy.ProxySync;
import com.eventstamp.proxy.ProxyConfig;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;
import org.bstats.bungeecord.Metrics;

import java.io.IOException;
import java.util.logging.Level;

public class EventStampBungeePlugin extends Plugin implements Listener {
    private ProxySync sync;
    private Metrics metrics;

    @Override
    public void onEnable() {
        sync = new ProxySync(getDataFolder().toPath());
        try {
            if (ProxyConfig.metricsEnabled(getDataFolder().toPath())) {
                metrics = new Metrics(this, 36304);
            }
        } catch (IOException | RuntimeException | LinkageError error) {
            getLogger().warning("bStats disabled. " + error.getMessage());
        }
        getProxy().registerChannel(ProxySync.CHANNEL);
        getProxy().registerChannel(ProxySync.LEGACY_CHANNEL);
        getProxy().getPluginManager().registerListener(this, this);
        getProxy().getPluginManager().registerCommand(this, new Command("proxystamps", ProxySync.VIEW) {
            @Override
            public void execute(CommandSender sender, String[] args) {
                boolean mayExport = sender.hasPermission(ProxySync.EXPORT);
                getProxy().getScheduler().runAsync(EventStampBungeePlugin.this, () -> {
                    try {
                        for (String line : sync.command(args, mayExport)) {
                            sender.sendMessage(new TextComponent(line));
                        }
                    } catch (IOException | RuntimeException e) {
                        sender.sendMessage(new TextComponent("Could not read or export stamps. Check the proxy log."));
                        getLogger().log(Level.WARNING, "EventStamp command failed", e);
                    }
                });
            }
        });
    }

    @EventHandler
    public void onPluginMessage(PluginMessageEvent event) {
        String tag = event.getTag();
        if (!ProxySync.CHANNEL.equals(tag) && !ProxySync.LEGACY_CHANNEL.equals(tag)
                && !"legacy:eventstamp".equals(tag)) return;
        // Never forward the private channel in either direction.
        event.setCancelled(true);
        if (!(event.getSender() instanceof Server)) return;
        String backend = ((Server) event.getSender()).getInfo().getName();
        byte[] payload = event.getData();
        getProxy().getScheduler().runAsync(this, () -> {
            try {
                sync.receive(backend, payload);
            } catch (IOException | RuntimeException e) {
                getLogger().log(Level.WARNING, "Could not mirror EventStamp notification from " + backend, e);
            }
        });
    }

    @Override
    public void onDisable() {
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
        getProxy().unregisterChannel(ProxySync.CHANNEL);
        getProxy().unregisterChannel(ProxySync.LEGACY_CHANNEL);
    }
}
