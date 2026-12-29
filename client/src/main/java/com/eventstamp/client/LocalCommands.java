package com.eventstamp.client;

import com.eventstamp.core.model.EventRecord;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;

import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Separate local command names leave server commands and permission decisions intact. */
public final class LocalCommands {
    private final LocalActions actions;

    public LocalCommands(Path gameDir) {
        this(gameDir, Runnable::run);
    }

    public LocalCommands(Path gameDir, Executor onClient) {
        actions = new LocalActions(gameDir, onClient);
    }

    public <S> void register(CommandDispatcher<S> dispatcher, Function<S, EventRecord.Builder> capture,
                             BiConsumer<S, String> send) {
        for (String name : new String[] {"localstamp", "localstamps"}) {
            dispatcher.register(LiteralArgumentBuilder.<S>literal(name)
                .executes(ctx -> actions.execute(name, new String[0], () -> capture.apply(ctx.getSource()),
                    message -> send.accept(ctx.getSource(), message)))
                .then(RequiredArgumentBuilder.<S, String>argument("args", StringArgumentType.greedyString())
                    .executes(ctx -> actions.execute(name, StringArgumentType.getString(ctx, "args").trim().split("\\s+"),
                        () -> capture.apply(ctx.getSource()), message -> send.accept(ctx.getSource(), message)))));
        }
    }
}
