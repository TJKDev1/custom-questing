package io.github.tjkdev1.customquesting.client.editor;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.editor.RegistryExport;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.GsonHelper;

// /customquesting-editor export writes editor-data/ into the pack folder; see docs/EDITORS.md#editor-data. It shares
// the live sync spike's root for the reason in docs/EDITORS.md#commands.
public final class EditorExportCommand {
    private EditorExportCommand() {}

    public static <S> void register(
            CommandDispatcher<S> dispatcher,
            Path configDirectory,
            BiConsumer<S, Component> feedback,
            BiConsumer<S, Component> error) {
        Path folder = QuestPackSource.folder(configDirectory).resolve("editor-data");
        dispatcher.register(LiteralArgumentBuilder.<S>literal("customquesting-editor")
                .then(LiteralArgumentBuilder.<S>literal("export")
                        .executes(context -> export(context.getSource(), folder, feedback, error))));
    }

    private static <S> int export(
            S source, Path folder, BiConsumer<S, Component> feedback, BiConsumer<S, Component> error) {
        if (ItemAtlasExport.isRunning()) {
            error.accept(source, Component.translatable("customquesting.command.editor.export_running"));
            return 0;
        }
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        RegistryExport registries;
        if (server != null) {
            registries = RegistryExport.of(
                    server.registryAccess(), server.getAdvancements().getAllAdvancements());
        } else {
            // A remote server sends only some registries and the advancements the player can see.
            ClientPacketListener connection = minecraft.getConnection();
            registries = RegistryExport.of(
                    connection.registryAccess(),
                    connection.getAdvancements().getTree().nodes().stream()
                            .map(AdvancementNode::holder)
                            .toList());
        }
        GlyphWidths widths =
                GlyphWidths.measure(minecraft.font.getSplitter(), IntStream.rangeClosed(0, Character.MAX_CODE_POINT));
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("registries.json"), json(RegistryExport.CODEC, registries));
            Files.writeString(folder.resolve("glyph-widths.json"), json(GlyphWidths.CODEC, widths));
        } catch (IOException e) {
            error.accept(
                    source,
                    Component.translatable(
                            "customquesting.command.editor.write_failed", folder.toString(), e.toString()));
            return 0;
        }
        feedback.accept(
                source,
                Component.translatable(
                        server != null
                                ? "customquesting.command.editor.exported"
                                : "customquesting.command.editor.exported_remote",
                        registries.registries().size(),
                        registries.advancements().size(),
                        folder.toString()));
        int icons = ItemAtlasExport.start(
                minecraft,
                folder,
                message -> feedback.accept(source, message),
                message -> error.accept(source, message));
        feedback.accept(source, Component.translatable("customquesting.command.editor.rendering_icons", icons));
        return registries.registries().size();
    }

    // Compact, because only the editor reads these files and the glyph widths alone have about 16,000 ranges.
    static <T> String json(Codec<T> codec, T value) {
        return GsonHelper.toStableString(
                codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow());
    }
}
