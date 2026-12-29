package com.eventstamp.client;

import com.eventstamp.core.model.EnvironmentSnapshot;
import com.eventstamp.core.model.EventRecord;
import com.eventstamp.core.model.PlayerSnapshot;
import com.eventstamp.core.model.PlayerStateSnapshot;
import com.eventstamp.core.model.PositionSnapshot;
import com.eventstamp.core.model.ProvenanceSnapshot;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/** Compiled against each loader's own Minecraft mappings. */
public final class MinecraftCommands {
    private static final Minecraft GAME = Minecraft.getInstance();
    private static final LocalCommands COMMANDS = new LocalCommands(GAME.gameDirectory.toPath(), GAME);

    private MinecraftCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, String loader) {
        COMMANDS.register(dispatcher, source -> capture(loader),
                (source, text) -> GAME.gui.getChat().addMessage(Component.literal(text)));
    }

    private static EventRecord.Builder capture(String loader) {
        LocalPlayer player = GAME.player;
        if (player == null) throw new IllegalStateException("Join a world to record a stamp.");

        var server = GAME.getCurrentServer();
        var local = GAME.getSingleplayerServer();
        var team = player.getTeam();
        String dimension = player.level().dimension().location().toString();
        String world = local == null ? dimension : local.getWorldData().getLevelName();
        var effects = player.getActiveEffects().stream()
                .map(effect -> effect.getDescriptionId() + " lvl " + (effect.getAmplifier() + 1))
                .toList();
        return new EventRecord.Builder()
                .authority("CLIENT")
                .gameTicks(player.level().getGameTime())
                .environment(new EnvironmentSnapshot("1.0.0", SharedConstants.getCurrentVersion().getName(), loader))
                .provenance(new ProvenanceSnapshot(server == null ? null : server.name, world, dimension))
                .player(new PlayerSnapshot(player.getUUID().toString(), player.getName().getString(),
                        team == null ? null : team.getName()))
                .position(new PositionSnapshot(player.getX(), player.getY(), player.getZ(),
                        player.getYRot(), player.getXRot()))
                .playerState(new PlayerStateSnapshot(player.getHealth(), player.getFoodData().getFoodLevel(), effects));
    }
}
