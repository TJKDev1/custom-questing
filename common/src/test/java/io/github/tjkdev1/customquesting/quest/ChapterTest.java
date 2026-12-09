package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChapterTest {
    @Test
    void leftOutFieldsTakeTheirDefaults() {
        assertEquals(
                new Chapter(1, null, 0, new QuestText.Literal("Start"), null, null, null, List.of()),
                Chapter.CODEC
                        .parse(JsonOps.INSTANCE, JsonParser.parseString("{\"format\":1,\"title\":\"Start\"}"))
                        .getOrThrow());
    }

    @Test
    void backgroundLayerParallaxDefaultsToOne() {
        assertEquals(
                List.of(new Chapter.BackgroundLayer(ResourceLocation.parse("examplepack:sky"), 1.0F)),
                Chapter.CODEC
                        .parse(
                                JsonOps.INSTANCE,
                                JsonParser.parseString("{\"format\":1,\"title\":\"Start\","
                                        + "\"background\":[{\"texture\":\"examplepack:sky\"}]}"))
                        .getOrThrow()
                        .background());
    }

    @Test
    void negativeParallaxIsAnErrorAtTheLayer() {
        DecodeError error = BookTest.error(
                Chapter.CODEC,
                "{\"format\":1,\"title\":\"Start\",\"background\":[{\"texture\":\"examplepack:sky\",\"parallax\":-1}]}");

        assertEquals("/background/0/parallax", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void fractionalFormatIsInvalid() {
        assertEquals(
                new DecodeError(
                        "/format", DecodeError.Reason.INVALID_VALUE, "Not a whole number that fits in an int: 1.9"),
                BookTest.error(Chapter.CODEC, "{\"format\":1.9,\"title\":\"Start\"}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.9", "2147483648", "-2147483649"})
    void orderThatIsNotAWholeIntIsInvalid(String order) {
        assertEquals(
                new DecodeError(
                        "/order", DecodeError.Reason.INVALID_VALUE, "Not a whole number that fits in an int: " + order),
                BookTest.error(Chapter.CODEC, "{\"format\":1,\"title\":\"Start\",\"order\":" + order + "}"));
    }

    @Test
    void orderWithAZeroFractionIsWhole() {
        assertEquals(
                -2,
                Chapter.CODEC
                        .parse(
                                JsonOps.INSTANCE,
                                JsonParser.parseString("{\"format\":1,\"title\":\"Start\",\"order\":-2.0}"))
                        .getOrThrow()
                        .order());
    }

    @Test
    void newerFormatIsAnError() {
        assertEquals(
                new DecodeError("/format", DecodeError.Reason.NEWER_FORMAT, "2"),
                BookTest.error(Chapter.CODEC, "{\"format\":2,\"title\":\"Start\"}"));
    }

    @Test
    void missingTitleIsAMissingField() {
        assertEquals(
                new DecodeError("/title", DecodeError.Reason.MISSING_FIELD, ""),
                BookTest.error(Chapter.CODEC, "{\"format\":1}"));
    }
}
