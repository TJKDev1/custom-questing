package io.github.tjkdev1.customquesting.client.livesync;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

// The spike's client command, /customquesting-editor open and close. The loaders register it only in development
// runs. Its own root keeps it apart from the server's /customquesting; see docs/EDITORS.md#commands.
public final class EditorCommand {
    // The hosted editor on GitHub Pages; see docs/EDITORS.md#security.
    private static final String HOSTED_ORIGIN = "https://tjkdev1.github.io";

    // Only the client thread runs commands, so the session needs no locking.
    private static @Nullable EditorServer session;

    private EditorCommand() {}

    public static <S> void register(CommandDispatcher<S> dispatcher, BiConsumer<S, Component> feedback) {
        dispatcher.register(LiteralArgumentBuilder.<S>literal("customquesting-editor")
                .then(LiteralArgumentBuilder.<S>literal("open").executes(context -> {
                    EditorServer server = session != null ? session : EditorServer.start(Set.of(HOSTED_ORIGIN));
                    session = server;
                    feedback.accept(
                            context.getSource(),
                            Component.translatable(
                                    "customquesting.command.editor_server.open", server.port(), server.token()));
                    return server.port();
                }))
                .then(LiteralArgumentBuilder.<S>literal("close").executes(context -> {
                    EditorServer server = session;
                    if (server == null) {
                        feedback.accept(
                                context.getSource(),
                                Component.translatable("customquesting.command.editor_server.not_open"));
                        return 0;
                    }
                    server.close();
                    session = null;
                    feedback.accept(
                            context.getSource(), Component.translatable("customquesting.command.editor_server.close"));
                    return 1;
                })));
    }
}
