package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DecodeErrorTest {
    private static DecodeError of(String message) {
        return DecodeError.of(DataResult.error(() -> message).error().orElseThrow());
    }

    @Test
    void prefixesBecomeAJsonPointer() {
        assertEquals(
                new DecodeError("/tasks/2/item/tag", DecodeError.Reason.INVALID_VALUE, "Not a string: 3"),
                of("tasks: 2: item: tag: Not a string: 3"));
    }

    @Test
    void errorWithoutPrefixIsAtTheRoot() {
        assertEquals(
                new DecodeError("", DecodeError.Reason.INVALID_VALUE, "Not a JSON object: 3"),
                of("Not a JSON object: 3"));
    }

    @Test
    void onlyTheFirstOfJoinedErrorsIsKept() {
        assertEquals(
                new DecodeError("/title", DecodeError.Reason.MISSING_FIELD, ""),
                of("title: missing; optional: Not a boolean: \"yes\""));
    }

    @Test
    void idWithANamespaceIsNotReadAsAPathSegment() {
        assertEquals(
                new DecodeError("/of", DecodeError.Reason.INVALID_VALUE, "examplepack:start/iron is listed twice"),
                of("of: examplepack:start/iron is listed twice"));
    }

    @Test
    void idThatStartsWithMissingIsNotAMissingField() {
        assertEquals(
                new DecodeError("/previous_ids", DecodeError.Reason.INVALID_VALUE, "missingno:a is listed twice"),
                of("previous_ids: missingno:a is listed twice"));
    }

    @ParameterizedTest
    @EnumSource(DecodeError.Reason.class)
    void everyReasonHasATranslation(DecodeError.Reason reason) throws IOException {
        String key = new DecodeError("", reason, "").translationKey();
        try (InputStream lang = Objects.requireNonNull(
                DecodeErrorTest.class.getResourceAsStream("/assets/customquesting/lang/en_us.json"))) {
            JsonObject entries = JsonParser.parseReader(new InputStreamReader(lang, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            assertTrue(entries.has(key), key);
        }
    }
}
