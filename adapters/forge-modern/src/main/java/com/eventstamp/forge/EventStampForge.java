package com.eventstamp.forge;

import com.eventstamp.client.MinecraftCommands;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("eventstamp")
public final class EventStampForge {
    @Mod.EventBusSubscriber(modid = "eventstamp", value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent
        public static void register(RegisterClientCommandsEvent event) {
            MinecraftCommands.register(event.getDispatcher(), "Forge");
        }
    }
}
