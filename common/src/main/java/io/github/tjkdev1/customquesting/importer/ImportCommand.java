package io.github.tjkdev1.customquesting.importer;

import com.mojang.brigadier.CommandDispatcher;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// /customquesting import ftbquests. The import reads and writes many files, so it runs on the IO pool and replies on
// the server thread.
public final class ImportCommand {
    private static final Logger LOGGER = LoggerFactory.getLogger(ImportCommand.class);

    private ImportCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Path configDirectory) {
        dispatcher.register(Commands.literal(CustomQuesting.MOD_ID)
                .then(Commands.literal("import")
                        .requires(source -> Platform.CURRENT.hasPermission(source, QuestPermission.EDIT))
                        .then(Commands.literal("ftbquests")
                                .executes(context -> importFtbQuests(context.getSource(), configDirectory)))));
    }

    private static int importFtbQuests(CommandSourceStack source, Path configDirectory) {
        Path from = configDirectory.resolve("ftbquests").resolve("quests");
        Path report =
                configDirectory.resolve(CustomQuesting.MOD_ID).resolve("import").resolve("ftbquests.txt");
        CompletableFuture<?> unused = CompletableFuture.supplyAsync(
                        () -> {
                            FtbQuestsImporter.Result result = FtbQuestsImporter.run(
                                    from, QuestPackSource.folder(configDirectory), source.registryAccess());
                            writeReport(report, result);
                            return result;
                        },
                        Util.ioPool())
                .whenCompleteAsync(
                        (result, error) -> {
                            if (error == null) {
                                LOGGER.info(
                                        "Imported {} chapters and {} quests from {}",
                                        result.chapters(),
                                        result.quests(),
                                        from);
                                source.sendSuccess(() -> success(result), true);
                            } else {
                                Throwable wrapped = error.getCause();
                                Throwable cause =
                                        error instanceof CompletionException && wrapped != null ? wrapped : error;
                                LOGGER.error("Couldn't import {}", from, cause);
                                source.sendFailure(
                                        Component.translatable("customquesting.command.import.failed", message(cause)));
                            }
                        },
                        source.getServer());
        return 1;
    }

    private static Component success(FtbQuestsImporter.Result result) {
        return Component.translatable(
                "customquesting.command.import.success",
                result.chapters(),
                result.quests(),
                result.report().size());
    }

    private static String message(Throwable error) {
        return error.getMessage() == null ? error.toString() : error.getMessage();
    }

    private static void writeReport(Path file, FtbQuestsImporter.Result result) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, String.join("\n", result.report()) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
