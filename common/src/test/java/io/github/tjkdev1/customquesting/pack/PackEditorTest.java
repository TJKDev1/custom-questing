package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackEditorTest {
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
}
