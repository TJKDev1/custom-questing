package io.github.tjkdev1.customquesting.client.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.quest.QuestState;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ThemeTest {
    static String defaultTheme() throws IOException {
        try (InputStream stream = Objects.requireNonNull(
                ThemeTest.class.getResourceAsStream("/assets/customquesting/customquesting/theme/default.json"))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void defaultThemeHasAStyleForEveryState() throws IOException {
        Theme theme = Theme.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(defaultTheme()))
                .getOrThrow();

        assertEquals(QuestState.values().length, theme.states().size());
        assertEquals(
                new Theme.NodeStyle(
                        ResourceLocation.fromNamespaceAndPath("customquesting", "theme/shape/circle"),
                        ResourceLocation.fromNamespaceAndPath("customquesting", "theme/icon/exclamation"),
                        0xFFE8A33D),
                theme.style(QuestState.AVAILABLE));
    }

    @Test
    void sixDigitColorIsOpaqueAndEightDigitsSetTheAlpha() {
        assertEquals(0xFF336699, color("\"#336699\""));
        assertEquals(0x80336699, color("\"#80336699\""));
        assertEquals(0x00ABCDEF, color("\"#00abcdef\""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"336699\"", "\"#3369\"", "\"#33669\"", "\"#3366991\"", "\"#33669G\"", "\"#\""})
    void malformedColorIsRejected(String json) {
        assertEquals(
                "Not a color, write #RRGGBB or #AARRGGBB: "
                        + JsonParser.parseString(json).getAsString(),
                Theme.NodeStyle.COLOR
                        .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                        .error()
                        .orElseThrow()
                        .message());
    }

    @Test
    void colorEncodesAsEightDigits() {
        assertEquals(
                "\"#80336699\"",
                Theme.NodeStyle.COLOR
                        .encodeStart(JsonOps.INSTANCE, 0x80336699)
                        .getOrThrow()
                        .toString());
    }

    @Test
    void errorNamesThePathToTheBrokenValue() throws IOException {
        JsonElement json = JsonParser.parseString(defaultTheme());
        json.getAsJsonObject()
                .getAsJsonObject("states")
                .getAsJsonObject("in_progress")
                .addProperty("color", "grey");

        assertEquals(
                "states: in_progress: color: Not a color, write #RRGGBB or #AARRGGBB: grey",
                Theme.CODEC.parse(JsonOps.INSTANCE, json).error().orElseThrow().message());
    }

    @Test
    void missingStateIsNamed() throws IOException {
        JsonElement json = JsonParser.parseString(defaultTheme());
        json.getAsJsonObject().getAsJsonObject("states").remove("error");

        assertEquals(
                "states: error: missing",
                Theme.CODEC.parse(JsonOps.INSTANCE, json).error().orElseThrow().message());
    }

    @Test
    void encodingTheDefaultThemeGivesBackItsValues() throws IOException {
        Theme theme = Theme.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(defaultTheme()))
                .getOrThrow();

        assertEquals(
                theme,
                Theme.CODEC
                        .parse(
                                JsonOps.INSTANCE,
                                Theme.CODEC.encodeStart(JsonOps.INSTANCE, theme).getOrThrow())
                        .getOrThrow());
    }

    private static int color(String json) {
        return Theme.NodeStyle.COLOR
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
    }
}
