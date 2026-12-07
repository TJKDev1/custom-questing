package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QuestTextTest {
    @Test
    void stringIsLiteralText() {
        QuestText text = parse("\"Better Tools\"");

        assertEquals(new QuestText.Literal("Better Tools"), text);
        assertEquals(Component.literal("Better Tools"), text.toComponent());
    }

    @Test
    void translateUsesTheFallbackWhenTheClientHasNoTranslation() {
        QuestText text = parse("{\"translate\":\"quest.examplepack.tools\",\"fallback\":\"Better Tools\"}");

        assertEquals(new QuestText.Translated("quest.examplepack.tools", "Better Tools"), text);
        assertEquals(Component.translatableWithFallback("quest.examplepack.tools", "Better Tools"), text.toComponent());
    }

    @Test
    void fallbackIsOptional() {
        QuestText text = parse("{\"translate\":\"quest.examplepack.tools\"}");

        assertEquals(new QuestText.Translated("quest.examplepack.tools", null), text);
        assertEquals(Component.translatable("quest.examplepack.tools"), text.toComponent());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"Better Tools\"",
                "{\"translate\":\"quest.examplepack.tools\"}",
                "{\"translate\":\"quest.examplepack.tools\",\"fallback\":\"Better Tools\"}"
            })
    void encodingDecodedTextGivesBackTheSameJson(String json) {
        assertEquals(
                json,
                QuestText.CODEC
                        .encodeStart(JsonOps.INSTANCE, parse(json))
                        .getOrThrow()
                        .toString());
    }

    @Test
    void objectWithoutTranslateIsRejectedNamingTheField() {
        assertEquals("translate: missing", error("{\"fallback\":\"Better Tools\"}"));
    }

    @Test
    void emptyKeyIsRejectedNamingTheField() {
        assertEquals("translate: Expected non-empty string", error("{\"translate\":\"\"}"));
    }

    @Test
    void nonStringFallbackIsRejectedNamingTheField() {
        assertTrue(error("{\"translate\":\"quest.examplepack.tools\",\"fallback\":5}")
                .startsWith("fallback: Not a string"));
    }

    @Test
    void numberIsRejected() {
        assertTrue(error("5").startsWith("Not a string"));
    }

    private static QuestText parse(String json) {
        return QuestText.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
    }

    private static String error(String json) {
        return QuestText.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .error()
                .orElseThrow()
                .message();
    }
}
