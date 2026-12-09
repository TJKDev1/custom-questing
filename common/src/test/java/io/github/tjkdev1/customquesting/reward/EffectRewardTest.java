package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffects;
import org.junit.jupiter.api.Test;

class EffectRewardTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static DataResult<EffectReward> decode(String json) {
        return EffectReward.TYPE.codec().codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    @Test
    void readsEveryFieldAndDefaultsTheAmplifierToZero() {
        assertEquals(
                new EffectReward(MobEffects.FIRE_RESISTANCE, -1, 255),
                decode("{\"effect\": \"minecraft:fire_resistance\", \"duration\": -1, \"amplifier\": 255}")
                        .getOrThrow());
        assertEquals(
                new EffectReward(MobEffects.DIG_SPEED, 1, 0),
                decode("{\"effect\": \"minecraft:haste\", \"duration\": 1}").getOrThrow());
    }

    @Test
    void acceptsAnExplicitAmplifierOfZero() {
        assertEquals(
                new EffectReward(MobEffects.DIG_SPEED, 20, 0),
                decode("{\"effect\": \"minecraft:haste\", \"duration\": 20, \"amplifier\": 0}")
                        .getOrThrow());
    }

    @Test
    void errorsNameTheAllowedValues() {
        assertTrue(decode("{\"effect\": \"minecraft:haste\", \"duration\": 0}")
                .error()
                .orElseThrow()
                .message()
                .contains("Value must be -1 or positive: 0"));
        assertTrue(decode("{\"effect\": \"minecraft:haste\", \"duration\": 20, \"amplifier\": 256}")
                .error()
                .orElseThrow()
                .message()
                .contains("Value must be from 0 to 255: 256"));
    }

    @Test
    void rejectsDurationsBelowOneExceptMinusOne() {
        assertTrue(decode("{\"effect\": \"minecraft:haste\", \"duration\": 0}").isError());
        assertTrue(decode("{\"effect\": \"minecraft:haste\", \"duration\": -2}").isError());
    }

    @Test
    void rejectsAmplifiersOutsideZeroTo255() {
        assertTrue(decode("{\"effect\": \"minecraft:haste\", \"duration\": 20, \"amplifier\": -1}")
                .isError());
        assertTrue(decode("{\"effect\": \"minecraft:haste\", \"duration\": 20, \"amplifier\": 256}")
                .isError());
    }
}
