package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackWatcherTest {
    // Long enough for a polling WatchService, which some platforms fall back to.
    private static final long WAIT_SECONDS = 15;

    @TempDir
    Path config;

    // Stands in for the server thread: the test runs each task the watcher hands it.
    private final BlockingQueue<Runnable> serverThread = new LinkedBlockingQueue<>();
    private QuestLoader loader;
    private Path quests;
    private PackWatcher watcher;

    @BeforeEach
    void loadAChapterAndWatch() throws IOException {
        loader = new QuestLoader(config, new TypeRegistry<TaskType<?>>(), new TypeRegistry<RewardType<?>>());
        Path data = loader.folder().resolve("data/examplepack/customquesting");
        Files.createDirectories(data.resolve("chapter"));
        Files.writeString(data.resolve("chapter/start.json"), "{\"format\":1,\"title\":\"Start\"}");
        Files.writeString(data.resolve("chapter/later.json"), "{\"format\":1,\"title\":\"Later\"}");
        quests = Files.createDirectories(data.resolve("quest/start"));
        try (CloseableResourceManager resources = new MultiPackResourceManager(
                PackType.SERVER_DATA,
                List.of(new PathPackResources(
                        new PackLocationInfo(
                                "folder", Component.literal("folder"), PackSource.DEFAULT, Optional.empty()),
                        loader.folder())))) {
            loader.apply(loader.prepare(resources, InactiveProfiler.INSTANCE), resources, InactiveProfiler.INSTANCE);
        }
        watcher = PackWatcher.start(loader.folder(), serverThread::add, loader::reloadChanged)
                .orElseThrow();
    }

    @AfterEach
    void close() {
        watcher.close();
    }

    @Test
    void savingSeveralQuestFilesRunsOneReloadThatReachesTheIndex() throws Exception {
        Files.writeString(quests.resolve("iron.json"), "{\"title\":\"Iron\"}");
        Files.writeString(quests.resolve("gold.json"), "{\"title\":\"Gold\"}");

        Runnable reload = serverThread.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(reload);
        reload.run();
        assertEquals(List.of("Gold", "Iron"), titles());
        assertNull(serverThread.poll(PackWatcher.DELAY.toMillis() * 4, TimeUnit.MILLISECONDS));
    }

    @Test
    void aQuestFileInANewFolderReachesTheIndex() throws Exception {
        Path folder = Files.createDirectories(quests.resolveSibling("later"));
        Runnable created = serverThread.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(created);
        created.run();

        Files.writeString(folder.resolve("copper.json"), "{\"title\":\"Copper\"}");
        Runnable reload = serverThread.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(reload);
        reload.run();
        assertEquals(List.of("Copper"), titles());
    }

    @Test
    void aReloadHandedOverBeforeCloseDoesNothing() throws Exception {
        Files.writeString(quests.resolve("iron.json"), "{\"title\":\"Iron\"}");
        Runnable reload = serverThread.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(reload);

        watcher.close();
        reload.run();
        assertEquals(List.of(), titles());
    }

    private List<String> titles() {
        QuestIndex index = loader.index();
        List<String> titles = new ArrayList<>();
        for (int quest = 0; quest < index.size(); quest++) {
            titles.add(index.quest(quest).title().toComponent().getString());
        }
        return titles.stream().sorted().toList();
    }
}
