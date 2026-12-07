package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure and QuestFiles.
public final class QuestReloadGameTests {
    // Full reloads reload every online player's advancements, so these tests run in a batch of their own.
    private static final String BATCH = "customquesting_questreload";
    private static final String DIRECTORY = "data/" + CustomQuesting.MOD_ID + "/customquesting/gametest";

    private QuestReloadGameTests() {}

    public static List<TestFunction> create(String emptyStructure, QuestFiles files) {
        return List.of(new TestFunction(
                BATCH,
                "questreload.fullreloadloadsquestfiles",
                emptyStructure,
                400,
                0L,
                true,
                helper -> fullReloadLoadsQuestFiles(helper, files)));
    }

    // Runs what /reload runs, without the pack discovery that ReloadCommand adds.
    private static void fullReloadLoadsQuestFiles(GameTestHelper helper, QuestFiles files) {
        MinecraftServer server = helper.getLevel().getServer();
        Path file = files.folder().resolve(DIRECTORY).resolve("loaded.json");
        write(file, "{\"loaded\":true}");
        CompletableFuture<Void> reload =
                server.reloadResources(server.getPackRepository().getSelectedIds());
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(reload))
                .thenExecute(() -> {
                    assertFile(files, "loaded", "{\"loaded\":true}");
                    delete(file);
                })
                .thenSucceed();
    }

    private static void waitFor(CompletableFuture<Void> reload) {
        if (!reload.isDone()) {
            throw new GameTestAssertException("Waiting for the reload");
        }
        reload.join();
    }

    private static void assertFile(QuestFiles files, String name, String json) {
        String actual = files.files().get(id(name));
        if (!json.equals(actual)) {
            throw new GameTestAssertException("Expected " + name + ".json to be " + json + ", but it was " + actual);
        }
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(
                CustomQuesting.MOD_ID, "customquesting/gametest/" + name + ".json");
    }

    private static void write(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
