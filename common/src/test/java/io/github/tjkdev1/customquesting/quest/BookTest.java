package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.List;
import org.junit.jupiter.api.Test;

class BookTest {
    @Test
    void leftOutFieldsTakeTheirDefaults() {
        assertEquals(
                new Book(1, false, null, Claim.MANUAL, List.of(), true, true, false),
                Book.CODEC
                        .parse(JsonOps.INSTANCE, JsonParser.parseString("{\"format\":1}"))
                        .getOrThrow());
    }

    @Test
    void defaultsAreLeftOutWhenEncoding() {
        assertEquals(
                "{\"format\":1}",
                Book.CODEC
                        .encodeStart(
                                JsonOps.INSTANCE, new Book(1, false, null, Claim.MANUAL, List.of(), true, true, false))
                        .getOrThrow()
                        .toString());
    }

    @Test
    void newerFormatIsAnErrorNamingTheFormat() {
        assertEquals(
                new DecodeError("/format", DecodeError.Reason.NEWER_FORMAT, "2"),
                error(Book.CODEC, "{\"format\":2,\"experimental\":true}"));
    }

    @Test
    void newerFormatIsReportedBeforeOtherErrors() {
        assertEquals(
                new DecodeError("/format", DecodeError.Reason.NEWER_FORMAT, "3"),
                error(Book.CODEC, "{\"format\":3,\"claim\":\"later\"}"));
    }

    @Test
    void missingFormatIsAMissingField() {
        assertEquals(new DecodeError("/format", DecodeError.Reason.MISSING_FIELD, ""), error(Book.CODEC, "{}"));
    }

    @Test
    void formatBelowOneIsInvalid() {
        DecodeError error = error(Book.CODEC, "{\"format\":0}");

        assertEquals("/format", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void fractionalFormatIsInvalid() {
        assertEquals(
                new DecodeError(
                        "/format", DecodeError.Reason.INVALID_VALUE, "Not a whole number that fits in an int: 1.9"),
                error(Book.CODEC, "{\"format\":1.9}"));
    }

    @Test
    void chapterGroupWithoutTitleIsAnErrorAtItsIndex() {
        assertEquals(
                new DecodeError("/chapter_groups/1/title", DecodeError.Reason.MISSING_FIELD, ""),
                error(Book.CODEC, "{\"format\":1,\"chapter_groups\":[{\"id\":\"a\",\"title\":\"A\"},{\"id\":\"b\"}]}"));
    }

    static <A> DecodeError error(Codec<A> codec, String json) {
        return DecodeError.of(codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .error()
                .orElseThrow());
    }
}
