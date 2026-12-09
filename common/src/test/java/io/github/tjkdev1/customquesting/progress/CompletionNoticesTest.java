package io.github.tjkdev1.customquesting.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class CompletionNoticesTest {
    private static final String XP =
            ", \"rewards\": [{\"id\": \"xp\", \"type\": \"customquesting:xp\", \"levels\": 1}]";

    private static final QuestIndex INDEX;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    // Reward types decode against the registries, which exist only once they're bootstrapped.
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Codec<Quest> quest = Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false);
        INDEX = new QuestIndex(
                Map.of(id("book"), decode(Book.CODEC, "{\"format\": 1, \"theme\": \"examplepack:dark\"}")),
                Map.of(id("start"), decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Start\"}")),
                Map.of(
                        id("start/manual"), decode(quest, "{\"title\": \"Manual\"" + XP + "}"),
                        id("start/auto"), decode(quest, "{\"title\": \"Auto\", \"claim\": \"auto\"" + XP + "}"),
                        id("start/empty"), decode(quest, "{\"title\": {\"translate\": \"examplepack.empty\"}}")),
                List.of());
    }

    @Test
    void manualRewardsAreReadyToClaim() {
        assertEquals(
                new QuestCompleted(id("start/manual"), Component.literal("Manual"), true, id("dark")),
                CompletionNotices.notice(INDEX, id("start/manual")));
    }

    @Test
    void autoRewardsAndNoRewardsAreNotReady() {
        assertEquals(
                new QuestCompleted(id("start/auto"), Component.literal("Auto"), false, id("dark")),
                CompletionNotices.notice(INDEX, id("start/auto")));
        assertEquals(
                new QuestCompleted(
                        id("start/empty"),
                        Component.translatableWithFallback("examplepack.empty", null),
                        false,
                        id("dark")),
                CompletionNotices.notice(INDEX, id("start/empty")));
    }

    @Test
    void questMissingFromTheIndexHasNoNotice() {
        assertNull(CompletionNotices.notice(INDEX, id("start/gone")));
    }
}
