package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

class FieldsTest {
    @Test
    void intTakesEveryWholeNumberThatFitsAndNothingPast() {
        assertEquals(
                Integer.MAX_VALUE,
                Fields.INT
                        .parse(JsonOps.INSTANCE, new JsonPrimitive(2_147_483_647L))
                        .getOrThrow());
        assertEquals(
                Integer.MIN_VALUE,
                Fields.INT
                        .parse(JsonOps.INSTANCE, new JsonPrimitive(-2_147_483_648L))
                        .getOrThrow());
        assertTrue(Fields.INT
                .parse(JsonOps.INSTANCE, new JsonPrimitive(2_147_483_648L))
                .isError());
        assertTrue(Fields.INT
                .parse(JsonOps.INSTANCE, new JsonPrimitive(-2_147_483_649L))
                .isError());
        assertTrue(Fields.INT.parse(JsonOps.INSTANCE, new JsonPrimitive(1.5)).isError());
    }
}
