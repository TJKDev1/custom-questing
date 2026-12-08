package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.collect.ImmutableSet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.resources.IoSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuestPackSourceTest {
    @TempDir
    Path config;

    @Test
    void addsOneRequiredPackAndCreatesTheFolder() {
        List<Pack> packs = load();
        assertEquals(1, packs.size());
        Pack pack = packs.getFirst();
        assertEquals(QuestPackSource.PACK_ID, pack.getId());
        assertTrue(pack.isRequired());
        assertTrue(pack.getCompatibility().isCompatible());
        assertTrue(Files.isDirectory(config.resolve("customquesting/pack")));
    }

    @Test
    void appendsTheQuestPackAfterTheExistingSources() {
        RepositorySource vanilla = packs -> {};
        List<RepositorySource> sources = List.copyOf(QuestPackSource.appendTo(ImmutableSet.of(vanilla), config));
        assertEquals(2, sources.size());
        assertEquals(vanilla, sources.get(0));
        assertInstanceOf(QuestPackSource.class, sources.get(1));
    }

    @Test
    void appendedSetAcceptsLaterSources() {
        Set<RepositorySource> sources = QuestPackSource.appendTo(ImmutableSet.of(), config);
        assertTrue(sources.add(packs -> {}));
    }

    @Test
    void servesDataAndAssetsFromTheFolder() throws IOException {
        Path folder = config.resolve("customquesting/pack");
        write(folder.resolve("data/examplepack/customquesting/quest/start/iron.json"), "{\"title\":\"Iron\"}");
        write(folder.resolve("assets/examplepack/lang/en_us.json"), "{\"examplepack.iron\":\"Iron\"}");
        try (PackResources resources = load().getFirst().open()) {
            assertEquals(
                    "{\"title\":\"Iron\"}",
                    read(resources.getResource(
                            PackType.SERVER_DATA,
                            ResourceLocation.fromNamespaceAndPath(
                                    "examplepack", "customquesting/quest/start/iron.json"))));
            assertEquals(
                    "{\"examplepack.iron\":\"Iron\"}",
                    read(resources.getResource(
                            PackType.CLIENT_RESOURCES,
                            ResourceLocation.fromNamespaceAndPath("examplepack", "lang/en_us.json"))));
        }
    }

    @Test
    void addsNoPackWhenTheFolderCantBeCreated() throws IOException {
        Files.writeString(config.resolve("customquesting"), "a file where the folder should be");
        assertEquals(List.of(), load());
    }

    private List<Pack> load() {
        List<Pack> packs = new ArrayList<>();
        new QuestPackSource(config).loadPacks(packs::add);
        return packs;
    }

    private static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static String read(IoSupplier<InputStream> resource) throws IOException {
        assertNotNull(resource);
        try (InputStream stream = resource.get()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
