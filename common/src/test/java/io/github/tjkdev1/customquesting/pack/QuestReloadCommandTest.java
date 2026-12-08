package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class QuestReloadCommandTest {
    @Test
    void messageUsesTheSingularKeyForOneChapterOnly() {
        assertEquals("customquesting.command.reload.success", key(0));
        assertEquals("customquesting.command.reload.success.one", key(1));
        assertEquals("customquesting.command.reload.success", key(2));
    }

    private static String key(int changed) {
        return ((TranslatableContents)
                        QuestReloadCommand.message(changed, "0.1").getContents())
                .getKey();
    }
}
