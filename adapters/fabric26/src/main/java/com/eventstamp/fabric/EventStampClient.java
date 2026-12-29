package com.eventstamp.fabric;

import com.eventstamp.client.LocalCommands;
import com.eventstamp.core.model.EnvironmentSnapshot;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.eventstamp.core.model.PlayerStateSnapshot;
import com.eventstamp.core.model.PositionSnapshot;
import com.eventstamp.core.model.ProvenanceSnapshot;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class EventStampClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        LocalCommands commands = new LocalCommands(loader.getGameDir(),
            task -> Minecraft.getInstance().execute(task));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
            commands.register(dispatcher, this::capture,
                (source, message) -> source.sendFeedback(Component.literal(message))));
    }

    private EventRecord.Builder capture(FabricClientCommandSource source) {
        var client = source.getClient();
        var player = source.getPlayer();
        var level = source.getLevel();
        var team = player.getTeam();
        var server = client.getCurrentServer();
        var integrated = client.getSingleplayerServer();
        String dimension = level.dimension().identifier().toString();
        String world = integrated == null ? dimension : integrated.getWorldData().getLevelName();
        var effects = player.getActiveEffects().stream()
            .map(effect -> effect.getDescriptionId() + " lvl " + (effect.getAmplifier() + 1))
            .toList();
        return new EventRecord.Builder()
            .authority("CLIENT")
            .player(new PlayerSnapshot(player.getUUID().toString(), player.getName().getString(),
                team == null ? null : team.getName()))
            .position(new PositionSnapshot(player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot()))
            .playerState(new PlayerStateSnapshot(player.getHealth(), player.getFoodData().getFoodLevel(), effects))
            .gameTicks(level.getLevelData().getGameTime())
            .provenance(new ProvenanceSnapshot(server == null ? null : server.name, world, dimension))
            .environment(new EnvironmentSnapshot(version("eventstamp"), version("minecraft"), "Fabric"));
    }

    private static String version(String id) {
        return FabricLoader.getInstance().getModContainer(id).orElseThrow()
            .getMetadata().getVersion().getFriendlyString();
    }
}
