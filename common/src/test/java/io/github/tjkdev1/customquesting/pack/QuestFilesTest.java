package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, "customquesting/" + path);
    }
}
