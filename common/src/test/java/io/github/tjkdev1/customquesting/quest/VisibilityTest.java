package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VisibilityTest {
    @ParameterizedTest
    @CsvSource({"visible, VISIBLE", "locked, LOCKED", "hidden, HIDDEN", "secret, SECRET"})
    void eachNameReadsAndWritesItsValue(String name, Visibility visibility) {
        assertEquals(
                visibility,
                Visibility.CODEC
                        .parse(JsonOps.INSTANCE, new JsonPrimitive(name))
                        .getOrThrow());
        assertEquals(
                new JsonPrimitive(name),
                Visibility.CODEC.encodeStart(JsonOps.INSTANCE, visibility).getOrThrow());
    }

    @ParameterizedTest
    @CsvSource({"public", "Visible"})
    void unknownNameIsRejectedNamingTheValue(String name) {
        String error = Visibility.CODEC
                .parse(JsonOps.INSTANCE, new JsonPrimitive(name))
                .error()
                .orElseThrow()
                .message();

        assertTrue(error.contains(name), error);
    }
}
