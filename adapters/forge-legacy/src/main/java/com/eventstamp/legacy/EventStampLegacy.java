package com.eventstamp.legacy;

import com.eventstamp.client.LocalActions;
import com.eventstamp.core.model.*;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/** Forge's public, SRG-named runtime API predates Brigadier. No chat or key interception. */
@Mod(modid = "eventstamp", name = "EventStamp", version = "1.0.0", clientSideOnly = true,
        acceptedMinecraftVersions = "[1.8,1.12.2]", acceptableRemoteVersions = "*")
public final class EventStampLegacy {
    private LocalActions actions;
    private String minecraft;
    private Constructor<?> literal;
    private Method send;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) throws ReflectiveOperationException {
        Loader loader = Loader.instance();
        actions = new LocalActions(loader.getConfigDir().toPath().toAbsolutePath().getParent(),
                EventStampLegacy::onClient);
        minecraft = loader.getMinecraftModContainer().getVersion();
        registerCommands();
    }

    // Resolve Minecraft.getMinecraft().addScheduledTask only for a background completion.
    private static void onClient(Runnable task) {
        try {
            Class<?> type = Class.forName("net.minecraft.client.Minecraft");
            Object client = type.getMethod("func_71410_x").invoke(null);
            type.getMethod("func_152344_a", Runnable.class).invoke(client, task);
        } catch (ReflectiveOperationException failure) {
            throw new RejectedExecutionException("Could not schedule EventStamp feedback on the client", failure);
        }
    }

    private void registerCommands() throws ReflectiveOperationException {
        // 1.9 changed both chat component names and the ICommand method descriptors.
        boolean oldChat = minecraft.equals("1.8") || minecraft.startsWith("1.8.");
        literal = Class.forName(oldChat ? "net.minecraft.util.ChatComponentText"
                : "net.minecraft.util.text.TextComponentString").getConstructor(String.class);
        send = Class.forName("net.minecraft.command.ICommandSender").getMethod("func_145747_a",
                Class.forName(oldChat ? "net.minecraft.util.IChatComponent" : "net.minecraft.util.text.ITextComponent"));

        Class<?> handler = Class.forName("net.minecraftforge.client.ClientCommandHandler");
        Class<?> command = Class.forName("net.minecraft.command.ICommand");
        Method register = handler.getMethod("func_71560_a", command);
        Method getName = command.getMethod("func_71517_b");
        Object dispatcher = handler.getField("instance").get(null);
        for (String name : new String[]{"localstamp", "localstamps"}) {
            Object implementation = Proxy.newProxyInstance(command.getClassLoader(), new Class<?>[]{command},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "func_71517_b": // name
                            case "toString": return name;
                            case "func_71518_a": return "/" + name;
                            case "func_71514_a": // aliases
                            case "func_180525_a": // tab completion
                            case "func_184883_a": return Collections.emptyList();
                            case "func_71519_b": // local permission
                            case "func_184882_a": return true;
                            case "func_82358_a": return false; // no player selector expansion
                            case "func_71515_b": // execute(sender, args) in 1.8
                            case "func_184881_a": // execute(server, sender, args) since 1.9
                                Object player = args[args.length - 2];
                                actions.execute(name, (String[]) args[args.length - 1],
                                        () -> capture(player), text -> reply(player, text));
                                return null;
                            case "compareTo": return name.compareTo((String) getName.invoke(args[0]));
                            case "hashCode": return System.identityHashCode(proxy);
                            case "equals": return proxy == args[0];
                            default: throw new UnsupportedOperationException(method.toString());
                        }
                    });
            register.invoke(dispatcher, implementation);
        }
    }

    private void reply(Object player, String text) {
        try {
            send.invoke(player, literal.newInstance(text));
        } catch (ReflectiveOperationException failure) {
            System.err.println(text + " (chat unavailable: " + failure + ")");
        }
    }

    private EventRecord.Builder capture(Object player) {
        try {
            Class<?> type = player.getClass();
            Object world = type.getField("field_70170_p").get(player);
            String dimension = String.valueOf(type.getField("field_71093_bK").getInt(player));
            String worldName = (String) call(call(world, "func_72912_H"), "func_76065_j");
            List<String> effects = new ArrayList<>();
            for (Object effect : (Collection<?>) call(player, "func_70651_bq")) {
                effects.add(call(effect, "func_76453_d") + " lvl " + (1 + (int) call(effect, "func_76458_c")));
            }
            return new EventRecord.Builder()
                    .environment(new EnvironmentSnapshot("1.0.0", minecraft, "Forge"))
                    .provenance(new ProvenanceSnapshot(null, worldName, dimension))
                    .gameTicks((long) call(world, "func_82737_E"))
                    .player(new PlayerSnapshot(call(player, "func_110124_au").toString(),
                            (String) call(player, "func_70005_c_"), null))
                    .position(new PositionSnapshot(type.getField("field_70165_t").getDouble(player),
                            type.getField("field_70163_u").getDouble(player), type.getField("field_70161_v").getDouble(player),
                            type.getField("field_70177_z").getFloat(player), type.getField("field_70125_A").getFloat(player)))
                    .playerState(new PlayerStateSnapshot((float) call(player, "func_110143_aJ"),
                            (int) call(call(player, "func_71024_bL"), "func_75116_a"), effects));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not read the local Forge player", failure);
        }
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }
}
