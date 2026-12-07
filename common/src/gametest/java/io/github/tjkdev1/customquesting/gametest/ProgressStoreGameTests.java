package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure.
public final class ProgressStoreGameTests {
    // The first test saves the overworld's data, so these run in a batch of their own.
    private static final String BATCH = "customquesting_progress";
    private static final ResourceLocation QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/progress");
    private static final ResourceLocation APPLE = ResourceLocation.withDefaultNamespace("apple");
    private static final RewardKey REWARD = new RewardKey(QUEST, "reward");

    private ProgressStoreGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                new TestFunction(
                        BATCH,
                        "progress.progresssurvivessaveandreload",
                        emptyStructure,
                        200,
                        0L,
                        true,
                        ProgressStoreGameTests::progressSurvivesSaveAndReload),
                new TestFunction(
                        BATCH,
                        "progress.unreadablefileiskept",
                        emptyStructure,
                        200,
                        0L,
                        true,
                        ProgressStoreGameTests::unreadableFileIsKept));
    }

    // Saves through the overworld's DimensionDataStorage and reads the file back through a new one on the same folder,
    // as loading the world does. The second save backs up the first.
    private static void progressSurvivesSaveAndReload(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path file = ProgressStore.file(server);
        UUID team = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        ProgressStore store = ProgressStore.get(server);
        store.team(team).add(QUEST, "count", 5_000_000_000L);
        store.team(team).addDistinct(QUEST, "distinct", APPLE);
        store.claims(player).claim(REWARD);
        State state = new State(save(server));
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(state.saved))
                .thenExecute(() -> {
                    ProgressStore read = read(server, file);
                    helper.assertValueEqual(read.team(team).count(QUEST, "count"), 5_000_000_000L, "the saved count");
                    helper.assertFalse(read.team(team).addDistinct(QUEST, "distinct", APPLE), "Expected the saved key");
                    helper.assertTrue(read.claims(player).isClaimed(REWARD), "Expected the saved claim");
                    state.firstSave = readBytes(file);
                    store.team(team).complete(QUEST);
                    state.saved = save(server);
                })
                .thenWaitUntil(() -> waitFor(state.saved))
                .thenExecute(() -> {
                    helper.assertTrue(read(server, file).team(team).isComplete(QUEST), "Expected the quest complete");
                    helper.assertTrue(
                            Arrays.equals(readBytes(backup(file)), state.firstSave),
                            "Expected " + backup(file).getFileName() + " to hold the first save");
                })
                .thenSucceed();
    }

    // A file that fails to load, because it's broken or from a newer version, must survive a save untouched, and so
    // must its backup.
    private static void unreadableFileIsKept(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path folder = server.getWorldPath(LevelResource.ROOT).resolve(CustomQuesting.MOD_ID + "_gametest/unreadable");
        Path file = folder.resolve(ProgressStore.NAME + ".dat");
        CompoundTag newer = new CompoundTag();
        newer.putInt("format", Integer.MAX_VALUE);
        CompoundTag newerFile = NbtUtils.addCurrentDataVersion(new CompoundTag());
        newerFile.put("data", newer);
        for (byte[] contents : List.of("not NBT".getBytes(StandardCharsets.UTF_8), compressed(newerFile))) {
            byte[] backupContents = "backup".getBytes(StandardCharsets.UTF_8);
            write(file, contents);
            write(backup(file), backupContents);
            DimensionDataStorage storage =
                    new DimensionDataStorage(folder.toFile(), server.getFixerUpper(), server.registryAccess());
            try {
                ProgressStore.get(storage, file);
                throw new GameTestAssertException("Expected " + file + " to be refused");
            } catch (IllegalStateException expected) {
                storage.save();
            }
            helper.assertTrue(Arrays.equals(readBytes(file), contents), "Expected " + file + " unchanged");
            helper.assertTrue(
                    Arrays.equals(readBytes(backup(file)), backupContents), "Expected " + backup(file) + " unchanged");
        }
        helper.succeed();
    }

    // Steps of a GameTest sequence run one after another on the server thread.
    private static final class State {
        private CompletableFuture<Void> saved;
        private byte[] firstSave = new byte[0];

        private State(CompletableFuture<Void> saved) {
            this.saved = saved;
        }
    }

    private static CompletableFuture<Void> save(MinecraftServer server) {
        server.overworld().getDataStorage().save();
        CompletableFuture<Void> written = new CompletableFuture<>();
        Platform.CURRENT.runAfterSavedDataWrites(() -> written.complete(null));
        return written;
    }

    private static void waitFor(CompletableFuture<Void> saved) {
        if (!saved.isDone()) {
            throw new GameTestAssertException("Waiting for the save");
        }
    }

    private static ProgressStore read(MinecraftServer server, Path file) {
        return ProgressStore.get(
                new DimensionDataStorage(
                        file.resolveSibling("").toFile(), server.getFixerUpper(), server.registryAccess()),
                file);
    }

    private static Path backup(Path file) {
        return file.resolveSibling(ProgressStore.NAME + ".dat.bak");
    }

    private static byte[] compressed(CompoundTag tag) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(tag, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Path file, byte[] contents) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, contents);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
