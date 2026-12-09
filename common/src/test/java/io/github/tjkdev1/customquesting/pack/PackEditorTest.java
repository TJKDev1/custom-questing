package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.network.FileEdit;
import io.github.tjkdev1.customquesting.network.FileEditResult;
import io.github.tjkdev1.customquesting.network.FileEditResult.Outcome;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackEditorTest {
    private static final ResourceLocation FILE =
            ResourceLocation.fromNamespaceAndPath("examplepack", "customquesting/quest/new.json");

    @TempDir
    Path root;

    @Test
    void hashIsLowercaseHexSha256() {
        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                PackEditor.hash("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void eachPlayerGetsMaxEditsBeforeTheRateLimit() {
        PackEditor editor = new PackEditor(
                new QuestLoader(root, new TypeRegistry<>(), new TypeRegistry<>()), (player, result) -> {});
        UUID first = UUID.randomUUID();
        for (int edit = 0; edit < PackEditor.MAX_EDITS; edit++) {
            assertFalse(editor.isRateLimited(first), "edit " + edit);
        }
        assertTrue(editor.isRateLimited(first));
        assertFalse(editor.isRateLimited(UUID.randomUUID()));
    }

    @Test
    void writeCreatesANewFileAndLogsIt() throws IOException {
        Path file = root.resolve("pack/quest/new.json");
        UUID player = UUID.randomUUID();
        FileEditResult result = write(file, "", "{}\n", player);
        assertEquals(Outcome.ACCEPTED, result.outcome());
        assertEquals("{}\n", Files.readString(file));
        assertTrue(Files.readString(log()).endsWith(" editor " + player + " " + FILE + "\n"));
    }

    @Test
    void writeReplacesAFileWhoseHashMatches() throws IOException {
        Path file = existing("old\n");
        FileEditResult result =
                write(file, PackEditor.hash("old\n".getBytes(StandardCharsets.UTF_8)), "new\n", UUID.randomUUID());
        assertEquals(Outcome.ACCEPTED, result.outcome());
        assertEquals("new\n", Files.readString(file));
    }

    @Test
    void writeRejectsAStaleEditWithTheFileOnDisk() throws IOException {
        Path file = existing("current\n");
        FileEditResult result = write(file, "", "new\n", UUID.randomUUID());
        assertEquals(Outcome.STALE, result.outcome());
        assertEquals("current\n", result.current());
        assertEquals("current\n", Files.readString(file));
        assertFalse(Files.exists(log()));
    }

    @Test
    void writeRejectsAnEditToAFileOverTheLimitOnDisk() throws IOException {
        String large = "x".repeat(FileEdit.MAX_BYTES + 1);
        Path file = existing(large);
        FileEditResult result =
                write(file, PackEditor.hash(large.getBytes(StandardCharsets.UTF_8)), "new\n", UUID.randomUUID());
        assertEquals(Outcome.TOO_LARGE, result.outcome());
        assertEquals(large, Files.readString(file));
    }

    @Test
    void writeReportsAFileItCantWrite() throws IOException {
        Path folder = existing("x").resolveSibling("folder.json");
        Files.createDirectories(folder.resolve("inside"));
        assertEquals(
                Outcome.WRITE_FAILED,
                write(folder, "", "new\n", UUID.randomUUID()).outcome());
    }

    private FileEditResult write(Path file, String baseHash, String text, UUID player) {
        return PackEditor.write(log(), "editor", player, new FileEdit(FILE, baseHash, "ignored"), file, text);
    }

    private Path existing(String content) throws IOException {
        Path file = root.resolve("pack/quest/existing.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    private Path log() {
        return root.resolve("logs/customquesting-edits.log");
    }
}
