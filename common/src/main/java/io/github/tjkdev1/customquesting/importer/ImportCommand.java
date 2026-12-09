package io.github.tjkdev1.customquesting.importer;

import com.mojang.brigadier.CommandDispatcher;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// /customquesting import ftbquests. The import reads and writes many files, so it runs on the IO pool and replies on
// the server thread.
public final class ImportCommand {
    private static final Logger LOGGER = LoggerFactory.getLogger(ImportCommand.class);

    private ImportCommand() {}

    record Reply(boolean imported, Component message) {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Path configDirectory) {
        dispatcher.register(Commands.literal(CustomQuesting.MOD_ID)
                .then(Commands.literal("import")
                        .requires(source -> Platform.CURRENT.hasPermission(source, QuestPermission.EDIT))
                        .then(Commands.literal("ftbquests")
                                .executes(context -> importFtbQuests(context.getSource(), configDirectory)))));
    }

    private static int importFtbQuests(CommandSourceStack source, Path configDirectory) {
        CompletableFuture<?> unused = CompletableFuture.supplyAsync(
                        () -> importFtbQuests(configDirectory, source.registryAccess()), Util.ioPool())
                .thenAcceptAsync(
                        reply -> {
                            if (reply.imported()) {
                                source.sendSuccess(reply::message, true);
                            } else {
                                source.sendFailure(reply.message());
                            }
                        },
                        source.getServer());
        return 1;
    }

    // Writes the report to config/customquesting/import/ftbquests.txt.
    static Reply importFtbQuests(Path configDirectory, HolderLookup.Provider registries) {
        Path from = configDirectory.resolve("ftbquests").resolve("quests");
        Path pack = QuestPackSource.folder(configDirectory);
        if (!Files.isDirectory(from.resolve("chapters"))) {
            return new Reply(false, Component.translatable("customquesting.command.import.no_chapters"));
        }
        if (Files.exists(FtbQuestsImporter.target(pack))) {
            return new Reply(false, Component.translatable("customquesting.command.import.exists"));
        }
        try {
            FtbQuestsImporter.Result result = FtbQuestsImporter.run(from, pack, registries);
            Path report = configDirectory
                    .resolve(CustomQuesting.MOD_ID)
                    .resolve("import")
                    .resolve("ftbquests.txt");
            Files.createDirectories(report.getParent());
            Files.writeString(report, String.join("\n", result.report()) + "\n", StandardCharsets.UTF_8);
            LOGGER.info("Imported {} chapters and {} quests from {}", result.chapters(), result.quests(), from);
            return new Reply(
                    true,
                    Component.translatable(
                            "customquesting.command.import.success",
                            result.chapters(),
                            result.quests(),
                            result.report().size()));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Couldn't import {}", from, e);
            return new Reply(false, Component.translatable("customquesting.command.import.failed"));
        }
    }
}
