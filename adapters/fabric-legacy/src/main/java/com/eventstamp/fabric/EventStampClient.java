package com.eventstamp.fabric;

import com.eventstamp.client.LocalCommands;
import com.eventstamp.core.model.EnvironmentSnapshot;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.eventstamp.core.model.PlayerStateSnapshot;
import com.eventstamp.core.model.PositionSnapshot;
import com.eventstamp.core.model.ProvenanceSnapshot;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v1.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v1.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.LiteralText;
import net.minecraft.util.math.Vec2f;

import java.util.List;
import java.util.stream.Collectors;

public final class EventStampClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LocalCommands commands = new LocalCommands(FabricLoader.getInstance().getGameDir(),
            task -> MinecraftClient.getInstance().execute(task));
        commands.register(ClientCommandManager.DISPATCHER, this::capture,
            (source, message) -> source.sendFeedback(new LiteralText(message)));
    }

    private EventRecord.Builder capture(FabricClientCommandSource source) {
        MinecraftClient client = source.getClient();
        ClientPlayerEntity player = source.getPlayer();
        ServerInfo server = client.getCurrentServerEntry();
        String dimension = source.getWorld().getRegistryKey().getValue().toString();
        String world = client.getServer() == null ? dimension : client.getServer().getSaveProperties().getLevelName();
        Vec2f rotation = player.getRotationClient();
        List<String> effects = player.getStatusEffects().stream()
            .map(effect -> effect.getTranslationKey() + " lvl " + (effect.getAmplifier() + 1))
            .collect(Collectors.toList());
        return new EventRecord.Builder()
            .authority("CLIENT")
            .player(new PlayerSnapshot(player.getUuidAsString(), player.getName().getString(), null))
            .position(new PositionSnapshot(player.getX(), player.getY(), player.getZ(), rotation.y, rotation.x))
            .playerState(new PlayerStateSnapshot(player.getHealth(), player.getHungerManager().getFoodLevel(), effects))
            .gameTicks(source.getWorld().getTime())
            .provenance(new ProvenanceSnapshot(server == null ? null : server.name, world, dimension))
            .environment(new EnvironmentSnapshot(version("eventstamp"), version("minecraft"), "Fabric"));
    }

    private static String version(String id) {
        return FabricLoader.getInstance().getModContainer(id).get().getMetadata().getVersion().getFriendlyString();
    }
}
