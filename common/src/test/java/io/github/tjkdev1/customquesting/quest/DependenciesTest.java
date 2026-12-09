package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DependenciesTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("examplepack:start/iron");
    private static final ResourceLocation GOLD = ResourceLocation.parse("examplepack:start/gold");
    private static final ResourceLocation COAL = ResourceLocation.parse("examplepack:start/coal");

    @Test
    void plainListReadsAsAll() {
        assertEquals(
                new Dependencies.All(List.of(IRON, GOLD)),
                parse("[\"examplepack:start/iron\",\"examplepack:start/gold\"]"));
    }

    @Test
    void allIsMetOnlyWhenEveryQuestIsComplete() {
        Dependencies all = new Dependencies.All(List.of(IRON, GOLD));

        assertTrue(all.isMet(completed(IRON, GOLD)));
        assertFalse(all.isMet(completed(IRON)));
        assertFalse(all.isMet(completed(GOLD)));
    }

    @Test
    void emptyAllIsMet() {
        assertTrue(parse("[]").isMet(completed()));
    }

    @Test
    void anyIsMetWhenOneQuestIsComplete() {
        Dependencies any = parse("{\"any\":[\"examplepack:start/iron\",\"examplepack:start/gold\"]}");

        assertEquals(new Dependencies.Any(List.of(IRON, GOLD)), any);
        assertTrue(any.isMet(completed(GOLD)));
        assertTrue(any.isMet(completed(IRON)));
        assertFalse(any.isMet(completed(COAL)));
    }

    @Test
    void countOfIsMetWhenEnoughQuestsAreComplete() {
        Dependencies countOf = parse(
                "{\"count\":2,\"of\":[\"examplepack:start/iron\",\"examplepack:start/gold\",\"examplepack:start/coal\"]}");

        assertEquals(new Dependencies.CountOf(2, List.of(IRON, GOLD, COAL)), countOf);
        assertTrue(countOf.isMet(completed(IRON, COAL)));
        assertTrue(countOf.isMet(completed(IRON, GOLD, COAL)));
        assertFalse(countOf.isMet(completed(GOLD)));
        assertFalse(countOf.isMet(completed()));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[]",
                "[\"examplepack:start/iron\",\"examplepack:start/gold\"]",
                "{\"any\":[\"examplepack:start/iron\"]}",
                "{\"count\":1,\"of\":[\"examplepack:start/iron\",\"examplepack:start/gold\"]}"
            })
    void encodingDecodedDependenciesGivesBackTheSameJson(String json) {
        assertEquals(
                json,
                Dependencies.CODEC
                        .encodeStart(JsonOps.INSTANCE, parse(json))
                        .getOrThrow()
                        .toString());
    }

    @Test
    void emptyAnyIsRejectedNamingTheField() {
        assertEquals("any: List must have contents", error("{\"any\":[]}"));
    }

    @Test
    void malformedIdInAnyIsRejectedNamingTheField() {
        assertTrue(error("{\"any\":[\"Iron\"]}").startsWith("any: Not a valid resource location: Iron"));
    }

    @Test
    void malformedIdInAPlainListIsRejected() {
        assertTrue(error("[\"Iron\"]").startsWith("Not a valid resource location: Iron"));
    }

    @Test
    void malformedIdInOfIsRejectedOnlyForTheId() {
        String error = error("{\"count\":2,\"of\":[\"examplepack:start/iron\",\"Iron\"]}");

        assertTrue(error.startsWith("of: Not a valid resource location: Iron"), error);
        assertFalse(error.contains("count:"), error);
    }

    @Test
    void countWithoutOfIsRejectedNamingTheField() {
        assertEquals("of: missing", error("{\"count\":1}"));
    }

    @Test
    void ofWithoutCountIsRejectedNamingTheField() {
        assertEquals("count: missing", error("{\"of\":[\"examplepack:start/iron\"]}"));
    }

    @Test
    void zeroCountIsRejectedNamingTheField() {
        assertEquals("count: Value must be positive: 0", error("{\"count\":0,\"of\":[\"examplepack:start/iron\"]}"));
    }

    @Test
    void fractionalCountIsRejectedNamingTheField() {
        assertEquals(
                "count: Not a whole number that fits in an int: 1.9",
                error("{\"count\":1.9,\"of\":[\"examplepack:start/iron\",\"examplepack:start/gold\"]}"));
    }

    @Test
    void countAboveTheNumberOfQuestsIsRejectedNamingTheField() {
        assertEquals(
                "count: 3 is more than the 2 quests in of",
                error("{\"count\":3,\"of\":[\"examplepack:start/iron\",\"examplepack:start/gold\"]}"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[\"examplepack:start/iron\",\"examplepack:start/iron\"]",
                "{\"any\":[\"examplepack:start/iron\",\"examplepack:start/iron\"]}",
                "{\"count\":2,\"of\":[\"examplepack:start/iron\",\"examplepack:start/iron\"]}"
            })
    void duplicateIdIsRejectedNamingTheField(String json) {
        String field = json.contains("any") ? "any: " : json.contains("of") ? "of: " : "";

        assertEquals(field + "examplepack:start/iron is listed twice", error(json));
    }

    @Test
    void duplicateIsRejectedEvenWhenCountFitsTheDistinctIds() {
        assertEquals(
                "of: examplepack:start/iron is listed twice",
                error(
                        "{\"count\":1,\"of\":[\"examplepack:start/iron\",\"examplepack:start/gold\",\"examplepack:start/iron\"]}"));
    }

    @Test
    void duplicateAfterAMalformedIdIsNotReported() {
        String error = error("[\"examplepack:start/iron\",\"Iron\",\"examplepack:start/iron\"]");

        assertFalse(error.contains("listed twice"), error);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"any\":[\"examplepack:start/iron\"],\"count\":1}",
                "{\"any\":[\"examplepack:start/iron\"],\"of\":[\"examplepack:start/gold\"]}",
                "{\"any\":[\"examplepack:start/iron\"],\"count\":1,\"of\":[\"examplepack:start/gold\"]}",
                "{\"any\":[\"examplepack:start/iron\"],\"count\":null}",
                "{\"any\":[\"examplepack:start/iron\"],\"of\":null}",
                "{\"any\":null,\"count\":1,\"of\":[\"examplepack:start/gold\"]}"
            })
    void anyMixedWithCountOrOfIsRejected(String json) {
        assertEquals("any: can't be combined with count or of", error(json));
    }

    @Test
    void textIsRejected() {
        assertTrue(error("\"examplepack:start/iron\"").startsWith("Not a json array"));
    }

    private static Predicate<ResourceLocation> completed(ResourceLocation... quests) {
        return Set.of(quests)::contains;
    }

    private static Dependencies parse(String json) {
        return Dependencies.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
    }

    private static String error(String json) {
        return Dependencies.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .error()
                .orElseThrow()
                .message();
    }
}
