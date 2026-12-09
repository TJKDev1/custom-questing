package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class ChoiceRewardTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final Codec<Quest> CODEC =
            Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false);
    private static final String LEVELS = "{\"id\": \"levels\", \"type\": \"customquesting:xp\", \"levels\": 5}";
    private static final String POINTS = "{\"id\": \"points\", \"type\": \"customquesting:xp\", \"points\": 7}";
    private static final String TORCHES =
            "{\"id\": \"torches\", \"type\": \"customquesting:item\", \"item\": {\"id\": \"minecraft:torch\"}}";

    static DataResult<Quest> decode(String reward) {
        return CODEC.parse(
                JsonOps.INSTANCE, JsonParser.parseString("{\"title\": \"Q\", \"rewards\": [" + reward + "]}"));
    }

    static DecodeError error(String reward) {
        return DecodeError.of(decode(reward).error().orElseThrow());
    }

    private static ChoiceReward choice(int picks) {
        return (ChoiceReward) decode("{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"picks\": " + picks
                        + ", \"rewards\": [" + LEVELS + ", " + POINTS + ", " + TORCHES + "]}")
                .getOrThrow()
                .rewards()
                .getFirst()
                .value();
    }

    @Test
    void picksDefaultsToOne() {
        ChoiceReward choice =
                (ChoiceReward) decode("{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": [" + LEVELS
                                + ", " + POINTS + "]}")
                        .getOrThrow()
                        .rewards()
                        .getFirst()
                        .value();

        assertEquals(1, choice.picks());
        assertEquals(
                List.of("levels", "points"),
                choice.rewards().stream().map(entry -> entry.id()).toList());
    }

    @Test
    void picksAboveTheNumberOfRewardsIsAnError() {
        assertEquals(
                new DecodeError("/rewards/0/picks", DecodeError.Reason.INVALID_VALUE, "3 is more than the 2 rewards"),
                error("{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"picks\": 3, \"rewards\": [" + LEVELS
                        + ", " + POINTS + "]}"));
    }

    @Test
    void oneRewardIsAnError() {
        assertEquals(
                "/rewards/0/rewards",
                error("{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": [" + LEVELS + "]}")
                        .path());
    }

    @Test
    void choiceInsideAChoiceIsAnError() {
        String inner = "{\"id\": \"inner\", \"type\": \"customquesting:choice\", \"rewards\": [" + LEVELS + ", "
                + POINTS + "]}";

        assertEquals(
                new DecodeError(
                        "/rewards/0/rewards/1/type",
                        DecodeError.Reason.INVALID_VALUE,
                        "A customquesting:choice reward can't be inside another reward"),
                error("{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": [" + TORCHES + ", " + inner
                        + "]}"));
    }

    @Test
    void idInsideAChoiceUsedByAnotherRewardIsAnError() {
        assertEquals(
                new DecodeError("/rewards/1/rewards/1/id", DecodeError.Reason.DUPLICATE_ID, "levels"),
                error(LEVELS + ", {\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": [" + POINTS
                        + ", " + LEVELS + "]}"));
    }

    @Test
    void acceptsExactlyPicksDistinctIndicesInRange() {
        ChoiceReward choice = choice(2);

        assertTrue(choice.accepts(List.of(0, 2)));
        assertTrue(choice.accepts(List.of(2, 1)));
        assertFalse(choice.accepts(List.of(0)), "too few");
        assertFalse(choice.accepts(List.of(0, 1, 2)), "too many");
        assertFalse(choice.accepts(List.of(1, 1)), "the same index twice");
        assertFalse(choice.accepts(List.of(0, 3)), "past the last reward");
        assertFalse(choice.accepts(List.of(-1, 0)), "negative");
    }
}
