package com.eventstamp.velocity;

import com.eventstamp.core.proxy.ProxySync;
import com.eventstamp.proxy.ProxyConfig;
import com.google.inject.Inject;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.LegacyChannelIdentifier;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import net.kyori.adventure.text.Component;
import org.bstats.velocity.Metrics;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;

@Plugin(
    id = "eventstamp",
    name = "EventStamp",
    version = "1.0.0",
    description = "EventStamp proxy aggregator for Velocity",
    authors = {"EventStamp Team"}
)
public class EventStampVelocityPlugin {
    private static final MinecraftChannelIdentifier CHANNEL = MinecraftChannelIdentifier.from(ProxySync.CHANNEL);
    private static final LegacyChannelIdentifier LEGACY = new LegacyChannelIdentifier(ProxySync.LEGACY_CHANNEL);
    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private final Metrics.Factory metricsFactory;
    private Metrics metrics;
    private ProxySync sync;

    @Inject
    public EventStampVelocityPlugin(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory,
                                    Metrics.Factory metricsFactory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.metricsFactory = metricsFactory;
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        sync = new ProxySync(dataDirectory);
        try {
            if (ProxyConfig.metricsEnabled(dataDirectory) && ProxyConfig.velocityAllowsMetrics(dataDirectory)) {
                metrics = metricsFactory.make(this, 36305);
            }
        } catch (IOException | RuntimeException | LinkageError error) {
            logger.warn("bStats disabled.", error);
        }
        server.getChannelRegistrar().register(CHANNEL, LEGACY);
        var commands = server.getCommandManager();
        var meta = commands.metaBuilder("proxystamps").plugin(this).build();
        commands.register(meta, new SimpleCommand() {
            @Override
            public boolean hasPermission(Invocation invocation) {
                return invocation.source().hasPermission(ProxySync.VIEW);
            }

            @Override
            public void execute(Invocation invocation) {
                var sender = invocation.source();
                try {
                    for (String line : sync.command(invocation.arguments(), sender.hasPermission(ProxySync.EXPORT))) {
                        sender.sendMessage(Component.text(line));
                    }
                } catch (IOException | RuntimeException e) {
                    sender.sendMessage(Component.text("Could not read or export stamps. Check the proxy log."));
                    logger.warn("EventStamp command failed", e);
                }
            }
        });
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (metrics != null) metrics.shutdown();
    }

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!CHANNEL.equals(event.getIdentifier()) && !LEGACY.equals(event.getIdentifier())) return;
        // Mark handled before testing the source to block spoofing and leaking records to players.
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if (!(event.getSource() instanceof ServerConnection connection)) return;
        String backend = connection.getServerInfo().getName();
        try {
            sync.receive(backend, event.getData());
        } catch (IOException | RuntimeException e) {
            logger.warn("Could not mirror EventStamp notification from " + backend, e);
        }
    }
}
