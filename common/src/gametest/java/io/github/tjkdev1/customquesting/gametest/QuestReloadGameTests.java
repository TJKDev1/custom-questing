package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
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
        return List.of(
                new TestFunction(
                        BATCH,
                        "questreload.fullreloadloadsquestfiles",
                        emptyStructure,
                        400,
                        0L,
                        true,
                        helper -> fullReloadLoadsQuestFiles(helper, files)),
                new TestFunction(
                        BATCH,
                        "questreload.questreloadmatchesfullreload",
                        emptyStructure,
                        400,
                        0L,
                        true,
                        helper -> questReloadMatchesFullReload(helper, files)));
    }

    // Runs what /reload runs, without the pack discovery that ReloadCommand adds.
    private static void fullReloadLoadsQuestFiles(GameTestHelper helper, QuestFiles files) {
        MinecraftServer server = helper.getLevel().getServer();
        Path file = files.folder().resolve(DIRECTORY).resolve("loaded.json");
        write(file, "{\"loaded\":true}");
        CompletableFuture<Void> reload = reload(server);
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(reload))
                .thenExecute(() -> {
                    assertFile(files, "loaded", "{\"loaded\":true}");
                    delete(file);
                })
                .thenSucceed();
    }

    // Changes, adds and deletes a file in the pack folder, applies them with /customquesting reload, then checks that
    // a full reload of the same packs gives the same files.
    private static void questReloadMatchesFullReload(GameTestHelper helper, QuestFiles files) {
        MinecraftServer server = helper.getLevel().getServer();
        Path directory = files.folder().resolve(DIRECTORY);
        Path changed = directory.resolve("changed.json");
        Path added = directory.resolve("added.json");
        Path deleted = directory.resolve("deleted.json");
        delete(added);
        write(changed, "{\"version\":1}");
        write(deleted, "{}");
        State state = new State(reload(server));
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(state.reload))
                .thenExecute(() -> {
                    assertFile(files, "changed", "{\"version\":1}");
                    write(changed, "{\"version\":2}");
                    write(added, "{\"added\":true}");
                    delete(deleted);
                    server.getCommands()
                            .performPrefixedCommand(server.createCommandSourceStack(), "customquesting reload");
                    assertFile(files, "changed", "{\"version\":2}");
                    assertFile(files, "added", "{\"added\":true}");
                    if (files.files().containsKey(id("deleted"))) {
                        throw new GameTestAssertException("Expected the quest-only reload to drop deleted.json");
                    }
                    state.afterQuestReload = files.files();
                    state.reload = reload(server);
                })
                .thenWaitUntil(() -> waitFor(state.reload))
                .thenExecute(() -> {
                    helper.assertValueEqual(files.files(), state.afterQuestReload, "the files after a full reload");
                    delete(changed);
                    delete(added);
                })
                .thenSucceed();
    }

    // Steps of a GameTest sequence run one after another on the server thread.
    private static final class State {
        private CompletableFuture<Void> reload;
        private Map<ResourceLocation, String> afterQuestReload = Map.of();

        private State(CompletableFuture<Void> reload) {
            this.reload = reload;
        }
    }

    private static CompletableFuture<Void> reload(MinecraftServer server) {
        return server.reloadResources(server.getPackRepository().getSelectedIds());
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

    // The new modification time is a second after the old one, so the change shows even on file systems with coarse
    // timestamps.
    private static void write(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            FileTime before = Files.exists(file) ? Files.getLastModifiedTime(file) : null;
            Files.writeString(file, json);
            if (before != null) {
                Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 1000));
            }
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
