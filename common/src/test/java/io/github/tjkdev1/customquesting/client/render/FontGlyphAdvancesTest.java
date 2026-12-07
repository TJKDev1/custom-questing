package io.github.tjkdev1.customquesting.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.client.StringSplitter;
import org.junit.jupiter.api.Test;

class FontGlyphAdvancesTest {
    @Test
    void sectionSignIsMeasuredAsAGlyph() {
        var advances = new FontGlyphAdvances(new StringSplitter((codePoint, style) -> 5));

        assertEquals(5, advances.advance('§'));
    }
}
