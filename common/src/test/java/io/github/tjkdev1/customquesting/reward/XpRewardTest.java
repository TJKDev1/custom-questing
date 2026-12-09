package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

class XpRewardTest {
    private static DataResult<XpReward> decode(String json) {
        return XpReward.TYPE.codec().codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static JsonElement encode(XpReward reward) {
        return XpReward.TYPE
                .codec()
                .codec()
                .encodeStart(JsonOps.INSTANCE, reward)
                .getOrThrow();
    }

    @Test
    void readsLevelsOrPoints() {
        assertEquals(new XpReward(5, true), decode("{\"levels\": 5}").getOrThrow());
        assertEquals(new XpReward(30, false), decode("{\"points\": 30}").getOrThrow());
    }

    @Test
    void rejectsBothOrNeither() {
        assertTrue(decode("{\"levels\": 5, \"points\": 30}").isError());
        assertTrue(decode("{}").isError());
        assertTrue(decode("{\"levels\": 0}").isError());
    }

    @Test
    void bothOrNeitherNamesTheChoice() {
        assertEquals(
                "levels: set either levels or points",
                decode("{\"levels\": 5, \"points\": 30}").error().orElseThrow().message());
    }

    @Test
    void writesTheFieldItRead() {
        assertEquals(JsonParser.parseString("{\"levels\": 5}"), encode(new XpReward(5, true)));
        assertEquals(JsonParser.parseString("{\"points\": 30}"), encode(new XpReward(30, false)));
    }
}
