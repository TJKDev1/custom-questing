package io.github.tjkdev1.customquesting.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class FontGlyphAdvancesTest {
    private static final ResourceLocation SERIF = ResourceLocation.fromNamespaceAndPath("examplepack", "serif");

    private final StringSplitter splitter = new StringSplitter(
            (codePoint, style) -> (style.getFont().equals(SERIF) ? 7 : 5) + (style.isBold() ? 1 : 0));

    @Test
    void sectionSignIsMeasuredAsAGlyph() {
        var advances = new FontGlyphAdvances(splitter, Style.EMPTY);

        assertEquals(5, advances.advance('§'));
    }

    @Test
    void glyphsAreMeasuredInTheGivenFont() {
        var advances = new FontGlyphAdvances(splitter, Style.EMPTY.withFont(SERIF));

        assertEquals(7, advances.advance('a'));
    }

    @Test
    void boldGlyphsAreMeasuredBold() {
        var advances = new FontGlyphAdvances(splitter, Style.EMPTY.withBold(true));

        assertEquals(6, advances.advance('a'));
    }
}
