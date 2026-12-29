package com.eventstamp.neoforge;

import com.eventstamp.client.MinecraftCommands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "eventstamp", dist = Dist.CLIENT)
public final class EventStampNeoForge {
    public EventStampNeoForge() {
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                MinecraftCommands.register(event.getDispatcher(), "NeoForge"));
    }
}
