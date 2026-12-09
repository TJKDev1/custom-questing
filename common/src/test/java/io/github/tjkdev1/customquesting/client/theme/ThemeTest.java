package io.github.tjkdev1.customquesting.client.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import io.github.tjkdev1.customquesting.quest.QuestState;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

        assertEquals(
                new Theme.Panel(ResourceLocation.fromNamespaceAndPath("customquesting", "theme/panel"), 1),
                theme.panel());
        assertEquals(QuestState.values().length, theme.states().size());
        assertEquals(
                new Theme.NodeStyle(
                        ResourceLocation.fromNamespaceAndPath("customquesting", "theme/shape/circle"),
                        ResourceLocation.fromNamespaceAndPath("customquesting", "theme/icon/exclamation"),
                        0xFFE8A33D),
                theme.style(QuestState.AVAILABLE));
    }

    @Test
    void defaultThemeNamesTheVanillaClickAndTheModsSoundEvents() throws IOException {
        Theme theme = Theme.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(defaultTheme()))
                .getOrThrow();

        assertEquals(
                new Theme.Sounds(
                        ResourceLocation.withDefaultNamespace("ui.button.click"),
                        ResourceLocation.fromNamespaceAndPath("customquesting", "quest.completed"),
                        ResourceLocation.fromNamespaceAndPath("customquesting", "quest.rewards_ready")),
                theme.sounds());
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

    @ParameterizedTest
    @CsvSource({
        "LOCKED, square, lock, 6B7280",
        "AVAILABLE, circle, exclamation, E8A33D",
        "IN_PROGRESS, diamond, dots, A9B4C2",
        "UNCLAIMED, hexagon, star, D6DBE3",
        "COMPLETE, rounded_square, check, 5E6B63",
        "ERROR, triangle, cross, C24A4A"
    })
    void nodeDrawsTheStateShapeTintedAndItsIconCentred(QuestState state, String shape, String icon, String rgb)
            throws IOException {
        Theme theme = Theme.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(defaultTheme()))
                .getOrThrow();
        var canvas = new RecordingCanvas();

        Theme.NodeStyle style = theme.style(state);

        style.draw(canvas, style.shape(), 100, 50, 24);

        assertEquals(
                List.of(
                        new RecordingCanvas.Sprite(
                                ResourceLocation.fromNamespaceAndPath("customquesting", "theme/shape/" + shape),
                                100,
                                50,
                                24,
                                24,
                                0xFF000000 | Integer.parseInt(rgb, 16)),
                        new RecordingCanvas.Sprite(
                                ResourceLocation.fromNamespaceAndPath("customquesting", "theme/icon/" + icon),
                                104,
                                54,
                                16,
                                16,
                                0xFFFFFFFF)),
                canvas.calls());
    }

    @Test
    void iconIsCentredToThePixelAtASizeThatDoesNotScaleEvenly() {
        ResourceLocation shape = ResourceLocation.fromNamespaceAndPath("customquesting", "theme/shape/square");
        ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("customquesting", "theme/icon/lock");
        var canvas = new RecordingCanvas();

        // Two thirds of 38 is 25, which would leave 13 pixels around the icon; 24 leaves 7 on each side.
        new Theme.NodeStyle(shape, icon, 0xFF6B7280).draw(canvas, shape, 0, 0, 38);

        assertEquals(
                new RecordingCanvas.Sprite(icon, 7, 7, 24, 24, 0xFFFFFFFF),
                canvas.calls().get(1));
    }

    @Test
    void panelNineSlicesItsSpriteOverTheBounds() {
        var canvas = new RecordingCanvas();
        ResourceLocation sprite = ResourceLocation.fromNamespaceAndPath("customquesting", "theme/panel");

        new Theme.Panel(sprite, 2).draw(canvas, 10, 20, 110, 70);

        assertEquals(List.of(new RecordingCanvas.NineSlice(sprite, 10, 20, 100, 50, 2)), canvas.calls());
    }

    private static int color(String json) {
        return Theme.NodeStyle.COLOR
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
    }
}
