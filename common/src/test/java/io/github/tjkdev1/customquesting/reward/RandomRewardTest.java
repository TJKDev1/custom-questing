package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.quest.DecodeError;
import java.util.List;
import org.junit.jupiter.api.Test;

class RandomRewardTest {
    private static final String LEVELS = "{\"id\": \"levels\", \"type\": \"customquesting:xp\", \"levels\": 5}";
    private static final String POINTS = "{\"id\": \"points\", \"type\": \"customquesting:xp\", \"points\": 7}";

    private static String random(String rewards) {
        return "{\"id\": \"roll\", \"type\": \"customquesting:random\", \"rewards\": [" + rewards + "]}";
    }

    @Test
    void weightDefaultsToOne() {
        RandomReward random = (RandomReward) ChoiceRewardTest.decode(
                        random("{\"weight\": 3, \"reward\": " + LEVELS + "}, {\"reward\": " + POINTS + "}"))
                .getOrThrow()
                .rewards()
                .getFirst()
                .value();

        assertEquals(
                List.of(3, 1),
                random.rewards().stream().map(RandomReward.Weighted::weight).toList());
    }

    @Test
    void oneRewardIsAnError() {
        assertEquals(
                "/rewards/0/rewards",
                ChoiceRewardTest.error(random("{\"reward\": " + LEVELS + "}")).path());
    }

    @Test
    void weightsAddingUpPastTheIntLimitAreAnError() {
        assertEquals(
                new DecodeError(
                        "/rewards/0/rewards",
                        DecodeError.Reason.INVALID_VALUE,
                        "The weights add up to more than 2147483647"),
                ChoiceRewardTest.error(random("{\"weight\": 2147483647, \"reward\": " + LEVELS
                        + "}, {\"weight\": 1, \"reward\": " + POINTS + "}")));
    }

    @Test
    void idInsideARandomRewardUsedByAnotherRewardIsAnError() {
        assertEquals(
                new DecodeError("/rewards/1/rewards/1/reward/id", DecodeError.Reason.DUPLICATE_ID, "levels"),
                ChoiceRewardTest.error(
                        LEVELS + ", " + random("{\"reward\": " + POINTS + "}, {\"reward\": " + LEVELS + "}")));
    }

    @Test
    void choiceInsideARandomRewardIsAnError() {
        String choice = "{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": [" + LEVELS + ", "
                + POINTS + "]}";

        assertEquals(
                "/rewards/0/rewards/1/reward/type",
                ChoiceRewardTest.error(random("{\"reward\": " + LEVELS + "}, {\"reward\": " + choice + "}"))
                        .path());
    }

    @Test
    void randomInsideAChoiceDecodes() {
        String roll = random("{\"reward\": " + LEVELS + "}, {\"reward\": " + POINTS + "}");

        ChoiceRewardTest.decode("{\"id\": \"pick\", \"type\": \"customquesting:choice\", \"rewards\": [" + roll
                        + ", {\"id\": \"more\", \"type\": \"customquesting:xp\", \"levels\": 1}]}")
                .getOrThrow();
    }
}
