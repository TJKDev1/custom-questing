package io.github.tjkdev1.customquesting.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Quest;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class RewardKeyTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("examplepack", "start");

    @Test
    void aChoiceHasAKeyForItselfAndEachOfItsRewards() {
        Quest quest = Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false)
                .parse(
                        JsonOps.INSTANCE,
                        JsonParser.parseString("{\"title\": \"Q\", \"rewards\": ["
                                + "{\"id\": \"levels\", \"type\": \"customquesting:xp\", \"levels\": 5},"
                                + "{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": ["
                                + "{\"id\": \"a\", \"type\": \"customquesting:xp\", \"levels\": 1},"
                                + "{\"id\": \"b\", \"type\": \"customquesting:xp\", \"points\": 7}]}]}"))
                .getOrThrow();

        assertEquals(
                List.of(new RewardKey(QUEST, "levels")),
                RewardKey.of(QUEST, quest.rewards().get(0)));
        assertEquals(
                List.of(new RewardKey(QUEST, "pick"), new RewardKey(QUEST, "a"), new RewardKey(QUEST, "b")),
                RewardKey.of(QUEST, quest.rewards().get(1)));
    }
}
