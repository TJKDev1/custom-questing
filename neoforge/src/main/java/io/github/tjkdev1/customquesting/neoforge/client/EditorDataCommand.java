package io.github.tjkdev1.customquesting.neoforge.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.client.editor.GlyphWidths;
import io.github.tjkdev1.customquesting.client.editor.WrapFixtures;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

// Client commands for the text wrapping spike (#12), registered only in development runs. The spike needs one loader;
// Fabric's client commands take FabricClientCommandSource, so sharing this class would need a second registration.
// /customquesting editor export writes the default font's glyph widths to editor-data/glyph-widths.json.
// /customquesting editor wrap regenerates the fixtures in editor-data/wrap.json with the game's own font.
final class EditorDataCommand {
    private EditorDataCommand() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher, Path configDirectory) {
        Path folder = QuestPackSource.folder(configDirectory).resolve("editor-data");
        dispatcher.register(Commands.literal(CustomQuesting.MOD_ID)
                .then(Commands.literal("editor")
                        .then(Commands.literal("export")
                                .executes(context -> export(context.getSource(), folder.resolve("glyph-widths.json"))))
                        .then(Commands.literal("wrap")
                                .executes(context -> wrap(context.getSource(), folder.resolve("wrap.json"))))));
    }

    private static int export(CommandSourceStack source, Path file) {
        GlyphWidths widths = GlyphWidths.measure(splitter(), IntStream.rangeClosed(0, Character.MAX_CODE_POINT));
        // Compact, because the file has about 16,000 ranges and only the editor reads it.
        String json = GlyphWidths.CODEC
                .encodeStart(JsonOps.INSTANCE, widths)
                .getOrThrow()
                .toString();
        return write(source, file, json, widths.ranges().size());
    }

    private static int wrap(CommandSourceStack source, Path file) {
        WrapFixtures fixtures;
        try {
            fixtures = WrapFixtures.CODEC
                    .parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file)))
                    .getOrThrow();
        } catch (IOException | RuntimeException e) {
            source.sendFailure(
                    Component.translatable("customquesting.command.editor.read_failed", file.toString(), e.toString()));
            return 0;
        }
        WrapFixtures regenerated = fixtures.regenerate(splitter());
        String json = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .create()
                .toJson(WrapFixtures.CODEC
                        .encodeStart(JsonOps.INSTANCE, regenerated)
                        .getOrThrow());
        return write(source, file, json + "\n", regenerated.cases().size());
    }

    private static StringSplitter splitter() {
        return Minecraft.getInstance().font.getSplitter();
    }

    private static int write(CommandSourceStack source, Path file, String json, int count) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json);
        } catch (IOException e) {
            source.sendFailure(Component.translatable(
                    "customquesting.command.editor.write_failed", file.toString(), e.toString()));
            return 0;
        }
        source.sendSuccess(
                () -> Component.translatable("customquesting.command.editor.success", count, file.toString()), false);
        return count;
    }
}
