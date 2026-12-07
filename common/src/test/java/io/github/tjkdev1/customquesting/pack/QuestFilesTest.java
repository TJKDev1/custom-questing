package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestFilesTest {
    @TempDir
    Path root;

    // The quest folder sits between a lower pack, such as a mod jar, and a higher data pack, as on a server.
    private Path lower;
    private Path folder;
    private Path higher;
    private QuestFiles files;

    @BeforeEach
    void createPacks() {
        lower = root.resolve("lower");
        higher = root.resolve("higher");
        files = new QuestFiles(root.resolve("config"));
        folder = files.folder();
    }

    @Test
    void loadReadsJsonFilesUnderCustomquestingOnly() throws IOException {
        write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"Iron\"}");
        write(folder, "examplepack/customquesting/notes.txt", "not json");
        write(folder, "examplepack/recipe/iron.json", "{}");
        write(lower, "othermod/customquesting/chapter/start.json", "{\"order\":1}");
        load(files);
        assertEquals(
                Map.of(
                        id("examplepack", "quest/start/iron.json"), "{\"title\":\"Iron\"}",
                        id("othermod", "chapter/start.json"), "{\"order\":1}"),
                files.files());
    }

    @Test
    void loadKeepsTheTopmostCopyOfEachFile() throws IOException {
        write(lower, "examplepack/customquesting/quest/shipped.json", "{\"from\":\"lower\"}");
        write(folder, "examplepack/customquesting/quest/shipped.json", "{\"from\":\"folder\"}");
        write(folder, "examplepack/customquesting/quest/overridden.json", "{\"from\":\"folder\"}");
        write(higher, "examplepack/customquesting/quest/overridden.json", "{\"from\":\"higher\"}");
        load(files);
        assertEquals(
                Map.of(
                        id("examplepack", "quest/shipped.json"), "{\"from\":\"folder\"}",
                        id("examplepack", "quest/overridden.json"), "{\"from\":\"higher\"}"),
                files.files());
    }

    @Test
    void reloadAppliesChangedAddedAndDeletedFilesAsAFullLoadWould() throws IOException {
        Path changed = write(folder, "examplepack/customquesting/quest/changed.json", "{\"version\":1}");
        Path deleted = write(folder, "examplepack/customquesting/quest/deleted.json", "{}");
        write(folder, "examplepack/customquesting/quest/unchanged.json", "{}");
        load(files);

        modify(changed, "{\"version\":2}");
        write(folder, "examplepack/customquesting/quest/added.json", "{\"added\":true}");
        Files.delete(deleted);
        try (CloseableResourceManager resources = resources()) {
            assertEquals(3, files.reloadChanged(resources));
        }

        assertEquals(
                Map.of(
                        id("examplepack", "quest/changed.json"), "{\"version\":2}",
                        id("examplepack", "quest/added.json"), "{\"added\":true}",
                        id("examplepack", "quest/unchanged.json"), "{}"),
                files.files());
        QuestFiles fresh = new QuestFiles(root.resolve("config"));
        load(fresh);
        assertEquals(fresh.files(), files.files());
    }

    @Test
    void reloadKeepsHigherPacksOnTopAndFallsBackToLowerPacks() throws IOException {
        write(higher, "examplepack/customquesting/quest/overridden.json", "{\"from\":\"higher\"}");
        Path overridden = write(folder, "examplepack/customquesting/quest/overridden.json", "{\"from\":\"folder\"}");
        write(lower, "examplepack/customquesting/quest/shipped.json", "{\"from\":\"lower\"}");
        Path shipped = write(folder, "examplepack/customquesting/quest/shipped.json", "{\"from\":\"folder\"}");
        load(files);
        assertEquals("{\"from\":\"folder\"}", files.files().get(id("examplepack", "quest/shipped.json")));

        modify(overridden, "{\"from\":\"folder, changed\"}");
        Files.delete(shipped);
        try (CloseableResourceManager resources = resources()) {
            assertEquals(2, files.reloadChanged(resources));
        }

        assertEquals(
                Map.of(
                        id("examplepack", "quest/overridden.json"), "{\"from\":\"higher\"}",
                        id("examplepack", "quest/shipped.json"), "{\"from\":\"lower\"}"),
                files.files());
    }

    @Test
    void reloadFindsAFileRewrittenWithTheSameTimeAndSize() throws IOException {
        Path file = write(folder, "examplepack/customquesting/quest/iron.json", "{\"version\":1}");
        load(files);

        FileTime time = Files.getLastModifiedTime(file);
        Files.writeString(file, "{\"version\":2}");
        Files.setLastModifiedTime(file, time);
        try (CloseableResourceManager resources = resources()) {
            assertEquals(1, files.reloadChanged(resources));
        }
        assertEquals(Map.of(id("examplepack", "quest/iron.json"), "{\"version\":2}"), files.files());
    }

    @Test
    void reloadFindsAnOlderFileRewrittenWithTheSameTime() throws IOException {
        Path file = write(folder, "examplepack/customquesting/quest/iron.json", "{\"version\":1}");
        FileTime hourAgo = FileTime.from(Instant.now().minus(Duration.ofHours(1)));
        Files.setLastModifiedTime(file, hourAgo);
        load(files);

        Files.writeString(file, "{\"version\":10}");
        Files.setLastModifiedTime(file, hourAgo);
        try (CloseableResourceManager resources = resources()) {
            assertEquals(1, files.reloadChanged(resources));
        }
        assertEquals(Map.of(id("examplepack", "quest/iron.json"), "{\"version\":10}"), files.files());
    }

    @Test
    void reloadAppliesAHigherPacksFilterAsAFullLoadWould() throws IOException {
        Files.createDirectories(higher);
        Files.writeString(
                higher.resolve("pack.mcmeta"),
                "{\"filter\":{\"block\":[{\"namespace\":\"examplepack\",\"path\":\"customquesting/quest/hidden.*\"}]}}");
        write(lower, "examplepack/customquesting/quest/hidden.json", "{\"from\":\"lower\"}");
        Path hidden = write(folder, "examplepack/customquesting/quest/hidden.json", "{\"from\":\"folder\"}");
        Path shown = write(folder, "examplepack/customquesting/quest/shown.json", "{\"version\":1}");
        load(files);
        assertEquals(Map.of(id("examplepack", "quest/shown.json"), "{\"version\":1}"), files.files());

        modify(hidden, "{\"from\":\"folder, changed\"}");
        modify(shown, "{\"version\":2}");
        try (CloseableResourceManager resources = resources()) {
            assertEquals(2, files.reloadChanged(resources));
        }

        assertEquals(Map.of(id("examplepack", "quest/shown.json"), "{\"version\":2}"), files.files());
        QuestFiles fresh = new QuestFiles(root.resolve("config"));
        load(fresh);
        assertEquals(fresh.files(), files.files());
    }

    @Test
    void reloadSkipsFilesWhosePathIsNotAResourceLocation() throws IOException {
        load(files);
        write(folder, "examplepack/customquesting/quest/Iron.json", "{}");
        try (CloseableResourceManager resources = resources()) {
            assertEquals(1, files.reloadChanged(resources));
        }
        assertEquals(Map.of(), files.files());
    }

    @Test
    void reloadWithoutChangesReadsNothing() throws IOException {
        write(folder, "examplepack/customquesting/quest/iron.json", "{}");
        load(files);
        try (CloseableResourceManager resources = resources()) {
            assertEquals(0, files.reloadChanged(resources));
        }
        assertEquals(Map.of(id("examplepack", "quest/iron.json"), "{}"), files.files());
    }

    @Test
    void reloadWithoutAFolderReadsNothing() {
        try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of())) {
            assertEquals(0, files.reloadChanged(resources));
        }
    }

    private void load(QuestFiles questFiles) {
        try (CloseableResourceManager resources = resources()) {
            questFiles.apply(
                    questFiles.prepare(resources, InactiveProfiler.INSTANCE), resources, InactiveProfiler.INSTANCE);
        }
    }

    private CloseableResourceManager resources() {
        return new MultiPackResourceManager(
                PackType.SERVER_DATA, List.of(pack("lower", lower), pack("folder", folder), pack("higher", higher)));
    }

    private static PathPackResources pack(String id, Path directory) {
        return new PathPackResources(
                new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty()), directory);
    }

    private static Path write(Path pack, String path, String content) throws IOException {
        Path file = pack.resolve("data").resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    // Moves the modification time forward, so the change shows even on file systems with coarse timestamps.
    private static void modify(Path file, String content) throws IOException {
        FileTime before = Files.getLastModifiedTime(file);
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 10_000));
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, "customquesting/" + path);
    }
}
