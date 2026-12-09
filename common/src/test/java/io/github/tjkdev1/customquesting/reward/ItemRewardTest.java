package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.Test;

class ItemRewardTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static DataResult<ItemReward> decode(String json) {
        return ItemReward.TYPE.codec().codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static JsonElement encode(ItemReward reward) {
        return ItemReward.TYPE
                .codec()
                .codec()
                .encodeStart(JsonOps.INSTANCE, reward)
                .getOrThrow();
    }

    @Test
    void countDefaultsToOneAndComponentsToNone() {
        ItemReward reward = decode("{\"item\": {\"id\": \"minecraft:torch\"}}").getOrThrow();

        assertEquals(Items.TORCH, reward.item().id().value());
        assertEquals(DataComponentPatch.EMPTY, reward.item().components());
        assertEquals(1, reward.count());
        assertEquals(JsonParser.parseString("{\"item\": {\"id\": \"minecraft:torch\"}}"), encode(reward));
    }

    @Test
    void readsComponentsAndCount() {
        String json = "{\"item\": {\"id\": \"minecraft:diamond\", \"components\": {\"minecraft:rarity\": \"epic\"}},"
                + " \"count\": 70}";
        ItemReward reward = decode(json).getOrThrow();

        assertEquals(
                DataComponentPatch.builder()
                        .set(DataComponents.RARITY, Rarity.EPIC)
                        .build(),
                reward.item().components());
        assertEquals(70, reward.count());
        assertEquals(JsonParser.parseString(json), encode(reward));
    }

    @Test
    void rejectsAMissingItemAirAndAZeroCount() {
        assertTrue(decode("{\"count\": 2}").isError());
        assertTrue(decode("{\"item\": {\"id\": \"minecraft:air\"}}").isError());
        assertTrue(decode("{\"item\": {\"id\": \"minecraft:torch\"}, \"count\": 0}")
                .isError());
    }
}
