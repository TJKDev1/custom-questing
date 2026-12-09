package io.github.tjkdev1.customquesting.neoforge.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.client.editor.WrapFixtures;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

// The text wrapping spike's (#12) client command, registered only in development runs. The spike needs one loader;
// Fabric's client commands take FabricClientCommandSource, so sharing this class would need a second registration.
// /customquesting editor wrap regenerates the fixtures in editor-data/wrap.json with the game's own font.
final class EditorDataCommand {
    private EditorDataCommand() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher, Path configDirectory) {
        Path folder = QuestPackSource.folder(configDirectory).resolve("editor-data");
        dispatcher.register(Commands.literal(CustomQuesting.MOD_ID)
                .then(Commands.literal("editor")
                        .then(Commands.literal("wrap")
                                .executes(context -> wrap(context.getSource(), folder.resolve("wrap.json"))))));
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
        WrapFixtures regenerated =
                fixtures.regenerate(Minecraft.getInstance().font.getSplitter());
        String json = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .create()
                .toJson(WrapFixtures.CODEC
                        .encodeStart(JsonOps.INSTANCE, regenerated)
                        .getOrThrow());
        return write(source, file, json + "\n", regenerated.cases().size());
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
