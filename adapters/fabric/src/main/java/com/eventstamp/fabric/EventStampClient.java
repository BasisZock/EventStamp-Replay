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
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.world.WorldProperties;

public final class EventStampClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        LocalCommands commands = new LocalCommands(loader.getGameDir(),
            task -> MinecraftClient.getInstance().execute(task));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
            commands.register(dispatcher, this::capture,
                (source, message) -> source.sendFeedback(Text.literal(message))));
    }

    private EventRecord.Builder capture(FabricClientCommandSource source) {
        var client = source.getClient();
        var player = source.getPlayer();
        var world = source.getWorld();
        var server = client.getCurrentServerEntry();
        var integrated = client.getServer();
        String dimension = world.getRegistryKey().getValue().toString();
        String worldName = integrated == null ? dimension : integrated.getSaveProperties().getLevelName();
        var effects = player.getStatusEffects().stream()
            .map(effect -> effect.getTranslationKey() + " lvl " + (effect.getAmplifier() + 1))
            .toList();

        // World#getTime moved in 1.21.11. The properties interface is stable.
        WorldProperties properties = world.getLevelProperties();
        return new EventRecord.Builder()
            .authority("CLIENT")
            .player(new PlayerSnapshot(player.getUuidAsString(), player.getName().getString(), null))
            .position(new PositionSnapshot(player.getX(), player.getY(), player.getZ(),
                player.getYaw(), player.getPitch()))
            .playerState(new PlayerStateSnapshot(player.getHealth(), player.getHungerManager().getFoodLevel(), effects))
            .gameTicks(properties.getTime())
            .provenance(new ProvenanceSnapshot(server == null ? null : server.name, worldName, dimension))
            .environment(new EnvironmentSnapshot(version("eventstamp"), version("minecraft"), "Fabric"));
    }

    private static String version(String id) {
        return FabricLoader.getInstance().getModContainer(id).orElseThrow()
            .getMetadata().getVersion().getFriendlyString();
    }
}
