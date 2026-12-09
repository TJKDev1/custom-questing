package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

class CommandRewardTest {
    private static DataResult<CommandReward> decode(String json) {
        return CommandReward.TYPE.codec().codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    @Test
    void readsTheCommand() {
        assertEquals(
                new CommandReward("give @s minecraft:torch 32"),
                decode("{\"command\": \"give @s minecraft:torch 32\"}").getOrThrow());
    }

    @Test
    void rejectsAnEmptyCommand() {
        assertTrue(decode("{\"command\": \"\"}").isError());
    }
}
