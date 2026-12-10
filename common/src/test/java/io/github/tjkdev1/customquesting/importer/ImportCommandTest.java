package io.github.tjkdev1.customquesting.importer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportCommandTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final HolderLookup.Provider REGISTRIES =
            HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup()));

    @TempDir
    private Path config;

    private void copyFixture() throws IOException, URISyntaxException {
        Path fixture =
                Path.of(ImportCommandTest.class.getResource("/ftbquests/quests").toURI());
        Path quests = config.resolve("ftbquests/quests");
        try (Stream<Path> files = Files.walk(fixture)) {
            for (Path file : files.toList()) {
                Path copy = quests.resolve(fixture.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(copy);
                } else {
                    Files.copy(file, copy);
                }
            }
        }
    }

    private static TranslatableContents contents(ImportCommand.Reply reply) {
        return (TranslatableContents) reply.message().getContents();
    }

    @Test
    void importWritesTheBookAndTheReportAndCountsThem() throws IOException, URISyntaxException {
        copyFixture();

        ImportCommand.Reply reply = ImportCommand.importFtbQuests(config, REGISTRIES);

        assertTrue(reply.imported());
        assertEquals("customquesting.command.import.success", contents(reply).getKey());
        assertArrayEquals(new Object[] {2, 5, 16}, contents(reply).getArgs());
        assertTrue(
                Files.exists(config.resolve("customquesting/pack/data/ftbquests/customquesting/chapter/mining.json")));
        List<String> report = Files.readAllLines(config.resolve("customquesting/import/ftbquests.txt"));
        assertEquals(16, report.size());
        assertEquals("data.snbt: field default_consume_items not converted", report.getFirst());
    }

    @Test
    void secondImportStopsInsteadOfOverwriting() throws IOException, URISyntaxException {
        copyFixture();
        ImportCommand.importFtbQuests(config, REGISTRIES);

        ImportCommand.Reply reply = ImportCommand.importFtbQuests(config, REGISTRIES);

        assertFalse(reply.imported());
        assertEquals("customquesting.command.import.exists", contents(reply).getKey());
    }

    @Test
    void missingBookIsReportedWithoutWritingAnything() {
        ImportCommand.Reply reply = ImportCommand.importFtbQuests(config, REGISTRIES);

        assertFalse(reply.imported());
        assertEquals(
                "customquesting.command.import.no_chapters", contents(reply).getKey());
        assertFalse(Files.exists(config.resolve("customquesting")));
    }

    @Test
    void brokenFileFailsWithAPointerToTheLog() throws IOException {
        Path chapters = Files.createDirectories(config.resolve("ftbquests/quests/chapters"));
        Files.writeString(chapters.resolve("broken.snbt"), "{\n\tid \"1\"\n}\n");

        ImportCommand.Reply reply = ImportCommand.importFtbQuests(config, REGISTRIES);

        assertFalse(reply.imported());
        assertEquals("customquesting.command.import.failed", contents(reply).getKey());
    }
}
