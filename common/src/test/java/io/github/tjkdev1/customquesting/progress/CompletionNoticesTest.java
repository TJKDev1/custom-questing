package io.github.tjkdev1.customquesting.progress;

import static io.github.tjkdev1.customquesting.quest.TestBook.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TestBook;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class CompletionNoticesTest {
    private static final String XP =
            ", \"rewards\": [{\"id\": \"xp\", \"type\": \"customquesting:xp\", \"levels\": 1}]";
    private static final QuestIndex INDEX;

    // Reward types decode against the registries, which exist only once they're bootstrapped.
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestBook book = new TestBook(Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false));
        book.book("main", ", \"theme\": \"examplepack:dark\"");
        book.chapter("start", "");
        book.quest("start/manual", XP);
        book.quest("start/auto", ", \"claim\": \"auto\"" + XP);
        book.quest("start/empty", "");
        book.quest(
                "start/choice",
                ", \"claim\": \"auto\", \"rewards\": [{\"id\": \"pick\", \"type\": \"customquesting:choice\","
                        + " \"rewards\": [{\"id\": \"a\", \"type\": \"customquesting:xp\", \"levels\": 1},"
                        + " {\"id\": \"b\", \"type\": \"customquesting:xp\", \"points\": 7}]}]");
        INDEX = book.build();
    }

    @Test
    void manualRewardsAreReadyToClaim() {
        assertEquals(
                new QuestCompleted(id("start/manual"), Component.literal("start/manual"), true, id("dark")),
                CompletionNotices.notice(INDEX, id("start/manual")));
    }

    @Test
    void autoRewardsAndNoRewardsAreNotReady() {
        assertEquals(
                new QuestCompleted(id("start/auto"), Component.literal("start/auto"), false, id("dark")),
                CompletionNotices.notice(INDEX, id("start/auto")));
        assertEquals(
                new QuestCompleted(id("start/empty"), Component.literal("start/empty"), false, id("dark")),
                CompletionNotices.notice(INDEX, id("start/empty")));
    }

    @Test
    void autoChoiceIsReadyToClaim() {
        assertEquals(
                new QuestCompleted(id("start/choice"), Component.literal("start/choice"), true, id("dark")),
                CompletionNotices.notice(INDEX, id("start/choice")));
    }

    @Test
    void questMissingFromTheIndexHasNoNotice() {
        assertNull(CompletionNotices.notice(INDEX, id("start/gone")));
    }
}
